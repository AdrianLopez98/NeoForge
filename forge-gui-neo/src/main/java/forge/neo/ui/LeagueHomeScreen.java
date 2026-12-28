package forge.neo.ui;

import java.util.ArrayList;
import java.util.List;

import forge.neo.NeoText;
import forge.neo.league.League;
import forge.neo.league.LeagueMission;
import forge.neo.league.LeagueNews;
import forge.neo.league.LeagueRival;
import forge.neo.league.LeagueSeason;
import forge.neo.league.LeagueSeason.Fixture;
import forge.neo.league.LeagueSeason.Row;
import forge.neo.league.LeagueText;
import javafx.css.PseudoClass;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.geometry.VPos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.input.MouseButton;
import javafx.scene.layout.ColumnConstraints;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;

/**
 * Tu liga: la clasificacion a la izquierda, la jornada en medio y las misiones a la
 * derecha. La accion principal es siempre una y cambia con lo que toca: jugar, cerrar
 * la jornada o ver como ha acabado la temporada.
 */
public class LeagueHomeScreen extends LeaguePage {

    public interface Actions {
        void play();

        /** Ver en la mesa un partido de otros dos. */
        void watch(Fixture f);

        /** Resolverlo sin verlo. */
        void simulate(Fixture f);

        void closeDay();

        void seasonEnd();

        void editDeck();

        void packs();

        void craft();

        void rival(LeagueRival r);

        void swap(LeagueMission m);

        void back();
    }

    private static final PseudoClass ON = PseudoClass.getPseudoClass("on");
    /** Los ultimos partidos que se ven en la tabla. */
    private static final int FORM = 5;

    private final League league;
    private final Actions actions;
    private final VBox table = panel();
    private int shown;
    private boolean started;

    public LeagueHomeScreen(final League league, final Actions actions) {
        super(league.division(), NeoText.get("league.header", division(league.division())),
                NeoText.get("league.season", league.seasonNumber()) + "   ·   " + LeagueText.when(league));
        this.league = league;
        this.actions = actions;
        this.shown = league.division();
        money(league);

        paintTable();
        final VBox middle = new VBox(14, matches());
        final VBox right = new VBox(14, missions(), news(), record());
        // Por partes de lo que haya, y no por pixeles: en 2K la letra crece mas que la
        // ventana, y con anchos fijos la tercera columna se salia.
        final GridPane columns = new GridPane();
        columns.setHgap(14);
        roomy(columns);
        final double[] parts = {42, 32, 26};
        final Region[] what = {table, middle, right};
        for (int i = 0; i < parts.length; i++) {
            final ColumnConstraints c = new ColumnConstraints();
            c.setPercentWidth(parts[i]);
            columns.getColumnConstraints().add(c);
            what[i].setMinWidth(0);
            what[i].setMaxHeight(USE_PREF_SIZE);
            GridPane.setValignment(what[i], VPos.TOP);
            columns.add(what[i], i, 0);
        }
        columns.setPadding(new Insets(16, 20, 16, 20));
        columns.setMaxWidth(UiScale.px(1760));
        final StackPane centre = new StackPane(columns);
        StackPane.setAlignment(columns, Pos.TOP_CENTER);
        final ScrollPane scroll = new ScrollPane(centre);
        scroll.setFitToWidth(true);
        scroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        scroll.getStyleClass().add("rogue-map-scroll");
        layout.setCenter(scroll);
        bottom();
    }

    private void bottom() {
        final League.Step step = league.step();
        final boolean noDeck = league.deck() == null;
        final String wrong = noDeck ? NeoText.get("league.deck.none") : league.deckProblem();
        final boolean blocked = step == League.Step.MATCH && wrong != null;
        final Button go = step == League.Step.MATCH ? main(NeoText.get("league.play", league.nameOf(league.opponent().id)), actions::play)
                : step == League.Step.DAY_OVER ? main(NeoText.get("league.closeDay"), actions::closeDay)
                : main(NeoText.get("league.seasonEnd"), actions::seasonEnd);
        go.setDisable(blocked);
        // Sin mazo, lo primero son los sobres; con uno que no vale, arreglarlo.
        final boolean first = blocked && league.cards().isEmpty();
        final Button packs = ConquestPage.button("league.shop", first ? "btn-primary" : "btn-secondary", actions::packs);
        final Button deck = ConquestPage.button("league.deck", blocked && !first ? "btn-primary" : "btn-secondary", actions::editDeck);
        deck.setDisable(league.cards().isEmpty());
        final Button craft = ConquestPage.button("league.craft", "btn-secondary", actions::craft);
        final Label why = label(blocked ? wrong : "", "cq-warn");
        why.setMaxWidth(px(520));
        footer(actions::back, go, deck, packs, craft, why);
    }

