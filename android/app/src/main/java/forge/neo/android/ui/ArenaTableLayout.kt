package forge.neo.android.ui

import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.layout.layout
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.compose.ui.unit.sp

/**
 * EL TABLERO.  Cuatro carriles y una linea de combate en medio, y nada mas.
 *
 * Lo que antes vivia aqui y ya no: la barra de cada jugador, la mano, el carril
 * de la pila y el panel de combate.  Todo eso **flota ahora** (ver
 * `MesaOverlays.kt`), y lo que queda dentro del tablero son cartas.  Es el
 * cambio que pedia el encargo en su seccion 2 y el que se ve en las capturas de
 * Arena: arriba el rival, abajo tu, en medio el combate, y ni un panel.
 *
 * El reparto vertical, de arriba abajo:
 *
 *     retaguardia del rival      (sus tierras a la izquierda, lo demas a la derecha)
 *     criaturas del rival        pegadas a la linea
 *     ─────────── linea de combate ───────────
 *     tus criaturas              pegadas a la linea
 *     tu retaguardia
 *
 * Las criaturas se pegan a la linea **por los dos lados** y las retaguardias se
 * van a los bordes: asi un ataque se lee como un avance hacia el centro sin
 * tener que leer nada, que es lo que pide la seccion 14 del encargo.  Es la
 * misma disposicion que el escritorio (`PlayerField`) y la misma que Arena.
 */
@Composable
internal fun ArenaMesa(
    mesa: TableSnapshot,
    arriba: PlayerSnapshot?,
    yo: PlayerSnapshot?,
    onTocarCarta: (Int) -> Unit,
    onTocarJugador: (Int) -> Unit,
    onSoltar: (Int, Arrastre.Blanco?) -> Unit,
    onAbrirZona: (Int, String) -> Unit,
    /** Ver las tierras de ese jugador en grande (decision 336); recibe su id. */
    onVerTierras: (Int) -> Unit = {},
    /**
     * EL RINCON QUE SE LLEVAN LOS BOTONES, y que tu retaguardia no puede usar.
     *
     * Flotar encima del tablero es lo correcto para un cartel que se lee, y
     * **no lo es para un boton**: el boton se come el toque de lo que haya
     * debajo.  Visto en el movil de QA: con "Pasar" encendido, tu Howling Mine
     * quedaba **entera detras del boton** - ni se veia ni se podia activar, y
     * sin dar ningun error.
     *
     * Asi que la banda de atras de tu mitad se aparta lo que ocupan, y solo
     * mientras existen.  Es la unica cosa de la pantalla que si encoge el
     * tablero, y encoge **un rincon**, no el tablero entero como hacia el
     * carril de la pila.
     */
    reservaDeBotones: Dp = 0.dp,
    /**
     * TODOS LOS RIVALES A LA VEZ, EN CUADRICULA (decisiones 489 y 490): la mesa
     * en casillas, como sentados alrededor.  Tu abajo a la derecha y los
     * rivales en el orden de turno: abajo a la izquierda, arriba a la
     * izquierda, arriba a la derecha.  Con dos rivales, los dos arriba y tu
     * abajo entero.  Vacio (o uno solo) = el de siempre: solo [arriba].
     *
     * Hubo tambien "en filas" (una franja por rival arriba) y se quito: Ana,
     * jugandolo, "no se entiende".
     */
    todosLosRivales: List<PlayerSnapshot> = emptyList(),
) {
    if (todosLosRivales.size > 1) {
        MesaEnCuadricula(mesa, yo, todosLosRivales, onTocarCarta, onTocarJugador, onSoltar, onAbrirZona,
            onVerTierras, reservaDeBotones)
        return
    }
    val turno = colorDelTurno(mesa, yo)
    Column(Modifier.fillMaxSize()) {
        Box(Modifier.weight(1f).fillMaxWidth().brilloDeTurno(turno.takeIf { mesa.deTurno != yo?.id }, abajo = true)) {
            arriba?.let {
                CampoDeJugador(it, true, mesa, onTocarCarta, onSoltar, onAbrirZona = onAbrirZona,
                    onVerTierras = onVerTierras)
            }
        }
        LineaDeCombate(mesa.combate.isNotEmpty(), turno, mesa.fase, mesa.faseMotor)
        Box(Modifier.weight(1f).fillMaxWidth().brilloDeTurno(turno.takeIf { mesa.deTurno == yo?.id }, abajo = false)) {
            yo?.let {
                CampoDeJugador(it, false, mesa, onTocarCarta, onSoltar, reservaDeBotones, onAbrirZona)
            }
        }
    }
}

/**
 * El campo de un rival CON SU CHAPA ENTERA (retrato, vida, mano, estado), la
 * misma de la franja de arriba: con todos a la vista no hay pestanyas ni chapa
 * en el centro (Ana, 24-10-2026: "icono y vida etc tocable en cada lado de la
 * mesa").  Va en su propia linea, por fuera del campo - encima de las cartas
 * taparia justo lo que hay que tocar - y SIEMPRE ARRIBA de su casilla: en la
 * fila de abajo eso es junto a la linea de combate, porque debajo va la mano y
 * la taparia (Ana, con captura).  Tocarla es lo de siempre: elegir ese
 * jugador, o atacarle; y de ahi sale la flecha.
 */
@Composable
private fun CampoDeRival(
    r: PlayerSnapshot,
    superior: Boolean,
    mesa: TableSnapshot,
    onTocarCarta: (Int) -> Unit,
    onTocarJugador: (Int) -> Unit,
    onSoltar: (Int, Arrastre.Blanco?) -> Unit,
    onAbrirZona: (Int, String) -> Unit,
    onVerTierras: (Int) -> Unit,
    anchoMinimo: Dp = 0.dp,
) {
    Column(Modifier.fillMaxSize()) {
        LineaDeChapa(r, mesa, onTocarJugador, onAbrirZona)
        Box(Modifier.weight(1f).fillMaxWidth()) {
            CampoDeJugador(r, superior, mesa, onTocarCarta, onSoltar, onAbrirZona = onAbrirZona,
                onVerTierras = onVerTierras, anchoMinimo = anchoMinimo)
        }
    }
}

/** La chapa de un jugador en su linea, centrada: la de cada casilla con todos a la vista. */
@Composable
private fun LineaDeChapa(
    j: PlayerSnapshot,
    mesa: TableSnapshot,
    onTocarJugador: (Int) -> Unit,
    onAbrirZona: (Int, String) -> Unit,
) {
    Box(Modifier.fillMaxWidth().padding(vertical = 2.dp), contentAlignment = Alignment.Center) {
        ChapaDeJugador(
            j, mesa.esDeTurno(j.id), mesa.puedeElegirse(j.id),
            onTocarJugador, onAbrirZona,
            montonesEnLaMesa = true,
            anchoFijo = if (j.esLocal) 150.dp else null,
        )
    }
}

/**
 * LA MESA EN CUADRICULA (decision 490).  Dos filas con la linea de combate en
 * medio, como siempre; lo que cambia es que cada fila se parte en casillas.
 * Arriba, los rivales de enfrente (cartas hacia la linea, como el rival de
 * siempre); abajo, el que va justo despues de ti, a tu izquierda y orientado
 * como tu: sus criaturas tambien pegadas a la linea.
 */
