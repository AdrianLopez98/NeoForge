package forge.neo.match;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Predicate;

import forge.game.Game;
import forge.game.card.Card;
import forge.game.phase.PhaseHandler;
import forge.game.phase.PhaseType;
import forge.game.player.Player;
import forge.game.zone.ZoneType;
import forge.gamemodes.match.input.Input;
import forge.gamemodes.match.input.InputAttack;
import forge.gamemodes.match.input.InputBlock;
import forge.gamemodes.match.input.InputLockUI;
import forge.gamemodes.match.input.InputPassPriority;
import forge.gui.GuiBase;
import forge.neo.NeoSettings;
import forge.neo.pad.PadPointer;
import forge.neo.pad.PadState;
import forge.neo.tutorial.TutorialLesson;
import forge.neo.tutorial.TutorialState;
import forge.player.PlayerControllerHuman;

/**
 * "Pasar todo hasta que mantenga un boton" ({@link HoldPriority}), con partidas
 * de verdad: {@code run.cmd holdprioritycheck}.
 *
 * <p>Tienes con que responder en todo momento (Shock y cuatro Montanyas) y un
 * oso; el rival, un gigante que ataca y un elfo que lanzar. Contesta la prueba,
 * no el piloto: apunta cada aviso del motor (prioridad, atacantes, bloqueadores)
 * y da OK, salvo lo que diga cada mesa.
 */
public final class HoldPriorityCheck {

    private HoldPriorityCheck() {
    }

    private static final String MOUNTAIN = "Mountain|Set:M21";

    private static int passed;
    private static int failed;
    /** El boton del movil: solo esperando, y nunca sin el modo. */
    private static boolean offers;
    private static boolean offeredOnce;

    /** Un aviso del motor que te espera a ti. */
    private record Stop(int turn, boolean mine, PhaseType phase, boolean stack, String what) {
        @Override
        public String toString() {
            return "T" + turn + (mine ? " tu " : " su ") + phase + (stack ? "+pila" : "") + " " + what;
        }

        boolean priority() {
            return "prioridad".equals(what);
        }
    }

    /** Lo que puede hacer cada mesa cuando le esperan. */
    private static final class Table {
        final List<Stop> stops = new CopyOnWriteArrayList<>();
        volatile NeoMatchUI ui;
        volatile PlayerControllerHuman gc;
        volatile Game game;
        volatile Player me;
        /** Alguna vez se pudo ofrecer el boton del movil, y alguna con una pregunta delante. */
        volatile boolean offered;
        volatile boolean offeredAsking;

        Stop last() {
            return stops.isEmpty() ? null : stops.get(stops.size() - 1);
        }

        PlayerControllerHuman seated() {
            return (PlayerControllerHuman) NeoMatchUI.seated(gc);
        }

        void click(final String name, final ZoneType zone) {
            for (final Card c : me.getCardsIn(zone)) {
                if (c.getName().equals(name) && !c.isTapped()) {
                    GuiBase.getInterface().invokeInEdtLater(() -> gc.selectCard(c.getView(), null, null));
                    return;
                }
            }
            throw new IllegalStateException("no esta " + name + " en " + zone);
        }

        Input input() {
            return gc.getInputQueue().getInput();
        }
    }

    /** Lo que hace una mesa en un aviso. True: ya ha contestado ella (no se da OK). */
    private interface Script {
        boolean at(Table t, Stop s) throws InterruptedException;
    }

