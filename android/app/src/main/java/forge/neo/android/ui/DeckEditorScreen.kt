package forge.neo.android.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import forge.card.CardRarity
import forge.card.CardType
import forge.neo.android.engine.DeckEditorBridge
import forge.neo.android.engine.DeckLoader
import forge.neo.match.NeoFormat
import kotlinx.coroutines.delay

private enum class ModoBusqueda { CARTAS, COMANDANTE, HECHIZO }
private enum class VistaDeMazo { LISTA, VISUAL }

/** Claves de `neo.properties` para recordar la vista de cada columna. */
private const val VISTA_MAZO = "deckEditorDeckView"
private const val VISTA_CATALOGO = "deckEditorPoolView"

private fun leerVista(clave: String): VistaDeMazo =
    if (Ajustes.leer(clave, "list") == "visual") VistaDeMazo.VISUAL else VistaDeMazo.LISTA

private fun guardarVista(clave: String, vista: VistaDeMazo) =
    Ajustes.escribir(clave, if (vista == VistaDeMazo.VISUAL) "visual" else "list")

/**
 * El orden del catalogo y "ocultar las ya puestas" tambien se recuerdan: quien
 * ordena su coleccion por lo ultimo conseguido lo quiere asi cada vez que abre
 * el editor, no volver a elegirlo en cada mazo.
 */
private const val ORDEN_CATALOGO = "deckEditorSort"
/**
 * EL EDITOR A UNA MANO (decision 482, Discord): las pestanyas a la derecha,
 * donde llega el pulgar.  Apagado de fabrica; se cambia en Ajustes > General.
 */
const val EDITOR_A_LA_DERECHA = "deckEditorRightHand"
/** Los grupos del catalogo (decision 327). */
private const val GRUPO_CATALOGO = "deckEditorGroup"

/** Y si va al reves (decision 218). */
private const val ORDEN_INVERTIDO = "deckEditorSortReversed"
/** Exportar el mazo con "(SET) 123" en cada linea (decision 654). */
private const val EXPORTAR_CON_EDICION = "deckExportPrintings"

/**
 * La flecha de un orden: arriba de menos a mas, abajo de mas a menos.  El
 * sentido de fabrica depende del orden (el coste sube, la rareza baja), asi
 * que lo dice el escritorio por el jar (`DeckEditor.ascendingByDefault`).
 */
private fun flechaDeOrden(o: DeckEditorBridge.Orden, invertido: Boolean): String =
    if (forge.neo.deck.DeckEditor.ascendingByDefault(o.sort) != invertido) "\u25b2" else "\u25bc"
private const val OCULTAR_PUESTAS = "deckEditorHideUsed"

/**
 * EL TAMANYO DE LAS CARTAS EN CADA REJILLA, que se cambia pellizcando
 * (decision 371).  En dp: el ancho minimo de una carta, y caben las que caben.
 */
private const val ZOOM_CATALOGO = "deckEditorPoolZoom"
private const val ZOOM_MAZO = "deckEditorDeckZoom"
private const val ZOOM_ARTES = "deckEditorArtZoom"

private fun leerOrden(): DeckEditorBridge.Orden =
    runCatching { DeckEditorBridge.Orden.valueOf(Ajustes.leer(ORDEN_CATALOGO, "NOMBRE")) }
        .getOrDefault(DeckEditorBridge.Orden.NOMBRE)

internal val TIPOS_DEL_FILTRO = listOf(
    CardType.CoreType.Creature, CardType.CoreType.Instant, CardType.CoreType.Sorcery,
    CardType.CoreType.Artifact, CardType.CoreType.Enchantment, CardType.CoreType.Planeswalker,
    CardType.CoreType.Battle, CardType.CoreType.Land,
)
internal val RAREZAS_DEL_FILTRO = listOf(
    "C" to CardRarity.Common, "I" to CardRarity.Uncommon,
    "R" to CardRarity.Rare, "M" to CardRarity.MythicRare,
)

/**
 * EL EDITOR DE MAZOS.
 *
 * Toda la logica vive en [forge.neo.deck.DeckEditor], al otro lado de
 * [DeckEditorBridge]: legalidad, identidad de color del comandante, curva,
 * copias, filtros.  Aqui solo hay disposicion, toques y el retrato que llega
 * de vuelta - la misma idea que la mesa (DECISIONES 12): un `DeckEditor` es un
 * objeto vivo, y lo que pinta Compose es siempre la ultima foto que ha
 * mandado el hilo del motor.
 *
 * Es la misma pantalla que `DeckBuilderScreen` del escritorio (decision 27:
 * `forge-gui-neo` entra entero porque sin JavaFX en el classpath sus clases
 * JavaFX simplemente no se cargan), adaptada al dedo: los filtros fiscales -
 * color, rareza, tipo, coste - que en el escritorio son filas siempre
 * visibles aqui se pliegan, porque son mas botones de los que caben comodos
 * en una pantalla que se sostiene con las manos.
 */
