package forge.neo.match;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;

import forge.game.Game;
import forge.game.card.Card;
import forge.game.player.Player;
import forge.game.zone.ZoneType;
import forge.neo.tutorial.TutorialLesson;
import forge.neo.tutorial.TutorialState;

/**
 * <b>"¿Pagar 2 vidas?" ensenya la carta revelada</b> ({@code run.cmd revealedpaycheck}).
 *
 * <p>Protection Racket en la mesa del rival (Discord, 25-12-2026): en cada
 * mantenimiento suyo revela la de encima de su biblioteca y te cobra por
 * exiliarla. Dos turnos, dos cartas distintas: la pregunta tiene que traer
 * cada vez la suya, y no la de antes. Ver {@link RevealedPay}.
 */
public final class RevealedPayCheck {

    private RevealedPayCheck() {
    }

    private static int passed;
    private static int failed;

    public static void run() {
        passed = 0;
        failed = 0;
        CostConfirm.Asking.REVEALED_FOR_TEST.clear();
        final TutorialLesson lesson = position();
        final int[] seen = {-1, -1};
        NeoGame.playTutorial(lesson, new TutorialState(lesson.getState()), NeoMatchUI.Mode.AUTO_PLAY, 40, null, false,
                ui -> ui.setAutoPlayHold(() -> {
            final Game g = ui.getGameView() == null ? null : ui.getGameView().getGame();
            if (g != null && seen[0] < 0 && CostConfirm.Asking.REVEALED_FOR_TEST.size() == 1
                    && g.getStack().isEmpty()) {
                seen[0] = exiled(g);
            }
            return false;
        }));
        final List<String> asked = List.copyOf(CostConfirm.Asking.REVEALED_FOR_TEST);
        System.out.println("  [preguntas] " + asked + " | exiliadas tras la primera: " + seen[0]);
        check(asked.size() >= 2, "el rival te cobra en sus dos mantenimientos",
                "se han visto " + asked.size() + " preguntas con carta: la prueba no prueba nada");
        check(!asked.isEmpty() && "Grizzly Bears".equals(asked.get(0)), "la primera trae Grizzly Bears",
                "la primera trae " + asked);
        check(asked.size() > 1 && "Air Elemental".equals(asked.get(1)), "y la segunda la suya, Air Elemental",
                "la segunda trae " + asked);
        check(seen[0] == 1, "y contestar que si sigue pagando: la carta se exilia",
                "hay " + seen[0] + " cartas en el exilio del rival, no una");
        System.out.printf(Locale.ROOT, "%n  %d bien, %d mal%n", passed, failed);
        if (failed > 0) {
            throw new IllegalStateException(failed + " comprobacion(es) del pago por lo revelado han fallado");
        }
    }

    private static int exiled(final Game game) {
        int n = 0;
        for (final Player p : game.getPlayers()) {
            for (final Card c : p.getCardsIn(ZoneType.Exile)) {
                n += "Grizzly Bears".equals(c.getName()) ? 1 : 0;
            }
        }
        return n;
    }

    private static TutorialLesson position() {
        final List<String> state = Arrays.asList(
                "turn=2",
                "activeplayer=human",
                "activephase=END_OF_TURN",
                "humanlife=40",
                "ailife=40",
                "humanbattlefield=Swamp", "humanhand=",
                "humanlibrary=Swamp;Swamp;Swamp;Swamp;Swamp",
                "humangraveyard=", "humanexile=", "humancommand=",
                "aibattlefield=Protection Racket;Swamp", "aihand=",
                // La de encima, la que se roba, y la del mantenimiento siguiente.
                "ailibrary=Grizzly Bears;Swamp;Air Elemental;Swamp;Swamp",
                "aigraveyard=", "aiexile=", "aicommand=");
        return new TutorialLesson("revealedpay", state, List.of());
    }

    private static void check(final boolean ok, final String good, final String bad) {
        if (ok) {
            passed++;
            System.out.println("  [bien] " + good);
        } else {
            failed++;
            System.out.println("  [MAL] " + bad);
        }
    }
}
