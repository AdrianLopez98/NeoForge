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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
 * UNA MONEDA QUE SE LANZA EN MITAD DE LA MESA (decision 291).  La misma del
 * escritorio (`forge.neo.ui.CoinFlip`): sube y gira ~650 ms, se queda 600 ms
 * con la cara que ha salido y se apaga.  Cara en oro, cruz en plata, para que
 * el resultado se vea sin leer la palabra.  No se puede tocar: la mesa sigue
 * respondiendo debajo.
 *
 * Gira de verdad (`rotationY`): siete medias vueltas, impar, asi que empieza
 * por la otra cara y acaba en la que ha salido.  La cara se decide por cuantas
 * medias vueltas lleva, y el texto se gira al reves cuando la moneda va de
 * espaldas para que no se lea en espejo.
 */
@Composable
fun MonedaQueCae(m: MatchHub.Moneda) {
    key(m.id) {
        val giro = remember { Animatable(0f) }
        val alto = remember { Animatable(0f) }
        val visible = remember { Animatable(0f) }
        LaunchedEffect(Unit) {
            visible.animateTo(1f, tween(150))
            coroutineScope {
                launch { giro.animateTo(180f * 7, tween(650, easing = FastOutSlowInEasing)) }
                launch {
                    alto.animateTo(1f, tween(300, easing = LinearOutSlowInEasing))
                    alto.animateTo(0f, tween(350, easing = FastOutLinearInEasing))
                }
            }
            delay(600)
            visible.animateTo(0f, tween(220))
            MatchHub.monedaCaida(m.id)
        }
        val medias = ((giro.value + 90f) / 180f).toInt()
        val muestraCara = if (medias % 2 == 0) !m.cara else m.cara
        val colores = if (muestraCara) listOf(Color(0xFFFFE3A3), Color(0xFFE0A63C), Color(0xFF9A6B1C))
        else listOf(Color(0xFFC9D2DD), Color(0xFF8D9AAB), Color(0xFF5E6B7C))
        val borde = if (muestraCara) Color(0xFFFFE9B8) else Color(0xFFDDE4EC)
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp),
                modifier = Modifier.graphicsLayer { alpha = visible.value },
            ) {
                Box(
                    Modifier
                        .size(84.dp)
                        .graphicsLayer {
                            rotationY = giro.value
                            translationY = -alto.value * 60.dp.toPx()
                            cameraDistance = 12f * density
                        }
                        .clip(CircleShape)
                        .background(Brush.radialGradient(colores))
                        .border(3.dp, borde, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        (if (muestraCara) m.palabraCara else m.palabraCruz).uppercase(),
                        color = Color(0xCC1E180C),
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp,
                        modifier = Modifier.graphicsLayer { rotationY = 180f * (medias % 2) },
                    )
                }
                if (m.texto.isNotBlank()) {
                    Text(
                        m.texto,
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
