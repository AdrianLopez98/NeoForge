package forge.neo.ascent;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicReference;

import forge.deck.Deck;
import forge.game.GameType;
import forge.game.player.PlayerView;
import forge.game.player.RegisteredPlayer;
import forge.neo.match.NeoFormat;
import forge.neo.match.NeoGame;
import forge.neo.match.NeoMatchUI;
import forge.player.GamePlayerUtil;

/**
 * <b>Medir las mesas de cuatro</b> (27-10-2026): la misma casilla del mapa
 * jugada a 1 contra 1 y como mesa de cuatro, con <b>una IA llevando tu
 * mazo</b>, varias veces cada una. Dice cuantas se ganan, con cuanta vida se
 * sale y cuanto duran.
 *
 * <p>No es un comprobador (no esta en la bateria ni se pone en rojo): es una
 * medida, y tarda — cada partida a cuatro son tres IA pensando. Sirve para
 * afinar {@link AscentBattle#MELEE_LIFE} y {@link AscentBattle#FINAL_TABLE_LIFE}
 * con numeros en vez de a ojo. La IA no juega como una persona, asi que lo que
 * vale es la <b>comparacion</b> entre las dos formas de la misma casilla, no
 * el porcentaje suelto.
 *
 * <p>{@code run.cmd ascenttable [--games=N] [--final]}: con {@code --final},
 * la mesa del final (tres jefes) contra el jefe 1 contra 1 del acto 3, con el
 * mazo de salida — o sea el peor caso.
 */
public final class AscentTableProbe {

    private AscentTableProbe() {
    }

    /** Como se llama el asiento de tu mazo: es como se reconoce al ganador. */
    private static final String YOU = "Ascent Probe";

    /**
     * <b>Que al caer en una mesa se acaba la partida</b> ({@link AscentTableEnd}):
     * la primera mesa de una run, contigo sentado de verdad pero sin jugar
     * (el piloto automatico solo pasa), por el mismo camino que el
     * juego ({@code AscentBattle.fight}, con {@code Ending.ASCENT}). Bien si
     * pierdes y la partida termina con dos rivales o mas aun en pie: sin la regla,
     * Forge la seguiria hasta que quedara uno.
     */
    public static boolean fall() {
        AscentRelics.install();
        final AscentCheckGuard prestado = new AscentCheckGuard();
        AscentRun run = null;
        try {
            run = AscentRun.begin(AscentRun.Mode.COMMANDER, 0, 40, null, null, AscentSeedDeck.NO_COLOURS,
                    AscentPool.ALL, true);
            final AscentNode node = firstMelee(run);
            if (node == null) {
                System.out.println("  [MAL] la run no trae ninguna mesa");
                return false;
            }
            final AtomicReference<NeoMatchUI> ui = new AtomicReference<>();
            NeoGame.setOnUiForTest(ui::set);
            AscentTableEnd.lastStanding = -1;
            // Tu asiento con 1 vida: si no, las IA no van a por ti (no amenazas a
            // nadie: el piloto solo pasa), se matan entre ellas y caes el ultimo,
            // que es cuando la partida se acabaria igual.
            final AscentBattle.Plan plan = AscentBattle.plan(run, node);
            final NeoGame.Seating normal = AscentBattle.seating(plan);
            final NeoGame.Seating fragile = new NeoGame.Seating() {
                @Override
                public java.util.EnumSet<forge.game.GameType> variants() {
                    return normal.variants();
                }

                @Override
                public forge.game.player.RegisteredPlayer human(final Deck deck, final int seats) {
                    final forge.game.player.RegisteredPlayer seat = normal.human(deck, seats);
                    seat.setStartingLife(1);
                    return seat;
                }

                @Override
                public forge.game.player.RegisteredPlayer opponent(final int i, final Deck deck, final int seats) {
                    return normal.opponent(i, deck, seats);
                }

                @Override
                public forge.LobbyPlayer player(final int i, final String aiProfile) {
                    return normal.player(i, aiProfile);
                }
            };
            final List<Deck> decks = new ArrayList<>();
            for (final AscentBattle.Rival r : plan.rivals) {
                decks.add(r.deck);
            }
            final NeoGame.Result result;
            try {
                result = NeoGame.play(AscentDecks.load(run), plan.rivals.size(), NeoMatchUI.Mode.AUTO_PLAY, 1800,
                        false, null, plan.aiProfile, true, NeoFormat.COMMANDER, decks, 1, fragile,
                        NeoMatchUI.Ending.ASCENT);
            } finally {
                NeoGame.setOnUiForTest(null);
            }
            final boolean won = forge.neo.look.NeoPlayers.human().getName().equals(result.winner);
            // Cuantos quedaban AL CERRAR: despues el motor da por perdidos a todos.
            final int standing = AscentTableEnd.lastStanding;
            boolean youLost = false;
            final NeoMatchUI gui = ui.get();
            if (gui != null && gui.getGameView() != null) {
                for (final PlayerView p : gui.getGameView().getPlayers()) {
                    youLost |= p.getHasLost() && p.getName().equals(forge.neo.look.NeoPlayers.human().getName());
                }
            }
            // Y tu puesto, el de la vitrina del Coliseo y del campeonato: uno mas
            // que los que quedaban en pie.
            final int place = AscentTableEnd.lastFallPlace();
            final boolean ok = !won && youLost && standing >= 2 && place == standing + 1;
            System.out.println("  [" + (ok ? "ok" : "MAL") + "]   al caer en la mesa: ganada=" + won
                    + ", has caido=" + youLost + ", rivales en pie al cerrar=" + standing + ", tu puesto=" + place);
            return ok;
        } finally {
            if (run != null) {
                run.discard();
            }
            prestado.restore();
        }
    }

