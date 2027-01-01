package forge.neo.android.ui

import androidx.compose.foundation.background
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.activity.compose.BackHandler
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import forge.neo.android.engine.EngineBoot
import forge.neo.android.engine.ThreadProbe

/**
 * LA PANTALLA DE CARGA, como la del escritorio (`forge.neo.ui.LoadingScreen`).
 *
 * *"La pantalla de carga de inicio es muy fea para una release, habria que
 * dejarla mas parecida a PC"* (23-09-2026).  Lo que habia era una bienvenida
 * de texto - "Tu proxima partida empieza aqui" - con un boton "Entrar" que
 * habia que pulsar al acabar y un "Diagnostico" en la esquina: se leia como
 * una herramienta, no como un juego abriendose.  Decision 120.
 *
 * Ahora es la del PC, pieza por pieza:
 *
 * - **El logo grande en el medio**, el mismo fichero del escritorio (lo genera
 *   `tools/icono.py`).
 * - **Lo que el motor dice que esta haciendo**, no un texto nuestro: `FModel`
 *   nombra cada fase ya traducida, y repetirla es la unica forma de que siga
 *   siendo verdad si cambian las fases.
 * - **La barra**: indeterminada mientras la fase no dice cuantas partes tiene,
 *   porque un 0% fingido se lee como "ya casi" y luego retrocede.
 * - **Una frase que sale sola a los seis segundos**: en un arranque normal no se
 *   ve, y cuando se ve es justo cuando hace falta decir que es normal.
 * - **Y al terminar entra sola en el menu.**  El boton "Entrar" era de cuando
 *   esta pantalla era el diagnostico del proyecto: hoy lo que hay que ver al
 *   abrir es el juego.
 *
 * ⚠️ **El diagnostico no se ha ido**: la pulsacion larga sobre el logo lo abre,
 * y si el arranque falla sale a la vista.  Es el unico sitio donde se ve si el
 * motor arranco bien y si los hilos aguantan (`ThreadProbe`), y esconderlo del
 * jugador no es quitarselo al que lo depura.
 */
@Composable
fun BootScreen(
    estado: EngineBoot.Estado,
    comprobaciones: List<ThreadProbe.Comprobacion>,
    onArrancar: () -> Unit,
    onComprobarHilos: () -> Unit,
    onProbarDialogo: () -> Unit,
    onEntrar: () -> Unit,
) {
    var diagnostico by remember { mutableStateOf(false) }
    BackHandler(diagnostico) { diagnostico = false }

    // En cuanto esta listo, al menu.  No si el diagnostico esta abierto: quien
    // lo ha abierto quiere leerlo, y ahi dentro tiene su propio "Entrar".
    LaunchedEffect(estado is EngineBoot.Estado.Listo, diagnostico) {
        if (estado is EngineBoot.Estado.Listo && !diagnostico) onEntrar()
    }

    if (diagnostico) {
        Box(Modifier.fillMaxSize().background(Neo.Mesa)
            .windowInsetsPadding(WindowInsets.safeDrawing)) {
            BootDiagnostics(estado, comprobaciones, onArrancar,
                onComprobarHilos, onProbarDialogo, onEntrar)
            Box(Modifier.align(Alignment.TopEnd).padding(12.dp)) {
                BotonPlano(tr("Cerrar diagn\u00f3stico")) { diagnostico = false }
            }
        }
        return
    }

    // A los seis segundos, como en el PC.  Ocupa sitio desde el principio (se
    // enciende con `alpha`): si apareciera empujando, todo lo de arriba daria un
    // salto justo cuando el jugador esta mirando fijamente por si pasa algo.
    var tarda by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        kotlinx.coroutines.delay(AVISO_MS)
        tarda = true
    }

    // El logo entra en 250 ms (seccion 7.1: 150-250 ms, y una sola vez).
    val entrada = remember { Animatable(0f) }
    LaunchedEffect(Unit) { entrada.animateTo(1f, tween(250)) }

    Box(
        Modifier
            .fillMaxSize()
            .background(
                // El mismo degradado que `.loading-root` del escritorio: la
                // mesa en el centro, mas honda hacia los bordes.
                Brush.radialGradient(
                    0f to lerp(Neo.Mesa, Color.White, 0.035f),
                    1f to lerp(Neo.Mesa, Color.Black, 0.45f),
                )
            )
            .windowInsetsPadding(WindowInsets.safeDrawing),
    ) {
        BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            // El logo manda en el alto: en un movil apaisado son 411 dp y todo
            // tiene que caber sin desplazar.  El 40% del alto, con topes.
            val lado = (maxHeight * 0.40f).coerceIn(96.dp, 240.dp)
            Column(
                Modifier.widthIn(max = 440.dp).fillMaxWidth().padding(horizontal = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Image(
                    painter = painterResource(forge.neo.android.R.drawable.logo_arranque),
                    contentDescription = "NeoForge",
                    modifier = Modifier
                        .size(lado)
                        .graphicsLayer {
                            alpha = entrada.value
                            val e = 0.94f + 0.06f * entrada.value
                            scaleX = e
                            scaleY = e
                        }
                        .pointerInput(Unit) {
                            detectTapGestures(onLongPress = { diagnostico = true })
                        },
                )
                Spacer(Modifier.height(if (lado < 150.dp) 12.dp else 22.dp))
                Text(
                    "NeoForge",
                    color = Neo.Texto,
                    style = TextStyle(fontSize = 30.sp, fontWeight = FontWeight.Bold),
                )
                Spacer(Modifier.height(8.dp))

                when (estado) {
                    is EngineBoot.Estado.Fallo -> Fallo(estado, onArrancar) { diagnostico = true }
                    else -> Progreso(estado, tarda)
                }
            }
        }
    }
}

