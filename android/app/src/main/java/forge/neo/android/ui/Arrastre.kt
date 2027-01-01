package forge.neo.android.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs
import kotlinx.coroutines.withTimeoutOrNull

internal val LocalBloqueadoresArrastrables = staticCompositionLocalOf { emptySet<Int>() }

/** Traduce el gesto, sin decidir legalidad: el motor sigue validando cada pareja. */
internal fun parejaDeBloqueoArrastrada(mesa: TableSnapshot, origen: Int, destino: Arrastre.Blanco?): Pair<Int, Int>? {
    if (!mesa.declarandoBloqueadores) return null
    val atacante = (destino as? Arrastre.Blanco.Carta)?.id ?: return null
    if (mesa.combate.none { it.atacante.id == atacante }) return null
    if (mesa.jugadores.none { it.esLocal && it.criaturas.any { c -> c.id == origen } }) return null
    return atacante to origen
}

/**
 * ARRASTRAR UNA CARTA, Y QUE NO SE PISE CON LA PULSACION LARGA.
 *
 * El escritorio arrastra y suelta cartas con el raton, y eso "traduce bien" a
 * tactil (seccion 7.3).  Lo que NO traduce es la convivencia: alli el click
 * derecho abre la carta y el izquierdo la arrastra, dos botones distintos.
 * Aqui solo hay un dedo, y **empezar a arrastrar y empezar una pulsacion larga
 * son literalmente el mismo gesto durante los primeros milisegundos.**
 *
 * ---------------------------------------------------------------------------
 * COMO SE SEPARAN: por MOVIMIENTO, no por tiempo
 * ---------------------------------------------------------------------------
 *
 * ```
 *   dedo abajo
 *     |
 *     +-- se levanta enseguida .................. TOQUE   -> selectCard
 *     +-- se mueve en VERTICAL antes del plazo .. ARRASTRE
 *     +-- se mueve en HORIZONTAL ................ no es nuestro: la fila se desplaza
 *     +-- se queda QUIETO hasta el plazo ........ ZOOM
 * ```
 *
 * Los dos no pueden pisarse **por construccion**: el zoom exige quedarse
 * quieto y el arrastre exige haberse movido.  No es un desempate ni una
 * heuristica con margen; son condiciones excluyentes.
 *
 * Y lo horizontal se deja pasar a proposito: la mano y las filas de la mesa son
 * listas que se desplazan a lo ancho.  Si nos quedaramos con todo movimiento,
 * arrastrar la mano para ver la septima carta arrastraria la primera.  Arriba y
 * abajo es "jugar"; a los lados es "mirar".
 *
 * ---------------------------------------------------------------------------
 * QUE SIGNIFICA SOLTAR, Y POR QUE NO INVENTA NINGUNA REGLA
 * ---------------------------------------------------------------------------
 *
 * Soltar en el vacio es **un `selectCard`**: exactamente lo mismo que tocarla.
 * Soltar encima de otra carta o de un jugador son **dos `selectCard`
 * seguidos**, que es lo mismo que tocar una y luego la otra.
 *
 * O sea que arrastrar no puede hacer nada que tocar no pudiera: quien decide
 * que significa sigue siendo el input activo del motor (seccion 8).  Lo unico
 * que anyade es que la intencion se ve mientras se hace.
 */
object Arrastre {

    /** Donde se puede soltar algo. */
    sealed interface Blanco {
        data class Carta(val id: Int) : Blanco
        data class Jugador(val id: Int) : Blanco
    }

    var carta by mutableStateOf<CardOnTable?>(null)
        private set

    /** Donde esta el dedo, en coordenadas de ventana. */
    var dedo by mutableStateOf(Offset.Zero)
        private set

    /** Lo que hay debajo del dedo ahora mismo, para poder resaltarlo. */
    var blanco by mutableStateOf<Blanco?>(null)
        private set

    /** Lo que mide la carta que se arrastra, para pintar el fantasma igual. */
    var medida by mutableStateOf(IntSize.Zero)
        private set

    /**
     * SOLTAR AHORA MISMO DEVOLVERIA LA CARTA A LA MANO.
     *
     * Lo enciende la mano cuando el dedo vuelve sobre ella con una carta
     * agarrada (ver `ManoEnAbanico`).  Sin esto, soltar ahi **parece que no ha
     * hecho nada** - la carta desaparece del dedo y vuelve a su sitio - y lo
     * que se hace es intentarlo otra vez.
     *
     * Es informacion, no una regla: lo que decide si se juega o no es donde
     * esta el dedo al soltar, y eso se mira alli.
     */
    var devolviendo by mutableStateOf(false)
        internal set

