package forge.neo.ui;

import java.io.IOException;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

import forge.deck.Deck;
import forge.game.card.CardView;
import forge.neo.NeoText;
import forge.neo.card.CardNode;
import forge.neo.horde.Horde;
import forge.neo.horde.MyHordes;
import javafx.animation.PauseTransition;
import javafx.application.Platform;
import javafx.css.PseudoClass;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.input.MouseButton;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.util.Duration;

/**
 * Hacerse una horda ({@link MyHordes}): a la izquierda el nombre y la lista, escrita
 * o pegada como en cualquier sitio de mazos; a la derecha las cartas que ha
 * entendido (se pulsa una para la portada) y las fichas. No guarda nada hasta que
 * se pulsa Guardar.
 *
 * <p>La lista se lee en su propio hilo y con una pausa: el lector tarda decimas con
 * cien lineas, y se escribe letra a letra.
 */
class MyHordeEditor extends VBox {

    interface Actions {
        void saved(Horde horde);

        void cancel();

        void delete(Horde horde);

        /** Elegir uno de los mazos. Tapa este dialogo y lo vuelve a poner. */
        void pickDeck(Consumer<Deck> onDeck);
    }

    private static final PseudoClass SELECTED = PseudoClass.getPseudoClass("selected");

    private final Horde editing;
    private final Actions actions;
    private final double cardWidth = UiScale.px(86);

    private final TextField name = new TextField();
    private final TextArea list = new TextArea();
    private final CheckBox skip = new CheckBox(NeoText.get("horde.my.useless.skip"));
    private final Label useless = note("custom-warning");
    private final Label unknown = note("custom-warning");
    private final Label lands = note("home-summary");
    private final Label count = new Label();
    private final Label why = new Label();
    private final FlowPane cards = new FlowPane(UiScale.px(8), UiScale.px(8));
    private final FlowPane tokens = new FlowPane(UiScale.px(8), UiScale.px(8));
    private final Map<MyHordes.Share, Button> shares = new EnumMap<>(MyHordes.Share.class);
    private final Button save = new Button(NeoText.get("common.save"));
    private final PauseTransition settle = new PauseTransition(Duration.millis(350));

    private MyHordes.Reading reading = new MyHordes.Reading();
    private List<String> suggested = new ArrayList<>();
    private final Set<String> chosen = new LinkedHashSet<>();
    private MyHordes.Share share;
    private String face;
    /** Si se ha escrito algo que todavia no se ha leido. */
    private boolean unread = true;
    /** La ultima lectura pedida: una vieja que llega tarde no pisa a la nueva. */
    private int asked;

