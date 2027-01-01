package forge.neo.android.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import forge.card.ColorSet
import forge.gamemodes.planarconquest.ConquestAether.Filter
import forge.gamemodes.planarconquest.ConquestUtil.CMCFilter
import forge.gamemodes.planarconquest.ConquestUtil.RarityFilter
import forge.gamemodes.planarconquest.ConquestUtil.TypeFilter
import forge.item.PaperCard
import forge.neo.NeoText
import forge.neo.android.engine.ConquestBridge
import forge.neo.conquest.ConquestSession
import forge.neo.deck.SearchTerms
import java.util.Locale

/** Las pantallas de Planar Conquest que no son el mapa (decision 870).  Ver [ConquestFlow]. */

private val SUAVE = TextStyle(fontSize = 13.sp, lineHeight = 17.sp)

// ----------------------------------------------------------------------
// Tus conquistas
// ----------------------------------------------------------------------

@Composable
internal fun ConquestLista(onVolver: () -> Unit, preguntar: (PreguntaDeConquista) -> Unit) {
    var renombrando by remember { mutableStateOf<String?>(null) }
    Column(Modifier.fillMaxSize()) {
        CabeceraDeModo(NeoText.get("menu.conquest"), onVolver = onVolver, compacta = true) {
            BotonGrande(NeoText.get("conquest.new"), habilitado = !ConquestBridge.ocupado) { ConquestBridge.empezarUna(primera = false) }
        }
        LazyColumn(
            Modifier.fillMaxSize(), contentPadding = PaddingValues(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp), horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            items(ConquestBridge.guardadas, key = { it.s.name() }) { g ->
                FilaGuardada(g, onRenombrar = { renombrando = g.s.name() }, onBorrar = {
                    preguntar(PreguntaDeConquista(NeoText.get("conquest.delete.ask"), NeoText.get("conquest.delete.detail", g.s.name()),
                        NeoText.get("questPick.delete.yes")) { ConquestBridge.borrar(g.s.name()) })
                })
            }
        }
    }
    renombrando?.let { nombre ->
        var texto by remember(nombre) { mutableStateOf(nombre) }
        CuadroDeConquista {
            Text(NeoText.get("questPick.rename.title", nombre), color = Neo.Texto,
                style = TextStyle(fontSize = 17.sp, fontWeight = FontWeight.Bold))
            Spacer(Modifier.height(12.dp))
            CampoDeTexto(texto, Modifier.fillMaxWidth(), marcador = NeoText.get("questPick.rename.prompt")) { texto = it }
            Spacer(Modifier.height(16.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                BotonPlano(tr("Cancelar")) { renombrando = null }
                BotonGrande(NeoText.get("common.accept"), habilitado = texto.isNotBlank()) {
                    renombrando = null
                    if (texto != nombre) ConquestBridge.renombrar(nombre, texto)
                }
            }
        }
    }
}

@Composable
private fun FilaGuardada(g: ConquestBridge.Guardada, onRenombrar: () -> Unit, onBorrar: () -> Unit) {
    val forma = RoundedCornerShape(12.dp)
    val estrecha = LocalPantallaEstrecha.current
    val botones: @Composable () -> Unit = {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            BotonPlano(NeoText.get("questPick.delete"), !ConquestBridge.ocupado, onPulsar = onBorrar)
            BotonPlano(NeoText.get("questPick.rename"), !ConquestBridge.ocupado, onPulsar = onRenombrar)
            BotonGrande(NeoText.get("questPick.play"), !ConquestBridge.ocupado) { ConquestBridge.abrir(g.s.name()) }
        }
    }
    Box(
        Modifier.widthIn(max = 980.dp).fillMaxWidth().clip(forma).border(1.dp, Neo.Borde, forma)
            // La fila entera entra: es el gesto obvio.
            .clickable(enabled = !ConquestBridge.ocupado) { ConquestBridge.abrir(g.s.name()) },
    ) {
        Recorte(g.fondo, Modifier.matchParentSize())
        Box(Modifier.matchParentSize().background(
            Brush.horizontalGradient(0f to Neo.Panel, 0.45f to Neo.Panel.copy(alpha = 0.92f), 1f to Neo.Panel.copy(alpha = 0.45f))))
        Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Recorte(g.cara, Modifier.width(84.dp).height(66.dp).clip(RoundedCornerShape(8.dp)))
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(g.s.name(), color = Neo.Texto, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        style = TextStyle(fontSize = 17.sp, fontWeight = FontWeight.Bold))
                    Text(NeoText.get("conquest.save.line", g.s.plane(), g.s.conquered(), g.s.events()), color = Neo.Texto, style = SUAVE)
                    Text(NeoText.get("conquest.save.purse", miles(g.s.cards()), miles(g.s.shards()), g.s.emblems()),
                        color = Neo.TextoSuave, style = TextStyle(fontSize = 12.sp))
                }
                if (!estrecha) botones()
            }
            if (estrecha) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) { botones() }
        }
    }
}

