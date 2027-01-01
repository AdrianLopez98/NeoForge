package forge.neo.android.ui

import androidx.compose.ui.draw.rotate
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.calculateTargetValue
import androidx.compose.animation.rememberSplineBasedDecay
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.zIndex
import kotlinx.coroutines.launch
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * LA CARTA, GRANDE.  El equivalente tactil del click derecho del escritorio.
 *
 * La seccion 7.3 del las notas de diseño dice que el click derecho (15 usos alli) se
 * traduce a **pulsacion larga**, y esta es la mitad que mas se usa: leer una
 * carta.  Se cierra tocando en cualquier sitio, que es lo que espera todo el
 * mundo de una pantalla que se ha puesto delante sola.
 *
 * ⚠️ Eso lo decia este comentario y el codigo NO lo hacia: el fondo se tragaba
 * el toque (`clickable {}`) y solo cerraba el boton de arriba a la derecha.
 * Reportado en itch.io el 29-09-2026: *"having to tap all the way up in the
 * top right to close these screens is not ideal"*, sobre todo mirando cartas
 * una tras otra en el editor.  Ahora cierra cualquier toque que no sea de un
 * boton o del panel de texto (que se traga el suyo para poder desplazarlo);
 * deslizar a los lados sigue pasando de carta: un arrastre no cuenta como
 * toque.  Decision 178.
 *
 * ¿Por que un objeto global y no un estado por pantalla?  Porque se puede
 * ampliar una carta desde sitios que no se conocen entre si - la mesa, el
 * dialogo de elegir, la rejilla de mazos - y con un estado por pantalla harian
 * falta tres capas de zoom, tres formas de cerrarlas y tres sitios donde
 * arreglar el mismo fallo.  Es el mismo razonamiento que `MatchHub`.
 *
 * **Y si la carta no tiene foto, aqui SI se ensenya su texto de reglas.**  Sin
 * el, ampliar una carta dibujada seria solo la misma carta mas grande.  El
 * escritorio ya se comio ese fallo con las reliquias de Ascenso: *"clickas en
 * ellas y no tienen descripcion, no sabemos que hacen"*.  Con la foto puesta la
 * ficha desaparece: repetir lo que ya pone en la carta es ruido.
 */
object Zoom {

    var carta by mutableStateOf<CardBrief?>(null)
        private set

    /**
     * LO QUE LLEVA ENCIMA: equipamientos, auras, fortificaciones.
     *
     * Es la mitad que faltaba de la pulsacion larga.  En la version de PC, al
     * pasar el raton por una criatura el panel de detalle dice lo que lleva
     * equipado; aqui, hasta hoy, ampliar una criatura con tres equipos
     * ensenyaba la criatura sola, sin una sola pista de por que es 7/6 cuando
     * en la carta pone 4/4.
     */
    var enganchadas by mutableStateOf<List<CardBrief>>(emptyList())
        private set

    /** Con las que ha mutado, sin la de arriba, que es la que se ve (decision 954). */
    var mutadas by mutableStateOf<List<CardBrief>>(emptyList())
        private set
    private var mutadasDe: ((Int) -> List<CardBrief>)? = null

    /**
     * LO ENGANCHADO QUE EL MOTOR TE ESTA PIDIENDO ELEGIR (decision 338): una
     * entrada por cada una de [enganchadas], con su id si se puede elegir ahora
     * y null si no.
     *
     * Discord (13-10-2026), en Ascenso: *"When I have many enchantments on a
     * creature, some of them aren't visible ... I haven't found a way to select
     * an aura that's not visible using Shepherd's Lantern"*.  En la mesa
     * asoman tres y el resto es un "+N" que no se puede tocar, asi que la
     * cuarta aura no tenia por donde elegirse.  Aqui salen todas.
     */
    var elegiblesEncima by mutableStateOf<List<Int?>>(emptyList())
        private set
    private var elegiblesDe: ((Int) -> List<Int?>)? = null

    /**
     * COMO ESTA AHORA MISMO: su fuerza y resistencia de verdad, sus
     * contadores, si esta girada, si ataca.
     *
     * Va como texto ya montado y no como campos porque esto lo lee una
     * pantalla que tambien amplia cartas **fuera** de una partida - la rejilla
     * de mazos, el editor - donde nada de eso existe.  Vacio ahi, y vacio no se
     * pinta.
     */
    var estado by mutableStateOf("")

    /** Los contadores de la carta con lo que hace cada uno (decision 704). */
    var contadores by mutableStateOf<List<Contador>>(emptyList())
    private var contadoresDe: ((Int) -> List<Contador>)? = null
        private set

    /**
     * UN BOTON DE QUIEN LA HA AMPLIADO, o null.
     *
     * Existe por el editor de mazos: ahi la pulsacion larga es tambien el sitio
     * donde se decide con que ARTE va la carta, igual que el menu de carta del
     * escritorio (`DeckBuilderScreen.printingAction`).  Va como texto + accion
     * y no como "modo editor" para que el zoom siga sin saber que es un mazo.
     * Pulsarlo cierra la ampliacion antes de ejecutarla.
     */
    var accion by mutableStateOf<Pair<String, () -> Unit>?>(null)
        private set

    /**
     * LA LISTA POR LA QUE SE PASA DESLIZANDO, si la ampliacion vino de una.
     *
     * Pedido desde itch.io (27-09-2026): *"swipe to change card in deck part
     * of ascent and deck building, just like classic Forge and PC NeoForge"*.
     * En el PC la rueda del raton pasa por todos los resultados; aqui es el
     * dedo a los lados, y dos flechas para quien no lo sepa.  Vacia = una
     * carta suelta, sin nada que pasar.
     *
     * ⚠️ **Toda carta que se amplia desde una LISTA va en serie** (decision
     * 315).  El PC lo hace solo - busca las cartas vecinas en el arbol de la
     * pantalla -, aqui lo decide cada sitio que amplia, y la mitad se habian
     * quedado en [mostrar]: el sellado, el draft, el sobre abierto, la tienda y
     * la venta de la Quest, Ascenso, la mesa.  Reportado en Discord
     * (11-10-2026): *"this feature actually is available when viewing enlarged
     * cards in the deckbuilder in Quest mode. So this seems a bit
     * inconsistent"*.  Una lista nueva con [mostrar] es ese fallo otra vez.
     */
    var serie by mutableStateOf<List<CardBrief>>(emptyList())
        private set

    /** Donde estamos dentro de [serie]. */
    var indice by mutableStateOf(0)
        private set

    /** El boton de [accion] para cada carta de la serie (el "Cambiar arte" del editor). */
    private var accionDe: ((Int) -> Pair<String, () -> Unit>?)? = null

    /** Lo que lleva encima y como esta cada carta de la serie: la mesa (decision 315). */
    private var encimaDe: ((Int) -> List<CardBrief>)? = null
    private var estadoDe: ((Int) -> String)? = null

    /**
     * UN INTERRUPTOR que no cierra la ampliacion (decision 367): el autovender
     * de la Aventura.  Discord, 15-10-2026: *"it turns off the carousel to
     * display a tool tip message ... maybe just highlight the auto sell button
     * to show that it is toggled"*.  Lo pide quien abre la serie con
     * [conInterruptor] para cada carta, y llega cuando llega
     * ([ponerInterruptor]): el estado lo sabe el motor.
     */
    class Interruptor(val texto: String, val activo: Boolean, val habilitado: Boolean, val pulsar: () -> Unit)

    var interruptor by mutableStateOf<Interruptor?>(null)
        private set
    private var interruptorDe: ((Int) -> Unit)? = null

    /** Para cada carta de la serie, [pedir] (n) acaba llamando a [ponerInterruptor] (n, ...). */
    fun conInterruptor(pedir: (Int) -> Unit) {
        interruptorDe = pedir
        interruptor = null
        pedir(indice)
    }

    /**
     * INTERRUPTORES QUE SE SABEN AL MOMENTO, para cada carta de la serie
     * (decision 441): marcar un comandante como favorito y elegirlo, sin
     * cerrar el carrusel ni perder por donde ibas.  Discord, 20-10-2026:
     * *"favorite interesting looking ones without leaving the carousel or
     * losing my place"*.  Tras pulsar uno, [refrescarInterruptores].
     */
    var interruptores by mutableStateOf<List<Interruptor>>(emptyList())
        private set
    private var interruptoresDe: ((Int) -> List<Interruptor>)? = null

    fun conInterruptores(para: (Int) -> List<Interruptor>) {
        interruptoresDe = para
        interruptores = runCatching { para(indice) }.getOrDefault(emptyList())
    }

    fun refrescarInterruptores() {
        interruptores = runCatching { interruptoresDe?.invoke(indice) }.getOrNull().orEmpty()
    }

    /** Lo pone solo si sigue siendo la carta [n] la que se ve (se pudo pasar mientras tanto). */
    fun ponerInterruptor(n: Int, i: Interruptor?) {
        if (carta != null && n == indice) interruptor = i
    }

