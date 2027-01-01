package forge.neo.android.ui

import android.graphics.Bitmap
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Rect as RectPx
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import forge.neo.android.engine.Pruebas
import forge.neo.fx.Letters
import forge.neo.fx.Mat
import forge.neo.match.CommanderSignature
import forge.neo.match.Element
import forge.neo.match.EntranceStage
import forge.neo.match.SignatureMotion
import forge.neo.match.SpellSignature
import kotlin.math.ceil
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * LA ENTRADA DE UN COMANDANTE (decisiones 413 y 844).
 *
 * Ana, 18-10-2026, despues de los destellos (decision 412): *"algo epico ...
 * que no sean particulas"*.  Que pasa y cuando lo dice el jar
 * (`forge.neo.match.EntranceStage`), el mismo del escritorio: la carta cae de
 * golpe en el centro, se luce con la corona de sus colores detras y su nombre en
 * oro, vuela en arco a su sitio y se posa con peso.  Los famosos llevan ademas su
 * firma (decision 422, `CommanderSignature`): Sephiroth, su ala negra.
 *
 * AQUI SOLO SE PINTA, y pensando en un movil modesto (decision 844):
 *
 *  - las piezas son imagenes ya hechas que solo se mueven ([PintorDePiezas]);
 *  - la carta grande se compone UNA vez y se guarda como textura: caer, girar y
 *    volar es mover un rectangulo;
 *  - **nada se recompone por fotograma**.  El reloj cambia un numero que solo leen
 *    los dibujos; antes lo leia la composicion, y cada fotograma volvia a montar
 *    la escena entera, carta incluida, y dieciocho rayos trazo a trazo;
 *  - y lo que llena la pantalla (la penumbra, los rayos, los resplandores) va en un
 *    lienzo de un cuarto de lado ([LienzoDeLuz]): lo que ahoga a una grafica modesta
 *    no es la cuenta, es la de veces que se pinta cada punto.
 *
 * Una a la vez, sin coger el dedo, y nada mientras no hay ninguna (ni reloj).  Se
 * apaga en Ajustes con la clave del escritorio.
 */
internal object EntradaComandante {
    private val encendidaEstado = mutableStateOf(true)
    /** Desde el hilo del motor, [EfectosParaElMotor.entrada]: esto es estado de Compose. */
    var encendida: Boolean
        get() = encendidaEstado.value
        set(v) {
            encendidaEstado.value = v
            EfectosParaElMotor.entrada = v
        }
    private var leido = false

    fun asegurarLeido() {
        if (!leido) {
            leido = true
            encendida = leer()
        }
    }

    fun leer(): Boolean =
        runCatching { Ajustes.leerBool(forge.neo.NeoSettings.COMMANDER_ENTRANCE, true) }.getOrDefault(true)

    /**
     * @param carta como se pinta.  Viene con el aviso y no se busca en la mesa: el retrato
     *   no trae el campo del rival que no estas mirando, y su comandante no se veia entrar.
     * @param subtitulo "Comandante de Laura" si es de un rival; null = el tuyo.
     */
    internal class Entrada(
        val id: Int,
        val carta: CardBrief,
        val elementos: List<Element>,
        val subtitulo: String? = null,
        val firma: CommanderSignature = CommanderSignature.NONE,
    ) {
        /** Lo que dura esta: un poco mas si lleva firma, para que se vea su final. */
        val segundos: Double = EntranceStage.seconds(firma)

        /**
         * Cuanto se estira todo a la vez: un segundo mas que la escena del jar
         * (decision 880; Discord: *"maybe 3 seconds of animation instead of 2"*).  La
         * animacion es la misma.  Isshin ya iba mas despacio (`slowdown`): se queda en
         * lo que le toque de los dos, no en la suma.  Aqui se puede: la entrada no coge
         * el dedo.  En el escritorio si tiene la mesa para ella, y sigue como estaba.
         */
        val ritmo: Double = max(firma.slowdown(), (segundos + 1) / segundos)
    }

    /** La que se esta viendo. */
    var actual by mutableStateOf<Entrada?>(null)
        private set
    private val esperando = ArrayDeque<Entrada>()

    /** Si hay una mesa que la pinte: sin ella nadie la acabaria, y [tapa] no se soltaria. */
    internal var enEscena by mutableStateOf(false)

