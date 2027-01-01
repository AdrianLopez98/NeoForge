package forge.neo.android.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * LA CORTINA DEL HOT SEAT (decision 221): varias personas en el mismo movil, y
 * al pasar el turno de decidir a otra se tapa la mesa entera hasta que esa
 * persona dice que lo tiene.  Sin ella, al girar la mesa se veia un instante la
 * mano del otro.
 *
 * Va por encima de TODO - tambien del dialogo del motor, que se queda debajo
 * esperando sin perderse - y se come los toques y el boton de atras: lo unico
 * que se puede hacer con ella puesta es quitarla.
 */
@Composable
fun CortinaHotSeat(quien: String, onSeguir: () -> Unit) {
    BackHandler(onBack = {})
    Box(
        Modifier
            .fillMaxSize()
            .background(Brush.radialGradient(listOf(Color(0xFF1B2430), Color(0xFF0A0E13))))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {},
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier.widthIn(max = 520.dp).padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(
                tr("Le toca a {0}", quien),
                color = Neo.Texto,
                style = TextStyle(fontSize = 30.sp, fontWeight = FontWeight.Bold),
                textAlign = TextAlign.Center,
            )
            Text(
                tr("Pásale el móvil a {0}. Los demás, no miréis la pantalla.", quien),
                color = Neo.TextoSuave,
                style = TextStyle(fontSize = 16.sp),
                textAlign = TextAlign.Center,
            )
            BotonGrande(tr("Soy {0}, seguir", quien), onPulsar = onSeguir)
        }
    }
}
