package com.example.model

enum class ModelCategory {
    ASR_WHISPER,
    TTS_PIPER,
    TTS_PHONEME_DATA,
    TRANSLATE_MLKIT
}

data class AiModelSpec(
    val id: String,
    val category: ModelCategory,
    val titleAr: String,
    val titleEn: String,
    val titleRu: String,
    val subtitleAr: String,
    val subtitleEn: String,
    val subtitleRu: String,
    val downloadUrl: String,
    val approxSizeMb: Int,
    val language: TargetLanguage? = null,
    val voiceGender: VoiceGender? = null,
    val whisperTier: WhisperTier? = null,
    val archiveSubDir: String = "",
    val requiredFiles: List<String> = emptyList()
) {
    fun title(lang: AppUiLanguage): String = when (lang) {
        AppUiLanguage.AR -> titleAr
        AppUiLanguage.EN -> titleEn
        AppUiLanguage.RU -> titleRu
    }

    fun subtitle(lang: AppUiLanguage): String = when (lang) {
        AppUiLanguage.AR -> subtitleAr
        AppUiLanguage.EN -> subtitleEn
        AppUiLanguage.RU -> subtitleRu
    }
}

data class ModelDownloadState(
    val modelId: String,
    val isInstalled: Boolean = false,
    val isDownloading: Boolean = false,
    val progress: Float = 0f,
    val downloadedBytes: Long = 0L,
    val totalBytes: Long = 0L,
    val statusDetail: String = "",
    val error: String? = null
)

object ModelCatalog {
    const val ESPEAK_DATA_ID = "espeak-ng-data"

    val espeakDataSpec = AiModelSpec(
        id = ESPEAK_DATA_ID,
        category = ModelCategory.TTS_PHONEME_DATA,
        titleAr = "بيانات النطق الصوتية (espeak-ng)",
        titleEn = "Phoneme Data (espeak-ng)",
        titleRu = "Фонетические данные (espeak-ng)",
        subtitleAr = "مطلوبة تلقائياً لتشغيل أصوات الدبلجة Piper",
        subtitleEn = "Auto-required by Piper offline neural TTS voices",
        subtitleRu = "Необходимо для нейронных голосов Piper",
        downloadUrl = "https://github.com/k2-fsa/sherpa-onnx/releases/download/tts-models/espeak-ng-data.tar.bz2",
        approxSizeMb = 8,
        archiveSubDir = "espeak-ng-data",
        requiredFiles = listOf("phontab")
    )

    val whisperModels: List<AiModelSpec> = listOf(
        AiModelSpec(
            id = WhisperTier.TINY.id,
            category = ModelCategory.ASR_WHISPER,
            titleAr = "Whisper Tiny (خفيف وسريع)",
            titleEn = "Whisper Tiny (Fast / Low RAM)",
            titleRu = "Whisper Tiny (Быстрый / Мало ОЗУ)",
            subtitleAr = "مثالي للهواتف المتوسطة والضعيفة • عربي + إنجليزي + روسي + كشف تلقائي",
            subtitleEn = "Best for limited storage & RAM • AR/EN/RU + Auto-Detect",
            subtitleRu = "Оптимально для слабых устройств • AR/EN/RU + Автоопределение",
            downloadUrl = "https://github.com/k2-fsa/sherpa-onnx/releases/download/asr-models/sherpa-onnx-whisper-tiny.tar.bz2",
            approxSizeMb = 78,
            whisperTier = WhisperTier.TINY,
            archiveSubDir = "sherpa-onnx-whisper-tiny",
            requiredFiles = listOf("tiny-encoder.int8.onnx", "tiny-decoder.int8.onnx", "tiny-tokens.txt")
        ),
        AiModelSpec(
            id = WhisperTier.BASE.id,
            category = ModelCategory.ASR_WHISPER,
            titleAr = "Whisper Base (دقة متوازنة)",
            titleEn = "Whisper Base (Balanced Accuracy)",
            titleRu = "Whisper Base (Сбалансированный)",
            subtitleAr = "دقة أعلى للعامية العربية والروسية • يتطلب 3 جيجابايت رام",
            subtitleEn = "Better Arabic & Russian recognition • 3GB+ RAM recommended",
            subtitleRu = "Выше точность для арабского и русского • ОЗУ 3+ ГБ",
            downloadUrl = "https://github.com/k2-fsa/sherpa-onnx/releases/download/asr-models/sherpa-onnx-whisper-base.tar.bz2",
            approxSizeMb = 148,
            whisperTier = WhisperTier.BASE,
            archiveSubDir = "sherpa-onnx-whisper-base",
            requiredFiles = listOf("base-encoder.int8.onnx", "base-decoder.int8.onnx", "base-tokens.txt")
        ),
        AiModelSpec(
            id = WhisperTier.SMALL.id,
            category = ModelCategory.ASR_WHISPER,
            titleAr = "Whisper Small (دقة فائقة)",
            titleEn = "Whisper Small (High Accuracy)",
            titleRu = "Whisper Small (Высокая точность)",
            subtitleAr = "أفضل دقة للكلام السريع واللهجات • يتطلب 6 جيجابايت رام",
            subtitleEn = "Highest offline accuracy for fast speech • 6GB+ RAM",
            subtitleRu = "Максимальная точность • Рекомендуется ОЗУ 6+ ГБ",
            downloadUrl = "https://github.com/k2-fsa/sherpa-onnx/releases/download/asr-models/sherpa-onnx-whisper-small.tar.bz2",
            approxSizeMb = 295,
            whisperTier = WhisperTier.SMALL,
            archiveSubDir = "sherpa-onnx-whisper-small",
            requiredFiles = listOf("small-encoder.int8.onnx", "small-decoder.int8.onnx", "small-tokens.txt")
        )
    )

