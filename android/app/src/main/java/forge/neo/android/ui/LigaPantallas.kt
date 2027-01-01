package forge.neo.android.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import forge.card.CardRarity
import forge.neo.NeoText
import forge.neo.android.engine.LigaBridge
import forge.neo.league.League
import forge.neo.league.LeagueCraft
import forge.neo.league.LeagueFinder
import forge.neo.league.LeagueMarks
import forge.neo.league.LeagueSeason
import forge.neo.league.LeagueText
import kotlinx.coroutines.delay

/** Las pantallas de dentro de una liga (decision 909). */

private val SUAVE = TextStyle(fontSize = 12.sp)
private val NORMAL = TextStyle(fontSize = 13.sp)
private val NEGRITA = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.Bold)

// ----------------------------------------------------------------------
// La jornada
// ----------------------------------------------------------------------

@Composable
internal fun LigaJornada(f: LigaBridge.Foto, onVolver: () -> Unit) {
    // Cual de las seis se mira; al cambiar de liga, la tuya.
    var division by rememberSaveable(f.id, f.division) { mutableIntStateOf(f.division) }
    val libre = !LigaBridge.ocupado
    Column(Modifier.fillMaxSize()) {
        CabeceraDeModo(NeoText.get("league.header", LeagueText.division(f.division)), f.subtitulo, onVolver = onVolver, compacta = true) {
            MonederoDeLiga(f.dinero)
        }
        DosPaneles(
            etiquetas = NeoText.get("season.standings") to f.jornada, modifier = Modifier.weight(1f).fillMaxWidth().padding(horizontal = 12.dp),
            pesoIzquierda = 1.1f, primera = 1,
            izquierda = {
                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Divisiones(division) { division = it }
                    Tabla(f.tablas[division], libre)
                    Leyenda(division)
                }
            },
            derecha = { Jornada(f, libre) },
        )
        PieDeConquista(secundario = { Puertas(f, libre) }) {
            when (f.paso) {
                League.Step.MATCH -> BotonGrande(NeoText.get("league.play", f.rival?.nombre.orEmpty()), libre && f.problema == null) { LigaBridge.jugar() }
                League.Step.DAY_OVER -> BotonGrande(NeoText.get("league.closeDay"), libre) { LigaBridge.cerrarJornada() }
                League.Step.SEASON_OVER -> BotonGrande(NeoText.get("league.seasonEnd"), libre) { LigaBridge.verFinal() }
            }
        }
    }
}

@Composable
private fun RowScope.Puertas(f: LigaBridge.Foto, libre: Boolean) {
    // Lo que toca con las manos vacias se ve: sobres por abrir, y luego un mazo.
    BotonPlano(NeoText.get("league.shop") + if (f.dinero.sobres > 0) " (${f.dinero.sobres})" else "", libre,
        resaltado = f.sinCartas) { LigaBridge.verSobres() }
    BotonPlano(NeoText.get("league.deck"), libre && !f.sinCartas, resaltado = !f.sinCartas && f.problema != null) { LigaBridge.verMazos() }
    BotonPlano(NeoText.get("league.craft"), libre) { LigaBridge.verFabrica() }
}

@Composable
private fun Divisiones(puesta: Int, onElegir: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        for (d in 0 until LeagueSeason.DIVISIONS) {
            val forma = RoundedCornerShape(10.dp)
            Column(
                Modifier.weight(1f).clip(forma).background(if (d == puesta) Neo.Aviso.copy(alpha = 0.14f) else Neo.Panel)
                    .border(1.5.dp, if (d == puesta) Neo.Aviso else Neo.Borde, forma).clickable { onElegir(d) }.padding(vertical = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                EmblemaDeLiga(d, 30.dp)
                Text(LeagueText.division(d), color = if (d == puesta) Neo.Texto else Neo.TextoSuave, maxLines = 1,
                    overflow = TextOverflow.Ellipsis, style = TextStyle(fontSize = 10.sp))
            }
        }
    }
}

private fun colorDeZona(z: Int) = when (z) {
    1 -> Neo.Valido
    3 -> Neo.Acento
    -3 -> Color(0xFFD98A4E)
    -1 -> Neo.Peligro
    2 -> Mana.Oro
    else -> Color.Transparent
}

