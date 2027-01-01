package forge.neo.android.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

/**
 * LAS PIEZAS QUE SE REPITEN.
 *
 * Estan aqui y no dentro de cada pantalla por el motivo de siempre: dos
 * botones dibujados en dos ficheros distintos acaban con dos esquinas
 * distintas, y eso se ve.  Es la misma razon por la que el escritorio tiene una
 * hoja de estilos y no estilos en linea.
 *
 * Nada de esto usa los componentes de Material tal cual.  No es purismo: los
 * de Material traen sus propias medidas (56 dp de alto, ondas de tinta,
 * elevacion) que no se parecen a nada mas del juego, y pelearse con ellos sale
 * mas caro que dibujar un rectangulo con texto dentro.
 */

/**
 * El acuse de recibo de un toque: se hunde un poco.  120 ms, ni se piensa.
 * `internal` y no `private` desde que la usan los botones de Discord e itch.io
 * del menu (EnlacesDelMenu.kt): mejor compartirla que copiarla.
 */
@Composable
internal fun Modifier.hundir(pulsado: Boolean, cuanto: Float = 0.96f): Modifier {
    val escala by animateFloatAsState(
        targetValue = if (pulsado) cuanto else 1f,
        animationSpec = tween(120),
        label = "hundir",
    )
    return this.scale(escala)
}

/**
 * El boton que hace LA cosa de la pantalla.  Solo deberia haber uno a la vista:
 * es el principio 1 del escritorio (los botones que actuan viven en un sitio).
 */
@Composable
fun BotonGrande(
    texto: String,
    habilitado: Boolean = true,
    color: Color = Neo.Acento,
    /** Para darle un tamanyo desde fuera (la [Confirmacion], decision 563). */
    modifier: Modifier = Modifier,
    onPulsar: () -> Unit,
) {
    val interaccion = remember { MutableInteractionSource() }
    val pulsado by interaccion.collectIsPressedAsState()
    Box(
        modifier
            .hundir(pulsado && habilitado)
            .clip(RoundedCornerShape(8.dp))
            // Deshabilitado NO se pinta en gris plano: se pinta el mismo color
            // apagado.  Asi se sigue viendo que ES el boton de accion, y lo que
            // dice es "todavia no", no "esto es otra cosa".
            .background(if (habilitado) color else Mana.mezcla(color, 0.22f))
            .clickable(
                enabled = habilitado,
                interactionSource = interaccion,
                indication = null,
                onClick = onPulsar,
            )
            .padding(horizontal = 28.dp, vertical = 13.dp),
        contentAlignment = Alignment.Center,
    ) {
        TextoQueCabe(
            texto,
            color = if (habilitado) Neo.Mesa else Neo.TextoSuave,
            style = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.SemiBold),
        )
    }
}

/** El boton de "lo otro": volver, quitar el filtro, cancelar. */
@Composable
fun BotonPlano(
    texto: String, habilitado: Boolean = true, resaltado: Boolean = false,
    /** Para darle un tamanyo desde fuera (la [Confirmacion], decision 563). */
    modifier: Modifier = Modifier,
    onPulsar: () -> Unit,
) {
    val interaccion = remember { MutableInteractionSource() }
    val pulsado by interaccion.collectIsPressedAsState()
    Box(
        modifier
            .hundir(pulsado && habilitado)
            .clip(RoundedCornerShape(8.dp))
            // Resaltado = un interruptor encendido (el autovender de la carta
            // ampliada, decision 367): borde y fondo de acento.
            .background(if (resaltado) Neo.Acento.copy(alpha = 0.22f) else androidx.compose.ui.graphics.Color.Transparent)
            .border(1.dp, if (resaltado) Neo.Acento else if (habilitado) Neo.Borde else Mana.mezcla(Neo.Borde, 0.5f), RoundedCornerShape(8.dp))
            .clickable(
                enabled = habilitado,
                interactionSource = interaccion,
                indication = null,
                onClick = onPulsar,
            )
            .padding(horizontal = 14.dp, vertical = 9.dp),
        contentAlignment = Alignment.Center,
    ) {
        // Apagado se ve apagado, NO desaparece: un boton que va y viene hace
        // bailar la barra entera, y el dedo acaba pulsando donde ya no hay nada.
        TextoQueCabe(
            texto,
            color = if (resaltado) Neo.Texto else if (habilitado) Neo.TextoSuave else Mana.mezcla(Neo.TextoSuave, 0.45f),
            style = TextStyle(fontSize = 13.sp),
        )
    }
}

