package forge.neo.android.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateListOf
import forge.neo.android.engine.MatchHub
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * UNA PILA DE LA MESA, ABIERTA.  Decision 122.
 *
 * Diez fichas de zombi son una baldosa con un `x10` (decision 73), y eso es lo
 * que tiene que ser mientras no te importa cual es cual.  Cuando si te importa
 * - cual de ellas esta enferma, que ficha sacrificar, cual lleva el contador -
 * habia que ampliar una a una sin saber cual estabas ampliando.  En Arena un
 * toque abre la pila en abanico; aqui tambien.
 *
 * ⚠️ **Se abre tocando el "xN", no la baldosa.**  Tocar la baldosa ya hace
 * algo - girar una tierra para pagar, elegir una ficha - y convertir ese toque
 * en "abrir" haria que pagar con tus diez Pantanos costara dos toques por
 * tierra.  El resto de la baldosa sigue haciendo exactamente lo mismo.
 *
 * ⚠️ **Declarando atacantes, el "xN" no abre nada: ataca con todas** (decision
 * 408, como Arena y el escritorio).  Pedido en Discord el 17-10-2026: *"clicking
 * the upper right corner number (x5) has all copies of that creature attack
 * with one click"*.  Solo con criaturas TUYAS; la pila de un rival, o de
 * tierras, se sigue abriendo.  Ver [PanelDeAbanico].
 *
 * ⚠️ **Eligiendo cartas, ofrece CUANTAS** (decision 464, Discord 22-10-2026:
 * *"have a selection like X spells"*).  La pila ya no se deshace al elegir (ver
 * `claveDePila`), y viene partida: o todas elegibles y libres, o todas ya
 * elegidas.  Sobre libres sale arriba "Elegir N" con su barra, sin pasar de lo
 * que aun deja el motor (`maximoElegir` menos lo elegido); sobre elegidas,
 * "Soltar todas".  Cada una es un toque de los de siempre, en orden, como al
 * atacar con la pila entera.  El escritorio: `NeoMatchUI.pickFromStack`.
 *
 * Guarda **ids, no cartas**: lo que se pinta se busca en la mesa de ESTE
 * momento.  Si eliges una ficha, su clave de pila cambia y la pila se parte en
 * la mesa (decision 117); aqui dentro no pasa nada raro, porque la carta sigue
 * siendo la misma y se pinta como esta ahora - con su marca de elegida.
 */
internal object AbanicoDePila {
    var ids by mutableStateOf<List<Int>>(emptyList())
        private set

    /** El reparto del ataque esta apartado para mirar la mesa (decision 836). */
    var mirandoReparto by mutableStateOf(false)

    /**
     * LO QUE LLEVA ENCIMA una criatura (decision 866): el id de la anfitriona, o
     * -1 si lo abierto es una pila.  Se abre tocando su "+N".
     */
    var anfitriona by mutableIntStateOf(-1)
        private set

    fun abrirEncima(c: CardOnTable) {
        if (c.enganchadas.isEmpty()) return
        ids = c.enganchadas.map { it.id }
        anfitriona = c.id
        mirandoReparto = false
    }

    fun abrir(nuevos: List<Int>) {
        if (nuevos.size > 1) {
            ids = nuevos
            anfitriona = -1
            mirandoReparto = false
        }
    }

    fun cerrar() {
        ids = emptyList()
        anfitriona = -1
        mirandoReparto = false
    }
}

/**
 * El "+N" de lo que lleva encima y no cabe asomando (decision 866).  La pastilla
 * mide lo de siempre; lo que crece es donde se toca, que 9 sp no los acierta
 * ningun dedo.
 */
@Composable
internal fun MasEncima(c: CardOnTable, faltan: Int, esquina: Alignment, modifier: Modifier = Modifier) {
    Box(
        modifier.size(TOQUE_MAS_ENCIMA).clickable(
            interactionSource = remember { MutableInteractionSource() }, indication = null,
        ) { AbanicoDePila.abrirEncima(c) },
        contentAlignment = esquina,
    ) {
        Box(
            Modifier.padding(2.dp)
                .clip(RoundedCornerShape(4.dp)).background(Neo.Mesa.copy(alpha = .9f))
                .padding(horizontal = 3.dp),
        ) {
            Text(
                "+" + faltan,
                color = Neo.Aviso, maxLines = 1, softWrap = false,
                style = TextStyle(fontSize = 9.sp, fontWeight = FontWeight.Bold),
            )
        }
    }
}

private val TOQUE_MAS_ENCIMA = 32.dp

/** Cuantas de lo que lleva encima asoman en la mesa; el resto es el "+N".  Ver [HuecoDeCarta]. */
internal const val ASOMAN = 3

