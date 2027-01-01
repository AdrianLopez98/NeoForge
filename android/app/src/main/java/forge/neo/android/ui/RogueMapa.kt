package forge.neo.android.ui

import android.graphics.BitmapFactory
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import forge.gamemodes.rogue.RogueMetaProgress
import forge.gamemodes.rogue.RoguePlaneboundType
import forge.gamemodes.rogue.effect.DescensionLevel
import forge.gamemodes.rogue.effect.EndlessMode
import forge.gamemodes.rogue.path.NodeBazaar
import forge.gamemodes.rogue.path.NodeChest
import forge.gamemodes.rogue.path.NodeEvent
import forge.gamemodes.rogue.path.NodePlanebound
import forge.gamemodes.rogue.path.NodeSanctum
import forge.localinstance.skin.FSkinProp
import forge.neo.NeoText
import forge.neo.android.engine.DeckLoader
import forge.neo.android.engine.RogueBridge
import forge.neo.rogue.RogueMapModel
import forge.neo.rogue.RoguePathLayout
import forge.neo.rogue.RogueSession
import forge.neo.rogue.RogueText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/**
 * EL MAPA DE ROGUE COMMANDER (decision 718), FIEL AL DE FORGE como el del
 * escritorio (`RogueMapScreen`): `PathVisualizerPanel` y sus nodos.  Planos en
 * paneles de 270x260 con su carta en horizontal (250x180), el nombre y la vida
 * debajo; el resto, circulos de 75 con los iconos de Forge; marcos gris / verde
 * con su check / oro, flechas de 4, y los planos nuevos que se dan la vuelta uno
 * tras otro.  Donde va cada nodo lo dice `RoguePathLayout`, del jar.
 *
 * Las medidas de Forge son pixeles de 1080p.  Aqui se toman en dp y se escalan
 * con el ALTO de la pantalla (lo que manda en una tablet en horizontal), con
 * las mismas proporciones.  Si una fila no cabe a lo ancho, el mapa se desplaza
 * de lado, como en Forge.
 *
 * Tocar un nodo de la fila actual lo elige; la pulsacion larga en un plano lo
 * amplia (Forge lo hace con la rueda).
 */
@Composable
internal fun RogueMapa(
    onMazo: () -> Unit,
    onAbandonar: () -> Unit,
    onGuardar: () -> Unit,
    onInfo: (String) -> Unit,
) {
    val version = RogueBridge.version
    val run = RogueSession.inMemory() ?: return
    // build TIENE EFECTO, como en Forge: los planos vistos quedan revelados.
    val modelo = remember(version) { RogueMapModel.build(run) }
    val ocupado = RogueBridge.ocupado

    Column(Modifier.fillMaxSize()) {
        BarraDeEstado(run, onInfo)
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
            // La escala de Forge, por el ALTO; y si la fila mas ancha no cabe a lo
            // ancho, por el ancho (con lo que no quepa ni asi, se desplaza de lado).
            val anchoNatural = remember(run.path) {
                RoguePathLayout.layout(run.path, { i ->
                    if (run.path.getNode(i) is NodePlanebound) doubleArrayOf(PANEL_W.toDouble(), PANEL_H.toDouble())
                    else doubleArrayOf(CIRCULO.toDouble(), CIRCULO.toDouble())
                }, 0.0, 1.0).width().toFloat()
            }
            val s = minOf(maxHeight.value / 900f, maxWidth.value / anchoNatural.coerceAtLeast(1f)).coerceIn(0.42f, 1.15f)
            CaminoDeNodos(run, modelo, s, maxWidth.value, ocupado)
        }
        BarraDeAbajo(run, modelo, ocupado, onMazo, onAbandonar, onGuardar)
    }
}

// ----------------------------------------------------------------------
// La barra de arriba: comandante, vida, oro, ecos, creditos y rasgos
// ----------------------------------------------------------------------

