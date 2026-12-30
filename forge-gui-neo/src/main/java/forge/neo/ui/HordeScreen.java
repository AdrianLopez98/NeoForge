package forge.neo.ui;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Function;

import forge.deck.Deck;
import forge.game.card.CardView;
import forge.item.PaperCard;
import forge.neo.NeoSettings;
import forge.neo.NeoText;
import forge.neo.card.CardNode;
import forge.neo.horde.Horde;
import forge.neo.horde.HordeBattle;
import forge.neo.horde.MyHordes;
import forge.neo.match.NeoFormat;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.MenuButton;
import javafx.scene.control.MenuItem;
import javafx.scene.control.ScrollPane;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.text.TextAlignment;

/**
 * Montar una partida contra la Horda: cual, con que mazo, como de dificil y como
 * de larga. Las reglas van escritas aqui porque es un formato que casi nadie ha
 * jugado y en la mesa no hay donde leerlas.
 *
 * <p>Todo lo elegido se recuerda, con claves propias ({@code horde.*}): no toca
 * ningun ajuste de los demas modos.
 */
public class HordeScreen extends StackPane {

    /** Que puede hacer el jugador desde aqui. */
    public interface Actions {
        /** @param allies el mazo de cada aliado IA; null en los que van al azar */
        void start(Horde horde, HordeBattle.Level level, HordeBattle.Size size, HordeBattle.Life life,
                   NeoFormat format, Deck deck, List<Deck> allies);

        void back();
    }

    private static final String KEY_HORDE = "horde.id";
    private static final String KEY_LEVEL = "horde.level";
    private static final String KEY_SIZE = "horde.size";
    private static final String KEY_LIFE = "horde.life";
    private static final String KEY_FORMAT = "horde.format";
    private static final String KEY_DECK = "horde.deck.";
    private static final String KEY_ALLIES = "horde.allies";
    /** El mazo del aliado N en ese formato: {@code horde.ally.N.FORMATO}; vacio es al azar. */
    private static final String KEY_ALLY = "horde.ally.";

    private final Overlay overlay = new Overlay();
    private final Button deckButton = new Button();
    private final Button startButton = new Button(NeoText.get("horde.start"));
    private final MenuButton formatButton = new MenuButton();
    /** Lo que cambia con lo elegido, y debajo lo que no: dificultad, tamanyo y la carta de la zona de mando. */
    private final Label rules = explanation();
    private final FlowPane hordes = new FlowPane(UiScale.px(6), UiScale.px(6));
    /**
     * Una fila por aliado: quien es y con que mazo juega. Ana, 21-12-2026: con
     * los botones sueltos ("Mazo al azar", "Mazo al azar") no se sabia de quien
     * era cada uno.
     */
    private final VBox allyDecks = new VBox(4);
    private final List<HBox> allyRows = new ArrayList<>();
    private final List<Button> allyButtons = new ArrayList<>();
    private final Map<HordeBattle.Size, Button> sizeButtons = new EnumMap<>(HordeBattle.Size.class);
    private double hordeWidth;

    private Horde horde;
    private HordeBattle.Level level;
    private HordeBattle.Size size;
    private HordeBattle.Life life;
    private NeoFormat format;
    private Deck chosen;
    /** Cuantos aliados IA: de fabrica ninguno, que la dificultad esta medida para uno. */
    private int allies;
    /** El mazo elegido para cada aliado en este formato; null es al azar. */
    private final Deck[] allyChoice = new Deck[HordeBattle.MAX_ALLIES];

