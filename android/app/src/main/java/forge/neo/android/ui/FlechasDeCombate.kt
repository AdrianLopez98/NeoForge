package forge.neo.android.ui

import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.dp
import forge.neo.match.ArrowShape
import forge.neo.match.SignatureSprite
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlinx.coroutines.channels.Channel

/**
 * LAS FLECHAS DEL COMBATE: quien pega a quien, dibujado.
 *
 * Esto sustituye a un rotulo que estaba **mal escrito y encima confundia**: una
 * atacante sin bloqueadores llevaba la palabra `PASA` encima, y reportado
 * jugando (12-09-2026) - *"puede dar a confusion ese pasa, de que estas pasando
 * y no atacando con esa criatura"*.  Tenia razon: en Magic "pasar" es lo que se
 * hace con la prioridad, o sea justo lo contrario de atacar.
 *
 * Y la alternativa no era escribirlo mejor.  Lo que hace falta saber en combate
 * son **parejas** - esta criatura contra ese jugador, esta otra delante de
 * aquella -, y una pareja no se dice con una palabra pegada a una de las dos
 * mitades: hay que unirlas.  Es lo que hace Arena, lo que hace nuestro
 * escritorio (`CombatOverlay`) y lo que hace cualquiera con un dedo encima de
 * la mesa.  El `TableModels.kt` de este proyecto llego a decir *"en una tablet
 * no hay sitio para flechas entre dos franjas"*, y era falso: las dos franjas
 * estan una encima de la otra, que es exactamente por donde pasa la flecha.
 *
 * **Dos flechas y significan cosas distintas:**
 *
 *  - **roja, de la atacante a lo que ataca** (el jugador, un planeswalker, una
 *    batalla).  Solida y gruesa cuando **nadie la ha bloqueado**, que es la
 *    informacion mas cara de la fase: eso es danyo que entra.  Si la han
 *    bloqueado se queda fina y apagada - sigue apuntando a donde iba, que es
 *    como se ve que el golpe se ha quedado por el camino.
 *  - **dorada (decision 646; antes azul), del bloqueador a la atacante** a la que le sale al paso.  La
 *    direccion importa: el bloqueador va HACIA la atacante, no al reves.
 *
 * ⚠️ **Esto no sabe nada de reglas.**  Quien empareja es el motor
 * (`CombatView`, ver `AndroidMatchUI.emparejar`); aqui solo se unen dos
 * rectangulos con una linea.
 */

// ---------------------------------------------------------------------------
//  Donde esta cada cosa
// ---------------------------------------------------------------------------

/**
 * Lo que se puede senyalar con una flecha: una carta de la mesa o un jugador.
 *
 * Los dos por **id del motor**, que es la unica identidad estable que hay - el
 * nombre no vale ni para las cartas (diez Bosques) ni para los jugadores (dos
 * IAs pueden llamarse igual).
 */
sealed interface ClaveDeMesa {
    data class Carta(val id: Int) : ClaveDeMesa
    data class Jugador(val id: Int) : ClaveDeMesa
    /** La chapa de la pila: de ahi salen las flechas de objetivo (decision 151). */
    data object Pila : ClaveDeMesa
}

/**
 * DONDE ESTA CADA CARTA Y CADA JUGADOR, en pixeles y ahora mismo.
 *
 * Es el unico sitio del proyecto donde la interfaz mira posiciones de pantalla,
 * y hace falta: una flecha no se puede colocar con un `Modifier`.
 *
 * **Se guarda un `Rect` ya resuelto, no las coordenadas vivas**, por dos
 * motivos: un `LayoutCoordinates` deja de valer en cuanto su nodo se va (y en
 * una mesa las cartas se van cada turno), y un rectangulo es un valor - cambia,
 * el mapa de estado se entera y la flecha se vuelve a pintar sola.
 *
 * Y se guarda **en coordenadas de la raiz**: la mesa vive dentro de una capa
 * que se escala con el pellizco (decision 67), asi que los pixeles de dentro de
 * esa capa no son los de la pantalla.  `localToRoot` aplica esa escala, o sea
 * que las flechas acompanyan al zoom sin saber que existe.
 */
class PosicionesDeMesa {
    private val donde = mutableStateMapOf<ClaveDeMesa, Rect>()

    /** Donde empieza el lienzo, para pasar de coordenadas de raiz a las suyas. */
    var origen by mutableStateOf(Offset.Zero)

    /**
     * Donde esta la linea del centro (la del combate y las fases), en
     * coordenadas de raiz, o null.  Las atacantes se adelantan hacia ella y no
     * deben pisarla (decision 578).
     */
    var lineaDeCombate by mutableStateOf<Rect?>(null)