@Composable
private fun Tabla(filas: List<LigaBridge.Fila>, libre: Boolean) {
    // De pie, y en un movil tumbado, los empates no caben: se deducen de los otros tres.
    val estrecha = LocalPantallaEstrecha.current || LocalPantallaCorta.current
    val forma = RoundedCornerShape(12.dp)
    Column(Modifier.fillMaxWidth().clip(forma).background(Neo.Panel).border(1.dp, Neo.Borde, forma).padding(vertical = 4.dp)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Spacer(Modifier.width(29.dp))
            Text(NeoText.get("league.table.name"), color = Neo.TextoSuave, style = SUAVE, maxLines = 1, modifier = Modifier.weight(1f))
            Numero(NeoText.get("league.table.played"), Neo.TextoSuave)
            Numero(NeoText.get("league.table.won"), Neo.TextoSuave)
            if (!estrecha) Numero(NeoText.get("league.table.drawn"), Neo.TextoSuave)
            Numero(NeoText.get("league.table.lost"), Neo.TextoSuave)
            Numero(NeoText.get("league.table.diff"), Neo.TextoSuave, 34.dp)
            Numero(NeoText.get("league.table.points"), Neo.TextoSuave, 34.dp)
        }
        for (r in filas) {
            val yo = r.quien.id == LeagueSeason.YOU
            Row(
                Modifier.fillMaxWidth().background(if (yo) Neo.Acento.copy(alpha = 0.16f) else Color.Transparent)
                    .clickable(enabled = libre && !yo) { LigaBridge.verRival(r.quien.id) }.padding(end = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.width(4.dp).height(38.dp).background(colorDeZona(r.zona)))
                Text("" + r.puesto, color = Neo.TextoSuave, style = NORMAL, textAlign = TextAlign.Center, modifier = Modifier.width(24.dp))
                CaraDeRival(r.quien.cara, r.quien.nombre, 28.dp)
                Column(Modifier.weight(1f).padding(horizontal = 7.dp)) {
                    Text(r.quien.nombre, color = Neo.Texto, style = if (yo) NEGRITA else NORMAL, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (r.forma.isNotEmpty()) Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                        for (v in r.forma) Box(Modifier.size(6.dp).clip(CircleShape)
                            .background(if (v > 0) Neo.Valido else if (v < 0) Neo.Peligro else Neo.TextoSuave))
                    }
                }
                Numero("" + r.jugados)
                Numero("" + r.ganados)
                if (!estrecha) Numero("" + r.empatados)
                Numero("" + r.perdidos)
                Numero(r.diferencia, ancho = 34.dp)
                Text("" + r.puntos, color = Neo.Texto, style = NEGRITA, textAlign = TextAlign.Center, modifier = Modifier.width(34.dp))
            }
        }
    }
}

@Composable
internal fun Numero(t: String, color: Color = Neo.Texto, ancho: Dp = 26.dp) {
    Text(t, color = color, style = NORMAL, textAlign = TextAlign.Center, maxLines = 1, softWrap = false, modifier = Modifier.width(ancho))
}

/** Que significa el color de la izquierda. */
@Composable
private fun Leyenda(division: Int) {
    FilaQueSalta {
        if (division < LeagueSeason.DIVISIONS - 1) {
            Clave(1, "league.zone.up")
            Clave(3, "league.zone.playUp")
        } else {
            Clave(2, "league.zone.champion")
        }
        if (division > 0) {
            Clave(-3, "league.zone.playDown")
            Clave(-1, "league.zone.down")
        }
    }
}

@Composable
private fun Clave(zona: Int, clave: String) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(end = 8.dp)) {
        Box(Modifier.size(10.dp).clip(RoundedCornerShape(3.dp)).background(colorDeZona(zona)))
        Spacer(Modifier.width(5.dp))
        Text(NeoText.get(clave), color = Neo.TextoSuave, style = SUAVE)
    }
}

@Composable
private fun Jornada(f: LigaBridge.Foto, libre: Boolean) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        // Tu partido.
        PanelDeLiga(f.jornada, color = Neo.Texto) {
            if (f.promocion) {
                Text(NeoText.get("league.playoffs.note"), color = Neo.TextoSuave, style = SUAVE)
                Spacer(Modifier.height(8.dp))
            }
            f.que?.let { LoQueSeJuega(it) }
            if (f.rival == null) Row(verticalAlignment = Alignment.CenterVertically) {
                CaraDeRival(f.yo.cara, f.yo.nombre, 52.dp)
                Spacer(Modifier.width(10.dp))
                Text(f.destino.orEmpty(), color = Neo.Texto, style = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.Bold))
            } else Row(verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().clickable(enabled = libre) { LigaBridge.verRival(f.rival.id) }) {
                CaraDeRival(f.rival.cara, f.rival.nombre, 52.dp)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(f.rival.nombre, color = Neo.Texto, style = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.Bold))
                    Text(f.estilo + "  \u00b7  " + f.pasado, color = Neo.TextoSuave, style = SUAVE)
                }
                if (f.marcador != null) Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(f.marcador, color = Neo.Texto, style = TextStyle(fontSize = 18.sp, fontWeight = FontWeight.Bold))
                    Text(NeoText.get(if (f.resultado > 0) "league.result.won" else if (f.resultado < 0) "league.result.lost" else "league.result.drawn"),
                        color = if (f.resultado > 0) Neo.Valido else if (f.resultado < 0) Neo.Peligro else Neo.TextoSuave, style = SUAVE)
                }
            }
            if (f.problema != null) {
                Spacer(Modifier.height(6.dp))
                Text(f.problema, color = Neo.Aviso, style = NORMAL)
            }
        }
        // Los de los demas.
        if (f.otros.isNotEmpty()) PanelDeLiga(null) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                for (p in f.otros) PartidoDeOtros(p, libre)
                if (f.otros.any { it.marcador == null }) Text(NeoText.get("league.closeDay.note"), color = Neo.TextoSuave, style = SUAVE)
            }
        }
        PanelDeLiga(NeoText.get("league.missions")) {
            Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
                for (m in f.misiones) FilaDeMision(m, if (f.sePuedeCambiar && libre) ({ LigaBridge.cambiarMision(m) }) else null)
                if (f.sePuedeCambiar) Text("\u21bb  " + NeoText.get("league.missions.swap"), color = Neo.TextoSuave, style = SUAVE)
                f.temporada?.let {
                    Text(NeoText.get("league.missions.season"), color = Neo.Aviso, style = NEGRITA)
                    FilaDeMision(it, null)
                }
            }
        }
        PanelDeLiga(NeoText.get("league.news.title")) {
            Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                if (f.noticias.isEmpty()) Text(NeoText.get("league.news.none"), color = Neo.TextoSuave, style = NORMAL)
                for (n in f.noticias) Row(verticalAlignment = Alignment.CenterVertically) {
                    CaraDeRival(n.quien.cara, n.quien.nombre, 24.dp)
                    Spacer(Modifier.width(8.dp))
                    Text(n.texto, color = Neo.Texto, style = NORMAL)
                }
            }
        }
        PanelDeLiga(NeoText.get("league.record")) {
            Text(f.historial, color = Neo.Texto, style = NORMAL)
            if (f.carrera.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                Carrera(f.carrera)
            }
        }
        Spacer(Modifier.height(4.dp))
    }
}

