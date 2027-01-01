package forge.neo.android.engine

import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import forge.deck.Deck
import forge.item.PaperCard
import forge.neo.NeoText
import forge.neo.android.ui.CardBrief
import forge.neo.android.ui.Personalizacion
import forge.neo.ascent.AscentPool
import forge.neo.league.LeagueMatch
import forge.neo.lute.LuteEvent
import forge.neo.lute.LuteEvents
import forge.neo.lute.LuteMock
import forge.neo.lute.LutePick
import forge.neo.lute.LuteRewardCards
import forge.neo.lute.LuteSeating
import forge.neo.lute.LuteSetup
import forge.neo.lute.LuteText
import forge.neo.lute.LuteTournament.Match
import forge.neo.match.NeoFormat

/**
 * L.U.T.E. EN ANDROID (decision 960): torneos de sellado en los que el mazo cambia de
 * ronda en ronda.  El modo es de Zero6288 (PR #32 del repositorio publico).
 *
 * Las reglas, el guardado y los textos son del jar (`forge.neo.lute`, los mismos del PC).
 * Aqui se retrata para Compose y se lanza el partido, como en [LigaBridge]: al torneo se le
 * habla SIEMPRE desde el hilo del motor, porque cerrar una ronda de 32 tarda.
 */
object LuteBridge {

    private const val TAG = "NeoLute"

    /** A partir de aqui no son un premio, son un sobre: se abren. */
    private const val UN_SOBRE = 9

    enum class Pantalla { CARGANDO, INICIO, NUEVO, SALA, ELEGIR, EDITOR, MESA }

    /** @param seguir se puede seguir jugando, y no solo mirar como acabo */
    class Guardado(val id: String, val nombre: String, val lineas: List<String>, val legible: Boolean, val seguir: Boolean)

    /** @param cara la de `Personalizacion.opcionDeCara` */
    class Quien(val id: Int, val nombre: String, val cara: String?)

    class Fila(val quien: Quien, val puesto: Int, val ganados: Int, val empatados: Int, val perdidos: Int, val puntos: Int, val fuera: Boolean)

    /** @param marcador visto desde [a], o null si falta por jugar; [gana], el id del que gana o -1 */
    class Partido(val m: Match, val a: Quien, val b: Quien, val pieA: String, val pieB: String, val marcador: String?, val gana: Int)

    /** @param parado por que no juegas esta, o null */
    class Ronda(val numero: Int, val partidos: List<Partido>, val parado: String?, val nota: String?)

    class Final(val quien: Quien, val titular: String, val linea: String, val destino: String?, val campeon: Boolean, val texto: String,
                val sigue: Boolean)

    class Foto(
        val id: String, val nombre: String, val tipo: String, val paso: LuteEvent.Step, val fuera: Boolean, val acabado: Boolean,
        val tabla: List<Fila>, val empates: Boolean, val rondas: List<Ronda>, val actual: Int, val rival: String,
        val mazo: String, val listo: Boolean, val coleccion: String,
        /** Los cambios que quedan en esta ronda, o null si en este torneo no hay. */
        val cambios: Int?,
        val reglas: List<String>, val expansiones: String,
        /** Lo ultimo que ha entrado o salido: su titulo y las cartas. */
        val ultimo: Pair<String, List<CardBrief>>?, val final: Final?,
    )

    /** Elegir cartas: las de la apuesta, o las que das en un cambio ([tratos] no vacio). */
    class Eleccion(
        val titulo: String, val subtitulo: String, val boton: String, val cartas: List<CardBrief>, val rotulos: List<String>,
        val cuantas: List<Int>, val van: Int, val total: Int, val completa: Boolean,
        val tratos: List<String>, val trato: Int, val colores: List<String>, val color: Int,
    )

    /** Un cuadro que contesta a algo que acabas de hacer; [partes], cartas con su titulo. */
    class Cuadro(val titulo: String, val linea: String, val partes: List<Pair<String, List<CardBrief>>> = emptyList(), val luego: () -> Unit = {})

