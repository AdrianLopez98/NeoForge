package forge.neo.ui;

import java.util.List;

import forge.neo.NeoText;
import forge.neo.draft.DraftSeason;
import javafx.geometry.HPos;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.ColumnConstraints;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;

/**
 * <b>La clasificacion de una temporada de drafts</b> ({@link DraftSeason}).
 *
 * <p>Tu y los siete rivales de siempre, con lo jugado en toda la temporada y
 * en el draft en curso. Las partidas entre ellos se destapan a la vez que
 * juegas tus rondas, asi que esta tabla se mueve contigo: es la que dice
 * contra quien te la juegas en el ultimo draft (Discord, 03-12-2026: <i>"games
 * in Draft 5 would feel more important if it is against the Bot who is leading
 * the overall ranking"</i>).
 *
 * <p>Abajo, como en todas: lo que se borra a la izquierda, Volver y la accion
 * principal a la derecha (las notas de diseño, principio 12).
 */
public class SeasonScreen extends BorderPane {

    /** Que puede hacer el jugador aqui. */
    public interface Actions {
        /** Abrir el draft que se esta jugando. */
        void openCurrent(String eventName);

        /** Abrir los sobres del siguiente draft. */
        void nextDraft(DraftSeason season);

        /** La temporada se ha borrado: volver a la lista. */
        void deleted();

        void back();
    }

    private final Overlay overlay = new Overlay();

    public SeasonScreen(final DraftSeason season, final String you, final Actions actions) {
        getStyleClass().addAll("table-root", "home");

        final List<DraftSeason.Standing> table = season.standings(you);
        final boolean over = season.isOver();

        final Label title = new Label(season.label());
        title.getStyleClass().add("home-title");
        final String product = season.productName();
        final Label sub = new Label(over ? NeoText.get("season.over")
                + (product.isBlank() ? "" : "  ·  " + product)
                : NeoText.get("season.progress", Math.max(1, season.started()), season.total(), product));
        sub.getStyleClass().add("home-subtitle");
        final VBox head = new VBox(4, title, sub);
        head.setAlignment(Pos.CENTER);
        head.setPadding(new Insets(24, 20, 10, 20));
        if (over) {
            head.getChildren().add(championLine(season.leaders(you), table));
        }
        setTop(head);

        setCenter(new StackPane(body(table, true, !over), overlay));

        // ---- abajo: borrar a la izquierda; volver y la accion a la derecha ----
        final Button delete = new Button(NeoText.get("season.delete"));
        delete.getStyleClass().add("btn-danger");
        delete.setMinWidth(Region.USE_PREF_SIZE);
        delete.setOnAction(e -> {
            overlay.setOnBackgroundClick(overlay::hide);
            overlay.show(new ConfirmDialog(NeoText.get("season.delete"),
                    NeoText.get("season.delete.confirm", season.label()),
                    List.of(NeoText.get("questPick.delete.yes"), NeoText.get("common.cancel")), 1,
                    choice -> {
                        overlay.hide();
                        if (choice != null && choice == 0) {
                            season.delete();
                            actions.deleted();
                        }
                    }));
        });

        final Button back = new Button(NeoText.get("common.back"));
        back.getStyleClass().add("btn-secondary");
        back.setMinWidth(Region.USE_PREF_SIZE);
        back.setOnAction(e -> actions.back());

        final Region gap = new Region();
        HBox.setHgrow(gap, Priority.ALWAYS);
        final HBox footer = new HBox(12, delete, gap, back);
        footer.setAlignment(Pos.CENTER_LEFT);
        footer.getStyleClass().add("home-footer");
        footer.setPadding(new Insets(14, 30, 22, 30));

        if (season.canStartNext()) {
            final Button next = new Button(NeoText.get("season.next", season.started() + 1, season.total()));
            next.getStyleClass().addAll("btn-primary", "btn-play");
            next.setId("season-next");
            next.setMinWidth(Region.USE_PREF_SIZE);
            next.setOnAction(e -> actions.nextDraft(season));
            footer.getChildren().add(next);
        } else if (!over && season.currentEvent() != null) {
            final Button open = new Button(NeoText.get("events.open"));
            open.getStyleClass().addAll("btn-primary", "btn-play");
            open.setMinWidth(Region.USE_PREF_SIZE);
            open.setOnAction(e -> actions.openCurrent(season.currentEvent()));
            footer.getChildren().add(open);
        }
        setBottom(footer);
    }

