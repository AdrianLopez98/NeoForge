package forge.neo.ui;

import java.util.List;

import forge.neo.NeoText;
import forge.neo.fx.LeagueEmblems;
import forge.neo.league.League;
import forge.neo.league.LeagueMission;
import forge.neo.league.LeagueNews;
import forge.neo.league.LeagueRival;
import forge.neo.league.LeagueSeason;
import forge.neo.league.LeagueText;
import forge.neo.look.NeoLook;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.shape.Rectangle;

/**
 * Lo que comparten las pantallas de la Liga: la cabecera con el emblema y lo que
 * tienes, la barra de abajo, y como se escribe cada cosa (una mision, una noticia,
 * el nombre de una liga).
 */
abstract class LeaguePage extends RogueScreen {

    /** Una moneda, un sobre y una chispa: de linea fina, como el resto de los monederos. */
    private static final String COIN = "M6 0 A6 6 0 1 1 5.99 0 Z M6 3 A3 3 0 1 1 5.99 3 Z";
    private static final String PACK = "M2 1.5 L10 1.5 L10 12 L2 12 Z M2 3.6 L10 3.6 M2 9.9 L10 9.9";
    private static final String DUST = "M6 0 L7.5 4.5 L12 6 L7.5 7.5 L6 12 L4.5 7.5 L0 6 L4.5 4.5 Z";

    /** Lo que crecen las dos pantallas de sitio de sobra (ver {@link UiScale#roomy}). */
    static final double ROOM = UiScale.roomy();

    protected final BorderPane layout = new BorderPane();
    private final HBox purses = new HBox(10);

    protected LeaguePage(final int division, final String title, final String subtitle) {
        getStyleClass().add("lg-screen");
        final Label t = new Label(title);
        t.getStyleClass().add("cq-plane");
        final VBox titles = new VBox(1, t);
        titles.setAlignment(Pos.CENTER_LEFT);
        if (subtitle != null) {
            final Label s = new Label(subtitle);
            s.getStyleClass().add("cq-dim");
            s.setWrapText(true);
            titles.getChildren().add(s);
        }
        HBox.setHgrow(titles, Priority.ALWAYS);
        purses.setAlignment(Pos.CENTER_RIGHT);
        purses.setMinWidth(USE_PREF_SIZE);
        purses.setFillHeight(false);
        final HBox top = new HBox(16);
        if (division >= 0) {
            top.getChildren().add(emblem(division, 58));
        }
        top.getChildren().addAll(titles, purses);
        top.setAlignment(Pos.CENTER_LEFT);
        top.getStyleClass().add("rogue-status");
        top.setPadding(new Insets(10, 22, 10, 22));
        layout.setTop(top);
        setContent(layout);
    }

    protected final void money(final League l) {
        purses.getChildren().setAll(
                ConquestPage.purse(PACK, "lg-pack", l.packs(), "league.packs.tip"),
                ConquestPage.purse(COIN, "cq-emblem", l.credits(), "league.credits.tip"),
                ConquestPage.purse(DUST, "cq-shard", l.dust(), "league.dust.tip"));
    }

    /** {@code left} a la izquierda; Volver y la accion principal, a la derecha (principio 12). */
    protected final void footer(final Runnable back, final Button main, final Node... left) {
        final Region gap = new Region();
        HBox.setHgrow(gap, Priority.ALWAYS);
        final HBox bar = new HBox(10);
        bar.getChildren().addAll(left);
        bar.getChildren().add(gap);
        if (back != null) {
            bar.getChildren().add(ConquestPage.button("common.back", "btn-secondary", back));
        }
        if (main != null) {
            main.setMinWidth(USE_PREF_SIZE);
            bar.getChildren().add(main);
        }
        bar.setAlignment(Pos.CENTER_LEFT);
        bar.getStyleClass().add("rogue-bottom");
        bar.setPadding(new Insets(10, 20, 12, 20));
        layout.setBottom(bar);
    }

