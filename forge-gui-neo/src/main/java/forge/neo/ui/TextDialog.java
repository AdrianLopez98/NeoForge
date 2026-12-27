package forge.neo.ui;

import forge.neo.NeoText;
import java.util.function.Consumer;

import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;

/**
 * Pedir texto: el nombre de un mazo, o una decklist entera pegada.
 *
 * <p>Son el mismo dialogo con dos tamanyos porque son la misma pregunta. La
 * version grande es la que hace util el importador: se copia el mazo de
 * Moxfield, se pega aqui y ya esta — que es como la gente monta mazos hoy, no
 * carta a carta.
 */
public final class TextDialog {

    private TextDialog() {
    }

    /** Una linea: nombres de mazo y poco mas. */
    public static Region line(final String title, final String prompt, final String initial,
                              final Consumer<String> onAccept, final Runnable onCancel) {
        final TextField field = new TextField(initial == null ? "" : initial);
        field.getStyleClass().add("text-input");
        field.setPrefColumnCount(28);
        // Enter acepta: escribir un nombre y tener que ir al raton molesta.
        field.setOnAction(e -> accept(field.getText(), onAccept));

        final Region box = wrap(title, prompt, field,
                () -> accept(field.getText(), onAccept), onCancel, NeoText.get("common.accept"));
        javafx.application.Platform.runLater(field::requestFocus);
        return box;
    }

    /**
     * Un numero, y solo un numero.
     *
     * <p>Existe aparte de {@link #line} porque el motor <b>no valida, vuelve a
     * preguntar</b>: {@code AbstractGuiGame.getInteger} llama a
     * {@code showInputDialog} dentro de un {@code while (true)} y solo sale con
     * un numero o con una cancelacion. Devolver cualquier otra cosa — una
     * cadena vacia, un "12 " con espacio — deja la partida <b>girando para
     * siempre</b>, sin excepcion y sin aviso. Por eso aqui el campo no deja
     * escribir nada que no sea un digito y Aceptar esta apagado mientras este
     * vacio.
     */
    public static Region number(final String title, final String prompt, final String initial,
                                final Consumer<String> onAccept, final Runnable onCancel) {
        final TextField field = new TextField(initial == null ? "" : initial);
        field.getStyleClass().add("text-input");
        field.setPrefColumnCount(8);
        field.setTextFormatter(new javafx.scene.control.TextFormatter<>(
                c -> c.getControlNewText().matches("\\d*") ? c : null));
        field.setOnAction(e -> {
            if (!field.getText().isEmpty()) {
                accept(field.getText(), onAccept);
            }
        });

        final Region box = wrap(title, prompt, field,
                () -> accept(field.getText(), onAccept), onCancel, NeoText.get("common.accept"),
                field.textProperty().isEmpty());
        javafx.application.Platform.runLater(field::requestFocus);
        return box;
    }

    /**
     * Las notas de un mazo ({@code forge.neo.deck.DeckNotes}): texto libre que
     * se lee como un parrafo (con saltos de linea, partido a lo ancho) y el
     * cursor al final, para seguir escribiendo. No se selecciona todo como en
     * {@link #block}: ahi se pega una lista entera; aqui se anyade una linea.
     */
    public static Region notes(final String title, final String prompt, final String initial,
                               final Consumer<String> onAccept, final Runnable onCancel) {
        final TextArea area = new TextArea(initial == null ? "" : initial);
        area.getStyleClass().add("text-input");
        area.setPrefRowCount(10);
        area.setPrefColumnCount(46);
        area.setWrapText(true);
        area.setTextFormatter(new javafx.scene.control.TextFormatter<>(
                c -> c.getControlNewText().length() <= forge.neo.deck.DeckNotes.MAX ? c : null));

        final Region box = wrap(title, prompt, area,
                () -> accept(area.getText(), onAccept), onCancel, NeoText.get("common.save"));
        javafx.application.Platform.runLater(() -> {
            area.requestFocus();
            area.positionCaret(area.getLength());
        });
        return box;
    }

    /** Un bloque: para pegar o copiar una decklist entera. */
    public static Region block(final String title, final String prompt, final String initial,
                               final String acceptLabel,
                               final Consumer<String> onAccept, final Runnable onCancel) {
        return block(title, prompt, initial, acceptLabel, onAccept, onCancel, null);
    }

