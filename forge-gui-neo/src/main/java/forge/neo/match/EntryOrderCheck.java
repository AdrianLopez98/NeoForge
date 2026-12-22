package forge.neo.match;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

import forge.game.Game;
import forge.game.card.Card;
import forge.game.phase.PhaseType;
import forge.game.player.Player;
import forge.game.replacement.ReplacementEffect;
import forge.game.replacement.ReplacementEffectView;
import forge.game.replacement.ReplacementType;
import forge.game.zone.ZoneType;
import forge.gamemodes.match.input.InputPassPriority;
import forge.neo.tutorial.TutorialLesson;
import forge.neo.tutorial.TutorialState;
import forge.player.PlayerControllerHuman;

/**
 * <b>El orden de lo que pasa al entrar una tierra</b> ({@code run.cmd entryordercheck}).
 * Ver {@link EntryOrder}. Discord, 22-12-2026.
 *
 * <p>Con cartas de verdad: que no se pregunte lo que da igual (Thriving Grove),
 * que se pregunte lo que importa (Citadel Gate con Gond Gate), que "siempre"
 * valga para la tierra siguiente, y que lo que no es de esto (Clone) siga yendo
 * al motor.
 */
public final class EntryOrderCheck {

    private EntryOrderCheck() {
    }

    public static void run() {
        final List<String> good = new ArrayList<>();
        final List<String> bad = new ArrayList<>();
        final NeoMatchUI[] gui = new NeoMatchUI[1];
        final AtomicBoolean finished = new AtomicBoolean();
        final TutorialLesson lesson = position();

        final Thread driver = new Thread(() -> {
            try {
                Player me = null;
                for (int i = 0; i < 600 && me == null; i++) {
                    Thread.sleep(50L);
                    me = ready(gui[0]);
                }
                if (me == null) {
                    bad.add("no se llego a la fase principal");
                    return;
                }
                Thread.sleep(300L);
                look(me, good, bad);
            } catch (final InterruptedException e) {
                Thread.currentThread().interrupt();
            } catch (final RuntimeException e) {
                bad.add("excepcion en la prueba: " + e);
                e.printStackTrace();
            } finally {
                finished.set(true);
                if (gui[0] != null) {
                    gui[0].nudgeAutoPlay();
                }
            }
        }, "entryordercheck");
        driver.setDaemon(true);

        NeoGame.playTutorial(lesson, new TutorialState(lesson.getState()),
                NeoMatchUI.Mode.AUTO_PLAY, 30, null, false, ui -> {
                    gui[0] = ui;
                    ui.setAutoPlayHold(() -> !finished.get());
                    driver.start();
                });

        good.forEach(n -> System.out.println("  bien: " + n));
        bad.forEach(n -> System.out.println("  MAL:  " + n));
        System.out.println("\n  " + good.size() + " bien, " + bad.size() + " mal");
        if (!bad.isEmpty() || good.isEmpty()) {
            throw new IllegalStateException("el orden al entrar ha fallado");
        }
    }

