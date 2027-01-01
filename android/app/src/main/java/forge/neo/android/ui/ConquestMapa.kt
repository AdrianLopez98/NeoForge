package forge.neo.android.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import forge.game.GameType
import forge.neo.NeoText
import forge.neo.android.engine.ConquestBridge
import forge.neo.conquest.ConquestMapView
import forge.neo.conquest.ConquestMapView.Place
import forge.neo.conquest.ConquestMapView.State
import forge.util.Localizer
import kotlinx.coroutines.launch

private val ORO = Color(0xFFE3B954)
private val ORO_APAGADO = Color(0xFFA98A3E)

/**
 * EL MAPA DE UN PLANO (decision 870), con el reparto del escritorio
 * (`ConquestMapScreen`): las regiones seguidas de izquierda a derecha, cada una
 * sobre su ilustracion, y sus casillas encima.  Niebla, abierta (borde azul) y
 * conquistada (oro, con su sello).  Tocar una abierta lleva alli a tu
 * planeswalker; a quien te enfrentas y "Luchar", a la derecha, o debajo con la
 * pantalla de pie.
 *
 * El alto de las casillas sale del alto que haya, para no tener que desplazar en
 * las dos direcciones; si ni con la minima cabe, se desplaza tambien hacia abajo.
 */
@Composable
internal fun ConquestMapa(mapa: ConquestBridge.Mapa, onVolver: () -> Unit) {
    val dePie = LocalPantallaEstrecha.current
    FondoDeConquista(mapa.fondos.getOrNull(mapa.v.at().region())) {
        Column(Modifier.fillMaxSize()) {
            CabeceraDeModo(mapa.v.plane(), NeoText.get("conquest.progress", mapa.v.conquered(), mapa.v.total()),
                onVolver = onVolver, compacta = true) {
                if (!dePie) Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { Puertas() }
                Spacer(Modifier.width(8.dp))
                Monedero(mapa.v.emblems(), mapa.v.shards())
            }
            if (dePie) {
                Tablero(mapa, Modifier.weight(1f).fillMaxWidth())
                AquiDePie(mapa)
                androidx.compose.foundation.layout.Box(Modifier.fillMaxWidth().background(Neo.Panel)
                    .padding(start = 12.dp, end = 12.dp, bottom = 8.dp)) {
                    FilaQueSaltaFila(Modifier.fillMaxWidth(), alFinal = false) { Puertas() }
                }
            } else {
                Row(Modifier.weight(1f).fillMaxWidth()) {
                    Tablero(mapa, Modifier.weight(1f).fillMaxHeight())
                    AquiAlLado(mapa, Modifier.width(if (LocalPantallaCorta.current) 268.dp else 320.dp).fillMaxHeight())
                }
            }
        }
    }
}

@Composable
private fun RowScope.Puertas() {
    val libre = !ConquestBridge.ocupado
    BotonPlano(NeoText.get("conquest.door.party"), libre) { ConquestBridge.abrirGrupo() }
    BotonPlano(NeoText.get("conquest.door.cards"), libre) { ConquestBridge.abrirColeccion() }
    BotonPlano(NeoText.get("conquest.door.aether"), libre) { ConquestBridge.abrirElEter() }
    BotonPlano(NeoText.get("conquest.door.planes"), libre) { ConquestBridge.abrirPlanos() }
    BotonPlano(NeoText.get("conquest.door.stats"), libre) { ConquestBridge.abrirEstadisticas() }
}

// ----------------------------------------------------------------------
// El tablero
// ----------------------------------------------------------------------

/** Las medidas del tablero, en dp.  Todo sale del alto de una casilla. */
private class Medidas(v: ConquestMapView, ancho: Float, alto: Float) {
    val borde = 10f
    val aire = 12f
    val hueco = 16f
    val rotulo = (alto * 0.13f).coerceIn(34f, 90f)
    private val porAlto = ((alto - 2 * borde - rotulo - 2 * aire - hueco * (v.cols() - 1)) / v.cols()).coerceIn(58f, 170f)
    // De pie manda el ancho: que quepa UNA region entera, con las casillas mas
    // altas que anchas si hace falta.  Tumbado nunca llega a mandar.
    private val porAncho = ((ancho - 2 * borde - 2 * aire - hueco * (v.rows() - 1)) / v.rows()).coerceAtLeast(96f)
    val tw = minOf(porAlto * 1.42f, porAncho)
    val th = minOf(porAlto, tw * 1.3f)
    val regionW = v.rows() * tw + (v.rows() - 1) * hueco + 2 * aire
    val regionH = rotulo + 2 * aire + v.cols() * th + (v.cols() - 1) * hueco
    private val todo = 2 * borde + v.regions().size * regionW + (v.regions().size - 1) * hueco / 2
    val anchoTotal = maxOf(ancho, todo)
    val altoTotal = maxOf(alto, regionH + 2 * borde)
    private val x0 = maxOf(0f, (ancho - todo) / 2) + borde
    val y0 = maxOf(0f, (alto - regionH - 2 * borde) / 2) + borde

