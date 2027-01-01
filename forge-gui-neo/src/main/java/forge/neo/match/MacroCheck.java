package forge.neo.match;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

import forge.game.Game;
import forge.game.card.Card;
import forge.game.phase.PhaseHandler;
import forge.game.phase.PhaseType;
import forge.game.player.Player;
import forge.game.zone.ZoneType;
import forge.gamemodes.match.YieldController;
import forge.gamemodes.match.input.InputPassPriority;
import forge.gui.GuiBase;
import forge.interfaces.IMacroSystem;
import forge.localinstance.properties.ForgePreferences.FPref;
import forge.neo.tutorial.TutorialLesson;
import forge.neo.tutorial.TutorialState;
import forge.player.PlayerControllerHuman;

/**
 * Las macros de Forge, jugadas de verdad (run.cmd macrocheck).
 *
 * <p>Pedidas en r/forgeMTG el 15-09-2026 ("REC Macro"). Desde Forge #13234
 * (11-12-2026) ya no se graban: el motor ({@code RecordActionsMacroSystem})
 * apunta lo que haces en el turno y el tramo entre dos prioridades con la pila
 * vacia es el bucle que "Repetir acciones" ofrece. Se engancha en los metodos
 * del controlador por los que pasan NUESTROS clics
 * ({@code PlayerControllerHuman.selectCard}), y las preguntas de la
 * repeticion (desde que paso, como se llama, cuantas veces) llegan por
 * nuestros dialogos. Eso es lo que no se puede dar por hecho:
 *
 * <ol>
 *   <li>En tu fase principal se clica un Bosque, por el mismo metodo que llama
 *       la mesa: se gira y dispara el Manabarbs, que se resuelve.</li>
 *   <li>Con la pila vacia otra vez, el motor tiene un bucle que repetir, y
 *       "Repetir acciones" de la mesa lo ve ({@code canRepeatMacro}).</li>
 *   <li>Se endereza el Bosque (en el hilo de la partida: el bucle es de ESTE
 *       turno, el motor lo olvida al cambiar) y se repite, como el boton: el
 *       Bosque se gira SOLO, el disparo se resuelve y la repeticion acaba.</li>
 *   <li>Mientras se repite, el pase automatico esta apagado, y al acabar
 *       vuelve a como estaba.</li>
 * </ol>
 *
 * <p>El piloto automatico se retiene en esa fase principal
 * ({@code NeoMatchUI.setAutoPlayHold}): si no, pasaria la prioridad antes de
 * que la prueba pudiera clicar nada.
 */
public final class MacroCheck {

    private MacroCheck() {
    }

    private static final String FOREST = "Forest|Set:M21";
    private static final String MANABARBS = "Manabarbs|Set:M10";

    private static final int WAIT_CLICK = 0;
    private static final int CLICKED = 1;
    private static final int UNTAPPING = 2;
    private static final int PLAYING = 3;
    private static final int DONE = 4;

    private static final FPref AUTO_PASS = FPref.YIELD_AUTO_PASS_NO_ACTIONS;

    private static volatile String lastDebug;

    private static int passed;
    private static int failed;

    /** Lo que va viendo la prueba. Lo escriben el sondeo y el hilo de interfaz. */
    private static final class Seen {
        final AtomicInteger stage = new AtomicInteger(WAIT_CLICK);
        final AtomicInteger turn = new AtomicInteger(-1);
        final AtomicLong since = new AtomicLong();
        /** El pase automatico que tenia la partida antes de la prueba. */
        volatile String autoPassBefore;
        final AtomicBoolean tappedByClick = new AtomicBoolean();
        final AtomicBoolean loopOffered = new AtomicBoolean();
        final AtomicBoolean tableSeesLoop = new AtomicBoolean();
        final AtomicBoolean untappedBeforePlay = new AtomicBoolean();
        final AtomicBoolean autoPassOffReplaying = new AtomicBoolean();
        final AtomicBoolean replayStarted = new AtomicBoolean();
        final AtomicBoolean engineKnowsReplay = new AtomicBoolean();
        final AtomicBoolean autoPassOffBeforeStart = new AtomicBoolean();
        final AtomicBoolean replayTapped = new AtomicBoolean();
        final AtomicBoolean replayFinished = new AtomicBoolean();
        final AtomicBoolean stackEmptyAtReplayEnd = new AtomicBoolean();
        final AtomicBoolean autoPassBackAfterReplay = new AtomicBoolean();
        final AtomicLong replayEndedAt = new AtomicLong();
    }