    var pantalla by mutableStateOf(Pantalla.CARGANDO)
    var ocupado by mutableStateOf(false)
        private set
    /** Repartiendo las cartas de todos: con 32 son unos segundos. */
    var creando by mutableStateOf(false)
        private set
    var guardados by mutableStateOf<List<Guardado>>(emptyList())
    var foto by mutableStateOf<Foto?>(null)
    var eleccion by mutableStateOf<Eleccion?>(null)
    var cuadro by mutableStateOf<Cuadro?>(null)
    var abierto by mutableStateOf<QuestBridge.Abierto?>(null)
    /** Titulo, y sus cartas con cuantas lleva de cada una. */
    var mazoAjeno by mutableStateOf<Pair<String, List<Pair<CardBrief, Int>>>?>(null)

    /** Lo que se esta eligiendo para el torneo nuevo.  [vez] cambia con cada toque: es lo que mira Compose. */
    var plan by mutableStateOf<LuteSetup?>(null)
        private set
    var vez by mutableIntStateOf(0)
        private set

    private var trasElSobre: () -> Unit = {}
    private var queSeMira: Match? = null
    private var salido = false

    // Solo desde el hilo del motor.
    private var torneo: LuteEvent? = null
    private var pick: LutePick? = null
    private val retratos = HashMap<PaperCard, CardBrief>()

    // ------------------------------------------------------------------
    // Entrar
    // ------------------------------------------------------------------

    fun entrar(seguir: String?) {
        if (ocupado) return
        cuadro = null
        pantalla = Pantalla.CARGANDO
        val mock = Pruebas.luteMock
        Pruebas.luteMock = null
        if (mock != null) probar(mock) else if (seguir != null) abrir(seguir) else inicio()
    }

    /** `neo.luteMock` (ver [Pruebas.luteMock]): "round2:ROYALE:16:DOUBLE". */
    private fun probar(que: String) = hacer({
        val x = que.split(":")
        x.getOrNull(1)?.let { System.setProperty("neo.lute.style", it) }
        x.getOrNull(2)?.let { System.setProperty("neo.lute.players", it) }
        x.getOrNull(3)?.let { System.setProperty("neo.lute.format", it) }
        LuteMock.create(x[0]).let { torneo = it; retratar(it) }
    }) { aLaSala(it) }

    fun inicio() = hacer({
        LuteEvents.mine().all().map { s ->
            if (!s.readable()) Guardado(s.id(), s.name(), listOf(NeoText.get("lute.broken")), false, false)
            else Guardado(s.id(), s.name(), listOf(unir(s.kind()), unir(s.where())), true, !s.over())
        }
    }) {
        guardados = it
        pantalla = Pantalla.INICIO
    }

    fun abrir(id: String) = hacer({ LuteEvents.mine().open(id)?.let { torneo = it; retratar(it) } }) { f ->
        if (f == null) inicio() else aLaSala(f)
    }

    fun borrar(id: String) = hacer({ LuteEvents.mine().delete(id) }) { inicio() }

    fun renombrar(id: String, nombre: String) = hacer({ LuteEvents.mine().rename(id, nombre) }) { inicio() }

    private fun aLaSala(f: Foto) {
        foto = f
        eleccion = null
        pantalla = Pantalla.SALA
    }

    fun volverALaSala() = conTorneo({ retratar(it) }) { aLaSala(it) }

    // ------------------------------------------------------------------
    // Uno nuevo
    // ------------------------------------------------------------------

    /** Con lo que elegiste la ultima vez. */
    fun nuevo() = hacer({ LuteEvents.mine().last() }) {
        plan = it
        vez++
        pantalla = Pantalla.NUEVO
    }

    fun cambiar(que: (LuteSetup) -> Unit) {
        plan?.let(que)
        vez++
    }

    /** Lo que dan de si unas expansiones: el texto y si es un problema. */
    fun describir(spec: String, onListo: (String, Boolean) -> Unit) {
        val p = plan ?: return
        suelto({
            p.pool(AscentPool.parse(spec))
            val n = p.candidates().size
            if (n == 0) NeoText.get("lute.setup.sets.none") to true
            else (NeoText.get("lute.setup.sets.count", n) +
                if (n > p.used()) "  " + NeoText.get("lute.setup.sets.some", p.used()) else "") to false
        }) { onListo(it.first, it.second) }
    }

