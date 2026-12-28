package forge.neo.pad;

import java.util.function.Consumer;
import java.util.function.Supplier;

import forge.neo.NeoSettings;
import javafx.application.Platform;
import javafx.geometry.Point2D;
import javafx.scene.input.KeyCode;
import javafx.scene.input.MouseButton;
import javafx.scene.robot.Robot;
import javafx.stage.Stage;
import javafx.stage.Window;

/**
 * El mando en el PC: mueve el puntero DE VERDAD, con el {@code Robot} de JavaFX.
 *
 * <p>De verdad y no uno pintado que dispare eventos nuestros: el hover, el
 * arrastre, los desplegables y los dialogos funcionan porque para JavaFX es el
 * raton. A cambio hay que tener cuidado con lo que hay fuera, y de ahi las tres
 * reglas:
 *
 * <ul>
 * <li><b>Apagado de fabrica</b> (Ajustes, atajos). Apagado no hay hilo ni se
 *     carga la libreria nativa.</li>
 * <li>Solo con NUESTRA ventana delante, y el puntero no sale de ella: si no, la
 *     palanca haria clic en el escritorio o en otro programa.</li>
 * <li>Al perder el foco se suelta lo apretado ({@link PadPointer#reset}).</li>
 * </ul>
 *
 * <p>Se lee en un hilo propio (SDL quiere que todo sea desde el mismo) y a JavaFX
 * solo se le molesta cuando hay algo que hacer y, diez veces por segundo, para
 * saber si la ventana sigue delante.
 */
public final class PadMouse {

    /**
     * Puesto mientras se carga la libreria nativa. Si al arrancar sigue puesto,
     * la ultima vez se llevo por delante el programa: se vuelve al teclado en vez
     * de cerrarse en cada arranque.
     */
    private static final String LOADING = "padLoading";

    private static final long ACTIVE_MS = 8;
    private static final long IDLE_MS = 200;

    private static Supplier<Stage> stage;
    private static Consumer<PadAction> gameActions;
    private static Supplier<PadReader> readers = JamepadReader::new;
    private static volatile Thread thread;
    private static volatile String connected;
    private static volatile boolean failed;

    private PadMouse() {
    }

    public static boolean enabled() {
        return PadSettings.enabled();
    }

    public static void setEnabled(final boolean on) {
        PadSettings.setEnabled(on);
        failed = false;
        sync();
    }

    /** El mando que hay conectado, o null. Solo se sabe con el modo encendido. */
    public static String connectedName() {
        return connected;
    }

    /** Si la libreria de mandos no ha podido cargarse en este sistema. */
    public static boolean failed() {
        return failed;
    }

    /**
     * Una vez por programa.
     *
     * @param window  la ventana de ahora (puede ser null)
     * @param actions los botones que son de la partida: pasar, deshacer, registro.
     *                Se llama en el hilo de JavaFX y lee la mesa del momento
     */
    public static void install(final Supplier<Stage> window, final Consumer<PadAction> actions) {
        install(window, actions, null);
    }

    public static void install(final Supplier<Stage> window, final Consumer<PadAction> actions,
                               final Supplier<PadReader> source) {
        stage = window;
        gameActions = actions;
        if (source != null) {
            readers = source;
        } else if (NeoSettings.getBool(LOADING, false)) {
            System.err.println("[mando] la ultima vez no termino de cargar: se vuelve al teclado");
            NeoSettings.setBool(LOADING, false);
            PadSettings.setEnabled(false);
        }
        sync();
    }

    private static synchronized void sync() {
        if (stage == null) {
            return;
        }
        if (enabled() && thread == null) {
            final Thread t = new Thread(PadMouse::loop, "neo-pad");
            t.setDaemon(true);
            thread = t;
            t.start();
        } else if (!enabled()) {
            // El hilo lo ve en su siguiente vuelta y cierra el mismo.
            thread = null;
        }
    }

    private static void loop() {
        // De uno en uno: apagar y encender deprisa no puede cerrar la libreria
        // con el hilo siguiente ya leyendo de ella.
        synchronized (LOOP) {
            if (thread == Thread.currentThread()) {
                run();
            }
        }
    }

    private static final Object LOOP = new Object();

