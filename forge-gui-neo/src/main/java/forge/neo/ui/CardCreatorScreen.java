package forge.neo.ui;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;
import java.util.function.Function;

import forge.item.PaperCard;
import forge.neo.NeoText;
import forge.neo.card.CardImages;
import forge.neo.card.CardText;
import forge.neo.card.CustomFace;
import forge.neo.custom.CardDoctor;
import forge.neo.custom.CardForm;
import forge.neo.custom.CardFrame;
import forge.neo.custom.CardGuide;
import forge.neo.custom.CardHistory;
import forge.neo.custom.CardPicture;
import forge.neo.custom.CardPower;
import forge.neo.custom.CustomCard;
import forge.neo.custom.CustomCards;
import javafx.animation.PauseTransition;
import javafx.application.Platform;
import javafx.collections.FXCollections;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.control.ToggleButton;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.util.Duration;

/**
 * <b>El creador de cartas</b> (Discord, 28-12-2026). A la izquierda, las tuyas; en medio,
 * lo que se elige; a la derecha, la carta tal y como va a quedar y lo que le falta.
 *
 * <p>No se puede guardar una carta mal escrita, y siempre se dice por que
 * ({@link CardDoctor}). Las reglas, los ficheros y el motor son de {@link CustomCards}:
 * aqui solo se pinta.
 */
public final class CardCreatorScreen extends StackPane {

    /** Cuanto se espera sin tocar nada antes de redibujar la carta. */
    private static final Duration SETTLE = Duration.millis(220);

    private final Overlay overlay = new Overlay();
    private final VBox list = new VBox(4);
    private final VBox form = new VBox(UiScale.px(14));
    private final ImageView preview = new ImageView();
    private final VBox problems = new VBox(6);
    private final Button save = new Button(NeoText.get("custom.save"));
    private final Button delete = new Button(NeoText.get("custom.delete"));
    private final Label saved = new Label();
    private final PauseTransition settle = new PauseTransition(SETTLE);
    private final Runnable back;

    /** Comprobar una carta monta una partida de mentira: fuera del hilo de interfaz. */
    private final ExecutorService doctor = Executors.newSingleThreadExecutor(r -> {
        final Thread t = new Thread(r, "neo-card-doctor");
        t.setDaemon(true);
        return t;
    });
    private int asked;

    private CustomCard card = new CustomCard();
    /** La que se esta editando, o null si es nueva. */
    private CustomCards.Entry editing;
    private Image picture;
    /** Si la foto ha cambiado desde que se abrio la carta. */
    private boolean pictureChanged;
    /** El marco que ha cargado, a tamanyo de carta; null si no ha cargado ninguno. */
    private Image frame;
    private boolean frameChanged;
    private boolean dirty;
    private final CardHistory history = new CardHistory();
    private final Button undo = new Button(NeoText.get("shortcuts.action.undo"));
    /** Lo cerca que esta la foto; null si la carta no lleva. */
    private javafx.scene.control.Slider pictureZoom;
    private boolean repainting;

