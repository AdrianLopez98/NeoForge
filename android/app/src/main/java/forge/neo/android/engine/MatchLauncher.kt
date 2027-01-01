package forge.neo.android.engine

import android.util.Log
import forge.deck.Deck
import forge.game.GameRules
import forge.game.player.RegisteredPlayer
import forge.gamemodes.match.HostedMatch
import forge.localinstance.properties.ForgePreferences
import forge.model.FModel
import forge.gui.interfaces.IGuiGame
import forge.neo.match.NeoFormat
import forge.player.GamePlayerUtil
import java.util.EnumSet

/**
 * MONTAR UNA PARTIDA Y ARRANCARLA.
 *
 * ---------------------------------------------------------------------------
 * ⚠️ PROVISIONAL A PROPOSITO.  Ver el plan del proyecto, paso 5.
 * ---------------------------------------------------------------------------
 *
 * Esto **duplica** las ~100 lineas con las que `NeoGame.play` monta un
 * `HostedMatch` en el escritorio, y duplicar es justo lo que la regla 2.2 del
 * las notas de diseño prohibe.  Se hace igualmente, y la razon esta escrita en el plan:
 * `NeoGame` usa `NeoMatchUI` 33 veces y `NeoMatchUI` arrastra las pantallas de
 * JavaFX, asi que reutilizarlo pide desacoplar el escritorio primero.
 *
 * > Bloquear "que se pueda jugar" detras de un refactor del otro proyecto es la
 * > forma mas segura de que no se juegue nunca.
 *
 * **En cuanto la mesa funcione, esto se sustituye por el camino (a):** sacar
 * `NeoMatchUI.Mode` a su fichero, meter una interfaz entre `NeoMatchUI` y las
 * pantallas, y llamar al `NeoGame` de verdad.  Mientras tanto, cada linea que
 * se copie aqui es deuda apuntada.
 */
object MatchLauncher {

    private const val TAG = "NeoMatch"

    /**
     * Arranca una partida DE `formato` en la que **juegan solo IAs** y nosotros
     * miramos.  Sigue existiendo despues del paso 6: mirar jugar a la IA es una
     * forma legitima de probar una carta rara sin arriesgar una partida.
     *
     * Es el hito del paso 3 del plan y el orden no es capricho: sin jugador
     * humano no hace falta ni un gesto, ni el hilo de entrada, ni `Ask` - solo
     * pintar - y aun asi se prueban la mesa, el reparto de alto, el combate y
     * la pila con datos reales.  Es el mismo orden que siguio el escritorio.
     *
     * @param mazos con que juega cada asiento.  Uno por jugador; dos asientos
     *   es lo razonable para mirar (cuatro en un emulador van a paso de tortuga).
     * @param formato decide vidas, zona de mando (si tiene) y reglas de
     *   construccion - lo pone `NeoFormat.register()`, no una regla de mas aqui.
     * @param onListo se llama en el hilo de interfaz cuando la partida esta en
     *   marcha, o con el fallo si no arranco.
     */
    fun observar(
        mazos: List<Deck>,
        formato: NeoFormat,
        perfilIA: String = "",
        planechase: Boolean = false,
        /** Archenemy: quien es el archienemigo, o null sin la variante. */
        archienemigo: forge.neo.match.Archenemy.Who? = null,
        /** Two-Headed Giant (decision 687): solo la partida normal lo enciende. */
        dosCabezas: Boolean = false,
        /** Tiny Leaders a 20 vidas (decision 890): solo la partida normal lo pasa. */
        tinyA20: Boolean = false,
        onListo: (String?) -> Unit,
    ) = montar(mazos, formato, false, perfilIA, null, onListo, planechase, archienemigo, dosCabezas = dosCabezas,
        tinyA20 = tinyA20)