    /** Vuelve a pedir el de la carta que se ve: despues de pulsarlo. */
    fun refrescarInterruptor() {
        interruptorDe?.invoke(indice)
    }

    /**
     * CUANTAS COPIAS hay de cada carta de la serie (decision 368, Discord: *"any
     * time we have multiples of a card, they should still be represented"*): el
     * editor de mazos pasa una por carta, y la ampliada lleva "×N" encima.  En
     * la partida no hace falta: alli la serie ya lleva cada copia.
     */
    private var cantidadDe: ((Int) -> Int)? = null

    /** La de la carta que se ve; 0 o 1, no se dice. */
    var cantidad by mutableStateOf(0)
        private set

    /** La de la carta [i] de la serie (las vecinas del carrusel tambien la llevan). */
    fun cantidadEn(i: Int): Int = runCatching { cantidadDe?.invoke(i) }.getOrNull() ?: 0

    /** Pone las copias, para la carta que se ve y las de al lado. */
    fun conCantidad(para: (Int) -> Int) {
        cantidadDe = para
        cantidad = cantidadEn(indice)
    }

    /**
     * EL "-" Y EL "+" DE LA CARTA QUE SE VE (decision 619, Discord: *"While
     * deckbuilding in draft/sealed, could there be a +/- button ... Right now
     * I have to read, close, add, tap another card, repeat"*).  No cierran la
     * ampliacion: se lee, se anyade, se desliza a la siguiente.  null en un
     * boton = no se puede (no queda / no cabe).  Ver [conMasMenos].
     */
    class MasMenos(val menos: (() -> Unit)?, val mas: (() -> Unit)?)

    var masMenos by mutableStateOf<MasMenos?>(null)
        private set
    private var masMenosDe: ((Int) -> MasMenos?)? = null

    /** Pone el "-" y el "+" para la carta [i] de la serie (y las de al lado al deslizar). */
    fun conMasMenos(para: (Int) -> MasMenos?) {
        masMenosDe = para
        masMenos = runCatching { para(indice) }.getOrNull()
    }

    /**
     * Vuelve a leer las copias y el "-"/"+" de la carta que se ve: lo llama la
     * lista cuando cambia (al anyadir o quitar, el editor rehace sus filas).
     */
    fun refrescarCantidad() {
        if (carta == null) return
        masMenos = runCatching { masMenosDe?.invoke(indice) }.getOrNull()
        cantidad = cantidadEn(indice)
    }

    /**
     * TOCAR EL ARTISTA (decision 958): solo quien puede ensenyar sus cartas, la
     * enciclopedia.  En una partida el nombre se lee y ya: tocarlo sacaria de
     * la mesa.  Cierra la ampliacion antes.
     */
    var alTocarArtista by mutableStateOf<((String) -> Unit)?>(null)
        private set

    fun conArtista(hacer: (String) -> Unit) {
        alTocarArtista = hacer
    }

    /** Mas botones, al lado de [accion]: el foil y el banquillo del editor (decisiones 246 y 249). */
    var accionesExtra by mutableStateOf<List<Pair<String, () -> Unit>>>(emptyList())
        private set
    private var accionExtraDe: ((Int) -> List<Pair<String, () -> Unit>>)? = null

    /**
     * Si merece la pena ampliarla.  Una carta sin nombre es una boca abajo:
     * ampliarla no ensenya nada... salvo que sea TUYA, y entonces trae su cara
     * de verdad para darle la vuelta (decision 739: un manifestado propio no
     * habia forma de saber que era).  Esa cara solo llega si el motor te deja
     * mirarla (`AndroidMatchUI.breve`).
     */
    fun ampliable(c: CardBrief?): Boolean =
        c != null && (c.nombre.isNotBlank() || c.imageKeyOtraCara.isNotBlank() || c.otraCara.isNotBlank())

    /** Una carta sin nombre es una boca abajo: ampliarla no ensenya nada (ver [ampliable]). */
    fun mostrar(
        c: CardBrief?,
        conEncima: List<CardBrief> = emptyList(),
        comoEsta: String = "",
        conAccion: Pair<String, () -> Unit>? = null,
        elegibles: List<Int?> = emptyList(),
        conContadores: List<Contador> = emptyList(),
        conMutadas: List<CardBrief> = emptyList(),
    ) {
        if (!ampliable(c)) return
        forge.neo.android.engine.Tutorial.gesto(forge.neo.tutorial.Gesture.ZOOM_CARD)
        carta = c
        enganchadas = conEncima
        mutadas = conMutadas
        mutadasDe = null
        elegiblesEncima = elegibles
        elegiblesDe = null
        estado = comoEsta
        contadores = conContadores
        contadoresDe = null
        accion = conAccion
        accionesExtra = emptyList()
        accionExtraDe = null
        interruptor = null
        alTocarArtista = null
        interruptorDe = null
        interruptores = emptyList()
        interruptoresDe = null
        cantidadDe = null
        cantidad = 0
        masMenosDe = null
        masMenos = null
        serie = emptyList()
        indice = 0
        accionDe = null
        encimaDe = null
        estadoDe = null
    }

    /** Pone el segundo boton, para la carta [en] de la serie y las de al lado. */
    fun conExtra(extraPara: (Int) -> List<Pair<String, () -> Unit>>) {
        accionExtraDe = extraPara
        accionesExtra = seguro("extra") { extraPara(indice) }.orEmpty()
    }

    /**
     * Amplia la carta [en] de [lista], y deja pasar a las de al lado.
     *
     * @param accionPara el boton de cada carta, si lo lleva.
     */
    fun mostrarEnSerie(
        lista: List<CardBrief>,
        en: Int,
        accionPara: ((Int) -> Pair<String, () -> Unit>?)? = null,
    ) {
        val c = lista.getOrNull(en) ?: return
        if (!ampliable(c)) return
        forge.neo.android.engine.Tutorial.gesto(forge.neo.tutorial.Gesture.ZOOM_CARD)
        carta = c
        enganchadas = emptyList()
        mutadas = emptyList()
        mutadasDe = null
        elegiblesEncima = emptyList()
        elegiblesDe = null
        estado = ""
        serie = if (lista.size > 1) lista.toList() else emptyList()
        indice = en
        accionDe = accionPara
        accion = seguro("accion") { accionPara?.invoke(en) }
        interruptor = null
        alTocarArtista = null
        interruptorDe = null
        interruptores = emptyList()
        interruptoresDe = null
        cantidadDe = null
        cantidad = 0
        masMenosDe = null
        masMenos = null
        encimaDe = null
        estadoDe = null
    }

    /**
     * Como [mostrarEnSerie], pero dejando fuera las boca abajo (sin nombre):
     * en una zona de la partida o en la pila puede haberlas, y pasar a una
     * seria ensenyar un dorso.  [en] cuenta en [lista], con ellas.
     */
    fun mostrarEnSerieSinOcultas(lista: List<CardBrief>, en: Int) {
        val c = lista.getOrNull(en) ?: return
        if (!ampliable(c)) return
        mostrarEnSerie(lista.filter { ampliable(it) }, lista.take(en).count { ampliable(it) })
    }

    /**
     * Una carta de la mesa con las de su campo: cada una con lo que lleva
     * encima y como esta, igual que si se ampliara sola (decision 315).
     */
    fun mostrarEnSerieDeMesa(
        lista: List<CardBrief>,
        en: Int,
        encimaPara: (Int) -> List<CardBrief>,
        estadoPara: (Int) -> String,
        elegiblesPara: ((Int) -> List<Int?>)? = null,
        contadoresPara: ((Int) -> List<Contador>)? = null,
        mutadasPara: ((Int) -> List<CardBrief>)? = null,
    ) {
        val c = lista.getOrNull(en) ?: return
        if (!ampliable(c)) return
        mostrarEnSerie(lista, en)
        encimaDe = encimaPara
        estadoDe = estadoPara
        elegiblesDe = elegiblesPara
        enganchadas = encimaPara(en)
        elegiblesEncima = elegiblesPara?.invoke(en).orEmpty()
        estado = estadoPara(en)
        contadoresDe = contadoresPara
        contadores = contadoresPara?.invoke(en).orEmpty()
        mutadasDe = mutadasPara
        mutadas = mutadasPara?.invoke(en).orEmpty()
    }

