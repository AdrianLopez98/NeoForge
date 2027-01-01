package forge.neo.android.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import forge.neo.NeoText
import forge.neo.android.engine.DeckImportBridge
import forge.neo.android.engine.MazosDeInternet
import forge.neo.deck.NetDeckZip
import forge.neo.deck.NetDecks
import forge.neo.match.NeoFormat

/**
 * "BAJAR MAZOS" (decision 903; Discord, 27-12-2026: *"I can't find the Get
 * decks button"*, con una tablet).  Las colecciones de internet de Forge, las
 * mismas del escritorio.
 *
 * Con una diferencia a proposito: aqui la coleccion NO entra en la pantalla de
 * mazos.  Se mira en esta lista - solo nombres - y pasan a "Mis mazos" los que
 * se anyadan, de uno en uno.  La de EDHREC trae casi 7.000: retratarlos todos
 * serian minutos en un movil flojo, y se los repartirian los rivales al azar.
 */
@Composable
fun MazosDeInternetScreen(
    formato: NeoFormat,
    onVolver: () -> Unit,
    onAnyadido: (DeckImportBridge.Resultado.Ok) -> Unit,
) {
    val contexto = LocalContext.current
    val cerrar = cerrarTeclado()
    val colecciones = remember(formato) { NetDecks.categories(formato.gameType) }
    var busqueda by remember { mutableStateOf("") }
    var abierta by remember { mutableStateOf<NetDecks.Category?>(null) }
    var mazos by remember { mutableStateOf<List<NetDeckZip.Entry>?>(null) }
    var vista by remember { mutableStateOf<Pair<NetDeckZip.Entry, String>?>(null) }
    var preguntaBajar by remember { mutableStateOf<NetDecks.Category?>(null) }
    var preguntaBorrar by remember { mutableStateOf<NetDecks.Category?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var ocupado by remember { mutableStateOf(false) }
    // Sube al bajar o borrar una: las filas vuelven a mirar si esta en el disco.
    var cambios by remember { mutableIntStateOf(0) }
    // Se queda donde estaba al volver de una coleccion.
    val sitio = rememberLazyListState()

    fun abrir(c: NetDecks.Category) {
        cerrar()
        busqueda = ""
        error = null
        mazos = null
        abierta = c
        MazosDeInternet.listar(c) { lista ->
            if (abierta !== c) return@listar
            if (lista == null) {
                error = NeoText.get("net.failed", c.name)
                abierta = null
            } else mazos = lista
        }
    }

    fun atras() {
        cerrar()
        when {
            ocupado -> Unit
            vista != null -> vista = null
            preguntaBajar != null -> preguntaBajar = null
            preguntaBorrar != null -> preguntaBorrar = null
            abierta != null -> { abierta = null; busqueda = "" }
            else -> onVolver()
        }
    }

    // Al salir se deja la descarga: nadie esta mirando lo que tarda.
    DisposableEffect(Unit) { onDispose { MazosDeInternet.cancelar() } }
    // Con la carta ampliada manda su propio "atras".
    BackHandler(enabled = Zoom.carta == null) { atras() }

    // El teclado encoge la lista en vez de tapar los ultimos.
    VentanaQuietaConTeclado()
    Column(Modifier.fillMaxSize().background(Neo.Mesa).imePadding()
        .clickable(remember { MutableInteractionSource() }, null, onClick = cerrar)) {
        CabeceraDeModo(
            titulo = abierta?.name ?: NeoText.get("home.download"),
            subtitulo = if (abierta != null) mazos?.let { NeoText.get("net.have", it.size) }.orEmpty()
                else NeoText.get("net.subtitle", formato.label),
            onVolver = ::atras,
        )
        Column(Modifier.padding(horizontal = 16.dp)) {
            BuscadorAncho(busqueda, { busqueda = it },
                if (abierta == null) NeoText.get("net.search")
                else if (formato.isCommanderStyle()) tr("Buscar mazo o comandante") else tr("Buscar mazo"))
            Spacer(Modifier.height(6.dp))
            Text(
                error ?: tr("Baja una colección y añade a tus mazos los que quieras. Después se juega sin conexión."),
                color = if (error != null) Neo.Aviso else Neo.TextoSuave,
                style = MaterialTheme.typography.bodyMedium,
            )
        }
        val c = abierta
        if (c == null) {
            val hay = remember(colecciones, busqueda) {
                colecciones.filter { it.name.contains(busqueda.trim(), ignoreCase = true) }
            }
            if (hay.isEmpty()) {
                Aviso(NeoText.get(if (colecciones.isEmpty()) "net.none" else "net.noHits"))
            } else LazyColumn(
                state = sitio,
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.weight(1f).fillMaxWidth(),
            ) {
                items(hay, key = { it.url }) { col ->
                    val bajada = remember(col, cambios) { NetDeckZip.isDownloaded(col) }
                    FilaDeColeccion(
                        coleccion = col,
                        bajada = bajada,
                        onAbrir = { if (bajada) abrir(col) else preguntaBajar = col },
                        onBajar = { preguntaBajar = col },
                        onBorrar = { preguntaBorrar = col },
                    )
                }
            }
        } else {
            val todos = mazos
            val hay = remember(todos, busqueda) {
                val b = busqueda.trim()
                todos?.filter { b.isEmpty() || it.name.contains(b, true) || it.commander.contains(b, true) }.orEmpty()
            }
            if (todos == null) Aviso(tr("Preparando la lista..."))
            else if (hay.isEmpty()) Aviso(tr("Ning\u00fan mazo encaja con el filtro"))
            else LazyColumn(
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.weight(1f).fillMaxWidth(),
            ) {
                // Por su sitio en el zip: el nombre se repite entre subcarpetas,
                // y dos claves iguales tumban la lista.
                items(hay, key = { it.path }) { m ->
                    Column(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(Neo.Panel)
                            .clickable {
                                cerrar()
                                MazosDeInternet.leer(c, m) { texto ->
                                    if (texto == null) error = NeoText.get("net.failed", m.name)
                                    else if (abierta === c) vista = m to texto
                                }
                            }
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                    ) {
                        Text(m.name, color = Neo.Texto, style = MaterialTheme.typography.bodyLarge,
                            maxLines = 2, overflow = TextOverflow.Ellipsis)
                        // En las de EDHREC el mazo se llama como su comandante.
                        if (m.commander.isNotEmpty() && !m.name.startsWith(m.commander)) {
                            Text(m.commander, color = Neo.TextoSuave, style = MaterialTheme.typography.bodyMedium,
                                maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }
    }

    preguntaBajar?.let { c ->
        ConfirmarPanel(
            titulo = tr("¿Bajar \"{0}\"?", c.name),
            texto = tr("Una colección puede traer miles de mazos: tarda más y ocupa más. No lo recomiendo en móviles flojos. Si solo quieres un mazo, sale mejor copiar su enlace y pegarlo en \"Importar\"."),
            textoAceptar = NeoText.get("net.get"),
            colorAceptar = Neo.Acento,
            onCancelar = { preguntaBajar = null },
            onAceptar = {
                preguntaBajar = null
                error = null
                MazosDeInternet.bajar(c) { bien ->
                    cambios++
                    if (bien) abrir(c) else error = NeoText.get("net.failed", c.name)
                }
            },
        )
    }
    preguntaBorrar?.let { c ->
        ConfirmarPanel(
            titulo = tr("¿Borrar \"{0}\"?", c.name),
            texto = tr("Se quita del dispositivo. Los mazos que ya hayas añadido a los tuyos se quedan."),
            textoAceptar = tr("Borrar"),
            onCancelar = { preguntaBorrar = null },
            onAceptar = {
                preguntaBorrar = null
                NetDeckZip.delete(c)
                cambios++
            },
        )
    }
    MazosDeInternet.bajando?.let { b ->
        Panel {
            Text(NeoText.get("net.working", b.nombre), color = Neo.Texto, style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(6.dp))
            Text(
                if (b.porcentaje >= 100) tr("Preparando la lista...")
                else if (b.porcentaje >= 0) "" + b.porcentaje + " %" else "",
                color = Neo.TextoSuave, style = MaterialTheme.typography.bodyMedium,
            )
            Spacer(Modifier.height(14.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                BotonPlano(tr("Cancelar")) { MazosDeInternet.cancelar() }
            }
        }
    }
    vista?.let { (m, texto) ->
        val lineas = remember(m) { MazosDeInternet.cartasDe(texto) }
        var fallo by remember(m) { mutableStateOf<String?>(null) }
        Panel(onFuera = { if (!ocupado) vista = null }) {
            Text(m.name, color = Neo.Texto, style = MaterialTheme.typography.titleMedium,
                maxLines = 2, overflow = TextOverflow.Ellipsis)
            fallo?.let { Text(it, color = Neo.Aviso, style = MaterialTheme.typography.bodyMedium) }
            Spacer(Modifier.height(8.dp))
            Column(Modifier.weight(1f, fill = false).fillMaxWidth().verticalScroll(rememberScrollState())) {
                Text(lineas, color = Neo.TextoSuave, style = MaterialTheme.typography.bodyMedium)
            }
            Spacer(Modifier.height(12.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically) {
                BotonPlano(tr("Cancelar"), habilitado = !ocupado) { vista = null }
                Spacer(Modifier.width(10.dp))
                BotonGrande(if (ocupado) tr("Importando...") else tr("Añadir a mis mazos"), habilitado = !ocupado) {
                    ocupado = true
                    fallo = null
                    DeckImportBridge.importarDck(contexto, texto, formato) { r ->
                        ocupado = false
                        when (r) {
                            is DeckImportBridge.Resultado.Ok -> onAnyadido(r)
                            is DeckImportBridge.Resultado.Error -> fallo = r.mensaje
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FilaDeColeccion(
    coleccion: NetDecks.Category, bajada: Boolean,
    onAbrir: () -> Unit, onBajar: () -> Unit, onBorrar: () -> Unit,
) {
    // Cuantos trae, del indice: es leer un fichero, asi que fuera del hilo de interfaz.
    var cuantos by remember(coleccion, bajada) { mutableIntStateOf(-1) }
    LaunchedEffect(coleccion, bajada) {
        if (bajada) MazosDeInternet.listar(coleccion) { cuantos = it?.size ?: -1 }
    }
    Row(
        Modifier.fillMaxWidth().heightIn(min = 58.dp).clip(RoundedCornerShape(10.dp)).background(Neo.Panel)
            .border(1.dp, if (bajada) Neo.Valido.copy(alpha = .5f) else Neo.Borde, RoundedCornerShape(10.dp))
            .clickable(onClick = onAbrir)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(coleccion.name, color = Neo.Texto, style = MaterialTheme.typography.bodyLarge,
                maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(
                if (!bajada) NeoText.get("net.notYet") else if (cuantos >= 0) NeoText.get("net.have", cuantos) else "",
                color = if (bajada) Neo.Valido else Neo.TextoSuave,
                style = MaterialTheme.typography.bodyMedium, maxLines = 1,
            )
        }
        if (bajada) BotonPlano(tr("Borrar"), onPulsar = onBorrar)
        BotonPlano(NeoText.get(if (bajada) "net.update" else "net.get"), onPulsar = onBajar)
    }
}

@Composable
private fun Aviso(texto: String) {
    Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
        Text(texto, color = Neo.TextoSuave, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun Panel(onFuera: () -> Unit = {}, contenido: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit) {
    Box(
        Modifier.fillMaxSize().background(Neo.Mesa.copy(alpha = 0.85f))
            .clickable(remember { MutableInteractionSource() }, null, onClick = onFuera)
            .padding(16.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier.widthIn(max = 480.dp).fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Neo.Panel)
                .border(1.dp, Neo.Acento.copy(alpha = 0.55f), RoundedCornerShape(14.dp))
                .clickable(remember { MutableInteractionSource() }, null) { }
                .padding(18.dp),
            content = contenido,
        )
    }
}
