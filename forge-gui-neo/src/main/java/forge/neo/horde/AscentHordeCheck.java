package forge.neo.horde;

import java.util.Locale;
import java.util.Random;

import forge.item.PaperCard;
import forge.neo.ascent.AscentCheckGuard;
import forge.neo.ascent.AscentDecks;
import forge.neo.ascent.AscentEvent;
import forge.neo.ascent.AscentHorde;
import forge.neo.ascent.AscentNode;
import forge.neo.ascent.AscentRelic;
import forge.neo.ascent.AscentRelics;
import forge.neo.ascent.AscentRewards;
import forge.neo.ascent.AscentRun;
import forge.neo.match.NeoFormat;

/**
 * El evento de la Horda en Ascenso ({@link AscentHorde}): {@code run.cmd ascenthordecheck}.
 *
 * <p>{@code -Dneo.ascent.hordeMeasure=N} no comprueba nada: juega N partidas de
 * IA por modo y acto con mazos de run crecidos como crecen jugando, y dice
 * cuantas gana. Con eso se eligieron las cartas y los turnos.
 */
public final class AscentHordeCheck {

    private AscentHordeCheck() {
    }

    public static void run() {
        AscentRelics.install();
        final AscentCheckGuard borrowed = new AscentCheckGuard();
        try {
            final int n = Integer.getInteger("neo.ascent.hordeMeasure", 0);
            if (n > 0) {
                measure(n);
                return;
            }
            for (final AscentRun.Mode mode : AscentRun.Mode.values()) {
                rules(mode);
            }
            tooWeak();
            untouchableUntilItArrives();
            fromAct2();
            oncePerRun();
            System.out.println("  " + passed + " bien, " + failed + " mal");
        } finally {
            borrowed.restore();
        }
    }

    private static int passed;
    private static int failed;

    private static void check(final boolean ok, final String what) {
        System.out.println((ok ? "  [ok]   " : "  [MAL]  ") + what);
        if (ok) {
            passed++;
        } else {
            failed++;
        }
    }

    /** Aceptar, jugar, ganar y perder, con la run delante. */
    private static void rules(final AscentRun.Mode mode) {
        final AscentRun run = AscentRun.begin(mode, 0, mode == AscentRun.Mode.COMMANDER ? 40 : 20, null);
        try {
            final AscentNode node = run.available().get(0);
            final HordeBattle a = AscentHorde.battle(run, node);
            final HordeBattle b = AscentHorde.battle(run, node);
            check(a.getHorde().getId().equals(b.getHorde().getId())
                            && names(a).equals(names(b)),
                    mode + ": el mismo nodo da la misma horda y las mismas cartas (" + a.getHorde() + ", "
                            + a.getDeck().getMain().countAll() + ")");

            final AscentEvent.Choice accept = AscentEvent.byId("horde").getChoices().get(0);
            final int life = run.getLife();
            final int credits = run.getCredits();
            final AscentEvent.Outcome started = accept.apply(run, new Random(1));
            check(started.getExtra() == AscentEvent.Extra.FIGHT_HORDE && run.getLife() == life - AscentHorde.STAKE,
                    mode + ": aceptar cobra la apuesta antes de jugar");

            AscentHorde.settle(run, node, false);
            check(run.getLife() == life - AscentHorde.STAKE && run.getCredits() == credits && run.relics().isEmpty(),
                    mode + ": perder cuesta la apuesta y nada mas, y la run sigue");
            AscentHorde.refund(run);

            accept.apply(run, new Random(1));
            final AscentEvent.Outcome prize = AscentHorde.settle(run, node, true);
            check(run.getLife() == life && run.getCredits() == credits + AscentHorde.CREDITS && run.relics().size() == 1
                            && run.relics().get(0).getRarity() != AscentRelic.Rarity.COMMON, // una rara sube a legendaria el 15%
                    mode + ": ganar devuelve la apuesta y da " + prize);

            // Por el camino del escritorio, con la reliquia que se acaba de llevar.
            // Quien gana no se comprueba: solo que acaba y que la run no se entera.
            final int before = run.getLife();
            final boolean won = AscentHorde.fight(run, node, forge.neo.match.NeoMatchUI.Mode.AUTO_PLAY, 150, null);
            check(run.getLife() == before && AscentRun.current() != null,
                    mode + ": la partida se juega entera (" + (won ? "ganada" : "perdida")
                            + ") y no toca las vidas de la run");

            // Y una que se gana seguro: que la victoria llegue como victoria.
            final HordeBattle easy = HordeBattle.raid(a.getHorde(), 1, 0, 200, AscentHorde.format(run), "facil",
                    new Random(3), java.util.Collections.<PaperCard>emptyList());
            check(AscentHorde.fight(run, easy, forge.neo.match.NeoMatchUI.Mode.AUTO_PLAY, 150, null)
                    && run.getLife() == before, mode + ": ganar la partida cuenta como ganada");
        } finally {
            run.discard();
        }
    }

