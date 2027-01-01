package forge.neo.android.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import forge.neo.NeoText
import forge.neo.android.engine.DeckLoader
import forge.neo.android.engine.HordaBridge
import forge.neo.android.engine.MatchHub
import forge.neo.horde.HordeBattle
import forge.neo.horde.MyHordes
import forge.neo.match.NeoFormat

/**
 * LA HORDA (decision 819): elegir una, con que mazo, y jugarla.
 *
 * Los textos son los del jar (`horde.*`), en los once idiomas: el PC y Android
 * cuentan las mismas reglas con las mismas palabras.  El mazo se elige en una
 * lista propia y no en la de Commander (`DeckPickerScreen`): aquella lanza la
 * partida normal y lleva sus rivales.
 */
@Composable
fun HordaFlow(onSalir: () -> Unit, onAviso: (String) -> Unit) {
    val volviendo = vuelveASuPartida("horda")
    var pantalla by recuerdaViva("horda.pantalla") { mutableStateOf(PantallaHorda.ELEGIR) }
    var hordas by recuerdaViva("horda.hordas") { mutableStateOf<List<HordaBridge.Retrato>>(emptyList()) }
    var horda by recuerdaViva("horda.horda") { mutableStateOf(HordaBridge.leer("id", "zombies")) }
    var nivel by recuerdaViva("horda.nivel") {
        mutableStateOf(guardado(HordeBattle.Level.values(), HordaBridge.leer("level", ""), HordeBattle.Level.NORMAL))
    }
    var tamanyo by recuerdaViva("horda.tamanyo") {
        mutableStateOf(guardado(HordeBattle.Size.values(), HordaBridge.leer("size", ""), HordeBattle.Size.SHORT))
    }
    var vidas by recuerdaViva("horda.vidas") {
        mutableStateOf(guardado(HordeBattle.Life.values(), HordaBridge.leer("life", ""), HordeBattle.Life.FORTY))
    }
    var formato by recuerdaViva("horda.formato") {
        mutableStateOf(
            HordaBridge.formatos.firstOrNull { it.name == HordaBridge.leer("format", "") } ?: NeoFormat.COMMANDER,
        )
    }
    var mazos by recuerdaViva("horda.mazos") { mutableStateOf<List<DeckLoader.DeckBrief>?>(null) }
    var mazo by recuerdaViva("horda.mazo") { mutableStateOf<DeckLoader.DeckBrief?>(null) }
    // Los aliados IA (decision 837): cuantos, y el mazo de cada uno (null = al azar).
    var aliados by recuerdaViva("horda.aliados") {
        mutableStateOf(HordaBridge.leer("allies", "0").toIntOrNull()?.coerceIn(0, HordeBattle.MAX_ALLIES) ?: 0)
    }
    var mazosAliados by recuerdaViva("horda.mazosAliados") {
        mutableStateOf<List<DeckLoader.DeckBrief?>>(List(HordeBattle.MAX_ALLIES) { null })
    }
    /** Para quien se elige mazo en la lista: -1 tu, 0.. el aliado. */
    var eligiendo by recuerdaViva("horda.eligiendo") { mutableStateOf(-1) }
    /** La horda que se esta haciendo o cambiando (decision 926). */
    var borrador by recuerdaViva("horda.borrador") { mutableStateOf<BorradorDeHorda?>(null) }
    fun elegir(id: String) {
        horda = id
        HordaBridge.guardar("id", id)
    }
    var reiniciando by recuerdaViva("horda.reiniciando") { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        HordaBridge.hordas {
            hordas = it
            if (it.none { h -> h.id == horda }) horda = it.firstOrNull()?.id ?: horda
        }
    }
    // Un mazo de un formato no vale en otro: el que se uso la ultima vez en este.
    // Solo la primera vez y al volver a una partida (decision 820): ya estan.
    val yaEstan = remember { booleanArrayOf(volviendo) }
    LaunchedEffect(formato) {
        if (yaEstan[0]) {
            yaEstan[0] = false
            return@LaunchedEffect
        }
        val f = formato
        mazos = null
        mazo = null
        mazosAliados = List(HordeBattle.MAX_ALLIES) { null }
        DeckLoader.cargarMazos(f) { lista ->
            if (formato == f) {
                mazos = lista
                val ultimo = HordaBridge.leer("deck." + f.name, "")
                mazo = lista.firstOrNull { ultimo.isNotEmpty() && it.nombreMazo == ultimo }
                mazosAliados = List(HordeBattle.MAX_ALLIES) { n ->
                    val suyo = HordaBridge.leer("ally.${n + 1}.${f.name}", "")
                    lista.firstOrNull { suyo.isNotEmpty() && it.nombreMazo == suyo }
                }
            }
        }
    }

    fun jugar() {
        val m = mazo ?: return
        pantalla = PantallaHorda.MESA
        HordaBridge.jugar(
            horda, nivel, tamanyo, vidas, formato, m.clave, (0 until aliados).map { mazosAliados[it]?.clave },
            onListo = { fallo ->
                if (fallo != null) {
                    onAviso(fallo)
                    pantalla = PantallaHorda.ELEGIR
                }
            },
            onFin = {
                if (reiniciando) {
                    reiniciando = false
                    jugar()
                } else {
                    pantalla = PantallaHorda.ELEGIR
                }
            },
        )
    }

    BackHandler(enabled = Zoom.carta == null) {
        when (pantalla) {
            PantallaHorda.ELEGIR -> onSalir()
            PantallaHorda.MAZOS, PantallaHorda.MAS -> pantalla = PantallaHorda.ELEGIR
            PantallaHorda.MAZO_DE_MIA -> pantalla = PantallaHorda.MIA
            // La pantalla pregunta antes de tirar lo escrito.
            PantallaHorda.MIA -> borrador?.salir?.invoke()
            // De la mesa no se sale de un manotazo: se sale por su boton, que concede.
            PantallaHorda.MESA -> Unit
        }
    }

    Box(Modifier.fillMaxSize().background(Neo.Mesa)) {
        when (pantalla) {
            PantallaHorda.ELEGIR -> Column(Modifier.fillMaxSize()) {
                CabeceraDeModo(
                    titulo = NeoText.get("horde.title"),
                    subtitulo = NeoText.get("horde.subtitle"),
                    onVolver = onSalir,
                ) {
                    BotonGrande(NeoText.get("horde.start"), habilitado = mazo != null, onPulsar = { jugar() })
                }
                Column(
                    Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())
                        .padding(horizontal = 20.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    val fijas = hordas.filter { it.fija }
                    val caras = fijas.mapNotNull { it.carta }
                    // Una de «Mas hordas» se ensenya la primera: al final de una fila
                    // que se desliza, no se veria cual has elegido.
                    val otra = hordas.firstOrNull { it.id == horda && !it.fija }
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (otra != null) {
                            item(key = "otra") {
                                CasillaDeHorda(otra, true, Modifier.width(118.dp)) { pantalla = PantallaHorda.MAS }
                            }
                        }
                        itemsIndexed(fijas, key = { _, h -> h.id }) { _, h ->
                            CasillaDeHorda(h, h.id == horda, Modifier.width(118.dp), caras) {
                                horda = h.id
                                HordaBridge.guardar("id", h.id)
                            }
                        }
                    }
                    if (hordas.any { !it.fija }) {
                        BotonPlano(NeoText.get("horde.more")) { pantalla = PantallaHorda.MAS }
                    }
                    Apartado("horde.deck") {
                        BotonGrande(
                            mazo?.nombre ?: NeoText.get("horde.pickDeck"),
                            habilitado = mazos != null,
                            color = if (mazo == null) Neo.Acento else Neo.TextoSuave,
                            onPulsar = {
                                eligiendo = -1
                                pantalla = PantallaHorda.MAZOS
                            },
                        )
                        Spacer(Modifier.height(8.dp))
                        Opciones(
                            HordaBridge.formatos.map { it.label }, HordaBridge.formatos.indexOf(formato),
                        ) {
                            formato = HordaBridge.formatos[it]
                            HordaBridge.guardar("format", formato.name)
                        }
                    }
                    // Una fila por aliado: quien es y con que mazo juega (como en PC).
                    Apartado("horde.allies") {
                        Opciones(
                            listOf(NeoText.get("horde.allies.none")) + (1..HordeBattle.MAX_ALLIES).map { it.toString() },
                            aliados,
                        ) {
                            aliados = it
                            HordaBridge.guardar("allies", it.toString())
                        }
                        for (n in 0 until aliados) {
                            Spacer(Modifier.height(6.dp))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    NeoText.get("horde.ally.n", n + 1),
                                    color = Neo.Valido,
                                    fontWeight = FontWeight.Bold,
                                    style = MaterialTheme.typography.bodyMedium,
                                    modifier = Modifier.width(96.dp),
                                )
                                BotonGrande(
                                    mazosAliados[n]?.nombre ?: NeoText.get("horde.ally.random"),
                                    habilitado = mazos != null,
                                    color = if (mazosAliados[n] == null) Neo.TextoSuave else Neo.Acento,
                                    onPulsar = {
                                        eligiendo = n
                                        pantalla = PantallaHorda.MAZOS
                                    },
                                )
                            }
                        }
                    }
                    Apartado("horde.level") {
                        Opciones(HordeBattle.Level.values().map { NeoText.get("horde.level." + it.name, it.setupTurns) }, nivel.ordinal) {
                            nivel = HordeBattle.Level.values()[it]
                            HordaBridge.guardar("level", nivel.name)
                        }
                    }
                    Apartado("horde.size") {
                        Opciones(
                            // Las cartas de verdad: crecen con los aliados.
                            HordeBattle.Size.values().map { NeoText.get("horde.size." + it.name, HordeBattle.cards(it, aliados + 1)) },
                            tamanyo.ordinal,
                        ) {
                            tamanyo = HordeBattle.Size.values()[it]
                            HordaBridge.guardar("size", tamanyo.name)
                        }
                    }
                    Apartado("horde.life") {
                        Opciones(
                            HordeBattle.Life.values().map { NeoText.get("horde.life." + it.name, it.points) }, vidas.ordinal,
                        ) {
                            vidas = HordeBattle.Life.values()[it]
                            HordaBridge.guardar("life", vidas.name)
                        }
                    }
                    // Los mismos cuatro textos que en PC (decision 821).
                    listOf(
                        NeoText.get("horde.rules", nivel.setupTurns, vidas.points),
                        NeoText.get(
                            "horde.rules.level", HordeBattle.Level.EASY.setupTurns,
                            HordeBattle.Level.NORMAL.setupTurns, HordeBattle.Level.HARD.setupTurns,
                        ),
                        NeoText.get("horde.rules.size"),
                        NeoText.get("horde.rules.allies"),
                        NeoText.get("horde.rules.card"),
                    ).forEach { texto ->
                        Panel {
                            Text(texto, color = Neo.Texto, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }

            PantallaHorda.MAS -> MasHordas(
                hordas = hordas,
                elegida = horda,
                onElegir = {
                    horda = it
                    HordaBridge.guardar("id", it)
                    pantalla = PantallaHorda.ELEGIR
                },
                onVolver = { pantalla = PantallaHorda.ELEGIR },
                onEditar = { id ->
                    borrador = BorradorDeHorda(id?.let { HordaBridge.mia(it) })
                    pantalla = PantallaHorda.MIA
                },
            )

            PantallaHorda.MIA -> borrador?.let { b ->
                MiHordaScreen(
                    b,
                    onVolver = { pantalla = PantallaHorda.MAS },
                    onElegirMazo = { pantalla = PantallaHorda.MAZO_DE_MIA },
                    onGuardada = { id ->
                        elegir(id)
                        // Con la lista ya leida: si la nueva entra despues, la fila se queda
                        // donde estaba y la que acabas de hacer no se ve.
                        HordaBridge.hordas {
                            hordas = it
                            pantalla = PantallaHorda.ELEGIR
                        }
                    },
                    onBorrada = { id ->
                        if (horda == id) elegir("zombies")
                        HordaBridge.hordas { hordas = it }
                        pantalla = PantallaHorda.MAS
                    },
                    onAviso = onAviso,
                )
            }

            PantallaHorda.MAZO_DE_MIA -> ListaDeMazos(
                mazos = mazos.orEmpty(),
                titulo = NeoText.get("horde.my.fromDeck"),
                elegido = null,
                onElegir = { m ->
                    borrador?.let { b ->
                        if (b.nombre.isBlank()) b.nombre = MyHordes.nameFrom(m.nombreMazo)
                        HordaBridge.listaDeMazo(m.clave) { b.texto = it }
                    }
                    pantalla = PantallaHorda.MIA
                },
                onAlAzar = null,
                onVolver = { pantalla = PantallaHorda.MIA },
            )

            PantallaHorda.MAZOS -> {
                val aliado = eligiendo
                fun ponAliado(m: DeckLoader.DeckBrief?) {
                    mazosAliados = mazosAliados.toMutableList().also { it[aliado] = m }
                    HordaBridge.guardar("ally.${aliado + 1}.${formato.name}", m?.nombreMazo.orEmpty())
                    pantalla = PantallaHorda.ELEGIR
                }
                ListaDeMazos(
                    mazos = mazos.orEmpty(),
                    titulo = if (aliado < 0) NeoText.get("horde.pickDeck") else NeoText.get("horde.ally.pick", aliado + 1),
                    elegido = if (aliado < 0) mazo?.clave else mazosAliados[aliado]?.clave,
                    onElegir = {
                        if (aliado < 0) {
                            mazo = it
                            HordaBridge.guardar("deck." + formato.name, it.nombreMazo)
                            pantalla = PantallaHorda.ELEGIR
                        } else {
                            ponAliado(it)
                        }
                    },
                    // Un aliado puede volver a "al azar"; tu mazo no.
                    onAlAzar = if (aliado < 0) null else ({ ponAliado(null) }),
                    onVolver = { pantalla = PantallaHorda.ELEGIR },
                )
            }

            PantallaHorda.MESA -> TableScreen(
                mesa = MatchHub.mesa,
                arrancando = MatchHub.arrancando,
                onSalir = { MatchHub.abandonar() },
                onTocarCarta = { MatchHub.tocarCarta(it) },
                onTocarJugador = { MatchHub.tocarJugador(it) },
                onOk = { MatchHub.pulsarOk() },
                onCancelar = { MatchHub.pulsarCancelar() },
                onAbrirZona = { j, z -> MatchHub.abrirZona(j, z) },
                onCerrarZona = { MatchHub.cerrarZona() },
                onCerrarZonaDelMotor = { MatchHub.cerrarZonaDelMotor() },
                onVerZonaDelMotor = { MatchHub.verZonaDelMotor(it) },
                onFijarParadas = { mias, rival -> MatchHub.fijarParadas(mias, rival) },
                onRecordarPila = { llave, que -> MatchHub.recordarDePila(llave, que) },
                onVerRival = { MatchHub.verRival(it) },
                onAlternarParada = { MatchHub.alternarParada(it) },
                onAlternarRegistro = { MatchHub.alternarRegistro() },
                reiniciarEsPartida = true,
                onReiniciar = {
                    if (!reiniciando) {
                        reiniciando = true
                        MatchHub.reiniciando = true
                        MatchHub.abandonar()
                    }
                },
            )
        }
    }
}

private enum class PantallaHorda { ELEGIR, MAS, MIA, MAZO_DE_MIA, MAZOS, MESA }

/** Una horda para tocarla: su carta y su nombre (y quien la hizo). */
@Composable
private fun CasillaDeHorda(
    h: HordaBridge.Retrato,
    elegida: Boolean,
    modifier: Modifier = Modifier,
    /** Para pasar de una a otra en la ampliacion. */
    caras: List<CardBrief> = emptyList(),
    onTocar: () -> Unit,
) {
    Column(modifier) {
        h.carta?.let { c ->
            CartaTocable(
                carta = c, resaltada = elegida, colorResalte = Neo.Acento,
                serie = caras.takeIf { it.isNotEmpty() }, enSerie = caras.indexOf(c).coerceAtLeast(0),
                onTocar = onTocar,
            )
        }
        Text(
            h.nombre,
            color = if (elegida) Neo.Acento else Neo.Texto,
            style = MaterialTheme.typography.labelMedium,
            textAlign = TextAlign.Center,
            maxLines = 2,
            modifier = Modifier.fillMaxWidth(),
        )
        h.autor?.let {
            Text(
                NeoText.get("horde.by", it),
                color = Neo.TextoSuave,
                style = MaterialTheme.typography.labelSmall,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

/**
 * «MAS HORDAS» (decision 906): las de un tipo de criatura, con la lista nueva en
 * cada partida, y las hechas por jugadores.  Son veintiseis: en la fila de la
 * pantalla no se encontrarian.  La usa tambien la sala en red.
 */
@Composable
internal fun MasHordas(
    hordas: List<HordaBridge.Retrato>,
    elegida: String,
    onElegir: (String) -> Unit,
    onVolver: () -> Unit,
    /** Hacer una (null) o cambiar una tuya.  En la sala en red, sin esto: ahi solo se eligen. */
    onEditar: ((String?) -> Unit)? = null,
) {
    val mias = hordas.filter { it.mia }
    val alAzar = hordas.filter { it.alAzar }
    val deJugadores = hordas.filter { it.autor != null }
    Column(Modifier.fillMaxSize().background(Neo.Mesa)) {
        CabeceraDeModo(titulo = NeoText.get("horde.more"), onVolver = onVolver)
        LazyVerticalGrid(
            columns = GridCells.Adaptive(104.dp),
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            fun grupo(titulo: String, nota: String?, lista: List<HordaBridge.Retrato>) {
                item(key = titulo, span = { GridItemSpan(maxLineSpan) }) {
                    Column {
                        Text(NeoText.get(titulo), color = Neo.TextoSuave, style = MaterialTheme.typography.labelSmall)
                        nota?.let { Text(NeoText.get(it), color = Neo.Texto, style = MaterialTheme.typography.bodySmall) }
                    }
                }
                items(lista, key = { it.id }) { h -> CasillaDeHorda(h, h.id == elegida) { onElegir(h.id) } }
            }
            if (mias.isNotEmpty() || onEditar != null) {
                item(key = "mias", span = { GridItemSpan(maxLineSpan) }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            NeoText.get("horde.my"), color = Neo.TextoSuave,
                            style = MaterialTheme.typography.labelSmall, modifier = Modifier.weight(1f),
                        )
                        onEditar?.let { BotonPlano("+ " + NeoText.get("horde.my.new")) { it(null) } }
                    }
                }
                items(mias, key = { it.id }) { h ->
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        CasillaDeHorda(h, h.id == elegida) { onElegir(h.id) }
                        onEditar?.let { BotonPlano(NeoText.get("horde.my.edit")) { it(h.id) } }
                    }
                }
            }
            grupo("horde.more.tribes", "horde.more.tribes.note", alAzar)
            grupo("horde.more.players", null, deJugadores)
        }
    }
}

private fun <T : Enum<T>> guardado(opciones: Array<T>, nombre: String, deFabrica: T): T =
    opciones.firstOrNull { it.name == nombre } ?: deFabrica

@Composable
private fun Apartado(clave: String, contenido: @Composable () -> Unit) {
    Column {
        Text(NeoText.get(clave), color = Neo.TextoSuave, style = MaterialTheme.typography.labelSmall)
        Spacer(Modifier.height(5.dp))
        contenido()
    }
}

/** Tus mazos primero y detras los de Forge, como los ordena `DeckLoader`; con su buscador. */
@Composable
private fun ListaDeMazos(
    mazos: List<DeckLoader.DeckBrief>,
    titulo: String,
    elegido: String?,
    onElegir: (DeckLoader.DeckBrief) -> Unit,
    onAlAzar: (() -> Unit)?,
    onVolver: () -> Unit,
) {
    var busqueda by remember { mutableStateOf("") }
    val visibles = remember(mazos, busqueda) {
        val q = busqueda.trim()
        if (q.isEmpty()) mazos else mazos.filter {
            it.nombre.contains(q, ignoreCase = true) || it.comandante?.nombre.orEmpty().contains(q, ignoreCase = true)
        }
    }
    Column(Modifier.fillMaxSize()) {
        CabeceraDeModo(titulo = titulo, onVolver = onVolver) {
            onAlAzar?.let { BotonGrande(NeoText.get("horde.ally.random"), onPulsar = it) }
            CampoDeTexto(busqueda, Modifier.width(220.dp), marcador = tr("Buscar mazo o comandante")) { busqueda = it }
        }
        LazyVerticalGrid(
            columns = GridCells.Adaptive(118.dp),
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            items(visibles, key = { it.clave }) { m ->
                Column {
                    m.comandante?.let { c ->
                        CartaTocable(carta = c, resaltada = m.clave == elegido, colorResalte = Neo.Acento) { onElegir(m) }
                    }
                    BotonPlano(m.nombre, onPulsar = { onElegir(m) })
                }
            }
        }
    }
}
