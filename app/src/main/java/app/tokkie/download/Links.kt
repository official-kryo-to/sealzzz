package app.tokkie.download

/** A site Tokkie knows by name. Any other link still goes to yt-dlp, which supports ~1,800 sites. */
data class Source(val name: String, val domains: List<String>)

/** Finds links in pasted or shared text and names the sites they come from. */
object Links {
    private val urlRegex = Regex("""https?://[^\s<>"'`]+""", RegexOption.IGNORE_CASE)

    /** Well-known sites: named in the UI and offered from the clipboard. */
    val KNOWN =
        listOf(
            Source("TikTok", listOf("tiktok.com")),
            Source("YouTube", listOf("youtube.com", "youtu.be", "youtube-nocookie.com")),
            Source("YouTube Music", listOf("music.youtube.com")),
            Source("SoundCloud", listOf("soundcloud.com", "snd.sc")),
            Source("Instagram", listOf("instagram.com")),
            Source("X", listOf("x.com", "twitter.com")),
            Source("Facebook", listOf("facebook.com", "fb.watch")),
            Source("Bandcamp", listOf("bandcamp.com")),
            Source("Vimeo", listOf("vimeo.com")),
            Source("Reddit", listOf("reddit.com", "redd.it")),
            Source("Twitch", listOf("twitch.tv")),
            Source("Dailymotion", listOf("dailymotion.com", "dai.ly")),
            Source("Mixcloud", listOf("mixcloud.com")),
            Source("Audiomack", listOf("audiomack.com")),
            Source("Bilibili", listOf("bilibili.com", "b23.tv")),
            Source("Pinterest", listOf("pinterest.com", "pin.it")),
            Source("Tumblr", listOf("tumblr.com")),
            Source("Threads", listOf("threads.net")),
            Source("Snapchat", listOf("snapchat.com")),
            Source("Kick", listOf("kick.com")),
        )

    /** Every distinct http(s) link in [text], in order, with trailing punctuation removed. */
    fun extractUrls(text: String?): List<String> =
        urlRegex
            .findAll(text.orEmpty())
            .map { it.value.trimEnd('.', ',', ';', ':', '!', '?', ')', ']', '}', '\'', '"') }
            .filter { it.length > 10 }
            .distinct()
            .toList()

    fun host(url: String): String =
        url.substringAfter("://").substringBefore('/').substringBefore('?').substringBefore('#').substringAfter('@').substringBefore(':').lowercase()

    private fun hostMatches(host: String, domain: String) = host == domain || host.endsWith(".$domain")

    /** The known site [url] belongs to (most specific domain wins), or null. */
    fun sourceOf(url: String): Source? {
        val h = host(url)
        return KNOWN.filter { s -> s.domains.any { hostMatches(h, it) } }
            .maxByOrNull { s -> s.domains.filter { hostMatches(h, it) }.maxOf { it.length } }
    }

    /** Short label for a link: the site's name, or its host without "www.". */
    fun label(url: String): String = sourceOf(url)?.name ?: host(url).removePrefix("www.").removePrefix("m.")

    fun isTikTok(url: String): Boolean = sourceOf(url)?.name == "TikTok"

    /** Links from well-known media sites: the ones worth offering when they're on the clipboard. */
    fun extractMediaUrls(text: String?): List<String> = extractUrls(text).filter { sourceOf(it) != null }

    /**
     * Pages that are lists of tracks (a YouTube playlist, a SoundCloud set, a Bandcamp album…):
     * Tokkie expands these into one download per entry. A single video that merely carries a
     * `list=` parameter is not one of them.
     */
    fun isCollection(url: String): Boolean {
        val h = host(url)
        val pathOnly = url.substringAfter("://").substringAfter('/', "").substringBefore('#').substringBefore('?').trimEnd('/')
        return when {
            hostMatches(h, "youtube.com") -> pathOnly == "playlist"
            hostMatches(h, "soundcloud.com") -> "/sets/" in "/$pathOnly/"
            hostMatches(h, "bandcamp.com") -> pathOnly.startsWith("album/")
            hostMatches(h, "mixcloud.com") -> "/playlists/" in "/$pathOnly/"
            hostMatches(h, "audiomack.com") -> "/album/" in "/$pathOnly/" || "/playlist/" in "/$pathOnly/"
            else -> false
        }
    }
}
