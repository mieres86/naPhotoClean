package com.naphotoclean.app.data.mediastore

import android.content.ContentResolver
import android.content.ContentUris
import android.os.Build
import android.provider.MediaStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Queries device images from Android [MediaStore] using Scoped Storage APIs.
 */
class MediaStoreRepository(
    private val contentResolver: ContentResolver
) {

    /**
     * Loads all image folders grouped by [MediaStore.Images.Media.BUCKET_ID] and
     * [MediaStore.Images.Media.BUCKET_DISPLAY_NAME], ordered by total storage used descending.
     */
    suspend fun loadFolders(): List<MediaFolder> = withContext(Dispatchers.IO) {
        val photos = queryPhotos(bucketIds = null)
        val grouped = LinkedHashMap<String, FolderAccumulator>()

        for (photo in photos) {
            val acc = grouped.getOrPut(photo.bucketId) {
                FolderAccumulator(
                    bucketId = photo.bucketId,
                    displayName = photo.bucketName,
                    coverUri = android.net.Uri.parse(photo.contentUri)
                )
            }
            acc.photoCount += 1
            acc.totalSizeBytes += photo.sizeBytes
        }

        grouped.values
            .map { acc ->
                MediaFolder(
                    bucketId = acc.bucketId,
                    displayName = acc.displayName,
                    photoCount = acc.photoCount,
                    totalSizeBytes = acc.totalSizeBytes,
                    coverUri = acc.coverUri
                )
            }
            .sortedWith(compareByDescending<MediaFolder> { it.totalSizeBytes }.thenByDescending { it.photoCount })
    }

    /**
     * Queries photos from [MediaStore], optionally filtered to [bucketIds].
     * Passing null or empty [bucketIds] queries the entire gallery.
     */
    suspend fun queryPhotos(bucketIds: Set<String>? = null): List<PhotoItem> = withContext(Dispatchers.IO) {
        val projection = buildList {
            add(MediaStore.Images.Media._ID)
            add(MediaStore.Images.Media.DISPLAY_NAME)
            add(MediaStore.Images.Media.BUCKET_ID)
            add(MediaStore.Images.Media.BUCKET_DISPLAY_NAME)
            add(MediaStore.Images.Media.DATE_MODIFIED)
            add(MediaStore.Images.Media.SIZE)
            add(MediaStore.Images.Media.WIDTH)
            add(MediaStore.Images.Media.HEIGHT)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                add(MediaStore.Images.Media.RELATIVE_PATH)
            }
        }.toTypedArray()

        val selectionParts = mutableListOf<String>()
        val selectionArgs = mutableListOf<String>()

        // Exclude zero-byte / pending items
        selectionParts += "${MediaStore.Images.Media.SIZE} > 0"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            selectionParts += "${MediaStore.Images.Media.IS_PENDING} = 0"
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            selectionParts += "${MediaStore.Images.Media.IS_TRASHED} = 0"
        }

        val activeBuckets = bucketIds?.filter { it.isNotBlank() }.orEmpty()
        if (activeBuckets.isNotEmpty()) {
            val placeholders = activeBuckets.joinToString(",") { "?" }
            selectionParts += "${MediaStore.Images.Media.BUCKET_ID} IN ($placeholders)"
            selectionArgs += activeBuckets
        }

        val selection = selectionParts.joinToString(" AND ")
        val sortOrder = "${MediaStore.Images.Media.DATE_MODIFIED} DESC"

        val results = mutableListOf<PhotoItem>()
        contentResolver.query(
            MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
            projection,
            selection,
            selectionArgs.toTypedArray().takeIf { it.isNotEmpty() },
            sortOrder
        )?.use { cursor ->
            val idCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media._ID)
            val nameCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.DISPLAY_NAME)
            val bucketIdCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.BUCKET_ID)
            val bucketNameCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.BUCKET_DISPLAY_NAME)
            val dateModCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.DATE_MODIFIED)
            val sizeCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.SIZE)
            val widthCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.WIDTH)
            val heightCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.HEIGHT)
            val relPathCol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                cursor.getColumnIndex(MediaStore.Images.Media.RELATIVE_PATH)
            } else {
                -1
            }

            while (cursor.moveToNext()) {
                val id = cursor.getLong(idCol)
                val uri = ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, id)
                val bucketId = cursor.getString(bucketIdCol)?.takeIf { it.isNotBlank() } ?: UNKNOWN_BUCKET_ID
                val bucketName = cursor.getString(bucketNameCol)?.takeIf { it.isNotBlank() } ?: UNKNOWN_BUCKET_NAME
                val displayName = cursor.getString(nameCol) ?: "IMG_$id"
                val relativePath = if (relPathCol >= 0) cursor.getString(relPathCol) else null

                results += PhotoItem(
                    mediaStoreId = id,
                    contentUri = uri.toString(),
                    displayName = displayName,
                    bucketId = bucketId,
                    bucketName = bucketName,
                    dateModified = cursor.getLong(dateModCol),
                    sizeBytes = cursor.getLong(sizeCol).coerceAtLeast(0L),
                    width = cursor.getInt(widthCol).coerceAtLeast(0),
                    height = cursor.getInt(heightCol).coerceAtLeast(0),
                    relativePath = relativePath
                )
            }
        }
        results
    }

    private class FolderAccumulator(
        val bucketId: String,
        val displayName: String,
        val coverUri: android.net.Uri
    ) {
        var photoCount: Int = 0
        var totalSizeBytes: Long = 0L
    }

    companion object {
        const val UNKNOWN_BUCKET_ID = "unknown_bucket"
        const val UNKNOWN_BUCKET_NAME = "Sin carpeta"
    }
}