    fun anotar(clave: ClaveDeMesa, coords: LayoutCoordinates, recorte: Rect? = null) {
        if (!coords.isAttached) return
        // Una carta que se esta yendo encoge o se aleja, pero su sitio es el que era (decision 844).
        if (clave is ClaveDeMesa.Carta && Fantasmas.moviendose(clave.id)) return
        // Las dos esquinas TRANSFORMADAS, no la posicion mas el tamanyo: el
        // tamanyo es el de antes de escalar, y con la mesa acercada la flecha
        // apuntaria a un rectangulo del tamanyo equivocado.  Se ordenan porque
        // una carta girada 90 grados devuelve las esquinas cambiadas.
        val a = coords.localToRoot(Offset.Zero)
        val b = coords.localToRoot(
            Offset(coords.size.width.toFloat(), coords.size.height.toFloat())
        )
        var r = Rect(minOf(a.x, b.x), minOf(a.y, b.y), maxOf(a.x, b.x), maxOf(a.y, b.y))
        // En un carril que se desplaza (decision 417), lo que queda fuera se
        // ancla a su borde: la flecha sale de ahi y no de fuera de la fila.
        if (recorte != null) {
            val izq = r.left.coerceIn(recorte.left, recorte.right)
            val der = r.right.coerceIn(izq, recorte.right)
            r = Rect(izq, r.top, maxOf(der, izq + 1f), r.bottom)
        }
        if (donde[clave] != r) donde[clave] = r
    }

    /**
     * Se olvida al desaparecer, y no es limpieza: una carta que se sale de su
     * fila al desplazarla deja de estar compuesta, y sin borrarla la flecha
     * seguiria apuntando a donde estuvo.
     */
    fun olvidar(clave: ClaveDeMesa) {
        donde.remove(clave)?.let { ultimas[clave] = it to System.nanoTime() }
        if (ultimas.size > 64) {
            val ahora = System.nanoTime()
            ultimas.entries.removeAll { ahora - it.value.second > RECIENTE_NS }
        }
    }

    /**
     * Donde estaba lo que se acaba de ir, un momento (decision 412): el hechizo
     * se resuelve y su objetivo ya va camino del cementerio, pero el destello
     * tiene que salir donde estaba.  Un mapa normal y no de estado: solo lo
     * leen los destellos, en cada fotograma.
     */
    private val ultimas = HashMap<ClaveDeMesa, Pair<Rect, Long>>()

    /**
     * En coordenadas de la RAIZ, y si se acaba de ir (1,5 s), donde estaba.
     * Solo para los destellos: una flecha no debe apuntar a algo que ya no
     * esta en la partida.
     */
    fun enRaiz(clave: ClaveDeMesa): Rect? =
        donde[clave] ?: ultimas[clave]?.takeIf { System.nanoTime() - it.second < RECIENTE_NS }?.first

    /** En coordenadas de la raiz, y solo si esta en pantalla en este momento. */
    fun ahoraMismo(clave: ClaveDeMesa): Rect? = donde[clave]

    /** Todo lo que hay anotado ahora mismo.  Para la prueba de los destellos. */
    fun claves(): List<ClaveDeMesa> = donde.keys.toList()

    private companion object {
        const val RECIENTE_NS = 1_500_000_000L
    }

    /** En coordenadas del lienzo.  Nulo = no esta en pantalla ahora mismo. */
    fun de(clave: ClaveDeMesa): Rect? = donde[clave]?.translate(-origen.x, -origen.y)

    /**
     * Si en este punto (coordenadas de raiz) hay una carta o una chapa.  Lo usa
     * "tocar la mesa vacia" (Ajustes.TOCAR_MESA_ACTUA) para no pasar prioridad
     * con un toque que caia sobre una carta que no se lo ha quedado.
     */
    fun hayAlgoEn(punto: Offset): Boolean = donde.values.any { it.contains(punto) }

    /**
     * Si este recuadro (coordenadas de raiz) pisa algo de lo que cumple [que].
     * Lo usa el aviso para apartarse de lo que hay que tocar (decision 561).
     */
    fun pisa(recuadro: Rect, que: (ClaveDeMesa) -> Boolean): Boolean =
        donde.any { que(it.key) && it.value.overlaps(recuadro) }
}

/**
 * El cuaderno de posiciones de la mesa que se esta pintando.
 *
 * Va por `CompositionLocal` y no por parametro porque quien lo rellena esta
 * cuatro niveles mas abajo - la baldosa y la barra del jugador - y a los tres
 * de en medio no les importa.  Es la misma razon que [LocalPantallaCorta].
 *
 * Nulo fuera de una mesa: asi una carta pintada en un menu no anota nada.
 */
val LocalPosicionesDeMesa = staticCompositionLocalOf<PosicionesDeMesa?> { null }

/**
 * Lo que se ve de un carril que se desplaza, en coordenadas de la raiz (decision
 * 417).  Null fuera de uno: entonces nada se recorta.
 */
