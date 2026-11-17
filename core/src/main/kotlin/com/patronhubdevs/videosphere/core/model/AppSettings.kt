package com.patronhubdevs.videosphere.core.model

enum class ThemeMode { SYSTEM, LIGHT, DARK, AMOLED }

/** AUTO = hardware first, automatic software fallback. HARDWARE = forced. SOFTWARE = never use MediaCodec. */
enum class DecoderMode { AUTO, HARDWARE, SOFTWARE }

data class SubtitleStyle(
    val sizePercent: Int = 100,
    val colorArgb: Int = 0xFFFFFFFF.toInt(),
    val bold: Boolean = false,
    val bottomMarginPercent: Int = 0,
)

data class GestureSettings(
    val brightness: Boolean = true,
    val volume: Boolean = true,
    val horizontalSeek: Boolean = true,
    val doubleTapSeek: Boolean = true,
    val pinchZoom: Boolean = true,
    val doubleTapSeekSeconds: Int = 10,
)

data class AppSettings(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val dynamicColor: Boolean = false,
    val gridLayout: Boolean = true,
    val sort: SortOrder = SortOrder(),
    val decoderMode: DecoderMode = DecoderMode.AUTO,
    val resumePlayback: Boolean = true,
    val defaultSpeed: Float = 1f,
    /** Off by default: background audio needs a foreground service, which is only started when this is on. */
    val backgroundAudio: Boolean = false,
    val autoPip: Boolean = true,
    val keepScreenOn: Boolean = true,
    val autoLoadSubtitles: Boolean = true,
    val subtitleStyle: SubtitleStyle = SubtitleStyle(),
    val gestures: GestureSettings = GestureSettings(),
    /** When on, no playback history or resume positions are written. */
    val privateHistory: Boolean = false,
)
