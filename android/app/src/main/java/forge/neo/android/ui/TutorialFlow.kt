package forge.neo.android.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import forge.neo.NeoText
import forge.neo.android.engine.MatchHub
import forge.neo.android.engine.Tutorial
import forge.neo.android.engine.TutorialMatch
import forge.neo.tutorial.NeoTutorial
import forge.neo.tutorial.TutorialLesson
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/**
 * EL TUTORIAL.  Ver DECISIONES 478.
 *
 * Las tres lecciones del escritorio (`NeoTutorial`), con los textos de los
 * gestos del movil.  La lista y la mesa con la banda encima; la primerisima
 * vez que se abre el juego se entra aqui en vez de al menu (`EngineBoot.primeraVez`).
 */
@Composable
fun TutorialFlow(onSalir: () -> Unit, onAviso: (String) -> Unit) {
    var enMesa by recuerdaViva("tutorial.enMesa") { mutableStateOf(false) }
    // Para repintar la lista (las marcas de hecha) al volver de una leccion.
    var vuelta by recuerdaViva("tutorial.vuelta") { mutableIntStateOf(0) }
    // La leccion a arrancar en cuanto se cierre la de ahora ("Siguiente leccion").
    var despues by recuerdaViva("tutorial.despues") { mutableStateOf<TutorialLesson?>(null) }

    fun jugar(leccion: TutorialLesson) {
        enMesa = true
        TutorialMatch.jugar(
            leccion,
            onArrancada = { fallo ->
                if (fallo != null) {
                    onAviso(fallo)
                    Tutorial.cerrar()
                    enMesa = false
                }
            },
            onFin = {
                Tutorial.cerrar()
                vuelta++
                val siguiente = despues
                despues = null
                if (siguiente != null) jugar(siguiente) else enMesa = false
            },
        )
    }

    BackHandler(enabled = !enMesa && Zoom.carta == null) { onSalir() }

    if (!enMesa) {
        ListaDeLecciones(vuelta, onJugar = { jugar(it) }, onVolver = onSalir)
        return
    }
    TableScreen(
        mesa = MatchHub.mesa,
        arrancando = MatchHub.arrancando,
        onSalir = { MatchHub.abandonar() },
        onTocarCarta = { MatchHub.tocarCarta(it) },
        onTocarJugador = { MatchHub.tocarJugador(it) },
        onOk = { MatchHub.pulsarOk() },
        onCancelar = { MatchHub.pulsarCancelar() },
        onAbrirZona = { j, z -> MatchHub.abrirZona(j, z) },
        onCerrarZona = { MatchHub.cerrarZona() },
        onCerrarZonaDelMotor = { MatchHub.cerrarZonaDelMotor() },
        onVerZonaDelMotor = { MatchHub.verZonaDelMotor(it) },
        onFijarParadas = { mias, rival -> MatchHub.fijarParadas(mias, rival) },
        onRecordarPila = { llave, que -> MatchHub.recordarDePila(llave, que) },
        onVerRival = { MatchHub.verRival(it) },
        onAlternarParada = { MatchHub.alternarParada(it) },
        onAlternarRegistro = { MatchHub.alternarRegistro() },
        banda = {
            BandaDeTutorial(
                onSiguienteLeccion = { leccion ->
                    despues = leccion
                    MatchHub.abandonar()
                },
                onSalir = { MatchHub.abandonar() },
            )
        },
    )
}

