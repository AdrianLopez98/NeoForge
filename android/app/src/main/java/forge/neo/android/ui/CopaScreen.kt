package forge.neo.android.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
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
import forge.neo.android.engine.QuestCupMatch
import forge.neo.quest.NeoQuestCup

/**
 * EL TORNEO DE LA QUEST.  Ver DECISIONES 476.
 *
 * Lo mismo que el escritorio (`QuestCupScreen`), con sus textos del jar
 * (`cup.*`): antes de pagar, lo que es, cuanto cuesta y que se gana con tu
 * nivel de ahora; luego el cuadro, tu partida y, si lo ganas, la carta a
 * elegir.  Entrar y retirarse preguntan.
 */
@Composable
fun CopaScreen(
    datos: QuestCupMatch.Datos?,
    onEntrar: () -> Unit,
    onJugar: () -> Unit,
    onRetirarse: () -> Unit,
    onCerrar: () -> Unit,
    onElegir: (Int) -> Unit,
    onVolver: () -> Unit,
    /** Mirar otra mesa de la ronda entre IAs (decision 553). */
    onMirar: (Int) -> Unit = {},
) {
    var preguntaEntrar by remember { mutableStateOf(false) }
    var preguntaRetirarse by remember { mutableStateOf(false) }

    Box(Modifier.fillMaxSize().background(Neo.Mesa)) {
        ParticleField(Modifier.fillMaxSize(), cuantas = 24, intensidad = 0.7f)
        if (datos == null || !datos.disponible) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(NeoText.get("cup.preparing"), color = Neo.TextoSuave, style = MaterialTheme.typography.bodyLarge)
            }
            return@Box
        }
        val etapa = datos.etapa
        Column(Modifier.fillMaxSize()) {
            CabeceraDeModo(
                titulo = NeoText.get(if (datos.commander) "cup.title.commander" else "cup.title.standard"),
                subtitulo = NeoText.get("cup.subtitle"),
                onVolver = onVolver,
            ) {
                Pastilla(tr("Créditos"), "" + datos.creditos)
                Spacer(Modifier.width(10.dp))
                when (etapa) {
                    NeoQuestCup.Stage.OFFER -> BotonGrande(
                        NeoText.get("cup.enter", datos.entrada),
                        habilitado = datos.llega && datos.problemaMazo == null && datos.mazo != null,
                        onPulsar = { preguntaEntrar = true },
                    )
                    NeoQuestCup.Stage.PLAYING -> {
                        BotonPlano(NeoText.get("cup.withdraw")) { preguntaRetirarse = true }
                        Spacer(Modifier.width(8.dp))
                        BotonGrande(
                            if (datos.esFinal) NeoText.get("cup.playFinal")
                            else NeoText.get("cup.play", datos.ronda + 1),
                            habilitado = datos.problemaMazo == null,
                            onPulsar = onJugar,
                        )
                    }
                    else -> if (datos.aElegir.isEmpty()) BotonGrande(NeoText.get("cup.close"), onPulsar = onCerrar)
                }
            }

            Column(
                Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                if (datos.cerradaAMedias) {
                    Text(NeoText.get("cup.interrupted"), color = Neo.Peligro, style = MaterialTheme.typography.bodyMedium)
                }
                when (etapa) {
                    NeoQuestCup.Stage.CHAMPION -> Titular(NeoText.get("cup.wonTitle"))
                    NeoQuestCup.Stage.RUNNER_UP -> Titular(NeoText.get("cup.runnerUp", datos.entrada))
                    NeoQuestCup.Stage.ELIMINATED -> Titular(NeoText.get("cup.eliminated"))
                    else -> Text(
                        NeoText.get(if (datos.commander) "cup.how.commander" else "cup.how.standard", datos.nivelRivales),
                        color = Neo.TextoSuave, style = MaterialTheme.typography.bodyMedium,
                    )
                }
                // Mirar es opcional: lo que no mires, al azar como siempre.
                if (etapa == NeoQuestCup.Stage.PLAYING && datos.hayMirables) {
                    Text(NeoText.get("cup.watchHint"), color = Neo.TextoSuave, style = MaterialTheme.typography.bodyMedium)
                }

                // La carta del premio, a elegir: mientras no se elige, no se cierra.
                if (datos.aElegir.isNotEmpty()) {
                    Text(NeoText.get("cup.pickTitle"), color = Neo.Texto, style = MaterialTheme.typography.titleMedium)
                    Text(NeoText.get("cup.pickBody"), color = Neo.TextoSuave, style = MaterialTheme.typography.bodyMedium)
                    RejillaDeCartas(
                        cartas = datos.aElegir,
                        modifier = Modifier.fillMaxWidth().height(300.dp),
                        ancho = 150.dp,
                        onTocar = onElegir,
                    )
                }

                if (etapa == NeoQuestCup.Stage.OFFER) {
                    FilaQueSalta {
                        CasillaCopa(NeoText.get("cup.levelHead"), datos.nivel, NeoText.get("cup.levelNote"))
                        CasillaCopa(NeoText.get("cup.feeHead"), NeoText.get("colosseum.credits", datos.entrada),
                            NeoText.get("cup.feeNote"))
                        CasillaCopa(NeoText.get("cup.prizeHead"), datos.premio, "")
                        CasillaCopa(
                            NeoText.get("colosseum.walletHead"), NeoText.get("colosseum.credits", datos.creditos),
                            if (datos.llega) "" else NeoText.get("colosseum.short", datos.entrada - datos.creditos),
                        )
                    }
                } else {
                    Cuadro(datos, onMirar)
                }

                if (etapa == NeoQuestCup.Stage.OFFER || etapa == NeoQuestCup.Stage.PLAYING) {
                    Panel(Modifier.fillMaxWidth()) {
                        Text(NeoText.get("colosseum.yourDeck"), color = Neo.Texto, style = MaterialTheme.typography.titleSmall)
                        Spacer(Modifier.height(6.dp))
                        Text(
                            datos.mazo ?: NeoText.get("colosseum.noDeck"),
                            color = if (datos.mazo == null) Neo.Aviso else Neo.Texto,
                            style = MaterialTheme.typography.bodyLarge,
                        )
                        datos.problemaMazo?.let {
                            Spacer(Modifier.height(4.dp))
                            Text(NeoText.get("colosseum.deckProblem", it), color = Neo.Peligro, style = TextStyle(fontSize = 11.sp))
                        }
                    }
                }
            }
        }

        if (preguntaEntrar) {
            Confirmacion(
                titulo = NeoText.get("cup.confirmTitle"),
                detalle = NeoText.get("cup.confirmBody", datos.entrada, datos.creditos - datos.entrada, datos.premio),
                aceptar = NeoText.get("cup.confirmYes"),
                onAceptar = { preguntaEntrar = false; onEntrar() },
                onCancelar = { preguntaEntrar = false },
            )
        }
        if (preguntaRetirarse) {
            Confirmacion(
                titulo = NeoText.get("cup.withdrawTitle"),
                detalle = NeoText.get("cup.withdrawBody"),
                aceptar = NeoText.get("cup.withdrawYes"),
                onAceptar = { preguntaRetirarse = false; onRetirarse() },
                onCancelar = { preguntaRetirarse = false },
            )
        }
    }
}

