package org.itubeopen.app.playback

import android.media.audiofx.BassBoost
import android.media.audiofx.Equalizer
import androidx.media3.common.C
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class EffectsCapabilities(
    val bassBoostSupported: Boolean = false,
    val equalizerSupported: Boolean = false
)

/**
 * Safely manages Android BassBoost & Equalizer AudioEffects bound to ExoPlayer's audioSessionId.
 * Never attaches to session 0; gracefully degrades on emulators or devices without AudioEffect support.
 */
class AudioEffectsController {
    private var currentSessionId: Int = C.AUDIO_SESSION_ID_UNSET
    private var bassBoost: BassBoost? = null
    private var equalizer: Equalizer? = null

    private var lastBass: Float = 0f
    private var lastTreble: Float = 0f

    private val _capabilities = MutableStateFlow(EffectsCapabilities())
    val capabilities: StateFlow<EffectsCapabilities> = _capabilities.asStateFlow()

    fun attachToSession(audioSessionId: Int) {
        if (audioSessionId == C.AUDIO_SESSION_ID_UNSET || audioSessionId <= 0) return
        if (audioSessionId == currentSessionId && (bassBoost != null || equalizer != null)) return

        release()
        currentSessionId = audioSessionId

        bassBoost = runCatching {
            BassBoost(0, audioSessionId).apply {
                enabled = true
            }
        }.getOrNull()

        equalizer = runCatching {
            Equalizer(0, audioSessionId).apply {
                enabled = true
            }
        }.getOrNull()

        _capabilities.value = EffectsCapabilities(
            bassBoostSupported = bassBoost?.strengthSupported == true,
            equalizerSupported = (equalizer?.numberOfBands ?: 0) > 0
        )

        applyLevels(lastBass, lastTreble)
    }

    fun applyLevels(bassFraction: Float, trebleFraction: Float) {
        lastBass = bassFraction.coerceIn(0f, 1f)
        lastTreble = trebleFraction.coerceIn(0f, 1f)

        bassBoost?.let { bb ->
            runCatching {
                if (bb.strengthSupported && bb.hasControl()) {
                    val strength = (lastBass * 1000f).toInt().coerceIn(0, 1000).toShort()
                    bb.setStrength(strength)
                }
            }
        }

        equalizer?.let { eq ->
            runCatching {
                if (!eq.hasControl()) return@runCatching
                val bands = eq.numberOfBands.toInt()
                if (bands <= 0) return@runCatching
                val range = eq.bandLevelRange
                val minLevel = range[0].toInt()
                val maxLevel = range[1].toInt()
                val zeroLevel = 0.coerceIn(minLevel, maxLevel)

                // Map Bass to lowest band and Treble to highest band
                val bassLevel = (zeroLevel + ((maxLevel - zeroLevel) * lastBass)).toInt()
                    .coerceIn(minLevel, maxLevel).toShort()
                val trebleLevel = (zeroLevel + ((maxLevel - zeroLevel) * lastTreble)).toInt()
                    .coerceIn(minLevel, maxLevel).toShort()

                eq.setBandLevel(0.toShort(), bassLevel)
                if (bands > 1) {
                    eq.setBandLevel((bands - 1).toShort(), trebleLevel)
                }
            }
        }
    }

    fun release() {
        runCatching { bassBoost?.release() }
        runCatching { equalizer?.release() }
        bassBoost = null
        equalizer = null
        currentSessionId = C.AUDIO_SESSION_ID_UNSET
    }
}
