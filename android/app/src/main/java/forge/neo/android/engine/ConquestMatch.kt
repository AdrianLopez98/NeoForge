package forge.neo.android.engine

import android.util.Log
import forge.game.GameRules
import forge.game.GameType
import forge.game.GameView
import forge.gamemodes.match.HostedMatch
import forge.gui.interfaces.IGuiGame
import forge.neo.conquest.ConquestFight
import forge.neo.match.SafeAi
import forge.player.GamePlayerUtil
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * LA MESA DE UNA BATALLA DE PLANAR CONQUEST EN ANDROID (decision 870).
 *
 * El `ConquestFight.Table` del movil, como [RogueMatch] es la de Rogue.  Los
 * asientos ya vienen montados por Forge (las 10 vidas de Commander, el avatar de
 * Vanguard, el planeswalker) y aqui NO se cambian: solo se sienta al jugador.
 *
 * ⚠️ Se sienta en el MISMO `seats.human()`: `ConquestFight` pregunta despues si
 * ha ganado el jugador que hay sentado ahi.  Con otro objeto, ganar contaba como
 * perder (el fallo que ya tuvo el escritorio).
 *
 * Lo llama `conquest-run` y espera; la partida corre en `forge-engine`.  Una del
 * caos es al mejor de tres: `onMatchOver` salta al acabar el PARTIDO, y si se
 * deja a medias `ConquestFight` lo ve en la vista (`isMatchOver`) y es derrota.
 */
class ConquestMatch(
    private val alPonerla: () -> Unit,
    private val alQuitarla: () -> Unit,
) : ConquestFight.Table {

    override fun play(seats: ConquestFight.Seats): GameView? {
        val fin = CountDownLatch(1)
        val gui = AndroidMatchUI()
        gui.modoStats = forge.neo.stats.StatsMode.CONQUEST
        var vista: GameView? = null
        MatchHub.marcarArrancando(true)
        NeoThreads.runLater { alPonerla() }
        NeoThreads.onEngine {
            try {
                MatchLauncher.prepararAlJugador()
                val yo = seats.human().setPlayer(GamePlayerUtil.getGuiPlayer())
                val rival = seats.opponent()
                // El mismo gancho de Rogue y Ascenso (`--ez neo.tinyRival true`): en el
                // APK publicado no se lee.
                if (Pruebas.rivalMinimo) {
                    rival.startingLife = 0
                    Log.w("NeoConquest", "GANCHO DE PRUEBA: el rival empieza con 0 vidas")
                }
                val reglas = GameRules(GameType.PlanarConquest)
                reglas.gamesPerMatch = seats.gamesPerMatch()
                reglas.setAppliedVariants(seats.variants())
                forge.neo.match.ChaosOrbErrata.forFormat(null)
                val match = HostedMatch()
                MatchHub.asociar(match)
                match.setStartGameHook(SafeAi.hook(match, null))
                match.setOnMatchOver {
                    vista = gui.vistaFinal ?: gui.gameView
                    fin.countDown()
                }
                AndroidGuiBase.setGuiGameFactory { gui }
                match.startMatch(reglas, seats.variants(), listOf(yo, rival), yo, gui as IGuiGame?)
                MatchHub.marcarArrancando(false)
            } catch (t: Throwable) {
                Log.e("NeoConquest", "la batalla no arranco", t)
                MatchHub.asociar(null)
                MatchHub.marcarArrancando(false)
                fin.countDown()
            }
        }
        try {
            // Dos horas, como el escritorio: una del caos son hasta tres partidas.
            fin.await(120, TimeUnit.MINUTES)
        } catch (e: InterruptedException) {
            Thread.currentThread().interrupt()
        }
        NeoThreads.runLater {
            MatchHub.abandonar()
            alQuitarla()
        }
        val v = vista
        return if (v?.outcome != null) v else null
    }
}
