package forge.neo.card;

import java.util.ArrayList;
import java.util.List;

import forge.game.card.CardView;
import forge.game.zone.ZoneType;

/**
 * <b>Con que cartas ha mutado una criatura</b> (Discord, 31-12-2026: <i>"the mutated
 * creature doesn't show as Attached to It, which would make it difficult to keep up
 * with all that's mutated onto a creature"</i>). En la mesa solo se ve la de arriba, y
 * las habilidades que tiene salen tambien de las de debajo. No son enganchadas: el motor
 * las publica aparte, en {@code getMergedCardsCollection}. Java puro: PC y Android.
 */
public final class MutatePile {

    private MutatePile() {
    }

    /** Las de debajo, en su orden, sin la que se ve; vacia si no ha mutado. */
    public static List<CardView> under(final CardView card) {
        final List<CardView> out = new ArrayList<>();
        if (card == null || card.getZone() != ZoneType.Battlefield) {
            return out;
        }
        try {
            boolean top = true;
            for (final CardView c : card.getMergedCardsCollection()) {
                // La primera es la de arriba, la que ya se esta viendo.
                if (!top && c != null && c.getCurrentState() != null && !c.isFaceDown()) {
                    out.add(c);
                }
                top = false;
            }
        } catch (final RuntimeException e) {
            // La partida la estaba cambiando: con lo leido basta, al reabrir sale entera.
            return out;
        }
        return out;
    }
}