    /**
     * El plan, para pintarlo.  Es un objeto de Java que cambia POR DENTRO: un composable al que se le
     * pase como parametro se salta el repintado, porque es el mismo.  Leer [vez] aqui es lo que le avisa.
     */
    fun planAlDia(): LuteSetup? = vez.let { plan }

    fun codigo() = plan?.code().orEmpty()

    /** Falso si no se puede leer. */
    fun pegar(texto: String): Boolean {
        plan = LuteSetup.parse(texto) ?: return false
        vez++
        return true
    }

    fun crear() {
        val p = plan ?: return
        if (ocupado) return
        creando = true
        hacer({
            val nombres = LuteEvents.mine().all().map { it.name() }
            val nombre = generateSequence(1) { it + 1 }.map { LuteText.style(p.style()) + " " + it }.first { it !in nombres }
            try {
                val e = LuteEvents.mine().create(nombre, p, System.nanoTime())
                torneo = e
                retratar(e) to unSobre(NeoText.get(if (p.style().shared()) "lute.open.shared" else "lute.open"), e.tradeable())
            } catch (x: LuteSetup.NotEnoughCards) {
                null
            }
        }) { x ->
            if (x == null) decir(NeoText.get("lute.setup.title"), NeoText.get("lute.setup.failed"))
            else {
                aLaSala(x.first)
                abrirSobre(x.second) {}
            }
        }
    }

    // ------------------------------------------------------------------
    // La ronda
    // ------------------------------------------------------------------

    fun simular(p: Partido) = conTorneo({ e -> e.quick(p.m).let { contar(e, it) } }) { tras(null, null, it) }

    fun cerrarRonda() = conTorneo({ e -> contar(e, e.closeRound()) }) { tras(null, null, it) }

    /** Ya no te quedan partidos: hasta que se acabe. */
    fun hastaElFinal() = conTorneo({ e ->
        var n: LuteEvent.News? = null
        while (e.step() == LuteEvent.Step.ROUND && e.out()) n = e.closeRound()
        contar(e, n)
    }) { tras(null, null, it) }

    fun siguiente() = conTorneo({ e -> e.next()?.let { torneo = it; retratar(it) } }) { aLaSala(it) }

    fun montarSolo() = conTorneo({ it.autoDeck() to retratar(it) }) { (bien, f) ->
        aLaSala(f)
        if (!bien) decir(NeoText.get("league.decks.auto"), NeoText.get("lute.deck.auto.failed"))
    }

    fun verMazo(id: Int) = conTorneo({ e ->
        NeoText.get("league.rival.deck.of", LuteText.name(e, id)) to
            e.session().players()[id].deck().main.toFlatList().groupBy { it.name }.values.map { retrato(it[0]) to it.size }
    }) { mazoAjeno = it }

    /** Lo que ha traido un partido: el sobre de consuelo, si lo hay, y las demas cartas. */
    private class Traido(val foto: Foto, val sobre: QuestBridge.Abierto?, val partes: List<Pair<String, List<CardBrief>>>)

    private fun contar(e: LuteEvent, n: LuteEvent.News?): Traido {
        if (n == null) return Traido(retratar(e), null, emptyList())
        val consuelo = n.gained(LuteRewardCards.Kind.REINFORCEMENT)
        val esSobre = consuelo.size >= UN_SOBRE
        return Traido(
            retratar(e),
            if (esSobre) unSobre(NeoText.get("lute.recovery.title"), consuelo) else null,
            listOf(
                "lute.last.got" to n.gained(LuteRewardCards.Kind.VICTORY_LOOT),
                "lute.last.got" to n.gained(LuteRewardCards.Kind.ANTE),
                "lute.recovery.title" to if (esSobre) emptyList() else consuelo,
                "lute.last.lost" to n.lost(),
            ).filter { it.second.isNotEmpty() }.map { (k, c) -> NeoText.get(k) to c.map(::retrato) },
        )
    }

    /** La sala, con lo que acaba de pasar encima; o a elegir cartas, si toca. */
    private fun tras(titulo: String?, marcador: String?, t: Traido) {
        aLaSala(t.foto)
        if (titulo != null && t.foto.paso == LuteEvent.Step.ANTE) {
            apostar()
            return
        }
        val contarlo = {
            if (titulo != null || t.partes.isNotEmpty()) cuadro = Cuadro(titulo ?: NeoText.get("lute.news"), marcador.orEmpty(), t.partes)
        }
        if (t.sobre != null) abrirSobre(t.sobre, contarlo) else contarlo()
    }

