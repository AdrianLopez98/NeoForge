package forge.neo.android.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text

/**
 * LAS PASTILLAS DE MANA.
 *
 * El motor entrega el coste como texto: {2}{B}{G}.  Es el
 * ManaCost.getSimpleString() de forge-core, y ese formato no va a cambiar
 * porque es el que se guarda en los ficheros de carta.
 *
 * Por que se dibujan y no se usa la fuente de simbolos de Forge: las hojas de
 * Forge traen los simbolos como imagenes sueltas, y cargar veinte PNG por carta
 * para pintar tres circulos es tirar memoria y fotogramas.  Un circulo con una
 * letra es exactamente lo mismo a este tamanyo, escala a cualquier densidad de
 * pantalla y no depende de que los recursos esten puestos.
 *
 * El respaldo importa: si llega un simbolo raro (hibrido, phyrexiano, X), se
 * pinta la pastilla en acero con el texto que sea, en vez de tragarselo.  Falla
 * ruidoso, nunca en silencio - aunque aqui "ruidoso" sea solo verlo gris.
 */

/** Un trozo del coste ya troceado: "2", "B", "W/U", "X"... */
private data class Simbolo(val texto: String, val mascara: Int, val generico: Boolean)

/**
 * Trocea "{2}{B}{G}" en simbolos.  Tolerante a proposito: lo que no reconoce lo
 * deja pasar como texto, que es mejor que perderlo.
 */
private fun trocear(coste: String): List<Simbolo> {
    if (coste.isBlank() || coste == "no cost") return emptyList()
    val fuera = mutableListOf<Simbolo>()
    var i = 0
    while (i < coste.length) {
        val abre = coste.indexOf('{', i)
        if (abre < 0) break
        val cierra = coste.indexOf('}', abre)
        if (cierra < 0) break
        val dentro = coste.substring(abre + 1, cierra)
        // Un simbolo raro ({C/W}, {W/P}, {2/U}) se pinta con el PRIMER color
        // que lleve dentro, no en acero.  No es exacto - un hibrido son dos
        // colores - pero de un vistazo situa la carta en su familia, que es
        // para lo que se mira el coste en una rejilla.  El detalle exacto se
        // lee en el zoom, que es donde hay sitio para leerlo.
        val mascara = dentro.uppercase().firstNotNullOfOrNull { c ->
            when (c) {
                'W' -> Mana.BLANCO
                'U' -> Mana.AZUL
                'B' -> Mana.NEGRO
                'R' -> Mana.ROJO
                'G' -> Mana.VERDE
                else -> null
            }
        } ?: 0
        // Generico es lo que es un numero.  Se pinta distinto porque no es un
        // color: es "cualquier cosa", y eso el jugador lo lee de un vistazo.
        val generico = dentro.toIntOrNull() != null
        fuera += Simbolo(dentro, mascara, generico)
        i = cierra + 1
    }
    return fuera
}

/**
 * El coste de mana de una carta.
 *
 * @param coste tal cual lo da  card.getRules().getManaCost().toString()
 * @param tamano el diametro de cada pastilla.  16.dp es lo minimo legible en
 *   una tablet a un brazo de distancia; por debajo se convierte en confeti.
 */
@Composable
fun CosteDeMana(coste: String, modifier: Modifier = Modifier, tamano: Dp = 16.dp) {
    val simbolos = remember(coste) { trocear(coste) }
    if (simbolos.isEmpty()) return
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(tamano * 0.16f),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        simbolos.forEach { s -> Pastilla(s, tamano) }
    }
}

/**
 * Las pastillas de una identidad de color, sin coste: los colores del mazo.
 * Cuando no hay ninguno se pinta una sola de incoloro, porque una fila vacia
 * donde deberia haber colores parece que falta algo por cargar.
 */
@Composable
fun IdentidadDeColor(mascara: Int, modifier: Modifier = Modifier, tamano: Dp = 14.dp) {
    val presentes = remember(mascara) { Mana.ORDEN.filter { mascara and it != 0 } }
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(tamano * 0.18f),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (presentes.isEmpty()) {
            Pastilla(Simbolo("C", 0, false), tamano)
        } else {
            presentes.forEach { m -> Pastilla(Simbolo(Mana.letra(m), m, false), tamano) }
        }
    }
}

/**
 * UNA pastilla suelta y grande, sin coste alrededor.
 *
 * Existe para el dialogo de repartir: cuando lo que hay que repartir son
 * COLORES (que mana produce una tierra de filtro), la fila no es una carta ni
 * un jugador, y un color se reconoce por su pastilla mucho antes que por la
 * palabra "rojo".  Se reutiliza la misma pastilla del coste para que un {R} de
 * un coste y un {R} de un reparto sean el mismo circulo, no dos parecidos.
 */
@Composable
fun PastillaSuelta(mascara: Int, modifier: Modifier = Modifier, tamano: Dp = 44.dp) {
    Box(modifier) { Pastilla(Simbolo(Mana.letra(mascara), mascara, false), tamano) }
}