@Composable
private fun MesaEnCuadricula(
    mesa: TableSnapshot,
    yo: PlayerSnapshot?,
    rivales: List<PlayerSnapshot>,
    onTocarCarta: (Int) -> Unit,
    onTocarJugador: (Int) -> Unit,
    onSoltar: (Int, Arrastre.Blanco?) -> Unit,
    onAbrirZona: (Int, String) -> Unit,
    onVerTierras: (Int) -> Unit,
    reservaDeBotones: Dp,
) {
    // Con tres o mas, el primero baja a tu lado y el resto va arriba.
    //
    // [rivales] son SOLO LOS QUE SIGUEN EN PIE, y es a proposito: al caer uno la
    // cuadricula se recoloca - con dos, los dos arriba y tu abajo entero -, y
    // eso te deja mas sitio a ti.  Se probo dejar a cada uno en su casilla con
    // el eliminado apagado, y Ana lo descarto: "me gustaba que cambiase de
    // sitio porque pasaba a dejarme mas espacio a mi".  Con un solo rival en
    // pie ya no llega aqui: es el uno contra uno de siempre (TableScreen).
    val aTuLado = if (rivales.size >= 3) rivales.first() else null
    val enfrente = if (aTuLado != null) rivales.drop(1) else rivales
    // LAS CARTAS SIN SOLAPE (Ana, con capturas tras una partida entera a cuatro:
    // "se me hacia dificil elegir atacantes o attachear algo porque estan las
    // cartas muy juntas").  Cada carril las pone lado a lado y se desplaza si no
    // caben - el modo de la decision 417 -, y el ancho de la banda se reparte
    // por lo que hay en cada carril ([LocalCuadricula]).
    Column(Modifier.fillMaxSize()) {
        CompositionLocalProvider(LocalFilasDesplazables provides true, LocalCuadricula provides true) {
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
        val anchoDeCasilla = maxWidth / enfrente.size.coerceAtLeast(1)
        Row(Modifier.fillMaxSize()) {
            enfrente.forEachIndexed { i, r ->
                if (i > 0) Box(Modifier.fillMaxHeight().width(1.dp).background(Neo.Borde))
                // LA DE ARRIBA A LA DERECHA DEJA SU CANTO A LA PILA Y AL COMBATE:
                // los dos flotan en el borde derecho (TableScreen) y en la
                // cuadricula caian justo encima de sus criaturas (visto en una
                // partida de cuatro IAs: un Sliver y una Fragmentada tapados
                // turno tras turno).  98 dp miden como mucho, y un respiro.
                //
                // ⚠️ SOLO SI SOBRA SITIO (Discord, 01-11-2026, con captura de un
                // movil en vertical: *"Top right player has cards on the board
                // but they're covered by some... invisible something"*).  En
                // vertical la casilla mide ~205 dp: el canto se comia la mitad y
                // el campo, que pide ANCHO_MINIMO_DE_CASILLA, se desplazaba
                // dentro de una ventana de 100 dp - de cada carta, una tira.  Ahi
                // es mejor que la carta de la pila tape algo un momento (se puede
                // apartar) que dejar un campo entero sin ver.
                val canto = if (i == enfrente.lastIndex &&
                    anchoDeCasilla >= CANTO_DE_LA_PILA + ANCHO_MINIMO_DE_CASILLA) CANTO_DE_LA_PILA else 0.dp
                Box(Modifier.weight(1f).fillMaxHeight().padding(end = canto)) {
                    CampoDeRival(r, true, mesa, onTocarCarta, onTocarJugador, onSoltar, onAbrirZona, onVerTierras,
                        ANCHO_MINIMO_DE_CASILLA)
                }
            }
        }
        }
        }
        LineaDeCombate(mesa.combate.isNotEmpty(), colorDelTurno(mesa, yo), mesa.fase, mesa.faseMotor)
        if (aTuLado == null) {
            // SOLO EN TU MITAD (dos rivales en pie: a tres, o a cuatro con uno
            // fuera), TU CAMPO ES EL DE SIEMPRE (decision 688; itch.io,
            // 16-11-2026, con capturas: *"set up the 3-player table the same way
            // it looks for just two players ... eliminating horizontal
            // scrolling, and keeping everything in a single line"*; Ana: *"al
            // final tienes el mismo sitio, por que no iba a ser la misma"*).
            // Tienes el mismo ancho que en el uno contra uno, asi que nada de
            // casilla: ni carriles desplazables ni chapa encima (va junto a la
            // mano, como siempre: TableScreen), sino las dos bandas de siempre.
            Box(Modifier.weight(1f).fillMaxWidth()) {
                yo?.let {
                    // Lo mismo que ArenaMesa en el uno contra uno.
                    CampoDeJugador(it, false, mesa, onTocarCarta, onSoltar, reservaDeBotones, onAbrirZona)
                }
            }
            return@Column
        }
        CompositionLocalProvider(LocalFilasDesplazables provides true, LocalCuadricula provides true) {
        Row(Modifier.weight(1f).fillMaxWidth()) {
            if (aTuLado != null) {
                Box(Modifier.weight(1f).fillMaxHeight()) {
                    CampoDeRival(aTuLado, false, mesa, onTocarCarta, onTocarJugador, onSoltar, onAbrirZona, onVerTierras,
                        ANCHO_MINIMO_DE_CASILLA)
                }
                Box(Modifier.fillMaxHeight().width(1.dp).background(Neo.Borde))
            }
            // TU CHAPA TAMBIEN EN TU CASILLA, arriba como las demas: en la
            // cuadricula la franja de la mano no la lleva (TableScreen).
            Column(Modifier.weight(1f).fillMaxHeight()) {
                yo?.let { LineaDeChapa(it, mesa, onTocarJugador, onAbrirZona) }
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    yo?.let {
                        // Mas el rincon de los botones, que se come el borde derecho.
                        CampoDeJugador(it, false, mesa, onTocarCarta, onSoltar, reservaDeBotones, onAbrirZona,
                            anchoMinimo = ANCHO_MINIMO_DE_CASILLA + reservaDeBotones)
                    }
                }
            }
        }
    }
    }
}

/**
 * En la cuadricula: el ancho de una banda sola se reparte por cuantas pilas
 * lleva cada carril, no a pesos fijos.  Con nueve criaturas y dos artefactos,
 * las criaturas iban apretadas en su carril y al lado sobraba medio campo.
 */
internal val LocalCuadricula = androidx.compose.runtime.compositionLocalOf { false }

/**
 * Lo que ocupan en el borde derecho los botones apilados (decision 934), en dp: "Fin de turno"
 * mide 92 y con letra grande algo mas.  Solo el de arriba llega a tu fila de criaturas.
 */
private const val ANCHO_DE_LOS_BOTONES = 112f

/**
 * EN HORIZONTAL, LAS CARTAS DEL CAMPO EN LAS FILAS DE FORGE (decision 766):
 * todo lo demas de la mesa se queda como esta.  Lo pone TableScreen.
 */
internal val LocalFilasForge = androidx.compose.runtime.compositionLocalOf { false }

/**
 * Las dos filas de un jugador, como `CampoForge` del vertical: con criaturas,
 * delante las criaturas y detras las tierras y lo demas; sin criaturas, delante
 * lo demas y detras las tierras.  Las dos del mismo alto (la mitad del campo) y
 * la carta entera, y si no caben, la fila se desplaza.  La de atras de tu campo
 * deja su rincon a los botones, como la de siempre.
 */
