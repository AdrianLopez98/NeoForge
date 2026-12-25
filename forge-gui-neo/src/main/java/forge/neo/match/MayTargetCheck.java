package forge.neo.match;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import forge.game.Game;
import forge.game.card.Card;
import forge.game.phase.PhaseType;
import forge.game.spellability.SpellAbility;
import forge.game.zone.ZoneType;
import forge.gamemodes.match.input.Input;
import forge.gamemodes.match.input.InputConfirm;
import forge.gamemodes.match.input.InputPassPriority;
import forge.gamemodes.match.input.InputPayMana;
import forge.gamemodes.match.input.InputSelectTargets;
import forge.gui.GuiBase;
import forge.neo.NeoText;
import forge.neo.tutorial.TutorialLesson;
import forge.neo.tutorial.TutorialState;
import forge.player.PlayerControllerHuman;

/**
 * <b>El aviso de "puedes decir que no"</b> ({@code run.cmd maytargetcheck}; ver
 * {@link MayTarget}). Una partida de verdad: tu criatura dispara Aura Shards
 * ("puedes destruir") y el aviso tiene que llevar la linea; Flametongue Kavu
 * (obligatorio) y un hechizo normal, no.
 */
public final class MayTargetCheck {

    private MayTargetCheck() {
    }

    private static int passed;
    private static int failed;

    public static void run() {
        passed = 0;
        failed = 0;
        final Map<String, String> seen = new ConcurrentHashMap<>();
        final java.util.Set<String> cast = ConcurrentHashMap.newKeySet();
        final boolean[] asked = new boolean[1];
        final int[] artifacts = {-1};
        final Input[] handled = new Input[1];
        final TutorialLesson lesson = position();
        NeoGame.playTutorial(lesson, new TutorialState(lesson.getState()), NeoMatchUI.Mode.AUTO_PLAY, 40, null, false,
                ui -> ui.setAutoPlayHold(() -> {
            if (ui.getGameController() instanceof PlayerControllerHuman gc) {
                final Input in = gc.getInputQueue().getInput();
                if (in instanceof InputSelectTargets) {
                    try {
                        final SpellAbility sa = MayTarget.asking(in);
                        final String line = String.valueOf(MayTarget.line(gc));
                        if (sa != null && seen.putIfAbsent(sa.getHostCard().getName(), line) == null) {
                            System.out.println("  [aviso] " + sa.getHostCard().getName() + ": " + line);
                        }
                    } catch (final ReflectiveOperationException e) {
                        System.out.println("  [aviso] " + e);
                    }
                    return false;
                }
                final Game g = ui.getGameView() == null ? null : ui.getGameView().getGame();
                if (g == null || in == null) {
                    return false;
                }
                if (in == handled[0]) {
                    return true;
                }
                if (in instanceof InputPayMana) {
                    handled[0] = in;
                    GuiBase.getInterface().invokeInEdtLater(in::selectButtonOK);
                    return true;
                }
                // Lo que promete el aviso: al resolverse se pregunta, y NO es no.
                if (in instanceof InputConfirm && !asked[0] && seen.containsKey("Aura Shards")) {
                    handled[0] = in;
                    asked[0] = true;
                    GuiBase.getInterface().invokeInEdtLater(in::selectButtonCancel);
                    return true;
                }
                if (in instanceof InputPassPriority && g.getStack().isEmpty()
                        && g.getPhaseHandler().is(PhaseType.MAIN1, gc.getPlayer())) {
                    if (asked[0] && artifacts[0] < 0) {
                        artifacts[0] = 0;
                        for (final Card c : g.getCardsIn(ZoneType.Battlefield)) {
                            artifacts[0] += c.isArtifact() ? 1 : 0;
                        }
                    }
                    for (final Card c : gc.getPlayer().getCardsIn(ZoneType.Hand)) {
                        if (cast.add(c.getName())) {
                            handled[0] = in;
                            GuiBase.getInterface().invokeInEdtLater(() -> gc.selectCard(c.getView(), null, null));
                            return true;
                        }
                    }
                }
            }
            return false;
        }));

        final String hint = NeoText.get("may.hint");
        check(seen.containsKey("Aura Shards"), "Aura Shards pide objetivo", "no se sabe quien pide (¿ha cambiado InputSelectTargets.sa?), o Aura Shards no ha llegado a pedir objetivo");
        check(seen.getOrDefault("Aura Shards", "").contains(hint), "y dice que podras decir que no",
                "el aviso no lo dice: " + seen.get("Aura Shards"));
        check(asked[0], "al resolverse, pregunta si o no", "no ha preguntado al resolverse");
        check(artifacts[0] == 2, "y diciendo que no, los dos artefactos siguen ahi",
                "quedan " + artifacts[0] + " artefactos, no 2");
        for (final String card : List.of("Flametongue Kavu", "Lightning Bolt")) {
            check("null".equals(seen.get(card)), card + " obliga, y no lo dice", card + ": " + seen.get(card));
        }
        System.out.printf(Locale.ROOT, "%n  %d bien, %d mal%n", passed, failed);
        if (failed > 0) {
            throw new IllegalStateException(failed + " comprobacion(es) del aviso de los \"puedes\" han fallado");
        }
    }

    private static TutorialLesson position() {
        final List<String> state = Arrays.asList(
                "turn=3",
                "activeplayer=human",
                "activephase=MAIN1",
                "humanlife=20",
                "ailife=20",
                "humanbattlefield=Aura Shards;Mountain;Mountain;Mountain;Mountain;Mountain",
                "humanhand=Flametongue Kavu;Lightning Bolt",
                "humanlibrary=Swamp;Swamp;Swamp",
                "humangraveyard=", "humanexile=", "humancommand=",
                "aibattlefield=Sol Ring;Mind Stone;Hill Giant;Hill Giant;Hill Giant", "aihand=",
                "ailibrary=Swamp;Swamp;Swamp",
                "aigraveyard=", "aiexile=", "aicommand=");
        return new TutorialLesson("maytarget", state, List.of());
    }

    private static void check(final boolean ok, final String good, final String bad) {
        if (ok) {
            passed++;
            System.out.println("  [OK ] " + good);
        } else {
            failed++;
            System.out.println("  [MAL] " + bad);
        }
    }
}