/** Como acabo cada temporada, la ultima a la derecha. */
@Composable
private fun Carrera(c: List<LigaBridge.Puesto>) = FilaQueSalta {
    for (p in c) Column(horizontalAlignment = Alignment.CenterHorizontally) {
        EmblemaDeLiga(p.division, 28.dp)
        Text(p.texto, color = Neo.TextoSuave, style = TextStyle(fontSize = 11.sp))
    }
}

/** Encima de una eliminatoria: subir, la final o no bajar. */
@Composable
private fun LoQueSeJuega(que: String) = Text(que, color = Mana.Oro, style = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.Bold),
    modifier = Modifier.padding(bottom = 4.dp))

@Composable
private fun PartidoDeOtros(p: LigaBridge.Partido, libre: Boolean) {
    Column {
        p.que?.let { LoQueSeJuega(it) }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Contrincante(p.casa, p.gana == p.casa.id, p.gana >= 0, libre, Modifier.weight(1f), derecha = false)
            Text(p.marcador ?: NeoText.get("league.vs"), color = if (p.marcador == null) Neo.TextoSuave else Neo.Texto, style = NEGRITA,
                modifier = Modifier.padding(horizontal = 8.dp))
            Contrincante(p.fuera, p.gana == p.fuera.id, p.gana >= 0, libre, Modifier.weight(1f), derecha = true)
        }
        if (p.marcador == null) Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(p.favorito, color = Neo.TextoSuave, style = SUAVE, modifier = Modifier.weight(1f))
            BotonPlano(NeoText.get("league.simulate"), libre) { LigaBridge.simular(p) }
            Spacer(Modifier.width(6.dp))
            BotonPlano(NeoText.get("league.watch"), libre) { LigaBridge.mirar(p) }
        }
    }
}

@Composable
private fun Contrincante(q: LigaBridge.Quien, gana: Boolean, jugado: Boolean, libre: Boolean, modifier: Modifier, derecha: Boolean) {
    val nombre: @Composable RowScope.() -> Unit = {
        Text(q.nombre, color = if (jugado && !gana) Neo.TextoSuave else Neo.Texto, style = if (gana) NEGRITA else NORMAL, maxLines = 1,
            overflow = TextOverflow.Ellipsis, textAlign = if (derecha) TextAlign.End else TextAlign.Start, modifier = Modifier.weight(1f))
    }
    Row(modifier.clickable(enabled = libre) { LigaBridge.verRival(q.id) }, verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp)) {
        if (derecha) nombre()
        CaraDeRival(q.cara, q.nombre, 28.dp)
        if (!derecha) nombre()
    }
}

@Composable
private fun FilaDeMision(m: LigaBridge.Mision, onCambiar: (() -> Unit)?) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(m.texto, color = Neo.Texto, style = NORMAL)
            Spacer(Modifier.height(4.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f).height(5.dp).clip(RoundedCornerShape(3.dp)).background(Neo.Borde)) {
                    val hecho = if (m.meta <= 0) 0f else m.ahora.toFloat() / m.meta
                    Box(Modifier.fillMaxHeight().fillMaxWidth(hecho.coerceIn(0f, 1f)).background(if (m.hecha) Neo.Valido else Neo.Acento))
                }
                Text(if (m.hecha) NeoText.get("league.missions.done") else "${m.ahora}/${m.meta}", color = Neo.TextoSuave, style = SUAVE,
                    modifier = Modifier.padding(start = 8.dp))
            }
        }
        Text(m.premio, color = Mana.Oro, style = SUAVE, textAlign = TextAlign.End, modifier = Modifier.padding(start = 10.dp).widthIn(max = 110.dp))
        if (onCambiar != null) {
            Spacer(Modifier.width(6.dp))
            BotonPlano("\u21bb", onPulsar = onCambiar)
        }
    }
}

// ----------------------------------------------------------------------
// Los cuadros
// ----------------------------------------------------------------------

