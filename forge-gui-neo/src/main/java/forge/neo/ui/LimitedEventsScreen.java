package forge.neo.ui;

import java.util.List;

import forge.neo.NeoText;
import forge.neo.draft.DraftRun;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;

/**
 * Los drafts (o sellados) que tienes guardados.
 *
 * <p>Forge lista todos los pools que has montado y deja volver a cualquiera:
 * editar su mazo, jugarlo otra vez o borrarlo. Aqui solo existia "el draft en
 * curso" — uno a la vez, y hasta perderlo no se podia empezar otro. Reportado
 * en itch.io el 23-09-2026 por quien juega limitado a diario, que tenia razon:
 * era justo lo que quitaba la comodidad de la GUI de Forge.
 *
 * <p>Misma forma que {@link QuestPickScreen}: una fila por evento, toda la fila
 * vale para entrar, y la papelera pregunta antes con el nombre delante (se
 * borran tambien los mazos de los rivales, y no hay vuelta atras).
 */
public class LimitedEventsScreen extends BorderPane {

    /** Que ha elegido el jugador. */
    public interface Actions {
        /** Entrar en ese evento. */
        void open(DraftRun run);

        /** Entrar en una serie expansion a expansion (solo con los sellados). */
        void openSeries(forge.neo.series.SetSeries series);

        /** Montar uno nuevo. */
        void create();

        /** El draft del dia ({@link forge.neo.draft.DailyDraft}). */
        default void daily() {
        }

        void back();
    }

    private final DraftRun.Kind kind;
    private final Actions actions;
    private final Overlay overlay = new Overlay();
    private final VBox list = new VBox(8);

    public LimitedEventsScreen(final DraftRun.Kind kind, final Actions actions) {
        this.kind = kind;
        this.actions = actions;
        getStyleClass().addAll("table-root", "home");

        final boolean sealed = kind == DraftRun.Kind.SEALED;
        final Label title = new Label(NeoText.get(sealed ? "events.sealed.title" : "events.draft.title"));
        title.getStyleClass().add("home-title");
        final Label sub = new Label(NeoText.get("events.subtitle"));
        sub.getStyleClass().add("home-subtitle");

        final VBox titles = new VBox(2, title, sub);
        titles.setAlignment(Pos.CENTER);
        titles.setPadding(new Insets(26, 20, 12, 20));
        setTop(titles);

        list.setAlignment(Pos.TOP_CENTER);
        list.setPadding(new Insets(4, 30, 10, 30));

        final ScrollPane scroll = new ScrollPane(list);
        scroll.getStyleClass().add("dialog-scroll");
        scroll.setFitToWidth(true);
        scroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);

        setCenter(new javafx.scene.layout.StackPane(scroll, overlay));

        final Button create = new Button(NeoText.get(sealed ? "events.sealed.new" : "events.draft.new"));
        create.getStyleClass().addAll("btn-primary", "btn-play");
        create.setMinWidth(Region.USE_PREF_SIZE);
        create.setOnAction(e -> actions.create());

        final Button back = new Button(NeoText.get("common.back"));
        back.getStyleClass().add("btn-secondary");
        back.setMinWidth(Region.USE_PREF_SIZE);
        back.setOnAction(e -> actions.back());

        final Region gap = new Region();
        HBox.setHgrow(gap, Priority.ALWAYS);
        // Volver, abajo a la derecha y junto a la accion principal: el mismo
        // sitio en todas las pantallas (las notas de diseño, principio 12).
        final HBox footer = new HBox(12, gap, back, create);
        if (!sealed) {
            final Button daily = new Button(NeoText.get("draft.daily"));
            daily.setId("events-daily");
            daily.getStyleClass().add("btn-secondary");
            daily.setMinWidth(Region.USE_PREF_SIZE);
            daily.setOnAction(e -> actions.daily());
            footer.getChildren().add(0, daily);
        }
        footer.setAlignment(Pos.CENTER_LEFT);
        footer.getStyleClass().add("home-footer");
        footer.setPadding(new Insets(14, 30, 22, 30));
        setBottom(footer);

