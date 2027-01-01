package forge.neo.android.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import forge.neo.android.engine.RegistroDeFallos

/**
 * EL FALLO QUE NO SE VA SOLO (decision 326).
 *
 * La Aventura cerrada por un fallo, o una partida parada porque el hilo del
 * motor ha muerto.  Hasta el 12-10-2026 lo contaban un `Toast` de tres segundos
 * y un `Aviso` de cuatro (Discord: *"it went away before I could read it"*).
 * Aqui se queda hasta que se cierra, el fallo se puede seleccionar y copiar, y
 * hay lo que se puede hacer despues: **volver a la Aventura** (el "Retry" que
 * se pedia; `AventuraActivity.abrir` la reabre en un proceso nuevo, que tras un
 * `OutOfMemoryError` es justo lo que hace falta) o **salir de la partida**.
 *
 * @param onReintentar volver a la Aventura; null si no aplica
 * @param onSalir salir de la partida; null si no aplica
 */
@Composable
fun DialogoDeFallo(
    fallo: RegistroDeFallos.Fallo,
    onReintentar: (() -> Unit)?,
    onSalir: (() -> Unit)?,
    onCerrar: () -> Unit,
) {
    val clip = LocalClipboardManager.current
    var copiado by remember(fallo) { mutableStateOf(false) }
    LaunchedEffect(copiado) {
        if (copiado) {
            kotlinx.coroutines.delay(1500)
            copiado = false
        }
    }
    val aventura = fallo.donde == RegistroDeFallos.Donde.AVENTURA
    val atasco = fallo.donde == RegistroDeFallos.Donde.IA
    val cierre = fallo.donde == RegistroDeFallos.Donde.CIERRE
    Box(
        Modifier
            .fillMaxSize()
            .background(Neo.Mesa.copy(alpha = 0.88f))
            .clickable(onClick = {}),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .fillMaxWidth(0.92f)
                .widthIn(max = 520.dp)
                .heightIn(max = 420.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(Neo.Panel)
                .border(1.dp, Neo.Peligro.copy(alpha = 0.5f), RoundedCornerShape(14.dp))
                .padding(22.dp),
        ) {
            Column {
                Text(
                    if (aventura) tr("La Aventura se ha cerrado por un fallo:")
                    else if (atasco) tr("La IA se ha atascado pensando")
                    else if (cierre) tr("Neo Forge se cerró por un fallo la última vez")
                    else tr("La partida se ha parado por un fallo del motor"),
                    style = MaterialTheme.typography.titleMedium,
                    color = Neo.Texto,
                )
                Spacer(Modifier.height(10.dp))
                // El fallo y la ayuda se desplazan; los botones no se van con ellos.
                Box(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
                    Column {
                        SelectionContainer {
                            Text(
                                // Solo la primera linea: la traza (decision 519) va al Copiar.
                                fallo.texto.lineSequence().first(),
                                color = Neo.Aviso,
                                style = TextStyle(fontSize = 13.sp, lineHeight = 18.sp),
                            )
                        }
                        Spacer(Modifier.height(10.dp))
                        Text(
                            if (aventura) {
                                tr("Lo guardado hasta el último punto se conserva. El fallo queda en Ajustes, Datos, «Últimos fallos».")
                            } else if (cierre) {
                                tr("Mándamelo con Copiar, por favor (en Discord o en itch.io): con esto puedo arreglarlo. Queda también en Ajustes, Datos, «Últimos fallos».")
                            } else if (atasco) {
                                tr("Lo que estaba haciendo queda en Ajustes, Datos, «Últimos fallos»: mándamelo con Copiar, por favor. Si la partida no sigue, sal y vuelve a empezar.")
                            } else {
                                tr("No se puede seguir desde aquí: sal de la partida y vuelve a empezar. El fallo queda en Ajustes, Datos, «Últimos fallos».")
                            },
                            color = Neo.TextoSuave,
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                }
                Spacer(Modifier.height(18.dp))
                FilaQueSeParte(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.End),
                ) {
                    BotonPlano(if (copiado) tr("¡Copiado!") else tr("Copiar")) {
                        clip.setText(AnnotatedString(RegistroDeFallos.comoTexto(listOf(fallo))))
                        copiado = true
                    }
                    BotonPlano(tr("Cerrar"), onPulsar = onCerrar)
                    if (onReintentar != null) {
                        BotonGrande(tr("Volver a la Aventura"), onPulsar = onReintentar)
                    }
                    if (onSalir != null) {
                        BotonGrande(tr("Salir de la partida"), onPulsar = onSalir)
                    }
                }
            }
        }
    }
}

/**
 * Ajustes -> Datos -> «Últimos fallos» (decision 326): los que han cerrado la
 * Aventura o parado una partida, con su fecha, para copiarlos y mandarlos.
 */
@Composable
internal fun FilaUltimosFallos() {
    val clip = LocalClipboardManager.current
    var fallos by remember { mutableStateOf(RegistroDeFallos.lista()) }
    var vaciando by remember { mutableStateOf(false) }
    var copiado by remember { mutableStateOf(false) }
    LaunchedEffect(copiado) {
        if (copiado) {
            kotlinx.coroutines.delay(1500)
            copiado = false
        }
    }
    Column(
        Modifier
            .fillMaxWidth()
            .widthIn(max = 900.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(Neo.Panel.copy(alpha = 0.6f))
            .padding(16.dp),
    ) {
        Text(tr("Últimos fallos"), color = Neo.Texto, style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(4.dp))
        Text(
            tr("Lo que ha cerrado la Aventura o parado una partida, con su fecha. Cópialo para mandarlo por Discord si quieres que se arregle."),
            color = Neo.TextoSuave,
            style = TextStyle(fontSize = 12.sp, lineHeight = 17.sp),
        )
        Spacer(Modifier.height(10.dp))
        if (fallos.isEmpty()) {
            Text(tr("Ninguno."), color = Neo.TextoSuave, style = TextStyle(fontSize = 13.sp))
        } else {
            SelectionContainer {
                Text(
                    RegistroDeFallos.comoTexto(fallos.take(5)),
                    color = Neo.Aviso,
                    style = TextStyle(fontSize = 12.sp, lineHeight = 17.sp),
                )
            }
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                // Vaciar no se deshace: pregunta en el mismo sitio, con «Cancelar» donde
                // estaba el dedo (decision 880).
                if (vaciando) {
                    BotonPlano(tr("Borrar")) {
                        RegistroDeFallos.vaciar()
                        fallos = RegistroDeFallos.lista()
                        vaciando = false
                    }
                    BotonPlano(tr("Cancelar")) { vaciando = false }
                } else {
                    BotonPlano(if (copiado) tr("¡Copiado!") else tr("Copiar todo")) {
                        clip.setText(AnnotatedString(RegistroDeFallos.comoTexto(fallos)))
                        copiado = true
                    }
                    BotonPlano(tr("Vaciar")) { vaciando = true }
                }
            }
        }
    }
}