    /**
     * A la anterior (-1) o la siguiente (+1), o [delta] cartas de golpe (el
     * carrusel arrastrado lejos, decision 441).  En los extremos no da la vuelta.
     */
    fun pasar(delta: Int) {
        val nuevo = indice + delta
        val c = serie.getOrNull(nuevo) ?: return
        indice = nuevo
        carta = c
        // CADA UNO CON SU RED (decision 777): los pone quien abrio la serie, y
        // se llaman aqui, en el hilo principal, desde el gesto de deslizar.  Uno
        // que reviente (el editor buscaba la fila por posicion en una lista que
        // habia cambiado) CERRABA LA APLICACION ENTERA; ahora deja ese boton sin
        // poner y el fallo en el registro.
        accion = seguro("accion") { accionDe?.invoke(nuevo) }
        accionesExtra = seguro("extra") { accionExtraDe?.invoke(nuevo) }.orEmpty()
        interruptor = null
        seguro("interruptor") { interruptorDe?.invoke(nuevo) }
        interruptores = seguro("interruptores") { interruptoresDe?.invoke(nuevo) }.orEmpty()
        enganchadas = seguro("encima") { encimaDe?.invoke(nuevo) }.orEmpty()
        elegiblesEncima = seguro("elegibles") { elegiblesDe?.invoke(nuevo) }.orEmpty()
        estado = seguro("estado") { estadoDe?.invoke(nuevo) }.orEmpty()
        contadores = seguro("contadores") { contadoresDe?.invoke(nuevo) }.orEmpty()
        mutadas = seguro("mutadas") { mutadasDe?.invoke(nuevo) }.orEmpty()
        cantidad = cantidadEn(nuevo)
        masMenos = seguro("masMenos") { masMenosDe?.invoke(nuevo) }
    }

    /** Lo de [pasar]: si revienta, null y una linea en el registro, no un cierre. */
    private inline fun <T> seguro(que: String, hacer: () -> T?): T? = try {
        hacer()
    } catch (e: Exception) {
        android.util.Log.w("NeoZoom", "la ampliada no ha podido poner '" + que + "' (carta " + indice + ")", e)
        null
    }

    /**
     * LA CARTA QUE SE VEIA AL CERRAR una ampliacion en serie (decision 361,
     * Discord: *"the inventory should be scrolled to the location of the last
     * enlarged card. Highlight helps as well"*).  Al pasar de carta deslizando
     * se acaba lejos de donde se toco; la lista se coloca en esta y la resalta
     * ([SeguirLaAmpliacion]).  [cierres] es lo que lo dispara.
     */
    var cierres by mutableStateOf(0)
        private set
    var serieAlCerrar: List<CardBrief> = emptyList()
        private set
    var indiceAlCerrar = -1
        private set

    /**
     * Cuando se cerro la ultima ampliacion (ms).  Lo mira "tocar la mesa vacia
     * pulsa el boton principal" (decision 742): el toque largo que ABRE una
     * ampliacion, o el que la cierra, no es un toque en la mesa vacia.
     */
    @Volatile
    var cerradaEn = 0L
        private set

    fun cerrar() {
        if (carta != null) cerradaEn = System.currentTimeMillis()
        if (serie.size > 1 && carta != null) {
            serieAlCerrar = serie
            indiceAlCerrar = indice
            cierres++
        }
        carta = null
        enganchadas = emptyList()
        mutadas = emptyList()
        mutadasDe = null
        elegiblesEncima = emptyList()
        elegiblesDe = null
        estado = ""
        accion = null
        accionesExtra = emptyList()
        accionExtraDe = null
        interruptor = null
        alTocarArtista = null
        interruptorDe = null
        interruptores = emptyList()
        interruptoresDe = null
        cantidadDe = null
        cantidad = 0
        masMenosDe = null
        masMenos = null
        serie = emptyList()
        indice = 0
        accionDe = null
        encimaDe = null
        estadoDe = null
    }
}