    /**
     * LA CARTA VIENE DE LA MANO: solo entonces sale la esquina de ampliar
     * ([LupaDeMano]).  Una criatura que se arrastra para atacar ya se amplia
     * con la pulsacion larga; una carta de la mano no tiene esa pulsacion,
     * porque apoyar el dedo en la mano es mirarla (decision 114).
     */
    var desdeLaMano by mutableStateOf(false)
        private set

    /** El dedo esta sobre la esquina de ampliar: soltar ahi la amplia, no la juega. */
    var enLaLupa by mutableStateOf(false)
        private set

    /**
     * La zona de ampliar: el centro de su circulo (una esquina, o el medio de
     * un lado - decision 192) en coordenadas de VENTANA, y su radio en
     * pixeles.  Null mientras no hay zona.
     */
    private var lupaCentro: Offset? = null
    private var lupaRadio = 0f

    internal fun registrarLupa(centro: Offset?, radio: Float) {
        lupaCentro = centro
        lupaRadio = radio
    }

    /**
     * Un circulo con centro en la esquina (o en el borde), no el rectangulo:
     * es lo que se pinta, y soltar en el hueco de fuera del arco no puede
     * ampliar.
     */
    private fun dentroDeLaLupa(pos: Offset): Boolean {
        val c = lupaCentro ?: return false
        return (pos - c).getDistance() <= lupaRadio
    }

    /**
     * Cuanto le falta al dedo para entrar en la zona, en pixeles (0 dentro), o
     * null si no hay zona.  Para el aviso "solo al acercarla" (decision 192).
     */
    internal fun distanciaALaLupa(pos: Offset): Float? {
        val c = lupaCentro ?: return null
        return ((pos - c).getDistance() - lupaRadio).coerceAtLeast(0f)
    }

    // Los rectangulos de lo que hay en pantalla, en coordenadas de VENTANA.
    // Se rellenan solos desde onGloballyPositioned y se olvidan al salir de la
    // composicion: sin ese olvido, una criatura que muere seguiria siendo un
    // blanco valido en el sitio donde estaba.
    private val cartas = HashMap<Int, Rect>()
    private val jugadores = HashMap<Int, Rect>()

    internal fun rectangulo(id: Int): Rect? = cartas[id]

    internal fun registrarCarta(id: Int, r: Rect) {
        cartas[id] = r
    }

    internal fun olvidarCarta(id: Int) {
        cartas.remove(id)
    }

    internal fun registrarJugador(id: Int, r: Rect) {
        jugadores[id] = r
    }

    internal fun olvidarJugador(id: Int) {
        jugadores.remove(id)
    }

    internal fun empezar(c: CardOnTable, pos: Offset, tamano: IntSize, deLaMano: Boolean = false) {
        carta = c
        dedo = pos
        medida = tamano
        blanco = null
        devolviendo = false
        desdeLaMano = deLaMano
        enLaLupa = false
    }

    internal fun mover(pos: Offset) {
        dedo = pos
        // Sobre la esquina no hay blanco: nada se ilumina como si se fuera a
        // jugar alli, porque no se va a jugar.
        enLaLupa = desdeLaMano && dentroDeLaLupa(pos)
        blanco = if (enLaLupa) null else blancoEn(pos)
    }

    /** Termina el arrastre y devuelve donde se solto, o null si en el vacio. */
    internal fun soltar(): Blanco? {
        val donde = blanco
        // De aqui sale su vuelo si entra en la mesa (decision 526).
        val suelta = carta
        if (suelta != null && desdeLaMano) EntradasEnVuelo.soltada(suelta.id, dedo)
        carta = null
        blanco = null
        devolviendo = false
        desdeLaMano = false
        enLaLupa = false
        return donde
    }

    /** Sin blanco: lo llama la mano mientras la carta vuelve a ella para ordenarla (decision 541). */
    internal fun sinBlanco() {
        blanco = null
    }

    internal fun cancelar() {
        carta = null
        blanco = null
        devolviendo = false
        desdeLaMano = false
        enLaLupa = false
    }

    /**
     * Las cartas ANTES que los jugadores: la barra de un jugador ocupa toda su
     * franja, asi que soltar sobre una criatura suya caeria tambien dentro del
     * rectangulo del jugador.  Lo pequenyo manda.
     */
    private fun blancoEn(pos: Offset): Blanco? {
        val propia = carta?.id
        cartas.entries.firstOrNull { (id, r) -> id != propia && r.contains(pos) && !Fantasmas.yaNoEsta(id) }
            ?.let { return Blanco.Carta(it.key) }
        jugadores.entries.firstOrNull { (_, r) -> r.contains(pos) }
            ?.let { return Blanco.Jugador(it.key) }
        return null
    }