    public CardCreatorScreen(final Runnable back) {
        this.back = back;
        getStyleClass().addAll("table-root", "home", "card-creator");

        final Label title = new Label(NeoText.get("custom.title"));
        title.getStyleClass().add("home-title");
        final Label subtitle = new Label(NeoText.get("custom.subtitle"));
        subtitle.getStyleClass().add("home-subtitle");
        final VBox header = new VBox(4, title, subtitle);
        header.setAlignment(Pos.CENTER);
        header.setPadding(new Insets(16, 30, 10, 30));

        final Button fresh = new Button("+ " + NeoText.get("custom.new"));
        fresh.setId("custom-new");
        fresh.getStyleClass().add("btn-secondary");
        fresh.setMaxWidth(Double.MAX_VALUE);
        fresh.setOnAction(e -> leave(() -> open(new CustomCard(), null)));
        final Button from = new Button(NeoText.get("custom.from"));
        from.setId("custom-from");
        from.getStyleClass().add("btn-secondary");
        from.setMaxWidth(Double.MAX_VALUE);
        from.setWrapText(true);
        from.setTextAlignment(javafx.scene.text.TextAlignment.CENTER);
        from.setOnAction(e -> leave(this::askReal));
        final VBox left = new VBox(8, fresh, from, caption("custom.mine"), scroll(list));
        VBox.setVgrow(left.getChildren().get(3), Priority.ALWAYS);
        // El ajuste del autor: apagado, tus cartas solo van donde tu las pongas.
        final ToggleButton everywhere = new ToggleButton(NeoText.get("custom.everywhere"));
        everywhere.setId("custom-everywhere");
        everywhere.getStyleClass().add("segment");
        everywhere.setMaxWidth(Double.MAX_VALUE);
        everywhere.setWrapText(true);
        everywhere.setTextAlignment(javafx.scene.text.TextAlignment.CENTER);
        everywhere.setSelected(forge.neo.custom.CustomEverywhere.isOn());
        everywhere.setOnAction(e -> forge.neo.custom.CustomEverywhere.set(everywhere.isSelected()));
        final Label about = note(NeoText.get("custom.everywhere.note"));
        about.getStyleClass().setAll("custom-item-type");
        left.setPadding(new Insets(0, 18, 12, 30));
        left.getChildren().addAll(everywhere, about);
        left.setPrefWidth(UiScale.px(250));
        left.setMinWidth(UiScale.px(200));

        form.setPadding(new Insets(0, 16, 20, 4));
        final ScrollPane middle = scroll(form);

        preview.setPreserveRatio(true);
        preview.setSmooth(true);
        preview.setFitWidth(UiScale.px(330));
        problems.setMaxWidth(UiScale.px(330));
        moveByHand();
        final VBox right = new VBox(UiScale.px(12), preview, problems);
        right.setAlignment(Pos.TOP_CENTER);
        right.setPadding(new Insets(0, 30, 0, 18));
        final ScrollPane rightScroll = scroll(right);
        rightScroll.setPrefWidth(UiScale.px(330) + 66);
        rightScroll.setMinWidth(UiScale.px(330) + 66);
        // En una ventana baja, la carta encoge para que lo que le falta se vea.
        heightProperty().addListener((o, a, h) -> preview.setFitWidth(
                Math.max(UiScale.px(190), Math.min(UiScale.px(330), (h.doubleValue() - UiScale.px(330)) * 5 / 7))));

        save.setId("custom-save");
        save.getStyleClass().add("btn-primary");
        save.setMinWidth(Region.USE_PREF_SIZE);
        save.setOnAction(e -> save());
        delete.setId("custom-delete");
        delete.getStyleClass().add("btn-danger");
        delete.setMinWidth(Region.USE_PREF_SIZE);
        delete.setOnAction(e -> askDelete());
        saved.getStyleClass().add("custom-saved");
        final Button backButton = new Button(NeoText.get("common.back"));
        backButton.setId("custom-back");
        backButton.getStyleClass().add("btn-secondary");
        backButton.setMinWidth(Region.USE_PREF_SIZE);
        backButton.setOnAction(e -> leave(this::close));
        final Region gap = new Region();
        HBox.setHgrow(gap, Priority.ALWAYS);
        // Volver y la accion principal, abajo a la derecha; borrar, lejos (principio 12).
        undo.setId("custom-undo");
        undo.getStyleClass().add("btn-secondary");
        undo.setMinWidth(Region.USE_PREF_SIZE);
        undo.setOnAction(e -> undo());
        final HBox foot = new HBox(12, undo, delete, gap, saved, backButton, save);
        foot.setAlignment(Pos.CENTER_LEFT);
        foot.getStyleClass().add("home-footer");
        foot.setPadding(new Insets(10, 30, 14, 30));

        final BorderPane layout = new BorderPane();
        layout.setTop(header);
        layout.setLeft(left);
        layout.setCenter(middle);
        layout.setRight(rightScroll);
        layout.setBottom(foot);
        getChildren().addAll(layout, overlay);

        settle.setOnFinished(e -> refresh());
        // El vocabulario de todas las cartas se lee la primera vez: de fondo.
        doctor.submit(() -> CardDoctor.check(new CustomCard()));
        fillList();
        final List<CustomCards.Entry> all = CustomCards.all();
        // La primera que este bien: abrir por una rota asusta, y ya se avisa aparte.
        open(new CustomCard(), null);
        all.stream().filter(e -> e.paper() != null).findFirst().ifPresent(this::open);
        // Solo capturas: -Dneo.custom.open=NOMBRE, o ?NOMBRE para partir de esa carta de Magic.
        final String test = System.getProperty("neo.custom.open");
        if (test != null && test.startsWith("?")) {
            startFrom(forge.StaticData.instance().getCommonCards().getCard(test.substring(1)));
        } else if (test != null) {
            open(CustomCards.byName(test));
        }
        if (System.getProperty("neo.custom.picture") != null) {
            card.wholePicture = Boolean.getBoolean("neo.custom.whole");
            usePicture(new File(System.getProperty("neo.custom.picture")));
        }
        // Solo capturas: -Dneo.custom.frame=old|modern|full|dark, o un fichero.
        final String wanted = System.getProperty("neo.custom.frame");
        if (wanted != null && CardFrame.OURS.contains(wanted)) {
            CardFrame.use(card, wanted);
            changed();
            fillForm();
        } else if (wanted != null) {
            useFrame(new File(wanted));
        }
        // Solo capturas: -Dneo.custom.drag=DX,DY,RUEDA mueve la foto con el raton (tanto por uno de la carta).
        final String drag = System.getProperty("neo.custom.drag");
        if (drag != null) {
            final javafx.animation.PauseTransition then = new javafx.animation.PauseTransition(Duration.seconds(1));
            then.setOnFinished(e -> testDrag(drag.split(",")));
            then.play();
        }
        if (Boolean.getBoolean("neo.custom.save")) {
            save();
        }
        if ("true".equals(System.getProperty("neo.custom.ask"))) {
            Platform.runLater(this::askReal);
        }
        warnBroken();
    }

    private void close() {
        doctor.shutdownNow();
        back.run();
    }

    // ------------------------------------------------------------- las tuyas

    private void fillList() {
        list.getChildren().clear();
        for (final CustomCards.Entry e : CustomCards.all()) {
            final boolean broken = e.paper() == null;
            final Label name = new Label((e.problems.isEmpty() ? "" : "⚠ ") + e.name());
            name.getStyleClass().add("custom-item-name");
            final Label type = new Label(broken ? NeoText.get("custom.broken")
                    : e.card.advanced == null ? CardForm.typeLine(e.card) : NeoText.get("custom.byHand"));
            type.getStyleClass().add("custom-item-type");
            final VBox row = new VBox(1, name, type);
            row.getStyleClass().add("custom-item");
            row.pseudoClassStateChanged(javafx.css.PseudoClass.getPseudoClass("selected"),
                    editing != null && editing.file.equals(e.file));
            row.pseudoClassStateChanged(javafx.css.PseudoClass.getPseudoClass("broken"), broken);
            row.setOnMouseClicked(x -> leave(() -> open(e)));
            list.getChildren().add(row);
        }
        if (list.getChildren().isEmpty()) {
            list.getChildren().add(note(NeoText.get("custom.none")));
        }
    }

    private void open(final CustomCards.Entry e) {
        open(e.card.copy(), e);
    }

