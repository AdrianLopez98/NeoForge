package forge.neo.android.ui

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.PopupProperties
import forge.item.PaperCard
import forge.neo.NeoText
import forge.neo.android.engine.CreadorBridge
import forge.neo.card.CardText
import forge.neo.custom.CardDoctor
import forge.neo.custom.CardForm
import forge.neo.custom.CardFrame
import forge.neo.custom.CardGuide
import forge.neo.custom.CardPicture
import forge.neo.custom.CardPower
import forge.neo.custom.CustomCard
import forge.neo.custom.CustomCards
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * EL CREADOR DE CARTAS (decision 917): tus cartas, y al tocar una, sus casillas con la
 * carta tal y como va a quedar al lado.  No se puede guardar una mal escrita y siempre
 * se dice por que.  Las mismas opciones, textos y reglas que en el PC (`CardForm` y
 * `CardDoctor`, del jar).
 */
@Composable
fun CreadorFlow(onSalir: () -> Unit, onAviso: (String) -> Unit) {
    var editor by rememberSaveable { mutableStateOf(false) }
    var saliendo by remember { mutableStateOf<(() -> Unit)?>(null) }
    var buscando by remember { mutableStateOf(false) }
    var borrando by remember { mutableStateOf<List<String>?>(null) }
    var aMano by remember { mutableStateOf(false) }
    var ayuda by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(Unit) { CreadorBridge.recargar() }

    /** Antes de irse de una carta con cambios se pregunta: no hay forma de recuperarlos. */
    fun irse(luego: () -> Unit) {
        if (CreadorBridge.sinGuardar) saliendo = luego else luego()
    }

    BackHandler(enabled = Zoom.carta == null) {
        when {
            saliendo != null -> saliendo = null
            borrando != null -> borrando = null
            aMano -> aMano = false
            ayuda -> ayuda = false
            buscando -> buscando = false
            editor -> irse { editor = false }
            else -> onSalir()
        }
    }

    Box(Modifier.fillMaxSize().background(Neo.Mesa)) {
        if (!editor) {
            MisCartas(
                onVolver = onSalir,
                onNueva = { CreadorBridge.nueva(); editor = true },
                onPartir = { buscando = true },
                onAbrir = { CreadorBridge.abrir(it); editor = true },
            )
        } else {
            EditorDeCarta(
                onVolver = { irse { editor = false } },
                onBorrar = { e -> CreadorBridge.mazosCon(e) { borrando = it } },
                onAMano = { aMano = true },
                onAyuda = { ayuda = true },
                onAviso = onAviso,
            )
        }

        if (buscando) PartirDeUna(onCerrar = { buscando = false }) { real ->
            CreadorBridge.partirDe(real) { ok ->
                if (ok) {
                    buscando = false
                    editor = true
                } else {
                    onAviso(NeoText.get("custom.from.no", CardText.nameOf(real)))
                }
            }
        }
        if (CreadorBridge.rotas.isNotEmpty()) Mensaje(NeoText.get("custom.pending.title"), avisoDeRotas()) {
            CreadorBridge.rotas = emptyList()
        }
        if (ayuda) AyudaDeEscribir { ayuda = false }
        if (aMano) Confirmacion(
            titulo = NeoText.get("custom.hand"), detalle = NeoText.get("custom.hand.ask"),
            aceptar = NeoText.get("custom.hand"),
            onAceptar = { aMano = false; CreadorBridge.aMano() }, onCancelar = { aMano = false },
        )
        val e = CreadorBridge.editando
        borrando?.let { mazos ->
            if (e != null) Confirmacion(
                titulo = NeoText.get("custom.delete.title", e.name()),
                detalle = if (mazos.isEmpty()) NeoText.get("custom.delete.text")
                    else NeoText.get("custom.delete.decks", mazos.joinToString("\n")),
                aceptar = NeoText.get("custom.delete"),
                onAceptar = { borrando = null; CreadorBridge.borrar(e) { editor = false } },
                onCancelar = { borrando = null },
            )
        }
        saliendo?.let { luego ->
            Confirmacion(
                titulo = NeoText.get("custom.unsaved.title"), detalle = NeoText.get("custom.unsaved.text"),
                aceptar = NeoText.get("custom.unsaved.leave"), cancelar = NeoText.get("custom.unsaved.stay"),
                onAceptar = { saliendo = null; CreadorBridge.descartar(); luego() },
                onCancelar = { saliendo = null },
            )
        }
    }
}

