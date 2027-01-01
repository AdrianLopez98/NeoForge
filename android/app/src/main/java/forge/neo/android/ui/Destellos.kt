package forge.neo.android.ui

import android.graphics.Bitmap
import android.graphics.Paint
import android.graphics.Rect as RectPx
import android.graphics.RectF
import android.graphics.Typeface
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import forge.neo.fx.Letters
import forge.neo.match.Element
import forge.neo.match.ImpactMotion
import forge.neo.match.SpellSignature
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.ceil
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/**
 * LO QUE PUEDE LEER EL HILO DEL MOTOR (decision 424): si los efectos estan
 * encendidos, SIN estado de Compose.  `Destellos.encendido` y
 * `EntradaComandante.encendida` lo son, y leerlos desde el motor podia ser lo
 * primero que tocaba el objeto: lo creaba en ese hilo mientras la pantalla se
 * componia, y Compose revienta ("Reading a state that was created after the
 * snapshot was taken").  Lo cazo el numero del dano, que preguntaba con cada
 * aviso.  Empieza encendido y lo copian sus setters; la pantalla vuelve a
 * mirar el ajuste de verdad antes de pintar nada.
 */
internal object EfectosParaElMotor {
    @Volatile
    var destellos = true

    @Volatile
    var entrada = true
}

/**
 * LOS DESTELLOS DE LA MESA (decisiones 412, 418, 424 y 844): el hechizo que
 * vuela y estalla en su objetivo con el elemento de su color, el permanente que
 * entra, el numero del dano y la carta que se va.
 *
 * Discord, 17-10-2026: *"would it be possible to give some sort of animation to
 * cards hitting other cards?"*.  Y Ana, 18-10-2026: un efecto por color (*"un
 * instantaneo negro que salga como humillo morado, uno rojo algo de fuego"*).
 *
 * QUE se ve lo dice el jar (`forge.neo.match.ImpactMotion`), lo mismo que en el
 * escritorio; aqui se sabe DONDE (siguiendo a la carta) y CUANDO.  Lo golpeado
 * lo lee el jar tambien (`SpellImpact`).
 *
 * Pensado para no costar: las piezas son imagenes que se mueven
 * ([PintorDePiezas]), un solo lienzo, y solo mientras hay algo que pintar -
 * vacio, no hay ni reloj -.  Y con tope ([TOPE]).  El lienzo no coge el dedo.  Se
 * apaga en Ajustes con la clave del escritorio.
 */
internal object Destellos {
    private val encendidoEstado = mutableStateOf(true)
    var encendido: Boolean
        get() = encendidoEstado.value
        set(v) {
            encendidoEstado.value = v
            EfectosParaElMotor.destellos = v
        }
    private var leido = false

    fun asegurarLeido() {
        if (!leido) {
            leido = true
            encendido = leer()
        }
    }

    fun leer(): Boolean =
        runCatching { Ajustes.leerBool(forge.neo.NeoSettings.IMPACT_EFFECTS, true) }.getOrDefault(true)

    /** Destellos a la vez, como mucho. */
    const val TOPE = 12

    /** Lo que espera a que su carta aparezca (la que entra la pinta el refresco). */
    private const val ESPERA_NS = 700_000_000L

    /** Lo que se ve una carta con el golpe ya encima antes de empezar a irse. */
    private const val ENCAJA = 0.20

    /** DANO: el numero del dano que acaba de recibir (decision 424).  SALE: la carta que se va. */
    internal enum class Tipo { GOLPE, ENTRA, DANO, SALE }

