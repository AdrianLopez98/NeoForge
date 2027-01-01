package forge.neo.lute;

import forge.deck.Deck;
import forge.game.GameRules;
import forge.game.GameType;
import forge.game.player.RegisteredPlayer;
import forge.neo.match.NeoFormat;
import forge.neo.match.NeoGame;

import java.util.EnumSet;

/** LUTE uses the normal sealed rules and no ante / AI sideboarding. */
public final class LuteSeating implements NeoGame.Seating {
    private final int minimum;
    private final String opponentName;
    private volatile RegisteredPlayer human, rival;
    public LuteSeating() { this(40); }
    public LuteSeating(int minimum) { this(minimum,null); }
    public LuteSeating(int minimum,String opponentName) { this.minimum=minimum; this.opponentName=opponentName; }
    @Override public forge.LobbyPlayer player(int index,String profile) {
        return opponentName==null?null:forge.neo.look.NeoPlayers.namedAi(index,profile,opponentName);
    }
    @Override public int minimumMainCards() { return minimum; }
    /** The registered deck is the actual engine deck, including legal sideboarding. */
    public Deck humanDeck(Deck fallback) { return human==null ? fallback : new Deck(human.getDeck()); }
    public Deck opponentDeck(Deck fallback) { return rival==null ? fallback : new Deck(rival.getDeck()); }
    @Override public EnumSet<GameType> variants() { return EnumSet.noneOf(GameType.class); }
    @Override public RegisteredPlayer human(Deck deck, int seats) { return human=NeoFormat.SELLADO.register(deck, seats); }
    @Override public RegisteredPlayer opponent(int id, Deck deck, int seats) { return rival=NeoFormat.SELLADO.register(deck, seats); }
    @Override public void configureRules(GameRules rules) {
        rules.setPlayForAnte(false);
        rules.setAISideboardingEnabled(false);
        rules.setSideboardForAI(false);
    }
}