    public HordeScreen(final double tileWidth, final Actions actions) {
        getStyleClass().addAll("table-root", "home");

        horde = Horde.byId(NeoSettings.get(KEY_HORDE, ""));
        level = saved(KEY_LEVEL, HordeBattle.Level.values(), HordeBattle.Level.NORMAL);
        size = saved(KEY_SIZE, HordeBattle.Size.values(), HordeBattle.Size.SHORT);
        life = saved(KEY_LIFE, HordeBattle.Life.values(), HordeBattle.Life.FORTY);
        format = saved(KEY_FORMAT, HordeBattle.formats().toArray(new NeoFormat[0]), NeoFormat.COMMANDER);
        chosen = rememberedDeck();
        allies = Math.max(0, Math.min(HordeBattle.MAX_ALLIES, NeoSettings.getInt(KEY_ALLIES, 0)));
        rememberAllies();

        final Label title = new Label(NeoText.get("horde.title"));
        title.getStyleClass().add("home-title");
        final Label subtitle = new Label(NeoText.get("horde.subtitle"));
        subtitle.getStyleClass().add("home-subtitle");
        final VBox header = new VBox(6, title, subtitle);
        header.setAlignment(Pos.CENTER);
        header.setPadding(new Insets(24, 30, 10, 30));

        // Discord, 20-12-2026: "I had 5 turns?" y "is the horde playing with a
        // commander?". Las dos dudas se contestan aqui, antes de jugar.
        final Label aboutLevel = explanation();
        aboutLevel.setText(NeoText.get("horde.rules.level", HordeBattle.Level.EASY.setupTurns,
                HordeBattle.Level.NORMAL.setupTurns, HordeBattle.Level.HARD.setupTurns));
        final Label aboutSize = explanation();
        aboutSize.setText(NeoText.get("horde.rules.size"));
        final Label aboutCard = explanation();
        aboutCard.setText(NeoText.get("horde.rules.card"));
        final Label aboutAllies = explanation();
        aboutAllies.setText(NeoText.get("horde.rules.allies"));
        final VBox about = new VBox(UiScale.px(10), rules, aboutLevel, aboutSize, aboutAllies, aboutCard);
        about.setId("horde-rules");
        // Alineado al borde, no centrado: son varios parrafos que se leen seguidos.
        about.setMaxWidth(UiScale.px(900));

        final FlowPane options = new FlowPane(UiScale.px(36), UiScale.px(14), deckChoice(), allyChoice(),
                segments("horde.level", HordeBattle.Level.values(), level,
                        l -> NeoText.get("horde.level." + l.name(), l.setupTurns), l -> {
                            level = l;
                            NeoSettings.set(KEY_LEVEL, l.name());
                            refresh();
                        }),
                segments("horde.size", HordeBattle.Size.values(), size,
                        s -> NeoText.get("horde.size." + s.name(), s.cards), s -> {
                            size = s;
                            NeoSettings.set(KEY_SIZE, s.name());
                            refresh();
                        }),
                segments("horde.life", HordeBattle.Life.values(), life,
                        v -> NeoText.get("horde.life." + v.name(), v.points), v -> {
                            life = v;
                            NeoSettings.set(KEY_LIFE, v.name());
                            refresh();
                        }));
        options.setAlignment(Pos.CENTER);
        // Los titulos en linea aunque la columna de aliados crezca hacia abajo.
        options.setRowValignment(javafx.geometry.VPos.TOP);
        // El tamanyo dice las cartas de verdad, que crecen con los aliados.
        for (final HordeBattle.Size s : HordeBattle.Size.values()) {
            final javafx.scene.Node b = options.lookup("#horde-size-" + s.name());
            if (b instanceof Button) {
                sizeButtons.put(s, (Button) b);
            }
        }

        // Las nueve y «Mas hordas» en UNA fila siempre que se pueda: en dos, el mazo y la
        // dificultad se quedaban por debajo de la ventana (principio 3).
        hordes.setAlignment(Pos.CENTER);
        widthProperty().addListener((o, was, now) -> layHordes(tileWidth, now.doubleValue()));

        final VBox centre = new VBox(UiScale.px(22), hordes, options, about);
        centre.setAlignment(Pos.TOP_CENTER);
        centre.setPadding(new Insets(10, 30, 16, 30));
        final ScrollPane scroll = new ScrollPane(centre);
        scroll.setFitToWidth(true);
        scroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        scroll.getStyleClass().add("dialog-scroll");

        startButton.setId("horde-start");
        startButton.getStyleClass().add("btn-primary");
        startButton.setMinWidth(Region.USE_PREF_SIZE);
        startButton.setOnAction(e -> {
            if (chosen != null) {
                NeoSettings.save();
                final List<Deck> mates = new ArrayList<>();
                for (int i = 0; i < allies; i++) {
                    mates.add(allyChoice[i]);
                }
                actions.start(horde, level, size, life, format, chosen, mates);
            }
        });
        final Button back = new Button(NeoText.get("common.back"));
        back.getStyleClass().add("btn-secondary");
        back.setMinWidth(Region.USE_PREF_SIZE);
        back.setOnAction(e -> {
            NeoSettings.save();
            actions.back();
        });
        // Volver, abajo a la derecha y junto a la accion principal (principio 12).
        final HBox buttons = new HBox(12, back, startButton);
        buttons.setAlignment(Pos.CENTER_RIGHT);
        buttons.setPadding(new Insets(10, 30, 26, 30));

        final BorderPane layout = new BorderPane();
        layout.setTop(header);
        layout.setCenter(scroll);
        layout.setBottom(buttons);
        getChildren().addAll(layout, overlay);

        CardZoom.install(this);
        refresh();
    }

