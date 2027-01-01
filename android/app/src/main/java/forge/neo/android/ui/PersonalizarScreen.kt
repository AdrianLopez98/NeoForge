package forge.neo.android.ui

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch

/**
 * PERSONALIZAR: el tapete de la mesa y el fondo de los menus (24-09-2026).
 *
 * La hermana de `LookScreen` del escritorio, con lo que de ella tiene sentido
 * en un movil: dos filas de miniaturas, tocar para elegir, y al final de cada
 * una **"Importar imagen"**, que abre el selector del sistema (galeria, Drive,
 * descargas...) sin pedir permisos.
 *
 * Las miniaturas son la imagen de verdad y no un nombre: un tapete se elige
 * mirandolo.  Y lo elegido se ve **al instante** detras de esta misma pantalla
 * en el caso del fondo, que es la mejor vista previa posible.
 */
@Composable
fun PersonalizarScreen(onVolver: () -> Unit) {
    BackHandler(onBack = onVolver)
    Personalizacion.cargar()

    var aviso by remember { mutableStateOf<String?>(null) }

    Box(Modifier.fillMaxSize().background(Neo.Mesa)) {
        FondoPersonal(Personalizacion.Tipo.FONDO, Modifier.fillMaxSize())

        Column(Modifier.fillMaxSize()) {
            CabeceraDeModo(
                titulo = tr("Personalizar"),
                subtitulo = tr("Tu cara, tapete, funda y fondo de los men\u00fas. Se guardan solos."),
                onVolver = onVolver,
            )
            Column(
                Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(bottom = 16.dp),
            ) {
                // Decision 303: Discord, *"Oh there an option to change your
                // icon on PC? There's none on android"*.
                FilaDeCara(onAviso = { aviso = it })
                Spacer(Modifier.height(10.dp))
                FilaDeFondos(
                    tipo = Personalizacion.Tipo.TAPETE,
                    titulo = tr("Tapete de la mesa"),
                    explicacion = tr("Lo que hay debajo de las cartas. Lleva un velo oscuro para que el arte de las cartas siga mandando. Es el mismo tapete que en la versi\u00f3n de PC."),
                    onAviso = { aviso = it },
                )
                Spacer(Modifier.height(10.dp))
                FilaDeFondos(
                    tipo = Personalizacion.Tipo.FUNDA,
                    titulo = tr("Funda"),
                    explicacion = tr("El dorso de tu biblioteca en la mesa. Las de los rivales las reparte el juego. Tambi\u00e9n vale una imagen tuya, mejor en vertical."),
                    onAviso = { aviso = it },
                )
                Spacer(Modifier.height(10.dp))
                FilaDeFondos(
                    tipo = Personalizacion.Tipo.FONDO,
                    titulo = tr("Fondo de los men\u00fas"),
                    explicacion = tr("Detr\u00e1s del men\u00fa principal y de esta pantalla. Una foto apaisada queda mejor: se recorta para llenar la pantalla."),
                    onAviso = { aviso = it },
                )
            }
        }
        Aviso(aviso) { aviso = null }
    }
}

/**
 * TU CARA (decision 303): la de tu chapa en la mesa.  Las mismas caras que las
 * de los rivales (las de Forge y las tuyas) y el + para traer una imagen; se
 * guarda en la clave del PC (`NeoLook.AVATAR`).  "Sin cara" es lo de siempre.
 */
@Composable
private fun FilaDeCara(onAviso: (String) -> Unit) {
    val ctx = LocalContext.current
    val alcance = rememberCoroutineScope()
    var importando by remember { mutableStateOf(false) }
    val version = Personalizacion.version
    val caras = remember(version) { Personalizacion.caras() }
    var cara by remember { mutableStateOf(Personalizacion.miCara()) }

    fun poner(id: String) {
        cara = id
        Personalizacion.ponerMiCara(id)
    }

    val traer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            importando = true
            alcance.launch {
                val (id, fallo) = Personalizacion.importarCara(ctx, uri)
                importando = false
                if (id != null) poner(id)
                if (fallo != null) onAviso(fallo)
            }
        }
    }

    Column(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(horizontal = 20.dp)) {
            Text(tr("Tu cara"), color = Neo.Texto, style = TextStyle(fontSize = 17.sp, fontWeight = FontWeight.SemiBold))
            Spacer(Modifier.height(2.dp))
            Text(
                tr("La de tu chapa en la mesa, junto a tu vida. Las mismas que las de los rivales; el + trae una imagen tuya."),
                color = Neo.TextoSuave, style = TextStyle(fontSize = 12.sp, lineHeight = 16.sp),
            )
        }
        Spacer(Modifier.height(10.dp))
        LazyRow(
            contentPadding = PaddingValues(horizontal = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item(key = "sin") {
                CasillaDeCara(elegida = cara.isEmpty(), onPulsar = { poner("") }) {
                    Text(tr("Sin cara"), color = Neo.TextoSuave, style = TextStyle(fontSize = 9.sp))
                }
            }
            item(key = "+importar") {
                CasillaDeCara(elegida = false, onPulsar = {
                    if (!importando) {
                        runCatching { traer.launch(arrayOf("image/*")) }
                            .onFailure { onAviso(tr("No hay ning\u00fan selector de archivos en este m\u00f3vil.")) }
                    }
                }) {
                    Text(if (importando) "\u2026" else "+", color = Neo.Acento,
                        style = TextStyle(fontSize = 22.sp, fontWeight = FontWeight.Light))
                }
            }
            items(caras, key = { it.id }) { o ->
                CasillaDeCara(elegida = o.id == cara, onPulsar = { poner(o.id) }) {
                    val img = imagenDeOpcion(o, 160)
                    if (img != null) {
                        Image(img, contentDescription = o.nombre, modifier = Modifier.fillMaxSize(),
                            contentScale = ContentScale.Crop)
                    }
                }
            }
        }
    }
}

