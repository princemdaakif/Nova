package com.nova.aakif.data.local

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

data class NicknameMapping(
    val nickname: String,
    val contactName: String,
    val phoneNumber: String = ""
)

data class PhraseMapping(
    val phrase: String,
    val meaning: String
)

data class LearnedCorrection(
    val heard: String,
    val corrected: String
)

data class UserDictionaryData(
    val nicknames: List<NicknameMapping> = emptyList(),
    val customPhrases: List<PhraseMapping> = UserDictionaryDefaults.defaultDakhniPhrases,
    val corrections: List<LearnedCorrection> = emptyList()
)

object UserDictionaryDefaults {
    val defaultDakhniPhrases: List<PhraseMapping> = listOf(
        PhraseMapping("kholko", "open"),
        PhraseMapping("kholke", "open"),
        PhraseMapping("khol", "open"),
        PhraseMapping("open karo", "open"),
        PhraseMapping("open kar", "open"),
        PhraseMapping("bhej dal", "send"),
        PhraseMapping("bhaj dal", "send"),
        PhraseMapping("bhej do", "send"),
        PhraseMapping("send karo", "send"),
        PhraseMapping("bhej", "send"),
        PhraseMapping("kya message aaya", "read messages"),
        PhraseMapping("kya msg aaya", "read messages"),
        PhraseMapping("message padh", "read messages"),
        PhraseMapping("message dekho", "read messages"),
        PhraseMapping("lagao", "play"),
        PhraseMapping("laga do", "play"),
        PhraseMapping("chala do", "play"),
        PhraseMapping("thoda kam", "decrease"),
        PhraseMapping("kam karo", "decrease"),
        PhraseMapping("thoda zyada", "increase"),
        PhraseMapping("badhao", "increase"),
        PhraseMapping("call karo", "call"),
        PhraseMapping("phone lagao", "call"),
        PhraseMapping("search karo", "search"),
        PhraseMapping("dhundho", "search")
    )

    val canonicalMeanings = listOf(
        "open",
        "send",
        "read messages",
        "play",
        "search",
        "call",
        "decrease",
        "increase",
        "confirm yes",
        "confirm no",
        "back",
        "home"
    )
}

/**
 * Pure JVM helper for applying learned corrections, custom Dakhni phrases, and contact nicknames.
 * Always keeps user data strictly on-device.
 */
object UserDictionaryProcessor {

    fun applyCorrections(text: String, corrections: List<LearnedCorrection>): String {
        var result = text
        val sorted = corrections
            .filter { it.heard.isNotBlank() && it.corrected.isNotBlank() }
            .sortedByDescending { it.heard.length }
        for (entry in sorted) {
            val regex = Regex("(?i)(?<!\\p{L})${Regex.escape(entry.heard.trim())}(?!\\p{L})")
            result = result.replace(regex, entry.corrected.trim())
        }
        return result
    }

    fun resolveContactNickname(query: String, nicknames: List<NicknameMapping>): NicknameMapping? {
        val cleaned = query.trim().lowercase()
        if (cleaned.isEmpty()) return null
        return nicknames.firstOrNull { it.nickname.trim().lowercase() == cleaned }
            ?: nicknames.firstOrNull { cleaned.contains(it.nickname.trim().lowercase()) && it.nickname.trim().length >= 3 }
    }

    fun normalizeCustomPhrases(text: String, phrases: List<PhraseMapping>): String {
        var result = text
        val sorted = phrases
            .filter { it.phrase.isNotBlank() && it.meaning.isNotBlank() }
            .sortedByDescending { it.phrase.length }
        for (item in sorted) {
            val p = item.phrase.trim()
            val m = item.meaning.trim()
            // Avoid rewriting if already identical
            if (p.equals(m, ignoreCase = true)) continue
            val regex = Regex("(?i)(?<!\\p{L})${Regex.escape(p)}(?!\\p{L})")
            // Preserve the boundary tokens cleanly
            result = regex.replace(result, m)
        }
        return result.replace(Regex("\\s+"), " ").trim()
    }
}

class UserDictionaryStore(context: Context) {

    private val file: File = File(File(context.filesDir, "dictionary").apply { mkdirs() }, "user_dictionary.json")

    private val _data = MutableStateFlow(UserDictionaryData())
    val data: StateFlow<UserDictionaryData> = _data.asStateFlow()

    init {
        loadSync()
    }

    fun snapshot(): UserDictionaryData = _data.value

    private fun loadSync() {
        if (!file.exists()) {
            _data.value = UserDictionaryData()
            return
        }
        val parsed = runCatching { decode(file.readText(Charsets.UTF_8)) }.getOrNull()
        _data.value = parsed ?: UserDictionaryData()
    }

