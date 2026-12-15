package forge.neo.platform;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * EL VIGIA DE LA VENTANA CONGELADA.
 *
 * <p>Idea sacada del fork de un jugador (08-12-2026). Cuando la ventana se
 * queda congelada (el hilo de JavaFX no contesta) el registro no dice nada: el
 * que se ha parado es justo el hilo que escribiria. Y los informes de "se ha
 * quedado colgado" llegan sin una pista. Esto vive en un hilo propio y le
 * manda a JavaFX un latido cada segundo; si pasan {@link #stallSeconds()} sin
 * que lo conteste, escribe UNA vez por congelacion lo que estaba haciendo cada
 * hilo (con sus cerrojos: casi siempre es un hilo esperando a otro) en
 * {@code neo/freeze-N.log}, al lado de {@code neo.log}, rotando entre tres. Y
 * en el registro apunta cuando empieza y cuando vuelve.
 *
 * <p>No arregla ni corta nada. Lo que se aparta del fork:
 *
 * <ul>
 *   <li>Se arranca desde {@code NeoApp}, con JavaFX ya en marcha. Arrancado
 *       antes, o en un comprobador sin ventana, el latido no llegaria nunca y
 *       escribiria un volcado en cada ejecucion.</li>
 *   <li>Al cerrar se para en {@code NeoApp.stop()}. Con JavaFX cerrado
 *       {@code runLater} no lanza, simplemente no hace nada: el latido dejaria
 *       de llegar y, si el proceso tarda en morir, se apuntaria una
 *       congelacion que no ha pasado.</li>
 *   <li>Solo lo carga el escritorio: {@code java.lang.management} no existe en
 *       Android.</li>
 * </ul>
 *
 * <p>Ajuste {@link #SETTING}, encendido de fabrica: no se ve ni cambia nada
 * mientras la ventana va bien. {@code -Dneo.freeze.seconds=N} cambia el
 * umbral; {@code -Dneo.freeze.test=S} congela el hilo de JavaFX S segundos
 * (a los 10 de arrancar) para ver que se escribe.
 */
public final class FreezeWatch {

    /** Escribir el volcado si la ventana se congela. Encendido de fabrica. */
    public static final String SETTING = "freezeReport";

    private static final int FILES = 3;

    private FreezeWatch() {
    }

    private static final AtomicBoolean started = new AtomicBoolean();
    private static final AtomicBoolean pending = new AtomicBoolean();
    private static volatile long heartbeat = System.nanoTime();
    private static volatile boolean frozen;
    private static volatile long frozenSince;
    private static int slot;
    private static ScheduledExecutorService timer;

    static long stallSeconds() {
        return Math.max(2L, Long.getLong("neo.freeze.seconds", 8L));
    }

    /** Arranca el vigia. Desde el hilo de JavaFX y solo una vez; las siguientes no hacen nada. */
    public static synchronized void start() {
        if (!forge.neo.NeoSettings.getBool(SETTING, true) || !started.compareAndSet(false, true)) {
            return;
        }
        heartbeat = System.nanoTime();
        timer = Executors.newSingleThreadScheduledExecutor(r -> {
            final Thread t = new Thread(r, "neo-freeze-watch");
            t.setDaemon(true);
            return t;
        });
        timer.scheduleWithFixedDelay(FreezeWatch::tick, 1, 1, TimeUnit.SECONDS);

        final Long test = Long.getLong("neo.freeze.test");
        if (test != null) {
            final javafx.animation.PauseTransition later =
                    new javafx.animation.PauseTransition(javafx.util.Duration.seconds(10));
            later.setOnFinished(e -> {
                System.out.println("[neo] freeze test: blocking the UI thread for " + test + " s");
                try {
                    Thread.sleep(test * 1000L);
                } catch (final InterruptedException ex) {
                    Thread.currentThread().interrupt();
                }
            });
            later.play();
        }
    }

    /** Lo apaga en caliente (el ajuste, o JavaFX cerrado). {@link #start()} lo vuelve a poner. */
    public static synchronized void stop() {
        final ScheduledExecutorService t = timer;
        timer = null;
        if (t != null) {
            t.shutdownNow();
        }
        frozen = false;
        pending.set(false);
        started.set(false);
    }

    private static void tick() {
        final long now = System.nanoTime();
        final long silent = now - heartbeat;
        if (!frozen && silent > TimeUnit.SECONDS.toNanos(stallSeconds())) {
            frozen = true;
            frozenSince = heartbeat;
            report(TimeUnit.NANOSECONDS.toSeconds(silent));
        }
        if (pending.compareAndSet(false, true)) {
            try {
                javafx.application.Platform.runLater(() -> {
                    final long beat = System.nanoTime();
                    if (frozen) {
                        frozen = false;
                        System.out.println("[neo] the window is responding again after "
                                + TimeUnit.NANOSECONDS.toSeconds(beat - frozenSince) + " s");
                    }
                    heartbeat = beat;
                    pending.set(false);
                });
            } catch (final IllegalStateException closed) {
                // JavaFX sin arrancar (no deberia pasar: se arranca desde
                // NeoApp). Cerrado no lanza: eso lo para NeoApp.stop().
                stop();
            }
        }
    }

    private static void report(final long seconds) {
        try {
            final File dir = forge.neo.NeoLog.dir();
            dir.mkdirs();
            final File out = new File(dir, "freeze-" + (slot++ % FILES + 1) + ".log");
            final StringBuilder text = new StringBuilder(64 * 1024);
            text.append(java.util.Objects.toString(forge.neo.NeoVersion.label(), "Neo Forge"))
                    .append(" - the window stopped responding ").append(seconds).append(" s ago - ")
                    .append(java.time.LocalDateTime.now().withNano(0)).append("\n\n");
            for (final java.lang.management.ThreadInfo info : java.lang.management.ManagementFactory
                    .getThreadMXBean().dumpAllThreads(true, true)) {
                text.append('"').append(info.getThreadName()).append("\" ")
                        .append(info.getThreadState());
                if (info.getLockName() != null) {
                    text.append(" on ").append(info.getLockName());
                    if (info.getLockOwnerName() != null) {
                        text.append(" held by \"").append(info.getLockOwnerName()).append('"');
                    }
                }
                text.append('\n');
                for (final StackTraceElement frame : info.getStackTrace()) {
                    text.append("    at ").append(frame).append('\n');
                }
                text.append('\n');
            }
            Files.writeString(out.toPath(), text, StandardCharsets.UTF_8);
            System.out.println("[neo] the window has not responded for " + seconds
                    + " s; what each thread was doing is in " + out.getAbsolutePath());
        } catch (final Exception | LinkageError e) {
            // Un vigia que revienta no puede empeorar un cuelgue.
            System.err.println("[neo] FreezeWatch: " + e);
        }
    }
}
