package forge.neo.android.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import forge.neo.android.engine.AscentBridge

/**
 * "TU MAZO" Y "RELIQUIAS" EN LAS PANTALLAS DE NODO DE ASCENSO (decision 181).
 *
 * Pedido en Discord el 29-09-2026: *"allow us a way to view our deck during the
 * reward screen ... Slay the Spire has both its deck and map buttons visible"*.
 * Van en el hueco derecho de la cabecera del premio, el descanso, la tienda y
 * el evento, y lo que abren va ENCIMA: la pantalla del nodo sigue viva debajo
 * y no pierde lo que ya se ha elegido.  El escritorio igual (`AscentQuickLook`).
 */
@Composable
internal fun RowScope.BotonesDeConsulta(
    reliquias: Int,
    onMazo: () -> Unit,
    onReliquias: () -> Unit,
    onMapa: (() -> Unit)? = null,
) {
    // El mapa (decision 299): Discord, en un evento, *"A way to see the map
    // before making a choice from this screen"*.  Solo mirar.
    if (onMapa != null) {
        BotonPlano(tr("El mapa"), onPulsar = onMapa)
        Spacer(Modifier.width(8.dp))
    }
    BotonPlano(tr("Tu mazo"), onPulsar = onMazo)
    if (reliquias > 0) {
        Spacer(Modifier.width(8.dp))
        BotonPlano(tr("Reliquias ({0})", reliquias), onPulsar = onReliquias)
    }
}

/** Tus reliquias, como carta y con su texto.  Solo mirar. */
@Composable
internal fun AscentRelicsLook(reliquias: List<AscentBridge.ReliquiaBrief>, onVolver: () -> Unit) {
    Box(Modifier.fillMaxSize().background(Neo.Mesa)) {
        Column(Modifier.fillMaxSize()) {
            CabeceraDeModo(
                titulo = tr("Reliquias ({0})", reliquias.size),
                onVolver = onVolver,
            )
            LazyVerticalGrid(
                columns = GridCells.Adaptive(170.dp),
                modifier = Modifier.weight(1f).fillMaxWidth().padding(horizontal = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items(reliquias, key = { it.id }) { r ->
                    Column(Modifier.fillMaxWidth()) {
                        r.carta?.let { CartaTocable(it, Modifier.fillMaxWidth()) }
                        Spacer(Modifier.height(4.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            PuntosDeReliquia(r.colores, 8.dp)
                            if (r.colores != 0) Spacer(Modifier.width(5.dp))
                            Text(r.nombre, color = colorDeRareza(r.rareza),
                                style = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.SemiBold))
                        }
                        Text(r.texto, color = Neo.TextoSuave, style = TextStyle(fontSize = 11.sp, lineHeight = 15.sp))
                    }
                }
            }
        }
    }
}
