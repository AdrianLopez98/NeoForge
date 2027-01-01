package forge.neo.android.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import forge.neo.android.engine.OnlineBridge
import kotlinx.coroutines.delay

/*
 * EL CHAT DENTRO DE UNA PARTIDA EN RED (decision 316).
 *
 * Pedido en Discord (11-10-2026): *"Would it be possible to add the chat box
 * function inside a match, instead of only before a match starts in networking
 * mode?"*.  El PC lo tiene desde el 18-09-2026 (`NetChatView`); aqui el chat solo
 * vivia en la sala, y la sala no se ve mientras se juega.  Lo que se perdia no
 * era solo la charla: es tambien por donde el servidor cuenta que alguien se ha
 * caido y que la partida le espera, y donde el anfitrion escribe sus comandos
 * (`/skipreconnect`).
 *
 * Tres piezas, las tres solo en red:
 *
 * - [BotonDeChat], al lado del menu, con lo que ha llegado sin leer.
 * - [AvisoDeChatReciente]: lo que llega con el chat cerrado sale unos segundos
 *   encima de la mesa, sin parar nada (como el aviso de la esquina del PC).
 *   Tocarlo abre el chat.
 * - [PanelDeChat]: el MISMO chat de la sala (`Chat`, en OnlineFlow), con lo dicho
 *   antes de empezar.  **No para la partida**: los demas siguen jugando, y no
 *   esta el motor esperando una respuesta detras.  Sube por encima del teclado.
 */

@Composable
internal fun BotonDeChat(sinLeer: Int, onPulsar: () -> Unit) {
    val hay = sinLeer > 0
    Box(
        Modifier.height(30.dp).clip(RoundedCornerShape(8.dp))
            .background(Color(0x730B1219))
            .border(1.dp, (if (hay) Neo.Acento else Neo.Borde).copy(alpha = .7f), RoundedCornerShape(8.dp))
            .clickable(onClick = onPulsar)
            .padding(horizontal = 8.dp)
            .semantics { contentDescription = tr("Chat") },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            if (hay) tr("Chat") + "  " + sinLeer else tr("Chat"),
            color = if (hay) Neo.Acento else Neo.TextoSuave,
            fontSize = 12.sp,
            fontWeight = if (hay) FontWeight.Bold else FontWeight.Normal,
            maxLines = 1,
        )
    }
}

/** La ultima linea que ha llegado con el chat cerrado, cinco segundos. */
@Composable
internal fun AvisoDeChatReciente(modifier: Modifier, onAbrir: () -> Unit) {
    val nuevo = OnlineBridge.chatNuevo
    var visible by remember { mutableStateOf<Pair<Int, String>?>(null) }
    LaunchedEffect(nuevo) {
        if (nuevo != null) {
            visible = nuevo
            delay(5000)
            if (visible == nuevo) visible = null
        }
    }
    val (_, texto) = visible ?: return
    Box(
        modifier
            .widthIn(max = 460.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(Color(0xE60E1620))
            .border(1.dp, Neo.Acento.copy(alpha = .55f), RoundedCornerShape(10.dp))
            .clickable(onClick = onAbrir)
            .padding(horizontal = 12.dp, vertical = 7.dp),
    ) {
        Text(texto, color = Neo.Texto, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
internal fun PanelDeChat(lineas: List<String>, onCerrar: () -> Unit) {
    BackHandler(enabled = Zoom.carta == null, onBack = onCerrar)
    // Mientras se ve, lo que llega ya se esta leyendo: ni numerito ni aviso.
    DisposableEffect(Unit) {
        OnlineBridge.chatALaVista(true)
        onDispose { OnlineBridge.chatALaVista(false) }
    }
    // ⚠️ SIN ESTO EL TECLADO DEJA LA PANTALLA EN NEGRO hasta la siguiente
    // tecla: la ventana se desplaza Y el panel sube por su `imePadding`.
    VentanaQuietaConTeclado()
    val corta = LocalPantallaCorta.current
    val soltarTeclado = cerrarTeclado()
    Box(
        Modifier
            .fillMaxSize()
            .background(Neo.Mesa.copy(alpha = 0.72f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onCerrar,
            )
            .imePadding(),
        contentAlignment = Alignment.Center,
    ) {
        Chat(
            lineas,
            Modifier
                .padding(if (corta) 8.dp else 24.dp)
                .fillMaxWidth(if (corta) 0.94f else 0.56f)
                .fillMaxHeight(if (corta) 1f else 0.8f)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    // Tocar un hueco del panel cierra el teclado (decision 176).
                    onClick = soltarTeclado,
                ),
            onCerrar = onCerrar,
            vacio = tr("Lo que escribas aquí lo leen todos los jugadores de la partida."),
        )
    }
}
