package forge.neo.android.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import forge.neo.NeoText
import forge.neo.android.engine.AscentBridge
import forge.neo.android.engine.LigaBridge
import forge.neo.android.engine.LigaBridge.Pantalla
import forge.neo.android.engine.MatchHub
import forge.neo.league.LeagueText
import kotlinx.coroutines.delay

/**
 * LA LIGA (decision 909).  Este fichero reparte, y tiene la portada y empezar una;
 * la jornada, los sobres, la fabrica y el final estan en [LigaPantallas].
 */
@Composable
fun LigaFlow(onSalir: () -> Unit) {
    val volviendo = vuelveASuPartida("liga")
    LaunchedEffect(Unit) {
        if (!volviendo) LigaBridge.entrar(RetomarModo.tomar())
    }
    val pantalla = LigaBridge.pantalla
    Apunta({
        when (pantalla) {
            Pantalla.CARGANDO, Pantalla.INICIO, Pantalla.NUEVA -> null
            else -> LigaBridge.foto?.id
        }
    }) { RetomarModo.dentro = it }

    var pregunta by remember { mutableStateOf<PreguntaDeConquista?>(null) }
    // Una expansion elegida en la lista a pantalla completa: Atras la cierra a ella.
    val volver: () -> Unit = {
        when (pantalla) {
            Pantalla.CARGANDO, Pantalla.INICIO -> onSalir()
            Pantalla.NUEVA, Pantalla.LIGA -> LigaBridge.inicio()
            Pantalla.SOBRES, Pantalla.FABRICA, Pantalla.TEMPORADA -> LigaBridge.volverALaLiga()
            Pantalla.EDITOR, Pantalla.MESA -> {}
        }
    }

    // Siempre puesto: sin el, Atras en la mesa cerraria la app.
    BackHandler(enabled = Zoom.carta == null) {
        when {
            LigaBridge.cuadro != null -> LigaBridge.cuadro = null
            pregunta != null -> pregunta = null
            LigaBridge.abierto != null -> LigaBridge.cerrarSobres()
            LigaBridge.queSale != null -> LigaBridge.queSale = null
            LigaBridge.mazoAjeno != null -> LigaBridge.mazoAjeno = null
            LigaBridge.rival != null -> LigaBridge.rival = null
            LigaBridge.mazos != null -> LigaBridge.mazos = null
            LigaBridge.ocupado && pantalla != Pantalla.CARGANDO -> {}
            else -> volver()
        }
    }

    Box(Modifier.fillMaxSize().background(Neo.Mesa)) {
        when (pantalla) {
            Pantalla.CARGANDO -> Column(Modifier.fillMaxSize()) {
                CabeceraDeModo(NeoText.get("menu.league"), onVolver = onSalir, compacta = true)
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = Neo.Acento)
                }
            }
            Pantalla.INICIO -> LigaInicio(volver) { pregunta = it }
            Pantalla.NUEVA -> LigaNueva(volver)
            Pantalla.LIGA -> LigaBridge.foto?.let { LigaJornada(it, volver) }
            Pantalla.SOBRES -> LigaBridge.foto?.let { LigaSobres(it, volver) }
            Pantalla.FABRICA -> LigaFabrica(volver) { pregunta = it }
            Pantalla.TEMPORADA -> LigaBridge.temporada?.let { LigaTemporada(it, volver) }
            Pantalla.EDITOR -> DeckEditorScreen(
                abrir = { LigaBridge.abrirEditor(it) },
                clave = LigaBridge.editando,
                onVolver = { LigaBridge.salirDelEditor(null) },
                onGuardado = { LigaBridge.salirDelEditor(it) },
                onBorrado = { LigaBridge.salirDelEditor(null) },
            )
            Pantalla.MESA -> TableScreen(
                mesa = MatchHub.mesa,
                arrancando = MatchHub.arrancando,
                onSalir = { LigaBridge.salirDeLaMesa() },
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

        if (pantalla != Pantalla.MESA && pantalla != Pantalla.CARGANDO && pantalla != Pantalla.EDITOR) {
            LigaTrabajando()
            LigaBridge.rival?.let { LigaRival(it) }
            LigaBridge.mazos?.let { LigaMazos(it) { p -> pregunta = p } }
            LigaBridge.mazoAjeno?.let { (titulo, cartas) ->
                Column(Modifier.fillMaxSize().background(Neo.Mesa).clickable(enabled = true, onClick = {})) {
                    CabeceraDeModo(titulo, onVolver = { LigaBridge.mazoAjeno = null }, compacta = true)
                    RejillaDeCartas(remember(cartas) { cartas.map { it.first } }, Modifier.weight(1f).fillMaxWidth(), relleno = PaddingValues(12.dp),
                        rotulo = { i -> cartas[i].second.let { if (it > 1) "\u00d7$it" else "" } })
                }
            }
            LigaBridge.queSale?.let { QueSale(it, onVolver = { LigaBridge.queSale = null }, onColector = {}) }
            LigaBridge.abierto?.let { a -> SobreAbierto(a.sobres, onCerrar = { LigaBridge.cerrarSobres() }, resumen = a.resumen) }
        }
        pregunta?.let { p ->
            Confirmacion(
                titulo = p.titulo, detalle = p.detalle, aceptar = p.aceptar,
                onAceptar = { pregunta = null; p.si() },
                onCancelar = { pregunta = null },
            )
        }
        if (pantalla != Pantalla.MESA) LigaBridge.cuadro?.let { LigaCuadro(it) }
    }
}