    /**
     * Arranca una partida en la que **juegas tu** el primer asiento y la IA el
     * resto.  Es el paso 6 del plan.
     *
     * Lo unico que cambia respecto a mirar son dos lineas - quien se sienta en
     * el asiento 0 y a quien se le pasa la interfaz - y eso es exactamente lo
     * que enciende `hasLocalPlayers()`, que es de lo que cuelga todo lo demas:
     * el dialogo de elegir, los botones, la mano y los resaltados.
     */
    /**
     * @param perfilIA uno de los perfiles que trae Forge en `res/ai/`
     *   ("Cautious", "Default", "Reckless", "Experimental").  Vacio = el que
     *   tenga puesto la preferencia del motor.
     */
    /**
     * @param onFin si acabaste ganando, para los modos que llevan marcador.
     *   Se llama **una sola vez**, al cerrarse el match - que no es lo mismo
     *   que al acabarse la partida: ver `AndroidMatchUI.finishGame`.
     */
    fun jugar(
        mazos: List<Deck>,
        formato: NeoFormat,
        perfilIA: String = "",
        onFin: ((Boolean) -> Unit)? = null,
        /** Planechase (decision 264): solo la partida normal lo enciende. */
        planechase: Boolean = false,
        /** Archenemy: quien es el archienemigo, o null sin la variante. */
        archienemigo: forge.neo.match.Archenemy.Who? = null,
        /** "Agresividad de la IA contigo" (decision 398): solo la partida normal la pasa. */
        amable: Int = 0,
        /** Al mejor de cuantas (decision 431): 1, o 3 si se eligio en el panel de rivales. */
        partidas: Int = 1,
        /**
         * Quien monta los asientos cuando el formato no basta (decision 671):
         * el Commander Draft, `CommanderDraft.seating()` del jar, igual que el
         * escritorio.  null = el formato, como siempre.
         */
        asientos: forge.neo.match.NeoGame.Seating? = null,
        /**
         * La partida SUELTA del menu (decision 684): la unica en la que el menu
         * de la mesa ofrece el modo desarrollador.  Draft y sellado tambien
         * pasan por aqui, y no la ponen.
         */
        suelta: Boolean = false,
        /** Two-Headed Giant (decision 687): solo la partida normal lo enciende. */
        dosCabezas: Boolean = false,
        /** Tiny Leaders a 20 vidas (decision 890): solo la partida normal lo pasa. */
        tinyA20: Boolean = false,
        /** El modo de las estadisticas (decision 945) si no se deduce: la serie de sellados. */
        modoStats: String? = null,
        onListo: (String?) -> Unit,
    ) = montar(mazos, formato, true, perfilIA, onFin, onListo, planechase, archienemigo, amable, partidas, asientos, suelta, dosCabezas, tinyA20, modoStats)

    /**
     * MOMIR BASIC Y MOJHOSTO: el mazo se monta SOLO, asi que no hay pantalla
     * de mazos por medio.
     *
     * `GameType.autoGenerateDeck` hace el mazo - 60 tierras basicas y el avatar
     * - y de ahi para abajo es una partida normal.  Los rivales llevan **el
     * mismo** mazo generado, y es lo correcto aqui: en Momir la base de mana es
     * identica para todos por definicion, la partida la deciden las criaturas
     * que salgan al azar.  Es lo que hace el escritorio.
     *
     * El mazo se genera **en el hilo del motor**: `autoGenerateDeck` lee el
     * catalogo de cartas entero.
     */
    fun jugarAutoGenerado(
        formato: NeoFormat,
        rivales: Int,
        perfilIA: String = "",
        onListo: (String?) -> Unit,
    ) {
        NeoThreads.onEngine {
            val mazo = runCatching { formato.gameType.autoGenerateDeck(null) }.getOrNull()
            if (mazo == null) {
                NeoThreads.runLater { onListo(forge.neo.android.ui.tr("El motor no ha podido montar el mazo de {0}.", formato.label)) }
                return@onEngine
            }
            val asientos = List(1 + rivales.coerceAtLeast(1)) { mazo }
            NeoThreads.runLater { jugar(asientos, formato, perfilIA, null, suelta = true, onListo = onListo) }
        }
    }

