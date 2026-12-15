package org.itubeopen.app.data.prefs

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class VideoQuality(val label: String, val maxHeight: Int) {
    SD_144("144p", 144),
    SD_240("240p", 240),
    SD_360("360p", 360),
    SD_480("480p", 480),
    HD_720("720p", 720),
    FHD_1080("1080p", 1080);

    companion object {
        fun fromLabel(label: String?): VideoQuality =
            entries.firstOrNull { it.label == label } ?: SD_360
    }
}

data class SettingsState(
    val cacheModeEnabled: Boolean = true,
    val preferredQuality: VideoQuality = VideoQuality.SD_360,
    val autoplayEnabled: Boolean = true,
    val lockscreenControlsEnabled: Boolean = true,
    val orientationLocked: Boolean = false,
    val maxCacheSizeMb: Long = 2048L,
    val bassLevel: Float = 0f,
    val trebleLevel: Float = 0f
)

class ITubeSettings(context: Context) {
    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences("itube_open_prefs", Context.MODE_PRIVATE)

    private val _state = MutableStateFlow(load())
    val state: StateFlow<SettingsState> = _state.asStateFlow()

    private fun load(): SettingsState = SettingsState(
        cacheModeEnabled = prefs.getBoolean(KEY_CACHE_MODE, true),
        preferredQuality = VideoQuality.fromLabel(prefs.getString(KEY_QUALITY, "360p")),
        autoplayEnabled = prefs.getBoolean(KEY_AUTOPLAY, true),
        lockscreenControlsEnabled = prefs.getBoolean(KEY_LOCKSCREEN, true),
        orientationLocked = prefs.getBoolean(KEY_ORIENTATION_LOCK, false),
        maxCacheSizeMb = prefs.getLong(KEY_MAX_CACHE_MB, 2048L),
        bassLevel = prefs.getFloat(KEY_BASS, 0f),
        trebleLevel = prefs.getFloat(KEY_TREBLE, 0f)
    )

    fun setCacheModeEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_CACHE_MODE, enabled).apply()
        _state.value = _state.value.copy(cacheModeEnabled = enabled)
    }

    fun setPreferredQuality(quality: VideoQuality) {
        prefs.edit().putString(KEY_QUALITY, quality.label).apply()
        _state.value = _state.value.copy(preferredQuality = quality)
    }

    fun setAutoplayEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_AUTOPLAY, enabled).apply()
        _state.value = _state.value.copy(autoplayEnabled = enabled)
    }

    fun setLockscreenControlsEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_LOCKSCREEN, enabled).apply()
        _state.value = _state.value.copy(lockscreenControlsEnabled = enabled)
    }

    fun setOrientationLocked(locked: Boolean) {
        prefs.edit().putBoolean(KEY_ORIENTATION_LOCK, locked).apply()
        _state.value = _state.value.copy(orientationLocked = locked)
    }

    fun setEqualizer(bass: Float, treble: Float) {
        prefs.edit()
            .putFloat(KEY_BASS, bass.coerceIn(0f, 1f))
            .putFloat(KEY_TREBLE, treble.coerceIn(0f, 1f))
            .apply()
        _state.value = _state.value.copy(
            bassLevel = bass.coerceIn(0f, 1f),
            trebleLevel = treble.coerceIn(0f, 1f)
        )
    }

    companion object {
        private const val KEY_CACHE_MODE = "cache_mode"
        private const val KEY_QUALITY = "video_quality"
        private const val KEY_AUTOPLAY = "autoplay"
        private const val KEY_LOCKSCREEN = "lockscreen_controls"
        private const val KEY_ORIENTATION_LOCK = "orientation_lock"
        private const val KEY_MAX_CACHE_MB = "max_cache_mb"
        private const val KEY_BASS = "eq_bass"
        private const val KEY_TREBLE = "eq_treble"
    }
}