@Composable
fun DeckEditorScreen(
    /**
     * COMO SE ABRE EL EDITOR, y no con que formato.
     *
     * Es una llamada y no un `NeoFormat` porque el editor sirve para dos cosas
     * distintas que el propio `DeckEditor` ya sabe distinguir por su
     * `DeckContext`: montar un mazo con **todas las cartas de Magic** (los
     * formatos del menu) o montarlo con **tu coleccion** (la Aventura, donde el
     * catalogo es lo que has abierto en sobres y el techo de copias es lo que
     * tienes).  Meter aqui un `if` por modo seria reescribir esa distincion en
     * un segundo sitio.
     */
    abrir: (onListo: (DeckEditorBridge.Retrato) -> Unit) -> Unit,
    /** Cambia solo entre sesiones distintas del editor; ver el `LaunchedEffect`. */
    clave: String?,
    onVolver: () -> Unit,
    onGuardado: (String) -> Unit,
    /** Distinto de [onVolver]: quien llama tiene que OLVIDAR este mazo de su lista, no solo volver. */
    onBorrado: () -> Unit,
    /**
     * Si el boton de borrar tiene sentido aqui.
     *
     * En limitado NO lo tiene: el mazo es la mitad de un evento con su
     * marcador y sus siete rivales, y borrarlo dejaria el evento vivo y sin con
     * que jugar - un callejon sin salida con un boton que lleva a el.  Alli se
     * tira el evento entero, desde su lista.
     */
    sePuedeBorrar: Boolean = true,
    /** En Planar Conquest el mazo se llama como su comandante, y con otro nombre Forge no lo encuentra (decision 870). */
    sePuedeRenombrar: Boolean = true,
) {
    var retrato by remember { mutableStateOf<DeckEditorBridge.Retrato?>(null) }
    /** Mientras se cambia "Mis cartas / Todas las cartas" (decision 369). */
    var cambiandoVista by remember { mutableStateOf(false) }
    var modo by remember { mutableStateOf(ModoBusqueda.CARTAS) }
    // LAS DOS VISTAS SE RECUERDAN, cada una por su lado: quien monta el mazo
    // mirando las cartas lo quiere asi cada vez, no volver a pulsar "Visual"
    // en cada sellado.
    var vistaMazo by remember { mutableStateOf(leerVista(VISTA_MAZO)) }
    var vistaCatalogo by remember { mutableStateOf(leerVista(VISTA_CATALOGO)) }
    var busqueda by remember { mutableStateOf("") }
    var filtros by remember {
        mutableStateOf(DeckEditorBridge.FiltrosCatalogo(ocultarPuestas = Ajustes.leerBool(OCULTAR_PUESTAS, false)))
    }
    var mostrarFiltros by remember { mutableStateOf(false) }
    var ordenElegido by remember { mutableStateOf(leerOrden()) }
    var ordenInvertido by remember { mutableStateOf(Ajustes.leerBool(ORDEN_INVERTIDO, false)) }
    var mostrarOrden by remember { mutableStateOf(false) }
    // Los grupos del catalogo (decision 327), recordados como el orden.
    var grupoElegido by remember {
        mutableStateOf(runCatching { DeckEditorBridge.Grupo.valueOf(Ajustes.leer(GRUPO_CATALOGO, "NINGUNO")) }
            .getOrDefault(DeckEditorBridge.Grupo.NINGUNO))
    }
    var mostrarGrupos by remember { mutableStateOf(false) }
    var mostrarOrdenMazo by remember { mutableStateOf(false) }
    var limite by remember { mutableStateOf(60) }
    var resultados by remember { mutableStateOf<List<DeckEditorBridge.Fila>>(emptyList()) }
    var totalResultados by remember { mutableStateOf(0) }
    var comandantesCandidatos by remember { mutableStateOf<List<DeckEditorBridge.Fila>>(emptyList()) }
    var hechizosCandidatos by remember { mutableStateOf<List<DeckEditorBridge.Fila>>(emptyList()) }
    var hayMasCandidatos by remember { mutableStateOf(false) }
    var mensaje by remember { mutableStateOf<String?>(null) }
    var panelInfo by remember { mutableStateOf<Pair<String, String>?>(null) }
    var guardando by remember { mutableStateOf(false) }
    var confirmarSalida by remember { mutableStateOf(false) }
    var confirmarBorrado by remember { mutableStateOf(false) }
    // Actualizar desde el enlace del que se importo (decision 589).
    var confirmarActualizar by remember { mutableStateOf(false) }
    var confirmarLimpieza by remember { mutableStateOf<List<String>?>(null) }
    /** "Quitar las que no tengo" (decision 373): los nombres, para preguntar. */
    var confirmarFaltan by remember { mutableStateOf<List<String>?>(null) }
    var artesDelMazo by remember { mutableStateOf<DeckEditorBridge.ArtesDelMazo?>(null) }
    var confirmarMontarSolo by remember { mutableStateOf(false) }
    // "Completar" en la Quest: hasta 40 o hasta 60 (decision 680).
    var completarHasta by remember { mutableStateOf<IntArray?>(null) }
    // El nombre que se propone al guardar una copia (decision 263); null = cerrado.
    var nombreDeCopia by remember { mutableStateOf<String?>(null) }
    // Las notas del mazo, abiertas (decision 714); null = cerrado.
    var notasAbiertas by remember { mutableStateOf<String?>(null) }
    var mostrarImportar by remember { mutableStateOf(false) }
    var mostrarAcciones by remember { mutableStateOf(false) }
    var mostrarCurva by remember { mutableStateOf(false) }
    // Sube cada vez que cambia una estrella: la estrella no cambia el mazo, asi
    // que sin esto la busqueda del catalogo no se repetia y la fila seguia
    // pintando la de antes.
    var favoritasCambiadas by remember { mutableStateOf(0) }
    // El autovender de la carta ampliada se toca SIN cerrarla (decision 367),
    // y el catalogo se refresca al cerrarla: refrescarlo con el carrusel
    // abierto podria cambiar a que carta apunta cada numero de la serie.
    var autoventaTocada by remember { mutableStateOf(false) }
    val ampliacionAbierta = Zoom.carta != null
    LaunchedEffect(ampliacionAbierta) {
        if (!ampliacionAbierta && autoventaTocada) {
            autoventaTocada = false
            favoritasCambiadas++
        }
    }
    // AUTOVENDER (decision 223): las acciones de una carta, y el "lo filtrado".
    var autoventaDe by remember { mutableStateOf<Pair<String, List<DeckEditorBridge.AccionDeCatalogo>>?>(null) }
    var planAutoventa by remember { mutableStateOf<DeckEditorBridge.PlanAutoventa?>(null) }
    var selectorDeArte by remember { mutableStateOf<Pair<String, List<DeckEditorBridge.Impresion>>?>(null) }
    // Cuantas copias de esa impresion hay, y a cuantas se les cambia (decision 244).
    var copiasDelArte by remember { mutableIntStateOf(1) }
    var copiasACambiar by remember { mutableIntStateOf(1) }
    // "Mis artes / Todos" de la Quest (decision 379): de fabrica, los tuyos.
    var todosLosArtes by remember { mutableStateOf(false) }
    var arteAbiertoDe by remember { mutableStateOf<Pair<Int, Boolean>?>(null) }
    var arteDelBanquillo by remember { mutableStateOf(false) }
    // El arte de las fichas que crea esa carta (decision 854).
    var fichasDeLaCarta by remember { mutableStateOf<List<DeckEditorBridge.FichaDeCarta>>(emptyList()) }
    var artesDeFicha by remember { mutableStateOf<Pair<DeckEditorBridge.FichaDeCarta, List<DeckEditorBridge.Impresion>>?>(null) }
    val abrirFicha: (DeckEditorBridge.FichaDeCarta) -> Unit = { f ->
        DeckEditorBridge.artesDeFicha(f.guion) { artesDeFicha = f to it }
    }
    LaunchedEffect(Zoom.carta == null) {
        val f = artesDeFicha?.first
        if (Zoom.carta == null && f != null) {
            DeckEditorBridge.trasAmpliarFicha { r, lista ->
                retrato = r
                if (artesDeFicha != null) artesDeFicha = f to lista
            }
        }
    }

    // CAMBIAR EL ARTE de una carta del mazo.  Se ofrece desde la ampliacion y
    // no con un boton por fila: en un movil la fila ya lleva "-" y "+", y el
    // arte se elige MIRANDO la carta, que es justo lo que ensenya el zoom.
    val abrirArte: (Int, Boolean, Boolean, Boolean) -> Unit = { id, deMando, todos, banquillo ->
        DeckEditorBridge.fichasDe(id, deMando, banquillo) { fichas -> fichasDeLaCarta = fichas }
        DeckEditorBridge.impresionesDe(id, deMando, todos, banquillo) { nombre, lista, copias ->
            copiasDelArte = copias
            copiasACambiar = copias
            todosLosArtes = todos
            arteAbiertoDe = id to deMando
            arteDelBanquillo = banquillo
            // En la Quest se abre aunque solo tengas un arte: con "Todos" se
            // puede elegir uno que no tienes.
            // Y con uno solo tambien, si la carta crea fichas: desde aqui se
            // elige el arte de ellas (decision 854).
            if (lista.isEmpty() ||
                (lista.size <= 1 && !DeckEditorBridge.permiteArtesDeseados() && fichasDeLaCarta.isEmpty())
            ) {
                mensaje = if (nombre.isBlank()) tr("Esa carta ya no est\u00e1 en el mazo.")
                else tr("No hay otro arte de {0} para elegir.", nombre)
            } else {
                selectorDeArte = nombre to lista
            }
        }
    }
    val abrirSelectorDeArte: (Int, Boolean) -> Unit = { id, deMando -> abrirArte(id, deMando, false, false) }
    val abrirArteDelBanquillo: (Int) -> Unit = { id -> abrirArte(id, false, false, true) }

    LaunchedEffect(clave) { abrir { retrato = it } }
    // Se libera el editor al salir, se haya guardado o no: la sesion siguiente
    // (nuevo mazo, u otro) no puede heredar un DeckEditor de otro mazo.
    DisposableEffect(Unit) { onDispose { DeckEditorBridge.cerrar() } }

    // El comandante decide que carta cabe (identidad de color): al cambiarlo,
    // la busqueda se repite sola en vez de dejar en pantalla resultados que ya
    // no serian legales.  Cambiar de pagina ("cargar mas") tambien pasa por
    // aqui: es la misma busqueda con un limite mas alto.  Y `modo` va en las
    // claves aunque el cuerpo ya lo compruebe: sin el, volver de la pestanya
    // "Comandante" a "Cartas" SIN tocar el texto no volvia a buscar - Compose
    // no reejecuta un efecto cuyas claves no han cambiado - y se quedaban
    // ensenyando resultados de la busqueda de antes de cambiar de pestanya.
    // Y el MAZO tambien: cada fila del catalogo lleva cuantas quedan y si
    // caben mas, y eso cambia al anyadir o quitar.  Sin esta clave, en un
    // sellado la carta que te acabas de llevar seguia diciendo "x1" y sin
    // atenuar - en la vista visual, indistinguible de una que no has tocado.
    // El orden elegido solo vale si este editor lo tiene: "precio" en un mazo
    // de Commander no significa nada, y ahi se ordena por nombre SIN olvidar
    // lo elegido, que vuelve en cuanto se abra otra vez la Aventura.
    val orden = retrato?.ordenes?.let { if (ordenElegido in it) ordenElegido else null }
        ?: DeckEditorBridge.Orden.NOMBRE
    LaunchedEffect(busqueda, filtros, limite, retrato?.comandantes, modo, retrato?.grupos, favoritasCambiadas, orden, ordenInvertido, grupoElegido, retrato?.verTodas) {
        delay(150) // no se dispara una busqueda por cada letra tecleada
        if (modo == ModoBusqueda.CARTAS) {
            DeckEditorBridge.buscarCartas(busqueda, filtros, orden, ordenInvertido, grupoElegido, limite) { filas, total ->
                resultados = filas
                totalResultados = total
            }
        }
    }
    // Con `limite`, como el catalogo: "Cargar mas" tambien en los comandantes.
    LaunchedEffect(busqueda, modo, filtros, limite) {
        delay(150)
        if (modo == ModoBusqueda.COMANDANTE) {
            DeckEditorBridge.buscarComandantes(busqueda, filtros, limite) { filas, mas ->
                comandantesCandidatos = filas
                hayMasCandidatos = mas
            }
        }
    }
    // El hechizo insignia va por su propia busqueda: el motor lo contesta con
    // otra pregunta (`canBeSignatureSpell`, o sea instantaneo o conjuro) y no
    // con la de comandante, que en Oathbreaker son planeswalkers.
    LaunchedEffect(busqueda, modo, filtros, limite) {
        delay(150)
        if (modo == ModoBusqueda.HECHIZO) {
            DeckEditorBridge.buscarHechizosInsignia(busqueda, filtros, limite) { filas, mas ->
                hechizosCandidatos = filas
                hayMasCandidatos = mas
            }
        }
    }

    val actual = retrato
    // ATRAS, LO MISMO QUE «< VOLVER» (decision 961): cierra lo que haya abierto y, si
    // no hay nada, sale preguntando si hay cambios.  Antes no hacia nada, y en los
    // mazos del menu se iba de la aplicacion con el mazo a medias.
    androidx.activity.compose.BackHandler(enabled = Zoom.carta == null) {
        when {
            mensaje != null -> mensaje = null
            panelInfo != null -> panelInfo = null
            confirmarSalida -> confirmarSalida = false
            confirmarActualizar -> confirmarActualizar = false
            confirmarBorrado -> confirmarBorrado = false
            confirmarMontarSolo -> confirmarMontarSolo = false
            confirmarLimpieza != null -> confirmarLimpieza = null
            confirmarFaltan != null -> confirmarFaltan = null
            planAutoventa != null -> planAutoventa = null
            completarHasta != null -> completarHasta = null
            nombreDeCopia != null -> nombreDeCopia = null
            notasAbiertas != null -> notasAbiertas = null
            artesDelMazo != null -> artesDelMazo = null
            mostrarImportar -> mostrarImportar = false
            mostrarAcciones -> mostrarAcciones = false
            mostrarCurva -> mostrarCurva = false
            mostrarFiltros -> mostrarFiltros = false
            guardando || actual == null -> Unit
            actual.sinGuardar -> confirmarSalida = true
            else -> onVolver()
        }
    }
    val aLaDerecha = remember { Ajustes.leerBool(EDITOR_A_LA_DERECHA, false) }

    Box(Modifier.fillMaxSize().background(Neo.Mesa)) {
        if (actual == null) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(tr("Abriendo el editor..."), color = Neo.TextoSuave, style = MaterialTheme.typography.bodyLarge)
            }
        } else {
            Column(Modifier.fillMaxSize()) {
                Cabecera(
                    retrato = actual,
                    guardando = guardando,
                    onVolver = { if (actual.sinGuardar) confirmarSalida = true else onVolver() },
                    onRenombrar = if (sePuedeRenombrar) { { DeckEditorBridge.renombrar(it) { r -> retrato = r } } } else null,
                    onAcciones = { mostrarAcciones = true },
                    onGuardar = {
                        guardando = true
                        DeckEditorBridge.guardar { ok, motivo ->
                            guardando = false
                            if (ok) onGuardado(DeckEditorBridge.claveGuardada(actual.nombreMazo))
                            else mensaje = motivo
                        }
                    },
                )

                // En vertical (decision 281), el catalogo y el mazo son dos
                // pestanyas a todo el ancho: lado a lado cada uno se quedaba
                // con ~200 dp y no se leia ninguno.
                DosPaneles(
                    etiquetas = tr("Cat\u00e1logo") to tr("Mazo ({0})", actual.cartasPrincipal),
                    modifier = Modifier.fillMaxWidth().weight(1f),
                    pesoIzquierda = 0.52f,
                    pesoDerecha = 0.48f,
                    separacion = 0.dp,
                    pestanyasALaDerecha = aLaDerecha,
                    izquierda = {
                    ColumnaCatalogo(
                        aLaDerecha = aLaDerecha,
                        modifier = Modifier.fillMaxSize(),
                        usaComandante = actual.usaComandante,
                        usaHechizoInsignia = actual.usaHechizoInsignia,
                        mundo = actual.mundo,
                        puedeVerTodas = actual.puedeVerTodas,
                        verTodas = actual.verTodas,
                        cambiandoVista = cambiandoVista,
                        onVerTodas = { on ->
                            // La primera vez son ~33.000 cartas que indexar: en un
                            // movil, segundos.  Sin aviso parecia que no hacia nada.
                            cambiandoVista = true
                            DeckEditorBridge.verTodasLasCartas(on) { retrato = it; limite = 60; cambiandoVista = false }
                        },
                        modo = modo,
                        onModo = { modo = it; limite = 60 },
                        busqueda = busqueda,
                        onBusqueda = { busqueda = it; limite = 60 },
                        filtros = filtros,
                        onFiltros = {
                            if (it.ocultarPuestas != filtros.ocultarPuestas) {
                                Ajustes.escribirBool(OCULTAR_PUESTAS, it.ocultarPuestas)
                            }
                            filtros = it
                            limite = 60
                        },
                        orden = orden,
                        ordenInvertido = ordenInvertido,
                        onAbrirOrden = { mostrarOrden = true },
                        grupo = grupoElegido,
                        onAbrirGrupos = { mostrarGrupos = true },
                        mostrarFiltros = mostrarFiltros,
                        onMostrarFiltros = { mostrarFiltros = !mostrarFiltros },
                        resultados = resultados,
                        totalResultados = totalResultados,
                        hayMas = if (modo == ModoBusqueda.CARTAS) totalResultados > resultados.size else hayMasCandidatos,
                        onCargarMas = { limite += 60 },
                        comandantesCandidatos = comandantesCandidatos,
                        hechizosCandidatos = hechizosCandidatos,
                        vista = vistaCatalogo,
                        onVista = { vistaCatalogo = it; guardarVista(VISTA_CATALOGO, it) },
                        onAnyadirCarta = { id ->
                            DeckEditorBridge.anyadirDelCatalogo(id) { r, motivo ->
                                retrato = r
                                mensaje = motivo
                            }
                        },
                        // Ahora avisa de que se ha tocado el autovender de una
                        // carta ampliada (decision 367); antes abria un dialogo.
                        onAutovender = if (DeckEditorBridge.autoventa) {
                            { _ -> autoventaTocada = true }
                        } else null,
                        onQuitarCarta = { id ->
                            DeckEditorBridge.quitarDelCatalogo(id) { r, motivo ->
                                retrato = r
                                mensaje = motivo
                            }
                        },
                        onFavorita = { id ->
                            DeckEditorBridge.alternarFavorita(id, delMazo = false) { r ->
                                retrato = r
                                favoritasCambiadas++
                            }
                        },
                        onElegirComandante = { id ->
                            DeckEditorBridge.elegirComandante(id) { r, motivo ->
                                retrato = r
                                mensaje = motivo
                                if (motivo == null) modo = ModoBusqueda.CARTAS
                            }
                        },
                        onElegirHechizo = { id ->
                            DeckEditorBridge.elegirHechizoInsignia(id) { r, motivo ->
                                retrato = r
                                mensaje = motivo
                                if (motivo == null) modo = ModoBusqueda.CARTAS
                            }
                        },
                    )
                    },
                    derecha = {
                    ColumnaMazo(
                        modifier = Modifier.fillMaxSize(),
                        retrato = actual,
                        vista = vistaMazo,
                        onVista = { vistaMazo = it; guardarVista(VISTA_MAZO, it) },
                        onQuitarComandante = { id ->
                            DeckEditorBridge.quitarComandante(id) { retrato = it }
                        },
                        onCambiarArte = abrirSelectorDeArte,
                        onArteBanquillo = abrirArteDelBanquillo,
                        onBanquillo = { id, alMazo ->
                            DeckEditorBridge.tocarBanquillo(id, alMazo) { retrato = it }
                        },
                        onAlBanquillo = { id -> DeckEditorBridge.alBanquillo(id) { retrato = it } },
                        onPortada = { id -> DeckEditorBridge.alternarPortada(id) { retrato = it } },
                        onFoil = { id ->
                            DeckEditorBridge.alternarFoil(id) { r, motivo ->
                                retrato = r
                                mensaje = motivo
                            }
                        },
                        onFoilMando = { id ->
                            DeckEditorBridge.alternarFoilDeMando(id) { r, motivo ->
                                retrato = r
                                mensaje = motivo
                            }
                        },
                        onMas = { id ->
                            DeckEditorBridge.anyadirCopiaDelMazo(id) { r, motivo ->
                                retrato = r
                                mensaje = motivo
                            }
                        },
                        onMenos = { id ->
                            DeckEditorBridge.quitarDelMazo(id, 1) { retrato = it }
                        },
                        onFavorita = { id ->
                            DeckEditorBridge.alternarFavorita(id, delMazo = true) { r ->
                                retrato = r
                                favoritasCambiadas++
                            }
                        },
                        onVerCurva = { mostrarCurva = true },
                        onAbrirOrden = { mostrarOrdenMazo = true },
                    )
                    },
                )
            }
        }

        if (mostrarImportar) {
            ImportarEnEditorDialog(
                onCerrar = { mostrarImportar = false },
                onImportado = { resumen ->
                    mostrarImportar = false
                    retrato = resumen.retrato
                    resumen.resumen()?.let { panelInfo = tr("Mazo importado") to it }
                },
            )
        }

        selectorDeArte?.let { (nombre, impresiones) ->
            SelectorDeArte(
                titulo = tr("Arte de {0}", nombre),
                ayuda = if (todosLosArtes) tr("Puedes elegir un arte que no tienes: se guarda, pero esas copias no se juegan hasta que lo consigas (en un sobre o con el cambio de arte de la tienda).")
                    else if (copiasDelArte > 1) tr("Elige con qué arte quieres llevarla y a cuántas copias se lo pones.")
                    else tr("{0} artes. Toca uno: cambia todas las copias del mazo.", impresiones.size),
                impresiones = impresiones,
                onCancelar = { selectorDeArte = null },
                extra = fichasDeLaCarta.firstOrNull()?.let { f ->
                    forge.neo.NeoText.get("tokenArt.action") to {
                        selectorDeArte = null
                        abrirFicha(f)
                    }
                },
                cabecera = if (copiasDelArte <= 1 && !DeckEditorBridge.permiteArtesDeseados()) null else {
                    {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (DeckEditorBridge.permiteArtesDeseados()) {
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    BotonPlano(tr("Mis artes"), resaltado = !todosLosArtes) {
                                        arteAbiertoDe?.let { (id, deMando) -> if (todosLosArtes) abrirArte(id, deMando, false, arteDelBanquillo) }
                                    }
                                    BotonPlano(tr("Todos"), resaltado = todosLosArtes) {
                                        arteAbiertoDe?.let { (id, deMando) -> if (!todosLosArtes) abrirArte(id, deMando, true, arteDelBanquillo) }
                                    }
                                }
                            }
                            if (copiasDelArte > 1) {
                                ContadorDeCopias(copiasACambiar, copiasDelArte) { copiasACambiar = it }
                            }
                        }
                    }
                },
                onElegir = { id ->
                    selectorDeArte = null
                    DeckEditorBridge.elegirImpresion(id, copiasACambiar) { r, motivo ->
                        retrato = r
                        mensaje = motivo
                    }
                },
            )
        }

        artesDeFicha?.let { (ficha, artes) ->
            SelectorDeArte(
                titulo = forge.neo.NeoText.get("tokenArt.title", ficha.nombre),
                ayuda = forge.neo.NeoText.get("tokenArt.hint") + " " + forge.neo.NeoText.get("tokenArt.hint.touch"),
                impresiones = artes,
                onCancelar = { artesDeFicha = null },
                cerrar = forge.neo.NeoText.get("common.close"),
                cabecera = if (fichasDeLaCarta.size <= 1) null else {
                    {
                        Row(
                            Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            fichasDeLaCarta.forEach { f ->
                                BotonPlano(f.nombre, resaltado = f.guion == ficha.guion) { abrirFicha(f) }
                            }
                        }
                    }
                },
                // Elegir no cierra: una carta puede crear varias fichas.
                onElegir = { id ->
                    DeckEditorBridge.elegirArteDeFicha(id) { r, lista ->
                        retrato = r
                        if (artesDeFicha != null) artesDeFicha = ficha to lista
                    }
                },
            )
        }

        if (mostrarAcciones && actual != null) {
            // LAS ACCIONES DEL MAZO, en un menu y no en una fila fija (itch.io,
            // 28-09-2026): *"if we use small phone that thing already taking
            // half of the screen"*.  Eran 46 dp de alto - el 12% de un movil en
            // horizontal - para botones que se pulsan una vez por mazo.  Van
            // CON SU NOMBRE y no como iconos sueltos: "Limpiar" o "Montar solo"
            // no tienen un dibujo que se entienda sin leerlo.
            val cerrar = { mostrarAcciones = false }
            MenuDeAcciones(
                onCerrar = cerrar,
                acciones = buildList {
                    if (actual.comandantes.isNotEmpty() && !actual.esLimitado) {
                        add(Accion(tr("Rellenar autom\u00e1tico")) {
                            cerrar()
                            DeckEditorBridge.rellenarAutomatico { r, motivo -> retrato = r; mensaje = motivo }
                        })
                    }
                    // COMPLETAR (decision 677): no quita nada, asi que no pregunta si
                    // seguir; en la Quest pregunta HASTA CUANTAS, 40 o 60 (decision 680).
                    if (actual.puedeCompletar) {
                        add(Accion(forge.neo.NeoText.get("deck.complete")) {
                            cerrar()
                            DeckEditorBridge.tamanosCompletar { t ->
                                if (t.size > 1) completarHasta = t
                                else DeckEditorBridge.completar { r, motivo -> retrato = r; mensaje = motivo }
                            }
                        })
                    }
                    if (actual.puedeMontarSolo) {
                        add(Accion(tr("Montar solo")) {
                            cerrar()
                            // Con el principal vacio no hay nada que perder; si no,
                            // se pregunta, porque lo montado a mano vuelve a la banda.
                            if (actual.cartasPrincipal > 0) confirmarMontarSolo = true
                            else DeckEditorBridge.montarSolo { r, motivo -> retrato = r; mensaje = motivo }
                        })
                    }
                    // AUTOVENDER LO FILTRADO (decision 223): solo en la Aventura.
                    if (DeckEditorBridge.autoventa) {
                        add(Accion(tr("Autovender lo filtrado")) {
                            cerrar()
                            DeckEditorBridge.planAutoventa { plan ->
                                if (plan == null || plan.copias == 0) {
                                    mensaje = tr("Con este filtro no hay nada que autovender: lo que hay en tus mazos no se vende.")
                                } else planAutoventa = plan
                            }
                        })
                    }
                    // LAS BASICAS (decision 262): con varios Landscape Sketchbook de la
                    // Aventura, de que edicion salen las cinco del catalogo.  Una
                    // entrada por edicion, con la que va marcada.
                    val ediciones = DeckEditorBridge.edicionesDeBasicas
                    if (ediciones.size > 1) {
                        ediciones.forEach { e ->
                            add(Accion(tr("Tierras básicas de: {0}", e.nombre) + if (e.elegida) "  ✓" else "") {
                                cerrar()
                                DeckEditorBridge.elegirEdicionDeBasicas(e.codigo) { favoritasCambiadas++ }
                            })
                        }
                    }
                    add(Accion(tr("Limpiar")) {
                        cerrar()
                        DeckEditorBridge.cartasIlegales { nombres ->
                            if (nombres.isEmpty()) mensaje = tr("El mazo ya est\u00e1 limpio: nada que quitar.")
                            else confirmarLimpieza = nombres
                        }
                    })
                    // Las que no tienes, de golpe (decision 373): la salida de quien
                    // ha importado una lista en la Quest y quiere jugar con lo suyo.
                    if (actual.faltan > 0) {
                        add(Accion(forge.neo.NeoText.get("deck.removeMissing") + " (" + actual.faltan + ")") {
                            cerrar()
                            DeckEditorBridge.cartasQueFaltan { nombres ->
                                if (nombres.isNotEmpty()) confirmarFaltan = nombres
                            }
                        })
                        // Y la lista de lo que falta, para copiarla (decision 415).
                        add(Accion(forge.neo.NeoText.get("deck.exportMissing") + " (" + actual.faltan + ")") {
                            cerrar()
                            DeckEditorBridge.exportarLoQueFalta { texto ->
                                panelInfo = forge.neo.NeoText.get("deck.exportMissing.title") to texto
                            }
                        })
                    }
                    // Todo el mazo foil de golpe (decision 206).
                    if (actual.banquillo.isNotEmpty()) {
                        add(Accion(tr("Vaciar el banquillo ({0})", actual.banquillo.sumOf { it.cantidad }), destructiva = true) {
                            cerrar()
                            DeckEditorBridge.vaciarBanquillo { retrato = it }
                        })
                    }
                    // Reglas de la casa (decision 470): solo en las partidas libres.
                    if (actual.permiteReglasCasa) {
                        add(Accion(forge.neo.NeoText.get(if (actual.reglasCasa) "deck.houseRules.on" else "deck.houseRules")) {
                            cerrar()
                            DeckEditorBridge.alternarReglasCasa { retrato = it }
                            mensaje = forge.neo.NeoText.get("deck.houseRules.tip")
                        })
                    }
                    add(Accion(if (actual.todoFoil) tr("Quitar el foil a todas") else tr("Todas foil")) {
                        cerrar()
                        DeckEditorBridge.ponerTodoFoil { r, motivo -> retrato = r; mensaje = motivo }
                    })
                    // EL ARTE DE TODO EL MAZO (decision 874): donde los artes son libres.
                    if (actual.arteDeGolpe) {
                        add(Accion(forge.neo.NeoText.get("deckArt.title")) {
                            cerrar()
                            DeckEditorBridge.artesDelMazo { artesDelMazo = it }
                        })
                    }
                    // GUARDAR UNA COPIA (decision 263): artes y foil incluidos.
                    if (DeckEditorBridge.copiable) {
                        add(Accion(tr("Guardar una copia")) {
                            cerrar()
                            DeckEditorBridge.nombreDeCopia { nombreDeCopia = it }
                        })
                    }
                    // NOTAS (decision 714): las del menu "Mas..." de los mazos, tambien aqui.
                    if (DeckEditorBridge.conNotas) {
                        add(Accion(tr("Notas")) {
                            cerrar()
                            DeckEditorBridge.notas { notasAbiertas = it }
                        })
                    }
                    add(Accion(tr("Importar")) { cerrar(); mostrarImportar = true })
                    if (actual.enlace != null) {
                        add(Accion(forge.neo.NeoText.get("deck.updateFromUrl")) { cerrar(); confirmarActualizar = true })
                    }
                    add(Accion(tr("Exportar")) {
                        cerrar()
                        DeckEditorBridge.exportarComoTexto(Ajustes.leerBool(EXPORTAR_CON_EDICION, false)) { texto ->
                            panelInfo = tr("Exportar mazo") to texto
                        }
                    })
                    if (!actual.esNuevo && sePuedeBorrar) {
                        add(Accion(tr("Borrar"), destructiva = true) { cerrar(); confirmarBorrado = true })
                    }
                },
            )
        }

        if (mostrarCurva && actual != null) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(Neo.Mesa.copy(alpha = 0.85f))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = { mostrarCurva = false },
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Box(Modifier.widthIn(max = 420.dp).padding(16.dp)) {
                    CurvaDeManaPanel(actual, opaco = true)
                }
            }
        }

        if (mostrarOrden && actual != null) {
            MenuDeOrden(
                ordenes = actual.ordenes,
                actual = orden,
                invertido = ordenInvertido,
                onCerrar = { mostrarOrden = false },
                onElegir = { o ->
                    mostrarOrden = false
                    // EL MISMO OTRA VEZ LE DA LA VUELTA (decision 218; itch.io:
                    // *"usually when you tapping the sort category again it will
                    // change from ascending to decending"*).  Otro orden empieza
                    // al derecho, como una columna de tabla.
                    ordenInvertido = if (o == orden) !ordenInvertido else false
                    ordenElegido = o
                    Ajustes.escribir(ORDEN_CATALOGO, o.name)
                    Ajustes.escribirBool(ORDEN_INVERTIDO, ordenInvertido)
                    limite = 60
                },
            )
        }
        if (mostrarGrupos) {
            MenuDeGrupos(
                actual = grupoElegido,
                onCerrar = { mostrarGrupos = false },
                onElegir = { g ->
                    mostrarGrupos = false
                    grupoElegido = g
                    Ajustes.escribir(GRUPO_CATALOGO, g.name)
                    limite = 60
                },
            )
        }
        if (mostrarOrdenMazo && actual != null) {
            MenuDeOrden(
                ordenes = actual.ordenesDelMazo,
                actual = actual.ordenMazo,
                invertido = actual.mazoInvertido,
                titulo = tr("Ordenar el mazo por"),
                onCerrar = { mostrarOrdenMazo = false },
                onElegir = { o ->
                    mostrarOrdenMazo = false
                    val invertido = if (o == actual.ordenMazo) !actual.mazoInvertido else false
                    DeckEditorBridge.ordenarMazo(o, invertido) { retrato = it }
                },
            )
        }

        Aviso(mensaje) { mensaje = null }

        panelInfo?.let { (titulo, texto) ->
            ConfirmarPanel(
                titulo = titulo,
                texto = texto,
                textoAceptar = tr("Cerrar"),
                textoCopiar = if (titulo == tr("Exportar mazo") ||
                    titulo == forge.neo.NeoText.get("deck.exportMissing.title")) texto else null,
                colorAceptar = Neo.Acento,
                onCancelar = { panelInfo = null },
                onAceptar = { panelInfo = null },
                // CON EDICION Y NUMERO (decision 654; Discord, 07-11-2026): solo
                // al exportar el mazo.  Se recuerda, igual que en el escritorio.
                extra = if (titulo != tr("Exportar mazo")) null else {
                    {
                        var conEdicion by remember { mutableStateOf(Ajustes.leerBool(EXPORTAR_CON_EDICION, false)) }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            androidx.compose.material3.Checkbox(
                                checked = conEdicion,
                                onCheckedChange = { on ->
                                    conEdicion = on
                                    Ajustes.escribirBool(EXPORTAR_CON_EDICION, on)
                                    DeckEditorBridge.exportarComoTexto(on) { t -> panelInfo = tr("Exportar mazo") to t }
                                },
                            )
                            Text(
                                forge.neo.NeoText.get("deck.export.printings"),
                                color = Neo.TextoSuave,
                                fontSize = 13.sp,
                            )
                        }
                    }
                },
            )
        }

        if (confirmarSalida) {
            ConfirmarPanel(
                titulo = tr("Salir sin guardar"),
                texto = tr("Hay cambios sin guardar en \u00ab{0}\u00bb. Se perder\u00e1n.", actual?.nombreMazo ?: ""),
                textoAceptar = tr("Salir sin guardar"),
                onCancelar = { confirmarSalida = false },
                onAceptar = { confirmarSalida = false; onVolver() },
            )
        }
        if (confirmarActualizar) {
            val enlace = actual?.enlace.orEmpty()
            ConfirmarPanel(
                titulo = forge.neo.NeoText.get("deck.updateFromUrl.title"),
                texto = forge.neo.NeoText.get("deck.updateFromUrl.ask", enlace),
                textoAceptar = forge.neo.NeoText.get("deck.updateFromUrl.yes"),
                onCancelar = { confirmarActualizar = false },
                onAceptar = {
                    confirmarActualizar = false
                    mensaje = forge.neo.NeoText.get("deck.import.url.working")
                    DeckEditorBridge.importarEnEditor(enlace, reemplazar = true) { resumen, motivo ->
                        if (resumen != null) {
                            mensaje = null
                            retrato = resumen.retrato
                            resumen.resumen()?.let { panelInfo = tr("Mazo importado") to it }
                        } else {
                            mensaje = motivo
                        }
                    }
                },
            )
        }
        if (confirmarBorrado) {
            ConfirmarPanel(
                titulo = tr("Borrar mazo"),
                texto = tr("Se borrar\u00e1 \u00ab{0}\u00bb para siempre.", actual?.nombreMazo ?: ""),
                textoAceptar = tr("Borrar"),
                onCancelar = { confirmarBorrado = false },
                onAceptar = {
                    confirmarBorrado = false
                    DeckEditorBridge.borrar { onBorrado() }
                },
            )
        }
        planAutoventa?.let { plan ->
            ConfirmarPanel(
                titulo = tr("\u00bfAutovender lo filtrado?"),
                texto = tr("{0} copias de {1} cartas, por {2} de oro. Se venden solas la pr\u00f3xima vez que entres en una tienda donde se pueda vender. Lo que est\u00e1 en tus mazos no se toca.",
                    plan.copias, plan.cartas, miles(plan.oro)),
                textoAceptar = tr("Autovender"),
                onCancelar = { planAutoventa = null },
                onAceptar = {
                    planAutoventa = null
                    DeckEditorBridge.ejecutarAutoventa(plan) {
                        favoritasCambiadas++
                        mensaje = tr("Marcadas para autovender: se venden en la pr\u00f3xima tienda.")
                    }
                },
            )
        }
        autoventaDe?.let { (nombre, acciones) ->
            DialogoDeAutoventa(
                nombre = nombre,
                acciones = acciones,
                onCerrar = { autoventaDe = null },
                onElegir = { accion ->
                    autoventaDe = null
                    DeckEditorBridge.hacerAccion(accion) { favoritasCambiadas++ }
                },
            )
        }
        nombreDeCopia?.let { inicial ->
            DialogoDeNombre(
                titulo = tr("Guardar una copia"),
                inicial = inicial,
                marcador = tr("Nombre del mazo"),
                onCerrar = { nombreDeCopia = null },
                onAceptar = { nombre, error ->
                    DeckEditorBridge.guardarCopia(nombre) { r, motivo ->
                        if (motivo != null) {
                            error(motivo)
                        } else {
                            retrato = r
                            nombreDeCopia = null
                            mensaje = tr("Ahora estás editando «{0}». El original se queda como estaba.", r.nombreMazo)
                        }
                    }
                },
            )
        }
        notasAbiertas?.let { inicial ->
            DialogoDeNotas(
                titulo = tr("Notas") + " · " +(retrato?.nombreMazo ?: ""),
                inicial = inicial,
                onCerrar = { notasAbiertas = null },
                onGuardar = { texto, _ ->
                    DeckEditorBridge.ponerNotas(texto) { r ->
                        retrato = r
                        notasAbiertas = null
                    }
                },
            )
        }
        completarHasta?.let { t ->
            val hasta: (Int) -> Unit = { n ->
                completarHasta = null
                DeckEditorBridge.completar(n) { r, motivo -> retrato = r; mensaje = motivo }
            }
            ConfirmarPanel(
                titulo = forge.neo.NeoText.get("deck.complete"),
                texto = forge.neo.NeoText.get("deck.complete.ask", t.first(), t.last()),
                textoAceptar = forge.neo.NeoText.get("deck.complete.size", t.last()),
                colorAceptar = Neo.Acento,
                onCancelar = { completarHasta = null },
                onAceptar = { hasta(t.last()) },
                extra = {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        for (n in t.dropLast(1)) {
                            BotonPlano(forge.neo.NeoText.get("deck.complete.size", n)) { hasta(n) }
                        }
                    }
                },
            )
        }
        if (confirmarMontarSolo) {
            ConfirmarPanel(
                titulo = tr("Sustituir el mazo"),
                texto = tr("Ya tienes {0} cartas en el mazo. Vuelven a tu pool y el motor monta un mazo de {1} con \u00e9l.", actual?.cartasPrincipal ?: 0,
                    if (actual?.usaComandante == true) 60 else 40),
                textoAceptar = tr("Montar solo"),
                onCancelar = { confirmarMontarSolo = false },
                onAceptar = {
                    confirmarMontarSolo = false
                    DeckEditorBridge.montarSolo { r, motivo -> retrato = r; mensaje = motivo }
                },
            )
        }
        artesDelMazo?.let { artes ->
            CambiarTodoElArte(artes, onCerrar = { artesDelMazo = null }) { r ->
                artesDelMazo = null
                retrato = r
            }
        }
        confirmarFaltan?.let { nombres ->
            ConfirmarPanel(
                titulo = forge.neo.NeoText.get("deck.removeMissing"),
                texto = (actual?.faltan ?: nombres.size).let { n ->
                    if (n == 1) forge.neo.NeoText.get("deck.removeMissing.askOne") else forge.neo.NeoText.get("deck.removeMissing.ask", n)
                } + "\n" +
                    nombres.take(12).joinToString("\n") +
                    (if (nombres.size > 12) "\n... " + tr("y {0} m\u00e1s", nombres.size - 12) else ""),
                textoAceptar = tr("Quitarlas"),
                onCancelar = { confirmarFaltan = null },
                onAceptar = {
                    confirmarFaltan = null
                    DeckEditorBridge.quitarLoQueFalta { retrato = it }
                },
            )
        }
        confirmarLimpieza?.let { nombres ->
            ConfirmarPanel(
                titulo = tr("Limpiar mazo"),
                texto = tr("Se quitar\u00e1n {0} cartas que no caben:", nombres.size) + "\n" +
                    nombres.take(12).joinToString("\n") +
                    (if (nombres.size > 12) "\n... " + tr("y {0} m\u00e1s", nombres.size - 12) else ""),
                textoAceptar = tr("Quitarlas"),
                onCancelar = { confirmarLimpieza = null },
                onAceptar = {
                    confirmarLimpieza = null
                    DeckEditorBridge.limpiar { retrato = it }
                },
            )
        }
    }
}

