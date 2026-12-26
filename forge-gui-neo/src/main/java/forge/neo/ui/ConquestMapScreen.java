package forge.neo.ui;

import forge.card.ColorSet;
import forge.card.MagicColor;
import forge.game.GameType;
import forge.game.card.CardView;
import forge.item.PaperCard;
import forge.neo.NeoText;
import forge.neo.card.CardNode;
import forge.neo.card.CardText;
import forge.neo.conquest.ConquestMapView;
import forge.neo.conquest.ConquestMapView.Cell;
import forge.neo.conquest.ConquestMapView.Place;
import forge.neo.conquest.ConquestMapView.State;
import forge.util.Localizer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import javafx.animation.Animation;
import javafx.animation.FadeTransition;
import javafx.animation.Interpolator;
import javafx.animation.KeyFrame;
import javafx.animation.KeyValue;
import javafx.animation.ScaleTransition;
import javafx.animation.Timeline;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Group;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.input.MouseButton;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Pane;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.shape.Circle;
import javafx.scene.shape.Line;
import javafx.util.Duration;

/**
 * El mapa de un plano de Planar Conquest: el camino de regiones de izquierda a
 * derecha, con sus tres carriles, y a la derecha a quien te enfrentas donde estas.
 *
 * <p>El diseno sale del mapa de la web de Forge (#13720) — regiones con su
 * ilustracion, casillas que se destapan, tu planeswalker andando — hecho con lo
 * nuestro. Dos diferencias a proposito:
 *
 * <ul>
 *   <li><b>Clicar una casilla te lleva a ella.</b> Alli primero se selecciona y
 *       luego se camina; andar es gratis y siempre se puede volver, asi que "donde
 *       estoy" y "que miro" son lo mismo y no hay dos marcos que explicar.</li>
 *   <li><b>Una tira con todas las regiones arriba</b>, en vez de plegarlas: se ve
 *       el plano entero de un vistazo y un clic lleva a cada una (principio 5: lo
 *       que se sale tiene que tener forma de llegar).</li>
 * </ul>
 *
 * <p>Lee {@link ConquestMapView}, una foto que hace el hilo del modo: aqui no se
 * toca la conquista. El estado se ve sin leer: niebla oscura, abierta con borde
 * azul, conquistada en oro con su sello.
 */
public final class ConquestMapScreen extends RogueScreen {

    /** Lo que hace cada cosa que se puede pulsar (lo pone {@code NeoAppConquest}). */
    public interface Actions {
        void go(Place place);

        void fight();

        void deck();

        void party();

        void cards();

        void aether();

        void planes();

        void stats();

        void back();
    }

    private static final String CHECK = "M1 6 L4.6 9.6 L11 2.4";
    private final Actions actions;
    private ConquestMapView view;

    private final Pane board = new Pane();
    private final Pane ties = new Pane();
    private final ScrollPane scroll = new ScrollPane(board);
    private final StackPane marker = new StackPane();
    private final VBox side = new VBox();
    private final Button fight = new Button(NeoText.get("conquest.fight"));
    private final List<Button> doors = new ArrayList<>();
    private final Map<Place, Tile> tiles = new HashMap<>();
    private final List<Region> lands = new ArrayList<>();
    private final List<Region> strip = new ArrayList<>();
    private Animation walk;
    private boolean busy;
    private boolean placed;
    private double tw;
    private double th;

