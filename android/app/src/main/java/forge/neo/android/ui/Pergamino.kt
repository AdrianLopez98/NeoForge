package forge.neo.android.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.LayoutDirection
import java.util.Random
import kotlin.math.max
import kotlin.math.min
import androidx.compose.ui.graphics.Canvas as LienzoDeImagen

/**
 * UN PERGAMINO, DIBUJADO.
 *
 * Portado del `Parchment` del escritorio, y con el la decision que sostiene el
 * mapa de Ascenso: **esa pantalla no va sobre el tapete oscuro**.  En la mesa
 * manda "fondo oscuro, cartas luminosas" porque lo que tiene que brillar es el
 * arte; en el mapa no hay cartas, hay iconos, y un icono sobre negro con lineas
 * entre medias no parece un mapa - parece un grafo de depuracion.
 *
 * Ni un PNG: un degradado calido, manchas de tinta suaves y un **borde roto**
 * dan el papel entero en codigo, escalan a cualquier densidad y no anyaden un
 * byte al APK.  Es la misma decision que las pastillas de mana.
 *
 * ## Y aqui ademas se cachea, que en Android no es opcional
 *
 * El escritorio lo pinta en un lienzo que solo se redibuja al cambiar de
 * tamanyo.  Compose redibuja **en cada fotograma**, y este papel son ~1.000
 * manchas de tres ovalos cada una: 3.000 operaciones por frame mientras el dedo
 * arrastra el mapa.  Asi que se pinta **una vez** sobre un `ImageBitmap` y lo
 * que se dibuja luego es esa imagen - un solo blit.
 *
 * ## La textura es determinista
 *
 * Las manchas salen de un `Random` sembrado, no del azar del sistema.  Si no,
 * cada recomposicion daria otro papel y el fondo parpadearia; con la semilla de
 * la run, el mapa de una partida guardada vuelve con exactamente el mismo
 * pergamino.
 */
object Pergamino {

    /**
     * Cuanto hay que apartarse del canto para caer sobre el papel SEGURO.
     *
     * El borde esta **roto** a proposito, y el mordisco es irregular: cualquier
     * cosa pegada al canto queda a caballo - medio texto sobre el papel claro y
     * medio sobre el fondo oscuro.  En el escritorio hubo que arreglarlo tres
     * veces por separado antes de escribir el numero en un solo sitio.
     */
    const val MARGEN_SEGURO = 16f

    /**
     * El tono del papel de cada acto.
     *
     * Los tres actos tienen que verse distintos de un vistazo, y tenyir el
     * papel es la forma mas barata: no hace falta ni una imagen.  El 1 es
     * pergamino limpio, el 2 se oscurece y el 3 tira a ceniza.
     */
    fun tintaDelActo(acto: Int): Color = when (acto) {
        1 -> Color(0xFFE8D7B0)
        2 -> Color(0xFFD9C398)
        else -> Color(0xFFC7AE8B)
    }

    /** Cuantas manchas por cada 100.000 pixeles de superficie. */
    private const val MANCHAS_POR_AREA = 140.0 / 100_000.0

    /**
     * El papel ya pintado, del tamanyo que se pida.
     *
     * Se recuerda por (tamanyo, semilla, tinta): mientras esas tres no cambien
     * - o sea, mientras no cambie el hueco ni el acto - no se vuelve a pintar
     * ni una mancha.
     */
    @Composable
    fun recordar(ancho: Int, alto: Int, semilla: Long, tinta: Color): ImageBitmap? {
        val densidad = LocalDensity.current
        return remember(ancho, alto, semilla, tinta) {
            if (ancho < 8 || alto < 8) {
                null
            } else {
                // Tope de memoria: un papel de 4096x4096 en ARGB son 64 MB.  A
                // partir de 2048 por lado no se gana nada que se vea, y si se
                // pierde memoria - que en un movil es lo que mata la aplicacion.
                val w = min(ancho, 2048)
                val h = min(alto, 2048)
                val imagen = ImageBitmap(w, h)
                val lienzo = LienzoDeImagen(imagen)
                CanvasDrawScope().draw(
                    densidad, LayoutDirection.Ltr, lienzo, Size(w.toFloat(), h.toFloat()),
                ) {
                    pintarPapel(w.toFloat(), h.toFloat(), semilla, tinta)
                }
                imagen
            }
        }
    }

