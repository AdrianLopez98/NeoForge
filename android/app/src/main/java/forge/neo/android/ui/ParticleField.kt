package forge.neo.android.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.Canvas
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import kotlin.math.PI
import kotlin.math.sin
import kotlin.random.Random

/**
 * EL FONDO VIVO: motas de mana subiendo, con brillo.
 *
 * Es lo primero que hace este proyecto que el de escritorio no podia hacer bien
 * (ver las notas de diseño, decision 8). Y es a proposito la primera pieza visual: no
 * pinta informacion, asi que se puede experimentar con ella sin arriesgar
 * legibilidad, y de paso deja fijado el patron que van a seguir todos los
 * efectos.
 *
 * TRES DECISIONES QUE NO SE VEN LEYENDO:
 *
 * 1. UN SOLO RELOJ. Un  withFrameNanos  reparte el tiempo a las N motas. Es la
 *    misma decision que FoilClock en el escritorio: cuarenta relojes
 *    despertando cuarenta veces por segundo en una mesa llena es como se hunde
 *    una interfaz que va bien.
 *
 * 2. CERO RESERVA DE MEMORIA POR FOTOGRAMA. Las motas son arrays de float que
 *    se crean una vez y se mutan. Un  List<Particle>  reconstruido en cada
 *    frame es basura para el recolector 60 veces por segundo, y en un movil eso
 *    se nota en la bateria antes que en los fps.
 *
 * 3. EL BRILLO ES UN DEGRADADO RADIAL, no un desenfoque. RenderEffect pide API
 *    31 y AGSL pide 33; el minSdk es 26 (decision 6). Un degradado radial se ve
 *    practicamente igual a este tamano y funciona en todas.
 *
 * @param cuantas cuantas motas. 28 en una tablet es discreto; subirlo mucho
 *   deja de ser ambiente y empieza a ser ruido (y calor).
 * @param intensidad 0f apaga el efecto del todo sin quitar el Composable.
 */
@Composable
fun ParticleField(
    modifier: Modifier = Modifier,
    cuantas: Int = 28,
    intensidad: Float = 1f,
    semilla: Int = 7,
) {
    if (intensidad <= 0f || cuantas <= 0) return

    val motas = remember(cuantas, semilla) { Motas(cuantas, Random(semilla)) }
    var tiempo by remember { mutableFloatStateOf(0f) }

    // Un solo bucle. Se cancela solo cuando el Composable sale de la
    // composicion, asi que no hay nada que apagar a mano.
    LaunchedEffect(motas) {
        var anterior = 0L
        while (true) {
            withFrameNanos { ahora ->
                if (anterior != 0L) {
                    // Delta acotado: si la app vuelve de segundo plano, el
                    // salto puede ser de segundos y las motas darian un
                    // brinco feisimo.
                    val dt = ((ahora - anterior) / 1_000_000_000.0f).coerceIn(0f, 0.05f)
                    tiempo += dt
                    motas.avanzar(dt)
                }
                anterior = ahora
            }
        }
    }

    Canvas(modifier) {
        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f) return@Canvas

        for (i in 0 until motas.n) {
            val x = motas.x[i] * w
            // y va de 1 (abajo) a 0 (arriba): las motas SUBEN, como el mana.
            val y = motas.y[i] * h
            val r = motas.r[i] * minOf(w, h)

            // Balanceo lateral suave. Cada mota lleva su propio desfase, si no
            // se mueven todas a la vez y parece un banco de peces.
            val vaiven = sin(tiempo * motas.vel[i] * 2f + motas.fase[i]) * r * 1.6f

            // Entra y sale con suavidad por los dos bordes: una mota que
            // desaparece de golpe en el borde superior se ve como un fallo.
            val borde = (motas.y[i] * 3f).coerceAtMost(1f) *
                ((1f - motas.y[i]) * 3f).coerceAtMost(1f)
            val alpha = motas.alpha[i] * borde * intensidad

            if (alpha <= 0.01f) continue

            val centro = Offset(x + vaiven, y)
            val color = motas.color[i]

            // El halo: degradado radial que se apaga a transparente.
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(color.copy(alpha = alpha * 0.55f), Color.Transparent),
                    center = centro,
                    radius = r * 4.5f,
                ),
                radius = r * 4.5f,
                center = centro,
            )
            // El nucleo.
            drawCircle(
                color = color.copy(alpha = alpha),
                radius = r,
                center = centro,
            )
        }
    }
}

/**
 * Las motas, en arrays paralelos. Feo de leer y correcto de ejecutar: cero
 * objetos por fotograma (ver decision 2 de arriba).
 */
private class Motas(val n: Int, rnd: Random) {
    val x = FloatArray(n)
    val y = FloatArray(n)
    val r = FloatArray(n)
    val vel = FloatArray(n)
    val fase = FloatArray(n)
    val alpha = FloatArray(n)
    val color = Array(n) { Color.White }

    /**
     * Los cinco colores de Magic mas el incoloro. Se usan los canonicos
     * apagados: a todo brillo, seis colores saturados de fondo compiten con el
     * arte de las cartas, que es justo lo que la seccion 6 del escritorio dice
     * que no puede pasar.
     */
    private val paleta = listOf(
        Color(0xFFF8E7B5), // W
        Color(0xFF7FB3E8), // U
        Color(0xFF9B8AA6), // B
        Color(0xFFE08C7A), // R
        Color(0xFF86C79B), // G
        Color(0xFF8D9AAB), // incoloro
    )

    init {
        for (i in 0 until n) {
            x[i] = rnd.nextFloat()
            y[i] = rnd.nextFloat()
            r[i] = 0.0015f + rnd.nextFloat() * 0.0035f
            vel[i] = 0.010f + rnd.nextFloat() * 0.028f
            fase[i] = rnd.nextFloat() * (2f * PI.toFloat())
            alpha[i] = 0.25f + rnd.nextFloat() * 0.45f
            color[i] = paleta[rnd.nextInt(paleta.size)]
        }
    }

    fun avanzar(dt: Float) {
        for (i in 0 until n) {
            y[i] -= vel[i] * dt
            if (y[i] < -0.05f) {
                // Reaparece por abajo, en otra columna: si volviera a la misma
                // se ve la cinta transportadora.
                y[i] = 1.05f
                x[i] = (x[i] + 0.37f) % 1f
            }
        }
    }
}
