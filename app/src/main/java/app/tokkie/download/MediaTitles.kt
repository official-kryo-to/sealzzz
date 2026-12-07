package app.tokkie.download

/**
 * Turns a video's title and channel into a song title and artist when the site gives no proper
 * track metadata: "Artist - Song (Official Video)" by "ArtistVEVO" becomes "Song" by "Artist".
 */
object MediaTitles {
    // A bracketed part that only says what kind of upload this is.
    private val noise =
        Regex(
            """\s*[(\[【「]\s*(?:official\s*)?(?:music\s*video|lyric\s*video|lyrics?|video|audio|visuali[sz]er|mv|m/v|hd|hq|4k|full\s*song|""" +
                """official|clip\s*officiel|video\s*oficial|audio\s*oficial)(?:\s*video)?\s*(?:hd|hq|4k)?\s*[)\]】」]""",
            RegexOption.IGNORE_CASE,
        )
    private val trailingNoise = Regex("""\s*[|•]\s*(?:official\s*)?(?:music\s*video|lyrics?|audio|video)\s*$""", RegexOption.IGNORE_CASE)
    private val separators = listOf(" - ", " – ", " — ", " -- ")

    fun cleanTitle(title: String): String {
        var t = title
        repeat(3) { t = noise.replace(t, "") }
        t = trailingNoise.replace(t, "")
        return t.replace(Regex("\\s+"), " ").trim().ifEmpty { title.trim() }
    }

    /** "Artist - Topic" (YouTube's auto channels) and "ArtistVEVO" become "Artist". */
    fun cleanUploader(uploader: String): String =
        uploader.trim()
            .removeSuffix(" - Topic")
            .replace(Regex("""(?i)\s*vevo$"""), "")
            .trim()
            .ifEmpty { uploader.trim() }

    /** Song title and artist from a plain video title; [uploader] is the fallback artist. */
    fun split(title: String, uploader: String): Pair<String, String> {
        val clean = cleanTitle(title)
        for (sep in separators) {
            val i = clean.indexOf(sep)
            if (i <= 0) continue
            val artist = clean.substring(0, i).trim()
            val song = clean.substring(i + sep.length).trim().trim('"', '\'', '“', '”')
            if (artist.isNotEmpty() && song.isNotEmpty() && artist.length <= 60) return song to artist
        }
        return clean to cleanUploader(uploader)
    }
}
