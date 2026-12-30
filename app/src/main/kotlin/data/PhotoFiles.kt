package io.github.abdelrahmanzaher74.karbona.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import androidx.core.content.FileProvider
import androidx.exifinterface.media.ExifInterface
import dagger.hilt.android.qualifiers.ApplicationContext
import io.github.abdelrahmanzaher74.karbona.core.sha256
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.max

/** Photos and signatures, in the app's own folder. A file's name is its SHA-256, on the phone and at the office. */
@Singleton
class PhotoFiles @Inject constructor(@ApplicationContext private val context: Context) {
    private val folder = File(context.filesDir, "photos").apply { mkdirs() }
    private val authority = "${context.packageName}.files"

    fun file(name: String) = File(folder, name)

    /** An empty place where the camera app may write one picture. */
    fun forCamera(): Uri {
        val file = File(context.cacheDir, "camera/${UUID.randomUUID()}.jpg").apply { parentFile?.mkdirs() }
        return FileProvider.getUriForFile(context, authority, file)
    }

    /**
     * Makes the picture small enough for a weak connection and keeps it. Drawing it again also leaves out
     * the place where it was taken. Null when it cannot be read.
     */
    suspend fun keep(uri: Uri): String? = withContext(Dispatchers.IO) {
        try {
            val turn = context.contentResolver.openInputStream(uri)?.use { ExifInterface(it).rotationDegrees } ?: 0
            val bitmap = decode(LONGEST) { context.contentResolver.openInputStream(uri) } ?: return@withContext null
            val small = scale(bitmap, turn)
            keep(ByteArrayOutputStream().also { small.compress(Bitmap.CompressFormat.JPEG, 80, it) }.toByteArray())
        } catch (_: IOException) {
            null
        } catch (_: SecurityException) {
            null
        } finally {
            if (uri.authority == authority) context.contentResolver.delete(uri, null, null)
        }
    }

    suspend fun keepSignature(bitmap: Bitmap): String = withContext(Dispatchers.IO) {
        keep(ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray())
    }

    /** The database hears about the file only after all of it is on the disk. */
    private fun keep(bytes: ByteArray): String {
        val name = sha256(bytes)
        val part = File(folder, "$name.part")
        part.outputStream().use { it.write(bytes); it.fd.sync() }
        if (!part.renameTo(file(name))) throw IOException("Could not keep the picture")
        return name
    }

    fun bitmap(name: String, longest: Int): Bitmap? = file(name).takeIf(File::exists)?.let { file -> decode(longest) { file.inputStream() } }

    fun deleteAll() {
        folder.listFiles()?.forEach(File::delete)
        for (temporary in listOf("reports", "camera")) File(context.cacheDir, temporary).deleteRecursively()
    }

    private fun scale(bitmap: Bitmap, turn: Int): Bitmap {
        val factor = minOf(1f, LONGEST.toFloat() / max(bitmap.width, bitmap.height))
        if (factor == 1f && turn == 0) return bitmap
        val matrix = Matrix().apply { postScale(factor, factor); postRotate(turn.toFloat()) }
        return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
    }

    private fun decode(longest: Int, open: () -> InputStream?): Bitmap? {
        val size = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        open()?.use { BitmapFactory.decodeStream(it, null, size) }
        if (size.outWidth <= 0) return null
        var sample = 1
        while (max(size.outWidth, size.outHeight) / (sample * 2) >= longest) sample *= 2
        return open()?.use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample }) }
    }

    private companion object {
        const val LONGEST = 1600
    }
}
