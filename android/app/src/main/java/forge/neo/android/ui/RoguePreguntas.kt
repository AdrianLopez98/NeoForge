package forge.neo.android.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import forge.gamemodes.rogue.effect.BazaarItem
import forge.item.PaperCard
import forge.neo.NeoText
import forge.neo.android.engine.DeckLoader
import forge.neo.android.engine.RogueBridge
import forge.neo.android.engine.RogueBridge.Pregunta
import forge.neo.rogue.RoguePrompts
import forge.neo.rogue.RogueText

/**
 * LO QUE PREGUNTA ROGUE COMMANDER, en pantalla (decision 718).
 *
 * Las doce preguntas de `RoguePrompts` llegan en cinco formas
 * ([RogueBridge.Pregunta]): aviso, resultado, elegir cartas, opciones con texto
 * (NPC, tutorial, evento, cofre, santuario) y el bazar.  Son los dialogos de
 * Forge (`CardRewardDialog`, `EventDialog`, `ChestDialog`, `SanctumDialog`,
 * `NPCDialog`, `BazaarDialog`) con la estetica de aqui, igual que en el
 * escritorio (`RogueDialogs`).
 *
 * Todas tienen "Ver el mapa" (principio 7; si hay mapa, [RogueBridge.hayMapaQueMirar]): aparta la pregunta SIN contestarla,
 * y se vuelve con "Volver a la pregunta".  Y las que miran el mazo lo abren en
 * otra capa ([onVerMazo]), que no borra la pregunta (principio 10).
 */
@Composable
internal fun RoguePreguntaDialogo(p: Pregunta, onVerMazo: () -> Unit) {
    Box(
        Modifier
            .fillMaxSize()
            .background(Neo.Mesa.copy(alpha = 0.78f))
            // El fondo no hace nada al tocarlo: la pregunta se contesta con sus botones.
            .clickable(enabled = false) {},
        contentAlignment = Alignment.Center,
    ) {
        BoxWithConstraints(Modifier.fillMaxSize().padding(14.dp), contentAlignment = Alignment.Center) {
            val altoMax = maxHeight
            Column(
                Modifier
                    .widthIn(max = 980.dp)
                    .heightIn(max = altoMax)
                    .clipShape()
                    .background(Neo.Panel)
                    .border(1.dp, Neo.Borde, RoundedCornerShape(10.dp))
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        p.titulo,
                        Modifier.weight(1f),
                        color = Neo.Texto,
                        style = TextStyle(fontSize = 18.sp, fontWeight = FontWeight.Bold),
                    )
                    if (RogueBridge.hayMapaQueMirar) {
                        BotonPlano(NeoText.get("rogue.peekMap")) { RogueBridge.mirando = true }
                    }
                }
                when (p) {
                    is Pregunta.Aviso -> Aviso(p)
                    is Pregunta.Dado -> {
                        // En un movil tumbado el texto puede no caber: desplaza, y el boton se queda.
                        Box(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
                            DadoQueSeQueda(p.caras, p.resultado, p.texto, Modifier.fillMaxWidth())
                        }
                        Pie { BotonGrande(NeoText.get("rogue.ok")) { RogueBridge.contestar(true) } }
                    }
                    is Pregunta.Resultado -> Resultado(p)
                    is Pregunta.Cartas -> Cartas(p, onVerMazo)
                    is Pregunta.Opciones -> Opciones(p, onVerMazo)
                    is Pregunta.Bazar -> Bazar(p, onVerMazo)
                }
            }
        }
    }
}

private fun Modifier.clipShape(): Modifier = this.clip(RoundedCornerShape(10.dp))

@Composable
private fun Texto(s: String) {
    if (s.isBlank()) return
    Text(s, color = Neo.Texto, style = TextStyle(fontSize = 14.sp, lineHeight = 19.sp))
}

