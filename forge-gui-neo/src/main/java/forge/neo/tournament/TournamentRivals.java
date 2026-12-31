package forge.neo.tournament;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

import forge.deck.Deck;
import forge.deck.DeckFormat;
import forge.neo.NeoSettings;
import forge.neo.NeoText;
import forge.neo.deck.CommanderChoice;
import forge.neo.deck.DeckCollections;
import forge.neo.deck.NetDecks;
import forge.neo.match.NeoFormat;

/**
 * <b>De donde sacan su mazo los rivales del torneo</b> (Discord, 09-12-2026:
 * <i>"a custom tournament where AI opponents randomly pick their decks from a
 * custom list of decks I provide"</i>).
 *
 * <p>Por defecto, como siempre, el motor les genera uno a cada uno. Con una
 * lista elegida, cada rival sale de ella al azar: <b>las mismas listas que el
 * "Al azar de…" del rival en una partida normal</b> ({@code HomeScreen}) y con
 * sus mismas claves — {@code mine}, {@code stock}, {@code net} y
 * {@code c:<coleccion>} —, que es donde el jugador ya monta sus listas.
 *
 * <p>El sorteo es el de {@code HomeScreen.drawRandom}: solo mazos que se
 * pueden jugar en el formato, con el comandante que tenga recordado. Sin
 * repetir mientras queden; si la lista es mas corta que el cuadro, se vuelve
 * a barajar y se repite. Tu propio mazo va al final de cada vuelta: solo te
 * toca contra ti mismo si la lista no da para mas. Se sortea UNA vez al
 * montar el cuadro: cada rival conserva su mazo todo el torneo.
 *
 * <p>Sin JavaFX.
 */
public final class TournamentRivals {

    /** Lo que se guarda cuando los rivales se generan (lo de siempre). */
    public static final String GENERATED = "";

    private TournamentRivals() {
    }

    private static String settingKey(final NeoFormat format) {
        return "tournament.rivals." + format.name();
    }

    /** La lista elegida para ese formato; {@link #GENERATED} si ninguna. */
    public static String saved(final NeoFormat format) {
        final String v = NeoSettings.get(settingKey(format), GENERATED);
        return v == null ? GENERATED : v.trim();
    }

    public static void save(final NeoFormat format, final String key) {
        NeoSettings.set(settingKey(format), key == null ? GENERATED : key);
        NeoSettings.save();
    }

    /**
     * Las listas que se pueden elegir en ese formato, en el orden del menu:
     * tus mazos, los de Forge, los de internet y cada coleccion. Las vacias
     * tambien (quien las ensenya decide); la clave lleva a sus mazos.
     */
    public static Map<String, List<Deck>> pools(final NeoFormat format) {
        final List<Deck> mine = new ArrayList<>();
        final List<Deck> stock = new ArrayList<>();
        for (final Deck d : format.decks()) {
            if (format.isMine(d)) {
                mine.add(d);
            } else {
                stock.add(d);
            }
        }
        final Map<String, List<Deck>> out = new LinkedHashMap<>();
        out.put("mine", mine);
        out.put("stock", stock);
        final List<Deck> net = new ArrayList<>();
        try {
            if (NetDecks.isSupported(format.getGameType())) {
                net.addAll(NetDecks.cached(format.getGameType()));
            }
        } catch (final RuntimeException e) {
            System.err.println("[neo] torneo: no se leen los mazos de internet: " + e);
        }
        out.put("net", net);
        if (DeckCollections.isSupported(format)) {
            for (final String name : DeckCollections.list(format)) {
                out.put("c:" + name, new ArrayList<>(DeckCollections.decks(format, name)));
            }
        }
        return out;
    }

    /** Como se llama esa lista (los mismos textos que la pantalla de inicio). */
    public static String label(final String key) {
        if (key == null || key.isEmpty()) {
            return "";
        }
        if (key.startsWith("c:")) {
            return key.substring(2);
        }
        switch (key) {
            case "stock": return NeoText.get("home.randomPool.stock");
            case "net": return NeoText.get("home.randomPool.net");
            default: return NeoText.get("home.randomPool.mine");
        }
    }

    /** Los mazos de esa lista que se pueden jugar en el formato, listos para la mesa. */
    public static List<Deck> playable(final List<Deck> pool, final NeoFormat format) {
        final List<Deck> out = new ArrayList<>();
        if (pool == null) {
            return out;
        }
        final DeckFormat df = format.getGameType().getDeckFormat();
        final boolean choose = CommanderChoice.applies(format.getGameType());
        for (final Deck d : pool) {
            if (d == null) {
                continue;
            }
            try {
                final Deck ready = choose ? CommanderChoice.apply(d, CommanderChoice.remembered(d, df)) : d;
                if (df.getDeckConformanceProblem(ready) == null) {
                    out.add(ready);
                }
            } catch (final RuntimeException e) {
                System.err.println("[neo] torneo: mazo descartado de la lista (" + d.getName() + "): " + e);
            }
        }
        // Sin los que has marcado para que no le toquen a la IA; si lo estan
        // todos los jugables, valen todos (forge.neo.deck.RivalDecks).
        return forge.neo.deck.RivalDecks.allowedOrAll(format, out);
    }

    /**
     * {@code count} mazos de la lista para los rivales; vacia si no hay ninguno
     * jugable. Cada uno es una copia: el cuadro los guarda aparte.
     */
    public static List<Deck> draw(final List<Deck> pool, final int count, final NeoFormat format,
                                  final Deck userDeck, final Random rnd) {
        final List<Deck> ok = playable(pool, format);
        final List<Deck> out = new ArrayList<>();
        if (ok.isEmpty() || count <= 0) {
            return out;
        }
        final String mineName = userDeck == null ? null : userDeck.getName();
        while (out.size() < count) {
            final List<Deck> shuffled = new ArrayList<>(ok);
            Collections.shuffle(shuffled, rnd);
            // Los que repiten comandante, detras (RivalDecks, Discord 31-12-2026).
            final List<Deck> round = forge.neo.deck.RivalDecks.spread(shuffled);
            // El tuyo, al final de la vuelta (sort estable).
            round.sort((a, b) -> Boolean.compare(a.getName().equals(mineName), b.getName().equals(mineName)));
            for (final Deck d : round) {
                if (out.size() >= count) {
                    break;
                }
                out.add(new Deck(d, d.getName()));
            }
        }
        return out;
    }
}
