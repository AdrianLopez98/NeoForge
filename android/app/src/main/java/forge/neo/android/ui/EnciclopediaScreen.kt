package forge.neo.android.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import forge.neo.android.engine.LibraryBridge
import forge.neo.deck.CardLibrary
import kotlinx.coroutines.delay

/** "Ver sus artes" abierto: la carta (su indice), su nombre, sus artes y si tiene uno elegido. */
private data class Artes(
    val indice: Int,
    val nombre: String,
    val lista: List<forge.neo.android.engine.DeckEditorBridge.Impresion>,
    val elegido: Boolean,
)

/** Los cinco tamanyos de carta, como los − / + del PC. */
private val TAMANYOS = listOf(78.dp, 96.dp, 118.dp, 146.dp, 184.dp)

/** Cuantos retratos se piden de una vez. */
private const val POR_PAGINA = 90

/**
 * LA ENCICLOPEDIA DE CARTAS (27-09-2026).  Todas las cartas para mirarlas, sin
 * mazo detras: la misma casilla que el PC estreno ese dia (`CardLibraryScreen`),
 * con toda su logica en el jar (`CardLibrary`) y esta pantalla encima.
 *
 * Lo que cambia respecto al PC es solo la forma, por el dedo:
 *
 * - **No hay paginador**: en una pantalla tactil se desplaza, y la rejilla va
 *   pidiendo retratos a medida que baja ([LibraryBridge.pagina]).
 * - **Los filtros se pliegan**: en el PC son dos filas siempre a la vista; en
 *   un movil en horizontal eso es media pantalla que no ensenya cartas, y aqui
 *   se viene a mirar cartas.
 * - **Tocar amplia**, y la pulsacion larga tambien: no hay nada que "anyadir",
 *   asi que el toque corto no tiene otra cosa que hacer.
 */
