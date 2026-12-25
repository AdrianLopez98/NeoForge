package forge.neo.ui;

import forge.card.ColorSet;
import forge.card.MagicColor;
import forge.game.card.CardView;
import forge.gamemodes.planarconquest.ConquestAether.Filter;
import forge.gamemodes.planarconquest.ConquestUtil.CMCFilter;
import forge.gamemodes.planarconquest.ConquestUtil.RarityFilter;
import forge.gamemodes.planarconquest.ConquestUtil.TypeFilter;
import forge.item.PaperCard;
import forge.neo.NeoText;
import forge.neo.card.CardNode;
import forge.neo.card.CardText;
import forge.neo.conquest.ConquestSession;
import java.util.ArrayList;
import java.util.List;
import java.util.function.UnaryOperator;
import javafx.animation.Animation;
import javafx.animation.FadeTransition;
import javafx.animation.ParallelTransition;
import javafx.animation.ScaleTransition;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.util.Duration;

/**
 * El Eter: gastar fragmentos en una carta al azar del plano, acotando color, tipo,
 * rareza y coste. A la izquierda lo que se pide y a la derecha lo que sale; se dice
 * siempre cuantas hay y cuanto cuesta <b>antes</b> de pagar.
 */
public final class ConquestAetherScreen extends ConquestPage {

    private final Runner runner;
    private final String plane;
    private final int emblems;
    private final VBox filters = new VBox(14);
    private final StackPane stage = new StackPane();
    private final Label counts = label("", "cq-body");
    private final Button pull = new Button();
    private final HBox last = new HBox(8);
    private ConquestSession.Aether now;
    private Animation reveal;

    public ConquestAetherScreen(final ConquestSession.Aether first, final String plane, final int emblems,
                                final Runner runner, final Runnable back) {
        super(NeoText.get("conquest.door.aether"), NeoText.get("conquest.aether.hint", plane));
        this.now = first;
        this.plane = plane;
        this.emblems = emblems;
        this.runner = runner;
        filters.setPadding(new Insets(22));
        filters.setMinWidth(UiScale.px(440));
        filters.setPrefWidth(UiScale.px(440));
        filters.getStyleClass().add("cq-aether-side");
        buildFilters();
        stage.getChildren().add(portal());
        last.setAlignment(Pos.CENTER);
        last.setPadding(new Insets(0, 0, 14, 0));
        last.setMinHeight(UiScale.px(112));
        final VBox right = new VBox(stage, last);
        VBox.setVgrow(stage, Priority.ALWAYS);
        final HBox all = new HBox(filters, right);
        HBox.setHgrow(right, Priority.ALWAYS);
        layout.setCenter(all);
        pull.getStyleClass().addAll("btn-primary", "btn-play");
        pull.setOnAction(e -> pull());
        footer(back, pull);
        paint();
        sceneProperty().addListener((o, was, is) -> {
            if (is == null && reveal != null) {
                reveal.stop();
            }
        });
    }

    private void buildFilters() {
        final Filter f = now.filter();
        final HBox colours = new HBox(8);
        colours.setAlignment(Pos.CENTER_LEFT);
        for (final byte c : MagicColor.WUBRG) {
            final Button b = new Button();
            b.setGraphic(ManaIcons.view(MagicColor.toShortString(c), UiScale.px(24)));
            b.getStyleClass().add("cq-choice");
            mark(b, f.colors().hasAnyColor(c));
            b.setOnAction(e -> {
                final int mask = now.filter().colors().getColor() ^ c;
                mark(b, (mask & c) != 0);
                change(x -> new Filter(ColorSet.fromMask(mask), x.type(), x.rarity(), x.cmc()));
            });
            colours.getChildren().add(b);
        }
        filters.getChildren().setAll(
                group("conquest.aether.colours", colours),
                group("conquest.aether.type", choice(names("conquest.aether.type.", TypeFilter.values()), f.type().ordinal(),
                        i -> change(x -> new Filter(x.colors(), TypeFilter.values()[i], x.rarity(), x.cmc())))),
                group("conquest.aether.rarity", choice(names("conquest.aether.rarity.", RarityFilter.values()), f.rarity().ordinal(),
                        i -> change(x -> new Filter(x.colors(), x.type(), RarityFilter.values()[i], x.cmc())))),
                group("conquest.aether.cost", choice(List.of("0-3", "2-5", "4-7", "6+"), f.cmc().ordinal(),
                        i -> change(x -> new Filter(x.colors(), x.type(), x.rarity(), CMCFilter.values()[i])))),
                counts);
    }

