package forge.neo.card;

import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.util.List;
import java.util.function.Consumer;

import javax.imageio.ImageIO;

import forge.card.CardRules;
import forge.card.ColorSet;
import forge.card.MagicColor;
import forge.neo.NeoText;
import forge.neo.custom.CardForm;
import forge.neo.custom.CardFrame;
import forge.neo.custom.CardPicture;
import forge.neo.custom.CustomCard;
import forge.neo.custom.CustomCards;
import forge.neo.ui.ManaIcons;
import javafx.application.Platform;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.geometry.Rectangle2D;
import javafx.scene.Node;
import javafx.scene.SnapshotParameters;
import javafx.scene.control.Label;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.image.PixelReader;
import javafx.scene.image.WritableImage;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Pane;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.paint.Color;
import javafx.scene.paint.CycleMethod;
import javafx.scene.paint.LinearGradient;
import javafx.scene.paint.Paint;
import javafx.scene.paint.Stop;
import javafx.scene.shape.Rectangle;
import javafx.scene.shape.SVGPath;
import javafx.scene.text.Font;
import javafx.scene.text.FontWeight;
import javafx.scene.text.TextFlow;

/**
 * <b>La cara de una carta creada por el jugador</b>, dibujada.
 *
 * <p>Se pinta una vez, al guardarla, y se deja como imagen al lado de su fichero
 * ({@link CustomCards#faceFile}). A partir de ahi es una carta como las demas: la mano,
 * la mesa, el zoom, el editor y "solo el arte" la tratan igual, sin saber que es nuestra.
 * El recuadro del dibujo esta donde el de una carta normal ({@code CardNode.artBox}).
 *
 * <p>El marco es nuestro, no el de Wizards, y abajo pone que es una carta creada: que
 * nadie la confunda con una de verdad en una captura.
 *
 * <p>Todo en el hilo de interfaz (es una foto de nodos).
 */
public final class CustomFace {

    /** El tamanyo de una carta de Scryfall en calidad alta. */
    static final int W = 672;
    static final int H = 936;

    /** Donde va el dibujo. */
    private static final Rectangle2D ART = new Rectangle2D(46, 102, 580, 416);

    private static final Color INK = Color.web("#14171c");
    private static final Color[] WUBRG = {Color.web("#d9cfa9"), Color.web("#3f7fb8"), Color.web("#514a55"),
            Color.web("#bb5139"), Color.web("#4c8a56")};
    private static final Color GOLD = Color.web("#c3a24d");
    private static final Color GREY = Color.web("#8f979f");

    private CustomFace() {
    }