    /** Pone una carta en la pantalla. */
    private void open(final CustomCard c, final CustomCards.Entry entry) {
        card = c;
        editing = entry;
        picture = entry == null ? null : CustomFace.picture(entry);
        pictureChanged = false;
        frame = entry == null ? null : CustomFace.frame(entry);
        frameChanged = false;
        // Su marco cargado ya no esta (te la han pasado sin el): el de siempre.
        card = CardFrame.drawable(c, frame != null);
        dirty = false;
        history.start(card);
        undo.setDisable(true);
        saved.setText("");
        delete.setVisible(entry != null);
        fillList();
        fillForm();
        refresh();
    }

    /** Antes de irse de una carta con cambios, se pregunta: no hay forma de recuperarlos. */
    private void leave(final Runnable then) {
        if (!dirty) {
            then.run();
            return;
        }
        ask(NeoText.get("custom.unsaved.title"), NeoText.get("custom.unsaved.text"),
                List.of(NeoText.get("custom.unsaved.stay"), NeoText.get("custom.unsaved.leave")), i -> {
                    if (i == 1) {
                        dirty = false;
                        then.run();
                    }
                });
    }

    private void ask(final String title, final String text, final List<String> options, final Consumer<Integer> done) {
        overlay.setOnBackgroundClick(overlay::hide);
        overlay.show(new ConfirmDialog(title, text, options, 0, i -> {
            overlay.hide();
            if (i != null) {
                done.accept(i);
            }
        }));
    }

    /** Las que no se han podido cargar al arrancar: se dice una vez, y siguen marcadas en la lista. */
    private void warnBroken() {
        final List<String> names = CustomCards.takePending();
        if (!names.isEmpty()) {
            ask(NeoText.get("custom.pending.title"), NeoText.get("custom.pending.text", String.join("\n", names), NeoText.get("menu.custom")),
                    List.of(NeoText.get("common.accept")), i -> { });
        }
    }

    // ------------------------------------------------------------- el formulario

    private void changed() {
        touched();
        settle.playFromStart();
    }

    private void touched() {
        dirty = true;
        saved.setText("");
        history.changed(card);
        undo.setDisable(!history.canUndo());
    }

    /** Un paso atras. La foto se queda; lo demas, como estaba. */
    public void undo() {
        final CustomCard was = history.undo();
        if (was == null) {
            return;
        }
        card = was;
        dirty = true;
        saved.setText("");
        undo.setDisable(!history.canUndo());
        fillForm();
        settle.playFromStart();
    }

    private void fillForm() {
        form.getChildren().clear();
        if (card.advanced != null) {
            byHand();
            form.getChildren().add(pictureRow());
            addFrameRow();
            return;
        }
        final TextField name = field(card.name, 26, v -> card.name = v);
        name.setId("custom-name");
        name.setPromptText(NeoText.get("custom.name.hint"));
        form.getChildren().add(block("custom.name", name));

        final boolean land = card.kind.equals("Land");
        final HBox costRow = costField(card.cost, v -> card.cost = v);
        final ComboBox<String> kind = combo(CustomCard.KINDS, card.kind, k -> NeoText.get("custom.kind." + k), v -> {
            card.kind = v;
            CardForm.tidy(card);
            fillForm();
        });
        kind.setId("custom-kind");
        final ToggleButton legendary = toggle(NeoText.get("custom.legendary"), card.legendary, v -> card.legendary = v);
        final HBox types = new HBox(8, kind, legendary);
        types.setAlignment(Pos.CENTER_LEFT);
        if (card.isCreature()) {
            types.getChildren().add(toggle(NeoText.get("custom.kind.Artifact"), card.artifact, v -> card.artifact = v));
        }
        final FlowPane firsts = new FlowPane(UiScale.px(30), UiScale.px(14));
        firsts.getChildren().add(block("custom.type", types));
        if (!land) {
            firsts.getChildren().add(block("custom.cost", costRow));
        }
        form.getChildren().add(firsts);

        final TextField subs = field(card.subtypes, 18, v -> card.subtypes = v);
        subs.setId("custom-subtypes");
        subs.setPromptText(card.isCreature() ? NeoText.get("custom.subtypes.hint") : "");
        final FlowPane seconds = new FlowPane(UiScale.px(30), UiScale.px(14), block("custom.subtypes", subs));
        if (card.isCreature()) {
            final TextField p = field(card.power, 3, v -> card.power = v);
            p.setId("custom-power");
            final TextField t = field(card.toughness, 3, v -> card.toughness = v);
            final Label slash = new Label("/");
            slash.getStyleClass().add("custom-label");
            final HBox pt = new HBox(6, p, slash, t);
            pt.setAlignment(Pos.CENTER_LEFT);
            seconds.getChildren().add(block("custom.pt", pt));
        }
        form.getChildren().add(seconds);

        if (!card.isSpell()) {
            final FlowPane keys = new FlowPane(6, 6);
            for (final String k : CardPower.KEYWORDS) {
                keys.getChildren().add(toggle(CardPower.keywordName(k), card.keywords.contains(k), on -> card.keyword(k, on)));
            }
            form.getChildren().add(block("custom.keywords", keys));
        }

        final VBox effects = new VBox(8);
        for (int i = 0; i < card.powers.size(); i++) {
            effects.getChildren().add(powerRow(i));
        }
        final Button add = new Button("+ " + NeoText.get("custom.power.add"));
        add.setId("custom-power-add");
        add.getStyleClass().add("btn-secondary");
        add.setOnAction(e -> {
            CardForm.addPower(card);
            changed();
            fillForm();
        });
        effects.getChildren().add(add);
        form.getChildren().add(block("custom.powers", effects));
        form.getChildren().add(pictureRow());
            addFrameRow();

        final Button hand = new Button(NeoText.get("custom.hand"));
        hand.setId("custom-hand");
        hand.getStyleClass().add("btn-secondary");
        hand.setOnAction(e -> ask(NeoText.get("custom.hand"), NeoText.get("custom.hand.ask"),
                List.of(NeoText.get("common.cancel"), NeoText.get("custom.hand")), i -> {
                    if (i == 1) {
                        card = card.toAdvanced();
                        changed();
                        fillForm();
                    }
                }));
        form.getChildren().add(new VBox(6, hand, note(NeoText.get("custom.hand.note"))));
    }