@Composable
fun CardZoomOverlay() {
    val carta = Zoom.carta ?: return
    ParaLaPartidaMientrasSeVe()
    // FUERA EL TECLADO Y EL CURSOR (decision 716, Discord 24-11-2026: "the blue
    // text dot thingy stays on the screen when looking at cards").  Tocar una
    // carta del catalogo con el buscador escrito no le quita el foco (la fila
    // se traga el toque, y NeoTheme solo lo quita con toques sin consumir), y
    // el tirador del cursor va en su propia ventana, por encima de todo: se
    // quedaba flotando sobre la carta ampliada.
    val foco = androidx.compose.ui.platform.LocalFocusManager.current
    LaunchedEffect(Unit) { foco.clearFocus() }
    val enSerie = Zoom.serie.size > 1
    // Lo que tiene que moverse el dedo para contar como "pasar": un toque que
    // tiembla no puede cambiar de carta.
    val umbral = with(LocalDensity.current) { 56.dp.toPx() }
    // DE QUE CARA SE ESTA MIRANDO (decision 216).  Vuelve a la de delante al
    // pasar a otra carta.
    // Una carta TUYA boca abajo (sin nombre, pero con su cara de verdad: decision
    // 739) empieza ya dada la vuelta: lo que se quiere saber es que carta es, y
    // el dorso no lo dice.
    val otra = carta.imageKeyOtraCara
    var delReves by remember(carta) { mutableStateOf(carta.nombre.isBlank() && otra.isNotBlank()) }
    // EL CARRUSEL (decision 341).  [verTexto] cambia a la vista de siempre, con
    // el panel; [completa] es la carta a toda la pantalla (mantener pulsado).
    // [arrastre] es lo que lleva movido el dedo, en px: las cartas lo siguen y
    // al soltar se van solas a su sitio.  [paso] lo mide el carrusel.
    val carrusel = Ajustes.leerBool(Ajustes.ZOOM_CARRUSEL, true)
    // El modo de la ultima vez (decision 361).
    var verTexto by remember { mutableStateOf(Ajustes.leerBool(Ajustes.ZOOM_VER_TEXTO, false)) }
    fun cambiarModo() {
        verTexto = !verTexto
        Ajustes.escribirBool(Ajustes.ZOOM_VER_TEXTO, verTexto)
    }
    // A toda la pantalla, como se dejo la ultima vez (decision 437).
    var completa by remember { mutableStateOf(Ajustes.leerBool(Ajustes.ZOOM_COMPLETA, false)) }
    fun ponerCompleta(si: Boolean) {
        completa = si
        Ajustes.escribirBool(Ajustes.ZOOM_COMPLETA, si)
    }
    val arrastre = remember { Animatable(0f) }
    val paso = remember { floatArrayOf(0f) }
    val corrutinas = rememberCoroutineScope()
    // LAS FICHAS QUE CREA Y LA IMAGEN PROPIA (decision 468, Discord 23-10-2026),
    // lo mismo que el escritorio (CardTokens y OwnImage, del jar).  Las fichas,
    // solo fuera de una partida: la enciclopedia, el editor.  Se calculan
    // fuera del hilo de la pantalla: leer el guion y mirar el disco.
    val clavePropia = carta.imageKey
    var fichas by remember(clavePropia) { mutableStateOf<List<CardBrief>>(emptyList()) }
    // Y su spellbook, si es de Arena (Discord, 11-11-2026).
    var spellbook by remember(clavePropia) { mutableStateOf<List<CardBrief>>(emptyList()) }
    // LA IMAGEN PROPIA ES DE LA CARA QUE SE VE (decision 747; Discord,
    // 28-11-2026: *"how do i change the picture for Etching of Kumano?"*, la
    // cara de atras de una Alchemy sin imagen).  Dada la vuelta, el boton es
    // para la otra cara: OwnImage ya sabe donde va una cara trasera.
    val claveCara = if (delReves && otra.isNotBlank()) otra else clavePropia
    var sinImagen by remember(claveCara) { mutableStateOf(false) }
    var propia by remember(claveCara) { mutableStateOf<Boolean?>(null) }
    // FUERA DE UNA PARTIDA, PARA CUALQUIER CARTA (decision 502, Discord
    // 25-10-2026: "Use my own image" en el editor de mazos), tenga o no la
    // suya; y si ya es tuya, la vuelta a la original.
    val fueraDePartida = !forge.neo.android.engine.MatchHub.hayPartida
    var esPropia by remember(claveCara) { mutableStateOf(false) }
    androidx.compose.runtime.LaunchedEffect(clavePropia) {
        val hecho = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            val f = if (forge.neo.android.engine.MatchHub.hayPartida) emptyList()
                else forge.neo.android.engine.DeckLoader.fichasQueCrea(clavePropia)
            spellbook = if (forge.neo.android.engine.MatchHub.hayPartida) emptyList()
                else forge.neo.android.engine.DeckLoader.spellbookDe(clavePropia)
            f
        }
        fichas = hecho
    }
    // EL HUECO DE "IT WILL BE SAVED AS..." NO BOTA (Discord, 29-11-2026, con
    // video en la zona de mando de Rogue: "they also make the screen bounce
    // when scrolling").  Sale solo en las cartas sin imagen, y en una ocupa una
    // linea y en otra dos: al pasar de carta todo subia y bajaba.  En una serie
    // se mira UNA vez, al abrirla, si alguna la necesita, y entonces el hueco
    // es de dos lineas en todas.
    var reservaSerie by remember(Zoom.serie) { mutableStateOf(false) }
    androidx.compose.runtime.LaunchedEffect(Zoom.serie) {
        val claves = if (Zoom.serie.size > 1) Zoom.serie.map { it.imageKey } else emptyList()
        reservaSerie = claves.isNotEmpty() && kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            claves.any { k ->
                k.isNotBlank() && runCatching {
                    forge.neo.card.OwnImage.shownPath(k) != null &&
                        !forge.neo.android.engine.CardImages.hayImagenEnDisco(k)
                }.getOrDefault(false)
            }
        }
    }
    androidx.compose.runtime.LaunchedEffect(claveCara) {
        sinImagen = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            esPropia = claveCara.isNotBlank() && runCatching { forge.neo.card.OwnImage.isOwn(claveCara) }.getOrDefault(false)
            claveCara.isNotBlank() && forge.neo.card.OwnImage.shownPath(claveCara) != null &&
                !forge.neo.android.engine.CardImages.hayImagenEnDisco(claveCara)
        }
    }
    val contexto = androidx.compose.ui.platform.LocalContext.current
    // ⚠️ SOLO SI HAY QUIEN LO ATIENDA (Discord, 24-10-2026: la Aventura se
    // cerraba al ampliar cualquier carta en combate).  AventuraActivity es la
    // de libGDX, no un ComponentActivity: no da LocalActivityResultRegistryOwner
    // y pedir el selector ahi REVIENTA el proceso.  Sin el, el boton no sale.
    val hayRegistro = androidx.activity.compose.LocalActivityResultRegistryOwner.current != null
    val elegirImagen = if (!hayRegistro) null else androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            val ext = if (contexto.contentResolver.getType(uri)?.contains("png") == true) ".png" else ".jpg"
            corrutinas.launch {
                val ok = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    runCatching {
                        contexto.contentResolver.openInputStream(uri)?.use {
                            forge.neo.android.engine.CardImages.usarImagenPropia(claveCara, it, ext)
                        } == true
                    }.getOrDefault(false)
                }
                propia = ok
                if (ok) {
                    sinImagen = false
                    esPropia = true
                }
            }
        }
    }
    val enCarrusel = carrusel && !verTexto && !carta.apaisada
    // Pellizcar acerca (decision 940); otra carta u otra vista, al tamano de siempre.
    val lupa = remember { LupaDeCarta() }
    LaunchedEffect(carta, verTexto, completa, delReves) { lupa.quitar() }
    // El gesto se monta una vez (`pointerInput(Unit)`): lee el modo de ahora.
    val enCarruselAhora = rememberUpdatedState(enCarrusel)
    val frenada = rememberSplineBasedDecay<Float>()
    Box(Modifier.fillMaxSize().background(Neo.Mesa.copy(alpha = 0.96f))
        .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {
            if (Ajustes.leerBool(Ajustes.ZOOM_TAP_CLOSES, true)) Zoom.cerrar()
        }
        // DESLIZAR A LOS LADOS PASA DE CARTA.  Solo el eje horizontal: el
        // panel del texto se desplaza en vertical y los dos gestos no se
        // pisan.  Se decide al levantar el dedo, con lo recorrido.
        .then(
            if (enSerie) {
                Modifier.pointerInput(Unit) {
                    var recorrido = 0f
                    val velocidad = VelocityTracker()
                    detectHorizontalDragGestures(
                        onDragStart = {
                            recorrido = 0f
                            velocidad.resetTracking()
                        },
                        onDragEnd = {
                            // CUANTAS CARTAS (decision 441, Discord: *"allow us
                            // to freely scroll as far as we want to. Right now,
                            // if you try to scroll further than one card you're
                            // forced back to the next card"*).  En el carrusel,
                            // las que haya recorrido el dedo: la que quede mas
                            // cerca del centro.  Un deslizamiento corto sigue
                            // pasando UNA, como siempre; solo cambia el que
                            // arrastra lejos, que antes volvia a la siguiente.
                            // Con la inercia (Ajustes, apagada de fabrica) un
                            // deslizamiento rapido sigue de largo y se frena.
                            var cuantas = 0
                            if (enCarruselAhora.value && paso[0] > 0f) {
                                var hasta = arrastre.value
                                if (Ajustes.leerBool(Ajustes.ZOOM_INERCIA, false)) {
                                    hasta = frenada.calculateTargetValue(hasta, velocidad.calculateVelocity().x)
                                }
                                cuantas = kotlin.math.round(-hasta / paso[0]).toInt()
                            }
                            if (cuantas == 0) {
                                if (recorrido <= -umbral) cuantas = 1
                                else if (recorrido >= umbral) cuantas = -1
                            }
                            val antes = Zoom.indice
                            val destino = (antes + cuantas).coerceIn(0, (Zoom.serie.size - 1).coerceAtLeast(0))
                            if (destino != antes) Zoom.pasar(destino - antes)
                            // En el carrusel la carta nueva empieza donde la
                            // dejo el dedo y se desliza al centro; pasando por
                            // las de en medio, que tambien se pintan.
                            val movidas = Zoom.indice - antes
                            corrutinas.launch {
                                arrastre.snapTo(arrastre.value + movidas * paso[0])
                                val lejos = kotlin.math.abs(movidas)
                                arrastre.animateTo(0f,
                                    if (lejos <= 1) tween(220)
                                    else tween((220 + 70 * lejos).coerceAtMost(900), easing = LinearOutSlowInEasing))
                            }
                        },
                        onHorizontalDrag = { cambio, dx ->
                            cambio.consume()
                            velocidad.addPosition(cambio.uptimeMillis, cambio.position)
                            recorrido += dx
                            corrutinas.launch { arrastre.snapTo(arrastre.value + dx) }
                        },
                    )
                }
            } else {
                Modifier
            }
        )
        // DESLIZAR HACIA ABAJO CAMBIA ENTRE CARRUSEL Y TEXTO (decision 361,
        // Discord: *"swipe down to see text ... Then swipe down again to go back
        // to art. This would be same as Forge"*).  El boton se queda.  Lo que
        // ya mueve el panel del texto al desplazarse lo consume, asi que leer
        // hacia abajo no cambia de modo: solo un deslizamiento que empieza fuera.
        .then(
            if (carrusel && !carta.apaisada) {
                Modifier.pointerInput(Unit) {
                    var recorrido = 0f
                    detectVerticalDragGestures(
                        onDragStart = { recorrido = 0f },
                        onDragEnd = {
                            if (recorrido >= umbral * 1.5f) {
                                cambiarModo()
                                ponerCompleta(false)
                            }
                        },
                        onVerticalDrag = { cambio, dy ->
                            cambio.consume()
                            recorrido += dy
                        },
                    )
                }
            } else {
                Modifier
            }
        )
        .windowInsetsPadding(WindowInsets.safeDrawing)) {
        Column(Modifier.fillMaxSize().padding(12.dp)) {
            // En vertical (decision 281) la fila salta y el titulo se va: las
            // flechas siguen quietas a la izquierda, y los botones que no caben
            // bajan a otra linea en vez de estrujarse.
            val estrecha = LocalPantallaEstrecha.current
            // A toda la pantalla (mantener pulsada, decision 341) la fila de
            // arriba tambien se va: en horizontal es lo que le quita alto.
            if (!(enCarrusel && completa)) Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                if (!estrecha) Text(tr("Detalle de carta"), color = Neo.TextoSuave,
                    style = MaterialTheme.typography.titleMedium)
                // LAS FLECHAS NO SE MUEVEN (decision 256, Discord: *"the arrow
                // with number ui on top that let us change card kept change
                // position, made spamming becomes annoying"*).  Iban a la
                // derecha, detras del titulo estirado, y los botones de su
                // derecha cambian de carta a carta ("Marcar como foil" / "Quitar
                // el foil", "Dar la vuelta" solo en las de dos caras): las
                // flechas saltaban de sitio bajo el dedo.  Ahora van pegadas al
                // titulo, que no cambia, y el contador tiene ancho fijo (el del
                // total con sus cifras) en monoespaciada.
                if (enSerie) {
                    if (!estrecha) Spacer(Modifier.width(16.dp))
                    BotonPlano("\u2039", habilitado = Zoom.indice > 0) { Zoom.pasar(-1) }
                    val cifras = Zoom.serie.size.toString().length
                    Text(
                        (Zoom.indice + 1).toString() + " / " + Zoom.serie.size,
                        color = Neo.TextoSuave,
                        style = TextStyle(
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
                        ),
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                        maxLines = 1,
                        modifier = Modifier.padding(horizontal = 6.dp).width(((cifras * 2 + 3) * 9).dp),
                    )
                    BotonPlano("\u203a", habilitado = Zoom.indice < Zoom.serie.lastIndex) { Zoom.pasar(+1) }
                }
                Spacer(Modifier.width(12.dp))
                // LOS BOTONES, CON DESPLAZAMIENTO LATERAL (decision 513, Ana
                // 26-10-2026: "siento que los pierdo", y en una pantalla
                // cuadrada se salian por la derecha).  Antes saltaban de linea
                // solo en vertical; en horizontal se cortaban.  Ahora el titulo
                // y las flechas se quedan quietos, los botones se deslizan, y
                // "Cerrar" va fuera, siempre a la vista.  Un degradado dice que
                // hay mas por ese lado.
                val desplazamiento = rememberScrollState()
                Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) {
                Row(Modifier.horizontalScroll(desplazamiento), verticalAlignment = Alignment.CenterVertically) {
                // "-" y "+" primero: es lo que se usa carta a carta (decision 619).
                Zoom.masMenos?.let { mm ->
                    BotonPlano("−", habilitado = mm.menos != null) { mm.menos?.invoke() }
                    Spacer(Modifier.width(6.dp))
                    BotonPlano("+", habilitado = mm.mas != null) { mm.mas?.invoke() }
                    Spacer(Modifier.width(12.dp))
                }
                Zoom.accion?.let { (texto, hacer) ->
                    BotonPlano(texto) {
                        Zoom.cerrar()
                        hacer()
                    }
                    Spacer(Modifier.width(8.dp))
                }
                Zoom.interruptor?.let { i ->
                    BotonPlano(i.texto, habilitado = i.habilitado || i.activo, resaltado = i.activo) { i.pulsar() }
                    Spacer(Modifier.width(8.dp))
                }
                Zoom.interruptores.forEach { i ->
                    BotonPlano(i.texto, habilitado = i.habilitado || i.activo, resaltado = i.activo) {
                        i.pulsar()
                        Zoom.refrescarInterruptores()
                    }
                    Spacer(Modifier.width(8.dp))
                }
                Zoom.accionesExtra.forEach { (texto, hacer) ->
                    BotonPlano(texto) {
                        Zoom.cerrar()
                        hacer()
                    }
                    Spacer(Modifier.width(8.dp))
                }
                if (fichas.isNotEmpty()) {
                    BotonPlano(forge.neo.NeoText.get(if (fichas.any { it.imageKey.startsWith("t:") && it.tipo.isBlank() }) "zoom.tokensAndEmblems" else "zoom.tokens") + " (" + fichas.size + ")") {
                        Zoom.mostrarEnSerie(fichas, 0)
                    }
                    Spacer(Modifier.width(8.dp))
                }
                if (spellbook.isNotEmpty()) {
                    BotonPlano(forge.neo.NeoText.get("zoom.spellbook") + " (" + spellbook.size + ")") {
                        Zoom.mostrarEnSerie(spellbook, 0)
                    }
                    Spacer(Modifier.width(8.dp))
                }
                // A una creada por ti la foto se le pone en «Crear cartas» (decision 917).
                val creada = remember(claveCara) { forge.neo.custom.CustomCards.byImageKey(claveCara) != null }
                val puedePropia = !creada && claveCara.isNotBlank() && forge.neo.card.OwnImage.shownPath(claveCara) != null
                if (((sinImagen && !creada) || (fueraDePartida && puedePropia)) && elegirImagen != null) {
                    BotonPlano(forge.neo.NeoText.get("zoom.ownImage")) {
                        elegirImagen.launch(arrayOf("image/jpeg", "image/png"))
                    }
                    Spacer(Modifier.width(8.dp))
                }
                if (esPropia) {
                    BotonPlano(forge.neo.NeoText.get("deck.ownImage.restore")) {
                        corrutinas.launch {
                            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                                runCatching { forge.neo.android.engine.CardImages.volverALaOriginal(claveCara) }
                            }
                            esPropia = false
                            propia = null
                        }
                    }
                    Spacer(Modifier.width(8.dp))
                }
                if (otra.isNotBlank()) {
                    BotonPlano(tr("Dar la vuelta")) { delReves = !delReves }
                    Spacer(Modifier.width(8.dp))
                }
                if (carrusel && !carta.apaisada) {
                    BotonPlano(if (verTexto) tr("Carrusel") else tr("Texto")) {
                        cambiarModo()
                        ponerCompleta(false)
                    }
                    Spacer(Modifier.width(8.dp))
                }
                }
                // LOS DEGRADADOS NO DAN ALTO (Discord, 29-11-2026, con video:
                // las cartas con "Tokens it creates" botaban al pasar).  Median
                // 44 dp, mas que los botones: cuando la fila no cabia y salia el
                // degradado, la fila crecia y todo lo de debajo bajaba un poco.
                // Ahora toman el alto de la fila, sin cambiarlo.
                Box(Modifier.matchParentSize()) {
                if (desplazamiento.value > 0) {
                    Box(
                        Modifier.align(Alignment.CenterStart).width(28.dp).fillMaxHeight().background(
                            androidx.compose.ui.graphics.Brush.horizontalGradient(
                                listOf(Neo.Mesa, Neo.Mesa.copy(alpha = 0f)),
                            ),
                        ),
                    )
                }
                if (desplazamiento.value < desplazamiento.maxValue) {
                    Box(
                        Modifier.align(Alignment.CenterEnd).width(28.dp).fillMaxHeight().background(
                            androidx.compose.ui.graphics.Brush.horizontalGradient(
                                listOf(Neo.Mesa.copy(alpha = 0f), Neo.Mesa),
                            ),
                        ),
                    )
                }
                }
                }
                BotonPlano(tr("Cerrar")) { Zoom.cerrar() }
            }
            // Donde va la imagen propia, para quien prefiera ponerla a mano.
            val reservar = enSerie && reservaSerie
            if (sinImagen || propia != null || reservar) {
                val dicho = if (!sinImagen && propia == null) "" else when (propia) {
                    true -> forge.neo.NeoText.get("zoom.ownImage.done")
                    false -> forge.neo.NeoText.get("zoom.ownImage.failed")
                    null -> forge.neo.NeoText.get("zoom.ownImage.path", forge.neo.card.OwnImage.shownPath(claveCara).orEmpty())
                }
                Text(
                    dicho, color = Neo.TextoSuave, style = TextStyle(fontSize = 11.sp),
                    minLines = if (reservar) 2 else 1,
                    maxLines = if (reservar) 2 else Int.MAX_VALUE,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                )
            }
            if (!(enCarrusel && completa)) Spacer(Modifier.height(8.dp))
            if (enCarrusel) {
                Carrusel(carta, if (delReves && otra.isNotBlank()) otra else carta.imageKey,
                    completa, { ponerCompleta(it) }, arrastre.value, paso,
                    { k ->
                        Zoom.pasar(k)
                        corrutinas.launch {
                            arrastre.snapTo(k * paso[0])
                            arrastre.animateTo(0f, tween(220))
                        }
                    }, Modifier.weight(1f).fillMaxWidth().then(lupa.modifier))
                return@Column
            }
            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().then(lupa.modifier)) {
                // LA CARTA, LO MAS GRANDE QUE QUEPA (decision 178).  Antes se
                // quedaba en el 40 % del ancho y el panel ocupaba el resto casi
                // vacio, repitiendo lo que ya pone la carta.  Ahora llega hasta
                // el 60 % y el panel se queda con lo que sobre, pero nunca con
                // menos de PANEL_MINIMO: ahi viven el texto actual, lo que
                // lleva encima y las palabras clave, que la foto no dice.
                val anchoCarta = if (Ajustes.leerBool(Ajustes.ZOOM_BIG_CARD, true)) {
                    minOf(
                        maxHeight * (5f / 7f),
                        maxWidth * .6f,
                        maxWidth - PANEL_MINIMO - 12.dp,
                    ).coerceAtLeast(maxWidth * .3f)
                } else {
                    minOf(maxHeight * (5f / 7f), maxWidth * .4f)
                }
                val largo = minOf(maxWidth * .62f, maxHeight * (7f / 5f))
                // DE PIE (decision 281): con el hueco mas alto que ancho, la
                // carta arriba y grande, y el texto debajo.  Al lado, en un movil
                // en vertical, la carta se quedaba en 140 dp.
                if (maxHeight > maxWidth) {
                    val anchoDePie = minOf(maxWidth * 0.82f, maxHeight * 0.6f * (5f / 7f))
                    val largoDePie = maxWidth * 0.96f
                    Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
                        if (carta.apaisada) {
                            Box(
                                Modifier.width(largoDePie).height(largoDePie * (5f / 7f)),
                                contentAlignment = Alignment.Center,
                            ) {
                                CardFace(carta, Modifier.requiredWidth(largoDePie * (5f / 7f)).rotate(90f), esquina = 12.dp,
                                    arte = arteDe(if (delReves && otra.isNotBlank()) otra else carta.imageKey))
                            }
                        } else {
                            Box {
                                CardFace(carta, Modifier.width(anchoDePie), esquina = 12.dp,
                                    arte = arteDe(if (delReves && otra.isNotBlank()) otra else carta.imageKey))
                                MarcaDeCopias(Zoom.cantidad, Modifier.align(Alignment.BottomStart))
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        LoQueLlevaEncima(Zoom.enganchadas, Zoom.estado, carta, Zoom.elegiblesEncima,
                            Modifier.weight(1f).fillMaxWidth())
                    }
                    return@BoxWithConstraints
                }
                Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                    if (carta.apaisada) {
                        // APAISADA (decision 264): la carta se gira 90 grados
                        // para leerla derecha.  La caja mide lo girado; la carta
                        // va con su tamanyo de siempre por dentro.
                        Box(
                            Modifier.width(largo).height(largo * (5f / 7f)),
                            contentAlignment = Alignment.Center,
                        ) {
                            CardFace(carta, Modifier.requiredWidth(largo * (5f / 7f)).rotate(90f), esquina = 12.dp,
                                arte = arteDe(if (delReves && otra.isNotBlank()) otra else carta.imageKey))
                        }
                    } else {
                        Box {
                            CardFace(carta, Modifier.width(anchoCarta), esquina = 12.dp,
                                arte = arteDe(if (delReves && otra.isNotBlank()) otra else carta.imageKey))
                            MarcaDeCopias(Zoom.cantidad, Modifier.align(Alignment.BottomStart))
                        }
                    }
                    Spacer(Modifier.width(12.dp))
                    LoQueLlevaEncima(Zoom.enganchadas, Zoom.estado, carta, Zoom.elegiblesEncima,
                        Modifier.weight(1f).fillMaxHeight())
                }
            }
        }
    }
}