@Composable
internal fun LigaCuadro(c: LigaBridge.Cuadro) = CuadroDeConquista {
    Text(c.titulo, color = Neo.Texto, style = TextStyle(fontSize = 20.sp, fontWeight = FontWeight.Bold), textAlign = TextAlign.Center)
    if (c.linea.isNotEmpty()) {
        Spacer(Modifier.height(8.dp))
        Text(c.linea, color = Neo.TextoSuave, style = TextStyle(fontSize = 14.sp), textAlign = TextAlign.Center)
    }
    if (c.premio.isNotEmpty()) {
        Spacer(Modifier.height(8.dp))
        Text(c.premio, color = Mana.Oro, style = TextStyle(fontSize = 15.sp, fontWeight = FontWeight.Bold), textAlign = TextAlign.Center)
    }
    if (c.misiones.isNotEmpty()) {
        Spacer(Modifier.height(12.dp))
        if (c.linea.isNotEmpty()) Text(NeoText.get("league.missions.done.title"), color = Neo.Aviso, style = NEGRITA)
        for (m in c.misiones) Row(Modifier.fillMaxWidth().padding(top = 6.dp)) {
            Text(m.texto, color = Neo.Texto, style = NORMAL, modifier = Modifier.weight(1f))
            Text(m.premio, color = Mana.Oro, style = NORMAL, modifier = Modifier.padding(start = 10.dp))
        }
    }
    Spacer(Modifier.height(16.dp))
    BotonGrande(NeoText.get("rogue.ok")) { LigaBridge.cuadro = null }
}

@Composable
internal fun LigaRival(r: LigaBridge.Rival) = CuadroDeConquista {
    Row(verticalAlignment = Alignment.CenterVertically) {
        CaraDeRival(r.quien.cara, r.quien.nombre, 72.dp)
        Spacer(Modifier.width(12.dp))
        Text(r.quien.nombre, color = Neo.Texto, style = TextStyle(fontSize = 20.sp, fontWeight = FontWeight.Bold), modifier = Modifier.weight(1f))
        EmblemaDeLiga(r.division, 54.dp)
    }
    Spacer(Modifier.height(10.dp))
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        for (l in r.lineas) Text(l, color = Neo.TextoSuave, style = NORMAL)
        Text(r.estilo, color = Neo.Texto, style = NORMAL)
        r.titulos?.let { Text(it, color = Mana.Oro, style = NEGRITA) }
        if (r.carrera.isNotEmpty()) {
            Text(NeoText.get("league.rival.career"), color = Neo.Aviso, style = NEGRITA)
            Carrera(r.carrera)
        }
    }
    Spacer(Modifier.height(14.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        BotonPlano(NeoText.get("league.rival.deck"), !LigaBridge.ocupado) { LigaBridge.verSuMazo(r.quien.id) }
        BotonGrande(NeoText.get("rogue.ok")) { LigaBridge.rival = null }
    }
}

@Composable
internal fun LigaMazos(mazos: List<LigaBridge.Mazo>, preguntar: (PreguntaDeConquista) -> Unit) = CuadroDeConquista(560.dp) {
    val libre = !LigaBridge.ocupado
    Text(NeoText.get("league.decks"), color = Neo.Texto, style = TextStyle(fontSize = 18.sp, fontWeight = FontWeight.Bold))
    Spacer(Modifier.height(10.dp))
    if (mazos.isEmpty()) Text(NeoText.get("league.decks.none"), color = Neo.TextoSuave, style = NORMAL, textAlign = TextAlign.Center)
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        for (m in mazos) {
            val forma = RoundedCornerShape(10.dp)
            Column(Modifier.fillMaxWidth().clip(forma).background(Neo.Mesa)
                .border(1.5.dp, if (m.puesto) Neo.Valido else Neo.Borde, forma).padding(10.dp)) {
                Text(m.nombre, color = Neo.Texto, style = NEGRITA, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(m.detalle, color = Neo.TextoSuave, style = SUAVE)
                Spacer(Modifier.height(6.dp))
                FilaQueSaltaFila(Modifier.fillMaxWidth()) {
                    BotonPlano(NeoText.get("league.delete"), libre) {
                        preguntar(PreguntaDeConquista(NeoText.get("league.decks"), tr("¿Borrar el mazo «{0}»?", m.nombre),
                            NeoText.get("league.delete")) { LigaBridge.borrarMazo(m.nombre) })
                    }
                    BotonPlano(tr("Editar"), libre) { LigaBridge.editar(m.nombre) }
                    BotonPlano(NeoText.get("league.decks.use"), libre && !m.puesto) { LigaBridge.usarMazo(m.nombre) }
                }
            }
        }
    }
    Spacer(Modifier.height(14.dp))
    FilaQueSaltaFila {
        // Sin mazo, lo que toca es montarlo; con mazo, seguir.
        if (mazos.isEmpty()) {
            BotonPlano(tr("Cerrar")) { LigaBridge.mazos = null }
            BotonPlano(NeoText.get("league.decks.new"), libre) { LigaBridge.editar(null) }
            BotonGrande(NeoText.get("league.decks.auto"), libre) { LigaBridge.montarSolo() }
        } else {
            BotonPlano(NeoText.get("league.decks.auto"), libre) { LigaBridge.montarSolo() }
            BotonPlano(NeoText.get("league.decks.new"), libre) { LigaBridge.editar(null) }
            BotonGrande(tr("Cerrar")) { LigaBridge.mazos = null }
        }
    }
}

