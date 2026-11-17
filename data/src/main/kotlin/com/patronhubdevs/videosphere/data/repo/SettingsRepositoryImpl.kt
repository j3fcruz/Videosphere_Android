package com.patronhubdevs.videosphere.data.repo

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import com.patronhubdevs.videosphere.core.model.AppSettings
import com.patronhubdevs.videosphere.core.model.DecoderMode
import com.patronhubdevs.videosphere.core.model.GestureSettings
import com.patronhubdevs.videosphere.core.model.SortDirection
import com.patronhubdevs.videosphere.core.model.SortField
import com.patronhubdevs.videosphere.core.model.SortOrder
import com.patronhubdevs.videosphere.core.model.SubtitleStyle
import com.patronhubdevs.videosphere.core.model.ThemeMode
import com.patronhubdevs.videosphere.core.repository.SettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

class SettingsRepositoryImpl(
    private val store: DataStore<Preferences>,
    scope: CoroutineScope,
) : SettingsRepository {
    private object K {
        val theme = stringPreferencesKey("theme")
        val dynamic = booleanPreferencesKey("dynamic_color")
        val grid = booleanPreferencesKey("grid")
        val sortField = stringPreferencesKey("sort_field")
        val sortDir = stringPreferencesKey("sort_dir")
        val decoder = stringPreferencesKey("decoder")
        val resume = booleanPreferencesKey("resume")
        val speed = floatPreferencesKey("default_speed")
        val bgAudio = booleanPreferencesKey("background_audio")
        val autoPip = booleanPreferencesKey("auto_pip")
        val keepOn = booleanPreferencesKey("keep_screen_on")
        val autoSubs = booleanPreferencesKey("auto_subs")
        val subSize = intPreferencesKey("sub_size")
        val subColor = intPreferencesKey("sub_color")
        val subBold = booleanPreferencesKey("sub_bold")
        val subMargin = intPreferencesKey("sub_margin")
        val gBright = booleanPreferencesKey("g_brightness")
        val gVol = booleanPreferencesKey("g_volume")
        val gSeek = booleanPreferencesKey("g_seek")
        val gDouble = booleanPreferencesKey("g_double_tap")
        val gPinch = booleanPreferencesKey("g_pinch")
        val gDoubleSec = intPreferencesKey("g_double_sec")
        val privateHistory = booleanPreferencesKey("private_history")
    }

    private inline fun <reified E : Enum<E>> String?.toEnum(default: E): E =
        this?.let { runCatching { enumValueOf<E>(it) }.getOrNull() } ?: default

    private fun Preferences.toSettings(): AppSettings {
        val d = AppSettings()
        return AppSettings(
            themeMode = this[K.theme].toEnum(d.themeMode),
            dynamicColor = this[K.dynamic] ?: d.dynamicColor,
            gridLayout = this[K.grid] ?: d.gridLayout,
            sort = SortOrder(this[K.sortField].toEnum(d.sort.field), this[K.sortDir].toEnum(d.sort.direction)),
            decoderMode = this[K.decoder].toEnum(d.decoderMode),
            resumePlayback = this[K.resume] ?: d.resumePlayback,
            defaultSpeed = (this[K.speed] ?: d.defaultSpeed).coerceIn(0.25f, 4f),
            backgroundAudio = this[K.bgAudio] ?: d.backgroundAudio,
            autoPip = this[K.autoPip] ?: d.autoPip,
            keepScreenOn = this[K.keepOn] ?: d.keepScreenOn,
            autoLoadSubtitles = this[K.autoSubs] ?: d.autoLoadSubtitles,
            subtitleStyle = SubtitleStyle(
                sizePercent = (this[K.subSize] ?: d.subtitleStyle.sizePercent).coerceIn(50, 300),
                colorArgb = this[K.subColor] ?: d.subtitleStyle.colorArgb,
                bold = this[K.subBold] ?: d.subtitleStyle.bold,
                bottomMarginPercent = (this[K.subMargin] ?: d.subtitleStyle.bottomMarginPercent).coerceIn(0, 100),
            ),
            gestures = GestureSettings(
                brightness = this[K.gBright] ?: d.gestures.brightness,
                volume = this[K.gVol] ?: d.gestures.volume,
                horizontalSeek = this[K.gSeek] ?: d.gestures.horizontalSeek,
                doubleTapSeek = this[K.gDouble] ?: d.gestures.doubleTapSeek,
                pinchZoom = this[K.gPinch] ?: d.gestures.pinchZoom,
                doubleTapSeekSeconds = (this[K.gDoubleSec] ?: d.gestures.doubleTapSeekSeconds).coerceIn(5, 60),
            ),
            privateHistory = this[K.privateHistory] ?: d.privateHistory,
        )
    }

    private fun androidx.datastore.preferences.core.MutablePreferences.write(s: AppSettings) {
        this[K.theme] = s.themeMode.name
        this[K.dynamic] = s.dynamicColor
        this[K.grid] = s.gridLayout
        this[K.sortField] = s.sort.field.name
        this[K.sortDir] = s.sort.direction.name
        this[K.decoder] = s.decoderMode.name
        this[K.resume] = s.resumePlayback
        this[K.speed] = s.defaultSpeed
        this[K.bgAudio] = s.backgroundAudio
        this[K.autoPip] = s.autoPip
        this[K.keepOn] = s.keepScreenOn
        this[K.autoSubs] = s.autoLoadSubtitles
        this[K.subSize] = s.subtitleStyle.sizePercent
        this[K.subColor] = s.subtitleStyle.colorArgb
        this[K.subBold] = s.subtitleStyle.bold
        this[K.subMargin] = s.subtitleStyle.bottomMarginPercent
        this[K.gBright] = s.gestures.brightness
        this[K.gVol] = s.gestures.volume
        this[K.gSeek] = s.gestures.horizontalSeek
        this[K.gDouble] = s.gestures.doubleTapSeek
        this[K.gPinch] = s.gestures.pinchZoom
        this[K.gDoubleSec] = s.gestures.doubleTapSeekSeconds
        this[K.privateHistory] = s.privateHistory
    }

    override val settings: Flow<AppSettings> = store.data.map { it.toSettings() }

    override val current: StateFlow<AppSettings> =
        settings.stateIn(scope, SharingStarted.Eagerly, AppSettings())

    override suspend fun update(transform: (AppSettings) -> AppSettings) {
        store.edit { prefs -> prefs.write(transform(prefs.toSettings())) }
    }
}
