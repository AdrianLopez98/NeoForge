package forge.neo.android.ui

import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import forge.neo.android.engine.PuzzleBridge

/**
 * LAS PANTALLAS DE LOS PUZZLES.  Dos: la lista y el puzzle elegido.
 *
 * Un puzzle es **una posicion concreta y un turno para ganarla**, asi que lo que
 * hay que resolver aqui no es ensenyar 372 filas: es que el jugador sepa **que
 * se le pide** antes de que empiece la partida.  Por eso hay una segunda
 * pantalla y no un toque que lanza: el objetivo y la descripcion son la mitad
 * del puzzle, y en la mesa solo caben en la carta de la zona de mando.
 *
 * Y por eso la lista **filtra de verdad**.  279 de los 372 son de la misma
 * serie: sin filtros, elegir uno es desplazar una lista de dos pantallas de
 * alto sin ninguna pista.
 */

/** Los colores de la dificultad son los de la rareza, porque los nombres tambien. */
private fun colorDeDificultad(d: String): Color = when (d) {
    "Común" -> Neo.TextoSuave
    "Infrecuente" -> Color(0xFFB0C4DE)
    "Rara" -> Color(0xFFD4AF37)
    "Mítica" -> Color(0xFFE0602A)
    "Especial" -> Neo.Acento
    else -> Neo.TextoSuave
}

/** El orden de dificultad, de menos a mas.  El alfabetico aqui no dice nada. */
internal val DIFICULTADES = listOf(marca("Común"), marca("Infrecuente"), marca("Rara"), marca("Mítica"), marca("Especial"))

/** El limite de turnos, dicho como se entiende.  Los hay de 9999. */
internal fun limiteDeTurnos(turnos: Int): String = when {
    turnos >= 99 -> tr("sin l\u00edmite de turnos")
    turnos == 1 -> tr("en este turno")
    else -> tr("en {0} turnos", turnos)
}

// ---------------------------------------------------------------------------
// La lista
// ---------------------------------------------------------------------------

@Composable
fun PuzzleListaScreen(
    puzzles: List<PuzzleBridge.Retrato>,
    cargando: Boolean,
    serie: String,
    dificultad: String,
    soloSinResolver: Boolean,
    onSerie: (String) -> Unit,
    onDificultad: (String) -> Unit,
    onSoloSinResolver: (Boolean) -> Unit,
    onElegir: (PuzzleBridge.Retrato) -> Unit,
    onAlAzar: () -> Unit,
    onVolver: () -> Unit,
) {
    BackHandler(onBack = onVolver)

    val visibles = puzzles.filter {
        (serie.isEmpty() || it.serie == serie) &&
            (dificultad.isEmpty() || it.dificultad == dificultad) &&
            (!soloSinResolver || !it.resuelto)
    }
    val resueltos = puzzles.count { it.resuelto }

    Box(Modifier.fillMaxSize().background(Neo.Mesa)) {
        ParticleField(Modifier.fillMaxSize(), cuantas = 10, intensidad = 0.3f)

        Column(Modifier.fillMaxSize()) {
            // En vertical, el titulo arriba y lo demas debajo (decision 281).
            CabeceraAdaptable(
                Modifier
                    .fillMaxWidth()
                    .background(Neo.Panel)
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                inicio = {
                BotonPlano(tr("< Volver"), onPulsar = onVolver)
                Spacer(Modifier.width(16.dp))
                Column(Modifier.weight(1f)) {
                    Text(tr("Puzzles"), color = Neo.Texto, style = MaterialTheme.typography.titleLarge)
                    Text(
                        if (cargando) {
                            tr("Leyendo las posiciones...")
                        } else {
                            // El marcador de resueltos va aqui y no escondido en
                            // una pantalla de estadisticas: es lo unico que
                            // convierte una lista de 372 en algo que se avanza.
                            //
                            // Y cuando hay filtro se dicen LOS DOS numeros.  Con
                            // solo el total, filtrar por serie dejaba la
                            // cabecera diciendo "372 posiciones" encima de una
                            // lista de 279: el filtro parecia no haber hecho
                            // nada.
                            (
                                if (visibles.size == puzzles.size) {
                                    tr("{0} posiciones", miles(puzzles.size))
                                } else {
                                    tr("{0} de {1} posiciones", miles(visibles.size), miles(puzzles.size))
                                }
                                ) + ", " +
                                if (resueltos == 1) tr("1 resuelta") else tr("{0} resueltas", miles(resueltos))
                        },
                        color = Neo.TextoSuave,
                        style = TextStyle(fontSize = 12.sp),
                    )
                }
                },
            ) {
                // "Al azar" respeta los filtros y salta los resueltos: es el
                // camino corto para el que solo quiere uno que no haya visto.
                BotonGrande(tr("Al azar"), habilitado = visibles.any { !it.resuelto }, onPulsar = onAlAzar)
            }

            if (cargando) {
                Centrado(tr("Leyendo las posiciones..."))
                return@Column
            }
            if (puzzles.isEmpty()) {
                Centrado(
                    tr("No hay ning\u00fan puzzle instalado."),
                    tr("Los puzzles que trae Forge viven en res/puzzle. Si esa carpeta no est\u00e1 en el dispositivo, este modo se queda vac\u00edo: vuelve a instalar la aplicaci\u00f3n."),
                )
                return@Column
            }

            Filtros(
                series = puzzles.map { it.serie }.distinct().sorted(),
                serie = serie,
                dificultad = dificultad,
                soloSinResolver = soloSinResolver,
                onSerie = onSerie,
                onDificultad = onDificultad,
                onSoloSinResolver = onSoloSinResolver,
            )

            if (visibles.isEmpty()) {
                Centrado(
                    tr("Ning\u00fan puzzle encaja con el filtro."),
                    tr("Prueba a quitar \u00abSin resolver\u00bb o a cambiar de serie."),
                )
                return@Column
            }

            LazyColumn(
                Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                items(visibles, key = { it.fichero }) { p ->
                    FilaDePuzzle(p) { onElegir(p) }
                }
            }
        }
    }
}

