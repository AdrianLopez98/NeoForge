package forge.neo.android.engine

import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import forge.card.CardEdition
import forge.card.CardRarity
import forge.deck.Deck
import forge.item.PaperCard
import forge.neo.NeoText
import forge.neo.android.ui.CardBrief
import forge.neo.android.ui.Personalizacion
import forge.neo.ascent.AscentPool
import forge.neo.league.League
import forge.neo.league.LeagueCraft
import forge.neo.league.LeagueFinder
import forge.neo.league.LeagueDeckContext
import forge.neo.league.LeagueMarks
import forge.neo.league.LeagueMatch
import forge.neo.league.LeagueMission
import forge.neo.league.LeagueMock
import forge.neo.league.LeagueRival
import forge.neo.league.LeagueSeason
import forge.neo.league.LeagueSeating
import forge.neo.league.LeagueSeason.Fixture
import forge.neo.league.LeagueText
import java.util.Locale

/**
 * LA LIGA EN ANDROID (decision 909): seis ligas de ocho, de Bronce a Leyenda,
 * contra 47 IAs que siguen ahi de una temporada a otra y juegan entre ellas.
 *
 * Las reglas, los mazos, las misiones y el guardado son del jar (`forge.neo.league`,
 * el mismo del PC).  Aqui se retrata para Compose y se lanza el partido.  Al modelo
 * se le habla SIEMPRE desde el hilo del motor: montar el mazo de un rival tarda, y
 * mientras tiene el cerrojo echado cualquier pregunta desde la pantalla la pararia.
 */
object LigaBridge {

    private const val TAG = "NeoLiga"

    enum class Pantalla { CARGANDO, INICIO, NUEVA, LIGA, SOBRES, FABRICA, EDITOR, TEMPORADA, MESA }

    class Guardada(val id: String, val titulo: String, val etiqueta: String, val division: Int, val detalle: String)

    /** @param cara la de `Personalizacion.opcionDeCara` */
    class Quien(val id: Int, val nombre: String, val cara: String?)

    /** @param zona 1 sube, 3 lo juega por subir, -3 lo juega por no bajar, -1 baja, 2 campeon, 0 nada */
    class Fila(val quien: Quien, val puesto: Int, val jugados: Int, val ganados: Int, val empatados: Int, val perdidos: Int,
               val diferencia: String, val puntos: Int, val forma: List<Int>, val zona: Int)

    /** @param que lo que se juegan, si es de la promocion */
    class Partido(val f: Fixture, val que: String?, val casa: Quien, val fuera: Quien, val marcador: String?, val gana: Int, val favorito: String)

    class Mision(val m: LeagueMission, val texto: String, val premio: String, val ahora: Int, val meta: Int, val hecha: Boolean)

    class Noticia(val quien: Quien, val texto: String)

    /** Como acabo una temporada: la liga y el puesto. */
    class Puesto(val division: Int, val texto: String)

    class Monedero(val sobres: Int, val creditos: Int, val polvo: Int)

    class Foto(
        val id: String, val division: Int, val subtitulo: String, val dinero: Monedero, val paso: League.Step,
        val jornada: String, val tablas: List<List<Fila>>,
        /** Null si no juegas: en la promocion no estan todos.  Entonces [destino] dice como te has quedado. */
        val rival: Quien?, val destino: String?, val yo: Quien, val promocion: Boolean, val que: String?, val estilo: String, val pasado: String,
        val marcador: String?, val resultado: Int, val otros: List<Partido>, val misiones: List<Mision>,
        val sePuedeCambiar: Boolean, val temporada: Mision?, val noticias: List<Noticia>, val historial: String,
        val carrera: List<Puesto>, val problema: String?, val sinCartas: Boolean,
    )

    class Rival(val quien: Quien, val division: Int, val lineas: List<String>, val estilo: String, val titulos: String?,
                val carrera: List<Puesto>)

    class Expansion(val codigo: String, val nombre: String, val anyo: Int)

    class Abierto(val sobres: QuestBridge.Abierto, val resumen: String, val misiones: List<Mision>)

    class Carta(val c: PaperCard, val brief: CardBrief)

    class Mazo(val nombre: String, val detalle: String, val puesto: Boolean)