    /** @param before el mapa de antes de la ultima batalla, para ensenyar que ha cambiado; o null */
    public ConquestMapScreen(final ConquestMapView view, final ConquestMapView before, final Actions actions) {
        this.view = view;
        this.actions = actions;
        getStyleClass().add("cq-map");
        ties.setMouseTransparent(true);
        board.getStyleClass().add("cq-board");
        for (int r = 0; r < view.regions().size(); r++) {
            final Region land = land(view.regions().get(r));
            // Sin gestionar: un Pane devuelve a sus hijos a su tamanyo preferido en cada
            // pasada, y aqui el tamanyo lo pone place().
            land.setManaged(false);
            lands.add(land);
            board.getChildren().add(land);
        }
        board.getChildren().add(ties);
        for (final Cell c : view.cells()) {
            final Tile t = new Tile(c);
            t.setManaged(false);
            tiles.put(c.place(), t);
            board.getChildren().add(t);
        }
        buildMarker();
        board.getChildren().add(marker);

        scroll.getStyleClass().addAll("rogue-map-scroll", "cq-scroll");
        scroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.AS_NEEDED);
        scroll.setVbarPolicy(ScrollPane.ScrollBarPolicy.AS_NEEDED);
        scroll.setPannable(true);
        // El camino va de lado: la rueda lo recorre, que es lo que se espera.
        scroll.addEventFilter(javafx.scene.input.ScrollEvent.SCROLL, e -> {
            final double extra = board.getWidth() - scroll.getViewportBounds().getWidth();
            if (e.getDeltaY() != 0 && extra > 0 && board.getHeight() <= scroll.getViewportBounds().getHeight() + 1) {
                scroll.setHvalue(clamp(scroll.getHvalue() - e.getDeltaY() * 2 / extra));
                e.consume();
            }
        });
        scroll.viewportBoundsProperty().addListener((o, a, b) -> {
            if (a == null || Math.abs(a.getHeight() - b.getHeight()) > 0.5 || Math.abs(a.getWidth() - b.getWidth()) > 0.5) {
                place();
            }
        });
        scroll.hvalueProperty().addListener(o -> paintStrip());
        // Sin moverse tambien: al montarse, las tierras aun no tienen sitio.
        scroll.viewportBoundsProperty().addListener(o -> paintStrip());
        lands.forEach(l -> l.layoutXProperty().addListener(o -> paintStrip()));
        lands.forEach(l -> l.widthProperty().addListener(o -> paintStrip()));

