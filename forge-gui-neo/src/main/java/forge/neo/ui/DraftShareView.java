package forge.neo.ui;

import java.io.File;
import java.util.List;

import forge.game.card.CardView;
import forge.neo.NeoText;
import forge.neo.Snapshots;
import forge.neo.card.CardNode;
import forge.neo.draft.DraftRun;
import forge.neo.draft.DraftShare;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Group;
import javafx.scene.SnapshotParameters;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.input.Clipboard;
import javafx.scene.input.ClipboardContent;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Pane;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.scene.paint.CycleMethod;
import javafx.scene.paint.LinearGradient;
import javafx.scene.paint.Stop;
import javafx.scene.shape.Rectangle;
import javafx.scene.transform.Scale;
import javafx.stage.FileChooser;

/**
 * La imagen de {@link DraftShare} en el escritorio: se ve antes de compartirla, y se
 * copia o se guarda. Lo que se copia es lo que se ve: si una carta aun no ha bajado, sale
 * dibujada, sin esperar a nadie.
 */
public final class DraftShareView extends VBox {

    private static final Color TEXT = Color.web("#E6EBF2");
    private static final Color SOFT = Color.web("#8D9AAB");
    private static final Color GOOD = Color.web("#4FB477");

    private final Pane picture;

    public DraftShareView(final DraftRun run, final double roomWidth, final double roomHeight, final Runnable close) {
        final DraftShare share = DraftShare.of(run, forge.neo.look.NeoLook.playerName());
        picture = paint(share);

        // Se pinta a su tamanyo y se ensenya encogida: el Group hace que cuente lo encogido.
        final double fit = Math.min(1, Math.min(roomWidth / DraftShare.WIDTH, roomHeight / DraftShare.HEIGHT));
        final Pane shown = new Pane(picture);
        shown.getTransforms().add(new Scale(fit, fit));
        final Rectangle edge = new Rectangle(DraftShare.WIDTH, DraftShare.HEIGHT);
        picture.setClip(edge);
        final Group small = new Group(shown);

        final Button copy = new Button(NeoText.get("draft.share.copy"));
        copy.setId("draft-share-copy");
        copy.getStyleClass().add("btn-primary");
        copy.setOnAction(e -> {
            final ClipboardContent content = new ClipboardContent();
            content.putImage(snapshot());
            copy.setText(NeoText.get(Clipboard.getSystemClipboard().setContent(content)
                    ? "ascent.seed.copied" : "draft.share.failed"));
        });
        final Button save = new Button(NeoText.get("draft.share.save"));
        save.getStyleClass().add("btn-secondary");
        save.setOnAction(e -> save(share.fileName()));
        final Button back = new Button(NeoText.get("common.close"));
        back.getStyleClass().add("btn-secondary");
        back.setOnAction(e -> close.run());
        for (final Button b : List.of(copy, save, back)) {
            b.setMinWidth(Region.USE_PREF_SIZE);
        }
        final HBox buttons = new HBox(12, back, save, copy);
        buttons.setAlignment(Pos.CENTER_RIGHT);

        setSpacing(14);
        setPadding(new Insets(18));
        setMaxSize(Region.USE_PREF_SIZE, Region.USE_PREF_SIZE);
        getStyleClass().add("dialog");
        getChildren().addAll(small, buttons);
        outTest();
    }

    /** La imagen, a su tamanyo de verdad. */
    Image snapshot() {
        final SnapshotParameters p = new SnapshotParameters();
        p.setFill(Color.web("#12161C"));
        return picture.snapshot(p, null);
    }

