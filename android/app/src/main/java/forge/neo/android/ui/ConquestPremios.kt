package forge.neo.android.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import forge.gamemodes.planarconquest.ConquestEvent.ChaosWheelOutcome
import forge.neo.NeoText
import forge.neo.android.engine.ConquestBridge
import forge.neo.android.engine.ConquestBridge.Premio
import forge.neo.conquest.ConquestWheel
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * LO QUE TE LLEVAS DE UNA BATALLA (decision 870), encima del mapa y de uno en
 * uno, en el orden del escritorio (`ConquestRewards`): el comandante de la region,
 * la Rueda del Caos, los sobres y la batalla del caos.  YA esta todo dado y
 * guardado: si se cierra la app a medias no se pierde nada (salvo el caos, que
 * es una invitacion).
 */
@Composable
internal fun ConquestPremio(p: Premio) = key(p) {
    val seguir = { ConquestBridge.siguientePremio() }
    when (p) {
        is Premio.Sobre -> SobreAbierto(p.abierto, onCerrar = seguir, resumen = p.nota)
        is Premio.Rueda -> Rueda(p, seguir)
        is Premio.Comandante -> CuadroDeConquista {
            Titulo(NeoText.get("conquest.won.region"))
            CardFace(p.carta, Modifier.width(if (LocalPantallaCorta.current) 116.dp else 210.dp).clickable { Zoom.mostrar(p.carta) })
            Explica(NeoText.get("conquest.won.region.text", p.carta.nombre))
            BotonGrande(NeoText.get("rogue.ok"), onPulsar = seguir)
        }
        is Premio.TodosLosPlanos -> CuadroDeConquista {
            Titulo(NeoText.get("conquest.won.all"))
            Explica(NeoText.get("conquest.won.all.text"))
            BotonGrande(NeoText.get("rogue.ok"), onPulsar = seguir)
        }
        is Premio.Caos -> CuadroDeConquista {
            Titulo(NeoText.get("conquest.chaos"))
            Explica(NeoText.get("conquest.chaos.text"))
            Explica(NeoText.get("conquest.format.none.desc"))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                BotonPlano(NeoText.get("conquest.chaos.no"), onPulsar = seguir)
                BotonGrande(NeoText.get("conquest.fight")) { ConquestBridge.aceptarElCaos() }
            }
        }
    }
}

@Composable
private fun Titulo(texto: String) {
    Text(texto, color = Neo.Texto, textAlign = TextAlign.Center, style = TextStyle(fontSize = 20.sp, fontWeight = FontWeight.Bold))
    Spacer(Modifier.height(12.dp))
}

@Composable
private fun Explica(texto: String) {
    Text(texto, color = Color(0xFFC6D0DD), textAlign = TextAlign.Center, style = TextStyle(fontSize = 14.sp, lineHeight = 19.sp),
        modifier = Modifier.heightIn(min = 20.dp))
    Spacer(Modifier.height(14.dp))
}

// ----------------------------------------------------------------------
// La rueda
// ----------------------------------------------------------------------

@Composable
private fun Rueda(p: Premio.Rueda, seguir: () -> Unit) {
    val destino = remember { ConquestWheel.rotationFor(p.salida).toFloat() }
    val giro = remember { Animatable(0f) }
    // 0 quieta, 1 girando, 2 parada.
    var como by remember { mutableIntStateOf(0) }
    val hilo = rememberCoroutineScope()
    var trabajo by remember { androidx.compose.runtime.mutableStateOf<Job?>(null) }
    val pulsar: () -> Unit = {
        when (como) {
            0 -> {
                como = 1
                runCatching { forge.sound.SoundSystem.instance.play(forge.sound.SoundEffectType.RollDie, true) }
                trabajo = hilo.launch {
                    giro.animateTo(360f * 4 + destino, tween(3000, easing = CubicBezierEasing(0.12f, 0.7f, 0.2f, 1f)))
                    como = 2
                }
            }
            // El mismo boton la para ya: no hay que esperar a que acabe (principio 7).
            1 -> {
                trabajo?.cancel()
                hilo.launch { giro.snapTo(destino) }
                como = 2
            }
            else -> seguir()
        }
    }
    val titulo = NeoText.get(if (p.primera) "conquest.won.first" else "conquest.won.again")
    val abajo: @Composable () -> Unit = {
        Text(if (como == 2) p.texto else NeoText.get("conquest.wheel.hint"),
            color = if (como == 2) IconosDeConquista.EMBLEMAS else Color(0xFFC6D0DD), textAlign = TextAlign.Center,
            style = TextStyle(fontSize = 15.sp, fontWeight = if (como == 2) FontWeight.Bold else FontWeight.Normal),
            modifier = Modifier.heightIn(min = 40.dp))
        Spacer(Modifier.height(10.dp))
        BotonGrande(NeoText.get(when (como) {
            0 -> "conquest.wheel.spin"
            1 -> "conquest.wheel.skip"
            else -> "conquest.wheel.continue"
        }), onPulsar = pulsar)
    }
    if (LocalPantallaCorta.current) {
        CuadroDeConquista(620.dp) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Disco(giro, 250)
                Spacer(Modifier.width(24.dp))
                // Ancho fijo: si no, el cuadro cambia de tamano al salir el premio.
                Column(Modifier.width(250.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Titulo(titulo)
                    abajo()
                }
            }
        }
    } else {
        CuadroDeConquista {
            Titulo(titulo)
            Disco(giro, 300)
            Spacer(Modifier.height(12.dp))
            abajo()
        }
    }
}

