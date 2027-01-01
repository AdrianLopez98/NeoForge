package forge.neo.android.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import forge.gamemodes.rogue.RogueDeck
import forge.gamemodes.rogue.RogueMetaProgress
import forge.gamemodes.rogue.effect.AetherEffect
import forge.gamemodes.rogue.effect.CustomRunModification
import forge.item.PaperCard
import forge.neo.NeoText
import forge.neo.ascent.AscentDecks
import forge.neo.android.engine.DeckEditorBridge
import forge.neo.android.engine.DeckLoader
import forge.neo.android.engine.MatchHub
import forge.neo.android.engine.RogueBridge
import forge.neo.android.engine.RogueBridge.Pantalla
import forge.neo.rogue.RogueDeckRules
import forge.neo.rogue.RogueMeta
import forge.neo.rogue.RogueSession
import forge.neo.rogue.RogueStartRules
import forge.neo.rogue.RogueText
import forge.util.Localizer

/**
 * ROGUE COMMANDER (decision 718): el roguelike que Forge estreno en su
 * escritorio (#12841) y que aun no tiene en Android, con la logica del jar - la
 * misma que juega el PC - y estas pantallas.  El reparto es el del escritorio
 * (`NeoAppRogue`): inicio, mapa, la mesa de cada duelo, el mazo, el Aether, el
 * Codex y el historial; y las preguntas de la logica por encima ([RoguePreguntaDialogo]).
 */
@Composable
fun RogueFlow(onSalir: () -> Unit, onAviso: (String) -> Unit) {
    // Si Android ha rehecho la pantalla (decision 843), a donde estaba: la suya
    // vive en RogueBridge, y entrar() la mandaria al inicio.
    val volviendo = vuelveASuPartida("rogue")
    LaunchedEffect(Unit) {
        if (!volviendo) RogueBridge.entrar(alMapa = RetomarModo.tomar() != null)
    }
    Apunta({
        when (RogueBridge.pantalla) {
            Pantalla.MAPA, Pantalla.MAZO, Pantalla.MESA -> "run"
            else -> null
        }
    }) { RetomarModo.dentro = it }
    var verMazo by remember { mutableStateOf(false) }
    // La "i" del inicio: por encima de todo, y Atras la cierra lo primero.
    var verInfo by remember { mutableStateOf(false) }
    var preguntaLocal by remember { mutableStateOf<Triple<String, String, () -> Unit>?>(null) }
    val pantalla = RogueBridge.pantalla
    val pregunta = RogueBridge.pregunta

    Box(Modifier.fillMaxSize().background(Neo.Mesa)) {
        when (pantalla) {
            // Con la cabecera del inicio puesta: solo con el circulo, en un movil
            // lento era un rato de pantalla negra (decision 825).
            Pantalla.CARGANDO -> Column(Modifier.fillMaxSize()) {
                CabeceraDeModo(NeoText.get("rogue.start.title"), NeoText.get("rogue.start.beta"),
                    onVolver = onSalir, compacta = true)
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = Neo.Acento)
                }
            }
            Pantalla.INICIO -> RogueInicio(
                onVolver = onSalir,
                onPreguntar = { t, d, si -> preguntaLocal = Triple(t, d, si) },
                onInfo = { verInfo = true },
            )
            Pantalla.MAPA -> RogueMapa(
                onMazo = { RogueBridge.abrir(Pantalla.MAZO) },
                onAbandonar = {
                    val l = Localizer.getInstance()
                    preguntaLocal = Triple(l.getMessage("lblRogueAbandonRun"), l.getMessage("lblRogueAbandonRunConfirm")) {
                        RogueBridge.abandonar()
                    }
                },
                onGuardar = {
                    RogueBridge.guardarYSalir { ok -> if (!ok) onAviso(Localizer.getInstance().getMessage("lblSavefailed")) }
                },
                onInfo = onAviso,
            )
            Pantalla.MESA -> TableScreen(
                mesa = MatchHub.mesa,
                arrancando = MatchHub.arrancando,
                // Salir de la mesa CONCEDE: se pierde el duelo, y con el la run.
                // Es lo de Forge (y lo del escritorio): si no, salir seria la forma
                // de no perder nunca.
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
            Pantalla.MAZO -> RogueMazo(onPreguntar = { t, d, si -> preguntaLocal = Triple(t, d, si) }, onAviso = onAviso)
            Pantalla.AETHER -> RogueAether(onVolver = { RogueBridge.abrir(Pantalla.INICIO) },
                onPreguntar = { t, d, si -> preguntaLocal = Triple(t, d, si) })
            Pantalla.CODEX -> RogueCodexPantalla(onVolver = { RogueBridge.abrir(Pantalla.INICIO) },
                onPreguntar = { t, d, si -> preguntaLocal = Triple(t, d, si) })
            Pantalla.HISTORIAL -> RogueHistorial(onVolver = { RogueBridge.abrir(Pantalla.INICIO) },
                onPreguntar = { t, d, si -> preguntaLocal = Triple(t, d, si) })
        }

        // La pregunta de la logica, por encima de todo menos de la mesa (en un
        // duelo la logica esta esperando la partida, no pregunta nada).
        if (pregunta != null && pantalla != Pantalla.MESA) {
            if (RogueBridge.mirando && RogueBridge.hayMapaQueMirar) {
                Box(Modifier.fillMaxSize().padding(top = 8.dp), contentAlignment = Alignment.TopCenter) {
                    BotonGrande(NeoText.get("rogue.backToChoice")) { RogueBridge.mirando = false }
                }
            } else {
                RoguePreguntaDialogo(pregunta, onVerMazo = { verMazo = true })
            }
        }

        if (verInfo && pantalla == Pantalla.INICIO) {
            InfoDeRogue(onCerrar = { verInfo = false })
        }

        // "Ver mazo": otra capa, que no borra la pregunta (principio 10).
        if (verMazo) {
            VerMazo(onCerrar = { verMazo = false })
        }

        preguntaLocal?.let { (titulo, detalle, si) ->
            Confirmacion(
                titulo = titulo, detalle = detalle, aceptar = titulo,
                onAceptar = { preguntaLocal = null; si() },
                onCancelar = { preguntaLocal = null },
            )
        }
    }

    // ATRAS: con una pregunta abierta, como mucho se mira el mapa (la logica
    // espera ESA respuesta: dejar el modo la dejaria colgada).
    // Con una carta ampliada, Atras la cierra a ella (como en los demas modos).
    BackHandler(enabled = Zoom.carta == null) {
        when {
            verInfo -> verInfo = false
            verMazo -> verMazo = false
            preguntaLocal != null -> preguntaLocal = null
            pregunta != null -> RogueBridge.mirando = !RogueBridge.mirando && RogueBridge.hayMapaQueMirar
            RogueBridge.ocupado -> {}
            pantalla == Pantalla.INICIO || pantalla == Pantalla.CARGANDO -> onSalir()
            pantalla == Pantalla.MAZO -> RogueBridge.abrir(Pantalla.MAPA)
            pantalla == Pantalla.CODEX && RogueBridge.codexEnDetalle -> RogueBridge.codexEnDetalle = false
            pantalla == Pantalla.AETHER || pantalla == Pantalla.HISTORIAL || pantalla == Pantalla.CODEX -> RogueBridge.abrir(Pantalla.INICIO)
            pantalla == Pantalla.MESA -> {}
            else -> {}
        }
    }
}