val LocalRecorteDeCarril = androidx.compose.runtime.compositionLocalOf<Rect?> { null }

/** Apunta donde queda esto, para que se le pueda dibujar una flecha. */
@Composable
fun Modifier.anotaPosicion(clave: ClaveDeMesa): Modifier {
    val cuaderno = LocalPosicionesDeMesa.current ?: return this
    val recorte = LocalRecorteDeCarril.current
    DisposableEffect(clave, cuaderno) {
        onDispose { cuaderno.olvidar(clave) }
    }
    return this.onGloballyPositioned { cuaderno.anotar(clave, it, recorte) }
}

// ---------------------------------------------------------------------------
//  Dibujarlas
// ---------------------------------------------------------------------------

/**
 * EL LIENZO DE LAS FLECHAS, por encima de la mesa y por debajo de los paneles.
 *
 * Va **fuera de la capa que escala la mesa** a proposito: dentro tendria que
 * deshacer la escala para saber donde pintar, y aqui basta con leer los
 * rectangulos ya transformados de [PosicionesDeMesa].
 *
 * No captura ni un gesto: es `Canvas`, o sea que el dedo lo atraviesa.  Una
 * flecha que se comiera un toque sobre una criatura seria un bloqueo que no se
 * puede declarar.
 *
 * COMO SE PINTAN (decision 844): la forma la da el jar (`ArrowShape`), la misma
 * del escritorio: una cinta que engorda hacia su destino, con la punta tallada y
 * un filo de luz.  Son DOS capas: las flechas, que solo se repintan cuando algo se
 * mueve, y la luz que recorre lo que va a llegar (el ataque que nadie para, el
 * hechizo a su objetivo), que da unas pasadas y se para.  Antes latian sin
 * descanso: sesenta veces por segundo se rehacia cada trazo mientras pensabas.
 *
 * CON MUCHAS (decision 855; Discord, 23-12-2026: tirones al atacar con veinte).
 * Cada carta que gira o se adelanta mueve su flecha, y una entera son cuatro
 * trazos suavizados que no se guardan: con 23, la grafica no llegaba a tiempo.
 * Mientras se mueven van todas en una malla de triangulos ([MallaDeFlechas]);
 * quietas, enteras y guardadas en una capa.
 */
@Composable
private fun LienzoDeFlechas(posiciones: PosicionesDeMesa, modifier: Modifier, poner: DrawScope.(Flechas) -> Unit) {
    val flechas = remember { Flechas() }
    LaunchedEffect(flechas) {
        while (true) {
            flechas.avisos.receive()
            var inicio = withFrameNanos { it }
            var enteras = false
            while (true) {
                val t = withFrameNanos { it }
                if (flechas.avisos.tryReceive().isSuccess) {
                    inicio = t
                    enteras = false
                    flechas.correr = -1L
                }
                val s = (t - inicio) / 1e9
                if (!enteras) {
                    flechas.crecer++
                    enteras = s > Flechas.CRECE
                }
                if (s > Flechas.PASADAS * Flechas.RECORRE) break
                // Sin ningun punto que pintar, el reloj sobra: repintaba la mesa cinco segundos para nada.
                if (flechas.conChispas()) flechas.correr = t else if (enteras) break
            }
            flechas.correr = -1L
        }
    }
    LaunchedEffect(flechas) {
        while (true) {
            flechas.movidas.receive()
            flechas.quietas = false
            do withFrameNanos { } while (System.nanoTime() - flechas.ultimoCambio < Flechas.REPOSO_NS)
            flechas.quietas = true
        }
    }
    Box(modifier.clipToBounds().onGloballyPositioned { posiciones.origen = it.localToRoot(Offset.Zero) }) {
        Canvas(
            Modifier.fillMaxSize().graphicsLayer {
                compositingStrategy = if (flechas.quietas && flechas.muchas) CompositingStrategy.Offscreen else CompositingStrategy.Auto
            }
        ) {
            flechas.crecer
            flechas.quietas
            flechas.empezar()
            poner(flechas)
            drawIntoCanvas { flechas.acabar(it.nativeCanvas) }
        }
        Canvas(Modifier.fillMaxSize().graphicsLayer { }) {
            if (flechas.correr >= 0) drawIntoCanvas { flechas.chispas(it.nativeCanvas) }
        }
    }
}

/** Las que hay puestas.  Todo desde el hilo de interfaz. */
private class Flechas {
    private class Puesta {
        val dibujo = DibujoDeFlecha()
        var nacida = -1L
        var vista = false
        var fluye = false
        var alfa = 1f
        var chispa: Piezas.Pieza? = null
        var colorDeChispa = 0
    }

    private val todas = LinkedHashMap<Pair<ClaveDeMesa, ClaveDeMesa>, Puesta>()

