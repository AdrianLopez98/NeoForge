package forge.neo.adventure;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3Graphics;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3Window;
import com.badlogic.gdx.files.FileHandle;
import com.badlogic.gdx.graphics.Pixmap;
import forge.neo.platform.NeoOs;

/**
 * que el Adventure salga EN LA PANTALLA DE NEOFORGE y no en una
 * ventanita suya.
 *
 * <p>El menu de NeoForge pasa donde esta su ventana ({@code neo.adventure.bounds},
 * en unidades de GLFW: {@link WindowUnits}) y aqui se coloca la del Adventure exactamente encima,
 * con el mismo tamanyo, el titulo "NeoForge" y nuestro icono. NeoForge se queda
 * detras: al cerrar el Adventure sigue ahi, sin haberse minimizado.
 *
 * <p>Cuando la ventana ya esta en su sitio escribe {@link #READY} en la salida:
 * es lo que espera el menu para dejar de decir "abriendo".
 */
final class WindowPlacement {

    static final String READY = "[aventura] ventana del Adventure en su sitio";

    private WindowPlacement() {
    }

    /**
     * Los argumentos width=/height= que entiende el lanzador del Adventure; en
     * Mac, tambien landscape (ver WindowFit.withLandscape).
     */
    static String[] launcherArgs(final String[] args) {
        final boolean mac = forge.neo.platform.NeoOs.MAC;
        final int[] b = bounds();
        if (b == null) {
            return WindowFit.withLandscape(args, mac);
        }
        final String[] out = new String[args.length + 2];
        System.arraycopy(args, 0, out, 0, args.length);
        out[args.length] = "width=" + b[2];
        out[args.length + 1] = "height=" + b[3];
        return WindowFit.withLandscape(out, mac);
    }

    /** Se ejecuta en el primer fotograma del bucle de libGDX. */
    static void arm() {
        final Thread t = new Thread(() -> {
            while (Gdx.app == null) {
                try {
                    Thread.sleep(20);
                } catch (final InterruptedException e) {
                    return;
                }
            }
            Gdx.app.postRunnable(WindowPlacement::place);
        }, "neo-adventure-window");
        t.setDaemon(true);
        t.start();
    }

    private static void place() {
        // Mac: sin dibujar mientras la ventana esta oculta o cambiando. Ver RenderGuard.
        RenderGuard.install();
        // Corre en el hilo de libGDX, primer fotograma: GdxWait lo necesita.
        GdxWait.rememberGdxThread();
        // Antes de que nadie pida un diseno: el libro de misiones (Q) cerraba
        // el Adventure en espanyol. Ver UiFileClash.
        UiFileClash.apply();
        // La cruceta del mando en los dialogos de Forge. Ver PadDialogs.
        PadDialogs.install();
        try {
            if (!(Gdx.graphics instanceof Lwjgl3Graphics)) {
                return;
            }
            final Lwjgl3Graphics g = (Lwjgl3Graphics) Gdx.graphics;
            final Lwjgl3Window window = g.getWindow();
            g.setTitle("NeoForge");
            setIcon(window);
            final boolean full = fullscreen() || g.isFullscreen();
            if (full && NeoOs.MAC) {
                // En Mac, nada de sin bordes: esa ventana empieza debajo de la
                // barra de menus y se sale por abajo, tapada por el Dock (sh4ka,
                // GitHub #23; Forge tampoco lo ofrece alli, ver GameLauncher).
                // Si la pantalla completa la trae NeoForge, sale maximizada; si es
                // el ajuste del propio Adventure, como la abrio su lanzador.
                if (!g.isFullscreen()) {
                    g.setResizable(true);
                    maximizeOnShow = true;
                }
            } else if (full) {
                // Pantalla completa: antes se forzaba SIEMPRE la ventana con
                // setWindowedMode ("solo se abre en ventana aunque marque
                // pantalla completa", reportado el 19-09-2026). Y SIN BORDES,
                // no exclusiva: ver enterBorderless. Antes, al monitor de nuestra
                // ventana: cubre aquel en el que este (con dos, salia en el principal).
                final int[] at = bounds();
                if (at != null && !g.isFullscreen()) {
                    window.setPosition(at[0], at[1]);
                }
                enterBorderless(g, window);
            } else {
                final int[] b = bounds();
                if (b != null) {
                    g.setResizable(true);
                    g.setWindowedMode(b[2], b[3]);
                    window.setPosition(b[0], b[1]);
                    if (Boolean.getBoolean("neo.adventure.maximized")) {
                        window.maximizeWindow();
                    }
                }
            }
            // Oculta mientras carga: la portada de Forge no se ensenya. Se
            // muestra cuando el Adventure ya esta en su primera pantalla.
            window.setVisible(false);
        } catch (final Throwable e) {
            NeoDuelBridge.log("no se pudo colocar la ventana: " + e);
        }
        final long t0 = System.currentTimeMillis();
        waitForAdventure(t0);
    }

