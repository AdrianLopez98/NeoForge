package forge.neo.android.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import forge.neo.android.engine.LogrosBridge
import forge.neo.android.engine.LogrosBridge.Grado

/**
 * LOS LOGROS (27-09-2026).  La pantalla del PC (`AchievementsScreen`) con la
 * misma fuente de datos: una pestanya por modo y por tema, cuantos llevas, un
 * buscador, y cada logro con su grado en el color de rareza de Magic - que es
 * la escala que usa el propio motor.
 *
 * Lo no conseguido se ve, apagado: saber que existe y que pide es lo que hace
 * que un logro sea un objetivo.  Los de carta ensenyan la carta, y tocarla la
 * amplia; la pulsacion larga tambien.
 */
@Composable
fun LogrosScreen(onVolver: () -> Unit) {
    var grupos by remember { mutableStateOf<List<LogrosBridge.Grupo>?>(null) }
    var pestanya by remember { mutableIntStateOf(0) }
    var filtro by remember { mutableStateOf("") }
    val corta = LocalPantallaCorta.current

    LaunchedEffect(Unit) { LogrosBridge.cargar { grupos = it } }

    Column(Modifier.fillMaxSize().background(Neo.Mesa).windowInsetsPadding(WindowInsets.safeDrawing)) {
        val g = grupos
        val ganados = g?.sumOf { it.ganados } ?: 0
        val total = g?.sumOf { it.logros.size } ?: 0
        CabeceraDeModo(
            titulo = tr("Logros"),
            subtitulo = if (g == null) tr("Leyendo...") else tr("{0} de {1} conseguidos", ganados, total),
            onVolver = onVolver,
            compacta = corta,
        ) {
            CampoDeTexto(filtro, Modifier.width(if (corta) 170.dp else 240.dp), marcador = tr("Buscar")) { filtro = it }
        }

        if (g == null) return@Column
        if (g.isEmpty()) {
            Vacio(tr("No se han podido leer los logros."))
            return@Column
        }

        // Las pestanyas: modos y temas.  En fila que se desplaza, que diez no
        // caben en un movil.
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            g.forEachIndexed { i, grupo ->
                Chip(grupo.nombre + "  " + grupo.ganados + "/" + grupo.logros.size, i == pestanya) { pestanya = i }
            }
        }
        Spacer(Modifier.height(8.dp))

        val grupo = g[pestanya.coerceIn(0, g.lastIndex)]
        val f = filtro.trim().lowercase()
        val visibles = grupo.logros.filter {
            f.isEmpty() || it.nombre.lowercase().contains(f) || it.descripcion.lowercase().contains(f)
        }
        if (visibles.isEmpty()) {
            Vacio(tr("Ningún logro encaja con «{0}».", filtro))
            return@Column
        }
        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 300.dp),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.weight(1f),
        ) {
            items(visibles) { FichaDeLogro(it) }
        }
    }
}

/** El color de rareza de Magic, que es la escala del motor. */
private fun colorDeGrado(g: Grado): Color = when (g) {
    Grado.COMUN -> Color(0xFFC9CED6)
    Grado.INFRECUENTE -> Color(0xFFB0C4DE)
    Grado.RARO -> Color(0xFFD4AF37)
    Grado.MITICO -> Color(0xFFE0602A)
    Grado.ESPECIAL -> Color(0xFFB57EDC)
    Grado.NINGUNO -> Neo.TextoSuave
}

@Composable
private fun FichaDeLogro(l: LogrosBridge.Logro) {
    val ganado = l.grado != Grado.NINGUNO
    val color = colorDeGrado(l.grado)
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(if (ganado) Mana.mezcla(color, 0.10f) else Neo.Panel)
            .border(1.dp, if (ganado) color.copy(alpha = 0.55f) else Neo.Borde, RoundedCornerShape(10.dp))
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        l.carta?.let { carta ->
            Box(Modifier.width(54.dp).alpha(if (ganado) 1f else 0.55f)) {
                CartaTocable(carta, onTocar = { Zoom.mostrar(carta) })
            }
            Spacer(Modifier.width(10.dp))
        }
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    l.nombre,
                    color = if (ganado) Neo.Texto else Neo.TextoSuave,
                    style = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.SemiBold),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (ganado && l.rotuloGrado.isNotBlank()) {
                    Spacer(Modifier.width(8.dp))
                    Text(
                        l.rotuloGrado.uppercase(),
                        color = Neo.Mesa,
                        style = TextStyle(fontSize = 9.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.6.sp),
                        modifier = Modifier
                            .clip(RoundedCornerShape(4.dp))
                            .background(color)
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                }
            }
            if (l.descripcion.isNotBlank()) {
                Spacer(Modifier.height(2.dp))
                Text(
                    l.descripcion,
                    color = Neo.TextoSuave,
                    style = TextStyle(fontSize = 12.sp, lineHeight = 16.sp),
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (l.progreso.isNotBlank()) {
                Spacer(Modifier.height(2.dp))
                Text(
                    l.progreso,
                    color = if (ganado) color else Neo.Acento,
                    style = TextStyle(fontSize = 11.sp, fontWeight = FontWeight.Medium),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
