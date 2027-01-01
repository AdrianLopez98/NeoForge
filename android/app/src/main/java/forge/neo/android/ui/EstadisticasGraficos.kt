package forge.neo.android.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import forge.neo.NeoText
import forge.neo.stats.GameLog
import forge.neo.stats.StatsTale
import forge.neo.stats.StatsText
import forge.neo.stats.Tally
import forge.neo.stats.TurnOrder
import forge.neo.stats.TurnSeries
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.util.SortedMap

/** Los graficos de las estadisticas (decision 945): lo minimo para leerlos con el dedo. */

/** @param valor lo que mide la barra; [dicho], lo que se escribe a su derecha */
internal class Barra(val nombre: String, val valor: Int, val dicho: String)

/** El tanto por uno de victorias, cada punto con las [ventana] ultimas partidas.  Vacia si aun son pocas. */
internal class Linea(val puntos: List<Double>, val ventana: Int)

/** Los asientos de una partida: tu en azul y los rivales con colores que se distinguen sobre oscuro. */
private val ASIENTOS = listOf(Color(0xFFE0A63C), Color(0xFFD96FA0), Color(0xFF63C08A), Color(0xFFA98BE8), Color(0xFFE07A4A))

private val LETRA = TextStyle(fontSize = 10.sp, color = Neo.TextoSuave)

@Composable
internal fun Barras(de: List<Barra>) {
    val mas = de.maxOfOrNull { it.valor }?.coerceAtLeast(1) ?: return
    Column(verticalArrangement = Arrangement.spacedBy(7.dp), modifier = Modifier.padding(bottom = 6.dp)) {
        de.forEach { b ->
            Column {
                Row {
                    Text(b.nombre, color = Neo.Texto, style = TextStyle(fontSize = 12.sp), maxLines = 1, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f))
                    Spacer(Modifier.width(8.dp))
                    Text(b.dicho, color = Neo.TextoSuave, style = TextStyle(fontSize = 12.sp), maxLines = 1)
                }
                Spacer(Modifier.height(3.dp))
                Box(Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)).background(Neo.Borde)) {
                    Box(Modifier.fillMaxWidth(b.valor / mas.toFloat()).fillMaxHeight().background(Neo.Acento))
                }
            }
        }
    }
}

/** Verde lo ganado sobre rojo lo perdido; gris si no hay partidas. */
@Composable
internal fun BarraDeTanto(t: Tally, m: Modifier) {
    Box(m.height(6.dp).clip(RoundedCornerShape(3.dp)).background(if (t.games() == 0) Neo.Borde else Neo.Peligro.copy(alpha = 0.55f))) {
        if (t.games() > 0) Box(Modifier.fillMaxWidth(t.percent() / 100f).fillMaxHeight().background(Neo.Valido))
    }
}

@Composable
internal fun LineaDeVictorias(l: Linea) {
    if (l.puntos.isEmpty()) {
        Text(NeoText.get("history.line.few", Tally.ENOUGH), color = Neo.TextoSuave, style = TextStyle(fontSize = 12.sp))
        return
    }
    val mide = rememberTextMeasurer()
    Canvas(Modifier.fillMaxWidth().height(140.dp)) {
        val izq = 34.dp.toPx()
        val arriba = 8.dp.toPx()
        val alto = size.height - arriba * 2
        fun x(i: Int) = izq + (size.width - izq - 4.dp.toPx()) * i / maxOf(1, l.puntos.size - 1)
        fun y(v: Double) = arriba + alto * (1 - v).toFloat()
        rejilla(mide, izq, listOf(0.0 to "0%", 0.5 to "50%", 1.0 to "100%"), ::y) { it == 0.5 }
        val camino = Path()
        l.puntos.forEachIndexed { i, v -> if (i == 0) camino.moveTo(x(0), y(v)) else camino.lineTo(x(i), y(v)) }
        val bajo = Path().apply {
            addPath(camino)
            lineTo(x(l.puntos.lastIndex), y(0.0))
            lineTo(x(0), y(0.0))
            close()
        }
        drawPath(bajo, Neo.Acento.copy(alpha = 0.13f))
        drawPath(camino, Neo.Acento, style = Stroke(2.dp.toPx(), join = StrokeJoin.Round))
    }
    Text(NeoText.get("history.line.window", l.ventana), color = Neo.TextoSuave, style = TextStyle(fontSize = 11.sp))
}

private fun DrawScope.rejilla(mide: TextMeasurer, izq: Float, marcas: List<Pair<Double, String>>, y: (Double) -> Float,
    aRayas: (Double) -> Boolean) {
    marcas.forEach { (v, dicho) ->
        drawLine(Neo.Borde, Offset(izq, y(v)), Offset(size.width, y(v)), 1.dp.toPx(),
            pathEffect = if (aRayas(v)) PathEffect.dashPathEffect(floatArrayOf(8f, 10f)) else null)
        val t = mide.measure(dicho, LETRA)
        drawText(t, topLeft = Offset(izq - t.size.width - 5.dp.toPx(), y(v) - t.size.height / 2f))
    }
}

/**
 * Un cuadrito por dia, una columna por semana, como en el PC.  No cabe en un movil: se
 * desplaza, y empieza por el final, que es lo reciente.
 */