    private static void run() {
        final Thread me = Thread.currentThread();
        PadReader reader = null;
        final Hand hand = new Hand();
        final PadPointer pointer = new PadPointer(hand);
        try {
            NeoSettings.setBool(LOADING, true);
            NeoSettings.save();
            reader = readers.get();
            final PadState state = new PadState();
            reader.read(state);
            NeoSettings.setBool(LOADING, false);
            NeoSettings.save();

            long last = System.nanoTime();
            while (thread == me) {
                final boolean there = reader.read(state);
                if (there != (connected != null)) {
                    final String name = there ? reader.name() : null;
                    connected = there ? name == null ? "?" : name : null;
                    System.out.println("[mando] " + (there ? "conectado: " + connected : "desconectado"));
                }
                final long now = System.nanoTime();
                final boolean active = there && hand.ready();
                if (active) {
                    pointer.update(state, (now - last) / 1e9, hand.height, PadSettings.speed());
                } else {
                    pointer.reset();
                }
                last = now;
                Thread.sleep(active ? ACTIVE_MS : IDLE_MS);
            }
        } catch (final InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (final Throwable e) {
            // Tambien UnsatisfiedLinkError: sin libreria para este sistema se
            // juega con el teclado, que es lo de siempre.
            failed = true;
            System.err.println("[mando] no disponible: " + e);
            NeoSettings.setBool(LOADING, false);
            NeoSettings.save();
        } finally {
            pointer.reset();
            connected = null;
            if (reader != null) {
                try {
                    reader.close();
                } catch (final Throwable e) {
                    System.err.println("[mando] al cerrar: " + e);
                }
            }
            synchronized (PadMouse.class) {
                if (thread == me) {
                    thread = null;
                }
            }
        }
    }

    /** La mano: lo que pide {@link PadPointer}, hecho en el hilo de JavaFX. */
    private static final class Hand implements PadPointer.Output {

        volatile double height = 1000;
        private double pendingX;
        private double pendingY;
        private boolean moving;

        /** Solo del hilo de JavaFX. */
        private Robot robot;
        private double x;
        private double y;
        private boolean placed;
        private boolean down;

        private static Window focused() {
            for (final Window w : Window.getWindows()) {
                if (w.isFocused()) {
                    return w;
                }
            }
            return null;
        }

        private volatile boolean front;
        private volatile boolean asking;
        private long asked;

        /** Si manda nuestra ventana. Lo pregunta a JavaFX y contesta lo ultimo que supo. */
        boolean ready() {
            final long now = System.nanoTime();
            if (!asking && now - asked > 100_000_000L) {
                asked = now;
                asking = true;
                Platform.runLater(() -> {
                    try {
                        final Stage s = stage.get();
                        front = s != null && s.isShowing() && !s.isIconified() && focused() != null;
                        if (s != null && s.getHeight() > 0) {
                            height = s.getHeight();
                        }
                    } finally {
                        asking = false;
                    }
                });
            }
            return front;
        }

        @Override
        public void move(final double dx, final double dy) {
            synchronized (this) {
                pendingX += dx;
                pendingY += dy;
                if (moving) {
                    return;
                }
                moving = true;
            }
            Platform.runLater(this::flush);
        }

        private void flush() {
            final double dx;
            final double dy;
            synchronized (this) {
                dx = pendingX;
                dy = pendingY;
                pendingX = pendingY = 0;
                moving = false;
            }
            final Stage s = stage.get();
            if (s == null || focused() == null) {
                return;
            }
            final Robot r = robot();
            final Point2D real = r.getMousePosition();
            // Si lo ha movido el raton de verdad, se sigue desde donde este. Las
            // fracciones son nuestras: Windows solo guarda pixeles enteros.
            if (!placed || Math.abs(real.getX() - x) > 2 || Math.abs(real.getY() - y) > 2) {
                x = real.getX();
                y = real.getY();
                placed = true;
            }
            x = clamp(x + dx, s.getX() + 1, s.getX() + s.getWidth() - 2);
            y = clamp(y + dy, s.getY() + 1, s.getY() + s.getHeight() - 2);
            r.mouseMove(x, y);
        }

        private static double clamp(final double v, final double min, final double max) {
            return Math.max(min, Math.min(v, Math.max(min, max)));
        }

        private Robot robot() {
            if (robot == null) {
                robot = new Robot();
            }
            return robot;
        }

        /** Solo si el puntero esta en una ventana nuestra: jamas un clic fuera. */
        private boolean inside() {
            if (focused() == null) {
                return false;
            }
            final Point2D p = robot().getMousePosition();
            for (final Window w : Window.getWindows()) {
                if (w.isShowing() && p.getX() >= w.getX() && p.getY() >= w.getY()
                        && p.getX() < w.getX() + w.getWidth() && p.getY() < w.getY() + w.getHeight()) {
                    return true;
                }
            }
            return false;
        }

        @Override
        public void press(final boolean on) {
            Platform.runLater(() -> {
                if (on && !down && inside()) {
                    down = true;
                    robot().mousePress(MouseButton.PRIMARY);
                } else if (!on && down) {
                    down = false;
                    robot().mouseRelease(MouseButton.PRIMARY);
                }
            });
        }

        @Override
        public void scroll(final int notches) {
            Platform.runLater(() -> {
                if (inside()) {
                    robot().mouseWheel(notches);
                }
            });
        }

        @Override
        public void hold(final boolean down) {
            Platform.runLater(() -> forge.neo.match.HoldPriority.hold(down && focused() != null));
        }

        @Override
        public void action(final PadAction action) {
            Platform.runLater(() -> {
                if (focused() == null) {
                    return;
                }
                switch (action) {
                    case READ:
                        if (inside()) {
                            robot().mouseClick(MouseButton.SECONDARY);
                        }
                        break;
                    case BACK:
                    case MENU:
                        // La tecla de verdad: ya cierra lo que toque en cada pantalla.
                        robot().keyType(KeyCode.ESCAPE);
                        break;
                    default:
                        if (gameActions != null) {
                            gameActions.accept(action);
                        }
                        break;
                }
            });
        }
    }
}