@Composable
private fun FilasForgeDelCampo(
    j: PlayerSnapshot,
    superior: Boolean,
    mesa: TableSnapshot,
    onTocar: (Int) -> Unit,
    onSoltar: (Int, Arrastre.Blanco?) -> Unit,
    reservaDeBotones: Dp,
    modifier: Modifier,
) {
    val criaturas = remember(j.criaturas, mesa.apilarFichas) { apilarIguales(j.criaturas, mesa.apilarFichas) }
    val tierras = remember(j.tierras, mesa.apilarFichas) { apilarIguales(j.tierras, mesa.apilarFichas) }
    val otros = remember(j.permanentes, mesa.apilarFichas) { apilarIguales(j.permanentes, mesa.apilarFichas) }
    val delante = if (criaturas.isEmpty()) otros else criaturas
    val detras = if (criaturas.isEmpty()) tierras else tierras + otros
    val serieDeMesa = remember(delante, detras) {
        (delante + detras).flatMap { p -> if (p.cara.ficha) listOf(p.cara) else p.todas }
    }
    CompositionLocalProvider(LocalSerieDeMesa provides serieDeMesa) {
        BoxWithConstraints(modifier) {
            // LAS CARTAS COMO EN LA MESA DE SIEMPRE (Ana con captura, 02-12-2026:
            // salian con el cromo entero aunque estuviera puesto "solo el arte",
            // y mas pequenyas).  Mismo dibujo (`mesa.soloArte`), mismo reparto de
            // alto entre las dos bandas (1,18 / 0,82, el de [CampoDeJugador]) y
            // el mismo tope de ancho que pone alli cada carril (132 las
            // criaturas, 96 las tierras, 110 el resto): o sea, el tamanyo que
            // tienen en la mesa normal cuando caben.  Lo unico distinto es que
            // aqui no encogen: la fila se desplaza.
            val proporcion = proporcionDeBaldosa(mesa.soloArte)
            val altoDelante = maxHeight * (1.18f / 2f)
            val altoDetras = maxHeight * (.82f / 2f)
            fun baldosa(altoFila: Dp, preferido: Float): Pair<Float, Float> {
                val sola = minOf(preferido, altoFila.value * proporcion).coerceAtLeast(20f)
                val ancho = TamanoDeMesa.tope(sola, sola)
                return ancho to ancho / proporcion
            }
            val (anchoDelante, altoBaldosaDelante) =
                baldosa(altoDelante, if (criaturas.isEmpty()) 110f else 132f)
            val (anchoDetras, altoBaldosaDetras) =
                baldosa(altoDetras, if (tierras.isEmpty()) 110f else 96f)
            val reserva = reservaDeBotones.coerceAtMost((maxWidth - ANCHO_MINIMO_DE_RETAGUARDIA).coerceAtLeast(0.dp))
            @Composable
            fun Delante() {
                FilaForge(
                    delante, anchoDelante, altoBaldosaDelante, superior,
                    arrastrable = j.esLocal, soloArte = mesa.soloArte,
                    etiqueta = if (criaturas.isEmpty()) tr("Permanentes no criatura") else tr("Criaturas"),
                    onTocar = onTocar, onSoltar = onSoltar,
                    modifier = Modifier.fillMaxWidth().height(altoDelante),
                )
            }
            @Composable
            fun Detras() {
                FilaForge(
                    detras, anchoDetras, altoBaldosaDetras, superior,
                    arrastrable = false, soloArte = mesa.soloArte,
                    etiqueta = tr("Tierras"),
                    onTocar = onTocar, onSoltar = onSoltar,
                    modifier = Modifier.fillMaxWidth().height(altoDetras)
                        .padding(end = if (j.esLocal) reserva else 0.dp),
                )
            }
            Column(Modifier.fillMaxSize()) {
                if (superior) {
                    Detras()
                    Delante()
                } else {
                    Delante()
                    Detras()
                }
            }
        }
    }
}

/** Lo que necesitan las cartas de una casilla de la cuadricula para no salir en tiras. */
private val ANCHO_MINIMO_DE_CASILLA get() = 320.dp * TamanoDeMesa.factor

/** El canto que deja la casilla de arriba a la derecha a la pila y al combate, cuando sobra sitio. */
private val CANTO_DE_LA_PILA = 104.dp

/** Lo que la banda de atras se queda como poco: dos cartas legibles (`Tablero.ANCHO_LEGIBLE`) y su hueco (decision 532). */
private val ANCHO_MINIMO_DE_RETAGUARDIA get() = 150.dp * TamanoDeMesa.factor

/**
 * LA LINEA DE COMBATE.  Un accidente del terreno, nunca un control.
 *
 * ⚠️ **Es una FRANJA de 14 dp, no una raya de 1.**  Con una raya, las dos filas
 * de criaturas quedaban pegadas - las dos se pegan a la linea, que es lo que
 * hay que hacer - y el resultado en el movil de QA era **una sola parrilla de
 * veinticuatro criaturas** donde no se veia donde acababa el rival y empezabas
 * tu.  Eso rompe lo unico que la seccion 5 del encargo pide entender sin leer:
 * arriba el rival, abajo tu, en medio el combate.
 *
 * Los 14 dp no son decoracion: son ademas **el sitio por donde avanza una
 * atacante** (un 16% de su alto) sin meterse en la fila de enfrente, y por
 * donde pasan las flechas.
 *
 * Los gestos la atraviesan: una linea que se comiera un toque seria un
 * bloqueador que no se puede declarar, y eso no da ningun error - simplemente
 * no pasa nada.  Se enciende mientras hay combate porque entonces es la
 * frontera que estan cruzando las flechas.
 */
/**
 * DE QUIEN ES EL TURNO, EN LA LINEA (decision 516, Discord 26-10-2026: *"I also
 * struggle to see whose turn it is sometimes.  The border around the name is
 * handy, but not very prominent"*).  Azul si es tuyo, naranja si es de un
 * rival; null si el ajuste esta apagado (Ajustes.LINEA_DE_TURNO) o no se sabe.
 * Solo Android: en el escritorio se ve bien (Ana).
 */
@Composable
internal fun colorDelTurno(mesa: TableSnapshot, yo: PlayerSnapshot?): Color? {
    if (!Ajustes.lineaDeTurno() || mesa.deTurno < 0) return null
    return if (yo != null && mesa.deTurno == yo.id) Neo.Acento else Neo.Aviso
}

/**
 * Un brillo MUY suave en la mitad de quien juega, desde la linea hacia dentro:
 * que se note de reojo sin tapar ni una carta.  Los gestos lo atraviesan (es un
 * dibujo de fondo).
 */
internal fun Modifier.brilloDeTurno(color: Color?, abajo: Boolean): Modifier =
    if (color == null) this else this.drawBehind {
        val franja = size.height * .35f
        val top = if (abajo) size.height - franja else 0f
        drawRect(
            brush = Brush.verticalGradient(
                if (abajo) listOf(Color.Transparent, color.copy(alpha = .13f))
                else listOf(color.copy(alpha = .13f), Color.Transparent),
                startY = top, endY = top + franja,
            ),
            topLeft = androidx.compose.ui.geometry.Offset(0f, top),
            size = androidx.compose.ui.geometry.Size(size.width, franja),
        )
    }

