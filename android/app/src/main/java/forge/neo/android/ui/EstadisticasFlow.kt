package forge.neo.android.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.staggeredgrid.LazyStaggeredGridScope
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridItemSpan
import androidx.compose.foundation.lazy.staggeredgrid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import forge.neo.NeoText
import forge.neo.android.engine.EstadisticasBridge
import forge.neo.android.engine.NeoThreads
import forge.neo.stats.CardStats
import forge.neo.stats.DeckStats
import forge.neo.stats.GameLog
import forge.neo.stats.Moments
import forge.neo.stats.Overview
import forge.neo.stats.StatsMode
import forge.neo.stats.StatsTale
import forge.neo.stats.StatsText
import forge.neo.stats.Tally
import forge.neo.stats.TurnOrder
import forge.neo.stats.TurnStory
import java.time.LocalDate
import kotlin.math.roundToInt

/** A donde se puede ir dentro de las estadisticas. */
private sealed interface Pagina {
    data object Resumen : Pagina
    data object Mazos : Pagina
    data class Cartas(val mazo: String?) : Pagina
    data class Partidas(val titulo: String?, val cuales: List<GameLog>?) : Pagina
    data class Mazo(val id: String) : Pagina
    data class Carta(val nombre: String, val mazo: String?) : Pagina
    data class Partida(val g: GameLog) : Pagina
    data class Anyo(val anyo: Int) : Pagina
}

/**
 * LAS ESTADISTICAS DE TUS PARTIDAS (decision 945): la pantalla del PC de muellerd
 * (`StatsScreen`) con las mismas cuentas y los mismos textos, repartida para un movil:
 * una columna en vertical y las que quepan en horizontal.
 *
 * Todo lo que cuenta se calcula fuera del hilo de la interfaz ([calculado]): con mil
 * partidas, `CardStats.of` no cabe en un fotograma.
 *
 * @param mazo entrar en la pagina de ese mazo (`DeckIdentity`), y volver de ahi es salir
 */
@Composable
fun EstadisticasFlow(mazo: String? = null, onSalir: () -> Unit) {
    val pila = remember { mutableStateListOf<Pagina>(if (mazo == null) Pagina.Resumen else Pagina.Mazo(mazo)) }
    var modo by rememberSaveable { mutableStateOf<String?>(null) }
    var anyo by rememberSaveable { mutableStateOf<Int?>(null) }
    val guardado = rememberSaveableStateHolder()

    DisposableEffect(Unit) {
        EstadisticasBridge.cargar()
        onDispose { EstadisticasBridge.soltar() }
    }

    fun abrir(p: Pagina) { pila.add(p) }
    fun volver() {
        if (pila.size <= 1) onSalir()
        else {
            guardado.removeState(pila.lastIndex)
            pila.removeAt(pila.lastIndex)
        }
    }
    fun pestanya(p: Pagina) {
        for (i in pila.indices) guardado.removeState(i)
        pila.clear()
        pila.add(p)
    }
    BackHandler(enabled = Zoom.carta == null) { volver() }

    val todas = EstadisticasBridge.todas
    val partidas = calculado(todas, modo, anyo) { todas?.let { EstadisticasBridge.filtrar(it, modo, anyo) } }

    Column(Modifier.fillMaxSize().background(Neo.Mesa).windowInsetsPadding(WindowInsets.safeDrawing)) {
        CabeceraDeModo(
            titulo = NeoText.get("history.title"),
            subtitulo = when {
                todas == null -> NeoText.get("history.loading")
                partidas == null || todas.isEmpty() -> ""
                partidas.size == 1 -> NeoText.get("history.count.one")
                else -> NeoText.get("history.count", StatsText.number(partidas.size.toLong()))
            },
            onVolver = ::volver,
        )
        if (todas == null || partidas == null) return@Column
        if (todas.isEmpty()) {
            Vacio(NeoText.get("history.empty") + "\n\n" + NeoText.get("history.emptyText"))
            return@Column
        }
        if (pila.size == 1 && mazo == null) {
            Pestanyas(pila.first(), ::pestanya)
            Filtros(todas, modo, anyo, { modo = it }, { anyo = it })
        }
        if (partidas.isEmpty()) {
            Vacio(NeoText.get("history.nothing") + "\n\n" + NeoText.get("history.nothingText"))
            return@Column
        }
        val p = pila.last()
        guardado.SaveableStateProvider(pila.lastIndex) {
            when (p) {
                Pagina.Resumen -> Resumen(partidas, anyo, ::abrir)
                Pagina.Mazos -> Mazos(partidas, ::abrir)
                is Pagina.Cartas -> Cartas(partidas, p.mazo, ::abrir)
                is Pagina.Partidas -> Partidas(p.titulo, p.cuales ?: partidas, ::abrir)
                is Pagina.Mazo -> MazoEntero(partidas, p.id, ::abrir)
                is Pagina.Carta -> CartaEntera(partidas, p.nombre, p.mazo, ::abrir)
                is Pagina.Partida -> PartidaEntera(p.g, ::abrir)
                is Pagina.Anyo -> ElAnyo(partidas, p.anyo, ::abrir)
            }
        }
    }
}

/** Lo que da [que], calculado en el hilo del motor; null mientras tanto. */
@Composable
private fun <T> calculado(vararg claves: Any?, que: () -> T?): T? {
    val caja = remember(*claves) { mutableStateOf<T?>(null) }
    LaunchedEffect(*claves) {
        NeoThreads.onEngine {
            val r = runCatching(que).onFailure { android.util.Log.e("NeoStats", "no se ha podido calcular", it) }.getOrNull()
            NeoThreads.runLater { caja.value = r }
        }
    }
    return caja.value
}

