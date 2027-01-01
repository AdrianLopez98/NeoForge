package forge.neo.lute;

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
        if (result().isPresent()) throw new IllegalStateException("Match has already ended");
        games.add(java.util.Objects.requireNonNull(outcome));
        if (outcome == Outcome.FIRST) first++;
        if (outcome == Outcome.SECOND) second++;
    }
    public Optional<Outcome> result() {
        boolean complete = switch (format) {
            case BO1 -> games.size() == 1;
            case BO2 -> games.size() == 2;
            // Con tres partidas jugadas se acaba aunque alguna fuera empate: si no,
            // dos mazos que siempre empatan no terminarian nunca.
            case BO3 -> first == 2 || second == 2 || games.size() == 3;
        };
        if (!complete) return Optional.empty();
        return Optional.of(first == second ? Outcome.DRAW : first > second ? Outcome.FIRST : Outcome.SECOND);
    }
}
