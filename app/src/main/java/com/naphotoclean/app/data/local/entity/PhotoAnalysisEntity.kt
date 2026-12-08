package com.naphotoclean.app.data.local.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Cached on-device analysis metadata for a gallery photo, keyed by MediaStore ID
 * and invalidated when [dateModified] changes.
 */
@Entity(
    tableName = "photo_analysis",
    indices = [
        Index(value = ["bucketId"]),
        Index(value = ["similarityGroupId"])
    ]
)
data class PhotoAnalysisEntity(
    @PrimaryKey
    val mediaStoreId: Long,
    val contentUri: String,
    val displayName: String,
    val bucketId: String,
    val bucketName: String,
    val dateModified: Long,
    val sizeBytes: Long,
    val width: Int,
    val height: Int,
    val dHash: Long,
    val sharpnessScore: Double,
    val hasPeople: Boolean,
    val faceCount: Int,
    val isScreenshot: Boolean,
    val isBlurry: Boolean,
    val similarityGroupId: String? = null,
    val analyzedAt: Long = System.currentTimeMillis()
)
