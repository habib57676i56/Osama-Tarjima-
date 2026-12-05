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
        val scriptLang = detectByUnicodeScript(text)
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
        val cleaned = text.trim()
        if (cleaned.isEmpty()) return ""

        // Step 1: Apply user's custom raw glossary pre-substitutions if exact whole-phrase match exists
        val customEntries = videoRepository.getGlossaryForPair(sourceLang.code, targetLang.code)
        if (sourceLang == targetLang) {
            return applyGlossary(cleaned, customEntries)
        }

        // Preserve placeholders for custom glossary terms so neural MT doesn't alter or soften them
        var workingText = cleaned
        val replacements = mutableListOf<Pair<String, String>>()
        if (rawUnfilteredMode && customEntries.isNotEmpty()) {
            customEntries.forEachIndexed { index, entry ->
                if (entry.sourceTerm.isNotBlank() && workingText.contains(entry.sourceTerm, ignoreCase = true)) {
                    val token = "XRAW${index}X"
                    workingText = workingText.replace(entry.sourceTerm, token, ignoreCase = true)
                    replacements.add(token to entry.targetTranslation)
                }
            }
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

        // Step 3: Restore user custom raw glossary terms verbatim
        for ((token, targetTerm) in replacements) {
            translated = translated.replace(token, targetTerm, ignoreCase = true)
        }

        return translated.trim()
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

    private fun applyGlossary(
        text: String,
        entries: List<com.example.data.local.CustomGlossaryEntity>
    ): String {
        var result = text
        for (entry in entries) {
            if (entry.sourceTerm.isNotBlank()) {
                result = result.replace(entry.sourceTerm, entry.targetTranslation, ignoreCase = true)
            }
        }
        return result
    }

    private fun detectByUnicodeScript(text: String): TargetLanguage? {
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
            arabicCount > cyrillicCount && arabicCount > latinCount && arabicCount >= 2 -> TargetLanguage.ARABIC
            cyrillicCount > arabicCount && cyrillicCount > latinCount && cyrillicCount >= 2 -> TargetLanguage.RUSSIAN
            latinCount > arabicCount && latinCount > cyrillicCount && latinCount >= 3 -> TargetLanguage.ENGLISH
            else -> null
        }
    }

    fun close() {
        translatorCache.values.forEach { it.close() }
        translatorCache.clear()
        runCatching { languageIdentifier?.close() }
    }
}
