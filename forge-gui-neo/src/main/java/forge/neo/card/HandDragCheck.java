package forge.neo.card;

import java.util.ArrayList;
import java.util.List;

/**
 * <b>El orden de la mano arrastrando cartas</b> ({@code run.cmd handdragcheck}).
 * Ver {@link HandDrag}. Sin partida y sin ventana.
 */
public final class HandDragCheck {

    private HandDragCheck() {
    }

    private static int good;
    private static final List<String> BAD = new ArrayList<>();

    public static void run() {
        final HandDrag h = new HandDrag();
        same("sin arrastrar, el orden del motor", hand(h, 1, 1, 2, 3, 4), 1, 2, 3, 4);
        same("sin arrastrar, si el motor la cambia se respeta", hand(h, 1, 4, 1, 2, 3), 4, 1, 2, 3);
        hand(h, 1, 1, 2, 3, 4);
        yes("mover la cuarta a la primera", h.move(1, 4, 0));
        same("la cuarta, la primera", hand(h, 1, 1, 2, 3, 4), 4, 1, 2, 3);
        same("aguanta otro repintado", hand(h, 1, 1, 2, 3, 4), 4, 1, 2, 3);
        same("lo que se roba va al final", hand(h, 1, 1, 2, 3, 4, 9, 8), 4, 1, 2, 3, 9, 8);
        same("jugar una no mueve las demas", hand(h, 1, 1, 3, 4, 9, 8), 4, 1, 3, 9, 8);
        same("y si vuelve a la mano, al final", hand(h, 1, 1, 2, 3, 4, 9, 8), 4, 1, 3, 9, 8, 2);
        yes("mover la primera a la ultima", h.move(1, 4, 99));
        same("la primera, la ultima", hand(h, 1, 1, 2, 3, 4, 9, 8), 1, 3, 9, 8, 2, 4);
        yes("una que ya no esta en la mano no se mueve", !h.move(1, 77, 0));
        same("y no estropea el orden", hand(h, 1, 1, 2, 3, 4, 9, 8), 1, 3, 9, 8, 2, 4);
        same("la mano del otro jugador, la suya", hand(h, 2, 1, 2, 3), 1, 2, 3);
        same("y la primera sigue igual", hand(h, 1, 1, 2, 3, 4, 9, 8), 1, 3, 9, 8, 2, 4);
        same("sin cartas", hand(h, 1));
        h.clear();
        same("partida nueva, el orden del motor", hand(h, 1, 1, 2, 3, 4), 1, 2, 3, 4);

        for (final String b : BAD) {
            System.out.println("  MAL  " + b);
        }
        System.out.println(good + " bien, " + BAD.size() + " mal");
        if (!BAD.isEmpty()) {
            System.exit(1);
        }
    }

    private static List<Integer> hand(final HandDrag h, final int player, final Integer... ids) {
        return h.apply(player, List.of(ids), i -> i);
    }

    private static void same(final String what, final List<Integer> got, final Integer... want) {
        yes(what + ": " + got, got.equals(List.of(want)));
    }

    private static void yes(final String what, final boolean ok) {
        if (ok) {
            good++;
            System.out.println("  OK   " + what);
        } else {
            BAD.add(what);
        }
    }
}
