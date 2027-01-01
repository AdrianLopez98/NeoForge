package forge.neo.android.ui

import androidx.compose.ui.layout.layout
import forge.neo.android.engine.MatchHub
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import kotlin.math.abs

// ---------------------------------------------------------------------------
// LO QUE FLOTA SOBRE LA MESA.
//
// Todo lo de este fichero comparte una regla, y es la que ordena el resto:
// **nada de aqui puede quitarle sitio a la mesa de forma permanente.**
//
// La mesa que habia hasta hoy gastaba en marcos casi la mitad de la pantalla -
// cabecera de 36 dp, barra de jugador de 36, barra de accion de 56 y, cuando
// habia algo en la pila, un carril de 260 dp que **encogia el tablero entero**
// por un hechizo que iba a durar dos segundos.  Medido en un movil en
// horizontal, el tablero se quedaba en poco mas de la mitad de la imagen.
//
// Aqui los controles flotan ENCIMA y solo cuando hacen falta: sin nada en la
// pila no hay pila, sin pregunta no hay cartel, y las fases son siete puntos.
// Lo unico que reserva sitio son las dos franjas finas de las chapas de
// jugador, porque **la vida no es un control: es la mesa**.
// ---------------------------------------------------------------------------

/** Lo que mide la franja de arriba: chapa del rival, fases y los dos botones. */
internal val FRANJA_SUPERIOR: Dp = 30.dp

// ---------------------------------------------------------------------------
// La chapa de un jugador
// ---------------------------------------------------------------------------

/**
 * QUIEN ERES, CUANTA VIDA TE QUEDA Y QUE HAY EN TUS MONTONES.
 *
 * Es la ficha del jugador que Arena pone arriba y abajo del tablero, y hace el
 * trabajo que antes hacia una barra de 36 dp de ancho completo.  Lo que cambia
 * no es el contenido - esta todo - sino **que ya no manda sobre la mesa**: cabe
 * en 30 dp de alto y se pega al lado, dejando el centro entero para las cartas.
 *
 * La vida va en un circulo grande y el resto en letra pequenya a su derecha,
 * porque de un vistazo se mira exactamente un numero y los demas se leen solo
 * cuando hacen falta.
 *
 * Conserva las dos cosas que no son adorno y que costo encontrar:
 *
 * - **El toque llega a `onJugador`** (`gestosDeJugador`), que es como se elige
 *   defensor al declarar atacantes y como se contesta a "quien empieza".
 * - **Se anota su sitio** (`anotaPosicion`), que es de donde sale la flecha
 *   roja del combate hasta la chapa del rival.
 */
/** "EQUIPO N" o "ALIADO" en el color de su equipo (decision 773), como el escritorio. */
@Composable
private fun MarcaDeEquipo(j: PlayerSnapshot, color: Color) {
    Text(
        if (j.aliado) forge.neo.NeoText.get("bar.ally") else forge.neo.NeoText.get("bar.team", j.equipo + 1),
        color = Neo.Mesa, fontSize = 7.sp, fontWeight = FontWeight.Bold, maxLines = 1,
        modifier = Modifier
            .background(color, RoundedCornerShape(3.dp))
            .padding(horizontal = 3.dp),
    )
}