    // ------------------------------------------------------------------
    //  La clasificacion
    // ------------------------------------------------------------------

    private void paintTable() {
        final HBox tabs = new HBox(4);
        tabs.setAlignment(Pos.CENTER_RIGHT);
        for (int d = 0; d < LeagueSeason.DIVISIONS; d++) {
            final int which = d;
            final StackPane tab = new StackPane(emblem(d, 30 * ROOM));
            tab.getStyleClass().add("lg-tab");
            tab.setPadding(new Insets(4));
            tab.pseudoClassStateChanged(ON, d == shown);
            javafx.scene.control.Tooltip.install(tab, new javafx.scene.control.Tooltip(division(d)));
            tab.setOnMouseClicked(e -> {
                if (e.getButton() == MouseButton.PRIMARY) {
                    shown = which;
                    paintTable();
                }
            });
            tabs.getChildren().add(tab);
        }
        final Label title = label(NeoText.get("league.header", division(shown)), "lg-heading");
        HBox.setHgrow(title, Priority.ALWAYS);
        title.setMaxWidth(Double.MAX_VALUE);
        final HBox head = new HBox(10, title, tabs);
        head.setAlignment(Pos.CENTER_LEFT);

        final LeagueSeason season = league.season();
        final List<Row> rows = season.table(shown);
        started = rows.stream().anyMatch(r -> r.played > 0);
        final boolean draws = rows.stream().anyMatch(r -> r.drawn > 0);
        final VBox body = new VBox(3, line(null, 0, "", header("league.table.name"), draws,
                "league.table.played", "league.table.won", "league.table.drawn", "league.table.lost", "league.table.diff",
                "league.table.points", null));
        for (int i = 0; i < rows.size(); i++) {
            body.getChildren().add(row(rows.get(i), i + 1, draws));
        }
        table.getChildren().setAll(head, body, legend());
    }

    private Region row(final Row r, final int position, final boolean draws) {
        final boolean you = r.id == LeagueSeason.YOU;
        final Label name = label(league.nameOf(r.id), "lg-name");
        name.setWrapText(false);
        final HBox who = new HBox(10, face(league, r.id, 34 * ROOM), name);
        who.setAlignment(Pos.CENTER_LEFT);
        final HBox line = line(r, position, String.valueOf(position), who, draws,
                String.valueOf(r.played), String.valueOf(r.won), String.valueOf(r.drawn), String.valueOf(r.lost),
                (r.difference() > 0 ? "+" : "") + r.difference(), String.valueOf(r.points()), form(r.id));
        line.getStyleClass().add("lg-row");
        if (you) {
            line.getStyleClass().add("you");
        } else {
            line.getStyleClass().add("other");
            line.setOnMouseClicked(e -> {
                if (e.getButton() == MouseButton.PRIMARY) {
                    actions.rival(league.rival(r.id));
                }
            });
        }
        return line;
    }

    /** Una fila de la tabla; la cabecera es la misma, sin competidor. */
    private HBox line(final Row r, final int position, final String place, final Node who, final boolean draws,
                      final Object... cells) {
        final HBox line = new HBox(0);
        line.setAlignment(Pos.CENTER_LEFT);
        final Region zone = new Region();
        zone.setMinWidth(4);
        zone.setMinHeight(px(r == null ? 10 : 34));
        // Sin jugar nadie, el orden no dice nada todavia.
        zone.getStyleClass().add(zone(r == null || !started ? LeagueSeason.Zone.NONE
                : league.season().zoneOf(shown, position, r.id)));
        final Label n = cell(place, 34, r == null ? "lg-head" : "lg-place");
        final StackPane box = new StackPane(who);
        box.setAlignment(Pos.CENTER_LEFT);
        box.setMinWidth(0);
        box.setPrefWidth(px(120));
        HBox.setHgrow(box, Priority.ALWAYS);
        line.getChildren().addAll(zone, n, box);
        for (int i = 0; i < cells.length; i++) {
            if (i == 2 && !draws) {
                continue;
            }
            if (cells[i] instanceof Node) {
                line.getChildren().add((Node) cells[i]);
            } else if (cells[i] == null) {
                final Region gap = new Region();
                gap.setMinWidth(px(FORM * 14 + 8));
                line.getChildren().add(gap);
            } else if (r == null) {
                line.getChildren().add(cell(NeoText.get((String) cells[i]), 36, "lg-head"));
            } else {
                line.getChildren().add(cell((String) cells[i], 36, i == 5 ? "lg-points" : "lg-number"));
            }
        }
        line.setPadding(new Insets(4, 8, 4, 0));
        return line;
    }

