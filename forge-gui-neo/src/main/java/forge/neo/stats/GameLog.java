package forge.neo.stats;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * One finished game, as it is written to disk.
 *
 * <p>This is the source of truth of the statistics: every number on screen is calculated from these, never stored.
 * That way a statistic added later also covers the games played before it existed. So: record facts here, not totals.
 *
 * <p>Plain fields, because Gson reads and writes them. Adding a field is fine (older files leave it at its default);
 * changing the meaning of one needs a new {@link #FORMAT}.
 */
public final class GameLog {

    public static final int FORMAT = 1;

    /** How the game ended for you. */
    public enum Result { WON, LOST, DRAW, CONCEDED }

    /** What an {@link Event} tells. Stored by name: never rename one. */
    public enum Kind {
        /** On the battlefield, a card with two faces shows the one named {@code x}; {@code n} is 1 if it entered like that. */
        FLIP,
        /** A card of the hand you kept. */
        OPENING,
        /** A card of a hand you sent back; {@code n} is which hand it was (1, 2...). */
        MULLIGAN,
        /** A card you kept a hand with but had to put on the bottom. */
        BOTTOM,
        /** A real draw. */
        DRAW,
        /** From the library to the hand without being drawn (a tutor). */
        FETCH,
        /** Back to the hand from anywhere else. */
        RETURN,
        CAST,
        LAND,
        /** A spell that was removed from the stack by something else. */
        COUNTERED,
        /** From the hand to the graveyard. */
        DISCARD,
        /** Entered the battlefield. */
        ENTER,
        /** Left the battlefield; {@code x} is "dies" if it went to the graveyard, "exile" or "hand" if there. */
        LEAVE,
        /** Damage by card {@code c} of player {@code p} to player {@code q}. */
        HIT,
        /** Damage by card {@code c} of player {@code p} to another card. */
        HIT_CARD,
        /** The life of player {@code p} is now {@code n}. */
        LIFE,
        /** Player {@code p} has {@code n} of what {@code x} says, a {@link Count}, when the turn ends. Only if it changed. */
        COUNT,
        /** Player {@code p} is out of the game. */
        OUT,
        /** Still in your hand when the game ended. */
        LEFT_IN_HAND,
        /** The turn of player {@code p} starts. Games recorded before this existed do not have it: {@link TurnOrder}. */
        TURN
    }

    public int v = FORMAT;
    /** Unique; also part of the file name. */
    public String id;
    /** Epoch milliseconds. */
    public long start;
    public long end;
    /** {@code live} or {@code replay}. */
    public String source = "live";
    /** Read from a replay and left within the first turns: only counted if you say so. Not written. */
    public transient boolean leftEarly;
    /** For games from a replay, which version of the reader read it: {@link ReplayImporter#READER}. */
    public int reader;
    /** NORMAL, QUEST, ASCENT, ROGUE, HORDE, DRAFT, ONLINE... */
    public String mode = "NORMAL";
    /** Commander, Modern... */
    public String format = "";
    public Result result;
    /** Turns of the whole table. */
    public int turns;
    /** Your own turns. */
    public int myTurns;
    public int mulligans;
    /** Forge's "better of two hands" setting; null if unknown. */
    public Boolean smoothedHands;
    /** False when only the result is known (a guest in an online game). */
    public boolean detailed = true;
    public DeckRef deck = new DeckRef();
    /** Your seat in {@link #seats}. */
    public int me;
    public List<Seat> seats = new ArrayList<>();
    public List<Event> events = new ArrayList<>();

    public static final class DeckRef {
        /** Survives renames: see {@link DeckIdentity}. */
        public String id = "";
        public String name = "";
        /** Fingerprint of the card list; changes when the deck does. */
        public String version = "";
        public List<String> commanders = new ArrayList<>();
        /** The whole deck, commanders included: name and copies. */
        public Map<String, Integer> cards = new LinkedHashMap<>();
        /** Which of {@link #cards} are lands. */
        public List<String> lands = new ArrayList<>();
        /** The deck was worked out from the cards seen (old replays). */
        public boolean guessed;
    }

    public static final class Seat {
        public String name = "";
        public List<String> commanders = new ArrayList<>();
        /** The name of their deck; null if nobody looked, empty if it could not be told so far. Never yours. */
        public String deck;
        public boolean first;
        public boolean won;

        /** Who you faced: the commander if there is one, or the name. */
        public String label() {
            return commanders.isEmpty() ? name : String.join(" + ", commanders);
        }

        public boolean knowsDeck() {
            return deck != null && !deck.isBlank();
        }
    }

    /** What is counted for everybody at the end of each turn. How many cards, never which ones. */
    public enum Count { HAND, LANDS, GRAVEYARD, EXILE }

    public static final class Event {
        public Kind k;
        /** Turn of the table; 0 before the first. */
        public int t;
        /** Seat it belongs to. */
        public int p;
        /** Card name, or null. */
        public String c;
        /** Number of that physical card within the game: tells two Forests apart. */
        public int i;
        public int n;
        /** The seat on the receiving end (HIT). */
        public Integer q;
        public String x;
        /** Whether the damage was dealt in combat (HIT); null in games recorded before this existed. */
        public Boolean combat;

        public Event() {
        }

        public Event(final Kind k, final int t, final int p, final String c, final int i, final int n) {
            this.k = k;
            this.t = t;
            this.p = p;
            this.c = c;
            this.i = i;
            this.n = n;
        }
    }

    /** Whether it says how many cards each one had, and which damage was dealt in combat. */
    public boolean hasCounts() {
        return events.stream().anyMatch(e -> e.k == Kind.COUNT);
    }

    public boolean won() {
        return result == Result.WON;
    }

    public boolean draw() {
        return result == Result.DRAW;
    }

    public Seat mySeat() {
        return me >= 0 && me < seats.size() ? seats.get(me) : null;
    }

    /** The name of a seat among those of its table: "#2" goes in front when several bring the same commander. */
    public String label(final int seat) {
        final String name = seats.get(seat).label();
        int same = 0;
        int which = 0;
        for (int i = 0; i < seats.size(); i++) {
            if (i != me && seats.get(i).label().equals(name)) {
                same++;
                which = i == seat ? same : which;
            }
        }
        return same > 1 && which > 0 ? "#" + which + " " + name : name;
    }

    public List<Seat> opponents() {
        final List<Seat> out = new ArrayList<>(seats);
        if (me >= 0 && me < out.size()) {
            out.remove(me);
        }
        return out;
    }

    public long minutes() {
        return Math.max(0, end - start) / 60_000L;
    }
}
