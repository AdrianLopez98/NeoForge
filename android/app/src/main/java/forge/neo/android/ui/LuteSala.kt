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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import forge.neo.NeoText
import forge.neo.android.engine.LuteBridge
import forge.neo.lute.LuteEvent

/** La sala de un torneo de L.U.T.E. y elegir cartas (decision 960). */

private val SUAVE = TextStyle(fontSize = 12.sp)
private val NORMAL = TextStyle(fontSize = 13.sp)
private val NEGRITA = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.Bold)

@Composable
internal fun LuteSala(f: LuteBridge.Foto, onVolver: () -> Unit, preguntar: (PreguntaDeConquista) -> Unit) {
    val libre = !LuteBridge.ocupado
    Column(Modifier.fillMaxSize()) {
        CabeceraDeModo(f.nombre, f.tipo, onVolver = onVolver, compacta = true)
        DosPaneles(
            etiquetas = NeoText.get("lute.standings") to NeoText.get("lute.round", f.actual),
            modifier = Modifier.weight(1f).fillMaxWidth().padding(horizontal = 12.dp), primera = 1,
            izquierda = { Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) { Clasificacion(f, libre) } },
            derecha = {
                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    f.final?.let { Acabado(it) }
                    LaRonda(f, libre)
                    LoTuyo(f, libre, preguntar)
                    f.ultimo?.let { (titulo, cartas) -> PanelDeLiga(titulo) { Cartas(cartas) } }
                    PanelDeLiga(NeoText.get("lute.rules")) {
                        Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                            for (r in f.reglas) Text("\u2022  $r", color = Neo.Texto, style = NORMAL)
                            Text(f.expansiones, color = Neo.TextoSuave, style = SUAVE)
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                }
            },
        )
        PieDeConquista(secundario = { Puertas(f, libre) }) {
            when (f.paso) {
                LuteEvent.Step.DECK -> BotonGrande(NeoText.get("lute.deck.build"), libre) { LuteBridge.editar() }
                LuteEvent.Step.PLAY -> BotonGrande(NeoText.get("league.play", f.rival), libre) { LuteBridge.jugar() }
                LuteEvent.Step.ANTE -> BotonGrande(NeoText.get("lute.ante.go"), libre) { LuteBridge.apostar() }
                LuteEvent.Step.ROUND -> if (f.fuera) BotonGrande(NeoText.get("lute.toEnd"), libre) { LuteBridge.hastaElFinal() }
                    else BotonGrande(NeoText.get("lute.closeRound"), libre) { LuteBridge.cerrarRonda() }
                LuteEvent.Step.OVER -> if (f.final?.sigue == true) BotonGrande(NeoText.get("lute.next"), libre) { LuteBridge.siguiente() }
                    else BotonGrande(NeoText.get("lute.new"), libre) { LuteBridge.nuevo() }
            }
        }
    }
}

/** Lo que se toca entre ronda y ronda, a mano tambien con el panel desplazado. */
@Composable
private fun RowScope.Puertas(f: LuteBridge.Foto, libre: Boolean) {
    if (f.acabado) return
    if (f.paso != LuteEvent.Step.DECK) BotonPlano(NeoText.get("lute.deck.edit"), libre) { LuteBridge.editar() }
    f.cambios?.let { BotonPlano(NeoText.get("lute.trade.open", it), libre && it > 0) { LuteBridge.verCambios() } }
}

@Composable
private fun Acabado(x: LuteBridge.Final) {
    val clip = LocalClipboardManager.current
    var copiado by remember { mutableStateOf(false) }
    LaunchedEffect(copiado) {
        if (copiado) {
            kotlinx.coroutines.delay(1500)
            copiado = false
        }
    }
    PanelDeLiga(null) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            CaraDeRival(x.quien.cara, x.quien.nombre, 60.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(x.titular, color = if (x.campeon) Mana.Oro else Neo.Texto, style = TextStyle(fontSize = 18.sp, fontWeight = FontWeight.Bold))
                Text(x.linea, color = Neo.Texto, style = NORMAL)
                x.destino?.let { Text(it, color = Neo.TextoSuave, style = SUAVE) }
            }
        }
        Spacer(Modifier.height(8.dp))
        BotonPlano(if (copiado) tr("\u00a1Copiado!") else NeoText.get("lute.share")) {
            clip.setText(AnnotatedString(x.texto))
            copiado = true
        }
    }
}

