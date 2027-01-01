package forge.neo.ui;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import forge.card.CardRarity;
import forge.item.PaperCard;
import forge.neo.NeoText;
import forge.neo.card.CardNode;
import forge.neo.league.League;
import forge.neo.league.LeagueCraft;
import forge.neo.league.LeagueFinder;
import forge.neo.league.LeagueMarks;
import forge.neo.league.LeagueMission;
import javafx.animation.PauseTransition;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import javafx.util.Duration;

/**
 * Fabricar la carta que te falta con el polvo de las que te sobran. Dos pestanyas con
 * la misma rejilla: a la derecha, la elegida, lo que cuesta (o lo que da) y su boton.
 * Al deshacer se marcan las que quieras, o todas las que ensenya el filtro.
 */
public class LeagueCraftScreen extends LeaguePage {

    private static final CardRarity[] RARITIES = {null, CardRarity.Common, CardRarity.Uncommon, CardRarity.Rare,
            CardRarity.MythicRare};

    private final League league;
    private final java.util.function.Consumer<List<LeagueMission>> onDone;
    private final TextField search = new TextField();
    private final CommanderColourFilter colours = new CommanderColourFilter("cq-dim", this::recolour);
    private final HBox colourRow = new HBox();
    private final CheckBox missing = new CheckBox(NeoText.get("league.craft.missing"));
    private final ConquestCardGrid grid = new ConquestCardGrid(UiScale.px(138), this::caption, this::choose);
    private final VBox side = panel();
    /** Se busca al parar de escribir: son miles de cartas. */
    private final PauseTransition settle = new PauseTransition(Duration.millis(220));
    private Map<String, Integer> have = Map.of();
    private boolean breaking;
    private CardRarity rarity;
    private LeagueFinder.Kind kind = LeagueFinder.Kind.ALL;
    /** -1 = cualquiera. */
    private int cost = -1;
    private PaperCard picked;
    private final LeagueMarks marks = new LeagueMarks();
    private List<PaperCard> shown = List.of();

    public LeagueCraftScreen(final League league, final Runnable onBack,
                             final java.util.function.Consumer<List<LeagueMission>> onDone) {
        super(league.division(), NeoText.get("league.craft"), NeoText.get("league.craft.subtitle"));
        this.league = league;
        this.onDone = onDone;

        final HBox tabs = ConquestPage.choice(List.of(NeoText.get("league.craft.make"), NeoText.get("league.craft.break")),
                0, i -> {
                    breaking = i == 1;
                    picked = null;
                    marks.clear();
                    fill(false);
                });
        final List<String> names = new ArrayList<>();
        for (final CardRarity r : RARITIES) {
            names.add(NeoText.get("league.rarity." + (r == null ? "all" : r.name())));
        }
        final HBox kinds = ConquestPage.choice(names, 0, i -> {
            rarity = RARITIES[i];
            fill(false);
        });
        search.setPromptText(NeoText.get("league.craft.search"));
        search.getStyleClass().add("text-input");
        search.setPrefColumnCount(20);
        settle.setOnFinished(e -> fill(false));
        search.textProperty().addListener((o, was, is) -> settle.playFromStart());
        missing.getStyleClass().add("rogue-check");
        missing.setOnAction(e -> fill(false));
        colourRow.getChildren().setAll(colours.build());
        final List<String> types = new ArrayList<>();
        for (final LeagueFinder.Kind k : LeagueFinder.Kind.values()) {
            types.add(NeoText.get(k.key));
        }
        final HBox type = ConquestPage.choice(types, 0, i -> {
            kind = LeagueFinder.Kind.values()[i];
            fill(false);
        });
        final List<String> costs = new ArrayList<>(List.of(NeoText.get("league.rarity.all")));
        for (int i = 0; i <= LeagueFinder.TOP_COST; i++) {
            costs.add(i == LeagueFinder.TOP_COST ? i + "+" : String.valueOf(i));
        }
        final HBox mana = new HBox(10, label(NeoText.get("conquest.aether.cost"), "cq-dim"), ConquestPage.choice(costs, 0, i -> {
            cost = i - 1;
            fill(false);
        }));
        mana.setAlignment(Pos.CENTER_LEFT);
        final FlowPane bar = new FlowPane(16, 10, tabs, search, kinds, colourRow, missing, type, mana);
        bar.setRowValignment(javafx.geometry.VPos.CENTER);
        bar.setPadding(new Insets(14, 22, 6, 22));

        side.setMinWidth(UiScale.px(300));
        side.setPrefWidth(UiScale.px(330));
        side.setAlignment(Pos.TOP_CENTER);
        HBox.setHgrow(grid, Priority.ALWAYS);
        final HBox body = new HBox(14, grid, side);
        body.setPadding(new Insets(4, 22, 12, 6));
        body.setFillHeight(true);
        VBox.setVgrow(body, Priority.ALWAYS);
        layout.setCenter(new VBox(bar, body));
        footer(onBack, null);
        fill(false);
    }