@Composable
private fun FilaDeFondos(
    tipo: Personalizacion.Tipo,
    titulo: String,
    explicacion: String,
    onAviso: (String) -> Unit,
) {
    val ctx = LocalContext.current
    val alcance = rememberCoroutineScope()
    var importando by remember { mutableStateOf(false) }
    val lista = androidx.compose.foundation.lazy.rememberLazyListState()
    val elegir = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            importando = true
            alcance.launch {
                val fallo = Personalizacion.importar(ctx, uri, tipo)
                importando = false
                // La nueva entra la segunda (las tuyas van delante), y la fila
                // estaba al final, donde el boton: sin volver, parecia que no
                // habia pasado nada.
                if (fallo == null) lista.animateScrollToItem(0) else onAviso(fallo)
            }
        }
    }
    // Se relee al importar o borrar: la version es lo que cambia entonces.
    val version = Personalizacion.version
    val opciones = remember(version) { Personalizacion.opciones(tipo) }
    val elegido = Personalizacion.elegido(tipo)

    Column(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(horizontal = 20.dp)) {
            Text(titulo, color = Neo.Texto, style = TextStyle(fontSize = 17.sp, fontWeight = FontWeight.SemiBold))
            Spacer(Modifier.height(2.dp))
            Text(explicacion, color = Neo.TextoSuave, style = TextStyle(fontSize = 12.sp, lineHeight = 16.sp))
        }
        Spacer(Modifier.height(10.dp))
        LazyRow(
            state = lista,
            contentPadding = PaddingValues(horizontal = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            // AL AZAR EN CADA PARTIDA (decision 686), el primero; no para el fondo del menu.
            if (tipo != Personalizacion.Tipo.FONDO) item(key = "+azar") {
                TarjetaAzar(elegida = elegido == Personalizacion.AZAR,
                    vertical = tipo == Personalizacion.Tipo.FUNDA) {
                    Personalizacion.elegir(tipo, Personalizacion.AZAR)
                }
            }
            items(opciones, key = { it.id }) { o ->
                Miniatura(
                    o, elegida = o.id == elegido, vertical = tipo == Personalizacion.Tipo.FUNDA,
                    onElegir = { Personalizacion.elegir(tipo, o.id) },
                    onBorrar = if (o.importada) ({ Personalizacion.borrar(tipo, o) }) else null,
                    oculta = Personalizacion.oculta(tipo, o.id),
                    onOcultar = if (Personalizacion.ocultable(tipo, o)) ({
                        Personalizacion.ocultar(tipo, o.id, !Personalizacion.oculta(tipo, o.id))
                    }) else null,
                )
            }
            item(key = "+importar") {
                TarjetaImportar(importando, vertical = tipo == Personalizacion.Tipo.FUNDA) {
                    runCatching { elegir.launch(arrayOf("image/*")) }
                        .onFailure { onAviso(tr("No hay ning\u00fan selector de archivos en este m\u00f3vil.")) }
                }
            }
        }
    }
}

private val ANCHO = 176.dp
private val ALTO = 99.dp