    /** Si esta carta es ahora mismo el blanco, para pintarla distinta. */
    fun esBlanco(id: Int): Boolean = (blanco as? Blanco.Carta)?.id == id

    fun esBlancoJugador(id: Int): Boolean = (blanco as? Blanco.Jugador)?.id == id
}

/**
 * LOS TRES GESTOS DE UNA CARTA, en un solo detector.
 *
 * Tienen que estar juntos por narices: son el mismo `down` y hay que decidir
 * entre ellos antes de consumir nada.  Con tres modificadores separados
 * (`clickable`, `combinedClickable`, `draggable`) el primero que consume gana y
 * los otros dos no llegan a enterarse.
 *
 * @param arrastrable las cartas del rival no se arrastran: no hay ningun gesto
 *   del motor que empiece por "coge una carta del otro".  Tocarlas y ampliarlas
 *   si, que es como se eligen objetivos.
 */
@Composable
fun Modifier.gestosDeCarta(
    carta: CardOnTable,
    arrastrable: Boolean,
    onTocar: () -> Unit,
    onZoom: () -> Unit,
    onSoltar: (Arrastre.Blanco?) -> Unit,
): Modifier {
    var enVentana by remember { mutableStateOf(Offset.Zero) }
    var coordenadas by remember { mutableStateOf<LayoutCoordinates?>(null) }
    val cartaActual by rememberUpdatedState(carta)
    val tocarActual by rememberUpdatedState(onTocar)
    val zoomActual by rememberUpdatedState(onZoom)
    val soltarActual by rememberUpdatedState(onSoltar)
    var tamano by remember { mutableStateOf(IntSize.Zero) }

    // Al salir de la composicion se olvida su rectangulo.  Sin esto, la mesa
    // acumularia blancos fantasma en los sitios donde hubo cartas.
    DisposableEffect(carta.id) {
        onDispose {
            if (Arrastre.carta?.id == carta.id) Arrastre.cancelar()
            Arrastre.olvidarCarta(carta.id)
        }
    }

    val esBloqueador = carta.id in LocalBloqueadoresArrastrables.current
    return this
        // TalkBack (decision 676): el toque y la ampliacion, como acciones.
        .cartaParaLector(carta, tr("Usar"), onTocar = { tocarActual() }, onVer = { zoomActual() })
        .onGloballyPositioned {
            coordenadas = it
            enVentana = it.positionInWindow()
            tamano = it.size
            Arrastre.registrarCarta(
                carta.id,
                it.boundsInWindow(),
            )
        }
        .pointerInput(carta.id, arrastrable, esBloqueador) {
            val holgura = viewConfiguration.touchSlop
            val plazoLargo = viewConfiguration.longPressTimeoutMillis

            awaitEachGesture {
                val abajo = awaitFirstDown(requireUnconsumed = false)
                var acumulado = Offset.Zero
                var modo = Gesto.INDECISO
                val limite = System.currentTimeMillis() + plazoLargo

                // --- la carrera: quieto contra movido ---------------------
                while (modo == Gesto.INDECISO) {
                    val queda = limite - System.currentTimeMillis()
                    if (queda <= 0L) {
                        modo = Gesto.ZOOM
                        break
                    }
                    val evento = withTimeoutOrNull(queda) { awaitPointerEvent() }
                    if (evento == null) {
                        // Se acabo el plazo sin moverse: es una pulsacion larga.
                        modo = Gesto.ZOOM
                        break
                    }
                    val cambio = evento.changes.firstOrNull { it.id == abajo.id }
                    if (cambio == null || evento.changes.count { it.pressed } > 1 || cambio.isConsumed) {
                        modo = Gesto.NADA
                        break
                    }
                    if (!cambio.pressed) {
                        modo = Gesto.TOQUE
                        break
                    }
                    acumulado += cambio.positionChange()
                    if (acumulado.getDistance() > holgura) {
                        // Vertical = jugar; horizontal = que la fila se desplace.
                        modo = if (arrastrable && (abs(acumulado.y) > abs(acumulado.x) ||
                            (esBloqueador && abs(acumulado.y) > holgura * .5f))) {
                            Gesto.ARRASTRE
                        } else {
                            Gesto.NADA
                        }
                        if (modo == Gesto.ARRASTRE) cambio.consume()
                        break
                    }
                    // OJO: aqui NO se consume nada.  Mientras estamos decidiendo,
                    // la lista de detras tiene que poder ver los mismos eventos o
                    // el desplazamiento horizontal se perderia.
                }

                when (modo) {
                    Gesto.TOQUE -> tocarActual()
                    Gesto.ZOOM -> zoomActual()
                    Gesto.NADA -> Unit
                    Gesto.ARRASTRE -> {
                        try {
                        Arrastre.empezar(cartaActual, coordenadas?.takeIf { it.isAttached }?.localToWindow(abajo.position + acumulado)
                            ?: (enVentana + abajo.position + acumulado), tamano)
                        var vivo = true
                        while (vivo) {
                            val evento = awaitPointerEvent()
                            val cambio = evento.changes.firstOrNull { it.id == abajo.id }
                            if (cambio == null || evento.changes.count { it.pressed } > 1 || cambio.isConsumed) {
                                Arrastre.cancelar()
                                break
                            }
                            // A partir de aqui SI se consume: el arrastre es
                            // nuestro y la lista no debe desplazarse a la vez.
                            cambio.consume()
                            Arrastre.mover(coordenadas?.takeIf { it.isAttached }?.localToWindow(cambio.position)
                                ?: (enVentana + cambio.position))
                            if (!cambio.pressed) {
                                vivo = false
                                soltarActual(Arrastre.soltar())
                            }
                        }
                        } finally {
                            // La cancelacion de pointerInput tambien debe retirar la flecha.
                            Arrastre.cancelar()
                        }
                    }
                    Gesto.INDECISO -> Unit
                }
            }
        }
}

