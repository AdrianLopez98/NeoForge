package forge.neo.android.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import forge.neo.NeoText
import forge.neo.android.engine.AscentBridge
import forge.neo.android.engine.LuteBridge
import forge.neo.android.engine.LuteBridge.Pantalla
import forge.neo.android.engine.MatchHub
import forge.neo.ascent.AscentPool
import forge.neo.lute.LuteColorPlan
import forge.neo.lute.LuteSeries
import forge.neo.lute.LuteSetup
import forge.neo.lute.LuteText

/**
 * L.U.T.E. (decision 960).  Este fichero reparte, y tiene la portada y crear un torneo;
 * la sala y elegir cartas estan en [LuteSala].  Las piezas son las de la Liga: un modo nuevo
 * no trae aspecto propio.
 */
@Composable
fun LuteFlow(onSalir: () -> Unit) {
    val volviendo = vuelveASuPartida("lute")
    LaunchedEffect(Unit) {
        if (!volviendo) LuteBridge.entrar(RetomarModo.tomar())
    }
    val pantalla = LuteBridge.pantalla
    Apunta({
        when (pantalla) {
            Pantalla.CARGANDO, Pantalla.INICIO, Pantalla.NUEVO -> null
            else -> LuteBridge.foto?.id
        }
    }) { RetomarModo.dentro = it }

    var pregunta by remember { mutableStateOf<PreguntaDeConquista?>(null) }
    val volver: () -> Unit = {
        when (pantalla) {
            Pantalla.CARGANDO, Pantalla.INICIO -> onSalir()
            Pantalla.NUEVO, Pantalla.SALA -> LuteBridge.inicio()
            Pantalla.ELEGIR -> LuteBridge.volverALaSala()
            Pantalla.EDITOR, Pantalla.MESA -> {}
        }
    }

    // Siempre puesto: sin el, Atras en la mesa cerraria la app.
    BackHandler(enabled = Zoom.carta == null) {
        when {
            LuteBridge.cuadro != null -> cerrarCuadro()
            pregunta != null -> pregunta = null
            LuteBridge.abierto != null -> LuteBridge.cerrarSobre()
            LuteBridge.mazoAjeno != null -> LuteBridge.mazoAjeno = null
            LuteBridge.ocupado && pantalla != Pantalla.CARGANDO -> {}
            else -> volver()
        }
    }

    Box(Modifier.fillMaxSize().background(Neo.Mesa)) {
        when (pantalla) {
            Pantalla.CARGANDO -> Column(Modifier.fillMaxSize()) {
                CabeceraDeModo(NeoText.get("menu.lute"), onVolver = onSalir, compacta = true)
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = Neo.Acento)
                }
            }
            Pantalla.INICIO -> LuteInicio(volver) { pregunta = it }
            Pantalla.NUEVO -> LuteBridge.plan?.let { LuteNuevo(it, volver) }
            Pantalla.SALA -> LuteBridge.foto?.let { f -> LuteSala(f, volver) { pregunta = it } }
            Pantalla.ELEGIR -> LuteBridge.eleccion?.let { LuteElegir(it, volver) }
            Pantalla.EDITOR -> DeckEditorScreen(
                abrir = { LuteBridge.abrirEditor(it) },
                clave = LuteBridge.foto?.id,
                onVolver = { LuteBridge.volverALaSala() },
                onGuardado = { LuteBridge.volverALaSala() },
                onBorrado = { LuteBridge.volverALaSala() },
            )
            Pantalla.MESA -> TableScreen(
                mesa = MatchHub.mesa,
                arrancando = MatchHub.arrancando,
                onSalir = { LuteBridge.salirDeLaMesa() },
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
            LigaTrabajando(LuteBridge.ocupado)
            LuteBridge.mazoAjeno?.let { (titulo, cartas) ->
                Column(Modifier.fillMaxSize().background(Neo.Mesa).clickable(enabled = true, onClick = {})) {
                    CabeceraDeModo(titulo, onVolver = { LuteBridge.mazoAjeno = null }, compacta = true)
                    RejillaDeCartas(remember(cartas) { cartas.map { it.first } }, Modifier.weight(1f).fillMaxWidth(), relleno = PaddingValues(12.dp),
                        rotulo = { i -> cartas[i].second.let { if (it > 1) "\u00d7$it" else "" } })
                }
            }
            LuteBridge.abierto?.let { a ->
                SobreAbierto(a, onCerrar = { LuteBridge.cerrarSobre() }, resumen = NeoText.get("league.decks.count", a.cartas.size))
            }
        }
        pregunta?.let { p ->
            Confirmacion(
                titulo = p.titulo, detalle = p.detalle, aceptar = p.aceptar,
                onAceptar = { pregunta = null; p.si() },
                onCancelar = { pregunta = null },
            )
        }
        if (pantalla != Pantalla.MESA) LuteBridge.cuadro?.let { LuteCuadro(it) }
    }
}

