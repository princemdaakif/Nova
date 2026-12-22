package com.nova.aakif.data.model

import org.json.JSONArray
import org.json.JSONObject

data class CommandConfig(
    val languageCode: String,
    val languageName: String,
    val nativeName: String,
    val commands: Map<String, List<String>>,
    val fillers: List<String>,
    val correctionTriggers: List<String>
) {
    fun keywordsFor(actionKey: String): List<String> = commands[actionKey].orEmpty()

    fun toPrettyJson(): String {
        val root = JSONObject()
        root.put("languageCode", languageCode)
        root.put("languageName", languageName)
        root.put("nativeName", nativeName)
        val cmdObj = JSONObject()
        for ((k, v) in commands) {
            val arr = JSONArray()
            v.forEach { arr.put(it) }
            cmdObj.put(k, arr)
        }
        root.put("commands", cmdObj)
        val fillersArr = JSONArray()
        fillers.forEach { fillersArr.put(it) }
        root.put("fillers", fillersArr)
        val corrArr = JSONArray()
        correctionTriggers.forEach { corrArr.put(it) }
        root.put("correctionTriggers", corrArr)
        return root.toString(2)
    }

    companion object {
        val REQUIRED_KEYS = listOf(
            "open_app", "tap", "long_press", "scroll_down", "scroll_up",
            "swipe_left", "swipe_right", "back", "home", "recents",
            "show_numbers", "hide_numbers", "type_text", "search",
            "call", "whatsapp", "sms", "open_last_contact", "reopen_last_app",
            "set_alarm", "torch_on", "torch_off", "volume_up", "volume_down",
            "volume_mute", "media_play", "media_pause", "media_next",
            "media_previous", "confirm_yes", "confirm_no"
        )

        fun fromJson(raw: String): Result<CommandConfig> = runCatching {
            val root = JSONObject(raw)
            val code = root.getString("languageCode")
            val name = root.optString("languageName", code)
            val native = root.optString("nativeName", name)
            val cmdObj = root.getJSONObject("commands")
            val map = linkedMapOf<String, List<String>>()
            val keys = cmdObj.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                val arr = cmdObj.getJSONArray(key)
                val list = buildList {
                    for (i in 0 until arr.length()) {
                        val item = arr.optString(i).trim()
                        if (item.isNotEmpty()) add(item)
                    }
                }
                map[key] = list
            }
            val fillers = buildList {
                val arr = root.optJSONArray("fillers") ?: JSONArray()
                for (i in 0 until arr.length()) {
                    val s = arr.optString(i).trim()
                    if (s.isNotEmpty()) add(s)
                }
            }
            val triggers = buildList {
                val arr = root.optJSONArray("correctionTriggers") ?: JSONArray()
                for (i in 0 until arr.length()) {
                    val s = arr.optString(i).trim()
                    if (s.isNotEmpty()) add(s)
                }
            }
            CommandConfig(
                languageCode = code,
                languageName = name,
                nativeName = native,
                commands = map,
                fillers = fillers,
                correctionTriggers = triggers
            )
        }
    }
}
