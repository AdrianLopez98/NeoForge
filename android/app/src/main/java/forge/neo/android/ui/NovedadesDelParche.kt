package forge.neo.android.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * LAS NOTAS DEL PARCHE AL ABRIR UNA VERSION NUEVA (decision 666; Discord,
 * 11-11-2026: «I didn't get the patch note pop-up on Android after installing
 * the new version»).  Lo mismo que el menu del PC: las notas son las de la
 * release `v<version>` de GitHub (`PatchNotes`, del jar), se piden una vez por
 * arranque al llegar al menu, y la regla de cuando salen es la misma
 * (`PatchNotes.due`: version mas nueva que la vista; un jugador nuevo no las
 * ve).  Con el boton de apoyar el proyecto en Ko-fi: quien actualiza con el APK
 * o con Obtainium ya no pasa por el popup de donar de itch.io.
 */
object NovedadesDelParche {

    private const val KOFI_URL = "https://ko-fi.com/dokkodolabs"

    /** (version, notas) a ensenyar; null si nada.  Estado de Compose. */
    var pendiente by mutableStateOf<Pair<String, String>?>(null)
        private set

    private var mirado = false

    /** Al llegar al menu: una vez por arranque.  Sin red no pasa nada. */
    fun mirar() {
        if (mirado) return
        mirado = true
        val version = runCatching { forge.neo.NeoVersion.neoVersion() }.getOrNull() ?: return
        if (!runCatching { forge.neo.update.PatchNotes.due(version) }.getOrDefault(false)) return
        forge.neo.update.PatchNotes.fetch(version) { notas ->
            if (notas != null) {
                forge.neo.android.engine.NeoThreads.runLater { pendiente = version to notas }
            }
        }
    }

    fun cerrar() {
        val p = pendiente ?: return
        runCatching { forge.neo.update.PatchNotes.markSeen(p.first) }
        pendiente = null
    }

    @Composable
    fun Dialogo(version: String, notas: String) {
        val abrir = LocalUriHandler.current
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
                    .widthIn(max = 560.dp)
                    .heightIn(max = 520.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Neo.Panel)
                    .border(1.dp, Neo.Acento.copy(alpha = 0.5f), RoundedCornerShape(14.dp))
                    .padding(22.dp),
            ) {
                Column {
                    Text(
                        forge.neo.NeoText.get("update.notes.title", version),
                        style = MaterialTheme.typography.titleMedium,
                        color = Neo.Texto,
                    )
                    Spacer(Modifier.height(10.dp))
                    Box(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
                        Column {
                            TextoConMana(
                                notas,
                                color = Neo.Texto,
                                style = TextStyle(fontSize = 13.sp, lineHeight = 18.sp),
                            )
                            Spacer(Modifier.height(12.dp))
                            Text(
                                forge.neo.NeoText.get("update.notes.support"),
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
                        BotonPlano(forge.neo.NeoText.get("common.close")) { cerrar() }
                        BotonGrande(forge.neo.NeoText.get("update.notes.kofi")) {
                            runCatching { abrir.openUri(KOFI_URL) }
                            cerrar()
                        }
                    }
                }
            }
        }
    }
}