/**
 * El "xN" tocable.  Un poco de relleno alrededor porque el numero solo mide lo
 * que mide una letra, y un dedo no.
 */
internal fun Modifier.abrePila(ids: List<Int>): Modifier =
    if (ids.size <= 1) this
    else this
        .clip(RoundedCornerShape(4.dp))
        .clickable { AbanicoDePila.abrir(ids) }
        .padding(horizontal = 3.dp)

/**
 * El panel: todas las cartas de la pila, una al lado de otra, a un tamanyo que
 * se lee.  Tocar una actua sobre ESA carta; la pulsacion larga la amplia, igual
 * que en la mesa.  Se cierra tocando fuera, con Atras, o solo cuando la pila ya
 * no existe (se han muerto todas, o la partida ha acabado).
 */
@Composable
internal fun PanelDeAbanico(
    mesa: TableSnapshot,
    todosALaVista: Boolean,
    onTocarCarta: (Int) -> Unit,
) {
    val ids = AbanicoDePila.ids
    if (ids.isEmpty()) return
    val porId = remember(mesa) {
        val m = HashMap<Int, CardOnTable>()
        mesa.jugadores.forEach { j -> j.campo.forEach { m[it.id] = it } }
        m
    }
    // Lo que lleva encima se mira en su anfitriona de AHORA: si un equipo se va
    // a otra criatura, se va tambien de aqui.
    val lleva = if (AbanicoDePila.anfitriona >= 0) porId[AbanicoDePila.anfitriona] else null
    val encima = AbanicoDePila.anfitriona >= 0
    // Los que no asoman en la mesa, los primeros: son los que se buscan aqui, y
    // en vertical los ultimos quedaban fuera, a la derecha.
    val cartas = if (encima) lleva?.enganchadas.orEmpty().let { it.drop(ASOMAN) + it.take(ASOMAN) }
    else ids.mapNotNull { porId[it] }
    LaunchedEffect(cartas.isEmpty()) { if (cartas.isEmpty()) AbanicoDePila.cerrar() }
    if (cartas.isEmpty()) return

    // DECLARANDO ATACANTES, ATACAN TODAS (decision 408).  Es lo mismo que
    // tocarlas una a una, por el mismo camino ([MatchHub.tocarCarta]), y el
    // motor decide como siempre cual puede atacar.  La pila no lleva nada que
    // ya ataque (ver `claveDePila`), asi que ningun toque quita a otra.
    if (!encima && mesa.declarandoAtacantes && cartas.all { it.esCriatura } &&
        cartas.all { c -> mesa.jugadores.any { j -> j.esLocal && j.campo.any { it.id == c.id } } }
    ) {
        // CINCO O MAS Y VARIOS RIVALES: cuantas contra cada uno (decision 833).
        // Con menos, o con un solo rival, como siempre: todas de un toque.
        val libresParaAtacar = cartas.filterNot { it.atacando }
        val rivales = remember(ids) { MatchHub.rivalesAtacables() }
        if (libresParaAtacar.size >= REPARTIR_DESDE && rivales.size > 1) {
            PanelDeReparto(libresParaAtacar, rivales, mesa, todosALaVista)
            return
        }
        LaunchedEffect(ids) {
            AbanicoDePila.cerrar()
            cartas.filterNot { it.atacando }.forEach { onTocarCarta(it.id) }
        }
        return
    }
    // Fuera del reparto no se esta mirando nada: que no se quede la mesa sorda.
    if (AbanicoDePila.mirandoReparto) SideEffect { AbanicoDePila.mirandoReparto = false }
    androidx.activity.compose.BackHandler { AbanicoDePila.cerrar() }

    // ELIGIENDO: cuantas de esta pila (decision 464).
    val libres = if (encima) emptyList() else cartas.filter { it.seleccionable && !it.elegida }
    val yaElegidas = if (encima) emptyList() else cartas.filter { it.seleccionable && it.elegida }
    val hueco = if (mesa.maximoElegir > 0) (mesa.maximoElegir - mesa.elegidas).coerceAtLeast(0) else libres.size
    val tope = minOf(libres.size, hueco)
    var cuantas by remember(ids, tope) { mutableIntStateOf(tope) }

    Box(
        Modifier
            .fillMaxSize()
            .background(Color(0xB3070B10))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
            ) { AbanicoDePila.cerrar() },
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier
                .widthIn(max = 900.dp)
                .padding(16.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(Neo.Panel)
                .border(1.dp, Neo.Borde, RoundedCornerShape(12.dp))
                // El panel se come el toque: tocar ENTRE dos cartas no cierra.
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                ) {}
                .padding(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                lleva?.carta?.nombre ?: (cartas.first().carta.nombre + "  x" + cartas.size),
                color = Neo.Texto,
                style = TextStyle(fontSize = 15.sp, fontWeight = FontWeight.Bold),
            )
            Text(
                tr("Toca una para usar esa en concreto. Pulsaci\u00f3n larga para ampliarla."),
                color = Neo.TextoSuave,
                style = TextStyle(fontSize = 11.sp),
            )
            if (tope >= 2) {
                Spacer(Modifier.height(10.dp))
                Text(
                    tr("Puedes elegir hasta {0} de esta pila.", tope),
                    color = Neo.Texto,
                    style = TextStyle(fontSize = 12.sp),
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    BotonPlano("\u2212", habilitado = cuantas > 1) { cuantas-- }
                    Slider(
                        value = cuantas.toFloat(),
                        onValueChange = { cuantas = it.toInt().coerceIn(1, tope) },
                        valueRange = 1f..tope.toFloat(),
                        steps = (tope - 2).coerceIn(0, 200),
                        colors = SliderDefaults.colors(thumbColor = Neo.Acento, activeTrackColor = Neo.Acento),
                        modifier = Modifier.width(220.dp).padding(horizontal = 8.dp),
                    )
                    BotonPlano("+", habilitado = cuantas < tope) { cuantas++ }
                    Spacer(Modifier.width(12.dp))
                    BotonPlano(tr("Elegir {0}", cuantas), resaltado = true) {
                        val elegir = libres.take(cuantas)
                        AbanicoDePila.cerrar()
                        elegir.forEach { onTocarCarta(it.id) }
                    }
                }
            } else if (yaElegidas.size >= 2 && libres.isEmpty()) {
                Spacer(Modifier.height(10.dp))
                BotonPlano(tr("Soltar todas")) {
                    AbanicoDePila.cerrar()
                    yaElegidas.forEach { onTocarCarta(it.id) }
                }
            }
            Spacer(Modifier.height(10.dp))
            // LazyRow: una pila de cuarenta fichas (Avenger of Zendikar) no cabe,
            // y aqui - al reves que en la mesa - desplazarse es lo que se espera.
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(cartas, key = { it.id }) { c ->
                    CardMini(
                        c,
                        haciaArriba = false,
                        arrastrable = false,
                        onTocar = {
                            // Usar un equipo pide enseguida a quien ponerselo, y
                            // eso se toca en la mesa: el panel se quita.
                            if (encima && !(c.seleccionable && mesa.maximoElegir > 1)) AbanicoDePila.cerrar()
                            onTocarCarta(c.id)
                        },
                        onSoltar = {},
                        soloArte = mesa.soloArte,
                        anotarPosicion = !encima,
                        modifier = Modifier
                            .width(112.dp)
                            .aspectRatio(proporcionDeBaldosa(mesa.soloArte)),
                    )
                }
            }
        }
    }
}

