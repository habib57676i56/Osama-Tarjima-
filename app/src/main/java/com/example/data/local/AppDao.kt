package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface VideoDao {
    @Query("SELECT * FROM videos ORDER BY addedAt DESC")
    fun observeAllVideos(): Flow<List<VideoItemEntity>>

    @Query("SELECT * FROM videos WHERE id = :id LIMIT 1")
    suspend fun getVideoById(id: Long): VideoItemEntity?

    @Query("SELECT * FROM videos WHERE uriString = :uri LIMIT 1")
    suspend fun getVideoByUri(uri: String): VideoItemEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertVideo(video: VideoItemEntity): Long

    @Query("UPDATE videos SET lastPositionMs = :positionMs, durationMs = CASE WHEN :durationMs > 0 THEN :durationMs ELSE durationMs END WHERE id = :videoId")
    suspend fun updatePlaybackProgress(videoId: Long, positionMs: Long, durationMs: Long)

    @Query("UPDATE videos SET sourceLangCode = :sourceCode, targetLangCode = :targetCode WHERE id = :videoId")
    suspend fun updateLanguages(videoId: Long, sourceCode: String, targetCode: String)

    @Query("DELETE FROM videos WHERE id = :videoId")
    suspend fun deleteVideo(videoId: Long)
}

@Dao
interface SubtitleDao {
    @Query("SELECT * FROM subtitle_segments WHERE videoId = :videoId AND targetLangCode = :targetLangCode ORDER BY startMs ASC")
    fun observeSegments(videoId: Long, targetLangCode: String): Flow<List<SubtitleSegmentEntity>>

    @Query("SELECT * FROM subtitle_segments WHERE videoId = :videoId AND targetLangCode = :targetLangCode ORDER BY startMs ASC")
    suspend fun getSegmentsOnce(videoId: Long, targetLangCode: String): List<SubtitleSegmentEntity>

    @Query("SELECT COUNT(*) FROM subtitle_segments WHERE videoId = :videoId")
    suspend fun countSegments(videoId: Long): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSegment(segment: SubtitleSegmentEntity)

    @Query("DELETE FROM subtitle_segments WHERE videoId = :videoId AND targetLangCode = :targetLangCode")
    suspend fun clearSegmentsForTarget(videoId: Long, targetLangCode: String)
}

@Dao
interface GlossaryDao {
    @Query("SELECT * FROM custom_glossary ORDER BY createdAt DESC")
    fun observeGlossary(): Flow<List<CustomGlossaryEntity>>

    @Query("SELECT * FROM custom_glossary WHERE sourceLangCode = :sourceCode AND targetLangCode = :targetCode")
    suspend fun getEntriesForPair(sourceCode: String, targetCode: String): List<CustomGlossaryEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertEntry(entry: CustomGlossaryEntity)

    @Query("DELETE FROM custom_glossary WHERE id = :id")
    suspend fun deleteEntry(id: Long)
}
