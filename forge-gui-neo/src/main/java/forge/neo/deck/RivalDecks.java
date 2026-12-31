package forge.neo.deck;

import java.util.ArrayList;
import java.util.List;

import forge.deck.Deck;
import forge.game.GameType;
import forge.neo.NeoSettings;
import forge.neo.match.NeoFormat;

/**
 * <b>Un rival al azar no puede salir con un mazo a medio hacer.</b>
 *
 * <p>Discord, 07-10-2026: <i>"when playing while having a deck in commander
 * still in the process of being built ... the ai rolled the unfinished deck, and
 * therefore couldn't/could barely play, since most of the time I hadn't added
 * lands yet"</i>. El sorteo de rivales cogia de TODOS los mazos del formato,
 * los tuyos a medias incluidos. Ahora solo de los que el motor da por buenos
 * ({@code getDeckConformanceProblem == null}: tamanyo, comandante, identidad,
 * copias), que es la misma regla con la que ya se sorteaba TU mazo al azar
 * ({@code HomeScreen.drawRandom}).
 *
 * <p>Si no queda ninguno valido se sortea como antes, de todos: mejor un rival
 * flojo que una partida que no empieza. Un rival elegido A MANO no se toca.
 *
 * <p>Pura y compartida con Android por el jar.
 */
public final class RivalDecks {

    private RivalDecks() {
    }

    // ------------------------------------------------------------------
    //  Los que no quieres que le toquen a la IA (Discord, 24-12-2026)
    // ------------------------------------------------------------------

    private static String banKey(final NeoFormat format, final String deckName) {
        return "rivalBan." + (format == null ? "" : format.name()) + "." + deckName;
    }

    /**
     * Si ese mazo esta marcado para que <b>no salga al azar</b> en la IA. Por
     * formato y por NOMBRE, como la marca de bracket ({@link DeckBracket}):
     * Android trabaja con resumenes, no con el Deck. Dos mazos que se llamen
     * igual en el mismo formato (uno tuyo y uno de Forge) comparten la marca.
     */
    public static boolean banned(final NeoFormat format, final String deckName) {
        return deckName != null && !deckName.isEmpty()
                && NeoSettings.getBool(banKey(format, deckName), false);
    }

    public static boolean banned(final NeoFormat format, final Deck deck) {
        return deck != null && banned(format, deck.getName());
    }

    /** Marcarlo o quitar la marca. Se guarda en el acto. Elegirlo a mano sigue valiendo. */
    public static void ban(final NeoFormat format, final String deckName, final boolean on) {
        if (deckName == null || deckName.isEmpty()) {
            return;
        }
        NeoSettings.set(banKey(format, deckName), on ? "true" : null);
        NeoSettings.save();
    }

    /**
     * Los mazos de la lista sin los marcados, en el mismo orden. Sin ninguno
     * marcado devuelve <b>la misma lista</b>: el sorteo de siempre, intacto.
     * Puede quedar vacia; para no dejar a nadie sin mazo, {@link #allowedOrAll}.
     */
    public static List<Deck> allowed(final NeoFormat format, final List<Deck> decks) {
        if (decks == null) {
            return null;
        }
        final List<Deck> out = new ArrayList<>(decks.size());
        for (final Deck d : decks) {
            if (!banned(format, d)) {
                out.add(d);
            }
        }
        return out.size() == decks.size() ? decks : out;
    }

    /** Como {@link #allowed}, pero si los has marcado TODOS vale la lista entera: antes eso que un rival sin mazo. */
    public static List<Deck> allowedOrAll(final NeoFormat format, final List<Deck> decks) {
        final List<Deck> out = allowed(format, decks);
        return out == null || out.isEmpty() ? decks : out;
    }

    // ------------------------------------------------------------------
    //  Que no salgan dos iguales (Discord, 31-12-2026)
    // ------------------------------------------------------------------

    /**
     * Con que comandantes va el mazo, para saber si dos son "el mismo" aunque
     * se llamen distinto: "exclude duplicates ... I don't want to play against
     * 2 of the same deck" (Discord, 31-12-2026, con dos rivales con el mismo
     * comandante en la foto). Forge trae seis preconstruidos en dos ediciones
     * con otro nombre, y ademas estan los que copias o importas tu. Vacio si el
     * formato no lleva comandante: ahi solo cuenta el nombre.
     */
    private static String commanders(final Deck deck) {
        final java.util.TreeSet<String> names = new java.util.TreeSet<>();
        for (final forge.item.PaperCard c : deck.getCommanders()) {
            names.add(c.getName());
        }
        return names.isEmpty() ? "" : "\u0001" + String.join("\u0001", names);
    }

