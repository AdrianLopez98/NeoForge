package forge.neo.ui;

import forge.game.card.CardView;
import forge.gamemodes.rogue.CodexHelper.JournalEntry;
import forge.neo.NeoText;
import forge.neo.card.CardNode;
import forge.neo.look.NeoLook;
import forge.neo.rogue.RogueCodex;
import forge.neo.rogue.RogueCodex.Choice;
import forge.neo.rogue.RogueCodex.Entry;
import forge.neo.rogue.RogueCodex.Page;
import forge.neo.rogue.RogueCodex.Section;
import forge.neo.rogue.RogueCodex.Tab;
import forge.neo.rogue.RogueText;
import forge.util.Localizer;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import javafx.application.Platform;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Cursor;
import javafx.scene.Group;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.Tooltip;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.input.MouseButton;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Pane;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;

/**
 * El <b>Codex</b> de Rogue Commander ({@code VSubmenuRogueCodex} de Forge): las
 * estadisticas, las cartas que has visto y conseguido de cada comandante, los
 * Planebounds con los que te has cruzado y sus mazos, los rasgos, y el diario.
 * Que hay en cada apartado lo dice {@link RogueCodex}; aqui solo se pinta.
 *
 * <p>Tres cosas que no se ven leyendo:
 * <ul>
 *   <li>⚠️ <b>Una carta que no conoces es un dorso y nada mas</b>: no hay un
 *       {@link CardNode} detras, porque el clic derecho amplia cualquiera que
 *       encuentre (y ademas pediria su imagen).</li>
 *   <li><b>Las cartas se montan al llegar a ellas.</b> La bolsa de premios de un
 *       comandante pasa de trescientas: montarlas todas al elegirlo eran
 *       trescientas imagenes pedidas y trescientas texturas para ver veinte
 *       ({@link #fillVisible}). Las que quedan lejos se sueltan.</li>
 *   <li>La lista de la izquierda NO se rehace al elegir: se quedaria otra vez
 *       arriba del todo.</li>
 * </ul>
 */
public final class RogueCodexScreen extends RogueScreen {

    /** Lo que hace quien abre la pantalla. */
    public interface Actions {
        /** En el hilo de la run: el Codex lee mazos del disco. */
        void work(Runnable task);

        void back();

        /** Borra TODO el progreso del modo (tambien el Aether y el historial). Ya se ha preguntado. */
        void resetProgress();

        void resetTutorials();
    }

    private static final double GAP = 10;
    private static final String ROW_ON = "rogue-codex-row-on";

    private final Actions actions;
    private final BorderPane body = new BorderPane();
    private final Map<Tab, Button> tabButtons = new EnumMap<>(Tab.class);
    private final Button resetProgress;
    private final Button resetTutorials;

    private RogueCodex codex;
    private Tab tab = Tab.STATS;
    /** Lo elegido en cada apartado con lista. */
    private final Map<Tab, Choice> chosen = new EnumMap<>(Tab.class);
    /** La lista de la izquierda de cada apartado, hecha una vez (guarda por donde ibas). */
    private final Map<Tab, Region> sidebars = new EnumMap<>(Tab.class);
    private final Map<Choice, Region> rows = new HashMap<>();
    private String journalId;

