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
import forge.neo.quest.NeoQuest
import forge.neo.quest.NeoQuestCup
import forge.player.GamePlayerUtil
import java.util.EnumSet
import java.util.concurrent.atomic.AtomicBoolean

/**
 * EL TORNEO DE LA QUEST.  Ver DECISIONES 476.
 *
 * Las reglas (cuadro, entrada y premio segun tu nivel, guardarlo a medias, las
 * mesas que no son la tuya) viven enteras en `NeoQuestCup`, compartido con el
 * escritorio.  Aqui se leen para la pantalla y se **monta la partida**, como el
 * Coliseo (`ColosseumMatch`), porque `NeoQuestCupMatch` del PC lanza con
 * `NeoGame`, que es JavaFX.
 *
 * A diferencia del Coliseo, la entrada va con el TORNEO, no con la partida: si
 * la mesa no llega a empezar, el torneo sigue igual y se vuelve a intentar.
 * Salir a media partida es rendirse (`MatchHub.abandonar`), y cuenta como
 * perderla.
 */
object QuestCupMatch {

    private const val TAG = "NeoTorneo"

    /**
     * Una mesa del cuadro: sus nombres ("" = tu), quien la gano (-1 si aun no) y
     * si se puede mirar (decision 553: otra mesa de la ronda de ahora, aun sin
     * ganador).
     */
    data class Mesa(
        val nombres: List<String>,
        val ganador: Int,
        val mia: Boolean,
        val indice: Int = -1,
        val mirable: Boolean = false,
    )

    /** Lo que ensenya la pantalla del torneo. */
    data class Datos(
        val disponible: Boolean,
        val commander: Boolean = true,
        val etapa: NeoQuestCup.Stage = NeoQuestCup.Stage.OFFER,
        val nivel: String = "",
        val nivelRivales: String = "",
        val entrada: Int = 0,
        /** El premio en una frase, con los textos del jar. */
        val premio: String = "",
        val creditos: Long = 0,
        val llega: Boolean = false,
        val mazo: String? = null,
        val problemaMazo: String? = null,
        /** Las rondas: en cada una, sus mesas (vacia si aun no se ha llegado). */
        val rondas: List<List<Mesa>> = emptyList(),
        val ronda: Int = 0,
        val esFinal: Boolean = false,
        val campeon: String? = null,
        /** Las cartas a elegir del premio, si quedan. */
        val aElegir: List<CardBrief> = emptyList(),
        /** La ultima ronda se perdio por cerrar la app a mitad (decision 545). */
        val cerradaAMedias: Boolean = false,
        /** Hay otras mesas de la ronda que se pueden mirar (decision 553). */
        val hayMirables: Boolean = false,
    )

    private var eleccionesActuales: List<forge.item.PaperCard> = emptyList()

    fun datos(onListo: (Datos) -> Unit) {
        NeoThreads.onEngine {
            val d = runCatching { leer() }.getOrElse { t ->
                Log.e(TAG, "no se han podido leer los datos del torneo", t)
                Datos(disponible = false)
            }
            NeoThreads.runLater { onListo(d) }
        }
    }

    /** El premio en una frase, igual que el escritorio (`QuestCupScreen.prizeText`). */
    fun textoPremio(t: NeoQuestCup.Terms): String {
        val partes = ArrayList<String>()
        partes.add(NeoText.get("cup.prize.credits", t.prizeCredits))
        if (t.boosters > 0) partes.add(NeoText.get("cup.prize.boosters", t.boosters))
        if (t.collectors == 1) partes.add(NeoText.get("cup.prize.collector"))
        else if (t.collectors > 1) partes.add(NeoText.get("cup.prize.collectors", t.collectors))
        when (t.pick) {
            NeoQuestCup.PrizeCard.RARE -> partes.add(NeoText.get("cup.prize.rare"))
            NeoQuestCup.PrizeCard.MYTHIC -> partes.add(NeoText.get("cup.prize.mythic"))
            NeoQuestCup.PrizeCard.GAME_CHANGER -> partes.add(NeoText.get("cup.prize.gameChanger"))
            else -> {}
        }
        return partes.joinToString(" · ")
    }