/** Una raya arriba si lo que se ha pedido tarda (montar el mazo de un rival). */
@Composable
internal fun LigaTrabajando(ocupado: Boolean = LigaBridge.ocupado) {
    var tarda by remember { mutableStateOf(false) }
    LaunchedEffect(ocupado) {
        tarda = false
        if (ocupado) {
            delay(350)
            tarda = true
        }
    }
    if (tarda) LinearProgressIndicator(Modifier.fillMaxWidth(), color = Mana.Oro, trackColor = Color.Transparent)
}

// ----------------------------------------------------------------------
// Piezas de todo el modo
// ----------------------------------------------------------------------

/** Los dibujos de linea del escritorio (`LeaguePage`), en su cuadro de 12x12. */
internal object IconosDeLiga {
    private fun leer(d: String) = PathParser().parsePathString(d).toPath()
    val MONEDA = leer("M6 0 A6 6 0 1 1 5.99 0 Z M6 3 A3 3 0 1 1 5.99 3 Z")
    val SOBRE = leer("M2 1.5 L10 1.5 L10 12 L2 12 Z M2 3.6 L10 3.6 M2 9.9 L10 9.9")
    val POLVO = leer("M6 0 L7.5 4.5 L12 6 L7.5 7.5 L6 12 L4.5 7.5 L0 6 L4.5 4.5 Z")
    val COLOR_POLVO = Color(0xFF6CC4E8)
}

/** El emblema de una liga: el mismo dibujo que en el PC (`assets/liga`, `tools/dibujos-android.py`). */
@Composable
internal fun EmblemaDeLiga(division: Int, lado: Dp) {
    val contexto = androidx.compose.ui.platform.LocalContext.current
    val dibujo = remember(division) {
        runCatching {
            contexto.assets.open("liga/$division.webp").use { android.graphics.BitmapFactory.decodeStream(it) }.asImageBitmap()
        }.getOrNull()
    }
    if (dibujo == null) Spacer(Modifier.size(lado)) else Image(dibujo, LeagueText.division(division), Modifier.size(lado))
}

/** Lo que llevas.  Que es cada cosa sale al tocarla. */
@Composable
internal fun MonederoDeLiga(m: LigaBridge.Monedero) {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        Moneda(IconosDeLiga.SOBRE, Neo.Texto, m.sobres, "league.packs.tip")
        Moneda(IconosDeLiga.MONEDA, Mana.Oro, m.creditos, "league.credits.tip")
        Moneda(IconosDeLiga.POLVO, IconosDeLiga.COLOR_POLVO, m.polvo, "league.dust.tip")
    }
}

@Composable
private fun Moneda(dibujo: androidx.compose.ui.graphics.Path, color: Color, cuanto: Int, que: String) {
    Row(
        Modifier.clip(RoundedCornerShape(20.dp)).background(Color(0x8C0B0E13)).border(1.dp, Neo.Borde, RoundedCornerShape(20.dp))
            .clickable { LigaBridge.cuadro = LigaBridge.Cuadro(NeoText.get("menu.league"), NeoText.get(que), "", emptyList()) }
            .padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icono(dibujo, color, 14.dp)
        Spacer(Modifier.width(6.dp))
        Text(miles(cuanto), color = color, maxLines = 1, softWrap = false,
            style = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.Bold))
    }
}

