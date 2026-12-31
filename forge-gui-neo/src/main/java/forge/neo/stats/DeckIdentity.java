package forge.neo.stats;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;

import forge.deck.CardPool;
import forge.deck.Deck;
import forge.deck.DeckSection;
import forge.item.PaperCard;
import forge.neo.deck.DeckCollections;
import forge.neo.match.NeoFormat;
import forge.util.storage.IStorage;

/**
 * Which deck is which, through renames and changes.
 *
 * <p>Forge knows a deck only by its name. So one of yours gets a hidden mark in its {@code .dck}, next to Forge's own
 * tags ({@code Tags=}, like {@link forge.neo.deck.DeckSource}): it travels with the deck and survives a rename. It is
 * written the first time you play the deck. Decks that are not yours (Forge's precons, drafts...) are never touched
 * and are told apart by format and name.
 *
 * <p>A copy of a deck is another deck: {@link #forget} takes the mark away wherever one is duplicated.
 */
public final class DeckIdentity {

    public static final String TAG = "neo-stats:";

    private DeckIdentity() {
    }

    /** The mark of the deck, or null. */
    public static String markOf(final Deck deck) {
        if (deck == null) {
            return null;
        }
        for (final String t : deck.getTags()) {
            if (t != null && t.startsWith(TAG) && t.length() > TAG.length()) {
                return t.substring(TAG.length());
            }
        }
        return null;
    }

    /** Takes the mark away: for a copy, which starts its own history. */
    public static Deck forget(final Deck deck) {
        if (deck != null) {
            deck.getTags().removeIf(t -> t != null && t.startsWith(TAG));
        }
        return deck;
    }

    /** Its identity as it is now, without marking anything. */
    public static String of(final Deck deck, final String format) {
        final String mark = markOf(deck);
        return mark != null ? mark : byName(deck == null ? "" : deck.getName(), format);
    }

    public static String byName(final String name, final String format) {
        return "name:" + format + ":" + name;
    }

    /**
     * Marks the deck if it is one of yours and has no mark yet, both the one in play and the one on disk.
     *
     * @return its identity
     */
    public static String claim(final Deck deck, final NeoFormat format) {
        final String known = markOf(deck);
        if (known != null) {
            return known;
        }
        if (deck != null && format != null) {
            try {
                final IStorage<Deck> store = homeOf(deck, format);
                if (store != null) {
                    final Deck saved = store.get(deck.getName());
                    String mark = markOf(saved);
                    if (mark == null) {
                        mark = UUID.randomUUID().toString().substring(0, 13);
                        saved.getTags().add(TAG + mark);
                        store.add(saved);
                    }
                    if (markOf(deck) == null) {
                        deck.getTags().add(TAG + mark);
                    }
                    return mark;
                }
            } catch (final RuntimeException e) {
                System.err.println("[stats] could not mark the deck: " + e);
            }
        }
        return byName(deck == null ? "" : deck.getName(), format == null ? "" : format.name());
    }

    /** The storage of yours this very deck comes from, or null. The name alone is not enough: the cards must match. */
    private static IStorage<Deck> homeOf(final Deck deck, final NeoFormat format) {
        if (!DeckCollections.isSupported(format)) {
            return null; // draft and sealed pools come and go
        }
        final IStorage<Deck> own = format.storage();
        if (holds(own, deck)) {
            return own;
        }
        for (final String c : DeckCollections.list(format)) {
            final IStorage<Deck> store = DeckCollections.storage(format, c);
            if (holds(store, deck)) {
                return store;
            }
        }
        return null;
    }

    private static boolean holds(final IStorage<Deck> store, final Deck deck) {
        if (store == null || !store.contains(deck.getName())) {
            return false;
        }
        final Deck saved = store.get(deck.getName());
        return saved == deck || saved != null && fingerprint(cards(saved)).equals(fingerprint(cards(deck)));
    }

    /** Name and copies of everything you start with: main deck and command zone. Sorted. */
    public static Map<String, Integer> cards(final Deck deck) {
        final Map<String, Integer> out = new TreeMap<>();
        for (final DeckSection s : List.of(DeckSection.Commander, DeckSection.Main)) {
            final CardPool pool = deck.get(s);
            if (pool != null) {
                for (final Map.Entry<PaperCard, Integer> e : pool) {
                    out.merge(e.getKey().getName(), e.getValue(), Integer::sum);
                }
            }
        }
        return out;
    }

    /** The same cards give the same text, whatever the printing. */
    public static String fingerprint(final Map<String, Integer> cards) {
        try {
            final MessageDigest md = MessageDigest.getInstance("SHA-256");
            for (final Map.Entry<String, Integer> e : new TreeMap<>(cards).entrySet()) {
                md.update((e.getValue() + " " + e.getKey() + "\n").getBytes(StandardCharsets.UTF_8));
            }
            // By hand: HexFormat only exists from Android 14 on.
            final byte[] hash = md.digest();
            final StringBuilder hex = new StringBuilder();
            for (int i = 0; i < 6; i++) {
                hex.append(Character.forDigit((hash[i] >> 4) & 0xF, 16)).append(Character.forDigit(hash[i] & 0xF, 16));
            }
            return hex.toString();
        } catch (final java.security.NoSuchAlgorithmException e) {
            return Integer.toHexString(new TreeMap<>(cards).hashCode());
        }
    }

    /** Fills in what is written about a deck in a game. */
    /** Asked once per card: with thousands of games it is always the same few hundred. */
    private static final java.util.Map<String, Boolean> LANDS = new java.util.concurrent.ConcurrentHashMap<>();

    private static boolean isLand(final String card) {
        final forge.card.CardDb db = forge.model.FModel.getMagicDb().getCommonCards();
        return db.contains(card) && db.getCard(card).getRules().getType().isLand();
    }

    /** A deck put together from the cards seen does not say which are lands: it is asked of the catalogue. */
    public static void findLands(final GameLog.DeckRef ref) {
        if (!ref.guessed) {
            return;
        }
        for (final String c : ref.cards.keySet()) {
            if (LANDS.computeIfAbsent(c, DeckIdentity::isLand) && !ref.lands.contains(c)) {
                ref.lands.add(c);
            }
        }
    }

    static GameLog.DeckRef describe(final Deck deck, final String id) {
        final GameLog.DeckRef ref = new GameLog.DeckRef();
        ref.id = id;
        ref.name = deck.getName() == null ? "" : deck.getName();
        ref.cards = cards(deck);
        ref.version = fingerprint(ref.cards);
        for (final PaperCard c : deck.getCommanders()) {
            ref.commanders.add(c.getName());
        }
        for (final DeckSection s : List.of(DeckSection.Commander, DeckSection.Main)) {
            final CardPool pool = deck.get(s);
            if (pool != null) {
                for (final Map.Entry<PaperCard, Integer> e : pool) {
                    if (e.getKey().getRules().getType().isLand() && !ref.lands.contains(e.getKey().getName())) {
                        ref.lands.add(e.getKey().getName());
                    }
                }
            }
        }
        return ref;
    }
}
