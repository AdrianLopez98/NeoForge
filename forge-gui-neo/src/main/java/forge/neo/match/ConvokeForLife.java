package forge.neo.match;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Map;

import forge.card.mana.ManaAtom;
import forge.card.mana.ManaCost;
import forge.card.mana.ManaCostShard;
import forge.game.card.Card;
import forge.game.mana.ManaCostBeingPaid;
import forge.game.player.Player;
import forge.game.spellability.SpellAbility;
import forge.gamemodes.match.input.Input;
import forge.gamemodes.match.input.NeoPaymentPeek;

/**
 * <b>Convocar para lo generico y pagar el {B} con vida</b> (GitHub, 08-12-2026,
 * con K'rrik, Son of Yawgmoth y Hoarding Broodlord {5}{B}{B}{B}: <i>"When tapping
 * for convoke, I get no choice about what color I tap for, and auto pay the
 * black"</i>).
 *
 * <p>Convocar deja que cada criatura pague {1} <b>o</b> un mana de su color
 * (702.51a). El paso de Forge ({@code InputSelectCardsForConvokeOrImprovise})
 * solo pregunta con criaturas de varios colores: con una monocolor paga su
 * color sin preguntar, porque "el mana de color sirve de generico si hace
 * falta". Es verdad salvo cuando ese pip se puede pagar <b>sin mana</b>: con
 * K'rrik ({@code PayLifeInsteadOf:B}, 2 vidas por {B}) o con mana pirexiano. Ahi
 * gastar la criatura en el pip es tirar la jugada: el pip lo pagaba la vida y
 * la criatura el generico, y las tierras quedaban para otro hechizo.
 *
 * <p>No se toca el paso de Forge (regla de oro, y es {@code final}): despues
 * de elegir las criaturas, {@code SafeActions.Guarded} pregunta cuantas de las
 * que han ido a esos pips pasan al generico que aun falta, y reescribe el mapa
 * que devuelve. El motor ({@code CostAdjustment.adjustCostByConvokeOrImprovise})
 * resta del coste lo que diga el mapa, asi que {@code GENERIC} vale igual.
 *
 * <p>Y el pago: con K'rrik y {B} por pagar, el pago automatico no paga solo
 * ({@link #holdsAutoPay}), porque Forge gasta antes los Pantanos que la vida y
 * la vida se paga clicando tu retrato. "Auto" sigue ahi.
 *
 * <p>Sin JavaFX: lo usa Android por el jar. {@code improvisecheck} prueba la
 * cuenta.
 */
public final class ConvokeForLife {

    private ConvokeForLife() {
    }

    /** Si el jugador puede pagar {B} con 2 vidas (K'rrik). */
    public static boolean lifeForBlack(final Player p) {
        try {
            return p != null && p.hasKeyword("PayLifeInsteadOf:B");
        } catch (final RuntimeException e) {
            return false;
        }
    }

    /** Si un pip pagado con una criatura lo podria haber pagado la vida. */
    static boolean lifePayable(final ManaCostShard s, final boolean lifeForBlack) {
        return s != null && (s.isPhyrexian() || (lifeForBlack && s == ManaCostShard.BLACK));
    }

    /**
     * Cuantas criaturas convocadas pueden pasar al generico: las que han ido a
     * un pip que paga la vida, sin pasar del generico que queda tras convocar.
     */
    static int movable(final Collection<ManaCostShard> paid, final ManaCost cost,
                       final boolean lifeForBlack) {
        if (paid == null || paid.isEmpty() || cost == null) {
            return 0;
        }
        final ManaCostBeingPaid left = new ManaCostBeingPaid(cost);
        int n = 0;
        for (final ManaCostShard s : paid) {
            left.decreaseShard(s, 1);
            if (lifePayable(s, lifeForBlack)) {
                n++;
            }
        }
        return Math.min(n, left.getGenericManaAmount());
    }

    /** El mapa con las {@code count} primeras de esas criaturas pagando {1}. */
    static <K> Map<K, ManaCostShard> toGeneric(final Map<K, ManaCostShard> chosen, final int count,
                                               final boolean lifeForBlack) {
        final Map<K, ManaCostShard> out = new LinkedHashMap<>();
        int left = count;
        for (final Map.Entry<K, ManaCostShard> e : chosen.entrySet()) {
            if (left > 0 && lifePayable(e.getValue(), lifeForBlack)) {
                out.put(e.getKey(), ManaCostShard.GENERIC);
                left--;
            } else {
                out.put(e.getKey(), e.getValue());
            }
        }
        return out;
    }

    /** Los pips que se pueden pasar al generico en este convocar, contando la vida que tienes. */
    public static int movable(final Map<Card, ManaCostShard> chosen, final ManaCost cost,
                              final Player payer, final SpellAbility sa) {
        try {
            final boolean life = lifeForBlack(payer);
            int n = movable(chosen.values(), cost, life);
            while (n > 0 && !payer.canPayLife(2 * n, false, sa)) {
                n--;
            }
            return n;
        } catch (final RuntimeException e) {
            return 0;
        }
    }

    /** El mapa con {@code count} de esas criaturas pagando {1}. */
    public static Map<Card, ManaCostShard> toGeneric(final Map<Card, ManaCostShard> chosen,
                                                     final int count, final Player payer) {
        return toGeneric(chosen, count, lifeForBlack(payer));
    }

    /**
     * Si el pago automatico debe quedarse quieto: con K'rrik, {B} por pagar y
     * vida para pagarlo, elegir entre Pantano y vida es tuyo.
     */
    public static boolean holdsAutoPay(final Object input) {
        try {
            if (!(input instanceof Input in)) {
                return false;
            }
            final ManaCostBeingPaid cost = NeoPaymentPeek.costOf(in);
            final Player payer = NeoPaymentPeek.payer(in);
            return cost != null && !cost.isPaid() && lifeForBlack(payer)
                    && cost.hasAnyKind(ManaAtom.BLACK)
                    && payer.canPayLife(2, NeoPaymentPeek.isEffectPayment(in), NeoPaymentPeek.paidFor(in));
        } catch (final RuntimeException e) {
            // Ante la duda, como antes: se paga solo.
            return false;
        }
    }
}