    /** Cuantas van seguidas, contando esta. */
    private var seguidas by mutableIntStateOf(0)

    /**
     * Mientras se ve una, lo que el motor saque - la ventana de la pila, el aviso de
     * arriba, una pregunta - espera a que acabe (decision 882; Ana: *"que no se
     * sobreponga la ventanita del trigger a la animacion"*).  En el escritorio lo hace
     * `ImpactLayer.entranceOnTop`.  Con dos seguidas como mucho (unos companyeros): con
     * mas, lo que te preguntan ya no espera.
     */
    val tapa: Boolean get() = actual != null && enEscena && encendida && seguidas <= 2

    /** Desde el hilo de interfaz: un comandante acaba de entrar. */
    fun pedir(
        id: Int,
        carta: CardBrief,
        elementos: List<Element>,
        subtitulo: String? = null,
        firma: CommanderSignature = CommanderSignature.NONE,
    ) {
        if (!encendida) return
        val e = Entrada(id, carta, elementos.ifEmpty { listOf(Element.GOLD) }, subtitulo, firma)
        if (actual == null) {
            seguidas = 1
            actual = e
        } else if (esperando.size < 3) esperando.addLast(e)
    }

    fun acabar() {
        actual = esperando.removeFirstOrNull()
        seguidas = if (actual == null) 0 else seguidas + 1
    }

    /** Se sale de la mesa: las que esperaban no son de la partida siguiente. */
    fun vaciar() {
        esperando.clear()
        actual = null
        seguidas = 0
    }

    private val NADIE = CardBrief("")

    /** Lo que mide la mesa, en px: para tener las piezas leidas antes de que hagan falta. */
    internal var mesa = IntSize.Zero

    /** Lo que de ella tapa la mano, que va por delante, y los px de un dp. */
    internal var tapado = 0f
    internal var densidad = 1f

    /** Desde el hilo de interfaz: ese comandante acaba de ir a la pila.  Sus piezas, ya. */
    fun preparar(elementos: List<Element>, firma: CommanderSignature) {
        if (!encendida || mesa.width < 100 || mesa.height < 100) return
        Puesta(Entrada(-1, NADIE, elementos.ifEmpty { listOf(Element.GOLD) }, null, firma), mesa.width.toFloat(), mesa.height.toFloat(), tapado, densidad)
    }
}

/** Una entrada puesta en escena: donde esta cada cosa y sus piezas. */
private class Puesta(val e: EntradaComandante.Entrada, val ancho: Float, val alto: Float, tapado: Float, densidad: Float) {
    /** La banda del nombre. */
    val altoBanda = max(40 * densidad, alto * 0.1f)

    /** [tapado]: lo que la mano, que va por delante, tapa por abajo.  La carta y su nombre salen enteros por encima. */
    val escena = EntranceStage(ancho.toDouble(), alto.toDouble(), e.elementos, e.firma, (alto - tapado).toDouble(), altoBanda.toDouble())
    private val firma: SignatureMotion? = e.firma.motion(ancho.toDouble(), alto.toDouble())
    val altoCarta = escena.cardHeight().toFloat()
    val anchoCarta = altoCarta * 5f / 7f

    /** Donde se posa: su ultimo sitio conocido en la mesa.  Null, se apaga en el centro. */
    var sitio: Rect? = null

    // Para saber lo grande que se vera cada pieza antes de tener su sitio: uno corriente.
    private val altoSitio = alto * 0.17
    val piezas = PintorDePiezas(escena, e.segundos) { t, out ->
        instante(t, ancho / 2.0, alto * 0.7, altoSitio * 5 / 7, altoSitio, out, null)
    }
    val piezasFirma = firma?.let {
        PintorDePiezas(it, e.segundos) { t, out -> instante(t, ancho / 2.0, alto * 0.7, altoSitio * 5 / 7, altoSitio, null, out) }
    }

    /** Sube con cada fotograma.  Lo leen SOLO los dibujos y la capa de la carta: ahi esta el truco. */
    var tic by mutableIntStateOf(0)
        private set

    fun listas(): Boolean = piezas.listas() && piezasFirma?.listas() != false

    /** Si ahora mismo hay algo que pintar en el [LienzoDeLuz]. */
    var hayLuz = false
        private set