// ----------------------------------------------------------------------
// Empezar una
// ----------------------------------------------------------------------

@Composable
internal fun ConquestNueva(n: ConquestBridge.Nueva, onVolver: () -> Unit) {
    val plano = n.plano
    // Lo elegido con "Al azar" se busca en la lista; lo que tocas tu ya lo estas viendo.
    var tiradas by remember(n.paso) { mutableIntStateOf(0) }
    val elegirPlano = { p: ConquestBridge.Plano ->
        if (p !== n.plano) {
            n.plano = p
            n.comandantes = null
            n.comandante = null
            n.planeswalkers = null
            n.planeswalker = null
        }
    }
    val elegirComandante = { c: ConquestBridge.Carta ->
        if (c !== n.comandante) {
            n.comandante = c
            n.planeswalkers = null
            n.planeswalker = null
        }
    }
    FondoDeConquista(plano?.fondo) {
        Column(Modifier.fillMaxSize()) {
            CabeceraDeModo(NeoText.get("conquest.new"),
                NeoText.get("conquest.new.step", n.paso + 1, NeoText.get("conquest.new.step" + (n.paso + 1))),
                onVolver = onVolver, compacta = true)
            Text(
                when (n.paso) {
                    0 -> plano?.p?.description() ?: NeoText.get("conquest.new.plane")
                    1 -> NeoText.get("conquest.new.commander", plano?.p?.name().orEmpty())
                    else -> NeoText.get("conquest.new.walker", n.comandante?.brief?.nombre.orEmpty())
                },
                color = Color(0xFFC6D0DD), style = SUAVE, maxLines = 4, overflow = TextOverflow.Ellipsis,
                // Que elegir otro plano no mueva la lista de debajo.
                modifier = Modifier.fillMaxWidth().heightIn(min = 36.dp).padding(horizontal = 16.dp, vertical = 2.dp),
            )
            Box(Modifier.weight(1f).fillMaxWidth()) {
                when (n.paso) {
                    0 -> RejillaDePlanos(n.planos, plano, empezar = true, coste = 0, tiradas = tiradas, onElegir = elegirPlano)
                    1 -> ElegirCarta(n.comandantes, n.comandante, tiradas, elegirComandante)
                    else -> ElegirCarta(n.planeswalkers, n.planeswalker, tiradas) { n.planeswalker = it }
                }
            }
            PieDeConquista(secundario = {
                BotonPlano(NeoText.get("conquest.new.random"), habilitado = when (n.paso) {
                    0 -> n.planos.isNotEmpty()
                    1 -> !n.comandantes.isNullOrEmpty()
                    else -> !n.planeswalkers.isNullOrEmpty()
                }) {
                    when (n.paso) {
                        0 -> ConquestSession.another(n.planos, n.plano)?.let(elegirPlano)
                        1 -> ConquestSession.another(n.comandantes.orEmpty(), n.comandante)?.let(elegirComandante)
                        else -> ConquestSession.another(n.planeswalkers.orEmpty(), n.planeswalker)?.let { n.planeswalker = it }
                    }
                    tiradas++
                }
                if (n.paso == 2) {
                    if (!LocalPantallaEstrecha.current) Text(NeoText.get("conquest.new.name"), color = Neo.TextoSuave, style = SUAVE)
                    CampoDeTexto(n.nombre, Modifier.widthIn(max = 260.dp), marcador = NeoText.get("conquest.new.name")) { n.nombre = it }
                }
            }) {
                if (n.paso < 2) {
                    BotonGrande(NeoText.get("conquest.new.next"), habilitado = if (n.paso == 0) plano != null else n.comandante != null) {
                        ConquestBridge.irAlPaso(n, n.paso + 1)
                    }
                } else {
                    BotonGrande(NeoText.get("conquest.new.start"),
                        habilitado = n.planeswalker != null && n.nombre.isNotBlank() && !ConquestBridge.ocupado) { ConquestBridge.crear(n) }
                }
            }
        }
    }
}

