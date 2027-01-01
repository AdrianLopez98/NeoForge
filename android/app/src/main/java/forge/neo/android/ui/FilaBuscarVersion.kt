package forge.neo.android.ui

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp
import forge.neo.NeoText
import forge.neo.android.engine.AvisoDeVersion
import forge.neo.update.ItchVersion

/**
 * «BUSCAR ACTUALIZACIONES» (28-12-2026, decision 915): con "Ahora no" ya no
 * habia forma de volver al aviso.  Aqui solo se puede ir a itch.io: el APK no se
 * instala solo.  Los textos son los del PC, que llegan por el jar.
 */
@Composable
internal fun FilaBuscarVersion() {
    val mia = versionDeLaApp()
    val abrir = LocalUriHandler.current
    var buscando by remember { mutableStateOf(false) }
    var nueva by remember { mutableStateOf<String?>(null) }
    var nota by remember { mutableStateOf("") }
    Fila("Neo Forge ${mia ?: ""}".trim(), nueva?.let { NeoText.get("update.available", it) } ?: nota) {
        if (nueva != null) {
            BotonPlano(NeoText.get("update.open"), resaltado = true) {
                runCatching { abrir.openUri(ItchVersion.PAGE_URL) }
            }
            Spacer(Modifier.width(6.dp))
        }
        BotonPlano(NeoText.get("settings.update.search"), habilitado = !buscando) {
            buscando = true
            nueva = null
            nota = NeoText.get("settings.update.searching")
            AvisoDeVersion.buscar(mia) { seSabe, encontrada ->
                buscando = false
                nueva = encontrada
                nota = if (!seSabe) NeoText.get("settings.update.unknown")
                    else NeoText.get("settings.update.upToDate", mia ?: "")
            }
        }
    }
}