    protected static Button main(final String text, final Runnable action) {
        final Button b = new Button(text);
        b.getStyleClass().addAll("btn-primary", "btn-play");
        b.setId("league-go");
        b.setOnAction(e -> action.run());
        return b;
    }

    protected final void ask(final String title, final String text, final String yes, final Runnable then) {
        dialogs().setOnBackgroundClick(dialogs()::hide);
        dialogs().show(new ConfirmDialog(title, text, List.of(NeoText.get("common.cancel"), yes), 0, i -> {
            dialogs().hide();
            if (i != null && i == 1) {
                then.run();
            }
        }));
    }

    protected final void tell(final String title, final String text) {
        dialogs().setOnBackgroundClick(dialogs()::hide);
        dialogs().show(new ConfirmDialog(title, text, List.of(NeoText.get("rogue.ok")), 0, i -> dialogs().hide()));
    }

    // ------------------------------------------------------------------
    //  Piezas
    // ------------------------------------------------------------------

    static Node emblem(final int division, final double size) {
        final double px = UiScale.px(size);
        final StackPane box = new StackPane(ReliefImages.centred("league:" + division, px,
                p -> LeagueEmblems.of(division).bake(p, 0)));
        box.setMinSize(px, px);
        box.setPrefSize(px, px);
        box.setMaxSize(px, px);
        return box;
    }

    /** La cara de ese competidor; la tuya, la que tengas puesta. */
    static Node face(final League l, final int id, final double size) {
        final Image image = id == LeagueSeason.YOU ? NeoLook.currentAvatar().image()
                : NeoLook.builtInAvatar(l.rival(id).face()).image();
        return face(image, UiScale.px(size));
    }

    static Node face(final Image image, final double px) {
        final StackPane box = new StackPane();
        box.setMinSize(px, px);
        box.setPrefSize(px, px);
        box.setMaxSize(px, px);
        if (image != null) {
            final ImageView v = new ImageView(image);
            v.setFitWidth(px);
            v.setFitHeight(px);
            v.setPreserveRatio(true);
            v.setSmooth(true);
            final Rectangle clip = new Rectangle(px, px);
            clip.setArcWidth(px / 4);
            clip.setArcHeight(px / 4);
            box.setClip(clip);
            box.getChildren().add(v);
        }
        return box;
    }

    static double px(final double px) {
        return UiScale.px(px) * ROOM;
    }

    /** La letra de {@code box}, a juego con {@link #px}. */
    static <T extends Node> T roomy(final T box) {
        if (ROOM > 1) {
            box.setStyle("-fx-font-size: " + ROOM + "em;");
        }
        return box;
    }

    static Label heading(final String key) {
        final Label l = new Label(NeoText.get(key));
        l.getStyleClass().add("lg-heading");
        return l;
    }

    static VBox panel(final Node... what) {
        final VBox box = new VBox(10, what);
        box.getStyleClass().add("lg-panel");
        box.setPadding(new Insets(14, 16, 16, 16));
        return box;
    }

    static Label label(final String text, final String... styles) {
        return ConquestPage.label(text, styles);
    }

    // ------------------------------------------------------------------
    //  Como se dice
    // ------------------------------------------------------------------

    static String division(final int d) {
        return LeagueText.division(d);
    }

    static String style(final LeagueRival r) {
        return LeagueText.style(r);
    }

    static String mission(final LeagueMission m) {
        return LeagueText.mission(m);
    }

    static String prize(final LeagueMission m) {
        return LeagueText.prize(m);
    }

    static String payout(final League.Payout p) {
        return LeagueText.payout(p);
    }

    /** El color de la izquierda de una fila. */
    static String zone(final LeagueSeason.Zone z) {
        return "lg-" + z.name().toLowerCase(java.util.Locale.ROOT).replace('_', '-');
    }

    static String news(final League l, final LeagueNews n) {
        return LeagueText.news(l, n);
    }
}