@Composable
fun EnciclopediaScreen(onVolver: () -> Unit) {
    var arranque by remember { mutableStateOf<LibraryBridge.Arranque?>(null) }
    var consulta by remember { mutableStateOf(LibraryBridge.Consulta()) }
    var mostrarFiltros by remember { mutableStateOf(false) }
    var eligiendo by remember { mutableStateOf<Eleccion?>(null) }

    var artes by remember { mutableStateOf<Artes?>(null) }

    // Lo que se ve: la ultima busqueda y sus retratos cargados hasta ahora.
    val cartas = remember { mutableStateListOf<CardBrief>() }
    var total by remember { mutableIntStateOf(0) }
    var busqueda by remember { mutableIntStateOf(-1) }
    var pidiendo by remember { mutableStateOf(false) }
    var buscando by remember { mutableStateOf(true) }

    val corta = LocalPantallaCorta.current
    var tamanyo by remember { mutableIntStateOf(if (corta) 1 else 2) }
    val rejilla = rememberLazyGridState()

    LaunchedEffect(Unit) { LibraryBridge.preparar { arranque = it } }
    DisposableEffect(Unit) { onDispose { LibraryBridge.cerrar() } }

    // Buscar al cambiar la consulta.  Con un respiro: escribir "goblin" son
    // seis busquedas, y solo la ultima importa.
    LaunchedEffect(consulta, arranque) {
        if (arranque == null) return@LaunchedEffect
        buscando = true
        delay(180)
        LibraryBridge.buscar(consulta, POR_PAGINA) { n, t, primeras ->
            busqueda = n
            total = t
            cartas.clear()
            cartas.addAll(primeras)
            pidiendo = false
            buscando = false
        }
    }
    // Una busqueda nueva empieza arriba: quedarse en la fila 300 de la
    // anterior es quedarse mirando nada.
    LaunchedEffect(busqueda) { if (busqueda >= 0) rejilla.scrollToItem(0) }

    // Pedir mas cuando se acerca el final de lo cargado.
    LaunchedEffect(rejilla, busqueda) {
        snapshotFlow { rejilla.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0 }
            .collect { ultima ->
                if (!pidiendo && cartas.size < total && ultima >= cartas.size - 30) {
                    pidiendo = true
                    val n = busqueda
                    LibraryBridge.pagina(n, cartas.size, POR_PAGINA) { desde, tramo ->
                        if (n == busqueda && desde == cartas.size) cartas.addAll(tramo)
                        pidiendo = false
                    }
                }
            }
    }

    // El boton de atras es de esta pantalla entera (MainActivity no la
    // atiende): primero cierra la lista abierta, y si no hay, sale.
    // LOS ARTES DE UNA CARTA (decision 162): el boton va en la ampliacion,
    // que es donde el editor ofrece "Cambiar arte" y donde se esta MIRANDO la
    // carta.  El PC lo tiene en el clic derecho; aqui no hay.
    val abrirArtes: (Int) -> Unit = { i ->
        LibraryBridge.artesDe(i) { nombre, lista, elegido ->
            if (lista.isNotEmpty()) artes = Artes(i, nombre, lista, elegido)
        }
    }
    val verSusArtes: (Int) -> Pair<String, () -> Unit> = { i -> tr("Ver sus artes") to { abrirArtes(i) } }
    // Todas las suyas: los demas filtros se quitan, o con una expansion puesta
    // saldrian dos cartas de doscientas.
    val verLasDe: (String) -> Unit = { credito ->
        LibraryBridge.artistaDeLaLista(credito) { nombre ->
            if (nombre != null) consulta = LibraryBridge.Consulta(artista = nombre, orden = consulta.orden)
        }
    }
    val ponerArte: (Int, Int) -> Unit = { i, id ->
        artes = null
        LibraryBridge.elegirArte(i, id) { nueva ->
            if (nueva != null && i < cartas.size) cartas[i] = nueva
        }
    }

    BackHandler(enabled = Zoom.carta == null && artes == null) {
        if (eligiendo != null) eligiendo = null else onVolver()
    }

    Box(Modifier.fillMaxSize().background(Neo.Mesa).windowInsetsPadding(WindowInsets.safeDrawing)) {
        Column(Modifier.fillMaxSize()) {
            val a = arranque
            CabeceraDeModo(
                titulo = tr("Enciclopedia"),
                subtitulo = if (a == null) tr("Preparando las cartas...")
                else tr("{0} cartas · {1} expansiones", miles(a.total), a.ediciones.size),
                onVolver = onVolver,
                compacta = corta,
            ) {
                // El tamanyo de carta: en una tablet caben cartas que se leen
                // enteras; en un movil, mas vale ver muchas y ampliar.
                BotonPlano("−", habilitado = tamanyo > 0) { tamanyo-- }
                Spacer(Modifier.width(6.dp))
                BotonPlano("+", habilitado = tamanyo < TAMANYOS.lastIndex) { tamanyo++ }
            }

            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CampoDeTexto(
                    valor = consulta.texto,
                    modifier = Modifier.weight(1f),
                    marcador = if (consulta.enReglas) tr("Buscar en el texto de reglas")
                    else tr("Buscar por nombre o tipo"),
                ) { consulta = consulta.copy(texto = it) }
                Spacer(Modifier.width(8.dp))
                // LAS FICHAS (decision 491): la rejilla pasa a ensenyarlas, y los
                // filtros (que son de cartas) se van mientras.
                BotonPlano(forge.neo.NeoText.get("library.tokens"), resaltado = consulta.fichas) {
                    consulta = consulta.copy(fichas = !consulta.fichas)
                }
                if (!consulta.fichas) {
                    Spacer(Modifier.width(8.dp))
                    BotonPlano(
                        (if (mostrarFiltros) tr("Filtros ▴") else tr("Filtros ▾")) +
                            filtrosActivos(consulta).let { if (it > 0) " ($it)" else "" },
                    ) { mostrarFiltros = !mostrarFiltros }
                }
            }

            if (mostrarFiltros && a != null && !consulta.fichas) {
                Spacer(Modifier.height(8.dp))
                PanelDeFiltros(
                    arranque = a,
                    c = consulta,
                    modifier = Modifier
                        .padding(horizontal = 16.dp)
                        // Con tope: en un movil los filtros abiertos no pueden
                        // comerse la rejilla entera.
                        .heightIn(max = if (corta) 170.dp else 300.dp),
                    onCambio = { consulta = it },
                    onElegir = { eligiendo = it },
                )
            }

            Text(
                when {
                    a == null || buscando && cartas.isEmpty() -> tr("Buscando...")
                    consulta.fichas -> forge.neo.NeoText.get("library.tokens.count", miles(total))
                    total == a.total -> tr("{0} cartas", miles(total))
                    total == 1 -> tr("1 carta")
                    else -> tr("{0} de {1}", miles(total), miles(a.total))
                } + (consulta.artista?.takeIf { !consulta.fichas }
                    ?.let { "  ·  " + forge.neo.NeoText.get("zoom.artist", it) } ?: ""),
                color = Neo.TextoSuave,
                style = TextStyle(fontSize = 11.sp),
                modifier = Modifier.padding(start = 18.dp, top = 6.dp, bottom = 2.dp),
            )

            if (a != null && !buscando && total == 0) {
                Vacio(tr("Ninguna carta encaja con estos filtros."))
            } else {
                LazyVerticalGrid(
                    state = rejilla,
                    columns = GridCells.Adaptive(minSize = TAMANYOS[tamanyo]),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                ) {
                    items(cartas.size, key = { i -> "" + busqueda + ":" + i }) { i ->
                        val carta = cartas[i]
                        CartaTocable(
                            carta = carta, serie = cartas, enSerie = i,
                            // Una ficha no tiene artes que elegir: se amplia y ya.
                            onTocar = {
                                Zoom.mostrarEnSerie(cartas, i, if (consulta.fichas) null else verSusArtes)
                                if (!consulta.fichas) Zoom.conArtista(verLasDe)
                            },
                        )
                    }
                }
            }
        }

        artes?.let { a ->
            SelectorDeArte(
                titulo = tr("Artes de {0}", a.nombre),
                ayuda = tr("{0} artes. Toca uno para verla así en la enciclopedia; mantén pulsado para ampliarlo y desliza para pasar al siguiente.", a.lista.size),
                impresiones = a.lista,
                onCancelar = { artes = null },
                onElegir = { id -> ponerArte(a.indice, id) },
                extra = if (a.elegido) tr("Arte de siempre") to { ponerArte(a.indice, -1) } else null,
            )
        }

        eligiendo?.let { e ->
            ListaParaElegir(
                titulo = e.titulo,
                opciones = e.opciones,
                onElegir = { i ->
                    eligiendo = null
                    consulta = e.aplicar(consulta, i)
                },
                onCerrar = { eligiendo = null },
            )
        }
    }
}

