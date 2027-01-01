package forge.neo.android.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import forge.neo.NeoText
import forge.neo.android.engine.MatchHub
import forge.neo.android.engine.SerieBridge
import forge.neo.match.NeoFormat
import forge.neo.series.SetSeries

/**
 * LA SERIE EXPANSION A EXPANSION (decision 907).
 *
 * Vive dentro de Sellado, que es de donde sale: es un sellado que no se tira al
 * acabar.  Lo mismo que en el PC (`SeriesSetupScreen`, `SeriesScreen`,
 * `SeriesPickScreen`): una sola accion principal, la que toca ahora.
 *
 * @param inicial la serie que se abre, o null para montar una
 */
@Composable
fun SerieFlow(inicial: String?, onSalir: () -> Unit, onAviso: (String) -> Unit) {
    val volviendo = vuelveASuPartida("serie")
    var pantalla by recuerdaViva("serie.pantalla") { mutableStateOf<PantallaSerie>(PantallaSerie.Cargando) }
    var serie by recuerdaViva("serie.serie") { mutableStateOf<SerieBridge.Serie?>(null) }
    var opciones by recuerdaViva("serie.opciones") { mutableStateOf<List<SerieBridge.Opcion>>(emptyList()) }
    var nuevas by recuerdaViva("serie.nuevas") { mutableStateOf<SerieBridge.Nuevas?>(null) }
    var eleccion by recuerdaViva("serie.eleccion") { mutableStateOf<SerieBridge.Eleccion?>(null) }

    fun ver(s: SerieBridge.Serie?) {
        if (s == null) {
            onSalir()
        } else {
            serie = s
            pantalla = PantallaSerie.Marcador
        }
    }

    /** Las cartas recien salidas, si las hay; si no, el marcador. */
    fun verNuevas(n: SerieBridge.Nuevas?) {
        ver(n?.serie)
        if (n != null && n.cartas.isNotEmpty()) {
            nuevas = n
            pantalla = PantallaSerie.Nuevas
        }
    }

    /** A la lista de lo que se elige ahora: el premio, el comandante o la que se le quita al rival. */
    fun aElegir(id: String) {
        pantalla = PantallaSerie.Cargando
        SerieBridge.paraElegir(id) {
            eleccion = it
            pantalla = if (it == null) PantallaSerie.Marcador else PantallaSerie.Elegir
        }
    }

    LaunchedEffect(Unit) {
        if (volviendo) return@LaunchedEffect
        if (inicial != null) {
            SerieBridge.leer(inicial) { ver(it) }
        } else {
            SerieBridge.opciones {
                opciones = it
                pantalla = PantallaSerie.Montar
            }
        }
    }

    BackHandler(enabled = Zoom.carta == null) {
        when (pantalla) {
            PantallaSerie.Montar, PantallaSerie.Marcador -> onSalir()
            PantallaSerie.Nuevas, PantallaSerie.Elegir -> pantalla = PantallaSerie.Marcador
            // De la mesa se sale por su boton; el editor lleva su propia vuelta.
            PantallaSerie.Cargando, PantallaSerie.Editor, PantallaSerie.Mesa -> Unit
        }
    }

    val s = serie
    Box(Modifier.fillMaxSize().background(Neo.Mesa)) {
        when (pantalla) {
            PantallaSerie.Cargando -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = Neo.Acento)
            }

            PantallaSerie.Montar -> MontarSerie(opciones, onSalir) { codigo, rondas, sobres, rival, tres, commander ->
                pantalla = PantallaSerie.Cargando
                SerieBridge.crear(codigo, rondas, sobres, rival, tres, commander) { ver(it) }
            }

            PantallaSerie.Marcador -> if (s != null) MarcadorDeSerie(
                s,
                onVolver = onSalir,
                onEditar = { pantalla = PantallaSerie.Editor },
                onBorrar = { SerieBridge.borrar(s.id) { onSalir() } },
                onVerRival = {
                    pantalla = PantallaSerie.Cargando
                    SerieBridge.mazoDelRival(s.id) { verNuevas(it) }
                },
                onSeguir = {
                    when (s.paso) {
                        SetSeries.Step.OPEN -> {
                            pantalla = PantallaSerie.Cargando
                            SerieBridge.abrir(s.id) { verNuevas(it) }
                        }
                        SetSeries.Step.PLAY -> {
                            pantalla = PantallaSerie.Mesa
                            SerieBridge.jugar(s.id, onFin = { gane ->
                                MatchHub.abandonar()
                                pantalla = PantallaSerie.Cargando
                                SerieBridge.anotar(s.id, gane) { verNuevas(it) }
                            }) { fallo ->
                                if (fallo != null) {
                                    onAviso(tr("La ronda no arranc\u00f3.") + " " + fallo)
                                    pantalla = PantallaSerie.Marcador
                                }
                            }
                        }
                        SetSeries.Step.LEADER, SetSeries.Step.PRIZE, SetSeries.Step.BAN -> aElegir(s.id)
                        SetSeries.Step.NEXT -> SerieBridge.siguiente(s.id) { ver(it) }
                        SetSeries.Step.OVER -> Unit
                    }
                },
            )

            PantallaSerie.Nuevas -> nuevas?.let { n ->
                Column(Modifier.fillMaxSize()) {
                    RejillaDeCartas(n.cartas, Modifier.weight(1f).fillMaxWidth(), ancho = 104.dp,
                        encabezado = { Titulo(n.titulo) })
                    Pie { BotonGrande(NeoText.get("common.close")) { pantalla = PantallaSerie.Marcador } }
                }
            }

            PantallaSerie.Elegir -> {
                val e = eleccion
                if (e != null && s != null) ElegirDeSerie(e, s, onVolver = { pantalla = PantallaSerie.Marcador }) { i ->
                    pantalla = PantallaSerie.Cargando
                    SerieBridge.elegir(s.id, i) { n ->
                        verNuevas(n)
                        // El segundo de la primera ronda, sin volver al marcador entre medias.
                        if (i != null && n != null && n.serie.comandantes > 0) aElegir(s.id)
                    }
                }
            }

            PantallaSerie.Editor -> if (s != null) DeckEditorScreen(
                abrir = { onListo -> SerieBridge.abrirEditor(s.id, onListo) },
                clave = s.id,
                onVolver = { SerieBridge.leer(s.id) { ver(it) } },
                onGuardado = { SerieBridge.leer(s.id) { ver(it) } },
                onBorrado = { SerieBridge.leer(s.id) { ver(it) } },
                sePuedeBorrar = false,
            )

            PantallaSerie.Mesa -> TableScreen(
                mesa = MatchHub.mesa,
                arrancando = MatchHub.arrancando,
                onSalir = { MatchHub.abandonar() },
                onTocarCarta = { MatchHub.tocarCarta(it) },
                onTocarJugador = { MatchHub.tocarJugador(it) },
                onOk = { MatchHub.pulsarOk() },
                onCancelar = { MatchHub.pulsarCancelar() },
                onAbrirZona = { j, z -> MatchHub.abrirZona(j, z) },
                onCerrarZona = { MatchHub.cerrarZona() },
                onCerrarZonaDelMotor = { MatchHub.cerrarZonaDelMotor() },
                onVerZonaDelMotor = { MatchHub.verZonaDelMotor(it) },
                onFijarParadas = { mias, rival -> MatchHub.fijarParadas(mias, rival) },
                onAlternarRegistro = { MatchHub.alternarRegistro() },
                onRecordarPila = { llave, que -> MatchHub.recordarDePila(llave, que) },
                onVerRival = { MatchHub.verRival(it) },
            )
        }
    }
}

