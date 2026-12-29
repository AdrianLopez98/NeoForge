package forge.neo.ui;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import forge.card.CardEdition;
import forge.item.BoosterPack;
import forge.item.PaperCard;
import forge.neo.NeoText;
import forge.neo.league.League;
import forge.neo.quest.NeoQuestShop;
import forge.neo.quest.PackContents;
import javafx.css.PseudoClass;
import javafx.geometry.Insets;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.TextField;
import javafx.scene.input.MouseButton;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;

/** Los sobres de la Liga: los que tienes por abrir y comprar mas. La expansion se elige al abrir. */
public class LeaguePacksScreen extends LeaguePage {

    public interface Actions {
        void open(CardEdition e, int howMany);

        void buy(int howMany);

        void craft();

        void back();
    }

    private static final PseudoClass PICKED = PseudoClass.getPseudoClass("picked");
    /** De una vez: mas es una pared de cartas. */
    private static final int AT_ONCE = 10;

    private final League league;
    private final Actions actions;
    private final List<CardEdition> all;
    private List<CardEdition> shown;
    private CardEdition picked;

    private final FlowPane grid = new FlowPane(10, 10);
    private final Pager pager = new Pager(24, this::paint);
    private final VBox side = panel();

    public LeaguePacksScreen(final League league, final CardEdition last, final Actions actions) {
        super(league.division(), NeoText.get("league.shop"), NeoText.get("league.shop.subtitle"));
        this.league = league;
        this.actions = actions;
        all = league.boosterSets();
        shown = all;
        picked = last != null && all.contains(last) ? last : all.get(0);
        money(league);

        final TextField search = new TextField();
        search.setPromptText(NeoText.get("sealed.search"));
        search.getStyleClass().add("text-input");
        search.setMaxWidth(UiScale.px(420));
        search.textProperty().addListener((o, was, is) -> filter(is));
        final ScrollPane scroll = new ScrollPane(grid);
        scroll.getStyleClass().add("dialog-scroll");
        scroll.setFitToWidth(true);
        scroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        VBox.setVgrow(scroll, Priority.ALWAYS);
        pager.fitTo(scroll, grid, UiScale.px(200), UiScale.px(50), 8);
        final VBox left = new VBox(12, search, scroll, pager);
        HBox.setHgrow(left, Priority.ALWAYS);
        side.setMinWidth(UiScale.px(330));
        side.setPrefWidth(UiScale.px(340));
        side.setMaxHeight(USE_PREF_SIZE);
        final HBox body = new HBox(18, left, side);
        body.setPadding(new Insets(16, 22, 16, 22));
        layout.setCenter(body);
        footer(actions::back, null, ConquestPage.button("league.craft", "btn-secondary", actions::craft));
        pager.setTotal(shown.size());
        paint();
        paintSide();
    }

    private void filter(final String text) {
        final String q = text == null ? "" : text.trim().toLowerCase(Locale.ROOT);
        shown = new ArrayList<>();
        for (final CardEdition e : all) {
            if (q.isEmpty() || e.getName().toLowerCase(Locale.ROOT).contains(q)
                    || e.getCode().toLowerCase(Locale.ROOT).contains(q)) {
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
            final CardEdition e = shown.get(i);
            grid.getChildren().add(tile(e, e == picked, () -> {
                picked = e;
                paint();
                paintSide();
            }));
        }
    }

    /** Una expansion para elegir. Tambien en {@link LeagueSetDialog}. */
    static Region tile(final CardEdition e, final boolean picked, final Runnable onPick) {
        final Label code = new Label(e.getCode() + "  ·  " + SeriesSetupScreen.year(e));
        code.getStyleClass().add("set-code");
        final Label name = new Label(e.getName());
        name.getStyleClass().add("duel-name");
        name.setWrapText(true);
        name.setMaxWidth(UiScale.px(180));
        name.setMinHeight(Region.USE_PREF_SIZE);
        final VBox box = new VBox(2, code, name);
        box.getStyleClass().add("set-tile");
        box.setPadding(new Insets(8, 10, 8, 10));
        box.setPrefWidth(UiScale.px(200));
        box.pseudoClassStateChanged(PICKED, picked);
        box.setOnMouseClicked(ev -> {
            if (ev.getButton() == MouseButton.PRIMARY) {
                onPick.run();
            }
        });
        return box;
    }

    /** Lo que puede salir en un sobre de la elegida, como en la Quest (Discord, 29-12-2026). */
    public void peek() {
        final Map<String, Integer> owned = new HashMap<>();
        for (final Map.Entry<PaperCard, Integer> c : league.cards()) {
            owned.merge(c.getKey().getName(), c.getValue(), Integer::sum);
        }
        final BoosterPack sample = NeoQuestShop.boosterOf(picked);
        dialogs().setOnBackgroundClick(dialogs()::hide);
        dialogs().show(new PackPreview(picked.getName(), PackContents.of(picked), owned,
                sample == null ? 0 : sample.getTotalCards(), getWidth(), getHeight(), null,
                dialogs()::hide));
    }

    private void paintSide() {
        final int have = league.packs();
        final Label name = label(picked.getName(), "lg-pack-name");
        final Label left = label(NeoText.get(have == 1 ? "league.packs.one" : "league.packs.many", have), "lg-text");
        final Button one = wide(NeoText.get("league.open.one"), "btn-primary", () -> actions.open(picked, 1));
        one.setId("league-open");
        one.setDisable(have < 1);
        side.getChildren().setAll(name, left, wide(NeoText.get("league.packs.peek"), "btn-secondary", this::peek), one);
        final int several = Math.min(AT_ONCE, have);
        if (several > 1) {
            side.getChildren().add(wide(NeoText.get("league.open.many", several), "btn-secondary",
                    () -> actions.open(picked, several)));
        }
        final Label buy = heading("league.buy");
        buy.setPadding(new Insets(14, 0, 0, 0));
        side.getChildren().add(buy);
        for (final int n : new int[] {1, 5, 10}) {
            final Button b = wide(NeoText.get(n == 1 ? "league.buy.one" : "league.buy.many", n, n * League.PACK_PRICE),
                    "btn-secondary", () -> actions.buy(n));
            b.setDisable(league.credits() < n * League.PACK_PRICE);
            side.getChildren().add(b);
        }
        side.getChildren().add(label(NeoText.get("league.buy.note"), "cq-dim"));
    }

    private static Button wide(final String text, final String style, final Runnable action) {
        final Button b = new Button(text);
        b.getStyleClass().add(style);
        b.setMaxWidth(Double.MAX_VALUE);
        b.setOnAction(e -> action.run());
        return b;
    }

    /** Los sobres que se acaban de abrir, por encima; al cerrar, {@code then}. */
    void showOpened(final League.Opened o, final CardEdition e, final Runnable then) {
        dialogs().setOnBackgroundClick(null);
        final double w = getWidth() > 0 ? getWidth() : getScene().getWidth();
        final double h = getHeight() > 0 ? getHeight() : getScene().getHeight();
        dialogs().show(new PackOpening(e.getName(), NeoText.get("league.opened", o.cards().size(), o.fresh().size()),
                o.cards(), c -> o.fresh().contains(c.getName()), w, h, then));
    }
}
