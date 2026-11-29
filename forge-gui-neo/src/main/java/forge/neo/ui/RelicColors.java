package forge.neo.ui;

import forge.card.MagicColor;
import forge.neo.NeoText;
import forge.neo.ascent.AscentRelic;
import javafx.geometry.Pos;
import javafx.scene.control.Label;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Region;

/**
 * <b>De que color es una reliquia de Ascenso</b> (Discord, 29-11-2026: <i>"Is
 * there a way to see for each relic which colors it's associated with"</i>).
 *
 * <p>El color lo declara el catalogo ({@link AscentRelic#getColors()}), no la
 * carta: lleva {@code ManaCost:no cost} y para el motor es incolora. Un
 * puntito por color, en el orden de siempre (WUBRG), junto al nombre; las que
 * salen para todos los mazos no llevan nada. En las pastillas el puntito se
 * come el relleno de la izquierda, asi que la pastilla mide lo mismo.
 */
public final class RelicColors {

    private RelicColors() {
    }

    /** Lado de cada puntito, en px. */
    private static final double DOT = 10;
    private static final double DOT_GAP = 2;
    private static final double TEXT_GAP = 4;
    /** El relleno izquierdo de {@code .ascent-pill-base}. */
    private static final double PILL_LEFT = 16;

    private static final byte[] ORDER = {MagicColor.WHITE, MagicColor.BLUE, MagicColor.BLACK,
            MagicColor.RED, MagicColor.GREEN};
    private static final String[] CLASSES = {"mana-w", "mana-u", "mana-b", "mana-r", "mana-g"};

    /** Los puntitos, o null si la reliquia sale para cualquier mazo. */
    public static Region marker(final AscentRelic relic) {
        final byte colors = relic == null ? 0 : relic.getColors();
        if (colors == 0) {
            return null;
        }
        final HBox box = new HBox(DOT_GAP);
        box.setAlignment(Pos.CENTER);
        for (int i = 0; i < ORDER.length; i++) {
            if ((colors & ORDER[i]) != 0) {
                final Region dot = new Region();
                dot.getStyleClass().addAll("relic-dot", CLASSES[i]);
                dot.setMinSize(DOT, DOT);
                dot.setPrefSize(DOT, DOT);
                dot.setMaxSize(DOT, DOT);
                box.getChildren().add(dot);
            }
        }
        return box;
    }

    /** El marcador delante del nombre de la reliquia, con su explicacion al pasar el raton. */
    public static void decorate(final Label name, final AscentRelic relic) {
        final Region m = marker(relic);
        if (m == null) {
            return;
        }
        name.setGraphic(m);
        name.setGraphicTextGap(TEXT_GAP + 1);
        Tooltip.install(name, new Tooltip(NeoText.get("ascent.relic.colorHint")));
    }

    /** Lo mismo en una pastilla, sin cambiar lo que mide. */
    public static void decorateChip(final Label chip, final AscentRelic relic) {
        final Region m = marker(relic);
        if (m == null) {
            return;
        }
        final int n = ((HBox) m).getChildren().size();
        final double used = n * DOT + (n - 1) * DOT_GAP + TEXT_GAP;
        chip.setGraphic(m);
        chip.setGraphicTextGap(TEXT_GAP);
        chip.setStyle("-fx-padding: 6 16 6 " + Math.max(2, PILL_LEFT - used) + ";");
        Tooltip.install(chip, new Tooltip(NeoText.get("ascent.relic.colorHint")));
    }
}