/** Cuantos filtros hay puestos, para que "Filtros (3)" diga que algo filtra. */
private fun filtrosActivos(c: LibraryBridge.Consulta): Int =
    listOf(
        c.colores != 0, c.rarezas.isNotEmpty(), c.tipos.isNotEmpty(), c.costes.isNotEmpty(),
        c.edicion != null, c.formato != null, c.artista != null, c.propiedad != CardLibrary.Ownership.ALL, !c.enReglas,
    ).count { it }

/**
 * Un desplegable largo abierto: expansion (680), formato (una veintena) o de
 * que Quest.  Es una lista con buscador y no un menu, porque 680 entradas en un
 * menu no se encuentran.
 */
private class Eleccion(
    val titulo: String,
    val opciones: List<String>,
    val aplicar: (LibraryBridge.Consulta, Int) -> LibraryBridge.Consulta,
)

@Composable
private fun PanelDeFiltros(
    arranque: LibraryBridge.Arranque,
    c: LibraryBridge.Consulta,
    modifier: Modifier,
    onCambio: (LibraryBridge.Consulta) -> Unit,
    onElegir: (Eleccion) -> Unit,
) {
    Column(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(Neo.Panel.copy(alpha = 0.5f))
            .verticalScroll(rememberScrollState())
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        // ---- color: de la carta o de identidad, las dos preguntas ----
        FilaQueSalta {
            Mana.ORDEN.forEach { m ->
                ChipDeColor(m, (c.colores and m) != 0) { onCambio(c.copy(colores = c.colores xor m)) }
            }
            Chip(if (c.porIdentidad) tr("Identidad de color") else tr("Color de la carta"), c.porIdentidad) {
                onCambio(c.copy(porIdentidad = !c.porIdentidad))
            }
            Chip(tr("Buscar en el texto"), c.enReglas) { onCambio(c.copy(enReglas = !c.enReglas)) }
        }

        FilaQueSalta {
            Etiqueta(tr("Rareza"))
            RAREZAS_DEL_FILTRO.forEach { (letra, rareza) ->
                Chip(letra, rareza in c.rarezas, colorDeRareza(rareza)) {
                    onCambio(c.copy(rarezas = if (rareza in c.rarezas) c.rarezas - rareza else c.rarezas + rareza))
                }
            }
            Etiqueta(tr("Coste"))
            for (cmc in 0..7) {
                Chip(if (cmc == 7) "7+" else cmc.toString(), cmc in c.costes) {
                    onCambio(c.copy(costes = if (cmc in c.costes) c.costes - cmc else c.costes + cmc))
                }
            }
        }

        FilaQueSalta {
            Etiqueta(tr("Tipo"))
            TIPOS_DEL_FILTRO.forEach { tipo ->
                Chip(tipo.translatedName, tipo in c.tipos) {
                    onCambio(c.copy(tipos = if (tipo in c.tipos) c.tipos - tipo else c.tipos + tipo))
                }
            }
        }

        // ---- lo que no tiene el constructor: expansion, formato, orden ----
        FilaQueSalta {
            Etiqueta(tr("Expansión"))
            val ed = arranque.ediciones.firstOrNull { it.codigo == c.edicion }
            BotonPlano(ed?.let { it.nombre + " (" + it.codigo + ")" } ?: tr("Todas")) {
                onElegir(
                    Eleccion(
                        tr("Expansión"),
                        listOf(tr("Todas")) + arranque.ediciones.map {
                            it.nombre + "  (" + it.codigo + ")  ·  " + it.fecha + "  ·  " + it.cartas
                        },
                    ) { q, i -> q.copy(edicion = if (i == 0) null else arranque.ediciones[i - 1].codigo) },
                )
            }
            // "Lo ultimo" es lo ultimo que ha llegado a FORGE, no la ultima
            // expansion publicada: asi salen tambien los adelantos de lo que
            // aun no ha salido. Antes elegia esa expansion y ensenyaba The
            // Hobbit con Reality Fracture ya en la lista (itch.io, 27-09-2026).
            // El orden lo da el jar (CardLibrary.Sort.ADDED).
            val loUltimo = c.edicion == null && c.orden == CardLibrary.Sort.ADDED
            Chip(tr("Lo último"), loUltimo) {
                onCambio(
                    if (loUltimo) c.copy(orden = CardLibrary.Sort.NAME)
                    else c.copy(edicion = null, orden = CardLibrary.Sort.ADDED),
                )
            }
            Etiqueta(tr("Formato"))
            BotonPlano(c.formato ?: tr("Cualquiera")) {
                onElegir(
                    Eleccion(tr("Formato"), listOf(tr("Cualquiera")) + arranque.formatos) { q, i ->
                        q.copy(formato = if (i == 0) null else arranque.formatos[i - 1])
                    },
                )
            }
            Etiqueta(forge.neo.NeoText.get("library.artist"))
            BotonPlano(c.artista ?: forge.neo.NeoText.get("library.artist.any")) {
                onElegir(
                    Eleccion(
                        forge.neo.NeoText.get("library.artist"),
                        listOf(forge.neo.NeoText.get("library.artist.any")) + arranque.artistas,
                    ) { q, i -> q.copy(artista = if (i == 0) null else arranque.artistas[i - 1]) },
                )
            }
        }

        FilaQueSalta {
            Etiqueta(tr("Orden"))
            val ordenes = listOf(
                CardLibrary.Sort.NAME to tr("Nombre"),
                CardLibrary.Sort.COST to tr("Coste"),
                CardLibrary.Sort.NEWEST to tr("Lo más nuevo"),
                CardLibrary.Sort.TYPE to tr("Tipo"),
                CardLibrary.Sort.ADDED to tr("Llegada a Forge"),
            )
            ordenes.forEach { (orden, texto) ->
                Chip(texto, c.orden == orden) { onCambio(c.copy(orden = orden)) }
            }
        }

        // ---- la coleccion: solo si hay alguna Quest.  Un filtro que no puede
        // filtrar nada es un control que no hace lo que parece.
        if (arranque.quests.isNotEmpty()) {
            val quest = c.quest ?: arranque.questActual
            FilaQueSalta {
                Etiqueta(tr("Colección"))
                listOf(
                    CardLibrary.Ownership.ALL to tr("Todas"),
                    CardLibrary.Ownership.OWNED to tr("Las que tengo"),
                    CardLibrary.Ownership.MISSING to tr("Las que me faltan"),
                ).forEach { (p, texto) ->
                    Chip(texto, c.propiedad == p) { onCambio(c.copy(propiedad = p, quest = quest)) }
                }
                // De que Quest, solo si hay que elegir entre varias.
                if (arranque.quests.size > 1 && c.propiedad != CardLibrary.Ownership.ALL) {
                    BotonPlano(tr("Quest: {0}", quest ?: "")) {
                        onElegir(Eleccion(tr("De qué Quest"), arranque.quests) { q, i ->
                            q.copy(quest = arranque.quests[i])
                        })
                    }
                }
            }
        }

        if (filtrosActivos(c) > 0) {
            BotonPlano(tr("Quitar filtros")) {
                onCambio(LibraryBridge.Consulta(texto = c.texto, orden = c.orden))
            }
        }
    }
}

