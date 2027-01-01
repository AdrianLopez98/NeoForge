package forge.neo.android.engine

import android.util.Log
import forge.game.GameRules
import forge.game.GameType
import forge.game.player.RegisteredPlayer
import forge.gamemodes.match.HostedMatch
import forge.gui.interfaces.IGuiGame
import forge.neo.NeoText
import forge.neo.android.ui.CardBrief
import forge.neo.match.NeoFormat
import forge.neo.match.SafeAi
import forge.neo.quest.NeoColosseum
import forge.neo.quest.NeoQuest
import forge.player.GamePlayerUtil
import java.util.EnumSet
import java.util.concurrent.atomic.AtomicBoolean

/**
 * EL COLISEO DE LA QUEST DE COMMANDER.  Ver DECISIONES 349.
 *
 * Commander a cuatro: tu mazo de la Quest contra tres rivales con mazos buenos,
 * entrada cara y premio de creditos y un sobre de colector.  Las reglas (precio,
 * nivel de los rivales, quienes son, el premio, que la entrada se liquide UNA
 * vez) viven enteras en `NeoColosseum`, compartido con el escritorio: aqui solo
 * se **monta la partida**, igual que `AscentMatch`, porque `NeoColosseumMatch`
 * del PC lanza con `NeoGame`, que es JavaFX.
 *
 * La entrada se paga AL ENTRAR y se liquida al acabar: ganar (`win`), perder o
 * rendirse (`lose`), o no llegar a jugarse (`refund`: los mazos no salen, el
 * motor revienta al montarla, o se sale de la mesa mientras se montan).  Si el
 * motor se rompe a media partida y el match no acaba nunca, la entrada queda
 * pendiente y `NeoColosseum.pay` la devuelve la proxima vez, antes de cobrar.
 */
object ColosseumMatch {

    private const val TAG = "NeoColiseo"

    /** Lo que ensenya la pantalla del Coliseo antes de pagar. */
    data class Datos(
        val disponible: Boolean,
        val entrada: Int = 0,
        val premio: Int = 0,
        /** "medio", "dificil", "experto": de que nivel son los rivales. */
        val nivelRivales: String = "",
        val rivales: List<CardBrief> = emptyList(),
        val nombresRivales: List<String> = emptyList(),
        /** De que expansion es el sobre de colector, o null si no hay ninguna. */
        val edicionPremio: String? = null,
        /** El sobre del premio es de colector (dificil y experto) o normal: ver `NeoColosseum.collectorPrize`. */
        val colector: Boolean = true,
        val creditos: Long = 0,
        val llega: Boolean = false,
        val mazo: String? = null,
        val problemaMazo: String? = null,
    )

    /** Los datos del Coliseo, leidos en el hilo del motor (sortear rivales lee el pozo). */
    fun datos(onListo: (Datos) -> Unit) {
        NeoThreads.onEngine {
            val d = runCatching { leer() }.getOrElse { t ->
                Log.e(TAG, "no se han podido leer los datos del Coliseo", t)
                Datos(disponible = false)
            }
            NeoThreads.runLater { onListo(d) }
        }
    }

    private fun leer(): Datos {
        if (!NeoColosseum.available()) {
            return Datos(disponible = false)
        }
        val rivales = NeoColosseum.lineup()
        val edicion = NeoColosseum.prizeEdition()
        return Datos(
            disponible = true,
            entrada = NeoColosseum.fee(),
            premio = NeoColosseum.prizeCredits(),
            nivelRivales = NeoText.get("colosseum.tier." + NeoColosseum.rivalTier().name.lowercase()),
            rivales = rivales.map { DeckLoader.retratarCarta(it) },
            nombresRivales = rivales.map { forge.neo.card.CardText.nameOf(it) },
            edicionPremio = edicion?.name,
            colector = NeoColosseum.collectorPrize(),
            creditos = NeoQuest.credits(),
            llega = NeoColosseum.canAfford(),
            mazo = NeoQuest.currentDeck()?.name,
            problemaMazo = NeoColosseum.deckProblem(),
        )
    }

    private val enCurso = AtomicBoolean(false)