    /** Antes de que llegue, el danyo no le quita cartas; despues si. Y en el modo Horda, siempre. */
    private static void untouchableUntilItArrives() {
        final AscentRun run = AscentRun.begin(AscentRun.Mode.STANDARD, 0, 20, null);
        try {
            final HordeBattle raid = AscentHorde.battle(run, run.available().get(0));
            final int[] r = hits(raid, run);
            check(r[0] == 0 && r[1] == 3, "3 de danyo antes de que llegue le quitan " + r[0] + " cartas y despues, " + r[1]);
            final HordeBattle normal = new HordeBattle(raid.getHorde(), HordeBattle.Level.HARD, HordeBattle.Size.SHORT,
                    HordeBattle.Life.FORTY, NeoFormat.ESTANDAR, "normal", new Random(5));
            final int[] n = hits(normal, run);
            check(n[0] == 3 && n[1] == 3, "y en el modo Horda, " + n[0] + " y " + n[1] + ", como siempre");
        } finally {
            run.discard();
        }
    }

    /** Cuantas cartas pierde con 3 de danyo en tu primer turno, y en el primero tuyo con ella ya aqui. */
    private static int[] hits(final HordeBattle battle, final AscentRun run) {
        final int[] milled = {-1, -1};
        final int[] library = new int[1];
        new HordeSim(battle, AscentDecks.load(run), NeoFormat.ESTANDAR).atMain(s -> {
            if (s.game.getPhaseHandler().isPlayerTurn(s.horde)) {
                return;
            }
            final int i = milled[0] < 0 ? 0 : s.hordeTurns > 0 && milled[1] < 0 ? 1 : -1;
            if (i < 0) {
                return;
            }
            library[0] = s.library();
            s.horde.loseLife(3, false, false, null);
            s.game.getAction().checkStateEffects(true);
            s.game.getTriggerHandler().runWaitingTriggers();
            milled[i] = library[0] - s.library();
            if (i == 1) {
                s.game.setGameOver(forge.game.GameEndReason.Draw);
            }
        }).play(60);
        return milled;
    }

    /** Sin vidas para la apuesta no se puede aceptar, y marcharse si. */
    private static void tooWeak() {
        final AscentRun run = AscentRun.begin(AscentRun.Mode.STANDARD, 0, 20, null);
        try {
            run.recordLife(AscentHorde.STAKE);
            final java.util.List<AscentEvent.Choice> all = AscentEvent.byId("horde").getChoices();
            check(!all.get(0).isAvailable(run) && all.get(1).isAvailable(run),
                    "con " + AscentHorde.STAKE + " vidas no se puede plantar cara, pero si marcharse");
        } finally {
            run.discard();
        }
    }

    /** En el primer acto no sale nunca; en los otros, si. */
    private static void fromAct2() {
        for (final AscentRun.Mode mode : AscentRun.Mode.values()) {
            final int[] times = new int[3];
            for (int seed = 0; seed < 6; seed++) {
                for (int act = 1; act <= 2; act++) {
                    final AscentRun run = grown(mode, act, seed);
                    try {
                        for (int row = 0; row < 12; row++) {
                            for (final AscentNode n : run.map().row(row)) {
                                times[act] += "horde".equals(AscentEvent.of(run, n).getId()) ? 1 : 0;
                            }
                        }
                    } finally {
                        run.discard();
                    }
                }
            }
            check(times[1] == 0 && times[2] > 0,
                    mode + ": en el acto 1 sale " + times[1] + " veces y en el 2, " + times[2]);
        }
    }

    /** Vista una vez no sale mas en la run, y los otros nodos dan el mismo evento que antes. */
    private static void oncePerRun() {
        for (final int option : new int[]{0, 1}) {
            final AscentRun run = withHorde();
            try {
                final java.util.List<String> before = events(run);
                AscentEvent.byId("horde").getChoices().get(option).apply(run, new Random(1));
                final java.util.List<String> after = events(AscentRun.current());
                boolean same = before.contains("horde") && !after.contains("horde");
                for (int i = 0; i < before.size(); i++) {
                    same &= "horde".equals(before.get(i)) || before.get(i).equals(after.get(i));
                }
                check(same, (option == 0 ? "plantandole cara" : "marchandote")
                        + ", la Horda no vuelve a salir y los demas eventos son los mismos");
            } finally {
                run.discard();
            }
            final AscentRun other = withHorde();
            try {
                check(events(other).contains("horde"), "en la run siguiente vuelve a poder salir");
            } finally {
                other.discard();
            }
        }
    }

