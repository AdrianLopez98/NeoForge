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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import forge.neo.NeoText
import forge.neo.android.engine.NeoThreads
import forge.neo.quest.NeoQuestPrefs

/**
 * LAS PREFERENCIAS DE LA QUEST, las de Forge (decision 297).  Lo que hay y por
 * que, en `NeoQuestPrefs` del escritorio (por el jar): las QPref que aqui hacen
 * algo, con sus rotulos de Forge y su validacion.  Mismos textos que el
 * escritorio (`NeoText`, `questPrefs.*`).
 *
 * Cada fila dice su valor de fabrica; al escribir sale "Guardar" (un numero a
 * medio teclear no se valida letra a letra), y la cambiada trae su ↺.  "Volver a
 * como venian" pregunta, con Cancelar marcado: no se deshace.
 */
@Composable
fun QuestPrefsScreen(onVolver: () -> Unit) {
    // Se relee entero despues de cada cambio: son sesenta filas de un mapa en
    // memoria, y asi no hay estado nuestro que se desfase del de Forge.
    var vuelta by remember { mutableIntStateOf(0) }
    val grupos = remember(vuelta) { NeoQuestPrefs.groups() }
    val cambiadas = remember(vuelta) { NeoQuestPrefs.changedCount() }
    val dificultad = remember { NeoQuestPrefs.currentDifficulty() }
    var preguntando by remember { mutableStateOf(false) }
    val releer: () -> Unit = { vuelta++ }

    Box(Modifier.fillMaxSize().background(Neo.Mesa)) {
        Column(Modifier.fillMaxSize()) {
            CabeceraDeModo(
                titulo = NeoText.get("questPrefs.title"),
                onVolver = onVolver,
            ) {
                Text(
                    if (cambiadas == 0) NeoText.get("questPrefs.allDefault")
                    else NeoText.get("questPrefs.changed", cambiadas),
                    color = Neo.TextoSuave,
                    style = TextStyle(fontSize = 12.sp),
                )
                if (cambiadas > 0) {
                    Spacer(Modifier.width(10.dp))
                    BotonPlano(NeoText.get("questPrefs.resetAll")) { preguntando = true }
                }
            }

            LazyColumn(
                Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                // La explicacion, entera y arriba: en el subtitulo de la
                // cabecera salia cortada, y es lo que dice que valen para todas
                // las Quests (principio 5).
                item {
                    Text(
                        NeoText.get("questPrefs.subtitle"),
                        color = Neo.TextoSuave,
                        style = TextStyle(fontSize = 12.sp),
                    )
                }
                grupos.forEachIndexed { g, grupo ->
                    // Los cuatro de dificultad son los ultimos.
                    val nivel = g - (grupos.size - 4)
                    item {
                        Panel {
                            Text(
                                grupo.title + if (nivel >= 0 && nivel == dificultad)
                                    "   ·   " + NeoText.get("questPrefs.yours") else "",
                                style = MaterialTheme.typography.titleSmall,
                                color = Neo.Texto,
                            )
                            Spacer(Modifier.height(8.dp))
                            grupo.items.forEach { FilaDePreferencia(it, vuelta, releer) }
                        }
                    }
                }
            }
        }

        if (preguntando) {
            Confirmacion(
                titulo = NeoText.get("questPrefs.resetAsk.title"),
                detalle = NeoText.get("questPrefs.resetAsk.body", cambiadas),
                aceptar = NeoText.get("questPrefs.resetAll"),
                onAceptar = {
                    preguntando = false
                    NeoThreads.onEngine {
                        NeoQuestPrefs.resetAll()
                        NeoThreads.runLater { releer() }
                    }
                },
                onCancelar = { preguntando = false },
            )
        }
    }
}

@Composable
private fun FilaDePreferencia(item: NeoQuestPrefs.Item, vuelta: Int, releer: () -> Unit) {
    val actual = remember(vuelta) { item.value }
    var texto by remember(vuelta) { mutableStateOf(actual) }
    var error by remember(vuelta) { mutableStateOf<String?>(null) }
    val deFabrica = remember(vuelta) { item.isDefault }
    val interruptor = item.kind == NeoQuestPrefs.Kind.SWITCH
    val fabrica = if (interruptor) {
        NeoText.get(if (item.default.trim() == "1") "common.yes" else "common.no")
    } else item.default

    Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    item.label,
                    color = if (deFabrica) Neo.Texto else Neo.Aviso,
                    style = TextStyle(fontSize = 13.sp, fontWeight = if (deFabrica) FontWeight.Normal else FontWeight.SemiBold),
                )
                Text(
                    NeoText.get("questPrefs.default", fabrica),
                    color = Neo.TextoSuave,
                    style = TextStyle(fontSize = 10.sp),
                )
            }
            Spacer(Modifier.width(8.dp))
            if (interruptor) {
                Opciones(
                    listOf(NeoText.get("common.yes"), NeoText.get("common.no")),
                    if (item.isOn) 0 else 1,
                ) { i ->
                    NeoThreads.onEngine {
                        NeoQuestPrefs.setOn(item, i == 0)
                        NeoThreads.runLater { releer() }
                    }
                }
            } else {
                CampoDeTexto(
                    texto,
                    Modifier.width(92.dp),
                    numerico = true,
                ) { texto = it; error = null }
                if (texto.trim() != actual.trim()) {
                    Spacer(Modifier.width(6.dp))
                    BotonPlano(tr("Guardar")) {
                        val escrito = texto
                        NeoThreads.onEngine {
                            val porQue = NeoQuestPrefs.set(item, escrito)
                            NeoThreads.runLater {
                                if (porQue == null) releer() else error = porQue
                            }
                        }
                    }
                }
            }
            if (!deFabrica) {
                Spacer(Modifier.width(6.dp))
                BotonPlano("↺") {
                    NeoThreads.onEngine {
                        NeoQuestPrefs.reset(item)
                        NeoThreads.runLater { releer() }
                    }
                }
            }
        }
        error?.let {
            Text(it, color = Neo.Peligro, style = TextStyle(fontSize = 11.sp))
        }
        if (item.tip.isNotBlank()) {
            Text(item.tip, color = Neo.TextoSuave, style = TextStyle(fontSize = 10.sp))
        }
    }
}