internal fun cerrarCuadro() {
    val c = LuteBridge.cuadro
    LuteBridge.cuadro = null
    c?.luego?.invoke()
}

// ----------------------------------------------------------------------
// La portada: tus torneos, como se juega y de quien es la idea
// ----------------------------------------------------------------------

@Composable
private fun LuteInicio(onVolver: () -> Unit, preguntar: (PreguntaDeConquista) -> Unit) {
    val libre = !LuteBridge.ocupado
    var aRenombrar by remember { mutableStateOf<LuteBridge.Guardado?>(null) }
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            CabeceraDeModo(NeoText.get("menu.lute"), NeoText.get("lute.subtitle"), onVolver = onVolver, compacta = true) {
                BotonGrande(NeoText.get("lute.new"), libre) { LuteBridge.nuevo() }
            }
            Column(
                Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                if (LuteBridge.guardados.isNotEmpty()) {
                    PanelDeLiga(NeoText.get("lute.yours"), Modifier.widthIn(max = 980.dp)) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            for (g in LuteBridge.guardados) Guardado(g, libre, { aRenombrar = g }) {
                                preguntar(PreguntaDeConquista(g.nombre, NeoText.get("lute.delete.ask", g.nombre),
                                    NeoText.get("league.delete")) { LuteBridge.borrar(g.id) })
                            }
                        }
                    }
                }
                val que: @Composable () -> Unit = { Explica("lute.what", 4, NeoText.get("league.what.title")) }
                val distinto: @Composable () -> Unit = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Explica("lute.sealed", 3)
                        Text(NeoText.get("lute.credit"), color = Neo.TextoSuave, style = TextStyle(fontSize = 12.sp))
                    }
                }
                if (LocalPantallaEstrecha.current) {
                    que()
                    distinto()
                } else {
                    Row(Modifier.widthIn(max = 980.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Box(Modifier.weight(1f)) { que() }
                        Box(Modifier.weight(1f)) { distinto() }
                    }
                }
            }
        }
        aRenombrar?.let { g ->
            DialogoDeNombre(
                titulo = NeoText.get("deck.rename"), inicial = g.nombre, marcador = g.nombre,
                onCerrar = { aRenombrar = null },
                onAceptar = { nuevo, _ ->
                    aRenombrar = null
                    if (nuevo.trim() != g.nombre) LuteBridge.renombrar(g.id, nuevo)
                },
            )
        }
    }
}

@Composable
private fun Guardado(g: LuteBridge.Guardado, libre: Boolean, onRenombrar: () -> Unit, onBorrar: () -> Unit) {
    val estrecha = LocalPantallaEstrecha.current
    val forma = RoundedCornerShape(10.dp)
    val botones: @Composable () -> Unit = {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            BotonPlano(NeoText.get("league.delete"), libre, onPulsar = onBorrar)
            if (g.legible) {
                BotonPlano(NeoText.get("deck.rename"), libre, onPulsar = onRenombrar)
                BotonGrande(NeoText.get(if (g.seguir) "league.continue" else "league.watch"), libre) { LuteBridge.abrir(g.id) }
            }
        }
    }
    Column(Modifier.fillMaxWidth().clip(forma).background(Neo.Mesa).border(1.dp, Neo.Borde, forma)
        .clickable(enabled = libre && g.legible) { LuteBridge.abrir(g.id) }.padding(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).padding(end = 10.dp)) {
                Text(g.nombre, color = Neo.Texto, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    style = TextStyle(fontSize = 15.sp, fontWeight = FontWeight.Bold))
                for (l in g.lineas) Text(l, color = if (g.legible) Neo.TextoSuave else Neo.Aviso, style = TextStyle(fontSize = 12.sp))
            }
            if (!estrecha) botones()
        }
        if (estrecha) Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.End) { botones() }
    }
}

