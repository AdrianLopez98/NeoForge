package forge.neo.ui;

import java.io.File;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.function.ToDoubleFunction;

import forge.game.card.CardView;
import forge.item.PaperCard;
import forge.neo.NeoText;
import forge.neo.card.CardImages;
import forge.neo.card.CardNode;
import forge.neo.stats.CardStats;
import forge.neo.stats.CsvExport;
import forge.neo.stats.DeckIdentity;
import forge.neo.stats.DeckStats;
import forge.neo.stats.GameLog;
import forge.neo.stats.GameStore;
import forge.neo.stats.Moments;
import forge.neo.stats.Overview;
import forge.neo.stats.ReplayImporter;
import forge.neo.stats.Tally;
import forge.neo.stats.TurnOrder;
import forge.neo.stats.TurnSeries;
import forge.neo.stats.TurnStory;
import javafx.application.Platform;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.geometry.Rectangle2D;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.TextField;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.shape.Rectangle;

/**
 * The statistics: your games, looked at from far (Overview) to near (one game, one card).
 *
 * <p>Everything leads somewhere: a day to its games, a game to its deck, a deck to its cards. "Back" walks the same way
 * home. The numbers are calculated here from the games ({@link forge.neo.stats}), read once in the background when the
 * screen opens.
 *
 * <p>The rule for every win rate: it always says over how many games and how sure it is, and with fewer than
 * {@link Tally#ENOUGH} it is dimmed and takes part in no ranking.
 */
public class StatsScreen extends StackPane implements CardImages.Listener {

    private enum Tab { OVERVIEW, DECKS, CARDS, GAMES }

