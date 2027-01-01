package forge.neo.android.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import forge.neo.android.engine.LimitedBridge

/**
 * SOBRES DE VARIAS EXPANSIONES, y los bloques de Forge (decision 179).
 *
 * Pedido en itch.io el 29-09-2026: *"select multiple sets to draft from instead
 * of just one, and assign how many packs of each set ... in Neo I cannot find
 * blocks"*.  Lo comparten el draft y el sellado, como la rejilla de
 * expansiones: la pregunta es la misma y conviene que se conteste igual.  El
 * escritorio hace lo mismo con `PackMixView`; la mezcla la monta en los dos el
 * mismo `forge.neo.draft.PackMix` del jar.
 *
 * La mezcla aqui es una lista de (codigo, sobres) en el orden en que se abren.
 */
enum class ModoDeSobres { UNA, MEZCLA, BLOQUE, JUMPSTART, CUBO }

internal fun totalDe(mezcla: List<Pair<String, Int>>): Int = mezcla.sumOf { it.second }

/** Un sobre mas de esa expansion, si todavia cabe. */
internal fun anyadirSobre(mezcla: List<Pair<String, Int>>, codigo: String, objetivo: Int): List<Pair<String, Int>> {
    if (totalDe(mezcla) >= objetivo) return mezcla
    val i = mezcla.indexOfFirst { it.first == codigo }
    return if (i < 0) mezcla + (codigo to 1)
    else mezcla.mapIndexed { j, p -> if (j == i) p.first to p.second + 1 else p }
}

/** Un sobre menos; con cero, la expansion sale. */
internal fun quitarSobre(mezcla: List<Pair<String, Int>>, codigo: String): List<Pair<String, Int>> =
    mezcla.mapNotNull { p ->
        when {
            p.first != codigo -> p
            p.second <= 1 -> null
            else -> p.first to p.second - 1
        }
    }

/** "FRF + 2×KTK" */
internal fun etiquetaDe(mezcla: List<Pair<String, Int>>): String =
    mezcla.joinToString(" + ") { if (it.second == 1) it.first else "${it.second}\u00d7${it.first}" }

/** La mezcla como fila de fichas: codigo, ×N, − y +; al final la suma y Vaciar. */
@Composable
internal fun BarraDeMezcla(
    mezcla: List<Pair<String, Int>>,
    objetivo: Int,
    onCambio: (List<Pair<String, Int>>) -> Unit,
) {
    val total = totalDe(mezcla)
    Row(
        Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (mezcla.isEmpty()) {
            Text(
                tr("Toca una expansi\u00f3n para a\u00f1adirle un sobre; con \u2212 y + ajustas cu\u00e1ntos de cada una."),
                color = Neo.TextoSuave,
                style = TextStyle(fontSize = 12.sp),
            )
            Spacer(Modifier.width(12.dp))
        }
        mezcla.forEach { (codigo, n) ->
            Row(
                Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(Neo.Panel.copy(alpha = 0.7f))
                    .border(1.dp, Neo.Acento.copy(alpha = 0.6f), RoundedCornerShape(6.dp))
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(codigo, color = Neo.Acento,
                    style = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace))
                Spacer(Modifier.width(6.dp))
                Text("\u00d7" + n, color = Neo.Texto, style = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.SemiBold))
                Spacer(Modifier.width(8.dp))
                BotonPlano("\u2212") { onCambio(quitarSobre(mezcla, codigo)) }
                Spacer(Modifier.width(4.dp))
                BotonPlano("+", habilitado = total < objetivo) { onCambio(anyadirSobre(mezcla, codigo, objetivo)) }
            }
            Spacer(Modifier.width(8.dp))
        }
        Text(
            tr("{0} de {1} sobres", total, objetivo),
            color = if (total == objetivo) Neo.Valido else Neo.Peligro,
            style = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.SemiBold),
        )
        if (mezcla.isNotEmpty()) {
            Spacer(Modifier.width(10.dp))
            BotonPlano(tr("Vaciar")) { onCambio(emptyList()) }
        }
        // AL AZAR (decision 389): solo eliges cuantos sobres.
        Spacer(Modifier.width(10.dp))
        BotonPlano(forge.neo.NeoText.get("mix.random")) {
            val r = LimitedBridge.mezclaAlAzar(objetivo)
            if (r.isNotEmpty()) onCambio(r)
        }
    }
}

/** Los bloques de Forge: tocar uno rellena la mezcla. */
@Composable
internal fun RejillaDeBloques(
    bloques: List<LimitedBridge.Bloque>,
    busqueda: String,
    onElegir: (LimitedBridge.Bloque) -> Unit,
    modifier: Modifier = Modifier,
) {
    val visibles = if (busqueda.isBlank()) bloques
    else bloques.filter { it.nombre.contains(busqueda, true) || it.codigos.contains(busqueda, true) }
    Column(modifier) {
        Text(
            tr("Elige un bloque: rellena la mezcla con sus expansiones, y luego puedes retocarla."),
            color = Neo.TextoSuave,
            style = TextStyle(fontSize = 12.sp),
            modifier = Modifier.padding(horizontal = 20.dp),
        )
        LazyVerticalGrid(
            columns = GridCells.Adaptive(240.dp),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(vertical = 14.dp),
        ) {
            items(visibles, key = { it.nombre }) { b ->
                Column(
                    Modifier
                        .fillMaxWidth()
                        .background(Neo.Panel.copy(alpha = 0.5f), RoundedCornerShape(8.dp))
                        .border(1.dp, Neo.Borde, RoundedCornerShape(8.dp))
                        .clickable { onElegir(b) }
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                ) {
                    Text(b.nombre, color = Neo.Texto, style = TextStyle(fontSize = 13.sp),
                        maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(b.codigos, color = Neo.TextoSuave,
                        style = TextStyle(fontSize = 10.sp, fontFamily = FontFamily.Monospace))
                }
            }
        }
    }
}