    /**
     * <b>Que un mazo con copias se juega</b> (la casilla de copias, Discord,
     * 17-11-2026). Commander es de una copia y el motor lo sabe, pero solo lo
     * mira quien construye el mazo (el lobby de Forge, nuestro constructor):
     * {@code NeoGame.play} no. Esto lo demuestra en vez de suponerlo: el primer
     * combate de una run con la casilla, con dos copias de un hechizo del mazo
     * (en lugar de una basica), jugado entero por la IA.
     */
    public static boolean copies() {
        AscentRelics.install();
        final AscentCheckGuard prestado = new AscentCheckGuard();
        AscentRun run = null;
        try {
            run = AscentRun.begin(AscentRun.Mode.COMMANDER, 0, 40, null, null, AscentSeedDeck.NO_COLOURS,
                    AscentPool.ALL, false, true);
            if (!run.allowsCopies()) {
                System.out.println("  [MAL] la run no se ha quedado con la casilla de copias");
                return false;
            }
            final Deck deck = AscentDecks.load(run);
            forge.item.PaperCard twice = null;
            forge.item.PaperCard basic = null;
            for (final java.util.Map.Entry<forge.item.PaperCard, Integer> e : deck.getMain()) {
                final forge.card.CardType t = e.getKey().getRules().getType();
                if (twice == null && !t.isLand()
                        && forge.deck.DeckFormat.Commander.getMaxCardCopies(e.getKey()) == 1) {
                    twice = e.getKey();
                }
                if (basic == null && t.isBasicLand()) {
                    basic = e.getKey();
                }
            }
            if (twice == null || basic == null) {
                System.out.println("  [MAL] el mazo no trae un hechizo de una copia y una basica");
                return false;
            }
            deck.getMain().remove(basic, 1);
            deck.getMain().add(twice, 1);
            AscentDecks.save(deck);
            final String problem = forge.deck.DeckFormat.Commander.getDeckConformanceProblem(deck);
            System.out.println("  Dos " + twice.getName() + " en el mazo. Para el formato: "
                    + (problem == null ? "legal" : problem));
            AscentNode node = null;
            for (final AscentNode n : run.available()) {
                if (n.getKind() == AscentNode.Kind.COMBAT) {
                    node = n;
                    break;
                }
            }
            if (node == null) {
                node = run.available().get(0);
            }
            final AscentBattle.Plan plan = AscentBattle.plan(run, node);
            final Stats st = measure("con copias", plan, AscentDecks.load(run), 1);
            final boolean ok = st.played == 1 && st.turnsSum > 0;
            System.out.println("  [" + (ok ? "ok" : "MAL") + "]   la partida con dos copias se ha jugado: "
                    + st);
            return ok;
        } finally {
            if (run != null) {
                run.discard();
            }
            prestado.restore();
        }
    }

