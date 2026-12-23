package com.thousandlabs.tonedial.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject

enum class SmartSort(val label: String) {
    TITLE("Titre (A → Z)"),
    ADDED("Ajoutés récemment"),
    MOST_PLAYED("Les plus écoutés"),
    LEAST_PLAYED("Les moins écoutés"),
    DURATION("Durée"),
    RANDOM("Au hasard, change chaque jour"),
}

/** Playlist qui se remplit toute seule à partir de critères. Une valeur vide ou à 0 est ignorée. */
data class SmartPlaylist(
    val id: Long,
    val name: String,
    /** Mots cherchés dans le titre, l'artiste ou l'album ; des virgules séparent plusieurs choix. */
    val text: String = "",
    val folder: String = "",
    val favoritesOnly: Boolean = false,
    val addedDays: Int = 0,
    val notPlayedDays: Int = 0,
    val minPlays: Int = 0,
    val neverPlayed: Boolean = false,
    val minMinutes: Int = 0,
    val maxMinutes: Int = 0,
    val sort: SmartSort = SmartSort.TITLE,
    val limit: Int = 0,
) {
    /** Résumé lisible des critères. */
    fun describe(): String {
        val l = ArrayList<String>()
        if (text.isNotBlank()) l += "contient « ${text.trim()} »"
        if (folder.isNotBlank()) l += "dossier ${folder.substringAfterLast('/')}"
        if (favoritesOnly) l += "favoris"
        if (addedDays > 0) l += "ajoutés depuis $addedDays jours"
        if (neverPlayed) l += "jamais écoutés" else if (minPlays > 0) l += "$minPlays écoutes ou plus"
        if (notPlayedDays > 0) l += "pas écoutés depuis $notPlayedDays jours"
        if (minMinutes > 0) l += "$minMinutes min ou plus"
        if (maxMinutes > 0) l += "$maxMinutes min ou moins"
        return if (l.isEmpty()) "Tous les titres" else l.joinToString(", ").replaceFirstChar { it.uppercase() }
    }
}

/** Ce que le filtre doit savoir de l'utilisateur, passé en paramètre pour rester testable. */
class SmartContext(
    val favorites: Set<Long>,
    val plays: Map<Long, Int>,
    val lastPlayed: Map<Long, Long>,
    val now: Long,
    val fold: (String) -> String,
)

fun smartFilter(p: SmartPlaylist, songs: List<Song>, c: SmartContext): List<Song> {
    val day = 86_400_000L
    val choices = p.text.split(',').map { part -> c.fold(part).split(' ').filter { it.isNotBlank() } }.filter { it.isNotEmpty() }
    val found = songs.filter { s ->
        if (p.favoritesOnly && s.id !in c.favorites) return@filter false
        if (p.folder.isNotBlank() && s.folderPath != p.folder && !s.folderPath.startsWith(p.folder + "/")) return@filter false
        // dateAdded est en secondes dans la bibliothèque d'Android
        if (p.addedDays > 0 && s.dateAdded * 1000L < c.now - p.addedDays * day) return@filter false
        val plays = c.plays[s.id] ?: 0
        if (p.neverPlayed && plays > 0) return@filter false
        if (!p.neverPlayed && plays < p.minPlays) return@filter false
        if (p.notPlayedDays > 0 && (c.lastPlayed[s.id] ?: 0L) >= c.now - p.notPlayedDays * day) return@filter false
        if (p.minMinutes > 0 && s.duration < p.minMinutes * 60_000L) return@filter false
        if (p.maxMinutes > 0 && s.duration > p.maxMinutes * 60_000L) return@filter false
        if (choices.isNotEmpty()) {
            val hay = c.fold(s.title + " " + s.artist + " " + s.album)
            if (choices.none { words -> words.all { it in hay } }) return@filter false
        }
        true
    }
    val byTitle = compareBy<Song> { c.fold(it.title) }
    val sorted = when (p.sort) {
        SmartSort.TITLE -> found.sortedWith(byTitle)
        SmartSort.ADDED -> found.sortedByDescending { it.dateAdded }
        SmartSort.MOST_PLAYED -> found.sortedWith(compareByDescending<Song> { c.plays[it.id] ?: 0 }.then(byTitle))
        SmartSort.LEAST_PLAYED -> found.sortedWith(compareBy<Song> { c.plays[it.id] ?: 0 }.then(byTitle))
        SmartSort.DURATION -> found.sortedByDescending { it.duration }
        SmartSort.RANDOM -> found.sortedBy { it.id }.shuffled(kotlin.random.Random(c.now / day + p.id))
    }
    return if (p.limit > 0) sorted.take(p.limit) else sorted
}

object SmartPlaylists {
    private const val KEY = "smart_playlists"
    private val _list by lazy { MutableStateFlow(fromJson(runCatching { JSONArray(UserStore.getString(KEY) ?: "[]") }.getOrDefault(JSONArray()))) }
    val list: StateFlow<List<SmartPlaylist>> get() = _list.asStateFlow()

    fun save(p: SmartPlaylist) {
        val l = _list.value
        replace(if (l.any { it.id == p.id }) l.map { if (it.id == p.id) p else it } else l + p)
    }

    fun delete(id: Long) = replace(_list.value.filterNot { it.id == id })

    private fun replace(l: List<SmartPlaylist>) {
        _list.value = l
        UserStore.putString(KEY, toJson(l).toString())
    }

    /** Restauration : une playlist du même nom est déjà là, on garde celle du téléphone. */
    fun merge(arr: JSONArray) {
        val l = _list.value.toMutableList()
        fromJson(arr).forEachIndexed { i, p ->
            if (l.none { it.name.equals(p.name, ignoreCase = true) }) l += p.copy(id = System.currentTimeMillis() + i)
        }
        replace(l)
    }

    fun toJson(l: List<SmartPlaylist> = _list.value): JSONArray = JSONArray().apply {
        l.forEach { p ->
            put(
                JSONObject().put("id", p.id).put("name", p.name).put("text", p.text).put("folder", p.folder)
                    .put("fav", p.favoritesOnly).put("added", p.addedDays).put("notPlayed", p.notPlayedDays)
                    .put("minPlays", p.minPlays).put("never", p.neverPlayed).put("minMin", p.minMinutes)
                    .put("maxMin", p.maxMinutes).put("sort", p.sort.name).put("limit", p.limit)
            )
        }
    }

    private fun fromJson(a: JSONArray): List<SmartPlaylist> = (0 until a.length()).mapNotNull { i ->
        val o = a.optJSONObject(i) ?: return@mapNotNull null
        SmartPlaylist(
            o.optLong("id"), o.optString("name"), o.optString("text"), o.optString("folder"), o.optBoolean("fav"),
            o.optInt("added"), o.optInt("notPlayed"), o.optInt("minPlays"), o.optBoolean("never"),
            o.optInt("minMin"), o.optInt("maxMin"),
            runCatching { SmartSort.valueOf(o.optString("sort")) }.getOrDefault(SmartSort.TITLE), o.optInt("limit"),
        )
    }
}