    private static Label header(final String key) {
        return label(NeoText.get(key), "lg-head");
    }

    private static Label cell(final String text, final double width, final String style) {
        final Label l = new Label(text);
        l.getStyleClass().add(style);
        l.setAlignment(Pos.CENTER);
        l.setMinWidth(px(width));
        l.setPrefWidth(px(width));
        return l;
    }

    /** Sus ultimos partidos, el mas reciente a la derecha: verde ganado, rojo perdido. */
    private HBox form(final int id) {
        final HBox box = new HBox(3);
        box.setAlignment(Pos.CENTER_RIGHT);
        box.setMinWidth(px(FORM * 14 + 8));
        box.setPrefWidth(px(FORM * 14 + 8));
        final List<Fixture> played = new ArrayList<>();
        for (final Fixture f : league.season().calendarOf(id)) {
            if (f.played()) {
                played.add(f);
            }
        }
        for (final Fixture f : played.subList(Math.max(0, played.size() - FORM), played.size())) {
            final Region dot = new Region();
            final double px = px(10);
            dot.setMinSize(px, px);
            dot.setPrefSize(px, px);
            dot.setMaxSize(px, px);
            dot.getStyleClass().addAll("lg-dot", f.winner() == id ? "won" : f.winner() < 0 ? "drawn" : "lost");
            box.getChildren().add(dot);
        }
        return box;
    }

    private Node legend() {
        final boolean top = shown == LeagueSeason.DIVISIONS - 1;
        // Son hasta cuatro, y en una columna estrecha saltan de renglon.
        final FlowPane box = new FlowPane(18, 5);
        box.getChildren().add(key(top ? "lg-champion" : "lg-up", top ? "league.zone.champion" : "league.zone.up"));
        if (!top) {
            box.getChildren().add(key("lg-play-up", "league.zone.playUp"));
        }
        if (shown > 0) {
            box.getChildren().addAll(key("lg-play-down", "league.zone.playDown"), key("lg-down", "league.zone.down"));
        }
        return box;
    }

    private static Node key(final String style, final String text) {
        final Region mark = new Region();
        mark.getStyleClass().add(style);
        mark.setMinSize(4, px(14));
        mark.setPrefSize(4, px(14));
        final HBox box = new HBox(7, mark, label(NeoText.get(text), "cq-dim"));
        box.setAlignment(Pos.CENTER_LEFT);
        return box;
    }

    // ------------------------------------------------------------------
    //  La jornada
    // ------------------------------------------------------------------

    private Region matches() {
        final int day = league.shownDay();
        final VBox box = panel(label(LeagueText.day(day), "lg-heading"));
        final Fixture mine = league.myMatch();
        if (day >= LeagueSeason.DAYS) {
            box.getChildren().add(label(NeoText.get("league.playoffs.note"), "cq-dim"));
        }
        box.getChildren().add(mine == null ? noMatch() : big(mine));
        for (final Fixture f : league.season().day(league.division(), day)) {
            if (!f.has(LeagueSeason.YOU)) {
                box.getChildren().add(small(f));
            }
        }
        if (league.step() == League.Step.DAY_OVER) {
            box.getChildren().add(label(NeoText.get("league.closeDay.note"), "cq-dim"));
        }
        return box;
    }

    /** En la promocion y sin partido: como te has quedado. */
    private Region noMatch() {
        final Label l = label(LeagueText.fate(league), "lg-side");
        l.setTextAlignment(javafx.scene.text.TextAlignment.CENTER);
        final VBox box = new VBox(10, face(league, LeagueSeason.YOU, 74 * ROOM), l);
        box.setAlignment(Pos.CENTER);
        box.getStyleClass().add("lg-big");
        box.setPadding(new Insets(14));
        return box;
    }

