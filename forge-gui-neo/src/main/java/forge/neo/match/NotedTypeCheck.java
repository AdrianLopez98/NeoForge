package forge.neo.match;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;

import forge.game.Game;
import forge.game.ability.AbilityKey;
import forge.game.card.Card;
import forge.game.keyword.KeywordView;
import forge.game.phase.PhaseHandler;
import forge.game.phase.PhaseType;
import forge.game.player.Player;
import forge.game.zone.ZoneType;
import forge.gamemodes.match.input.InputPassPriority;
import forge.neo.card.CardKeywords;
import forge.neo.card.ChosenValues;
import forge.neo.tutorial.TutorialLesson;
import forge.neo.tutorial.TutorialState;
import forge.player.PlayerControllerHuman;

/**
 * {@code run.cmd notedtypecheck}: los tipos APUNTADOS ("note the most prevalent
 * creature type") se ensenyan, y la proteccion que dan es de verdad.
 *
 * <p>Discord, 29-12-2026, con Banescale Serpent: <i>"This buddy doesn't show
 * what it got protection from"</i>. Entra por el motor frente a una biblioteca
 * de Goblins y se mira la vista, los textos y la proteccion. Despues, frente a
 * una biblioteca SIN criaturas, que entre sin llevarse la partida por delante
 * ({@link NotedTypeGuard}).
 */
public final class NotedTypeCheck {

    private NotedTypeCheck() {
    }

    private static int passed;
    private static int failed;

    private static volatile String badge = "";
    private static volatile String title = "";
    private static volatile String text = "";
    private static volatile boolean safeFromGoblin;
    private static volatile boolean safeFromElf = true;
    private static volatile String noCreatures = "(no se llego)";

    public static void run() {
        passed = 0;
        failed = 0;
        final AtomicBoolean done = new AtomicBoolean();
        final NeoMatchUI[] gui = new NeoMatchUI[1];
        final AtomicBoolean alive = new AtomicBoolean(true);
        final Thread poller = new Thread(() -> {
            while (alive.get() && !done.get()) {
                try {
                    step(gui[0], done);
                    Thread.sleep(50L);
                } catch (final InterruptedException e) {
                    Thread.currentThread().interrupt();
                    return;
                } catch (final RuntimeException e) {
                    // La partida puede estar a medio montar: se vuelve a mirar.
                }
            }
        }, "notedtypecheck-poll");
        poller.setDaemon(true);

        final TutorialLesson lesson = position();
        NeoGame.playTutorial(lesson, new TutorialState(lesson.getState()), NeoMatchUI.Mode.AUTO_PLAY,
                60, null, false, ui -> {
                    gui[0] = ui;
                    ui.setAutoPlayHold(() -> !done.get());
                    poller.start();
                });
        alive.set(false);

        check("Goblin".equals(badge), "en la mesa pone Goblin", "en la mesa pone: " + badge);
        check(title.endsWith("from Goblin"), "la palabra clave: " + title, "la palabra clave dice: " + title);
        check(text.contains("by Goblin"), "y su explicacion tambien", "la explicacion dice: " + text);
        check(safeFromGoblin, "el motor la protege: un Goblin no la puede bloquear", "un Goblin SI la puede bloquear");
        check(!safeFromElf, "y un Bear si", "un Bear tampoco la puede bloquear");
        check(noCreatures.isEmpty(), "frente a una biblioteca sin criaturas entra igual y no apunta nada",
                "frente a una biblioteca sin criaturas: " + noCreatures);

        System.out.printf(Locale.ROOT, "%n  %d bien, %d mal%n", passed, failed);
        if (failed > 0) {
            throw new IllegalStateException(failed + " comprobacion(es) de los tipos apuntados han fallado");
        }
    }

    private static void step(final NeoMatchUI ui, final AtomicBoolean done) {
        if (ui == null || ui.getGameView() == null || ui.getGameView().getGame() == null
                || !(ui.getGameController() instanceof PlayerControllerHuman gc)) {
            return;
        }
        final Game game = ui.getGameView().getGame();
        Player me = null;
        Player rival = null;
        for (final Player p : game.getPlayers()) {
            if (p.getController().isAI()) {
                rival = p;
            } else {
                me = p;
            }
        }
        final PhaseHandler ph = game.getPhaseHandler();
        if (me == null || rival == null || !ph.isPlayerTurn(me) || ph.getPhase() != PhaseType.MAIN1
                || !(gc.getInputQueue().getInput() instanceof InputPassPriority)) {
            return;
        }
        // El motor esta parado esperando tu prioridad: nadie mas toca la partida.
        try {
            final Card first = enter(game, me);
            badge = String.valueOf(ChosenValues.badge(first.getView()));
            for (final KeywordView k : CardKeywords.of(first.getView())) {
                if (k.original().contains("NotedType")) {
                    title = CardKeywords.title(k, first.getView());
                    text = CardKeywords.text(k, first.getView());
                }
            }
            for (final Card c : rival.getCardsIn(ZoneType.Battlefield)) {
                if (c.getType().hasCreatureType("Goblin")) {
                    safeFromGoblin = forge.game.staticability.StaticAbilityCantAttackBlock.cantBlockBy(first, c);
                } else if (c.getType().hasCreatureType("Bear")) {
                    safeFromElf = forge.game.staticability.StaticAbilityCantAttackBlock.cantBlockBy(first, c);
                }
            }
            for (final Card c : List.copyOf(rival.getCardsIn(ZoneType.Library))) {
                if (c.isCreature()) {
                    game.getAction().exile(c, null, AbilityKey.newMap());
                }
            }
            try {
                noCreatures = String.valueOf(ChosenValues.noted(enter(game, me).getView()))
                        .replace("[]", "");
            } catch (final RuntimeException e) {
                noCreatures = "FALLA EL MOTOR: " + e.getMessage();
            }
        } finally {
            done.set(true);
        }
    }

    private static Card enter(final Game game, final Player me) {
        for (final Card c : List.copyOf(me.getCardsIn(ZoneType.Hand))) {
            if ("Banescale Serpent".equals(c.getName())) {
                final Card in = game.getAction().moveToPlay(c, null, AbilityKey.newMap());
                game.getAction().checkStaticAbilities();
                return in;
            }
        }
        throw new IllegalStateException("no hay Banescale Serpent en la mano");
    }

    private static TutorialLesson position() {
        final List<String> state = Arrays.asList(
                "turn=3",
                "activeplayer=human",
                "activephase=MAIN1",
                "humanlife=40",
                "ailife=40",
                "humanbattlefield=Swamp",
                "humanhand=Banescale Serpent;Banescale Serpent",
                "humanlibrary=Swamp;Swamp;Swamp",
                "humangraveyard=", "humanexile=",
                "aibattlefield=Mons's Goblin Raiders;Grizzly Bears", "aihand=",
                "ailibrary=Swamp;Swamp;Mons's Goblin Raiders;Mons's Goblin Raiders;Swamp",
                "aigraveyard=", "aiexile=", "aicommand=");
        return new TutorialLesson("notedtype", state, List.of());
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