    internal class Destello(
        val clave: ClaveDeMesa,
        val elementos: List<Element>,
        val tipo: Tipo,
        val semilla: Long,
        /** De donde sale volando; null = impacta sin viaje. */
        val origen: ClaveDeMesa?,
    ) {
        var pedido = -1L
        var inicio = -1L
        /** En coordenadas de la raiz.  El de una que se va es fijo: donde estaba. */
        var donde: Rect? = null
        var viaje = 0.0
        // DANO: cuanto, si es de combate y si es veneno o -1/-1 (en verde).
        var cantidad = 0
        var combate = false
        var veneno = false
        var salida: ImpactMotion.Exit? = null

        private var desdeX = Double.NaN
        private var desdeY = 0.0
        private var movimiento: ImpactMotion? = null
        private var piezas: PintorDePiezas? = null
        private var ahora = 0.0
        var duracion = 0.0
            private set

        private val esCarta get() = clave is ClaveDeMesa.Carta

        fun montar(desde: Rect?, altoDeMesa: Float) {
            val r = donde ?: return
            val m = when (tipo) {
                Tipo.GOLPE -> {
                    // Sale de quien lo lanza, si no esta ya encima.
                    val lejos = if (desde == null) 0f else hypot(r.center.x - desde.center.x, r.center.y - desde.center.y)
                    val vuela = desde != null && lejos >= tamanyo(r) * 0.8f
                    if (desde != null && vuela) {
                        desdeX = desde.center.x.toDouble()
                        desdeY = desde.center.y.toDouble()
                        viaje = ImpactMotion.travel(lejos.toDouble(), altoDeMesa.toDouble())
                    }
                    ImpactMotion.hit(elementos, vuela, semilla)
                }
                Tipo.ENTRA -> ImpactMotion.arrive(elementos, semilla)
                Tipo.DANO -> ImpactMotion.blow(combate, veneno, !esCarta, semilla)
                Tipo.SALE -> ImpactMotion.leave(salida ?: ImpactMotion.Exit.RETURNS, semilla)
            }
            movimiento = m
            duracion = max(viaje + m.seconds(), if (tipo == Tipo.DANO) ImpactMotion.NUMBER_SECONDS else 0.0)
            val clase = "$tipo ${elementos.joinToString("")} ${viaje > 0} $esCarta $combate $veneno $salida ${(tamanyo(r) / 12).toInt()}"
            piezas = PintorDePiezas(m, duracion, clase, ::en)
        }

        private fun en(t: Double, out: DoubleArray) {
            val r = donde ?: return
            movimiento?.frame(
                t, duracion, r.center.x.toDouble(), r.center.y.toDouble(), r.width.toDouble(), r.height.toDouble(),
                viaje, desdeX, desdeY, 0.0, out,
            )
        }

        fun mover(t: Double) {
            ahora = t
            piezas?.let { en(t, it.pose) }
        }

        /** En coordenadas de la raiz. */
        fun pintar(c: android.graphics.Canvas, densidad: Float) {
            val p = piezas ?: return
            p.pintar(c, false)
            p.pintar(c, true)
            if (tipo != Tipo.DANO) return
            // EL NUMERO: salta con rebote, sube un poco y se apaga.
            val r = donde ?: return
            val s = tamanyo(r)
            // Un -1 no es un -12: crece con el dano.
            val alto = (s * (if (esCarta) 0.46f else 0.62f)).coerceIn(16 * densidad, 44 * densidad) * ImpactMotion.numberSize(cantidad).toFloat()
            // La chapa del rival va pegada arriba: que el numero no se salga al subir.
            val y = (r.center.y - s * ImpactMotion.numberRise(ahora, esCarta)).toFloat().coerceAtLeast(alto * 0.62f)
            Cifras.pintar(c, cantidad, veneno, r.center.x, y, alto * ImpactMotion.numberScale(ahora).toFloat(), ImpactMotion.numberAlpha(ahora).toFloat())
        }

        private fun tamanyo(r: Rect) = min(r.width, r.height).coerceAtLeast(24f)
    }

    val vivos = mutableStateListOf<Destello>()
    private var semillas = 1L

    /** Sube con cada fotograma.  Lo leen SOLO los dibujos: nada se recompone. */
    var tic by mutableIntStateOf(0)
        private set

    private fun clave(o: Any?): ClaveDeMesa? = when (o) {
        is forge.game.card.CardView -> ClaveDeMesa.Carta(o.id)
        is forge.game.player.PlayerView -> ClaveDeMesa.Jugador(o.id)
        else -> null
    }

    /** Desde el hilo de interfaz: lo que acaba de resolverse. */
    fun pedir(impacto: forge.neo.match.SpellImpact, sinEntrada: Boolean = false) {
        if (!encendido) return
        val elementos = elementosDe(impacto.colors)
        val origen = clave(impacto.source)
        for (o in impacto.targets) {
            val c = clave(o) ?: continue
            anyadir(c, elementos, Tipo.GOLPE, origen)
        }
        // Un comandante ya tiene su entrada de cine (decision 413): la otra sobraria.
        if (!sinEntrada) impacto.arrived?.let { anyadir(ClaveDeMesa.Carta(it.id), elementos, Tipo.ENTRA, null) }
    }

    /**
     * Para la prueba (`--ez neo.destellos true`): cada carta recibe un elemento,
     * desde la chapa del primer jugador; las de [entran] entran.
     */
    fun probar(claves: List<ClaveDeMesa>, origen: ClaveDeMesa?, entran: Set<ClaveDeMesa> = emptySet()) {
        val todos = Element.entries.filter { it != Element.GOLD }
        claves.forEachIndexed { i, c ->
            if (c in entran) anyadir(c, listOf(todos[i % todos.size]), Tipo.ENTRA, null)
            else anyadir(c, listOf(todos[i % todos.size]), Tipo.GOLPE, origen)
        }
    }

    private fun anyadir(clave: ClaveDeMesa, elementos: List<Element>, tipo: Tipo, origen: ClaveDeMesa?): Destello? {
        // A la ceniza de las que mueren se le hace sitio: en una limpieza que hace dano, los
        // numeros llenaban el tope y las cartas ardian sin nada.  Son seis como mucho.
        if (vivos.size >= TOPE + (if (tipo == Tipo.SALE) 6 else 0)) return null
        val d = Destello(clave, elementos.ifEmpty { listOf(Element.METAL) }, tipo, semillas++ * 7919L, origen)
        vivos.add(d)
        return d
    }