    /** Lo que se espera por ellas, como mucho. */
    val paciencia: Double = 0.4

    private fun instante(t: Double, sx: Double, sy: Double, sw: Double, sh: Double, deLaEscena: DoubleArray?, deLaFirma: DoubleArray?) {
        escena.pose(t, sx, sy, sw, sh)
        if (deLaEscena != null) escena.frame(t, e.segundos, 0.0, 0.0, 0.0, 0.0, EntranceStage.LAND_AT, sx, sy, sh, deLaEscena)
        if (deLaFirma != null) escena.signature(firma, t, e.segundos, sx, sy, sh, deLaFirma)
    }

    fun mover(t: Double) {
        val s = sitio
        instante(
            t, s?.center?.x?.toDouble() ?: Double.NaN, s?.center?.y?.toDouble() ?: 0.0,
            s?.width?.toDouble() ?: 0.0, s?.height?.toDouble() ?: 0.0, piezas.pose, piezasFirma?.pose,
        )
        hayLuz = escena.shade > 0.004 || piezas.hayDifusas(false) || piezasFirma?.hayDifusas(false) == true
        tic++
    }
}

/**
 * EL LIENZO DE LA LUZ (decision 844): lo que llena la pantalla y es todo degradado se
 * pinta a un cuarto de lado, y la grafica lo estira de una vez.  Una entrada pintaba
 * cinco pantallas enteras por fotograma (dos abanicos de rayos, la penumbra, los
 * resplandores, la onda), y Wrath of God otro tanto; asi son una y media.  No pierde
 * nada: esas piezas ya van estiradas mas del doble.
 *
 * @param hay si ahora mismo hay algo que pintar: vacio, no cuesta ni una pasada
 */
@Composable
private fun LienzoDeLuz(ancho: Float, alto: Float, hay: () -> Boolean, pintar: (android.graphics.Canvas) -> Unit) {
    val w = ceil(ancho / PARTE_DE_LUZ).toInt()
    val h = ceil(alto / PARTE_DE_LUZ).toInt()
    Canvas(
        Modifier
            .layout { m, _ ->
                val p = m.measure(Constraints.fixed(w, h))
                layout(w, h) { p.place(0, 0) }
            }
            .graphicsLayer {
                compositingStrategy = CompositingStrategy.Offscreen
                transformOrigin = TransformOrigin(0f, 0f)
                scaleX = PARTE_DE_LUZ
                scaleY = PARTE_DE_LUZ
                // Casi 1, y no 1: una capa del todo opaca, los Android viejos (8 a 10) la
                // estiran sin suavizar, y la luz saldria a cuadritos.
                alpha = if (hay()) 0.996f else 0f
            },
    ) {
        if (hay()) drawIntoCanvas {
            val n = it.nativeCanvas
            n.save()
            n.scale(1 / PARTE_DE_LUZ, 1 / PARTE_DE_LUZ)
            pintar(n)
            n.restore()
        }
    }
}

private const val PARTE_DE_LUZ = 4f

/**
 * SI HAY UN EFECTO ENCIMA DE LA MESA.  Mientras lo hay, la mesa se guarda como textura
 * (`TableScreen`, su `graphicsLayer`): con cada fotograma de un efecto la grafica
 * repinta la VENTANA entera - Compose no sabe repintar un trozo -, y la mesa son
 * cuarenta cartas con sus textos.  Asi es un rectangulo, y si en ella se mueve una
 * carta se repinta esa.
 */
internal val hayEfectoEncima: Boolean
    get() = EntradaComandante.actual != null || GolpeDeHechizo.vivos.isNotEmpty() || Destellos.vivos.isNotEmpty() || Fantasmas.vivos.isNotEmpty()

/**
 * EL ESCENARIO.  Va a pantalla completa encima de la mesa, como las flechas, y
 * busca su sitio en [posiciones].  Si no esta a la vista (el campo de otro
 * rival), se luce igual y se apaga en el centro.
 */