@Composable
private fun Miniatura(
    o: Personalizacion.Opcion,
    elegida: Boolean,
    onElegir: () -> Unit,
    onBorrar: (() -> Unit)?,
    /** Las fundas son cartas: de pie, 5:7. */
    vertical: Boolean = false,
    /** Oculta (decision 745): atenuada, y no sale al azar. */
    oculta: Boolean = false,
    /** Ocultarla o volver a ensenyarla; null si no se puede (las tuyas se borran). */
    onOcultar: (() -> Unit)? = null,
) {
    val forma = RoundedCornerShape(10.dp)
    val ancho = if (vertical) ALTO * 5f / 7f else ANCHO
    Column {
        Box(
            Modifier
                .size(ancho, ALTO)
                .alpha(if (oculta) 0.4f else 1f)
                .clip(forma)
                .background(Neo.Panel)
                .border(if (elegida) 2.dp else 1.dp, if (elegida) Neo.Acento else Neo.Borde, forma)
                .clickable(onClick = onElegir),
        ) {
            if (o.fichero == null && vertical) {
                Dorso(RoundedCornerShape(10.dp), Modifier.fillMaxSize())
            } else if (o.fichero == null) {
                // "Ninguno" se ensenya como lo que es: la mesa de siempre.
                ArenaFondo(Modifier.fillMaxSize())
            } else {
                val img = imagenDeOpcion(o, 480)
                if (img != null) {
                    Image(img, contentDescription = o.nombre, modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop)
                }
            }
            if (elegida) {
                Box(
                    Modifier.align(Alignment.TopStart).padding(6.dp).size(22.dp).clip(CircleShape)
                        .background(Neo.Acento),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("\u2713", color = Neo.Mesa, style = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.Bold))
                }
            }
            if (onBorrar != null) {
                // Solo las tuyas se borran: las de Forge vienen con el juego.
                Box(
                    Modifier.align(Alignment.TopEnd).padding(6.dp).size(24.dp).clip(CircleShape)
                        .background(Color(0xCC0B1219)).clickable(onClick = onBorrar),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("\u2715", color = Neo.Texto, style = TextStyle(fontSize = 12.sp))
                }
            }
        }
        if (onOcultar != null) {
            // Las de Forge no se borran: se ocultan, y otro toque las devuelve.
            Text(
                if (oculta) tr("Mostrar") else tr("Ocultar"),
                color = if (oculta) Neo.Acento else Neo.TextoSuave,
                style = TextStyle(fontSize = 11.sp),
                maxLines = 1,
                modifier = Modifier.width(ancho).clickable(onClick = onOcultar).padding(top = 2.dp),
            )
        }
        Spacer(Modifier.height(4.dp))
        Text(
            o.nombre, color = if (elegida) Neo.Texto else Neo.TextoSuave,
            style = TextStyle(fontSize = 12.sp), maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.width(ancho),
        )
    }
}

/** La casilla "Al azar" (decision 686): uno distinto cada partida. */
@Composable
private fun TarjetaAzar(elegida: Boolean, vertical: Boolean = false, onPulsar: () -> Unit) {
    val forma = RoundedCornerShape(10.dp)
    val ancho = if (vertical) ALTO * 5f / 7f else ANCHO
    Column {
        Box(
            Modifier
                .size(ancho, ALTO)
                .clip(forma)
                .background(Neo.Panel)
                .border(if (elegida) 2.dp else 1.dp, if (elegida) Neo.Acento else Neo.Borde, forma)
                .clickable(onClick = onPulsar),
            contentAlignment = Alignment.Center,
        ) {
            Text("?", color = Neo.Acento, style = TextStyle(fontSize = 30.sp, fontWeight = FontWeight.Light))
            if (elegida) {
                Box(
                    Modifier.align(Alignment.TopStart).padding(6.dp).size(22.dp).clip(CircleShape)
                        .background(Neo.Acento),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("\u2713", color = Neo.Mesa, style = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.Bold))
                }
            }
        }
        Spacer(Modifier.height(4.dp))
        Text(tr("Al azar"), color = if (elegida) Neo.Texto else Neo.TextoSuave,
            style = TextStyle(fontSize = 12.sp), maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.width(ancho))
    }
}

@Composable
private fun TarjetaImportar(ocupada: Boolean, vertical: Boolean = false, onPulsar: () -> Unit) {
    val forma = RoundedCornerShape(10.dp)
    val ancho = if (vertical) ALTO * 5f / 7f else ANCHO
    Column {
        Box(
            Modifier
                .size(ancho, ALTO)
                .clip(forma)
                .background(Neo.Panel.copy(alpha = 0.8f))
                .border(1.dp, Neo.Acento.copy(alpha = 0.6f), forma)
                .clickable(enabled = !ocupada, onClick = onPulsar),
            contentAlignment = Alignment.Center,
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(if (ocupada) "\u2026" else "+", color = Neo.Acento,
                    style = TextStyle(fontSize = 28.sp, fontWeight = FontWeight.Light))
                Text(if (ocupada) tr("Copiando") else if (vertical) tr("Importar") else tr("Importar imagen"), color = Neo.Texto,
                    style = TextStyle(fontSize = 13.sp))
            }
        }
        Spacer(Modifier.height(4.dp))
        Text(if (vertical) tr("Tu imagen") else tr("Desde la galer\u00eda o tus archivos"), color = Neo.TextoSuave,
            style = TextStyle(fontSize = 12.sp), maxLines = 1, modifier = Modifier.width(ancho))
    }
}
