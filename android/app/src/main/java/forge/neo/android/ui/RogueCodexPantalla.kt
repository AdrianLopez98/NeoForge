package forge.neo.android.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import forge.gamemodes.rogue.CodexHelper.JournalEntry
import forge.neo.android.engine.DeckLoader
import forge.neo.android.engine.RogueBridge
import forge.neo.rogue.RogueCodex
import forge.neo.rogue.RogueCodex.Tab
import forge.neo.rogue.RogueText
import forge.util.Localizer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * EL CODEX DE ROGUE COMMANDER (decision 828): estadisticas, las cartas vistas y
 * conseguidas de cada comandante, los Planebounds con los que te has cruzado, los
 * rasgos y el diario.  Que hay en cada apartado lo dice [RogueCodex], el mismo del
 * escritorio (`RogueCodexScreen`); aqui solo se pinta.
 *
 * En ancho, la lista a la izquierda y lo elegido a la derecha.  De pie no caben
 * las dos: primero la lista y al tocar, lo elegido ([RogueBridge.codexEnDetalle];
 * Atras vuelve a la lista).
 *
 * ⚠️ Una carta que no conoces es un dorso y NADA mas: ni se amplia ni se sabe
 * cual es.
 */
@Composable
internal fun RogueCodexPantalla(onVolver: () -> Unit, onPreguntar: (String, String, () -> Unit) -> Unit) {
    val l = Localizer.getInstance()
    val codex = RogueBridge.codex
    var tab by remember { mutableStateOf(Tab.STATS) }
    val estrecha = LocalPantallaEstrecha.current
    // En ancho se ven las dos: no hay detalle del que volver (ni al girar el movil).
    LaunchedEffect(estrecha) { if (!estrecha) RogueBridge.codexEnDetalle = false }
    Column(Modifier.fillMaxSize()) {
        CabeceraDeModo(l.getMessage("lblRogueCodex"), compacta = true, onVolver = {
            if (RogueBridge.codexEnDetalle) RogueBridge.codexEnDetalle = false else onVolver()
        }) {
            FilaQueSaltaFila(if (estrecha) Modifier.fillMaxWidth() else Modifier, alFinal = !estrecha) {
                for (t in Tab.values()) {
                    Chip(t.label(), t == tab) {
                        tab = t
                        RogueBridge.codexEnDetalle = false
                    }
                }
            }
        }
        if (codex == null) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = Neo.Acento)
            }
            return@Column
        }
        // La key: al volver a leerlo (los tutoriales borrados) lo elegido era de otra lectura.
        key(codex, tab) {
            when (tab) {
                Tab.STATS -> Estadisticas(codex, estrecha, onPreguntar)
                Tab.COMMANDERS -> ListaYCartas(codex, tab, codex.commanders(), estrecha)
                Tab.PLANEBOUNDS -> ListaYCartas(codex, tab, codex.planebounds(), estrecha)
                Tab.TRAITS -> PaginaDeCartas(null) { codex.traits() }
                Tab.JOURNAL -> Diario(codex, estrecha)
            }
        }
    }
}

// ----------------------------------------------------------------------

@Composable
private fun Estadisticas(codex: RogueCodex, estrecha: Boolean, onPreguntar: (String, String, () -> Unit) -> Unit) {
    val l = Localizer.getInstance()
    val bloque: @Composable (RogueCodex.Stats, Modifier) -> Unit = { s, m ->
        Column(m.clip(RoundedCornerShape(10.dp)).background(Neo.Panel)
            .border(1.dp, Neo.Borde, RoundedCornerShape(10.dp)).padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Rotulo(s.title)
            for (linea in s.lines) Text(linea, color = Neo.Texto, style = TextStyle(fontSize = 14.sp))
        }
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (estrecha) {
            for (s in codex.stats()) bloque(s, Modifier.fillMaxWidth())
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                for (s in codex.stats()) bloque(s, Modifier.weight(1f))
            }
        }
        // Como en Forge: lo de borrar, solo aqui.
        FilaQueSaltaFila(Modifier.fillMaxWidth(), alFinal = false) {
            BotonPlano(l.getMessage("lblRogueResetProgress")) {
                onPreguntar(l.getMessage("lblRogueResetGameProgression"),
                    RogueText.clean(l.getMessage("lblRogueResetProgressConfirm"))) { RogueBridge.borrarProgreso() }
            }
            BotonPlano(l.getMessage("lblRogueResetTutorials")) {
                onPreguntar(l.getMessage("lblRogueResetTutorials"),
                    RogueText.clean(l.getMessage("lblRogueResetTutorialsConfirm"))) { RogueBridge.borrarTutoriales() }
            }
        }
    }
}

// ----------------------------------------------------------------------
// La lista y lo elegido
// ----------------------------------------------------------------------

