package forge.neo.android.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * LA REGLETA DE FASES CON INICIALES, COMO EL FORGE CLASICO (decision 155).
 *
 * Reportado desde itch.io (27-09-2026): *"the current phase indicator is
 * confusing"* - siete puntos, y solo la fase actual con nombre.  Lo que se
 * pidio es lo del Forge de siempre: las doce iniciales (UN UP DR M1 BC AT BL
 * DM EC M2 ES CU), la actual iluminada, las paradas marcadas, y **un sitio
 * donde editarlas por turno**: *"End step instant is crucial in mtg"*.
 *
 * Las iniciales son las de Forge clasico en todos los idiomas, igual que alli:
 * son un codigo, y el nombre entero sale en el dialogo.  Y se puede **plegar**
 * a la version corta de siempre con el iconito del final (*"just have a small
 * icon so it can be toggled between collapsed and opened"*), y se recuerda.
 */
internal data class FaseDeRegleta(
    val inicial: String,
    val nombre: String,
    /** Los `PhaseType` del motor que caen en esta casilla. */
    val fases: List<String>,
    /** El motor no da prioridad aqui (enderezar, limpieza): no hay parada que poner. */
    val sinPrioridad: Boolean = false,
) {
    companion object {
        val TODAS = listOf(
            FaseDeRegleta("UN", marca("Enderezar"), listOf("UNTAP"), sinPrioridad = true),
            FaseDeRegleta("UP", marca("Mantenimiento"), listOf("UPKEEP")),
            FaseDeRegleta("DR", marca("Robar"), listOf("DRAW")),
            FaseDeRegleta("M1", marca("Fase principal"), listOf("MAIN1")),
            FaseDeRegleta("BC", marca("Inicio del combate"), listOf("COMBAT_BEGIN")),
            FaseDeRegleta("AT", marca("Declarar atacantes"), listOf("COMBAT_DECLARE_ATTACKERS")),
            FaseDeRegleta("BL", marca("Declarar bloqueadores"), listOf("COMBAT_DECLARE_BLOCKERS")),
            FaseDeRegleta("DM", marca("Daño de combate"), listOf("COMBAT_FIRST_STRIKE_DAMAGE", "COMBAT_DAMAGE")),
            FaseDeRegleta("EC", marca("Final del combate"), listOf("COMBAT_END")),
            FaseDeRegleta("M2", marca("Fase principal 2"), listOf("MAIN2")),
            FaseDeRegleta("ES", marca("Paso final"), listOf("END_OF_TURN")),
            FaseDeRegleta("CU", marca("Limpieza"), listOf("CLEANUP"), sinPrioridad = true),
        )
    }
}

/** Si la regleta va plegada.  Es del jugador y se recuerda entre partidas. */
private const val REGLETA_PLEGADA = "androidPhaseStripCollapsed"

/**
 * @param turnoMio las marcas que se pintan son las del turno que se esta
 *   jugando: en el tuyo, tus paradas; en el del rival, las suyas.
 */
@Composable
internal fun RegletaDeFases(
    turno: Int,
    /** La ronda (decision 348), 0 para no ensenyarla. */
    ronda: Int = 0,
    esDeNoche: Boolean? = null,
    faseMotor: String,
    faseAgrupada: Fase,
    turnoMio: Boolean,
    paradasMias: Set<String>,
    paradasRival: Set<String>,
    onEditar: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var plegada by remember { mutableStateOf(Ajustes.leerBool(REGLETA_PLEGADA, false)) }
    val alternar = {
        plegada = !plegada
        Ajustes.escribirBool(REGLETA_PLEGADA, plegada)
    }
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        if (plegada) {
            // La de siempre: tocar ya no quita paradas de una en una, abre el
            // dialogo, que es donde se ve contra quien vale cada una.
            val paradasDelTurno = if (turnoMio) paradasMias else paradasRival
            // Recortada si no cabe, como la desplegada: el triangulito tiene que
            // seguir a la vista (con "第5轮" y "主阶段" se lo comia).
            Box(Modifier.weight(1f, fill = false).clipToBounds().clip(RoundedCornerShape(12.dp)).clickable(onClick = onEditar)) {
                RegletaCompacta(turno, faseAgrupada, paradasDelTurno, onAlternarParada = {}, ronda = ronda, esDeNoche = esDeNoche)
            }
        } else {
            // Con lo que sobre, recortada: el triangulito de plegar de al lado
            // tiene que verse siempre (en vertical las iniciales no caben, y es
            // justo plegandola como se ve entera).  Decision 193.
            Box(Modifier.weight(1f, fill = false).clipToBounds()) {
                RegletaDeIniciales(turno, faseMotor, if (turnoMio) paradasMias else paradasRival, onEditar, ronda, esDeNoche)
            }
        }
        Spacer(Modifier.width(2.dp))
        // EL ICONO DE PLEGAR.  Un triangulito y no un texto: es un control de
        // la regleta, no una accion de la partida.  36 dp de alto para el dedo.
        Box(
            Modifier
                .heightIn(min = 32.dp)
                .clip(RoundedCornerShape(8.dp))
                .clickable(onClick = alternar)
                .padding(horizontal = 6.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                if (plegada) "◂" else "▸",
                color = Neo.TextoSuave, fontSize = 12.sp,
            )
        }
    }
}