@Composable
private fun Cabecera(
    retrato: DeckEditorBridge.Retrato,
    guardando: Boolean,
    onVolver: () -> Unit,
    onRenombrar: ((String) -> Unit)?,
    onAcciones: () -> Unit,
    onGuardar: () -> Unit,
) {
    // UNA SOLA FILA.  Rellenar, limpiar, importar, exportar y borrar viven en
    // el menu "Mazo" (ver MenuDeAcciones): la fila de debajo que ocupaban se
    // la quedan las dos columnas.
    // En vertical (decision 281) los botones bajan a su fila: ver CabeceraAdaptable.
    val estrecha = LocalPantallaEstrecha.current
    CabeceraAdaptable(
        Modifier.fillMaxWidth().padding(horizontal = if (estrecha) 12.dp else 20.dp, vertical = 8.dp),
        inicio = {
        BotonPlano(tr("< Volver"), habilitado = !guardando, onPulsar = onVolver)
        Spacer(Modifier.width(if (estrecha) 10.dp else 16.dp))

        Column(Modifier.weight(1f)) {
            if (onRenombrar != null) NombreEditable(retrato.nombreMazo, onRenombrar)
            else Text(retrato.nombreMazo, color = Neo.Texto, maxLines = 1, overflow = TextOverflow.Ellipsis,
                style = TextStyle(fontSize = 20.sp, fontWeight = FontWeight.SemiBold))
            Spacer(Modifier.height(2.dp))
            Text(
                subtitulo(retrato),
                color = if (retrato.problema == null) Neo.TextoSuave else Neo.Aviso,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = if (estrecha) 2 else 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        },
    ) {
        if (!estrecha) Spacer(Modifier.width(12.dp))
        BotonPlano(tr("Mazo") + " \u25be", habilitado = !guardando, onPulsar = onAcciones)
        Spacer(Modifier.width(8.dp))
        BotonGrande(
            texto = if (guardando) tr("Guardando...") else tr("Guardar"),
            habilitado = !guardando && retrato.puedeGuardar,
            onPulsar = onGuardar,
        )
    }
}

private class Accion(val texto: String, val destructiva: Boolean = false, val hacer: () -> Unit)

/** El menu "Mazo": lo que se usa una vez por mazo, colgando del boton, arriba a la derecha. */
@Composable
private fun MenuDeAcciones(onCerrar: () -> Unit, acciones: List<Accion>) {
    Box(
        Modifier
            .fillMaxSize()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onCerrar,
            ),
        contentAlignment = Alignment.TopEnd,
    ) {
        Column(
            Modifier
                .padding(top = 56.dp, end = 20.dp)
                .widthIn(min = 200.dp, max = 280.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(Neo.Panel)
                .border(1.dp, Neo.Borde, RoundedCornerShape(10.dp))
                .verticalScroll(rememberScrollState())
                .padding(vertical = 6.dp),
        ) {
            acciones.forEach { accion ->
                Text(
                    accion.texto,
                    color = if (accion.destructiva) Neo.Aviso else Neo.Texto,
                    style = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.Medium),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(onClick = accion.hacer)
                        .padding(horizontal = 16.dp, vertical = 11.dp),
                )
            }
        }
    }
}

private fun subtitulo(r: DeckEditorBridge.Retrato): String {
    val base = tr("{0} cartas ({1} tierras)", r.cartasPrincipal, r.tierras) + masMando(r)
    return r.problema?.let { base + " - " + it } ?: (base + " - " + tr("listo para jugar"))
}

/**
 * "+ comandante" detras de las cartas del principal (itch.io, 09-10-2026): en
 * Commander el motor pide 99 en el principal y el comandante va aparte, y sin
 * decirlo "99 cartas" parecia que faltaba una - quien la anyadia se encontraba
 * con "no puede tener mas de 99".  Como en el escritorio (`deck.plusCommander`).
 */
private fun masMando(r: DeckEditorBridge.Retrato): String = when {
    r.comandantes.isEmpty() -> ""
    r.usaHechizoInsignia && r.comandantes.size >= 2 -> " " + tr("+ oathbreaker y hechizo insignia")
    else -> " " + tr("+ comandante")
}

@Composable
private fun NombreEditable(nombre: String, onCambio: (String) -> Unit) {
    // EL TEXTO VIVE AQUI mientras se escribe (Ana, 06-10-2026: "no me deja
    // renombrar").  Antes el campo pintaba `nombre`, que llega de vuelta del
    // hilo del motor un rato despues de cada tecla: entre medias Compose volvia
    // a poner el texto viejo y se comia lo escrito.  Lo de fuera solo se adopta
    // con el campo sin foco (al abrir otro mazo, al importar).
    var texto by remember { mutableStateOf(androidx.compose.ui.text.input.TextFieldValue(nombre)) }
    var conFoco by remember { mutableStateOf(false) }
    if (!conFoco && texto.text != nombre) {
        texto = androidx.compose.ui.text.input.TextFieldValue(nombre, androidx.compose.ui.text.TextRange(nombre.length))
    }
    val foco = remember { androidx.compose.ui.focus.FocusRequester() }
    Row(verticalAlignment = Alignment.CenterVertically) {
        BasicTextField(
            value = texto,
            onValueChange = {
                texto = it
                if (it.text != nombre) onCambio(it.text)
            },
            singleLine = true,
            textStyle = TextStyle(color = Neo.Texto, fontSize = 20.sp, fontWeight = FontWeight.SemiBold),
            cursorBrush = SolidColor(Neo.Acento),
            modifier = Modifier
                .weight(1f, fill = false)
                .focusRequester(foco)
                .onFocusChanged { conFoco = it.isFocused },
            decorationBox = { campo ->
                // Subrayado: que se vea que es un campo, no solo un titulo.
                Column(Modifier.width(androidx.compose.foundation.layout.IntrinsicSize.Max)) {
                    campo()
                    Box(
                        Modifier
                            .padding(top = 2.dp)
                            .height(if (conFoco) 2.dp else 1.dp)
                            .fillMaxWidth()
                            .widthIn(min = 80.dp)
                            .background(if (conFoco) Neo.Acento else Neo.Borde),
                    )
                }
            },
        )
        Spacer(Modifier.width(8.dp))
        // El lapiz: lo que dice "esto se puede cambiar", y abre el teclado.
        Text(
            "✎",
            color = if (conFoco) Neo.Acento else Neo.TextoSuave,
            style = TextStyle(fontSize = 18.sp),
            modifier = Modifier
                .clip(RoundedCornerShape(6.dp))
                .clickable { runCatching { foco.requestFocus() } }
                .padding(horizontal = 6.dp, vertical = 2.dp),
        )
    }
}

// ---------------------------------------------------------------------------
// Columna izquierda: el catalogo
// ---------------------------------------------------------------------------

@Composable
private fun ColumnaCatalogo(
    modifier: Modifier,
    /** Las pestanyas pegadas a la derecha (decision 482). */
    aLaDerecha: Boolean = false,
    usaComandante: Boolean,
    usaHechizoInsignia: Boolean,
    mundo: String?,
    /** "Mis cartas / Todas las cartas" (decision 369): solo la Quest. */
    puedeVerTodas: Boolean = false,
    verTodas: Boolean = false,
    cambiandoVista: Boolean = false,
    onVerTodas: (Boolean) -> Unit = {},
    modo: ModoBusqueda,
    onModo: (ModoBusqueda) -> Unit,
    busqueda: String,
    onBusqueda: (String) -> Unit,
    filtros: DeckEditorBridge.FiltrosCatalogo,
    onFiltros: (DeckEditorBridge.FiltrosCatalogo) -> Unit,
    orden: DeckEditorBridge.Orden,
    ordenInvertido: Boolean,
    onAbrirOrden: () -> Unit,
    grupo: DeckEditorBridge.Grupo = DeckEditorBridge.Grupo.NINGUNO,
    onAbrirGrupos: () -> Unit = {},
    mostrarFiltros: Boolean,
    onMostrarFiltros: () -> Unit,
    resultados: List<DeckEditorBridge.Fila>,
    totalResultados: Int,
    hayMas: Boolean,
    onCargarMas: () -> Unit,
    comandantesCandidatos: List<DeckEditorBridge.Fila>,
    hechizosCandidatos: List<DeckEditorBridge.Fila>,
    vista: VistaDeMazo,
    onVista: (VistaDeMazo) -> Unit,
    onAnyadirCarta: (Int) -> Unit,
    onQuitarCarta: (Int) -> Unit,
    onFavorita: (Int) -> Unit,
    onElegirComandante: (Int) -> Unit,
    onElegirHechizo: (Int) -> Unit,
    /** Autovender (decision 223): solo la Aventura.  null = sin boton en la ampliacion. */
    onAutovender: ((Int) -> Unit)? = null,
) {
    Column(modifier.padding(start = 20.dp, end = 10.dp, bottom = 14.dp)) {
        if (usaComandante) {
            // Tres pestanyas solo en Oathbreaker, y por eso van en una fila que
            // se desplaza: en un movil en vertical "Cartas / Oathbreaker /
            // Hechizo insignia" no cabe, y una pestanya que se sale por el
            // borde es la que no se encuentra.
            // A la derecha, la fila va DENTRO de una caja que alinea: con el
            // desplazamiento horizontal la fila mide lo que su contenido, y
            // un Arrangement.End no tendria ancho sobre el que empujar.
            Box(Modifier.fillMaxWidth(), contentAlignment = if (aLaDerecha) Alignment.CenterEnd else Alignment.CenterStart) {
            Row(
                Modifier.padding(bottom = 8.dp).horizontalScroll(rememberScrollState()),
            ) {
                Pestanya(tr("Cartas"), modo == ModoBusqueda.CARTAS) { onModo(ModoBusqueda.CARTAS) }
                Spacer(Modifier.width(8.dp))
                Pestanya(
                    if (usaHechizoInsignia) tr("Oathbreaker") else tr("Comandante"),
                    modo == ModoBusqueda.COMANDANTE,
                ) { onModo(ModoBusqueda.COMANDANTE) }
                if (usaHechizoInsignia) {
                    Spacer(Modifier.width(8.dp))
                    Pestanya(tr("Hechizo insignia"), modo == ModoBusqueda.HECHIZO) {
                        onModo(ModoBusqueda.HECHIZO)
                    }
                }
            }
            }
        }

        // "MIS CARTAS / TODAS LAS CARTAS" (decision 369), a la vista y no dentro
        // de los filtros plegados: cambia QUE hay en el catalogo, no lo recorta.
        // Fila que se desplaza: en un movil en vertical y en aleman no cabe.
        if (puedeVerTodas && modo == ModoBusqueda.CARTAS) {
            Box(Modifier.fillMaxWidth(), contentAlignment = if (aLaDerecha) Alignment.CenterEnd else Alignment.CenterStart) {
            Row(
                Modifier.padding(bottom = 8.dp).horizontalScroll(rememberScrollState()),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ChipTexto(forge.neo.NeoText.get("deck.showMine"), !verTodas) {
                    if (verTodas && !cambiandoVista) onVerTodas(false)
                }
                Spacer(Modifier.width(6.dp))
                ChipTexto(forge.neo.NeoText.get("deck.showAll"), verTodas) {
                    if (!verTodas && !cambiandoVista) onVerTodas(true)
                }
                if (cambiandoVista) {
                    Spacer(Modifier.width(10.dp))
                    Text(tr("Cargando..."), color = Neo.TextoSuave, style = TextStyle(fontSize = 12.sp))
                }
            }
            }
            if (verTodas) {
                Text(
                    forge.neo.NeoText.get("deck.showAll.tip"),
                    color = Neo.TextoSuave,
                    style = TextStyle(fontSize = 10.sp),
                    modifier = Modifier.padding(bottom = 8.dp),
                )
            }
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) {
                BuscadorAncho(
                    valor = busqueda,
                    onCambio = onBusqueda,
                    placeholder = when {
                        filtros.buscarEnReglas -> tr("Buscar en el texto de reglas")
                        modo == ModoBusqueda.HECHIZO -> tr("Buscar instant\u00e1neo o conjuro")
                        modo == ModoBusqueda.COMANDANTE && usaHechizoInsignia ->
                            tr("Buscar planeswalker")
                        modo == ModoBusqueda.COMANDANTE -> tr("Buscar comandante")
                        else -> tr("Buscar carta para a\u00f1adir")
                    },
                )
            }
            // Los filtros tambien al elegir comandante (decision 320, Discord:
            // buscar comandantes con "defender" en el texto no se podia).
            run {
                Spacer(Modifier.width(8.dp))
                // El punto dice que hay un filtro puesto aunque el panel este plegado:
                // con "Favoritas" encendido y plegado, un catalogo casi vacio no se explicaba.
                val puestos = if (filtros != DeckEditorBridge.FiltrosCatalogo(soloLoQueCabe = filtros.soloLoQueCabe)) " •" else ""
                BotonPlano((if (mostrarFiltros) tr("Filtros ▴") else tr("Filtros ▾")) + puestos, onPulsar = onMostrarFiltros)
            }
        }

        if (mostrarFiltros) {
            Spacer(Modifier.height(8.dp))
            // CON TECHO Y DESPLAZABLE (decision 420): en la Quest, "Todas las
            // cartas" anyade su explicacion encima, y en un movil en
            // horizontal el panel se salia por abajo con los botones de
            // expansion fuera de la pantalla y sin forma de llegar.
            val altoPantalla = androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp
            FiltrosPanel(filtros, mundo, onFiltros, eligiendoComandante = modo != ModoBusqueda.CARTAS,
                altoMaximo = (altoPantalla * 0.45f).dp)
        }

        Spacer(Modifier.height(10.dp))

        // LISTA O VISUAL TAMBIEN AQUI (informe de itch.io, 28-09-2026): *"there
        // is a way to see visual of the deck you are building, but the card
        // pool is only a list"*.  En un sellado o un draft el pool se elige
        // MIRANDO las cartas, y de nombres de Alpha no se acuerda nadie.  El
        // escritorio ya ensenya el catalogo como cartas.
        //
        // Y el orden, al lado del numero: es lo que dice como se esta leyendo
        // esa lista.  Escondido dentro de "Filtros" seria otra vez lo que nos
        // reportaron, que no habia forma de ordenar.
        Row(Modifier.padding(bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                if (modo != ModoBusqueda.CARTAS) ""
                else if (totalResultados > resultados.size) tr("{0} de {1}", resultados.size, miles(totalResultados))
                else if (totalResultados == 1) tr("1 carta") else tr("{0} cartas", miles(totalResultados)),
                color = Neo.TextoSuave,
                style = TextStyle(fontSize = 11.sp),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (modo == ModoBusqueda.CARTAS) {
                ChipTexto(
                    tr("Grupos: {0}", nombreDeGrupo(grupo)),
                    activo = grupo != DeckEditorBridge.Grupo.NINGUNO,
                    onPulsar = onAbrirGrupos,
                )
                Spacer(Modifier.width(6.dp))
                ChipTexto(
                    tr("Orden: {0}", nombreDeOrden(orden)) + " " + flechaDeOrden(orden, ordenInvertido),
                    activo = orden != DeckEditorBridge.Orden.NOMBRE || ordenInvertido,
                    onPulsar = onAbrirOrden,
                )
                Spacer(Modifier.width(6.dp))
            }
            BotonDeVista(vista, onVista)
        }

        val listaActual = when (modo) {
            ModoBusqueda.COMANDANTE -> comandantesCandidatos
            ModoBusqueda.HECHIZO -> hechizosCandidatos
            ModoBusqueda.CARTAS -> resultados
        }
        if (listaActual.isEmpty()) {
            Text(
                if (busqueda.isBlank()) {
                    if (modo == ModoBusqueda.HECHIZO) {
                        tr("El hechizo insignia es un instant\u00e1neo o un conjuro, y va en la zona de mando junto a tu oathbreaker. Escribe para buscarlo.")
                    } else {
                        tr("Escribe para buscar entre todas las cartas de Magic.")
                    }
                } else tr("Nada encaja con \u00ab{0}\u00bb.", busqueda),
                color = Neo.TextoSuave,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(top = 8.dp),
            )
        } else {
            // La serie por la que se pasa deslizando en la ampliacion: lo que
            // hay ahora en la lista, en su orden (ver Zoom.serie).
            val serie = remember(listaActual) { listaActual.map { it.carta } }
            // El "-" y el "+" de la ampliada (decision 619): con la lista de AHORA,
            // que cambia al anyadir; y al cambiar, la ampliada se pone al dia.
            val listaAhora = androidx.compose.runtime.rememberUpdatedState(listaActual)
            androidx.compose.runtime.LaunchedEffect(listaActual) { Zoom.refrescarCantidad() }
            // Los grupos plegados (decision 480), los mismos en lista y en rejilla.
            val plegadosCatalogo = remember { Plegados() }
            // En la Aventura, la carta ampliada lleva el autovender (decision
            // 223): en Android no hay clic derecho, y la pulsacion larga es la
            // que amplia, asi que el sitio es la ampliacion.  Desde la 367 es un
            // INTERRUPTOR que no cierra el carrusel y se queda resaltado si la
            // carta esta marcada (Discord: *"it turns off the carousel to
            // display a tool tip message"*): encendido desmarca todas, apagado
            // marca todas las que sobran.
            val accionPara: ((Int) -> Pair<String, () -> Unit>?)? = null
            val interruptorPara: ((Int) -> Unit)? =
                if (modo == ModoBusqueda.CARTAS && onAutovender != null) {
                    { j -> listaActual.getOrNull(j)?.let { f -> pedirAutoventa(j, f.id) { onAutovender(f.id) } } }
                } else null
            if (vista == VistaDeMazo.VISUAL) {
                VisualDeCatalogo(
                    modifier = Modifier.weight(1f, fill = true),
                    filas = listaActual,
                    serie = serie,
                    hayMas = hayMas,
                    onCargarMas = onCargarMas,
                    // En "Cartas" el toque AMPLIA y no anyade (decision 383): para
                    // eso estan el "+" y el "-".  Elegir comandante si es un toque.
                    onTocar = { fila ->
                        when (modo) {
                            ModoBusqueda.COMANDANTE -> onElegirComandante(fila.id)
                            ModoBusqueda.HECHIZO -> onElegirHechizo(fila.id)
                            ModoBusqueda.CARTAS -> {}
                        }
                    },
                    habilitada = { fila -> modo != ModoBusqueda.CARTAS || fila.cabenMas },
                    // Estrella y "-" solo en "Cartas": en las pestanyas de
                    // comandante la fila es un candidato, no una carta del mazo.
                    conControles = modo == ModoBusqueda.CARTAS,
                    onMenos = onQuitarCarta,
                    onMas = onAnyadirCarta,
                    onFavorita = onFavorita,
                    accionPara = accionPara,
                    interruptorPara = interruptorPara,
                    plegados = plegadosCatalogo,
                )
            } else LazyColumn(Modifier.weight(1f, fill = true), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                listaActual.forEachIndexed { i, fila ->
                  // La cabecera de su grupo, al empezar cada uno (decision 327),
                  // y si esta plegado, solo ella (decision 480).
                  if (fila.grupo.isNotEmpty() && fila.grupo != listaActual.getOrNull(i - 1)?.grupo) {
                    item(key = "grupo-" + fila.grupo) {
                        CabeceraDeGrupo(fila.grupo, plegadosCatalogo.esta(fila.grupo)) { plegadosCatalogo.cambiar(fila.grupo) }
                    }
                  }
                  if (fila.grupo.isNotEmpty() && plegadosCatalogo.esta(fila.grupo)) return@forEachIndexed
                  item(key = fila.id) {
                    val ampliar: () -> Unit = {
                        Zoom.mostrarEnSerie(serie, i, accionPara)
                        interruptorPara?.let { Zoom.conInterruptor(it) }
                        if (modo == ModoBusqueda.CARTAS) masMenosEnLaAmpliada(serie, listaAhora, onQuitarCarta, onAnyadirCarta)
                    }
                    when (modo) {
                        ModoBusqueda.COMANDANTE ->
                            FilaComandanteCandidato(fila, ampliar) { onElegirComandante(fila.id) }
                        ModoBusqueda.HECHIZO ->
                            FilaComandanteCandidato(fila, ampliar) { onElegirHechizo(fila.id) }
                        ModoBusqueda.CARTAS -> FilaCatalogo(
                            fila, ampliar, orden,
                            onAnyadir = { onAnyadirCarta(fila.id) },
                            onQuitar = { onQuitarCarta(fila.id) },
                            onFavorita = { onFavorita(fila.id) },
                        )
                    }
                  }
                }
                if (hayMas) {
                    item(key = "cargar-mas") {
                        Box(Modifier.fillMaxWidth().padding(vertical = 8.dp), contentAlignment = Alignment.Center) {
                            BotonPlano(tr("Cargar m\u00e1s")) { onCargarMas() }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FiltrosPanel(
    filtros: DeckEditorBridge.FiltrosCatalogo,
    mundo: String?,
    onCambio: (DeckEditorBridge.FiltrosCatalogo) -> Unit,
    /**
     * Eligiendo comandante o hechizo insignia (decision 320): sin "Solo lo que
     * cabe" ni "Ocultar las ya puestas", que preguntan por el comandante - lo
     * que se esta eligiendo - y ahi no harian nada.  Un filtro a la vista que
     * no filtra es el fallo que trajo esto.
     */
    eligiendoComandante: Boolean = false,
    /** Lo mas alto que puede ser; lo que no quepa se desplaza (decision 420). */
    altoMaximo: androidx.compose.ui.unit.Dp = androidx.compose.ui.unit.Dp.Unspecified,
) {
    Column(
        Modifier
            .fillMaxWidth()
            .then(
                if (altoMaximo != androidx.compose.ui.unit.Dp.Unspecified)
                    Modifier.heightIn(max = altoMaximo) else Modifier
            )
            .clip(RoundedCornerShape(8.dp))
            .background(Neo.Panel.copy(alpha = 0.5f))
            .verticalScroll(rememberScrollState())
            .padding(10.dp),
    ) {
        // ---- color: identidad, no coste. Cualquiera de los marcados vale ----
        Row(Modifier.horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically) {
            Mana.ORDEN.forEach { m ->
                ChipDeColor(m, (filtros.colores and m) != 0) {
                    onCambio(filtros.copy(colores = filtros.colores xor m))
                }
                Spacer(Modifier.width(6.dp))
            }
            // Incoloras (acero) y multicolor (oro), como el escritorio.
            ChipDeColor(0, filtros.incoloras) { onCambio(filtros.copy(incoloras = !filtros.incoloras)) }
            Spacer(Modifier.width(6.dp))
            ChipDeColor("M", Mana.Oro, filtros.multicolor) { onCambio(filtros.copy(multicolor = !filtros.multicolor)) }
            Spacer(Modifier.width(6.dp))
            if (!eligiendoComandante) {
                ChipTexto(tr("Solo lo que cabe"), filtros.soloLoQueCabe) {
                    onCambio(filtros.copy(soloLoQueCabe = !filtros.soloLoQueCabe))
                }
                Spacer(Modifier.width(6.dp))
            }
            ChipTexto("★ " + tr("Favoritas"), filtros.soloFavoritas, Neo.Aviso) {
                onCambio(filtros.copy(soloFavoritas = !filtros.soloFavoritas))
            }
            // "Solo de Urza": las de tu coleccion que valen en el mundo de la
            // Quest en que estas (itch.io, 10-10-2026), como el escritorio.
            if (mundo != null) {
                Spacer(Modifier.width(6.dp))
                ChipTexto(tr("Solo de {0}", mundo), filtros.soloDelMundo) {
                    onCambio(filtros.copy(soloDelMundo = !filtros.soloDelMundo))
                }
            }
        }

        Spacer(Modifier.height(8.dp))

        // ---- rareza y coste: que quiero para este hueco del mazo ----
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(tr("Rareza"), color = Neo.TextoSuave, style = TextStyle(fontSize = 11.sp), modifier = Modifier.padding(end = 6.dp))
            RAREZAS_DEL_FILTRO.forEach { (letra, rareza) ->
                ChipTexto(letra, rareza in filtros.rarezas, colorDeRareza(rareza)) {
                    val nuevas = if (rareza in filtros.rarezas) filtros.rarezas - rareza else filtros.rarezas + rareza
                    onCambio(filtros.copy(rarezas = nuevas))
                }
                Spacer(Modifier.width(4.dp))
            }
        }

        Spacer(Modifier.height(6.dp))

        Row(
            Modifier.fillMaxWidth().horizontalScroll(androidx.compose.foundation.rememberScrollState()),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(tr("Coste"), color = Neo.TextoSuave, style = TextStyle(fontSize = 11.sp), modifier = Modifier.padding(end = 6.dp))
            for (cmc in 0..7) {
                ChipTexto(if (cmc == 7) "7+" else cmc.toString(), cmc in filtros.costes) {
                    val nuevos = if (cmc in filtros.costes) filtros.costes - cmc else filtros.costes + cmc
                    onCambio(filtros.copy(costes = nuevos))
                }
                Spacer(Modifier.width(4.dp))
            }
        }

        Spacer(Modifier.height(6.dp))

        Row(
            Modifier.fillMaxWidth().horizontalScroll(androidx.compose.foundation.rememberScrollState()),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(tr("Tipo"), color = Neo.TextoSuave, style = TextStyle(fontSize = 11.sp), modifier = Modifier.padding(end = 6.dp))
            TIPOS_DEL_FILTRO.forEach { tipo ->
                ChipTexto(tipo.translatedName, tipo in filtros.tipos) {
                    val nuevos = if (tipo in filtros.tipos) filtros.tipos - tipo else filtros.tipos + tipo
                    onCambio(filtros.copy(tipos = nuevos))
                }
                Spacer(Modifier.width(4.dp))
            }
        }
        // Los subtipos no caben en chips (Shrine, Elf, Equipment...): van por el
        // buscador con t:, y se dice aqui, que es donde se buscan (decision 555).
        Text(
            forge.neo.NeoText.get("deck.search.tip"),
            color = Neo.TextoSuave,
            style = TextStyle(fontSize = 10.sp),
            modifier = Modifier.padding(top = 4.dp),
        )

        Spacer(Modifier.height(8.dp))

        // "Ocultar las ya puestas" AQUI y no en la fila de los colores: alli,
        // en un movil, se quedaba cortado contra el borde (probado en el
        // emulador).  Esta fila tiene sitio de sobra.
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ChipTexto(tr("Buscar en el texto"), filtros.buscarEnReglas) {
                onCambio(filtros.copy(buscarEnReglas = !filtros.buscarEnReglas))
            }
            if (!eligiendoComandante) {
                Spacer(Modifier.width(6.dp))
                ChipTexto(tr("Ocultar las ya puestas"), filtros.ocultarPuestas) {
                    onCambio(filtros.copy(ocultarPuestas = !filtros.ocultarPuestas))
                }
            }
            Spacer(Modifier.width(8.dp))
            BotonPlano(tr("Quitar filtros")) { onCambio(DeckEditorBridge.FiltrosCatalogo()) }
        }

        Spacer(Modifier.height(6.dp))

        // ---- UN FORMATO O UNA EXPANSION (decision 343) ----
        // Un solo filtro, como Forge: Discord, *"it's good to be able to build
        // decks confined to a format or set only"*.  La lista es la de la
        // Enciclopedia, con buscador: son ~700 expansiones.
        var opciones by remember { mutableStateOf<List<DeckEditorBridge.OpcionDeConjunto>?>(null) }
        var eligiendo by remember { mutableStateOf(false) }
        val puesto = when {
            filtros.formato != null -> tr("Formato: {0}", filtros.formato)
            filtros.edicion != null ->
                opciones?.firstOrNull { it.edicion == filtros.edicion }?.texto ?: filtros.edicion
            else -> tr("Cualquiera")
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(tr("Formato o expansión"), color = Neo.TextoSuave, style = TextStyle(fontSize = 11.sp),
                modifier = Modifier.padding(end = 6.dp))
            BotonPlano(puesto) {
                eligiendo = true
                if (opciones == null) DeckEditorBridge.opcionesDeConjunto { opciones = it }
            }
            if (filtros.formato != null || filtros.edicion != null) {
                Spacer(Modifier.width(6.dp))
                BotonPlano("\u2715") { onCambio(filtros.copy(formato = null, edicion = null)) }
            }
        }
        val lista = opciones
        if (eligiendo && lista != null) {
            androidx.compose.ui.window.Dialog(
                onDismissRequest = { eligiendo = false },
                properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false),
            ) {
                MandoEnDialogo { eligiendo = false }
                ListaParaElegir(
                    titulo = tr("Formato o expansión"),
                    opciones = listOf(tr("Cualquiera")) + lista.map { it.texto },
                    onElegir = { i ->
                        eligiendo = false
                        val o = lista.getOrNull(i - 1)
                        onCambio(filtros.copy(formato = o?.formato, edicion = o?.edicion))
                    },
                    onCerrar = { eligiendo = false },
                )
            }
        }
    }
}

internal fun colorDeRareza(r: CardRarity): androidx.compose.ui.graphics.Color = when (r) {
    CardRarity.Common -> Neo.TextoSuave
    CardRarity.Uncommon -> androidx.compose.ui.graphics.Color(0xFFB0C4DE)
    CardRarity.Rare -> androidx.compose.ui.graphics.Color(0xFFD4AF37)
    CardRarity.MythicRare -> androidx.compose.ui.graphics.Color(0xFFE0602A)
    else -> Neo.TextoSuave
}

@Composable
internal fun ChipDeColor(mascara: Int, activo: Boolean, onPulsar: () -> Unit) =
    ChipDeColor(Mana.letra(mascara), Mana.color(mascara), activo, onPulsar)

/** La misma pastilla con letra y color a mano: la de multicolor ("M", oro) no sale de una mascara. */
@Composable
internal fun ChipDeColor(letra: String, color: androidx.compose.ui.graphics.Color, activo: Boolean, onPulsar: () -> Unit) {
    Box(
        Modifier
            .size(26.dp)
            .clip(CircleShape)
            .background(if (activo) color else Mana.mezcla(color, 0.25f))
            .border(width = if (activo) 2.dp else 1.dp, color = if (activo) Neo.Texto else Neo.Borde, shape = CircleShape)
            .clickable(onClick = onPulsar),
        contentAlignment = Alignment.Center,
    ) {
        // El simbolo de mana si esta el ajuste (decision 733); si no, la letra.
        SimboloOLetra(letra, activo, 19.dp, 11.sp)
    }
}

@Composable
internal fun ChipTexto(texto: String, activo: Boolean, colorActivo: androidx.compose.ui.graphics.Color = Neo.Acento, onPulsar: () -> Unit) {
    // La pieza vive en Widgets.kt desde que los puzzles necesitaron la misma:
    // dos chips dibujados en dos ficheros acaban con dos esquinas distintas, y
    // eso se ve.  Este nombre se queda porque aqui hay quince llamadas.
    Chip(texto, activo, colorActivo, onPulsar)
}

@Composable
private fun Pestanya(texto: String, activa: Boolean, onPulsar: () -> Unit) {
    Box(
        Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(if (activa) Neo.Acento else Neo.Panel)
            .border(1.dp, if (activa) Neo.Acento else Neo.Borde, RoundedCornerShape(8.dp))
            .clickable(onClick = onPulsar)
            .padding(horizontal = 14.dp, vertical = 8.dp),
    ) {
        Text(texto, color = if (activa) Neo.Mesa else Neo.TextoSuave, style = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.SemiBold))
    }
}

@Composable
internal fun BuscadorAncho(valor: String, onCambio: (String) -> Unit, placeholder: String) {
    Box(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(Neo.Panel)
            .border(1.dp, Neo.Borde, RoundedCornerShape(8.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        BasicTextField(
            value = valor,
            onValueChange = onCambio,
            singleLine = true,
            textStyle = TextStyle(color = Neo.Texto, fontSize = 14.sp),
            cursorBrush = SolidColor(Neo.Acento),
            modifier = Modifier.fillMaxWidth(),
        )
        if (valor.isEmpty()) {
            Text(placeholder, color = Neo.TextoSuave, style = TextStyle(fontSize = 14.sp))
        }
    }
}

@Composable
private fun FilaCatalogo(
    fila: DeckEditorBridge.Fila,
    onAmpliar: () -> Unit,
    orden: DeckEditorBridge.Orden,
    onAnyadir: () -> Unit,
    onQuitar: () -> Unit,
    onFavorita: () -> Unit,
) {
    // Lo que dice el orden, a la vista: ordenar por precio o por cantidad sin
    // ver el numero parece ordenar al azar.  Cuantas tienes sale SIEMPRE en
    // una coleccion (es lo que el Forge de siempre pone delante del nombre);
    // el precio solo ordenando por el, que es cuando se esta mirando.
    val extra = listOfNotNull(
        fila.tienes.takeIf { it >= 0 }?.let { tr("tienes {0}", it) },
        fila.falta.takeIf { it > 0 }?.let { forge.neo.NeoText.get("deck.missing", it) },
        fila.precio.takeIf { it >= 0 && orden == DeckEditorBridge.Orden.PRECIO }?.let { tr("{0} de oro", miles(it)) },
    ).joinToString("  \u00b7  ")
    FilaDeCarta(fila.carta, onLargo = onAmpliar, favorita = fila.favorita, onFavorita = onFavorita, extra = extra,
        gameChanger = fila.gameChanger) {
        if (fila.cantidad > 0) {
            Text(
                "x" + fila.cantidad,
                color = Neo.TextoSuave,
                style = TextStyle(fontSize = 12.sp),
                modifier = Modifier.padding(end = 6.dp),
            )
        }
        // El "-" AQUI TAMBIEN (itch.io, 28-09-2026): un toque de mas en el "+"
        // se deshace en la misma fila, sin ir a buscar la carta al mazo.  Solo
        // se enciende si hay alguna, que es lo que dice el "x" de al lado.
        BotonRedondo("-", habilitado = fila.cantidad > 0, onPulsar = onQuitar)
        Spacer(Modifier.width(6.dp))
        BotonRedondo("+", habilitado = fila.cabenMas, onPulsar = onAnyadir)
    }
}

@Composable
private fun FilaComandanteCandidato(fila: DeckEditorBridge.Fila, onAmpliar: () -> Unit, onElegir: () -> Unit) {
    FilaDeCarta(fila.carta, onLargo = onAmpliar, onCorto = onElegir, gameChanger = fila.gameChanger) {
        Text(tr("Elegir"), color = Neo.Acento, style = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.SemiBold))
    }
}

/**
 * Una fila compacta: arte, nombre, identidad y tipo, coste.  Lo que trae cada
 * pantalla va a la derecha.
 *
 * EL ARTE, PEQUENYO, A LA IZQUIERDA (Discord, 03-10-2026): *"image is more
 * memorable than names, so having it even tiny would help ... im finding my
 * self back to the list view"*.  Es el recorte del dibujo y no la carta
 * entera, por lo mismo que la mesa (decision 73): a 34 dp de alto el escaneo
 * entero es marco y recuadro de reglas, y lo que se reconoce es el dibujo.
 * La identidad pasa a la linea del tipo para hacerle sitio sin perderla, que
 * en un comandante es justo lo que se mira.
 *
 * @param extra lo que se anyade en color a la linea del tipo ("tienes 4")
 * @param destacada el marco de oro de la zona de mando
 */
@Composable
private fun FilaDeCarta(
    carta: CardBrief,
    onLargo: () -> Unit,
    onCorto: (() -> Unit)? = null,
    /** null = la fila no lleva estrella (candidatos a comandante). */
    favorita: Boolean? = null,
    onFavorita: () -> Unit = {},
    extra: String = "",
    destacada: Boolean = false,
    /** La ultima vista en la ampliacion, un momento al cerrarla (decision 440). */
    resaltada: Boolean = false,
    /** El indicador, y en rojo lo que no vale en el mazo (decision 895). */
    gameChanger: Boolean = false,
    ilegal: Boolean = false,
    derecha: @Composable () -> Unit,
) {
    val forma = RoundedCornerShape(6.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .clip(forma)
            .background(if (ilegal) Mana.mezcla(Neo.Peligro, 0.22f)
                else if (destacada) Mana.mezcla(Neo.Aviso, 0.12f) else Neo.Panel.copy(alpha = 0.6f))
            .then(if (ilegal) Modifier.border(1.dp, Neo.Peligro, forma)
                else if (destacada) Modifier.border(1.dp, Neo.Aviso.copy(alpha = 0.7f), forma) else Modifier)
            .then(if (resaltada) Modifier.border(3.dp, Neo.Acento, forma) else Modifier)
            .combinedClickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onLongClick = onLargo,
                // Sin toque propio, el toque corto AMPLIA, como en la vista de
                // cartas (decision 383; Discord, 17-10-2026: *"tapping the art
                // to show the card ... only working in Image view, can we get
                // it working on list view also?"*).  Antes solo ampliaba la
                // miniatura, y el resto de la fila no hacia nada.
                onClick = { (onCorto ?: onLargo).invoke() },
            )
            .padding(horizontal = 8.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (favorita != null) {
            Estrella(favorita, onFavorita, Modifier.padding(end = 6.dp))
        }
        // Tocar el arte amplia: es lo que se espera de una imagen, y en una
        // fila del catalogo el toque corto no hace nada mas.
        MiniArte(carta, alto = 34.dp, onTocar = onLargo)
        Spacer(Modifier.width(8.dp))
        if (gameChanger) {
            IndicadorGameChanger(16.dp)
            Spacer(Modifier.width(6.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(
                carta.nombre,
                color = if (ilegal) Neo.Peligro else Neo.Texto,
                style = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.Medium),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                IdentidadDeColor(carta.colores, tamano = 8.dp)
                if (carta.tipo.isNotBlank()) {
                    Spacer(Modifier.width(4.dp))
                    Text(
                        carta.tipo,
                        color = Neo.TextoSuave,
                        style = TextStyle(fontSize = 10.sp),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        // `fill = false`: el tipo se encoge antes que el extra,
                        // que es un numero y cortado no dice nada.
                        modifier = Modifier.weight(1f, fill = false),
                    )
                }
                if (extra.isNotBlank()) {
                    Text(
                        "  \u00b7  " + extra,
                        color = Neo.Acento,
                        style = TextStyle(fontSize = 10.sp, fontWeight = FontWeight.SemiBold),
                        maxLines = 1,
                    )
                }
            }
        }
        if (carta.coste.isNotBlank()) {
            Spacer(Modifier.width(6.dp))
            CosteDeMana(carta.coste, tamano = 12.dp)
        }
        Spacer(Modifier.width(8.dp))
        derecha()
    }
}

/**
 * EL ZOOM DE UNA REJILLA DE CARTAS (decision 371; Discord, 15-10-2026, con un
 * video del Forge de Android: *"would be cool if any instance of these screens
 * could be zoomable ... then scrollable in whatever arrangement you stay at.
 * Like rows of 2 or rows 3 or 4"*).
 *
 * Es el ANCHO MINIMO de la carta en dp, y la rejilla mete las que caben
 * (`GridCells.Adaptive`): pellizcar lo cambia sin saltos y las columnas van
 * saliendo solas.  Se recuerda por rejilla, y se escribe al soltar los dedos,
 * no en cada fotograma.  El minimo es el de los botones "-" y "+" de debajo
 * de la carta, que con menos no caben en su ancho.
 */
internal class ZoomDeRejilla(val clave: String, inicial: Float) {
    var ancho by mutableStateOf(inicial)
}

private const val ZOOM_MINIMO = 64f
private const val ZOOM_MAXIMO = 560f

@Composable
internal fun rememberZoomDeRejilla(clave: String, porDefecto: Float): ZoomDeRejilla = remember(clave) {
    ZoomDeRejilla(clave, Ajustes.leerInt(clave, porDefecto.toInt()).toFloat().coerceIn(ZOOM_MINIMO, ZOOM_MAXIMO))
}

internal val ZoomDeRejilla.dp: Dp get() = ancho.dp

/**
 * Dos dedos acercan o alejan las cartas; UNO no se toca: desplazar, tocar y
 * ampliar siguen igual.  Mira en la pasada INICIAL, antes que la rejilla: si
 * no, la rejilla ve los dos dedos primero y se desplaza a la vez que se
 * acerca.  Lo mismo que [pellizcoDeMesa], pero sin desplazamiento (aqui lo
 * hace la rejilla) y solo cuando hay dos dedos.
 */
internal fun Modifier.pellizcoDeRejilla(zoom: ZoomDeRejilla): Modifier =
    this.pointerInput(zoom) {
        awaitEachGesture {
            awaitFirstDown(requireUnconsumed = false, pass = androidx.compose.ui.input.pointer.PointerEventPass.Initial)
            var anterior = 0f
            var cambiado = false
            while (true) {
                val evento = awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Initial)
                val dedos = evento.changes.filter { it.pressed }
                if (dedos.isEmpty()) break
                if (dedos.size < 2) {
                    anterior = 0f
                    continue
                }
                val distancia = (dedos[0].position - dedos[1].position).getDistance()
                if (anterior > 0f && distancia > 0f) {
                    zoom.ancho = (zoom.ancho * distancia / anterior).coerceIn(ZOOM_MINIMO, ZOOM_MAXIMO)
                    cambiado = true
                }
                anterior = distancia
                evento.changes.forEach { it.consume() }
            }
            if (cambiado) Ajustes.escribirInt(zoom.clave, zoom.ancho.toInt())
        }
    }

/**
 * "falta 2" (decision 369): las copias que el mazo lleva y no tienes, en ambar
 * como en el escritorio (`.deck-row-missing`).  El mazo se guarda, pero no se
 * juega hasta tenerlas.
 */
@Composable
private fun PastillaFalta(n: Int) {
    Text(
        forge.neo.NeoText.get("deck.missing", n),
        color = Neo.Mesa,
        style = TextStyle(fontSize = 10.sp, fontWeight = FontWeight.Bold),
        maxLines = 1,
        modifier = Modifier
            .padding(end = 6.dp)
            .clip(RoundedCornerShape(50))
            .background(Neo.Aviso)
            .padding(horizontal = 6.dp, vertical = 1.dp),
    )
}

/** Rojo encima de la carta que no vale en el mazo, sin cambiar su tamanyo (decision 895). */
private fun Modifier.veloIlegal(): Modifier = this
    .background(Neo.Peligro.copy(alpha = 0.28f), RoundedCornerShape(6.dp))
    .border(2.dp, Neo.Peligro, RoundedCornerShape(6.dp))

/** El reloj de aguja de las Game Changer (decision 895): el `GameChangerIcon` del escritorio. */
@Composable
private fun IndicadorGameChanger(tamano: Dp) {
    val oro = androidx.compose.ui.graphics.Color(0xFFF0BE62)
    androidx.compose.foundation.Canvas(Modifier.size(tamano)) {
        val r = size.minDimension / 2
        val grueso = size.minDimension * 0.1f
        val centro = androidx.compose.ui.geometry.Offset(r, r)
        drawCircle(androidx.compose.ui.graphics.Color(0xFF0E131A), r, centro)
        drawCircle(oro, r - grueso * 0.3f, centro, style = androidx.compose.ui.graphics.drawscope.Stroke(grueso * 0.6f))
        val a = r * 0.56f
        drawArc(oro, 160f, 220f, false, androidx.compose.ui.geometry.Offset(r - a, r * 1.12f - a),
            androidx.compose.ui.geometry.Size(a * 2, a * 2),
            style = androidx.compose.ui.graphics.drawscope.Stroke(grueso, cap = androidx.compose.ui.graphics.StrokeCap.Round))
        drawLine(androidx.compose.ui.graphics.Color.White, androidx.compose.ui.geometry.Offset(r, r * 1.18f),
            androidx.compose.ui.geometry.Offset(r * 1.34f, r * 0.76f), grueso, androidx.compose.ui.graphics.StrokeCap.Round)
    }
}

/** La carta en escala de grises: las que no tienes, con "Todas las cartas" (decision 369). */
private val PINTURA_GRIS = androidx.compose.ui.graphics.Paint().apply {
    colorFilter = androidx.compose.ui.graphics.ColorFilter.colorMatrix(
        androidx.compose.ui.graphics.ColorMatrix().apply { setToSaturation(0.12f) })
}

internal fun Modifier.enGris(): Modifier = this.drawWithContent {
    drawIntoCanvas { lienzo ->
        lienzo.saveLayer(androidx.compose.ui.geometry.Rect(Offset.Zero, size), PINTURA_GRIS)
        drawContent()
        lienzo.restore()
    }
}

@Composable
private fun BotonRedondo(simbolo: String, habilitado: Boolean, onPulsar: () -> Unit) {
    Box(
        Modifier
            .size(26.dp)
            .clip(CircleShape)
            .background(if (habilitado) Neo.Acento else Mana.mezcla(Neo.Acento, 0.3f))
            .clickable(enabled = habilitado, onClick = onPulsar),
        contentAlignment = Alignment.Center,
    ) {
        Text(simbolo, color = Neo.Mesa, style = TextStyle(fontSize = 15.sp, fontWeight = FontWeight.Bold))
    }
}

/**
 * EL DIBUJO DE UNA CARTA, del alto de una fila.  El de la mesa
 * ([arteDeBaldosa]): el recorte de Scryfall si esta, y si no el nuestro.
 *
 * Sin escaneo no se dibuja la carta entera como en [MiniCarta]: a este alto
 * saldria mas estrecha que las demas y la columna de nombres bailaria.  Va el
 * arte inventado de [CardFace], que tiene el mismo ancho y es el que sale
 * dentro de esa misma carta sin conexion (decision 11).
 */
@Composable
private fun MiniArte(carta: CardBrief, alto: Dp, onTocar: () -> Unit) {
    val forma = RoundedCornerShape(4.dp)
    val pintura = arteDeBaldosa(carta.imageKey, arteDe(carta.imageKey))
    val marco = Modifier
        .height(alto)
        .aspectRatio(ARTE_PROPORCION)
        .clip(forma)
        .border(1.dp, Neo.Borde, forma)
        .clickable(
            interactionSource = remember { MutableInteractionSource() },
            indication = null,
            onClick = onTocar,
        )
    if (pintura != null) {
        Image(painter = pintura, contentDescription = carta.nombre, modifier = marco.brilloFoil(carta.foil), contentScale = ContentScale.Crop)
    } else {
        ArteInventado(carta, marco)
    }
}

/**
 * LISTA O CARTAS, en UN boton (Discord, 03-10-2026: *"the list and image
 * button can be combine into a toggle and tuck away somewhere, it's taking
 * too much space"*).  Eran dos pestanyas de 90 dp en cada columna.
 *
 * Ensenya la vista a la que LLEVA, como los botones de vista de cualquier
 * explorador de archivos: en la lista se ve una rejilla, en la rejilla una
 * lista.  Dibujado y no con un caracter (U+2630, U+25A6): esos dependen de la fuente
 * del movil y en algunos salen como un cuadro vacio.
 */
@Composable
private fun BotonDeVista(vista: VistaDeMazo, onVista: (VistaDeMazo) -> Unit) {
    val destino = if (vista == VistaDeMazo.LISTA) VistaDeMazo.VISUAL else VistaDeMazo.LISTA
    val descripcion = if (destino == VistaDeMazo.VISUAL) tr("Ver como cartas") else tr("Ver como lista")
    Box(
        Modifier
            .size(30.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(Neo.Panel)
            .border(1.dp, Neo.Borde, RoundedCornerShape(6.dp))
            .semantics { contentDescription = descripcion }
            .clickable { onVista(destino) }
            .padding(8.dp),
    ) {
        val tinta = Neo.TextoSuave
        Canvas(Modifier.fillMaxSize()) {
            if (destino == VistaDeMazo.VISUAL) {
                val hueco = size.width * 0.18f
                val lado = (size.width - hueco) / 2f
                for (f in 0..1) for (c in 0..1) {
                    drawRoundRect(
                        tinta,
                        topLeft = Offset(c * (lado + hueco), f * (lado + hueco)),
                        size = Size(lado, lado),
                        cornerRadius = CornerRadius(lado * 0.2f),
                    )
                }
            } else {
                val grueso = size.height / 5f
                for (i in 0..2) {
                    drawRoundRect(
                        tinta,
                        topLeft = Offset(0f, i * 2f * grueso),
                        size = Size(size.width, grueso),
                        cornerRadius = CornerRadius(grueso / 2f),
                    )
                }
            }
        }
    }
}

private fun nombreDeOrden(o: DeckEditorBridge.Orden): String = when (o) {
    DeckEditorBridge.Orden.NOMBRE -> tr("Nombre")
    DeckEditorBridge.Orden.MAS_JUGADAS -> forge.neo.NeoText.get("deck.sort.played").replaceFirstChar { it.uppercase() }
    DeckEditorBridge.Orden.LO_ULTIMO -> tr("Lo \u00faltimo conseguido")
    DeckEditorBridge.Orden.CANTIDAD -> tr("Cantidad")
    DeckEditorBridge.Orden.PRECIO -> tr("Precio")
    DeckEditorBridge.Orden.COSTE -> tr("Coste")
    DeckEditorBridge.Orden.COLOR -> tr("Color")
    DeckEditorBridge.Orden.TIPO -> tr("Tipo")
    DeckEditorBridge.Orden.RAREZA -> tr("Rareza")
    DeckEditorBridge.Orden.EDICION -> tr("Edici\u00f3n")
    DeckEditorBridge.Orden.FUERZA -> tr("Fuerza")
    DeckEditorBridge.Orden.RESISTENCIA -> tr("Resistencia")
}

/** Hacia donde va cada orden, cuando no es obvio.  Vacio = de menos a mas, como se espera. */
private fun pistaDeOrden(o: DeckEditorBridge.Orden): String = when (o) {
    DeckEditorBridge.Orden.MAS_JUGADAS -> forge.neo.NeoText.get("deck.sort.played.tip")
    DeckEditorBridge.Orden.LO_ULTIMO -> tr("Lo que acabas de conseguir, arriba")
    DeckEditorBridge.Orden.CANTIDAD -> tr("De las que m\u00e1s tienes a las que menos")
    DeckEditorBridge.Orden.PRECIO -> tr("Lo que m\u00e1s vale, arriba")
    DeckEditorBridge.Orden.RAREZA -> tr("De m\u00edtica a com\u00fan")
    DeckEditorBridge.Orden.EDICION -> tr("La edici\u00f3n m\u00e1s nueva, arriba")
    DeckEditorBridge.Orden.FUERZA, DeckEditorBridge.Orden.RESISTENCIA -> tr("La m\u00e1s alta, arriba")
    else -> ""
}

/**
 * ELEGIR EL ORDEN DEL CATALOGO, en el centro y no colgando del boton: son
 * once opciones, y en un movil en horizontal un desplegable de once no cabe
 * debajo de nada.  Se desplaza por dentro si no cabe entero.
 */
/**
 * La cabecera de un grupo, del catalogo o del mazo: "Criaturas (74)".  Un toque
 * la PLIEGA y otro la despliega (decision 480; Discord, 23-10-2026: *"the
 * ability to collapse type categories"*): plegada se queda la cabecera sola,
 * con su cuenta, y la flecha dice en que estado esta.
 */
@Composable
private fun CabeceraDeGrupo(texto: String, plegado: Boolean, onTocar: () -> Unit) {
    Text(
        (if (plegado) "\u25B8 " else "\u25BE ") + texto,
        color = Neo.Acento,
        style = TextStyle(fontSize = 11.sp, fontWeight = FontWeight.SemiBold),
        modifier = Modifier.fillMaxWidth().clickable { onTocar() }.padding(top = 8.dp, bottom = 2.dp),
    )
}

/**
 * Los grupos plegados de una lista, por su nombre SIN la cuenta: "Criaturas
 * (74)" pasa a "(75)" al anyadir una y tiene que seguir plegado.  Dura lo que
 * dura la pantalla, como el filtro.
 */
private class Plegados {
    private val nombres = androidx.compose.runtime.mutableStateListOf<String>()
    private fun clave(etiqueta: String): String = etiqueta.substringBeforeLast(" (")
    fun esta(etiqueta: String): Boolean = clave(etiqueta) in nombres
    fun cambiar(etiqueta: String) {
        val c = clave(etiqueta)
        if (!nombres.remove(c)) nombres.add(c)
    }
}

private fun nombreDeGrupo(g: DeckEditorBridge.Grupo): String = when (g) {
    DeckEditorBridge.Grupo.NINGUNO -> tr("ninguno")
    DeckEditorBridge.Grupo.TIPO -> tr("tipo")
    DeckEditorBridge.Grupo.COLOR -> tr("color")
    DeckEditorBridge.Grupo.COSTE -> tr("coste")
    DeckEditorBridge.Grupo.RAREZA -> tr("rareza")
}

/**
 * ELEGIR LOS GRUPOS DEL CATALOGO (decision 327): como [MenuDeOrden], una
 * lista que se toca.  Cada grupo se ordena despues con el orden de al lado.
 */
@Composable
private fun MenuDeGrupos(
    actual: DeckEditorBridge.Grupo,
    onCerrar: () -> Unit,
    onElegir: (DeckEditorBridge.Grupo) -> Unit,
) {
    androidx.activity.compose.BackHandler(onBack = onCerrar)
    Box(
        Modifier
            .fillMaxSize()
            .background(Neo.Mesa.copy(alpha = 0.85f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onCerrar,
            )
            .padding(vertical = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier
                .widthIn(min = 240.dp, max = 340.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(Neo.Panel)
                .border(1.dp, Neo.Borde, RoundedCornerShape(12.dp))
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
                .padding(vertical = 10.dp),
        ) {
            Text(
                tr("Agrupar el cat\u00e1logo por"),
                color = Neo.Texto,
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
            )
            Text(
                tr("Parte el cat\u00e1logo en grupos (como el mazo) y ordena cada grupo con el orden de al lado."),
                color = Neo.TextoSuave,
                style = TextStyle(fontSize = 11.sp),
                modifier = Modifier.padding(horizontal = 16.dp).padding(bottom = 6.dp),
            )
            DeckEditorBridge.Grupo.entries.forEach { g ->
                val elegido = g == actual
                Text(
                    nombreDeGrupo(g).replaceFirstChar { it.uppercase() },
                    color = if (elegido) Neo.Acento else Neo.Texto,
                    style = TextStyle(fontSize = 14.sp, fontWeight = if (elegido) FontWeight.SemiBold else FontWeight.Normal),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onElegir(g) }
                        .background(if (elegido) Mana.mezcla(Neo.Acento, 0.18f) else Neo.Panel)
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                )
            }
        }
    }
}

@Composable
private fun MenuDeOrden(
    ordenes: List<DeckEditorBridge.Orden>,
    actual: DeckEditorBridge.Orden,
    /** Si el puesto va al reves: tocarlo otra vez le da la vuelta (decision 218). */
    invertido: Boolean,
    onCerrar: () -> Unit,
    titulo: String = tr("Ordenar por"),
    onElegir: (DeckEditorBridge.Orden) -> Unit,
) {
    androidx.activity.compose.BackHandler(onBack = onCerrar)
    Box(
        Modifier
            .fillMaxSize()
            .background(Neo.Mesa.copy(alpha = 0.85f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onCerrar,
            )
            .padding(vertical = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier
                .widthIn(min = 240.dp, max = 340.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(Neo.Panel)
                .border(1.dp, Neo.Borde, RoundedCornerShape(12.dp))
                // Se come el toque: tocar el panel no lo cierra.
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
                .padding(vertical = 10.dp),
        ) {
            Text(
                titulo,
                color = Neo.Texto,
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
            )
            Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
                ordenes.forEach { o ->
                    val elegido = o == actual
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clickable { onElegir(o) }
                            .background(if (elegido) Mana.mezcla(Neo.Acento, 0.18f) else Neo.Panel)
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                nombreDeOrden(o),
                                color = if (elegido) Neo.Acento else Neo.Texto,
                                style = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.Medium),
                            )
                            // El puesto dice que tocarlo otra vez le da la
                            // vuelta: si no, no hay forma de adivinarlo.
                            val pista = when {
                                elegido && invertido -> tr("Al rev\u00e9s. T\u00f3calo otra vez para volver.")
                                elegido -> listOf(pistaDeOrden(o), tr("T\u00f3calo otra vez para darle la vuelta."))
                                    .filter { it.isNotEmpty() }.joinToString(" ")
                                else -> pistaDeOrden(o)
                            }
                            if (pista.isNotEmpty()) {
                                Text(pista, color = Neo.TextoSuave, style = TextStyle(fontSize = 11.sp))
                            }
                        }
                        if (elegido) {
                            Text(flechaDeOrden(o, invertido), color = Neo.Acento, style = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.Bold))
                        }
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Columna derecha: tu mazo
// ---------------------------------------------------------------------------

/**
 * LO QUE SE ESTA MIRANDO DEL MAZO (Discord, 03-10-2026: *"sometime you just
 * wanna change a couple card in spessific color, then you need to scroll and
 * search that one card"*).
 *
 * Es solo de la pantalla: esconde filas, no toca el mazo, y los ids siguen
 * siendo los del retrato - por eso "+" y "-" siguen apuntando a su carta con
 * el filtro puesto.  El color es la IDENTIDAD, como en el catalogo, y
 * cualquiera de los marcados vale.
 */
private data class FiltroMazo(
    val colores: Int = 0,
    val incoloras: Boolean = false,
    val texto: String = "",
    // Y lo mismo que el catalogo (decision 218; itch.io: *"Imagine editing your
    // 100 card 2 deck color the best a filter can do with current deck filter
    // only split the deck into 2"*).
    val tipos: Set<CardType.CoreType> = emptySet(),
    val costes: Set<Int> = emptySet(),
    val rarezas: Set<CardRarity> = emptySet(),
) {
    val activo: Boolean
        get() = colores != 0 || incoloras || texto.isNotBlank() ||
            tipos.isNotEmpty() || costes.isNotEmpty() || rarezas.isNotEmpty()

    /** El criterio es el del escritorio, por el jar: `forge.neo.deck.DeckFilter`. */
    fun deja(fila: DeckEditorBridge.Fila): Boolean {
        val carta = DeckEditorBridge.cartaDelMazo(fila.id) ?: return true
        return forge.neo.deck.DeckFilter.accepts(carta, colores, incoloras, texto, tipos, costes, rarezas)
    }
}

@Composable
private fun ColumnaMazo(
    modifier: Modifier,
    retrato: DeckEditorBridge.Retrato,
    vista: VistaDeMazo,
    onVista: (VistaDeMazo) -> Unit,
    onQuitarComandante: (Int) -> Unit,
    /** (id de la fila, es de la zona de mando) */
    onCambiarArte: (Int, Boolean) -> Unit,
    onMas: (Int) -> Unit,
    onMenos: (Int) -> Unit,
    onFavorita: (Int) -> Unit,
    onVerCurva: () -> Unit,
    /** Marcar o quitar el foil de una fila del mazo (decision 246). */
    onFoil: (Int) -> Unit = {},
    /** Una carta del banquillo: (id, true = al mazo / false = fuera) (decision 248). */
    onBanquillo: (Int, Boolean) -> Unit = { _, _ -> },
    /** Una fila del mazo, al banquillo (decision 249). */
    onAlBanquillo: (Int) -> Unit = {},
    /** "Cambiar arte" de una carta del banquillo (decision 615). */
    onArteBanquillo: (Int) -> Unit = {},
    /** El orden del mazo (decision 218): el menu va a pantalla completa, fuera de la columna. */
    onAbrirOrden: () -> Unit,
    /** El foil del comandante (decision 267). */
    onFoilMando: (Int) -> Unit = {},
    /** La portada del mazo (decision 466). */
    onPortada: (Int) -> Unit = {},
) {
    var filtro by remember { mutableStateOf(FiltroMazo()) }
    var mostrarFiltro by remember { mutableStateOf(false) }
    // Los grupos plegados (decision 480), los mismos en lista y en rejilla.
    val plegados = remember { Plegados() }
    val grupos = remember(retrato.grupos, filtro) {
        if (!filtro.activo) retrato.grupos
        else retrato.grupos.mapNotNull { (etiqueta, filas) ->
            filas.filter(filtro::deja).takeIf { it.isNotEmpty() }?.let { etiqueta to it }
        }
    }
    val vacio = when {
        retrato.grupos.isEmpty() ->
            tr("Todav\u00eda no hay cartas. A\u00f1\u00e1delas desde el cat\u00e1logo de la izquierda.")
        grupos.isEmpty() -> tr("Ninguna carta del mazo encaja con el filtro.")
        else -> null
    }

    // ⚠️ LA LISTA DEL MAZO NO PODIA VERSE EN UNA PANTALLA CORTA, y era un fallo
    // de verdad: reportado jugando, *"el editor de mazo va fatal, no se puede
    // ver la lista porque no es scrolleable y los botones de lista o visual no
    // cambian nada"*.
    //
    // Las dos cosas eran EL MISMO fallo y ninguna era la que parecia.  La lista
    // SIEMPRE fue desplazable (es una `LazyColumn`); lo que pasaba es que se
    // quedaba con **cero de alto**.  Encima de ella iba el comandante a 84 dp
    // de ancho - que en 5:7 son 117 dp de alto, mas su rotulo y su boton -, y
    // debajo la curva de mana, que son otros 90 dp fijos.  En un movil en
    // horizontal (369 dp de alto, seccion 7.2) eso ya no cabe, y a un
    // `weight(1f)` que se queda sin sitio Compose le da cero sin decir nada.
    //
    // Y por eso los botones "Lista" y "Visual" parecian no hacer nada: SI
    // cambiaban la vista - las dos median cero.
    //
    // Asi que el alto se mide y se reparte: primero la lista del mazo, que es
    // para lo que se abre esta pantalla, y la curva de mana, que es contexto,
    // se pliega.  El comandante ya no compite: desde el 03-10-2026 va DENTRO
    // de la lista, fijo arriba (ver [BloqueDeMando]).
    BoxWithConstraints(modifier) {
        val alto = maxHeight
        // Por debajo de esto no caben las tres cosas.  El numero sale de
        // sumarlas: cabecera (32) + la zona de mando fija (~60) + un minimo
        // legible de lista (~160) + curva (96).
        val cabeLaCurva = alto >= 352.dp

        Column(Modifier.fillMaxSize().padding(start = 10.dp, end = 20.dp, bottom = 14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (filtro.activo) {
                        tr("Mazo principal ({0})", retrato.cartasPrincipal) + "  \u00b7  " +
                            tr("ves {0}", grupos.sumOf { g -> g.second.sumOf { it.cantidad } })
                    } else {
                        tr("Mazo principal ({0})", retrato.cartasPrincipal) + masMando(retrato)
                    },
                    color = Neo.TextoSuave,
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                // El punto dice que hay un filtro puesto aunque la fila este
                // plegada: si no, un mazo de 40 que ensenya 6 parece roto.
                // EL ORDEN DEL MAZO, al lado del filtro: los dos son "como lo
                // quiero ver".  Solo el nombre y la flecha: la fila va justa.
                ChipTexto(
                    nombreDeOrden(retrato.ordenMazo) + " " + flechaDeOrden(retrato.ordenMazo, retrato.mazoInvertido),
                    activo = retrato.ordenMazo != DeckEditorBridge.Orden.COSTE || retrato.mazoInvertido,
                    onPulsar = onAbrirOrden,
                )
                Spacer(Modifier.width(6.dp))
                ChipTexto(
                    tr("Filtrar") + (if (filtro.activo) " \u2022" else ""),
                    activo = mostrarFiltro || filtro.activo,
                ) { mostrarFiltro = !mostrarFiltro }
                Spacer(Modifier.width(6.dp))
                BotonDeVista(vista, onVista)
            }
            if (mostrarFiltro) {
                Spacer(Modifier.height(6.dp))
                FiltroDelMazo(filtro) { filtro = it }
            }
            Spacer(Modifier.height(6.dp))

            if (vista == VistaDeMazo.LISTA) {
                ListaDeMazo(
                    Modifier.weight(1f, fill = true), retrato, grupos, vacio,
                    onQuitarComandante, onCambiarArte, onMas, onMenos, onFavorita, onFoil, onBanquillo = onBanquillo,
                    onAlBanquillo = onAlBanquillo, onArteBanquillo = onArteBanquillo, onFoilMando = onFoilMando, onPortada = onPortada,
                    plegados = plegados,
                )
            } else {
                VisualDeMazo(
                    Modifier.weight(1f, fill = true), retrato, grupos, vacio,
                    onQuitarComandante, onCambiarArte, onMas, onMenos, onFavorita, onFoil,
                    onAlBanquillo = onAlBanquillo, onFoilMando = onFoilMando, onPortada = onPortada,
                    onBanquillo = onBanquillo, onArteBanquillo = onArteBanquillo,
                    plegados = plegados,
                )
            }

            // La curva es contexto: cuando no cabe entera se queda su unica
            // linea que de verdad se mira, que es el coste medio.  Quitarla del
            // todo dejaria la pantalla sin decir si el mazo es caro o barato.
            Spacer(Modifier.height(8.dp))
            if (cabeLaCurva) {
                CurvaDeManaPanel(retrato)
            } else {
                // SE ABRE EN GRANDE al tocarla (itch.io, 28-09-2026: *"if the
                // mana curve don't fit then just made it a pop up"*).  Antes la
                // linea decia que no cabia y ahi se quedaba: en un movil la
                // curva no se veia nunca.
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(6.dp))
                        .background(Neo.Panel.copy(alpha = 0.5f))
                        .clickable(onClick = onVerCurva)
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    ResumenDeColores(retrato.pipsDeColor, Modifier.weight(1f))
                    Text(
                        tr("coste medio {0}", conUnDecimal(retrato.costeMedio)) + "  ·  " + tr("Ver curva") + " ▸",
                        color = Neo.Acento,
                        style = TextStyle(fontSize = 11.sp, fontWeight = FontWeight.SemiBold),
                    )
                }
            }
        }
    }
}

/**
 * El filtro del mazo: colores y texto en la primera fila, y debajo tipo, coste
 * y rareza (decision 218), cada fila desplazable de lado para que en un movil
 * no se corte nada.
 */
@Composable
private fun FiltroDelMazo(filtro: FiltroMazo, onCambio: (FiltroMazo) -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(Neo.Panel.copy(alpha = 0.5f))
            .padding(horizontal = 8.dp, vertical = 6.dp),
    ) {
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(Modifier.horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically) {
            Mana.ORDEN.forEach { m ->
                ChipDeColor(m, (filtro.colores and m) != 0) { onCambio(filtro.copy(colores = filtro.colores xor m)) }
                Spacer(Modifier.width(4.dp))
            }
            // Incoloras aparte: en un mazo son artefactos y tierras, que es
            // justo lo que se revisa cuando sobra o falta mana.
            ChipDeColor(0, filtro.incoloras) { onCambio(filtro.copy(incoloras = !filtro.incoloras)) }
        }
        Spacer(Modifier.width(8.dp))
        Box(
            Modifier
                .weight(1f)
                .clip(RoundedCornerShape(6.dp))
                .background(Neo.Panel)
                .border(1.dp, Neo.Borde, RoundedCornerShape(6.dp))
                .padding(horizontal = 8.dp, vertical = 6.dp),
        ) {
            BasicTextField(
                value = filtro.texto,
                onValueChange = { onCambio(filtro.copy(texto = it)) },
                singleLine = true,
                textStyle = TextStyle(color = Neo.Texto, fontSize = 12.sp),
                cursorBrush = SolidColor(Neo.Acento),
                modifier = Modifier.fillMaxWidth(),
            )
            if (filtro.texto.isEmpty()) {
                Text(
                    tr("Buscar en el mazo"),
                    color = Neo.TextoSuave,
                    style = TextStyle(fontSize = 12.sp),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (filtro.activo) {
            Spacer(Modifier.width(6.dp))
            // Quitarlo todo de un toque: colores, texto, tipo, coste y rareza.
            ChipTexto("\u00d7", activo = false) { onCambio(FiltroMazo()) }
        }
    }
    Spacer(Modifier.height(6.dp))
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically) {
        TIPOS_DEL_FILTRO.forEach { tipo ->
            ChipTexto(tipo.translatedName, tipo in filtro.tipos) {
                onCambio(filtro.copy(tipos = if (tipo in filtro.tipos) filtro.tipos - tipo else filtro.tipos + tipo))
            }
            Spacer(Modifier.width(4.dp))
        }
    }
    Spacer(Modifier.height(6.dp))
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically) {
        Text(tr("Coste"), color = Neo.TextoSuave, style = TextStyle(fontSize = 11.sp), modifier = Modifier.padding(end = 6.dp))
        for (cmc in 0..7) {
            ChipTexto(if (cmc == 7) "7+" else cmc.toString(), cmc in filtro.costes) {
                onCambio(filtro.copy(costes = if (cmc in filtro.costes) filtro.costes - cmc else filtro.costes + cmc))
            }
            Spacer(Modifier.width(4.dp))
        }
        Spacer(Modifier.width(10.dp))
        Text(tr("Rareza"), color = Neo.TextoSuave, style = TextStyle(fontSize = 11.sp), modifier = Modifier.padding(end = 6.dp))
        RAREZAS_DEL_FILTRO.forEach { (letra, rareza) ->
            ChipTexto(letra, rareza in filtro.rarezas, colorDeRareza(rareza)) {
                onCambio(filtro.copy(rarezas = if (rareza in filtro.rarezas) filtro.rarezas - rareza else filtro.rarezas + rareza))
            }
            Spacer(Modifier.width(4.dp))
        }
    }
    }
}

/**
 * LA ZONA DE MANDO, como cabecera fija de la lista del mazo.
 *
 * Hasta el 03-10-2026 era un bloque aparte encima de la lista, con la carta
 * dibujada a 74-112 dp de alto.  Reportado en Discord: *"the commander having
 * it own place is weird, just put them on top of the deck list with it's own
 * tab ... made it so it doesn't get scrolled away, like it hovers on top of
 * the list just like a header"*.  Asi que es la primera seccion de la lista,
 * con su rotulo en oro, y en la lista se queda pegada arriba mientras el
 * resto pasa por debajo (`stickyHeader`).  Por eso el fondo es OPACO.
 *
 * "Arte" sigue a la vista y no solo en la ampliacion: el comandante es la
 * carta cuyo arte mas se quiere cambiar, y detras de una pulsacion larga no
 * lo encontraba nadie (*"no veo lo de editar arte, donde esta?"*).
 */
@Composable
private fun BloqueDeMando(
    retrato: DeckEditorBridge.Retrato,
    onQuitar: (Int) -> Unit,
    onCambiarArte: (Int, Boolean) -> Unit,
    /** El foil del comandante (decision 267): en la ampliacion y en su chip. */
    onFoil: (Int) -> Unit = {},
) {
    Column(Modifier.fillMaxWidth().background(Neo.Mesa).padding(bottom = 4.dp)) {
        RotuloDeMando(retrato)
        if (retrato.comandantes.isEmpty()) {
            Text(
                pistaDeMandoVacio(retrato),
                color = Neo.TextoSuave,
                style = TextStyle(fontSize = 12.sp),
            )
        } else {
            retrato.comandantes.forEach { fila ->
                FilaDeCarta(
                    fila.carta,
                    onLargo = { ampliarDeMando(fila, onCambiarArte, onFoil) },
                    destacada = true,
                    gameChanger = fila.gameChanger,
                    ilegal = fila.ilegal,
                ) {
                    ChipTexto(tr("Arte"), activo = false) { onCambiarArte(fila.id, true) }
                    Spacer(Modifier.width(6.dp))
                    ChipTexto("Foil", activo = fila.foil) { onFoil(fila.id) }
                    Spacer(Modifier.width(6.dp))
                    BotonRedondo("-", habilitado = true) { onQuitar(fila.id) }
                }
                Spacer(Modifier.height(4.dp))
            }
        }
    }
}

@Composable
private fun RotuloDeMando(retrato: DeckEditorBridge.Retrato) {
    Text(
        when {
            retrato.usaHechizoInsignia -> tr("Zona de mando")
            retrato.comandantes.size > 1 -> tr("Comandantes")
            else -> tr("Comandante")
        },
        color = Neo.Aviso,
        style = TextStyle(fontSize = 11.sp, fontWeight = FontWeight.SemiBold),
        modifier = Modifier.padding(top = 2.dp, bottom = 3.dp),
    )
}

private fun pistaDeMandoVacio(retrato: DeckEditorBridge.Retrato): String =
    if (retrato.usaHechizoInsignia) {
        tr("Zona de mando vac\u00eda. En Oathbreaker van DOS cartas: el planeswalker en la pesta\u00f1a \u00abOathbreaker\u00bb y el instant\u00e1neo o conjuro en \u00abHechizo insignia\u00bb.")
    } else {
        tr("Comandante: ninguno todav\u00eda. Busca en la pesta\u00f1a \u00abComandante\u00bb.")
    }

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ListaDeMazo(
    modifier: Modifier,
    retrato: DeckEditorBridge.Retrato,
    grupos: List<Pair<String, List<DeckEditorBridge.Fila>>>,
    /** Lo que se dice si no hay ninguna fila que ensenyar, o null. */
    vacio: String?,
    onQuitarComandante: (Int) -> Unit,
    onCambiarArte: (Int, Boolean) -> Unit,
    onMas: (Int) -> Unit,
    onMenos: (Int) -> Unit,
    onFavorita: (Int) -> Unit,
    onFoil: (Int) -> Unit = {},
    onAlBanquillo: (Int) -> Unit = {},
    onBanquillo: (Int, Boolean) -> Unit = { _, _ -> },
    onFoilMando: (Int) -> Unit = {},
    onPortada: (Int) -> Unit = {},
    plegados: Plegados = remember { Plegados() },
    onArteBanquillo: (Int) -> Unit = {},
) {
    // EL MAZO ENTERO como serie, de grupo en grupo: deslizar en la ampliacion
    // recorre el mazo como se lee aqui (ver Zoom.serie).
    val todas = remember(grupos) { grupos.flatMap { it.second } }
    // La lista de AHORA para el boton del foil: el gesto se queda con la de cuando
    // se pinto la fila, y tras marcar foil el boton seguia diciendo "Marcar" (decision 246).
    val todasAhora = androidx.compose.runtime.rememberUpdatedState(todas)
    val serie = remember(todas) { todas.map { it.carta } }
    // Al anyadir o quitar desde la ampliada, sus copias y su "-"/"+" (decision 619).
    androidx.compose.runtime.LaunchedEffect(todas) { Zoom.refrescarCantidad() }
    val ampliar: (DeckEditorBridge.Fila) -> Unit = { fila ->
        Zoom.mostrarEnSerie(serie, todas.indexOf(fila).coerceAtLeast(0)) { i ->
            filaEnSerie(serie, todasAhora.value, i)?.let { CAMBIAR_ARTE to { filaEnSerie(serie, todasAhora.value, i)?.let { f -> onCambiarArte(f.id, false) } } }
        }
        Zoom.conExtra { i -> filaEnSerie(serie, todasAhora.value, i)?.let { f -> listOfNotNull(foilDe(f, onFoil), alBanquilloDe(f, retrato, onAlBanquillo), portadaDe(f, retrato, onPortada)) }.orEmpty() }
        // "×2" en la ampliada: una por carta, con sus copias (decision 368).
        masMenosEnLaAmpliada(serie, todasAhora, onMenos, onMas)
    }
    // AL CERRAR LA AMPLIACION, A LA ULTIMA CARTA VISTA, como la vista de cartas
    // (decision 440; Discord, 19-10-2026: *"tapping the image in zoomed view
    // doesn't highlight and scroll to that card in the list view"*).  Su
    // posicion en la lista cuenta lo que va antes: mando, aviso y titulos.
    val lista = androidx.compose.foundation.lazy.rememberLazyListState()
    val resaltada = SeguirLaAmpliacion(serie) { i ->
        var n = 0
        if (retrato.usaComandante) n++
        if (vacio != null) n++
        var hallada = -1
        var k = 0
        for ((etiqueta, filas) in grupos) {
            n++
            // Plegado, sus cartas no ocupan sitio: se va a su cabecera (decision 480).
            val plegado = plegados.esta(etiqueta)
            for (f in filas) {
                if (k == i) hallada = if (plegado) n - 1 else n
                if (!plegado) n++
                k++
            }
        }
        // A un tercio del alto y no arriba del todo: arriba la tapa el mando,
        // que se queda pegado (stickyHeader).
        if (hallada >= 0) lista.animateScrollToItem(hallada, -(lista.layoutInfo.viewportSize.height / 3))
    }
    LazyColumn(modifier, state = lista, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (retrato.usaComandante) {
            stickyHeader(key = "mando") {
                BloqueDeMando(retrato, onQuitarComandante, onCambiarArte, onFoilMando)
            }
        }
        if (vacio != null) {
            item(key = "vacio") {
                Text(vacio, color = Neo.TextoSuave, style = TextStyle(fontSize = 12.sp), modifier = Modifier.padding(top = 4.dp))
            }
        }
        for ((etiqueta, filas) in grupos) {
            item(key = "titulo-" + etiqueta) {
                // Las COPIAS, no las filas (decision 370): "Tierras (18)", no (2).
                CabeceraDeGrupo(etiqueta + " (" + filas.sumOf { it.cantidad } + ")", plegados.esta(etiqueta)) {
                    plegados.cambiar(etiqueta)
                }
            }
            if (plegados.esta(etiqueta)) continue
            items(filas, key = { "fila-" + it.id }) { fila ->
                FilaDeCarta(fila.carta, onLargo = { ampliar(fila) }, favorita = fila.favorita, onFavorita = { onFavorita(fila.id) },
                    resaltada = resaltada >= 0 && todas.getOrNull(resaltada) === fila,
                    gameChanger = fila.gameChanger, ilegal = fila.ilegal) {
                    // Las que aun no tienes (decision 369), en ambar como el escritorio.
                    if (fila.falta > 0) PastillaFalta(fila.falta)
                    if (fila.cantidad > 1) {
                        Text(
                            "x" + fila.cantidad,
                            color = Neo.TextoSuave,
                            style = TextStyle(fontSize = 12.sp),
                            modifier = Modifier.padding(end = 6.dp),
                        )
                    }
                    BotonRedondo("-", habilitado = true) { onMenos(fila.id) }
                    Spacer(Modifier.width(6.dp))
                    BotonRedondo("+", habilitado = fila.cabenMas) { onMas(fila.id) }
                }
            }
        }
        // EL BANQUILLO, al final (decision 248).  Sin filtro: es lo que no se veia.
        if (retrato.banquillo.isNotEmpty() && grupos.sumOf { it.second.size } == retrato.grupos.sumOf { it.second.size }) {
            item(key = "titulo-banquillo") {
                Text(
                    tr("Banquillo") + " (" + retrato.banquillo.sumOf { it.cantidad } + ")",
                    color = if (retrato.banquilloSobra > 0) Neo.Aviso else Neo.Acento,
                    style = TextStyle(fontSize = 11.sp, fontWeight = FontWeight.SemiBold),
                    modifier = Modifier.padding(top = 8.dp, bottom = 2.dp),
                )
            }
            items(retrato.banquillo, key = { "banquillo-" + it.id }) { fila ->
                FilaDeCarta(fila.carta, onLargo = {
                    // Con su "Cambiar arte", como las del principal (decision 615).
                    Zoom.mostrarEnSerie(retrato.banquillo.map { it.carta }, retrato.banquillo.indexOf(fila)) { i ->
                        retrato.banquillo.getOrNull(i)?.let { f -> CAMBIAR_ARTE to { onArteBanquillo(f.id) } }
                    }
                    Zoom.conCantidad { i -> retrato.banquillo.getOrNull(i)?.cantidad ?: 0 }
                }, gameChanger = fila.gameChanger, ilegal = fila.ilegal) {
                    if (fila.cantidad > 1) {
                        Text(
                            "x" + fila.cantidad,
                            color = Neo.TextoSuave,
                            style = TextStyle(fontSize = 12.sp),
                            modifier = Modifier.padding(end = 6.dp),
                        )
                    }
                    BotonRedondo("↑", habilitado = true) { onBanquillo(fila.id, true) }
                    Spacer(Modifier.width(6.dp))
                    BotonRedondo("-", habilitado = true) { onBanquillo(fila.id, false) }
                }
            }
        }
    }
}

/**
 * EL CATALOGO COMO CARTAS: lo que se puede anyadir, en rejilla.
 *
 * Caben menos que en la lista y es a proposito: aqui la carta se reconoce por
 * el dibujo, no por el nombre.  **Tocar anyade** (o elige el comandante, en su
 * pestanya), y debajo van el "-" y el "+" como en el mazo; mantener pulsado
 * amplia como en todas partes.  Lo que ya no cabe en el mazo se atenua en vez
 * de esconderse: sigue siendo parte del pool y hay que poder mirarla.
 */
@Composable
private fun VisualDeCatalogo(
    modifier: Modifier,
    filas: List<DeckEditorBridge.Fila>,
    serie: List<CardBrief>,
    hayMas: Boolean,
    onCargarMas: () -> Unit,
    onTocar: (DeckEditorBridge.Fila) -> Unit,
    habilitada: (DeckEditorBridge.Fila) -> Boolean,
    conControles: Boolean,
    onMenos: (Int) -> Unit,
    onMas: (Int) -> Unit,
    onFavorita: (Int) -> Unit,
    accionPara: ((Int) -> Pair<String, () -> Unit>?)? = null,
    interruptorPara: ((Int) -> Unit)? = null,
    plegados: Plegados = remember { Plegados() },
) {
    // Al cerrar la ampliacion, a la ultima carta vista (decision 361).  Las de
    // un grupo plegado no ocupan sitio: se va a su cabecera (decision 480).
    val rejilla = androidx.compose.foundation.lazy.grid.rememberLazyGridState()
    val resaltada = SeguirLaAmpliacion(serie) { i ->
        var n = 0
        for (k in 0..minOf(i, filas.lastIndex)) {
            val g = filas[k].grupo
            if (g.isNotEmpty() && g != filas.getOrNull(k - 1)?.grupo) n++
            if (k < i && !(g.isNotEmpty() && plegados.esta(g))) n++
        }
        val g = filas.getOrNull(i)?.grupo.orEmpty()
        rejilla.animateScrollToItem(if (g.isNotEmpty() && plegados.esta(g)) maxOf(0, n - 1) else n)
    }
    val ancho = rememberZoomDeRejilla(ZOOM_CATALOGO, 76f)
    // El "-" y el "+" de la ampliada (decision 619).
    val filasAhora = androidx.compose.runtime.rememberUpdatedState(filas)
    androidx.compose.runtime.LaunchedEffect(filas) { Zoom.refrescarCantidad() }
    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = ancho.dp),
        state = rejilla,
        modifier = modifier.pellizcoDeRejilla(ancho),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        filas.forEachIndexed { i, fila ->
          // La cabecera de su grupo, a lo ancho (decision 327).
          if (fila.grupo.isNotEmpty() && fila.grupo != filas.getOrNull(i - 1)?.grupo) {
            item(key = "grupo-" + fila.grupo,
                span = { androidx.compose.foundation.lazy.grid.GridItemSpan(maxLineSpan) }) {
                CabeceraDeGrupo(fila.grupo, plegados.esta(fila.grupo)) { plegados.cambiar(fila.grupo) }
            }
          }
          if (fila.grupo.isNotEmpty() && plegados.esta(fila.grupo)) return@forEachIndexed
          item(key = "cat-" + fila.id) {
            CartaDeEditor(
                fila = fila,
                cantidad = fila.cantidad,
                tienes = fila.tienes,
                atenuada = !habilitada(fila),
                // Con controles (las cartas, no los candidatos a comandante) el
                // toque corto AMPLIA, como el largo, y no anyade (decision 383,
                // Discord: *"far too easy to accidentally tap and add cards
                // without knowing it"*).  Anyadir y quitar, con el "+" y el "-".
                onTocar = {
                    if (conControles) {
                        Zoom.mostrarEnSerie(serie, i, accionPara)
                        interruptorPara?.let { Zoom.conInterruptor(it) }
                        masMenosEnLaAmpliada(serie, filasAhora, onMenos, onMas)
                    } else onTocar(fila)
                },
                onLargo = {
                    Zoom.mostrarEnSerie(serie, i, accionPara)
                    interruptorPara?.let { Zoom.conInterruptor(it) }
                    if (conControles) masMenosEnLaAmpliada(serie, filasAhora, onMenos, onMas)
                },
                favorita = if (conControles) fila.favorita else null,
                onFavorita = { onFavorita(fila.id) },
                menos = if (conControles) (fila.cantidad > 0) to { onMenos(fila.id) } else null,
                mas = if (conControles) fila.cabenMas to { onMas(fila.id) } else null,
                resaltada = resaltada == i,
            )
          }
        }
        if (hayMas) {
            item(key = "cargar-mas", span = { androidx.compose.foundation.lazy.grid.GridItemSpan(maxLineSpan) }) {
                Box(Modifier.fillMaxWidth().padding(vertical = 8.dp), contentAlignment = Alignment.Center) {
                    BotonPlano(tr("Cargar m\u00e1s")) { onCargarMas() }
                }
            }
        }
    }
}

/**
 * LA VISTA VISUAL: el mazo como una rejilla de cartas de verdad, igual que el
 * "modo visual" del escritorio (`DeckStackView`).  Sirve para lo que la lista
 * no puede: repasar el mazo por como se ve en la mesa, no por su nombre.
 *
 * La zona de mando va primero, como en la lista, pero aqui NO se queda fija:
 * una carta entera pegada arriba se comeria media columna en un movil.
 */
@Composable
private fun VisualDeMazo(
    modifier: Modifier,
    retrato: DeckEditorBridge.Retrato,
    grupos: List<Pair<String, List<DeckEditorBridge.Fila>>>,
    vacio: String?,
    onQuitarComandante: (Int) -> Unit,
    onCambiarArte: (Int, Boolean) -> Unit,
    onMas: (Int) -> Unit,
    onMenos: (Int) -> Unit,
    onFavorita: (Int) -> Unit,
    onFoil: (Int) -> Unit = {},
    onAlBanquillo: (Int) -> Unit = {},
    onFoilMando: (Int) -> Unit = {},
    onPortada: (Int) -> Unit = {},
    onBanquillo: (Int, Boolean) -> Unit = { _, _ -> },
    onArteBanquillo: (Int) -> Unit = {},
    plegados: Plegados = remember { Plegados() },
) {
    val todas = remember(grupos) { grupos.flatMap { it.second } }
    // La lista de AHORA para el boton del foil: el gesto se queda con la de cuando
    // se pinto la fila, y tras marcar foil el boton seguia diciendo "Marcar" (decision 246).
    val todasAhora = androidx.compose.runtime.rememberUpdatedState(todas)
    val serie = remember(todas) { todas.map { it.carta } }
    // Al anyadir o quitar desde la ampliada, sus copias y su "-"/"+" (decision 619).
    androidx.compose.runtime.LaunchedEffect(todas) { Zoom.refrescarCantidad() }
    val todoElAncho: (androidx.compose.foundation.lazy.grid.LazyGridItemSpanScope) -> androidx.compose.foundation.lazy.grid.GridItemSpan =
        { androidx.compose.foundation.lazy.grid.GridItemSpan(it.maxLineSpan) }
    // Al cerrar la ampliacion, a la ultima carta vista (decision 361).  Su
    // posicion en la rejilla cuenta lo que va antes: mando, aviso y titulos.
    val rejilla = androidx.compose.foundation.lazy.grid.rememberLazyGridState()
    val resaltada = SeguirLaAmpliacion(serie) { i ->
        var n = 0
        if (retrato.usaComandante) n += 1 + maxOf(1, retrato.comandantes.size)
        if (vacio != null) n++
        var hallada = -1
        var k = 0
        for ((etiqueta, filas) in grupos) {
            n++
            // Plegado, sus cartas no ocupan sitio: se va a su cabecera (decision 480).
            val plegado = plegados.esta(etiqueta)
            for (f in filas) {
                if (k == i) hallada = if (plegado) n - 1 else n
                if (!plegado) n++
                k++
            }
        }
        if (hallada >= 0) rejilla.animateScrollToItem(hallada)
    }
    val ancho = rememberZoomDeRejilla(ZOOM_MAZO, 76f)
    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = ancho.dp),
        state = rejilla,
        modifier = modifier.pellizcoDeRejilla(ancho),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (retrato.usaComandante) {
            item(key = "mando-titulo", span = todoElAncho) { RotuloDeMando(retrato) }
            if (retrato.comandantes.isEmpty()) {
                item(key = "mando-vacio", span = todoElAncho) {
                    Text(pistaDeMandoVacio(retrato), color = Neo.TextoSuave, style = TextStyle(fontSize = 12.sp))
                }
            } else {
                items(retrato.comandantes, key = { "mando-" + it.id }) { fila ->
                    CartaDeMando(fila, onQuitarComandante, onCambiarArte, onFoilMando)
                }
            }
        }
        if (vacio != null) {
            item(key = "vacio", span = todoElAncho) {
                Text(vacio, color = Neo.TextoSuave, style = TextStyle(fontSize = 12.sp), modifier = Modifier.padding(top = 4.dp))
            }
        }
        for ((etiqueta, filas) in grupos) {
            item(key = "titulo-" + etiqueta, span = todoElAncho) {
                // Las COPIAS, no las filas (decision 370): "Tierras (18)", no (2).
                CabeceraDeGrupo(etiqueta + " (" + filas.sumOf { it.cantidad } + ")", plegados.esta(etiqueta)) {
                    plegados.cambiar(etiqueta)
                }
            }
            if (plegados.esta(etiqueta)) continue
            items(filas, key = { "carta-" + it.id }) { fila ->
                CartaDeEditor(
                    fila = fila,
                    // En el mazo "x1" es lo normal y no se dice.
                    cantidad = if (fila.cantidad > 1) fila.cantidad else 0,
                    atenuada = false,
                    // El toque AMPLIA, como el largo; otra copia, con el "+" (decision 383).
                    onTocar = {
                        Zoom.mostrarEnSerie(serie, todas.indexOf(fila).coerceAtLeast(0)) { i ->
                            filaEnSerie(serie, todasAhora.value, i)?.let { CAMBIAR_ARTE to { filaEnSerie(serie, todasAhora.value, i)?.let { f -> onCambiarArte(f.id, false) } } }
                        }
                        Zoom.conExtra { i -> filaEnSerie(serie, todasAhora.value, i)?.let { f -> listOfNotNull(foilDe(f, onFoil), alBanquilloDe(f, retrato, onAlBanquillo), portadaDe(f, retrato, onPortada)) }.orEmpty() }
                        masMenosEnLaAmpliada(serie, todasAhora, onMenos, onMas)
                    },
                    onLargo = {
                        Zoom.mostrarEnSerie(serie, todas.indexOf(fila).coerceAtLeast(0)) { i ->
                            filaEnSerie(serie, todasAhora.value, i)?.let { CAMBIAR_ARTE to { filaEnSerie(serie, todasAhora.value, i)?.let { f -> onCambiarArte(f.id, false) } } }
                        }
                        Zoom.conExtra { i -> filaEnSerie(serie, todasAhora.value, i)?.let { f -> listOfNotNull(foilDe(f, onFoil), alBanquilloDe(f, retrato, onAlBanquillo), portadaDe(f, retrato, onPortada)) }.orEmpty() }
                        masMenosEnLaAmpliada(serie, todasAhora, onMenos, onMas)
                    },
                    favorita = fila.favorita,
                    onFavorita = { onFavorita(fila.id) },
                    menos = true to { onMenos(fila.id) },
                    mas = fila.cabenMas to { onMas(fila.id) },
                    resaltada = resaltada >= 0 && todas.getOrNull(resaltada) === fila,
                )
            }
        }
        // EL BANQUILLO, al final, como en la lista (Discord, 15-11-2026: *"Sideboard
        // does not show in tile view, but does show in list view"*).  Mismas reglas
        // que alli (decision 248): sin filtro puesto, "↑" lo pasa al mazo y "-" lo
        // quita; tocarlo lo amplia con su "Cambiar arte" (decision 615).
        if (retrato.banquillo.isNotEmpty() && grupos.sumOf { it.second.size } == retrato.grupos.sumOf { it.second.size }) {
            item(key = "titulo-banquillo", span = todoElAncho) {
                Text(
                    tr("Banquillo") + " (" + retrato.banquillo.sumOf { it.cantidad } + ")",
                    color = if (retrato.banquilloSobra > 0) Neo.Aviso else Neo.Acento,
                    style = TextStyle(fontSize = 11.sp, fontWeight = FontWeight.SemiBold),
                    modifier = Modifier.padding(top = 8.dp, bottom = 2.dp),
                )
            }
            items(retrato.banquillo, key = { "banquillo-" + it.id }) { fila ->
                val ampliar = {
                    Zoom.mostrarEnSerie(retrato.banquillo.map { it.carta }, retrato.banquillo.indexOf(fila)) { i ->
                        retrato.banquillo.getOrNull(i)?.let { f -> CAMBIAR_ARTE to { onArteBanquillo(f.id) } }
                    }
                    Zoom.conCantidad { i -> retrato.banquillo.getOrNull(i)?.cantidad ?: 0 }
                }
                CartaDeEditor(
                    fila = fila,
                    cantidad = if (fila.cantidad > 1) fila.cantidad else 0,
                    atenuada = false,
                    onTocar = ampliar,
                    onLargo = ampliar,
                    favorita = null,
                    onFavorita = {},
                    menos = true to { onBanquillo(fila.id, false) },
                    mas = true to { onBanquillo(fila.id, true) },
                    masTexto = "↑",
                )
            }
        }
    }
}

/** El comandante en la rejilla: con su marco de oro, y "Arte" y "-" debajo, como en la lista. */
@Composable
private fun CartaDeMando(
    fila: DeckEditorBridge.Fila,
    onQuitar: (Int) -> Unit,
    onCambiarArte: (Int, Boolean) -> Unit,
    onFoil: (Int) -> Unit = {},
) {
    Column {
        Box {
            CardFace(
                fila.carta,
                Modifier.fillMaxWidth().combinedClickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onLongClick = { ampliarDeMando(fila, onCambiarArte, onFoil) },
                    onClick = {},
                ),
                destacada = true,
                esquina = 6.dp,
            )
            if (fila.ilegal) Box(Modifier.matchParentSize().veloIlegal())
            if (fila.gameChanger) Box(Modifier.align(Alignment.TopStart).padding(2.dp)) { IndicadorGameChanger(15.dp) }
        }
        Spacer(Modifier.height(3.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
            ChipTexto(tr("Arte"), activo = false) { onCambiarArte(fila.id, true) }
            Spacer(Modifier.width(4.dp))
            ChipTexto("Foil", activo = fila.foil) { onFoil(fila.id) }
            Spacer(Modifier.width(4.dp))
            BotonRedondo("-", habilitado = true) { onQuitar(fila.id) }
        }
    }
}

/**
 * El comandante ampliado, con "Cambiar arte" Y el foil (decision 267): antes
 * solo llevaba el arte, y el foil de las demas cartas (decision 246) no
 * llegaba a la zona de mando.
 */
private fun ampliarDeMando(
    fila: DeckEditorBridge.Fila,
    onCambiarArte: (Int, Boolean) -> Unit,
    onFoil: (Int) -> Unit,
) {
    Zoom.mostrar(fila.carta, conAccion = CAMBIAR_ARTE to { onCambiarArte(fila.id, true) })
    Zoom.conExtra { listOf(foilDe(fila, onFoil)) }
}

/**
 * UNA CARTA DE LA VISTA VISUAL, la misma en el catalogo y en el mazo.
 *
 * Pedido desde itch.io (28-09-2026) con un boceto: *"made it just like when
 * the card is in our hand"*.  A 76 dp el nombre IMPRESO del escaneo no se lee,
 * asi que va encima en una tira escrita por nosotros - la de la baldosa de la
 * mesa (decision 73) -, con la estrella a su izquierda y las copias a su
 * derecha; el coste, abajo.  Y debajo de la carta, "-" y "+" como en la lista:
 * la vista visual ya no tiene menos botones que la otra.
 *
 * La estrella lleva su propio toque y se come el suyo: tocarla no anyade la
 * carta.
 *
 * @param tienes cuantas tienes en la coleccion, o -1 si no se cuentan.  Con
 *   numero la esquina dice "llevas/tienes" ("0/2"), como el escritorio
 *   (`DeckBuilderScreen.countLabel`): itch.io, 10-10-2026, *"some indication
 *   that I have two Fear cards in my collection in the first instance"* - el
 *   "x2" solo salia al meterlas, y la lista lo dice pero la vista visual no.
 * @param favorita null = sin estrella
 * @param menos / mas (encendido, accion), o null para no pintar el boton
 */
@Composable
private fun CartaDeEditor(
    fila: DeckEditorBridge.Fila,
    cantidad: Int,
    tienes: Int = -1,
    atenuada: Boolean,
    onTocar: () -> Unit,
    onLargo: () -> Unit,
    favorita: Boolean?,
    onFavorita: () -> Unit,
    menos: Pair<Boolean, () -> Unit>?,
    mas: Pair<Boolean, () -> Unit>?,
    /** La ultima ampliada, al cerrar (decision 361): con un borde. */
    resaltada: Boolean = false,
    /** El del boton de la derecha: "+", o "↑" en el banquillo (al mazo). */
    masTexto: String = "+",
) {
    Column(Modifier.alpha(if (atenuada) 0.4f else 1f)) {
        Box(
            Modifier
                .then(if (resaltada) Modifier.border(3.dp, Neo.Acento, RoundedCornerShape(7.dp)) else Modifier)
                .combinedClickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onLongClick = onLargo,
                onClick = onTocar,
            ),
        ) {
            // Con "Todas las cartas", las que no tienes en gris (decision 369).
            // Gris y no transparente: transparente ya es "no cabe".  Solo la
            // carta: la pastilla "falta" de encima sigue en ambar.
            CardFace(fila.carta, Modifier.fillMaxWidth().then(if (fila.sinTener) Modifier.enGris() else Modifier), esquina = 6.dp)

            if (fila.ilegal) Box(Modifier.matchParentSize().veloIlegal())
            Row(
                Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .background(Neo.Mesa.copy(alpha = 0.82f))
                    .padding(horizontal = 3.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (fila.gameChanger) {
                    IndicadorGameChanger(12.dp)
                    Spacer(Modifier.width(2.dp))
                }
                if (favorita != null) {
                    Estrella(favorita, onFavorita, tamano = 12.sp)
                    Spacer(Modifier.width(2.dp))
                }
                Text(
                    fila.carta.nombre,
                    color = Neo.Texto,
                    style = TextStyle(fontSize = 9.sp, fontWeight = FontWeight.SemiBold, lineHeight = 11.sp),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                // Sin el "0/0" en las que no tienes: en cada carta, no dice nada.
                if ((tienes >= 0 || cantidad > 0) && !(fila.sinTener && cantidad == 0)) {
                    Text(
                        if (tienes >= 0) "$cantidad/$tienes" else "x" + cantidad,
                        color = if (cantidad > 0) Neo.Acento else Neo.TextoSuave,
                        style = TextStyle(fontSize = 9.sp, fontWeight = FontWeight.Bold),
                        modifier = Modifier.padding(start = 2.dp),
                    )
                }
            }

            if (fila.carta.coste.isNotBlank()) {
                Box(
                    Modifier
                        .align(Alignment.BottomStart)
                        .padding(3.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(Neo.Mesa.copy(alpha = 0.7f))
                        .padding(horizontal = 2.dp, vertical = 1.dp),
                ) {
                    CosteDeMana(fila.carta.coste, tamano = 10.dp)
                }
            }
            if (fila.falta > 0) {
                // Por ENCIMA de la linea del coste: en una carta estrecha (un
                // movil en vertical) los dos abajo se pisaban.
                Box(Modifier.align(Alignment.BottomEnd).padding(end = 0.dp, bottom = 24.dp)) { PastillaFalta(fila.falta) }
            }
        }
        if (menos != null || mas != null) {
            Spacer(Modifier.height(3.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                menos?.let { (encendido, accion) -> BotonRedondo("-", habilitado = encendido, onPulsar = accion) }
                if (menos != null && mas != null) Spacer(Modifier.width(6.dp))
                mas?.let { (encendido, accion) -> BotonRedondo(masTexto, habilitado = encendido, onPulsar = accion) }
            }
        }
    }
}

/**
 * LA ESTRELLA DE FAVORITA.  Ver `DeckEditorBridge.alternarFavorita`: se guarda
 * en `cardprefs.xml`, por nombre, igual que en el Forge clasico.
 */
@Composable
private fun Estrella(activa: Boolean, onPulsar: () -> Unit, modifier: Modifier = Modifier, tamano: androidx.compose.ui.unit.TextUnit = 16.sp) {
    Text(
        if (activa) "\u2605" else "\u2606",
        color = if (activa) Neo.Aviso else Neo.TextoSuave,
        style = TextStyle(fontSize = tamano, lineHeight = tamano),
        modifier = modifier.clickable(
            interactionSource = remember { MutableInteractionSource() },
            indication = null,
            onClick = onPulsar,
        ),
    )
}

private val CAMBIAR_ARTE: String get() = tr("Cambiar arte")

/** "Al banquillo", en la ampliacion de una fila del mazo (decision 249); null si el mazo no tiene banquillo. */
private fun alBanquilloDe(fila: DeckEditorBridge.Fila, retrato: DeckEditorBridge.Retrato, onAlBanquillo: (Int) -> Unit): Pair<String, () -> Unit>? =
    if (!retrato.tieneBanquillo) null else tr("Al banquillo") to { onAlBanquillo(fila.id) }

/** El boton del foil de una fila del mazo, en la ampliacion (decision 246). */
/**
 * "Usar como portada del mazo" (decision 466): la carta que se ve al elegirlo.
 * Solo sin comandante.  Los textos son los del escritorio, del jar.
 */
private fun portadaDe(fila: DeckEditorBridge.Fila, retrato: DeckEditorBridge.Retrato, onPortada: (Int) -> Unit): Pair<String, () -> Unit>? =
    if (retrato.usaComandante) null
    else forge.neo.NeoText.get(if (fila.portada) "deck.cover.unset" else "deck.cover.set") to { onPortada(fila.id) }

/**
 * LA FILA DE AHORA DE LA CARTA [i] DE LA SERIE, buscada por la carta y no por
 * la posicion (decision 777; Discord, 06 y 07-12-2026: *"while swiping through
 * enlarged cards ... the game kicks me out"*).  La serie de la ampliada es la
 * lista de cuando se abrio; [filas] es la de AHORA.  Si mientras tanto sale una
 * carta del mazo (el "-" de la ampliada en la ultima copia, o "Al banquillo"),
 * la de ahora tiene una menos: `filas[i]` reventaba en el hilo principal al
 * deslizar hasta la ultima, y antes de eso los botones eran los de la carta de
 * al lado.  null si la carta ya no esta: sin botones, que es la verdad.
 */
private fun filaEnSerie(serie: List<CardBrief>, filas: List<DeckEditorBridge.Fila>, i: Int): DeckEditorBridge.Fila? {
    val c = serie.getOrNull(i) ?: return null
    return filas.firstOrNull { it.carta == c }
}

/**
 * EL ARTE DE TODO EL MAZO de golpe (decision 874): el `DeckArtPanel` del
 * escritorio.  Se marcan expansiones, abajo dice cuantas cartas cambiarian, y
 * "Volver al arte de antes" si ya se ha cambiado, que el editor no deshace.
 */
@Composable
private fun CambiarTodoElArte(
    artes: DeckEditorBridge.ArtesDelMazo,
    onCerrar: () -> Unit,
    onHecho: (DeckEditorBridge.Retrato) -> Unit,
) {
    var marcadas by remember(artes) { mutableStateOf(emptyList<String>()) }
    val cambian = remember(artes, marcadas) { artes.cambiarian(marcadas) }
    ElegirExpansion(
        expansiones = artes.expansiones,
        onElegir = {},
        onCerrar = onCerrar,
        marcadas = marcadas,
        onMarcar = { marcadas = it },
        titulo = forge.neo.NeoText.get("deckArt.title"),
        ayuda = forge.neo.NeoText.get("deckArt.hint"),
        otroBoton = {
            BotonPlano(forge.neo.NeoText.get("deckArt.between"), habilitado = marcadas.size >= 2) {
                marcadas = artes.conLasDeEnMedio(marcadas)
            }
        },
        pie = {
            androidx.compose.foundation.layout.FlowRow(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    if (marcadas.isEmpty()) forge.neo.NeoText.get("deckArt.none")
                    else forge.neo.NeoText.get("deckArt.count", cambian, artes.total),
                    color = Neo.Texto, style = TextStyle(fontSize = 13.sp), modifier = Modifier.weight(1f),
                )
                if (artes.sePuedeVolver) {
                    BotonPlano(forge.neo.NeoText.get("deckArt.undo")) { DeckEditorBridge.volverAlArteDeAntes(onHecho) }
                }
                BotonPlano(forge.neo.NeoText.get("deckArt.go"), habilitado = cambian > 0, resaltado = cambian > 0) {
                    DeckEditorBridge.cambiarTodoElArte(artes, marcadas, onHecho)
                }
            }
        },
    )
}

private fun foilDe(fila: DeckEditorBridge.Fila, onFoil: (Int) -> Unit): Pair<String, () -> Unit> =
    forge.neo.NeoText.get(if (fila.foil) "deck.removeFoil" else "deck.makeFoil") to { onFoil(fila.id) }

/**
 * ELEGIR CON QUE ARTE VA UNA CARTA.  El `PrintingDialog` del escritorio.
 *
 * Se ensenyan las CARTAS y no una lista de codigos de edicion, porque la
 * pregunta que se hace el jugador es *cual me gusta mas*; el codigo y el
 * numero van debajo para quien busque una concreta.  Es una rejilla perezosa:
 * un Sol Ring tiene mas de cien impresiones, y solo se pide a Scryfall el arte
 * de las que se ven.
 *
 * En el editor cambia TODAS las copias y lo deja como arte preferido en Forge
 * (`DeckEditor.switchPrinting`): la proxima vez que salga esa carta - en otro
 * mazo o en el catalogo - sale con este arte.  La Enciclopedia lo usa para
 * MIRAR los artes (decision 162): de ahi el titulo, la ayuda y el [extra]
 * propios.  Mantener pulsado amplia, y deslizando se pasa de un arte a otro.
 */
/**
 * CUANTAS COPIAS se llevan el arte (decision 244): "- 15 de 30 + Todas (30)".
 * De fabrica todas, que es lo que hacia siempre.
 */
@Composable
internal fun ContadorDeCopias(copias: Int, total: Int, onCopias: (Int) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(tr("¿Cuántas copias?"), color = Neo.Texto, style = TextStyle(fontSize = 13.sp))
        BotonPlano("-", habilitado = copias > 1) { onCopias(copias - 1) }
        Text(
            tr("{0} de {1} copias", copias, total),
            color = Neo.Texto,
            style = TextStyle(fontSize = 15.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold),
            modifier = Modifier.widthIn(min = 64.dp),
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        )
        BotonPlano("+", habilitado = copias < total) { onCopias(copias + 1) }
        BotonPlano(tr("Todas ({0})", total), habilitado = copias < total) { onCopias(total) }
    }
}

@Composable
internal fun SelectorDeArte(
    titulo: String,
    ayuda: String,
    impresiones: List<DeckEditorBridge.Impresion>,
    onCancelar: () -> Unit,
    onElegir: (Int) -> Unit,
    extra: Pair<String, () -> Unit>? = null,
    /** El texto del boton de salir, si elegir no cierra (las fichas, decision 854). */
    cerrar: String? = null,
    /** Debajo del titulo: el contador de copias del editor (decision 244). */
    cabecera: (@Composable () -> Unit)? = null,
) {
    androidx.activity.compose.BackHandler(onBack = onCancelar)
    // "SOLO FULL ART" (decision 616, Discord 03-11-2026: "searching for one in
    // specific is hard").  Solo si hay de las dos clases: con una Island salen
    // cientos, con la mayoria de cartas no sale el boton.  Vale para todos los
    // selectores (editor, Enciclopedia, Quest, Ascenso): lo trae cada Impresion.
    val conFiltro = remember(impresiones) { impresiones.any { it.fullArt } && impresiones.any { !it.fullArt } }
    var soloFullArt by remember { mutableStateOf(false) }
    val visibles = remember(impresiones, soloFullArt, conFiltro) {
        if (soloFullArt && conFiltro) impresiones.filter { it.fullArt } else impresiones
    }
    Box(
        Modifier
            .fillMaxSize()
            .background(Neo.Mesa.copy(alpha = 0.96f))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {},
    ) {
        Column(Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 12.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(titulo, color = Neo.Texto, style = MaterialTheme.typography.titleMedium)
                    Text(
                        ayuda,
                        color = Neo.TextoSuave,
                        style = TextStyle(fontSize = 12.sp),
                    )
                }
                extra?.let { (texto, hacer) ->
                    BotonPlano(texto, onPulsar = hacer)
                    Spacer(Modifier.width(8.dp))
                }
                BotonPlano(cerrar ?: tr("Cancelar"), onPulsar = onCancelar)
            }
            cabecera?.let {
                Spacer(Modifier.height(8.dp))
                it()
            }
            if (conFiltro) {
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    BotonPlano(tr("Solo full art"), resaltado = soloFullArt) { soloFullArt = !soloFullArt }
                    Spacer(Modifier.width(8.dp))
                    Text(
                        tr("{0} de {1}", visibles.size, impresiones.size),
                        color = Neo.TextoSuave,
                        style = TextStyle(fontSize = 12.sp),
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            val anchoArte = rememberZoomDeRejilla(ZOOM_ARTES, 118f)
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = anchoArte.dp),
                modifier = Modifier.weight(1f).fillMaxWidth().pellizcoDeRejilla(anchoArte),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items(visibles, key = { "arte-" + it.id }) { imp ->
                    Column(
                        Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .combinedClickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                // Amplia DENTRO de la lista: deslizando se pasa
                                // de un arte a otro a tamanyo de lectura.
                                onLongClick = {
                                    Zoom.mostrarEnSerie(visibles.map { it.carta }, visibles.indexOf(imp))
                                },
                                onClick = { onElegir(imp.id) },
                            ),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Box {
                            CardFace(imp.carta, Modifier.fillMaxWidth(), destacada = imp.esLaActual)
                            if (imp.esLaActual) {
                                Box(
                                    Modifier
                                        .align(Alignment.TopEnd)
                                        .padding(4.dp)
                                        .clip(RoundedCornerShape(4.dp))
                                        .background(Neo.Aviso)
                                        .padding(horizontal = 5.dp, vertical = 1.dp),
                                ) {
                                    Text(
                                        tr("ACTUAL"),
                                        color = Neo.Mesa,
                                        style = TextStyle(fontSize = 9.sp, fontWeight = FontWeight.Bold),
                                    )
                                }
                            }
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(
                            imp.rotulo,
                            color = if (imp.esLaActual) Neo.Aviso else Neo.TextoSuave,
                            style = TextStyle(fontSize = 10.sp, lineHeight = 13.sp),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (!imp.tuya) {
                            Text(
                                tr("No la tienes"),
                                color = Neo.Peligro,
                                style = TextStyle(fontSize = 10.sp, fontWeight = FontWeight.Bold),
                            )
                        }
                    }
                }
            }
        }
    }
}

/** La curva de mana y los simbolos de color, en un vistazo. */
@Composable
private fun CurvaDeManaPanel(retrato: DeckEditorBridge.Retrato, opaco: Boolean = false) =
    CurvaDeManaPanel(retrato.curvaDeMana, retrato.costeMedio, retrato.pipsDeColor, opaco, retrato.coloresDeTierras)

/** La misma, con los numeros sueltos: la usa el mazo de Rogue Commander (decision 804). */
@Composable
internal fun CurvaDeManaPanel(curva: List<Int>, costeMedio: Double, pipsDeColor: List<Int>, opaco: Boolean = false, tierras: List<Int> = emptyList()) {
    val maxCurva = (curva.maxOrNull() ?: 0).coerceAtLeast(1)

    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(if (opaco) Neo.Panel else Neo.Panel.copy(alpha = 0.5f))
            .then(if (opaco) Modifier.border(1.dp, Neo.Borde, RoundedCornerShape(8.dp)) else Modifier)
            .padding(10.dp),
    ) {
        Row(Modifier.fillMaxWidth()) {
            Text(tr("Curva de man\u00e1"), color = Neo.TextoSuave, style = TextStyle(fontSize = 11.sp), modifier = Modifier.weight(1f))
            Text(
                tr("coste medio {0}", conUnDecimal(costeMedio)),
                color = Neo.TextoSuave,
                style = TextStyle(fontSize = 11.sp),
            )
        }
        Spacer(Modifier.height(6.dp))

        Row(Modifier.fillMaxWidth().height(48.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            curva.forEachIndexed { i, valor ->
                Column(Modifier.weight(1f).fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.BottomCenter) {
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .height((36 * valor / maxCurva).dp.coerceAtLeast(if (valor > 0) 3.dp else 0.dp))
                                .clip(RoundedCornerShape(2.dp))
                                .background(Neo.Acento),
                        )
                    }
                    Text(
                        if (i == curva.lastIndex) (curva.lastIndex.toString() + "+") else i.toString(),
                        color = Neo.TextoSuave,
                        style = TextStyle(fontSize = 8.sp),
                    )
                }
            }
        }

        Spacer(Modifier.height(8.dp))

        ResumenDeColores(pipsDeColor)
        // Que colores DAN las tierras, debajo de lo que piden los hechizos (decision 848).
        if (tierras.any { it > 0 }) {
            Spacer(Modifier.height(4.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    forge.neo.NeoText.get("stats.landColours"),
                    color = Neo.TextoSuave,
                    style = TextStyle(fontSize = 10.sp),
                )
                Spacer(Modifier.width(8.dp))
                ResumenDeColores(tierras)
            }
        }
    }
}