/** Seis segundos, igual que `LoadingScreen.AVISO_SEGUNDOS` del escritorio. */
private const val AVISO_MS = 6_000L

@Composable
private fun Progreso(estado: EngineBoot.Estado, tarda: Boolean) {
    val que = when (estado) {
        is EngineBoot.Estado.Cargando -> estado.que.ifBlank { tr("Cargando...") }
        is EngineBoot.Estado.Listo -> tr("Listo")
        else -> tr("Cargando...")
    }
    Text(
        que,
        color = Neo.TextoSuave,
        style = TextStyle(fontSize = 15.sp),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
    Spacer(Modifier.height(12.dp))
    val barra = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp))
    val pista = Color.White.copy(alpha = 0.10f)
    val fraccion: Float? = when (estado) {
        is EngineBoot.Estado.Listo -> 1f
        is EngineBoot.Estado.Cargando ->
            if (estado.total > 0) (estado.hecho.toFloat() / estado.total).coerceIn(0f, 1f) else null
        else -> null
    }
    if (fraccion == null) {
        LinearProgressIndicator(barra, color = Neo.Acento, trackColor = pista)
    } else {
        // Suavizada: el motor avisa a saltos de cientos de cartas, y una barra
        // que avanza a tirones parece que se atasca entre uno y otro.
        val suave by animateFloatAsState(fraccion, tween(200), label = "carga")
        LinearProgressIndicator(
            progress = { suave },
            modifier = barra,
            color = Neo.Acento,
            trackColor = pista,
            // Sin el punto final ni el hueco de Material 3: es una barra de
            // carga, no un control, y la del PC es una pieza lisa.
            gapSize = 0.dp,
            drawStopIndicator = {},
        )
    }
    Spacer(Modifier.height(14.dp))
    Text(
        tr("La primera vez tarda m\u00e1s: hay que instalar los recursos y leer m\u00e1s de 33.000 cartas. No hace falta cerrar la aplicaci\u00f3n."),
        color = Neo.TextoSuave,
        style = TextStyle(fontSize = 12.sp, lineHeight = 17.sp),
        textAlign = TextAlign.Center,
        modifier = Modifier.alpha(if (tarda && estado !is EngineBoot.Estado.Listo) 0.85f else 0f),
    )
}