    public static void run() {
        passed = 0;
        failed = 0;

        final TutorialLesson lesson = position();
        final TutorialState state = new TutorialState(lesson.getState());

        final NeoMatchUI[] gui = new NeoMatchUI[1];
        final Seen seen = new Seen();
        final AtomicBoolean alive = new AtomicBoolean(true);

        final Thread poller = new Thread(() -> {
            while (alive.get() && seen.stage.get() != DONE) {
                try {
                    step(gui[0], seen);
                    Thread.sleep(50L);
                } catch (final InterruptedException e) {
                    Thread.currentThread().interrupt();
                    return;
                } catch (final RuntimeException e) {
                    // La partida puede estar a medio montar: se vuelve a mirar.
                }
            }
        }, "macrocheck-poll");
        poller.setDaemon(true);

        System.out.println("  Mesa: un Bosque y un Manabarbs tuyos. Turno 3: se clica el Bosque, se"
                + " endereza y se repite el bucle.");
        final NeoGame.Result result = NeoGame.playTutorial(lesson, state,
                NeoMatchUI.Mode.AUTO_PLAY, 90, null, false, ui -> {
                    gui[0] = ui;
                    ui.setAutoPlayHold(() -> holding(ui, seen));
                    poller.start();
                });
        alive.set(false);

        System.out.printf(Locale.ROOT, "  Turnos jugados: %d%n", result.turns);

        check(seen.tappedByClick.get(),
                "el click en el Bosque (el de la mesa) lo gira",
                "el click en el Bosque no lo giro");
        check(seen.loopOffered.get(),
                "con la pila vacia otra vez, el motor tiene un bucle que repetir",
                "el motor no ofrece ningun bucle: el click de la mesa no llega a su historial");
        check(seen.tableSeesLoop.get(),
                "el boton \"Repetir acciones\" de la mesa lo ve",
                "la mesa no ve el bucle (canRepeatMacro)");
        check(seen.untappedBeforePlay.get(),
                "antes de repetir, el Bosque estaba enderezado",
                "no se llego a repetir con el Bosque enderezado: la prueba no prueba nada");
        check(seen.replayStarted.get(),
                "la repeticion arranca (desde que paso, nombre y cuantas veces, por nuestros dialogos)",
                "la repeticion no arranco: alguna de sus preguntas la cancelo");
        check(seen.autoPassOffBeforeStart.get(),
                "hasta que la repeticion arranca (va en diferido), el pase sigue apagado",
                "el pase volvio antes de que arrancara la repeticion: pasaria la prioridad del bucle");
        check(seen.engineKnowsReplay.get(),
                "el controlador sentado (el relevo) sabe que se repite: el motor apaga su pase solo",
                "el relevo no sabe que se repite (isMacroActive): el pase automatico puede colarse");
        check(seen.autoPassOffReplaying.get(),
                "mientras se repite, el pase automatico esta apagado",
                "el pase automatico seguia encendido repitiendo");
        check(seen.replayTapped.get(),
                "la repeticion volvio a girar el Bosque ella sola",
                "la repeticion no giro el Bosque");
        check(seen.replayFinished.get(),
                "la repeticion termino sola",
                "la repeticion no termino (se corto por tiempo)");
        check(seen.stackEmptyAtReplayEnd.get(),
                "al acabar, el disparo ya se ha resuelto",
                "la repeticion acabo con el disparo aun en el stack");
        check(seen.autoPassBackAfterReplay.get(),
                "al acabar la repeticion, el pase automatico vuelve",
                "al acabar la repeticion el pase automatico se quedo apagado");

        final int loop = MacroLoopCheck.run();
        failed += loop;
        passed += MacroLoopCheck.CHECKS - loop;

        System.out.printf(Locale.ROOT, "%n  %d bien, %d mal%n", passed, failed);
        if (failed > 0) {
            throw new IllegalStateException(failed + " comprobacion(es) de las macros han fallado");
        }
    }

