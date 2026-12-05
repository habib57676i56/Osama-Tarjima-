package com.example

import com.example.data.local.SubtitleSegmentEntity
import com.example.engine.SrtExporter
import com.example.engine.StreamHeaderStore
import com.example.model.AppUiLanguage
import com.example.model.ModelCatalog
import com.example.model.SourceLanguage
import com.example.model.TargetLanguage
import com.example.model.VoiceGender
import com.example.ui.strings.stringsFor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ExampleUnitTest {

    @Test
    fun supportedLanguages_areStrictlyArabicEnglishRussian() {
        assertEquals(3, TargetLanguage.entries.size)
        assertEquals(TargetLanguage.ARABIC, TargetLanguage.fromCode("ar"))
        assertEquals(TargetLanguage.ENGLISH, TargetLanguage.fromCode("en"))
        assertEquals(TargetLanguage.RUSSIAN, TargetLanguage.fromCode("ru"))
        assertNull(TargetLanguage.fromCode("fr"))
        assertEquals(4, SourceLanguage.entries.size) // AUTO + AR + EN + RU
    }

    @Test
    fun srtExporter_formatsTimestampsAndBilingualBlocks() {
        val segs = listOf(
            SubtitleSegmentEntity(
                id = 1,
                videoId = 10,
                startMs = 0L,
                endMs = 6000L,
                detectedLangCode = "en",
                originalText = "Hello world",
                translatedText = "مرحباً بالعالم",
                targetLangCode = "ar"
            )
        )
        val srt = SrtExporter.toSrtString(segs, includeOriginal = true)
        assertTrue(srt.contains("00:00:00,000 --> 00:00:06,000"))
        assertTrue(srt.contains("مرحباً بالعالم"))
        assertTrue(srt.contains("Hello world"))
    }

    @Test
    fun modelCatalog_hasValidOpenSourceModelsForAllThreeLanguages() {
        assertTrue(ModelCatalog.whisperModels.size == 3)
        assertTrue(ModelCatalog.mlKitLanguagePacks.size == 3)
        assertNotNull(ModelCatalog.findPiperVoice(TargetLanguage.ARABIC, VoiceGender.MALE))
        assertNotNull(ModelCatalog.findPiperVoice(TargetLanguage.ENGLISH, VoiceGender.FEMALE))
        assertNotNull(ModelCatalog.findPiperVoice(TargetLanguage.ENGLISH, VoiceGender.MALE))
        assertNotNull(ModelCatalog.findPiperVoice(TargetLanguage.RUSSIAN, VoiceGender.FEMALE))
        assertNotNull(ModelCatalog.findPiperVoice(TargetLanguage.RUSSIAN, VoiceGender.MALE))
    }

    @Test
    fun localization_supportsArabicEnglishRussian() {
        assertTrue(AppUiLanguage.AR.isRtl)
        assertEquals("OSAMA TRANSLATE", stringsFor(AppUiLanguage.AR).appName)
        assertEquals("OSAMA TRANSLATE", stringsFor(AppUiLanguage.EN).appName)
        assertEquals("OSAMA TRANSLATE", stringsFor(AppUiLanguage.RU).appName)
    }

    @Test
    fun streamHeaderStore_detectsVideoStreamsAndPreservesHeaders() {
        assertTrue(StreamHeaderStore.isLikelyVideoStreamUrl("https://cdn.example.com/movie.mp4?token=123"))
        assertTrue(StreamHeaderStore.isLikelyVideoStreamUrl("https://cdn.example.com/live/index.m3u8"))
        assertTrue(StreamHeaderStore.isHlsUrl("https://cdn.example.com/live/index.m3u8?v=1"))
        assertFalse(StreamHeaderStore.isLikelyVideoStreamUrl("https://cdn.example.com/thumb.jpg"))
        assertFalse(StreamHeaderStore.isLikelyVideoStreamUrl("blob:https://example.com/1234"))
        assertTrue(StreamHeaderStore.isLikelyAdUrl("https://googleads.g.doubleclick.net/pagead/ad.mp4"))
        assertFalse(StreamHeaderStore.isLikelyVideoStreamUrl("https://googleads.g.doubleclick.net/pagead/ad.mp4"))

        val url = "https://cdn.example.com/clip.mp4"
        StreamHeaderStore.putHeaders(url, mapOf("Referer" to "https://example.com/", "Cookie" to "a=b"))
        val loaded = StreamHeaderStore.getHeaders(url)
        assertEquals("https://example.com/", loaded["Referer"])
        assertEquals("a=b", loaded["Cookie"])
        assertTrue(loaded.containsKey("User-Agent"))
    }
}