    /** Una acaba de salir: el reloj se pone en marcha.  Sin ninguna nueva no hay ni reloj. */
    val avisos = Channel<Unit>(Channel.CONFLATED)

    /** Alguna ha cambiado de forma: mientras dure, y si son muchas, se pintan a lo barato. */
    val movidas = Channel<Unit>(Channel.CONFLATED)
    var ultimoCambio = 0L
        private set
    var quietas by mutableStateOf(true)
    val muchas get() = todas.size > MUCHAS
    private var cambia = false
    private val malla = MallaDeFlechas()
    var crecer by mutableIntStateOf(0)
    var correr by mutableLongStateOf(-1L)

    fun empezar() {
        cambia = false
        todas.values.forEach { it.vista = false }
    }

    fun acabar(c: android.graphics.Canvas) {
        todas.values.removeAll { !it.vista }
        // La grafica no pinta mallas hasta Android 10: antes, solo la cinta.
        if (muchas && (cambia || !quietas) && android.os.Build.VERSION.SDK_INT >= 29) {
            malla.vaciar()
            todas.values.forEach { malla.anyadir(it.dibujo, it.alfa) }
            malla.pintar(c)
        } else if (muchas && (cambia || !quietas)) {
            todas.values.forEach { it.dibujo.pintarCinta(c, it.alfa) }
        } else {
            todas.values.forEach { it.dibujo.pintar(c, it.alfa) }
        }
        if (cambia) {
            ultimoCambio = System.nanoTime()
            movidas.trySend(Unit)
        }
    }

    /** Los del escritorio, hasta [MAX_PUNTOS] en toda la mesa.  Es un efecto: se apaga con los demas. */
    private fun puntosPorFlecha(): Int {
        if (!Destellos.encendido) return 0
        val vivas = todas.values.count { it.vista && it.fluye }
        return if (vivas == 0) 0 else min(2, MAX_PUNTOS / vivas)
    }

    fun conChispas() = puntosPorFlecha() > 0

    fun DrawScope.flecha(
        de: ClaveDeMesa, a: ClaveDeMesa, desde: Rect, hasta: Rect, bloqueo: Boolean, grosor: Float, color: Color, alfa: Float, fluye: Boolean,
    ) {
        val p = todas.getOrPut(de to a) { Puesta() }
        if (p.nacida < 0) {
            p.nacida = System.nanoTime()
            avisos.trySend(Unit)
        }
        p.vista = true
        p.fluye = fluye
        p.alfa = alfa
        // En un movil, algo mas finas que en una tablet: miden lo que las cartas.
        val g = grosor.dp.toPx() * (size.height / density / 900f).coerceIn(0.62f, 1.6f)
        // Sale disparada y frena al llegar: dice de quien sale sin buscar la punta.
        val u = ((System.nanoTime() - p.nacida) / 1e9 / CRECE).coerceIn(0.0, 1.0)
        val crece = if (u >= 1) 1.0 else max(0.08, 1 - (1 - u) * (1 - u) * (1 - u))
        val argb = color.toArgb()
        if (p.dibujo.poner(desde, hasta, bloqueo, !bloqueo && de is ClaveDeMesa.Carta, g, argb, crece)) cambia = true
        if (fluye && (p.chispa == null || p.colorDeChispa != argb)) {
            p.colorDeChispa = argb
            p.chispa = Piezas.pedir(SignatureSprite.BEAD.`in`(argb and 0xFFFFFF), g * 7.0 / SignatureSprite.UNIT)
        }
    }

    /** La luz que las recorre, del que ataca al que recibe.  Un bloqueo es un muro, y esta quieto. */
    fun chispas(c: android.graphics.Canvas) {
        val cada = puntosPorFlecha()
        if (cada == 0) return
        for (p in todas.values) {
            val pieza = p.chispa ?: continue
            val bmp = pieza.bmp ?: continue
            if (!p.vista || !p.fluye) continue
            for (i in 0 until cada) {
                val t = ((correr - p.nacida) / 1e9 / RECORRE + i.toDouble() / cada).mod(1.0)
                p.dibujo.forma.point(t * 0.97, punto)
                val giro = Math.toRadians(p.dibujo.forma.heading(t * 0.97))
                val k = p.dibujo.forma.width() * 7 * (0.65 + 0.35 * t) / (SignatureSprite.UNIT * pieza.pxPorUnidad)
                val cos = (cos(giro) * k).toFloat()
                val sin = (sin(giro) * k).toFloat()
                // Centrada en su cabeza, con la cola por detras.
                val py = pieza.baseY - 84 * pieza.pxPorUnidad
                valores[0] = cos
                valores[1] = -sin
                valores[2] = punto[0].toFloat() - cos * pieza.baseX + sin * py
                valores[3] = sin
                valores[4] = cos
                valores[5] = punto[1].toFloat() - sin * pieza.baseX - cos * py
                matriz.setValues(valores)
                // Se enciende al salir y se apaga justo en la punta.
                pincel.alpha = (min(1.0, min(t / 0.18, (1 - t) / 0.10)) * 255).toInt()
                c.drawBitmap(bmp, matriz, pincel)
            }
        }
    }