    /** Retener el piloto en tu fase principal mientras la prueba juega. */
    private static boolean holding(final NeoMatchUI ui, final Seen seen) {
        final int s = seen.stage.get();
        if (s == DONE || ui.getGameView() == null) {
            return false;
        }
        final Game game = ui.getGameView().getGame();
        final Player me = human(game);
        if (me == null) {
            return false;
        }
        final PhaseHandler ph = game.getPhaseHandler();
        return ph.isPlayerTurn(me) && ph.getPhase() == PhaseType.MAIN1;
    }

    private static void step(final NeoMatchUI ui, final Seen seen) {
        if (ui == null || ui.getGameView() == null || ui.getGameView().getGame() == null) {
            return;
        }
        if (!(ui.getGameController() instanceof PlayerControllerHuman gc)) {
            return;
        }
        final Game game = ui.getGameView().getGame();
        final Player me = human(game);
        final Card forest = me == null ? null : forest(me);
        if (forest == null) {
            return;
        }
        final PhaseHandler ph = game.getPhaseHandler();
        final boolean myMain = ph.isPlayerTurn(me) && ph.getPhase() == PhaseType.MAIN1;
        final boolean priority = gc.getInputQueue().getInput() instanceof InputPassPriority;
        final boolean stackEmpty = game.getStack().isEmpty();
        final IMacroSystem macros = gc.macros();
        // El del asiento: es el que decide si la prioridad se pasa sola.
        final YieldController yields = NeoMatchUI.seated(gc).getYieldController();
        final long now = System.currentTimeMillis();
        if (Boolean.getBoolean("neo.macrocheck.debug")) {
            final String line = seen.stage.get() + " " + ph.getPhase() + " tapped=" + forest.isTapped()
                    + " stack=" + game.getStack().size() + " input="
                    + gc.getInputQueue().getInput() + " autopass=" + yields.getStringPref(AUTO_PASS)
                    + " loop=" + macros.hasRememberedActions() + " replaying=" + macros.isReplaying()
                    + " life=" + me.getLife();
            if (!line.equals(lastDebug)) {
                lastDebug = line;
                System.out.println("[macrocheck] " + line);
            }
        }

        switch (seen.stage.get()) {
            case WAIT_CLICK:
                if (myMain && priority && !forest.isTapped()) {
                    seen.turn.set(ph.getTurn());
                    seen.stage.set(CLICKED);
                    seen.since.set(now);
                    GuiBase.getInterface().invokeInEdtLater(() -> {
                        seen.autoPassBefore = yields.getStringPref(AUTO_PASS);
                        // Como lo trae NeoForge de fabrica.
                        yields.setPref(AUTO_PASS, "true");
                        // El MISMO metodo que llama la mesa al clicar una carta.
                        gc.selectCard(forest.getView(), null, null);
                    });
                }
                break;
            case CLICKED:
                if (forest.isTapped()) {
                    seen.tappedByClick.set(true);
                }
                if (forest.isTapped() && stackEmpty && priority && macros.hasRememberedActions()) {
                    seen.loopOffered.set(true);
                    seen.tableSeesLoop.set(ui.canRepeatMacro());
                    seen.stage.set(UNTAPPING);
                    seen.since.set(now);
                    // Enderezarlo, en el hilo de la partida (nunca desde aqui).
                    game.getAction().invoke(() -> forest.untap());
                } else if (now - seen.since.get() > 8000) {
                    finish(ui, gc, seen);
                }
                break;
            case UNTAPPING:
                if (!forest.isTapped() && priority && ph.getTurn() == seen.turn.get()) {
                    seen.untappedBeforePlay.set(true);
                    seen.stage.set(PLAYING);
                    seen.since.set(now);
                    // Lo que hace "Repetir acciones" (NeoMatchUI.playMacro), sin
                    // la comprobacion de que haya una persona: sin jugador, las
                    // preguntas las contesta su valor de fabrica. La repeticion
                    // arranca en diferido, que es justo lo que hay que vigilar.
                    seen.autoPassOffReplaying.set(true);
                    GuiBase.getInterface().invokeInEdtLater(() -> {
                        ui.startMacroRepeat(gc);
                        // Al volver, la repeticion casi nunca ha arrancado aun: el
                        // pase tiene que seguir apagado (si vuelve aqui, pasa la
                        // prioridad que el bucle espera).
                        seen.autoPassOffBeforeStart.set(!yields.getBoolPref(AUTO_PASS));
                    });
                } else if (now - seen.since.get() > 8000) {
                    finish(ui, gc, seen);
                }
                break;
            case PLAYING:
                if (macros.isReplaying()) {
                    seen.replayStarted.set(true);
                    // Mirado mientras se repite de verdad, no antes de arrancar.
                    if (yields.getBoolPref(AUTO_PASS)) {
                        seen.autoPassOffReplaying.set(false);
                    }
                    if (NeoMatchUI.seated(gc) instanceof PlayerControllerHuman sat && sat.isMacroActive()) {
                        seen.engineKnowsReplay.set(true);
                    }
                }
                if (forest.isTapped()) {
                    seen.replayTapped.set(true);
                    seen.replayStarted.set(true);
                }
                if (!seen.replayFinished.get()) {
                    if (now - seen.since.get() > 600 && seen.replayStarted.get() && !macros.isReplaying()
                            && stackEmpty) {
                        seen.replayFinished.set(true);
                        seen.stackEmptyAtReplayEnd.set(stackEmpty);
                        seen.replayEndedAt.set(now);
                    } else if (now - seen.since.get() > 20000) {
                        finish(ui, gc, seen);
                    }
                } else if (yields.getBoolPref(AUTO_PASS)) {
                    // La vuelta del pase la hace updateButtons, por su cuenta.
                    seen.autoPassBackAfterReplay.set(true);
                    finish(ui, gc, seen);
                } else if (now - seen.replayEndedAt.get() > 3000) {
                    finish(ui, gc, seen);
                }
                break;
            default:
                break;
        }
    }

