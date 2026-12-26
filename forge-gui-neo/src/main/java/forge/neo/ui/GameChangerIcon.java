package forge.neo.ui;

import forge.item.PaperCard;
import forge.neo.NeoText;
import forge.neo.deck.DeckEditor;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.Pane;
import javafx.scene.layout.StackPane;
import javafx.scene.paint.Color;
import javafx.scene.shape.Arc;
import javafx.scene.shape.ArcType;
import javafx.scene.shape.Circle;
import javafx.scene.shape.Line;
import javafx.scene.shape.StrokeLineCap;

/**
 * El indicador (un reloj de aguja) de las cartas que son <b>Game Changer</b>, en
 * el editor de mazos (Discord, 26-12-2026, Benzmerc: <i>"an Icon on the card in
 * deck builder that shows if the card is a Game changer. Similar to MoxField.
 * It's like a small gage icon in the top left of the card"</i>).
 *
 * <p>Dibujado, como {@link FlagIcon}: escala solo y no depende de la fuente.
 * Quien es Game Changer lo dice {@link DeckEditor#isGameChanger}.
 */
public final class GameChangerIcon {

    private GameChangerIcon() {
    }

    /** El indicador, de este tamanyo. Con su explicacion al pasar el raton. */
    public static Pane of(final double size) {
        final double r = size / 2;
        final Color gold = Color.web("#F0BE62");
        final Circle disc = new Circle(r, r, r - 0.5, Color.web("#0E131A"));
        disc.setStroke(gold);
        disc.setStrokeWidth(Math.max(1, size * 0.06));
        // El arco, abierto por abajo, y la aguja apuntando a lo alto.
        final Arc dial = new Arc(r, r * 1.12, r * 0.56, r * 0.56, -20, 220);
        dial.setType(ArcType.OPEN);
        dial.setFill(null);
        dial.setStroke(gold);
        dial.setStrokeWidth(Math.max(1.2, size * 0.1));
        dial.setStrokeLineCap(StrokeLineCap.ROUND);
        final Line needle = new Line(r, r * 1.18, r * 1.34, r * 0.76);
        needle.setStroke(Color.WHITE);
        needle.setStrokeWidth(Math.max(1.2, size * 0.1));
        needle.setStrokeLineCap(StrokeLineCap.ROUND);
        final Pane icon = new Pane(disc, dial, needle);
        icon.setMinSize(size, size);
        icon.setPrefSize(size, size);
        icon.setMaxSize(size, size);
        Tooltip.install(icon, new Tooltip(NeoText.get("deck.gameChanger")));
        return icon;
    }

    /**
     * Sobre una carta: arriba a la izquierda, a caballo del borde, para no
     * tapar la primera letra del nombre. En las pilas solo asoma esa franja.
     */
    static void onCard(final StackPane tile, final DeckEditor editor, final PaperCard card, final double cardWidth) {
        if (!editor.isGameChanger(card)) {
            return;
        }
        final Pane icon = of(Math.max(14, cardWidth * 0.12));
        tile.getChildren().add(icon);
        StackPane.setAlignment(icon, Pos.TOP_LEFT);
        StackPane.setMargin(icon, new Insets(cardWidth * 0.035, 0, 0, -cardWidth * 0.03));
        // Delante de la carta aunque se levante al pasar el raton.
        icon.setViewOrder(-2);
    }

    /** El velo rojo de una carta que no vale en el formato, sobre la carta y sin cambiar su tamanyo. */
    static void invalidVeil(final StackPane tile, final double cardWidth) {
        final javafx.scene.layout.Region veil = new javafx.scene.layout.Region();
        veil.getStyleClass().add("deck-invalid-veil");
        veil.setMouseTransparent(true);
        veil.setMaxSize(cardWidth, cardWidth * forge.neo.card.CardNode.ASPECT);
        veil.setViewOrder(-1.5);
        tile.getChildren().add(veil);
    }
}