// ----------------------------------------------------------------------
// El inicio (VSubmenuRogueStart), con las reglas de RogueStartRules
// ----------------------------------------------------------------------

@Composable
private fun RogueInicio(onVolver: () -> Unit, onPreguntar: (String, String, () -> Unit) -> Unit, onInfo: () -> Unit) {
    val version = RogueBridge.version
    val reglas = remember(version) { RogueStartRules() }
    var tic by remember { mutableIntStateOf(0) }
    // El bloqueado que se ha tocado: se dice como se desbloquea (showLocked del PC).
    var bloqueado by remember { mutableStateOf<RogueDeck?>(null) }
    val l = Localizer.getInstance()
    tic.let { }

    Column(Modifier.fillMaxSize()) {
        CabeceraDeModo(NeoText.get("rogue.start.title"), NeoText.get("rogue.start.beta"), onVolver = onVolver, compacta = true) {
            // La "i" (Ana, 24-11-2026): que es el modo, como se juega y a quien
            // se reportan los fallos.  Los apartados son los del PC (RogueText.info).
            BotonPlano("i", onPulsar = onInfo)
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)) {
            // El carrusel de Forge (CommanderCarouselPanel), como el del PC.
            tic.let { }
            val centro = reglas.selected() ?: bloqueado
            CarruselDeComandantes(
                mazos = reglas.commanders(),
                centro = centro,
                apagado = reglas.isCustom() && reglas.generatedCommander(),
            ) { mazo ->
                bloqueado = if (mazo.isUnlocked) null else mazo
                reglas.select(mazo)
                tic++
            }
            val elegido = reglas.selected()
            if (elegido != null) {
                Text(elegido.commanderCardName, color = Neo.Texto, style = TextStyle(fontSize = 18.sp, fontWeight = FontWeight.Bold))
                // Quien lo hizo (Forge #13165, como su pantalla de inicio).
                val autor = elegido.contributor
                if (!autor.isNullOrBlank()) {
                    Text("(" + l.getMessage("lblRogueContributedBy", autor) + ")", color = Neo.TextoSuave,
                        style = TextStyle(fontSize = 13.sp))
                }
                Text(RogueText.clean(elegido.description), color = Neo.Texto, style = TextStyle(fontSize = 14.sp))
                val temas = elegido.themeDescription
                if (!temas.isNullOrBlank()) {
                    Text(l.getMessage("lblRogueThemesLabel") + " " + RogueText.clean(temas), color = Neo.Aviso,
                        style = TextStyle(fontSize = 13.sp))
                }
            } else if (bloqueado != null) {
                val como = bloqueado?.unlockDescription
                Text("???", color = Neo.Texto, style = TextStyle(fontSize = 18.sp, fontWeight = FontWeight.Bold))
                Text(l.getMessage("lblRogueUnlockLabel") + " " +
                    RogueText.clean(if (como.isNullOrBlank()) l.getMessage("lblRogueLocked") else como),
                    color = Neo.Texto, style = TextStyle(fontSize = 14.sp))
            } else {
                Text(NeoText.get("rogue.start.none"), color = Neo.TextoSuave, style = TextStyle(fontSize = 14.sp))
            }

            // La run personalizada
            if (reglas.customUnlocked()) {
                Chip(l.getMessage("lblRogueCustomRun"), reglas.isCustom()) { reglas.setCustom(!reglas.isCustom()); tic++ }
                if (reglas.isCustom()) {
                    Text(l.getMessage("lblRogueCustomRunLimitations"), color = Neo.TextoSuave, style = TextStyle(fontSize = 12.sp))
                    // EN LISTA Y CON LO QUE HACE (decision 830).  Era un LazyRow de fichas: lo
                    // marcado no se veia hasta sacarlo de la pantalla y volver, porque una
                    // fila perezosa no se rehace si lo que cambia no es un estado.
                    val columnas = if (LocalPantallaEstrecha.current) 1 else 2
                    for (fila in CustomRunModification.entries.chunked(columnas)) {
                        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            for (m in fila) {
                                OpcionDeRun(RogueText.modification(m), RogueText.clean(m.rawDescription),
                                    marcada = reglas.isChecked(m), apagada = reglas.isDisabled(m),
                                    modifier = Modifier.weight(1f).fillMaxHeight()) {
                                    reglas.setModification(m, !reglas.isChecked(m))
                                    tic++
                                }
                            }
                            if (fila.size < columnas) Spacer(Modifier.weight(1f))
                        }
                    }
                }
            } else {
                Text("🔒 " + RogueText.clean(l.getMessage("lblRogueCustomRunWin2RunsWithAnyCommanderToUnlock")),
                    color = Neo.TextoSuave, style = TextStyle(fontSize = 12.sp))
            }

            // La Descension
            val d = reglas.descension()
            if (reglas.descensionUnlocked()) {
                Chip(l.getMessage("lblRogueDescensionMode"), d.checked()) {
                    if (d.checkEnabled()) {
                        reglas.setDescension(!d.checked())
                        tic++
                    }
                }
                if (d.boxVisible()) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (d.downVisible()) BotonPlano("<") { reglas.descensionDown(); tic++ }
                        Text(d.levelText(), color = Neo.Texto, style = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.SemiBold))
                        if (d.upVisible()) BotonPlano(">") { reglas.descensionUp(); tic++ }
                    }
                    Text(d.description(), color = Neo.TextoSuave, style = TextStyle(fontSize = 12.sp))
                }
            } else {
                Text("🔒 " + RogueText.clean(l.getMessage("lblRogueUnlockDescensionHint")),
                    color = Neo.TextoSuave, style = TextStyle(fontSize = 12.sp))
            }
            Spacer(Modifier.height(8.dp))
        }
        // Pie (principio 12): lo secundario a la izquierda; volver junto a la principal.
        val puede = reglas.canStart() && !RogueBridge.ocupado
        val empezar = {
            val opciones = reglas.options()
            if (RogueBridge.hayRun) {
                onPreguntar(l.getMessage("lblRogueAbandonCurrentRun"), l.getMessage("lblRogueAbandonForNewRun")) {
                    RogueBridge.empezar(opciones)
                }
            } else {
                RogueBridge.empezar(opciones)
            }
        }
        val aetherEHistorial: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit = {
            BotonPlano(l.getMessage("lblRogueAether"), habilitado = reglas.anyRunCompleted()) { RogueBridge.abrir(Pantalla.AETHER) }
            BotonPlano(l.getMessage("lblRogueCodex"), habilitado = reglas.anyRunCompleted()) { RogueBridge.abrirCodex() }
            BotonPlano(l.getMessage("lblRogueHistory"), habilitado = reglas.anyRunCompleted()) { RogueBridge.abrir(Pantalla.HISTORIAL) }
        }
        // Con una run guardada, lo principal es continuarla: empezar otra
        // pasa a secundario (como en el escritorio), y se lee igual.
        val principal: @Composable () -> Unit = {
            if (RogueBridge.hayRun) {
                BotonGrande(NeoText.get("rogue.start.continue")) { RogueBridge.continuar() }
            } else {
                BotonGrande(NeoText.get("rogue.start.start"), habilitado = puede, onPulsar = empezar)
            }
        }
        if (LocalPantallaEstrecha.current) {
            // Un movil de pie (24-11-2026): los cinco en una fila no caben, y
            // "Empezar la run" se salia de la pantalla. Dos filas: lo
            // secundario arriba, y volver con la principal abajo a la derecha.
            Column(Modifier.fillMaxWidth().background(Neo.Panel).padding(horizontal = 14.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                FilaQueSaltaFila(Modifier.fillMaxWidth(), alFinal = false) {
                    aetherEHistorial()
                    if (RogueBridge.hayRun) {
                        BotonPlano(NeoText.get("rogue.start.start"), habilitado = puede, onPulsar = empezar)
                    }
                }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
                    BotonPlano(NeoText.get("rogue.back"), onPulsar = onVolver)
                    principal()
                }
            }
        } else {
            Row(Modifier.fillMaxWidth().background(Neo.Panel).padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                aetherEHistorial()
                Spacer(Modifier.weight(1f))
                BotonPlano(NeoText.get("rogue.back"), onPulsar = onVolver)
                principal()
                if (RogueBridge.hayRun) {
                    BotonPlano(NeoText.get("rogue.start.start"), habilitado = puede, onPulsar = empezar)
                }
            }
        }
    }
}

