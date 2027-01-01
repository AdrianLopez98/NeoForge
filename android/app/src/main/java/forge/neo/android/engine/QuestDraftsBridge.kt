package forge.neo.android.engine

import android.util.Log
import forge.game.GameRules
import forge.game.GameType
import forge.gamemodes.match.HostedMatch
import forge.gamemodes.quest.QuestEventDraft
import forge.gui.interfaces.IGuiGame
import forge.item.PaperCard
import forge.model.FModel
import forge.neo.NeoText
import forge.neo.android.ui.CardBrief
import forge.neo.match.NeoFormat
import forge.neo.match.SafeAi
import forge.neo.quest.NeoQuest
import forge.neo.quest.NeoQuestDrafts
import forge.player.GamePlayerUtil
import java.util.EnumSet
import java.util.concurrent.atomic.AtomicBoolean

/**
 * LOS TORNEOS DE DRAFT DE LA QUEST.  Ver DECISIONES 351.
 *
 * Espejo del escritorio (`QuestTournamentScreen` + `NeoQuestDraftMatch`).  Toda
 * la logica vive en `NeoQuestDrafts`, compartido por el jar: que torneos hay,
 * entrar (cobra, abre los sobres), el cuadro, simular las partidas entre IA,
 * apuntar tus partidas, los premios por puesto y que cobrar cierre el torneo en
 * el acto.  Aqui solo se le da forma para Compose y se monta la partida.
 *
 * Las piezas de Android que ya existian se reutilizan tal cual: los picks son la
 * pantalla del draft de siempre (`LimitedBridge` sostiene el `NeoDraft`, que es el
 * mismo objeto), el mazo se monta en el editor con tu pool (`DraftDeckContext`) y
 * el al mejor de tres es el de los jefes de la Aventura (decision 313).
 *
 * Todo en el hilo del MOTOR: la Quest, los sobres y el cuadro no cruzan a Compose,
 * solo su retrato.
 */
object QuestDraftsBridge {

    private const val TAG = "NeoTorneo"

    /** Un torneo que se ofrece. */
    data class Ofrecido(
        val indice: Int,
        val titulo: String,
        val entrada: Int,
        val sobres: String,
        val llega: Boolean,
    )

    /** Un emparejamiento del cuadro, ya con nombres. */
    data class Emparejamiento(
        val ronda: Int,
        val nombreA: String,
        val nombreB: String,
        /** null = sin jugar; true = gano A; false = gano B. */
        val ganoA: Boolean?,
        val yoA: Boolean,
        val yoB: Boolean,
    ) {
        val conmigo: Boolean get() = yoA || yoB
    }

    /** Lo que pinta la pantalla de torneos. */
    data class Torneo(
        val etapa: NeoQuestDrafts.Stage,
        val creditos: Long,
        val fichas: Int,
        val formatos: List<String>,
        val ofrecidos: List<Ofrecido>,
        val victoriasPorTorneo: Int,
        val titulo: String = "",
        val sobres: String = "",
        val cartasEnMazo: Int = 0,
        val cartasEnPool: Int = 0,
        val problemaMazo: String? = null,
        val cuadro: List<Emparejamiento> = emptyList(),
        val ronda: Int = 0,
        val siguienteRival: String? = null,
        val puesto: Int = 4,
        val campeon: String? = null,
        val pool: List<CardBrief> = emptyList(),
    )

    /** El premio, al cobrar. */
    data class Premio(
        val puesto: Int,
        val empezado: Boolean,
        val titulo: String,
        val creditos: Int,
        val cartas: List<CardBrief>,
        val nuevas: List<Boolean>,
        val raras: List<CardBrief>,
        val ficha: Boolean,
        val commander: Boolean,
        /** La Quest despues de cobrar, para la cabecera de la pantalla de botin. */
        val creditosAhora: Long = 0,
        val nivel: Int = 0,
        val victorias: Int = 0,
        val derrotas: Int = 0,
    )

    // Lo que esta detras de los indices que ve Compose.  Solo en el hilo del motor.
    private var ofrecidosVivos: List<QuestEventDraft> = emptyList()
    private var formatosVivos: List<QuestEventDraft.QuestDraftFormat> = emptyList()
    private var rarasVivas: List<PaperCard> = emptyList()
    private var antesDeCobrar: Set<String> = emptySet()