/** En ancho, las dos a la vez; de pie, una u otra. */
@Composable
private fun DosPartes(estrecha: Boolean, lista: @Composable (Modifier) -> Unit, detalle: @Composable () -> Unit) {
    if (estrecha) {
        if (RogueBridge.codexEnDetalle) detalle() else lista(Modifier.fillMaxSize())
    } else {
        Row(Modifier.fillMaxSize()) {
            lista(Modifier.width(230.dp).fillMaxHeight())
            Box(Modifier.weight(1f).fillMaxHeight()) { detalle() }
        }
    }
}

@Composable
private fun ListaYCartas(codex: RogueCodex, tab: Tab, lista: List<RogueCodex.Choice>, estrecha: Boolean) {
    var elegido by remember { mutableStateOf(RogueCodex.first(lista)) }
    // Aqui y no dentro: de pie la lista se quita al abrir uno, y volveria arriba del todo.
    val donde = remember { LazyListState() }
    DosPartes(estrecha, lista = { m ->
        LazyColumn(m, state = donde, contentPadding = PaddingValues(start = 12.dp, end = 8.dp, bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)) {
            lista.forEachIndexed { i, c ->
                if (c.group != null && c.group != lista.getOrNull(i - 1)?.group) {
                    item { Rotulo(c.group, Modifier.padding(start = 4.dp, top = 8.dp, bottom = 2.dp)) }
                }
                item {
                    Fila(c.label, marcada = !estrecha && c === elegido, apagada = !c.open, avatar = c.avatar) {
                        elegido = c
                        RogueBridge.codexEnDetalle = estrecha
                    }
                }
            }
        }
    }, detalle = {
        val c = elegido
        if (c == null) {
            Vacio(RogueCodex.nothingToOpen(tab))
        } else {
            key(c) { PaginaDeCartas(c) { codex.page(c) } }
        }
    })
}

@Composable
private fun Fila(texto: String, marcada: Boolean, apagada: Boolean = false, avatar: Int = -1, onTocar: () -> Unit) {
    val forma = RoundedCornerShape(8.dp)
    // El borde esta siempre y solo cambia de color: elegir no mueve nada.
    Row(
        Modifier.fillMaxWidth().alpha(if (apagada) 0.45f else 1f).clip(forma)
            .background(if (marcada) Neo.Aviso.copy(alpha = 0.14f) else Neo.Panel)
            .border(1.5.dp, if (marcada) Neo.Aviso else Neo.Borde, forma)
            .clickable(enabled = !apagada, onClick = onTocar)
            .padding(horizontal = 8.dp, vertical = if (avatar >= 0) 4.dp else 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (avatar >= 0) CaraDeForge(avatar, 42.dp)
        Text(texto, color = Neo.Texto, style = TextStyle(fontSize = 14.sp), modifier = Modifier.weight(1f))
    }
}

@Composable
private fun Rotulo(texto: String, modifier: Modifier = Modifier) {
    Text(texto, color = Neo.Aviso, style = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.Bold), modifier = modifier)
}

// ----------------------------------------------------------------------
// Las cartas
// ----------------------------------------------------------------------

/** Una pagina con sus cartas ya retratadas (cuesta, y una bolsa pasa de trescientas: en el hilo de la run). */
private class PaginaLeida(val pagina: RogueCodex.Page) {
    /** Las que se pueden mirar, en orden: deslizar en la ampliada pasa de una a otra. */
    val conocidas = ArrayList<CardBrief>()
    val posicion = HashMap<RogueCodex.Entry, Int>()
    val planos = HashMap<RogueCodex.Entry, CardBrief>()

    init {
        for (s in pagina.sections) for (e in s.entries) {
            if (e.hidden()) continue
            val breve = DeckLoader.retratarCarta(e.card)
            if (s.plane) {
                planos[e] = breve
            } else {
                posicion[e] = conocidas.size
                conocidas.add(breve)
            }
        }
    }
}

@Composable
private fun PaginaDeCartas(clave: Any?, leer: () -> RogueCodex.Page?) {
    var leida by remember { mutableStateOf<PaginaLeida?>(null) }
    LaunchedEffect(clave) {
        RogueBridge.leerDelCodex({ leer()?.let { PaginaLeida(it) } }) { leida = it }
    }
    val p = leida
    if (p == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(color = Neo.Acento)
        }
        return
    }
    val dorso = dorsoDeMagic()
    LazyVerticalGrid(
        columns = GridCells.Adaptive(100.dp),
        contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Column(Modifier.padding(horizontal = 4.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                p.pagina.title?.let {
                    Text(it, color = Neo.Texto, style = TextStyle(fontSize = 17.sp, fontWeight = FontWeight.Bold))
                }
                Text(p.pagina.stats.joinToString("   ·   "), color = Neo.TextoSuave, style = TextStyle(fontSize = 12.sp))
            }
        }
        val secciones = p.pagina.sections.filter { it.entries.isNotEmpty() }
        var i = 0
        while (i < secciones.size) {
            val s = secciones[i++]
            val plano = secciones.getOrNull(i)?.takeIf { it.plane }
            if (plano != null) {
                // El comandante y su plano, uno al lado del otro (Forge).
                i++
                item(span = { GridItemSpan(maxLineSpan) }) {
                    FilaQueSaltaFila(Modifier.padding(horizontal = 4.dp), alFinal = false) {
                        Grupo(s.title) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                for (e in s.entries) Carta(e, p, dorso, Modifier.width(108.dp))
                            }
                        }
                        Grupo(plano.title) { p.planos[plano.entries[0]]?.let { Plano(it) } }
                    }
                }
                continue
            }
            item(span = { GridItemSpan(maxLineSpan) }) {
                Rotulo(s.title, Modifier.padding(start = 4.dp, top = 8.dp))
            }
            for (e in s.entries) item { Carta(e, p, dorso, Modifier.fillMaxWidth()) }
        }
    }
}