private enum class PantallaSerie { Cargando, Montar, Marcador, Nuevas, Elegir, Editor, Mesa }

// ----------------------------------------------------------------------
// Montar una
// ----------------------------------------------------------------------

@Composable
private fun MontarSerie(
    opciones: List<SerieBridge.Opcion>,
    onVolver: () -> Unit,
    onEmpezar: (String, Int, Int, SetSeries.Rival, Boolean, Boolean) -> Unit,
) {
    var elegida by remember { mutableStateOf(opciones.firstOrNull()) }
    var busqueda by remember { mutableStateOf("") }
    var rondas by remember { mutableStateOf(SetSeries.DEFAULT_LENGTH) }
    var sobres by remember { mutableStateOf(SetSeries.DEFAULT_PACKS) }
    var rival by remember { mutableStateOf(SetSeries.Rival.NORMAL) }
    var tres by remember { mutableStateOf(true) }
    var commander by remember { mutableStateOf(false) }
    val visibles = remember(busqueda) {
        opciones.filter { it.nombre.contains(busqueda, true) || it.codigo.contains(busqueda, true) || it.anyo.toString() == busqueda }
    }

    Column(Modifier.fillMaxSize()) {
        CabeceraAdaptable(
            Modifier.fillMaxWidth().background(Neo.Panel).padding(horizontal = 20.dp, vertical = 10.dp),
            inicio = {
                BotonPlano(tr("< Volver"), onPulsar = onVolver)
                Spacer(Modifier.width(16.dp))
                Text(NeoText.get("series.new"), color = Neo.Texto, style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.weight(1f))
            },
        ) {
            CampoDeTexto(busqueda, Modifier.widthIn(min = 150.dp, max = 280.dp), tr("Buscar expansi\u00f3n")) { busqueda = it }
        }
        // Las opciones van DENTRO de la rejilla: en un movil tumbado, fijas se
        // comerian media pantalla y no se verian las expansiones.
        LazyVerticalGrid(
            columns = GridCells.Adaptive(170.dp),
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(NeoText.get("series.subtitle"), color = Neo.TextoSuave, style = TextStyle(fontSize = 13.sp))
                    // Seguidas y no una por linea: en un movil tumbado, si no, no se veia ni una expansion.
                    androidx.compose.foundation.layout.FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(26.dp), verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Opciones("series.format", listOf(false, true), commander,
                            { NeoText.get(if (it) "series.format.commander" else "series.format.limited") }) { commander = it }
                        Opciones("series.length", SetSeries.LENGTHS.toList(), rondas,
                            { if (it == 0) NeoText.get("series.length.all") else it.toString() }) { rondas = it }
                        Opciones("series.packs", SetSeries.PACKS.toList(), sobres, { it.toString() }) { sobres = it }
                        Opciones("series.games", listOf(false, true), tres,
                            { NeoText.get(if (it) "series.games.3" else "series.games.1") }) { tres = it }
                        Opciones("series.rival", SetSeries.Rival.entries.toList(), rival,
                            { NeoText.get("series.rival." + it.name, it.packs(sobres)) }) { rival = it }
                    }
                    Rotulo(NeoText.get("series.first"))
                }
            }
            items(visibles, key = { it.codigo }) { x -> Casilla(x.codigo + "  \u00b7  " + x.anyo, x.nombre, x == elegida, onTocar = { elegida = x }) }
        }
        val desde = opciones.indexOf(elegida)
        val hasta = if (rondas == 0) opciones.lastIndex else minOf(opciones.size, desde + rondas) - 1
        Pie(texto = elegida?.let {
            NeoText.get("series.span", it.nombre, it.anyo, opciones[hasta].nombre, opciones[hasta].anyo, hasta - desde + 1)
        }.orEmpty()) {
            BotonGrande(NeoText.get("series.start"), habilitado = elegida != null) {
                elegida?.let { onEmpezar(it.codigo, rondas, sobres, rival, tres, commander) }
            }
        }
    }
}

