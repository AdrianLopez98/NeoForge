package forge.neo.match;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.atomic.AtomicBoolean;

import forge.game.Game;
import forge.game.card.Card;
import forge.game.phase.PhaseHandler;
import forge.game.phase.PhaseType;
import forge.game.player.Player;
import forge.game.zone.ZoneType;
import forge.gamemodes.match.input.Input;
import forge.gamemodes.match.input.InputPassPriority;
import forge.gamemodes.match.input.InputPayMana;
import forge.gui.GuiBase;
import forge.interfaces.IMacroSystem;
import forge.neo.tutorial.TutorialLesson;
import forge.neo.tutorial.TutorialState;
import forge.player.PlayerControllerHuman;

/**
 * Un bucle de maná repetido (parte de run.cmd macrocheck), con video de Discord
 * del 01-01-2027: <i>"repeating Basalt Monolith loop skips my main phase to
 * declare attackers ... sometimes it taps my other mana sources"</i>.
 *
 * <p>Basalt Monolith con Forsaken Monument: girar (+4), {3} para enderezar,
 * pasar. Se hace una vez a mano y se repite {@link #LOOPS}. Cada vuelta deja un
 * maná de mas, asi que al acabar se sabe exactamente cuanto tiene que haber, y
 * nada mas que el Monolito se puede haber girado.
 *
 * <p>Sin ventana el aviso se pinta en nada y la carrera no se da nunca, asi que
 * aqui tarda a proposito ({@code NeoMatchUI.promptLagForTest}). Sin el arreglo
 * ({@code SafeActions.Guarded.getKeptMarks}) acaba en el combate, sin mana y con
 * el Sol Ring girado, como en el video.
 */
final class MacroLoopCheck {

    private MacroLoopCheck() {
    }

    static final int LOOPS = Integer.getInteger("neo.macrocheck.loops", 5);

    /** Cuantas comprobaciones hace {@link #run}. */
    static final int CHECKS = 6;

    private static final String FOREST = "Forest|Set:M21";
    private static final String MONOLITH = "Basalt Monolith";

    private enum Stage { TAP, UNTAP, PAY, PASS, READY, PLAYING, DONE }

    private static volatile Stage stage = Stage.TAP;
    private static volatile Input acted;
    private static volatile long since;
    private static volatile boolean handOk;
    private static volatile boolean started;
    private static volatile boolean finished;
    private static volatile PhaseType endPhase;
    private static volatile int endPool = -1;
    private static volatile int endStack = -1;
    private static volatile boolean monolithReady;
    private static volatile String othersTapped = "";

    /** @return cuantas comprobaciones han fallado */
    static int run() {
        final TutorialLesson lesson = position();
        final NeoMatchUI[] gui = new NeoMatchUI[1];
        final AtomicBoolean alive = new AtomicBoolean(true);
        final Thread poller = new Thread(() -> {
            while (alive.get() && stage != Stage.DONE) {
                try {
                    step(gui[0]);
                    Thread.sleep(20L);
                } catch (final InterruptedException e) {
                    Thread.currentThread().interrupt();
                    return;
                } catch (final ReflectiveOperationException e) {
                    System.out.println("  " + e);
                    stage = Stage.DONE;
                } catch (final RuntimeException e) {
                    // La partida puede estar a medio montar: se vuelve a mirar.
                }
            }
        }, "macroloop-poll");
        poller.setDaemon(true);
        System.out.println("  Mesa: Basalt Monolith y Forsaken Monument. Se repite " + LOOPS + " veces girar, enderezar y pasar.");
        NeoGame.playTutorial(lesson, new TutorialState(lesson.getState()), NeoMatchUI.Mode.AUTO_PLAY, 90, null, false, ui -> {
            gui[0] = ui;
            NeoMatchUI.promptLagForTest = Integer.getInteger("neo.macrocheck.lag", 120);
            ui.setAutoPlayHold(() -> stage != Stage.DONE);
            poller.start();
        });
        alive.set(false);
        NeoMatchUI.promptLagForTest = 0;

        // Con 0, la carrera no se ha dado y la prueba no dice nada de ella.
        System.out.println("  [info] elecciones que el aviso habia borrado: " + SafeActions.Guarded.REPLAY_RESCUES.get());
        int bad = 0;
        bad += check(handOk, "el bucle hecho a mano deja 1 mana y el Monolito enderezado", "el bucle a mano no salio: la prueba no prueba nada");
        bad += check(started && finished, "la repeticion arranca y acaba sola", "la repeticion no arranco o no acabo");
        bad += check(endPhase == PhaseType.MAIN1, "al acabar sigues en tu fase principal", "al acabar estas en " + endPhase);
        bad += check(endPool == 1 + LOOPS, "hay " + (1 + LOOPS) + " mana: las " + LOOPS + " vueltas enteras", "hay " + endPool + " mana y tenian que ser " + (1 + LOOPS));
        bad += check(monolithReady && endStack == 0, "el Monolito queda enderezado y la pila vacia", "Monolito enderezado=" + monolithReady + ", pila=" + endStack);
        bad += check(othersTapped.isEmpty(), "no se ha girado ninguna otra fuente de mana", "se han girado:" + othersTapped);
        return bad;
    }

