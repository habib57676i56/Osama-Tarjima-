package com.example.data.local

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "videos")
data class VideoItemEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val uriString: String,
    val isRemoteUrl: Boolean,
    val durationMs: Long = 0L,
    val lastPositionMs: Long = 0L,
    val sourceLangCode: String = "auto",
    val targetLangCode: String = "ar",
    val addedAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "subtitle_segments",
    foreignKeys = [
        ForeignKey(
            entity = VideoItemEntity::class,
            parentColumns = ["id"],
            childColumns = ["videoId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("videoId"), Index(value = ["videoId", "startMs"], unique = true)]
)
data class SubtitleSegmentEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val videoId: Long,
    val startMs: Long,
    val endMs: Long,
    val detectedLangCode: String,
    val originalText: String,
    val translatedText: String,
    val targetLangCode: String,
    val speakerGenderCode: String = ""
)

@Entity(
    tableName = "custom_glossary",
    indices = [Index(value = ["sourceTerm", "sourceLangCode", "targetLangCode"], unique = true)]
)
data class CustomGlossaryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sourceTerm: String,
    val targetTranslation: String,
    val sourceLangCode: String,
    val targetLangCode: String,
    val createdAt: Long = System.currentTimeMillis()
)