/** El aviso de las que no se han podido cargar, con donde se arreglan. */
internal fun avisoDeRotas(): String =
    NeoText.get("custom.pending.text", CreadorBridge.rotas.joinToString("\n"), NeoText.get("menu.custom"))

// ----------------------------------------------------------------------
// Las tuyas
// ----------------------------------------------------------------------

@Composable
private fun MisCartas(onVolver: () -> Unit, onNueva: () -> Unit, onPartir: () -> Unit, onAbrir: (CustomCards.Entry) -> Unit) {
    var enTodos by remember { mutableStateOf(CreadorBridge.enTodosLados) }
    Column(Modifier.fillMaxSize()) {
        CabeceraDeModo(NeoText.get("custom.title"), NeoText.get("custom.subtitle"), onVolver = onVolver) {
            BotonPlano(NeoText.get("custom.from"), onPulsar = onPartir)
            Spacer(Modifier.width(8.dp))
            BotonGrande("+ " + NeoText.get("custom.new"), onPulsar = onNueva)
        }
        LazyColumn(
            Modifier.weight(1f).fillMaxWidth().padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (CreadorBridge.mias.isEmpty()) item {
                Text(NeoText.get("custom.none"), color = Neo.TextoSuave, style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(vertical = 18.dp))
            }
            items(CreadorBridge.mias, key = { it.file.name }) { e -> FilaMia(e) { onAbrir(e) } }
            // El ajuste del autor: apagado, tus cartas solo van donde tu las pongas.
            item(key = "todos") {
                Column(Modifier.padding(top = 14.dp, bottom = 22.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Opcion(NeoText.get("custom.everywhere"), { enTodos }) {
                        enTodos = !enTodos
                        CreadorBridge.ponerEnTodosLados(enTodos)
                    }
                    Nota(NeoText.get("custom.everywhere.note"))
                }
            }
        }
    }
}

@Composable
private fun FilaMia(e: CustomCards.Entry, onAbrir: () -> Unit) {
    val rota = e.paper() == null
    val forma = RoundedCornerShape(10.dp)
    Row(
        Modifier.fillMaxWidth().clip(forma).background(Neo.Panel)
            .border(1.dp, if (rota) Neo.Peligro.copy(alpha = 0.6f) else Neo.Borde, forma)
            .clickable(onClick = onAbrir).padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text((if (e.problems.isEmpty()) "" else "\u26a0 ") + e.name(), color = if (rota) Neo.Peligro else Neo.Texto,
                style = TextStyle(fontSize = 15.sp, fontWeight = FontWeight.SemiBold))
            Text(
                if (rota) NeoText.get("custom.broken")
                else if (e.card.advanced == null) CardForm.typeLine(e.card) else NeoText.get("custom.byHand"),
                color = Neo.TextoSuave, style = TextStyle(fontSize = 12.sp),
            )
        }
        val coste = remember(e) { CardForm.costSymbols(e.card).joinToString("") { "{$it}" } }
        CosteDeMana(coste, tamano = 18.dp)
    }
}

// ----------------------------------------------------------------------
// La carta y sus casillas
// ----------------------------------------------------------------------

