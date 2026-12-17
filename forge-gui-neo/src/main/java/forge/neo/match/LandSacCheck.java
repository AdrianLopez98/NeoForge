package forge.neo.match;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;

import forge.game.Game;
import forge.game.card.Card;
import forge.game.phase.PhaseType;
import forge.game.player.Player;
import forge.game.spellability.SpellAbility;
import forge.game.zone.ZoneType;
import forge.gamemodes.match.input.InputPassPriority;
import forge.gui.GuiBase;
import forge.neo.tutorial.TutorialLesson;
import forge.neo.tutorial.TutorialState;
import forge.player.PlayerControllerHuman;

/**
 * {@code run.cmd landsaccheck}: se juega Lotus Field de verdad y se mira si el
 * motor se PARA (un {@code InputPassPriority} vivo) con su disparo de
 * sacrificar arriba del stack. Y lo mismo con una tierra que devuelve otra a la
 * mano (Simic Growth Chamber). Ver {@link LandSacMana}.
 */
public final class LandSacCheck {

    private LandSacCheck() {
    }

    private static int passed;
    private static int failed;

    private static final String FIELD = "Lotus Field|Set:M20";
    private static final String SPELUNKING = "Spelunking|Set:LCI";
    private static final String AMULET = "Amulet of Vigor|Set:WWK";
    private static final String FOREST = "Forest|Set:M21";
    private static final String VISIONARY = "Elvish Visionary|Set:M13";
    private static final String CHAMBER = "Simic Growth Chamber|Set:DIS";
    private static final String SKYFISHER = "Kor Skyfisher|Set:ZEN";
    private static final String PLAINS = "Plains|Set:M21";

    private static final class Seen {
        final AtomicBoolean played = new AtomicBoolean();
        final AtomicBoolean trigger = new AtomicBoolean();
        final AtomicBoolean stopped = new AtomicBoolean();
        final AtomicBoolean floated = new AtomicBoolean();
        final AtomicBoolean resolved = new AtomicBoolean();
    }

    public static void run() {
        passed = 0;
        failed = 0;
        SafeActions.forceScanOnForTest();

        final String before = System.getProperty("neo.landsacmana");
        try {
            System.setProperty("neo.landsacmana", "false");
            Seen s = play("sin el arreglo", SPELUNKING + ";" + FOREST + "|Tapped", FIELD, false);
            check(s.played.get() && s.resolved.get() && !s.stopped.get(),
                    "sin el arreglo el disparo se resuelve solo (la prueba ve el fallo)");
        } finally {
            if (before == null) {
                System.clearProperty("neo.landsacmana");
            } else {
                System.setProperty("neo.landsacmana", before);
            }
        }

        Seen s = play("Lotus Field enderezada (Spelunking)", SPELUNKING + ";" + FOREST + "|Tapped", FIELD, true);
        check(s.stopped.get(), "se para con el sacrificio arriba del stack");
        check(s.floated.get(), "y Lotus Field se gira por mana antes de sacrificar");
        check(s.resolved.get(), "y con todo girado el disparo sigue y se resuelve");

        s = play("Lotus Field con Amulet of Vigor", AMULET + ";" + FOREST + "|Tapped", FIELD, true);
        check(s.stopped.get() && s.floated.get() && s.resolved.get(),
                "con el disparo de enderezar por encima tambien da tiempo a girarla");

        s = play("todo girado", FOREST + "|Tapped;" + FOREST + "|Tapped", FIELD, false);
        check(s.played.get() && s.resolved.get() && !s.stopped.get(),
                "sin nada que girar no se para");

        s = play("otro disparo tuyo", FOREST + ";" + FOREST + ";" + FOREST, VISIONARY, false);
        check(s.trigger.get() && !s.stopped.get(),
                "un disparo tuyo que no sacrifica no te para aunque tengas tierras");

        s = play("Simic Growth Chamber y un bosque enderezado", FOREST, CHAMBER, true);
        check(s.stopped.get(), "una tierra que devuelve otra a la mano tambien te para");
        check(s.floated.get() && s.resolved.get(), "y giras el bosque antes de devolverlo");

        s = play("Simic Growth Chamber, todo girado", FOREST + "|Tapped", CHAMBER, false);
        check(s.played.get() && s.resolved.get() && !s.stopped.get(),
                "con todo girado, devolver la tierra no te para");

        s = play("Kor Skyfisher", PLAINS + ";" + PLAINS + ";" + PLAINS, SKYFISHER, false);
        check(s.trigger.get() && !s.stopped.get(),
                "devolver un permanente cualquiera no te para");

        System.out.printf(Locale.ROOT, "%n  %d bien, %d mal%n", passed, failed);
        if (failed > 0) {
            throw new IllegalStateException(failed + " comprobacion(es) de girar la tierra antes de perderla han fallado");
        }
    }