    /** El tuyo, en grande. */
    private Region big(final Fixture f) {
        final LeagueRival r = league.opponent();
        final HBox row = new HBox(14, side(LeagueSeason.YOU, null), versus(f), side(r.id, style(r)));
        row.setAlignment(Pos.CENTER);
        final VBox box = new VBox(8);
        if (f.playoff()) {
            box.getChildren().add(label(LeagueText.stake(f), "lg-stake"));
        }
        box.getChildren().add(row);
        box.setAlignment(Pos.CENTER);
        box.getStyleClass().add("lg-big");
        box.setPadding(new Insets(14));
        final String past = r.beatYou() + r.lostToYou() == 0 ? NeoText.get("league.past.none")
                : NeoText.get("league.past", r.lostToYou(), r.beatYou());
        final Label l = label(past, "cq-dim");
        l.setTextAlignment(javafx.scene.text.TextAlignment.CENTER);
        box.getChildren().add(l);
        return box;
    }

    private Node side(final int id, final String under) {
        final Label name = label(league.nameOf(id), "lg-side");
        name.setTextAlignment(javafx.scene.text.TextAlignment.CENTER);
        final VBox box = new VBox(6, face(league, id, 74 * ROOM), name);
        if (under != null) {
            box.getChildren().add(label(under, "cq-dim"));
        }
        box.setAlignment(Pos.TOP_CENTER);
        box.setPrefWidth(px(150));
        if (id != LeagueSeason.YOU) {
            box.getStyleClass().add("lg-link");
            box.setOnMouseClicked(e -> actions.rival(league.rival(id)));
        }
        return box;
    }

    /** El marcador, visto con el de la izquierda delante; o "VS" si aun no se ha jugado. */
    private static Node versus(final Fixture f) {
        final Label l = new Label(f.played() ? f.gamesOf(LeagueSeason.YOU) + " - "
                + f.gamesOf(f.other(LeagueSeason.YOU)) : NeoText.get("league.vs"));
        l.getStyleClass().addAll("lg-score", !f.played() ? "none" : f.winner() == LeagueSeason.YOU ? "won"
                : f.winner() < 0 ? "none" : "lost");
        l.setMinWidth(USE_PREF_SIZE);
        return l;
    }

    private Region small(final Fixture f) {
        final HBox home = competitor(f.home(), f, false);
        final HBox away = competitor(f.away(), f, true);
        HBox.setHgrow(home, Priority.ALWAYS);
        HBox.setHgrow(away, Priority.ALWAYS);
        home.setPrefWidth(10);
        away.setPrefWidth(10);
        final Label score = new Label(f.played() ? f.homeGames() + " - " + f.awayGames() : NeoText.get("league.vs"));
        score.getStyleClass().addAll("lg-small-score");
        score.setMinWidth(px(46));
        score.setAlignment(Pos.CENTER);
        final HBox who = new HBox(8, home, score, away);
        who.setAlignment(Pos.CENTER);
        final VBox box = new VBox(8);
        if (f.playoff()) {
            box.getChildren().add(label(LeagueText.stake(f), "lg-stake"));
        }
        box.getChildren().add(who);
        box.getStyleClass().add("lg-match");
        box.setPadding(new Insets(9, 12, 9, 12));
        if (!f.played()) {
            final int odds = league.odds(f);
            final Label favourite = label(NeoText.get("league.favourite",
                    league.nameOf(odds >= 50 ? f.home() : f.away()), Math.max(odds, 100 - odds)), "cq-dim");
            HBox.setHgrow(favourite, Priority.ALWAYS);
            favourite.setMaxWidth(Double.MAX_VALUE);
            final HBox buttons = new HBox(8, favourite,
                    ConquestPage.button("league.simulate", "cq-choice", () -> actions.simulate(f)),
                    ConquestPage.button("league.watch", "cq-choice", () -> actions.watch(f)));
            buttons.setAlignment(Pos.CENTER_LEFT);
            box.getChildren().add(buttons);
        }
        return box;
    }

    private HBox competitor(final int id, final Fixture f, final boolean right) {
        final Label name = label(league.nameOf(id), "lg-name");
        name.setWrapText(false);
        if (f.played() && (f.playoff() ? f.through() : f.winner()) != id) {
            name.getStyleClass().add("beaten");
        }
        final HBox box = right ? new HBox(8, name, face(league, id, 28 * ROOM)) : new HBox(8, face(league, id, 28 * ROOM), name);
        box.setAlignment(right ? Pos.CENTER_RIGHT : Pos.CENTER_LEFT);
        box.getStyleClass().add("lg-link");
        box.setOnMouseClicked(e -> actions.rival(league.rival(id)));
        return box;
    }

