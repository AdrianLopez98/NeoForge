package forge.neo.android.engine

import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import forge.gamemodes.planarconquest.ConquestAether
import forge.gamemodes.planarconquest.ConquestData
import forge.gamemodes.planarconquest.ConquestEvent.ChaosWheelOutcome
import forge.gamemodes.planarconquest.ConquestReward
import forge.gamemodes.planarconquest.ConquestRewardStep
import forge.item.PaperCard
import forge.neo.NeoText
import forge.neo.android.ui.CardBrief
import forge.neo.android.ui.miles
import forge.neo.card.CardText
import forge.neo.conquest.ConquestDeckContext
import forge.neo.conquest.ConquestFight
import forge.neo.conquest.ConquestMapView
import forge.neo.conquest.ConquestSession
import java.util.Locale
import java.util.concurrent.Executors

/**
 * PLANAR CONQUEST EN ANDROID (decision 870): el modo de Forge, con la logica del
 * jar (`forge.neo.conquest`, la misma que el escritorio) y pantallas de Compose.
 *
 * ## Los hilos
 *
 * TODO `ConquestSession` va en `conquest-run`, y nada mas que ahi: cargar un plano
 * lee su pozo de cartas entero y no aguanta dos hilos.  Nunca en `forge-engine`:
 * una batalla se queda esperando a que acabe la partida, que se juega alli (ver
 * [ConquestMatch]).  Lo que llega a la interfaz ya esta retratado ([CardBrief]):
 * una pantalla no toca un objeto de Forge.
 *
 * [hacer] es para lo que cambia algo (uno cada vez, [ocupado] apaga los botones)
 * y [leer] para lo que solo mira, en fila y sin candado.
 */
object ConquestBridge {

    private const val TAG = "NeoConquest"

    enum class Pantalla { CARGANDO, LISTA, NUEVA, MAPA, MESA, MAZO, GRUPO, CARTAS, ETER, PLANOS }

    var pantalla by mutableStateOf(Pantalla.CARGANDO)
    var ocupado by mutableStateOf(false)

    /** Titulo y texto de un aviso con un solo boton, o null. */
    var aviso by mutableStateOf<Pair<String, String>?>(null)

    private val hilo = Executors.newSingleThreadExecutor { r ->
        Thread(r, "conquest-run").apply { isDaemon = true }
    }

    private val mesa = ConquestMatch(
        alPonerla = { pantalla = Pantalla.MESA },
        alQuitarla = { pantalla = Pantalla.MAPA },
    )

    // ------------------------------------------------------------------
    // Lo que se pinta
    // ------------------------------------------------------------------

    class Carta(val papel: PaperCard, val brief: CardBrief)

    class Guardada(val s: ConquestSession.Save, val fondo: String, val cara: String)

    class Plano(val p: ConquestSession.Plane, val fondo: String)

    /** El mapa con sus dibujos ya buscados. */
    class Mapa(
        val v: ConquestMapView,
        val fondos: List<String>,
        val caras: Map<ConquestMapView.Place, CardBrief>,
        val lider: CardBrief,
        val planeswalker: CardBrief,
    ) {
        val aqui: ConquestMapView.Cell get() = v.cell(v.at())
    }

    class Jefe(val l: ConquestSession.Leader, val brief: CardBrief)

    class Grupo(val jefes: List<Jefe>, val planeswalkers: List<Carta>, val elegido: PaperCard)

    class Mia(val papel: PaperCard, val brief: CardBrief, val nueva: Boolean, val tipos: Array<String>, val textos: Array<String>)

    class Coleccion(val exiliadas: Boolean, val cartas: List<Mia>, val fragmentos: Int, val emblemas: Int)

    class Planos(val todos: List<Plano>, val coste: Int, val fragmentos: Int, val emblemas: Int)

    class Eter(val plano: String, val emblemas: Int)

    class Estadisticas(val plano: String, val aqui: ConquestData.Stats, val todos: ConquestData.Stats)

    /** Empezar una: lo elegido hasta ahora. */
    class Nueva(val planos: List<Plano>, nombre: String, val primera: Boolean) {
        var paso by mutableIntStateOf(0)
        var plano by mutableStateOf<Plano?>(null)
        var comandantes by mutableStateOf<List<Carta>?>(null)
        var comandante by mutableStateOf<Carta?>(null)
        var planeswalkers by mutableStateOf<List<Carta>?>(null)
        var planeswalker by mutableStateOf<Carta?>(null)
        var nombre by mutableStateOf(nombre)
    }