    private static void look(final Player me, final List<String> good, final List<String> bad) {
        final ReplacementEffect gond = entering(named(me, ZoneType.Battlefield, "Gond Gate")).stream()
                .filter(re -> re.toString().contains("untapped")).findFirst().orElseThrow();
        final List<ReplacementEffect> grove = entering(named(me, ZoneType.Hand, "Thriving Grove"));
        final List<ReplacementEffect> citadel = entering(named(me, ZoneType.Hand, "Citadel Gate"));
        final List<ReplacementEffect> sea = entering(named(me, ZoneType.Hand, "Sea Gate"));
        final EntryOrder order = new EntryOrder();

        expect(grove.size() == 2, "Thriving Grove trae dos efectos al entrar", good, bad);
        expect(order.decide(grove) != null, "Thriving Grove sola: no se pregunta", good, bad);

        // La eleccion primero y sin preguntar; girar contra enderezar, si.
        final List<ReplacementEffect> all = new ArrayList<>(citadel);
        all.add(gond);
        final ReplacementEffect first = order.decide(all);
        expect(first != null && first.toString().contains("choose a color"),
                "Citadel Gate con Gond Gate: el color se elige sin preguntar el orden", good, bad);
        final ReplacementEffect citadelTap = tapped(citadel);
        final List<ReplacementEffect> clash = List.of(citadelTap, gond);
        expect(order.decide(clash) == null, "girada contra enderezada: se pregunta", good, bad);

        // Sin marcar "siempre" no se aprende nada.
        order.asking();
        EntryOrder.answered(views(citadelTap, gond), false);
        order.learn(clash);
        expect(order.decide(clash) == null, "sin marcar la casilla, se vuelve a preguntar", good, bad);

        // Marcada: vale tambien para OTRA tierra, y gana lo que se puso al final.
        final List<ReplacementEffect> other = List.of(gond, tapped(sea));
        order.asking();
        EntryOrder.answered(views(citadelTap, gond), true);
        order.learn(clash);
        expect(order.decide(other) == tapped(sea), "con la casilla, Sea Gate ya no pregunta y entra enderezada", good, bad);
        order.asking();
        EntryOrder.answered(views(gond, citadelTap), true);
        order.learn(clash);
        expect(order.decide(other) == gond, "y al reves, entra girada", good, bad);
        order.forget();
        expect(order.decide(other) == null, "olvidar los ordenes: vuelve a preguntar", good, bad);

        // Y lo que no es de esto, al motor.
        final List<ReplacementEffect> clone = new ArrayList<>(entering(named(me, ZoneType.Hand, "Clone")));
        expect(!clone.isEmpty(), "Clone trae su efecto al entrar", good, bad);
        clone.add(citadelTap);
        expect(order.decide(clone) == null, "con Clone de por medio decide el motor", good, bad);
    }

    private static void expect(final boolean ok, final String what, final List<String> good, final List<String> bad) {
        (ok ? good : bad).add(what);
    }

    private static List<ReplacementEffectView> views(final ReplacementEffect... all) {
        return Arrays.stream(all).map(ReplacementEffect::getView).toList();
    }

    private static ReplacementEffect tapped(final List<ReplacementEffect> of) {
        return of.stream().filter(re -> re.toString().contains("enters tapped")).findFirst().orElseThrow();
    }

    private static List<ReplacementEffect> entering(final Card c) {
        final List<ReplacementEffect> out = new ArrayList<>();
        for (final ReplacementEffect re : c.getReplacementEffects()) {
            if (re.getMode() == ReplacementType.Moved) {
                out.add(re);
            }
        }
        return out;
    }

    private static Card named(final Player me, final ZoneType zone, final String name) {
        for (final Card c : me.getCardsIn(zone)) {
            if (name.equals(c.getName())) {
                return c;
            }
        }
        throw new IllegalStateException("no esta " + name);
    }

    private static Player ready(final NeoMatchUI ui) {
        if (ui == null || ui.getGameView() == null || ui.getGameView().getGame() == null
                || !(ui.getGameController() instanceof PlayerControllerHuman c)
                || !(c.getInputQueue().getInput() instanceof InputPassPriority)) {
            return null;
        }
        final Game g = ui.getGameView().getGame();
        for (final Player p : g.getPlayers()) {
            if (!p.isAI() && g.getPhaseHandler().isPlayerTurn(p)
                    && g.getPhaseHandler().getPhase() == PhaseType.MAIN1) {
                return p;
            }
        }
        return null;
    }

    private static TutorialLesson position() {
        return new TutorialLesson("entryordercheck", Arrays.asList(
                "turn=3",
                "activeplayer=human",
                "activephase=MAIN1",
                "humanlife=20",
                "ailife=20",
                "humanbattlefield=Gond Gate;Forest",
                "humanhand=Thriving Grove;Citadel Gate;Sea Gate;Clone",
                "humanlibrary=Island;Island;Island;Island;Island",
                "humangraveyard=", "humanexile=", "humancommand=",
                "aibattlefield=", "aihand=",
                "ailibrary=Island;Island;Island",
                "aigraveyard=", "aiexile=", "aicommand="), List.of());
    }
}
