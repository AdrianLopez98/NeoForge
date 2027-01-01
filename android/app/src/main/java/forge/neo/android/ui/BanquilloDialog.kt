package forge.neo.android.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * EL BANQUILLO ENTRE PARTIDAS (decision 610), con el boceto del jugador
 * (Discord, 02-11-2026):
 *
 *  - el MAZO y el BANQUILLO a la vez, cada uno en su zona, con las copias
 *    juntas y "xN" encima: sesenta cartas son unas veinticinco casillas;
 *  - TOCAR una carta la pasa a la otra zona, de una en una.  Mantenerla
 *    pulsada la amplia, como en todo el juego (el boceto pedia arrastrar con
 *    pulsacion larga, pero aqui la pulsacion larga es leer la carta);
 *  - filtros por tipo (tocar enciende y apaga; mantener pulsado deja SOLO ese,
 *    y en el unico encendido los apaga todos, como en Forge) y un buscador por
 *    nombre, tipo o texto;
 *  - la cuenta, en verde si el mazo vale y en rojo si no, Cancelar (deja el
 *    mazo como estaba) y Aceptar.
 *
 * Lo que NO hay, a proposito: "Todas" y "Quitar".  Con el dialogo generico eran
 * la forma de perder de un toque lo que habias tardado en buscar.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun BanquilloDialog(p: Pregunta.Banquillo, onResponder: (Respuesta) -> Unit) {
    // Cuantas de cada grupo van en el mazo.  Atado a la pregunta.
    val enMazo = remember(p) { mutableStateListOf<Int>().apply { addAll(p.grupos.map { it.enMazo }) } }
    var filtros by remember(p) { mutableIntStateOf(0) }
    var busqueda by remember(p) { mutableStateOf("") }

    val total = p.grupos.sumOf { it.indices.size }
    val mazo = enMazo.sum()
    val vale = mazo in p.minimo..p.maximo
    val plegada = plegar(busqueda.trim())
    val visibles = p.grupos.indices.filter { i ->
        val g = p.grupos[i]
        (filtros == 0 || g.tipos and filtros != 0) && (plegada.isEmpty() || g.busqueda.contains(plegada))
    }

    BoxWithConstraints(Modifier.fillMaxWidth().fillMaxHeight()) {
        val vertical = maxWidth < 600.dp
        Column(Modifier.fillMaxSize()) {
            Text(
                tr("Toca una carta para pasarla al otro lado; mantén pulsada para ampliarla."),
                color = Neo.TextoSuave, style = TextStyle(fontSize = 12.sp),
            )
            Spacer(Modifier.height(6.dp))

            val zonaMazo: @Composable (Modifier) -> Unit = { m ->
                Zona(tr("Mazo"), vertical, mazo, visibles.filter { enMazo[it] > 0 }, p, { enMazo[it] }, m) { i ->
                    enMazo[i] = enMazo[i] - 1
                }
            }
            val zonaBanquillo: @Composable (Modifier) -> Unit = { m ->
                Zona(tr("Banquillo"), vertical, total - mazo,
                    visibles.filter { enMazo[it] < p.grupos[it].indices.size }, p,
                    { p.grupos[it].indices.size - enMazo[it] }, m) { i ->
                    enMazo[i] = enMazo[i] + 1
                }
            }
            if (vertical) {
                Column(Modifier.weight(1f)) {
                    zonaMazo(Modifier.weight(0.62f).fillMaxWidth())
                    Spacer(Modifier.height(6.dp))
                    zonaBanquillo(Modifier.weight(0.38f).fillMaxWidth())
                }
            } else {
                Row(Modifier.weight(1f)) {
                    zonaMazo(Modifier.weight(0.7f).fillMaxHeight())
                    Spacer(Modifier.width(8.dp))
                    zonaBanquillo(Modifier.weight(0.3f).fillMaxHeight())
                }
            }

            Spacer(Modifier.height(8.dp))
            // Buscador y filtros, y debajo (o al lado, si cabe) la cuenta y los botones.
            val buscador: @Composable (Modifier) -> Unit = { m ->
                Box(
                    m.clip(RoundedCornerShape(8.dp)).background(Neo.Panel)
                        .border(1.dp, Neo.Borde, RoundedCornerShape(8.dp))
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    BasicTextField(
                        value = busqueda, onValueChange = { busqueda = it }, singleLine = true,
                        textStyle = TextStyle(color = Neo.Texto, fontSize = 13.sp),
                        cursorBrush = SolidColor(Neo.Acento), modifier = Modifier.fillMaxWidth(),
                    )
                    if (busqueda.isEmpty()) {
                        Text(tr("Buscar por nombre, tipo o texto"), color = Neo.TextoSuave,
                            style = TextStyle(fontSize = 13.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
            val chips: @Composable (Modifier) -> Unit = { m ->
                Row(m.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    for (t in TipoDeBanquillo.values()) {
                        if (p.grupos.none { it.tipos and t.bit != 0 }) continue
                        val on = filtros and t.bit != 0
                        Box(
                            Modifier.clip(RoundedCornerShape(50))
                                .background(if (on) Neo.Acento else Neo.Panel)
                                .border(1.dp, if (on) Neo.Acento else Neo.Borde, RoundedCornerShape(50))
                                .combinedClickable(
                                    onClick = { filtros = filtros xor t.bit },
                                    // Solo este; y si ya era el unico, ninguno (como Forge).
                                    onLongClick = { filtros = if (filtros == t.bit) 0 else t.bit },
                                )
                                .padding(horizontal = 12.dp, vertical = 7.dp),
                        ) {
                            Text(forge.neo.NeoText.get(t.clave), color = if (on) Neo.Mesa else Neo.Texto,
                                style = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.SemiBold), maxLines = 1)
                        }
                    }
                }
            }
            val pie: @Composable () -> Unit = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(horizontalAlignment = Alignment.End) {
                        Text("$mazo/$total", color = if (vale) Neo.Valido else Neo.Peligro,
                            style = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.Bold))
                        Text(
                            if (p.minimo == p.maximo) "(${p.minimo})" else "(${p.minimo}–${p.maximo})",
                            color = Neo.TextoSuave, style = TextStyle(fontSize = 10.sp),
                        )
                        // POR QUE "Aceptar" ESTA APAGADO (decision 621, Discord: *"I would
                        // show the reason beside the counter"*).  El rojo avisa; esto dice
                        // que mover y hacia donde.
                        if (!vale) {
                            Text(
                                if (mazo < p.minimo) tr("Pasa {0} al mazo", p.minimo - mazo)
                                else tr("Pasa {0} al banquillo", mazo - p.maximo),
                                color = Neo.Peligro, style = TextStyle(fontSize = 11.sp),
                            )
                        }
                    }
                    Spacer(Modifier.width(10.dp))
                    BotonPlano(tr("Cancelar")) { onResponder(Respuesta.Cancelada) }
                    Spacer(Modifier.width(8.dp))
                    BotonGrande(tr("Aceptar"), habilitado = vale) {
                        val fuera = ArrayList<Int>(mazo)
                        p.grupos.forEachIndexed { i, g -> fuera.addAll(g.indices.take(enMazo[i])) }
                        onResponder(Respuesta.Elegidas(fuera))
                    }
                }
            }
            if (vertical) {
                buscador(Modifier.fillMaxWidth())
                Spacer(Modifier.height(6.dp))
                chips(Modifier.fillMaxWidth())
                Spacer(Modifier.height(8.dp))
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) { pie() }
            } else {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    buscador(Modifier.width(220.dp))
                    Spacer(Modifier.width(8.dp))
                    chips(Modifier.weight(1f))
                    Spacer(Modifier.width(10.dp))
                    pie()
                }
            }
        }
    }
}