    // ------------------------------------------------------------------
    //  Que horda
    // ------------------------------------------------------------------

    private void layHordes(final double tileWidth, final double room) {
        final double each = (room - 90) / (Horde.all().size() + 1) - UiScale.px(6) - 26;
        final double width = Math.floor(Math.max(UiScale.px(74), Math.min(tileWidth, each)));
        if (Math.abs(width - hordeWidth) < 2) {
            return;
        }
        hordeWidth = width;
        fillHordes();
    }

    /** La fila: las nueve de siempre y la que abre las demas. */
    private void fillHordes() {
        hordes.getChildren().clear();
        for (final Horde h : Horde.all()) {
            hordes.getChildren().add(pickable(tile(h, hordeWidth), h, () -> { }));
        }
        hordes.getChildren().add(moreTile());
    }

    /** Que al clicarla se elija esa horda. */
    private VBox pickable(final VBox tile, final Horde h, final Runnable after) {
        tile.pseudoClassStateChanged(SELECTED, h == horde);
        tile.setOnMouseClicked(e -> {
            if (e.getButton() == javafx.scene.input.MouseButton.PRIMARY) {
                horde = h;
                NeoSettings.set(KEY_HORDE, h.getId());
                fillHordes();
                after.run();
            }
        });
        return tile;
    }

    /**
     * La decima casilla. Las otras hordas son veintiseis: en la fila no caben
     * sin encoger las nueve ni bajar el mazo y la dificultad de la ventana, asi
     * que van detras de esta. Si la elegida es una de ellas, la ensenya.
     */
    private VBox moreTile() {
        final boolean here = !Horde.all().contains(horde);
        final VBox tile;
        if (here) {
            tile = tile(horde, hordeWidth);
        } else {
            final Label plus = new Label("+");
            plus.getStyleClass().add("horde-more-plus");
            final StackPane cover = new StackPane(plus);
            cover.getStyleClass().add("horde-more-cover");
            // La proporcion de una carta, como las de al lado.
            cover.setMinSize(hordeWidth, hordeWidth * 7 / 5);
            cover.setMaxSize(hordeWidth, hordeWidth * 7 / 5);
            tile = tileOf(cover, NeoText.get("horde.more"), hordeWidth);
        }
        if (here) {
            // Una chapa encima de la carta, no otra linea debajo: con ella la
            // casilla crecia y al elegir una bajaba todo lo de abajo.
            final Label more = new Label("+");
            more.getStyleClass().add("horde-more-badge");
            more.setMouseTransparent(true);
            final Region cover = (Region) tile.getChildren().remove(0);
            final StackPane stack = new StackPane(cover, more);
            StackPane.setAlignment(more, Pos.TOP_RIGHT);
            tile.getChildren().add(0, stack);
        }
        tile.setId("horde-more");
        tile.pseudoClassStateChanged(SELECTED, here);
        tile.setOnMouseClicked(e -> {
            if (e.getButton() == javafx.scene.input.MouseButton.PRIMARY) {
                showMore();
            }
        });
        return tile;
    }