@Composable
private fun Pestanyas(actual: Pagina, ir: (Pagina) -> Unit) {
    val todas = listOf("OVERVIEW" to Pagina.Resumen, "DECKS" to Pagina.Mazos, "CARDS" to Pagina.Cartas(null),
        "GAMES" to Pagina.Partidas(null, null))
    Opciones(
        todas.map { NeoText.get("history.tab." + it.first) },
        todas.indexOfFirst { it.second::class == actual::class },
        Modifier.padding(horizontal = 14.dp),
    ) { ir(todas[it].second) }
    Spacer(Modifier.height(8.dp))
}

/** Los modos y los anyos que has jugado.  Con uno solo no hay nada que elegir. */
@Composable
private fun Filtros(todas: List<GameLog>, modo: String?, anyo: Int?, onModo: (String?) -> Unit, onAnyo: (Int?) -> Unit) {
    val que = calculado(todas) {
        Overview(todas).by { StatsMode.label(it) }.keys.toList() to
            todas.map { EstadisticasBridge.dia(it).year }.distinct().sortedDescending()
    } ?: return
    val (modos, anyos) = que
    if (modos.size < 2 && anyos.size < 2) return
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(start = 14.dp, end = 14.dp, bottom = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (anyos.size > 1) {
            Chip(NeoText.get("history.allTime"), anyo == null) { onAnyo(null) }
            anyos.forEach { a -> Chip(a.toString(), anyo == a) { onAnyo(a) } }
            Spacer(Modifier.width(10.dp))
        }
        if (modos.size > 1) {
            Chip(NeoText.get("history.allModes"), modo == null) { onModo(null) }
            modos.forEach { m -> Chip(m, modo == m) { onModo(m) } }
        }
    }
}

// ----------------------------------------------------------------------
// El resumen
// ----------------------------------------------------------------------

private class DatosDeResumen(val o: Overview, val modos: List<Barra>, val comandantes: List<Barra>, val mazos: List<Barra>,
    val linea: Linea, val horas: List<Barra>, val mejorDia: Int)

@Composable
private fun Resumen(partidas: List<GameLog>, anyo: Int?, abrir: (Pagina) -> Unit) {
    val d = calculado(partidas) {
        val o = Overview(partidas)
        val semana = IntArray(7)
        o.days.forEach { (dia, l) -> semana[dia.dayOfWeek.ordinal] += l.size }
        DatosDeResumen(o, barras(o.by { StatsMode.label(it) }), barras(DeckStats.commandersFaced(partidas)),
            barras(DeckStats.decksFaced(partidas)), linea(partidas),
            (0..3).map { i ->
                val parte = (i + 1) % 4 // la manyana primero, la noche al final
                Barra(NeoText.get("history.part.$parte"), o.partOfDay[parte], StatsText.number(o.partOfDay[parte].toLong()))
            },
            semana.indices.maxByOrNull { semana[it] } ?: 0)
    } ?: return
    val o = d.o
    Rejilla {
        ancho { Fichas(
            { FichaDePartidas(o.tally, it) },
            { Ficha(o.tally.percent().toString() + "%", NeoText.get("history.tile.won", o.tally.margin()), it, o.tally) },
            { Ficha(kotlin.math.abs(o.streak).toString(),
                NeoText.get(if (o.streak < 0) "history.tile.lostRow" else "history.tile.wonRow", o.bestStreak), it) },
            { Ficha(StatsText.decimal(o.averageTurns),
                NeoText.get("history.tile.turns", o.averageMinutes.roundToInt()), it) },
        ) }
        ancho {
            val hoy = LocalDate.now()
            val desde = if (anyo == null) hoy.minusWeeks(52) else LocalDate.of(anyo, 1, 1)
            val hasta = if (anyo == null) hoy else LocalDate.of(anyo, 12, 31)
            Tarjeta(if (anyo == null) NeoText.get("history.heat.year") else NeoText.get("history.heat.in", anyo.toString())) {
                Calendario(o.days, desde, hasta) { dia ->
                    abrir(Pagina.Partidas(NeoText.get("history.games.day", StatsText.day(dia)), o.days[dia].orEmpty()))
                }
                Spacer(Modifier.height(10.dp))
                val a = anyo ?: hoy.year
                BotonPlano(NeoText.get("history.year.open", a.toString())) { abrir(Pagina.Anyo(a)) }
            }
        }
        item { Tarjeta(NeoText.get("history.line.title")) { LineaDeVictorias(d.linea) } }
        item { Records(o, abrir) }
        item { Tarjeta(NeoText.get("history.when")) {
            Barras(d.horas)
            Suave(NeoText.get("history.when.best", StatsText.weekday(d.mejorDia, true)))
        } }
        item { Tarjeta(NeoText.get("history.byMode")) { Barras(d.modos) } }
        if (d.comandantes.isNotEmpty()) item { Tarjeta(NeoText.get("history.faced.commanders")) { Barras(d.comandantes) } }
        if (d.mazos.isNotEmpty()) item { Tarjeta(NeoText.get("history.faced.decks")) { Barras(d.mazos) } }
    }
}

@Composable
private fun Records(o: Overview, abrir: (Pagina) -> Unit) = Tarjeta(NeoText.get("history.records")) {
    val rapida = remember(o) { o.fastestWin() }
    val larga = remember(o) { o.longest() }
    val golpe = remember(o) { o.biggestHitGame() }
    val lleno = remember(o) { o.days.entries.maxByOrNull { it.value.size } }
    rapida?.let { g -> DatoDe("history.record.fast", NeoText.get("history.turn", Overview.rounds(g))) { abrir(Pagina.Partida(g)) } }
    larga?.let { g -> DatoDe("history.record.long", NeoText.get("history.turn", Overview.rounds(g))) { abrir(Pagina.Partida(g)) } }
    golpe?.let { g ->
        val e = Overview.biggestHit(g, true)
        DatoDe("history.record.hit", "" + e.n + (e.c?.let { ", " + StatsText.card(it) } ?: "")) { abrir(Pagina.Partida(g)) }
    }
    DatoDe("history.record.streak", StatsText.number(o.bestStreak.toLong()))
    lleno?.let { (dia, l) ->
        DatoDe("history.record.day", NeoText.get("history.record.dayValue", l.size, StatsText.day(dia))) {
            abrir(Pagina.Partidas(NeoText.get("history.games.day", StatsText.day(dia)), l))
        }
    }
}

