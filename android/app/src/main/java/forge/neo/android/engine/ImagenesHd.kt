package forge.neo.android.engine

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import forge.neo.card.ArtHdScan
import java.util.concurrent.atomic.AtomicBoolean

/**
 * BUSCAR IMAGENES MEJORES (HD), decision 177.
 *
 * Scryfall pone una imagen provisional en las expansiones recien salidas hasta
 * que tiene el escaneo bueno, y una vez bajada nadie vuelve a mirar.  Esto
 * recorre las expansiones de los ultimos 18 meses de las que hay alguna imagen
 * en el movil y cambia las que ya tienen escaneo HD mas nuevo que el nuestro.
 * La logica es la del escritorio ([ArtHdScan], compartida por el jar); aqui
 * solo el hilo, el estado para la pantalla y el [CardImages.almacenHd].
 *
 * El estado vive aqui y no en la fila de Ajustes: se puede salir de la
 * pantalla y la busqueda sigue.
 */
object ImagenesHd {

    sealed interface Estado {
        data object Nada : Estado
        data class Buscando(
            val hechas: Int,
            val total: Int,
            val expansion: String,
            val cambiadas: Int,
            /** Segundos que Scryfall ha pedido esperar (429); 0 si no. */
            val espera: Long = 0,
        ) : Estado
        data class Hecha(val resultado: ArtHdScan.Result) : Estado
    }

    var estado by mutableStateOf<Estado>(Estado.Nada)
        private set

    private val parar = AtomicBoolean(false)

    val ocupado: Boolean get() = estado is Estado.Buscando

    fun empezar() {
        if (ocupado) return
        parar.set(false)
        estado = Estado.Buscando(0, 0, "", 0)
        val hilo = Thread({
            val r = runCatching {
                ArtHdScan.run(CardImages.almacenHd, object : ArtHdScan.Progress {
                    override fun update(hechas: Int, total: Int, nombre: String, cambiadas: Int) {
                        NeoThreads.runLater {
                            if (ocupado) estado = Estado.Buscando(hechas, total, nombre, cambiadas)
                        }
                    }

                    // Scryfall ha pedido esperar: se dice, o parece colgado.
                    override fun waiting(seconds: Long) {
                        NeoThreads.runLater {
                            (estado as? Estado.Buscando)?.let { estado = it.copy(espera = seconds) }
                        }
                    }
                }, parar)
            }.getOrElse { ArtHdScan.Result(0, 0, 0, true) }
            // Lo que estaba en memoria es la imagen vieja: se tira para que la
            // mesa vuelva a leer del disco.
            if (r.updated() > 0) CardImages.vaciar()
            NeoThreads.runLater { estado = Estado.Hecha(r) }
        }, "neo-art-hd")
        hilo.isDaemon = true
        hilo.start()
    }

    fun parar() = parar.set(true)

    fun cerrar() {
        if (!ocupado) estado = Estado.Nada
    }
}
