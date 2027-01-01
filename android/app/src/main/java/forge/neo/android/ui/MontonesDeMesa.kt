package forge.neo.android.ui

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * BIBLIOTECA, CEMENTERIO Y EXILIO, EN LA MESA (decisiones 135 y 142).
 *
 * Cada mitad de la mesa lleva en su canto izquierdo **tres montones**, donde
 * los pone Arena y junto a la zona de mando.
 *
 * **Van BOCA ABAJO, como en el PC** (`ZonePile`, decision 142).  La 135 los
 * hizo con la carta de arriba del cementerio y del exilio destapada, y jugando
 * se pidio lo contrario: *"que exilio y cementerio salgan boca abajo, que se
 * puedan consultar pero por defecto boca abajo, y que en biblioteca desde
 * fuera se pueda ver el numero que te queda"*.  Una carta en miniatura de 40 dp
 * no se lee, y lo que se mira de un vistazo es **cuantas hay**; el contenido se
 * consulta tocando el monton, que abre la zona en grande.
 *
 * - **El numero va grande y en el centro**, como en el PC.  Con la cuenta en
 *   una pastilla de 10 sp al pie, lo que te quedaba en la biblioteca no se leia.
 * - **Una segunda carta asoma detras** cuando hay mas de una: es lo que hace
 *   que se lea como monton y no como una carta suelta.
 * - **El icono dice que zona es**, porque aqui no cabe el rotulo del PC.
 * - **La biblioteca destapa su carta de arriba solo si el motor deja verla**
 *   (Bolas's Citadel, Future Sight): la decide `mayView`, como en el PC, y el
 *   numero se va entonces a la esquina para no tapar el nombre.
 * - **Lo que se puede jugar desde ahi late en verde**: Gravecrawler o un
 *   flashback en el cementerio, una aventura en el exilio, la de arriba con
 *   Citadel.  Tocar el monton abre la zona y ahi se lanza (decisiones 32 y 117).
 * - Revivir (Unearth, Reanimate) no pasa por aqui: el motor abre el visor de la
 *   zona el solo para que elijas el objetivo (decision 28).
 *
 * El orden sigue el de la mesa: la biblioteca pegada a tu borde (abajo en tu
 * mitad, arriba en la del rival) y el exilio hacia la linea de combate.
 */
@Composable
internal fun ColumnaDeMontones(
    j: PlayerSnapshot,
    superior: Boolean,
    soloArte: Boolean,
    onAbrirZona: (Int, String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val bibJugable = "Library" in j.zonasConJugable
    // LA FUNDA DEL DORSO (decision 136): la tuya de Personalizar, y la del
    // rival la que le reparte el motor - igual que el PC.  Se busca fuera del
    // hilo de interfaz: la primera vez hay que mirar las hojas de sprites.
    val idTuyo = Personalizacion.enUso(Personalizacion.Tipo.FUNDA)
    val funda by androidx.compose.runtime.produceState<Personalizacion.Opcion?>(null, j.esLocal, idTuyo, j.funda, j.fundaId) {
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            if (j.esLocal) Personalizacion.opcionDe(Personalizacion.Tipo.FUNDA, idTuyo)
            else j.fundaId?.let { Personalizacion.opcionDe(Personalizacion.Tipo.FUNDA, it) }
                ?: Personalizacion.fundaDeRival(j.funda)
        }
    }
    val montones = listOf(
        Monton("Exile", tr("Exilio"), j.exilio, null, "Exile" in j.zonasConJugable, j.exilio > 0),
        Monton("Graveyard", tr("Cementerio"), j.cementerio, null,
            "Graveyard" in j.zonasConJugable, j.cementerio > 0),
        Monton("Library", tr("Biblioteca"), j.biblioteca, j.cimaBiblioteca, bibJugable, bibJugable),
    ).let { if (superior) it.reversed() else it }

    Column(
        modifier.padding(end = 4.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        montones.forEach { m ->
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                MontonDeMesa(m, superior, soloArte, funda) { onAbrirZona(j.id, m.zona) }
            }
        }
    }
}

private data class Monton(
    val zona: String,
    val nombre: String,
    val n: Int,
    /** La carta destapada: solo la de arriba de la biblioteca, y solo con permiso del motor. */
    val cima: CardOnTable?,
    val jugable: Boolean,
    val activa: Boolean,
)

@Composable
private fun MontonDeMesa(
    m: Monton,
    superior: Boolean,
    soloArte: Boolean,
    funda: Personalizacion.Opcion?,
    onTocar: () -> Unit,
) {
    val forma = RoundedCornerShape(5.dp)
    // El latido de lo jugable: el mismo que el de las cartas elegibles de la
    // mesa, porque dice lo mismo - "de aqui se puede sacar algo".  Solo con
    // algo jugable dentro; en reposo no se anima nada (regla de bateria, 7.1).
    val latido = if (m.jugable) {
        val t = rememberInfiniteTransition(label = "monton")
        val v by t.animateFloat(0.35f, 1f, infiniteRepeatable(tween(900), RepeatMode.Reverse), label = "l")
        v
    } else 0f

    BoxWithConstraints(
        Modifier
            // Lo que quepa del hueco, a lo ancho O a lo alto (decision 336):
            // con fillMaxHeight mandaba el alto, y en vertical el monton salia
            // mas ancho que su columna y se cortaba por el borde de la pantalla.
            .aspectRatio(5f / 7f)
            .semantics {
                contentDescription = tr("{0}: {1} cartas", m.nombre, m.n) +
                    if (m.jugable) tr(", con cartas jugables") else ""
            },
    ) {
        if (m.n == 0) {
            Hueco(m.zona, forma)
            return@BoxWithConstraints
        }
        // La carta de detras asoma arriba a la derecha, como la sombra del
        // `ZonePile` del PC.  Con una sola carta no hay monton que sugerir.
        val asoma = if (m.n > 1) (maxWidth * 0.08f).coerceIn(2.dp, 4.dp) else 0.dp
        if (asoma > 0.dp) Box(
            Modifier
                .fillMaxSize()
                .padding(start = asoma, bottom = asoma)
                .clip(forma)
                .background(Color(0xFF0E1218))
                .border(1.dp, Color(0xB3000000), forma),
        )
        val carta = Modifier
            .fillMaxSize()
            .padding(end = asoma, top = asoma)
        when {
            m.cima != null -> CardMini(
                // De lectura: sin fuerza ni estado.  Tocarla abre la zona, como
                // en el PC - lanzarla desde aqui pagando vidas con Citadel seria
                // demasiado facil de hacer sin querer.
                m.cima.copy(atacando = false, bloqueando = false, seleccionable = false,
                    esCriatura = false, contadores = emptyList(), combate = emptyList()),
                haciaArriba = superior,
                arrastrable = false,
                onTocar = { if (m.activa) onTocar() },
                onSoltar = {},
                soloArte = soloArte,
                anotarPosicion = false,
                modifier = carta,
            )
            m.zona == "Library" -> DorsoConFunda(funda, forma,
                carta.clickable(enabled = m.activa, onClick = onTocar))
            else -> DorsoDeZona(forma, carta.clickable(enabled = m.activa, onClick = onTocar))
        }

        val color = if (m.jugable) Color(0xFFBEE7FF) else Neo.Texto
        if (m.cima != null) {
            // Con la carta destapada el numero se va a la esquina: en el centro
            // tapa justo el nombre que se ha destapado para leer (lo mismo que
            // `ZonePile.placeCount` en el PC).
            Text(
                "" + m.n, color = color, fontSize = 10.sp, fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace, maxLines = 1, lineHeight = 11.sp,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = asoma + 2.dp, bottom = 2.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(Color(0xF00A0E14))
                    .padding(horizontal = 3.dp),
            )
        } else {
            // El icono arriba y el numero grande en el centro.  La pastilla
            // oscura detras es por las fundas: sobre una ilustracion clara un
            // numero blanco con sombra no se leia.
            val lado = maxWidth - asoma
            val cifra = (lado.value * if (m.n >= 100) 0.28f else 0.36f).coerceIn(10f, 22f)
            Column(
                Modifier
                    .fillMaxSize()
                    .padding(end = asoma, top = asoma),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Canvas(Modifier.size((lado * 0.26f).coerceIn(8.dp, 14.dp))) { iconoDeZona(m.zona, color) }
                Text(
                    "" + m.n, color = color, fontSize = cifra.sp, fontWeight = FontWeight.Bold,
                    maxLines = 1, lineHeight = (cifra * 1.1f).sp,
                    style = TextStyle(shadow = Shadow(Color.Black, Offset(0f, 1f), 4f)),
                    modifier = Modifier
                        .padding(top = 1.dp)
                        .clip(RoundedCornerShape(50))
                        .background(Color(0x990A0E14))
                        .padding(horizontal = 3.dp),
                )
            }
        }

        if (m.jugable) Box(
            Modifier
                .fillMaxSize()
                .padding(end = asoma, top = asoma)
                .border(2.dp, Neo.Valido.copy(alpha = latido), forma),
        )
    }
}

/**
 * El dorso de cementerio y exilio: el de las pilas del PC en la mesa
 * (`.table-root .zone-pile-face`: gris azulado con filo dorado).  No lleva la
 * funda a proposito: con los tres montones iguales solo el icono los
 * distinguiria, y la funda es lo que dice "esto es tu biblioteca".
 */
@Composable
private fun DorsoDeZona(forma: RoundedCornerShape, modifier: Modifier) {
    Box(
        modifier
            .clip(forma)
            .background(Brush.verticalGradient(listOf(Color(0xFF39404B), Color(0xFF181F2B))))
            .border(1.dp, Color(0xFFAC8A56), forma),
    )
}

/** El dorso con la funda puesta, o el clasico si no hay o aun no ha cargado. */
@Composable
internal fun DorsoConFunda(funda: Personalizacion.Opcion?, forma: RoundedCornerShape, modifier: Modifier) {
    val img = imagenDeOpcion(funda, 360)
    if (img == null) {
        Dorso(forma, modifier)
        return
    }
    androidx.compose.foundation.Image(
        img, contentDescription = null,
        modifier = modifier.clip(forma).border(1.dp, Color(0x66000000), forma),
        contentScale = androidx.compose.ui.layout.ContentScale.Crop,
    )
}

/** El dorso de la biblioteca, dibujado: el ovalo de Magic sobre fondo oscuro. */
@Composable
internal fun Dorso(forma: RoundedCornerShape, modifier: Modifier) {
    Box(
        modifier
            .clip(forma)
            .background(Brush.verticalGradient(listOf(Color(0xFF3A2A1E), Color(0xFF1C140E))))
            .border(1.dp, Color(0xFF6B5236), forma),
    ) {
        Canvas(Modifier.fillMaxSize().padding(4.dp)) {
            val w = size.width
            val h = size.height
            drawOval(
                Brush.radialGradient(
                    listOf(Color(0xFF7A5A34), Color(0xFF2A1C12)),
                    center = Offset(w / 2f, h / 2f), radius = w * 0.5f,
                ),
                topLeft = Offset(w * 0.12f, h * 0.22f), size = Size(w * 0.76f, h * 0.56f),
            )
            drawOval(Color(0xFFB08A55).copy(alpha = 0.6f),
                topLeft = Offset(w * 0.12f, h * 0.22f), size = Size(w * 0.76f, h * 0.56f),
                style = Stroke(width = 1.2f))
        }
    }
}

/** Un monton vacio: el hueco, para que la mesa no cambie de forma al llenarse. */
@Composable
private fun Hueco(zona: String, forma: RoundedCornerShape) {
    Box(Modifier.fillMaxSize().alpha(0.35f), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            drawRoundRect(
                Neo.TextoSuave, style = Stroke(
                    width = 1.dp.toPx(),
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 3.dp.toPx())),
                ),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(5.dp.toPx()),
            )
        }
        Canvas(Modifier.size(14.dp)) { iconoDeZona(zona, Neo.TextoSuave) }
    }
}
