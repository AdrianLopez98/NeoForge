package forge.neo.ui;

import java.util.ArrayList;
import java.util.List;

import forge.deck.Deck;
import forge.neo.NeoSettings;
import forge.neo.NeoText;
import forge.neo.match.NeoFormat;
import forge.neo.tournament.NeoTournament;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;

/**
 * Montar un cuadro nuevo: con qué mazo y de cuántos participantes.
 *
 * <p>No hay nada más que preguntar: el resto del cuadro lo genera el motor
 * ({@code DeckgenUtil.generateCommanderDeck}, el mismo de "Generame uno" en
 * la auditoría del motor, apartado B6), cada uno con SU mazo fijo — nadie cambia de mazo entre
 * rondas — y a partir de ahí es eliminación directa hasta que salga un
 * campeón. Las partidas en las que no juegas se resuelven solas, de verdad.
 */
public class TournamentSetupScreen extends StackPane {

    /** Que puede hacer el jugador desde aqui. */
    public interface Actions {
        /** {@code rivalPool} null: los rivales los genera el motor. */
        void start(Deck deck, int size, NeoFormat format, List<Deck> rivalPool);

        void back();
    }

    private final Overlay overlay = new Overlay();
    private final Button deckButton = new Button();
    private final Button startButton = new Button(NeoText.get("tournament.start"));
    private Deck chosen;
    private int size;
    private NeoFormat format = NeoFormat.COMMANDER;
    /** De donde salen los mazos de los rivales: "" generados, o la clave de una lista. */
    private String rivalsKey = forge.neo.tournament.TournamentRivals.GENERATED;
    private java.util.Map<String, List<Deck>> rivalPools = java.util.Collections.emptyMap();
    private int rivalsPlayable;
    private final Button rivalsGenerated = new Button(NeoText.get("tournament.rivals.generated"));
    private final javafx.scene.control.MenuButton rivalsFrom = new javafx.scene.control.MenuButton();
    private final Label rivalsNote = new Label();

    public TournamentSetupScreen(final double tileWidth, final Actions actions) {
        getStyleClass().addAll("table-root", "home");

        size = clamp(NeoSettings.getInt(NeoSettings.TOURNAMENT_SIZE, NeoTournament.DEFAULT_SIZE));

        final Label title = new Label(NeoText.get("tournament.setup.title"));
        title.getStyleClass().add("home-title");
        final Label subtitle = new Label(NeoText.get("tournament.setup.desc"));
        subtitle.getStyleClass().add("home-subtitle");
        subtitle.setWrapText(true);
        subtitle.setMaxWidth(UiScale.px(620));
        final VBox header = new VBox(6, title, subtitle);
        header.setAlignment(Pos.CENTER);
        header.setPadding(new Insets(28, 30, 10, 30));

        deckButton.getStyleClass().add("btn-primary");
        deckButton.setMinWidth(Region.USE_PREF_SIZE);
        deckButton.setOnAction(e -> pickDeck());
        refreshDeckButton();

        final VBox centre = new VBox(18, formatChoice(), deckButton, sizeChoice(), rivalsChoice());
        centre.setAlignment(Pos.CENTER);
        centre.setPadding(new Insets(10, 30, 10, 30));

        startButton.getStyleClass().add("btn-primary");
        startButton.setMinWidth(Region.USE_PREF_SIZE);
        startButton.setDisable(true);
        startButton.setOnAction(e -> {
            if (chosen != null) {
                actions.start(chosen, size, format, rivalsKey.isEmpty() ? null
                        : rivalPools.getOrDefault(rivalsKey, java.util.Collections.emptyList()));
            }
        });

        final Button back = new Button(NeoText.get("common.back"));
        back.getStyleClass().add("btn-secondary");
        back.setMinWidth(Region.USE_PREF_SIZE);
        back.setOnAction(e -> actions.back());

        // Volver, abajo a la derecha y junto a la accion principal: el mismo
        // sitio en todas las pantallas (las notas de diseño, principio 12).
        final HBox buttons = new HBox(12, back, startButton);
        buttons.setAlignment(Pos.CENTER_RIGHT);
        buttons.setPadding(new Insets(10, 30, 26, 30));

        final BorderPane layout = new BorderPane();
        layout.setTop(header);
        layout.setCenter(centre);
        layout.setBottom(buttons);
        getChildren().addAll(layout, overlay);

        CardZoom.install(this);
        loadRivals();
    }

