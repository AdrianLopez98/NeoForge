package forge.neo.match;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.Random;
import java.util.function.IntPredicate;

import forge.deck.Deck;
import forge.neo.NeoSettings;

/**
 * <b>Barajar los asientos de los rivales</b> (Discord, 25-12-2026: <i>"an option
 * to enable shuffled seating? Trying to practice against the same decks, but
 * manually swapping which ai is playing which deck is annoying"</i>).
 *
 * <p>Los turnos van en circulo por el orden en que se sientan los jugadores, asi
 * que con los mismos mazos en los mismos rivales el orden era siempre el mismo.
 * Aqui se reparten al azar <b>los mazos</b>: el rival (su nombre, su cara, su IA)
 * se queda en su silla y tu en la tuya.
 *
 * <p>Dos cosas no se mueven, porque cambiarian la partida que has pedido: el
 * mazo de un asiento que juega <b>una persona</b> (hot seat) y, por
 * <b>equipos</b>, quien va con quien: ahi solo se cambian entre si los rivales
 * del mismo equipo.
 *
 * <p>Sin JavaFX: lo usan el PC y Android. {@code run.cmd seatshufflecheck}.
 */
public final class SeatShuffle {

    private SeatShuffle() {
    }

    /** Si se baraja solo en cada partida. Apagado de fabrica. */
    public static boolean eachGame() {
        return NeoSettings.getBool(NeoSettings.SEAT_SHUFFLE, false);
    }

    public static void setEachGame(final boolean on) {
        NeoSettings.setBool(NeoSettings.SEAT_SHUFFLE, on);
        NeoSettings.save();
    }

    /** Los equipos de verdad de la partida: con Two-Headed Giant los pone la variante. */
    public static int[] teamsFor(final NeoFormat format, final int opponents, final int[] chosen) {
        if (format == null || !TwoHeadedGiant.applies(NeoSettings.twoHeadedGiant(),
                format.getGameType(), opponents)) {
            return chosen;
        }
        final int[] out = new int[opponents + 1];
        for (int i = 0; i < out.length; i++) {
            out[i] = TwoHeadedGiant.teamOf(i);
        }
        return out;
    }

    /**
     * Un reparto al azar: en el hueco {@code i}, de que rival viene su mazo.
     *
     * @param teams hueco 0 = tu, {@code i + 1} = rival {@code i}; null = todos contra todos
     * @param fixed los rivales que no se mueven
     */
    static int[] order(final int opponents, final int[] teams, final IntPredicate fixed, final Random rnd) {
        final int[] out = new int[Math.max(0, opponents)];
        for (int i = 0; i < out.length; i++) {
            out[i] = i;
        }
        // Fisher-Yates cambiando solo con los que se puede cambiar. Los grupos
        // no se tocan entre si, asi que cada uno sale barajado por igual.
        for (int i = out.length - 1; i > 0; i--) {
            if (fixed.test(i)) {
                continue;
            }
            final List<Integer> with = new ArrayList<>();
            for (int j = 0; j <= i; j++) {
                if (!fixed.test(j) && swappable(teams, i, j)) {
                    with.add(j);
                }
            }
            final int j = with.get(rnd.nextInt(with.size()));
            final int was = out[i];
            out[i] = out[j];
            out[j] = was;
        }
        return out;
    }

    private static boolean swappable(final int[] teams, final int a, final int b) {
        return NeoTeams.isFreeForAll(teams)
                || a + 1 < teams.length && b + 1 < teams.length && teams[a + 1] == teams[b + 1];
    }

    /** La lista con ese reparto; lo que sobre por detras se queda igual. */
    public static <T> List<T> apply(final List<T> list, final int[] order) {
        final List<T> out = new ArrayList<>(list);
        for (int i = 0; i < order.length; i++) {
            out.set(i, list.get(order[i]));
        }
        return out;
    }

    /**
     * Si barajar cambiaria algo: hacen falta dos rivales que se puedan cambiar y
     * que lleven cosas distintas. Con todos "al azar" ya sale otro orden solo.
     *
     * @param choices lo elegido para cada rival (null = al azar)
     */
    public static boolean canChange(final List<?> choices, final int[] teams, final IntPredicate fixed) {
        for (int i = 0; i < choices.size(); i++) {
            for (int j = 0; j < i; j++) {
                if (!fixed.test(i) && !fixed.test(j) && swappable(teams, i, j)
                        && !Objects.equals(choices.get(i), choices.get(j))) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * El del boton: siempre un orden DISTINTO del que se ve, porque un boton que
     * a veces no hace nada parece roto. Si no puede cambiar nada, el mismo.
     */
    public static int[] different(final List<?> choices, final int[] teams, final IntPredicate fixed) {
        final Random rnd = new Random();
        int[] out = order(choices.size(), teams, fixed, rnd);
        if (canChange(choices, teams, fixed)) {
            while (apply(new ArrayList<Object>(choices), out).equals(new ArrayList<Object>(choices))) {
                out = order(choices.size(), teams, fixed, rnd);
            }
        }
        return out;
    }

    /**
     * Los mazos con los que se sienta cada rival en ESTA partida: los mismos si
     * la casilla esta apagada (de fabrica), y si no, repartidos otra vez.
     */
    public static List<Deck> forGame(final NeoFormat format, final int opponents, final int[] teams,
                                     final List<Deck> decks) {
        if (!eachGame() || decks == null || opponents < 2 || decks.size() < opponents) {
            return decks;
        }
        final int[] order = order(opponents, teamsFor(format, opponents, teams),
                forge.neo.look.RivalSetup::isHuman, new Random());
        System.out.println("[asientos] barajados: " + Arrays.toString(order));
        return apply(decks, order);
    }
}