// ----------------------------------------------------------------------
// Los mazos
// ----------------------------------------------------------------------

@Composable
private fun Mazos(partidas: List<GameLog>, abrir: (Pagina) -> Unit) {
    val mazos = calculado(partidas) {
        DeckStats.of(partidas).map { it to EstadisticasBridge.retrato(EstadisticasBridge.portada(it)) }
    } ?: return
    LazyColumn(contentPadding = PaddingValues(14.dp, 0.dp, 14.dp, 14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        items(mazos) { (d, cara) ->
            Row(Modifier.caja().clickable { abrir(Pagina.Mazo(d.id)) }.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                Arte(cara, 84.dp, 58.dp)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Fuerte(d.name())
                    val cuando = NeoText.get("history.last", StatsText.day(d.last().start))
                    Suave(if (d.commanders().isEmpty()) cuando else nombres(d.commanders()) + "  \u00b7  " + cuando, 2)
                    Spacer(Modifier.height(4.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        BarraDeTanto(d.tally, Modifier.weight(1f, fill = false).width(120.dp))
                        Spacer(Modifier.width(8.dp))
                        Tanto(d.tally)
                    }
                }
            }
        }
    }
}

private class DatosDeMazo(val d: DeckStats, val cara: CardBrief?, val linea: Linea, val contra: List<Barra>,
    val mejores: List<Estrella>, val peores: List<Estrella>, val seSabeAlgo: Boolean)

/** Una carta que destaca, y por que. */
private class Estrella(val nombre: String, val porque: String, val carta: CardBrief?)

private fun estrellas(d: DeckStats): Triple<List<Estrella>, List<Estrella>, Boolean> {
    val sabidas = CardStats.of(d.games).filter { !it.land && it.seen.enough() }
    val usadas = HashSet<String>()
    fun una(minimo: Double, nota: (CardStats) -> Double, porque: (CardStats) -> String): Estrella? {
        val c = sabidas.filter { it.name !in usadas && nota(it) >= minimo }.maxByOrNull(nota) ?: return null
        usadas.add(c.name)
        return Estrella(c.name, porque(c), EstadisticasBridge.retrato(c.name))
    }
    val mejores = listOfNotNull(
        una(1.0, { it.damage.toDouble() }) { NeoText.get("history.star.damage", StatsText.number(it.damage)) },
        una(-1.0, { it.seen.interval()[0] - d.tally.rate() * 0.5 }) { NeoText.get("history.star.drawn", it.seen.percent(), it.seen.margin()) },
        una(1.0, { it.timesCast.toDouble() }) { NeoText.get("history.star.cast", it.timesCast) },
    )
    val peores = listOfNotNull(
        una(0.25, { it.stuckRate() }) { NeoText.get("history.look.stuck", (it.stuckRate() * 100).roundToInt()) },
        una(0.5, { 1 - it.cast.games() / it.seen.games().toDouble() }) { NeoText.get("history.look.uncast", it.cast.games(), it.seen.games()) },
        una(2.0, { it.held() }) { NeoText.get("history.look.held", StatsText.decimal(it.held())) },
    )
    return Triple(mejores, peores, sabidas.isNotEmpty())
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MazoEntero(partidas: List<GameLog>, id: String, abrir: (Pagina) -> Unit) {
    val caja = calculado(partidas, id) {
        val d = DeckStats.of(partidas).firstOrNull { it.id == id }
        listOf(d?.let {
            val (mejores, peores, algo) = estrellas(it)
            DatosDeMazo(it, EstadisticasBridge.retrato(EstadisticasBridge.portada(it)), linea(it.games),
                barras(it.matchups(), 7), mejores, peores, algo)
        })
    } ?: return
    val x = caja.first()
    if (x == null) {
        Vacio(NeoText.get("history.deck.none") + "\n\n" + NeoText.get("history.deck.noneText"))
        return
    }
    val d = x.d
    Rejilla {
        ancho {
            Column(Modifier.caja().padding(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Arte(x.cara, 120.dp, 84.dp)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(d.name(), color = Neo.Texto, style = TextStyle(fontSize = 18.sp, fontWeight = FontWeight.Bold),
                            maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Spacer(Modifier.height(4.dp))
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(3.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            d.games.takeLast(10).forEach { Resultado(it) }
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    d.commanders().forEach { c -> BotonPlano(StatsText.card(c) + "  \u203a") { abrir(Pagina.Carta(c, d.id)) } }
                    BotonPlano(NeoText.get("history.deck.cards")) { abrir(Pagina.Cartas(d.id)) }
                    BotonPlano(NeoText.get("history.deck.games")) { abrir(Pagina.Partidas(d.name(), d.games)) }
                }
            }
        }
        ancho { Fichas(
            { FichaDePartidas(d.tally, it) },
            { Ficha(d.tally.percent().toString() + "%", NeoText.get("history.tile.wonShort", d.tally.margin()), it, d.tally) },
        ) }
        item { Tarjeta(NeoText.get("history.line.title")) { LineaDeVictorias(x.linea) } }
        item { Tarjeta(NeoText.get("history.opening")) {
            DatoDe("history.opening.mulligans", (d.mulliganRate() * 100).roundToInt().toString() + "%")
            DatoDe("history.opening.lands", decimal(d.landsKept()))
            DatoDe("history.opening.lands4", decimal(d.landsBy(4)))
            DatoDe("history.opening.play", tanto(d.onThePlay))
            DatoDe("history.opening.draw", tanto(d.onTheDraw))
            if (d.commanderCasts() >= 0) DatoDe("history.commander.casts", decimal(d.commanderCasts()))
        } }
        item { Tarjeta(NeoText.get("history.star")) {
            Estrellas(x.mejores, NeoText.get("history.star.none", Tally.ENOUGH)) { abrir(Pagina.Carta(it, d.id)) }
        } }
        item { Tarjeta(NeoText.get("history.look")) {
            Estrellas(x.peores, NeoText.get(if (x.seSabeAlgo) "history.look.none" else "history.star.none", Tally.ENOUGH)) {
                abrir(Pagina.Carta(it, d.id))
            }
        } }
        if (x.contra.isNotEmpty()) item { Tarjeta(NeoText.get("history.matchups")) { Barras(x.contra) } }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Estrellas(cuales: List<Estrella>, ninguna: String, onCarta: (String) -> Unit) {
    if (cuales.isEmpty()) {
        Suave(ninguna)
        return
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        cuales.forEach { e ->
            Column(Modifier.width(92.dp)) {
                e.carta?.let { CartaTocable(it, onTocar = { onCarta(e.nombre) }) }
                Spacer(Modifier.height(4.dp))
                Fuerte(StatsText.card(e.nombre), 12)
                Suave(e.porque)
            }
        }
    }
}

// ----------------------------------------------------------------------
// Las cartas
// ----------------------------------------------------------------------

private enum class OrdenDeCartas { DRAWN, CAST, WON, DAMAGE, OPENING, TURN, NAME }

@Composable
private fun Cartas(partidas: List<GameLog>, mazo: String?, abrir: (Pagina) -> Unit) {
    var busca by rememberSaveable { mutableStateOf("") }
    var tierras by rememberSaveable { mutableStateOf(false) }
    var orden by rememberSaveable { mutableStateOf(OrdenDeCartas.DRAWN) }
    var de by rememberSaveable { mutableStateOf(mazo) }
    val mazos = calculado(partidas) { DeckStats.of(partidas).map { it.id to it.name() } }
    val todas = calculado(partidas, de) {
        CardStats.of(if (de == null) partidas else DeckStats.of(partidas).firstOrNull { it.id == de }?.games.orEmpty())
            .map { it to StatsText.card(it.name) }
    }
    val vistas = calculado(todas, busca, tierras, orden) {
        val q = busca.trim().lowercase()
        todas?.filter { (c, n) -> (tierras || !c.land) && (q.isEmpty() || c.name.lowercase().contains(q) || n.lowercase().contains(q)) }
            ?.sortedWith(comparador(orden))
    }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            CampoDeTexto(busca, Modifier.weight(1f), marcador = NeoText.get("history.cards.search")) { busca = it }
            Spacer(Modifier.width(8.dp))
            Chip(NeoText.get("history.cards.lands"), tierras) { tierras = !tierras }
        }
        Spacer(Modifier.height(8.dp))
        if (mazos != null && mazos.size > 1) {
            FilaDeChips {
                Chip(NeoText.get("history.cards.allDecks"), de == null) { de = null }
                mazos.forEach { (id, nombre) -> Chip(nombre, de == id) { de = id } }
            }
        }
        FilaDeChips { OrdenDeCartas.entries.forEach { o -> Chip(NeoText.get("history.col.$o"), orden == o) { orden = o } } }
        if (vistas == null) return@Column
        LazyColumn(contentPadding = PaddingValues(14.dp, 0.dp, 14.dp, 14.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            item { Suave(NeoText.get("history.cards.table", StatsText.number(vistas.size.toLong()))) }
            items(vistas, key = { it.first.name }) { (c, nombre) ->
                Row(Modifier.caja().clickable { abrir(Pagina.Carta(c.name, de)) }.padding(horizontal = 12.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Fuerte(nombre)
                        Suave(NeoText.get("history.col.DRAWN") + " " + StatsText.number(c.timesDrawn.toLong()) + "  \u00b7  " +
                            NeoText.get("history.col.CAST") + " " + StatsText.number(c.timesCast.toLong()) +
                            (if (c.damage > 0) "  \u00b7  " + NeoText.get("history.col.DAMAGE") + " " + StatsText.number(c.damage) else ""), 2)
                    }
                    Spacer(Modifier.width(8.dp))
                    when (orden) {
                        OrdenDeCartas.OPENING -> Fuerte(StatsText.number(c.timesOpening.toLong()))
                        OrdenDeCartas.TURN -> Fuerte(turnoDe(c))
                        else -> Tanto(c.seen)
                    }
                }
            }
        }
    }
}

private fun comparador(o: OrdenDeCartas): Comparator<Pair<CardStats, String>> {
    val por: Comparator<Pair<CardStats, String>> = when (o) {
        OrdenDeCartas.NAME -> {
            val c = java.text.Collator.getInstance(StatsText.locale())
            Comparator { a, b -> c.compare(a.second, b.second) }
        }
        OrdenDeCartas.OPENING -> compareByDescending { it.first.timesOpening }
        OrdenDeCartas.DRAWN -> compareByDescending { it.first.timesDrawn }
        OrdenDeCartas.CAST -> compareByDescending { it.first.timesCast }
        OrdenDeCartas.TURN -> compareBy { if (it.first.timesCast == 0) 999.0 else it.first.castTurn() }
        // Las que ya se pueden juzgar, por lo mas bajo que pueden ser; el resto detras.
        OrdenDeCartas.WON -> compareBy<Pair<CardStats, String>> { !it.first.seen.enough() }.thenByDescending { it.first.seen.interval()[0] }
        OrdenDeCartas.DAMAGE -> compareByDescending { it.first.damage }
    }
    return por.thenBy { it.first.name }
}

private class DatosDeCarta(val c: CardStats, val donde: String, val manda: Boolean, val con: List<GameLog>, val carta: CardBrief?)

@Composable
private fun CartaEntera(partidas: List<GameLog>, nombre: String, mazo: String?, abrir: (Pagina) -> Unit) {
    val caja = calculado(partidas, nombre, mazo) {
        val solo = mazo?.let { m -> DeckStats.of(partidas).firstOrNull { it.id == m } }
        val de = solo?.games ?: partidas
        val c = CardStats.of(de).firstOrNull { it.name == nombre }
        listOf(c?.let {
            DatosDeCarta(c,
                if (solo == null) NeoText.get("history.card.everywhere", c.inDeck.games()) else NeoText.get("history.card.in", solo.name(), c.inDeck.games()),
                // Un comandante espera en la zona de mando: lo de la mano seria todo ceros.
                de.filter { it.detailed && it.deck.cards.containsKey(nombre) }.all { nombre in it.deck.commanders } && c.timesOpening + c.timesDrawn == 0,
                de.filter { g -> g.events.any { it.p == g.me && nombre == it.c } }, EstadisticasBridge.retrato(nombre))
        })
    } ?: return
    val x = caja.first()
    if (x == null) {
        Vacio(StatsText.card(nombre) + "\n\n" + NeoText.get("history.nothingText"))
        return
    }
    val c = x.c
    Rejilla {
        ancho {
            Row(Modifier.caja().padding(12.dp)) {
                x.carta?.let { b -> Box(Modifier.width(110.dp)) { CartaTocable(b, onTocar = { Zoom.mostrar(b) }) } }
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(StatsText.card(nombre), color = Neo.Texto, style = TextStyle(fontSize = 18.sp, fontWeight = FontWeight.Bold))
                    Suave(x.donde)
                    Spacer(Modifier.height(10.dp))
                    BotonPlano(NeoText.get("history.card.games")) { abrir(Pagina.Partidas(StatsText.card(nombre), x.con)) }
                }
            }
        }
        item {
            if (x.manda) Tarjeta(NeoText.get("history.card.command")) {
                DatoDe("history.card.cast", veces(c.timesCast))
                DatoDe("history.commander.casts", StatsText.decimal(c.timesCast / maxOf(1, c.inDeck.games()).toDouble()))
                DatoDe("history.card.turn", turnoDe(c))
                DatoDe("history.card.uncast", NeoText.get("history.of", c.neverSeen.games(), c.inDeck.games()))
            } else Tarjeta(NeoText.get("history.card.life")) {
                DatoDe("history.card.opening", veces(c.timesOpening))
                DatoDe("history.card.drawn", veces(c.timesDrawn))
                DatoDe("history.card.fetched", veces(c.timesFetched))
                DatoDe("history.card.cast", veces(c.timesCast))
                DatoDe("history.card.turn", turnoDe(c))
                DatoDe("history.card.held", if (c.held() < 0) "\u2013" else NeoText.get("history.turns", StatsText.decimal(c.held())))
                DatoDe("history.card.stuck", veces(c.timesLeftInHand))
                DatoDe("history.card.sent", veces(c.timesSentBack))
                DatoDe("history.card.never", NeoText.get("history.of", c.neverSeen.games(), c.inDeck.games()))
            }
        }
        item { Tarjeta(NeoText.get("history.card.table")) {
            DatoDe("history.card.damage", StatsText.number(c.damage))
            DatoDe("history.card.damagePlayers", StatsText.number(c.damageToPlayers))
            DatoDe("history.card.died", veces(c.timesDied))
            DatoDe("history.card.countered", veces(c.timesCountered))
            DatoDe("history.card.discarded", veces(c.timesDiscarded))
        } }
        item { Tarjeta(NeoText.get("history.card.won")) {
            val filas = if (x.manda) listOf("cast" to c.cast, "uncast" to c.neverSeen)
                else listOf("opening" to c.opening, "seen" to c.seen, "cast" to c.cast, "without" to c.neverSeen)
            filas.forEach { (clave, t) ->
                Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Suave(NeoText.get("history.card.won.$clave"))
                        Spacer(Modifier.height(3.dp))
                        BarraDeTanto(t, Modifier.fillMaxWidth())
                    }
                    Spacer(Modifier.width(10.dp))
                    Tanto(t)
                }
            }
            Spacer(Modifier.height(4.dp))
            Suave(NeoText.get("history.card.caution"))
        } }
    }
}

// ----------------------------------------------------------------------
// Las partidas
// ----------------------------------------------------------------------

@Composable
private fun Partidas(titulo: String?, cuales: List<GameLog>, abrir: (Pagina) -> Unit) {
    val lista = remember(cuales) { cuales.asReversed() }
    val tanto = remember(cuales) { Tally().also { t -> cuales.forEach(t::add) } }
    LazyColumn(contentPadding = PaddingValues(14.dp, 0.dp, 14.dp, 14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (titulo != null) item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f, fill = false)) { Fuerte(titulo, 16) }
                Spacer(Modifier.width(12.dp))
                Tanto(tanto)
            }
        }
        items(lista, key = { it.id }) { g ->
            Row(Modifier.caja().clickable { abrir(Pagina.Partida(g)) }.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                Resultado(g)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Fuerte(g.deck.name)
                    Suave(contra(g), 2)
                    Suave(StatsMode.label(g) + "  \u00b7  " + NeoText.get("history.turn", Overview.rounds(g)) + "  \u00b7  " +
                        NeoText.get("history.minutes", g.minutes()) + "  \u00b7  " + StatsText.`when`(g.start), 2)
                }
            }
        }
    }
}

