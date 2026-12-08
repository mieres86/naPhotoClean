package com.naphotoclean.app.data.local.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import com.naphotoclean.app.data.local.entity.PhotoAnalysisEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface PhotoAnalysisDao {

    @Upsert
    suspend fun upsertAll(items: List<PhotoAnalysisEntity>)

    @Upsert
    suspend fun upsert(item: PhotoAnalysisEntity)

    @Query("SELECT * FROM photo_analysis WHERE mediaStoreId = :mediaStoreId LIMIT 1")
    suspend fun getById(mediaStoreId: Long): PhotoAnalysisEntity?

    @Query("SELECT * FROM photo_analysis WHERE bucketId IN (:bucketIds) ORDER BY dateModified DESC")
    fun observeByBuckets(bucketIds: List<String>): Flow<List<PhotoAnalysisEntity>>

    @Query("SELECT * FROM photo_analysis ORDER BY dateModified DESC")
    fun observeAll(): Flow<List<PhotoAnalysisEntity>>

    @Query("SELECT * FROM photo_analysis WHERE hasPeople = 0 ORDER BY sizeBytes DESC")
    fun observeWithoutPeople(): Flow<List<PhotoAnalysisEntity>>

    @Query("SELECT * FROM photo_analysis WHERE isBlurry = 1 ORDER BY sharpnessScore ASC")
    fun observeBlurry(): Flow<List<PhotoAnalysisEntity>>

    @Query("SELECT * FROM photo_analysis WHERE isScreenshot = 1 ORDER BY dateModified DESC")
    fun observeScreenshots(): Flow<List<PhotoAnalysisEntity>>

    @Query("DELETE FROM photo_analysis WHERE mediaStoreId IN (:mediaStoreIds)")
    suspend fun deleteByIds(mediaStoreIds: List<Long>)

    @Query("DELETE FROM photo_analysis")
    suspend fun clearAll()
}
