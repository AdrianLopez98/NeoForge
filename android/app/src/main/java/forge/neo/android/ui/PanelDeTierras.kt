package forge.neo.android.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Acceso manual sin apilar ni reordenar al girar: el siguiente toque conserva su sitio. */
@Composable
internal fun PanelDeTierras(
    tierras: List<CardOnTable>, tocar: (Int) -> Unit, cerrar: () -> Unit, modifier: Modifier,
    /**
     * EL MANA FLOTANTE, tambien aqui.  Con el pago a mano este panel se abre
     * solo y tapa la chapa, que es donde esta la reserva: justo cuando se
     * puede pagar con ella no se podia tocar.
     */
    mana: List<ManaFlotante> = emptyList(),
    /**
     * LAS DE UN RIVAL (decision 336): solo para mirar.  Con su nombre en el
     * titulo, y tocar una la amplia en vez de activarla.
     */
    deRival: String? = null,
    /** Lo que estas pagando (decision 392): el aviso del motor queda debajo del panel. */
    pagando: Pagando? = null,
) {
    Column(modifier.background(Neo.Panel).clickable { }.padding(8.dp)) {
        // EN VERTICAL NO CABE TODO EN UNA FILA (02-11-2026): lo de la derecha
        // (lo que pagas, la reserva y el boton) se comia el ancho y el titulo
        // salia a una letra por renglon.  Por debajo de 600 dp va en dos filas.
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val estrecho = maxWidth < 600.dp
            val titulo: @Composable (Modifier) -> Unit = { m ->
                Column(m) {
                    Text(
                        if (deRival != null) tr("Tierras de {0}: {1} enderezadas / {2}", deRival,
                            tierras.count { !it.girada }, tierras.size)
                        else tr("Tierras: {0} enderezadas / {1}", tierras.count { !it.girada }, tierras.size),
                        color = Neo.Texto, fontSize = 13.sp)
                    Text(if (deRival != null) tr("Toca una para ampliarla")
                        else tr("Toca para activar; mant\u00e9n pulsado para ampliar"),
                        color = Neo.TextoSuave, fontSize = 10.sp)
                }
            }
            val derecha: @Composable RowScope.() -> Unit = {
                // LO QUE PAGAS, a la vista: el coste que falta, con sus simbolos, y de
                // que carta.  Baja con cada tierra que tocas.
                if (pagando != null && deRival == null) {
                    Column(horizontalAlignment = Alignment.End, modifier = Modifier.padding(end = 12.dp)) {
                        Text(
                            if (pagando.carta.isBlank()) tr("Pagando") else tr("Pagando {0}", pagando.carta),
                            color = Neo.TextoSuave, fontSize = 10.sp, maxLines = 1,
                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                            modifier = Modifier.widthIn(max = 220.dp),
                        )
                        if (pagando.coste.isNotBlank()) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(tr("Falta"), color = Neo.Aviso, fontSize = 12.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold)
                                Spacer(Modifier.width(6.dp))
                                CosteDeMana(pagando.coste, tamano = 20.dp)
                            }
                        }
                    }
                }
                if (mana.isNotEmpty()) {
                    ReservaDeMana(mana, onUsar = { m -> forge.neo.android.engine.MatchHub.usarMana(m) })
                    Spacer(Modifier.width(12.dp))
                }
                BotonPlano(tr("Volver a la mesa"), onPulsar = cerrar)
            }
            if (estrecho) {
                Column(Modifier.fillMaxWidth()) {
                    titulo(Modifier.fillMaxWidth())
                    Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.End, content = derecha)
                }
            } else {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    titulo(Modifier.weight(1f))
                    derecha()
                }
            }
        }
        // En un movil de pie, 124 dejaba dos columnas muy anchas: con 104 caben tres
        // y la girada no se queda en una tira (decision 876).
        LazyVerticalGrid(columns = GridCells.Adaptive(if (LocalPantallaEstrecha.current) 104.dp else 124.dp),
            modifier = Modifier.weight(1f),
            horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp),
            contentPadding = PaddingValues(vertical = 8.dp)) {
            items(tierras, key = { it.id }) { tierra ->
                // Cada copia tiene su propio id. El motor decide que significa activar y si es legal.
                CardMini(tierra, false, false, { tocar(tierra.id) }, {},
                    Modifier.height(92.dp).fillMaxWidth(), soloArte = true, encogerASuMedida = true)
            }
        }
    }
}
