package forge.neo.ui;

import java.util.List;

import forge.item.PaperCard;
import forge.neo.NeoText;
import forge.neo.look.NeoLook;
import forge.neo.lute.LuteEvent;
import forge.neo.lute.LuteRewardCards;
import forge.neo.lute.LuteSeating;
import forge.neo.lute.LuteText;
import forge.neo.lute.LuteTournament;
import forge.neo.lute.LuteTournament.Match;
import forge.neo.lute.LuteTournament.Result;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.geometry.VPos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.input.Clipboard;
import javafx.scene.input.ClipboardContent;
import javafx.scene.layout.ColumnConstraints;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;

/** La sala del torneo: la clasificacion, la ronda y lo tuyo. Con la cara de la jornada de la Liga. */
public class LuteRoomScreen extends LeaguePage {

    public interface Actions {
        void play();

        void watch(Match m);

        void simulate(Match m);

        void closeRound();

        /** Hasta que se acabe: ya no te quedan partidos. */
        void toEnd();

        void ante();

        void next();

        void editDeck();

        void autoDeck();

        void trade();

        /** El mazo de un rival, cuando ya no hay nada que ocultar. */
        void rivalDeck(int id);

        void create();

        void back();
    }

    private final LuteEvent event;
    private final Actions actions;
    private final VBox round = panel();
    private int shown;