@Composable
private fun Pie(contenido: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit) {
    // En un movil de pie no caben todos en una fila: saltan a la siguiente
    // (24-11-2026; antes el boton principal se quedaba en una raya).
    if (LocalPantallaEstrecha.current) {
        FilaQueSaltaFila(Modifier.fillMaxWidth(), contenido = contenido)
        return
    }
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End),
        verticalAlignment = Alignment.CenterVertically,
        content = contenido,
    )
}

@Composable
private fun androidx.compose.foundation.layout.ColumnScope.Aviso(p: Pregunta.Aviso) {
    Column(Modifier.weight(1f, fill = false).heightIn(max = 520.dp).verticalScroll(rememberScrollState())) { Texto(p.texto) }
    Pie {
        if (p.no.isNotBlank()) BotonPlano(p.no) { RogueBridge.contestar(false) }
        BotonGrande(p.si) { RogueBridge.contestar(true) }
    }
}


@Composable
private fun androidx.compose.foundation.layout.ColumnScope.Resultado(p: Pregunta.Resultado) {
    LazyColumn(Modifier.weight(1f, fill = false).heightIn(max = 520.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (p.texto.isNotBlank()) item { Texto(p.texto) }
        items(p.secciones) { s ->
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (s.rotulo.isNotBlank()) {
                    Text(s.rotulo, color = Neo.Aviso, style = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.Bold))
                }
                Texto(s.texto)
                if (s.cartas.isNotEmpty()) FilaDeCartas(s.cartas)
            }
        }
    }
    Pie { BotonGrande(NeoText.get("rogue.ok")) { RogueBridge.contestar(true) } }
}

/** Cartas en fila que se desplaza; pulsacion larga para leerlas. */
@Composable
private fun FilaDeCartas(cartas: List<PaperCard>, ancho: androidx.compose.ui.unit.Dp = 110.dp) {
    val breves = remember(cartas) { cartas.map { DeckLoader.retratarCarta(it) } }
    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        itemsIndexed(breves) { i, b ->
            CartaTocable(b, Modifier.width(ancho), serie = breves, enSerie = i)
        }
    }
}