    val piperVoiceModels: List<AiModelSpec> = listOf(
        AiModelSpec(
            id = "piper-ar-male",
            category = ModelCategory.TTS_PIPER,
            titleAr = "صوت عربي طبيعي — كريم (ذكر)",
            titleEn = "Arabic Neural Voice — Kareem (Male)",
            titleRu = "Арабский голос — Карим (Муж.)",
            subtitleAr = "محرك Piper VITS العصبي بدون إنترنت",
            subtitleEn = "Offline Piper VITS neural speech synthesis",
            subtitleRu = "Офлайн нейронный синтез речи Piper VITS",
            downloadUrl = "https://github.com/k2-fsa/sherpa-onnx/releases/download/tts-models/vits-piper-ar_JO-kareem-medium.tar.bz2",
            approxSizeMb = 64,
            language = TargetLanguage.ARABIC,
            voiceGender = VoiceGender.MALE,
            archiveSubDir = "vits-piper-ar_JO-kareem-medium",
            requiredFiles = listOf("ar_JO-kareem-medium.onnx", "tokens.txt")
        ),
        AiModelSpec(
            id = "piper-en-female",
            category = ModelCategory.TTS_PIPER,
            titleAr = "صوت إنجليزي طبيعي — Lessac (أنثى)",
            titleEn = "English Neural Voice — Lessac (Female)",
            titleRu = "Английский голос — Lessac (Жен.)",
            subtitleAr = "محرك Piper VITS العصبي بدون إنترنت",
            subtitleEn = "Offline Piper VITS neural speech synthesis",
            subtitleRu = "Офлайн нейронный синтез речи Piper VITS",
            downloadUrl = "https://github.com/k2-fsa/sherpa-onnx/releases/download/tts-models/vits-piper-en_US-lessac-medium.tar.bz2",
            approxSizeMb = 63,
            language = TargetLanguage.ENGLISH,
            voiceGender = VoiceGender.FEMALE,
            archiveSubDir = "vits-piper-en_US-lessac-medium",
            requiredFiles = listOf("en_US-lessac-medium.onnx", "tokens.txt")
        ),
        AiModelSpec(
            id = "piper-en-male",
            category = ModelCategory.TTS_PIPER,
            titleAr = "صوت إنجليزي طبيعي — Ryan (ذكر)",
            titleEn = "English Neural Voice — Ryan (Male)",
            titleRu = "Английский голос — Ryan (Муж.)",
            subtitleAr = "محرك Piper VITS العصبي بدون إنترنت",
            subtitleEn = "Offline Piper VITS neural speech synthesis",
            subtitleRu = "Офлайн нейронный синтез речи Piper VITS",
            downloadUrl = "https://github.com/k2-fsa/sherpa-onnx/releases/download/tts-models/vits-piper-en_US-ryan-medium.tar.bz2",
            approxSizeMb = 63,
            language = TargetLanguage.ENGLISH,
            voiceGender = VoiceGender.MALE,
            archiveSubDir = "vits-piper-en_US-ryan-medium",
            requiredFiles = listOf("en_US-ryan-medium.onnx", "tokens.txt")
        ),
        AiModelSpec(
            id = "piper-ru-female",
            category = ModelCategory.TTS_PIPER,
            titleAr = "صوت روسي طبيعي — Irina (أنثى)",
            titleEn = "Russian Neural Voice — Irina (Female)",
            titleRu = "Русский голос — Ирина (Жен.)",
            subtitleAr = "محرك Piper VITS العصبي بدون إنترنت",
            subtitleEn = "Offline Piper VITS neural speech synthesis",
            subtitleRu = "Офлайн нейронный синтез речи Piper VITS",
            downloadUrl = "https://github.com/k2-fsa/sherpa-onnx/releases/download/tts-models/vits-piper-ru_RU-irina-medium.tar.bz2",
            approxSizeMb = 63,
            language = TargetLanguage.RUSSIAN,
            voiceGender = VoiceGender.FEMALE,
            archiveSubDir = "vits-piper-ru_RU-irina-medium",
            requiredFiles = listOf("ru_RU-irina-medium.onnx", "tokens.txt")
        ),
        AiModelSpec(
            id = "piper-ru-male",
            category = ModelCategory.TTS_PIPER,
            titleAr = "صوت روسي طبيعي — Ruslan (ذكر)",
            titleEn = "Russian Neural Voice — Ruslan (Male)",
            titleRu = "Русский голос — Руслан (Муж.)",
            subtitleAr = "محرك Piper VITS العصبي بدون إنترنت",
            subtitleEn = "Offline Piper VITS neural speech synthesis",
            subtitleRu = "Офлайн нейронный синтез речи Piper VITS",
            downloadUrl = "https://github.com/k2-fsa/sherpa-onnx/releases/download/tts-models/vits-piper-ru_RU-ruslan-medium.tar.bz2",
            approxSizeMb = 63,
            language = TargetLanguage.RUSSIAN,
            voiceGender = VoiceGender.MALE,
            archiveSubDir = "vits-piper-ru_RU-ruslan-medium",
            requiredFiles = listOf("ru_RU-ruslan-medium.onnx", "tokens.txt")
        )
    )