    public RogueCodexScreen(final Actions actions) {
        this.actions = actions;
        getStyleClass().add("rogue-codex");
        final Localizer l = Localizer.getInstance();

        final Label title = new Label(l.getMessage("lblRogueCodex"));
        title.getStyleClass().add("rogue-title");
        title.setMinWidth(Region.USE_PREF_SIZE);
        final FlowPane tabBar = new FlowPane(8, 8);
        tabBar.setAlignment(Pos.CENTER_LEFT);
        for (final Tab t : Tab.values()) {
            final Button b = new Button(t.label());
            b.getStyleClass().addAll("btn-secondary", "rogue-codex-tab");
            b.setOnAction(e -> show(t));
            tabButtons.put(t, b);
            tabBar.getChildren().add(b);
        }
        HBox.setHgrow(tabBar, Priority.ALWAYS);
        final HBox head = new HBox(24, title, tabBar);
        head.setAlignment(Pos.CENTER_LEFT);
        head.setPadding(new Insets(14, 22, 10, 22));

        // Borrar, a la izquierda y lejos de volver (principio 12).
        resetProgress = new Button(l.getMessage("lblRogueResetProgress"));
        resetProgress.getStyleClass().addAll("btn-secondary", "btn-danger");
        resetProgress.setOnAction(e -> ask("lblRogueResetGameProgression", "lblRogueResetProgressConfirm",
            actions::resetProgress));
        resetTutorials = new Button(l.getMessage("lblRogueResetTutorials"));
        resetTutorials.getStyleClass().add("btn-secondary");
        resetTutorials.setOnAction(e -> ask("lblRogueResetTutorials", "lblRogueResetTutorialsConfirm",
            actions::resetTutorials));
        final Button back = new Button(NeoText.get("rogue.back"));
        back.getStyleClass().add("btn-primary");
        back.setOnAction(e -> actions.back());
        final Region gap = new Region();
        HBox.setHgrow(gap, Priority.ALWAYS);
        final HBox footer = new HBox(10, resetProgress, resetTutorials, gap, back);
        footer.setAlignment(Pos.CENTER_LEFT);
        footer.setPadding(new Insets(10, 22, 14, 22));
        footer.getStyleClass().add("rogue-bottom");

        final BorderPane layout = new BorderPane(body);
        layout.setTop(head);
        layout.setBottom(footer);
        setContent(layout);
        show(Tab.STATS);
    }

    /** El Codex, ya leido (o vuelto a leer). En el hilo de JavaFX. */
    public void loaded(final RogueCodex read) {
        codex = read;
        // Lo de antes era de otra lectura: sus filas y lo elegido no valen para esta.
        chosen.clear();
        sidebars.clear();
        rows.clear();
        show(tab);
    }

    /** A ese apartado. */
    public void show(final Tab t) {
        tab = t;
        // Solo cambia el color: con btn-primary crecia la elegida y se movian las demas.
        tabButtons.forEach((k, b) -> {
            b.getStyleClass().remove("rogue-codex-tab-on");
            if (k == t) {
                b.getStyleClass().add("rogue-codex-tab-on");
            }
        });
        // Como en Forge: lo de borrar, solo con las estadisticas.
        resetProgress.setVisible(t == Tab.STATS);
        resetTutorials.setVisible(t == Tab.STATS);
        body.setLeft(null);
        body.setCenter(null);
        if (codex == null) {
            return;
        }
        switch (t) {
            case STATS -> body.setCenter(statsPage());
            case COMMANDERS -> showChoices(codex.commanders());
            case PLANEBOUNDS -> showChoices(codex.planebounds());
            case TRAITS -> body.setCenter(cardsPage(codex.traits()));
            case JOURNAL -> showJournal();
        }
    }

    private void ask(final String titleKey, final String textKey, final Runnable yes) {
        final Localizer l = Localizer.getInstance();
        dialogs().show(new ConfirmDialog(l.getMessage(titleKey), RogueText.clean(l.getMessage(textKey)),
            List.of(NeoText.get("rogue.cancel"), l.getMessage("lblReset")), 0, i -> {
                dialogs().hide();
                if (i == 1) {
                    yes.run();
                }
            }));
    }

    // ------------------------------------------------------------------
    // Estadisticas
    // ------------------------------------------------------------------

    private Region statsPage() {
        final FlowPane panels = new FlowPane(16, 16);
        panels.setPadding(new Insets(10, 22, 22, 22));
        for (final RogueCodex.Stats s : codex.stats()) {
            final VBox v = new VBox(8);
            v.getStyleClass().add("rogue-panel");
            v.setPadding(new Insets(18));
            v.setPrefWidth(UiScale.px(380));
            final Label t = new Label(s.title);
            t.getStyleClass().add("rogue-section");
            v.getChildren().add(t);
            for (final String line : s.lines) {
                final Label row = new Label(line);
                row.getStyleClass().add("rogue-stat");
                row.setWrapText(true);
                v.getChildren().add(row);
            }
            panels.getChildren().add(v);
        }
        return scroll(panels);
    }

    // ------------------------------------------------------------------
    // Comandantes y Planebounds: la lista a la izquierda y sus cartas
    // ------------------------------------------------------------------

