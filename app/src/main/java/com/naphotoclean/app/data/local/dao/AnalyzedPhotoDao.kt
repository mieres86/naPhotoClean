package com.naphotoclean.app.data.local.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import com.naphotoclean.app.data.local.entity.AnalyzedPhotoEntity
import kotlinx.coroutines.flow.Flow

data class CachedPhotoStamp(
    val mediaStoreId: Long,
    val dateModified: Long,
    val isAnalyzed: Boolean
)

@Dao
interface AnalyzedPhotoDao {

    @Upsert
    suspend fun upsertAll(items: List<AnalyzedPhotoEntity>)

    @Upsert
    suspend fun upsert(item: AnalyzedPhotoEntity)

    @Query("SELECT * FROM analyzed_photos WHERE mediaStoreId = :mediaStoreId LIMIT 1")
    suspend fun getById(mediaStoreId: Long): AnalyzedPhotoEntity?

    @Query("SELECT mediaStoreId, dateModified, isAnalyzed FROM analyzed_photos")
    suspend fun getAllStamps(): List<CachedPhotoStamp>

    @Query("SELECT mediaStoreId, dateModified, isAnalyzed FROM analyzed_photos WHERE bucketId IN (:bucketIds)")
    suspend fun getStampsByBuckets(bucketIds: List<String>): List<CachedPhotoStamp>

    @Query("SELECT * FROM analyzed_photos ORDER BY dateModified DESC")
    fun observeAll(): Flow<List<AnalyzedPhotoEntity>>

    @Query("SELECT * FROM analyzed_photos WHERE bucketId IN (:bucketIds) ORDER BY dateModified DESC")
    fun observeByBuckets(bucketIds: List<String>): Flow<List<AnalyzedPhotoEntity>>

    @Query("SELECT * FROM analyzed_photos WHERE hasPerson = 0 AND isAnalyzed = 1 ORDER BY sizeBytes DESC")
    fun observeWithoutPeople(): Flow<List<AnalyzedPhotoEntity>>

    @Query("SELECT * FROM analyzed_photos WHERE isBlurry = 1 AND isAnalyzed = 1 ORDER BY sharpnessScore ASC")
    fun observeBlurry(): Flow<List<AnalyzedPhotoEntity>>

    @Query("SELECT * FROM analyzed_photos WHERE isScreenshot = 1 ORDER BY dateModified DESC")
    fun observeScreenshots(): Flow<List<AnalyzedPhotoEntity>>

    @Query("SELECT * FROM analyzed_photos WHERE similarGroupId IS NOT NULL ORDER BY similarGroupId, sharpnessScore DESC")
    fun observeSimilarGrouped(): Flow<List<AnalyzedPhotoEntity>>

    @Query("DELETE FROM analyzed_photos WHERE mediaStoreId IN (:mediaStoreIds)")
    suspend fun deleteByIds(mediaStoreIds: List<Long>)

    @Query("DELETE FROM analyzed_photos")
    suspend fun clearAll()
}
