package com.bydmate.app.voice

import java.text.Normalizer

/** Text as the meaning model reads it. Training used the very same steps (ai-test/core.py), so a change
 *  here needs new training. Pure. */
internal object MeaningText {
    private val MARKS = Regex("[\\u064b-\\u065f\\u0670\\u0640]")
    private val QUOTES = Regex("[’`´']")
    private val ALEF = Regex("[أإآ]")
    private val OTHER = Regex("[^a-z0-9\\u0621-\\u064a]+")

    fun normalize(text: String): String {
        val folded = Normalizer.normalize(text, Normalizer.Form.NFKC).lowercase(java.util.Locale.ROOT)
        return folded.replace(MARKS, "").replace(QUOTES, "").replace(ALEF, "ا")
            .replace('ى', 'ي').replace('ة', 'ه').replace(OTHER, " ").trim()
    }

    // "Don't open it": the model reads the words, not the "don't". Such a phrase never moves anything.
    private val FORBIDS = Regex(
        "(^| )(do not|dont|never|leave|keep|بلاش|سيب|سيبه|سيبها|سيبي|سيبيه|اوعي|لا ت\\S+|(ما|م)?ت\\S+ش)( |$)",
    )
    private val WISHES = Regex("(^| )(dont|do not) (want|need|like|feel)( |$)")

    // Words that may turn the meaning around: at most a question.
    private val DOUBTS = Regex("(^| )(not|no|stop|without|dont|مش|لا|لم|لن|خلي|خليه|خليها)( |$)")

    fun forbids(normalized: String): Boolean = FORBIDS.containsMatchIn(normalized) && !WISHES.containsMatchIn(normalized)

    // What a "don't" must be about to be answered: people also say it to each other.
    private val CAR_THINGS = Regex(
        "(^| )(window|windows|door|doors|trunk|boot|sunroof|sunshade|shade|ac|air|light|lights|seat|heater|fan|" +
            "(ال)?(شباك|شبابيك|شباكي|باب|ابواب|بيبان|شنطه|سقف|ستاره|شمسيه|تكييف|نور|انوار|كرسي|مروحه|قزاز|ازاز))( |$)",
    )

    /** "Don't open the window": nothing to do, but it was said to the assistant and understood. */
    fun forbidsCarAction(text: String): Boolean =
        normalize(text).let { forbids(it) && CAR_THINGS.containsMatchIn(it) }

    /** A breath or a click written down as one or two letters. */
    fun isNoise(text: String): Boolean = text.count { it.isLetterOrDigit() } <= 2

    fun isDoubtful(normalized: String): Boolean = DOUBTS.containsMatchIn(normalized)
}

/** Splits text into the word pieces the model knows: the likeliest split by the pieces' [scores]. */
internal class WordPieces(private val ids: Map<String, Int>, private val scores: FloatArray) {
    private val longest = ids.keys.maxOf { it.length }
    private val unknownScore = scores.min() - UNKNOWN_PENALTY

    fun encode(text: String): LongArray {
        val s = SPACE + text.replace(" ", SPACE)
        val best = DoubleArray(s.length + 1) { Double.NEGATIVE_INFINITY }
        val from = IntArray(s.length + 1)
        val piece = IntArray(s.length + 1)
        best[0] = 0.0
        fun offer(start: Int, end: Int, id: Int, score: Double) {
            if (best[start] + score > best[end]) {
                best[end] = best[start] + score
                from[end] = start
                piece[end] = id
            }
        }
        for (i in s.indices) {
            for (j in i + 1..minOf(s.length, i + longest)) {
                ids[s.substring(i, j)]?.let { offer(i, j, it, scores[it].toDouble()) }
            }
            if (s.substring(i, i + 1) !in ids) offer(i, i + 1, UNKNOWN, unknownScore.toDouble())
        }
        val out = ArrayList<Long>()
        var end = s.length
        while (end > 0) {
            val id = piece[end].toLong()
            if (id != UNKNOWN.toLong() || out.lastOrNull() != id) out += id
            end = from[end]
        }
        return longArrayOf(START) + out.asReversed().toLongArray() + END
    }

    companion object {
        private const val SPACE = "\u2581"
        private const val START = 0L
        private const val END = 2L
        private const val UNKNOWN = 3
        private const val SPECIAL = 4
        private const val UNKNOWN_PENALTY = 10f

        /** One "piece<TAB>score" per line; the line number is the piece's id. */
        fun read(lines: Sequence<String>): WordPieces {
            val ids = HashMap<String, Int>(1 shl 18)
            val scores = ArrayList<Float>(1 shl 17)
            lines.filter { it.isNotEmpty() }.forEachIndexed { id, line ->
                val tab = line.lastIndexOf('\t')
                if (id >= SPECIAL) ids[line.substring(0, tab)] = id
                scores += line.substring(tab + 1).toFloat()
            }
            return WordPieces(ids, scores.toFloatArray())
        }
    }
}

/** The trained part on top of the model: which of [labels] a sentence means. File: mean, weights, bias. */
internal class MeaningHead(private val labels: List<String>, private val numbers: FloatArray) {
    private val size = (numbers.size - labels.size) / (labels.size + 1)

    init {
        require(numbers.size == size * (labels.size + 1) + labels.size) { "head does not fit ${labels.size} labels" }
    }

    /** [sum] is the model's output added up over the words; only its direction counts. */
    fun read(sum: FloatArray): MeaningGuess {
        val centred = unit(sum).also { v -> v.indices.forEach { v[it] -= numbers[it] } }
        val v = unit(centred)
        val logits = DoubleArray(labels.size) { k ->
            val at = size * (k + 1)
            var dot = 0.0
            for (i in 0 until size) dot += v[i] * numbers[at + i]
            dot * SHARPNESS + numbers[size * (labels.size + 1) + k]
        }
        val top = logits.indices.maxBy { logits[it] }
        return MeaningGuess(labels[top], (1.0 / logits.sumOf { Math.exp(it - logits[top]) }).toFloat())
    }

    private fun unit(v: FloatArray): FloatArray {
        val length = Math.sqrt(v.sumOf { it.toDouble() * it }).toFloat()
        return if (length == 0f) v.copyOf() else FloatArray(v.size) { v[it] / length }
    }

    private companion object {
        const val SHARPNESS = 8.0
    }
}

/** What a phrase seems to mean ([label], one of assets/meaning/labels.txt) and how sure that is, 0..1. */
data class MeaningGuess(val label: String, val sure: Float)
