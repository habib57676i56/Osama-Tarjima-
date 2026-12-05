package com.example.data.local

import kotlinx.coroutines.flow.Flow

class VideoRepository(
    private val videoDao: VideoDao,
    private val subtitleDao: SubtitleDao,
    private val glossaryDao: GlossaryDao
) {
    val allVideos: Flow<List<VideoItemEntity>> = videoDao.observeAllVideos()
    val allGlossaryEntries: Flow<List<CustomGlossaryEntity>> = glossaryDao.observeGlossary()

    fun observeSubtitles(videoId: Long, targetLangCode: String): Flow<List<SubtitleSegmentEntity>> =
        subtitleDao.observeSegments(videoId, targetLangCode)

    suspend fun getSubtitlesOnce(videoId: Long, targetLangCode: String): List<SubtitleSegmentEntity> =
        subtitleDao.getSegmentsOnce(videoId, targetLangCode)

    suspend fun getVideoById(id: Long): VideoItemEntity? = videoDao.getVideoById(id)

    suspend fun addOrOpenVideo(
        title: String,
        uriString: String,
        isRemoteUrl: Boolean,
        sourceLangCode: String,
        targetLangCode: String
    ): VideoItemEntity {
        val existing = videoDao.getVideoByUri(uriString)
        if (existing != null) {
            return existing
        }
        val newEntity = VideoItemEntity(
            title = title,
            uriString = uriString,
            isRemoteUrl = isRemoteUrl,
            sourceLangCode = sourceLangCode,
            targetLangCode = targetLangCode
        )
        val id = videoDao.upsertVideo(newEntity)
        return newEntity.copy(id = id)
    }

    suspend fun updatePlaybackProgress(videoId: Long, positionMs: Long, durationMs: Long) {
        videoDao.updatePlaybackProgress(videoId, positionMs, durationMs)
    }

    suspend fun updateVideoLanguages(videoId: Long, sourceCode: String, targetCode: String) {
        videoDao.updateLanguages(videoId, sourceCode, targetCode)
    }

    suspend fun deleteVideo(videoId: Long) {
        videoDao.deleteVideo(videoId)
    }

    suspend fun saveSegment(segment: SubtitleSegmentEntity) {
        subtitleDao.upsertSegment(segment)
    }

    suspend fun clearSubtitles(videoId: Long, targetLangCode: String) {
        subtitleDao.clearSegmentsForTarget(videoId, targetLangCode)
    }

    suspend fun addGlossaryEntry(
        sourceTerm: String,
        targetTranslation: String,
        sourceLangCode: String,
        targetLangCode: String
    ) {
        glossaryDao.upsertEntry(
            CustomGlossaryEntity(
                sourceTerm = sourceTerm.trim(),
                targetTranslation = targetTranslation.trim(),
                sourceLangCode = sourceLangCode,
                targetLangCode = targetLangCode
            )
        )
    }

    suspend fun deleteGlossaryEntry(id: Long) {
        glossaryDao.deleteEntry(id)
    }

    suspend fun getGlossaryForPair(sourceCode: String, targetCode: String): List<CustomGlossaryEntity> =
        glossaryDao.getEntriesForPair(sourceCode, targetCode)
}