    /** @param cartas las que se ven; [total], las que hay: retratar las miles de una expansion entera se notaria */
    class Fabrica(val deshacer: Boolean, val cartas: List<Carta>, val total: Int, val cuantas: Map<PaperCard, Int>, val dinero: Monedero,
                  val sobran: Int, val sobranPolvo: Int, val commander: Boolean)

    /** @param promocion la final delante */
    class Temporada(val promocion: List<Partido>, val foto: Foto, val titulo: String, val vieja: Int, val nueva: Int, val campeon: Boolean, val puesto: String,
                    val veredicto: String, val premio: String, val tabla: List<Fila>,
                    /** Las que se pueden sumar la proxima temporada, y la elegida (decision 922). */
                    val nuevas: List<AscentBridge.Expansion>, val entra: AscentBridge.Expansion?)

    /** Un cuadro que contesta a algo que acabas de hacer. */
    class Cuadro(val titulo: String, val linea: String, val premio: String, val misiones: List<Mision>)

    var pantalla by mutableStateOf(Pantalla.CARGANDO)
    var ocupado by mutableStateOf(false)
        private set
    var guardadas by mutableStateOf<List<Guardada>>(emptyList())
    var foto by mutableStateOf<Foto?>(null)
    var rival by mutableStateOf<Rival?>(null)
    /** Titulo, y sus cartas con cuantas lleva de cada una. */
    var mazoAjeno by mutableStateOf<Pair<String, List<Pair<CardBrief, Int>>>?>(null)
    var mazos by mutableStateOf<List<Mazo>?>(null)
    var expansiones by mutableStateOf<List<Expansion>>(emptyList())
    var expansion by mutableStateOf<String?>(null)
    var abierto by mutableStateOf<Abierto?>(null)
    var fabrica by mutableStateOf<Fabrica?>(null)
    var queSale by mutableStateOf<QuestBridge.Contenido?>(null)
    var temporada by mutableStateOf<Temporada?>(null)
    var cuadro by mutableStateOf<Cuadro?>(null)

    /** Lo que se edita: el nombre del mazo, o null para uno nuevo. */
    var editando by mutableStateOf<String?>(null)
    private var queSeMira: Fixture? = null
    private var salido = false

    /** Solo desde el hilo del motor. */
    private var liga: League? = null

    // ------------------------------------------------------------------
    // Entrar
    // ------------------------------------------------------------------

    fun entrar(seguir: String?) {
        if (ocupado) return
        cuadro = null
        queSale = null
        pantalla = Pantalla.CARGANDO
        val mock = Pruebas.ligaMock
        Pruebas.ligaMock = null
        if (mock != null) probar(mock) else if (seguir != null) abrir(seguir) else inicio()
    }

    /** `neo.ligaMock` (ver [Pruebas.ligaMock]): "home", "end:3", "dayover:2:commander:bo3". */
    private fun probar(que: String) = hacer({
        val x = que.split(":")
        x.firstNotNullOfOrNull { it.toIntOrNull() }?.let { System.setProperty("neo.league.seasons", "$it") }
        System.setProperty("neo.league.commander", "" + ("commander" in x))
        System.setProperty("neo.league.bo3", "" + ("bo3" in x))
        // "d7" y "d8", la promocion, y "mio", que te toque jugarla; "w50", de cada cien partidos los que ganas.
        x.firstOrNull { it.matches(Regex("d\\d")) }?.let { System.setProperty("neo.league.day", it.drop(1)) }
        x.firstOrNull { it.matches(Regex("w\\d+")) }?.let { System.setProperty("neo.league.wins", it.drop(1)) }
        System.setProperty("neo.league.mine", "" + ("mio" in x))
        // "set-M10-ISD": solo esas expansiones.
        System.setProperty("neo.league.sets", x.firstOrNull { it.startsWith("set-") }?.replaceFirst('-', ':')?.replace('-', ',').orEmpty())
        LeagueMock.create(x[0]).let { liga = it; retratar(it) }
    }) { aLaLiga(it) }

    fun inicio() = hacer({ League.all().map { l ->
        Guardada(l.id(), l.title(), l.label(), l.division(), listOf(
            NeoText.get(if (l.isCommander) "league.kind.commander" else "league.kind.standard"),
            NeoText.get("league.season", l.seasonNumber()), jornadaDe(l), NeoText.get("league.position", l.position()),
        ).joinToString("  \u00b7  "))
    } }) {
        guardadas = it
        pantalla = Pantalla.INICIO
    }

