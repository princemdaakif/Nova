package com.nova.aakif

import com.nova.aakif.data.local.NovaSettings
import com.nova.aakif.data.local.ThemeMode
import com.nova.aakif.data.model.LanguageCatalog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AccessibilityAndCatalogTest {

    @Test
    fun languageCatalogContainsEnglishAndAll22ScheduledIndianLanguages() {
        val expectedCodes = setOf(
            "en",
            "hi", "as", "bn", "brx", "doi", "gu", "kn", "ks", "kok",
            "mai", "ml", "mni", "mr", "ne", "or", "pa", "sa", "sat",
            "sd", "ta", "te", "ur"
        )
        val actualCodes = LanguageCatalog.allLanguages.map { it.code }
        assertEquals(23, LanguageCatalog.allLanguages.size)
        assertEquals(23, actualCodes.toSet().size)
        assertEquals(expectedCodes, actualCodes.toSet())
    }

    @Test
    fun languageCatalogMetadataAndRtlFlagsAreValid() {
        LanguageCatalog.allLanguages.forEach { lang ->
            assertTrue("Missing englishName for ${lang.code}", lang.englishName.isNotBlank())
            assertTrue("Missing nativeName for ${lang.code}", lang.nativeName.isNotBlank())
            assertTrue("Missing script for ${lang.code}", lang.script.isNotBlank())
            assertTrue("Missing localeTag for ${lang.code}", lang.localeTag.isNotBlank())
            assertTrue("Missing modelPath for ${lang.code}", lang.modelPath.isNotBlank())
            assertTrue("Expected positive download size for ${lang.code}", lang.totalDownloadBytes > 0L)
        }
        assertTrue(LanguageCatalog.byCode("ur").isRtl)
        assertTrue(LanguageCatalog.byCode("ks").isRtl)
        assertFalse(LanguageCatalog.byCode("en").isRtl)
        assertFalse(LanguageCatalog.byCode("hi").isRtl)
        assertEquals("en", LanguageCatalog.byCode("unknown-code").code)
    }

    @Test
    fun themeModeIncludesHighContrastDarkAndLight() {
        val modes = ThemeMode.entries.toSet()
        assertTrue(modes.contains(ThemeMode.HIGH_CONTRAST_DARK))
        assertTrue(modes.contains(ThemeMode.HIGH_CONTRAST_LIGHT))
        assertTrue(modes.contains(ThemeMode.SYSTEM))
        assertTrue(modes.contains(ThemeMode.LIGHT))
        assertTrue(modes.contains(ThemeMode.DARK))
    }

    @Test
    fun novaSettingsAccessibilityDefaultsAreSafeAndEnabled() {
        val defaults = NovaSettings()
        assertEquals(1.0f, defaults.speechRate, 0.001f)
        assertEquals(1.0f, defaults.speechPitch, 0.001f)
        assertTrue(defaults.speechRate in 0.6f..1.6f)
        assertTrue(defaults.speechPitch in 0.7f..1.4f)
        assertTrue(defaults.hapticFeedbackEnabled)
        assertTrue(defaults.audioChimesEnabled)
        assertTrue(defaults.verboseAnnouncements)
        assertTrue(defaults.screenReaderHelpersEnabled)
        assertFalse(defaults.largeTouchControls)
    }
}
