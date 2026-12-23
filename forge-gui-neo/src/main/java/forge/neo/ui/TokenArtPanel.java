package forge.neo.ui;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.BiConsumer;
import java.util.function.Function;

import forge.game.card.CardView;
import forge.neo.NeoText;
import forge.neo.card.CardImages;
import forge.neo.card.CardNode;
import forge.neo.card.CardText;
import forge.neo.card.OwnImage;
import forge.neo.card.TokenArt;
import javafx.css.PseudoClass;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;

/**
 * Con que arte salen las fichas que crea una carta de tu mazo (Discord,
 * 23-12-2026). El hermano de {@link PrintingDialog}: aqui no hay copias ni
 * "mis artes", y elegir no cierra, porque una carta puede crear varias fichas
 * (los botones de arriba) y porque "Usar mi propia imagen" va con la elegida.
 *
 * <p>La primera es <b>Automatico</b>: el arte que pone el motor, el de la
 * expansion de la carta que la crea. Sin ella, elegir seria irreversible.
 */
final class TokenArtPanel extends VBox {

    /**
     * Cuantas casillas por pagina. Menos que en {@link PrintingDialog}: la foto
     * de una ficha se pide a la API de Scryfall y no a su CDN, y cuarenta de
     * golpe nos dejaban un minuto sin imagenes ("Scryfall nos ha limitado").
     */
    private static final int PAGE = 12;

    private static final PseudoClass SELECTED = PseudoClass.getPseudoClass("selected");

    private final Map<String, CardView> tokens;
    private final double cardWidth;
    private final Function<String, TokenArt.Printing> chosenOf;
    private final BiConsumer<String, TokenArt.Printing> onPick;

    private final Label heading = new Label();
    private final HBox tabs = new HBox(4);
    private final FlowPane grid = new FlowPane(10, 10);
    private final ScrollPane scroll = new ScrollPane(grid);
    private final Label count = new Label();
    private final Label pageLabel = new Label();
    private final Button prev = new Button("‹");
    private final Button next = new Button("›");
    private final Button own = new Button(NeoText.get("zoom.ownImage"));
    private final Button restore = new Button(NeoText.get("deck.ownImage.restore"));
    private final Label failed = new Label();

    private String script;
    private List<TokenArt.Printing> printings = List.of();
    private int page;

    TokenArtPanel(final Map<String, CardView> tokens, final double cardWidth,
                  final Function<String, TokenArt.Printing> chosenOf,
                  final BiConsumer<String, TokenArt.Printing> onPick, final Runnable onClose) {
        this.tokens = tokens;
        this.cardWidth = cardWidth;
        this.chosenOf = chosenOf;
        this.onPick = onPick;
        getStyleClass().add("dialog");
        setSpacing(12);
        setPadding(new Insets(20, 24, 18, 24));
        setMaxWidth(Region.USE_PREF_SIZE);
        setMaxHeight(Region.USE_PREF_SIZE);

        heading.getStyleClass().add("dialog-title");
        final Label hint = new Label(NeoText.get("tokenArt.hint"));
        hint.getStyleClass().add("dialog-text");
        hint.setWrapText(true);
        hint.setMaxWidth(UiScale.px(720));
        hint.setMinHeight(Region.USE_PREF_SIZE);

        tabs.setAlignment(Pos.CENTER_LEFT);
        for (final Map.Entry<String, CardView> t : tokens.entrySet()) {
            final Button b = new Button(nameOf(t.getValue()));
            b.getStyleClass().add("segment");
            b.setMinWidth(Region.USE_PREF_SIZE);
            b.setUserData(t.getKey());
            b.setOnAction(e -> open(t.getKey()));
            tabs.getChildren().add(b);
        }
        tabs.setVisible(tokens.size() > 1);
        tabs.setManaged(tokens.size() > 1);

        grid.setAlignment(Pos.CENTER);
        grid.setPrefWrapLength(Math.max(640, cardWidth * 5));
        scroll.getStyleClass().add("dialog-scroll");
        scroll.setFitToWidth(true);
        scroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        scroll.setPrefViewportHeight(Math.min(UiScale.px(520), cardWidth * CardNode.ASPECT * 2 + 60));
        VBox.setVgrow(scroll, Priority.ALWAYS);
        scroll.addEventFilter(javafx.scene.input.ScrollEvent.SCROLL, ev -> {
            final double content = grid.getHeight() - scroll.getViewportBounds().getHeight();
            if (content > 0 && ev.getDeltaY() != 0) {
                scroll.setVvalue(Math.max(0, Math.min(1, scroll.getVvalue() - ev.getDeltaY() * 3.5 / content)));
                ev.consume();
            }
        });

        count.getStyleClass().add("dialog-counter");
        pageLabel.getStyleClass().add("dialog-counter");
        prev.getStyleClass().add("segment");
        next.getStyleClass().add("segment");
        prev.setOnAction(e -> turn(-1));
        next.setOnAction(e -> turn(1));
        for (final Button b : new Button[] {own, restore}) {
            b.getStyleClass().add("btn-secondary");
            b.setMinWidth(Region.USE_PREF_SIZE);
        }
        own.setId("token-art-own");
        own.setOnAction(e -> pickOwnImage());
        restore.setOnAction(e -> {
            CardImages.restoreOriginalImage(imageTarget());
            show();
        });
        failed.getStyleClass().add("dialog-text");
        failed.setVisible(false);
        failed.setManaged(false);
        final Button close = new Button(NeoText.get("common.close"));
        close.getStyleClass().add("btn-secondary");
        close.setMinWidth(Region.USE_PREF_SIZE);
        close.setOnAction(e -> onClose.run());

        final Region gap = new Region();
        HBox.setHgrow(gap, Priority.ALWAYS);
        final HBox footer = new HBox(10, own, restore, gap, count, prev, pageLabel, next, close);
        footer.setAlignment(Pos.CENTER_LEFT);

        getChildren().addAll(heading, hint, tabs, scroll, failed, footer);
        open(tokens.keySet().iterator().next());
        if (System.getProperty("neo.tokenArt.ownFile") != null) {
            pickOwnImage();
            System.out.println("[fichas] propia puesta en " + imageTarget() + ": " + OwnImage.isOwn(imageTarget())
                    + ", elegida: " + chosenOf.apply(script));
        }
    }

