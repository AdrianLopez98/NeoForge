package forge.neo.android.ui

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate

/**
 * LOS MONTONES DE LA CHAPA, DIBUJADOS (24-09-2026).
 *
 * Eran un numero y una sigla de 6 sp - "BIB", "CEM", "EXI" -, que no se lee en
 * un movil y que no parece una mesa: parece una hoja de estadisticas.
 * Reportado jugando: *"no se ve en la mesa cementerio, exilio y baraja"*.  Y
 * estaban, pero no se reconocian como lo que son.
 *
 * Ahora cada uno lleva **su silueta**, igual que los nodos del mapa de Ascenso:
 * un dorso de carta para la biblioteca, una lapida para el cementerio, un
 * portal para el exilio y un abanico para la mano.  Distintas **en negro**, que
 * es la prueba de que se reconocen sin leer.
 *
 * Todas en un cuadrado de `size` x `size`.
 */
internal fun DrawScope.iconoDeZona(zona: String, color: Color) {
    val s = size.minDimension
    val o = Offset((size.width - s) / 2f, (size.height - s) / 2f)
    val trazo = Stroke(width = s * 0.09f, cap = StrokeCap.Round)
    fun p(x: Float, y: Float) = Offset(o.x + x * s, o.y + y * s)
    when (zona) {
        "Library" -> {
            // Dos dorsos, el de atras asomando: un monton, no una carta.
            val r = CornerRadius(s * 0.10f)
            drawRoundRect(color.copy(alpha = 0.45f), p(0.30f, 0.06f), Size(s * 0.52f, s * 0.78f), r)
            drawRoundRect(color, p(0.18f, 0.16f), Size(s * 0.52f, s * 0.78f), r)
            // El ovalo del dorso de Magic, en hueco.
            drawOval(Color(0xFF0B1219), p(0.27f, 0.36f), Size(s * 0.34f, s * 0.38f))
        }
        "Graveyard" -> {
            // La lapida: arco arriba, base ancha, y la cruz grabada.
            val lapida = Path().apply {
                moveTo(p(0.22f, 0.92f).x, p(0.22f, 0.92f).y)
                lineTo(p(0.22f, 0.40f).x, p(0.22f, 0.40f).y)
                arcTo(Rect(p(0.22f, 0.10f), p(0.78f, 0.66f)), 180f, 180f, false)
                lineTo(p(0.78f, 0.92f).x, p(0.78f, 0.92f).y)
                close()
            }
            drawPath(lapida, color)
            val hueco = Color(0xFF0B1219)
            drawLine(hueco, p(0.50f, 0.28f), p(0.50f, 0.66f), s * 0.09f)
            drawLine(hueco, p(0.36f, 0.42f), p(0.64f, 0.42f), s * 0.09f)
        }
        "Exile" -> {
            // El portal: dos anillos y el centro vacio.  Lo exiliado se va a
            // otro sitio, y eso es lo que tiene que decir la silueta.
            drawOval(color, p(0.10f, 0.14f), Size(s * 0.80f, s * 0.72f), style = trazo)
            drawOval(color.copy(alpha = 0.6f), p(0.28f, 0.30f), Size(s * 0.44f, s * 0.40f),
                style = Stroke(width = s * 0.07f))
            drawCircle(color, s * 0.07f, p(0.50f, 0.50f))
        }
        else -> {
            // La mano: tres cartas en abanico desde abajo.
            val pivote = p(0.50f, 0.95f)
            for (g in floatArrayOf(-24f, 0f, 24f)) {
                rotate(g, pivote) {
                    drawRoundRect(
                        if (g == 0f) color else color.copy(alpha = 0.6f),
                        p(0.33f, 0.12f), Size(s * 0.34f, s * 0.56f), CornerRadius(s * 0.07f),
                    )
                }
            }
        }
    }
}