@Composable
private fun ListaDeLecciones(vuelta: Int, onJugar: (TutorialLesson) -> Unit, onVolver: () -> Unit) {
    val lecciones = remember(vuelta) { NeoTutorial.lessons() }
    val hechas = remember(vuelta) { lecciones.count { it.isDone } }
    var recarga by remember { mutableIntStateOf(0) }
    Box(Modifier.fillMaxSize().background(Neo.Mesa)) {
        ParticleField(Modifier.fillMaxSize(), cuantas = 24, intensidad = 0.7f)
        Column(Modifier.fillMaxSize()) {
            CabeceraDeModo(
                titulo = NeoText.get("tutorial.title"),
                subtitulo = NeoText.get("tutorial.progress", hechas, lecciones.size),
                onVolver = onVolver,
            ) {
                if (hechas > 0) BotonPlano(NeoText.get("tutorial.reset")) {
                    NeoTutorial.reset()
                    recarga++
                }
            }
            Column(
                Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(NeoText.get("tutorial.welcome"), color = Neo.TextoSuave, style = MaterialTheme.typography.bodyMedium)
                // `recarga` solo fuerza a repintar las marcas tras "Empezar de cero".
                androidx.compose.runtime.key(recarga) {
                    lecciones.forEachIndexed { i, l ->
                        Panel(Modifier.fillMaxWidth()) {
                            val textos: @Composable (Modifier) -> Unit = { m ->
                                Column(m) {
                                    Text((i + 1).toString() + ". " + l.title, color = Neo.Texto,
                                        style = MaterialTheme.typography.titleMedium)
                                    Spacer(Modifier.height(2.dp))
                                    Text(l.summary, color = Neo.TextoSuave, style = MaterialTheme.typography.bodyMedium)
                                    Spacer(Modifier.height(2.dp))
                                    Text(
                                        NeoText.get("tutorial.lessonSteps", l.steps.size) +
                                            (if (l.isDone) "  ·  " + NeoText.get("tutorial.lessonDone") else ""),
                                        color = if (l.isDone) Neo.Valido else Neo.TextoSuave,
                                        style = TextStyle(fontSize = 11.sp),
                                    )
                                }
                            }
                            // EN VERTICAL, EL BOTON DEBAJO (decision 702): al lado, el
                            // boton grande ("Jugar: Habilidades, instantaneos y
                            // comandante") se medía entero y al texto le quedaba
                            // una columna de una letra.
                            if (LocalPantallaEstrecha.current) {
                                Column {
                                    textos(Modifier.fillMaxWidth())
                                    Spacer(Modifier.height(10.dp))
                                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
                                        BotonGrande(NeoText.get("tutorial.play", l.title), onPulsar = { onJugar(l) })
                                    }
                                }
                            } else Row(verticalAlignment = Alignment.CenterVertically) {
                                textos(Modifier.weight(1f))
                                Spacer(Modifier.width(12.dp))
                                BotonGrande(NeoText.get("tutorial.play", l.title), onPulsar = { onJugar(l) })
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * LA BANDA de la leccion, encima de la mesa y ocupando alto (no flota sobre
 * las cartas: casi todo lo que pide se contesta tocandolas).  Un paso de leer
 * lleva "Siguiente"; los demas se cierran solos y llevan "Saltar este paso"
 * (principio 7).  Y repasa cada 250 ms, como el escritorio: los avisos del
 * motor llegan en lotes y una condicion puede ser cierta un suspiro.
 */
@Composable
private fun BandaDeTutorial(onSiguienteLeccion: (TutorialLesson) -> Unit, onSalir: () -> Unit) {
    val paso = Tutorial.paso
    LaunchedEffect(Unit) {
        while (true) {
            delay(250)
            withContext(Dispatchers.Default) { Tutorial.evento(null) }
        }
    }
    Column(
        Modifier.fillMaxWidth().background(Neo.Panel)
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Top))
            .padding(horizontal = 14.dp, vertical = 6.dp),
    ) {
        if (paso == null) {
            Text(NeoText.get("tutorial.title"), color = Neo.TextoSuave,
                style = TextStyle(fontSize = 12.sp))
            return@Column
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    NeoText.get("tutorial.counter", paso.leccion, paso.numero, paso.total),
                    color = Neo.Aviso, style = TextStyle(fontSize = 10.sp, fontWeight = FontWeight.Bold),
                )
                Text(paso.titulo, color = Neo.Texto, style = TextStyle(fontSize = 15.sp, fontWeight = FontWeight.Bold))
                if (paso.cuerpo.isNotBlank()) {
                    Text(
                        paso.cuerpo,
                        color = Neo.Texto,
                        style = TextStyle(fontSize = 12.sp),
                        modifier = Modifier.heightIn(max = 64.dp).verticalScroll(rememberScrollState()),
                    )
                }
                if (!paso.deLeer && !paso.terminada) {
                    Text(NeoText.get("tutorial.waiting"), color = Neo.TextoSuave, style = TextStyle(fontSize = 10.sp))
                }
            }
            Spacer(Modifier.width(10.dp))
            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                when {
                    paso.terminada -> {
                        val actual = NeoTutorial.lessons().firstOrNull { it.title == paso.leccion }
                        val siguiente = actual?.let { NeoTutorial.after(it) }
                        if (siguiente != null) {
                            BotonGrande(NeoText.get("tutorial.play", siguiente.title),
                                onPulsar = { onSiguienteLeccion(siguiente) })
                        }
                    }
                    paso.deLeer -> BotonGrande(NeoText.get("tutorial.next"), onPulsar = { Tutorial.siguiente() })
                    else -> BotonPlano(NeoText.get("tutorial.skip")) { Tutorial.siguiente() }
                }
                BotonPlano(NeoText.get("tutorial.quit"), onPulsar = onSalir)
            }
        }
    }
}