/** Un panel con su titulo. */
@Composable
internal fun PanelDeLiga(titulo: String?, modifier: Modifier = Modifier, color: Color = Neo.Aviso, contenido: @Composable () -> Unit) {
    val forma = RoundedCornerShape(12.dp)
    Column(modifier.fillMaxWidth().clip(forma).background(Neo.Panel).border(1.dp, Neo.Borde, forma).padding(12.dp)) {
        if (titulo != null) {
            Text(titulo, color = color, style = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.Bold))
            Spacer(Modifier.height(8.dp))
        }
        contenido()
    }
}

// ----------------------------------------------------------------------
// La portada: que es, en que se diferencia de la Quest, y tus ligas
// ----------------------------------------------------------------------

@Composable
private fun LigaInicio(onVolver: () -> Unit, preguntar: (PreguntaDeConquista) -> Unit) {
    val estrecha = LocalPantallaEstrecha.current
    val libre = !LigaBridge.ocupado
    var aRenombrar by remember { mutableStateOf<LigaBridge.Guardada?>(null) }
    Box(Modifier.fillMaxSize()) {
    Column(Modifier.fillMaxSize()) {
        CabeceraDeModo(NeoText.get("menu.league"), NeoText.get("league.subtitle"), onVolver = onVolver, compacta = true) {
            BotonGrande(NeoText.get("league.new"), libre) { LigaBridge.pantalla = Pantalla.NUEVA }
        }
        Column(
            Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (LigaBridge.guardadas.isNotEmpty()) {
                PanelDeLiga(NeoText.get("league.yours"), Modifier.widthIn(max = 980.dp)) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        for (g in LigaBridge.guardadas) Guardada(g, libre, { aRenombrar = g }) {
                            preguntar(PreguntaDeConquista(g.titulo,
                                NeoText.get("league.delete.ask", g.etiqueta), NeoText.get("league.delete")) { LigaBridge.borrar(g.id) })
                        }
                    }
                }
            }
            // La escalera entera, de abajo arriba: de que va se ve antes de leerlo.
            FilaQueSalta {
                for (d in 0 until 6) {
                    Column(Modifier.width(if (estrecha) 118.dp else 104.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        EmblemaDeLiga(d, 62.dp)
                        Text(LeagueText.division(d), color = Neo.TextoSuave, maxLines = 1, style = TextStyle(fontSize = 12.sp))
                    }
                }
            }
            if (estrecha) {
                Explica("league.what")
                Explica("league.quest")
            } else {
                Row(Modifier.widthIn(max = 980.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Box(Modifier.weight(1f)) { Explica("league.what") }
                    Box(Modifier.weight(1f)) { Explica("league.quest") }
                }
            }
        }
    }
    // Lo ultimo: se pinta encima.
    aRenombrar?.let { g ->
        DialogoDeNombre(
            titulo = NeoText.get("deck.rename"),
            inicial = g.titulo,
            marcador = g.titulo,
            onCerrar = { aRenombrar = null },
            onAceptar = { nuevo, _ ->
                aRenombrar = null
                if (nuevo.trim() != g.titulo) LigaBridge.renombrar(g.id, nuevo)
            },
        )
    }
    }
}

@Composable
internal fun Explica(clave: String, renglones: Int = 4, titulo: String = NeoText.get("$clave.title")) = PanelDeLiga(titulo) {
    Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
        for (i in 1..renglones) Text(NeoText.get("$clave.$i"), color = Neo.Texto, style = TextStyle(fontSize = 13.sp, lineHeight = 18.sp))
    }
}

@Composable
private fun Guardada(g: LigaBridge.Guardada, libre: Boolean, onRenombrar: () -> Unit, onBorrar: () -> Unit) {
    val estrecha = LocalPantallaEstrecha.current
    val forma = RoundedCornerShape(10.dp)
    val botones: @Composable () -> Unit = {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            BotonPlano(NeoText.get("league.delete"), libre, onPulsar = onBorrar)
            BotonPlano(NeoText.get("deck.rename"), libre, onPulsar = onRenombrar)
            BotonGrande(NeoText.get("league.continue"), libre) { LigaBridge.abrir(g.id) }
        }
    }
    Column(Modifier.fillMaxWidth().clip(forma).background(Neo.Mesa).border(1.dp, Neo.Borde, forma)
        .clickable(enabled = libre) { LigaBridge.abrir(g.id) }.padding(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            EmblemaDeLiga(g.division, 46.dp)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(g.titulo + "  \u00b7  " + LeagueText.division(g.division), color = Neo.Texto,
                    maxLines = 1, overflow = TextOverflow.Ellipsis, style = TextStyle(fontSize = 15.sp, fontWeight = FontWeight.Bold))
                Text(g.detalle, color = Neo.TextoSuave, style = TextStyle(fontSize = 12.sp))
            }
            if (!estrecha) botones()
        }
        if (estrecha) Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.End) { botones() }
    }
}

