package forge.neo.android.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min

/**
 * EL REPARTO DE LA MESA.  Cuanto mide cada carta y donde se pone.
 *
 * Esto es lo que sustituye a las filas con `LazyRow` que tenia la mesa hasta
 * hoy, y el motivo no es estetico:
 *
 * **Una mesa que se desplaza no se entiende.**  Con `LazyRow` las cartas median
 * siempre lo mismo y lo que no cabia se iba fuera de la pantalla con una
 * flechita en el borde.  O sea que la respuesta a *"que hay en la mesa"* - que
 * es la unica pregunta que un jugador se hace todo el rato - **no se podia
 * contestar mirando**: habia que arrastrar cuatro filas, una a una, y
 * acordarse.  En una captura de una partida de verdad se cuentan **cuatro**
 * flechas de desplazamiento a la vez y dos cartas partidas por el borde.
 *
 * Aqui no hay desplazamiento en ninguna parte.  Lo que no cabe **se resuelve
 * con la geometria**, y en este orden, que es el que conserva mas informacion:
 *
 *  1. **Encoger** hasta donde la carta siga reconociendose.
 *  2. **Solapar**: la de la derecha tapa el canto de la de su izquierda.  Es lo
 *     que hace Arena y lo que hace una mano de cartas de verdad.
 *  3. **Partir en filas**, y solo cuando de verdad sale a cuenta: en un carril
 *     bajo y ancho, dos filas dan cartas **mas pequenyas** que una sola
 *     solapada, y la cuenta de abajo lo ve sola.
 *
 * Y una cuarta que no es de aqui: antes de llegar, `apilarIguales` ya ha
 * juntado lo indistinguible en una baldosa con su `xN`.
 *
 * **Es geometria pura y a proposito**: ni Compose, ni motor, ni estado.  Asi se
 * comprueba entera con JUnit - que es lo unico que puede mirar los seis
 * escenarios de aceptacion sin un dispositivo delante - y no hace falta una
 * partida para saber si una mesa cabe.
 */
internal object Tablero {

    /**
     * Por debajo de esto una carta deja de reconocerse y el reparto ha fallado.
     *
     * No es un gusto: a 34 dp de ancho la baldosa apaisada mide 30 de alto, que
     * es lo que necesita el arte recortado para que se distinga un dibujo de
     * una mancha.  El escritorio usa 28 px con su carta vertical
     * (`BattlefieldPane.MIN_CARD_WIDTH`), que a su proporcion es el mismo alto.
     */
    const val ANCHO_MINIMO = 34f

    /**
     * Tres filas y no mas.
     *
     * Con cuatro, el carril de criaturas deja de leerse como una linea de
     * batalla y pasa a leerse como una rejilla, y ahi **se pierde la relacion
     * espacial con el combate**: lo que ataca esta delante.
     */
    const val FILAS_MAXIMAS = 3

    /**
     * CUANTO SE PUEDE SOLAPAR, por tipo de carril: el paso minimo entre dos
     * cartas, en fracciones del ancho de una.
     *
     * Los tres numeros salen de que se pierde al tapar el canto derecho:
     *
     * - **Criaturas (0,62)**: hay que leer nombre, fuerza y contadores, y con
     *   menos de dos tercios a la vista el nombre se corta por la mitad.  Es
     *   ademas el unico carril donde se declara combate.
     * - **Tierras (0,34)**: una tierra se reconoce **por su dibujo**, y un
     *   tercio de dibujo basta para distinguir un Pantano de una Isla.
     * - **Resto de permanentes (0,50)**: a medio camino, porque ahi hay
     *   artefactos con contadores que si hay que leer.
     *
     * ⚠️ El solape tiene DIRECCION, y de ahi sale `comprimida`: la carta de la
     * derecha se pinta encima, asi que lo que queda a la vista es el canto
     * **izquierdo** de cada una.  La baldosa mueve ahi su fuerza cuando esto
     * pasa; sin eso, en una fila solapada no se veria ni una P/R.
     */
    const val PASO_CRIATURAS = 0.62f
    const val PASO_TIERRAS = 0.34f
    const val PASO_PERMANENTES = 0.50f

    /**
     * El suelo absoluto, para lo que ya no es una mesa sino una anecdota
     * (cuarenta fichas de un Avenger of Zendikar).
     *
     * Aqui ya no se puede prometer que se lea; lo unico que se promete es que
     * **sigue estando en la pantalla y se puede tocar**, que es lo que separa
     * un reparto apretado de una carta perdida fuera del borde.
     */
    const val PASO_ABSOLUTO = 0.15f

    /** Donde cae una carta dentro del carril.  En dp y relativo al carril. */
    data class Hueco(val x: Float, val y: Float, val ancho: Float, val alto: Float)

    /**
     * El reparto de un carril.
     *
     * @param altoBaldosa lo que mide la carta.  Puede ser menor que el alto del
     *   hueco: la diferencia es el voladizo que se reserva para lo enganchado.
     * @param solapada si alguna carta tapa a otra.  Lo lee la baldosa para
     *   mover la fuerza al canto que queda a la vista.
     */
    data class Carril(
        val anchoBaldosa: Float,
        val altoBaldosa: Float,
        val filas: Int,
        val paso: Float,
        val huecos: List<Hueco>,
        val solapada: Boolean,
        /**
         * Lo que mide de ancho el contenido cuando el carril SE DESPLAZA
         * (decision 417); 0 si cabe y no hay nada que desplazar.
         */
        val anchoContenido: Float = 0f,
        /**
         * Los huecos no miden todos lo mismo (la fila de Forge, decision 551:
         * una criatura equipada es mas ancha).  Entonces el carril que se
         * desplaza se para al principio de un hueco, no en multiplos de [paso].
         */
        val pasoVariable: Boolean = false,
        /**
         * Las que tienen otra encima en su columna de la cascada: de ellas solo
         * asoma la tira de arriba (decision 912).  Vacia fuera de la cascada.
         */
        val tapadas: Set<Int> = emptySet(),
    ) {
        val vacio: Boolean get() = huecos.isEmpty()
    }

    val CARRIL_VACIO = Carril(0f, 0f, 0, 0f, emptyList(), false)

    /**
     * Por debajo de esto, en una fila que se puede desplazar, la carta ya no se
     * lee bien (el nombre, la fuerza y lo que lleva encima).  Ver
     * [repartirSinSolape].
     */
    const val ANCHO_LEGIBLE = 64f