    fun abrir(id: String) = hacer({ League.byId(id)?.let { liga = it; retratar(it) } }) { f ->
        if (f == null) inicio() else aLaLiga(f)
    }

    fun borrar(id: String) = hacer({ League.byId(id)?.delete() }) { inicio() }

    fun renombrar(id: String, nombre: String) = hacer({ League.byId(id)?.rename(nombre) }) { inicio() }

    private fun aLaLiga(f: Foto) {
        foto = f
        mazos = null
        rival = null
        abierto = null
        pantalla = Pantalla.LIGA
    }

    fun volverALaLiga() = conLiga({ retratar(it) }) { aLaLiga(it) }

    // ------------------------------------------------------------------
    // Una nueva
    // ------------------------------------------------------------------

    /** Lo que dan de si unas expansiones: el texto y si es un problema. */
    fun describir(spec: String, commander: Boolean, onListo: (String, Boolean) -> Unit) = suelto({
        val p = AscentPool.parse(spec)
        val mal = League.problem(p, commander)
        val cuantas = String.format(Locale.getDefault(), "%,d", p.spellCount())
        if (mal != null) {
            (if (mal.endsWith(".few")) NeoText.get("league.problem.few") else NeoText.get(mal)) to true
        } else if (p.isAll) {
            // Con todas no se cuentan: el pozo contesta el numero mas grande que hay.
            "" to false
        } else if (commander) {
            NeoText.get("league.setup.count.commander", cuantas, p.commanderCount()) to false
        } else {
            NeoText.get("league.setup.count", cuantas) to false
        }
    }) { onListo(it.first, it.second) }

    fun comandantes(spec: String, texto: String, cuantos: Int, onListo: (List<Carta>, Int) -> Unit) = suelto({
        val q = texto.trim().lowercase(Locale.ROOT)
        val todos = forge.neo.custom.CustomEverywhere.withCommanders(League.commanders(AscentPool.parse(spec))).filter { q.isEmpty() || seLlama(it, q) }
        todos.take(cuantos).map(::carta) to todos.size
    }) { onListo(it.first, it.second) }

    fun crear(spec: String, alMejorDeTres: Boolean, comandante: PaperCard?) = hacer({
        League.create(AscentPool.parse(spec), alMejorDeTres, comandante)?.let { liga = it; retratar(it) }
    }) { f ->
        if (f == null) decir(NeoText.get("league.setup.title"), NeoText.get("league.setup.failed")) else aLaLiga(f)
    }

    // ------------------------------------------------------------------
    // La jornada
    // ------------------------------------------------------------------

    fun simular(p: Partido) = conLiga({ it.simulate(p.f); retratar(it) }) { foto = it }

    fun cambiarMision(m: Mision) = conLiga({ it.swap(m.m); retratar(it) }) { foto = it }

    fun cerrarJornada() = conLiga({ l ->
        val hechas = l.closeDay().map(::mision)
        Triple(retratar(l), hechas, if (l.step() == League.Step.SEASON_OVER) final(l) else null)
    }) { (f, hechas, fin) ->
        aLaLiga(f)
        if (fin != null) {
            temporada = fin
            pantalla = Pantalla.TEMPORADA
        }
        celebrar(hechas)
    }

    fun verFinal() = conLiga({ final(it) }) {
        temporada = it
        pantalla = Pantalla.TEMPORADA
    }

    /** Lo que se puede retirar antes de empezar la temporada (decision 930), o null si no se pregunta nada. */
    var rotacion by mutableStateOf<RotacionBridge.Vista?>(null)

    /** Pregunta que se retira; si no hay nada que retirar, empieza la temporada sin mas. */
    fun preguntarYSeguir() = hacer({ liga?.let { RotacionBridge.deLaLiga(it) } }) {
        if (it == null) siguienteTemporada(emptySet()) else rotacion = it
    }

