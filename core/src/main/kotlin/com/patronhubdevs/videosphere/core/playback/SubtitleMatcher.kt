package com.patronhubdevs.videosphere.core.playback

import com.patronhubdevs.videosphere.core.format.MediaExtensions

object SubtitleMatcher {
    private val separators = charArrayOf('.', '_', '-', ' ')

    /**
     * From [candidates] (file names in the video's directory) pick subtitle files that belong to [videoName].
     * `Movie.mkv` matches `Movie.srt`, `Movie.en.srt`, `Movie_fr.ass`, `movie.SRT`; it does not match
     * `Movie 2.srt` style sequels only when the suffix is numeric-only, and never `Moviesequel.srt`.
     * Exact base-name matches sort first, then alphabetically.
     */
    fun matches(videoName: String, candidates: List<String>): List<String> {
        val base = videoName.substringBeforeLast('.', videoName)
        if (base.isEmpty()) return emptyList()
        return candidates
            .filter { MediaExtensions.isSubtitleFileName(it) }
            .filter { name ->
                val candBase = name.substringBeforeLast('.')
                if (candBase.equals(base, ignoreCase = true)) return@filter true
                if (candBase.length <= base.length + 1) return@filter false
                if (!candBase.startsWith(base, ignoreCase = true)) return@filter false
                if (candBase[base.length] !in separators) return@filter false
                // Suffix must be a language/tag like "en", "fr.forced", not a different numbered title.
                val suffix = candBase.substring(base.length + 1)
                !suffix.all { it.isDigit() }
            }
            .sortedWith(
                compareBy<String> { !it.substringBeforeLast('.').equals(base, ignoreCase = true) }
                    .thenBy { it.lowercase() },
            )
    }
}
