package forge.neo.android.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.foundation.layout.size
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Lo minimo que hace falta saber de una carta para pintarla sin el motor
 * delante.  Se pasa asi, y no un PaperCard, por una razon concreta: esto se
 * puede mirar en una vista previa de Compose sin arrancar Forge, que tarda 19
 * segundos.  Convertir PaperCard -> CardBrief es trabajo de la capa de motor.
 */
/**
 * Una palabra clave con su explicacion, tal y como la monta el motor.
 *
 * El titulo viene **ya armado** con su numero o su coste dentro ("Ward {2}",
 * "Annihilator 2", "Protection from red"), y la explicacion con ese numero ya
 * puesto. Aqui no hay nada que interpretar, que es justo por lo que se pide al
 * motor en vez de leer el texto de la carta.
 */
data class Palabra(val titulo: String, val explicacion: String)

data class CardBrief(
    val nombre: String,
    val coste: String = "",
    val tipo: String = "",
    /** La identidad de color, con las mascaras del motor.  Ver [Mana]. */
    val colores: Int = 0,
    /**
     * El color del marco de «Solo el arte» (decision 574): el de la carta, y
     * en una TIERRA incolora el del mana que da (Montaña roja, Bosque verde;
     * oro si da varios).  Sin esto todas las tierras salian grises.
     */
    val coloresMarco: Int = colores,
    val poder: String = "",
    val resistencia: String = "",
    val legendaria: Boolean = false,
    /**
     * El texto de reglas.  **Solo se pinta en la ampliacion** ([CardZoom]): en
     * una carta de la mesa no cabe, y meterlo a 6 sp seria fingir que se puede
     * leer.  Va aqui igualmente porque es parte de la identidad de la carta, no
     * de lo que le esta pasando.
     */
    val texto: String = "",
    /**
     * LAS PALABRAS CLAVE QUE TIENE AHORA, con su explicacion.
     *
     * No salen de leer el texto: las publica el motor
     * (`CardStateView.getKeywords()`) y son **las de verdad** - las impresas y
     * tambien las que le hayan DADO un aura, un equipo o un efecto. Una
     * criatura a la que le acaban de regalar el volar lo dice igual que una que
     * lo trae impreso, y eso mirando la imagen de Scryfall no se sabe.
     *
     * Quien las saca es `forge.neo.card.CardKeywords`, del escritorio: estaba
     * dentro de su `CardZoom` - que es JavaFX - y se saco a una clase pura para
     * poder referenciarla desde aqui (regla 2.2).
     */
    val palabras: List<Palabra> = emptyList(),
    /**
     * EL TEXTO QUE LA CARTA TIENE AHORA MISMO, si difiere del impreso.
     *
     * Dos cartas intercambian el cuadro de texto y **noventa y ocho lo
     * eliminan** (*Ovinize*, *Song of the Dryads*...).  Con la imagen de
     * Scryfall delante, lo que se lee es el texto **impreso**, que en esas
     * cartas ya no es lo que hacen.
     *
     * Solo se pinta en la ampliacion, plegado detras de un boton.
     *
     * ⚠️ **No se avisa: se deja leer.**  El escritorio lo midio y esta escrito
     * en su las trampas conocidas: deducir "esta carta ha cambiado" comparando textos da
     * **12 falsos de 18** en una partida normal, porque `getAbilityText` no es
     * el oracle - anyade costes de habilidades activables y marcadores de
     * estado.  Un aviso automatico se equivocaria; un renglon mas, no.
     */
    val textoActual: String = "",
    /**
     * La otra cara, si la carta tiene dos.
     *
     * Para decidir si lanzar una carta modal de dos caras por su cara de
     * tierra hay que **ver** la cara de tierra.  Sin esto solo se ve la de
     * arriba, que es justo la que ya sabes.
     */
    val otraCara: String = "",
    /**
     * El TEXTO de la otra cara (tipo, reglas y P/T), para leerla aunque su
     * foto no cargue (decision 488, Discord: "showed the back side too, just
     * in case the back side image is not loading").  Vacio si no hay otra cara
     * o si esta boca abajo.
     */
    val textoOtraCara: String = "",
    /**
     * La clave con la que el motor identifica su foto (`c:Sol Ring|C21|263`).
     * Vacia = se dibuja y ya.  Ver [arteDe] y `CardImages`.
     */
    val imageKey: String = "",
    /**
     * La nota de draft de Forge, 0-99, o null sin pastilla (decision 672):
     * solo la ponen el draft y los premios de Ascenso, y solo con el ajuste.
     * `forge.neo.draft.DraftRank`, del jar, la misma que el escritorio.
     */
    val notaDraft: Int? = null,
    /**
     * La foto de LA OTRA CARA, si la carta tiene dos con dibujo propio
     * (transformable, modal de dos caras, meld).  Vacia = una sola cara.
     *
     * Es lo que deja **darle la vuelta** en la carta ampliada (decision 216).
     * Pedido en itch.io: *"How do I see the transformed version of a card from
     * the deck builder?"* - y no habia forma: el constructor solo tenia la de
     * delante y la partida solo el NOMBRE de la otra ([otraCara]).
     */
    val imageKeyOtraCara: String = "",
    /**
     * UNA CARTA APAISADA (decision 264): un plano, un fenomeno o una batalla.
     * Scryfall las sirve en vertical con el dibujo girado; la carta ampliada
     * las gira para leerlas derechas.
     */
    val apaisada: Boolean = false,
    /**
     * LA MITAD GIRADA DE UNA CARTA FLIP (decision 692): Kenzo the Hardhearted,
     * de Bushi Tenderfoot.  Las dos mitades van en la misma imagen, una del
     * reves, asi que la foto se gira 180 grados para leer la de arriba.  Lo
     * decide `forge.neo.card.Sideways.upsideDown`, el mismo del escritorio.
     */
    val giradaFlip: Boolean = false,
    /**
     * DE QUE IMPRESION ES: edicion, numero de coleccionista y artista.
     *
     * Vacio en todo lo que sale de una partida - ahi la carta es la carta y su
     * edicion no cambia ninguna jugada.  Se rellena donde **la impresion ES la
     * eleccion**: elegir comandante para una run de Ascenso ofrece las cinco
     * de Sephiroth, con cinco artes distintos y **el mismo nombre**, y sin esto
     * son cinco casillas iguales entre las que no se puede elegir.
     */
    val edicion: String = "",
    val numero: String = "",
    val artista: String = "",
    /**
     * SI ES FOIL (decision 252).  En partida, lo que dice el motor
     * (`getFoilIndex() > 0` o `hasPaperFoil()`, como el `CardNode` del
     * escritorio); fuera, la impresion (`PaperCard.isFoil`).  Lo pinta
     * [brilloFoil] encima de la foto.
     */
    val foil: Boolean = false,
) {
    /** `FIN 115 · Wisnu Tan`, o vacio si no se sabe de que impresion es. */
    val impresion: String
        get() = listOf(
            (edicion + " " + numero).trim(),
            artista,
        ).filter { it.isNotBlank() }.joinToString("  ·  ")
}