@Composable
internal fun EscenaEntradaComandante(posiciones: PosicionesDeMesa, tapaLaMano: Dp) {
    val ventana = LocalWindowInfo.current.containerSize
    val densidad = LocalDensity.current
    SideEffect {
        EntradaComandante.mesa = ventana
        EntradaComandante.tapado = with(densidad) { tapaLaMano.toPx() }
        EntradaComandante.densidad = densidad.density
    }
    DisposableEffect(Unit) {
        EntradaComandante.enEscena = true
        onDispose {
            EntradaComandante.enEscena = false
            EntradaComandante.vaciar()
            Fantasmas.vaciar()
        }
    }
    val e = EntradaComandante.actual ?: return
    if (!EntradaComandante.encendida) {
        EntradaComandante.acabar()
        return
    }
    var origen by remember { mutableStateOf(Offset.Zero) }
    var tamanyo by remember { mutableStateOf(IntSize.Zero) }
    val puesta = remember(e, tamanyo) {
        if (tamanyo.width < 10 || tamanyo.height < 10) null
        else Puesta(e, tamanyo.width.toFloat(), tamanyo.height.toFloat(), with(densidad) { tapaLaMano.toPx() }, densidad.density)
    }
    val puestaActual by rememberUpdatedState(puesta)
    LaunchedEffect(e) {
        var pedida = -1L
        var inicio = -1L
        try {
            while (true) {
                val ahora = withFrameNanos { it }
                if (pedida < 0) pedida = ahora
                val p = puestaActual
                if (p == null) {
                    if (ahora - pedida > 900_000_000L) break else continue
                }
                posiciones.enRaiz(ClaveDeMesa.Carta(e.id))?.takeIf { it.width > 1f && it.height > 1f }
                    ?.let { p.sitio = it.translate(-origen.x, -origen.y) }
                if (inicio < 0) {
                    // El reloj no anda hasta que esta todo, o se comeria el principio.  Casi
                    // siempre lo esta ya: se piden cuando el comandante va a la pila.
                    if (!p.listas() && (ahora - pedida) / 1e9 < p.paciencia) continue
                    inicio = ahora
                    Ritmo.empezar()
                    // Con su sonido (los de Neo Forge, decision 494): Forge no tiene ninguno para esto.
                    forge.neo.android.engine.Efectos.extra(forge.neo.sound.NeoSounds.COMMANDER_ENTRANCE)
                }
                Ritmo.fotograma(ahora)
                // `--ef neo.entrada.congelar S`: se queda quieta en ese instante, para capturarla.
                // Mas despacio ([Entrada.ritmo]): todo se estira a la vez.
                val t = min((ahora - inicio) / 1e9 / e.ritmo, Pruebas.entradaCongelada.toDouble())
                if (t >= e.segundos) break
                p.mover(t)
            }
            if (inicio >= 0) Ritmo.acabar()
        } finally {
            if (EntradaComandante.actual === e) EntradaComandante.acabar()
        }
    }

    // Todo en su propia capa: lo que cambia aqui no obliga a repintar la mesa.
    Box(
        Modifier.fillMaxSize().graphicsLayer { }
            .onGloballyPositioned { origen = it.localToRoot(Offset.Zero); tamanyo = it.size },
        contentAlignment = AbsoluteAlignment.TopLeft,
    ) {
        val p = puesta ?: return@Box
        val rotulo = remember(p) {
            RotuloDeEntrada(e.carta.nombre.uppercase(), (e.subtitulo ?: tr("Comandante")).uppercase(), p)
        }
        // EL FONDO: la penumbra, los rayos, el resplandor y la onda del golpe.
        LienzoDeLuz(p.ancho, p.alto, { p.tic > 0 && p.hayLuz }) { n ->
            Fondos.vinyeta(n, p.ancho, p.alto, p.escena.shade.toFloat())
            p.piezas.pintar(n, false, PintorDePiezas.Cuales.DIFUSAS)
            p.piezasFirma?.pintar(n, false, PintorDePiezas.Cuales.DIFUSAS)
        }
        // Y detras de la carta, lo que tiene forma: la corona y la firma.
        Canvas(Modifier.fillMaxSize()) {
            if (p.tic == 0) return@Canvas
            drawIntoCanvas {
                val n = it.nativeCanvas
                p.piezas.pintar(n, false, PintorDePiezas.Cuales.NITIDAS)
                p.piezasFirma?.pintar(n, false, PintorDePiezas.Cuales.NITIDAS)
            }
        }
        // LA CARTA.  Compuesta una vez y guardada como textura.
        Box(
            Modifier
                .size(with(densidad) { p.anchoCarta.toDp() }, with(densidad) { p.altoCarta.toDp() })
                .graphicsLayer {
                    val empezada = p.tic > 0
                    val s = p.escena
                    compositingStrategy = CompositingStrategy.Offscreen
                    translationX = (s.cardX - p.anchoCarta / 2).toFloat()
                    translationY = (s.cardY - p.altoCarta / 2).toFloat()
                    scaleX = s.cardScale.toFloat()
                    scaleY = s.cardScale.toFloat()
                    rotationZ = s.cardTilt.toFloat()
                    // Mientras espera a sus piezas, casi invisible: asi su textura ya esta hecha.
                    alpha = if (empezada) s.cardAlpha.toFloat().coerceIn(0f, 1f) else 0.01f
                },
        ) {
            CardFace(e.carta, Modifier.fillMaxSize())
        }
        // DELANTE: el brillo que la cruza, la firma, el nombre y el golpe al posarse.
        Canvas(Modifier.fillMaxSize()) {
            if (p.tic == 0) return@Canvas
            drawIntoCanvas {
                val n = it.nativeCanvas
                Fondos.brillo(n, p.escena, p.anchoCarta, p.altoCarta)
                p.piezasFirma?.pintar(n, true)
                rotulo.pintar(n, p.escena)
                p.piezas.pintar(n, true)
            }
        }
    }
}