    fun regionX(r: Int) = x0 + r * (regionW + hueco / 2)
    fun x(p: Place) = regionX(p.region()) + aire + p.row() * (tw + hueco)
    fun y(p: Place) = y0 + rotulo + aire + p.col() * (th + hueco)
}

/** El mapa es un dibujo a escala: su letra crece con el, no con la del sistema. */
@Composable
private fun letra(dp: Float): TextUnit = with(LocalDensity.current) { dp.dp.toSp() }

@Composable
private fun Tablero(mapa: ConquestBridge.Mapa, modifier: Modifier) {
    val v = mapa.v
    val lado = rememberScrollState()
    val abajo = rememberScrollState()
    val densidad = LocalDensity.current
    var puesto by remember(v.plane()) { mutableStateOf(false) }
    // El camino va siempre de izquierda a derecha, tambien en arabe: con las
    // coordenadas espejadas las lineas no unirian las casillas.
    MesaSinEspejar {
        BoxWithConstraints(modifier) {
            val m = remember(v.plane(), maxWidth, maxHeight) { Medidas(v, maxWidth.value, maxHeight.value) }
            val vista = maxWidth.value
            LaunchedEffect(v.at(), m) {
                val a = with(densidad) { (m.x(v.at()) + m.tw / 2 - vista / 2).coerceAtLeast(0f).dp.roundToPx() }
                if (puesto) {
                    // Solo se mueve la vista si te sales de ella.
                    val desde = with(densidad) { lado.value.toDp().value }
                    if (m.x(v.at()) < desde || m.x(v.at()) + m.tw > desde + vista) lado.animateScrollTo(a)
                } else {
                    puesto = true
                    lado.scrollTo(a)
                }
            }
            Box(Modifier.fillMaxSize().horizontalScroll(lado).verticalScroll(abajo)) {
                Box(Modifier.size(m.anchoTotal.dp, m.altoTotal.dp)) {
                    v.regions().forEachIndexed { r, region ->
                        SueloDeRegion(region, mapa.fondos[r], m,
                            Modifier.absoluteOffset(m.regionX(r).dp, m.y0.dp).size(m.regionW.dp, m.regionH.dp))
                    }
                    Caminos(v, m)
                    for (c in v.cells()) {
                        Casilla(c, mapa.caras[c.place()], c.place() == v.at(), c.place() in ConquestBridge.recien, m,
                            Modifier.absoluteOffset(m.x(c.place()).dp, m.y(c.place()).dp).size(m.tw.dp, m.th.dp))
                    }
                    TuPlaneswalker(mapa, m)
                }
            }
        }
    }
}

@Composable
private fun SueloDeRegion(region: ConquestMapView.Region, fondo: String, m: Medidas, modifier: Modifier) {
    val forma = RoundedCornerShape(8.dp)
    Box(modifier.clip(forma).border(1.5.dp, if (region.done()) Color(0xFF8A7236) else Neo.Borde, forma)) {
        Recorte(fondo, Modifier.fillMaxSize())
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(
            0f to Color(0x33101C1C), 0.17f to Color(0x9E10151C), 0.24f to Color(0xBD10151C), 1f to Color(0xCC10151C))))
        Row(
            Modifier.fillMaxWidth().height(m.rotulo.dp).padding(horizontal = 12.dp, vertical = 4.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            Text(region.name(), color = Color(0xFFF4F6FA), maxLines = 1, overflow = TextOverflow.Ellipsis,
                style = TextStyle(fontSize = letra((m.th * 0.17f).coerceIn(15f, 22f)), fontWeight = FontWeight.Bold),
                modifier = Modifier.weight(1f, fill = false))
            region.colours()?.let { c ->
                if (!c.isColorless) {
                    Spacer(Modifier.width(8.dp))
                    IdentidadDeColor(c.color.toInt(), Modifier.padding(bottom = 3.dp), tamano = 14.dp)
                }
            }
            Spacer(Modifier.width(10.dp))
            Text("${region.conquered()} / ${region.total()}", color = if (region.done()) ORO else Color(0xFFC6D0DD),
                maxLines = 1, softWrap = false, style = TextStyle(fontSize = letra(14f), fontWeight = FontWeight.SemiBold))
        }
    }
}