@Composable
private fun EditorDeCarta(
    onVolver: () -> Unit, onBorrar: (CustomCards.Entry) -> Unit, onAMano: () -> Unit, onAyuda: () -> Unit,
    onAviso: (String) -> Unit,
) {
    val cambio = CreadorBridge.cambio
    // Se espera a que pares de escribir: comprobarla monta una partida de mentira.
    LaunchedEffect(cambio) {
        if (CreadorBridge.vista != null) delay(250)
        CreadorBridge.revisar()
    }
    val fallos = CreadorBridge.fallos
    val lista = fallos != null && CardDoctor.canSave(fallos)
    var grande by remember { mutableStateOf(false) }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().imePadding()) {
            CabeceraDeModo(NeoText.get("custom.title"), onVolver = onVolver, compacta = true) {
                val e = CreadorBridge.editando
                BotonPlano(NeoText.get("shortcuts.action.undo"), habilitado = CreadorBridge.sePuedeDeshacer) { CreadorBridge.deshacer() }
                Spacer(Modifier.width(8.dp))
                if (e != null) {
                    BotonPlano(NeoText.get("custom.delete")) { onBorrar(e) }
                    Spacer(Modifier.width(8.dp))
                }
                BotonGrande(NeoText.get("custom.save"), habilitado = lista && !CreadorBridge.ocupado) {
                    CreadorBridge.guardar(onAviso)
                }
            }
            if (LocalPantallaEstrecha.current) {
                // De pie: la carta en pequenyo y lo que le falta, siempre a la vista; tocarla la amplia.
                Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 6.dp)) {
                    // 152: por debajo de 150 la carta no lleva sus reglas (`CardFace`).
                    Carta(Modifier.width(152.dp)) { grande = true }
                    Spacer(Modifier.width(12.dp))
                    LoQueFalta(fallos, Modifier.weight(1f).heightIn(max = 212.dp).verticalScroll(rememberScrollState()))
                }
                Casillas(Modifier.weight(1f), onAMano, onAyuda, onAviso)
            } else {
                Row(Modifier.weight(1f).fillMaxWidth()) {
                    Casillas(Modifier.weight(1f).fillMaxHeight(), onAMano, onAyuda, onAviso)
                    BoxWithConstraints(Modifier.width(if (LocalPantallaCorta.current) 220.dp else 330.dp).fillMaxHeight()) {
                        // Que lo que le falta se vea sin deslizar.
                        val ancho = minOf(maxWidth - 28.dp, (maxHeight - 90.dp) * 5 / 7).coerceAtLeast(120.dp)
                        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(end = 20.dp, bottom = 12.dp),
                            horizontalAlignment = Alignment.CenterHorizontally) {
                            Carta(Modifier.width(ancho)) { grande = true }
                            Spacer(Modifier.height(10.dp))
                            LoQueFalta(fallos, Modifier.fillMaxWidth())
                        }
                    }
                }
            }
        }
        if (grande) {
            BackHandler { grande = false }
            Box(Modifier.fillMaxSize().background(Neo.Mesa.copy(alpha = 0.94f)).clickable { grande = false }.padding(18.dp),
                contentAlignment = Alignment.Center) {
                BoxWithConstraints {
                    Carta(Modifier.width(minOf(maxWidth, maxHeight * 5 / 7, 440.dp))) { grande = false }
                }
            }
        }
    }
}

@Composable
private fun Carta(modifier: Modifier, onTocar: () -> Unit) {
    val v = CreadorBridge.vista ?: return
    CardFace(v.carta, modifier.clickable(onClick = onTocar), arte = v.entera, propia = v.cara)
}

@Composable
private fun LoQueFalta(fallos: List<CardDoctor.Problem>?, modifier: Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(5.dp)) {
        if (fallos == null) return@Column
        val negrita = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.Bold)
        if (CreadorBridge.guardada) Text("\u2713 " + NeoText.get("custom.saved"), color = Neo.Valido, style = negrita)
        else if (CardDoctor.canSave(fallos)) Text("\u2713 " + NeoText.get("custom.ready"), color = Neo.Valido, style = negrita)
        else Text(NeoText.get("custom.notReady"), color = Neo.Peligro, style = negrita)
        for (p in fallos) {
            Text((if (p.error) "\u2022 " else "\u26a0 ") + p.text(), color = if (p.error) Neo.Texto else Neo.Aviso,
                style = TextStyle(fontSize = 12.sp))
        }
    }
}

@Composable
private fun Casillas(modifier: Modifier, onAMano: () -> Unit, onAyuda: () -> Unit, onAviso: (String) -> Unit) {
    // Leerlo es lo que repinta las casillas: la carta es un objeto de Java.
    @Suppress("UNUSED_VARIABLE") val cambio = CreadorBridge.cambio
    val c = CreadorBridge.carta
    // Fuera de la `key`: anyadir un efecto rehace las casillas, y no puede subir arriba del todo.
    val donde = rememberScrollState()
    key(CreadorBridge.serie) {
        Column(modifier.verticalScroll(donde).padding(horizontal = 14.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)) {
            if (c.advanced != null) EscritaAMano(c, onAyuda) else ConBotones(c, onAMano)
            // Delante de la foto: con «arte completo» el recuadro es alto, y debajo costaba llegar.
            ElMarco(c, onAviso)
            LaFoto(c, onAviso)
            if (c.advanced == null) Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                BotonPlano(NeoText.get("custom.hand"), onPulsar = onAMano)
                Nota(NeoText.get("custom.hand.note"))
            }
            Spacer(Modifier.height(20.dp))
        }
    }
}