/**
 * ACERCAR LA CARTA AMPLIADA PELLIZCANDO, como una foto (decision 940; Discord,
 * 30-12-2026: *"zoom in on cards beyond its fullscreen default. Like how you
 * might zoom on a photo"*).  Dos dedos acercan hasta x4; acercada, un dedo la
 * mueve y un toque la devuelve a su sitio (el siguiente toque ya cierra).
 *
 * Escucha en la pasada INICIAL, antes que los gestos de dentro y de fuera
 * (pasar de carta, mantener pulsada, desplazar el texto), y solo se queda el
 * dedo cuando hay dos o cuando ya esta acercada: sin acercar no cambia nada.
 */
private class LupaDeCarta {
    private var aumento by mutableStateOf(1f)
    private var dx by mutableStateOf(0f)
    private var dy by mutableStateOf(0f)

    fun quitar() {
        aumento = 1f
        dx = 0f
        dy = 0f
    }

    val modifier: Modifier = Modifier
        .pointerInput(Unit) {
            awaitEachGesture {
                awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                var andado = 0f
                var hubieronDos = false
                while (true) {
                    val e = awaitPointerEvent(PointerEventPass.Initial)
                    val apoyados = e.changes.count { it.pressed }
                    val pan = e.calculatePan()
                    andado += pan.getDistance()
                    if (apoyados > 1) {
                        hubieronDos = true
                        val nuevo = (aumento * e.calculateZoom()).coerceIn(1f, 4f)
                        // Lo que hay entre los dedos se queda entre los dedos.
                        val foco = e.calculateCentroid(useCurrent = false) -
                            Offset(size.width / 2f, size.height / 2f)
                        val k = nuevo / aumento
                        mover(foco.x - (foco.x - dx) * k + pan.x, foco.y - (foco.y - dy) * k + pan.y,
                            nuevo, size.width, size.height)
                    } else if (aumento > 1f && !hubieronDos && andado > viewConfiguration.touchSlop) {
                        mover(dx + pan.x, dy + pan.y, aumento, size.width, size.height)
                    }
                    // Un temblor no es arrastrar: hasta pasar el margen, el dedo suelto
                    // no se consume, y si se levanta asi es un toque: volver.
                    if (hubieronDos || (aumento > 1f && andado > viewConfiguration.touchSlop)) {
                        e.changes.forEach { it.consume() }
                    }
                    if (apoyados == 0) {
                        if (!hubieronDos && aumento > 1f && andado <= viewConfiguration.touchSlop) {
                            e.changes.forEach { it.consume() }
                            quitar()
                        } else if (aumento < 1.05f) {
                            quitar()
                        }
                        break
                    }
                }
            }
        }
        // Acercada, no tapa los botones de arriba; sin acercar, las vecinas del
        // carrusel siguen asomando hasta el canto de la pantalla.
        .graphicsLayer { clip = aumento > 1f }
        .graphicsLayer {
            scaleX = aumento
            scaleY = aumento
            translationX = dx
            translationY = dy
        }

