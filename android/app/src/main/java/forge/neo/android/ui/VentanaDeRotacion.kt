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
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import forge.neo.NeoText
import forge.neo.android.engine.RotacionBridge

/**
 * Que expansiones se retiran (decision 930), en la Liga y en la Quest.  El boton azul es el que no quita nada:
 * retirar en la Liga dura una temporada, y el dedo viene de "Empezar la siguiente temporada".
 *
 * [onCerrar] es volver sin decidir; [onSeguir], quedarse con todas.
 */
@Composable
internal fun VentanaDeRotacion(
    v: RotacionBridge.Vista,
    onRetirar: (Set<String>) -> Unit,
    onSeguir: () -> Unit,
    onDevolver: (String) -> Unit = {},
    onCerrar: () -> Unit = onSeguir,
) {
    BackHandler(onBack = onCerrar)
    var marcadas by remember(v) { mutableStateOf(v.marcadas) }
    var dicho by remember(v) { mutableStateOf(false to "") }
    LaunchedEffect(v, marcadas) {
        val estas = marcadas
        RotacionBridge.mirar(v, estas) { if (marcadas == estas) dicho = it }
    }
    Box(
        Modifier.fillMaxSize().background(Neo.Mesa.copy(alpha = 0.88f))
            .clickable(remember { MutableInteractionSource() }, null, onClick = onCerrar),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier.fillMaxWidth(0.94f).widthIn(max = 720.dp).fillMaxHeight(0.94f)
                .clickable(remember { MutableInteractionSource() }, null, onClick = {}),
            verticalArrangement = Arrangement.Center,
        ) {
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Neo.Panel)
                    .border(1.dp, Neo.Acento.copy(alpha = 0.5f), RoundedCornerShape(12.dp)).padding(16.dp),
            ) {
                Text(NeoText.get("rotation.title"), color = Neo.Texto, style = TextStyle(fontSize = 17.sp, fontWeight = FontWeight.Bold))
                Spacer(Modifier.height(6.dp))
                // El texto baja con la lista: apaisado, en un movil, los dos fijos no dejan sitio a las expansiones.
                Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
                    Text(v.texto, color = Neo.TextoSuave, style = TextStyle(fontSize = 13.sp, lineHeight = 18.sp))
                    Spacer(Modifier.height(10.dp))
                    EnDosColumnas(v.opciones) { o ->
                        Casilla(o, o.codigo in marcadas) {
                            marcadas = if (o.codigo in marcadas) marcadas - o.codigo else marcadas + o.codigo
                        }
                    }
                    if (v.retiradas.isNotEmpty()) {
                        Spacer(Modifier.height(8.dp))
                        Text(NeoText.get("rotation.retired"), color = Neo.Aviso, style = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.Bold))
                        Spacer(Modifier.height(6.dp))
                        EnDosColumnas(v.retiradas) { o ->
                            Row(Modifier.fillMaxWidth().fondo(false).padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(o.nombre, Modifier.weight(1f), color = Neo.TextoSuave, style = TextStyle(fontSize = 13.sp))
                                Spacer(Modifier.width(8.dp))
                                BotonPlano(NeoText.get("rotation.restore")) { onDevolver(o.codigo) }
                            }
                        }
                    }
                }
                Text(dicho.second, Modifier.heightIn(min = 34.dp).padding(top = 8.dp),
                    color = if (dicho.first || marcadas.isEmpty()) Neo.TextoSuave else Neo.Peligro, style = TextStyle(fontSize = 12.sp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End), verticalAlignment = Alignment.CenterVertically) {
                    BotonPlano(NeoText.get("rotation.go", marcadas.size), habilitado = dicho.first) { onRetirar(marcadas) }
                    BotonGrande(NeoText.get("rotation.keep")) { onSeguir() }
                }
            }
        }
    }
}

/** De pie, una debajo de otra; apaisado, de dos en dos. */
@Composable
private fun <T> EnDosColumnas(cosas: List<T>, una: @Composable (T) -> Unit) {
    val porFila = if (LocalPantallaEstrecha.current) 1 else 2
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        for (fila in cosas.chunked(porFila)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (x in fila) Box(Modifier.weight(1f)) { una(x) }
                if (fila.size < porFila) Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun Casilla(o: RotacionBridge.Opcion, marcada: Boolean, onTocar: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().fondo(marcada).clickable(onClick = onTocar).padding(horizontal = 12.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.width(20.dp).height(20.dp).clip(RoundedCornerShape(4.dp))
                .background(if (marcada) Neo.Acento else Neo.Mesa).border(1.dp, if (marcada) Neo.Acento else Neo.TextoSuave, RoundedCornerShape(4.dp)),
            contentAlignment = Alignment.Center,
        ) {
            if (marcada) Text("✓", color = Neo.Mesa, style = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.Bold))
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(o.nombre, color = Neo.Texto, style = TextStyle(fontSize = 13.sp))
            Text(NeoText.get("rotation.owned", o.tienes), color = Neo.TextoSuave, style = TextStyle(fontSize = 11.sp))
        }
    }
}

private fun Modifier.fondo(marcada: Boolean) = clip(RoundedCornerShape(8.dp)).background(Neo.Mesa.copy(alpha = 0.5f))
    .border(1.dp, if (marcada) Neo.Acento else Neo.Borde, RoundedCornerShape(8.dp))
