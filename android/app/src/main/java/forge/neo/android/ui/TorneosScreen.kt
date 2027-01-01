package forge.neo.android.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import forge.neo.NeoText
import forge.neo.android.engine.QuestDraftsBridge
import forge.neo.quest.NeoQuestDrafts

/**
 * LOS TORNEOS DE DRAFT DE LA QUEST.  Ver DECISIONES 351.
 *
 * Lo mismo que el escritorio (`QuestTournamentScreen`), con sus textos
 * (`questDraft.*` del jar): los que se ofrecen, el paso del mazo (el boton
 * grande es "Montar el mazo" mientras no valga), el cuadro de tres rondas con
 * todos los nombres, y el premio.  Abandonar y retirarse preguntan: no se
 * deshacen (principio 6).
 */
@Composable
fun TorneosScreen(
    torneo: QuestDraftsBridge.Torneo?,
    ocupado: Boolean,
    onEntrar: (Int) -> Unit,
    onUsarFicha: (Int) -> Unit,
    onMontar: () -> Unit,
    onEmpezar: () -> Unit,
    onJugar: () -> Unit,
    onCobrar: () -> Unit,
    onVolver: () -> Unit,
) {
    var entrarEn by remember { mutableStateOf<QuestDraftsBridge.Ofrecido?>(null) }
    var preguntaSalir by remember { mutableStateOf<String?>(null) }
    var eligiendoFormato by remember { mutableStateOf(false) }

    Box(Modifier.fillMaxSize().background(Neo.Mesa)) {
        ParticleField(Modifier.fillMaxSize(), cuantas = 20, intensidad = 0.6f)
        if (torneo == null) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(tr("Cargando..."), color = Neo.TextoSuave, style = MaterialTheme.typography.bodyLarge)
            }
            return@Box
        }
        val etapa = torneo.etapa

        Column(Modifier.fillMaxSize()) {
            CabeceraDeModo(
                titulo = if (etapa == NeoQuestDrafts.Stage.NONE) NeoText.get("questDraft.title") else torneo.titulo,
                subtitulo = if (etapa == NeoQuestDrafts.Stage.NONE) {
                    NeoText.get("questDraft.subtitle", torneo.creditos)
                } else torneo.sobres,
                onVolver = onVolver,
            ) {
                when (etapa) {
                    NeoQuestDrafts.Stage.NONE -> Pastilla(tr("Créditos"), "" + torneo.creditos)
                    NeoQuestDrafts.Stage.DECK -> {
                        BotonPlano(NeoText.get("questDraft.leave"), habilitado = !ocupado) { preguntaSalir = "leave" }
                        Spacer(Modifier.width(8.dp))
                        if (torneo.problemaMazo == null) {
                            BotonPlano(NeoText.get("questDraft.editDeck"), habilitado = !ocupado, onPulsar = onMontar)
                            Spacer(Modifier.width(8.dp))
                            BotonGrande(NeoText.get("questDraft.start"), habilitado = !ocupado, onPulsar = onEmpezar)
                        } else {
                            // Lo que toca hacer va en el boton grande: con el mazo
                            // sin montar es montarlo, no un "Empezar" apagado.
                            BotonGrande(NeoText.get("questDraft.buildDeck"), habilitado = !ocupado, onPulsar = onMontar)
                        }
                    }
                    NeoQuestDrafts.Stage.PLAYING -> {
                        BotonPlano(NeoText.get("questDraft.withdraw"), habilitado = !ocupado) { preguntaSalir = "withdraw" }
                        Spacer(Modifier.width(8.dp))
                        BotonPlano(NeoText.get("questDraft.editDeck"), habilitado = !ocupado, onPulsar = onMontar)
                        Spacer(Modifier.width(8.dp))
                        BotonGrande(
                            torneo.siguienteRival?.let { NeoText.get("questDraft.playAgainst", it) }
                                ?: NeoText.get("questDraft.play"),
                            habilitado = !ocupado && torneo.siguienteRival != null && torneo.problemaMazo == null,
                            onPulsar = onJugar,
                        )
                    }
                    NeoQuestDrafts.Stage.FINISHED -> BotonGrande(
                        NeoText.get("questDraft.collect"),
                        habilitado = !ocupado,
                        onPulsar = onCobrar,
                    )
                }
            }

            Column(
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                when (etapa) {
                    NeoQuestDrafts.Stage.NONE -> Ofrecidos(torneo, ocupado, { entrarEn = it }, { eligiendoFormato = true })
                    NeoQuestDrafts.Stage.DECK -> PasoDelMazo(torneo)
                    else -> {
                        Text(estado(torneo), color = Neo.Texto, style = MaterialTheme.typography.titleMedium)
                        Cuadro(torneo)
                    }
                }
            }
        }

        entrarEn?.let { o ->
            Confirmacion(
                titulo = NeoText.get("questDraft.enterTitle", o.titulo),
                detalle = NeoText.get("questDraft.enterBody", o.entrada, torneo.creditos),
                aceptar = NeoText.get("questDraft.enterYes"),
                onAceptar = {
                    entrarEn = null
                    onEntrar(o.indice)
                },
                onCancelar = { entrarEn = null },
            )
        }
        preguntaSalir?.let { cual ->
            Confirmacion(
                titulo = NeoText.get("questDraft.${cual}Title"),
                detalle = if (cual == "withdraw") {
                    NeoText.get("questDraft.withdrawBody", QuestDraftsBridge.palabraDePuesto(torneo.puesto))
                } else NeoText.get("questDraft.leaveBody"),
                aceptar = NeoText.get("questDraft.${cual}Yes"),
                onAceptar = {
                    preguntaSalir = null
                    onCobrar()
                },
                onCancelar = { preguntaSalir = null },
            )
        }
        if (eligiendoFormato) {
            ElegirFormato(
                formatos = torneo.formatos,
                onElegir = {
                    eligiendoFormato = false
                    onUsarFicha(it)
                },
                onCancelar = { eligiendoFormato = false },
            )
        }
    }
}