    fun cargar(onListo: (Torneo?) -> Unit) {
        NeoThreads.onEngine {
            val t = runCatching { leer() }.getOrElse { e ->
                Log.e(TAG, "no se han podido leer los torneos", e)
                null
            }
            NeoThreads.runLater { onListo(t) }
        }
    }

    private fun leer(): Torneo? {
        if (!NeoQuest.isActive()) return null
        // Un torneo que se quedo a medias en otra version (o en el Forge de
        // siempre) se pone al dia antes de pintarlo, como en el escritorio.
        NeoQuestDrafts.catchUp()
        val etapa = NeoQuestDrafts.stage()
        val creditos = NeoQuest.credits()
        formatosVivos = NeoQuestDrafts.formats()
        val porTorneo = runCatching {
            FModel.getQuestPreferences().getPrefInt(
                forge.gamemodes.quest.data.QuestPreferences.QPref.WINS_NEW_DRAFT
            )
        }.getOrDefault(0)
        val base = Torneo(
            etapa = etapa,
            creditos = creditos,
            fichas = NeoQuestDrafts.tokens(),
            formatos = formatosVivos.map { it.toString() },
            ofrecidos = emptyList(),
            victoriasPorTorneo = porTorneo,
        )
        if (etapa == NeoQuestDrafts.Stage.NONE) {
            ofrecidosVivos = NeoQuestDrafts.offered()
            return base.copy(ofrecidos = ofrecidosVivos.mapIndexed { i, e ->
                Ofrecido(
                    indice = i,
                    titulo = e.title.orEmpty(),
                    entrada = e.entryFee,
                    sobres = NeoQuestDrafts.boosterNames(e).joinToString(" · "),
                    llega = NeoQuestDrafts.canAfford(e),
                )
            })
        }
        val actual = NeoQuestDrafts.current()
        val mazo = NeoQuestDrafts.myDeck()
        val cuadro = NeoQuestDrafts.bracket().map { p ->
            Emparejamiento(
                ronda = p.round,
                nombreA = nombreDe(p.a),
                nombreB = nombreDe(p.b),
                ganoA = p.winner?.let { it == p.a },
                yoA = QuestEventDraft.HUMAN == p.a,
                yoB = QuestEventDraft.HUMAN == p.b,
            )
        }
        val siguiente = NeoQuestDrafts.nextMatch()
        val fin = NeoQuestDrafts.bracket().lastOrNull()
        return base.copy(
            titulo = actual?.title.orEmpty(),
            sobres = actual?.let { NeoQuestDrafts.boosterSummary(it).joinToString("  ·  ") }.orEmpty(),
            cartasEnMazo = mazo?.main?.countAll() ?: 0,
            cartasEnPool = runCatching { NeoQuestDrafts.poolSize() }.getOrDefault(0),
            problemaMazo = NeoQuestDrafts.deckProblem(),
            cuadro = cuadro,
            ronda = siguiente?.round ?: 0,
            siguienteRival = siguiente?.rivalOfHuman()?.let { nombreDe(it) },
            puesto = actual?.playerPlacement ?: 4,
            campeon = fin?.winner?.let { nombreDe(it) },
            pool = if (etapa == NeoQuestDrafts.Stage.DECK) {
                mazo?.allCardsInASinglePool?.toFlatList().orEmpty().map { DeckLoader.retratarCarta(it) }
            } else emptyList(),
        )
    }

    private fun nombreDe(sid: String): String = when (sid) {
        QuestEventDraft.UNDETERMINED -> "…"
        else -> NeoQuestDrafts.nameOf(sid, runCatching { GamePlayerUtil.getGuiPlayer().name.orEmpty() }.getOrDefault(""))
    }

    /**
     * Entra: cobra, abre los sobres y le pasa el draft a `LimitedBridge`, que es
     * quien lleva la pantalla de picks.
     *
     * @param onListo el primer sobre, o null si no llega el dinero o no se abrio
     */
    fun entrar(indice: Int, onListo: (LimitedBridge.Sobre?) -> Unit) {
        NeoThreads.onEngine {
            val sobre = runCatching {
                val e = ofrecidosVivos.getOrNull(indice) ?: return@runCatching null
                val d = NeoQuestDrafts.enter(e) ?: return@runCatching null
                Log.i(TAG, "entrado en " + e.title + " (" + e.entryFee + " creditos)")
                LimitedBridge.empezarDraftExterno(d)
            }.getOrElse { t ->
                Log.e(TAG, "no se ha podido entrar en el torneo", t)
                null
            }
            NeoThreads.runLater { onListo(sobre) }
        }
    }

