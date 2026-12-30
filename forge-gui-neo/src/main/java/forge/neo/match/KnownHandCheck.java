package forge.neo.match;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import forge.game.Game;
import forge.game.ability.AbilityUtils;
import forge.game.card.Card;
import forge.game.card.CardCollection;
import forge.game.event.GameEventSpellResolved;
import forge.game.player.Player;
import forge.game.spellability.SpellAbility;
import forge.game.zone.ZoneType;
import forge.gamemodes.match.input.InputPassPriority;
import forge.neo.tutorial.TutorialLesson;
import forge.neo.tutorial.TutorialState;
import forge.player.PlayerControllerHuman;

/**
 * {@code run.cmd knownhandcheck}: lo que recuerdas de la mano de un rival
 * ({@link KnownHand}), con un Thoughtseize de verdad y el mismo {@code mayView}
 * que pregunta la mesa. Tan importante como que salga lo visto es que NO salga
 * lo que ya no se puede saber.
 */
public final class KnownHandCheck {

    private static final int STEPS = 10;

    private KnownHandCheck() {
    }

    public static void run() {
        final List<String> results = Collections.synchronizedList(new ArrayList<>());
        final List<String> notes = Collections.synchronizedList(new ArrayList<>());
        final TutorialLesson lesson = new TutorialLesson("knownhand", Arrays.asList(
                "turn=3", "activeplayer=human", "activephase=MAIN1", "humanlife=20", "ailife=20",
                "humanbattlefield=Swamp|Set:M21", "humanhand=Thoughtseize",
                "humanlibrary=Plains|Set:M21;Plains|Set:M21;Plains|Set:M21",
                "humangraveyard=", "humanexile=", "humancommand=",
                "aibattlefield=Grizzly Bears|Set:8ED",
                "aihand=Air Elemental|Set:M20;Raging Goblin|Set:M10;Giant Growth|Set:M10;Shock|Set:M21",
                "ailibrary=Island|Set:M21;Forest|Set:M21;Mountain|Set:M21;Swamp|Set:M21;Plains|Set:M21",
                "aigraveyard=Port Town|Set:SOI", "aiexile=", "aicommand="), List.of());
        NeoGame.playTutorial(lesson, new TutorialState(lesson.getState()), NeoMatchUI.Mode.AUTO_PLAY, 60, null,
                false, gui -> {
                    gui.setAutoPlayHold(() -> results.size() < STEPS && notes.isEmpty());
                    final Thread t = new Thread(() -> {
                        try {
                            PlayerControllerHuman pc = null;
                            for (int i = 0; i < 400 && pc == null; i++) {
                                Thread.sleep(50);
                                if (gui.getGameController() instanceof PlayerControllerHuman c
                                        && c.getInputQueue().getInput() instanceof InputPassPriority) {
                                    pc = c;
                                }
                            }
                            if (pc == null) {
                                notes.add("la partida no llego a tu prioridad");
                                return;
                            }
                            final Player me = pc.getPlayer();
                            final Game game = me.getGame();
                            final CountDownLatch done = new CountDownLatch(1);
                            game.getAction().invoke(() -> {
                                try {
                                    steps(gui, game, me, results);
                                } catch (final RuntimeException e) {
                                    notes.add("excepcion: " + e);
                                    e.printStackTrace();
                                } finally {
                                    done.countDown();
                                }
                            });
                            if (!done.await(30, TimeUnit.SECONDS)) {
                                notes.add("no ha vuelto en 30 s");
                            }
                        } catch (final InterruptedException e) {
                            Thread.currentThread().interrupt();
                        } finally {
                            gui.nudgeAutoPlay();
                        }
                    }, "knownhandcheck");
                    t.setDaemon(true);
                    t.start();
                });

        int bad = notes.size();
        for (final String r : results) {
            bad += r.startsWith("[MAL]") ? 1 : 0;
            System.out.println("  " + r);
        }
        notes.forEach(n -> System.out.println("  - " + n));
        if (results.size() < STEPS) {
            bad++;
            System.out.println("  - solo " + results.size() + " de " + STEPS + " pasos");
        }
        System.out.println();
        System.out.println("  " + results.stream().filter(r -> r.startsWith("[OK ]")).count() + " bien, " + bad + " mal");
        if (bad > 0) {
            throw new IllegalStateException("lo que se recuerda de la mano del rival falla");
        }
    }

