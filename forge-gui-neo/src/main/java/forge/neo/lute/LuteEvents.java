package forge.neo.lute;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.FileTime;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Los torneos guardados: cada uno en su carpeta, dentro de los datos del juego. Una
 * serie son varias carpetas encadenadas (cada torneo guarda de cual viene) y aqui se ve
 * como una sola, la ultima.
 */
public final class LuteEvents {

    private final Path root;

    public LuteEvents(final Path root) {
        this.root = root;
    }

    public static LuteEvents mine() {
        return new LuteEvents(LuteLocalFiles.root());
    }

    /** Lo que se cuenta de cada uno en la lista: sin el torneo, que se abre aparte con {@link #open}. */
    public record Saved(String id, String name, Instant savedAt, boolean readable, String kind, String where,
                        boolean over) {
    }

    /** Lo de la lista que sale de leer un guardado entero, y de que fichero salio. */
    private record Read(FileTime modified, long size, Instant savedAt, String before, boolean readable,
                        String kind, String where, boolean over) {
    }

    /**
     * Leer un torneo es abrir su archivo entero, y una carrera larga deja uno detras de
     * otro: sin esto la lista los releia todos cada vez que se volvia a ella.
     */
    private static final Map<Path, Read> READ = new ConcurrentHashMap<>();

    /** Se acaba de guardar: por fecha y tamanyo solos, dos guardados seguidos podrian parecer el mismo. */
    static void forget(final Path save) {
        READ.remove(save);
    }

    private Read read(final String id) {
        final Path file = store(id).newest();
        FileTime modified = null;
        long size = -1;
        try {
            modified = Files.getLastModifiedTime(file);
            size = Files.size(file);
            final Read r = READ.get(file);
            if (r != null && r.size() == size && r.modified().equals(modified)) {
                return r;
            }
            final LuteSaveStore.Loaded l = store(id).load();
            final LuteEvent e = new LuteEvent(this, id, name(id), l.session());
            final LuteSeries series = l.session().series();
            final Read fresh = new Read(modified, size, l.savedAt(), series == null ? null : series.predecessor(), true,
                    LuteText.kind(e), LuteText.where(e), e.tournament().finished() && !e.canContinue());
            READ.put(file, fresh);
            return fresh;
        } catch (final IOException | RuntimeException bad) {
            System.err.println("[lute] no se puede abrir " + id + ": " + bad);
            return new Read(modified, size, Instant.EPOCH, null, false, "", "", false);
        }
    }

    /** El torneo, para jugarlo. Null si no se puede leer. */
    public LuteEvent open(final String id) {
        try {
            return new LuteEvent(this, id, name(id), store(id).load().session());
        } catch (final IOException | RuntimeException bad) {
            System.err.println("[lute] no se puede abrir " + id + ": " + bad);
            return null;
        }
    }

    private Path events() {
        return root.resolve("events");
    }

    /** Un nombre de carpeta solo puede ser un UUID nuestro: nada de fuera llega a una ruta. */
    private Path dir(final String id) {
        if (!UUID.fromString(id).toString().equals(id)) {
            throw new IllegalArgumentException("not one of ours: " + id);
        }
        return events().resolve(id);
    }

    LuteSaveStore store(final String id) {
        return new LuteSaveStore(dir(id));
    }

    private List<String> ids() throws IOException {
        final List<String> out = new ArrayList<>();
        if (Files.isDirectory(events(), LinkOption.NOFOLLOW_LINKS)) {
            try (var dirs = Files.list(events())) {
                for (final Path d : dirs.toList()) {
                    final String id = d.getFileName().toString();
                    if (id.length() == 36 && Files.isDirectory(d, LinkOption.NOFOLLOW_LINKS) && store(id).exists()) {
                        out.add(id);
                    }
                }
            }
        }
        return out;
    }

    private String name(final String id) {
        try {
            return new String(LuteLocalFiles.read(dir(id).resolve("name.txt"), 1024), StandardCharsets.UTF_8);
        } catch (final IOException e) {
            return "L.U.T.E.";
        }
    }

    /** Del ultimo que se toco al mas viejo. Uno que no se abre sale igual, para poder borrarlo. */
    public List<Saved> all() {
        final List<Saved> out = new ArrayList<>();
        final Set<String> continued = new HashSet<>();
        try {
            for (final String id : ids()) {
                final Read r = read(id);
                if (r.before() != null) {
                    continued.add(r.before());
                }
                out.add(new Saved(id, name(id), r.savedAt(), r.readable(), r.kind(), r.where(), r.over()));
            }
        } catch (final IOException e) {
            System.err.println("[lute] no se pueden leer los torneos: " + e);
        }
        out.removeIf(s -> continued.contains(s.id()));
        out.sort(Comparator.comparing(Saved::savedAt).reversed().thenComparing(Saved::id));
        return out;
    }