    /**
     * <b>Que una run empezada con un preconstruido se juega, y cuanto se
     * estira el rival</b> (Ana, 28-11-2026, {@link AscentPrecons}): el primer
     * combate de una run con el precon dado (o el primero de la lista), con
     * sus cien cartas, jugado entero por la IA. Antes imprime la vida del
     * rival de ese nodo con el precon y con el mazo de salida de siempre: los
     * rivales se ajustan a la fuerza de tu mazo ({@link AscentBattle#playerEdge}).
     */
    public static boolean precon(final String name) {
        AscentRelics.install();
        final AscentCheckGuard prestado = new AscentCheckGuard();
        AscentRun run = null;
        AscentRun plain = null;
        try {
            final List<Deck> all = AscentPrecons.all();
            Deck chosen = name == null || name.isEmpty() ? null : AscentPrecons.byName(name);
            if (chosen == null && !all.isEmpty()) {
                chosen = all.get(0);
            }
            if (chosen == null) {
                System.out.println("  [MAL] no hay preconstruidos");
                return false;
            }
            final AscentSeed.Recipe recipe = AscentSeed.fresh(AscentRun.Mode.COMMANDER, 0,
                    AscentSeedDeck.NO_COLOURS, null, null, AscentPool.ALL, false).withPrecon(chosen.getName());
            run = AscentRun.beginPrecon(recipe);
            final Deck deck = AscentDecks.load(run);
            AscentNode node = null;
            for (final AscentNode n : run.available()) {
                if (n.getKind() == AscentNode.Kind.COMBAT) {
                    node = n;
                    break;
                }
            }
            if (node == null) {
                node = run.available().get(0);
            }
            final AscentBattle.Plan plan = AscentBattle.plan(run, node);
            final double edge = AscentBattle.playerEdge(run);
            final int life = plan.rivals.get(0).life;
            run.discard();
            run = null;
            // La misma semilla con el mazo de salida de siempre (sin precon), para comparar.
            plain = AscentRun.begin(new AscentSeed.Recipe(AscentRun.Mode.COMMANDER, 0, AscentSeedDeck.NO_COLOURS,
                    null, AscentPool.ALL, recipe.seed, recipe.version));
            AscentNode plainNode = plain.available().get(0);
            for (final AscentNode n : plain.available()) {
                if (n.getKind() == node.getKind()) {
                    plainNode = n;
                    break;
                }
            }
            final AscentBattle.Plan plainPlan = AscentBattle.plan(plain, plainNode);
            System.out.println("  " + chosen.getName() + ": " + deck.getMain().countAll() + " cartas + "
                    + deck.getCommanders().size() + " comandante(s). Ventaja " + String.format("%.2f", edge)
                    + " -> rival del primer combate con " + life + " vidas; con el mazo de siempre, "
                    + String.format("%.2f", AscentBattle.playerEdge(plain)) + " -> "
                    + plainPlan.rivals.get(0).life + " vidas");
            plain.discard();
            plain = null;
            run = AscentRun.beginPrecon(recipe);
            AscentNode again = run.available().get(0);
            for (final AscentNode n : run.available()) {
                if (n.getKind() == node.getKind()) {
                    again = n;
                    break;
                }
            }
            final Stats st = measure("con precon", AscentBattle.plan(run, again), AscentDecks.load(run), 1);
            final boolean ok = st.played == 1 && st.turnsSum > 0;
            System.out.println("  [" + (ok ? "ok" : "MAL") + "]   la partida con el precon se ha jugado: " + st);
            return ok;
        } finally {
            if (run != null) {
                run.discard();
            }
            if (plain != null) {
                plain.discard();
            }
            prestado.restore();
        }
    }

    public static void run(final int games, final boolean finalTable) {
        AscentRelics.install();
        final AscentCheckGuard prestado = new AscentCheckGuard();
        AscentRun run = null;
        try {
            run = AscentRun.begin(AscentRun.Mode.COMMANDER, 0, 40, null, null, AscentSeedDeck.NO_COLOURS,
                    AscentPool.ALL, true);
            if (finalTable) {
                final java.util.Random rnd = new java.util.Random(1L);
                while (run.getAct() < AscentRun.ACTS) {
                    walkToBoss(run, rnd);
                    run.advance();
                }
            }
            final AscentNode node = finalTable ? run.map().boss() : firstMelee(run);
            if (node == null) {
                System.out.println("  [MAL] la run no trae ninguna mesa");
                return;
            }
            final Deck deck = AscentDecks.load(run);
            final AscentBattle.Plan table = AscentBattle.plan(run, node);
            // La MISMA casilla sin mesas: en el mapa 1 contra 1 es un combate (o
            // el jefe de siempre). El nodo del mapa con mesas lleva el tipo MELEE
            // y daria otra vez la mesa.
            run.setMeleeForTest(false);
            final AscentNode same = run.map().node(node.getRow(), node.getCol());
            final AscentBattle.Plan duel = AscentBattle.plan(run, same);
            run.setMeleeForTest(true);
            System.out.println("  Tu mazo: " + deck.getName() + " | nodo " + node.key()
                    + " acto " + run.getAct());
            System.out.println("  1 contra 1: " + duel);
            System.out.println("  A cuatro:   " + table);
            final Stats one = measure("1 contra 1", duel, deck, games);
            final Stats four = measure("a cuatro", table, deck, games);
            System.out.println();
            System.out.println("  RESUMEN (" + games + " partidas de cada)");
            System.out.println("    " + one);
            System.out.println("    " + four);
        } finally {
            if (run != null) {
                run.discard();
            }
            prestado.restore();
        }
    }