@Composable
private fun BarraDeEstado(run: forge.gamemodes.rogue.RogueRun, onInfo: (String) -> Unit) {
    Column(Modifier.fillMaxWidth().background(Neo.Panel).padding(horizontal = 14.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)) {
        // En un movil de pie salta de linea en vez de cortar el nombre (24-11-2026).
        FilaAdaptable(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(run.commanderDisplay.name(), color = Neo.Texto,
                style = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.Bold),
                maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = if (LocalPantallaEstrecha.current) Modifier else Modifier.weight(1f, fill = false))
            Text(NeoText.get("rogue.life", run.currentLife, run.maxLife), color = Neo.Peligro, style = TextStyle(fontSize = 13.sp))
            Text(NeoText.get("rogue.gold", run.currentGold), color = Neo.Aviso, style = TextStyle(fontSize = 13.sp))
            Text(NeoText.get("rogue.echoes", RogueMetaProgress.getInstance().totalEchoes), color = Neo.Acento,
                style = TextStyle(fontSize = 13.sp))
            Text(NeoText.get("rogue.credits", run.removalCredits), color = Neo.TextoSuave, style = TextStyle(fontSize = 13.sp))
        }
        // Copias, no las listas vivas: al perder un duelo el hilo de la run gasta
        // el "revivir" del Aether mientras esto se repinta, y recorrer la lista
        // a la vez cerraba la app (Discord, 21-12-2026; decision 840, RogueLive).
        val efectos = remember(RogueBridge.version) {
            forge.neo.rogue.RogueLive.effects(run)
                .filter { it !is DescensionLevel && it !is EndlessMode }
        }
        val llevadas = remember(RogueBridge.version) { forge.neo.rogue.RogueLive.carryCards(run) }
        if (efectos.isNotEmpty() || run.descensionLevel > 0 || run.endlessLevel > 0 || llevadas.isNotEmpty()) {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (run.descensionLevel > 0) {
                    item {
                        Chip(NeoText.get("rogue.descension", run.descensionLevel), false) {
                            val t = (1..run.descensionLevel).mapNotNull { DescensionLevel.forLevel(it) }
                                .joinToString("\n") { it.level.toString() + ". " + RogueText.name(it) + ": " + it.description }
                            onInfo(RogueText.clean(t))
                        }
                    }
                }
                if (run.endlessLevel > 0) {
                    item {
                        Chip(NeoText.get("rogue.endless", run.endlessLevel), false) {
                            onInfo(RogueText.clean(EndlessMode.getModifiersDescription(run.endlessLevel)))
                        }
                    }
                }
                items(efectos) { e ->
                    Chip(RogueText.clean(e.uiDisplayText), false) { onInfo(RogueText.clean(forge.neo.rogue.RogueLive.describe(e, run))) }
                }
                if (llevadas.isNotEmpty()) {
                    item {
                        Chip(NeoText.get("rogue.carry", llevadas.size), false) {
                            onInfo(llevadas.joinToString("\n") { it.cardName() })
                        }
                    }
                }
            }
        }
    }
}

// ----------------------------------------------------------------------
// La barra de abajo (principio 12: lo destructivo a la izquierda)
// ----------------------------------------------------------------------

/**
 * El texto del mapa, en dp y no en sp: el mapa es un dibujo a escala (el de
 * Forge) y su letra tiene que crecer con el, no con la letra del sistema.  Con
 * la letra grande (1,3x, 24-11-2026) el nombre y la vida de un nodo se pisaban.
 */
