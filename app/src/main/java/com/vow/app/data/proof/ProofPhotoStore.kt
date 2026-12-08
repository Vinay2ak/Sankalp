package com.vow.app.data.proof

import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.content.FileProvider
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Proof photos are captured fresh with the camera (never picked from the gallery) straight
 * into app-private storage, and they never leave the device.
 */
@Singleton
class ProofPhotoStore @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    data class CaptureTarget(val file: File, val contentUri: Uri)

    private val dir: File get() = File(context.filesDir, DIR).apply { mkdirs() }

    fun newCaptureTarget(taskId: Long): CaptureTarget {
        val file = File(dir, "task_${taskId}_${System.currentTimeMillis()}.jpg")
        val uri = FileProvider.getUriForFile(context, "${context.packageName}$AUTHORITY_SUFFIX", file)
        return CaptureTarget(file, uri)
    }

    /** True when the camera actually wrote an image to [path]. Empty files are deleted. */
    fun isCaptured(path: String): Boolean {
        val file = File(path)
        if (file.isFile && file.length() > 0) return true
        file.delete()
        return false
    }

    fun toArtifactUri(path: String): String = Uri.fromFile(File(path)).toString()

    suspend fun loadThumbnail(artifactUri: String, maxPx: Int): ImageBitmap? = withContext(Dispatchers.IO) {
        val path = Uri.parse(artifactUri).path ?: return@withContext null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@withContext null
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= maxPx && bounds.outHeight / (sample * 2) >= maxPx) sample *= 2
        BitmapFactory.decodeFile(path, BitmapFactory.Options().apply { inSampleSize = sample })?.asImageBitmap()
    }

    companion object {
        const val DIR = "proofs"
        const val AUTHORITY_SUFFIX = ".proofs"
    }
}