    MyHordeEditor(final Horde editing, final Actions actions) {
        this.editing = editing;
        this.actions = actions;
        getStyleClass().add("dialog");
        setId("my-horde-editor");
        setSpacing(UiScale.px(12));
        setPadding(new Insets(UiScale.px(20)));
        setMaxWidth(UiScale.px(1230));
        // Alto fijo: al escribir aparecen cartas y avisos, y el dialogo no puede ir dando saltos.
        setMaxHeight(UiScale.px(900));
        setPrefHeight(UiScale.px(900));

        share = editing == null ? MyHordes.Share.SOME : editing.getShare();
        if (editing != null) {
            name.setText(editing.getName());
            list.setText(MyHordes.textOf(editing.getCards()));
            chosen.addAll(editing.getTokens().keySet());
            face = editing.getFace();
        }

        final Label title = new Label(editing == null ? NeoText.get("horde.my.new") : editing.getName());
        title.getStyleClass().add("dialog-title");

        // ---- izquierda: que lleva
        name.setId("my-horde-name");
        name.getStyleClass().add("text-input");
        name.textProperty().addListener((o, was, now) -> foot());
        list.setId("my-horde-list");
        list.getStyleClass().add("text-input");
        list.setPromptText(NeoText.get("horde.my.list.hint"));
        list.textProperty().addListener((o, was, now) -> {
            // Hasta que se lea, no se guarda: se quedaria con la lista de antes.
            unread = true;
            foot();
            settle.playFromStart();
        });
        settle.setOnFinished(e -> read());
        VBox.setVgrow(list, Priority.ALWAYS);
        list.setMinHeight(UiScale.px(120));
        final Button fromDeck = new Button(NeoText.get("horde.my.fromDeck"));
        fromDeck.setId("my-horde-from-deck");
        fromDeck.getStyleClass().add("btn-secondary");
        fromDeck.setMinWidth(Region.USE_PREF_SIZE);
        fromDeck.setOnAction(e -> actions.pickDeck(deck -> {
            list.setText(MyHordes.textOf(deck));
            if (name.getText().trim().isEmpty()) {
                name.setText(MyHordes.nameFrom(deck.getName()));
            }
        }));
        skip.setId("my-horde-skip");
        skip.setSelected(true);
        // Las que ya guardo con ellas dentro siguen dentro.
        skip.selectedProperty().addListener((o, was, now) -> paint());
        final VBox warnings = new VBox(UiScale.px(4), unknown, useless, skip, lands);
        final VBox left = new VBox(UiScale.px(10), caption("horde.my.name"), name, caption("horde.my.list"), list, fromDeck, warnings);
        left.setPrefWidth(UiScale.px(400));
        left.setMinWidth(UiScale.px(300));

        // ---- derecha: como queda
        final Label cover = note("home-summary");
        cover.setText(NeoText.get("horde.my.cover"));
        final Label tokenNote = note("home-summary");
        tokenNote.setText(NeoText.get("horde.my.tokens.note"));
        final HBox shareRow = new HBox(4);
        for (final MyHordes.Share s : MyHordes.Share.values()) {
            final Button b = new Button(NeoText.get("horde.my.share." + s.name()));
            b.setId("my-horde-share-" + s.name());
            b.getStyleClass().add("segment");
            b.setMinWidth(Region.USE_PREF_SIZE);
            b.setOnAction(e -> {
                share = s;
                foot();
            });
            shares.put(s, b);
            shareRow.getChildren().add(b);
        }
        final VBox right = new VBox(UiScale.px(8), caption("horde.my.preview"), cover, cards,
                caption("horde.my.tokens"), tokenNote, shareRow, tokens);
        right.setPadding(new Insets(0, 14, 0, 0));
        final ScrollPane scroll = new ScrollPane(right);
        scroll.setFitToWidth(true);
        scroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        scroll.getStyleClass().add("dialog-scroll");
        HBox.setHgrow(scroll, Priority.ALWAYS);
        final HBox body = new HBox(UiScale.px(20), left, scroll);
        VBox.setVgrow(body, Priority.ALWAYS);

        // ---- abajo
        final Button cancel = new Button(NeoText.get("common.cancel"));
        cancel.setId("my-horde-cancel");
        cancel.getStyleClass().add("btn-secondary");
        cancel.setMinWidth(Region.USE_PREF_SIZE);
        cancel.setOnAction(e -> actions.cancel());
        save.setId("my-horde-save");
        save.getStyleClass().add("btn-primary");
        save.setMinWidth(Region.USE_PREF_SIZE);
        save.setOnAction(e -> save());
        count.getStyleClass().add("home-summary");
        count.setMinWidth(Region.USE_PREF_SIZE);
        why.getStyleClass().add("custom-warning");
        final Region gap = new Region();
        HBox.setHgrow(gap, Priority.ALWAYS);
        final HBox buttons = new HBox(12);
        buttons.setAlignment(Pos.CENTER_RIGHT);
        if (editing != null) {
            // Borrar, lejos de Guardar (principio 12).
            final Button delete = new Button(NeoText.get("custom.delete"));
            delete.setId("my-horde-delete");
            delete.getStyleClass().add("btn-danger");
            delete.setMinWidth(Region.USE_PREF_SIZE);
            delete.setOnAction(e -> actions.delete(editing));
            buttons.getChildren().add(delete);
        }
        buttons.getChildren().addAll(count, gap, why, cancel, save);

        getChildren().addAll(title, body, buttons);
        paint();
        read();
    }

    // ------------------------------------------------------------------

    /** Lee la lista fuera del hilo de interfaz y la pinta al volver. */
    private void read() {
        final int turn = ++asked;
        final String text = list.getText();
        final Thread t = new Thread(() -> {
            MyHordes.Reading r;
            List<String> s;
            try {
                r = MyHordes.reading(text);
                s = MyHordes.suggestions(r.kept(true).keySet());
            } catch (final RuntimeException e) {
                System.err.println("[horda] no se ha podido leer la lista: " + e);
                r = new MyHordes.Reading();
                s = new ArrayList<>();
            }
            final MyHordes.Reading done = r;
            final List<String> found = s;
            Platform.runLater(() -> {
                if (turn != asked) {
                    return;
                }
                final boolean first = turn == 1;
                unread = false;
                reading = done;
                suggested = found;
                // Al abrir una que se guardo CON las que juega mal, siguen dentro.
                if (first && editing != null && !done.useless.isEmpty()) {
                    skip.setSelected(false);
                }
                // Una nueva sale con las fichas de sus cartas ya puestas: con ninguna, revela una carta y ya.
                if (chosen.isEmpty() && editing == null && !done.cards.isEmpty() && !touchedTokens && !found.isEmpty()) {
                    chosen.add(found.get(0));
                }
                paint();
            });
        }, "neo-horda-lista");
        t.setDaemon(true);
        t.start();
    }

    /** Si ya ha elegido fichas a mano: entonces no se le pone ninguna. */
    private boolean touchedTokens;

    private Map<String, Integer> kept() {
        return reading.kept(!skip.isSelected());
    }