    private static void finish(final NeoMatchUI ui, final PlayerControllerHuman gc, final Seen seen) {
        gc.getYieldController().setPref(AUTO_PASS, seen.autoPassBefore);
        seen.stage.set(DONE);
        nudgeIfStuck(ui, gc);
    }

    /**
     * Soltar el piloto solo si hace falta. Al acabar un paso de la prueba el
     * motor puede estar ya esperando (y nadie le va a repintar los botones) o
     * puede que un repintado le llegue igualmente; pulsar OK a ciegas en el
     * segundo caso pasa la prioridad DOS veces sobre el mismo aviso
     * (NoSuchElementException en InputQueue.removeInput). Asi que se espera un
     * poco y se pulsa solo si sigue en el mismo aviso.
     */
    private static void nudgeIfStuck(final NeoMatchUI ui, final PlayerControllerHuman gc) {
        final Object before = gc.getInputQueue().getInput();
        final Thread t = new Thread(() -> {
            try {
                Thread.sleep(800L);
            } catch (final InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            }
            final Object now = gc.getInputQueue().getInput();
            if (now != null && now == before) {
                ui.nudgeAutoPlay();
            }
        }, "macrocheck-nudge");
        t.setDaemon(true);
        t.start();
    }

    private static Player human(final Game game) {
        if (game == null) {
            return null;
        }
        for (final Player p : game.getRegisteredPlayers()) {
            if (!p.isAI()) {
                return p;
            }
        }
        return null;
    }

    private static Card forest(final Player me) {
        for (final Card c : me.getCardsIn(ZoneType.Battlefield)) {
            if ("Forest".equals(c.getName())) {
                return c;
            }
        }
        return null;
    }

    private static TutorialLesson position() {
        final String library = String.join(";", Collections.nCopies(20, FOREST));
        final List<String> state = Arrays.asList(
                "turn=3",
                "activeplayer=human",
                "activephase=MAIN1",
                "humanlife=20",
                "ailife=20",
                "humanbattlefield=" + FOREST + ";" + MANABARBS,
                "humanhand=",
                "humanlibrary=" + library,
                "humangraveyard=",
                "humanexile=",
                "humancommand=",
                "aibattlefield=" + FOREST,
                "aihand=",
                "ailibrary=" + library,
                "aigraveyard=",
                "aiexile=",
                "aicommand=");
        return new TutorialLesson("macro", state, List.of());
    }

    private static void check(final boolean ok, final String good, final String bad) {
        System.out.printf(Locale.ROOT, "  [%s] %s%n", ok ? "OK" : "MAL", ok ? good : bad);
        if (ok) {
            passed++;
        } else {
            failed++;
        }
    }
}