    private fun unSobre(titulo: String, cartas: List<PaperCard>) =
        QuestBridge.Abierto("LUTE", 0, cartas.map(::retrato), emptyList(), 0, titulo = titulo)

    private fun abrirSobre(a: QuestBridge.Abierto, luego: () -> Unit) {
        if (a.cartas.isEmpty()) return luego()
        trasElSobre = luego
        abierto = a
    }

    fun cerrarSobre() {
        abierto = null
        trasElSobre().also { trasElSobre = {} }
    }

    // ------------------------------------------------------------------
    // La mesa
    // ------------------------------------------------------------------

    fun jugar() = conTorneo({ e ->
        val m = e.yours()
        if (m == null || !e.ready()) null else Triple(e, LuteEvent.rivalIn(m), Deck(e.deck()))
    }) { (e, rival, mio) ->
        val suyo = Deck(e.session().players()[rival].deck())
        val asientos = LuteSeating(e.session(), rival)
        val tres = e.bestOfThree()
        salido = false
        pantalla = Pantalla.MESA
        LigaMatch.jugar(asientos, NeoFormat.SELLADO, forge.neo.stats.StatsMode.LUTE, mio, suyo, tres, onListo = ::arrancada) { m ->
            MatchHub.abandonar()
            conTorneo({
                // Sin nada que leer y habiendote ido tu, es una derrota; si lo ha roto el motor, se puede repetir.
                val n = if (m != null) it.finish(m, asientos.played(mio, suyo)) else if (salido) it.concede() else null
                Triple(contar(it, n), if (n == null) null else m ?: LeagueMatch.lost(0, tres), LuteText.name(it, rival))
            }) { (t, como, nombre) ->
                if (como == null) aLaSala(t.foto)
                else tras(NeoText.get(if (como.won) "league.result.won" else if (como.drawn) "league.result.drawn" else "league.result.lost"),
                    NeoText.get("league.result.score", nombre, como.yourGames, como.theirGames), t)
            }
        }
    }

    fun mirar(p: Partido) = conTorneo({ it }) { e ->
        queSeMira = p.m
        pantalla = Pantalla.MESA
        LigaMatch.mirar(LuteSeating(e.session(), p.m.first(), p.m.second()), NeoFormat.SELLADO,
            Deck(e.session().players()[p.m.first()].deck()), Deck(e.session().players()[p.m.second()].deck()), e.bestOfThree(), ::arrancada)
    }

    private fun arrancada(fallo: String?) {
        if (fallo == null) return
        queSeMira = null
        MatchHub.abandonar()
        volverALaSala()
        decir(NeoText.get("menu.lute"), fallo)
    }

    /** El boton de salir de la mesa: rendirse en el tuyo, dejar de mirar en el de otros. */
    fun salirDeLaMesa() {
        val m = queSeMira
        if (m == null) {
            salido = true
            MatchHub.abandonar()
            return
        }
        queSeMira = null
        val como = LigaMatch.resultadoMirado()
        MatchHub.abandonar()
        // A la mitad: acaba como habria acabado sin mirar.
        conTorneo({ e -> contar(e, if (como != null) e.watched(m, como.first, como.second) else e.quick(m)) }) { tras(null, null, it) }
    }

    // ------------------------------------------------------------------
    // Elegir cartas: la apuesta y los cambios
    // ------------------------------------------------------------------

    fun apostar() = elegir { LutePick.Ante(it) }

    fun verCambios() = elegir { LutePick.Trade(it) }

    private fun elegir(que: (LuteEvent) -> LutePick) = conTorneo({ e -> que(e).let { pick = it; retratar(e, it) } }) {
        eleccion = it
        pantalla = Pantalla.ELEGIR
    }

    /** Cada toque coge una copia mas y, cuando no hay mas, las suelta. */
    fun tocar(i: Int) = conPick { cartas.getOrNull(i)?.let(it::touch) }

    fun trato(i: Int) = conPick { (it as? LutePick.Trade)?.deal(LutePick.Deal.values()[i]) }

    fun color(i: Int) = conPick { (it as? LutePick.Trade)?.colour(LutePick.COLOURS[i]) }