    private void paint() {
        final Map<String, Integer> kept = kept();
        if (!kept.isEmpty() && (face == null || !kept.containsKey(face))) {
            face = MyHordes.bestFace(kept.keySet());
        }
        cards.getChildren().clear();
        for (final Map.Entry<String, Integer> e : kept.entrySet()) {
            cards.getChildren().add(cardTile(e.getKey(), e.getValue()));
        }
        if (kept.isEmpty()) {
            final Label none = note("home-summary");
            none.setText(NeoText.get("horde.my.empty"));
            cards.getChildren().add(none);
        }
        final Set<String> offer = new LinkedHashSet<>(chosen);
        offer.addAll(suggested);
        tokens.getChildren().clear();
        for (final String script : offer) {
            final Region tile = tokenTile(script);
            if (tile != null) {
                tokens.getChildren().add(tile);
            }
        }
        say(unknown, reading.unknown.isEmpty() ? null : NeoText.get("horde.my.unknown", some(reading.unknown)));
        say(useless, reading.useless.isEmpty() ? null
                : NeoText.get("horde.my.useless", some(new ArrayList<>(reading.useless.keySet()))));
        skip.setVisible(!reading.useless.isEmpty());
        skip.setManaged(!reading.useless.isEmpty());
        say(lands, reading.lands == 0 ? null : NeoText.get("horde.my.lands"));
        foot();
    }

    /** Lo de abajo: cuantas lleva y si se puede guardar. */
    private void foot() {
        final int n = MyHordes.total(kept());
        count.setText(NeoText.get("horde.my.count", n, MyHordes.tokenTotal(n, chosen, share)));
        final String problem = MyHordes.problem(name.getText(), n, editing);
        why.setText(problem == null || unread ? "" : NeoText.get(problem, MyHordes.MIN_CARDS));
        save.setDisable(problem != null || unread);
        for (final Map.Entry<MyHordes.Share, Button> e : shares.entrySet()) {
            e.getValue().pseudoClassStateChanged(SELECTED, e.getKey() == share);
            e.getValue().setDisable(chosen.isEmpty());
        }
    }

    private Region cardTile(final String card, final int copies) {
        final CardNode node = new CardNode(cardWidth);
        node.setHoverEnabled(false);
        node.setCard(CardView.getCardForUi(MyHordes.card(card)));
        final Label times = new Label(String.valueOf(copies));
        times.getStyleClass().add("horde-more-badge");
        times.setMouseTransparent(true);
        times.setVisible(copies > 1);
        StackPane.setAlignment(times, Pos.TOP_RIGHT);
        final StackPane tile = tile(new StackPane(node, times), card.equals(face));
        tile.setOnMouseClicked(e -> {
            if (e.getButton() == MouseButton.PRIMARY) {
                face = card;
                for (final javafx.scene.Node other : cards.getChildren()) {
                    other.pseudoClassStateChanged(SELECTED, other == tile);
                }
            }
        });
        return tile;
    }

    private Region tokenTile(final String script) {
        final forge.item.PaperToken token = MyHordes.token(script);
        if (token == null) {
            return null;
        }
        final CardNode node = new CardNode(cardWidth);
        node.setHoverEnabled(false);
        node.setCard(CardView.getCardForUi(token));
        final StackPane tile = tile(new StackPane(node), chosen.contains(script));
        tile.setId("my-horde-token-" + script);
        tile.setOnMouseClicked(e -> {
            if (e.getButton() != MouseButton.PRIMARY) {
                return;
            }
            touchedTokens = true;
            if (!chosen.remove(script) && chosen.size() < MyHordes.MAX_TOKENS) {
                chosen.add(script);
            }
            tile.pseudoClassStateChanged(SELECTED, chosen.contains(script));
            foot();
        });
        return tile;
    }

    private static StackPane tile(final StackPane what, final boolean on) {
        what.getStyleClass().add("deck-tile");
        what.setPadding(new Insets(UiScale.px(5)));
        what.pseudoClassStateChanged(SELECTED, on);
        return what;
    }

    private void save() {
        final Map<String, Integer> kept = new LinkedHashMap<>(kept());
        if (unread || MyHordes.problem(name.getText(), MyHordes.total(kept), editing) != null) {
            return;
        }
        try {
            actions.saved(MyHordes.save(name.getText(), kept, new ArrayList<>(chosen), share, face, editing));
        } catch (final IOException e) {
            System.err.println("[horda] no se ha podido guardar: " + e);
            why.setText(NeoText.get("horde.my.failed"));
        }
    }

    // ------------------------------------------------------------------

    /** Las primeras, y cuantas mas: una lista de cuarenta nombres taparia lo demas. */
    static String some(final List<String> names) {
        final int show = 6;
        final String first = String.join(", ", names.size() <= show ? names : names.subList(0, show));
        return names.size() <= show ? first : first + "… +" + (names.size() - show);
    }

    private static void say(final Label label, final String text) {
        label.setText(text == null ? "" : text);
        label.setVisible(text != null);
        label.setManaged(text != null);
    }

    private static Label note(final String style) {
        final Label l = new Label();
        l.getStyleClass().add(style);
        l.setWrapText(true);
        l.setMinHeight(Region.USE_PREF_SIZE);
        return l;
    }

    private static Label caption(final String key) {
        final Label l = new Label(NeoText.get(key));
        l.getStyleClass().add("caption");
        return l;
    }
}