@Composable
private fun Etiqueta(texto: String) {
    Text(
        texto,
        color = Neo.TextoSuave,
        style = TextStyle(fontSize = 11.sp),
        modifier = Modifier.padding(top = 5.dp),
    )
}

private fun sinAcentos(s: String) = java.text.Normalizer.normalize(s, java.text.Normalizer.Form.NFD)
    .filter { Character.getType(it) != Character.NON_SPACING_MARK.toInt() }.lowercase()

/** Una lista larga con buscador, encima de todo.  Tambien la usa el constructor (decision 343). */
@Composable
internal fun ListaParaElegir(
    titulo: String,
    opciones: List<String>,
    onElegir: (Int) -> Unit,
    onCerrar: () -> Unit,
) {
    var filtro by remember { mutableStateOf("") }
    // Sin acentos: "loic" encuentra a Loïc.
    val llanas = remember(opciones) { opciones.map { sinAcentos(it) } }
    val visibles = remember(filtro, opciones) {
        val f = sinAcentos(filtro.trim())
        opciones.indices.filter { f.isEmpty() || llanas[it].contains(f) }
    }
    Box(
        Modifier
            .fillMaxSize()
            .background(Neo.Mesa.copy(alpha = 0.85f))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { onCerrar() },
        contentAlignment = Alignment.Center,
    ) {
        BoxWithConstraints(Modifier.padding(16.dp)) {
            Column(
                Modifier
                    .widthIn(max = 560.dp)
                    .fillMaxWidth()
                    .heightIn(max = maxHeight)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Neo.Panel)
                    .border(1.dp, Neo.Borde, RoundedCornerShape(12.dp))
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
                    .padding(14.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        titulo,
                        color = Neo.Texto,
                        style = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.SemiBold),
                        modifier = Modifier.weight(1f),
                    )
                    BotonPlano(tr("Cerrar"), onPulsar = onCerrar)
                }
                if (opciones.size > 12) {
                    Spacer(Modifier.height(8.dp))
                    CampoDeTexto(filtro, Modifier.fillMaxWidth(), marcador = tr("Buscar")) { filtro = it }
                }
                Spacer(Modifier.height(8.dp))
                LazyColumn(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    items(visibles, key = { it }) { i ->
                        Text(
                            opciones[i],
                            color = Neo.Texto,
                            style = TextStyle(fontSize = 14.sp),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(6.dp))
                                .clickable { onElegir(i) }
                                .padding(horizontal = 10.dp, vertical = 10.dp),
                        )
                    }
                }
            }
        }
    }
}
