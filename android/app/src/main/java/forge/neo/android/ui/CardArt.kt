package forge.neo.android.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import forge.neo.android.engine.CardImages
import kotlinx.coroutines.delay

/**
 * EL PUENTE ENTRE UNA CARTA Y SU FOTO.  Una linea desde donde se pinta.
 *
 * Vive aqui y no dentro de [CardFace] por una razon concreta: `CardFace` no
 * conoce ni una clase del motor, y eso es lo que deja mirarla en una vista
 * previa de Compose sin arrancar Forge - que son 20 segundos por cada cambio
 * de color.  Quien quiera arte lo pide y se lo pasa.
 *
 * **Si esto devuelve null no pasa nada malo**: la carta se dibuja entera igual
 * (decision 11).  Sin internet, sin cache o con Scryfall cortando, el juego es
 * exactamente el mismo, solo que dibujado.
 */
@Composable
fun arteDe(clave: String): ImageBitmap? {
    if (clave.isBlank()) return null

    // Leer la generacion es lo que SUSCRIBE esta baldosa a "han llegado
    // imagenes".  Sin esta linea la foto llegaria a memoria y la carta seguiria
    // dibujada hasta que algo la recompusiera por otro motivo.
    val generacion = CardImages.generacion

    // Y pedirla va en un efecto, no suelto en el cuerpo: llamar al disco o a la
    // red desde la composicion es exactamente lo que Compose no perdona.
    //
    // Atado tambien a la generacion a proposito: asi una carta que fallo se
    // vuelve a pedir sola en el siguiente barrido, que es como se recupera lo
    // que se quedo en la cola de Scryfall sin llegar a intentarse.
    LaunchedEffect(clave, generacion) { CardImages.pedir(clave) }

    return CardImages.enCache(clave)
}

/**
 * EL AVISO DE QUE SCRYFALL NOS HA CORTADO.
 *
 * Existe por un motivo muy concreto: un corte de verdad (HTTP 429, con su
 * `Retry-After`) se ve **exactamente igual** que un fallo nuestro - cartas sin
 * arte y ni una pista de por que.  Es un problema reportado jugando en el
 * escritorio: *"nuevo mazo, le doy a jugar, y las cartas no tienen arte"*.  Un
 * rotulo de dos palabras lo convierte en "ah, hay que esperar 40 segundos".
 *
 * No sale nunca si no hay corte, que es el 99% del tiempo.
 */
@Composable
fun AvisoDeCorte(modifier: Modifier = Modifier) {
    var segundos by remember { mutableLongStateOf(0L) }

    // Un latido por segundo. El corte se mide en decenas de segundos, asi que
    // preguntar mas a menudo solo gastaria bateria (seccion 7.1).
    LaunchedEffect(Unit) {
        while (true) {
            segundos = if (CardImages.hayCorte()) CardImages.segundosDeCorte().coerceAtLeast(1) else 0
            delay(1000)
        }
    }

    if (segundos <= 0) return

    Box(
        modifier
            .clip(RoundedCornerShape(6.dp))
            .background(Mana.mezcla(Neo.Aviso, 0.25f))
            .padding(horizontal = 10.dp, vertical = 5.dp),
    ) {
        Text(
            tr("Scryfall en pausa {0} s", segundos),
            color = Neo.Aviso,
            style = TextStyle(fontSize = 11.sp, fontFamily = FontFamily.Monospace),
        )
    }
}

// ---------------------------------------------------------------------------
// EL RECUADRO DEL ARTE DENTRO DEL ESCANEO
// ---------------------------------------------------------------------------

