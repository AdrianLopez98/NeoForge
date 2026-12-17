package forge.neo.match;

import forge.game.ability.AbilityUtils;
import forge.game.ability.ApiType;
import forge.game.card.Card;
import forge.game.card.CardCollectionView;
import forge.game.card.CardLists;
import forge.game.cost.Cost;
import forge.game.player.Player;
import forge.game.spellability.SpellAbility;
import forge.game.trigger.WrappedAbility;
import forge.game.zone.ZoneType;

/**
 * <b>Girar Lotus Field antes de sacrificar</b> (itch.io, 16-12-2026: <i>"I
 * don't seem to be able to tap my Lotus field before I select what I
 * sacrifice. I have a lands untapper"</i>).
 *
 * <p>Con Lotus Field enderezada (Spelunking, Amulet of Vigor) y su disparo de
 * "sacrifica dos tierras" en el stack, lo suyo es girar por mana lo que vas a
 * sacrificar. Pero el pase automatico de Forge ({@code AvailableActions}) no
 * cuenta las habilidades de mana: si no habia nada mas que hacer, el disparo
 * se resolvia solo.
 *
 * <p>Y lo mismo con las que <b>devuelven una tierra a la mano</b> (Simic Growth
 * Chamber y las demas "bouncelands", desde el 17-12-2026): girar la que vas a
 * devolver es mana gratis.
 *
 * <p>La regla, estrecha a proposito: lo de <b>arriba</b> del stack es
 * <b>tuyo</b>, al resolverse te hace <b>sacrificar</b> o <b>devolver a la
 * mano</b>, y tienes una <b>tierra</b> de las que valen para eso que puedes
 * girar por mana ahora mismo. Con todas giradas no para, asi que se acaba solo.
 * Que tierras valen lo dice el motor ({@code SacValid}, {@code ChangeType}).
 * Devolver "un permanente" (Kor Skyfisher) no cuenta: seria pararse siempre.
 *
 * <p>Hermano de {@link SacOutlets} y {@link KeptMana}: el mismo enganche en
 * {@code SafeActions.Guarded}, en el hilo de la partida.
 * {@code -Dneo.landsacmana=false} lo apaga. {@code run.cmd landsaccheck}.
 */
public final class LandSacMana {

    private LandSacMana() {
    }

    private static boolean enabled() {
        return !"false".equalsIgnoreCase(System.getProperty("neo.landsacmana"));
    }

    /** ¿Hay que quedarse la prioridad para girar lo que se va a sacrificar? Nunca lanza. */
    static boolean evaluate(final Player p) {
        if (!enabled() || p == null) {
            return false;
        }
        try {
            if (p.getGame().getStack().isEmpty()) {
                return false;
            }
            SpellAbility top = p.getGame().getStack().peekAbility();
            if (top == null || !p.equals(top.getActivatingPlayer())) {
                return false;
            }
            if (top instanceof WrappedAbility wrapped) {
                top = wrapped.getWrappedAbility();
            }
            for (SpellAbility sa = top; sa != null; sa = sa.getSubAbility()) {
                if (sa.getApi() == ApiType.Sacrifice && sacrificesTappableLand(sa, p)
                        || sa.getApi() == ApiType.ChangeZone && returnsTappableLand(sa, p)) {
                    return true;
                }
            }
            return false;
        } catch (final RuntimeException e) {
            // Mirar no puede tumbar la partida: sin veredicto, como siempre.
            System.out.println("[neo] no se pudo mirar el sacrificio de tierras: " + e);
            return false;
        }
    }

    private static boolean sacrificesTappableLand(final SpellAbility sa, final Player p) {
        final String valid = sa.getParamOrDefault("SacValid", "Self");
        if ("Self".equals(valid) || sa.usesTargeting()
                || !AbilityUtils.getDefinedPlayers(sa.getHostCard(), sa.getParam("Defined"), sa).contains(p)) {
            return false;
        }
        return anyTappableLand(matching(valid.replace(" & ", ","), sa, p), p);
    }

    /** "Devuelve una tierra que controles a la mano de su propietario", elegida al resolverse. */
    private static boolean returnsTappableLand(final SpellAbility sa, final Player p) {
        if (!sa.hasParam("ChangeType") || sa.usesTargeting()
                || !"Battlefield".equals(sa.getParam("Origin")) || !"Hand".equals(sa.getParam("Destination"))
                || !isMe(sa, "DefinedPlayer", p) || !isMe(sa, "Chooser", p)) {
            return false;
        }
        final CardCollectionView cards = matching(sa.getParam("ChangeType"), sa, p);
        // Kor Skyfisher ("un permanente") vale tambien para si mismo: no es cosa de tierras.
        return cards.allMatch(Card::isLand) && anyTappableLand(cards, p);
    }

    /** Sin el parametro eres tu, que es quien controla la habilidad. */
    private static boolean isMe(final SpellAbility sa, final String param, final Player p) {
        return !sa.hasParam(param)
                || AbilityUtils.getDefinedPlayers(sa.getHostCard(), sa.getParam(param), sa).contains(p);
    }

    private static CardCollectionView matching(final String valid, final SpellAbility sa, final Player p) {
        return CardLists.getValidCards(p.getCardsIn(ZoneType.Battlefield), valid, p, sa.getHostCard(), sa);
    }

    private static boolean anyTappableLand(final CardCollectionView cards, final Player p) {
        for (final Card c : cards) {
            if (!c.isLand() || c.isTapped() || c.isPhasedOut() || (c.isCreature() && c.isSick())) {
                continue;
            }
            for (final SpellAbility ma : c.getManaAbilities()) {
                final Cost cost = ma.getPayCosts();
                ma.setActivatingPlayer(p);
                if (cost != null && cost.hasTapCost() && ma.canPlay()) {
                    return true;
                }
            }
        }
        return false;
    }
}
