package com.nova.aakif.update

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.os.Build
import android.os.StatFs
import com.nova.aakif.BuildConfig
import com.nova.aakif.data.local.NovaPreferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.URI
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

sealed interface UpdateUiState {
    data object Idle : UpdateUiState
    data object Checking : UpdateUiState
    data class UpToDate(val currentVersion: String) : UpdateUiState
    data class Downloading(val version: String, val progress: Float) : UpdateUiState
    data class Installing(val version: String) : UpdateUiState
    data class ReadyPrompt(val version: String, val message: String) : UpdateUiState
    data class Unavailable(val message: String) : UpdateUiState
    data class Error(val message: String) : UpdateUiState
}

data class GitHubReleaseInfo(
    val tagName: String,
    val versionName: String,
    val apkDownloadUrl: String,
    val apkSizeBytes: Long
)

object UpdateSecurityUtils {
    private val allowedHosts = setOf(
        "api.github.com",
        "github.com",
        "objects.githubusercontent.com",
        "release-assets.githubusercontent.com"
    )

    fun isAllowedHttpsUrl(rawUrl: String): Boolean {
        val uri = runCatching { URI(rawUrl) }.getOrNull() ?: return false
        val host = uri.host?.lowercase() ?: return false
        return uri.scheme.equals("https", ignoreCase = true) &&
            (host in allowedHosts || host.endsWith(".githubusercontent.com"))
    }

    fun isValidRepoSlug(repo: String): Boolean =
        Regex("^[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+$").matches(repo.trim())

    /**
     * Parses a version tag such as "v1.0.12" -> listOf(1, 0, 12).
     */
    fun parseVersionParts(raw: String): List<Int> {
        val cleaned = raw.trim().removePrefix("v").removePrefix("V")
        return cleaned.split(".")
            .map { it.takeWhile { ch -> ch.isDigit() } }
            .filter { it.isNotEmpty() }
            .mapNotNull { it.toIntOrNull() }
    }

    fun isNewerVersion(candidate: String, current: String): Boolean {
        val cParts = parseVersionParts(candidate)
        val curParts = parseVersionParts(current)
        if (cParts.isEmpty()) return false
        val maxLen = maxOf(cParts.size, curParts.size)
        for (i in 0 until maxLen) {
            val cv = cParts.getOrElse(i) { 0 }
            val rv = curParts.getOrElse(i) { 0 }
            if (cv != rv) return cv > rv
        }
        return false
    }

    fun extractApkAssetFromReleaseJson(
        json: String,
        supportedAbis: List<String> = Build.SUPPORTED_ABIS?.toList().orEmpty()
    ): GitHubReleaseInfo? {
        val root = runCatching { JSONObject(json) }.getOrNull() ?: return null
        val tag = root.optString("tag_name").trim()
        if (tag.isEmpty()) return null
        val assets = root.optJSONArray("assets") ?: return null
        val candidates = mutableListOf<GitHubReleaseInfo>()
        val candidateNames = mutableListOf<String>()
        for (i in 0 until assets.length()) {
            val a = assets.optJSONObject(i) ?: continue
            val name = a.optString("name").trim()
            val url = a.optString("browser_download_url")
            val size = a.optLong("size", 0L)
            if (name.endsWith(".apk", ignoreCase = true) && isAllowedHttpsUrl(url)) {
                candidateNames.add(name.lowercase())
                candidates.add(
                    GitHubReleaseInfo(
                        tagName = tag,
                        versionName = tag.removePrefix("v").removePrefix("V"),
                        apkDownloadUrl = url,
                        apkSizeBytes = size
                    )
                )
            }
        }
        if (candidates.isEmpty()) return null

        val prefersArm64 = supportedAbis.any { it.equals("arm64-v8a", ignoreCase = true) }
        val arm64Idx = if (prefersArm64) {
            candidateNames.indexOfFirst { it.contains("arm64") }
        } else -1
        if (arm64Idx >= 0) return candidates[arm64Idx]

        val universalIdx = candidateNames.indexOfFirst { it.contains("universal") }
        if (universalIdx >= 0) return candidates[universalIdx]

        val novaIdx = candidateNames.indexOfFirst { it == "nova.apk" }
        if (novaIdx >= 0) return candidates[novaIdx]

        return candidates.first()
    }
}