/**
 * LA VENTANA DEL ARTE en un escaneo de Scryfall, en tanto por uno.
 *
 * **Medido, no estimado.**  Los escaneos que baja el motor son de 488x680 y
 * llevan la carta entera; el recuadro del dibujo del marco moderno (M15, 2014
 * en adelante) va del 7,2% al 93,0% del ancho y del 11,0% al 55,2% del alto.
 * Se comprobo dibujando el rectangulo encima de escaneos de la cache.
 *
 * ⚠️ **Pero el borde de arriba NO es el 11%: es el 16%, y eso es a proposito.**
 * Los marcos sin borde - un Secret Lair, un *showcase*, el Oko de OTP - llevan
 * su nombre IMPRESO mas abajo que el marco normal, justo dentro de la ventana
 * del 11%.  Recortando ahi se colaba una franja con el nombre de la carta en
 * letra gigante... **debajo de nuestra propia tira con el nombre**.  O sea el
 * nombre dos veces, uno de ellos ilegible.  Bajando el borde al 16% esa franja
 * queda fuera en todos los que se probaron (Oko, Ajani de Secret Lair, Bruna,
 * basicas de arte completo de BFZ, Unfinity), y a un marco normal solo le quita
 * un dedo de cielo.
 *
 * ⚠️ **Los marcos raros siguen saliendo encuadrados de otra forma, y da igual.**
 * Una carta de arte completo no tiene "recuadro del dibujo": es dibujo entera,
 * asi que de ella se ensenya *una franja* del dibujo en vez del dibujo
 * completo.  Eso no es un fallo, es otro encuadre - y lo que de verdad
 * identifica la baldosa es **el nombre**, que lo escribimos nosotros y sale
 * bien siempre.  La alternativa buena seria bajar ademas el `art_crop` de
 * Scryfall, que viene calculado carta a carta y acierta con cualquier marco;
 * cuesta una segunda descarga por carta y el doble de cache, y el motor solo
 * sabe traerlo cambiando una preferencia GLOBAL (`UI_CARD_ART_FORMAT`) que
 * dejaria tambien la mano y la ampliacion sin texto.  Apuntado en
 * SIGUIENTES-PASOS.
 */
private const val ARTE_IZQ = 0.072f
private const val ARTE_DER = 0.930f
private const val ARTE_ARRIBA = 0.160f
private const val ARTE_ABAJO = 0.552f

/**
 * La proporcion del recorte: ancho/alto (~1,57).
 *
 * ⚠️ **La baldosa de mesa NO usa este numero para medirse**, y es a proposito:
 * es mas apaisado que la baldosa, asi que al pintarlo con `ContentScale.Crop`
 * se le recortan los LADOS.  Preferido a la inversa - dejar que mande el
 * recorte y ensanchar la baldosa - porque un dibujo aguanta perder un poco por
 * los lados mucho mejor que la fila aguanta baldosas mas anchas.
 */
const val ARTE_PROPORCION = ((ARTE_DER - ARTE_IZQ) * 488f) / ((ARTE_ABAJO - ARTE_ARRIBA) * 680f)

/**
 * El escaneo recortado a su arte, listo para pintar.
 *
 * Se hace con `BitmapPainter` y no copiando el bitmap: el recorte es solo un
 * rectangulo de origen: no se duplica ni un pixel en memoria, que con cien
 * cartas en la mesa es la diferencia entre una cache y un OutOfMemory.
 */
fun soloElArte(arte: ImageBitmap): BitmapPainter {
    val x = (arte.width * ARTE_IZQ).toInt()
    val y = (arte.height * ARTE_ARRIBA).toInt()
    val ancho = (arte.width * (ARTE_DER - ARTE_IZQ)).toInt().coerceAtLeast(1)
    val alto = (arte.height * (ARTE_ABAJO - ARTE_ARRIBA)).toInt().coerceAtLeast(1)
    return BitmapPainter(
        arte,
        IntOffset(x.coerceIn(0, arte.width - 1), y.coerceIn(0, arte.height - 1)),
        IntSize(
            ancho.coerceAtMost(arte.width - x),
            alto.coerceAtMost(arte.height - y),
        ),
    )
}

/**
 * EL ARTE DE UNA BALDOSA DE MESA, con lo mejor que haya ahora mismo.
 *
 * Dos pisos, y el de abajo no falla nunca:
 *
 * 1. **El recorte de Scryfall**, si ya esta bajado.  Viene calculado carta a
 *    carta, asi que acierta con cualquier marco - tambien con un arte completo
 *    o un Secret Lair, que es donde el nuestro da otro encuadre.
 * 2. **El nuestro**, recortando el escaneo entero con la ventana del marco
 *    moderno ([soloElArte]).  Sale al instante porque el escaneo ya esta.
 *
 * Y el de arriba se pide **en segundo plano y sin prisa**: mientras no llega se
 * ve el de abajo, que ya es bueno.  Es la forma de la decision 11 un piso mas
 * arriba - lo que hay es el caso normal, lo que llega es la mejora.
 *
 * Devuelve `null` solo si no hay ni escaneo: ahi la carta se dibuja entera.
 */