private fun contra(g: GameLog) = NeoText.get("history.against", g.opponents().joinToString("  \u00b7  ") { StatsText.who(it.label()) })

private class DatosDePartida(val momentos: List<Moments.Moment>, val principales: List<Moments.Moment>, val orden: TurnOrder,
    val turnos: List<TurnoContado>, val mano: List<Pair<String, CardBrief?>>, val tierras: Int, val sobraron: String) {
    val rondas = turnos.groupBy { it.t.round }.toList()
    /** Quienes jugaron, por orden de turno. */
    val asientos = turnos.map { it.t.owner }.distinct()
}

/** Un turno con las cartas que jugo su duenyo y lo demas en frases. */
private class TurnoContado(val t: TurnStory.Turn, val cartas: List<Pair<String, CardBrief?>>, val frases: List<StatsTale.Line>,
    /** Con que vida se queda su duenyo, y la que tenia: null si no se sabe. */
    val vida: Int?, val antes: Int?)

private fun leerPartida(g: GameLog): DatosDePartida {
    val caras = HashMap<String, CardBrief?>()
    fun cara(n: String) = caras.getOrPut(n) { EstadisticasBridge.retrato(n) }
    val momentos = Moments.of(g)
    val vidas = HashMap<Int, Int>()
    g.events.forEach { if (it.k == GameLog.Kind.LIFE) vidas.putIfAbsent(it.p, it.n) }
    val turnos = TurnStory.of(g).map { t ->
        val antes = vidas[t.owner]
        t.life.forEach { (quien, v) -> vidas[quien] = v[1] }
        val jugadas = listOf(TurnStory.What.LAND, TurnStory.What.CAST).flatMap { w ->
            t.items(t.owner, w).flatMap { i -> List(i.times) { i.card } }
        }.filterNotNull()
        TurnoContado(t, jugadas.map { it to cara(it) }, StatsTale.turn(g, t), vidas[t.owner], antes)
    }
    val mano = g.events.filter { it.k == GameLog.Kind.OPENING && it.c != null }.map { it.c }
    val sobraron = g.events.filter { it.k == GameLog.Kind.LEFT_IN_HAND && it.c != null }.groupingBy { it.c }.eachCount()
        .entries.joinToString(" \u00b7 ") { (n, k) -> StatsText.card(n) + if (k > 1) " \u00d7$k" else "" }
    return DatosDePartida(momentos, StatsTale.mostTelling(momentos, g.me), TurnOrder.of(g), turnos, mano.map { it to cara(it) },
        mano.count { it in g.deck.lands }, sobraron)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PartidaEntera(g: GameLog, abrir: (Pagina) -> Unit) {
    val d = calculado(g) { leerPartida(g) } ?: return
    var todos by rememberSaveable { mutableStateOf(false) }
    val enColumnas = !LocalPantallaEstrecha.current && d.asientos.size <= 4
    Rejilla(330.dp) {
        ancho {
            Row(Modifier.caja().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Resultado(g)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(NeoText.get(when {
                        g.won() -> "history.game.won"
                        g.draw() -> "history.game.drawn"
                        g.result == GameLog.Result.CONCEDED -> "history.game.quit"
                        else -> "history.game.lost"
                    }, Overview.rounds(g)), color = Neo.Texto, style = TextStyle(fontSize = 18.sp, fontWeight = FontWeight.Bold))
                    Suave(g.deck.name + "  \u00b7  " + contra(g) + "  \u00b7  " + StatsText.`when`(g.start) + "  \u00b7  " +
                        StatsMode.label(g) + "  \u00b7  " + NeoText.get("history.minutes", g.minutes()))
                }
                Spacer(Modifier.width(8.dp))
                BotonPlano(NeoText.get("history.game.deck")) { abrir(Pagina.Mazo(g.deck.id)) }
            }
        }
        if (!g.detailed || g.events.isEmpty()) {
            ancho { Suave(NeoText.get("history.game.noDetail")) }
            return@Rejilla
        }
        ancho { Tarjeta(NeoText.get("history.game.chart")) { GraficoDePartida(g, d.orden) } }
        if (d.momentos.isNotEmpty()) item {
            Tarjeta(NeoText.get("history.game.moments")) {
                (if (todos) d.momentos else d.principales).forEach { m ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
                        Box(Modifier.width(42.dp)) { Fuerte(NeoText.get("history.turn", d.orden.round(m.event().t)), 13) }
                        Normal(StatsTale.moment(g, m))
                    }
                }
                if (!todos && d.momentos.size > d.principales.size) {
                    Spacer(Modifier.height(6.dp))
                    BotonPlano(NeoText.get("history.moment.all", d.momentos.size)) { todos = true }
                }
            }
        }
        if (d.mano.isNotEmpty()) item {
            Tarjeta(NeoText.get(if (g.mulligans == 0) "history.game.hand" else "history.game.handMull", d.mano.size, d.tierras, g.mulligans)) {
                Minis(d.mano, 58.dp) { abrir(Pagina.Carta(it, null)) }
            }
        }
        ancho { Fuerte(NeoText.get("history.game.turns"), 16) }
        // Con sitio, como en el PC: una fila por ronda y una columna por jugador.  En dos columnas sueltas el orden
        // saltaba de un lado a otro y no se seguia.
        if (enColumnas) d.rondas.forEach { (_, ronda) ->
            ancho {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    d.asientos.forEach { quien ->
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            ronda.filter { it.t.owner == quien }.forEach { UnTurno(g, it) }
                        }
                    }
                }
            }
        }
        else items(d.turnos) { t -> UnTurno(g, t) }
        if (d.sobraron.isNotEmpty()) ancho { Normal(NeoText.get("history.turns.left", d.sobraron)) }
    }
}