    /** Los premios de una victoria, en el orden en que se ensenyan.  YA estan dados y guardados. */
    sealed class Premio {
        class Comandante(val carta: CardBrief) : Premio()
        class Rueda(val salida: ChaosWheelOutcome, val primera: Boolean, val texto: String) : Premio()
        class Sobre(val abierto: QuestBridge.Abierto, val nota: String) : Premio()
        object TodosLosPlanos : Premio()
        object Caos : Premio()
    }

    var guardadas by mutableStateOf<List<Guardada>>(emptyList())
    var nueva by mutableStateOf<Nueva?>(null)
    var mapa by mutableStateOf<Mapa?>(null)

    /** Lo que ha cambiado con la ultima batalla: se destapa al volver al mapa. */
    var recien by mutableStateOf<Set<ConquestMapView.Place>>(emptySet())
    var premios by mutableStateOf<List<Premio>>(emptyList())
    var grupo by mutableStateOf<Grupo?>(null)
    var coleccion by mutableStateOf<Coleccion?>(null)
    var planos by mutableStateOf<Planos?>(null)
    var eter by mutableStateOf<Eter?>(null)
    var enElEter by mutableStateOf<ConquestSession.Aether?>(null)

    /** Lo sacado del Eter en esta visita, lo ultimo delante. */
    var sacadas by mutableStateOf<List<CardBrief>>(emptyList())
    var estadisticas by mutableStateOf<Estadisticas?>(null)

    /** El mazo que se esta editando, y a donde se vuelve. */
    var mazo by mutableStateOf<ConquestDeckContext?>(null)
    private var alSalirDelMazo: () -> Unit = {}

    private fun retrato(c: PaperCard): CardBrief = DeckLoader.retratarCarta(c)

    private fun carta(c: PaperCard) = Carta(c, retrato(c))

    private fun dibujo(c: PaperCard?, detras: Boolean): String =
        if (c == null) "" else runCatching { c.getImageKey(detras).orEmpty() }.getOrDefault("")

    /** El mapa de ahora.  Solo en `conquest-run`. */
    private fun foto(): Mapa {
        val v = ConquestSession.map()
        return Mapa(
            v,
            v.regions().map { dibujo(it.art(), it.artBack()) },
            v.cells().filter { it.avatar() != null }.associate { it.place() to retrato(it.avatar()) },
            retrato(v.lead().card()),
            retrato(v.walker()),
        )
    }

    // ------------------------------------------------------------------
    // Entrar, la lista y empezar una
    // ------------------------------------------------------------------

    /** Entrar en el modo.  Con [seguir], a esa conquista (Android cerro la app con ella abierta, decision 843). */
    fun entrar(seguir: String? = null) {
        if (ocupado) return // hay una batalla en marcha: se vuelve a ella
        premios = emptyList()
        aviso = null
        pantalla = Pantalla.CARGANDO
        val mock = Pruebas.conquestMock
        if (mock != null) {
            Pruebas.conquestMock = null
            probar(mock)
        } else if (seguir != null) {
            abrir(seguir)
        } else {
            lista()
        }
    }

    fun lista() = hacer({
        ConquestSession.saves().map { Guardada(it, dibujo(it.art(), it.artBack()), dibujo(it.walker(), false)) }
    }) { l ->
        guardadas = l
        if (l.isEmpty()) empezarUna(primera = true) else pantalla = Pantalla.LISTA
    }

    fun abrir(nombre: String) = hacer({ if (ConquestSession.open(nombre)) foto() else null }) { m ->
        if (m == null) {
            decir(NeoText.get("menu.conquest"), NeoText.get("conquest.unreadable"))
            if (pantalla == Pantalla.CARGANDO) lista()
        } else {
            alMapa(m)
        }
    }

    fun renombrar(nombre: String, a: String) = hacer({ ConquestSession.rename(nombre, a) }) { problema ->
        if (problema != null) decir(NeoText.get("menu.conquest"), problema) else lista()
    }

    fun borrar(nombre: String) = hacer({ ConquestSession.delete(nombre) }) { lista() }

    fun empezarUna(primera: Boolean) = hacer({
        Nueva(
            ConquestSession.startPlanes().map { Plano(it, dibujo(it.art(), it.artBack())) },
            ConquestSession.freeName(NeoText.get("conquest.new.defaultName")), primera,
        )
    }) { n ->
        nueva = n
        pantalla = Pantalla.NUEVA
    }