    /** Una run en el acto 2 con la Horda en algun nodo: la semilla es otra cada vez, y no siempre toca. */
    private static AscentRun withHorde() {
        for (int i = 0;; i++) {
            final AscentRun run = grown(AscentRun.Mode.STANDARD, 2, i);
            if (i == 60 || events(run).contains("horde")) {
                return run;
            }
            run.discard();
        }
    }

    /** El evento de cada nodo del acto, sea o no de evento. */
    private static java.util.List<String> events(final AscentRun run) {
        final java.util.List<String> out = new java.util.ArrayList<>();
        for (int row = 0; row < 12; row++) {
            for (final AscentNode n : run.map().row(row)) {
                out.add(AscentEvent.of(run, n).getId());
            }
        }
        return out;
    }

    private static java.util.List<String> names(final HordeBattle b) {
        final java.util.List<String> out = new java.util.ArrayList<>();
        for (final PaperCard c : b.getDeck().getMain().toFlatList()) {
            out.add(c.getName());
        }
        java.util.Collections.sort(out);
        return out;
    }

    private static void measure(final int n) {
        final String only = System.getProperty("neo.ascent.hordeOnly", "");
        for (final AscentRun.Mode mode : AscentRun.Mode.values()) {
            for (int act = 1; act <= AscentRun.ACTS; act++) {
                if (!only.isEmpty() && !only.equals(mode + "" + act)) {
                    continue;
                }
                int won = 0;
                int done = 0;
                int turns = 0;
                int life = 0;
                int asleep = 0;
                int moved = 0;
                final long start = System.currentTimeMillis();
                for (int i = 0; i < n; i++) {
                    final AscentRun run = grown(mode, act, i);
                    try {
                        final NeoFormat f = mode == AscentRun.Mode.COMMANDER ? NeoFormat.COMMANDER : NeoFormat.ESTANDAR;
                        final HordeSim s = new HordeSim(AscentHorde.battle(run, run.available().get(0)),
                                AscentDecks.load(run), f).play(120);
                        if (s.finished) {
                            if (!s.survivorWon()) {
                                System.out.println("  [medida] pierde con " + s.battle.getHorde() + " en el turno " + s.turn());
                            }
                            done++;
                            turns += s.turn();
                            if (s.hordeTurns == 0) {
                                asleep++;
                                System.out.println("  [medida] no se movio: turno " + s.turn() + ", biblioteca " + s.library()
                                        + ", vidas " + s.survivor.getLife() + ", " + s.survivor.getOutcome() + ", "
                                        + s.horde.getOutcome() + ", " + s.survivor.getCardsIn(forge.game.zone.ZoneType.Battlefield));
                            }
                            moved += s.hordeTurns;
                            won += s.survivorWon() ? 1 : 0;
                            life += s.survivorWon() ? s.survivor.getLife() : 0;
                        } else {
                            System.out.println("  [medida] sin acabar: " + s.battle.getHorde() + ": " + s.stuck);
                        }
                    } finally {
                        run.discard();
                    }
                }
                System.out.printf(Locale.ROOT, "  [medida] %-9s acto %d: gana %2d de %2d, %4.1f turnos, %4.1f vidas al ganar, %d sin que la Horda se mueva, %.1f turnos suyos, %d s%n",
                        mode, act, won, done, done == 0 ? 0 : turns / (double) done, won == 0 ? 0 : life / (double) won,
                        asleep, done == 0 ? 0 : moved / (double) done,
                        (System.currentTimeMillis() - start) / 1000);
            }
        }
    }

    /**
     * Una run a mitad de ese acto con lo que llevaria: por cada nodo resuelto,
     * una carta de premio, y una reliquia comun cada cuatro.
     */
    static AscentRun grown(final AscentRun.Mode mode, final int act, final int seed) {
        final AscentRun run = AscentRun.begin(mode, 0, mode == AscentRun.Mode.COMMANDER ? 40 : 20, null);
        final Random rnd = new Random(seed * 7919L + act);
        int nodes = 0;
        while (run.getAct() < act || run.map().boss() != null && run.available().get(0).getRow() < 5) {
            final AscentNode next = run.available().get(rnd.nextInt(run.available().size()));
            run.clear(next);
            for (int k = 0; k < run.cardBatch(); k++) {
                final java.util.List<PaperCard> cards = AscentRewards.offer(run, run.getAct(), rnd, AscentRewards.CHOICES);
                if (!cards.isEmpty()) {
                    AscentRewards.take(run, cards.get(0));
                }
            }
            if (++nodes % 4 == 0) {
                final AscentRelic relic = AscentRewards.relic(run, AscentRelic.Rarity.COMMON, rnd);
                if (relic != null) {
                    run.addRelic(relic);
                }
            }
            if (run.actCleared()) {
                run.advance();
            }
        }
        return run;
    }
}
