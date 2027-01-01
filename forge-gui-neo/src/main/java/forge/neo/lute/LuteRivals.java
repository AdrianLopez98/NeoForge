package forge.neo.lute;

import java.util.*;

/** Short, recognizable commander-name references used only as AI aliases.
 * Not commander decks, card rewards, color identities, or a live popularity
 * ranking. Keep this list/order stable for deterministic migration of V1–6. */
public final class LuteRivals {
    private LuteRivals() {}
    public static final int MAX_LENGTH=14;
    private static final List<String> RIVALS=List.of(
            "Atraxa","Muldrotha","Krenko","Yuriko","Chatterfang","Isshin",
            "Edgar Markov","Korvold","Kaalia","Ur-Dragon","Najeela","Tivit",
            "Breya","Nekusar","Wilhelt","Miirym","Henzie","Meren",
            "Aesi","Tatyova","Lathril","Tergrid","Sheoldred","Teferi",
            "Jodah","Jhoira","Narset","Rocco","Animar","Mizzix",
            "Gishath","Zacama","Pantlaza","Eriette","Zhulodok","Sauron",
            "Anje","Yawgmoth","Winota","Niv-Mizzet","Prosper","Giada",
            "Feather","Raggadragga","Satoru","Magda","Azusa","Omnath");
    public static List<String> assign(int players,long seed) {
        if(players<2||players>32)throw new IllegalArgumentException("Invalid rival roster size");
        var order=new ArrayList<>(RIVALS);
        Collections.shuffle(order,new Random(seed^0x4c5554454e414d45L));
        var out=new ArrayList<String>();
        out.add("You"); out.addAll(order.subList(0,players-1));
        return validate(out,players);
    }
    public static List<String> validate(List<String> names,int players) {
        if(names.size()!=players||!"You".equals(names.get(0)))throw new IllegalArgumentException("Invalid rival roster");
        var seen=new HashSet<String>();
        for(var name:names) {
            if(name==null||name.length()>MAX_LENGTH||!name.matches("[A-Za-z][A-Za-z -]*")
                    || !name.equals(name.strip())||!seen.add(name.toLowerCase(Locale.ROOT)))
                throw new IllegalArgumentException("Invalid or duplicate rival alias");
        }
        return List.copyOf(names);
    }
}