/**
 * LA CARTA PARA TALKBACK (decision 676, Discord, 14-11-2026: *"I have to turn
 * off my TalkBack to be able to pull up card info"*).
 *
 * Los gestos de una carta son un detector propio ([gestosDeCarta], y la mano
 * entera en `ManoEnAbanico`), y TalkBack no ve detectores: ve el arbol de
 * semantica.  Sin nada ahi, no habia carta que enfocar, y su "doble toque y
 * mantener" no llegaba como pulsacion larga.  Con el ajuste puesto, cada carta
 * es UN elemento (lo de dentro se calla: `clearAndSetSemantics`) que se lee con
 * su nombre y su estado, y lleva las dos acciones de siempre de TalkBack:
 * doble toque = el toque de la carta, doble toque y mantener = ampliarla (y
 * "Ver la carta" en el menu de acciones).  Apagado no cambia nada: es un
 * ajuste porque cambia como se anuncian todas las cartas.
 */
@Composable
fun Modifier.cartaParaLector(
    c: CardOnTable,
    etiquetaToque: String,
    onTocar: () -> Unit,
    onVer: () -> Unit,
): Modifier {
    if (!Ajustes.leerBool(Ajustes.LECTOR_DE_PANTALLA, false)) return this
    val tocar by rememberUpdatedState(onTocar)
    val ver by rememberUpdatedState(onVer)
    val descripcion = descripcionParaLector(c)
    val verLabel = tr("Ver la carta")
    return this.clearAndSetSemantics {
        contentDescription = descripcion
        onClick(label = etiquetaToque) { tocar(); true }
        onLongClick(label = verLabel) { ver(); true }
        customActions = listOf(CustomAccessibilityAction(verLabel) { ver(); true })
    }
}

/** Lo que dice TalkBack de una carta: nombre, tipo, fuerza y como esta ahora. */
internal fun descripcionParaLector(c: CardOnTable): String {
    if (c.bocaAbajo && c.carta.nombre.isBlank()) return tr("Carta boca abajo")
    val partes = ArrayList<String>()
    partes.add(c.carta.nombre)
    if (c.carta.tipo.isNotBlank()) partes.add(c.carta.tipo)
    if (c.carta.poder.isNotBlank() || c.carta.resistencia.isNotBlank()) {
        // En la mesa, la de ahora; en la mano puede no venir, y vale la impresa.
        partes.add(
            if (c.fuerza != 0 || c.resistencia != 0) "${c.fuerza}/${c.resistencia}"
            else "${c.carta.poder}/${c.carta.resistencia}",
        )
    }
    if (c.girada) partes.add(tr("girada"))
    if (c.atacando) partes.add(tr("atacando"))
    if (c.bloqueando) partes.add(tr("bloqueando"))
    if (c.seleccionable) partes.add(tr("se puede elegir")) else if (c.jugable) partes.add(tr("se puede jugar"))
    return partes.joinToString(", ")
}

/** En que ha quedado la carrera entre quedarse quieto y moverse. */
private enum class Gesto { INDECISO, TOQUE, ZOOM, ARRASTRE, NADA }

