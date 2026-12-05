package com.example.engine

import android.util.Log
import com.example.data.local.VideoRepository
import com.example.model.TargetLanguage
import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.nl.languageid.LanguageIdentification
import com.google.mlkit.nl.languageid.LanguageIdentificationOptions
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.Translator
import com.google.mlkit.nl.translate.TranslatorOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

class OfflineTranslationEngine(
    private val videoRepository: VideoRepository
) {
    private val languageIdentifier by lazy {
        runCatching {
            LanguageIdentification.getClient(
                LanguageIdentificationOptions.Builder()
                    .setConfidenceThreshold(0.35f)
                    .build()
            )
        }.getOrNull()
    }

    private val translatorCache = ConcurrentHashMap<String, Translator>()
    private val cacheMutex = Mutex()

    suspend fun detectLanguage(text: String, hintLang: TargetLanguage? = null): TargetLanguage {
        // Fast Unicode script heuristic for Arabic and Cyrillic (works instantaneously & 100% offline)
        val scriptLang = detectScriptLanguage(text)
        if (scriptLang != null) return scriptLang

        if (hintLang != null) return hintLang

        val identifier = languageIdentifier ?: return TargetLanguage.ENGLISH
        return withContext(Dispatchers.Default) {
            suspendCancellableCoroutine { cont ->
                identifier.identifyLanguage(text)
                    .addOnSuccessListener { code ->
                        val detected = TargetLanguage.fromCode(code) ?: TargetLanguage.ENGLISH
                        if (cont.isActive) cont.resume(detected)
                    }
                    .addOnFailureListener {
                        if (cont.isActive) cont.resume(TargetLanguage.ENGLISH)
                    }
            }
        }
    }

    suspend fun translate(
        text: String,
        sourceLang: TargetLanguage,
        targetLang: TargetLanguage,
        rawUnfilteredMode: Boolean,
        wifiOnly: Boolean
    ): String {
        val cleaned = normalizeForTranslation(text)
        if (cleaned.isEmpty()) return ""

        // Step 1: Merge user custom glossary (highest priority) + built-in raw colloquial terms (when unfiltered)
        val userEntries = videoRepository.getGlossaryForPair(sourceLang.code, targetLang.code)
        val mergedTerms = buildMergedGlossary(userEntries, sourceLang, targetLang, rawUnfilteredMode)

        if (sourceLang == targetLang) {
            return applyBoundarySafeGlossary(cleaned, mergedTerms)
        }

        // Preserve placeholders for raw/slang terms using Unicode word boundaries so unrelated words aren't corrupted
        val (workingText, replacements) = if (rawUnfilteredMode && mergedTerms.isNotEmpty()) {
            applyGlossaryPlaceholders(cleaned, mergedTerms)
        } else {
            cleaned to emptyList()
        }

        // Step 2: Run local on-device ML Kit Translation (zero cloud calls, zero profanity censoring)
        val translator = getOrCreateTranslator(sourceLang, targetLang, wifiOnly)
        var translated = withContext(Dispatchers.Default) {
            suspendCancellableCoroutine { cont ->
                translator.translate(workingText)
                    .addOnSuccessListener { result ->
                        if (cont.isActive) cont.resume(result)
                    }
                    .addOnFailureListener { ex ->
                        Log.e("OfflineTranslation", "Translation failed ${sourceLang.code}->${targetLang.code}", ex)
                        if (cont.isActive) cont.resumeWithException(ex)
                    }
            }
        }

        // Step 3: Restore user/raw glossary terms verbatim
        translated = restoreGlossaryPlaceholders(translated, replacements)

        return translated.replace(Regex("""\s+"""), " ").trim()
    }

    private suspend fun getOrCreateTranslator(
        sourceLang: TargetLanguage,
        targetLang: TargetLanguage,
        wifiOnly: Boolean
    ): Translator {
        val key = "${sourceLang.code}_${targetLang.code}"
        translatorCache[key]?.let { return it }

        return cacheMutex.withLock {
            translatorCache[key]?.let { return it }
            val options = TranslatorOptions.Builder()
                .setSourceLanguage(ModelDownloadManager.toMlKitLangCode(sourceLang))
                .setTargetLanguage(ModelDownloadManager.toMlKitLangCode(targetLang))
                .build()
            val translator = Translation.getClient(options)
            val conditionsBuilder = DownloadConditions.Builder()
            if (wifiOnly) conditionsBuilder.requireWifi()

            suspendCancellableCoroutine { cont ->
                translator.downloadModelIfNeeded(conditionsBuilder.build())
                    .addOnSuccessListener {
                        translatorCache[key] = translator
                        if (cont.isActive) cont.resume(translator)
                    }
                    .addOnFailureListener { ex ->
                        translator.close()
                        if (cont.isActive) cont.resumeWithException(ex)
                    }
            }
            translator
        }
    }

    fun close() {
        translatorCache.values.forEach { it.close() }
        translatorCache.clear()
        runCatching { languageIdentifier?.close() }
    }

    companion object {
        private val BUILTIN_RAW_TERMS: Map<Pair<String, String>, List<Pair<String, String>>> = mapOf(
            ("en" to "ar") to listOf(
                "motherfucker" to "ابن العاهرة",
                "son of a bitch" to "ابن الكلبة",
                "what the fuck" to "ما هذه اللعنة",
                "what the hell" to "ما الجحيم",
                "bullshit" to "هراء لعين",
                "asshole" to "حقير سافل",
                "bitch" to "عاهرة",
                "bastard" to "نذل",
                "fuck off" to "انقلع",
                "fuck" to "تباً",
                "fucking" to "اللعين",
                "shit" to "اللعنة",
                "damn" to "اللعنة",
                "idiot" to "غبي",
                "stupid" to "أحمق"
            ),
            ("en" to "ru") to listOf(
                "motherfucker" to "ублюдок",
                "son of a bitch" to "сукин сын",
                "what the fuck" to "какого чёрта",
                "bullshit" to "чушь собачья",
                "asshole" to "мудак",
                "bitch" to "сука",
                "bastard" to "ублюдок",
                "fuck off" to "отвали",
                "fuck" to "чёрт возьми",
                "shit" to "дерьмо"
            ),
            ("ru" to "ar") to listOf(
                "блять" to "اللعنة",
                "блядь" to "عاهرة",
                "сука" to "عاهرة",
                "сукин сын" to "ابن الكلبة",
                "пиздец" to "كارثة لعينة",
                "нахуй" to "إلى الجحيم",
                "пошёл нахуй" to "اذهب إلى الجحيم",
                "мудак" to "أحمق حقير",
                "дерьмо" to "قذارة",
                "ублюдок" to "نذل"
            ),
            ("ru" to "en") to listOf(
                "блять" to "fuck",
                "блядь" to "bitch",
                "сука" to "bitch",
                "пиздец" to "fucked up",
                "нахуй" to "to hell",
                "мудак" to "asshole",
                "дерьмо" to "shit",
                "ублюдок" to "bastard"
            ),
            ("ar" to "en") to listOf(
                "ابن الكلب" to "son of a bitch",
                "عاهرة" to "bitch",
                "حقير" to "asshole",
                "نذل" to "bastard",
                "تبا لك" to "fuck you",
                "يلعن" to "damn"
            ),
            ("ar" to "ru") to listOf(
                "ابن الكلب" to "сукин сын",
                "عاهرة" to "сука",
                "حقير" to "мудак",
                "نذل" to "ублюдок",
                "تبا لك" to "чёрт тебя дери",
                "يلعن" to "чёрт возьми"
            )
        )

        fun normalizeForTranslation(text: String): String {
            return text.trim()
                .replace(Regex("""[ \t\u00A0]+"""), " ")
                .replace(Regex("""([!?.,،؛])\1{2,}"""), "$1")
                .trim()
        }

        fun detectScriptLanguage(text: String): TargetLanguage? {
            var arabicCount = 0
            var cyrillicCount = 0
            var latinCount = 0
            for (ch in text) {
                when (Character.UnicodeBlock.of(ch)) {
                    Character.UnicodeBlock.ARABIC,
                    Character.UnicodeBlock.ARABIC_SUPPLEMENT,
                    Character.UnicodeBlock.ARABIC_EXTENDED_A,
                    Character.UnicodeBlock.ARABIC_PRESENTATION_FORMS_A,
                    Character.UnicodeBlock.ARABIC_PRESENTATION_FORMS_B -> arabicCount++
                    Character.UnicodeBlock.CYRILLIC,
                    Character.UnicodeBlock.CYRILLIC_SUPPLEMENTARY -> cyrillicCount++
                    Character.UnicodeBlock.BASIC_LATIN -> if (ch.isLetter()) latinCount++
                    else -> Unit
                }
            }
            return when {
                arabicCount > cyrillicCount && arabicCount > latinCount && arabicCount >= 1 -> TargetLanguage.ARABIC
                cyrillicCount > arabicCount && cyrillicCount > latinCount && cyrillicCount >= 1 -> TargetLanguage.RUSSIAN
                latinCount > arabicCount && latinCount > cyrillicCount && latinCount >= 3 -> TargetLanguage.ENGLISH
                else -> null
            }
        }

        internal fun buildMergedGlossary(
            userEntries: List<com.example.data.local.CustomGlossaryEntity>,
            sourceLang: TargetLanguage,
            targetLang: TargetLanguage,
            rawUnfilteredMode: Boolean
        ): List<Pair<String, String>> {
            val userPairs = userEntries
                .filter { it.sourceTerm.isNotBlank() && it.targetTranslation.isNotBlank() }
                .map { it.sourceTerm.trim() to it.targetTranslation.trim() }
            if (!rawUnfilteredMode) return userPairs

            val userKeys = userPairs.map { it.first.lowercase() }.toHashSet()
            val builtIn = BUILTIN_RAW_TERMS[sourceLang.code to targetLang.code].orEmpty()
                .filter { (src, _) -> !userKeys.contains(src.lowercase()) }
            return (userPairs + builtIn).sortedByDescending { it.first.length }
        }

        fun applyBoundarySafeGlossary(text: String, terms: List<Pair<String, String>>): String {
            var result = text
            for ((src, tgt) in terms) {
                if (src.isBlank()) continue
                val regex = Regex("(?<![\\p{L}\\p{N}])" + Regex.escape(src) + "(?![\\p{L}\\p{N}])", RegexOption.IGNORE_CASE)
                result = regex.replace(result) { Regex.escapeReplacement(tgt) }
            }
            return result
        }

        fun applyGlossaryPlaceholders(
            text: String,
            terms: List<Pair<String, String>>
        ): Pair<String, List<Pair<String, String>>> {
            var workingText = text
            val replacements = mutableListOf<Pair<String, String>>()
            terms.forEachIndexed { index, (src, tgt) ->
                if (src.isBlank()) return@forEachIndexed
                val regex = Regex("(?<![\\p{L}\\p{N}])" + Regex.escape(src) + "(?![\\p{L}\\p{N}])", RegexOption.IGNORE_CASE)
                if (regex.containsMatchIn(workingText)) {
                    val token = "XRAW${index}X"
                    workingText = regex.replace(workingText, token)
                    replacements.add(token to tgt)
                }
            }
            return workingText to replacements
        }

        fun restoreGlossaryPlaceholders(
            translatedText: String,
            replacements: List<Pair<String, String>>
        ): String {
            var result = translatedText
            for ((token, targetTerm) in replacements) {
                result = result.replace(token, targetTerm, ignoreCase = true)
            }
            return result
        }
    }
}