    /**
     * EL CARRIL SIN SOLAPE, para la mesa en vertical (decision 417).
     *
     * Discord, 18-10-2026, en un movil en vertical: *"maybe the creature zone
     * should become a scrollable zone like in Forge"*; y Ana: sin solapar, que
     * el solape mete mas cartas pero cuesta mas tocarlas.  Es la cuarta salida
     * de la cabecera de este fichero, y solo cuando las otras no dan una carta
     * que se lea:
     *
     *  1. Si caben **sin solaparse** en una a tres filas, a [ANCHO_LEGIBLE] o
     *     mas, se reparten asi: nada se desplaza.
     *  2. Si no, las filas que quepan a ese tamanyo, **una carta al lado de
     *     otra y el carril se desplaza** a los lados ([Carril.anchoContenido]).
     *
     * Las de fuera las cuenta el propio carril en sus bordes, que es lo que no
     * tenia la `LazyRow` de antes: sin eso, "que hay en la mesa" no se podia
     * contestar mirando.
     */
    fun repartirSinSolape(
        cuantas: Int,
        ancho: Float,
        alto: Float,
        proporcion: Float,
        preferido: Float = 132f,
        voladizo: Float = 0f,
        alineacionY: Float = 0.5f,
        alineacionX: Float = 0.5f,
        huecoFilas: Float = 3f,
        /** [ANCHO_LEGIBLE], salvo con las cartas de la mesa mas pequenyas (decision 929). */
        legible: Float = ANCHO_LEGIBLE,
    ): Carril {
        if (cuantas <= 0 || ancho <= 1f || alto <= 1f) return CARRIL_VACIO
        // 1. Sin solape y sin desplazar: el reparto de siempre con el paso
        //    minimo de una carta entera mas su aire.
        val entero = repartir(
            cuantas, ancho, alto, proporcion, pasoMinimo = 1.06f, preferido = preferido,
            voladizo = voladizo, alineacionY = alineacionY, alineacionX = alineacionX,
            huecoFilas = huecoFilas,
        )
        if (!entero.vacio && !entero.solapada && entero.anchoBaldosa >= min(legible, preferido) - 0.5f) return entero

        // 2. Desplazando: tantas filas como quepan a un tamanyo legible (menos
        //    que desplazar), y si ni una cabe asi, una fila con lo que de el alto.
        var filas = 1
        for (f in FILAS_MAXIMAS downTo 1) {
            if (f > cuantas) continue
            val altoFila = (alto - huecoFilas * (f - 1)) / f
            if (min(preferido, altoFila * (1f - voladizo) * proporcion) >= min(legible, preferido)) {
                filas = f
                break
            }
        }
        val altoFila = (alto - huecoFilas * (filas - 1)) / filas
        val porFila = ceilDiv(cuantas, filas)
        var anchoBaldosa = max(ANCHO_MINIMO, min(preferido, altoFila * (1f - voladizo) * proporcion))
        val aire = max(4f, anchoBaldosa * 0.08f)
        // CARTAS ENTERAS A LA VISTA (decision 430, Discord 19-10-2026: *"It's not
        // ideal that it shows half a card at a time"*).  Si se desplaza, la carta
        // se ajusta (a la baja, nunca crece) para que en el ancho quepan un numero
        // EXACTO de cartas; con el paso del carril encajando (ver
        // CarrilDesplazable), al pararse siempre se ven enteras.
        if (anchoBaldosa + (anchoBaldosa + aire) * (porFila - 1) > ancho + 0.5f) {
            val k = max(1, ceil((ancho + aire) / (anchoBaldosa + aire)).toInt())
            val justa = (ancho - aire * (k - 1)) / k
            if (justa >= ANCHO_MINIMO) anchoBaldosa = min(anchoBaldosa, justa)
        }
        val altoBaldosa = anchoBaldosa / proporcion
        val altoHueco = altoBaldosa / (1f - voladizo)
        val paso = anchoBaldosa + aire
        val anchoContenido = anchoBaldosa + paso * (porFila - 1)
        val altoTotal = altoHueco * filas + huecoFilas * (filas - 1)
        val y0 = (alto - altoTotal).coerceAtLeast(0f) * alineacionY.coerceIn(0f, 1f)
        val huecos = ArrayList<Hueco>(cuantas)
        var puestas = 0
        for (fila in 0 until filas) {
            val enEsta = min(porFila, cuantas - puestas)
            if (enEsta <= 0) break
            val y = y0 + fila * (altoHueco + huecoFilas)
            for (i in 0 until enEsta) huecos += Hueco(paso * i, y, anchoBaldosa, altoHueco)
            puestas += enEsta
        }
        // Si al final cabe (pocas cartas muy grandes), ni se desplaza.
        if (anchoContenido <= ancho + 0.5f) {
            val x0 = (ancho - anchoContenido) * alineacionX.coerceIn(0f, 1f)
            return Carril(anchoBaldosa, altoBaldosa, filas, paso,
                huecos.map { it.copy(x = it.x + x0) }, solapada = false)
        }
        return Carril(anchoBaldosa, altoBaldosa, filas, paso, huecos, solapada = false,
            anchoContenido = anchoContenido)
    }

    /**
     * UNA FILA DE LA MESA DE FORGE (decision 551): una sola fila, las cartas a
     * un tamanyo que decide la MESA (el mismo en todas las filas), pegadas a la
     * izquierda y una al lado de otra; si no caben, el carril se desplaza.  Es
     * `VCardDisplayArea` del Forge de movil.
     *
     * @param anchos el ancho de cada hueco: el de la carta, o mas si lleva algo
     *   enganchado al lado (ver [ASOMA_LATERAL]).
     */
    fun repartirEnFila(
        anchos: List<Float>,
        anchoBaldosa: Float,
        altoBaldosa: Float,
        alto: Float,
        ancho: Float,
        aire: Float,
    ): Carril {
        if (anchos.isEmpty() || ancho <= 1f || alto <= 1f) return CARRIL_VACIO
        val y = ((alto - altoBaldosa) / 2f).coerceAtLeast(0f)
        var x = 0f
        val huecos = ArrayList<Hueco>(anchos.size)
        for (w in anchos) {
            huecos += Hueco(x, y, w, altoBaldosa)
            x += w + aire
        }
        val total = x - aire
        return Carril(
            anchoBaldosa, altoBaldosa, 1, anchoBaldosa + aire, huecos, solapada = false,
            anchoContenido = if (total > ancho + 0.5f) total else 0f,
            pasoVariable = anchos.any { kotlin.math.abs(it - anchoBaldosa) > 0.5f },
        )
    }