    private static String nameOf(final CardView token) {
        final CardView.CardStateView st = token.getCurrentState();
        final String name = st == null ? token.getName() : CardText.nameOf(st);
        // Dos fichas pueden llamarse igual (un Goblin 1/1 y otro 2/2).
        return st != null && st.getType() != null && st.getType().isCreature()
                ? name + " " + st.getPower() + "/" + st.getToughness() : name;
    }

    private void open(final String which) {
        script = which;
        printings = TokenArt.printingsOf(which);
        page = 0;
        failed.setVisible(false);
        failed.setManaged(false);
        heading.setText(NeoText.get("tokenArt.title", nameOf(tokens.get(which))));
        for (final javafx.scene.Node n : tabs.getChildren()) {
            n.pseudoClassStateChanged(SELECTED, which.equals(n.getUserData()));
        }
        show();
    }

    private void turn(final int by) {
        page += by;
        show();
        scroll.setVvalue(0);
    }

    /** Las casillas: la automatica (null) y luego las impresiones, de PAGE en PAGE. */
    private void show() {
        final TokenArt.Printing chosen = chosenOf.apply(script);
        final List<TokenArt.Printing> all = new ArrayList<>();
        all.add(null);
        // La elegida, la segunda: entre cien Tesoros no se encontraria.
        for (final TokenArt.Printing p : printings) {
            if (p.sameAs(chosen)) {
                all.add(1, p);
            } else {
                all.add(p);
            }
        }
        final int pages = Math.max(1, (all.size() + PAGE - 1) / PAGE);
        page = Math.max(0, Math.min(pages - 1, page));
        final int from = page * PAGE;
        final List<Region> tiles = new ArrayList<>();
        for (final TokenArt.Printing p : all.subList(from, Math.min(all.size(), from + PAGE))) {
            tiles.add(tile(p, p == null ? chosen == null : p.sameAs(chosen)));
        }
        grid.getChildren().setAll(tiles);
        count.setText(printings.size() == 1 ? NeoText.get("printing.count.one")
                : NeoText.get("printing.count", printings.size()));
        count.setVisible(!printings.isEmpty());
        pageLabel.setText(NeoText.get("pager.page", page + 1, pages));
        for (final Region r : new Region[] {prev, next, pageLabel}) {
            r.setVisible(pages > 1);
            r.setManaged(pages > 1);
        }
        prev.setDisable(page == 0);
        next.setDisable(page >= pages - 1);
        final boolean mine = OwnImage.isOwn(imageTarget());
        restore.setVisible(mine);
        restore.setManaged(mine);
    }