@Composable
private fun androidx.compose.foundation.layout.ColumnScope.Cartas(p: Pregunta.Cartas, onVerMazo: () -> Unit) {
    val elegidas = remember(p) { mutableStateListOf<Int>() }
    var filtro by remember(p) { mutableStateOf("") }
    val breves = remember(p) { p.cartas.map { DeckLoader.retratarCarta(it) } }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        if (p.oro != null) {
            Pastilla(tr("Oro"), p.oro.toString(), Neo.Aviso)
        }
        Text(
            if (p.min == p.max) "${elegidas.size} / ${p.max}" else "${elegidas.size} (${p.min}-${p.max})",
            color = Neo.TextoSuave, style = TextStyle(fontSize = 13.sp),
        )
        Spacer(Modifier.weight(1f))
        if (p.volverATirar != null) {
            BotonPlano(p.volverATirar, habilitado = p.puedeVolverATirar) {
                RogueBridge.contestar(RogueBridge.VOLVER_A_TIRAR)
            }
        }
        BotonPlano(NeoText.get("rogue.viewDeck"), onPulsar = onVerMazo)
    }
    if (p.porNombre) {
        CampoDeTexto(filtro, Modifier.fillMaxWidth(), marcador = tr("Buscar")) { filtro = it }
    }
    val visibles = remember(p, filtro) {
        p.cartas.indices.filter { filtro.isBlank() || p.cartas[it].name.contains(filtro, ignoreCase = true) }
    }
    RejillaDeCartas(
        cartas = visibles.map { breves[it] },
        // Lo que quede de alto, con su tope: si no, en un movil tumbado la
        // rejilla se comia la ventana y el boton de aceptar quedaba fuera
        // (24-11-2026, "I pick the rewards but there's no confirmation").
        modifier = Modifier.weight(1f, fill = false).heightIn(max = 460.dp),
        ancho = 120.dp,
        relleno = PaddingValues(4.dp),
        resaltada = { visibles[it] in elegidas },
        rotulo = { if (p.porNombre) p.cartas[visibles[it]].name else "" },
        onTocar = { i ->
            val real = visibles[i]
            if (real in elegidas) {
                elegidas.remove(real)
            } else if (p.max == 1) {
                elegidas.clear()
                elegidas.add(real)
            } else if (elegidas.size < p.max) {
                elegidas.add(real)
            }
        },
    )
    Pie {
        if (p.min == 0 && p.max > 0 && p.oro != null) {
            BotonPlano(NeoText.get("rogue.skip")) { RogueBridge.contestar(emptyList<PaperCard>()) }
        }
        BotonGrande(NeoText.get("rogue.ok"), habilitado = elegidas.size >= p.min && elegidas.size <= p.max) {
            RogueBridge.contestar(elegidas.sorted().map { p.cartas[it] })
        }
    }
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun androidx.compose.foundation.layout.ColumnScope.Opciones(p: Pregunta.Opciones, onVerMazo: () -> Unit) {
    var pagina by remember(p) { mutableIntStateOf(0) }
    val ultima = p.paginas.isEmpty() || pagina >= p.paginas.size - 1
    Column(
        Modifier.weight(1f, fill = false).heightIn(max = 520.dp).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (p.paginas.isNotEmpty()) {
            val pagina0 = p.paginas[pagina.coerceIn(0, p.paginas.size - 1)]
            if (p.cara != null) {
                // La cara de quien habla, a la izquierda (NPCDialog de Forge).
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    CaraDeForge(p.cara)
                    Column(Modifier.weight(1f)) { Texto(pagina0) }
                }
            } else {
                Texto(pagina0)
            }
            if (ultima) Pastillas(p.pastillas)
        }
        if (ultima && p.opciones.isNotEmpty()) {
            if (p.enFila) {
                // SALTAN DE LINEA SI NO CABEN (Discord, 29-11-2026, captura del
                // cofre en un movil en vertical: la segunda opcion quedaba
                // estrujada en una columna de una letra).  Iban en un Row de
                // columnas de 230 dp; en vertical caben una por linea.
                androidx.compose.foundation.layout.FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxWidth()) {
                    p.opciones.forEachIndexed { i, o ->
                        Column(Modifier.width(230.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            if (o.carta != null) {
                                val b = remember(o.carta) { DeckLoader.retratarCarta(o.carta) }
                                CartaTocable(b, Modifier.width(140.dp), apagada = !o.activa) {
                                    RogueBridge.contestar(i)
                                }
                            }
                            OpcionDeDosLineas(o) { RogueBridge.contestar(i) }
                        }
                    }
                }
            } else {
                p.opciones.forEachIndexed { i, o -> OpcionDeDosLineas(o) { RogueBridge.contestar(i) } }
            }
        }
    }
    Pie {
        if (p.tutorial) BotonPlano(NeoText.get("rogue.skipTutorials")) { RogueBridge.contestar(RogueBridge.SALTAR) }
        if (p.saltar != null && ultima) BotonPlano(p.saltar) { RogueBridge.contestar(RogueBridge.SALTAR) }
        if (p.tiradas > 0 && ultima) {
            BotonPlano(NeoText.get("rogue.rerollsLeft", p.tiradas)) { RogueBridge.contestar(RogueBridge.VOLVER_A_TIRAR) }
        }
        if (!p.tutorial && RogueBridge.mazoDeLaRun() != null && p.opciones.isNotEmpty()) {
            BotonPlano(NeoText.get("rogue.viewDeck"), onPulsar = onVerMazo)
        }
        Spacer(Modifier.weight(1f))
        if (!ultima) {
            BotonGrande(NeoText.get("rogue.continue")) { pagina++ }
        } else if (p.opciones.isEmpty()) {
            BotonGrande(NeoText.get("rogue.continue")) { RogueBridge.contestar(-1) }
        }
    }
}