    /** Se ha salido de la mesa mientras se montaban los mazos: no se empieza. */
    @Volatile
    private var cancelado = false

    /**
     * Lo llama la mesa al salir.  Solo cuenta mientras se monta la partida (el
     * experto tarda): despues, salir es rendirse por `MatchHub.abandonar`.
     */
    fun cancelarSiArrancando() {
        cancelado = true
    }

    /**
     * Paga la entrada y juega.
     *
     * @param onArrancada en el hilo de interfaz: null si la partida esta en
     *   marcha, o el motivo si no (y entonces la entrada ya se ha devuelto)
     * @param onFin en el hilo de interfaz, con el premio o la derrota, para
     *   pintarlo con la pantalla de botin de siempre
     */
    fun jugar(onArrancada: (String?) -> Unit, onFin: (QuestMatch.Botin) -> Unit) {
        if (!enCurso.compareAndSet(false, true)) {
            // Un segundo toque con la partida ya en marcha (decision 266): la
            // mesa ya es la de esa partida.
            if (MatchHub.hayPartidaViva()) {
                Log.w(TAG, "segundo toque: ya hay una partida en marcha")
                return
            }
            Log.w(TAG, "cerrojo echado sin partida viva, se arranca de nuevo")
        }
        cancelado = false
        MatchHub.marcarArrancando(true)
        NeoThreads.onEngine {
            // El candado, ANTES de cobrar la entrada (decision 373): con un mazo
            // que no se puede jugar no se paga ni se juega.
            val problema = runCatching { NeoColosseum.deckProblem() }.getOrNull()
            if (problema != null) {
                fallar(problema, onArrancada)
                return@onEngine
            }
            val gui = AndroidMatchUI()
            gui.modoStats = forge.neo.stats.StatsMode.QUEST
            // Si caes, se acaba: mirar a las IA no da nada (decision 582).
            gui.cerrarAlCaer = true
            if (!NeoColosseum.pay()) {
                fallar(NeoText.get("colosseum.short", NeoColosseum.fee() - NeoQuest.credits()), onArrancada)
                return@onEngine
            }
            try {
                val mazos = NeoColosseum.buildDecks(NeoColosseum.lineup())
                if (mazos.size < NeoColosseum.RIVALS) {
                    throw IllegalStateException(NeoText.get("colosseum.noRivals"))
                }
                if (cancelado) {
                    // Se ha salido de la mesa mientras se montaban los mazos:
                    // una partida que nadie ve no se empieza, y no se ha jugado.
                    Log.i(TAG, "se ha salido antes de empezar: entrada devuelta")
                    NeoColosseum.refund()
                    enCurso.set(false)
                    MatchHub.marcarArrancando(false)
                    return@onEngine
                }
                val mio = NeoQuest.currentDeck()
                    ?: throw IllegalStateException(NeoText.get("colosseum.noDeck"))
                val nombres = mazos.map { nombreDelComandante(it) }

                MatchLauncher.prepararAlJugador()
                val asientos = ArrayList<RegisteredPlayer>()
                asientos.add(
                    NeoFormat.COMMANDER.register(mio, mazos.size + 1).setPlayer(GamePlayerUtil.getGuiPlayer())
                )
                mazos.forEachIndexed { i, mazo ->
                    // Cada rival con el nombre de su comandante, en tu idioma:
                    // en la mesa se sabe quien es quien, como en la pantalla.
                    asientos.add(
                        NeoFormat.COMMANDER.register(mazo, mazos.size + 1)
                            .setPlayer(GamePlayerUtil.createAiPlayer(nombres[i], ""))
                    )
                }

                val reglas = GameRules(GameType.Commander)
                reglas.gamesPerMatch = 1
                reglas.setAppliedVariants(EnumSet.of(GameType.Commander))

                forge.neo.match.ChaosOrbErrata.forFormat(null) // no es Old School: Chaos Orb del Oracle
                val match = HostedMatch()
                MatchHub.asociar(match)
                match.setStartGameHook(SafeAi.hook(match, null))
                match.setOnMatchOver { terminar(gui, nombres, onFin) }

                AndroidGuiBase.setGuiGameFactory { gui }
                Log.i(TAG, "contra " + nombres + " (nivel " + NeoColosseum.rivalTier() + ")")
                match.startMatch(reglas, EnumSet.of(GameType.Commander), asientos, asientos.first(), gui as IGuiGame?)

                MatchHub.marcarArrancando(false)
                NeoThreads.runLater { onArrancada(null) }
            } catch (t: Throwable) {
                Log.e(TAG, "el Coliseo no arranco", t)
                NeoColosseum.refund()
                MatchHub.asociar(null)
                fallar(t.message ?: t.javaClass.simpleName, onArrancada)
            }
        }
    }

