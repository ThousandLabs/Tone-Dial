package com.thousandlabs.tonedial.data

import java.net.URLDecoder

/** Playlists au format .m3u / .m3u8, lisibles par les autres lecteurs de musique. */
object M3u {

    data class Entry(val path: String, val label: String?)

    fun build(songs: List<Song>): String = buildString {
        append("#EXTM3U\n")
        songs.forEach { s ->
            val name = if (TagCleaner.isUnknown(s.artist)) s.title else "${s.artist} - ${s.title}"
            append("#EXTINF:").append(s.duration / 1000).append(',').append(name.replace('\n', ' ')).append('\n')
            append(s.path).append('\n')
        }
    }

    /** UTF-8, ou l'ancien encodage de Windows pour les vieux fichiers .m3u. */
    fun decode(bytes: ByteArray): String {
        val utf = bytes.toString(Charsets.UTF_8)
        return (if ('\uFFFD' in utf) bytes.toString(charset("windows-1252")) else utf).removePrefix("\uFEFF")
    }

    fun parse(text: String): List<Entry> {
        val out = ArrayList<Entry>()
        var label: String? = null
        text.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.forEach { line ->
            when {
                line.startsWith("#EXTINF", ignoreCase = true) -> label = line.substringAfter(',', "").trim().ifBlank { null }
                line.startsWith("#") -> {}
                else -> {
                    var p = line
                    if (p.startsWith("file://", ignoreCase = true)) {
                        // « + » est un vrai plus dans une adresse de fichier
                        p = runCatching { URLDecoder.decode(p.substring(7).replace("+", "%2B"), "UTF-8") }.getOrDefault(p.substring(7))
                    }
                    out += Entry(p.replace('\\', '/'), label)
                    label = null
                }
            }
        }
        return out
    }

    /** Titres du téléphone correspondant au fichier : même emplacement, sinon même nom de fichier, sinon même libellé. */
    fun match(entries: List<Entry>, library: List<Song>): List<Song> {
        val byPath = library.associateBy { it.path.lowercase() }
        val byFile = library.groupBy { it.path.substringAfterLast('/').lowercase() }
        val byLabel = library.groupBy { "${it.artist} - ${it.title}".lowercase() }
        val byTitle = library.groupBy { it.title.lowercase() }
        return entries.mapNotNull { e ->
            val label = e.label?.lowercase()
            byPath[e.path.lowercase()]
                ?: byFile[e.path.substringAfterLast('/').lowercase()]?.let { l ->
                    // plusieurs fichiers du même nom : celui dont le dossier correspond
                    val dir = e.path.substringBeforeLast('/', "").substringAfterLast('/').lowercase()
                    l.firstOrNull { it.folderPath.substringAfterLast('/').lowercase() == dir } ?: l.first()
                }
                ?: label?.let { byLabel[it]?.first() ?: byTitle[it]?.first() }
        }.distinctBy { it.id }
    }
}