    private static Seen play(final String title, final String battlefield, final String hand,
                             final boolean tapIt) {
        System.out.println("  Mesa: " + title);
        final Seen seen = new Seen();
        final List<String> state = Arrays.asList(
                "turn=3", "activeplayer=human", "activephase=MAIN1",
                "humanlife=20", "ailife=20",
                "humanbattlefield=" + battlefield,
                "humanhand=" + hand,
                "humanlibrary=" + (FOREST + ";").repeat(6) + FOREST,
                "humangraveyard=", "humanexile=", "humancommand=",
                "aibattlefield=", "aihand=",
                "ailibrary=" + (FOREST + ";").repeat(9) + FOREST,
                "aigraveyard=", "aiexile=", "aicommand=");
        final TutorialLesson lesson = new TutorialLesson("landsac", state, List.of());
        final AtomicBoolean alive = new AtomicBoolean(true);
        final NeoMatchUI[] gui = new NeoMatchUI[1];
        final Thread poller = new Thread(() -> {
            while (alive.get()) {
                try {
                    Thread.sleep(10L);
                    step(gui[0], seen, tapIt);
                } catch (final InterruptedException e) {
                    return;
                } catch (final RuntimeException e) {
                    // La partida puede estar a medio montar: se vuelve a mirar.
                }
            }
        }, "landsac-poll");
        poller.setDaemon(true);
        NeoGame.playTutorial(lesson, new TutorialState(lesson.getState()),
                NeoMatchUI.Mode.AUTO_PLAY, 12, null, false, ui -> {
                    gui[0] = ui;
                    // El piloto espera mientras falte jugar la carta o girar Lotus Field.
                    ui.setAutoPlayHold(() -> holding(ui, seen, tapIt));
                    poller.start();
                });
        alive.set(false);
        System.out.printf("       jugada=%s disparo=%s parada=%s girada=%s resuelto=%s%n",
                seen.played, seen.trigger, seen.stopped, seen.floated, seen.resolved);
        return seen;
    }

    private static boolean holding(final NeoMatchUI ui, final Seen seen, final boolean tapIt) {
        final PlayerControllerHuman gc = controller(ui);
        if (gc == null || !(gc.getInputQueue().getInput() instanceof InputPassPriority)) {
            return false;
        }
        final Game game = ui.getGameView().getGame();
        if (game.getStack().isEmpty()) {
            return !seen.played.get();
        }
        return tapIt && sacOnTop(game) && untappedLand(human(game)) != null;
    }

    private static void step(final NeoMatchUI ui, final Seen seen, final boolean tapIt) {
        final PlayerControllerHuman gc = controller(ui);
        if (gc == null) {
            return;
        }
        final Game game = ui.getGameView().getGame();
        final Player me = human(game);
        final boolean priority = gc.getInputQueue().getInput() instanceof InputPassPriority;
        if (game.getStack().isEmpty()) {
            if (seen.trigger.get()) {
                seen.resolved.set(true);
            }
            if (priority && !seen.played.get() && game.getPhaseHandler().getPhase() == PhaseType.MAIN1
                    && !me.getCardsIn(ZoneType.Hand).isEmpty()) {
                final Card card = me.getCardsIn(ZoneType.Hand).getFirst();
                seen.played.set(true);
                GuiBase.getInterface().invokeInEdtLater(() -> gc.selectCard(card.getView(), null, null));
            }
            return;
        }
        final SpellAbility top = game.getStack().peekAbility();
        if (top == null || !top.isTrigger()) {
            return;
        }
        seen.trigger.set(true);
        if (!priority || game.getPhaseHandler().getPhase() != PhaseType.MAIN1) {
            return;
        }
        // El de Elvish Visionary cuenta como parada igual: no tendria que haberla.
        if (sacOnTop(game) || !tapIt) {
            seen.stopped.set(true);
        }
        final Card field = untappedLand(me);
        if (tapIt && sacOnTop(game) && field != null && seen.floated.compareAndSet(false, true)) {
            GuiBase.getInterface().invokeInEdtLater(() -> gc.selectCard(field.getView(), null, null));
            pause(1500L);
            seen.floated.set(field.isTapped());
            GuiBase.getInterface().invokeInEdtLater(ui::nudgeAutoPlay);
        }
    }

    private static void pause(final long ms) {
        try {
            Thread.sleep(ms);
        } catch (final InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private static boolean sacOnTop(final Game game) {
        final SpellAbility top = game.getStack().peekAbility();
        return top != null && top.isTrigger() && (top.getApi() == forge.game.ability.ApiType.Sacrifice
                    || top.getApi() == forge.game.ability.ApiType.ChangeZone);
    }

    private static Card untappedLand(final Player me) {
        for (final Card c : me.getCardsIn(ZoneType.Battlefield)) {
            if (c.isLand() && !c.isTapped()) {
                return c;
            }
        }
        return null;
    }

    private static PlayerControllerHuman controller(final NeoMatchUI ui) {
        return ui != null && ui.getGameView() != null && ui.getGameView().getGame() != null
                && ui.getGameController() instanceof PlayerControllerHuman gc ? gc : null;
    }

    private static Player human(final Game game) {
        for (final Player p : game.getPlayers()) {
            if (!p.getController().isAI()) {
                return p;
            }
        }
        return null;
    }

    private static void check(final boolean ok, final String what) {
        if (ok) {
            passed++;
            System.out.println("  OK   " + what);
        } else {
            failed++;
            System.out.println("  MAL  " + what);
        }
    }
}
