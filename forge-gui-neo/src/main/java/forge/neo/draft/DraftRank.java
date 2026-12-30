package forge.neo.draft;

import forge.gamemodes.limited.CardRanker;
import forge.item.PaperCard;
import forge.neo.NeoSettings;

/**
 * <b>La nota de draft de una carta</b>, 0-99, de las valoraciones de Forge
 * ({@code CardRanker.getRawScore}, sacadas de {@code res/draft/rankings} por
 * expansion). La usan la pantalla de picks, los premios de Ascenso y Android.
 *
 * <p>{@code null} cuando Forge no tiene dato de esa carta: {@code getRawScore}
 * devuelve entonces {@code SCORE_UNPICKABLE} (-100), y recortado a 0 se leia
 * como "la peor carta del sobre" cuando lo que pasa es que no se sabe (las
 * tierras basicas y las expansiones sin valoracion). Mejor sin pastilla.
 *
 * <p>Java puro y sin API que Android no tenga en la 26.
 */
public final class DraftRank {

    private DraftRank() {
    }

    /**
     * La que se ENSENYA, segun el ajuste ({@link NeoSettings#DRAFT_RATINGS_17L}):
     * la de 17Lands si la tiene, y si no la de Forge. Las CUENTAS (rivales, draft
     * del dia, clasificaciones) van siempre con {@link #of}: tienen que salir
     * iguales a todos, elija cada uno lo que elija.
     */
    public static Integer shown(final PaperCard card) {
        if (card != null && NeoSettings.draftRatings17Lands()) {
            final Integer note = Ratings17Lands.of(card);
            if (note != null) {
                return note;
            }
        }
        return of(card);
    }

    public static Integer of(final PaperCard card) {
        if (card == null) {
            return null;
        }
        try {
            final double raw = CardRanker.getRawScore(card);
            if (raw < 0) {
                return null;
            }
            return (int) Math.round(Math.min(99, raw));
        } catch (final RuntimeException e) {
            return null;
        }
    }
}
