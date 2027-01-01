package forge.neo.android.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min

/**
 * LA MESA EN VERTICAL CON LAS CARTAS COMO EL FORGE DE MOVIL (decision 551).
 *
 * Discord, 28-10-2026, con dos capturas en vertical (la de Forge y la nuestra):
 * *"In Forge, those rows have all the cards in the same proportions. And those
 * rows are all scrollable. Compared to NEO, cards are all different sizes,
 * there's things overlapping things"*.  Ana: un ajuste, apagado de fabrica, que
 * copie de Forge **las cartas y las filas** - *"nuestra UI es mas bonita"* -:
 * chapas, regleta de fases, aviso y botones siguen siendo los nuestros.
 *
 * Lo que se copia de `VField` / `VPlayerPanel` / `MatchScreen` del Forge de movil:
 *
 * - **Dos filas por jugador y todas del mismo alto**, que sale de dividir la
 *   pantalla entre las filas que hay (`FieldScroller.layoutAndGetScrollBounds`):
 *   las dos de cada rival, las dos tuyas y tu mano.  Mismo alto = **la misma
 *   carta en todas las filas**, que es la queja entera.
 * - **Que va en cada fila** (`VField.updateRoutine`): con criaturas, la de
 *   delante son las criaturas y la de atras las tierras y luego lo demas; sin
 *   criaturas, delante lo demas y detras las tierras.  El rival, al reves (sus
 *   tierras arriba del todo).
 * - **Cada fila se desplaza** si no cabe, pegada a la izquierda, con el carril
 *   de siempre ([FilaForge]).
 * - **Lo enganchado asoma a un lado** y la criatura no encoge ([ASOMA_LATERAL]).
 * - **La zona de mando al final de la fila de tierras**, dos cartas como mucho.
 * - **La mano es otra fila**, al mismo tamanyo, debajo de tus tierras.
 * - **La carta entera**, como en Forge, aunque este puesto "Solo el arte": la
 *   baldosa apaisada a lo alto de una fila dejaba dos cartas y media por fila
 *   en un movil (visto en el emulador).
 *
 * Y lo que NO tapa nada, que era la otra mitad de la queja: la chapa de cada
 * rival va en su linea encima de su campo, con sus montones dentro (no hay
 * columna de montones quitando ancho a las filas), y la tuya, el aviso y los
 * botones en una banda de alto FIJO debajo de la mano ([BandaDeAbajoForge]):
 * fija para que las filas no salten cada vez que el motor enciende un boton.
 */
internal object DisposicionForge {
    /** En vertical (decision 551). */
    var encendida by mutableStateOf(false)

    /** En horizontal (decision 766): solo las cartas del campo en filas (LocalFilasForge). */
    var enHorizontal by mutableStateOf(false)
    private var leida = false

    fun asegurarLeida() {
        if (!leida) {
            leida = true
            encendida = leer()
            enHorizontal = leerHorizontal()
        }
    }

    fun leer(): Boolean =
        runCatching { Ajustes.leerBool(Ajustes.MESA_VERTICAL_FORGE, false) }.getOrDefault(false)

    fun leerHorizontal(): Boolean =
        runCatching { Ajustes.leerBool(Ajustes.MESA_HORIZONTAL_FORGE, false) }.getOrDefault(false)
}

/**
 * LO GRANDES QUE SALEN LAS CARTAS DE LA MESA (decision 929).  Benzmerc (supporter), 30-12-2026, a cuatro y en
 * horizontal: *"cant see most of my cards ... resize my cards to mini"*.
 *
 * [factor] multiplica el tamanyo que tendria UNA carta sola en su carril, y tambien lo que un carril y una
 * casilla piden como poco para no desplazarse: con las cartas mas pequenyas caben mas antes de tener que
 * deslizar.  En 1 (de fabrica) no cambia ninguna cuenta.  La mano y las cartas ampliadas no lo miran.
 */
internal object TamanoDeMesa {
    var factor by mutableFloatStateOf(1f)
        private set
    private var leido = false

    fun asegurarLeido() {
        if (!leido) leer()
    }

    fun leer() {
        leido = true
        factor = when (runCatching { Ajustes.leerInt(Ajustes.MESA_TAMANO, 0) }.getOrDefault(0)) {
            1 -> 0.8f
            2 -> 0.62f
            else -> 1f
        }
    }

    /** Una carta de mesa no baja de aqui por el ajuste: mas pequenya no se acierta con el dedo. */
    private const val SUELO = 42f

    /** El tope de ancho de una carta en un carril donde sola mediria [sola]. */
    fun tope(preferido: Float, sola: Float, factor: Float = this.factor): Float =
        if (factor >= 1f) preferido else min(preferido, sola).let { max(min(it, SUELO), it * factor) }
}