    val mlKitLanguagePacks: List<AiModelSpec> = listOf(
        AiModelSpec(
            id = "mlkit-ar",
            category = ModelCategory.TRANSLATE_MLKIT,
            titleAr = "حزمة الترجمة المحلية — العربية",
            titleEn = "Offline Translation Pack — Arabic",
            titleRu = "Офлайн-пакет перевода — Арабский",
            subtitleAr = "ترجمة فورية بدون إنترنت بين العربية والإنجليزية والروسية (~30 MB)",
            subtitleEn = "On-device neural translation for Arabic (~30 MB)",
            subtitleRu = "Локальный нейронный перевод для арабского (~30 МБ)",
            downloadUrl = "mlkit://ar",
            approxSizeMb = 30,
            language = TargetLanguage.ARABIC
        ),
        AiModelSpec(
            id = "mlkit-en",
            category = ModelCategory.TRANSLATE_MLKIT,
            titleAr = "حزمة الترجمة المحلية — الإنجليزية",
            titleEn = "Offline Translation Pack — English",
            titleRu = "Офлайн-пакет перевода — Английский",
            subtitleAr = "أساس الترجمة المحلية للغة الإنجليزية (~30 MB)",
            subtitleEn = "On-device neural translation for English (~30 MB)",
            subtitleRu = "Локальный нейронный перевод для английского (~30 МБ)",
            downloadUrl = "mlkit://en",
            approxSizeMb = 30,
            language = TargetLanguage.ENGLISH
        ),
        AiModelSpec(
            id = "mlkit-ru",
            category = ModelCategory.TRANSLATE_MLKIT,
            titleAr = "حزمة الترجمة المحلية — الروسية",
            titleEn = "Offline Translation Pack — Russian",
            titleRu = "Офлайн-пакет перевода — Русский",
            subtitleAr = "ترجمة فورية بدون إنترنت للغة الروسية (~30 MB)",
            subtitleEn = "On-device neural translation for Russian (~30 MB)",
            subtitleRu = "Локальный нейронный перевод для русского (~30 МБ)",
            downloadUrl = "mlkit://ru",
            approxSizeMb = 30,
            language = TargetLanguage.RUSSIAN
        )
    )

    val allModels: List<AiModelSpec> = whisperModels + mlKitLanguagePacks + piperVoiceModels + espeakDataSpec

    fun findPiperVoice(language: TargetLanguage, gender: VoiceGender): AiModelSpec? {
        return piperVoiceModels.firstOrNull { it.language == language && it.voiceGender == gender }
            ?: piperVoiceModels.firstOrNull { it.language == language }
    }
}