@Composable
internal fun ChapaDeJugador(
    j: PlayerSnapshot,
    activo: Boolean,
    eligiendoJugador: Boolean,
    onJugador: (Int) -> Unit,
    onZona: (Int, String) -> Unit,
    modifier: Modifier = Modifier,
    /**
     * Si los cuatro montones van dentro de la chapa.  Hoy van siempre: la
     * decision 122 los saco fuera cuando tu chapa iba en el centro, y la 126 la
     * devolvio a la izquierda.  Se queda el interruptor por si vuelve.
     */
    conMontones: Boolean = true,
    /**
     * Si su biblioteca, cementerio y exilio ya estan en la mesa (decision 135).
     * Entonces aqui solo queda la mano, que es lo unico que no tiene monton.
     */
    montonesEnLaMesa: Boolean = false,
    /**
     * EL TOPE del nombre y del estado (decision 364): la chapa de abajo
     * comparte fila con la mano, que se queda con lo que sobra, asi que un
     * nombre largo ("Darpick Swordhawk", los de la Aventura) o un estado largo
     * ("Hexproof (This can't be the target...") le quitaban media mano.  Lo
     * que no cabe acaba en "..." y tocar la chapa lo ensenya entero
     * ([DetalleDeJugador]).  Null: la de siempre, que crece hasta 150 dp (las
     * de los rivales).
     *
     * ⚠️ Un TOPE y no un ancho fijo (decision 380): fijo, un nombre corto
     * ("Jugador") se quedaba con 72 dp igual, 30 mas que antes, y en un movil
     * estrecho en vertical la mano se notaba mas pequenya (Discord, 16-10-2026).
     */
    anchoFijo: Dp? = null,
    /**
     * LA CHAPA ENCOGIDA (decision 565, la banda de la mesa de Forge): sin los
     * cuatro montones; tocarla abre el detalle, que los lleva dentro.  Si en
     * alguno hay algo que puedes lanzar, un punto verde lo dice, porque el
     * contador encendido es justo lo que se pierde al quitarlos.
     */
    montonesAlTocar: Boolean = false,
) {
    // Lo que no cabe en el ancho fijo se lee en el detalle, en medio.
    var detalle by remember { mutableStateOf(false) }
    val acento = when {
        Arrastre.esBlancoJugador(j.id) -> Neo.Aviso
        j.esDefensorActual -> Neo.Peligro
        eligiendoJugador -> Neo.Valido
        // Objetivo de lo de arriba de la pila (decision 443).
        j.id in LocalObjetivosDePila.current.jugadores -> COLOR_OBJETIVO
        activo -> Neo.Aviso
        else -> Neo.Borde
    }
    val marcado = acento != Neo.Borde
    // SU EQUIPO (decision 773): el borde de su color cuando no hay nada mas
    // que marcar, una franja a la izquierda y, en las de los rivales, la
    // pastilla EQUIPO N / ALIADO junto al nombre.  Sin equipos, null y nada.
    val colorEquipo = j.colorDeEquipo
    // Solo lo que cambia como se juega.  "TURNO ACTIVO" se fue: ya lo dice el
    // punto de la regleta de fases, y repetirlo costaba media chapa.
    val estado = estadoDeJugador(j)

    // LA SACUDIDA (decision 424): al recibir dano.  Solo existe mientras dura.
    val sacudida = Sacudidas.pendientes[j.id]
    val temblor = remember { androidx.compose.animation.core.Animatable(0f) }
    val amplitud = with(androidx.compose.ui.platform.LocalDensity.current) { 4.dp.toPx() }
    androidx.compose.runtime.LaunchedEffect(sacudida) {
        if (sacudida == null) return@LaunchedEffect
        temblor.snapTo(0f)
        temblor.animateTo(0f, androidx.compose.animation.core.keyframes {
            durationMillis = 240
            -amplitud at 40
            amplitud at 90
            -amplitud * 0.55f at 140
            amplitud * 0.3f at 190
        })
        Sacudidas.pendientes.remove(j.id)
    }
    Row(
        modifier
            .graphicsLayer { translationX = temblor.value }
            .clip(RoundedCornerShape(14.dp))
            .background(Color(0x8C0B1219))
            .border(
                if (acento == COLOR_OBJETIVO) 2.5.dp else if (marcado || colorEquipo != null) 1.5.dp else 1.dp,
                if (!marcado && colorEquipo != null) colorEquipo.copy(alpha = .8f)
                else acento.copy(alpha = if (acento == COLOR_OBJETIVO) 1f else if (marcado) .7f else .3f),
                RoundedCornerShape(14.dp))
            .padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (colorEquipo != null) {
            Box(Modifier.width(3.dp).height(24.dp).clip(RoundedCornerShape(2.dp)).background(colorEquipo))
            Spacer(Modifier.width(3.dp))
        }
        Row(
            Modifier
                // MANTENER PULSADO, la informacion siempre (decision 817): tambien
                // con un hechizo o un ataque a medias, que es cuando se consulta
                // al rival antes de elegirlo.
                .gestosDeJugador(j.id, onMantener = { detalle = true }) {
                    // Lo que espera el motor, ANTES de mandarle el toque.
                    val hub = forge.neo.android.engine.MatchHub
                    val soloLeer = hub.sinNadaQueElegir()
                        ?: if (hub.mesa.hayJugadorLocal) j.esLocal && !eligiendoJugador else true
                    // El toque llega SIEMPRE al motor, como antes: es como te
                    // eliges a ti mismo de objetivo.  Y si no te esta pidiendo
                    // un jugador, ademas se abre el detalle (decision 364).
                    onJugador(j.id)
                    // Tambien el de los rivales (decision 817).
                    if (soloLeer && !eligiendoJugador) detalle = true
                }
                .anotaPosicion(ClaveDeMesa.Jugador(j.id))
                .padding(vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // Su cara, si se la elegiste (decision 197).  Sin cara, la chapa
            // de siempre: quien no toque esto no ve la mesa cambiada.
            if (j.cara != null) {
                CaraDeRival(j.cara, j.nombre, 24.dp)
                Spacer(Modifier.width(3.dp))
            }
            // LA IA ESTA PENSANDO (decision 394, Forge #12265): cuando lleva mas
            // de 2 s, un arco ambar alrededor de su vida que se vacia hasta su
            // tiempo limite.  Se pregunta al motor cada 150 ms; con -1 (nadie
            // pensando) el valor no cambia y no se repinta nada.
            val partida = forge.neo.android.engine.MatchHub.mesa.idPartida
            val pensando by androidx.compose.runtime.produceState(-1f, j.id, partida) {
                while (true) {
                    value = if (partida < 0) -1f else runCatching {
                        forge.util.AITimeoutTracker.getRemainingFraction(forge.util.AITimeoutTracker.key(partida, j.id))
                    }.getOrDefault(-1f)
                    kotlinx.coroutines.delay(150)
                }
            }
            Box(
                Modifier
                    .size(26.dp)
                    .clip(CircleShape)
                    .background(Brush.radialGradient(listOf(Mana.tinta(j.colores).copy(alpha = .35f), Neo.Mesa)))
                    .border(if (marcado) 1.5.dp else 1.dp, acento, CircleShape)
                    .drawWithContent {
                        drawContent()
                        if (pensando >= 0f) {
                            val grosor = 2.5.dp.toPx()
                            drawArc(
                                Neo.Aviso, -90f, 360f * pensando, useCenter = false,
                                topLeft = androidx.compose.ui.geometry.Offset(grosor / 2, grosor / 2),
                                size = androidx.compose.ui.geometry.Size(size.width - grosor, size.height - grosor),
                                style = androidx.compose.ui.graphics.drawscope.Stroke(grosor),
                            )
                        }
                    },
                contentAlignment = Alignment.Center,
            ) { Vida(j.vida, j.haPerdido, 15f) }
            Spacer(Modifier.width(5.dp))
            // EL MANA FLOTANDO (decision 567, Discord: *"What about showing
            // tapped/available mana pool?"*).  En las chapas sin tope va en su
            // fila; en la tuya de abajo, ENCIMA de la chapa (decision 696): ahi
            // crecia hasta 112 dp mientras pagabas y empujaba la mano.
            // Solo en la estrecha, la que comparte fila con la mano: en las de
            // 150 dp (su propia linea) la reserva cabe dentro y no empuja nada.
            val manaArriba = anchoFijo != null && anchoFijo < 112.dp
            if (manaArriba && j.mana.isNotEmpty()) ManaEncimaDeLaChapa(
                j.mana,
                onUsar = if (j.esLocal) { m -> forge.neo.android.engine.MatchHub.usarMana(m) } else null,
            )
            // En la estrecha, EL ANCHO LO PONE EL NOMBRE y no cambia en toda la
            // partida (decision 696): el punto de prioridad, "4/21 cmd" o una
            // maldicion que iban y venian la ensanchaban, y la mano de al lado
            // bailaba.  52 dp como poco, para que el estado se lea algo con un
            // nombre corto; sin pasar del tope, que la mano lo necesita (380).
            val columna: @Composable (@Composable () -> Unit) -> Unit = { filas ->
                if (manaArriba) AnchoDelNombre(52.dp, anchoFijo ?: 72.dp) { filas() }
                else Column(Modifier.widthIn(max = anchoFijo ?: 150.dp)) { filas() }
            }
            columna {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    PuntoDePrioridad(j.tienePrioridad)
                    Text(
                        j.nombre, color = Neo.Texto, fontSize = 10.sp, fontWeight = FontWeight.SemiBold,
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    // En la tuya de abajo (con tope) no: el ancho es de la mano,
                    // y ya lo dicen la franja y el borde.
                    if (colorEquipo != null && anchoFijo == null) {
                        Spacer(Modifier.width(3.dp))
                        MarcaDeEquipo(j, colorEquipo)
                    }
                }
                // ⚠️ LOS CONTADORES DEL JUGADOR VAN FUERA DEL TEXTO QUE SE
                // DESPLAZA (decision 109).  La energia es **el coste** de lo
                // que estas decidiendo pagar; la prosa es nuestra y cede.
                // EL ESCUDO (decision 638; Discord, 06-11-2026: le ataco con su
                // mesa en fase por Teferi's Protection y no le hizo nada).  Lo
                // decide `PlayerShield` del jar, como el escritorio.
                val escudos = remember(j.palabras) { forge.neo.match.PlayerShield.of(j.palabras) }
                val manaAqui = j.mana.isNotEmpty() && !manaArriba
                if (j.contadores.isNotEmpty() || manaAqui || estado.isNotBlank() || escudos.isNotEmpty()) Row(
                    Modifier.clipToBounds(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    if (escudos.isNotEmpty()) Text(
                        "\uD83D\uDEE1 " + forge.neo.match.PlayerShield.label(),
                        color = Neo.Texto,
                        fontSize = 8.sp, fontWeight = FontWeight.Bold, maxLines = 1,
                        modifier = Modifier
                            .background(Neo.Acento.copy(alpha = .35f), RoundedCornerShape(3.dp))
                            .border(1.dp, Neo.Acento, RoundedCornerShape(3.dp))
                            .padding(horizontal = 3.dp),
                    )
                    j.contadores.take(3).forEach { PastillaDeContador(it) }
                    if (manaAqui) ReservaDeMana(
                        j.mana,
                        onUsar = if (j.esLocal) { m -> forge.neo.android.engine.MatchHub.usarMana(m) } else null,
                    )
                    if (estado.isNotBlank()) Text(
                        estado,
                        color = if (marcado) acento else Neo.TextoSuave,
                        fontSize = 8.sp, maxLines = 1,
                        // Con ancho fijo, "..." (y se lee entero tocando la
                        // chapa); sin el, se desplaza como siempre.
                        overflow = if (anchoFijo != null) TextOverflow.Ellipsis else TextOverflow.Clip,
                        modifier = Modifier.weight(1f, fill = false)
                            .then(if (anchoFijo != null) Modifier else Modifier.horizontalScroll(rememberScrollState())),
                    )
                }
            }
        }
        if (conMontones && !montonesAlTocar) {
            Spacer(Modifier.width(6.dp))
            MontonesDeZona(j, onZona, soloMano = montonesEnLaMesa)
        }
        if (montonesAlTocar && j.zonasConJugable.isNotEmpty()) {
            Spacer(Modifier.width(3.dp))
            Box(Modifier.size(7.dp).clip(CircleShape).background(Neo.Valido))
        }
    }
    if (detalle) DetalleDeJugador(
        j, estado,
        zonas = if (montonesAlTocar) ({ id, z -> detalle = false; onZona(id, z) }) else null,
    ) { detalle = false }
}

/** El renglon de estado de la chapa: a quien atacas, veneno, dano de comandante... */
private fun estadoDeJugador(j: PlayerSnapshot): String = buildList {
    if (j.esDefensorActual) add(tr("ATACAS AQU\u00cd"))
    if (j.veneno > 0) add(tr("{0} veneno", j.veneno))
    if (j.danoComandante > 0) add("${j.danoComandante}/21 cmd")
    if (j.controladoPor.isNotBlank()) add(tr("lo juega {0}", j.controladoPor))
    addAll(j.palabras)
}.joinToString(" \u00b7 ")

/**
 * TODO LO DE LA CHAPA, ENTERO Y EN MEDIO (decision 364): el nombre, la vida y
 * cada estado en su renglon - "Hexproof (This can't be the target of spells or
 * abilities your opponents control.)" sin cortar -, mas los contadores.  Se
 * cierra tocando donde sea o con Atras: es para leer, no contesta nada al motor.
 */
@Composable
private fun DetalleDeJugador(
    j: PlayerSnapshot, estado: String,
    /** Con la chapa encogida (565), los montones van aqui; null, no. */
    zonas: ((Int, String) -> Unit)? = null,
    onCerrar: () -> Unit,
) {
    androidx.compose.ui.window.Dialog(onDismissRequest = onCerrar) {
        MandoEnDialogo(onCerrar)
        Column(
            Modifier
                .widthIn(max = 420.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(Neo.Panel)
                .border(1.dp, Neo.Acento.copy(alpha = .5f), RoundedCornerShape(14.dp))
                .clickable(onClick = onCerrar)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(36.dp).clip(CircleShape)
                        .background(Brush.radialGradient(listOf(Mana.tinta(j.colores).copy(alpha = .35f), Neo.Mesa)))
                        .border(1.dp, Neo.Borde, CircleShape),
                    contentAlignment = Alignment.Center,
                ) { Vida(j.vida, j.haPerdido, 18f) }
                Spacer(Modifier.width(10.dp))
                Text(j.nombre, color = Neo.Texto, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                if (zonas != null) {
                    Spacer(Modifier.weight(1f))
                    MontonesDeZona(j, zonas)
                }
            }
            // Todos los contadores, no los tres de la chapa (decision 461).
            if (j.contadores.isNotEmpty()) androidx.compose.foundation.layout.FlowRow(
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                j.contadores.forEach { PastillaDeContador(it) }
            }
            // El mana flotante, que en la chapa se queda corto (Discord, 22-10-2026).
            if (j.mana.isNotEmpty()) Row(verticalAlignment = Alignment.CenterVertically) {
                Text(forge.neo.NeoText.get("bar.mana"), color = Neo.TextoSuave, fontSize = 11.sp)
                Spacer(Modifier.width(8.dp))
                ReservaDeMana(j.mana)
            }
            // Lo que cuenta la tormenta.
            if (j.hechizosTodos > 0) Text(
                forge.neo.NeoText.get("bar.spells.tip", j.hechizos.coerceAtLeast(0), j.hechizosTodos),
                color = Neo.Texto, fontSize = 13.sp,
            )
            // Y el estado entero que escribe el motor.  Lo de la chapa que el
            // motor no dice (a quien atacas, quien te juega el turno) va aparte;
            // el resto ya viene ahi, y repetirlo seria leerlo dos veces.  Sin
            // detalles (un invitado en red), lo de la chapa como antes.
            val lineas = if (j.detalles.isBlank()) estado.split(" \u00b7 ")
                else listOfNotNull(
                    if (j.esDefensorActual) tr("ATACAS AQU\u00cd") else null,
                    if (j.controladoPor.isNotBlank()) tr("lo juega {0}", j.controladoPor) else null,
                ) + j.detalles.lines()
            Column(
                Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                lineas.filter { it.isNotBlank() }.forEach { linea ->
                    Text(linea.trim(), color = Neo.Texto, fontSize = 13.sp)
                }
            }
            Text(tr("Cerrar"), color = Neo.TextoSuave, fontSize = 11.sp,
                modifier = Modifier.align(Alignment.End))
        }
    }
}

/**
 * LOS CUATRO MONTONES, como objetos de la mesa y no como una barra.
 *
 * Un cuarto de lo que ocupaban: se reconocen por la silueta de cartas apiladas
 * y por el numero, y la etiqueta de tres letras se queda para el lector de
 * pantalla.  Tocar el cementerio o el exilio sigue abriendo el visor de zonas.
 *
 * ⚠️ **La biblioteca se toca SOLO cuando hay algo jugable dentro** (Bolas's
 * Citadel, Future Sight, Oracle of Mul Daya).  Sigue siendo informacion oculta
 * - la decision 24 no se toca -: lo que se abre entonces ensenya unicamente la
 * carta que el motor ya ha dicho que puedes lanzar.  Antes el contador estaba
 * muerto siempre, y con el la unica forma de jugar esa carta.
 */
@Composable
internal fun MontonesDeZona(j: PlayerSnapshot, onZona: (Int, String) -> Unit, soloMano: Boolean = false) {
    val bibJugable = "Library" in j.zonasConJugable
    Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        if (!soloMano) {
        MonteroDeZona("Library", tr("Biblioteca"), j.biblioteca, bibJugable, bibJugable) {
            onZona(j.id, "Library")
        }
        MonteroDeZona("Graveyard", tr("Cementerio"), j.cementerio, j.cementerio > 0,
            "Graveyard" in j.zonasConJugable) { onZona(j.id, "Graveyard") }
        MonteroDeZona("Exile", tr("Exilio"), j.exilio, j.exilio > 0,
            "Exile" in j.zonasConJugable) { onZona(j.id, "Exile") }
        }
        // La del rival se toca si el motor te deja ver o jugar algo de ella
        // (decision 260: Sen Triplets, Telepathy).  Verde si puedes jugar,
        // azul si solo la ves.  Y sin nada que ver se abre igual, con sus fundas
        // (decision 933), pero sin color: ahi no hay nada nuevo.
        val manoJugable = !j.esLocal && "Hand" in j.zonasConJugable
        val manoVista = !j.esLocal && j.manoVisible > 0
        MonteroDeZona("Hand", tr("Mano"), j.mano,
            (j.esLocal && j.mano > 0) || manoJugable || manoVista, manoJugable,
            vista = manoVista && !manoJugable, tocable = j.mano > 0) { onZona(j.id, "Hand") }
    }
}

@Composable
private fun MonteroDeZona(
    zona: String, nombre: String, n: Int, activa: Boolean, jugable: Boolean,
    /** La mano de un rival que ves (decision 260): azul, como en el escritorio. */
    vista: Boolean = false,
    tocable: Boolean = activa,
    onTocar: () -> Unit,
) {
    val color = if (jugable) Neo.Valido else if (vista) Neo.Acento else if (activa) Neo.Aviso else Neo.TextoSuave
    Column(
        Modifier
            .width(26.dp)
            .clip(RoundedCornerShape(4.dp))
            .semantics {
                contentDescription = tr("{0}: {1} cartas", tr(nombre), n) + if (jugable) tr(", con cartas jugables") else ""
            }
            .background(
                if (jugable) Neo.Valido.copy(alpha = .16f)
                else if (vista) Neo.Acento.copy(alpha = .16f) else Color.Transparent
            )
            .clickable(enabled = tocable, onClick = onTocar)
            .padding(vertical = 1.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // El dibujo arriba y el numero debajo: el dibujo dice QUE monton es
        // (ver IconosDeZona) y sustituye a la sigla de 6 sp, que no se leia.
        androidx.compose.foundation.Canvas(Modifier.size(12.dp)) {
            iconoDeZona(zona, color.copy(alpha = if (n == 0) 0.45f else 0.9f))
        }
        Text("$n", color = color, fontSize = 11.sp, fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace, maxLines = 1, lineHeight = 12.sp)
    }
}

// ---------------------------------------------------------------------------
// Las fases
// ---------------------------------------------------------------------------

/**
 * LA REGLETA, EN SIETE PUNTOS.
 *
 * La de antes eran siete casillas con su rotulo dentro y un `horizontalScroll`
 * por si no cabian: 260 dp de ancho permanentes y, en un movil, una regleta que
 * habia que arrastrar para leerla entera.
 *
 * Aqui solo se escribe **la fase en la que estas** - que es la unica que hay
 * que leer - y las demas son puntos.  Un punto hueco es una fase sin parada, un
 * punto lleno es una parada, y tocarlo la cambia; las que el motor no puede
 * parar (enderezar) no responden, igual que antes.
 *
 * Los puntos mantienen 22 dp de zona tocable aunque se dibujen a 6: por debajo
 * de eso se falla uno de cada tres toques, y aqui fallar significa quitarse una
 * parada sin querer.
 */
@Composable
internal fun RegletaCompacta(
    turno: Int,
    actual: Fase,
    paradas: Set<String>,
    onAlternarParada: (String) -> Unit,
    modifier: Modifier = Modifier,
    /** La ronda (decision 348), 0 para no ensenyarla. */
    ronda: Int = 0,
    esDeNoche: Boolean? = null,
) {
    Row(
        modifier.clip(RoundedCornerShape(12.dp)).background(Color(0x730B1219))
            .padding(horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(1.dp),
    ) {
        esDeNoche?.let { DiaONoche(it) }
        Text(etiquetaDeTurno(turno, ronda), color = Neo.TextoSuave, fontSize = 9.sp,
            fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold)
        Spacer(Modifier.width(4.dp))
        Fase.REGLETA.forEach { f ->
            val esActual = f == actual
            val para = f.paradas.any { it in paradas }
            val color = when {
                esActual && f.esCombate -> Neo.Peligro
                esActual -> Neo.Acento
                para -> Neo.Aviso.copy(alpha = .75f)
                else -> Neo.Borde
            }
            Box(
                Modifier
                    .height(22.dp)
                    .then(
                        if (f.paradas.isEmpty() || f.fija) Modifier
                        else Modifier.clickable { f.paradas.forEach(onAlternarParada) }
                    )
                    .padding(horizontal = if (esActual) 5.dp else 4.dp),
                contentAlignment = Alignment.Center,
            ) {
                if (esActual) {
                    Text(
                        tr(f.etiqueta), color = color, fontSize = 9.sp,
                        fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace,
                        maxLines = 1,
                    )
                } else {
                    Box(
                        Modifier
                            .size(if (para) 6.dp else 5.dp)
                            .clip(CircleShape)
                            .then(
                                if (para) Modifier.background(color)
                                else Modifier.border(1.dp, color, CircleShape)
                            )
                    )
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// La pila
// ---------------------------------------------------------------------------

/**
 * LA PILA, QUE YA NO SE QUEDA CON UN QUINTO DE LA PANTALLA.
 *
 * Antes era un carril fijo de hasta 260 dp a la derecha: en cuanto alguien
 * lanzaba algo, **el tablero entero encogia un 23%** y se quedaba asi mientras
 * durase - y lo que hay en la pila casi siempre son dos segundos de un disparo
 * que se resuelve solo.  La pantalla se reorganizaba entera por un aviso.
 *
 * Ahora es una chapa pegada al canto derecho con la carta de arriba y cuantas
 * hay.  Se lee sin abrir nada (que es el 90% de las veces) y **el tablero no se
 * entera**: flota encima.  Tocarla abre el cajon con la pila completa.
 *
 * Late mientras hay algo que resolver, por lo mismo que late una carta
 * elegible: no es un estado mas, es que hay algo esperando.
 */
@Composable
internal fun PilaContextual(pila: List<StackSnapshot>, onAbrir: () -> Unit, modifier: Modifier = Modifier) {
    if (pila.isEmpty()) return
    val cima = pila.first()
    val reloj = rememberInfiniteTransition(label = "pila")
    val latido by reloj.animateFloat(
        0f, 1f,
        infiniteRepeatable(tween(1100), RepeatMode.Reverse),
        label = "latido",
    )
    Column(
        modifier
            .widthIn(max = 98.dp)
            .clip(RoundedCornerShape(topStart = 12.dp, bottomStart = 12.dp))
            .background(Color(0xCC0E1620))
            .border(
                1.dp, Neo.Acento.copy(alpha = .45f + .35f * latido),
                RoundedCornerShape(topStart = 12.dp, bottomStart = 12.dp),
            )
            .clickable(onClick = onAbrir)
            .anotaPosicion(ClaveDeMesa.Pila)
            .semantics { contentDescription = tr("Pila: {0} objetos. Tocar para ver", pila.objetos) }
            .padding(horizontal = 7.dp, vertical = 5.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            if (pila.objetos > 1) tr("PILA") + " \u00d7${pila.objetos}" else tr("PILA"),
            color = Neo.Acento, fontSize = 9.sp, fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace,
        )
        Spacer(Modifier.height(3.dp))
        cima.carta?.let { MiniCarta(it, 34.dp) }
        Text(
            cima.fuente.ifBlank { cima.texto } + if (cima.veces > 1) " \u00d7${cima.veces}" else "",
            color = Neo.Texto, fontSize = 9.sp, lineHeight = 10.sp,
            maxLines = 2, overflow = TextOverflow.Ellipsis,
        )
        // Cuanto vale la X (decision 457): "X damage to each creature" sin el
        // numero no dice si va a por tus 2/2 o por todo.
        (cima.valorX?.let { "X = $it" } ?: cima.cantidad)?.let {
            Text(it, color = Neo.Aviso, fontSize = 11.sp, fontWeight = FontWeight.Bold)
        }
        // A QUIEN APUNTA, que en una mesa de cuatro es la mitad de la
        // informacion: un rayo en la pila no dice nada si no se sabe si va
        // para ti.  Cabe en la chapa, asi que no hace falta abrir el cajon.
        //
        // Y desde el 27-09-2026 ademas con FLECHA (FlechasDePila): esta linea
        // era de 8 sp y en un movil no la veia nadie - *"no hay flecha ni
        // indicacion"*.  Ahora va del color de la flecha, para leerse juntas.
        if (cima.objetivos.isNotEmpty()) Text(
            "\u2192 " + cima.objetivos.joinToString(", "),
            color = COLOR_OBJETIVO, fontSize = 10.sp, lineHeight = 11.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 2, overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * LA PILA EN LA MESA: la chapa, o la chapa DESPLEGADA con el texto entero de
 * lo de arriba (decision 789; GitHub #10 e itch.io, 12-12-2026: *"Full card
 * text on the stack until i dismiss it"*, como el Forge de movil).
 *
 * Flota igual que la chapa: la mesa no encoge.  Se pliega al tocarla y se
 * vuelve a abrir cuando ENTRA algo nuevo; si lo de arriba se resuelve y queda
 * lo que ya habias plegado, sigue plegada.  Y mientras hay que senyalar algo o
 * pagar ([eligiendo]) es solo la chapa: lo que hay que tocar puede
 * estar debajo (principio 3).
 */
@Composable
internal fun PilaEnLaMesa(
    pila: List<StackSnapshot>,
    teToca: Boolean,
    eligiendo: Boolean,
    ancho: Dp,
    modifier: Modifier = Modifier,
    arriba: Dp = 0.dp,
    abajo: Dp = 0.dp,
    onAbrir: () -> Unit,
) {
    var plegada by remember { mutableStateOf(false) }
    // Se abre en cuanto te TOCA responder, o si lo de la pila lleva un rato
    // ahi (la pausa de lectura de la IA): sin nada con que responder el motor
    // no te da la prioridad, y es justo cuando hay que poder leer que te estan
    // lanzando.  Lo que se resuelve en un parpadeo se queda en la chapa.  Y una
    // vez abierta no se cierra hasta que la pila se vacia.
    var asentada by remember { mutableStateOf(false) }
    var antes by remember { mutableIntStateOf(0) }
    var cimaAntes by remember { mutableStateOf("") }
    val cima = pila.firstOrNull()
    val firma = cima?.let { "${it.carta?.imageKey}|${it.fuente}|${it.quien}|${it.esDisparo}|${it.esHabilidad}" }.orEmpty()
    LaunchedEffect(pila.objetos, firma) {
        val ahora = pila.objetos
        if (ahora == 0 || ahora > antes || (ahora == antes && firma != cimaAntes)) plegada = false
        antes = ahora
        cimaAntes = firma
    }
    LaunchedEffect(pila.isEmpty(), teToca) {
        if (pila.isEmpty()) asentada = false
        else if (!asentada) {
            kotlinx.coroutines.delay(if (teToca) 200 else 450)
            asentada = true
        }
    }
    if (cima == null) return
    if (!Ajustes.pilaConTexto() || plegada || eligiendo || !asentada) {
        PilaContextual(pila, onAbrir, modifier)
    } else {
        PilaDesplegada(pila, ancho, modifier.padding(top = arriba, bottom = abajo), onPlegar = { plegada = true }, onAbrir = onAbrir)
    }
}

private val COLETILLA_DE_OBJETIVO = Regex("""\s*\(Targeting: \[.*?\]\)""")

@Composable
private fun PilaDesplegada(
    pila: List<StackSnapshot>,
    ancho: Dp,
    modifier: Modifier,
    onPlegar: () -> Unit,
    onAbrir: () -> Unit,
) {
    val cima = pila.first()
    // El nombre en el idioma del juego, como el texto.  Una boca abajo se queda
    // con lo que dice la pila ("(tal carta)" si es tuya).
    val nombre = cima.carta?.nombre?.takeIf { it.isNotBlank() && !cima.fuente.endsWith(")") }
        ?: cima.fuente.ifBlank { cima.texto }
    val forma = RoundedCornerShape(topStart = 12.dp, bottomStart = 12.dp)
    Column(
        modifier
            .width(ancho)
            .heightIn(max = 300.dp)
            .clip(forma)
            .background(Color(0xF00E1620))
            .border(1.dp, Neo.Acento.copy(alpha = .7f), forma)
            .clickable(onClick = onPlegar)
            .anotaPosicion(ClaveDeMesa.Pila)
            .padding(start = 9.dp, end = 7.dp, top = 5.dp, bottom = 6.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                tr("PILA") + (if (pila.objetos > 1) " \u00d7${pila.objetos}" else "") + "  \u00b7  " + when {
                    cima.disparoOpcional -> tr("DISPARO OPCIONAL")
                    cima.esDisparo -> tr("DISPARO")
                    cima.esHabilidad -> tr("HABILIDAD")
                    else -> tr("HECHIZO")
                },
                color = Neo.Acento, fontSize = 9.sp, fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace, maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            // Solo con algo mas que ver: lo de debajo, o el "siempre si / no
            // pararme".  Aqui arriba y no en su linea: en un movil en horizontal
            // esa linea se la quitaba al texto.
            if (pila.size > 1 || cima.recordar != null) Text(
                tr("Ver la pila"),
                color = Neo.Acento, fontSize = 11.sp, lineHeight = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1,
                modifier = Modifier.clip(RoundedCornerShape(6.dp)).background(Neo.Acento.copy(alpha = .14f))
                    .clickable(onClick = onAbrir).padding(horizontal = 8.dp, vertical = 5.dp),
            )
            Text("\u2715", color = Neo.TextoSuave, fontSize = 12.sp, modifier = Modifier.padding(start = 6.dp))
        }
        Spacer(Modifier.height(3.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            cima.carta?.let {
                MiniCarta(it, 36.dp)
                Spacer(Modifier.width(7.dp))
            }
            Column(Modifier.weight(1f)) {
                Text(
                    nombre + if (cima.veces > 1) "  \u00d7${cima.veces}" else "",
                    color = Neo.Texto, fontSize = 12.sp, lineHeight = 14.sp, fontWeight = FontWeight.Medium,
                    maxLines = 2, overflow = TextOverflow.Ellipsis,
                )
                if (cima.quien.isNotBlank()) Text(
                    cima.quien, color = Neo.TextoSuave, fontSize = 10.sp, lineHeight = 12.sp,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
        }
        // Lo pagado de mas (la X, el kicker) y a quien apunta, ANTES del texto:
        // un texto largo se desplaza y esto no puede quedar debajo.
        if (cima.costesOpcionales.isNotBlank()) Text(
            cima.costesOpcionales, color = Neo.Aviso, fontSize = 11.sp, lineHeight = 13.sp,
            fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis,
        )
        if (cima.objetivos.isNotEmpty()) Text(
            "\u2192 " + cima.objetivos.joinToString(", "),
            color = COLOR_OBJETIVO, fontSize = 11.sp, lineHeight = 13.sp, fontWeight = FontWeight.Bold,
            maxLines = 2, overflow = TextOverflow.Ellipsis,
        )
        // Sin la coletilla del motor en un disparo: a quien apunta ya esta encima,
        // y que carta cambio de zona no le dice nada a nadie.
        val efecto = forge.neo.match.StackGroups.withoutCause(cima.texto).orEmpty().replace(COLETILLA_DE_OBJETIVO, "").trim()
        val texto = listOf(efecto.removePrefix("${cima.fuente} - ").removePrefix("$nombre - ").takeIf { it != cima.fuente && it != nombre }.orEmpty(), cima.reglas)
            .map { it.replace("\\n", "\n").trim() }.filter { it.isNotEmpty() }.joinToString("\n")
            // Sin lineas en blanco: son mesa tapada.
            .replace(Regex("\\n\\s*\\n"), "\n")
        if (texto.isNotEmpty()) {
            Spacer(Modifier.height(4.dp))
            // Una entrada nueva empieza por arriba, no donde dejaste la anterior.
            val rueda = remember(texto) { androidx.compose.foundation.ScrollState(0) }
            Box(Modifier.weight(1f, fill = false)) {
                Box(Modifier.verticalScroll(rueda)) {
                    TextoConMana(texto, color = Neo.Texto, style = TextStyle(fontSize = 12.sp, lineHeight = 15.sp))
                }
                // Queda texto por bajar: sin decirlo parece que acaba ahi.
                if (rueda.canScrollForward) Text(
                    "\u25be", color = Neo.Aviso, fontSize = 14.sp, lineHeight = 14.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier.align(Alignment.BottomEnd).clip(RoundedCornerShape(6.dp))
                        .background(Color(0xF00E1620)).padding(horizontal = 5.dp),
                )
            }
        }
    }
}

/**
 * LA PILA ENTERA, en un cajon que se va al cerrarlo.
 *
 * Se abre desde la chapa y **no tiene un hilo del motor esperando detras**: es
 * lectura, asi que se cierra tocando fuera, con Atras y con su boton.  Esa es
 * la diferencia con el dialogo de elegir, que no se puede cerrar de ninguna de
 * las tres formas.
 */
@Composable
internal fun CajonDePila(
    pila: List<StackSnapshot>,
    hayRecordado: Boolean = false,
    onRecordar: ((String, String) -> Unit)? = null,
    onCerrar: () -> Unit,
) {
    BackHandler(onBack = onCerrar)
    // Leer la pila es justo cuando no quieres que la IA siga: lo que hay en
    // ella es lo que vas a contestar.
    ParaLaPartidaMientrasSeVe()
    Box(Modifier.fillMaxSize().background(Neo.Mesa.copy(alpha = .55f)).clickable(onClick = onCerrar)) {
        Column(
            Modifier
                .align(Alignment.CenterEnd)
                .fillMaxHeight()
                .widthIn(max = 300.dp)
                .background(Neo.Panel.copy(alpha = .97f))
                .clickable(enabled = false) {}
                .verticalScroll(rememberScrollState())
                .padding(8.dp),
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(tr("PILA") + " \u00b7 ${pila.objetos}", color = Neo.Acento, fontSize = 11.sp,
                    fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace,
                    modifier = Modifier.weight(1f))
                BotonPlano(tr("Cerrar"), onPulsar = onCerrar)
            }
            Spacer(Modifier.height(6.dp))
            PilaFlotante(pila, Modifier.fillMaxWidth(), onRecordar)
            // Lo que se guarda solo y para siempre TIENE que poder deshacerse
            // desde donde se puso (principio 6 del escritorio).
            if (hayRecordado && onRecordar != null) {
                Spacer(Modifier.height(6.dp))
                BotonPlano(tr("Olvidar lo recordado"), onPulsar = { onRecordar("", "olvidar") })
                val modo = Ajustes.modoDeRecordar()
                Text(
                    when (modo) {
                        forge.localinstance.properties.ForgeConstants.AUTO_DECISION_PER_ABILITY_INSTALL ->
                            tr("Las respuestas de \u00absiempre\u00bb se guardan para siempre.")
                        forge.localinstance.properties.ForgeConstants.AUTO_DECISION_PER_ABILITY_SESSION ->
                            tr("Las respuestas de \u00absiempre\u00bb duran hasta cerrar la aplicaci\u00f3n.")
                        else -> tr("Las respuestas de \u00absiempre\u00bb duran esta partida. Se cambia en Ajustes.")
                    },
                    color = Neo.TextoSuave, fontSize = 10.sp,
                )
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Los controles
// ---------------------------------------------------------------------------

/**
 * EL BOTON DICE LO QUE HACE, tambien cuando el motor no lo dice.
 *
 * Las etiquetas salen de `updateButtons` y casi siempre son buenas ("Pasar",
 * "No bloquear", "Auto", "Terminar").  Pero hay un caso muy frecuente en el que
 * Forge manda literalmente **"OK"**, y ahi el boton mas importante de la
 * pantalla no dice nada: en combate, con la pila llena o pasando prioridad, el
 * jugador tiene que deducir que va a pasar al pulsarlo.
 *
 * Asi que **solo cuando el motor dice "OK"** se escribe lo que se sabe del
 * estado.  Es presentacion pura: lo que se pulsa es exactamente el mismo boton
 * y llega al mismo sitio del motor; lo unico que cambia es la palabra.  Si el
 * motor manda cualquier otra cosa, manda el motor - romper eso es el fallo que
 * el escritorio lleva documentado (*"doy a OK para cerrar el cartel y lo que
 * hago es pasar turno"*).
 *
 * El "OK" de los diez idiomas que trae Forge esta en la lista: en ocho es
 * literalmente `OK`, en ruso es la О cirilica y en chino `确认`.  Lo que no
 * este en la lista se queda como venga, que es el lado seguro del error.
 */
internal fun etiquetaDeAccion(mesa: TableSnapshot, cruda: String): String {
    // Las cartas que van al fondo en un mulligan (decision 815; Discord,
    // 19-12-2026: "Pass" se leia como "rechazar"): ahi OK es dar por buena la
    // eleccion, no pasar nada.
    if (mesa.botones.devolviendoCartas) return tr("Confirmar")
    val generico = cruda.trim().let { it.equals("OK", true) || it == "\u041e\u041a" || it == "\u786e\u8ba4" }
    if (!generico) return cruda
    // ⚠️ `decisionDeCombate` y NO `declarandoAtacantes`.  Aquel mira la fase, que
    // no termina al declarar: con el, el boton seguia diciendo "Confirmar
    // ataque" **despues de haber atacado**, cuando lo que hace es pasar
    // prioridad.  Visto en el movil de QA.
    return when {
        mesa.decisionDeCombate && mesa.declarandoAtacantes ->
            if (mesa.combate.isEmpty()) tr("No atacar") else tr("Confirmar ataque")
        mesa.decisionDeCombate && mesa.declarandoBloqueadores ->
            if (mesa.combate.none { it.bloqueadores.isNotEmpty() }) tr("No bloquear")
            else tr("Confirmar bloqueo")
        mesa.pila.isNotEmpty() -> tr("Resolver")
        mesa.fase == Fase.FINAL -> tr("Terminar turno")
        else -> tr("Pasar")
    }
}

/**
 * A DONDE LLEVA PASAR (27-09-2026), la linea pequenya debajo del boton.
 *
 * Pedido desde itch.io: *"it'd be nice if the pass button gave a bit of info
 * about what you pass to ('let resolve', 'to MP2', ...)"*.  El boton decia
 * "Pasar" y habia que llevar la cuenta de las paradas de cabeza.
 *
 * Es una PREVISION, no una promesa, y por eso va en la linea pequenya y no en
 * el rotulo: se calcula con lo que el motor decide de verdad - las paradas de
 * la regleta (las de tu turno o las del rival, decision 155), que Forge pide
 * atacantes siempre que tengas una criatura que pueda atacar
 * (`PlayerControllerHuman.declareAttackers`) y bloqueadores siempre que te
 * ataquen (`declareBlockers`, que no mira ni el "fin de turno") -, pero la IA
 * puede lanzar algo por el camino y la partida se parara antes.  Lo que el
 * boton HACE no cambia: es el mismo OK de siempre.
 *
 * null cuando no hay nada util que decir (no es un pase, o no se sabe la fase).
 */
internal fun destinoDePasar(mesa: TableSnapshot, rotulo: String): String? {
    if (rotulo != tr("Pasar") && rotulo != tr("Resolver") && rotulo != tr("Terminar turno")) return null
    if (mesa.decisionDeCombate) return null
    if (mesa.pila.isNotEmpty()) {
        return mesa.pila.first().fuente.ifBlank { null }
    }
    val orden = FaseDeRegleta.TODAS.flatMap { it.fases }
    val aqui = orden.indexOf(mesa.faseMotor)
    if (aqui < 0) return null
    val yo = mesa.jugadores.firstOrNull { it.esLocal } ?: return null
    val miTurno = yo.id == mesa.deTurno
    val paradas = if (miTurno) mesa.paradas else mesa.paradasRival
    val hayCombate = mesa.combate.isNotEmpty()
    // Quien juega el turno puede atacar si tiene una criatura enderezada y sin
    // mareo.  OJO: aunque no pueda, Forge SI da prioridad en "declarar
    // atacantes" (el combate existe desde su inicio; visto en el emulador): lo
    // que se salta sin atacantes es el bloqueo y el danyo (`skipDamageSteps`).
    val deTurno = mesa.jugadores.firstOrNull { it.id == mesa.deTurno }
    val puedeAtacar = deTurno?.criaturas?.any { !it.girada && !it.enfermo } == true
    val meAtacan = !miTurno && mesa.combate.any { e -> e.defensorJugador == yo.id }
    for (f in orden.drop(aqui + 1)) {
        val casilla = FaseDeRegleta.TODAS.first { f in it.fases }
        when {
            // En el primer turno de una partida a dos no se roba (`isSkippingPhase`).
            f == "DRAW" && mesa.turno <= 1 && mesa.jugadores.size == 2 -> continue
            f == "COMBAT_DECLARE_ATTACKERS" && miTurno && puedeAtacar -> return "\u2192 " + tr("Atacas")
            f in PASOS_CON_COMBATE && !hayCombate && !puedeAtacar -> continue
            f == "COMBAT_DECLARE_BLOCKERS" && meAtacan -> return "\u2192 " + tr("Bloqueas")
            casilla.sinPrioridad -> continue
            f in paradas -> return "\u2192 " + tr(casilla.nombre)
        }
    }
    // Nada mas en este turno: al siguiente.  Con mas de un rival no se sabe a
    // quien le toca sin preguntar al motor, asi que no se inventa un nombre.
    val otros = mesa.jugadores.filter { !it.esLocal }
    return when {
        !miTurno && otros.size <= 1 -> "\u2192 " + tr("Tu turno")
        miTurno && otros.size == 1 -> "\u2192 " + tr("Turno de {0}", otros.first().nombre)
        else -> "\u2192 " + tr("Siguiente turno")
    }
}

private val PASOS_CON_COMBATE = setOf(
    "COMBAT_DECLARE_BLOCKERS", "COMBAT_FIRST_STRIKE_DAMAGE", "COMBAT_DAMAGE", "COMBAT_END",
)

/**
 * LOS DOS BOTONES, flotando donde cae el pulgar.
 *
 * La barra de antes ocupaba el ancho entero y unos 56 dp de alto permanentes -
 * y los ocupaba **tambien cuando no habia ningun boton**, que es la mayor parte
 * del turno del rival.  Aqui no existen hasta que el motor los enciende.
 *
 * Abajo a la derecha porque es donde llega el pulgar con el movil en
 * horizontal, y en columna con Cancelar encima: el de abajo es el que se pulsa
 * sin mirar, y ese tiene que ser el que sigue adelante.
 */
/**
 * UN BOTON POR JUGADOR cuando el motor espera que elijas un JUGADOR (decision
 * 384), como la barra del escritorio (`ActionBar.setPlayerChoices`).  Las chapas
 * ya se tocan y salen en verde (decision 265), pero en "quien empieza" el motor
 * dice *"(Haz clic en el retrato)"*, en vertical se cortaba en "(H..." y se
 * quedaba uno mirando una partida que parecia colgada.  Solo los que valen
 * (`PlayerPick.pending`); sin esa lista (el invitado en red), nada: quedan las
 * chapas.  El toque es el mismo que el de la chapa.
 */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
internal fun BotonesDeJugador(mesa: TableSnapshot, onTocarJugador: (Int) -> Unit, modifier: Modifier = Modifier) {
    if (!mesa.hayJugadorLocal || !mesa.eligiendoJugador || mesa.jugadoresElegibles.isEmpty()) return
    val validos = mesa.jugadores.filter { it.id in mesa.jugadoresElegibles && !it.haPerdido }
    if (validos.isEmpty()) return
    androidx.compose.foundation.layout.FlowRow(
        modifier,
        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.End),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        validos.forEach { j ->
            BotonPlano(if (j.esLocal) tr("{0} (tú)", j.nombre) else j.nombre, resaltado = j.esLocal) {
                onTocarJugador(j.id)
            }
        }
    }
}

/** "No" y "Si" cuando comparten la fila con "Si a todo" (decision 793). */
private val ANCHO_SI_NO = 64.dp

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
internal fun AccionesContextuales(
    mesa: TableSnapshot, onOk: () -> Unit, onCancelar: () -> Unit, modifier: Modifier = Modifier,
    /** Ver [botonesVisibles]. */
    visibles: Boolean = botonesVisibles(mesa),
    /**
     * En una fila y no en columna: la banda de abajo de la mesa de Forge
     * (decision 551), que tiene alto fijo para que las filas de cartas no
     * salten cada vez que se enciende un boton.  Los mismos botones.
     */
    enFila: Boolean = false,
    /**
     * OK delante de Cancelar (decision 581): solo en la fila de la mesa de
     * Forge, con su ajuste.  Los mismos botones, que hacen lo mismo.
     */
    okPrimero: Boolean = false,
    /** En fila, "TE TOCA BLOQUEAR" encima de los botones: junto a la mano en horizontal hay sitio (decision 929). */
    cartelEncima: Boolean = false,
) {
    if (!visibles) return
    if (mesa.ofreceMantener) {
        // Otro nodo que el de pasar: cuando llega la pregunta por la que se
        // mantenia, este se va (y suelta) y levantar el dedo no pulsa nada.
        var puesto by remember { mutableStateOf(false) }
        ArenaAccion(
            forge.neo.NeoText.get("holdPriority.button"), true, puesto, modifier = modifier,
            mantener = {
                puesto = it
                forge.neo.match.HoldPriority.hold(it)
            },
        ) {}
        return
    }
    if (!mesa.botones.hayAlguno) return

    // ------------------------------------------------------------------
    // LA GUARDIA DE COMBATE.
    //
    // Reportado jugando (21-09-2026): *"a veces me salto el combate dando a
    // OK como un loco"*.  Y no es descuido: el boton de pasar prioridad esta
    // **siempre en el mismo sitio**, asi que una rafaga de toques en la fase
    // principal se come tambien la peticion de atacantes, que llega dos
    // decimas despues y ocupa exactamente ese pixel.  El resultado es un turno
    // entero sin atacar, sin ningun aviso y sin forma de deshacerlo.
    //
    // Asi que **la primera vez que aparece una decision de combate, el boton no
    // dispara: confirma.**  El primer toque solo dice "ya lo he visto" y el
    // boton pasa a su etiqueta de verdad; el segundo es el que va al motor.
    //
    // ⚠️ Esto NO toca el motor ni las reglas.  No inventa un paso, no manda
    // nada de mas y no se salta nada: lo unico que hace es **no llamar a
    // `onOk`** en ese primer toque.  Si el jugador no toca, no pasa nada - que
    // es exactamente lo que pasaba antes.
    //
    // Y solo en combate, que es donde equivocarse cuesta la partida.  Meter
    // esto en cada prioridad convertiria el turno del rival en el doble de
    // toques, que es el problema que las paradas de fase vinieron a arreglar.
    // Y aqui tambien `decisionDeCombate`: sin el, la guardia volvia a saltar en
    // cada ventana de prioridad del paso de combate - o sea que lanzar un truco
    // costaba un toque de mas cada vez, que es justo lo contrario de lo que
    // esto viene a arreglar.
    val esDecisionDeCombate = mesa.decisionDeCombate &&
        (mesa.declarandoAtacantes || mesa.declarandoBloqueadores)
    // La llave es LA DECISION, no la fase: cambia cuando el motor pasa a pedir
    // otra cosa, y con ella vuelve la guardia.  El turno va dentro porque
    // declarar atacantes dos turnos seguidos son dos decisiones distintas.
    val llave = Triple(mesa.turno, esDecisionDeCombate, mesa.declarandoBloqueadores)
    var visto by remember(llave) {
        mutableStateOf(!(esDecisionDeCombate && mesa.confirmarCombate))
    }

    val guardia: @Composable () -> Unit = {
        if (!visto) {
            // El cartel va ENCIMA del boton y no dentro: lo que cambia no es lo
            // que el boton hace, es que todavia no lo hace.  Con el texto
            // dentro, el segundo toque se daria sin haber leido nada.
            Text(
                if (mesa.declarandoAtacantes) tr("TE TOCA ATACAR") else tr("TE TOCA BLOQUEAR"),
                color = Neo.Peligro, fontSize = 11.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.clip(RoundedCornerShape(8.dp))
                    .background(Color(0xE6140A0C))
                    .border(1.dp, Neo.Peligro.copy(alpha = .6f), RoundedCornerShape(8.dp))
                    .padding(horizontal = 8.dp, vertical = 3.dp),
            )
        }
    }
    // EN FILA, EL BOTON GRANDE NO SE APLASTA (decision 645; itch.io,
    // 07-11-2026, en vertical con "Resolverlo todo" y "Fin del turno" delante:
    // el naranja salia como "R... S...").  La fila medía a los de delante con
    // su ancho entero y al ultimo le daba lo que sobrara.  Ahora los de
    // Cancelar/Resolver llevan peso: se miden DESPUES del OK y son ellos los
    // que encogen la letra (TextoQueCabe).
    //
    // Y CON "SI A TODO" EN LA FILA, NI EL NO NI EL SI SE APLASTAN (decision 793;
    // Ana, 16-12-2026, con captura: el "No" salia como un "..." de 37 dp).
    // Eran tres y solo encogia el No.  "No" y "Si" son cortos: ancho fijo los
    // dos, y el que se queda con lo que sobra (y encoge la letra) es el verde,
    // que es el largo.
    val conSiATodo = enFila && mesa.botones.siATodo > 0 && mesa.botones.resolverTodo <= 1
    val cancelar: @Composable (Modifier, Boolean) -> Unit = { fila, conPeso ->
        // "RESOLVERLO TODO (6)" (decision 274): a la izquierda de Cancelar, en
        // su misma fila.  Encima de los dos crecia la columna hacia arriba y se
        // comia el pie de la chapa de la pila, que esta justo ahi.  Va directo
        // a MatchHub, como el aviso de bloqueos: no hace falta cablearlo por
        // cada pantalla que monta la mesa.
        val resolver = mesa.botones.resolverTodo > 1
        if (resolver && !conPeso) {
            // EN COLUMNA, SI NO CABEN LOS DOS, UNO ENCIMA DEL OTRO (decision
            // 808; Ana, 16-12-2026, en vertical): "Resolverlo todo" se media
            // entero y a "Fin de turno" le quedaba una tira de 7 dp sin texto.
            // En horizontal caben y salen en la misma linea, como siempre.
            androidx.compose.foundation.layout.FlowRow(
                fila,
                horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.End),
                verticalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                ArenaAccion(tr("Resolverlo todo ({0})", mesa.botones.resolverTodo), true, false,
                    click = { forge.neo.android.engine.MatchHub.resolverTodo() })
                if (mesa.botones.cancelar.isNotBlank()) {
                    ArenaAccion(mesa.botones.cancelar, mesa.botones.cancelarActivo, false, click = onCancelar)
                }
            }
        } else if (resolver || mesa.botones.cancelar.isNotBlank()) {
            Row(fila, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (resolver) {
                    // Tres en la fila: los dos de aqui, en dos renglones si hace
                    // falta ("Resolverlo t...", decision 808).
                    ArenaAccion(tr("Resolverlo todo ({0})", mesa.botones.resolverTodo), true, false,
                        modifier = Modifier.weight(1f, fill = false),
                        dosRenglones = true,
                        click = { forge.neo.android.engine.MatchHub.resolverTodo() })
                }
                if (mesa.botones.cancelar.isNotBlank()) {
                    ArenaAccion(mesa.botones.cancelar, mesa.botones.cancelarActivo, false,
                        modifier = when {
                            conSiATodo -> Modifier.width(ANCHO_SI_NO)
                            conPeso -> Modifier.weight(1f, fill = false)
                            else -> Modifier
                        },
                        dosRenglones = resolver,
                        click = onCancelar)
                }
            }
        }
    }
    val siATodo: @Composable (Modifier) -> Unit = { fila ->
        // "SI A TODO (N)" (decision 471): encima de No / Si, que siguen igual
        // para quien quiera decidir cada uno.  Verde y en negrita: se ve.
        if (mesa.botones.siATodo > 0) {
            TextoQueCabe(
                forge.neo.NeoText.get("trigger.yesToAll", mesa.botones.siATodo),
                color = Neo.Valido,
                style = TextStyle(fontSize = 15.sp, fontWeight = FontWeight.Bold),
                modifier = fila
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color(0xE6101A14))
                    .border(2.dp, Neo.Valido, RoundedCornerShape(10.dp))
                    .clickable { forge.neo.android.engine.MatchHub.siATodo() }
                    .padding(horizontal = if (conSiATodo) 8.dp else 16.dp, vertical = 10.dp),
            )
        }
    }
    val ok: @Composable () -> Unit = {
        if (mesa.botones.ok.isNotBlank()) {
            val rotulo = if (visto) etiquetaDeAccion(mesa, mesa.botones.ok) else tr("Entrar en combate")
            ArenaAccion(
                rotulo,
                mesa.botones.okActivo,
                true,
                modifier = (if (conSiATodo) Modifier.width(ANCHO_SI_NO) else Modifier)
                    .botonDelMando(Mando.GRANDE, mesa.botones.okActivo),
                detalle = if (visto) destinoDePasar(mesa, rotulo) else null,
            ) {
                // Un toque con la guardia puesta se queda aqui: levanta la
                // guardia y **no llega al motor**.
                if (visto) onOk() else visto = true
            }
        }
    }
    if (enFila) Column(modifier, horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(5.dp)) {
        if (cartelEncima) guardia()
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.End),
            verticalAlignment = Alignment.CenterVertically) {
            // SIN EL CARTEL EN LA FILA (decision 701; Discord, 19-11-2026, con
            // capturas: en vertical "Alpha Strike" salia como "A..." porque
            // "TE TOCA ATACAR" se medía entero y el resto encogia - desde la
            // 645, que puso la guardia en la fila).  Aqui el boton ya dice
            // "Entrar en combate" mientras la guardia esta puesta, que es el
            // aviso; en columna (horizontal) el cartel va ENCIMA y no quita
            // ancho a nadie, asi que alli se queda.
            val encoge = Modifier.weight(1f, fill = false)
            val delNo = if (conSiATodo) Modifier else encoge
            val delSiATodo = if (conSiATodo) encoge else Modifier
            if (okPrimero) {
                ok()
                siATodo(delSiATodo)
                cancelar(delNo, true)
            } else {
                cancelar(delNo, true)
                siATodo(delSiATodo)
                ok()
            }
        }
    } else {
        Column(modifier, horizontalAlignment = Alignment.End,
            verticalArrangement = Arrangement.spacedBy(5.dp)) {
            guardia()
            cancelar(Modifier, false)
            siATodo(Modifier)
            ok()
        }
    }
}

/**
 * LO QUE EL MOTOR TE ESTA PIDIENDO, y solo cuando te pide algo.
 *
 * El cartel de antes vivia en la barra de abajo y estaba SIEMPRE, tambien
 * cuando lo unico que decia era *"Priority: Ana / Turn 14"* - o sea que el
 * 80% del tiempo gastaba un renglon de ancho completo en no decir nada.
 *
 * Ahora sale cuando hay algo que contestar (hay boton encendido), cuando el
 * motor se queja de por que no te deja, o cuando estas mirando y no jugando.
 * Si nadie espera nada de ti, la mesa se ve entera - que es exactamente lo que
 * significa que nadie espera nada de ti.
 *
 * Flota, no empuja: se pinta ENCIMA del tablero con fondo translucido.
 */
@Composable
internal fun AvisoDeMesa(
    mesa: TableSnapshot,
    modifier: Modifier = Modifier,
    /**
     * EN UNA LINEA, para la franja de arriba (cuadricula, decision 490: abajo a
     * la derecha tapaba tus cartas, que es lo que el aviso te pide tocar).
     * Cabe en sus 30 dp: carta pequenya y cada renglon en una linea.
     */
    compacto: Boolean = false,
    /** Recogido aunque el jugador lo tenga abierto: no queda hueco sin tapar nada (decision 561). */
    forzarRecogido: Boolean = false,
    /**
     * Renglones para la peticion.  En la franja (compacto) cabe uno; en la banda
     * de la mesa de Forge, dos (decision 564, Discord: *"The game prompt is
     * difficult to read sometimes"* - "Put Regrowth on the t...").
     */
    lineasPeticion: Int = if (compacto) 1 else 2,
    /**
     * Si el jugador lo ha abierto entero.  Lo guarda la mesa y no el aviso (decision
     * 881): abierto crece, y si pisaba algo elegible la mesa lo cambiaba de hueco,
     * donde nacia cerrado - tocarlo solo lo movia.  Abierto, no se mueve.
     */
    estadoAbierto: androidx.compose.runtime.MutableState<Boolean>? = null,
) {
    // TAMBIEN MIENTRAS TE PIDE ELEGIR, aunque ningun boton este encendido: al
    // descartar, "OK" no se enciende hasta que eliges, y sin esto la mesa se
    // quedaba parada sin decir que esperaba un descarte (reportado en la 1.0).
    // Y ELIGIENDO UN JUGADOR, igual (26-09-2026): a cuatro, quien gana la
    // moneda elige quien empieza tocando una chapa, con Cancelar y Pasar
    // apagados.  Sin esto la mesa salia muda en T0 y parecia colgada.
    val eligiendo = LocalApuntando.current || mesa.necesarias > 0 || mesa.eligiendoJugador
    val teToca = mesa.hayJugadorLocal &&
        (mesa.botones.okActivo || mesa.botones.cancelarActivo || eligiendo ||
            // Sin su "Auto" y sin elegir aun, no hay nada encendido: decirlo igual.
            mesa.botones.devolviendoCartas)
    val alarma = mesa.porQueNo.isNotBlank() || mesa.pagoAtascado
    if (!teToca && !alarma && mesa.hayJugadorLocal) return

    val texto = mesa.mensaje.ifBlank {
        if (mesa.hayJugadorLocal) "" else tr("Mirando una partida de IA contra IA.")
    }
    val lineas = texto.trim().lines().filter { it.isNotBlank() }
    val peticion = lineas.firstOrNull().orEmpty()
    if (peticion.isBlank() && !alarma) return
    // ⚠️ EL COSTE SALE DE LA PRIMERA LINEA, no del mensaje entero: el motor mete
    // delante la descripcion de la habilidad y ahi va otra vez su coste, asi
    // que un {W}{W} salia con cuatro pastillas (decision 77).
    val coste = remember(peticion) { simbolosDeMesa(peticion) }
    val borde = when {
        mesa.porQueNo.isNotBlank() -> Neo.Peligro
        mesa.pagoAtascado -> Neo.Aviso
        mesa.fase.esCombate -> Neo.Peligro
        else -> Neo.Acento
    }

    // RECOGIDO (decision 196, Discord): "having it there really obstructs the
    // table".  Un toque lo deja en una chapita con la carta y lo que cuenta
    // (0/2, o "…"); otro toque lo abre.  Se recuerda entre partidas.  Lo que
    // NO se recoge nunca es el "por que no te deja": eso hay que leerlo.
    // Abierto entero y si algo se corta (decision 645): cambian con el texto.
    val propio = remember(texto) { mutableStateOf(false) }
    var abierto by estadoAbierto ?: propio
    val recogido = (Ajustes.avisoRecogido() || forzarRecogido && !abierto) && !alarma
    var cortado by remember(texto) { mutableStateOf(false) }
    val marcaCorte: (androidx.compose.ui.text.TextLayoutResult) -> Unit = {
        if (it.hasVisualOverflow && !cortado) cortado = true
    }
    // EN LA FRANJA, EL "POR QUE NO" VA SOLO (decision 884, Discord 25-12-2026):
    // no caben tres renglones y el tercero, que era el motivo, salia partido por
    // la mitad.  "Te toca" y el turno se leen enteros al tocarlo.
    val soloElMotivo = compacto && !abierto && mesa.porQueNo.isNotBlank()
    // Y al pagar tampoco caben tres: sin mana se queda el aviso (la carta ya sale
    // en la miniatura), y si pagas tu a mano, el nombre.
    val sinSegunda = soloElMotivo || compacto && !abierto && mesa.pagoAtascado
    val hayMasQueLeer = cortado || sinSegunda || compacto && !abierto && mesa.pagoAMano
    if (recogido) {
        Row(
            modifier
                .clip(RoundedCornerShape(10.dp))
                .background(Color(0xE60B1219))
                .border(1.dp, borde.copy(alpha = .6f), RoundedCornerShape(10.dp))
                // Recogido porque no hay hueco: abrirlo es verlo entero.
                .clickable { if (forzarRecogido) abierto = true; Ajustes.recogerAviso(false) }
                .semantics { contentDescription = tr("Abrir el aviso") }
                .padding(horizontal = 6.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            mesa.cartaDelPrompt?.let {
                MiniCarta(it, 22.dp)
                Spacer(Modifier.width(5.dp))
            }
            Box(Modifier.width(3.dp).height(18.dp).clip(RoundedCornerShape(2.dp)).background(borde))
            Spacer(Modifier.width(5.dp))
            Text(
                if (mesa.necesarias > 1) "${mesa.elegidas}/${mesa.necesarias}" else "…",
                color = if (mesa.necesarias > 1 && mesa.elegidas >= mesa.necesarias) Neo.Valido else Neo.Texto,
                fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
            )
            Spacer(Modifier.width(4.dp))
            Text("◂", color = Neo.TextoSuave, fontSize = 11.sp)
        }
        return
    }

    Row(
        modifier
            .clip(RoundedCornerShape(10.dp))
            .background(Color(0xE60B1219))
            .border(1.dp, borde.copy(alpha = .5f), RoundedCornerShape(10.dp))
            // CORTADO, UN TOQUE LO ABRE ENTERO (decision 645; itch.io,
            // 07-11-2026: *"it would be good if we could fully expand the
            // prompt to read it all"*, con un Terror que acababa en "It can't
            // b...").  Solo si algo se ha cortado: si no, el toque lo recoge
            // como siempre, y abierto, el siguiente toque tambien.
            .clickable {
                if (!abierto && hayMasQueLeer) abierto = true
                else if (abierto && forzarRecogido) abierto = false
                else { abierto = false; Ajustes.recogerAviso(true) }
            }
            .semantics { contentDescription = if (!abierto && hayMasQueLeer) tr("Ver el aviso entero") else tr("Recoger el aviso") }
            .padding(horizontal = 8.dp, vertical = if (compacto) 1.dp else 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // LA CARTA DE LA QUE VIENE LA PREGUNTA.  Cuando el juego te para, lo
        // primero que hace falta saber es de que carta viene - y mas con un
        // disparo que no has lanzado tu.
        mesa.cartaDelPrompt?.let {
            MiniCarta(it, if (compacto) 22.dp else 34.dp)
            Spacer(Modifier.width(7.dp))
        }
        Box(Modifier.width(3.dp).height(if (compacto) 18.dp else 26.dp).clip(RoundedCornerShape(2.dp)).background(borde))
        Spacer(Modifier.width(7.dp))
        val cuentaEnLinea = compacto && !abierto && mesa.necesarias > 1 && mesa.porQueNo.isBlank()
        Column(Modifier.weight(1f, fill = false)) {
            if (!soloElMotivo) Row(verticalAlignment = Alignment.CenterVertically) {
                // Con los iconos de mana, los simbolos van DENTRO del texto
                // (decision 643, itch.io 07-11-2026) y las pastillas de al lado
                // serian el mismo coste dos veces: solo con ellos apagados.
                val enLinea = IconosDeMana.encendido() && coste.isNotBlank()
                if (peticion.isNotBlank()) TextoConMana(
                    peticion, color = Neo.Texto,
                    style = TextStyle(fontSize = if (compacto) 11.sp else 13.sp,
                        lineHeight = if (compacto) 12.sp else 15.sp),
                    maxLines = if (abierto) Int.MAX_VALUE else lineasPeticion, overflow = TextOverflow.Ellipsis,
                    onTextLayout = marcaCorte,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (coste.isNotBlank() && !enLinea) {
                    Spacer(Modifier.width(8.dp))
                    CosteDeMana(coste, tamano = 16.dp)
                }
                // COMPACTO, LA CUENTA VA EN ESTA LINEA (decision 835, Discord
                // 20-12-2026: en horizontal *"it's not possible to read the
                // suitable number of candidates ... (e.g. 6 of 15 chosen)"*).
                // En la franja de arriba caben dos renglones, y la cuenta era el
                // tercero: se cortaba justo lo unico que avanza al elegir.
                if (cuentaEnLinea) {
                    Spacer(Modifier.width(8.dp))
                    Text(
                        "${mesa.elegidas}/${mesa.necesarias}",
                        color = if (mesa.elegidas >= mesa.necesarias) Neo.Valido else Neo.Elegida,
                        fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1,
                    )
                }
            }
            // LA SEGUNDA LINEA DEL MOTOR TAMBIEN (24-09-2026).  Al descartar
            // por tamanyo de mano el motor manda "Fase de Limpieza" y DEBAJO
            // "Selecciona 1 carta para descartar...", y se pintaba solo la
            // primera: la mesa parada, las cartas en verde y ni una palabra de
            // que habia que descartar.  Reportado jugando la 1.0.
            lineas.getOrNull(1)?.takeIf { it != peticion && !sinSegunda }?.let { segunda ->
                TextoConMana(segunda, color = Neo.Texto.copy(alpha = .85f),
                    style = TextStyle(fontSize = if (compacto) 9.sp else 11.sp,
                        lineHeight = if (compacto) 10.sp else 13.sp),
                    maxLines = if (abierto) Int.MAX_VALUE else if (compacto) 1 else 2,
                    overflow = TextOverflow.Ellipsis, onTextLayout = marcaCorte)
            }
            // El "por que no" va renglon a renglon y con sitio para cuatro: el
            // de un ataque rechazado dice que falta Y un ataque que vale, y
            // cortado a dos lineas se perdia justo lo segundo (28-09-2026).
            val lineasPorQueNo = if (mesa.porQueNo.isNotBlank() && !soloElMotivo) 4 else 2
            val ayuda = when {
                mesa.porQueNo.isNotBlank() ->
                    mesa.porQueNo.lines().filter { it.isNotBlank() }.joinToString("\n") { it.trim() } to Neo.Peligro
                // CUANTAS LLEVAS DE CUANTAS.  Con una eleccion de varias, el
                // mensaje del motor dice *"elige tres criaturas"* y **no cambia
                // nunca**: despues de tocar dos sigue diciendo exactamente lo
                // mismo.  Esta linea es la unica que avanza.
                mesa.necesarias > 1 && !cuentaEnLinea ->
                    tr("Llevas {0} de {1}", mesa.elegidas, mesa.necesarias) to
                        (if (mesa.elegidas >= mesa.necesarias) Neo.Valido else Neo.Elegida)
                mesa.pagoAtascado ->
                    tr("No llega el man\u00e1. Toca tus tierras para ir pagando, o Cancelar.") to Neo.Aviso
                mesa.pagoAMano && (!compacto || abierto) ->
                    tr("Lo pagas t\u00fa: toca tus tierras, o pulsa \"Auto\".") to Neo.TextoSuave
                else -> null
            }
            ayuda?.let { (t, c) ->
                Text(t, color = c, fontSize = 10.sp, lineHeight = 12.sp,
                    maxLines = if (abierto) Int.MAX_VALUE else lineasPorQueNo, overflow = TextOverflow.Ellipsis,
                    onTextLayout = marcaCorte)
            }
        }
    }
}

/**
 * Los simbolos de mana que lleve un texto del motor, en su orden.
 *
 * Tolerante a proposito: sin ninguno devuelve vacio y no se pinta nada.  Y se
 * corta en ocho porque lo que se busca es un COSTE que pagar; un texto de
 * reglas con quince simbolos no es un coste y llenaria el aviso.
 */
internal fun simbolosDeMesa(texto: String): String {
    if (!texto.contains('{')) return ""
    val fuera = StringBuilder()
    var i = 0
    var puestos = 0
    while (i < texto.length && puestos < 8) {
        val abre = texto.indexOf('{', i)
        if (abre < 0) break
        val cierra = texto.indexOf('}', abre)
        if (cierra < 0) break
        fuera.append(texto, abre, cierra + 1)
        puestos++
        i = cierra + 1
    }
    return fuera.toString()
}

// ---------------------------------------------------------------------------
// El menu y los rivales
// ---------------------------------------------------------------------------

/**
 * LO QUE NO SE USA CADA TURNO, detras de un boton.
 *
 * Tierras, registro, salir y los avisos tecnicos ocupaban cuatro rotulos fijos
 * en la cabecera.  De los cuatro, el unico que se toca a menudo es Tierras - y
 * solo con el pago automatico apagado -, asi que el menu se enciende cuando
 * hace falta y el resto del tiempo son 26 dp de boton.
 */
/** "Reiniciar el puzzle" (decision 362): lo pone el modo que lo ofrece, null = no sale. */
internal val LocalReiniciarPartida = androidx.compose.runtime.staticCompositionLocalOf<(() -> Unit)?> { null }

/** Si lo que reinicia [LocalReiniciarPartida] es una partida suelta (itch.io, 16-11-2026) y no un puzzle. */
internal val LocalReiniciarEsPartida = androidx.compose.runtime.staticCompositionLocalOf { false }

@Composable
internal fun MenuDeMesa(
    mesa: TableSnapshot,
    onCerrar: () -> Unit,
    onTierras: () -> Unit,
    onRegistro: () -> Unit,
    onAjustes: () -> Unit,
    onSalir: () -> Unit,
) {
    BackHandler(onBack = onCerrar)
    ParaLaPartidaMientrasSeVe()
    var preguntarReinicio by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    var preguntarRendir by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    var verDev by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    val reiniciar = LocalReiniciarPartida.current
    val esPartida = LocalReiniciarEsPartida.current
    if (verDev) {
        MenuDev(onVolver = { verDev = false }, onCerrar = onCerrar)
        return
    }
    if (preguntarRendir) {
        // Rendir SOLO esta partida del partido (decision 618).  No se deshace:
        // se pregunta, con la respuesta segura marcada.  Textos del jar.
        Confirmacion(
            titulo = forge.neo.NeoText.get("pause.concedeGame.ask"),
            detalle = forge.neo.NeoText.get("pause.concedeGame.detail"),
            aceptar = forge.neo.NeoText.get("pause.concedeGame.yes"),
            onAceptar = { preguntarRendir = false; onCerrar(); forge.neo.android.engine.MatchHub.rendirPartida() },
            onCancelar = { preguntarRendir = false },
        )
        return
    }
    if (preguntarReinicio && reiniciar != null) {
        // Lo jugado se pierde: se pregunta, con la respuesta segura marcada.
        // La partida suelta usa los textos del escritorio (del jar, traducidos).
        Confirmacion(
            titulo = if (esPartida) forge.neo.NeoText.get("pause.restart.ask") else tr("\u00bfReiniciar el puzzle?"),
            detalle = if (esPartida) forge.neo.NeoText.get("pause.restart.detail")
            else tr("Vuelves a la posici\u00f3n de salida y se pierde lo que has jugado."),
            aceptar = if (esPartida) forge.neo.NeoText.get("pause.restart.yes") else tr("Reiniciar"),
            onAceptar = { preguntarReinicio = false; onCerrar(); reiniciar() },
            onCancelar = { preguntarReinicio = false },
        )
        return
    }
    Box(Modifier.fillMaxSize().background(Neo.Mesa.copy(alpha = .55f)).clickable(onClick = onCerrar)) {
        Column(
            Modifier
                .align(Alignment.TopEnd)
                // CON SCROLL (decision 699; Discord, 18-11-2026: *"The game menu
                // doesn't scroll, so some options (notably "leave the game",
                // being the bottom-most one) may not be accessible"*).  En
                // horizontal, con Reiniciar, Rendir y el modo desarrollador, el
                // menu pasaba del alto de la pantalla y lo de abajo se cortaba
                // - y lo de abajo es justo Salir (principio 5: lo recortado
                // tiene que poder alcanzarse).
                .padding(top = FRANJA_SUPERIOR + 4.dp, end = 6.dp, bottom = 6.dp)
                .widthIn(min = 180.dp, max = 260.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(Neo.Panel)
                .border(1.dp, Neo.Borde, RoundedCornerShape(12.dp))
                .clickable(enabled = false) {}
                .verticalScroll(rememberScrollState())
                .padding(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (mesa.jugadores.any { it.esLocal && it.tierras.isNotEmpty() }) {
                OpcionDeMenu(
                    tr("Tierras"),
                    if (mesa.pagoAMano) tr("T\u00f3calas para pagar a mano") else tr("Verlas todas y activarlas"),
                    if (mesa.pagoAMano) Neo.Valido else Neo.Texto,
                ) { onCerrar(); onTierras() }
            }
            // TU BANQUILLO (decision 861; Discord, 24-12-2026, para los mazos de
            // deseos).  Aqui y no en la mesa: lo llevan pocos mazos.
            mesa.jugadores.firstOrNull { it.esLocal && it.banquillo > 0 }?.let { yo ->
                OpcionDeMenu(
                    tr("Banquillo"),
                    if (yo.banquillo == 1) tr("1 carta") else tr("{0} cartas", yo.banquillo),
                    Neo.Texto,
                ) { onCerrar(); forge.neo.android.engine.MatchHub.abrirZona(yo.id, "Sideboard") }
            }
            // Deshacer, cuando el ajuste lo saca del boton (decision 391).
            mesa.botones.deshacerEnMenu?.let { deshacer ->
                OpcionDeMenu(deshacer, tr("Lo último que has hecho, si se puede"), Neo.Aviso) {
                    onCerrar(); forge.neo.android.engine.MatchHub.deshacer()
                }
            }
            // REPETIR UN COMBO (decision 851, Discord 22-12-2026), con los textos
            // del escritorio.  Siempre a la vista y diciendo que falta: quien lo
            // busca lo hace ANTES de tener nada que repetir.
            if (!mesa.repeticion && mesa.hayJugadorLocal) {
                val hub = forge.neo.android.engine.MatchHub
                val puede = hub.puedeRepetir()
                OpcionDeMenu(
                    forge.neo.NeoText.get("macro.play"),
                    forge.neo.NeoText.get(if (puede) "macro.play.tip" else if (hub.repitiendo()) "macro.busy" else "macro.nothing"),
                    if (puede) Neo.Texto else Neo.TextoSuave,
                ) { if (puede) { onCerrar(); hub.repetirAcciones() } }
            }
            OpcionDeMenu(tr("Registro"), tr("Lo que ha pasado esta partida"), Neo.Texto) {
                onCerrar(); onRegistro()
            }
            // LO QUE QUEDA EN TU MAZO (decision 950; Discord, 31-12-2026), si se
            // enciende en Ajustes.  En el menu y no en la mesa: no quita sitio.
            if (!mesa.repeticion && forge.neo.android.engine.MatchHub.puedeVerLoQueQueda()) {
                OpcionDeMenu(forge.neo.NeoText.get("pause.deckLeft"), "", Neo.Texto) {
                    onCerrar(); forge.neo.android.engine.MatchHub.loQueQueda()
                }
            }
            // EL PAGO AUTOMATICO, A MANO (decision 517, Discord: "An easily
            // accessible button that toggles auto pay").  Solo si se ha pedido
            // en Ajustes: lo nuevo en la mesa sale apagado de fabrica (Ana).
            if (runCatching { forge.neo.NeoSettings.autoManaQuick() }.getOrDefault(false)) {
                val pagaSolo = Ajustes.leerBool(Ajustes.AUTO_MANA, true)
                OpcionDeMenu(
                    forge.neo.NeoText.get(if (pagaSolo) "pause.autoMana.on" else "pause.autoMana.off"),
                    forge.neo.NeoText.get("settings.autoManaQuick.tip"),
                    if (pagaSolo) Neo.Valido else Neo.Texto,
                ) {
                    Ajustes.escribirBool(Ajustes.AUTO_MANA, !pagaSolo)
                    forge.neo.android.engine.MatchHub.ajustesCambiados()
                    onCerrar()
                }
            }
            // UNO A UNO O TODOS A LA VISTA, sin ir a Ajustes (decision 673;
            // Discord, 13-11-2026: *"a quick button to switch 1v1 and all
            // players view"*).  El mismo ajuste (Ajustes.MESAS_RIVALES); solo
            // con dos o mas rivales en pie y si la pantalla da para la cuadricula.
            val rivalesEnPie = mesa.jugadores.count { !it.esLocal && !it.haPerdido }
            val cabeCuadricula = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp >=
                ANCHO_PARA_TODAS_LAS_MESAS
            if (!mesa.repeticion && rivalesEnPie > 1 && cabeCuadricula) {
                val todos = Ajustes.leerBool(Ajustes.MESAS_RIVALES, false)
                OpcionDeMenu(
                    if (todos) tr("Ver un rival cada vez") else tr("Ver todos los rivales"),
                    tr("Cambia la vista de la mesa"),
                    Neo.Texto,
                ) {
                    Ajustes.escribirBool(Ajustes.MESAS_RIVALES, !todos)
                    forge.neo.android.engine.MatchHub.ajustesCambiados()
                    onCerrar()
                }
            }
            OpcionDeMenu(tr("Ajustes"), tr("Sonido, pago del man\u00e1, la mesa..."), Neo.Texto) {
                onCerrar(); onAjustes()
            }
            // EL MODO DESARROLLADOR (decision 684): solo si la partida lo admite.
            if (!mesa.repeticion && forge.neo.android.engine.MatchHub.trampas() != null) {
                OpcionDeMenu(forge.neo.NeoText.get("pause.dev"), forge.neo.NeoText.get("dev.note"), Neo.Aviso) {
                    verDev = true
                }
            }
            if (forge.neo.android.engine.MatchHub.hayOrdenesGuardados()) {
                OpcionDeMenu(
                    tr("Olvidar los \u00f3rdenes guardados"),
                    tr("Vuelve a preguntar el orden de los disparos"),
                    Neo.Texto,
                ) { onCerrar(); forge.neo.android.engine.MatchHub.olvidarOrdenes() }
            }
            // Volver a la posicion de salida (decision 362).  No es deshacer
            // jugadas: el motor solo deshace lo que pasa por la pila.
            if (LocalReiniciarPartida.current != null && !mesa.repeticion) {
                if (esPartida) {
                    OpcionDeMenu(forge.neo.NeoText.get("pause.restart"),
                        forge.neo.NeoText.get("pause.restart.detail"), Neo.Aviso) {
                        preguntarReinicio = true
                    }
                } else OpcionDeMenu(tr("Reiniciar el puzzle"), tr("Vuelve a la posici\u00f3n de salida"), Neo.Aviso) {
                    preguntarReinicio = true
                }
            }
            // RENDIR SOLO ESTA PARTIDA en un partido al mejor de N (decision 618,
            // Discord: *"in a BO5 match, if I get mana-screwed..."*): el final
            // de siempre, con "Siguiente partida".  Encima de salir, que en un
            // partido lo rinde ENTERO.
            if (!mesa.repeticion && forge.neo.android.engine.MatchHub.puedeRendirPartida()) {
                OpcionDeMenu(
                    forge.neo.NeoText.get("pause.concedeGame"),
                    tr("Pierdes solo esta; el partido sigue"),
                    Neo.Aviso,
                ) { preguntarRendir = true }
            }
            if (mesa.repeticion) {
                // Decision 594: no hay nada que abandonar, solo dejar de verla.
                OpcionDeMenu(forge.neo.NeoText.get("replay.close"), tr("Vuelves a la lista de repeticiones"), Neo.Texto) {
                    onCerrar(); onSalir()
                }
            } else if (!mesa.hayJugadorLocal) {
                // Mirando a dos IAs no hay nada que abandonar.
                OpcionDeMenu(tr("Dejar de mirar"), "", Neo.Texto) { onCerrar(); onSalir() }
            } else OpcionDeMenu(tr("Salir de la partida"), tr("Cuenta como abandonar"), Neo.Peligro) {
                onCerrar(); onSalir()
            }
            AvisoDeCorte()
            if (mesa.sinImplementar > 0) Text(
                tr("{0} llamadas del motor sin implementar", mesa.sinImplementar),
                color = Neo.Aviso, fontSize = 10.sp,
            )
        }
    }
}

/**
 * EL MENU "DEV" (decision 684): las trampas de Forge, las mismas y con los
 * mismos textos que el escritorio (`PauseMenu.showDev`, del jar).  Cada una
 * cierra el menu y corre en su hilo (`MatchHub.trampa`).
 */
@Composable
private fun MenuDev(onVolver: () -> Unit, onCerrar: () -> Unit) {
    BackHandler(onBack = onVolver)
    val hub = forge.neo.android.engine.MatchHub
    val lista: List<Pair<String, (forge.interfaces.IDevModeCheats) -> Unit>> = listOf(
        "dev.mana" to { c -> c.generateMana() },
        "dev.untap" to { c -> c.untapPermanents() },
        "dev.tap" to { c -> c.tapPermanents() },
        "dev.life" to { c -> c.setPlayerLife() },
        "dev.addCounters" to { c -> c.addCountersToPermanent() },
        "dev.removeCounters" to { c -> c.removeCountersFromPermanent() },
        "dev.tutor" to { c -> c.tutorForCard() },
        "dev.toHand" to { c -> c.addCardToHand() },
        "dev.toBattlefield" to { c -> c.addCardToBattlefield() },
        "dev.token" to { c -> c.addTokenToBattlefield() },
        "dev.toLibrary" to { c -> c.addCardToLibrary() },
        "dev.toGraveyard" to { c -> c.addCardToGraveyard() },
        "dev.toExile" to { c -> c.addCardToExile() },
        "dev.cast" to { c -> c.castASpell() },
        "dev.repeat" to { c -> c.repeatLastAddition() },
        "dev.exileHand" to { c -> c.exileCardsFromHand() },
        "dev.exileBattlefield" to { c -> c.exileCardsFromBattlefield() },
        "dev.removeFromGame" to { c -> c.removeCardsFromGame() },
        "dev.win" to { c -> c.winGame() },
    )
    val tierras = hub.interruptoresDev[0]
    val verTodo = hub.interruptoresDev[1]
    Box(Modifier.fillMaxSize().background(Neo.Mesa.copy(alpha = .55f)).clickable(onClick = onCerrar)) {
        Column(
            Modifier
                .align(Alignment.TopEnd)
                .padding(top = FRANJA_SUPERIOR + 4.dp, end = 6.dp, bottom = 8.dp)
                .widthIn(min = 200.dp, max = 280.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(Neo.Panel)
                .border(1.dp, Neo.Borde, RoundedCornerShape(12.dp))
                .clickable(enabled = false) {}
                .verticalScroll(androidx.compose.foundation.rememberScrollState())
                .padding(8.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(forge.neo.NeoText.get("pause.dev"), color = Neo.Texto, fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp))
            Text(forge.neo.NeoText.get("dev.note"), color = Neo.TextoSuave, fontSize = 10.sp,
                modifier = Modifier.padding(horizontal = 8.dp))
            // Las cartas de tu mazo que aun no has visto, sin orden (decision 931).
            OpcionDeMenu(forge.neo.NeoText.get("pause.deckLeft"), "", Neo.Texto) {
                onCerrar(); hub.loQueQueda()
            }
            for ((clave, accion) in lista) {
                OpcionDeMenu(forge.neo.NeoText.get(clave), "", Neo.Texto) {
                    onCerrar(); hub.trampa(accion)
                }
            }
            OpcionDeMenu(forge.neo.NeoText.get(if (tierras) "dev.lands.on" else "dev.lands.off"), "", Neo.Texto) {
                hub.interruptoresDev[0] = !tierras
                onCerrar(); hub.trampa { c -> c.setCanPlayUnlimitedLands(!tierras) }
            }
            OpcionDeMenu(forge.neo.NeoText.get(if (verTodo) "dev.viewAll.on" else "dev.viewAll.off"), "", Neo.Texto) {
                hub.interruptoresDev[1] = !verTodo
                onCerrar(); hub.trampa { c -> c.setViewAllCards(!verTodo) }
            }
            OpcionDeMenu(tr("Volver"), "", Neo.Acento, onPulsar = onVolver)
        }
    }
}

@Composable
private fun OpcionDeMenu(titulo: String, ayuda: String, color: Color, onPulsar: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().heightIn(min = 44.dp).clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onPulsar).padding(horizontal = 8.dp, vertical = 6.dp),
    ) {
        Text(titulo, color = color, fontSize = 14.sp, fontWeight = FontWeight.Medium)
        if (ayuda.isNotEmpty()) Text(ayuda, color = Neo.TextoSuave, fontSize = 10.sp)
    }
}

/**
 * CONTRA QUIEN MAS ESTAS JUGANDO.  Solo con mas de un rival.
 *
 * En Commander a cuatro la pantalla ensenya **un rival cada vez** (decision 43:
 * cuatro mesas a la vez dejan las cartas ilegibles).  Estas fichas son lo unico
 * que dice que estan haciendo los otros dos sin cambiar de vista, asi que cada
 * una lleva vida, cuantos permanentes tiene, su identidad de color y si le
 * toca.
 *
 * Son mas pequenyas que las pestanyas que sustituyen porque ya no tienen que
 * hacer de cabecera: la chapa del rival que SI se esta viendo esta al lado, con
 * todo su detalle.
 *
 * ⚠️ Mientras el motor pide un RETRATO ([TableSnapshot.eligiendoJugador]) dejan
 * de cambiar de vista y pasan a **elegir jugador**.  Sin eso, "quien empieza"
 * en una mesa de cuatro es una pregunta que no se puede contestar: a dos de los
 * jugadores no habria forma de tocarlos.
 */
/**
 * QUIEN TIENE LA PRIORIDAD (Discord, 24-10-2026: *"a better signal for who has
 * priority"*): un punto ambar delante del nombre, en la chapa y en la ficha.
 * Ahi y no en la regleta, que en vertical ya se recorta: es lo que menos sitio
 * pide.  La IA pasa la prioridad en milisegundos, asi que sale solo si se queda
 * quieta 300 ms (que es cuando alguien piensa de verdad), y se va en el acto.
 *
 * ⚠️ SIN ELLA SE QUEDA SU HUECO, apagado (decision 696; Discord, 18-11-2026:
 * *"make the priority dot itself change color instead of being added and
 * removed"*).  Antes no ocupaba nada, y cada vez que la prioridad iba y venia
 * la chapa cambiaba de ancho: la de abajo comparte fila con la mano, que
 * bailaba de lado a lado.
 */
@Composable
internal fun PuntoDePrioridad(tiene: Boolean) {
    val ver by androidx.compose.runtime.produceState(false, tiene) {
        if (tiene) kotlinx.coroutines.delay(300)
        value = tiene
    }
    Text(
        "●", color = if (ver) Neo.Aviso else Neo.Borde.copy(alpha = .6f),
        fontSize = 8.sp, modifier = Modifier.padding(end = 2.dp),
    )
}

/**
 * EL ANCHO LO PONE EL NOMBRE (decision 696): la primera fila (punto y nombre)
 * se mide con el tope y fija el ancho, entre [minimo] y [maximo]; las demas se
 * colocan dentro de ese ancho y lo que no quepa se corta (se lee entero tocando
 * la chapa).  Asi la chapa mide lo mismo toda la partida: lo que va y viene
 * ("4/21 cmd", "ATACAS AQUI", una maldicion) ya no la ensancha.
 */
@Composable
private fun AnchoDelNombre(
    minimo: Dp, maximo: Dp, modifier: Modifier = Modifier, contenido: @Composable () -> Unit,
) {
    androidx.compose.ui.layout.Layout(contenido, modifier) { medibles, restricciones ->
        val tope = maximo.roundToPx().coerceAtMost(restricciones.maxWidth)
        val suelo = minimo.roundToPx().coerceAtMost(tope)
        val primera = medibles.firstOrNull()?.measure(
            androidx.compose.ui.unit.Constraints(maxWidth = tope)
        )
        val ancho = (primera?.width ?: 0).coerceIn(suelo, tope)
        val resto = medibles.drop(1).map {
            it.measure(androidx.compose.ui.unit.Constraints(maxWidth = ancho))
        }
        val filas = listOfNotNull(primera) + resto
        layout(ancho, filas.sumOf { it.height }) {
            var y = 0
            filas.forEach { f ->
                f.placeRelative(0, y)
                y += f.height
            }
        }
    }
}

/**
 * LA RESERVA DE MANA ENCIMA DE LA CHAPA, sin empujar nada (decision 696;
 * Discord, 18-11-2026: *"anything that's floating mana ... I would make them
 * stack above the chip itself"*).  Va en una ventanita que no ocupa sitio en la
 * fila, pegada al borde de arriba de la chapa: dentro, la hacia crecer hasta
 * 112 dp (decision 567) y la mano se iba de lado mientras pagabas.
 */
@Composable
private fun ManaEncimaDeLaChapa(
    mana: List<ManaFlotante>, onUsar: ((Int) -> Unit)?,
) {
    val hueco = with(LocalDensity.current) { 3.dp.roundToPx() }
    val posicion = remember(hueco) {
        object : androidx.compose.ui.window.PopupPositionProvider {
            override fun calculatePosition(
                anchorBounds: androidx.compose.ui.unit.IntRect,
                windowSize: androidx.compose.ui.unit.IntSize,
                layoutDirection: androidx.compose.ui.unit.LayoutDirection,
                popupContentSize: androidx.compose.ui.unit.IntSize,
            ): androidx.compose.ui.unit.IntOffset {
                val x = anchorBounds.left.coerceIn(0, (windowSize.width - popupContentSize.width).coerceAtLeast(0))
                val y = (anchorBounds.top - popupContentSize.height - hueco).coerceAtLeast(0)
                return androidx.compose.ui.unit.IntOffset(x, y)
            }
        }
    }
    androidx.compose.ui.window.Popup(popupPositionProvider = posicion) {
        Box(
            Modifier
                .clip(RoundedCornerShape(8.dp))
                .background(Color(0xD90B1219))
                .border(1.dp, Neo.Borde.copy(alpha = .5f), RoundedCornerShape(8.dp))
                .padding(horizontal = 4.dp, vertical = 2.dp),
        ) { ReservaDeMana(mana, onUsar = onUsar) }
    }
}

@Composable
internal fun FichasDeRival(
    rivales: List<PlayerSnapshot>,
    visto: Int,
    deTurno: Int,
    eligiendoJugador: Boolean,
    onVerRival: (Int) -> Unit,
    onTocarJugador: (Int) -> Unit,
    modifier: Modifier = Modifier,
    /** Si ESE rival se puede elegir (decision 265): no siempre valen todos. */
    elegible: (Int) -> Boolean = { eligiendoJugador },
    /**
     * Si tocar una ficha ELIGE al jugador (decision 409).  Con los botones de
     * cada jugador a la vista (`BotonesDeJugador`, decision 384) no hace falta:
     * la ficha vuelve a cambiar de mesa, que es lo que se quiere para mirar a
     * quien vas a apuntar antes de elegirlo (Discord, 18-10-2026).  Sin esos
     * botones (el invitado en red) sigue eligiendo, o no habria forma.
     */
    tocarElige: Boolean = true,
) {
    // Mantener pulsada una ficha: su informacion, sin cambiar de mesa ni elegir
    // a nadie (decision 817).  Por id: el detalle sigue vivo si algo cambia.
    var detalle by remember { mutableStateOf<Int?>(null) }
    rivales.firstOrNull { it.id == detalle }?.let { r ->
        DetalleDeJugador(r, estadoDeJugador(r)) { detalle = null }
    }
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(3.dp),
        verticalAlignment = Alignment.CenterVertically) {
        rivales.forEach { r ->
            val mirando = r.id == visto
            val eligiendoJugador = eligiendoJugador && elegible(r.id)
            val acento = when {
                // LO QUE HAY QUE ELEGIR MANDA SOBRE TODO LO DEMAS.  El motor ya
                // cambia solo a la mesa donde esta la carta (regla 1 de
                // `elegirRivalVisto`), asi que esto no desbloquea nada: lo que
                // hace es **decir por que la mesa ha cambiado sola** y, con dos
                // rivales que tienen objetivos validos, a quien mirar.
                r.tieneElegible || eligiendoJugador -> Neo.Valido
                r.esDefensorActual -> Neo.Peligro
                r.id == deTurno -> Neo.Aviso
                else -> Neo.Borde
            }
            Row(
                Modifier
                    .clip(RoundedCornerShape(9.dp))
                    .background(if (mirando) Mana.tinta(r.colores).copy(alpha = .28f) else Color(0x730B1219))
                    .border(if (mirando || eligiendoJugador || r.tieneElegible) 1.5.dp else 1.dp,
                        acento.copy(alpha = if (mirando || r.tieneElegible) .9f else .4f),
                        RoundedCornerShape(9.dp))
                    .combinedClickable(onLongClick = { detalle = r.id }) {
                        if (eligiendoJugador && tocarElige) onTocarJugador(r.id) else onVerRival(r.id)
                    }
                    .semantics {
                        contentDescription = tr("{0}, {1} vidas, {2} permanentes", r.nombre, r.vida, r.enJuego)
                    }
                    .padding(horizontal = 5.dp, vertical = 3.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                PuntoDePrioridad(r.tienePrioridad)
                // El punto de su equipo (decision 773), del color de su chapa.
                r.colorDeEquipo?.let { Box(Modifier.size(7.dp).clip(CircleShape).background(it)) }
                Text("${r.vida}", color = if (r.haPerdido) Neo.Peligro else Neo.Texto,
                    fontSize = 11.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
                Text(r.nombre.take(8), color = Neo.TextoSuave, fontSize = 9.sp, maxLines = 1)
                Text("\u00b7${r.enJuego}", color = Neo.TextoSuave.copy(alpha = .7f), fontSize = 8.sp)
                // Su mano a la vista (decision 260): con cuatro solo se ve la
                // chapa de un rival, asi que la ficha de los otros lo dice.
                val manoJugable = "Hand" in r.zonasConJugable
                if (manoJugable || r.manoVisible > 0) Text(
                    "\u25C9",
                    color = if (manoJugable) Neo.Valido else Neo.Acento,
                    fontSize = 9.sp,
                )
            }
        }
    }
}

// ---------------------------------------------------------------------------
// La mano
// ---------------------------------------------------------------------------

/**
 * LA CARTA QUE EL DEDO ESTA TOCANDO EN LA MANO.
 *
 * ⚠️ **Vive fuera de la mano a proposito, y costo un intento averiguarlo.**  La
 * primera version pintaba la vista previa dentro del propio carril de la mano,
 * desplazada hacia arriba con un `offset` negativo y con el alto sacado de
 * `positionInWindow`.  **Salia cortada por arriba**: entre los insets, la
 * franja de fases y el renglon del aviso, lo que hay encima de la mano no es lo
 * que la mano cree que hay, y una carta de 300 dp no cabe donde caben 210.
 *
 * Asi que la mano solo **dice que carta esta tocando** y la pantalla la pinta
 * donde de verdad hay sitio, que es el unico sitio que conoce el hueco entero.
 * Es el mismo reparto que [Arrastre] y [Zoom]: un objeto para el estado vivo
 * del gesto, porque lo escribe un composable y lo lee otro que no es su padre.
 */
internal object CartaEnLaMano {
    var carta by mutableStateOf<CardBrief?>(null)
        private set

    /** Donde esta el dedo, en pixeles de VENTANA.  Centra la vista previa. */
    var x by mutableFloatStateOf(0f)
        private set

    /** Si el motor esta esperando que se elija justo esta.  Cambia el rotulo. */
    var pedida by mutableStateOf(false)
        private set

    /**
     * DOBLE TOQUE Y MANTENER (decision 453): la vista previa se da la vuelta y
     * ensenya el texto traducido.  Se queda al pasar a otra carta y se va al
     * soltar el dedo.
     */
    var leyendo by mutableStateOf(false)
        private set

    fun mirar(c: CardOnTable, dedoEnVentana: Float) {
        carta = c.carta
        x = dedoEnVentana
        pedida = c.seleccionable
    }

    fun leer() {
        leyendo = true
    }

    fun soltar() {
        carta = null
        leyendo = false
    }

    /**
     * EL GESTO YA SE SABE (decision 644, itch.io 07-11-2026: *"It could show up
     * just until you play a card for the first time in a match"*).  Sacar una
     * carta de la mano a la mesa en esta partida apaga el rotulo de "sube el
     * dedo a la mesa": tapaba el pie de la carta ampliada, fuerza y
     * resistencia incluidas.  En la partida siguiente vuelve a salir.
     */
    private var sacadaEn: Any? = null

    fun sacada() {
        sacadaEn = forge.neo.android.engine.MatchHub.partidaActual
    }

    val yaSabe: Boolean
        get() = sacadaEn != null && sacadaEn === forge.neo.android.engine.MatchHub.partidaActual
}

/**
 * LA MANO: SE RECORRE CON EL DEDO, Y SOLO SE JUEGA SOLTANDO EN LA MESA.
 *
 * ⚠️ **Rehecha entera el 21-09-2026 (decision 114)**, por dos cosas que se
 * vieron jugando una partida de Commander de verdad:
 *
 * 1. **Con 31 cartas en la mano no se leia ni una.**  El abanico repartia el
 *    ancho entre todas, asi que de cada carta asomaba una tira de 20 dp: un
 *    monton de cantos de colores donde no se distingue una tierra de un
 *    contrahechizo.  Y una mano de Commander pasa de siete casi siempre.
 * 2. **Tocar una carta para mirarla la lanzaba.**  El toque corto era
 *    `selectCard`, y con el pago automatico encendido eso no es "empezar a
 *    lanzar": es **la carta en la pila, pagada y sin vuelta atras**.  Reportado
 *    asi: *"a veces quiero pulsar una carta para hacer zoom y la juego sin
 *    querer"*.
 *
 * Lo de ahora es **un solo gesto continuo**, que es como se mira una mano de
 * cartas de verdad:
 *
 * - **Apoyas el dedo** y esa carta se levanta y se ensenya **grande y entera**
 *   encima de la mano.  Es el "hover" que en tactil no existe (§7.3), resuelto
 *   por contacto en vez de por proximidad.
 * - **Deslizas a lo largo** y la vista previa va pasando de carta en carta.
 *   Da igual que sean siete o cuarenta: se recorren todas sin soltar.
 * - **Subes el dedo a la mesa** y la carta te sigue: a partir de ahi es el
 *   arrastre de siempre, con sus blancos resaltados.
 * - **Sueltas dentro de la mano y no pasa nada.**  Esta es la mitad que
 *   faltaba, y es literalmente lo que se pidio: *"como en el PC, si tienes una
 *   carta agarrada pero no la tiras al campo, esa carta no entra en juego"*.
 *
 * ⚠️ **La unica excepcion es cuando pregunta el MOTOR.**  Si la carta esta
 * marcada como elegible (`seleccionable`) hay un hilo del motor esperando que
 * senyales una de la mano - descartar, revelar, buscar -, y ahi **el toque
 * contesta**: obligar a arrastrarla a la mesa para contestar "descarta una
 * carta" seria un acertijo.  La regla queda asi: *lo que pregunta el motor se
 * contesta tocando; lo que empiezas tu se confirma soltandolo en la mesa.*
 */
/** Si es de la mano de verdad, y no una de fuera ensenyada en ella (decision 571). */
private fun esDeLaMano(c: CardOnTable) = c.zona.isEmpty() || c.zona == "Hand"

/** Lo que dura el vuelo de la carta robada, del mazo a la mano (decision 541). */
private const val VUELO_ROBO_MS = 320L

/** Y cuanto brilla despues, donde haya caido. */
private const val BRILLO_ROBO_MS = 2500L

@Composable
internal fun ManoEnAbanico(
    j: PlayerSnapshot,
    onTocar: (Int) -> Unit,
    onSoltar: (Int, Arrastre.Blanco?) -> Unit,
    modifier: Modifier = Modifier,
    /**
     * LA MANO COMO UNA FILA MAS DE LA MESA (la de Forge, decision 551): las
     * cartas de este ancho - el de la mesa -, rectas, enteras (sin salirse por
     * abajo) y desde la izquierda.  Si no caben se solapan: el dedo la recorre
     * igual que siempre, y desplazarla se pelearia con ese gesto.  0 = el abanico.
     */
    anchoEnFila: Float = 0f,
) {
    val enFila = anchoEnFila > 0f
    // En TU orden, si has movido alguna (decision 536).
    val deLaMano = OrdenDeMano.aplicar(j.cartasEnMano)
    // Y detras, desvaido, lo que puedes lanzar desde el cementerio o el exilio
    // (decision 571).  No es de la mano: ni vuela al llegar ni se cambia de sitio.
    val cartas = if (j.cartasDeFuera.isEmpty()) deLaMano else deLaMano + j.cartasDeFuera
    // LAS QUE ACABAN DE LLEGAR (decision 541, Discord, metior: *"when a card
    // is drawn, could you animate it flying into the hand from the deck"* y
    // *"the auto sort hand option ... makes it so you can't see clearly which
    // card you've just drawn"*).  Las cartas que no estaban la vez anterior
    // entran volando desde el mazo y brillan un momento donde caen, este
    // ordenada la mano o no.  Va ANTES de la salida por mano vacia: robar con
    // la mano vacia es justo cuando mas se quiere ver.
    OrdenDeMano.registrar(deLaMano.map { it.id }.toSet())
    if (cartas.isEmpty()) return
    val densidad = LocalDensity.current
    // Llevas una carta sacada y estas sobre la mano: donde caeria al soltarla.
    var destino by remember { mutableIntStateOf(-1) }
    // EL DEDO ESTA SOBRE ESTA CARTA, o -1.  Es el estado entero de la mano.
    var bajoElDedo by remember(cartas.size) { mutableIntStateOf(-1) }
    var dedoX by remember { mutableFloatStateOf(0f) }
    var sacada by remember { mutableStateOf(false) }
    var coords by remember { mutableStateOf<LayoutCoordinates?>(null) }
    // LO QUE GIRARIA "AUTO" PARA ESTA CARTA (decision 570): mientras el dedo
    // la tiene, en la mano o ya camino de la mesa.  Al soltar se va.
    val apuntada = (if (sacada) Arrastre.carta?.id else null) ?: cartas.getOrNull(bajoElDedo)?.id
    LaunchedEffect(apuntada) { MatchHub.preverPago(apuntada) }
    DisposableEffect(Unit) { onDispose { MatchHub.preverPago(null) } }

    BoxWithConstraints(modifier) {
        val ancho = maxWidth.value
        // Lo que se ve de la franja: el coste va al pie de esto (decision 631).
        val altoVisible = maxHeight.value
        // ⚠️ LA MANO SE SALE POR ABAJO DE LA PANTALLA, a proposito.
        //
        // Es lo que hace Arena y lo que hace una mano de cartas apoyada en el
        // borde de la mesa: se ve el tercio de arriba de cada carta - nombre,
        // coste y dibujo, que es con lo que se decide - y el pie se queda
        // fuera.  Asi una carta de 116 dp cabe en una franja de 80, o sea que
        // **la mano tapa un 30% menos de tablero por la misma carta**.
        val alto = maxHeight.value * if (enFila) 1f else SANGRADO_DE_MANO
        val carril = remember(cartas.size, ancho, alto, anchoEnFila) {
            Tablero.repartir(
                cuantas = cartas.size,
                ancho = ancho,
                alto = alto,
                // La mano SI es el cromo entero: es donde se decide la jugada y
                // de una carta de la mano hay que leer el texto.
                proporcion = 5f / 7f,
                // Se solapa mas que ningun carril de la mesa - una mano de
                // verdad se solapa - y **mas que antes (0,22 contra 0,30)**:
                // desde que se recorre con el dedo, lo que tape la vecina se
                // lee pasando por encima, asi que vale mas que quepan sin
                // encoger que ver un canto mas de cada una.
                pasoMinimo = 0.22f,
                preferido = if (enFila) anchoEnFila else 104f,
                // Arriba, que es lo que deja el pie fuera de la pantalla.
                alineacionY = if (enFila) 0.5f else 0f,
                alineacionX = if (enFila) 0f else 0.5f,
                filasMaximas = 1,
            )
        }
        if (carril.vacio) return@BoxWithConstraints

        // QUE CARTA HAY BAJO UN PUNTO.  La ULTIMA que lo contiene, no la
        // primera: las cartas se pintan en orden y la de la derecha tapa a la
        // de su izquierda, asi que la que se VE - y la que se coge - es la
        // ultima.  Sin esto, en una mano solapada se coge siempre la de debajo.
        fun cartaEn(xDp: Float): Int {
            val huecos = carril.huecos
            val dentro = huecos.indexOfLast { xDp >= it.x && xDp <= it.x + it.ancho }
            if (dentro >= 0) return dentro
            // Fuera por un canto: la mas cercana, que es lo que espera el dedo
            // cuando se pasa de largo por el borde.
            return if (xDp < huecos.first().x) 0 else huecos.lastIndex
        }

        // DESLIZAR HOJEA, o no (decision 758, Discord: *"I keep accidentally
        // grabbing the wrong cards"*).  Apagado, la carta queda COGIDA desde el
        // primer toque: el dedo ya no pasa a la vecina, vaya en la direccion que
        // vaya, y se saca de la mano igual que siempre (subiendo).
        val hojear = Ajustes.leerBool(Ajustes.MANO_HOJEAR, true)
        // En abanico o recta (decision 891).  Solo cambia el giro: ni el tamano ni el sitio.
        val abanico = !enFila && LocalManoEnAbanico.current
        // El boton de leer del mando (decision 853): aqui el dedo quieto no amplia.
        val densidad = LocalDensity.current
        DisposableEffect(cartas.map { it.id }, carril) {
            val leer: (Float, Float) -> Boolean = leer@{ vx, vy ->
                val c = coords?.takeIf { it.isAttached } ?: return@leer false
                val p = c.windowToLocal(Offset(vx, vy))
                val xDp = with(densidad) { p.x.toDp().value }
                if (p.y < 0f || p.y > c.size.height || carril.huecos.none { xDp >= it.x && xDp <= it.x + it.ancho }) {
                    return@leer false
                }
                Zoom.mostrarEnSerie(cartas.map { it.carta }, cartaEn(xDp))
                true
            }
            Mando.leerEnLaMano = leer
            onDispose { if (Mando.leerEnLaMano === leer) Mando.leerEnLaMano = null }
        }
        Box(
            Modifier
                .matchParentSize()
                .zIndex(3000f)
                .onGloballyPositioned { coords = it }
                .pointerInput(cartas.map { it.id }, carril, hojear) {
                    val fueraDeLaMano = (-12).dp.toPx()
                    // Cuanto tiene que subir el dedo para que la carta quede
                    // COGIDA, y cuanto tiene que volver para soltarla (decision 253).
                    val subidaQueCoge = 14.dp.toPx()
                    val subidaQueSuelta = 5.dp.toPx()
                    val tamanoFantasma = IntSize(
                        carril.anchoBaldosa.dp.roundToPx(),
                        (carril.anchoBaldosa * 7f / 5f).dp.roundToPx(),
                    )
                    fun aVentana(p: Offset): Offset =
                        coords?.takeIf { it.isAttached }?.localToWindow(p) ?: p
                    // EL DOBLE TOQUE (decision 453, Discord: *"double-click to open
                    // the translated text ... then release to have it close
                    // automatically"*).  Solo vale sobre la MISMA carta (Ana: un
                    // toque en una y otro en otra no), dos toques cortos sin sacarla
                    // ni cambiar de carta, y nunca en una que pide el motor: ahi el
                    // toque contesta.  Doble toque y soltar: la carta ampliada, como
                    // la zona de ampliar.  Doble toque y mantener: la previa se da la
                    // vuelta con el texto, y al soltar se va.
                    val toqueCorto = 250L
                    var ultimoToque = 0L
                    var ultimaCarta = -1
                    // SIN EL DOBLE SALTO (Discord, 25-10-2026, con video: *"the card
                    // kind of popping/jumping in the hand twice during the double
                    // tap"*).  Al soltar un toque corto la carta bajaba y la previa se
                    // cerraba, y el segundo toque la volvia a subir.  Ahora, tras un
                    // toque corto, la carta se queda subida lo que dura la ventana del
                    // doble toque: si llega el segundo, no se ha movido; si no, baja.
                    var esperandoSegundo = false

                    try { awaitEachGesture {
                        val abajo = if (esperandoSegundo) {
                            esperandoSegundo = false
                            val segundo = withTimeoutOrNull(viewConfiguration.doubleTapTimeoutMillis) {
                                awaitFirstDown(requireUnconsumed = false)
                            }
                            // Sin `?: run { ... }`: dentro de esa lambda el compilador
                            // no deja llamar a awaitFirstDown (suspension restringida).
                            if (segundo == null) {
                                CartaEnLaMano.soltar()
                                bajoElDedo = -1
                            }
                            segundo ?: awaitFirstDown(requireUnconsumed = false)
                        } else {
                            awaitFirstDown(requireUnconsumed = false)
                        }
                        // EL PRIMER TOQUE TIENE QUE CAER EN UNA CARTA (decision
                        // 573, Discord, con video: *"Tapping on the table in the
                        // area shown is causing the right most card of hand to
                        // enlarge"*).  La mano ocupa todo el ancho de su franja y
                        // [cartaEn] da la mas cercana a lo que caiga fuera, que
                        // es lo bueno al DESLIZAR (pasarse de largo por el borde)
                        // pero no al empezar: en la mano en fila, alineada a la
                        // izquierda, el hueco vacio de la derecha levantaba la
                        // ultima carta.  Con un margen de dedo.
                        val xIni = abajo.position.x.toDp().value
                        val primero = carril.huecos.first()
                        val ultimo = carril.huecos.last()
                        if (xIni < primero.x - 8f || xIni > ultimo.x + ultimo.ancho + 8f) {
                            if (bajoElDedo >= 0) {
                                CartaEnLaMano.soltar()
                                bajoElDedo = -1
                            }
                            ultimaCarta = -1
                            return@awaitEachGesture
                        }
                        var indice = cartaEn(abajo.position.x.toDp().value)
                        bajoElDedo = indice
                        dedoX = abajo.position.x
                        cartas.getOrNull(indice)?.let {
                            CartaEnLaMano.mirar(it, aVentana(abajo.position).x)
                        }
                        val tocada = cartas.getOrNull(indice)
                        val doble = tocada != null && !tocada.seleccionable && tocada.id == ultimaCarta &&
                            abajo.uptimeMillis - ultimoToque <= viewConfiguration.doubleTapTimeoutMillis
                        // Un doble toque se gasta: el tercero empieza de cero.
                        ultimaCarta = -1
                        if (doble) CartaEnLaMano.leer()
                        var otraCarta = false
                        var enLaMesa = false
                        // Donde se decidio la carta por ultima vez: lo que se
                        // mueve desde aqui dice si se recorre o se sube.
                        var anclaje = abajo.position
                        // La carta esta COGIDA: el dedo ha empezado a subirla y
                        // ya no se cambia por la vecina, vaya en la diagonal que
                        // vaya.  Se suelta si el dedo vuelve abajo (decision 253).
                        var cogida = !hojear
                        try {
                            while (true) {
                                val evento = awaitPointerEvent()
                                val cambio = evento.changes.firstOrNull { it.id == abajo.id } ?: break
                                // Dos dedos es un pellizco de la mesa, no una mano.
                                if (evento.changes.count { it.pressed } > 1) break
                                cambio.consume()
                                dedoX = cambio.position.x
                                // SUBIR EL DEDO POR ENCIMA DE LA MANO ES SACAR
                                // LA CARTA.  Una vez fuera ya no se cambia de
                                // carta: llevas una agarrada.
                                if (!enLaMesa && cambio.position.y < fueraDeLaMano) {
                                    enLaMesa = true
                                    sacada = true
                                    CartaEnLaMano.sacada()
                                    // Fuera de la mano manda el fantasma del
                                    // arrastre: dos cartas grandes a la vez
                                    // hacen dudar de cual se va a jugar.
                                    CartaEnLaMano.soltar()
                                    cartas.getOrNull(indice)?.let {
                                        Arrastre.empezar(it, aVentana(cambio.position), tamanoFantasma, deLaMano = true)
                                    }
                                }
                                if (enLaMesa) {
                                    Arrastre.mover(aVentana(cambio.position))
                                    // Y si ha vuelto sobre la mano, se avisa: el
                                    // fantasma se apaga y dice que la suelta la
                                    // devuelve.  Sin eso, soltar ahi parece que
                                    // no hace nada y se vuelve a intentar.
                                    Arrastre.devolviendo = cambio.position.y >= fueraDeLaMano
                                    destino = if (Arrastre.devolviendo) cartaEn(cambio.position.x.toDp().value) else -1
                                    // Sobre la mano solo se ORDENA: nada de iluminar
                                    // la carta de debajo como blanco, que parece que
                                    // las dos van a hacer algo juntas (Discord,
                                    // metior, 28-10-2026).  Lo dice la raya.
                                    if (Arrastre.devolviendo) Arrastre.sinBlanco()
                                } else {
                                    // SOLO CAMBIA DE CARTA LO QUE VA DE LADO
                                    // (decision 215).  Reportado en itch.io: al
                                    // subir una carta en diagonal, el dedo rozaba
                                    // la esquina de la vecina justo antes de salir
                                    // de la mano y se sacaba la vecina.  Recorrer
                                    // la mano es un gesto horizontal; subir es
                                    // vertical y se queda con la de donde empezo.
                                    //
                                    // Y no bastaba (decision 253, Discord: *"I'd
                                    // like the ability to swipe diagonally rather
                                    // than only straight up ... This happens a lot
                                    // when playing quickly"*).  La regla era "mas de
                                    // lado que de alto", mirada a cada paso del dedo:
                                    // en una diagonal de 45 grados la mitad de los
                                    // pasos cuentan como de lado y la carta saltaba
                                    // a la vecina.  Ahora, dos cosas:
                                    // - en cuanto el dedo SUBE un poco (14 dp) la
                                    //   carta queda cogida y no cambia, hasta que el
                                    //   dedo vuelva abajo;
                                    // - recorrer pide un gesto CLARAMENTE de lado:
                                    //   el doble de ancho que de alto.
                                    val desde = cambio.position - anclaje
                                    val subida = anclaje.y - cambio.position.y
                                    if (!cogida && subida >= subidaQueCoge) cogida = true
                                    if (hojear && cogida && subida <= subidaQueSuelta) {
                                        cogida = false
                                        anclaje = cambio.position
                                    }
                                    if (!cogida && abs(desde.x) >= 2f * abs(desde.y)) {
                                        anclaje = cambio.position
                                        val antes = indice
                                        indice = cartaEn(cambio.position.x.toDp().value)
                                        if (indice != antes) otraCarta = true
                                        bajoElDedo = indice
                                        cartas.getOrNull(indice)?.let {
                                            CartaEnLaMano.mirar(it, aVentana(cambio.position).x)
                                        }
                                    }
                                }
                                if (!cambio.pressed) {
                                    val c = cartas.getOrNull(indice)
                                    // ⚠️ DECIDE DONDE SE SUELTA, NO POR DONDE SE
                                    // HA PASADO.
                                    //
                                    // `enLaMesa` es pegajoso a proposito - una
                                    // vez sacada, la carta te sigue - pero
                                    // usarlo para decidir era un fallo, y de
                                    // los caros: subes la carta, **te
                                    // arrepientes, la devuelves a la mano y la
                                    // sueltas ahi**, y se jugaba igual.  Con el
                                    // pago automatico eso es la carta en la
                                    // pila, pagada y sin deshacer.  Reportado
                                    // con video: la mano paso de 5 a 4 y el
                                    // Talisman acabo en la pila.
                                    val sueltaEnLaMesa =
                                        enLaMesa && cambio.position.y < fueraDeLaMano
                                    val corto = !enLaMesa && !otraCarta &&
                                        cambio.uptimeMillis - abajo.uptimeMillis <= toqueCorto
                                    if (doble && corto) {
                                        // Doble toque y soltar: la carta ampliada,
                                        // con toda la mano en serie.
                                        Zoom.mostrarEnSerie(cartas.map { it.carta }, indice)
                                    } else if (sueltaEnLaMesa && Arrastre.enLaLupa) {
                                        // En la esquina de ampliar: se lee, no
                                        // se juega (decision 182).  Con toda la
                                        // mano en serie, para pasar a la de al lado.
                                        Arrastre.cancelar()
                                        Zoom.mostrarEnSerie(cartas.map { it.carta }, indice)
                                    } else if (sueltaEnLaMesa && c != null) {
                                        onSoltar(c.id, Arrastre.soltar())
                                    } else if (!enLaMesa && c?.seleccionable == true) {
                                        // El motor pregunta: el toque contesta.
                                        onTocar(c.id)
                                    } else if (enLaMesa) {
                                        // Ha vuelto a la mano: no se juega, y se
                                        // queda DONDE SE SUELTA (decision 536).
                                        Arrastre.cancelar()
                                        val a = cartaEn(cambio.position.x.toDp().value)
                                        if (c != null && a != indice && esDeLaMano(c)) {
                                            OrdenDeMano.mover(deLaMano, c.id, a.coerceAtMost(deLaMano.lastIndex))
                                        }
                                    }
                                    // Y si no, NADA.  Mirar una carta no es jugarla.
                                    // Un toque corto se apunta, por si viene el
                                    // segundo sobre la misma carta.
                                    if (!doble && corto && c != null && !c.seleccionable) {
                                        ultimoToque = cambio.uptimeMillis
                                        ultimaCarta = c.id
                                    }
                                    enLaMesa = false
                                    break
                                }
                            }
                        } finally {
                            if (enLaMesa) Arrastre.cancelar()
                            destino = -1
                            // Un toque corto que puede ser el primero de un doble:
                            // la carta y su previa se quedan hasta ver si llega el
                            // segundo (arriba, al empezar el gesto siguiente).
                            if (ultimaCarta >= 0) {
                                esperandoSegundo = true
                            } else {
                                CartaEnLaMano.soltar()
                                bajoElDedo = -1
                            }
                            sacada = false
                        }
                    } } finally {
                        // Se reinicia (cambia la mano) con la carta aun subida: que baje.
                        if (esperandoSegundo) {
                            CartaEnLaMano.soltar()
                            bajoElDedo = -1
                        }
                    }
                }
        )

        val centro = (cartas.size - 1) / 2f
        cartas.forEachIndexed { i, c ->
            val hueco = carril.huecos.getOrNull(i) ?: return@forEachIndexed
            // Por id: la que entra se ve llegar una vez (y el dex no admite un
            // return@key ahi dentro: la comprobacion va fuera).
            androidx.compose.runtime.key(c.id) {
            // La recien robada: viaja desde el mazo (abajo a la izquierda) y
            // brilla un par de segundos.  remember(c.id) la ve llegar UNA vez.
            val hace = OrdenDeMano.hace(c.id)
            val vuela = hace != null && hace < VUELO_ROBO_MS
            val llega = remember(c.id) { androidx.compose.animation.core.Animatable(if (vuela) 0f else 1f) }
            // Se apaga en Ajustes (decision 593); el vuelo se queda.
            var brilla by remember(c.id) {
                mutableStateOf(hace != null && hace < BRILLO_ROBO_MS && Ajustes.leerBool(Ajustes.BRILLO_ROBADA, true))
            }
            LaunchedEffect(c.id) {
                if (llega.value < 1f) {
                    llega.animateTo(1f, tween(VUELO_ROBO_MS.toInt(), easing = androidx.compose.animation.core.FastOutSlowInEasing))
                }
                if (brilla) {
                    kotlinx.coroutines.delay(BRILLO_ROBO_MS - (OrdenDeMano.hace(c.id) ?: BRILLO_ROBO_MS))
                    brilla = false
                }
            }
            val destacada = c.seleccionable || c.jugable
            // La que se mira se apaga mientras viaja por la mesa: lo que se
            // sigue es el fantasma del dedo, y tener las dos a la vez hace
            // dudar de cual se va a jugar.
            val mirada = i == bajoElDedo && !sacada
            val subida by animateFloatAsState(
                if (mirada) 1f else if (destacada) .35f else 0f, tween(140), label = "subir",
            )
            Box(
                Modifier
                    // La que se mira va encima de todas: si no, la vecina de la
                    // derecha le tapa media cara justo cuando se ha levantado.
                    .zIndex(if (mirada) 2000f else if (c.seleccionable) 1000f else i.toFloat())
                    .offset(x = hueco.x.dp, y = hueco.y.dp)
                    // ⚠️ SIN TOPE DE ALTO (decision 631; Discord, 05-11-2026, con
                    // video: *"the top part with the name and mana is cut off"*).
                    // La carta es MAS ALTA que la franja de la mano - se sale por
                    // abajo a proposito ([SANGRADO_DE_MANO]) -, pero `size` se
                    // queda en el alto de la franja: la baldosa salia achatada y
                    // el escaneo (ContentScale.Crop) se recortaba por arriba y por
                    // abajo.  Abajo no se ve; arriba se perdian el nombre y el
                    // coste.  Lo tapaba la tira del nombre, y al poder quitarla
                    // (decision 627) se vio.  Asi la carta mide lo que dice su
                    // hueco, pegada arriba, y lo que sobra se sale por abajo.
                    .wrapContentSize(Alignment.TopStart, unbounded = true)
                    .size(hueco.ancho.dp, hueco.alto.dp)
                    .graphicsLayer {
                        // El giro se reparte entre las cartas y se queda corto a
                        // proposito: mas de tres grados por carta y el abanico
                        // se come el alto del carril por las esquinas.  La que
                        // se mira se endereza, que es lo que hace una mano de
                        // verdad al separar una carta.
                        rotationZ = if (!abanico) 0f else ((i - centro) * 2.2f).coerceIn(-14f, 14f) * (1f - subida)
                        val falta = 1f - llega.value
                        // Desde la esquina del mazo: el borde izquierdo de la
                        // mano y un poco mas abajo.
                        translationX = -hueco.x.dp.toPx() * falta
                        translationY = -subida * size.height * .16f + size.height * .35f * falta
                        scaleX = .7f + .3f * llega.value
                        scaleY = scaleX
                        // LA QUE LLEVAS EN EL DEDO NO SE QUEDA EN LA MANO (Discord,
                        // 26-11-2026, con captura): al 35% se quedaba encima de la
                        // vecina y le emborronaba el texto.  Fuera del todo, como
                        // en Arena: queda su hueco, y donde caeria la marca la raya.
                        alpha = (if (i == bajoElDedo && sacada) 0f else 1f) * (.35f + .65f * llega.value) *
                            (if (esDeLaMano(c) || mirada) 1f else .62f)
                    }
                    .then(if (brilla) Modifier.border(2.dp, Neo.Aviso, RoundedCornerShape(5.dp)) else Modifier)
                    // TalkBack (decision 676).  Los gestos son de la mano entera
                    // (abajo), y TalkBack no los ve: cada carta lleva aqui sus dos
                    // acciones.  Si el motor la pide, el toque contesta; si no,
                    // es soltarla en la mesa, que es jugarla.
                    .cartaParaLector(
                        c,
                        if (c.seleccionable) tr("Elegir") else tr("Jugar"),
                        onTocar = { if (c.seleccionable) onTocar(c.id) else onSoltar(c.id, null) },
                        onVer = { Zoom.mostrarEnSerie(cartas.map { it.carta }, i) },
                    ),
            ) {
                CardMini(
                    c, haciaArriba = false, arrastrable = false,
                    onTocar = {}, onSoltar = {},
                    modifier = Modifier.fillMaxSize(), soloArte = false,
                    // ⚠️ Los gestos son de la MANO ENTERA, no de cada carta: el
                    // deslizamiento tiene que poder pasar de una carta a otra
                    // sin soltar, y eso no se puede hacer con un detector por
                    // carta - el primero que coge el dedo se lo queda.
                    gestos = false,
                )
                // EL NOMBRE Y EL COSTE, escritos por nosotros encima del
                // escaneo.  A este tamanyo el nombre impreso no se lee, y el
                // coste es lo primero que se mira de una carta de la mano: si
                // no se puede pagar, lo demas da igual.
                //
                // El nombre se puede quitar (decision 627, Reddit: *"remove
                // the names from the cards in a player's hand"*): la tira tapa
                // el nombre impreso y medio dibujo.  Boca abajo se queda: es
                // lo unico que dice que esa carta no se ve.  Sin foto tambien
                // sale, la dibuja CardFace con su propio nombre.
                if (LocalNombresEnMano.current || c.bocaAbajo) Text(
                    if (c.bocaAbajo) tr("Boca abajo") else c.carta.nombre,
                    color = Neo.Texto, fontSize = 9.sp, lineHeight = 10.sp,
                    maxLines = 2, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.fillMaxWidth()
                        .background(Neo.Mesa.copy(alpha = .86f)).padding(2.dp),
                )
                // Al pie de lo que SE VE, no al de la carta: desde que la carta
                // mide lo que mide (decision 631) su pie esta debajo de la
                // pantalla, y el coste se habria ido con el.
                // Y LA FUERZA/RESISTENCIA, al otro lado (decision 644, itch.io:
                // *"the UI for power and toughness are out of view"*): desde la
                // 631 el pie impreso esta bajo la pantalla y se habia ido con el.
                val ptMano = if (!c.bocaAbajo && (c.carta.poder.isNotBlank() || c.carta.resistencia.isNotBlank()))
                    c.carta.poder + "/" + c.carta.resistencia else ""
                if (c.carta.coste.isNotBlank() || ptMano.isNotEmpty()) Box(
                    Modifier.fillMaxWidth()
                        .height(minOf(hueco.alto, altoVisible - hueco.y).coerceAtLeast(0f).dp),
                ) {
                    if (c.carta.coste.isNotBlank()) Box(
                        Modifier.align(Alignment.BottomStart)
                            .background(Neo.Mesa.copy(alpha = .9f)).padding(2.dp),
                    ) {
                        CosteDeMana(c.carta.coste, tamano = 10.dp)
                    }
                    if (ptMano.isNotEmpty()) Text(
                        ptMano,
                        color = Neo.Texto, fontSize = 10.sp, lineHeight = 11.sp,
                        fontWeight = FontWeight.Bold, maxLines = 1,
                        modifier = Modifier.align(Alignment.BottomEnd)
                            .background(Neo.Mesa.copy(alpha = .9f))
                            .padding(horizontal = 3.dp, vertical = 1.dp),
                    )
                }
                // De donde viene la que no es de la mano (decision 571).  En
                // medio: el pie de la carta se sale por abajo de la pantalla.
                if (!esDeLaMano(c)) Text(
                    when (c.zona) {
                        "Graveyard" -> tr("Cementerio")
                        "Library" -> tr("Biblioteca")
                        else -> tr("Exilio")
                    },
                    color = Ajustes.colorJugable(), fontSize = 9.sp, fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    modifier = Modifier.align(Alignment.Center)
                        .clip(RoundedCornerShape(4.dp))
                        .background(Color(0xF00B1219))
                        .border(1.dp, Ajustes.colorJugable(), RoundedCornerShape(4.dp))
                        .padding(horizontal = 4.dp, vertical = 1.dp),
                )
            }
        } }

        // DONDE CAE LA QUE LLEVAS (decision 536): una raya en el canto por el
        // que entraria - a la izquierda de la carta si la llevas hacia atras,
        // a la derecha si hacia delante.
        val origen = bajoElDedo
        if (sacada && destino >= 0 && origen >= 0 && destino != origen) {
            carril.huecos.getOrNull(destino)?.let { h ->
                val x = if (destino < origen) h.x - 2f else h.x + h.ancho - 2f
                Box(
                    Modifier
                        .zIndex(2500f)
                        .offset(x = x.dp, y = h.y.dp)
                        .width(4.dp)
                        .height((h.alto * .7f).dp)
                        .background(Neo.Acento, RoundedCornerShape(2.dp)),
                )
            }
        }

    }
}

/**
 * Cuanto mas alta es una carta de la mano que la franja que ocupa.
 *
 * 1,45: se ve el 69% de arriba, que es nombre, coste y casi todo el dibujo.
 * Mas que eso y empieza a cortarse el arte; menos y no se gana nada.
 */
internal const val SANGRADO_DE_MANO = 1.45f

/**
 * LA MANO RECOGIDA: un monton de cartas que se puede tocar.
 *
 * Es un acceso a TODA la mano y nunca una carta que se pueda lanzar por
 * accidente, asi que las siluetas no responden por su cuenta: el toque es de la
 * tira entera.  El numero exacto se queda al lado aunque no quepan todas las
 * siluetas, porque cuantas cartas tienes es lo que se mira.
 */
@Composable
internal fun ManoRecogida(j: PlayerSnapshot, modifier: Modifier = Modifier, abrir: () -> Unit) {
    val requerida = j.cartasEnMano.any { it.seleccionable }
    val jugable = j.cartasEnMano.any { it.jugable }
    Row(
        modifier
            .clip(RoundedCornerShape(10.dp))
            .background(Color(0x8C0B1219))
            .clickable(onClick = abrir)
            .semantics { contentDescription = tr("Desplegar mano: {0} cartas", j.mano) }
            .padding(horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BoxWithConstraints(Modifier.weight(1f).fillMaxHeight()) {
            val visibles = j.cartasEnMano.take(8)
            val paso = ((maxWidth - 24.dp) / (visibles.size - 1).coerceAtLeast(1))
                .coerceIn(0.dp, 13.dp)
            val anchoTotal = 24.dp + paso * (visibles.size - 1).coerceAtLeast(0)
            visibles.forEachIndexed { i, c ->
                CardFace(
                    c.carta,
                    Modifier
                        .offset(x = (maxWidth - anchoTotal) / 2 + paso * i, y = 3.dp)
                        .width(24.dp)
                        .graphicsLayer { rotationZ = (i - (visibles.size - 1) / 2f) * 3f },
                    esquina = 2.dp,
                )
            }
        }
        Column(Modifier.padding(start = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                tr("Mano {0}", j.mano),
                color = if (requerida) Neo.Valido else if (jugable) Neo.Acento else Neo.Aviso,
                fontSize = 11.sp, fontWeight = FontWeight.SemiBold, maxLines = 1,
            )
            Text(if (requerida) tr("Elige una") else tr("Desplegar"), color = Neo.TextoSuave, fontSize = 8.sp)
        }
    }
}

/**
 * LA CARTA DE LA MANO QUE SE ESTA MIRANDO, grande y entera.
 *
 * La pinta la MESA y no la mano (ver [CartaEnLaMano]): aqui se conoce el hueco
 * de verdad que queda por encima del carril, asi que la carta cabe siempre.
 *
 * Tapar el tablero mientras dura no es un efecto secundario: es lo que se
 * quiere.  Mientras el dedo esta apoyado **estas leyendo una carta**, no
 * mirando la mesa - y en cuanto lo levantas vuelve todo.
 */
@Composable
internal fun PreviaDeMano(altoDisponible: Dp, anchoTotal: Dp, modifier: Modifier = Modifier) {
    val carta = CartaEnLaMano.carta ?: return
    val densidad = LocalDensity.current
    // Cuanto crece lo dice un ajuste (decision 941).  Mas de lo normal, puede
    // subir hasta la franja de fases, que mientras se lee una carta no hace falta.
    val normal = (altoDisponible - 10.dp).coerceIn(130.dp, 300.dp)
    val crece = Ajustes.leerInt(Ajustes.MANO_PREVIA, 100)
    val alto = if (crece <= 100) normal * (crece / 100f) else (normal * (crece / 100f))
        .coerceAtMost(altoDisponible + FRANJA_SUPERIOR - 26.dp)
        .coerceAtMost((anchoTotal - 8.dp) * (7f / 5f))
        .coerceAtLeast(normal)
    val ancho = alto * 5f / 7f
    val x = with(densidad) { CartaEnLaMano.x.toDp() } - ancho / 2
    // DE CARA AL TEXTO (decision 453): con doble toque y el dedo apoyado, la
    // carta gira sobre si misma y por detras esta su texto traducido.
    val giro = remember { androidx.compose.animation.core.Animatable(0f) }
    androidx.compose.runtime.LaunchedEffect(CartaEnLaMano.leyendo) {
        giro.animateTo(if (CartaEnLaMano.leyendo) 180f else 0f, tween(220))
    }
    Box(
        modifier
            .offset(x = x.coerceIn(4.dp, (anchoTotal - ancho - 4.dp).coerceAtLeast(4.dp)))
            .size(ancho, alto)
            .graphicsLayer {
                rotationY = giro.value
                cameraDistance = 12f * density
            },
        contentAlignment = Alignment.BottomCenter,
    ) {
        if (giro.value > 90f) {
            // La cara de atras, girada otra vez para leerla derecha.
            CaraDeTexto(carta, Modifier.fillMaxSize().graphicsLayer { rotationY = 180f })
        } else {
            CardFace(carta, Modifier.fillMaxSize())
        }
        // LO QUE GIRARIA "AUTO" ya no va aqui (decision 712): lo dice la mesa,
        // con el borde ambar y el "xN" en cada carta o pila.  La tira de
        // miniaturas que hubo encima de la carta (decision 710) sobraba: lo
        // pidio asi quien propuso la cuenta, "no upper box required".
        val aPagar = MatchHub.mesa.jugadores.firstOrNull { it.esLocal }?.campo.orEmpty()
            .filter { it.porPagar }
        val porPagar = aPagar.isNotEmpty()
        // Y si no se puede decir todavia (una X, escavar...), que se diga: sin
        // nada encima pareceria que no hace falta girar nada (decision 584).
        val previa = when {
            // EN TEXTO TAMBIEN, si se pide (decision 734; Discord 26-11-2026:
            // *"I hope there could at least be a toggle ... I can't see lands
            // that would automatically tap"*).  En un movil en vertical la
            // carta ampliada tapa justo la fila de tierras, y el borde ambar
            // queda debajo.  Apagado de fabrica: la 712 lo quito a peticion de
            // otro jugador.
            porPagar && Ajustes.leerBool(Ajustes.PAGO_EN_TEXTO, false) ->
                tr("Auto giraría") + ": " + aPagar.groupBy { it.carta.nombre }
                    .entries.joinToString(" · ") { (n, l) -> if (l.size > 1) n + " ×" + l.size else n }
            porPagar -> null
            MatchHub.mesa.costeDepende -> tr("El coste depende de lo que elijas")
            else -> null
        }
        // La instruccion, porque el gesto es NUEVO y no lo adivina nadie: sin
        // esta linea, quien venga de la version de antes toca una carta, no
        // pasa nada, y concluye que la mano esta rota.  ENCIMA de la carta,
        // no en su pie (decision 644): ahi tapaba la fuerza/resistencia y los
        // detalles de abajo.  Y hasta que se saca la primera carta de la
        // partida, o cuando la carta es la que el motor pide.
        val pista = when {
            CartaEnLaMano.pedida -> tr("Suelta aqu\u00ed para elegirla")
            CartaEnLaMano.yaSabe -> null
            else -> tr("Sube el dedo a la mesa para jugarla")
        }
        if (pista != null && giro.value <= 90f) Text(
            pista,
            color = Neo.Aviso, fontSize = 10.sp, fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .offset(y = if (previa != null) (-34).dp else (-4).dp)
                .layout { m, c ->
                    val p = m.measure(c.copy(minWidth = 0, maxWidth = (c.maxWidth * 1.6f).toInt()))
                    layout(p.width, p.height) { p.place(0, -p.height) }
                }
                .clip(RoundedCornerShape(6.dp))
                .background(Color(0xF00B1219))
                .padding(horizontal = 6.dp, vertical = 2.dp),
        )
        if (previa != null && giro.value <= 90f) Text(
            previa,
            color = Neo.Aviso, fontSize = 11.sp, fontWeight = FontWeight.SemiBold,
            maxLines = 2, textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .offset(y = (-6).dp)
                .layout { m, c ->
                    // Por ENCIMA de la carta, y tan ancho como haga falta.
                    val p = m.measure(c.copy(minWidth = 0, maxWidth = (c.maxWidth * 1.6f).toInt()))
                    layout(p.width, p.height) { p.place(0, -p.height) }
                }
                .clip(RoundedCornerShape(6.dp))
                .background(Color(0xF00B1219))
                .border(1.dp, Neo.Aviso.copy(alpha = 0.6f), RoundedCornerShape(6.dp))
                .padding(horizontal = 8.dp, vertical = 3.dp),
        )
    }
}

/**
 * SI LOS BOTONES SE VEN: siempre que el motor haya puesto alguno, ENCENDIDO O NO.
 *
 * ⚠️ El 24-09-2026 (decision 131) se escondieron cuando ninguno estaba
 * encendido, para que no taparan cartas en una mesa de 34 criaturas, y **rompio
 * el descarte**: al descartar, "OK" esta apagado hasta que eliges las cartas,
 * asi que desaparecian los botones y con ellos toda pista de que el turno estaba
 * parado esperandote.  Reportado jugando la 1.0 el mismo dia.  Revertido: un
 * boton apagado tambien informa - dice "aqui hay una decision tuya pendiente".
 */
@Composable
internal fun botonesVisibles(mesa: TableSnapshot): Boolean = mesa.botones.hayAlguno || mesa.ofreceMantener

/** Con algo que pulsar ("Cancelar" un pase, sin ir mas lejos) mandan los del motor. */
private val TableSnapshot.ofreceMantener: Boolean
    get() = mantenerParaParar && hayJugadorLocal && !botones.okActivo && !botones.cancelarActivo

/**
 * EL PLANO ACTIVO (decision 264, Planechase), delante de la regleta de fases.
 *
 * Esta en la zona de mando de quien lo controla, y la de un rival en la mesa
 * es solo un monton: en su turno no se veia, y es la carta que afecta a todos.
 * Aqui va su nombre siempre; tocarlo lo amplia, girado para leerlo derecho
 * (`CardBrief.apaisada`).  Con varios (un fenomeno, Spatial Merging), se pasa
 * de uno a otro en la carta ampliada.
 */
@Composable
internal fun EtiquetaDePlano(
    planos: List<CardBrief>,
    /** Solo el simbolo, donde el nombre no tiene sitio (decision 803): tocarlo lo amplia igual. */
    corta: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val nombre = forge.neo.android.engine.Pruebas.nombreDePlano ?: planos.joinToString(" · ") { it.nombre }
    Box(
        modifier
            .widthIn(max = 150.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(Neo.Aviso.copy(alpha = .18f))
            .border(1.dp, Neo.Aviso.copy(alpha = .7f), RoundedCornerShape(6.dp))
            .clickable { Zoom.mostrarEnSerie(planos, 0) }
            .semantics { contentDescription = nombre }
            .padding(horizontal = 6.dp, vertical = 3.dp),
    ) {
        Text(
            if (corta) "⬡" else "⬡ $nombre",
            color = Neo.Aviso,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
        )
    }
}

/**
 * LA CARA DE TEXTO de la vista previa (decision 453): nombre, coste, tipo, texto
 * de reglas y fuerza/resistencia, ya traducidos (son los del [CardBrief]).  Sin
 * desplazamiento: se lee con el dedo apoyado, asi que la letra se ajusta a lo
 * largo que sea el texto.
 */
@Composable
private fun CaraDeTexto(carta: CardBrief, modifier: Modifier = Modifier) {
    val texto = carta.texto.replace("\\n", "\n").trim()
    val letra = when {
        texto.length > 420 -> 9.sp
        texto.length > 260 -> 10.sp
        texto.length > 150 -> 11.sp
        else -> 12.sp
    }
    Box(
        modifier
            .clip(RoundedCornerShape(10.dp))
            .background(Neo.Panel)
            .border(1.dp, Neo.Aviso.copy(alpha = .6f), RoundedCornerShape(10.dp))
            .padding(10.dp),
    ) {
        Column(Modifier.fillMaxSize()) {
            Text(carta.nombre, color = Neo.Texto, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 2)
            if (carta.coste.isNotBlank()) {
                Spacer(Modifier.height(3.dp))
                CosteDeMana(carta.coste, tamano = 13.dp)
            }
            if (carta.tipo.isNotBlank()) {
                Text(carta.tipo, color = Neo.TextoSuave, fontSize = 10.sp, maxLines = 2)
            }
            Spacer(Modifier.height(6.dp))
            TextoConMana(
                texto.ifBlank { tr("Sin texto de reglas.") },
                color = Neo.Texto,
                style = TextStyle(fontSize = letra, lineHeight = letra * 1.35f),
                modifier = Modifier.weight(1f),
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
            )
            if (carta.poder.isNotBlank() || carta.resistencia.isNotBlank()) {
                Text(
                    carta.poder + "/" + carta.resistencia,
                    color = Neo.Texto, fontSize = 13.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier.align(Alignment.End),
                )
            }
        }
    }
}


