package forge.neo.match;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import forge.game.Game;
import forge.game.card.Card;
import forge.game.player.Player;
import forge.game.spellability.SpellAbility;
import forge.game.spellability.SpellAbilityView;
import forge.game.zone.ZoneType;
import forge.gamemodes.match.input.InputPassPriority;
import forge.gamemodes.match.input.InputPayMana;
import forge.gui.GuiBase;
import forge.neo.tutorial.TutorialLesson;
import forge.neo.tutorial.TutorialState;
import forge.player.PlayerControllerHuman;

/**
 * <b>Reproduccion</b> de un informe de Discord (23-12-2026, Android 1.0.71, Aventura):
 * <i>"Undo let me pick up my Springheart and land but wouldn't display the dialogue choice to
 * choose between Bestow and casting normally"</i>. No es de la bateria.
 *
 * <p>Juega una tierra y lanza <i>Springheart Nantuko</i> como criatura, deshace y mira que ofrece
 * el motor ({@code Card.getAllPossibleAbilities}, lo mismo que llena el menu) antes y despues.
 * Dos maneras: deshacer con el hechizo en el stack y con la criatura ya en la mesa.
 *
 * <p>{@code run.cmd bestowundocheck}
 */
public final class BestowUndoCheck {

    private BestowUndoCheck() {
    }

    private static final String FOREST = "Forest|Set:M21";
    private static final String NAME = "Springheart Nantuko";

