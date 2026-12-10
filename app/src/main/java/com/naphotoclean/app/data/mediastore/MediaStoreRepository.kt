package com.naphotoclean.app.data.mediastore

import android.content.ContentResolver
import android.content.ContentUris
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import com.naphotoclean.app.data.local.entity.MediaType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Queries device images and videos from Android [MediaStore] using Scoped Storage APIs.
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

    private val videosCollectionUri: Uri
        get() = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
        } else {
            MediaStore.Video.Media.EXTERNAL_CONTENT_URI
        }

    /**
     * Loads all media folders (photos + videos) grouped by BUCKET_ID and BUCKET_DISPLAY_NAME,
     * ordered by total storage used descending.
     */
    suspend fun loadFolders(): List<MediaFolder> = withContext(Dispatchers.IO) {
        val items = queryPhotos(bucketIds = null)
        val grouped = LinkedHashMap<String, FolderAccumulator>()

        for (item in items) {
            val acc = grouped.getOrPut(item.bucketId) {
                FolderAccumulator(
                    bucketId = item.bucketId,
                    displayName = item.bucketName,
                    coverUri = Uri.parse(item.contentUri)
                )
            }
            acc.totalCount += 1
            if (item.mediaType == MediaType.VIDEO) {
                acc.videoCount += 1
            }
            acc.totalSizeBytes += item.sizeBytes
        }

        grouped.values
            .map { acc ->
                MediaFolder(
                    bucketId = acc.bucketId,
                    displayName = acc.displayName,
                    photoCount = acc.totalCount,
                    totalSizeBytes = acc.totalSizeBytes,
                    coverUri = acc.coverUri,
                    videoCount = acc.videoCount
                )
            }
            .sortedWith(
                compareByDescending<MediaFolder> { it.totalSizeBytes }
                    .thenByDescending { it.photoCount }
            )
    }

    /**
     * Queries photos and videos from [MediaStore], optionally filtered to [bucketIds].
     * Passing null or empty [bucketIds] queries the entire gallery.
     */
    suspend fun queryPhotos(
        bucketIds: Set<String>? = null,
        includeVideos: Boolean = true
    ): List<PhotoItem> = withContext(Dispatchers.IO) {
        val images = queryCollection(
            collectionUri = imagesCollectionUri,
            baseContentUri = MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
            mediaType = MediaType.PHOTO,
            bucketIds = bucketIds
        )
        val videos = if (includeVideos) {
            queryCollection(
                collectionUri = videosCollectionUri,
                baseContentUri = MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
                mediaType = MediaType.VIDEO,
                bucketIds = bucketIds
            )
        } else {
            emptyList()
        }

        (images + videos).sortedWith(
            compareByDescending<PhotoItem> { it.dateModified }
                .thenByDescending { it.mediaStoreId }
        )
    }

    private fun queryCollection(
        collectionUri: Uri,
        baseContentUri: Uri,
        mediaType: String,
        bucketIds: Set<String>?
    ): List<PhotoItem> {
        val projection = buildList {
            add(MediaStore.MediaColumns._ID)
            add(MediaStore.MediaColumns.DISPLAY_NAME)
            add(MediaStore.MediaColumns.BUCKET_ID)
            add(MediaStore.MediaColumns.BUCKET_DISPLAY_NAME)
            add(MediaStore.MediaColumns.DATE_MODIFIED)
            add(MediaStore.MediaColumns.DATE_TAKEN)
            add(MediaStore.MediaColumns.SIZE)
            add(MediaStore.MediaColumns.WIDTH)
            add(MediaStore.MediaColumns.HEIGHT)
            if (mediaType == MediaType.VIDEO) {
                add(MediaStore.Video.Media.DURATION)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                add(MediaStore.MediaColumns.RELATIVE_PATH)
                add(MediaStore.MediaColumns.IS_PENDING)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                add(MediaStore.MediaColumns.IS_TRASHED)
            }
        }.toTypedArray()

        val activeBuckets = bucketIds?.filter { it.isNotBlank() }.orEmpty()
        val selection = if (activeBuckets.isNotEmpty()) {
            val placeholders = activeBuckets.joinToString(",") { "?" }
            "${MediaStore.MediaColumns.BUCKET_ID} IN ($placeholders)"
        } else {
            null
        }
        val selectionArgs = activeBuckets.toTypedArray().takeIf { it.isNotEmpty() }
        val sortOrder = "${MediaStore.MediaColumns.DATE_MODIFIED} DESC"

        val results = mutableListOf<PhotoItem>()
        runCatching {
            contentResolver.query(
                collectionUri,
                projection,
                selection,
                selectionArgs,
                sortOrder
            )?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns._ID)
                val nameCol = cursor.getColumnIndex(MediaStore.MediaColumns.DISPLAY_NAME)
                val bucketIdCol = cursor.getColumnIndex(MediaStore.MediaColumns.BUCKET_ID)
                val bucketNameCol = cursor.getColumnIndex(MediaStore.MediaColumns.BUCKET_DISPLAY_NAME)
                val dateModCol = cursor.getColumnIndex(MediaStore.MediaColumns.DATE_MODIFIED)
                val dateTakenCol = cursor.getColumnIndex(MediaStore.MediaColumns.DATE_TAKEN)
                val sizeCol = cursor.getColumnIndex(MediaStore.MediaColumns.SIZE)
                val widthCol = cursor.getColumnIndex(MediaStore.MediaColumns.WIDTH)
                val heightCol = cursor.getColumnIndex(MediaStore.MediaColumns.HEIGHT)
                val durationCol = if (mediaType == MediaType.VIDEO) {
                    cursor.getColumnIndex(MediaStore.Video.Media.DURATION)
                } else {
                    -1
                }
                val relPathCol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    cursor.getColumnIndex(MediaStore.MediaColumns.RELATIVE_PATH)
                } else {
                    -1
                }
                val pendingCol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    cursor.getColumnIndex(MediaStore.MediaColumns.IS_PENDING)
                } else {
                    -1
                }
                val trashedCol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    cursor.getColumnIndex(MediaStore.MediaColumns.IS_TRASHED)
                } else {
                    -1
                }

                while (cursor.moveToNext()) {
                    if (pendingCol >= 0 && !cursor.isNull(pendingCol) && cursor.getInt(pendingCol) == 1) {
                        continue
                    }
                    if (trashedCol >= 0 && !cursor.isNull(trashedCol) && cursor.getInt(trashedCol) == 1) {
                        continue
                    }

                    val id = cursor.getLong(idCol)
                    val uri = ContentUris.withAppendedId(baseContentUri, id)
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
                        if (mediaType == MediaType.VIDEO) "VID_$id" else "IMG_$id"
                    }

                    val dateModified = if (dateModCol >= 0 && !cursor.isNull(dateModCol)) {
                        cursor.getLong(dateModCol)
                    } else {
                        0L
                    }
                    val dateTaken = if (dateTakenCol >= 0 && !cursor.isNull(dateTakenCol)) {
                        cursor.getLong(dateTakenCol)
                    } else {
                        dateModified * 1000L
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
                    val durationMs = if (durationCol >= 0 && !cursor.isNull(durationCol)) {
                        cursor.getLong(durationCol).coerceAtLeast(0L)
                    } else {
                        0L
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
                        relativePath = relativePath,
                        mediaType = mediaType,
                        durationMs = durationMs,
                        dateTaken = dateTaken
                    )
                }
            }
        }
        return results
    }

    /**
     * Queries photos and videos currently in Android's system Trash (Android 11+ / API 30+).
     */
    suspend fun queryTrashedPhotos(): List<TrashedPhotoItem> = withContext(Dispatchers.IO) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            return@withContext emptyList()
        }

        val trashedImages = queryTrashedCollection(
            collectionUri = imagesCollectionUri,
            baseContentUri = MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
            mediaType = MediaType.PHOTO
        )
        val trashedVideos = queryTrashedCollection(
            collectionUri = videosCollectionUri,
            baseContentUri = MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
            mediaType = MediaType.VIDEO
        )

        (trashedImages + trashedVideos).sortedByDescending { it.dateModified }
    }

    private fun queryTrashedCollection(
        collectionUri: Uri,
        baseContentUri: Uri,
        mediaType: String
    ): List<TrashedPhotoItem> {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return emptyList()

        val projection = arrayOf(
            MediaStore.MediaColumns._ID,
            MediaStore.MediaColumns.DISPLAY_NAME,
            MediaStore.MediaColumns.BUCKET_DISPLAY_NAME,
            MediaStore.MediaColumns.DATE_MODIFIED,
            MediaStore.MediaColumns.DATE_EXPIRES,
            MediaStore.MediaColumns.SIZE,
            MediaStore.MediaColumns.WIDTH,
            MediaStore.MediaColumns.HEIGHT
        )

        val queryArgs = Bundle().apply {
            putInt(MediaStore.QUERY_ARG_MATCH_TRASHED, MediaStore.MATCH_ONLY)
            putString(
                ContentResolver.QUERY_ARG_SQL_SORT_ORDER,
                "${MediaStore.MediaColumns.DATE_MODIFIED} DESC"
            )
        }

        val results = mutableListOf<TrashedPhotoItem>()
        runCatching {
            contentResolver.query(
                collectionUri,
                projection,
                queryArgs,
                null
            )?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns._ID)
                val nameCol = cursor.getColumnIndex(MediaStore.MediaColumns.DISPLAY_NAME)
                val bucketNameCol = cursor.getColumnIndex(MediaStore.MediaColumns.BUCKET_DISPLAY_NAME)
                val dateModCol = cursor.getColumnIndex(MediaStore.MediaColumns.DATE_MODIFIED)
                val dateExpCol = cursor.getColumnIndex(MediaStore.MediaColumns.DATE_EXPIRES)
                val sizeCol = cursor.getColumnIndex(MediaStore.MediaColumns.SIZE)
                val widthCol = cursor.getColumnIndex(MediaStore.MediaColumns.WIDTH)
                val heightCol = cursor.getColumnIndex(MediaStore.MediaColumns.HEIGHT)

                while (cursor.moveToNext()) {
                    val id = cursor.getLong(idCol)
                    val uri = ContentUris.withAppendedId(baseContentUri, id)
                    val displayName = if (nameCol >= 0 && !cursor.isNull(nameCol)) {
                        cursor.getString(nameCol)
                    } else {
                        if (mediaType == MediaType.VIDEO) "VID_$id" else "IMG_$id"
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
                        height = height,
                        mediaType = mediaType
                    )
                }
            }
        }
        return results
    }

    private class FolderAccumulator(
        val bucketId: String,
        val displayName: String,
        val coverUri: Uri
    ) {
        var totalCount: Int = 0
        var videoCount: Int = 0
        var totalSizeBytes: Long = 0L
    }

    companion object {
        const val UNKNOWN_BUCKET_ID = "unknown_bucket"
        const val UNKNOWN_BUCKET_NAME = "Sin carpeta"
    }
}
