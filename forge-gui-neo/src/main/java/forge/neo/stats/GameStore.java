package forge.neo.stats;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

import com.google.gson.Gson;

/**
 * Where the games live: one small compressed file per game in {@code neo/stats/games}.
 *
 * <p>A file per game means that a crash or a damaged file costs one game at most, and that importing a backup is just
 * copying the files that are missing. Each is written to a temporary name and then renamed: a half-written game is
 * never read as a real one.
 */
public final class GameStore {

    public static final String EXTENSION = ".json.gz";
    private static final Gson GSON = new Gson();

    private static final ExecutorService WRITER = Executors.newSingleThreadExecutor(r -> {
        final Thread t = new Thread(r, "neo-stats-writer");
        t.setDaemon(true);
        t.setPriority(Thread.MIN_PRIORITY); // the game goes first
        return t;
    });

    private final File dir;

    public GameStore(final File dir) {
        this.dir = dir;
    }

    /** The player's own. {@code -Dneo.stats.dir} points it elsewhere (tests, screenshots). */
    public static GameStore mine() {
        final String forced = System.getProperty("neo.stats.dir");
        return new GameStore(forced != null ? new File(forced)
                // Not NeoLog.dir(): that one is worked out by hand and on Android there is nothing there.
                : new File(forge.localinstance.properties.ForgeConstants.USER_DIR,
                        "neo" + File.separator + "stats" + File.separator + "games"));
    }

    public File dir() {
        return dir;
    }

    /** Writes it in the background. Never throws: a game must not fail because of its statistics. */
    public void saveLater(final GameLog g) {
        WRITER.execute(() -> {
            try {
                final long t0 = System.nanoTime();
                save(g);
                System.out.println("[stats] game saved: " + g.result + ", " + g.deck.name + ", turn " + g.turns
                        + " (" + (System.nanoTime() - t0) / 1_000_000 + " ms, in the background)");
            } catch (final IOException | RuntimeException e) {
                System.err.println("[stats] could not save the game: " + e);
            }
        });
    }

    /** Waits for the pending games to reach the disk. Call it before reading, and on closing. */
    public static void flush() {
        try {
            WRITER.submit(() -> { }).get(10, TimeUnit.SECONDS);
        } catch (final InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (final java.util.concurrent.ExecutionException | java.util.concurrent.TimeoutException e) {
            System.err.println("[stats] waiting for the writer: " + e);
        }
    }

    public File save(final GameLog g) throws IOException {
        Files.createDirectories(dir.toPath());
        final String stamp = new SimpleDateFormat("yyyyMMdd-HHmmss", Locale.ROOT).format(new Date(g.start));
        final File dest = new File(dir, stamp + "-" + g.id + EXTENSION);
        final File tmp = new File(dir, dest.getName() + ".tmp");
        try (Writer w = new OutputStreamWriter(new GZIPOutputStream(new FileOutputStream(tmp)),
                StandardCharsets.UTF_8)) {
            GSON.toJson(g, w);
        }
        Files.move(tmp.toPath(), dest.toPath(), StandardCopyOption.REPLACE_EXISTING);
        return dest;
    }

    /** Every game that can be read, oldest first. Damaged files, or from a newer version, are skipped. */
    public List<GameLog> load() {
        final List<GameLog> out = new ArrayList<>();
        final File[] files = dir.listFiles((d, n) -> n.endsWith(EXTENSION));
        if (files == null) {
            return out;
        }
        int bad = 0;
        final java.util.Map<String, String> texts = new java.util.HashMap<>();
        for (final File f : files) {
            final GameLog g = read(f);
            if (g == null) {
                bad++;
            } else {
                shareTexts(g, texts);
                out.add(g);
            }
        }
        if (bad > 0) {
            System.err.println("[stats] " + bad + " file(s) could not be read and were skipped");
        }
        out.sort(Comparator.comparingLong(g -> g.start));
        return out;
    }

    /** The same few card names come thousands of times, each as a text of its own: one of each is enough. */
    private static void shareTexts(final GameLog g, final java.util.Map<String, String> texts) {
        for (final GameLog.Event e : g.events) {
            e.c = e.c == null ? null : texts.computeIfAbsent(e.c, k -> k);
            e.x = e.x == null ? null : texts.computeIfAbsent(e.x, k -> k);
        }
        if (g.events instanceof ArrayList<GameLog.Event> list) {
            list.trimToSize();
        }
    }

    static GameLog read(final File f) {
        try (Reader r = new InputStreamReader(new GZIPInputStream(new FileInputStream(f)), StandardCharsets.UTF_8)) {
            final GameLog g = GSON.fromJson(r, GameLog.class);
            if (g == null || g.v < 1 || g.v > GameLog.FORMAT || g.result == null || g.id == null
                    || g.deck == null || g.seats == null || g.events == null) {
                return null;
            }
            // An event kind this version does not know arrives as null.
            g.events.removeIf(e -> e == null || e.k == null);
            return g;
        } catch (final IOException | RuntimeException e) {
            return null;
        }
    }
}