    fun siguienteTemporada(retirar: Set<String>) = conLiga({ l ->
        val nueva = l.nextSet()?.code?.takeIf { it !in retirar }
        l.nextSeason(retirar)
        nueva to retratar(l)
    }) { (nueva, f) ->
        rotacion = null
        if (expansion in retirar) expansion = null
        // Sus sobres, ya elegidos: es lo que se va a mirar.
        if (nueva != null) expansion = nueva
        aLaLiga(f)
    }

    /** Null, para dejarlo como esta. */
    fun sumarExpansion(codigo: String?) = conLiga({ l ->
        l.setNextSet(l.newSets().firstOrNull { it.code == codigo })
        final(l)
    }) { temporada = it }

    fun verRival(id: Int) = conLiga({ l ->
        val r = l.rival(id)
        val d = l.season().divisionOf(id)
        Rival(
            quien(l, id), d,
            listOfNotNull(
                NeoText.get("league.header", LeagueText.division(d)) + "  \u00b7  " +
                    NeoText.get("league.position.other", l.season().positionOf(id, LeagueSeason.DAYS)),
                r.commander().takeIf { it.isNotEmpty() }?.let {
                    NeoText.get("league.rival.commander", forge.util.CardTranslation.getTranslatedName(it))
                },
                pasado(r),
            ),
            LeagueText.style(r) + ". " + NeoText.get("league.style." + r.style().name + ".desc"),
            if (r.titles() > 0) NeoText.get("league.rival.titles", r.titles()) else null,
            carrera(r.career()),
        )
    }) { rival = it }

    fun verSuMazo(id: Int) = conLiga({ l ->
        val r = l.rival(id)
        l.deckOf(r)?.let { d ->
            NeoText.get("league.rival.deck.of", r.name()) to
                (d.commanders + d.main.toFlatList()).groupBy { it.name }.values.map { DeckLoader.retratarCarta(it[0]) to it.size }
        }
    }) { mazoAjeno = it }

    // ------------------------------------------------------------------
    // La mesa
    // ------------------------------------------------------------------

    fun jugar() = conLiga({ l ->
        val r = l.opponent()
        val mio = l.deck()
        val suyo = r?.let(l::deckOf)
        if (r == null || mio == null || suyo == null) null else Triple(l, r, mio to suyo)
    }) { x ->
        if (x == null) return@conLiga
        val (l, r, d) = x
        salido = false
        val tres = l.bestOfThree(l.myMatch())
        pantalla = Pantalla.MESA
        LigaMatch.jugar(LeagueSeating(l, r), l.format(), forge.neo.stats.StatsMode.LEAGUE, d.first, d.second, tres, onListo = ::arrancada) { m ->
            MatchHub.abandonar()
            // Sin nada que leer y habiendote ido tu, es una derrota; si lo ha roto el motor, se puede repetir.
            val como = m ?: if (salido) LeagueMatch.lost(0, tres) else null
            conLiga({ como?.let { c -> l.finish(c, d.first) } to retratar(it) }) { (p, f) ->
                aLaLiga(f)
                if (p != null && como != null) cuadro = Cuadro(
                    NeoText.get(if (como.won) "league.result.won" else if (como.drawn) "league.result.drawn" else "league.result.lost"),
                    NeoText.get("league.result.score", r.name(), como.yourGames, como.theirGames),
                    LeagueText.payout(p), p.missions().map(::mision),
                )
            }
        }
    }

    fun mirar(p: Partido) = conLiga({ l ->
        val casa = l.rival(p.f.home())
        val fuera = l.rival(p.f.away())
        val a = l.deckOf(casa)
        val b = l.deckOf(fuera)
        if (a == null || b == null) null else Triple(l, casa to fuera, a to b)
    }) { x ->
        if (x == null) return@conLiga
        val (l, r, d) = x
        queSeMira = p.f
        pantalla = Pantalla.MESA
        LigaMatch.mirar(LeagueSeating(l, r.first, r.second), l.format(), d.first, d.second, l.bestOfThree(p.f), ::arrancada)
    }

    private fun arrancada(fallo: String?) {
        if (fallo == null) return
        queSeMira = null
        MatchHub.abandonar()
        volverALaLiga()
        decir(NeoText.get("menu.league"), fallo)
    }

