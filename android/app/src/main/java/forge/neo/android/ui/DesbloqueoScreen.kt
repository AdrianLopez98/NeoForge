package forge.neo.android.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import forge.neo.NeoText
import forge.neo.android.engine.QuestUnlockBridge

/**
 * DESBLOQUEAR UNA EXPANSION.  Ver DECISIONES 481.  Lo mismo que el escritorio
 * (`QuestScreen.showUnlockOffers`), con sus textos del jar: las mas cercanas en
 * fecha primero, con su precio, y desbloquear pregunta.
 */
@Composable
fun DesbloqueoScreen(
    ofertas: List<QuestUnlockBridge.Oferta>?,
    creditos: Long,
    onElegir: (Int) -> Unit,
    onVolver: () -> Unit,
) {
    var preguntando by remember { mutableStateOf<QuestUnlockBridge.Oferta?>(null) }
    Box(Modifier.fillMaxSize().background(Neo.Mesa)) {
        Column(Modifier.fillMaxSize()) {
            CabeceraDeModo(
                titulo = NeoText.get("quest.unlock.title"),
                subtitulo = NeoText.get("quest.unlock.sub", creditos),
                onVolver = onVolver,
            ) {}
            if (ofertas == null) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("…", color = Neo.TextoSuave)
                }
                return@Column
            }
            LazyColumn(
                Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(ofertas, key = { it.indice }) { o ->
                    Panel(Modifier.fillMaxWidth()) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(o.nombre, color = Neo.Texto, style = MaterialTheme.typography.titleSmall)
                                Text(NeoText.get("quest.unlock.price", o.precio), color = Neo.TextoSuave,
                                    style = TextStyle(fontSize = 12.sp))
                            }
                            Spacer(Modifier.width(10.dp))
                            if (o.llega) {
                                BotonGrande(NeoText.get("quest.unlock.pick"), onPulsar = { preguntando = o })
                            } else {
                                Text(NeoText.get("quest.unlock.cantAfford", o.precio - creditos), color = Neo.TextoSuave,
                                    style = TextStyle(fontSize = 12.sp), modifier = Modifier.padding(end = 6.dp))
                            }
                        }
                    }
                }
            }
        }
        preguntando?.let { o ->
            Confirmacion(
                titulo = NeoText.get("quest.unlock.confirmTitle", o.nombre.substringBefore("  ·  ")),
                detalle = NeoText.get("quest.unlock.confirmBody", o.precio, creditos - o.precio,
                    o.nombre.substringBefore("  ·  ")),
                aceptar = NeoText.get("quest.unlock.pick"),
                onAceptar = { preguntando = null; onElegir(o.indice) },
                onCancelar = { preguntando = null },
            )
        }
    }
}