    public static void run() {
        passed = 0;
        failed = 0;
        offers = true;
        offeredOnce = false;
        rule();
        pad();

        // Las paradas de fabrica: la bateria corre con una copia de los ajustes del jugador.
        final String mine = NeoSettings.get(NeoSettings.PHASE_STOPS_MINE, null);
        final String theirs = NeoSettings.get(NeoSettings.PHASE_STOPS_THEIRS, null);
        NeoSettings.set(NeoSettings.PHASE_STOPS_MINE, "");
        NeoSettings.set(NeoSettings.PHASE_STOPS_THEIRS, "");
        final String on = NeoSettings.get(NeoSettings.HOLD_PRIORITY, null);
        final String main = NeoSettings.get(NeoSettings.STOP_AT_MAIN, null);
        final String auto = NeoSettings.get(NeoSettings.AUTO_PASS, null);
        final String confirm = NeoSettings.get(NeoSettings.PASS_AFTER_CAST, null);
        NeoSettings.setBool(NeoSettings.AUTO_PASS, true);
        NeoSettings.setBool(NeoSettings.STOP_AT_MAIN, false);
        NeoSettings.setBool(NeoSettings.PASS_AFTER_CAST, false);
        HoldPriority.inPuzzles = true;
        try {
            games();
            // Al final: arranca y cierra JavaFX, y las mesas no lo quieren a medias.
            key();
        } finally {
            HoldPriority.hold(false);
            HoldPriority.inPuzzles = false;
            HoldPriority.ignoresAutoPass = false;
            NeoSettings.set(NeoSettings.HOLD_PRIORITY, on);
            NeoSettings.set(NeoSettings.PHASE_STOPS_MINE, mine);
            NeoSettings.set(NeoSettings.PHASE_STOPS_THEIRS, theirs);
            NeoSettings.set(NeoSettings.STOP_AT_MAIN, main);
            NeoSettings.set(NeoSettings.AUTO_PASS, auto);
            NeoSettings.set(NeoSettings.PASS_AFTER_CAST, confirm);
        }

        System.out.printf(Locale.ROOT, "%n  %d bien, %d mal%n", passed, failed);
        if (failed > 0) {
            throw new IllegalStateException(failed + " comprobacion(es) de pasar hasta mantener han fallado");
        }
    }

    private static void rule() {
        System.out.println("  La regla");
        final HoldPriority.Verdict none = HoldPriority.Verdict.NONE;
        final HoldPriority.Verdict stop = HoldPriority.Verdict.STOP;
        final HoldPriority.Verdict pass = HoldPriority.Verdict.PASS;
        // puesto, mantenido, pasando turno, ya parado, mi principal
        check(HoldPriority.decide(false, true, false, true, true) == none, "apagado no dice nada nunca");
        check(HoldPriority.decide(true, false, false, false, false) == pass, "encendido, pasa");
        check(HoldPriority.decide(true, false, false, false, true) == stop, "menos en tu fase principal");
        check(HoldPriority.decide(true, true, false, false, false) == stop, "y con el boton mantenido");
        check(HoldPriority.decide(true, false, true, false, true) == none, "\"Fin de turno\" manda");
        check(HoldPriority.decide(true, true, true, false, false) == stop, "pero el boton lo corta");
        NeoSettings.setBool(NeoSettings.HOLD_PRIORITY, false);
        HoldPriority.hold(true);
        check(!HoldPriority.held(), "con el ajuste apagado, el boton no hace nada");
        System.out.println();
    }

    /** Del boton del mando al motor, por el camino de verdad menos el hilo de JavaFX. */
    private static void pad() {
        NeoSettings.setBool(NeoSettings.HOLD_PRIORITY, true);
        final PadPointer p = new PadPointer(new PadPointer.Output() {
            @Override
            public void move(final double dx, final double dy) {
            }

            @Override
            public void press(final boolean down) {
            }

            @Override
            public void scroll(final int notches) {
            }

            @Override
            public void action(final forge.neo.pad.PadAction action) {
            }

            @Override
            public void hold(final boolean down) {
                HoldPriority.hold(down);
            }
        });
        final PadState s = new PadState();
        p.update(s, 0.01, 1000, 1);
        s.set(PadState.SELECT, true);
        p.update(s, 0.01, 1000, 1);
        check(HoldPriority.held(), "View/Share del mando, mantenido, es el boton");
        p.reset();
        check(!HoldPriority.held(), "y perder la ventana lo suelta");
        System.out.println();
    }