    /** El paso [a] de empezar una, con su lista leida. */
    fun irAlPaso(n: Nueva, a: Int) {
        n.paso = a
        val plano = n.plano ?: return
        if (a == 1 && n.comandantes == null) {
            leer({ ConquestSession.startCommanders(plano.p.name()).map { carta(it) } }) {
                if (n.plano === plano) n.comandantes = it
            }
        }
        val c = n.comandante
        if (a == 2 && c != null && n.planeswalkers == null) {
            leer({ ConquestSession.startWalkers(plano.p.name(), c.papel).map { carta(it) } }) {
                if (n.comandante === c) n.planeswalkers = it
            }
        }
    }

    fun crear(n: Nueva) {
        val plano = n.plano ?: return
        val c = n.comandante ?: return
        val w = n.planeswalker ?: return
        hacer({ ConquestSession.create(n.nombre, plano.p.name(), c.papel, w.papel) to runCatching { foto() }.getOrNull() }) { (problema, m) ->
            if (problema != null || m == null) decir(NeoText.get("conquest.new"), problema ?: NeoText.get("conquest.no.start"))
            else alMapa(m)
        }
    }

    // ------------------------------------------------------------------
    // El mapa
    // ------------------------------------------------------------------

    private fun alMapa(m: Mapa, cambios: Set<ConquestMapView.Place> = emptySet()) {
        mapa = m
        recien = cambios
        pantalla = Pantalla.MAPA
    }

    fun volverAlMapa() = hacer({ foto() }) { alMapa(it) }

    fun ir(a: ConquestMapView.Place) = hacer({ if (ConquestSession.walkTo(a) == null) null else foto() }) { m ->
        if (m != null) mapa = m
    }

    fun luchar(caos: Boolean = false) = hacer({
        val antes = foto()
        val batalla = if (caos) ConquestFight.chaos() else ConquestFight.here()
        batalla?.let { Triple(antes, it.play(mesa), foto()) }
    }) { f ->
        if (f != null) {
            val (antes, r, ahora) = f
            alMapa(ahora, if (antes.v.plane() != ahora.v.plane()) emptySet()
                else ahora.v.cells().filter { antes.v.cell(it.place())?.state() != it.state() }.map { it.place() }.toSet())
            Log.i(TAG, "batalla " + r.event() + ": " + r.ending() + " " + r.wheel() + " " + r.steps().map { it.kind() })
            when (r.ending()) {
                ConquestFight.Ending.BROKEN -> decir(NeoText.get("conquest.broken.title"), NeoText.get("conquest.broken"))
                ConquestFight.Ending.WON -> premios = premiosDe(r)
                else -> {}
            }
        }
    }

    fun abrirEstadisticas() = hacer({
        val plano = ConquestSession.map().plane()
        Estadisticas(plano, ConquestSession.stats(plano), ConquestSession.stats(null))
    }) { estadisticas = it }

    // ------------------------------------------------------------------
    // Los premios (el orden de `ConquestRewards` del escritorio)
    // ------------------------------------------------------------------

    private fun premiosDe(r: ConquestFight.Result): List<Premio> {
        val out = ArrayList<Premio>()
        fun cuanto(k: ConquestRewardStep.Kind) = r.steps().filter { it.kind() == k }.sumOf { it.amount() }
        for (s in r.steps()) {
            if (s.kind() == ConquestRewardStep.Kind.REGION_COMMANDER) out.add(Premio.Comandante(retrato(s.cards()[0].card)))
        }
        r.wheel()?.let { w ->
            out.add(Premio.Rueda(w, r.firstWin(), when (w) {
                ChaosWheelOutcome.BOOSTER -> NeoText.get("conquest.wheel.booster")
                ChaosWheelOutcome.DOUBLE_BOOSTER -> NeoText.get("conquest.wheel.boosters")
                ChaosWheelOutcome.SHARDS, ChaosWheelOutcome.DOUBLE_SHARDS ->
                    NeoText.get("conquest.wheel.shards", miles(cuanto(ConquestRewardStep.Kind.SHARDS)))
                // Con todos los planos abiertos los emblemas no sirven: Forge da una batalla del caos.
                ChaosWheelOutcome.PLANESWALK -> if (r.chaosOwed()) NeoText.get("conquest.wheel.chaos")
                    else NeoText.get("conquest.wheel.emblems", cuanto(ConquestRewardStep.Kind.EMBLEMS))
                else -> NeoText.get("conquest.wheel.chaos")
            }))
        }
        for (s in r.steps()) {
            if (s.kind() == ConquestRewardStep.Kind.BOOSTER) out.add(sobre(r, s))
            else if (s.kind() == ConquestRewardStep.Kind.ALL_PLANES_UNLOCKED) out.add(Premio.TodosLosPlanos)
        }
        if (r.chaosOwed()) out.add(Premio.Caos)
        return out
    }