    private void recolour() {
        colourRow.getChildren().setAll(colours.build());
        fill(false);
    }

    private void fill(final boolean keepPage) {
        money(league);
        missing.setVisible(!breaking);
        missing.setManaged(!breaking);
        have = new HashMap<>();
        for (final Map.Entry<PaperCard, Integer> e : league.cards()) {
            have.merge(e.getKey().getName(), e.getValue(), Integer::sum);
        }
        final List<PaperCard> cards;
        if (breaking) {
            cards = new ArrayList<>();
            final String q = search.getText() == null ? "" : search.getText().trim().toLowerCase(Locale.ROOT);
            for (final Map.Entry<PaperCard, Integer> e : league.cards()) {
                final PaperCard c = e.getKey();
                if (LeagueCraft.spare(league, c) > 0 && wanted(c) && (q.isEmpty()
                        || c.getName().toLowerCase(Locale.ROOT).contains(q)
                        || forge.util.CardTranslation.getTranslatedName(c.getName()).toLowerCase(Locale.ROOT).contains(q))) {
                    cards.add(c);
                }
            }
            cards.sort(Comparator.comparingInt((PaperCard c) -> -LeagueCraft.gain(c.getRarity())).thenComparing(PaperCard::getName));
        } else {
            cards = LeagueCraft.craftable(league, search.getText(), this::wanted);
        }
        shown = colours.apply(cards);
        grid.setCards(shown, c -> breaking ? marks.of(c) > 0 : picked != null && c.getName().equals(picked.getName()), keepPage);
        paintSide();
    }

    private boolean wanted(final PaperCard c) {
        return (rarity == null || c.getRarity() == rarity || rarity == CardRarity.Rare && c.getRarity() == CardRarity.Special)
                && kind.is(c) && LeagueFinder.costs(c, cost)
                && (breaking || !missing.isSelected() || !have.containsKey(c.getName()));
    }

    private Node caption(final PaperCard c) {
        final int n = breaking ? LeagueCraft.spare(league, c) : have.getOrDefault(c.getName(), 0);
        return n == 0 ? null : label(NeoText.get(breaking ? "league.craft.spare" : "league.craft.have", n), "cq-dim");
    }

    private void choose(final PaperCard c) {
        picked = c;
        if (breaking) {
            marks.toggle(c, LeagueCraft.spare(league, c));
        }
        grid.repaintSelection();
        paintSide();
    }

    private void paintSide() {
        side.getChildren().clear();
        if (picked == null) {
            side.getChildren().add(label(NeoText.get(breaking ? "league.craft.break.pick" : "league.craft.pick"), "cq-dim"));
        } else {
            final CardNode big = new CardNode(UiScale.px(250));
            big.setRotationEnabled(false);
            big.setHoverEnabled(false);
            big.setBadgesVisible(false);
            big.setCard(forge.game.card.CardView.getCardForUi(picked));
            side.getChildren().add(big);
            if (!breaking) {
                final List<PaperCard> prints = LeagueCraft.printings(league, picked);
                if (prints.size() > 1) {
                    side.getChildren().add(printing(prints));
                }
            }
            final int n = breaking ? LeagueCraft.gain(picked.getRarity()) : LeagueCraft.cost(picked.getRarity());
            side.getChildren().add(label(NeoText.get(breaking ? "league.craft.gives" : "league.craft.costs", n), "lg-text"));
            if (breaking) {
                final int spare = LeagueCraft.spare(league, picked);
                if (spare > 1 && marks.of(picked) > 0) {
                    side.getChildren().add(copies(picked, spare));
                }
            } else {
                final Button go = new Button(NeoText.get("league.craft.make.do"));
                go.getStyleClass().add("btn-primary");
                go.setId("league-craft");
                go.setDisable(league.dust() < n);
                go.setOnAction(e -> make());
                side.getChildren().add(go);
                if (league.dust() < n) {
                    side.getChildren().add(label(NeoText.get("league.craft.short", n - league.dust()), "cq-warn"));
                }
            }
        }
        if (breaking) {
            paintMarks();
            final int[] extra = LeagueCraft.extras(league);
            if (extra[0] > 0) {
                final Label h = heading("league.craft.extras");
                h.setPadding(new Insets(16, 0, 0, 0));
                final Button all = new Button(NeoText.get("league.craft.extras.do", extra[0], extra[1]));
                all.getStyleClass().add("btn-secondary");
                all.setWrapText(true);
                all.setOnAction(e -> ask(NeoText.get("league.craft.extras"),
                        NeoText.get("league.craft.extras.ask", extra[0], extra[1]), NeoText.get("league.craft.break.do"), () -> {
                            LeagueCraft.breakExtras(league);
                            picked = null;
                            marks.clear();
                            fill(true);
                        }));
                side.getChildren().addAll(h, label(NeoText.get(league.isCommander() ? "league.craft.extras.note.commander"
                        : "league.craft.extras.note"), "cq-dim"), all);
            }
        }
    }