// ----------------------------------------------------------------------
// Los sobres
// ----------------------------------------------------------------------

@Composable
internal fun LigaSobres(f: LigaBridge.Foto, onVolver: () -> Unit) {
    var texto by rememberSaveable { mutableStateOf("") }
    val libre = !LigaBridge.ocupado
    // Las que se llaman asi, al momento; las que llevan esa carta en el sobre, al parar de escribir (decision 953).
    val porNombre = remember(LigaBridge.expansiones, texto) {
        LigaBridge.expansiones.filter { it.nombre.contains(texto.trim(), true) || it.codigo.contains(texto.trim(), true) }
            .map { LigaBridge.EnSobre(it, "") }
    }
    var halladas by remember(texto) { mutableStateOf<List<LigaBridge.EnSobre>?>(null) }
    LaunchedEffect(LigaBridge.expansiones, texto) {
        if (texto.isBlank()) return@LaunchedEffect
        delay(250)
        LigaBridge.buscarSobres(texto) { halladas = it }
    }
    val vistas = halladas ?: porNombre
    val lista: @Composable (Modifier) -> Unit = { m ->
        Column(m, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (LigaBridge.expansiones.size > 1) CampoDeTexto(texto, Modifier.fillMaxWidth(), marcador = NeoText.get("league.packs.search")) { texto = it }
            if (halladas?.isEmpty() == true) Text(NeoText.get("shop.find.none", texto.trim()), color = Neo.TextoSuave, style = NORMAL)
            LazyColumn(Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                items(vistas, key = { it.expansion.codigo }) { x ->
                    val e = x.expansion
                    val puesta = e.codigo == LigaBridge.expansion
                    val forma = RoundedCornerShape(8.dp)
                    Row(
                        Modifier.fillMaxWidth().clip(forma).background(if (puesta) Neo.Aviso.copy(alpha = 0.14f) else Neo.Panel)
                            .border(1.5.dp, if (puesta) Neo.Aviso else Neo.Borde, forma)
                            .clickable { LigaBridge.expansion = e.codigo }.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(e.nombre, color = Neo.Texto, style = NORMAL)
                            if (x.nota.isNotEmpty()) Text(x.nota, color = Neo.Valido, style = SUAVE)
                        }
                        Text(e.codigo + "  \u00b7  " + e.anyo, color = Neo.TextoSuave, style = SUAVE)
                    }
                }
            }
        }
    }
    val abrir: @Composable () -> Unit = {
        val n = f.dinero.sobres
        PanelDeLiga(NeoText.get(if (n == 1) "league.packs.one" else "league.packs.many", n), color = Neo.Texto) {
            Text(LigaBridge.expansiones.firstOrNull { it.codigo == LigaBridge.expansion }?.nombre.orEmpty(), color = Neo.Aviso, style = NEGRITA)
            Spacer(Modifier.height(8.dp))
            FilaQueSaltaFila(alFinal = false) {
                BotonGrande(NeoText.get("league.open.one"), libre && n > 0) { LigaBridge.abrirSobres(1) }
                val varios = minOf(n, 10)
                if (varios > 1) BotonPlano(NeoText.get("league.open.many", varios), libre) { LigaBridge.abrirSobres(varios) }
                BotonPlano(NeoText.get("league.packs.peek"), libre) { LigaBridge.verQueSale() }
            }
        }
    }
    val comprar: @Composable () -> Unit = {
        PanelDeLiga(NeoText.get("league.buy")) {
            FilaQueSaltaFila(alFinal = false) {
                for (n in intArrayOf(1, 3, 10)) BotonPlano(
                    NeoText.get(if (n == 1) "league.buy.one" else "league.buy.many", n, miles(n * League.PACK_PRICE)),
                    libre && f.dinero.creditos >= n * League.PACK_PRICE) { LigaBridge.comprar(n) }
            }
            Spacer(Modifier.height(6.dp))
            Text(NeoText.get("league.buy.note"), color = Neo.TextoSuave, style = SUAVE)
        }
    }
    Column(Modifier.fillMaxSize()) {
        CabeceraDeModo(NeoText.get("league.shop"), NeoText.get("league.shop.subtitle"), onVolver = onVolver, compacta = true) { MonederoDeLiga(f.dinero) }
        if (LocalPantallaEstrecha.current) {
            Column(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                lista(Modifier.weight(1f).fillMaxWidth())
                abrir()
                comprar()
                Spacer(Modifier.height(2.dp))
            }
        } else {
            Row(Modifier.weight(1f).fillMaxWidth().padding(start = 12.dp, end = 12.dp, bottom = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                lista(Modifier.weight(1.2f).fillMaxHeight())
                Column(Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    abrir()
                    comprar()
                }
            }
        }
    }
}

// ----------------------------------------------------------------------
// La fabrica
// ----------------------------------------------------------------------