    /**
     * EL NUMERO DEL DANO (decision 424), como en Arena: "-3" salta sobre la
     * carta o la chapa que lo recibe cuando el golpe LLEGA (en combate, cuando
     * la criatura alcanza a su victima; de un hechizo, cuando su proyectil
     * impacta), con un anillo; la chapa de un jugador ademas se sacude
     * ([Sacudidas]).  Lo mismo que el escritorio (`ImpactLayer.damage`).
     * Desde el hilo de interfaz.
     */
    fun dano(clave: ClaveDeMesa, cantidad: Int, combate: Boolean, veneno: Boolean) {
        if (!encendido || cantidad <= 0) return
        val d = anyadir(clave, listOf(if (veneno) Element.NATURE else Element.FIRE), Tipo.DANO, null)
        if (d == null) {
            // Sin sitio para el numero: la sacudida se da igual.
            if (clave is ClaveDeMesa.Jugador) Sacudidas.pedir(clave.id)
            return
        }
        d.cantidad = cantidad
        d.combate = combate
        d.veneno = veneno
    }

    /** Su fantasma empieza a irse: ceniza, luz o aire, donde estaba. */
    fun sale(id: Int, donde: Rect, salida: ImpactMotion.Exit) {
        anyadir(ClaveDeMesa.Carta(id), emptyList(), Tipo.SALE, null)?.let {
            it.donde = donde
            it.salida = salida
        }
    }

    /** Si hay un golpe pedido sobre esa carta: aunque el motor no diga adonde ha ido, se queda a recibirlo. */
    fun vaHacia(id: Int): Boolean =
        vivos.any { (it.tipo == Tipo.GOLPE || it.tipo == Tipo.DANO) && (it.clave as? ClaveDeMesa.Carta)?.id == id }

    /** Si a esa carta todavia no le ha llegado lo que la mata: un hechizo en vuelo, un golpe o una limpieza de mesa. */
    fun leFaltaElGolpe(id: Int, ahora: Long): Boolean {
        for (d in vivos) {
            if ((d.tipo != Tipo.GOLPE && d.tipo != Tipo.DANO) || (d.clave as? ClaveDeMesa.Carta)?.id != id) continue
            if (d.inicio < 0 || ahora < d.inicio + ((d.viaje + ENCAJA) * 1e9).toLong()) return true
        }
        val g = GolpeDeHechizo.para(id) ?: return false
        return g.golpea < 0 || ahora < g.golpea
    }

    /** Si ya ha llegado el golpe de ese dano: el atacante, o el hechizo que va hacia el. */
    private fun listoParaSaltar(d: Destello, ahora: Long): Boolean {
        val esperado = (ahora - d.pedido) / 1e9
        val tiro = vivos.firstOrNull { it.tipo == Tipo.GOLPE && it.clave == d.clave }
        if (tiro != null) {
            return if (tiro.inicio < 0) esperado >= 0.7 else ahora >= tiro.inicio + (tiro.viaje * 1e9).toLong()
        }
        // El motor avisa del dano ANTES que de que se ha resuelto el hechizo:
        // se espera un poco a que aparezca su proyectil.
        return esperado >= (if (d.combate) 0.11 else 0.2)
    }

    /** Un fotograma: busca donde esta cada uno, lo mueve y quita los que han acabado. */
    fun avanzar(ahora: Long, posiciones: PosicionesDeMesa) {
        val it = vivos.iterator()
        while (it.hasNext()) {
            val d = it.next()
            if (d.pedido < 0) d.pedido = ahora
            if (d.tipo != Tipo.SALE) {
                posiciones.enRaiz(d.clave)?.takeIf { it.width > 1f && it.height > 1f }?.let { d.donde = it }
            }
            if (d.inicio < 0) {
                if (d.tipo == Tipo.DANO && !listoParaSaltar(d, ahora)) {
                    if (ahora - d.pedido > ESPERA_NS + 1_000_000_000L) it.remove()
                    continue
                }
                if (d.donde == null) {
                    // Todavia no esta pintada (la que entra) o ya no se ve.
                    if (ahora - d.pedido > ESPERA_NS) {
                        android.util.Log.d("NeoMatch", "destellos: no se ve " + d.clave)
                        it.remove()
                    }
                    continue
                }
                d.montar(d.origen?.let { o -> posiciones.enRaiz(o) }?.takeIf { it.width > 1f }, EntradaComandante.mesa.height.toFloat())
                android.util.Log.d("NeoMatch", "destellos: " + d.tipo + " " + (d.salida ?: d.elementos) + " sobre " + d.clave)
                d.inicio = ahora
                val k = d.clave
                if (d.tipo == Tipo.DANO && k is ClaveDeMesa.Jugador) Sacudidas.pedir(k.id)
            }
            val t = min((ahora - d.inicio) / 1e9, forge.neo.android.engine.Pruebas.destelloCongelado.toDouble())
            if (t >= d.duracion) it.remove() else d.mover(t)
        }
        tic++
    }

    fun elementosDe(set: forge.card.ColorSet?): List<Element> =
        if (set == null) emptyList()
        else Element.of(set.hasWhite(), set.hasBlue(), set.hasBlack(), set.hasRed(), set.hasGreen())