    /**
     * El reparto de siempre, y si alguna carta entraria en los ultimos [rincon] dp
     * (los botones), el mismo reparto en lo que queda a su izquierda (decision 934).
     */
    fun sinTocarElRincon(ancho: Float, rincon: Float, reparto: (Float) -> Carril): Carril {
        val entero = reparto(ancho)
        if (rincon <= 0f || ancho <= rincon * 2f) return entero
        return if (entero.huecos.any { it.x + it.ancho > ancho - rincon }) reparto(ancho - rincon) else entero
    }

    /**
     * CUANTO MIDE CADA CARTA Y DONDE VA.
     *
     * @param proporcion ancho/alto de la baldosa (1,13 apaisada, 5/7 el cromo).
     * @param pasoMinimo cuanto se permite solapar antes de probar otra fila.
     * @param preferido tope de ancho: sin el, dos cartas en el carril de una
     *   tablet saldrian del tamanyo de un poster.
     * @param voladizo fraccion del alto del hueco que se reserva DEBAJO de la
     *   carta para lo que lleve enganchado.  Se aplica a todo el carril aunque
     *   solo una carta lleve algo: si no, la criatura equipada saldria mas
     *   pequenya que sus vecinas y pareceria otra cosa.
     * @param alineacionY 0 arriba, 1 abajo.  Las criaturas se pegan a la linea
     *   de combate, que es lo que hace que un ataque se lea como un avance.
     * @param alineacionX 0 izquierda, 1 derecha.  **Es lo que hace que la mesa
     *   sea un sitio y no una lista**: las tierras viven pegadas a la
     *   izquierda y el resto de permanentes a la derecha, tengan al otro grupo
     *   al lado o no.  Centrandolo todo, tus Llanuras **se mueven al centro de
     *   la pantalla en cuanto muere tu ultimo artefacto** - visto en el movil
     *   de QA -, y una carta que cambia de sitio sin que pase nada en la
     *   partida es exactamente lo que impide aprenderse la mesa.
     */
    fun repartir(
        cuantas: Int,
        ancho: Float,
        alto: Float,
        proporcion: Float,
        pasoMinimo: Float,
        preferido: Float = 132f,
        voladizo: Float = 0f,
        alineacionY: Float = 0.5f,
        alineacionX: Float = 0.5f,
        filasMaximas: Int = FILAS_MAXIMAS,
        huecoFilas: Float = 3f,
    ): Carril {
        if (cuantas <= 0 || ancho <= 1f || alto <= 1f) return CARRIL_VACIO

        // LA ELECCION DEL NUMERO DE FILAS, y es toda la inteligencia de esto.
        //
        // Para cada candidato se calcula **el ancho de carta mas grande que
        // sigue cabiendo**, y gana el que da la carta mas grande.  No hay
        // ninguna regla escrita a mano del tipo "con mas de diez cartas, dos
        // filas": esa regla siempre se equivoca en el caso raro, y aqui el caso
        // raro es lo normal (una mesa de Commander en el turno 12).
        //
        // El empate lo gana el numero de filas MENOR - se recorre en orden y
        // hace falta ganar por medio dp - porque una fila se lee como una linea
        // de batalla y dos ya no.
        var mejorFilas = 1
        var mejorAncho = 0f
        var mejorAltoFila = 0f
        val tope = min(filasMaximas, cuantas)
        for (filas in 1..tope) {
            val porFila = ceilDiv(cuantas, filas)
            val altoFila = (alto - huecoFilas * (filas - 1)) / filas
            if (altoFila <= 1f) continue
            // El voladizo se le quita al ALTO DE LA CARTA, no al del hueco: lo
            // enganchado cuelga dentro del sitio del carril y nunca encima del
            // carril de al lado, que es donde estan tus tierras.
            val utilizable = altoFila * (1f - voladizo)
            // Lo mas ancha que puede ser una carta con `porFila` cartas y el
            // solape permitido:  ancho >= w + paso*(n-1) >= w*(1 + p*(n-1))
            val porAncho =
                if (porFila <= 1) ancho else ancho / (1f + pasoMinimo * (porFila - 1))
            val w = min(preferido, min(utilizable * proporcion, porAncho))
            if (w > mejorAncho + 0.5f) {
                mejorAncho = w
                mejorFilas = filas
                mejorAltoFila = altoFila
            }
        }
        if (mejorAncho <= 0f) return CARRIL_VACIO

        // EL SUELO, y con su propio tope.
        //
        // Subir hasta ANCHO_MINIMO es lo correcto cuando lo que aprieta es el
        // ancho - entonces se solapa mas y ya esta -, pero **nunca por encima
        // de lo que cabe de alto**: una carta mas alta que su carril se sale
        // por arriba y se mete en el campo del rival, que es justo el fallo que
        // Compose no denuncia (recorta y calla).
        val porAlto = mejorAltoFila * (1f - voladizo) * proporcion
        val anchoBaldosa = max(mejorAncho, min(ANCHO_MINIMO, porAlto))
        val altoBaldosa = anchoBaldosa / proporcion
        val altoHueco = altoBaldosa / (1f - voladizo)

        val filas = mejorFilas
        val porFila = ceilDiv(cuantas, filas)

        // EL PASO.  Con sitio de sobra, un hueco proporcional a la carta y no
        // un numero fijo: asi tres cartas en una tablet respiran igual que tres
        // en un movil.
        val aire = max(4f, anchoBaldosa * 0.08f)
        val pasoIdeal = anchoBaldosa + aire
        val paso =
            if (porFila <= 1) 0f
            else max(
                anchoBaldosa * PASO_ABSOLUTO,
                min(pasoIdeal, (ancho - anchoBaldosa) / (porFila - 1)),
            )

        val altoTotal = altoHueco * filas + huecoFilas * (filas - 1)
        val y0 = (alto - altoTotal).coerceAtLeast(0f) * alineacionY.coerceIn(0f, 1f)

        val huecos = ArrayList<Hueco>(cuantas)
        var puestas = 0
        for (fila in 0 until filas) {
            // LA FILA LLENA PRIMERO.  Trece criaturas en dos filas son 7 y 6, y
            // la de 7 va delante: asi la linea de arriba marca el ancho y la de
            // abajo queda centrada dentro, que es como se lee un grupo - y no
            // como se lee una lista que se quedo corta.
            val quedan = cuantas - puestas
            val enEsta = min(porFila, quedan)
            if (enEsta <= 0) break
            val anchoFila = anchoBaldosa + paso * (enEsta - 1)
            val x0 = (ancho - anchoFila).coerceAtLeast(0f) * alineacionX.coerceIn(0f, 1f)
            val y = y0 + fila * (altoHueco + huecoFilas)
            for (i in 0 until enEsta) {
                huecos += Hueco(x0 + paso * i, y, anchoBaldosa, altoHueco)
            }
            puestas += enEsta
        }

        return Carril(
            anchoBaldosa = anchoBaldosa,
            altoBaldosa = altoBaldosa,
            filas = filas,
            paso = paso,
            huecos = huecos,
            // Solapada de verdad, no "podria estarlo": es lo que decide si la
            // baldosa mueve su fuerza de sitio, y moverla sin necesidad seria
            // cambiar de sitio el numero que mas se mira, por nada.
            solapada = huecos.size > 1 && paso < anchoBaldosa - 0.5f,
        )
    }