@Composable
private fun Grupo(titulo: String, contenido: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.padding(end = 10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Rotulo(titulo, Modifier.padding(top = 8.dp))
        contenido()
    }
}

@Composable
private fun Carta(e: RogueCodex.Entry, p: PaginaLeida, dorso: ImageBitmap?, modifier: Modifier) {
    val donde = p.posicion[e]
    if (donde == null) {
        Box(modifier.padding(4.dp).aspectRatio(5f / 7f).clip(RoundedCornerShape(6.dp)).background(Neo.Panel)) {
            if (dorso != null) Image(dorso, null, Modifier.fillMaxSize().alpha(0.6f), contentScale = ContentScale.FillBounds)
        }
        return
    }
    // Vista pero no conseguida: apagada (el velo gris de Forge), y se amplia igual.
    CartaTocable(p.conocidas[donde], modifier.alpha(if (e.dimmed()) 0.42f else 1f),
        serie = p.conocidas, enSerie = donde) { Zoom.mostrarEnSerie(p.conocidas, donde) }
}

/** Tumbado, como en el mapa. */
@Composable
private fun Plano(breve: CardBrief) {
    Box(
        Modifier.padding(4.dp).size(width = 140.dp, height = 100.dp).clip(RoundedCornerShape(6.dp))
            .combinedClickable(onClick = { Zoom.mostrar(breve) }, onLongClick = { Zoom.mostrar(breve) }),
        contentAlignment = Alignment.Center,
    ) {
        CardFace(breve, Modifier.requiredSize(100.dp, 140.dp).graphicsLayer { rotationZ = 90f })
    }
}

/** El dorso de Magic (la funda 0 de Forge), como el HIDDEN_CARD de Forge. */
@Composable
internal fun dorsoDeMagic(): ImageBitmap? {
    val opcion by produceState<Personalizacion.Opcion?>(null) {
        value = withContext(Dispatchers.IO) { Personalizacion.fundaDeRival(0) }
    }
    return imagenDeOpcion(opcion, 400)
}

// ----------------------------------------------------------------------
// El diario
// ----------------------------------------------------------------------

@Composable
private fun Diario(codex: RogueCodex, estrecha: Boolean) {
    val l = Localizer.getInstance()
    var elegida by remember { mutableStateOf<JournalEntry?>(codex.tutorials().firstOrNull() ?: codex.story().firstOrNull()) }
    val donde = remember { LazyListState() }
    DosPartes(estrecha, lista = { m ->
        LazyColumn(m, state = donde, contentPadding = PaddingValues(start = 12.dp, end = 8.dp, bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)) {
            for (historia in listOf(false, true)) {
                val entradas = if (historia) codex.story() else codex.tutorials()
                item {
                    Rotulo(l.getMessage(if (historia) "lblRogueJournalStory" else "lblRogueJournalTutorials"),
                        Modifier.padding(start = 4.dp, top = 8.dp, bottom = 2.dp))
                }
                if (entradas.isEmpty()) {
                    item {
                        Text(l.getMessage(if (historia) "lblRogueJournalNoStory" else "lblRogueJournalNoTutorials"),
                            color = Neo.TextoSuave, style = TextStyle(fontSize = 13.sp), modifier = Modifier.padding(start = 4.dp))
                    }
                }
                for (e in entradas) item {
                    Fila(RogueText.clean(e.title()), marcada = !estrecha && e.id() == elegida?.id()) {
                        elegida = e
                        RogueBridge.codexEnDetalle = estrecha
                    }
                }
            }
        }
    }, detalle = {
        elegida?.let { e ->
            key(e.id()) {
                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                    .padding(start = 16.dp, end = 16.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(RogueText.clean(e.title()), color = Neo.Texto, style = TextStyle(fontSize = 17.sp, fontWeight = FontWeight.Bold))
                    Text(RogueText.clean(e.text()), color = Neo.Texto, style = TextStyle(fontSize = 14.sp, lineHeight = 20.sp))
                }
            }
        }
    })
}