    /** Las demas hordas: las de un tipo de criatura, nuevas en cada partida, y las de jugadores. */
    public void showMore() {
        // Diez por fila: dos filas de criaturas y una de jugadores, sin bajar.
        final double width = UiScale.px(80);
        final FlowPane tribes = new FlowPane(UiScale.px(8), UiScale.px(8));
        for (final Horde h : Horde.tribes()) {
            tribes.getChildren().add(pickable(tile(h, width), h, overlay::hide));
        }
        final FlowPane community = new FlowPane(UiScale.px(8), UiScale.px(8));
        for (final Horde h : Horde.community()) {
            final VBox tile = tile(h, width);
            tile.getChildren().add(small(NeoText.get("horde.by", h.getAuthor()), width));
            community.getChildren().add(pickable(tile, h, overlay::hide));
        }
        final Label note = new Label(NeoText.get("horde.more.tribes.note"));
        note.getStyleClass().add("home-summary");
        note.setWrapText(true);
        // Las tuyas, las primeras: vas a esta pantalla a por ellas (Ana, 29-12-2026).
        final FlowPane own = new FlowPane(UiScale.px(8), UiScale.px(8));
        for (final Horde h : MyHordes.list()) {
            final VBox tile = pickable(tile(h, width), h, overlay::hide);
            final Button edit = new Button(NeoText.get("horde.my.edit"));
            edit.setId("my-horde-edit");
            edit.getStyleClass().add("segment");
            edit.setMinWidth(Region.USE_PREF_SIZE);
            edit.setOnAction(e -> editMine(h));
            // El boton no elige la horda, y su click no llega a la casilla.
            edit.addEventHandler(javafx.scene.input.MouseEvent.MOUSE_CLICKED, javafx.event.Event::consume);
            tile.getChildren().add(edit);
            own.getChildren().add(tile);
        }
        final Label plus = new Label("+");
        plus.getStyleClass().add("horde-more-plus");
        final StackPane newCover = new StackPane(plus);
        newCover.getStyleClass().add("horde-more-cover");
        newCover.setMinSize(width, width * 7 / 5);
        newCover.setMaxSize(width, width * 7 / 5);
        final VBox make = tileOf(newCover, NeoText.get("horde.my.new"), width);
        make.setId("my-horde-new");
        make.setOnMouseClicked(e -> {
            if (e.getButton() == javafx.scene.input.MouseButton.PRIMARY) {
                editMine(null);
            }
        });
        own.getChildren().add(make);
        final VBox lists = new VBox(UiScale.px(8), caption("horde.my"), own, caption("horde.more.tribes"), note, tribes,
                caption("horde.more.players"), community);
        lists.setPadding(new Insets(0, 14, 0, 0));
        final ScrollPane scroll = new ScrollPane(lists);
        scroll.setFitToWidth(true);
        scroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        scroll.getStyleClass().add("dialog-scroll");
        VBox.setVgrow(scroll, javafx.scene.layout.Priority.ALWAYS);
        final Label title = new Label(NeoText.get("horde.more"));
        title.getStyleClass().add("dialog-title");
        final Button back = new Button(NeoText.get("common.back"));
        back.setId("horde-more-back");
        back.getStyleClass().add("btn-secondary");
        back.setMinWidth(Region.USE_PREF_SIZE);
        back.setOnAction(e -> overlay.hide());
        final HBox buttons = new HBox(back);
        buttons.setAlignment(Pos.CENTER_RIGHT);
        final VBox box = new VBox(UiScale.px(12), title, scroll, buttons);
        box.getStyleClass().add("dialog");
        box.setId("horde-more-dialog");
        box.setMaxWidth(UiScale.px(1230));
        box.setPadding(new Insets(UiScale.px(20)));
        overlay.setOnBackgroundClick(overlay::hide);
        overlay.show(box);
    }