@Composable
private fun ElegirCarta(cartas: List<ConquestBridge.Carta>?, elegida: ConquestBridge.Carta?, tiradas: Int,
                        onElegir: (ConquestBridge.Carta) -> Unit) {
    if (cartas == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = Neo.Acento) }
        return
    }
    val estado = rememberLazyGridState()
    LaunchedEffect(tiradas) { if (tiradas > 0) estado.llevarA(cartas.indexOfFirst { it === elegida }) }
    RejillaDeCartas(remember(cartas) { cartas.map { it.brief } }, Modifier.fillMaxSize(), ancho = 128.dp, estado = estado,
        resaltada = { cartas[it] === elegida }, rotulo = { cartas[it].brief.nombre }, onTocar = { onElegir(cartas[it]) })
}

/** Hasta la casilla [i], si no se ve ya entera. */
private suspend fun LazyGridState.llevarA(i: Int) {
    val vista = layoutInfo.visibleItemsInfo.firstOrNull { it.index == i }
    val entera = vista != null && vista.offset.y >= 0 && vista.offset.y + vista.size.height <= layoutInfo.viewportEndOffset
    if (i >= 0 && !entera) animateScrollToItem(i)
}

/** Los planos, cada uno con su ilustracion.  Con [empezar], sin candados ni progreso. */
@Composable
private fun RejillaDePlanos(planos: List<ConquestBridge.Plano>, elegido: ConquestBridge.Plano?, empezar: Boolean, coste: Int,
                            tiradas: Int = 0, onElegir: (ConquestBridge.Plano) -> Unit) {
    val estado = rememberLazyGridState()
    LaunchedEffect(tiradas) { if (tiradas > 0) estado.llevarA(planos.indexOfFirst { it === elegido }) }
    LazyVerticalGrid(
        GridCells.Adaptive(if (LocalPantallaEstrecha.current) 165.dp else 200.dp), Modifier.fillMaxSize(),
        state = estado, contentPadding = PaddingValues(14.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        items(planos, key = { it.p.name() }) { p ->
            val forma = RoundedCornerShape(10.dp)
            val cerrado = !empezar && !p.p.unlocked()
            val marcado = p === elegido
            Box(
                Modifier.fillMaxWidth().aspectRatio(1.6f).clip(forma)
                    .border(if (marcado) 3.dp else 1.5.dp,
                        if (marcado) Color.White else if (!empezar && p.p.current()) IconosDeConquista.EMBLEMAS else Neo.Borde, forma)
                    .clickable { onElegir(p) },
            ) {
                Recorte(p.fondo, Modifier.fillMaxSize(), alfa = if (cerrado) 0.35f else 1f)
                Column(
                    Modifier.align(Alignment.BottomStart).fillMaxWidth()
                        .background(Brush.verticalGradient(0f to Color.Transparent, 0.5f to Color(0xE60B0E13)))
                        .padding(start = 11.dp, top = 22.dp, end = 11.dp, bottom = 8.dp),
                ) {
                    Text(p.p.name(), color = Color(0xFFF4F6FA), maxLines = 1, overflow = TextOverflow.Ellipsis,
                        style = TextStyle(fontSize = 15.sp, fontWeight = FontWeight.Bold))
                    Text(
                        when {
                            empezar -> NeoText.get("conquest.events", p.p.events())
                            cerrado -> NeoText.get("conquest.locked", coste)
                            else -> NeoText.get("conquest.progress", p.p.conquered(), p.p.events())
                        },
                        color = if (cerrado) IconosDeConquista.EMBLEMAS else Color(0xFFC6D0DD), maxLines = 1,
                        overflow = TextOverflow.Ellipsis, style = TextStyle(fontSize = 11.5.sp),
                    )
                }
            }
        }
    }
}

// ----------------------------------------------------------------------
// Viajar
// ----------------------------------------------------------------------

@Composable
internal fun ConquestPlanos(d: ConquestBridge.Planos, onVolver: () -> Unit, preguntar: (PreguntaDeConquista) -> Unit) {
    var elegido by remember(d) { mutableStateOf<ConquestBridge.Plano?>(null) }
    val e = elegido
    FondoDeConquista(e?.fondo ?: ConquestBridge.mapa?.let { it.fondos.getOrNull(it.v.at().region()) }) {
        Column(Modifier.fillMaxSize()) {
            CabeceraDeModo(NeoText.get("conquest.door.planes"), onVolver = onVolver, compacta = true) { Monedero(d.emblemas, d.fragmentos) }
            Text(e?.p?.description() ?: NeoText.get("conquest.planes.hint", d.coste), color = Color(0xFFC6D0DD), style = SUAVE,
                maxLines = 4, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth().heightIn(min = 36.dp).padding(horizontal = 16.dp, vertical = 2.dp))
            Box(Modifier.weight(1f)) { RejillaDePlanos(d.todos, e, empezar = false, coste = d.coste) { elegido = it } }
            PieDeConquista {
                val cerrado = e != null && !e.p.unlocked()
                BotonGrande(
                    if (cerrado) NeoText.get("conquest.planes.unlock", e!!.p.name()) else NeoText.get("conquest.planes.go"),
                    habilitado = e != null && !e.p.current() && (!cerrado || d.emblemas >= d.coste) && !ConquestBridge.ocupado,
                ) {
                    val nombre = e!!.p.name()
                    if (cerrado) {
                        // Los emblemas no se devuelven: se pregunta (principio 6).
                        preguntar(PreguntaDeConquista(NeoText.get("conquest.planes.unlock", nombre),
                            NeoText.get("conquest.planes.unlock.ask", d.coste, nombre),
                            NeoText.get("conquest.planes.unlock.yes")) { ConquestBridge.viajar(nombre) })
                    } else {
                        ConquestBridge.viajar(nombre)
                    }
                }
            }
        }
    }
}

// ----------------------------------------------------------------------
// Tus comandantes y planeswalkers
// ----------------------------------------------------------------------

@Composable
internal fun ConquestGrupo(g: ConquestBridge.Grupo, onVolver: () -> Unit) {
    var cual by remember { mutableIntStateOf(0) }
    val lider = g.jefes.firstOrNull { it.l.selected() }
    FondoDeConquista(ConquestBridge.mapa?.let { it.fondos.getOrNull(it.v.at().region()) }) {
        Column(Modifier.fillMaxSize()) {
            CabeceraDeModo(NeoText.get("conquest.door.party"), onVolver = onVolver, compacta = true)
            Opciones(
                listOf(NeoText.get("conquest.party.commanders", g.jefes.size), NeoText.get("conquest.party.walkers", g.planeswalkers.size)),
                cual, Modifier.fillMaxWidth().padding(horizontal = 14.dp),
            ) { cual = it }
            Text(NeoText.get(if (cual == 0) "conquest.party.commanders.hint" else "conquest.party.walkers.hint"),
                color = Color(0xFFC6D0DD), style = SUAVE, modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp))
            Box(Modifier.weight(1f)) {
                if (cual == 0) {
                    RejillaDeCartas(
                        // Algo mas anchas: debajo va "Ganadas 6 · Perdidas 0".
                        remember(g) { g.jefes.map { it.brief } }, Modifier.fillMaxSize(), ancho = 158.dp,
                        resaltada = { g.jefes[it].l.selected() },
                        rotulo = { g.jefes[it].brief.nombre },
                        detalle = {
                            val l = g.jefes[it].l
                            when {
                                l.cards() == 0 -> NeoText.get("conquest.deckNone")
                                l.problem() != null -> NeoText.get("conquest.deckShort", l.cards())
                                l.wins() + l.losses() > 0 -> NeoText.get("conquest.record", l.wins(), l.losses())
                                else -> NeoText.get("conquest.deckOf", l.cards())
                            }
                        },
                        encabezado = if (g.jefes.size > 1) null else {
                            { Text(NeoText.get("conquest.party.next"), color = Neo.TextoSuave, style = SUAVE) }
                        },
                        onTocar = { ConquestBridge.elegirJefe(g.jefes[it].l.name()) },
                    )
                } else {
                    RejillaDeCartas(
                        remember(g) { g.planeswalkers.map { it.brief } }, Modifier.fillMaxSize(), ancho = 128.dp,
                        resaltada = { g.planeswalkers[it].papel == g.elegido }, rotulo = { g.planeswalkers[it].brief.nombre },
                        onTocar = { ConquestBridge.elegirPlaneswalker(g.planeswalkers[it].papel) },
                    )
                }
            }
            if (cual == 0 && lider != null) {
                PieDeConquista {
                    BotonGrande(NeoText.get("conquest.party.edit", lider.brief.nombre), habilitado = !ConquestBridge.ocupado) {
                        ConquestBridge.editarMazo(lider.l.name()) { ConquestBridge.abrirGrupo() }
                    }
                }
            }
        }
    }
}