@Composable
private fun Filtros(
    series: List<String>,
    serie: String,
    dificultad: String,
    soloSinResolver: Boolean,
    onSerie: (String) -> Unit,
    onDificultad: (String) -> Unit,
    onSoloSinResolver: (Boolean) -> Unit,
) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp)) {
        // Las series en una fila que se desplaza: son siete y sus nombres son
        // largos, asi que en un movil no caben.  Partirlas en dos filas haria
        // bailar la altura de la cabecera segun el filtro.
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Chip(tr("Todas"), serie.isEmpty()) { onSerie("") }
            series.forEach { s ->
                Chip(s, s == serie) { onSerie(if (s == serie) "" else s) }
            }
        }
        Spacer(Modifier.height(6.dp))
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            DIFICULTADES.forEach { d ->
                Chip(tr(d), d == dificultad, colorDeDificultad(d)) {
                    onDificultad(if (d == dificultad) "" else d)
                }
            }
            Spacer(Modifier.width(10.dp))
            Chip(tr("Sin resolver"), soloSinResolver, Neo.Valido) {
                onSoloSinResolver(!soloSinResolver)
            }
        }
    }
}

@Composable
private fun FilaDePuzzle(p: PuzzleBridge.Retrato, onTocar: () -> Unit) {
    val color = colorDeDificultad(p.dificultad)
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(Neo.Panel)
            .border(
                1.dp,
                // Un resuelto se marca con el borde y no quitandolo de la
                // lista: se vuelven a jugar, y esconderlos seria borrar el
                // 100% del modo segun se avanza.
                if (p.resuelto) Neo.Valido.copy(alpha = 0.45f) else Neo.Borde,
                RoundedCornerShape(10.dp),
            )
            .clickable(onClick = onTocar)
            .padding(horizontal = 14.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                p.nombre,
                color = Neo.Texto,
                style = MaterialTheme.typography.titleSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                p.objetivo + ", " + limiteDeTurnos(p.turnos),
                color = Neo.TextoSuave,
                style = TextStyle(fontSize = 11.sp),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (p.resuelto) {
            Text(
                tr("RESUELTO"),
                color = Neo.Valido,
                style = TextStyle(
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace,
                ),
            )
            Spacer(Modifier.width(10.dp))
        }
        Text(
            tr(p.dificultad).uppercase(),
            color = color,
            style = TextStyle(
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace,
            ),
        )
    }
}