    private Node powerRow(final int i) {
        final CardPower p = card.powers.get(i);
        final HBox row = new HBox(8);
        row.setAlignment(Pos.CENTER_LEFT);
        final ComboBox<CardPower.When> when = combo(CardPower.whenFor(card.isSpell(), card.isCreature()), p.when,
                CardPower.When::label, v -> set(i, CardForm.fix(v, p.what, p.number, p.arg, p.mana, p.tap, p.may), true));
        final ComboBox<CardPower.What> what = combo(CardForm.choices(card, p.when), p.what, CardPower.What::label,
                v -> set(i, CardForm.fix(p.when, v, p.number, p.arg, p.mana, p.tap, p.may), true));
        what.setId("custom-what-" + i);
        if (!card.isSpell()) {
            row.getChildren().add(when);
        }
        row.getChildren().add(what);
        if (p.what.hasNumber) {
            final TextField n = field(String.valueOf(p.number), 2, v -> {
                if (v.matches("\\d{1,2}") && Integer.parseInt(v) > 0) {
                    final CardPower now = card.powers.get(i);
                    set(i, new CardPower(now.when, now.what, Integer.parseInt(v), now.arg, now.mana, now.tap,
                            now.may), false);
                }
            });
            // Solo cifras: lo demas ni se escribe.
            n.setTextFormatter(new javafx.scene.control.TextFormatter<>(
                    c -> c.getControlNewText().matches("\\d{0,2}") ? c : null));
            row.getChildren().add(n);
        }
        if (!CardForm.args(p.what).isEmpty()) {
            row.getChildren().add(combo(CardForm.args(p.what), p.arg, a -> CardForm.argName(p.what, a),
                    v -> set(i, new CardPower(p.when, p.what, p.number, v, p.mana, p.tap, p.may), true)));
        }
        // Lo que cede cuando falta sitio, por igual.
        row.getChildren().forEach(n -> HBox.setHgrow(n, n instanceof ComboBox ? Priority.SOMETIMES : Priority.NEVER));
        final Button remove = new Button("✕");
        remove.getStyleClass().add("segment");
        remove.setMinWidth(Region.USE_PREF_SIZE);
        remove.setAccessibleText(NeoText.get("custom.power.remove"));
        remove.setOnAction(e -> {
            card.powers.remove(i);
            changed();
            fillForm();
        });
        final Region gap = new Region();
        HBox.setHgrow(gap, Priority.ALWAYS);
        row.getChildren().addAll(gap, remove);
        final VBox box = new VBox(8, row);
        if (p.when == CardPower.When.PAY) {
            final Label costs = new Label(NeoText.get("custom.power.cost"));
            costs.getStyleClass().add("custom-label");
            final HBox pay = new HBox(8, costs, costField(p.mana, v -> {
                final CardPower now = card.powers.get(i);
                set(i, new CardPower(now.when, now.what, now.number, now.arg, v, now.tap), false);
            }), toggle(NeoText.get("custom.power.tap"), p.tap, v -> {
                final CardPower now = card.powers.get(i);
                set(i, new CardPower(now.when, now.what, now.number, now.arg, now.mana, v), false);
            }));
            pay.setAlignment(Pos.CENTER_LEFT);
            box.getChildren().add(pay);
        } else if (p.when.isTrigger()) {
            box.getChildren().add(toggle(NeoText.get("custom.power.may"), p.may, v -> {
                final CardPower now = card.powers.get(i);
                set(i, new CardPower(now.when, now.what, now.number, now.arg, now.mana, now.tap, v), false);
            }));
        }
        box.getStyleClass().add("custom-power");
        return box;
    }

    private void set(final int i, final CardPower p, final boolean redraw) {
        card.powers.set(i, p);
        changed();
        if (redraw) {
            fillForm();
        }
    }

    /** El coste: se escribe, o se pone clicando los simbolos. */
    private HBox costField(final String value, final Consumer<String> set) {
        final TextField f = field(CardForm.shownCost(value), 9, v -> set.accept(CardForm.engineCost(v)));
        f.setPromptText("2WU");
        final HBox out = new HBox(4, f);
        out.setAlignment(Pos.CENTER_LEFT);
        for (final String s : CardForm.MANA) {
            final ImageView v = ManaIcons.view(s, UiScale.px(20));
            final Button b = new Button(v == null ? s : "", v);
            b.getStyleClass().add("custom-mana");
            b.setAccessibleText(s);
            b.setFocusTraversable(false);
            b.setOnAction(e -> f.setText(f.getText() + s));
            out.getChildren().add(b);
        }
        return out;
    }

    private void byHand() {
        final TextField name = field(card.cardName(), 26, card::rename);
        name.setId("custom-name");
        name.setPromptText(NeoText.get("custom.name.hint"));
        form.getChildren().add(block("custom.name", name));
        // El nombre va en su casilla; aqui, todo lo demas.
        final TextArea area = new TextArea(CardForm.handText(card));
        area.setId("custom-script");
        area.getStyleClass().add("custom-script");
        area.setPrefRowCount(16);
        area.setWrapText(true);
        area.textProperty().addListener((o, a, v) -> {
            CardForm.setHandText(card, v);
            if (!name.getText().trim().equals(card.cardName())) {
                name.setText(card.cardName());
            }
            changed();
        });
        final Button help = new Button("?");
        help.setId("custom-guide");
        help.getStyleClass().add("btn-secondary");
        help.setMinWidth(Region.USE_PREF_SIZE);
        help.setTooltip(new javafx.scene.control.Tooltip(NeoText.get("custom.guide")));
        help.setOnAction(e -> showGuide(area));
        final HBox head = new HBox(10, caption("custom.script"), help);
        head.setAlignment(Pos.CENTER_LEFT);
        form.getChildren().addAll(new VBox(6, head, area), note(NeoText.get("custom.script.note")));
        if ("guide".equals(System.getProperty("neo.custom.ask"))) {
            Platform.runLater(() -> showGuide(area));
        }
    }