// ----------------------------------------------------------------------
// La coleccion y el exilio
// ----------------------------------------------------------------------

@Composable
internal fun ConquestColeccion(d: ConquestBridge.Coleccion, onVolver: () -> Unit, preguntar: (PreguntaDeConquista) -> Unit) {
    var busqueda by remember { mutableStateOf("") }
    var colores by remember { mutableIntStateOf(0) }
    var elegidas by remember(d) { mutableStateOf<Set<PaperCard>>(emptySet()) }
    var valen by remember(d) { mutableStateOf<Int?>(null) }
    val visibles = remember(d, busqueda, colores) {
        val palabras = SearchTerms.parse(busqueda.trim().lowercase(Locale.ROOT))
        d.cartas.filter { c ->
            (colores == 0 || (c.brief.colores and colores) != 0) &&
                (palabras.isEmpty() || SearchTerms.allInTyped(palabras, c.tipos, *c.textos))
        }
    }
    // Lo que vale lo elegido lo calcula el hilo del modo.
    LaunchedEffect(elegidas) {
        valen = null
        val que = elegidas
        if (que.isNotEmpty()) ConquestBridge.cuantoValen(que.toList(), d.exiliadas) { if (elegidas == que) valen = it }
    }
    Column(Modifier.fillMaxSize()) {
        CabeceraDeModo(NeoText.get("conquest.door.cards"), NeoText.get("conquest.cards.count", miles(visibles.size)),
            onVolver = onVolver, compacta = true) { Monedero(d.emblemas, d.fragmentos) }
        FilaQueSaltaFila(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 2.dp), alFinal = false) {
            Opciones(listOf(NeoText.get("conquest.cards.mine"), NeoText.get("conquest.cards.exiled")), if (d.exiliadas) 1 else 0) {
                if ((it == 1) != d.exiliadas) ConquestBridge.verColeccion(it == 1)
            }
            CampoDeTexto(busqueda, Modifier.width(210.dp), marcador = NeoText.get("deck.search")) { busqueda = it }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                for (c in Mana.ORDEN) BotonDeColor(c, colores and c != 0) { colores = colores xor c }
            }
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            if (visibles.isEmpty()) {
                Vacio(NeoText.get(if (d.exiliadas && d.cartas.isEmpty()) "conquest.cards.noExile" else "conquest.cards.noMatch"))
            } else {
                val briefs = remember(visibles) { visibles.map { it.brief } }
                LazyVerticalGrid(GridCells.Adaptive(112.dp), Modifier.fillMaxSize(), contentPadding = PaddingValues(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(visibles.size) { i ->
                        val c = visibles[i]
                        CartaTocable(c.brief, rotulo = if (c.nueva) NeoText.get("conquest.cards.new") else "",
                            resaltada = c.papel in elegidas, colorResalte = Neo.Elegida, serie = briefs, enSerie = i) {
                            elegidas = if (c.papel in elegidas) elegidas - c.papel else elegidas + c.papel
                        }
                    }
                }
            }
        }
        PieDeConquista(secundario = {
            if (elegidas.isNotEmpty()) BotonPlano(NeoText.get("conquest.cards.clear")) { elegidas = emptySet() }
        }) {
            val v = valen
            val listo = elegidas.isNotEmpty() && v != null
            val texto = if (!listo) NeoText.get(if (d.exiliadas) "conquest.cards.pickBack" else "conquest.cards.pickOut")
                else NeoText.get(if (d.exiliadas) "conquest.cards.back" else "conquest.cards.out", elegidas.size, miles(v!!))
            BotonGrande(texto, habilitado = listo && !ConquestBridge.ocupado) {
                val que = elegidas.toList()
                ConquestBridge.antesDeCambiar(que, d.exiliadas) {
                    preguntar(PreguntaDeConquista(texto,
                        NeoText.get(if (d.exiliadas) "conquest.cards.back.ask" else "conquest.cards.out.ask", que.size, miles(v!!)),
                        NeoText.get("common.accept")) { ConquestBridge.cambiar(que, d.exiliadas) })
                }
            }
        }
    }
}