    private static List<String> names(final String prefix, final Enum<?>[] values) {
        final List<String> out = new ArrayList<>();
        for (final Enum<?> v : values) {
            out.add(NeoText.get(prefix + v.name().toLowerCase(java.util.Locale.ROOT)));
        }
        return out;
    }

    private static Region group(final String key, final Node row) {
        return new VBox(6, label(NeoText.get(key), "cq-section"), row);
    }

    private void change(final UnaryOperator<Filter> how) {
        final Filter f = how.apply(now.filter());
        now = new ConquestSession.Aether(f, 0, 0, 0, 0, 0, 0, 0, 0, now.shards());
        pull.setDisable(true);
        runner.run(() -> ConquestSession.aether(f), a -> {
            if (a.filter().equals(now.filter())) {
                now = a;
                paint();
            }
        });
    }

    private void paint() {
        money(now.shards(), emblems);
        counts.setText(now.locked() == 0 ? NeoText.get("conquest.aether.allMine", plane)
                : !now.available() ? NeoText.get("conquest.aether.none")
                : NeoText.get("conquest.aether.counts", now.matching(), now.commons(), now.uncommons(), now.rares(), now.mythics()));
        pull.setText(now.available() ? NeoText.get("conquest.aether.pull", String.format("%,d", now.cost()))
                : NeoText.get("conquest.aether.pullNone"));
        pull.setDisable(!now.available() || !now.affordable());
        if (now.available() && !now.affordable()) {
            pull.setText(NeoText.get("conquest.aether.short", String.format("%,d", now.cost())));
        }
    }

    /** Lo que se ve antes de sacar nada: el dorso y que va a pasar. */
    private Region portal() {
        final Region back = new Region();
        back.getStyleClass().add("cq-aether-back");
        final double w = UiScale.px(300);
        back.setMinSize(w, w * CardNode.ASPECT);
        back.setMaxSize(w, w * CardNode.ASPECT);
        final StackPane box = new StackPane(back, new javafx.scene.Group(icon(GEM, "cq-shard", 7)));
        box.setMaxSize(w, w * CardNode.ASPECT);
        return box;
    }

    private void pull() {
        pull.setDisable(true);
        final Filter f = now.filter();
        runner.run(() -> new Object[] {ConquestSession.pull(f), ConquestSession.aether(f)}, got -> {
            now = (ConquestSession.Aether) got[1];
            paint();
            if (got[0] != null) {
                show((PaperCard) got[0]);
            }
        });
    }

    private void show(final PaperCard card) {
        if (reveal != null) {
            reveal.stop();
        }
        final CardNode node = new CardNode(UiScale.px(300));
        node.setRotationEnabled(false);
        node.setHoverEnabled(false);
        node.setCard(CardView.getCardForUi(card));
        final VBox box = new VBox(10, node, label(CardText.nameOf(card), "cq-side-name"));
        box.setAlignment(Pos.CENTER);
        box.setMaxSize(USE_PREF_SIZE, USE_PREF_SIZE);
        stage.getChildren().setAll(box);
        final CardNode small = new CardNode(UiScale.px(66));
        small.setRotationEnabled(false);
        small.setHoverEnabled(false);
        small.setBadgesVisible(false);
        small.setCard(CardView.getCardForUi(card));
        last.getChildren().add(0, small);
        if (last.getChildren().size() > 10) {
            last.getChildren().remove(10);
        }
        if (!CardNode.areAnimationsEnabled()) {
            return;
        }
        final ScaleTransition s = new ScaleTransition(Duration.millis(260), box);
        s.setFromX(0.6);
        s.setFromY(0.6);
        s.setToX(1);
        s.setToY(1);
        final FadeTransition fade = new FadeTransition(Duration.millis(260), box);
        fade.setFromValue(0);
        fade.setToValue(1);
        reveal = new ParallelTransition(s, fade);
        reveal.play();
    }

    /** Solo capturas: saca una. */
    public void testPull() {
        pull();
    }
}
