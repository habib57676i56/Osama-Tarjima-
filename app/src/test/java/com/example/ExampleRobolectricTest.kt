package com.example

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import com.example.data.local.CustomGlossaryEntity
import com.example.data.local.SubtitleSegmentEntity
import com.example.data.local.VideoItemEntity
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    private lateinit var context: Context
    private lateinit var db: AppDatabase

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun appName_isOsamaTranslate() {
        assertEquals("OSAMA TRANSLATE", context.getString(R.string.app_name))
    }

    @Test
    fun mainActivity_launchesAndNavigatesAcrossTabs() {
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("pick_gallery_video_button").assertIsDisplayed()
        composeRule.onNodeWithTag("pick_mkv_file_button").assertIsDisplayed()

        composeRule.onNodeWithTag("nav_browser").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("browser_url_input").assertIsDisplayed()
        composeRule.onNodeWithTag("browser_home_google_btn").assertIsDisplayed()
        composeRule.onNodeWithTag("browser_incognito_toggle").assertIsDisplayed()
        composeRule.onNodeWithTag("browser_video_options_panel").assertDoesNotExist()
        composeRule.onNodeWithTag("browser_hide_bars_btn").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("browser_reveal_bars_handle").assertIsDisplayed()
        composeRule.onNodeWithTag("browser_reveal_bars_handle").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("nav_models").assertIsDisplayed()

        composeRule.onNodeWithTag("nav_models").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("model_card_whisper-tiny").assertIsDisplayed()

        composeRule.onNodeWithTag("nav_settings").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("raw_unfiltered_switch").assertIsDisplayed()
    }

    @Test
    fun roomPersistence_savesVideosSubtitlesAndRawGlossary() = runBlocking {
        val videoId = db.videoDao().upsertVideo(
            VideoItemEntity(
                title = "sample_clip.mkv",
                uriString = "content://media/external/video/1",
                isRemoteUrl = false,
                sourceLangCode = "auto",
                targetLangCode = "ar"
            )
        )
        assertTrue(videoId > 0L)

        db.subtitleDao().upsertSegment(
            SubtitleSegmentEntity(
                videoId = videoId,
                startMs = 0L,
                endMs = 6000L,
                detectedLangCode = "ru",
                originalText = "Привет",
                translatedText = "مرحباً",
                targetLangCode = "ar"
            )
        )
        val segments = db.subtitleDao().getSegmentsOnce(videoId, "ar")
        assertEquals(1, segments.size)
        assertEquals("مرحباً", segments.first().translatedText)

        db.glossaryDao().upsertEntry(
            CustomGlossaryEntity(
                sourceTerm = "damn",
                targetTranslation = "تباً",
                sourceLangCode = "en",
                targetLangCode = "ar"
            )
        )
        val glossary = db.glossaryDao().getEntriesForPair("en", "ar")
        assertEquals(1, glossary.size)
        assertEquals("تباً", glossary.first().targetTranslation)
    }
}
