package forge.neo.draft;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import forge.card.CardType;
import forge.deck.Deck;
import forge.item.PaperCard;
import forge.neo.NeoText;

/**
 * <b>La imagen para compartir un draft</b> (Ana, 28-12-2026: <i>"poder compartir tus
 * resultados y el mazo, asi en una imagen"</i>): que dice y donde va cada carta, en
 * {@link #WIDTH} por {@link #HEIGHT}. El mazo en columnas por coste, como se ensenya un
 * mazo de limitado. Sin JavaFX: el escritorio ({@code DraftShareView}) y Android la
 * pintan cada uno con sus cartas.
 */
public final class DraftShare {

    public static final int WIDTH = 1600;
    public static final int HEIGHT = 900;
    /** El margen, y donde empiezan y acaban las cartas. */
    public static final int MARGIN = 48;
    public static final int TOP = 158;
    public static final int BOTTOM = 812;

    private static final double RATIO = 1.4;
    private static final double GAP = 14;
    private static final double MAX_CARD = 200;
    /** De aqui en adelante, todo en la ultima columna. */
    private static final int LAST_COST = 6;

    /** Una carta y su sitio; se pintan en el orden de la lista. */
    public static final class Slot {
        public final PaperCard card;
        public final double x;
        public final double y;
        public final double width;

        Slot(final PaperCard card, final double x, final double y, final double width) {
            this.card = card;
            this.x = x;
            this.y = y;
            this.width = width;
        }
    }

    /** Unas tierras basicas: su nombre en ingles, su simbolo ("R") y cuantas. */
    public static final class Basics {
        public final String symbol;
        public final int count;

        Basics(final String symbol, final int count) {
            this.symbol = symbol;
            this.count = count;
        }
    }

    /** "Bloomburrow". */
    public final String title;
    /** "Reto diario · 28 dic 2026 · Ana". */
    public final String subtitle;
    /** "5-2". */
    public final String record;
    /** Null si no lleva. */
    public final String code;
    public final List<Slot> slots;
    public final List<Basics> basics;

    private DraftShare(final String title, final String subtitle, final String record, final String code,
                       final List<Slot> slots, final List<Basics> basics) {
        this.title = title;
        this.subtitle = subtitle;
        this.record = record;
        this.code = code;
        this.slots = slots;
        this.basics = basics;
    }

    /** Si hay algo que compartir: un mazo hecho. */
    public static boolean ready(final DraftRun run) {
        final Deck deck = run.getDeck();
        return deck != null && deck.getMain().countAll() > 0 && (run.getWins() + run.getLosses() > 0
                || !run.shownRecord().equals("0-0"));
    }

    public static DraftShare of(final DraftRun run, final String player) {
        final String kind = run.getKind() == DraftRun.Kind.SEALED ? "menu.sealed" : "menu.draft";
        final String product = run.product().replaceAll("\\s*\\([A-Z0-9]{3,5}\\)$", "").trim();
        final String event = run.dailyDay() != null
                ? DailyDraft.title(run.dailyDay(), run.isDailyFirst()) : NeoText.get(kind);
        final String who = player == null ? "" : player.trim();
        final String line = product.isEmpty() ? who : who.isEmpty() ? event : event + "  ·  " + who;
        return of(run.getDeck(), product.isEmpty() ? NeoText.get(kind) : product, line,
                run.shownRecord(), run.code());
    }

    static DraftShare of(final Deck deck, final String title, final String subtitle, final String record,
                         final String code) {
        final Map<Integer, List<PaperCard>> columns = new TreeMap<>();
        final int[] basics = new int[SYMBOLS.length()];
        final List<PaperCard> cards = new ArrayList<>();
        if (deck != null) {
            for (final PaperCard c : deck.getCommanders()) {
                cards.add(c);
            }
            for (final Map.Entry<PaperCard, Integer> e : deck.getMain()) {
                for (int i = 0; i < e.getValue(); i++) {
                    cards.add(e.getKey());
                }
            }
        }
        for (final PaperCard c : cards) {
            final CardType type = c.getRules().getType();
            if (type.isBasicLand()) {
                basics[symbolOf(type)]++;
            } else {
                // Las tierras que no son basicas, en la ultima columna.
                final int cost = type.isLand() ? LAST_COST + 1
                        : Math.max(1, Math.min(LAST_COST, c.getRules().getManaCost().getCMC()));
                columns.computeIfAbsent(cost, k -> new ArrayList<>()).add(c);
            }
        }
        final List<Slot> slots = new ArrayList<>();
        final int n = columns.size();
        int most = 1;
        for (final List<PaperCard> column : columns.values()) {
            most = Math.max(most, column.size());
        }
        final double room = WIDTH - 2 * MARGIN;
        final double width = n == 0 ? 0 : Math.min(MAX_CARD, (room - GAP * (n - 1)) / n);
        final double height = width * RATIO;
        // Montadas: se lee el nombre de cada una y se ve entera la ultima.
        final double step = most == 1 ? 0 : Math.min(width * 0.29, (BOTTOM - TOP - height) / (most - 1));
        double x = MARGIN + (room - (n * width + (n - 1) * GAP)) / 2;
        for (final List<PaperCard> column : columns.values()) {
            column.sort(java.util.Comparator.comparing((PaperCard c) -> c.getRules().getManaCost().getCMC())
                    .thenComparing(PaperCard::getName));
            double y = TOP;
            for (final PaperCard c : column) {
                slots.add(new Slot(c, x, y, width));
                y += step;
            }
            x += width + GAP;
        }
        final List<Basics> lands = new ArrayList<>();
        for (int i = 0; i < basics.length; i++) {
            if (basics[i] > 0) {
                lands.add(new Basics(SYMBOLS.substring(i, i + 1), basics[i]));
            }
        }
        return new DraftShare(title, subtitle, record, code, slots, lands);
    }

    private static final String SYMBOLS = "WUBRGC";

    private static int symbolOf(final CardType type) {
        final String[] names = {"Plains", "Island", "Swamp", "Mountain", "Forest"};
        for (int i = 0; i < names.length; i++) {
            if (type.hasSubtype(names[i])) {
                return i;
            }
        }
        return names.length;
    }

    /** "NeoForge Bloomburrow 5-2.png", sin nada que un disco no admita. */
    public String fileName() {
        return ("NeoForge " + title + " " + record).replaceAll("[\\\\/:*?\"<>|\\p{Cntrl}]", "").trim() + ".png";
    }
}
