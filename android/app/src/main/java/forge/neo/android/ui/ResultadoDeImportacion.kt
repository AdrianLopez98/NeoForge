package forge.neo.android.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * LO QUE PASO AL IMPORTAR TUS DATOS (decision 186), hasta que se pulse
 * "Aceptar".  No un [Aviso]: ese se va solo a los 4 segundos, y aqui va la
 * ruta de la copia de lo que habia antes, que hay que poder leer.
 */
@Composable
fun ResultadoDeImportacion(texto: String, titulo: String = tr("Datos importados"), onCerrar: () -> Unit) {
    val corta = LocalPantallaCorta.current
    BackHandler(enabled = true) { onCerrar() }
    Box(
        Modifier
            .fillMaxSize()
            .background(Neo.Mesa.copy(alpha = 0.85f))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {},
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier
                .padding(if (corta) 12.dp else 24.dp)
                .fillMaxWidth(if (corta) 0.94f else 0.6f)
                .clip(RoundedCornerShape(14.dp))
                .background(Neo.Panel)
                .border(1.dp, Neo.Acento.copy(alpha = 0.5f), RoundedCornerShape(14.dp))
                .padding(20.dp),
        ) {
            Text(titulo, color = Neo.Texto, style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(8.dp))
            // Lo largo se desplaza por dentro: el boton, siempre a la vista.
            Text(
                texto,
                color = Neo.TextoSuave,
                style = TextStyle(fontSize = 13.sp, lineHeight = 18.sp),
                modifier = Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
            )
            Spacer(Modifier.height(14.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                BotonGrande(tr("Aceptar"), onPulsar = onCerrar)
            }
        }
    }
}