@Composable
internal fun LineaDeCombate(hayCombate: Boolean, turno: Color? = null, fase: Fase = Fase.NINGUNA, faseMotor: String = "") {
    // Con el color del turno (decision 516), la linea es la de quien juega, y
    // mas visible; el combate la engorda.  Sin el, como siempre.
    val tinta = turno ?: if (hayCombate) Neo.Peligro else Neo.Aviso
    val alfa = if (turno != null) .9f else if (hayCombate) .7f else .32f
    val grosor = if (turno != null) (if (hayCombate) 4.dp else 3.dp) else if (hayCombate) 2.dp else 1.dp
    val posiciones = LocalPosicionesDeMesa.current
    Box(
        Modifier.fillMaxWidth().height(14.dp)
            // Para que las atacantes no la pisen al adelantarse (decision 578).
            .onGloballyPositioned { coords ->
                if (posiciones != null && coords.isAttached) {
                    val a = coords.localToRoot(androidx.compose.ui.geometry.Offset.Zero)
                    val r = androidx.compose.ui.geometry.Rect(
                        a.x, a.y, a.x + coords.size.width, a.y + coords.size.height,
                    )
                    if (posiciones.lineaDeCombate != r) posiciones.lineaDeCombate = r
                }
            }
            .background(
            Brush.verticalGradient(
                listOf(Color.Transparent, Color(0x33000000), Color.Transparent)
            )
        ),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier.fillMaxWidth().height(grosor).background(
                Brush.horizontalGradient(
                    listOf(
                        Color.Transparent,
                        tinta.copy(alpha = alfa),
                        tinta.copy(alpha = alfa),
                        Color.Transparent,
                    )
                )
            )
        )
        if (turno != null && fase != Fase.NINGUNA) FasesEnLaLinea(fase, faseMotor, turno)
    }
}

/**
 * LAS FASES, SOBRE LA LINEA DEL TURNO (decision 535, Discord 27-10-2026: *"I
 * really like the colored line ... Any chance you'd still implement the phase
 * indicator on it as well?"*, lo que se dejo para despues en la 516).
 *
 * Siete puntos repartidos por el centro de la linea, los de la regleta
 * ([Fase.REGLETA]): los que ya han pasado, rellenos; los que faltan, solo el
 * contorno; y el de ahora, una bola lisa (decision 559: sin luz), con su nombre
 * corto encima (al lado pisaba el punto siguiente en vertical).  Del color del turno, asi que se lee de un vistazo de quien es
 * y por donde va sin subir la vista a la regleta.  Solo con el ajuste de la
 * linea encendido, y sin gestos: es un dibujo, el dedo pasa.
 *
 * Separados y con la bola, no apinyados en una pastilla: lo pidio el mismo
 * jugador al probarlo (Discord, 27-10-2026: *"space them out over the line
 * more and make the active phase more of a shining ball"*).
 */
@Composable
private fun FasesEnLaLinea(fase: Fase, faseMotor: String, color: Color) {
    val ahora = Fase.REGLETA.indexOf(fase)
    // El nombre del PASO de verdad, el mismo que da la regleta de arriba al
    // tocarla ("Declare attackers", "End step"), y TRADUCIDO: antes salia la
    // etiqueta corta sin pasar por tr(), o sea "COMBATE" y "FIN" en ingles
    // (decision 537, Discord 28-10-2026: *"Combate should be combat ... FIN.
    // What is that? ... consistent with the official MTG phase names"*).
    val nombre = tr(FaseDeRegleta.TODAS.firstOrNull { faseMotor in it.fases }?.nombre ?: fase.nombreLargo)
    Row(
        Modifier.fillMaxWidth(.62f),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Fase.REGLETA.forEachIndexed { i, f ->
            // La de ahora, POR ENCIMA de sus vecinas: su nombre cae sobre el
            // hueco del punto siguiente, y como ese se dibuja despues le
            // salia un punto en medio ("Upk o ep", Ana con captura, 28-10-2026).
            Box(Modifier.size(26.dp).zIndex(if (i == ahora) 1f else 0f), contentAlignment = Alignment.Center) {
                when {
                    i == ahora -> {
                        // La bola, LISA: sin halo que late ni brillo de perla
                        // (Discord, 28-10-2026: *"the orb ... doesn't have light?
                        // More minimal"*; Ana: de base, sin ajuste).
                        Box(Modifier.size(10.dp).background(color, CircleShape))
                        // EL NOMBRE, SOBRE LA LINEA Y AL LADO DE LA BOLA (decision 547,
                        // Discord: encima de ella pisaba la fuerza de las criaturas del
                        // rival, que tocan la linea).  SIEMPRE DETRAS, a la izquierda,
                        // sobre las fases ya pasadas y nunca sobre las que faltan (Ana,
                        // 28-10-2026; antes iba a la derecha en la primera mitad y tapaba
                        // la siguiente).  Cabe en la primera: la fila es el 62% central.
                        // Sin ocupar sitio en el reparto (mide 0): la linea no crece.
                        val aLaDerecha = false
                        Text(
                            nombre,
                            Modifier
                                .layout { medible, restricciones ->
                                    val p = medible.measure(restricciones.copy(minWidth = 0, maxWidth = Constraints.Infinity))
                                    val hueco = 13.dp.roundToPx()
                                    layout(0, 0) {
                                        p.place(if (aLaDerecha) hueco else -hueco - p.width, -p.height / 2)
                                    }
                                }
                                .background(Neo.Mesa.copy(alpha = .85f), RoundedCornerShape(4.dp))
                                .padding(horizontal = 4.dp),
                            color = color,
                            maxLines = 1,
                            softWrap = false,
                            style = TextStyle(fontSize = 8.sp, fontWeight = FontWeight.Bold, letterSpacing = .5.sp),
                        )
                    }
                    i < ahora -> Box(Modifier.size(6.dp).background(color.copy(alpha = .6f), CircleShape))
                    else -> Box(
                        Modifier
                            .size(6.dp)
                            .background(Neo.Mesa, CircleShape)
                            .border(1.dp, color.copy(alpha = .6f), CircleShape)
                    )
                }
            }
        }
    }
}

/**
 * LA MITAD DE MESA DE UN JUGADOR.
 *
 * El alto se reparte entre dos bandas con las **criaturas llevandose mas**
 * (1,18 contra 0,82), y eso no es gusto: de una criatura hay que leer fuerza,
 * contadores y palabras clave, y de una tierra hay que reconocer el dibujo.
 * Es la seccion 7 del encargo y es lo que hace Arena.
 *
 * Cuando una de las dos bandas esta vacia, la otra se lleva el alto entero -
 * pero **las categorias no se fusionan jamas** (decision 82): las tierras
 * siguen a la izquierda y el resto de permanentes a la derecha aunque una de
 * las dos este vacia.
 *
 * Y con el campo muy bajo (un movil con la mano desplegada) las tres
 * categorias se ponen **en una sola banda**, una al lado de otra: dos bandas de
 * 30 dp dan cartas mas pequenyas que una de 60, y ahi lo que hay que salvar es
 * el tamanyo de la carta.
 */