// ---------------------------------------------------------------------------
// El puzzle elegido
// ---------------------------------------------------------------------------

/**
 * Lo que hay que saber ANTES de empezar.
 *
 * La descripcion es lo que convierte una posicion rara en un problema: *"you
 * know that the top four cards of your library are..."*.  Sin ella el jugador
 * se sienta delante de una mesa imposible sin saber que se le esta contando.
 *
 * ⚠️ **Sigue en ingles a proposito.**  Son 372 textos escritos a medida para
 * una posicion cada uno, y traducirlos a mano es otro proyecto; lo que si esta
 * en castellano es todo lo demas - el objetivo, la dificultad y el limite -,
 * que es lo que se compara entre puzzles.  Es la regla de la decision 72: o
 * entero, o en ingles, nunca a medias.
 */
@Composable
fun PuzzleDetalleScreen(
    p: PuzzleBridge.Retrato,
    arrancando: Boolean,
    onJugar: () -> Unit,
    onVolver: () -> Unit,
) {
    BackHandler(enabled = !arrancando, onBack = onVolver)

    Box(Modifier.fillMaxSize().background(Neo.Mesa)) {
        ParticleField(Modifier.fillMaxSize(), cuantas = 8, intensidad = 0.25f)

        Column(Modifier.fillMaxSize()) {
            CabeceraDeModo(
                titulo = p.nombre,
                subtitulo = p.serie,
                onVolver = if (arrancando) null else onVolver,
            )

            Column(
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Pastilla(tr("Dificultad"), tr(p.dificultad), colorDeDificultad(p.dificultad))
                    Pastilla(
                        tr("L\u00edmite"),
                        if (p.turnos >= 99) "-" else p.turnos.toString() + "T",
                        Neo.Acento,
                    )
                    if (p.resuelto) Pastilla(tr("Estado"), tr("Resuelto"), Neo.Valido)
                }

                Panel {
                    Text(
                        tr("OBJETIVO"),
                        color = Neo.TextoSuave,
                        style = TextStyle(
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace,
                        ),
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        p.objetivo + ", " + limiteDeTurnos(p.turnos) + ".",
                        color = Neo.Texto,
                        style = MaterialTheme.typography.titleMedium,
                    )
                    if (p.descripcion.isNotBlank()) {
                        Spacer(Modifier.height(10.dp))
                        Text(
                            p.descripcion,
                            color = Neo.TextoSuave,
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                }

                if (p.controlasAlRival) {
                    // Dos de los 372, y sin decirlo la partida parece rota:
                    // el motor te va pidiendo tambien las decisiones del rival.
                    Panel(borde = Neo.Aviso.copy(alpha = 0.6f)) {
                        Text(
                            tr("Controlas tambi\u00e9n al rival"),
                            color = Neo.Aviso,
                            style = MaterialTheme.typography.titleSmall,
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            tr("Este puzzle no tiene IA: el juego te pedir\u00e1 a ti las decisiones de los dos lados. La soluci\u00f3n tiene que valer para cualquier cosa que pueda hacer el rival."),
                            color = Neo.TextoSuave,
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                }

                Panel {
                    Text(
                        tr("Empiezas t\u00fa y no hay mulligan: la mano, el campo y el cementerio ya est\u00e1n puestos. El objetivo va contigo en la zona de mando: mant\u00e9n pulsada esa carta para releerlo sin salir de la mesa."),
                        color = Neo.TextoSuave,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
                Spacer(Modifier.height(4.dp))
            }

            Row(
                Modifier.fillMaxWidth().padding(24.dp),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BotonGrande(
                    if (p.resuelto) tr("Volver a jugarlo") else tr("Jugar"),
                    habilitado = !arrancando,
                    onPulsar = onJugar,
                )
            }
        }
    }
}
