package com.naphotoclean.app.data.mediastore

import android.content.ContentResolver
import android.content.ContentUris
import android.net.Uri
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

    private val imagesCollectionUri: Uri
        get() = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
        } else {
            MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        }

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
                    coverUri = Uri.parse(photo.contentUri)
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
            .sortedWith(
                compareByDescending<MediaFolder> { it.totalSizeBytes }
                    .thenByDescending { it.photoCount }
            )
    }

    /**
     * Queries photos from [MediaStore], optionally filtered to [bucketIds].
     * Passing null or empty [bucketIds] queries the entire gallery.
     *
     * Note: Avoids strict SQL filters like `IS_TRASHED = 0` or `IS_PENDING = 0` because
     * MediaStore already excludes pending/trashed rows by default and several OEMs store
     * NULL in those columns (which makes `= 0` evaluate to FALSE and drop all rows).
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
                add(MediaStore.Images.Media.IS_PENDING)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                add(MediaStore.Images.Media.IS_TRASHED)
            }
        }.toTypedArray()

        val activeBuckets = bucketIds?.filter { it.isNotBlank() }.orEmpty()
        val selection = if (activeBuckets.isNotEmpty()) {
            val placeholders = activeBuckets.joinToString(",") { "?" }
            "${MediaStore.Images.Media.BUCKET_ID} IN ($placeholders)"
        } else {
            null
        }
        val selectionArgs = activeBuckets.toTypedArray().takeIf { it.isNotEmpty() }
        val sortOrder = "${MediaStore.Images.Media.DATE_MODIFIED} DESC"

        val collectionUri = imagesCollectionUri
        val results = mutableListOf<PhotoItem>()
        contentResolver.query(
            collectionUri,
            projection,
            selection,
            selectionArgs,
            sortOrder
        )?.use { cursor ->
            val idCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media._ID)
            val nameCol = cursor.getColumnIndex(MediaStore.Images.Media.DISPLAY_NAME)
            val bucketIdCol = cursor.getColumnIndex(MediaStore.Images.Media.BUCKET_ID)
            val bucketNameCol = cursor.getColumnIndex(MediaStore.Images.Media.BUCKET_DISPLAY_NAME)
            val dateModCol = cursor.getColumnIndex(MediaStore.Images.Media.DATE_MODIFIED)
            val sizeCol = cursor.getColumnIndex(MediaStore.Images.Media.SIZE)
            val widthCol = cursor.getColumnIndex(MediaStore.Images.Media.WIDTH)
            val heightCol = cursor.getColumnIndex(MediaStore.Images.Media.HEIGHT)
            val relPathCol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                cursor.getColumnIndex(MediaStore.Images.Media.RELATIVE_PATH)
            } else {
                -1
            }
            val pendingCol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                cursor.getColumnIndex(MediaStore.Images.Media.IS_PENDING)
            } else {
                -1
            }
            val trashedCol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                cursor.getColumnIndex(MediaStore.Images.Media.IS_TRASHED)
            } else {
                -1
            }

            while (cursor.moveToNext()) {
                // Skip explicitly pending or trashed rows while treating NULL as active (0)
                if (pendingCol >= 0 && !cursor.isNull(pendingCol) && cursor.getInt(pendingCol) == 1) {
                    continue
                }
                if (trashedCol >= 0 && !cursor.isNull(trashedCol) && cursor.getInt(trashedCol) == 1) {
                    continue
                }

                val id = cursor.getLong(idCol)
                val uri = ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, id)
                val relativePath = if (relPathCol >= 0 && !cursor.isNull(relPathCol)) {
                    cursor.getString(relPathCol)
                } else {
                    null
                }
                val rawBucketId = if (bucketIdCol >= 0 && !cursor.isNull(bucketIdCol)) {
                    cursor.getString(bucketIdCol)
                } else {
                    null
                }
                val rawBucketName = if (bucketNameCol >= 0 && !cursor.isNull(bucketNameCol)) {
                    cursor.getString(bucketNameCol)
                } else {
                    null
                }

                val fallbackFolderName = relativePath
                    ?.trimEnd('/')
                    ?.substringAfterLast('/')
                    ?.takeIf { it.isNotBlank() }

                val bucketName = rawBucketName?.takeIf { it.isNotBlank() }
                    ?: fallbackFolderName
                    ?: UNKNOWN_BUCKET_NAME
                val bucketId = rawBucketId?.takeIf { it.isNotBlank() }
                    ?: bucketName.lowercase()

                val displayName = if (nameCol >= 0 && !cursor.isNull(nameCol)) {
                    cursor.getString(nameCol)
                } else {
                    "IMG_$id"
                }

                val dateModified = if (dateModCol >= 0 && !cursor.isNull(dateModCol)) {
                    cursor.getLong(dateModCol)
                } else {
                    0L
                }
                val sizeBytes = if (sizeCol >= 0 && !cursor.isNull(sizeCol)) {
                    cursor.getLong(sizeCol).coerceAtLeast(0L)
                } else {
                    0L
                }
                val width = if (widthCol >= 0 && !cursor.isNull(widthCol)) {
                    cursor.getInt(widthCol).coerceAtLeast(0)
                } else {
                    0
                }
                val height = if (heightCol >= 0 && !cursor.isNull(heightCol)) {
                    cursor.getInt(heightCol).coerceAtLeast(0)
                } else {
                    0
                }

                results += PhotoItem(
                    mediaStoreId = id,
                    contentUri = uri.toString(),
                    displayName = displayName,
                    bucketId = bucketId,
                    bucketName = bucketName,
                    dateModified = dateModified,
                    sizeBytes = sizeBytes,
                    width = width,
                    height = height,
                    relativePath = relativePath
                )
            }
        }
        results
    }

    /**
     * Queries photos currently in Android's system Trash (Android 11+ / API 30+).
     */
    suspend fun queryTrashedPhotos(): List<TrashedPhotoItem> = withContext(Dispatchers.IO) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            return@withContext emptyList()
        }

        val projection = arrayOf(
            MediaStore.Images.Media._ID,
            MediaStore.Images.Media.DISPLAY_NAME,
            MediaStore.Images.Media.BUCKET_DISPLAY_NAME,
            MediaStore.Images.Media.DATE_MODIFIED,
            MediaStore.Images.Media.DATE_EXPIRES,
            MediaStore.Images.Media.SIZE,
            MediaStore.Images.Media.WIDTH,
            MediaStore.Images.Media.HEIGHT
        )

        val queryArgs = android.os.Bundle().apply {
            putInt(MediaStore.QUERY_ARG_MATCH_TRASHED, MediaStore.MATCH_ONLY)
            putString(
                ContentResolver.QUERY_ARG_SQL_SORT_ORDER,
                "${MediaStore.Images.Media.DATE_MODIFIED} DESC"
            )
        }

        val results = mutableListOf<TrashedPhotoItem>()
        contentResolver.query(
            imagesCollectionUri,
            projection,
            queryArgs,
            null
        )?.use { cursor ->
            val idCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media._ID)
            val nameCol = cursor.getColumnIndex(MediaStore.Images.Media.DISPLAY_NAME)
            val bucketNameCol = cursor.getColumnIndex(MediaStore.Images.Media.BUCKET_DISPLAY_NAME)
            val dateModCol = cursor.getColumnIndex(MediaStore.Images.Media.DATE_MODIFIED)
            val dateExpCol = cursor.getColumnIndex(MediaStore.Images.Media.DATE_EXPIRES)
            val sizeCol = cursor.getColumnIndex(MediaStore.Images.Media.SIZE)
            val widthCol = cursor.getColumnIndex(MediaStore.Images.Media.WIDTH)
            val heightCol = cursor.getColumnIndex(MediaStore.Images.Media.HEIGHT)

            while (cursor.moveToNext()) {
                val id = cursor.getLong(idCol)
                val uri = ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, id)
                val displayName = if (nameCol >= 0 && !cursor.isNull(nameCol)) {
                    cursor.getString(nameCol)
                } else {
                    "IMG_$id"
                }
                val bucketName = if (bucketNameCol >= 0 && !cursor.isNull(bucketNameCol)) {
                    cursor.getString(bucketNameCol)?.takeIf { it.isNotBlank() } ?: UNKNOWN_BUCKET_NAME
                } else {
                    UNKNOWN_BUCKET_NAME
                }
                val dateModified = if (dateModCol >= 0 && !cursor.isNull(dateModCol)) {
                    cursor.getLong(dateModCol)
                } else {
                    0L
                }
                val dateExpires = if (dateExpCol >= 0 && !cursor.isNull(dateExpCol)) {
                    cursor.getLong(dateExpCol)
                } else {
                    null
                }
                val sizeBytes = if (sizeCol >= 0 && !cursor.isNull(sizeCol)) {
                    cursor.getLong(sizeCol).coerceAtLeast(0L)
                } else {
                    0L
                }
                val width = if (widthCol >= 0 && !cursor.isNull(widthCol)) {
                    cursor.getInt(widthCol).coerceAtLeast(0)
                } else {
                    0
                }
                val height = if (heightCol >= 0 && !cursor.isNull(heightCol)) {
                    cursor.getInt(heightCol).coerceAtLeast(0)
                } else {
                    0
                }

                results += TrashedPhotoItem(
                    mediaStoreId = id,
                    contentUri = uri.toString(),
                    displayName = displayName,
                    bucketName = bucketName,
                    dateModified = dateModified,
                    dateExpires = dateExpires,
                    sizeBytes = sizeBytes,
                    width = width,
                    height = height
                )
            }
        }
        results
    }

    private class FolderAccumulator(
        val bucketId: String,
        val displayName: String,
        val coverUri: Uri
    ) {
        var photoCount: Int = 0
        var totalSizeBytes: Long = 0L
    }

    companion object {
        const val UNKNOWN_BUCKET_ID = "unknown_bucket"
        const val UNKNOWN_BUCKET_NAME = "Sin carpeta"
    }
}