    private val punto = DoubleArray(2)
    private val matriz = Matrix()
    private val valores = floatArrayOf(1f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 1f)
    private val pincel = Paint(Paint.FILTER_BITMAP_FLAG)

    companion object {
        /** Lo que tarda en llegar a su destino la que acaba de salir. */
        const val CRECE = 0.2

        /** Y una chispa en recorrerla; a las cuatro pasadas ya se ha visto, y se para. */
        const val RECORRE = 1.15
        const val PASADAS = 4

        /** Desde aqui, a lo barato mientras se mueven. */
        const val MUCHAS = 6

        /** Puntos de luz a la vez en toda la mesa, como mucho: con mas atacantes, ninguno. */
        const val MAX_PUNTOS = 16

        /** Sin moverse este rato, ya estan en su sitio.  Mas que un tiron: con 60 ms, uno en pleno giro las pintaba enteras y daba otro. */
        const val REPOSO_NS = 200_000_000L
    }
}

/** UNA FLECHA: se rehace cuando se mueve algo ([poner]) y el resto del tiempo solo se pinta. */
internal class DibujoDeFlecha {
    val forma = ArrowShape()
    private val cuerpo = Path()
    private val filo = Path()
    private val enSombra = Path()
    var color = 0
        private set
    var macizo = false
        private set
    var reborde = 0f
        private set

    private val debajo = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL_AND_STROKE
        strokeJoin = Paint.Join.ROUND
    }
    private val relleno = Paint(Paint.ANTI_ALIAS_FLAG)
    private val luz = Paint(Paint.ANTI_ALIAS_FLAG)
    private val sombra = Paint(Paint.ANTI_ALIAS_FLAG)

    /** @param sube la de un ataque: sale del borde de la carta que da al rival (`ArrowShape.aim`)
     *  @return si ha cambiado algo desde la ultima vez */
    fun poner(desde: Rect, hasta: Rect, bloqueo: Boolean, sube: Boolean, grosor: Float, argb: Int, crece: Double): Boolean {
        val movida = forma.aim(
            desde.left.toDouble(), desde.top.toDouble(), desde.width.toDouble(), desde.height.toDouble(),
            hasta.left.toDouble(), hasta.top.toDouble(), hasta.width.toDouble(), hasta.height.toDouble(), bloqueo, sube, grosor.toDouble(), crece,
        )
        if ((!movida && argb == color) || forma.isEmpty) return movida
        color = argb
        macizo = bloqueo
        reborde = max(3f, grosor * 0.55f) / 2
        trazar(cuerpo, forma.body)
        trazar(filo, forma.light)
        trazar(enSombra, forma.shade)
        debajo.strokeWidth = reborde * 2
        val a = DoubleArray(2)
        val b = DoubleArray(2)
        forma.point(0.0, a)
        forma.point(1.0, b)
        val oscuro = mezclar(argb, 0x000000, 0.45f)
        // La del bloqueo, solida de punta a punta: con la bloqueadora justo debajo de
        // su atacante, una que nace transparente es un trazo de un dedo que no se ve.
        relleno.shader = LinearGradient(
            a[0].toFloat(), a[1].toFloat(), b[0].toFloat(), b[1].toFloat(),
            intArrayOf(if (bloqueo) oscuro else (oscuro and 0xFFFFFF) or (0x73 shl 24), argb or (0xFF shl 24), mezclar(argb, 0xFFFFFF, 0.28f)),
            floatArrayOf(0f, 0.45f, 1f), Shader.TileMode.CLAMP,
        )
        luz.shader = LinearGradient(
            a[0].toFloat(), a[1].toFloat(), b[0].toFloat(), b[1].toFloat(),
            intArrayOf(if (bloqueo) 0x4DFFFFFF else 0x00FFFFFF, 0x6BFFFFFF, 0xCCFFFFFF.toInt()), floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP,
        )
        return true
    }

    fun pintarCinta(c: android.graphics.Canvas, alfa: Float) {
        if (forma.isEmpty) return
        relleno.alpha = (alfa * 255).toInt()
        c.drawPath(cuerpo, relleno)
    }

    fun pintar(c: android.graphics.Canvas, alfa: Float) {
        if (forma.isEmpty) return
        // El reborde oscuro la separa de cualquier ilustracion.
        debajo.color = 0xFF090B10.toInt()
        debajo.alpha = (alfa * 184).toInt()
        relleno.alpha = (alfa * 255).toInt()
        luz.alpha = relleno.alpha
        sombra.color = ((alfa * 77).toInt() shl 24)
        c.drawPath(cuerpo, debajo)
        c.drawPath(cuerpo, relleno)
        c.drawPath(enSombra, sombra)
        c.drawPath(filo, luz)
    }

    private fun trazar(camino: Path, xy: DoubleArray) {
        camino.rewind()
        camino.moveTo(xy[0].toFloat(), xy[1].toFloat())
        for (i in 2 until xy.size step 2) camino.lineTo(xy[i].toFloat(), xy[i + 1].toFloat())
        camino.close()
    }

    companion object {
        fun mezclar(a: Int, b: Int, k: Float): Int {
            fun canal(s: Int) = (((a shr s) and 255) + ((((b shr s) and 255) - ((a shr s) and 255)) * k)).toInt() shl s
            return (0xFF shl 24) or canal(16) or canal(8) or canal(0)
        }
    }
}