    private fun montar(
        mazos: List<Deck>,
        formato: NeoFormat,
        conHumano: Boolean,
        perfilIA: String,
        onFin: ((Boolean) -> Unit)?,
        onListo: (String?) -> Unit,
        planechase: Boolean = false,
        archienemigo: forge.neo.match.Archenemy.Who? = null,
        amable: Int = 0,
        partidas: Int = 1,
        asientos: forge.neo.match.NeoGame.Seating? = null,
        suelta: Boolean = false,
        dosCabezas: Boolean = false,
        tinyA20: Boolean = false,
        modoStats: String? = null,
    ) {
        require(mazos.size >= 2) { "hacen falta al menos dos asientos" }
        // TWO-HEADED GIANT (decision 687; itch.io, 16-11-2026): el de Forge,
        // `forge.neo.match.TwoHeadedGiant` del jar, el mismo que el
        // escritorio.  A cuatro, equipos de dos en dos por asiento (tu y el
        // rival 1 contra 2 y 3) y las vidas de `forVariants` (30, o 60 en
        // Commander).  Turno, vida, veneno y dano de comandante compartidos
        // los hace el motor.  Va SOLO: sin Planechase, sin Archenemy y sin los
        // equipos del panel, como en el lobby de Forge.
        val con2hg = dosCabezas && asientos == null &&
            forge.neo.match.TwoHeadedGiant.applies(true, formato.gameType, mazos.size - 1)
        // ARCHENEMY (11-10-2026), como Planechase: `forge.neo.match.Archenemy`
        // del jar, el mismo que el escritorio.  Decide quien lo es, le da su
        // mazo de esquemas y sus vidas, y arma los equipos.
        val conArchi = !con2hg && archienemigo != null && forge.neo.match.Archenemy.appliesTo(formato.gameType)
        val variantesBase: EnumSet<forge.game.GameType> =
            if (formato.isCommanderStyle()) EnumSet.of(formato.gameType)
            else EnumSet.noneOf(forge.game.GameType::class.java)
        val variantesArchi = if (conArchi) forge.neo.match.Archenemy.variants(variantesBase, archienemigo) else variantesBase
        val villano = forge.neo.match.Archenemy.pickVillain(mazos.size)
        // PLANECHASE (decision 264): el motor lo trae entero; aqui solo se le
        // da a cada asiento su mazo planar y se enciende la variante.  Es
        // `forge.neo.match.Planechase` del jar, el mismo que el escritorio.
        val conPlanos = !con2hg && planechase && forge.neo.match.Planechase.appliesTo(formato.gameType)
        // UN MAZO PARA TODOS (decision 282): uno por partida, repartido entre
        // los asientos sin repetir planos.  El primer mazo (el tuyo) pone sus
        // planos si trae los suficientes.  Ver `Planechase.Shared` del jar.
        val mazoUnico = if (conPlanos && runCatching { forge.neo.NeoSettings.planechaseShared() }.getOrDefault(false))
            forge.neo.match.Planechase.Shared(mazos.size, mazos.firstOrNull()) else null
        // EQUIPOS (decision 605; Discord, 01-11-2026: *"group opponents just
        // like in the original Forge, so that 1v3 and 2v2 matches become
        // possible"*).  Los del escritorio: `NeoTeams` y el mismo ajuste por
        // formato.  Solo el numero de equipo en cada asiento, como
        // `GameLobby.startGame`; el resto (no atacar al aliado, "cada oponente",
        // ganar cuando queda un equipo) lo hace el motor.  Con Archenemy los
        // equipos los pone la variante, y un reparto que no se puede jugar
        // (todos en el mismo) se queda en todos contra todos.
        // La Horda con aliados (decision 837) pone sus equipos ella: supervivientes contra la Horda.
        val equipos: IntArray? = if (con2hg || conArchi || mazos.size < 3 || asientos is forge.neo.horde.HordeBattle) null else runCatching {
            forge.neo.match.NeoTeams.fromSetting(forge.neo.NeoSettings.teams(formato), mazos.size - 1)
        }.getOrNull()?.takeIf {
            !forge.neo.match.NeoTeams.isFreeForAll(it) && forge.neo.match.NeoTeams.isEnoughTeams(it)
        }

        MatchHub.marcarArrancando(true)
        NeoThreads.onEngine {
            try {
                val gui = AndroidMatchUI()
                if (conHumano) {
                    gui.modoStats = modoStats ?: forge.neo.stats.StatsMode.of(asientos, null, formato)
                    gui.formatoStats = formato
                    gui.mazoStats = mazos.first()
                }
                // Chaos Orb con la errata de Old School, solo en Old School (ChaosOrbErrata del jar).
                forge.neo.match.ChaosOrbErrata.forFormat(formato)
                val match = HostedMatch()
                // El modo desarrollador (decision 684): solo esta, y solo jugando tu.
                MatchHub.marcarSuelta(if (suelta && conHumano) match else null)
                MatchHub.asociar(match)

                if (conHumano) prepararAlJugador()
                Rivales.nuevaPartida()

                // HOT SEAT (decision 221): los rivales que juega una persona en
                // este aparato.  Solo en una partida normal (perfil "por
                // rival"): los demas modos sientan a sus rivales a su manera.
                val personas = ArrayList<forge.game.player.RegisteredPlayer>()
                val jugadores = mazos.mapIndexed { i, mazo ->
                    // `register` pone las vidas y - si el formato tiene
                    // comandante - la zona de mando que le tocan: Commander
                    // son 40, Estandar 20, Brawl 25, cada uno con su
                    // RegisteredPlayer.  Reimplementarlo seria inventar
                    // reglas: de eso ya sabe `NeoFormat`/`RegisteredPlayer`.
                    var asiento = when {
                        // El asiento i es el i de la lista: el equipo va por posicion.
                        con2hg -> forge.neo.match.TwoHeadedGiant.seat(
                            mazo, mazos.size, forge.neo.match.TwoHeadedGiant.variants(formato.gameType), i,
                        )
                        asientos == null -> formato.register(mazo, mazos.size)
                        i == 0 && conHumano -> asientos.human(mazo, mazos.size)
                        else -> asientos.opponent(i, mazo, mazos.size)
                    }
                    if (conArchi) {
                        asiento = forge.neo.match.Archenemy.seat(
                            asiento, mazo, mazos.size, variantesArchi, archienemigo,
                            forge.neo.match.Archenemy.isArchenemy(archienemigo, i, villano),
                        )
                    }
                    // Despues de Archenemy, que vuelve a montar el asiento.
                    asiento = forge.neo.match.TinyLife.seat(asiento, formato, tinyA20)
                    if (conPlanos) {
                        if (mazoUnico != null) mazoUnico.seat(asiento, i)
                        else forge.neo.match.Planechase.seat(asiento)
                    }
                    if (equipos != null && i < equipos.size) asiento.setTeamNumber(equipos[i])
                    if (conHumano && i == 0) {
                        // El MISMO LobbyPlayer de siempre (es un singleton del
                        // motor: el jugador de esta instalacion, al que se le
                        // apuntan los logros), pero con el nombre ya puesto.
                        asiento.setPlayer(GamePlayerUtil.getGuiPlayer())
                    } else if (i == 0) {
                        // MIRANDO: tu mazo lo juega una IA.  Lleva tu nombre y
                        // la IA general, y no le quita a nadie su sitio: el
                        // rival 0 sigue siendo el primero de enfrente, igual
                        // que cuando juegas tu (decision 197).
                        asiento.setPlayer(
                            GamePlayerUtil.createAiPlayer(
                                nombreDelJugador(), 0,
                                runCatching {
                                    forge.neo.look.RivalSetup.resolve(perfilIA, -1, java.util.Random())
                                }.getOrDefault(""),
                            )
                        )
                    } else if (conHumano &&
                        forge.neo.look.RivalSetup.isPerRival(perfilIA) &&
                        runCatching { forge.neo.look.RivalSetup.isHuman(i - 1) }.getOrDefault(false)
                    ) {
                        asiento.setPlayer(Rivales.sentarPersona(i - 1)).also { personas.add(it) }
                    } else {
                        // EL PERFIL DE IA es lo unico que separa un rival
                        // cauto de uno agresivo, y lo trae Forge hecho en
                        // `res/ai/`.  Con la cadena vacia, `createAiPlayer`
                        // usa el de la preferencia del motor.  Su nombre, su
                        // cara y su IA propia salen de `Rivales` (decision
                        // 197): el rival 0 es el primero que no eres tu.
                        // Con su mazo, para el nombre de la partida (decision
                        // 588); mirando, el de siempre, como el PC.
                        // Quien monta los asientos puede traer ya quien se
                        // sienta: los rivales del draft con su nombre
                        // (decision 695).  Si no, el de siempre.
                        val propio = runCatching { asientos?.player(i - 1, perfilIA) }.getOrNull()
                        asiento.setPlayer(propio ?: Rivales.sentar(i - 1, perfilIA, if (conHumano) mazo else null))
                    }
                }
                // Gancho de prueba (ver `Pruebas`): las IAs empiezan con 1
                // vida, para llegar al CAMINO DE LA VICTORIA en un par de
                // minutos en vez de en veinte.  Es lo que hace comprobable todo
                // lo que cuelga de ganar - el marcador de un sellado, el botin
                // de un duelo - que es justo donde vive lo que falla en
                // silencio.  Se toca SU ASIENTO y no su mazo: el `Deck` puede
                // ser un preconstruido compartido, y recortarlo lo dejaria roto
                // para el resto de la sesion.
                if (Pruebas.rivalMinimo) {
                    jugadores.forEachIndexed { i, asiento ->
                        if (!conHumano || i != 0) asiento.startingLife = 1
                    }
                    Log.w(TAG, "GANCHO DE PRUEBA: las IAs empiezan con 1 vida")
                }

                val asientoHumano = if (conHumano) jugadores.first() else null

                val reglas = GameRules(asientos?.gameType() ?: formato.gameType)
                // AL MEJOR DE 3 (decision 431, Discord 19-10-2026): solo si se
                // eligio y solo jugando tu - mirando, nadie contesta entre
                // partida y partida.  El motor juega el partido entero y pide
                // el banquillo antes de cada partida donde el formato lo admite.
                // Y al mejor de 5 (decision 605): gana el primero que llega a 3
                // (`GameRules.getGamesToWinMatch`).
                reglas.gamesPerMatch = if (conHumano && (partidas == 3 || partidas == 5)) partidas else 1

                // LA IA HACE TRAMPAS AL BARAJAR, si el ajuste lo pide.
                //
                // Es el mismo interruptor que `UI_ENABLE_AI_CHEATS` de Forge y
                // solo afecta a `AiProps.CHEAT_WITH_MANA_ON_SHUFFLE`: no es
                // "mejorar la IA" - eso queda fuera del proyecto (seccion 1) -
                // sino encender algo que Forge ya trae hecho.  Apagado de
                // fabrica, igual que en Forge.
                runCatching {
                    reglas.setAllowCheatShuffle(
                        forge.neo.NeoSettings.getBool(
                            forge.neo.NeoSettings.AI_CHEAT_SHUFFLE, false,
                        )
                    )
                }

                // JUGAR POR APUESTA.  Solo afecta a los ~30 scripts viejos con
                // una habilidad de ante de verdad; para las otras 33.000 cartas
                // no cambia nada.  Apagado de fabrica **y con razon**: es un
                // mecanismo que PIERDE cartas del mazo, y eso no se enciende
                // sin que el jugador lo pida.
                runCatching {
                    val ante = forge.neo.NeoSettings.getBool(forge.neo.NeoSettings.ANTE, false)
                    reglas.setPlayForAnte(ante)
                    reglas.setMatchAnteRarity(
                        ante && forge.neo.NeoSettings.getBool(
                            forge.neo.NeoSettings.ANTE_MATCH_RARITY, false,
                        )
                    )
                }

                // ---- ESTO ES LO QUE HACE QUE COMMANDER SEA COMMANDER (Y BRAWL, BRAWL) ----
                //
                // El GameType del constructor NO basta.  Media docena de reglas
                // del motor preguntan por game.getRules().hasAppliedVariant(),
                // que lee un conjunto APARTE que empieza vacio.  Sin rellenarlo
                // se pierden, entre otras:
                //
                //   - CR 903.9a: devolver el comandante a la zona de mando desde
                //     el cementerio o el exilio.  Sin esto no se pregunta NUNCA
                //     y el comandante se queda fuera para siempre.
                //   - Perder por 21 de danyo de comandante.
                //
                // Solo hace falta en los formatos CON comandante - Estandar no
                // tiene zona de mando que devolver a nadie, y aplicar la
                // variante igualmente no rompe nada pero tampoco dice nada.
                // Lo pone el lobby de Forge y tambien su runner sin interfaz,
                // SimulateMatch, con exactamente esta linea.  El escritorio lo
                // tiene documentado en NeoGame tras pasarlo por alto.
                if (formato.isCommanderStyle()) {
                    reglas.setAppliedVariants(EnumSet.of(formato.gameType))
                }
                // Con asientos propios (Commander Draft), sus variantes: sin
                // ellas no habria reglas de Commander (decision 671).
                if (asientos != null) {
                    reglas.setAppliedVariants(asientos.variants())
                    // La Horda: sus cartas se lanzan solas, el aviso sobra (819).
                    if (!asientos.warnsAboutAICards()) reglas.setWarnAboutAICards(false)
                }
                if (conPlanos || conArchi) {
                    reglas.setAppliedVariants(
                        if (conPlanos) forge.neo.match.Planechase.variants(variantesArchi) else variantesArchi
                    )
                }
                // Two-Headed Giant (decision 687): la variante en las reglas es
                // lo que enciende el turno compartido en el motor.
                if (con2hg) reglas.setAppliedVariants(forge.neo.match.TwoHeadedGiant.variants(formato.gameType))

                // "Agresividad de la IA contigo" (decision 398): SOLO en una
                // partida de Commander que juegas tu.  Cualquier otra que pase
                // por aqui la deja en Normal; y al acabar, se desarma.
                forge.neo.match.FriendlyAttacks.arm(
                    if (conHumano && formato == forge.neo.match.NeoFormat.COMMANDER) amable else 0
                )

                match.setOnMatchOver {
                    forge.neo.match.FriendlyAttacks.disarm()
                    Log.i(TAG, "match terminado")
                    // El record del mazo (decision 873): lo que ha pasado lo
                    // dice el jar, y lo apunta MainActivity, que sabe si es un
                    // "Reiniciar" a medias.
                    ultimaSuelta = null
                    if (suelta && conHumano) runCatching {
                        val yo = jugadores.first()
                        forge.neo.deck.DeckRecord.outcome(match.match, yo)?.let {
                            ultimaSuelta = Suelta(it, forge.neo.match.NeoGame.conceded(match.match, yo))
                        }
                    }
                    if (onFin != null) contarComoAcabo(gui, onFin)
                }

                // LA IA, BLINDADA.  No es una comodidad: si una decision suya
                // revienta - y el escritorio tiene documentado un NPE real
                // dentro de `AiBlockController` - la excepcion sube por
                // `PhaseHandler.mainGameLoop`, o sea que **se lleva el bucle de
                // la partida entero**.  A partir de ahi no hay prioridad, ni
                // fases, ni forma de conceder: una mesa muerta con el boton de
                // salir sin efecto.
                //
                // `SafeAi` envuelve el controlador de cada IA: si una decision
                // falla, esa IA se salta ESA decision (no ataca, no bloquea) en
                // vez de tirar la partida.  Peor IA durante un instante, y una
                // partida entera de diferencia.  Es del escritorio y se
                // referencia tal cual.
                match.setStartGameHook(forge.neo.match.SafeAi.hook(match, null))

                // Sin jugadores humanos, HostedMatch.startGame() registra el
                // espectador el solo: pide una GUI a IGuiBase.getNewGuiGame().
                // Solo hay que decirle cual devolver.  Con humano tambien se
                // deja puesta: no estorba y hay caminos del motor que la piden.
                AndroidGuiBase.setGuiGameFactory { gui }

                // El cast hace falta: hay dos sobrecargas de startMatch que
                // encajan con null y sin el no compila.
                if (personas.isNotEmpty() && asientoHumano != null) {
                    // Varias personas, UNA interfaz: el motor la agrupa y abre
                    // UNA mesa con todos los asientos (HostedMatch,
                    // playersPerGui).  Con una por asiento habria dos mesas.
                    val guis = LinkedHashMap<forge.game.player.RegisteredPlayer, IGuiGame>()
                    guis[asientoHumano] = gui
                    for (p in personas) guis[p] = gui
                    match.startMatch(reglas, null, jugadores, guis, null)
                } else {
                    match.startMatch(
                        reglas, null, jugadores,
                        asientoHumano,
                        (if (conHumano) gui else null) as IGuiGame?,
                    )
                }

                Log.i(
                    TAG,
                    "partida arrancada con " + jugadores.size + " asientos" +
                        (if (conHumano) ", uno humano" else ", solo IA") +
                        ", IA " + perfilIA.ifBlank { "(por defecto)" }.replace("neo:perRival:", "por rival, general ")
                )
                MatchHub.marcarArrancando(false)
                NeoThreads.runLater { onListo(null) }
            } catch (t: Throwable) {
                Log.e(TAG, "la partida no arranco", t)
                MatchHub.asociar(null)
                MatchHub.marcarArrancando(false)
                NeoThreads.runLater {
                    onListo(t.javaClass.simpleName + ": " + (t.message ?: "sin mensaje"))
                }
            }
        }
    }

