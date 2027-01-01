package forge.neo.android.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color

/**
 * LA PALETA DE MAGIC, Y COMO SE PINTA UNA IDENTIDAD DE COLOR.
 *
 * Es la pieza de la que cuelga toda la estetica del juego: un mazo, un
 * comandante, un jugador y una carta se reconocen ANTES de leer nada, por su
 * color.  Si cada pantalla se inventa su degradado, el juego deja de parecer el
 * mismo juego; asi que el degradado se calcula en UN sitio y se reutiliza.
 *
 * LAS MASCARAS SON LAS DEL MOTOR, no unas nuestras: forge.card.MagicColor usa
 * 1/2/4/8/16 para WUBRG y esto tiene que coincidir bit a bit, porque lo que
 * llega aqui es  card.getRules().getColorIdentity().getColor().  Duplicar los
 * numeros es feo pero es lo correcto: el alternativo seria que la capa de
 * pintura importase clases del motor, y entonces no se puede mirar en una
 * vista previa de Compose sin arrancar Forge entero.
 *
 * Los tonos NO son los canonicos de Wizards.  Son los canonicos bajados de
 * saturacion y subidos de luminosidad para que funcionen sobre la mesa oscura:
 * el amarillo de plano sobre #12161C deslumbra, y el negro de plano desaparece.
 * Ver las notas de diseño seccion 7: la carta es la protagonista, el marco no compite.
 */
object Mana {

    // Las mismas que forge.card.MagicColor.  No se tocan.
    const val BLANCO: Int = 1
    const val AZUL: Int = 2
    const val NEGRO: Int = 4
    const val ROJO: Int = 8
    const val VERDE: Int = 16

    /** El orden WUBRG.  Todo lo que recorra colores lo hace en este orden. */
    val ORDEN = intArrayOf(BLANCO, AZUL, NEGRO, ROJO, VERDE)

    val W = Color(0xFFF3E4BE)
    val U = Color(0xFF6FA9DE)
    val B = Color(0xFF9A88A8)
    val R = Color(0xFFE08A72)
    val G = Color(0xFF74BC8E)

    /** El incoloro.  Ni gris muerto ni plata: acero, que es lo que es. */
    val C = Color(0xFF98A5B6)

    /** Oro, para lo multicolor.  Es el color que Magic lleva usando 30 anyos. */
    val Oro = Color(0xFFD7B057)

    fun color(mascara: Int): Color = when (mascara) {
        BLANCO -> W
        AZUL -> U
        NEGRO -> B
        ROJO -> R
        VERDE -> G
        else -> C
    }

    /** La letra que lleva la pastilla.  En ingles: es la notacion de Magic. */
    fun letra(mascara: Int): String = when (mascara) {
        BLANCO -> "W"
        AZUL -> "U"
        NEGRO -> "B"
        ROJO -> "R"
        VERDE -> "G"
        else -> "C"
    }

    /** Los colores presentes en una mascara, en orden WUBRG. */
    fun colores(mascara: Int): List<Color> =
        ORDEN.filter { mascara and it != 0 }.map { color(it) }

    fun cuantos(mascara: Int): Int = ORDEN.count { mascara and it != 0 }

    /**
     * El color con el que se rotula algo de esta identidad: el suyo si es de un
     * color, oro si es de varios, acero si de ninguno.
     */
    fun tinta(mascara: Int): Color = when (cuantos(mascara)) {
        0 -> C
        1 -> colores(mascara).first()
        else -> Oro
    }