    private static void step(final NeoMatchUI ui) throws ReflectiveOperationException {
        if (ui == null || ui.getGameView() == null || ui.getGameView().getGame() == null
                || !(ui.getGameController() instanceof PlayerControllerHuman gc)) {
            return;
        }
        final Game game = ui.getGameView().getGame();
        final Player me = game.getRegisteredPlayers().stream().filter(p -> !p.isAI()).findFirst().orElse(null);
        final Card monolith = me == null ? null : find(me, MONOLITH);
        if (monolith == null) {
            return;
        }
        final PhaseHandler ph = game.getPhaseHandler();
        final Input input = gc.getInputQueue().getInput();
        final IMacroSystem macros = gc.macros();
        final boolean priority = input instanceof InputPassPriority;
        final boolean empty = game.getStack().isEmpty();
        final int pool = me.getManaPool().totalMana();
        switch (stage) {
            case TAP:
                if (priority && empty && ph.isPlayerTurn(me) && ph.getPhase() == PhaseType.MAIN1) {
                    act(input, Stage.UNTAP, () -> gc.selectCard(monolith.getView(), null, null));
                }
                break;
            case UNTAP:
                if (priority && input != acted && pool == 4) {
                    act(input, Stage.PAY, () -> gc.selectCard(monolith.getView(), null, null));
                }
                break;
            case PAY:
                if (input instanceof InputPayMana) {
                    act(input, Stage.PASS, gc::selectButtonOk);
                }
                break;
            case PASS:
                if (priority && input != acted && !empty) {
                    act(input, Stage.READY, gc::selectButtonOk);
                }
                break;
            case READY:
                if (priority && input != acted && empty && !monolith.isTapped() && pool == 1) {
                    handOk = others(me).isEmpty();
                    stage = Stage.PLAYING;
                    since = System.currentTimeMillis();
                    repeat(ui, gc);
                }
                break;
            case PLAYING:
                if (macros.isReplaying()) {
                    started = true;
                } else if (started && !finished) {
                    finished = true;
                    since = System.currentTimeMillis();
                } else if (finished && System.currentTimeMillis() - since > 1500) {
                    // Un rato despues: si sobra un pase, es ahora cuando se ve.
                    endPhase = ph.getPhase();
                    endPool = pool;
                    endStack = game.getStack().size();
                    monolithReady = !monolith.isTapped();
                    othersTapped = others(me);
                    finish(ui);
                }
                if (System.currentTimeMillis() - since > 40000) {
                    finish(ui);
                }
                break;
            default:
                break;
        }
    }

    private static void act(final Input input, final Stage next, final Runnable what) {
        acted = input;
        stage = next;
        GuiBase.getInterface().invokeInEdtLater(what);
    }

    private static void finish(final NeoMatchUI ui) {
        stage = Stage.DONE;
        ui.nudgeAutoPlay();
    }

    /**
     * Repetir TODO lo hecho en el turno, {@link #LOOPS} veces. Sin jugador, las
     * preguntas las contesta su valor de fabrica (el ultimo tramo, una vez): el
     * bucle y el numero se le dan aqui a mano. Los dialogos ya los prueba
     * {@link MacroCheck}.
     */
    private static void repeat(final NeoMatchUI ui, final PlayerControllerHuman gc) throws ReflectiveOperationException {
        final Object m = gc.macros();
        final Class<?> c = forge.player.RecordActionsMacroSystem.class;
        final var history = c.getDeclaredField("history");
        final var actions = c.getDeclaredField("actions");
        final var thread = c.getDeclaredField("playbackThread");
        final var start = c.getDeclaredMethod("startPlayback", int.class);
        for (final java.lang.reflect.AccessibleObject o : List.of(history, actions, thread, start)) {
            o.setAccessible(true);
        }
        ui.holdAutoPassForMacro(gc);
        @SuppressWarnings("unchecked")
        final List<Object> to = (List<Object>) actions.get(m);
        to.clear();
        to.addAll((List<?>) history.get(m));
        System.out.println("  El bucle: " + to.size() + " pasos");
        ((ThreadPoolExecutor) thread.get(m)).execute(() -> {
            try {
                start.invoke(m, LOOPS);
            } catch (final ReflectiveOperationException e) {
                System.out.println("  " + e);
            }
        });
    }

    private static Card find(final Player me, final String name) {
        return me.getCardsIn(ZoneType.Battlefield).stream().filter(c -> name.equals(c.getName())).findFirst().orElse(null);
    }

    private static String others(final Player me) {
        final StringBuilder out = new StringBuilder();
        for (final Card c : me.getCardsIn(ZoneType.Battlefield)) {
            if (c.isTapped() && !MONOLITH.equals(c.getName())) {
                out.append(' ').append(c.getName());
            }
        }
        return out.toString();
    }

    private static TutorialLesson position() {
        final String library = String.join(";", Collections.nCopies(20, FOREST));
        return new TutorialLesson("macroloop", Arrays.asList(
                "turn=3", "activeplayer=human", "activephase=MAIN1", "humanlife=20", "ailife=20",
                "humanbattlefield=" + MONOLITH + ";Forsaken Monument;Sol Ring;Grizzly Bears;" + FOREST + ";" + FOREST + ";" + FOREST,
                "humanhand=", "humanlibrary=" + library, "humangraveyard=", "humanexile=", "humancommand=",
                "aibattlefield=" + FOREST, "aihand=", "ailibrary=" + library, "aigraveyard=", "aiexile=", "aicommand="), List.of());
    }

    private static int check(final boolean ok, final String good, final String bad) {
        System.out.printf(Locale.ROOT, "  [%s] %s%n", ok ? "OK" : "MAL", ok ? good : bad);
        return ok ? 0 : 1;
    }
}