    private fun nivel(d: forge.gamemodes.quest.QuestEventDifficulty) =
        NeoText.get("colosseum.tier." + d.name.lowercase())

    private fun leer(): Datos {
        if (!NeoQuestCup.available()) return Datos(disponible = false)
        // Si la app se cerro a mitad de una ronda, aqui se repite (decision 759,
        // como Slay the Spire; antes contaba como perdida, 545).  No con una
        // partida viva en este proceso.
        if (!enCurso.get() && !MatchHub.hayPartidaViva()) NeoQuestCup.settleInterrupted()
        val cerrada = NeoQuestCup.takeInterruptedNotice()
        val t = NeoQuestCup.terms()
        val nombres = NeoQuestCup.seatNames()
        fun nombre(s: Int) = if (s == 0) NeoText.get("cup.you") else nombres.getOrElse(s) { "?" }
        val mirables = NeoQuestCup.watchableTables()
        val rondaDeAhora = NeoQuestCup.round()
        val rondas = (0 until t.rounds()).map { r ->
            NeoQuestCup.groups(r).mapIndexed { g, mesa ->
                // La de una ronda cerrada, o la que has mirado en la de ahora.
                val gana = NeoQuestCup.tableWinner(r, g)
                Mesa(
                    mesa.map { nombre(it) }, if (gana == null) -1 else mesa.indexOf(gana), mesa.contains(0),
                    indice = g, mirable = r == rondaDeAhora && g in mirables,
                )
            }
        }
        val fin = NeoQuestCup.winnersOf(t.rounds() - 1)
        eleccionesActuales = NeoQuestCup.pendingChoices()
        return Datos(
            cerradaAMedias = cerrada,
            hayMirables = mirables.isNotEmpty(),
            disponible = true,
            commander = t.commander,
            etapa = NeoQuestCup.stage(),
            nivel = nivel(t.tier),
            nivelRivales = nivel(t.rivalTier()),
            entrada = t.fee,
            premio = textoPremio(t),
            creditos = NeoQuest.credits(),
            llega = NeoQuestCup.canAfford(),
            mazo = NeoQuest.currentDeck()?.name,
            problemaMazo = NeoQuestCup.deckProblem(),
            rondas = rondas,
            ronda = NeoQuestCup.round(),
            esFinal = NeoQuestCup.isFinal(),
            campeon = fin.firstOrNull()?.let { nombre(it) },
            aElegir = eleccionesActuales.mapNotNull { runCatching { DeckLoader.retratarCarta(it) }.getOrNull() },
        )
    }

    /** Pagar y montar el cuadro. */
    fun entrar(onListo: (Boolean) -> Unit) {
        NeoThreads.onEngine {
            val ok = runCatching { NeoQuestCup.pay() }.getOrDefault(false)
            NeoThreads.runLater { onListo(ok) }
        }
    }

    fun retirarse(onListo: () -> Unit) {
        NeoThreads.onEngine {
            runCatching { NeoQuestCup.withdraw() }
            NeoThreads.runLater { onListo() }
        }
    }

    /** Cerrar el torneo terminado: el siguiente se ofrece con tu nivel de ahora. */
    fun cerrar(onListo: () -> Unit) {
        NeoThreads.onEngine {
            runCatching { NeoQuestCup.dismiss() }
            NeoThreads.runLater { onListo() }
        }
    }

    /** Te quedas con la carta [indice] de las del premio. */
    fun elegir(indice: Int, onListo: () -> Unit) {
        NeoThreads.onEngine {
            // Elegida la carta, el torneo esta cobrado: se cierra solo (decision 484).
            val cogida = eleccionesActuales.getOrNull(indice)?.let { runCatching { NeoQuestCup.take(it) }.getOrDefault(false) } ?: false
            if (cogida) runCatching { NeoQuestCup.dismiss() }
            NeoThreads.runLater { onListo() }
        }
    }