    private static final class Stats {
        final String name;
        int won;
        int played;
        int lifeSum;
        int turnsSum;
        long millis;

        Stats(final String name) {
            this.name = name;
        }

        @Override
        public String toString() {
            return String.format(Locale.ROOT, "%-10s ganadas %d de %d | vida media al ganar %s | %.1f turnos"
                            + " | %.1f min por partida", name, won, played,
                    won == 0 ? "-" : String.valueOf(lifeSum / won),
                    played == 0 ? 0.0 : (double) turnsSum / played,
                    played == 0 ? 0.0 : millis / 60000.0 / played);
        }
    }

    private static Stats measure(final String name, final AscentBattle.Plan plan, final Deck deck,
                                 final int games) {
        final Stats st = new Stats(name);
        final List<Deck> decks = new ArrayList<>();
        decks.add(deck);
        for (final AscentBattle.Rival r : plan.rivals) {
            decks.add(r.deck);
        }
        for (int g = 0; g < games; g++) {
            final AtomicReference<NeoMatchUI> ui = new AtomicReference<>();
            NeoGame.setOnUiForTest(ui::set);
            final long t0 = System.currentTimeMillis();
            final NeoGame.Result result;
            try {
                result = NeoGame.play(deck, plan.rivals.size(), NeoMatchUI.Mode.OBSERVE, 1800, false,
                        null, plan.aiProfile, true, NeoFormat.COMMANDER, decks, 1, seating(plan),
                        NeoMatchUI.Ending.NORMAL);
            } finally {
                NeoGame.setOnUiForTest(null);
            }
            final long t = System.currentTimeMillis() - t0;
            st.played++;
            st.millis += t;
            st.turnsSum += result.turns;
            final boolean won = YOU.equals(result.winner);
            int life = -1;
            final NeoMatchUI gui = ui.get();
            if (gui != null && gui.getGameView() != null) {
                for (final PlayerView p : gui.getGameView().getPlayers()) {
                    if (YOU.equals(p.getName())) {
                        life = p.getLife();
                    }
                }
            }
            if (won) {
                st.won++;
                st.lifeSum += Math.max(0, life);
            }
            System.out.printf(Locale.ROOT, "  [%s %d/%d] %s | gana %s | tu vida %d | %d turnos | %.1f min%n",
                    name, g + 1, games, won ? "GANADA" : "perdida", result.winner, life, result.turns,
                    t / 60000.0);
        }
        return st;
    }

    /** Todos IA: tu mazo en el asiento 0, con tu vida y tus reliquias; los rivales detras. */
    private static NeoGame.Seating seating(final AscentBattle.Plan plan) {
        return new NeoGame.Seating() {
            @Override
            public EnumSet<GameType> variants() {
                return plan.variants;
            }

            @Override
            public RegisteredPlayer human(final Deck deck, final int seats) {
                return AscentBattle.humanSeat(plan, deck, seats);
            }

            @Override
            public RegisteredPlayer opponent(final int i, final Deck deck, final int seats) {
                return i == 0 ? AscentBattle.humanSeat(plan, deck, seats)
                        : AscentBattle.opponentSeat(plan, i - 1, seats);
            }

            @Override
            public forge.LobbyPlayer player(final int i, final String aiProfile) {
                return i == 0 ? GamePlayerUtil.createAiPlayer(YOU, 0, aiProfile)
                        : forge.neo.look.NeoPlayers.passingAi(aiProfile);
            }
        };
    }

    private static AscentNode firstMelee(final AscentRun run) {
        final AscentMap map = run.map();
        for (int r = 0; r < AscentMap.ROWS; r++) {
            for (final AscentNode n : map.row(r)) {
                if (n.getKind() == AscentNode.Kind.MELEE) {
                    return n;
                }
            }
        }
        return null;
    }

    private static void walkToBoss(final AscentRun run, final java.util.Random rnd) {
        int turns = 0;
        while (!run.actCleared() && ++turns < AscentMap.ROWS * AscentMap.COLS) {
            final List<AscentNode> options = run.available();
            if (options.isEmpty() || !run.clear(options.get(rnd.nextInt(options.size())))) {
                return;
            }
        }
    }
}