@Composable
private fun BotonDeColor(mascara: Int, activo: Boolean, onPulsar: () -> Unit) {
    val forma = RoundedCornerShape(8.dp)
    Box(
        Modifier.clip(forma).background(if (activo) Mana.mezcla(Neo.Acento, 0.22f) else Neo.Panel)
            .border(1.dp, if (activo) Neo.Acento else Neo.Borde, forma).clickable(onClick = onPulsar).padding(7.dp),
    ) { PastillaSuelta(mascara, tamano = 22.dp) }
}

// ----------------------------------------------------------------------
// El Eter
// ----------------------------------------------------------------------

@Composable
internal fun ConquestEter(d: ConquestBridge.Eter, onVolver: () -> Unit) {
    val a = ConquestBridge.enElEter ?: return
    val hueco: @Composable (Modifier) -> Unit = { m -> LoQueHaSalido(m) }
    FondoDeConquista(ConquestBridge.mapa?.let { it.fondos.getOrNull(it.v.at().region()) }) {
        Column(Modifier.fillMaxSize()) {
            CabeceraDeModo(NeoText.get("conquest.door.aether"), NeoText.get("conquest.aether.hint", d.plano),
                onVolver = onVolver, compacta = true) { Monedero(d.emblemas, a.shards()) }
            if (LocalPantallaEstrecha.current) {
                hueco(Modifier.weight(1f).fillMaxWidth())
                Column(Modifier.fillMaxWidth().background(Color(0xD91B212A)).padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(9.dp)) { FiltrosDelEter(d) }
            } else {
                Row(Modifier.weight(1f).fillMaxWidth()) {
                    Column(Modifier.width(350.dp).fillMaxHeight().background(Color(0xD91B212A)).verticalScroll(rememberScrollState())
                        .padding(horizontal = 14.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) { FiltrosDelEter(d) }
                    hueco(Modifier.weight(1f).fillMaxHeight())
                }
            }
            PieDeConquista {
                val listo = !ConquestBridge.contando
                BotonGrande(
                    when {
                        !listo || !a.available() -> NeoText.get("conquest.aether.pullNone")
                        !a.affordable() -> NeoText.get("conquest.aether.short", miles(a.cost()))
                        else -> NeoText.get("conquest.aether.pull", miles(a.cost()))
                    },
                    habilitado = listo && a.available() && a.affordable() && !ConquestBridge.ocupado,
                ) { ConquestBridge.sacarDelEter() }
            }
        }
    }
}

@Composable
private fun FiltrosDelEter(d: ConquestBridge.Eter) {
    val a = ConquestBridge.enElEter ?: return
    val f = a.filter()
    fun cambia(n: Filter) = ConquestBridge.filtrarElEter(n)
    fun nombres(prefijo: String, v: Array<out Enum<*>>) = v.map { NeoText.get(prefijo + it.name.lowercase(Locale.ROOT)) }
    Grupo("conquest.aether.colours") {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            for (c in Mana.ORDEN) BotonDeColor(c, f.colors().hasAnyColor(c)) {
                cambia(Filter(ColorSet.fromMask(f.colors().color.toInt() xor c), f.type(), f.rarity(), f.cmc()))
            }
        }
    }
    Grupo("conquest.aether.type") {
        Opciones(nombres("conquest.aether.type.", TypeFilter.values()), f.type().ordinal) {
            cambia(Filter(f.colors(), TypeFilter.values()[it], f.rarity(), f.cmc()))
        }
    }
    Grupo("conquest.aether.rarity") {
        Opciones(nombres("conquest.aether.rarity.", RarityFilter.values()), f.rarity().ordinal) {
            cambia(Filter(f.colors(), f.type(), RarityFilter.values()[it], f.cmc()))
        }
    }
    Grupo("conquest.aether.cost") {
        Opciones(listOf("0-3", "2-5", "4-7", "6+"), f.cmc().ordinal) {
            cambia(Filter(f.colors(), f.type(), f.rarity(), CMCFilter.values()[it]))
        }
    }
    Text(
        when {
            ConquestBridge.contando -> " "
            a.locked() == 0 -> NeoText.get("conquest.aether.allMine", d.plano)
            !a.available() -> NeoText.get("conquest.aether.none")
            else -> NeoText.get("conquest.aether.counts", a.matching(), a.commons(), a.uncommons(), a.rares(), a.mythics())
        },
        color = Color(0xFFC6D0DD), style = SUAVE, modifier = Modifier.heightIn(min = 34.dp),
    )
}