    /**
     * LA TIRA DEL NOMBRE de una baldosa de alto [alto], en dp.
     *
     * La misma cuenta que pinta la baldosa (`CardMini`): un 19% con topes.  Esta
     * aqui porque la cascada la necesita para saber cuanto tiene que asomar
     * cada carta, y dos copias del mismo numero acabarian divergiendo.
     */
    fun tiraDeNombre(alto: Float): Float = (alto * 0.19f).coerceIn(18f, 23f)

    /**
     * LAS TIERRAS EN CASCADA: cada una un poco mas abajo que la anterior,
     * ensenyando **su tira de nombre entera**.  Decision 122.
     *
     * El solape horizontal (ver [PASO_TIERRAS]) tapaba el canto derecho, y en
     * una baldosa el nombre empieza a la izquierda y sigue hacia la derecha: se
     * leia *"Temple of tl"*, *"Blighted Wo"*, *"Graypelt Ref"* (captura de una
     * partida de Commander, 23-09-2026).  Solapando hacia abajo lo que queda a
     * la vista es **la tira de arriba entera**, que es justo el nombre.
     *
     * Columnas de cascada una al lado de otra, y el numero de columnas se elige
     * como las filas de [repartir]: la cuenta que da la carta mas grande.  Una
     * columna de diez nombres en un carril bajo no cabe; cinco columnas de dos,
     * si.
     *
     * @param tipos que tierra es cada una (la misma cadena, la misma tierra), en
     *   el orden de las cartas.  Si caben, **cada tierra en su columna** y las
     *   columnas ordenadas por esa cadena (decision 912; Discord, 28-12-2026:
     *   *"There are forests and swamp in this pile"*).  Solo cuando sale al
     *   MISMO tamanyo de carta: si no, las columnas mezcladas de siempre.
     * @return null si ni asi cabe una carta que se reconozca.  Entonces el
     *   carril vuelve al solape horizontal, que aguanta mas cartas por
     *   centimetro: mejor un nombre cortado que una carta fuera de la pantalla.
     */
    fun repartirEnCascada(
        cuantas: Int,
        ancho: Float,
        alto: Float,
        proporcion: Float,
        preferido: Float = 132f,
        alineacionY: Float = 0.5f,
        alineacionX: Float = 0.5f,
        hueco: Float = 4f,
        tipos: List<String> = emptyList(),
    ): Carril? {
        if (cuantas <= 0 || ancho <= 1f || alto <= 1f) return null
        var mejorAncho = 0f
        var mejorColumnas = 1
        for (columnas in 1..cuantas) {
            val porColumna = ceilDiv(cuantas, columnas)
            // El alto de la carta con `porColumna - 1` tiras asomando encima.
            // La tira depende del alto y el alto de la tira: dos vueltas bastan
            // para que se estabilice (la tira tiene topes a 18 y 23).
            var altoCarta = alto
            repeat(3) {
                altoCarta = alto - (porColumna - 1) * (tiraDeNombre(altoCarta) + 2f)
            }
            if (altoCarta <= 1f) continue
            val porAncho = (ancho - hueco * (columnas - 1)) / columnas
            val w = min(preferido, min(altoCarta * proporcion, porAncho))
            if (w > mejorAncho + 0.5f) {
                mejorAncho = w
                mejorColumnas = columnas
            }
        }
        // Por debajo del minimo no se reconoce la carta: que decida el solape.
        if (mejorAncho < ANCHO_MINIMO * 1.3f) return null

        val altoBaldosa = mejorAncho / proporcion
        val bajada = tiraDeNombre(altoBaldosa) + 2f
        // Por columnas y en el orden del motor: la primera carta arriba del
        // todo, y cada una encima de la anterior - asi se ve el nombre de todas
        // y la ultima entera.
        val reparto = columnasPorTipo(
            cuantas, tipos,
            caben = 1 + ((alto - altoBaldosa + 0.5f) / bajada).toInt().coerceAtLeast(0),
            columnasQueCaben = ((ancho + hueco + 0.5f) / (mejorAncho + hueco)).toInt(),
        ) ?: (0 until cuantas).chunked(ceilDiv(cuantas, mejorColumnas))
        val porColumna = reparto.maxOf { it.size }
        val usadas = reparto.size
        val anchoTotal = mejorAncho * usadas + hueco * (usadas - 1)
        val x0 = (ancho - anchoTotal).coerceAtLeast(0f) * alineacionX.coerceIn(0f, 1f)
        val altoColumna = altoBaldosa + bajada * (porColumna - 1)
        val y0 = (alto - altoColumna).coerceAtLeast(0f) * alineacionY.coerceIn(0f, 1f)

        val huecos = arrayOfNulls<Hueco>(cuantas)
        val tapadas = HashSet<Int>()
        reparto.forEachIndexed { col, cartas ->
            cartas.forEachIndexed { fila, i ->
                huecos[i] = Hueco(
                    x0 + col * (mejorAncho + hueco), y0 + fila * bajada, mejorAncho, altoBaldosa,
                )
                if (fila < cartas.size - 1) tapadas += i
            }
        }
        return Carril(
            anchoBaldosa = mejorAncho,
            altoBaldosa = altoBaldosa,
            filas = porColumna,
            paso = 0f,
            huecos = huecos.requireNoNulls().toList(),
            // A lo ANCHO no tapa nada: la fuerza no tiene que cambiar de canto.
            solapada = false,
            tapadas = tapadas,
        )
    }