/** Los dos fondos de la entrada, pintados una vez en una imagen diminuta. */
private object Fondos {
    private val pincel = Paint(Paint.FILTER_BITMAP_FLAG)
    private val caja = RectF()
    private val ventana = RectPx()
    private val matriz = Matrix()

    /** Un foco de cine: los bordes a oscuras y el centro casi limpio.  64x36: estirada es un degradado. */
    private val vinyeta: Bitmap by lazy {
        val w = 64
        val h = 36
        val px = IntArray(w * h)
        for (y in 0 until h) for (x in 0 until w) {
            val d = hypot((x + 0.5) / w - 0.5, (y + 0.5) / h - 0.46) / 0.75
            px[y * w + x] = (EntranceStage.vignette(d) * 255).toInt() shl 24
        }
        Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888)
    }

    fun vinyeta(c: android.graphics.Canvas, ancho: Float, alto: Float, cuanto: Float) {
        if (cuanto < 0.004f) return
        pincel.alpha = (cuanto * 255).toInt()
        // Un poco mas grande que la pantalla: el filtro no aclara el borde.
        caja.set(-ancho * 0.01f, -alto * 0.01f, ancho * 1.01f, alto * 1.01f)
        c.drawBitmap(vinyeta, null, caja, pincel)
    }

    /** El brillo que cruza la carta: una franja en diagonal, tres cartas de ancho; se mueve la ventana. */
    private val franja: Bitmap by lazy {
        val h = 84
        val w = 180
        val px = IntArray(w * h)
        for (y in 0 until h) for (x in 0 until w) {
            val d = x - w / 2.0 + (y - h / 2.0) * 0.42
            val a = 0.46 * exp(-d * d / 130) + 0.30 * exp(-(d - 15) * (d - 15) / 9)
            px[y * w + x] = ((min(1.0, a) * 255).toInt() shl 24) or 0xFFF8E2
        }
        Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888)
    }

    fun brillo(c: android.graphics.Canvas, s: EntranceStage, ancho: Float, alto: Float) {
        if (s.glossAlpha < 0.01) return
        matriz.setTranslate(-ancho / 2, -alto / 2)
        matriz.postScale(s.cardScale.toFloat(), s.cardScale.toFloat())
        matriz.postRotate(s.cardTilt.toFloat())
        matriz.postTranslate(s.cardX.toFloat(), s.cardY.toFloat())
        val x = (120 * (1 - s.gloss)).toInt()
        ventana.set(x, 0, x + 60, 84)
        // Un pelo mas pequenyo que la carta: es un rectangulo, y asomaba por fuera de su esquina redonda.
        val m = ancho * 0.016f
        caja.set(m, m, ancho - m, alto - m)
        pincel.alpha = (s.glossAlpha * 255).toInt()
        c.save()
        c.concat(matriz)
        c.drawBitmap(franja, ventana, caja, pincel)
        c.restore()
    }
}

