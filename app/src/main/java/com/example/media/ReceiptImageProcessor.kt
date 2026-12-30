package com.example.media

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.math.max
import kotlin.math.roundToInt

private const val MAX_UPLOAD_DIMENSION_PX = 1600
private const val MAX_THUMBNAIL_DIMENSION_PX = 360
private const val JPEG_QUALITY = 85

data class PreparedReceiptImage(
    val jpegBytes: ByteArray,
    val previewThumbnail: ImageBitmap,
)

data class ReceiptCaptureTarget(
    val uri: Uri,
    val file: File,
)

object ReceiptImageProcessor {

    fun createCameraCaptureTarget(context: Context): ReceiptCaptureTarget {
        val dir = File(context.cacheDir, "receipts").apply {
            if (!exists()) mkdirs()
        }
        val file = File.createTempFile("receipt_${System.currentTimeMillis()}_", ".jpg", dir)
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file,
        )
        return ReceiptCaptureTarget(uri = uri, file = file)
    }

    suspend fun loadAndPrepare(
        context: Context,
        uri: Uri,
    ): Result<PreparedReceiptImage> = withContext(Dispatchers.IO) {
        try {
            val resolver = context.contentResolver

            // 1. Read bounds first to avoid OOM on large camera photos
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            resolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, bounds)
            }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
                return@withContext Result.failure(IllegalArgumentException("تعذر قراءة صورة الفاتورة المختارة."))
            }

            // 2. Determine orientation from EXIF
            val orientation = try {
                resolver.openInputStream(uri)?.use { stream ->
                    ExifInterface(stream).getAttributeInt(
                        ExifInterface.TAG_ORIENTATION,
                        ExifInterface.ORIENTATION_NORMAL,
                    )
                } ?: ExifInterface.ORIENTATION_NORMAL
            } catch (_: Exception) {
                ExifInterface.ORIENTATION_NORMAL
            }

            // 3. Decode subsampled bitmap
            val decodeOptions = BitmapFactory.Options().apply {
                inSampleSize = calculateInSampleSize(bounds.outWidth, bounds.outHeight, MAX_UPLOAD_DIMENSION_PX)
            }
            val rawBitmap = resolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, decodeOptions)
            } ?: return@withContext Result.failure(IllegalStateException("تعذر فتح ملف الصورة."))

            // 4. Rotate if needed and scale down longest side cleanly
            val rotated = rotateIfNeeded(rawBitmap, orientation)
            if (rotated !== rawBitmap) rawBitmap.recycle()

            val uploadBitmap = scaleDownIfNeeded(rotated, MAX_UPLOAD_DIMENSION_PX)
            if (uploadBitmap !== rotated) rotated.recycle()

            // 5. Compress to JPEG bytes (well below Gemini's 20MB inline limit)
            val jpegStream = ByteArrayOutputStream()
            uploadBitmap.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, jpegStream)
            val jpegBytes = jpegStream.toByteArray()

            // 6. Keep a compact preview thumbnail for the review sheet
            val thumbBitmap = scaleDownIfNeeded(uploadBitmap, MAX_THUMBNAIL_DIMENSION_PX)
            val previewThumbnail = thumbBitmap.asImageBitmap()
            if (thumbBitmap !== uploadBitmap) {
                uploadBitmap.recycle()
            }

            Result.success(
                PreparedReceiptImage(
                    jpegBytes = jpegBytes,
                    previewThumbnail = previewThumbnail,
                )
            )
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun calculateInSampleSize(width: Int, height: Int, maxDim: Int): Int {
        var sample = 1
        val longest = max(width, height)
        while (longest / (sample * 2) >= maxDim) {
            sample *= 2
        }
        return sample
    }

    private fun rotateIfNeeded(bitmap: Bitmap, orientation: Int): Bitmap {
        val degrees = when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90f
            ExifInterface.ORIENTATION_ROTATE_180 -> 180f
            ExifInterface.ORIENTATION_ROTATE_270 -> 270f
            else -> 0f
        }
        if (degrees == 0f) return bitmap
        val matrix = Matrix().apply { postRotate(degrees) }
        return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
    }

    private fun scaleDownIfNeeded(bitmap: Bitmap, maxDim: Int): Bitmap {
        val longest = max(bitmap.width, bitmap.height)
        if (longest <= maxDim) return bitmap
        val ratio = maxDim.toFloat() / longest.toFloat()
        val newW = (bitmap.width * ratio).roundToInt().coerceAtLeast(1)
        val newH = (bitmap.height * ratio).roundToInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(bitmap, newW, newH, true)
    }
}