    public static void run() {
        final List<String> state = Arrays.asList(
                "turn=3", "activeplayer=human", "activephase=MAIN1",
                "humanlife=20", "ailife=20",
                "humanbattlefield=" + (FOREST + ";").repeat(8)
                        // Vedalken Orrery y mas osos en la mano: siempre queda algo que hacer, y la
                        // partida se para a preguntar en vez de seguir sola.
                        + "Vedalken Orrery|Set:CNS;Grizzly Bears|Set:10E",
                "humanhand=" + NAME + "|Set:MH3;Grizzly Bears|Set:10E;Grizzly Bears|Set:10E;" + FOREST,
                "humanlibrary=" + (FOREST + ";").repeat(9) + FOREST,
                "humangraveyard=", "humanexile=", "humancommand=",
                "aibattlefield=", "aihand=",
                "ailibrary=" + (FOREST + ";").repeat(9) + FOREST,
                "aigraveyard=", "aiexile=", "aicommand=");
        final TutorialLesson lesson = new TutorialLesson("bestowundo", state, List.of());
        final NeoMatchUI[] gui = new NeoMatchUI[1];
        final AtomicBoolean finished = new AtomicBoolean();
        final List<String> bad = new ArrayList<>();

        final Thread driver = new Thread(() -> {
            try {
                PlayerControllerHuman ctrl = null;
                for (int i = 0; i < 600 && ctrl == null; i++) {
                    Thread.sleep(50L);
                    final NeoMatchUI ui = gui[0];
                    if (ui != null && ui.getGameView() != null && ui.getGameView().getGame() != null
                            && ui.getGameController() instanceof PlayerControllerHuman c
                            && c.getInputQueue().getInput() instanceof InputPassPriority) {
                        ctrl = c;
                    }
                }
                if (ctrl == null) {
                    bad.add("no se llego a la fase principal");
                    return;
                }
                Thread.sleep(800L);
                final Player me = ctrl.getPlayer();
                final Game game = me.getGame();
                for (final boolean resolve : new boolean[] {false, true}) {
                    final String way = resolve ? "con la criatura en la mesa" : "con el hechizo en el stack";
                    System.out.println("\n  == deshacer " + way);
                    final int before = offered(ctrl, "antes");
                    if (before < 2) {
                        bad.add(way + ": ya de entrada no salian las dos opciones");
                    }
                    click(ctrl, find(me, "Forest"));
                    prompt(ctrl);
                    click(ctrl, find(me, NAME));
                    for (int i = 0; i < 80 && !(ctrl.getInputQueue().getInput() instanceof InputPayMana); i++) {
                        Thread.sleep(25L);
                    }
                    if (ctrl.getInputQueue().getInput() instanceof InputPayMana) {
                        edt(ctrl::selectButtonOk);
                    }
                    Thread.sleep(600L);
                    prompt(ctrl);
                    System.out.println("     lanzada: stack " + game.getStack().size() + ", bestow="
                            + (game.getStack().isEmpty() ? "?" : game.getStack().peekAbility().isBestow()));
                    if (resolve) {
                        edt(ctrl::selectButtonOk);
                        Thread.sleep(900L);
                        prompt(ctrl);
                        System.out.println("     en mesa: " + me.getCardsIn(ZoneType.Battlefield));
                    }
                    for (int i = 0; i < 12 && ctrl.canUndoLastAction(); i++) {
                        edt(ctrl::undoLastAction);
                        Thread.sleep(500L);
                        prompt(ctrl);
                        offered(ctrl, "deshecho " + (i + 1));
                    }
                    final int after = offered(ctrl, "despues");
                    if (after != before) {
                        bad.add(way + ": antes " + before + " opciones, despues " + after);
                    }
                }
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
        }, "bestowundocheck");
        driver.setDaemon(true);

        NeoGame.playTutorial(lesson, new TutorialState(lesson.getState()), NeoMatchUI.Mode.AUTO_PLAY, 300, null,
                false, ui -> {
                    gui[0] = ui;
                    ui.setAutoPlayHold(() -> !finished.get());
                    driver.start();
                });
        System.out.println();
        bad.forEach(n -> System.out.println("  - " + n));
        System.out.println(bad.isEmpty() ? "  todo cuadra" : "  REPRODUCIDO: " + bad.size());
    }

    /** Lo que ofreceria el menu ahora mismo, en el hilo que lo calcula al clicar. */
    private static int offered(final PlayerControllerHuman ctrl, final String when) throws InterruptedException {
        final Player me = ctrl.getPlayer();
        final Card c = find(me, NAME);
        if (c == null) {
            System.out.println("     " + when + ": no esta en la mano");
            return -1;
        }
        final int[] n = {-1};
        final CountDownLatch latch = new CountDownLatch(1);
        edt(() -> {
            try {
                final List<SpellAbility> all = c.getAllPossibleAbilities(me, true);
                // Lo que llega de verdad al menu: una vista por habilidad, y agrupadas.
                all.forEach(sa -> sa.getView().updateCanPlay(sa));
                final List<SpellAbilityView> views = new ArrayList<>(SpellAbilityView.getMap(all).keySet());
                n[0] = AbilityGroups.of(views).size();
                final StringBuilder sb = new StringBuilder();
                all.forEach(sa -> sb.append(sa.isBestow() ? " [bestow]" : " [normal]"));
                System.out.println("     " + when + ": " + n[0] + sb + " | sin filtrar "
                        + c.getAllPossibleAbilities(me, false).size() + ", bestowed=" + c.isBestowed()
                        + ", tipo=" + c.getType() + ", mano " + me.getCardsIn(ZoneType.Hand).size());
            } finally {
                latch.countDown();
            }
        });
        latch.await(5, TimeUnit.SECONDS);
        return n[0];
    }

    private static Card find(final Player me, final String name) {
        for (final Card c : me.getCardsIn(ZoneType.Hand)) {
            if (c.getName().equals(name)) {
                return c;
            }
        }
        return null;
    }

    private static void click(final PlayerControllerHuman ctrl, final Card c) {
        if (c != null) {
            edt(() -> ctrl.selectCard(c.getView(), null, null));
        }
    }

    private static void prompt(final PlayerControllerHuman ctrl) throws InterruptedException {
        Thread.sleep(300L);
        for (int i = 0; i < 200 && !(ctrl.getInputQueue().getInput() instanceof InputPassPriority); i++) {
            Thread.sleep(25L);
        }
    }

    private static void edt(final Runnable r) {
        GuiBase.getInterface().invokeInEdtLater(r);
    }
}
