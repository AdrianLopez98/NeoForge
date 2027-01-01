package forge.neo.android.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * De que color es una reliquia de Ascenso (decision 749; Discord, 29-11-2026:
 * "Is there a way to see for each relic which colors it is associated with").
 * Un puntito por color, en el orden WUBRG; nada si sale para todos los mazos.
 * El color lo declara el catalogo (`AscentRelic.getColors`, del jar), no la
 * carta, que para el motor es incolora.
 */
@Composable
fun PuntosDeReliquia(colores: Int, tam: Dp = 7.dp) {
    if (colores == 0) return
    Row(horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.CenterVertically) {
        Mana.ORDEN.forEach { c ->
            if (colores and c != 0) {
                Box(
                    Modifier
                        .size(tam)
                        .background(Mana.color(c), CircleShape)
                        .border(1.dp, Color.Black.copy(alpha = 0.55f), CircleShape)
                )
            }
        }
    }
}

/** Cuantos puntitos lleva (para saber cuanto relleno quitar a una pastilla). */
fun cuantosColores(colores: Int): Int = Mana.ORDEN.count { colores and it != 0 }
