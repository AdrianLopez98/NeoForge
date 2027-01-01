package forge.neo.android.engine

import android.util.Log
import forge.game.GameRules
import forge.game.GameType
import forge.gamemodes.match.HostedMatch
import forge.gui.interfaces.IGuiGame
import forge.neo.ascent.AscentBattle
import forge.neo.ascent.AscentRun
import forge.neo.match.SafeAi
import forge.player.GamePlayerUtil
import java.util.concurrent.atomic.AtomicBoolean

/**
 * EL DUELO DE UN NODO DE ASCENSO.  Ver DECISIONES 31.
 *
 * Aqui **no vive ni una regla de dificultad**.  Contra quien juegas, con cuanta
 * vida sale cada uno, que caracter tiene la IA, cuantas tierras trae puestas el
 * rival y que reliquias lleva lo decide entero `AscentBattle.plan(run, nodo)`,
 * que es donde la curva del modo esta escrita, medida y comprobada
 * (`ascentcheck` la recorre sin abrir una ventana).  Esta clase solo **monta la
 * partida** con lo que ese plan dice.
 *
 * ## Por que no se reutiliza `AscentBattle.fight`
 *
 * Porque ese metodo lanza la partida con `NeoGame.play`, que es JavaFX del
 * escritorio.  Todo lo demas de `AscentBattle` - el plan y los **asientos**
 * (`humanSeat`, `opponentSeat`) - es puro y se usa tal cual, que es justo la
 * parte donde equivocarse no da ningun error:
 *
 * > `forVariants` PISA la vida (pone 40 en Commander), asi que
 * > `setStartingLife` va **despues**.  Es la trampa que haria que la vida no se
 * > arrastrara nunca entre nodos - el modo entero colgando de una linea que no
 * > se queja.
 *
 * Por eso los asientos se piden a `AscentBattle` y no se construyen aqui.
 *
 * ## Y el nodo se marca superado al GANARLO, no al entrar
 *
 * Es la unica forma de hacer trampa que tendria el modo: entrar en un nodo, ver
 * que la partida va mal y cerrar el juego para que al volver el nodo siga ahi
 * pero con otra mano.  Lo decide quien llama ([Resultado.ganado]), no esta
 * clase.
 */
object AscentMatch {

    private const val TAG = "NeoAscenso"

    /** Como acabo el nodo. */
    data class Resultado(
        /** Si ganaste el duelo. */
        val ganado: Boolean,
        /**
         * Si la run sigue: hay que **ganar** Y salir con vidas.
         *
         * ⚠️ Ganar y sobrevivir no son lo mismo, y confundirlos rompe el modo
         * en las dos direcciones: se puede perder una partida de Magic con
         * vidas de sobra (te quedas sin biblioteca) y entonces mirar solo la
         * vida daria la run por viva despues de haberla perdido.
         */
        val viva: Boolean,
        val vida: Int,
        /**
         * Perdiste, pero el ESCUDO te ha salvado y se ha roto
         * (`AscentRelics.SHIELD`): el nodo cuenta como pasado y SIN premio.
         * `viva` es true y `ganado`, false.
         */
        val escudo: Boolean = false,
    )

    private val enCurso = AtomicBoolean(false)

    /** Si hay un combate de Ascenso en marcha en este proceso (decision 545). */
    fun enMarcha(): Boolean = enCurso.get()

