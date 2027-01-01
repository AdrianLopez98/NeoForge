package forge.neo.android.engine

import android.util.Log
import forge.gamemodes.quest.QuestUtil
import forge.neo.android.ui.CardBrief
import forge.neo.android.ui.tr
import forge.neo.quest.NeoQuest
import forge.neo.quest.NeoQuestRewards
import java.util.concurrent.atomic.AtomicBoolean

/**
 * UN DUELO (O UN DESAFIO) DE LA AVENTURA.  Ver DECISIONES 30.
 *
 * A diferencia de `MatchLauncher`, aqui **no montamos el match**: lo monta
 * `QuestUtil.finishStartingGame()`, que es la misma llamada que usa la GUI
 * vieja y que hace bastante mas de lo que parece —
 *
 * - vidas segun la modalidad (20 en Estandar, 40 en Commander) **mas las
 *   mejoras del bazar** que hayas comprado;
 * - la variante `GameType.Commander` si la aventura es de Commander, con su
 *   asiento registrado como toca;
 * - las cartas que empiezan en la mesa: las tuyas del bazar y las del rival que
 *   traiga el duelo;
 * - la apuesta y la longitud del match segun tus preferencias.
 *
 * Reimplementarlo aqui seria copiar cuarenta lineas de reglas que ya existen y
 * que ademas cambian con cada actualizacion de Forge: exactamente lo que
 * prohibe la regla 2.2.  Es tambien lo que hace `NeoQuestMatch` en el
 * escritorio, y esta clase es su gemela — lo unico que cambia es **que interfaz
 * se le da** (`AndroidMatchUI` en vez de `NeoMatchUI`) y que aqui nadie se
 * bloquea esperando: en Android se contesta por callback.
 *
 * **Y vale igual para un DESAFIO.**  `QuestUtil.setEvent` recibe `QuestEvent`,
 * la clase padre, asi que un `QuestEventChallenge` entra por el mismo sitio: su
 * vida rara, su mazo fijo y las cartas que empiezan puestas las aplica
 * `finishStartingGame` sin que haya que decirle nada.  Los 37 desafios de Forge
 * no cuestan ni una linea de partida.
 */
object QuestMatch {

    /** Devolver el mazo original del rival si el duelo no llega a arrancar (decision 612). */
    @Volatile
    private var restaurarRivalSiFalla: Runnable? = null

    private const val TAG = "NeoQuest"

    /** Lo que te llevas del duelo, ya listo para pintar. */
    data class Botin(
        val ganado: Boolean,
        val rival: String,
        /** Las lineas que el motor queria contarte ("Has ganado 150 creditos"). */
        val lineas: List<String>,
        val cartas: List<CardBrief>,
        /** Cuales de esas no tenias.  Por posicion, en el mismo orden. */
        val nuevas: List<Boolean>,
        val creditos: Long,
        val nivel: Int,
        val victorias: Int,
        val derrotas: Int,
        /**
         * Cuales las ha dado el motor APARTE del sobre de premio - la rara al
         * azar y compania, que pueden ser de cualquier expansion.  Sin marcarlas
         * parecia que el sobre traia una carta de otra coleccion.  Por posicion.
         */
        val aparte: List<Boolean> = emptyList(),
        /**
         * Titulo y subtitulo propios (decision 351): el premio de un torneo no
         * es "Has ganado contra X" sino "Has ganado el torneo".  Null = los de
         * un duelo.
         */
        val titulo: String? = null,
        val subtitulo: String? = null,
        /**
         * Las cartas de verdad, por posicion (decision 387): para decir cuantas
         * tienes y venderlas desde el botin.  Vacio = no se ofrece (torneo,
         * Coliseo, la muestra).
         */
        val impresiones: List<forge.item.PaperCard> = emptyList(),
    ) {
        val cuantasNuevas: Int get() = nuevas.count { it }
        fun hayAlgo(): Boolean = cartas.isNotEmpty() || lineas.isNotEmpty()
    }

    /**
     * Quien esta jugando ahora mismo, para que no se solapen dos.
     *
     * Puede pasar de verdad: el boton del cuartel general sigue en pantalla
     * mientras la mesa se monta (la partida tarda un par de segundos en
     * arrancar) y un segundo toque lanzaria otro duelo encima del primero.
     */
    private val enCurso = AtomicBoolean(false)

