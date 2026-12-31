package com.bydmate.app.voice

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.annotation.SuppressLint
import android.content.Context
import android.util.Log
import com.bydmate.app.diagnostics.Trace
import com.bydmate.app.diagnostics.TraceArea
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.LongBuffer
import javax.inject.Inject
import javax.inject.Singleton

/** Reads what a phrase means when no rule knows it. */
interface MeaningReader {
    /** Loads ahead of the first phrase; slow, off the main thread. */
    fun warmUp()

    /** Null when off, not loaded yet or broken. */
    fun read(text: String): MeaningGuess?
}

/**
 * multilingual-e5-small, cut down to its English and Arabic word pieces, and a small trained head. On this
 * screen only, no internet. A model that takes the process down is not loaded a third time.
 */
@Singleton
class MeaningModel @Inject constructor(@ApplicationContext private val context: Context) : MeaningReader {

    private class Loaded(val env: OrtEnvironment, val session: OrtSession, val pieces: WordPieces, val head: MeaningHead)

    private val prefs = context.getSharedPreferences("voice", Context.MODE_PRIVATE)
    private val crashes = context.getSharedPreferences(GUARD_PREFS, Context.MODE_PRIVATE)
    @Volatile private var loaded: Loaded? = null
    @Volatile private var failed = false

    private fun enabled(): Boolean = prefs.getBoolean(KEY_ENABLED, true)

    override fun warmUp() {
        if (!enabled() || loaded != null) return
        val model = load() ?: return
        // The same phrase as in training: the log shows whether this device gets the same answer, and how fast.
        val startedNs = System.nanoTime()
        val guess = runCatching { infer(model, SELF_TEST) }.getOrNull()
        Log.i(TAG, "self-test: ${guess?.label} ${guess?.sure} in ${msSince(startedNs)}ms")
    }

    override fun read(text: String): MeaningGuess? {
        if (!enabled()) return null
        val model = loaded ?: return null
        val normalized = MeaningText.normalize(text)
        if (normalized.isEmpty()) return null
        val startedNs = System.nanoTime()
        val guess = runCatching { infer(model, normalized) }
            .onFailure { Log.w(TAG, "read failed: ${it.javaClass.simpleName}") }.getOrNull() ?: return null
        // Never the phrase itself: it may be talk between passengers.
        Log.i(TAG, "read: ${guess.label} ${guess.sure} in ${msSince(startedNs)}ms")
        Trace.event(TraceArea.VOICE, "meaning", "label" to guess.label, "sure" to guess.sure, "ms" to msSince(startedNs))
        return guess
    }

    private fun infer(model: Loaded, normalized: String): MeaningGuess {
        val ids = model.pieces.encode("query: $normalized").let { if (it.size > MAX_PIECES) it.copyOf(MAX_PIECES) else it }
        val shape = longArrayOf(1, ids.size.toLong())
        val inputs = mapOf("input_ids" to ids, "attention_mask" to LongArray(ids.size) { 1L }, "token_type_ids" to LongArray(ids.size))
            .mapValues { OnnxTensor.createTensor(model.env, LongBuffer.wrap(it.value), shape) }
        try {
            return model.session.run(inputs).use { model.head.read(sumOverWords(it.get(0) as OnnxTensor, ids.size)) }
        } finally {
            inputs.values.forEach { it.close() }
        }
    }

    private fun sumOverWords(output: OnnxTensor, words: Int): FloatArray {
        val values = output.floatBuffer
        val sum = FloatArray(values.remaining() / words)
        repeat(words) { for (i in sum.indices) sum[i] += values.get() }
        return sum
    }

    @SuppressLint("ApplySharedPref") // the count must be on flash before native code can end the process
    @Synchronized
    private fun load(): Loaded? {
        loaded?.let { return it }
        val interrupted = crashes.getInt(KEY_LOADING, 0)
        if (failed || interrupted >= MAX_INTERRUPTED) {
            Log.w(TAG, "not loaded: failed=$failed interrupted=$interrupted")
            return null
        }
        crashes.edit().putInt(KEY_LOADING, interrupted + 1).commit()
        val startedNs = System.nanoTime()
        return runCatching {
            val pieces = open("vocab.tsv").bufferedReader().useLines(WordPieces::read)
            val labels = open("labels.txt").bufferedReader().readLines().filter { it.isNotBlank() }
            val bytes = open("head.bin").use { it.readBytes() }
            val numbers = FloatArray(bytes.size / Float.SIZE_BYTES)
            ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer().get(numbers)
            val env = OrtEnvironment.getEnvironment()
            val session = OrtSession.SessionOptions().use { options ->
                options.setIntraOpNumThreads(THREADS)
                env.createSession(modelFile().path, options)
            }
            Loaded(env, session, pieces, MeaningHead(labels, numbers))
        }.onSuccess {
            loaded = it
            Log.i(TAG, "loaded in ${msSince(startedNs)}ms")
        }.onFailure {
            failed = true
            Log.w(TAG, "load failed", it)
        }.also { crashes.edit().putInt(KEY_LOADING, 0).commit() }.getOrNull()
    }

    /** The runtime opens the model by path, so it is copied out of the app once per model version. */
    private fun modelFile(): File {
        val dir = File(context.filesDir, "meaning").apply { mkdirs() }
        val file = File(dir, "model-$VERSION.onnx")
        if (file.exists()) return file
        dir.listFiles()?.forEach { it.delete() }
        val part = File(dir, "model.part")
        open("model.onnx").use { from -> part.outputStream().use { from.copyTo(it); it.fd.sync() } }
        check(part.renameTo(file)) { "model file not renamed" }
        return file
    }

    private fun open(name: String) = context.assets.open("meaning/$name")

    private fun msSince(startedNs: Long): Long = (System.nanoTime() - startedNs) / NS_PER_MS

    companion object {
        const val KEY_ENABLED = "understand_more"

        /** Turned on by hand: a model stopped after two interrupted loads gets another chance. */
        fun forgetInterruptedLoads(context: Context) =
            context.getSharedPreferences(GUARD_PREFS, Context.MODE_PRIVATE).edit().clear().apply()

        private const val GUARD_PREFS = "meaning_guard"
        private const val TAG = "MeaningModel"
        private const val VERSION = 1
        private const val KEY_LOADING = "loading"
        private const val MAX_INTERRUPTED = 2
        private const val MAX_PIECES = 64
        private const val THREADS = 2
        private const val NS_PER_MS = 1_000_000L
        private const val SELF_TEST = "الجو نار"
    }
}