    suspend fun addOrUpdateNickname(nickname: String, contactName: String, phoneNumber: String = "") =
        withContext(Dispatchers.IO) {
            val nick = nickname.trim()
            val name = contactName.trim()
            if (nick.isEmpty() || name.isEmpty()) return@withContext
            val current = _data.value
            val updated = current.nicknames
                .filterNot { it.nickname.equals(nick, ignoreCase = true) } +
                NicknameMapping(nick, name, phoneNumber.trim())
            save(current.copy(nicknames = updated.sortedBy { it.nickname.lowercase() }))
        }

    suspend fun removeNickname(nickname: String) = withContext(Dispatchers.IO) {
        val current = _data.value
        save(current.copy(nicknames = current.nicknames.filterNot { it.nickname.equals(nickname, ignoreCase = true) }))
    }

    suspend fun addOrUpdatePhrase(phrase: String, meaning: String) = withContext(Dispatchers.IO) {
        val p = phrase.trim()
        val m = meaning.trim()
        if (p.isEmpty() || m.isEmpty()) return@withContext
        val current = _data.value
        val updated = current.customPhrases
            .filterNot { it.phrase.equals(p, ignoreCase = true) } +
            PhraseMapping(p, m)
        save(current.copy(customPhrases = updated.sortedBy { it.phrase.lowercase() }))
    }

    suspend fun removePhrase(phrase: String) = withContext(Dispatchers.IO) {
        val current = _data.value
        save(current.copy(customPhrases = current.customPhrases.filterNot { it.phrase.equals(phrase, ignoreCase = true) }))
    }

    suspend fun recordCorrection(heard: String, corrected: String) = withContext(Dispatchers.IO) {
        val h = heard.trim()
        val c = corrected.trim()
        if (h.isEmpty() || c.isEmpty() || h.equals(c, ignoreCase = true)) return@withContext
        val current = _data.value
        val updated = (current.corrections
            .filterNot { it.heard.equals(h, ignoreCase = true) } +
            LearnedCorrection(h, c))
            .takeLast(200)
        save(current.copy(corrections = updated))
    }

    suspend fun removeCorrection(heard: String) = withContext(Dispatchers.IO) {
        val current = _data.value
        save(current.copy(corrections = current.corrections.filterNot { it.heard.equals(heard, ignoreCase = true) }))
    }

    suspend fun resetDefaultPhrases() = withContext(Dispatchers.IO) {
        val current = _data.value
        save(current.copy(customPhrases = UserDictionaryDefaults.defaultDakhniPhrases))
    }

    private fun save(next: UserDictionaryData) {
        file.parentFile?.mkdirs()
        file.writeText(encode(next), Charsets.UTF_8)
        _data.value = next
    }

    private fun encode(d: UserDictionaryData): String {
        val root = JSONObject()
        val nArr = JSONArray()
        d.nicknames.forEach {
            nArr.put(JSONObject().apply {
                put("nickname", it.nickname)
                put("contactName", it.contactName)
                put("phoneNumber", it.phoneNumber)
            })
        }
        val pArr = JSONArray()
        d.customPhrases.forEach {
            pArr.put(JSONObject().apply {
                put("phrase", it.phrase)
                put("meaning", it.meaning)
            })
        }
        val cArr = JSONArray()
        d.corrections.forEach {
            cArr.put(JSONObject().apply {
                put("heard", it.heard)
                put("corrected", it.corrected)
            })
        }
        root.put("nicknames", nArr)
        root.put("customPhrases", pArr)
        root.put("corrections", cArr)
        return root.toString(2)
    }

    private fun decode(raw: String): UserDictionaryData {
        val root = JSONObject(raw)
        val nArr = root.optJSONArray("nicknames") ?: JSONArray()
        val nicknames = buildList {
            for (i in 0 until nArr.length()) {
                val o = nArr.optJSONObject(i) ?: continue
                val n = o.optString("nickname")
                val c = o.optString("contactName")
                if (n.isNotBlank() && c.isNotBlank()) {
                    add(NicknameMapping(n, c, o.optString("phoneNumber")))
                }
            }
        }
        val pArr = root.optJSONArray("customPhrases") ?: JSONArray()
        val phrases = if (pArr.length() == 0) {
            UserDictionaryDefaults.defaultDakhniPhrases
        } else {
            buildList {
                for (i in 0 until pArr.length()) {
                    val o = pArr.optJSONObject(i) ?: continue
                    val p = o.optString("phrase")
                    val m = o.optString("meaning")
                    if (p.isNotBlank() && m.isNotBlank()) add(PhraseMapping(p, m))
                }
            }
        }
        val cArr = root.optJSONArray("corrections") ?: JSONArray()
        val corrections = buildList {
            for (i in 0 until cArr.length()) {
                val o = cArr.optJSONObject(i) ?: continue
                val h = o.optString("heard")
                val c = o.optString("corrected")
                if (h.isNotBlank() && c.isNotBlank()) add(LearnedCorrection(h, c))
            }
        }
        return UserDictionaryData(nicknames, phrases, corrections)
    }
}