    /** El boton de salir de la mesa: rendirse en el tuyo, dejar de mirar en el de otros. */
    fun salirDeLaMesa() {
        val f = queSeMira
        if (f == null) {
            salido = true
            MatchHub.abandonar()
            return
        }
        queSeMira = null
        val como = LigaMatch.resultadoMirado()
        MatchHub.abandonar()
        conLiga({ l ->
            // A la mitad: acaba como habria acabado sin mirar, y asi no se puede
            // volver a sortear hasta que gane el que conviene.
            val hechas = if (como != null) l.watched(f, como.first, como.second).map(::mision) else emptyList()
            if (como == null) l.simulate(f)
            hechas to retratar(l)
        }) { (hechas, foto) ->
            aLaLiga(foto)
            celebrar(hechas)
        }
    }

    // ------------------------------------------------------------------
    // Las cartas
    // ------------------------------------------------------------------

    fun verSobres() = conLiga({ l ->
        val anyo = java.util.Calendar.getInstance()
        l.boosterSets().map { e -> Expansion(e.code, e.name, anyo.apply { time = e.date }.get(java.util.Calendar.YEAR)) } to retratar(l)
    }) { (e, f) ->
        expansiones = e
        foto = f
        if (e.none { it.codigo == expansion }) expansion = e.firstOrNull()?.codigo
        pantalla = Pantalla.SOBRES
    }

    /** Una expansion de la busqueda y, si sale por una carta, cual y cada cuantos sobres. */
    class EnSobre(val expansion: Expansion, val nota: String)

    /** Por el nombre de la expansion o por una carta que salga en su sobre (decision 953). */
    fun buscarSobres(texto: String, onListo: (List<EnSobre>) -> Unit) = suelto({
        val l = liga ?: return@suelto null
        val anyo = expansiones.associateBy { it.codigo }
        LeagueFinder.find(l.boosterSets(), texto).mapNotNull { h ->
            val e = anyo[h.set().code] ?: return@mapNotNull null
            EnSobre(e, h.card()?.let { c ->
                forge.util.CardTranslation.getTranslatedName(c.name) + "  \u00b7  " + NeoText.get("shop.odds.oneIn", h.oneIn())
            }.orEmpty())
        }
    }) { if (it != null) onListo(it) }

    /** Lo que puede tocar en un sobre de la elegida, con lo que ya tienes en ESTA liga (decision 921). */
    fun verQueSale() = conLiga({ l ->
        val tengo = HashMap<String, Int>()
        for (c in l.cards()) tengo.merge(c.key.name, c.value) { a, b -> a + b }
        l.boosterSets().firstOrNull { it.code == expansion }?.let { QuestBridge.contenidoDe(it, -1, false, tengo)?.copy(hayColector = false) }
    }) { queSale = it }

    fun comprar(cuantos: Int) = conLiga({ it.buyPacks(cuantos); retratar(it) }) { foto = it }

    fun abrirSobres(cuantos: Int) = conLiga({ l ->
        val e: CardEdition? = l.boosterSets().firstOrNull { it.code == expansion }
        val o = if (e == null) null else l.open(e, cuantos)
        if (o == null || o.cards().isEmpty()) null
        else {
            val vistas = HashSet<String>()
            Abierto(
                QuestBridge.Abierto("LIGA", 0, o.cards().map { DeckLoader.retratarCarta(it) },
                    o.cards().map { it.name in o.fresh() && vistas.add(it.name) }, 0, titulo = e!!.name),
                NeoText.get("league.opened", o.cards().size, o.fresh().size), o.missions().map(::mision),
            ) to retratar(l)
        }
    }) { x ->
        if (x != null) {
            abierto = x.first
            foto = x.second
        }
    }

    fun cerrarSobres() {
        val hechas = abierto?.misiones.orEmpty()
        abierto = null
        celebrar(hechas)
    }

    fun verFabrica() {
        fabrica = null
        pantalla = Pantalla.FABRICA
    }

    /** @param rareza null = todas; [colores] 0 = todos; [coste] -1 = cualquiera */
    fun buscarEnLaFabrica(deshacer: Boolean, texto: String, rareza: CardRarity?, colores: Int,
                          tipo: LeagueFinder.Kind, coste: Int, soloLasQueFaltan: Boolean,
                          cuantas: Int, onListo: () -> Unit) = suelto({
        val l = liga ?: return@suelto null
        fabricar(l, deshacer, texto, rareza, colores, tipo, coste, soloLasQueFaltan, cuantas)
    }) {
        if (it != null) fabrica = it
        onListo()
    }