    /** Se acabaron los picks: el pool y los siete mazos rivales, a la Quest. */
    fun terminarDraft(onListo: () -> Unit) {
        NeoThreads.onEngine {
            runCatching {
                val d = LimitedBridge.soltarDraftExterno()
                if (d != null) NeoQuestDrafts.finishDraft(d)
            }.onFailure { Log.e(TAG, "no se ha podido cerrar el draft del torneo", it) }
            NeoThreads.runLater { onListo() }
        }
    }

    /** Abandonar a mitad del draft: se pierden los picks y se devuelve la entrada. */
    fun cancelarDraft(onListo: () -> Unit) {
        NeoThreads.onEngine {
            runCatching {
                LimitedBridge.soltarDraftExterno()
                NeoQuestDrafts.cancelDraft()
            }.onFailure { Log.e(TAG, "no se ha podido cancelar el draft", it) }
            NeoThreads.runLater { onListo() }
        }
    }

    /** El editor de siempre con tu pool del torneo (`DraftDeckContext`). */
    fun abrirEditor(onListo: (DeckEditorBridge.Retrato) -> Unit) {
        NeoThreads.onEngine {
            val mazo = NeoQuestDrafts.myDeck()
            val q = FModel.getQuest()
            if (mazo == null || q == null) {
                Log.w(TAG, "no hay mazo del torneo que editar")
                return@onEngine
            }
            DeckEditorBridge.abrirConContexto(
                contexto = forge.neo.draft.DraftDeckContext(
                    QuestEventDraft.DECK_NAME, q.draftDecks, false, Runnable { q.save() },
                ),
                gameType = GameType.Draft,
                deck = mazo,
                nombreNuevo = QuestEventDraft.DECK_NAME,
                onListo = onListo,
            )
        }
    }

    /** Empieza el torneo (con el mazo ya montado). */
    fun empezar(onListo: (Boolean) -> Unit) {
        NeoThreads.onEngine {
            val ok = runCatching { NeoQuestDrafts.start() }.getOrDefault(false)
            NeoThreads.runLater { onListo(ok) }
        }
    }

    /** Gasta una ficha: un torneo nuevo del formato elegido. */
    fun usarFicha(indice: Int, onListo: (Boolean) -> Unit) {
        NeoThreads.onEngine {
            val ok = runCatching {
                formatosVivos.getOrNull(indice)?.let { NeoQuestDrafts.spendToken(it) } ?: false
            }.getOrDefault(false)
            NeoThreads.runLater { onListo(ok) }
        }
    }

    /**
     * Cobra el premio y cierra el torneo EN EL ACTO (nunca se cobra dos veces).
     * Retirarse y abandonar pasan por aqui tambien.
     */
    fun cobrar(onListo: (Premio?) -> Unit) {
        NeoThreads.onEngine {
            val premio = runCatching {
                val e = NeoQuestDrafts.current()
                val titulo = e?.title.orEmpty()
                val empezado = e != null && e.isStarted
                antesDeCobrar = NeoQuest.engine().cards.cardpool.map { it.key.name }.toHashSet()
                val p = NeoQuestDrafts.collect() ?: return@runCatching null
                rarasVivas = p.rareChoices.orEmpty()
                Premio(
                    puesto = p.place,
                    empezado = empezado,
                    titulo = titulo,
                    creditos = p.credits,
                    cartas = p.cards.orEmpty().map { DeckLoader.retratarCarta(it) },
                    nuevas = p.cards.orEmpty().map { it.name !in antesDeCobrar },
                    raras = rarasVivas.map { DeckLoader.retratarCarta(it) },
                    ficha = p.token,
                    commander = NeoQuest.modalidad() == NeoQuest.Modalidad.COMMANDER,
                    creditosAhora = NeoQuest.credits(),
                    nivel = runCatching { NeoQuest.level() }.getOrDefault(0),
                    victorias = runCatching { NeoQuest.wins() }.getOrDefault(0),
                    derrotas = runCatching { NeoQuest.losses() }.getOrDefault(0),
                )
            }.getOrElse { t ->
                Log.e(TAG, "no se ha podido cobrar el torneo", t)
                null
            }
            NeoThreads.runLater { onListo(premio) }
        }
    }

