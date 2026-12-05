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
            subtitleAr = "مثالي للهواتف المتوسطة والضعيفة • عربي/إنجليزي/روسي/تركي + كشف تلقائي",
            subtitleEn = "Best for limited storage & RAM • AR/EN/RU/TR + Auto-Detect",
            subtitleRu = "Оптимально для слабых устройств • AR/EN/RU/TR + Автоопределение",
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
            titleAr = "Whisper Small (دقة عالية)",
            titleEn = "Whisper Small (High Accuracy)",
            titleRu = "Whisper Small (Высокая точность)",
            subtitleAr = "دقة جيدة جداً للكلام السريع واللهجات • 295 MB",
            subtitleEn = "High offline accuracy for fast speech • 295 MB",
            subtitleRu = "Высокая точность речи • 295 МБ",
            downloadUrl = "https://github.com/k2-fsa/sherpa-onnx/releases/download/asr-models/sherpa-onnx-whisper-small.tar.bz2",
            approxSizeMb = 295,
            whisperTier = WhisperTier.SMALL,
            archiveSubDir = "sherpa-onnx-whisper-small",
            requiredFiles = listOf("small-encoder.int8.onnx", "small-decoder.int8.onnx", "small-tokens.txt")
        ),
        AiModelSpec(
            id = WhisperTier.TURBO.id,
            category = ModelCategory.ASR_WHISPER,
            titleAr = "Whisper Large-v3-Turbo (دقة ممتازة وسريع)",
            titleEn = "Whisper Large-v3-Turbo (Pro Accuracy + Fast)",
            titleRu = "Whisper Large-v3-Turbo (Макс. точность + Быстрый)",
            subtitleAr = "أفضل توازن لأقصى دقة في العربية والإنجليزية والروسية والتركية والشتائم • 538 MB",
            subtitleEn = "Top speed/accuracy balance for AR/EN/RU/TR, slang & fast movies • 538 MB",
            subtitleRu = "Лучший баланс скорости и точности AR/EN/RU/TR • 538 МБ",
            downloadUrl = "https://github.com/k2-fsa/sherpa-onnx/releases/download/asr-models/sherpa-onnx-whisper-turbo.tar.bz2",
            approxSizeMb = 538,
            whisperTier = WhisperTier.TURBO,
            archiveSubDir = "sherpa-onnx-whisper-turbo",
            requiredFiles = listOf("turbo-encoder.int8.onnx", "turbo-decoder.int8.onnx", "turbo-tokens.txt")
        ),
        AiModelSpec(
            id = WhisperTier.LARGE_V3.id,
            category = ModelCategory.ASR_WHISPER,
            titleAr = "Whisper Large-v3 (أقصى دقة احترافية)",
            titleEn = "Whisper Large-v3 (Maximum Offline Accuracy)",
            titleRu = "Whisper Large-v3 (Абсолютный максимум точности)",
            subtitleAr = "أقوى نموذج محلي للتعرف على الكلمات الدقيقة واللهجات الصعبة • يتطلب 6+ جيجابايت رام",
            subtitleEn = "Strongest offline Whisper model for toughest accents & dialogue • 6GB+ RAM",
            subtitleRu = "Самая мощная локальная модель Whisper • Рекомендуется ОЗУ 6+ ГБ",
            downloadUrl = "https://github.com/k2-fsa/sherpa-onnx/releases/download/asr-models/sherpa-onnx-whisper-large-v3.tar.bz2",
            approxSizeMb = 1019,
            whisperTier = WhisperTier.LARGE_V3,
            archiveSubDir = "sherpa-onnx-whisper-large-v3",
            requiredFiles = listOf("large-v3-encoder.int8.onnx", "large-v3-decoder.int8.onnx", "large-v3-tokens.txt")
        )
    )

    val piperVoiceModels: List<AiModelSpec> = listOf(
        AiModelSpec(
            id = "piper-ar-female",
            category = ModelCategory.TTS_PIPER,
            titleAr = "صوت عربي HD — SA_dii (أنثى طبيعي)",
            titleEn = "Arabic Neural HD — SA_dii (Female)",
            titleRu = "Арабский голос HD — SA_dii (Жен.)",
            subtitleAr = "صوت نسائي عربي طبيعي عالي الوضوح Piper VITS HD",
            subtitleEn = "High-definition Arabic female neural voice (Piper VITS)",
            subtitleRu = "Нейронный арабский женский голос HD (Piper VITS)",
            downloadUrl = "https://github.com/k2-fsa/sherpa-onnx/releases/download/tts-models/vits-piper-ar_JO-SA_dii-high.tar.bz2",
            approxSizeMb = 64,
            language = TargetLanguage.ARABIC,
            voiceGender = VoiceGender.FEMALE,
            archiveSubDir = "vits-piper-ar_JO-SA_dii-high",
            requiredFiles = listOf("ar_JO-SA_dii-high.onnx", "tokens.txt")
        ),
        AiModelSpec(
            id = "piper-ar-male-hd",
            category = ModelCategory.TTS_PIPER,
            titleAr = "صوت عربي HD — Miro (ذكر عالي الوضوح)",
            titleEn = "Arabic Neural HD — Miro (Male)",
            titleRu = "Арабский голос HD — Miro (Муж.)",
            subtitleAr = "أقوى صوت عربي ذكوري طبيعي Piper VITS High Quality",
            subtitleEn = "High-definition Arabic male neural voice (Piper VITS)",
            subtitleRu = "Нейронный арабский мужской голос HD (Piper VITS)",
            downloadUrl = "https://github.com/k2-fsa/sherpa-onnx/releases/download/tts-models/vits-piper-ar_JO-SA_miro_V2-high.tar.bz2",
            approxSizeMb = 64,
            language = TargetLanguage.ARABIC,
            voiceGender = VoiceGender.MALE,
            archiveSubDir = "vits-piper-ar_JO-SA_miro_V2-high",
            requiredFiles = listOf("ar_JO-SA_miro_V2-high.onnx", "tokens.txt")
        ),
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
            id = "piper-en-female-hd",
            category = ModelCategory.TTS_PIPER,
            titleAr = "صوت إنجليزي HD — Lessac (أنثى فائق الوضوح)",
            titleEn = "English Neural HD — Lessac (Female)",
            titleRu = "Английский голос HD — Lessac (Жен.)",
            subtitleAr = "أعلى جودة صوت أنثوي إنجليزي طبيعي Piper VITS High",
            subtitleEn = "Studio high-definition English female neural voice",
            subtitleRu = "Английский женский голос высокого качества HD",
            downloadUrl = "https://github.com/k2-fsa/sherpa-onnx/releases/download/tts-models/vits-piper-en_US-lessac-high.tar.bz2",
            approxSizeMb = 110,
            language = TargetLanguage.ENGLISH,
            voiceGender = VoiceGender.FEMALE,
            archiveSubDir = "vits-piper-en_US-lessac-high",
            requiredFiles = listOf("en_US-lessac-high.onnx", "tokens.txt")
        ),
        AiModelSpec(
            id = "piper-en-male-hd",
            category = ModelCategory.TTS_PIPER,
            titleAr = "صوت إنجليزي HD — Ryan (ذكر فائق الوضوح)",
            titleEn = "English Neural HD — Ryan (Male)",
            titleRu = "Английский голос HD — Ryan (Муж.)",
            subtitleAr = "أعلى جودة صوت ذكوري إنجليزي طبيعي Piper VITS High",
            subtitleEn = "Studio high-definition English male neural voice",
            subtitleRu = "Английский мужской голос высокого качества HD",
            downloadUrl = "https://github.com/k2-fsa/sherpa-onnx/releases/download/tts-models/vits-piper-en_US-ryan-high.tar.bz2",
            approxSizeMb = 110,
            language = TargetLanguage.ENGLISH,
            voiceGender = VoiceGender.MALE,
            archiveSubDir = "vits-piper-en_US-ryan-high",
            requiredFiles = listOf("en_US-ryan-high.onnx", "tokens.txt")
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
        ),
        AiModelSpec(
            id = "piper-tr-female",
            category = ModelCategory.TTS_PIPER,
            titleAr = "صوت تركي طبيعي — DFKI (أنثى)",
            titleEn = "Turkish Neural Voice — DFKI (Female)",
            titleRu = "Турецкий голос — DFKI (Жен.)",
            subtitleAr = "محرك Piper VITS العصبي بدون إنترنت للغة التركية",
            subtitleEn = "Offline Piper VITS Turkish female neural speech synthesis",
            subtitleRu = "Офлайн турецкий женский голос Piper VITS",
            downloadUrl = "https://github.com/k2-fsa/sherpa-onnx/releases/download/tts-models/vits-piper-tr_TR-dfki-medium.tar.bz2",
            approxSizeMb = 64,
            language = TargetLanguage.TURKISH,
            voiceGender = VoiceGender.FEMALE,
            archiveSubDir = "vits-piper-tr_TR-dfki-medium",
            requiredFiles = listOf("tr_TR-dfki-medium.onnx", "tokens.txt")
        ),
        AiModelSpec(
            id = "piper-tr-male",
            category = ModelCategory.TTS_PIPER,
            titleAr = "صوت تركي طبيعي — Fahrettin (ذكر)",
            titleEn = "Turkish Neural Voice — Fahrettin (Male)",
            titleRu = "Турецкий голос — Fahrettin (Муж.)",
            subtitleAr = "محرك Piper VITS العصبي بدون إنترنت للغة التركية",
            subtitleEn = "Offline Piper VITS Turkish male neural speech synthesis",
            subtitleRu = "Офлайн турецкий мужской голос Piper VITS",
            downloadUrl = "https://github.com/k2-fsa/sherpa-onnx/releases/download/tts-models/vits-piper-tr_TR-fahrettin-medium.tar.bz2",
            approxSizeMb = 64,
            language = TargetLanguage.TURKISH,
            voiceGender = VoiceGender.MALE,
            archiveSubDir = "vits-piper-tr_TR-fahrettin-medium",
            requiredFiles = listOf("tr_TR-fahrettin-medium.onnx", "tokens.txt")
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
        ),
        AiModelSpec(
            id = "mlkit-tr",
            category = ModelCategory.TRANSLATE_MLKIT,
            titleAr = "حزمة الترجمة المحلية — التركية",
            titleEn = "Offline Translation Pack — Turkish",
            titleRu = "Офлайн-пакет перевода — Турецкий",
            subtitleAr = "ترجمة فورية بدون إنترنت للغة التركية (~30 MB)",
            subtitleEn = "On-device neural translation for Turkish (~30 MB)",
            subtitleRu = "Локальный нейронный перевод для турецкого (~30 МБ)",
            downloadUrl = "mlkit://tr",
            approxSizeMb = 30,
            language = TargetLanguage.TURKISH
        )
    )

    val allModels: List<AiModelSpec> = whisperModels + mlKitLanguagePacks + piperVoiceModels + espeakDataSpec

    fun findPiperVoice(language: TargetLanguage, gender: VoiceGender): AiModelSpec? {
        return piperVoiceModels.firstOrNull { it.language == language && it.voiceGender == gender }
            ?: piperVoiceModels.firstOrNull { it.language == language }
    }

    fun findBestInstalledPiperVoice(
        language: TargetLanguage,
        gender: VoiceGender,
        isInstalled: (AiModelSpec) -> Boolean
    ): AiModelSpec? {
        val candidates = piperVoiceModels.filter { it.language == language }
        return candidates.firstOrNull { it.voiceGender == gender && isInstalled(it) }
            ?: candidates.firstOrNull { isInstalled(it) }
    }
}
