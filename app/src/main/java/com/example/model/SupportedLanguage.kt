package com.example.model

enum class TargetLanguage(
    val code: String,
    val nativeName: String,
    val englishName: String,
    val russianName: String,
    val isRtl: Boolean
) {
    ARABIC("ar", "العربية", "Arabic", "Арабский", true),
    ENGLISH("en", "English", "English", "Английский", false),
    RUSSIAN("ru", "Русский", "Russian", "Русский", false),
    TURKISH("tr", "Türkçe", "Turkish", "Турецкий", false);

    fun label(uiLang: AppUiLanguage): String = when (uiLang) {
        AppUiLanguage.AR -> nativeName
        AppUiLanguage.EN -> englishName
        AppUiLanguage.RU -> russianName
    }

    companion object {
        fun fromCode(code: String?): TargetLanguage? {
            val normalized = code?.trim()?.lowercase()?.take(2) ?: return null
            return entries.firstOrNull { it.code == normalized }
        }
    }
}

enum class SourceLanguage(
    val code: String,
    val isAuto: Boolean
) {
    AUTO("auto", true),
    ARABIC("ar", false),
    ENGLISH("en", false),
    RUSSIAN("ru", false),
    TURKISH("tr", false);

    fun toTargetLanguageOrNull(): TargetLanguage? = when (this) {
        AUTO -> null
        ARABIC -> TargetLanguage.ARABIC
        ENGLISH -> TargetLanguage.ENGLISH
        RUSSIAN -> TargetLanguage.RUSSIAN
        TURKISH -> TargetLanguage.TURKISH
    }

    companion object {
        fun fromCode(code: String?): SourceLanguage =
            entries.firstOrNull { it.code == code?.lowercase() } ?: AUTO
    }
}

enum class AppUiLanguage(val code: String, val displayName: String, val isRtl: Boolean) {
    AR("ar", "العربية", true),
    EN("en", "English", false),
    RU("ru", "Русский", false);

    companion object {
        fun fromCode(code: String?): AppUiLanguage =
            entries.firstOrNull { it.code == code?.lowercase() } ?: AR
    }
}

enum class VoiceGender(val code: String) {
    FEMALE("female"),
    MALE("male");

    companion object {
        fun fromCode(code: String?): VoiceGender =
            entries.firstOrNull { it.code == code?.lowercase() } ?: MALE
    }
}

enum class WhisperTier(
    val id: String,
    val approxMb: Int,
    val minRamGb: Int
) {
    TINY("whisper-tiny", 78, 2),
    BASE("whisper-base", 148, 3),
    SMALL("whisper-small", 295, 6),
    TURBO("whisper-turbo", 538, 4),
    LARGE_V3("whisper-large-v3", 1019, 6);

    companion object {
        fun fromId(id: String?): WhisperTier =
            entries.firstOrNull { it.id == id } ?: TINY
    }
}