    /**
     * SI GANASTE.
     *
     * Se lee de `vistaFinal` y no de `gameView`, que para cuando el match se
     * cierra ya se ha soltado (`afterGameEnd`) - es la misma trampa que
     * documenta `AndroidMatchUI.vistaFinal` y que en la Aventura se llevaba el
     * botin por delante.
     *
     * **Sin ganador se da por NO ganada.** Una partida que se cuelga o que se
     * cierra a medias no regala una victoria: en un modo con marcador, inventar
     * una es peor que perder una.
     */
    /** Como acabo la ultima partida suelta, o null si no cuenta (empate, varias personas). */
    data class Suelta(val ganada: Boolean, val rendida: Boolean)

    @Volatile
    var ultimaSuelta: Suelta? = null
        private set

    private fun contarComoAcabo(gui: AndroidMatchUI, onFin: (Boolean) -> Unit) {
        NeoThreads.onEngine {
            val yo = runCatching { GamePlayerUtil.getGuiPlayer().name.orEmpty() }.getOrDefault("")
            val ganador = runCatching {
                (gui.vistaFinal ?: gui.gameView)?.winningPlayerName.orEmpty()
            }.getOrDefault("")
            // Por equipos (decision 605) cuenta tambien si gana tu lado.
            val vista = gui.vistaFinal ?: gui.gameView
            val ganado = (ganador.isNotBlank() && ganador == yo) || gui.ganaMiLado(vista)
            Log.i(TAG, "resultado: ganador=[" + ganador + "] yo=[" + yo + "] -> " + ganado)
            NeoThreads.runLater { onFin(ganado) }
        }
    }

