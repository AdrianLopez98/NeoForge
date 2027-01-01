package forge.neo.android.engine

import android.util.Log
import forge.deck.Deck
import forge.game.GameRules
import forge.game.player.RegisteredPlayer
import forge.gamemodes.match.HostedMatch
import forge.gui.interfaces.IGuiGame
import forge.neo.league.League
import forge.neo.league.LeagueMatch
import forge.neo.league.LeagueRival
import forge.neo.league.LeagueSeating
import forge.neo.match.SafeAi
import forge.player.GamePlayerUtil

/**
 * LA MESA DE LA LIGA EN ANDROID (decision 909): tu partido, o el de otros dos.
 *
 * No va por `MatchLauncher`: aquel solo dice si has ganado, y las misiones piden
 * los turnos, la vida y lo que has hecho; y mirando, sienta abajo a "tu nombre" y
 * juega una sola partida.  Aqui se sientan los dos rivales con su nombre, que es
 * con el que luego se cuentan las partidas de cada uno.
 */
internal object LigaMatch {

    private const val TAG = "NeoLiga"

    private class Mirado(val match: HostedMatch, val casa: RegisteredPlayer, val fuera: RegisteredPlayer)

    @Volatile
    private var mirado: Mirado? = null

    /**
     * Tu partido.  [onFin], una vez y en el hilo de la pantalla, con como ha acabado, o
     * null si lo ha roto el motor.  Rendirse o salir llega aqui como derrota.
     */
    fun jugar(l: League, r: LeagueRival, mio: Deck, suyo: Deck, tres: Boolean, onListo: (String?) -> Unit, onFin: (LeagueMatch?) -> Unit) {
        val asientos = LeagueSeating(l, r)
        arrancar(onListo) {
            MatchLauncher.prepararAlJugador()
            val yo = asientos.human(mio, 2).setPlayer(GamePlayerUtil.getGuiPlayer())
            // De prueba, un rival que se queda sin cartas al segundo turno: ganar sin jugar la partida.
            val rival = asientos.opponent(0, if (Pruebas.rivalMinimo) ochoCartas() else suyo, 2).setPlayer(asientos.player(0, null))
            if (Pruebas.rivalMinimo) {
                Log.w(TAG, "GANCHO DE PRUEBA: el rival lleva ocho cartas")
            }
            val gui = AndroidMatchUI()
            gui.modoStats = forge.neo.stats.StatsMode.LEAGUE
            val match = HostedMatch()
            MatchHub.asociar(match)
            match.setOnMatchOver {
                val vista = gui.vistaFinal ?: gui.gameView
                NeoThreads.onEngine {
                    val nombre = GamePlayerUtil.getGuiPlayer().name.orEmpty()
                    val m = runCatching {
                        LeagueMatch.read(match.match, yo, rival, vista?.players?.firstOrNull { it.name == nombre },
                            vista?.turn ?: 0, tres)
                    }.onFailure { Log.e(TAG, "no se ha podido leer el partido", it) }.getOrNull()
                    Log.i(TAG, "partido: " + (m?.let { "" + it.yourGames + "-" + it.theirGames } ?: "roto"))
                    NeoThreads.runLater { onFin(m) }
                }
            }
            empezar(match, gui, asientos, l, tres, listOf(yo, rival), yo)
        }
    }

    /** El partido de otros dos.  Al salir, [resultadoMirado]. */
    fun mirar(l: League, casa: LeagueRival, fuera: LeagueRival, mazoCasa: Deck, mazoFuera: Deck, tres: Boolean, onListo: (String?) -> Unit) {
        val asientos = LeagueSeating(l, casa, fuera)
        arrancar(onListo) {
            val a = asientos.opponent(0, mazoCasa, 2).setPlayer(asientos.player(0, null))
            val b = asientos.opponent(1, mazoFuera, 2).setPlayer(asientos.player(1, null))
            if (Pruebas.rivalMinimo) b.startingLife = 1
            val match = HostedMatch()
            MatchHub.asociar(match)
            mirado = Mirado(match, a, b)
            empezar(match, AndroidMatchUI(), asientos, l, tres, listOf(a, b), null)
        }
    }

    /**
     * Las partidas de cada uno en el que se ha mirado, o null si no ha llegado al
     * final.  Se mira al salir y no con el aviso de fin de Forge: sin personas, en
     * Estandar ese aviso no llega nunca.
     */
    fun resultadoMirado(): Pair<Int, Int>? {
        val x = mirado ?: return null
        mirado = null
        return runCatching {
            val m = x.match.match
            if (m != null && m.isMatchOver && m.winner != null) m.getGamesWonBy(x.casa.player) to m.getGamesWonBy(x.fuera.player) else null
        }.getOrNull()
    }

    private fun ochoCartas() = Deck("prueba").apply {
        main.add(forge.model.FModel.getMagicDb().commonCards.getCard("Forest"), 8)
    }

    private fun arrancar(onListo: (String?) -> Unit, montar: () -> Unit) {
        MatchHub.marcarArrancando(true)
        NeoThreads.onEngine {
            val fallo = try {
                montar()
                null
            } catch (t: Throwable) {
                Log.e(TAG, "el partido no arranco", t)
                MatchHub.asociar(null)
                t.javaClass.simpleName + ": " + (t.message ?: "")
            }
            MatchHub.marcarArrancando(false)
            NeoThreads.runLater { onListo(fallo) }
        }
    }

    private fun empezar(match: HostedMatch, gui: AndroidMatchUI, asientos: LeagueSeating, l: League, tres: Boolean,
                        jugadores: List<RegisteredPlayer>, yo: RegisteredPlayer?) {
        val reglas = GameRules(l.format().gameType)
        reglas.gamesPerMatch = if (tres) 3 else 1
        reglas.setAppliedVariants(asientos.variants())
        reglas.setWarnAboutAICards(asientos.warnsAboutAICards())
        reglas.setAllowCheatShuffle(forge.neo.NeoSettings.getBool(forge.neo.NeoSettings.AI_CHEAT_SHUFFLE, false))
        forge.neo.match.ChaosOrbErrata.forFormat(l.format())
        forge.neo.match.FriendlyAttacks.disarm()
        match.setStartGameHook(SafeAi.hook(match, null))
        // Sin nadie sentado, la mesa se la pide el motor a la fabrica.
        AndroidGuiBase.setGuiGameFactory { gui }
        match.startMatch(reglas, null, jugadores, yo, (if (yo == null) null else gui) as IGuiGame?)
    }
}
