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
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import forge.neo.android.engine.ComandantePuente
import forge.neo.match.NeoFormat

/**
 * CON QUE COMANDANTE JUEGA ESTE MAZO, solo en la proxima partida (decision 184).
 *
 * Lo trajo Forge el 29-09-2026 (#12052); el escritorio lo tiene igual
 * (`CommanderPickDialog`).  Dos pasos, como en Forge: el comandante, y si ese
 * admite pareja, con quien (o "Sin pareja", si puede ir solo).  Tocar elige;
 * mantener pulsado amplia la carta para leerla, como en el resto del juego.
 * Atras vuelve del paso 2 al 1, y del 1 cierra.
 */
@Composable
fun ComandanteDialog(
    clave: String,
    nombreMazo: String,
    formato: NeoFormat,
    onElegido: () -> Unit,
    onCerrar: () -> Unit,
) {
    val corta = LocalPantallaCorta.current
    var opciones by remember { mutableStateOf<List<ComandantePuente.Opcion>?>(null) }
    // El paso 2: que opcion se eligio y sus parejas.
    var enPareja by remember { mutableStateOf<ComandantePuente.Opcion?>(null) }
    var parejas by remember { mutableStateOf<ComandantePuente.Parejas?>(null) }

    LaunchedEffect(clave) { ComandantePuente.opciones(clave, formato) { opciones = it } }

    BackHandler(enabled = true) {
        if (enPareja != null) {
            enPareja = null
            parejas = null
        } else {
            onCerrar()
        }
    }

    fun elegir(o: ComandantePuente.Opcion) {
        if (o.cartas.size != 1) {
            ComandantePuente.elegir(o.indice, null, formato, onElegido)
            return
        }
        ComandantePuente.parejas(o.indice, formato) { p ->
            if (p.parejas.isEmpty()) {
                ComandantePuente.elegir(o.indice, null, formato, onElegido)
            } else {
                enPareja = o
                parejas = p
            }
        }
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(Neo.Mesa.copy(alpha = 0.9f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onCerrar,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier
                .padding(if (corta) 12.dp else 24.dp)
                .fillMaxWidth(if (corta) 0.94f else 0.8f)
                .clip(RoundedCornerShape(14.dp))
                .background(Neo.Panel)
                .border(1.dp, Neo.Acento.copy(alpha = 0.5f), RoundedCornerShape(14.dp))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {},
                )
                .padding(if (corta) 14.dp else 20.dp),
        ) {
            val paso2 = enPareja
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        if (paso2 == null) tr("Comandante de {0}", nombreMazo)
                        else tr("Pareja para {0}", paso2.cartas.first().nombre),
                        color = Neo.Texto,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                    )
                    Text(
                        tr("Solo para la próxima partida: el mazo no cambia."),
                        color = Neo.TextoSuave,
                        style = TextStyle(fontSize = 11.sp),
                    )
                }
                Spacer(Modifier.width(12.dp))
                BotonPlano(tr("Volver")) {
                    if (paso2 != null) {
                        enPareja = null
                        parejas = null
                    } else {
                        onCerrar()
                    }
                }
            }
            Spacer(Modifier.height(12.dp))

            val lista = opciones
            val p = parejas
            when {
                lista == null -> Text(
                    tr("Buscando quién puede llevar el mazo…"),
                    color = Neo.TextoSuave,
                    modifier = Modifier.padding(vertical = 30.dp),
                )
                paso2 != null && p != null -> LazyVerticalGrid(
                    columns = GridCells.Adaptive(if (corta) 104.dp else 130.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (p.sinPareja) {
                        item {
                            SinPareja(elegida = p.actual == -1) {
                                ComandantePuente.elegir(paso2.indice, -1, formato, onElegido)
                            }
                        }
                    }
                    items(p.parejas.size) { i ->
                        val carta = p.parejas[i]
                        CartaTocable(
                            carta,
                            Modifier.fillMaxWidth(),
                            rotulo = carta.nombre,
                            resaltada = p.actual == i,
                            colorResalte = Neo.Acento,
                            serie = p.parejas,
                            enSerie = i,
                        ) { ComandantePuente.elegir(paso2.indice, i, formato, onElegido) }
                    }
                }
                else -> LazyVerticalGrid(
                    columns = GridCells.Adaptive(if (corta) 104.dp else 130.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(lista, key = { it.indice }) { o ->
                        OpcionDeComandante(o) { elegir(o) }
                    }
                }
            }
        }
    }
}

/** Una opcion: la carta (o la pareja de siempre, una al lado de otra) y su etiqueta. */
@Composable
private fun OpcionDeComandante(o: ComandantePuente.Opcion, onTocar: () -> Unit) {
    val etiqueta = when {
        o.porDefecto -> tr("por defecto")
        o.sugerido -> tr("sugerido")
        else -> ""
    }
    val nombre = o.cartas.joinToString(" + ") { it.nombre }
    if (o.cartas.size == 1) {
        // La etiqueta va aparte: el `detalle` de CartaTocable es de letra fija
        // (edicion y numero de coleccion) y "por defecto" ahi parecia un codigo.
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            CartaTocable(
                o.cartas[0],
                Modifier.fillMaxWidth(),
                rotulo = nombre,
                resaltada = o.actual,
                colorResalte = Neo.Acento,
                onTocar = onTocar,
            )
            if (etiqueta.isNotEmpty()) {
                Text(
                    etiqueta,
                    color = if (o.sugerido) Neo.Aviso else Neo.TextoSuave,
                    style = TextStyle(fontSize = 11.sp),
                )
            }
        }
        return
    }
    Column(
        Modifier
            .clip(RoundedCornerShape(10.dp))
            .then(if (o.actual) Modifier.border(2.dp, Neo.Acento, RoundedCornerShape(10.dp)) else Modifier)
            .clickable(onClick = onTocar)
            .padding(4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            for (c in o.cartas) {
                CartaTocable(c, Modifier.weight(1f), onTocar = onTocar)
            }
        }
        Text(nombre, color = Neo.Texto, style = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.SemiBold),
            textAlign = TextAlign.Center, maxLines = 2)
        if (etiqueta.isNotEmpty()) Text(etiqueta, color = Neo.TextoSuave, style = TextStyle(fontSize = 10.sp))
    }
}

@Composable
private fun SinPareja(elegida: Boolean, onTocar: () -> Unit) {
    Box(
        Modifier
            .fillMaxWidth()
            .aspectRatio(0.72f)
            .clip(RoundedCornerShape(10.dp))
            .background(Neo.Mesa)
            .border(if (elegida) 2.dp else 1.dp, if (elegida) Neo.Acento else Neo.Borde, RoundedCornerShape(10.dp))
            .clickable(onClick = onTocar),
        contentAlignment = Alignment.Center,
    ) {
        Text(tr("Sin pareja"), color = Neo.TextoSuave, style = TextStyle(fontSize = 14.sp))
    }
}