/**
 * EL ROTULO: el nombre en letras de oro (`forge.neo.fx.Letters`, el oro de las
 * reliquias) sobre una banda oscura que se abre entre dos filos.  El nombre se
 * pinta una vez, en otro hilo.
 */
private class RotuloDeEntrada(nombre: String, private val subtitulo: String, p: Puesta) {
    private val ancho = p.ancho
    private val altoBanda = p.altoBanda
    // Justo debajo de la carta: encima, le tapaba la fuerza y la resistencia.
    private val arriba = min(p.alto - altoBanda - 6, p.escena.bandTop().toFloat())
    private val filo = max(1.5f, p.alto * 0.0018f)
    private val oscuro = Paint().apply {
        shader = LinearGradient(
            -ancho / 2, 0f, ancho / 2, 0f,
            intArrayOf(0x00080A0E, 0xD1080A0E.toInt(), 0xD1080A0E.toInt(), 0x00080A0E), floatArrayOf(0f, 0.24f, 0.76f, 1f), Shader.TileMode.CLAMP,
        )
    }
    private val oro = Paint().apply {
        shader = LinearGradient(
            -ancho * 0.36f, 0f, ancho * 0.36f, 0f,
            intArrayOf(0x00F2C66D, 0xE6C99A48.toInt(), 0xFFFFF0C0.toInt(), 0xE6C99A48.toInt(), 0x00F2C66D),
            floatArrayOf(0f, 0.3f, 0.5f, 0.7f, 1f), Shader.TileMode.CLAMP,
        )
    }
    private val letra = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFE6EBF2.toInt()
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        textSize = altoBanda * 0.19f
        letterSpacing = 0.06f
    }
    private val imagen = Paint(Paint.FILTER_BITMAP_FLAG)
    private val caja = RectF()
    private var titulo: Bitmap? = null

    init {
        val tam = altoBanda * 0.46f
        Piezas.aparte({ LetrasDeOro.pintar(nombre, tam, ancho * 0.62f) }) { titulo = it }
    }

    fun pintar(c: android.graphics.Canvas, s: EntranceStage) {
        val medio = ancho / 2
        if (s.bandAlpha > 0.004) {
            val a = (s.bandAlpha * 255).toInt()
            oscuro.alpha = a
            oro.alpha = a
            c.save()
            c.translate(medio, 0f)
            c.scale(max(0.001, s.bandOpen).toFloat(), 1f)
            c.drawRect(-medio, arriba, medio, arriba + altoBanda, oscuro)
            c.drawRect(-ancho * 0.36f, arriba, ancho * 0.36f, arriba + filo, oro)
            c.drawRect(-ancho * 0.36f, arriba + altoBanda - filo, ancho * 0.36f, arriba + altoBanda, oro)
            c.restore()
        }
        if (s.nameAlpha > 0.004) {
            titulo?.let {
                val k = s.nameScale.toFloat() / 2
                val cy = arriba + altoBanda * 0.40f
                caja.set(medio - it.width * k, cy - it.height * k, medio + it.width * k, cy + it.height * k)
                imagen.alpha = (s.nameAlpha * 255).toInt()
                c.drawBitmap(it, null, caja, imagen)
            }
            letra.alpha = (s.nameAlpha * 0.85 * 255).toInt()
            c.drawText(subtitulo, medio, arriba + altoBanda * 0.86f, letra)
        }
    }
}

/** Letras con volumen (`forge.neo.fx.Letters`): la forma la pone la letra del sistema y la luz el jar. */
internal object LetrasDeOro {