    private void showChoices(final List<Choice> choices) {
        if (!sidebars.containsKey(tab)) {
            sidebars.put(tab, choiceList(choices));
        }
        body.setLeft(sidebars.get(tab));
        final Choice now = chosen.containsKey(tab) ? chosen.get(tab) : RogueCodex.first(choices);
        if (now == null) {
            body.setCenter(note(RogueCodex.nothingToOpen(tab)));
            return;
        }
        choose(now);
    }

    private void choose(final Choice c) {
        final Choice before = chosen.put(tab, c);
        if (before != null) {
            rows.get(before).getStyleClass().remove(ROW_ON);
        }
        rows.get(c).getStyleClass().add(ROW_ON);
        final Page ready = codex.pageIfRead(c);
        if (ready != null) {
            body.setCenter(cardsPage(ready));
            return;
        }
        final RogueCodex from = codex;
        body.setCenter(null);
        actions.work(() -> {
            final Page read = from.page(c);
            Platform.runLater(() -> {
                // Si mientras se leia ha elegido otro, o se ha ido a otro apartado, no pisa.
                if (read != null && chosen.get(tab) == c) {
                    body.setCenter(cardsPage(read));
                }
            });
        });
    }

    private Region choiceList(final List<Choice> choices) {
        final VBox list = new VBox(4);
        list.setPadding(new Insets(4, 8, 12, 22));
        String group = null;
        for (final Choice c : choices) {
            if (c.group != null && !c.group.equals(group)) {
                group = c.group;
                list.getChildren().add(listHead(group));
            }
            list.getChildren().add(row(c));
        }
        return sidebar(list);
    }

    private static Label listHead(final String text) {
        final Label head = new Label(text);
        head.getStyleClass().add("rogue-section");
        head.setPadding(new Insets(10, 0, 4, 4));
        return head;
    }

    private static Region sidebar(final VBox list) {
        final ScrollPane sp = scroll(list);
        final double w = UiScale.px(280);
        sp.setMinWidth(w);
        sp.setPrefWidth(w);
        sp.setMaxWidth(w);
        return sp;
    }

    private Region row(final Choice c) {
        final HBox row = new HBox(10);
        row.setAlignment(Pos.CENTER_LEFT);
        row.getStyleClass().add("rogue-codex-row");
        final Image face = NeoLook.builtInAvatar(c.avatar).image();
        if (face != null) {
            final ImageView iv = new ImageView(face);
            iv.setFitWidth(UiScale.px(42));
            iv.setFitHeight(UiScale.px(42));
            iv.setPreserveRatio(true);
            iv.setSmooth(true);
            row.getChildren().add(iv);
        }
        final Label name = new Label(c.label);
        name.getStyleClass().add("rogue-codex-name");
        name.setWrapText(true);
        HBox.setHgrow(name, Priority.ALWAYS);
        row.getChildren().add(name);
        if (c.open) {
            row.setCursor(Cursor.HAND);
            row.setOnMouseClicked(e -> {
                if (e.getButton() == MouseButton.PRIMARY && chosen.get(tab) != c) {
                    choose(c);
                }
            });
        } else {
            row.setOpacity(.45);
        }
        rows.put(c, row);
        return row;
    }

    // ------------------------------------------------------------------
    // Las cartas de una pagina
    // ------------------------------------------------------------------