        refresh();
    }

    /** Vuelve a leer los eventos guardados. */
    private void refresh() {
        list.getChildren().clear();
        // En curso arriba y el mas nuevo primero; los terminados, juntos en un
        // grupo plegable al final (DraftRun.sorted; Discord, 20-11-2026).
        final List<DraftRun> runs = DraftRun.sorted(kind);
        final List<forge.neo.series.SetSeries> series = kind == DraftRun.Kind.SEALED
                ? forge.neo.series.SetSeries.all() : List.of();
        for (final forge.neo.series.SetSeries s : series) {
            list.getChildren().add(row(s));
        }
        if (runs.isEmpty()) {
            if (!series.isEmpty()) {
                return;
            }
            final Label empty = new Label(NeoText.get("events.empty"));
            empty.getStyleClass().add("home-subtitle");
            list.getChildren().add(empty);
            return;
        }
        final List<DraftRun> over = new java.util.ArrayList<>();
        for (final DraftRun run : runs) {
            if (run.isOver()) {
                over.add(run);
            } else {
                list.getChildren().add(row(run));
            }
        }
        if (over.isEmpty()) {
            return;
        }
        // Sin ninguno en curso, abierto: si no, la pantalla saldria vacia.
        final boolean open = showFinished || over.size() == runs.size();
        final Button toggle = new Button((open ? "▾  " : "▸  ")
                + NeoText.get("events.finished", over.size()));
        toggle.getStyleClass().add("segment");
        toggle.setId("events-finished");
        toggle.setMinWidth(Region.USE_PREF_SIZE);
        toggle.setOnAction(e -> {
            showFinished = !open;
            refresh();
        });
        final HBox head = new HBox(toggle);
        // Del ancho de las filas, para que el boton quede alineado con ellas.
        head.setMaxWidth(UiScale.px(720));
        head.setPadding(new Insets(list.getChildren().isEmpty() ? 0 : 10, 0, 0, 0));
        list.getChildren().add(head);
        if (open) {
            for (final DraftRun run : over) {
                list.getChildren().add(row(run));
            }
        }
    }

    /** Si el grupo de terminados esta abierto; se recuerda mientras dura la sesion. */
    private static boolean showFinished = Boolean.getBoolean("neo.events.showFinished");

    /**
     * Como se llama un evento a la vista: el nombre que le ha puesto el
     * jugador, los temas de Jumpstart o su nombre ("Sellado 3" en el idioma
     * de la interfaz). Ver {@link DraftRun#displayName}.
     */
    public static String title(final DraftRun run) {
        final String shown = run.displayName();
        if (shown.equals(run.getName()) && run.defaultNumber() > 0) {
            return NeoText.get("events.sealed.numbered", run.defaultNumber());
        }
        return shown;
    }

    /** Una serie: por que expansion va y como. Se borra desde dentro. */
    private Region row(final forge.neo.series.SetSeries s) {
        final Label name = new Label(s.label());
        name.getStyleClass().add("quest-deck-name");
        final Label detail = new Label((s.step() == forge.neo.series.SetSeries.Step.OVER ? ""
                : NeoText.get("series.round", s.round() + 1, s.total(),
                        s.edition() == null ? "" : s.edition().getName()) + "  \u00b7  ")
                + NeoText.get("series.record", s.wins(), s.losses()));
        detail.getStyleClass().add("home-subtitle");
        final VBox text = new VBox(2, name, detail);
        text.setAlignment(Pos.CENTER_LEFT);
        text.setMaxWidth(Double.MAX_VALUE);
        HBox.setHgrow(text, Priority.ALWAYS);
        final Button open = new Button(NeoText.get("events.open"));
        open.getStyleClass().add("btn-primary");
        open.setMinWidth(Region.USE_PREF_SIZE);
        open.setOnAction(e -> actions.openSeries(s));
        final HBox row = new HBox(14, text, open);
        row.setAlignment(Pos.CENTER_LEFT);
        row.getStyleClass().add("quest-save-row");
        row.setMaxWidth(UiScale.px(720));
        row.setCursor(javafx.scene.Cursor.HAND);
        row.setOnMouseClicked(e -> actions.openSeries(s));
        return row;
    }

    /** Un evento guardado: nombre, mazo y como va la tanda. */
    private Region row(final DraftRun run) {
        final Label name = new Label(title(run));
        name.getStyleClass().add("quest-deck-name");

        final int deck = run.getDeck() == null ? 0 : run.getDeck().getMain().countAll();
        final int played = run.getWins() + run.getLosses();
        final String state = run.isEliminated() ? NeoText.get("events.state.lost")
                : run.isCompleted() ? NeoText.get("events.state.done", run.getWins(), run.getLosses())
                : played == 0 ? NeoText.get("events.state.new")
                : NeoText.get("events.state.running", run.getWins(), run.getLosses(),
                        run.opponents().size());
        // Con nombre propio, los temas de Jumpstart pasan a la segunda linea.
        final String themes = run.getLabel() != null ? run.themes() : null;
        // De una temporada: "Temporada 1 · Draft 2 de 5".
        final forge.neo.draft.DraftSeason season = run.season();
        final String inSeason = season == null ? ""
                : season.label() + " · " + NeoText.get("season.progress",
                        season.draftNumber(run.getName()), season.total(), "").replaceAll("[\\s·]+$", "") + "  ·  ";
        // De que son los sobres: "Bloomburrow (BLB)", el nombre del cubo. Los de
        // Jumpstart ya dicen sus temas.
        final String product = run.themes() != null ? "" : run.product();
        final Label detail = new Label(inSeason + (themes != null ? themes + "  ·  " : "")
                + (product.isBlank() ? "" : product + "  ·  ")
                + NeoText.get("events.detail", deck, state)
                + (run.isArena() ? "  ·  " + NeoText.get("events.arena") : ""));
        detail.getStyleClass().add("home-subtitle");

        final VBox text = new VBox(2, name, detail);
        text.setAlignment(Pos.CENTER_LEFT);
        HBox.setHgrow(text, Priority.ALWAYS);
        text.setMaxWidth(Double.MAX_VALUE);

        final Button open = new Button(NeoText.get("events.open"));
        open.getStyleClass().add("btn-primary");
        open.setMinWidth(Region.USE_PREF_SIZE);
        open.setOnAction(e -> actions.open(run));

        final Button rename = new Button(NeoText.get("events.rename"));
        rename.getStyleClass().add("btn-secondary");
        rename.setMinWidth(Region.USE_PREF_SIZE);
        rename.setOnAction(e -> askLabel(run));

        final Button bin = new Button(NeoText.get("questPick.delete"));
        bin.getStyleClass().add("btn-danger");
        bin.setMinWidth(Region.USE_PREF_SIZE);
        bin.setOnAction(e -> confirmDelete(run));

        final HBox row = new HBox(14, text, open, rename, bin);
        row.setAlignment(Pos.CENTER_LEFT);
        row.getStyleClass().add("quest-save-row");
        row.setMaxWidth(UiScale.px(720));

        // Toda la fila vale para entrar; renombrar y la papelera consumen su click.
        row.setCursor(javafx.scene.Cursor.HAND);
        row.setOnMouseClicked(e -> actions.open(run));
        rename.addEventHandler(javafx.scene.input.MouseEvent.MOUSE_CLICKED,
                javafx.event.Event::consume);
        bin.addEventHandler(javafx.scene.input.MouseEvent.MOUSE_CLICKED,
                javafx.event.Event::consume);
        return row;
    }

    /**
     * Ponerle nombre (Discord, 12-10-2026: <i>"a way for us to rename our
     * sealed decks ... to remember what we were playing with"</i>). Vacio
     * vuelve al de siempre. Es una etiqueta: ver {@link DraftRun#getLabel}.
     */
    private void askLabel(final DraftRun run) {
        overlay.setOnBackgroundClick(overlay::hide);
        overlay.show(TextDialog.line(NeoText.get("events.rename.title"),
                NeoText.get("events.rename.hint", DraftRun.MAX_LABEL), title(run),
                label -> {
                    overlay.hide();
                    run.setLabel(label);
                    refresh();
                },
                overlay::hide));
    }

    /** Pregunta antes de borrar: se van tu pool y los mazos de los rivales. */
    private void confirmDelete(final DraftRun run) {
        overlay.setOnBackgroundClick(overlay::hide);
        overlay.show(new ConfirmDialog(
                NeoText.get("events.delete.ask"),
                NeoText.get("events.delete.detail", title(run)),
                List.of(NeoText.get("questPick.delete.yes"), NeoText.get("common.cancel")), 1,
                choice -> {
                    overlay.hide();
                    if (choice != null && choice == 0) {
                        run.discard();
                        refresh();
                    }
                }));
    }
}