// ----------------------------------------------------------------------
// Crear uno
// ----------------------------------------------------------------------

private val SOBRES = listOf(3, 4, 5, 6, 8, 10, 12)

/** El estilo ya trae todo puesto; lo que se toca casi siempre esta a la vista y el resto, plegado. */
@Composable
private fun LuteNuevo(p: LuteSetup, onVolver: () -> Unit) {
    val clip = LocalClipboardManager.current
    val inicial = remember(p) { p.pool() }
    var tipo by rememberSaveable(p) { mutableIntStateOf(when (inicial.kind) {
        AscentPool.Kind.RANGE -> 1
        AscentPool.Kind.SET -> 2
        else -> 0
    }) }
    var desde by rememberSaveable(p) { mutableStateOf<String?>(inicial.from) }
    var hasta by rememberSaveable(p) { mutableStateOf<String?>(inicial.to) }
    var varias by rememberSaveable(p) { mutableStateOf<List<String>>(inicial.sets?.toList().orEmpty()) }
    var mas by rememberSaveable { mutableStateOf(false) }
    var expansiones by remember { mutableStateOf<List<AscentBridge.Expansion>>(emptyList()) }
    var hueco by remember { mutableStateOf<String?>(null) }
    var pegando by remember { mutableStateOf(false) }
    var copiado by remember { mutableStateOf(false) }
    var dan by remember { mutableStateOf<Pair<String, Boolean>?>(null) }
    LaunchedEffect(Unit) { AscentBridge.expansiones { expansiones = it } }
    LaunchedEffect(copiado) {
        if (copiado) {
            kotlinx.coroutines.delay(4000)
            copiado = false
        }
    }
    val spec = when (tipo) {
        1 -> if (desde != null && hasta != null) "range:$desde:$hasta" else ""
        2 -> "set:" + varias.joinToString(",")
        else -> ""
    }
    // Cuantas entran depende del estilo, de los jugadores y de los sobres: cualquier toque.
    val vez = LuteBridge.vez
    LaunchedEffect(spec, vez, hueco == null) {
        if (hueco != null) return@LaunchedEffect
        val yo = spec to vez
        LuteBridge.describir(spec) { t, mal -> if (yo == spec to LuteBridge.vez) dan = t to mal }
    }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            CabeceraDeModo(NeoText.get("lute.setup.title"), NeoText.get("lute.setup.subtitle"), onVolver = onVolver, compacta = true)
            Column(
                Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 14.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Estilos()
                Elecciones()
                SeccionPozo(
                    tipo = tipo,
                    onTipo = {
                        tipo = it
                        if (it == 1 && desde == null && expansiones.isNotEmpty()) {
                            desde = expansiones.first().codigo
                            hasta = expansiones.last().codigo
                        }
                    },
                    desde = expansiones.firstOrNull { it.codigo == desde }?.nombre,
                    hasta = expansiones.firstOrNull { it.codigo == hasta }?.nombre,
                    varias = expansiones.filter { it.codigo in varias }.map { it.codigo to it.nombre },
                    onQuitar = { varias = varias - it },
                    onElegir = { hueco = it },
                    onVariasAlAzar = { n -> AscentBridge.expansionesAlAzar(n) { if (it.isNotEmpty()) varias = it } },
                    info = null,
                    commander = false,
                    problema = dan?.takeIf { it.second }?.first,
                    titulo = NeoText.get("lute.setup.sets"),
                    texto = NeoText.get("lute.setup.sets.note") + (dan?.takeIf { !it.second }?.let { "  " + it.first } ?: ""),
                )
                // Con "Todas" la seccion no trae su linea de debajo.
                if (tipo == 0) Text(NeoText.get("lute.setup.sets.note") + (dan?.let { "  " + it.first } ?: ""),
                    color = Neo.TextoSuave, style = TextStyle(fontSize = 12.sp))
                FilaQueSalta {
                    BotonPlano(NeoText.get(if (mas) "lute.setup.less" else "lute.setup.more")) { mas = !mas }
                }
                if (mas) Avanzadas()
                Spacer(Modifier.height(4.dp))
            }
            PieDeConquista(secundario = {
                BotonPlano(NeoText.get("lute.code.copy")) {
                    clip.setText(AnnotatedString(LuteBridge.codigo()))
                    copiado = true
                }
                BotonPlano(NeoText.get("lute.code.paste")) { pegando = true }
                if (copiado) Text(NeoText.get("lute.code.copied"), color = Neo.TextoSuave, style = TextStyle(fontSize = 12.sp))
            }) {
                BotonGrande(NeoText.get("lute.setup.create"), !LuteBridge.ocupado && dan?.second == false) { LuteBridge.crear() }
            }
        }
        if (hueco != null) ElegirExpansion(
            expansiones = expansiones,
            onElegir = {
                if (hueco == "desde") desde = it else hasta = it
                hueco = null
            },
            marcadas = if (hueco == "una") varias else null,
            onMarcar = { varias = it },
            onCerrar = { hueco = null },
        )
        if (pegando) DialogoDeNombre(
            titulo = NeoText.get("lute.code.paste"),
            inicial = clip.getText()?.text?.trim()?.takeIf { LuteSetup.parse(it) != null }.orEmpty(),
            marcador = NeoText.get("lute.code.hint"),
            onCerrar = { pegando = false },
            onAceptar = { texto, error ->
                if (LuteBridge.pegar(texto)) {
                    pegando = false
                    mas = true
                } else error(NeoText.get("lute.code.bad"))
            },
        )
        if (LuteBridge.creando) CuadroDeConquista {
            CircularProgressIndicator(color = Neo.Acento)
            Spacer(Modifier.height(14.dp))
            Text(NeoText.get("lute.setup.working"), color = Neo.Texto, style = TextStyle(fontSize = 15.sp), textAlign = TextAlign.Center)
        }
    }
}