    private fun fabricar(l: League, deshacer: Boolean, texto: String, rareza: CardRarity?, colores: Int,
                         tipo: LeagueFinder.Kind, coste: Int, faltan: Boolean,
                         caben: Int): Fabrica {
        val tengo = HashMap<String, Int>()
        for (e in l.cards()) tengo.merge(e.key.name, e.value, Int::plus)
        val vale = { c: PaperCard ->
            (rareza == null || c.rarity == rareza || rareza == CardRarity.Rare && c.rarity == CardRarity.Special) &&
                tipo.`is`(c) && LeagueFinder.costs(c, coste) &&
                (colores == 0 || c.rules.colorIdentity.color.toInt() and colores != 0) &&
                (deshacer || !faltan || c.name !in tengo)
        }
        val cuantas = HashMap<PaperCard, Int>()
        val cartas = if (deshacer) {
            val q = texto.trim().lowercase(Locale.ROOT)
            for (e in l.cards()) {
                val sobran = LeagueCraft.spare(l, e.key)
                if (sobran > 0 && vale(e.key) && (q.isEmpty() || seLlama(e.key, q))) cuantas[e.key] = sobran
            }
            cuantas.keys.sortedWith(compareByDescending<PaperCard> { LeagueCraft.gain(it.rarity) }.thenBy { it.name })
        } else {
            LeagueCraft.craftable(l, texto) { vale(it) }.onEach { c -> tengo[c.name]?.let { cuantas[c] = it } }
        }
        val extra = LeagueCraft.extras(l)
        return Fabrica(deshacer, cartas.take(caben).map(::carta), cartas.size, cuantas, dinero(l), extra[0], extra[1], l.isCommander)
    }

    /** Otra impresion de la elegida, [paso] mas alla (decision 943); [luego], con ella y su rotulo.  Con 0, la misma. */
    fun otraImpresion(c: PaperCard, paso: Int, luego: (Carta, String?) -> Unit) = suelto({
        val l = liga ?: return@suelto null
        val todas = LeagueCraft.printings(l, c)
        val otra = todas[Math.floorMod(todas.indexOf(c).coerceAtLeast(0) + paso, todas.size)]
        carta(otra) to if (todas.size > 1) LeagueCraft.printingLabel(todas, otra) else null
    }) { if (it != null) luego(it.first, it.second) }

    /** Fabricar una.  [luego], con las misiones ya celebradas. */
    fun hacerCarta(c: PaperCard, luego: () -> Unit) = conLiga({ l -> LeagueCraft.craft(l, c).orEmpty().map(::mision) }) {
        celebrar(it)
        luego()
    }

    /** Las marcadas, de golpe (decision 942). */
    fun deshacerMarcadas(marcas: LeagueMarks, luego: () -> Unit) {
        val copia = marcas.copy()
        conLiga({ copia.breakAll(it) }) {
            marcas.clear()
            luego()
        }
    }

    fun deshacerSobrantes(luego: () -> Unit) = conLiga({ LeagueCraft.breakExtras(it) }) { luego() }

    // ------------------------------------------------------------------
    // Tus mazos
    // ------------------------------------------------------------------

    fun verMazos() = conLiga(::leerMazos) { mazos = it }

    private fun leerMazos(l: League): List<Mazo> {
        val puesto = l.deck()?.name
        return l.decks().map { d: Deck ->
            Mazo(d.name, NeoText.get("league.decks.count", d.main.countAll() + d.commanders.size) +
                (if (d.name == puesto) "  \u00b7  " + NeoText.get("league.decks.active") else ""), d.name == puesto)
        }
    }

    fun usarMazo(nombre: String) = conLiga({ it.setDeck(nombre); retratar(it) }) { aLaLiga(it) }

    fun borrarMazo(nombre: String) = conLiga({ it.decks().delete(nombre); leerMazos(it) to retratar(it) }) { (m, f) ->
        mazos = m
        foto = f
    }

    fun montarSolo() = conLiga({ it.autoDeck() to retratar(it) }) { (bien, f) ->
        aLaLiga(f)
        if (!bien) decir(NeoText.get("league.decks.auto"), NeoText.get("league.decks.auto.failed"))
    }

