package forge.neo.stats;

/** Games and how they went, with how much the win rate can be trusted. */
public final class Tally {

    /** Below this many games a win rate says next to nothing: it is dimmed and never ranked. */
    public static final int ENOUGH = 10;

    private int games;
    private int won;
    private int draws;

    public void add(final GameLog g) {
        add(g.won(), g.draw());
    }

    public void add(final boolean win, final boolean draw) {
        games++;
        if (win) {
            won++;
        } else if (draw) {
            draws++;
        }
    }

    public int games() {
        return games;
    }

    public int won() {
        return won;
    }

    public int draws() {
        return draws;
    }

    public int lost() {
        return games - won - draws;
    }

    /** 0..1; a draw is not a win. */
    public double rate() {
        return games == 0 ? 0 : won / (double) games;
    }

    public int percent() {
        return (int) Math.round(rate() * 100);
    }

    /**
     * The range the true win rate plausibly lies in, as {low, high} from 0 to 1: wide after a few games, narrow after
     * many. This is the 95% Wilson interval, which also works with few games: 5 wins out of 5 give 57% to 100%, where
     * the textbook formula would claim a certain 100%.
     *
     * @see <a href="https://en.wikipedia.org/wiki/Binomial_proportion_confidence_interval#Wilson_score_interval">Wilson
     *      score interval (Wikipedia)</a>
     */
    public double[] interval() {
        if (games == 0) {
            return new double[] {0, 1};
        }
        final double z = 1.96;
        final double n = games;
        final double p = rate();
        final double d = 1 + z * z / n;
        final double mid = (p + z * z / (2 * n)) / d;
        final double half = z * Math.sqrt(p * (1 - p) / n + z * z / (4 * n * n)) / d;
        return new double[] {Math.max(0, mid - half), Math.min(1, mid + half)};
    }

    /** Half the width of {@link #interval}, in points: the "±6". */
    public int margin() {
        final double[] i = interval();
        return (int) Math.round((i[1] - i[0]) * 50);
    }

    public boolean enough() {
        return games >= ENOUGH;
    }
}