    private fun conPick(que: (LutePick) -> Unit) = suelto({
        val e = torneo
        val p = pick
        if (e == null || p == null) null else {
            que(p)
            retratar(e, p)
        }
    }) { if (it != null && pantalla == Pantalla.ELEGIR) eleccion = it }

    fun confirmar() = conTorneo({ e ->
        when (val p = pick) {
            is LutePick.Ante -> p.confirm()?.let { contar(e, it) to emptyList<CardBrief>() }
            is LutePick.Trade -> p.confirm()?.let { contar(e, null) to it.map(::retrato) }
            else -> null
        }.let { it to (pick is LutePick.Trade) }
    }) { (x, eraCambio) ->
        if (x == null) {
            if (eraCambio) decir(NeoText.get("lute.trade.title"), NeoText.get("lute.trade.failed"))
        } else if (!eraCambio) tras(null, null, x.first)
        else {
            foto = x.first.foto
            val quedan = (x.first.foto.cambios ?: 0) > 0
            cuadro = Cuadro(NeoText.get("lute.trade.title"), "", listOf(NeoText.get("lute.trade.got") to x.second)) {
                if (quedan) verCambios() else aLaSala(x.first.foto)
            }
        }
    }

    /** Las de la lista que se esta viendo, en su orden.  Solo en el hilo del motor. */
    private var cartas: List<PaperCard> = emptyList()

    private fun retratar(e: LuteEvent, p: LutePick): Eleccion {
        cartas = p.cards()
        val cambio = p as? LutePick.Trade
        return Eleccion(
            NeoText.get(if (cambio == null) "lute.ante.title" else "lute.trade.title"),
            if (cambio != null) NeoText.get("lute.trade.left", e.tradesLeft())
            else NeoText.get(if (e.anteIsYours()) "lute.ante.won" else "lute.ante.lost", LuteText.name(e, e.anteRival()), e.anteTotal()),
            NeoText.get(if (cambio != null) "lute.trade.go" else if (e.anteIsYours()) "lute.ante.take" else "lute.ante.give"),
            cartas.map(::retrato),
            cartas.map { c ->
                val n = p.count(c)
                LuteText.rarity(c) + when {
                    cambio == null -> if (n > 1) "  \u00b7  \u00d7$n" else ""
                    n > 0 -> "  \u00b7  " + NeoText.get("lute.trade.picked", n, cambio.owned(c))
                    cambio.spare(c) == 0 -> "  \u00b7  " + NeoText.get("lute.trade.inDeck")
                    else -> "  \u00b7  \u00d7" + cambio.owned(c)
                }
            },
            cartas.map(p::count), p.picked().size, p.total(), p.complete(),
            if (cambio == null) emptyList() else LutePick.Deal.values().map { LuteText.deal(cambio, it) }, cambio?.deal()?.ordinal ?: 0,
            if (cambio?.deal() != LutePick.Deal.COLOUR) emptyList() else LutePick.COLOURS.map { LuteText.colour(it) },
            cambio?.let { LutePick.COLOURS.indexOf(it.colour()) } ?: 0,
        )
    }

    // ------------------------------------------------------------------
    // El mazo
    // ------------------------------------------------------------------

    fun editar() {
        pantalla = Pantalla.EDITOR
    }

    fun abrirEditor(onListo: (DeckEditorBridge.Retrato) -> Unit) = NeoThreads.onEngine {
        val e = torneo ?: return@onEngine
        DeckEditorBridge.abrirConContexto(e.editor(), NeoFormat.SELLADO.gameType, e.deck(), e.deck().name, onListo)
    }

    // ------------------------------------------------------------------
    // Retratar.  Solo en el hilo del motor
    // ------------------------------------------------------------------

    private fun retrato(c: PaperCard) = retratos.getOrPut(c) { DeckLoader.retratarCarta(c) }

    private fun unir(t: String) = t.replace(Regex(" {2,}"), "  ")