/** Una zona (mazo o banquillo): su titulo con cuantas lleva y la rejilla. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Zona(
    titulo: String,
    /** En vertical, cartas mas estrechas: cuantas mas por fila, menos desplazarse. */
    estrecha: Boolean,
    cuantas: Int,
    grupos: List<Int>,
    p: Pregunta.Banquillo,
    copias: (Int) -> Int,
    modifier: Modifier,
    onTocar: (Int) -> Unit,
) {
    Column(
        modifier.clip(RoundedCornerShape(10.dp)).background(Neo.Mesa.copy(alpha = 0.55f))
            .border(1.dp, Neo.Borde, RoundedCornerShape(10.dp)).padding(6.dp),
    ) {
        Text("$titulo ($cuantas)", color = Neo.Texto,
            style = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.SemiBold))
        Spacer(Modifier.height(4.dp))
        LazyVerticalGrid(
            columns = GridCells.Adaptive(if (estrecha) 58.dp else 64.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            contentPadding = PaddingValues(bottom = 4.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            items(grupos, key = { it }) { i ->
                val g = p.grupos[i]
                Box(
                    Modifier.fillMaxWidth().combinedClickable(
                        onClick = { onTocar(i) },
                        onLongClick = { Zoom.mostrar(g.carta) },
                    ),
                ) {
                    CardFace(g.carta ?: CardBrief(nombre = g.nombre), Modifier.fillMaxWidth())
                    val n = copias(i)
                    if (n > 1) {
                        Box(
                            Modifier.align(Alignment.TopEnd).padding(3.dp)
                                .clip(RoundedCornerShape(6.dp)).background(Neo.Mesa.copy(alpha = 0.85f))
                                .padding(horizontal = 5.dp, vertical = 1.dp),
                        ) {
                            Text("×$n", color = Neo.Aviso,
                                style = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.Bold))
                        }
                    }
                }
            }
        }
    }
}

/** Minusculas y sin tildes, igual que se pliega el texto de cada grupo. */
private fun plegar(s: String): String =
    java.text.Normalizer.normalize(s.lowercase(), java.text.Normalizer.Form.NFD)
        .replace(Regex("\\p{M}"), "").replace("æ", "ae")
