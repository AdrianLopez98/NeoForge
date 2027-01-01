package forge.neo.android.ui

import android.content.Context
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONObject
import java.util.Locale

/**
 * LA INTERFAZ EN EL IDIOMA DEL JUGADOR (24-09-2026, decision 139).
 *
 * Hasta hoy la interfaz de Android estaba **solo en castellano** y el motor en
 * el idioma elegido (decision 71), asi que en un movil en ingles salian
 * "Pasar" y "End Turn" uno al lado del otro.  Ahora nuestros ~900 textos
 * tambien hablan los diez idiomas del motor.
 *
 * ## Como: el castellano ES la clave
 *
 * Cada texto se escribe en el codigo en castellano, bien acentuado, dentro de
 * [tr]: `tr("Ningún mazo elegido")`.  Las tablas
 * (`assets/textos/<idioma>.json`) van de ese castellano a la traduccion.  Es la
 * forma de gettext, y se eligio por tres cosas:
 *
 * 1. **El codigo se sigue leyendo**: una clave `lblNoDeckSelected` obliga a
 *    abrir otro fichero para saber que dice la pantalla.
 * 2. **Nunca falla**: lo que no este en la tabla sale en castellano.  Media
 *    frase sin traducir es mala; una excepcion en mitad de una partida es peor.
 * 3. **Lo que falta se cuenta solo**: `python tools/textos.py` recorre el
 *    codigo, saca todos los `tr(...)` y dice que idioma no tiene cual.
 *
 * Los huecos van como `{0}`, `{1}`: `tr("{0} cartas", n)`.  Asi cada idioma
 * pone el numero donde le toca, que concatenando no se puede.
 *
 * ## Por que no las tablas del escritorio
 *
 * El PC traduce su interfaz con `NeoText` y sus `neo-*.properties`, pero son
 * SUS pantallas: las frases de Android (gestos, fundas en el movil, la carpeta
 * visible...) no estan ahi, y meterlas obligaria a tocar el escritorio por cada
 * rotulo de una pantalla que alli no existe.
 */
object Traduccion {

    private const val TAG = "NeoTextos"

    /** El castellano no tiene tabla: es el propio codigo. */
    private const val CASTELLANO = "es-ES"

    /**
     * El idioma en uso.  Es ESTADO de Compose a proposito: [tr] lo lee, asi
     * que todo lo pintado se repinta solo cuando cambia (al arrancar el motor,
     * que es cuando se sabe el idioma elegido de verdad).
     */
    var idioma by mutableStateOf(CASTELLANO)
        private set

    @Volatile
    private var tabla: Map<String, String> = emptyMap()

    private var contexto: Context? = null

    /**
     * Si el idioma ya lo ha dicho el motor (el elegido por el jugador, decision
     * 304).  Desde entonces el del dispositivo no vuelve a mandar.
     */
    @Volatile
    private var delMotor = false

    /**
     * Antes de que arranque el motor todavia no se puede leer `neo.properties`,
     * asi que la pantalla de carga sale en el idioma del DISPOSITIVO - que es
     * ademas el que elige `NeoLanguage` de fabrica.
     *
     * ⚠️ **Y SOLO ENTONCES** (decision 304).  Se llama en cada `onCreate`, y
     * Android rehace la actividad mas de lo que parece: un giro, un cambio de
     * configuracion, un visor de realidad virtual que rehace su panel.  Con el
     * motor ya arrancado `EngineBoot` no vuelve a pasar, asi que esto ponia el
     * idioma del dispositivo encima del elegido y se quedaba hasta reiniciar.
     * Discord, 11-10-2026, en unas Meta Quest: *"Randomly the text in game will
     * switch to spanish, sometimes it's a single field and others it's the
     * whole screen"*.  Con el del motor ya dicho, solo se asegura la tabla.
     */
    fun iniciar(ctx: Context) {
        contexto = ctx.applicationContext
        if (delMotor) {
            if (tabla.isEmpty() && idioma != CASTELLANO) tabla = leer(idioma)
            return
        }
        usar(delDispositivo())
    }