    /**
     * Lee ya las piezas de los destellos, a lo que mide una carta en esta mesa, y
     * las cifras del dano: el primer hechizo las encuentra hechas.
     */
    fun preparar(ancho: Float, alto: Float, densidad: Float) {
        if (!encendido) return
        Cifras.preparar(densidad)
        val w = ancho.toDouble()
        val h = alto.toDouble()
        Piezas.preparar({ 0.3 + (it as ImpactMotion).seconds() }, {
            buildList {
                for (e in Element.entries) {
                    add(ImpactMotion.hit(listOf(e), true, 1))
                    add(ImpactMotion.arrive(listOf(e), 1))
                }
                add(ImpactMotion.blow(true, false, false, 1))
                for (x in ImpactMotion.Exit.entries) add(ImpactMotion.leave(x, 1))
            }
        }) { m, t, out -> m.frame(t, 1.0, 400.0, 400.0, w, h, 0.3, 0.0, 0.0, 0.0, out) }
    }
}

/**
 * LAS CIFRAS DEL DANO, con el mismo volumen que el resto
 * (`forge.neo.fx.Letters`): once dibujos hechos una vez, en otro hilo.  La letra
 * es la del sistema.
 */
internal object Cifras {
    private const val SIGNOS = "-0123456789"
    private var tam = 0f
    private var margen = 0f
    /** El centro de la cifra, no el del renglon: las cifras no bajan de el. */
    private var medio = 0f
    private var alto = 0
    private val izquierda = FloatArray(SIGNOS.length)
    private val ancho = FloatArray(SIGNOS.length)
    /** Rojo y veneno. */
    private val hojas = arrayOfNulls<Bitmap>(2)

    private val letra = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Typeface.create("sans-serif-black", Typeface.NORMAL) }
    private val imagen = Paint(Paint.FILTER_BITMAP_FLAG)
    private val de = RectPx()
    private val a = RectF()
    private val signos = IntArray(8)

    fun preparar(densidad: Float) {
        if (tam > 0f) return
        tam = min(96f, 36f * densidad)
        margen = tam * Letters.MARGIN.toFloat()
        val p = Paint(letra).apply { textSize = tam }
        var x = 0f
        for (i in SIGNOS.indices) {
            izquierda[i] = x
            // Cada una en su celda de pixeles enteros: la de al lado no asoma.
            ancho[i] = ceil(p.measureText(SIGNOS, i, i + 1) + 2 * margen)
            x += ancho[i]
        }
        val fm = p.fontMetrics
        alto = ceil(fm.descent - fm.ascent + 2 * margen).toInt()
        medio = margen - fm.ascent - tam * 0.36f
        val w = x.toInt()
        for ((k, mat) in listOf(Letters.WOUND, Letters.POISON).withIndex()) {
            Piezas.aparte({
                LetrasDeOro.relieve(w, alto, mat, tam) { c ->
                    for (i in SIGNOS.indices) c.drawText(SIGNOS, i, i + 1, izquierda[i] + margen, margen - fm.ascent, p)
                }
            }) { hojas[k] = it }
        }
    }

    /** "-3" con el centro ahi.  @param cuerpo el tamanyo de la letra */
    fun pintar(c: android.graphics.Canvas, cuanto: Int, veneno: Boolean, x: Float, y: Float, cuerpo: Float, alfa: Float) {
        if (alfa <= 0.004f) return
        val opaco = (alfa.coerceAtMost(1f) * 255).toInt()
        val hoja = hojas[if (veneno) 1 else 0]
        if (hoja == null) {
            // Todavia no estan pintadas: la letra a secas, con su borde.
            letra.textSize = cuerpo
            letra.textAlign = Paint.Align.CENTER
            letra.style = Paint.Style.STROKE
            letra.strokeWidth = cuerpo * 0.1f
            letra.color = 0xFF190000.toInt()
            letra.alpha = opaco
            c.drawText("-$cuanto", x, y + cuerpo * 0.36f, letra)
            letra.style = Paint.Style.FILL
            letra.color = if (veneno) 0xFF9BFF7A.toInt() else 0xFFFF5A44.toInt()
            letra.alpha = opaco
            c.drawText("-$cuanto", x, y + cuerpo * 0.36f, letra)
            return
        }
        var n = 0
        var resto = cuanto
        do {
            signos[n++] = 1 + resto % 10
            resto /= 10
        } while (resto > 0 && n < signos.size - 1)
        signos[n++] = 0
        val k = cuerpo / tam
        var total = 0f
        for (i in 0 until n) total += (ancho[signos[i]] - 2 * margen) * k
        var pluma = x - total / 2
        imagen.alpha = opaco
        for (i in n - 1 downTo 0) {
            val g = signos[i]
            de.set(izquierda[g].toInt(), 0, (izquierda[g] + ancho[g]).toInt(), alto)
            a.set(pluma - margen * k, y - medio * k, pluma + (ancho[g] - margen) * k, y + (alto - medio) * k)
            c.drawBitmap(hoja, de, a, imagen)
            pluma += (ancho[g] - 2 * margen) * k
        }
    }
}

