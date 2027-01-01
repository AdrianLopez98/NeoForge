package forge.neo.android.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import forge.neo.NeoText
import forge.neo.android.engine.QuestBridge
import forge.neo.quest.NeoQuestTrophies

/**
 * LA VITRINA DE LA QUEST (decision 509, Discord: *"a list of challenges won and
 * other trophies (championship, tournaments)"*).  Como el escritorio
 * (`QuestTrophyCase`): los datos salen de `NeoQuestTrophies`, del jar, y los
 * trofeos son los de la vitrina de logros de Forge.  Los podios que aun no
 * tienes salen apagados: una vitrina con huecos dice que hay algo que ganar.
 * Tocar un desafio dice lo que pedia.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun DialogoDeVitrina(v: QuestBridge.Vitrina, onCerrar: () -> Unit) {
    var abierto by remember { mutableStateOf<String?>(null) }
    BackHandler(onBack = onCerrar)
    Box(
        Modifier
            .fillMaxSize()
            .background(Neo.Mesa.copy(alpha = .72f))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onCerrar),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier
                .padding(16.dp)
                .widthIn(max = 760.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(Neo.Panel)
                .border(1.dp, Neo.Borde, RoundedCornerShape(16.dp))
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = {})
                .verticalScroll(rememberScrollState())
                .padding(18.dp),
        ) {
            Text(NeoText.get("trophies.title"), color = Neo.Texto, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            Text(
                NeoText.get("trophies.sub", v.racha, v.victorias, v.derrotas),
                color = Neo.TextoSuave, fontSize = 12.sp,
            )

            Balda(NeoText.get("trophies.challenges", v.desafios.size)) {
                if (v.desafios.isEmpty()) {
                    Text(NeoText.get("trophies.noChallenges"), color = Neo.TextoSuave, fontSize = 12.sp)
                } else {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        v.desafios.forEach { d ->
                            Trofeo(v.trofeos[NeoQuestTrophies.Cup.CHALLENGE], d.title(), null,
                                Modifier.clickable { abierto = if (abierto == d.id()) null else d.id() })
                        }
                    }
                    v.desafios.firstOrNull { it.id() == abierto }?.let { d ->
                        if (d.description().isNotBlank()) {
                            Spacer(Modifier.height(8.dp))
                            Text(d.description(), color = Neo.TextoSuave, fontSize = 11.sp)
                        }
                    }
                }
            }

            Balda(NeoText.get("trophies.championships")) {
                val copas = listOf(NeoQuestTrophies.Cup.GOLD, NeoQuestTrophies.Cup.SILVER,
                    NeoQuestTrophies.Cup.BRONZE, NeoQuestTrophies.Cup.FOURTH)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    copas.forEachIndexed { i, c ->
                        Trofeo(v.trofeos[c], NeoText.get("trophies.place" + (i + 1)), v.podios.getOrElse(i) { 0 })
                    }
                }
            }

            // El torneo y el Coliseo, con su podio como los campeonatos (decision
            // 583, Discord: el 3.º del Coliseo no contaba).  Del 5.º para abajo, nada.
            for ((titulo, podio) in listOf(
                NeoText.get("trophies.cupShelf") to v.podiosTorneo,
                NeoText.get("trophies.colosseumShelf") to v.podiosColiseo,
            )) {
                Balda(titulo, NeoText.get("trophies.sincePlaces")) {
                    val copas = listOf(NeoQuestTrophies.Cup.GOLD, NeoQuestTrophies.Cup.SILVER,
                        NeoQuestTrophies.Cup.BRONZE, NeoQuestTrophies.Cup.FOURTH)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        copas.forEachIndexed { i, c ->
                            Trofeo(v.trofeos[c], NeoText.get("trophies.place" + (i + 1)), podio.getOrElse(i) { 0 })
                        }
                    }
                }
            }

            if (v.mejoras.isNotEmpty()) {
                Balda(NeoText.get("bazaar.upgrades")) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        v.mejoras.forEach { m ->
                            Column(Modifier.width(88.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                m.icono?.let {
                                    Image(it.asImageBitmap(), contentDescription = m.nombre, modifier = Modifier.width(44.dp).height(44.dp))
                                }
                                Text(m.nombre, color = Neo.Texto, fontSize = 11.sp, textAlign = TextAlign.Center)
                                if (m.maximo > 1) {
                                    Text(NeoText.get("bazaar.upgradeLevel", m.nivel, m.maximo), color = Neo.TextoSuave,
                                        fontSize = 10.sp, textAlign = TextAlign.Center)
                                }
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(14.dp))
            Row(Modifier.fillMaxWidth()) {
                Spacer(Modifier.weight(1f))
                BotonPlano(NeoText.get("common.back"), onPulsar = onCerrar)
            }
        }
    }
}

@Composable
private fun Balda(titulo: String, nota: String? = null, contenido: @Composable () -> Unit) {
    Spacer(Modifier.height(12.dp))
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(Neo.Mesa.copy(alpha = .6f))
            .border(1.dp, Neo.Borde, RoundedCornerShape(10.dp))
            .padding(12.dp),
    ) {
        Text(titulo, color = Neo.TextoSuave, fontSize = 11.sp, fontWeight = FontWeight.Bold)
        nota?.let { Text(it, color = Neo.TextoSuave, fontSize = 11.sp) }
        Spacer(Modifier.height(8.dp))
        contenido()
    }
}

/** Un trofeo con su placa; con [cuantas], "×N" debajo, y apagado a cero. */
@Composable
private fun Trofeo(dibujo: android.graphics.Bitmap?, placa: String, cuantas: Int?, modifier: Modifier = Modifier) {
    Column(
        modifier.width(92.dp).alpha(if (cuantas == 0) .35f else 1f),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        dibujo?.let { Image(it.asImageBitmap(), contentDescription = placa, modifier = Modifier.height(72.dp)) }
        Spacer(Modifier.height(4.dp))
        Text(
            placa,
            color = Neo.Texto,
            fontSize = 10.sp,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .clip(RoundedCornerShape(4.dp))
                .background(Color(0xFF0B0E12))
                .border(1.dp, Color(0xFF6B5A35), RoundedCornerShape(4.dp))
                .padding(horizontal = 6.dp, vertical = 3.dp),
        )
        cuantas?.let { Text("×$it", color = Neo.Texto, fontSize = 15.sp, fontWeight = FontWeight.Bold) }
    }
}