    /** Un nombre en oro, con su margen alrededor.  Si no cabe en [masAncho], la letra encoge. */
    fun pintar(texto: String, tam: Float, masAncho: Float): Bitmap {
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD)
            textSize = tam
        }
        val natural = p.measureText(texto)
        if (natural > masAncho) p.textSize = max(12f, tam * masAncho / natural)
        val margen = p.textSize * Letters.MARGIN.toFloat()
        val fm = p.fontMetrics
        val w = ceil(p.measureText(texto) + 2 * margen).toInt()
        val h = ceil(fm.descent - fm.ascent + 2 * margen).toInt()
        return relieve(w, h, Mat.GOLD, p.textSize) { it.drawText(texto, margen, margen - fm.ascent, p) }
    }

    fun relieve(w: Int, h: Int, mat: Mat, tam: Float, escribir: (android.graphics.Canvas) -> Unit): Bitmap {
        val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        escribir(android.graphics.Canvas(b))
        val px = IntArray(w * h)
        b.getPixels(px, 0, w, 0, 0, w, h)
        val r = Letters.emboss(px, w, h, mat, tam.toDouble())
        b.setPixels(r.argb, 0, w, 0, 0, w, h)
        b.prepareToDraw()
        return b
    }
}

/**
 * LOS HECHIZOS FAMOSOS AL RESOLVERSE (decision 454, espejo de `SpellBlast` del
 * escritorio): el meteorito de Blasphemous Act, el fogonazo de Wrath of God...
 * Lo que hace cada uno lo dice el jar (`SpellSignature`, `SpellBlasts`); aqui se
 * pinta con las mismas piezas que las entradas, un fogonazo y, en los gordos,
 * la mesa tiembla ([sacudida], que lee la capa de la mesa).
 *
 * Dos a la vez, como en el escritorio, pero una sola limpieza de mesa, que es lo que
 * pesa.  Con uno, el segundo se perdia: respondes a un Wrath of God con Swords, das a
 * "Resolverlo todo", y la mesa se vaciaba sin su luz.
 */
internal object GolpeDeHechizo {
    class Golpe(val firma: SpellSignature, val objetivo: Int?) {
        /** Cuando golpea, en el reloj de los fotogramas; -1 hasta que empieza. */
        var golpea = -1L
            internal set
    }

    val vivos = mutableStateListOf<Golpe>()

    /** Cuanto se desplaza la mesa ahora mismo por el temblor, en px. */
    var sacudida by mutableFloatStateOf(0f)

    /** Desde el hilo de interfaz.  `objetivo`: la carta de una quitada, o null. */
    fun pedir(firma: SpellSignature, objetivo: Int?) {
        if (!Destellos.encendido || firma == SpellSignature.NONE || vivos.size >= 2) return
        if (!firma.atTarget && vivos.any { !it.firma.atTarget }) return
        vivos += Golpe(firma, objetivo)
    }

    /** El que le llega a esa carta: el que va a por ella o, si no, la limpieza de mesa. */
    fun para(id: Int): Golpe? = vivos.firstOrNull { it.objetivo == id } ?: vivos.firstOrNull { it.objetivo == null }

    fun acabar(g: Golpe) {
        vivos -= g
        if (g.firma.shake) sacudida = 0f
    }

    /** Desde el hilo de interfaz: ese hechizo acaba de ir a la pila.  Sus piezas, ya. */
    fun preparar(firma: SpellSignature) {
        val m = EntradaComandante.mesa
        if (Destellos.encendido && m.width >= 100 && m.height >= 100) PuestaDeHechizo(firma, m.width.toFloat(), m.height.toFloat())
    }
}

private class PuestaDeHechizo(val firma: SpellSignature, val ancho: Float, val alto: Float) {
    private val movimiento: SignatureMotion? = firma.motion(ancho.toDouble(), alto.toDouble())
    var sitio: Rect? = null
    val piezas = movimiento?.let { m ->
        PintorDePiezas(m, SpellSignature.DURATION) { t, out ->
            SpellSignature.frame(m, t, ancho.toDouble(), alto.toDouble(), ancho / 2.0, alto / 2.0, if (firma.atTarget) alto * 0.17 else 0.0, out)
        }
    }
    var tapa = 0f
        private set

    /** Los que limpian la mesa la llenan de luz: esa, en el [LienzoDeLuz].  Los de una carta, no compensa. */
    val conLienzo = !firma.atTarget
    var hayLuz = false
        private set
    var tic by mutableIntStateOf(0)
        private set

    fun mover(t: Double) {
        val s = sitio
        if (piezas != null && movimiento != null) {
            SpellSignature.frame(
                movimiento, t, ancho.toDouble(), alto.toDouble(), s?.center?.x?.toDouble() ?: 0.0, s?.center?.y?.toDouble() ?: 0.0,
                if (firma.atTarget) s?.height?.toDouble() ?: 0.0 else 0.0, piezas.pose,
            )
        }
        tapa = firma.flashAt(t).toFloat().coerceIn(0f, 1f)
        hayLuz = tapa > 0.004f || piezas?.hayDifusas(false) == true || piezas?.hayDifusas(true) == true
        tic++
    }
}