    private static final DateTimeFormatter WHEN = DateTimeFormatter.ofPattern("d MMM yyyy, HH:mm", Locale.ENGLISH);
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH);
    private static final int GAMES_PAGE = 15;
    private static final int CARDS_PAGE = 12;

    private final Runnable onExit;
    private final double cardWidth;
    private final BorderPane frame = new BorderPane();
    private final Overlay overlay = new Overlay();
    private final HBox tabs = new HBox(6);
    private final HBox filters = new HBox(8);
    private final ComboBox<String> modes = new ComboBox<>();
    private final ComboBox<String> years = new ComboBox<>();
    private final Label subtitle = new Label();
    private final Button importButton = secondary("history.import", this::importReplays);
    private final Button exportButton = secondary("history.export", this::export);
    private final ScrollPane scroll = new ScrollPane();

    private List<GameLog> all = List.of();
    private List<GameLog> games = List.of();
    private Tab tab = Tab.OVERVIEW;
    /** The page on screen, and those behind it. Each one knows how to draw itself again. */
    private Supplier<Region> page;
    private final Deque<Behind> behind = new ArrayDeque<>();

    /** A page to go back to, and how far down it was. */
    private record Behind(Supplier<Region> page, double at) {
    }

    /** The deck to open with, by identity, when coming from the deck list. */
    private final String firstDeck;
    private final Map<ImageView, String> waiting = new LinkedHashMap<>();
    /** The replays still there, by game. */
    private Map<String, java.io.File> replays = Map.of();
    private final java.util.function.Consumer<java.io.File> onWatch;
    private boolean loading = true;
    private boolean filling;

    /**
     * @param deckId  go straight to this deck, or null
     * @param onWatch plays a replay and comes back here
     */
    public StatsScreen(final double cardWidth, final String deckId, final Runnable onExit,
                       final java.util.function.Consumer<java.io.File> onWatch) {
        this.onWatch = onWatch;
        this.cardWidth = cardWidth;
        this.firstDeck = deckId;
        this.onExit = onExit;
        getStyleClass().addAll("table-root", "home", "stats");
        scroll.getStyleClass().add("dialog-scroll");
        scroll.setFitToWidth(true);
        scroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        frame.setTop(header());
        frame.setCenter(scroll);
        frame.setBottom(BackBar.of(this::back, importButton, exportButton));
        importButton.setVisible(false);
        exportButton.setVisible(false);
        getChildren().addAll(frame, overlay);
        CardZoom.install(this);
        scroll.setContent(message(NeoText.get("history.loading"), ""));
        load(null);
        sceneProperty().addListener((o, was, is) -> {
            if (is != null) {
                CardImages.addListener(this);
            } else {
                CardImages.removeListener(this);
            }
        });
    }

    // --- getting the games ---------------------------------------------

    private void load(final Runnable then) {
        final Thread t = new Thread(() -> {
            GameStore.flush();
            final long t0 = System.nanoTime();
            final List<GameLog> read = ReplayImporter.refresh(GameStore.mine().load(), GameStore.mine());
            ReplayImporter.findDecks(read, GameStore.mine());
            read.forEach(g -> DeckIdentity.findLands(g.deck));
            int missing = 0;
            Map<String, java.io.File> there = Map.of();
            try {
                missing = ReplayImporter.pending(read);
                there = ReplayImporter.replays(read);
            } catch (final RuntimeException e) {
                System.err.println("[stats] replays: " + e);
            }
            System.out.println("[stats] " + read.size() + " games read in " + (System.nanoTime() - t0) / 1_000_000 + " ms");
            final int pending = missing;
            final Map<String, java.io.File> watchable = there;
            Platform.runLater(() -> {
                replays = watchable;
                loaded(read, pending);
                if (then != null) {
                    then.run();
                }
            });
        }, "neo-stats-load");
        t.setDaemon(true);
        t.start();
    }

    private void loaded(final List<GameLog> read, final int replays) {
        all = read;
        loading = false;
        importButton.setVisible(replays > 0);
        importButton.setManaged(replays > 0);
        importButton.setText(NeoText.get("history.import", replays));
        exportButton.setVisible(!all.isEmpty());
        filling = true;
        final String mode = modes.getValue();
        final String year = years.getValue();
        modes.getItems().setAll(NeoText.get("history.allModes"));
        final Set<String> kinds = new LinkedHashSet<>(new Overview(all).by(StatsScreen::kind).keySet());
        modes.getItems().addAll(kinds);
        years.getItems().setAll(NeoText.get("history.allTime"));
        final Set<Integer> found = new TreeSet<>(Comparator.reverseOrder());
        all.forEach(g -> found.add(day(g).getYear()));
        found.forEach(y -> years.getItems().add(String.valueOf(y)));
        modes.setValue(modes.getItems().contains(mode) ? mode : modes.getItems().get(0));
        years.setValue(years.getItems().contains(year) ? year : years.getItems().get(0));
        filling = false;
        filter();
        if (page == null) {
            page = tabPage(Tab.valueOf(System.getProperty("neo.stats.tab", "OVERVIEW")));
            final DeckStats d = firstDeck == null ? null : deck(firstDeck);
            if (d != null) {
                tab = Tab.DECKS;
                page = () -> deckPage(firstDeck);
            } else if (firstDeck != null) {
                page = () -> message(NeoText.get("history.deck.none"), NeoText.get("history.deck.noneText"));
            }
            debugPage();
        }
        show();
    }

    /** Only for screenshots: {@code -Dneo.stats.page=deck|card|game|year}. */
    private void debugPage() {
        final String p = System.getProperty("neo.stats.page");
        if (p == null || games.isEmpty()) {
            return;
        }
        switch (p) {
            case "deck" -> page = () -> deckPage(DeckStats.of(games).get(0).id);
            case "card" -> {
                final CardStats c = CardStats.of(games).stream().filter(x -> !x.land)
                        .max(Comparator.comparingInt(x -> x.timesCast)).orElseThrow();
                page = () -> cardPage(c.name, null);
            }
            case "game" -> page = () -> gamePage(games.stream()
                    .max(Comparator.comparingInt(g -> g.events.size())).orElseThrow());
            case "year" -> page = this::yearPage;
            default -> {
            }
        }
    }

    private void filter() {
        final String mode = modes.getSelectionModel().getSelectedIndex() <= 0 ? null : modes.getValue();
        final Integer year = year();
        final List<GameLog> out = new ArrayList<>();
        for (final GameLog g : all) {
            if ((mode == null || mode.equals(kind(g))) && (year == null || day(g).getYear() == year)) {
                out.add(g);
            }
        }
        games = out;
    }

    private Integer year() {
        return years.getSelectionModel().getSelectedIndex() <= 0 ? null : Integer.valueOf(years.getValue());
    }

    private DeckStats deck(final String id) {
        for (final DeckStats d : DeckStats.of(games)) {
            if (d.id.equals(id)) {
                return d;
            }
        }
        return null;
    }

    private static LocalDate day(final GameLog g) {
        return Instant.ofEpochMilli(g.start).atZone(ZoneId.systemDefault()).toLocalDate();
    }

    private static String when(final GameLog g, final DateTimeFormatter f) {
        return Instant.ofEpochMilli(g.start).atZone(ZoneId.systemDefault()).format(f);
    }

    /** What is told apart in "All modes": the format in normal games, the mode in the rest. */
    private static String kind(final GameLog g) {
        final String key = "history.mode." + g.mode;
        final String mode = NeoText.get(key);
        if ("NORMAL".equals(g.mode) || mode.equals(key)) {
            try {
                return forge.neo.match.NeoFormat.valueOf(g.format).getLabel();
            } catch (final IllegalArgumentException e) {
                return g.format;
            }
        }
        return mode;
    }

    // --- moving around ---------------------------------------------------

    private Region header() {
        final Label title = new Label(NeoText.get("history.title"));
        title.getStyleClass().add("home-title");
        subtitle.getStyleClass().add("home-subtitle");
        for (final Tab t : Tab.values()) {
            final Button b = new Button(NeoText.get("history.tab." + t));
            b.getStyleClass().add("segment");
            b.setMinWidth(Region.USE_PREF_SIZE);
            b.setUserData(t);
            b.setOnAction(e -> go(t));
            tabs.getChildren().add(b);
        }
        for (final ComboBox<String> c : List.of(modes, years)) {
            c.getStyleClass().add("neo-combo");
            c.setOnAction(e -> {
                if (!filling) {
                    filter();
                    show();
                }
            });
        }
        filters.getChildren().addAll(modes, years);
        filters.setAlignment(Pos.CENTER_RIGHT);
        tabs.setAlignment(Pos.CENTER_LEFT);
        final HBox row = new HBox(24, new VBox(2, title, subtitle), tabs, gap(), filters);
        row.setAlignment(Pos.CENTER_LEFT);
        row.setPadding(new Insets(18, 30, 8, 30));
        return row;
    }

    private void go(final Tab t) {
        if (loading) {
            return;
        }
        behind.clear();
        page = tabPage(t);
        show();
    }

    private Supplier<Region> tabPage(final Tab t) {
        tab = t;
        return switch (t) {
            case OVERVIEW -> this::overview;
            case DECKS -> this::decks;
            case CARDS -> () -> cards(null);
            case GAMES -> () -> gameList(games, null);
        };
    }

    private void open(final Supplier<Region> next) {
        behind.push(new Behind(page, scroll.getVvalue()));
        page = next;
        show();
    }

    private void back() {
        if (behind.isEmpty()) {
            onExit.run();
        } else {
            final Behind to = behind.pop();
            page = to.page;
            show();
            // The page has to know its height before it can go down.
            scroll.applyCss();
            scroll.layout();
            scroll.setVvalue(to.at);
        }
    }

    private void show() {
        for (final Node n : tabs.getChildren()) {
            n.pseudoClassStateChanged(javafx.css.PseudoClass.getPseudoClass("selected"),
                    n.getUserData() == tab);
        }
        final Tally t = new Overview(games).tally;
        subtitle.setText(NeoText.get(t.games() == 1 ? "history.count.one" : "history.count", number(t.games())));
        waiting.clear();
        final Region r = all.isEmpty() ? empty()
                : games.isEmpty() ? message(NeoText.get("history.nothing"), NeoText.get("history.nothingText"))
                : page.get();
        r.setPadding(new Insets(8, 30, 24, 30));
        scroll.setContent(r);
        scroll.setVvalue(0);
        tabs.setDisable(all.isEmpty());
        filters.setVisible(!all.isEmpty());
    }

    // --- overview ----------------------------------------------------------

    private Region overview() {
        final Overview o = new Overview(games);
        final HBox tiles = tiles(
                tile(o.tally.games(), v -> number(Math.round(v)),
                        NeoText.get(o.tally.games() == 1 ? "history.tile.game" : "history.tile.games"), null),
                tile(o.tally.percent(), v -> Math.round(v) + "%", NeoText.get("history.tile.won", o.tally.margin()),
                        o.tally),
                tile(Math.abs(o.streak), v -> String.valueOf(Math.round(v)), NeoText.get(
                        o.streak < 0 ? "history.tile.lostRow" : "history.tile.wonRow", o.bestStreak), null),
                tile(o.averageTurns, v -> String.format(Locale.ENGLISH, "%.1f", v), NeoText.get("history.tile.turns",
                        Math.round(o.averageMinutes)), null));

        final Integer year = year();
        final LocalDate today = LocalDate.now();
        final LocalDate from = year == null ? today.minusWeeks(52) : LocalDate.of(year, 1, 1);
        final LocalDate to = year == null ? today : LocalDate.of(year, 12, 31);
        final Map<LocalDate, List<GameLog>> visible = new LinkedHashMap<>(o.days.subMap(from, true, to, true));
        final StatsCharts.Heatmap heat = new StatsCharts.Heatmap(visible, from, to, d ->
                open(() -> gameList(new Overview(games).days.getOrDefault(d, List.of()),
                        NeoText.get("history.games.day", d.format(DAY)))));
        final StatsCharts.HeatLegend legend = new StatsCharts.HeatLegend();
        final Button byGames = segment("history.heat.byGames");
        final Button byRate = segment("history.heat.byRate");
        select(byGames, true);
        byGames.setOnAction(e -> {
            select(byGames, true);
            select(byRate, false);
            heat.setByRate(false);
            legend.setByRate(false);
        });
        byRate.setOnAction(e -> {
            select(byGames, false);
            select(byRate, true);
            heat.setByRate(true);
            legend.setByRate(true);
        });
        final Label title = caption(NeoText.get(year == null ? "history.heat.year" : "history.heat.in", year));
        final Button review = secondary("history.year.open", () -> open(this::yearPage));
        review.setText(NeoText.get("history.year.open", year == null ? today.getYear() : year));
        final HBox foot = new HBox(8, byGames, byRate, gap(), legend, gap(), review);
        foot.setAlignment(Pos.CENTER_LEFT);
        final VBox heatPanel = panel(title, heat, foot);

        final HBox row1 = row(
                ratePanel(games, Map.of(), "history.line.title"),
                panel(caption(NeoText.get("history.when")), whenBars(o)),
                records(o));
        final List<Region> bottom = new ArrayList<>();
        bottom.add(panel(caption(NeoText.get("history.byMode")), tallyBars(o.by(StatsScreen::kind), 6)));
        final Map<String, Tally> commanders = DeckStats.commandersFaced(games);
        if (!commanders.isEmpty()) {
            bottom.add(panel(caption(NeoText.get("history.faced.commanders")), tallyBars(commanders, 6)));
        }
        final Map<String, Tally> decks = DeckStats.decksFaced(games);
        if (!decks.isEmpty()) {
            bottom.add(panel(caption(NeoText.get("history.faced.decks")), tallyBars(decks, 6)));
        }
        final HBox row2 = row(bottom.toArray(new Region[0]));
        return new VBox(14, tiles, heatPanel, row1, row2);
    }

    private Region ratePanel(final List<GameLog> of, final Map<Integer, String> marks, final String title) {
        final int window = of.size() < 60 ? Math.max(1, of.size() / 3) : Math.min(100, Math.max(20, of.size() / 12));
        final VBox p = panel(caption(NeoText.get(title)));
        if (of.size() < Tally.ENOUGH) {
            p.getChildren().add(dim(NeoText.get("history.line.few", Tally.ENOUGH)));
        } else {
            p.getChildren().addAll(new StatsCharts.RateLine(Overview.rolling(of, window), window, marks),
                    dim(NeoText.get("history.line.window", window)));
        }
        return p;
    }

    private static Region whenBars(final Overview o) {
        final List<StatsCharts.Bar> bars = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            final int n = o.partOfDay[(i + 1) % 4]; // morning first, night last
            bars.add(new StatsCharts.Bar(NeoText.get("history.part." + (i + 1) % 4), n, number(n), null));
        }
        final int[] week = new int[7];
        o.days.forEach((d, l) -> week[d.getDayOfWeek().ordinal()] += l.size());
        int best = 0;
        for (int i = 1; i < 7; i++) {
            best = week[i] > week[best] ? i : best;
        }
        return new VBox(8, new StatsCharts.Bars(bars, 0, 90, null), dim(NeoText.get("history.when.best",
                java.time.DayOfWeek.of(best + 1).getDisplayName(java.time.format.TextStyle.FULL, Locale.ENGLISH))));
    }

    /** Bars of games, with the record at the side. */
    private static Region tallyBars(final Map<String, Tally> of, final int most) {
        final List<StatsCharts.Bar> bars = new ArrayList<>();
        of.forEach((name, t) -> {
            if (bars.size() < most) {
                bars.add(new StatsCharts.Bar(name, t.games(), NeoText.get("history.record", t.won(), t.games()),
                        name + "\n" + rate(t)));
            }
        });
        return new StatsCharts.Bars(bars, 0, 170, null);
    }

    private Region records(final Overview o) {
        final VBox p = panel(caption(NeoText.get("history.records")));
        final GameLog fast = o.fastestWin();
        final GameLog slow = o.longest();
        final GameLog hit = o.biggestHitGame();
        if (fast != null) {
            p.getChildren().add(record("history.record.fast", NeoText.get("history.turn", Overview.rounds(fast)), fast));
        }
        if (slow != null) {
            p.getChildren().add(record("history.record.long", NeoText.get("history.turn", Overview.rounds(slow)), slow));
        }
        if (hit != null) {
            final GameLog.Event e = Overview.biggestHit(hit, true);
            p.getChildren().add(record("history.record.hit", e.n + (e.c == null ? "" : ", " + e.c), hit));
        }
        p.getChildren().add(record("history.record.streak", number(o.bestStreak), null));
        final Map.Entry<LocalDate, List<GameLog>> busy = o.days.entrySet().stream()
                .max(Comparator.comparingInt(e -> e.getValue().size())).orElse(null);
        if (busy != null) {
            final Region r = record("history.record.day", NeoText.get("history.record.dayValue", busy.getValue().size(),
                    busy.getKey().format(DAY)), null);
            link(r, () -> open(() -> gameList(new Overview(games).days.getOrDefault(busy.getKey(), List.of()),
                    NeoText.get("history.games.day", busy.getKey().format(DAY)))));
            p.getChildren().add(r);
        }
        return p;
    }

    private Region record(final String key, final String value, final GameLog g) {
        final Label v = strong(value);
        final HBox r = new HBox(10, dim(NeoText.get(key)), gap(), v);
        r.getStyleClass().add("stats-row");
        r.setAlignment(Pos.CENTER_LEFT);
        if (g != null) {
            link(r, () -> open(() -> gamePage(g)));
        }
        return r;
    }

    // --- decks ---------------------------------------------------------------

    private Region decks() {
        final VBox list = new VBox(8);
        int i = 0;
        for (final DeckStats d : DeckStats.of(games)) {
            final Label name = strong(d.name());
            name.getStyleClass().add("stats-big");
            final Label who = dim(d.commanders().isEmpty() ? NeoText.get("history.last", when(d.last(), DAY))
                    : String.join(" + ", d.commanders()) + "  \u00b7  " + NeoText.get("history.last", when(d.last(), DAY)));
            final VBox text = new VBox(2, name, who);
            text.setMinWidth(0);
            text.setAlignment(Pos.CENTER_LEFT);
            HBox.setHgrow(text, Priority.ALWAYS);
            final HBox r = new HBox(16, art(cover(d), 96, 60), text, lastGames(d.games, 10),
                    new StatsCharts.RateBar(d.tally, 150), fixed(rateLabel(d.tally), 170));
            r.setAlignment(Pos.CENTER_LEFT);
            r.getStyleClass().addAll("stats-row", "stats-card");
            link(r, () -> open(() -> deckPage(d.id)));
            Anim.dealIn(r, Math.min(i++, 10), 1, false);
            list.getChildren().add(r);
        }
        return list;
    }

    /** The commander, or the card that has done the most. */
    private static String cover(final DeckStats d) {
        if (!d.commanders().isEmpty()) {
            return d.commanders().get(0);
        }
        return CardStats.of(d.games).stream().filter(c -> !c.land)
                .max(Comparator.comparingLong((CardStats c) -> c.damage).thenComparingInt(c -> c.timesCast))
                .map(c -> c.name).orElse(null);
    }

    /** W, L and D of the latest games, oldest first. */
    private static HBox lastGames(final List<GameLog> of, final int n) {
        final HBox b = new HBox(3);
        b.setAlignment(Pos.CENTER_LEFT);
        for (final GameLog g : of.subList(Math.max(0, of.size() - n), of.size())) {
            b.getChildren().add(chip(g));
        }
        return b;
    }

    private static Label chip(final GameLog g) {
        final Label l = new Label(NeoText.get(g.won() ? "history.w" : g.draw() ? "history.d" : "history.l"));
        l.getStyleClass().addAll("stats-chip", g.won() ? "stats-won" : g.draw() ? "stats-drawn" : "stats-lost");
        l.setMinWidth(UiScale.px(28));
        l.setPrefWidth(UiScale.px(28));
        return l;
    }

    private Region deckPage(final String id) {
        final DeckStats d = deck(id);
        if (d == null) {
            return message(NeoText.get("history.nothing"), NeoText.get("history.nothingText"));
        }
        final Label name = new Label(d.name());
        name.getStyleClass().add("home-title");
        final HBox last = lastGames(d.games, 10);
        last.getChildren().add(0, dim(NeoText.get("history.lastTen") + " "));
        final HBox buttons = new HBox(8,
                secondary("history.deck.cards", () -> open(() -> cards(id))),
                secondary("history.deck.games", () -> open(() -> gameList(d.games, d.name()))));
        final VBox head = new VBox(8, name);
        if (!d.commanders().isEmpty()) {
            head.getChildren().add(commanders(d));
        }
        head.getChildren().addAll(last, buttons);
        head.setAlignment(Pos.CENTER_LEFT);
        HBox.setHgrow(head, Priority.ALWAYS);
        final HBox banner = new HBox(22, art(cover(d), 300, 170), head,
                tile(d.tally.games(), v -> number(Math.round(v)),
                        NeoText.get(d.tally.games() == 1 ? "history.tile.game" : "history.tile.games"), null),
                tile(d.tally.percent(), v -> Math.round(v) + "%", NeoText.get("history.tile.wonShort",
                        d.tally.margin()), d.tally));
        banner.setAlignment(Pos.CENTER_LEFT);
        banner.setFillHeight(false);
        banner.getStyleClass().add("stats-panel");

        final Map<Integer, String> marks = new LinkedHashMap<>();
        for (int i = 1; i < d.versions.size(); i++) {
            final DeckStats.Version v = d.versions.get(i);
            marks.put(v.firstGame, NeoText.get("history.version", v.added.size(), v.removed.size())
                    + changes("+ ", v.added) + changes("\u2212 ", v.removed));
        }

        final VBox opening = panel(caption(NeoText.get("history.opening")),
                fact("history.opening.mulligans", Math.round(d.mulliganRate() * 100) + "%"),
                fact("history.opening.lands", decimal(d.landsKept())),
                fact("history.opening.lands4", decimal(d.landsBy(4))),
                fact("history.opening.play", rate(d.onThePlay)),
                fact("history.opening.draw", rate(d.onTheDraw)));
        if (d.commanderCasts() >= 0) {
            opening.getChildren().add(fact("history.commander.casts", decimal(d.commanderCasts())));
        }
        final Region rates = ratePanel(d.games, marks, "history.line.version");
        final Map<String, Tally> against = d.matchups();
        final HBox row = against.isEmpty() ? row(rates, opening)
                : row(rates, opening, panel(caption(NeoText.get("history.matchups")), tallyBars(against, 7)));
        return new VBox(14, banner, row, stars(d));
    }

    /** Who leads the deck; each leads to its statistics in this deck. */
    private Region commanders(final DeckStats d) {
        final FlowPane out = new FlowPane(8, 6);
        out.setAlignment(Pos.CENTER_LEFT);
        out.getChildren().add(dim(NeoText.get(d.commanders().size() == 1 ? "history.commander" : "history.commanders")));
        for (final String c : d.commanders()) {
            final Button b = new Button(c + "  \u203a");
            b.setMnemonicParsing(false);
            b.getStyleClass().add("stats-commander");
            b.setTooltip(new javafx.scene.control.Tooltip(NeoText.get("history.commander.open")));
            b.setOnAction(e -> open(() -> cardPage(c, d.id)));
            out.getChildren().add(b);
        }
        return out;
    }

    private static String changes(final String sign, final List<String> cards) {
        final StringBuilder sb = new StringBuilder();
        for (final String c : cards.subList(0, Math.min(6, cards.size()))) {
            sb.append('\n').append(sign).append(c);
        }
        return cards.size() > 6 ? sb.append("\n\u2026").toString() : sb.toString();
    }

    /** The cards that carry the deck, and the ones to think about. Only with enough games: ten is little enough. */
    private Region stars(final DeckStats d) {
        final List<CardStats> known = new ArrayList<>();
        for (final CardStats c : CardStats.of(d.games)) {
            if (!c.land && c.seen.enough()) {
                known.add(c);
            }
        }
        final FlowPane best = new FlowPane(16, 12);
        final FlowPane worst = new FlowPane(16, 12);
        final Set<String> used = new LinkedHashSet<>();
        star(best, used, known, c -> c.damage, 1, c -> NeoText.get("history.star.damage", number(c.damage)), d.id);
        star(best, used, known, c -> c.seen.interval()[0] - d.tally.rate() * 0.5, -1,
                c -> NeoText.get("history.star.drawn", c.seen.percent(), c.seen.margin()), d.id);
        star(best, used, known, c -> c.timesCast, 1, c -> NeoText.get("history.star.cast", c.timesCast), d.id);
        star(worst, used, known, CardStats::stuckRate, 0.25,
                c -> NeoText.get("history.look.stuck", Math.round(c.stuckRate() * 100)), d.id);
        star(worst, used, known, c -> 1 - c.cast.games() / (double) c.seen.games(), 0.5,
                c -> NeoText.get("history.look.uncast", c.cast.games(), c.seen.games()), d.id);
        star(worst, used, known, CardStats::held, 2,
                c -> NeoText.get("history.look.held", decimal(c.held())), d.id);
        final Label none = dim(NeoText.get("history.star.none", Tally.ENOUGH));
        return row(panel(caption(NeoText.get("history.star")), best.getChildren().isEmpty() ? none : best),
                panel(caption(NeoText.get("history.look")), worst.getChildren().isEmpty()
                        ? dim(NeoText.get(known.isEmpty() ? "history.star.none" : "history.look.none", Tally.ENOUGH))
                        : worst));
    }

    private void star(final FlowPane to, final Set<String> used, final List<CardStats> from,
                      final ToDoubleFunction<CardStats> score, final double atLeast,
                      final Function<CardStats, String> why, final String deckId) {
        from.stream().filter(c -> !used.contains(c.name) && score.applyAsDouble(c) >= atLeast)
                .max(Comparator.comparingDouble(score)).ifPresent(c -> {
                    used.add(c.name);
                    final Label name = strong(c.name);
                    final Label text = dim(why.apply(c));
                    final double w = UiScale.px(142);
                    final VBox box = new VBox(5, cardNode(c.name, w), name, text);
                    for (final Label l : List.of(name, text)) {
                        l.setWrapText(true);
                        l.setMaxWidth(w);
                    }
                    link(box, () -> open(() -> cardPage(c.name, deckId)));
                    Anim.dealIn(box, used.size(), 6, true);
                    to.getChildren().add(box);
                });
    }

    // --- cards ---------------------------------------------------------------

    private enum CardSort { NAME, OPENING, DRAWN, CAST, TURN, WON, DAMAGE }

    private Region cards(final String deckId) {
        final List<DeckStats> decks = DeckStats.of(games);
        final ComboBox<String> which = new ComboBox<>();
        which.getStyleClass().add("neo-combo");
        which.getItems().add(NeoText.get("history.cards.allDecks"));
        decks.forEach(d -> which.getItems().add(d.name()));
        final TextField search = new TextField();
        search.setPromptText(NeoText.get("history.cards.search"));
        search.getStyleClass().add("text-input");
        search.setPrefColumnCount(20);
        final CheckBox lands = new CheckBox(NeoText.get("history.cards.lands"));
        lands.getStyleClass().add("neo-check");

        final VBox body = new VBox(14);
        final CardSort[] sort = {CardSort.DRAWN};
        final Runnable[] fill = new Runnable[1];
        int start = 0;
        for (int i = 0; i < decks.size(); i++) {
            start = decks.get(i).id.equals(deckId) ? i + 1 : start;
        }
        which.getSelectionModel().select(start);
        fill[0] = () -> {
            final int at = which.getSelectionModel().getSelectedIndex();
            final DeckStats d = at <= 0 ? null : decks.get(at - 1);
            final List<GameLog> of = d == null ? games : d.games;
            final String q = search.getText().trim().toLowerCase(Locale.ROOT);
            final List<CardStats> shown = new ArrayList<>();
            for (final CardStats c : CardStats.of(of)) {
                if ((lands.isSelected() || !c.land) && c.name.toLowerCase(Locale.ROOT).contains(q)) {
                    shown.add(c);
                }
            }
            final Tally base = new Tally();
            of.stream().filter(g -> g.detailed).forEach(base::add);
            final List<CardStats> seen = new ArrayList<>(shown);
            seen.removeIf(c -> c.seen.games() == 0);
            final String id = d == null ? null : d.id;
            body.getChildren().setAll(
                    panel(caption(NeoText.get("history.scatter")),
                            new StatsCharts.Scatter(seen, base.rate(), c -> open(() -> cardPage(c.name, id))),
                            dim(NeoText.get("history.scatter.legend", Tally.ENOUGH))),
                    cardTable(shown, id, sort, fill));
        };
        which.setOnAction(e -> fill[0].run());
        lands.setOnAction(e -> fill[0].run());
        search.textProperty().addListener((o, was, is) -> fill[0].run());
        fill[0].run();
        final HBox tools = new HBox(14, which, search, lands);
        tools.setAlignment(Pos.CENTER_LEFT);
        return new VBox(14, tools, body);
    }

    private Region cardTable(final List<CardStats> cards, final String deckId, final CardSort[] sort,
                             final Runnable[] refresh) {
        final Comparator<CardStats> by = switch (sort[0]) {
            case NAME -> Comparator.comparing(c -> c.name);
            case OPENING -> Comparator.comparingInt((CardStats c) -> c.timesOpening).reversed();
            case DRAWN -> Comparator.comparingInt((CardStats c) -> c.timesDrawn).reversed();
            case CAST -> Comparator.comparingInt((CardStats c) -> c.timesCast).reversed();
            case TURN -> Comparator.comparingDouble(c -> c.timesCast == 0 ? 999 : c.castTurn());
            // The ones that can be judged, by the lowest they can be; the rest after.
            case WON -> Comparator.comparing((CardStats c) -> !c.seen.enough())
                    .thenComparing(Comparator.comparingDouble((CardStats c) -> c.seen.interval()[0]).reversed());
            case DAMAGE -> Comparator.comparingLong((CardStats c) -> c.damage).reversed();
        };
        cards.sort(by.thenComparing(c -> c.name));
        final HBox head = new HBox(10);
        head.setAlignment(Pos.CENTER_LEFT);
        for (final CardSort s : CardSort.values()) {
            final Label l = caption(NeoText.get("history.col." + s));
            l.getStyleClass().add("stats-col");
            if (s == sort[0]) {
                l.getStyleClass().add("stats-col-on");
            }
            l.setOnMouseClicked(e -> {
                sort[0] = s;
                refresh[0].run();
            });
            head.getChildren().add(column(l, s));
        }
        head.setPadding(new Insets(0, 8, 0, 8));
        final VBox rows = new VBox(2);
        final Pager[] pager = new Pager[1];
        final Runnable paint = () -> {
            rows.getChildren().clear();
            for (final CardStats c : cards.subList(pager[0].from(), pager[0].to())) {
                final HBox r = new HBox(10,
                        column(strong(c.name), CardSort.NAME),
                        column(plain(number(c.timesOpening)), CardSort.OPENING),
                        column(plain(number(c.timesDrawn)), CardSort.DRAWN),
                        column(plain(number(c.timesCast)), CardSort.CAST),
                        column(plain(c.timesCast == 0 ? "\u2013" : "T" + decimal(c.castTurn())), CardSort.TURN),
                        column(rateLabel(c.seen), CardSort.WON),
                        column(plain(number(c.damage)), CardSort.DAMAGE));
                r.setAlignment(Pos.CENTER_LEFT);
                r.getStyleClass().add("stats-row");
                link(r, () -> open(() -> cardPage(c.name, deckId)));
                rows.getChildren().add(r);
            }
        };
        pager[0] = new Pager(CARDS_PAGE, paint);
        pager[0].setTotal(cards.size());
        paint.run(); // the pager only tells of changes
        return panel(caption(NeoText.get("history.cards.table", number(cards.size()))), head, rows, pager[0]);
    }

    private static Region column(final Label l, final CardSort s) {
        final HBox b = new HBox(l);
        final double w = UiScale.px(s == CardSort.WON ? 172 : 108);
        if (s == CardSort.NAME) {
            HBox.setHgrow(b, Priority.ALWAYS);
            b.setPrefWidth(UiScale.px(240));
        } else {
            b.setMinWidth(w);
            b.setPrefWidth(w);
            b.setAlignment(Pos.CENTER_RIGHT);
        }
        return b;
    }

    private Region cardPage(final String name, final String deckId) {
        final DeckStats only = deckId == null ? null : deck(deckId);
        final List<GameLog> of = only == null ? games : only.games;
        final CardStats c = CardStats.of(of).stream().filter(x -> x.name.equals(name)).findFirst().orElse(null);
        if (c == null) {
            return message(name, NeoText.get("history.nothingText"));
        }
        final Label title = new Label(name);
        title.getStyleClass().add("home-title");
        final Label where = dim(only == null ? NeoText.get("history.card.everywhere", c.inDeck.games())
                : NeoText.get("history.card.in", only.name(), c.inDeck.games()));
        // A commander waits in the command zone: what is about the hand and the library would be all zeros.
        final boolean leads = of.stream().filter(g -> g.detailed && g.deck.cards.containsKey(name))
                .allMatch(g -> g.deck.commanders.contains(name)) && c.timesOpening + c.timesDrawn == 0;
        final VBox life = leads ? panel(caption(NeoText.get("history.card.command")),
                fact("history.card.cast", times(c.timesCast)),
                fact("history.commander.casts", decimal(c.timesCast / (double) Math.max(1, c.inDeck.games()))),
                fact("history.card.turn", c.timesCast == 0 ? "\u2013" : "T" + decimal(c.castTurn())),
                fact("history.card.uncast", NeoText.get("history.of", c.neverSeen.games(), c.inDeck.games())))
                : panel(caption(NeoText.get("history.card.life")),
                fact("history.card.opening", times(c.timesOpening)),
                fact("history.card.drawn", times(c.timesDrawn)),
                fact("history.card.fetched", times(c.timesFetched)),
                fact("history.card.cast", times(c.timesCast)),
                fact("history.card.turn", c.timesCast == 0 ? "\u2013" : "T" + decimal(c.castTurn())),
                fact("history.card.held", c.held() < 0 ? "\u2013" : NeoText.get("history.turns", decimal(c.held()))),
                fact("history.card.stuck", times(c.timesLeftInHand)),
                fact("history.card.sent", times(c.timesSentBack)),
                fact("history.card.never", NeoText.get("history.of", c.neverSeen.games(), c.inDeck.games())));
        final VBox table = panel(caption(NeoText.get("history.card.table")),
                fact("history.card.damage", number(c.damage)),
                fact("history.card.damagePlayers", number(c.damageToPlayers)),
                fact("history.card.died", times(c.timesDied)),
                fact("history.card.countered", times(c.timesCountered)),
                fact("history.card.discarded", times(c.timesDiscarded)));
        final VBox won = panel(caption(NeoText.get("history.card.won")));
        for (final Map.Entry<String, Tally> e : Map.of("opening", c.opening, "seen", c.seen, "cast", c.cast,
                "without", c.neverSeen).entrySet().stream()
                .filter(e -> !leads || "cast".equals(e.getKey()) || "without".equals(e.getKey())).sorted(Comparator.comparingInt(
                    e -> List.of("opening", "seen", "cast", "without").indexOf(e.getKey()))).toList()) {
            final HBox r = new HBox(12, fixed(dim(NeoText.get(leads && "without".equals(e.getKey())
                    ? "history.card.won.uncast" : "history.card.won." + e.getKey())), 230),
                    new StatsCharts.RateBar(e.getValue(), 130), fixed(rateLabel(e.getValue()), 165));
            r.setAlignment(Pos.CENTER_LEFT);
            won.getChildren().add(r);
        }
        final Label caution = dim(NeoText.get("history.card.caution"));
        caution.setWrapText(true);
        won.getChildren().add(caution);
        final CardNode node = cardNode(name, UiScale.px(230));
        Anim.dealIn(node, 0, 1, true);
        final List<GameLog> with = new ArrayList<>();
        for (final GameLog g : of) {
            if (g.events.stream().anyMatch(e -> e.p == g.me && name.equals(e.c))) {
                with.add(g);
            }
        }
        final VBox right = new VBox(14, new VBox(2, title, where), row(life, table), won,
                new HBox(secondary("history.card.games", () -> open(() -> gameList(with, name)))));
        HBox.setHgrow(right, Priority.ALWAYS);
        final HBox out = new HBox(28, node, right);
        out.setAlignment(Pos.TOP_LEFT);
        return out;
    }

    // --- games ---------------------------------------------------------------

    private Region gameList(final List<GameLog> of, final String what) {
        final List<GameLog> list = new ArrayList<>(of);
        java.util.Collections.reverse(list);
        final VBox rows = new VBox(4);
        final Pager[] pager = new Pager[1];
        final Runnable paint = () -> {
            rows.getChildren().clear();
            int i = 0;
            for (final GameLog g : list.subList(pager[0].from(), pager[0].to())) {
                final Region r = gameRow(g);
                Anim.dealIn(r, i++, 1, false);
                rows.getChildren().add(r);
            }
        };
        pager[0] = new Pager(GAMES_PAGE, paint);
        pager[0].setTotal(list.size());
        paint.run();
        final Tally t = new Tally();
        list.forEach(t::add);
        final VBox out = new VBox(10);
        if (what != null) {
            final Label title = strong(what);
            title.getStyleClass().add("stats-big");
            final HBox h = new HBox(14, title, rateLabel(t));
            h.setAlignment(Pos.CENTER_LEFT);
            out.getChildren().add(h);
        }
        out.getChildren().addAll(rows, pager[0]);
        return out;
    }

    private Region gameRow(final GameLog g) {
        final Label deck = strong(g.deck.name);
        final List<String> foes = new ArrayList<>();
        g.opponents().forEach(s -> foes.add(s.label()));
        final Label against = dim(NeoText.get("history.against", String.join("  \u00b7  ", foes)));
        final VBox text = new VBox(1, deck, against);
        text.setMinWidth(0);
        HBox.setHgrow(text, Priority.ALWAYS);
        final HBox r = new HBox(14, chip(g), text, fixed(dim(kind(g)), 130),
                fixed(plain(NeoText.get("history.turn", Overview.rounds(g))), 70),
                fixed(dim(NeoText.get("history.minutes", g.minutes())), 70), fixed(dim(when(g, WHEN)), 150));
        r.setAlignment(Pos.CENTER_LEFT);
        r.getStyleClass().addAll("stats-row", "stats-card");
        link(r, () -> open(() -> gamePage(g)));
        return r;
    }

    private Region gamePage(final GameLog g) {
        final Label title = new Label(NeoText.get(g.won() ? "history.game.won" : g.draw() ? "history.game.drawn"
                : g.result == GameLog.Result.CONCEDED ? "history.game.quit" : "history.game.lost",
                Overview.rounds(g)));
        title.getStyleClass().add("home-title");
        final List<String> foes = new ArrayList<>();
        g.opponents().forEach(s -> foes.add(s.label()));
        final Label sub = dim(g.deck.name + "  \u00b7  " + NeoText.get("history.against", String.join("  \u00b7  ", foes))
                + "  \u00b7  " + when(g, WHEN) + "  \u00b7  " + kind(g) + "  \u00b7  "
                + NeoText.get("history.minutes", g.minutes())
                + ("replay".equals(g.source) ? "  \u00b7  " + NeoText.get("history.fromReplay") : ""));
        final HBox head = new HBox(16, chip(g), new VBox(2, title, sub), gap());
        final java.io.File replay = replays.get(g.id);
        if (replay != null && onWatch != null) {
            head.getChildren().add(secondary("history.game.watch", () -> {
                if (replay.isFile()) {
                    onWatch.accept(replay);
                } else {
                    Toast.show(NeoText.get("history.game.watchGone"));
                }
            }));
        }
        if (ReplayImporter.isUnknown(g)) {
            head.getChildren().add(secondary("history.game.whichDeck", () -> findDeck(g)));
        }
        head.getChildren().add(secondary("history.game.deck", () -> open(() -> deckPage(g.deck.id))));
        head.setAlignment(Pos.CENTER_LEFT);
        final VBox out = new VBox(14, head);
        if (!g.detailed || g.events.isEmpty()) {
            out.getChildren().add(dim(NeoText.get("history.game.noDetail")));
            return out;
        }

        final StatsCharts.TurnChart life = new StatsCharts.TurnChart(g);
        final VBox chart = panel(caption(NeoText.get("history.game.chart")), chartChooser(g, life), life);
        HBox.setHgrow(chart, Priority.ALWAYS);
        final VBox moments = panel(caption(NeoText.get("history.game.moments")));
        final TurnOrder order = TurnOrder.of(g);
        final List<Moments.Moment> all = Moments.of(g);
        final VBox list = new VBox(0);
        final List<Moments.Moment> first = mostTelling(all, g.me);
        final java.util.function.Consumer<List<Moments.Moment>> fill = shown -> {
            list.getChildren().clear();
            final Map<Moments.Moment, Region> rows = new java.util.IdentityHashMap<>();
            for (final Moments.Moment m : shown) {
                final Label turn = strong(NeoText.get("history.turn", order.round(m.event().t)));
                final Label what = plain(tell(g, m));
                what.setWrapText(true);
                final HBox r = new HBox(10, fixed(turn, 52), what);
                HBox.setHgrow(what, Priority.ALWAYS);
                r.getStyleClass().addAll("stats-row", "stats-moment");
                r.setOnMouseEntered(e -> life.highlight(m));
                r.setOnMouseExited(e -> life.highlight(null));
                list.getChildren().add(r);
                rows.put(m, r);
            }
            life.setMoments(shown, m -> tell(g, m), m -> {
                rows.values().forEach(r -> r.getStyleClass().remove("stats-lit"));
                if (m != null) {
                    rows.get(m).getStyleClass().add("stats-lit");
                }
            });
        };
        fill.accept(first);
        moments.getChildren().add(list);
        if (all.size() > first.size()) {
            final Button more = secondary("history.moment.all", () -> { });
            more.setText(NeoText.get("history.moment.all", all.size()));
            more.setOnAction(e -> {
                fill.accept(all);
                moments.getChildren().remove(more);
            });
            moments.getChildren().add(more);
        }
        out.getChildren().add(row(chart, moments));

        final FlowPane hand = new FlowPane(8, 8);
        int lands = 0;
        int cards = 0;
        for (final GameLog.Event e : g.events) {
            if (e.k == GameLog.Kind.OPENING) {
                final CardNode n = cardNode(e.c, Math.min(cardWidth, UiScale.px(112)));
                link(n, () -> open(() -> cardPage(e.c, null)));
                Anim.dealIn(n, cards++, 7, true);
                hand.getChildren().add(n);
                lands += g.deck.lands.contains(e.c) ? 1 : 0;
            }
        }
        out.getChildren().add(panel(caption(NeoText.get(g.mulligans == 0 ? "history.game.hand" : "history.game.handMull",
                cards, lands, g.mulligans)), hand));
        out.getChildren().add(turnByTurn(g, life));
        return out;
    }

    /** What the chart of a game shows: kept from one game to the next. */
    private static TurnSeries.Metric charted = TurnSeries.Metric.LIFE;

    private static Region chartChooser(final GameLog g, final StatsCharts.TurnChart chart) {
        if (!TurnSeries.has(g, TurnSeries.Metric.HAND)) {
            return dim(NeoText.get("history.chart.onlyLife"));
        }
        final FlowPane out = new FlowPane(6, 6);
        final Map<TurnSeries.Metric, Button> buttons = new java.util.EnumMap<>(TurnSeries.Metric.class);
        for (final TurnSeries.Metric m : TurnSeries.Metric.values()) {
            final Button b = secondary("history.chart." + m, () -> {
                charted = m;
                buttons.forEach((other, button) -> select(button, other == m));
                chart.show(m);
            });
            b.getStyleClass().add("stats-choice");
            select(b, m == charted);
            buttons.put(m, b);
            out.getChildren().add(b);
        }
        chart.show(charted);
        return out;
    }

    /** How many key moments fit beside the chart. */
    private static final int MOMENTS = 8;

    /**
     * What is shown at first, in order: all about your commander, who fell and the biggest hit; if there is room,
     * the commanders of the others and what was countered.
     */
    private static List<Moments.Moment> mostTelling(final List<Moments.Moment> all, final int me) {
        final Set<Moments.Moment> keep = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
        for (int pass = 0; pass < 3; pass++) {
            for (final Moments.Moment m : all) {
                final int rank = switch (m.what()) {
                    case OUT, HIT -> 0;
                    case COUNTERED -> 2;
                    default -> m.event().p == me ? 0 : 1;
                };
                if (rank == pass && (pass == 0 || keep.size() < MOMENTS)) {
                    keep.add(m);
                }
            }
        }
        return all.stream().filter(keep::contains).toList();
    }

    private static String tell(final GameLog g, final Moments.Moment m) {
        final GameLog.Event e = m.event();
        final boolean mine = e.p == g.me;
        final String who = mine ? NeoText.get("history.you") : seatName(g, e.p);
        switch (m.what()) {
            case HIT -> {
                final String to = e.q == null ? "?" : e.q == g.me ? NeoText.get("history.you.object") : seatName(g, e.q);
                return NeoText.get("history.moment.hit", e.c == null ? who : e.c, e.n, to);
            }
            case OUT -> {
                return NeoText.get(mine ? "history.moment.youOut" : "history.moment.out", who);
            }
            case COUNTERED -> {
                return NeoText.get("history.moment.countered", e.c);
            }
            default -> {
                // An opponent is often called by the commander already: not said twice.
                final String whose = mine ? NeoText.get("history.moment.yours", e.c)
                        : who.equals(e.c) || who.endsWith(" " + e.c) && who.startsWith("#") ? who
                        : NeoText.get("history.moment.theirs", e.c, who);
                return m.face() != null && m.what() != Moments.What.TURNS
                        ? NeoText.get("history.moment.ENTERS_AS", whose, m.face())
                        : NeoText.get("history.moment." + m.what(), whose, m.face());
            }
        }
    }

    /**
     * The whole game as a table: a row for each round, a column for each player in the order they play. Each cell is
     * that player's turn: the cards they played, and the rest in sentences.
     */
    private Region turnByTurn(final GameLog g, final StatsCharts.TurnChart life) {
        final List<Integer> columns = new ArrayList<>();
        final Map<Integer, List<TurnStory.Turn>> rounds = new java.util.TreeMap<>();
        for (final TurnStory.Turn t : TurnStory.of(g)) {
            rounds.computeIfAbsent(t.round, r -> new ArrayList<>()).add(t);
            if (t.owner >= 0 && !columns.contains(t.owner)) {
                columns.add(t.owner);
            }
        }
        final int[] lives = new int[g.seats.size()];
        final int[] outIn = new int[g.seats.size()];
        java.util.Arrays.fill(lives, Integer.MIN_VALUE);
        java.util.Arrays.fill(outIn, Integer.MAX_VALUE);
        final TurnOrder order = TurnOrder.of(g);
        for (final GameLog.Event e : g.events) {
            if (e.p >= 0 && e.p < lives.length) {
                if (e.k == GameLog.Kind.LIFE && lives[e.p] == Integer.MIN_VALUE) {
                    lives[e.p] = e.n;
                } else if (e.k == GameLog.Kind.OUT) {
                    outIn[e.p] = order.round(e.t);
                }
            }
        }
        final VBox p = panel(caption(NeoText.get("history.game.turns")), dim(NeoText.get("history.turns.how")));
        for (final Map.Entry<Integer, List<TurnStory.Turn>> r : rounds.entrySet()) {
            final int[] before = lives.clone();
            for (final TurnStory.Turn t : r.getValue()) {
                t.life.forEach((seat, l) -> lives[seat] = l[1]);
            }
            final HBox row = new HBox(10);
            final Label number = strong(NeoText.get("history.turns.round", r.getKey()));
            number.setMinWidth(Region.USE_PREF_SIZE);
            final Region left = fixed(number, 74);
            ((HBox) left).setAlignment(Pos.TOP_LEFT);
            left.setPadding(new javafx.geometry.Insets(8, 0, 0, 0));
            row.getChildren().add(left);
            for (final int seat : columns) {
                final List<TurnStory.Turn> theirs = r.getValue().stream().filter(t -> t.owner == seat).toList();
                final Region cell = turnCell(g, seat, theirs, before[seat], lives[seat],
                        r.getKey() > outIn[seat] || theirs.isEmpty() && outIn[seat] <= r.getKey());
                HBox.setHgrow(cell, Priority.ALWAYS);
                cell.setPrefWidth(100);
                cell.setMaxWidth(Double.MAX_VALUE);
                if (!theirs.isEmpty()) {
                    cell.setOnMouseEntered(e -> life.highlight(theirs.get(0).number));
                    cell.setOnMouseExited(e -> life.highlight(-1));
                }
                row.getChildren().add(cell);
            }
            p.getChildren().add(row);
        }
        final Map<String, Integer> left = new LinkedHashMap<>();
        g.events.stream().filter(e -> e.k == GameLog.Kind.LEFT_IN_HAND && e.c != null)
                .forEach(e -> left.merge(e.c, 1, Integer::sum));
        if (!left.isEmpty()) {
            p.getChildren().add(sentence("history.turns.left", names(left.entrySet().stream()
                    .map(e -> e.getKey() + (e.getValue() > 1 ? " \u00d7" + e.getValue() : "")).toList())));
        }
        return p;
    }

    private Region turnCell(final GameLog g, final int seat, final List<TurnStory.Turn> turns, final int before,
                            final int after, final boolean gone) {
        final VBox cell = new VBox(6);
        cell.setMinWidth(0);
        cell.getStyleClass().addAll("stats-turn", seat == g.me ? "stats-turn-mine" : "stats-turn-theirs");
        final Label who = strong(seatName(g, seat));
        who.setMinWidth(0);
        final HBox head = new HBox(8, who, gap());
        head.setAlignment(Pos.CENTER_LEFT);
        cell.getChildren().add(head);
        if (gone) {
            cell.getStyleClass().add("stats-turn-gone");
            cell.getChildren().add(dim(NeoText.get("history.turns.gone")));
            return cell;
        }
        if (after != Integer.MIN_VALUE) {
            final Label l = plain(NeoText.get("history.turns.life", String.valueOf(after).replace('-', '\u2212')));
            l.setMinWidth(Region.USE_PREF_SIZE);
            head.getChildren().add(l);
            if (after != before) {
                final Label d = styled((after > before ? "+" : "\u2212") + Math.abs(after - before),
                        after < before ? "stats-down" : "stats-up");
                d.setMinWidth(Region.USE_PREF_SIZE);
                head.getChildren().add(d);
            }
        }
        final FlowPane cards = new FlowPane(5, 5);
        cards.setMinWidth(0);
        cards.setPrefWrapLength(100);
        final List<Region> said = new ArrayList<>();
        for (final TurnStory.Turn t : turns) {
            for (final TurnStory.What w : List.of(TurnStory.What.LAND, TurnStory.What.CAST)) {
                for (final TurnStory.Item i : t.items(seat, w)) {
                    for (int n = 0; n < i.times; n++) {
                        cards.getChildren().add(playedCard(i.card));
                    }
                }
            }
            tell(g, t, seat, said);
            for (final int other : t.did.keySet()) {
                if (other != seat) {
                    // Somebody else, in this turn: an instant, a blocker, something they lost.
                    final List<TurnStory.Item> cast = t.items(other, TurnStory.What.CAST);
                    if (!cast.isEmpty()) {
                        said.add(sentence("history.say.reply", subject(g, other), list(cast)));
                    }
                    tell(g, t, other, said);
                }
            }
        }
        if (!cards.getChildren().isEmpty()) {
            cell.getChildren().add(cards);
        }
        cell.getChildren().addAll(said);
        if (cards.getChildren().isEmpty() && turns.stream().allMatch(t -> t.count(seat, TurnStory.What.CAST) == 0)) {
            cell.getChildren().add(1, dim(NeoText.get("history.turns.nothing")));
        }
        return cell;
    }

    /** Everything but what was played, in sentences. */
    private void tell(final GameLog g, final TurnStory.Turn t, final int seat, final List<Region> said) {
        final String who = subject(g, seat);
        final boolean own = seat == t.owner;
        final Map<TurnStory.What, List<TurnStory.Item>> did = t.did.getOrDefault(seat, Map.of());
        for (final TurnStory.What w : List.of(TurnStory.What.DREW, TurnStory.What.SEARCHED, TurnStory.What.ENTERED,
                TurnStory.What.COUNTERED, TurnStory.What.RETURNED, TurnStory.What.DISCARDED, TurnStory.What.DIED,
                TurnStory.What.LEFT)) {
            final List<TurnStory.Item> of = did.getOrDefault(w, List.of());
            if (!of.isEmpty()) {
                said.add(own ? sentence("history.say." + w, list(of))
                        : sentence("history.say.other." + w, who, list(of)));
            }
        }
        for (final TurnStory.Item i : did.getOrDefault(TurnStory.What.HIT, List.of())) {
            final String to = i.target == g.me ? NeoText.get("history.you.object")
                    : i.target < 0 || i.target >= g.seats.size() ? "?" : g.label(i.target);
            final Region hit = i.card == null ? sentence("history.say.damage", to, i.amount)
                    : sentence("history.say.hit", i.card, to, i.amount);
            if (i.target == g.me) {
                hit.getStyleClass().add("stats-hurt");
            }
            said.add(hit);
        }
        if (!did.getOrDefault(TurnStory.What.OUT, List.of()).isEmpty()) {
            final Region out = sentence(seat == g.me ? "history.moment.youOut" : "history.moment.out", who);
            out.getStyleClass().add("stats-strong");
            said.add(out);
        }
    }

    /** A small picture of the card: its name when you point at it, and what you can see of it when you click. */
    private Region playedCard(final String name) {
        if (paper(name) == null) {
            return plain(name);
        }
        final CardNode n = cardNode(name, UiScale.px(58));
        final javafx.scene.control.Tooltip tip = new javafx.scene.control.Tooltip(name);
        tip.setShowDelay(javafx.util.Duration.millis(150));
        javafx.scene.control.Tooltip.install(n, tip);
        link(n, () -> cardMenu(n, name));
        return n;
    }

    /** Under the card: read it, or see how it does in your decks, if it has ever been in one. */
    private void cardMenu(final CardNode n, final String name) {
        final javafx.scene.control.ContextMenu menu = new javafx.scene.control.ContextMenu();
        menu.getStyleClass().add("card-menu");
        final javafx.scene.control.MenuItem read = new javafx.scene.control.MenuItem(NeoText.get("history.menu.read"));
        read.setOnAction(e -> CardZoom.showWithText(n, n.getCard()));
        final boolean mine = CardStats.of(games).stream().anyMatch(c -> c.name.equals(name));
        final javafx.scene.control.MenuItem stats = new javafx.scene.control.MenuItem(
                NeoText.get(mine ? "history.menu.stats" : "history.menu.noStats"));
        stats.setDisable(!mine);
        stats.setOnAction(e -> open(() -> cardPage(name, null)));
        menu.getItems().addAll(read, stats);
        menu.show(n, javafx.geometry.Side.BOTTOM, 0, 4);
    }

    private static String list(final List<TurnStory.Item> of) {
        return names(of.stream().map(i -> (i.card == null ? "?" : i.card) + (i.times > 1 ? " \u00d7" + i.times : ""))
                .toList());
    }

    /** Many card names have a comma inside: with a comma between them you could not tell where one ends. */
    private static String names(final List<String> of) {
        return String.join(" \u00b7 ", of);
    }

    private static Label sentence(final String key, final Object... args) {
        final Label l = styled(NeoText.get(key, args), "stats-say");
        l.setWrapText(true);
        l.setMinWidth(0);
        l.setMinHeight(Region.USE_PREF_SIZE);
        return l;
    }

    private static String subject(final GameLog g, final int seat) {
        return seat < 0 ? "?" : seatName(g, seat);
    }

    private static String seatName(final GameLog g, final int seat) {
        return seat == g.me ? NeoText.get("history.you")
                : seat < 0 || seat >= g.seats.size() ? "?" : g.label(seat);
    }

    // --- the year --------------------------------------------------------------

    private Region yearPage() {
        final int year = year() == null ? LocalDate.now().getYear() : year();
        final List<GameLog> mine = new ArrayList<>(games);
        mine.removeIf(g -> day(g).getYear() != year);
        if (mine.isEmpty()) {
            return message(NeoText.get("history.nothing"), NeoText.get("history.nothingText"));
        }
        final Overview o = new Overview(mine);
        final Label title = new Label(NeoText.get("history.year.title", year));
        title.getStyleClass().addAll("home-title", "stats-year");
        long minutes = 0;
        for (final GameLog g : mine) {
            minutes += g.minutes();
        }
        final HBox tiles = tiles(
                tile(o.tally.games(), v -> number(Math.round(v)),
                        NeoText.get(o.tally.games() == 1 ? "history.tile.game" : "history.tile.games"), null),
                tile(o.tally.percent(), v -> Math.round(v) + "%", NeoText.get("history.tile.won", o.tally.margin()),
                        o.tally),
                tile(minutes / 60.0, v -> number(Math.round(v)), NeoText.get("history.year.hours"), null),
                tile(o.bestStreak, v -> String.valueOf(Math.round(v)), NeoText.get("history.year.streak"), null));

        final FlowPane cards = new FlowPane(18, 18);
        cards.setAlignment(Pos.CENTER);
        final DeckStats deck = DeckStats.of(mine).get(0);
        yearCard(cards, "history.year.deck", cover(deck), deck.name(),
                NeoText.get("history.record", deck.tally.won(), deck.tally.games()), () -> deckPage(deck.id));
        // Not a commander: it is always at hand, so it would win every year.
        final Set<String> commanders = new LinkedHashSet<>();
        mine.forEach(g -> commanders.addAll(g.deck.commanders));
        CardStats.of(mine).stream().filter(c -> !c.land && c.timesCast > 0 && !commanders.contains(c.name))
                .max(Comparator.comparingInt(c -> c.timesCast)).ifPresent(c ->
                        yearCard(cards, "history.year.card", c.name, c.name,
                                NeoText.get("history.star.cast", c.timesCast), () -> cardPage(c.name, null)));
        // The one that beat you most; with three games at least, or anybody could be a nemesis.
        DeckStats.matchups(mine).entrySet().stream().filter(e -> e.getValue().games() >= 3 && e.getValue().lost() > 0)
                .max(Comparator.comparingInt(e -> e.getValue().lost())).ifPresent(e ->
                        yearCard(cards, "history.year.nemesis", e.getKey().split(" \\+ ")[0], e.getKey(),
                                NeoText.get("history.year.nemesisText", e.getValue().lost(), e.getValue().games()), null));
        final GameLog hit = o.biggestHitGame();
        if (hit != null) {
            final GameLog.Event e = Overview.biggestHit(hit, true);
            yearCard(cards, "history.year.moment", e.c, NeoText.get("history.year.momentText", e.n),
                    (e.c == null ? "" : e.c + ", ") + when(hit, DAY), () -> gamePage(hit));
        }
        final VBox out = new VBox(20, title, tiles, cards);
        out.setAlignment(Pos.TOP_CENTER);
        return out;
    }

    private void yearCard(final FlowPane to, final String key, final String card, final String name,
                          final String text, final Supplier<Region> opens) {
        final double w = UiScale.px(190);
        final Label big = strong(name);
        big.getStyleClass().add("stats-big");
        final Label small = dim(text);
        for (final Label l : List.of(big, small)) {
            l.setWrapText(true);
            l.setMaxWidth(w);
            l.setAlignment(Pos.CENTER);
            l.setTextAlignment(javafx.scene.text.TextAlignment.CENTER);
        }
        final VBox box = panel(caption(NeoText.get(key)), cardNode(card, w), big, small);
        box.setAlignment(Pos.TOP_CENTER);
        if (opens != null) {
            link(box, () -> open(opens));
        }
        Anim.dealIn(box, to.getChildren().size() * 3, 12, true);
        to.getChildren().add(box);
    }

    // --- import and export --------------------------------------------------

    private Region empty() {
        final VBox b = (VBox) message(NeoText.get("history.empty"), NeoText.get("history.emptyText"));
        if (importButton.isVisible()) {
            final Button go = new Button(importButton.getText());
            go.getStyleClass().add("btn-primary");
            go.setOnAction(e -> importReplays());
            b.getChildren().add(go);
        }
        return b;
    }

    private void importReplays() {
        final Label progress = new Label(NeoText.get("history.importing", 0));
        progress.getStyleClass().add("home-subtitle");
        final VBox box = new VBox(12, strong(NeoText.get("history.importingTitle")), progress);
        box.setPadding(new Insets(24));
        box.setMaxSize(Region.USE_PREF_SIZE, Region.USE_PREF_SIZE);
        box.getStyleClass().add("dialog");
        overlay.setOnBackgroundClick(() -> { });
        overlay.show(box);
        final List<GameLog> known = all;
        final Thread t = new Thread(() -> {
            final ReplayImporter.Report r = ReplayImporter.scan(known,
                    n -> Platform.runLater(() -> progress.setText(NeoText.get("history.importing", n))));
            Platform.runLater(() -> askEarly(r));
        }, "neo-stats-import");
        t.setDaemon(true);
        t.start();
    }

    /** For a game already here without its deck. */
    private void findDeck(final GameLog g) {
        final Thread t = new Thread(() -> {
            final List<ReplayImporter.Candidate> fit = ReplayImporter.candidates(g);
            Platform.runLater(() -> {
                if (fit.isEmpty()) {
                    Toast.show(NeoText.get("history.noDeckFits"));
                    return;
                }
                overlay.setOnBackgroundClick(overlay::hide);
                chooseDeck(g, fit, () -> saveDeck(g), overlay::hide);
            });
        }, "neo-stats-deck");
        t.setDaemon(true);
        t.start();
    }

    private void saveDeck(final GameLog g) {
        overlay.hide();
        final Thread t = new Thread(() -> {
            try {
                GameStore.mine().save(g);
            } catch (final java.io.IOException | RuntimeException e) {
                System.err.println("[stats] the deck could not be saved: " + e);
            }
            Platform.runLater(() -> load(null));
        }, "neo-stats-deck-save");
        t.setDaemon(true);
        t.start();
    }

    /** Which of these decks it was. Choosing one assigns it. */
    private void chooseDeck(final GameLog g, final List<ReplayImporter.Candidate> from, final Runnable chosen,
                            final Runnable unknown) {
        final VBox box = new VBox(8, strong(NeoText.get("history.whichDeck")),
                dim(when(g, WHEN) + "  \u00b7  " + NeoText.get("history.whichDeckText",
                        String.join(", ", g.deck.cards.keySet().stream().limit(5).toList()))));
        for (final ReplayImporter.Candidate c : from) {
            final Button b = secondary("history.unknownDeck", () -> {
                ReplayImporter.assign(g, c);
                chosen.run();
            });
            b.setMnemonicParsing(false);
            b.setText(c.deck.getName() + "  (" + (c.mine ? c.format.getLabel() : NeoText.get("history.included")) + ")");
            box.getChildren().add(b);
        }
        box.getChildren().add(secondary("history.unknownDeck", unknown));
        box.setPadding(new Insets(24));
        final ScrollPane s = new ScrollPane(box);
        box.getStyleClass().add("stats-ask");
        s.getStyleClass().addAll("dialog", "dialog-scroll");
        s.setFitToWidth(true);
        s.setMaxSize(UiScale.px(620), UiScale.px(560));
        overlay.show(s);
    }

    /** Games left within the first turns are not counted unless you say so: in a tournament they were a defeat. */
    private void askEarly(final ReplayImporter.Report r) {
        if (r.early.isEmpty()) {
            askDeck(r, 0);
            return;
        }
        final Label why = dim(NeoText.get("history.earlyText"));
        why.setWrapText(true);
        final VBox box = new VBox(10, strong(NeoText.get("history.early")), why);
        final Map<CheckBox, ReplayImporter.Found> ticks = new LinkedHashMap<>();
        for (final ReplayImporter.Found f : r.early) {
            final List<String> foes = new ArrayList<>();
            for (int i = 0; i < f.log.seats.size(); i++) {
                if (i != f.log.me) {
                    foes.add(f.log.label(i));
                }
            }
            final CheckBox c = new CheckBox(NeoText.get("history.earlyGame", when(f.log, WHEN), f.log.deck.name,
                    String.join(", ", foes)));
            c.setMnemonicParsing(false);
            c.setWrapText(true);
            ticks.put(c, f);
            box.getChildren().add(c);
        }
        final Button go = new Button(NeoText.get("history.earlyGo"));
        go.getStyleClass().add("btn-primary");
        go.setOnAction(e -> {
            ticks.forEach((c, f) -> {
                if (c.isSelected()) {
                    r.found.add(f);
                }
            });
            askDeck(r, 0);
        });
        box.getChildren().add(go);
        box.setPadding(new Insets(24));
        box.getStyleClass().add("stats-ask");
        final ScrollPane s = new ScrollPane(box);
        s.setFitToWidth(true);
        s.getStyleClass().addAll("dialog", "dialog-scroll");
        s.setFitToHeight(true);
        s.setMaxSize(UiScale.px(680), UiScale.px(Math.min(560, 150 + 30 * r.early.size())));
        overlay.show(s);
    }

    /** One question per game that fits several decks; the rest go straight in. */
    private void askDeck(final ReplayImporter.Report r, final int from) {
        for (int i = from; i < r.found.size(); i++) {
            final ReplayImporter.Found f = r.found.get(i);
            if (!f.needsAnswer()) {
                continue;
            }
            final int next = i + 1;
            chooseDeck(f.log, f.candidates, () -> askDeck(r, next), () -> askDeck(r, next));
            return;
        }
        final Thread t = new Thread(() -> {
            int failed = 0;
            for (final ReplayImporter.Found f : r.found) {
                try {
                    GameStore.mine().save(f.log);
                } catch (final java.io.IOException | RuntimeException e) {
                    failed++;
                    System.err.println("[stats] could not save an imported game: " + e);
                }
            }
            final int saved = r.found.size() - failed;
            final int unread = r.unreadable + failed;
            Platform.runLater(() -> load(() -> {
                overlay.hide();
                Toast.show(NeoText.get(unread == 0 ? "history.imported" : "history.importedSome", saved, unread));
            }));
        }, "neo-stats-import-save");
        t.setDaemon(true);
        t.start();
    }

    private void export() {
        final javafx.stage.DirectoryChooser ch = new javafx.stage.DirectoryChooser();
        ch.setTitle(NeoText.get("history.exportTitle"));
        final File dir = ch.showDialog(getScene().getWindow());
        if (dir == null) {
            return;
        }
        final List<GameLog> of = games;
        final Thread t = new Thread(() -> {
            String said;
            try {
                CsvExport.write(dir, of);
                said = NeoText.get("history.exported", dir.getName());
            } catch (final java.io.IOException e) {
                System.err.println("[stats] export: " + e);
                said = NeoText.get("history.exportFailed");
            }
            final String text = said;
            Platform.runLater(() -> Toast.show(text));
        }, "neo-stats-export");
        t.setDaemon(true);
        t.start();
    }

    // --- pieces ------------------------------------------------------------------

    private static Region gap() {
        final Region r = new Region();
        HBox.setHgrow(r, Priority.ALWAYS);
        return r;
    }

    private static Label styled(final String s, final String... classes) {
        final Label l = new Label(s);
        l.getStyleClass().addAll(classes);
        return l;
    }

    private static Label caption(final String s) {
        return styled(s.toUpperCase(Locale.ENGLISH), "caption");
    }

    private static Label dim(final String s) {
        return styled(s, "stats-dim");
    }

    private static Label strong(final String s) {
        return styled(s, "stats-strong");
    }

    private static Label plain(final String s) {
        return styled(s, "stats-plain");
    }

    private static Button segment(final String key) {
        final Button b = new Button(NeoText.get(key));
        b.getStyleClass().add("segment");
        b.setMinWidth(Region.USE_PREF_SIZE);
        return b;
    }

    private static void select(final Button b, final boolean on) {
        b.pseudoClassStateChanged(javafx.css.PseudoClass.getPseudoClass("selected"), on);
    }

    private static Button secondary(final String key, final Runnable action) {
        final Button b = new Button(NeoText.get(key));
        b.getStyleClass().add("btn-secondary");
        b.setMinWidth(Region.USE_PREF_SIZE);
        b.setOnAction(e -> action.run());
        return b;
    }

    private static VBox panel(final Node... in) {
        final VBox p = new VBox(10, in);
        p.getStyleClass().add("stats-panel");
        p.setMinWidth(0);
        return p;
    }

    /** Panels side by side, sharing the width in equal parts. */
    private static HBox row(final Region... panels) {
        final HBox r = new HBox(14, panels);
        for (final Region p : panels) {
            HBox.setHgrow(p, Priority.ALWAYS);
            p.setPrefWidth(100);
            p.setMaxWidth(Double.MAX_VALUE);
        }
        return r;
    }

    private static HBox tiles(final Region... t) {
        return row(t);
    }

    private static Region tile(final double value, final java.util.function.DoubleFunction<String> text,
                               final String what, final Tally t) {
        final Label n = new Label();
        n.getStyleClass().add("stats-number");
        n.setMinWidth(Region.USE_PREF_SIZE);
        StatsCharts.countUp(n, value, text);
        final Label w = dim(what);
        final VBox b = panel(n, w);
        b.setSpacing(2);
        b.setMinWidth(UiScale.px(130));
        if (t != null) {
            if (!t.enough()) {
                n.getStyleClass().add("stats-unsure");
            }
            final StatsCharts.RateBar bar = new StatsCharts.RateBar(t, 120);
            b.getChildren().add(bar);
        }
        return b;
    }

    private static Region fact(final String key, final String value) {
        final Label v = strong(value);
        v.setMinWidth(Region.USE_PREF_SIZE);
        final HBox r = new HBox(10, dim(NeoText.get(key)), gap(), v);
        r.setAlignment(Pos.CENTER_LEFT);
        return r;
    }

    private static Region fixed(final Label l, final double width) {
        final HBox b = new HBox(l);
        b.setAlignment(Pos.CENTER_LEFT);
        b.setMinWidth(UiScale.px(width * StatsCharts.LARGER));
        b.setPrefWidth(UiScale.px(width * StatsCharts.LARGER));
        return b;
    }

    /** "61% ±15 (42)": never a rate without its games. */
    private static String rate(final Tally t) {
        return t.games() == 0 ? "\u2013" : NeoText.get("history.rate", t.percent(), t.margin(), t.games());
    }

    private static Label rateLabel(final Tally t) {
        final Label l = strong(rate(t));
        if (!t.enough()) {
            l.getStyleClass().add("stats-unsure");
        }
        return l;
    }

    private static String number(final long n) {
        return String.format(Locale.ENGLISH, "%,d", n);
    }

    private static String decimal(final double v) {
        return v < 0 ? "\u2013" : String.format(Locale.ENGLISH, "%.1f", v);
    }

    private static String times(final int n) {
        return NeoText.get("history.times", number(n));
    }

    private static void link(final Node n, final Runnable go) {
        n.getStyleClass().add("stats-link");
        n.setCursor(javafx.scene.Cursor.HAND);
        n.setOnMouseClicked(e -> {
            if (e.getButton() == javafx.scene.input.MouseButton.PRIMARY && e.isStillSincePress()) {
                go.run();
                e.consume();
            }
        });
    }

    private static Region message(final String title, final String text) {
        final Label t = new Label(title);
        t.getStyleClass().add("home-title");
        final Label s = new Label(text);
        s.getStyleClass().add("home-subtitle");
        s.setWrapText(true);
        s.setMaxWidth(UiScale.px(620));
        s.setTextAlignment(javafx.scene.text.TextAlignment.CENTER);
        final VBox b = new VBox(14, t, s);
        b.setAlignment(Pos.CENTER);
        b.setMinHeight(UiScale.px(420));
        return b;
    }

    // --- cards and their art -------------------------------------------------------

    private static PaperCard paper(final String name) {
        final var cards = forge.model.FModel.getMagicDb().getCommonCards();
        return name == null || !cards.contains(name) ? null : cards.getCard(name);
    }

    private static CardNode cardNode(final String name, final double width) {
        final CardNode n = new CardNode(width);
        final PaperCard p = paper(name);
        if (p != null) {
            n.setCard(CardView.getCardForUi(p));
        }
        n.setMaxSize(Region.USE_PREF_SIZE, Region.USE_PREF_SIZE);
        return n;
    }

    /** Only the drawing of a card, as a strip. The card image is cut, so nothing else has to be downloaded. */
    private Region art(final String name, final double width, final double height) {
        final double w = UiScale.px(width);
        final double h = UiScale.px(height);
        final ImageView v = new ImageView();
        v.setFitWidth(w);
        v.setFitHeight(h);
        v.setPreserveRatio(false);
        v.setSmooth(true);
        final StackPane box = new StackPane(v);
        box.getStyleClass().add("stats-art");
        box.setMinSize(w, h);
        box.setMaxSize(w, h);
        final Rectangle clip = new Rectangle(w, h);
        clip.setArcWidth(12);
        clip.setArcHeight(12);
        box.setClip(clip);
        final PaperCard p = paper(name);
        if (p != null) {
            final String key = p.getImageKey(false);
            if (!paint(v, CardImages.get(key), w / h)) {
                waiting.put(v, key);
            }
        }
        return box;
    }

    private static boolean paint(final ImageView v, final Image i, final double ratio) {
        if (i == null || i.getWidth() <= 0) {
            return false;
        }
        // The window of the drawing on a normal frame, cut to the shape asked for.
        final double w = i.getWidth() * 0.84;
        final double tall = Math.min(i.getHeight() * 0.43, w / ratio);
        final double wide = tall * ratio;
        v.setViewport(new Rectangle2D(i.getWidth() * 0.08 + (w - wide) / 2,
                i.getHeight() * 0.115 + (i.getHeight() * 0.43 - tall) / 3, wide, tall));
        v.setImage(i);
        return true;
    }

    @Override
    public void imagesReady() {
        Platform.runLater(() -> waiting.entrySet().removeIf(e -> paint(e.getKey(), CardImages.get(e.getValue()),
                e.getKey().getFitWidth() / e.getKey().getFitHeight())));
    }
}