@Composable
private fun CampoDeJugador(
    j: PlayerSnapshot,
    superior: Boolean,
    mesa: TableSnapshot,
    onTocar: (Int) -> Unit,
    onSoltar: (Int, Arrastre.Blanco?) -> Unit,
    reservaDeBotones: Dp = 0.dp,
    onAbrirZona: (Int, String) -> Unit = { _, _ -> },
    onVerTierras: (Int) -> Unit = {},
    tocarOriginal: (Int) -> Unit = onTocar,
    /**
     * EL ANCHO POR DEBAJO DEL CUAL LAS CARTAS SE DESPLAZAN en vez de
     * aplastarse (cuadricula, Ana con captura: tus criaturas salian en tiras,
     * media casilla menos el rincon de los botones).  0 = como siempre.
     */
    anchoMinimo: Dp = 0.dp,
) {
    // TOCAR UNA TIERRA DEL RIVAL LAS ABRE EN GRANDE (decision 336), pero solo
    // cuando ese toque no le dice nada al motor: si te pide elegir, va al motor
    // como siempre.  Antes tocarla sin que nadie preguntara no hacia nada.
    val apuntando = LocalApuntando.current
    @Suppress("NAME_SHADOWING")
    val onTocar: (Int) -> Unit = if (j.esLocal) tocarOriginal else { id ->
        val tierra = j.tierras.firstOrNull { it.id == id }
        if (tierra != null && !tierra.seleccionable && !apuntando) onVerTierras(j.id) else tocarOriginal(id)
    }
    BoxWithConstraints(Modifier.fillMaxSize().padding(horizontal = 4.dp, vertical = 2.dp)) {
        val campo = arenaDistribucion(j, maxHeight.value)
        val mando = j.comandantes + j.mando.filterNot { it.comandante }
        // La zona de mando se lleva un canto y nunca mas: en Commander hace
        // falta verla, pero el 92% de la mesa sigue siendo la mesa.
        val anchoMando =
            if (mando.isEmpty()) 0.dp else (maxWidth * .10f).coerceIn(44.dp, 72.dp)

        // LOS MONTONES, EN EL CANTO (decision 135): biblioteca, cementerio y
        // exilio como objetos de la mesa.  Un canto fino y fijo, y siempre -
        // tambien con el campo vacio -, para que la mesa no cambie de forma.
        // En VERTICAL (decision 336) el campo es alto y esto llegaba siempre a
        // los 60: en un movil plegado era una quinta parte del ancho.  Ahora
        // tampoco pasa del 11% del ancho; en horizontal manda el alto, como antes.
        val anchoMontones = minOf(maxHeight * .30f * 5f / 7f, maxWidth * .11f).coerceIn(30.dp, 60.dp) + 4.dp

        Row(Modifier.fillMaxSize()) {
            ColumnaDeMontones(j, superior, mesa.soloArte, onAbrirZona,
                Modifier.width(anchoMontones).fillMaxHeight())
            if (j.campo.isEmpty() && mando.isEmpty()) {
                Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.Center) {
                    Text(
                        // Por quien es, no por donde esta: en la cuadricula (decision
                        // 490) hay un rival en la fila de abajo.
                        if (!j.esLocal) tr("CAMPO RIVAL") else tr("TU CAMPO"),
                        color = Neo.TextoSuave.copy(alpha = .28f),
                        style = TextStyle(fontSize = 10.sp, letterSpacing = 3.sp),
                    )
                }
                return@Row
            }
            // ⚠️ LA ZONA DE MANDO, A LA IZQUIERDA.
            //
            // Estaba a la derecha y ahi **se la comen los botones**: las
            // acciones contextuales viven en el canto inferior derecho, asi que
            // en tu mitad el comandante quedaba debajo de "Pasar" (visto en el
            // movil de QA: del estante solo asomaba la palabra MANDO).  A la
            // izquierda no se pisa con nada, y ademas es donde la pone Arena.
            if (mando.isNotEmpty()) {
                EstanteDeMando(mando, superior, onTocar, Modifier.width(anchoMando).fillMaxHeight()) {
                    onAbrirZona(j.id, "Command")
                }
            }
            // EN HORIZONTAL CON LAS FILAS DE FORGE (decision 766): lo de la
            // izquierda (montones y mando) como siempre, y las cartas en dos
            // filas del mismo alto que se desplazan.
            if (LocalFilasForge.current) {
                FilasForgeDelCampo(j, superior, mesa, onTocar, onSoltar, reservaDeBotones,
                    Modifier.weight(1f).fillMaxHeight())
                return@Row
            }
            // AMPLIAR UNA CARTA DE ESTE CAMPO DEJA PASAR A LAS DE AL LADO
            // (decision 315).  Ver LocalSerieDeMesa.
            // Cada COPIA de una pila, no una por pila (decision 368, Discord:
            // "two swamps, but only one shows in the scroll"): son cartas
            // distintas en la mesa, y apilarlas es solo para ahorrar sitio.
            // Las fichas si van una por pila: cien saprolings iguales serian
            // cien deslizamientos para ver lo mismo (lo de la decision 315).
            val serieDeMesa = remember(campo.criaturas, campo.permanentes, campo.tierras, mesa.apilarFichas) {
                listOf(campo.criaturas, campo.permanentes, campo.tierras).flatMap { fila ->
                    apilarIguales(fila, mesa.apilarFichas)
                        .flatMap { p -> if (p.cara.ficha) listOf(p.cara) else p.todas }
                }
            }
            CompositionLocalProvider(LocalSerieDeMesa provides serieDeMesa) {
                BoxWithConstraints(Modifier.weight(1f).fillMaxHeight()) {
                  // Sin sitio, la mesa se arrastra de lado (desde un hueco: arrastrar
                  // una carta sigue siendo arrastrar la carta, que se lleva el gesto).
                  val estrecho = anchoMinimo > maxWidth
                  // LA RESERVA DE LOS BOTONES CEDE si dejaria la banda de atras sin
                  // sitio para dos cartas legibles (decision 532, Discord 27-10-2026:
                  // *"the half card thing for the scrollable areas is still there"*).
                  // En un movil en vertical con la letra grande, los botones se
                  // comian casi todo: el carril de tierras quedaba por debajo de una
                  // carta (cortada aunque se desplazara) y el de permanentes en nada.
                  // Una carta que queda en parte debajo de "Pasar" se puede apartar
                  // desplazando su fila; una fila mas estrecha que una carta, no.
                  val reservaDeBotones = reservaDeBotones.coerceAtMost(
                      (maxWidth - ANCHO_MINIMO_DE_RETAGUARDIA).coerceAtLeast(0.dp))
                  val desliz = androidx.compose.foundation.rememberScrollState()
                  Box(
                    if (estrecho) Modifier.fillMaxHeight()
                        .then(Modifier.horizontalScroll(desliz)).width(anchoMinimo)
                    else Modifier.fillMaxSize(),
                  ) {
                    when {
                        campo.criaturas.isEmpty() && campo.tierras.isEmpty() &&
                            campo.permanentes.isEmpty() -> Unit

                        // Campo bajo: todo en una banda, cada categoria en su sitio.
                        // Y aqui tambien se aparta de los botones.  Solo lo hacia
                        // la banda de atras del modo de dos bandas, asi que SIN
                        // CRIATURAS - que es cuando todo cabe en una - un
                        // encantamiento propio quedaba entero debajo de "Pasar"
                        // (reportado con captura: Phyrexian Arena, 23-09-2026).
                        !campo.dosBandas ->
                            UnaBanda(campo, superior, j, mesa, onTocar, onSoltar, reservaDeBotones)

                        else -> Column(Modifier.fillMaxSize()) {
                            val pesoCriaturas = if (campo.criaturas.isEmpty()) 0f else 1.18f
                            val pesoFondo =
                                if (campo.tierras.isEmpty() && campo.permanentes.isEmpty()) 0f else .82f
                            // TUS CRIATURAS TAMPOCO PASAN POR DEBAJO DE LOS BOTONES (decision
                            // 934; Ana, 30-12-2026): con la fila llena, a dos o a tres y en
                            // horizontal, "Fin de turno" pisaba la ultima.  Un ancho fijo, este
                            // o no el boton: la fila no puede dar un salto en cada prioridad.
                            val apaisado = androidx.compose.ui.platform.LocalConfiguration.current.orientation ==
                                android.content.res.Configuration.ORIENTATION_LANDSCAPE
                            val rincon = if (j.esLocal && !superior && apaisado && !LocalCuadricula.current)
                                ANCHO_DE_LOS_BOTONES else 0f
                            @Composable fun Criaturas(mod: Modifier) {
                                if (pesoCriaturas <= 0f) return
                                CarrilDeMesa(
                                    pilas = apilar(campo.criaturas, mesa),
                                    haciaArriba = superior,
                                    arrastrable = j.esLocal,
                                    soloArte = mesa.soloArte,
                                    pasoMinimo = Tablero.PASO_CRIATURAS,
                                    etiqueta = tr("Criaturas"),
                                    onTocar = onTocar,
                                    onSoltar = onSoltar,
                                    modifier = mod,
                                    // Pegadas a la linea de combate: el rival hacia
                                    // abajo, tu hacia arriba.
                                    alineacionY = if (superior) 1f else 0f,
                                    rinconDerecho = rincon,
                                )
                            }
                            @Composable fun Fondo(mod: Modifier) {
                                if (pesoFondo <= 0f) return
                                // Solo la banda de atras se aparta de los botones:
                                // las criaturas viven arriba, lejos del rincon.
                                Retaguardia(
                                    campo, superior, j, mesa, onTocar, onSoltar,
                                    mod.padding(end = reservaDeBotones),
                                )
                            }
                            if (superior) {
                                Fondo(Modifier.weight(pesoFondo.coerceAtLeast(.0001f)).fillMaxWidth())
                                Criaturas(Modifier.weight(pesoCriaturas.coerceAtLeast(.0001f)).fillMaxWidth())
                            } else {
                                Criaturas(Modifier.weight(pesoCriaturas.coerceAtLeast(.0001f)).fillMaxWidth())
                                Fondo(Modifier.weight(pesoFondo.coerceAtLeast(.0001f)).fillMaxWidth())
                            }
                        }
                    }
                  }
                }
            }
        }
    }
}