@Composable
private fun Fallo(estado: EngineBoot.Estado.Fallo, onArrancar: () -> Unit, onDiagnostico: () -> Unit) {
    Text(
        tr("No se ha podido preparar el juego"),
        color = Neo.Peligro,
        style = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.Bold),
    )
    Spacer(Modifier.height(6.dp))
    Text(
        estado.mensaje,
        color = Neo.Texto,
        style = TextStyle(fontSize = 13.sp),
        textAlign = TextAlign.Center,
        maxLines = 3,
        overflow = TextOverflow.Ellipsis,
    )
    Spacer(Modifier.height(14.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        BotonPlano(tr("Diagn\u00f3stico"), onPulsar = onDiagnostico)
        BotonGrande(tr("Reintentar"), onPulsar = onArrancar)
    }
}

/** Herramientas de soporte originales, accesibles tambien si falla la carga. */
@Composable
private fun BootDiagnostics(
    estado: EngineBoot.Estado,
    comprobaciones: List<ThreadProbe.Comprobacion>,
    onArrancar: () -> Unit,
    onComprobarHilos: () -> Unit,
    onProbarDialogo: () -> Unit,
    onEntrar: () -> Unit,
) {
    Box(Modifier.fillMaxSize().background(Neo.Mesa)) {

        // El fondo vivo va DETRAS de todo y no intercepta ni un toque: es
        // ambiente, no interfaz.
        ParticleField(Modifier.fillMaxSize())

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp)
                .verticalScroll(rememberScrollState()),
        ) {
        Text("NeoForge Android", style = MaterialTheme.typography.titleLarge, color = Neo.Texto)
        Text(
            "prueba de concepto - el motor de Forge sobre Android",
            style = MaterialTheme.typography.bodyMedium,
            color = Neo.TextoSuave,
        )

        Spacer(Modifier.height(20.dp))

        when (estado) {
            is EngineBoot.Estado.Parado -> {
                Panel {
                    Text(
                        "El motor no esta cargado.",
                        style = MaterialTheme.typography.bodyLarge,
                        color = Neo.Texto,
                    )
                    Spacer(Modifier.height(12.dp))
                    BotonGrande("Arrancar el motor", onPulsar = onArrancar)
                }
            }

            is EngineBoot.Estado.Cargando -> {
                Panel {
                    Text(
                        estado.que.ifBlank { "Cargando" },
                        style = MaterialTheme.typography.bodyLarge,
                        color = Neo.Texto,
                    )
                    Spacer(Modifier.height(12.dp))
                    if (estado.total > 0) {
                        LinearProgressIndicator(
                            progress = { estado.hecho.toFloat() / estado.total.toFloat() },
                            modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)),
                            color = Neo.Acento,
                            trackColor = Neo.Borde,
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "" + estado.hecho + " / " + estado.total,
                            style = MaterialTheme.typography.labelSmall,
                            color = Neo.TextoSuave,
                        )
                    } else {
                        LinearProgressIndicator(
                            modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)),
                            color = Neo.Acento,
                            trackColor = Neo.Borde,
                        )
                    }
                }
            }

            is EngineBoot.Estado.Listo -> {
                val r = estado.resumen
                Panel(borde = Neo.Valido) {
                    Text("Motor arrancado", style = MaterialTheme.typography.titleMedium, color = Neo.Valido)
                    Spacer(Modifier.height(12.dp))
                    Dato("Cartas unicas", miles(r.cartasUnicas))
                    Dato("Impresiones", miles(r.impresiones))
                    Dato("Ediciones", miles(r.ediciones))
                    Dato("Mazos de Commander", miles(r.mazosCommander))
                    if (r.segundos > 0) Dato("Ha tardado", conUnDecimal(r.segundos) + " s")
                    Spacer(Modifier.height(8.dp))
                    Text(
                        r.assetsDir,
                        style = MaterialTheme.typography.labelSmall,
                        color = Neo.TextoSuave,
                        fontFamily = FontFamily.Monospace,
                    )
                }

                Spacer(Modifier.height(16.dp))

                Panel {
                    Text(
                        "El modelo de hilos",
                        style = MaterialTheme.typography.titleMedium,
                        color = Neo.Texto,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "Lo unico que podia tumbar el proyecto. Llama a FThreads, " +
                            "que es la clase real del motor.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = Neo.TextoSuave,
                    )
                    Spacer(Modifier.height(12.dp))
                    if (comprobaciones.isEmpty()) {
                        BotonGrande("Comprobar los hilos", onPulsar = onComprobarHilos)
                    } else {
                        comprobaciones.forEach { c ->
                            Row(Modifier.fillMaxWidth().padding(vertical = 5.dp)) {
                                Text(
                                    if (c.bien) "OK  " else "MAL ",
                                    color = if (c.bien) Neo.Valido else Neo.Peligro,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontFamily = FontFamily.Monospace,
                                )
                                Column {
                                    Text(
                                        c.que,
                                        color = Neo.Texto,
                                        style = MaterialTheme.typography.bodyMedium,
                                    )
                                    Text(
                                        c.detalle,
                                        color = Neo.TextoSuave,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontFamily = FontFamily.Monospace,
                                    )
                                }
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        val fallos = comprobaciones.count { !it.bien }
                        Text(
                            if (fallos == 0) {
                                "Las " + comprobaciones.size + " pasan."
                            } else {
                                "" + fallos + " de " + comprobaciones.size + " fallan."
                            },
                            color = if (fallos == 0) Neo.Valido else Neo.Peligro,
                            style = MaterialTheme.typography.bodyLarge,
                        )
                    }
                }

                Spacer(Modifier.height(20.dp))

                // La puerta al juego.  No se entra solo al terminar de cargar
                // A PROPOSITO: esta pantalla es el unico sitio donde se ve si
                // el motor arranco bien y si los hilos aguantan, y saltarsela
                // en cuanto funciona es como se pierde el unico diagnostico
                // que hay cuando un dia deje de funcionar.
                BotonGrande(tr("Entrar"), onPulsar = onEntrar)
            }

            is EngineBoot.Estado.Fallo -> {
                Panel(borde = Neo.Peligro) {
                    Text(estado.mensaje, style = MaterialTheme.typography.titleMedium, color = Neo.Peligro)
                    Spacer(Modifier.height(10.dp))
                    Text(
                        estado.detalle,
                        style = MaterialTheme.typography.labelSmall,
                        color = Neo.TextoSuave,
                        fontFamily = FontFamily.Monospace,
                    )
                    Spacer(Modifier.height(12.dp))
                    BotonGrande(tr("Reintentar"), onPulsar = onArrancar)
                }
                }
            }
        Spacer(Modifier.height(16.dp))

        // EL DIALOGO DE ELEGIR, aqui y no en la mesa.
        //
        // Solo salta cuando hay un asiento humano, y hoy la unica partida que
        // se lanza es de IA contra IA: sin este boton, el paso 4 se quedaria
        // escrito y sin mirar hasta el paso 6.  Es la misma razon por la que
        // las comprobaciones de hilos estan en esta pantalla y no escondidas
        // en el registro.
        //
        // Y va FUERA del  when  a proposito: el dialogo no necesita el motor,
        // asi que se puede probar tambien cuando el arranque ha fallado - que
        // es justo cuando mas falta hace saber que partes siguen en pie.
        Panel {
            Text(
                "El dialogo de elegir",
                style = MaterialTheme.typography.titleMedium,
                color = Neo.Texto,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                "La pieza que separa mirar una partida de jugarla. Pregunta desde el " +
                    "hilo del motor y lo deja bloqueado hasta que contestes, igual que " +
                    "hara una carta de verdad.",
                style = MaterialTheme.typography.bodyMedium,
                color = Neo.TextoSuave,
            )
            Spacer(Modifier.height(12.dp))
            BotonPlano("Probar el dialogo", onPulsar = onProbarDialogo)
        }
        }
    }
}