    private fun sobre(r: ConquestFight.Result, s: ConquestRewardStep): Premio.Sobre {
        val vuelta = s.cards().filter { it.isDuplicate }.sumOf(ConquestReward::getReplacementShards)
        return Premio.Sobre(
            QuestBridge.Abierto(
                que = "SOBRE", pagado = 0,
                cartas = s.cards().map { retrato(it.card) }, nuevas = s.cards().map { !it.isDuplicate },
                creditosRestantes = 0,
                titulo = if (s.total() > 1) NeoText.get("conquest.booster.of", r.packName(), s.number(), s.total())
                    else NeoText.get("conquest.booster", r.packName()),
            ),
            if (vuelta > 0) NeoText.get("conquest.booster.repeated", miles(vuelta)) else NeoText.get("conquest.booster.allNew"),
        )
    }

    fun siguientePremio() {
        premios = premios.drop(1)
    }

    fun aceptarElCaos() {
        premios = emptyList()
        luchar(caos = true)
    }

    // ------------------------------------------------------------------
    // Tus comandantes y su mazo
    // ------------------------------------------------------------------

    private fun leerGrupo() = Grupo(
        ConquestSession.leaders().map { Jefe(it, retrato(it.card())) },
        ConquestSession.walkers().map { carta(it) }, ConquestSession.map().walker(),
    )

    fun abrirGrupo() = hacer({ leerGrupo() }) {
        grupo = it
        pantalla = Pantalla.GRUPO
    }

    fun elegirJefe(nombre: String) = hacer({ ConquestSession.lead(nombre); leerGrupo() }) { grupo = it }

    fun elegirPlaneswalker(c: PaperCard) = hacer({ ConquestSession.setWalker(c); leerGrupo() }) { grupo = it }

    fun editarMazo(comandante: String, volver: () -> Unit) = hacer({ ConquestDeckContext(comandante) }) {
        mazo = it
        alSalirDelMazo = volver
        pantalla = Pantalla.MAZO
    }

    /** Guardado o no: el comandante relee su mazo, o jugaria con el viejo. */
    fun salirDelMazo() {
        val m = mazo ?: return
        hacer({ m.done() }) {
            mazo = null
            alSalirDelMazo()
        }
    }

    // ------------------------------------------------------------------
    // La coleccion y el exilio
    // ------------------------------------------------------------------

    private fun leerColeccion(exiliadas: Boolean): Coleccion {
        val m = ConquestSession.map()
        val todas = ConquestSession.cards(exiliadas).map { c ->
            val tipo = c.rules.type.toString().lowercase(Locale.ROOT)
            val mio = CardText.typeOf(c).lowercase(Locale.ROOT)
            Mia(c, retrato(c), !exiliadas && ConquestSession.isNew(c), arrayOf(tipo, mio),
                arrayOf(c.name.lowercase(Locale.ROOT), CardText.nameOf(c).lowercase(Locale.ROOT), tipo, mio))
        }
        // Lo nuevo, delante: es lo que se viene a mirar.
        return Coleccion(exiliadas, todas.sortedByDescending { it.nueva }, m.shards(), m.emblems())
    }

    fun abrirColeccion() = hacer({ leerColeccion(false) }) {
        coleccion = it
        pantalla = Pantalla.CARTAS
    }

    fun verColeccion(exiliadas: Boolean) = hacer({ leerColeccion(exiliadas) }) { coleccion = it }

    fun cuantoValen(cartas: List<PaperCard>, exiliadas: Boolean, alSaberlo: (Int) -> Unit) =
        leer({ ConquestSession.value(cartas, exiliadas) }, alSaberlo)

    /** [preguntar] solo si se puede: si no, se dice antes de preguntar y no despues de que diga que si. */
    fun antesDeCambiar(cartas: List<PaperCard>, exiliadas: Boolean, preguntar: () -> Unit) =
        hacer({ ConquestSession.tradeProblem(cartas, exiliadas) }) { problema ->
            if (problema != null) decir(NeoText.get("conquest.door.cards"), problema) else preguntar()
        }