    /**
     * EL DEGRADADO DE UNA IDENTIDAD.  Lo que tinye el arte de repuesto, la
     * baldosa de un mazo y (cuando llegue) la barra de cada jugador.
     *
     * Dos cosas que parecen detalles y no lo son:
     *
     * 1. Un solo color NO se pinta plano.  Se pinta el color contra una version
     *    oscurecida de si mismo, en diagonal, porque un rectangulo de color
     *    liso sobre una mesa oscura se lee como "hueco por rellenar" y no como
     *    decision.  Con dos paradas ya parece material.
     *
     * 2. Las cinco combinaciones se mezclan SIEMPRE en orden WUBRG y siempre en
     *    la misma diagonal.  Asi dos mazos Golgari se ven iguales entre si, que
     *    es justo lo que hace que el color sirva para reconocer.
     *
     * @param mascara la identidad, tal cual la da el motor.
     * @param ancho / @param alto el tamanyo en pixeles del hueco a pintar; hace
     *   falta porque un degradado lineal en Compose se define en coordenadas
     *   absolutas, no en fracciones.
     * @param fuerza 0f deja el degradado casi negro (para fondos), 1f lo deja
     *   a plena luz (para acentos).
     */
    fun degradado(mascara: Int, ancho: Float, alto: Float, fuerza: Float = 1f): Brush {
        val presentes = colores(mascara)
        val paradas: List<Color> = when {
            presentes.isEmpty() -> listOf(mezcla(C, 0.55f * fuerza), mezcla(C, 0.20f * fuerza))
            presentes.size == 1 -> {
                val c = presentes.first()
                listOf(mezcla(c, 0.85f * fuerza), mezcla(c, 0.32f * fuerza))
            }
            else -> presentes.map { mezcla(it, 0.72f * fuerza) }
        }
        return Brush.linearGradient(
            colors = paradas,
            start = Offset(0f, 0f),
            end = Offset(ancho, alto),
        )
    }

    /**
     * EL MARCO DE LA CARTA EN LA MESA (decision 879, Discord 25-12-2026: *"the
     * thin color frame for Black cards and colourless cards look almost
     * similar"*).  Es [degradado] a plena luz, salvo en dos colores: el negro
     * de la paleta es un malva grisaceo que en una raya de 4 dp se confunde con
     * el acero de lo incoloro, asi que aqui va oscuro; y el blanco, mas blanco.
     * Solo el marco y la tira del nombre: el resto de la app sigue igual.
     */
    fun degradadoDeMarco(mascara: Int, ancho: Float, alto: Float): Brush {
        if (mascara and (NEGRO or BLANCO) == 0) return degradado(mascara, ancho, alto, 1.45f)
        val paradas = if (cuantos(mascara) == 1) {
            if (mascara and NEGRO != 0) listOf(MarcoNegro, Color(0xFF211A29))
            else listOf(MarcoBlanco, mezcla(MarcoBlanco, 0.70f))
        } else {
            ORDEN.filter { mascara and it != 0 }.map {
                when (it) { NEGRO -> MarcoNegro; BLANCO -> MarcoBlanco; else -> color(it) }
            }
        }
        return Brush.linearGradient(paradas, Offset(0f, 0f), Offset(ancho, alto))
    }

    val MarcoNegro = Color(0xFF53455F)
    val MarcoBlanco = Color(0xFFFFFAEC)

    /**
     * El halo que se pone DETRAS de algo elegido.  Radial y no lineal porque un
     * halo tiene centro; un degradado lineal detras de una baldosa se ve como
     * una sombra torcida.
     */
    fun halo(mascara: Int, radio: Float, centro: Offset, fuerza: Float = 1f): Brush =
        Brush.radialGradient(
            colors = listOf(tinta(mascara).copy(alpha = 0.42f * fuerza), Color.Transparent),
            center = centro,
            radius = radio,
        )

    /**
     * Un color mezclado hacia el fondo de la mesa.  Sustituye a bajar el alpha,
     * que sobre un fondo que no controlamos da resultados distintos en cada
     * pantalla; esto da siempre el mismo pixel.
     */
    fun mezcla(color: Color, cuanto: Float): Color {
        val k = cuanto.coerceIn(0f, 1f)
        val fondo = Neo.Mesa
        return Color(
            red = fondo.red + (color.red - fondo.red) * k,
            green = fondo.green + (color.green - fondo.green) * k,
            blue = fondo.blue + (color.blue - fondo.blue) * k,
            alpha = 1f,
        )
    }
}
