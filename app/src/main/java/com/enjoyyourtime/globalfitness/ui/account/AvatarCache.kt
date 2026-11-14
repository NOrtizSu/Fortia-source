package com.enjoyyourtime.globalfitness.ui.account

import android.content.Context
import android.graphics.BitmapFactory
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/**
 * The account's Google profile photo, kept in the app's cache folder (one file, the signed-in
 * account's) for [MAX_AGE_MS] and decoded at the size it is shown, not at its full size. Offline, an
 * older copy is shown rather than none. Removed when the user signs out ([clear]).
 */
internal object AvatarCache {
    const val MAX_AGE_MS: Long = 7L * 24 * 60 * 60 * 1000
    private const val DIR = "avatar"
    private const val PREFIX = "avatar_"
    private const val MAX_BYTES = 2 * 1024 * 1024

    /** The file name for [url]: a hash, so the address itself is not written anywhere. */
    fun fileName(url: String): String =
        PREFIX + MessageDigest.getInstance("SHA-256").digest(url.toByteArray(Charsets.UTF_8))
            .take(16).joinToString("") { "%02x".format(it) }

    /** A copy written at [modifiedAt] is still used at [now] (a time in the future does not count). */
    fun isFresh(modifiedAt: Long, now: Long): Boolean = modifiedAt <= now && now - modifiedAt < MAX_AGE_MS

    /** The power of two to decode a [width] × [height] photo with, so it stays at least [targetPx] on each side. */
    fun sampleSize(width: Int, height: Int, targetPx: Int): Int {
        if (width <= 0 || height <= 0 || targetPx <= 0) return 1
        var sample = 1
        while (width / (sample * 2) >= targetPx && height / (sample * 2) >= targetPx) sample *= 2
        return sample
    }

    /** The photo at [url] for a [sizePx] square: from the cache, or downloaded once. Null when there is none. */
    suspend fun load(context: Context, url: String, sizePx: Int): ImageBitmap? = withContext(Dispatchers.IO) {
        val dir = File(context.cacheDir, DIR)
        val file = File(dir, fileName(url))
        if (!file.isFile || !isFresh(file.lastModified(), System.currentTimeMillis())) download(url, dir, file)
        if (file.isFile) decode(file, sizePx) else null
    }

    /** Forgets the photo (signed out). */
    suspend fun clear(context: Context) = withContext(Dispatchers.IO) {
        File(context.cacheDir, DIR).listFiles()?.forEach { it.delete() }
    }

    private fun download(url: String, dir: File, target: File) {
        try {
            val connection = URL(url).openConnection() as HttpURLConnection
            connection.connectTimeout = 10_000
            connection.readTimeout = 10_000
            try {
                if (connection.responseCode != HttpURLConnection.HTTP_OK) return
                val bytes = connection.inputStream.use { input -> readAtMost(input, MAX_BYTES) } ?: return
                // Only something that decodes as an image replaces the copy.
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
                if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return
                dir.mkdirs()
                val temp = File(dir, target.name + ".tmp")
                temp.writeBytes(bytes)
                // One account's photo only: an earlier account's or address's goes.
                dir.listFiles()?.forEach { if (it != temp && it != target) it.delete() }
                if (!temp.renameTo(target)) temp.delete()
            } finally {
                connection.disconnect()
            }
        } catch (e: IOException) {
            // Offline or refused: the older copy, if any, is shown.
        }
    }

    private fun readAtMost(input: InputStream, limit: Int): ByteArray? {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(8 * 1024)
        while (true) {
            val n = input.read(buffer)
            if (n < 0) return out.toByteArray()
            if (out.size() + n > limit) return null
            out.write(buffer, 0, n)
        }
    }

    private fun decode(file: File, sizePx: Int): ImageBitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, bounds)
        val options = BitmapFactory.Options().apply { inSampleSize = sampleSize(bounds.outWidth, bounds.outHeight, sizePx) }
        return BitmapFactory.decodeFile(file.path, options)?.asImageBitmap()
    }
}
