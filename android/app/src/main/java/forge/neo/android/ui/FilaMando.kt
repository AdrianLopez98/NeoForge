package forge.neo.android.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import forge.neo.NeoText
import forge.neo.pad.PadSettings

/** Que boton hace que.  Los textos son los del PC (`pad.*`, por el jar). */
private val GUIA = listOf(
    "pad.stick.left" to "pad.does.move",
    "pad.dpad" to "pad.does.nudge",
    "pad.stick.right" to "pad.does.scroll",
    "A / ✕" to "pad.does.click",
    "X / □" to "pad.does.read",
    "B / ○" to "pad.does.back",
    "Y / △" to "pad.does.pass",
    "LB / L1" to "pad.does.undo",
    "Start / Options" to "pad.does.menu",
    "View / Share" to "pad.does.hold",
    "RT / R2" to "pad.does.fast",
    "LT / L2" to "pad.does.slow",
)

/** Ajustes -> General: jugar con mando, y la guia debajo si esta puesto (decision 853). */
@Composable
internal fun FilaMando() {
    var puesto by remember { mutableStateOf(PadSettings.enabled()) }
    var velocidad by remember { mutableStateOf(PadSettings.speed()) }
    var conectados by remember { mutableStateOf(Mando.conectados()) }
    Mando.MirarConectados { conectados = Mando.conectados() }
    Fila(NeoText.get("pad.mode.pad"),
        if (conectados.isEmpty()) NeoText.get("pad.none")
        else NeoText.get("pad.connected", conectados.joinToString(", "))) {
        for (si in listOf(true, false)) {
            SegmentoDeAjuste(if (si) tr("Sí") else tr("No"), puesto == si) {
                PadSettings.setEnabled(si)
                puesto = si
                if (!si) {
                    Mando.soltarTodo()
                    Mando.esconder()
                }
            }
            if (si) Spacer(Modifier.width(6.dp))
        }
    }
    if (!puesto) return
    Fila(NeoText.get("pad.speed"), "") {
        for ((clave, v) in listOf("pad.speed.slow" to 0.6, "pad.speed.normal" to 1.0, "pad.speed.fast" to 1.5)) {
            SegmentoDeAjuste(NeoText.get(clave), kotlin.math.abs(velocidad - v) < 0.01) {
                PadSettings.setSpeed(v)
                velocidad = v
            }
            Spacer(Modifier.width(6.dp))
        }
    }
    Column(
        Modifier.fillMaxWidth().widthIn(max = 900.dp).clip(RoundedCornerShape(10.dp))
            .background(Neo.Panel.copy(alpha = 0.6f)).padding(16.dp),
    ) {
        for ((boton, hace) in GUIA) {
            Row(Modifier.padding(vertical = 3.dp)) {
                Text(if (boton.startsWith("pad.")) NeoText.get(boton) else boton, color = Neo.TextoSuave,
                    style = TextStyle(fontSize = 13.sp, lineHeight = 18.sp), modifier = Modifier.width(150.dp))
                Text(NeoText.get(hace), color = Neo.Texto, style = TextStyle(fontSize = 13.sp, lineHeight = 18.sp))
            }
        }
    }
    Spacer(Modifier.height(8.dp))
}
