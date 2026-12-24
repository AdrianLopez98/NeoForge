package forge.neo.ascent;

import com.google.common.collect.Multiset;

import forge.game.card.CardView;
import forge.game.card.CounterEnumType;
import forge.game.card.CounterType;
import forge.game.player.PlayerView;
import forge.game.zone.ZoneType;

/**
 * Lo que el comandante cuesta de mas o de menos: el impuesto que lleva el motor
 * menos lo que le rebaja la reliquia <i>Patient Shell</i> (Discord, 23-12-2026).
 *
 * <p>Solo para ENSENYARLO en la insignia del comandante, en el PC y en Android:
 * quien cobra de verdad es el motor, con el {@code ReduceCost} del guion.
 */
public final class CommanderDiscount {

    private CommanderDiscount() {
    }

    /** Lo que se suma (o se resta, en negativo) al coste impreso de ese comandante. */
    public static int extraCost(final PlayerView owner, final CardView commander) {
        if (owner == null || commander == null || !commander.isCommander()) {
            return 0;
        }
        final int tax = 2 * owner.getCommanderCast(commander);
        final int charges = charges(owner);
        if (charges == 0) {
            return tax;
        }
        final CardView.CardStateView state = commander.getCurrentState();
        final int generic = state == null || state.getManaCost() == null
                ? 0 : state.getManaCost().getGenericCost();
        // Lo de color no baja: a partir de ahi mas cargas no hacen nada.
        return Math.max(-generic, tax - charges);
    }

    /**
     * Las cargas de ese jugador. Las lleva EL JUGADOR y no la reliquia porque la
     * IA ensaya cada jugada en una copia de la partida ({@code GameCopier}, en
     * forge-ai) que solo copia los contadores de las cartas del campo de
     * batalla: con las cargas en la zona de mando, ensayaba sin rebaja, "no
     * puede pagarlo", y el rival acababa lanzando su comandante el mismo turno
     * que sin reliquia. Los contadores de los jugadores si se copian.
     */
    static int charges(final PlayerView owner) {
        final Multiset<CounterType> counters = owner.getCounters();
        final int n = counters == null ? 0 : counters.count(CounterEnumType.CHARGE);
        return n > 0 && hasShell(owner) ? n : 0;
    }

    private static boolean hasShell(final PlayerView owner) {
        final Iterable<CardView> command = owner.getCards(ZoneType.Command);
        if (command != null) {
            for (final CardView c : command) {
                final AscentRelic relic = AscentRelics.byCardName(c.getName());
                if (relic != null && AscentRelics.PATIENT_SHELL.equals(relic.getId())) {
                    return true;
                }
            }
        }
        return false;
    }
}