@Composable
private fun Grupo(clave: String, contenido: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Text(NeoText.get(clave), color = IconosDeConquista.EMBLEMAS, style = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.Bold))
        contenido()
    }
}

/** La carta que acaba de salir, y debajo las anteriores de esta visita. */
@Composable
private fun LoQueHaSalido(modifier: Modifier) {
    val sacadas = ConquestBridge.sacadas
    val ultima = sacadas.firstOrNull()
    Column(modifier.padding(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            val ancho = minOf((maxHeight - 26.dp) * (5f / 7f), maxWidth * 0.8f, 280.dp).coerceAtLeast(60.dp)
            if (ultima == null) {
                val forma = RoundedCornerShape(12.dp)
                Box(Modifier.width(ancho).aspectRatio(5f / 7f).clip(forma)
                    .background(Brush.radialGradient(listOf(Color(0xFF24506A), Color(0xFF131A23))))
                    .border(2.dp, IconosDeConquista.FRAGMENTOS.copy(alpha = 0.6f), forma), contentAlignment = Alignment.Center) {
                    Icono(IconosDeConquista.GEMA, IconosDeConquista.FRAGMENTOS, ancho * 0.36f, grosor = 0.5f)
                }
            } else {
                val entra = remember(sacadas) { Animatable(0f) }
                LaunchedEffect(sacadas) { entra.animateTo(1f, tween(260)) }
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.graphicsLayer {
                    alpha = entra.value
                    scaleX = 0.6f + 0.4f * entra.value
                    scaleY = scaleX
                }) {
                    CardFace(ultima, Modifier.width(ancho).clickable { Zoom.mostrar(ultima) })
                    Text(ultima.nombre, color = Neo.Texto, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center,
                        style = TextStyle(fontSize = 15.sp, fontWeight = FontWeight.Bold), modifier = Modifier.padding(top = 4.dp))
                }
            }
        }
        if (sacadas.size > 1) {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.height(66.dp).padding(top = 6.dp)) {
                items(sacadas.size - 1) { i ->
                    CardFace(sacadas[i + 1], Modifier.fillMaxHeight().clickable { Zoom.mostrarEnSerie(sacadas, i + 1) }, esquina = 4.dp)
                }
            }
        }
    }
}