    /**
     * Juega el duelo del indice que sea y avisa cuando se acabe.
     *
     * @param onArrancada se llama en el hilo de interfaz cuando la partida esta
     *   en marcha, o con el motivo si no arranco
     * @param onBotin se llama en el hilo de interfaz cuando el duelo termina y
     *   las recompensas ya estan aplicadas
     */
    fun jugar(
        indice: Int,
        esDesafio: Boolean,
        onArrancada: (String?) -> Unit,
        onBotin: (Botin) -> Unit,
    ) {
        if (!enCurso.compareAndSet(false, true)) {
            // UN SEGUNDO TOQUE CON EL DUELO YA EN MARCHA (decision 266, Discord:
            // *"seems like both the table and menu is starting at the same
            // time"*).  Antes se contestaba con un error, y quien llama, al
            // verlo, volvia al cuartel: sacaba al jugador de la mesa con la
            // partida arrancada detras - sonando, esperando su mulligan y sin
            // acabar nunca -, y como no acababa, el cerrojo no se soltaba y no
            // habia forma de jugar ningun otro duelo hasta cerrar el juego.  Ahora no se
            // contesta nada: quien llama ya ha puesto la mesa, y la mesa es la
            // de esa partida.
            if (MatchHub.hayPartidaViva()) {
                Log.w(TAG, "segundo duelo: ya hay uno en marcha, se queda en su mesa")
                return
            }
            // El cerrojo echado SIN partida detras: algo se fue sin soltarlo.
            // Se arranca de nuevo en vez de dejar el modo bloqueado.
            Log.w(TAG, "segundo duelo: cerrojo echado sin partida viva, se arranca de nuevo")
        }

        MatchHub.marcarArrancando(true)
        NeoThreads.onEngine {
            // EL CANDADO, aqui y no solo en el boton del cuartel (decision 373):
            // el motor no mira si tienes las cartas, asi que un mazo de la lista
            // de deseos que llegara hasta aqui se jugaba con cartas que no tienes.
            val problema = runCatching { NeoQuest.problemWith(NeoQuest.currentDeck()) }.getOrNull()
            if (problema != null) {
                enCurso.set(false)
                MatchHub.marcarArrancando(false)
                NeoThreads.runLater { onArrancada(problema) }
                return@onEngine
            }
            val gui = AndroidMatchUI()
            gui.modoStats = forge.neo.stats.StatsMode.QUEST
            val evento = QuestBridge.eventoDe(indice, esDesafio)
            if (evento == null) {
                enCurso.set(false)
                MatchHub.marcarArrancando(false)
                NeoThreads.runLater { onArrancada(tr("Ese rival ya no est\u00e1 disponible.")) }
                return@onEngine
            }
            val nombreRival = evento.title.orEmpty()

            // Gancho de prueba (ver `Pruebas`): deja al rival con 12 cartas
            // para que el duelo acabe en un par de minutos y se pueda
            // comprobar TODO lo que viene despues - cobrar, el sobre de
            // premio, el botin - sin jugar la partida a mano.  Apagado
            // siempre salvo que se pida por adb.
            if (Pruebas.rivalMinimo) {
                val duelo = evento as? forge.gamemodes.quest.QuestEventDuel
                if (duelo?.eventDeck != null) {
                    duelo.eventDeck = NeoQuest.tinyCopyOf(duelo.eventDeck)
                    Log.w(TAG, "GANCHO DE PRUEBA: " + nombreRival + " juega con 12 cartas")
                }
            }

            try {
                // El nombre del asiento humano, ANTES de sentarlo.  Si no,
                // `HostedMatch.startGame` lo pregunta a mitad del arranque - y
                // como aqui eso corre en el hilo de INTERFAZ (ver abajo), seria
                // un dialogo pidiendo una respuesta al hilo que tendria que
                // pintarlo: un cuelgue seguro.
                MatchLauncher.prepararAlJugador()

                AndroidGuiBase.setGuiGameFactory { gui }

                // Con las expansiones de la Quest marcadas (decision 612), el mazo
                // del rival convertido; el original vuelve al acabar el match.
                val restaurarRival = forge.neo.quest.QuestRivalSets.apply(evento)
                restaurarRivalSiFalla = restaurarRival

                // EL GANCHO, y es la pieza que hace posible todo esto.
                //
                // `finishStartingGame` pide el `HostedMatch` a `IGuiBase`, o sea
                // que la partida la construye el motor y nosotros no la vemos
                // pasar.  Aqui se intercepta para poder (a) asociarla al hub -
                // que es de donde sale el boton de salir - y (b) enterarse de
                // cuando termina el MATCH, que es cuando toca repartir el botin.
                AndroidGuiBase.setOnMatchCreated { creado ->
                    // Con la vida baja marcada (decision 427), otro match que
                    // la baja al arrancar: lo decide el jar (QuestLowLife).
                    val match = forge.neo.quest.QuestLowLife.replace(creado, evento)
                    MatchHub.asociar(match)
                    // La IA blindada, igual que en cualquier otra partida
                    // nuestra: un fallo suyo no puede llevarse el bucle de la
                    // partida - y aqui, ademas, un duelo perdido por un fallo
                    // nuestro se le anota al jugador como derrota.
                    match.setStartGameHook(forge.neo.match.SafeAi.hook(match, null))
                    match.setOnMatchOver {
                        restaurarRival.run()
                        repartir(gui, nombreRival, onBotin)
                    }
                    match
                }

                QuestUtil.setEvent(evento)
                // `canStartGame()` levantaria dialogos del motor si algo falla;
                // la legalidad del mazo ya se comprueba en el cuartel general,
                // asi que se entra directo a la parte que monta la partida.
                QuestUtil.finishStartingGame()

                Log.i(TAG, "duelo arrancado contra " + nombreRival)
                restaurarRivalSiFalla = null
                MatchHub.marcarArrancando(false)
                NeoThreads.runLater { onArrancada(null) }
            } catch (t: Throwable) {
                Log.e(TAG, "el duelo de la aventura no arranco", t)
                restaurarRivalSiFalla?.run()
                restaurarRivalSiFalla = null
                limpiar()
                MatchHub.asociar(null)
                MatchHub.marcarArrancando(false)
                NeoThreads.runLater {
                    onArrancada(t.javaClass.simpleName + ": " + (t.message ?: "sin mensaje"))
                }
            }
        }
    }