    public LuteRoomScreen(final LuteEvent event, final Actions actions) {
        super(-1, event.name(), LuteText.kind(event));
        this.event = event;
        this.actions = actions;
        this.shown = Math.max(1, event.tournament().round() == null ? lastRound() : event.tournament().round().number());

        paintRound();
        final VBox right = new VBox(14, cards(), last(), rules());
        final GridPane columns = new GridPane();
        columns.setHgap(14);
        columns.setVgap(14);
        final double[] parts = {38, 34, 28};
        final Region[] what = {table(), round, right};
        for (int i = 0; i < parts.length; i++) {
            final ColumnConstraints c = new ColumnConstraints();
            c.setPercentWidth(parts[i]);
            columns.getColumnConstraints().add(c);
            what[i].setMinWidth(0);
            what[i].setMaxHeight(USE_PREF_SIZE);
            GridPane.setValignment(what[i], VPos.TOP);
            columns.add(what[i], i, 1);
        }
        if (event.step() == LuteEvent.Step.OVER) {
            columns.add(over(), 0, 0, parts.length, 1);
        }
        roomy(columns);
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

    private int lastRound() {
        return event.tournament().history().stream().mapToInt(r -> r.match().round()).max().orElse(1);
    }

    private void bottom() {
        final Button go = switch (event.step()) {
            case DECK -> main(NeoText.get("lute.deck.build"), actions::editDeck);
            case PLAY -> main(NeoText.get("league.play", LuteText.name(event, LuteEvent.rivalIn(event.yours()))), actions::play);
            case ANTE -> main(NeoText.get("lute.ante.go"), actions::ante);
            case ROUND -> event.out() ? main(NeoText.get("lute.toEnd"), actions::toEnd)
                    : main(NeoText.get("lute.closeRound"), actions::closeRound);
            case OVER -> event.canContinue() ? main(NeoText.get("lute.next"), actions::next)
                    : main(NeoText.get("lute.new"), actions::create);
        };
        footer(actions::back, go);
    }

    // ------------------------------------------------------------------
    //  El final
    // ------------------------------------------------------------------

    private Region over() {
        final Label who = label(LuteText.verdict(event), "lg-verdict");
        if (LuteText.champion(event)) {
            who.getStyleClass().add("champion");
        }
        final VBox text = new VBox(4, who, label(LuteText.place(event) + "   \u00b7   "
                + LuteText.score(event, LuteEvent.YOU), "lg-side"));
        final String fate = LuteText.fate(event);
        if (fate != null) {
            text.getChildren().add(label(fate, "lg-text"));
        }
        HBox.setHgrow(text, Priority.ALWAYS);
        final Button copy = ConquestPage.button("lute.share", "btn-secondary", () -> { });
        copy.setOnAction(e -> {
            final ClipboardContent c = new ClipboardContent();
            c.putString(LuteText.share(event));
            Clipboard.getSystemClipboard().setContent(c);
            copy.setText(NeoText.get("ascent.seed.copied"));
        });
        final List<Integer> first = event.tournament().champions();
        final HBox row = new HBox(18, face(first.isEmpty() ? LuteEvent.YOU : first.get(0), 84), text, copy);
        row.setAlignment(Pos.CENTER_LEFT);
        row.getStyleClass().add("lg-panel");
        row.setPadding(new Insets(16, 20, 16, 20));
        return row;
    }

    // ------------------------------------------------------------------
    //  La clasificacion
    // ------------------------------------------------------------------

    private Region table() {
        final LuteTournament t = event.tournament();
        final List<LuteTournament.Standing> all = t.finalStandings();
        final boolean draws = all.stream().anyMatch(s -> s.draws() > 0);
        final VBox body = new VBox(3, line("", label(NeoText.get("league.table.name"), "lg-head"), "lg-head", draws,
                NeoText.get("league.table.won"), NeoText.get("league.table.drawn"), NeoText.get("league.table.lost"),
                NeoText.get("league.table.points"), 10));
        for (int i = 0; i < all.size(); i++) {
            final LuteTournament.Standing s = all.get(i);
            final Label name = label(LuteText.name(event, s.id()), "lg-name");
            name.setWrapText(false);
            final boolean gone = !t.finished() && !s.active();
            if (gone) {
                name.getStyleClass().add("beaten");
            }
            final HBox who = new HBox(10, face(s.id(), 34), name);
            if (gone) {
                final Label out = label(NeoText.get("lute.out"), "cq-dim");
                out.setMinWidth(USE_PREF_SIZE);
                who.getChildren().add(out);
            }
            who.setAlignment(Pos.CENTER_LEFT);
            final HBox line = line(String.valueOf(i + 1), who, null, draws, String.valueOf(s.wins()),
                    String.valueOf(s.draws()), String.valueOf(s.losses()), String.valueOf(s.points()), 34);
            line.getStyleClass().add("lg-row");
            if (s.id() == LuteEvent.YOU) {
                line.getStyleClass().add("you");
            } else if (t.finished()) {
                line.getStyleClass().add("other");
                line.setOnMouseClicked(e -> {
                    if (e.getButton() == javafx.scene.input.MouseButton.PRIMARY) {
                        actions.rivalDeck(s.id());
                    }
                });
            }
            body.getChildren().add(line);
        }
        final VBox box = panel(heading("lute.standings"), body);
        if (t.finished()) {
            box.getChildren().add(label(NeoText.get("lute.standings.decks"), "cq-dim"));
        }
        return box;
    }

    private static HBox line(final String place, final Node who, final String head, final boolean draws, final String won,
            final String drawn, final String lost, final String points, final double height) {
        final HBox line = new HBox(0, cell(place, head == null ? "lg-place" : head));
        final StackPane box = new StackPane(who);
        box.setAlignment(Pos.CENTER_LEFT);
        box.setMinWidth(0);
        box.setPrefWidth(px(140));
        HBox.setHgrow(box, Priority.ALWAYS);
        line.getChildren().addAll(box, cell(won, head == null ? "lg-number" : head));
        if (draws) {
            line.getChildren().add(cell(drawn, head == null ? "lg-number" : head));
        }
        line.getChildren().addAll(cell(lost, head == null ? "lg-number" : head), cell(points, head == null ? "lg-points" : head));
        line.setAlignment(Pos.CENTER_LEFT);
        line.setMinHeight(px(height));
        line.setPadding(new Insets(4, 8, 4, 4));
        return line;
    }

    private static Label cell(final String text, final String style) {
        final Label l = new Label(text);
        l.getStyleClass().add(style);
        l.setAlignment(Pos.CENTER);
        l.setMinWidth(px(40));
        l.setPrefWidth(px(40));
        return l;
    }

    private Node face(final int id, final double size) {
        final double px = UiScale.px(size) * ROOM;
        return face(id == LuteEvent.YOU ? NeoLook.currentAvatar().image()
                : NeoLook.builtInAvatar(LuteSeating.face(event.session(), id)).image(), px);
    }

    // ------------------------------------------------------------------
    //  La ronda
    // ------------------------------------------------------------------

    private void paintRound() {
        round.getChildren().setAll(heading("lute.rounds"));
        final int last = Math.max(shown, lastRound());
        if (last > 1) {
            final FlowPane tabs = new FlowPane(6, 6);
            for (int i = 1; i <= last; i++) {
                final int n = i;
                final Button b = new Button(String.valueOf(i));
                b.getStyleClass().add("cq-choice");
                ConquestPage.mark(b, i == shown);
                b.setOnAction(e -> {
                    shown = n;
                    paintRound();
                });
                tabs.getChildren().add(b);
            }
            round.getChildren().add(tabs);
        }
        final List<Match> all = LuteText.roundOf(event, shown);
        final boolean now = !event.tournament().finished() && event.tournament().round() != null
                && event.tournament().round().number() == shown;
        if (now && all.stream().noneMatch(LuteEvent::isYours)) {
            final Label l = label(LuteText.idle(event), "lg-side");
            l.setTextAlignment(javafx.scene.text.TextAlignment.CENTER);
            round.getChildren().add(big(face(LuteEvent.YOU, 74), l));
        }
        for (final Match m : all) {
            round.getChildren().add(LuteEvent.isYours(m) ? mine(m) : small(m));
        }
        if (now && event.step() == LuteEvent.Step.ROUND) {
            round.getChildren().add(label(NeoText.get(event.out() ? "lute.toEnd.note" : "lute.closeRound.note"), "cq-dim"));
        }
    }

    private static VBox big(final Node... what) {
        final VBox box = new VBox(10, what);
        box.setAlignment(Pos.CENTER);
        box.getStyleClass().add("lg-big");
        box.setPadding(new Insets(14));
        return box;
    }

    private Region mine(final Match m) {
        final Result r = event.resultOf(m);
        final int rival = LuteEvent.rivalIn(m);
        final int won = LuteText.winner(r);
        String games = NeoText.get("league.vs");
        if (r != null) {
            games = LuteText.games(r);
            if (m.first() != LuteEvent.YOU) {
                games = new StringBuilder(games).reverse().toString();
            }
        }
        final Label score = new Label(games);
        score.getStyleClass().addAll("lg-score", r == null || won < 0 ? "none" : won == LuteEvent.YOU ? "won" : "lost");
        score.setMinWidth(USE_PREF_SIZE);
        final HBox row = new HBox(14, side(LuteEvent.YOU), score, side(rival));
        row.setAlignment(Pos.CENTER);
        return big(row);
    }

    private Node side(final int id) {
        final Label name = label(LuteText.name(event, id), "lg-side");
        name.setTextAlignment(javafx.scene.text.TextAlignment.CENTER);
        final VBox box = new VBox(6, face(id, 74), name, label(LuteText.score(event, id), "cq-dim"));
        box.setAlignment(Pos.TOP_CENTER);
        box.setPrefWidth(px(150));
        return box;
    }

    private Region small(final Match m) {
        final Result r = event.resultOf(m);
        final HBox a = competitor(m.first(), r, false);
        final HBox b = competitor(m.second(), r, true);
        HBox.setHgrow(a, Priority.ALWAYS);
        HBox.setHgrow(b, Priority.ALWAYS);
        a.setPrefWidth(10);
        b.setPrefWidth(10);
        final Label score = new Label(r == null ? NeoText.get("league.vs") : LuteText.games(r));
        score.getStyleClass().add("lg-small-score");
        score.setMinWidth(px(46));
        score.setAlignment(Pos.CENTER);
        final HBox who = new HBox(8, a, score, b);
        who.setAlignment(Pos.CENTER);
        final VBox box = new VBox(8, who);
        box.getStyleClass().add("lg-match");
        box.setPadding(new Insets(9, 12, 9, 12));
        if (r == null && event.step() != LuteEvent.Step.ANTE) {
            final HBox buttons = new HBox(8, ConquestPage.button("league.simulate", "cq-choice", () -> actions.simulate(m)),
                    ConquestPage.button("league.watch", "cq-choice", () -> actions.watch(m)));
            buttons.setAlignment(Pos.CENTER);
            box.getChildren().add(buttons);
        }
        return box;
    }

    private HBox competitor(final int id, final Result r, final boolean right) {
        final Label name = label(LuteText.name(event, id), "lg-name");
        name.setWrapText(false);
        if (r != null && LuteText.winner(r) != id) {
            name.getStyleClass().add("beaten");
        }
        final HBox box = right ? new HBox(8, name, face(id, 28)) : new HBox(8, face(id, 28), name);
        box.setAlignment(right ? Pos.CENTER_RIGHT : Pos.CENTER_LEFT);
        return box;
    }

    // ------------------------------------------------------------------
    //  Lo tuyo
    // ------------------------------------------------------------------

    private Region cards() {
        final Label all = label(NeoText.get("lute.collection", event.tradeable().size()), "cq-dim");
        if (event.step() == LuteEvent.Step.OVER) {
            return panel(heading("lute.deck"), all);
        }
        final VBox box = panel(heading("lute.deck"), label(LuteText.deck(event), event.ready() ? "lg-text" : "cq-warn"), all);
        final FlowPane buttons = new FlowPane(8, 8, ConquestPage.button("lute.deck.edit", "btn-secondary", actions::editDeck),
                ConquestPage.button("league.decks.auto", "btn-secondary", () -> ask(NeoText.get("league.decks.auto"),
                        NeoText.get("lute.deck.auto.ask"), NeoText.get("league.decks.auto"), actions::autoDeck)));
        if (event.trades()) {
            final Button trade = ConquestPage.button("lute.trade.open", "btn-secondary", actions::trade);
            trade.setText(NeoText.get("lute.trade.open", event.tradesLeft()));
            trade.setDisable(event.tradesLeft() == 0);
            buttons.getChildren().add(trade);
        }
        box.getChildren().add(buttons);
        return box;
    }

    /** Las cartas que han entrado o salido con el ultimo partido. */
    private Region last() {
        LuteRewardCards.Award a = null;
        for (final LuteRewardCards.Award x : event.session().awards()) {
            if (x.involves(LuteEvent.YOU) && !x.cards().isEmpty()) {
                a = x;
            }
        }
        if (a == null) {
            final Region none = new Region();
            none.setManaged(false);
            return none;
        }
        final boolean lost = a.player() != LuteEvent.YOU;
        final FlowPane flow = new FlowPane(8, 8);
        for (final PaperCard c : a.cards().subList(0, Math.min(8, a.cards().size()))) {
            flow.getChildren().add(LuteShow.card(c, px(74)));
        }
        return panel(heading(lost ? "lute.latest.lost" : "lute.latest.got"), flow);
    }

    private Region rules() {
        final VBox box = panel(heading("lute.rules"));
        for (final String s : LuteText.rules(event)) {
            box.getChildren().add(LeagueStartScreen.point(s));
        }
        box.getChildren().add(label(LuteText.sets(event), "cq-dim"));
        return box;
    }
}