    private fun fallar(motivo: String, onArrancada: (String?) -> Unit) {
        enCurso.set(false)
        MatchHub.marcarArrancando(false)
        NeoThreads.runLater { onArrancada(motivo) }
    }

    /**
     * Quien ha ganado, y se liquida la entrada.  En el hilo del MOTOR:
     * `onMatchOver` llega por el de interfaz, y cobrar abre un sobre y guarda
     * la Quest.
     */
    private fun terminar(gui: AndroidMatchUI, nombres: List<String>, onFin: (QuestMatch.Botin) -> Unit) {
        NeoThreads.onEngine {
            val vista = gui.vistaFinal ?: gui.gameView
            val yo = runCatching { GamePlayerUtil.getGuiPlayer().name.orEmpty() }.getOrDefault("")
            val ganador = runCatching { vista?.winningPlayerName.orEmpty() }.getOrDefault("")
            // Sin ganador (partida colgada o cerrada) no se regala nada.
            val ganado = ganador.isNotBlank() && ganador == yo
            val rival = nombres.joinToString(", ")
            val botin = runCatching {
                if (ganado) {
                    val premio = NeoColosseum.win()
                    val lineas = ArrayList<String>()
                    if (premio != null) {
                        lineas.add(NeoText.get("colosseum.noteCredits", premio.credits))
                    }
                    lineas.add(NeoText.get("colosseum.noteWin"))
                    val sobre = premio?.pack
                    if (sobre == null) {
                        lineas.add(NeoText.get(if (NeoColosseum.collectorPrize()) "colosseum.noteNoPack" else "colosseum.noteNoBooster"))
                    }
                    val cartas = sobre?.cards.orEmpty()
                    botinDe(true, rival, lineas, cartas.map { DeckLoader.retratarCarta(it) },
                        cartas.map { sobre?.isNew(it) == true })
                } else {
                    NeoColosseum.lose()
                    botinDe(false, rival, listOf(NeoText.get("colosseum.lostTitle"),
                        NeoText.get("colosseum.lostBody")), emptyList(), emptyList())
                }
            }.getOrElse { t ->
                Log.e(TAG, "no se ha podido liquidar el Coliseo", t)
                botinDe(ganado, rival, emptyList(), emptyList(), emptyList())
            }
            enCurso.set(false)
            Log.i(TAG, "terminado: ganado=" + ganado)
            NeoThreads.runLater { onFin(botin) }
        }
    }

    private fun botinDe(
        ganado: Boolean,
        rival: String,
        lineas: List<String>,
        cartas: List<CardBrief>,
        nuevas: List<Boolean>,
    ) = QuestMatch.Botin(
        ganado = ganado,
        rival = rival,
        lineas = lineas,
        cartas = cartas,
        nuevas = nuevas,
        creditos = runCatching { NeoQuest.credits() }.getOrDefault(0L),
        nivel = runCatching { NeoQuest.level() }.getOrDefault(0),
        victorias = runCatching { NeoQuest.wins() }.getOrDefault(0),
        derrotas = runCatching { NeoQuest.losses() }.getOrDefault(0),
    )

    private fun nombreDelComandante(mazo: forge.deck.Deck): String {
        val seccion = if (mazo.has(forge.deck.DeckSection.Commander)) mazo.get(forge.deck.DeckSection.Commander) else null
        val primera = seccion?.toFlatList()?.firstOrNull()
        return if (primera != null) forge.neo.card.CardText.nameOf(primera) else mazo.name.orEmpty()
    }
}