    /** Sin salirse: nunca se arrastra mas alla del borde de lo acercado. */
    private fun mover(x: Float, y: Float, nuevo: Float, ancho: Int, alto: Int) {
        aumento = nuevo
        val topeX = ancho * (nuevo - 1f) / 2f
        val topeY = alto * (nuevo - 1f) / 2f
        dx = x.coerceIn(-topeX, topeX)
        dy = y.coerceIn(-topeY, topeY)
    }
}

/**
 * La secuencia de DOS caracteres - barra y ene - que el motor deja donde va un
 * salto de linea.  En cadena cruda para que se vea que son dos y no un salto.
 */
private const val SALTO_ESCAPADO = """\n"""

/**
 * LA CARTA AMPLIADA EN CARRUSEL (decision 341).  Discord, con capturas del
 * Forge de movil: *"less of the massive text box ... space around the card to
 * see the other cards scrolling behind ... meaningful, as in you can actually
 * make out what's coming next"*, y *"tap and hold to further expand the card
 * completely out to the edges"*.
 *
 * La carta en medio, y a cada lado las de la serie, mas pequenyas y apagadas,
 * a un [paso] que deja ver de cada vecina lo bastante para reconocerla.  Todas
 * se mueven con [desplazamiento] (el dedo); tocar una vecina pasa a ella, y
 * mantener pulsada la del centro la pone a toda la pantalla ([completa]), que
 * se quita con otro toque.  El panel de texto no desaparece: esta detras del
 * boton "Texto".
 */
@Composable
private fun Carrusel(
    carta: CardBrief,
    claveCentro: String,
    completa: Boolean,
    alCompleta: (Boolean) -> Unit,
    desplazamiento: Float,
    paso: FloatArray,
    pasarA: (Int) -> Unit,
    modifier: Modifier,
) {
    val serie = Zoom.serie
    val indice = if (serie.size > 1) Zoom.indice else 0
    BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
        val anchoCarta = if (completa) {
            minOf(maxWidth, maxHeight * (5f / 7f))
        } else {
            // En vertical, el 86 % del ancho (decision 437, Discord: *"slightly
            // increase the size of the enlarged card when shown in carousel ...
            // similar to Forge"*; antes el 72 %, poco mas que la de la mano): a
            // los lados asoma un 11 % de cada vecina, lo justo para leer su
            // color.  Solo en un movil de pie (el hueco 1,4 veces mas alto que
            // ancho): la pantalla grande de un plegable (~1,2) y el horizontal se
            // quedan como estaban, que ahi ya se leia bien.
            minOf(maxWidth * (if (maxHeight > maxWidth * 1.4f) .86f else .72f), maxHeight * .96f * (5f / 7f))
        }
        val pasoDp = anchoCarta * .86f
        paso[0] = with(LocalDensity.current) { pasoDp.toPx() }
        val vecinas = if (completa || serie.size < 2) 0 else 3
        // Las que se pintan van alrededor de la que esta ahora en medio de la
        // pantalla, no de la elegida: deslizandose de lejos (decision 441) pasa
        // por todas las de en medio, y tienen que estar.
        val enMedio = if (paso[0] > 0f && vecinas > 0) kotlin.math.round(-desplazamiento / paso[0]).toInt() else 0
        for (k in (enMedio - vecinas)..(enMedio + vecinas)) {
            val i = indice + k
            val c = if (k == 0) carta else serie.getOrNull(i) ?: continue
            val centro = k == 0
            // CONTINUO, COMO EN FORGE (decision 350, Discord: "the next card
            // doesn't flash up ... Forge has it continuous").  Dos cosas:
            // - cada carta va con la clave de SU posicion en la serie, no del
            //   hueco: al pasar, la que llega al centro es la misma que ya se
            //   estaba pintando, y no se vuelve a crear (ni a cargar su arte);
            // - el tamanyo, el velo y quien va encima salen de lo LEJOS que
            //   esta del centro en ese momento (`lejos`, en pasos), no de si es
            //   la del centro: mientras se arrastra y mientras se desliza,
            //   crece y se aclara poco a poco en vez de saltar de golpe.
            key(if (serie.size > 1) i else 0) {
            val lejos = if (paso[0] > 0f)
                kotlin.math.abs(k + desplazamiento / paso[0]).coerceAtMost(1.5f) else kotlin.math.abs(k).toFloat()
            val cerca = lejos.coerceAtMost(1f)
            Box(
                Modifier
                    .zIndex(10f - lejos)
                    .graphicsLayer {
                        translationX = k * paso[0] + desplazamiento
                        val escala = 1f - .18f * cerca
                        scaleX = escala
                        scaleY = escala
                    }
                    .pointerInput(k, completa) {
                        detectTapGestures(
                            onTap = {
                                when {
                                    !centro -> pasarA(k)
                                    completa -> alCompleta(false)
                                    Ajustes.leerBool(Ajustes.ZOOM_TAP_CLOSES, true) -> Zoom.cerrar()
                                }
                            },
                            onLongPress = { if (centro) alCompleta(!completa) },
                        )
                    },
            ) {
                CardFace(c, Modifier.width(anchoCarta), esquina = 12.dp,
                    arte = arteDe(if (centro) claveCentro else c.imageKey))
                MarcaDeCopias(if (serie.size > 1) Zoom.cantidadEn(i) else Zoom.cantidad,
                    Modifier.align(Alignment.BottomStart))
                // Las vecinas, apagadas con un velo: se reconocen, pero manda
                // la del centro.  El velo tambien va con la distancia.
                if (cerca > 0.01f) Box(
                    Modifier.matchParentSize().clip(RoundedCornerShape(12.dp))
                        .background(Neo.Mesa.copy(alpha = .5f * cerca)),
                )
            }
            }
        }
    }
}