class UpdateManager(
    private val context: Context,
    private val preferences: NovaPreferences
) {
    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    private val updatesDir: File by lazy {
        File(context.filesDir, "updates").apply { mkdirs() }
    }

    private val _state = MutableStateFlow<UpdateUiState>(UpdateUiState.Idle)
    val state: StateFlow<UpdateUiState> = _state.asStateFlow()

    val configuredRepo: String
        get() = BuildConfig.GITHUB_REPOSITORY.trim()

    suspend fun checkAndInstallIfNewer(manualCheck: Boolean = false): UpdateUiState = withContext(Dispatchers.IO) {
        if (BuildConfig.DEBUG) {
            val msg = "In-app updates are disabled in debug/test builds."
            _state.value = UpdateUiState.Unavailable(msg)
            return@withContext _state.value
        }
        val repo = configuredRepo
        if (!UpdateSecurityUtils.isValidRepoSlug(repo)) {
            val msg = "No GitHub repository configured in this build. Set up GitHub Actions release builds to enable auto updates."
            _state.value = UpdateUiState.Unavailable(msg)
            return@withContext _state.value
        }

        _state.value = UpdateUiState.Checking
        preferences.setLastUpdateCheckMs(System.currentTimeMillis())

        val apiUrl = "https://api.github.com/repos/$repo/releases/latest"
        val release = runCatching {
            val req = Request.Builder()
                .url(apiUrl)
                .header("Accept", "application/vnd.github+json")
                .header("User-Agent", "NovaAndroid/${BuildConfig.VERSION_NAME}")
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) error("Update check returned HTTP ${resp.code}.")
                val body = resp.body?.string().orEmpty()
                UpdateSecurityUtils.extractApkAssetFromReleaseJson(body)
                    ?: error("Latest release does not contain Nova.apk.")
            }
        }.getOrElse { err ->
            _state.value = UpdateUiState.Error(err.message ?: "Could not check for updates.")
            return@withContext _state.value
        }

        if (!UpdateSecurityUtils.isNewerVersion(release.versionName, BuildConfig.VERSION_NAME)) {
            _state.value = UpdateUiState.UpToDate(BuildConfig.VERSION_NAME)
            return@withContext _state.value
        }

        // Download Nova.apk safely inside filesDir/updates
        val apkFile = File(updatesDir, "Nova.apk")
        val tmpFile = File(updatesDir, "Nova.apk.tmp")
        val canonicalBase = updatesDir.canonicalPath + File.separator
        if (!apkFile.canonicalPath.startsWith(canonicalBase)) {
            _state.value = UpdateUiState.Error("Invalid update destination path.")
            return@withContext _state.value
        }

        val minRequiredBytes = maxOf(release.apkSizeBytes, 30L * 1024L * 1024L) + (20L * 1024L * 1024L)
        val availableBytes = runCatching { StatFs(updatesDir.absolutePath).availableBytes }.getOrDefault(Long.MAX_VALUE)
        if (availableBytes < minRequiredBytes) {
            val needMb = minRequiredBytes / (1024L * 1024L)
            _state.value = UpdateUiState.Error("Not enough free storage to download update (need ~${needMb} MB).")
            return@withContext _state.value
        }

        val dlRes = runCatching {
            _state.value = UpdateUiState.Downloading(release.versionName, 0.02f)
            val req = Request.Builder()
                .url(release.apkDownloadUrl)
                .header("User-Agent", "NovaAndroid/${BuildConfig.VERSION_NAME}")
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) error("APK download failed (HTTP ${resp.code}).")
                val body = resp.body ?: error("Empty APK response.")
                val total = if (body.contentLength() > 0L) body.contentLength() else release.apkSizeBytes
                body.byteStream().use { input ->
                    FileOutputStream(tmpFile).use { out ->
                        val buf = ByteArray(32 * 1024)
                        var readTotal = 0L
                        while (true) {
                            val r = input.read(buf)
                            if (r == -1) break
                            out.write(buf, 0, r)
                            readTotal += r
                            if (total > 0L) {
                                _state.value = UpdateUiState.Downloading(
                                    release.versionName,
                                    (readTotal.toFloat() / total.toFloat()).coerceIn(0f, 0.99f)
                                )
                            }
                        }
                        out.flush()
                    }
                }
            }
            if (!tmpFile.renameTo(apkFile)) {
                tmpFile.copyTo(apkFile, overwrite = true)
                tmpFile.delete()
            }
        }
        if (dlRes.isFailure) {
            tmpFile.delete()
            _state.value = UpdateUiState.Error(dlRes.exceptionOrNull()?.message ?: "Download failed.")
            return@withContext _state.value
        }

        // Security gate: verify package name, versionCode, AND exact signing certificate match
        val sigError = verifyApkMatchesInstalledSignature(apkFile)
        if (sigError != null) {
            apkFile.delete()
            _state.value = UpdateUiState.Error(sigError)
            return@withContext _state.value
        }

        preferences.setLastNotifiedVersion(release.versionName)
        _state.value = UpdateUiState.Installing(release.versionName)

        val installRes = installWithPackageInstaller(apkFile, release.versionName)
        installRes.onFailure { err ->
            _state.value = UpdateUiState.ReadyPrompt(
                release.versionName,
                err.message ?: "Tap to confirm installing Nova v${release.versionName}."
            )
        }
        _state.value
    }

    private fun verifyApkMatchesInstalledSignature(apkFile: File): String? {
        val pm = context.packageManager
        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            PackageManager.GET_SIGNING_CERTIFICATES
        } else {
            @Suppress("DEPRECATION")
            PackageManager.GET_SIGNATURES
        }

        val archiveInfo = pm.getPackageArchiveInfo(apkFile.absolutePath, flags)
            ?: return "Downloaded file is not a valid Android APK."
        if (archiveInfo.packageName != context.packageName) {
            return "Update rejected: package name mismatch (${archiveInfo.packageName})."
        }

        val archiveVersionCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            archiveInfo.longVersionCode
        } else {
            @Suppress("DEPRECATION")
            archiveInfo.versionCode.toLong()
        }
        val installedInfo = pm.getPackageInfo(context.packageName, flags)
        val installedVersionCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            installedInfo.longVersionCode
        } else {
            @Suppress("DEPRECATION")
            installedInfo.versionCode.toLong()
        }
        if (archiveVersionCode <= installedVersionCode) {
            return "Downloaded APK is not newer than the installed version."
        }

        val installedSigs = extractCertSha256Set(installedInfo)
        val archiveSigs = extractCertSha256Set(archiveInfo)
        if (installedSigs.isEmpty() || archiveSigs.isEmpty() || installedSigs != archiveSigs) {
            return "Update rejected: APK signing certificate does not match the installed app."
        }
        return null
    }

    private fun extractCertSha256Set(info: android.content.pm.PackageInfo): Set<String> {
        val certs = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val signingInfo = info.signingInfo ?: return emptySet()
            if (signingInfo.hasMultipleSigners()) signingInfo.apkContentsSigners
            else signingInfo.signingCertificateHistory
        } else {
            @Suppress("DEPRECATION")
            info.signatures
        } ?: return emptySet()

        val md = MessageDigest.getInstance("SHA-256")
        return certs.map { sig ->
            md.digest(sig.toByteArray()).joinToString("") { "%02x".format(it) }
        }.toSet()
    }

    private fun installWithPackageInstaller(apkFile: File, versionName: String): Result<Unit> = runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !context.packageManager.canRequestPackageInstalls()) {
            error("Allow \"Install unknown apps\" for Nova in Settings, then retry installing v$versionName.")
        }
        val installer = context.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(context.packageName)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
            }
        }
        val sessionId = installer.createSession(params)
        val session = installer.openSession(sessionId)
        var committed = false
        try {
            FileInputStream(apkFile).use { input ->
                session.openWrite("Nova.apk", 0, apkFile.length()).use { out ->
                    input.copyTo(out)
                    session.fsync(out)
                }
            }
            val callbackIntent = Intent(context, UpdateInstallReceiver::class.java).apply {
                putExtra(UpdateInstallReceiver.EXTRA_VERSION, versionName)
            }
            val piFlags = PendingIntent.FLAG_UPDATE_CURRENT or
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0
            val pendingIntent = PendingIntent.getBroadcast(context, sessionId, callbackIntent, piFlags)
            session.commit(pendingIntent.intentSender)
            committed = true
        } finally {
            if (!committed) {
                runCatching { session.abandon() }
            }
            runCatching { session.close() }
        }
    }
}