/**
 * TODAS LAS FLECHAS EN UN SOLO DIBUJO, para mientras se mueven (decision 855).
 *
 * Misma silueta, mismo reborde y mismo degradado que [DibujoDeFlecha], en
 * triangulos: la grafica los pinta sin preparar nada.  Le falta el filo de luz y
 * el borde suavizado, que en dos decimas y en marcha no se ven.
 */
private class MallaDeFlechas {
    private var puntos = FloatArray(0)
    private var colores = IntArray(0)
    private var indices = ShortArray(0)
    private var n = 0
    private var k = 0
    private val pincel = Paint()

    fun vaciar() {
        n = 0
        k = 0
    }

    fun anyadir(d: DibujoDeFlecha, alfa: Float) {
        if (d.forma.isEmpty) return
        val xy = d.forma.body
        val total = xy.size / 2
        // Los de un lado, los tres de la punta, y los del otro lado a la vuelta.
        val lado = (total - 3) / 2
        if ((n + 2 * total) > Short.MAX_VALUE) return
        if (colores.size < n + 2 * total) {
            val cabe = max(2 * colores.size, n + 2 * total)
            puntos = puntos.copyOf(2 * cabe)
            colores = colores.copyOf(cabe)
        }
        val piezas = 2 * (6 * (lado - 1) + 3)
        if (indices.size < k + piezas) indices = indices.copyOf(max(2 * indices.size, k + piezas))
        val oscuro = DibujoDeFlecha.mezclar(d.color, 0x000000, 0.45f)
        val claro = DibujoDeFlecha.mezclar(d.color, 0xFFFFFF, 0.28f)
        val nace = if (d.macizo) 1f else 0x73 / 255f
        // Primero el reborde y encima la cinta.
        for (capa in 0..1) {
            val base = n
            for (i in 0 until total) {
                var x = xy[2 * i].toFloat()
                var y = xy[2 * i + 1].toFloat()
                val punta = i >= lado && i < lado + 3
                if (capa == 0) {
                    // Hacia fuera: del otro lado de la cinta, o del centro de la punta.
                    val ox: Double
                    val oy: Double
                    if (punta) {
                        ox = (xy[2 * lado] + xy[2 * lado + 2] + xy[2 * lado + 4]) / 3
                        oy = (xy[2 * lado + 1] + xy[2 * lado + 3] + xy[2 * lado + 5]) / 3
                    } else {
                        ox = xy[2 * (total - 1 - i)]
                        oy = xy[2 * (total - 1 - i) + 1]
                    }
                    val vx = (x - ox).toFloat()
                    val vy = (y - oy).toFloat()
                    val largo = max(0.001f, kotlin.math.hypot(vx, vy))
                    x += vx / largo * d.reborde
                    y += vy / largo * d.reborde
                }
                puntos[2 * n] = x
                puntos[2 * n + 1] = y
                colores[n] = if (capa == 0) {
                    ((alfa * 184).toInt() shl 24) or 0x090B10
                } else {
                    val t = if (punta) 1f else min(i, total - 1 - i) / (lado - 1f)
                    val tono = if (t < 0.45f) DibujoDeFlecha.mezclar(oscuro, d.color, t / 0.45f) else DibujoDeFlecha.mezclar(d.color, claro, (t - 0.45f) / 0.55f)
                    val a = if (t < 0.45f) nace + (1f - nace) * t / 0.45f else 1f
                    ((alfa * a * 255).toInt() shl 24) or (tono and 0xFFFFFF)
                }
                n++
            }
            for (i in 0 until lado - 1) {
                triangulo(base + i, base + i + 1, base + total - 1 - i)
                triangulo(base + i + 1, base + total - 2 - i, base + total - 1 - i)
            }
            triangulo(base + lado, base + lado + 1, base + lado + 2)
        }
    }

    private fun triangulo(a: Int, b: Int, c: Int) {
        indices[k++] = a.toShort()
        indices[k++] = b.toShort()
        indices[k++] = c.toShort()
    }