/** Una cara de la hoja de avatares de Forge (la misma numeracion que el PC). */
@Composable
internal fun CaraDeForge(indice: Int, lado: androidx.compose.ui.unit.Dp = 100.dp) {
    val opcion by androidx.compose.runtime.produceState<Personalizacion.Opcion?>(null, indice) {
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            Personalizacion.opcionDeCara("sprite:avatar:$indice")
        }
    }
    val imagen = imagenDeOpcion(opcion, 200)
    Box(
        Modifier
            .size(lado)
            .clipShape()
            .background(Neo.Mesa)
            .border(1.dp, Neo.Borde, RoundedCornerShape(10.dp))
            .padding(4.dp),
    ) {
        if (imagen != null) {
            androidx.compose.foundation.Image(imagen, null, Modifier.fillMaxSize(),
                contentScale = androidx.compose.ui.layout.ContentScale.Fit)
        }
    }
}

/** Una opcion de dos lineas, lo que es y que hace (`RogueButtonHelper.createChoiceButton`). */
@Composable
private fun OpcionDeDosLineas(o: RogueBridge.Opcion, onElegir: () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .clipShape()
            .background(if (o.activa) Neo.Mesa else Neo.Mesa.copy(alpha = 0.5f))
            .border(1.dp, if (o.activa) Neo.Borde else Neo.Borde.copy(alpha = 0.4f), RoundedCornerShape(10.dp))
            .clickable(enabled = o.activa, onClick = onElegir)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Text(o.rotulo, color = if (o.activa) Neo.Texto else Neo.TextoSuave,
            style = TextStyle(fontSize = 15.sp, fontWeight = FontWeight.SemiBold))
        if (o.descripcion.isNotBlank()) {
            Text(o.descripcion, color = Neo.TextoSuave, style = TextStyle(fontSize = 13.sp, lineHeight = 17.sp))
        }
        if (o.porQueNo.isNotBlank()) {
            Text(o.porQueNo, color = Neo.Peligro, style = TextStyle(fontSize = 12.sp))
        }
        Pastillas(o.pastillas)
    }
}