/**
 * TIERRAS A LA IZQUIERDA, EL RESTO DE PERMANENTES A LA DERECHA.
 *
 * El ancho se reparte a proporcion de cuantas cartas tiene cada grupo con un
 * suelo de una carta (ver [Tablero.repartirRetaguardia]): sin el suelo, un
 * encantamiento suelto al lado de diez tierras se lleva menos de lo que mide -
 * fallo real del escritorio, reportado jugando.
 *
 * Los dos lados se conservan aunque uno este vacio.  Es la decision 82 y no se
 * negocia: si las categorias se pudieran mezclar, una tierra animada
 * desapareceria de donde el jugador la dejo.
 */
@Composable
private fun Retaguardia(
    campo: ArenaDistribucion,
    superior: Boolean,
    j: PlayerSnapshot,
    mesa: TableSnapshot,
    onTocar: (Int) -> Unit,
    onSoltar: (Int, Arrastre.Blanco?) -> Unit,
    modifier: Modifier,
) {
    BoxWithConstraints(modifier) {
        val tierras = apilar(campo.tierras, mesa)
        val permanentes = apilar(campo.permanentes, mesa)
        val hueco = 10f
        val anchoTierras = remember(tierras.size, permanentes.size, maxWidth) {
            Tablero.repartirRetaguardia(tierras.size, permanentes.size, maxWidth.value, hueco)
        }
        Row(Modifier.fillMaxSize()) {
            if (tierras.isNotEmpty()) {
                CarrilDeMesa(
                    pilas = tierras,
                    haciaArriba = superior,
                    arrastrable = false,
                    soloArte = mesa.soloArte,
                    // LAS TIERRAS SE SOLAPAN A LO BESTIA, y es lo que se pide:
                    // una tierra se reconoce por su dibujo y con un tercio
                    // basta.  Antes se comian el carril entero y empujaban
                    // fuera de la pantalla lo que si hay que leer.
                    pasoMinimo = Tablero.PASO_TIERRAS,
                    etiqueta = tr("Tierras"),
                    // Con "solo arte", sin cascada: ver el otro carril de
                    // tierras (decision 356).
                    cascada = !mesa.soloArte,
                    onTocar = onTocar,
                    onSoltar = onSoltar,
                    modifier = Modifier.width(anchoTierras.dp).fillMaxHeight(),
                    // ⚠️ ARRIBA DE SU BANDA EN LOS DOS LADOS, no en el canto.
                    //
                    // Pegadas al borde de abajo, **tus tierras quedaban detras
                    // de la mano** (visto en el movil de QA: con la mano
                    // abierta solo se leia la primera).  Arriba de su banda se
                    // apartan 30 dp y siguen leyendose como la retaguardia:
                    // quien decide eso es la BANDA, que esta detras de las
                    // criaturas, no donde se apoye la carta dentro de ella.
                    alineacionY = 0f,
                    // Pegadas a la izquierda, con vecino o sin el.
                    alineacionX = 0f,
                    preferido = 96f,
                )
                Spacer(Modifier.width(hueco.dp))
            }
            if (permanentes.isNotEmpty()) {
                CarrilDeMesa(
                    pilas = permanentes,
                    haciaArriba = superior,
                    arrastrable = j.esLocal,
                    soloArte = mesa.soloArte,
                    pasoMinimo = Tablero.PASO_PERMANENTES,
                    etiqueta = tr("Permanentes no criatura"),
                    onTocar = onTocar,
                    onSoltar = onSoltar,
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                    alineacionY = 0f,
                    alineacionX = 1f,
                    preferido = 110f,
                )
            } else {
                // El hueco vacio CONSERVA SU LADO pero se queda en una franja:
                // con la mitad del tablero en negro, las tierras salian
                // apretadas en su mitad por nada (decision 107).
                Spacer(Modifier.weight(.01f))
            }
        }
    }
}

