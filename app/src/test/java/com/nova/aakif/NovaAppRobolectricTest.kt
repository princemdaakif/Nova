package com.nova.aakif

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.nova.aakif.data.model.CommandConfig
import com.nova.aakif.data.model.LanguageCatalog
import com.nova.aakif.data.repository.CommandConfigRepository
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class NovaAppRobolectricTest {

    @Test
    fun `app branding and author credit match spec`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        assertEquals("Nova", context.getString(R.string.app_name))
        assertEquals("App by: Mohammed Aakif", context.getString(R.string.app_author))
    }

    @Test
    fun `all 23 language JSON command files parse cleanly with required keys`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        assertEquals(23, LanguageCatalog.allLanguages.size)

        val repo = CommandConfigRepository(context)
        repo.ensureSeededAndLoadAll()

        for (lang in LanguageCatalog.allLanguages) {
            val cfg = repo.getConfig(lang.code)
            assertNotNull("Missing CommandConfig for ${lang.code}", cfg)
            for (reqKey in CommandConfig.REQUIRED_KEYS) {
                val words = cfg!!.keywordsFor(reqKey)
                assertTrue(
                    "Language ${lang.code} missing keywords for $reqKey",
                    words.isNotEmpty()
                )
            }
        }
    }

    @Test
    fun `editing and resetting command JSON persists properly`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val repo = CommandConfigRepository(context)
        repo.ensureSeededAndLoadAll()

        val original = repo.readRawJson("en")
        val modified = original.replace("\"open\"", "\"open\", \"summon\"")
        val saved = repo.saveRawJson("en", modified)
        assertTrue(saved.isSuccess)
        assertTrue(repo.getConfig("en")?.keywordsFor("open_app")?.contains("summon") == true)

        val reset = repo.resetToDefault("en")
        assertTrue(reset.isSuccess)
    }
}