@Composable
internal fun Calendario(dias: SortedMap<LocalDate, List<GameLog>>, desde: LocalDate, hasta: LocalDate, onDia: (LocalDate) -> Unit) {
    val lunes = remember(desde) { desde.minusDays((desde.dayOfWeek.value - 1).toLong()) }
    val semanas = (ChronoUnit.DAYS.between(lunes, hasta) / 7 + 1).toInt()
    val mas = remember(dias, desde, hasta) {
        dias.filterKeys { it in desde..hasta }.values.maxOfOrNull { it.size }?.coerceAtLeast(1) ?: 1
    }
    val mide = rememberTextMeasurer()
    val paso = 17.dp
    val rotulos = 16.dp
    val desplaza = rememberScrollState(Int.MAX_VALUE)
    Box(Modifier.fillMaxWidth().horizontalScroll(desplaza)) {
        Canvas(
            Modifier.size(paso * semanas, rotulos + paso * 7).pointerInput(dias, desde, hasta) {
                detectTapGestures { p ->
                    val fila = ((p.y - rotulos.toPx()) / paso.toPx()).toInt()
                    val dia = lunes.plusDays((p.x / paso.toPx()).toLong() * 7 + fila)
                    if (p.y >= rotulos.toPx() && fila in 0..6 && dias.containsKey(dia)) onDia(dia)
                }
            },
        ) {
            val lado = paso.toPx() - 3.dp.toPx()
            for (s in 0 until semanas) for (d in 0..6) {
                val dia = lunes.plusDays(s * 7L + d)
                if (dia < desde || dia > hasta) continue
                val n = dias[dia]?.size ?: 0
                val donde = Offset(s * paso.toPx(), rotulos.toPx() + d * paso.toPx())
                drawRoundRect(if (n == 0) Neo.Borde.copy(alpha = 0.55f) else Neo.Acento.copy(alpha = 0.35f + 0.65f * n / mas),
                    donde, Size(lado, lado), CornerRadius(3.dp.toPx()))
                if (dia.dayOfMonth == 1) drawText(mide, StatsText.month(dia), Offset(donde.x, 0f), LETRA)
            }
        }
    }
}

/** La vida, las tierras, la mano... de cada uno, turno a turno. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun GraficoDePartida(g: GameLog, orden: TurnOrder) {
    var que by rememberSaveable { mutableStateOf(TurnSeries.Metric.LIFE) }
    val hay = remember(g) { TurnSeries.Metric.entries.filter { TurnSeries.has(g, it) } }
    val metrica = if (que in hay) que else TurnSeries.Metric.LIFE
    if (hay.size > 1) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            hay.forEach { m -> Chip(NeoText.get("history.chart.$m"), m == metrica) { que = m } }
        }
        Spacer(Modifier.height(10.dp))
    }
    val serie = remember(g, metrica) { TurnSeries(g, metrica, orden) }
    val mide = rememberTextMeasurer()
    fun color(asiento: Int): Color =
        if (asiento == g.me) Neo.Acento else ASIENTOS[(if (asiento > g.me) asiento - 1 else asiento) % ASIENTOS.size]
    Canvas(Modifier.fillMaxWidth().height(170.dp)) {
        val izq = 30.dp.toPx()
        val arriba = 8.dp.toPx()
        val bajo = 18.dp.toPx()
        val tope = maxOf(1, serie.most())
        val porRonda = metrica.perRound()
        val turnos = maxOf(1, if (porRonda) TurnSeries.rounds(orden) else orden.turns())
        fun x(t: Int) = izq + (size.width - izq - 4.dp.toPx()) * t / turnos
        fun y(v: Double) = arriba + (size.height - arriba - bajo) * (1 - v.coerceAtLeast(0.0) / tope).toFloat()
        rejilla(mide, izq, listOf(0.0 to "0", tope / 2.0 to (tope / 2).toString(), tope.toDouble() to tope.toString()), ::y) { false }
        // El numero de ronda, sin que se pisen.
        val rondas = TurnSeries.rounds(orden)
        val cada = maxOf(1, rondas / 8)
        var puesta = 0
        for (t in 1..turnos) {
            val r = if (porRonda) t else orden.round(t)
            if (r > puesta && (r - 1) % cada == 0) {
                drawText(mide, r.toString(), Offset(x(t) - 4.dp.toPx(), size.height - bajo + 3.dp.toPx()), LETRA)
            }
            puesta = maxOf(puesta, r)
        }
        for (a in g.seats.indices.sortedBy { it == g.me }) {
            val camino = Path()
            var antes = Float.NaN
            val fin = if (porRonda) turnos else minOf(turnos, serie.last(a))
            for (t in (if (porRonda) 1 else 0)..fin) {
                val v = y((if (porRonda) serie.inRound(a, t) else serie.at(a, t)).toDouble())
                if (antes.isNaN()) camino.moveTo(x(t), v)
                else {
                    // Escalones: la vida no baja poco a poco, baja de golpe.
                    if (!porRonda) camino.lineTo(x(t), antes)
                    camino.lineTo(x(t), v)
                }
                antes = v
            }
            drawPath(camino, color(a), style = Stroke((if (a == g.me) 2.6f else 1.6f).dp.toPx(), join = StrokeJoin.Round))
        }
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        g.seats.indices.forEach { a ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(9.dp).clip(RoundedCornerShape(3.dp)).background(color(a)))
                Spacer(Modifier.width(5.dp))
                Text(StatsTale.seat(g, a), color = Neo.TextoSuave, style = TextStyle(fontSize = 12.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}