/**
 * LA CARTA QUE SE VA (decisiones 418 y 844).  El motor mata la criatura al
 * resolver, y el hechizo aun tiene que volar hasta ella: sin esto el efecto
 * llegaba a un hueco vacio (Ana: *"la criatura muere y desaparece antes de que
 * llegue el efecto"*).  Se queda en su sitio hasta el golpe, y entonces se va
 * segun ADONDE: la que muere se quema, la que se exilia se deshace en un hilo de
 * luz y la que vuelve a la mano va hacia su duenyo.  Hasta ahora, sin un hechizo
 * por medio, simplemente dejaba de estar.
 *
 * NO ES UNA COPIA: es su misma baldosa, que se queda en su fila ([Fantasmas.conHuecos]).
 * Asi las demas no se mueven hasta que se ha ido - en una limpieza de mesa, tu Sol Ring
 * saltaba al sitio de la criatura antes del golpe y la tapaba - y no hay que componer
 * nada, que es lo caro.  Solo la que se va de una pila que sigue ahi (una ficha de
 * cinco) necesita su copia, y de esas, pocas a la vez.
 *
 * Solo con los destellos encendidos.
 *
 * @param todas la pila entera, si se va entera; [carta] es la que se ve
 * @param orden los ids del campo de [jugador] cuando estaba: para volver a ponerla donde iba
 */
internal class Fantasma(
    val carta: CardOnTable, var donde: Rect, val arriba: Boolean, salida: ImpactMotion.Exit?,
    val enSuFila: Boolean, val todas: List<CardOnTable> = listOf(carta), val jugador: Int = -1, val orden: List<Int> = emptyList(),
) {
    /** Adonde va.  Nula mientras no se sabe: el retrato sin ella puede llegar antes que el aviso. */
    var salida by mutableStateOf(salida)
    /** La mata un hechizo de los que tienen su efecto, y todavia no ha empezado. */
    var esperaHechizo = false
    var nacido = -1L
    var seVa = -1L
    var acabo = -1L

    // Lo que lee su capa.
    var alfa = 1f
    var ancho = 1f
    var alto = 1f
    var baja = 0f
    var velo = 0f

    /** Su baldosa, desde su propia capa: ni se compone ni se vuelve a pintar. */
    fun vestir(capa: GraphicsLayerScope) {
        Destellos.tic
        if (seVa < 0) return
        capa.alpha = alfa.coerceIn(0f, 1f)
        capa.scaleX = ancho
        capa.scaleY = alto
        capa.translationY = baja * capa.size.height
    }

    fun mover(u: Float) {
        val e = u * u
        val quema = (u / 0.6f).coerceAtMost(1f)
        when (salida) {
            ImpactMotion.Exit.RETURNS -> {
                alfa = 1 - u
                ancho = 1 - 0.4f * e
                alto = ancho
                baja = (if (arriba) -0.55f else 0.55f) * e
            }
            ImpactMotion.Exit.DIES -> {
                // Se quema antes de irse: la opacidad espera a que este negra.
                alfa = 1 - e * e
                ancho = 1 - 0.18f * e
                alto = ancho
                velo = 0.82f * quema
            }
            ImpactMotion.Exit.EXILED -> {
                alfa = 1 - e * e
                ancho = 1 - 0.94f * e
                alto = 1 + 0.12f * e
                velo = 0.92f * quema
            }
            ImpactMotion.Exit.SPENT, null -> {
                alfa = 1 - u
                ancho = 1 - 0.18f * e
                alto = ancho
            }
        }
    }
}

internal object Fantasmas {
    private val TOPE get() = if (Ritmo.justo) 3 else 6
    private const val SEGUNDOS = 0.23

    val vivos = mutableStateListOf<Fantasma>()

    /** Las que estan en su fila, por su id.  Lo mira la capa de cada baldosa. */
    val enSuFila = mutableStateMapOf<Int, Fantasma>()

    /** Adonde va cada una de las que se acaban de ir.  Lo escribe el hilo del motor: nada de Compose. */
    private val salidas = ConcurrentHashMap<Int, Pair<ImpactMotion.Exit, Long>>()
    private const val RECIENTE_NS = 3_000_000_000L

    /** El retrato anterior. */
    private var antes: TableSnapshot? = null

    /** Desde el hilo del motor: esa carta deja la mesa, y se va asi. */
    fun seVa(id: Int, salida: ImpactMotion.Exit) {
        val ahora = System.nanoTime()
        if (salidas.size > 60) salidas.values.removeAll { ahora - it.second > RECIENTE_NS }
        salidas[id] = salida to ahora
    }