@Composable
private fun <T> Opciones(clave: String, valores: List<T>, puesto: T, texto: (T) -> String, onElegir: (T) -> Unit) {
    Column {
        Rotulo(NeoText.get(clave))
        androidx.compose.foundation.layout.FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp),
        ) { valores.forEach { v -> PestanyaDeLimitado(texto(v), v == puesto) { onElegir(v) } } }
    }
}

@Composable
private fun Rotulo(texto: String) = Text(texto, color = Neo.TextoSuave, modifier = Modifier.padding(bottom = 4.dp),
    style = TextStyle(fontSize = 11.sp, fontWeight = FontWeight.Bold))

/** Una expansion: arriba lo pequenyo, debajo su nombre. */
@Composable
private fun Casilla(arriba: String, nombre: String, puesta: Boolean, onTocar: (() -> Unit)? = null,
                    modifier: Modifier = Modifier, debajo: @Composable () -> Unit = {}) {
    val forma = RoundedCornerShape(8.dp)
    Column(
        modifier.fillMaxWidth().clip(forma)
            .background(if (puesta) Neo.Acento.copy(alpha = 0.2f) else Neo.Panel.copy(alpha = 0.6f))
            // El mismo grosor siempre: marcar una no puede mover las demas.
            .border(2.dp, if (puesta) Neo.Acento else Neo.Borde, forma)
            .then(if (onTocar == null) Modifier else Modifier.clickable(onClick = onTocar))
            .padding(horizontal = 12.dp, vertical = 9.dp),
    ) {
        Text(arriba, color = Neo.TextoSuave, style = TextStyle(fontSize = 11.sp))
        Text(nombre, color = Neo.Texto, maxLines = 1, overflow = TextOverflow.Ellipsis, style = TextStyle(fontSize = 14.sp))
        debajo()
    }
}