    /** Cada fotograma, hasta que el Adventure tenga escena; entonces se ensenya. */
    private static void waitForAdventure(final long t0) {
        final boolean ready = forge.Forge.getCurrentScene() != null;
        if (!ready && System.currentTimeMillis() - t0 < 120_000) {
            Gdx.app.postRunnable(() -> waitForAdventure(t0));
            return;
        }
        // La palanca en los menus de Forge: ya existen sus oyentes. Ver MenuPointer.
        MenuPointer.install();
        try {
            final Lwjgl3Window window = ((Lwjgl3Graphics) Gdx.graphics).getWindow();
            window.setVisible(true);
            if (maximizeOnShow) {
                // Ya a la vista: oculta, en Mac no se maximiza.
                window.maximizeWindow();
            }
            window.focusWindow();
        } catch (final Throwable e) {
            NeoDuelBridge.log("no se pudo ensenyar la ventana: " + e);
        }
        // En Mac, que siga a su ventana: ver WindowFollow.
        WindowFollow.arm();
        // Ensenyarla y maximizarla es el mismo cambio que al volver de un duelo:
        // sin dibujar hasta que se asiente. Ver RenderGuard.
        RenderGuard.pause();
        RenderGuard.resumeWhenSettled();
        System.out.println(READY);
    }

    private static void setIcon(final Lwjgl3Window window) {
        try {
            final Pixmap[] icons = new Pixmap[3];
            final String[] sizes = {"16", "32", "64"};
            for (int i = 0; i < sizes.length; i++) {
                final FileHandle f = Gdx.files.classpath("forge/neo/logo/logo-" + sizes[i] + ".png");
                icons[i] = new Pixmap(f);
            }
            window.setIcon(icons);
            for (final Pixmap p : icons) {
                p.dispose();
            }
        } catch (final Throwable e) {
            NeoDuelBridge.log("sin icono de NeoForge: " + e);
        }
    }

    /** La ventana del Adventure esta ahora en pantalla completa SIN BORDES. */
    static volatile boolean borderless;

    /** Solo Mac: maximizarla al ensenyarla (ver {@link #place}). En el hilo de libGDX. */
    private static boolean maximizeOnShow;

    /**
     * Pantalla completa SIN BORDES: una ventana sin marco del tamanyo del
     * monitor. Se ve igual que la exclusiva, pero no cambia el modo del monitor.
     *
     * <p>La exclusiva lo cambia, y al alternar con nuestra ventana de JavaFX (el
     * duelo, el editor) Direct3D pierde el dispositivo: JavaFX deja de pintar
     * para siempre ({@code D3DTexture ... getResource() is null} en bucle) y los
     * clicks "no hacen nada" (19-09-2026, al pasar una carta a autovender).
     *
     * <p>Si el lanzador de Forge ya la abrio en exclusiva (su ajuste), aqui se
     * pasa a sin bordes: un solo cambio de modo, al arrancar y antes de que haya
     * ninguna ventana nuestra. Evitarlo del todo exigiria tocar su ajuste ANTES
     * de su lanzador, y no hay hueco: {@code GameLauncher} prepara las rutas de
     * Forge y lo lee en el mismo metodo — leer {@code Config} antes rompe el
     * arranque ({@code NoClassDefFoundError: ForgeConstants}, probado).
     * En el hilo de libGDX.
     */
    static void enterBorderless(final Lwjgl3Graphics g, final Lwjgl3Window window) {
        final com.badlogic.gdx.Graphics.Monitor m = g.getMonitor();
        final com.badlogic.gdx.Graphics.DisplayMode dm = g.getDisplayMode(m);
        NeoDuelBridge.log("sin bordes: ventana " + g.getWidth() + "x" + g.getHeight()
                + (g.isFullscreen() ? " (exclusiva)" : "") + " -> " + dm.width + "x" + dm.height
                + "; escala de Forge calculada para " + forgeScaleHeight());
        if (g.isFullscreen()) {
            g.setWindowedMode(dm.width, dm.height);
        }
        g.setUndecorated(true);
        g.setWindowedMode(dm.width, dm.height);
        window.setPosition(m.virtualX, m.virtualY);
        borderless = true;
    }

    /** El alto con el que Forge fijo la escala de su interfaz (Utils.SCREEN_HEIGHT), para el registro. */
    private static String forgeScaleHeight() {
        try {
            final java.lang.reflect.Field f = forge.util.Utils.class.getDeclaredField("SCREEN_HEIGHT");
            f.setAccessible(true);
            return String.valueOf(f.getFloat(null));
        } catch (final Throwable e) {
            return "?";
        }
    }

    /** Vuelve a ventana con marco. En el hilo de libGDX. */
    static void leaveBorderless(final Lwjgl3Graphics g) {
        g.setUndecorated(false);
        borderless = false;
    }

    /**
     * Pantalla completa si la pide el ajuste del propio Adventure o si NeoForge
     * lo estaba al abrirlo: la ventana del Adventure sustituye a la de NeoForge,
     * y tiene que llegar igual que estaba.
     */
    static boolean fullscreen() {
        if (Boolean.getBoolean("neo.adventure.fullscreen")) {
            return true;
        }
        try {
            return forge.adventure.util.Config.instance().getSettingData().fullScreen;
        } catch (final Throwable e) {
            return false;
        }
    }

    /** x, y, ancho, alto en unidades de GLFW (ver WindowUnits), o null si no se paso. */
    private static int[] bounds() {
        final String s = System.getProperty("neo.adventure.bounds");
        if (s == null) {
            return null;
        }
        try {
            final String[] p = s.split(",");
            return new int[] {Integer.parseInt(p[0]), Integer.parseInt(p[1]),
                    Integer.parseInt(p[2]), Integer.parseInt(p[3])};
        } catch (final RuntimeException e) {
            return null;
        }
    }
}