/**
 * "×N" en la esquina de la carta ampliada, cuando hay mas de una copia
 * (decision 368).  ABAJO A LA IZQUIERDA (decision 388, Discord): arriba a la
 * derecha tapaba el coste de mana; ahi solo hay el pie del ilustrador.  Como la pastilla de la baldosa del editor: se sabe cuantas
 * llevas sin pasar por cada una.
 */
@Composable
private fun MarcaDeCopias(n: Int, modifier: Modifier = Modifier) {
    if (n <= 1) return
    Box(
        modifier
            .padding(8.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(Neo.Mesa.copy(alpha = .88f))
            .border(1.dp, Neo.Aviso, RoundedCornerShape(8.dp))
            .padding(horizontal = 8.dp, vertical = 2.dp),
    ) {
        Text("\u00d7$n", color = Neo.Aviso, fontSize = 18.sp, fontWeight = FontWeight.Bold)
    }
}

/** Quien ilustro esta impresion.  Se toca donde lleva a sus cartas ([Zoom.alTocarArtista]). */
@Composable
private fun Ilustrador(
    edicion: forge.neo.card.PrintingLabel,
    alinear: androidx.compose.ui.text.style.TextAlign = androidx.compose.ui.text.style.TextAlign.Start,
) {
    val artista = edicion.artist ?: return
    val tocar = Zoom.alTocarArtista
    Text(
        forge.neo.NeoText.get("zoom.artist", artista),
        color = if (tocar != null) Neo.Acento else Neo.TextoSuave,
        style = TextStyle(fontSize = 12.sp),
        textAlign = alinear,
        modifier = if (tocar == null) Modifier else Modifier
            .clip(RoundedCornerShape(4.dp))
            .clickable {
                Zoom.cerrar()
                tocar(artista)
            }
            .padding(vertical = 8.dp),
    )
}

/** Lo menos que mide el panel de texto al lado de la carta ampliada. */
private val PANEL_MINIMO = 240.dp

/**
 * De que expansion es la impresion de esta foto: el codigo y el nombre, o null
 * si no se sabe (una ficha, una carta boca abajo).  Lo calcula
 * `forge.neo.card.PrintingLabel`, el mismo que usa la carta ampliada del
 * escritorio, por el jar (regla 2.2).
 */
internal fun edicionDe(imageKey: String): forge.neo.card.PrintingLabel? =
    runCatching { forge.neo.card.PrintingLabel.of(imageKey) }.getOrNull()

/**
 * EL PANEL DE "QUE LLEVA ESTA CRIATURA ENCIMA".
 *
 * Dos cosas, y las dos son estado de la partida que la carta impresa no puede
 * decir:
 *
 * 1. **Como esta ahora mismo**: su fuerza y resistencia de verdad - con los
 *    contadores y las auras ya aplicados por el motor -, el danyo que lleva
 *    marcado, si esta girada y si esta en combate.  Es la respuesta a *"por que
 *    esta pone 4/4 y en la mesa sale 7/6"*.
 * 2. **Lo enganchado**, carta a carta y con su texto de reglas.  Un equipo
 *    pegado a una criatura no aparece escrito en ninguna parte de la criatura,
 *    asi que sin esto la unica forma de saber que hace era buscarlo por la mesa
 *    y ampliarlo aparte.
 *
 * Se pinta cada carta enganchada con su cara pequenya al lado del texto: a
 * estas alturas de la partida el jugador reconoce sus equipos por el arte antes
 * que por el nombre.
 */
@Composable
private fun LoQueLlevaEncima(
    enganchadas: List<CardBrief>,
    estado: String,
    carta: CardBrief,
    elegibles: List<Int?>,
    modifier: Modifier,
) {
    Column(
        modifier
            .clip(RoundedCornerShape(12.dp))
            .background(Neo.Panel)
            .border(1.dp, Neo.Borde, RoundedCornerShape(12.dp))
            // Tocar el panel NO cierra la ampliacion: es donde se lee y se
            // desplaza el texto.  Todo lo demas si (decision 178).
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
            .padding(14.dp)
            .verticalScroll(rememberScrollState()),
    ) {
        // LA EDICION, ARRIBA A LA DERECHA (decision 333), donde una carta de
        // verdad lleva el simbolo de la expansion.  Discord: *"Is there a way to
        // view edition on the card info?"*.  Sale de la impresion de la foto
        // (`imageKey`), asi que en el constructor o la enciclopedia es la que
        // hayas elegido.  Una ficha o una carta boca abajo no la tienen: no sale.
        val edicion = remember(carta.imageKey) { edicionDe(carta.imageKey) }
        // ESTRECHO (pantalla cuadrada, Discord 26-10-2026): con la edicion al
        // lado, el nombre se quedaba en una columnita y salia letra a letra.
        // Debajo del nombre, a la izquierda.
        BoxWithConstraints {
        if (maxWidth < 330.dp) {
            Column {
                Text(carta.nombre, color = Neo.Texto, style = MaterialTheme.typography.titleMedium)
                if (edicion != null) {
                    Text(
                        edicion.code + (edicion.name?.let { "  ·  " + it } ?: ""),
                        color = Neo.TextoSuave,
                        style = TextStyle(fontSize = 12.sp),
                    )
                    Ilustrador(edicion)
                }
            }
        } else
        Row(verticalAlignment = Alignment.Top) {
            Text(
                carta.nombre,
                color = Neo.Texto,
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.weight(1f),
            )
            if (edicion != null) {
                // El CODIGO arriba, que cabe siempre, y el nombre debajo en las
                // lineas que pida: "Dungeons & Dragons: Adventures in the
                // Forgotten Realms" no cabe en dos, y cortado se perdia
                // justo el final.
                Spacer(Modifier.width(10.dp))
                Column(
                    Modifier.widthIn(max = 190.dp).padding(top = 3.dp),
                    horizontalAlignment = Alignment.End,
                ) {
                    Text(
                        edicion.code,
                        color = Neo.TextoSuave,
                        style = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.Bold),
                        maxLines = 1,
                    )
                    edicion.name?.let { nombre ->
                        Text(
                            nombre,
                            color = Neo.TextoSuave,
                            style = TextStyle(fontSize = 12.sp),
                            textAlign = androidx.compose.ui.text.style.TextAlign.End,
                            maxLines = 4,
                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                        )
                    }
                    Ilustrador(edicion, androidx.compose.ui.text.style.TextAlign.End)
                }
            }
        }
        }
        if (carta.coste.isNotBlank()) {
            Spacer(Modifier.height(6.dp))
            CosteDeMana(carta.coste, tamano = 18.dp)
        }
        Text(carta.tipo, color = Neo.TextoSuave, style = MaterialTheme.typography.bodyMedium)
        Spacer(Modifier.height(10.dp))
        TextoConMana(carta.texto.replace(SALTO_ESCAPADO, "\n").trim().ifBlank { tr("Sin texto de reglas.") },
            color = Neo.Texto, style = TextStyle(fontSize = 16.sp, lineHeight = 23.sp))
        Spacer(Modifier.height(16.dp))
        if (estado.isNotBlank()) {
            Text(
                tr("AHORA MISMO"),
                color = Neo.TextoSuave,
                style = TextStyle(fontSize = 9.sp, fontWeight = FontWeight.Bold),
            )
            Spacer(Modifier.height(4.dp))
            Text(estado, color = Neo.Texto, style = TextStyle(fontSize = 14.sp))
        }

        // LOS CONTADORES, CON LO QUE HACEN (decision 704; Discord, 20-11-2026:
        // *"show these buffs/effects, such as "Stun" ... then show their rules
        // text? ... Perhaps these buff words could be selectable"*).  Con su
        // nombre entero (la pastilla dice «+1», que no se entendia) y, al
        // tocarlo, lo que hace: como las cartas del registro, uno a uno.
        val conAyuda = Zoom.contadores.filter { it.nombre.isNotBlank() }
        if (conAyuda.isNotEmpty()) {
            if (estado.isNotBlank()) Spacer(Modifier.height(14.dp))
            Text(
                forge.neo.NeoText.get("counter.head"),
                color = Neo.TextoSuave,
                style = TextStyle(fontSize = 9.sp, fontWeight = FontWeight.Bold),
            )
            Text(
                forge.neo.NeoText.get("counter.tap"),
                color = Neo.TextoSuave,
                style = TextStyle(fontSize = 11.sp),
            )
            var abierto by remember(Zoom.carta) { mutableStateOf<String?>(null) }
            conAyuda.forEach { k ->
                Spacer(Modifier.height(6.dp))
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(Neo.Mesa.copy(alpha = 0.6f))
                        .border(1.dp, androidx.compose.ui.graphics.Color(0xFF000000.toInt() or k.color).copy(alpha = 0.7f), RoundedCornerShape(8.dp))
                        .clickable { abierto = if (abierto == k.nombre) null else k.nombre }
                        .padding(horizontal = 10.dp, vertical = 7.dp),
                ) {
                    Text(
                        (if (abierto == k.nombre) "\u25be  " else "\u25b8  ") + k.nombre,
                        color = Neo.Texto,
                        style = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.Bold),
                    )
                    if (abierto == k.nombre && k.ayuda.isNotBlank()) {
                        Spacer(Modifier.height(4.dp))
                        Text(k.ayuda, color = Neo.TextoSuave, style = TextStyle(fontSize = 12.sp))
                    }
                }
            }
        }

        // LAS PALABRAS CLAVE, CON SU EXPLICACION.
        //
        // Es el hueco mas grande que le quedaba a la ampliacion, y el
        // escritorio ya lo tenia resuelto por peticion de un jugador que
        // empezaba: *poder pulsar las palabras clave de una carta y ver que
        // significan*.
        //
        // Y no es solo para quien empieza: **estas son las de VERDAD**, no las
        // impresas. Una criatura a la que un aura le acaba de dar el volar lo
        // dice aqui, y en la imagen de Scryfall no sale por ningun lado. Por
        // eso salen aunque haya foto, al reves que la ficha de nombre y tipo.
        if (carta.palabras.isNotEmpty()) {
            if (estado.isNotBlank()) Spacer(Modifier.height(14.dp))
            Text(
                tr("LO QUE TIENE"),
                color = Neo.TextoSuave,
                style = TextStyle(fontSize = 9.sp, fontWeight = FontWeight.Bold),
            )
            Spacer(Modifier.height(4.dp))
            carta.palabras.forEach { pal ->
                Spacer(Modifier.height(4.dp))
                // Con los simbolos de mana como iconos («Prototype {1}{B}{B}»),
                // como el texto de la carta (Discord, 11-11-2026).
                TextoConMana(
                    pal.titulo,
                    color = Neo.Acento,
                    style = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.Bold),
                )
                if (pal.explicacion.isNotBlank()) {
                    TextoConMana(
                        pal.explicacion,
                        color = Neo.TextoSuave,
                        style = TextStyle(fontSize = 12.sp),
                    )
                }
            }
        }

        // LA OTRA CARA.  Para decidir si lanzar una carta modal de dos caras
        // por su cara de tierra hay que VER la cara de tierra, y la imagen
        // solo ensenya la de arriba.
        if (carta.otraCara.isNotBlank()) {
            if (estado.isNotBlank() || carta.palabras.isNotEmpty()) {
                Spacer(Modifier.height(14.dp))
            }
            Text(
                tr("LA OTRA CARA"),
                color = Neo.TextoSuave,
                style = TextStyle(fontSize = 9.sp, fontWeight = FontWeight.Bold),
            )
            Spacer(Modifier.height(4.dp))
            Text(carta.otraCara, color = Neo.Texto, style = TextStyle(fontSize = 14.sp))
            // Su texto, por si su foto no carga (decision 488).
            if (carta.textoOtraCara.isNotBlank()) {
                Spacer(Modifier.height(4.dp))
                Text(carta.textoOtraCara, color = Neo.TextoSuave,
                    style = TextStyle(fontSize = 12.sp, lineHeight = 16.sp))
            }
        }

        // EL TEXTO DE AHORA MISMO, plegado.
        //
        // Va detras de un boton y no puesto a la vista por lo que midio el
        // escritorio: en una carta normal es lo mismo que ya pone la imagen -
        // y encima en ingles, porque es el texto que compone el motor, no una
        // traduccion.  **Un boton no afirma nada; un aviso automatico si, y se
        // equivocaria.**
        if (carta.textoActual.isNotBlank()) {
            var abierto by remember(carta) { mutableStateOf(false) }
            Spacer(Modifier.height(14.dp))
            BotonPlano(
                if (abierto) tr("Ocultar el texto actual") else tr("Ver el texto actual"),
            ) { abierto = !abierto }
            if (abierto) {
                Spacer(Modifier.height(6.dp))
                Text(
                    carta.textoActual.replace(SALTO_ESCAPADO, System.lineSeparator()).trim(),
                    color = Neo.TextoSuave,
                    style = TextStyle(fontSize = 11.sp, lineHeight = 15.sp),
                )
            }
        }

        if (Zoom.mutadas.isNotEmpty()) {
            Spacer(Modifier.height(16.dp))
            Text(
                forge.neo.NeoText.get("zoom.mutated").uppercase() + " (" + Zoom.mutadas.size + ")",
                color = Neo.Aviso,
                style = TextStyle(fontSize = 9.sp, fontWeight = FontWeight.Bold),
            )
            Spacer(Modifier.height(8.dp))
            for (m in Zoom.mutadas) Row(Modifier.padding(vertical = 5.dp)) { CartaConSuTexto(m) }
        }

        if (enganchadas.isEmpty()) return@Column

        if (estado.isNotBlank()) Spacer(Modifier.height(16.dp))
        Text(
            if (enganchadas.size == 1) tr("LLEVA ENCIMA (1)") else tr("LLEVA ENCIMA ({0})", enganchadas.size),
            color = Neo.Aviso,
            style = TextStyle(fontSize = 9.sp, fontWeight = FontWeight.Bold),
        )
        Spacer(Modifier.height(8.dp))
        // Si el motor te pide elegir alguna (decision 338), se dice arriba:
        // si no, nadie sospecha que aqui dentro se puede tocar.
        if (elegibles.any { it != null }) {
            Text(
                tr("toca la que quieras elegir"),
                color = Neo.Valido,
                style = TextStyle(fontSize = 11.sp),
            )
            Spacer(Modifier.height(4.dp))
        }
        enganchadas.forEachIndexed { i, e ->
            val idElegible = elegibles.getOrNull(i)
            Row(
                if (idElegible == null) {
                    Modifier.padding(vertical = 5.dp)
                } else {
                    // Primero se cierra la ampliacion (suelta la pausa al
                    // leer) y despues se manda el toque, como en la mesa.
                    Modifier
                        .padding(vertical = 2.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .border(2.dp, Neo.Valido, RoundedCornerShape(6.dp))
                        .clickable {
                            Zoom.cerrar()
                            forge.neo.android.engine.MatchHub.elegirCarta(idElegible)
                        }
                        .padding(3.dp)
                },
            ) {
                CartaConSuTexto(e)
            }
        }
    }
}

