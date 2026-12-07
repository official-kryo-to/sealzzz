package app.tokkie.download

/** Finds links in pasted or shared text. */
object Links {
    private val urlRegex = Regex("""https?://[^\s<>"'`]+""", RegexOption.IGNORE_CASE)
    private val tiktokHost = Regex("""^(?:[a-z0-9-]+\.)*tiktok\.com$""", RegexOption.IGNORE_CASE)

    /** Every distinct http(s) link in [text], in order, with trailing punctuation removed. */
    fun extractUrls(text: String?): List<String> =
        urlRegex
            .findAll(text.orEmpty())
            .map { it.value.trimEnd('.', ',', ';', ':', '!', '?', ')', ']', '}', '\'', '"') }
            .filter { it.length > 10 }
            .distinct()
            .toList()

    fun isTikTok(url: String): Boolean {
        val host = url.substringAfter("://").substringBefore('/').substringBefore('?').substringBefore(':')
        return tiktokHost.matches(host)
    }

    fun extractTikTokUrls(text: String?): List<String> = extractUrls(text).filter(::isTikTok)
}
