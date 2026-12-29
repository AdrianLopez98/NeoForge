package forge.neo.ui;

import java.util.List;

import forge.card.CardEdition;
import forge.item.PaperCard;
import forge.neo.NeoText;
import forge.neo.series.SetSeries;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;

/**
 * Una {@link SetSeries} en marcha: por que ronda vas, que toca hacer ahora y como
 * han ido las anteriores.
 *
 * <p>La accion principal es siempre UNA y cambia con el paso (abrir, jugar, elegir
 * carta, seguir): quien vuelve a la semana no tiene que acordarse de donde lo dejo.
 */
public class SeriesScreen extends BorderPane {

    /** Que puede hacer el jugador aqui. */
    public interface Actions {
        /** Abrir los sobres de la ronda. */
        void open();

        /** Elegir el comandante de la ronda. */
        void leader();

        void editDeck();

        void play();

        /** Elegir la carta del premio. */
        void prize();

        /** Quitarle una carta al rival. */
        void ban();

        void next();

        /** La ha borrado. */
        void deleted();

        void back();
    }

    private final Overlay overlay = new Overlay();

    public SeriesScreen(final SetSeries s, final Actions actions) {
        getStyleClass().addAll("table-root", "home");
        final SetSeries.Step step = s.step();
        final CardEdition edition = s.edition();

        final Label title = new Label(s.label()
                + (s.isCommander() ? "  \u00b7  " + forge.neo.match.NeoFormat.COMMANDER.getLabel() : ""));
        title.getStyleClass().add("home-title");
        final Label sub = new Label(step == SetSeries.Step.OVER ? NeoText.get("series.record", s.wins(), s.losses())
                : NeoText.get("series.round", s.round() + 1, s.total(), edition == null ? "" : edition.getName()
                        + " (" + SeriesSetupScreen.year(edition) + ")"));
        sub.getStyleClass().add("home-subtitle");
        final VBox head = new VBox(4, title, sub);
        head.setAlignment(Pos.CENTER);
        head.setPadding(new Insets(24, 20, 10, 20));
        setTop(head);

        // ---- lo que toca ahora ----
        final String problem = step == SetSeries.Step.PLAY ? s.deckProblem() : null;
        final Label what = new Label(step == SetSeries.Step.OVER
                ? NeoText.get(s.wins() > s.losses() ? "series.over.won" : s.wins() < s.losses() ? "series.over.lost" : "series.over.tie")
                : NeoText.get("series.step." + step.name(), s.packs(), edition == null ? "" : edition.getName(),
                        SetSeries.BAN_AFTER));
        what.getStyleClass().add("series-what");
        what.setWrapText(true);
        what.setTextAlignment(javafx.scene.text.TextAlignment.CENTER);
        what.setAlignment(Pos.CENTER);
        what.setMaxWidth(UiScale.px(760));
        final Label mine = new Label(NeoText.get("series.collection", s.collectionSize(), s.deckSize()));
        mine.getStyleClass().add("home-subtitle");
        final VBox now = new VBox(8, what, mine);
        now.setAlignment(Pos.CENTER);
        now.getStyleClass().add("series-now");
        now.setPadding(new Insets(18));
        now.setMaxWidth(UiScale.px(820));
        if (problem != null) {
            final Label warn = new Label(NeoText.get(s.isCommander() ? "series.buildFirst.commander" : "series.buildFirst"));
            warn.getStyleClass().add("quest-problem");
            now.getChildren().add(warn);
        }

        // ---- las rondas ----
        final FlowPane rounds = new FlowPane(10, 10);
        rounds.setAlignment(Pos.TOP_CENTER);
        for (int r = 0; r < s.total(); r++) {
            rounds.getChildren().add(round(s, r));
        }
        final VBox body = new VBox(18, now, rounds);
        body.setAlignment(Pos.TOP_CENTER);
        body.setPadding(new Insets(6, 30, 10, 30));
        final ScrollPane scroll = new ScrollPane(body);
        scroll.getStyleClass().add("dialog-scroll");
        scroll.setFitToWidth(true);
        scroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        setCenter(new StackPane(scroll, overlay));

        // ---- abajo: borrar a la izquierda; volver y la accion a la derecha ----
        final Button delete = button("series.delete", "btn-danger", () -> confirmDelete(s, actions));
        final Region gap = new Region();
        HBox.setHgrow(gap, Priority.ALWAYS);
        final HBox footer = new HBox(12, delete, gap, button("common.back", "btn-secondary", actions::back));
        // Con que juega el rival, a la izquierda: se mira, no se juega (Justin, 28-12-2026).
        final forge.deck.Deck rival = s.rivalDeck();
        if (rival != null && !rival.getMain().isEmpty()) {
            final Button see = button("series.rival.deck", "btn-secondary", () -> showRival(rival));
            see.setId("series-rival");
            footer.getChildren().add(1, see);
        }
        footer.setAlignment(Pos.CENTER_LEFT);
        footer.getStyleClass().add("home-footer");
        footer.setPadding(new Insets(14, 30, 22, 30));
        // El mazo se puede retocar en cuanto hay algo que retocar; si no vale, es lo primero.
        final Button edit = button("draft.editDeck", problem != null ? "btn-primary" : "btn-secondary", actions::editDeck);
        if (s.collectionSize() > 0 && step != SetSeries.Step.OVER) {
            footer.getChildren().add(edit);
        }
        final Runnable action = switch (step) {
            case OPEN -> actions::open;
            case LEADER -> actions::leader;
            case PLAY -> actions::play;
            case PRIZE -> actions::prize;
            case BAN -> actions::ban;
            case NEXT -> actions::next;
            case OVER -> null;
        };
        if (action != null) {
            final Button go = new Button(NeoText.get("series.do." + step.name(), s.packs()));
            go.getStyleClass().addAll(problem != null ? "btn-secondary" : "btn-primary", "btn-play");
            go.setId("series-go");
            go.setMinWidth(Region.USE_PREF_SIZE);
            go.setDisable(problem != null);
            go.setOnAction(e -> action.run());
            footer.getChildren().add(go);
        }
        setBottom(footer);
    }