@Composable
private fun ColumnScope.ConBotones(c: CustomCard, onAMano: () -> Unit) {
    Apartado("custom.name") {
        Escribir(c.name, Modifier.widthIn(max = 420.dp).fillMaxWidth(), NeoText.get("custom.name.hint")) { c.name = it }
    }
    Apartado("custom.type") {
        FilaQueSalta {
            Elegir(CustomCard.KINDS, c.kind, { NeoText.get("custom.kind.$it") }) {
                c.kind = it
                CardForm.tidy(c)
                CreadorBridge.tocada(true)
            }
            Opcion(NeoText.get("custom.legendary"), { c.legendary }) { c.legendary = !c.legendary; CreadorBridge.tocada() }
            if (c.isCreature) Opcion(NeoText.get("custom.kind.Artifact"), { c.artifact }) {
                c.artifact = !c.artifact
                CreadorBridge.tocada()
            }
        }
    }
    if (c.kind != "Land") Apartado("custom.cost") { Coste(c.cost) { c.cost = it } }
    FilaQueSalta {
        Column {
            Rotulo("custom.subtypes")
            Escribir(c.subtypes, Modifier.width(220.dp), if (c.isCreature) NeoText.get("custom.subtypes.hint") else "") { c.subtypes = it }
        }
        if (c.isCreature) Column {
            Rotulo("custom.pt")
            Row(verticalAlignment = Alignment.CenterVertically) {
                Escribir(c.power, Modifier.width(64.dp)) { c.power = it }
                Text("  /  ", color = Neo.TextoSuave)
                Escribir(c.toughness, Modifier.width(64.dp)) { c.toughness = it }
            }
        }
    }
    if (!c.isSpell) Apartado("custom.keywords") {
        FilaQueSalta {
            for (k in CardPower.KEYWORDS) {
                Opcion(CardPower.keywordName(k), { c.keywords.contains(k) }) {
                    c.keyword(k, !c.keywords.contains(k))
                    CreadorBridge.tocada()
                }
            }
        }
    }
    Apartado("custom.powers") {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            for (i in c.powers.indices) Efecto(c, i)
            BotonPlano("+ " + NeoText.get("custom.power.add")) {
                CardForm.addPower(c)
                CreadorBridge.tocada(true)
            }
        }
    }
}

@Composable
private fun Efecto(c: CustomCard, i: Int) {
    val p = c.powers[i]
    fun poner(nuevo: CardPower, redibujar: Boolean) {
        c.powers[i] = nuevo
        CreadorBridge.tocada(redibujar)
    }
    val forma = RoundedCornerShape(10.dp)
    Column(Modifier.fillMaxWidth().clip(forma).background(Neo.Panel).border(1.dp, Neo.Borde, forma).padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.Top) {
            Box(Modifier.weight(1f)) {
                FilaQueSalta {
                    if (!c.isSpell) Elegir(CardPower.whenFor(false, c.isCreature), p.`when`, { it.label() }) {
                        poner(CardForm.fix(it, p.what, p.number, p.arg, p.mana, p.tap, p.may), true)
                    }
                    Elegir(CardForm.choices(c, p.`when`), p.what, { it.label() }) {
                        poner(CardForm.fix(p.`when`, it, p.number, p.arg, p.mana, p.tap, p.may), true)
                    }
                    if (p.what.hasNumber) Numero(p.number) { n ->
                        val a = c.powers[i]
                        poner(CardPower(a.`when`, a.what, n, a.arg, a.mana, a.tap, a.may), false)
                    }
                    if (CardForm.args(p.what).isNotEmpty()) Elegir(CardForm.args(p.what), p.arg, { CardForm.argName(p.what, it) }) {
                        poner(CardPower(p.`when`, p.what, p.number, it, p.mana, p.tap, p.may), true)
                    }
                }
            }
            Spacer(Modifier.width(8.dp))
            BotonPlano("\u2715") {
                c.powers.removeAt(i)
                CreadorBridge.tocada(true)
            }
        }
        if (p.`when` == CardPower.When.PAY) {
            Rotulo("custom.power.cost")
            Coste(p.mana, detras = {
                Opcion(NeoText.get("custom.power.tap"), { c.powers[i].tap }) {
                    val a = c.powers[i]
                    poner(CardPower(a.`when`, a.what, a.number, a.arg, a.mana, !a.tap), false)
                }
            }) {
                val a = c.powers[i]
                c.powers[i] = CardPower(a.`when`, a.what, a.number, a.arg, it, a.tap)
            }
        } else if (p.`when`.isTrigger) {
            // "Puedes...": decir que no al disparo (decision 955).
            Opcion(NeoText.get("custom.power.may"), { c.powers[i].may }) {
                val a = c.powers[i]
                poner(CardPower(a.`when`, a.what, a.number, a.arg, a.mana, a.tap, !a.may), false)
            }
        }
    }
}