    private Region cardsPage(final Page page) {
        // Sin lista a la izquierda (los rasgos), al margen de la cabecera.
        final double left = page.title == null ? 22 : 18;
        final VBox head = new VBox(6);
        head.setPadding(new Insets(2, 22, 10, left));
        if (page.title != null) {
            final Label t = new Label(page.title);
            t.getStyleClass().add("rogue-commander-name");
            t.setWrapText(true);
            head.getChildren().add(t);
        }
        final FlowPane counts = new FlowPane(22, 4);
        for (final String s : page.stats) {
            final Label c = new Label(s);
            c.getStyleClass().add("rogue-hint");
            counts.getChildren().add(c);
        }
        head.getChildren().add(counts);

        // Las que se pueden mirar, en el orden en que salen: la rueda las recorre.
        final List<Entry> known = new ArrayList<>();
        final List<Cell> cells = new ArrayList<>();
        final VBox content = new VBox(20);
        content.setPadding(new Insets(4, 22, 24, left));
        for (int i = 0; i < page.sections.size(); i++) {
            final Section s = page.sections.get(i);
            if (s.entries.isEmpty()) {
                continue;
            }
            if (i + 1 < page.sections.size() && page.sections.get(i + 1).plane) {
                // El comandante y su plano, uno al lado del otro (Forge).
                i++;
                content.getChildren().add(new FlowPane(34, 20,
                    section(s, cells, known), section(page.sections.get(i), cells, known)));
            } else {
                content.getChildren().add(section(s, cells, known));
            }
        }
        final ScrollPane sp = scroll(content);
        sp.setId("codex-cards");
        final boolean[] queued = {false};
        final Runnable later = () -> {
            if (!queued[0]) {
                queued[0] = true;
                Platform.runLater(() -> {
                    queued[0] = false;
                    fillVisible(sp, content, cells);
                });
            }
        };
        sp.vvalueProperty().addListener((o, a, b) -> later.run());
        sp.viewportBoundsProperty().addListener((o, a, b) -> later.run());
        content.heightProperty().addListener((o, a, b) -> later.run());
        final BorderPane out = new BorderPane(sp);
        out.setTop(head);
        return out;
    }

    private VBox section(final Section s, final List<Cell> cells, final List<Entry> known) {
        final Label title = new Label(s.title);
        title.getStyleClass().add("rogue-section");
        final double w = UiScale.px(150);
        // Pocas cartas, en fila: una rejilla pediria su ancho de siempre y el plano no cabria al lado.
        final Pane grid = s.entries.size() <= 3 ? new HBox(GAP) : new FlowPane(GAP, GAP);
        for (final Entry e : s.entries) {
            final Cell cell = new Cell(e, s.plane, w, known);
            cells.add(cell);
            grid.getChildren().add(cell);
        }
        return new VBox(8, title, grid);
    }

    /** Monta las cartas que se ven (y un poco mas) y suelta las que quedan lejos. */
    private static void fillVisible(final ScrollPane sp, final Region content, final List<Cell> cells) {
        final double view = sp.getViewportBounds().getHeight();
        if (view <= 0 || content.getHeight() <= 0 || sp.getScene() == null) {
            return;
        }
        final double top = sp.getVvalue() * Math.max(0, content.getHeight() - view);
        for (final Cell c : cells) {
            double y = 0;
            for (Node n = c; n != null && n != content; n = n.getParent()) {
                y += n.getLayoutY();
            }
            final double away = Math.max(top - (y + c.getHeight()), y - (top + view));
            if (away < view * .6) {
                c.fill();
            } else if (away > view * 2.5) {
                c.empty();
            }
        }
    }

    /** El hueco de una carta: mide lo suyo este montada o no. */
    private final class Cell extends StackPane {
        private final Entry entry;
        private final boolean plane;
        private final double w;
        private boolean filled;

        Cell(final Entry entry, final boolean plane, final double w, final List<Entry> known) {
            this.entry = entry;
            this.plane = plane;
            this.w = w;
            final double h = w * CardNode.ASPECT;
            final double wide = plane ? h : w;
            final double high = plane ? w : h;
            setMinSize(wide, high);
            setPrefSize(wide, high);
            setMaxSize(wide, high);
            if (entry.hidden()) {
                Tooltip.install(this, new Tooltip(Localizer.getInstance().getMessage("lblRogueUnknownCard")));
                return;
            }
            setCursor(Cursor.HAND);
            if (plane) {
                setOnMouseClicked(e -> showPlane(entry.card));
                return;
            }
            final int index = known.size();
            known.add(entry);
            setOnMouseClicked(e -> {
                if (e.getButton() == MouseButton.PRIMARY) {
                    CardZoom.show(this, known.size(), index, i -> CardView.getCardForUi(known.get(i).card));
                }
            });
        }

