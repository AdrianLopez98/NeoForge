package forge.neo.android.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.material3.Text

/**
 * EL CODIGO DE LA RUN, a la vista y a un toque de copiarse (decision 234).
 *
 * Pedido en Discord el 06-10-2026: lo que importa es que el jugador vea QUE
 * semilla esta jugando, por si la quiere compartir.  Al tocarlo se copia el
 * codigo ENTERO (modo, Ascension, expansiones, version y semilla: ver
 * `forge.neo.ascent.AscentSeed`) y dice "Copiado" un momento.
 *
 * @param corto ensenyar solo las ocho letras de la semilla (en sus dos grupos), donde no cabe el
 *   codigo entero (la cabecera del mapa en un movil).  Se copia entero igual.
 */
@Composable
internal fun BotonCodigo(codigo: String?, corto: Boolean = false) {
    if (codigo.isNullOrBlank()) return
    val clip = LocalClipboardManager.current
    var copiado by remember(codigo) { mutableStateOf(false) }
    LaunchedEffect(copiado) {
        if (copiado) {
            kotlinx.coroutines.delay(1500)
            copiado = false
        }
    }
    // La semilla son los dos ultimos grupos ("G6D4-557P").
    val visible = if (corto) codigo.split('-').takeLast(2).joinToString("-")
        // Con muchas expansiones el codigo pasa de mil letras; se copia entero.
        else forge.neo.ascent.AscentPoolPresets.shownCode(codigo)
    BotonPlano(if (copiado) tr("¡Copiado!") else tr("Código: {0}", visible)) {
        clip.setText(AnnotatedString(codigo))
        copiado = true
    }
}

/** El campo donde se pega el codigo de otra run. */
@Composable
internal fun CampoDeCodigo(
    texto: String,
    /** Lo que se lee con el campo vacio. */
    marcador: String = tr("Pega aquí el código (p. ej. {0})", "STD-A0-V1.0.15-K7QF-2M9X"),
    onCambio: (String) -> Unit,
) {
    Box(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(Neo.Panel)
            .border(1.dp, Neo.Borde, RoundedCornerShape(8.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        BasicTextField(
            value = texto,
            onValueChange = onCambio,
            singleLine = true,
            textStyle = TextStyle(color = Neo.Texto, fontSize = 14.sp, fontFamily = FontFamily.Monospace),
            cursorBrush = SolidColor(Neo.Acento),
            modifier = Modifier.fillMaxWidth(),
        )
        if (texto.isEmpty()) {
            Text(
                marcador,
                color = Neo.TextoSuave,
                style = TextStyle(fontSize = 13.sp),
                maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
            )
        }
    }
}