    fun jugar(
        fila: Int,
        columna: Int,
        onArrancada: (String?) -> Unit,
        onFin: (Resultado) -> Unit,
    ) {
        if (!enCurso.compareAndSet(false, true)) {
            // UN SEGUNDO TOQUE CON EL COMBATE YA EN MARCHA (decision 266, Discord:
            // *"seems like both the table and menu is starting at the same
            // time"*).  Antes se contestaba con un error, y quien llama, al
            // verlo, volvia al mapa: sacaba al jugador de la mesa con la
            // partida arrancada detras - sonando, esperando su mulligan y sin
            // acabar nunca -, y como no acababa, el cerrojo no se soltaba y no
            // habia forma de jugar ningun otro combate hasta cerrar el juego.  Ahora no se
            // contesta nada: quien llama ya ha puesto la mesa, y la mesa es la
            // de esa partida.
            if (MatchHub.hayPartidaViva()) {
                Log.w(TAG, "segundo combate: ya hay uno en marcha, se queda en su mesa")
                return
            }
            // El cerrojo echado SIN partida detras: algo se fue sin soltarlo.
            // Se arranca de nuevo en vez de dejar el modo bloqueado.
            Log.w(TAG, "segundo combate: cerrojo echado sin partida viva, se arranca de nuevo")
        }

        // Gancho de prueba (ver `Pruebas.saltarCombate`): el nodo se da por
        // ganado sin montar la partida.  Sirve para recorrer el bucle de
        // premios, descansos, tiendas, eventos y actos - que es lo que de
        // verdad hay que comprobar aqui - sin jugar treinta y seis partidas.
        if (Pruebas.saltarCombate) {
            enCurso.set(false)
            NeoThreads.onEngine {
                val vida = AscentBridge.runAhora()?.life ?: 0
                AscentBridge.anotarVida(vida)
                Log.w(TAG, "GANCHO DE PRUEBA: nodo " + fila + "," + columna + " dado por ganado")
                NeoThreads.runLater {
                    onArrancada(null)
                    onFin(Resultado(ganado = true, viva = true, vida = vida))
                }
            }
            return
        }

        MatchHub.marcarArrancando(true)
        NeoThreads.onEngine {
            val gui = AndroidMatchUI()
            gui.modoStats = forge.neo.stats.StatsMode.ASCENT
            // London siempre en Ascenso (decision 236).
            gui.ascenso = true
            try {
                val run = AscentBridge.runAhora()
                    ?: throw IllegalStateException("no hay ninguna run en curso")
                val nodo = AscentBridge.nodoAhora(fila, columna)
                    ?: throw IllegalStateException("ese nodo ya no existe")
                val mio = AscentBridge.mazoDeLaRun()
                    ?: throw IllegalStateException("la run no tiene mazo guardado")

                val plan = AscentBattle.plan(run, nodo)
                // El plan, al registro.  Es lo unico que deja saber despues por
                // que un nodo salio como salio: la vida del rival, su caracter
                // y su ventaja no se pueden deducir mirando la mesa.
                Log.i(TAG, "[nodo] " + plan)

                MatchLauncher.prepararAlJugador()

                // Uno en un duelo, tres en una mesa de cuatro (decision 539):
                // los rivales y su numero los decide el plan, del jar.
                val sitios = plan.rivals.size + 1
                val rivales = plan.rivals.indices.map { i ->
                    val asiento = AscentBattle.opponentSeat(plan, i, sitios)
                        .setPlayer(
                            GamePlayerUtil.createAiPlayer(
                                nombreDelRival(plan.rivals[i].deck),
                                // El caracter de la IA sube con la altura de la
                                // run: es una de las cinco palancas del modo, y
                                // son ficheros de res/ai, no logica nuestra.
                                plan.aiProfile.orEmpty(),
                            )
                        )
                    // Gancho de prueba (ver `Pruebas`): el rival con 1 vida, para
                    // llegar al premio en dos minutos en vez de en veinte.  Se toca
                    // SU ASIENTO y no su mazo: el `Deck` del plan es el
                    // preconstruido de verdad, compartido con el pozo de rivales, y
                    // recortarlo lo dejaria roto para el resto de la sesion.
                    if (Pruebas.rivalMinimo) {
                        asiento.startingLife = 1
                        Log.w(TAG, "GANCHO DE PRUEBA: el rival " + i + " empieza con 1 vida")
                    }
                    asiento
                }

                val asientos = listOf(
                    AscentBattle.humanSeat(plan, mio, sitios)
                        .setPlayer(GamePlayerUtil.getGuiPlayer()),
                ) + rivales

                val reglas = GameRules(
                    if (run.mode == AscentRun.Mode.COMMANDER) GameType.Commander else GameType.Constructed
                )
                // Un nodo es UNA partida.  Un Bo3 aqui no significaria nada: la
                // vida se arrastra y el mazo cambia entre nodos, no entre juegos.
                reglas.gamesPerMatch = 1
                // Las variantes las decide el plan, no un `if` de aqui: en
                // Commander hacen falta de verdad (devolver el comandante al
                // mando, perder por 21 de danyo) y el conjunto que las lleva es
                // APARTE del GameType del constructor.
                reglas.setAppliedVariants(plan.variants)

                forge.neo.match.ChaosOrbErrata.forFormat(null) // no es Old School: Chaos Orb del Oracle
                val match = HostedMatch()
                MatchHub.asociar(match)
                // La IA blindada: si una decision suya revienta, se salta esa
                // decision en vez de llevarse el bucle de la partida por
                // delante.  En Ascenso eso no es una comodidad - una IA que se
                // cae a mitad del jefe es una run de cuarenta minutos perdida
                // por un fallo que no es del jugador.
                match.setStartGameHook(SafeAi.hook(match, null))
                match.setOnMatchOver { terminar(gui, fila, columna, onFin, match, asientos.first()) }

                AndroidGuiBase.setGuiGameFactory { gui }
                // EN DISCO ANTES DE JUGAR (decision 545, Ana): si se cierra la
                // app a mitad, al volver cuenta como perdida.  Si no, quitar la
                // app cuando vas perdiendo seria repetir el nodo.
                run.markFighting(nodo)
                match.startMatch(reglas, plan.variants, asientos, asientos.first(), gui as IGuiGame?)

                MatchHub.marcarArrancando(false)
                NeoThreads.runLater { onArrancada(null) }
            } catch (t: Throwable) {
                Log.e(TAG, "el duelo de Ascenso no arranco", t)
                // No ha llegado a jugarse: se puede volver a entrar.
                runCatching { AscentBridge.runAhora()?.clearFighting() }
                enCurso.set(false)
                MatchHub.asociar(null)
                MatchHub.marcarArrancando(false)
                NeoThreads.runLater {
                    onArrancada(t.javaClass.simpleName + ": " + (t.message ?: "sin mensaje"))
                }
            }
        }
    }