/** La ventana de la "i": los apartados de RogueText.info, y el enlace para reportar a Forge. */
@Composable
private fun InfoDeRogue(onCerrar: () -> Unit) {
    val abrir = androidx.compose.ui.platform.LocalUriHandler.current
    Box(
        Modifier.fillMaxSize().background(Neo.Mesa.copy(alpha = 0.78f)).clickable(onClick = onCerrar),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier
                .padding(16.dp)
                .widthIn(max = 860.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(Neo.Panel)
                .border(1.dp, Neo.Borde, RoundedCornerShape(10.dp))
                // Tocar dentro no cierra.
                .clickable(enabled = false) {}
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(NeoText.get("rogue.info.title"), color = Neo.Texto,
                style = TextStyle(fontSize = 18.sp, fontWeight = FontWeight.Bold))
            Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(6.dp)) {
                for (apartado in forge.neo.rogue.RogueText.info()) {
                    Text(apartado.title(), color = Neo.Aviso,
                        style = TextStyle(fontSize = 15.sp, fontWeight = FontWeight.Bold))
                    Text(apartado.text(), color = Neo.Texto, style = TextStyle(fontSize = 14.sp, lineHeight = 19.sp))
                    Spacer(Modifier.height(4.dp))
                }
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                BotonPlano(NeoText.get("rogue.info.report")) {
                    runCatching { abrir.openUri(forge.neo.rogue.RogueText.REPORT_URL) }
                }
                Spacer(Modifier.weight(1f))
                BotonGrande(NeoText.get("rogue.close"), onPulsar = onCerrar)
            }
        }
    }
}

