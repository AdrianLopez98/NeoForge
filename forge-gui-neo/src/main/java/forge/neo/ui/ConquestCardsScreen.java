package forge.neo.ui;

import forge.item.PaperCard;
import forge.neo.NeoText;
import forge.neo.card.CardText;
import forge.neo.conquest.ConquestMapView;
import forge.neo.conquest.ConquestSession;
import forge.neo.deck.SearchTerms;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;

/**
 * Las cartas que has desbloqueado, y lo exiliado. Exiliar cambia cartas por
 * fragmentos de Eter y se puede deshacer pagando el doble, asi que se eligen varias
 * y se pregunta una vez, con lo que dan.
 */
public final class ConquestCardsScreen extends ConquestPage {

    /** Lo que ensenya, leido de una vez en el hilo del modo. */
    public record Cards(boolean exiled, List<PaperCard> cards, Set<PaperCard> fresh, int shards, int emblems) {
        public static Cards read(final boolean exiled) {
            final List<PaperCard> cards = ConquestSession.cards(exiled);
            final Set<PaperCard> fresh = new HashSet<>();
            for (final PaperCard c : cards) {
                if (!exiled && ConquestSession.isNew(c)) {
                    fresh.add(c);
                }
            }
            // Lo nuevo, delante: es lo que se viene a mirar.
            final List<PaperCard> order = new ArrayList<>(cards.stream().filter(fresh::contains).toList());
            order.addAll(cards.stream().filter(c -> !fresh.contains(c)).toList());
            final ConquestMapView m = ConquestSession.map();
            return new Cards(exiled, order, fresh, m.shards(), m.emblems());
        }
    }

    private final Runner runner;
    private final Set<PaperCard> chosen = new LinkedHashSet<>();
    private final CardFilterBar filters = new CardFilterBar(this::refilter);
    private final TextField search = new TextField();
    private final ConquestCardGrid grid;
    private final Label empty = label("", "cq-body");
    private final Label count = label("", "cq-dim");
    private final Button trade = new Button();
    private final Button clear;
    private Cards now;
    /** Lo que vale lo elegido: lo calcula el hilo del modo. */
    private int worth;

    public ConquestCardsScreen(final Cards first, final Runner runner, final Runnable back) {
        super(NeoText.get("conquest.door.cards"), null);
        this.now = first;
        this.runner = runner;
        grid = new ConquestCardGrid(UiScale.px(170), this::caption, this::toggle);
        final HBox tabs = choice(List.of(NeoText.get("conquest.cards.mine"), NeoText.get("conquest.cards.exiled")), 0,
                i -> load(i == 1, false));
        search.setPromptText(NeoText.get("deck.search"));
        search.getStyleClass().add("text-input");
        search.setPrefColumnCount(20);
        search.setMinWidth(UiScale.px(160));
        search.textProperty().addListener(o -> refilter());
        final HBox head = new HBox(16, tabs, search, filters.bar());
        HBox.setHgrow(filters.bar(), Priority.ALWAYS);
        head.setAlignment(Pos.CENTER_LEFT);
        head.setPadding(new Insets(12, 22, 2, 22));
        final StackPane middle = new StackPane(grid, empty);
        final VBox all = new VBox(head, filters.advanced(), middle);
        VBox.setVgrow(middle, Priority.ALWAYS);
        layout.setCenter(all);
        trade.getStyleClass().addAll("btn-primary", "btn-play");
        trade.setOnAction(e -> confirm());
        clear = button("conquest.cards.clear", "btn-secondary", () -> {
            chosen.clear();
            worthChanged();
        });
        footer(back, trade, count, clear);
        refilter();
        worthChanged();
    }

    private Node caption(final PaperCard c) {
        return now.fresh().contains(c) ? label(NeoText.get("conquest.cards.new"), "cq-new") : null;
    }

    private void load(final boolean exiled, final boolean keep) {
        runner.run(() -> Cards.read(exiled), cards -> {
            now = cards;
            chosen.clear();
            show(keep);
            worthChanged();
        });
    }

    private void refilter() {
        if (now != null && grid != null) {
            show(false);
        }
    }

    private void show(final boolean keep) {
        final List<PaperCard> list = now.cards().stream()
                .filter(c -> !filters.isActive() || filters.test(c)).filter(this::found).toList();
        grid.setCards(list, chosen::contains, keep);
        empty.setText(list.isEmpty() ? NeoText.get(now.exiled() && now.cards().isEmpty() ? "conquest.cards.noExile"
                : "conquest.cards.noMatch") : "");
        count.setText(NeoText.get("conquest.cards.count", list.size()));
        money(now.shards(), now.emblems());
    }

    /** Por nombre o tipo, en tu idioma y en ingles, como en la enciclopedia. */
    private boolean found(final PaperCard c) {
        final String type = c.getRules().getType().toString().toLowerCase(Locale.ROOT);
        final String mine = CardText.typeOf(c).toLowerCase(Locale.ROOT);
        final String q = search.getText().trim().toLowerCase(Locale.ROOT);
        return SearchTerms.matchesButArtists(q, new String[] {type, mine},
                c.getName().toLowerCase(Locale.ROOT), CardText.nameOf(c).toLowerCase(Locale.ROOT), type, mine)
                && forge.neo.deck.CardLibrary.ofArtists(c, q);
    }

    private void toggle(final PaperCard c) {
        if (!chosen.remove(c)) {
            chosen.add(c);
        }
        worthChanged();
    }

    private void worthChanged() {
        grid.repaintSelection();
        final List<PaperCard> what = List.copyOf(chosen);
        final boolean exiled = now.exiled();
        clear.setVisible(!what.isEmpty());
        trade.setDisable(true);
        trade.setText(NeoText.get(exiled ? "conquest.cards.pickBack" : "conquest.cards.pickOut"));
        if (what.isEmpty()) {
            return;
        }
        runner.run(() -> ConquestSession.value(what, exiled), v -> {
            if (!what.equals(List.copyOf(chosen))) {
                return; // ya se ha elegido otra cosa
            }
            worth = v;
            trade.setText(NeoText.get(exiled ? "conquest.cards.back" : "conquest.cards.out", what.size(),
                    String.format("%,d", v)));
            trade.setDisable(false);
        });
    }

    private void confirm() {
        final List<PaperCard> what = List.copyOf(chosen);
        final boolean exiled = now.exiled();
        final String value = String.format("%,d", worth);
        // Si no se puede, se dice antes de preguntar y no despues de que diga que si.
        runner.run(() -> java.util.Optional.ofNullable(ConquestSession.tradeProblem(what, exiled)), why -> {
            if (why.isPresent()) {
                tell(NeoText.get("conquest.door.cards"), why.get());
            } else {
                confirm(what, exiled, value);
            }
        });
    }

    private void confirm(final List<PaperCard> what, final boolean exiled, final String value) {
        ask(trade.getText(), NeoText.get(exiled ? "conquest.cards.back.ask" : "conquest.cards.out.ask", what.size(), value),
                NeoText.get("common.accept"), () -> runner.run(
                        () -> java.util.Optional.ofNullable(ConquestSession.trade(what, exiled)), problem -> {
                    if (problem.isPresent()) {
                        tell(NeoText.get("conquest.door.cards"), problem.get());
                    } else {
                        load(exiled, true);
                    }
                }));
    }

    /** Solo capturas: elige las primeras. */
    public void testPick(final int n) {
        now.cards().stream().limit(n).forEach(chosen::add);
        worthChanged();
    }
}