    fun editar(nombre: String?) {
        editando = nombre
        mazos = null
        pantalla = Pantalla.EDITOR
    }

    fun abrirEditor(onListo: (DeckEditorBridge.Retrato) -> Unit) {
        val nombre = editando
        NeoThreads.onEngine {
            val l = liga ?: return@onEngine
            val base = NeoText.get("deck.myDeck")
            val libre = generateSequence(1) { it + 1 }.map { if (it == 1) base else "$base $it" }.first { !l.decks().contains(it) }
            DeckEditorBridge.abrirConContexto(LeagueDeckContext(l), l.format().gameType, nombre?.let { l.decks().get(it) }, libre, onListo)
        }
    }

    /** Lo que se acaba de guardar es con lo que se quiere jugar. */
    fun salirDelEditor(guardado: String?) = conLiga({ l ->
        if (guardado != null && l.decks().contains(guardado)) l.setDeck(guardado)
        retratar(l)
    }) { aLaLiga(it) }

    // ------------------------------------------------------------------
    // Retratar.  Solo en el hilo del motor
    // ------------------------------------------------------------------

    private fun retratar(l: League): Foto {
        val s = l.season()
        val dia = l.shownDay()
        val mio = l.myMatch()
        val r = l.opponent()
        val otros = s.day(l.division(), dia).filter { !it.has(LeagueSeason.YOU) }.map { partido(l, it) }
        return Foto(
            l.id(), l.division(), NeoText.get("league.season", l.seasonNumber()) + "  \u00b7  " + jornadaDe(l), dinero(l), l.step(),
            LeagueText.day(dia), (0 until LeagueSeason.DIVISIONS).map { tabla(l, it) },
            r?.let { quien(l, it.id) }, if (r == null) LeagueText.fate(l) else null, quien(l, LeagueSeason.YOU), dia >= LeagueSeason.DAYS,
            mio?.let(LeagueText::stake), r?.let(LeagueText::style).orEmpty(), r?.let(::pasado).orEmpty(),
            if (mio != null && mio.played()) "" + mio.gamesOf(LeagueSeason.YOU) + " - " + mio.gamesOf(r!!.id) else null,
            if (mio == null || !mio.played() || mio.winner() < 0) 0 else if (mio.winner() == LeagueSeason.YOU) 1 else -1,
            otros, l.openMissions().map(::mision), l.canSwap(), l.seasonMission()?.let(::mision),
            l.news().map { Noticia(quien(l, it.a()), LeagueText.news(l, it)) },
            NeoText.get("league.record.line", l.wins(), l.losses(), l.bestStreak()), carrera(l.career()),
            if (l.deck() == null) NeoText.get("league.deck.none") else l.deckProblem(), l.cards().isEmpty,
        )
    }

    /** Un partido de otros; al acabar la temporada, tambien puede ser el tuyo, que no tiene favorito. */
    private fun partido(l: League, f: Fixture): Partido {
        val pct = if (f.played() || f.has(LeagueSeason.YOU)) 50 else l.odds(f)
        return Partido(f, LeagueText.stake(f), quien(l, f.home()), quien(l, f.away()),
            if (f.played()) "" + f.homeGames() + " - " + f.awayGames() else null, if (f.playoff()) f.through() else f.winner(),
            NeoText.get("league.favourite", l.nameOf(if (pct >= 50) f.home() else f.away()), maxOf(pct, 100 - pct)))
    }

    private fun tabla(l: League, division: Int): List<Fila> {
        val s = l.season()
        val filas = s.table(division)
        // Sin jugar nadie, el orden no dice nada todavia.
        val empezada = filas.any { it.played > 0 }
        return filas.mapIndexed { i, r ->
            val puesto = i + 1
            Fila(
                quien(l, r.id), puesto, r.played, r.won, r.drawn, r.lost,
                (if (r.difference() > 0) "+" else "") + r.difference(), r.points(),
                s.calendarOf(r.id).filter { it.played() }.takeLast(5)
                    .map { if (it.winner() == r.id) 1 else if (it.winner() < 0) 0 else -1 },
                if (!empezada) 0 else when (s.zoneOf(division, puesto, r.id)) {
                    LeagueSeason.Zone.UP -> 1
                    LeagueSeason.Zone.PLAY_UP -> 3
                    LeagueSeason.Zone.PLAY_DOWN -> -3
                    LeagueSeason.Zone.DOWN -> -1
                    LeagueSeason.Zone.CHAMPION -> 2
                    else -> 0
                },
            )
        }
    }

