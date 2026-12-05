package com.example.engine

import android.content.Context
import android.util.Log
import com.example.model.AiModelSpec
import com.example.model.ModelCatalog
import com.example.model.ModelCategory
import com.example.model.ModelDownloadState
import com.example.model.TargetLanguage
import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.common.model.RemoteModelManager
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.nl.translate.TranslateRemoteModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.apache.commons.compress.compressors.bzip2.BZip2CompressorInputStream
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

class ModelDownloadManager(private val context: Context) {

    private val modelsRootDir: File = File(context.filesDir, "ai_models").apply { mkdirs() }
    private val tempDir: File = File(context.cacheDir, "model_downloads").apply { mkdirs() }

    private val client = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    private val activeJobs = ConcurrentHashMap<String, Job>()

    private val _states = MutableStateFlow<Map<String, ModelDownloadState>>(
        ModelCatalog.allModels.associate { spec ->
            spec.id to ModelDownloadState(modelId = spec.id)
        }
    )
    val states: StateFlow<Map<String, ModelDownloadState>> = _states.asStateFlow()

    suspend fun refreshAllStatuses() = withContext(Dispatchers.IO) {
        val updated = HashMap<String, ModelDownloadState>()
        for (spec in ModelCatalog.allModels) {
            val current = _states.value[spec.id] ?: ModelDownloadState(spec.id)
            if (current.isDownloading) {
                updated[spec.id] = current
                continue
            }
            val installed = when (spec.category) {
                ModelCategory.TRANSLATE_MLKIT -> isMlKitLanguageInstalled(spec.language!!)
                else -> isArchiveModelInstalled(spec)
            }
            updated[spec.id] = current.copy(
                isInstalled = installed,
                progress = if (installed) 1f else 0f,
                error = null
            )
        }
        _states.value = updated
    }

    fun getModelRootDir(modelId: String): File = File(modelsRootDir, modelId)

    fun resolveFileInModel(spec: AiModelSpec, fileName: String): File? {
        val baseDir = getModelRootDir(spec.id)
        if (!baseDir.exists()) return null
        val direct = File(baseDir, fileName)
        if (direct.exists()) return direct
        if (spec.archiveSubDir.isNotEmpty()) {
            val nested = File(File(baseDir, spec.archiveSubDir), fileName)
            if (nested.exists()) return nested
        }
        return baseDir.walkTopDown().firstOrNull { it.isFile && it.name == fileName }
    }

    fun resolveEspeakDataDir(): File? {
        val spec = ModelCatalog.espeakDataSpec
        val baseDir = getModelRootDir(spec.id)
        if (!baseDir.exists()) return null
        val directPhontab = File(baseDir, "phontab")
        if (directPhontab.exists()) return baseDir
        val nested = File(baseDir, "espeak-ng-data")
        if (File(nested, "phontab").exists()) return nested
        return baseDir.walkTopDown().firstOrNull { it.isFile && it.name == "phontab" }?.parentFile
    }

    fun isArchiveModelInstalled(spec: AiModelSpec): Boolean {
        if (spec.requiredFiles.isEmpty()) return false
        return spec.requiredFiles.all { required -> resolveFileInModel(spec, required) != null }
    }

    suspend fun isMlKitLanguageInstalled(language: TargetLanguage): Boolean {
        val manager = runCatching { RemoteModelManager.getInstance() }.getOrNull() ?: return false
        val mlCode = toMlKitLangCode(language)
        val model = TranslateRemoteModel.Builder(mlCode).build()
        return suspendCancellableCoroutine { cont ->
            manager.isModelDownloaded(model)
                .addOnSuccessListener { downloaded ->
                    if (cont.isActive) cont.resume(downloaded)
                }
                .addOnFailureListener {
                    if (cont.isActive) cont.resume(false)
                }
        }
    }