    /** Lo crea y lo guarda. Lento: fuera del hilo de la pantalla. */
    public LuteEvent create(final String name, final LuteSetup setup, final long seed)
            throws IOException, LuteSetup.NotEnoughCards {
        final LutePracticeSession s = setup.create(seed);
        // El editor ensenya como se llama el mazo, y el suyo es "Deck 1" en todos los idiomas.
        try {
            s.renameDeck(s.activeDeckName(), clean(name));
        } catch (final IllegalArgumentException e) {
            System.err.println("[lute] el mazo se queda con su nombre: " + e.getMessage());
        }
        final LuteEvent e = put(name, s);
        remember(setup);
        return e;
    }

    private LuteEvent put(final String name, final LutePracticeSession s) throws IOException {
        final String id = UUID.randomUUID().toString();
        Files.createDirectories(events());
        // Se monta aparte y se pone de golpe: un corte a la mitad no deja un torneo a medias en la lista.
        final Path staged = Files.createTempDirectory(events(), ".pending-");
        try {
            new LuteSaveStore(staged).save(s);
            LuteLocalFiles.write(staged.resolve("name.txt"), clean(name).getBytes(StandardCharsets.UTF_8));
            Files.move(staged, dir(id), StandardCopyOption.ATOMIC_MOVE);
        } finally {
            remove(staged);
        }
        return new LuteEvent(this, id, clean(name), s);
    }

    private static String clean(final String name) {
        final String s = name == null ? "" : name.replaceAll("\\p{Cntrl}", " ").trim();
        return s.isEmpty() ? "L.U.T.E." : s.length() > 60 ? s.substring(0, 60).trim() : s;
    }

    /** El torneo siguiente de una serie, con lo que tenia cada uno. */
    LuteEvent next(final LuteEvent from) throws IOException {
        for (final String id : ids()) {
            // Ya esta hecho (se cerro justo despues): se abre ese, no se reparte otra vez.
            if (!id.equals(from.id())) {
                if (from.id().equals(read(id).before())) {
                    final LuteEvent e = open(id);
                    if (e != null) {
                        return e;
                    }
                }
            }
        }
        return put(from.name(), from.session().continueSeries(from.id()));
    }

    public void rename(final String id, final String name) {
        try {
            LuteLocalFiles.write(dir(id).resolve("name.txt"), clean(name).getBytes(StandardCharsets.UTF_8));
        } catch (final IOException e) {
            System.err.println("[lute] no se ha podido renombrar: " + e);
        }
    }

    /** Lo borra de verdad, y con el los torneos de los que viene. */
    public void delete(final String first) {
        final Map<String, String> before = new HashMap<>();
        try {
            for (final String id : ids()) {
                // Uno roto no encadena con nadie.
                final String b = read(id).before();
                if (b != null) {
                    before.put(id, b);
                }
            }
        } catch (final IOException e) {
            System.err.println("[lute] " + e);
        }
        for (String id = first; id != null; id = before.remove(id)) {
            remove(dir(id));
        }
    }

    /** Solo lo que escribimos nosotros: si hubiera otra cosa dentro, la carpeta se queda. */
    private static void remove(final Path d) {
        if (!Files.isDirectory(d, LinkOption.NOFOLLOW_LINKS)) {
            return;
        }
        try (var in = Files.list(d)) {
            for (final Path f : in.toList()) {
                final String n = f.getFileName().toString();
                if (n.endsWith(".lute") || n.equals("name.txt") || n.startsWith("lute-") && n.endsWith(".tmp")) {
                    Files.deleteIfExists(f);
                }
            }
            Files.deleteIfExists(d);
        } catch (final IOException e) {
            System.err.println("[lute] no se ha podido borrar " + d + ": " + e);
        }
    }

    // ------------------------------------------------------------------
    //  Lo ultimo que elegiste
    // ------------------------------------------------------------------

    private void remember(final LuteSetup setup) {
        try {
            LuteLocalFiles.write(root.resolve("last.txt"), setup.code().getBytes(StandardCharsets.UTF_8));
        } catch (final IOException e) {
            System.err.println("[lute] no se ha guardado lo elegido: " + e);
        }
    }

    public LuteSetup last() {
        LuteSetup s = null;
        try {
            if (Files.exists(root.resolve("last.txt"))) {
                s = LuteSetup.parse(new String(LuteLocalFiles.read(root.resolve("last.txt"), 65536), StandardCharsets.UTF_8));
            }
        } catch (final IOException e) {
            System.err.println("[lute] " + e);
        }
        return s == null ? new LuteSetup() : s;
    }
}
