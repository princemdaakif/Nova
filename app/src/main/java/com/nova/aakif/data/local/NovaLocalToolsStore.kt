package com.nova.aakif.data.local

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import com.nova.aakif.voice.NovaReminderReceiver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

data class NoteEntry(
    val id: String,
    val text: String,
    val createdMs: Long
)

data class ReminderEntry(
    val id: String,
    val text: String,
    val triggerAtMs: Long,
    val createdMs: Long
)

data class VoiceRoutine(
    val id: String,
    val triggerPhrase: String,
    val stepsRaw: String
)

data class AppAlias(
    val alias: String,
    val appName: String,
    val packageName: String = ""
)

data class NovaLocalToolsData(
    val notes: List<NoteEntry> = emptyList(),
    val reminders: List<ReminderEntry> = emptyList(),
    val routines: List<VoiceRoutine> = emptyList(),
    val appAliases: List<AppAlias> = emptyList()
)

/**
 * Pure JVM helper for routines, app aliases, reminder time parsing, and auto-learning correction diffs.
 */
object NovaLocalToolsProcessor {

    fun matchRoutine(utterance: String, routines: List<VoiceRoutine>): VoiceRoutine? {
        val norm = utterance.lowercase()
            .trim()
            .trim('.', ',', '!', '?', '।', '۔')
            .replace(Regex("\\s+"), " ")
        if (norm.isEmpty()) return null
        return routines
            .filter { it.triggerPhrase.isNotBlank() && it.stepsRaw.isNotBlank() }
            .sortedByDescending { it.triggerPhrase.length }
            .firstOrNull { r ->
                val trig = r.triggerPhrase.lowercase().trim()
                norm == trig || norm == "run $trig" || norm == "$trig chalao" || norm == "$trig karo"
            }
    }

    fun resolveAppAlias(query: String, aliases: List<AppAlias>): AppAlias? {
        val norm = query.lowercase().trim()
        if (norm.isEmpty()) return null
        return aliases.firstOrNull { it.alias.lowercase().trim() == norm }
    }

    /**
     * Parses relative durations like "in 10 minutes", "15 min baad", "in 2 hours", "30 seconds".
     */
    fun parseRelativeReminderMs(text: String, nowMs: Long = System.currentTimeMillis()): Long? {
        val lower = text.lowercase()
        val match = Regex("(\\d+)\\s*(?:sec(?:ond)?s?|min(?:ute)?s?|hr|hrs|hour(?:s)?|ghante|minute|min|म[िी]नट|घंटे|منٹ|گھنٹے)").find(lower)
            ?: return null
        val qty = match.groupValues[1].toLongOrNull() ?: return null
        if (qty <= 0L || qty > 10_000L) return null
        val unit = match.value.lowercase()
        val millis = when {
            unit.contains("sec") -> qty * 1000L
            unit.contains("hr") || unit.contains("hour") || unit.contains("ghant") || unit.contains("घंट") || unit.contains("گھنٹ") ->
                qty * 60L * 60L * 1000L
            else -> qty * 60L * 1000L
        }
        return nowMs + millis
    }

    /**
     * Extracts a single concise misheard -> corrected phrase pair when a user edits or retries
     * a failed command (e.g., "wats up kholo" -> "WhatsApp kholo" => LearnedCorrection("wats up", "WhatsApp")).
     */
    fun extractCorrectionPair(heardRaw: String, correctedRaw: String): LearnedCorrection? {
        val hClean = heardRaw.trim().replace(Regex("\\s+"), " ")
        val cClean = correctedRaw.trim().replace(Regex("\\s+"), " ")
        if (hClean.isEmpty() || cClean.isEmpty() || hClean.equals(cClean, ignoreCase = true)) return null

        val hToks = hClean.split(" ")
        val cToks = cClean.split(" ")

        // Strip common prefix
        var start = 0
        while (start < hToks.size && start < cToks.size &&
            hToks[start].equals(cToks[start], ignoreCase = true)
        ) {
            start++
        }
        // Strip common suffix
        var hEnd = hToks.size
        var cEnd = cToks.size
        while (hEnd > start && cEnd > start &&
            hToks[hEnd - 1].equals(cToks[cEnd - 1], ignoreCase = true)
        ) {
            hEnd--
            cEnd--
        }

        val hDiff = hToks.subList(start, hEnd).joinToString(" ").trim()
        val cDiff = cToks.subList(start, cEnd).joinToString(" ").trim()
        if (hDiff.isEmpty() || cDiff.isEmpty()) return null
        if (hDiff.length > 40 || cDiff.length > 40) return null
        if (hDiff.equals(cDiff, ignoreCase = true)) return null
        return LearnedCorrection(hDiff, cDiff)
    }
}

