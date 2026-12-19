package com.thousandlabs.tonedial.licence

import android.content.Context
import android.os.Build
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.time.Instant
import java.time.ZoneOffset
import kotlin.concurrent.thread

/**
 * Suivi des licences, comme dans les autres applis Thousand Labs : une fois par jour d'ouverture
 * (et au début de l'essai, à l'activation), envoie le modèle du téléphone, l'état de la licence et
 * le code appareil TD-… à la feuille de statistiques. Jamais de musique, de titre, de playlist ni de nom.
 * Hors ligne, les signaux attendent la prochaine ouverture avec Internet.
 */
object Suivi {
    private const val ADRESSE = "https://script.google.com/macros/s/AKfycbzcejzdzXU6rjj0xL6upMCOKbj-ovVBOB70d6h4G7nX_fvtjRR468FWjTzAu4uH9tcjCA/exec"
    private const val JOUR = 86_400_000L

    fun signaler(c: Context) {
        val app = c.applicationContext
        thread(name = "suivi") { runCatching { preparer(app); envoyer(app) } }
    }

    private fun prefs(c: Context) = c.getSharedPreferences("td_suivi", Context.MODE_PRIVATE)

    private fun statut(c: Context) = when (Licence.state(c)) {
        Licence.State.ACTIVE -> "vie"
        Licence.State.TRIAL -> "essai"
        Licence.State.EXPIRED -> "expire"
        Licence.State.NEW -> "nouveau"
    }

    internal fun modele(marque: String = Build.MANUFACTURER, m: String = Build.MODEL): String =
        (if (m.startsWith(marque, ignoreCase = true)) m else "$marque $m").take(40)

    @Synchronized
    private fun preparer(c: Context) {
        val p = prefs(c)
        val now = System.currentTimeMillis()
        val dev = p.getString("dev", null) ?: buildString { repeat(18) { append("abcdefghijklmnopqrstuvwxyz0123456789".random()) } }
            .also { p.edit().putString("dev", it).apply() }
        val st = statut(c)
        val faits = p.getStringSet("faits", emptySet())!!.toMutableSet()
        val file = JSONArray(p.getString("file", "[]"))
        fun ajouter(evenement: String, repere: String) {
            if (!faits.add(repere)) return
            file.put(JSONObject().put("a", "tonedial").put("v", evenement).put("d", dev).put("t", now)
                .put("x", JSONObject().put("n", modele()).put("s", st).put("i", Licence.deviceId(c))))
        }
        fun jour(t: Long) = Instant.ofEpochMilli(t).atZone(ZoneOffset.UTC).toLocalDate().toString()
        ajouter("visite", "v" + jour(now) + "-" + st)
        if (st == "essai") ajouter("essai", "essai")
        if (st == "vie") ajouter("activation", "activation")
        val limite = "v" + jour(now - 40 * JOUR)
        faits.removeAll { it.startsWith("v2") && it < limite }
        while (file.length() > 300) file.remove(0)
        p.edit().putStringSet("faits", faits).putString("file", file.toString()).apply()
    }

    @Synchronized
    private fun envoyer(c: Context) {
        val p = prefs(c)
        while (true) {
            val file = JSONArray(p.getString("file", "[]"))
            if (file.length() == 0) return
            val n = minOf(50, file.length())
            val lot = JSONArray().apply { for (i in 0 until n) put(file.get(i)) }
            val h = URL(ADRESSE).openConnection() as HttpURLConnection
            try {
                h.connectTimeout = 15_000; h.readTimeout = 30_000
                h.requestMethod = "POST"; h.doOutput = true
                h.instanceFollowRedirects = false // le script a déjà rangé les lignes quand il répond par une redirection
                h.setRequestProperty("Content-Type", "text/plain")
                h.outputStream.use { it.write(JSONObject().put("e", lot).toString().toByteArray()) }
                if (h.responseCode !in 200..399) return
            } finally { h.disconnect() }
            repeat(n) { file.remove(0) }
            p.edit().putString("file", file.toString()).apply()
        }
    }
}