    /** La ayuda de escribir a mano ({@link CardGuide}): lo basico, y ejemplos que se anyaden con un clic. */
    private void showGuide(final TextArea area) {
        final VBox text = new VBox(14, note(NeoText.get("custom.guide.intro")),
                guideLines("custom.guide.basics", CardGuide.BASICS), guideLines("custom.guide.effects", CardGuide.EFFECTS));
        final VBox examples = new VBox(10, guideTitle("custom.guide.examples"), note(NeoText.get("custom.guide.examples.note")));
        for (final CardGuide.Example x : CardGuide.EXAMPLES) {
            final Label says = new Label(x.text());
            says.getStyleClass().add("custom-item-name");
            says.setWrapText(true);
            says.setMinHeight(Region.USE_PREF_SIZE);
            says.setMaxWidth(Double.MAX_VALUE);
            HBox.setHgrow(says, Priority.ALWAYS);
            final Button add = new Button();
            add.getStyleClass().add("btn-secondary");
            add.setMinWidth(Region.USE_PREF_SIZE);
            final Runnable state = () -> {
                final boolean has = CardGuide.has(card, x);
                add.setText(has ? "✓ " + NeoText.get("custom.guide.added") : "+ " + NeoText.get("custom.guide.add"));
                add.setDisable(has);
            };
            state.run();
            add.setOnAction(e -> {
                CardGuide.add(card, x);
                area.setText(CardForm.handText(card));
                state.run();
            });
            final HBox top = new HBox(12, says, add);
            top.setAlignment(Pos.CENTER_LEFT);
            final VBox row = new VBox(6, top, code(String.join("\n", x.lines())));
            row.getStyleClass().add("custom-power");
            examples.getChildren().add(row);
        }
        final Button full = new Button(NeoText.get("custom.guide.full"));
        full.setId("custom-guide-full");
        full.getStyleClass().add("btn-secondary");
        full.setOnAction(e -> {
            try {
                forge.gui.GuiBase.getInterface().browseToUrl(CardGuide.FULL);
            } catch (final IOException | java.net.URISyntaxException x) {
                System.err.println("[neo] no se pudo abrir la guia: " + x);
            }
        });
        text.getChildren().addAll(examples, guideTitle("custom.guide.more"), note(NeoText.get("custom.guide.real")), full);
        text.setPadding(new Insets(0, 12, 4, 0));

        final Label title = new Label(NeoText.get("custom.guide"));
        title.getStyleClass().add("dialog-title");
        final Button close = new Button(NeoText.get("common.close"));
        close.setId("custom-guide-close");
        close.getStyleClass().add("btn-primary");
        close.setOnAction(e -> overlay.hide());
        final HBox foot = new HBox(close);
        foot.setAlignment(Pos.CENTER_RIGHT);
        final ScrollPane body = scroll(text);
        VBox.setVgrow(body, Priority.ALWAYS);
        final VBox box = new VBox(12, title, body, foot);
        box.getStyleClass().add("dialog");
        box.setPadding(new Insets(18));
        box.setMaxSize(UiScale.px(780), Math.max(UiScale.px(320), getHeight() * 0.86));
        overlay.setOnBackgroundClick(overlay::hide);
        overlay.show(box);
    }

    private static Label guideTitle(final String key) {
        final Label l = new Label(NeoText.get(key));
        l.getStyleClass().add("custom-guide-title");
        l.setWrapText(true);
        return l;
    }

    private static Node guideLines(final String title, final List<CardGuide.Line> lines) {
        final javafx.scene.layout.GridPane grid = new javafx.scene.layout.GridPane();
        grid.setHgap(16);
        grid.setVgap(8);
        final javafx.scene.layout.ColumnConstraints left = new javafx.scene.layout.ColumnConstraints();
        left.setPercentWidth(38);
        final javafx.scene.layout.ColumnConstraints right = new javafx.scene.layout.ColumnConstraints();
        right.setPercentWidth(62);
        grid.getColumnConstraints().addAll(left, right);
        for (int i = 0; i < lines.size(); i++) {
            grid.addRow(i, code(lines.get(i).code), note(lines.get(i).text()));
        }
        return new VBox(8, guideTitle(title), grid);
    }

    private static Label code(final String s) {
        final Label l = new Label(s);
        l.getStyleClass().add("custom-code");
        l.setWrapText(true);
        l.setMinHeight(Region.USE_PREF_SIZE);
        // El guion se lee de izquierda a derecha tambien en arabe.
        l.setNodeOrientation(javafx.geometry.NodeOrientation.LEFT_TO_RIGHT);
        return l;
    }

    // ------------------------------------------------------------- que trozo de la foto se ve

    /** La foto se arrastra sobre la propia carta, y la rueda la acerca ({@link CardPicture}). */
    private void moveByHand() {
        final double[] last = new double[2];
        final boolean[] moving = new boolean[1];
        preview.setPickOnBounds(true);
        preview.setOnMouseMoved(e -> preview.setCursor(overPicture(e.getX(), e.getY())
                ? javafx.scene.Cursor.OPEN_HAND : javafx.scene.Cursor.DEFAULT));
        preview.setOnMousePressed(e -> {
            moving[0] = e.getButton() == javafx.scene.input.MouseButton.PRIMARY && overPicture(e.getX(), e.getY());
            last[0] = e.getX();
            last[1] = e.getY();
        });
        preview.setOnMouseDragged(e -> {
            if (!moving[0] || picture == null) {
                return;
            }
            preview.setCursor(javafx.scene.Cursor.CLOSED_HAND);
            final javafx.geometry.Rectangle2D area = CustomFace.pictureArea(card);
            final javafx.geometry.Bounds b = preview.getBoundsInLocal();
            CardPicture.drag(card, picture.getWidth(), picture.getHeight(),
                    (e.getX() - last[0]) / (b.getWidth() * area.getWidth()),
                    (e.getY() - last[1]) / (b.getHeight() * area.getHeight()));
            last[0] = e.getX();
            last[1] = e.getY();
            pictureMoved();
            e.consume();
        });
        preview.setOnMouseReleased(e -> moving[0] = false);
        preview.setOnScroll(e -> {
            if (overPicture(e.getX(), e.getY()) && e.getDeltaY() != 0) {
                zoomPicture(card.pictureZoom * (e.getDeltaY() > 0 ? 1.1 : 1 / 1.1));
                e.consume();
            }
        });
    }

