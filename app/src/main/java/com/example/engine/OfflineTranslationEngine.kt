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
    private val translationMemory = object : LinkedHashMap<String, String>(256, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, String>?): Boolean = size > 256
    }

    suspend fun detectLanguage(text: String, hintLang: TargetLanguage? = null): TargetLanguage {
        // Fast Unicode script heuristic for Arabic, Cyrillic, and Turkish diacritics
        val scriptLang = detectScriptLanguage(text)
        if (scriptLang != null) return scriptLang

        val identifier = languageIdentifier ?: return (hintLang ?: TargetLanguage.ENGLISH)
        val identified = withContext(Dispatchers.Default) {
            suspendCancellableCoroutine { cont ->
                identifier.identifyLanguage(text)
                    .addOnSuccessListener { code ->
                        val detected = TargetLanguage.fromCode(code)
                        if (cont.isActive) cont.resume(detected)
                    }
                    .addOnFailureListener {
                        if (cont.isActive) cont.resume(null)
                    }
            }
        }
        return identified ?: hintLang ?: TargetLanguage.ENGLISH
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

        val userEntries = videoRepository.getGlossaryForPair(sourceLang.code, targetLang.code)
        val mergedTerms = buildMergedGlossary(userEntries, sourceLang, targetLang, rawUnfilteredMode)

        if (sourceLang == targetLang) {
            return polishTranslatedText(applyBoundarySafeGlossary(cleaned, mergedTerms), targetLang)
        }

        val memKey = "${sourceLang.code}:${targetLang.code}:$rawUnfilteredMode:${mergedTerms.size}:$cleaned"
        if (userEntries.isEmpty()) {
            synchronized(translationMemory) {
                translationMemory[memKey]?.let { return it }
            }
        }

        val translator = getOrCreateTranslator(sourceLang, targetLang, wifiOnly)
        val clauses = splitIntoClauses(cleaned)

        val translatedClauses = ArrayList<String>(clauses.size)
        for (clause in clauses) {
            val (workingText, replacements) = if (rawUnfilteredMode && mergedTerms.isNotEmpty()) {
                applyGlossaryPlaceholders(clause, mergedTerms)
            } else {
                clause to emptyList()
            }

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

            translated = restoreGlossaryPlaceholders(translated, replacements)
            if (translated.isNotBlank()) {
                translatedClauses.add(translated.trim())
            }
        }

        val joined = polishTranslatedText(translatedClauses.joinToString(" "), targetLang)
        if (userEntries.isEmpty() && joined.isNotEmpty()) {
            synchronized(translationMemory) {
                translationMemory[memKey] = joined
            }
        }
        return joined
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
                "no way" to "مستحيل",
                "you're kidding" to "أنت تمزح",
                "shut the fuck up" to "اخرس اللعنة عليك",
                "shut up" to "اخرس",
                "get out of here" to "اخرج من هنا",
                "bullshit" to "هراء لعين",
                "asshole" to "حقير سافل",
                "bitch" to "عاهرة",
                "bastard" to "نذل",
                "fuck off" to "انقلع",
                "fuck you" to "تباً لك",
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
                "what the hell" to "что за чёрт",
                "shut up" to "заткнись",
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
                "заткнись" to "اخرس",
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
                "заткнись" to "shut up",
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
                "يلعن" to "damn",
                "اخرس" to "shut up"
            ),
            ("ar" to "ru") to listOf(
                "ابن الكلب" to "сукин сын",
                "عاهرة" to "сука",
                "حقير" to "мудак",
                "نذل" to "ублюдок",
                "تبا لك" to "чёрт тебя дери",
                "يلعن" to "чёрт возьми",
                "اخرس" to "заткнись"
            ),
            ("ar" to "tr") to listOf(
                "ابن الكلب" to "köpek oğlu",
                "حقير" to "pislik",
                "نذل" to "alçak",
                "تبا لك" to "lanet olsun sana",
                "اخرس" to "kes sesini"
            ),
            ("tr" to "ar") to listOf(
                "orospu çocuğu" to "ابن العاهرة",
                "siktir git" to "انقلع",
                "siktir" to "تباً",
                "amına koyayım" to "اللعنة",
                "kes sesini" to "اخرس",
                "gerizekalı" to "غبي أحمق",
                "aptal" to "أحمق"
            ),
            ("tr" to "en") to listOf(
                "orospu çocuğu" to "son of a bitch",
                "siktir git" to "fuck off",
                "siktir" to "fuck",
                "kes sesini" to "shut up",
                "gerizekalı" to "idiot",
                "aptal" to "stupid"
            ),
            ("tr" to "ru") to listOf(
                "orospu çocuğu" to "сукин сын",
                "siktir git" to "проваливай",
                "siktir" to "чёрт",
                "gerizekalı" to "придурок",
                "aptal" to "дурак"
            ),
            ("en" to "tr") to listOf(
                "son of a bitch" to "orospu çocuğu",
                "fuck off" to "siktir git",
                "fuck" to "siktir",
                "shut up" to "kapa çeneni",
                "bullshit" to "saçmalık",
                "asshole" to "pislik herif",
                "bitch" to "orospu",
                "bastard" to "piç"
            )
        )

        fun normalizeForTranslation(text: String): String {
            return text.trim()
                .replace(Regex("""[ \t\u00A0]+"""), " ")
                .replace(Regex("""([!?.,،؛])\1{2,}"""), "$1")
                .trim()
        }

        /**
         * Splits long multi-sentence transcripts cleanly at punctuation boundaries
         * so ML Kit translates each clause with full grammatical context.
         */
        fun splitIntoClauses(text: String): List<String> {
            val cleaned = normalizeForTranslation(text)
            if (cleaned.length <= 52) return listOf(cleaned)
            val rawParts = cleaned.split(Regex("""(?<=[.!?؟؛])\s+"""))
                .map { it.trim() }
                .filter { it.isNotEmpty() }
            if (rawParts.size <= 1) return listOf(cleaned)

            // Merge tiny fragments (< 14 chars) with the next clause so context isn't lost
            val merged = ArrayList<String>(rawParts.size)
            var buffer = ""
            for (part in rawParts) {
                buffer = if (buffer.isEmpty()) part else "$buffer $part"
                if (buffer.length >= 16) {
                    merged.add(buffer)
                    buffer = ""
                }
            }
            if (buffer.isNotEmpty()) {
                if (merged.isNotEmpty()) {
                    merged[merged.lastIndex] = "${merged.last()} $buffer"
                } else {
                    merged.add(buffer)
                }
            }
            return merged
        }

        fun polishTranslatedText(text: String, targetLang: TargetLanguage): String {
            var res = text.replace(Regex("""\s+([,.!?،؛؟])"""), "$1")
                .replace(Regex("""\s+"""), " ")
                .trim()
            if (targetLang == TargetLanguage.ARABIC) {
                res = res.replace('?', '؟')
                    .replace(';', '؛')
                    .replace(Regex("""(\p{InArabic})\s*,\s*(\p{InArabic})"""), "$1، $2")
            }
            return res
        }

        fun detectScriptLanguage(text: String): TargetLanguage? {
            var arabicCount = 0
            var cyrillicCount = 0
            var latinCount = 0
            var turkishExclusiveCount = 0
            for (ch in text) {
                when (ch) {
                    'ğ', 'Ğ', 'ş', 'Ş', 'ı', 'İ' -> {
                        turkishExclusiveCount++
                        latinCount++
                        continue
                    }
                    'ç', 'Ç', 'ö', 'Ö', 'ü', 'Ü' -> {
                        latinCount++
                        continue
                    }
                }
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
                turkishExclusiveCount >= 1 && latinCount >= arabicCount && latinCount >= cyrillicCount -> TargetLanguage.TURKISH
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