    private static void steps(final NeoMatchUI gui, final Game game, final Player me, final List<String> results) {
        final Player ai = me.getOpponents().get(0);
        expect(gui, ai, results, "al empezar no se ve nada");

        // Thoughtseize de verdad: ensenya la mano y descarta una.
        final Card ts = me.getCardsIn(ZoneType.Hand).get(0);
        final SpellAbility sa = ts.getFirstSpellAbility();
        sa.setActivatingPlayer(me);
        sa.getTargets().add(ai);
        AbilityUtils.resolve(sa);
        results.add(ok(ai.getCardsIn(ZoneType.Hand).size() == 3 && seen(gui, ai).size() == 3,
                "tras Thoughtseize, las 3 que quedan: " + seen(gui, ai)));

        ai.drawCard();
        results.add(ok(ai.getCardsIn(ZoneType.Hand).size() == 4 && seen(gui, ai).size() == 3,
                "la que roba despues, no: " + seen(gui, ai)));

        game.getAction().moveToHand(ai.getCardsIn(ZoneType.Battlefield).get(0), null);
        results.add(ok(seen(gui, ai).size() == 4 && seen(gui, ai).contains("Grizzly Bears"),
                "la que vuelve del campo, si: " + seen(gui, ai)));

        // Una carta a la biblioteca sin ensenyarla: podria ser cualquiera.
        game.getAction().moveToLibrary(ai.getCardsIn(ZoneType.Hand).get(0), null);
        expect(gui, ai, results, "deja una en la biblioteca: se olvida la mano");

        // Ensenyada en la biblioteca y a la mano en el mismo efecto.
        Card top = ai.getCardsIn(ZoneType.Library).get(0);
        String name = top.getName();
        me.getController().reveal(new CardCollection(top), ZoneType.Library, ai, "", false);
        game.getAction().moveToHand(top, null);
        expect(gui, ai, results, "busca, ensenya y a la mano", name);

        // Ensenyada, pero barajada antes de robarla.
        top = ai.getCardsIn(ZoneType.Library).get(0);
        me.getController().reveal(new CardCollection(top), ZoneType.Library, ai, "", false);
        ai.shuffle(null);
        game.getAction().moveToHand(top, null);
        expect(gui, ai, results, "ensenyada y barajada, no", name);

        // Ensenyada y robada mas tarde, con otro efecto resuelto en medio.
        top = ai.getCardsIn(ZoneType.Library).get(0);
        me.getController().reveal(new CardCollection(top), ZoneType.Library, ai, "", false);
        game.fireEvent(new GameEventSpellResolved(sa, false));
        game.getAction().moveToHand(top, null);
        expect(gui, ai, results, "ensenyada y robada mas tarde, no", name);

        // Un morfo sale boca abajo: tampoco se sabe cual era.
        final Card hidden = ai.getCardsIn(ZoneType.Hand).stream()
                .filter(c -> !seen(gui, ai).contains(c.getName())).findFirst().orElseThrow();
        hidden.turnFaceDown(true);
        game.getAction().moveToPlay(hidden, null, forge.game.ability.AbilityKey.newMap());
        expect(gui, ai, results, "sale una boca abajo: se olvida la mano");

        // Lo que revela PAGANDO UN COSTE: Port Town de verdad ("puedes revelar
        // una Llanura o Isla de tu mano"), y decide la IA.
        if (ai.getCardsIn(ZoneType.Hand).stream().noneMatch(KnownHandCheck::plainsOrIsland)) {
            game.getAction().moveToHand(ai.getCardsIn(ZoneType.Library).stream()
                    .filter(KnownHandCheck::plainsOrIsland).findFirst().orElseThrow(), null);
        }
        final Card town = ai.getCardsIn(ZoneType.Graveyard).stream()
                .filter(c -> c.getName().equals("Port Town")).findFirst().orElseThrow();
        final Card played = game.getAction().moveToPlay(town, null, forge.game.ability.AbilityKey.newMap());
        final List<String> shown = seen(gui, ai);
        results.add(ok(!played.isTapped() && shown.size() == 1
                && (shown.contains("Plains") || shown.contains("Island")),
                "la que revela para que Port Town entre enderezada, si: " + shown));
    }

    private static boolean plainsOrIsland(final Card c) {
        return c.getName().equals("Plains") || c.getName().equals("Island");
    }

    private static List<String> seen(final NeoMatchUI gui, final Player p) {
        final List<String> out = new ArrayList<>();
        for (final Card c : p.getCardsIn(ZoneType.Hand)) {
            if (gui.mayView(c.getView())) {
                out.add(c.getName());
            }
        }
        return out;
    }

    private static void expect(final NeoMatchUI gui, final Player p, final List<String> results,
                               final String what, final String... names) {
        final List<String> got = seen(gui, p);
        results.add(ok(got.equals(Arrays.asList(names)), what + ": " + got));
    }

    private static String ok(final boolean good, final String what) {
        return (good ? "[OK ] " : "[MAL] ") + what;
    }
}