    private void testDrag(final String[] by) {
        final javafx.geometry.Bounds b = preview.getBoundsInLocal();
        // Los eventos van en coordenadas de la escena.
        final javafx.geometry.Point2D at = preview.localToScene(b.getWidth() / 2, b.getHeight() * 0.3);
        final double x = at.getX();
        final double y = at.getY();
        for (int i = 0; i < Integer.parseInt(by[2]); i++) {
            preview.fireEvent(new javafx.scene.input.ScrollEvent(javafx.scene.input.ScrollEvent.SCROLL, x, y, 0, 0,
                    false, false, false, false, false, false, 0, 40, 0, 40,
                    javafx.scene.input.ScrollEvent.HorizontalTextScrollUnits.NONE, 0,
                    javafx.scene.input.ScrollEvent.VerticalTextScrollUnits.NONE, 0, 0, null));
        }
        for (int i = 0; i <= 11; i++) {
            final double k = Math.min(1, i / 10.0);
            preview.fireEvent(new javafx.scene.input.MouseEvent(i == 0 ? javafx.scene.input.MouseEvent.MOUSE_PRESSED
                    : i == 11 ? javafx.scene.input.MouseEvent.MOUSE_RELEASED : javafx.scene.input.MouseEvent.MOUSE_DRAGGED,
                    x + k * Double.parseDouble(by[0]) * b.getWidth(), y + k * Double.parseDouble(by[1]) * b.getHeight(), 0, 0,
                    javafx.scene.input.MouseButton.PRIMARY, 1, false, false, false, false, true, false, false, false, false,
                    false, null));
        }
        if (Boolean.getBoolean("neo.custom.save")) {
            save();
        }
    }

    private boolean overPicture(final double x, final double y) {
        final javafx.geometry.Bounds b = preview.getBoundsInLocal();
        return picture != null && b.getWidth() > 0
                && CustomFace.pictureArea(card).contains(x / b.getWidth(), y / b.getHeight());
    }

    /** Publico para la prueba de la pantalla. */
    public void zoomPicture(final double zoom) {
        CardPicture.zoom(card, picture.getWidth(), picture.getHeight(), zoom);
        pictureMoved();
    }

    /** Solo se repinta la carta, una vez por fotograma: mover la foto no puede estropear lo escrito. */
    private void pictureMoved() {
        touched();
        if (pictureZoom != null && pictureZoom.getValue() != card.pictureZoom) {
            pictureZoom.setValue(card.pictureZoom);
        }
        if (!repainting) {
            repainting = true;
            Platform.runLater(() -> {
                repainting = false;
                paint();
            });
        }
    }

    private Node pictureMover() {
        pictureZoom = new javafx.scene.control.Slider(1, CardPicture.MAX_ZOOM, card.pictureZoom);
        pictureZoom.setId("custom-picture-zoom");
        pictureZoom.setPrefWidth(UiScale.px(190));
        pictureZoom.valueProperty().addListener((o, a, v) -> {
            if (picture != null && Math.abs(v.doubleValue() - card.pictureZoom) > 0.0001) {
                zoomPicture(v.doubleValue());
            }
        });
        final Label zoom = new Label(NeoText.get("custom.picture.zoom"));
        zoom.getStyleClass().add("custom-label");
        zoom.setMinWidth(Region.USE_PREF_SIZE);
        final Button reset = new Button(NeoText.get("custom.picture.reset"));
        reset.setId("custom-picture-reset");
        reset.getStyleClass().add("btn-secondary");
        reset.setMinWidth(Region.USE_PREF_SIZE);
        reset.setOnAction(e -> {
            CardPicture.reset(card);
            pictureMoved();
        });
        final HBox row = new HBox(8, zoom, pictureZoom, reset);
        row.setAlignment(Pos.CENTER_LEFT);
        return new VBox(6, row, note(NeoText.get("custom.picture.move")));
    }

    private Node pictureRow() {
        final Button pick = new Button(NeoText.get(picture == null ? "custom.picture.add" : "custom.picture.change"));
        pick.setId("custom-picture");
        pick.getStyleClass().add("btn-secondary");
        pick.setOnAction(e -> pickPicture());
        final HBox row = new HBox(8, pick);
        row.setAlignment(Pos.CENTER_LEFT);
        if (picture != null) {
            row.getChildren().add(toggle(NeoText.get("custom.picture.whole"), card.wholePicture, v -> {
                card.wholePicture = v;
                // Con la carta entera no hay marco que elegir.
                Platform.runLater(this::fillForm);
            }));
            final Button none = new Button(NeoText.get("custom.picture.remove"));
            none.getStyleClass().add("btn-secondary");
            none.setOnAction(e -> {
                picture = null;
                card.wholePicture = false;
                CardPicture.reset(card);
                pictureChanged = true;
                changed();
                fillForm();
            });
            row.getChildren().add(none);
        }
        return block("custom.picture", picture == null ? row : new VBox(10, row, pictureMover()));
    }

    private void pickPicture() {
        final File f = chooseImage("custom.picture");
        if (f != null) {
            usePicture(f);
        }
    }