@Composable
private fun Disco(giro: Animatable<Float, *>, lado: Int) {
    val medidor = rememberTextMeasurer()
    Box(Modifier.size(lado.dp, (lado * 1.04f).dp), contentAlignment = Alignment.BottomCenter) {
        // Girar la capa y no el dibujo: solo se pinta una vez.  Un Canvas no se
        // espeja en arabe, asi que cae donde dice en todos los idiomas.
        Canvas(Modifier.size(lado.dp).graphicsLayer { rotationZ = giro.value }) { disco(medidor) }
        Canvas(Modifier.fillMaxSize()) {
            val r = size.width / 2
            val flecha = Path().apply {
                moveTo(r - r * 0.09f, 0f)
                lineTo(r + r * 0.09f, 0f)
                lineTo(r, r * 0.21f)
                close()
            }
            drawPath(flecha, Color(0xFFF4F6FA))
            drawPath(flecha, Color(0xFF10151C), style = Stroke(1.5.dp.toPx()))
        }
    }
}

private fun colorDe(o: ChaosWheelOutcome): Color = when (o) {
    ChaosWheelOutcome.BOOSTER -> Color(0xFF2C4A3C)
    ChaosWheelOutcome.DOUBLE_BOOSTER -> Color(0xFF37694F)
    ChaosWheelOutcome.SHARDS -> Color(0xFF234458)
    ChaosWheelOutcome.DOUBLE_SHARDS -> Color(0xFF2D6180)
    ChaosWheelOutcome.PLANESWALK -> Color(0xFF6B5320)
    else -> Color(0xFF6B2F3B)
}

private fun DrawScope.disco(medidor: TextMeasurer) {
    val r = size.width / 2 - 3.dp.toPx()
    val medio = Offset(size.width / 2, size.height / 2)
    val grados = ConquestWheel.DEGREES.toFloat()
    ConquestWheel.SPOTS.forEachIndexed { i, o ->
        val centro = ConquestWheel.centre(i).toFloat()
        val desde = centro - 90f - grados / 2
        val caja = Offset(medio.x - r, medio.y - r)
        drawArc(colorDe(o), desde, grados, true, caja, Size(2 * r, 2 * r))
        drawArc(Color(0xFF10151C), desde, grados, true, caja, Size(2 * r, 2 * r), style = Stroke(2.dp.toPx()))
        val dibujo = when (o) {
            ChaosWheelOutcome.BOOSTER, ChaosWheelOutcome.DOUBLE_BOOSTER -> IconosDeConquista.SOBRE
            ChaosWheelOutcome.SHARDS, ChaosWheelOutcome.DOUBLE_SHARDS -> IconosDeConquista.GEMA
            ChaosWheelOutcome.PLANESWALK -> IconosDeConquista.EMBLEMA
            else -> IconosDeConquista.CAOS
        }
        val doble = o == ChaosWheelOutcome.DOUBLE_BOOSTER || o == ChaosWheelOutcome.DOUBLE_SHARDS
        rotate(centro, medio) {
            val lado = r * 0.24f
            translate(medio.x - lado / 2, medio.y - r * (if (doble) 0.84f else 0.78f)) { icono(dibujo, lado, Color(0xFFF1F4F8), 0.9f) }
            if (doble) {
                val t = medidor.measure("x2", TextStyle(fontSize = (r * 0.12f).toSp(), fontWeight = FontWeight.Bold, color = Color.White))
                drawText(t, topLeft = Offset(medio.x - t.size.width / 2, medio.y - r * 0.56f))
            }
        }
    }
    drawCircle(Color(0xFFA98A3E), r, medio, style = Stroke(4.dp.toPx()))
    drawCircle(Color(0xFF1B212A), r * 0.16f, medio)
    drawCircle(Color(0xFFA98A3E), r * 0.16f, medio, style = Stroke(2.5.dp.toPx()))
}
