package forge.neo.android.ui

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp

/**
 * EL EQUIPO VUELA A SU NUEVA CRIATURA (decision 445).  Visto en XMage Nexus
 * (20-10-2026): un equipo o un aura que cambia de anfitrion aparecia de golpe
 * debajo de otra carta, y habia que buscar que habia pasado.  Es el mismo
 * efecto que el escritorio (`TableScreen.attachmentsMoved`).
 *
 * Se apunta el anfitrion de cada carta enganchada en cada instantanea de la
 * mesa; si cambia, la carta vuela del pie de la anfitriona vieja al de la nueva
 * (donde se pinta lo enganchado), con las posiciones que ya guardan las
 * flechas.  Con las animaciones apagadas (`Destellos.encendido`), nada.
 */
private class Vuelo(val carta: CardOnTable, val desde: Rect, val hasta: Rect, val inicio: Long)

private const val DURACION_NS = 360_000_000L

/** Las cartas enganchadas que van volando: la de verdad se esconde hasta que llega. */
internal object EnganchesEnVuelo {
    val ids = androidx.compose.runtime.mutableStateListOf<Int>()
}

@Composable
internal fun VuelosDeEnganche(posiciones: PosicionesDeMesa, mesa: TableSnapshot, modifier: Modifier = Modifier) {
    val anfitriones = remember { HashMap<Int, Int>() }
    val vuelos = remember { mutableStateListOf<Vuelo>() }
    LaunchedEffect(mesa) {
        val ahora = HashMap<Int, Int>()
        val cartas = HashMap<Int, CardOnTable>()
        for (j in mesa.jugadores) {
            for (c in j.campo) {
                for (e in c.enganchadas) {
                    ahora[e.id] = c.id
                    cartas[e.id] = e
                }
            }
        }
        if (Destellos.encendido && anfitriones.isNotEmpty()) {
            for ((id, nuevo) in ahora) {
                val viejo = anfitriones[id] ?: continue
                if (viejo == nuevo) continue
                val de = posiciones.enRaiz(ClaveDeMesa.Carta(viejo)) ?: continue
                val a = posiciones.enRaiz(ClaveDeMesa.Carta(nuevo)) ?: continue
                vuelos += Vuelo(cartas.getValue(id), pie(de), pie(a), -1L)
                if (id !in EnganchesEnVuelo.ids) EnganchesEnVuelo.ids += id
            }
        }
        anfitriones.clear()
        anfitriones.putAll(ahora)
    }
    if (vuelos.isEmpty()) {
        if (EnganchesEnVuelo.ids.isNotEmpty()) EnganchesEnVuelo.ids.clear()
        return
    }
    var ahora by remember { mutableLongStateOf(0L) }
    var origen by remember { mutableStateOf(Offset.Zero) }
    LaunchedEffect(vuelos.size) {
        while (vuelos.isNotEmpty()) {
            withFrameNanos { t ->
                ahora = t
                for (i in vuelos.indices) {
                    if (vuelos[i].inicio < 0) vuelos[i] = Vuelo(vuelos[i].carta, vuelos[i].desde, vuelos[i].hasta, t)
                }
                vuelos.removeAll { it.inicio >= 0 && t - it.inicio > DURACION_NS }
                EnganchesEnVuelo.ids.retainAll(vuelos.map { it.carta.id }.toSet())
            }
        }
    }
    val densidad = LocalDensity.current
    Box(modifier.onGloballyPositioned { origen = it.localToRoot(Offset.Zero) }, contentAlignment = AbsoluteAlignment.TopLeft) {
        for (v in vuelos) key(v.carta.id) {
            if (v.inicio >= 0) Box(
                // Compuesta una vez; lo que se mueve es su capa (como en `VuelosDeEntrada`).
                Modifier
                    .size(with(densidad) { v.hasta.width.toDp() }, with(densidad) { v.hasta.height.toDp() })
                    .graphicsLayer {
                        val p = ((ahora - v.inicio).toFloat() / DURACION_NS).coerceIn(0f, 1f)
                        // Sale y llega despacio, y a medio camino se levanta un poco.
                        val e = p * p * (3f - 2f * p)
                        val alza = 1f + 0.12f * kotlin.math.sin(Math.PI.toFloat() * p)
                        translationX = lerp(v.desde.center.x, v.hasta.center.x, e) - v.hasta.width / 2 - origen.x
                        translationY = lerp(v.desde.center.y, v.hasta.center.y, e) - v.hasta.height / 2 - origen.y
                        scaleX = alza * lerp(v.desde.width / v.hasta.width, 1f, e)
                        scaleY = alza * lerp(v.desde.height / v.hasta.height, 1f, e)
                    }
                    .border(2.dp, Neo.Aviso.copy(alpha = 0.85f), RoundedCornerShape(4.dp)),
            ) {
                CardMini(
                    v.carta, haciaArriba = false, arrastrable = false, onTocar = {}, onSoltar = {},
                    modifier = Modifier.fillMaxSize(), soloArte = mesa.soloArte, gestos = false, anotarPosicion = false,
                )
            }
        }
    }
}

/** Donde asoma lo enganchado: detras de la anfitriona, asomando por arriba (decision 534). */
private fun pie(r: Rect): Rect {
    // Como la pinta la baldosa: del tamanyo de la anfitriona y subida lo que
    // asoma su tira de nombre.
    val sube = r.height * 0.22f
    return Rect(r.left, r.top - sube, r.right, r.bottom - sube)
}

private fun lerp(a: Float, b: Float, t: Float) = a + (b - a) * t
