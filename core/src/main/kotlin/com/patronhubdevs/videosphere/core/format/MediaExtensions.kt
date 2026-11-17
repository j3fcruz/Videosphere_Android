package com.patronhubdevs.videosphere.core.format

/**
 * Extensions the app will *offer* to open. Being listed here is NOT a claim that every file with the
 * extension plays: support depends on the codec inside the container (see CODEC_COMPATIBILITY.md).
 */
object MediaExtensions {
    val video: Set<String> = setOf(
        "mp4", "m4v", "mkv", "avi", "mov", "wmv", "flv", "webm", "mpeg", "mpg", "mpe",
        "ts", "mts", "m2ts", "vob", "3gp", "3g2", "ogv", "ogm", "asf", "rm", "rmvb", "divx", "f4v",
    )

    val subtitle: Set<String> = setOf("srt", "ass", "ssa", "sub", "smi", "sami", "vtt", "idx")

    fun extensionOf(name: String): String = name.substringAfterLast('.', "").lowercase()

    fun isVideoFileName(name: String): Boolean = extensionOf(name) in video

    fun isSubtitleFileName(name: String): Boolean = extensionOf(name) in subtitle
}