    /** La rara elegida (1º y 2º), a la coleccion.  Devuelve si era nueva. */
    fun tomarRara(indice: Int, onListo: (Boolean) -> Unit) {
        NeoThreads.onEngine {
            val rara = rarasVivas.getOrNull(indice)
            val nueva = rara != null && rara.name !in antesDeCobrar
            runCatching { NeoQuestDrafts.takeRare(rara) }
                .onFailure { Log.e(TAG, "no se ha podido dar la rara", it) }
            rarasVivas = emptyList()
            NeoThreads.runLater { onListo(nueva) }
        }
    }

    // ------------------------------------------------------------------
    //  La partida
    // ------------------------------------------------------------------

    private val enCurso = AtomicBoolean(false)

    /**
     * La partida que toca, al mejor de tres, contra el rival del cuadro (con su
     * nombre y su cara).  Se apunta al acabar el PARTIDO: rendirse a mitad es
     * perderlo, como en Forge, aunque la ultima partida jugada la ganaras.
     *
     * @param onFin en el hilo de interfaz, con si has ganado; ya esta apuntado
     */
    fun jugar(onArrancada: (String?) -> Unit, onFin: (Boolean) -> Unit) {
        if (!enCurso.compareAndSet(false, true)) {
            if (MatchHub.hayPartidaViva()) return
        }
        MatchHub.marcarArrancando(true)
        NeoThreads.onEngine {
            val gui = AndroidMatchUI()
            gui.modoStats = forge.neo.stats.StatsMode.QUEST
            try {
                val p = NeoQuestDrafts.nextMatch() ?: throw IllegalStateException("no hay partida que jugar")
                val mio = NeoQuestDrafts.myDeck() ?: throw IllegalStateException("no hay mazo del torneo")
                val rival = p.rivalOfHuman() ?: throw IllegalStateException("no hay rival")
                val suyo = NeoQuestDrafts.deckOf(rival) ?: throw IllegalStateException("el rival no tiene mazo")
                val nombre = nombreDe(rival)

                MatchLauncher.prepararAlJugador()
                val asientos = listOf(
                    NeoFormat.DRAFT.register(mio, 2).setPlayer(GamePlayerUtil.getGuiPlayer()),
                    NeoFormat.DRAFT.register(suyo, 2)
                        .setPlayer(GamePlayerUtil.createAiPlayer(nombre, NeoQuestDrafts.iconOf(rival))),
                )
                val reglas = GameRules(GameType.Draft)
                // Al mejor de tres, como el torneo de Forge (`QuestDraftUtils`).
                reglas.gamesPerMatch = 3
                reglas.setAppliedVariants(EnumSet.of(GameType.Draft))

                val match = HostedMatch()
                MatchHub.asociar(match)
                match.setStartGameHook(SafeAi.hook(match, null))
                match.setOnMatchOver { terminar(match, onFin) }
                AndroidGuiBase.setGuiGameFactory { gui }
                Log.i(TAG, "ronda " + p.round + " contra " + nombre)
                match.startMatch(reglas, EnumSet.of(GameType.Draft), asientos, asientos.first(), gui as IGuiGame?)

                MatchHub.marcarArrancando(false)
                NeoThreads.runLater { onArrancada(null) }
            } catch (t: Throwable) {
                Log.e(TAG, "la partida del torneo no arranco", t)
                enCurso.set(false)
                MatchHub.asociar(null)
                MatchHub.marcarArrancando(false)
                NeoThreads.runLater { onArrancada(t.message ?: t.javaClass.simpleName) }
            }
        }
    }

    private fun terminar(match: HostedMatch, onFin: (Boolean) -> Unit) {
        NeoThreads.onEngine {
            val yo = runCatching { GamePlayerUtil.getGuiPlayer().name.orEmpty() }.getOrDefault("")
            // El ganador del PARTIDO, no de la ultima partida.
            val ganador = runCatching { match.match?.winner?.player?.name.orEmpty() }.getOrDefault("")
            val ganado = ganador.isNotBlank() && ganador == yo
            runCatching { NeoQuestDrafts.recordMatch(ganado) }
                .onFailure { Log.e(TAG, "no se ha podido apuntar la partida", it) }
            enCurso.set(false)
            Log.i(TAG, "partida del torneo: " + (if (ganado) "ganada" else "perdida"))
            NeoThreads.runLater { onFin(ganado) }
        }
    }

    /** "primero", "segundo"... en tu idioma. */
    fun palabraDePuesto(puesto: Int): String =
        NeoText.get("questDraft.place." + puesto.coerceIn(1, 4))
}