/** Entre dos vecinas si al menos una es tuya; en oro si lo son las dos. */
@Composable
private fun Caminos(v: ConquestMapView, m: Medidas) {
    val estado = remember(v) { v.cells().associate { it.place() to it.state() } }
    Canvas(Modifier.fillMaxSize()) {
        fun une(a: Place, b: Place, deLado: Boolean) {
            val ea = estado[a] ?: return
            val eb = estado[b] ?: return
            if (ea != State.WON && eb != State.WON) return
            val ganadas = ea == eb
            val desde = if (deLado) Offset(m.x(a) + m.tw, m.y(a) + m.th / 2) else Offset(m.x(a) + m.tw / 2, m.y(a) + m.th)
            val hasta = if (deLado) Offset(m.x(b), m.y(b) + m.th / 2) else Offset(m.x(b) + m.tw / 2, m.y(b))
            drawLine(if (ganadas) ORO_APAGADO else Neo.Acento, desde * density, hasta * density, 3.dp.toPx(), StrokeCap.Round,
                if (ganadas) null else PathEffect.dashPathEffect(floatArrayOf(2.dp.toPx(), 6.dp.toPx())))
        }
        for (c in v.cells()) {
            val p = c.place()
            une(p, if (p.row() + 1 < v.rows()) Place(p.region(), p.row() + 1, p.col()) else Place(p.region() + 1, 0, p.col()), true)
            une(p, Place(p.region(), p.row(), p.col() + 1), false)
        }
    }
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun Casilla(c: ConquestMapView.Cell, cara: CardBrief?, aqui: Boolean, recien: Boolean, m: Medidas, modifier: Modifier) {
    val forma = RoundedCornerShape(6.dp)
    if (c.state() == State.FOG) {
        Box(modifier.clip(forma).background(Brush.linearGradient(listOf(Color(0xB80A0D12), Color(0x61121820))))
            .border(1.dp, Color(0x3878889C), forma))
        return
    }
    val ganada = c.state() == State.WON
    // Lo que acaba de cambiar: el sello cae y las nuevas se destapan.
    val entra = remember(c.state()) { Animatable(if (recien) 0f else 1f) }
    LaunchedEffect(c.state()) { if (entra.value < 1f) entra.animateTo(1f, tween(if (ganada) 420 else 450, if (ganada) 250 else 500)) }
    Box(modifier.graphicsLayer { alpha = if (ganada) 1f else 0.15f + 0.85f * entra.value }) {
        Box(
            Modifier
                .fillMaxSize()
                .clip(forma)
                .combinedClickable(
                    onLongClick = { if (cara != null) Zoom.mostrar(cara) },
                    onClick = { if (!aqui) ConquestBridge.ir(c.place()) },
                )
                .border(if (aqui) 2.5.dp else 2.dp, if (aqui) Color.White else if (ganada) ORO_APAGADO else Neo.Acento, forma),
        ) {
            Recorte(cara?.imageKey.orEmpty(), Modifier.fillMaxSize())
            Text(
                c.name(), color = Color(0xFFF4F6FA), maxLines = 2, overflow = TextOverflow.Ellipsis,
                style = TextStyle(fontSize = letra((m.th * 0.115f).coerceIn(9.5f, 14f)), fontWeight = FontWeight.SemiBold,
                    lineHeight = letra((m.th * 0.135f).coerceIn(11f, 17f))),
                modifier = Modifier
                    .align(AbsoluteAlignment.BottomLeft)
                    .fillMaxWidth()
                    .background(Brush.verticalGradient(0f to Color.Transparent, 0.55f to Color(0xEB0B0E13)))
                    .padding(start = 7.dp, top = 12.dp, end = if (ganada) 26.dp else 7.dp, bottom = 5.dp),
            )
            Text(
                deQueVa(c.variants()), color = Color(0xFFC6D0DD), maxLines = 1,
                style = TextStyle(fontSize = letra((m.th * 0.10f).coerceIn(8.5f, 11f))),
                modifier = Modifier.align(AbsoluteAlignment.TopLeft).padding(5.dp).clip(RoundedCornerShape(4.dp))
                    .background(Color(0xD10B0E13)).padding(horizontal = 6.dp, vertical = 2.dp),
            )
        }
        if (ganada) {
            Box(
                Modifier
                    .align(AbsoluteAlignment.BottomRight)
                    .padding(5.dp)
                    .size(19.dp)
                    .graphicsLayer {
                        val e = 1f + 2.2f * (1f - entra.value)
                        scaleX = e
                        scaleY = e
                        alpha = entra.value
                    }
                    .clip(CircleShape)
                    .background(Color(0xFFC79A3C))
                    .border(1.dp, Color(0xFF3A2C0E), CircleShape),
                contentAlignment = Alignment.Center,
            ) { Icono(IconosDeConquista.VISTO, Color(0xFF2A1F08), 11.dp, grosor = 2f) }
        }
    }
}

/** Tu planeswalker, en la esquina de arriba de la casilla y medio fuera: no tapa ni la cara ni el nombre. */
@Composable
private fun TuPlaneswalker(mapa: ConquestBridge.Mapa, m: Medidas) {
    val d = (m.th * 0.42f).coerceIn(28f, 50f)
    val x by animateDpAsState((m.x(mapa.v.at()) + m.tw - d * 0.72f).dp, tween(420), label = "x")
    val y by animateDpAsState((m.y(mapa.v.at()) - d * 0.28f).dp, tween(420), label = "y")
    Recorte(mapa.planeswalker.imageKey, Modifier.absoluteOffset(x, y).size(d.dp).clip(CircleShape).border(2.dp, Color.White, CircleShape))
}

/** De que va la batalla, en una palabra: en la casilla y en el boton de luchar (decision 887).  Siempre hay una. */
private fun deQueVa(variantes: Set<GameType>): String =
    if (variantes.isEmpty()) NeoText.get("conquest.format.none")
    else nombreDeVariante(if (GameType.Commander in variantes) GameType.Commander else variantes.first())

internal fun nombreDeVariante(v: GameType): String {
    val l = Localizer.getInstance()
    return when (v) {
        GameType.Commander -> l.getMessage("lblCommander")
        GameType.Vanguard -> l.getMessage("lblVanguard")
        GameType.Planeswalker -> l.getMessage("lblPlaneswalker")
        GameType.Planechase -> l.getMessage("lblPlanechase")
        else -> v.toString()
    }
}

private fun queHaceLaVariante(v: GameType): String {
    val l = Localizer.getInstance()
    return when (v) {
        GameType.Commander -> NeoText.get("conquest.format.commander")
        GameType.Vanguard -> l.getMessage("lblVanguardDesc")
        GameType.Planeswalker -> NeoText.get("conquest.format.planeswalker")
        GameType.Planechase -> l.getMessage("lblPlanechaseDesc")
        else -> ""
    }
}

// ----------------------------------------------------------------------
// A quien te enfrentas y con que
// ----------------------------------------------------------------------

@Composable
private fun AquiAlLado(mapa: ConquestBridge.Mapa, modifier: Modifier) {
    val c = mapa.aqui
    Column(modifier.background(Color(0xD91B212A))) {
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(9.dp),
        ) {
            Column {
                Text(mapa.v.regions()[c.place().region()].name().uppercase(), color = ORO,
                    style = TextStyle(fontSize = 10.sp, fontWeight = FontWeight.Bold), maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(c.name(), color = Neo.Texto, style = TextStyle(fontSize = 17.sp, fontWeight = FontWeight.Bold))
            }
            RetratoDelRival(mapa, Modifier.fillMaxWidth().aspectRatio(1.9f))
            Detalles(mapa)
            TuMazo(mapa)
        }
        Box(Modifier.fillMaxWidth().padding(10.dp)) { BotonDeLuchar(mapa, Modifier.fillMaxWidth()) }
    }
}

/** De pie: lo justo para decidir, y el resto al tocarlo. */
@Composable
private fun AquiDePie(mapa: ConquestBridge.Mapa) {
    val c = mapa.aqui
    var abierto by remember { mutableStateOf(false) }
    Column(
        Modifier.fillMaxWidth().background(Neo.Panel).padding(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(Modifier.fillMaxWidth().clickable { abierto = !abierto }, verticalAlignment = Alignment.CenterVertically) {
            RetratoDelRival(mapa, Modifier.width(118.dp).height(72.dp))
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(c.name(), color = Neo.Texto, maxLines = 2, overflow = TextOverflow.Ellipsis,
                    style = TextStyle(fontSize = 15.sp, fontWeight = FontWeight.Bold))
                Text(listOfNotNull(c.opponent(), deQueVa(c.variants()))
                    .joinToString(" · "),
                    color = Neo.TextoSuave, maxLines = 1, overflow = TextOverflow.Ellipsis, style = TextStyle(fontSize = 12.sp))
            }
            Text(if (abierto) "▾" else "▴", color = Neo.TextoSuave, style = TextStyle(fontSize = 18.sp),
                modifier = Modifier.padding(horizontal = 6.dp))
        }
        if (abierto) {
            Column(Modifier.fillMaxWidth().height(170.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)) { Detalles(mapa) }
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(Modifier.weight(1f)) { TuMazo(mapa) }
            BotonDeLuchar(mapa, Modifier)
        }
    }
}

@Composable
private fun BotonDeLuchar(mapa: ConquestBridge.Mapa, modifier: Modifier) {
    BotonGrande(NeoText.get("conquest.fight") + " · " + deQueVa(mapa.aqui.variants()), modifier = modifier,
        habilitado = !ConquestBridge.ocupado && mapa.v.lead().problem() == null) { ConquestBridge.luchar() }
}

@Composable
private fun RetratoDelRival(mapa: ConquestBridge.Mapa, modifier: Modifier) {
    val cara = mapa.caras[mapa.v.at()]
    Box(modifier.clip(RoundedCornerShape(8.dp)).border(1.dp, Neo.Borde, RoundedCornerShape(8.dp))
        .then(if (cara != null) Modifier.clickable { Zoom.mostrar(cara) } else Modifier)) {
        Recorte(cara?.imageKey.orEmpty(), Modifier.fillMaxSize())
        if (cara == null) Text("?", color = Neo.TextoSuave, modifier = Modifier.align(Alignment.Center),
            style = TextStyle(fontSize = 30.sp, fontWeight = FontWeight.Bold))
    }
}

@Composable
private fun Detalles(mapa: ConquestBridge.Mapa) {
    val c = mapa.aqui
    val rival = c.opponent()
    if (mapa.caras[c.place()] == null) {
        Text(NeoText.get("conquest.unknownRival"), color = Neo.TextoSuave, style = TextStyle(fontSize = 13.sp))
    } else if (!rival.isNullOrBlank()) {
        Text(rival, color = Neo.Texto, style = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.SemiBold))
    }
    if (c.wins() + c.losses() > 0) {
        Text(NeoText.get("conquest.record", c.wins(), c.losses()), color = Neo.TextoSuave, style = TextStyle(fontSize = 12.sp))
    }
    for (v in c.variants()) Apartado(nombreDeVariante(v), queHaceLaVariante(v))
    // Forge lo baraja en el mazo; sin decirlo parecia que se habia perdido (decision 887).
    if (c.variants().isEmpty()) Apartado(NeoText.get("conquest.format.none"), NeoText.get("conquest.format.none.desc"))
    else if (GameType.Commander !in c.variants()) {
        Text(NeoText.get("conquest.format.none.desc"), color = Neo.TextoSuave, style = TextStyle(fontSize = 13.sp))
    }
    c.portal()?.let { Apartado(NeoText.get("conquest.portal"), NeoText.get("conquest.portal.desc", it)) }
    Apartado(NeoText.get("conquest.reward"),
        NeoText.get(if (c.state() == State.WON) "conquest.reward.again" else "conquest.reward.first"))
}

