package com.nova.aakif.data.repository

import android.content.Context
import android.os.StatFs
import com.nova.aakif.data.model.LanguageCatalog
import com.nova.aakif.data.model.LanguageInfo
import com.nova.aakif.data.model.MixedAsrModelVariant
import com.nova.aakif.data.model.PackStatus
import com.nova.aakif.data.model.SileroVadModelInfo
import com.nova.aakif.data.model.SpeakerModelVariant
import com.nova.aakif.data.model.VoskVariant
import com.nova.aakif.data.model.formatByteSize
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.zip.ZipInputStream

data class InstalledModelPaths(
    val modelFile: File,
    val tokensFile: File
)

data class InstalledWhisperPaths(
    val encoderFile: File,
    val decoderFile: File,
    val tokensFile: File,
    val variant: MixedAsrModelVariant
)

class LanguagePackRepository(private val context: Context) {

    private val client = OkHttpClient.Builder()
        .connectTimeout(25, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    private val modelsRoot: File by lazy {
        File(context.filesDir, "models").apply { mkdirs() }
    }

    private val sherpaRoot: File by lazy {
        File(modelsRoot, "sherpa").apply { mkdirs() }
    }

    private val voskRoot: File by lazy {
        File(modelsRoot, "vosk").apply { mkdirs() }
    }

    private val speakerRoot: File by lazy {
        File(modelsRoot, "speaker").apply { mkdirs() }
    }

    private val vadRoot: File by lazy {
        File(modelsRoot, "vad").apply { mkdirs() }
    }

    private val whisperRoot: File by lazy {
        File(modelsRoot, "whisper").apply { mkdirs() }
    }

    private val _packStatuses = MutableStateFlow<Map<String, PackStatus>>(emptyMap())
    val packStatuses: StateFlow<Map<String, PackStatus>> = _packStatuses.asStateFlow()

    private val _voskStatuses = MutableStateFlow<Map<String, PackStatus>>(emptyMap())
    val voskStatuses: StateFlow<Map<String, PackStatus>> = _voskStatuses.asStateFlow()

    private val _speakerStatuses = MutableStateFlow<Map<String, PackStatus>>(emptyMap())
    val speakerStatuses: StateFlow<Map<String, PackStatus>> = _speakerStatuses.asStateFlow()

    private val _mixedStatuses = MutableStateFlow<Map<String, PackStatus>>(emptyMap())
    val mixedStatuses: StateFlow<Map<String, PackStatus>> = _mixedStatuses.asStateFlow()

    private val _vadStatus = MutableStateFlow<PackStatus>(PackStatus.NotInstalled)
    val vadStatus: StateFlow<PackStatus> = _vadStatus.asStateFlow()

    private val activeJobs = ConcurrentHashMap<String, Job>()

    fun availableInternalBytes(): Long {
        return runCatching {
            val stat = StatFs(modelsRoot.absolutePath)
            stat.availableBytes
        }.getOrDefault(0L)
    }

    fun refreshAllStatuses() {
        val sherpaMap = linkedMapOf<String, PackStatus>()
        for (lang in LanguageCatalog.allLanguages) {
            val existing = _packStatuses.value[lang.code]
            if (existing is PackStatus.Downloading || existing is PackStatus.Verifying) {
                sherpaMap[lang.code] = existing
                continue
            }
            sherpaMap[lang.code] = inspectSherpaPackStatus(lang)
        }
        _packStatuses.value = sherpaMap

        val voskMap = linkedMapOf<String, PackStatus>()
        for (variant in VoskVariant.entries) {
            val existing = _voskStatuses.value[variant.id]
            if (existing is PackStatus.Downloading || existing is PackStatus.Verifying) {
                voskMap[variant.id] = existing
                continue
            }
            voskMap[variant.id] = inspectVoskStatus(variant)
        }
        _voskStatuses.value = voskMap

        val spkMap = linkedMapOf<String, PackStatus>()
        for (variant in SpeakerModelVariant.entries) {
            val existing = _speakerStatuses.value[variant.id]
            if (existing is PackStatus.Downloading || existing is PackStatus.Verifying) {
                spkMap[variant.id] = existing
                continue
            }
            spkMap[variant.id] = inspectOnnxFileStatus(getSpeakerModelFile(variant), variant.expectedBytes)
        }
        _speakerStatuses.value = spkMap

        val curVad = _vadStatus.value
        if (curVad !is PackStatus.Downloading && curVad !is PackStatus.Verifying) {
            _vadStatus.value = inspectOnnxFileStatus(getSileroVadFile(), SileroVadModelInfo.EXPECTED_BYTES)
        }

        val mixedMap = linkedMapOf<String, PackStatus>()
        for (variant in MixedAsrModelVariant.entries) {
            val existing = _mixedStatuses.value[variant.id]
            if (existing is PackStatus.Downloading || existing is PackStatus.Verifying) {
                mixedMap[variant.id] = existing
                continue
            }
            mixedMap[variant.id] = inspectWhisperStatus(variant)
        }
        _mixedStatuses.value = mixedMap
    }

    private fun inspectSherpaPackStatus(lang: LanguageInfo): PackStatus {
        val modelFile = getSherpaModelFile(lang)
        val tokensFile = getSherpaTokensFile(lang)
        if (!modelFile.exists() || !tokensFile.exists()) return PackStatus.NotInstalled
        val actualTotal = modelFile.length() + tokensFile.length()
        val ok = isSherpaPackValid(lang, modelFile, tokensFile)
        return PackStatus.Installed(sizeBytes = actualTotal, verified = ok)
    }

    private fun inspectVoskStatus(variant: VoskVariant): PackStatus {
        val dir = getVoskModelDir(variant)
        if (!dir.exists() || !isVoskDirValid(dir)) return PackStatus.NotInstalled
        val total = dir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
        return PackStatus.Installed(sizeBytes = total, verified = true)
    }

    fun getSherpaModelPaths(languageCode: String): InstalledModelPaths? {
        val lang = LanguageCatalog.byCode(languageCode)
        val modelFile = getSherpaModelFile(lang)
        val tokensFile = getSherpaTokensFile(lang)
        return if (isSherpaPackValid(lang, modelFile, tokensFile)) {
            InstalledModelPaths(modelFile, tokensFile)
        } else {
            null
        }
    }

    fun getVoskModelDir(variant: VoskVariant): File = File(voskRoot, variant.id)

    fun isVoskInstalled(variant: VoskVariant): Boolean = isVoskDirValid(getVoskModelDir(variant))

    fun getVoskVocabularyFile(variant: VoskVariant): File? {
        val dir = getVoskModelDir(variant)
        if (!dir.exists()) return null
        val candidates = listOf(
            File(dir, "graph/words.txt"),
            File(dir, "words.txt")
        )
        return candidates.firstOrNull { it.exists() && it.length() > 0L }
    }

    suspend fun downloadSherpaPack(languageCode: String): Result<Unit> = withContext(Dispatchers.IO) {
        val lang = LanguageCatalog.byCode(languageCode)
        if (activeJobs[lang.code]?.isActive == true) {
            return@withContext Result.success(Unit)
        }

        val requiredBytes = lang.expectedModelBytes + lang.expectedTokensBytes + (25L * 1024L * 1024L)
        val freeBytes = availableInternalBytes()
        if (freeBytes > 0L && freeBytes < requiredBytes) {
            val msg = "Low storage: need ${formatByteSize(requiredBytes)}, only ${formatByteSize(freeBytes)} free."
            updateSherpaStatus(lang.code, PackStatus.Error(msg))
            return@withContext Result.failure(IllegalStateException(msg))
        }

        val job = coroutineScope {
            launch {
                val modelFile = getSherpaModelFile(lang)
                val tokensFile = getSherpaTokensFile(lang)
                modelFile.parentFile?.mkdirs()
                tokensFile.parentFile?.mkdirs()

                val tmpModel = File(modelFile.parentFile, "${modelFile.name}.tmp")
                val tmpTokens = File(tokensFile.parentFile, "${tokensFile.name}.tmp")

                try {
                    // 1. Download tokens.txt if missing or invalid
                    if (!tokensFile.exists() || tokensFile.length() != lang.expectedTokensBytes) {
                        updateSherpaStatus(lang.code, PackStatus.Downloading(0.01f, 0L, lang.totalDownloadBytes))
                        downloadFileWithProgress(lang.huggingFaceTokensUrl, tmpTokens) { read, _ ->
                            ensureActive()
                            updateSherpaStatus(lang.code, PackStatus.Downloading(0.02f, read, lang.totalDownloadBytes))
                        }
                        if (!tmpTokens.renameTo(tokensFile)) {
                            tmpTokens.copyTo(tokensFile, overwrite = true)
                            tmpTokens.delete()
                        }
                    }

                    // 2. Download model.int8.onnx
                    downloadFileWithProgress(lang.huggingFaceModelUrl, tmpModel) { read, total ->
                        ensureActive()
                        val denom = if (total > 0L) total else lang.expectedModelBytes
                        val progress = (read.toFloat() / denom.toFloat()).coerceIn(0f, 0.99f)
                        updateSherpaStatus(lang.code, PackStatus.Downloading(progress, read, denom))
                    }
                    if (!tmpModel.renameTo(modelFile)) {
                        tmpModel.copyTo(modelFile, overwrite = true)
                        tmpModel.delete()
                    }

                    // 3. Verify integrity
                    updateSherpaStatus(lang.code, PackStatus.Verifying("Verifying ONNX model & tokens..."))
                    if (!isSherpaPackValid(lang, modelFile, tokensFile)) {
                        modelFile.delete()
                        throw IllegalStateException("Verification failed: downloaded file size or header mismatch.")
                    }

                    updateSherpaStatus(
                        lang.code,
                        PackStatus.Installed(modelFile.length() + tokensFile.length(), verified = true)
                    )
                } catch (e: CancellationException) {
                    tmpModel.delete()
                    tmpTokens.delete()
                    updateSherpaStatus(lang.code, PackStatus.NotInstalled)
                    throw e
                } catch (e: Exception) {
                    tmpModel.delete()
                    tmpTokens.delete()
                    updateSherpaStatus(lang.code, PackStatus.Error(e.message ?: "Download failed"))
                    throw e
                }
            }
        }
        activeJobs[lang.code] = job
        return@withContext runCatching {
            job.join()
            val status = _packStatuses.value[lang.code]
            if (status is PackStatus.Error) {
                throw IllegalStateException(status.message)
            }
        }.also {
            activeJobs.remove(lang.code)
        }
    }

    suspend fun verifySherpaPack(languageCode: String): Boolean = withContext(Dispatchers.IO) {
        val lang = LanguageCatalog.byCode(languageCode)
        val modelFile = getSherpaModelFile(lang)
        val tokensFile = getSherpaTokensFile(lang)
        updateSherpaStatus(lang.code, PackStatus.Verifying("Checking files & ONNX signature..."))
        val valid = isSherpaPackValid(lang, modelFile, tokensFile)
        if (valid) {
            updateSherpaStatus(lang.code, PackStatus.Installed(modelFile.length() + tokensFile.length(), true))
        } else if (!modelFile.exists()) {
            updateSherpaStatus(lang.code, PackStatus.NotInstalled)
        } else {
            updateSherpaStatus(lang.code, PackStatus.Error("Model verification failed. Please re-download."))
        }
        valid
    }

    suspend fun deleteSherpaPack(languageCode: String) = withContext(Dispatchers.IO) {
        activeJobs.remove(languageCode)?.cancel()
        val lang = LanguageCatalog.byCode(languageCode)
        val langDir = File(sherpaRoot, lang.code)
        langDir.deleteRecursively()

        if (lang.usesSharedIndicTokens) {
            val anyOtherIndicInstalled = LanguageCatalog.allLanguages
                .filter { it.usesSharedIndicTokens && it.code != lang.code }
                .any { getSherpaModelFile(it).exists() }
            if (!anyOtherIndicInstalled) {
                getSharedIndicTokensFile().delete()
            }
        }
        updateSherpaStatus(lang.code, PackStatus.NotInstalled)
    }

    suspend fun downloadVoskPack(variant: VoskVariant): Result<Unit> = withContext(Dispatchers.IO) {
        if (activeJobs[variant.id]?.isActive == true) return@withContext Result.success(Unit)

        val requiredBytes = variant.expectedZipBytes * 3L // zip + extracted files
        val freeBytes = availableInternalBytes()
        if (freeBytes > 0L && freeBytes < requiredBytes) {
            val msg = "Low storage: need ${formatByteSize(requiredBytes)}, only ${formatByteSize(freeBytes)} free."
            updateVoskStatus(variant.id, PackStatus.Error(msg))
            return@withContext Result.failure(IllegalStateException(msg))
        }

        val zipFile = File(voskRoot, "${variant.id}.zip.tmp")
        val targetDir = getVoskModelDir(variant)
        val stagingDir = File(voskRoot, "${variant.id}.staging")

        return@withContext runCatching {
            updateVoskStatus(variant.id, PackStatus.Downloading(0.01f, 0L, variant.expectedZipBytes))
            downloadFileWithProgress(variant.url, zipFile) { read, total ->
                val denom = if (total > 0L) total else variant.expectedZipBytes
                val prog = (read.toFloat() / denom.toFloat()).coerceIn(0f, 0.90f)
                updateVoskStatus(variant.id, PackStatus.Downloading(prog, read, denom))
            }

            updateVoskStatus(variant.id, PackStatus.Verifying("Extracting & verifying Vosk English model..."))
            stagingDir.deleteRecursively()
            stagingDir.mkdirs()
            unzipStripTopFolder(zipFile, stagingDir)
            zipFile.delete()

            if (!isVoskDirValid(stagingDir)) {
                stagingDir.deleteRecursively()
                throw IllegalStateException("Extracted Vosk model is incomplete.")
            }

            targetDir.deleteRecursively()
            if (!stagingDir.renameTo(targetDir)) {
                stagingDir.copyRecursively(targetDir, overwrite = true)
                stagingDir.deleteRecursively()
            }
            val size = targetDir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
            updateVoskStatus(variant.id, PackStatus.Installed(size, verified = true))
        }.onFailure { e ->
            zipFile.delete()
            stagingDir.deleteRecursively()
            if (e is CancellationException) {
                updateVoskStatus(variant.id, PackStatus.NotInstalled)
            } else {
                updateVoskStatus(variant.id, PackStatus.Error(e.message ?: "Vosk download failed"))
            }
        }
    }

    suspend fun deleteVoskPack(variant: VoskVariant) = withContext(Dispatchers.IO) {
        activeJobs.remove(variant.id)?.cancel()
        getVoskModelDir(variant).deleteRecursively()
        updateVoskStatus(variant.id, PackStatus.NotInstalled)
    }

    fun cancelDownload(key: String) {
        activeJobs.remove(key)?.cancel()
    }

    private fun getSherpaModelFile(lang: LanguageInfo): File =
        File(File(sherpaRoot, lang.code), "model.int8.onnx")

    private fun getSharedIndicTokensFile(): File =
        File(sherpaRoot, "tokens.txt")

    private fun getSherpaTokensFile(lang: LanguageInfo): File =
        if (lang.usesSharedIndicTokens) getSharedIndicTokensFile()
        else File(File(sherpaRoot, lang.code), "tokens.txt")

    private fun isSherpaPackValid(lang: LanguageInfo, modelFile: File, tokensFile: File): Boolean {
        if (!modelFile.exists() || !tokensFile.exists()) return false
        // Exact byte verification against Hugging Face metadata, with >= 10MB fallback sanity if repo updates
        val modelLen = modelFile.length()
        val tokensLen = tokensFile.length()
        if (modelLen < 10_000_000L || tokensLen < 1_000L) return false
        if (modelLen != lang.expectedModelBytes && kotlin.math.abs(modelLen - lang.expectedModelBytes) > 5_000_000L) {
            return false
        }
        // Check protobuf / ONNX file is readable (non-zero bytes in header)
        return runCatching {
            FileInputStream(modelFile).use { fis ->
                val header = ByteArray(16)
                val read = fis.read(header)
                read >= 8 && header.any { it.toInt() != 0 }
            }
        }.getOrDefault(false)
    }

    private fun isVoskDirValid(dir: File): Boolean {
        if (!dir.exists() || !dir.isDirectory) return false
        val am = File(dir, "am/final.mdl")
        val conf = File(dir, "conf/model.conf")
        val words = listOf(File(dir, "graph/words.txt"), File(dir, "words.txt")).any { it.exists() }
        return am.exists() && conf.exists() && words
    }

    private suspend fun downloadFileWithProgress(
        url: String,
        destination: File,
        onProgress: suspend (bytesRead: Long, totalBytes: Long) -> Unit
    ) {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", "NovaAndroidAssistant/1.0")
            .build()

        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw IllegalStateException("HTTP ${response.code}: ${response.message}")
            }
            val body = response.body ?: throw IllegalStateException("Empty download response")
            val total = body.contentLength()
            body.byteStream().use { input ->
                FileOutputStream(destination).use { output ->
                    val buffer = ByteArray(32 * 1024)
                    var readTotal = 0L
                    var lastEmit = 0L
                    while (true) {
                        val read = input.read(buffer)
                        if (read == -1) break
                        output.write(buffer, 0, read)
                        readTotal += read
                        val now = System.currentTimeMillis()
                        if (now - lastEmit >= 120L || (total > 0 && readTotal == total)) {
                            lastEmit = now
                            onProgress(readTotal, total)
                        }
                    }
                    output.flush()
                }
            }
        }
    }

    private fun unzipStripTopFolder(zipFile: File, destDir: File) {
        val canonicalDest = destDir.canonicalPath + File.separator
        ZipInputStream(BufferedInputStream(FileInputStream(zipFile))).use { zis ->
            while (true) {
                val entry = zis.nextEntry ?: break
                val rawName = entry.name.replace('\\', '/')
                // Strip top-level folder if present (e.g. vosk-model-small-en-us-0.15/am/final.mdl -> am/final.mdl)
                val firstSlash = rawName.indexOf('/')
                val relative = if (firstSlash >= 0 && firstSlash + 1 < rawName.length) {
                    rawName.substring(firstSlash + 1)
                } else if (firstSlash >= 0) {
                    ""
                } else {
                    rawName
                }
                if (relative.isEmpty()) {
                    zis.closeEntry()
                    continue
                }
                val outFile = File(destDir, relative)
                if (!outFile.canonicalPath.startsWith(canonicalDest)) {
                    throw SecurityException("Blocked zip path traversal: $rawName")
                }
                if (entry.isDirectory) {
                    outFile.mkdirs()
                } else {
                    outFile.parentFile?.mkdirs()
                    FileOutputStream(outFile).use { fos ->
                        zis.copyTo(fos)
                    }
                }
                zis.closeEntry()
            }
        }
    }

    fun getSpeakerModelFile(variant: SpeakerModelVariant): File =
        File(speakerRoot, variant.fileName)

    fun getValidSpeakerModelFile(variant: SpeakerModelVariant): File? {
        val file = getSpeakerModelFile(variant)
        return if (isOnnxFileValid(file, variant.expectedBytes)) file else null
    }

    fun getSileroVadFile(): File = File(vadRoot, SileroVadModelInfo.FILE_NAME)

    fun getValidSileroVadFile(): File? {
        val file = getSileroVadFile()
        return if (isOnnxFileValid(file, SileroVadModelInfo.EXPECTED_BYTES)) file else null
    }

    suspend fun downloadSpeakerModel(variant: SpeakerModelVariant): Result<Unit> =
        downloadSingleOnnx(
            key = variant.id,
            url = variant.url,
            destination = getSpeakerModelFile(variant),
            expectedBytes = variant.expectedBytes,
            label = variant.displayName,
            onStatus = { updateSpeakerStatus(variant.id, it) }
        )

    suspend fun deleteSpeakerModel(variant: SpeakerModelVariant) = withContext(Dispatchers.IO) {
        activeJobs.remove(variant.id)?.cancel()
        getSpeakerModelFile(variant).delete()
        updateSpeakerStatus(variant.id, PackStatus.NotInstalled)
    }

    suspend fun downloadSileroVad(): Result<Unit> =
        downloadSingleOnnx(
            key = SileroVadModelInfo.ID,
            url = SileroVadModelInfo.URL,
            destination = getSileroVadFile(),
            expectedBytes = SileroVadModelInfo.EXPECTED_BYTES,
            label = SileroVadModelInfo.DISPLAY_NAME,
            onStatus = { _vadStatus.value = it }
        )

    suspend fun deleteSileroVad() = withContext(Dispatchers.IO) {
        activeJobs.remove(SileroVadModelInfo.ID)?.cancel()
        getSileroVadFile().delete()
        _vadStatus.value = PackStatus.NotInstalled
    }

    private suspend fun downloadSingleOnnx(
        key: String,
        url: String,
        destination: File,
        expectedBytes: Long,
        label: String,
        onStatus: (PackStatus) -> Unit
    ): Result<Unit> = withContext(Dispatchers.IO) {
        if (activeJobs[key]?.isActive == true) return@withContext Result.success(Unit)
        val requiredBytes = expectedBytes + (10L * 1024L * 1024L)
        val freeBytes = availableInternalBytes()
        if (freeBytes > 0L && freeBytes < requiredBytes) {
            val msg = "Low storage: need ${formatByteSize(requiredBytes)}, only ${formatByteSize(freeBytes)} free."
            onStatus(PackStatus.Error(msg))
            return@withContext Result.failure(IllegalStateException(msg))
        }
        destination.parentFile?.mkdirs()
        val tmpFile = File(destination.parentFile, "${destination.name}.tmp")
        return@withContext runCatching {
            onStatus(PackStatus.Downloading(0.01f, 0L, expectedBytes))
            downloadFileWithProgress(url, tmpFile) { read, total ->
                val denom = if (total > 0L) total else expectedBytes
                val prog = (read.toFloat() / denom.toFloat()).coerceIn(0f, 0.99f)
                onStatus(PackStatus.Downloading(prog, read, denom))
            }
            if (!tmpFile.renameTo(destination)) {
                tmpFile.copyTo(destination, overwrite = true)
                tmpFile.delete()
            }
            onStatus(PackStatus.Verifying("Verifying $label..."))
            if (!isOnnxFileValid(destination, expectedBytes)) {
                destination.delete()
                throw IllegalStateException("Verification failed for $label.")
            }
            onStatus(PackStatus.Installed(destination.length(), verified = true))
        }.onFailure { e ->
            tmpFile.delete()
            if (e is CancellationException) {
                onStatus(PackStatus.NotInstalled)
            } else {
                onStatus(PackStatus.Error(e.message ?: "Download failed"))
            }
        }
    }

    private fun inspectOnnxFileStatus(file: File, expectedBytes: Long): PackStatus {
        if (!file.exists()) return PackStatus.NotInstalled
        return PackStatus.Installed(sizeBytes = file.length(), verified = isOnnxFileValid(file, expectedBytes))
    }

    private fun isOnnxFileValid(file: File, expectedBytes: Long): Boolean {
        if (!file.exists()) return false
        val len = file.length()
        val tolerance = (expectedBytes * 0.15).toLong().coerceAtLeast(100_000L)
        if (len < 100_000L || kotlin.math.abs(len - expectedBytes) > tolerance) return false
        return runCatching {
            FileInputStream(file).use { fis ->
                val header = ByteArray(16)
                val read = fis.read(header)
                read >= 8 && header.any { it.toInt() != 0 }
            }
        }.getOrDefault(false)
    }

    fun getMixedModelDir(variant: MixedAsrModelVariant): File =
        File(whisperRoot, variant.repoFolder)

    fun getValidWhisperPaths(variant: MixedAsrModelVariant): InstalledWhisperPaths? {
        val dir = getMixedModelDir(variant)
        val enc = File(dir, variant.encoderFile)
        val dec = File(dir, variant.decoderFile)
        val tok = File(dir, variant.tokensFile)
        val ok = isOnnxFileValid(enc, variant.expectedEncoderBytes) &&
            isOnnxFileValid(dec, variant.expectedDecoderBytes) &&
            tok.exists() && tok.length() > 10_000L
        return if (ok) InstalledWhisperPaths(enc, dec, tok, variant) else null
    }

    fun pickBestInstalledMixedVariant(preferred: MixedAsrModelVariant): MixedAsrModelVariant? {
        if (getValidWhisperPaths(preferred) != null) return preferred
        return listOf(
            MixedAsrModelVariant.HINGLISH_APEX,
            MixedAsrModelVariant.HINGLISH_SWIFT,
            MixedAsrModelVariant.WHISPER_MULTILINGUAL_APEX,
            MixedAsrModelVariant.WHISPER_MULTILINGUAL_SWIFT
        ).firstOrNull { getValidWhisperPaths(it) != null }
    }

    suspend fun downloadMixedAsrPack(variant: MixedAsrModelVariant): Result<Unit> = withContext(Dispatchers.IO) {
        if (activeJobs[variant.id]?.isActive == true) return@withContext Result.success(Unit)
        val requiredBytes = variant.totalDownloadBytes + (40L * 1024L * 1024L)
        val freeBytes = availableInternalBytes()
        if (freeBytes > 0L && freeBytes < requiredBytes) {
            val msg = "Low storage: need ${formatByteSize(requiredBytes)}, only ${formatByteSize(freeBytes)} free."
            updateMixedStatus(variant.id, PackStatus.Error(msg))
            return@withContext Result.failure(IllegalStateException(msg))
        }

        val job = coroutineScope {
            launch {
                val dir = getMixedModelDir(variant).apply { mkdirs() }
                val enc = File(dir, variant.encoderFile)
                val dec = File(dir, variant.decoderFile)
                val tok = File(dir, variant.tokensFile)
                val tmpEnc = File(dir, "${variant.encoderFile}.tmp")
                val tmpDec = File(dir, "${variant.decoderFile}.tmp")
                val tmpTok = File(dir, "${variant.tokensFile}.tmp")

                try {
                    val totalAll = variant.totalDownloadBytes
                    updateMixedStatus(variant.id, PackStatus.Downloading(0.01f, 0L, totalAll))

                    downloadFileWithProgress(variant.tokensUrl, tmpTok) { read, _ ->
                        ensureActive()
                        updateMixedStatus(variant.id, PackStatus.Downloading(0.02f, read, totalAll))
                    }
                    replaceAtomically(tmpTok, tok)

                    downloadFileWithProgress(variant.encoderUrl, tmpEnc) { read, _ ->
                        ensureActive()
                        val done = variant.expectedTokensBytes + read
                        updateMixedStatus(
                            variant.id,
                            PackStatus.Downloading((done.toFloat() / totalAll.toFloat()).coerceIn(0f, 0.99f), done, totalAll)
                        )
                    }
                    replaceAtomically(tmpEnc, enc)

                    downloadFileWithProgress(variant.decoderUrl, tmpDec) { read, _ ->
                        ensureActive()
                        val done = variant.expectedTokensBytes + variant.expectedEncoderBytes + read
                        updateMixedStatus(
                            variant.id,
                            PackStatus.Downloading((done.toFloat() / totalAll.toFloat()).coerceIn(0f, 0.99f), done, totalAll)
                        )
                    }
                    replaceAtomically(tmpDec, dec)

                    updateMixedStatus(variant.id, PackStatus.Verifying("Verifying ${variant.displayName}..."))
                    if (getValidWhisperPaths(variant) == null) {
                        dir.deleteRecursively()
                        throw IllegalStateException("Verification failed for ${variant.displayName}.")
                    }
                    updateMixedStatus(
                        variant.id,
                        PackStatus.Installed(enc.length() + dec.length() + tok.length(), verified = true)
                    )
                } catch (e: CancellationException) {
                    tmpEnc.delete(); tmpDec.delete(); tmpTok.delete()
                    updateMixedStatus(variant.id, PackStatus.NotInstalled)
                    throw e
                } catch (e: Exception) {
                    tmpEnc.delete(); tmpDec.delete(); tmpTok.delete()
                    updateMixedStatus(variant.id, PackStatus.Error(e.message ?: "Download failed"))
                    throw e
                }
            }
        }
        activeJobs[variant.id] = job
        return@withContext runCatching {
            job.join()
            val status = _mixedStatuses.value[variant.id]
            if (status is PackStatus.Error) throw IllegalStateException(status.message)
        }.also { activeJobs.remove(variant.id) }
    }

    suspend fun deleteMixedAsrPack(variant: MixedAsrModelVariant) = withContext(Dispatchers.IO) {
        activeJobs.remove(variant.id)?.cancel()
        getMixedModelDir(variant).deleteRecursively()
        updateMixedStatus(variant.id, PackStatus.NotInstalled)
    }

    private fun inspectWhisperStatus(variant: MixedAsrModelVariant): PackStatus {
        val dir = getMixedModelDir(variant)
        if (!dir.exists()) return PackStatus.NotInstalled
        val enc = File(dir, variant.encoderFile)
        val dec = File(dir, variant.decoderFile)
        val tok = File(dir, variant.tokensFile)
        if (!enc.exists() && !dec.exists()) return PackStatus.NotInstalled
        val size = enc.length() + dec.length() + tok.length()
        return PackStatus.Installed(sizeBytes = size, verified = getValidWhisperPaths(variant) != null)
    }

    private fun replaceAtomically(tmp: File, dest: File) {
        if (!tmp.renameTo(dest)) {
            tmp.copyTo(dest, overwrite = true)
            tmp.delete()
        }
    }

    private fun updateSherpaStatus(code: String, status: PackStatus) {
        _packStatuses.value = _packStatuses.value + (code to status)
    }

    private fun updateVoskStatus(id: String, status: PackStatus) {
        _voskStatuses.value = _voskStatuses.value + (id to status)
    }

    private fun updateSpeakerStatus(id: String, status: PackStatus) {
        _speakerStatuses.value = _speakerStatuses.value + (id to status)
    }

    private fun updateMixedStatus(id: String, status: PackStatus) {
        _mixedStatuses.value = _mixedStatuses.value + (id to status)
    }
}