/**
 * EL PELLIZCO QUE ACERCA LA MESA.  El "Ctrl + rueda" del escritorio (seccion
 * 7.3), y el ultimo gesto que le quedaba sin traducir.
 *
 * No comparte carril con [gestosDeCarta] ni falta que hace: aquel se decide
 * por MOVIMIENTO (decision 17) y este se decide por **cuantos dedos hay**, que
 * es un eje distinto y no se puede confundir con el otro - tocar, arrastrar y
 * ampliar una carta son, por definicion, de un solo dedo. Mientras solo haya
 * uno, este detector no consume nada y es exactamente como si no estuviera:
 * la carta de debajo sigue viendo su toque, su arrastre o su fila
 * desplazandose igual que hoy. Solo en cuanto aparece un SEGUNDO dedo se
 * confirma que es un pellizco, y a partir de ahi si se consume - dos dedos no
 * pueden ser a la vez "desplaza la fila".
 *
 * Se pasa el FACTOR de cada fotograma, no la escala final: quien llama lleva
 * su propio estado y decide el minimo y el maximo (DECISIONES 26). Aqui no
 * hay tope porque este detector no sabe que esta acercando.
 *
 * ## Y tambien el ARRASTRE, que sin el el zoom no servia de nada
 *
 * Acercar sin poder moverse **es peor que no acercar**: la mesa crece desde el
 * centro, las cartas de los bordes se salen y no hay forma de ir a buscarlas -
 * lo unico que se puede hacer es deshacer el zoom. Reportado jugando
 * (12-09-2026): *"es totalmente inutil e imposible de controlar porque no me
 * puedo mover para los lados"*.
 *
 * El desplazamiento es **el centro de los dos dedos**, que es el gesto de
 * siempre en cualquier mapa: dos dedos que se separan acercan, dos dedos que
 * se mueven juntos desplazan, y los dos a la vez tambien. Va en el mismo
 * detector y no en otro aparte porque **son el mismo gesto**: separarlos en dos
 * `pointerInput` haria que el primero que consume gane y el otro no vea nada.
 *
 * Un solo dedo sigue sin tocarse, y eso no es negociable: ahi viven tocar,
 * arrastrar una carta y ampliarla (decision 17).
 *
 * ## Y se acerca DONDE ESTAN LOS DEDOS
 *
 * Se pasa tambien el **foco** - el centro de los dos dedos, medido desde el
 * centro del hueco - para que quien lo reciba pueda dejar quieto el punto que
 * hay debajo. Sin eso, acercar siempre tira del centro de la mesa y para mirar
 * tus vidas hay que acercar primero y arrastrar despues; con eso, pellizcas
 * encima de tus vidas y crecen ahi. Es lo que hace cualquier visor de fotos, y
 * es literalmente lo que se pidio: *"que sea como hacer zoom en una foto"*.
 */
@Composable
fun Modifier.pellizcoDeMesa(
    onPellizco: (factor: Float, desplazamiento: Offset, foco: Offset) -> Unit,
): Modifier =
    this.pointerInput(Unit) {
        awaitEachGesture {
            awaitFirstDown(requireUnconsumed = false)
            var distanciaAnterior = 0f
            var centroAnterior = Offset.Unspecified
            while (true) {
                val evento = awaitPointerEvent()
                val presionados = evento.changes.filter { it.pressed }
                if (presionados.isEmpty()) break
                if (presionados.size < 2) {
                    // Un solo dedo: no es un pellizco.  Sin consumir nada, es
                    // igual que si este detector no estuviera puesto.
                    distanciaAnterior = 0f
                    centroAnterior = Offset.Unspecified
                    continue
                }
                val distancia = (presionados[0].position - presionados[1].position).getDistance()
                val centro = (presionados[0].position + presionados[1].position) / 2f

                val factor = if (distanciaAnterior > 0f && distancia > 0f) {
                    distancia / distanciaAnterior
                } else {
                    1f
                }
                val movimiento = if (centroAnterior == Offset.Unspecified) {
                    Offset.Zero
                } else {
                    centro - centroAnterior
                }
                if (factor != 1f || movimiento != Offset.Zero) {
                    // EL FOCO, medido DESDE EL CENTRO del hueco.
                    //
                    // Va desde el centro porque la capa que se escala lo hace
                    // desde su centro: quien recibe esto solo tiene que mantener
                    // quieto el punto que hay debajo de los dedos, y para eso le
                    // hace falta saber a que distancia del centro esta.
                    val foco = centro - Offset(size.width / 2f, size.height / 2f)
                    onPellizco(factor, movimiento, foco)
                }

                distanciaAnterior = distancia
                centroAnterior = centro
                // A partir de aqui SI se consume: dos dedos son un pellizco
                // nuestro, y la fila de cartas de debajo no tiene que
                // interpretarlos como un desplazamiento horizontal.
                presionados.forEach { it.consume() }
            }
        }
    }