    suspend fun downloadModel(spec: AiModelSpec, wifiOnly: Boolean) = coroutineScope {
        if (activeJobs[spec.id]?.isActive == true) return@coroutineScope

        val job = launch(Dispatchers.IO) {
            try {
                updateState(spec.id) {
                    it.copy(isDownloading = true, progress = 0f, error = null, statusDetail = "Starting...")
                }

                when (spec.category) {
                    ModelCategory.TRANSLATE_MLKIT -> {
                        val lang = spec.language ?: throw IllegalStateException("Language missing")
                        downloadMlKitLanguage(spec.id, lang, wifiOnly)
                    }
                    ModelCategory.TTS_PIPER -> {
                        // Ensure espeak-ng-data is downloaded first for Piper VITS voices
                        if (!isArchiveModelInstalled(ModelCatalog.espeakDataSpec)) {
                            updateState(spec.id) { it.copy(statusDetail = "Downloading phoneme data (espeak-ng)...") }
                            downloadAndExtractTarBz2(ModelCatalog.espeakDataSpec, parentTrackId = null)
                            refreshSingleArchiveState(ModelCatalog.espeakDataSpec)
                        }
                        downloadAndExtractTarBz2(spec, parentTrackId = spec.id)
                    }
                    else -> {
                        downloadAndExtractTarBz2(spec, parentTrackId = spec.id)
                    }
                }

                val installed = when (spec.category) {
                    ModelCategory.TRANSLATE_MLKIT -> isMlKitLanguageInstalled(spec.language!!)
                    else -> isArchiveModelInstalled(spec)
                }

                updateState(spec.id) {
                    it.copy(
                        isDownloading = false,
                        isInstalled = installed,
                        progress = if (installed) 1f else 0f,
                        statusDetail = if (installed) "Ready" else "Verification failed",
                        error = if (installed) null else "Required model files missing after extraction"
                    )
                }
            } catch (ce: CancellationException) {
                updateState(spec.id) {
                    it.copy(isDownloading = false, progress = 0f, statusDetail = "Cancelled", error = null)
                }
                throw ce
            } catch (e: Exception) {
                Log.e("ModelDownloadManager", "Failed to download ${spec.id}", e)
                updateState(spec.id) {
                    it.copy(
                        isDownloading = false,
                        progress = 0f,
                        statusDetail = "",
                        error = e.message ?: "Download error"
                    )
                }
            } finally {
                activeJobs.remove(spec.id)
            }
        }
        activeJobs[spec.id] = job
        job.join()
    }

    fun cancelDownload(modelId: String) {
        activeJobs[modelId]?.cancel()
        activeJobs.remove(modelId)
    }

    suspend fun deleteModel(spec: AiModelSpec) = withContext(Dispatchers.IO) {
        cancelDownload(spec.id)
        if (spec.category == ModelCategory.TRANSLATE_MLKIT) {
            val mlCode = toMlKitLangCode(spec.language!!)
            val model = TranslateRemoteModel.Builder(mlCode).build()
            suspendCancellableCoroutine<Unit> { cont ->
                RemoteModelManager.getInstance().deleteDownloadedModel(model)
                    .addOnSuccessListener { if (cont.isActive) cont.resume(Unit) }
                    .addOnFailureListener { if (cont.isActive) cont.resume(Unit) }
            }
        } else {
            getModelRootDir(spec.id).deleteRecursively()
        }
        refreshAllStatuses()
    }

    private suspend fun downloadMlKitLanguage(
        modelId: String,
        language: TargetLanguage,
        wifiOnly: Boolean
    ) {
        val mlCode = toMlKitLangCode(language)
        val model = TranslateRemoteModel.Builder(mlCode).build()
        val conditionsBuilder = DownloadConditions.Builder()
        if (wifiOnly) conditionsBuilder.requireWifi()
        val conditions = conditionsBuilder.build()

        updateState(modelId) { it.copy(progress = 0.25f, statusDetail = "Downloading offline pack...") }

        suspendCancellableCoroutine { cont ->
            RemoteModelManager.getInstance().download(model, conditions)
                .addOnSuccessListener {
                    if (cont.isActive) cont.resume(Unit)
                }
                .addOnFailureListener { ex ->
                    if (cont.isActive) cont.resumeWithException(ex)
                }
        }
    }