/**
 * Lo que una carta creada por el jugador trae de casa (decision 917): su linea de
 * tipo, su foto y, si aun no esta guardada, el icono de su tipo.
 */
class CaraPropia(val tipo: String, val dibujo: ImageBitmap?, val trazo: String?, val carta: forge.neo.custom.CustomCard)

/**
 * UNA CARTA DIBUJADA ENTERA, SIN BAJAR UN BYTE.
 *
 * Esto no es un hueco a la espera de que llegue el arte de Scryfall: es el
 * respaldo del que depende el requisito de offline total (las notas de diseño,
 * decision 10).  Sin internet y sin cache, una partida tiene que poder jugarse
 * igual, y para eso las cartas tienen que LEERSE, no verse como rectangulos
 * grises con el nombre encima.  El escritorio ya aprendio esto por las malas
 * con las reliquias de Ascenso (ver RelicArt en el otro proyecto: "clickas en
 * ellas y no tienen descripcion, no sabemos que hacen").
 *
 * Las cuatro franjas son las de una carta de Magic de verdad - nombre, arte,
 * linea de tipo, y el hueco de fuerza/resistencia - porque el jugador mira
 * donde mira siempre.  Cambiar el sitio de las cosas para que quede moderno se
 * paga cada turno.
 *
 * EL ARTE ES GENERADO Y ES DETERMINISTA.  Sale del hash del nombre, asi que la
 * misma carta se ve siempre igual - en esta partida y en la de dentro de un mes
 * - y dos cartas distintas se ven distintas.  Eso es lo que lo convierte en
 * algo reconocible en vez de en ruido de fondo: el jugador acaba recordando "la
 * de los rombos verdes" aunque no sepa que es un dibujo inventado.
 *
 * @param destacada dibuja el borde de comandante (oro).  Solo si LO ES: marcar
 *   todas las portadas dejaba un indicador de comandante en mazos de formatos
 *   que no tienen comandante, que es el fallo que documenta DeckTile.
 */