/**
 * UN FILTRO QUE SE ENCIENDE Y SE APAGA.  Pequenyo: van de diez en diez.
 *
 * No es un [BotonPlano] mas chico: un boton *hace* algo y se olvida, y esto
 * **se queda encendido**.  Por eso el estado se ve en el relleno de color y no
 * solo en el borde - con una fila de doce, un borde de 1 dp no se distingue de
 * un vistazo, que es justo lo unico que tiene que hacer un filtro.
 *
 * @param colorActivo el color del encendido.  Se le pasa el que signifique algo
 *   donde se use (la rareza, el color de mana); si no significa nada, el acento.
 */
@Composable
fun Chip(
    texto: String,
    activo: Boolean,
    colorActivo: Color = Neo.Acento,
    onPulsar: () -> Unit,
) {
    Box(
        Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(if (activo) colorActivo else Neo.Panel)
            .border(1.dp, if (activo) colorActivo else Neo.Borde, RoundedCornerShape(6.dp))
            .clickable(onClick = onPulsar)
            .padding(horizontal = 8.dp, vertical = 5.dp),
    ) {
        TextoQueCabe(
            texto,
            color = if (activo) Neo.Mesa else Neo.TextoSuave,
            style = TextStyle(fontSize = 11.sp, fontWeight = FontWeight.Medium),
        )
    }
}

/** Una tarjeta de contenido.  El fondo de todo lo que no es una carta. */
@Composable
fun Panel(
    modifier: Modifier = Modifier,
    borde: Color = Neo.Borde,
    contenido: @Composable ColumnScope.() -> Unit,
) {
    Box(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(Neo.Panel)
            .border(1.dp, borde, RoundedCornerShape(10.dp))
            .padding(18.dp),
    ) {
        Column(content = contenido)
    }
}

/** Etiqueta a la izquierda, numero a la derecha.  Para los resumenes. */
@Composable
fun Dato(etiqueta: String, valor: String) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 3.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(etiqueta, color = Neo.TextoSuave, style = MaterialTheme.typography.bodyMedium)
        Spacer(Modifier.width(16.dp))
        Text(
            valor,
            color = Neo.Texto,
            style = MaterialTheme.typography.bodyLarge,
            // Monoespaciada en los numeros y solo en los numeros: una columna
            // de cifras que baila al cambiar de digito se lee peor.
            fontFamily = FontFamily.Monospace,
        )
    }
}


/**
 * EL AVISO: lo que hay que decirle al jugador y que no cabe en un sitio fijo.
 *
 * Abajo del todo y centrado, encima de todo lo demas.  Se va solo a los cuatro
 * segundos, y tambien al tocarlo - las dos cosas, porque cuatro segundos es
 * poco si estas leyendo y mucho si ya lo has leido.
 *
 * No es un Snackbar de Material: aquel arrastra un Scaffold entero y un
 * SnackbarHostState, y lo que hace falta aqui es un rectangulo con texto.
 *
 * @param texto null lo apaga.  El temporizador va atado AL TEXTO, asi que un
 *   aviso nuevo reinicia la cuenta en vez de heredar lo que le quedaba al
 *   anterior - que es como un mensaje importante desaparece en medio segundo.
 */