/**
 * EL CARRUSEL DE COMANDANTES de Forge (`VSubmenuRogueStart.CommanderCarouselPanel`),
 * como el del PC (`RogueCarousel`): el del centro a 250, y a cada lado los que
 * quepan enteros (1, 2 o 3) a 200, 170 y 140, un poco mas arriba cuanto mas
 * lejos; da la vuelta, y lleva sus flechas "<" ">" junto al del centro.  Los
 * bloqueados, con el dorso (como Forge: no se ve quien es).  Las medidas son las
 * de Forge en dp, encogidas con el alto que haya.  Tocar uno lo centra.
 */
@Composable
private fun CarruselDeComandantes(
    mazos: List<RogueDeck>,
    centro: RogueDeck?,
    apagado: Boolean,
    onElegir: (RogueDeck) -> Unit,
) {
    val altoPantalla = androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp.toFloat()
    // Forge: la central entera mas 2x15 de margen y 20; aqui, como mucho un 45% del alto.
    val alto = minOf(250f * 7f / 5f + 50f, altoPantalla * 0.45f)
    // Sin alto propio: el de dentro lo decide (ver las flechas, abajo).
    androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxWidth()) {
        val ancho = maxWidth.value
        val porAlto = maxOf(1f, minOf(250f, (alto - 50f) / 1.4f))
        // En una tablet o un movil no caben tres a tamanyo de Forge (pide ~635 dp)
        // y el de Forge se quedaria con la del centro sola, que ya no es un
        // carrusel. Se encogen lo justo para que quepan tres; y si para eso la
        // del centro bajaria de 160 dp (un movil de pie), se queda en 160 y las
        // vecinas asoman cortadas por los bordes (abajo, radio >= 1 siempre).
        val paraTres = (ancho - 60f) / (1f + 2f * 0.8f)
        val centroAncho = if (mazos.size >= 3 && paraTres < porAlto) maxOf(minOf(porAlto, 160f), paraTres) else porAlto
        val escala = centroAncho / 250f
        val anchos = floatArrayOf(centroAncho, 200f * escala, 170f * escala, 140f * escala)
        val hueco = 15f
        val i0 = mazos.indexOf(centro)
        if (i0 < 0 || mazos.isEmpty()) return@BoxWithConstraints
        val tres = anchos[0] + 2 * anchos[1] + 2 * hueco + 30f
        val cinco = tres + 2 * anchos[2] + 2 * hueco
        val siete = cinco + 2 * anchos[3] + 2 * hueco
        val n = mazos.size
        var radio = when {
            n >= 7 && anchos[3] >= 80f && ancho >= siete -> 3
            n >= 5 && anchos[2] >= 80f && ancho >= cinco -> 2
            n >= 3 -> 1
            else -> 0
        }
        val segunda = n == 2 && ancho >= tres
        val lineaCentral = alto / 2 + 10f * escala
        // Las flechas, a los lados de la del centro, a la altura de su pie, como
        // Forge: ahi caen en el hueco que deja la vecina, que va mas arriba y es
        // mas baja.  Encogidas (un movil, 24-11-2026) ese hueco no existe y las
        // flechas pisaban las vecinas: entonces bajan justo por debajo de ellas,
        // y el carrusel crece lo que haga falta.
        val flechaAncho = 46f
        val flechaAlto = 36f
        val pieCentro = lineaCentral + anchos[0] * 1.4f / 2
        val pieVecina = if (radio >= 1 || segunda) lineaCentral + anchos[1] * 1.4f / 2 - 20f * escala else 0f
        val yFlecha = maxOf(pieCentro - flechaAlto, pieVecina + 6f)
        val altoTotal = maxOf(alto, yFlecha + flechaAlto + 2f)
        Box(Modifier.fillMaxWidth().height(altoTotal.dp).clipToBounds()) {
        var x = (ancho - anchos[0]) / 2
        for (d in -radio until 0) x -= anchos[-d] + hueco
        val ultimo = if (segunda) 1 else radio
        var xCentro = 0f
        for (d in -radio..ultimo) {
            val i = Math.floorMod(i0 + d, n)
            val dist = kotlin.math.abs(d)
            val w = anchos[minOf(dist, 3)]
            val h = w * 1.4f
            val y = lineaCentral - h / 2 - dist * 20f * escala
            if (d == 0) xCentro = x
            Box(Modifier.offset(x.dp, y.dp).width(w.dp).height(h.dp)) {
                CartaDeCarrusel(mazos[i], elegido = d == 0, apagado = apagado) { onElegir(mazos[i]) }
            }
            x += w + hueco
        }
        val flecha = Modifier.width(flechaAncho.dp).height(flechaAlto.dp)
        Box(Modifier.offset(maxOf(0f, xCentro - 8f - flechaAncho).dp, yFlecha.dp)) {
            BotonPlano("<", modifier = flecha) { onElegir(mazos[Math.floorMod(i0 - 1, n)]) }
        }
        Box(Modifier.offset(minOf(ancho - flechaAncho, xCentro + anchos[0] + 8f).dp, yFlecha.dp)) {
            BotonPlano(">", modifier = flecha) { onElegir(mazos[Math.floorMod(i0 + 1, n)]) }
        }
        }
    }
}