@Composable
fun arteDeBaldosa(clave: String, arte: ImageBitmap?): Painter? {
    if (clave.isBlank()) return null

    // Leer la generacion SUSCRIBE la baldosa a "han llegado imagenes", igual
    // que en `arteDe`: sin esto el recorte llegaria a la cache y la baldosa
    // seguiria con el respaldo hasta que algo la recompusiera por otro motivo.
    val generacion = CardImages.generacion
    val recorte = CardImages.enCache(CardImages.claveDeRecorte(clave))

    // Solo se pide si falta.  `pedirRecorte` ademas se calla si el escaneo
    // entero todavia no esta: ver alli por que.
    LaunchedEffect(clave, generacion, recorte != null) {
        if (recorte == null) CardImages.pedirRecorte(clave)
    }

    if (recorte != null) {
        return remember(recorte, clave) { pintorDeRecorte(clave, recorte) }
    }
    return arte?.let { remember(it) { soloElArte(it) } }
}

/**
 * EL ARTE DE UNA BALDOSA QUE SOLO PINTA EL RECORTE (decision 784): la mesa en
 * "solo arte", el panel de combate y la mini carta de una pregunta.
 *
 * Es [arteDeBaldosa] **sin tocar el escaneo entero mientras el recorte este en
 * memoria**, y eso es casi todo el arreglo.  Video del autor (10-12-2026, movil,
 * mesa en horizontal con filas de Forge, solo arte, 78 disparos en la pila y la
 * mano llena): en cada resolucion las baldosas "respiraban" - el nombre grande
 * en medio, el arte que cambiaba de encuadre, alguna sin foto y cartas de la
 * mano en negro.  Cada baldosa leia **dos** imagenes (el escaneo, para el
 * respaldo, y el recorte) y las dos se quedaban calientes en la cache con
 * techo; con la mesa y la mano asi no cabian, y cada repintado soltaba unas
 * para leer otras.  Sin leer el escaneo, este se enfria y es lo primero que
 * suelta la cache: la mitad de memoria por carta en la mesa.
 *
 * El recorte no necesita el escaneo en memoria: `pedirRecorte` mira el DISCO.
 * Y si el recorte se va, se vuelve al camino de siempre (escaneo y
 * `soloElArte`) hasta que se relee.
 */
@Composable
fun arteDeMesa(clave: String): Painter? {
    if (clave.isBlank()) return null
    // Leerla SUSCRIBE la baldosa a "han llegado imagenes", como en `arteDe`.
    @Suppress("UNUSED_VARIABLE")
    val generacion = CardImages.generacion
    val recorte = CardImages.enCache(CardImages.claveDeRecorte(clave))
    if (recorte != null) {
        return remember(recorte, clave) { pintorDeRecorte(clave, recorte) }
    }
    return arteDeBaldosa(clave, arteDe(clave))
}

/** El recorte, tal cual; el de una carta creada por el jugador es su foto entera: el trozo que eligio (decision 928). */
private fun pintorDeRecorte(clave: String, recorte: ImageBitmap): BitmapPainter {
    val mia = forge.neo.custom.CustomCards.byImageKey(clave) ?: return BitmapPainter(recorte)
    val r = forge.neo.custom.CardPicture.region(mia.card, recorte.width.toDouble(), recorte.height.toDouble())
    val x = r[0].toInt().coerceIn(0, recorte.width - 1)
    val y = r[1].toInt().coerceIn(0, recorte.height - 1)
    return BitmapPainter(recorte, IntOffset(x, y),
        IntSize(r[2].toInt().coerceIn(1, recorte.width - x), r[3].toInt().coerceIn(1, recorte.height - y)))
}