@Composable
private fun UnTurno(g: GameLog, x: TurnoContado) {
    val mio = x.t.owner == g.me
    Column(Modifier.caja(if (mio) Neo.Acento.copy(alpha = 0.55f) else Neo.Borde).padding(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Fuerte(NeoText.get("history.turn", x.t.round), 13)
            Spacer(Modifier.width(8.dp))
            Box(Modifier.weight(1f)) {
                Text(StatsTale.seat(g, x.t.owner), color = if (mio) Neo.Acento else Neo.TextoSuave,
                    style = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.SemiBold), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (x.vida != null) {
                Normal(NeoText.get("history.turns.life", x.vida.toString().replace('-', '\u2212')))
                val cambio = if (x.antes == null) 0 else x.vida - x.antes
                if (cambio != 0) {
                    Spacer(Modifier.width(6.dp))
                    Text((if (cambio > 0) "+" else "\u2212") + kotlin.math.abs(cambio),
                        color = if (cambio > 0) Neo.Valido else Neo.Peligro, style = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.Bold))
                }
            }
        }
        if (x.cartas.isNotEmpty()) {
            Spacer(Modifier.height(6.dp))
            Minis(x.cartas, 46.dp, null)
        } else {
            Suave(NeoText.get("history.turns.nothing"))
        }
        x.frases.forEach { l ->
            Text(l.text(), color = if (l.hurts()) Neo.Peligro else if (l.out()) Neo.Texto else Neo.TextoSuave,
                style = TextStyle(fontSize = 12.sp, lineHeight = 16.sp, fontWeight = if (l.out()) FontWeight.Bold else FontWeight.Normal),
                modifier = Modifier.padding(top = 3.dp))
        }
    }
}