    /**
     * PONERLE NOMBRE AL JUGADOR, y hacerlo ANTES de sentarlo.
     *
     * Dos cosas que no se ven leyendo la firma de `getGuiPlayer()`:
     *
     * 1. Devuelve un **singleton** que nace llamandose "Human" y **nunca lee la
     *    preferencia**.  Quien le pone el nombre de verdad es la sobrecarga de
     *    cuatro argumentos, que en el escritorio la llama el lobby - una
     *    pantalla que aqui no existe.
     * 2. `HostedMatch.startGame` pregunta el nombre si la preferencia esta en
     *    blanco, pero lo hace **despues** de crear los jugadores.  O sea que en
     *    la primerisima partida el asiento ya se ha creado sin nombre: la barra
     *    sale vacia y el motor escribe *"Turn: 2 ()"*.
     *
     * Asi que se hace aqui, en orden: se pregunta (si hace falta) y luego se le
     * pone al `LobbyPlayer`.  Corre en el hilo del motor, que es el unico desde
     * el que se puede esperar una respuesta del dialogo.
     */
    internal fun prepararAlJugador() {
        val prefs = FModel.getPreferences()
        val yo = GamePlayerUtil.getGuiPlayer()
        // ⚠️ AQUI SE LLAMABA A `GamePlayerUtil.setPlayerName()`, Y SE HA
        // QUITADO (21-09-2026).
        //
        // Era el flujo de primera vez de Forge, y lo que hacia de verdad era
        // abrir un dialogo **en ingles** (`"Personalize Forge Gameplay"`, sin
        // traducir en ningun idioma) **en mitad del arranque de tu primera
        // partida** - visto en el emulador entrando al primer combate de una
        // run de Ascenso, con el teclado tapando el campo.  El escritorio no lo
        // llama nunca: lee su propio ajuste (`NeoLook.playerName`) y si esta
        // vacio se queda con el nombre por defecto.  Aqui se hace igual, y el
        // nombre se pone donde se ponen las cosas que se eligen: en Ajustes.
        // ⚠️ NO se cae en `yo.name`, y eso no es un descuido: el singleton de
        // Forge **nace llamandose "Human"**, asi que esa rama daba siempre un
        // nombre y nunca llegaba al de verdad.  Ver [nombreDelJugador].
        val nombre = nombreDelJugador()
        GamePlayerUtil.getGuiPlayer(nombre, yo.avatarIndex, yo.sleeveIndex, true)
        Log.i(TAG, "asiento humano: " + nombre)
    }