/** Los torneos que se ofrecen, la ficha si la hay y como funciona. */
@Composable
private fun Ofrecidos(
    torneo: QuestDraftsBridge.Torneo,
    ocupado: Boolean,
    onEntrar: (QuestDraftsBridge.Ofrecido) -> Unit,
    onFicha: () -> Unit,
) {
    if (torneo.fichas > 0 && torneo.formatos.isNotEmpty()) {
        Panel(Modifier.fillMaxWidth()) {
            Text(NeoText.get("questDraft.tokens", torneo.fichas), color = Neo.Texto, style = MaterialTheme.typography.bodyMedium)
            Spacer(Modifier.height(8.dp))
            BotonPlano(NeoText.get("questDraft.useToken"), habilitado = !ocupado, onPulsar = onFicha)
        }
    }
    Text(NeoText.get("questDraft.open"), color = Neo.Texto, style = MaterialTheme.typography.titleSmall)
    if (torneo.ofrecidos.isEmpty()) {
        Text(NeoText.get("questDraft.none", torneo.victoriasPorTorneo), color = Neo.TextoSuave, style = MaterialTheme.typography.bodyMedium)
    } else {
        FilaQueSalta {
            for (o in torneo.ofrecidos) {
                Panel(Modifier.widthIn(min = 220.dp, max = 320.dp)) {
                    Text(o.titulo, color = Neo.Texto, style = TextStyle(fontSize = 15.sp, fontWeight = FontWeight.SemiBold))
                    Spacer(Modifier.height(4.dp))
                    Text(o.sobres, color = Neo.TextoSuave, style = TextStyle(fontSize = 11.sp))
                    Spacer(Modifier.height(10.dp))
                    BotonPlano(NeoText.get("questDraft.enter", o.entrada), habilitado = o.llega && !ocupado) { onEntrar(o) }
                    if (!o.llega) {
                        Spacer(Modifier.height(4.dp))
                        Text(
                            NeoText.get("questDraft.cantAfford", o.entrada - torneo.creditos),
                            color = Neo.Aviso,
                            style = TextStyle(fontSize = 11.sp),
                        )
                    }
                }
            }
        }
    }
    Text(NeoText.get("questDraft.how", torneo.victoriasPorTorneo), color = Neo.TextoSuave, style = MaterialTheme.typography.bodyMedium)
}

/** Draft terminado: el mazo por montar y lo que has drafteado. */
@Composable
private fun PasoDelMazo(torneo: QuestDraftsBridge.Torneo) {
    Text(NeoText.get("questDraft.deckStep", torneo.cartasEnPool), color = Neo.Texto, style = MaterialTheme.typography.bodyLarge)
    Text(
        if (torneo.problemaMazo == null) NeoText.get("quest.deckReady", torneo.cartasEnMazo)
        else NeoText.get("questDraft.deckProblem", torneo.cartasEnMazo, torneo.problemaMazo),
        color = if (torneo.problemaMazo == null) Neo.Valido else Neo.Aviso,
        style = MaterialTheme.typography.bodyMedium,
    )
    if (torneo.pool.isNotEmpty()) {
        Text(NeoText.get("questDraft.poolCaption"), color = Neo.Texto, style = MaterialTheme.typography.titleSmall)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            itemsIndexed(torneo.pool) { i, carta ->
                CartaTocable(carta = carta, modifier = Modifier.width(110.dp), serie = torneo.pool, enSerie = i)
            }
        }
    }
}

