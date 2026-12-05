package com.example.ui.strings

import com.example.model.AppUiLanguage
import com.example.model.EnginePhase
import com.example.model.SourceLanguage
import com.example.model.TargetLanguage

data class UiStrings(
    val appName: String,
    val navLibrary: String,
    val navStudio: String,
    val navModels: String,
    val navSettings: String,
    val heroTitle: String,
    val heroSubtitle: String,
    val pickGalleryVideo: String,
    val pickMkvFile: String,
    val openOnlineUrl: String,
    val enterVideoUrlTitle: String,
    val videoUrlHint: String,
    val videoTitleHint: String,
    val cancel: String,
    val open: String,
    val recentVideos: String,
    val emptyLibraryTitle: String,
    val emptyLibraryTip: String,
    val engineReadyBanner: String,
    val engineSetupNeededBanner: String,
    val goToModels: String,
    val sourceLangLabel: String,
    val targetLangLabel: String,
    val autoDetect: String,
    val dubbingLabel: String,
    val voiceMale: String,
    val voiceFemale: String,
    val autoDucking: String,
    val originalAudioVol: String,
    val dubbingAudioVol: String,
    val dubbingSpeed: String,
    val liveSyncMode: String,
    val preTranslateAll: String,
    val stopBatch: String,
    val subtitleStyleBtn: String,
    val exportSrtBtn: String,
    val transcriptTitle: String,
    val noSubtitlesYet: String,
    val noVideoSelectedTitle: String,
    val noVideoSelectedTip: String,
    val selectVideoFromLibrary: String,
    val subFontSize: String,
    val subBgOpacity: String,
    val subPositionTop: String,
    val subBilingual: String,
    val subBoldShadow: String,
    val subTextColor: String,
    val modelsHeaderTitle: String,
    val storageUsedLabel: String,
    val whisperSectionTitle: String,
    val translateSectionTitle: String,
    val piperSectionTitle: String,
    val downloadBtn: String,
    val downloadingLabel: String,
    val activeLabel: String,
    val useModelBtn: String,
    val deleteBtn: String,
    val testVoiceBtn: String,
    val testVoiceSampleAr: String,
    val testVoiceSampleEn: String,
    val testVoiceSampleRu: String,
    val arabicFemaleNote: String,
    val settingsTitle: String,
    val uiLanguageLabel: String,
    val wifiOnlyLabel: String,
    val rawModeTitle: String,
    val rawModeDesc: String,
    val glossaryTitle: String,
    val glossaryEmpty: String,
    val addGlossaryTerm: String,
    val sourceTermHint: String,
    val targetTermHint: String,
    val addBtn: String,
    val honestInfoTitle: String,
    val honestInfoBody: String,
    val srtExportedMsg: String,
    val invalidUrlMsg: String,
    val whisperMissingAction: String
) {
    fun sourceLabel(lang: SourceLanguage): String = when (lang) {
        SourceLanguage.AUTO -> autoDetect
        SourceLanguage.ARABIC -> TargetLanguage.ARABIC.label(currentUiLang)
        SourceLanguage.ENGLISH -> TargetLanguage.ENGLISH.label(currentUiLang)
        SourceLanguage.RUSSIAN -> TargetLanguage.RUSSIAN.label(currentUiLang)
    }

    var currentUiLang: AppUiLanguage = AppUiLanguage.AR

    fun phaseLabel(phase: EnginePhase, rawMessage: String): String = when (phase) {
        EnginePhase.IDLE -> when (currentUiLang) {
            AppUiLanguage.AR -> "جاهز للمزامنة الفورية"
            AppUiLanguage.EN -> "Ready for live sync"
            AppUiLanguage.RU -> "Готово к синхронизации"
        }
        EnginePhase.EXTRACTING_AUDIO -> when (currentUiLang) {
            AppUiLanguage.AR -> "استخراج الصوت عبر FFmpeg..."
            AppUiLanguage.EN -> "Extracting audio via FFmpeg..."
            AppUiLanguage.RU -> "Извлечение аудио (FFmpeg)..."
        }
        EnginePhase.TRANSCRIBING -> when (currentUiLang) {
            AppUiLanguage.AR -> "التعرف على الكلام (Whisper)..."
            AppUiLanguage.EN -> "Recognizing speech (Whisper)..."
            AppUiLanguage.RU -> "Распознавание речи (Whisper)..."
        }
        EnginePhase.TRANSLATING -> when (currentUiLang) {
            AppUiLanguage.AR -> "الترجمة المحلية الفورية..."
            AppUiLanguage.EN -> "Translating locally..."
            AppUiLanguage.RU -> "Локальный перевод..."
        }
        EnginePhase.SYNTHESIZING_DUB -> when (currentUiLang) {
            AppUiLanguage.AR -> "الدبلجة الصوتية..."
            AppUiLanguage.EN -> "Speaking dubbed audio..."
            AppUiLanguage.RU -> "Озвучивание перевода..."
        }
        EnginePhase.READY -> when (currentUiLang) {
            AppUiLanguage.AR -> "الترجمة متزامنة"
            AppUiLanguage.EN -> "Subtitles synced"
            AppUiLanguage.RU -> "Субтитры синхронизированы"
        }
        EnginePhase.ERROR -> if (rawMessage == "WHISPER_NOT_INSTALLED") {
            whisperMissingAction
        } else {
            rawMessage.ifBlank {
                when (currentUiLang) {
                    AppUiLanguage.AR -> "حدث خطأ في المعالجة"
                    AppUiLanguage.EN -> "Processing error"
                    AppUiLanguage.RU -> "Ошибка обработки"
                }
            }
        }
    }
}

