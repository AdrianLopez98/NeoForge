package forge.neo.draft;

import forge.card.CardEdition;
import forge.card.DraftOptions;
import forge.gamemodes.limited.BoosterDraft;
import forge.gamemodes.limited.IBoosterDraft;
import forge.neo.NeoText;

/**
 * "4 jugadores, dos cartas por turno": el aviso de los drafts en los que no se coge
 * una carta cada vez (Discord, 28-12-2026: <i>"it took me a second to recognize
 * that"</i>, con las Tortugas Ninja).
 *
 * <p>La regla es de Forge ({@code DoublePick} y {@code RecommendedPodSize} de la
 * edicion) y se aplicaba sola, sin decirlo en ningun sitio. Aqui solo se lee.
 */
public final class PickNote {

    private PickNote() {
    }

    /**
     * Antes de empezar, con la expansion elegida. En una mezcla manda la primera,
     * que es la que mira {@code BoosterDraft.createDraft}.
     *
     * @return null si es un draft normal: ocho en la mesa y una carta cada vez
     */
    public static String of(final CardEdition edition) {
        if (edition == null) {
            return null;
        }
        final DraftOptions options = edition.getDraftOptions();
        final int pod = options.getRecommendedPodSize();
        final DraftOptions.DoublePick rule = options.isDoublePick(pod);
        return rule == DraftOptions.DoublePick.ALWAYS && pod != 8 ? NeoText.get("draft.picks.pod", pod) : text(rule);
    }

    /** Con el draft en marcha. La de "solo la primera" calla en cuanto se ha hecho. */
    static String of(final IBoosterDraft draft, final int pick) {
        if (!(draft instanceof BoosterDraft d)) {
            return null;
        }
        final DraftOptions.DoublePick rule = d.getDefaultPicks(d.getPodSize());
        return rule == DraftOptions.DoublePick.FIRST_PICK && pick > 2 ? null : text(rule);
    }

    private static String text(final DraftOptions.DoublePick rule) {
        return switch (rule) {
            case ALWAYS -> NeoText.get("draft.picks.two");
            case FIRST_PICK -> NeoText.get("draft.picks.first");
            default -> null;
        };
    }

    /** El texto de siempre, con el aviso detras si lo hay. */
    public static String after(final String base, final String note) {
        return note == null ? base : base + "  \u00b7  " + note;
    }
}
