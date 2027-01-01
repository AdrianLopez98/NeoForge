package forge.neo.lute;

/** Advance only when this round no longer needs the human. Each decision
 * reads durable tournament state, so byes, elimination and resume work
 * without an extra serialized cursor or speculative pairings. */
public final class LuteAutoProgress {
    private LuteAutoProgress() {}
    public static LuteTournament.Match next(LuteTournament event) {
        if(event==null || event.finished()) return null;
        var pending=event.pending();
        if(pending.stream().anyMatch(m->m.first()==0||m.second()==0)) return null;
        return pending.stream().findFirst().orElse(null);
    }
}