/**
 * Un jugador como blanco de un arrastre, y como sitio donde tocar.
 *
 * Tocar a un jugador el motor lo pide en mas sitios de los que parece: a quien
 * atacas, un objetivo que es un jugador, y el "quien empieza" del primer turno.
 */
@Composable
fun Modifier.gestosDeJugador(id: Int, onMantener: () -> Unit, onTocar: () -> Unit): Modifier {
    // Los de AHORA: el detector de abajo vive mientras viva la chapa, y sin esto
    // se quedaba con los del primer pintado (lo que se podia elegir entonces).
    val tocar by rememberUpdatedState(onTocar)
    val mantener by rememberUpdatedState(onMantener)
    DisposableEffect(id) {
        onDispose { Arrastre.olvidarJugador(id) }
    }
    return this
        .onGloballyPositioned {
            Arrastre.registrarJugador(
                id,
                it.boundsInWindow(),
            )
        }
        .pointerInput(id) {
            awaitEachGesture {
                val abajo = awaitFirstDown(requireUnconsumed = false)
                // El toque limpio, o quedarse quieto: mantener pulsado es SOLO
                // para leer y no llega nunca al motor (decision 817).
                var resuelto = false
                val arriba = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                    waitForUpOrCancellation(abajo.id).also { resuelto = true }
                }
                if (arriba != null) tocar() else if (!resuelto) mantener()
            }
        }
}

/**
 * Espera a que el dedo se levante sin haberse ido lejos.
 *
 * Compose trae `waitForUpOrCancellation`, pero solo dentro de su propio
 * `AwaitPointerEventScope`; esta version es la minima que hace falta aqui y
 * evita traerse el detector entero de clicks, que ademas consumiria eventos que
 * la franja de debajo puede necesitar.
 */
private suspend fun androidx.compose.ui.input.pointer.AwaitPointerEventScope.waitForUpOrCancellation(
    id: androidx.compose.ui.input.pointer.PointerId,
): androidx.compose.ui.input.pointer.PointerInputChange? {
    var recorrido = Offset.Zero
    while (true) {
        val evento = awaitPointerEvent()
        val cambio = evento.changes.firstOrNull { it.id == id } ?: return null
        if (evento.changes.count { it.pressed } > 1 || cambio.isConsumed) return null
        if (!cambio.pressed) return cambio
        recorrido += cambio.positionChange()
        if (recorrido.getDistance() > viewConfiguration.touchSlop) return null
    }
}

/**
 * EL FANTASMA: la carta que va pegada al dedo mientras se arrastra.
 *
 * Va en una capa suya, por encima de la mesa, y **no intercepta ni un toque**:
 * el gesto lo sigue atendiendo la carta de origen, que es quien sabe cuando se
 * levanta el dedo.  Si esta capa capturase eventos, el arrastre se cortaria en
 * cuanto el fantasma pasara por debajo del dedo - o sea, siempre.
 *
 * Un poco mas grande y un poco transparente: lo primero dice "esto lo llevas tu
 * ahora", lo segundo deja ver lo que hay debajo, que es justo donde se va a
 * soltar.
 */
@Composable
fun ArrastreOverlay(mesa: TableSnapshot) {
    val carta = Arrastre.carta ?: return
    if (Arrastre.desdeLaMano) LupaDeMano()
    if (mesa.declarandoBloqueadores && mesa.jugadores.any { it.esLocal && it.criaturas.any { c -> c.id == carta.id } }) {
        FlechaDeBloqueoArrastrado(mesa, carta)
        return
    }
    val medida = Arrastre.medida
    if (medida.width <= 0) return

    val densidad = LocalDensity.current
    val ancho = with(densidad) { medida.width.toDp() }
    val alto = with(densidad) { medida.height.toDp() }

    Box(Modifier.fillMaxSize()) {
        Box(
            Modifier
                .offset {
                    // Centrado en el dedo, y subido un poco: con la carta justo
                    // debajo del dedo no se ve donde estas soltando.
                    IntOffset(
                        (Arrastre.dedo.x - medida.width / 2f).toInt(),
                        (Arrastre.dedo.y - medida.height * 0.75f).toInt(),
                    )
                }
                .size(ancho, alto)
                .scale(if (Arrastre.devolviendo) 0.96f else 1.12f)
                .alpha(if (Arrastre.devolviendo) 0.55f else 0.92f)
                .clip(RoundedCornerShape(7.dp))
                .border(
                    2.dp,
                    if (Arrastre.devolviendo) Neo.TextoSuave else Neo.Acento,
                    RoundedCornerShape(7.dp),
                ),
        ) {
            CardFace(carta.carta, Modifier.fillMaxSize(), esquina = 7.dp)
            // SOLTAR AQUI LA DEVUELVE, y hay que decirlo: sin el rotulo, soltar
            // sobre la mano se lee como "no ha pasado nada" y se vuelve a
            // intentar.  Es la otra mitad de no jugarla sin querer.
            if (Arrastre.devolviendo) {
                Box(
                    Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 4.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(Neo.Mesa.copy(alpha = 0.92f))
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                ) {
                    Text(
                        // Corto de verdad: el fantasma mide lo que mide una
                        // carta, y "Vuelve a la mano" se cortaba por la mitad.
                        tr("A LA MANO"),
                        color = Neo.TextoSuave,
                        maxLines = 1,
                        softWrap = false,
                        style = TextStyle(fontSize = 10.sp, fontWeight = FontWeight.SemiBold),
                    )
                }
            }
        }
    }
}