    /** El idioma que dice el motor: el elegido por el jugador.  Ver [delMotor]. */
    fun usarDelMotor(id: String?) {
        delMotor = true
        usar(id)
    }

    /** Pasa a este idioma (un id de `NeoLanguage`: "en-US", "de-DE"...). */
    fun usar(id: String?) {
        val elegido = id?.takeIf { it.isNotBlank() } ?: return
        if (elegido == idioma && (tabla.isNotEmpty() || elegido == CASTELLANO)) return
        tabla = if (elegido == CASTELLANO) emptyMap() else leer(elegido)
        idioma = elegido
    }

    private fun leer(id: String): Map<String, String> {
        val ctx = contexto ?: return emptyMap()
        return try {
            val texto = ctx.assets.open("textos/$id.json").bufferedReader(Charsets.UTF_8).use { it.readText() }
            val json = JSONObject(texto)
            val out = HashMap<String, String>(json.length() * 2)
            json.keys().forEach { k -> json.optString(k).takeIf { it.isNotEmpty() }?.let { out[k] = it } }
            Log.i(TAG, "idioma $id: " + out.size + " textos")
            out
        } catch (e: Exception) {
            // Sin tabla (un idioma nuevo del motor que aqui no esta): castellano.
            Log.w(TAG, "sin textos para $id: " + e.message)
            emptyMap()
        }
    }

    private fun delDispositivo(): String {
        val l = Locale.getDefault().language
        return when (l) {
            "es" -> "es-ES"
            "de" -> "de-DE"
            "fr" -> "fr-FR"
            "it" -> "it-IT"
            "pt" -> "pt-BR"
            "ru" -> "ru-RU"
            "ja" -> "ja-JP"
            "ko" -> "ko-KR"
            "zh" -> "zh-CN"
            "ar" -> "ar-MA"
            else -> "en-US"
        }
    }

    fun traducir(castellano: String): String {
        // Leer `idioma` aqui es lo que suscribe la composicion al cambio.
        val ahora = idioma
        // UNA TABLA VACIA CON UN IDIOMA QUE NO ES EL CASTELLANO no deberia
        // existir, y si existe, TODO sale en castellano (decision 312).  Se
        // vuelve a leer en vez de quedarse asi hasta reiniciar.
        if (tabla.isEmpty() && ahora != CASTELLANO) recargar(ahora)
        return tabla[castellano] ?: castellano
    }

    @Volatile
    private var ultimoIntento = 0L

    /** Vuelve a leer la tabla de [id]; como mucho una vez por segundo, que leerla cuesta. */
    private fun recargar(id: String) {
        val ahora = android.os.SystemClock.uptimeMillis()
        if (ahora - ultimoIntento < 1000L) return
        ultimoIntento = ahora
        val leida = leer(id)
        if (leida.isNotEmpty()) {
            tabla = leida
            Log.w(TAG, "la tabla de $id estaba vacia: recargada")
        }
    }
}

/**
 * EL TEXTO EN EL IDIOMA DEL JUGADOR.  Ver [Traduccion].
 *
 * @param castellano el texto tal cual, con sus tildes.  Es la clave.
 * @param huecos lo que va en `{0}`, `{1}`...
 */
fun tr(castellano: String, vararg huecos: Any?): String {
    val t = Traduccion.traducir(castellano)
    if (huecos.isEmpty()) return t
    var out = t
    huecos.forEachIndexed { i, v -> out = out.replace("{$i}", v?.toString().orEmpty()) }
    return out
}

/**
 * UN TEXTO QUE SE TRADUCIRA MAS TARDE, con [tr], y que hay que contar ya.
 *
 * No hace nada: devuelve lo mismo.  Existe para los textos que se guardan antes
 * de saber el idioma - los del enum de modos, por ejemplo - y que se pasan por
 * [tr] al pintarlos.  `tools/textos.py` los cuenta igual que un `tr(...)`.
 */
fun marca(castellano: String): String = castellano