class NovaLocalToolsStore(private val context: Context) {

    private val file: File = File(File(context.filesDir, "tools").apply { mkdirs() }, "nova_local_tools.json")

    private val _data = MutableStateFlow(NovaLocalToolsData())
    val data: StateFlow<NovaLocalToolsData> = _data.asStateFlow()

    init {
        loadSync()
    }

    fun snapshot(): NovaLocalToolsData = _data.value

    private fun loadSync() {
        if (!file.exists()) {
            _data.value = NovaLocalToolsData()
            return
        }
        _data.value = runCatching { decode(file.readText(Charsets.UTF_8)) }.getOrDefault(NovaLocalToolsData())
    }

    suspend fun addNote(text: String): NoteEntry = withContext(Dispatchers.IO) {
        val entry = NoteEntry(UUID.randomUUID().toString(), text.trim(), System.currentTimeMillis())
        val cur = _data.value
        save(cur.copy(notes = (listOf(entry) + cur.notes).take(200)))
        entry
    }

    suspend fun removeNote(id: String) = withContext(Dispatchers.IO) {
        val cur = _data.value
        save(cur.copy(notes = cur.notes.filterNot { it.id == id }))
    }

    suspend fun addReminder(text: String, triggerAtMs: Long): ReminderEntry = withContext(Dispatchers.IO) {
        val entry = ReminderEntry(
            id = UUID.randomUUID().toString(),
            text = text.trim(),
            triggerAtMs = triggerAtMs,
            createdMs = System.currentTimeMillis()
        )
        val cur = _data.value
        save(cur.copy(reminders = (listOf(entry) + cur.reminders).sortedBy { it.triggerAtMs }.take(100)))
        scheduleReminderAlarm(entry)
        entry
    }

    suspend fun removeReminder(id: String) = withContext(Dispatchers.IO) {
        cancelReminderAlarm(id)
        val cur = _data.value
        save(cur.copy(reminders = cur.reminders.filterNot { it.id == id }))
    }

    suspend fun addOrUpdateRoutine(triggerPhrase: String, stepsRaw: String) = withContext(Dispatchers.IO) {
        val trig = triggerPhrase.trim()
        val steps = stepsRaw.trim()
        if (trig.isEmpty() || steps.isEmpty()) return@withContext
        val cur = _data.value
        val next = cur.routines.filterNot { it.triggerPhrase.equals(trig, ignoreCase = true) } +
            VoiceRoutine(UUID.randomUUID().toString(), trig, steps)
        save(cur.copy(routines = next.sortedBy { it.triggerPhrase.lowercase() }))
    }

    suspend fun removeRoutine(id: String) = withContext(Dispatchers.IO) {
        val cur = _data.value
        save(cur.copy(routines = cur.routines.filterNot { it.id == id }))
    }

    suspend fun addOrUpdateAppAlias(alias: String, appName: String, packageName: String = "") = withContext(Dispatchers.IO) {
        val a = alias.trim()
        val name = appName.trim()
        if (a.isEmpty() || name.isEmpty()) return@withContext
        val cur = _data.value
        val next = cur.appAliases.filterNot { it.alias.equals(a, ignoreCase = true) } +
            AppAlias(a, name, packageName.trim())
        save(cur.copy(appAliases = next.sortedBy { it.alias.lowercase() }))
    }