    /**
     * Hay retrato nuevo: las que faltan, y se sabe por que, se quedan un momento en su sitio.
     * ANTES de pintar las mesas, en el mismo fotograma en que la carta deja la suya, o parpadea.
     */
    fun mesaNueva(mesa: TableSnapshot, posiciones: PosicionesDeMesa) {
        val viejo = antes
        // Como se veia, con las que ya se estaban yendo: mueren de una en una, y el orden es el de antes de la primera.
        val pintada = viejo?.let { conHuecos(it) }
        antes = mesa
        if (!Destellos.encendido) {
            quitar { true }
            return
        }
        val ahora = HashSet<Int>()
        fun estan(cartas: List<CardOnTable>) {
            // Un equipo que se pone deja su sitio, pero no la mesa.  Lo exiliado bajo una carta, si.
            for (c in cartas) if (c.zona != "Exile") {
                ahora += c.id
                estan(c.enganchadas)
            }
        }
        mesa.jugadores.forEach { estan(it.campo) }
        quitar { f -> f.todas.any { it.id in ahora } }
        // Las que acabaron de irse siguen apagadas: la fila tarda un fotograma mas en rehacerse sin
        // ellas, y encenderlas aqui las ensenyaba enteras justo entonces.  Salvo que hayan vuelto.
        if (enSuFila.isNotEmpty()) {
            val hora = System.nanoTime()
            enSuFila.entries.removeAll { (id, f) -> id in ahora || (f.acabo >= 0 && hora - f.acabo > RECIENTE_NS) }
        }
        if (viejo == null || pintada == null) return
        // Una limpieza de mesa las mata de una en una, y el retrato sin la primera llega antes
        // que el aviso de que se ha resuelto: se iba sola, sin esperar al golpe.
        // Con objetivo no es una limpieza: un Cyclonic Rift sin sobrecarga devuelve UNA carta y no
        // saca su remolino (`SpellImpact.signedName`), asi que no hay nada que esperar.
        val delHechizo = viejo.pila.firstOrNull()?.let {
            val firma = SpellSignature.of(it.fuente)
            firma != SpellSignature.NONE && (firma.atTarget || it.objetivos.isEmpty())
        } == true
        for (j in viejo.jugadores) {
            if (j.campo.all { it.id in ahora }) continue
            val orden = pintada.jugadores.firstOrNull { it.id == j.id }?.campo.orEmpty().map { it.id }
            val deCriaturas = j.criaturas
            for (fila in listOf(deCriaturas, j.permanentes, j.tierras)) for (p in apilarIguales(fila, viejo.apilarFichas)) {
                val idas = p.todas.filter { it.id !in ahora }
                if (idas.isEmpty()) continue
                // Lo que no es criatura no guarda el sitio (salvo en una limpieza): al gastar un Tesoro, el de
                // al lado se movia un cuarto de segundo mas tarde, justo cuando vas a tocarlo.  Y lo que solo
                // se gasta no lo mata el hechizo: es lo que pagas para responderle.
                val gastada = idas.all { salidas[it.id]?.first == ImpactMotion.Exit.SPENT }
                val entera = idas.size == p.todas.size && (fila === deCriaturas || (delHechizo && !gastada))
                if (entera) nace(idas.first(), idas, true, j, orden, posiciones, delHechizo)
                else idas.forEach { nace(it, listOf(it), false, j, orden, posiciones, delHechizo) }
            }
        }
    }

    private fun nace(
        c: CardOnTable, todas: List<CardOnTable>, enFila: Boolean, j: PlayerSnapshot, orden: List<Int>, posiciones: PosicionesDeMesa,
        delHechizo: Boolean,
    ) {
        if (!enFila && vivos.count { !it.enSuFila } >= TOPE) return
        // Sin suscribirse: las posiciones cambian a cada paso.
        val r = Snapshot.withoutReadObservation { posiciones.enRaiz(ClaveDeMesa.Carta(c.id)) } ?: return
        if (r.width <= 1f || r.height <= 1f) return
        // Lo que el motor esperaba de ella ya no lo espera.
        val f = Fantasma(
            c, r, !j.esLocal, adondeVan(todas), enFila,
            todas.map { if (it.seleccionable || it.jugable) it.copy(seleccionable = false, jugable = false) else it }, j.id, orden,
        )
        f.esperaHechizo = delHechizo
        vivos += f
        if (enFila) enSuFila[c.id] = f
    }

    private fun adondeVan(cartas: List<CardOnTable>): ImpactMotion.Exit? {
        var salida: ImpactMotion.Exit? = null
        for (x in cartas) salidas.remove(x.id)?.takeIf { System.nanoTime() - it.second < RECIENTE_NS }?.let { salida = salida ?: it.first }
        return salida
    }

    private inline fun quitar(cual: (Fantasma) -> Boolean) {
        for (i in vivos.indices.reversed()) {
            val f = vivos[i]
            if (!cual(f)) continue
            // La que ha acabado de irse sigue apagada (ver `mesaNueva`).
            if (f.alfa > 0f || f.jugador < 0) enSuFila.remove(f.carta.id) else f.acabo = System.nanoTime()
            vivos.removeAt(i)
        }
    }

    /** Al salir de la mesa: lo de esta partida no le sirve a la siguiente. */
    fun vaciar() {
        vivos.clear()
        enSuFila.clear()
        antes = null
        salidas.clear()
    }

    /** La mesa con las que se estan yendo todavia en su sitio: la que se pinta. */
    fun conHuecos(mesa: TableSnapshot): TableSnapshot {
        val enFila = vivos.filter { it.enSuFila }
        if (enFila.isEmpty()) return mesa
        return mesa.copy(jugadores = mesa.jugadores.map { j ->
            // Su equipo, que se queda en la mesa, sigue con ella hasta que se va: no sale dos veces.
            val consigo = HashSet<Int>()
            for (f in enFila) for (c in f.todas) for (a in c.enganchadas) if (a.zona != "Exile") consigo += a.id
            val suyas = enFila.filter { it.jugador == j.id }
            if (suyas.isEmpty() && j.campo.none { it.id in consigo }) return@map j
            val campo = j.campo.filterTo(ArrayList()) { it.id !in consigo }
            for (f in suyas) for (c in f.todas) {
                if (campo.any { it.id == c.id }) continue
                // Detras de la mas cercana de las que llevaba delante que siga ahi.
                var en = 0
                for (k in f.orden.indexOf(c.id) - 1 downTo 0) {
                    val i = campo.indexOfFirst { it.id == f.orden[k] }
                    if (i >= 0) {
                        en = i + 1
                        break
                    }
                }
                campo.add(en, c)
            }
            j.copy(campo = campo)
        })
    }