    private fun retratar(e: LuteEvent): Foto {
        val t = e.tournament()
        val filas = t.finalStandings()
        val ultima = t.history().maxOfOrNull { it.match().round() } ?: 1
        val actual = maxOf(1, t.round()?.number() ?: ultima)
        return Foto(
            e.id(), e.name(), unir(LuteText.kind(e)), e.step(), e.out(), t.finished(),
            filas.mapIndexed { i, s ->
                Fila(quien(e, s.id()), i + 1, s.wins(), s.draws(), s.losses(), s.points(), !t.finished() && !s.active())
            },
            filas.any { it.draws() > 0 }, (1..maxOf(ultima, actual)).map { ronda(e, it, it == actual && !t.finished()) }, actual,
            e.yours()?.let { LuteText.name(e, LuteEvent.rivalIn(it)) }.orEmpty(),
            LuteText.deck(e), e.ready(), NeoText.get("lute.collection", e.tradeable().size),
            if (e.trades()) e.tradesLeft() else null, LuteText.rules(e), LuteText.sets(e), ultimo(e),
            if (!t.finished()) null else Final(
                quien(e, t.champions().firstOrNull() ?: LuteEvent.YOU), LuteText.verdict(e),
                unir(LuteText.place(e)) + "  \u00b7  " + LuteText.score(e, LuteEvent.YOU), LuteText.fate(e), LuteText.champion(e),
                LuteText.share(e), e.canContinue(),
            ),
        )
    }

    private fun ronda(e: LuteEvent, n: Int, ahora: Boolean): Ronda {
        val todos = LuteText.roundOf(e, n)
        return Ronda(
            n, todos.map { partido(e, it) },
            if (ahora && todos.none(LuteEvent::isYours)) LuteText.idle(e) else null,
            if (ahora && e.step() == LuteEvent.Step.ROUND) NeoText.get(if (e.out()) "lute.toEnd.note" else "lute.closeRound.note") else null,
        )
    }

    /** El tuyo, contigo delante. */
    private fun partido(e: LuteEvent, m: Match): Partido {
        val r = e.resultOf(m)
        val vuelta = m.second() == LuteEvent.YOU
        val a = if (vuelta) m.second() else m.first()
        val b = if (vuelta) m.first() else m.second()
        return Partido(m, quien(e, a), quien(e, b), LuteText.score(e, a), LuteText.score(e, b),
            r?.let(LuteText::games)?.let { if (vuelta) it.reversed() else it }, LuteText.winner(r))
    }

    private fun ultimo(e: LuteEvent): Pair<String, List<CardBrief>>? {
        val a = e.session().awards().lastOrNull { it.involves(LuteEvent.YOU) && it.cards().isNotEmpty() } ?: return null
        return NeoText.get(if (a.player() != LuteEvent.YOU) "lute.last.lost" else "lute.last.got") to a.cards().map(::retrato)
    }

    private fun quien(e: LuteEvent, id: Int) = Quien(id, LuteText.name(e, id),
        if (id == LuteEvent.YOU) Personalizacion.miCara() else "sprite:avatar:" + LuteSeating.face(e.session(), id))

    // ------------------------------------------------------------------
    // El fontanero: el de [LigaBridge]
    // ------------------------------------------------------------------

    private fun decir(titulo: String, texto: String) {
        cuadro = Cuadro(titulo, texto)
    }

    private fun <T : Any> conTorneo(que: (LuteEvent) -> T?, luego: (T) -> Unit) = hacer({ torneo?.let(que) }) { if (it != null) luego(it) }

    /** Una cosa cada vez: mientras, los botones no hacen nada. */
    private fun <T> hacer(que: () -> T, luego: (T) -> Unit) {
        if (ocupado) return
        ocupado = true
        NeoThreads.onEngine {
            val r = runCatching(que)
            NeoThreads.runLater {
                ocupado = false
                creando = false
                r.onSuccess(luego).onFailure {
                    Log.e(TAG, "el torneo ha fallado", it)
                    if (pantalla == Pantalla.CARGANDO) pantalla = Pantalla.INICIO
                    decir(NeoText.get("menu.lute"), it.javaClass.simpleName + ": " + it.message.orEmpty())
                }
            }
        }
    }

    /** Una consulta que no para nada. */
    private fun <T> suelto(que: () -> T, luego: (T) -> Unit) {
        NeoThreads.onEngine {
            val r = runCatching(que).onFailure { Log.e(TAG, "la consulta ha fallado", it) }
            NeoThreads.runLater { r.onSuccess(luego) }
        }
    }
}