    /** La tecla, sobre una mesa de verdad: mientras dura, y solo ella la suelta. */
    private static void key() {
        NeoSettings.setBool(NeoSettings.HOLD_PRIORITY, true);
        final java.util.concurrent.CountDownLatch done = new java.util.concurrent.CountDownLatch(1);
        final Runnable body = () -> {
            try {
                final forge.neo.ui.TableScreen table = new forge.neo.ui.TableScreen(110, 300);
                final javafx.scene.Scene scene = new javafx.scene.Scene(table, 1200, 800);
                forge.neo.ui.TableKeys.guardFocusedButtons(scene, () -> table, ev -> false, () -> { });
                final javafx.scene.input.KeyCode f = javafx.scene.input.KeyCode.F;
                final javafx.scene.input.KeyCode space = javafx.scene.input.KeyCode.SPACE;
                press(table, f, true);
                check(HoldPriority.held() && warned(table), "la tecla mantenida para, y la barra lo dice");
                press(table, f, true);
                press(table, space, true);
                press(table, space, false);
                table.getActionBar().setPrompt("Waiting for IA-1...");
                check(HoldPriority.held() && warned(table),
                        "pasar con Espacio no la suelta, y el aviso aguanta el cambio de pregunta");
                press(table, f, false);
                check(!HoldPriority.held() && !warned(table), "soltarla si, y el aviso se va");
                NeoSettings.setBool(NeoSettings.HOLD_PRIORITY, false);
                press(table, f, true);
                check(!HoldPriority.held() && !warned(table), "con el ajuste apagado la tecla no hace nada");
                press(table, f, false);
                NeoSettings.setBool(NeoSettings.HOLD_PRIORITY, true);
            } catch (final RuntimeException e) {
                e.printStackTrace();
                check(false, "la prueba de la tecla: " + e);
            } finally {
                HoldPriority.setListener(null);
                done.countDown();
            }
        };
        try {
            javafx.application.Platform.startup(body);
        } catch (final IllegalStateException yaArrancado) {
            javafx.application.Platform.runLater(body);
        }
        try {
            check(done.await(60, java.util.concurrent.TimeUnit.SECONDS), "(la prueba de la tecla acaba)");
        } catch (final InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        javafx.application.Platform.exit();
        System.out.println();
    }

    private static void press(final forge.neo.ui.TableScreen on, final javafx.scene.input.KeyCode code,
                              final boolean down) {
        on.fireEvent(new javafx.scene.input.KeyEvent(down ? javafx.scene.input.KeyEvent.KEY_PRESSED
                : javafx.scene.input.KeyEvent.KEY_RELEASED, "", "", code, false, false, false, false));
    }

    private static boolean warned(final forge.neo.ui.TableScreen table) {
        final String note = forge.neo.NeoText.get("holdPriority.held");
        return table.getActionBar().lookupAll(".label").stream()
                .anyMatch(n -> n instanceof javafx.scene.control.Label l && l.getText() != null && l.getText().endsWith(note));
    }

    private static void games() {
        // 1. Apagado: como siempre. Con un Shock en la mano te para donde tienes parada.
        List<Stop> seen = play("apagado", false, 5, (t, s) -> false);
        check(has(seen, s -> s.mine() && s.phase() == PhaseType.MAIN2)
                        && has(seen, s -> !s.mine() && s.phase() == PhaseType.COMBAT_BEGIN),
                "apagado, te para en sus sitios de siempre");

        // 2. Encendido: solo tu primera fase principal. Lo obligatorio se pregunta igual.
        seen = play("encendido", true, 6, (t, s) -> false);
        check(has(seen, s -> s.turn() == 3 && s.priority()) && has(seen, s -> s.turn() == 5 && s.priority())
                        && !has(seen, s -> s.priority() && !(s.mine() && s.phase() == PhaseType.MAIN1 && !s.stack())),
                "encendido, la prioridad solo te para en tu primera fase principal");
        check(has(seen, s -> s.mine() && "atacantes".equals(s.what())), "declarar atacantes se pregunta igual");
        check(has(seen, s -> !s.mine() && "bloqueadores".equals(s.what())), "y declarar bloqueadores");

        // 3. Con "no saltarse mis principales", tambien la segunda.
        NeoSettings.setBool(NeoSettings.STOP_AT_MAIN, true);
        seen = play("y sin saltarse las principales", true, 4, (t, s) -> false);
        check(has(seen, s -> s.priority() && s.phase() == PhaseType.MAIN2)
                        && !has(seen, s -> s.priority() && !s.phase().isMain()),
                "con \"no saltarse mis fases principales\", tambien en la segunda");
        NeoSettings.setBool(NeoSettings.STOP_AT_MAIN, false);

        // 4. Mantenido: en cada prioridad, tambien sin parada en el rail, y con lo
        //    del rival en la pila. Soltado ya parado, sigue parado.
        final AtomicBoolean stayed = new AtomicBoolean();
        final AtomicBoolean manaKept = new AtomicBoolean();
        final AtomicBoolean freed = new AtomicBoolean();
        seen = play("mantenido hasta el hechizo del rival", true, 6, (t, s) -> {
            if (t.stops.size() == 1) {
                HoldPriority.hold(true);
            }
            if (s.priority() && !s.mine() && s.stack() && !freed.get()) {
                freed.set(true);
                HoldPriority.hold(false);
                final Input before = t.input();
                Thread.sleep(700);
                stayed.set(t.input() == before && !t.seated().mayAutoPass());
                // Y girar una tierra no es "ya he jugado".
                t.click("Mountain", ZoneType.Battlefield);
                Thread.sleep(1200);
                manaKept.set(t.input() instanceof InputPassPriority
                        && t.game.getPhaseHandler().getPhase() == s.phase() && !t.game.getStack().isEmpty()
                        && t.me.getManaPool().totalMana() == 1);
                return false;
            }
            return false;
        });
        check(has(seen, s -> s.priority() && s.mine() && s.phase() == PhaseType.END_OF_TURN)
                        && has(seen, s -> s.priority() && !s.mine() && s.phase() == PhaseType.UPKEEP),
                "mantenido te para en cada prioridad, con o sin parada en el rail");
        check(freed.get(), "y con el hechizo del rival en la pila");
        check(stayed.get(), "soltarlo ya parado no te quita la prioridad");
        check(manaKept.get(), "girar una tierra tampoco: sigue siendo tuya, con el mana");
        int at = -1;
        for (int i = 0; i < seen.size(); i++) {
            if (!seen.get(i).mine() && seen.get(i).stack()) {
                at = i;
            }
        }
        final List<Stop> after = at < 0 ? List.of() : seen.subList(at + 1, seen.size());
        final Stop next = after.stream().filter(Stop::priority).findFirst().orElse(null);
        check(next != null && next.mine() && next.phase() == PhaseType.MAIN1,
                "y despues vuelve a pasar solo hasta tu fase principal (" + next + ")");

        // 5. Pulsarlo tarde, cuando el hechizo del rival YA esta en la pila.
        final AtomicBoolean late = new AtomicBoolean();
        seen = play("pulsado con el hechizo ya en la pila", true, 6, (t, s) -> {
            if (t.stops.size() == 1) {
                final Thread finger = new Thread(() -> {
                    try {
                        while (t.game.getPhaseHandler().isPlayerTurn(t.me) || t.game.getStack().isEmpty()) {
                            Thread.sleep(2);
                        }
                        Thread.sleep(150);
                        HoldPriority.hold(true);
                    } catch (final InterruptedException e) {
                        Thread.currentThread().interrupt();
                    }
                }, "dedo");
                finger.setDaemon(true);
                finger.start();
            } else if (s.priority() && !s.mine()) {
                late.compareAndSet(false, s.stack());
                HoldPriority.hold(false);
            }
            return false;
        });
        check(late.get(), "con el hechizo ya lanzado, todavia llegas a pararte con el en la pila");

        // 6. Lanzar algo pasa la prioridad, y vuelves a tu fase principal.
        final AtomicInteger bears = new AtomicInteger();
        seen = play("lanzar algo", true, 4, (t, s) -> {
            if (t.stops.size() == 1) {
                t.click("Goblin Piker", ZoneType.Hand);
                return true;
            }
            bears.set(Math.max(bears.get(), (int) t.me.getCardsIn(ZoneType.Battlefield).stream()
                    .filter(c -> c.getName().equals("Goblin Piker")).count()));
            return false;
        });
        check(bears.get() == 1 && seen.stream().filter(s -> s.turn() == 3 && s.priority()).count() == 2
                        && !has(seen, s -> s.priority() && s.stack()),
                "lo que lanzas se resuelve solo y sigues en tu fase principal");

        // 7. "Fin de turno" pasa, y el boton lo corta.
        seen = play("fin de turno", true, 5, (t, s) -> {
            if (t.stops.size() == 1) {
                GuiBase.getInterface().invokeInEdtLater(() -> t.ui.armPassTurn(t.gc, t.me.getView(), true));
                return true;
            }
            return false;
        });
        check(!has(seen, s -> s.turn() == 3 && !s.phase().equals(PhaseType.MAIN1)),
                "\"Fin de turno\" sigue saltandoselo todo");
        final AtomicBoolean cleared = new AtomicBoolean();
        seen = play("fin de turno con el boton", true, 4, (t, s) -> {
            if (t.stops.size() == 1) {
                HoldPriority.hold(true);
                GuiBase.getInterface().invokeInEdtLater(() -> t.ui.armPassTurn(t.gc, t.me.getView(), true));
                return true;
            }
            if (t.stops.size() == 2) {
                cleared.set(!t.seated().getYieldController().isYieldActive());
            }
            return false;
        });
        check(cleared.get() && has(seen, s -> s.turn() == 3 && s.priority() && s.phase() != PhaseType.MAIN1),
                "y con el boton mantenido se corta");
        HoldPriority.hold(false);

        // 8. "Control total" (el pase automatico apagado) manda en el PC, y en
        //    Android esa preferencia no cuenta.
        NeoSettings.setBool(NeoSettings.AUTO_PASS, false);
        seen = play("sin pase automatico", true, 4, (t, s) -> false);
        check(has(seen, s -> s.priority() && s.phase() == PhaseType.MAIN2), "sin el pase automatico, la pasas tu");
        HoldPriority.ignoresAutoPass = true;
        seen = play("como en Android", true, 6, (t, s) -> false);
        check(has(seen, Stop::priority)
                        && !has(seen, s -> s.priority() && !(s.mine() && s.phase() == PhaseType.MAIN1)),
                "en Android el ajuste vale igual con el pase de Forge apagado");
        HoldPriority.ignoresAutoPass = false;
        NeoSettings.setBool(NeoSettings.AUTO_PASS, true);

        // 9. En un puzle no se aplica.
        HoldPriority.inPuzzles = false;
        seen = play("en un puzle", true, 4, (t, s) -> false);
        check(has(seen, s -> s.priority() && s.phase() == PhaseType.MAIN2), "en los puzles no cambia nada");
        HoldPriority.inPuzzles = true;
        check(offers && offeredOnce, "el boton del movil sale solo con el modo y sin nada que contestar");
    }

    private static boolean has(final List<Stop> stops, final Predicate<Stop> what) {
        return stops.stream().anyMatch(what);
    }

    /** Juega la mesa hasta el turno {@code until} y devuelve los avisos. */
    private static List<Stop> play(final String title, final boolean on, final int until, final Script script) {
        System.out.println("  Mesa: " + title);
        NeoSettings.setBool(NeoSettings.HOLD_PRIORITY, on);
        HoldPriority.hold(false);
        final Table t = new Table();
        final AtomicBoolean alive = new AtomicBoolean(true);
        final TutorialLesson lesson = new TutorialLesson("holdpriority", Arrays.asList(
                "turn=3", "activeplayer=human", "activephase=UPKEEP",
                "humanlife=20", "ailife=20",
                "humanbattlefield=" + (MOUNTAIN + ";").repeat(4) + "Grizzly Bears|Set:M10",
                "humanhand=Shock|Set:M21;Goblin Piker|Set:M13",
                "humanlibrary=" + (MOUNTAIN + ";").repeat(6) + MOUNTAIN,
                "humangraveyard=", "humanexile=", "humancommand=",
                "aibattlefield=" + "Forest|Set:M21;".repeat(4) + "Vizzerdrix|Set:7ED",
                "aihand=Elvish Mystic|Set:M14;Elvish Mystic|Set:M14",
                "ailibrary=" + "Forest|Set:M21;".repeat(6) + "Forest|Set:M21",
                "aigraveyard=", "aiexile=", "aicommand="), List.of());
        final Thread driver = new Thread(() -> {
            Input answered = null;
            while (alive.get()) {
                try {
                    Thread.sleep(10);
                    final NeoMatchUI ui = t.ui;
                    if (ui == null || ui.getGameView() == null || ui.getGameView().getGame() == null
                            || !(ui.getGameController() instanceof PlayerControllerHuman gc)) {
                        continue;
                    }
                    t.gc = gc;
                    t.game = ui.getGameView().getGame();
                    t.me = gc.getPlayer();
                    final PhaseHandler ph = t.game.getPhaseHandler();
                    final Input in = t.input();
                    // Solo si la pregunta es la misma antes y despues de mirarlo.
                    final boolean offer = HoldPriority.waiting(gc);
                    if (offer && in != null && asked(in) && t.input() == in) {
                        t.offeredAsking = true;
                    }
                    t.offered |= offer;
                    if (in == null || in == answered || !asked(in) || t.game.isGameOver()) {
                        continue;
                    }
                    if (ph.getTurn() >= until && t.stops.size() > 0) {
                        alive.set(false);
                        HoldPriority.hold(false);
                        GuiBase.getInterface().invokeInEdtLater(gc::concede);
                        // Conceder no contesta lo que hay delante.
                        GuiBase.getInterface().invokeInEdtLater(gc::selectButtonOk);
                        return;
                    }
                    // Que el aviso acabe de montarse: el motor lo ensenya desde otro hilo.
                    Thread.sleep(80);
                    if (t.input() != in) {
                        continue;
                    }
                    answered = in;
                    final Stop s = new Stop(ph.getTurn(), ph.isPlayerTurn(t.me), ph.getPhase(),
                            !t.game.getStack().isEmpty(), in instanceof InputAttack ? "atacantes"
                                    : in instanceof InputBlock ? "bloqueadores" : "prioridad");
                    t.stops.add(s);
                    if (!script.at(t, s)) {
                        answered = t.input();
                        GuiBase.getInterface().invokeInEdtLater(gc::selectButtonOk);
                    }
                } catch (final InterruptedException e) {
                    return;
                } catch (final RuntimeException e) {
                    System.out.println("  (la prueba: " + e + ")");
                }
            }
        }, "holdprioritycheck");
        driver.setDaemon(true);
        driver.start();
        NeoGame.playTutorial(lesson, new TutorialState(lesson.getState()),
                NeoMatchUI.Mode.AUTO_PLAY, 45, null, true, ui -> {
                    t.ui = ui;
                    // El piloto solo paga y elige: los avisos son de la prueba. Y sin
                    // nada que contestar tampoco pulsa: con "Fin de turno" puesto lo
                    // unico encendido es Cancelar, y lo quitaba (una vez de cada tres).
                    ui.setAutoPlayHold(() -> {
                        if (!(ui.getGameController() instanceof PlayerControllerHuman gc)) {
                            return false;
                        }
                        final Input in = gc.getInputQueue().getInput();
                        return in == null || in instanceof InputLockUI || asked(in);
                    });
                });
        alive.set(false);
        final List<Stop> out = new ArrayList<>(t.stops);
        if (on && HoldPriority.inPuzzles) {
            offers &= !t.offeredAsking;
            offeredOnce |= t.offered;
        } else {
            offers &= !t.offered;
        }
        out.forEach(s -> System.out.println("    " + s));
        return out;
    }

    private static boolean asked(final Input in) {
        return in instanceof InputPassPriority || in instanceof InputAttack || in instanceof InputBlock;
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