private val RAREZAS = listOf(null, CardRarity.Common, CardRarity.Uncommon, CardRarity.Rare, CardRarity.MythicRare)

@Composable
internal fun LigaFabrica(onVolver: () -> Unit, preguntar: (PreguntaDeConquista) -> Unit) {
    var deshacer by rememberSaveable { mutableStateOf(false) }
    var texto by rememberSaveable { mutableStateOf("") }
    var rareza by rememberSaveable { mutableIntStateOf(0) }
    var colores by rememberSaveable { mutableIntStateOf(0) }
    var faltan by rememberSaveable { mutableStateOf(false) }
    var tipo by rememberSaveable { mutableIntStateOf(0) }
    var masFiltros by rememberSaveable { mutableStateOf(false) }
    // 0 = cualquiera; si no, el coste mas uno.
    var coste by rememberSaveable { mutableIntStateOf(0) }
    var cuantas by remember(deshacer, texto, rareza, colores, tipo, coste, faltan) { mutableIntStateOf(POR_TANDA) }
    var vez by remember { mutableIntStateOf(0) }
    var elegida by remember(deshacer) { mutableStateOf<LigaBridge.Carta?>(null) }
    // Al deshacer se marcan varias, o todas las del filtro (decision 942).
    val marcas = remember(deshacer) { LeagueMarks() }
    var marcado by remember { mutableIntStateOf(0) }
    // La impresion elegida de cada carta: se ve en la propia rejilla (decision 943).
    var impresiones by remember(deshacer) { mutableStateOf(mapOf<String, LigaBridge.Carta>()) }
    var rotuloDeImpresion by remember(deshacer) { mutableStateOf<String?>(null) }
    val libre = !LigaBridge.ocupado
    LaunchedEffect(deshacer, texto, rareza, colores, tipo, coste, faltan, cuantas, vez) {
        if (texto.isNotEmpty()) delay(250)
        LigaBridge.buscarEnLaFabrica(deshacer, texto, RAREZAS[rareza], colores,
            LeagueFinder.Kind.entries[tipo], coste - 1, faltan, cuantas) {
            // La que ya no te sobra se queda sin elegir; las demas, elegidas para otra igual.
            val x = LigaBridge.fabrica
            if (x != null && x.deshacer && elegida != null && elegida!!.c !in x.cuantas) elegida = null
        }
    }
    val f = LigaBridge.fabrica?.takeIf { it.deshacer == deshacer }
    Column(Modifier.fillMaxSize()) {
        CabeceraDeModo(NeoText.get("league.craft"), NeoText.get("league.craft.subtitle"), onVolver = onVolver, compacta = true) {
            f?.let { MonederoDeLiga(it.dinero) }
        }
        Column(Modifier.padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            FilaQueSalta {
                Opciones(listOf(NeoText.get("league.craft.make"), NeoText.get("league.craft.break")), if (deshacer) 1 else 0) { deshacer = it == 1 }
                CampoDeTexto(texto, Modifier.width(220.dp), marcador = NeoText.get("league.craft.search")) { texto = it }
                Opciones(RAREZAS.map { NeoText.get("league.rarity." + (it?.name ?: "all")) }, rareza) { rareza = it }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    for (m in Mana.ORDEN) FiltroDeColor(m, colores and m != 0) { colores = colores xor m }
                }
                if (!deshacer) BotonPlano(NeoText.get("league.craft.missing"), resaltado = faltan) { faltan = !faltan }
                // Recogidos: abiertos dejan una sola fila de cartas en un movil tumbado (decision 953).
                BotonPlano(NeoText.get("deck.filters"), resaltado = masFiltros || tipo != 0 || coste != 0) { masFiltros = !masFiltros }
                if (masFiltros) {
                    Opciones(LeagueFinder.Kind.entries.map { NeoText.get(it.key) }, tipo) { tipo = it }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(NeoText.get("conquest.aether.cost"), color = Neo.TextoSuave, style = SUAVE)
                        Opciones(listOf(NeoText.get("league.rarity.all")) + (0..LeagueFinder.TOP_COST).map {
                            if (it == LeagueFinder.TOP_COST) "$it+" else "$it"
                        }, coste) { coste = it }
                    }
                }
            }
        }
        val cartas = remember(f, impresiones) {
            f?.cartas.orEmpty().let { l -> if (impresiones.isEmpty()) l else l.map { impresiones[it.c.name] ?: it } }
        }
        val otra = { c: LigaBridge.Carta, paso: Int ->
            LigaBridge.otraImpresion(c.c, paso) { nueva, rotulo ->
                // Si entretanto se ha tocado otra carta, esta ya no pinta nada.
                if (elegida?.c?.name == nueva.c.name) {
                    if (paso != 0) {
                        impresiones = impresiones + (nueva.c.name to nueva)
                        elegida = nueva
                    }
                    rotuloDeImpresion = rotulo
                }
            }
        }
        val estado = rememberLazyGridState()
        // Otra busqueda empieza por arriba.
        LaunchedEffect(deshacer, texto, rareza, colores, tipo, coste, faltan) { estado.scrollToItem(0) }
        MasAlLlegar(estado, cartas.size, f?.total ?: 0) { cuantas = cartas.size + POR_TANDA }
        if (f != null && cartas.isEmpty()) Vacio("\u2014", Modifier.weight(1f))
        else RejillaDeCartas(
            remember(cartas) { cartas.map { it.brief } }, Modifier.weight(1f).fillMaxWidth(), relleno = PaddingValues(12.dp), estado = estado,
            resaltada = { i ->
                val c = cartas.getOrNull(i)?.c
                if (deshacer) marcado >= 0 && c != null && marcas.of(c) > 0 else c != null && c.name == elegida?.c?.name
            },
            rotulo = { i -> f?.cartas?.getOrNull(i)?.let { c -> (f.cuantas[c.c] ?: 0).let { if (it > 0) "\u00d7$it" else "" } }.orEmpty() },
            onTocar = { i ->
                if (elegida?.c?.name != cartas.getOrNull(i)?.c?.name) rotuloDeImpresion = null
                elegida = cartas.getOrNull(i)
                if (!deshacer) elegida?.let { otra(it, 0) }
                if (deshacer) elegida?.let {
                    marcas.toggle(it.c, f?.cuantas?.get(it.c) ?: 0)
                    marcado++
                }
            },
        )
        if (deshacer) PieDeDeshacer(f, marcas, marcado, elegida, libre, preguntar, { marcado++ }) {
            elegida = null
            marcado++
            vez++
        } else PieDeConquista(secundario = {
            val e = elegida
            if (e != null && rotuloDeImpresion != null) Row(verticalAlignment = Alignment.CenterVertically) {
                BotonPlano("\u2039") { otra(e, -1) }
                Text(rotuloDeImpresion.orEmpty(), color = Neo.Texto, style = NORMAL, modifier = Modifier.padding(horizontal = 8.dp))
                BotonPlano("\u203a") { otra(e, 1) }
                Spacer(Modifier.width(10.dp))
            }
            Text(textoDeFabrica(elegida, f), color = Neo.TextoSuave, style = NORMAL, modifier = Modifier.padding(vertical = 8.dp))
        }) {
            val c = elegida
            BotonGrande(NeoText.get("league.craft.make.do"), libre && c != null && f != null && f.dinero.polvo >= LeagueCraft.cost(c.c.rarity)) {
                if (c != null) LigaBridge.hacerCarta(c.c) { vez++ }
            }
        }
    }
}

