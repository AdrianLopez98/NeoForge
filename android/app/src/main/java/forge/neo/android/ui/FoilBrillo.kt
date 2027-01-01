package forge.neo.android.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.rotate
import kotlin.math.abs
import kotlin.math.floor

/**
 * EL BRILLO DE LAS FOIL (decision 252).
 *
 * Discord, 06-10-2026: *"I have set the cards to foil but when i play a game the
 * foil versions aren't visible yet"*.  El foil se guardaba en el mazo y no se
 * pintaba en ningun sitio: la decision 49 dejo fuera el efecto porque entonces
 * no existia aqui.
 *
 * Es el del escritorio (`CardNode`, `FoilClock`), las dos mismas capas:
 * - **la difraccion**: rayas diagonales finas de color en modo SCREEN, que
 *   aclaran el arte en vez de tenirlo;
 * - **el reflejo**: una banda clara que cruza la carta inclinada 22 grados,
 *   cada siete segundos, con su desfase por carta (numero aureo: cuarenta foil
 *   destellando a la vez parecen un estrobo).
 *
 * **UN solo reloj para todas** ([FoilReloj]) y la fase se lee **solo al
 * dibujar**: mover el reflejo repinta la carta, no recompone la pantalla.  Y
 * el reloj duerme cuando no hay ninguna foil a la vista.
 */
internal object FoilReloj {
    /** La fase del ciclo de siete segundos, de 0 a 1. */
    val fase = mutableFloatStateOf(0f)

    /** Cuantas foil hay en pantalla.  Con ninguna, el reloj no despierta. */
    val enPantalla = mutableIntStateOf(0)

    /**
     * El ajuste "Brillo de las foil" (la clave del escritorio).
     *
     * ⚠️ NO se lee al crear el objeto: [Motor] vive en [NeoTheme], que se
     * compone ANTES de arrancar el motor, y leer los ajustes ahi inicializa
     * `ForgeConstants` sin rutas - la clase se queda rota para todo el
     * proceso y el arranque falla con `NoClassDefFoundError` (visto en el
     * emulador).  Se lee con la primera foil que se dibuja ([asegurarLeido]),
     * que ya es con el motor en marcha.
     */
    var encendido by mutableStateOf(true)
    private var leido = false

    fun asegurarLeido() {
        if (!leido) {
            leido = true
            encendido = leer()
        }
    }

    fun leer(): Boolean = runCatching { Ajustes.leerBool(forge.neo.NeoSettings.FOIL_EFFECT, true) }.getOrDefault(true)

    private var semilla = 0.0

    @Synchronized
    fun siguienteDesfase(): Float {
        semilla += 0.6180339887
        semilla -= floor(semilla)
        return semilla.toFloat()
    }

    private const val PERIODO_NS = 7_000_000_000L

    /**
     * El motor del reloj.  Va una vez, en [NeoTheme], que es la raiz de las
     * dos actividades.  ~30 Hz, y a 15 con mas de dieciseis foil a la vista:
     * se degradan todas a la vez, que no se nota; la mitad quietas, si.
     */
    @Composable
    fun Motor() {
        LaunchedEffect(Unit) {
            while (true) {
                if (enPantalla.intValue <= 0 || !encendido) {
                    kotlinx.coroutines.delay(400)
                    continue
                }
                withFrameNanos { ahora -> fase.floatValue = (ahora % PERIODO_NS) / PERIODO_NS.toFloat() }
                kotlinx.coroutines.delay(if (enPantalla.intValue > 16) 66 else 33)
            }
        }
    }

    /** Rayas finas de color, en modo SCREEN.  Se recalcula solo si cambia el ancho. */
    fun difraccion(ancho: Float): Brush = Brush.linearGradient(
        colors = listOf(
            Color(255, 170, 90, 23),
            Color(120, 255, 205, 23),
            Color(110, 190, 255, 23),
            Color(215, 140, 255, 23),
            Color(255, 170, 90, 23),
        ),
        start = Offset.Zero,
        end = Offset(ancho * 0.11f, ancho * 0.11f),
        tileMode = TileMode.Repeated,
    )

    /** La banda del reflejo, horizontal; se inclina al dibujarla. */
    fun reflejo(x0: Float, ancho: Float): Brush = Brush.horizontalGradient(
        0.00f to Color(255, 255, 255, 0),
        0.26f to Color(140, 255, 220, 33),
        0.42f to Color(255, 255, 255, 43),
        0.50f to Color(255, 255, 255, 102),
        0.58f to Color(255, 255, 255, 43),
        0.74f to Color(205, 155, 255, 33),
        1.00f to Color(255, 255, 255, 0),
        startX = x0,
        endX = x0 + ancho,
    )
}

/** El degradado de rayas de una carta, rehecho solo si cambia su ancho. */
private class RayasDeLaCarta {
    private var ancho = -1f
    private var rayas: Brush? = null
    fun para(w: Float): Brush {
        val r = rayas
        if (r != null && ancho == w) return r
        return FoilReloj.difraccion(w).also { rayas = it; ancho = w }
    }
}

/** Recorrido del reflejo (en anchos de carta) y cuanto de el pisa la carta, como en el escritorio. */
private const val RECORRIDO = 2.2f
private const val SOBRE_LA_CARTA = 1.08f

/**
 * La capa de brillo de una carta foil.  Con [activo] falso no hace nada (ni
 * cuenta en el reloj).  Se pone encima de la foto, dentro del recorte de la
 * carta.
 */
@Composable
internal fun Modifier.brilloFoil(activo: Boolean): Modifier {
    if (activo) FoilReloj.asegurarLeido()
    val vivo = activo && FoilReloj.encendido
    if (!vivo) return this
    DisposableEffect(Unit) {
        FoilReloj.enPantalla.intValue++
        onDispose { FoilReloj.enPantalla.intValue-- }
    }
    val desfase = remember { FoilReloj.siguienteDesfase() }
    // Las rayas se guardan en un objeto normal y NO en un estado: escribir un
    // estado mientras se dibuja volveria a pedir el dibujo, en bucle.
    val tinta = remember { RayasDeLaCarta() }
    return this.drawWithContent {
        drawContent()
        val w = size.width
        val h = size.height
        val rayas = tinta.para(w)
        drawRect(rayas, blendMode = BlendMode.Screen)

        // El reflejo: la fase se lee AQUI, al dibujar (no recompone).
        var p = FoilReloj.fase.floatValue + desfase
        p -= floor(p)
        val tx = p * RECORRIDO - RECORRIDO / 2f
        if (abs(tx) < SOBRE_LA_CARTA) {
            val banda = w * 0.34f
            val x0 = w / 2f + tx * w - banda / 2f
            rotate(22f, pivot = Offset(w / 2f, h / 2f)) {
                drawRect(
                    FoilReloj.reflejo(x0, banda),
                    topLeft = Offset(x0, -h * 0.3f),
                    size = Size(banda, h * 1.6f),
                )
            }
        }
    }
}
