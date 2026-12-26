package forge.neo.match;

import java.util.Arrays;
import java.util.List;
import java.util.Set;

import forge.game.Game;
import forge.game.card.Card;
import forge.game.card.CardView;
import forge.game.phase.PhaseType;
import forge.game.player.Player;
import forge.game.zone.ZoneType;
import forge.gamemodes.match.input.Input;
import forge.gamemodes.match.input.InputPassPriority;
import forge.gamemodes.match.input.InputSelectTargets;
import forge.gui.GuiBase;
import forge.neo.tutorial.TutorialLesson;
import forge.neo.tutorial.TutorialState;
import forge.player.PlayerControllerHuman;

/**
 * <b>Lanzar como aventura desde el cementerio al morir</b>
 * ({@code run.cmd graveadventurecheck}).
 *
 * <p>Discord, 26-12-2026 (azu, Android, Commander): <i>"my Hildebrand died and
 * was put to graveyard and triggered his effect but I could figure out a way to
 * cast him as an adventure. He was showing up in the command zone though"</i> (lo
 * del mando es el efecto, que lleva su nombre y su dibujo). El motor deja
 * lanzarla al clicarla en el cementerio, pero no la publica: ni brillaba, ni
 * salia junto a la mano, ni contaba para el pase automatico.
 *
 * <p>Dos partidas: Hildibrand Manderville <b>de comandante</b> (su aventura es
 * un instantaneo) y Mosswood Dreadknight (un conjuro). Muere de verdad con un
 * Murder, se mira que se marque, se clica y se resuelve. De control, otra
 * criatura con aventura en el cementerio que no ha muerto: no se marca. El
 * {@code [info]} dira cuando lo publique Forge.
 */
public final class GraveAdventureCheck {

    private GraveAdventureCheck() {
    }

    private static final String CONTROL = "Bonecrusher Giant";

    private static int passed;
    private static int failed;

    private static final class Seen {
        volatile int stage;
        volatile long since;
        volatile int id = -1;
        volatile boolean before;
        volatile boolean effect;
        volatile boolean shared;
        volatile boolean marked;
        volatile boolean stops;
        volatile boolean control = true;
        volatile boolean listed;
        volatile boolean cast;
        volatile boolean exiled;
        volatile String error;
    }

    public static void run() {
        passed = 0;
        failed = 0;
        play("Hildibrand Manderville", "FIC", true);
        play("Mosswood Dreadknight", "WOE", false);
        System.out.printf("%n  %d bien, %d mal%n", passed, failed);
        if (failed > 0) {
            throw new IllegalStateException(failed + " comprobacion(es) de la aventura del cementerio han fallado");
        }
    }

    private static void play(final String name, final String set, final boolean commander) {
        System.out.println("  " + name + (commander ? " (comandante)" : "") + ":");
        final TutorialLesson lesson = position(name, set, commander);
        final NeoMatchUI[] gui = new NeoMatchUI[1];
        final Seen seen = new Seen();
        final Thread poller = new Thread(() -> {
            while (seen.stage < 9) {
                try {
                    step(gui[0], seen, name);
                    Thread.sleep(50L);
                } catch (final InterruptedException e) {
                    return;
                } catch (final RuntimeException e) {
                    seen.error = e.toString();
                }
            }
        }, "graveadventurecheck-poll");
        poller.setDaemon(true);
        NeoGame.playTutorial(lesson, new TutorialState(lesson.getState()), NeoMatchUI.Mode.AUTO_PLAY, 35, null,
                false, ui -> {
                    gui[0] = ui;
                    ui.setAutoPlayHold(() -> seen.stage < 9);
                    poller.start();
                });
        final int reached = seen.stage;
        seen.stage = 9;
        if (reached < 9 && seen.error != null) {
            System.out.println("  [info] excepcion en la prueba: " + seen.error);
        }

        check(!seen.before, "viva en la mesa no se marca nada", "se marca antes de morir");
        check(seen.effect, "muere y va al cementerio con su permiso", "no llego a morir: la prueba no prueba nada");
        check(seen.shared, "OutsideCasts.missedBy la trae (lo que usa Android)", "OutsideCasts NO la trae: Android no la veria");
        check(seen.marked, "la interfaz la marca como lanzable", "la interfaz NO la marca");
        check(seen.stops, "y cuenta para no saltarse la fase", "no cuenta: el juego podria pasar de largo");
        check(!seen.control, CONTROL + ", que no ha muerto, no se marca", "se marca " + CONTROL + ", que no se puede lanzar");
        check(seen.cast, "clicarla la lanza", "clicarla no la lanza");
        check(seen.exiled, "se resuelve la aventura y acaba en el exilio", "no acaba en el exilio");
        System.out.println("  [info] Forge " + (seen.listed ? "YA la publica: OutsideCasts.asAdventure sobra"
                : "sigue sin publicarla en getFlashback()"));
    }