// ----------------------------------------------------------------------
// Empezar una
// ----------------------------------------------------------------------

@Composable
private fun LigaNueva(onVolver: () -> Unit) {
    var commander by rememberSaveable { mutableStateOf(false) }
    var aTres by rememberSaveable { mutableStateOf(false) }
    var tipo by rememberSaveable { mutableIntStateOf(0) }
    var desde by rememberSaveable { mutableStateOf<String?>(null) }
    var hasta by rememberSaveable { mutableStateOf<String?>(null) }
    var varias by rememberSaveable { mutableStateOf<List<String>>(emptyList()) }
    var expansiones by remember { mutableStateOf<List<AscentBridge.Expansion>>(emptyList()) }
    var hueco by remember { mutableStateOf<String?>(null) }
    var cuantas by remember { mutableStateOf<Pair<String, Boolean>?>(null) }
    var comandante by remember { mutableStateOf<LigaBridge.Carta?>(null) }
    var eligiendo by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { AscentBridge.expansiones { expansiones = it } }

    // Se cuenta al elegir y no con cada marca de la lista: por eso `hueco` cerrado.
    val spec = when (tipo) {
        1 -> if (desde != null && hasta != null) "range:$desde:$hasta" else ""
        2 -> "set:" + varias.joinToString(",")
        else -> ""
    }
    LaunchedEffect(spec, commander, hueco == null) {
        if (hueco != null) return@LaunchedEffect
        cuantas = null
        val yo = spec to commander
        LigaBridge.describir(spec, commander) { t, mal ->
            if (yo == spec to commander) cuantas = t to mal
        }
    }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            CabeceraDeModo(NeoText.get("league.setup.title"), NeoText.get("league.setup.subtitle"), onVolver = onVolver, compacta = true)
            Column(
                Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 14.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                FilaQueSalta {
                    Column(Modifier.padding(end = 20.dp)) {
                        Titulillo("league.setup.format")
                        Opciones(listOf(NeoText.get("league.kind.standard"), NeoText.get("league.kind.commander")), if (commander) 1 else 0) {
                            commander = it == 1
                            comandante = null
                        }
                    }
                    Column {
                        Titulillo("league.setup.games")
                        Opciones(listOf(NeoText.get("series.games.1"), NeoText.get("series.games.3")), if (aTres) 1 else 0) { aTres = it == 1 }
                    }
                }
                SeccionPozo(
                    tipo = tipo,
                    onTipo = {
                        tipo = it
                        comandante = null
                        if (it == 1 && desde == null && expansiones.isNotEmpty()) {
                            desde = expansiones.first().codigo
                            hasta = expansiones.last().codigo
                        }
                    },
                    desde = expansiones.firstOrNull { it.codigo == desde }?.nombre,
                    hasta = expansiones.firstOrNull { it.codigo == hasta }?.nombre,
                    varias = expansiones.filter { it.codigo in varias }.map { it.codigo to it.nombre },
                    onQuitar = { varias = varias - it; comandante = null },
                    onElegir = { hueco = it },
                    onVariasAlAzar = { n ->
                        AscentBridge.expansionesAlAzar(n) { if (it.isNotEmpty()) { varias = it; comandante = null } }
                    },
                    info = null,
                    commander = commander,
                    problema = cuantas?.takeIf { it.second }?.first,
                    titulo = NeoText.get("league.setup.sets"),
                    texto = NeoText.get("league.setup.sets.note") + (cuantas?.takeIf { !it.second }?.let { "  " + it.first } ?: ""),
                )
                // Con "Todas" la seccion no trae su linea de debajo.
                if (tipo == 0) Text(NeoText.get("league.setup.sets.note") + (cuantas?.let { "  " + it.first } ?: ""),
                    color = Neo.TextoSuave, style = TextStyle(fontSize = 12.sp))
                if (commander) Row(verticalAlignment = Alignment.CenterVertically) {
                    comandante?.let {
                        CartaTocable(it.brief, Modifier.width(92.dp)) { eligiendo = true }
                        Spacer(Modifier.width(12.dp))
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(NeoText.get("league.setup.commander"), color = Neo.Texto,
                            style = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.Medium))
                        Text(NeoText.get("league.setup.commander.note"), color = Neo.TextoSuave, style = TextStyle(fontSize = 12.sp))
                        BotonPlano(NeoText.get("league.setup.search"), cuantas?.second == false, resaltado = comandante == null) { eligiendo = true }
                    }
                }
                Spacer(Modifier.height(4.dp))
            }
            PieDeConquista(secundario = {
                if (commander) Text(
                    comandante?.let { NeoText.get("league.setup.chosen", it.brief.nombre) } ?: NeoText.get("league.setup.needCommander"),
                    color = Neo.TextoSuave, style = TextStyle(fontSize = 13.sp), modifier = Modifier.padding(vertical = 8.dp))
            }) {
                BotonGrande(NeoText.get("league.setup.start"),
                    !LigaBridge.ocupado && cuantas?.second == false && (!commander || comandante != null)) {
                    LigaBridge.crear(spec, aTres, if (commander) comandante?.c else null)
                }
            }
        }
        if (eligiendo) ElegirComandante(spec, comandante, onCerrar = { eligiendo = false }) {
            comandante = it
            eligiendo = false
        }
        if (hueco != null) ElegirExpansion(
            expansiones = expansiones,
            onElegir = {
                if (hueco == "desde") desde = it else hasta = it
                comandante = null
                hueco = null
            },
            marcadas = if (hueco == "una") varias else null,
            onMarcar = { varias = it; comandante = null },
            onCerrar = { hueco = null },
        )
    }
}

