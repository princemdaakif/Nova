package com.nova.aakif.voice

import android.content.Context
import android.net.Uri
import android.os.StatFs
import android.provider.OpenableColumns
import com.google.mediapipe.tasks.genai.llminference.LlmInference
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.io.File
import java.io.FileOutputStream

/**
 * Optional on-device Gemma planner using MediaPipe Tasks GenAI (LlmInference).
 * Runs 100% locally with no network calls. Falls back seamlessly to rule-based
 * MixedLanguagePlanner when disabled, missing, or unable to produce valid JSON.
 *
 * SECURITY: Received message text is never supplied to this planner, so incoming
 * messages can never inject commands.
 */
class OnDeviceGemmaEngine(private val context: Context) {

    @Volatile
    private var loadedPath: String? = null

    @Volatile
    @Suppress("DEPRECATION")
    private var llm: LlmInference? = null

    fun isModelFileReady(path: String): Boolean {
        if (path.isBlank()) return false
        val f = File(path)
        return f.exists() && f.isFile && f.length() > 10_000_000L
    }

    /**
     * Copies a user-picked Gemma .task/.bin model (via Android Photo/Document Picker SAF,
     * zero storage permissions) into app-private filesDir/models/gemma/.
     */
    suspend fun importModelFromUri(uri: Uri, displayName: String): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val safeName = displayName
                .replace(Regex("[^a-zA-Z0-9._-]"), "_")
                .ifBlank { "gemma_on_device.task" }
            val gemmaDir = File(context.filesDir, "models/gemma").apply { mkdirs() }
            val dest = File(gemmaDir, safeName)
            val tmp = File(gemmaDir, "$safeName.tmp")

            val canonicalBase = gemmaDir.canonicalPath + File.separator
            if (!dest.canonicalPath.startsWith(canonicalBase)) {
                throw SecurityException("Invalid model filename.")
            }

            val reportedSize = runCatching {
                context.contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { c ->
                    if (c.moveToFirst()) c.getLong(0) else 0L
                } ?: 0L
            }.getOrDefault(0L)
            val requiredBytes = if (reportedSize > 0L) reportedSize + (50L * 1024L * 1024L) else 250L * 1024L * 1024L
            val availableBytes = runCatching { StatFs(gemmaDir.absolutePath).availableBytes }.getOrDefault(Long.MAX_VALUE)
            if (availableBytes < requiredBytes) {
                val needMb = requiredBytes / (1024L * 1024L)
                error("Not enough free storage to import this model (need ~${needMb} MB).")
            }

            context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(tmp).use { output ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        val read = input.read(buf)
                        if (read == -1) break
                        output.write(buf, 0, read)
                    }
                    output.flush()
                }
            } ?: error("Could not open selected model file.")

            if (tmp.length() < 10_000_000L) {
                tmp.delete()
                error("Selected file looks too small to be a Gemma .task/.bin model.")
            }
            if (!tmp.renameTo(dest)) {
                tmp.copyTo(dest, overwrite = true)
                tmp.delete()
            }
            dest.absolutePath
        }
    }

    @Synchronized
    @Suppress("DEPRECATION")
    private fun getOrCreateLlm(modelPath: String): LlmInference? {
        if (llm != null && loadedPath == modelPath) return llm
        if (!isModelFileReady(modelPath)) return null
        release()
        return runCatching {
            val options = LlmInference.LlmInferenceOptions.builder()
                .setModelPath(modelPath)
                .setMaxTokens(256)
                .build()
            LlmInference.createFromOptions(context, options).also {
                llm = it
                loadedPath = modelPath
            }
        }.getOrNull()
    }

    suspend fun planStepsOrNull(
        normalizedUtterance: String,
        modelPath: String,
        lastApp: String,
        lastContact: String
    ): List<PlannedStep>? = withContext(Dispatchers.IO) {
        if (normalizedUtterance.isBlank() || !isModelFileReady(modelPath)) return@withContext null
        val engine = getOrCreateLlm(modelPath) ?: return@withContext null

        val prompt = buildString {
            appendLine("Convert this mixed English/Hindi/Urdu/Dakhni voice command into ONLY a JSON array of action objects.")
            appendLine("Allowed actions: open_app, open_chat, read_latest_message, draft_reply, send_whatsapp, call_contact, search_in_app, share_last_photo, adjust_brightness, confirm_yes, confirm_no.")
            appendLine("Keys: {\"action\":\"...\",\"target\":\"...\",\"text\":\"...\",\"direction\":\"up|down\"}")
            if (lastApp.isNotBlank()) appendLine("Context lastApp: $lastApp")
            if (lastContact.isNotBlank()) appendLine("Context lastContact: $lastContact")
            appendLine("Command: ${normalizedUtterance.take(280)}")
            append("JSON:")
        }

        val raw = runCatching { engine.generateResponse(prompt).orEmpty() }.getOrNull() ?: return@withContext null
        parseGemmaJsonPlan(raw)
    }

    @Synchronized
    fun release() {
        runCatching { llm?.close() }
        llm = null
        loadedPath = null
    }

    companion object {
        fun parseGemmaJsonPlan(rawResponse: String): List<PlannedStep>? {
            val start = rawResponse.indexOf('[')
            val end = rawResponse.lastIndexOf(']')
            if (start < 0 || end <= start) return null
            val jsonStr = rawResponse.substring(start, end + 1)
            return runCatching {
                val arr = JSONArray(jsonStr)
                val out = mutableListOf<PlannedStep>()
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val action = o.optString("action").lowercase().trim()
                    val target = o.optString("target").trim()
                    val text = o.optString("text").trim()
                    val dir = o.optString("direction").lowercase().trim()
                    val intent: NovaIntent = when (action) {
                        "open_app" -> if (target.isNotEmpty()) NovaIntent.OpenApp(target) else continue
                        "open_chat" -> if (target.isNotEmpty()) NovaIntent.OpenChatByName(target) else continue
                        "read_latest_message" -> NovaIntent.ReadLatestMessage(target.ifBlank { null })
                        "draft_reply" -> if (text.isNotEmpty()) NovaIntent.DraftReply(text, target.ifBlank { null }) else continue
                        "send_whatsapp" -> if (target.isNotEmpty()) NovaIntent.SendWhatsApp(target, text) else continue
                        "call_contact" -> if (target.isNotEmpty()) NovaIntent.CallContact(target) else continue
                        "search_in_app" -> if (text.isNotEmpty() || target.isNotEmpty()) NovaIntent.SearchInApp(text.ifBlank { target }) else continue
                        "share_last_photo" -> if (target.isNotEmpty()) NovaIntent.ShareLatestPhoto(target) else continue
                        "adjust_brightness" -> NovaIntent.AdjustBrightness(up = dir != "down")
                        "confirm_yes" -> NovaIntent.ConfirmYes
                        "confirm_no" -> NovaIntent.ConfirmNo
                        else -> continue
                    }
                    out.add(PlannedStep(description = action.replace('_', ' '), intent = intent))
                }
                out.takeIf { it.isNotEmpty() }
            }.getOrNull()
        }
    }
}
