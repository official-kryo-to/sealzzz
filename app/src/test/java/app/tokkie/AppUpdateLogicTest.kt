package app.tokkie

import app.tokkie.update.AppUpdater
import app.tokkie.update.AppVersion
import app.tokkie.update.ReleaseAsset
import app.tokkie.update.Releases
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppUpdateLogicTest {
    @Test
    fun parsesTagsAndVersions() {
        assertEquals(AppVersion(1, 2, 0), AppVersion.parse("v1.2.0"))
        assertEquals(AppVersion(1, 2, 0), AppVersion.parse("1.2"))
        assertEquals(AppVersion(2, 0, 0, "rc.1"), AppVersion.parse("V2.0.0-rc.1"))
        assertEquals(AppVersion(1, 1, 0, "debug"), AppVersion.parse("1.1.0-debug"))
        assertEquals(AppVersion(1, 0, 0), AppVersion.parse("1.0.0+build.7"))
        assertNull(AppVersion.parse("latest-build"))
        assertNull(AppVersion.parse(""))
    }

    @Test
    fun ordersVersions() {
        val ordered = listOf("1.0.0-alpha", "1.0.0-alpha.2", "1.0.0-alpha.10", "1.0.0-beta", "1.0.0", "1.0.1", "1.1.0", "1.10.0", "2.0.0")
        val parsed = ordered.map { AppVersion.parse(it)!! }
        assertEquals(parsed, parsed.shuffled(kotlin.random.Random(4)).sorted())
    }

    @Test
    fun newerOnlyWhenGreater() {
        assertTrue(AppUpdater.isNewer(AppVersion.parse("1.2.0")!!, "1.1.0"))
        assertFalse(AppUpdater.isNewer(AppVersion.parse("1.1.0")!!, "1.1.0"))
        assertFalse(AppUpdater.isNewer(AppVersion.parse("1.0.9")!!, "1.1.0"))
        assertTrue(AppUpdater.isNewer(AppVersion.parse("1.1.0")!!, "1.1.0-debug"))
        assertFalse(AppUpdater.isNewer(AppVersion.parse("9.9.9")!!, "not-a-version"))
    }

    @Test
    fun dailyCheckSchedule() {
        val day = AppUpdater.CHECK_INTERVAL_MS
        assertTrue(AppUpdater.isCheckDue(0, 1_000))
        assertFalse(AppUpdater.isCheckDue(10_000, 10_000 + day - 1))
        assertTrue(AppUpdater.isCheckDue(10_000, 10_000 + day))
        assertTrue(AppUpdater.isCheckDue(10_000, 5_000)) // clock moved backwards
    }

    private fun asset(name: String) = ReleaseAsset(name, "https://example.invalid/$name", 1)

    @Test
    fun picksApkForDeviceAbi() {
        val assets = listOf(
            asset("Tokkie-1.2.0-universal.apk"),
            asset("Tokkie-1.2.0-arm64-v8a.apk"),
            asset("Tokkie-1.2.0-armeabi-v7a.apk"),
            asset("SHA256SUMS.txt"),
        )
        assertEquals("Tokkie-1.2.0-arm64-v8a.apk", Releases.pickApk(assets, listOf("arm64-v8a", "armeabi-v7a", "armeabi"))?.name)
        assertEquals("Tokkie-1.2.0-armeabi-v7a.apk", Releases.pickApk(assets, listOf("armeabi-v7a", "armeabi"))?.name)
        assertEquals("Tokkie-1.2.0-universal.apk", Releases.pickApk(assets, listOf("x86_64"))?.name)
        assertEquals("app.apk", Releases.pickApk(listOf(asset("app.apk"), asset("notes.txt")), listOf("x86_64"))?.name)
        assertNull(Releases.pickApk(listOf(asset("SHA256SUMS.txt")), listOf("arm64-v8a")))
    }

    @Test
    fun parsesChecksums() {
        val a = "a".repeat(64)
        val b = "B".repeat(64)
        val sums = Releases.parseSums("$a  Tokkie-1.2.0-arm64-v8a.apk\n$b *Tokkie-1.2.0-universal.apk\n\ngarbage line\n")
        assertEquals(mapOf("Tokkie-1.2.0-arm64-v8a.apk" to a, "Tokkie-1.2.0-universal.apk" to b.lowercase()), sums)
    }

    @Test
    fun parsesReleaseJson() {
        val json =
            """
            {"tag_name":"v1.2.0","name":"Tokkie 1.2.0","body":"- Faster\n","html_url":"https://github.com/o/r/releases/tag/v1.2.0",
             "draft":false,"prerelease":false,
             "assets":[{"name":"Tokkie-1.2.0-universal.apk","browser_download_url":"https://github.com/o/r/releases/download/v1.2.0/Tokkie-1.2.0-universal.apk","size":123,
                        "url":"https://api.github.com/repos/o/r/releases/assets/42"},
                       {"name":"evil.apk","browser_download_url":"http://insecure.invalid/evil.apk","size":1}]}
            """.trimIndent()
        val r = Releases.parse(json)
        assertNotNull(r)
        r!!
        assertEquals(AppVersion(1, 2, 0), r.version)
        assertEquals("Tokkie 1.2.0", r.name)
        assertEquals("- Faster", r.notes)
        assertEquals(listOf("Tokkie-1.2.0-universal.apk"), r.assets.map { it.name }) // non-HTTPS asset dropped
        assertEquals(123L, r.assets.single().size)
        assertEquals("https://api.github.com/repos/o/r/releases/assets/42", r.assets.single().apiUrl) // for private repos

        assertNull(Releases.parse(json.replace("\"prerelease\":false", "\"prerelease\":true")))
        assertNull(Releases.parse(json.replace("v1.2.0\",\"name", "latest-build\",\"name")))
    }
}