    /** Lo mismo con algo a la izquierda del pie: abrir un fichero en vez de pegar. */
    public static Region block(final String title, final String prompt, final String initial,
                               final String acceptLabel,
                               final Consumer<String> onAccept, final Runnable onCancel,
                               final javafx.scene.Node footerLeft) {
        final TextArea area = new TextArea(initial == null ? "" : initial);
        area.getStyleClass().add("text-input");
        area.setPrefRowCount(16);
        area.setPrefColumnCount(46);
        area.setWrapText(false);

        final Region box = wrap(title, prompt, area,
                () -> accept(area.getText(), onAccept), onCancel, acceptLabel, null, footerLeft);
        javafx.application.Platform.runLater(() -> {
            area.requestFocus();
            area.selectAll();
        });
        return box;
    }

    /**
     * Un bloque con una casilla que cambia el texto: exportar el mazo con o
     * sin edicion y numero de coleccionista (Discord, 07-11-2026). La casilla
     * va a la izquierda del pie; al marcarla se rehace el texto con
     * {@code textFor} y se vuelve a dejar seleccionado.
     */
    public static Region blockWithOption(final String title, final String prompt,
                                         final String optionLabel, final boolean optionOn,
                                         final java.util.function.Function<Boolean, String> textFor,
                                         final Consumer<Boolean> onOptionChanged,
                                         final String acceptLabel,
                                         final Consumer<String> onAccept, final Runnable onCancel) {
        final TextArea area = new TextArea(textFor.apply(optionOn));
        area.getStyleClass().add("text-input");
        area.setPrefRowCount(16);
        area.setPrefColumnCount(46);
        area.setWrapText(false);

        final javafx.scene.control.CheckBox option = new javafx.scene.control.CheckBox(optionLabel);
        option.getStyleClass().add("dialog-text");
        option.setSelected(optionOn);
        option.selectedProperty().addListener((obs, was, now) -> {
            area.setText(textFor.apply(now));
            area.requestFocus();
            area.selectAll();
            if (onOptionChanged != null) {
                onOptionChanged.accept(now);
            }
        });

        final Region box = wrap(title, prompt, area,
                () -> accept(area.getText(), onAccept), onCancel, acceptLabel, null, option);
        javafx.application.Platform.runLater(() -> {
            area.requestFocus();
            area.selectAll();
        });
        return box;
    }

    private static void accept(final String text, final Consumer<String> onAccept) {
        if (onAccept != null) {
            onAccept.accept(text);
        }
    }

    private static Region wrap(final String title, final String prompt, final Region input,
                               final Runnable onAccept, final Runnable onCancel,
                               final String acceptLabel) {
        return wrap(title, prompt, input, onAccept, onCancel, acceptLabel, null);
    }

    private static Region wrap(final String title, final String prompt, final Region input,
                               final Runnable onAccept, final Runnable onCancel,
                               final String acceptLabel,
                               final javafx.beans.value.ObservableValue<Boolean> disableAccept) {
        return wrap(title, prompt, input, onAccept, onCancel, acceptLabel, disableAccept, null);
    }

    private static Region wrap(final String title, final String prompt, final Region input,
                               final Runnable onAccept, final Runnable onCancel,
                               final String acceptLabel,
                               final javafx.beans.value.ObservableValue<Boolean> disableAccept,
                               final javafx.scene.Node footerLeft) {
        final Label heading = new Label(title);
        heading.getStyleClass().add("dialog-title");

        final Label hint = new Label(prompt);
        hint.getStyleClass().add("dialog-text");
        hint.setWrapText(true);
        hint.setMaxWidth(UiScale.px(460));

        final Button ok = new Button(acceptLabel);
        ok.getStyleClass().add("btn-primary");
        ok.setOnAction(e -> onAccept.run());
        if (disableAccept != null) {
            ok.disableProperty().bind(javafx.beans.binding.Bindings.createBooleanBinding(
                    disableAccept::getValue, disableAccept));
        }

        final Button cancel = new Button(NeoText.get("common.cancel"));
        cancel.getStyleClass().add("btn-secondary");
        cancel.setOnAction(e -> onCancel.run());

        final Region gap = new Region();
        HBox.setHgrow(gap, Priority.ALWAYS);
        final HBox footer = footerLeft == null
                ? new HBox(10, gap, cancel, ok)
                : new HBox(10, footerLeft, gap, cancel, ok);
        footer.setAlignment(Pos.CENTER_RIGHT);

        final VBox box = new VBox(12, heading, hint, input, footer);
        box.getStyleClass().add("dialog");
        box.setPadding(new Insets(22, 26, 20, 26));
        box.setMaxWidth(Region.USE_PREF_SIZE);
        box.setMaxHeight(Region.USE_PREF_SIZE);
        return box;
    }
}
