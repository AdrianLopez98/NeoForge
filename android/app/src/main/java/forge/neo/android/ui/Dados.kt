package forge.neo.android.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import forge.neo.android.engine.MatchHub
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * UNOS DADOS QUE SE TIRAN EN MITAD DE LA MESA (decision 300).  Los mismos del
 * escritorio (`forge.neo.ui.DiceRoll`), hermanos de la moneda: ruedan ~800 ms
 * cambiando de numero cada vez mas despacio, caen en el que ha salido, se
 * quedan 700 ms y se apagan.  El maximo en oro y el 1 en rojo, para que se vea
 * sin leer.  No se pueden tocar: la mesa sigue respondiendo debajo.
 */
@Composable
fun DadosQueRuedan(d: MatchHub.Dados) {
    if (d.planar != null) {
        DadoPlanar(d, d.planar)
        return
    }
    key(d.id) {
        val giro = remember { Animatable(0f) }
        val alto = remember { Animatable(0f) }
        val visible = remember { Animatable(0f) }
        var caras by remember { mutableStateOf(d.resultados.map { 1 + (it % d.caras.coerceAtLeast(1)) }) }
        var caidos by remember { mutableStateOf(false) }
        LaunchedEffect(Unit) {
            visible.animateTo(1f, tween(150))
            coroutineScope {
                launch { giro.animateTo(1f, tween(800, easing = FastOutSlowInEasing)) }
                launch {
                    alto.animateTo(1f, tween(320, easing = LinearOutSlowInEasing))
                    alto.animateTo(0f, tween(480, easing = FastOutLinearInEasing))
                }
                launch {
                    // Nueve pasos, cada uno mas lento: el ultimo es el que ha salido.
                    for (paso in 0 until 9) {
                        delay(45L + paso * 12L)
                        caras = if (paso == 8) d.resultados
                        else d.resultados.map { 1 + kotlin.random.Random.nextInt(d.caras.coerceAtLeast(1)) }
                    }
                }
            }
            caidos = true
            delay(700)
            visible.animateTo(0f, tween(220))
            MatchHub.dadosCaidos(d.id)
        }
        val lado = if (d.resultados.size > 3) 58.dp else 74.dp
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp),
                modifier = Modifier.graphicsLayer { alpha = visible.value },
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    caras.forEachIndexed { i, valor ->
                        val maximo = caidos && d.caras > 1 && valor == d.caras
                        val minimo = caidos && d.caras > 1 && valor == 1
                        // Cada uno gira hacia un lado, para que no parezcan uno repetido.
                        val sentido = if (i % 2 == 0) -1f else 1f
                        Dado(valor, d.caras, maximo, minimo, d.resultados.size > 3,
                            Modifier.size(lado).graphicsLayer {
                                rotationZ = sentido * 540f * (1f - giro.value)
                                translationY = -alto.value * 54.dp.toPx()
                            })
                    }
                }
                if (d.texto.isNotBlank()) {
                    Text(
                        d.texto,
                        color = Neo.Texto,
                        fontWeight = FontWeight.Bold,
                        fontSize = 16.sp,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color(0xEB0F141C))
                            .padding(horizontal = 18.dp, vertical = 8.dp),
                    )
                }
            }
        }
    }
}

/** Un dado con su numero: en oro el maximo, en rojo el 1. */
@Composable
private fun Dado(valor: Int, caras: Int, maximo: Boolean, minimo: Boolean, pequenyo: Boolean, modifier: Modifier) {
    val colores = when {
        maximo -> listOf(Color(0xFFFFE3A3), Color(0xFFE0A63C))
        minimo -> listOf(Color(0xFFF2B4B1), Color(0xFFD9534F))
        else -> listOf(Color(0xFFF4EFE4), Color(0xFFD8D0BF))
    }
    Box(
        modifier
            .clip(RoundedCornerShape(14.dp))
            .background(Brush.linearGradient(colores))
            .border(2.dp, Color.White, RoundedCornerShape(14.dp)),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            "" + valor,
            color = Color(0xFF1B212A),
            fontWeight = FontWeight.Bold,
            fontSize = if (pequenyo) 24.sp else 30.sp,
        )
        // Que dado es, en la esquina: un 4 en un d20 no es un 4 en un d6.
        Text(
            "d" + caras,
            color = Color(0x8C1B212A),
            fontWeight = FontWeight.Bold,
            fontSize = 9.sp,
            modifier = Modifier.align(Alignment.BottomEnd).padding(end = 6.dp, bottom = 3.dp),
        )
    }
}

/**
 * Un dado que rueda, cae en [resultado] Y SE QUEDA: el de un evento de Rogue
 * Commander (decision 831), dentro de su dialogo.  [texto], que le toca a ese
 * numero, sale al caer; su sitio esta guardado desde el principio.
 */
@Composable
internal fun DadoQueSeQueda(caras: Int, resultado: Int, texto: String, modifier: Modifier = Modifier) {
    val giro = remember { Animatable(0f) }
    val alto = remember { Animatable(0f) }
    var valor by remember { mutableStateOf(1 + kotlin.random.Random.nextInt(caras.coerceAtLeast(1))) }
    var caido by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        coroutineScope {
            launch { giro.animateTo(1f, tween(800, easing = FastOutSlowInEasing)) }
            launch {
                alto.animateTo(1f, tween(320, easing = LinearOutSlowInEasing))
                alto.animateTo(0f, tween(480, easing = FastOutLinearInEasing))
            }
            launch {
                for (paso in 0 until 9) {
                    delay(45L + paso * 12L)
                    valor = if (paso == 8) resultado else 1 + kotlin.random.Random.nextInt(caras.coerceAtLeast(1))
                }
            }
        }
        caido = true
    }
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Dado(valor, caras, caido && resultado == caras, caido && resultado == 1, false,
            // Aire por arriba: el dado salta al rodar.
            Modifier.padding(top = 30.dp).size(74.dp).graphicsLayer {
                rotationZ = -540f * (1f - giro.value)
                translationY = -alto.value * 40.dp.toPx()
            })
        Text(texto, color = Neo.Texto, fontWeight = FontWeight.Bold, fontSize = 16.sp, textAlign = TextAlign.Center,
            modifier = Modifier.graphicsLayer { alpha = if (caido) 1f else 0f })
    }
}

