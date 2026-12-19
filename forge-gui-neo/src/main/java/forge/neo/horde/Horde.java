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

    /** Las que trae el juego, en el orden en que salen: la de toda la vida, primero. */
    private static final List<String> IDS = Collections.unmodifiableList(Arrays.asList(
            "zombies", "goblins", "minotaurs", "humans", "beasts",
            "dinosaurs", "slivers", "phyrexians", "eldrazi"));

    private static List<Horde> all;

    private final String id;
    private String face;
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

    /** La de ese identificador, o la primera si no existe (un ajuste viejo). */
    public static Horde byId(final String id) {
        for (final Horde h : all()) {
            if (h.id.equals(id)) {
                return h;
            }
        }
        return all().get(0);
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
                final int space = value.indexOf(' ');
                final int n = Integer.parseInt(value.substring(0, space));
                final String what = value.substring(space + 1).trim();
                ("token".equals(key) ? h.tokens : h.cards).merge(what, n, Integer::sum);
            }
        } catch (final IOException e) {
            throw new IllegalStateException("no se ha podido leer la horda " + id, e);
        }
        return h;
    }

    public String getId() {
        return id;
    }

    /** El nombre de la carta que la representa. */
    public String getFace() {
        return face;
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