    /**
     * COMO TE LLAMAS, con el mismo ajuste que el escritorio.
     *
     * Vacio nunca: un nombre en blanco es lo que dispara el dialogo de primera
     * vez de Forge (ver [asegurarNombreDeJugador]).
     */
    internal fun nombreDelJugador(): String =
        runCatching { forge.neo.look.NeoLook.playerName() }.getOrDefault("")
            .ifBlank {
                runCatching {
                    FModel.getPreferences().getPref(ForgePreferences.FPref.PLAYER_NAME).orEmpty()
                }.getOrDefault("")
            }
            .ifBlank { "Jugador" }

    /**
     * **QUE EL MOTOR NO TE PREGUNTE EL NOMBRE NUNCA.**
     *
     * Se llama una vez, en el arranque, y escribe `FPref.PLAYER_NAME` si esta
     * en blanco.  Parece redundante con [prepararAlJugador] y no lo es, por dos
     * motivos que costaron encontrar (21-09-2026):
     *
     * 1. **`getGuiPlayer(nombre, ..., writePref = true)` solo escribe la
     *    preferencia si el nombre CAMBIA** respecto al del singleton, y el
     *    singleton nace llamandose `"Human"`.  O sea que con la preferencia en
     *    blanco y el nombre resuelto a "Human", no se escribia nada - la
     *    preferencia seguia vacia y `HostedMatch.startGame` abria igual el
     *    dialogo *"Personalize Forge Gameplay"*, **en ingles y en mitad de tu
     *    primera partida**.  Quitar nuestra llamada a `setPlayerName()` no
     *    bastaba: la de Forge sigue ahi y es la que hay que desarmar.
     * 2. **No todas las partidas pasan por [prepararAlJugador]**.  El duelo del
     *    modo Aventura lo monta `DuelScene` (la copia sombra), dentro de Forge,
     *    y de ahi no controlamos el orden.  En el arranque si.
     */
    fun asegurarNombreDeJugador() {
        runCatching {
            val prefs = FModel.getPreferences()
            if (prefs.getPref(ForgePreferences.FPref.PLAYER_NAME).isNullOrBlank()) {
                prefs.setPref(ForgePreferences.FPref.PLAYER_NAME, nombreDelJugador())
                prefs.save()
                Log.i(TAG, "nombre del jugador puesto: " + nombreDelJugador())
            }
        }
    }

}