/** Los cinco, con lo que tiene cada uno de particular. */
@Composable
private fun Estilos() {
    val puesto = LuteBridge.planAlDia()?.style()
    val uno: @Composable (LuteSetup.Style, Modifier) -> Unit = { s, m ->
        val forma = RoundedCornerShape(12.dp)
        Column(m.clip(forma).background(if (s == puesto) Neo.Acento.copy(alpha = 0.16f) else Neo.Panel)
            .border(1.5.dp, if (s == puesto) Neo.Acento else Neo.Borde, forma)
            .clickable { LuteBridge.cambiar { it.style(s) } }.padding(10.dp)) {
            Text(LuteText.style(s), color = Neo.Texto, style = TextStyle(fontSize = 15.sp, fontWeight = FontWeight.Bold))
            Spacer(Modifier.height(3.dp))
            Text(LuteText.styleNote(s), color = Neo.TextoSuave, style = TextStyle(fontSize = 12.sp, lineHeight = 16.sp))
        }
    }
    if (LocalPantallaEstrecha.current) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            for (s in LuteSetup.Style.values()) uno(s, Modifier.fillMaxWidth())
        }
    } else {
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (s in LuteSetup.Style.values()) uno(s, Modifier.weight(1f).fillMaxHeight())
        }
    }
}

@Composable
private fun <T> Eleccion(clave: String, que: List<T>, texto: (T) -> String, puesta: T, nota: String? = null, poner: (LuteSetup, T) -> Unit) {
    Column(Modifier.padding(end = 20.dp)) {
        Titulillo(clave)
        Opciones(que.map(texto), que.indexOf(puesta)) { i -> LuteBridge.cambiar { poner(it, que[i]) } }
        if (nota != null) {
            Spacer(Modifier.height(6.dp))
            Text(nota, color = Neo.TextoSuave, style = TextStyle(fontSize = 12.sp))
        }
    }
}

