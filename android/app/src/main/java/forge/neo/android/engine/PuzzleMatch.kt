package forge.neo.android.engine

import android.util.Log
import forge.deck.Deck
import forge.game.GameRules
import forge.game.GameType
import forge.game.player.RegisteredPlayer
import forge.gamemodes.match.HostedMatch
import forge.gui.interfaces.IGuiGame
import forge.neo.match.SafeAi
import forge.player.GamePlayerUtil
import java.util.concurrent.atomic.AtomicBoolean

/**
 * LA PARTIDA DE UN PUZZLE.
 *
 * Es la mas corta de todas las que monta este proyecto, y por un motivo que no
 * se ve hasta que se lee: **un puzzle no tiene mazos**.  Son dos asientos
 * vacios y una posicion que el propio `Puzzle` aplica cuando la partida ya
 * existe - mano, campo, cementerio, exilio, vidas y de quien es el turno - asi
 * que aqui no hay ni formato, ni rivales que elegir, ni vidas que poner.
 *
 * Lo unico que hay que hacer bien son tres cosas, y las tres vienen de
 * `NeoGame.playPuzzle` del escritorio (regla 2.2: se referencia el modo, no se
 * reinventa):
 *
 * 1. **`GameType.Puzzle`**.  No es una etiqueta: es lo que hace que no haya
 *    mulligan y que empieces tu (`GameAction.startGame` se salta el
 *    `MulliganService` y `determineFirstTurnPlayer` devuelve el asiento 0
 *    cuando el tipo es Puzzle).  Las dos cosas que un puzzle necesita y que no
 *    se pueden pedir de ninguna otra forma.
 * 2. **La posicion se aplica en el `startGameHook`**, o sea despues de que la
 *    partida exista.  Antes no hay `Game` al que aplicarsela.
 * 3. **`setStartingHand(0)`**: las cartas de la mano las pone la posicion.  Sin
 *    esto se roban siete de un mazo vacio, que es perder por decking en el
 *    turno uno.
 *
 * ⚠️ **Y el resuelto lo apunta el MOTOR**, en el `endGameHook`:
 * `Puzzle.savePuzzleSolve` deja un fichero vacio en la carpeta del jugador y es
 * lo mismo que lee `PuzzleIO` al listar.  Escribir esa marca nosotros seria
 * duplicar estado del motor - y ademas se guardaria en otro sitio, con lo que
 * el escritorio y la tablet dejarian de contar los mismos puzzles resueltos.
 */
object PuzzleMatch {

    private const val TAG = "NeoPuzzle"

    private val enCurso = AtomicBoolean(false)