    private File chooseImage(final String title) {
        final javafx.stage.FileChooser fc = new javafx.stage.FileChooser();
        fc.setTitle(NeoText.get(title));
        fc.getExtensionFilters().add(new javafx.stage.FileChooser.ExtensionFilter("JPG / PNG", "*.jpg", "*.jpeg", "*.png"));
        return fc.showOpenDialog(getScene() == null ? null : getScene().getWindow());
    }

    /** El marco: uno de los nuestros o el que cargue (hugorocha8618, Discord, 31-12-2026). */
    private void addFrameRow() {
        if (card.wholePicture && picture != null) {
            return;
        }
        final FlowPane row = new FlowPane(6, 6);
        final List<String> all = new ArrayList<>(CardFrame.OURS);
        if (frame != null) {
            all.add(CardFrame.OWN);
        }
        for (final String f : all) {
            final Button b = new Button(CardFrame.label(f));
            b.setId("custom-frame-" + (f.isEmpty() ? "standard" : f));
            b.getStyleClass().add("segment");
            b.setMinWidth(Region.USE_PREF_SIZE);
            b.pseudoClassStateChanged(javafx.css.PseudoClass.getPseudoClass("selected"), f.equals(card.frame));
            b.setOnAction(e -> {
                if (f.equals(CardFrame.OWN)) {
                    CardFrame.useOwn(card, CustomFace.pixels(frame));
                } else {
                    CardFrame.use(card, f);
                }
                changed();
                fillForm();
            });
            row.getChildren().add(b);
        }
        final Button load = new Button(NeoText.get("custom.frame.load"));
        load.setId("custom-frame-load");
        load.getStyleClass().add("btn-secondary");
        load.setMinWidth(Region.USE_PREF_SIZE);
        load.setOnAction(e -> {
            final File f = chooseImage("custom.frame.load");
            if (f != null) {
                useFrame(f);
            }
        });
        row.getChildren().add(load);
        form.getChildren().add(block("custom.frame", new VBox(6, row, note(NeoText.get("custom.frame.note")))));
    }

    /** Pone ese fichero de marco. */
    public void useFrame(final File f) {
        final Image img = upright(new Image(f.toURI().toString(), 2000, 2000, true, true, false), f);
        if (img.isError() || img.getWidth() < 1) {
            ask(NeoText.get("custom.frame"), NeoText.get("custom.picture.failed"), List.of(NeoText.get("common.accept")), i -> { });
            return;
        }
        frame = CustomFace.frame(img);
        frameChanged = true;
        CardFrame.useOwn(card, CustomFace.pixels(frame));
        changed();
        fillForm();
    }

    /** Pone esa foto. Una de movil de 48 megapixeles se lee ya reducida. */
    public void usePicture(final File f) {
        final Image img = upright(new Image(f.toURI().toString(), 1344, 1344, true, true, false), f);
        if (img.isError() || img.getWidth() < 1) {
            ask(NeoText.get("custom.picture"), NeoText.get("custom.picture.failed"), List.of(NeoText.get("common.accept")), i -> { });
            return;
        }
        picture = img;
        CardPicture.reset(card);
        pictureChanged = true;
        changed();
        fillForm();
    }

    /** Una foto de movil hecha de pie viene tumbada, con el giro apuntado aparte. */
    private static Image upright(final Image img, final File f) {
        final int turn;
        try {
            turn = img.isError() ? 0 : forge.neo.card.PhotoTurn.degrees(java.nio.file.Files.readAllBytes(f.toPath()));
        } catch (final IOException e) {
            return img;
        }
        if (turn == 0) {
            return img;
        }
        final ImageView v = new ImageView(img);
        v.setRotate(turn);
        return v.snapshot(null, null);
    }

    // ------------------------------------------------------------- la carta y lo que le falta

    private void paint() {
        try {
            preview.setImage(CustomFace.render(card, picture, frame));
        } catch (final RuntimeException e) {
            System.err.println("[neo] vista previa: " + e);
        }
    }

    private void refresh() {
        paint();
        final int mine = ++asked;
        final CustomCard copy = card.copy();
        final String before = editing == null ? null : editing.name();
        if (!doctor.isShutdown()) {
            doctor.submit(() -> {
                final List<CardDoctor.Problem> found = new ArrayList<>();
                try {
                    found.addAll(CardForm.check(copy, before));
                } catch (final RuntimeException e) {
                    e.printStackTrace();
                }
                Platform.runLater(() -> {
                    if (mine == asked) {
                        show(found);
                    }
                });
            });
        }
    }

    private void show(final List<CardDoctor.Problem> found) {
        problems.getChildren().clear();
        final boolean ok = CardDoctor.canSave(found);
        if (ok) {
            problems.getChildren().add(line("✓ " + NeoText.get("custom.ready"), "custom-ok"));
        } else {
            problems.getChildren().add(line(NeoText.get("custom.notReady"), "custom-error"));
        }
        for (final CardDoctor.Problem p : found) {
            problems.getChildren().add(line((p.error ? "• " : "⚠ ") + p.text(), p.error ? "custom-problem" : "custom-warning"));
        }
        save.setDisable(!ok);
    }

    private void save() {
        final List<CardDoctor.Problem> found;
        try {
            found = CustomCards.save(card, editing);
        } catch (final IOException e) {
            ask(NeoText.get("custom.save"), NeoText.get("custom.save.failed", e.getMessage()),
                    List.of(NeoText.get("common.accept")), i -> { });
            return;
        }
        if (!CardDoctor.canSave(found)) {
            show(found);
            return;
        }
        final CustomCards.Entry now = CustomCards.byName(card.cardName());
        if (pictureChanged) {
            CustomFace.savePicture(now, picture);
        }
        if (frameChanged) {
            CustomFace.saveFrame(now, frame);
        }
        CardImages.customChanged(now);
        open(now);
        saved.setText(NeoText.get("custom.saved"));
    }