/** La linea de la chapa de cada rival, encima de su campo. */
internal val ALTO_CHAPA_FORGE: Dp = 34.dp

/**
 * La de tu chapa y el aviso, debajo de la mano.  42 y no 34: el aviso lleva
 * aqui DOS renglones de peticion (decision 564); con uno se cortaba.
 */
private val ALTO_LINEA_MIA_FORGE: Dp = 42.dp

/** La de los botones: lo que mide un boton con su linea de "a donde lleva". */
private val ALTO_BOTONES_FORGE: Dp = 56.dp

/** Lo que se lleva la banda de abajo entera, y que el tablero no usa. */
internal val BANDA_DE_ABAJO_FORGE: Dp = ALTO_LINEA_MIA_FORGE + ALTO_BOTONES_FORGE

/** Lo que mide la linea de combate (ver [LineaDeCombate]). */
private const val ALTO_LINEA_DE_COMBATE = 14f

/** Entre dos rivales, con todos a la vista. */
private const val ENTRE_RIVALES = 4f

/**
 * El alto de cada fila y el tamanyo de la carta, el mismo para toda la mesa.
 *
 * @param fila el alto de cada fila (y del hueco de la carta), en dp.
 * @param anchoMano el de las cartas de la mano: el cromo entero siempre, asi
 *   que con "Solo el arte" (baldosa apaisada) no es el de la mesa.
 */
internal data class MedidasForge(
    val fila: Float,
    val anchoBaldosa: Float,
    val altoBaldosa: Float,
    val anchoMano: Float,
)

internal fun medidasForge(alto: Float, ancho: Float, rivales: Int, conMano: Boolean, soloArte: Boolean): MedidasForge {
    val n = rivales.coerceAtLeast(1)
    val filas = 2 * n + 2 + if (conMano) 1 else 0
    val fijo = n * ALTO_CHAPA_FORGE.value + ALTO_LINEA_DE_COMBATE + (n - 1) * ENTRE_RIVALES
    val fila = ((alto - fijo) / filas).coerceAtLeast(30f)
    val proporcion = proporcionDeBaldosa(soloArte)
    var altoBaldosa = fila - 4f
    var anchoBaldosa = altoBaldosa * proporcion
    // CARTAS ENTERAS A LA VISTA, como en la 430: la carta baja un poco (nunca
    // sube, se saldria de su fila) para que en el ancho quepa un numero exacto.
    // Si para eso tuviera que encoger mas de un 20 %, se queda como esta.
    val util = ancho - 8f
    val aire = max(4f, anchoBaldosa * 0.08f)
    val k = ceil((util + aire) / (anchoBaldosa + aire) - 0.02f).toInt().coerceAtLeast(1)
    val justa = (util - aire * (k - 1)) / k
    if (justa < anchoBaldosa && justa >= anchoBaldosa * 0.8f) {
        anchoBaldosa = justa
        altoBaldosa = justa / proporcion
    }
    val anchoMano = if (soloArte) (fila - 4f) * 5f / 7f else anchoBaldosa
    // El ajuste de tamanyo, solo a las cartas de la mesa: la mano se queda como esta.
    if (TamanoDeMesa.factor < 1f) {
        anchoBaldosa = TamanoDeMesa.tope(anchoBaldosa, anchoBaldosa)
        altoBaldosa = anchoBaldosa / proporcion
    }
    return MedidasForge(fila, anchoBaldosa, altoBaldosa, anchoMano)
}

/**
 * EL TABLERO, de arriba abajo: cada rival (su chapa, sus tierras, sus
 * criaturas), la linea de combate, tus criaturas, tus tierras y tu mano.
 *
 * @param rivales los que se ven: el de la pestanya, o todos con "todos a la vista".
 */
