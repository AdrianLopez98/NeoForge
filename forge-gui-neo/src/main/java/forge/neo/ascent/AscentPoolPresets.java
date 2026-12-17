package forge.neo.ascent;

import java.util.ArrayList;
import java.util.List;

import forge.neo.NeoSettings;

/**
 * <b>Las combinaciones de expansiones guardadas</b> de Ascenso (Discord,
 * 21-10-2026: <i>"a list of personalized pack combos to choose from to generate
 * a run instead of having to build the same 7 pack gothic run each time ...
 * being able to save multiple set combinations"</i>).
 *
 * <p>Montar un bloque a medida son siete clics en el desplegable cada run. Se
 * guarda con un boton y sale como una pastilla que lo deja puesto de un clic.
 * Vale tambien para un desde/hasta; "todas" no, que ya es un clic.
 *
 * <p>En una linea de los ajustes ({@value #KEY}), cada una con
 * {@link AscentPool#serialize} y separadas por {@code ;}, que ese formato no
 * usa ({@code set:ZEN,WWK} / {@code range:LEA:4ED}). La ultima guardada va
 * delante; como mucho {@value #MAX}, y la mas vieja se cae.
 *
 * <p>Pura, Java de la 8 y compartida con Android por el jar.
 */
public final class AscentPoolPresets {

    static final String KEY = "ascent.poolPresets";
    public static final int MAX = 12;

    private AscentPoolPresets() {
    }

    /** Las guardadas, la ultima primero. Las que ya no se entienden se saltan. */
    public static synchronized List<AscentPool> all() {
        final List<AscentPool> out = new ArrayList<>();
        for (final String raw : NeoSettings.get(KEY, "").split(";")) {
            if (raw.trim().isEmpty()) {
                continue;
            }
            final AscentPool p = AscentPool.parse(raw.trim());
            if (!p.isAll() && !out.contains(p)) {
                out.add(p);
            }
        }
        return out;
    }

    /** Si se puede guardar: un desde/hasta o unas expansiones, y no repetida. */
    public static boolean canSave(final AscentPool pool) {
        if (pool == null || pool.isAll()) {
            return false;
        }
        if (pool.kind == AscentPool.Kind.SET && (pool.sets == null || pool.sets.isEmpty())) {
            return false;
        }
        return !all().contains(pool);
    }

    /** La guarda delante de todas. @return si se ha guardado */
    public static synchronized boolean save(final AscentPool pool) {
        if (!canSave(pool)) {
            return false;
        }
        final List<AscentPool> list = all();
        list.add(0, pool);
        while (list.size() > MAX) {
            list.remove(list.size() - 1);
        }
        write(list);
        return true;
    }

    public static synchronized void remove(final AscentPool pool) {
        final List<AscentPool> list = all();
        if (list.remove(pool)) {
            write(list);
        }
    }

    /**
     * Como se ensenya en su pastilla: los codigos ("ZEN · WWK · ROE"), que son
     * cortos y es como se conocen, o "LEA – 4ED" para un desde/hasta.
     */
    public static String label(final AscentPool pool) {
        if (pool == null) {
            return "";
        }
        if (pool.kind == AscentPool.Kind.RANGE) {
            // "+ Un" si lleva tambien las Un-sets: si no, dos rangos iguales
            // (con y sin) saldrian con la misma pastilla.
            return pool.from + " – " + pool.to + (pool.withUn ? " + Un" : "");
        }
        if (pool.sets == null) {
            return "";
        }
        // Con muchas, las primeras y cuantas faltan (GitHub, 09-12-2026: una de
        // "40+" expansiones era una pastilla tan ancha que se salia de la
        // pantalla y se llevaba la x de olvidarla). Los nombres enteros siguen
        // en el globo (escritorio).
        if (pool.sets.size() > LABEL_SETS) {
            return String.join(" · ", pool.sets.subList(0, LABEL_SETS - 1))
                    + " · +" + (pool.sets.size() - (LABEL_SETS - 1));
        }
        return String.join(" · ", pool.sets);
    }

    /** Cuantas expansiones caben en la pastilla antes de resumir las demas. */
    static final int LABEL_SETS = 6;

    /**
     * Los primeros {@code max} nombres y cuantos faltan. Con "Marcar todas" un
     * bloque son mas de 300: ni un globo ni un resumen pueden ensenyarlos.
     */
    public static String some(final List<String> names, final String separator, final int max) {
        if (names.size() <= max) {
            return String.join(separator, names);
        }
        return String.join(separator, names.subList(0, max - 1)) + separator + "+" + (names.size() - (max - 1));
    }

    /**
     * El codigo de una run para <b>ensenyarlo</b>: con un bloque de muchas
     * expansiones, las tres primeras y puntos suspensivos. Entero serian mas de
     * mil caracteres en un boton. Se copia siempre el de verdad.
     */
    public static String shownCode(final String code) {
        if (code == null) {
            return null;
        }
        final List<String> out = new ArrayList<>();
        for (final String token : code.split("-")) {
            final String[] parts = token.split("\\.");
            out.add("X".equals(parts[0]) && parts.length > LABEL_SETS + 1
                    ? "X." + parts[1] + "." + parts[2] + "." + parts[3] + "\u2026" : token);
        }
        return String.join("-", out);
    }

    private static void write(final List<AscentPool> list) {
        final List<String> raw = new ArrayList<>();
        for (final AscentPool p : list) {
            raw.add(p.serialize());
        }
        NeoSettings.set(KEY, raw.isEmpty() ? null : String.join(";", raw));
        NeoSettings.save();
    }
}