    private void refreshDeckButton() {
        deckButton.setText(chosen == null
                ? NeoText.get("tournament.pickDeck")
                : NeoText.get("tournament.chosenDeck", chosen.getName()));
        startButton.setDisable(chosen == null || (!rivalsKey.isEmpty() && rivalsPlayable <= 0));
    }

    private void pickDeck() {
        final List<Deck> mine = new ArrayList<>();
        final List<Deck> stock = new ArrayList<>();
        for (final Deck d : format.decks()) {
            if (format.isMine(d)) {
                mine.add(d);
            } else {
                stock.add(d);
            }
        }
        final DeckPickerDialog picker = new DeckPickerDialog(NeoText.get("tournament.pickDeck"),
                mine, stock, 150,
                picked -> {
                    overlay.hide();
                    // null es el boton "Al azar": se tira ahora, porque el
                    // torneo juega todo el cuadro con el mismo mazo y el boton
                    // tiene que decir cual. Antes se ignoraba y no hacia nada.
                    final Deck d = picked != null ? picked : DeckPickerDialog.anyOf(mine, stock);
                    if (d != null) {
                        chosen = d;
                        refreshDeckButton();
                    }
                },
                overlay::hide);
        overlay.setOnBackgroundClick(overlay::hide);
        overlay.show(picker);
    }

    /**
     * Commander, Estándar o Pauper. Cambiar de formato resetea el mazo elegido: uno
     * de Commander no es un mazo legal de Estándar, ni al revés, así que
     * dejarlo puesto invitaría a arrancar el torneo con un mazo que ya no
     * corresponde a lo que se ve en pantalla.
     */
    private Region formatChoice() {
        final Label label = new Label(NeoText.get("tournament.format"));
        label.getStyleClass().add("caption");

        final HBox row = new HBox(4);
        row.setAlignment(Pos.CENTER);
        final List<Button> buttons = new ArrayList<>();
        // Pauper desde el 29-11-2026 (Discord): todos los rivales juegan Pauper.
        final NeoFormat[] options = {NeoFormat.COMMANDER, NeoFormat.ESTANDAR, NeoFormat.PAUPER};
        for (final NeoFormat f : options) {
            final Button b = new Button(f.getLabel());
            b.getStyleClass().add("segment");
            b.setMinWidth(Region.USE_PREF_SIZE);
            b.pseudoClassStateChanged(SELECTED, f == format);
            b.setOnAction(e -> {
                if (f != format) {
                    format = f;
                    chosen = null;
                    loadRivals();
                    refreshDeckButton();
                }
                for (final Button other : buttons) {
                    other.pseudoClassStateChanged(SELECTED, other == b);
                }
            });
            buttons.add(b);
            row.getChildren().add(b);
        }

        final VBox box = new VBox(4, label, row);
        box.setAlignment(Pos.CENTER);
        return box;
    }

    /** El tamaño del cuadro: 4 u 8, en botones exclusivos como el resto del menú. */
    private Region sizeChoice() {
        final Label label = new Label(NeoText.get("tournament.size"));
        label.getStyleClass().add("caption");

        final HBox row = new HBox(4);
        // Igual que el resto de la pantalla va en un VBox (a diferencia de
        // HomeScreen, que mete este mismo patron dentro de un HBox): un VBox
        // ESTIRA a sus hijos al ancho completo, y una fila sin alineacion
        // propia se empaqueta pegada a la izquierda del hueco entero.
        row.setAlignment(Pos.CENTER);
        final List<Button> buttons = new ArrayList<>();
        for (final int n : NeoTournament.SIZES) {
            final Button b = new Button(String.valueOf(n));
            b.getStyleClass().add("segment");
            b.setMinWidth(Region.USE_PREF_SIZE);
            b.pseudoClassStateChanged(SELECTED, n == size);
            b.setOnAction(e -> {
                size = n;
                NeoSettings.setInt(NeoSettings.TOURNAMENT_SIZE, n);
                NeoSettings.save();
                for (final Button other : buttons) {
                    other.pseudoClassStateChanged(SELECTED, other == b);
                }
            });
            buttons.add(b);
            row.getChildren().add(b);
        }

        final VBox box = new VBox(4, label, row);
        box.setAlignment(Pos.CENTER);
        return box;
    }

