package com.example

import com.example.update.UpdateLogic
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class UpdateLogicTest {

    @Test
    fun versionComparison() {
        assertTrue(UpdateLogic.isNewer("1.4.0", "1.3.2"))
        assertTrue(UpdateLogic.isNewer("v1.3.10", "1.3.9"))
        assertTrue(UpdateLogic.isNewer("2.0", "1.9.9"))
        assertFalse(UpdateLogic.isNewer("1.3.2", "1.3.2"))
        assertFalse(UpdateLogic.isNewer("1.3.2", "1.3.3"))
        assertFalse(UpdateLogic.isNewer("1.3", "1.3.0"))
        assertFalse(UpdateLogic.isNewer("мусор", "1.3.0"))
    }

    @Test
    fun trustedUrlOnlyFromOwnRepo() {
        assertTrue(UpdateLogic.isTrustedApkUrl("https://github.com/rawiqa/Lazybones/releases/download/v1.4.0/Lazybones.apk"))
        assertFalse(UpdateLogic.isTrustedApkUrl("https://evil.example.com/rawiqa/Lazybones/releases/download/v1/Lazybones.apk"))
        assertFalse(UpdateLogic.isTrustedApkUrl("http://github.com/rawiqa/Lazybones/releases/download/v1/Lazybones.apk"))
        assertFalse(UpdateLogic.isTrustedApkUrl("https://github.com/other/Lazybones/releases/download/v1/Lazybones.apk"))
    }

    private fun json(url: String, digest: String? = "sha256:ABC123") = """
        {"tag_name":"v1.4.0","draft":false,"body":"Новое","assets":[
          {"name":"other.zip","browser_download_url":"https://github.com/rawiqa/Lazybones/releases/download/v1.4.0/other.zip","size":5},
          {"name":"Lazybones.apk","browser_download_url":"$url","size":14630489${if (digest != null) ",\"digest\":\"$digest\"" else ""}}
        ]}
    """.trimIndent()

    @Test
    fun parsesRelease() {
        val info = UpdateLogic.parseRelease(
            json("https://github.com/rawiqa/Lazybones/releases/download/v1.4.0/Lazybones.apk")
        )!!
        assertEquals("1.4.0", info.version)
        assertEquals(14630489L, info.sizeBytes)
        assertEquals("abc123", info.sha256)
        assertEquals("Новое", info.notes)
    }

    @Test
    fun rejectsForeignUrlAndBrokenJson() {
        assertNull(UpdateLogic.parseRelease(json("https://evil.example.com/Lazybones.apk")))
        assertNull(UpdateLogic.parseRelease("не json"))
        assertNull(UpdateLogic.parseRelease("""{"tag_name":"v1","assets":[]}"""))
    }

    @Test
    fun cleansNotes() {
        val raw = "## Что нового\n\n- **Звук** работает\n- Тачпад: [ссылка](https://x.y) `OK`\n\n## Скачать\n\n**[APK](https://github.com/a/b)**\n- SHA-256: `abc`"
        val clean = UpdateLogic.cleanNotes(raw)
        assertEquals("Что нового\n\n• Звук работает\n• Тачпад: ссылка OK", clean)
        assertTrue(UpdateLogic.cleanNotes("## Скачать\nхлам").contains("странице релиза"))
    }

    @Test
    fun missingDigestIsAllowed() {
        val info = UpdateLogic.parseRelease(
            json("https://github.com/rawiqa/Lazybones/releases/download/v1.4.0/Lazybones.apk", digest = null)
        )!!
        assertNull(info.sha256)
    }
}