@Composable
internal fun Titulillo(clave: String) {
    Text(NeoText.get(clave), color = Neo.Texto, style = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.Medium))
    Spacer(Modifier.height(8.dp))
}

/** A pantalla completa: son miles, y dentro de la otra pantalla no cabian ni dos filas. */
@Composable
private fun ElegirComandante(spec: String, elegido: LigaBridge.Carta?, onCerrar: () -> Unit, onElegir: (LigaBridge.Carta) -> Unit) {
    BackHandler(enabled = Zoom.carta == null, onBack = onCerrar)
    var texto by rememberSaveable { mutableStateOf("") }
    var cuantos by remember(texto) { mutableIntStateOf(POR_TANDA) }
    var lista by remember { mutableStateOf<List<LigaBridge.Carta>?>(null) }
    var total by remember { mutableIntStateOf(0) }
    val estado = androidx.compose.foundation.lazy.grid.rememberLazyGridState()
    LaunchedEffect(texto, cuantos) {
        if (texto.isNotEmpty()) delay(250)
        val yo = texto to cuantos
        LigaBridge.comandantes(spec, texto, cuantos) { l, n ->
            if (yo == texto to cuantos) {
                lista = l
                total = n
            }
        }
    }
    LaunchedEffect(texto) { estado.scrollToItem(0) }
    val cartas = lista.orEmpty()
    MasAlLlegar(estado, cartas.size, total) { cuantos = cartas.size + POR_TANDA }
    Column(Modifier.fillMaxSize().background(Neo.Mesa).clickable(enabled = true, onClick = {})) {
        CabeceraDeModo(NeoText.get("league.setup.commander"), if (total > 0) miles(total) else "", onVolver = onCerrar, compacta = true) {
            CampoDeTexto(texto, Modifier.width(260.dp), marcador = NeoText.get("league.setup.search")) { texto = it }
        }
        if (lista == null) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = Neo.Acento) }
        } else {
            RejillaDeCartas(
                remember(lista) { cartas.map { it.brief } }, Modifier.weight(1f).fillMaxWidth(), relleno = PaddingValues(12.dp), estado = estado,
                resaltada = { cartas.getOrNull(it)?.c === elegido?.c && elegido != null },
                rotulo = { cartas.getOrNull(it)?.brief?.nombre.orEmpty() },
                onTocar = { i -> cartas.getOrNull(i)?.let(onElegir) },
            )
        }
    }
}

/** Cuantas cartas se retratan de cada vez. */
internal const val POR_TANDA = 90

/** Al acercarse al final de lo retratado, otra tanda: la lista se desplaza entera sin tocar nada. */
@Composable
internal fun MasAlLlegar(estado: androidx.compose.foundation.lazy.grid.LazyGridState, van: Int, total: Int, onMas: () -> Unit) {
    val cerca by remember(van) {
        androidx.compose.runtime.derivedStateOf { (estado.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0) >= van - 24 }
    }
    LaunchedEffect(cerca, van, total) { if (cerca && van in 1 until total) onMas() }
}