    /** Una ronda: su expansion y como fue. */
    private static Region round(final SetSeries s, final int r) {
        final CardEdition e = s.edition(r);
        final String results = s.results();
        final boolean played = r < results.length();
        final boolean won = played && results.charAt(r) == 'W';
        final Label code = new Label((r + 1) + "  ·  " + (e == null ? s.order().get(r) : e.getCode()));
        code.getStyleClass().add("set-code");
        final Label name = new Label(e == null ? "" : e.getName());
        name.getStyleClass().add("duel-name");
        name.setWrapText(true);
        name.setMaxWidth(UiScale.px(180));
        final Label how = new Label(!played ? " " : won
                ? NeoText.get("series.won") + (s.prize(r).isEmpty() ? "" : "  ·  " + forge.util.CardTranslation.getTranslatedName(s.prize(r))) : NeoText.get("series.lost"));
        how.getStyleClass().add(!played ? "home-subtitle" : won ? "series-round-won" : "series-round-lost");
        how.setMaxWidth(UiScale.px(180));
        final VBox box = new VBox(2, code, name, how);
        box.getStyleClass().addAll("set-tile", "series-round");
        box.setPadding(new Insets(8, 10, 8, 10));
        box.setPrefWidth(UiScale.px(200));
        box.setMinHeight(UiScale.px(78));
        box.pseudoClassStateChanged(javafx.css.PseudoClass.getPseudoClass("picked"),
                r == s.round() && s.step() != SetSeries.Step.OVER);
        box.setOpacity(r > s.round() ? 0.55 : 1);
        return box;
    }

    /** Las cartas que acaban de salir, encima de la pantalla. */
    public void showNew(final String title, final List<PaperCard> cards) {
        final List<PaperCard> sorted = new java.util.ArrayList<>(cards);
        sorted.sort(java.util.Comparator.comparingInt((PaperCard c) -> -c.getRarity().ordinal())
                .thenComparing(PaperCard::getName));
        showCards(title, sorted);
    }

    private void showCards(final String title, final List<PaperCard> cards) {
        final Label head = new Label(title);
        head.getStyleClass().add("dialog-title");
        head.setWrapText(true);
        final ConquestCardGrid grid = new ConquestCardGrid(UiScale.px(130), c -> null, c -> { });
        grid.setCards(cards, c -> false, false);
        VBox.setVgrow(grid, Priority.ALWAYS);
        final HBox buttons = new HBox(button("common.close", "btn-primary", overlay::hide));
        buttons.setAlignment(Pos.CENTER_RIGHT);
        final VBox box = new VBox(12, head, grid, buttons);
        box.getStyleClass().add("dialog");
        box.setPadding(new Insets(20));
        box.setMaxWidth(UiScale.px(1180));
        box.setId("series-new");
        CardZoom.install(box);
        overlay.setOnBackgroundClick(overlay::hide);
        overlay.show(box);
    }

    /** El mazo que lleva el rival ahora: lo rehace al abrir los sobres de cada ronda. */
    private void showRival(final forge.deck.Deck rival) {
        final List<PaperCard> cards = new java.util.ArrayList<>(rival.getMain().toFlatList());
        cards.sort(java.util.Comparator.comparing((PaperCard c) -> c.getRules().getType().isLand())
                .thenComparing(c -> c.getRules().getManaCost().getCMC()).thenComparing(PaperCard::getName));
        cards.addAll(0, rival.getCommanders());
        showCards(NeoText.get("series.rival.deck"), cards);
    }

    private void confirmDelete(final SetSeries s, final Actions actions) {
        overlay.setOnBackgroundClick(overlay::hide);
        overlay.show(new ConfirmDialog(NeoText.get("series.delete"), NeoText.get("series.delete.ask", s.label()),
                List.of(NeoText.get("questPick.delete.yes"), NeoText.get("common.cancel")), 1, choice -> {
                    overlay.hide();
                    if (choice != null && choice == 0) {
                        s.delete();
                        actions.deleted();
                    }
                }));
    }

    private static Button button(final String key, final String style, final Runnable action) {
        final Button b = new Button(NeoText.get(key));
        b.getStyleClass().add(style);
        b.setMinWidth(Region.USE_PREF_SIZE);
        b.setOnAction(e -> action.run());
        return b;
    }
}