/** Desde cuantas fichas libres de una pila se ofrece repartir el ataque (decision 833). */
private const val REPARTIR_DESDE = 5

/**
 * REPARTIR EL ATAQUE DE UNA PILA ENTRE RIVALES (decision 833, Discord
 * 20-12-2026: *"I have 50 2/2 zombies.  I would like to attack opponent 1 with
 * 20 zombies and opponent 2 with 30"*).  Una fila por rival con cuantas van
 * contra el; entre todas nunca pasan de la pila.  Sale con todas contra el
 * rival que estas viendo, asi que atacar con la pila entera sigue siendo un
 * toque mas.  Lo manda [MatchHub.repartirAtaque], rival a rival.  El
 * escritorio: `TableScreen.askAttackSplit`.
 */
@Composable
private fun PanelDeReparto(
    libres: List<CardOnTable>,
    rivales: List<Pair<Int, String>>,
    mesa: TableSnapshot,
    todosALaVista: Boolean,
) {
    val total = libres.size
    // El rival a la vista, leido en cada pasada: el ojo de una fila cambia de
    // pestanya, y la pestanya elige tambien al defensor (verRival).  Asi el
    // defensor al que se vuelve al atacar es el que estas viendo.
    val inicial = rivales.indexOfFirst { it.first == mesa.rivalVisto }.coerceAtLeast(0)
    val cuentas = remember(libres.map { it.id }, rivales) {
        mutableStateListOf<Int>().apply { rivales.indices.forEach { add(if (it == inicial) total else 0) } }
    }
    val suma = cuentas.sum()
    fun poner(i: Int, n: Int) {
        val otras = suma - cuentas[i]
        cuentas[i] = n.coerceIn(0, total - otras)
    }
    // MIRANDO LA MESA (decision 836, Ana 20-12-2026: *"que sea accesible el
    // ver las mesas de los rivales a los que vas a atacar. No que se vean
    // siempre, sino que se puedan consultar"*).  El panel sigue compuesto -con
    // las cuentas- pero no se pinta: solo la pastilla para volver, y el dedo
    // llega a la mesa.  Los toques que juegan los para `MatchHub.gestoPermitido`.
    if (AbanicoDePila.mirandoReparto) {
        androidx.activity.compose.BackHandler { AbanicoDePila.mirandoReparto = false }
        Box(Modifier.fillMaxSize()) {
            PastillaDeMirar(
                tr("Volver a la pregunta"), activa = true,
                Modifier.align(Alignment.TopCenter).padding(top = FRANJA_SUPERIOR + 8.dp),
            ) { AbanicoDePila.mirandoReparto = false }
        }
        return
    }
    androidx.activity.compose.BackHandler { AbanicoDePila.cerrar() }
    Box(
        Modifier
            .fillMaxSize()
            .background(Color(0xB3070B10))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
            ) { AbanicoDePila.cerrar() },
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier
                .widthIn(max = 560.dp)
                .padding(16.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(Neo.Panel)
                .border(1.dp, Neo.Borde, RoundedCornerShape(12.dp))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                ) {}
                .verticalScroll(rememberScrollState())
                .padding(12.dp),
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    tr("Repartir el ataque"),
                    color = Neo.Texto,
                    style = TextStyle(fontSize = 15.sp, fontWeight = FontWeight.Bold),
                    modifier = Modifier.weight(1f),
                )
                PastillaDeMirar(tr("Ver la mesa"), activa = false, Modifier) {
                    AbanicoDePila.mirandoReparto = true
                }
            }
            Text(
                tr("{0}: pueden atacar {1}. Elige cuántas van contra cada rival.",
                    libres.first().carta.nombre, total),
                color = Neo.TextoSuave,
                style = TextStyle(fontSize = 12.sp),
            )
            rivales.forEachIndexed { i, (id, nombre) ->
                Spacer(Modifier.height(10.dp))
                val suyo = mesa.jugadores.firstOrNull { it.id == id }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(nombre, color = Neo.Texto, style = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.Bold))
                        if (suyo != null) {
                            // Su vida y lo que tiene para bloquear, que para casi
                            // todos basta.  Solo se lee la mesa: quien puede
                            // bloquear a quien lo dicen las reglas, no esto.
                            Text(
                                tr("{0} vidas · Criaturas sin girar: {1}", suyo.vida, suyo.criaturasSinGirar),
                                color = Neo.TextoSuave,
                                style = TextStyle(fontSize = 11.sp),
                            )
                        }
                    }
                    // Con pestanyas, el ojo pone SU mesa (y le elige de defensor,
                    // como la pestanya).  Con todas a la vista sobra.
                    if (!todosALaVista) {
                        BotonPlano("\uD83D\uDC41") {
                            MatchHub.verRival(id)
                            AbanicoDePila.mirandoReparto = true
                        }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    BotonPlano("\u2212", habilitado = cuentas[i] > 0) { poner(i, cuentas[i] - 1) }
                    Slider(
                        value = cuentas[i].toFloat(),
                        onValueChange = { poner(i, it.toInt()) },
                        valueRange = 0f..total.toFloat(),
                        steps = (total - 1).coerceIn(0, 200),
                        colors = SliderDefaults.colors(thumbColor = Neo.Acento, activeTrackColor = Neo.Acento),
                        modifier = Modifier.weight(1f).padding(horizontal = 6.dp),
                    )
                    BotonPlano("+", habilitado = suma < total) { poner(i, cuentas[i] + 1) }
                    Text(
                        cuentas[i].toString(),
                        color = Neo.Texto,
                        style = TextStyle(fontSize = 15.sp, fontWeight = FontWeight.Bold),
                        modifier = Modifier.widthIn(min = 36.dp).padding(horizontal = 6.dp),
                    )
                    BotonPlano(tr("Las que quedan"), habilitado = suma < total) { poner(i, total) }
                }
            }
            Spacer(Modifier.height(12.dp))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (suma < total) tr("{0} se quedan atrás", total - suma) else "",
                    color = Neo.TextoSuave,
                    style = TextStyle(fontSize = 12.sp),
                    modifier = Modifier.weight(1f),
                )
                BotonPlano(tr("Cancelar")) { AbanicoDePila.cerrar() }
                Spacer(Modifier.width(8.dp))
                BotonPlano(tr("Atacar con {0}", suma), resaltado = true, habilitado = suma > 0) {
                    var desde = 0
                    val reparto = rivales.mapIndexed { i, (id, _) ->
                        val suyas = libres.subList(desde, desde + cuentas[i]).map { it.id }
                        desde += cuentas[i]
                        id to suyas
                    }
                    AbanicoDePila.cerrar()
                    MatchHub.repartirAtaque(reparto, rivales[inicial].first)
                }
            }
        }
    }
}
