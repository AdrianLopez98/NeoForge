package forge.neo.match;

import java.util.function.Predicate;

import forge.game.card.CardView;
import forge.game.player.PlayerView;
import forge.game.zone.ZoneType;

/**
 * <b>Tu banquillo, a la vista en la partida</b> (Discord, 24-12-2026: <i>"a
 * clickable sideboard icon in-game, similar to the graveyard and exile ...
 * especially for those of us who use them as wishboards"</i>).
 *
 * <p>El motor lo tiene como una zona mas ({@code ZoneType.Sideboard}) y ya sabe
 * quien puede verlo: tu si, un oponente no ({@code CardView.canBeShownTo}). Lo
 * que faltaba era por donde abrirlo. Solo el TUYO: del de los demas no se dice
 * ni cuantas cartas lleva.
 *
 * <p>Pura y compartida con Android por el jar: aqui solo se cuenta.
 */
public final class OwnSideboard {

    private OwnSideboard() {
    }

    /** Cuantas cartas de su banquillo te deja ver el motor; 0 si no lleva. */
    public static int count(final PlayerView owner, final Predicate<CardView> mayView) {
        if (owner == null || mayView == null) {
            return 0;
        }
        int n = 0;
        try {
            for (final CardView c : owner.getCards(ZoneType.Sideboard)) {
                if (c != null && mayView.test(c)) {
                    n++;
                }
            }
        } catch (final RuntimeException e) {
            // La lista es del motor y puede cambiar mientras se lee: ya se
            // contara bien en el siguiente repaso.
            return n;
        }
        return n;
    }
}