    /** Hacer una horda o cambiar una tuya. Al guardar, se queda elegida. */
    public void editMine(final Horde mine) {
        final MyHordeEditor[] editor = new MyHordeEditor[1];
        editor[0] = new MyHordeEditor(mine, new MyHordeEditor.Actions() {
            @Override
            public void saved(final Horde saved) {
                pick(saved);
                overlay.hide();
            }

            @Override
            public void cancel() {
                showMore();
            }

            @Override
            public void delete(final Horde gone) {
                overlay.setOnBackgroundClick(null);
                overlay.show(new ConfirmDialog(NeoText.get("custom.delete.title", gone.getName()), "",
                        List.of(NeoText.get("common.cancel"), NeoText.get("custom.delete")), 0, i -> {
                            if (i != 1) {
                                overlay.show(editor[0]);
                                return;
                            }
                            MyHordes.delete(gone);
                            if (gone.getId().equals(horde.getId())) {
                                pick(Horde.all().get(0));
                            }
                            showMore();
                        }));
            }

            @Override
            public void pickDeck(final Consumer<Deck> onDeck) {
                chooseDeck(NeoText.get("horde.my.fromDeck"), d -> {
                    if (d != null) {
                        onDeck.accept(d);
                    }
                    overlay.setOnBackgroundClick(null);
                    overlay.show(editor[0]);
                }, () -> {
                    overlay.setOnBackgroundClick(null);
                    overlay.show(editor[0]);
                });
            }
        });
        // Un click fuera no tira lo escrito.
        overlay.setOnBackgroundClick(null);
        overlay.show(editor[0]);
    }

    private void pick(final Horde h) {
        horde = h;
        NeoSettings.set(KEY_HORDE, h.getId());
        NeoSettings.save();
        fillHordes();
    }

    private static Label caption(final String key) {
        final Label label = new Label(NeoText.get(key));
        label.getStyleClass().add("caption");
        return label;
    }

    private static Label small(final String text, final double width) {
        final Label label = new Label(text);
        label.getStyleClass().add("deck-tile-sub");
        label.setWrapText(true);
        label.setMaxWidth(width);
        label.setAlignment(Pos.CENTER);
        label.setTextAlignment(TextAlignment.CENTER);
        return label;
    }

    private static VBox tile(final Horde h, final double width) {
        final CardNode cover = new CardNode(width);
        cover.setHoverEnabled(false);
        final PaperCard face = HordeBattle.face(h);
        if (face != null) {
            cover.setCard(CardView.getCardForUi(face));
        }
        final VBox tile = tileOf(cover, name(h), width);
        tile.setId("horde-" + h.getId());
        return tile;
    }

    private static VBox tileOf(final Region cover, final String text, final double width) {
        final Label name = new Label(text);
        name.getStyleClass().add("deck-tile-name");
        name.setWrapText(true);
        name.setMaxWidth(width);
        name.setAlignment(Pos.CENTER);
        name.setTextAlignment(TextAlignment.CENTER);
        final VBox tile = new VBox(8, cover, name);
        tile.getStyleClass().add("deck-tile");
        tile.setAlignment(Pos.TOP_CENTER);
        tile.setPadding(new Insets(10));
        return tile;
    }

    /** El nombre de la horda, en el idioma del juego. */
    public static String name(final Horde h) {
        return h.getName();
    }

    // ------------------------------------------------------------------
    //  Con que mazo
    // ------------------------------------------------------------------

    private Region deckChoice() {
        formatButton.setId("horde-format");
        formatButton.getStyleClass().add("segment");
        formatButton.setMinWidth(Region.USE_PREF_SIZE);
        for (final NeoFormat f : HordeBattle.formats()) {
            final MenuItem item = new MenuItem(f.getLabel());
            item.setOnAction(e -> {
                format = f;
                NeoSettings.set(KEY_FORMAT, f.name());
                // Un mazo de un formato no vale en otro: el que se uso la ultima vez en este.
                chosen = rememberedDeck();
                rememberAllies();
                refresh();
            });
            formatButton.getItems().add(item);
        }
        deckButton.setId("horde-deck");
        deckButton.getStyleClass().add("segment");
        deckButton.setMinWidth(Region.USE_PREF_SIZE);
        deckButton.setMaxWidth(UiScale.px(380));
        deckButton.setOnAction(e -> pickDeck());

        final HBox row = new HBox(4, formatButton, deckButton);
        row.setAlignment(Pos.CENTER);
        return captioned("horde.deck", row);
    }

