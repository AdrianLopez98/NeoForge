package forge.neo.ui;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.IntConsumer;

import forge.card.CardEdition;
import forge.neo.NeoText;
import forge.neo.series.SetSeries;
import javafx.css.PseudoClass;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.TextField;
import javafx.scene.input.MouseButton;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;

/**
 * Montar una {@link SetSeries}: por que expansion se empieza y como de larga.
 *
 * <p>La misma rejilla que el sellado ({@link SealedScreen}), pero en el orden en
 * que salieron: aqui elegir una expansion es elegir <b>en que anyo empiezas</b>.
 */
public class SeriesSetupScreen extends BorderPane {

    private static final PseudoClass PICKED = PseudoClass.getPseudoClass("picked");
    private static final PseudoClass SELECTED = PseudoClass.getPseudoClass("selected");

    /** Que puede hacer el jugador aqui. */
    public interface Actions {
        void start(CardEdition first, int rounds, int packs, SetSeries.Rival rival, boolean bestOfThree,
                   boolean commander);

        void back();
    }

    private final List<CardEdition> all = SetSeries.chronology();
    private List<CardEdition> shown = all;
    private CardEdition first = all.get(0);
    private int rounds = SetSeries.DEFAULT_LENGTH;
    private int packs = SetSeries.DEFAULT_PACKS;
    private SetSeries.Rival rival = SetSeries.Rival.NORMAL;
    private boolean bestOfThree = true;
    private boolean commander;

    private final FlowPane grid = new FlowPane(10, 10);
    private final Pager pager = new Pager(24, this::paint);
    private final Label chosen = new Label();
    private final HBox rivalRow = new HBox(6);

    public SeriesSetupScreen(final Actions actions) {
        getStyleClass().addAll("table-root", "home");

        final Label title = new Label(NeoText.get("series.title"));
        title.getStyleClass().add("home-title");
        final Label sub = new Label(NeoText.get("series.subtitle"));
        sub.getStyleClass().add("home-subtitle");
        sub.setWrapText(true);
        sub.setTextAlignment(javafx.scene.text.TextAlignment.CENTER);
        final VBox head = new VBox(2, title, sub);
        head.setAlignment(Pos.CENTER);
        head.setPadding(new Insets(24, 40, 10, 40));
        setTop(head);

        final TextField search = new TextField();
        search.setPromptText(NeoText.get("sealed.search"));
        search.getStyleClass().add("text-input");
        search.setPrefColumnCount(20);
        search.textProperty().addListener((o, was, is) -> filter(is));

        final ScrollPane scroll = new ScrollPane(grid);
        scroll.getStyleClass().add("dialog-scroll");
        scroll.setFitToWidth(true);
        scroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        VBox.setVgrow(scroll, Priority.ALWAYS);
        pager.fitTo(scroll, grid, UiScale.px(210), UiScale.px(50), 8);

        final List<String> lengths = new ArrayList<>();
        for (final int n : SetSeries.LENGTHS) {
            lengths.add(n == 0 ? NeoText.get("series.length.all") : String.valueOf(n));
        }
        final List<String> amounts = new ArrayList<>();
        for (final int n : SetSeries.PACKS) {
            amounts.add(String.valueOf(n));
        }
        final FlowPane options = new FlowPane(UiScale.px(28), UiScale.px(10));
        options.getChildren().addAll(
                option("series.format", segments(List.of(NeoText.get("series.format.limited"),
                        NeoText.get("series.format.commander")), 0, i -> commander = i == 1)),
                option("series.length", segments(lengths, indexOf(SetSeries.LENGTHS, rounds), i -> {
                    rounds = SetSeries.LENGTHS[i];
                    refresh();
                })),
                option("series.packs", segments(amounts, indexOf(SetSeries.PACKS, packs), i -> {
                    packs = SetSeries.PACKS[i];
                    paintRival();
                    refresh();
                })),
                option("series.games", segments(List.of(NeoText.get("series.games.1"), NeoText.get("series.games.3")),
                        1, i -> bestOfThree = i == 1)),
                option("series.rival", rivalRow));

        final VBox content = new VBox(12, caption("series.first"), search, scroll, pager, options);
        content.setPadding(new Insets(4, 30, 10, 30));
        VBox.setVgrow(content, Priority.ALWAYS);
        setCenter(content);

        final Button go = new Button(NeoText.get("series.start"));
        go.getStyleClass().addAll("btn-primary", "btn-play");
        go.setId("series-start");
        go.setMinWidth(Region.USE_PREF_SIZE);
        go.setOnAction(e -> actions.start(first, rounds, packs, rival, bestOfThree, commander));
        final Button back = new Button(NeoText.get("common.back"));
        back.getStyleClass().add("btn-secondary");
        back.setMinWidth(Region.USE_PREF_SIZE);
        back.setOnAction(e -> actions.back());
        chosen.getStyleClass().add("quest-ok");
        final Region gap = new Region();
        HBox.setHgrow(gap, Priority.ALWAYS);
        final HBox footer = new HBox(12, chosen, gap, back, go);
        footer.setAlignment(Pos.CENTER_LEFT);
        footer.getStyleClass().add("home-footer");
        footer.setPadding(new Insets(14, 30, 22, 30));
        setBottom(footer);

        paintRival();
        filter("");
        refresh();
    }

