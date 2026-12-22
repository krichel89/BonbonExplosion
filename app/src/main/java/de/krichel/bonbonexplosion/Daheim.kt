package de.krichel.bonbonexplosion

import android.content.Context
import android.os.Handler
import android.os.Looper
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import kotlin.concurrent.thread

/** Adresse so ergänzen, wie Daheim sie erwartet: http:// und Port 8420, falls beides fehlt. */
fun daheimAdresse(eingabe: String): String {
    var a = eingabe.trim().trimEnd('/')
    if (!a.startsWith("http://") && !a.startsWith("https://")) a = "http://$a"
    if (Regex("^http://[^/:]+$").matches(a)) a += ":8420"
    return a
}

/**
 * Verbindung zur Familien-Taskverwaltung „Daheim": Punkte aus erledigten Aufgaben schalten Level frei.
 * Ohne Verbindung läuft das Spiel wie bisher ohne Sperre. Offline gilt der zuletzt bekannte Stand.
 */
class Daheim(context: Context) {
    // Eigene Datei, damit der Zugang nicht in der Google-Sicherung landet (siehe res/xml).
    private val sp = context.getSharedPreferences("daheim", Context.MODE_PRIVATE)
    private val main = Handler(Looper.getMainLooper())

    var laeuft = false
        private set
    val server: String get() = sp.getString("server", "") ?: ""
    val name: String get() = sp.getString("name", "") ?: ""
    val verbunden: Boolean get() = sp.contains("frei_bis")
    val punkte: Int get() = sp.getInt("punkte", 0)
    val preis: Int get() = sp.getInt("preis", 5)
    val paket: Int get() = sp.getInt("paket", 5)

    /** Höchstes freigeschaltetes Level. */
    val freiBis: Int get() = sp.getInt("frei_bis", Int.MAX_VALUE)

    private class Abgelehnt(text: String) : Exception(text)

    fun verbinden(adresse: String, name: String, passwort: String, stand: Int, fertig: (String?) -> Unit) {
        val basis = daheimAdresse(adresse)
        val d = JSONObject().put("name", name.trim()).put("passwort", passwort).put("stand", stand)
        ruf(basis, null, "/api/spiel/verbinden", d, fertig) {
            sp.edit().putString("server", basis).putString("token", it.getString("token")).apply()
        }
    }

    fun aktualisieren(fertig: (String?) -> Unit = {}) {
        if (verbunden) ruf(server, sp.getString("token", ""), "/api/spiel", null, fertig)
    }

    fun freischalten(fertig: (String?) -> Unit) {
        ruf(server, sp.getString("token", ""), "/api/spiel/freischalten", JSONObject().put("von", freiBis), fertig)
    }

    /** Läuft im Hintergrund; [fertig] kommt auf dem Hauptthread mit Fehlertext oder null. */
    private fun ruf(basis: String, token: String?, pfad: String, daten: JSONObject?, fertig: (String?) -> Unit, danach: (JSONObject) -> Unit = {}) {
        if (laeuft) return
        laeuft = true
        thread {
            var antwort: JSONObject? = null
            val fehler = try {
                antwort = hole(basis + pfad, token, daten)
                null
            } catch (e: Abgelehnt) {
                e.message
            } catch (e: Exception) {
                "Daheim ist gerade nicht erreichbar. Ist das VPN an?"
            }
            main.post {
                laeuft = false
                antwort?.let {
                    danach(it)
                    sp.edit().putString("name", it.getString("name")).putInt("punkte", it.getInt("punkte"))
                        .putInt("preis", it.getInt("preis")).putInt("paket", it.getInt("paket"))
                        .putInt("frei_bis", it.getInt("frei_bis")).apply()
                }
                fertig(fehler)
            }
        }
    }

    private fun hole(url: String, token: String?, daten: JSONObject?): JSONObject {
        val v = URL(url).openConnection() as? HttpURLConnection ?: throw IOException("keine Webadresse")
        try {
            v.connectTimeout = 6000
            v.readTimeout = 8000
            if (!token.isNullOrEmpty()) v.setRequestProperty("Authorization", "Bearer $token")
            if (daten != null) {
                v.requestMethod = "POST"
                v.doOutput = true
                v.setRequestProperty("Content-Type", "application/json")
                v.outputStream.use { it.write(daten.toString().toByteArray()) }
            }
            val code = v.responseCode
            val strom = (if (code < 400) v.inputStream else v.errorStream) ?: throw IOException("leer")
            val j = JSONObject(strom.bufferedReader().use { it.readText() })
            if (code == 401) throw Abgelehnt("Bitte neu mit Daheim verbinden.")
            if (code >= 400) throw Abgelehnt(j.optString("fehler", "Daheim meldet einen Fehler."))
            if (!j.has("frei_bis")) throw IOException("unerwartete Antwort")
            return j
        } finally {
            v.disconnect()
        }
    }
}
