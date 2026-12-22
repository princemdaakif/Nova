package com.nova.aakif.data.repository

import android.content.Context
import com.nova.aakif.data.model.CommandConfig
import com.nova.aakif.data.model.LanguageCatalog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.File

class CommandConfigRepository(private val context: Context) {
    private val commandsDir: File by lazy {
        File(context.filesDir, "commands").apply { mkdirs() }
    }

    private val _configs = MutableStateFlow<Map<String, CommandConfig>>(emptyMap())
    val configs: StateFlow<Map<String, CommandConfig>> = _configs.asStateFlow()

    suspend fun ensureSeededAndLoadAll() = withContext(Dispatchers.IO) {
        val loaded = linkedMapOf<String, CommandConfig>()
        for (lang in LanguageCatalog.allLanguages) {
            val target = File(commandsDir, "${lang.code}.json")
            if (!target.exists() || target.length() == 0L) {
                copyAssetDefault(lang.code, target)
            }
            val raw = runCatching { target.readText() }.getOrNull()
            val parsed = raw?.let { CommandConfig.fromJson(it).getOrNull() }
            if (parsed != null) {
                loaded[lang.code] = parsed
            } else {
                copyAssetDefault(lang.code, target)
                val fallbackRaw = runCatching { target.readText() }.getOrNull().orEmpty()
                CommandConfig.fromJson(fallbackRaw).getOrNull()?.let { loaded[lang.code] = it }
            }
        }
        _configs.value = loaded
    }

    suspend fun getConfig(languageCode: String): CommandConfig? {
        val cached = _configs.value[languageCode]
        if (cached != null) return cached
        return withContext(Dispatchers.IO) {
            val file = File(commandsDir, "$languageCode.json")
            if (!file.exists()) {
                copyAssetDefault(languageCode, file)
            }
            if (!file.exists()) return@withContext null
            val parsed = CommandConfig.fromJson(file.readText()).getOrNull()
            if (parsed != null) {
                _configs.value = _configs.value + (languageCode to parsed)
            }
            parsed
        }
    }

    suspend fun readRawJson(languageCode: String): String = withContext(Dispatchers.IO) {
        val file = File(commandsDir, "$languageCode.json")
        if (!file.exists()) {
            copyAssetDefault(languageCode, file)
        }
        if (file.exists()) file.readText() else "{}"
    }

    suspend fun saveRawJson(languageCode: String, rawJson: String): Result<CommandConfig> =
        withContext(Dispatchers.IO) {
            val parsedResult = CommandConfig.fromJson(rawJson)
            parsedResult.map { config ->
                val file = File(commandsDir, "$languageCode.json")
                file.writeText(config.toPrettyJson())
                _configs.value = _configs.value + (languageCode to config)
                config
            }
        }

    suspend fun resetToDefault(languageCode: String): Result<CommandConfig> =
        withContext(Dispatchers.IO) {
            runCatching {
                val file = File(commandsDir, "$languageCode.json")
                copyAssetDefault(languageCode, file)
                val parsed = CommandConfig.fromJson(file.readText()).getOrThrow()
                _configs.value = _configs.value + (languageCode to parsed)
                parsed
            }
        }

    fun getEditableFilePath(languageCode: String): String =
        File(commandsDir, "$languageCode.json").absolutePath

    private fun copyAssetDefault(languageCode: String, target: File) {
        runCatching {
            context.assets.open("commands/$languageCode.json").use { input ->
                target.outputStream().use { output ->
                    input.copyTo(output)
                }
            }
        }
    }
}