/** Una opcion de la run personalizada: marcada o no, como se llama y que hace. */
@Composable
private fun OpcionDeRun(nombre: String, que: String, marcada: Boolean, apagada: Boolean, modifier: Modifier, onTocar: () -> Unit) {
    val forma = RoundedCornerShape(8.dp)
    Row(
        modifier.graphicsLayer { alpha = if (apagada) 0.45f else 1f }.clip(forma)
            .background(if (marcada) Neo.Acento.copy(alpha = 0.16f) else Neo.Panel)
            .border(1.5.dp, if (marcada) Neo.Acento else Neo.Borde, forma)
            .clickable(enabled = !apagada, onClick = onTocar)
            .padding(horizontal = 12.dp, vertical = 9.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(if (marcada) "\u2611" else "\u2610", color = if (marcada) Neo.Acento else Neo.TextoSuave, style = TextStyle(fontSize = 16.sp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(nombre, color = Neo.Texto, style = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.Bold))
            Text(que, color = Neo.TextoSuave, style = TextStyle(fontSize = 12.sp))
        }
    }
}

/**
 * Una carta del carrusel (`CommanderCardPanel`): verde con check la elegida, dorada la bloqueada tocada.
 * Pulsacion larga: la carta ampliada, como en el mapa y el resto del modo (decision 730, Discord 26-11-2026:
 * *"Can we get a long press to zoom in?"*).  Las bloqueadas son una funda: no hay nada que ampliar.
 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun CartaDeCarrusel(mazo: RogueDeck, elegido: Boolean, apagado: Boolean, onTocar: () -> Unit) {
    val comandante: PaperCard? = if (mazo.isUnlocked) mazo.startDeck?.commanders?.firstOrNull() else null
    val breve = remember(comandante) { comandante?.let { DeckLoader.retratarCarta(it) } }
    Box(
        Modifier
            .fillMaxSize()
            .clip(RoundedCornerShape(8.dp))
            .combinedClickable(
                onClick = onTocar,
                onLongClick = { breve?.let { Zoom.mostrar(it) } },
            ),
    ) {
        if (breve != null) {
            CardFace(breve, Modifier.fillMaxSize())
        } else {
            // El dorso de Magic (la funda 0 de Forge), como el HIDDEN_CARD de Forge.
            val dorso = dorsoDeMagic()
            if (dorso != null) {
                androidx.compose.foundation.Image(dorso, null, Modifier.fillMaxSize(),
                    contentScale = androidx.compose.ui.layout.ContentScale.FillBounds)
            } else {
                Box(Modifier.fillMaxSize().background(Neo.Panel))
            }
        }
        if (apagado) Box(Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color(70, 70, 70, 145)))
        if (elegido) {
            val verde = mazo.isUnlocked
            Box(Modifier.fillMaxSize().border(if (verde) 4.dp else 4.dp,
                if (verde) androidx.compose.ui.graphics.Color(0, 255, 0, 200) else androidx.compose.ui.graphics.Color(255, 215, 0),
                RoundedCornerShape(8.dp)))
            if (verde) {
                Box(
                    Modifier.align(Alignment.TopEnd).padding(6.dp).size(26.dp).clip(androidx.compose.foundation.shape.CircleShape)
                        .background(androidx.compose.ui.graphics.Color(0, 200, 0, 230)),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("✓", color = androidx.compose.ui.graphics.Color.White,
                        style = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.Bold))
                }
            }
        }
    }
}


// ----------------------------------------------------------------------
// El mazo durante la run (CEditorRogue, con RogueDeckRules)
// ----------------------------------------------------------------------

@Composable
private fun RogueMazo(onPreguntar: (String, String, () -> Unit) -> Unit, onAviso: (String) -> Unit) {
    val run = RogueSession.inMemory() ?: return
    val reglas = remember { RogueDeckRules(run) }
    var tic by remember { mutableIntStateOf(0) }
    // Ordenado como el mazo de Ascenso (decision 727, Discord 25-11-2026: "I see
    // no logic in how cards are"): el comandante delante y luego por coste o por
    // tipo, con un rotulo en cada grupo.  La preferencia es la de Ascenso
    // (`AscentDecks.byType`), la misma que el escritorio.  UNA lista para todo:
    // `onTocar` va por indice, y si los rotulos o los retratos salieran de otra
    // se quitaria una carta distinta de la tocada.
    var porTipo by remember { mutableStateOf(runCatching { AscentDecks.byType() }.getOrDefault(false)) }
    val cartas = remember(tic, porTipo) {
        ArrayList<PaperCard>(run.currentDeck.commanders).apply {
            addAll(runCatching { AscentDecks.sort(run.currentDeck.main.toFlatList()) }
                .getOrDefault(run.currentDeck.main.toFlatList()))
        }
    }
    val numMando = run.currentDeck.commanders.size
    val grupos = remember(cartas) {
        cartas.mapIndexed { i, c ->
            if (i < numMando) tr("Tu comandante") else runCatching { AscentDecks.headerOf(c) }.getOrDefault("")
        }
    }
    val tipos = remember(cartas) { runCatching { AscentDecks.typeLine(cartas.drop(numMando)) }.getOrDefault("") }
    val breves = remember(cartas) { cartas.map { DeckLoader.retratarCarta(it) } }
    // LA CURVA DE MANA (decision 804, Discord 17-12-2026), con las cuentas del
    // editor de mazos.  Se abre con su boton y desplaza con las cartas: fija se
    // comeria media pantalla de un movil en horizontal.  Se recuerda, con la
    // misma clave que el escritorio.
    var curvaAbierta by remember {
        mutableStateOf(runCatching { forge.neo.NeoSettings.getBool("deck.curveOpen", false) }.getOrDefault(false))
    }
    val basicas = remember { reglas.basicLands() }
    val brevesBasicas = remember(basicas) { basicas.map { DeckLoader.retratarCarta(it) } }
    // CAMBIAR EL ARTE (decision 857, Discord: *"add Change Card Art option in
    // Rogue Commander"*).  La carta tocada (con mas de un arte), y sus artes.
    var tocada by remember { mutableStateOf<PaperCard?>(null) }
    var arteDe by remember { mutableStateOf<PaperCard?>(null) }
    val quitar: (PaperCard) -> Unit = { c ->
        val basica = c.rules.type.isBasicLand
        onPreguntar(NeoText.get("rogue.deck.remove.title"),
            if (basica) NeoText.get("rogue.deck.removeBasic", DeckLoader.retratarCarta(c).nombre)
            else NeoText.get("rogue.deck.remove", DeckLoader.retratarCarta(c).nombre, run.removalCredits)) {
            if (reglas.remove(c)) tic++
        }
    }

    Column(Modifier.fillMaxSize()) {
        CabeceraDeModo(NeoText.get("rogue.deckTitle", run.currentDeck.main.countAll()), NeoText.get("rogue.deck.hint"),
            compacta = true)
        // Lo que se puede anyadir (las basicas) A LA IZQUIERDA y el mazo a la
        // derecha, como un constructor de mazos (decision 727, Discord
        // 25-11-2026: "splitting a widescreen top to bottom doesn't make much
        // sense").  En un movil en horizontal la tira de basicas de abajo dejaba
        // al mazo UNA fila.  En vertical (estrecha) siguen abajo: al lado no
        // caben las dos cosas.
        val alLado = !LocalPantallaEstrecha.current
        val basicasTocables: @Composable (Int) -> Unit = { i ->
            CartaTocable(brevesBasicas[i], Modifier.width(70.dp)) { if (reglas.add(basicas[i])) tic++ }
        }
        Row(Modifier.weight(1f)) {
        if (alLado) {
            Column(Modifier.width(176.dp).fillMaxHeight().background(Neo.Panel.copy(alpha = 0.5f))) {
                Text(NeoText.get("rogue.deck.addBasic"), color = Neo.TextoSuave, style = TextStyle(fontSize = 12.sp),
                    modifier = Modifier.padding(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 4.dp))
                androidx.compose.foundation.lazy.grid.LazyVerticalGrid(
                    columns = androidx.compose.foundation.lazy.grid.GridCells.Fixed(2),
                    contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    items(basicas.size) { i -> basicasTocables(i) }
                }
            }
        }
        RejillaDeCartas(
            cartas = breves,
            modifier = Modifier.weight(1f).fillMaxHeight(),
            ancho = 100.dp,
            cabecera = { i ->
                val g = grupos.getOrNull(i)
                if (g == null || g == grupos.getOrNull(i - 1)) null
                else g.uppercase() + "  ·  " + grupos.count { it == g }
            },
            encabezado = { Column {
                FilaQueSaltaFila(Modifier.padding(horizontal = 4.dp, vertical = 2.dp), alFinal = false) {
                    if (tipos.isNotEmpty()) {
                        Text(tipos, color = Neo.Texto, style = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.Bold),
                            modifier = Modifier.padding(end = 12.dp))
                    }
                    Chip(tr("Por coste"), !porTipo) {
                        if (porTipo) { runCatching { AscentDecks.setByType(false) }; porTipo = false }
                    }
                    Chip(tr("Por tipo"), porTipo) {
                        if (!porTipo) { runCatching { AscentDecks.setByType(true) }; porTipo = true }
                    }
                    Chip(tr("Curva de man\u00e1"), curvaAbierta) {
                        curvaAbierta = !curvaAbierta
                        runCatching {
                            forge.neo.NeoSettings.set("deck.curveOpen", if (curvaAbierta) "true" else null)
                            forge.neo.NeoSettings.save()
                        }
                    }
                }
                if (curvaAbierta) {
                    val mazo = run.currentDeck
                    CurvaDeManaPanel(
                        remember(cartas) { forge.neo.deck.DeckEditor.manaCurveOf(mazo).toList() },
                        remember(cartas) { forge.neo.deck.DeckEditor.averageCmcOf(mazo) },
                        remember(cartas) { forge.neo.deck.DeckEditor.colourPipsOf(mazo, mazo.commanders).toList() },
                        opaco = true,
                    )
                }
            } },
            onTocar = { i ->
                val c = cartas[i]
                val conArtes = reglas.printingsOf(c).size > 1
                when {
                    // El comandante no se quita: directo a sus artes.
                    i < numMando -> if (conArtes) arteDe = c
                    conArtes -> tocada = c
                    !reglas.canRemove(c) -> onAviso(NeoText.get("rogue.deck.noCredits"))
                    else -> quitar(c)
                }
            },
        )
        }
        if (!alLado) {
            Text(NeoText.get("rogue.deck.addBasic"), color = Neo.TextoSuave, style = TextStyle(fontSize = 12.sp),
                modifier = Modifier.padding(horizontal = 16.dp))
            LazyRow(Modifier.padding(horizontal = 12.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(basicas.indices.toList()) { i -> basicasTocables(i) }
            }
        }
        Row(Modifier.fillMaxWidth().background(Neo.Panel).padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            BotonPlano(NeoText.get("rogue.deck.undo"), habilitado = reglas.canUndo()) { reglas.undo(); tic++ }
            Text(NeoText.get("rogue.credits", run.removalCredits), color = Neo.TextoSuave, style = TextStyle(fontSize = 13.sp))
            Spacer(Modifier.weight(1f))
            BotonGrande(NeoText.get("rogue.deck.back")) { RogueBridge.salirDelMazo(reglas) }
        }
    }

    // Quitar o cambiar el arte, en una sola pregunta (la del escritorio).
    tocada?.let { c ->
        val puede = reglas.canRemove(c)
        val basica = c.rules.type.isBasicLand
        androidx.activity.compose.BackHandler { tocada = null }
        Box(Modifier.fillMaxSize().background(Neo.Mesa.copy(alpha = 0.88f)).clickable { tocada = null },
            contentAlignment = Alignment.Center) {
            Column(
                Modifier.fillMaxWidth(0.92f).widthIn(max = 420.dp).clip(RoundedCornerShape(14.dp)).background(Neo.Panel)
                    .border(1.dp, Neo.Borde, RoundedCornerShape(14.dp)).clickable(onClick = {}).padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(DeckLoader.retratarCarta(c).nombre, color = Neo.Texto,
                    style = TextStyle(fontSize = 17.sp, fontWeight = FontWeight.SemiBold))
                Text(
                    if (!puede) NeoText.get("rogue.deck.noCredits")
                    else if (basica) NeoText.get("rogue.deck.removeBasic", DeckLoader.retratarCarta(c).nombre)
                    else NeoText.get("rogue.deck.remove", DeckLoader.retratarCarta(c).nombre, run.removalCredits),
                    color = Neo.TextoSuave, style = TextStyle(fontSize = 14.sp),
                )
                FilaQueSaltaFila(Modifier.fillMaxWidth(), alFinal = true) {
                    BotonPlano(NeoText.get("rogue.cancel")) { tocada = null }
                    BotonPlano(NeoText.get("deck.changePrinting")) { tocada = null; arteDe = c }
                    if (puede) BotonPlano(NeoText.get("rogue.deck.remove.yes")) {
                        tocada = null
                        if (reglas.remove(c)) tic++
                    }
                }
            }
        }
    }

    arteDe?.let { c ->
        val artes = remember(c) { reglas.printingsOf(c).sortedByDescending { it == c } }
        // Fuera del hilo de interfaz: una Island tiene mas de 700.
        var impresiones by remember(c) { mutableStateOf<List<DeckEditorBridge.Impresion>?>(null) }
        LaunchedEffect(c) {
            impresiones = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                artes.mapIndexed { i, a ->
                    DeckEditorBridge.Impresion(i, DeckLoader.retratarCarta(a), DeckEditorBridge.rotuloDe(a), a == c,
                        fullArt = runCatching { forge.neo.deck.FullArt.`is`(a) }.getOrDefault(false))
                }
            }
        }
        val total = remember(c) { reglas.copiesOf(c) }
        var copias by remember(c) { mutableIntStateOf(total) }
        impresiones?.let { lista -> SelectorDeArte(
            titulo = tr("Arte de {0}", DeckLoader.retratarCarta(c).nombre),
            ayuda = tr("Es solo el dibujo: la run no cambia."),
            impresiones = lista,
            onCancelar = { arteDe = null },
            cabecera = if (total <= 1) null else ({ ContadorDeCopias(copias, total) { copias = it } }),
            onElegir = { id ->
                arteDe = null
                if (artes.getOrNull(id)?.let { reglas.switchPrinting(c, it, copias) } ?: 0 > 0) tic++
            },
        ) }
    }
}

/** "Ver mazo" con una pregunta abierta: solo mirar. */
@Composable
private fun VerMazo(onCerrar: () -> Unit) {
    val mazo = RogueBridge.mazoDeLaRun()
    val cartas = remember(mazo) {
        if (mazo == null) emptyList() else ArrayList<PaperCard>(mazo.commanders).apply { addAll(mazo.main.toFlatList()) }
    }
    val breves = remember(cartas) { cartas.map { DeckLoader.retratarCarta(it) } }
    Column(Modifier.fillMaxSize().background(Neo.Mesa)) {
        CabeceraDeModo(NeoText.get("rogue.deckTitle", mazo?.main?.countAll() ?: 0), onVolver = onCerrar,
            rotuloVolver = NeoText.get("rogue.close"), compacta = true)
        RejillaDeCartas(cartas = breves, modifier = Modifier.weight(1f), ancho = 100.dp)
    }
}

// ----------------------------------------------------------------------
// Entre runs: el Aether y el historial (con las reglas de RogueMeta)
// ----------------------------------------------------------------------

@Composable
private fun RogueAether(onVolver: () -> Unit, onPreguntar: (String, String, () -> Unit) -> Unit) {
    var tic by remember { mutableIntStateOf(0) }
    val p = RogueMetaProgress.getInstance()
    val l = Localizer.getInstance()
    tic.let { }
    val nivel = p.aetherUpgradeLevel
    Column(Modifier.fillMaxSize()) {
        CabeceraDeModo(l.getMessage("lblRogueTheAether"),
            NeoText.get("rogue.echoes", p.totalEchoes) + "  ·  " + NeoText.get("rogue.sparks", p.totalSparks) +
                "  ·  " + NeoText.get("rogue.energy", p.activeAetherEffectCount, p.activeAetherEffectSlots),
            onVolver = onVolver, compacta = true) {
            BotonPlano(l.getMessage("lblRogueResetAetherworks")) {
                onPreguntar(l.getMessage("lblRogueResetAetherworks"), l.getMessage("lblRogueResetAetherworksConfirm")) {
                    p.resetAetherEffects(); tic++
                }
            }
        }
        LazyColumn(Modifier.weight(1f).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val siguiente = forge.gamemodes.rogue.AetherUpgrade.forLevel(nivel + 1)
            if (!p.isDescensionModeUnlocked) {
                item { Ficha("🔒", l.getMessage("lblRogueAetherEnergyHint")) {} }
            } else if (siguiente != null) {
                item {
                    Ficha(RogueText.name(siguiente), RogueText.clean(siguiente.description)) {
                        BotonGrande(NeoText.get("rogue.aether.upgrade", siguiente.sparkCost, siguiente.echoCost),
                            habilitado = p.totalSparks >= siguiente.sparkCost && p.totalEchoes >= siguiente.echoCost) {
                            if (p.purchaseAetherUpgrade(nivel + 1)) tic++
                        }
                    }
                }
            }
            items(AetherEffect.entries.filter { it.isAccessibleAt(nivel) }) { e ->
                // Leer `tic` AQUI: la lista no cambia al construir, y sin esto
                // Compose no vuelve a pintar la fila (salia "Rank 0/3" despues
                // de construir; visto en el emulador).
                tic.let { }
                val rango = p.getAetherEffectRank(e)
                val maximo = e.getEffectiveMaxRank(nivel)
                val activo = p.activeAetherEffects.contains(e)
                Ficha(e.displayName, e.getDescriptionWithAllRanks(rango, nivel), resaltada = activo) {
                    Text(l.getMessage("lblRogueRank", rango, maximo), color = Neo.TextoSuave, style = TextStyle(fontSize = 12.sp))
                    Spacer(Modifier.weight(1f))
                    if (rango >= maximo) {
                        BotonPlano(l.getMessage("lblRogueMaxRank"), habilitado = false) {}
                    } else {
                        val coste = e.getEchoCostForRank(rango + 1)
                        BotonPlano(NeoText.get(if (rango == 0) "rogue.aether.build" else "rogue.aether.improve", coste),
                            habilitado = p.totalEchoes >= coste) { if (RogueMeta.build(e)) tic++ }
                    }
                    BotonPlano(NeoText.get(if (activo) "rogue.aether.off" else "rogue.aether.on"),
                        habilitado = RogueMeta.canToggle(e)) { RogueMeta.toggle(e); tic++ }
                }
            }
        }
    }
}

@Composable
private fun RogueHistorial(onVolver: () -> Unit, onPreguntar: (String, String, () -> Unit) -> Unit) {
    var tic by remember { mutableIntStateOf(0) }
    val l = Localizer.getInstance()
    val entradas = remember(tic) { RogueMetaProgress.getInstance().runHistory.reversed() }
    Column(Modifier.fillMaxSize()) {
        CabeceraDeModo(l.getMessage("lblRogueRunHistory"), onVolver = onVolver, compacta = true) {
            BotonPlano(l.getMessage("lblRogueResetHistory")) {
                onPreguntar(l.getMessage("lblRogueResetRunHistory"), l.getMessage("lblRogueResetHistoryConfirm")) {
                    RogueMetaProgress.getInstance().clearRunHistory(); tic++
                }
            }
        }
        if (entradas.isEmpty()) {
            Vacio(l.getMessage("lblRogueNoCompletedRunsYet"))
            return
        }
        LazyColumn(Modifier.weight(1f).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(entradas) { e ->
                val resultado = RogueMeta.outcome(e)
                val color = when (resultado) {
                    RogueMeta.VICTORY -> Neo.Valido
                    RogueMeta.DEFEAT -> Neo.Peligro
                    else -> Neo.TextoSuave
                }
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(Neo.Panel)
                    .border(1.dp, Neo.Borde, RoundedCornerShape(10.dp)).padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(RogueMeta.headline(e), color = color, style = TextStyle(fontSize = 15.sp, fontWeight = FontWeight.Bold))
                    for (linea in RogueMeta.details(e)) {
                        Text(linea, color = Neo.TextoSuave, style = TextStyle(fontSize = 12.sp))
                    }
                    val efectos = e.activeEffects.joinToString(" · ") { RogueText.clean(it.displayText) }
                    if (efectos.isNotBlank()) Text(efectos, color = Neo.Acento, style = TextStyle(fontSize = 12.sp))
                }
            }
        }
    }
}

@Composable
private fun Ficha(
    titulo: String,
    texto: String,
    resaltada: Boolean = false,
    pie: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit,
) {
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(Neo.Panel)
        .border(1.dp, if (resaltada) Neo.Valido else Neo.Borde, RoundedCornerShape(10.dp)).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(RogueText.clean(titulo), color = Neo.Texto, style = TextStyle(fontSize = 15.sp, fontWeight = FontWeight.SemiBold))
        Text(RogueText.clean(texto), color = Neo.TextoSuave, style = TextStyle(fontSize = 13.sp))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp), content = pie)
    }
}