    /**
     * Cada tierra en su columna (o en varias, si no cabe en una), o null si no
     * hay nada que separar o no caben tantas columnas.  Las cartas van por su
     * numero de orden: dentro de una columna conservan el suyo.
     */
    private fun columnasPorTipo(
        cuantas: Int, tipos: List<String>, caben: Int, columnasQueCaben: Int,
    ): List<List<Int>>? {
        if (tipos.size != cuantas) return null
        val porTipo = (0 until cuantas).groupBy { tipos[it] }
        if (porTipo.size < 2 || porTipo.size > columnasQueCaben) return null
        return porTipo.toSortedMap().values
            .flatMap { it.chunked(ceilDiv(it.size, ceilDiv(it.size, caben))) }
            .takeIf { it.size <= columnasQueCaben }
    }

    /**
     * COMO SE REPARTE EL ANCHO ENTRE TIERRAS Y EL RESTO DE PERMANENTES.
     *
     * A proporcion de cuantas cartas tiene cada grupo, **con un suelo**: es la
     * misma cuenta que el escritorio (`PlayerField.layoutChildren`), y el suelo
     * existe por un fallo real de alli - un encantamiento suelto al lado de
     * diez tierras se llevaba 1/11 del carril, o sea menos de lo que mide una
     * carta, y salia cortado.
     *
     * Devuelve el ancho de las TIERRAS; el resto es del otro grupo.
     *
     * ⚠️ Los dos grupos conservan su lado aunque uno este vacio: la decision 82
     * dice que no se fusionan categorias jamas, y eso vale tambien cuando
     * fusionarlas seria comodo.
     */
    fun repartirRetaguardia(tierras: Int, permanentes: Int, ancho: Float, hueco: Float): Float {
        if (tierras <= 0) return 0f
        if (permanentes <= 0) return ancho
        val util = max(60f, ancho - hueco)
        var w = util * tierras / (tierras + permanentes).toFloat()
        val suelo = min(util / 2f, ANCHO_MINIMO * 1.6f)
        if (w < suelo) w = suelo
        if (util - w < suelo) w = util - suelo
        return w
    }
}

/** Division entera hacia arriba.  Se usa lo bastante como para tener nombre. */
internal fun ceilDiv(a: Int, b: Int): Int = ceil(a / b.toFloat()).toInt()

/**
 * Cuanto del hueco se lleva lo enganchado cuando hay algo enganchado: el 26%
 * con dos cartas detras.  Ver [voladizoDeEnganches].
 */
internal const val VOLADIZO_ENGANCHADAS = 0.26f

/**
 * Cuanto del hueco se reserva ARRIBA para que asomen las tiras de nombre de lo
 * enganchado (decision 534), segun cuantas cartas detras lleve la anfitriona
 * que mas lleve del carril (se ven tres como mucho).  Con una, lo justo para
 * su nombre; con tres, cada tira asoma algo menos, para que la criatura - de
 * quien hay que leer la fuerza - no se quede diminuta.
 */
internal fun voladizoDeEnganches(cuantas: Int): Float = when {
    cuantas <= 0 -> 0f
    cuantas == 1 -> 0.18f
    cuantas == 2 -> VOLADIZO_ENGANCHADAS
    else -> 0.32f
}

/**
 * UN CARRIL DE LA MESA, pintado.
 *
 * Pone cada baldosa en el hueco que le da [Tablero.repartir] y **nada mas**: no
 * decide nada de la partida, no toca el motor y no reordena las cartas - el
 * orden lo manda el motor, y en una mesa el orden de entrada es lo unico que
 * hace que una carta no salte de sitio al girarla.
 *
 * Tres cosas que no se ven y sostienen el resto:
 *
 * - **El reparto se memoriza** por lo que de verdad lo cambia (cuantas cartas,
 *   el hueco, el ajuste de baldosa).  Recalcularlo en cada fotograma seria
 *   trabajo tirado el 99% del tiempo, que es la regla de bateria de la §7.1.
 * - **La posicion se anima y el tamanyo no.**  Una carta que se mueve arrastra
 *   la mirada; una que ademas cambia de tamanyo cada fotograma obliga a medir
 *   de nuevo el carril entero sesenta veces por segundo.  160 ms de movimiento
 *   es lo que hace falta; el tamanyo salta dentro de ese movimiento y no se ve.
 * - **El orden de pintado es el orden de solape**: la de la derecha va encima,
 *   y lo que el motor esta esperando se sube del todo con `zIndex` para que no
 *   pueda quedar debajo de nada.
 */
