package forge.neo.android.engine

import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * LOS FALLOS QUE NO SE PUEDEN IR SOLOS (decision 326).
 *
 * Discord, 12-10-2026: *"Game froze and I got an error about failing to
 * allocate X amount ... it went away before I could read it. 1) add these
 * errors to the game log 2) Add a Retry button"*.  Era la Aventura: un
 * `OutOfMemoryError` ("Failed to allocate a N byte allocation...") se llevo el
 * hilo de render, y lo contaba un `Toast` de tres segundos antes de cerrarse.
 * Y el aviso de "la partida se ha parado por un fallo del motor" era igual: el
 * `Aviso` de cuatro segundos.
 *
 * Aqui se guardan los ultimos [MAXIMO] (en `<datos>/neo/fallos.txt`, para que
 * sigan ahi al volver a abrir), y el que acaba de pasar se pone en [pendiente]:
 * un dialogo que no se cierra solo, con el fallo para copiar y, en la
 * Aventura, el boton de volver a entrar.  Ajustes -> Datos -> «Últimos fallos»
 * ensenya la lista.
 */
object RegistroDeFallos {

    /** IA: la IA atascada pensando (`AiStallWatch`, 11-11-2026): no es un fallo, es un atasco. */
    enum class Donde { AVENTURA, PARTIDA, IA, CIERRE }

    data class Fallo(val cuando: Long, val donde: Donde, val texto: String)

    private const val TAG = "NeoFallos"
    private const val MAXIMO = 20

    /** El que hay que ensenyar ya.  Estado de Compose: se escribe en el hilo de interfaz. */
    var pendiente by mutableStateOf<Fallo?>(null)
        private set

    private val ultimos = ArrayList<Fallo>()
    private var leido = false

    /** Lo apunta (memoria y fichero) y lo devuelve.  Desde cualquier hilo. */
    fun anotar(donde: Donde, texto: String): Fallo {
        val fallo = Fallo(System.currentTimeMillis(), donde, texto.trim())
        Log.e(TAG, donde.name + ": " + fallo.texto)
        synchronized(ultimos) {
            cargar()
            ultimos.add(0, fallo)
            while (ultimos.size > MAXIMO) ultimos.removeAt(ultimos.size - 1)
            guardar()
        }
        return fallo
    }

    /**
     * CIERRE: el fallo que cerro la aplicacion entera (decision 776).  Se
     * apunta como los demas y ademas deja la marca `neo/cierre-sin-ver.txt`
     * con su hora: al volver a abrir, [cierrePendiente] lo ensenya una vez.
     * Se escribe con la aplicacion muriendose: si no da tiempo, no pasa nada.
     */
    fun anotarCierre(texto: String) {
        val f = anotar(Donde.CIERRE, texto)
        runCatching { marca()?.writeText(f.cuando.toString(), Charsets.UTF_8) }
    }

    /** Tras arrancar el motor: si la ultima vez se cerro por un fallo, se ensenya (una vez). */
    fun cierrePendiente() {
        val m = marca() ?: return
        if (!m.isFile) return
        val cuando = runCatching { m.readText(Charsets.UTF_8).trim().toLong() }.getOrNull()
        m.delete()
        val f = lista().firstOrNull { it.donde == Donde.CIERRE && it.cuando == cuando } ?: return
        ensenyar(f)
    }

    private fun marca(): java.io.File? = fichero()?.let { java.io.File(it.parentFile, "cierre-sin-ver.txt") }

    /** Lo pone delante, en el dialogo que no se va solo.  Desde cualquier hilo. */
    fun ensenyar(fallo: Fallo) {
        NeoThreads.runLater { pendiente = fallo }
    }

    fun cerrar() {
        pendiente = null
    }

    /** Los ultimos, del mas nuevo al mas viejo. */
    fun lista(): List<Fallo> = synchronized(ultimos) {
        cargar()
        ultimos.toList()
    }

    /** Ajustes -> Datos: a empezar de cero (decision 880).  El fichero tambien. */
    fun vaciar() = synchronized(ultimos) {
        cargar()
        ultimos.clear()
        guardar()
    }

    /** Uno por linea, con su fecha: para pegarlo en Discord. */
    fun comoTexto(fallos: List<Fallo>): String {
        val formato = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.ROOT)
        return fallos.joinToString("\n") { f ->
            formato.format(java.util.Date(f.cuando)) + "  " + f.donde.name + "  " + f.texto
        }
    }

    private fun fichero(): java.io.File? = runCatching {
        // Despues de arrancar el motor: antes de eso tocar ForgeConstants
        // revienta su inicializacion para todo el proceso (EngineBoot).
        if (!EngineBoot.listo()) return@runCatching null
        java.io.File(forge.localinstance.properties.ForgeConstants.USER_DIR, "neo/fallos.txt")
    }.getOrNull()

    private fun cargar() {
        if (leido) return
        val f = fichero() ?: return
        leido = true
        runCatching {
            if (!f.isFile) return@runCatching
            f.readLines(Charsets.UTF_8).mapNotNull { linea ->
                val partes = linea.split('\t', limit = 3)
                if (partes.size < 3) return@mapNotNull null
                val cuando = partes[0].toLongOrNull() ?: return@mapNotNull null
                val donde = runCatching { Donde.valueOf(partes[1]) }.getOrNull() ?: return@mapNotNull null
                // Los saltos de linea van escritos como \n (la traza, decision 519).
                Fallo(cuando, donde, partes[2].replace("\\n", "\n"))
            }.take(MAXIMO).forEach { ultimos.add(it) }
        }.onFailure { Log.w(TAG, "no se ha podido leer " + f, it) }
    }

    private fun guardar() {
        val f = fichero() ?: return
        runCatching {
            f.parentFile?.mkdirs()
            f.writeText(ultimos.joinToString("") { x ->
                x.cuando.toString() + "\t" + x.donde.name + "\t" +
                    x.texto.replace("\n", "\\n").replace('\t', ' ') + "\n"
            }, Charsets.UTF_8)
        }.onFailure { Log.w(TAG, "no se ha podido guardar " + f, it) }
    }
}