    /** Si esa ya no esta en la partida, aunque se vea: ni se toca, ni se apila con una igual que acaba de entrar. */
    fun yaNoEsta(id: Int): Boolean = Snapshot.withoutReadObservation { seVeAun(id) }

    /** Lo mismo, para quien tiene que enterarse cuando acaba. */
    fun seVeAun(id: Int): Boolean = vivos.any { f -> f.enSuFila && f.todas.any { it.id == id } }

    /** Mientras se va, lo que se mueve es ella: su sitio sigue siendo el que era. */
    fun moviendose(id: Int): Boolean = Snapshot.withoutReadObservation { (enSuFila[id]?.seVa ?: -1L) >= 0 }

    /** Para la prueba (`--ez neo.salidas true`): esa se va, de esa manera, sin irse. */
    fun probar(carta: CardOnTable, donde: Rect, salida: ImpactMotion.Exit) {
        if (carta.id in enSuFila) return
        val f = Fantasma(carta, donde, true, salida, true)
        vivos += f
        enSuFila[carta.id] = f
    }

    fun avanzar(ahora: Long, posiciones: PosicionesDeMesa) {
        quitar { f ->
            if (f.nacido < 0) f.nacido = ahora
            if (f.seVa < 0) {
                val edad = (ahora - f.nacido) / 1e9
                if (f.enSuFila) {
                    val aqui = posiciones.ahoraMismo(ClaveDeMesa.Carta(f.carta.id))
                    // Has pasado a mirar a otro rival: su fila ya no se ve, y ella tampoco.
                    if (aqui == null && edad > 0.1) {
                        android.util.Log.d("NeoMatch", "fantasma: ya no se ve " + f.carta.id)
                        return@quitar true
                    }
                    // Donde esta AHORA, que su fila se ha podido mover.
                    if (aqui != null && aqui.width > 1f) f.donde = aqui
                }
                if (f.salida == null) f.salida = adondeVan(f.todas)
                if (f.esperaHechizo) {
                    if (f.salida != ImpactMotion.Exit.SPENT && edad < 0.7 && f.todas.none { GolpeDeHechizo.para(it.id) != null }) return@quitar false
                    f.esperaHechizo = false
                }
                // Un instante siempre: el aviso de adonde va, o el de lo que la mata, puede llegar un pelo despues.
                if (edad < 1.4 && (edad < 0.07 || f.todas.any { Destellos.leFaltaElGolpe(it.id, ahora) })) return@quitar false
                // Ni ha muerto, ni se ha ido, ni le han dado: deja de estar, y ya.
                if (f.salida == null && f.todas.none { Destellos.vaHacia(it.id) }) {
                    android.util.Log.d("NeoMatch", "fantasma: sin motivo " + f.carta.id)
                    return@quitar true
                }
                f.seVa = ahora
                android.util.Log.d("NeoMatch", "fantasma: se va " + f.carta.id + " " + f.salida + " tras " + (edad * 1000).toInt() + " ms")
                // La ceniza y la luz, para unas pocas: en una limpieza de mesa ya estan las del hechizo.
                f.salida?.let { s ->
                    if (Destellos.vivos.count { it.tipo == Destellos.Tipo.SALE } < TOPE) Destellos.sale(f.carta.id, f.donde, s)
                }
            }
            val u = min((ahora - f.seVa) / 1e9, forge.neo.android.engine.Pruebas.destelloCongelado.toDouble()) / SEGUNDOS
            f.mover(u.toFloat().coerceAtMost(1f))
            u >= 1
        }
    }
}

/**
 * EL GOLPE DEL COMBATE (decision 418): la criatura que hace dano en combate se
 * lanza un instante hacia lo que golpea y vuelve, como en Arena.  El avance de
 * "esta atacando" ya existia; esto es el momento del dano.  Lo pide
 * `AndroidMatchUI` y lo pinta la propia baldosa (`CardMini`).
 */
internal object Golpes {
    /** Por carta: cuando se pidio y a quien golpea. */
    val pendientes = mutableStateMapOf<Int, Pair<Long, ClaveDeMesa>>()
    private const val CADUCA_NS = 1_000_000_000L

    fun pedir(id: Int, objetivo: ClaveDeMesa) {
        if (!Destellos.encendido) return
        val ahora = System.nanoTime()
        // Las de un rival que no miras no las pinta nadie, y no se borraban nunca: con
        // cuarenta acumuladas ya no embestia ninguna carta en toda la partida.
        pendientes.filterValues { ahora - it.first > CADUCA_NS }.keys.forEach { pendientes.remove(it) }
        if (pendientes.size < 40) pendientes[id] = ahora to objetivo
    }

