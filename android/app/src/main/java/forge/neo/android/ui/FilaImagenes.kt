package forge.neo.android.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import forge.neo.android.engine.RegistroDeImagenes

/**
 * Ajustes -> Datos -> «Imágenes que no llegan» (decision 852): que imagenes no
 * han llegado y por que, para copiarlo y mandarlo.  Es la foto de cuando se
 * abre la pestanya; al copiar se vuelve a sacar.
 */
@Composable
internal fun FilaImagenes() {
    val clip = LocalClipboardManager.current
    val context = LocalContext.current
    val texto = remember { RegistroDeImagenes.comoTexto(context) }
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
        Text(tr("Imágenes que no llegan"), color = Neo.Texto, style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(4.dp))
        Text(
            tr("Si alguna carta sale sin arte, copia esto y mándamelo por Discord: dice qué imágenes no han llegado y por qué."),
            color = Neo.TextoSuave,
            style = TextStyle(fontSize = 12.sp, lineHeight = 17.sp),
        )
        Spacer(Modifier.height(10.dp))
        SelectionContainer {
            Text(
                texto.lines().take(9).joinToString("\n"),
                color = Neo.TextoSuave,
                style = TextStyle(fontSize = 12.sp, lineHeight = 17.sp),
            )
        }
        Spacer(Modifier.height(10.dp))
        BotonPlano(if (copiado) tr("¡Copiado!") else tr("Copiar todo")) {
            clip.setText(AnnotatedString(RegistroDeImagenes.comoTexto(context)))
            copiado = true
        }
    }
}
