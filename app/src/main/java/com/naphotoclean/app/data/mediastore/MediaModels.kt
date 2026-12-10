package com.naphotoclean.app.data.mediastore

import android.net.Uri

data class MediaFolder(
    val bucketId: String,
    val displayName: String,
    val photoCount: Int,
    val totalSizeBytes: Long,
    val coverUri: Uri? = null
)

data class PhotoItem(
    val mediaStoreId: Long,
    val contentUri: String,
    val displayName: String,
    val bucketId: String,
    val bucketName: String,
    val dateModified: Long,
    val sizeBytes: Long,
    val width: Int,
    val height: Int,
    val relativePath: String? = null
)

data class TrashedPhotoItem(
    val mediaStoreId: Long,
    val contentUri: String,
    val displayName: String,
    val bucketName: String,
    val dateModified: Long,
    val dateExpires: Long?,
    val sizeBytes: Long,
    val width: Int,
    val height: Int
)