/** Capa sin entrada: el dedo sigue perteneciendo a la criatura de origen. */
@Composable
private fun FlechaDeBloqueoArrastrado(mesa: TableSnapshot, carta: CardOnTable) {
    var origenVentana by remember { mutableStateOf(Offset.Zero) }
    val destino = parejaDeBloqueoArrastrada(mesa, carta.id, Arrastre.blanco)?.first
    val objetivo = mesa.combate.firstOrNull { it.atacante.id == destino }?.atacante
    val desde = Arrastre.rectangulo(carta.id)?.center ?: Arrastre.dedo
    val rect = destino?.let { Arrastre.rectangulo(it) }
    val hasta = rect?.center ?: Arrastre.dedo
    // Dorada como la flecha de bloqueo ya puesta (decision 646).
    val color = if (destino != null) COLOR_BLOQUEO else Neo.TextoSuave
    val flecha = remember { DibujoDeFlecha() }
    Box(Modifier.fillMaxSize().onGloballyPositioned { origenVentana = it.positionInWindow() }) {
        Canvas(Modifier.fillMaxSize()) {
            val a = desde - origenVentana
            val b = hasta - origenVentana
            // La misma flecha que se quedara puesta al soltar (decision 844).
            if ((b - a).getDistance() > 1f) {
                flecha.poner(Rect(a, a), Rect(b, b), false, false, 5.dp.toPx(), color.toArgb(), 1.0)
                drawIntoCanvas { flecha.pintar(it.nativeCanvas, 1f) }
                drawCircle(color, 7.dp.toPx(), a, style = Stroke(2.dp.toPx()))
            }
            rect?.let {
                drawRoundRect(color, it.topLeft - origenVentana, it.size,
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(8.dp.toPx()), style = Stroke(3.dp.toPx()))
            }
        }
        Text(if (objetivo == null) tr("Arrastra hasta una atacante; fuera cancela")
            else "${carta.carta.nombre} -> ${objetivo.carta.nombre}",
            modifier = Modifier.align(Alignment.TopCenter).padding(top = 40.dp)
                .background(Neo.Panel).padding(8.dp), color = color, fontSize = 12.sp)
    }
}

/**
 * LA ESQUINA DE AMPLIAR (decision 182): soltar ahi una carta de la mano la
 * amplia en vez de jugarla.
 *
 * Pedido desde Android, con una maqueta: la vista previa de la mano mide lo
 * que cabe encima del carril, y en un movil apaisado eso deja cartas que no se
 * leen - sobre todo impresiones en otro idioma.  Y la mano no tiene pulsacion
 * larga que ampliar: apoyar el dedo ya es mirarla (decision 114).  Asi que se
 * amplia con el gesto que ya se esta haciendo, arrastrar, y soltando en un
 * sitio que no es la mesa.
 *
 * Solo existe mientras se arrastra una carta de la mano, asi que no tapa nada
 * el resto del tiempo.  La esquina se elige en Ajustes (o se apaga), porque
 * arriba a la derecha estan el menu y la regleta de fases, y a quien sea
 * zurdo le viene mejor la otra.  Abre la ampliacion con toda la mano en serie:
 * deslizando se lee la de al lado.
 *
 * PLEGABLES Y TABLETS (decision 192, pedido en Discord): en una pantalla casi
 * cuadrada sujeta con las dos manos, las esquinas de arriba quedan lejos del
 * pulgar.  Ademas de las esquinas, el CENTRO de un lado (medio circulo, algo
 * mas pequenyo: ahi al lado esta la mesa, y una carta que se suelta para
 * jugarla no puede caer dentro por poco).  Y el aviso se puede quitar sin
 * quitar la zona: siempre (de fabrica, para que se descubra), solo al
 * acercarla, o nunca - y entonces solo se ilumina con la carta ya encima,
 * porque soltar a ciegas sin saber si amplia o juega seria peor.
 */
