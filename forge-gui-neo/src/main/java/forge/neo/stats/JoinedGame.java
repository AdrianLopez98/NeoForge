package forge.neo.stats;

import java.util.List;
import java.util.UUID;

import forge.deck.Deck;
import forge.game.GameView;
import forge.game.player.PlayerView;
import forge.neo.match.NeoFormat;

/**
 * An online game you joined: the engine runs on the computer of the host, so what is written is how it ended and
 * against whom, not what happened to each card ({@link GameLog#detailed} is false).
 */
public final class JoinedGame {

    private final long start = System.currentTimeMillis();
    private boolean saved;

    /**
     * The game is over. Only the first call counts.
     *
     * @param me   your seat, as it is now
     * @param won  whether you (or your team) won
     * @param deck the deck you sent to the room, or null if the game deals its own
     */
    public synchronized void over(final GameView gv, final PlayerView me, final boolean won, final NeoFormat format,
                                  final Deck deck) {
        if (saved || gv == null || me == null) {
            return;
        }
        saved = true;
        if (!GameRecorder.enabled()) {
            return;
        }
        try {
            final GameLog log = new GameLog();
            log.id = UUID.randomUUID().toString().substring(0, 8);
            log.start = start;
            log.end = System.currentTimeMillis();
            log.mode = "ONLINE";
            log.format = format != null ? format.toString() : String.valueOf(gv.getGameType());
            log.detailed = false;
            final String winner = gv.getWinningPlayerName();
            for (final PlayerView p : gv.getPlayers()) {
                if (p.getId() == me.getId()) {
                    log.me = log.seats.size();
                }
                final GameLog.Seat s = new GameLog.Seat();
                s.name = p.getName();
                if (p.getCommanders() != null) {
                    p.getCommanders().forEach(c -> s.commanders.add(c.getOracleName()));
                }
                s.won = winner != null && winner.equals(p.getName());
                log.seats.add(s);
            }
            log.turns = gv.getTurn();
            log.myTurns = CardStats.own(log.turns, Math.max(1, log.seats.size()));
            log.result = won ? GameLog.Result.WON
                    : winner == null || winner.isEmpty() ? GameLog.Result.DRAW : GameLog.Result.LOST;
            if (log.result != GameLog.Result.WON && log.myTurns <= GameRecorder.IGNORE_QUIT_TURNS) {
                return; // gone before it started, as in any other game
            }
            if (deck != null) {
                log.deck = DeckIdentity.describe(deck, DeckIdentity.claim(deck, format));
            } else {
                log.deck.id = DeckIdentity.byName("", "ONLINE");
                log.deck.commanders = List.copyOf(log.mySeat().commanders);
            }
            GameStore.mine().saveLater(log);
        } catch (final RuntimeException e) {
            System.err.println("[stats] this online game will not be counted: " + e);
        }
    }
}
