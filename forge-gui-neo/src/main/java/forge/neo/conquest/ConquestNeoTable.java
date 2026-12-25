package forge.neo.conquest;

import forge.LobbyPlayer;
import forge.deck.Deck;
import forge.game.GameType;
import forge.game.GameView;
import forge.game.player.RegisteredPlayer;
import forge.neo.match.NeoFormat;
import forge.neo.match.NeoGame;
import forge.neo.match.NeoMatchUI;
import forge.neo.match.TableBinder;
import java.util.EnumSet;
import java.util.List;
import java.util.function.Supplier;

/**
 * Las batallas de Planar Conquest en NUESTRA mesa, por la puerta de siempre
 * ({@code NeoGame.play}, principio 8 de las notas de diseño): asi llevan los mismos
 * ajustes, el mismo blindaje de la IA y el mismo menu de pausa que las demas. Lo
 * mismo que {@code RogueNeoTable} hace para Rogue Commander.
 */
public final class ConquestNeoTable implements ConquestFight.Table {

    private static final int TIMEOUT_SECS = 2 * 60 * 60;

    private final Supplier<TableBinder> open;
    private final Runnable close;
    private final NeoMatchUI.Mode mode;
    private final int timeoutSecs;

    /**
     * @param open  pone la mesa y devuelve su puente, o null para jugar sin mesa
     *              (el comprobador: contesta el piloto automatico)
     * @param close quita la mesa al acabar
     */
    public ConquestNeoTable(final Supplier<TableBinder> open, final Runnable close, final NeoMatchUI.Mode mode) {
        this(open, close, mode, TIMEOUT_SECS);
    }

    ConquestNeoTable(final Supplier<TableBinder> open, final Runnable close, final NeoMatchUI.Mode mode,
                     final int timeoutSecs) {
        this.open = open;
        this.close = close;
        this.mode = mode;
        this.timeoutSecs = timeoutSecs;
    }

    @Override
    public GameView play(final ConquestFight.Seats seats) {
        NeoGame.Result result = null;
        try {
            final TableBinder binder = open.get();
            result = NeoGame.play(seats.deck(), 1, binder == null ? NeoMatchUI.Mode.AUTO_PLAY : mode, timeoutSecs,
                    false, binder, null, forge.neo.NeoSettings.autoPayMana(), NeoFormat.COMMANDER,
                    List.of(seats.opponentDeck()), seats.gamesPerMatch(), new Seating(seats), NeoMatchUI.Ending.ROGUE);
        } finally {
            // Si se corto la espera (el motor revento y se interrumpio este hilo),
            // se limpia la marca: si no, lo siguiente que espere saldria al momento.
            Thread.interrupted();
            close.run();
        }
        return result == null || !result.completed || result.lastGame == null || result.lastGame.getOutcome() == null
                ? null : result.lastGame;
    }

    /** Los asientos que ya ha montado Forge, con la forma que pide {@link NeoGame}. */
    private record Seating(ConquestFight.Seats seats) implements NeoGame.Seating {
        @Override
        public EnumSet<GameType> variants() {
            return seats.variants();
        }

        @Override
        public GameType gameType() {
            return GameType.PlanarConquest;
        }

        @Override
        public RegisteredPlayer human(final Deck deck, final int count) {
            return seats.human();
        }

        @Override
        public RegisteredPlayer opponent(final int i, final Deck deck, final int count) {
            // Solo capturas: -Dneo.conquest.testWin=true, el rival se queda sin cartas en su primer turno.
            if (Boolean.getBoolean("neo.conquest.testWin")) {
                final forge.deck.CardPool main = seats.opponent().getDeck().getMain();
                while (main.countAll() > 7) {
                    main.remove(main.toFlatList().get(0));
                }
            }
            return seats.opponent();
        }

        @Override
        public LobbyPlayer player(final int i, final String aiProfile) {
            // Aqui y no al montar los asientos: NeoGame borra las caras al empezar.
            forge.neo.look.NeoPlayers.cardFace(seats.opponentPlayer().getName(), seats.face());
            return seats.opponentPlayer();
        }
    }
}
