package forge.neo.lute;

import forge.neo.NeoText;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/** Pure game-to-match result reducer. Never treats an individual loss as a match loss. */
public final class LuteMatchSeries {
    public enum Format { BO1, BO2, BO3 }
    public enum Outcome { FIRST, SECOND, DRAW }
    private final Format format;
    private final List<Outcome> games = new ArrayList<>();
    private int first, second;

    public LuteMatchSeries(Format format) { this.format = java.util.Objects.requireNonNull(format); }
    public List<Outcome> games() { return List.copyOf(games); }
    public void game(Outcome outcome) {
        if (result().isPresent()) throw new IllegalStateException(NeoText.get("lute.matchHasAlreadyEnded"));
        games.add(java.util.Objects.requireNonNull(outcome));
        if (outcome == Outcome.FIRST) first++;
        if (outcome == Outcome.SECOND) second++;
    }
    public Optional<Outcome> result() {
        boolean complete = switch (format) {
            case BO1 -> games.size() == 1;
            case BO2 -> games.size() == 2;
            // Forge determines BO3 by first to two game wins; drawn games
            // can extend it, and never on their own trigger progression.
            case BO3 -> first == 2 || second == 2;
        };
        if (!complete) return Optional.empty();
        return Optional.of(first == second ? Outcome.DRAW : first > second ? Outcome.FIRST : Outcome.SECOND);
    }
}
