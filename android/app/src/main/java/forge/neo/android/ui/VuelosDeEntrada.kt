package forge.neo.android.ui

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import forge.neo.android.engine.NeoThreads

/**
 * LA CARTA QUE ENTRA EN LA MESA VUELA DESDE DONDE ESTABA (decision 526;
 * Discord, 26-10-2026: *"a quick float to the board from the opponent's hand,
 * or from where I release my card"*).  Lo mismo que el escritorio
 * (`TableScreen.flyIn`), con el patron del equipo que vuela (decision 445).
 *
 * El motor avisa ([pedir], desde su hilo) de que algo pasa de la mano o del
 * stack a la mesa.  La carta se esconde YA ([ids]) para que no asome antes de
 * volar, y en cuanto la mesa la pinta y [PosicionesDeMesa] sabe donde esta,
 * una copia sale de su origen: donde la soltaste si la arrastraste hace poco,
 * la chapa del stack, tu mano o la chapa del rival.  Lo que no aparece en un
 * segundo no vuela y se vuelve a ver.  Sin ajuste propio: va con los efectos
 * (encendidos, sale; apagados, no).
 */
internal object EntradasEnVuelo {
    /** Las que van volando (o esperan a hacerlo): la de verdad no se ve. */
    val ids = mutableStateListOf<Int>()

    /** Sube con cada peticion, para despertar a la escena. */
    var pedidas by mutableIntStateOf(0)

    internal sealed interface Origen {
        data class Punto(val enRaiz: Offset) : Origen
        data class Clave(val clave: ClaveDeMesa) : Origen
        data object Mano : Origen
    }

    internal class Pendiente(val id: Int, val origen: Origen, val desde: Long)

    internal val pendientes = java.util.concurrent.ConcurrentLinkedQueue<Pendiente>()

    @Volatile private var soltadaId = -1
    @Volatile private var soltadaEn = Offset.Zero
    @Volatile private var soltadaHora = 0L

    /** Donde soltaste una carta de la mano ([Arrastre.soltar]). */
    fun soltada(id: Int, enRaiz: Offset) {
        soltadaId = id
        soltadaEn = enRaiz
        soltadaHora = System.currentTimeMillis()
    }

    /** Desde el hilo del motor: esa carta acaba de entrar en la mesa. */
    fun pedir(id: Int, delStack: Boolean, mia: Boolean, duenyo: Int) {
        val origen = when {
            mia && id == soltadaId && System.currentTimeMillis() - soltadaHora < 8000 -> Origen.Punto(soltadaEn)
            delStack -> Origen.Clave(ClaveDeMesa.Pila)
            mia -> Origen.Mano
            else -> Origen.Clave(ClaveDeMesa.Jugador(duenyo))
        }
        val p = Pendiente(id, origen, System.nanoTime())
        // LAS DOS COSAS JUNTAS, y en su hilo.  Apuntada antes que escondida, un fotograma por
        // medio (el movil atascado, la mesa recien puesta) la daba por acabada; se escondia
        // despues y ya no la ensenyaba nadie: una carta invisible el resto de la partida.
        NeoThreads.runLater {
            if (id !in ids) ids += id
            pendientes.add(p)
            pedidas++
        }
    }

    /** Al salir de la mesa: un vuelo a medias no puede esconder la carta con ese numero de la partida siguiente. */
    fun vaciar() {
        pendientes.clear()
        ids.clear()
    }
}

private class VueloDeEntrada(val carta: CardOnTable, val desde: Rect, val hasta: Rect, val inicio: Long)

private const val DURACION_NS = 300_000_000L
private const val ESPERA_NS = 1_000_000_000L