    /** Esa embestida ya esta, o su carta ha dejado la mesa a medias.  Si hay otra mas nueva, esa se queda. */
    fun acabar(id: Int, golpe: Pair<Long, ClaveDeMesa>?) {
        if (golpe != null && pendientes[id] === golpe) pendientes.remove(id)
    }
}

/**
 * LA SACUDIDA DE LA CHAPA (decision 424): el jugador que recibe dano, como en
 * Arena (Discord, 18-10-2026: *"some kind of effect when you damage yourself"*).
 * La pinta la propia chapa (`ChapaDeJugador`), solo mientras dura.
 */
internal object Sacudidas {
    val pendientes = mutableStateMapOf<Int, Long>()

    fun pedir(id: Int) {
        if (!Destellos.encendido || pendientes.size >= 8) return
        pendientes[id] = System.nanoTime()
    }
}

/**
 * EL LIENZO, por encima de la mesa y fuera de la capa que escala (lee
 * rectangulos ya transformados, como las flechas).  Vacio, no hay ni reloj.
 */
@Composable
internal fun DestellosDeMesa(posiciones: PosicionesDeMesa, mesa: TableSnapshot, modifier: Modifier = Modifier) {
    if (!Destellos.encendido) return
    if (Destellos.vivos.isEmpty() && Fantasmas.vivos.isEmpty()) return
    var origen by remember { mutableStateOf(Offset.Zero) }
    LaunchedEffect(Unit) {
        // Hasta que las dos listas se vacian: entonces esto deja de componerse.
        while (true) withFrameNanos { t ->
            Fantasmas.avanzar(t, posiciones)
            Destellos.avanzar(t, posiciones)
        }
    }
    val densidad = LocalDensity.current
    // En su propia capa: lo que cambia aqui no obliga a repintar la mesa.
    Box(
        modifier.graphicsLayer { }.onGloballyPositioned { origen = it.localToRoot(Offset.Zero) },
        contentAlignment = AbsoluteAlignment.TopLeft,
    ) {
        for (f in Fantasmas.vivos) key(f.carta.id) {
            // Lo anotado de una girada es su caja ya girada: aqui se deshace, que CardMini la vuelve a girar.
            val k = if (f.carta.girada) encogidoAlGirar(mesa.soloArte) else 1f
            val w = if (f.carta.girada) f.donde.height / k else f.donde.width
            val h = if (f.carta.girada) f.donde.width / k else f.donde.height
            val caja = Modifier.size(with(densidad) { w.toDp() }, with(densidad) { h.toDp() })
            fun GraphicsLayerScope.colocar() {
                Destellos.tic
                translationX = f.donde.center.x - origen.x - w / 2
                translationY = f.donde.center.y - origen.y - h / 2 + f.baja * f.donde.height
            }
            // La que deja una pila que sigue ahi, en su copia: una textura que ya no cambia, irse es moverla y apagarla.
            if (!f.enSuFila) Box(
                caja.graphicsLayer {
                    colocar()
                    compositingStrategy = CompositingStrategy.Offscreen
                    alpha = f.alfa.coerceIn(0f, 1f)
                    scaleX = f.ancho
                    scaleY = f.alto
                },
            ) {
                CardMini(
                    // Sin su avance de atacante, que ya va en donde estaba.
                    remember(f) { f.carta.copy(atacando = false, seleccionable = false, jugable = false) },
                    haciaArriba = false, arrastrable = false, onTocar = {}, onSoltar = {},
                    modifier = Modifier.fillMaxSize(), soloArte = mesa.soloArte, gestos = false, anotarPosicion = false,
                )
            }
            // Y el velo encima, aparte: dentro obligaba a pintar la carta entera otra vez en cada fotograma.
            if (f.salida == ImpactMotion.Exit.DIES || f.salida == ImpactMotion.Exit.EXILED) Box(
                caja.graphicsLayer {
                    colocar()
                    compositingStrategy = CompositingStrategy.ModulateAlpha
                    alpha = (f.alfa * f.velo).coerceIn(0f, 1f)
                    // Una girada se pinta girada: el velo, tambien (y entonces su ancho es el alto de la pantalla).
                    rotationZ = if (f.carta.girada) 90f else 0f
                    scaleX = k * (if (f.carta.girada) f.alto else f.ancho)
                    scaleY = k * (if (f.carta.girada) f.ancho else f.alto)
                }.background(if (f.salida == ImpactMotion.Exit.EXILED) VELO_DE_LUZ else VELO_DE_CENIZA, RoundedCornerShape(6.dp)),
            )
        }
        Canvas(Modifier.fillMaxSize()) {
            Destellos.tic
            drawIntoCanvas {
                val n = it.nativeCanvas
                n.save()
                n.translate(-origen.x, -origen.y)
                for (d in Destellos.vivos) if (d.inicio >= 0) d.pintar(n, density)
                n.restore()
            }
        }
    }
}

private val VELO_DE_CENIZA = Color(0xFF0B0608)
private val VELO_DE_LUZ = Color(0xFFFFFBEA)