    private Deck rememberedDeck() {
        return deckNamed(NeoSettings.get(KEY_DECK + format.name(), ""));
    }

    private Deck deckNamed(final String name) {
        if (!name.isEmpty()) {
            for (final Deck d : format.decks()) {
                if (name.equals(d.getName())) {
                    return d;
                }
            }
        }
        return null;
    }

    // ------------------------------------------------------------------
    //  Los aliados
    // ------------------------------------------------------------------

    /**
     * Cuantos aliados IA, y con que mazo cada uno (Ana, 21-12-2026). Al azar de
     * fabrica: se tira en cada partida, de los mazos de fabrica del formato.
     */
    private Region allyChoice() {
        final HBox row = new HBox(4);
        row.setAlignment(Pos.CENTER);
        final List<Button> counts = new ArrayList<>();
        for (int n = 0; n <= HordeBattle.MAX_ALLIES; n++) {
            final int count = n;
            final Button b = new Button(n == 0 ? NeoText.get("horde.allies.none") : String.valueOf(n));
            b.setId("horde-allies-" + n);
            b.getStyleClass().add("segment");
            b.setMinWidth(Region.USE_PREF_SIZE);
            b.setOnAction(e -> {
                allies = count;
                NeoSettings.set(KEY_ALLIES, String.valueOf(count));
                for (int i = 0; i < counts.size(); i++) {
                    counts.get(i).pseudoClassStateChanged(SELECTED, i == count);
                }
                refresh();
            });
            b.pseudoClassStateChanged(SELECTED, n == allies);
            counts.add(b);
            row.getChildren().add(b);
        }
        allyDecks.setAlignment(Pos.CENTER_LEFT);
        allyDecks.setPadding(new Insets(UiScale.px(4), 0, 0, 0));
        for (int i = 0; i < HordeBattle.MAX_ALLIES; i++) {
            final int slot = i;
            // El nombre en el verde de ALIADO, el mismo de su barra en la mesa.
            final Label who = new Label(NeoText.get("horde.ally.n", i + 1));
            who.getStyleClass().add("horde-ally-name");
            who.setMinWidth(UiScale.px(80));
            final Button b = new Button();
            b.setId("horde-ally-" + (i + 1));
            b.getStyleClass().add("segment");
            b.setMinWidth(UiScale.px(170));
            b.setMaxWidth(UiScale.px(260));
            b.setOnAction(e -> pickAlly(slot));
            final HBox line = new HBox(UiScale.px(8), who, b);
            line.setAlignment(Pos.CENTER_LEFT);
            allyRows.add(line);
            allyButtons.add(b);
            allyDecks.getChildren().add(line);
        }
        final VBox box = new VBox(4, row, allyDecks);
        box.setAlignment(Pos.CENTER);
        return captioned("horde.allies", box);
    }

    private void rememberAllies() {
        for (int i = 0; i < allyChoice.length; i++) {
            allyChoice[i] = deckNamed(NeoSettings.get(KEY_ALLY + (i + 1) + "." + format.name(), ""));
        }
    }

    private void pickAlly(final int slot) {
        final List<Deck> mine = new ArrayList<>();
        final List<Deck> stock = new ArrayList<>();
        for (final Deck d : format.decks()) {
            (format.isMine(d) ? mine : stock).add(d);
        }
        final DeckPickerDialog picker = new DeckPickerDialog(NeoText.get("horde.ally.pick", slot + 1), mine, stock, 150,
                picked -> {
                    overlay.hide();
                    // null es "Al azar": aqui se queda al azar, y se tira en cada partida.
                    allyChoice[slot] = picked;
                    NeoSettings.set(KEY_ALLY + (slot + 1) + "." + format.name(), picked == null ? "" : picked.getName());
                    refresh();
                },
                overlay::hide);
        overlay.setOnBackgroundClick(overlay::hide);
        overlay.show(picker);
    }

