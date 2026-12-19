package forge.neo.match;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import forge.game.Game;
import forge.game.card.Card;
import forge.game.player.Player;
import forge.game.spellability.SpellAbility;
import forge.game.zone.ZoneType;
import forge.gamemodes.match.input.Input;
import forge.gamemodes.match.input.InputPayMana;
import forge.gamemodes.match.input.NeoPaymentPeek;
import forge.gui.GuiBase;
import forge.neo.tutorial.TutorialLesson;
import forge.neo.tutorial.TutorialState;
import forge.player.PlayerControllerHuman;

/**
 * <b>Con varias Mana Vault, el pago dice de cual es</b> ({@code run.cmd
 * paysourcecheck}; GitHub, 19-12-2026). Una girada, dos enderezadas, un Bosque y
 * cuatro Mishra's Factory (el planificador de Forge guarda las tierras con otra
 * habilidad y gira antes una Mana Vault: con Bosques no pasa): en tu mantenimiento el motor pide {4} por las tres. Se mira lo que
 * dice cada pago ({@link PaySource#line}), se deja pasar el de las enderezadas,
 * y el de la girada se paga con {@link PaySource#payGently}: tiene que quedar
 * enderezada, con las otras dos sin girar.
 */
public final class PaySourceCheck {

    private PaySourceCheck() {
    }

    private static int passed;
    private static int failed;

    public static void run() {
        passed = 0;
        failed = 0;
        final TutorialLesson lesson = position();
        final Map<Integer, String> lines = new ConcurrentHashMap<>();
        final Map<Integer, Boolean> wasTapped = new ConcurrentHashMap<>();
        final boolean[] usualWastes = new boolean[1];
        final boolean[] gentle = new boolean[1];
        final boolean[] answered = new boolean[1];
        final int[] after = {-1, -1};
        final Input[] handled = new Input[1];
        NeoGame.playTutorial(lesson, new TutorialState(lesson.getState()), NeoMatchUI.Mode.AUTO_PLAY, 60, null, false,
                ui -> ui.setAutoPlayHold(() -> {
            if (!(ui.getGameController() instanceof PlayerControllerHuman gc) || ui.getGameView() == null) {
                return false;
            }
            final Input in = gc.getInputQueue().getInput();
            if (in instanceof InputPayMana) {
                final SpellAbility sa = NeoPaymentPeek.paidFor(in);
                final Card host = sa == null ? null : sa.getHostCard();
                if (host == null || !"Mana Vault".equals(host.getName())) {
                    return false;
                }
                // El motor ensenya el pago varias veces: se contesta una.
                if (in == handled[0] || NeoPaymentPeek.autoPlan(in) == null) {
                    return true;
                }
                handled[0] = in;
                final boolean tapped = host.isTapped();
                if (lines.containsKey(host.getId())) {
                    // Un turno siguiente: ya esta todo mirado.
                    GuiBase.getInterface().invokeInEdtLater(in::selectButtonCancel);
                    return true;
                }
                lines.put(host.getId(), String.valueOf(PaySource.line(in)));
                wasTapped.put(host.getId(), tapped);
                System.out.println("  [pago] " + host + " | " + PaySource.line(in)
                        + " | Auto giraria " + NeoPaymentPeek.autoPlan(in));
                if (tapped) {
                    for (final Card c : NeoPaymentPeek.autoPlan(in)) {
                        usualWastes[0] |= PaySource.staysTapped(c);
                    }
                    answered[0] = true;
                    GuiBase.getInterface().invokeInEdtLater(() -> {
                        gentle[0] = PaySource.payGently(in);
                        if (!gentle[0]) {
                            in.selectButtonOK();
                        }
                    });
                } else {
                    GuiBase.getInterface().invokeInEdtLater(in::selectButtonCancel);
                }
                return true;
            }
            // Resueltos los tres: como ha quedado la mesa.
            final Game g = ui.getGameView().getGame();
            if (after[0] < 0 && answered[0] && lines.size() == 3 && g != null && g.getStack().isEmpty()) {
                after[0] = tapped(g, "Mana Vault");
                after[1] = tapped(g, "Forest") + tapped(g, "Mishra's Factory");
            }
            return false;
        }));

        check(lines.size() == 3, "el motor pide el {4} por las tres Mana Vault",
                "se han visto " + lines.size() + " pagos de Mana Vault, no tres");
        int girada = 0;
        boolean said = !lines.isEmpty();
        for (final Map.Entry<Integer, String> e : lines.entrySet()) {
            final boolean t = Boolean.TRUE.equals(wasTapped.get(e.getKey()));
            girada += t ? 1 : 0;
            said &= e.getValue().equals(forge.neo.NeoText.get(t ? "pay.for.tapped" : "pay.for.untapped", "Mana Vault"));
        }
        check(said && girada == 1, "cada pago dice Mana Vault y si esta girada o no (una girada)",
                "los avisos no son los que tocan: " + lines);
        check(usualWastes[0], "el Auto de Forge giraria otra Mana Vault (el control)",
                "el Auto de Forge ya no gira Mana Vault: la prueba no prueba nada");
        check(gentle[0], "y nuestro Auto paga por otro camino", "payGently no ha hecho nada");
        check(after[0] == 0, "al acabar, las tres Mana Vault enderezadas",
                "quedan " + after[0] + " Mana Vault giradas");
        check(after[1] == 4, "y pagado con cuatro tierras", "hay " + after[1] + " tierras giradas, no 4");

        System.out.printf(Locale.ROOT, "%n  %d bien, %d mal%n", passed, failed);
        if (failed > 0) {
            throw new IllegalStateException(failed + " comprobacion(es) del pago con Mana Vault han fallado");
        }
    }

    private static int tapped(final Game game, final String name) {
        int n = 0;
        for (final Player p : game.getPlayers()) {
            for (final Card c : p.getCardsIn(ZoneType.Battlefield)) {
                n += name.equals(c.getName()) && c.isTapped() ? 1 : 0;
            }
        }
        return n;
    }

    private static TutorialLesson position() {
        final List<String> state = Arrays.asList(
                "turn=3",
                "activeplayer=ai",
                "activephase=END_OF_TURN",
                "humanlife=20",
                "ailife=20",
                "humanbattlefield=Mana Vault|Tapped;Mana Vault;Mana Vault;Forest;"
                        + "Mishra's Factory;Mishra's Factory;Mishra's Factory;Mishra's Factory",
                "humanhand=",
                "humanlibrary=Swamp;Swamp;Swamp",
                "humangraveyard=", "humanexile=", "humancommand=",
                "aibattlefield=", "aihand=",
                "ailibrary=Swamp;Swamp;Swamp",
                "aigraveyard=", "aiexile=", "aicommand=");
        return new TutorialLesson("paysource", state, List.of());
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
