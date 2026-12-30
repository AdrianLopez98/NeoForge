package forge.neo.horde;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * Una horda: de que fichas y de que cartas se hace su biblioteca.
 *
 * <p>Son ficheros de texto en {@code /forge/neo/horde/*.txt}, con tres clases de
 * linea: {@code face:} (la carta que la representa en la pantalla de elegir),
 * {@code token: 55 b_2_2_zombie} (el guion de ficha de Forge) y
 * {@code card: 2 Bad Moon}. Cada una suma 100, como la horda original: la
 * partida usa las que pida el tamanyo elegido, sacadas al azar y guardando la
 * proporcion ({@link HordeBattle}).
 *
 * <p>Sin JavaFX y sin API de Java que Android no tenga en la 26: lo usan las dos
 * interfaces.
 */
public final class Horde {

    private static final String DIR = "/forge/neo/horde/";
    /** Lo que suma cada lista. */
    private static final int LIST = 100;

    /** Las que trae el juego, en el orden en que salen: la de toda la vida, primero. */
    private static final List<String> IDS = Collections.unmodifiableList(Arrays.asList(
            "zombies", "goblins", "minotaurs", "humans", "beasts",
            "dinosaurs", "slivers", "phyrexians", "eldrazi"));

    /** Las hechas por jugadores: su lista, retocada lo justo para nuestras reglas, y su nombre. */
    private static final List<String> COMMUNITY_IDS = Collections.unmodifiableList(Arrays.asList(
            "darkelves", "aether", "horses", "frogs", "infectious", "oozes"));

    private static List<Horde> all;
    private static List<Horde> community;
    private static List<Horde> tribes;

    private final String id;
    private String face;
    /** Quien hizo la lista, o null en las nuestras. */
    private String author;
    /** El tipo de criatura en las que se sortean en cada partida; null en las de lista fija. */
    private String tribe;
    /** Como se llama, en las que hace el jugador ({@link MyHordes}); null en las del juego. */
    private String name;
    private MyHordes.Share share = MyHordes.Share.SOME;
    private final Map<String, Integer> tokens = new LinkedHashMap<>();
    private final Map<String, Integer> cards = new LinkedHashMap<>();

    private Horde(final String id) {
        this.id = id;
    }

    /** Todas las del juego. Falla ruidoso si un fichero no se puede leer. */
    public static synchronized List<Horde> all() {
        if (all == null) {
            final List<Horde> out = new ArrayList<>();
            for (final String id : IDS) {
                out.add(read(id));
            }
            all = Collections.unmodifiableList(out);
        }
        return all;
    }

    /** Las hechas por jugadores (against-the-horde.com), con su autor en {@link #getAuthor}. */
    public static synchronized List<Horde> community() {
        if (community == null) {
            final List<Horde> out = new ArrayList<>();
            for (final String id : COMMUNITY_IDS) {
                out.add(read(id));
            }
            community = Collections.unmodifiableList(out);
        }
        return community;
    }

    /** Las de un tipo de criatura, con la lista nueva en cada partida ({@link #rolled}). */
    public static synchronized List<Horde> tribes() {
        if (tribes == null) {
            tribes = Collections.unmodifiableList(readTribes());
        }
        return tribes;
    }

    /**
     * Las tres clases seguidas. {@link #all} sigue siendo solo las nueve de
     * siempre: es lo que cabe en la fila de la pantalla, y de ahi salen la
     * "horda al azar" de la sala y las medidas de la dificultad.
     */
    public static List<Horde> everything() {
        final List<Horde> out = new ArrayList<>(all());
        out.addAll(tribes());
        out.addAll(community());
        return Collections.unmodifiableList(out);
    }

    /** Una hecha por el jugador. Ver {@link MyHordes}. */
    static Horde custom(final String id, final String name, final String face, final MyHordes.Share share,
                        final Map<String, Integer> tokens, final Map<String, Integer> cards) {
        final Horde h = new Horde(id);
        h.name = name;
        h.face = face;
        h.share = share;
        h.tokens.putAll(tokens);
        h.cards.putAll(cards);
        return h;
    }

    /** La de ese identificador, o null si no existe. Tambien las tuyas. */
    public static Horde find(final String id) {
        if (MyHordes.isId(id)) {
            for (final Horde h : MyHordes.list()) {
                if (h.id.equals(id)) {
                    return h;
                }
            }
            return null;
        }
        for (final Horde h : everything()) {
            if (h.id.equals(id)) {
                return h;
            }
        }
        return null;
    }

    /** La de ese identificador, o la primera si no existe (un ajuste viejo). */
    public static Horde byId(final String id) {
        final Horde h = find(id);
        return h == null ? all().get(0) : h;
    }

    private static List<Horde> readTribes() {
        final List<Horde> out = new ArrayList<>();
        final InputStream in = Horde.class.getResourceAsStream(DIR + "tribes.txt");
        if (in == null) {
            throw new IllegalStateException("no estan las hordas por criatura");
        }
        try (BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            String line;
            while ((line = r.readLine()) != null) {
                line = line.trim();
                if (line.isEmpty() || line.startsWith("#")) {
                    continue;
                }
                final String[] part = line.split("\\|");
                final Horde h = new Horde(part[0].trim());
                h.tribe = part[1].trim();
                h.face = part[2].trim();
                for (final String token : part[3].split(",")) {
                    h.count(h.tokens, token.trim());
                }
                out.add(h);
            }
        } catch (final IOException e) {
            throw new IllegalStateException("no se han podido leer las hordas por criatura", e);
        }
        return out;
    }

    /** Apunta "55 b_2_2_zombie". */
    private void count(final Map<String, Integer> where, final String value) {
        final int space = value.indexOf(' ');
        where.merge(value.substring(space + 1).trim(), Integer.parseInt(value.substring(0, space)), Integer::sum);
    }

    /**
     * La horda que se juega: ella misma, o si es de un tipo de criatura, una
     * nueva con cartas sorteadas. Recorre el catalogo: en el hilo del motor.
     */
    public Horde rolled(final Random random) {
        if (tribe == null || !cards.isEmpty()) {
            return this;
        }
        final Horde h = new Horde(id);
        h.face = face;
        h.tribe = tribe;
        h.tokens.putAll(tokens);
        h.cards.putAll(HordeTribe.cards(tribe, LIST - tokenCount(), random));
        return h;
    }

    private static Horde read(final String id) {
        final Horde h = new Horde(id);
        final InputStream in = Horde.class.getResourceAsStream(DIR + id + ".txt");
        if (in == null) {
            throw new IllegalStateException("no esta la horda " + id);
        }
        try (BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            String line;
            while ((line = r.readLine()) != null) {
                line = line.trim();
                final int colon = line.indexOf(':');
                if (line.isEmpty() || line.startsWith("#") || colon < 0) {
                    continue;
                }
                final String key = line.substring(0, colon).trim();
                final String value = line.substring(colon + 1).trim();
                if ("face".equals(key)) {
                    h.face = value;
                    continue;
                }
                if ("author".equals(key)) {
                    h.author = value;
                    continue;
                }
                h.count("token".equals(key) ? h.tokens : h.cards, value);
            }
        } catch (final IOException e) {
            throw new IllegalStateException("no se ha podido leer la horda " + id, e);
        }
        return h;
    }

    public String getId() {
        return id;
    }

    /**
     * Como se llama la de ese identificador, en el idioma del juego. En las hechas
     * por jugadores va dentro del propio identificador: vale aunque no la tengas.
     */
    public static String name(final String id) {
        final String own = MyHordes.nameOf(id);
        return own != null ? own : forge.neo.NeoText.get("horde.name." + id);
    }

    /** Como se llama. */
    public String getName() {
        return name(id);
    }

    /** Si la ha hecho el jugador. */
    public boolean isMine() {
        return name != null;
    }

    /** Que parte de la biblioteca son fichas, en las tuyas. */
    public MyHordes.Share getShare() {
        return share;
    }

    /** El nombre de la carta que la representa. */
    public String getFace() {
        return face;
    }

    /** Quien hizo la lista, o null si es nuestra. */
    public String getAuthor() {
        return author;
    }

    /** Si su lista se sortea en cada partida. */
    public boolean isRandom() {
        return tribe != null;
    }

    /** Guion de ficha de Forge -> cuantas. */
    public Map<String, Integer> getTokens() {
        return Collections.unmodifiableMap(tokens);
    }

    /** Nombre de carta -> cuantas. */
    public Map<String, Integer> getCards() {
        return Collections.unmodifiableMap(cards);
    }

    public int tokenCount() {
        return sum(tokens);
    }

    public int cardCount() {
        return sum(cards);
    }

    public int size() {
        return tokenCount() + cardCount();
    }

    private static int sum(final Map<String, Integer> m) {
        int n = 0;
        for (final int v : m.values()) {
            n += v;
        }
        return n;
    }

    @Override
    public String toString() {
        return id;
    }
}
