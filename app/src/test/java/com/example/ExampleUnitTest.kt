package com.example

import com.example.data.local.SubtitleSegmentEntity
import com.example.engine.AudioExtractorEngine
import com.example.engine.OfflineDubbingEngine
import com.example.engine.OfflineTranslationEngine
import com.example.engine.SpeakerAudioAnalyzer
import com.example.engine.SrtExporter
import com.example.engine.StreamHeaderStore
import com.example.engine.WhisperAsrEngine
import com.example.model.AppPreferences
import com.example.model.AppUiLanguage
import com.example.model.ModelCatalog
import com.example.model.SourceLanguage
import com.example.model.SubtitleStyle
import com.example.model.TargetLanguage
import com.example.model.VoiceGender
import com.example.model.WhisperTier
import com.example.ui.components.computeSubtitleDragFraction
import com.example.ui.screens.isLikelyVideoPageUrl
import com.example.ui.screens.normalizeBrowserUrlOrSearch
import com.example.ui.strings.stringsFor
import kotlin.math.PI
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ExampleUnitTest {

    @Test
    fun supportedLanguages_includeArabicEnglishRussianTurkish() {
        assertEquals(4, TargetLanguage.entries.size)
        assertEquals(TargetLanguage.ARABIC, TargetLanguage.fromCode("ar"))
        assertEquals(TargetLanguage.ENGLISH, TargetLanguage.fromCode("en"))
        assertEquals(TargetLanguage.RUSSIAN, TargetLanguage.fromCode("ru"))
        assertEquals(TargetLanguage.TURKISH, TargetLanguage.fromCode("tr"))
        assertNull(TargetLanguage.fromCode("fr"))
        assertEquals(5, SourceLanguage.entries.size) // AUTO + AR + EN + RU + TR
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
    fun modelCatalog_hasValidOpenSourceModelsForAllSupportedLanguages() {
        assertEquals(5, ModelCatalog.whisperModels.size)
        assertEquals(5, WhisperTier.entries.size)
        assertEquals(4, ModelCatalog.mlKitLanguagePacks.size)

        val arFemale = ModelCatalog.findPiperVoice(TargetLanguage.ARABIC, VoiceGender.FEMALE)
        assertNotNull(arFemale)
        assertEquals("piper-ar-female", arFemale?.id)

        assertNotNull(ModelCatalog.findPiperVoice(TargetLanguage.ARABIC, VoiceGender.MALE))
        assertNotNull(ModelCatalog.findPiperVoice(TargetLanguage.ENGLISH, VoiceGender.FEMALE))
        assertNotNull(ModelCatalog.findPiperVoice(TargetLanguage.ENGLISH, VoiceGender.MALE))
        assertNotNull(ModelCatalog.findPiperVoice(TargetLanguage.RUSSIAN, VoiceGender.FEMALE))
        assertNotNull(ModelCatalog.findPiperVoice(TargetLanguage.RUSSIAN, VoiceGender.MALE))
        assertNotNull(ModelCatalog.findPiperVoice(TargetLanguage.TURKISH, VoiceGender.FEMALE))
        assertNotNull(ModelCatalog.findPiperVoice(TargetLanguage.TURKISH, VoiceGender.MALE))

        val hdPref = ModelCatalog.findBestInstalledPiperVoice(TargetLanguage.ENGLISH, VoiceGender.FEMALE) {
            it.id == "piper-en-female-hd" || it.id == "piper-en-female"
        }
        assertEquals("piper-en-female-hd", hdPref?.id)
    }

    @Test
    fun audioNormalization_boostsQuietSpeechWithoutClipping() {
        val quiet = FloatArray(1600) { i -> if (i % 2 == 0) 0.012f else -0.008f }
        val normalized = AudioExtractorEngine.normalizeSpeechAudio(quiet)
        val rmsBefore = AudioExtractorEngine.computeRms(quiet)
        val rmsAfter = AudioExtractorEngine.computeRms(normalized)
        assertTrue(rmsAfter > rmsBefore * 2f)
        assertTrue(normalized.all { it in -0.96f..0.96f })
    }

    @Test
    fun whisperCleanupAndTranslationHelpers_preserveAccuracyAndBoundaries() {
        assertEquals("", WhisperAsrEngine.cleanTranscriptionArtifacts("[BLANK_AUDIO]"))
        assertEquals("", WhisperAsrEngine.cleanTranscriptionArtifacts("Thanks for watching!"))
        assertEquals(
            "wait wait",
            WhisperAsrEngine.cleanTranscriptionArtifacts("wait wait wait wait wait")
        )
        assertEquals("Hello friend", WhisperAsrEngine.cleanTranscriptionArtifacts("Hello [music] friend"))

        assertEquals(TargetLanguage.ARABIC, OfflineTranslationEngine.detectScriptLanguage("أهلاً"))
        assertEquals(TargetLanguage.RUSSIAN, OfflineTranslationEngine.detectScriptLanguage("да"))
        assertEquals(TargetLanguage.TURKISH, OfflineTranslationEngine.detectScriptLanguage("Merhaba nasılsınız çok güzel"))
        assertNull(OfflineTranslationEngine.detectScriptLanguage("Hello world"))

        val terms = listOf("ass" to "حمار", "fuck" to "تباً")
        val boundaryApplied = OfflineTranslationEngine.applyBoundarySafeGlossary(
            "In class he said fuck you!",
            terms
        )
        assertEquals("In class he said تباً you!", boundaryApplied)
    }

    @Test
    fun subtitleStyle_hasSensibleDefaults() {
        val style = SubtitleStyle()
        assertTrue(style.enabled)
        assertEquals(3, style.maxLines)
        assertEquals(1.2f, style.lineSpacingMultiplier, 0.01f)
        assertEquals(0.92f, style.maxWidthFraction, 0.01f)
        assertEquals(0, style.verticalOffsetDp)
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

    @Test
    fun speakerAudioAnalyzer_detectsMaleAndFemalePitchReliably() {
        val sr = 16000
        val maleWave = FloatArray(sr) { i ->
            val t = i.toDouble() / sr
            (0.28 * sin(2.0 * PI * 120.0 * t) + 0.14 * sin(2.0 * PI * 240.0 * t)).toFloat()
        }
        val femaleWave = FloatArray(sr) { i ->
            val t = i.toDouble() / sr
            (0.28 * sin(2.0 * PI * 220.0 * t) + 0.12 * sin(2.0 * PI * 440.0 * t)).toFloat()
        }
        val silentNoise = FloatArray(sr) { 0.001f }

        assertEquals(VoiceGender.MALE, SpeakerAudioAnalyzer.detectSpeakerGender(maleWave, sr))
        assertEquals(VoiceGender.FEMALE, SpeakerAudioAnalyzer.detectSpeakerGender(femaleWave, sr))
        assertNull(SpeakerAudioAnalyzer.detectSpeakerGender(silentNoise, sr))
    }

    @Test
    fun speakerAudioAnalyzer_attenuatesDcAndLowRumbleWithoutClipping() {
        val sr = 16000
        val noisySpeech = FloatArray(sr) { i ->
            val t = i.toDouble() / sr
            // Strong DC + 35 Hz rumble + normal 180 Hz speech component
            (0.18 + 0.15 * sin(2.0 * PI * 35.0 * t) + 0.08 * sin(2.0 * PI * 180.0 * t)).toFloat()
        }
        val conditioned = SpeakerAudioAnalyzer.conditionSpeechForAsr(noisySpeech, sr, noiseSuppression = true)
        val meanAfter = conditioned.average().toFloat()
        assertTrue(kotlin.math.abs(meanAfter) < 0.03f)
        assertTrue(conditioned.all { it in -0.96f..0.96f })

        val prefs = AppPreferences()
        assertTrue(prefs.autoSpeakerGender)
        assertTrue(prefs.noiseSuppressionEnabled)
    }

    @Test
    fun whisperOverlapTrimming_removesDuplicateBoundaryWordsWithoutLosingSpeech() {
        val prev = "We are going to the station right now"
        val curr = "Right now, the train is arriving soon."
        val trimmed = WhisperAsrEngine.trimOverlapWithPrevious(prev, curr)
        assertEquals("the train is arriving soon.", trimmed)

        val noOverlap = WhisperAsrEngine.trimOverlapWithPrevious(prev, "Open the door please")
        assertEquals("Open the door please", noOverlap)
    }

    @Test
    fun translationClausesAndPolish_splitsSentencesAndFormatsArabicPunctuation() {
        val longDialogue = "How are you doing today, my friend? We should leave immediately because it is late."
        val clauses = OfflineTranslationEngine.splitIntoClauses(longDialogue)
        assertEquals(2, clauses.size)

        val polishedAr = OfflineTranslationEngine.polishTranslatedText("كيف حالك اليوم ؟ هذا رائع جداً , حقا !", TargetLanguage.ARABIC)
        assertTrue(polishedAr.contains("؟"))
        assertTrue(polishedAr.contains("،"))
        assertFalse(polishedAr.contains(" !"))
    }

    @Test
    fun dubbingEngine_adaptsSpeedToFitSlotAndAppliesSmoothFadeEnvelope() {
        val fastRate = OfflineDubbingEngine.computeAdaptiveSpeed(
            baseSpeed = 1.0f,
            actualSpeechMs = 7200L,
            availableWindowMs = 6000L
        )
        assertTrue(fastRate > 1.15f && fastRate <= 1.50f)

        val normalRate = OfflineDubbingEngine.computeAdaptiveSpeed(
            baseSpeed = 1.0f,
            actualSpeechMs = 4200L,
            availableWindowMs = 6000L
        )
        assertEquals(1.0f, normalRate, 0.01f)

        val flat = FloatArray(1000) { 0.8f }
        val faded = OfflineDubbingEngine.applyFadeEnvelope(flat, 16000)
        assertEquals(0f, faded[0], 0.001f)
        assertEquals(0f, faded[faded.lastIndex], 0.001f)
        assertEquals(0.8f, faded[500], 0.01f)
    }

    @Test
    fun subtitleDragFraction_clampsSafelyWithinViewportBounds() {
        val movedUp = computeSubtitleDragFraction(
            currentFraction = 0.80f,
            positionTop = false,
            dragDeltaY = -500f,
            containerHeightPx = 1000f
        )
        assertEquals(0.30f, movedUp, 0.01f)

        val clampedBottom = computeSubtitleDragFraction(
            currentFraction = 0.85f,
            positionTop = false,
            dragDeltaY = 400f,
            containerHeightPx = 1000f
        )
        assertEquals(0.92f, clampedBottom, 0.001f)

        val clampedTop = computeSubtitleDragFraction(
            currentFraction = 0.10f,
            positionTop = true,
            dragDeltaY = -400f,
            containerHeightPx = 1000f
        )
        assertEquals(0.05f, clampedTop, 0.001f)
    }

    @Test
    fun browserUrlAndVideoDetection_usesGoogleAndDetectsVideoPages() {
        assertEquals("https://www.google.com/", normalizeBrowserUrlOrSearch(""))
        assertEquals("https://www.google.com/search?q=learn+english", normalizeBrowserUrlOrSearch("learn english"))
        assertEquals("https://youtube.com", normalizeBrowserUrlOrSearch("youtube.com"))
        assertEquals("https://m.youtube.com/watch?v=abc", normalizeBrowserUrlOrSearch("https://m.youtube.com/watch?v=abc"))

        assertFalse(isLikelyVideoPageUrl("https://www.google.com/"))
        assertFalse(isLikelyVideoPageUrl("https://www.google.com/search?q=movies"))
        assertTrue(isLikelyVideoPageUrl("https://m.youtube.com/watch?v=dQw4w9WgXcQ"))
        assertTrue(isLikelyVideoPageUrl("https://cdn.example.com/film.mp4"))
    }
}
