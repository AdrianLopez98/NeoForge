package forge.neo.android.engine

import android.util.Log
import forge.game.GameRules
import forge.game.GameView
import forge.gamemodes.match.HostedMatch
import forge.gui.interfaces.IGuiGame
import forge.neo.match.SafeAi
import forge.neo.rogue.RogueSeats
import forge.neo.rogue.RogueTable
import forge.player.GamePlayerUtil
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * LA MESA DE UN DUELO DE ROGUE COMMANDER EN ANDROID (decision 718).
 *
 * Es el `RogueTable` del movil: el escritorio juega con `NeoGame.play`, que es
 * JavaFX, y aqui se monta el `HostedMatch` como lo monta `AscentMatch`.  Los
 * ASIENTOS no se construyen aqui: los da `RogueSeats`, del jar, que es donde
 * viven las dos trampas del modo (`forVariants` pisa la vida, y
 * `onMatchStart` necesita los dos asientos ya puestos).
 *
 * Lo llama el hilo de la run (`rogue-run`) y se queda esperando a que acabe la
 * partida.  La partida corre en `forge-engine`: si la logica esperase en ese
 * mismo hilo, la partida no empezaria nunca.
 *
 * Devuelve la vista final, o null si la partida no acabo (no arranco, o se
 * colgo una hora): el modo lo trata como partida ROTA y no como derrota, igual
 * que en el escritorio.  Si se cierra la app a mitad, la run se queda como
 * estaba al entrar (lo de Forge; Ascenso en cambio lo cuenta como perdido,
 * decision 545).
 */
class RogueMatch(
    private val alPonerla: () -> Unit,
    private val alQuitarla: () -> Unit,
) : RogueTable {

    override fun play(seats: RogueSeats): GameView? {
        val fin = CountDownLatch(1)
        val gui = AndroidMatchUI()
        gui.modoStats = forge.neo.stats.StatsMode.ROGUE
        var vista: GameView? = null
        MatchHub.marcarArrancando(true)
        NeoThreads.runLater { alPonerla() }
        NeoThreads.onEngine {
            try {
                MatchLauncher.prepararAlJugador()
                // Primero el tuyo: el del rival llama a onMatchStart con los dos.
                val yo = seats.human().setPlayer(GamePlayerUtil.getGuiPlayer())
                val rival = seats.opponent().setPlayer(seats.aiPlayer())
                // Gancho de prueba (`--ez neo.tinyRival true`, el de Ascenso): el
                // Planebound empieza a 0 y pierde al empezar, para llegar a los
                // premios sin jugar la partida.  En el APK publicado no se lee.
                if (Pruebas.rivalMinimo) {
                    rival.startingLife = 0
                    Log.w("NeoRogue", "GANCHO DE PRUEBA: el Planebound empieza con 0 vidas")
                }
                val reglas = GameRules(seats.gameType())
                // Un nodo es UNA partida, como en Forge.
                reglas.gamesPerMatch = 1
                // Commander (y Planechase si hay plano): sin esto el motor no
                // devuelve el comandante al mando ni cuenta los 21 de danyo.
                reglas.setAppliedVariants(seats.variants())
                forge.neo.match.ChaosOrbErrata.forFormat(null)
                val match = HostedMatch()
                MatchHub.asociar(match)
                // La IA blindada (SafeAi): una decision suya que revienta no se
                // lleva la partida - y con ella la run - por delante.
                match.setStartGameHook(SafeAi.hook(match, null))
                match.setOnMatchOver {
                    vista = gui.vistaFinal ?: gui.gameView
                    fin.countDown()
                }
                AndroidGuiBase.setGuiGameFactory { gui }
                match.startMatch(reglas, seats.variants(), listOf(yo, rival), yo, gui as IGuiGame?)
                MatchHub.marcarArrancando(false)
            } catch (t: Throwable) {
                Log.e("NeoRogue", "el duelo no arranco", t)
                MatchHub.asociar(null)
                MatchHub.marcarArrancando(false)
                fin.countDown()
            }
        }
        try {
            // Una hora, como el escritorio: si el motor se muere, la run no se
            // queda esperando para siempre.
            fin.await(60, TimeUnit.MINUTES)
        } catch (e: InterruptedException) {
            Thread.currentThread().interrupt()
        }
        NeoThreads.runLater {
            // La mesa se limpia SIEMPRE (si la partida aun viviera, esto concede).
            MatchHub.abandonar()
            alQuitarla()
        }
        val v = vista
        return if (v?.outcome != null) v else null
    }
}