    /**
     * La tabla y su nota: la de una temporada, o la de un draft suelto
     * ({@link DraftStandingsScreen}).
     *
     * <p>El nombre de cada rival va en verde si le has ganado en el draft en curso
     * y en rojo si te gano (Discord, 22-12-2026: jugando a lo largo de varios dias
     * no te acuerdas de a quien te has enfrentado ya).
     */
    static Region body(final List<DraftSeason.Standing> table, final boolean seasonColumn,
                       final boolean draftColumn) {
        final GridPane grid = new GridPane();
        grid.getStyleClass().add("season-table");
        grid.setId("season-table");
        grid.setHgap(UiScale.px(26));
        grid.setVgap(UiScale.px(6));
        grid.setAlignment(Pos.TOP_CENTER);
        final ColumnConstraints pos = new ColumnConstraints();
        pos.setHalignment(HPos.RIGHT);
        final ColumnConstraints who = new ColumnConstraints();
        who.setHgrow(Priority.ALWAYS);
        who.setMinWidth(UiScale.px(220));
        final ColumnConstraints total = new ColumnConstraints();
        total.setHalignment(HPos.CENTER);
        final ColumnConstraints now = new ColumnConstraints();
        now.setHalignment(HPos.CENTER);
        grid.getColumnConstraints().addAll(pos, who, total, now);

        grid.addRow(0, header("#"), header(NeoText.get("season.col.player")),
                header(seasonColumn ? NeoText.get("season.col.season") : ""),
                header(draftColumn ? NeoText.get("season.col.draft") : ""));
        int row = 1;
        for (final DraftSeason.Standing s : table) {
            final Label p = cell(String.valueOf(s.position), s);
            final Label n = cell(s.shown(), s);
            if (draftColumn && s.versusYou != 0) {
                // Le ganaste o te gano EN ESTE DRAFT: por color y con la marca.
                n.setText(s.shown() + (s.versusYou > 0 ? "  ✓" : "  ✗"));
                n.getStyleClass().removeAll("season-first");
                n.getStyleClass().add(s.versusYou > 0 ? "season-beaten" : "season-lost");
            }
            final Label t = cell(seasonColumn ? s.wins + " - " + s.losses : "", s);
            final Label d = cell(draftColumn ? s.draftWins + " - " + s.draftLosses : "", s);
            grid.addRow(row++, p, n, t, d);
        }

        final Label note = new Label(NeoText.get("season.simulated"));
        note.getStyleClass().add("caption");
        note.setWrapText(true);
        note.setMaxWidth(UiScale.px(640));

        final VBox body = new VBox(16, grid, note);
        body.setAlignment(Pos.TOP_CENTER);
        body.setPadding(new Insets(6, 30, 10, 30));
        body.setMaxWidth(UiScale.px(760));
        final StackPane centred = new StackPane(body);
        centred.setAlignment(Pos.TOP_CENTER);
        final ScrollPane scroll = new ScrollPane(centred);
        scroll.getStyleClass().add("dialog-scroll");
        scroll.setFitToWidth(true);
        scroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        return scroll;
    }

    /** "¡Has ganado la temporada!" o "Campeon: X", y tu puesto. */
    private static Region championLine(final List<DraftSeason.Standing> leaders,
                                       final List<DraftSeason.Standing> table) {
        DraftSeason.Standing me = null;
        boolean youLead = false;
        final StringBuilder names = new StringBuilder();
        for (final DraftSeason.Standing s : leaders) {
            if (s.isYou()) {
                youLead = true;
            }
            if (names.length() > 0) {
                names.append(" · ");
            }
            names.append(s.shown());
        }
        for (final DraftSeason.Standing s : table) {
            if (s.isYou()) {
                me = s;
            }
        }
        final Label champ = new Label(youLead ? NeoText.get("season.championYou")
                : NeoText.get("season.champion", names.toString()));
        champ.getStyleClass().addAll("season-champion", youLead ? "draft-won" : "draft-live");
        final VBox box = new VBox(2, champ);
        box.setAlignment(Pos.CENTER);
        if (me != null && !youLead) {
            final Label place = new Label(NeoText.get("season.yourPlace", me.position, me.wins, me.losses));
            place.getStyleClass().add("caption");
            box.getChildren().add(place);
        }
        return box;
    }

    private static Label header(final String text) {
        final Label l = new Label(text);
        l.getStyleClass().add("caption");
        return l;
    }

    private static Label cell(final String text, final DraftSeason.Standing s) {
        final Label l = new Label(text);
        l.getStyleClass().add("season-cell");
        if (s.isYou()) {
            l.getStyleClass().add("season-you");
        }
        if (s.leads()) {
            l.getStyleClass().add("season-first");
        }
        return l;
    }
}