    suspend fun removeAppAlias(alias: String) = withContext(Dispatchers.IO) {
        val cur = _data.value
        save(cur.copy(appAliases = cur.appAliases.filterNot { it.alias.equals(alias, ignoreCase = true) }))
    }

    private fun scheduleReminderAlarm(entry: ReminderEntry) {
        runCatching {
            val am = context.getSystemService(AlarmManager::class.java) ?: return
            val intent = Intent(context, NovaReminderReceiver::class.java).apply {
                putExtra(NovaReminderReceiver.EXTRA_REMINDER_ID, entry.id)
                putExtra(NovaReminderReceiver.EXTRA_REMINDER_TEXT, entry.text)
            }
            val pi = PendingIntent.getBroadcast(
                context,
                entry.id.hashCode(),
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, entry.triggerAtMs, pi)
            } else {
                am.set(AlarmManager.RTC_WAKEUP, entry.triggerAtMs, pi)
            }
        }
    }

    private fun cancelReminderAlarm(id: String) {
        runCatching {
            val am = context.getSystemService(AlarmManager::class.java) ?: return
            val intent = Intent(context, NovaReminderReceiver::class.java)
            val pi = PendingIntent.getBroadcast(
                context,
                id.hashCode(),
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            am.cancel(pi)
        }
    }

    private fun save(next: NovaLocalToolsData) {
        file.parentFile?.mkdirs()
        file.writeText(encode(next), Charsets.UTF_8)
        _data.value = next
    }

    private fun encode(d: NovaLocalToolsData): String {
        val root = JSONObject()
        val notesArr = JSONArray()
        d.notes.forEach {
            notesArr.put(JSONObject().apply {
                put("id", it.id); put("text", it.text); put("createdMs", it.createdMs)
            })
        }
        val remArr = JSONArray()
        d.reminders.forEach {
            remArr.put(JSONObject().apply {
                put("id", it.id); put("text", it.text); put("triggerAtMs", it.triggerAtMs); put("createdMs", it.createdMs)
            })
        }
        val rouArr = JSONArray()
        d.routines.forEach {
            rouArr.put(JSONObject().apply {
                put("id", it.id); put("triggerPhrase", it.triggerPhrase); put("stepsRaw", it.stepsRaw)
            })
        }
        val aliasArr = JSONArray()
        d.appAliases.forEach {
            aliasArr.put(JSONObject().apply {
                put("alias", it.alias); put("appName", it.appName); put("packageName", it.packageName)
            })
        }
        root.put("notes", notesArr)
        root.put("reminders", remArr)
        root.put("routines", rouArr)
        root.put("appAliases", aliasArr)
        return root.toString(2)
    }

    private fun decode(raw: String): NovaLocalToolsData {
        val root = JSONObject(raw)
        val notes = buildList {
            val arr = root.optJSONArray("notes") ?: JSONArray()
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                add(NoteEntry(o.optString("id"), o.optString("text"), o.optLong("createdMs")))
            }
        }
        val reminders = buildList {
            val arr = root.optJSONArray("reminders") ?: JSONArray()
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                add(ReminderEntry(o.optString("id"), o.optString("text"), o.optLong("triggerAtMs"), o.optLong("createdMs")))
            }
        }
        val routines = buildList {
            val arr = root.optJSONArray("routines") ?: JSONArray()
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                add(VoiceRoutine(o.optString("id"), o.optString("triggerPhrase"), o.optString("stepsRaw")))
            }
        }
        val aliases = buildList {
            val arr = root.optJSONArray("appAliases") ?: JSONArray()
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                add(AppAlias(o.optString("alias"), o.optString("appName"), o.optString("packageName")))
            }
        }
        return NovaLocalToolsData(notes, reminders, routines, aliases)
    }
}