/**
 * EL DADO PLANAR (decision 769), el de la caja de Planechase: oscuro e
 * iridiscente, cuatro caras en blanco, una de caos y una de viaje
 * (`forge.neo.match.PlanarDieArt`, del jar, como el escritorio:
 * `DiceRoll.rollPlanar`).  Rueda cambiando de cara cada vez mas despacio, cae
 * en la que ha salido, y al caer el viaje brilla en verde y el caos en ambar.
 * Debajo, que ha salido y que significa: era justo lo que no se entendia.
 */
@Composable
private fun DadoPlanar(d: MatchHub.Dados, salida: String) {
    key(d.id) {
        val giro = remember { Animatable(0f) }
        val alto = remember { Animatable(0f) }
        val visible = remember { Animatable(0f) }
        var cara by remember { mutableStateOf(forge.neo.match.PlanarDieArt.BLANK) }
        var caido by remember { mutableStateOf(false) }
        val sentido = remember { if (kotlin.random.Random.nextBoolean()) -1f else 1f }
        LaunchedEffect(Unit) {
            visible.animateTo(1f, tween(150))
            coroutineScope {
                launch { giro.animateTo(1f, tween(840, easing = FastOutSlowInEasing)) }
                launch {
                    alto.animateTo(1f, tween(330, easing = LinearOutSlowInEasing))
                    alto.animateTo(0f, tween(510, easing = FastOutLinearInEasing))
                }
                launch {
                    // Cada paso una cara distinta de la anterior: con cuatro en
                    // blanco, si no, el dado pareceria quieto.
                    for (paso in 0 until 9) {
                        delay(45L + paso * 12L)
                        cara = if (paso == 8) forge.neo.match.PlanarDieArt.face(salida) else {
                            var f: String
                            do {
                                f = forge.neo.match.PlanarDieArt.tumbling(kotlin.random.Random.nextInt(6))
                            } while (f == cara)
                            f
                        }
                    }
                }
            }
            caido = true
            delay(1100)
            visible.animateTo(0f, tween(220))
            MatchHub.dadosCaidos(d.id)
        }
        val forma = remember(cara) {
            forge.neo.match.PlanarDieArt.path(cara)?.let {
                runCatching { androidx.compose.ui.graphics.vector.PathParser().parsePathString(it).toPath() }.getOrNull()
            }
        }
        val brillo = when {
            !caido -> null
            cara == forge.neo.match.PlanarDieArt.PLANESWALK -> Color(0xFF8FE0AE)
            cara == forge.neo.match.PlanarDieArt.CHAOS -> Color(0xFFF2C877)
            else -> null
        }
        val lado = 84.dp
        val esquina = RoundedCornerShape(16.dp)
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp),
                modifier = Modifier.graphicsLayer { alpha = visible.value },
            ) {
                Box(
                    Modifier
                        .size(lado)
                        .graphicsLayer {
                            rotationZ = sentido * 540f * (1f - giro.value)
                            translationY = -alto.value * 54.dp.toPx()
                        }
                        .then(
                            if (brillo != null) Modifier.shadow(18.dp, esquina, ambientColor = brillo, spotColor = brillo)
                            else Modifier
                        )
                        .clip(esquina)
                        .drawBehind {
                            // La base, y encima las manchas de color: azul, verde y cian.
                            drawRect(Brush.linearGradient(listOf(Color(0xFF164A5C), Color(0xFF0C2430))))
                            fun mancha(cx: Float, cy: Float, r: Float, c: Color) = drawRect(
                                Brush.radialGradient(listOf(c, c.copy(alpha = 0f)),
                                    center = androidx.compose.ui.geometry.Offset(size.width * cx, size.height * cy),
                                    radius = size.minDimension * r))
                            mancha(.18f, .30f, .70f, Color(0xFF2F8CFF))
                            mancha(.85f, .25f, .60f, Color(0xF23EE39A))
                            mancha(.60f, .90f, .55f, Color(0xD929C5D6))
                            mancha(.50f, .52f, .38f, Color(0xBF0C2434))
                            mancha(.30f, .22f, .45f, Color(0x38FFFFFF))
                            val p = forma ?: return@drawBehind
                            val k = size.minDimension * .84f / 100f
                            val margen = (size.minDimension - 100f * k) / 2f
                            translate(margen, margen) {
                                scale(k, k, pivot = androidx.compose.ui.geometry.Offset.Zero) {
                                    // Un relieve: el simbolo claro desplazado, y el negro encima.
                                    translate(1.2f, 1.2f) { drawPath(p, Color(0x8CA0DCFF)) }
                                    drawPath(p, Color(0xFF07090C))
                                }
                            }
                        }
                        .border(if (brillo != null) 2.5.dp else 1.5.dp, brillo ?: Color(0xA6C8F0FF), esquina),
                )
                if (d.texto.isNotBlank()) {
                    Text(
                        if (d.explicacion.isBlank()) d.texto else d.texto + "\n" + d.explicacion,
                        color = Neo.Texto,
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .padding(horizontal = 24.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color(0xEB0F141C))
                            .padding(horizontal = 18.dp, vertical = 8.dp),
                    )
                }
            }
        }
    }
}