@Composable
private fun ColumnScope.EscritaAMano(c: CustomCard, onAyuda: () -> Unit) {
    var nombre by remember { mutableStateOf(c.cardName()) }
    Apartado("custom.name") {
        CampoDeTexto(nombre, Modifier.widthIn(max = 420.dp).fillMaxWidth(), marcador = NeoText.get("custom.name.hint")) {
            nombre = it
            c.rename(it)
            CreadorBridge.tocada()
        }
    }
    var guion by remember { mutableStateOf(CardForm.handText(c)) }
    Column(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Rotulo("custom.script")
            Spacer(Modifier.width(10.dp))
            BotonPlano("?", onPulsar = onAyuda)
        }
        Spacer(Modifier.height(6.dp))
        Box(Modifier.fillMaxWidth().heightIn(min = 180.dp).clip(RoundedCornerShape(8.dp)).background(Neo.Mesa)
            .border(1.dp, Neo.Borde, RoundedCornerShape(8.dp)).padding(12.dp)) {
            BasicTextField(
                value = guion,
                onValueChange = {
                    guion = it
                    CardForm.setHandText(c, it)
                    // Si pega un guion entero, manda el nombre que traiga.
                    if (nombre.trim() != c.cardName()) nombre = c.cardName()
                    CreadorBridge.tocada()
                },
                textStyle = TextStyle(fontSize = 13.sp, color = Neo.Texto, fontFamily = FontFamily.Monospace),
                cursorBrush = SolidColor(Neo.Acento),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        Spacer(Modifier.height(6.dp))
        Nota(NeoText.get("custom.script.note"))
    }
}

@Composable
private fun ColumnScope.LaFoto(c: CustomCard, onAviso: (String) -> Unit) {
    val contexto = LocalContext.current
    val corrutinas = rememberCoroutineScope()
    val elegir = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) corrutinas.launch {
            val leida = withContext(Dispatchers.IO) {
                runCatching { contexto.contentResolver.openInputStream(uri)?.use { it.readBytes() } }.getOrNull()
                    ?.let { CreadorBridge.leerFoto(it) }
            }
            if (leida == null) onAviso(NeoText.get("custom.picture.failed")) else CreadorBridge.ponerFoto(leida)
        }
    }
    val foto = CreadorBridge.foto
    Apartado("custom.picture") {
        FilaQueSalta {
            BotonPlano(NeoText.get(if (foto == null) "custom.picture.add" else "custom.picture.change")) {
                elegir.launch(arrayOf("image/*"))
            }
            if (foto != null) {
                Opcion(NeoText.get("custom.picture.whole"), { c.wholePicture }) {
                    c.wholePicture = !c.wholePicture
                    // Con la carta entera no hay marco que elegir.
                    CreadorBridge.tocada(true)
                }
                BotonPlano(NeoText.get("custom.picture.remove")) { CreadorBridge.ponerFoto(null) }
            }
        }
        if (foto != null) Encuadre(c, foto)
    }
}

/** Que trozo de la foto se ve (decision 928): se arrastra en su recuadro y se acerca con dos dedos o con la barra. */
/** El marco: uno de los nuestros o el que cargue (decision 948). */
@Composable
private fun ElMarco(c: CustomCard, onAviso: (String) -> Unit) {
    if (c.wholePicture && CreadorBridge.foto != null) return
    val contexto = LocalContext.current
    val corrutinas = rememberCoroutineScope()
    val elegir = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) corrutinas.launch {
            val leido = withContext(Dispatchers.IO) {
                runCatching { contexto.contentResolver.openInputStream(uri)?.use { it.readBytes() } }.getOrNull()
                    ?.let { CreadorBridge.leerFoto(it) }
            }
            if (leido == null) onAviso(NeoText.get("custom.picture.failed")) else CreadorBridge.cargarMarco(leido)
        }
    }
    Apartado("custom.frame") {
        FilaQueSalta {
            for (m in CardFrame.OURS + listOfNotNull(CardFrame.OWN.takeIf { CreadorBridge.marco != null })) {
                Opcion(CardFrame.label(m), { c.frame == m }) { CreadorBridge.usarMarco(m) }
            }
            BotonPlano(NeoText.get("custom.frame.load")) { elegir.launch(arrayOf("image/*")) }
        }
        Spacer(Modifier.height(6.dp))
        Nota(NeoText.get("custom.frame.note"))
    }
}