@Composable
internal fun CarrilDeMesa(
    pilas: List<PilaDeMesa>,
    haciaArriba: Boolean,
    arrastrable: Boolean,
    soloArte: Boolean,
    pasoMinimo: Float,
    etiqueta: String,
    onTocar: (Int) -> Unit,
    onSoltar: (Int, Arrastre.Blanco?) -> Unit,
    modifier: Modifier = Modifier,
    alineacionY: Float = 0.5f,
    alineacionX: Float = 0.5f,
    preferido: Float = 132f,
    /**
     * En cascada hacia abajo en vez de solapadas a lo ancho.  Solo las tierras:
     * ver [Tablero.repartirEnCascada].  Si no cabe, vuelve al solape normal.
     */
    cascada: Boolean = false,
    /**
     * Lo que ocupan los botones en el borde derecho (decision 934).  La fila solo se
     * aparta si llegaria a tocarlos: con sitio de sobra sigue centrada donde siempre.
     */
    rinconDerecho: Float = 0f,
) {
    BoxWithConstraints(modifier.semantics { contentDescription = etiqueta }) {
        if (pilas.isEmpty()) return@BoxWithConstraints
        val ancho = maxWidth.value
        val alto = maxHeight.value
        val proporcion = proporcionDeBaldosa(soloArte)
        // Lo enganchado asoma por encima de su anfitriona y **se le quita el
        // sitio a la carta, no al carril de al lado**.  Reportado en el
        // escritorio el 20-09-2026: lo que se dibuja fuera de su hueco acaba
        // encima de tus tierras, y como el recorte deja pasar el dedo, ahi se
        // pelean por el toque dos cartas de carriles distintos.
        val voladizo = voladizoDeEnganches(pilas.maxOfOrNull { it.cara.enganchadas.size } ?: 0)
        // El ajuste de tamanyo (decision 929).
        @Suppress("NAME_SHADOWING")
        val preferido = TamanoDeMesa.tope(preferido, alto * (1f - voladizo) * proporcion)
        val legible = Tablero.ANCHO_LEGIBLE * TamanoDeMesa.factor
        // Que tierra es cada una, para no mezclarlas en una columna (decision
        // 912): `ordenTierra` ya trae el color y el nombre.  Con las tierras por
        // el mana que dan (decision 762), el color y lo que dan.
        val tipos = remember(pilas, cascada) {
            if (!cascada) emptyList()
            else pilas.map { p ->
                p.cara.pilaPorMana?.let { p.cara.ordenTierra.substringBefore('|') + "|" + it }
                    ?: p.cara.ordenTierra
            }
        }
        val enCascada = remember(pilas.size, ancho, alto, proporcion, cascada, voladizo, tipos, preferido) {
            if (!cascada || voladizo > 0f) null
            else Tablero.repartirEnCascada(
                cuantas = pilas.size,
                ancho = ancho,
                alto = alto,
                proporcion = proporcion,
                preferido = preferido,
                alineacionY = alineacionY,
                alineacionX = alineacionX,
                tipos = tipos,
            )
        }
        // EN VERTICAL, SIN SOLAPE Y DESPLAZANDO (decision 417), si esta puesto.
        val sinSolape = LocalFilasDesplazables.current
        val carril = enCascada ?: remember(
            pilas.size, ancho, alto, proporcion, pasoMinimo, voladizo, alineacionY,
            alineacionX, preferido, sinSolape, legible, rinconDerecho,
        ) {
            if (sinSolape) {
                Tablero.repartirSinSolape(
                    cuantas = pilas.size,
                    ancho = ancho,
                    alto = alto,
                    proporcion = proporcion,
                    preferido = preferido,
                    voladizo = voladizo,
                    alineacionY = alineacionY,
                    alineacionX = alineacionX,
                    legible = legible,
                )
            } else {
                Tablero.sinTocarElRincon(ancho, rinconDerecho) { a ->
                    Tablero.repartir(
                        cuantas = pilas.size,
                        ancho = a,
                        alto = alto,
                        proporcion = proporcion,
                        pasoMinimo = pasoMinimo,
                        preferido = preferido,
                        voladizo = voladizo,
                        alineacionY = alineacionY,
                        alineacionX = alineacionX,
                    )
                }
            }
        }
        if (carril.vacio) return@BoxWithConstraints
        if (carril.anchoContenido > ancho) {
            CarrilDesplazable(pilas, carril, ancho, haciaArriba, arrastrable, soloArte, onTocar, onSoltar, voladizo)
            return@BoxWithConstraints
        }
        val densidad = LocalDensity.current

        pilas.forEachIndexed { i, p ->
            val hueco = carril.huecos.getOrNull(i) ?: return@forEachIndexed
            // ⚠️ CADA BALDOSA CON LA CLAVE DE SU CARTA (decision 439).  Sin
            // ella el estado (el destello del dano, el golpe de combate, la
            // posicion animada) era del HUECO: al morir una criatura, la de al
            // lado se movia a su hueco y heredaba su animacion a medias, que se
            // quedaba clavada (Discord, 19-10-2026: *"the cards just clip into
            // each other or stay on a weird position"* tras un bloqueo).
            androidx.compose.runtime.key(p.cara.id) {
            val x by animateFloatAsState(hueco.x, tween(160), label = "x")
            val y by animateFloatAsState(hueco.y, tween(160), label = "y")
            Box(
                Modifier
                    // Lo que el motor espera que toques nunca queda debajo de
                    // otra carta, pase lo que pase con el solape.
                    .zIndex(
                        when {
                            // Mientras declaras bloqueos (decision 732): el atacante al que le
                            // pones bloqueadoras y las parejas ya hechas, encima de su fila.
                            p.cara.atacanteActual -> 1200f
                            p.cara.emparejada -> 1100f + i
                            p.cara.seleccionable -> 1000f
                            p.cara.atacando || p.cara.bloqueando -> 500f + i
                            else -> i.toFloat()
                        }
                    )
                    .offset {
                        with(densidad) { IntOffset(x.dp.roundToPx(), y.dp.roundToPx()) }
                    }
                    .size(hueco.ancho.dp, hueco.alto.dp),
            ) {
                HuecoDeCarta(
                    c = p.cara,
                    cuantas = p.cuantas,
                    haciaArriba = haciaArriba,
                    arrastrable = arrastrable,
                    onTocar = onTocar,
                    onSoltar = onSoltar,
                    soloArte = soloArte,
                    comprimida = carril.solapada,
                    voladizo = voladizo,
                    idsDePila = if (p.cuantas > 1) p.todas.map { it.id } else emptyList(),
                    asomaLaTira = i in carril.tapadas,
                )
            }
            }
        }
    }
}

/**
 * LAS BALDOSAS DE UN CARRIL, puestas en su hueco.  Lo comparten el carril de
 * siempre y el que se desplaza.
 */
