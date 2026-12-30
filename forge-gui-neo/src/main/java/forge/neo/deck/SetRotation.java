package forge.neo.deck;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

import forge.card.CardEdition;
import forge.item.PaperCard;
import forge.model.FModel;

/**
 * RETIRAR EXPANSIONES, lo comun a la Liga y a la Quest (Discord, 30-12-2026, RecycledDoom: poder sacar sets de la
 * rotacion para que el meta cambie y haya que montar mazos nuevos). Lo que sale deja de abrirse y de jugarse, salvo
 * lo que tambien este impreso en una de las que siguen; las cartas no se pierden nunca.
 *
 * <p>El juego propone cuales ({@link #suggest}: de las que mas cartas tienes, que son las que te obligan a abrir
 * sobres) y el jugador decide. Sin JavaFX: lo usa tambien Android.
 */
public final class SetRotation {

    private SetRotation() {
    }

    /** Una que se puede retirar, y cuantas cartas tuyas son de ella. */
    public record Option(CardEdition edition, int owned) {
    }

    /** Con menos cartas suyas que esto no se propone: retirarla no te cambia el mazo. */
    private static final int WORTH = 15;
    /** Y como mucho estas de golpe. */
    private static final int MOST = 3;

    /** Las de {@code sets}, la que mas cartas tuyas tiene primero. */
    public static List<Option> options(final Collection<CardEdition> sets,
                                       final Iterable<Map.Entry<PaperCard, Integer>> cards) {
        final Map<String, Integer> owned = new HashMap<>();
        for (final Map.Entry<PaperCard, Integer> e : cards) {
            if (e.getKey() != null && !DeckEditor.isFreeBasic(e.getKey())) {
                owned.merge(e.getKey().getEdition(), e.getValue(), Integer::sum);
            }
        }
        final List<Option> out = new ArrayList<>();
        for (final CardEdition e : new LinkedHashSet<>(sets)) {
            out.add(new Option(e, owned.getOrDefault(e.getCode(), 0)));
        }
        out.sort(Comparator.comparingInt((Option o) -> -o.owned()).thenComparing(o -> o.edition().getName()));
        return out;
    }

    /**
     * Las que se proponen: una de cada tres, de las que mas tienes, sin pasar de tres. Cada una solo si lo que
     * queda sigue valiendo para jugar ({@code ok}, con los codigos retirados).
     */
    public static Set<String> suggest(final List<Option> options, final Predicate<Set<String>> ok) {
        final Set<String> out = new LinkedHashSet<>();
        final int most = Math.min(MOST, Math.max(1, options.size() / 3));
        for (final Option o : options) {
            if (out.size() >= most || o.owned() < WORTH) {
                break;
            }
            final Set<String> with = new HashSet<>(out);
            with.add(o.edition().getCode());
            if (with.size() < options.size() && ok.test(with)) {
                out.add(o.edition().getCode());
            }
        }
        return out;
    }

    /** La frase de "hay algunas marcadas", para ir en medio del texto; vacia si no hay ninguna. */
    public static String markedNote(final Set<String> marked) {
        final String s = marked.isEmpty() ? "" : forge.neo.NeoText.get("rotation.marked");
        // El japones y el chino no dejan hueco entre frases.
        return s.isEmpty() || s.endsWith("。") ? s : s + " ";
    }

    /**
     * Si esa carta ya no se puede jugar: alguna impresion es de una retirada y ninguna de las que siguen. Las que no
     * tienen que ver con nada retirado (una de un sobre raro, una creada por ti) no se tocan.
     */
    public static boolean isOut(final PaperCard card, final Collection<String> active, final Collection<String> retired) {
        if (card == null || retired.isEmpty() || card.getRules() == null || card.getRules().getType().isBasicLand()) {
            return false;
        }
        boolean out = retired.contains(card.getEdition());
        if (active.contains(card.getEdition())) {
            return false;
        }
        for (final PaperCard p : FModel.getMagicDb().getCommonCards().getAllCards(card.getName())) {
            if (active.contains(p.getEdition())) {
                return false;
            }
            out |= retired.contains(p.getEdition());
        }
        return out;
    }

    /** Cuantas cartas de ese mazo se quedarian fuera. */
    public static int lost(final forge.deck.Deck deck, final Collection<String> active, final Collection<String> retired) {
        int n = 0;
        if (deck != null) {
            for (final Map.Entry<PaperCard, Integer> e : deck.getAllCardsInASinglePool()) {
                n += isOut(e.getKey(), active, retired) ? e.getValue() : 0;
            }
        }
        return n;
    }
}