@Composable
private fun Apartado(titulo: String, texto: String) {
    Column {
        Text(titulo, color = ORO, style = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.Bold))
        Text(texto, color = Color(0xFFC6D0DD), style = TextStyle(fontSize = 13.sp, lineHeight = 17.sp))
    }
}

/** Tu comandante y su mazo: tocarlo lo abre en el editor. */
@Composable
private fun TuMazo(mapa: ConquestBridge.Mapa) {
    val l = mapa.v.lead()
    val forma = RoundedCornerShape(8.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .clip(forma)
            .background(Color(0x990B0E13))
            .border(1.dp, if (l.problem() == null) Neo.Borde else Neo.Aviso, forma)
            .clickable(enabled = !ConquestBridge.ocupado) {
                ConquestBridge.editarMazo(l.card().name) { ConquestBridge.volverAlMapa() }
            }
            .padding(7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Recorte(mapa.lider.imageKey, Modifier.width(52.dp).height(38.dp).clip(RoundedCornerShape(5.dp)))
        Spacer(Modifier.width(8.dp))
        Column(Modifier.weight(1f)) {
            Text(mapa.lider.nombre, color = Neo.Texto, maxLines = 1, overflow = TextOverflow.Ellipsis,
                style = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.SemiBold))
            Text(if (l.problem() == null) NeoText.get("conquest.deckOf", l.cards()) else NeoText.get("conquest.deckBad"),
                color = if (l.problem() == null) Neo.TextoSuave else Neo.Aviso, maxLines = 2,
                style = TextStyle(fontSize = 11.5.sp, lineHeight = 14.sp))
        }
    }
}