/** Cartas en pequenyo.  Sin [onTocar], tocarla la amplia. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Minis(cartas: List<Pair<String, CardBrief?>>, ancho: Dp, onTocar: ((String) -> Unit)?) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        cartas.forEach { (nombre, b) ->
            if (b == null) Normal(StatsText.card(nombre))
            else Box(Modifier.width(ancho)) { CartaTocable(b, onTocar = { if (onTocar == null) Zoom.mostrar(b) else onTocar(nombre) }) }
        }
    }
}

// ----------------------------------------------------------------------
// El anyo
// ----------------------------------------------------------------------

private class Hito(val titulo: String, val carta: CardBrief?, val nombre: String, val texto: String, val ir: Pagina?)

@Composable
private fun ElAnyo(partidas: List<GameLog>, anyo: Int, abrir: (Pagina) -> Unit) {
    val caja = calculado(partidas, anyo) {
        val mias = EstadisticasBridge.filtrar(partidas, null, anyo)
        listOf(if (mias.isEmpty()) null else Triple(Overview(mias), mias.sumOf { it.minutes() }, hitos(mias)))
    } ?: return
    val x = caja.first()
    if (x == null) {
        Vacio(NeoText.get("history.nothing"))
        return
    }
    val (o, minutos, hitos) = x
    Rejilla(200.dp) {
        ancho { Text(NeoText.get("history.year.title", anyo.toString()), color = Neo.Texto, textAlign = TextAlign.Center,
            style = TextStyle(fontSize = 24.sp, fontWeight = FontWeight.Bold), modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp)) }
        ancho { Fichas(
            { FichaDePartidas(o.tally, it) },
            { Ficha(o.tally.percent().toString() + "%", NeoText.get("history.tile.won", o.tally.margin()), it, o.tally) },
            { Ficha(StatsText.number((minutos / 60.0).roundToInt().toLong()), NeoText.get("history.year.hours"), it) },
            { Ficha(o.bestStreak.toString(), NeoText.get("history.year.streak"), it) },
        ) }
        items(hitos) { h ->
            Column(
                Modifier.caja().then(if (h.ir != null) Modifier.clickable { abrir(h.ir) } else Modifier).padding(14.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Rotulo(h.titulo)
                h.carta?.let { b -> Box(Modifier.width(140.dp)) {
                    CartaTocable(b, onTocar = { if (h.ir != null) abrir(h.ir) else Zoom.mostrar(b) })
                } }
                Spacer(Modifier.height(8.dp))
                Text(h.nombre, color = Neo.Texto, style = TextStyle(fontSize = 15.sp, fontWeight = FontWeight.SemiBold), textAlign = TextAlign.Center)
                Text(h.texto, color = Neo.TextoSuave, style = TextStyle(fontSize = 12.sp), textAlign = TextAlign.Center)
            }
        }
    }
}

private fun hitos(mias: List<GameLog>): List<Hito> {
    val salen = ArrayList<Hito>()
    val mazo = DeckStats.of(mias).first()
    salen.add(Hito(NeoText.get("history.year.deck"), EstadisticasBridge.retrato(EstadisticasBridge.portada(mazo)), mazo.name(),
        NeoText.get("history.record", mazo.tally.won(), mazo.tally.games()), Pagina.Mazo(mazo.id)))
    // Un comandante no: siempre esta a mano, asi que ganaria todos los anyos.
    val mandan = mias.flatMap { it.deck.commanders }.toSet()
    CardStats.of(mias).filter { !it.land && it.timesCast > 0 && it.name !in mandan }.maxByOrNull { it.timesCast }?.let { c ->
        salen.add(Hito(NeoText.get("history.year.card"), EstadisticasBridge.retrato(c.name), StatsText.card(c.name),
            NeoText.get("history.star.cast", c.timesCast), Pagina.Carta(c.name, null)))
    }
    // El que mas te ha ganado; con tres partidas al menos, o cualquiera seria una nemesis.
    DeckStats.matchups(mias).entries.filter { it.value.games() >= 3 && it.value.lost() > 0 }.maxByOrNull { it.value.lost() }?.let { (quien, t) ->
        salen.add(Hito(NeoText.get("history.year.nemesis"), EstadisticasBridge.retrato(quien.split(" + ")[0]), StatsText.who(quien),
            NeoText.get("history.year.nemesisText", t.lost(), t.games()), null))
    }
    Overview(mias).biggestHitGame()?.let { g ->
        val e = Overview.biggestHit(g, true)
        salen.add(Hito(NeoText.get("history.year.moment"), EstadisticasBridge.retrato(e.c), NeoText.get("history.year.momentText", e.n),
            (e.c?.let { StatsText.card(it) + ", " } ?: "") + StatsText.day(g.start), Pagina.Partida(g)))
    }
    return salen
}

// ----------------------------------------------------------------------
// Piezas
// ----------------------------------------------------------------------

/** Tarjetas de altos distintos: una columna en un movil de pie, dos o tres tumbado. */
@Composable
private fun Rejilla(minimo: Dp = 300.dp, contenido: LazyStaggeredGridScope.() -> Unit) {
    LazyVerticalStaggeredGrid(
        columns = StaggeredGridCells.Adaptive(minimo),
        contentPadding = PaddingValues(14.dp, 0.dp, 14.dp, 14.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalItemSpacing = 10.dp,
        modifier = Modifier.fillMaxSize(),
        content = contenido,
    )
}

private fun LazyStaggeredGridScope.ancho(que: @Composable () -> Unit) = item(span = StaggeredGridItemSpan.FullLine) { que() }

private fun Modifier.caja(borde: Color = Neo.Borde): Modifier = fillMaxWidth().clip(RoundedCornerShape(10.dp))
    .background(Neo.Panel).border(1.dp, borde, RoundedCornerShape(10.dp))

@Composable
private fun Tarjeta(titulo: String, contenido: @Composable ColumnScope.() -> Unit) = Column(Modifier.caja().padding(14.dp)) {
    Rotulo(titulo)
    contenido()
}

@Composable
private fun Rotulo(texto: String) = Text(texto.uppercase(StatsText.locale()), color = Neo.TextoSuave,
    style = TextStyle(fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.6.sp), modifier = Modifier.padding(bottom = 8.dp))

@Composable
private fun Suave(texto: String, lineas: Int = Int.MAX_VALUE) =
    Text(texto, color = Neo.TextoSuave, style = TextStyle(fontSize = 12.sp, lineHeight = 16.sp), maxLines = lineas, overflow = TextOverflow.Ellipsis)

@Composable
private fun Normal(texto: String) = Text(texto, color = Neo.Texto, style = TextStyle(fontSize = 13.sp, lineHeight = 17.sp))

@Composable
private fun Fuerte(texto: String, talla: Int = 14) = Text(texto, color = Neo.Texto,
    style = TextStyle(fontSize = talla.sp, fontWeight = FontWeight.SemiBold), maxLines = 2, overflow = TextOverflow.Ellipsis)

/** Etiqueta a la izquierda y valor a la derecha; si lleva a algun sitio, se toca. */
@Composable
private fun DatoDe(clave: String, valor: String, ir: (() -> Unit)? = null) = Row(
    Modifier.fillMaxWidth().then(if (ir != null) Modifier.clickable(onClick = ir) else Modifier).padding(vertical = 5.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    Box(Modifier.weight(1f)) { Suave(NeoText.get(clave)) }
    Spacer(Modifier.width(10.dp))
    Text(valor + if (ir != null) "  \u203a" else "", color = Neo.Texto, textAlign = TextAlign.End,
        style = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.SemiBold))
}

@Composable
private fun FilaDeChips(que: @Composable () -> Unit) = Row(
    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(start = 14.dp, end = 14.dp, bottom = 8.dp),
    horizontalArrangement = Arrangement.spacedBy(6.dp),
) { que() }

/** Las cifras grandes: dos por fila de pie, todas en una tumbado. */
@Composable
private fun Fichas(vararg que: @Composable (Modifier) -> Unit) {
    val porFila = if (LocalPantallaEstrecha.current) 2 else 4
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        que.toList().chunked(porFila).forEach { fila ->
            Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                fila.forEach { it(Modifier.weight(1f).fillMaxHeight()) }
            }
        }
    }
}

