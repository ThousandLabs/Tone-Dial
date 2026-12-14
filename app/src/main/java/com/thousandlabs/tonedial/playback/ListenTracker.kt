package com.thousandlabs.tonedial.playback

import android.os.SystemClock
import com.thousandlabs.tonedial.data.ListenStats
import com.thousandlabs.tonedial.data.UserStore

/**
 * Comptage précis des écoutes, sur le lecteur principal :
 * - le temps d'écoute est le temps réellement passé à jouer (horloge du téléphone), sans les pauses,
 *   le chargement ni les avances rapides, et il est toujours attribué au bon titre, même au moment
 *   où l'on passe au suivant ;
 * - une écoute ne compte qu'une fois le titre réellement écouté : 30 secondes, ou la moitié du titre
 *   s'il dure moins d'une minute. Passer des titres en rafale ne compte plus rien ;
 * - un même passage ne compte qu'une fois (une répétition du titre compte à nouveau) ;
 * - tout est enregistré dès qu'une écoute est comptée, à chaque pause et à l'arrêt du service.
 */
class ListenTracker {
    private var currentId: Long? = null
    private var durationMs = 0L
    private var playedMs = 0L
    private var counted = false
    private var playingSince = 0L

    /** Seuil d'une écoute pour un titre de cette durée. */
    private fun threshold(): Long = if (durationMs in 1 until 60_000L) (durationMs / 2).coerceAtLeast(5_000L) else 30_000L

    /** Ajoute le temps écoulé depuis le dernier relevé au titre en cours. */
    fun flush(save: Boolean = false) {
        val id = currentId
        val since = playingSince
        if (id != null && since > 0) {
            val now = SystemClock.elapsedRealtime()
            // au plus 60 s d'un coup : un relevé manqué (téléphone en veille profonde) ne gonfle jamais les chiffres
            val elapsed = (now - since).coerceIn(0L, 60_000L)
            playingSince = now
            if (elapsed > 0) {
                ListenStats.addListening(id, elapsed)
                playedMs += elapsed
                if (!counted && playedMs >= threshold()) {
                    counted = true
                    UserStore.recordPlay(id)
                }
            }
        }
        if (save) ListenStats.save()
    }

    /** Nouveau titre (ou répétition du même) : le précédent garde son temps, le compteur repart. */
    fun onNewItem(id: Long?, duration: Long, playing: Boolean) {
        flush()
        currentId = id
        durationMs = duration.coerceAtLeast(0L)
        playedMs = 0L
        counted = false
        playingSince = if (playing && id != null) SystemClock.elapsedRealtime() else 0L
        if (id != null && playing) UserStore.markStarted(id)
    }

    /** La durée n'est souvent connue qu'une fois le fichier chargé. */
    fun onDuration(duration: Long) {
        if (duration > 0) durationMs = duration
    }

    fun onPlayingChanged(id: Long?, playing: Boolean) {
        if (id != currentId) {
            // titre chargé sans transition (reprise au lancement) : on le prend en compte ici
            flush()
            currentId = id; playedMs = 0L; counted = false; durationMs = 0L
        }
        flush(save = !playing)
        playingSince = if (playing && id != null) SystemClock.elapsedRealtime() else 0L
        if (playing && id != null && playedMs == 0L) UserStore.markStarted(id)
    }

    /** Relevé régulier pendant la lecture. */
    fun tick() = flush()

    fun stop() {
        flush(save = true)
        playingSince = 0L
    }
}
