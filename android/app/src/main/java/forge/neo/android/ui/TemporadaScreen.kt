package forge.neo.android.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import forge.neo.NeoText
import forge.neo.android.engine.LimitedBridge

/**
 * LA CLASIFICACION DE UNA TEMPORADA DE DRAFTS (decision 771).
 *
 * El `SeasonScreen` del escritorio: tu y los siete rivales de siempre, lo de
 * toda la temporada y lo del draft en curso.  El primero en ambar y tu en el
 * acento.  Las partidas entre ellos se simulan (gana el mazo mas fuerte) y se
 * destapan a la vez que juegas tus rondas, asi que la tabla se mueve contigo
 * (Discord, 03-12-2026: *"games in Draft 5 would feel more important if it is
 * against the Bot who is leading the overall ranking"*).
 *
 * Todo lo calcula el jar (`forge.neo.draft.DraftSeason`); aqui solo se pinta.
 */
@Composable
fun TemporadaScreen(
    datos: LimitedBridge.Clasificacion,
    onVolver: () -> Unit,
    onSiguiente: () -> Unit,
    onAbrirActual: (String) -> Unit,
    onBorrar: () -> Unit,
) {
    var preguntando by remember { mutableStateOf(false) }
    BackHandler(onBack = onVolver)

    Box(Modifier.fillMaxSize().background(Neo.Mesa)) {
        Column(Modifier.fillMaxSize()) {
            CabeceraAdaptable(
                Modifier
                    .fillMaxWidth()
                    .background(Neo.Panel)
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                inicio = {
                    BotonPlano(tr("< Volver"), onPulsar = onVolver)
                    Spacer(Modifier.width(16.dp))
                    Column(Modifier.weight(1f)) {
                        Text(datos.titulo, color = Neo.Texto, style = MaterialTheme.typography.titleLarge)
                        Text(
                            datos.subtitulo,
                            color = Neo.TextoSuave,
                            style = TextStyle(fontSize = 12.sp),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                },
                acciones = {
                    if (!datos.suelta) {
                        BotonPlano(NeoText.get("season.delete"), onPulsar = { preguntando = true })
                        Spacer(Modifier.width(10.dp))
                    }
                    val actual = datos.eventoActual
                    if (datos.puedeSiguiente) {
                        BotonGrande(datos.textoSiguiente, onPulsar = onSiguiente)
                    } else if (!datos.terminada && actual != null) {
                        BotonGrande(NeoText.get("events.open"), onPulsar = { onAbrirActual(actual) })
                    }
                },
            )

            LazyColumn(
                Modifier.fillMaxSize(),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                datos.campeon?.let { c ->
                    item {
                        Column(
                            Modifier.padding(top = 14.dp, start = 20.dp, end = 20.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Text(
                                c,
                                color = if (datos.ganaste) Neo.Valido else Neo.Aviso,
                                style = TextStyle(fontSize = 18.sp, fontWeight = FontWeight.Bold),
                                textAlign = TextAlign.Center,
                            )
                            datos.tuFinal?.let {
                                Text(it, color = Neo.TextoSuave, style = TextStyle(fontSize = 12.sp))
                            }
                        }
                    }
                }
                item {
                    Column(
                        Modifier
                            .padding(horizontal = 16.dp, vertical = 14.dp)
                            .widthIn(max = 640.dp)
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(Neo.Panel)
                            .border(1.dp, Neo.Borde, RoundedCornerShape(10.dp))
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                    ) {
                        Fila(
                            "#", NeoText.get("season.col.player"),
                            if (datos.suelta) "" else NeoText.get("season.col.season"),
                            if (datos.terminada) "" else NeoText.get("season.col.draft"),
                            Neo.TextoSuave, cabecera = true,
                        )
                        for (f in datos.filas) {
                            Fila(
                                f.puesto.toString(), f.nombre, f.temporada, f.draft,
                                when {
                                    f.tu -> Neo.Acento
                                    f.lider -> Neo.Aviso
                                    else -> Neo.Texto
                                },
                                negrita = f.tu || f.lider,
                                contraTi = f.contraTi,
                            )
                        }
                    }
                }
                item {
                    Text(
                        NeoText.get("season.simulated"),
                        color = Neo.TextoSuave,
                        style = TextStyle(fontSize = 11.sp),
                        textAlign = TextAlign.Center,
                        modifier = Modifier.widthIn(max = 600.dp).padding(horizontal = 20.dp),
                    )
                    Spacer(Modifier.height(24.dp))
                }
            }
        }

        if (preguntando) {
            Confirmacion(
                titulo = NeoText.get("season.delete"),
                detalle = NeoText.get("season.delete.confirm", datos.titulo),
                aceptar = tr("Borrar"),
                onAceptar = {
                    preguntando = false
                    onBorrar()
                },
                onCancelar = { preguntando = false },
            )
        }
    }
}

/** Una fila de la tabla: puesto, quien, temporada y este draft. */
@Composable
private fun Fila(
    puesto: String,
    nombre: String,
    temporada: String,
    draft: String,
    color: androidx.compose.ui.graphics.Color,
    negrita: Boolean = false,
    cabecera: Boolean = false,
    /** Su nombre en verde si le has ganado en este draft y en rojo si te gano (decision 846). */
    contraTi: Int = 0,
) {
    val estilo = TextStyle(
        fontSize = if (cabecera) 11.sp else 14.sp,
        fontWeight = if (negrita) FontWeight.Bold else FontWeight.Normal,
    )
    Row(
        Modifier.fillMaxWidth().padding(vertical = if (cabecera) 4.dp else 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(puesto, color = color, style = estilo, textAlign = TextAlign.End, modifier = Modifier.width(28.dp))
        Spacer(Modifier.width(14.dp))
        Text(
            when {
                contraTi > 0 -> nombre + "  \u2713"
                contraTi < 0 -> nombre + "  \u2717"
                else -> nombre
            },
            color = when {
                contraTi > 0 -> Neo.Valido
                contraTi < 0 -> Neo.Peligro
                else -> color
            },
            style = estilo, maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Text(temporada, color = color, style = estilo, textAlign = TextAlign.Center, modifier = Modifier.width(84.dp))
        Text(draft, color = color, style = estilo, textAlign = TextAlign.Center, modifier = Modifier.width(84.dp))
    }
}
