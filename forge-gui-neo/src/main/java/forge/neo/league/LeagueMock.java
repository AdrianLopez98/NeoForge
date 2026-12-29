package forge.neo.league;

import java.util.Random;

import forge.card.CardEdition;
import forge.neo.ascent.AscentPool;
import forge.neo.league.LeagueSeason.Fixture;

/** Una liga ya empezada, para las capturas. Siempre con {@code -Dneo.dataDir}: se guarda de verdad. */
public final class LeagueMock {

    private LeagueMock() {
    }

    /** Con {@code -Dneo.league.mine=true}, hasta que te toque jugar: en la promocion no siempre estas. */
    public static League create(final String what) {
        League l = one(what);
        for (int i = 0; i < 30 && Boolean.getBoolean("neo.league.mine") && l.step() != League.Step.MATCH; i++) {
            l.delete();
            l = one(what);
        }
        return l;
    }

    private static League one(final String what) {
        final boolean commander = Boolean.getBoolean("neo.league.commander");
        final AscentPool pool = AscentPool.parse(System.getProperty("neo.league.sets", ""));
        final League l = League.create(pool, Boolean.getBoolean("neo.league.bo3"),
                commander ? League.commanders(pool).get(0) : null);
        if (!"open".equals(what) && !"packs".equals(what)) {
            for (final CardEdition e : l.boosterSets().subList(0, 1)) {
                l.open(e, l.packs());
            }
            l.autoDeck();
        }
        final Random rnd = new Random(7);
        final int seasons = Integer.getInteger("neo.league.seasons", 1);
        final int days = "end".equals(what) ? LeagueSeason.ROUNDS : what.startsWith("newset") ? 99 : Integer.getInteger("neo.league.day", 4);
        for (int s = 0; s < seasons; s++) {
            while (l.step() != League.Step.SEASON_OVER && (s < seasons - 1 || l.day() < days)) {
                play(l, rnd.nextInt(100) < Integer.getInteger("neo.league.wins", 70));
                l.closeDay();
            }
            if (s < seasons - 1) {
                l.nextSeason();
            }
        }
        if ("dayover".equals(what)) {
            play(l, true);
            for (final Fixture f : l.season().day(l.division(), l.day())) {
                if (!f.played()) {
                    l.simulate(f);
                    break;
                }
            }
        }
        return l;
    }

    private static void play(final League l, final boolean won) {
        final int need = l.bestOfThree(l.myMatch()) ? 2 : 1;
        l.finish((won ? new LeagueMatch(need, 0) : LeagueMatch.lost(0, need == 2)).table(15, won ? 14 : 0,
                new forge.neo.match.GameStats.Totals(18, 9, 3, 4, 0)), l.deck());
    }
}