    private void filter(final String text) {
        final String q = text == null ? "" : text.trim().toLowerCase(Locale.ROOT);
        shown = new ArrayList<>();
        for (final CardEdition e : all) {
            if (q.isEmpty() || e.getName().toLowerCase(Locale.ROOT).contains(q)
                    || e.getCode().toLowerCase(Locale.ROOT).contains(q) || year(e).equals(q)) {
                shown.add(e);
            }
        }
        pager.reset();
        pager.setTotal(shown.size());
        paint();
    }

    private void paint() {
        grid.getChildren().clear();
        for (int i = pager.from(); i < Math.min(shown.size(), pager.to()); i++) {
            grid.getChildren().add(tile(shown.get(i)));
        }
    }

    private Region tile(final CardEdition e) {
        final Label code = new Label(e.getCode() + "  ·  " + year(e));
        code.getStyleClass().add("set-code");
        final Label name = new Label(e.getName());
        name.getStyleClass().add("duel-name");
        name.setWrapText(true);
        name.setMaxWidth(UiScale.px(190));
        name.setMinHeight(Region.USE_PREF_SIZE);
        final VBox box = new VBox(2, code, name);
        box.getStyleClass().add("set-tile");
        box.setPadding(new Insets(8, 10, 8, 10));
        box.setPrefWidth(UiScale.px(210));
        box.pseudoClassStateChanged(PICKED, e == first);
        box.setOnMouseClicked(ev -> {
            if (ev.getButton() == MouseButton.PRIMARY) {
                first = e;
                paint();
                refresh();
            }
        });
        return box;
    }

    /** El rival abre mas o menos sobres que tu: se dicen los que son, no solo "dificil". */
    private void paintRival() {
        final List<String> labels = new ArrayList<>();
        for (final SetSeries.Rival r : SetSeries.Rival.values()) {
            labels.add(NeoText.get("series.rival." + r.name(), r.packs(packs)));
        }
        rivalRow.getChildren().setAll(segments(labels, rival.ordinal(), i -> rival = SetSeries.Rival.values()[i]).getChildren());
    }

    /** "De Alpha (1993) a Ice Age (1995)". */
    private void refresh() {
        final int from = all.indexOf(first);
        final int to = rounds == 0 ? all.size() - 1 : Math.min(all.size(), from + rounds) - 1;
        chosen.setText(NeoText.get("series.span", first.getName(), year(first), all.get(to).getName(), year(all.get(to)),
                to - from + 1));
    }

    static String year(final CardEdition e) {
        return new java.text.SimpleDateFormat("yyyy", Locale.ROOT).format(e.getDate());
    }

    private static int indexOf(final int[] all, final int what) {
        for (int i = 0; i < all.length; i++) {
            if (all[i] == what) {
                return i;
            }
        }
        return 0;
    }

    private static HBox segments(final List<String> labels, final int selected, final IntConsumer pick) {
        final HBox row = new HBox(6);
        row.setAlignment(Pos.CENTER_LEFT);
        for (int i = 0; i < labels.size(); i++) {
            final int n = i;
            final Button b = new Button(labels.get(i));
            b.getStyleClass().add("segment");
            b.setMinWidth(Region.USE_PREF_SIZE);
            b.pseudoClassStateChanged(SELECTED, i == selected);
            b.setOnAction(e -> {
                for (final Node other : b.getParent().getChildrenUnmodifiable()) {
                    other.pseudoClassStateChanged(SELECTED, other == b);
                }
                pick.accept(n);
            });
            row.getChildren().add(b);
        }
        return row;
    }

    private static VBox option(final String key, final Node what) {
        return new VBox(6, caption(key), what);
    }

    private static Label caption(final String key) {
        final Label label = new Label(NeoText.get(key));
        label.getStyleClass().add("caption");
        return label;
    }
}