    /** Dibuja la carta y la guarda. Devuelve el fichero, o null si no se ha podido escribir. */
    public static File save(final CustomCards.Entry e) {
        final File out = CustomCards.faceFile(e);
        try {
            final BufferedImage img = toAwt(render(e.card, picture(e), frame(e)));
            final File tmp = new File(out.getPath() + ".tmp");
            if (!ImageIO.write(img, "png", tmp)) {
                return null;
            }
            java.nio.file.Files.move(tmp.toPath(), out.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            return out;
        } catch (final IOException | RuntimeException x) {
            System.err.println("[neo] no se pudo dibujar la carta " + e.name() + ": " + x);
            return null;
        }
    }

    /** La de una carta que aun no la tiene (te la ha pasado un amigo): se dibuja y se avisa. */
    static void later(final CustomCards.Entry e, final Consumer<File> done) {
        Platform.runLater(() -> done.accept(save(e)));
    }

    /** La foto que puso el jugador, o null. */
    public static Image picture(final CustomCards.Entry e) {
        return read(CustomCards.pictureFile(e));
    }

    /** El marco que ha cargado el jugador, o null. */
    public static Image frame(final CustomCards.Entry e) {
        return read(CustomCards.frameFile(e));
    }

    /** Un marco elegido, al tamanyo de la carta: uno a 4K por carta llenaria la memoria. */
    public static Image frame(final Image chosen) {
        final ImageView v = new ImageView(chosen);
        v.setFitWidth(W);
        v.setFitHeight(H);
        v.setSmooth(true);
        final SnapshotParameters p = new SnapshotParameters();
        p.setFill(Color.TRANSPARENT);
        return v.snapshot(p, new WritableImage(W, H));
    }

    /** Para buscarle el hueco ({@link CardFrame#useOwn}). */
    public static CardFrame.Pixels pixels(final Image frame) {
        final PixelReader r = frame.getPixelReader();
        return r::getArgb;
    }

    private static Image read(final File f) {
        if (!f.isFile()) {
            return null;
        }
        final Image img = new Image(f.toURI().toString(), false);
        return img.isError() ? null : img;
    }

    /** Guarda la foto elegida al lado de la carta (o la quita, si es null). */
    public static void savePicture(final CustomCards.Entry e, final Image picture) {
        write(e, picture, CustomCards.pictureFile(e));
    }

    public static void saveFrame(final CustomCards.Entry e, final Image frame) {
        write(e, frame, CustomCards.frameFile(e));
    }

    private static void write(final CustomCards.Entry e, final Image picture, final File f) {
        if (picture == null) {
            f.delete();
            return;
        }
        final int w = (int) picture.getWidth();
        final int h = (int) picture.getHeight();
        final int[] px = new int[w * h];
        picture.getPixelReader().getPixels(0, 0, w, h, javafx.scene.image.PixelFormat.getIntArgbInstance(), px, 0, w);
        final BufferedImage out = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        out.setRGB(0, 0, w, h, px, 0, w);
        try {
            ImageIO.write(out, "png", f);
        } catch (final IOException x) {
            System.err.println("[neo] no se pudo guardar la foto de " + e.name() + ": " + x);
        }
    }

    /** La carta entera, a su tamanyo. */
    public static WritableImage render(final CustomCard any, final Image picture, final Image frame) {
        final CustomCard card = CardFrame.drawable(any, frame != null);
        final Node face = card.wholePicture && picture != null ? whole(card, picture)
                : CardFrame.isStandard(card) ? framed(card, picture) : drawn(card, picture, frame);
        final SnapshotParameters p = new SnapshotParameters();
        p.setFill(Color.TRANSPARENT);
        p.setViewport(new Rectangle2D(0, 0, W, H));
        return face.snapshot(p, new WritableImage(W, H));
    }

    /** Donde se ve la foto en la carta, en tanto por uno de la carta. */
    public static Rectangle2D pictureArea(final CustomCard card) {
        if (card.wholePicture) {
            return new Rectangle2D(0, 0, 1, 1);
        }
        final double[] h = CardFrame.hole(card);
        return new Rectangle2D(h[0] / W, h[1] / H, h[2] / W, h[3] / H);
    }

    // ------------------------------------------------------------- los demas marcos

    /** Con uno de los otros marcos: lo dibuja {@link CardFrame}, igual que en Android; aqui solo el pincel. */
    private static Node drawn(final CustomCard card, final Image picture, final Image frame) {
        final javafx.scene.canvas.Canvas canvas = new javafx.scene.canvas.Canvas(W, H);
        final javafx.scene.canvas.GraphicsContext g = canvas.getGraphicsContext2D();
        g.setImageSmoothing(true);
        CardFrame.paint(card, new CardFrame.Brush() {
            private final javafx.scene.text.Text ruler = new javafx.scene.text.Text();

            private Font font(final double size, final boolean bold) {
                return Font.font("System", bold ? FontWeight.BOLD : FontWeight.NORMAL, size);
            }

            private Color colour(final int argb) {
                return Color.rgb(argb >> 16 & 255, argb >> 8 & 255, argb & 255, (argb >>> 24) / 255.0);
            }

            @Override
            public void clip(final double x, final double y, final double w, final double h, final double radius) {
                canvas.setClip(round(x, y, w, h, radius));
            }

            @Override
            public void fill(final double x, final double y, final double w, final double h, final double radius,
                             final int from, final int to, final boolean sideways) {
                g.setFill(from == to ? colour(from) : new LinearGradient(0, 0, sideways ? 1 : 0, sideways ? 0 : 1, true,
                        CycleMethod.NO_CYCLE, new Stop(0, colour(from)), new Stop(1, colour(to))));
                if (radius == 0) {
                    g.fillRect(x, y, w, h);
                } else {
                    g.fillRoundRect(x, y, w, h, radius * 2, radius * 2);
                }
            }

            @Override
            public void outline(final double x, final double y, final double w, final double h, final double radius,
                                final double thick, final int argb) {
                g.setStroke(colour(argb));
                g.setLineWidth(thick);
                g.strokeRoundRect(x, y, w, h, radius * 2, radius * 2);
            }

            @Override
            public double width(final String text, final double size, final boolean bold) {
                ruler.setFont(font(size, bold));
                ruler.setText(text);
                return ruler.getLayoutBounds().getWidth();
            }

            @Override
            public void text(final String text, final double x, final double baseline, final double size,
                             final boolean bold, final int argb) {
                g.setFont(font(size, bold));
                g.setFill(colour(argb));
                g.fillText(text, x, baseline);
            }

            @Override
            public void symbol(final ManaSymbols.Cell cell, final double x, final double y, final double size) {
                final Image img = ManaIcons.icon(cell);
                if (img != null) {
                    g.drawImage(img, x, y, size, size);
                }
            }

            @Override
            public void icon(final String svg, final double cx, final double cy, final double size, final int argb) {
                g.save();
                g.translate(cx - size / 2, cy - size / 2);
                g.scale(size / TypeIcons.BOX, size / TypeIcons.BOX);
                g.beginPath();
                g.appendSVGPath(svg);
                g.setFill(colour(argb));
                g.fill();
                g.restore();
            }

            @Override
            public double[] picture() {
                return picture == null ? null : new double[] {picture.getWidth(), picture.getHeight()};
            }

            @Override
            public void picture(final double[] from, final double[] to) {
                g.drawImage(picture, from[0], from[1], from[2], from[3], to[0], to[1], to[2], to[3]);
            }

            @Override
            public void frame() {
                g.drawImage(frame, 0, 0, W, H);
            }

            @Override
            public CardFrame.Pixels pixels() {
                return frame == null ? null : CustomFace.pixels(frame);
            }
        });
        return new Pane(canvas);
    }

    /** Su imagen ya es la carta entera, con su marco y su texto. */
    private static Node whole(final CustomCard card, final Image picture) {
        final Pane root = sheet();
        root.getChildren().add(cover(card, picture, W, H));
        root.setClip(round(0, 0, W, H, 34));
        return root;
    }

    private static Pane sheet() {
        final Pane p = new Pane();
        p.setMinSize(W, H);
        p.setPrefSize(W, H);
        p.setMaxSize(W, H);
        return p;
    }

    private static Node framed(final CustomCard card, final Image picture) {
        final CardRules rules = CardForm.rules(card);
        final ColorSet colours = rules == null ? ColorSet.C : rules.getColor();
        final boolean land = rules != null && rules.getType().isLand();

        final Pane root = sheet();
        // Sin escena, una etiqueta no tiene letra ni un panel fondo: salian en blanco.
        new javafx.scene.Scene(new javafx.scene.Group(root));
        final Rectangle border = round(0, 0, W, H, 34);
        border.setFill(Color.web("#0b0c0e"));
        final Rectangle frame = round(24, 24, W - 48, H - 62, 18);
        frame.setFill(paint(colours, land));
        root.getChildren().addAll(border, frame);

        // El nombre y el coste.
        final HBox top = bar(40, 40, W - 80, 54);
        final HBox cost = new HBox(3);
        cost.setAlignment(Pos.CENTER_RIGHT);
        cost.setMinWidth(Region.USE_PREF_SIZE);
        for (final String s : CardForm.costSymbols(card)) {
            final ImageView v = ManaIcons.view(s, 34);
            cost.getChildren().add(v != null ? v : line(s, 26));
        }
        final Label name = line(card.cardName(), 31);
        fit(name, W - 80 - 34 - cost.getChildren().size() * 37, 31);
        final Region gap = new Region();
        HBox.setHgrow(gap, javafx.scene.layout.Priority.ALWAYS);
        top.getChildren().addAll(name, gap, cost);

        // El dibujo.
        final double ax = ART.getMinX();
        final double ay = ART.getMinY();
        final double aw = ART.getWidth();
        final double ah = ART.getHeight();
        final StackPane art = new StackPane(picture == null ? noPicture(rules, colours, aw, ah)
                : cover(card, picture, aw, ah));
        art.setLayoutX(ax);
        art.setLayoutY(ay);
        art.setMinSize(aw, ah);
        art.setMaxSize(aw, ah);
        art.setPrefSize(aw, ah);
        final Rectangle edge = new Rectangle(ax, ay, aw, ah);
        edge.setFill(null);
        edge.setStroke(Color.web("#0b0c0e"));
        edge.setStrokeWidth(4);

        // El tipo.
        final HBox type = bar(40, 526, W - 80, 48);
        final Label types = line(CardForm.typeLine(card), 25);
        fit(types, W - 80 - 34, 25);
        type.getChildren().add(types);

        // El texto, con la letra tan grande como quepa.
        final boolean creature = rules != null && rules.getType().isCreature();
        final Rectangle box = new Rectangle(46, 582, aw, 280);
        box.setFill(Color.web("#f1eddf"));
        box.setStroke(Color.web("#0b0c0e"));
        box.setStrokeWidth(2);
        final Region text = text(card.rulesText(), aw - 40, creature ? 222 : 252);
        text.setLayoutX(66);
        text.setLayoutY(596);

        root.getChildren().addAll(top, art, edge, type, box, text);

        StackPane plate = null;
        if (creature) {
            final Label pt = line(CardForm.pt(card), 36);
            plate = new StackPane(pt);
            plate.setMinSize(118, 56);
            plate.setPrefHeight(56);
            plate.setPadding(new Insets(0, 16, 0, 16));
            plate.setStyle("-fx-background-color: #0b0c0e, #e7e1cd; -fx-background-insets: 0, 4; -fx-background-radius: 14, 10;");
            root.getChildren().add(plate);
            plate.setLayoutY(832);
        }
        final Label mark = new Label(NeoText.get("custom.mark"));
        mark.setFont(Font.font("System", 17));
        mark.setTextFill(Color.web("#c9ced6"));
        mark.setLayoutX(46);
        mark.setLayoutY(901);
        root.getChildren().add(mark);
        root.applyCss();
        root.layout();
        // El plato de la fuerza se ajusta a lo que mide su texto, que no se sabe hasta aqui.
        if (plate != null) {
            final double pw = Math.max(118, plate.prefWidth(-1));
            plate.setPrefWidth(pw);
            plate.setLayoutX(W - 36 - pw);
            root.layout();
        }
        return root;
    }

    private static HBox bar(final double x, final double y, final double w, final double h) {
        final HBox b = new HBox(8);
        b.setAlignment(Pos.CENTER_LEFT);
        b.setPadding(new Insets(0, 12, 0, 18));
        b.setLayoutX(x);
        b.setLayoutY(y);
        b.setMinSize(w, h);
        b.setPrefSize(w, h);
        b.setMaxSize(w, h);
        b.setStyle("-fx-background-color: #0b0c0e, #e7e1cd; -fx-background-insets: 0, 3; -fx-background-radius: 12, 9;");
        return b;
    }

    private static Label line(final String s, final double size) {
        final Label l = new Label(s == null ? "" : s);
        l.setFont(Font.font("System", FontWeight.BOLD, size));
        l.setTextFill(INK);
        l.setMinWidth(0);
        return l;
    }

    /** Encoge la letra hasta que quepa en una linea. */
    private static void fit(final Label l, final double room, final double from) {
        for (double s = from; s >= 13; s -= 1) {
            final javafx.scene.text.Text t = new javafx.scene.text.Text(l.getText());
            final Font f = Font.font("System", FontWeight.BOLD, s);
            t.setFont(f);
            l.setFont(f);
            if (t.getLayoutBounds().getWidth() <= room) {
                return;
            }
        }
    }

    private static Region text(final List<String> paragraphs, final double w, final double h) {
        Region out = null;
        for (double size = 28; size >= 12; size -= 1) {
            final javafx.scene.layout.VBox box = new javafx.scene.layout.VBox(size * 0.45);
            box.setPrefWidth(w);
            box.setMaxWidth(w);
            double tall = 0;
            for (final String p : paragraphs) {
                final TextFlow flow = new TextFlow();
                flow.setPrefWidth(w);
                flow.setMaxWidth(w);
                ManaIcons.fill(flow, p, Font.font("System", size), INK);
                tall += flow.prefHeight(w) + size * 0.45;
                box.getChildren().add(flow);
            }
            out = box;
            if (tall <= h) {
                break;
            }
        }
        return out;
    }

    /** Sin foto: el color de la carta y el dibujo de su tipo, en grande. */
    private static Node noPicture(final CardRules rules, final ColorSet colours, final double w, final double h) {
        final Rectangle back = new Rectangle(w, h);
        back.setFill(new LinearGradient(0, 0, 1, 1, true, CycleMethod.NO_CYCLE,
                new Stop(0, Color.web("#2a313b")), new Stop(1, Color.web("#12161c"))));
        final StackPane out = new StackPane(back);
        final String path = rules == null ? null : TypeIcons.pathFor(rules.getType());
        if (path != null) {
            final SVGPath icon = new SVGPath();
            icon.setContent(path);
            final Color tint = Color.web(String.format("#%06X",
                    TypeIcons.colourOf(colours.getColor(), true) & 0xFFFFFF));
            icon.setFill(tint);
            // Un poco de su color detras, que si no parece que falte algo.
            back.setFill(new javafx.scene.paint.RadialGradient(0, 0, 0.5, 0.5, 0.75, true, CycleMethod.NO_CYCLE,
                    new Stop(0, Color.web("#1b212a").interpolate(tint, 0.34)), new Stop(1, Color.web("#12161c"))));
            icon.setOpacity(0.85);
            // El trazado mide 512: se encoge sin que su hueco de antes cuente.
            final double k = h * 0.52 / 512;
            icon.setScaleX(k);
            icon.setScaleY(k);
            out.getChildren().add(new javafx.scene.Group(icon));
        }
        return out;
    }

    /** La foto, llenando el hueco y recortando lo que sobre. */
    private static ImageView cover(final CustomCard card, final Image img, final double w, final double h) {
        final double[] r = CardPicture.region(card, img.getWidth(), img.getHeight());
        final ImageView v = new ImageView(img);
        v.setViewport(new Rectangle2D(r[0], r[1], r[2], r[3]));
        v.setFitWidth(w);
        v.setFitHeight(h);
        v.setSmooth(true);
        return v;
    }

    private static Rectangle round(final double x, final double y, final double w, final double h, final double r) {
        final Rectangle out = new Rectangle(x, y, w, h);
        out.setArcWidth(r * 2);
        out.setArcHeight(r * 2);
        return out;
    }

    /** Un color, su color; dos, de uno a otro; mas, dorado; ninguno, gris. */
    private static Paint paint(final ColorSet c, final boolean land) {
        Color a = null;
        Color b = null;
        int n = 0;
        for (int i = 0; i < 5; i++) {
            if (c.hasAnyColor(MagicColor.WUBRG[i])) {
                n++;
                b = WUBRG[i];
                a = a == null ? b : a;
            }
        }
        if (n == 0) {
            a = land ? Color.web("#8a7a63") : GREY;
            b = a.darker();
        } else if (n == 1) {
            b = a.interpolate(Color.BLACK, 0.22);
        } else if (n > 2) {
            a = GOLD;
            b = GOLD.interpolate(Color.BLACK, 0.25);
        }
        return new LinearGradient(0, 0, 1, n == 2 ? 0 : 1, true, CycleMethod.NO_CYCLE, new Stop(n == 2 ? 0.25 : 0, a),
                new Stop(n == 2 ? 0.75 : 1, b));
    }

    private static BufferedImage toAwt(final WritableImage img) {
        final PixelReader r = img.getPixelReader();
        final int[] px = new int[W * H];
        r.getPixels(0, 0, W, H, javafx.scene.image.PixelFormat.getIntArgbInstance(), px, 0, W);
        final BufferedImage out = new BufferedImage(W, H, BufferedImage.TYPE_INT_ARGB);
        out.setRGB(0, 0, W, H, px, 0, W);
        return out;
    }
}