@Composable
internal fun EscenaGolpeDeHechizo(posiciones: PosicionesDeMesa) {
    for (g in GolpeDeHechizo.vivos) key(g) { EscenaDeUnHechizo(g, posiciones) }
}

@Composable
private fun EscenaDeUnHechizo(g: GolpeDeHechizo.Golpe, posiciones: PosicionesDeMesa) {
    var origen by remember { mutableStateOf(Offset.Zero) }
    var tamanyo by remember { mutableStateOf(IntSize.Zero) }
    val amplitud = with(LocalDensity.current) { 7.dp.toPx() }
    val puesta = remember(g, tamanyo) {
        if (tamanyo.width < 10 || tamanyo.height < 10) null else PuestaDeHechizo(g.firma, tamanyo.width.toFloat(), tamanyo.height.toFloat())
    }
    val puestaActual by rememberUpdatedState(puesta)
    LaunchedEffect(g) {
        var pedido = -1L
        var inicio = -1L
        try {
            while (true) {
                val ahora = withFrameNanos { it }
                if (pedido < 0) pedido = ahora
                val p = puestaActual
                if (p == null) {
                    if (ahora - pedido > 500_000_000L) break else continue
                }
                g.objetivo?.let { id ->
                    posiciones.enRaiz(ClaveDeMesa.Carta(id))?.let { p.sitio = it.translate(-origen.x, -origen.y) }
                }
                if (p.piezas == null || (g.firma.atTarget && p.sitio == null)) break
                if (inicio < 0) {
                    if (!p.piezas.listas() && ahora - pedido < 350_000_000L) continue
                    inicio = ahora
                    Ritmo.empezar()
                    g.golpea = ahora + (SpellSignature.IMPACT_AT * 1e9).toLong()
                }
                Ritmo.fotograma(ahora)
                val t = min((ahora - inicio) / 1e9, Pruebas.hechizoCongelado.toDouble())
                if (t >= SpellSignature.DURATION) break
                p.mover(t)
                // El temblor, solo en los gordos: cuatro idas y vueltas en 240 ms.
                val u = (t - SpellSignature.IMPACT_AT).toFloat()
                if (g.firma.shake) GolpeDeHechizo.sacudida = if (u in 0f..0.24f)
                    amplitud * sin(u * 2f * Math.PI.toFloat() * 16f) * (1f - u / 0.24f) else 0f
            }
            if (inicio >= 0) Ritmo.acabar()
        } finally {
            GolpeDeHechizo.acabar(g)
        }
    }
    val fogonazo = remember { Paint() }
    fun pintar(p: PuestaDeHechizo, n: android.graphics.Canvas, cuales: PintorDePiezas.Cuales) {
        if (p.tapa > 0.004f && cuales != PintorDePiezas.Cuales.NITIDAS) {
            fogonazo.color = g.firma.flashColor
            fogonazo.alpha = (p.tapa * 255).toInt()
            n.drawRect(0f, 0f, p.ancho, p.alto, fogonazo)
        }
        p.piezas?.pintar(n, false, cuales)
        p.piezas?.pintar(n, true, cuales)
    }
    Box(
        Modifier.fillMaxSize().graphicsLayer { }
            .onGloballyPositioned { origen = it.localToRoot(Offset.Zero); tamanyo = it.size },
        contentAlignment = AbsoluteAlignment.TopLeft,
    ) {
        val p = puesta ?: return@Box
        if (p.conLienzo) LienzoDeLuz(p.ancho, p.alto, { p.tic > 0 && p.hayLuz }) { pintar(p, it, PintorDePiezas.Cuales.DIFUSAS) }
        Canvas(Modifier.fillMaxSize()) {
            if (p.tic > 0) drawIntoCanvas {
                pintar(p, it.nativeCanvas, if (p.conLienzo) PintorDePiezas.Cuales.NITIDAS else PintorDePiezas.Cuales.TODAS)
            }
        }
    }
}