        final BorderPane layout = new BorderPane();
        layout.setTop(top());
        layout.setCenter(scroll);
        layout.setRight(sidePanel());
        layout.setBottom(bottom());
        final ConquestMapView.Region here = view.regions().get(view.at().region());
        ConquestPage.scene(here.art(), here.artBack());
        setContent(ConquestPage.backdrop(layout));
        sceneProperty().addListener((o, was, is) -> {
            if (is == null && walk != null) {
                walk.stop();
            }
        });
        paintSide();
        if (before != null && before.plane().equals(view.plane())) {
            celebrate(before);
        }
    }

    private static double clamp(final double v) {
        return Math.max(0, Math.min(1, v));
    }

    private static String forge(final String key, final Object... args) {
        return Localizer.getInstance().getMessage(key, args);
    }

    // ------------------------------------------------------------------
    // Arriba: el plano, lo que llevas y la tira de regiones
    // ------------------------------------------------------------------

    private Region top() {
        final Label name = new Label(view.plane());
        name.getStyleClass().add("cq-plane");
        final Label count = new Label(NeoText.get("conquest.progress", view.conquered(), view.total()));
        count.getStyleClass().add("cq-dim");
        final Region gap = new Region();
        HBox.setHgrow(gap, Priority.ALWAYS);
        final HBox line = new HBox(14, name, count, gap,
                ConquestPage.purse(ConquestPage.EMBLEM, "cq-emblem", view.emblems(), "conquest.emblems.tip"),
                ConquestPage.purse(ConquestPage.GEM, "cq-shard", view.shards(), "conquest.shards.tip"));
        line.setAlignment(Pos.CENTER_LEFT);

        final HBox regions = new HBox(6);
        for (int r = 0; r < view.regions().size(); r++) {
            final int index = r;
            final ConquestMapView.Region region = view.regions().get(r);
            final ArtPane art = new ArtPane(region.art(), region.artBack(), 8);
            final Region shade = new Region();
            shade.getStyleClass().add("cq-strip-shade");
            final Label n = new Label(region.name());
            n.getStyleClass().add("cq-strip-name");
            n.setMinWidth(0);
            HBox.setHgrow(n, Priority.ALWAYS);
            n.setMaxWidth(Double.MAX_VALUE);
            final Label c = new Label(region.conquered() + "/" + region.total());
            c.getStyleClass().add("cq-strip-count");
            c.setMinWidth(USE_PREF_SIZE);
            final HBox text = new HBox(8, n, c);
            text.setAlignment(Pos.CENTER_LEFT);
            text.setPadding(new Insets(0, 10, 0, 10));
            final StackPane chip = new StackPane(art, shade, text);
            chip.getStyleClass().add("cq-strip");
            if (region.done()) {
                chip.getStyleClass().add("done");
            }
            chip.setMinWidth(0);
            chip.setPrefWidth(10);
            chip.setMinHeight(UiScale.px(38));
            chip.setPrefHeight(UiScale.px(38));
            chip.setMaxHeight(UiScale.px(38));
            HBox.setHgrow(chip, Priority.ALWAYS);
            chip.setOnMouseClicked(e -> lookAt(index));
            regions.getChildren().add(chip);
            strip.add(chip);
        }
        final VBox box = new VBox(8, line, regions);
        box.getStyleClass().add("rogue-status");
        box.setPadding(new Insets(10, 20, 10, 20));
        return box;
    }

    /** La region que se esta viendo, marcada en la tira. */
    private void paintStrip() {
        final double left = scroll.getHvalue() * Math.max(0, board.getWidth() - scroll.getViewportBounds().getWidth());
        final double middle = left + scroll.getViewportBounds().getWidth() / 2;
        for (int r = 0; r < lands.size(); r++) {
            final Region land = lands.get(r);
            final boolean on = middle >= land.getLayoutX() - 20 && middle <= land.getLayoutX() + land.getWidth() + 20;
            strip.get(r).pseudoClassStateChanged(javafx.css.PseudoClass.getPseudoClass("seen"), on);
        }
    }

    private void lookAt(final int region) {
        final Region land = lands.get(region);
        glide(land.getLayoutX() + land.getWidth() / 2, 260);
    }

    /** Lleva la vista hasta que {@code x} quede en medio. */
    private void glide(final double x, final double ms) {
        final double viewport = scroll.getViewportBounds().getWidth();
        final double extra = board.getPrefWidth() - viewport;
        if (extra <= 0) {
            return;
        }
        final double to = clamp((x - viewport / 2) / extra);
        if (ms <= 0) {
            scroll.setHvalue(to);
            return;
        }
        new Timeline(new KeyFrame(Duration.millis(ms),
                new KeyValue(scroll.hvalueProperty(), to, Interpolator.EASE_BOTH))).play();
    }

    // ------------------------------------------------------------------
    // El tablero
    // ------------------------------------------------------------------

    /** El suelo de una region: su ilustracion, clara arriba con el nombre y apagada debajo de sus casillas. */
    private Region land(final ConquestMapView.Region region) {
        final ArtPane art = new ArtPane(region.art(), region.artBack(), 12);
        final Region shade = new Region();
        shade.getStyleClass().add("cq-land-shade");
        final Label name = new Label(region.name());
        name.getStyleClass().add("cq-land-name");
        final HBox pips = pips(region.colours(), UiScale.px(18));
        final Region gap = new Region();
        HBox.setHgrow(gap, Priority.ALWAYS);
        final Label count = new Label(region.conquered() + " / " + region.total());
        count.getStyleClass().add("cq-land-count");
        count.setMinWidth(USE_PREF_SIZE);
        final HBox text = new HBox(10, name, pips, gap, count);
        if (region.done()) {
            text.getChildren().add(new Group(ConquestPage.icon(CHECK, "cq-check", 1.3)));
        }
        text.setAlignment(Pos.CENTER_LEFT);
        text.setMaxHeight(USE_PREF_SIZE);
        StackPane.setAlignment(text, Pos.TOP_LEFT);
        text.setPadding(new Insets(0, 16, 10, 16));
        final Region edge = new Region();
        edge.getStyleClass().add("cq-land-edge");
        final StackPane box = new StackPane(art, shade, text, edge);
        box.getStyleClass().add("cq-land");
        if (region.done()) {
            box.getStyleClass().add("done");
        }
        box.setMouseTransparent(true);
        return box;
    }

    private static HBox pips(final ColorSet colours, final double size) {
        final HBox box = new HBox(3);
        box.setAlignment(Pos.CENTER_LEFT);
        box.setMaxHeight(USE_PREF_SIZE);
        if (colours != null) {
            for (final byte c : MagicColor.WUBRG) {
                if (colours.hasAnyColor(c)) {
                    box.getChildren().add(ManaIcons.view(MagicColor.toShortString(c), size));
                }
            }
        }
        return box;
    }

    /** Coloca todo. El alto de las casillas sale del alto que haya: que no haga falta bajar. */
    private void place() {
        final double vw = scroll.getViewportBounds().getWidth();
        final double vh = scroll.getViewportBounds().getHeight();
        if (vw < 10 || vh < 10) {
            return;
        }
        final double s = UiScale.growth();
        final double edge = 14 * s;
        final double pad = 20 * s;
        final double gap = 28 * s;
        final double banner = Math.max(64 * s, Math.min(124 * s, vh * 0.15));
        final int lanes = view.cols();
        th = Math.max(78 * s, Math.min(190 * s, (vh - 2 * edge - banner - 2 * pad - gap * (lanes - 1)) / lanes));
        tw = th * 1.4;
        final double landW = view.rows() * tw + (view.rows() - 1) * gap + 2 * pad;
        final double landH = banner + 2 * pad + lanes * th + (lanes - 1) * gap;
        final double total = 2 * edge + lands.size() * landW + (lands.size() - 1) * gap / 2;
        final double x0 = Math.max(0, (vw - total) / 2) + edge;
        final double y0 = Math.max(0, (vh - landH - 2 * edge) / 2) + edge;
        for (int r = 0; r < lands.size(); r++) {
            final Region land = lands.get(r);
            // El nombre, al pie de la franja que queda por encima de las casillas.
            final HBox text = (HBox) land.getChildrenUnmodifiable().get(2);
            text.setAlignment(Pos.BOTTOM_LEFT);
            text.setMinHeight(banner);
            text.setMaxHeight(banner);
            land.resizeRelocate(x0 + r * (landW + gap / 2), y0, landW, landH);
        }
        for (final Tile t : tiles.values()) {
            final Place p = t.cell.place();
            t.resizeRelocate(x0 + p.region() * (landW + gap / 2) + pad + p.row() * (tw + gap),
                    y0 + banner + pad + p.col() * (th + gap), tw, th);
        }
        board.setMinSize(Math.max(vw, total), Math.max(vh, landH + 2 * edge));
        board.setPrefSize(Math.max(vw, total), Math.max(vh, landH + 2 * edge));
        ties();
        moveMarker(view.at());
        if (!placed) {
            placed = true;
            javafx.application.Platform.runLater(() -> {
                glide(tiles.get(view.at()).centerX(), 0);
                paintStrip();
            });
        }
    }

    /** Los caminos: entre dos vecinas si al menos una es tuya. En oro si lo son las dos. */
    private void ties() {
        ties.getChildren().clear();
        for (final Tile t : tiles.values()) {
            final Place p = t.cell.place();
            final Place next = p.row() + 1 < view.rows() ? new Place(p.region(), p.row() + 1, p.col())
                    : new Place(p.region() + 1, 0, p.col());
            tie(t, tiles.get(next), true);
            tie(t, tiles.get(new Place(p.region(), p.row(), p.col() + 1)), false);
        }
    }

    private void tie(final Tile a, final Tile b, final boolean across) {
        if (b == null || a.cell.state() != State.WON && b.cell.state() != State.WON) {
            return;
        }
        final Line line = across
                ? new Line(a.getLayoutX() + tw, a.centerY(), b.getLayoutX(), b.centerY())
                : new Line(a.centerX(), a.getLayoutY() + th, b.centerX(), b.getLayoutY());
        line.getStyleClass().add("cq-tie");
        if (a.cell.state() == b.cell.state()) {
            line.getStyleClass().add("won");
        }
        line.setStrokeWidth(4 * UiScale.growth());
        ties.getChildren().add(line);
    }

    // ------------------------------------------------------------------
    // Tu planeswalker
    // ------------------------------------------------------------------

    private void buildMarker() {
        final double d = UiScale.px(54);
        final ArtPane face = new ArtPane(view.walker(), false, 0);
        final StackPane round = new StackPane(face);
        round.setMinSize(d, d);
        round.setPrefSize(d, d);
        round.setMaxSize(d, d);
        round.setClip(new Circle(d / 2, d / 2, d / 2));
        final Circle ring = new Circle(d / 2);
        ring.getStyleClass().add("cq-you");
        ring.setStrokeWidth(UiScale.px(3));
        marker.getChildren().setAll(round, ring);
        marker.setMouseTransparent(true);
        marker.resize(d, d);
        marker.setPrefSize(d, d);
        marker.setManaged(false);
    }

    /** En la esquina de arriba a la derecha de la casilla, medio fuera: no tapa ni la cara ni el nombre. */
    private void moveMarker(final Place p) {
        final Tile t = tiles.get(p);
        marker.setLayoutX(markerX(t));
        marker.setLayoutY(markerY(t));
        for (final Tile other : tiles.values()) {
            other.here(other == t);
        }
    }

    private double markerX(final Tile t) {
        return t.getLayoutX() + tw - marker.getWidth() * 0.72;
    }

    private double markerY(final Tile t) {
        return t.getLayoutY() - marker.getHeight() * 0.28;
    }

    /** Ya se ha caminado: la foto nueva y por donde. */
    public void walked(final ConquestMapView now, final List<Place> path) {
        this.view = now;
        paintSide();
        setBusy(false);
        if (walk != null) {
            walk.stop();
        }
        final Tile to = tiles.get(now.at());
        if (path.size() < 2 || !CardNode.areAnimationsEnabled()) {
            moveMarker(now.at());
            return;
        }
        for (final Tile other : tiles.values()) {
            other.here(other == to);
        }
        final double step = Math.min(200, 900.0 / (path.size() - 1));
        final Timeline t = new Timeline();
        for (int i = 1; i < path.size(); i++) {
            final Tile at = tiles.get(path.get(i));
            t.getKeyFrames().add(new KeyFrame(Duration.millis(step * i),
                    new KeyValue(marker.layoutXProperty(), markerX(at), Interpolator.EASE_BOTH),
                    new KeyValue(marker.layoutYProperty(), markerY(at), Interpolator.EASE_BOTH)));
        }
        walk = t;
        t.play();
        // Solo se mueve la vista si te sales de ella.
        final double left = scroll.getHvalue() * Math.max(0, board.getWidth() - scroll.getViewportBounds().getWidth());
        if (to.getLayoutX() < left || to.getLayoutX() + tw > left + scroll.getViewportBounds().getWidth()) {
            glide(to.centerX(), step * (path.size() - 1));
        }
    }

    /** Lo que ha cambiado con la ultima victoria: el sello entra y las nuevas se destapan. */
    private void celebrate(final ConquestMapView before) {
        if (!CardNode.areAnimationsEnabled()) {
            return;
        }
        for (final Cell c : view.cells()) {
            final Cell was = before.cell(c.place());
            if (was == null || was.state() == c.state()) {
                continue;
            }
            final Tile t = tiles.get(c.place());
            if (c.state() == State.WON) {
                t.pop();
            } else {
                final FadeTransition f = new FadeTransition(Duration.millis(450), t);
                f.setFromValue(0.15);
                f.setToValue(1);
                f.setDelay(Duration.millis(300));
                t.setOpacity(0.15);
                f.play();
            }
        }
    }

    // ------------------------------------------------------------------
    // Una casilla
    // ------------------------------------------------------------------

    private final class Tile extends Pane {
        final Cell cell;
        private final StackPane inner = new StackPane();
        private final Region frame = new Region();
        private Node seal;

        Tile(final Cell cell) {
            this.cell = cell;
            getStyleClass().addAll("cq-tile", cell.state().name().toLowerCase(java.util.Locale.ROOT));
            frame.getStyleClass().add("cq-frame");
            frame.setMouseTransparent(true);
            if (cell.state() == State.FOG) {
                getChildren().addAll(inner, frame);
                inner.getStyleClass().add("cq-fog");
                setMouseTransparent(true);
                return;
            }
            final Region base = new Region();
            base.getStyleClass().add("cq-tile-base");
            inner.getChildren().add(base);
            if (cell.avatar() != null) {
                inner.getChildren().add(new ArtPane(cell.avatar(), false, 10));
            }
            final Label name = new Label(cell.name());
            name.getStyleClass().add("cq-tile-name");
            name.setWrapText(true);
            name.setMaxWidth(Double.MAX_VALUE);
            // A la derecha, el hueco del sello: si no, se come el final del nombre.
            name.setPadding(new Insets(18, cell.state() == State.WON ? UiScale.px(36) : 9, 7, 9));
            StackPane.setAlignment(name, Pos.BOTTOM_LEFT);
            inner.getChildren().add(name);
            final Label format = new Label(kind(cell.variants()));
            format.getStyleClass().add("cq-tile-format");
            StackPane.setAlignment(format, Pos.TOP_LEFT);
            StackPane.setMargin(format, new Insets(7));
            inner.getChildren().add(format);
            getChildren().addAll(inner, frame);
            if (cell.state() == State.WON) {
                final double d = UiScale.px(24);
                final Circle c = new Circle(d / 2);
                c.getStyleClass().add("cq-seal");
                final StackPane box = new StackPane(c, new Group(ConquestPage.icon(CHECK, "cq-seal-check", 0.95)));
                box.setPrefSize(d, d);
                box.setMouseTransparent(true);
                seal = box;
                getChildren().add(box);
            }
            setOnMouseClicked(e -> {
                if (e.getButton() == MouseButton.PRIMARY && !busy && !cell.place().equals(view.at())) {
                    actions.go(cell.place());
                }
            });
        }

        @Override
        protected void layoutChildren() {
            inner.resizeRelocate(0, 0, getWidth(), getHeight());
            frame.resizeRelocate(0, 0, getWidth(), getHeight());
            if (seal != null) {
                final double d = UiScale.px(24);
                seal.resizeRelocate(getWidth() - d - UiScale.px(7), getHeight() - d - UiScale.px(7), d, d);
            }
        }

        double centerX() {
            return getLayoutX() + tw / 2;
        }

        double centerY() {
            return getLayoutY() + th / 2;
        }

        void here(final boolean on) {
            pseudoClassStateChanged(javafx.css.PseudoClass.getPseudoClass("here"), on);
        }

        void pop() {
            if (seal == null) {
                return;
            }
            final ScaleTransition s = new ScaleTransition(Duration.millis(420), seal);
            s.setFromX(3.2);
            s.setFromY(3.2);
            s.setToX(1);
            s.setToY(1);
            s.setInterpolator(Interpolator.EASE_IN);
            s.play();
        }
    }

    /** De que va la batalla, en una palabra: en la casilla y en el boton de luchar. Siempre hay una. */
    static String kind(final java.util.Set<GameType> variants) {
        return variants.isEmpty() ? NeoText.get("conquest.format.none")
                : formatName(variants.contains(GameType.Commander) ? GameType.Commander : variants.iterator().next());
    }

    static String formatName(final GameType v) {
        return switch (v) {
            case Commander -> forge("lblCommander");
            case Vanguard -> forge("lblVanguard");
            case Planeswalker -> forge("lblPlaneswalker");
            case Planechase -> forge("lblPlanechase");
            default -> v.toString();
        };
    }

    private static String formatDesc(final GameType v) {
        return switch (v) {
            case Commander -> NeoText.get("conquest.format.commander");
            case Vanguard -> forge("lblVanguardDesc");
            case Planeswalker -> NeoText.get("conquest.format.planeswalker");
            case Planechase -> forge("lblPlanechaseDesc");
            default -> "";
        };
    }

    // ------------------------------------------------------------------
    // A la derecha: a quien te enfrentas y con que
    // ------------------------------------------------------------------

    private Region sidePanel() {
        side.setSpacing(12);
        side.setPadding(new Insets(16));
        final ScrollPane sp = new ScrollPane(side);
        sp.setFitToWidth(true);
        sp.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        sp.getStyleClass().addAll("rogue-map-scroll", "cq-side");
        final double w = UiScale.px(330);
        sp.setMinWidth(w);
        sp.setPrefWidth(w);
        sp.setMaxWidth(w);
        return sp;
    }

    private void paintSide() {
        final Cell c = view.cell(view.at());
        final ConquestMapView.Region region = view.regions().get(c.place().region());
        final Label where = new Label(region.name());
        where.getStyleClass().add("cq-kicker");
        final Label name = new Label(c.name());
        name.getStyleClass().add("cq-side-name");
        name.setWrapText(true);
        side.getChildren().setAll(new VBox(1, where, name));
        if (c.avatar() != null) {
            final CardNode card = card(c.avatar(), UiScale.px(230));
            final StackPane box = new StackPane(card);
            box.setAlignment(Pos.CENTER);
            side.getChildren().add(box);
        } else {
            final Label unknown = text("conquest.unknownRival");
            side.getChildren().add(unknown);
        }
        if (c.wins() + c.losses() > 0) {
            final Label record = new Label(NeoText.get("conquest.record", c.wins(), c.losses()));
            record.getStyleClass().add("cq-dim");
            side.getChildren().add(record);
        }
        fight.setText(NeoText.get("conquest.fight") + "  \u00b7  " + kind(c.variants()));
        for (final GameType v : c.variants()) {
            side.getChildren().add(section(formatName(v), formatDesc(v)));
        }
        if (!c.variants().contains(GameType.Commander)) {
            // Forge lo baraja en el mazo; sin decirlo parecia que se habia perdido (Discord, Denezu).
            side.getChildren().add(c.variants().isEmpty()
                    ? section(NeoText.get("conquest.format.none"), NeoText.get("conquest.format.none.desc"))
                    : text("conquest.format.none.desc"));
        }
        if (c.portal() != null) {
            side.getChildren().add(section(NeoText.get("conquest.portal"), NeoText.get("conquest.portal.desc", c.portal())));
        }
        side.getChildren().add(section(NeoText.get("conquest.reward"), NeoText.get(c.state() == State.WON
                ? "conquest.reward.again" : "conquest.reward.first")));
        side.getChildren().add(mine());
        fight.setDisable(busy || view.lead().problem() != null);
    }

    private static Region section(final String title, final String body) {
        final Label t = new Label(title);
        t.getStyleClass().add("cq-section");
        final Label b = new Label(body);
        b.getStyleClass().add("cq-body");
        b.setWrapText(true);
        return new VBox(2, t, b);
    }

    private static Label text(final String key) {
        final Label l = new Label(NeoText.get(key));
        l.getStyleClass().add("cq-body");
        l.setWrapText(true);
        return l;
    }

    /** Tu comandante y su mazo: un clic lo abre en el editor. */
    private Region mine() {
        final ConquestMapView.Lead lead = view.lead();
        final double d = UiScale.px(46);
        final ArtPane art = new ArtPane(lead.card(), false, 8);
        art.setMinSize(d * 1.3, d);
        art.setPrefSize(d * 1.3, d);
        art.setMaxSize(d * 1.3, d);
        final Label name = new Label(CardText.nameOf(lead.card()));
        name.getStyleClass().add("cq-mine-name");
        name.setWrapText(true);
        final Label deck = new Label(lead.problem() == null ? NeoText.get("conquest.deckOf", lead.cards())
                : NeoText.get("conquest.deckBad"));
        deck.getStyleClass().add(lead.problem() == null ? "cq-dim" : "cq-warn");
        deck.setWrapText(true);
        final VBox t = new VBox(1, name, deck);
        t.setAlignment(Pos.CENTER_LEFT);
        HBox.setHgrow(t, Priority.ALWAYS);
        final HBox row = new HBox(10, art, t);
        row.setAlignment(Pos.CENTER_LEFT);
        row.getStyleClass().add("cq-mine");
        if (lead.problem() != null) {
            row.getStyleClass().add("bad");
        }
        row.setOnMouseClicked(e -> {
            if (!busy && e.getButton() == MouseButton.PRIMARY) {
                actions.deck();
            }
        });
        return row;
    }

    private static CardNode card(final PaperCard c, final double width) {
        final CardNode n = new CardNode(width);
        n.setRotationEnabled(false);
        n.setHoverEnabled(false);
        n.setBadgesVisible(false);
        n.setCard(CardView.getCardForUi(c));
        return n;
    }

    // ------------------------------------------------------------------

    private Region bottom() {
        final Region gap = new Region();
        HBox.setHgrow(gap, Priority.ALWAYS);
        final HBox bar = new HBox(10,
                door("conquest.door.party", actions::party), door("conquest.door.cards", actions::cards),
                door("conquest.door.aether", actions::aether), door("conquest.door.planes", actions::planes),
                door("conquest.door.stats", actions::stats), gap,
                door("common.back", actions::back), fight);
        fight.getStyleClass().addAll("btn-primary", "btn-play");
        fight.setMinWidth(USE_PREF_SIZE);
        fight.setOnAction(e -> actions.fight());
        bar.setAlignment(Pos.CENTER_LEFT);
        bar.getStyleClass().add("rogue-bottom");
        bar.setPadding(new Insets(10, 20, 12, 20));
        return bar;
    }

    private Button door(final String key, final Runnable action) {
        final Button b = new Button(NeoText.get(key));
        b.getStyleClass().add("btn-secondary");
        b.setMinWidth(USE_PREF_SIZE);
        b.setOnAction(e -> action.run());
        doors.add(b);
        return b;
    }

    /** Mientras el modo trabaja (caminar, una batalla) no se puede pulsar nada. */
    public void setBusy(final boolean on) {
        busy = on;
        doors.forEach(b -> b.setDisable(on));
        fight.setDisable(on || view.lead().problem() != null);
    }

    public ConquestMapView view() {
        return view;
    }
}