@Composable
private fun Encuadre(c: CustomCard, foto: ImageBitmap) {
    val paso = CreadorBridge.encuadre
    LaunchedEffect(paso) {
        if (paso == 0) return@LaunchedEffect
        delay(200)
        CreadorBridge.repintar()
    }
    Spacer(Modifier.height(10.dp))
    val ancho = if (CardPicture.ratio(c) < 1) 190.dp else 300.dp
    Canvas(Modifier.width(ancho).aspectRatio(CardPicture.ratio(c).toFloat()).clip(RoundedCornerShape(8.dp))
        .border(1.dp, Neo.Borde, RoundedCornerShape(8.dp))
        .pointerInput(foto) {
            detectTransformGestures { _, pan, zoom, _ -> CreadorBridge.moverFoto(pan.x / size.width, pan.y / size.height, zoom) }
        }) {
        // Leerlo aqui dentro es lo que lo repinta.
        if (CreadorBridge.encuadre < 0) return@Canvas
        val r = CardPicture.region(c, foto.width.toDouble(), foto.height.toDouble())
        drawImage(foto, IntOffset(r[0].toInt(), r[1].toInt()), IntSize(r[2].toInt().coerceAtLeast(1), r[3].toInt().coerceAtLeast(1)),
            dstSize = IntSize(size.width.toInt(), size.height.toInt()))
    }
    Spacer(Modifier.height(6.dp))
    FilaQueSalta {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(NeoText.get("custom.picture.zoom"), color = Neo.TextoSuave, style = TextStyle(fontSize = 13.sp))
            Slider(
                value = c.pictureZoom.toFloat(), onValueChange = { CreadorBridge.acercarFoto(it) },
                valueRange = 1f..CardPicture.MAX_ZOOM.toFloat(),
                colors = SliderDefaults.colors(thumbColor = Neo.Acento, activeTrackColor = Neo.Acento),
                modifier = Modifier.width(170.dp).padding(horizontal = 8.dp),
            )
        }
        BotonPlano(NeoText.get("custom.picture.reset")) { CreadorBridge.fotoComoEstaba() }
    }
    Spacer(Modifier.height(6.dp))
    Nota(NeoText.get("custom.picture.move"))
}

// ----------------------------------------------------------------------
// La ayuda de escribir a mano
// ----------------------------------------------------------------------

/** Lo basico de como escribe Forge sus cartas, y ejemplos que se anyaden con un toque (decision 928; `CardGuide`, del jar). */
@Composable
private fun AyudaDeEscribir(onCerrar: () -> Unit) {
    val abrir = LocalUriHandler.current
    Box(Modifier.fillMaxSize().background(Neo.Mesa.copy(alpha = 0.9f)).clickable(onClick = onCerrar),
        contentAlignment = Alignment.Center) {
        Column(
            Modifier.fillMaxWidth(0.94f).widthIn(max = 720.dp).fillMaxHeight(0.92f).clip(RoundedCornerShape(14.dp))
                .background(Neo.Panel).border(1.dp, Neo.Borde, RoundedCornerShape(14.dp)).clickable(onClick = {}).padding(18.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(NeoText.get("custom.guide"), color = Neo.Texto, style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f))
                BotonPlano(NeoText.get("common.close"), onPulsar = onCerrar)
            }
            Spacer(Modifier.height(10.dp))
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Nota(NeoText.get("custom.guide.intro"))
                for ((titulo, lineas) in listOf("custom.guide.basics" to CardGuide.BASICS, "custom.guide.effects" to CardGuide.EFFECTS)) {
                    TituloDeAyuda(titulo)
                    for (l in lineas) Column {
                        Guion(l.code)
                        Nota(l.text())
                    }
                }
                TituloDeAyuda("custom.guide.examples")
                Nota(NeoText.get("custom.guide.examples.note"))
                @Suppress("UNUSED_VARIABLE") val cambio = CreadorBridge.cambio
                for (e in CardGuide.EXAMPLES) {
                    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(Neo.Mesa).padding(12.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(e.text(), color = Neo.Texto, style = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.Bold),
                                modifier = Modifier.weight(1f))
                            Spacer(Modifier.width(10.dp))
                            if (CardGuide.has(CreadorBridge.carta, e)) {
                                Text("\u2713 " + NeoText.get("custom.guide.added"), color = Neo.Valido, style = TextStyle(fontSize = 13.sp))
                            } else {
                                BotonPlano("+ " + NeoText.get("custom.guide.add")) { CreadorBridge.anyadir(e) }
                            }
                        }
                        Spacer(Modifier.height(6.dp))
                        Guion(e.lines().joinToString("\n"))
                    }
                }
                TituloDeAyuda("custom.guide.more")
                Nota(NeoText.get("custom.guide.real"))
                BotonPlano(NeoText.get("custom.guide.full")) { runCatching { abrir.openUri(CardGuide.FULL) } }
            }
        }
    }
}