/** La linea de estado: la ronda que toca, o como has quedado. */
private fun estado(torneo: QuestDraftsBridge.Torneo): String = when {
    torneo.siguienteRival != null -> NeoText.get("questDraft.next", torneo.ronda, torneo.siguienteRival)
    torneo.puesto == 1 -> NeoText.get("questDraft.champion")
    else -> NeoText.get("questDraft.placed", QuestDraftsBridge.palabraDePuesto(torneo.puesto))
}

/**
 * EL CUADRO, entero desde la primera ronda: los ocho nombres, quien gano cada
 * partida (las de las IA se simulan) y donde estas tu.  Es lo que convierte
 * "juega la siguiente" en un torneo.  Se desplaza en horizontal en un movil.
 */
@Composable
private fun Cuadro(torneo: QuestDraftsBridge.Torneo) {
    Row(
        Modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(18.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        for (ronda in 1..3) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    NeoText.get("questDraft.round$ronda"),
                    color = Neo.TextoSuave,
                    style = TextStyle(fontSize = 10.sp, fontWeight = FontWeight.Bold),
                )
                for (p in torneo.cuadro.filter { it.ronda == ronda }) {
                    Column(
                        Modifier
                            .width(190.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(Neo.Panel)
                            .border(1.dp, if (p.conmigo) Neo.Aviso else Neo.Borde, RoundedCornerShape(8.dp))
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                    ) {
                        Asiento(p.nombreA, p.ganoA?.let { it }, p.yoA)
                        Asiento(p.nombreB, p.ganoA?.let { !it }, p.yoB)
                    }
                }
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                NeoText.get("questDraft.championHead"),
                color = Neo.TextoSuave,
                style = TextStyle(fontSize = 10.sp, fontWeight = FontWeight.Bold),
            )
            Spacer(Modifier.height(6.dp))
            Text(torneo.campeon ?: "?", color = Neo.Texto, style = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.SemiBold))
        }
    }
}

/** Un nombre del cuadro: verde quien gano, apagado quien perdio, tu subrayado. */
@Composable
private fun Asiento(nombre: String, gano: Boolean?, yo: Boolean) {
    Text(
        nombre,
        color = when (gano) {
            true -> Neo.Valido
            false -> Neo.TextoSuave
            null -> Neo.Texto
        },
        style = TextStyle(
            fontSize = 13.sp,
            fontWeight = if (yo || gano == true) FontWeight.Bold else FontWeight.Normal,
            textDecoration = if (yo) TextDecoration.Underline else TextDecoration.None,
        ),
        maxLines = 1,
    )
}

/** De que formato quieres el torneo de la ficha. */
@Composable
private fun ElegirFormato(formatos: List<String>, onElegir: (Int) -> Unit, onCancelar: () -> Unit) {
    Box(
        Modifier
            .fillMaxSize()
            .background(Neo.Mesa.copy(alpha = 0.88f))
            .clickable(onClick = onCancelar),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier
                .fillMaxWidth(0.92f)
                .widthIn(max = 640.dp)
                .heightIn(max = 520.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(Neo.Panel)
                .clickable(onClick = {})
                .padding(20.dp),
        ) {
            Text(NeoText.get("questDraft.tokenTitle"), style = MaterialTheme.typography.titleMedium, color = Neo.Texto)
            Spacer(Modifier.height(12.dp))
            Box(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
                FilaQueSalta {
                    formatos.forEachIndexed { i, f -> BotonPlano(f) { onElegir(i) } }
                }
            }
            Spacer(Modifier.height(12.dp))
            BotonGrande(NeoText.get("common.cancel"), onPulsar = onCancelar)
        }
    }
}

/**
 * ELIGE UNA RARA (1º y 2º): las de las expansiones del torneo, una carta cada
 * una.  Tocar la elige; mantener pulsada la amplia para leerla.  Sin salir sin
 * elegir: ya se ha cobrado y la rara es parte del premio.
 */
@Composable
fun ElegirRaraScreen(raras: List<CardBrief>, onElegir: (Int) -> Unit) {
    Box(Modifier.fillMaxSize().background(Neo.Mesa)) {
        ParticleField(Modifier.fillMaxSize(), cuantas = 30, intensidad = 1f)
        Column(Modifier.fillMaxSize()) {
            CabeceraDeModo(
                titulo = NeoText.get("questDraft.rareTitle"),
                subtitulo = tr("Tu premio incluye una rara de las expansiones del torneo. Toca la que quieras (mantén pulsada para leerla)."),
            )
            Column(
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(20.dp),
            ) {
                FilaQueSalta {
                    raras.forEachIndexed { i, carta ->
                        CartaTocable(
                            carta = carta,
                            modifier = Modifier.width(150.dp),
                            serie = raras,
                            enSerie = i,
                            onTocar = { onElegir(i) },
                        )
                    }
                }
            }
        }
    }
}