@Composable
private fun Clasificacion(f: LuteBridge.Foto, libre: Boolean) {
    val forma = RoundedCornerShape(12.dp)
    Column(Modifier.fillMaxWidth().clip(forma).background(Neo.Panel).border(1.dp, Neo.Borde, forma).padding(vertical = 4.dp)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Spacer(Modifier.width(24.dp))
            Text(NeoText.get("league.table.name"), color = Neo.TextoSuave, style = SUAVE, maxLines = 1, modifier = Modifier.weight(1f))
            Numero(NeoText.get("league.table.won"), Neo.TextoSuave)
            if (f.empates) Numero(NeoText.get("league.table.drawn"), Neo.TextoSuave)
            Numero(NeoText.get("league.table.lost"), Neo.TextoSuave)
            Numero(NeoText.get("league.table.points"), Neo.TextoSuave, 34.dp)
        }
        for (r in f.tabla) {
            val yo = r.quien.id == LuteEvent.YOU
            Row(
                Modifier.fillMaxWidth().background(if (yo) Neo.Acento.copy(alpha = 0.16f) else Color.Transparent)
                    // Los mazos de los demas, cuando ya no hay nada que ocultar.
                    .clickable(enabled = libre && f.acabado && !yo) { LuteBridge.verMazo(r.quien.id) }
                    .heightIn(min = 38.dp).padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("" + r.puesto, color = Neo.TextoSuave, style = NORMAL, textAlign = TextAlign.Center, maxLines = 1, modifier = Modifier.width(24.dp))
                CaraDeRival(r.quien.cara, r.quien.nombre, 28.dp)
                Text(r.quien.nombre, color = if (r.fuera) Neo.TextoSuave else Neo.Texto, style = if (yo) NEGRITA else NORMAL, maxLines = 1,
                    overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(horizontal = 7.dp))
                if (r.fuera) Text(NeoText.get("lute.out"), color = Neo.TextoSuave, style = SUAVE, maxLines = 1, modifier = Modifier.padding(end = 6.dp))
                Numero("" + r.ganados)
                if (f.empates) Numero("" + r.empatados)
                Numero("" + r.perdidos)
                Text("" + r.puntos, color = Neo.Texto, style = NEGRITA, textAlign = TextAlign.Center, modifier = Modifier.width(34.dp))
            }
        }
    }
    if (f.acabado) Text(NeoText.get("lute.standings.decks"), color = Neo.TextoSuave, style = SUAVE, modifier = Modifier.padding(8.dp))
}

@Composable
private fun LaRonda(f: LuteBridge.Foto, libre: Boolean) {
    // Al pasar de ronda, la nueva.
    var vista by rememberSaveable(f.id, f.actual) { mutableIntStateOf(f.actual) }
    PanelDeLiga(NeoText.get("lute.rounds")) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (f.rondas.size > 1) Opciones(f.rondas.map { "" + it.numero }, vista - 1) { vista = it + 1 }
            val r = f.rondas.getOrNull(vista - 1) ?: return@Column
            r.parado?.let { Text(it, color = Neo.Texto, style = TextStyle(fontSize = 15.sp, fontWeight = FontWeight.Bold)) }
            for (p in r.partidos) {
                if (p.a.id == LuteEvent.YOU) ElTuyo(p) else ElDeOtros(p, libre && f.paso != LuteEvent.Step.ANTE)
            }
            r.nota?.let { Text(it, color = Neo.TextoSuave, style = SUAVE) }
        }
    }
}

@Composable
private fun ElTuyo(p: LuteBridge.Partido) {
    val forma = RoundedCornerShape(10.dp)
    Row(Modifier.fillMaxWidth().clip(forma).background(Neo.Mesa).border(1.dp, Neo.Borde, forma).padding(10.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Lado(p.a, p.pieA, Modifier.weight(1f))
        Text(p.marcador ?: NeoText.get("league.vs"), style = TextStyle(fontSize = 20.sp, fontWeight = FontWeight.Bold), maxLines = 1,
            color = if (p.marcador == null || p.gana < 0) Neo.TextoSuave else if (p.gana == p.a.id) Neo.Valido else Neo.Peligro,
            modifier = Modifier.padding(horizontal = 8.dp))
        Lado(p.b, p.pieB, Modifier.weight(1f))
    }
}

@Composable
private fun Lado(q: LuteBridge.Quien, pie: String, modifier: Modifier) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        CaraDeRival(q.cara, q.nombre, 52.dp)
        Spacer(Modifier.height(4.dp))
        Text(q.nombre, color = Neo.Texto, style = NEGRITA, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(pie, color = Neo.TextoSuave, style = SUAVE)
    }
}

@Composable
private fun ElDeOtros(p: LuteBridge.Partido, libre: Boolean) {
    Column {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Uno(p.a, p, Modifier.weight(1f), derecha = false)
            Text(p.marcador ?: NeoText.get("league.vs"), color = if (p.marcador == null) Neo.TextoSuave else Neo.Texto, style = NEGRITA,
                maxLines = 1, modifier = Modifier.padding(horizontal = 8.dp))
            Uno(p.b, p, Modifier.weight(1f), derecha = true)
        }
        if (p.marcador == null) Row(Modifier.fillMaxWidth().padding(top = 5.dp), horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally)) {
            BotonPlano(NeoText.get("league.simulate"), libre) { LuteBridge.simular(p) }
            BotonPlano(NeoText.get("league.watch"), libre) { LuteBridge.mirar(p) }
        }
    }
}