// ----------------------------------------------------------------------
// Una en marcha
// ----------------------------------------------------------------------

@Composable
private fun MarcadorDeSerie(s: SerieBridge.Serie, onVolver: () -> Unit, onEditar: () -> Unit, onBorrar: () -> Unit,
                            onVerRival: () -> Unit, onSeguir: () -> Unit) {
    var borrando by remember { mutableStateOf(false) }
    val acabada = s.paso == SetSeries.Step.OVER
    val faltaMazo = s.paso == SetSeries.Step.PLAY && !s.puedeJugar
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            CabeceraAdaptable(
                Modifier.fillMaxWidth().background(Neo.Panel).padding(horizontal = 20.dp, vertical = 10.dp),
                inicio = {
                    BotonPlano(tr("< Volver"), onPulsar = onVolver)
                    Spacer(Modifier.width(16.dp))
                    Column(Modifier.weight(1f)) {
                        Text(s.nombre + if (s.commander) "  \u00b7  " + NeoFormat.COMMANDER.label else "",
                            color = Neo.Texto, style = MaterialTheme.typography.titleLarge)
                        Text(
                            if (acabada) NeoText.get("series.record", s.ganadas, s.perdidas)
                            else NeoText.get("series.round", s.ronda, s.total, s.expansion + " (" + s.anyo + ")"),
                            color = Neo.TextoSuave, style = TextStyle(fontSize = 12.sp),
                        )
                    }
                },
            ) {
                if (s.rivalConMazo) {
                    BotonPlano(NeoText.get("series.rival.deck"), onPulsar = onVerRival)
                    Spacer(Modifier.width(8.dp))
                }
                BotonPlano(tr("Borrar"), onPulsar = { borrando = true })
            }
            LazyVerticalGrid(
                columns = GridCells.Adaptive(170.dp),
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Column(Modifier.fillMaxWidth().padding(bottom = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            if (acabada) NeoText.get(when {
                                s.ganadas > s.perdidas -> "series.over.won"
                                s.ganadas < s.perdidas -> "series.over.lost"
                                else -> "series.over.tie"
                            }) else NeoText.get("series.step." + s.paso.name, s.sobres, s.expansion, SetSeries.BAN_AFTER),
                            color = Neo.Texto, textAlign = TextAlign.Center, style = TextStyle(fontSize = 17.sp),
                        )
                        Text(NeoText.get("series.collection", s.coleccion, s.enMazo), color = Neo.TextoSuave,
                            textAlign = TextAlign.Center, style = TextStyle(fontSize = 13.sp), modifier = Modifier.padding(top = 4.dp))
                        if (faltaMazo) Text(NeoText.get(if (s.commander) "series.buildFirst.commander" else "series.buildFirst"), color = Neo.Aviso,
                            textAlign = TextAlign.Center, style = TextStyle(fontSize = 13.sp), modifier = Modifier.padding(top = 4.dp))
                    }
                }
                items(s.rondas.size) { i ->
                    val r = s.rondas[i]
                    Casilla((i + 1).toString() + "  \u00b7  " + r.codigo, r.nombre, i + 1 == s.ronda && !acabada,
                        modifier = Modifier.alpha(if (i + 1 > s.ronda) 0.55f else 1f)) {
                        Text(
                            when {
                                r.resultado == 0 -> " "
                                r.resultado < 0 -> NeoText.get("series.lost")
                                r.premio.isEmpty() -> NeoText.get("series.won")
                                else -> NeoText.get("series.won") + "  \u00b7  " + r.premio
                            },
                            color = if (r.resultado > 0) Neo.Valido else Neo.Peligro, maxLines = 1, overflow = TextOverflow.Ellipsis,
                            style = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.Bold),
                        )
                    }
                }
            }
            if (!acabada) Pie {
                if (s.coleccion > 0) {
                    // Sin mazo, montarlo es lo primero: entonces este es el grande.
                    if (faltaMazo) BotonGrande(NeoText.get("draft.editDeck"), onPulsar = onEditar)
                    else BotonPlano(NeoText.get("draft.editDeck"), onPulsar = onEditar)
                    Spacer(Modifier.width(10.dp))
                }
                if (!faltaMazo) BotonGrande(NeoText.get("series.do." + s.paso.name, s.sobres), onPulsar = onSeguir)
            }
        }
        if (borrando) Confirmacion(
            titulo = NeoText.get("series.delete"),
            detalle = NeoText.get("series.delete.ask", s.nombre),
            aceptar = tr("Borrar"),
            onAceptar = { borrando = false; onBorrar() },
            onCancelar = { borrando = false },
        )
    }
}