    /**
     * @param fichero el `.pzl` sin extension ([PuzzleBridge.Retrato.fichero]).
     * @param onArrancada en el hilo de interfaz: null si arranco, el fallo si no.
     * @param onFin en el hilo de interfaz, **una sola vez**, al cerrarse el
     *   match: `true` si lo resolviste.
     */
    fun jugar(
        fichero: String,
        onArrancada: (String?) -> Unit,
        onFin: (Boolean) -> Unit,
    ) {
        if (!enCurso.compareAndSet(false, true)) {
            // UN SEGUNDO TOQUE CON EL PUZZLE YA EN MARCHA (decision 266, Discord:
            // *"seems like both the table and menu is starting at the same
            // time"*).  Antes se contestaba con un error, y quien llama, al
            // verlo, volvia al detalle: sacaba al jugador de la mesa con la
            // partida arrancada detras - sonando, esperando su mulligan y sin
            // acabar nunca -, y como no acababa, el cerrojo no se soltaba y no
            // habia forma de jugar ningun otro puzzle hasta cerrar el juego.  Ahora no se
            // contesta nada: quien llama ya ha puesto la mesa, y la mesa es la
            // de esa partida.
            if (MatchHub.hayPartidaViva()) {
                Log.w(TAG, "segundo puzzle: ya hay uno en marcha, se queda en su mesa")
                return
            }
            // El cerrojo echado SIN partida detras: algo se fue sin soltarlo.
            // Se arranca de nuevo en vez de dejar el modo bloqueado.
            Log.w(TAG, "segundo puzzle: cerrojo echado sin partida viva, se arranca de nuevo")
        }

        MatchHub.marcarArrancando(true)
        NeoThreads.onEngine {
            val gui = AndroidMatchUI()
            try {
                val puzzle = PuzzleBridge.cargar(fichero)
                Log.i(TAG, "puzzle: " + puzzle.name)

                MatchLauncher.prepararAlJugador()

                forge.neo.match.ChaosOrbErrata.forFormat(null) // no es Old School: Chaos Orb del Oracle
                val match = HostedMatch()
                MatchHub.asociar(match)

                // La posicion, cuando la partida ya existe.  Va envuelta en
                // `SafeAi.hook` por lo mismo que en todos los demas modos: si
                // una decision de la IA revienta se lleva el bucle de la
                // partida entero, y en un puzzle de un turno eso seria una mesa
                // muerta sin ninguna pista.
                match.setStartGameHook(SafeAi.hook(match) { puzzle.applyToGame(match.game) })

                // EL RESUELTO, apuntado por el motor y con SU criterio.
                //
                // `isWinner(getGuiPlayer())` y no "no has perdido": los puzzles
                // se pierden solos al final del turno limite, asi que agotar el
                // tiempo llega aqui como partida terminada igual que ganarla.
                match.setEndGameHook {
                    runCatching {
                        val partida = match.game
                        puzzle.savePuzzleSolve(
                            partida?.outcome?.isWinner(GamePlayerUtil.getGuiPlayer()) == true
                        )
                    }.onFailure { Log.w(TAG, "no se ha podido apuntar el resuelto", it) }
                }

                // Dos asientos vacios.  El `Deck` vacio no es un descuido: el
                // motor pide uno para sentar a alguien, y todas las cartas del
                // puzzle entran despues por la posicion.
                val yo = RegisteredPlayer(Deck()).setPlayer(GamePlayerUtil.getGuiPlayer())
                yo.setStartingHand(0)
                val rival = RegisteredPlayer(Deck())
                    .setPlayer(GamePlayerUtil.createAiPlayer("Rival", 1, ""))
                rival.setStartingHand(0)
                // MAS DE UN RIVAL, si la posicion lo pide.  `GameState` admite
                // `p0`..`p3` ademas de `human`/`ai`, pero exige tantos asientos
                // como jugadores describe (`applyToGame` compara los tamanyos).
                // Sin esto no habia forma de montar una mesa de Commander a
                // cuatro para probar un barrido (decision 153).
                val masRivales = (2 until PuzzleBridge.jugadores(fichero)).map { i ->
                    RegisteredPlayer(Deck())
                        .setPlayer(GamePlayerUtil.createAiPlayer("Rival " + i, i, ""))
                        .also { it.setStartingHand(0) }
                }
                val asientos = listOf(yo, rival) + masRivales

                val reglas = GameRules(GameType.Puzzle)
                // Un puzzle es UNA partida: no hay Bo3 que valga cuando la
                // posicion de salida es siempre la misma.
                reglas.gamesPerMatch = 1

                match.setOnMatchOver { terminar(gui, onFin) }

                AndroidGuiBase.setGuiGameFactory { gui }
                match.startMatch(reglas, null, asientos, yo, gui as IGuiGame?)

                MatchHub.marcarArrancando(false)
                NeoThreads.runLater { onArrancada(null) }
            } catch (t: Throwable) {
                Log.e(TAG, "el puzzle no arranco", t)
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
     * Como acabo.
     *
     * Se lee de `vistaFinal` y no de `gameView`, que para cuando el match se
     * cierra ya se ha soltado - la misma trampa que documenta
     * `AndroidMatchUI.vistaFinal` y que en la Aventura se llevaba el botin por
     * delante.
     *
     * **Sin ganador se da por NO resuelto.**  Salirse a mitad concede
     * ([MatchHub.abandonar]), asi que abandonar un puzzle que no sale llega
     * aqui como lo que es.
     */
    private fun terminar(gui: AndroidMatchUI, onFin: (Boolean) -> Unit) {
        NeoThreads.onEngine {
            val yo = runCatching { GamePlayerUtil.getGuiPlayer().name.orEmpty() }.getOrDefault("")
            val ganador = runCatching {
                (gui.vistaFinal ?: gui.gameView)?.winningPlayerName.orEmpty()
            }.getOrDefault("")
            val resuelto = ganador.isNotBlank() && ganador == yo
            enCurso.set(false)
            Log.i(TAG, "puzzle terminado: resuelto=" + resuelto + " ganador=[" + ganador + "]")
            NeoThreads.runLater { onFin(resuelto) }
        }
    }
}