@Composable
internal fun MesaEstiloForge(
    mesa: TableSnapshot,
    rivales: List<PlayerSnapshot>,
    yo: PlayerSnapshot?,
    medidas: MedidasForge,
    onTocarCarta: (Int) -> Unit,
    onTocarJugador: (Int) -> Unit,
    onSoltar: (Int, Arrastre.Blanco?) -> Unit,
    onAbrirZona: (Int, String) -> Unit,
    onVerTierras: (Int) -> Unit,
) {
    val turno = colorDelTurno(mesa, yo)
    Column(Modifier.fillMaxSize()) {
        rivales.forEachIndexed { i, r ->
            if (i > 0) Box(
                Modifier.fillMaxWidth().height(ENTRE_RIVALES.dp).padding(vertical = 1.5.dp)
                    .background(Neo.Borde.copy(alpha = .5f)),
            )
            Column(
                Modifier.fillMaxWidth()
                    .brilloDeTurno(turno.takeIf { mesa.esDeTurno(r.id) }, abajo = true),
            ) {
                Box(
                    Modifier.fillMaxWidth().height(ALTO_CHAPA_FORGE),
                    contentAlignment = Alignment.Center,
                ) {
                    ChapaDeJugador(
                        r, mesa.esDeTurno(r.id), mesa.puedeElegirse(r.id),
                        onTocarJugador, onAbrirZona,
                    )
                }
                CampoForge(r, true, mesa, medidas, onTocarCarta, onSoltar, onAbrirZona, onVerTierras)
            }
        }
        LineaDeCombate(mesa.combate.isNotEmpty(), turno, mesa.fase, mesa.faseMotor)
        Column(
            Modifier.fillMaxWidth()
                .brilloDeTurno(turno.takeIf { yo != null && mesa.deTurno == yo.id }, abajo = false),
        ) {
            yo?.let { j ->
                CampoForge(j, false, mesa, medidas, onTocarCarta, onSoltar, onAbrirZona, onVerTierras)
                if (j.esLocal) {
                    Box(Modifier.fillMaxWidth().height(medidas.fila.dp).padding(horizontal = 4.dp)) {
                        ManoEnAbanico(
                            j, onTocarCarta, onSoltar, Modifier.fillMaxSize(),
                            anchoEnFila = medidas.anchoMano,
                        )
                    }
                }
            }
        }
    }
}

/** Las dos filas de un jugador, y su zona de mando al final de la de tierras. */
@Composable
private fun CampoForge(
    j: PlayerSnapshot,
    superior: Boolean,
    mesa: TableSnapshot,
    m: MedidasForge,
    tocarOriginal: (Int) -> Unit,
    onSoltar: (Int, Arrastre.Blanco?) -> Unit,
    onAbrirZona: (Int, String) -> Unit,
    onVerTierras: (Int) -> Unit,
) {
    // Tocar una tierra del rival sin que nadie pregunte las abre en grande
    // (decision 336), igual que en la mesa de siempre.
    val apuntando = LocalApuntando.current
    val onTocar: (Int) -> Unit = if (j.esLocal) tocarOriginal else { id ->
        val tierra = j.tierras.firstOrNull { it.id == id }
        if (tierra != null && !tierra.seleccionable && !apuntando) onVerTierras(j.id) else tocarOriginal(id)
    }
    val criaturas = remember(j.criaturas, mesa.apilarFichas) { apilarIguales(j.criaturas, mesa.apilarFichas) }
    val tierras = remember(j.tierras, mesa.apilarFichas) { apilarIguales(j.tierras, mesa.apilarFichas) }
    val otros = remember(j.permanentes, mesa.apilarFichas) { apilarIguales(j.permanentes, mesa.apilarFichas) }
    // Lo que va en cada fila, como `VField.updateRoutine`.
    val delante = if (criaturas.isEmpty()) otros else criaturas
    val detras = if (criaturas.isEmpty()) tierras else tierras + otros
    val mando = j.comandantes + j.mando.filterNot { it.comandante }
    // Ampliar una carta deja pasar a las de al lado (decision 315), cada copia
    // de una pila y las fichas una vez (decision 368), como en la de siempre.
    val serieDeMesa = remember(delante, detras) {
        (delante + detras).flatMap { p -> if (p.cara.ficha) listOf(p.cara) else p.todas }
    }
    val alto = m.fila.dp
    CompositionLocalProvider(LocalSerieDeMesa provides serieDeMesa) {
        @Composable
        fun Delante() {
            Box(Modifier.fillMaxWidth().height(alto).padding(horizontal = 4.dp)) {
                if (delante.isEmpty() && detras.isEmpty() && mando.isEmpty()) {
                    Text(
                        if (!j.esLocal) tr("CAMPO RIVAL") else tr("TU CAMPO"),
                        color = Neo.TextoSuave.copy(alpha = .28f),
                        style = TextStyle(fontSize = 10.sp, letterSpacing = 3.sp),
                        modifier = Modifier.align(Alignment.Center),
                    )
                }
                FilaForge(
                    delante, m.anchoBaldosa, m.altoBaldosa, superior,
                    arrastrable = j.esLocal, soloArte = false,
                    etiqueta = if (criaturas.isEmpty()) tr("Permanentes no criatura") else tr("Criaturas"),
                    onTocar = onTocar, onSoltar = onSoltar, modifier = Modifier.fillMaxSize(),
                )
            }
        }
        @Composable
        fun Detras() {
            Row(Modifier.fillMaxWidth().height(alto).padding(horizontal = 4.dp)) {
                FilaForge(
                    detras, m.anchoBaldosa, m.altoBaldosa, superior,
                    // Las tierras no se arrastran (en la de siempre tampoco), y un
                    // permanente arrastrado fuera de combate no hace nada.
                    arrastrable = false, soloArte = false,
                    etiqueta = tr("Tierras"),
                    onTocar = onTocar, onSoltar = onSoltar,
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                )
                if (mando.isNotEmpty()) {
                    MandoForge(mando, superior, m, onTocar) { onAbrirZona(j.id, "Command") }
                }
            }
        }
        if (superior) {
            Detras()
            Delante()
        } else {
            Delante()
            Detras()
        }
    }
}