    /**
     * Aplica las recompensas y avisa.
     *
     * ⚠️ **En un hilo propio y no en el que llama.**  `onMatchOver` se dispara
     * desde `addNextGameDecision`, que corre en el hilo de INTERFAZ
     * (`FThreads.invokeInEdtNowOrLater`), y repartir un botin **se bloquea**:
     * `NeoQuestRewards.apply` espera a que termine el reparto y, si toca sobre
     * de premio, **te pregunta de que expansion lo quieres**.  Hacerlo ahi
     * seria pedirle una respuesta al hilo que tiene que pintar el dialogo.
     *
     * Tampoco en el hilo del MOTOR: ese es un ejecutor de un solo hilo y
     * bloquearlo mientras hay un dialogo abierto deja al resto del juego sin
     * poder hacer nada.
     */
    private fun repartir(gui: AndroidMatchUI, rival: String, onBotin: (Botin) -> Unit) {
        val hilo = Thread({
            val botin = runCatching { construirBotin(gui, rival) }.getOrElse { t ->
                Log.e(TAG, "el botin ha fallado", t)
                // Tambien a "Ultimos fallos" (decision 423): un Error de Java que
                // el movil no trae caia aqui y solo iba al registro del sistema,
                // asi que el jugador miraba "Ultimos fallos" y no habia nada.
                runCatching {
                    RegistroDeFallos.ensenyar(RegistroDeFallos.anotar(
                        RegistroDeFallos.Donde.PARTIDA,
                        "Quest: el reparto ha fallado: " + t + (t.stackTrace.firstOrNull()?.let { " @ $it" } ?: ""),
                    ))
                }
                Botin(false, rival, listOf(tr("No se han podido leer las recompensas.")), emptyList(), emptyList(), 0, 0, 0, 0)
            }
            limpiar()
            NeoThreads.runLater { onBotin(botin) }
        }, "neo-quest-botin")
        hilo.isDaemon = true
        hilo.start()
    }

    /**
     * Un botin de muestra, con las lineas y el tamanyo de uno de verdad (16
     * cartas, la mitad nuevas, una aparte).  Solo para `Pruebas.tomarBotinQuest`:
     * no reparte nada.
     */
    fun botinDeMuestra(): Botin {
        val nombres = listOf(
            "Ali from Cairo", "Sunken City", "Pearled Unicorn", "Energy Tap", "Sisters of the Flame",
            "Unstable Mutation", "Llanowar Elves", "Counterspell", "Lightning Bolt", "Serra Angel",
            "Giant Growth", "Dark Ritual", "Shivan Dragon", "Wrath of God", "Swords to Plowshares", "Forest",
        )
        val db = forge.model.FModel.getMagicDb().commonCards
        val cartas = nombres.mapNotNull { db.getCard(it) }
        return Botin(
            ganado = true,
            rival = "Enchantress",
            lineas = listOf(
                "Gameplay Results", "easy opponent: 25 credits.", "Bonus for previous wins: 0 credits.",
                "Won by turn 15! 5 credits.", "You have not lost once! 25 credits.", "In total: 55 credits.",
                "You've won a random rare.", "PRIZE PACK: 15 cards · 8 new",
            ),
            cartas = cartas.map { DeckLoader.retratarCarta(it) },
            nuevas = cartas.indices.map { it % 2 == 0 },
            aparte = cartas.indices.map { it == 0 },
            creditos = 155, nivel = 0, victorias = 1, derrotas = 0,
            // Con las cartas de verdad: "×N" y "Vender" contra tu coleccion (decision 387).
            impresiones = cartas,
        )
    }