    private fun final(l: League): Temporada {
        val e = l.lastEnd()
        val campeon = e.division() == LeagueSeason.DIVISIONS - 1 && e.position() == 1
        val que = if (campeon) "champion" else if (e.newDivision() > e.division()) "up"
            else if (e.newDivision() < e.division()) "down" else "stay"
        return Temporada(
            (LeagueSeason.ROUNDS - 1 downTo LeagueSeason.DAYS).flatMap { l.season().day(e.division(), it) }.map { partido(l, it) },
            retratar(l), NeoText.get("league.seasonEnd.title", e.season()), e.division(), e.newDivision(), campeon,
            NeoText.get("league.seasonEnd.place", e.position(), LeagueText.division(e.division())),
            NeoText.get("league.seasonEnd.$que", LeagueText.division(e.newDivision())), LeagueText.payout(e.prize()),
            tabla(l, e.division()),
            l.newSets().map(::nueva), l.nextSet()?.let(::nueva),
        )
    }

    private fun nueva(e: CardEdition) = AscentBridge.Expansion(e.code, e.name)

    private fun jornadaDe(l: League) = LeagueText.`when`(l)

    private fun quien(l: League, id: Int) = Quien(id, l.nameOf(id),
        if (id == LeagueSeason.YOU) Personalizacion.miCara() else "sprite:avatar:" + l.rival(id).face())

    private fun pasado(r: LeagueRival) = if (r.beatYou() + r.lostToYou() == 0) NeoText.get("league.past.none")
        else NeoText.get("league.past", r.lostToYou(), r.beatYou())

    private fun carrera(c: List<LeagueRival.Finish>) = c.takeLast(12).map { Puesto(it.division(), NeoText.get("league.place", it.position())) }

    private fun mision(m: LeagueMission) = Mision(m, LeagueText.mission(m), LeagueText.prize(m), minOf(m.goal(), m.progress()), m.goal(), m.done())

    private fun dinero(l: League) = Monedero(l.packs(), l.credits(), l.dust())

    private fun carta(c: PaperCard) = Carta(c, DeckLoader.retratarCarta(c))

    private fun seLlama(c: PaperCard, q: String) = c.name.lowercase(Locale.ROOT).contains(q) ||
        forge.util.CardTranslation.getTranslatedName(c.name).orEmpty().lowercase(Locale.ROOT).contains(q)

    // ------------------------------------------------------------------
    // El fontanero
    // ------------------------------------------------------------------

    private fun decir(titulo: String, texto: String) {
        cuadro = Cuadro(titulo, texto, "", emptyList())
    }

    private fun celebrar(hechas: List<Mision>) {
        if (hechas.isNotEmpty()) cuadro = Cuadro(NeoText.get("league.missions.done.title"), "", "", hechas)
    }

    private fun <T> conLiga(que: (League) -> T, luego: (T) -> Unit) = hacer({ liga?.let(que) }) { if (it != null) luego(it) }

    /** Una cosa cada vez: mientras, los botones no hacen nada. */
    private fun <T> hacer(que: () -> T, luego: (T) -> Unit) {
        if (ocupado) return
        ocupado = true
        NeoThreads.onEngine {
            val r = runCatching(que)
            NeoThreads.runLater {
                ocupado = false
                r.onSuccess(luego).onFailure {
                    Log.e(TAG, "la liga ha fallado", it)
                    if (pantalla == Pantalla.CARGANDO) pantalla = Pantalla.INICIO
                    decir(NeoText.get("menu.league"), it.javaClass.simpleName + ": " + it.message.orEmpty())
                }
            }
        }
    }

    /** Una consulta que no para nada: contar las cartas de unas expansiones, buscar. */
    private fun <T> suelto(que: () -> T, luego: (T) -> Unit) {
        NeoThreads.onEngine {
            val r = runCatching(que).onFailure { Log.e(TAG, "la consulta ha fallado", it) }
            NeoThreads.runLater { r.onSuccess(luego) }
        }
    }
}