    private fun downloadAndExtractTarBz2(spec: AiModelSpec, parentTrackId: String?) {
        val archiveFile = File(tempDir, "${spec.id}.tar.bz2")
        val targetDir = getModelRootDir(spec.id)
        if (targetDir.exists()) targetDir.deleteRecursively()
        targetDir.mkdirs()

        val request = Request.Builder().url(spec.downloadUrl).build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw IllegalStateException("HTTP ${response.code}: ${response.message}")
            }
            val body = response.body ?: throw IllegalStateException("Empty download response")
            val contentLength = body.contentLength()
            val totalEstimated = if (contentLength > 0) contentLength else spec.approxSizeMb * 1024L * 1024L

            body.byteStream().use { input ->
                FileOutputStream(archiveFile).use { output ->
                    val buffer = ByteArray(16 * 1024)
                    var bytesRead: Int
                    var downloaded = 0L
                    var lastNotify = 0L

                    while (input.read(buffer).also { bytesRead = it } != -1) {
                        output.write(buffer, 0, bytesRead)
                        downloaded += bytesRead
                        val now = System.currentTimeMillis()
                        if (now - lastNotify > 150L) {
                            lastNotify = now
                            val pct = (downloaded.toFloat() / totalEstimated.toFloat()).coerceIn(0f, 0.85f)
                            val trackId = parentTrackId ?: spec.id
                            updateState(trackId) {
                                it.copy(
                                    progress = pct,
                                    downloadedBytes = downloaded,
                                    totalBytes = totalEstimated,
                                    statusDetail = "${downloaded / (1024 * 1024)} / ${totalEstimated / (1024 * 1024)} MB"
                                )
                            }
                        }
                    }
                }
            }
        }

        val trackId = parentTrackId ?: spec.id
        updateState(trackId) { it.copy(progress = 0.9f, statusDetail = "Extracting model archive...") }

        extractTarBz2(archiveFile, targetDir)
        archiveFile.delete()
    }

    private fun extractTarBz2(archiveFile: File, destDir: File) {
        val canonicalDest = destDir.canonicalPath
        FileInputStream(archiveFile).use { fis ->
            BufferedInputStream(fis).use { bis ->
                BZip2CompressorInputStream(bis).use { bzIn ->
                    TarArchiveInputStream(bzIn).use { tarIn ->
                        var entry = tarIn.nextEntry
                        val buffer = ByteArray(16 * 1024)
                        while (entry != null) {
                            val outFile = File(destDir, entry.name)
                            if (!outFile.canonicalPath.startsWith(canonicalDest + File.separator) &&
                                outFile.canonicalPath != canonicalDest
                            ) {
                                throw SecurityException("Blocked invalid archive entry: ${entry.name}")
                            }
                            if (entry.isDirectory) {
                                outFile.mkdirs()
                            } else {
                                outFile.parentFile?.mkdirs()
                                FileOutputStream(outFile).use { fos ->
                                    var len: Int
                                    while (tarIn.read(buffer).also { len = it } != -1) {
                                        fos.write(buffer, 0, len)
                                    }
                                }
                            }
                            entry = tarIn.nextEntry
                        }
                    }
                }
            }
        }
    }

    private fun refreshSingleArchiveState(spec: AiModelSpec) {
        val installed = isArchiveModelInstalled(spec)
        updateState(spec.id) {
            it.copy(isInstalled = installed, isDownloading = false, progress = if (installed) 1f else 0f)
        }
    }

    private fun updateState(modelId: String, transform: (ModelDownloadState) -> ModelDownloadState) {
        _states.update { map ->
            val current = map[modelId] ?: ModelDownloadState(modelId)
            map + (modelId to transform(current))
        }
    }

    fun getInstalledStorageBytes(): Long {
        if (!modelsRootDir.exists()) return 0L
        return modelsRootDir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
    }

    companion object {
        fun toMlKitLangCode(language: TargetLanguage): String = when (language) {
            TargetLanguage.ARABIC -> TranslateLanguage.ARABIC
            TargetLanguage.ENGLISH -> TranslateLanguage.ENGLISH
            TargetLanguage.RUSSIAN -> TranslateLanguage.RUSSIAN
            TargetLanguage.TURKISH -> TranslateLanguage.TURKISH
        }
    }
}