    private val enCurso = AtomicBoolean(false)

    @Volatile
    private var cancelado = false

    /** Se ha salido de la mesa mientras se montaban los mazos: no se empieza. */
    fun cancelarSiArrancando() {
        cancelado = true
    }

    /**
     * Juega la partida que toca.
     *
     * @param onArrancada null si esta en marcha, o el motivo si no (el torneo sigue igual)
     * @param onFin el botin de siempre: pasar de ronda, quedar fuera, la final o el premio
     */
    fun jugar(onArrancada: (String?) -> Unit, onFin: (QuestMatch.Botin, Boolean) -> Unit) {
        if (!enCurso.compareAndSet(false, true)) {
            if (MatchHub.hayPartidaViva()) {
                Log.w(TAG, "segundo toque: ya hay una partida en marcha")
                return
            }
            Log.w(TAG, "cerrojo echado sin partida viva, se arranca de nuevo")
        }
        cancelado = false
        MatchHub.marcarArrancando(true)
        NeoThreads.onEngine {
            val problema = runCatching { NeoQuestCup.deckProblem() }.getOrNull()
            if (problema != null) {
                fallar(problema, onArrancada)
                return@onEngine
            }
            val gui = AndroidMatchUI()
            gui.modoStats = forge.neo.stats.StatsMode.QUEST
            // Si caes, se acaba: mirar a las IA no da nada (decision 582).
            gui.cerrarAlCaer = true
            try {
                val commander = NeoQuestCup.terms().commander
                val nombres = NeoQuestCup.rivalNames()
                val mazos = NeoQuestCup.rivalDecks()
                if (mazos.isEmpty() || mazos.size < nombres.size) {
                    throw IllegalStateException(NeoText.get("colosseum.noRivals"))
                }
                if (cancelado) {
                    Log.i(TAG, "se ha salido antes de empezar: el torneo sigue igual")
                    enCurso.set(false)
                    MatchHub.marcarArrancando(false)
                    return@onEngine
                }
                val mio = NeoQuest.currentDeck()
                    ?: throw IllegalStateException(NeoText.get("colosseum.noDeck"))
                val formato = if (commander) NeoFormat.COMMANDER else NeoFormat.ESTANDAR
                val tipo = if (commander) GameType.Commander else GameType.Constructed

                MatchLauncher.prepararAlJugador()
                val asientos = ArrayList<RegisteredPlayer>()
                asientos.add(formato.register(mio, mazos.size + 1).setPlayer(GamePlayerUtil.getGuiPlayer()))
                mazos.forEachIndexed { i, mazo ->
                    asientos.add(
                        formato.register(mazo, mazos.size + 1)
                            .setPlayer(GamePlayerUtil.createAiPlayer(nombres[i], ""))
                    )
                }
                val reglas = GameRules(tipo)
                reglas.gamesPerMatch = 1
                reglas.setAppliedVariants(EnumSet.of(tipo))

                val match = HostedMatch()
                MatchHub.asociar(match)
                match.setStartGameHook(SafeAi.hook(match, null))
                match.setOnMatchOver { terminar(gui, nombres, onFin) }

                AndroidGuiBase.setGuiGameFactory { gui }
                Log.i(TAG, "ronda " + (NeoQuestCup.round() + 1) + " contra " + nombres)
                // En disco ANTES de jugar: cerrar la app a mitad = ronda perdida (decision 545).
                NeoQuestCup.startPlaying()
                match.startMatch(reglas, EnumSet.of(tipo), asientos, asientos.first(), gui as IGuiGame?)

                MatchHub.marcarArrancando(false)
                NeoThreads.runLater { onArrancada(null) }
            } catch (t: Throwable) {
                Log.e(TAG, "la partida del torneo no arranco", t)
                runCatching { NeoQuestCup.crashed() }
                MatchHub.asociar(null)
                fallar(t.message ?: t.javaClass.simpleName, onArrancada)
            }
        }
    }