/**
 * EL PIE DE DESHACER (decision 942): lo que llevas marcado, marcar todo lo que sale
 * con el filtro y, de la ultima tocada, cuantas copias.  [marcado] solo sirve para que
 * se repinte: las marcas son una clase del jar y Compose no las ve cambiar.  Y hay que
 * USARLO dentro: a un parametro sin usar Compose no le hace caso, y el pie no se movia.
 */
@Composable
private fun PieDeDeshacer(f: LigaBridge.Fabrica?, marcas: LeagueMarks, marcado: Int, ultima: LigaBridge.Carta?,
                          libre: Boolean, preguntar: (PreguntaDeConquista) -> Unit, cambia: () -> Unit, hecho: () -> Unit) {
    val n = remember(marcado, marcas) { marcas.cards() }
    val polvo = miles(marcas.dust())
    PieDeConquista(secundario = {
        if (f != null && f.sobran > 0) BotonPlano(NeoText.get("league.craft.extras") + " \u00b7 " + miles(f.sobran), libre) {
            preguntar(PreguntaDeConquista(NeoText.get("league.craft.extras"), NeoText.get("league.craft.extras.ask", f.sobran, miles(f.sobranPolvo)),
                NeoText.get("league.craft.break.do")) { LigaBridge.deshacerSobrantes { marcas.clear(); hecho() } })
        }
        if (f != null && f.cuantas.keys.any { marcas.of(it) == 0 }) BotonPlano(NeoText.get("league.craft.all", f.total), libre) {
            f.cuantas.forEach { (c, sobran) -> if (marcas.of(c) == 0) marcas.toggle(c, sobran) }
            cambia()
        }
        if (n > 0) BotonPlano(NeoText.get("league.craft.none"), libre) { marcas.clear(); cambia() }
        val c = ultima?.c
        val sobran = f?.cuantas?.get(c) ?: 0
        if (c != null && sobran > 1 && marcas.of(c) > 0) {
            BotonPlano("\u2212", libre && marcas.of(c) > 1) { marcas.set(c, marcas.of(c) - 1, sobran); cambia() }
            Text(ultima.brief.nombre + ": " + NeoText.get("league.craft.copies", marcas.of(c), sobran), color = Neo.Texto, style = NORMAL,
                modifier = Modifier.padding(vertical = 8.dp))
            BotonPlano("+", libre && marcas.of(c) < sobran) { marcas.set(c, marcas.of(c) + 1, sobran); cambia() }
        }
        Text(if (n == 0) NeoText.get("league.craft.break.pick") else marcas.detail(), color = Neo.TextoSuave, style = NORMAL,
            modifier = Modifier.padding(vertical = 8.dp))
    }) {
        BotonGrande(if (n == 0) NeoText.get("league.craft.break.do") else NeoText.get("league.craft.extras.do", miles(n), polvo), libre && n > 0) {
            if (n == 1) LigaBridge.deshacerMarcadas(marcas, hecho)
            else preguntar(PreguntaDeConquista(NeoText.get("league.craft.break"),
                NeoText.get("league.craft.extras.ask", miles(n), polvo) + "\n\n" + marcas.detail(), NeoText.get("league.craft.break.do")) {
                LigaBridge.deshacerMarcadas(marcas, hecho)
            })
        }
    }
}