@Composable
fun CardFace(
    carta: CardBrief,
    modifier: Modifier = Modifier,
    destacada: Boolean = false,
    esquina: Dp = 10.dp,
    arte: ImageBitmap? = arteDe(carta.imageKey),
    /** La que se esta haciendo en el creador (decision 917); las guardadas se reconocen solas. */
    propia: CaraPropia? = null,
) {
    val tinta = Mana.tinta(carta.colores)
    val marco = if (destacada) Neo.Aviso else tinta

    Box(
        modifier = modifier
            // 5:7 es la proporcion de una carta de Magic (63x88 mm).  Fijarla
            // aqui y no en cada sitio que use una carta evita que la mesa y la
            // mano acaben con cartas de proporciones distintas.
            .aspectRatio(5f / 7f)
            .clip(RoundedCornerShape(esquina))
            .background(Neo.Mesa),
    ) {
        // --- LA FOTO DE VERDAD, si esta ---------------------------------
        //
        // Scryfall sirve la carta ENTERA, no solo el recuadro del arte: cuando
        // llega sustituye a las cuatro franjas dibujadas en vez de meterse
        // dentro de una.  Eso es exactamente lo que dice la decision 11 - el
        // dibujo es el caso normal y la foto es la mejora que va encima - y
        // ademas es lo que el jugador espera ver.
        //
        // Crop y no Fit: la carta de Scryfall es 488x680 (0,718) y la nuestra
        // 5:7 (0,714).  La diferencia es medio pixel de borde; con Fit saldrian
        // dos franjas negras a los lados que se ven mas que ese medio pixel.
        if (arte != null) {
            Image(
                bitmap = arte,
                contentDescription = carta.nombre,
                // El brillo solo sobre la foto de verdad: sobre la carta
                // dibujada no tiene nada que iluminar y ensucia el texto.
                modifier = Modifier.fillMaxSize()
                    .let { if (carta.giradaFlip) it.rotate(180f) else it }
                    .brilloFoil(carta.foil),
                contentScale = ContentScale.Crop,
            )
        } else {

        // --- el marco: el degradado de la identidad ---------------------
        Canvas(Modifier.fillMaxSize()) {
            drawRect(brush = Mana.degradado(carta.colores, size.width, size.height, fuerza = 0.55f))
        }

        // LAS RELIQUIAS DE ASCENSO (decision 411): cartas nuestras, sin foto en
        // ningun sitio.  Su linea de tipo dice lo que son ("Reliquia · Rara",
        // como RelicArt del escritorio) y su texto sale del jar.
        val reliquia = remember(carta.nombre) {
            runCatching { forge.neo.ascent.AscentRelics.byCardName(carta.nombre) }.getOrNull()
        }
        // LAS CARTAS DE ROGUE COMMANDER (decision 761): rasgos, maldiciones,
        // heridas, el dado planar...  Tampoco tienen foto: una silueta de las
        // reliquias con el tono de su familia (`forge.neo.rogue.RogueEmblems`).
        // LAS CARTAS DE REGLAS DE LA HORDA (decision 823): nuestras tambien.  Se
        // reconocen por la clave de imagen; nombre, tipo y texto salen del jar.
        val horda = remember(carta.imageKey) {
            runCatching { forge.neo.horde.HordeFace.of(carta.imageKey) }.getOrNull()
        }
        val emblemaRogue = remember(carta.nombre, carta.tipo) {
            if (reliquia != null || horda != null) null
            else runCatching { forge.neo.rogue.RogueEmblems.of(carta.nombre, carta.tipo) }.getOrNull()
        }
        // LAS CREADAS POR EL JUGADOR (decision 917): su tipo en su idioma y su foto.
        val mia = propia ?: remember(carta.imageKey, forge.neo.android.engine.CardImages.generacion) {
            forge.neo.custom.CustomCards.byImageKey(carta.imageKey)?.let { e ->
                CaraPropia(runCatching { forge.neo.custom.CardForm.typeLine(e.card) }.getOrDefault(carta.tipo),
                    forge.neo.android.engine.CardImages.enCache(
                        forge.neo.android.engine.CardImages.claveDeRecorte(carta.imageKey)), null, e.card)
            }
        }
        val tipo = reliquia?.let { r ->
            forge.neo.NeoText.get("ascent.relic.type") + "  ·  " + forge.neo.NeoText.get(
                when (r.rarity) {
                    forge.neo.ascent.AscentRelic.Rarity.RARE -> "ascent.relic.rarity.rare"
                    forge.neo.ascent.AscentRelic.Rarity.BOSS -> "ascent.relic.rarity.boss"
                    forge.neo.ascent.AscentRelic.Rarity.LEGENDARY -> "ascent.relic.rarity.legendary"
                    else -> "ascent.relic.rarity.common"
                },
            )
        } ?: horda?.type() ?: mia?.tipo ?: carta.tipo
        val texto = reliquia?.text?.takeIf { it.isNotBlank() } ?: horda?.text() ?: carta.texto

        androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxSize()) {
        // LA CAJA DE TEXTO, cuando la carta es grande (la ampliada, decision
        // 411): sin foto no habia texto que leer y habia que tocar "Texto".  En
        // las baldosas pequenyas no cabe legible y se queda como estaba.
        val ancho = maxWidth
        val conTexto = texto.isNotBlank() && ancho >= 150.dp
        Column(Modifier.fillMaxSize().padding(esquina * 0.55f)) {

            // --- 1. nombre y coste --------------------------------------
            Franja {
                Text(
                    text = horda?.title() ?: carta.nombre,
                    color = Neo.Texto,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    style = TextStyle(
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        lineHeight = 14.sp,
                    ),
                    modifier = Modifier.weight(1f, fill = true),
                )
                if (carta.coste.isNotBlank()) {
                    Spacer(Modifier.width(4.dp))
                    CosteDeMana(carta.coste, tamano = 13.dp)
                }
            }

            Spacer(Modifier.height(4.dp))

            // --- 2. el arte ---------------------------------------------
            Box(
                Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .clip(RoundedCornerShape(esquina * 0.35f))
                    .background(Neo.Mesa),
            ) {
                if (reliquia != null) {
                    ArteDeReliquia(reliquia, carta, conTexto, Modifier.fillMaxSize())
                } else if (horda != null) {
                    ArteDeEmblema("horde/${horda.art()}", horda.frame, horda.hole, carta, conTexto, Modifier.fillMaxSize())
                } else if (emblemaRogue != null) {
                    ArteDeRogue(emblemaRogue, carta, conTexto, Modifier.fillMaxSize())
                } else if (mia?.dibujo != null) {
                    // El trozo que eligio el jugador, y no el centro (decision 928).
                    Canvas(Modifier.fillMaxSize()) {
                        val f = mia.dibujo
                        if (size.width < 1f || size.height < 1f) return@Canvas
                        val r = forge.neo.custom.CardPicture.slot(mia.carta, f.width.toDouble(), f.height.toDouble(),
                            (size.width / size.height).toDouble())
                        drawImage(f, androidx.compose.ui.unit.IntOffset(r[0].toInt(), r[1].toInt()),
                            androidx.compose.ui.unit.IntSize(r[2].toInt().coerceAtLeast(1), r[3].toInt().coerceAtLeast(1)),
                            dstSize = androidx.compose.ui.unit.IntSize(size.width.toInt(), size.height.toInt()))
                    }
                } else {
                    ArteInventado(carta, Modifier.fillMaxSize())
                    // EL ICONO DE SU TIPO en medio (decisiones 648 y 650; Discord,
                    // 07-11-2026: *"something simple ... grayscale or card's
                    // color"*): la silueta de game-icons.net de su subtipo o de
                    // su tipo (`forge.neo.card.TypeIcons`, la misma del
                    // escritorio), del color de la carta o en gris.
                    val trazo = remember(carta.imageKey, carta.poder, mia?.trazo) {
                        (mia?.trazo ?: runCatching {
                            forge.neo.card.TypeIcons.pathForImageKey(carta.imageKey, carta.poder.isNotBlank())
                        }.getOrNull())?.let { d ->
                            runCatching { androidx.compose.ui.graphics.vector.PathParser().parsePathString(d).toPath() }.getOrNull()
                        }
                    }
                    if (trazo != null) {
                        val color = Color(forge.neo.card.TypeIcons.colourOf(carta.colores,
                            Ajustes.leerBool(forge.neo.card.TypeIcons.COLOURED, true)))
                        Canvas(Modifier.fillMaxSize()) {
                            val lado = minOf(size.width, size.height) * 0.62f
                            val escala = lado / forge.neo.card.TypeIcons.BOX
                            translate((size.width - lado) / 2f, (size.height - lado) / 2f) {
                                scale(escala, escala, pivot = Offset.Zero) {
                                    drawPath(trazo, color.copy(alpha = 0.8f))
                                }
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(4.dp))

            // --- 3. la linea de tipo ------------------------------------
            Franja {
                Text(
                    // 8 sp y no 9: "Legendary Creature - Human Warrior" son 34
                    // caracteres y a 9 sp se cortaba en "Human W...", que es
                    // justo la mitad que dice algo.  A 8 sp entra entera en una
                    // baldosa de 150 dp, que es el ancho minimo de la rejilla.
                    text = tipo,
                    color = Neo.TextoSuave,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = TextStyle(fontSize = 8.sp),
                    modifier = Modifier.weight(1f, fill = true),
                )
            }

            // --- 3b. la caja de texto (solo grande) ----------------------
            if (conTexto) {
                Spacer(Modifier.height(4.dp))
                Box(
                    Modifier
                        .fillMaxWidth()
                        .weight(0.9f)
                        .clip(RoundedCornerShape(esquina * 0.35f))
                        .background(Neo.Panel.copy(alpha = 0.92f))
                        .padding(horizontal = 6.dp, vertical = 4.dp),
                ) {
                    val letra = TextStyle(
                        // Las de la Horda son cuatro frases: letra algo mas pequenya.
                        fontSize = (ancho.value / if (horda != null) 30f else 26f).coerceIn(8f, 15f).sp,
                        lineHeight = (ancho.value / if (horda != null) 24f else 21f).coerceIn(10f, 19f).sp,
                    )
                    if (mia != null) TextoConMana(texto, Neo.Texto, letra, overflow = TextOverflow.Ellipsis)
                    else Text(text = texto, color = Neo.Texto, overflow = TextOverflow.Ellipsis, style = letra)
                }
            }

            // --- 4. fuerza y resistencia --------------------------------
            // Solo si la carta las tiene.  Un recuadro vacio en la esquina de
            // un encantamiento es exactamente el tipo de adorno que la seccion
            // 7.1 dice que hay que quitar: no explica nada.
            if (carta.poder.isNotBlank()) {
                Spacer(Modifier.height(3.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    Box(
                        Modifier
                            .clip(RoundedCornerShape(3.dp))
                            .background(Neo.Panel)
                            .padding(horizontal = 6.dp, vertical = 1.dp),
                    ) {
                        Text(
                            text = carta.poder + "/" + carta.resistencia,
                            color = Neo.Texto,
                            style = TextStyle(fontSize = 10.sp, fontWeight = FontWeight.Bold),
                        )
                    }
                }
            }
        }
        }

        }

        // --- el filo del marco, por encima de todo -----------------------
        // Va el ultimo a proposito: dibujado antes, las franjas interiores lo
        // tapan por los lados y el borde se ve mas fino arriba que abajo.
        // LAS LEGENDARIAS SIN FOTO, con marco dorado doble (decision 650).
        if (arte == null && carta.legendaria && !destacada) Canvas(Modifier.fillMaxSize()) {
            val g = 2.dp.toPx()
            drawRoundRect(
                color = Color(0xFFF2D27A),
                topLeft = Offset(g / 2f, g / 2f),
                size = Size(size.width - g, size.height - g),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(esquina.toPx()),
                style = Stroke(width = g),
            )
            val d = 4.dp.toPx()
            drawRoundRect(
                color = Color(0xFF8A6A1E),
                topLeft = Offset(d, d),
                size = Size(size.width - 2 * d, size.height - 2 * d),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius((esquina - 2.dp).coerceAtLeast(2.dp).toPx()),
                style = Stroke(width = 1.dp.toPx()),
            )
        }
        Canvas(Modifier.fillMaxSize()) {
            val grosor = if (destacada) 2.5.dp.toPx() else 1.dp.toPx()
            drawRoundRect(
                color = marco.copy(alpha = if (destacada) 0.95f else 0.5f),
                topLeft = Offset(grosor / 2f, grosor / 2f),
                size = Size(size.width - grosor, size.height - grosor),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(esquina.toPx()),
                style = Stroke(width = grosor),
            )
        }
        // LA NOTA DE DRAFT (decision 672), abajo a la izquierda como en el
        // escritorio, con sus tres tonos: buena en verde, floja apagada.
        carta.notaDraft?.let { nota ->
            val buena = nota >= 66
            val floja = nota < 33
            androidx.compose.material3.Text(
                nota.toString(),
                color = if (buena) Neo.Mesa else if (floja) Neo.TextoSuave else Neo.Texto,
                fontSize = 12.sp,
                fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(5.dp)
                    .clip(RoundedCornerShape(5.dp))
                    .background(if (buena) Neo.Valido else Color(0xF2080B10))
                    .border(1.dp, Color.White.copy(alpha = if (floja) 0.12f else 0.28f), RoundedCornerShape(5.dp))
                    .padding(horizontal = 6.dp, vertical = 1.dp),
            )
        }
    }
}

@Composable
private fun Franja(contenido: @Composable RowScope.() -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(4.dp))
            .background(Neo.Panel.copy(alpha = 0.88f))
            .padding(horizontal = 6.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
        content = contenido,
    )
}

/**
 * EL ARTE GENERADO.
 *
 * Un fondo con el degradado de la identidad y encima unas cuantas figuras
 * sacadas del hash del nombre.  Tres reglas que hacen la diferencia entre que
 * parezca arte y que parezca un error de renderizado:
 *
 * 1. TODO sale del mismo hash.  Nada de Random sin semilla: la carta tiene que
 *    verse igual la proxima vez que salga, o el jugador no la reconoce.
 * 2. Las figuras son POCAS y grandes.  Veinte formas pequenyas es ruido; cinco
 *    grandes con transparencia parece composicion.
 * 3. Los tonos salen de la identidad de la carta, nunca de una paleta aparte.
 *    Un mazo verde con arte azul se lee como un fallo aunque sea bonito.
 *
 * Se dibuja en un solo Canvas y no se anima: es fondo.  Un arte que se mueve
 * detras de treinta cartas en la mesa es exactamente el efecto que la seccion
 * 7.1 prohibe - GPU gastada en algo que no explica nada.
 */
/**
 * Los emblemas de las reliquias, ya decodificados: un centenar largo de imagenes que no
 * cambian nunca.  Con tope (8 MB, unas veinte): verlas todas en la coleccion dejaba 50 MB
 * cogidos hasta cerrar la app.  Optional y no null para recordar tambien los que NO
 * estan (y no abrir el asset cada vez).
 */
private val emblemasDeReliquia = object : android.util.LruCache<String, java.util.Optional<ImageBitmap>>(8 shl 20) {
    override fun sizeOf(key: String, value: java.util.Optional<ImageBitmap>) =
        if (value.isPresent) value.get().width * value.get().height * 4 else 64
}

private inline fun emblemaDeReliquia(clave: String, leer: () -> java.util.Optional<ImageBitmap>): java.util.Optional<ImageBitmap> =
    emblemasDeReliquia.get(clave) ?: leer().also { emblemasDeReliquia.put(clave, it) }

/**
 * EL ARTE DE UNA RELIQUIA (decision 629): su emblema, el mismo dibujo que en el
 * escritorio (`forge.neo.fx.Emblems`).  No se porta el dibujo a Compose:
 * `tools/dibujos-android.py` lo trae hecho a assets/relics/<id>.webp (decision
 * 844).  Asi es el mismo punto por punto y no hay dos dibujos que se separen con
 * el tiempo.
 *
 * El fondo es el de RelicArt: un resplandor radial del color de la rareza, que
 * es lo que separa una comun de una legendaria sin leer nada.  Los colores son
 * los de su paleta (RelicArt.COMMON/RARE/BOSS/LEGENDARY: marco y hueco).
 *
 * Sin el (una reliquia nueva que no se ha exportado) sale el arte generico,
 * que es lo que habia antes: nunca un hueco vacio.
 */
@Composable
private fun ArteDeReliquia(
    reliquia: forge.neo.ascent.AscentRelic,
    carta: CardBrief,
    conTexto: Boolean,
    modifier: Modifier = Modifier,
) {
    val contexto = androidx.compose.ui.platform.LocalContext.current
    val emblema = remember(reliquia.id) {
        emblemaDeReliquia(reliquia.id) {
            java.util.Optional.ofNullable(
                runCatching {
                    contexto.assets.open("relics/" + reliquia.id + ".webp").use {
                        android.graphics.BitmapFactory.decodeStream(it)
                    }?.asImageBitmap()
                }.getOrNull(),
            )
        }.orElse(null)
    }
    if (emblema == null) {
        ArteInventado(carta, modifier)
        return
    }
    val (marco, hueco) = when (reliquia.rarity) {
        forge.neo.ascent.AscentRelic.Rarity.RARE -> Color(0xFF4A9BE0) to Color(0xFF0F1922)
        forge.neo.ascent.AscentRelic.Rarity.BOSS -> Color(0xFFE0A63C) to Color(0xFF1E1709)
        forge.neo.ascent.AscentRelic.Rarity.LEGENDARY -> Color(0xFFC071E8) to Color(0xFF190D26)
        else -> Color(0xFF7A8798) to Color(0xFF1A2028)
    }
    Box(modifier, contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            // radial-gradient(center 50% 45%, radius 62%) del escritorio.
            drawRect(
                brush = Brush.radialGradient(
                    colors = listOf(marco.copy(alpha = 0.30f), hueco.copy(alpha = 0.85f)),
                    center = Offset(size.width * 0.5f, size.height * 0.45f),
                    radius = maxOf(size.width, size.height) * 0.62f,
                ),
            )
            drawRect(color = marco.copy(alpha = 0.55f), style = Stroke(width = 1.dp.toPx()))
        }
        Image(
            bitmap = emblema,
            contentDescription = null,
            contentScale = ContentScale.Fit,
            // Con la caja de texto debajo el hueco es bajo y ancho: el emblema
            // se mide contra el alto y no puede llenarlo entero.
            modifier = Modifier.fillMaxSize(if (conTexto) 0.82f else 0.9f),
        )
    }
}

/**
 * EL ARTE DE UNA CARTA DE ROGUE COMMANDER (decision 761; Discord, 29-11-2026:
 * *"placeholder images (traits, planar dice, etc) ... like you did for relics"*).
 * Como [ArteDeReliquia]: el dibujo lo trae `tools/dibujos-android.py` a
 * assets/rogue/ y el fondo es el resplandor de su tono.  Sin el, el arte generico.
 */
@Composable
private fun ArteDeRogue(
    emblema: forge.neo.rogue.RogueEmblems.Emblem,
    carta: CardBrief,
    conTexto: Boolean,
    modifier: Modifier = Modifier,
) {
    ArteDeEmblema("rogue/" + emblema.key(), emblema.tone.frame, emblema.tone.hole, carta, conTexto, modifier)
}

/** Un dibujo hecho por el escritorio (`assets/<clave>.webp`) sobre el resplandor de su tono. */
@Composable
private fun ArteDeEmblema(
    clave: String,
    tonoMarco: String,
    tonoHueco: String,
    carta: CardBrief,
    conTexto: Boolean,
    modifier: Modifier = Modifier,
) {
    val contexto = androidx.compose.ui.platform.LocalContext.current
    val dibujo = remember(clave) {
        emblemaDeReliquia(clave) {
            java.util.Optional.ofNullable(
                runCatching {
                    contexto.assets.open("$clave.webp").use {
                        android.graphics.BitmapFactory.decodeStream(it)
                    }?.asImageBitmap()
                }.getOrNull(),
            )
        }.orElse(null)
    }
    if (dibujo == null) {
        ArteInventado(carta, modifier)
        return
    }
    val marco = remember(clave) { Color(android.graphics.Color.parseColor(tonoMarco)) }
    val hueco = remember(clave) { Color(android.graphics.Color.parseColor(tonoHueco)) }
    Box(modifier, contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            drawRect(
                brush = Brush.radialGradient(
                    colors = listOf(marco.copy(alpha = 0.30f), hueco.copy(alpha = 0.85f)),
                    center = Offset(size.width * 0.5f, size.height * 0.45f),
                    radius = maxOf(size.width, size.height) * 0.62f,
                ),
            )
            drawRect(color = marco.copy(alpha = 0.55f), style = Stroke(width = 1.dp.toPx()))
        }
        Image(
            bitmap = dibujo,
            contentDescription = null,
            contentScale = ContentScale.Fit,
            modifier = Modifier.fillMaxSize(if (conTexto) 0.82f else 0.9f),
        )
    }
}

@Composable
internal fun ArteInventado(carta: CardBrief, modifier: Modifier = Modifier) {
    val semilla = remember(carta.nombre) { hash(carta.nombre) }
    val paleta = remember(carta.colores) {
        val c = Mana.colores(carta.colores)
        if (c.isEmpty()) listOf(Mana.C, Mana.C.copy(alpha = 0.6f)) else c
    }

    Canvas(modifier) {
        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f) return@Canvas

        // El fondo, oscuro: el arte tiene que dejar leer el nombre que hay
        // encima, y un fondo a plena luz obliga a poner una sombra al texto.
        drawRect(brush = Mana.degradado(carta.colores, w, h, fuerza = 0.30f))

        // Un generador congruencial de andar por casa.  Sirve: lo unico que se
        // le pide es que dos nombres parecidos den figuras distintas.
        var estado = semilla
        fun siguiente(): Float {
            estado = estado * 1103515245 + 12345
            return ((estado ushr 16) and 0x7FFF) / 32768f
        }

        val cuantas = 4 + (semilla and 3)
        for (i in 0 until cuantas) {
            val cx = (0.15f + siguiente() * 0.70f) * w
            val cy = (0.15f + siguiente() * 0.70f) * h
            val r = (0.18f + siguiente() * 0.30f) * minOf(w, h)
            val color = paleta[i % paleta.size]
            val alpha = 0.14f + siguiente() * 0.20f
            val giro = siguiente() * 360f

            // Alternar circulo y poligono da variedad sin meter mas casos: dos
            // familias de forma bastan para que dos cartas no se confundan.
            if (i % 2 == 0) {
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(color.copy(alpha = alpha), Color.Transparent),
                        center = Offset(cx, cy),
                        radius = r,
                    ),
                    radius = r,
                    center = Offset(cx, cy),
                )
            } else {
                rotate(giro, Offset(cx, cy)) {
                    poligono(Offset(cx, cy), r * 0.8f, 3 + (i % 4), color.copy(alpha = alpha))
                }
            }
        }

        // Una veladura hacia abajo: el borde inferior del arte toca la linea de
        // tipo, y sin esto las figuras chocan con ella.
        drawRect(
            brush = Brush.verticalGradient(
                colors = listOf(Color.Transparent, Neo.Mesa.copy(alpha = 0.55f)),
                startY = h * 0.55f,
                endY = h,
            ),
        )
    }
}

private fun DrawScope.poligono(centro: Offset, radio: Float, lados: Int, color: Color) {
    val camino = androidx.compose.ui.graphics.Path()
    for (i in 0 until lados) {
        val a = (i.toFloat() / lados) * 2f * PI.toFloat() - PI.toFloat() / 2f
        val x = centro.x + cos(a) * radio
        val y = centro.y + sin(a) * radio
        if (i == 0) camino.moveTo(x, y) else camino.lineTo(x, y)
    }
    camino.close()
    drawPath(camino, color = color, style = Fill)
}

/**
 * Hash estable del nombre.  NO se usa String.hashCode(): su contrato no
 * garantiza el mismo valor entre versiones de la maquina virtual, y este numero
 * decide como se ve una carta.  Que cambie con una actualizacion de Android
 * repintaria todo el juego de golpe.
 */
private fun hash(texto: String): Int {
    var h = 2166136261u.toInt()
    for (c in texto) {
        h = h xor c.code
        h *= 16777619
    }
    return h and 0x7FFFFFFF
}
