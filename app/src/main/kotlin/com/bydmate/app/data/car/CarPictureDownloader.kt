package com.bydmate.app.data.car

import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.security.MessageDigest

/** Keeps the downloaded car pictures in [dir]; a file is only there once it is complete and checked. */
class CarPictureDownloader(
    private val http: OkHttpClient,
    private val dir: File,
    private val baseUrl: String = CarPictures.BASE_URL,
) {

    fun localFile(picture: CarPicture): File? =
        File(dir, picture.fileName).takeIf { it.isFile && it.length() == picture.bytes.toLong() }

    /** Downloads [picture] unless it is already here. False when offline or when the file is not the expected one. */
    suspend fun fetch(picture: CarPicture): Boolean = withContext(Dispatchers.IO) {
        if (localFile(picture) != null) return@withContext true
        try {
            val body = download(picture)
            if (body.size != picture.bytes || sha256(body) != picture.sha256) throw IOException("unexpected file")
            store(picture, body)
            true
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
            Log.w(TAG, "picture ${picture.id}: ${e.javaClass.simpleName} ${e.message}")
            false
        }
    }

    private fun download(picture: CarPicture): ByteArray {
        val request = Request.Builder().url(baseUrl + picture.fileName).build()
        return http.newCall(request).execute().use { response ->
            val source = response.body?.source()
            if (!response.isSuccessful || source == null) throw IOException("HTTP ${response.code}")
            // One byte over the expected size is enough to know it is the wrong file.
            source.request(picture.bytes + 1L)
            if (source.buffer.size > picture.bytes) throw IOException("too large")
            source.readByteArray()
        }
    }

    private fun store(picture: CarPicture, body: ByteArray) {
        if (!dir.isDirectory && !dir.mkdirs()) throw IOException("no folder")
        val part = File(dir, picture.fileName + ".part")
        try {
            part.writeBytes(body)
            if (!part.renameTo(File(dir, picture.fileName))) throw IOException("rename failed")
        } finally {
            part.delete()
        }
    }

    private fun sha256(body: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(body).joinToString("") { "%02x".format(it) }

    private companion object {
        const val TAG = "CarPictures"
    }
}
