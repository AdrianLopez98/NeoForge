package forge.neo.android.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import forge.neo.NeoText
import forge.neo.android.engine.ColosseumMatch

/**
 * EL COLISEO, antes de pagar.  Ver DECISIONES 349.
 *
 * Lo mismo que el escritorio (`ColosseumScreen`): en que consiste, cuanto
 * cuesta, que se gana y contra quien, ANTES de pagar (Ana: *"que antes de
 * entrar obviamente te diga en que consiste, precio y rewards"*).  Los textos
 * son los del jar (`colosseum.*`), en los once idiomas, para que el PC y
 * Android digan exactamente lo mismo.  Entrar pregunta: la entrada es cara y
 * no se devuelve.
 */
@Composable
fun ColiseoScreen(
    datos: ColosseumMatch.Datos?,
    onEntrar: () -> Unit,
    onVolver: () -> Unit,
) {
    var preguntando by remember { mutableStateOf(false) }

    Box(Modifier.fillMaxSize().background(Neo.Mesa)) {
        ParticleField(Modifier.fillMaxSize(), cuantas = 24, intensidad = 0.7f)

        if (datos == null) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(NeoText.get("colosseum.preparing"), color = Neo.TextoSuave, style = MaterialTheme.typography.bodyLarge)
            }
            return@Box
        }

        val puede = datos.disponible && datos.llega && datos.problemaMazo == null &&
            datos.mazo != null && datos.rivales.size >= 3
        val premio = if (datos.edicionPremio == null) {
            NeoText.get("colosseum.prizeCreditsOnly", datos.premio)
        } else {
            NeoText.get(if (datos.colector) "colosseum.prize" else "colosseum.prizeBooster", datos.premio, datos.edicionPremio)
        }

        Column(Modifier.fillMaxSize()) {
            CabeceraDeModo(
                titulo = NeoText.get("colosseum.title"),
                subtitulo = NeoText.get("colosseum.subtitle"),
                onVolver = onVolver,
            ) {
                Pastilla(tr("Créditos"), "" + datos.creditos)
                Spacer(Modifier.width(10.dp))
                BotonGrande(
                    NeoText.get("colosseum.enter", datos.entrada),
                    habilitado = puede,
                    onPulsar = { preguntando = true },
                )
            }

            Column(
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                // En que consiste: a cuatro, todos contra todos.
                Text(
                    NeoText.get("colosseum.how", datos.nivelRivales),
                    color = Neo.TextoSuave,
                    style = MaterialTheme.typography.bodyMedium,
                )

                // Precio y premio, en grande: es lo que se decide aqui.
                FilaQueSalta {
                    Casilla(
                        NeoText.get("colosseum.feeHead"),
                        NeoText.get("colosseum.credits", datos.entrada),
                        NeoText.get("colosseum.feeNote"),
                    )
                    Casilla(NeoText.get("colosseum.prizeHead"), premio, NeoText.get("colosseum.prizeNote"))
                    Casilla(
                        NeoText.get("colosseum.walletHead"),
                        NeoText.get("colosseum.credits", datos.creditos),
                        if (datos.llega) "" else NeoText.get("colosseum.short", datos.entrada - datos.creditos),
                        avisa = !datos.llega,
                    )
                }

                // Los tres rivales, con su comandante a la vista.
                Column {
                    Text(
                        NeoText.get("colosseum.rivals"),
                        color = Neo.Texto,
                        style = MaterialTheme.typography.titleSmall,
                    )
                    Spacer(Modifier.height(8.dp))
                    if (datos.rivales.isEmpty()) {
                        Text(NeoText.get("colosseum.noRivals"), color = Neo.Aviso, style = MaterialTheme.typography.bodyMedium)
                    } else {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            itemsIndexed(datos.rivales) { i, carta ->
                                Column(Modifier.width(140.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                    CartaTocable(carta = carta, serie = datos.rivales, enSerie = i)
                                    Spacer(Modifier.height(4.dp))
                                    Text(
                                        datos.nombresRivales.getOrElse(i) { carta.nombre },
                                        color = Neo.Texto,
                                        style = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.SemiBold),
                                        textAlign = TextAlign.Center,
                                        maxLines = 2,
                                    )
                                }
                            }
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(
                            NeoText.get("colosseum.rivalsNote"),
                            color = Neo.TextoSuave,
                            style = TextStyle(fontSize = 11.sp),
                        )
                    }
                }

                // Con que mazo entras, y si no vale, por que.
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

        if (preguntando) {
            Confirmacion(
                titulo = NeoText.get("colosseum.confirmTitle"),
                detalle = NeoText.get("colosseum.confirmBody", datos.entrada, datos.creditos - datos.entrada, premio),
                aceptar = NeoText.get("colosseum.confirmYes"),
                onAceptar = {
                    preguntando = false
                    onEntrar()
                },
                onCancelar = { preguntando = false },
            )
        }
    }
}

/** Una casilla de precio o premio: titulo pequenyo, el dato en grande y una nota. */
@Composable
private fun Casilla(cabeza: String, valor: String, nota: String, avisa: Boolean = false) {
    Panel(Modifier.widthIn(min = 180.dp, max = 300.dp)) {
        Text(cabeza, color = Neo.TextoSuave, style = TextStyle(fontSize = 10.sp, fontWeight = FontWeight.Bold))
        Spacer(Modifier.height(4.dp))
        Text(valor, color = Neo.Texto, style = TextStyle(fontSize = 15.sp, fontWeight = FontWeight.SemiBold))
        if (nota.isNotBlank()) {
            Spacer(Modifier.height(4.dp))
            Text(nota, color = if (avisa) Neo.Aviso else Neo.TextoSuave, style = TextStyle(fontSize = 11.sp))
        }
    }
}