/** Campo muy bajo: las tres categorias en una sola banda y cada una en su sitio. */
@Composable
private fun UnaBanda(
    campo: ArenaDistribucion,
    superior: Boolean,
    j: PlayerSnapshot,
    mesa: TableSnapshot,
    onTocar: (Int) -> Unit,
    onSoltar: (Int, Arrastre.Blanco?) -> Unit,
    reservaDeBotones: Dp = 0.dp,
) {
    BoxWithConstraints(Modifier.fillMaxSize().padding(end = reservaDeBotones)) {
        val lateral = (maxWidth * .24f).coerceIn(70.dp, 190.dp)
        val pilasTierras = apilar(campo.tierras, mesa)
        val pilasPermanentes = apilar(campo.permanentes, mesa)
        // SIN CRIATURAS, EL ANCHO SE REPARTE POR LO QUE HAY (decision 122).
        //
        // Era un 40% fijo para las tierras, tuviera diez o una, y el resto para
        // los permanentes.  Con diez tierras y un equipo eso daba **diez
        // tierras apretadas a la izquierda, un equipo pegado a la derecha y
        // medio carril vacio en medio** (captura de una partida de Commander,
        // 23-09-2026): cartas pequenyas con sitio de sobra.
        //
        // Ahora es la cuenta de la retaguardia, que ya lo hacia bien: a
        // proporcion de cuantas hay en cada grupo y con un suelo de una carta.
        // Cada grupo sigue en SU lado - tierras a la izquierda, el resto a la
        // derecha, decision 82 -, asi que ninguna carta cambia de sitio: lo que
        // cambia es cuanto crece cada una hacia el hueco.
        val porCuenta = LocalCuadricula.current
        val nCriaturas = if (porCuenta) apilar(campo.criaturas, mesa).size.toFloat() else 1f
        val nPermanentes = if (porCuenta) pilasPermanentes.size.toFloat() else 0f
        val anchoTierras = if (campo.criaturas.isEmpty()) {
            Tablero.repartirRetaguardia(
                pilasTierras.size, pilasPermanentes.size, maxWidth.value, 5f,
            ).dp
        } else lateral
        Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            if (campo.tierras.isNotEmpty()) CarrilDeMesa(
                pilasTierras, superior, false, mesa.soloArte,
                Tablero.PASO_TIERRAS, tr("Tierras"), onTocar, onSoltar,
                Modifier.width(anchoTierras).fillMaxHeight(),
                alineacionX = 0f,
                preferido = 96f,
                // Con "solo arte" NO (decision 356, Discord: dos Pantanos detras
                // de un Bosque).  La baldosa es apaisada, asi que la cascada
                // salia a una sola columna, y de cada tierra solo asoma la tira
                // de arriba: girada va rotada y esa tira queda vacia, con todas
                // giradas solo se veia la ultima.  Lado a lado, como el resto de
                // carriles, el nombre va arriba entero y una girada no tapa a otra.
                cascada = !mesa.soloArte,
            )
            if (campo.criaturas.isNotEmpty()) CarrilDeMesa(
                apilar(campo.criaturas, mesa), superior, j.esLocal, mesa.soloArte,
                Tablero.PASO_CRIATURAS, tr("Criaturas"), onTocar, onSoltar,
                Modifier.weight(nCriaturas.coerceAtLeast(1f)).fillMaxHeight(),
            )
            if (campo.permanentes.isNotEmpty()) CarrilDeMesa(
                pilasPermanentes, superior, j.esLocal, mesa.soloArte,
                Tablero.PASO_PERMANENTES, tr("Permanentes no criatura"), onTocar, onSoltar,
                Modifier.weight(
                    if (campo.criaturas.isEmpty()) 1f
                    else if (porCuenta) nPermanentes.coerceAtLeast(.55f) else .55f
                ).fillMaxHeight(),
                alineacionX = 1f,
                preferido = 110f,
            )
        }
    }
}

/**
 * Apila lo indistinguible antes de repartir el hueco.
 *
 * Va aqui y no dentro del carril porque **es una decision de partida y no de
 * geometria**: se apaga mientras el motor espera que senyales una carta
 * concreta, porque entonces cual toques cambia la partida.
 */
@Composable
private fun apilar(cartas: List<CardOnTable>, mesa: TableSnapshot): List<PilaDeMesa> =
    remember(cartas, mesa.apilarFichas) {
        apilarIguales(cartas, mesa.apilarFichas)
    }

/**
 * LA ZONA DE MANDO, en un canto.
 *
 * Caben dos a la vista y el resto se cuenta: con companyeros, mascotas y
 * emblemas la zona puede tener cinco cosas, y cinco cromos en el canto de la
 * mesa son medio tablero.  Lo que no cabe se lee abriendo la zona.
 */
@Composable
private fun EstanteDeMando(
    mando: List<CardOnTable>,
    superior: Boolean,
    onTocar: (Int) -> Unit,
    modifier: Modifier,
    /** Abre la zona de mando entera, en el mismo visor que el cementerio (decision 219). */
    onVerTodo: () -> Unit,
) {
    // SI NO CABEN DOS, UNA Y GRANDE (decision 832, Discord 20-12-2026: *"Sometimes
    // my commander becomes unclickable, I think it's because it's paired with a
    // background?"*).  En una mesa a cuatro el estante mide poco, y dos piezas a
    // medias eran dos sellos que no se acertaban con el dedo.  Delante va la que
    // se puede usar, luego la que esta en la zona; el resto, en la pastilla, que
    // abre la zona entera con su desplazamiento (*"a way to scroll"*).
    BoxWithConstraints(modifier) {
    val caben = if (maxHeight < 170.dp) 1 else 2
    // Cuando caben todas, en su orden de siempre: reordenar segun lo que se
    // pueda jugar haria que comandante y companyero cambiaran de sitio solos.
    val visibles = if (mando.size <= caben) mando else mando
        .sortedBy { c ->
            when {
                c.jugable || c.seleccionable -> 0
                c.zona == "Command" -> 1
                else -> 2
            }
        }
        .take(caben)
    val ocultas = mando.filterNot { c -> visibles.any { it === c } }
    Column(
        Modifier.fillMaxSize().padding(end = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        visibles.forEach { c ->
            Box(Modifier.weight(1f, fill = false).fillMaxWidth().heightIn(max = 110.dp)) {
                PiezaDeMando(c, superior, onTocar)
            }
        }
        // LO QUE NO CABE SE ABRE (decision 219).  Era un "+7" de texto suelto y
        // no se podia tocar: itch.io, con captura de una run de Ascenso, *"is
        // there a way to see the rest of my relics? ... I still can't open
        // anything to see the rest of them"*.  Ahora es una pastilla del alto de
        // un dedo que abre toda la zona de mando - reliquias, companyero,
        // emblemas - en el visor de zonas, como el cementerio.
        if (ocultas.isNotEmpty()) {
            PastillaDeMando(ocultas, onVerTodo,
                Modifier.padding(top = 4.dp).widthIn(min = 40.dp))
        }
    }
    }
}

// ---------------------------------------------------------------------------
// Piezas compartidas
// ---------------------------------------------------------------------------

/**
 * Un boton de accion de la partida.
 *
 * Nunca por debajo de 44 dp de alto: es lo que se pulsa cada turno y por debajo
 * de ahi se falla uno de cada tres.  Aqui fallar es pasar el turno sin querer.
 */
@Composable
internal fun ArenaAccion(
    text: String, enabled: Boolean, primary: Boolean,
    /** Una linea pequenya debajo: a donde lleva pulsar (ver destinoDePasar). */
    detalle: String? = null,
    modifier: Modifier = Modifier,
    /** Si en un renglon hay que encoger la letra, en dos (ver [TextoEnDosRenglones]). */
    dosRenglones: Boolean = false,
    /** En vez de pulsarse, se mantiene: true al poner el dedo, false al quitarlo (o si el boton se va). */
    mantener: ((Boolean) -> Unit)? = null,
    click: () -> Unit,
) {
    val tone = if (primary) Neo.Aviso else Neo.TextoSuave
    val forma = RoundedCornerShape(topStart = 14.dp, bottomEnd = 14.dp, topEnd = 4.dp, bottomStart = 4.dp)
    Box(
        modifier.widthIn(min = 92.dp, max = 200.dp).heightIn(min = 44.dp)
            .clip(forma)
            .background(
                Brush.verticalGradient(
                    if (enabled && primary) listOf(Color(0xFFB87829), Color(0xFF68431F))
                    else listOf(Neo.Panel.copy(alpha = .95f), Neo.Mesa.copy(alpha = .95f))
                )
            )
            .border(1.dp, tone.copy(alpha = if (enabled) .75f else .18f), forma)
            .then(
                if (mantener == null) Modifier.clickable(enabled = enabled, onClick = click)
                else Modifier.pointerInput(Unit) {
                    detectTapGestures(onPress = {
                        mantener(true)
                        try {
                            tryAwaitRelease()
                        } finally {
                            mantener(false)
                        }
                    })
                }
            )
            .padding(horizontal = if (dosRenglones) 6.dp else 14.dp, vertical = if (dosRenglones) 4.dp else 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            if (dosRenglones) TextoEnDosRenglones(
                text, color = if (enabled) Neo.Texto else Neo.TextoSuave.copy(alpha = .45f),
                style = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.SemiBold),
            ) else TextoQueCabe(
                text, color = if (enabled) Neo.Texto else Neo.TextoSuave.copy(alpha = .45f),
                style = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.SemiBold),
            )
            if (!detalle.isNullOrBlank() && enabled) {
                TextoQueCabe(
                    detalle, color = Neo.Texto.copy(alpha = .78f),
                    style = TextStyle(fontSize = 10.sp),
                )
            }
        }
    }
}

