package com.naphotoclean.app.data.local.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Local Room cache for gallery photos keyed by [mediaStoreId] and [dateModified].
 * Avoids re-analyzing unchanged photos across scans and tracks review, session, and meme state.
 */
@Entity(
    tableName = "analyzed_photos",
    indices = [
        Index(value = ["bucketId"]),
        Index(value = ["similarGroupId"]),
        Index(value = ["isAnalyzed"]),
        Index(value = ["isReviewed"]),
        Index(value = ["isMeme"])
    ]
)
data class AnalyzedPhotoEntity(
    @PrimaryKey
    val mediaStoreId: Long,
    val contentUri: String,
    val displayName: String,
    val bucketId: String,
    val bucketName: String,
    val dateModified: Long,
    val sizeBytes: Long,
    val width: Int = 0,
    val height: Int = 0,
    val dHash: Long? = null,
    val sharpnessScore: Double? = null,
    val hasPerson: Boolean? = null,
    val faceCount: Int = 0,
    val isScreenshot: Boolean = false,
    val isBlurry: Boolean = false,
    val similarGroupId: String? = null,
    val isAnalyzed: Boolean = false,
    val analyzedAt: Long? = null,
    val isReviewed: Boolean = false,
    val analysisSessionId: Long = 0L,
    val isMeme: Boolean = false,
    val memeScore: Int = 0,
    val memeAnalyzed: Boolean = false
)
