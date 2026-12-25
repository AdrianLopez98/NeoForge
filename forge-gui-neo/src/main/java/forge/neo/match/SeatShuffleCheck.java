package forge.neo.match;

import java.util.Arrays;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.IntPredicate;

import forge.deck.Deck;
import forge.neo.NeoSettings;

/** {@code run.cmd seatshufflecheck}: el reparto de {@link SeatShuffle}. */
public final class SeatShuffleCheck {

    private static final IntPredicate NOBODY = i -> false;
    private static int bad;

    private SeatShuffleCheck() {
    }

    public static boolean run() {
        bad = 0;
        check("tres rivales, todos contra todos: salen los 6 ordenes", orders(3, null, NOBODY).size() == 6);
        check("tambien con los equipos de fabrica", orders(3, NeoTeams.freeForAll(3), NOBODY).size() == 6);
        check("dos rivales: 2 ordenes", orders(2, null, NOBODY).size() == 2);
        check("un rival: nada que barajar", orders(1, null, NOBODY).equals(Set.of("[0]")));
        check("tu contra tres en equipo: los 6", orders(3, new int[] {0, 1, 1, 1}, NOBODY).size() == 6);
        check("2 contra 2: tu companero sigue siendo el mismo",
                orders(3, new int[] {0, 0, 1, 1}, NOBODY).equals(Set.of("[0, 1, 2]", "[0, 2, 1]")));
        check("companero en la ultima silla",
                orders(3, new int[] {0, 1, 1, 0}, NOBODY).equals(Set.of("[0, 1, 2]", "[1, 0, 2]")));
        check("una persona no pierde su mazo",
                orders(3, null, i -> i == 1).equals(Set.of("[0, 1, 2]", "[2, 1, 0]")));

        final int[] n = new int[6];
        final List<String> all = List.copyOf(orders(3, null, NOBODY));
        final Random rnd = new Random(7);
        for (int i = 0; i < 6000; i++) {
            n[all.indexOf(Arrays.toString(SeatShuffle.order(3, null, NOBODY, rnd)))]++;
        }
        check("los seis salen por igual: " + Arrays.toString(n), Arrays.stream(n).allMatch(x -> x > 850 && x < 1150));

        final List<String> picks = Arrays.asList("A", "B", null);
        boolean moved = true;
        for (int i = 0; i < 200; i++) {
            final List<String> out = SeatShuffle.apply(picks, SeatShuffle.different(picks, null, NOBODY));
            moved &= !out.equals(picks) && out.containsAll(picks);
        }
        check("el boton siempre cambia el orden y no pierde ningun mazo", moved);
        check("todos al azar: no se ofrece", !SeatShuffle.canChange(Arrays.asList(null, null, null), null, NOBODY));
        check("el mismo mazo en todos: no se ofrece", !SeatShuffle.canChange(List.of("A", "A"), null, NOBODY));
        check("dos personas: no se ofrece", !SeatShuffle.canChange(List.of("A", "B"), null, i -> true));

        final List<Deck> decks = List.of(new Deck("A"), new Deck("B"), new Deck("C"));
        final boolean was = SeatShuffle.eachGame();
        try {
            NeoSettings.setBool(NeoSettings.SEAT_SHUFFLE, false);
            check("apagado: la misma lista, sin tocar",
                    SeatShuffle.forGame(NeoFormat.COMMANDER, 3, null, decks) == decks);
            NeoSettings.setBool(NeoSettings.SEAT_SHUFFLE, true);
            final Set<String> seen = new TreeSet<>();
            for (int i = 0; i < 200; i++) {
                final StringBuilder sb = new StringBuilder();
                for (final Deck d : SeatShuffle.forGame(NeoFormat.COMMANDER, 3, null, decks)) {
                    sb.append(d.getName());
                }
                seen.add(sb.toString());
            }
            check("encendido: cambia de una partida a otra " + seen, seen.size() == 6);
        } finally {
            NeoSettings.setBool(NeoSettings.SEAT_SHUFFLE, was);
        }
        System.out.println(bad == 0 ? "[OK] asientos barajados: todo bien" : "[MAL] " + bad + " fallos");
        return bad == 0;
    }

    private static Set<String> orders(final int n, final int[] teams, final IntPredicate fixed) {
        final Random rnd = new Random(1);
        final Set<String> out = new TreeSet<>();
        for (int i = 0; i < 400; i++) {
            out.add(Arrays.toString(SeatShuffle.order(n, teams, fixed, rnd)));
        }
        return out;
    }

    private static void check(final String what, final boolean ok) {
        System.out.println((ok ? "  [ok] " : "  [MAL] ") + what);
        if (!ok) {
            bad++;
        }
    }
}