@Composable
private fun FichaDePartidas(t: Tally, m: Modifier) = Ficha(StatsText.number(t.games().toLong()),
    NeoText.get(if (t.games() == 1) "history.tile.game" else "history.tile.games"), m)

@Composable
private fun Ficha(cifra: String, que: String, m: Modifier, tanto: Tally? = null) = Column(m.caja().padding(12.dp)) {
    // Con pocas partidas un porcentaje no dice nada: se ve apagado.
    Text(cifra, color = if (tanto != null && !tanto.enough()) Neo.TextoSuave else Neo.Texto,
        style = TextStyle(fontSize = 26.sp, fontWeight = FontWeight.Bold), maxLines = 1)
    Suave(que)
    if (tanto != null) {
        Spacer(Modifier.height(6.dp))
        BarraDeTanto(tanto, Modifier.fillMaxWidth())
    }
}

/** G, P o E, con su color. */
@Composable
private fun Resultado(g: GameLog) = Box(
    Modifier.size(24.dp).clip(RoundedCornerShape(5.dp))
        .background(if (g.won()) Neo.Valido else if (g.draw()) Neo.TextoSuave else Neo.Peligro),
    contentAlignment = Alignment.Center,
) {
    Text(NeoText.get(if (g.won()) "history.w" else if (g.draw()) "history.d" else "history.l"), color = Neo.Mesa,
        style = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.Bold), maxLines = 1)
}

