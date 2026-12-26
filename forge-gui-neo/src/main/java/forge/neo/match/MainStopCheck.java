package forge.neo.match;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CopyOnWriteArrayList;

import forge.game.Game;
import forge.game.phase.PhaseHandler;
import forge.game.player.Player;
import forge.gamemodes.match.input.InputPassPriority;
import forge.gui.GuiBase;
import forge.neo.NeoSettings;
import forge.neo.tutorial.TutorialLesson;
import forge.neo.tutorial.TutorialState;
import forge.player.PlayerControllerHuman;

/**
 * "No saltarse nunca mis fases principales" ({@link NeoSettings#STOP_AT_MAIN}),
 * con partidas de verdad: {@code run.cmd mainstopcheck}.
 *
 * <p>Se mira donde te para el motor en TU turno 3, que empieza sin nada que
 * hacer (una Llanura y Cancel en la mano):
 *
 * <ul>
 *   <li>apagado (de fabrica): se las salta, como siempre;</li>
 *   <li>encendido: te para en las dos, y dando OK se avanza;</li>
 *   <li>encendido y "Fin de turno" en la primera: la segunda se salta.</li>
 * </ul>
 */
public final class MainStopCheck {

    private MainStopCheck() {
    }

    private static final String CANCEL = "Cancel|Set:M21";
    private static final String PLAINS = "Plains|Set:M21";

    private static int passed;
    private static int failed;

    public static void run() {
        passed = 0;
        failed = 0;
        final String before = NeoSettings.get(NeoSettings.STOP_AT_MAIN, null);
        final String auto = NeoSettings.get(NeoSettings.AUTO_PASS, null);
        NeoSettings.setBool(NeoSettings.AUTO_PASS, true);
        try {
            List<String> seen = play("apagado", false, false, PLAINS, "");
            check(seen.isEmpty(), "apagado, sin nada que hacer se saltan como siempre " + seen);
            seen = play("encendido", true, false, PLAINS, "");
            check(seen.equals(List.of("MAIN1", "MAIN2")), "encendido, te para una vez en cada una " + seen);
            seen = play("encendido y Fin de turno", true, true, PLAINS, "");
            check(seen.equals(List.of("MAIN1")), "\"Fin de turno\" si se salta la segunda " + seen);

            // Las dos del informe (Discord, 26-12-2026), con el ajuste puesto.
            // Lo que haria Forge sin el se apunta, pero no se exige: es suyo.
            final String steel = "Puresteel Paladin|Set:NPH;Bonesplitter|Set:MRD;Bonesplitter|Set:MRD;Bonesplitter|Set:MRD";
            final String relic = "Relic of Legends|Set:DMU|Tapped;Isamaru, Hound of Konda|Set:CHK|SummonSick";
            System.out.println("  (Puresteel Paladin sin el ajuste: " + play("puresteel, apagado", false, false, steel, "") + ")");
            seen = play("puresteel, encendido", true, false, steel, "");
            check(seen.contains("MAIN1") && seen.contains("MAIN2"), "Puresteel Paladin: te para en las dos " + seen);
            System.out.println("  (Relic of Legends sin el ajuste: " + play("relic, apagado", false, false, relic, "Shock|Set:M21") + ")");
            seen = play("relic, encendido", true, false, relic, "Shock|Set:M21");
            check(seen.contains("MAIN1") && seen.contains("MAIN2"), "Relic of Legends: te para en las dos " + seen);
        } finally {
            NeoSettings.set(NeoSettings.STOP_AT_MAIN, before);
            NeoSettings.set(NeoSettings.AUTO_PASS, auto);
        }

        // turno, principal, pila vacia, pasando, macro, invitado
        check(SafeActions.stopsAtMain(true, true, true, false, false, false), "la regla: tu principal con la pila vacia");
        check(!SafeActions.stopsAtMain(false, true, true, false, false, false)
                && !SafeActions.stopsAtMain(true, false, true, false, false, false)
                && !SafeActions.stopsAtMain(true, true, false, false, false, false),
                "ni en el turno del rival, ni en otra fase, ni con algo en la pila");
        check(!SafeActions.stopsAtMain(true, true, true, true, false, false)
                && !SafeActions.stopsAtMain(true, true, true, false, true, false)
                && !SafeActions.stopsAtMain(true, true, true, false, false, true),
                "ni pasando turno, ni con una macro, ni en el asiento de un invitado en red");

        System.out.printf(Locale.ROOT, "%n  %d bien, %d mal%n", passed, failed);
        if (failed > 0) {
            throw new IllegalStateException(failed + " comprobacion(es) de las fases principales han fallado");
        }
    }

    /** Las fases principales de tu turno 3 en las que el motor espera tu OK. */
    private static List<String> play(final String title, final boolean on, final boolean endTurn,
                                     final String field, final String hand) {
        System.out.println("  Mesa: " + title);
        NeoSettings.setBool(NeoSettings.STOP_AT_MAIN, on);
        final List<String> seen = new CopyOnWriteArrayList<>();
        final TutorialLesson lesson = new TutorialLesson("mainstop", Arrays.asList(
                "turn=3", "activeplayer=human", "activephase=UPKEEP",
                "humanlife=20", "ailife=20",
                "humanbattlefield=" + field, "humanhand=" + (hand.isEmpty() ? CANCEL : hand),
                "humanlibrary=" + (CANCEL + ";").repeat(6) + CANCEL,
                "humangraveyard=", "humanexile=", "humancommand=",
                "aibattlefield=" + PLAINS, "aihand=",
                "ailibrary=" + (CANCEL + ";").repeat(6) + CANCEL,
                "aigraveyard=", "aiexile=", "aicommand="), List.of());
        NeoGame.playTutorial(lesson, new TutorialState(lesson.getState()),
                NeoMatchUI.Mode.AUTO_PLAY, 9, null, false,
                ui -> ui.setAutoPlayHold(() -> {
                    note(ui, seen, endTurn);
                    // Con "Fin de turno" el piloto se calla: a un aviso que solo
                    // tiene Cancelar ("Cediendo hasta el final del turno") le
                    // daria, y se quitaria el pase que se esta probando.
                    return endTurn && !seen.isEmpty() && myTurnThree(ui);
                }));
        return List.copyOf(seen);
    }

    /** El piloto pregunta aqui antes de contestar: el aviso esta delante. */
    private static void note(final NeoMatchUI ui, final List<String> seen, final boolean endTurn) {
        if (ui.getGameView() == null || !(ui.getGameController() instanceof PlayerControllerHuman gc)
                || !(gc.getInputQueue().getInput() instanceof InputPassPriority)) {
            return;
        }
        final Game game = ui.getGameView().getGame();
        final Player me = gc.getPlayer();
        final PhaseHandler ph = game.getPhaseHandler();
        if (ph.getTurn() != 3 || !ph.isPlayerTurn(me) || !ph.getPhase().isMain() || !game.getStack().isEmpty()
                || seen.contains(ph.getPhase().name())) {
            return;
        }
        seen.add(ph.getPhase().name());
        if (endTurn && seen.size() == 1) {
            // El mismo camino que el boton: marcar y dar OK.
            GuiBase.getInterface().invokeInEdtLater(() -> ui.armPassTurn(gc, me.getView(), true));
        }
    }

    private static boolean myTurnThree(final NeoMatchUI ui) {
        return ui.getGameView() != null && ui.getGameView().getGame().getPhaseHandler().getTurn() == 3;
    }

    private static void check(final boolean ok, final String what) {
        if (ok) {
            passed++;
        } else {
            failed++;
        }
        System.out.println((ok ? "  OK   " : "  MAL  ") + what);
    }
}