    private static String keyOf(final CardView token) {
        return token.getCurrentState() == null ? null : token.getCurrentState().getImageKey(null);
    }

    /** La impresion que saldria sin elegir nada; si no esta en la lista, la mas nueva. */
    private TokenArt.Printing automatic() {
        final TokenArt.Printing p = TokenArt.find(printings, keyOf(tokens.get(script)));
        return p != null || printings.isEmpty() ? p : printings.get(0);
    }

    /** De que impresion es la imagen propia: la elegida, o la que saldria sola. */
    private String imageTarget() {
        final TokenArt.Printing chosen = chosenOf.apply(script);
        final TokenArt.Printing p = chosen != null ? chosen : automatic();
        return p == null ? keyOf(tokens.get(script)) : p.imageKey();
    }

    /**
     * "Usar mi propia imagen", como en las cartas: sustituye la de esa
     * impresion, y la impresion queda ELEGIDA para el mazo. Si no, la tuya
     * estaria en una que la mesa quiza no ensenye nunca.
     */
    private void pickOwnImage() {
        final javafx.stage.FileChooser fc = new javafx.stage.FileChooser();
        fc.setTitle(NeoText.get("zoom.ownImage"));
        fc.getExtensionFilters().add(new javafx.stage.FileChooser.ExtensionFilter(
                "JPG / PNG", "*.jpg", "*.jpeg", "*.png"));
        // -Dneo.tokenArt.ownFile=ruta: la imagen sin el selector de Windows (--token-art la pone sola).
        final String forced = System.getProperty("neo.tokenArt.ownFile");
        final java.io.File file = forced != null ? new java.io.File(forced)
                : fc.showOpenDialog(getScene() == null ? null : getScene().getWindow());
        if (file == null) {
            return;
        }
        final String key = imageTarget();
        boolean done = false;
        try {
            CardImages.wantExactToken(key);
            done = CardImages.useOwnImage(key, file) != null;
        } catch (final java.io.IOException e) {
            System.err.println("[neo-img] no se pudo copiar " + file + ": " + e);
        }
        if (done && chosenOf.apply(script) == null && automatic() != null) {
            onPick.accept(script, automatic());
        }
        failed.setText(NeoText.get("zoom.ownImage.failed"));
        failed.setVisible(!done);
        failed.setManaged(!done);
        page = 0;
        show();
    }

    private Region tile(final TokenArt.Printing printing, final boolean isCurrent) {
        final CardNode node = new CardNode(cardWidth);
        node.setRotationEnabled(false);
        node.setBadgesVisible(false);
        if (printing == null) {
            node.setCard(tokens.get(script));
        } else {
            CardImages.wantExactToken(printing.imageKey());
            node.setCard(CardView.getCardForUi(printing.token()));
        }
        node.setSelectable(isCurrent);

        final Label label = new Label(printing == null ? NeoText.get("tokenArt.auto") : printing.label());
        label.getStyleClass().add("printing-label");
        label.setWrapText(true);
        label.setMaxWidth(cardWidth);
        label.setAlignment(Pos.CENTER);
        label.setTextAlignment(javafx.scene.text.TextAlignment.CENTER);

        final VBox box = new VBox(4, node, label);
        box.setAlignment(Pos.TOP_CENTER);
        box.getStyleClass().add("catalogue-tile");
        box.setMaxSize(Region.USE_PREF_SIZE, Region.USE_PREF_SIZE);
        // Solo el izquierdo: el derecho amplia la carta (CardZoom).
        box.setOnMouseClicked(e -> {
            if (e.getButton() == javafx.scene.input.MouseButton.PRIMARY) {
                onPick.accept(script, printing);
                final double at = scroll.getVvalue();
                show();
                scroll.setVvalue(at);
            }
        });
        if (!isCurrent) {
            return box;
        }
        final Label mark = new Label(NeoText.get("printing.current"));
        mark.getStyleClass().add("catalogue-count");
        final StackPane stack = new StackPane(box, mark);
        StackPane.setAlignment(mark, Pos.TOP_RIGHT);
        StackPane.setMargin(mark, new Insets(4));
        stack.setMaxSize(Region.USE_PREF_SIZE, Region.USE_PREF_SIZE);
        return stack;
    }
}