    /**
     * DE DONDE SACAN SU MAZO LOS RIVALES (Discord, 09-12-2026): generados por
     * el motor, como siempre, o al azar de una lista — las mismas que el "Al
     * azar de…" del rival en una partida normal, colecciones incluidas. Ver
     * {@link forge.neo.tournament.TournamentRivals}.
     */
    private Region rivalsChoice() {
        final Label label = new Label(NeoText.get("tournament.rivals"));
        label.getStyleClass().add("caption");

        rivalsGenerated.getStyleClass().add("segment");
        rivalsGenerated.setMinWidth(Region.USE_PREF_SIZE);
        rivalsGenerated.setOnAction(e -> chooseRivals(forge.neo.tournament.TournamentRivals.GENERATED));
        rivalsFrom.setId("tournament-rivals-from");
        rivalsFrom.getStyleClass().add("segment");
        rivalsFrom.setMinWidth(Region.USE_PREF_SIZE);

        final HBox row = new HBox(4, rivalsGenerated, rivalsFrom);
        row.setAlignment(Pos.CENTER);

        rivalsNote.getStyleClass().add("home-subtitle");
        rivalsNote.setWrapText(true);
        rivalsNote.setMaxWidth(UiScale.px(560));
        rivalsNote.setAlignment(Pos.CENTER);
        rivalsNote.setTextAlignment(javafx.scene.text.TextAlignment.CENTER);

        final VBox box = new VBox(4, label, row, rivalsNote);
        box.setAlignment(Pos.CENTER);
        return box;
    }

    /** Las listas de este formato y lo que estaba elegido para el. */
    private void loadRivals() {
        rivalPools = forge.neo.tournament.TournamentRivals.pools(format);
        rivalsFrom.getItems().clear();
        for (final java.util.Map.Entry<String, List<Deck>> e : rivalPools.entrySet()) {
            if (e.getValue().isEmpty()) {
                continue;
            }
            final javafx.scene.control.MenuItem item = new javafx.scene.control.MenuItem(
                    NeoText.get("picker.randomFrom.item",
                            forge.neo.tournament.TournamentRivals.label(e.getKey()), e.getValue().size()));
            final String key = e.getKey();
            item.setOnAction(ev -> chooseRivals(key));
            rivalsFrom.getItems().add(item);
        }
        rivalsFrom.setDisable(rivalsFrom.getItems().isEmpty());
        String saved = forge.neo.tournament.TournamentRivals.saved(format);
        // -Dneo.tournament.rivals=c:Nombre (solo pruebas): como elegirla en el menu.
        final String forced = System.getProperty("neo.tournament.rivals");
        if (forced != null) {
            saved = forced;
        }
        if (!saved.isEmpty() && rivalPools.getOrDefault(saved, java.util.Collections.emptyList()).isEmpty()) {
            // La lista ya no existe o se ha vaciado: vuelta a lo de siempre.
            saved = forge.neo.tournament.TournamentRivals.GENERATED;
        }
        applyRivals(saved);
    }

    private void chooseRivals(final String key) {
        applyRivals(key);
        forge.neo.tournament.TournamentRivals.save(format, key);
        refreshDeckButton();
    }

    private void applyRivals(final String key) {
        rivalsKey = key == null ? forge.neo.tournament.TournamentRivals.GENERATED : key;
        final boolean generated = rivalsKey.isEmpty();
        rivalsGenerated.pseudoClassStateChanged(SELECTED, generated);
        rivalsFrom.pseudoClassStateChanged(SELECTED, !generated);
        if (generated) {
            rivalsPlayable = 0;
            rivalsFrom.setText(NeoText.get("picker.randomFrom"));
            rivalsNote.setText(NeoText.get("tournament.rivals.generated.note"));
        } else {
            final List<Deck> pool = rivalPools.getOrDefault(rivalsKey, java.util.Collections.emptyList());
            rivalsPlayable = forge.neo.tournament.TournamentRivals.playable(pool, format).size();
            final String name = forge.neo.tournament.TournamentRivals.label(rivalsKey);
            rivalsFrom.setText(NeoText.get("tournament.rivals.from", name));
            rivalsNote.setText(rivalsPlayable <= 0
                    ? NeoText.get("tournament.rivals.none", name)
                    : NeoText.get("tournament.rivals.from.note", rivalsPlayable));
        }
        if (Boolean.getBoolean("neo.tournament.rivals.log")) {
            System.out.println("[torneo rivales] " + (generated ? "generados" : rivalsKey)
                    + " jugables=" + rivalsPlayable + " listas=" + rivalPools.keySet());
        }
        refreshDeckButton();
    }

    private static int clamp(final int n) {
        int best = NeoTournament.SIZES[0];
        for (final int s : NeoTournament.SIZES) {
            if (s == n) {
                return s;
            }
            if (Math.abs(s - n) < Math.abs(best - n)) {
                best = s;
            }
        }
        return best;
    }

    private static final javafx.css.PseudoClass SELECTED =
            javafx.css.PseudoClass.getPseudoClass("selected");
}