    /** Con que impresion la fabricas: "<  FDN #123  (2 / 5)  >". Da la vuelta. */
    private Node printing(final List<PaperCard> prints) {
        final int at = Math.max(0, prints.indexOf(picked));
        final Button before = new Button("\u2039");
        final Button after = new Button("\u203a");
        before.setOnAction(e -> print(prints.get((at + prints.size() - 1) % prints.size())));
        after.setOnAction(e -> print(prints.get((at + 1) % prints.size())));
        after.setId("league-print-next");
        for (final Button b : List.of(before, after)) {
            b.getStyleClass().add("btn-secondary");
        }
        final HBox row = new HBox(10, before, label(LeagueCraft.printingLabel(prints, picked), "lg-text"), after);
        row.setAlignment(Pos.CENTER);
        return row;
    }

    private void print(final PaperCard c) {
        picked = c;
        paintSide();
    }

    /** De la marcada, cuantas copias: "-  2 de 3  +". */
    private Node copies(final PaperCard c, final int spare) {
        final int n = marks.of(c);
        final Button less = new Button("\u2212");
        final Button more = new Button("+");
        less.setDisable(n <= 1);
        more.setDisable(n >= spare);
        less.setOnAction(e -> setCopies(c, n - 1, spare));
        more.setOnAction(e -> setCopies(c, n + 1, spare));
        for (final Button b : List.of(less, more)) {
            b.getStyleClass().add("btn-secondary");
        }
        final HBox row = new HBox(12, less, label(NeoText.get("league.craft.copies", n, spare), "lg-text"), more);
        row.setAlignment(Pos.CENTER);
        return row;
    }

    private void setCopies(final PaperCard c, final int n, final int spare) {
        marks.set(c, n, spare);
        paintSide();
    }

    /** Lo que llevas marcado, y marcar todo lo que se ve. */
    private void paintMarks() {
        if (!marks.isEmpty()) {
            final int n = marks.cards();
            final int dust = marks.dust();
            final Button go = new Button(NeoText.get("league.craft.extras.do", n, dust));
            go.getStyleClass().add("btn-primary");
            go.setId("league-craft");
            go.setWrapText(true);
            go.setOnAction(e -> {
                if (n == 1) {
                    breakMarked();
                } else {
                    ask(NeoText.get("league.craft.break"), NeoText.get("league.craft.extras.ask", n, dust) + "\n\n" + marks.detail(),
                            NeoText.get("league.craft.break.do"), this::breakMarked);
                }
            });
            side.getChildren().addAll(label(marks.detail(), "cq-dim"), go);
        }
        final HBox both = new HBox(10);
        both.setAlignment(Pos.CENTER);
        if (shown.stream().anyMatch(c -> marks.of(c) == 0)) {
            final Button all = new Button(NeoText.get("league.craft.all", shown.size()));
            all.getStyleClass().add("btn-secondary");
            all.setId("league-mark-all");
            all.setOnAction(e -> {
                for (final PaperCard c : shown) {
                    if (marks.of(c) == 0) {
                        marks.toggle(c, LeagueCraft.spare(league, c));
                    }
                }
                marked();
            });
            both.getChildren().add(all);
        }
        if (!marks.isEmpty()) {
            final Button none = new Button(NeoText.get("league.craft.none"));
            none.getStyleClass().add("btn-secondary");
            none.setOnAction(e -> {
                marks.clear();
                marked();
            });
            both.getChildren().add(none);
        }
        side.getChildren().add(both);
    }

    private void marked() {
        grid.repaintSelection();
        paintSide();
    }

    private void breakMarked() {
        marks.breakAll(league);
        picked = null;
        fill(true);
    }

    private void make() {
        final List<LeagueMission> done = LeagueCraft.craft(league, picked);
        fill(true);
        if (done != null && !done.isEmpty()) {
            onDone.accept(done);
        }
    }

    /** Solo capturas. */
    void breakForTest() {
        breaking = true;
        fill(false);
        ((Button) side.lookup("#league-mark-all")).fire();
        shown.stream().filter(c -> LeagueCraft.spare(league, c) > 1).findFirst().ifPresent(c -> {
            picked = c;
            paintSide();
        });
    }

    /** Solo capturas. */
    void pickForTest(final String name) {
        LeagueCraft.craftable(league, name, null).stream().findFirst().ifPresent(this::choose);
        final Node next = side.lookup("#league-print-next");
        if (next != null) {
            ((Button) next).fire();
        }
    }
}