    fun pintar(c: android.graphics.Canvas) {
        if (k == 0) return
        c.drawVertices(android.graphics.Canvas.VertexMode.TRIANGLES, 2 * n, puntos, 0, null, 0, colores, 0, indices, 0, k, pincel)
    }
}

@Composable
fun FlechasDeCombate(
    combate: List<Enfrentamiento>,
    posiciones: PosicionesDeMesa,
    modifier: Modifier = Modifier,
) {
    // Los colores de Ajustes (decision 725); leidos aqui, fuera del Canvas,
    // para que cambiarlos vuelva a pintar.
    val colorAtaque = Ajustes.colorFlecha(true)
    val colorBloqueo = Ajustes.colorFlecha(false)
    LienzoDeFlechas(posiciones, modifier) { flechas ->
        // DONDE SE VE CADA CARTA DEL COMBATE, no donde esta (decision 214).
        // Con la fila apretada las cartas se solapan y la de la derecha va
        // encima: apuntar al rectangulo entero clavaba la punta en la vecina.
        val enCombate = (combate.map { it.atacante.id } + combate.flatMap { e -> e.bloqueadores.map { it.id } })
            .distinct()
            .mapNotNull { id -> posiciones.de(ClaveDeMesa.Carta(id))?.let { id to it } }
            .toMap()
        fun visible(id: Int): Rect? = enCombate[id]?.let { parteVisible(it, enCombate.values) }
        // Con muchos atacantes, mas finas: diez de las gordas eran un muro rojo sobre las cartas.
        val ataque = ArrowShape.attack(combate.count { it.pasaSinBloquear }).toFloat()

        combate.forEach { e ->
            val desde = visible(e.atacante.id) ?: return@forEach
            val atacante = ClaveDeMesa.Carta(e.atacante.id)

            // 1. LA ATACANTE CONTRA LO QUE ATACA.
            //
            // Puede no haber donde apuntar y es normal: en Commander a cuatro
            // solo se ve un rival cada vez, asi que un ataque contra otro no
            // tiene punta en esta pantalla.  Ahi lo dice el rotulo de la
            // baldosa, que para eso se ha quedado (ver `CuerpoDeBaldosa`).
            val blanco = when {
                e.defensorCarta >= 0 -> visible(e.defensorCarta) ?: posiciones.de(ClaveDeMesa.Carta(e.defensorCarta))
                e.defensorJugador >= 0 -> posiciones.de(ClaveDeMesa.Jugador(e.defensorJugador))
                else -> null
            }
            if (blanco != null) {
                // Parada, se queda fina y apagada: sigue diciendo adonde iba.
                val entra = e.pasaSinBloquear
                val a = if (e.defensorCarta >= 0) ClaveDeMesa.Carta(e.defensorCarta) else ClaveDeMesa.Jugador(e.defensorJugador)
                with(flechas) {
                    flecha(
                        atacante, a, desde, blanco, false, if (entra) ataque else ArrowShape.STOPPED.toFloat(), colorAtaque, if (entra) 1f else 0.45f, entra,
                    )
                }
            }

            // 2. Y QUIEN LE SALE AL PASO, cada uno con la suya.
            //
            // Del bloqueador HACIA la atacante: el que se mueve a ponerse
            // delante es el, y una flecha al reves se leeria como que la
            // atacante ha elegido con quien pelearse.
            //
            // DORADA (decision 646; Discord, 07-11-2026: *"The blocking arrows
            // and the dividing line in the middle are both blue, making them
            // hard to tell apart"*), como en Arena: el rojo es el ataque y el
            // morado los objetivos del stack.  Y por el hueco entre las filas
            // ([codo], que es la misma cuenta que hace `ArrowShape`).
            e.bloqueadores.forEach { b ->
                val suyo = visible(b.id) ?: return@forEach
                with(flechas) { flecha(ClaveDeMesa.Carta(b.id), atacante, suyo, desde, true, ArrowShape.BLOCK.toFloat(), colorBloqueo, 1f, false) }
            }
        }
    }
}

/**
 * LA PARTE QUE SE VE DE UNA CARTA SOLAPADA (decision 214).
 *
 * La otra mitad de [codo], del mismo informe (itch.io, 03-10-2026: la
 * flecha de una Sea Serpent parecia ir a un Dragon Whelp, que vuela).  Cuando
 * la fila no cabe, las cartas se solapan (`Tablero.repartir`) con la de la
 * derecha encima (`CarrilDeMesa`), y apuntar al centro del rectangulo ENTERO
 * de una carta tapada clava la punta en la vecina.  Se apunta al centro de lo
 * que se ve.
 *
 * Se recorta por la derecha con cada carta de [encima] que empieza dentro de
 * ella mas a la derecha y comparte altura: en un carril, esa es la que se pinta
 * encima (las del combate van todas a `zIndex` 500 + su orden).  Nunca se
 * queda en menos de una franja de 6 px, para que la flecha tenga donde acabar.
 */
