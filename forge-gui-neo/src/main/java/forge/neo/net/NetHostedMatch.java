package forge.neo.net;

import forge.gamemodes.match.GameLobby;

import java.util.List;
import java.util.Map;
import java.util.Set;

import forge.game.GameRules;
import forge.game.GameType;
import forge.game.player.RegisteredPlayer;
import forge.gamemodes.match.HostedMatch;
import forge.gui.interfaces.IGuiGame;
import forge.neo.match.NeoGame;

/**
 * La partida que monta el lobby de Forge, con NUESTRAS reglas.
 *
 * <p><b>Por que existe.</b> Una partida suelta la monta {@code NeoGame}, que
 * construye sus {@code GameRules} a mano: una sola partida, y la apuesta y el
 * barajado con trampa segun nuestros Ajustes. La de red no pasa por ahi — la
 * arranca {@code GameLobby.startGame()} con
 * {@code startMatch(GameType, variantes, jugadores, guis)}, que saca las
 * reglas de {@code HostedMatch.getDefaultRules}, o sea de las preferencias de
 * <b>Forge</b>. Y ahi {@code UI_MATCHES_PER_GAME} vale 3 de fabrica: en red se
 * jugaba al mejor de tres sin que nadie lo hubiera pedido, con su pantalla de
 * "siguiente partida" en medio de una de Commander.
 *
 * <p>No se toca {@code GameLobby} ni {@code HostedMatch}: la sobrecarga que
 * usa el lobby es publica y no final, asi que se sobrescribe y se reenvia a la
 * otra, la que recibe las reglas ya hechas. Es la misma que usa {@code NeoGame}.
 *
 * <p>Solo la crea {@code NeoGuiBase.hostMatch} mientras hospedamos una sala
 * ({@link NeoLobby#isHostingLobby()}).
 */
public class NetHostedMatch extends HostedMatch {

    @Override
    public void startMatch(final GameType gameType, final Set<GameType> appliedVariants,
                           final List<RegisteredPlayer> players,
                           final Map<RegisteredPlayer, IGuiGame> guis) {
        final GameRules rules = new GameRules(gameType);
        // Una sola partida, como en local. En Commander no hay banquillo con
        // el que jugar un Bo3, y a cuatro nadie espera una segunda.
        rules.setGamesPerMatch(1);
        NeoGame.applyNeoRules(rules);
        startMatch(rules, appliedVariants, withHorde(withTinyLife(players, NeoLobby.hostedTinyLobby())), guis == null ? null : safeGuis(guis), null);
    }

    /** Tiny Leaders a 20 vidas ({@link NeoLobby#tinyLifeOn}): a TODOS los de la mesa, invitados e IA. */
    static List<RegisteredPlayer> withTinyLife(final List<RegisteredPlayer> players, final GameLobby lobby) {
        if (lobby != null) {
            for (final RegisteredPlayer p : players) {
                forge.neo.match.TinyLife.seat(p, NeoLobby.formatOf(lobby), true);
            }
        }
        return players;
    }

    /**
     * Con la Horda puesta en la sala ({@link NetHorde}), los jugadores que ha
     * montado el lobby pasan a ser supervivientes y la Horda se sienta la
     * ULTIMA. Aqui y no en la sala: {@code GameLobby.startGame} registra cada
     * asiento por su cuenta (mazo, comandante, vidas, equipo) y no deja meter
     * un jugador que no tenga asiento; lo que recibe este metodo es la lista
     * ya hecha, y basta con vestirla. Las guis no cambian: la Horda es IA.
     */
    static List<RegisteredPlayer> withHorde(final List<RegisteredPlayer> players) {
        final GameLobby lobby = NeoLobby.hostedHordeLobby();
        final NetHorde horde = NeoLobby.hordeOf(lobby);
        if (horde == null) {
            return players;
        }
        final List<RegisteredPlayer> seated = horde.seat(players, NeoLobby.formatOf(lobby), new java.util.Random());
        System.out.printf(java.util.Locale.ROOT, "[lobby] la Horda (%s) contra %d supervivientes%n",
                horde, players.size());
        return seated;
    }

    /**
     * La GUI de cada invitado, cambiada por {@link SafeRemoteGuiGame} (el
     * {@code null} que Forge 2.0.16 no comprueba al acabar la partida). La que
     * viene la acaba de crear el lobby para esta partida y no tiene nada dentro;
     * una en pausa (invitado desconectado) se deja como esta.
     */
    static Map<RegisteredPlayer, IGuiGame> safeGuis(final Map<RegisteredPlayer, IGuiGame> guis) {
        final Map<RegisteredPlayer, IGuiGame> out = new java.util.HashMap<>(guis);
        for (final Map.Entry<RegisteredPlayer, IGuiGame> e : out.entrySet()) {
            if (e.getValue() instanceof forge.gamemodes.net.server.RemoteClientGuiGame remote
                    && !(remote instanceof SafeRemoteGuiGame) && !remote.isPaused()) {
                e.setValue(new SafeRemoteGuiGame(remote.getClient()));
            }
        }
        return out;
    }
}
