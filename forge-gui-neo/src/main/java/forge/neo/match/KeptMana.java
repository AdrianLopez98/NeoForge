package forge.neo.match;

import java.util.Collection;
import java.util.concurrent.atomic.AtomicInteger;

import forge.card.MagicColor;
import forge.game.ability.AbilityKey;
import forge.game.card.Card;
import forge.game.cost.Cost;
import forge.game.player.Player;
import forge.game.replacement.ReplacementLayer;
import forge.game.replacement.ReplacementType;
import forge.game.spellability.SpellAbility;
import forge.game.staticability.StaticAbilityUnspentMana;
import forge.game.zone.ZoneType;

/**
 * <b>Con Kruphix, tus paradas te paran</b> (30-11-2026: <i>"While playing
 * Kruphix, in which I store mana by tapping lands on other peoples turn, if
 * there are no instants able to be cast, the player is unable to tap
 * mana"</i>).
 *
 * <p>Con Kruphix, God of Horizons (o Horizon Stone, Upwelling, los Omnath...)
 * el maná que no gastas no se pierde, así que girar tierras en el turno de los
 * rivales tiene sentido aunque no haya nada que lanzar: lo guardas para el
 * tuyo. Pero el pase automático de "no tienes nada que hacer"
 * ({@code YIELD_AUTO_PASS_NO_ACTIONS}) no cuenta las habilidades de maná como
 * acción, y pasa por encima de las paradas de fase: no había forma de girar
 * nada salvo apagar el pase automático para toda la partida.
 *
 * <p>Aquí: si el maná no se te vacía (la misma pregunta que se hace el motor en
 * {@code ManaPool.willManaBeLostAtEndOfPhase}: un reemplazo {@code LoseMana}
 * para ti, o un estático {@code UnspentMana}), la pila está vacía y tienes
 * una fuente de maná que puedes usar ahora mismo (de un color que se guarde),
 * no se pasa por "no tienes nada que hacer". Lo que se salta lo sigue
 * saltando la parada de fase ({@code skipsPromptForStackOrPhase}, aparte en
 * el motor): <b>te paras justo donde tienes parada, y en ningún otro
 * sitio</b>. Y se acaba solo: con las tierras giradas ya no hay fuente.
 *
 * <p>Se calcula en el hilo de la partida, al empezar la prioridad, en
 * {@link SafeActions.Guarded}; {@code mayAutoPass} solo lee el veredicto.
 * {@code -Dneo.keptmana=false} lo apaga. Se prueba con
 * {@code run.cmd devotioncheck} (mesas 8).
 */
public final class KeptMana {

    private KeptMana() {
    }

    static final boolean ENABLED =
            !"false".equalsIgnoreCase(System.getProperty("neo.keptmana", "true"));

    private static final AtomicInteger HOLDS = new AtomicInteger();

    /** Cuantas prioridades se han parado por esto (para el comprobador). */
    public static int holds() {
        return HOLDS.get();
    }

    public static void resetForTest() {
        HOLDS.set(0);
    }

    /** ¿Hay que quedarse la prioridad para guardar maná? Nunca lanza. */
    static boolean evaluate(final Player p) {
        if (!ENABLED || p == null) {
            return false;
        }
        try {
            if (!p.getGame().getStack().isEmpty()) {
                return false;
            }
            final boolean all = !p.getGame().getReplacementHandler().getReplacementList(
                    ReplacementType.LoseMana, AbilityKey.mapFromAffected(p), ReplacementLayer.Other).isEmpty();
            final Collection<Byte> colors = all ? null : StaticAbilityUnspentMana.getManaToKeep(p);
            if (!all && colors.isEmpty()) {
                return false;
            }
            for (final Card c : p.getCardsIn(ZoneType.Battlefield)) {
                for (final SpellAbility ma : c.getManaAbilities()) {
                    ma.setActivatingPlayer(p);
                    if (usableNow(c, ma) && (all || producesAny(ma, colors))) {
                        HOLDS.incrementAndGet();
                        return true;
                    }
                }
            }
            return false;
        } catch (final RuntimeException e) {
            System.out.println("[neo] no se pudo mirar si el mana se guarda: " + e);
            return false;
        }
    }

    /** Omnath, Locus of Mana guarda solo el verde: una isla no cuenta. */
    private static boolean producesAny(final SpellAbility ma, final Collection<Byte> colors) {
        for (final byte b : colors) {
            if (ma.canProduce(MagicColor.toShortString(b))) {
                return true;
            }
        }
        return false;
    }

    /** Como en {@link HiddenMana}: enderezada, sin mareo si es criatura, y permitida. */
    private static boolean usableNow(final Card c, final SpellAbility ma) {
        final Cost cost = ma.getPayCosts();
        if (cost != null && cost.hasTapCost() && (c.isTapped() || (c.isCreature() && c.isSick()))) {
            return false;
        }
        return ma.canPlay();
    }
}