/**
 * LA ZONA DE MANDO, al final de la fila de tierras (como el Forge de movil):
 * dos cartas como mucho, y si hay mas, una pastilla que abre la zona entera
 * (decision 219).
 */
@Composable
private fun MandoForge(
    mando: List<CardOnTable>,
    superior: Boolean,
    m: MedidasForge,
    onTocar: (Int) -> Unit,
    onVerTodo: () -> Unit,
) {
    // EN VERTICAL, SOLO EL COMANDANTE (decision 754, Discord 29-11-2026, con
    // captura de Rogue: *"the real estate on the screen taken really does cut
    // down what's available for the rest of card deployment"*).  Dos cartas
    // enteras se comian mas de media fila de tierras.  El dado planar, las
    // reliquias y los rasgos van a la pastilla, que se ilumina si hay algo
    // que usar.  En horizontal y en un plegable abierto, como siempre.
    val estrecha = LocalPantallaEstrecha.current
    val visibles = if (!estrecha) mando.take(2)
        else mando.filter { it.comandante }.take(2).ifEmpty { mando.take(1) }
    val ocultas = mando.filterNot { c -> visibles.any { it === c } }
    // Lo que mide la carta del mando con su rotulo debajo ("MANDO"), y nunca
    // mas que una carta de la fila.
    val paso = kotlin.math.min(
        m.anchoBaldosa + max(4f, m.anchoBaldosa * 0.08f),
        (m.fila - 14f) * 5f / 7f + 8f,
    )
    Row(
        Modifier.padding(start = 4.dp).fillMaxHeight(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        visibles.forEach { c ->
            Box(Modifier.width((paso - 4f).dp).fillMaxHeight(), contentAlignment = Alignment.Center) {
                PiezaDeMando(c, superior, onTocar)
            }
        }
        if (ocultas.isNotEmpty()) PastillaDeMando(ocultas, onVerTodo)
    }
}

/**
 * LA BANDA DE ABAJO: tu chapa (con tus montones dentro) y el aviso en una
 * linea, y los botones en la de debajo.  Alto fijo: aparezca lo que aparezca,
 * las filas de cartas no se mueven - y nada de esto queda encima de una carta.
 */
@Composable
internal fun BandaDeAbajoForge(
    mesa: TableSnapshot,
    yo: PlayerSnapshot?,
    onTocarJugador: (Int) -> Unit,
    onAbrirZona: (Int, String) -> Unit,
    onOk: () -> Unit,
    onCancelar: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier.fillMaxWidth().height(BANDA_DE_ABAJO_FORGE).background(Neo.Mesa.copy(alpha = .72f))) {
        // EL AVISO, CON LA LINEA ENTERA (decision 565, Discord: *"the whole area
        // below is fairly empty"*).  Tu chapa se encoge y baja junto a los
        // botones, al hueco que dejaban libre, y el aviso se queda el ancho.
        Box(
            Modifier.fillMaxWidth().height(ALTO_LINEA_MIA_FORGE).padding(horizontal = 6.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            AvisoDeMesa(mesa, compacto = true, lineasPeticion = 2)
        }
        Row(
            Modifier.fillMaxWidth().height(ALTO_BOTONES_FORGE).padding(horizontal = 6.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // ZURDOS (decision 562, Discord: *"I'm used to holding my phone with my
            // left hand"*): los mismos botones, al otro lado.  En esta banda no
            // tapan nada en ninguno de los dos.  La chapa, al lado contrario.
            val zurdos = Ajustes.leerBool(Ajustes.MESA_ZURDOS, false)
            // Y OK delante de Cancelar, si se pide (decision 581).
            val okPrimero = Ajustes.leerBool(Ajustes.MESA_BOTONES_CAMBIADOS, false)
            val chapa: @Composable () -> Unit = {
                yo?.let { j ->
                    ChapaDeJugador(
                        j, mesa.esDeTurno(j.id), mesa.puedeElegirse(j.id),
                        onTocarJugador, onAbrirZona,
                        anchoFijo = 72.dp,
                        montonesAlTocar = true,
                    )
                }
            }
            if (zurdos) AccionesContextuales(mesa, onOk, onCancelar, enFila = true, okPrimero = okPrimero) else chapa()
            Spacer(Modifier.weight(1f))
            if (zurdos) chapa() else AccionesContextuales(mesa, onOk, onCancelar, enFila = true, okPrimero = okPrimero)
        }
    }
}
