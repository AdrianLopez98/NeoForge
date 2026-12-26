package forge.neo.ui;

import forge.item.PaperCard;
import forge.neo.NeoText;
import forge.neo.conquest.ConquestSession;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.function.Consumer;
import javafx.css.PseudoClass;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Group;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.shape.SVGPath;

/**
 * Lo comun de las pantallas de Planar Conquest que no son el mapa: titulo arriba
 * con lo que llevas, el contenido, y Volver abajo a la derecha (principio 12). Y las
 * piezas que comparten: las monedas, los planos y los grupos de botones.
 */
public abstract class ConquestPage extends RogueScreen {

    /**
     * Quien corre las cosas en el hilo del modo ({@code NeoAppConquest}): ninguna
     * pantalla toca la conquista por su cuenta.
     */
    public interface Runner {
        <T> void run(Callable<T> job, Consumer<T> then);
    }

    static final String GEM = "M6 0 L11 4.2 L6 12 L1 4.2 Z M1 4.2 L11 4.2 M6 0 L4 4.2 L6 12 L8 4.2 Z";
    /** Una puerta entre planos: el arco y su chispa. */
    static final String EMBLEM = "M1 12 L1 5.5 A5 5 0 0 1 11 5.5 L11 12 M6 4 L7 6.8 L6 10 L5 6.8 Z";
    private static final PseudoClass ON = PseudoClass.getPseudoClass("on");

    protected final BorderPane layout = new BorderPane();
    private final HBox purses = new HBox(10);
    /** De donde sale el fondo: la region en la que estas. La pone el mapa. */
    private static PaperCard sceneArt;
    private static boolean sceneBack;

    protected ConquestPage(final String title, final String subtitle) {
        final Label t = new Label(title);
        t.getStyleClass().add("cq-plane");
        final VBox titles = new VBox(1, t);
        if (subtitle != null) {
            final Label s = new Label(subtitle);
            s.getStyleClass().add("cq-dim");
            s.setWrapText(true);
            titles.getChildren().add(s);
        }
        HBox.setHgrow(titles, Priority.ALWAYS);
        purses.setAlignment(Pos.CENTER_RIGHT);
        purses.setMinWidth(USE_PREF_SIZE);
        final HBox top = new HBox(16, titles, purses);
        top.setAlignment(Pos.CENTER_LEFT);
        top.getStyleClass().add("rogue-status");
        top.setPadding(new Insets(12, 22, 12, 22));
        layout.setTop(top);
        setContent(backdrop(layout));
    }

    static void scene(final PaperCard art, final boolean back) {
        sceneArt = art;
        sceneBack = back;
    }

    /**
     * El sitio en el que estas, muy apagado, detras de todo: sin el, una pantalla con
     * pocas cartas era un hueco negro. Desenfocado porque la ilustracion de una carta
     * no da para un monitor entero, y en cache: se dibuja una vez y no se mueve.
     */
    static Region backdrop(final Region content) {
        if (sceneArt == null) {
            return content;
        }
        final ArtPane art = new ArtPane(sceneArt, sceneBack, 0);
        final javafx.scene.effect.GaussianBlur soft = new javafx.scene.effect.GaussianBlur(9);
        soft.setInput(new javafx.scene.effect.ColorAdjust(0, -0.45, 0, 0));
        art.setEffect(soft);
        art.setCache(true);
        // El desenfoque se sale de su nodo: recortado, que no asome por los bordes.
        final StackPane window = new StackPane(art);
        final javafx.scene.shape.Rectangle clip = new javafx.scene.shape.Rectangle();
        clip.widthProperty().bind(window.widthProperty());
        clip.heightProperty().bind(window.heightProperty());
        window.setClip(clip);
        window.setMouseTransparent(true);
        StackPane.setMargin(art, new Insets(-60));
        final Region veil = new Region();
        veil.getStyleClass().add("cq-veil");
        veil.setMouseTransparent(true);
        return new StackPane(window, veil, content);
    }

    protected final void money(final int shards, final int emblems) {
        purses.getChildren().setAll(purse(EMBLEM, "cq-emblem", emblems, "conquest.emblems.tip"),
                purse(GEM, "cq-shard", shards, "conquest.shards.tip"));
    }

    /** La barra de abajo: {@code left} a la izquierda; Volver y la accion principal, a la derecha. */
    protected final void footer(final Runnable back, final Button main, final Node... left) {
        final Region gap = new Region();
        HBox.setHgrow(gap, Priority.ALWAYS);
        final Button b = button("common.back", "btn-secondary", back);
        final HBox bar = new HBox(10);
        bar.getChildren().addAll(left);
        bar.getChildren().addAll(gap, b);
        if (main != null) {
            main.setMinWidth(USE_PREF_SIZE);
            bar.getChildren().add(main);
        }
        bar.setAlignment(Pos.CENTER_LEFT);
        bar.getStyleClass().add("rogue-bottom");
        bar.setPadding(new Insets(10, 20, 12, 20));
        layout.setBottom(bar);
    }

