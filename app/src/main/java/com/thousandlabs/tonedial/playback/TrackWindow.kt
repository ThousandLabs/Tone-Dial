package com.thousandlabs.tonedial.playback

import android.os.Handler
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import com.thousandlabs.tonedial.data.TrackPrefs
import com.thousandlabs.tonedial.data.formatDuration
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Passage répété en boucle (A-B) dans le titre en cours. Oublié quand le titre change. */
object AbLoop {
    data class State(val songId: Long, val a: Long, val b: Long? = null)

    private val _state = MutableStateFlow<State?>(null)
    val state: StateFlow<State?> = _state.asStateFlow()

    /** Un appui pose A, le suivant pose B (la boucle démarre), le troisième arrête. */
    fun press(songId: Long, position: Long, duration: Long) {
        val s = _state.value?.takeIf { it.songId == songId }
        _state.value = when {
            s == null -> State(songId, position)
            s.b == null -> {
                // la fin du passage reste un peu avant celle du fichier, sinon le titre suivant démarrerait
                val limit = if (duration > 0) duration - 500 else Long.MAX_VALUE
                val from = minOf(s.a, position)
                val to = maxOf(s.a, position).coerceAtMost(limit)
                if (to - from < 1000) s
                else {
                    // la boucle démarre tout de suite, depuis A
                    PlaybackService.instance?.player?.seekTo(from)
                    s.copy(a = from, b = to)
                }
            }
            else -> null
        }
        PlaybackService.instance?.applyTrackWindow()
    }

    fun clear() {
        _state.value = null
    }
}

/**
 * Surveille la position du titre en cours : début et fin choisis pour ce titre,
 * passage répété, et reprise des titres longs là où ils s'étaient arrêtés.
 */
class TrackWindow(
    private val player: ExoPlayer,
    private val handler: Handler,
    private val onRestart: () -> Unit,
    private val onResumed: (String) -> Unit,
) {
    companion object {
        /** Position à laquelle ce titre commence. */
        fun startOf(id: Long): Long = maxOf(TrackPrefs.trim(id)?.start ?: 0L, TrackPrefs.resumeAt(id))

        /** Vrai si le titre ne se joue pas d'un bout à l'autre : pas de fondu enchaîné dans ce cas. */
        fun isCustom(id: Long?): Boolean =
            id != null && (startOf(id) > 0L || (TrackPrefs.trim(id)?.end ?: 0L) > 0L || AbLoop.state.value?.let { it.songId == id && it.b != null } == true)
    }

    private var last = 0L
    private var running = false

    private val id: Long? get() = player.currentMediaItem?.mediaId?.toLongOrNull()

    private val tick = object : Runnable {
        override fun run() {
            if (!running) return
            step()
            if (running) handler.postDelayed(this, 150)
        }
    }

    fun onTransition(reason: Int) {
        val song = id
        if (AbLoop.state.value?.songId != song) AbLoop.clear()
        if (song != null) {
            val trimStart = TrackPrefs.trim(song)?.start ?: 0L
            val resume = if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT) 0L else TrackPrefs.resumeAt(song)
            val pos = player.currentPosition
            if (resume > trimStart && pos < 1000) {
                player.seekTo(resume)
                onResumed("Reprise à ${formatDuration(resume)}")
            } else if (pos < trimStart) {
                player.seekTo(trimStart)
            }
        }
        refresh()
    }

    /** Retour au tout début du même titre (bouton Précédent) : on repart du début choisi. */
    fun onSeek(sameItem: Boolean, position: Long) {
        last = position
        if (!sameItem || position != 0L) return
        val start = TrackPrefs.trim(id)?.start ?: 0L
        if (start > 0L) player.seekTo(start)
    }

    fun refresh() {
        val song = id
        val needed = player.isPlaying && song != null &&
            ((TrackPrefs.trim(song)?.end ?: 0L) > 0L || AbLoop.state.value?.b != null)
        if (needed && !running) {
            running = true
            last = player.currentPosition
            handler.post(tick)
        } else if (!needed) stop()
    }

    private fun step() {
        val pos = player.currentPosition
        val before = last
        last = pos
        val song = id ?: return
        val loop = AbLoop.state.value?.takeIf { it.songId == song }
        val b = loop?.b
        if (loop != null && b != null) {
            if (before < b && pos >= b) player.seekTo(loop.a)
            return
        }
        val trim = TrackPrefs.trim(song) ?: return
        // seulement quand la lecture franchit la fin : on peut toujours aller écouter la suite à la main
        if (trim.end <= 0L || before >= trim.end || pos < trim.end) return
        when {
            SleepTimer.state.value.endOfTrack -> {
                player.pause()
                SleepTimer.cancel()
            }
            player.repeatMode == Player.REPEAT_MODE_ONE -> {
                player.seekTo(trim.start.coerceAtLeast(1L))
                onRestart()
            }
            player.hasNextMediaItem() -> player.seekToNextMediaItem()
            player.duration != C.TIME_UNSET -> player.seekTo(player.duration)
        }
    }

    fun stop() {
        running = false
        handler.removeCallbacks(tick)
    }
}
