package com.thousandlabs.tonedial.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject

/**
 * Réglages de lecture propres à chaque titre, gardés sur le téléphone (les fichiers ne changent pas) :
 * • début et fin de lecture, pour sauter l'intro d'un clip ou couper une fin trop longue ;
 * • position de reprise des titres longs (podcasts, cours, mix).
 */
object TrackPrefs {

    /** Heures en millisecondes ; 0 = début ou fin du fichier. */
    data class Trim(val start: Long = 0L, val end: Long = 0L) {
        val isEmpty: Boolean get() = start <= 0L && end <= 0L
    }

    private const val KEY_TRIMS = "track_trims"
    private const val KEY_RESUME = "track_resume"
    private const val MAX_RESUME = 100
    /** Durée à partir de laquelle un titre est « long ». */
    const val LONG_MS = 15 * 60_000L

    private val _trims by lazy { MutableStateFlow(readTrims()) }
    val trims: StateFlow<Map<Long, Trim>> get() = _trims.asStateFlow()

    fun trim(id: Long?): Trim? = id?.let { _trims.value[it] }

    fun setTrim(id: Long, trim: Trim?) {
        replaceTrims(if (trim == null || trim.isEmpty) _trims.value - id else _trims.value + (id to trim))
    }

    fun replaceTrims(map: Map<Long, Trim>) {
        _trims.value = map
        val o = JSONObject()
        map.forEach { (id, t) -> o.put(id.toString(), JSONObject().put("s", t.start).put("e", t.end)) }
        UserStore.putString(KEY_TRIMS, o.toString())
    }

    private fun readTrims(): Map<Long, Trim> = runCatching {
        val o = JSONObject(UserStore.getString(KEY_TRIMS) ?: "{}")
        o.keys().asSequence().associate { k -> k.toLong() to o.getJSONObject(k).let { Trim(it.optLong("s"), it.optLong("e")) } }
    }.getOrDefault(emptyMap())

    // ---------- Reprise des titres longs ----------
    private val resume: LinkedHashMap<Long, Long> by lazy {
        val m = LinkedHashMap<Long, Long>()
        UserStore.getString(KEY_RESUME)?.split(';')?.forEach { e ->
            val id = e.substringBefore(':').toLongOrNull()
            val pos = e.substringAfter(':', "").toLongOrNull()
            if (id != null && pos != null) m[id] = pos
        }
        m
    }

    fun resumeAt(id: Long): Long = if (Features.resumeLong.on) resume[id] ?: 0L else 0L

    /** Relevé régulier : seuls les titres longs, commencés et pas encore finis, sont mémorisés. */
    fun saveResume(id: Long, position: Long, duration: Long) {
        if (duration < LONG_MS || !Features.resumeLong.on) return
        // la fin choisie à la main compte comme la fin du titre
        val end = trim(id)?.end?.takeIf { it > 0 } ?: duration
        val keep = position > 30_000L && position < end - 30_000L
        val before = resume.remove(id)
        if (keep) resume[id] = position
        if (!keep && before == null) return
        while (resume.size > MAX_RESUME) resume.remove(resume.keys.first())
        UserStore.putString(KEY_RESUME, resume.entries.joinToString(";") { "${it.key}:${it.value}" })
    }
}