    private Region news() {
        final VBox box = panel(heading("league.news.title"));
        final List<LeagueNews> all = league.news();
        if (all.isEmpty()) {
            box.getChildren().add(label(NeoText.get("league.news.none"), "cq-dim"));
        }
        for (final LeagueNews n : all) {
            final HBox row = new HBox(10, face(league, n.a(), 26 * ROOM), label(news(league, n), "lg-text"));
            row.setAlignment(Pos.CENTER_LEFT);
            box.getChildren().add(row);
        }
        return box;
    }

    // ------------------------------------------------------------------
    //  Las misiones y tu historial
    // ------------------------------------------------------------------

    private Region missions() {
        final VBox box = panel(heading("league.missions"));
        for (final LeagueMission m : league.openMissions()) {
            box.getChildren().add(mission(m, league.canSwap()));
        }
        final LeagueMission s = league.seasonMission();
        if (s != null) {
            final Label title = heading("league.missions.season");
            title.setPadding(new Insets(6, 0, 0, 0));
            box.getChildren().addAll(title, mission(s, false));
        }
        return box;
    }

    private Region mission(final LeagueMission m, final boolean canSwap) {
        final Label what = label(mission(m), "lg-text");
        what.setMinHeight(USE_PREF_SIZE);
        HBox.setHgrow(what, Priority.ALWAYS);
        what.setMaxWidth(Double.MAX_VALUE);
        final HBox top = new HBox(8, what);
        top.setAlignment(Pos.TOP_LEFT);
        if (canSwap) {
            final Button other = new Button("↻");
            other.getStyleClass().add("lg-swap");
            other.setMinWidth(USE_PREF_SIZE);
            other.setTooltip(new javafx.scene.control.Tooltip(NeoText.get("league.missions.swap")));
            other.setOnAction(e -> actions.swap(m));
            top.getChildren().add(other);
        }
        final int goal = m.goal();
        final int now = Math.min(goal, m.progress());
        final Region done = new Region();
        done.getStyleClass().add("lg-bar-fill");
        final StackPane bar = new StackPane(done);
        bar.getStyleClass().add("lg-bar");
        bar.setAlignment(Pos.CENTER_LEFT);
        bar.setMinHeight(px(6));
        bar.setMaxHeight(px(6));
        done.maxWidthProperty().bind(bar.widthProperty().multiply(now / (double) Math.max(1, goal)));
        HBox.setHgrow(bar, Priority.ALWAYS);
        final Label count = label(m.done() ? NeoText.get("league.missions.done") : now + "/" + goal, m.done() ? "cq-new" : "cq-dim");
        count.setMinWidth(USE_PREF_SIZE);
        final Label prize = label(prize(m), "lg-prize");
        prize.setMinWidth(USE_PREF_SIZE);
        final HBox under = new HBox(10, prize, bar, count);
        under.setAlignment(Pos.CENTER);
        final VBox box = new VBox(7, top, under);
        box.getStyleClass().add("lg-mission");
        box.setPadding(new Insets(10, 12, 10, 12));
        return box;
    }

    private Region record() {
        final VBox box = panel(heading("league.record"));
        box.getChildren().add(label(NeoText.get("league.record.line", league.wins(), league.losses(), league.bestStreak()), "lg-text"));
        if (!league.career().isEmpty()) {
            box.getChildren().add(career(league.career()));
        }
        return box;
    }

    /** Cada temporada, su emblema y el puesto. */
    static Region career(final List<LeagueRival.Finish> all) {
        final javafx.scene.layout.FlowPane flow = new javafx.scene.layout.FlowPane(8, 8);
        for (final LeagueRival.Finish f : all.subList(Math.max(0, all.size() - 12), all.size())) {
            final Label n = label(NeoText.get("league.place", f.position()), "lg-place");
            final VBox one = new VBox(2, emblem(f.division(), 32 * ROOM), n);
            one.setAlignment(Pos.CENTER);
            one.setMinWidth(px(38));
            flow.getChildren().add(one);
        }
        return flow;
    }
}