    /** El papel, sin cachear.  Para quien ya este dentro de un dibujo. */
    fun DrawScope.pintarPapel(ancho: Float, alto: Float, semilla: Long, tinta: Color) {
        val borde = escalarBrillo(tinta, 0.62f)
        val azar = Random(semilla)
        val papel = caminoRoto(ancho, alto, Random(semilla))

        // 1. El papel: mas claro en el centro y tostado hacia los bordes.  Es
        //    lo que hace que parezca una hoja iluminada y no un rectangulo.
        drawPath(
            papel,
            brush = Brush.radialGradient(
                colorStops = arrayOf(
                    0f to escalarBrillo(tinta, 1.06f),
                    0.65f to tinta,
                    1f to borde,
                ),
                center = Offset(ancho * 0.5f, alto * 0.45f),
                radius = max(ancho, alto) * 0.75f,
            ),
        )

        // 2. El grano: muchas manchas pequenyas e irregulares.  Cada una son
        //    tres ovalos superpuestos y no un circulo - un circulo perfecto se
        //    ve como un circulo, y entonces es una burbuja.
        val cuantas = max(40.0, ancho * alto * MANCHAS_POR_AREA).toInt()
        val lado = min(ancho, alto)
        clipPath(papel) {
            for (i in 0 until cuantas) {
                val r = lado * (0.004f + azar.nextFloat() * 0.016f)
                val x = azar.nextFloat() * ancho
                val y = azar.nextFloat() * alto
                val color = escalarBrillo(borde, 0.94f)
                    .copy(alpha = 0.014f + azar.nextFloat() * 0.022f)
                for (grumo in 0 until 3) {
                    val ox = (azar.nextFloat() - 0.5f) * r
                    val oy = (azar.nextFloat() - 0.5f) * r
                    val rx = r * (0.6f + azar.nextFloat() * 0.8f)
                    val ry = r * (0.6f + azar.nextFloat() * 0.8f)
                    drawOval(
                        color = color,
                        topLeft = Offset(x + ox - rx, y + oy - ry),
                        size = Size(rx * 2, ry * 2),
                    )
                }
            }
        }

        // 3. Y un tostado mas fuerte pegado al borde roto, como el papel viejo.
        drawPath(
            caminoRoto(ancho, alto, Random(semilla)),
            color = escalarBrillo(borde, 0.72f).copy(alpha = 0.55f),
            style = Stroke(width = max(3f, lado * 0.012f)),
        )
    }

    /**
     * EL BORDE ROTO: la mitad del efecto, y cuesta veinte lineas.
     *
     * Sin esto el pergamino es un rectangulo beige, que no evoca nada.
     */
    private fun caminoRoto(ancho: Float, alto: Float, azar: Random): Path {
        val mordisco = min(ancho, alto) * 0.018f
        val porLado = 14
        val camino = Path()
        camino.moveTo(mordisco, mordisco)
        for (i in 1..porLado) {
            camino.lineTo(
                mordisco + ancho * i / porLado - mordisco * 2 * i / porLado,
                mordisco + (azar.nextFloat() - 0.5f) * mordisco * 2,
            )
        }
        for (i in 1..porLado) {
            camino.lineTo(
                ancho - mordisco + (azar.nextFloat() - 0.5f) * mordisco * 2,
                mordisco + alto * i / porLado - mordisco * 2 * i / porLado,
            )
        }
        for (i in porLado downTo 1) {
            camino.lineTo(
                mordisco + ancho * i / porLado - mordisco * 2 * i / porLado,
                alto - mordisco + (azar.nextFloat() - 0.5f) * mordisco * 2,
            )
        }
        for (i in porLado downTo 1) {
            camino.lineTo(
                mordisco + (azar.nextFloat() - 0.5f) * mordisco * 2,
                mordisco + alto * i / porLado - mordisco * 2 * i / porLado,
            )
        }
        camino.close()
        return camino
    }

    // ------------------------------------------------------------------

    /**
     * El `deriveColor` de JavaFX, que en Compose no existe: multiplica el
     * brillo dejando el alfa en paz.
     */
    fun escalarBrillo(c: Color, factor: Float): Color = Color(
        red = (c.red * factor).coerceIn(0f, 1f),
        green = (c.green * factor).coerceIn(0f, 1f),
        blue = (c.blue * factor).coerceIn(0f, 1f),
        alpha = c.alpha,
    )
}
