package forge.neo.lute;

import forge.neo.NeoText;

import java.util.*;

/** Event-local profile pool and stable per-seat assignments. No global preference changes. */
public final class LuteAiProfiles {
    private LuteAiProfiles() {}
    public static final List<String> OPTIONS = List.of("Cautious", "Default", "Reckless", "Experimental", "Hard", "Hardest");
    public static final List<String> DEFAULT = List.of("Default");

    public static List<String> validate(List<String> selected) {
        Objects.requireNonNull(selected);
        if (selected.isEmpty() || !OPTIONS.containsAll(selected) || new HashSet<>(selected).size()!=selected.size())
            throw new IllegalArgumentException(NeoText.get("lute.selectAtLeastOneValidAiProfile"));
        return OPTIONS.stream().filter(selected::contains).toList();
    }

    public static List<String> assign(List<String> selected, int players, long seed) {
        var pool=validate(selected);
        if(players<2||players>32) throw new IllegalArgumentException(NeoText.get("lute.invalidPlayerCount"));
        Random random=new Random(seed ^ 0x4c55544541494cL);
        var result=new ArrayList<String>();
        for(int i=1;i<players;i++) result.add(pool.get(random.nextInt(pool.size())));
        return List.copyOf(result);
    }

    public static List<String> validateAssignments(List<String> selected,List<String> assigned,int players) {
        var pool=validate(selected);
        if(assigned.size()!=players-1||!pool.containsAll(assigned))
            throw new IllegalArgumentException(NeoText.get("lute.invalidSavedAiAssignments"));
        return List.copyOf(assigned);
    }
}