        void fill() {
            if (filled) {
                return;
            }
            filled = true;
            if (entry.hidden()) {
                final Image back = NeoLook.builtInSleeve(0).image();
                if (back != null) {
                    final ImageView iv = new ImageView(back);
                    iv.setFitWidth(w);
                    iv.setFitHeight(w * CardNode.ASPECT);
                    iv.setSmooth(true);
                    iv.setOpacity(.6);
                    getChildren().setAll(iv);
                }
                return;
            }
            if (plane) {
                final Group turned = new Group(planeCard(entry.card, w));
                turned.setRotate(90);
                getChildren().setAll(turned);
                return;
            }
            final CardNode node = new CardNode(w);
            node.setRotationEnabled(false);
            node.setCard(CardView.getCardForUi(entry.card));
            // Vista pero no conseguida, apagada (el velo gris de Forge): en un
            // envoltorio, que la opacidad de la carta la lleva CardNode.
            final StackPane holder = new StackPane(node);
            holder.setOpacity(entry.dimmed() ? .42 : 1);
            getChildren().setAll(holder);
        }

        void empty() {
            if (filled) {
                filled = false;
                getChildren().clear();
            }
        }
    }

    // ------------------------------------------------------------------
    // El diario
    // ------------------------------------------------------------------

    private void showJournal() {
        final Localizer l = Localizer.getInstance();
        final VBox list = new VBox(4);
        list.setPadding(new Insets(4, 8, 12, 22));
        final Map<String, Region> journalRows = new HashMap<>();
        JournalEntry now = null;
        for (final boolean story : new boolean[] {false, true}) {
            list.getChildren().add(listHead(l.getMessage(story ? "lblRogueJournalStory" : "lblRogueJournalTutorials")));
            final List<JournalEntry> entries = story ? codex.story() : codex.tutorials();
            if (entries.isEmpty()) {
                final Label none = new Label(l.getMessage(story ? "lblRogueJournalNoStory" : "lblRogueJournalNoTutorials"));
                none.getStyleClass().add("rogue-hint");
                none.setWrapText(true);
                none.setPadding(new Insets(0, 0, 0, 4));
                list.getChildren().add(none);
            }
            for (final JournalEntry e : entries) {
                final Label name = new Label(RogueText.clean(e.title()));
                name.getStyleClass().add("rogue-codex-name");
                name.setWrapText(true);
                final HBox row = new HBox(name);
                row.setAlignment(Pos.CENTER_LEFT);
                row.getStyleClass().add("rogue-codex-row");
                row.setCursor(Cursor.HAND);
                row.setOnMouseClicked(ev -> read(e, journalRows));
                journalRows.put(e.id(), row);
                list.getChildren().add(row);
                if (now == null || e.id().equals(journalId)) {
                    now = e;
                }
            }
        }
        body.setLeft(sidebar(list));
        if (now != null) {
            read(now, journalRows);
        }
    }

    private void read(final JournalEntry e, final Map<String, Region> journalRows) {
        journalId = e.id();
        journalRows.forEach((id, row) -> {
            row.getStyleClass().remove(ROW_ON);
            if (id.equals(journalId)) {
                row.getStyleClass().add(ROW_ON);
            }
        });
        final Label title = new Label(RogueText.clean(e.title()));
        title.getStyleClass().add("rogue-commander-name");
        title.setWrapText(true);
        final Label text = new Label(RogueText.clean(e.text()));
        text.getStyleClass().addAll("rogue-talk-text", "rogue-codex-name");
        text.setWrapText(true);
        text.setMaxWidth(UiScale.px(900));
        text.setMinHeight(Region.USE_PREF_SIZE);
        final VBox page = new VBox(14, title, text);
        page.setPadding(new Insets(2, 30, 24, 18));
        body.setCenter(scroll(page));
    }

    // ------------------------------------------------------------------

    private static ScrollPane scroll(final Region content) {
        final ScrollPane sp = new ScrollPane(content);
        sp.setFitToWidth(true);
        sp.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        sp.getStyleClass().add("rogue-scroll");
        return sp;
    }

    private static Region note(final String text) {
        final Label l = new Label(text);
        l.getStyleClass().add("rogue-hint");
        l.setWrapText(true);
        final VBox v = new VBox(l);
        v.setPadding(new Insets(16, 22, 16, 18));
        return v;
    }
}