    private fun construirBotin(gui: AndroidMatchUI, rival: String): Botin {
        // La vista GUARDADA, no `gameView`: al cerrar el match el motor la
        // suelta.  Ver `AndroidMatchUI.vistaFinal`.
        val vista = gui.vistaFinal ?: gui.gameView
        val antes = runCatching { NeoQuest.wins() + NeoQuest.losses() }.getOrDefault(-1)
        val premios = NeoQuestRewards.apply(vista)

        // QUE NO SE PIERDA SIN RASTRO (decision 374; Discord, 15-10-2026: "Android
        // Quest no rewards", dos jugadores, una Quest que no apuntaba ni victorias
        // ni derrotas).  Si el reparto falla, o si el duelo acaba y el marcador no
        // se mueve, va a "Ultimos fallos" con lo necesario para saber por que, y
        // sale en un aviso que no se cierra solo: es lo que hay que pedirles.
        runCatching {
            premios.failure?.let {
                RegistroDeFallos.ensenyar(RegistroDeFallos.anotar(RegistroDeFallos.Donde.PARTIDA, "Quest: " + it))
            }
            val despues = NeoQuest.wins() + NeoQuest.losses()
            if (antes >= 0 && despues == antes) {
                val nombre = NeoQuest.name().orEmpty()
                val fichero = java.io.File(forge.localinstance.properties.ForgeConstants.QUEST_SAVE_DIR, "$nombre.dat")
                val diagnostico = "Quest \"" + nombre + "\": el duelo ha acabado y el marcador no se ha movido (" +
                    NeoQuest.wins() + "-" + NeoQuest.losses() + "). vista=" + (vista != null) +
                    ", activa=" + NeoQuest.isActive() +
                    ", match terminado=" + runCatching { vista?.isMatchOver }.getOrNull() +
                    ", partidas=" + runCatching { vista?.numPlayedGamesInMatch }.getOrNull() +
                    ", fichero=" + fichero.exists() + (if (fichero.exists()) " (" + fichero.canWrite() + ")" else "") +
                    ", carpeta=" + forge.localinstance.properties.ForgeConstants.QUEST_SAVE_DIR
                RegistroDeFallos.ensenyar(RegistroDeFallos.anotar(RegistroDeFallos.Donde.PARTIDA, diagnostico))
            }
        }.onFailure { Log.e(TAG, "no se ha podido comprobar el marcador", it) }

        val cartas = premios.cards.orEmpty()
        val lineas = ArrayList<String>()
        lineas.addAll(premios.messages.orEmpty())
        // Y los avisos que el motor mando por `IGuiBase` - los LOGROS, que
        // llegan por `showImageDialog` y no por la vista de recompensas.  El
        // escritorio los recoge con `NeoGuiBase.drainNotices()`; aqui la lista
        // es la nuestra, porque su `IGuiBase` no se instancia jamas en Android.
        lineas.addAll(AndroidGuiBase.drenarAvisos())

        return Botin(
            ganado = premios.isWon,
            rival = rival,
            lineas = lineas,
            cartas = cartas.map { DeckLoader.retratarCarta(it) },
            nuevas = cartas.map { premios.isNew(it) },
            aparte = cartas.map { premios.isBonus(it) },
            creditos = runCatching { NeoQuest.credits() }.getOrDefault(0L),
            nivel = runCatching { NeoQuest.level() }.getOrDefault(0),
            victorias = runCatching { NeoQuest.wins() }.getOrDefault(0),
            derrotas = runCatching { NeoQuest.losses() }.getOrDefault(0),
            impresiones = cartas,
        )
    }

    private fun limpiar() {
        enCurso.set(false)
        AndroidGuiBase.setOnMatchCreated(null)
    }
}
