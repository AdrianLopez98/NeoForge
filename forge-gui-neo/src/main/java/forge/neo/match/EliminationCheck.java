package forge.neo.match;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.TimeUnit;

import forge.deck.Deck;
import forge.game.Game;
import forge.game.GameLogEntry;
import forge.game.GameLogEntryType;
import forge.game.GameRules;
import forge.game.GameType;
import forge.game.player.Player;
import forge.game.player.RegisteredPlayer;
import forge.gamemodes.match.HostedMatch;
import forge.neo.NeoText;
import forge.neo.tutorial.TutorialState;

/**
 * <b>Cuando y con que cae cada jugador</b> ({@code run.cmd elimcheck}). Ver
 * {@link Eliminations}.
 *
 * <p>Partidas cortas a dos, tu (en automatico, sin cartas) contra la IA, cada
 * una preparada para que caigas de UNA manera, y se mira lo que queda: la
 * frase del cuadro del final ({@link EndReason}) con el turno y la carta, y
 * la MISMA linea, una sola vez, en el registro de Forge.
 */
public final class EliminationCheck {

    private static int passed;
    private static int failed;

    private EliminationCheck() {
    }

    public static void run() {
        // Dos criaturas: la tanda entera de combate, la que mas pego "y 1 mas".
        scenario("combate con dos atacantes", List.of("humanlife=4",
                "aibattlefield=Grizzly Bears|Set:M21;Hill Giant|Set:M14"),
                ai -> NeoText.get("over.cause.combat", 5,
                        NeoText.get("over.cause.more", src("Hill Giant", ai), 1)));
        // Quemar: la carta que resuelve, aunque el dano no sea de combate.
        scenario("Lightning Bolt", List.of("humanlife=3", "aiputonstack=Lightning Bolt->human"),
                ai -> NeoText.get("over.cause.damage", 3, src("Lightning Bolt", ai)));
        // Drenar: perder vida no es dano y el evento no trae carta.
        scenario("perder vida (Bump in the Night)", List.of("humanlife=3",
                "aiputonstack=Bump in the Night->human"),
                ai -> NeoText.get("over.cause.lifeLoss", 3, src("Bump in the Night", ai)));
        // Infectar.
        scenario("infectar", List.of("humancounters=POISON=9",
                "aibattlefield=Glistener Elf|Set:NPH"),
                ai -> NeoText.get("over.cause.infect", 1, src("Glistener Elf", ai)));
        // Veneno sin dano.
        scenario("veneno sin dano (Prologue to Phyresis)", List.of("humancounters=POISON=9",
                "aiputonstack=Prologue to Phyresis"),
                ai -> NeoText.get("over.cause.poison", src("Prologue to Phyresis", ai)));
        // Boca abajo: no se nombra (un morfo del rival no se ha revelado).
        scenario("atacante boca abajo", List.of("humanlife=2",
                "aibattlefield=Hystrodon|Set:ONS|FaceDown"),
                ai -> NeoText.get("over.cause.combat", 2, NeoText.get("over.cause.source",
                        NeoText.get("over.cause.faceDown"), ai)));
        midGame();

        System.out.printf(Locale.ROOT, "%n  %d bien, %d mal%n", passed, failed);
        if (failed > 0) {
            throw new IllegalStateException(failed + " comprobacion(es) de eliminaciones han fallado");
        }
    }

    /** "Hill Giant (rival)". */
    private static String src(final String card, final String ai) {
        return NeoText.get("over.cause.source", EndReason.cardName(card), ai);
    }

