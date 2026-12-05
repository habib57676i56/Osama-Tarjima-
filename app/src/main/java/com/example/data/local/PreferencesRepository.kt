package com.example.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.model.AppPreferences
import com.example.model.AppUiLanguage
import com.example.model.SourceLanguage
import com.example.model.SubtitleStyle
import com.example.model.TargetLanguage
import com.example.model.VoiceGender
import com.example.model.WhisperTier
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "osama_translate_prefs")

class PreferencesRepository(private val context: Context) {

    private object Keys {
        val UI_LANG = stringPreferencesKey("ui_lang")
        val SOURCE_LANG = stringPreferencesKey("source_lang")
        val TARGET_LANG = stringPreferencesKey("target_lang")
        val VOICE_GENDER = stringPreferencesKey("voice_gender")
        val AUTO_SPEAKER_GENDER = booleanPreferencesKey("auto_speaker_gender")
        val NOISE_SUPPRESSION = booleanPreferencesKey("noise_suppression")
        val WHISPER_TIER = stringPreferencesKey("whisper_tier")
        val ORIGINAL_VOLUME = floatPreferencesKey("original_volume")
        val DUBBING_VOLUME = floatPreferencesKey("dubbing_volume")
        val DUBBING_ENABLED = booleanPreferencesKey("dubbing_enabled")
        val AUTO_DUCKING = booleanPreferencesKey("auto_ducking")
        val DUBBING_SPEED = floatPreferencesKey("dubbing_speed")
        val RAW_UNFILTERED = booleanPreferencesKey("raw_unfiltered")
        val WIFI_ONLY = booleanPreferencesKey("wifi_only")
        val SUB_FONT_SIZE = floatPreferencesKey("sub_font_size")
        val SUB_TEXT_COLOR = intPreferencesKey("sub_text_color")
        val SUB_BG_COLOR = intPreferencesKey("sub_bg_color")
        val SUB_BG_ALPHA = floatPreferencesKey("sub_bg_alpha")
        val SUB_TOP = booleanPreferencesKey("sub_top")
        val SUB_BILINGUAL = booleanPreferencesKey("sub_bilingual")
        val SUB_BOLD_SHADOW = booleanPreferencesKey("sub_bold_shadow")
        val SUB_ENABLED = booleanPreferencesKey("sub_enabled")
        val SUB_MAX_LINES = intPreferencesKey("sub_max_lines")
        val SUB_LINE_SPACING = floatPreferencesKey("sub_line_spacing")
        val SUB_MAX_WIDTH = floatPreferencesKey("sub_max_width")
        val SUB_VERTICAL_OFFSET = intPreferencesKey("sub_vertical_offset")
        val SUB_DRAG_Y_FRACTION = floatPreferencesKey("sub_drag_y_fraction")
    }

    val preferences: Flow<AppPreferences> = context.dataStore.data.map { prefs ->
        val defaultStyle = SubtitleStyle()
        AppPreferences(
            uiLanguage = AppUiLanguage.fromCode(prefs[Keys.UI_LANG]),
            sourceLanguage = SourceLanguage.fromCode(prefs[Keys.SOURCE_LANG]),
            targetLanguage = TargetLanguage.fromCode(prefs[Keys.TARGET_LANG]) ?: TargetLanguage.ARABIC,
            voiceGender = VoiceGender.fromCode(prefs[Keys.VOICE_GENDER]),
            autoSpeakerGender = prefs[Keys.AUTO_SPEAKER_GENDER] ?: true,
            noiseSuppressionEnabled = prefs[Keys.NOISE_SUPPRESSION] ?: true,
            whisperTier = WhisperTier.fromId(prefs[Keys.WHISPER_TIER]),
            originalVolume = prefs[Keys.ORIGINAL_VOLUME] ?: 0.85f,
            dubbingVolume = prefs[Keys.DUBBING_VOLUME] ?: 1.0f,
            dubbingEnabled = prefs[Keys.DUBBING_ENABLED] ?: true,
            autoDucking = prefs[Keys.AUTO_DUCKING] ?: true,
            dubbingSpeed = prefs[Keys.DUBBING_SPEED] ?: 1.05f,
            rawUnfilteredMode = prefs[Keys.RAW_UNFILTERED] ?: true,
            wifiOnlyDownloads = prefs[Keys.WIFI_ONLY] ?: false,
            subtitleStyle = SubtitleStyle(
                fontSizeSp = prefs[Keys.SUB_FONT_SIZE] ?: defaultStyle.fontSizeSp,
                textColorArgb = prefs[Keys.SUB_TEXT_COLOR] ?: defaultStyle.textColorArgb,
                backgroundColorArgb = prefs[Keys.SUB_BG_COLOR] ?: defaultStyle.backgroundColorArgb,
                backgroundAlpha = prefs[Keys.SUB_BG_ALPHA] ?: defaultStyle.backgroundAlpha,
                positionTop = prefs[Keys.SUB_TOP] ?: defaultStyle.positionTop,
                showBilingual = prefs[Keys.SUB_BILINGUAL] ?: defaultStyle.showBilingual,
                boldShadow = prefs[Keys.SUB_BOLD_SHADOW] ?: defaultStyle.boldShadow,
                enabled = prefs[Keys.SUB_ENABLED] ?: defaultStyle.enabled,
                maxLines = (prefs[Keys.SUB_MAX_LINES] ?: defaultStyle.maxLines).coerceIn(1, 5),
                lineSpacingMultiplier = (prefs[Keys.SUB_LINE_SPACING] ?: defaultStyle.lineSpacingMultiplier).coerceIn(1.0f, 1.6f),
                maxWidthFraction = (prefs[Keys.SUB_MAX_WIDTH] ?: defaultStyle.maxWidthFraction).coerceIn(0.65f, 1.0f),
                verticalOffsetDp = (prefs[Keys.SUB_VERTICAL_OFFSET] ?: defaultStyle.verticalOffsetDp).coerceIn(-60, 120),
                dragVerticalFraction = (prefs[Keys.SUB_DRAG_Y_FRACTION] ?: defaultStyle.dragVerticalFraction).let {
                    if (it < 0f) -1f else it.coerceIn(0.05f, 0.93f)
                }
            )
        )
    }

