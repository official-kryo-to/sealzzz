package app.tokkie.ytdlp

import kotlinx.coroutines.CancellationException

/**
 * Decides whether a yt-dlp failure looks like a broken extractor (the site changed and a newer
 * yt-dlp may fix it) rather than a network problem or a bad link.
 */
object ExtractorErrors {
    // yt-dlp prefixes extractor errors with the extractor key: "ERROR: [TikTok] 7312...: ..."
    private val taggedError = Regex("""ERROR: \[[A-Za-z0-9_:.\- ]+]""")

    private val extractorHints =
        listOf(
            "Unable to extract",
            "Unable to parse",
            "ExtractorError",
            "please report this issue",
            "Traceback (most recent call last)",
            "KeyError",
            "No video formats found",
            "Requested format is not available",
        )

    private val networkHints =
        listOf(
            "urlopen error",
            "Errno",
            "timed out",
            "Temporary failure in name resolution",
            "No address associated with hostname",
            "Connection reset",
            "Connection refused",
            "Network is unreachable",
            "HTTP Error 429",
            "certificate verify failed",
        )

    fun isExtractorError(message: String?): Boolean {
        if (message.isNullOrBlank()) return false
        if (networkHints.any { message.contains(it, ignoreCase = true) }) return false
        return taggedError.containsMatchIn(message) || extractorHints.any { message.contains(it) }
    }

    fun isExtractorError(t: Throwable): Boolean =
        t !is CancellationException && isExtractorError(t.message)

    /** Turns raw yt-dlp stderr into one short line for the UI. */
    fun shortMessage(message: String?): String {
        val lines = message.orEmpty().lines().map { it.trim() }.filter { it.isNotEmpty() }
        val error = lines.lastOrNull { it.startsWith("ERROR:") } ?: lines.lastOrNull() ?: "Unknown error"
        return error.removePrefix("ERROR:").trim().take(300)
    }
}

/**
 * Runs [attempt]; if it fails with an extractor error, runs [update] once and retries exactly
 * once. Any other failure, or a second failure, is rethrown.
 */
suspend fun <T> withExtractorRetry(
    attempt: suspend (attemptNumber: Int) -> T,
    update: suspend () -> Unit,
    isExtractorError: (Throwable) -> Boolean = ExtractorErrors::isExtractorError,
    onRetry: (Throwable) -> Unit = {},
): T {
    try {
        return attempt(1)
    } catch (e: Throwable) {
        if (e is CancellationException || !isExtractorError(e)) throw e
        onRetry(e)
        try {
            update()
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Throwable) {
            // An update that fails (offline, GitHub down) must not hide the original problem;
            // we still retry once with whatever yt-dlp we have.
        }
        return attempt(2)
    }
}
