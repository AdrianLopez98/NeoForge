package forge.neo.deck;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.List;
import java.util.Locale;
import java.util.function.BooleanSupplier;
import java.util.function.IntConsumer;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

import forge.localinstance.properties.ForgeConstants;

/**
 * Una coleccion de {@link NetDecks} <b>sin descomprimir</b>: se baja el zip, se
 * apuntan los nombres y se saca el mazo que se pida.
 *
 * <p>La usa Android (decision 903). El escritorio descomprime la coleccion
 * entera y carga todos sus mazos, que en un PC no se nota; "EDHREC Average
 * Decks" trae casi 7.000, y retratarlos en un movil son minutos.
 *
 * <p>Java puro, sin funciones nuevas: corre en Android 8 ({@code readAllBytes}
 * y compania no existen alli, ver {@code tools/api-antigua.py} de Android).
 * <b>Nada de esto en el hilo de interfaz.</b>
 */
public final class NetDeckZip {

    /** Un mazo del zip: su nombre, su comandante (o vacio) y donde esta dentro. */
    public static final class Entry {
        private final String path;
        private final String name;
        private final String commander;

        Entry(final String path, final String name, final String commander) {
            this.path = path;
            this.name = name;
            this.commander = commander;
        }

        /** Unico en la coleccion: el nombre del mazo se puede repetir en dos subcarpetas. */
        public String getPath() {
            return path;
        }

        public String getName() {
            return name;
        }

        public String getCommander() {
            return commander;
        }
    }

    /** Ninguna pasa de 8 MB; con tope por si un dia cambia lo que hay al otro lado. */
    private static final int MAX_BYTES = 60 * 1024 * 1024;
    private static final int MAX_DECK_BYTES = 1024 * 1024;

    private NetDeckZip() {
    }

    /** Donde se guarda el zip de esa coleccion. En la cache: se puede volver a bajar. */
    public static File fileOf(final NetDecks.Category category) {
        // El nombre sale de la URL y no de la categoria: "Meme or Dream?" no es
        // un nombre de fichero valido.
        final String url = category.getUrl();
        final String last = url.substring(url.lastIndexOf('/') + 1).replaceAll("[^A-Za-z0-9._-]", "_");
        return new File(ForgeConstants.CACHE_DIR + "netdecks" + File.separator, last);
    }

    private static File indexOf(final File zip) {
        return new File(zip.getPath() + ".idx");
    }

    public static boolean isDownloaded(final NetDecks.Category category) {
        return fileOf(category).isFile();
    }

    /** Borra la coleccion. Los mazos que ya hayas anyadido a los tuyos no se tocan. */
    public static void delete(final NetDecks.Category category) {
        final File zip = fileOf(category);
        indexOf(zip).delete();
        zip.delete();
    }

    /**
     * Baja la coleccion, una sola peticion y sin reintentos.
     *
     * <p>A un fichero aparte: si se corta, o lo que llega no es un zip con
     * mazos, lo que ya tenias sigue ahi.
     *
     * @param progress tanto por ciento, o -1 si el servidor no dice cuanto pesa
     */
    public static List<Entry> download(final NetDecks.Category category, final String userAgent,
            final IntConsumer progress, final BooleanSupplier cancelled) throws IOException {
        final File zip = fileOf(category);
        final File part = new File(zip.getPath() + ".part");
        zip.getParentFile().mkdirs();
        try {
            fetch(category.getUrl(), userAgent, part, progress, cancelled);
            return install(part, zip, cancelled);
        } finally {
            part.delete();
        }
    }

    private static void fetch(final String url, final String userAgent, final File dest,
            final IntConsumer progress, final BooleanSupplier cancelled) throws IOException {
        if (!url.startsWith("https://")) {
            throw new IOException(url);
        }
        final HttpURLConnection con = (HttpURLConnection) new URL(url).openConnection();
        con.setRequestProperty("User-Agent", userAgent);
        con.setConnectTimeout(10_000);
        con.setReadTimeout(20_000);
        try {
            if (con.getResponseCode() != HttpURLConnection.HTTP_OK) {
                throw new IOException("HTTP " + con.getResponseCode());
            }
            final long size = con.getContentLength();
            long total = 0;
            int shown = -2;
            try (InputStream in = con.getInputStream(); OutputStream out = new FileOutputStream(dest)) {
                final byte[] buffer = new byte[16 * 1024];
                int n;
                while ((n = in.read(buffer)) >= 0) {
                    if (cancelled.getAsBoolean()) {
                        throw new IOException("cancelled");
                    }
                    total += n;
                    if (total > MAX_BYTES) {
                        throw new IOException("> " + MAX_BYTES);
                    }
                    out.write(buffer, 0, n);
                    final int now = size > 0 ? (int) (100 * total / size) : -1;
                    if (now != shown) {
                        shown = now;
                        progress.accept(now);
                    }
                }
            }
            // Una conexion que se corta puede acabar sin error.
            if (size > 0 && total != size) {
                throw new IOException(total + " / " + size);
            }
        } finally {
            con.disconnect();
        }
    }

    /** Comprueba lo que ha llegado, apunta sus mazos y solo entonces sustituye a lo de antes. */
    static List<Entry> install(final File part, final File zip, final BooleanSupplier cancelled) throws IOException {
        final List<Entry> entries = scan(part, cancelled);
        if (entries.isEmpty()) {
            throw new IOException("0 .dck");
        }
        indexOf(zip).delete();
        // En Android renombrar ya pisa el viejo; en Windows hay que quitarlo antes.
        if (!part.renameTo(zip) && !(zip.delete() && part.renameTo(zip))) {
            throw new IOException(zip.getName());
        }
        writeIndex(zip, entries);
        return entries;
    }

