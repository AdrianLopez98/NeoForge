package forge.neo.match;

import java.util.ArrayList;
import java.util.List;

import forge.game.ability.ApiType;
import forge.game.card.Card;
import forge.game.player.Player;
import forge.game.replacement.ReplacementEffect;
import forge.game.replacement.ReplacementType;
import forge.game.spellability.SpellAbility;
import forge.game.zone.ZoneType;
import forge.gamemodes.match.input.Input;
import forge.gamemodes.match.input.NeoPaymentPeek;
import forge.interfaces.IGameController;
import forge.neo.NeoText;
import forge.neo.card.CardText;
import forge.player.PlayerControllerHuman;

/**
 * <b>Que carta pide este pago, y pagarlo sin estropearlo</b> (GitHub, 19-12-2026,
 * con varias Mana Vault): <i>"Nothing indicates which Mana Vault the {4} payment
 * applies to"</i>, y <i>"the mana auto-payer often taps untapped Mana Vaults to
 * pay for the tapped ones, netting nothing"</i>.
 *
 * <p>Son dos cosas, y las dos solo en el pago que pide un EFECTO (el
 * mantenimiento, eco, "puedes pagar..."), que es donde pagar o no es la
 * decision:
 *
 * <ul>
 *   <li>{@link #line}: el aviso del motor dice solo "Pagar {4}". Aqui se anyade
 *       la carta, y si lo que hace es enderezarse a si misma, si esta girada: el
 *       disparo de Mana Vault salta tambien por las que ya estan enderezadas (lo
 *       dice su texto), y pagar por esas no hace nada. Entre dos giradas da
 *       igual cual sea.</li>
 *   <li>{@link #payGently}: "Auto" paga sin las fuentes que no se enderezan solas
 *       (Mana Vault, Grim Monolith, Basalt Monolith) si con lo demas llega. Si no
 *       llega, como siempre.</li>
 * </ul>
 *
 * <p>El invitado en red no tiene el pago del motor: ahi nada cambia. Sin JavaFX:
 * lo usa Android por el jar. {@code paysourcecheck}.
 */
public final class PaySource {

    private PaySource() {
    }

    /** La linea que falta en el aviso de este pago, o {@code null} si no es uno de esos. */
    public static String line(final IGameController controller) {
        try {
            return controller instanceof PlayerControllerHuman human
                    ? line(human.getInputQueue().getInput()) : null;
        } catch (final RuntimeException e) {
            return null;
        }
    }

    static String line(final Input input) {
        if (input == null || !NeoPaymentPeek.isEffectPayment(input)) {
            return null;
        }
        final SpellAbility sa = NeoPaymentPeek.paidFor(input);
        final Card host = sa == null ? null : sa.getHostCard();
        if (host == null) {
            return null;
        }
        final String name = CardText.nameOf(host.getView());
        if (name == null || name.isBlank()) {
            return null;
        }
        return NeoText.get(!untapsItself(sa) ? "pay.for"
                : host.isTapped() ? "pay.for.tapped" : "pay.for.untapped", name);
    }

    /** "Si lo haces, endereza este artefacto". */
    private static boolean untapsItself(final SpellAbility sa) {
        return sa.getApi() == ApiType.Untap && "Self".equals(sa.getParam("Defined"))
                && sa.getHostCard().isInPlay();
    }

    /** Si la carta no se endereza en tu paso de enderezar, por su propio texto. */
    static boolean staysTapped(final Card card) {
        for (final ReplacementEffect re : card.getReplacementEffects()) {
            if (re.getMode() == ReplacementType.Untap && "CantHappen".equals(re.getParam("Layer"))
                    && "Card.Self".equals(re.getParam("ValidCard"))) {
                return true;
            }
        }
        return false;
    }

    /**
     * Pulsar "Auto" en este pago sin girar lo que luego no se endereza. Solo
     * actua si el "Auto" de siempre giraria alguna de esas y sin ellas tambien
     * llega. En el hilo que manda las ordenes del jugador.
     *
     * @return false si no hace falta: que se pulse el "Auto" de siempre
     */
    public static boolean payGently(final Object pending) {
        try {
            final List<SpellAbility> plan = pending instanceof Input in ? gentlePlan(in) : null;
            return plan != null && NeoPaymentPeek.payWith((Input) pending, plan);
        } catch (final RuntimeException e) {
            return false;
        }
    }

    /** Con que se pagaria, o {@code null} si vale el "Auto" de siempre. */
    static List<SpellAbility> gentlePlan(final Input input) {
        if (!NeoPaymentPeek.isEffectPayment(input)) {
            return null;
        }
        final Player payer = NeoPaymentPeek.payer(input);
        final Iterable<Card> usual = payer == null ? null : NeoPaymentPeek.autoPlan(input);
        if (usual == null) {
            return null;
        }
        boolean wasteful = false;
        for (final Card c : usual) {
            wasteful |= staysTapped(c);
        }
        if (!wasteful) {
            return null;
        }
        final List<Card> keep = new ArrayList<>();
        for (final Card c : payer.getCardsIn(ZoneType.Battlefield)) {
            if (staysTapped(c)) {
                keep.add(c);
            }
        }
        return NeoPaymentPeek.planWithout(input, keep);
    }
}