@Composable
private fun LupaDeMano() {
    val donde = remember { Ajustes.leerInt(Ajustes.LUPA_DE_MANO, LUPA_ARRIBA_DERECHA) }
    val aviso = remember { Ajustes.leerInt(Ajustes.LUPA_AVISO, LUPA_AVISO_SIEMPRE) }
    DisposableEffect(Unit) { onDispose { Arrastre.registrarLupa(null, 0f) } }
    if (donde == LUPA_APAGADA) return
    val derecha = donde == LUPA_ARRIBA_DERECHA || donde == LUPA_CENTRO_DERECHA
    val enMedio = donde == LUPA_CENTRO_IZQUIERDA || donde == LUPA_CENTRO_DERECHA
    val encima = Arrastre.enLaLupa
    val radio = if (enMedio) 120.dp else 150.dp
    val densidad = LocalDensity.current
    // Cuanto se ve el aviso: la zona funciona igual con 0.
    val visible = when (aviso) {
        LUPA_AVISO_NUNCA -> if (encima) 1f else 0f
        LUPA_AVISO_CERCA -> {
            if (encima) 1f else {
                val falta = Arrastre.distanciaALaLupa(Arrastre.dedo)
                val tramo = with(densidad) { 140.dp.toPx() }
                if (falta == null) 0f else (1f - falta / tramo).coerceIn(0f, 1f)
            }
        }
        else -> 1f
    }
    val alineacion = when {
        enMedio && derecha -> Alignment.CenterEnd
        enMedio -> Alignment.CenterStart
        derecha -> Alignment.TopEnd
        else -> Alignment.TopStart
    }
    Box(Modifier.fillMaxSize()) {
        Box(
            Modifier
                .align(alineacion)
                .size(width = radio, height = if (enMedio) radio * 2 else radio)
                .onGloballyPositioned {
                    val b = it.boundsInWindow()
                    Arrastre.registrarLupa(
                        Offset(if (derecha) b.right else b.left, if (enMedio) b.center.y else b.top),
                        b.width,
                    )
                },
        ) {
            if (visible > 0f) Box(Modifier.fillMaxSize().alpha(visible)) {
                Canvas(Modifier.fillMaxSize()) {
                    val centro = Offset(if (derecha) size.width else 0f, if (enMedio) size.height / 2f else 0f)
                    drawCircle(
                        color = (if (encima) Neo.Acento else Neo.Panel).copy(alpha = if (encima) .55f else .88f),
                        radius = size.width,
                        center = centro,
                    )
                    drawCircle(
                        color = if (encima) Neo.Acento else Neo.Aviso,
                        radius = size.width,
                        center = centro,
                        style = Stroke(width = 2.dp.toPx()),
                    )
                }
                Text(
                    tr("Suelta aquí para ampliarla"),
                    color = Neo.Texto,
                    style = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.SemiBold, lineHeight = 16.sp,
                        textAlign = if (derecha) TextAlign.End else TextAlign.Start),
                    modifier = Modifier
                        .align(alineacion)
                        // En el centro de un lado el dedo va a la altura del
                        // centro, y la carta que se arrastra (centrada en el
                        // dedo y subida) tapaba el rotulo.  Por debajo se ve.
                        .offset(y = if (enMedio) 44.dp else 0.dp)
                        .padding(
                            top = if (enMedio) 0.dp else 18.dp,
                            start = if (enMedio) 8.dp else 12.dp,
                            end = if (enMedio) 8.dp else 12.dp,
                        )
                        .size(width = if (enMedio) 96.dp else 110.dp, height = 60.dp),
                )
            }
        }
    }
}

/** Los valores de [Ajustes.LUPA_DE_MANO]: las tres de siempre y el centro de los lados (decision 192). */
internal const val LUPA_APAGADA = 0
internal const val LUPA_ARRIBA_IZQUIERDA = 1
internal const val LUPA_ARRIBA_DERECHA = 2
internal const val LUPA_CENTRO_IZQUIERDA = 3
internal const val LUPA_CENTRO_DERECHA = 4

/** Los valores de [Ajustes.LUPA_AVISO]. */
internal const val LUPA_AVISO_SIEMPRE = 0
internal const val LUPA_AVISO_CERCA = 1
internal const val LUPA_AVISO_NUNCA = 2