    /** Apunta un mazo que ya esta en la mesa: su nombre y sus comandantes. */
    public static void take(final java.util.Set<String> used, final Deck deck) {
        if (deck == null) {
            return;
        }
        used.add(deck.getName());
        final String key = commanders(deck);
        if (!key.isEmpty()) {
            used.add(key);
        }
    }

    /**
     * Los de la lista que no repiten nombre ni comandante con los que ya estan
     * en la mesa; si no queda ninguno, la lista entera: antes repetir que
     * dejar un asiento sin mazo.
     */
    public static List<Deck> different(final List<Deck> decks, final Iterable<Deck> taken) {
        final java.util.Set<String> used = new java.util.HashSet<>();
        for (final Deck d : taken) {
            take(used, d);
        }
        if (decks == null || used.isEmpty()) {
            return decks;
        }
        final List<Deck> out = new ArrayList<>(decks.size());
        for (final Deck d : decks) {
            if (!used.contains(d.getName()) && !used.contains(commanders(d))) {
                out.add(d);
            }
        }
        return out.isEmpty() ? decks : out;
    }

    /** La misma lista y en el mismo orden, con los que repiten comandante detras. */
    public static List<Deck> spread(final List<Deck> decks) {
        final java.util.Set<String> used = new java.util.HashSet<>();
        final List<Deck> out = new ArrayList<>(decks.size());
        final List<Deck> again = new ArrayList<>();
        for (final Deck d : decks) {
            (used.contains(commanders(d)) ? again : out).add(d);
            take(used, d);
        }
        out.addAll(again);
        return out;
    }

    /** Si ese mazo vale para que lo juegue la IA en este formato. */
    public static boolean ready(final Deck deck, final GameType type) {
        if (deck == null) {
            return false;
        }
        if (type == null) {
            return true;
        }
        try {
            return type.getDeckFormat().getDeckConformanceProblem(deck) == null;
        } catch (final RuntimeException e) {
            // Si el motor no sabe juzgarlo, no se le quita: es lo de antes.
            return true;
        }
    }

    /**
     * Los mismos mazos en el mismo orden, con los que no valen detras. Asi el
     * sorteo que ya habia (y su orden, que favorece los modernos) sigue igual,
     * y solo si no hay validos suficientes sale uno a medias.
     */
    /**
     * El primero de {@code decks} que no este en {@code used} y que valga, y
     * mejor si tampoco repite comandante ({@link #take}); si no vale ninguno de
     * los libres, el primero libre. Lo apunta en {@code used}. Da lo mismo que {@link #readyFirst} y luego el primero
     * libre, pero <b>mirando la legalidad solo de los que van saliendo</b>:
     * comprobarla de la bolsa entera (los ~180 de Commander, uno por uno con
     * el motor) para quedarse con uno es lo que en Android, que lo hace en el
     * hilo principal, dejaba la aplicacion "sin responder" (08-10-2026).
     *
     * @param cache lo ya comprobado en este mismo sorteo (por objeto)
     * @return null si estan todos usados
     */
    public static Deck firstFree(final List<Deck> decks, final GameType type,
                                 final java.util.Set<String> used, final java.util.Map<Deck, Boolean> cache) {
        if (decks == null) {
            return null;
        }
        final List<Deck> fresh = new ArrayList<>();
        final List<Deck> again = new ArrayList<>();
        for (final Deck d : decks) {
            if (d != null && !used.contains(d.getName())) {
                (used.contains(commanders(d)) ? again : fresh).add(d);
            }
        }
        // Los que repiten comandante, detras: antes uno repetido que uno a medias.
        final List<Deck> order = new ArrayList<>(fresh);
        order.addAll(again);
        Deck pick = null;
        for (final Deck d : order) {
            if (cache.computeIfAbsent(d, k -> ready(k, type))) {
                pick = d;
                break;
            }
        }
        if (pick == null && !order.isEmpty()) {
            pick = order.get(0);
        }
        take(used, pick);
        return pick;
    }

    public static List<Deck> readyFirst(final List<Deck> decks, final GameType type) {
        final List<Deck> good = new ArrayList<>();
        final List<Deck> bad = new ArrayList<>();
        if (decks != null) {
            for (final Deck d : decks) {
                (ready(d, type) ? good : bad).add(d);
            }
        }
        good.addAll(bad);
        return good;
    }
}