@Composable
private fun SiONo(clave: String, puesta: Boolean, poner: (LuteSetup, Boolean) -> Unit) =
    Eleccion(clave, listOf(true, false), { NeoText.get(if (it) "common.yes" else "common.no") }, puesta, poner = poner)

@Composable
private fun Elecciones() {
    val p = LuteBridge.planAlDia() ?: return
    val royale = p.style() == LuteSetup.Style.ROYALE
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        FilaQueSalta {
            Eleccion("lute.setup.players", LuteSetup.PLAYERS.toList(), { "$it" }, p.players()) { s, n -> s.players(n) }
            Eleccion("series.games", listOf(false, true), { NeoText.get(if (it) "series.games.3" else "series.games.1") }, p.bestOfThree()) { s, b -> s.bestOfThree(b) }
        }
        if (p.formats().isNotEmpty()) {
            Eleccion("lute.setup.format", p.formats(), LuteText::format, p.format(), LuteText.formatNote(p)) { s, f -> s.format(f) }
        } else {
            Text(LuteText.formatNote(p), color = Neo.TextoSuave, style = TextStyle(fontSize = 12.sp))
        }
        if (!royale) Eleccion("lute.setup.run", LuteSeries.Mode.values().toList(), LuteText::run, p.progression(),
            LuteText.runNote(p.progression())) { s, m -> s.progression(m) }
    }
}

@Composable
private fun Avanzadas() {
    val p = LuteBridge.planAlDia() ?: return
    val comun = p.style().shared()
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Eleccion(if (comun) "lute.setup.packs.shared" else "lute.setup.packs", SOBRES, { "$it" }, p.packs()) { s, n -> s.packs(n) }
        if (p.style() == LuteSetup.Style.ROYALE) Colores(p.colours())
        else Eleccion("lute.setup.prize", LuteSetup.Prize.values().toList(), { NeoText.get("lute.prize." + it.name) }, p.prize()) { s, x -> s.prize(x) }
        if (p.prize() == LuteSetup.Prize.ANTE) Eleccion("lute.setup.chooser", LuteSetup.Chooser.values().toList(),
            { NeoText.get("lute.chooser." + it.name) }, p.chooser()) { s, x -> s.chooser(x) }
        FilaQueSalta {
            if (p.canRecover()) SiONo(if (comun) "lute.setup.recovery.shared" else "lute.setup.recovery", p.recovery()) { s, b -> s.recovery(b) }
            SiONo("lute.setup.trading", p.trading()) { s, b -> s.trading(b) }
            Eleccion("lute.setup.rivals", LuteSetup.Rivals.values().toList(), { NeoText.get("lute.rivals." + it.name) }, p.rivals()) { s, x -> s.rivals(x) }
        }
    }
}

/** Las diez parejas, con sus dos simbolos. */
@Composable
private fun Colores(puestos: Int) {
    Column {
        Titulillo("lute.setup.colours")
        FilaQueSalta {
            BotonPlano(NeoText.get("lute.setup.colours.any"), resaltado = puestos == LuteSetup.ANY_COLOURS) {
                LuteBridge.cambiar { it.colours(LuteSetup.ANY_COLOURS) }
            }
            for (pareja in LuteColorPlan.PAIRS) {
                val puesta = puestos == pareja
                val forma = RoundedCornerShape(8.dp)
                IdentidadDeColor(pareja, Modifier.clip(forma)
                    .background(if (puesta) Neo.Acento.copy(alpha = 0.22f) else androidx.compose.ui.graphics.Color.Transparent)
                    .border(1.dp, if (puesta) Neo.Acento else Neo.Borde, forma)
                    .clickable { LuteBridge.cambiar { it.colours(pareja) } }.padding(horizontal = 10.dp, vertical = 9.dp), 20.dp)
            }
        }
    }
}