    private void pickDeck() {
        chooseDeck(NeoText.get("horde.pickDeck"), d -> {
            overlay.hide();
            if (d != null) {
                chosen = d;
                NeoSettings.set(KEY_DECK + format.name(), d.getName());
                refresh();
            }
        }, overlay::hide);
    }

    /** Un mazo de este formato. "Al azar" se tira ya: quien lo pide recibe uno. */
    private void chooseDeck(final String title, final Consumer<Deck> onPick, final Runnable onCancel) {
        final List<Deck> mine = new ArrayList<>();
        final List<Deck> stock = new ArrayList<>();
        for (final Deck d : format.decks()) {
            (format.isMine(d) ? mine : stock).add(d);
        }
        overlay.setOnBackgroundClick(onCancel);
        overlay.show(new DeckPickerDialog(title, mine, stock, 150,
                picked -> onPick.accept(picked != null ? picked : DeckPickerDialog.anyOf(mine, stock)), onCancel));
    }

    // ------------------------------------------------------------------

    private void refresh() {
        formatButton.setText(format.getLabel());
        deckButton.setText(chosen == null ? NeoText.get("horde.pickDeck") : chosen.getName());
        deckButton.pseudoClassStateChanged(SELECTED, chosen != null);
        startButton.setDisable(chosen == null);
        rules.setText(NeoText.get("horde.rules", level.setupTurns, life.points));
        for (int i = 0; i < allyButtons.size(); i++) {
            final Button b = allyButtons.get(i);
            final boolean on = i < allies;
            allyRows.get(i).setVisible(on);
            allyRows.get(i).setManaged(on);
            b.setText(allyChoice[i] == null ? NeoText.get("horde.ally.random") : allyChoice[i].getName());
            b.pseudoClassStateChanged(SELECTED, allyChoice[i] != null);
        }
        allyDecks.setVisible(allies > 0);
        allyDecks.setManaged(allies > 0);
        for (final Map.Entry<HordeBattle.Size, Button> e : sizeButtons.entrySet()) {
            e.getValue().setText(NeoText.get("horde.size." + e.getKey().name(),
                    HordeBattle.cards(e.getKey(), allies + 1)));
        }
    }

    private static Label explanation() {
        final Label text = new Label();
        text.getStyleClass().add("home-summary");
        text.setWrapText(true);
        text.setMaxWidth(Double.MAX_VALUE);
        text.setMinHeight(Region.USE_PREF_SIZE);
        return text;
    }

    private static Region captioned(final String key, final Region what) {
        final VBox box = new VBox(4, caption(key), what);
        // Arriba: la fila estira cada caja al alto de la mas alta (la de aliados).
        box.setAlignment(Pos.TOP_CENTER);
        return box;
    }

    /** Una fila de botones exclusivos, como los del resto del menu. */
    private static <T extends Enum<T>> Region segments(final String key, final T[] options, final T current,
                                                       final Function<T, String> text, final Consumer<T> onPick) {
        final HBox row = new HBox(4);
        row.setAlignment(Pos.CENTER);
        final Map<T, Button> buttons = new EnumMap<>(current.getDeclaringClass());
        for (final T option : options) {
            final Button b = new Button(text.apply(option));
            b.setId(key.replace('.', '-') + "-" + option.name());
            b.getStyleClass().add("segment");
            b.setMinWidth(Region.USE_PREF_SIZE);
            b.pseudoClassStateChanged(SELECTED, option == current);
            b.setOnAction(e -> {
                for (final Map.Entry<T, Button> other : buttons.entrySet()) {
                    other.getValue().pseudoClassStateChanged(SELECTED, other.getKey() == option);
                }
                onPick.accept(option);
            });
            buttons.put(option, b);
            row.getChildren().add(b);
        }
        return captioned(key, row);
    }

    private static <T extends Enum<T>> T saved(final String key, final T[] options, final T fallback) {
        final String name = NeoSettings.get(key, fallback.name());
        for (final T option : options) {
            if (option.name().equals(name)) {
                return option;
            }
        }
        return fallback;
    }

    private static final javafx.css.PseudoClass SELECTED =
            javafx.css.PseudoClass.getPseudoClass("selected");
}