fun stringsFor(lang: AppUiLanguage): UiStrings = when (lang) {
    AppUiLanguage.AR -> UiStrings(
        appName = "OSAMA TRANSLATE",
        navLibrary = "المكتبة",
        navStudio = "المشغل",
        navModels = "النماذج",
        navSettings = "الإعدادات",
        heroTitle = "مترجم ومدبلج الفيديو المحلي",
        heroSubtitle = "عربي • إنجليزي • روسي — بدون مفاتيح API أو حسابات خارجية",
        pickGalleryVideo = "فيديو من المعرض",
        pickMkvFile = "ملف MP4 / MKV",
        openOnlineUrl = "رابط فيديو",
        enterVideoUrlTitle = "فتح رابط فيديو مباشر",
        videoUrlHint = "https://example.com/video.mp4 أو .m3u8",
        videoTitleHint = "اسم الفيديو (اختياري)",
        cancel = "إلغاء",
        open = "تشغيل",
        recentVideos = "مكتبة الفيديوهات",
        emptyLibraryTitle = "لا توجد فيديوهات بعد",
        emptyLibraryTip = "اختر فيديو MP4 أو MKV من جهازك أو الصق رابطاً مباشراً للبدء بالترجمة والدبلجة الفورية.",
        engineReadyBanner = "محرك Whisper والتعرف التلقائي جاهز للعمل دون إنترنت",
        engineSetupNeededBanner = "قم بتنزيل نموذج Whisper (78 MB) لتفعيل التعرف على الكلام محلياً",
        goToModels = "إدارة النماذج",
        sourceLangLabel = "لغة الفيديو",
        targetLangLabel = "ترجمة إلى",
        autoDetect = "تلقائي",
        dubbingLabel = "الدبلجة الصوتية",
        voiceMale = "صوت ذكر",
        voiceFemale = "صوت أنثى",
        autoDucking = "خفض صوت الفيديو أثناء الدبلجة",
        originalAudioVol = "صوت الفيديو الأصلي",
        dubbingAudioVol = "صوت الدبلجة",
        dubbingSpeed = "سرعة الدبلجة",
        liveSyncMode = "ترجمة فورية أثناء التشغيل",
        preTranslateAll = "ترجمة الفيديو بالكامل",
        stopBatch = "إيقاف الترجمة الشاملة",
        subtitleStyleBtn = "تخصيص الترجمة",
        exportSrtBtn = "تصدير SRT",
        transcriptTitle = "النص المترجم المتزامن",
        noSubtitlesYet = "شغّل الفيديو ليبدأ استخراج الصوت والتعرف والترجمة تلقائياً.",
        noVideoSelectedTitle = "اختر فيديو لبدء الاستوديو",
        noVideoSelectedTip = "يمكنك اختيار ملف محلي أو رابط مباشر من المكتبة.",
        selectVideoFromLibrary = "الذهاب للمكتبة",
        subFontSize = "حجم الخط",
        subBgOpacity = "شفافية الخلفية",
        subPositionTop = "عرض الترجمة في الأعلى",
        subBilingual = "عرض النص الأصلي والمترجم معاً",
        subBoldShadow = "خط عريض بحدود واضحة",
        subTextColor = "لون النص",
        modelsHeaderTitle = "مدير نماذج الذكاء الاصطناعي المحلية",
        storageUsedLabel = "المساحة المستخدمة للنماذج",
        whisperSectionTitle = "1. التعرف على الكلام (Whisper محلي)",
        translateSectionTitle = "2. حزم الترجمة دون إنترنت (عربي / إنجليزي / روسي)",
        piperSectionTitle = "3. أصوات الدبلجة الطبيعية (Piper VITS)",
        downloadBtn = "تنزيل",
        downloadingLabel = "جاري التنزيل...",
        activeLabel = "مفعّل",
        useModelBtn = "استخدام",
        deleteBtn = "حذف",
        testVoiceBtn = "تجربة الصوت",
        testVoiceSampleAr = "مرحباً بكم في تطبيق أسامة للترجمة الفورية والدبلجة.",
        testVoiceSampleEn = "Welcome to Osama Translate offline video dubbing.",
        testVoiceSampleRu = "Добро пожаловать в офлайн переводчик видео.",
        arabicFemaleNote = "ملاحظة صادقة: محرك Piper يوفر صوتاً عربياً ذكورياً طبيعياً (كريم). عند اختيار صوت أنثى بالعربية، يستخدم التطبيق صوت النظام على جهازك كبديل تلقائي.",
        settingsTitle = "الإعدادات والقاموس الحر",
        uiLanguageLabel = "لغة واجهة التطبيق",
        wifiOnlyLabel = "تنزيل النماذج عبر Wi-Fi فقط",
        rawModeTitle = "وضع الترجمة الحرة بدون رقابة",
        rawModeDesc = "ترجمة جميع الكلمات القاسية والعامية والشتائم كما هي دون حجب أو تشفير.",
        glossaryTitle = "القاموس الشخصي للمصطلحات القاسية والعامية",
        glossaryEmpty = "أضف كلمات أو تعابير عامية/قاسية لضمان ترجمتها حرفياً كما تريد.",
        addGlossaryTerm = "إضافة مصطلح جديد",
        sourceTermHint = "الكلمة الأصلية",
        targetTermHint = "الترجمة المطلوبة",
        addBtn = "إضافة",
        honestInfoTitle = "معلومات المحرك المحلي والشفافية",
        honestInfoBody = "• يعمل بالكامل بدون مفاتيح API أو حسابات سحابية.\n• التعرف على الكلام: Sherpa-ONNX Whisper.\n• استخراج الصوت: FFmpegKit + MediaCodec.\n• الترجمة: حزم ML Kit المحلية (تُحمّل مرة واحدة ~30MB لكل لغة، ثم تعمل دون إنترنت).\n• الدبلجة: أصوات Piper VITS العصبية + صوت النظام.",
        srtExportedMsg = "تم حفظ ملف الترجمة SRT بنجاح",
        invalidUrlMsg = "يرجى إدخال رابط يبدأ بـ http:// أو https://",
        whisperMissingAction = "نموذج Whisper غير مثبت — افتح تبويب النماذج لتنزيله"
    ).apply { currentUiLang = AppUiLanguage.AR }

    AppUiLanguage.EN -> UiStrings(
        appName = "OSAMA TRANSLATE",
        navLibrary = "Library",
        navStudio = "Studio",
        navModels = "Models",
        navSettings = "Settings",
        heroTitle = "Offline Video Translator & Dubber",
        heroSubtitle = "Arabic • English • Russian — Zero API keys or cloud accounts",
        pickGalleryVideo = "Gallery Video",
        pickMkvFile = "MP4 / MKV File",
        openOnlineUrl = "Video URL",
        enterVideoUrlTitle = "Open Online Video URL",
        videoUrlHint = "https://example.com/video.mp4 or .m3u8",
        videoTitleHint = "Video title (optional)",
        cancel = "Cancel",
        open = "Open",
        recentVideos = "Video Library",
        emptyLibraryTitle = "No videos yet",
        emptyLibraryTip = "Pick an MP4 or MKV file from your device or paste a direct video URL for real-time translation and dubbing.",
        engineReadyBanner = "Whisper ASR engine is installed and ready offline",
        engineSetupNeededBanner = "Download a Whisper model (78 MB) to enable offline speech recognition",
        goToModels = "Manage Models",
        sourceLangLabel = "Video Language",
        targetLangLabel = "Translate To",
        autoDetect = "Auto",
        dubbingLabel = "Voice Dubbing",
        voiceMale = "Male Voice",
        voiceFemale = "Female Voice",
        autoDucking = "Auto-lower video audio while dubbing",
        originalAudioVol = "Original Video Audio",
        dubbingAudioVol = "Dubbing Volume",
        dubbingSpeed = "Dubbing Speed",
        liveSyncMode = "Live real-time sync",
        preTranslateAll = "Pre-Translate Full Video",
        stopBatch = "Stop Full Translation",
        subtitleStyleBtn = "Subtitle Style",
        exportSrtBtn = "Export SRT",
        transcriptTitle = "Synchronized Transcript",
        noSubtitlesYet = "Press Play to start live FFmpeg audio extraction, speech recognition, and translation.",
        noVideoSelectedTitle = "Choose a video to open Studio",
        noVideoSelectedTip = "Select a local MP4/MKV file or stream URL from your Library.",
        selectVideoFromLibrary = "Go to Library",
        subFontSize = "Font Size",
        subBgOpacity = "Background Opacity",
        subPositionTop = "Show subtitles at top",
        subBilingual = "Show original + translated lines",
        subBoldShadow = "Bold text with drop shadow",
        subTextColor = "Text Color",
        modelsHeaderTitle = "Offline AI Model Manager",
        storageUsedLabel = "Model Storage Used",
        whisperSectionTitle = "1. Speech Recognition (Local Whisper)",
        translateSectionTitle = "2. Offline Translation Packs (AR / EN / RU)",
        piperSectionTitle = "3. Natural Dubbing Voices (Piper VITS)",
        downloadBtn = "Download",
        downloadingLabel = "Downloading...",
        activeLabel = "Active",
        useModelBtn = "Use",
        deleteBtn = "Delete",
        testVoiceBtn = "Test Voice",
        testVoiceSampleAr = "مرحباً بكم في تطبيق أسامة للترجمة الفورية والدبلجة.",
        testVoiceSampleEn = "Welcome to Osama Translate offline video dubbing.",
        testVoiceSampleRu = "Добро пожаловать в офлайн переводчик видео.",
        arabicFemaleNote = "Honest Note: Piper provides a natural male Arabic voice (Kareem). When Female Arabic is selected, the app uses your device's built-in Arabic TTS voice if available.",
        settingsTitle = "Settings & Raw Glossary",
        uiLanguageLabel = "App Interface Language",
        wifiOnlyLabel = "Download models over Wi-Fi only",
        rawModeTitle = "Raw Uncensored Translation Mode",
        rawModeDesc = "Translates harsh language, slang, and profanity directly without filtering or masking.",
        glossaryTitle = "Custom Raw & Slang Dictionary",
        glossaryEmpty = "Add custom slang or harsh terms to guarantee exact, unfiltered translations.",
        addGlossaryTerm = "Add Custom Term",
        sourceTermHint = "Original word/phrase",
        targetTermHint = "Exact translation",
        addBtn = "Add",
        honestInfoTitle = "Offline Engine Architecture & Transparency",
        honestInfoBody = "• Runs locally with zero API keys, accounts, or paid servers.\n• Speech Recognition: Sherpa-ONNX Whisper.\n• Audio Processing: FFmpegKit + MediaCodec.\n• Translation: ML Kit on-device packs (~30MB per language downloaded once, then 100% offline).\n• Dubbing: Piper VITS neural voices + Android System TTS fallback.",
        srtExportedMsg = "SRT subtitles exported successfully",
        invalidUrlMsg = "Please enter a URL starting with http:// or https://",
        whisperMissingAction = "Whisper model missing — open Models tab to download"
    ).apply { currentUiLang = AppUiLanguage.EN }

    AppUiLanguage.RU -> UiStrings(
        appName = "OSAMA TRANSLATE",
        navLibrary = "Библиотека",
        navStudio = "Студия",
        navModels = "Модели",
        navSettings = "Настройки",
        heroTitle = "Офлайн переводчик и дубляж видео",
        heroSubtitle = "Арабский • Английский • Русский — без API-ключей и облака",
        pickGalleryVideo = "Видео из галереи",
        pickMkvFile = "Файл MP4 / MKV",
        openOnlineUrl = "Ссылка на видео",
        enterVideoUrlTitle = "Открыть URL видео",
        videoUrlHint = "https://example.com/video.mp4 или .m3u8",
        videoTitleHint = "Название видео (необязательно)",
        cancel = "Отмена",
        open = "Открыть",
        recentVideos = "Библиотека видео",
        emptyLibraryTitle = "Видео пока нет",
        emptyLibraryTip = "Выберите файл MP4 или MKV на устройстве или вставьте прямую ссылку для перевода и дубляжа в реальном времени.",
        engineReadyBanner = "Движок Whisper установлен и готов к работе офлайн",
        engineSetupNeededBanner = "Скачайте модель Whisper (78 МБ) для распознавания речи",
        goToModels = "К моделям",
        sourceLangLabel = "Язык видео",
        targetLangLabel = "Перевод на",
        autoDetect = "Авто",
        dubbingLabel = "Голосовой дубляж",
        voiceMale = "Мужской",
        voiceFemale = "Женский",
        autoDucking = "Приглушать видео во время дубляжа",
        originalAudioVol = "Громкость оригинала",
        dubbingAudioVol = "Громкость дубляжа",
        dubbingSpeed = "Скорость дубляжа",
        liveSyncMode = "Перевод в реальном времени",
        preTranslateAll = "Перевести всё видео",
        stopBatch = "Остановить перевод",
        subtitleStyleBtn = "Стиль субтитров",
        exportSrtBtn = "Экспорт SRT",
        transcriptTitle = "Синхронизированный текст",
        noSubtitlesYet = "Нажмите Play для извлечения аудио и живого перевода.",
        noVideoSelectedTitle = "Выберите видео для запуска",
        noVideoSelectedTip = "Откройте локальный файл MP4/MKV или URL в библиотеке.",
        selectVideoFromLibrary = "В библиотеку",
        subFontSize = "Размер шрифта",
        subBgOpacity = "Прозрачность фона",
        subPositionTop = "Субтитры сверху",
        subBilingual = "Оригинал + перевод",
        subBoldShadow = "Жирный шрифт с тенью",
        subTextColor = "Цвет текста",
        modelsHeaderTitle = "Менеджер офлайн ИИ-моделей",
        storageUsedLabel = "Занято моделями",
        whisperSectionTitle = "1. Распознавание речи (Whisper)",
        translateSectionTitle = "2. Пакеты перевода офлайн (AR / EN / RU)",
        piperSectionTitle = "3. Нейронные голоса дубляжа (Piper VITS)",
        downloadBtn = "Скачать",
        downloadingLabel = "Загрузка...",
        activeLabel = "Активна",
        useModelBtn = "Выбрать",
        deleteBtn = "Удалить",
        testVoiceBtn = "Тест голоса",
        testVoiceSampleAr = "مرحباً بكم في تطبيق أسامة للترجمة الفورية والدبلجة.",
        testVoiceSampleEn = "Welcome to Osama Translate offline video dubbing.",
        testVoiceSampleRu = "Добро пожаловать в офлайн переводчик видео.",
        arabicFemaleNote = "Честное примечание: у Piper есть естественный мужской арабский голос (Kareem). Для женского арабского используется системный TTS устройства.",
        settingsTitle = "Настройки и словарь без цензуры",
        uiLanguageLabel = "Язык интерфейса",
        wifiOnlyLabel = "Скачивать модели только по Wi-Fi",
        rawModeTitle = "Режим перевода без цензуры",
        rawModeDesc = "Переводит грубые слова, сленг и ненормативную лексику напрямую без маскировки.",
        glossaryTitle = "Пользовательский словарь сленга и мата",
        glossaryEmpty = "Добавьте слова и выражения для гарантированно точного перевода без смягчения.",
        addGlossaryTerm = "Добавить слово/фразу",
        sourceTermHint = "Исходное слово",
        targetTermHint = "Точный перевод",
        addBtn = "Добавить",
        honestInfoTitle = "Архитектура и честные ограничения",
        honestInfoBody = "• Работает локально без API-ключей и аккаунтов.\n• Речь: Sherpa-ONNX Whisper.\n• Аудио: FFmpegKit + MediaCodec.\n• Перевод: ML Kit (~30 МБ на язык, загружается 1 раз, затем офлайн).\n• Озвучка: Piper VITS + системный TTS.",
        srtExportedMsg = "Субтитры SRT сохранены",
        invalidUrlMsg = "Введите URL, начинающийся с http:// или https://",
        whisperMissingAction = "Модель Whisper не установлена — скачайте во вкладке Модели"
    ).apply { currentUiLang = AppUiLanguage.RU }
}
