package forge.neo.android.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import forge.neo.NeoText
import forge.neo.android.engine.LimitedBridge

/**
 * LOS CUBOS EN EL DRAFT Y EN EL SELLADO, con la barra de importar de
 * CubeCobra (decision 503, Discord 25-10-2026).  Como el escritorio
 * (`forge.neo.ui.CubeView`): el enlace o ID, un boton, y lo que ha pasado;
 * debajo la rejilla, con los importados delante y su "Quitar" de dos toques.
 *
 * Sin selector de ficheros ni nada que pida un ActivityResultRegistryOwner:
 * se puede usar tambien desde la Aventura sin reventar (decision 492).
 */
@Composable
internal fun EleccionDeCubo(
    cubos: List<LimitedBridge.Cubo>,
    busqueda: String,
    elegido: String?,
    onElegir: (String) -> Unit,
    /** La lista ha cambiado (importado o quitado): hay que volver a pedirla.  Con el nombre a elegir. */
    onCambio: (String?) -> Unit,
    modifier: Modifier = Modifier,
) {
    var enlace by remember { mutableStateOf("") }
    var estado by remember { mutableStateOf(NeoText.get("cube.import.about")) }
    var bajando by remember { mutableStateOf(false) }
    var quitando by remember { mutableStateOf<String?>(null) }
    val visibles = remember(cubos, busqueda) {
        if (busqueda.isBlank()) cubos else cubos.filter { it.nombre.contains(busqueda, true) }
    }
    Column(modifier) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CampoDeTexto(
                valor = enlace,
                modifier = Modifier.weight(1f),
                marcador = NeoText.get("cube.import.prompt"),
                onCambio = { enlace = it },
            )
            Spacer(Modifier.width(8.dp))
            BotonPlano(NeoText.get("cube.import.go"), habilitado = !bajando && enlace.isNotBlank()) {
                if (forge.neo.draft.CubeCobra.parseId(enlace) == null) {
                    estado = NeoText.get("cube.import.badId")
                    return@BotonPlano
                }
                bajando = true
                estado = NeoText.get("cube.import.busy")
                LimitedBridge.importarCubo(enlace) { nombre, fallo ->
                    bajando = false
                    if (nombre != null) {
                        enlace = ""
                        estado = NeoText.get("cube.import.done", nombre)
                        onCambio(nombre)
                    } else {
                        estado = fallo ?: NeoText.get("cube.import.network")
                    }
                }
            }
        }
        Text(
            estado,
            color = Neo.TextoSuave,
            style = TextStyle(fontSize = 11.sp),
            modifier = Modifier.padding(horizontal = 20.dp),
        )
        LazyVerticalGrid(
            columns = GridCells.Adaptive(300.dp),
            modifier = Modifier.weight(1f).fillMaxWidth().padding(horizontal = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(vertical = 10.dp),
        ) {
            items(visibles, key = { it.nombre }) { c ->
                val puesto = c.nombre == elegido
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (puesto) Neo.Acento.copy(alpha = 0.2f) else Neo.Panel.copy(alpha = 0.5f))
                        .border(
                            if (puesto) 2.dp else 1.dp,
                            if (puesto) Neo.Acento else Neo.Borde,
                            RoundedCornerShape(8.dp),
                        )
                        .clickable { onElegir(c.nombre) }
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            c.nombre,
                            color = Neo.Texto,
                            style = TextStyle(fontSize = 13.sp),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            NeoText.get("draftNew.cubeSize", c.cartas) +
                                (if (c.importado) "  -  " + NeoText.get("cube.tag") else ""),
                            color = Neo.TextoSuave,
                            style = TextStyle(fontSize = 10.sp),
                        )
                    }
                    if (c.importado) {
                        Spacer(Modifier.width(8.dp))
                        // Dos toques: volver a tenerlo pide internet.
                        val seguro = quitando == c.nombre
                        BotonPlano(NeoText.get(if (seguro) "cube.delete.sure" else "cube.delete")) {
                            if (!seguro) {
                                quitando = c.nombre
                            } else {
                                quitando = null
                                LimitedBridge.quitarCubo(c.nombre) { onCambio(null) }
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * LA MESA DEL CUBO (decision 826; Discord, 29-11-2026): cuantos jugadores, si es
 * de Commander y si se juega sin tierras basicas gratis ("desert cube").  Lo que
 * cabe y lo que avisa lo dice el jar (`CubeOptions`), como en el escritorio.
 *
 * Los numeros saltan de fila si no caben: en vertical son siete.
 */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
internal fun OpcionesDeCubo(
    cubo: LimitedBridge.Cubo,
    jugadores: Int,
    onJugadores: (Int) -> Unit,
    commander: Boolean,
    onCommander: (Boolean) -> Unit,
    sinBasicas: Boolean,
    onSinBasicas: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier.padding(start = 20.dp, end = 20.dp, top = 8.dp),
    ) {
        androidx.compose.foundation.layout.FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                NeoText.get("draftNew.players"),
                color = Neo.TextoSuave,
                style = TextStyle(fontSize = 12.sp),
                modifier = Modifier.padding(end = 4.dp),
            )
            for (n in forge.neo.draft.CubeOptions.MIN_PLAYERS..cubo.maximo) {
                Chip(n.toString(), n == jugadores) { onJugadores(n) }
            }
        }
        CasillaDeCubo(NeoText.get("draftNew.cubeCommander"), commander, onCambio = onCommander)
        CasillaDeCubo(NeoText.get("draftNew.noBasics"), sinBasicas, onCambio = onSinBasicas)
        val aviso = when {
            sinBasicas && cubo.tierras < forge.neo.draft.CubeOptions.FEW_LANDS ->
                NeoText.get("draftNew.noBasics.few", cubo.tierras)
            cubo.maximo < forge.neo.draft.CubeOptions.MAX_PLAYERS ->
                NeoText.get("draftNew.players.max", cubo.maximo)
            else -> ""
        }
        if (aviso.isNotEmpty()) {
            Text(aviso, color = Neo.Aviso, style = TextStyle(fontSize = 11.sp))
        }
    }
}

@Composable
internal fun CasillaDeCubo(texto: String, puesta: Boolean, habilitada: Boolean = true, onCambio: (Boolean) -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.clickable(enabled = habilitada) { onCambio(!puesta) },
    ) {
        androidx.compose.material3.Checkbox(checked = puesta, onCheckedChange = onCambio, enabled = habilitada)
        Text(texto, color = Neo.Texto, style = TextStyle(fontSize = 13.sp))
    }
}
