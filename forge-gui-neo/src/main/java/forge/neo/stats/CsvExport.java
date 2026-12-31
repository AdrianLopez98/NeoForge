package forge.neo.stats;

import java.io.BufferedWriter;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;

/** The games, the cards and every single event, as tables for a spreadsheet or a notebook. */
public final class CsvExport {

    private CsvExport() {
    }

    /** Writes {@code neoforge-games.csv}, {@code neoforge-cards.csv} and {@code neoforge-events.csv}. */
    public static void write(final File dir, final List<GameLog> games) throws IOException {
        try (BufferedWriter w = open(dir, "neoforge-games.csv")) {
            row(w, "game", "start", "minutes", "mode", "format", "deck", "deck_id", "deck_version", "commanders",
                    "opponents", "result", "table_turns", "your_turns", "mulligans", "went_first", "smoothed_hands",
                    "source", "deck_guessed");
            for (final GameLog g : games) {
                final GameLog.Seat me = g.mySeat();
                row(w, g.id, Instant.ofEpochMilli(g.start).atZone(ZoneId.systemDefault())
                                .format(DateTimeFormatter.ISO_LOCAL_DATE_TIME),
                        g.minutes(), g.mode, g.format, g.deck.name, g.deck.id, g.deck.version,
                        String.join(" + ", g.deck.commanders),
                        g.opponents().stream().map(GameLog.Seat::label).collect(Collectors.joining("; ")),
                        g.result, g.turns, g.myTurns, g.mulligans, me != null && me.first, g.smoothedHands, g.source,
                        g.deck.guessed);
            }
        }
        try (BufferedWriter w = open(dir, "neoforge-cards.csv")) {
            row(w, "deck", "deck_id", "card", "land", "copies", "games", "games_won", "opening", "sent_back", "drawn",
                    "fetched", "cast", "average_cast_turn", "average_turns_in_hand", "left_in_hand", "discarded",
                    "countered", "died", "damage", "damage_to_players", "games_seen", "won_when_seen",
                    "games_never_seen");
            for (final DeckStats d : DeckStats.of(games)) {
                for (final CardStats c : CardStats.of(d.games)) {
                    row(w, d.name(), d.id, c.name, c.land, decimal(c.copies()), c.inDeck.games(), c.inDeck.won(),
                            c.timesOpening, c.timesSentBack, c.timesDrawn, c.timesFetched, c.timesCast,
                            c.timesCast == 0 ? "" : decimal(c.castTurn()), c.held() < 0 ? "" : decimal(c.held()),
                            c.timesLeftInHand, c.timesDiscarded, c.timesCountered, c.timesDied, c.damage,
                            c.damageToPlayers, c.seen.games(), c.seen.won(), c.neverSeen.games());
                }
            }
        }
        try (BufferedWriter w = open(dir, "neoforge-events.csv")) {
            row(w, "game", "table_turn", "player", "event", "card", "card_number", "amount", "target", "detail");
            for (final GameLog g : games) {
                for (final GameLog.Event e : g.events) {
                    row(w, g.id, e.t, seat(g, e.p), e.k, e.c, e.i, e.n, e.q == null ? "" : seat(g, e.q), e.x);
                }
            }
        }
    }

    private static String seat(final GameLog g, final int i) {
        return i < 0 || i >= g.seats.size() ? "" : i == g.me ? "you" : g.seats.get(i).name;
    }

    private static String decimal(final double v) {
        return String.format(Locale.ROOT, "%.2f", v);
    }

    private static BufferedWriter open(final File dir, final String name) throws IOException {
        final BufferedWriter w = Files.newBufferedWriter(new File(dir, name).toPath(), StandardCharsets.UTF_8);
        w.write('\uFEFF'); // so that Excel reads the accents
        return w;
    }

    private static void row(final BufferedWriter w, final Object... cells) throws IOException {
        for (int i = 0; i < cells.length; i++) {
            if (i > 0) {
                w.write(',');
            }
            w.write(cell(cells[i]));
        }
        w.write("\r\n");
    }

    static String cell(final Object o) {
        String s = o == null ? "" : o.toString();
        // A deck called "=1+1" is a name, not a formula.
        if (o instanceof String && !s.isEmpty() && "=+-@".indexOf(s.charAt(0)) >= 0) {
            s = "'" + s;
        }
        return s.contains(",") || s.contains("\"") || s.contains("\n") || s.contains("\r")
                ? '"' + s.replace("\"", "\"\"") + '"' : s;
    }
}