    /**
     * Lee como acabo y apunta la vida.
     *
     * En el hilo del MOTOR y no en el que llama: `onMatchOver` se dispara desde
     * el hilo de interfaz, y esto escribe en `neo.properties`.
     */
    private fun terminar(
        gui: AndroidMatchUI, fila: Int, columna: Int, onFin: (Resultado) -> Unit,
        match: HostedMatch, yoAsiento: forge.game.player.RegisteredPlayer,
    ) {
        NeoThreads.onEngine {
            val vista = gui.vistaFinal ?: gui.gameView
            val yo = runCatching { GamePlayerUtil.getGuiPlayer().name.orEmpty() }.getOrDefault("")
            val ganador = runCatching { vista?.winningPlayerName.orEmpty() }.getOrDefault("")
            // Sin ganador - partida colgada o cerrada - se da por NO ganada: en
            // un modo donde perder es final, lo unico que no se puede hacer es
            // regalar una victoria que no paso.
            val ganado = ganador.isNotBlank() && ganador == yo

            // La vida con la que sales.  Si no se pudo leer se deja la que
            // habia: dar una run por perdida porque no se leyo un numero seria
            // el peor fallo posible en un modo donde perder es final.
            val vidaLeida = runCatching {
                vista?.players.orEmpty().firstOrNull { it.name == yo }?.life ?: -1
            }.getOrDefault(-1)
            val run = AscentBridge.runAhora()
            // Ha acabado con la app abierta: lo que cuenta es el resultado.
            runCatching { run?.clearFighting() }
            var vida = if (vidaLeida < 0) (run?.life ?: 0) else vidaLeida
            val viva = AscentBridge.anotarVida(vida) && ganado
            // Una mesa de cuatro ganada cura un poco (decision 539): lo decide
            // el jar, igual que en el escritorio (AscentRun.healAfterWin).
            if (viva) {
                val curado = runCatching {
                    AscentBridge.nodoAhora(fila, columna)?.let { AscentBridge.runAhora()?.healAfterWin(it) } ?: 0
                }.getOrDefault(0)
                if (curado > 0) {
                    vida = AscentBridge.runAhora()?.life ?: vida
                    Log.i(TAG, "mesa ganada: +" + curado + " vidas")
                }
            }

            // EL ESCUDO (AscentRelics.SHIELD): la misma regla que el escritorio
            // (AscentBattle.shieldSaves).  "Acabada" es que hay ganador; salir
            // de la mesa concede, y eso no lo salva.
            if (!viva && run != null) {
                val rendido = runCatching { forge.neo.match.NeoGame.conceded(match.match, yoAsiento) }
                    .getOrDefault(false)
                val nodo = runCatching { AscentBridge.nodoAhora(fila, columna) }.getOrNull()
                if (ganador.isNotBlank() && forge.neo.ascent.AscentBattle.shieldSaves(run, nodo, true, rendido)) {
                    val sigue = forge.neo.ascent.AscentBattle.breakShield(run)
                    enCurso.set(false)
                    Log.i(TAG, "el escudo se rompe: sigues con " + sigue + " vidas")
                    NeoThreads.runLater { onFin(Resultado(false, true, sigue, escudo = true)) }
                    return@onEngine
                }
            }

            enCurso.set(false)
            Log.i(TAG, "nodo terminado: ganado=" + ganado + " vida=" + vida)
            NeoThreads.runLater { onFin(Resultado(ganado, viva, vida)) }
        }
    }

    /**
     * Como se llama el rival.
     *
     * El nombre de su mazo, sin los corchetes de edicion: en la barra del
     * jugador el nombre es lo unico que lo distingue, y *"Abzan Armor"* dice
     * mucho mas que *"IA 1"*.
     */
    private fun nombreDelRival(mazo: forge.deck.Deck?): String {
        val crudo = AscentBattle.name(mazo)
        return crudo.replace(Regex("""\s*\[[^\]]*\]"""), "").trim().ifBlank { "Rival" }
    }
}
