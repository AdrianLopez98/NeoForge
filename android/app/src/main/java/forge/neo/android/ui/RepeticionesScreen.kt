package forge.neo.android.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.platform.LocalContext
import forge.neo.match.ReplayShare
import forge.neo.android.engine.MatchHub
import forge.neo.android.engine.NeoThreads
import forge.neo.android.engine.Repeticiones
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

/**
 * LAS REPETICIONES (31-10-2026, decision 594): la lista de tus ultimas
 * partidas y, al tocar una, la mesa de siempre reproduciendola.
 *
 * Como `OnlineFlow`: un destino de `MainActivity` que se lleva su navegacion.
 * La logica, en [Repeticiones].  Los textos que ya tenia el escritorio
 * (`replays.*`, en los once idiomas) salen de `NeoText`.
 */
@Composable
fun RepeticionesFlow(onSalir: () -> Unit) {
    if (Repeticiones.viendo) {
        // Atras cierra la repeticion: no hay nada que perder.  Va ANTES de la
        // mesa para que los suyos (zona abierta, tierras) cierren primero.
        BackHandler(enabled = Zoom.carta == null) { Repeticiones.salir() }
        TableScreen(
            mesa = MatchHub.mesa,
            arrancando = MatchHub.arrancando,
            onSalir = { Repeticiones.salir() },
            // OK y el otro boton son Pausa y Velocidad (`ReplayPlayer`).  Lo
            // demas llega al cliente de la repeticion, que lo tira: tocar una
            // carta solo la amplia.
            onTocarCarta = { MatchHub.tocarCarta(it) },
            onTocarJugador = { MatchHub.tocarJugador(it) },
            onOk = { MatchHub.pulsarOk() },
            onCancelar = { MatchHub.pulsarCancelar() },
            onAbrirZona = { j, z -> MatchHub.abrirZona(j, z) },
            onCerrarZona = { MatchHub.cerrarZona() },
            onCerrarZonaDelMotor = { MatchHub.cerrarZonaDelMotor() },
            onVerZonaDelMotor = { MatchHub.verZonaDelMotor(it) },
            onFijarParadas = { mias, rival -> MatchHub.fijarParadas(mias, rival) },
            onRecordarPila = { llave, que -> MatchHub.recordarDePila(llave, que) },
            onAlternarParada = { MatchHub.alternarParada(it) },
            onAlternarRegistro = { MatchHub.alternarRegistro() },
            onVerRival = { MatchHub.verRival(it) },
        )
        return
    }
    BackHandler { onSalir() }
    ListaDeRepeticiones(onVolver = onSalir)
}

@Composable
private fun ListaDeRepeticiones(onVolver: () -> Unit) {
    var lista by remember { mutableStateOf<List<ReplayShare.Entry>?>(null) }
    var abriendo by remember { mutableStateOf(false) }
    var fallo by remember { mutableStateOf<String?>(null) }
    // Sube al importar o quitar: vuelve a leer la lista.
    var cambios by remember { mutableIntStateOf(0) }
    val corta = LocalPantallaCorta.current
    val context = LocalContext.current

    // IMPORTAR (decision 595): el selector de ficheros de Android.  Cualquier
    // tipo: un .frp llega como "application/octet-stream" o sin tipo, segun
    // de donde venga (Discord, WhatsApp, Drive).  Lo que no sea una
    // repeticion lo rechaza la cabecera, no la extension.
    val importar = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            forge.neo.android.engine.Repeticiones.importar(context, uri) { texto, nueva ->
                fallo = texto
                if (nueva) cambios++
            }
        }
    }

    LaunchedEffect(cambios) {
        NeoThreads.onInput {
            val l = Repeticiones.lista()
            NeoThreads.runLater { lista = l }
        }
    }

    Column(Modifier.fillMaxSize().background(Neo.Mesa).windowInsetsPadding(WindowInsets.safeDrawing)) {
        CabeceraDeModo(
            titulo = forge.neo.NeoText.get("replays.title"),
            subtitulo = tr("Tus últimas 20 partidas contra la IA, grabadas solas. Los dos botones de la mesa son Pausa y Velocidad."),
            onVolver = onVolver,
            compacta = corta,
        ) {
            BotonPlano(forge.neo.NeoText.get("replays.import")) { importar.launch(arrayOf("*/*")) }
        }
        val l = lista ?: return@Column
        if (l.isEmpty()) {
            val grabando = Ajustes.leerBool(forge.neo.NeoSettings.RECORD_REPLAYS, true)
            Vacio(forge.neo.NeoText.get(if (grabando) "replays.empty" else "replays.off"))
            return@Column
        }
        LazyColumn(
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.weight(1f).fillMaxWidth(),
        ) {
            items(l, key = { it.file.path }) { info ->
                FilaDeRepeticion(
                    info,
                    habilitada = !abriendo,
                    onCompartir = {
                        Repeticiones.compartir(context, info) { fallo = forge.neo.NeoText.get("replays.shareFailed") }
                    },
                    onQuitar = { Repeticiones.quitar(info) { cambios++ } },
                ) {
                    abriendo = true
                    Repeticiones.ver(info.file) {
                        abriendo = false
                        fallo = forge.neo.NeoText.get("replays.broken")
                    }
                }
            }
        }
    }
    Aviso(fallo) { fallo = null }
}

/** Una partida: quienes jugaban, cuando, y Compartir, Quitar y Ver. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FilaDeRepeticion(
    info: ReplayShare.Entry,
    habilitada: Boolean,
    onCompartir: () -> Unit,
    onQuitar: () -> Unit,
    onVer: () -> Unit,
) {
    var cuando = cuando(info.startMillis)
    if (info.imported) cuando += "  ·  " + forge.neo.NeoText.get("replays.imported")
    // Grabada con otro Forge: puede no abrirse.  Se avisa en vez de esconderla.
    if (info.otherVersion()) cuando += "  ·  " + forge.neo.NeoText.get("replays.otherVersion")
    Row(
        Modifier
            .widthIn(max = 720.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(Neo.Panel)
            .border(1.dp, Neo.Borde, RoundedCornerShape(10.dp))
            .clickable(enabled = habilitada, onClick = onVer)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                info.title,
                color = Neo.Texto,
                style = TextStyle(fontSize = 15.sp, fontWeight = FontWeight.SemiBold),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                cuando,
                color = Neo.TextoSuave,
                style = TextStyle(fontSize = 12.sp),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(12.dp))
        // FlowRow: en vertical los tres botones no caben al lado del titulo.
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            if (info.imported) BotonPlano(forge.neo.NeoText.get("replays.remove"), habilitado = habilitada, onPulsar = onQuitar)
            BotonPlano(forge.neo.NeoText.get("replays.share"), habilitado = habilitada, onPulsar = onCompartir)
            BotonGrande(forge.neo.NeoText.get("replays.watch"), habilitado = habilitada, onPulsar = onVer)
        }
    }
}

/** La fecha en el idioma de la interfaz ("16 oct 2026, 21:05"). */
private fun cuando(millis: Long): String = runCatching {
    val locale = runCatching { Locale.forLanguageTag(Traduccion.idioma) }.getOrDefault(Locale.getDefault())
    DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT)
        .withLocale(locale)
        .format(Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()))
}.getOrDefault("")