    /** Los mazos de una coleccion bajada, sin red. Del indice apuntado al bajarla; si falta, se rehace. */
    public static List<Entry> entries(final NetDecks.Category category) throws IOException {
        return entries(fileOf(category));
    }

    static List<Entry> entries(final File zip) throws IOException {
        final List<Entry> noted = readIndex(zip);
        if (!noted.isEmpty()) {
            return noted;
        }
        final List<Entry> entries = scan(zip, () -> false);
        writeIndex(zip, entries);
        return entries;
    }

    /** El texto del .dck, tal cual. */
    public static String read(final NetDecks.Category category, final Entry entry) throws IOException {
        return read(fileOf(category), entry);
    }

    static String read(final File zip, final Entry entry) throws IOException {
        try (ZipFile z = open(zip)) {
            final ZipEntry e = z.getEntry(entry.path);
            if (e == null) {
                throw new IOException(entry.path);
            }
            return text(z, e);
        }
    }

    // ---------------------------------------------------------------

    /**
     * Los nombres de dentro vienen en la codificacion de quien hizo el zip
     * ("Pinyata Riku" lleva una enye suelta), y con UTF-8 Java se niega a abrirlo.
     * ISO-8859-1 admite cualquier byte: el nombre puede salir raro, pero solo
     * sirve para volver a encontrar el mazo. El que se ensenya sale de dentro.
     */
    private static ZipFile open(final File zip) throws IOException {
        return new ZipFile(zip, StandardCharsets.ISO_8859_1);
    }

    private static List<Entry> scan(final File zip, final BooleanSupplier cancelled) throws IOException {
        final List<Entry> out = new ArrayList<>();
        try (ZipFile z = open(zip)) {
            final Enumeration<? extends ZipEntry> all = z.entries();
            while (all.hasMoreElements()) {
                if (cancelled.getAsBoolean()) {
                    throw new IOException("cancelled");
                }
                final ZipEntry e = all.nextElement();
                if (e.isDirectory() || !e.getName().toLowerCase(Locale.ROOT).endsWith(".dck")) {
                    continue;
                }
                try {
                    out.add(entryOf(e.getName(), text(z, e)));
                } catch (final IOException | RuntimeException bad) {
                    // Uno roto no deja sin los demas.
                    System.err.println("[neo] mazo ilegible en " + zip.getName() + ": " + e.getName());
                }
            }
        }
        out.sort((a, b) -> a.name.compareToIgnoreCase(b.name));
        return out;
    }

    /** Solo el nombre y el comandante: resolver las cartas es lo caro. */
    private static Entry entryOf(final String path, final String text) {
        String name = path.substring(path.lastIndexOf('/') + 1).replaceFirst("(?i)\\.dck$", "");
        final StringBuilder commander = new StringBuilder();
        String section = "";
        for (final String raw : text.split("\n")) {
            final String line = raw.trim();
            if (line.startsWith("[")) {
                // Hasta el final: Forge a veces escribe [Commander] detras de [Main].
                section = line.toLowerCase(Locale.ROOT);
            } else if ("[metadata]".equals(section) && line.regionMatches(true, 0, "Name=", 0, 5)) {
                name = line.substring(5).trim();
            } else if ("[commander]".equals(section) && !line.isEmpty()) {
                final int bar = line.indexOf('|');
                final String card = (bar < 0 ? line : line.substring(0, bar)).replaceFirst("^\\d+\\s+", "");
                commander.append(commander.length() == 0 ? "" : " + ").append(card);
            }
        }
        return new Entry(path, name, commander.toString());
    }

    private static String text(final ZipFile z, final ZipEntry e) throws IOException {
        final ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (InputStream in = z.getInputStream(e)) {
            final byte[] buffer = new byte[4096];
            int n;
            while ((n = in.read(buffer)) >= 0) {
                out.write(buffer, 0, n);
                if (out.size() > MAX_DECK_BYTES) {
                    throw new IOException("> 1 MB");
                }
            }
        }
        return new String(out.toByteArray(), StandardCharsets.UTF_8);
    }

    private static void writeIndex(final File zip, final List<Entry> entries) {
        final File idx = indexOf(zip);
        try (BufferedWriter w = new BufferedWriter(new OutputStreamWriter(
                new FileOutputStream(idx), StandardCharsets.UTF_8))) {
            // El tamanyo del zip delante: con otro, el indice no es de este.
            w.write(zip.length() + "\n");
            for (final Entry e : entries) {
                w.write(e.path + "\t" + e.name.replace('\t', ' ') + "\t" + e.commander.replace('\t', ' ') + "\n");
            }
        } catch (final IOException ex) {
            // Es un atajo: sin el, se vuelve a mirar el zip.
            idx.delete();
        }
    }

    private static List<Entry> readIndex(final File zip) {
        final List<Entry> out = new ArrayList<>();
        final File idx = indexOf(zip);
        if (!idx.isFile()) {
            return out;
        }
        try (BufferedReader r = new BufferedReader(new InputStreamReader(
                new FileInputStream(idx), StandardCharsets.UTF_8))) {
            if (!String.valueOf(zip.length()).equals(r.readLine())) {
                return out;
            }
            String line;
            while ((line = r.readLine()) != null) {
                final String[] p = line.split("\t", -1);
                if (p.length == 3) {
                    out.add(new Entry(p[0], p[1], p[2]));
                }
            }
        } catch (final IOException ex) {
            out.clear();
        }
        return out;
    }
}
