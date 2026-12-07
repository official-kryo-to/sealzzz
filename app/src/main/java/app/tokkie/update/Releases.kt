package app.tokkie.update

import org.json.JSONObject

/** A `major.minor.patch[-pre]` version, as used in Tokkie's release tags (`v1.2.0`). */
data class AppVersion(val major: Int, val minor: Int, val patch: Int, val pre: String? = null) : Comparable<AppVersion> {
    override fun compareTo(other: AppVersion): Int {
        compareValuesBy(this, other, { it.major }, { it.minor }, { it.patch }).let { if (it != 0) return it }
        return when {
            pre == other.pre -> 0
            pre == null -> 1 // 1.2.0 > 1.2.0-rc1
            other.pre == null -> -1
            else -> comparePre(pre, other.pre)
        }
    }

    override fun toString() = "$major.$minor.$patch" + (pre?.let { "-$it" } ?: "")

    companion object {
        private val PATTERN = Regex("""^[vV]?(\d+)(?:\.(\d+))?(?:\.(\d+))?(?:-([0-9A-Za-z.-]+))?(?:\+[0-9A-Za-z.-]+)?$""")

        fun parse(text: String?): AppVersion? {
            val m = PATTERN.matchEntire(text?.trim() ?: return null) ?: return null
            val (major, minor, patch, pre) = m.destructured
            return AppVersion(
                major.toIntOrNull() ?: return null,
                minor.toIntOrNull() ?: 0,
                patch.toIntOrNull() ?: 0,
                pre.ifEmpty { null },
            )
        }

        /** Semver pre-release ordering: dot-separated, numeric parts compared as numbers. */
        private fun comparePre(a: String, b: String): Int {
            val x = a.split('.')
            val y = b.split('.')
            for (i in 0 until minOf(x.size, y.size)) {
                val nx = x[i].toIntOrNull()
                val ny = y[i].toIntOrNull()
                val c =
                    when {
                        nx != null && ny != null -> nx.compareTo(ny)
                        nx != null -> -1
                        ny != null -> 1
                        else -> x[i].compareTo(y[i])
                    }
                if (c != 0) return c
            }
            return x.size.compareTo(y.size)
        }
    }
}

/** [url] is the public download link; [apiUrl] the API one, which also works for private repos with a token. */
data class ReleaseAsset(val name: String, val url: String, val size: Long, val apiUrl: String = "")

data class ReleaseInfo(
    val tag: String,
    val version: AppVersion,
    val name: String,
    val notes: String,
    val pageUrl: String,
    val assets: List<ReleaseAsset>,
)

/** Pure helpers for the GitHub Releases API, kept free of Android so they are unit-tested. */
object Releases {
    const val SUMS_FILE = "SHA256SUMS.txt"

    /** Parses `GET /repos/{owner}/{repo}/releases/latest`. Drafts, pre-releases and odd tags give null. */
    fun parse(json: String): ReleaseInfo? {
        val o = JSONObject(json)
        if (o.optBoolean("draft") || o.optBoolean("prerelease")) return null
        val tag = o.optString("tag_name")
        val version = AppVersion.parse(tag) ?: return null
        val assets = o.optJSONArray("assets")
        val list =
            (0 until (assets?.length() ?: 0)).mapNotNull { i ->
                val a = assets!!.getJSONObject(i)
                val url = a.optString("browser_download_url")
                if (!url.startsWith("https://")) return@mapNotNull null
                ReleaseAsset(a.optString("name"), url, a.optLong("size"), a.optString("url"))
            }
        return ReleaseInfo(
            tag = tag,
            version = version,
            name = o.optString("name").ifBlank { tag },
            notes = o.optString("body").trim(),
            pageUrl = o.optString("html_url"),
            assets = list,
        )
    }

    /**
     * The APK for this device: the split for the first supported ABI Tokkie ships
     * (`Tokkie-1.2.0-arm64-v8a.apk`), else the universal one, else the only APK in the release.
     */
    fun pickApk(assets: List<ReleaseAsset>, supportedAbis: List<String>): ReleaseAsset? {
        val apks = assets.filter { it.name.endsWith(".apk", ignoreCase = true) }
        for (abi in supportedAbis) {
            if (abi !in SHIPPED_ABIS) continue
            apks.firstOrNull { it.name.endsWith("-$abi.apk", ignoreCase = true) }?.let { return it }
        }
        return apks.firstOrNull { it.name.endsWith("-universal.apk", ignoreCase = true) } ?: apks.singleOrNull()
    }

    /** Parses `sha256sum` output (`<hex>  <name>` or `<hex> *<name>`) into name → lowercase hex. */
    fun parseSums(text: String): Map<String, String> =
        text.lineSequence()
            .mapNotNull { line ->
                val m = Regex("""^([0-9a-fA-F]{64})\s+\*?(.+)$""").matchEntire(line.trim()) ?: return@mapNotNull null
                m.groupValues[2].trim() to m.groupValues[1].lowercase()
            }
            .toMap()

    private val SHIPPED_ABIS = setOf("arm64-v8a", "armeabi-v7a")
}