    private static void step(final NeoMatchUI ui, final Seen seen, final String name) {
        if (ui == null || ui.getGameView() == null || ui.getGameView().getGame() == null
                || !(ui.getGameController() instanceof PlayerControllerHuman gc)) {
            return;
        }
        final Game game = ui.getGameView().getGame();
        Player found = null;
        for (final Player p : game.getPlayers()) {
            if (!p.isAI()) {
                found = p;
            }
        }
        final Player me = found;
        if (me == null) {
            return;
        }
        final Input input = gc.getInputQueue().getInput();
        final boolean priority = input instanceof InputPassPriority;
        final long now = System.currentTimeMillis();

        if (seen.stage == 0) {
            final Card victim = named(me, ZoneType.Battlefield, name);
            final Card murder = named(me, ZoneType.Hand, "Murder");
            if (!priority || victim == null || murder == null || !game.getPhaseHandler().isPlayerTurn(me)
                    || game.getPhaseHandler().getPhase() != PhaseType.MAIN1) {
                return;
            }
            seen.id = victim.getId();
            seen.before = OutsideCasts.asAdventure(victim) || ui.isGraveAdventureCastable(victim.getView());
            seen.since = now;
            seen.stage = 1;
            click(gc, murder.getView());
            return;
        }
        if (now - seen.since < 900) {
            return;
        }
        seen.since = now;
        final Card grave = byId(me, ZoneType.Graveyard, seen.id);
        if (seen.stage == 1) {
            if (input instanceof InputSelectTargets) {
                click(gc, byId(me, ZoneType.Battlefield, seen.id).getView());
            } else if (grave == null || !game.getStack().isEmpty() || !priority) {
                GuiBase.getInterface().invokeInEdtLater(gc::selectButtonOk);
            } else {
                seen.effect = true;
                seen.shared = OutsideCasts.missedBy(me).contains(grave);
                seen.marked = ui.isGraveAdventureCastable(grave.getView());
                final Set<Integer> castable = NewlyCastable.castable(me);
                seen.stops = castable != null && castable.contains(seen.id);
                final Card other = named(me, ZoneType.Graveyard, CONTROL);
                seen.control = other == null || OutsideCasts.missedBy(me).contains(other)
                        || ui.isGraveAdventureCastable(other.getView());
                for (final CardView cv : me.getView().getFlashback()) {
                    seen.listed |= cv.getId() == seen.id;
                }
                seen.stage = 2;
                click(gc, grave.getView());
            }
            return;
        }
        if (seen.stage == 2) {
            seen.cast |= grave == null;
            if (byId(me, ZoneType.Exile, seen.id) != null) {
                seen.exiled = true;
                seen.stage = 9;
            } else if (seen.cast) {
                GuiBase.getInterface().invokeInEdtLater(gc::selectButtonOk);
            }
        }
    }

    private static void click(final PlayerControllerHuman gc, final CardView card) {
        GuiBase.getInterface().invokeInEdtLater(() -> gc.selectCard(card, null, null));
    }

    private static Card named(final Player me, final ZoneType zone, final String name) {
        for (final Card c : me.getCardsIn(zone)) {
            if (name.equals(c.getName())) {
                return c;
            }
        }
        return null;
    }

    private static Card byId(final Player me, final ZoneType zone, final int id) {
        for (final Card c : me.getCardsIn(zone)) {
            if (c.getId() == id) {
                return c;
            }
        }
        return null;
    }

    private static TutorialLesson position(final String name, final String set, final boolean commander) {
        final String swamp = "Swamp|Set:M21";
        final String lands = String.join(";", java.util.Collections.nCopies(8, swamp));
        final String library = String.join(";", java.util.Collections.nCopies(7, swamp));
        return new TutorialLesson("graveadventure", Arrays.asList(
                "turn=3", "activeplayer=human", "activephase=MAIN1", "humanlife=20", "ailife=20",
                "humanbattlefield=" + name + "|Set:" + set + (commander ? "|IsCommander" : "") + ";" + lands,
                "humanhand=Murder|Set:M20", "humanlibrary=" + library,
                "humangraveyard=" + CONTROL + "|Set:ELD", "humanexile=", "humancommand=",
                "aibattlefield=", "aihand=", "ailibrary=" + library,
                "aigraveyard=", "aiexile=", "aicommand="), List.of());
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