    fun cambiar(cartas: List<PaperCard>, exiliadas: Boolean) =
        hacer({ ConquestSession.trade(cartas, exiliadas) to leerColeccion(exiliadas) }) { (problema, c) ->
            if (problema != null) decir(NeoText.get("conquest.door.cards"), problema)
            coleccion = c
        }

    /** Al salir, lo nuevo deja de serlo (lo mismo que hace Forge). */
    fun salirDeLaColeccion() = hacer({ ConquestSession.seen(); foto() }) { alMapa(it) }

    // ------------------------------------------------------------------
    // El Eter
    // ------------------------------------------------------------------

    fun abrirElEter() = hacer({ ConquestSession.aether(ConquestSession.startFilter()) to ConquestSession.map() }) { (a, m) ->
        sacadas = emptyList()
        enElEter = a
        eter = Eter(m.plane(), m.emblems())
        contando = false
        pantalla = Pantalla.ETER
    }

    /** Se esta contando lo que hay con el filtro nuevo: todavia no se puede sacar. */
    var contando by mutableStateOf(false)

    fun filtrarElEter(f: ConquestAether.Filter) {
        val antes = enElEter ?: return
        enElEter = ConquestSession.Aether(f, antes.locked(), 0, 0, 0, 0, 0, 0, 0, antes.shards())
        contando = true
        leer({ ConquestSession.aether(f) }) {
            // Puede haber cambiado otra vez mientras contaba.
            if (enElEter?.filter() == f) {
                enElEter = it
                contando = false
            }
        }
    }

    fun sacarDelEter() {
        val f = enElEter?.filter() ?: return
        hacer({ ConquestSession.pull(f)?.let { retrato(it) } to ConquestSession.aether(f) }) { (c, a) ->
            enElEter = a
            if (c != null) sacadas = listOf(c) + sacadas
        }
    }

    // ------------------------------------------------------------------
    // Viajar
    // ------------------------------------------------------------------

    fun abrirPlanos() = hacer({
        val m = ConquestSession.map()
        Planos(ConquestSession.planes().map { Plano(it, dibujo(it.art(), it.artBack())) },
            ConquestSession.unlockCost(), m.shards(), m.emblems())
    }) {
        planos = it
        pantalla = Pantalla.PLANOS
    }

    fun viajar(plano: String) = hacer({ ConquestSession.planeswalk(plano) to foto() }) { (problema, m) ->
        if (problema != null) decir(NeoText.get("conquest.door.planes"), problema) else alMapa(m)
    }

    // ------------------------------------------------------------------

    private fun decir(titulo: String, texto: String) {
        aviso = titulo to texto
    }

    /**
     * `neo.conquestMock` (ver [Pruebas.conquestMock]): una conquista de prueba con
     * cinco batallas ganadas, y lo que se pida encima.
     */
    private fun probar(que: String) = hacer({
        ConquestSession.testStart("neo mock", "Alara", 5, null)
        ConquestSession.testEmblems(20)
        val r = when {
            que.startsWith("rueda:") -> ConquestFight.testWin(que.substringAfter(':'), false)
            que == "region" -> ConquestFight.testWin("SHARDS", true)
            else -> null
        }
        foto() to r
    }) { (m, r) ->
        alMapa(m)
        if (r != null) premios = premiosDe(r)
        if (que == "caos") luchar(caos = true)
    }

    /** Corre [trabajo] en el hilo del modo y [despues] en el de interfaz.  Uno cada vez. */
    private fun <T> hacer(trabajo: () -> T, despues: (T) -> Unit) {
        if (ocupado) return // un doble toque no lanza dos batallas
        ocupado = true
        hilo.execute {
            val r = runCatching(trabajo)
            r.exceptionOrNull()?.let { Log.e(TAG, "ha fallado una accion del modo", it) }
            NeoThreads.runLater {
                ocupado = false
                r.onSuccess(despues).onFailure {
                    decir(NeoText.get("conquest.broken.title"), it.toString())
                    if (pantalla == Pantalla.CARGANDO) pantalla = Pantalla.LISTA
                }
            }
        }
    }

    private fun <T> leer(trabajo: () -> T, despues: (T) -> Unit) {
        hilo.execute {
            val r = runCatching(trabajo)
            r.exceptionOrNull()?.let { Log.e(TAG, "no se ha podido leer", it) }
            NeoThreads.runLater {
                r.onSuccess(despues).onFailure { decir(NeoText.get("conquest.broken.title"), it.toString()) }
            }
        }
    }
}
