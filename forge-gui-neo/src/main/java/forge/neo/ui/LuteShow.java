package forge.neo.ui;

import java.util.List;

import forge.card.CardEdition;
import forge.game.card.CardView;
import forge.item.PaperCard;
import forge.neo.NeoText;
import forge.neo.card.CardNode;
import forge.neo.lute.LuteEvent;
import forge.neo.lute.LuteRewardCards;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;

/** Los dialogos de L.U.T.E.: lo que ha pasado en un partido y las cartas que han cambiado de sitio. */
public final class LuteShow {

    /** A partir de aqui no son un premio, son un sobre: se abren. */
    private static final int A_PACK = 9;

    private LuteShow() {
    }

    static StackPane card(final PaperCard c, final double width) {
        final CardNode node = new CardNode(width);
        node.setRotationEnabled(false);
        node.setHoverEnabled(false);
        node.setBadgesVisible(false);
        node.setCard(CardView.getCardForUi(c));
        final StackPane box = new StackPane(node);
        box.setMaxSize(Region.USE_PREF_SIZE, Region.USE_PREF_SIZE);
        return box;
    }

    private static Overlay on(final Scene scene) {
        return scene.getRoot() instanceof LeaguePage ? ((LeaguePage) scene.getRoot()).dialogs() : null;
    }

    /** Un sobre entero, boca abajo. */
    public static void open(final Scene scene, final String title, final String subtitle, final List<PaperCard> cards,
            final Runnable then) {
        final Overlay o = on(scene);
        if (o == null || cards.isEmpty()) {
            then.run();
            return;
        }
        o.setOnBackgroundClick(null);
        o.show(new PackOpening(title, subtitle, cards, null, scene.getWidth(), scene.getHeight(), () -> {
            o.hide();
            then.run();
        }));
    }

    /**
     * Como ha ido el partido y que cartas ha movido. Sin nada que contar no sale.
     *
     * @param title el titular, o null si solo interesan las cartas (una ronda que se cierra)
     */
    public static void news(final Scene scene, final LuteEvent event, final String title, final String score,
            final LuteEvent.News news) {
        final List<PaperCard> pack = news == null ? List.of() : news.gained(LuteRewardCards.Kind.REINFORCEMENT);
        if (pack.size() >= A_PACK) {
            final CardEdition set = event.recoverySet();
            final Runnable rest = () -> dialog(scene, title, score, news, false);
            open(scene, NeoText.get("lute.recovery.title"), set == null ? "" : set.getName(), pack, rest);
        } else {
            dialog(scene, title, score, news, true);
        }
    }

    private static void dialog(final Scene scene, final String title, final String score, final LuteEvent.News news,
            final boolean recovery) {
        final Overlay o = on(scene);
        final boolean cards = news != null && !(news.gained(LuteRewardCards.Kind.ANTE).isEmpty()
                && news.gained(LuteRewardCards.Kind.VICTORY_LOOT).isEmpty() && news.lost().isEmpty()
                && (!recovery || news.gained(LuteRewardCards.Kind.REINFORCEMENT).isEmpty()));
        if (o == null || title == null && !cards) {
            return;
        }
        final Label t = new Label(title == null ? NeoText.get("lute.news") : title);
        t.getStyleClass().add("dialog-title");
        final VBox box = new VBox(12, t);
        box.getStyleClass().add("dialog");
        box.setPadding(new Insets(20, 24, 18, 24));
        box.setPrefWidth(UiScale.px(640));
        box.setMaxWidth(UiScale.px(760));
        box.setMaxHeight(Region.USE_PREF_SIZE);
        if (score != null) {
            box.getChildren().add(ConquestPage.label(score, "cq-dim"));
        }
        if (cards) {
            add(box, "lute.last.got", news.gained(LuteRewardCards.Kind.VICTORY_LOOT));
            add(box, "lute.last.got", news.gained(LuteRewardCards.Kind.ANTE));
            if (recovery) {
                add(box, "lute.recovery.title", news.gained(LuteRewardCards.Kind.REINFORCEMENT));
            }
            add(box, "lute.last.lost", news.lost());
        }
        final HBox buttons = new HBox(ConquestPage.button("rogue.ok", "btn-primary", o::hide));
        buttons.setAlignment(Pos.CENTER_RIGHT);
        box.getChildren().add(buttons);
        CardZoom.install(box);
        o.setOnBackgroundClick(o::hide);
        o.show(box);
    }

    private static void add(final VBox box, final String key, final List<PaperCard> cards) {
        if (cards.isEmpty()) {
            return;
        }
        final FlowPane flow = new FlowPane(10, 10);
        final double width = UiScale.px(cards.size() > 4 ? 104 : 136);
        for (final PaperCard c : cards) {
            flow.getChildren().add(card(c, width));
        }
        box.getChildren().add(LeaguePage.heading(key));
        if (cards.size() <= 10) {
            box.getChildren().add(flow);
            return;
        }
        final ScrollPane scroll = new ScrollPane(flow);
        scroll.setFitToWidth(true);
        scroll.setPrefHeight(UiScale.px(330));
        scroll.getStyleClass().add("rogue-map-scroll");
        box.getChildren().add(scroll);
    }

    /** Lo que has sacado de un cambio. */
    public static void traded(final Scene scene, final List<PaperCard> in, final Runnable then) {
        final Overlay o = on(scene);
        if (o == null) {
            then.run();
            return;
        }
        final VBox box = new VBox(12);
        box.getStyleClass().add("dialog");
        box.setPadding(new Insets(20, 24, 18, 24));
        box.setMaxSize(Region.USE_PREF_SIZE, Region.USE_PREF_SIZE);
        final HBox row = new HBox(12);
        in.forEach(c -> row.getChildren().add(card(c, UiScale.px(210))));
        final HBox buttons = new HBox(ConquestPage.button("rogue.ok", "btn-primary", () -> {
            o.hide();
            then.run();
        }));
        buttons.setAlignment(Pos.CENTER_RIGHT);
        box.getChildren().addAll(LeaguePage.heading("lute.trade.got"), row, buttons);
        o.setOnBackgroundClick(null);
        o.show(box);
    }

    /** Solo capturas. */
    public static void moreOptions(final Scene scene) {
        ((LuteSetupScreen) scene.getRoot()).openMoreForTest();
    }
}
