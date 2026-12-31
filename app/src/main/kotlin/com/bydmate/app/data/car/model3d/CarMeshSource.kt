package com.bydmate.app.data.car.model3d

import android.content.Context
import android.content.pm.PackageManager
import android.util.Log
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.util.zip.ZipFile

/**
 * Gets the 3D car from BYD's own "My Car" app, which is already on the car. That app is only read:
 * MyBYD brings none of its files along and changes nothing in it.
 */
class CarMeshSource(private val context: Context) {

    private val cache = CarMeshCache(File(context.filesDir, "car3d"))

    /** Slow the first time: call it off the main thread. Null when this car has no usable model. */
    fun load(): CarMesh? = synchronized(LOCK) { find() }

    /** True when the car was put together before and is quick to load. */
    val kept: Boolean get() = cache.filled

    private fun find(): CarMesh? {
        val began = System.nanoTime()
        val path = apkPath() ?: return null.also { Log.i(TAG, "no model: BYD's app is not here") }
        return try {
            ZipFile(path).use { zip ->
                val key = zip.text("$ROOT/md5.txt")?.lineSequence()?.firstOrNull { it.startsWith("byd_car.kzb") }
                    ?: return null.also { Log.w(TAG, "no model: the app has no ${Sealion06Recipe.FOLDER}") }
                cache.read(key)?.also { Log.i(TAG, "kept car read in ${ms(began)} ms") }
                    ?: extract(zip).also {
                        keep(key, it)
                        Log.i(TAG, "$key: ${it.pointCount} points, ${it.faceCount} faces in ${ms(began)} ms")
                    }
            }
        } catch (e: IOException) {
            Log.w(TAG, "no model: the file could not be read", e)
            null
        }
    }

    /** Without room to keep it the car is still shown, it only takes longer again next time. */
    private fun keep(key: String, mesh: CarMesh) = try {
        cache.write(key, mesh)
    } catch (e: IOException) {
        Log.w(TAG, "the car could not be kept", e)
    }

    private fun apkPath(): String? = try {
        context.packageManager.getApplicationInfo(PACKAGE, 0).sourceDir
    } catch (_: PackageManager.NameNotFoundException) {
        null
    }

    private fun extract(zip: ZipFile): CarMesh {
        val entry = zip.getEntry("$ROOT/byd_car.kzb") ?: throw IOException("no model file")
        return zip.getInputStream(entry).buffered(BLOCK).use(::assemble)
    }

    private fun ZipFile.text(name: String): String? =
        getEntry(name)?.let { entry -> getInputStream(entry).bufferedReader().use { it.readText() } }

    private fun ms(since: Long) = (System.nanoTime() - since) / NANOS_IN_MS

    companion object {
        const val TAG = "Car3d"
        private val LOCK = Any()
        private const val PACKAGE = "com.byd.mycar"
        private const val ROOT = "assets/${Sealion06Recipe.FOLDER}"
        private const val BLOCK = 1 shl 18
        private const val NANOS_IN_MS = 1_000_000

        /** Reads the parts from the model file and puts the car together. */
        fun assemble(input: InputStream): CarMesh {
            val builder = CarMeshBuilder()
            KzbReader(input).readParts({ Sealion06Recipe.plan(it) != null }) { name, part ->
                Sealion06Recipe.plan(name)?.let { builder.add(name, part, it) }
            }
            val missing = builder.missing(Sealion06Recipe.REQUIRED)
            if (missing.isNotEmpty()) throw IOException("parts missing: $missing")
            val read = System.nanoTime()
            return builder.build(CarLight::bake).also { Log.i(TAG, "light worked out in ${(System.nanoTime() - read) / NANOS_IN_MS} ms") }
        }
    }
}