    private void save(final String name) {
        try {
            final FileChooser chooser = new FileChooser();
            chooser.setTitle(NeoText.get("draft.share.save"));
            chooser.setInitialFileName(name);
            chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("PNG", "*.png"));
            final File dest = chooser.showSaveDialog(getScene() == null ? null : getScene().getWindow());
            if (dest != null) {
                Snapshots.writePng(snapshot(), dest);
                Toast.show(NeoText.get("replays.shared", dest.getName()));
            }
        } catch (final java.io.IOException | RuntimeException e) {
            System.err.println("[neo] no se ha podido guardar la imagen del draft: " + e);
            Toast.show(NeoText.get("draft.share.failed"));
        }
    }

    // ------------------------------------------------------------------

    static Pane paint(final DraftShare share) {
        final Pane pane = new Pane();
        pane.setMinSize(DraftShare.WIDTH, DraftShare.HEIGHT);
        pane.setPrefSize(DraftShare.WIDTH, DraftShare.HEIGHT);
        pane.setMaxSize(DraftShare.WIDTH, DraftShare.HEIGHT);
        // Es una foto: ni pasar el raton por encima ni ampliar cartas.
        pane.setMouseTransparent(true);
        final Rectangle mat = new Rectangle(DraftShare.WIDTH, DraftShare.HEIGHT,
                new LinearGradient(0, 0, 0, 1, true, CycleMethod.NO_CYCLE,
                        new Stop(0, Color.web("#1E2733")), new Stop(1, Color.web("#10141A"))));
        pane.getChildren().add(mat);

        final double wide = DraftShare.WIDTH - 2.0 * DraftShare.MARGIN;
        final Label record = text(share.record, 86, GOOD, true);
        final HBox right = new HBox(record);
        right.setAlignment(Pos.CENTER_RIGHT);
        right.setMinWidth(Region.USE_PREF_SIZE);
        final Label title = text(share.title, 50, TEXT, true);
        final Label sub = text(share.subtitle, 25, SOFT, false);
        final VBox names = new VBox(2, title, sub);
        names.setAlignment(Pos.CENTER_LEFT);
        HBox.setHgrow(names, javafx.scene.layout.Priority.ALWAYS);
        names.setMaxWidth(Double.MAX_VALUE);
        final HBox head = new HBox(30, names, right);
        head.setAlignment(Pos.CENTER_LEFT);
        place(pane, head, DraftShare.MARGIN, 22, wide, DraftShare.TOP - 40);

        for (final DraftShare.Slot s : share.slots) {
            final CardNode node = new CardNode(s.width);
            node.setCard(CardView.getCardForUi(s.card));
            node.setRotationEnabled(false);
            node.setLayoutX(s.x);
            node.setLayoutY(s.y);
            pane.getChildren().add(node);
        }

        final HBox foot = new HBox(10);
        foot.setAlignment(Pos.CENTER_LEFT);
        for (final DraftShare.Basics b : share.basics) {
            final Label n = text(String.valueOf(b.count), 30, TEXT, true);
            final HBox one = new HBox(6, n, ManaIcons.view(b.symbol, 32));
            one.setAlignment(Pos.CENTER_LEFT);
            one.setPadding(new Insets(0, 14, 0, 0));
            foot.getChildren().add(one);
        }
        final Region gap = new Region();
        HBox.setHgrow(gap, javafx.scene.layout.Priority.ALWAYS);
        foot.getChildren().add(gap);
        if (share.code != null) {
            final Label code = text(share.code, 22, SOFT, false);
            code.setMinWidth(Region.USE_PREF_SIZE);
            HBox.setMargin(code, new Insets(0, 26, 0, 0));
            foot.getChildren().add(code);
        }
        final Image logo = forge.neo.NeoLogo.large();
        if (logo != null) {
            final ImageView v = new ImageView(logo);
            v.setFitWidth(46);
            v.setFitHeight(46);
            v.setSmooth(true);
            foot.getChildren().add(v);
        }
        final Label brand = text("Neo Forge", 28, TEXT, true);
        brand.setMinWidth(Region.USE_PREF_SIZE);
        foot.getChildren().add(brand);
        place(pane, foot, DraftShare.MARGIN, DraftShare.BOTTOM + 14, wide, 60);
        return pane;
    }

    private static void place(final Pane pane, final Region box, final double x, final double y,
                              final double width, final double height) {
        box.setMinSize(width, height);
        box.setPrefSize(width, height);
        box.setMaxSize(width, height);
        box.setLayoutX(x);
        box.setLayoutY(y);
        pane.getChildren().add(box);
    }

    /** Con su tamanyo puesto a mano: la imagen mide lo mismo con cualquier escala de la interfaz. */
    private static Label text(final String s, final int px, final Color color, final boolean bold) {
        final Label l = new Label(s);
        l.setStyle("-fx-font-size: " + px + "px;" + (bold ? "-fx-font-weight: bold;" : "")
                + "-fx-text-fill: #" + color.toString().substring(2, 8) + ";");
        return l;
    }

    /** Para comprobar el fichero: {@code -Dneo.draft.shareOut=f.png} lo guarda a los tres segundos. */
    private void outTest() {
        final String out = System.getProperty("neo.draft.shareOut");
        if (out != null) {
            final javafx.animation.PauseTransition wait =
                    new javafx.animation.PauseTransition(javafx.util.Duration.seconds(3));
            wait.setOnFinished(e -> {
                try {
                    Snapshots.writePng(snapshot(), new File(out));
                } catch (final java.io.IOException x) {
                    System.err.println("[neo] " + x);
                }
            });
            wait.play();
        }
    }

    /** Abre la vista encima de una pantalla. */
    static void open(final Overlay overlay, final DraftRun run, final javafx.scene.Scene scene) {
        final double w = scene == null ? 1600 : scene.getWidth();
        final double h = scene == null ? 900 : scene.getHeight();
        overlay.setOnBackgroundClick(overlay::hide);
        overlay.show(new StackPane(new DraftShareView(run, w - 160, h - 220, overlay::hide)) {
            {
                setMaxSize(Region.USE_PREF_SIZE, Region.USE_PREF_SIZE);
            }
        });
    }
}