@Composable
private fun Arte(b: CardBrief?, ancho: Dp, alto: Dp) = Box(
    Modifier.size(ancho, alto).clip(RoundedCornerShape(6.dp)).background(Neo.Mesa),
) {
    if (b != null) arteDeMesa(b.imageKey)?.let {
        Image(it, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
    }
}

@Composable
private fun Tanto(t: Tally) = Text(tanto(t), color = if (t.enough()) Neo.Texto else Neo.TextoSuave,
    style = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.SemiBold), maxLines = 1)

private fun tanto(t: Tally): String = if (t.games() == 0) "\u2013" else NeoText.get("history.rate", t.percent(), t.margin(), t.games())

private fun decimal(v: Double): String = if (v < 0 || v.isNaN()) "\u2013" else StatsText.decimal(v)

private fun veces(n: Int): String = NeoText.get("history.times", StatsText.number(n.toLong()))

private fun turnoDe(c: CardStats): String = if (c.timesCast == 0) "\u2013" else NeoText.get("history.turn", StatsText.decimal(c.castTurn()))

private fun nombres(cartas: List<String>): String = cartas.joinToString(" + ") { StatsText.card(it) }

internal fun barras(de: Map<String, Tally>, cuantas: Int = 6): List<Barra> = de.entries.take(cuantas).map { (nombre, t) ->
    Barra(StatsText.who(nombre), t.games(), NeoText.get("history.record", t.won(), t.games()))
}

private fun linea(partidas: List<GameLog>): Linea {
    val n = partidas.size
    val ventana = if (n < 60) maxOf(1, n / 3) else minOf(100, maxOf(20, n / 12))
    return Linea(if (n < Tally.ENOUGH) emptyList() else Overview.rolling(partidas, ventana), ventana)
}
