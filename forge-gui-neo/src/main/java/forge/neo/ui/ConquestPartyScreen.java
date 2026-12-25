package forge.neo.ui;

import forge.item.PaperCard;
import forge.neo.NeoText;
import forge.neo.card.CardNode;
import forge.neo.card.CardText;
import forge.neo.conquest.ConquestSession.Leader;
import forge.neo.conquest.ConquestSession;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;

/**
 * Con quien luchas: tus comandantes, cada uno con su propio mazo, y tus
 * planeswalkers. Clicar uno lo pone al frente; el boton de abajo abre su mazo.
 */
public final class ConquestPartyScreen extends ConquestPage {

    /** Lo que ensenya, leido de una vez en el hilo del modo. */
    public record Party(List<Leader> leaders, List<PaperCard> walkers, PaperCard walker) {
        public static Party read() {
            return new Party(ConquestSession.leaders(), ConquestSession.walkers(), ConquestSession.map().walker());
        }
    }

    public interface Actions {
        void deck(String commander);

        void back();
    }

    private final Runner runner;
    private final StackPane body = new StackPane();
    private final Label hint = label("", "cq-body");
    private final Button edit;
    private Party party;
    private boolean walkers;

    public ConquestPartyScreen(final Party party, final Runner runner, final Actions actions) {
        super(NeoText.get("conquest.door.party"), null);
        this.party = party;
        this.runner = runner;
        final HBox tabs = choice(List.of(NeoText.get("conquest.party.commanders", party.leaders().size()),
                NeoText.get("conquest.party.walkers", party.walkers().size())), 0, i -> {
                    walkers = i == 1;
                    paint();
                });
        final HBox head = new HBox(18, tabs, hint);
        head.setAlignment(Pos.CENTER_LEFT);
        head.setPadding(new Insets(14, 22, 2, 22));
        HBox.setHgrow(hint, Priority.ALWAYS);
        final VBox all = new VBox(head, body);
        VBox.setVgrow(body, Priority.ALWAYS);
        layout.setCenter(all);
        edit = button("conquest.party.edit", "btn-primary", () -> actions.deck(lead().name()));
        edit.getStyleClass().add("btn-play");
        footer(actions::back, edit);
        paint();
    }

    private Leader lead() {
        return party.leaders().stream().filter(Leader::selected).findFirst().orElse(party.leaders().get(0));
    }

    private void paint() {
        hint.setText(NeoText.get(walkers ? "conquest.party.walkers.hint" : "conquest.party.commanders.hint"));
        edit.setText(NeoText.get("conquest.party.edit", CardText.nameOf(lead().card())));
        final ConquestCardGrid grid;
        if (walkers) {
            grid = new ConquestCardGrid(UiScale.px(190), null, c -> change(() -> ConquestSession.setWalker(c)));
            grid.setCards(party.walkers(), c -> c.equals(party.walker()), false);
        } else {
            final Map<PaperCard, Leader> by = new HashMap<>();
            final List<PaperCard> cards = new ArrayList<>();
            for (final Leader l : party.leaders()) {
                by.put(l.card(), l);
                cards.add(l.card());
            }
            // Con pocos, grandes: se empieza con uno y la pantalla entera es suya.
            final double w = UiScale.px(cards.size() <= 5 ? 270 : 190);
            grid = new ConquestCardGrid(w, c -> caption(by.get(c)),
                    c -> change(() -> ConquestSession.lead(by.get(c).name())));
            grid.setLast(nextOne(w));
            grid.setCards(cards, c -> by.get(c).selected(), false);
        }
        body.getChildren().setAll(grid);
    }

    /** El hueco del siguiente: de donde salen mas comandantes, que no lo decia nadie. */
    private static Region nextOne(final double w) {
        final Label text = label(NeoText.get("conquest.party.next"), "cq-body");
        text.setTextAlignment(javafx.scene.text.TextAlignment.CENTER);
        text.setMaxWidth(w * 0.76);
        final VBox box = new VBox(UiScale.px(14), new javafx.scene.Group(icon(EMBLEM, "cq-emblem", 4)), text);
        box.setAlignment(Pos.CENTER);
        box.getStyleClass().add("cq-next");
        final double h = w * CardNode.ASPECT;
        box.setMinSize(w, h);
        box.setPrefSize(w, h);
        box.setMaxSize(w, h);
        return box;
    }

    private static VBox caption(final Leader l) {
        final Label deck = label(l.problem() == null ? NeoText.get("conquest.deckOf", l.cards())
                : l.cards() == 0 ? NeoText.get("conquest.deckNone") : NeoText.get("conquest.deckShort", l.cards()),
                l.problem() == null ? "cq-body" : "cq-warn");
        final VBox box = new VBox(0, deck);
        box.setAlignment(Pos.TOP_CENTER);
        if (l.wins() + l.losses() > 0) {
            box.getChildren().add(label(NeoText.get("conquest.record", l.wins(), l.losses()), "cq-dim"));
        }
        return box;
    }

    private void change(final Runnable what) {
        runner.run(() -> {
            what.run();
            return Party.read();
        }, now -> {
            party = now;
            paint();
        });
    }

    /** Solo capturas: la pestanya de planeswalkers. */
    public void testWalkers() {
        walkers = true;
        paint();
    }
}