private fun textoDeFabrica(c: LigaBridge.Carta?, f: LigaBridge.Fabrica?): String {
    if (c == null) return NeoText.get("league.craft.pick")
    val coste = LeagueCraft.cost(c.c.rarity)
    val falta = coste - (f?.dinero?.polvo ?: 0)
    return c.brief.nombre + ".  " + when {
        falta > 0 -> NeoText.get("league.craft.costs", miles(coste)) + ".  " + NeoText.get("league.craft.short", miles(falta))
        else -> NeoText.get("league.craft.costs", miles(coste))
    }
}

// ----------------------------------------------------------------------
// El final de temporada
// ----------------------------------------------------------------------

@Composable
internal fun LigaTemporada(t: LigaBridge.Temporada, onVolver: () -> Unit) {
    var eligiendo by rememberSaveable { mutableStateOf(false) }
    val dicho: @Composable () -> Unit = {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
            // El emblema de donde vas a estar: subir es verlo cambiar.
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (t.vieja != t.nueva) {
                    EmblemaDeLiga(t.vieja, 64.dp)
                    Text("\u2192", color = Neo.TextoSuave, style = TextStyle(fontSize = 22.sp))
                }
                EmblemaDeLiga(t.nueva, 116.dp)
            }
            Text(t.veredicto, color = if (t.campeon) Mana.Oro else if (t.nueva > t.vieja) Neo.Valido else if (t.nueva < t.vieja) Neo.Peligro else Neo.Texto,
                style = TextStyle(fontSize = 21.sp, fontWeight = FontWeight.Bold), textAlign = TextAlign.Center)
            Text(t.puesto, color = Neo.TextoSuave, style = NORMAL, textAlign = TextAlign.Center)
            if (t.premio.isNotEmpty()) Text(NeoText.get("league.seasonEnd.prize") + ":  " + t.premio, color = Mana.Oro, style = NEGRITA)
        }
    }
    // Sumar una expansion para la proxima, si se quiere (decision 922).
    val sumar: @Composable () -> Unit = {
        if (t.nuevas.isNotEmpty()) {
            Spacer(Modifier.height(14.dp))
            PanelDeLiga(NeoText.get("league.newSet")) {
                Text(NeoText.get("league.newSet.note"), color = Neo.TextoSuave, style = SUAVE)
                Spacer(Modifier.height(8.dp))
                if (t.entra != null) {
                    Text(NeoText.get("league.newSet.chosen", t.entra.nombre), color = Neo.Texto, style = NEGRITA)
                    Spacer(Modifier.height(8.dp))
                }
                FilaQueSaltaFila(alFinal = false) {
                    BotonPlano(NeoText.get(if (t.entra == null) "league.newSet.pick" else "league.newSet.change"), !LigaBridge.ocupado) { eligiendo = true }
                    if (t.entra != null) BotonPlano(NeoText.get("league.newSet.none"), !LigaBridge.ocupado) { LigaBridge.sumarExpansion(null) }
                }
            }
        }
    }
    val tabla: @Composable () -> Unit = {
        PanelDeLiga(NeoText.get("league.playoffs")) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { for (p in t.promocion) PartidoDeOtros(p, false) }
        }
        Spacer(Modifier.height(12.dp))
        Text(NeoText.get("league.seasonEnd.table"), color = Neo.Aviso, style = NEGRITA)
        Spacer(Modifier.height(6.dp))
        Tabla(t.tabla, false)
    }
    Column(Modifier.fillMaxSize()) {
        CabeceraDeModo(t.titulo, onVolver = onVolver, compacta = true) { MonederoDeLiga(t.foto.dinero) }
        if (LocalPantallaEstrecha.current) {
            Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(12.dp)) {
                dicho()
                sumar()
                Spacer(Modifier.height(16.dp))
                tabla()
            }
        } else {
            Row(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                    dicho()
                    sumar()
                }
                Column(Modifier.weight(1.1f).fillMaxHeight().verticalScroll(rememberScrollState())) { tabla() }
            }
        }
        PieDeConquista {
            BotonGrande(NeoText.get("league.next"), !LigaBridge.ocupado) { LigaBridge.preguntarYSeguir() }
        }
    }
    LigaBridge.rotacion?.let { v ->
        VentanaDeRotacion(
            v,
            onRetirar = { LigaBridge.siguienteTemporada(it) },
            onSeguir = { LigaBridge.siguienteTemporada(emptySet()) },
            onCerrar = { LigaBridge.rotacion = null },
        )
    }
    if (eligiendo) ElegirExpansion(
        t.nuevas,
        onElegir = {
            eligiendo = false
            LigaBridge.sumarExpansion(it)
        },
        onCerrar = { eligiendo = false },
    )
}