@Composable
internal fun VuelosDeEntrada(posiciones: PosicionesDeMesa, mesa: TableSnapshot, modifier: Modifier = Modifier) {
    val vuelos = remember { mutableStateListOf<VueloDeEntrada>() }
    val mesaActual by rememberUpdatedState(mesa)
    var ahora by remember { mutableLongStateOf(0L) }
    var origen by remember { mutableStateOf(Offset.Zero) }
    var tamano by remember { mutableStateOf(IntSize.Zero) }
    DisposableEffect(Unit) { onDispose { EntradasEnVuelo.vaciar() } }
    LaunchedEffect(EntradasEnVuelo.pedidas) {
        while (EntradasEnVuelo.pendientes.isNotEmpty() || vuelos.isNotEmpty()) {
            withFrameNanos { t ->
                ahora = t
                // Las que esperan a que su carta salga en la mesa.
                val it = EntradasEnVuelo.pendientes.iterator()
                while (it.hasNext()) {
                    val p = it.next()
                    val carta = mesaActual.jugadores.firstNotNullOfOrNull { j -> j.campo.firstOrNull { c -> c.id == p.id } }
                    val hasta = if (carta == null) null else posiciones.enRaiz(ClaveDeMesa.Carta(p.id))
                    if (carta != null && hasta != null) {
                        it.remove()
                        val desde = desdeDe(p.origen, hasta, posiciones, origen, tamano)
                        if (desde == null) {
                            EntradasEnVuelo.ids.remove(p.id)
                        } else {
                            vuelos += VueloDeEntrada(carta, desde, hasta, t)
                        }
                    } else if (System.nanoTime() - p.desde > ESPERA_NS) {
                        it.remove()
                        EntradasEnVuelo.ids.remove(p.id)
                    }
                }
                val acabados = vuelos.filter { t - it.inicio > DURACION_NS }
                if (acabados.isNotEmpty()) {
                    vuelos.removeAll(acabados)
                    for (v in acabados) EntradasEnVuelo.ids.remove(v.carta.id)
                }
            }
        }
    }
    val densidad = LocalDensity.current
    Box(
        modifier.onGloballyPositioned { origen = it.localToRoot(Offset.Zero); tamano = it.size },
        contentAlignment = AbsoluteAlignment.TopLeft,
    ) {
        for (v in vuelos) key(v.carta.id) {
            // Compuesta UNA vez, al tamanyo de su sitio: lo que cambia por fotograma es su
            // capa.  Antes cambiaba su tamanyo, y con el se volvia a medir la carta entera.
            fun avance(): Float {
                val p = ((ahora - v.inicio).toFloat() / DURACION_NS).coerceIn(0f, 1f)
                // Sale deprisa y frena al llegar.
                return 1f - (1f - p) * (1f - p) * (1f - p)
            }
            Box(
                Modifier
                    .size(with(densidad) { v.hasta.width.toDp() }, with(densidad) { v.hasta.height.toDp() })
                    .graphicsLayer {
                        val e = avance()
                        translationX = lerp(v.desde.center.x, v.hasta.center.x, e) - v.hasta.width / 2 - origen.x
                        translationY = lerp(v.desde.center.y, v.hasta.center.y, e) - v.hasta.height / 2 - origen.y
                        scaleX = lerp(v.desde.width / v.hasta.width, 1f, e)
                        scaleY = lerp(v.desde.height / v.hasta.height, 1f, e)
                        alpha = 0.6f + 0.4f * e
                    },
            ) {
                CardMini(
                    v.carta, haciaArriba = false, arrastrable = false, onTocar = {}, onSoltar = {},
                    modifier = Modifier.fillMaxSize(), soloArte = mesa.soloArte, gestos = false, anotarPosicion = false,
                )
                Box(Modifier.fillMaxSize().graphicsLayer { alpha = 0.85f * (1f - avance()) }.border(2.dp, Neo.Aviso, RoundedCornerShape(4.dp)))
            }
        }
    }
}

/** El rectangulo de salida: una carta mas pequenya, centrada en su origen. */
private fun desdeDe(
    o: EntradasEnVuelo.Origen,
    hasta: Rect,
    posiciones: PosicionesDeMesa,
    origen: Offset,
    tamano: IntSize,
): Rect? {
    val centro: Offset = when (o) {
        is EntradasEnVuelo.Origen.Punto -> o.enRaiz
        is EntradasEnVuelo.Origen.Clave -> posiciones.enRaiz(o.clave)?.center ?: return null
        EntradasEnVuelo.Origen.Mano -> Offset(origen.x + tamano.width / 2f, origen.y + tamano.height - hasta.height * 0.5f)
    }
    val w = hasta.width * 0.6f
    val h = hasta.height * 0.6f
    return Rect(centro.x - w / 2, centro.y - h / 2, centro.x + w / 2, centro.y + h / 2)
}

private fun lerp(a: Float, b: Float, t: Float) = a + (b - a) * t