internal fun parteVisible(r: Rect, encima: Collection<Rect>): Rect {
    var derecha = r.right
    for (o in encima) {
        if (o == r) continue
        val mismaAltura = o.top < r.bottom && o.bottom > r.top
        if (mismaAltura && o.left > r.left && o.left < derecha) derecha = o.left
    }
    return if (derecha >= r.right) r
    else Rect(r.left, r.top, maxOf(derecha, r.left + 6f), r.bottom)
}

/**
 * A QUE APUNTA LO DE ARRIBA DE LA PILA, dibujado (decision 151).
 *
 * Pedido desde itch.io (27-09-2026): *"la IA hace 3 de danyo con un instantaneo,
 * pero a que?"*.  La chapa lo escribia, en una linea de 8 sp que nadie lee; el
 * escritorio y Arena lo dibujan.  Una flecha violeta de la chapa a cada carta o
 * jugador objetivo - violeta para no confundirla con las del combate, que ya
 * usan el rojo y el azul.  Lo que no esta en la mesa (una carta de un
 * cementerio, un hechizo de la pila) no tiene donde apuntar y se queda en el
 * texto de la chapa.
 */
@Composable
fun FlechasDePila(
    cartas: List<Int>,
    jugadores: List<Int>,
    posiciones: PosicionesDeMesa,
    modifier: Modifier = Modifier,
) {
    LienzoDeFlechas(posiciones, modifier) { flechas ->
        val desde = posiciones.de(ClaveDeMesa.Pila) ?: return@LienzoDeFlechas
        val blancos = cartas.map { ClaveDeMesa.Carta(it) } + jugadores.map { ClaveDeMesa.Jugador(it) }
        blancos.forEach { k ->
            val hasta = posiciones.de(k) ?: return@forEach
            with(flechas) { flecha(ClaveDeMesa.Pila, k, desde, hasta, false, ArrowShape.TARGET.toFloat(), COLOR_OBJETIVO, 1f, true) }
        }
    }
}

/** El violeta de las flechas de objetivo.  Ni rojo (atacar) ni azul (bloquear). */
val COLOR_OBJETIVO = Color(0xFFB27CF0)

/**
 * LA FLECHA DEL BLOQUEADOR, POR EL HUECO ENTRE LAS FILAS (decision 214):
 * salida, los dos puntos de control de una S, y punta.  Nulo si las dos cartas
 * no dejan hueco entre ellas: entonces va la curva de siempre.
 *
 * Reportado en itch.io el 03-10-2026 con una captura: la linea azul de una Sea
 * Serpent parecia ir a un Dragon Whelp, que vuela - *"I don't think sea
 * serpent should be able to target my dragon welp (flying). My whelp however
 * survived"*.  El motor tenia razon y la flecha acababa en su atacante, pero
 * con el bloqueador lejos a un lado llegaba DE LADO, por el canto que mira al
 * bloqueador: la linea recorria la fila de atacantes por encima, cruzando tres
 * o cuatro, y la que mas se veia debajo de ella parecia la bloqueada.
 *
 * Ahora sale del bloqueador por el canto que mira a la otra fila, corre por
 * el hueco entre las dos filas y **entra de frente** en su atacante, por el
 * centro: no pasa por encima de ninguna carta, bloquee quien bloquee (el
 * rival desde arriba o tu desde abajo).  Probado antes en codo, saliendo por
 * el lado del bloqueador: con el rival bloqueando, el tramo recto iba por su
 * propia fila y cruzaba sus otras criaturas.
 *
 * Desde la decision 844 la dibuja `ArrowShape` (jar) con esta misma cuenta; esta
 * se queda para su prueba, que es la que dice por donde tiene que pasar.
 */
internal fun codo(desde: Rect, hasta: Rect): List<Offset>? {
    val (salidaY, puntaY) = when {
        desde.top >= hasta.bottom + 4f -> desde.top to hasta.bottom
        desde.bottom + 4f <= hasta.top -> desde.bottom to hasta.top
        else -> return null
    }
    val medio = (salidaY + puntaY) / 2f
    val salida = Offset(desde.center.x, salidaY)
    // La punta, en el CENTRO de la atacante y no en su canto (decision 725,
    // Ana 25-11-2026): con la bloqueadora justo debajo de su atacante, la
    // flecha hasta el canto media un dedo; hasta el centro recorre media
    // carta y se ve sin duda a cual para.  El codo sigue en el hueco.
    val punta = hasta.center
    return listOf(salida, Offset(salida.x, medio), Offset(punta.x, medio), punta)
}

/** El color de las flechas de bloqueo: dorado, como en Arena (decision 646). */
internal val COLOR_BLOQUEO = Color(0xFFF2C14E)
