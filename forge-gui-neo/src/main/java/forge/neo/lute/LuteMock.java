package forge.neo.lute;

import java.util.ArrayList;
import java.util.List;

import forge.neo.ascent.AscentPool;

/** Torneos de mentira, a medias o acabados, para mirar las pantallas del PC y de Android. */
public final class LuteMock {

    private LuteMock() {
    }

    public static LuteEvent create(final String what) throws Exception {
        final LuteSetup s = new LuteSetup();
        s.style(LuteSetup.Style.valueOf(System.getProperty("neo.lute.style", "ante".equals(what) ? "ANTE" : "LOOT")));
        s.players(Integer.getInteger("neo.lute.players", 8));
        s.format(LuteSetup.Format.valueOf(System.getProperty("neo.lute.format", "SWISS")));
        if (!s.style().shared()) {
            s.progression(LuteSeries.Mode.CAREER);
        }
        s.pool(AscentPool.sets(List.of("DOM", "ELD", "KHM")));
        final LuteEvents home = LuteEvents.mine();
        final LuteEvent e = home.create(LuteText.style(s.style()) + " 1", s, 7);
        if (!"room".equals(what)) {
            e.autoDeck();
        }
        final int matches = switch (what) {
            case "ante" -> 1;
            case "round2", "won", "start" -> 1;
            case "over" -> 99;
            default -> 0;
        };
        for (int i = 0; i < matches && e.step() != LuteEvent.Step.OVER; i++) {
            win(e, !"ante".equals(what) && i % 3 != 2);
            if (e.step() == LuteEvent.Step.ANTE) {
                if ("ante".equals(what)) {
                    return e;
                }
                final LutePick.Ante p = new LutePick.Ante(e);
                while (!p.complete()) {
                    p.touch(p.cards().stream().filter(p::can).findFirst().get());
                }
                p.confirm();
            }
            e.closeRound();
        }
        return e;
    }

    private static void win(final LuteEvent e, final boolean won) {
        final LuteTournament.Match m = e.yours();
        if (m != null) {
            final int most = e.bestOfThree() ? 2 : 1;
            e.finish(new forge.neo.league.LeagueMatch(won ? most : most - 1, won ? most - 1 : most),
                    List.of(e.deck(), e.session().players().get(LuteEvent.rivalIn(m)).deck()));
        }
    }

    /** Lo que ha movido tu ultimo partido. */
    public static LuteEvent.News last(final LuteEvent e) {
        final List<LuteRewardCards.Award> out = new ArrayList<>();
        for (final LuteRewardCards.Award a : e.session().awards()) {
            if (a.involves(LuteEvent.YOU)) {
                out.add(a);
            }
        }
        return new LuteEvent.News(out);
    }
}
