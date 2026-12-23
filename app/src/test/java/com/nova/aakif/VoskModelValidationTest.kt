package com.nova.aakif

import com.nova.aakif.data.repository.LanguagePackRepository
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.io.path.createTempDirectory

class VoskModelValidationTest {

    @Test
    fun acceptsSmallVoskModelWithoutWordsTxt() {
        val dir = createTempDirectory("vosk-small").toFile()
        try {
            File(dir, "am/final.mdl").apply { parentFile?.mkdirs(); writeBytes(byteArrayOf(1, 2, 3)) }
            File(dir, "conf/model.conf").apply { parentFile?.mkdirs(); writeText("--min-active=200") }
            File(dir, "graph/HCLr.fst").apply { parentFile?.mkdirs(); writeBytes(byteArrayOf(4, 5, 6)) }
            File(dir, "graph/Gr.fst").apply { parentFile?.mkdirs(); writeBytes(byteArrayOf(7, 8, 9)) }

            assertTrue(LanguagePackRepository.isValidVoskModelDirectory(dir))
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun acceptsFullVoskModelWithWordsTxt() {
        val dir = createTempDirectory("vosk-full").toFile()
        try {
            File(dir, "am/final.mdl").apply { parentFile?.mkdirs(); writeBytes(byteArrayOf(1, 2, 3)) }
            File(dir, "conf/model.conf").apply { parentFile?.mkdirs(); writeText("--min-active=200") }
            File(dir, "graph/words.txt").apply { parentFile?.mkdirs(); writeText("nova 1\n") }

            assertTrue(LanguagePackRepository.isValidVoskModelDirectory(dir))
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun rejectsIncompleteOrEmptyVoskDirectory() {
        val dir = createTempDirectory("vosk-bad").toFile()
        try {
            assertFalse(LanguagePackRepository.isValidVoskModelDirectory(dir))

            File(dir, "am/final.mdl").apply { parentFile?.mkdirs(); writeBytes(byteArrayOf(1, 2, 3)) }
            File(dir, "conf/model.conf").apply { parentFile?.mkdirs(); writeText("--min-active=200") }
            // Missing graph FSTs and words.txt
            assertFalse(LanguagePackRepository.isValidVoskModelDirectory(dir))

            // Empty graph file should also be rejected
            File(dir, "graph/HCLr.fst").apply { parentFile?.mkdirs(); writeBytes(byteArrayOf()) }
            assertFalse(LanguagePackRepository.isValidVoskModelDirectory(dir))
        } finally {
            dir.deleteRecursively()
        }
    }
}