@Composable
private fun RegletaDeIniciales(
    turno: Int,
    faseMotor: String,
    paradas: Set<String>,
    onEditar: () -> Unit,
    ronda: Int = 0,
    esDeNoche: Boolean? = null,
) {
    Row(
        Modifier
            .clip(RoundedCornerShape(12.dp))
            .background(Color(0x730B1219))
            .clickable(onClick = onEditar)
            .padding(horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(1.dp),
    ) {
        esDeNoche?.let { DiaONoche(it) }
        Text(etiquetaDeTurno(turno, ronda), color = Neo.TextoSuave, fontSize = 9.sp,
            fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold)
        Spacer(Modifier.width(4.dp))
        FaseDeRegleta.TODAS.forEach { f ->
            val actual = faseMotor in f.fases
            val para = !f.sinPrioridad && f.fases.any { it in paradas }
            val combate = f.inicial in setOf("BC", "AT", "BL", "DM", "EC")
            Column(
                Modifier.height(26.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Box(
                    Modifier
                        .clip(RoundedCornerShape(3.dp))
                        .background(
                            when {
                                actual && combate -> Neo.Peligro
                                actual -> Neo.Aviso
                                else -> Color.Transparent
                            }
                        )
                        .padding(horizontal = 2.dp),
                ) {
                    Text(
                        f.inicial,
                        color = when {
                            actual -> Neo.Mesa
                            para -> Neo.Texto
                            else -> Neo.TextoSuave.copy(alpha = .55f)
                        },
                        fontSize = 9.sp,
                        fontWeight = if (actual || para) FontWeight.Bold else FontWeight.Normal,
                        fontFamily = FontFamily.Monospace,
                        maxLines = 1,
                    )
                }
                // LA RAYITA: aqui se para.  Debajo y no como color de la letra
                // sola, porque la actual ya lleva fondo y las dos cosas tienen
                // que poder verse a la vez.
                Spacer(Modifier.height(2.dp))
                Box(
                    Modifier
                        .width(14.dp)
                        .height(2.dp)
                        .background(if (para) Neo.Acento else Color.Transparent)
                )
            }
        }
    }
}

/** El rotulo del escritorio (`PhaseRail.setDayTime`), ya en los once idiomas. */
internal fun textoDeDiaONoche(noche: Boolean): String =
    forge.neo.NeoText.get(if (noche) "phase.night" else "phase.day")

/**
 * EL SOL O LA LUNA, delante del turno (decision 936; #suggestions, 30-12-2026, un mazo
 * de hombres lobo: *"Android does not have this indicator"*).  Solo sale cuando la
 * partida lleva la cuenta de dia y noche, que es casi nunca: ahi no quita sitio.
 */
@Composable
internal fun DiaONoche(noche: Boolean, modifier: Modifier = Modifier) {
    val nombre = textoDeDiaONoche(noche)
    androidx.compose.foundation.Canvas(
        modifier.padding(end = 4.dp).size(15.dp).semantics { contentDescription = nombre },
    ) {
        val c = androidx.compose.ui.geometry.Offset(size.width / 2f, size.height / 2f)
        val r = size.minDimension / 2f
        if (noche) {
            val entera = androidx.compose.ui.graphics.Path().apply {
                addOval(androidx.compose.ui.geometry.Rect(c, r * .88f))
            }
            val mordisco = androidx.compose.ui.graphics.Path().apply {
                addOval(androidx.compose.ui.geometry.Rect(
                    androidx.compose.ui.geometry.Offset(c.x + r * .48f, c.y - r * .28f), r * .74f))
            }
            drawPath(
                androidx.compose.ui.graphics.Path.combine(
                    androidx.compose.ui.graphics.PathOperation.Difference, entera, mordisco),
                Color(0xFFB9C8F2),
            )
        } else {
            drawCircle(Neo.Aviso, r * .5f, c)
            repeat(8) { i ->
                val a = Math.PI * i / 4
                val d = androidx.compose.ui.geometry.Offset(kotlin.math.cos(a).toFloat(), kotlin.math.sin(a).toFloat())
                drawLine(Neo.Aviso, c + d * (r * .68f), c + d * (r * .98f), strokeWidth = r * .17f,
                    cap = androidx.compose.ui.graphics.StrokeCap.Round)
            }
        }
    }
}

/**
 * EL DIALOGO DE PARADAS: dos filas, las del rival y las tuyas, como el
 * "Auto Skip Phase" de Forge clasico.  Se edita una copia y se aplica al
 * aceptar; cancelar no toca nada.
 *
 * Enderezar y limpieza salen apagadas: el motor no da prioridad ahi, asi que
 * una parada seria un boton que no hace nada.  Y la fase principal de TU turno
 * no se quita (ver [Fase.fija]): sin ella no hay donde jugar tierras.
 */
@Composable
internal fun DialogoDeParadas(
    paradasMias: Set<String>,
    paradasRival: Set<String>,
    onAceptar: (Set<String>, Set<String>) -> Unit,
    onCerrar: () -> Unit,
    /** El orden de turnos (ver [ordenDeTurnos]): vacio si no se ensenya. */
    orden: List<Pair<String, Boolean>> = emptyList(),
    esDeNoche: Boolean? = null,
) {
    var mias by remember { mutableStateOf(paradasMias) }
    var rival by remember { mutableStateOf(paradasRival) }
    BackHandler(onBack = onCerrar)
    Box(
        Modifier
            .fillMaxSize()
            .background(Neo.Mesa.copy(alpha = .72f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onCerrar,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier
                .padding(16.dp)
                .widthIn(max = 640.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(Neo.Panel)
                .border(1.dp, Neo.Borde, RoundedCornerShape(16.dp))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {},
                )
                .verticalScroll(rememberScrollState())
                .padding(18.dp),
        ) {
            // El sol o la luna de la regleta, con su nombre: tocarla abre esto.
            esDeNoche?.let {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    DiaONoche(it)
                    Text(textoDeDiaONoche(it), color = Neo.Texto, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                }
                Spacer(Modifier.height(10.dp))
            }
            Text(tr("Paradas de fase"), color = Neo.Texto, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            Text(
                tr("Marcadas: ahí te da la prioridad aunque no tengas nada que jugar. Las demás se pasan solas, salvo que el rival lance algo."),
                color = Neo.TextoSuave, fontSize = 12.sp,
            )
            // EL ORDEN DE TURNOS (decision 493), con tres o mas: las paradas
            // del rival valen en el turno de cada uno, y aqui se ve cuando toca.
            if (orden.size >= 3) {
                Spacer(Modifier.height(12.dp))
                LineaDeOrden(orden)
            }
            Spacer(Modifier.height(14.dp))
            FilaDeParadas(tr("Turno del rival"), rival, fijaMain1 = false) { rival = it }
            Spacer(Modifier.height(10.dp))
            FilaDeParadas(tr("Tu turno"), mias, fijaMain1 = true) { mias = it }
            Spacer(Modifier.height(10.dp))
            // La leyenda: las iniciales son un codigo, y aqui es donde se aprende.
            Text(
                FaseDeRegleta.TODAS.joinToString("  ·  ") { it.inicial + " " + tr(it.nombre).lowercase() },
                color = Neo.TextoSuave, fontSize = 10.sp, lineHeight = 14.sp,
            )
            Spacer(Modifier.height(14.dp))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                BotonPlano(tr("Cancelar"), onPulsar = onCerrar)
                Spacer(Modifier.weight(1f))
                BotonGrande(tr("Aceptar")) { onAceptar(mias, rival); onCerrar() }
            }
        }
    }
}

@Composable
private fun FilaDeParadas(
    titulo: String,
    paradas: Set<String>,
    fijaMain1: Boolean,
    onCambio: (Set<String>) -> Unit,
) {
    // EL TITULO ENCIMA Y LAS DOCE CASILLAS REPARTIENDO EL ANCHO (Discord,
    // 29-10-2026, en vertical: solo se veian de UN a AT).  Con el titulo al
    // lado y 36 dp por casilla pedia unos 610 dp, y un movil en vertical da
    // 360-410: las seis ultimas se salian del dialogo.
    Column {
        Text(titulo, color = Neo.Texto, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(4.dp))
        Row(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .border(1.dp, Neo.Borde, RoundedCornerShape(8.dp)),
        ) {
            FaseDeRegleta.TODAS.forEach { f ->
                // Enderezar y limpieza se ven VACIAS (ahi no hay prioridad que
                // dar), y la principal de tu turno se ve PUESTA: esta siempre.
                val fija = fijaMain1 && f.inicial == "M1"
                val puesta = !f.sinPrioridad && (fija || f.fases.any { it in paradas })
                val apagada = f.sinPrioridad || fija
                Box(
                    Modifier
                        .weight(1f)
                        .height(40.dp)
                        .background(if (puesta) Neo.Acento else Color.Transparent)
                        .then(
                            if (apagada) Modifier
                            else Modifier.clickable {
                                onCambio(if (puesta) paradas - f.fases.toSet() else paradas + f.fases)
                            }
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        f.inicial,
                        color = when {
                            puesta -> Neo.Mesa
                            apagada -> Neo.TextoSuave.copy(alpha = .35f)
                            else -> Neo.Texto
                        },
                        fontSize = 11.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace,
                        maxLines = 1, softWrap = false,
                    )
                }
            }
        }
    }
}

/**
 * "T23", o "T23 · R12" con la ronda (decision 348).  La "R" va por `tr`: cada
 * idioma pone su inicial de ronda.
 */
internal fun etiquetaDeTurno(turno: Int, ronda: Int): String =
    if (ronda > 0) "T$turno · " + tr("R{0}", ronda) else "T$turno"

/**
 * EL ORDEN DE TURNOS (decision 493; Discord, 24-10-2026: *"somewhere on the UI
 * that shows the turn order"*).  El que juega ahora el primero y detras los
 * que vienen, en el orden de los asientos del motor y sin los que han perdido.
 * El sentido invertido (Aeon Engine) no lo publica el motor.  Cada uno con
 * `true` si eres tu.
 */
internal fun ordenDeTurnos(
    jugadores: List<PlayerSnapshot>,
    deTurno: Int,
    /** Two-Headed Giant (decision 687): id -> equipo.  Vacio sin 2HG. */
    equipoDe: Map<Int, Int> = emptyMap(),
): List<Pair<String, Boolean>> {
    val inicio = jugadores.indexOfFirst { it.id == deTurno }
    if (inicio < 0) return emptyList()
    val enOrden = jugadores.indices
        .map { jugadores[(inicio + it) % jugadores.size] }
        .filter { !it.haPerdido }
    if (equipoDe.isEmpty()) return enOrden.map { it.nombre to it.esLocal }
    // Un turno por equipo, con los dos nombres juntos: "Tu + Paige".
    val vistos = HashSet<Int>()
    val out = ArrayList<Pair<String, Boolean>>()
    for (j in enOrden) {
        if (j.id in vistos) continue
        val equipo = enOrden.filter { it.id !in vistos && equipoDe[it.id] != null && equipoDe[it.id] == equipoDe[j.id] }
            .ifEmpty { listOf(j) }
        equipo.forEach { vistos.add(it.id) }
        val tuyo = equipo.any { it.esLocal }
        val nombre = equipo.joinToString(" + ") {
            if (it.esLocal && equipo.size > 1) forge.neo.NeoText.get("phase.stops.mine") else it.nombre
        }
        out.add(nombre to tuyo)
    }
    return out
}

/** "Orden de turnos  Lily › Tú › Paige › Ellen", con el del turno encendido. */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun LineaDeOrden(orden: List<Pair<String, Boolean>>) {
    Text(forge.neo.NeoText.get("phase.order"), color = Neo.Texto, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
    Spacer(Modifier.height(4.dp))
    androidx.compose.foundation.layout.FlowRow(
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        orden.forEachIndexed { i, (nombre, tu) ->
            if (i > 0) Text("›", color = Neo.TextoSuave, fontSize = 13.sp)
            Text(
                // Un equipo de Two-Headed Giant ("Tu + Paige") ya viene escrito entero.
                if (tu && !nombre.contains(" + ")) forge.neo.NeoText.get("phase.stops.mine") else nombre,
                color = if (i == 0 || tu) Neo.Texto else Neo.TextoSuave,
                fontSize = 13.sp,
                fontWeight = if (i == 0) FontWeight.Bold else FontWeight.Normal,
                modifier = if (i == 0) Modifier
                    .clip(RoundedCornerShape(4.dp))
                    .background(Neo.Acento.copy(alpha = .22f))
                    .padding(horizontal = 6.dp)
                else Modifier,
            )
        }
    }
    Text(forge.neo.NeoText.get("phase.order.tip"), color = Neo.TextoSuave, fontSize = 11.sp)
}