/** Una carta enganchada o mutada: su cara pequenya y lo que hace. */
@Composable
private fun androidx.compose.foundation.layout.RowScope.CartaConSuTexto(e: CardBrief) {
    CardFace(e, Modifier.width(58.dp), esquina = 5.dp)
    Spacer(Modifier.width(10.dp))
    Column(Modifier.weight(1f)) {
        Text(
            e.nombre,
            color = Neo.Texto,
            style = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.SemiBold),
        )
        if (e.texto.isNotBlank()) {
            Spacer(Modifier.height(3.dp))
            TextoConMana(
                e.texto.replace(SALTO_ESCAPADO, "\n").trim(),
                color = Neo.TextoSuave,
                style = TextStyle(fontSize = 11.sp, lineHeight = 15.sp),
            )
        }
    }
}

/**
 * Coloca una lista en la ultima carta ampliada de [serie] al cerrar la
 * ampliacion, y la resalta un momento (decision 361).  Devuelve el indice
 * resaltado en [serie], o -1.  [irA] recibe ese indice: cada lista sabe a que
 * posicion suya corresponde (las cabeceras de grupo cuentan).
 */
@Composable
internal fun SeguirLaAmpliacion(serie: List<CardBrief>, irA: suspend (Int) -> Unit): Int {
    var resaltada by remember { mutableStateOf(-1) }
    val inicial = remember { Zoom.cierres }
    val cierres = Zoom.cierres
    androidx.compose.runtime.LaunchedEffect(cierres) {
        if (cierres == inicial) return@LaunchedEffect
        val i = Zoom.indiceAlCerrar
        if (i < 0 || Zoom.serieAlCerrar != serie) return@LaunchedEffect
        resaltada = i
        runCatching { irA(i) }
        kotlinx.coroutines.delay(2500)
        resaltada = -1
    }
    return resaltada
}