@Composable
private fun mapaSp(dp: Float): androidx.compose.ui.unit.TextUnit =
    with(androidx.compose.ui.platform.LocalDensity.current) { dp.dp.toSp() }

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun BarraDeAbajo(
    run: forge.gamemodes.rogue.RogueRun,
    modelo: RogueMapModel,
    ocupado: Boolean,
    onMazo: () -> Unit,
    onAbandonar: () -> Unit,
    onGuardar: () -> Unit,
) {
    val actual = run.currentNode
    val secundarios: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit = {
        BotonPlano(NeoText.get("rogue.map.abandon"), habilitado = !ocupado, onPulsar = onAbandonar)
        BotonPlano(NeoText.get("rogue.map.deck"), habilitado = !ocupado, onPulsar = onMazo)
        Spacer(Modifier.weight(1f))
        val tiradas = modelo.pathCtx.remainingPlaneboundRerolls
        if (actual is NodePlanebound && tiradas > 0) {
            val hay = remember(RogueBridge.version) { RogueSession.planeboundRerollCandidates(run, actual).isNotEmpty() }
            BotonPlano(NeoText.get("rogue.map.rerollPlane", tiradas), habilitado = !ocupado && hay) {
                RogueBridge.tirarPlano()
            }
        }
        BotonPlano(NeoText.get("rogue.map.saveQuit"), habilitado = !ocupado, onPulsar = onGuardar)
    }
    val entrar: @Composable (Modifier) -> Unit = { m ->
        BotonGrande(
            if (actual == null) NeoText.get("rogue.map.noNode") else RogueMapModel.enterText(actual, modelo.pathCtx),
            habilitado = !ocupado && actual != null,
            modifier = m,
        ) { RogueBridge.entrarEnNodo() }
    }
    // En un movil de pie no cabe todo en una fila y el boton de entrar se
    // quedaba en una raya (24-11-2026): lo secundario arriba, saltando de
    // linea, y entrar debajo a todo el ancho.
    if (LocalPantallaEstrecha.current) {
        Column(
            Modifier.fillMaxWidth().background(Neo.Panel).padding(horizontal = 14.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            androidx.compose.foundation.layout.FlowRow(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) { secundarios() }
            entrar(Modifier.fillMaxWidth())
        }
        return
    }
    Row(
        Modifier.fillMaxWidth().background(Neo.Panel).padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        secundarios()
        entrar(Modifier)
    }
}

// ----------------------------------------------------------------------
// El camino (PathVisualizerPanel)
// ----------------------------------------------------------------------

private const val PANEL_W = 270f
private const val PANEL_H = 260f
private const val CIRCULO = 75f
private const val CARTA_W = 250f
private const val CARTA_H = 180f

private val ORO = Color(255, 215, 0)
private val VERDE = Color(0, 200, 0)
private val GRIS = Color(100, 100, 100)

@Composable
private fun CaminoDeNodos(
    run: forge.gamemodes.rogue.RogueRun,
    modelo: RogueMapModel,
    s: Float,
    anchoDisponible: Float,
    ocupado: Boolean,
) {
    val camino = run.path ?: return
    val donde = remember(RogueBridge.version, s, anchoDisponible) {
        RoguePathLayout.layout(camino, { i ->
            if (camino.getNode(i) is NodePlanebound) doubleArrayOf(PANEL_W * s.toDouble(), PANEL_H * s.toDouble())
            else doubleArrayOf(CIRCULO * s.toDouble(), CIRCULO * s.toDouble())
        }, anchoDisponible.toDouble(), s.toDouble())
    }
    val nodos = remember(modelo) { modelo.rows.flatten() }
    // Los planos que se ven por primera vez, en orden: se dan la vuelta de uno en uno.
    val aRevelar = remember(modelo) {
        nodos.filter { it.justRevealed() && !it.faceDown() && it.plane() != null }.map { it.index() }
    }
    val horizontal = rememberScrollState()
    val vertical = rememberScrollState()
    // Al entrar, hasta la fila actual (Forge no lo hace porque su panel vive
    // toda la run y se queda donde lo dejaste; aqui la pantalla se monta de nuevo).
    val filaActualY = nodos.filter { it.row() == modelo.currentRow }
        .mapNotNull { donde.bounds()[it.index()]?.y() }.minOrNull()
    val densidad = androidx.compose.ui.platform.LocalDensity.current
    LaunchedEffect(modelo.currentRow) {
        if (filaActualY != null) {
            vertical.scrollTo(with(densidad) { ((filaActualY - 40 * s).coerceAtLeast(0.0)).toFloat().dp.roundToPx() })
        }
    }
    Box(Modifier.fillMaxSize().horizontalScroll(horizontal).verticalScroll(vertical)) {
        Box(Modifier.size(donde.width().toFloat().coerceAtLeast(anchoDisponible).dp, donde.height().toFloat().dp)) {
            Canvas(Modifier.fillMaxSize()) { dibujarFlechas(camino, donde, s) }
            for (n in nodos) {
                val r = donde.bounds()[n.index()] ?: continue
                Box(Modifier.offset(r.x().toFloat().dp, r.y().toFloat().dp).size(r.width().toFloat().dp, r.height().toFloat().dp)) {
                    val seleccionado = n.index() == run.currentNodeIndex
                    if (n.node() is NodePlanebound) {
                        NodoPlano(n, s, seleccionado, ocupado, aRevelar.indexOf(n.index()))
                    } else {
                        NodoRedondo(n, s, seleccionado, ocupado)
                    }
                }
            }
        }
    }
}

/** `paintComponent`: del centro de abajo de un nodo al centro de arriba del siguiente. */
private fun DrawScope.dibujarFlechas(camino: forge.gamemodes.rogue.path.RoguePath, donde: RoguePathLayout.Result, s: Float) {
    val color = Neo.TextoSuave.copy(alpha = 0.7f)
    val grosor = (4 * s).dp.toPx()
    for (i in 0 until camino.nodeCount) {
        val de = donde.bounds()[i] ?: continue
        for (a in camino.getReachableNodeIndices(i)) {
            val hasta = donde.bounds()[a] ?: continue
            val x1 = de.centerX().toFloat().dp.toPx()
            val y1 = (de.y() + de.height()).toFloat().dp.toPx()
            val x2 = hasta.centerX().toFloat().dp.toPx()
            val y2 = hasta.y().toFloat().dp.toPx()
            if (kotlin.math.abs(x2 - x1) > (10 * s).dp.toPx()) {
                val medio = (y1 + y2) / 2
                val p = Path().apply { moveTo(x1, y1); cubicTo(x1, medio, x2, medio, x2, y2) }
                drawPath(p, color, style = Stroke(grosor))
            } else {
                drawLine(color, Offset(x1, y1), Offset(x2, y2), grosor)
            }
            val punta = (10 * s).dp.toPx()
            val angulo = kotlin.math.atan2((y2 - y1).toDouble(), (x2 - x1).toDouble())
            for (lado in listOf(-Math.PI / 6, Math.PI / 6)) {
                drawLine(color, Offset(x2, y2), Offset(
                    (x2 - punta * kotlin.math.cos(angulo + lado)).toFloat(),
                    (y2 - punta * kotlin.math.sin(angulo + lado)).toFloat()), grosor)
            }
        }
    }
}

/** `paintNodeBorder`: el marco, ENCIMA de todo (oro elegido, verde hecho, gris por hacer). */
private fun Modifier.marco(n: RogueMapModel.Node, seleccionado: Boolean, s: Float, redondo: Boolean): Modifier =
    this.drawWithContent {
        drawContent()
        val (color, ancho) = when {
            seleccionado -> ORO to 4f
            n.completed() -> VERDE to 2f
            else -> GRIS to 2f
        }
        val m = (5 * s).dp.toPx()
        val trazo = Stroke((ancho * s).dp.toPx().coerceAtLeast(1.5f))
        if (redondo) {
            drawCircle(color, radius = size.minDimension / 2 - m, style = trazo)
        } else {
            drawRoundRect(color, Offset(m, m), Size(size.width - 2 * m, size.height - 2 * m),
                CornerRadius((5 * s).dp.toPx()), style = trazo)
        }
        if (n.completed()) {
            // paintCompletionCheckmark
            val d = (25 * s).dp.toPx()
            val cx = size.width - (35 * s).dp.toPx() + d / 2
            val cy = (10 * s).dp.toPx() + d / 2
            drawCircle(Color(0, 200, 0, 230), d / 2, Offset(cx, cy))
            val bx = size.width - (32 * s).dp.toPx()
            val by = (13 * s).dp.toPx()
            val u = s.dp.toPx()
            val check = Path().apply {
                moveTo(bx + 5 * u, by + 11 * u); lineTo(bx + 9 * u, by + 15 * u); lineTo(bx + 18 * u, by + 7 * u)
            }
            drawPath(check, Color.White, style = Stroke(2 * u))
        }
    }

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun NodoPlano(n: RogueMapModel.Node, s: Float, seleccionado: Boolean, ocupado: Boolean, turno: Int) {
    val pb = n.node() as NodePlanebound
    val plano = n.plane()
    val breve = remember(plano) { plano?.let { DeckLoader.retratarCarta(it) } }
    // Boca abajo hasta que le toque darse la vuelta (flipToReveal).
    var bocaArriba by remember(n.index(), n.faceDown()) { mutableStateOf(!n.faceDown() && turno < 0 && plano != null) }
    val giro = remember(n.index()) { Animatable(1f) }
    LaunchedEffect(n.index(), turno) {
        if (turno >= 0 && !bocaArriba) {
            delay(300L + 150L * turno)
            runCatching {
                forge.sound.SoundSystem.instance.play(forge.sound.SoundEffectType.FlipCard,
                    forge.sound.SoundEffectType.FlipCard.isSynced)
            }
            giro.animateTo(0f, tween(150, easing = LinearEasing))
            bocaArriba = true
            giro.animateTo(1f, tween(150, easing = LinearEasing))
        }
    }
    val nombre = if (bocaArriba) pb.roguePlanebound.planeboundName() else "???"
    Box(
        Modifier
            .fillMaxSize()
            .graphicsLayer { scaleX = giro.value.coerceAtLeast(0.01f) }
            .marco(n, seleccionado, s, redondo = false)
            .combinedClickable(
                enabled = true,
                onClick = { if (n.selectable() && !ocupado) RogueBridge.elegirNodo(n.index()) },
                onLongClick = { if (bocaArriba && breve != null) Zoom.mostrar(breve) },
            ),
    ) {
        // La carta (o la funda), girada 90 grados, en 250x180.
        Box(Modifier.offset((10 * s).dp, (10 * s).dp).size((CARTA_W * s).dp, (CARTA_H * s).dp),
            contentAlignment = Alignment.Center) {
            val alto = CARTA_H * s
            if (bocaArriba && breve != null) {
                CardFace(breve, Modifier.requiredSize(alto.dp, (alto * 7f / 5f).dp).graphicsLayer { rotationZ = 90f },
                    esquina = 6.dp)
            } else {
                // La funda 18 de Forge (FACE_DOWN_PLANE_SLEEVE_INDEX), leida fuera
                // del hilo de interfaz: la primera vez hay que mirar las hojas.
                val opcion by produceState<Personalizacion.Opcion?>(null) {
                    value = withContext(Dispatchers.IO) { Personalizacion.fundaDeRival(18) }
                }
                val funda = imagenDeOpcion(opcion, 500)
                if (funda != null) {
                    Image(funda, null, Modifier.requiredSize(alto.dp, (alto * 500f / 360f).dp)
                        .graphicsLayer { rotationZ = 90f }, contentScale = ContentScale.FillBounds)
                } else {
                    Box(Modifier.fillMaxSize().background(Neo.Panel))
                }
            }
        }
        // El nombre, con la estrella de elite o el veneno del jefe.
        Row(
            Modifier.offset((10 * s).dp, (195 * s).dp).size((CARTA_W * s).dp, (20 * s).dp),
            horizontalArrangement = Arrangement.spacedBy((2 * s).dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            when (pb.planeboundType) {
                RoguePlaneboundType.ELITE -> IconoDeForge(FSkinProp.IMG_STAR_FILLED, (16 * s), "★")
                RoguePlaneboundType.BOSS -> IconoDeForge(FSkinProp.IMG_POISON, (18 * s), "☠")
                else -> {}
            }
            // Sin el alto de la fila: con la escala pequenya (un movil en
            // horizontal, 24-11-2026) la fila mide menos que una linea del
            // tamanyo minimo y cortaba el pie de las letras ("Visionarv").
            Text(nombre, color = Neo.Texto, style = TextStyle(fontSize = mapaSp((13 * s).coerceAtLeast(9f))),
                maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.wrapContentHeight(unbounded = true))
        }
        // La vida, con las llamas (Wrathful) y los pentagramas (Cursed).
        Row(
            Modifier.offset((10 * s).dp, (220 * s).dp).size((CARTA_W * s).dp, (20 * s).dp),
            horizontalArrangement = Arrangement.spacedBy((2 * s).dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            repeat(pb.wrathfulCount) { IconoLlama(s) }
            repeat(pb.cursedCount) { IconoPentagrama(s) }
            Text(NeoText.get("rogue.node.life", n.planeboundLife()), color = Neo.Texto,
                style = TextStyle(fontSize = mapaSp((14 * s).coerceAtLeast(10f)), fontWeight = FontWeight.Bold),
                modifier = Modifier.padding(start = (6 * s).dp).wrapContentHeight(unbounded = true))
        }
    }
}

@Composable
private fun NodoRedondo(n: RogueMapModel.Node, s: Float, seleccionado: Boolean, ocupado: Boolean) {
    val nodo = n.node()
    Box(
        Modifier
            .fillMaxSize()
            .marco(n, seleccionado, s, redondo = true)
            .combinedClickableSimple { if (n.selectable() && !ocupado) RogueBridge.elegirNodo(n.index()) },
        contentAlignment = Alignment.Center,
    ) {
        when (nodo) {
            is NodeSanctum -> Text("♥", color = Color(220, 53, 69),
                style = TextStyle(fontSize = mapaSp(35 * s), fontFamily = FontFamily.Serif),
                modifier = Modifier.offset(y = (3 * s).dp))
            is NodeBazaar -> IconoMoneda(s)
            is NodeChest -> IconoCofre(s)
            is NodeEvent -> IconoPergamino(s)
            else -> {}
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
private fun Modifier.combinedClickableSimple(onClick: () -> Unit): Modifier =
    this.combinedClickable(onClick = onClick)

// ----------------------------------------------------------------------
// Los dibujos de Forge (NodePlaneboundPanel y los nodos redondos)
// ----------------------------------------------------------------------

@Composable
private fun IconoLlama(s: Float) {
    Canvas(Modifier.size((14 * s).dp, (18 * s).dp)) {
        val w = size.width
        val h = size.height
        val cx = w / 2
        val fuera = Path().apply {
            moveTo(cx, 0f)
            cubicTo(cx + w * 0.1f, h * 0.2f, cx + w * 0.55f, h * 0.4f, cx + w * 0.45f, h * 0.7f)
            cubicTo(cx + w * 0.35f, h * 0.9f, cx + w * 0.1f, h, cx, h)
            cubicTo(cx - w * 0.1f, h, cx - w * 0.35f, h * 0.9f, cx - w * 0.45f, h * 0.7f)
            cubicTo(cx - w * 0.55f, h * 0.4f, cx - w * 0.1f, h * 0.2f, cx, 0f)
        }
        drawPath(fuera, Color(255, 80, 0))
        val dentro = Path().apply {
            moveTo(cx, h * 0.3f)
            cubicTo(cx + w * 0.05f, h * 0.45f, cx + w * 0.25f, h * 0.55f, cx + w * 0.2f, h * 0.75f)
            cubicTo(cx + w * 0.1f, h * 0.9f, cx, h * 0.95f, cx, h * 0.95f)
            cubicTo(cx, h * 0.95f, cx - w * 0.1f, h * 0.9f, cx - w * 0.2f, h * 0.75f)
            cubicTo(cx - w * 0.25f, h * 0.55f, cx - w * 0.05f, h * 0.45f, cx, h * 0.3f)
        }
        drawPath(dentro, Color(255, 200, 50))
    }
}

@Composable
private fun IconoPentagrama(s: Float) {
    Canvas(Modifier.size((14 * s).dp, (18 * s).dp)) {
        val cx = size.width / 2
        val cy = size.height / 2
        val r = size.height / 2 - s.dp.toPx()
        val px = FloatArray(5)
        val py = FloatArray(5)
        for (i in 0 until 5) {
            val a = Math.PI / 2 + i * 2 * Math.PI / 5
            px[i] = (cx + r * kotlin.math.cos(a)).toFloat()
            py[i] = (cy - r * kotlin.math.sin(a)).toFloat()
        }
        val orden = intArrayOf(0, 2, 4, 1, 3)
        val estrella = Path().apply {
            fillType = PathFillType.NonZero
            moveTo(px[orden[0]], py[orden[0]])
            for (i in 1 until 5) lineTo(px[orden[i]], py[orden[i]])
            close()
        }
        drawPath(estrella, Color(80, 10, 120))
        for (i in 0 until 5) {
            val j = (i + 2) % 5
            drawLine(Color(200, 130, 255), Offset(px[i], py[i]), Offset(px[j], py[j]), 1.5f * s.dp.toPx())
        }
    }
}

@Composable
private fun IconoMoneda(s: Float) {
    Box(Modifier.size((30 * s).dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            drawCircle(Color(255, 215, 0))
            drawCircle(Color(218, 165, 32), radius = size.minDimension / 2 - (5 * s).dp.toPx(),
                style = Stroke((3 * s).dp.toPx()))
        }
        Text("$", color = Color(139, 90, 0), style = TextStyle(fontSize = mapaSp(15 * s), fontWeight = FontWeight.Bold))
    }
}

@Composable
private fun IconoCofre(s: Float) {
    Canvas(Modifier.size((32 * s).dp, (26 * s).dp)) {
        val u = s.dp.toPx()
        val ancho = 32 * u
        val alto = ancho * 0.7f
        val cx = size.width / 2
        val cy = size.height / 2
        drawRoundRect(Color(139, 90, 43), Offset(cx - ancho / 2, cy - alto / 2), Size(ancho, alto), CornerRadius(4 * u))
        drawRect(Color(255, 215, 0), Offset(cx - 6 * u, cy - 9 * u), Size(12 * u, 18 * u))
        drawCircle(Color.Black, 3 * u, Offset(cx, cy + u))
        drawLine(Color(80, 50, 20), Offset(cx - ancho / 2, cy), Offset(cx + ancho / 2, cy), 2 * u)
    }
}

@Composable
private fun IconoPergamino(s: Float) {
    Box(Modifier.size((36 * s).dp, (36 * s).dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val u = s.dp.toPx()
            val ancho = 32 * u
            val alto = ancho * 0.8f
            val cx = size.width / 2
            val cy = size.height / 2
            drawRoundRect(Color(245, 222, 179), Offset(cx - ancho / 2, cy - alto / 2), Size(ancho, alto), CornerRadius(2.5f * u))
            drawRect(Color(210, 180, 140), Offset(cx - ancho / 2 - 2 * u, cy - alto / 2 - 5 * u), Size(ancho + 4 * u, 8 * u))
            drawRect(Color(210, 180, 140), Offset(cx - ancho / 2 - 2 * u, cy + alto / 2 - 3 * u), Size(ancho + 4 * u, 8 * u))
            drawRoundRect(Color(210, 180, 140), Offset(cx - ancho / 2, cy - alto / 2), Size(ancho, alto),
                CornerRadius(2.5f * u), style = Stroke(2 * u))
        }
        Text("?", color = Color(139, 69, 19), style = TextStyle(fontSize = mapaSp(22 * s), fontWeight = FontWeight.Bold))
    }
}

/**
 * Un icono de la skin de Forge (la estrella de elite, el veneno del jefe),
 * recortado de su hoja por las coordenadas de `FSkinProp`, como el escritorio
 * (`KeywordIcon`).  Si no se puede leer, el caracter de respaldo.
 */
@Composable
private fun IconoDeForge(prop: FSkinProp, lado: Float, respaldo: String) {
    val imagen by produceState<ImageBitmap?>(ICONOS[prop], prop) {
        if (value == null) {
            value = withContext(Dispatchers.IO) { recortar(prop) }?.also { ICONOS[prop] = it }
        }
    }
    val img = imagen
    if (img != null) {
        Image(img, null, Modifier.size(lado.dp).offset(y = (-2.5f * lado / 16f).dp))
    } else {
        Text(respaldo, color = Neo.Aviso, style = TextStyle(fontSize = lado.sp))
    }
}

private val ICONOS = java.util.concurrent.ConcurrentHashMap<FSkinProp, ImageBitmap>()

private fun recortar(prop: FSkinProp): ImageBitmap? = runCatching {
    val c = prop.coords ?: return null
    val f = java.io.File(forge.localinstance.properties.ForgeConstants.DEFAULT_SKINS_DIR, prop.type.filename)
    if (!f.isFile || c.size < 4) return null
    val hoja = BitmapFactory.decodeFile(f.path) ?: return null
    if (c[0] + c[2] > hoja.width || c[1] + c[3] > hoja.height) return null
    android.graphics.Bitmap.createBitmap(hoja, c[0], c[1], c[2], c[3]).asImageBitmap()
}.getOrNull()