@Composable
fun Aviso(texto: String?, onCerrar: () -> Unit) {
    if (texto == null) return

    LaunchedEffect(texto) {
        delay(4000)
        onCerrar()
    }

    val entrada by animateFloatAsState(
        targetValue = 1f,
        animationSpec = tween(200),
        label = "entrada",
    )

    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
        Box(
            Modifier
                .padding(bottom = 32.dp)
                .alpha(entrada)
                .clip(RoundedCornerShape(10.dp))
                .background(Neo.Panel)
                .border(1.dp, Neo.Aviso.copy(alpha = 0.55f), RoundedCornerShape(10.dp))
                .clickable(onClick = onCerrar)
                .padding(horizontal = 22.dp, vertical = 14.dp),
        ) {
            Text(texto, color = Neo.Texto, style = TextStyle(fontSize = 14.sp))
        }
    }
}

/** Numeros con puntos de millar.  33.239 se lee; 33239 hay que contarlo. */
fun miles(n: Int): String = String.format(java.util.Locale.US, "%,d", n).replace(',', '.')

fun conUnDecimal(v: Double): String = String.format(java.util.Locale.US, "%.1f", v)

/**
 * EL TEXTO DE UN BOTON O UNA CAJA: una linea, y si no cabe, MAS PEQUENYO.
 *
 * Con la interfaz en diez idiomas (decision 139) un rotulo mide lo que mide en
 * aleman o en ruso, no en castellano: "Experto" salia partido letra a letra en
 * el boton de la Quest, y eso en un idioma largo le pasaria a medio menu.  Se
 * encoge hasta 8 sp; por debajo ya no se lee, y ahi prefiere cortar con "...".
 */
@Composable
fun TextoQueCabe(
    texto: String,
    color: Color,
    style: TextStyle,
    modifier: Modifier = Modifier,
    minimo: androidx.compose.ui.unit.TextUnit = 8.sp,
) {
    val tope = if (style.fontSize.isSp) style.fontSize else 14.sp
    Text(
        texto,
        color = color,
        style = style,
        modifier = modifier,
        maxLines = 1,
        softWrap = false,
        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
        autoSize = androidx.compose.foundation.text.TextAutoSize.StepBased(
            minFontSize = minimo, maxFontSize = tope, stepSize = 0.5.sp,
        ),
    )
}

/**
 * EL TEXTO DE UN BOTON ESTRECHO, en uno o dos renglones (decision 808).
 *
 * La letra mas grande, hasta la de [style], con la que entra en el hueco sin
 * partir ninguna palabra: "Resolverlo / todo (3)".  No vale `autoSize` con dos
 * renglones: antes que bajar la letra corta la palabra ("Resolverl / o todo").
 * Chino, japones y coreano se parten por cualquier caracter, como siempre.
 */
@Composable
fun TextoEnDosRenglones(texto: String, color: Color, style: TextStyle, modifier: Modifier = Modifier) {
    val medidor = androidx.compose.ui.text.rememberTextMeasurer()
    androidx.compose.foundation.layout.BoxWithConstraints(modifier) {
        val ancho = constraints.maxWidth
        val alto = constraints.maxHeight
        val letra = androidx.compose.runtime.remember(texto, style, ancho, alto) {
            val palabras = if (texto.any { it.code >= 0x2E80 }) emptyList() else texto.split(' ')
            generateSequence(style.fontSize.value) { it - .5f }.takeWhile { it >= 8f }.firstOrNull { sp ->
                val estilo = style.copy(fontSize = sp.sp)
                palabras.none { medidor.measure(it, estilo, softWrap = false, maxLines = 1).size.width > ancho } &&
                    !medidor.measure(
                        texto, estilo, maxLines = 2,
                        constraints = androidx.compose.ui.unit.Constraints(maxWidth = ancho, maxHeight = alto),
                    ).hasVisualOverflow
            } ?: 8f
        }
        Text(
            texto, color = color, style = style.copy(fontSize = letra.sp), maxLines = 2,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
        )
    }
}