/** Una carta de la lista: tocar elige, y el boton de abajo confirma. */
@Composable
private fun ElegirDeSerie(e: SerieBridge.Eleccion, s: SerieBridge.Serie, onVolver: () -> Unit, onElegir: (Int?) -> Unit) {
    var elegida by remember(e) { mutableStateOf<Int?>(null) }
    var busqueda by remember(e) { mutableStateOf("") }
    val visibles = remember(e, busqueda) { e.cartas.indices.filter { e.cartas[it].nombre.contains(busqueda, true) } }
    val tipo = e.que.clave
    val nota = if (s.comandantes > 1) "noteTwo" else "note"
    // Lo que se puede hacer sin elegir ninguna; el premio, siempre se elige.
    val sinElegir = when (e.que) {
        SerieBridge.Que.QUITAR -> "series.ban.skip"
        SerieBridge.Que.COMANDANTE -> "series.leader.random"
        SerieBridge.Que.PREMIO -> null
    }
    Column(Modifier.fillMaxSize()) {
        CabeceraAdaptable(
            Modifier.fillMaxWidth().background(Neo.Panel).padding(horizontal = 20.dp, vertical = 10.dp),
            inicio = {
                BotonPlano(tr("< Volver"), onPulsar = onVolver)
                Spacer(Modifier.width(16.dp))
                Column(Modifier.weight(1f)) {
                    Text(NeoText.get("series.$tipo.title", s.expansion), color = Neo.Texto, style = MaterialTheme.typography.titleMedium)
                    Text(NeoText.get("series.$tipo.$nota", SetSeries.BAN_AFTER), color = Neo.TextoSuave, style = TextStyle(fontSize = 12.sp))
                }
            },
        ) { CampoDeTexto(busqueda, Modifier.widthIn(min = 150.dp, max = 280.dp), NeoText.get("series.search")) { busqueda = it } }
        RejillaDeCartas(remember(visibles) { visibles.map { e.cartas[it] } }, Modifier.weight(1f).fillMaxWidth(), ancho = 112.dp,
            resaltada = { visibles[it] == elegida }, onTocar = { elegida = visibles[it] })
        Pie(texto = elegida?.let { e.cartas[it].nombre }.orEmpty()) {
            if (sinElegir != null) {
                BotonPlano(NeoText.get(sinElegir), onPulsar = { onElegir(null) })
                Spacer(Modifier.width(10.dp))
            }
            BotonGrande(NeoText.get("series.$tipo.take"), habilitado = elegida != null) { onElegir(elegida) }
        }
    }
}

@Composable
private fun Titulo(texto: String) = Text(texto, color = Neo.Texto, style = MaterialTheme.typography.titleMedium)

/** La barra de abajo: lo que has elegido y la accion, a la derecha. */
@Composable
private fun Pie(texto: String = "", botones: @Composable () -> Unit) {
    CabeceraAdaptable(
        Modifier.fillMaxWidth().background(Neo.Panel).padding(horizontal = 20.dp, vertical = 10.dp),
        inicio = {
            Text(texto, color = Neo.Valido, maxLines = 2, overflow = TextOverflow.Ellipsis,
                style = TextStyle(fontSize = 13.sp), modifier = Modifier.weight(1f))
        },
    ) { botones() }
}

/** La fila de una serie en la lista de sellados. */
@Composable
internal fun FilaDeSerie(s: SerieBridge.Serie, onAbrir: () -> Unit) {
    val forma = RoundedCornerShape(10.dp)
    Row(
        Modifier.fillMaxWidth().clip(forma).background(Neo.Panel.copy(alpha = 0.6f))
            .border(1.dp, Neo.Acento.copy(alpha = 0.5f), forma).clickable(onClick = onAbrir).padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(s.nombre, color = Neo.Texto, style = MaterialTheme.typography.titleMedium)
            Text(
                (if (s.paso == SetSeries.Step.OVER) "" else NeoText.get("series.round", s.ronda, s.total, s.expansion) + "  \u00b7  ") +
                    NeoText.get("series.record", s.ganadas, s.perdidas),
                color = Neo.TextoSuave, maxLines = 1, overflow = TextOverflow.Ellipsis, style = TextStyle(fontSize = 12.sp),
            )
        }
    }
}
