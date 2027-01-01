package forge.neo.android.engine

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import forge.neo.deck.NetDeckZip
import forge.neo.deck.NetDecks
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Las colecciones de mazos de internet (decision 903).  Todo lo que lee o baja
 * va en hilos propios: ni el de interfaz ni el del motor, que con una descarga
 * lenta dejaria sin cargar los mazos.  Uno baja y otro lee, para que una
 * descarga que tarda en morir no deje esperando a la lista.
 *
 * No enmienda la decision 10: solo sale a internet si se le da a "Bajar", una
 * peticion y sin reintentos.  `AndroidGuiBase.download` sigue contestando que no.
 */
object MazosDeInternet {

    data class Bajando(val nombre: String, /** -1 = no se sabe cuanto pesa. */ val porcentaje: Int)

    /** Lo que se esta bajando, o null.  Solo se escribe en el hilo de interfaz. */
    var bajando by mutableStateOf<Bajando?>(null)
        private set

    /** La marca de la descarga en marcha: una por descarga, para que la siguiente no resucite a esta. */
    private var cancelada = AtomicBoolean()

    private fun hilo(nombre: String) = Executors.newSingleThreadExecutor { r ->
        Thread(r, nombre).apply { isDaemon = true; priority = Thread.MIN_PRIORITY + 1 }
    }

    private val bajador = hilo("mazos-bajar")
    private val lector = hilo("mazos-leer")

    /** El cartel se quita al momento; la conexion se corta sola cuando responda o caduque. */
    fun cancelar() {
        cancelada.set(true)
        bajando = null
    }

    /** Cancelar no es un fallo: entonces no contesta. */
    fun bajar(c: NetDecks.Category, onListo: (Boolean) -> Unit) {
        if (bajando != null) return
        val fuera = AtomicBoolean()
        cancelada = fuera
        bajando = Bajando(c.name, -1)
        bajador.execute {
            val empezo = System.currentTimeMillis()
            val bien = try {
                val n = NetDeckZip.download(c, forge.neo.platform.NeoUserAgent.get(),
                    { p -> NeoThreads.runLater { if (!fuera.get()) bajando = Bajando(c.name, p) } },
                    { fuera.get() }).size
                android.util.Log.i("NeoNet", c.name + ": " + n + " mazos en " +
                    (System.currentTimeMillis() - empezo) + " ms")
                true
            } catch (e: Exception) {
                android.util.Log.w("NeoNet", "no se ha podido bajar " + c.name + ": " + e)
                false
            }
            NeoThreads.runLater {
                if (!fuera.get()) {
                    bajando = null
                    onListo(bien)
                }
            }
        }
    }

    fun listar(c: NetDecks.Category, onListo: (List<NetDeckZip.Entry>?) -> Unit) {
        lector.execute {
            val lista = runCatching { NetDeckZip.entries(c) }.getOrNull()
            NeoThreads.runLater { onListo(lista) }
        }
    }

    /** El .dck entero, o null. */
    fun leer(c: NetDecks.Category, m: NetDeckZip.Entry, onListo: (String?) -> Unit) {
        lector.execute {
            val texto = runCatching { NetDeckZip.read(c, m) }.getOrNull()
            NeoThreads.runLater { onListo(texto) }
        }
    }

    /** Las cartas para mirarlas antes de anyadirlo: sin cabeceras ni codigos de edicion. */
    fun cartasDe(texto: String): String = texto.lineSequence()
        .map { it.trim() }
        .filter { it.isNotEmpty() && it[0].isDigit() }
        .joinToString("\n") { it.substringBefore('|') }
}