/** Los simbolos de coste por color, W U B R G, en una linea. */
@Composable
private fun ResumenDeColores(pips: List<Int>, modifier: Modifier = Modifier) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        val letras = listOf("W", "U", "B", "R", "G")
        pips.forEachIndexed { i, valor ->
            if (i < letras.size) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(letras[i], color = Neo.TextoSuave, style = TextStyle(fontSize = 10.sp, fontWeight = FontWeight.Bold))
                    Spacer(Modifier.width(3.dp))
                    Text(valor.toString(), color = Neo.Texto, style = TextStyle(fontSize = 10.sp))
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Importar dentro del editor (pegar o URL, sin salir del mazo)
// ---------------------------------------------------------------------------

@Composable
private fun ImportarEnEditorDialog(
    onCerrar: () -> Unit,
    onImportado: (DeckEditorBridge.ResumenImportEnEditor) -> Unit,
) {
    var texto by remember { mutableStateOf("") }
    var cargando by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    Box(
        Modifier
            .fillMaxSize()
            .background(Neo.Mesa.copy(alpha = 0.88f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = { if (!cargando) onCerrar() },
            ),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .padding(24.dp)
                .widthIn(max = 560.dp)
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(Neo.Panel)
                .border(1.dp, Neo.Acento.copy(alpha = 0.55f), RoundedCornerShape(14.dp))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = cerrarTeclado(),
                )
                .padding(18.dp),
        ) {
            Column {
                Text(tr("A\u00f1adir mazo a este"), style = MaterialTheme.typography.titleLarge, color = Neo.Texto)
                Spacer(Modifier.height(4.dp))
                Text(
                    tr("Pega una decklist o un enlace. El comandante que traiga se fija primero, y las cartas se meten TODAS: lo que no quepa se puede quitar despu\u00e9s con \u00abLimpiar\u00bb."),
                    color = Neo.TextoSuave,
                    style = MaterialTheme.typography.bodyMedium,
                )
                Spacer(Modifier.height(14.dp))

                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(150.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(Neo.Mesa)
                        .border(1.dp, Neo.Borde, RoundedCornerShape(8.dp))
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                ) {
                    BasicTextField(
                        value = texto,
                        onValueChange = { texto = it; error = null },
                        textStyle = TextStyle(color = Neo.Texto, fontSize = 14.sp),
                        cursorBrush = SolidColor(Neo.Acento),
                        modifier = Modifier.fillMaxSize(),
                    )
                    if (texto.isEmpty()) {
                        Text(
                            tr("https://moxfield.com/decks/... o pega la lista aqu\u00ed"),
                            color = Neo.TextoSuave,
                            style = TextStyle(fontSize = 14.sp),
                        )
                    }
                }

                if (error != null) {
                    Spacer(Modifier.height(10.dp))
                    Text(error ?: "", color = Neo.Aviso, style = MaterialTheme.typography.bodyMedium)
                }

                Spacer(Modifier.height(16.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    BotonPlano(tr("Cancelar"), habilitado = !cargando) { onCerrar() }
                    Spacer(Modifier.width(10.dp))
                    BotonGrande(
                        texto = if (cargando) tr("A\u00f1adiendo...") else tr("A\u00f1adir"),
                        habilitado = !cargando && texto.isNotBlank(),
                    ) {
                        cargando = true
                        error = null
                        DeckEditorBridge.importarEnEditor(texto) { resumen, motivo ->
                            cargando = false
                            if (resumen != null) onImportado(resumen) else error = motivo
                        }
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Confirmacion / informacion (salir sin guardar, borrar, limpiar, exportar)
// ---------------------------------------------------------------------------

/**
 * LAS ACCIONES DE AUTOVENDER DE UNA CARTA (decision 223), las mismas que el menu
 * de clic derecho del escritorio y con sus mismos textos (vienen del jar).  Una
 * que no se puede hacer sale apagada y con su motivo ("no te sobra ninguna").
 */
@Composable
private fun DialogoDeAutoventa(
    nombre: String,
    acciones: List<DeckEditorBridge.AccionDeCatalogo>,
    onCerrar: () -> Unit,
    onElegir: (DeckEditorBridge.AccionDeCatalogo) -> Unit,
) {
    androidx.activity.compose.BackHandler(onBack = onCerrar)
    Box(
        Modifier
            .fillMaxSize()
            .background(Neo.Mesa.copy(alpha = 0.7f))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onCerrar),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier
                .widthIn(min = 260.dp, max = 420.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(Neo.Panel)
                .border(1.dp, Neo.Borde, RoundedCornerShape(10.dp))
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
                .padding(vertical = 8.dp),
        ) {
            Text(
                nombre,
                color = Neo.Texto,
                style = TextStyle(fontSize = 15.sp, fontWeight = FontWeight.SemiBold),
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
            Text(
                tr("Se vende sola la pr\u00f3xima vez que entres en una tienda donde se pueda vender."),
                color = Neo.TextoSuave,
                style = TextStyle(fontSize = 12.sp),
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 6.dp),
            )
            if (acciones.isEmpty()) {
                Text(
                    tr("Esta carta no se puede autovender."),
                    color = Neo.TextoSuave,
                    style = TextStyle(fontSize = 13.sp),
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                )
            }
            acciones.forEach { a ->
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clickable(enabled = a.habilitada) { onElegir(a) }
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                ) {
                    Text(
                        a.texto,
                        color = if (a.habilitada) Neo.Texto else Neo.TextoSuave.copy(alpha = 0.6f),
                        style = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.Medium),
                    )
                    a.nota?.takeIf { it.isNotBlank() }?.let {
                        Text(it, color = Neo.TextoSuave, style = TextStyle(fontSize = 11.sp))
                    }
                }
            }
            Box(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp), contentAlignment = Alignment.CenterEnd) {
                BotonPlano(tr("Cerrar"), onPulsar = onCerrar)
            }
        }
    }
}

@Composable
internal fun ConfirmarPanel(
    titulo: String,
    texto: String,
    textoAceptar: String,
    /** No nulo = ademas de Cancelar/Aceptar, un boton "Copiar" que pone esto en el portapapeles. */
    textoCopiar: String? = null,
    /** Lo que dice el boton de no hacerlo, si "Cancelar" enganya. */
    textoCancelar: String? = null,
    /** Ambar para lo destructivo (borrar, salir sin guardar); acento para lo informativo. */
    colorAceptar: androidx.compose.ui.graphics.Color = Neo.Aviso,
    onCancelar: () -> Unit,
    onAceptar: () -> Unit,
    /** Algo entre el texto y los botones (la casilla de exportar con edicion). */
    extra: (@Composable () -> Unit)? = null,
) {
    val clip = LocalClipboardManager.current
    Box(
        Modifier
            .fillMaxSize()
            .background(Neo.Mesa.copy(alpha = 0.85f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onCancelar,
            )
            // Margen arriba y abajo: sin el, el panel toca los bordes de un
            // movil en horizontal (720 px de alto).
            .padding(vertical = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .widthIn(max = 460.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(Neo.Panel)
                .border(1.dp, Neo.Aviso.copy(alpha = 0.6f), RoundedCornerShape(14.dp))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = cerrarTeclado(),
                )
                .padding(20.dp),
        ) {
            Column {
                Text(titulo, style = MaterialTheme.typography.titleMedium, color = Neo.Texto)
                Spacer(Modifier.height(8.dp))
                // El texto se desplaza por DENTRO y los botones quedan siempre a
                // la vista.  Sin esto, un texto largo (exportar un mazo: 30
                // lineas) empujaba la fila de botones por debajo del borde de
                // un movil en horizontal y "Copiar" no se veia (itch.io,
                // 28-09-2026, Android 1.0.3).  `fill = false`: un texto corto
                // sigue ocupando solo lo suyo.
                Text(
                    texto,
                    style = MaterialTheme.typography.bodyMedium,
                    color = Neo.TextoSuave,
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState()),
                )
                if (extra != null) {
                    Spacer(Modifier.height(8.dp))
                    extra()
                }
                Spacer(Modifier.height(16.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    if (textoCopiar != null) {
                        BotonPlano(tr("Copiar")) { clip.setText(AnnotatedString(textoCopiar)) }
                        Spacer(Modifier.width(10.dp))
                    } else {
                        BotonPlano(textoCancelar ?: tr("Cancelar"), onPulsar = onCancelar)
                        Spacer(Modifier.width(10.dp))
                    }
                    BotonGrande(textoAceptar, color = colorAceptar, onPulsar = onAceptar)
                }
            }
        }
    }
}

/**
 * Pide al motor el autovender de la carta [j] de la serie (id [id] del
 * catalogo) y lo pone en la ampliacion como interruptor (decision 367).
 * Pulsarlo lo cambia, lo vuelve a pedir para que se vea al momento, y avisa
 * con [tocado] para refrescar el catalogo al cerrar.
 */
private fun pedirAutoventa(j: Int, id: Int, tocado: () -> Unit) {
    DeckEditorBridge.estadoAutoventa(id) { e ->
        Zoom.ponerInterruptor(j, e?.let { st ->
            Zoom.Interruptor(
                texto = if (st.marcadas > 0) tr("Autovender \u2713 {0}", st.marcadas) else tr("Autovender"),
                activo = st.marcadas > 0,
                habilitado = st.sobran > 0,
                pulsar = {
                    DeckEditorBridge.alternarAutoventa(st) {
                        tocado()
                        Zoom.refrescarInterruptor()
                    }
                },
            )
        })
    }
}

/**
 * EL "-" Y EL "+" EN LA AMPLIADA (decision 619; Discord: *"While deckbuilding in
 * draft/sealed, could there be a +/- button for adding cards to the deck while
 * reading them?"*).  Para el catalogo (el pozo, en limitado) y para el mazo.
 *
 * La fila se busca POR CARTA en la lista de AHORA, no por posicion: al anyadir,
 * el editor rehace sus filas (y en el mazo una carta nueva cambia el orden), y
 * con la posicion de cuando se amplio el "+" acababa en otra carta.  Con las
 * copias igual (la "x2" de la ampliada).  Si la fila ya no esta (quitaste la
 * ultima del mazo) no hay botones.
 */
internal fun masMenosEnLaAmpliada(
    serie: List<CardBrief>,
    filas: androidx.compose.runtime.State<List<DeckEditorBridge.Fila>>,
    onMenos: (Int) -> Unit,
    onMas: (Int) -> Unit,
) {
    fun fila(i: Int): DeckEditorBridge.Fila? {
        val c = serie.getOrNull(i) ?: return null
        return filas.value.firstOrNull { it.carta == c }
    }
    Zoom.conMasMenos { i ->
        fila(i)?.let { f ->
            Zoom.MasMenos(
                menos = if (f.cantidad > 0) ({ onMenos(f.id) }) else null,
                mas = if (f.cabenMas) ({ onMas(f.id) }) else null,
            )
        }
    }
    Zoom.conCantidad { i -> fila(i)?.cantidad ?: 0 }
}
