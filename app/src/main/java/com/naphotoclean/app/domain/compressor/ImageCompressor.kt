package com.naphotoclean.app.domain.compressor

import android.content.ContentResolver
import android.content.ContentValues
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.exifinterface.media.ExifInterface
import com.naphotoclean.app.data.local.entity.AnalyzedPhotoEntity
import com.naphotoclean.app.data.preferences.CompressionFormat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream

data class CompressionEstimate(
    val photoCount: Int,
    val originalTotalBytes: Long,
    val estimatedCompressedBytes: Long
) {
    val estimatedSavedBytes: Long
        get() = (originalTotalBytes - estimatedCompressedBytes).coerceAtLeast(0L)
}

data class CompressionBatchResult(
    val compressedCount: Int,
    val originalBytes: Long,
    val compressedBytes: Long,
    val originalPhotoIds: Set<Long>,
    val originalUrisToTrash: List<Uri>
) {
    val savedBytes: Long
        get() = (originalBytes - compressedBytes).coerceAtLeast(0L)
}

/**
 * On-device image compressor supporting JPEG and WebP with optional EXIF preservation.
 */
class ImageCompressor(
    private val contentResolver: ContentResolver
) {

    suspend fun estimateCompression(
        photos: List<AnalyzedPhotoEntity>,
        quality: Int,
        format: CompressionFormat
    ): CompressionEstimate = withContext(Dispatchers.IO) {
        if (photos.isEmpty()) {
            return@withContext CompressionEstimate(0, 0L, 0L)
        }
        val originalTotal = photos.sumOf { it.sizeBytes }
        // Sample up to 3 photos for a fast, realistic ratio estimate
        val sample = photos.take(3)
        var sampleOrig = 0L
        var sampleComp = 0L

        for (photo in sample) {
            val bitmap = decodeBitmap(Uri.parse(photo.contentUri)) ?: continue
            try {
                val out = ByteArrayOutputStream()
                bitmap.compress(toBitmapFormat(format), quality.coerceIn(40, 95), out)
                sampleOrig += photo.sizeBytes.coerceAtLeast(1L)
                sampleComp += out.size().toLong()
            } finally {
                if (!bitmap.isRecycled) bitmap.recycle()
            }
        }

        val estimatedCompressed = if (sampleOrig > 0L) {
            val ratio = (sampleComp.toDouble() / sampleOrig.toDouble()).coerceIn(0.1, 1.0)
            (originalTotal * ratio).toLong()
        } else {
            (originalTotal * (quality / 100.0)).toLong()
        }

        CompressionEstimate(
            photoCount = photos.size,
            originalTotalBytes = originalTotal,
            estimatedCompressedBytes = estimatedCompressed
        )
    }

    suspend fun compressAndSave(
        photos: List<AnalyzedPhotoEntity>,
        quality: Int,
        format: CompressionFormat,
        keepExif: Boolean
    ): CompressionBatchResult = withContext(Dispatchers.IO) {
        var compressedCount = 0
        var originalBytes = 0L
        var compressedBytes = 0L
        val originalIds = mutableSetOf<Long>()
        val originalUris = mutableListOf<Uri>()

        for (photo in photos) {
            val srcUri = Uri.parse(photo.contentUri)
            val bitmap = decodeBitmap(srcUri) ?: continue
            val exifSnapshot = if (keepExif && format == CompressionFormat.JPEG) {
                readExifTags(srcUri)
            } else {
                emptyMap()
            }

            try {
                val outBytes = ByteArrayOutputStream().use { baos ->
                    bitmap.compress(toBitmapFormat(format), quality.coerceIn(40, 95), baos)
                    baos.toByteArray()
                }
                if (outBytes.isEmpty()) continue

                val baseName = photo.displayName.substringBeforeLast('.')
                val newName = "${baseName}_compressed.${format.extension}"
                val values = ContentValues().apply {
                    put(MediaStore.Images.Media.DISPLAY_NAME, newName)
                    put(MediaStore.Images.Media.MIME_TYPE, format.mimeType)
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        put(
                            MediaStore.Images.Media.RELATIVE_PATH,
                            "${Environment.DIRECTORY_PICTURES}/naPhotoClean"
                        )
                        put(MediaStore.Images.Media.IS_PENDING, 1)
                    }
                }

                val destUri = contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                    ?: continue

                val written = runCatching {
                    contentResolver.openOutputStream(destUri)?.use { os ->
                        os.write(outBytes)
                    }
                    if (exifSnapshot.isNotEmpty()) {
                        writeExifTags(destUri, exifSnapshot)
                    }
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        val doneValues = ContentValues().apply {
                            put(MediaStore.Images.Media.IS_PENDING, 0)
                        }
                        contentResolver.update(destUri, doneValues, null, null)
                    }
                    true
                }.getOrDefault(false)

                if (written) {
                    compressedCount++
                    originalBytes += photo.sizeBytes
                    compressedBytes += outBytes.size.toLong()
                    originalIds += photo.mediaStoreId
                    originalUris += srcUri
                }
            } finally {
                if (!bitmap.isRecycled) bitmap.recycle()
            }
        }

        CompressionBatchResult(
            compressedCount = compressedCount,
            originalBytes = originalBytes,
            compressedBytes = compressedBytes,
            originalPhotoIds = originalIds,
            originalUrisToTrash = originalUris
        )
    }

    private fun decodeBitmap(uri: Uri): Bitmap? {
        return runCatching {
            contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream)
            }
        }.getOrNull()
    }

    private fun readExifTags(uri: Uri): Map<String, String> {
        return runCatching {
            contentResolver.openInputStream(uri)?.use { stream ->
                val exif = ExifInterface(stream)
                PRESERVED_EXIF_TAGS.mapNotNull { tag ->
                    exif.getAttribute(tag)?.let { value -> tag to value }
                }.toMap()
            } ?: emptyMap()
        }.getOrDefault(emptyMap())
    }

    private fun writeExifTags(uri: Uri, tags: Map<String, String>) {
        runCatching {
            contentResolver.openFileDescriptor(uri, "rw")?.use { pfd ->
                val exif = ExifInterface(pfd.fileDescriptor)
                for ((tag, value) in tags) {
                    exif.setAttribute(tag, value)
                }
                exif.saveAttributes()
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun toBitmapFormat(format: CompressionFormat): Bitmap.CompressFormat {
        return when (format) {
            CompressionFormat.JPEG -> Bitmap.CompressFormat.JPEG
            CompressionFormat.WEBP -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                Bitmap.CompressFormat.WEBP_LOSSY
            } else {
                Bitmap.CompressFormat.WEBP
            }
        }
    }

    companion object {
        private val PRESERVED_EXIF_TAGS = listOf(
            ExifInterface.TAG_DATETIME,
            ExifInterface.TAG_DATETIME_ORIGINAL,
            ExifInterface.TAG_MAKE,
            ExifInterface.TAG_MODEL,
            ExifInterface.TAG_ORIENTATION,
            ExifInterface.TAG_GPS_LATITUDE,
            ExifInterface.TAG_GPS_LATITUDE_REF,
            ExifInterface.TAG_GPS_LONGITUDE,
            ExifInterface.TAG_GPS_LONGITUDE_REF
        )
    }
}