    private static void scenario(final String name, final List<String> extra,
            final java.util.function.Function<String, String> causeFor) {
        System.out.println("- " + name);
        final List<String> state = new ArrayList<>(List.of(
                "turn=3", "activeplayer=ai", "activephase=MAIN1",
                "humanlife=20", "ailife=20",
                "humanbattlefield=", "humanhand=", "humanlibrary=Plains;Plains;Plains;Plains",
                "humangraveyard=", "humanexile=",
                "aibattlefield=", "aihand=", "ailibrary=Forest;Forest;Forest;Forest",
                "aigraveyard=", "aiexile="));
        for (final String e : extra) {
            final String key = e.substring(0, e.indexOf('=') + 1);
            state.removeIf(s -> s.startsWith(key));
            state.add(e);
        }
        final TutorialState position = new TutorialState(state);
        final Game[] game = new Game[1];
        final NeoMatchUI gui = new NeoMatchUI(NeoMatchUI.Mode.AUTO_PLAY, false);
        final HostedMatch match = new HostedMatch();
        match.setStartGameHook(SafeAi.hook(match, () -> {
            game[0] = match.getGame();
            position.applyToGame(game[0]);
        }));
        final List<RegisteredPlayer> players = new ArrayList<>();
        final RegisteredPlayer human = new RegisteredPlayer(new Deck()).setPlayer(forge.neo.look.NeoPlayers.human());
        human.setStartingHand(0);
        players.add(human);
        final RegisteredPlayer ai = new RegisteredPlayer(new Deck())
                .setPlayer(forge.neo.look.NeoPlayers.ai(0, null));
        ai.setStartingHand(0);
        players.add(ai);
        final GameRules rules = new GameRules(GameType.Constructed);
        rules.setGamesPerMatch(1);
        try {
            match.startMatch(rules, null, players, human, gui);
            final long until = System.nanoTime() + TimeUnit.SECONDS.toNanos(60);
            while (System.nanoTime() < until && (game[0] == null || !game[0].isGameOver())) {
                Thread.sleep(200);
            }
            Thread.sleep(300);
        } catch (final InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        final Game g = game[0];
        check("la partida acaba", g != null && g.isGameOver());
        if (g == null) {
            gui.shutdown();
            return;
        }
        Player me = null;
        for (final Player p : g.getRegisteredPlayers()) {
            if (!p.getController().isAI()) {
                me = p;
            }
        }
        String aiName = "?";
        for (final Player p : g.getRegisteredPlayers()) {
            if (p.getController().isAI()) {
                aiName = p.getName();
            }
        }
        final String cause = causeFor.apply(aiName);
        final List<String> lines = EndReason.lines(g);
        lines.forEach(l -> System.out.println("    cuadro:   " + l));
        final String mine = lines.isEmpty() ? "" : lines.get(0);
        check("pierdes tu", me != null && me.getOutcome() != null && me.getOutcome().lossState != null);
        check("con el turno delante", mine.startsWith(NeoText.get("over.reason.turn", g.getPhaseHandler().getTurn(), "").trim()));
        check("y lo que te remato: " + cause, mine.endsWith(cause));
        int inLog = 0;
        for (final GameLogEntry e : g.getGameLog().getLogEntries(null)) {
            if (e.type() == GameLogEntryType.INFORMATION && e.message().equals(mine)) {
                inLog++;
            }
        }
        check("la misma linea, una vez, en el registro (" + inLog + ")", inLog == 1);
        gui.shutdown();
    }

    /**
     * Lo que de verdad pedian: una mesa a cuatro que SIGUE cuando alguien cae.
     * Un Flame Rift en la pila (4 a cada jugador) tumba al de 3 vidas y los
     * otros tres siguen: su linea tiene que estar en el registro con la
     * partida viva. Luego te rindes (tu asiento va ANTES que el suyo): el
     * cuadro tiene que ponerle a el primero, que cayo antes.
     *
     * <p>Uno solo: una carta que la posicion pone en la pila no tiene "hechizo
     * lanzado" ({@code getCastSA}), y el motor revienta en {@code
     * onPlayerLost} si alguien cae con ella aun en la pila. En una partida de
     * verdad no pasa.
     */
    private static void midGame() {
        System.out.println("- mesa a cuatro que sigue (Flame Rift)");
        final TutorialState position = new TutorialState(List.of(
                "turn=2", "activeplayer=p1", "activephase=MAIN1",
                "p0life=20", "p1life=20", "p2life=3", "p3life=20",
                "p0battlefield=", "p0hand=", "p0library=Plains;Plains;Plains;Plains",
                "p1battlefield=", "p1hand=", "p1library=Forest;Forest;Forest;Forest",
                "p2battlefield=", "p2hand=", "p2library=Forest;Forest;Forest;Forest",
                "p3battlefield=", "p3hand=", "p3library=Forest;Forest;Forest;Forest",
                "p1putonstack=Flame Rift"));
        final Game[] game = new Game[1];
        final NeoMatchUI gui = new NeoMatchUI(NeoMatchUI.Mode.AUTO_PLAY, false);
        final HostedMatch match = new HostedMatch();
        match.setStartGameHook(SafeAi.hook(match, () -> {
            game[0] = match.getGame();
            position.applyToGame(game[0]);
        }));
        final List<RegisteredPlayer> players = new ArrayList<>();
        final RegisteredPlayer human = new RegisteredPlayer(new Deck()).setPlayer(forge.neo.look.NeoPlayers.human());
        human.setStartingHand(0);
        players.add(human);
        for (int i = 0; i < 3; i++) {
            final RegisteredPlayer ai = new RegisteredPlayer(new Deck()).setPlayer(forge.neo.look.NeoPlayers.ai(i, null));
            ai.setStartingHand(0);
            players.add(ai);
        }
        final GameRules rules = new GameRules(GameType.Constructed);
        rules.setGamesPerMatch(1);
        boolean oneOut = false;
        boolean aliveThen = false;
        int logged = 0;
        try {
            match.startMatch(rules, null, players, human, gui);
            final long until = System.nanoTime() + TimeUnit.SECONDS.toNanos(60);
            while (System.nanoTime() < until && !oneOut) {
                Thread.sleep(100);
                final Game g = game[0];
                final Eliminations seen = Eliminations.of(g);
                if (g == null || seen == null) {
                    continue;
                }
                int out = 0;
                for (final Player p : g.getRegisteredPlayers()) {
                    out += seen.of(p) == null ? 0 : 1;
                }
                if (out >= 1) {
                    oneOut = true;
                    aliveThen = !g.isGameOver();
                    for (final GameLogEntry e : g.getGameLog().getLogEntries(null)) {
                        if (e.type() == GameLogEntryType.INFORMATION
                                && e.message().equals(EndReason.line(g.getRegisteredPlayers().get(2),
                                        seen.of(g.getRegisteredPlayers().get(2))))) {
                            System.out.println("    registro: " + e.message());
                            logged++;
                        }
                    }
                }
            }
        } catch (final InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        final Game g = game[0];
        if (g != null) {
            final StringBuilder sb = new StringBuilder("    estado: turno " + g.getPhaseHandler().getTurn() + " " + g.getPhaseHandler().getPhase()
                    + ", pila " + g.getStack().size() + ", acabada " + g.isGameOver() + " |");
            for (final Player p : g.getRegisteredPlayers()) {
                sb.append(' ').append(p.getName()).append('=').append(p.getLife())
                        .append(p.getOutcome() == null ? "" : "(fuera)");
            }
            System.out.println(sb);
        }
        check("cae uno", oneOut);
        check("y la partida sigue", aliveThen);
        check("su linea ya esta en el registro (" + logged + ")", logged == 1);
        if (g != null) {
            // Cerrarla: te rindes (como GameConcession, sin su "solo al mejor de 3").
            g.getAction().invoke(() -> {
                for (final Player p : g.getRegisteredPlayers()) {
                    if (!p.getController().isAI() && p.getOutcome() == null) {
                        p.concede();
                    }
                }
                g.getAction().checkGameOverCondition();
                if (!g.isGameOver()) {
                    g.setGameOver(forge.game.GameEndReason.AllHumansLost);
                }
            });
            final long until = System.nanoTime() + TimeUnit.SECONDS.toNanos(20);
            try {
                while (System.nanoTime() < until && !g.isGameOver()) {
                    Thread.sleep(100);
                }
            } catch (final InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            check("al rendirte, se cierra", g.isGameOver());
            final Player me = g.getRegisteredPlayers().get(0);
            final Player first = g.getRegisteredPlayers().get(2);
            final List<String> lines = EndReason.lines(g);
            lines.forEach(l -> System.out.println("    cuadro:   " + l));
            final String rift = src("Flame Rift", g.getRegisteredPlayers().get(1).getName());
            check("primero el que cayo antes, con el Flame Rift; luego tu rendicion",
                    lines.size() >= 2 && lines.get(0).contains(first.getName())
                            && lines.get(0).endsWith(NeoText.get("over.cause.damage", 4, rift))
                            && lines.get(1).contains(me.getName()));
        }
        gui.shutdown();
    }

    private static void check(final String what, final boolean ok) {
        System.out.println("  [" + (ok ? "OK " : "MAL") + "] " + what);
        if (ok) {
            passed++;
        } else {
            failed++;
        }
    }
}
