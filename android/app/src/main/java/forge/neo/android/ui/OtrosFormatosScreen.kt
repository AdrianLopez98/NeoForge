package forge.neo.android.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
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
import forge.neo.match.NeoFormat

/**
 * "OTROS FORMATOS": Modern, Pioneer, Pauper, Vintage, PreDH, Momir...
 *
 * El mismo Construido de siempre (o el mismo Commander, en PreDH) con un pozo
 * de cartas mas estrecho.  Portado del `OtherFormatsScreen` del escritorio,
 * con su decision incluida: **no son quince casillas nuevas del menu**.  Una
 * casilla es una PREGUNTA distinta, no una opcion distinta, y todos estos
 * contestan la misma que ya hace "Estandar" - elige un mazo y juega -, asi que
 * van agrupados detras de una sola.
 *
 * Elegir uno lleva a la MISMA pantalla de mazos de siempre: el pozo vive en
 * `NeoFormat.poolFormat()` y de ahi para abajo no hace falta tocar nada.
 *
 * ⚠️ Los que se montan el mazo solos (Momir Basic, MoJhoSto) **no pasan por la
 * pantalla de mazos**: no hay nada que elegir.  Se separan aqui, en su propia
 * seccion, para que se vea antes de tocarlos que funcionan distinto.
 */
@Composable
fun OtrosFormatosScreen(
    onFormato: (NeoFormat) -> Unit,
    onVolver: () -> Unit,
) {
    Box(Modifier.fillMaxSize().background(Neo.Mesa)) {
        ParticleField(Modifier.fillMaxSize(), cuantas = 18, intensidad = 0.6f)

        Column(Modifier.fillMaxSize()) {
            CabeceraDeModo(
                titulo = tr("Otros formatos"),
                subtitulo = tr("El construido de siempre, con otro pozo de cartas. Tus mazos son los mismos."),
                onVolver = onVolver,
                rotuloVolver = tr("< Men\u00fa"),
            )

            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 220.dp),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.weight(1f),
            ) {
                seccion(tr("Sancionados"), SANCIONADOS, onFormato)
                seccion(tr("Casuales"), CASUALES, onFormato)
                seccion(tr("Se montan el mazo solos"), INSTANTANEOS, onFormato)
            }
        }
    }
}

/** Los ocho sancionados de `res/formats/Sanctioned/`. */
private val SANCIONADOS = listOf(
    NeoFormat.STANDARD, NeoFormat.PIONEER, NeoFormat.HISTORIC, NeoFormat.MODERN,
    NeoFormat.EXTENDED, NeoFormat.LEGACY, NeoFormat.VINTAGE, NeoFormat.PAUPER,
)

/**
 * Los casuales que valen la pena hoy.
 *
 * Commander, Brawl y Oathbreaker tienen su propia casilla y no se duplican
 * aqui.
 */
private val CASUALES = listOf(
    NeoFormat.TINY_LEADERS, NeoFormat.PREMODERN, NeoFormat.OLD_SCHOOL, NeoFormat.PREDH,
    // Duel Commander, el de Forge (#12090; decision 772).
    NeoFormat.DUEL_COMMANDER,
)

/** Los que se montan el mazo solos: tocar y jugar. */
private val INSTANTANEOS = listOf(NeoFormat.MOMIR, NeoFormat.MOJHOSTO)

private fun androidx.compose.foundation.lazy.grid.LazyGridScope.seccion(
    titulo: String,
    formatos: List<NeoFormat>,
    onFormato: (NeoFormat) -> Unit,
) {
    item(span = { GridItemSpan(maxLineSpan) }) {
        Text(
            titulo.uppercase(),
            color = Neo.TextoSuave,
            style = TextStyle(
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace,
            ),
            modifier = Modifier.padding(top = 10.dp, bottom = 2.dp),
        )
    }
    items(formatos.size) { i -> TarjetaDeFormato(formatos[i], onFormato) }
}

@Composable
private fun TarjetaDeFormato(formato: NeoFormat, onFormato: (NeoFormat) -> Unit) {
    // El nombre y la descripcion salen del MOTOR, o sea traducidos a los diez
    // idiomas: escribirlos aqui seria una segunda tabla que se queda atras.
    val nombre = runCatching { formato.label }.getOrDefault(formato.name)
    val descripcion = runCatching { formato.description }.getOrDefault("")
    Column(
        Modifier
            // ALTO FIJO, no `heightIn`: en una rejilla, dos baldosas de la
            // misma fila con descripciones de distinto largo salen de alturas
            // distintas y la fila se ve escalonada - como si una estuviera mal.
            // Son alternativas de lo mismo, asi que miden lo mismo.
            .height(118.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(Neo.Panel)
            .border(1.dp, Neo.Borde, RoundedCornerShape(12.dp))
            .clickable { onFormato(formato) }
            .padding(14.dp),
    ) {
        Text(
            nombre,
            style = MaterialTheme.typography.titleMedium,
            color = Neo.Texto,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            descripcion,
            style = MaterialTheme.typography.bodyMedium,
            color = Neo.TextoSuave,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
            if (runCatching { formato.isAutoGenerated }.getOrDefault(false)) {
                // Momir Basic y MoJhoSto no pasan por la pantalla de mazos, y
                // con ella se iba el panel de rivales: siempre 1 contra 1
                // (Discord, 10-11-2026: "more bots to add to MoJhoSto"). Lo
                // lee abrirFormato con ajusteRivales.paraFormato.
                SelectorDeRivales(formato, Modifier.align(Alignment.CenterStart))
            }
            Text(
                if (runCatching { formato.isAutoGenerated }.getOrDefault(false)) {
                    tr("JUGAR YA")
                } else {
                    tr("ELEGIR MAZO")
                },
                color = Neo.Valido,
                style = TextStyle(
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace,
                ),
            )
        }
    }
}

/** RIVALES 1 · 2 · 3 dentro de la tarjeta; tocarlo NO empieza la partida. */
@Composable
private fun SelectorDeRivales(formato: NeoFormat, modifier: Modifier = Modifier) {
    var cuantos by androidx.compose.runtime.remember {
        androidx.compose.runtime.mutableStateOf(
            runCatching { forge.neo.NeoSettings.opponents(formato) }.getOrDefault(1).coerceIn(1, 3),
        )
    }
    androidx.compose.foundation.layout.Row(
        modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            tr("RIVALES"),
            color = Neo.TextoSuave,
            style = TextStyle(fontSize = 10.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace),
        )
        Spacer(Modifier.width(2.dp))
        for (n in 1..3) {
            val elegido = n == cuantos
            Box(
                Modifier
                    .size(30.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(if (elegido) Neo.Acento else Neo.Mesa)
                    .border(1.dp, Neo.Borde, RoundedCornerShape(6.dp))
                    .clickable {
                        cuantos = n
                        runCatching {
                            forge.neo.NeoSettings.setOpponents(formato, n)
                            forge.neo.NeoSettings.save()
                        }
                    },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    n.toString(),
                    color = if (elegido) Neo.Mesa else Neo.Texto,
                    style = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.Bold),
                )
            }
        }
    }
}