@Composable
private fun TituloDeAyuda(clave: String) {
    Text(NeoText.get(clave), color = Neo.Texto, style = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.Bold),
        modifier = Modifier.padding(top = 6.dp))
}

/** Un trozo de guion: siempre de izquierda a derecha, tambien en arabe. */
@Composable
private fun Guion(texto: String) {
    Text(texto, color = Neo.Acento, style = TextStyle(fontSize = 12.sp, fontFamily = FontFamily.Monospace,
        textDirection = TextDirection.Ltr))
}

// ----------------------------------------------------------------------
// Partir de una carta de Magic
// ----------------------------------------------------------------------

@Composable
private fun PartirDeUna(onCerrar: () -> Unit, onElegir: (PaperCard) -> Unit) {
    var texto by rememberSaveable { mutableStateOf("") }
    var salen by remember { mutableStateOf<List<PaperCard>>(emptyList()) }
    LaunchedEffect(texto) {
        delay(200)
        salen = withContext(Dispatchers.Default) {
            runCatching { CardForm.search(texto, 30) }.getOrDefault(emptyList<PaperCard>())
        }
    }
    Box(Modifier.fillMaxSize().background(Neo.Mesa.copy(alpha = 0.9f)).clickable(onClick = onCerrar).imePadding(),
        contentAlignment = Alignment.Center) {
        Column(
            Modifier.fillMaxWidth(0.94f).widthIn(max = 560.dp).fillMaxHeight(0.9f).clip(RoundedCornerShape(14.dp))
                .background(Neo.Panel).border(1.dp, Neo.Borde, RoundedCornerShape(14.dp)).clickable(onClick = {}).padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(NeoText.get("custom.from"), color = Neo.Texto, style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f))
                BotonPlano(NeoText.get("common.cancel"), onPulsar = onCerrar)
            }
            Nota(NeoText.get("custom.from.note"))
            CampoDeTexto(texto, Modifier.fillMaxWidth(), marcador = NeoText.get("custom.from.hint")) { texto = it }
            LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                items(salen, key = { it.name }) { real ->
                    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(Neo.Mesa)
                        .clickable { onElegir(real) }.padding(horizontal = 12.dp, vertical = 8.dp)) {
                        Text(CardText.nameOf(real), color = Neo.Texto, style = TextStyle(fontSize = 14.sp))
                        Text(CardText.typeOf(real), color = Neo.TextoSuave, style = TextStyle(fontSize = 11.sp))
                    }
                }
            }
        }
    }
}

// ----------------------------------------------------------------------
// Piezas
// ----------------------------------------------------------------------

/** Algo que se lee y se cierra. */
@Composable
internal fun Mensaje(titulo: String, texto: String, onCerrar: () -> Unit) {
    Box(Modifier.fillMaxSize().background(Neo.Mesa.copy(alpha = 0.88f)).clickable(onClick = onCerrar),
        contentAlignment = Alignment.Center) {
        Column(Modifier.fillMaxWidth(0.92f).widthIn(max = 440.dp).clip(RoundedCornerShape(14.dp)).background(Neo.Panel)
            .border(1.dp, Neo.Borde, RoundedCornerShape(14.dp)).clickable(onClick = {}).padding(22.dp)) {
            Text(titulo, color = Neo.Texto, style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(10.dp))
            Box(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
                Text(texto, color = Neo.TextoSuave, style = MaterialTheme.typography.bodyMedium)
            }
            Spacer(Modifier.height(16.dp))
            BotonGrande(NeoText.get("common.accept"), modifier = Modifier.fillMaxWidth(), onPulsar = onCerrar)
        }
    }
}

@Composable
private fun Rotulo(clave: String) {
    Text(NeoText.get(clave), color = Neo.TextoSuave, style = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.SemiBold),
        modifier = Modifier.padding(bottom = 5.dp))
}

@Composable
private fun Apartado(clave: String, contenido: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        Rotulo(clave)
        contenido()
    }
}