@Composable
private fun Pastilla(s: Simbolo, tamano: Dp, forma: Shape = CircleShape) {
    // EL SIMBOLO DE FORGE (decision 639; itch.io, 06-11-2026), si esta puesto y
    // Forge lo dibuja.  Si no, la pastilla de siempre, con su letra.
    val icono = IconosDeMana.de(s.texto)
    if (icono != null) {
        androidx.compose.foundation.Image(
            icono, contentDescription = s.texto,
            modifier = Modifier.size(tamano),
            filterQuality = androidx.compose.ui.graphics.FilterQuality.High,
        )
        return
    }
    // El generico va en pergamino apagado y el color en su color.  Y la tinta
    // es SIEMPRE la mesa: letra oscura sobre pastilla clara se lee a cualquier
    // tamanyo, que es lo que hace Magic desde siempre y por lo mismo.
    val fondo = if (s.generico) Color(0xFFCBBFA8) else Mana.color(s.mascara)
    Box(
        modifier = Modifier
            .size(tamano)
            .clip(forma)
            .background(fondo),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = s.texto,
            color = Neo.Mesa,
            maxLines = 1,
            style = TextStyle(
                // Los simbolos raros - hibridos {C/W}, phyrexianos {W/P} - traen
                // tres o cuatro caracteres donde los normales traen uno, y a
                // tamanyo fijo se salian de la pastilla.  Se encoge con la
                // longitud: ilegible pero redondo es mejor que legible y roto,
                // y el sitio donde esas cartas se leen de verdad es el zoom.
                fontSize = (tamano.value * when (s.texto.length) {
                    1 -> 0.62f
                    2 -> 0.48f
                    else -> 0.34f
                }).sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.SansSerif,
            ),
        )
    }
}

/**
 * LOS SIMBOLOS DE MANA DE FORGE, recortados de sus hojas (decision 639; itch.io,
 * 06-11-2026: *"show the actual mana symbols instead of {U}"*).  Cuales y donde
 * lo dice `forge.neo.card.ManaSymbols` del jar, igual que el escritorio; aqui
 * solo se recorta con Bitmap.  Se cachean los BITMAPS, una vez por simbolo.
 * Null si el ajuste esta apagado o Forge no lo dibuja: entonces la pastilla o
 * el texto de siempre.
 */
internal object IconosDeMana {
    private val hojas = java.util.concurrent.ConcurrentHashMap<String, java.util.Optional<android.graphics.Bitmap>>()
    private val iconos = java.util.concurrent.ConcurrentHashMap<String, java.util.Optional<androidx.compose.ui.graphics.ImageBitmap>>()

    fun encendido(): Boolean = runCatching { forge.neo.card.ManaSymbols.enabled() }.getOrDefault(false)

    fun de(simbolo: String): androidx.compose.ui.graphics.ImageBitmap? {
        if (!encendido()) return null
        return de(runCatching { forge.neo.card.ManaSymbols.cell(simbolo) }.getOrNull())
    }

    fun de(celda: forge.neo.card.ManaSymbols.Cell?): androidx.compose.ui.graphics.ImageBitmap? {
        if (celda == null) return null
        return iconos.getOrPut(celda.key()) {
            java.util.Optional.ofNullable(runCatching {
                val hoja = hojas.getOrPut(celda.file.absolutePath) {
                    java.util.Optional.ofNullable(android.graphics.BitmapFactory.decodeFile(celda.file.absolutePath))
                }.orElse(null) ?: return@runCatching null
                if (celda.x + celda.w > hoja.width || celda.y + celda.h > hoja.height) return@runCatching null
                android.graphics.Bitmap.createBitmap(hoja, celda.x, celda.y, celda.w, celda.h)
                    .asImageBitmap()
            }.getOrNull())
        }.orElse(null)
    }
}

/**
 * Un TEXTO DE REGLAS con los simbolos de mana dentro ({T}, {2}{U}...), del
 * tamanyo de la letra.  Sin el ajuste, o sin simbolos que Forge dibuje, el
 * `Text` de siempre.
 */
@Composable
internal fun TextoConMana(
    texto: String,
    color: Color,
    style: TextStyle,
    modifier: Modifier = Modifier,
    overflow: androidx.compose.ui.text.style.TextOverflow = androidx.compose.ui.text.style.TextOverflow.Clip,
    maxLines: Int = Int.MAX_VALUE,
    onTextLayout: (androidx.compose.ui.text.TextLayoutResult) -> Unit = {},
) {
    val piezas = remember(texto) {
        if (IconosDeMana.encendido()) runCatching { forge.neo.card.ManaSymbols.split(texto) }.getOrDefault(emptyList())
        else emptyList()
    }
    if (piezas.none { it.symbol != null }) {
        Text(texto, color = color, style = style, modifier = modifier, overflow = overflow, maxLines = maxLines,
            onTextLayout = onTextLayout)
        return
    }
    val lado = (style.fontSize.value * 1.05f).sp
    val dentro = HashMap<String, androidx.compose.foundation.text.InlineTextContent>()
    val anotado = androidx.compose.ui.text.buildAnnotatedString {
        piezas.forEach { p ->
            val icono = p.symbol?.let { IconosDeMana.de(it) }
            if (icono != null) {
                val id = p.symbol.key()
                appendInlineContent(id, p.text)
                dentro.getOrPut(id) {
                    androidx.compose.foundation.text.InlineTextContent(
                        androidx.compose.ui.text.Placeholder(lado, lado,
                            androidx.compose.ui.text.PlaceholderVerticalAlign.TextCenter),
                    ) {
                        androidx.compose.foundation.Image(icono, contentDescription = p.text,
                            modifier = Modifier.fillMaxSize(),
                            filterQuality = androidx.compose.ui.graphics.FilterQuality.High)
                    }
                }
            } else {
                append(p.text)
            }
        }
    }
    Text(anotado, color = color, style = style, modifier = modifier, overflow = overflow,
        maxLines = maxLines, inlineContent = dentro, onTextLayout = onTextLayout)
}