/** Piedra y anillos, dibujados aqui: sin bucle de fotogramas en reposo ni recursos de nadie. */
@Composable
internal fun ArenaFondo(modifier: Modifier = Modifier) {
    Canvas(modifier) {
        drawRect(
            Brush.radialGradient(
                listOf(Color(0xFF343C3B), Color(0xFF1A2429), Color(0xFF10161D)),
                center = center, radius = size.width * .62f,
            )
        )
        val ink = Color(0xFFB5A17A)
        for (i in 1..3) {
            val h = size.height * (.58f + i * .13f)
            val w = size.width * (.50f + i * .12f)
            drawOval(
                ink.copy(alpha = .035f), Offset((size.width - w) / 2, (size.height - h) / 2),
                Size(w, h), style = Stroke(if (i == 2) 3.dp.toPx() else 1.dp.toPx()),
            )
        }
        // Grano determinista: sin descargas, sin bitmaps y sin temporizador.
        for (i in 0 until 150) {
            val x = ((i * 7919L % 997) / 997f) * size.width
            val y = ((i * 3571L % 991) / 991f) * size.height
            drawLine(Color.White.copy(alpha = .018f), Offset(x, y), Offset(x + 18.dp.toPx(), y + 2), .5.dp.toPx())
        }
    }
}

// ---------------------------------------------------------------------------
// Las dos cuentas puras del tablero
// ---------------------------------------------------------------------------

/** Las categorias del retrato son invariantes: el alto solo cambia su geometria. */
internal data class ArenaDistribucion(
    val tierras: List<CardOnTable>,
    val criaturas: List<CardOnTable>,
    val permanentes: List<CardOnTable>,
    val dosBandas: Boolean,
)

/**
 * ⚠️ **El suelo de las dos bandas bajo de 184 a 120 dp (decision 112).**
 *
 * Los 184 eran del reparto viejo, donde cada fila tenia un alto FIJO y partir
 * el campo en dos con poco sitio dejaba cartas de 22 dp - ilegibles.  Con el
 * reparto adaptativo eso ya no pasa: lo que no cabe se solapa, asi que dos
 * bandas rinden mas mucho antes.
 *
 * La cuenta, medida en el movil de QA (411 dp de alto, o sea 169 por jugador):
 * en una banda las criaturas se quedan con **75 dp de alto y la mitad del
 * ancho**; en dos, con **99 dp y el ancho entero**.  Se veia en la captura -
 * tierras, criaturas y artefactos en una tira, cada grupo apretado en su
 * tercio - y ademas rompe la seccion 5 del encargo: las criaturas tienen que
 * estar **pegadas a la linea de combate**, que es lo que hace que un ataque se
 * lea como un avance.
 *
 * Por debajo de 120 la banda de atras se quedaria en 55 dp y ahi si vuelve a
 * ganar la tira, que es para lo que sigue existiendo.
 */
internal fun arenaDistribucion(j: PlayerSnapshot, alto: Float) = ArenaDistribucion(
    // LAS GIRADAS AL FINAL (decision 336), conservando el orden por color.  En
    // la cascada solo asoma la tira de arriba de cada una y la ultima se ve
    // entera; una girada va rotada, su tira de arriba esta vacia y su "xN" va
    // abajo, tapado por la siguiente.  Discord, con capturas de un plegable en
    // vertical: un rival con 8 islas giradas parecia tener solo una.
    tierras = j.tierras.sortedBy { it.girada },
    criaturas = j.criaturas,
    permanentes = j.permanentes,
    dosBandas = alto >= 120f * TamanoDeMesa.factor && j.criaturas.isNotEmpty() &&
        (j.tierras.isNotEmpty() || j.permanentes.isNotEmpty()),
)

/**
 * SI LA MANO SE DESPLIEGA Y CUANTO OCUPA AL HACERLO.
 *
 * ⚠️ **El contrato cambio al pasar la mano a flotar.**  Antes la mano desplegada
 * le quitaba el alto al tablero, asi que esta cuenta existia para garantizar
 * que quedaran 60 dp por jugador; ahora la mano se pinta ENCIMA y el tablero no
 * cambia de tamanyo, asi que lo unico que hay que garantizar es que la mano
 * desplegada sea util - que las cartas se lean - y que se pueda recoger.
 *
 * Lo reservado en el marco es siempre el alto RECOGIDO; lo demas flota.
 *
 * @param pedida lo que ha decidido el jugador, o null si no ha tocado nada.
 * @param eligiendo el motor espera que se elija una carta de la mano: entonces
 *   se despliega pase lo que pase, porque si no la pregunta queda escondida
 *   detras de una decision anterior de plegarla.
 */
internal data class ArenaHandLayout(val expanded: Boolean, val canExpand: Boolean, val height: Float)

internal const val MANO_RECOGIDA = 38f

/** La linea de tu chapa cuando la mano va sola en su fila (decision 380): la chapa mide 30. */
internal val LINEA_DE_CHAPA = androidx.compose.ui.unit.Dp(34f)

internal fun arenaHandLayout(
    height: Float,
    requested: Boolean?,
    combat: Boolean,
    selecting: Boolean,
): ArenaHandLayout {
    // 184 dp, y el numero sale de una cuenta.  La mano desplegada mide 80 dp
    // como poco - por debajo de eso sus cartas no se leen y desplegarla no
    // sirve de nada - y la franja de arriba se lleva 30.  Para que quede
    // tablero a la vista (un 40% al menos, o se decide sin ver la mesa) hace
    // falta  h - 30 - 80 >= 0,4h , o sea  h >= 184 .
    //
    // Por debajo, la mano se mira con el visor de zonas, que es de pantalla
    // completa y para eso esta.
    val canExpand = height >= 184f
    val expanded = canExpand && (requested ?: (selecting || (height >= 230f && !combat)))
    // ⚠️ 18%, y el numero bajo dos veces mirando capturas de verdad.
    //
    // Con el 30% de la primera version la mano medía 123 dp en el movil de QA y
    // **se comia la mitad de abajo de tus propias criaturas**: de tu primera
    // fila solo asomaba el nombre.  Con el 24% seguia tapando tu banda de
    // tierras entera.
    //
    // Lo que permite bajar hasta aqui es el sangrado ([SANGRADO_DE_MANO]): la
    // carta se sale por debajo de la pantalla, asi que **la franja mide 74 dp y
    // la carta 107**.  Se lee igual y tapa 32 dp de tablero en vez de 81.
    val alto = if (expanded) (height * .18f).coerceIn(68f, 104f) else MANO_RECOGIDA
    return ArenaHandLayout(expanded, canExpand, alto)
}