// ----------------------------------------------------------------------
// Estadisticas
// ----------------------------------------------------------------------

@Composable
internal fun ConquestEstadisticas(s: ConquestBridge.Estadisticas, onCerrar: () -> Unit) {
    fun de(a: Int, b: Int) = miles(a) + " / " + miles(b)
    CuadroDeConquista(560.dp) {
        Text(NeoText.get("conquest.door.stats"), color = Neo.Texto, style = TextStyle(fontSize = 19.sp, fontWeight = FontWeight.Bold))
        Spacer(Modifier.height(12.dp))
        Linea("", s.plano, NeoText.get("conquest.stats.all"), titulo = true)
        Linea(NeoText.get("conquest.stats.battles"), de(s.aqui.wins(), s.aqui.losses()), de(s.todos.wins(), s.todos.losses()))
        Linea(NeoText.get("conquest.stats.events"), de(s.aqui.conquered(), s.aqui.events()), de(s.todos.conquered(), s.todos.events()))
        Linea(NeoText.get("conquest.stats.cards"), de(s.aqui.unlockedCards(), s.aqui.cards()), de(s.todos.unlockedCards(), s.todos.cards()))
        Linea(NeoText.get("conquest.stats.commanders"), de(s.aqui.commanders(), s.aqui.allCommanders()),
            de(s.todos.commanders(), s.todos.allCommanders()))
        Linea(NeoText.get("conquest.stats.walkers"), de(s.aqui.planeswalkers(), s.aqui.allPlaneswalkers()),
            de(s.todos.planeswalkers(), s.todos.allPlaneswalkers()))
        Spacer(Modifier.height(14.dp))
        BotonGrande(NeoText.get("common.close"), onPulsar = onCerrar)
    }
}

@Composable
private fun Linea(que: String, a: String, b: String, titulo: Boolean = false) {
    val estilo = TextStyle(fontSize = 13.sp, fontWeight = if (titulo) FontWeight.Bold else FontWeight.Normal)
    val color = if (titulo) IconosDeConquista.EMBLEMAS else Neo.Texto
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(que, color = Neo.TextoSuave, style = estilo, modifier = Modifier.weight(1.25f))
        Text(a, color = color, style = estilo, textAlign = TextAlign.End, modifier = Modifier.weight(1f))
        Text(b, color = color, style = estilo, textAlign = TextAlign.End, modifier = Modifier.weight(1f))
    }
}