/**
 * LO QUE NOMBRA UNA OPCION, para mirarlo antes de elegirla (decision 740,
 * Discord 27-11-2026: *"I can't check what it actually is"*).  Una carta (azul)
 * se amplia; una palabra del modo (ambar) despliega su explicacion debajo.
 * Tocar una pastilla NO elige la opcion: el toque se lo queda ella.
 * Lo saca `RoguePreviews` del jar, lo mismo que el PC.
 */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun Pastillas(items: List<forge.neo.rogue.RoguePreviews.Item>) {
    if (items.isEmpty()) return
    var abierta by remember(items) { mutableStateOf<String?>(null) }
    androidx.compose.foundation.layout.FlowRow(
        Modifier.padding(top = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        items.forEach { it ->
            val esCarta = it.isCard
            Text(
                (if (esCarta) "▣ " else "? ") + it.title,
                color = Neo.Texto,
                style = TextStyle(fontSize = 13.sp),
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(Neo.Panel)
                    .border(1.dp, if (esCarta) Neo.Acento else Neo.Aviso, RoundedCornerShape(50))
                    .clickable {
                        if (esCarta) {
                            Zoom.mostrar(DeckLoader.retratarCarta(it.card))
                        } else {
                            abierta = if (abierta == it.title) null else it.title
                        }
                    }
                    .padding(horizontal = 12.dp, vertical = 6.dp),
            )
        }
    }
    val hint = items.firstOrNull { !it.isCard && it.title == abierta }
    if (hint != null) {
        Text(hint.title + ": " + hint.hint, color = Neo.TextoSuave,
            style = TextStyle(fontSize = 12.sp, lineHeight = 16.sp), modifier = Modifier.padding(top = 2.dp))
    }
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun androidx.compose.foundation.layout.ColumnScope.Bazar(p: Pregunta.Bazar, onVerMazo: () -> Unit) {
    val marcados = remember(p) { mutableStateListOf<BazaarItem>() }
    val cartas = remember(p) {
        p.articulos.filter { it.type() == BazaarItem.Type.CARD || it.type() == BazaarItem.Type.CURIO }
    }
    val especiales = remember(p) { p.articulos - cartas.toSet() }
    var pestanya by remember(p) { mutableIntStateOf(if (especiales.isEmpty()) 0 else p.pestanya) }
    val total = RogueBridge.costeDelBazar(marcados)
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Pastilla(tr("Oro"), p.oro.toString(), Neo.Aviso)
        Text(NeoText.get("rogue.bazaar.cost", total, p.oro - total), color = Neo.TextoSuave,
            style = TextStyle(fontSize = 13.sp))
        Spacer(Modifier.weight(1f))
        if (especiales.isNotEmpty()) {
            Chip(NeoText.get("rogue.bazaar.cards"), pestanya == 0) { pestanya = 0 }
            Chip(NeoText.get("rogue.bazaar.special"), pestanya == 1) { pestanya = 1 }
        }
    }
    val lista = if (pestanya == 0) cartas else especiales
    // Rejilla y no fila, como el BazaarView del escritorio: en fila solo se veian
    // cuatro de diez y el resto quedaba escondido a la derecha.
    androidx.compose.foundation.lazy.grid.LazyVerticalGrid(
        columns = androidx.compose.foundation.lazy.grid.GridCells.Adaptive(150.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.weight(1f, fill = false).heightIn(max = 480.dp),
    ) {
        items(lista) { item ->
            val marcado = item in marcados
            Column(
                Modifier
                    .fillMaxWidth()
                    .clipShape()
                    .border(2.dp, if (marcado) Neo.Valido else Neo.Borde, RoundedCornerShape(10.dp))
                    // Pulsacion larga: la carta ampliada (decision 730); tocar sigue marcandola.
                    .combinedClickable(
                        onClick = {
                            if (marcado) {
                                marcados.remove(item)
                            } else if (RogueBridge.costeDelBazar(marcados) + item.price <= p.oro) {
                                marcados.add(item)
                            }
                        },
                        onLongClick = { item.card()?.let { Zoom.mostrar(DeckLoader.retratarCarta(it)) } },
                    )
                    .padding(6.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                val carta = item.card()
                if (carta != null) {
                    val b = remember(carta) { DeckLoader.retratarCarta(carta) }
                    CardFace(b, Modifier.fillMaxWidth())
                }
                val efecto = item.traitEffect()
                if (item.type() == BazaarItem.Type.TRAIT && efecto != null) {
                    Text(RogueText.clean(efecto.displayName), color = Neo.Texto,
                        style = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.SemiBold))
                    Text(RogueText.clean(efecto.description), color = Neo.TextoSuave, style = TextStyle(fontSize = 11.sp))
                } else if (item.type() == BazaarItem.Type.CARRY_CARD && item.carryCardType() != null) {
                    Text(NeoText.get("rogue.carry." + item.carryCardType().name.lowercase()), color = Neo.TextoSuave,
                        style = TextStyle(fontSize = 11.sp))
                }
                Text(
                    if (item.isDiscounted) NeoText.get("rogue.priceDiscount", item.basePrice, item.price)
                    else NeoText.get("rogue.price", item.price),
                    color = if (item.isDiscounted) Neo.Valido else Neo.Aviso,
                    style = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.Bold),
                )
            }
        }
    }
    Pie {
        BotonPlano(NeoText.get("rogue.bazaar.leave")) {
            RogueBridge.contestar(RoguePrompts.BazaarAnswer(false, emptySet(), pestanya))
        }
        if (p.volverATirar != null) {
            BotonPlano(p.volverATirar, habilitado = p.puedeVolverATirar) {
                RogueBridge.contestar(RoguePrompts.BazaarAnswer(true, emptySet(), pestanya))
            }
        }
        BotonPlano(NeoText.get("rogue.viewDeck"), onPulsar = onVerMazo)
        Spacer(Modifier.weight(1f))
        BotonGrande(NeoText.get("rogue.bazaar.buy"), habilitado = marcados.isNotEmpty()) {
            RogueBridge.contestar(RoguePrompts.BazaarAnswer(false, LinkedHashSet(marcados), pestanya))
        }
    }
}