@Composable
private fun BaldosasDeCarril(
    pilas: List<PilaDeMesa>,
    carril: Tablero.Carril,
    haciaArriba: Boolean,
    arrastrable: Boolean,
    soloArte: Boolean,
    onTocar: (Int) -> Unit,
    onSoltar: (Int, Arrastre.Blanco?) -> Unit,
    voladizo: Float,
    /** Lo enganchado asoma a la IZQUIERDA, como en Forge (decision 551). */
    lateral: Boolean = false,
) {
    val densidad = LocalDensity.current
    pilas.forEachIndexed { i, p ->
        val hueco = carril.huecos.getOrNull(i) ?: return@forEachIndexed
        // Con la clave de su carta, como en el carril de siempre (decision 439).
        androidx.compose.runtime.key(p.cara.id) {
        val x by animateFloatAsState(hueco.x, tween(160), label = "x")
        val y by animateFloatAsState(hueco.y, tween(160), label = "y")
        Box(
            Modifier
                .zIndex(
                    when {
                        // Mientras declaras bloqueos (decision 732): el atacante al que le
                        // pones bloqueadoras y las parejas ya hechas, encima de su fila.
                        p.cara.atacanteActual -> 1200f
                        p.cara.emparejada -> 1100f + i
                        p.cara.seleccionable -> 1000f
                        p.cara.atacando || p.cara.bloqueando -> 500f + i
                        else -> i.toFloat()
                    }
                )
                .offset {
                    with(densidad) { IntOffset(x.dp.roundToPx(), y.dp.roundToPx()) }
                }
                .size(hueco.ancho.dp, hueco.alto.dp),
        ) {
            HuecoDeCarta(
                c = p.cara,
                cuantas = p.cuantas,
                haciaArriba = haciaArriba,
                arrastrable = arrastrable,
                onTocar = onTocar,
                onSoltar = onSoltar,
                soloArte = soloArte,
                comprimida = carril.solapada,
                voladizo = voladizo,
                idsDePila = if (p.cuantas > 1) p.todas.map { it.id } else emptyList(),
                lateral = lateral,
            )
        }
        }
    }
}

/**
 * EL CARRIL QUE SE DESPLAZA (decision 417): las cartas una al lado de otra,
 * sin solapar, y el dedo las mueve a los lados.
 *
 * - **El gesto no se pelea con el arrastre**: la baldosa ya decide por la
 *   direccion (`arrastrable`, en `Arrastre`): vertical juega la carta,
 *   horizontal se queda para el carril.  Viene de cuando las filas eran listas.
 * - **Las de fuera se cuentan en los bordes** ("‹ 3", "2 ›"), y tocar la
 *   pastilla avanza.  Es lo que no tenia la `LazyRow` que se quito: sin eso, lo
 *   que hay en tu mesa no se sabe mirando.
 * - **Las flechas no se salen**: el carril publica su recorte
 *   ([LocalRecorteDeCarril]) y una carta que queda fuera se ancla al borde,
 *   como en el escritorio.
 * - Lo que el motor te pide elegir se acerca solo si estaba fuera: un "elige
 *   una criatura" no puede depender de que se te ocurra desplazar.
 */
@Composable
private fun CarrilDesplazable(
    pilas: List<PilaDeMesa>,
    carril: Tablero.Carril,
    ancho: Float,
    haciaArriba: Boolean,
    arrastrable: Boolean,
    soloArte: Boolean,
    onTocar: (Int) -> Unit,
    onSoltar: (Int, Arrastre.Blanco?) -> Unit,
    voladizo: Float,
    lateral: Boolean = false,
) {
    val desplazamiento = rememberScrollState()
    val densidad = LocalDensity.current
    val corrutinas = rememberCoroutineScope()
    // AL SOLTAR, A UNA CARTA ENTERA (decision 430): el carril se para donde lo
    // deje el dedo, y eso eran cartas cortadas por la mitad.  En cuanto deja de
    // moverse se lleva al principio de la carta mas cercana; con la carta
    // ajustada al ancho (Tablero.repartirSinSolape), se ven todas enteras.
    val pasoPx = carril.paso * densidad.density
    androidx.compose.runtime.LaunchedEffect(desplazamiento.isScrollInProgress, pasoPx) {
        if (!desplazamiento.isScrollInProgress && pasoPx > 1f) {
            // Con huecos de anchos distintos (la fila de Forge), al principio
            // del hueco mas cercano.
            val fin = desplazamiento.maxValue
            val paradas = if (carril.pasoVariable) {
                carril.huecos.map { (it.x * densidad.density).toInt() }
            } else {
                listOf((kotlin.math.round(desplazamiento.value / pasoPx) * pasoPx).toInt())
            }
            // EL FINAL TAMBIEN ES UNA PARADA (Discord, 10-11-2026): el tope del
            // desplazamiento casi nunca cae en el principio de una carta, asi que
            // al llevar la fila hasta el final la parada mas cercana quedaba
            // ANTES y la fila volvia sola: la ultima carta no se veia entera
            // nunca.  Con el final entre las paradas, se queda ahi.
            val destino = (paradas.map { it.coerceIn(0, fin) } + fin)
                .minByOrNull { kotlin.math.abs(it - desplazamiento.value) } ?: desplazamiento.value
            if (destino != desplazamiento.value) desplazamiento.animateScrollTo(destino)
        }
    }
    var recorte by remember { mutableStateOf<Rect?>(null) }
    val pxPorDp = densidad.density
    // Lo que se ve, en dp del contenido.
    val desde = desplazamiento.value / pxPorDp
    val hasta = desde + ancho
    val fueraIzq = carril.huecos.count { it.x + it.ancho * 0.5f < desde }
    val fueraDer = carril.huecos.count { it.x + it.ancho * 0.5f > hasta }

    // Lo que el motor espera que toques, a la vista.
    val pedida = pilas.indexOfFirst { it.cara.seleccionable }
    androidx.compose.runtime.LaunchedEffect(pedida, carril) {
        val h = carril.huecos.getOrNull(pedida) ?: return@LaunchedEffect
        if (h.x < desde || h.x + h.ancho > hasta) {
            desplazamiento.animateScrollTo(((h.x - (ancho - h.ancho) / 2f) * pxPorDp).toInt().coerceAtLeast(0))
        }
    }

    Box(Modifier.size(ancho.dp, androidx.compose.ui.unit.Dp.Unspecified).fillMaxHeight()) {
        Box(
            Modifier
                .fillMaxHeight()
                .width(ancho.dp)
                .onGloballyPositioned { recorte = it.boundsInRoot() }
                .horizontalScroll(desplazamiento),
        ) {
            androidx.compose.runtime.CompositionLocalProvider(LocalRecorteDeCarril provides recorte) {
                Box(Modifier.width(carril.anchoContenido.dp).fillMaxHeight()) {
                    BaldosasDeCarril(pilas, carril, haciaArriba, arrastrable, soloArte, onTocar, onSoltar, voladizo, lateral)
                }
            }
        }
        // Una pagina de cartas enteras: las que se ven (al menos una).
        val porPagina = max(1, kotlin.math.floor((ancho + 1f) / carril.paso).toInt())
        val paginaPx = (porPagina * pasoPx).toInt()
        if (fueraIzq > 0) {
            PastillaDeFuera("\u2039 $fueraIzq", Modifier.align(Alignment.CenterStart)) {
                corrutinas.launch { desplazamiento.animateScrollTo((desplazamiento.value - paginaPx).coerceAtLeast(0)) }
            }
        }
        if (fueraDer > 0) {
            PastillaDeFuera("$fueraDer \u203A", Modifier.align(Alignment.CenterEnd)) {
                corrutinas.launch { desplazamiento.animateScrollTo(desplazamiento.value + paginaPx) }
            }
        }
    }
}

