package forge.neo.draft;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;

import org.apache.commons.lang3.StringUtils;

import forge.item.PaperCard;

/**
 * <b>Las notas de draft de 17Lands</b> (Ron_appa, Discord, 30-12-2026: las de
 * Forge son de Draftsim, opinion; estas salen de partidas de Arena).
 *
 * <p>Van DENTRO del jar ({@code forge/neo/draft/17lands.txt}): sin red y sin que
 * una actualizacion las borre. Las calcula {@code tools/Notas17Lands.java} de sus
 * Public Datasets (CC BY 4.0: hay que nombrar a 17Lands a la vista).
 *
 * <p>El fichero trae el porcentaje de victorias, pero la nota es <b>el puesto
 * dentro de la expansion</b>, con la misma cuenta que Forge: un 58 (de 50-67
 * posibles) al lado de un 95 de Forge serian dos numeros que no se comparan.
 *
 * <p><b>Solo para ENSENYAR</b> ({@link DraftRank#shown}): si entrara en lo que
 * elige la IA, el draft del dia y los codigos dejarian de ser iguales para todos.
 */
public final class Ratings17Lands {

    static final String FILE = "/forge/neo/draft/17lands.txt";

    /** Se lee la primera vez que hace falta, y una sola vez. */
    private static final class Data {
        /** Expansion del sobre, y dentro su nota por nombre. */
        static final Map<String, Map<String, Integer>> SETS = new HashMap<>();
        /** Laminas de regalo (SPG, WOT...): en que sobres salen. */
        static final Map<String, List<String>> ALSO = new HashMap<>();

        static {
            try (InputStream in = Ratings17Lands.class.getResourceAsStream(FILE)) {
                if (in != null) {
                    read(new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8)));
                }
            } catch (final IOException | RuntimeException e) {
                SETS.clear();
                ALSO.clear();
                System.err.println("[17lands] " + e);
            }
        }

        private static void read(final BufferedReader r) throws IOException {
            List<String> names = new ArrayList<>();
            String set = null;
            for (String l = r.readLine(); l != null; l = r.readLine()) {
                if (l.isEmpty() || l.charAt(0) == '#') {
                    continue;
                }
                if (l.charAt(0) == '=') {
                    close(set, names);
                    names = new ArrayList<>();
                    final String[] f = l.substring(1).split("\\|", -1);
                    set = f[0];
                    for (final String other : f[2].split(",")) {
                        if (!other.isEmpty()) {
                            ALSO.computeIfAbsent(other, k -> new ArrayList<>()).add(set);
                        }
                    }
                } else {
                    names.add(key(l.substring(0, l.lastIndexOf('|'))));
                }
            }
            close(set, names);
        }

        /** Vienen de mejor a peor. */
        private static void close(final String set, final List<String> names) {
            if (set == null) {
                return;
            }
            final Map<String, Integer> notes = new HashMap<>(names.size() * 2);
            for (int i = 0; i < names.size(); i++) {
                notes.putIfAbsent(names.get(i),
                        (int) Math.round(Math.min(99, 100 - 100.0 * (i + 1) / names.size())));
            }
            SETS.put(set, notes);
        }
    }

    private Ratings17Lands() {
    }

    private static String key(final String name) {
        return StringUtils.stripAccents(name);
    }

    /** Su nota, 0-99, o {@code null} si 17Lands no tiene dato de esa carta. */
    public static Integer of(final PaperCard card) {
        final String name = key(card.getName());
        final Map<String, Integer> own = Data.SETS.get(card.getEdition());
        final Integer mine = own == null ? null : own.get(name);
        if (mine != null) {
            return mine;
        }
        for (final String set : Data.ALSO.getOrDefault(card.getEdition(), Collections.emptyList())) {
            final Integer note = Data.SETS.get(set).get(name);
            if (note != null) {
                return note;
            }
        }
        return null;
    }

    /** Las expansiones que cubre. */
    public static java.util.Set<String> sets() {
        return new TreeSet<>(Data.SETS.keySet());
    }
}