    /** Baja (o sube) lo justo para que {@code what} se vea entero. */
    static void reveal(final ScrollPane scroll, final Node what) {
        scroll.applyCss();
        scroll.layout();
        final double all = scroll.getContent().getLayoutBounds().getHeight();
        final double seen = scroll.getViewportBounds().getHeight();
        if (all <= seen) {
            return;
        }
        final javafx.geometry.Bounds b = scroll.getContent().sceneToLocal(what.localToScene(what.getBoundsInLocal()));
        final double top = scroll.getVvalue() * (all - seen);
        final double to = b.getMinY() < top ? b.getMinY() - 14 : b.getMaxY() > top + seen ? b.getMaxY() + 14 - seen : top;
        scroll.setVvalue(Math.max(0, Math.min(1, to / (all - seen))));
    }

    static Button button(final String key, final String style, final Runnable action) {
        final Button b = new Button(NeoText.get(key));
        b.getStyleClass().add(style);
        b.setMinWidth(USE_PREF_SIZE);
        b.setOnAction(e -> action.run());
        return b;
    }

    static Label label(final String text, final String... styles) {
        final Label l = new Label(text);
        l.getStyleClass().addAll(styles);
        l.setWrapText(true);
        return l;
    }

    static Node purse(final String icon, final String style, final int amount, final String tip) {
        final Label l = new Label(String.format("%,d", amount));
        l.getStyleClass().addAll("cq-purse", style + "-text");
        final HBox box = new HBox(7, new Group(icon(icon, style, 1.35)), l);
        box.setAlignment(Pos.CENTER);
        box.getStyleClass().add("cq-purse-box");
        javafx.scene.control.Tooltip.install(box, new javafx.scene.control.Tooltip(NeoText.get(tip)));
        return box;
    }

    static SVGPath icon(final String path, final String style, final double scale) {
        final SVGPath p = new SVGPath();
        p.setContent(path);
        p.getStyleClass().addAll("cq-icon", style);
        p.setScaleX(scale * UiScale.growth());
        p.setScaleY(scale * UiScale.growth());
        return p;
    }

    /**
     * Un plano: su ilustracion, su nombre y cuanto llevas. {@code locked} se ve
     * apagado y dice lo que cuesta.
     */
    static StackPane plane(final ConquestSession.Plane p, final boolean startList, final int cost, final Runnable onClick) {
        final ArtPane art = new ArtPane(p.art(), p.artBack(), 12);
        final Region shade = new Region();
        shade.getStyleClass().add("cq-plane-shade");
        final Label name = label(p.name(), "cq-land-name");
        final Label line = label(startList ? NeoText.get("conquest.events", p.events())
                : p.unlocked() ? NeoText.get("conquest.progress", p.conquered(), p.events())
                : NeoText.get("conquest.locked", cost), p.unlocked() || startList ? "cq-land-count" : "cq-emblem-text");
        final VBox text = new VBox(0, name, line);
        text.setMaxHeight(USE_PREF_SIZE);
        text.setPadding(new Insets(0, 14, 10, 14));
        StackPane.setAlignment(text, Pos.BOTTOM_LEFT);
        final Region frame = new Region();
        frame.getStyleClass().add("cq-frame");
        final StackPane box = new StackPane(art, shade, text, frame);
        box.getStyleClass().add("cq-planet");
        if (!startList && !p.unlocked()) {
            box.getStyleClass().add("locked");
        }
        if (!startList && p.conquered() == p.events()) {
            box.getStyleClass().add("won");
        }
        final double w = UiScale.px(290);
        box.setMinSize(w, w * 0.56);
        box.setPrefSize(w, w * 0.56);
        box.setMaxSize(w, w * 0.56);
        box.setOnMouseClicked(e -> {
            if (e.getButton() == javafx.scene.input.MouseButton.PRIMARY) {
                onClick.run();
            }
        });
        return box;
    }

    static void mark(final Node node, final boolean on) {
        node.pseudoClassStateChanged(ON, on);
    }

    /** Botones de los que solo hay uno puesto. Devuelve la fila; {@code pick} recibe cual. */
    static HBox choice(final List<String> labels, final int selected, final java.util.function.IntConsumer pick) {
        final HBox row = new HBox(6);
        row.setAlignment(Pos.CENTER_LEFT);
        for (int i = 0; i < labels.size(); i++) {
            final int index = i;
            final Button b = new Button(labels.get(i));
            b.getStyleClass().add("cq-choice");
            b.setMinWidth(USE_PREF_SIZE);
            mark(b, i == selected);
            b.setOnAction(e -> {
                for (int j = 0; j < row.getChildren().size(); j++) {
                    mark(row.getChildren().get(j), j == index);
                }
                pick.accept(index);
            });
            row.getChildren().add(b);
        }
        return row;
    }

    /** Pregunta antes de lo que no se deshace (principio 6). */
    protected final void ask(final String title, final String text, final String yes, final Runnable then) {
        dialogs().show(new ConfirmDialog(title, text, List.of(NeoText.get("common.cancel"), yes), 0, i -> {
            dialogs().hide();
            if (i != null && i == 1) {
                then.run();
            }
        }));
    }

    protected final void tell(final String title, final String text) {
        dialogs().show(new ConfirmDialog(title, text, List.of(NeoText.get("rogue.ok")), 0, i -> dialogs().hide()));
    }
}