/**
 * Cuanto asoma por la IZQUIERDA cada carta enganchada en la fila de Forge
 * (decision 551), en fraccion del ancho de la carta: su canto con el principio
 * del nombre, como en el Forge de movil.  La criatura no encoge; el hueco crece.
 */
internal const val ASOMA_LATERAL = 0.24f

/**
 * UNA FILA DE LA MESA DE FORGE (decision 551): las cartas al tamanyo que le da
 * la mesa - el mismo en todas las filas, que es lo que se pidio -, una al lado
 * de otra desde la izquierda, y si no caben la fila se desplaza con el carril
 * de siempre ([CarrilDesplazable]: sus pastillas, su recorte para las flechas y
 * lo que pide el motor acercandose solo).  Lo enganchado asoma a un lado.
 */
@Composable
internal fun FilaForge(
    pilas: List<PilaDeMesa>,
    anchoBaldosa: Float,
    altoBaldosa: Float,
    haciaArriba: Boolean,
    arrastrable: Boolean,
    soloArte: Boolean,
    etiqueta: String,
    onTocar: (Int) -> Unit,
    onSoltar: (Int, Arrastre.Blanco?) -> Unit,
    modifier: Modifier = Modifier,
) {
    BoxWithConstraints(modifier.semantics { contentDescription = etiqueta }) {
        if (pilas.isEmpty()) return@BoxWithConstraints
        val ancho = maxWidth.value
        val alto = maxHeight.value
        // Lo que ocupa cada una: su ancho, o su alto si esta girada (como en
        // Forge: gira entera, no encoge), mas lo que asoma lo enganchado.
        // En horizontal con las filas de Forge la girada encoge en su hueco,
        // como en la mesa de siempre (decision 766c): no ensancha la fila.
        val giroDeMesa = LocalFilasForge.current
        val anchos = pilas.map { p ->
            (if (p.cara.girada && !giroDeMesa) altoBaldosa else anchoBaldosa) +
                anchoBaldosa * ASOMA_LATERAL * kotlin.math.min(3, p.cara.enganchadas.size)
        }
        val aire = max(4f, anchoBaldosa * 0.08f)
        val carril = remember(anchos, ancho, alto, anchoBaldosa, altoBaldosa) {
            Tablero.repartirEnFila(anchos, anchoBaldosa, altoBaldosa, alto, ancho, aire)
        }
        if (carril.vacio) return@BoxWithConstraints
        if (carril.anchoContenido > ancho) {
            CarrilDesplazable(pilas, carril, ancho, haciaArriba, arrastrable, soloArte, onTocar, onSoltar,
                voladizo = 0f, lateral = true)
        } else {
            BaldosasDeCarril(pilas, carril, haciaArriba, arrastrable, soloArte, onTocar, onSoltar,
                voladizo = 0f, lateral = true)
        }
    }
}

/** "‹ 3": cuantas cartas del carril quedan fuera por ese lado.  Tocarla avanza. */
@Composable
private fun PastillaDeFuera(texto: String, modifier: Modifier, onTocar: () -> Unit) {
    Box(
        modifier
            .zIndex(2000f)
            .padding(horizontal = 2.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(Neo.Panel.copy(alpha = 0.88f))
            .clickable(onClick = onTocar)
            .padding(horizontal = 7.dp, vertical = 5.dp),
    ) {
        Text(texto, color = Neo.Acento, style = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.Bold))
    }
}

/**
 * EN VERTICAL, LAS FILAS SIN SOLAPE Y QUE SE DESPLAZAN (decision 417).  Lo pone
 * la mesa: verdadero con la mesa en vertical y el ajuste encendido (de fabrica).
 */
internal val LocalFilasDesplazables = androidx.compose.runtime.compositionLocalOf { false }

/** El ajuste, leido una vez y vivo al cambiarlo.  Ver [LocalFilasDesplazables]. */
internal object FilasDesplazables {
    var encendido by mutableStateOf(true)
    private var leido = false

    fun asegurarLeido() {
        if (!leido) {
            leido = true
            encendido = leer()
        }
    }

    fun leer(): Boolean =
        runCatching { Ajustes.leerBool(Ajustes.MESA_FILAS_DESPLAZABLES, true) }.getOrDefault(true)
}

/**
 * EL MOTOR ESTA ESPERANDO QUE SENYALES ALGO.
 *
 * Lo pone la mesa una sola vez y lo leen todas las baldosas, que es la unica
 * forma sensata de hacerlo: la pregunta es **de la partida**, no de la carta, y
 * pasarla por parametro obligaria a atravesar seis composables a los que no les
 * importa.  Es la misma razon que [LocalPantallaCorta].
 *
 * Lo que hace con el dato cada baldosa es apagarse si no vale.  Es la seccion
 * 15 del encargo - *"la mesa comunica: estas se pueden elegir"* - y contesta a
 * un caso muy concreto de jugar: "elige una criatura" con veinte permanentes en
 * la mesa, donde antes habia que ir tocando a ver cual respondia.
 *
 * Falso fuera de una eleccion, o sea casi siempre: entonces no se apaga nada y
 * no cuesta ni un fotograma.
 */
internal val LocalApuntando = androidx.compose.runtime.staticCompositionLocalOf { false }

/**
 * LOS OBJETIVOS DE LO DE ARRIBA DE LA PILA (decision 443): cartas y jugadores
 * por id, con el borde violeta de las flechas de la pila.  Discord, 20-10-2026:
 * *"it's not clear enough to me which permanents or players are being
 * targeted ... highlight its targets with a red outline"*.  Las flechas ya
 * estaban (decision 151), pero con la mesa llena una flecha fina se pierde.
 */
internal class ObjetivosDePila(val cartas: Set<Int> = emptySet(), val jugadores: Set<Int> = emptySet())

internal val LocalObjetivosDePila = androidx.compose.runtime.compositionLocalOf { ObjetivosDePila() }
