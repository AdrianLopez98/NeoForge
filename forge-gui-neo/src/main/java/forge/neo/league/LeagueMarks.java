package forge.neo.league;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import forge.card.CardRarity;
import forge.item.PaperCard;
import forge.neo.NeoText;

/**
 * Las cartas que has marcado para deshacer de golpe (Discord, 30-12-2026: de una en
 * una no se acababa nunca). La misma cuenta para el PC y Android; quien la usa le dice
 * cuantas copias sobran, y {@link #breakAll} lo vuelve a mirar: una carta que lleve un
 * mazo no se deshace ni aunque estuviera marcada.
 */
public final class LeagueMarks {

    private static final CardRarity[] ORDER = {CardRarity.MythicRare, CardRarity.Rare, CardRarity.Uncommon,
            CardRarity.Common};

    private final Map<PaperCard, Integer> marks = new LinkedHashMap<>();

    /** Otras iguales: Android las deshace en el hilo del motor mientras la pantalla lee las suyas. */
    public LeagueMarks copy() {
        final LeagueMarks out = new LeagueMarks();
        out.marks.putAll(marks);
        return out;
    }

    public boolean isEmpty() {
        return marks.isEmpty();
    }

    public void clear() {
        marks.clear();
    }

    /** Cuantas copias de esa carta estan marcadas. */
    public int of(final PaperCard c) {
        return marks.getOrDefault(c, 0);
    }

    /** Marca todas las copias que sobran, o la quita si ya estaba. */
    public void toggle(final PaperCard c, final int spare) {
        set(c, of(c) > 0 ? 0 : spare, spare);
    }

    public void set(final PaperCard c, final int howMany, final int spare) {
        final int n = Math.min(howMany, spare);
        if (n <= 0) {
            marks.remove(c);
        } else {
            marks.put(c, n);
        }
    }

    public int cards() {
        return marks.values().stream().mapToInt(Integer::intValue).sum();
    }

    public int dust() {
        return marks.entrySet().stream().mapToInt(e -> LeagueCraft.gain(e.getKey().getRarity()) * e.getValue()).sum();
    }

    /** "Miticas 1 · Raras 4": para que una buena no se vaya sin darse cuenta entre cien comunes. */
    public String detail() {
        final List<String> out = new ArrayList<>();
        for (final CardRarity r : ORDER) {
            int n = 0;
            for (final Map.Entry<PaperCard, Integer> e : marks.entrySet()) {
                if (kind(e.getKey().getRarity()) == r) {
                    n += e.getValue();
                }
            }
            if (n > 0) {
                out.add(NeoText.get("league.rarity." + r.name()) + " " + n);
            }
        }
        return String.join("  \u00b7  ", out);
    }

    /** Como las paga {@link LeagueCraft#cost}: las especiales, raras; el resto, comunes. */
    private static CardRarity kind(final CardRarity r) {
        switch (r) {
            case MythicRare:
            case Rare:
            case Uncommon:
                return r;
            case Special:
                return CardRarity.Rare;
            default:
                return CardRarity.Common;
        }
    }

    /** Deshace lo marcado y lo desmarca. Devuelve {cartas, polvo}. */
    public int[] breakAll(final League l) {
        int cards = 0;
        int dust = 0;
        for (final Map.Entry<PaperCard, Integer> e : marks.entrySet()) {
            final int n = Math.min(e.getValue(), LeagueCraft.spare(l, e.getKey()));
            final int gain = LeagueCraft.gain(e.getKey().getRarity()) * n;
            if (l.breakUp(e.getKey(), n, gain)) {
                cards += n;
                dust += gain;
            }
        }
        marks.clear();
        if (cards > 0) {
            l.save();
        }
        return new int[] {cards, dust};
    }
}