@Composable
private fun Uno(q: LuteBridge.Quien, p: LuteBridge.Partido, modifier: Modifier, derecha: Boolean) {
    val perdio = p.marcador != null && p.gana != q.id
    val nombre: @Composable RowScope.() -> Unit = {
        Text(q.nombre, color = if (perdio) Neo.TextoSuave else Neo.Texto, style = if (p.gana == q.id) NEGRITA else NORMAL, maxLines = 1,
            overflow = TextOverflow.Ellipsis, textAlign = if (derecha) TextAlign.End else TextAlign.Start, modifier = Modifier.weight(1f))
    }
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
        if (derecha) nombre()
        CaraDeRival(q.cara, q.nombre, 28.dp)
        if (!derecha) nombre()
    }
}

@Composable
private fun LoTuyo(f: LuteBridge.Foto, libre: Boolean, preguntar: (PreguntaDeConquista) -> Unit) {
    PanelDeLiga(NeoText.get("lute.deck")) {
        if (!f.acabado) Text(f.mazo, color = if (f.listo) Neo.Texto else Neo.Aviso, style = NORMAL)
        Text(f.coleccion, color = Neo.TextoSuave, style = SUAVE)
        if (!f.acabado) {
            Spacer(Modifier.height(8.dp))
            // Sin mazo no hay nada que perder: no se pregunta.
            BotonPlano(NeoText.get("league.decks.auto"), libre, resaltado = !f.listo) {
                if (!f.listo) LuteBridge.montarSolo()
                else preguntar(PreguntaDeConquista(NeoText.get("league.decks.auto"), NeoText.get("lute.deck.auto.ask"),
                    NeoText.get("league.decks.auto")) { LuteBridge.montarSolo() })
            }
        }
    }
}

@Composable
private fun Cartas(cartas: List<CardBrief>) = FilaQueSalta {
    val vistas = cartas.take(12)
    vistas.forEachIndexed { i, c -> CartaTocable(c, Modifier.width(76.dp), serie = vistas, enSerie = i) { Zoom.mostrarEnSerie(vistas, i) } }
}

// ----------------------------------------------------------------------
// Elegir cartas: la apuesta, o las que das en un cambio
// ----------------------------------------------------------------------

@Composable
internal fun LuteElegir(e: LuteBridge.Eleccion, onVolver: () -> Unit) {
    val libre = !LuteBridge.ocupado
    Column(Modifier.fillMaxSize()) {
        CabeceraDeModo(e.titulo, e.subtitulo, onVolver = onVolver, compacta = true)
        if (e.tratos.isNotEmpty()) Column(Modifier.padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Opciones(e.tratos, e.trato) { LuteBridge.trato(it) }
            if (e.colores.isNotEmpty()) Opciones(e.colores, e.color) { LuteBridge.color(it) }
        }
        RejillaDeCartas(
            e.cartas, Modifier.weight(1f).fillMaxWidth(), relleno = PaddingValues(12.dp),
            resaltada = { e.cuantas.getOrElse(it) { 0 } > 0 },
            rotulo = { e.rotulos.getOrElse(it) { "" } },
            onTocar = { LuteBridge.tocar(it) },
        )
        PieDeConquista(secundario = {
            Text(NeoText.get("lute.pick.count", e.van, e.total), color = Neo.Texto, style = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.Medium),
                modifier = Modifier.padding(vertical = 8.dp))
        }) {
            BotonGrande(e.boton, libre && e.completa) { LuteBridge.confirmar() }
        }
    }
}

// ----------------------------------------------------------------------
// El cuadro de lo que ha pasado
// ----------------------------------------------------------------------

@Composable
internal fun LuteCuadro(c: LuteBridge.Cuadro) = CuadroDeConquista(if (c.partes.isEmpty()) 460.dp else 620.dp) {
    Text(c.titulo, color = Neo.Texto, style = TextStyle(fontSize = 20.sp, fontWeight = FontWeight.Bold), textAlign = TextAlign.Center)
    if (c.linea.isNotEmpty()) {
        Spacer(Modifier.height(8.dp))
        Text(c.linea, color = Neo.TextoSuave, style = TextStyle(fontSize = 14.sp), textAlign = TextAlign.Center)
    }
    for ((titulo, cartas) in c.partes) {
        Spacer(Modifier.height(12.dp))
        Text(titulo, color = Neo.Aviso, style = NEGRITA)
        Spacer(Modifier.height(6.dp))
        androidx.compose.foundation.layout.FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally), verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            cartas.forEachIndexed { i, x ->
                CartaTocable(x, Modifier.width(if (cartas.size > 3) 92.dp else 128.dp), serie = cartas, enSerie = i) { Zoom.mostrarEnSerie(cartas, i) }
            }
        }
    }
    Spacer(Modifier.height(16.dp))
    BotonGrande(NeoText.get("rogue.ok")) { cerrarCuadro() }
}