@Composable
private fun Nota(texto: String) {
    Text(texto, color = Neo.TextoSuave, style = TextStyle(fontSize = 12.sp))
}

/** Una casilla de texto que guarda lo escrito tal cual y avisa del cambio. */
@Composable
private fun Escribir(valor: String, modifier: Modifier, marcador: String = "", onCambio: (String) -> Unit) {
    var texto by remember { mutableStateOf(valor) }
    CampoDeTexto(texto, modifier, marcador = marcador) {
        texto = it
        onCambio(it)
        CreadorBridge.tocada()
    }
}

@Composable
private fun Numero(valor: Int, onCambio: (Int) -> Unit) {
    var texto by remember { mutableStateOf(valor.toString()) }
    CampoDeTexto(texto, Modifier.width(60.dp), numerico = true) {
        texto = it.take(2)
        texto.toIntOrNull()?.takeIf { n -> n > 0 }?.let(onCambio)
    }
}

/** El coste: se escribe, o se pone tocando los simbolos. */
@Composable
private fun Coste(valor: String, detras: @Composable () -> Unit = {}, onCambio: (String) -> Unit) {
    var texto by remember { mutableStateOf(CardForm.shownCost(valor)) }
    fun poner(t: String) {
        texto = t
        onCambio(CardForm.engineCost(t))
        CreadorBridge.tocada()
    }
    FilaQueSalta {
        CampoDeTexto(texto, Modifier.width(120.dp), marcador = "2WU", onCambio = ::poner)
        for (s in CardForm.MANA) {
            Box(Modifier.size(40.dp).clip(CircleShape).background(Neo.Panel).border(1.dp, Neo.Borde, CircleShape)
                .clickable { poner(texto + s) }, contentAlignment = Alignment.Center) {
                val icono = remember(s) { IconosDeMana.de(s) }
                if (icono != null) Image(icono, contentDescription = s, modifier = Modifier.size(24.dp))
                else Text(s, color = Neo.Texto, textAlign = TextAlign.Center)
            }
        }
        detras()
    }
}

/** Un si o no. */
@Composable
private fun Opcion(texto: String, seVe: () -> Boolean, onPulsar: () -> Unit) {
    // La carta es un objeto de Java y Compose no la mira por dentro: quien pinta tiene que leer el contador AQUI.
    // Leido fuera, el boton no se encendia al tocarlo, y la gente tocaba otra vez (decision 947).
    @Suppress("UNUSED_VARIABLE") val cambio = CreadorBridge.cambio
    val puesta = seVe()
    val forma = RoundedCornerShape(8.dp)
    Box(Modifier.clip(forma).background(if (puesta) Mana.mezcla(Neo.Acento, 0.22f) else Neo.Panel)
        .border(1.dp, if (puesta) Neo.Acento else Neo.Borde, forma).clickable(onClick = onPulsar)
        .padding(horizontal = 13.dp, vertical = 9.dp)) {
        Text(texto, color = if (puesta) Neo.Texto else Neo.TextoSuave,
            style = TextStyle(fontSize = 13.sp, fontWeight = if (puesta) FontWeight.Bold else FontWeight.Normal))
    }
}

/** Una lista larga: un boton que la despliega. */
@Composable
private fun <T> Elegir(todas: List<T>, puesta: T, nombre: (T) -> String, onElegir: (T) -> Unit) {
    var abierta by remember { mutableStateOf(false) }
    Box {
        val forma = RoundedCornerShape(8.dp)
        Row(Modifier.clip(forma).background(Neo.Mesa).border(1.dp, Neo.Borde, forma).clickable { abierta = true }
            .padding(horizontal = 12.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(nombre(puesta), color = Neo.Texto, style = TextStyle(fontSize = 13.sp), modifier = Modifier.weight(1f, fill = false))
            Text("  \u25be", color = Neo.TextoSuave, style = TextStyle(fontSize = 13.sp))
        }
        DropdownMenu(
            expanded = abierta,
            onDismissRequest = { abierta = false },
            properties = PopupProperties(focusable = menuConFoco(abierta) { abierta = false }),
            modifier = Modifier.background(Neo.Panel).heightIn(max = 420.dp),
        ) {
            for (t in todas) DropdownMenuItem(
                text = { Text(nombre(t), color = if (t == puesta) Neo.Acento else Neo.Texto) },
                onClick = {
                    abierta = false
                    if (t != puesta) onElegir(t)
                },
            )
        }
    }
}
