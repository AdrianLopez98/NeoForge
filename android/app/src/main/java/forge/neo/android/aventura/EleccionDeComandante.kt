package forge.neo.android.aventura

import forge.neo.android.ui.tr
import androidx.compose.foundation.background
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateListOf
import forge.item.PaperCard
import forge.neo.adventure.AccesoAventura
import forge.neo.android.ui.BotonPlano
import forge.neo.android.ui.CampoDeTexto
import forge.neo.android.ui.CartaTocable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import forge.neo.android.engine.DeckLoader
import forge.neo.android.ui.BotonGrande
import forge.neo.android.ui.CardFace
import forge.neo.android.ui.Zoom

/**
 * LOS TRES COMANDANTES DE UNA AVENTURA NUEVA.  Fase 7 de las notas de diseño.
 *
 * Se ve una sola vez por partida, al crear el mundo, y decide con que se juegan
 * las primeras horas.  Por eso la carta se ensenya **entera y grande**: es una
 * eleccion que se toma leyendo el texto de reglas, no mirando un nombre.
 *
 * No hay boton de "me da igual" a proposito: el Adventure ya ha elegido el
 * color, y los tres son de ese color.  Salir sin elegir dejaria el mazo fijo,
 * que es justo lo que este ajuste viene a evitar - y quien lo quiera lo tiene en
 * Ajustes.
 *
 * Y sin quitar el sorteo, dos botones mas (Discord, 01-11-2026: *"a way to
 * choose our commander for Adventure, or give us a reroll button"*): **Otros
 * tres**, que no repite los ya vistos, y **Elegir el mio**, un buscador con
 * todos los comandantes de ese color.  La logica es la del escritorio
 * (`StarterDeck.reroll` / `search`, por [AccesoAventura]).  Decision 601.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun EleccionDeComandante(
    eleccion: MazoInicialAventura.Eleccion,
    onElegido: (PaperCard) -> Unit,
) {
    var elegido by remember { mutableStateOf<PaperCard?>(null) }
    var trabajando by remember { mutableStateOf(false) }
    // Las tres de ahora: "Otros tres" las cambia.
    var opciones by remember(eleccion) { mutableStateOf(eleccion.comandantes) }
    val vistos = remember(eleccion) { mutableStateListOf<PaperCard>().apply { addAll(eleccion.comandantes) } }
    var buscando by remember { mutableStateOf(false) }
    var consulta by remember { mutableStateOf("") }
    // "Todos los colores" (decision 604): la pantalla del Adventure solo deja
    // elegir uno, y asi se puede empezar con un comandante multicolor.
    var todosLosColores by remember { mutableStateOf(false) }
    var encontrados by remember { mutableStateOf<List<Pair<PaperCard, forge.neo.android.ui.CardBrief>>>(emptyList()) }
    // Las tres, ya retratadas: las pinta la fila y las recorre la ampliada.
    val retratos = remember(opciones) { opciones.map { DeckLoader.retratarCarta(it) } }
    // La primera busqueda recorre todas las cartas: fuera del hilo de interfaz.
    LaunchedEffect(buscando, consulta, todosLosColores) {
        if (!buscando) return@LaunchedEffect
        encontrados = withContext(Dispatchers.Default) {
            runCatching {
                AccesoAventura.buscarComandantes(eleccion.color, consulta, todosLosColores)
                    .map { it to DeckLoader.retratarCarta(it) }
            }.getOrDefault(emptyList())
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            tr("Elige tu comandante"),
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            if (buscando && todosLosColores) {
                tr("Cualquier comandante, de cualquier color. Toca uno para elegirlo.")
            } else if (buscando) {
                tr("Cualquier comandante de tu color. Toca uno para elegirlo.")
            } else {
                tr("El mazo se monta alrededor del que elijas. Solo se pregunta al empezar.")
            },
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.7f),
            textAlign = TextAlign.Center,
        )
        Text(
            tr("Mant\u00e9n pulsada una carta para leerla entera."),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.55f),
            textAlign = TextAlign.Center,
        )

        Spacer(Modifier.height(20.dp))

        // EL ANCHO SALE DEL SITIO QUE HAY (decision 212).  Con 260 dp fijos, en
        // un movil en horizontal la carta (5:7) media mas de alto que el hueco:
        // tapaba el titulo y el boton se le ponia encima.  Ahora es el menor de
        // tres: 260 dp, un tercio del ancho y lo que deja el alto.
        if (buscando) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth(),
            ) {
                CampoDeTexto(
                    valor = consulta,
                    modifier = Modifier.fillMaxWidth(0.55f),
                    marcador = tr("Nombre, tipo, habilidad…"),
                ) { consulta = it }
                BotonPlano(tr("Cualquier color"), resaltado = todosLosColores) {
                    todosLosColores = !todosLosColores
                    elegido = null
                }
            }
            Spacer(Modifier.height(10.dp))
            val serie = encontrados.map { it.second }
            if (encontrados.isEmpty()) {
                Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                    Text(
                        tr("Ninguno coincide con eso"),
                        color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.6f),
                    )
                }
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 110.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth().weight(1f),
                ) {
                    items(encontrados.size) { i ->
                        val (carta, retrato) = encontrados[i]
                        CartaTocable(
                            carta = retrato,
                            resaltada = elegido === carta,
                            serie = serie,
                            enSerie = i,
                            onTocar = { if (!trabajando) elegido = carta },
                        )
                    }
                }
            }
        } else
        androidx.compose.foundation.layout.BoxWithConstraints(
            modifier = Modifier.fillMaxWidth().weight(1f),
            contentAlignment = Alignment.Center,
        ) {
        val ancho = minOf(260.dp, (maxWidth - 32.dp) / 3, maxHeight * 5f / 7f)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            opciones.forEachIndexed { i, carta ->
                val esteElegido = elegido === carta
                Box(
                    modifier = Modifier
                        .width(ancho)
                        .alpha(if (elegido == null || esteElegido) 1f else 0.45f)
                        // Tocar elige; MANTENER la amplia, con las otras dos al
                        // lado y "Elegir" debajo (Discord, 09-10-2026: "the
                        // ability to long press to examine commanders in
                        // Adventure ... when you have to choose it").  Aqui se
                        // elige leyendo el texto, y en un movil a un tercio del
                        // ancho no se lee.  Decision 280.
                        .combinedClickable(
                            enabled = !trabajando,
                            onClick = { elegido = carta },
                            onLongClick = {
                                Zoom.mostrarEnSerie(retratos, i) { j ->
                                    tr("Elegir") to {
                                        elegido = opciones.getOrNull(j)
                                        Zoom.cerrar()
                                    }
                                }
                            },
                        ),
                ) {
                    CardFace(
                        carta = retratos.getOrElse(i) { DeckLoader.retratarCarta(carta) },
                        modifier = Modifier.fillMaxWidth(),
                        destacada = esteElegido,
                    )
                }
            }
        }
        }

        Spacer(Modifier.height(16.dp))

        Row(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
        if (!buscando) {
            BotonPlano(tr("Otros tres"), habilitado = !trabajando) {
                val nuevos = runCatching {
                    AccesoAventura.otrosTresComandantes(eleccion.color, vistos.toList())
                }.getOrDefault(emptyList())
                if (nuevos.isNotEmpty()) {
                    vistos.addAll(nuevos)
                    opciones = nuevos
                    elegido = null
                }
            }
        }
        BotonPlano(
            if (buscando) tr("Volver a los tres") else tr("Elegir el m\u00edo"),
            habilitado = !trabajando,
        ) {
            buscando = !buscando
            elegido = null
        }
        BotonGrande(
            texto = when {
                trabajando -> tr("Montando el mazo...")
                elegido == null -> tr("Toca un comandante")
                else -> tr("Jugar con {0}", elegido?.name ?: "")
            },
            habilitado = elegido != null && !trabajando,
        ) {
            val c = elegido ?: return@BotonGrande
            trabajando = true
            onElegido(c)
        }
        }
    }
}