    suspend fun setUiLanguage(lang: AppUiLanguage) = edit { it[Keys.UI_LANG] = lang.code }
    suspend fun setSourceLanguage(lang: SourceLanguage) = edit { it[Keys.SOURCE_LANG] = lang.code }
    suspend fun setTargetLanguage(lang: TargetLanguage) = edit { it[Keys.TARGET_LANG] = lang.code }
    suspend fun setVoiceGender(gender: VoiceGender) = edit { it[Keys.VOICE_GENDER] = gender.code }
    suspend fun setAutoSpeakerGender(enabled: Boolean) = edit { it[Keys.AUTO_SPEAKER_GENDER] = enabled }
    suspend fun setNoiseSuppressionEnabled(enabled: Boolean) = edit { it[Keys.NOISE_SUPPRESSION] = enabled }
    suspend fun setWhisperTier(tier: WhisperTier) = edit { it[Keys.WHISPER_TIER] = tier.id }
    suspend fun setOriginalVolume(vol: Float) = edit { it[Keys.ORIGINAL_VOLUME] = vol.coerceIn(0f, 1f) }
    suspend fun setDubbingVolume(vol: Float) = edit { it[Keys.DUBBING_VOLUME] = vol.coerceIn(0f, 1f) }
    suspend fun setDubbingEnabled(enabled: Boolean) = edit { it[Keys.DUBBING_ENABLED] = enabled }
    suspend fun setAutoDucking(enabled: Boolean) = edit { it[Keys.AUTO_DUCKING] = enabled }
    suspend fun setDubbingSpeed(speed: Float) = edit { it[Keys.DUBBING_SPEED] = speed.coerceIn(0.75f, 1.5f) }
    suspend fun setRawUnfilteredMode(enabled: Boolean) = edit { it[Keys.RAW_UNFILTERED] = enabled }
    suspend fun setWifiOnlyDownloads(enabled: Boolean) = edit { it[Keys.WIFI_ONLY] = enabled }

    suspend fun setSubtitleStyle(style: SubtitleStyle) = edit {
        it[Keys.SUB_FONT_SIZE] = style.fontSizeSp
        it[Keys.SUB_TEXT_COLOR] = style.textColorArgb
        it[Keys.SUB_BG_COLOR] = style.backgroundColorArgb
        it[Keys.SUB_BG_ALPHA] = style.backgroundAlpha
        it[Keys.SUB_TOP] = style.positionTop
        it[Keys.SUB_BILINGUAL] = style.showBilingual
        it[Keys.SUB_BOLD_SHADOW] = style.boldShadow
        it[Keys.SUB_ENABLED] = style.enabled
        it[Keys.SUB_MAX_LINES] = style.maxLines.coerceIn(1, 5)
        it[Keys.SUB_LINE_SPACING] = style.lineSpacingMultiplier.coerceIn(1.0f, 1.6f)
        it[Keys.SUB_MAX_WIDTH] = style.maxWidthFraction.coerceIn(0.65f, 1.0f)
        it[Keys.SUB_VERTICAL_OFFSET] = style.verticalOffsetDp.coerceIn(-60, 120)
        it[Keys.SUB_DRAG_Y_FRACTION] = if (style.dragVerticalFraction < 0f) -1f else style.dragVerticalFraction.coerceIn(0.05f, 0.93f)
    }

    private suspend fun edit(block: (androidx.datastore.preferences.core.MutablePreferences) -> Unit) {
        context.dataStore.edit { block(it) }
    }
}
