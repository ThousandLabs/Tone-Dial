package com.thousandlabs.tonedial.data

import kotlin.math.max
import kotlin.math.min

/**
 * Rythme des mots d'une ligne de paroles, quand la source ne donne que l'heure de la ligne.
 *
 * Plutôt que d'allumer les lettres à vitesse constante, on répartit la durée chantée de la ligne
 * selon le nombre de syllabes de chaque mot : « I » dure moins longtemps que « tomorrow ».
 * Les mots suivis d'une virgule ou d'un point reçoivent un peu de temps en plus (respiration).
 * Ce n'est qu'une estimation : un .lrc enrichi (heure de chaque mot) reste toujours prioritaire.
 */
object LyricsWords {

    private const val MS_PER_SYLLABLE = 260L
    private const val MIN_LINE_MS = 400L

    private const val VOWELS = "aeiouyàáâãäåæèéêëìíîïòóôõöøœùúûüÿ"

    private fun isKana(c: Char) = c in '぀'..'ヿ' || c in '一'..'鿿' || c in 'ｦ'..'ﾟ'

    /** Nombre de syllabes d'un mot (groupes de voyelles ; un signe japonais compte pour une syllabe). */
    fun syllables(word: String): Int {
        var count = 0
        var inVowel = false
        for (ch in word) {
            when {
                isKana(ch) -> { count++; inVowel = false }
                ch.lowercaseChar() in VOWELS -> { if (!inVowel) count++; inVowel = true }
                else -> inVowel = false
            }
        }
        // chiffres et sigles sans voyelle (« 4», « DJ ») : une syllabe au moins
        return max(1, count)
    }

    /** Durée de chant estimée d'une ligne dont l'heure de début précède la suivante de `gapMs`. */
    fun sungDurationMs(text: String, gapMs: Long): Long {
        val syl = text.split(' ').filter { it.isNotBlank() }.sumOf { syllables(it) }
        val gap = max(gapMs, MIN_LINE_MS)
        // on évite d'étaler la ligne sur une longue pause instrumentale
        val upper = (gap * 0.92).toLong()
        val lower = (gap * 0.55).toLong()
        return min(upper, max(lower, syl * MS_PER_SYLLABLE))
    }

    private fun pauseWeight(word: String): Double {
        val last = word.trimEnd('"', '\'', ')', ']', '»').lastOrNull() ?: return 0.0
        return when (last) {
            '.', '!', '?', '…', '。', '！', '？' -> 1.0
            ',', ';', ':', '、', '，', '—', '–' -> 0.5
            else -> 0.0
        }
    }

    /**
     * Heure estimée de début de chaque mot, au format de [LyricLine.wordTimes] :
     * (temps en ms, position du mot dans le texte). `endMs` est la fin estimée du chant de la ligne.
     */
    fun estimate(text: String, startMs: Long, endMs: Long): List<Pair<Long, Int>> {
        val starts = ArrayList<Int>()
        val weights = ArrayList<Double>()
        var i = 0
        while (i < text.length) {
            if (text[i].isWhitespace()) { i++; continue }
            val from = i
            while (i < text.length && !text[i].isWhitespace()) i++
            val word = text.substring(from, i)
            starts += from
            weights += syllables(word) + pauseWeight(word)
        }
        if (starts.isEmpty()) return emptyList()
        val total = weights.sum()
        val span = max(endMs - startMs, 1L)
        val result = ArrayList<Pair<Long, Int>>(starts.size)
        var acc = 0.0
        for (k in starts.indices) {
            result += (startMs + (span * acc / total).toLong()) to starts[k]
            acc += weights[k]
        }
        return result
    }
}
