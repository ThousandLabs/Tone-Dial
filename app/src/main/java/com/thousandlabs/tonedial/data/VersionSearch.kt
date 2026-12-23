package com.thousandlabs.tonedial.data

import org.json.JSONObject
import java.net.URLEncoder

enum class VersionKind(val label: String) {
    ORIGINAL("Original"),
    LIVE("Live"),
    REMIX("Remix"),
    ACOUSTIC("Acoustique"),
    INSTRUMENTAL("Instrumental"),
    SPEED("Accélérée ou ralentie"),
    COVER("Autre interprète"),
}

data class SongVersion(
    val title: String,
    val artist: String,
    val album: String,
    val durationMs: Long,
    val cover: String?,
    val link: String?,
    val kind: VersionKind,
)

/** Toutes les versions connues d'une chanson (catalogue Deezer). Rien n'est téléchargé : on les écoute dans YouTube, Spotify ou Deezer. */
object VersionSearch {

    /** Recherche de départ pour un titre du téléphone. */
    data class Query(val text: String, val title: String? = null, val artist: String? = null)

    suspend fun queryFor(song: Song): Query {
        // « One Piece Opening 25 » : on cherche la vraie chanson, pas le nom du fichier
        val id = if (Covers.looksAnime(song)) runCatching { CoverSearch.identify(song) }.getOrNull() else null
        val key = TagCleaner.searchKey(song)
        val title = id?.title ?: key.title
        val artist = id?.artist?.takeIf { it.isNotBlank() } ?: key.artist ?: song.artist.takeUnless { TagCleaner.isUnknown(it) }
        val words = CoverSearch.searchWords(title).joinToString(" ").ifBlank { title }
        return Query(listOfNotNull(artist, words).joinToString(" "), words, artist)
    }

    /** Résultats, ou null si la connexion a échoué. */
    suspend fun search(q: Query): List<SongVersion>? {
        val first = fetch(q.text, q.artist) ?: return null
        // le titre seul fait apparaître les reprises par d'autres artistes
        val more = if (q.title != null && q.artist != null) {
            val ref = CoverSearch.norm(q.title).split(' ').filter { it.isNotBlank() }
            fetch(q.title, q.artist).orEmpty().filter { v -> CoverSearch.norm(v.title).split(' ').containsAll(ref) }
        } else emptyList()
        return (first + more).distinctBy { listOf(it.title.lowercase(), it.artist.lowercase(), it.durationMs / 2000) }
    }

    private suspend fun fetch(text: String, artist: String?): List<SongVersion>? {
        val body = CoverSearch.fetchJson("https://api.deezer.com/search?limit=50&q=" + URLEncoder.encode(text, "UTF-8")) ?: return null
        val o = runCatching { JSONObject(body) }.getOrNull() ?: return null
        val data = o.optJSONArray("data") ?: return null
        return (0 until data.length()).mapNotNull { i ->
            val r = data.optJSONObject(i) ?: return@mapNotNull null
            val title = r.optString("title").ifBlank { return@mapNotNull null }
            val who = r.optJSONObject("artist")?.optString("name").orEmpty()
            val album = r.optJSONObject("album")
            val albumTitle = album?.optString("title").orEmpty()
            SongVersion(
                title, who, albumTitle, r.optLong("duration") * 1000L,
                album?.optString("cover_medium")?.takeIf { it.startsWith("https://") },
                r.optString("link").takeIf { it.startsWith("https://") },
                classify(title, albumTitle, who, artist),
            )
        }
    }

    private fun has(text: String, words: String) = Regex("\\b(?:$words)\\b", RegexOption.IGNORE_CASE).containsMatchIn(text)

    fun classify(title: String, album: String, artist: String, reference: String?): VersionKind {
        // la mention de version suit le titre : « (Live at…) », « - Remix ». Un titre comme « Live Forever » n'est pas un live.
        val tail = Regex("""[(\[]([^)\]]*)[)\]]|\s[-–—]\s(.+)$""").findAll(title).joinToString(" ") { it.value }
        return when {
            has(tail, "instrumental|karaok[eé]|playback|backing track") || has(album, "karaok[eé]") -> VersionKind.INSTRUMENTAL
            has(tail, "sped up|speed up|slowed|reverb|nightcore|accélérée?|ralentie?") -> VersionKind.SPEED
            has(tail, "live|en concert|unplugged") || has(album, "live (?:at|in|from|à|au)|unplugged|en concert") -> VersionKind.LIVE
            has(tail, "remix|mix|edit|rework|bootleg|vip") && !has(tail, "radio edit|original mix") -> VersionKind.REMIX
            has(tail, "acoustic|acoustique|piano|stripped|orchestral") -> VersionKind.ACOUSTIC
            reference != null && !sameArtist(artist, reference) -> VersionKind.COVER
            else -> VersionKind.ORIGINAL
        }
    }

    private fun sameArtist(a: String, b: String): Boolean {
        val x = CoverSearch.norm(a)
        val y = CoverSearch.norm(b)
        // écritures non latines : la comparaison n'a pas de sens, on ne tranche pas
        if (x.isBlank() || y.isBlank()) return true
        return " $x ".contains(" $y ") || " $y ".contains(" $x ")
    }
}