    /**
     * MIRAR otra mesa de la ronda entre IAs (decision 553, Discord 28-10-2026):
     * sus IAs juegan en la mesa de siempre y, si acaba con ganador, ese pasa de
     * ronda (`NeoQuestCup.recordWatched`).  Si se sale antes (`cancelarSiArrancando`,
     * que llama el Salir de la mesa), no se apunta nada: la mesa se resolvera al
     * azar como las que no se miran.  No toca la entrada ni tu partida.
     *
     * @param onFin al acabar con la mesa entera vista: de vuelta al torneo
     */
    fun mirar(indice: Int, onArrancada: (String?) -> Unit, onFin: () -> Unit) {
        if (!enCurso.compareAndSet(false, true)) {
            if (MatchHub.hayPartidaViva()) {
                Log.w(TAG, "segundo toque: ya hay una partida en marcha")
                return
            }
            Log.w(TAG, "cerrojo echado sin partida viva, se arranca de nuevo")
        }
        cancelado = false
        MatchHub.marcarArrancando(true)
        NeoThreads.onEngine {
            val gui = AndroidMatchUI()
            try {
                if (indice !in NeoQuestCup.watchableTables()) {
                    throw IllegalStateException(NeoText.get("cup.preparing"))
                }
                val asientosDelCuadro = NeoQuestCup.tableSeats(indice)
                val nombres = NeoQuestCup.tableNames(indice)
                val mazos = NeoQuestCup.tableDecks(indice)
                if (mazos.size < asientosDelCuadro.size) {
                    throw IllegalStateException(NeoText.get("colosseum.noRivals"))
                }
                if (cancelado) {
                    enCurso.set(false)
                    MatchHub.marcarArrancando(false)
                    return@onEngine
                }
                val commander = NeoQuestCup.terms().commander
                val formato = if (commander) NeoFormat.COMMANDER else NeoFormat.ESTANDAR
                val tipo = if (commander) GameType.Commander else GameType.Constructed
                val asientos = ArrayList<RegisteredPlayer>()
                mazos.forEachIndexed { i, mazo ->
                    asientos.add(
                        formato.register(mazo, mazos.size)
                            .setPlayer(GamePlayerUtil.createAiPlayer(nombres[i], ""))
                    )
                }
                val reglas = GameRules(tipo)
                reglas.gamesPerMatch = 1
                reglas.setAppliedVariants(EnumSet.of(tipo))

                val match = HostedMatch()
                MatchHub.asociar(match)
                match.setStartGameHook(SafeAi.hook(match, null))
                match.setOnMatchOver { terminarMirada(gui, indice, nombres, asientosDelCuadro, onFin) }

                // Sin humano, el motor pide la interfaz del espectador a IGuiBase.
                AndroidGuiBase.setGuiGameFactory { gui }
                Log.i(TAG, "se mira la mesa " + (indice + 1) + ": " + nombres)
                match.startMatch(reglas, null, asientos, null as RegisteredPlayer?, null as IGuiGame?)

                MatchHub.marcarArrancando(false)
                NeoThreads.runLater { onArrancada(null) }
            } catch (t: Throwable) {
                Log.e(TAG, "la mesa mirada no arranco", t)
                MatchHub.asociar(null)
                fallar(t.message ?: t.javaClass.simpleName, onArrancada)
            }
        }
    }

    private fun terminarMirada(
        gui: AndroidMatchUI,
        indice: Int,
        nombres: List<String>,
        asientosDelCuadro: List<Int>,
        onFin: () -> Unit,
    ) {
        NeoThreads.onEngine {
            val salido = cancelado
            if (!salido) {
                val vista = gui.vistaFinal ?: gui.gameView
                val ganador = runCatching { vista?.winningPlayerName.orEmpty() }.getOrDefault("")
                val i = nombres.indexOf(ganador)
                if (i >= 0) {
                    runCatching { NeoQuestCup.recordWatched(indice, asientosDelCuadro[i]) }
                } else {
                    Log.i(TAG, "la mesa " + (indice + 1) + " no ha acabado con ganador: se resolvera al azar")
                }
            }
            enCurso.set(false)
            // Si se salio a mitad, el jugador ya esta en otra pantalla.
            if (!salido) NeoThreads.runLater { onFin() }
        }
    }