    private void askDelete() {
        if (editing == null) {
            return;
        }
        final CustomCards.Entry e = editing;
        final List<String> decks = CustomCards.decksWith(e.paper());
        ask(NeoText.get("custom.delete.title", e.name()), decks.isEmpty() ? NeoText.get("custom.delete.text")
                        : NeoText.get("custom.delete.decks", String.join("\n", decks)),
                List.of(NeoText.get("common.cancel"), NeoText.get("custom.delete")), i -> {
                    if (i == 1 && CustomCards.delete(e)) {
                        final List<CustomCards.Entry> left = CustomCards.all();
                        if (left.isEmpty()) {
                            open(new CustomCard(), null);
                        } else {
                            open(left.get(0));
                        }
                    }
                });
    }

    // ------------------------------------------------------------- partir de una que existe

    private void askReal() {
        final TextField query = new TextField();
        query.setId("custom-from-query");
        query.getStyleClass().add("deck-search");
        query.setPromptText(NeoText.get("custom.from.hint"));
        final VBox found = new VBox(3);
        found.setMinHeight(UiScale.px(330));
        query.textProperty().addListener((o, a, v) -> {
            found.getChildren().clear();
            for (final PaperCard c : CardForm.search(v, 10)) {
                final Button b = new Button(CardText.nameOf(c) + "   ·   " + c.getRules().getType());
                b.getStyleClass().add("segment");
                b.setMaxWidth(Double.MAX_VALUE);
                b.setAlignment(Pos.CENTER_LEFT);
                b.setOnAction(e -> {
                    overlay.hide();
                    startFrom(c);
                });
                found.getChildren().add(b);
            }
        });
        final Label title = new Label(NeoText.get("custom.from"));
        title.getStyleClass().add("dialog-title");
        final Button cancel = new Button(NeoText.get("common.cancel"));
        cancel.getStyleClass().add("btn-secondary");
        cancel.setOnAction(e -> overlay.hide());
        final HBox foot = new HBox(cancel);
        foot.setAlignment(Pos.CENTER_RIGHT);
        final VBox box = new VBox(12, title, note(NeoText.get("custom.from.note")), query, found, foot);
        box.getStyleClass().add("dialog");
        box.setPadding(new Insets(18));
        box.setMaxSize(UiScale.px(560), Region.USE_PREF_SIZE);
        overlay.setOnBackgroundClick(overlay::hide);
        overlay.show(box);
        Platform.runLater(query::requestFocus);
        query.setText(System.getProperty("neo.custom.query", ""));
    }

    /** Una carta nueva a partir de esa. */
    public void startFrom(final PaperCard real) {
        final CustomCard c = CardForm.startFrom(real);
        if (c == null) {
            ask(NeoText.get("custom.from"), NeoText.get("custom.from.no", CardText.nameOf(real)),
                    List.of(NeoText.get("common.accept")), i -> { });
            return;
        }
        open(c, null);
        dirty = true;
    }

    // ------------------------------------------------------------- piezas

    private TextField field(final String value, final int columns, final Consumer<String> set) {
        final TextField f = new TextField(value);
        f.getStyleClass().add("deck-search");
        f.setPrefColumnCount(columns);
        f.setMinWidth(Region.USE_PREF_SIZE);
        f.setMaxWidth(Region.USE_PREF_SIZE);
        f.textProperty().addListener((o, a, v) -> {
            set.accept(v);
            changed();
        });
        return f;
    }

    private ToggleButton toggle(final String text, final boolean on, final Consumer<Boolean> set) {
        final ToggleButton b = new ToggleButton(text);
        b.getStyleClass().add("segment");
        b.setSelected(on);
        b.setMinWidth(Region.USE_PREF_SIZE);
        b.setOnAction(e -> {
            set.accept(b.isSelected());
            changed();
        });
        return b;
    }

    private <T> ComboBox<T> combo(final List<T> all, final T value, final Function<T, String> label, final Consumer<T> set) {
        final ComboBox<T> box = new ComboBox<>(FXCollections.observableArrayList(all));
        box.getStyleClass().add("team-combo");
        box.setVisibleRowCount(14);
        box.setCellFactory(l -> cell(label));
        box.setButtonCell(cell(label));
        box.setValue(value);
        // En una ventana estrecha encogen ellos, no el formulario.
        box.setMinWidth(UiScale.px(90));
        box.setMaxWidth(UiScale.px(280));
        box.valueProperty().addListener((o, a, v) -> {
            if (v != null) {
                // Rehacer el formulario desde dentro del propio desplegable lo deja a medias.
                Platform.runLater(() -> {
                    set.accept(v);
                    changed();
                });
            }
        });
        return box;
    }

    private static <T> ListCell<T> cell(final Function<T, String> label) {
        return new ListCell<>() {
            @Override
            protected void updateItem(final T item, final boolean empty) {
                super.updateItem(item, empty);
                setText(empty || item == null ? null : label.apply(item));
            }
        };
    }

    private static VBox block(final String key, final Node content) {
        return new VBox(6, caption(key), content);
    }

    private static Label caption(final String key) {
        final Label l = new Label(NeoText.get(key));
        l.getStyleClass().add("caption");
        return l;
    }

    private static Label note(final String text) {
        final Label l = new Label(text);
        l.getStyleClass().add("home-summary");
        l.setWrapText(true);
        l.setMinHeight(Region.USE_PREF_SIZE);
        return l;
    }

    private static Label line(final String text, final String style) {
        final Label l = new Label(text);
        l.getStyleClass().add(style);
        l.setWrapText(true);
        l.setMinHeight(Region.USE_PREF_SIZE);
        return l;
    }

    private static ScrollPane scroll(final Node content) {
        final ScrollPane s = new ScrollPane(content);
        s.setFitToWidth(true);
        s.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        s.getStyleClass().add("dialog-scroll");
        return s;
    }
}