@Composable
private fun Titular(texto: String) {
    Text(texto, color = Neo.Texto, style = TextStyle(fontSize = 18.sp, fontWeight = FontWeight.Bold))
}

/** El cuadro: una columna por ronda, las mesas con quien gano en verde y tu en negrita. */
@Composable
private fun Cuadro(datos: QuestCupMatch.Datos, onMirar: (Int) -> Unit) {
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        datos.rondas.forEachIndexed { r, mesas ->
            Column(verticalArrangement = Arrangement.spacedBy(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    if (r == datos.rondas.lastIndex) NeoText.get("cup.final") else NeoText.get("cup.round", r + 1),
                    color = Neo.TextoSuave, style = TextStyle(fontSize = 11.sp, fontWeight = FontWeight.Bold),
                )
                if (mesas.isEmpty()) {
                    MesaCopa(QuestCupMatch.Mesa(List(if (datos.commander) 4 else 2) { "…" }, -1, false), onMirar)
                } else if (mesas.size > 4) {
                    // 64 jugadores (decision 553): las 16 mesas de la primera
                    // ronda en filas de cuatro; cada fila va a una mesa de la
                    // segunda.  En columna era una tira interminable.
                    mesas.chunked(4).forEach { fila ->
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            fila.forEach { MesaCopa(it, onMirar) }
                        }
                    }
                } else {
                    mesas.forEach { MesaCopa(it, onMirar) }
                }
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(NeoText.get("cup.champion"), color = Neo.TextoSuave, style = TextStyle(fontSize = 11.sp, fontWeight = FontWeight.Bold))
            Spacer(Modifier.height(6.dp))
            Text(datos.campeon ?: "?", color = Neo.Texto, style = TextStyle(fontSize = 15.sp, fontWeight = FontWeight.Bold))
        }
    }
}

@Composable
private fun MesaCopa(mesa: QuestCupMatch.Mesa, onMirar: (Int) -> Unit) {
    Column(
        Modifier.width(190.dp)
            .border(1.dp, if (mesa.mia) Neo.Acento else Neo.Borde, RoundedCornerShape(8.dp))
            .background(Neo.Panel, RoundedCornerShape(8.dp))
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        mesa.nombres.forEachIndexed { i, n ->
            val yo = n == NeoText.get("cup.you")
            Text(
                n,
                color = when {
                    mesa.ganador < 0 -> Neo.Texto
                    i == mesa.ganador -> Neo.Valido
                    else -> Neo.TextoSuave
                },
                style = TextStyle(fontSize = 12.sp, fontWeight = if (yo) FontWeight.Bold else FontWeight.Normal),
                maxLines = 1,
            )
        }
        if (mesa.mirable) {
            Spacer(Modifier.height(4.dp))
            BotonPlano(NeoText.get("cup.watch")) { onMirar(mesa.indice) }
        }
    }
}

/** Una casilla de precio o premio, como la del Coliseo. */
@Composable
private fun CasillaCopa(cabeza: String, valor: String, nota: String) {
    Panel(Modifier.widthIn(min = 180.dp, max = 300.dp)) {
        Text(cabeza, color = Neo.TextoSuave, style = TextStyle(fontSize = 10.sp, fontWeight = FontWeight.Bold))
        Spacer(Modifier.height(4.dp))
        Text(valor, color = Neo.Texto, style = TextStyle(fontSize = 15.sp, fontWeight = FontWeight.SemiBold))
        if (nota.isNotBlank()) {
            Spacer(Modifier.height(4.dp))
            Text(nota, color = Neo.TextoSuave, style = TextStyle(fontSize = 11.sp))
        }
    }
}