    private fun fallar(motivo: String, onArrancada: (String?) -> Unit) {
        enCurso.set(false)
        MatchHub.marcarArrancando(false)
        NeoThreads.runLater { onArrancada(motivo) }
    }

    /** Quien ha ganado, y se apunta en el cuadro.  En el hilo del MOTOR (abre sobres y guarda). */
    private fun terminar(gui: AndroidMatchUI, nombres: List<String>, onFin: (QuestMatch.Botin, Boolean) -> Unit) {
        NeoThreads.onEngine {
            val vista = gui.vistaFinal ?: gui.gameView
            val yo = runCatching { GamePlayerUtil.getGuiPlayer().name.orEmpty() }.getOrDefault("")
            val ganador = runCatching { vista?.winningPlayerName.orEmpty() }.getOrDefault("")
            val ganado = ganador.isNotBlank() && ganador == yo
            val rival = nombres.joinToString(", ")
            val botin = runCatching {
                val r = NeoQuestCup.record(ganado)
                val lineas = ArrayList<String>()
                val cartas = ArrayList<CardBrief>()
                val nuevas = ArrayList<Boolean>()
                when (r?.stage) {
                    NeoQuestCup.Stage.CHAMPION -> {
                        lineas.add(NeoText.get("cup.wonTitle"))
                        r.prize?.let { p ->
                            lineas.add(NeoText.get("colosseum.noteCredits", p.credits))
                            if (p.choices.isNotEmpty()) lineas.add(NeoText.get("cup.notePick"))
                            for (o in p.packs) for (c in o.cards.orEmpty()) {
                                runCatching { DeckLoader.retratarCarta(c) }.getOrNull()?.let {
                                    cartas.add(it)
                                    nuevas.add(o.isNew(c))
                                }
                            }
                        }
                    }
                    NeoQuestCup.Stage.RUNNER_UP -> lineas.add(NeoText.get("cup.runnerUp", r.refunded))
                    NeoQuestCup.Stage.ELIMINATED -> lineas.add(NeoText.get("cup.eliminated"))
                    else -> lineas.add(
                        if (NeoQuestCup.isFinal()) NeoText.get("cup.advancedFinal")
                        else NeoText.get("cup.advanced", NeoQuestCup.round() + 1)
                    )
                }
                botinDe(ganado, rival, lineas, cartas, nuevas)
            }.getOrElse { t ->
                Log.e(TAG, "no se ha podido apuntar la partida del torneo", t)
                botinDe(ganado, rival, emptyList(), emptyList(), emptyList())
            }
            // Acabado y sin carta que elegir: se cierra solo (el botin ya lo
            // cuenta) y se vuelve al cuartel.  Si queda ronda o una carta del
            // premio por elegir, se vuelve al TORNEO, que es donde se hace
            // (Discord, 23-10-2026: "goes back to the main quest screen rather
            // than giving the rewards").  Decision 484.
            val alTorneo = runCatching {
                when (NeoQuestCup.stage()) {
                    NeoQuestCup.Stage.PLAYING -> true
                    NeoQuestCup.Stage.OFFER -> false
                    else -> if (NeoQuestCup.pendingChoices().isNotEmpty()) true else { NeoQuestCup.dismiss(); false }
                }
            }.getOrDefault(true)
            enCurso.set(false)
            Log.i(TAG, "terminada: ganada=" + ganado + " al torneo=" + alTorneo)
            NeoThreads.runLater { onFin(botin, alTorneo) }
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
}
