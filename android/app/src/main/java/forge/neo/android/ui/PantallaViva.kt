package forge.neo.android.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf

/**
 * VOLVER A LA PARTIDA CUANDO ANDROID REHACE LA PANTALLA (decision 820).
 *
 * Discord, 19-12-2026: *"Upon returning to Neo Forge, the game took me to the
 * main menu instead of the ongoing duel. Then when I pressed Rogue Commander
 * the screen went dark and kept loading"*.  Con poca memoria, Android tira la
 * Activity de una app que esta detras y la hace de nuevo al volver.  El proceso
 * sigue vivo - y con el la partida, que tiene su servicio (decision 757) -,
 * pero la navegacion vivia en `remember`, o sea dentro de la Activity tirada.
 *
 * [recuerdaViva] es `remember` con una diferencia: si la Activity se va CON UNA
 * PARTIDA VIVA, la siguiente recibe **el mismo objeto** y no uno nuevo.  Que sea
 * el mismo y no una copia es lo que lo hace funcionar: los avisos que se le
 * dieron al motor al empezar (`onFin`: el premio, el botin, el marcador)
 * escriben en el estado que se esta pintando, y no en el de una pantalla muerta.
 *
 * Desde la decision 843 vale para cualquier modo y no solo con partida: en el
 * mapa de Rogue, una llamada de telefono te devolvia al menu, y a mitad de un
 * draft se perdian las cartas cogidas.  En el menu se olvida, como `remember`.
 */
object PantallaViva {

    /**
     * De quien es cada composicion: una por Activity.
     *
     * [seVa] y [seGuarda] se preguntan AL RECOGER la pantalla y no en
     * `onDestroy`: Compose la recoge antes de que `onDestroy` llegue a correr, y
     * marcarlo ahi llegaba tarde (probado: se volvia al menu).
     */
    class Duenyo(private val seVa: () -> Boolean, private val seGuarda: () -> Boolean) {
        private var decidido: Boolean? = null

        /** Su Activity se va y hay a donde volver: lo suyo se queda.  Una sola respuesta para todo. */
        internal fun dejaLoSuyo(): Boolean {
            if (!seVa()) return false
            return decidido ?: seGuarda().also {
                decidido = it
                if (it) android.util.Log.i("NeoPantalla", "pantalla rehecha: se vuelve a donde estaba")
            }
        }
    }

    private val vivas = HashMap<String, Any>()

    internal fun <T : Any> tomar(clave: String, crear: () -> T): T {
        @Suppress("UNCHECKED_CAST")
        (vivas[clave] as T?)?.let { return it }
        return crear().also { vivas[clave] = it }
    }

    internal fun hay(clave: String): Boolean = vivas.containsKey(clave)

    internal fun soltar(clave: String, valor: Any, duenyo: Duenyo?) {
        if (duenyo?.dejaLoSuyo() == true) return
        if (vivas[clave] === valor) vivas.remove(clave)
    }
}

/** La pone `MainActivity`; sin ella, [recuerdaViva] es un `remember` normal. */
val LocalDuenyoDePantalla = staticCompositionLocalOf<PantallaViva.Duenyo?> { null }

/** Ver [PantallaViva].  [clave] unica en la aplicacion: "modo.variable". */
@Composable
fun <T : Any> recuerdaViva(clave: String, crear: () -> T): T {
    val duenyo = LocalDuenyoDePantalla.current
    val valor = remember { if (duenyo == null) crear() else PantallaViva.tomar(clave, crear) }
    if (duenyo != null) {
        DisposableEffect(Unit) { onDispose { PantallaViva.soltar(clave, valor, duenyo) } }
    }
    return valor
}

/**
 * Si este modo vuelve a lo que ya tenia en marcha (partida o no): NO debe
 * hacer lo de siempre al entrar (leer la run e ir a su mapa), que le quitaria
 * la mesa de delante.  Se llama UNA vez y antes de los [recuerdaViva] del modo.
 */
@Composable
fun vuelveASuPartida(modo: String): Boolean {
    val volvia = remember { PantallaViva.hay("$modo.#") }
    recuerdaViva("$modo.#") { modo }
    return volvia
}
