package forge.neo.adventure;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3Graphics;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3Window;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3WindowListener;
import com.sun.glass.ui.Application;
import forge.neo.platform.NeoOs;
import javafx.application.Platform;
import javafx.stage.Window;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;

/**
 * <b>Cmd+Q en el mapa de la Aventura, en Mac</b> (29-12-2026): no hacia nada.
 *
 * <p>El proceso de la Aventura arranca JavaFX antes que libGDX (ver
 * {@link AdventureNeoMain}), y en Mac eso hace de JavaFX el duenyo del menu de
 * la aplicacion. Su "Salir" (Cmd+Q) no pasa por {@code terminate:}: llama
 * directamente al {@code handleQuitAction} de Glass, que en JavaFX 21 solo pide
 * cerrar las ventanas de JavaFX <i>visibles</i>
 * ({@code GlassStage.requestClosingAllWindows}). En el mapa no hay ninguna (la
 * nuestra, {@link NeoWindow}, esta escondida; el mapa es la ventana de GLFW), y
 * no pasaba nada. El boton rojo si funciona: GLFW avisa a libGDX, y libGDX al
 * oyente de la ventana que pone Forge en {@code GameLauncher}
 * ({@code closeRequested}: si {@code Forge.safeToClose}, {@code Forge.exit}).
 *
 * <p>Por eso se envuelve el que atiende los avisos de Glass: todo pasa tal cual
 * a JavaFX, y en el "Salir", si no hay ninguna ventana de JavaFX a la vista, se
 * hace lo mismo que el boton rojo, por el mismo camino (el oyente de Forge, en
 * el hilo de libGDX), y no una copia de lo que hace: si Forge cambia su boton
 * rojo, Cmd+Q cambia con el. Con un duelo o el editor delante es JavaFX quien
 * pide cerrar nuestra ventana, y eso ya cierra la Aventura (ver
 * {@link NeoWindow}): entonces no se manda nada mas, para no salir dos veces.
 *
 * <p>JavaFX va en el classpath (tambien en el .app de {@code mac/empaquetar.sh},
 * con {@code --main-jar}), asi que {@code com.sun.glass.ui} se usa sin
 * {@code --add-exports}. Si algo de esto falla, una linea en la salida y Cmd+Q
 * queda como estaba. En Windows y Linux no se arma. Lo comprueba
 * {@link AdventureMacCheck}; en un Mac, {@code -Dneo.adventure.selftest=cmdq}.
 */
public final class MacQuitMenu {

    /** {@code -Dneo.adventure.cmdq=false}: no armarlo (el control negativo de la autoprueba). */
    static final String PROPERTY = "neo.adventure.cmdq";

    private MacQuitMenu() {
    }

    /** Si se arma: solo en Mac, y no si se ha apagado con {@link #PROPERTY}. */
    static boolean wanted(final boolean mac, final String property) {
        return mac && !"false".equals(property);
    }

    /**
     * Lo que hace el "Salir" ademas de lo de JavaFX: con una ventana de JavaFX a
     * la vista, nada (JavaFX ya le pide cerrarse); sin ninguna, cerrar la
     * Aventura como su boton rojo.
     */
    static boolean closesForge(final boolean javaFxWindowShowing) {
        return !javaFxWindowShowing;
    }

    /** Despues de {@code Platform.startup}, desde cualquier hilo. Nunca lanza. */
    static void arm() {
        if (!wanted(NeoOs.MAC, System.getProperty(PROPERTY))) {
            if (NeoOs.MAC) {
                NeoDuelBridge.log("Cmd+Q en el mapa: apagado (" + PROPERTY + "=false)");
            }
            return;
        }
        try {
            Platform.runLater(MacQuitMenu::install);
        } catch (final RuntimeException e) {
            NeoDuelBridge.log("Cmd+Q en el mapa: no se ha podido armar (" + e + "); queda como estaba");
        }
    }

    /** En el hilo de JavaFX. */
    private static void install() {
        try {
            final String why = Glass.wrap();
            NeoDuelBridge.log("Cmd+Q en el mapa: " + (why == null ? "armado" : why + "; queda como estaba"));
        } catch (final Throwable e) {
            // LinkageError incluido: JavaFX en el module path sin com.sun.glass.ui exportado.
            NeoDuelBridge.log("Cmd+Q en el mapa: no se ha podido enganchar (" + e + "); queda como estaba");
        }
    }

    /**
     * Solo pruebas, en el hilo de JavaFX: lo mismo que hace el "Salir" del menu
     * de JavaFX ({@code MacApplication}): {@code handleQuitAction} del que
     * atienda ahora los avisos de Glass. Sin el arreglo armado, es el de JavaFX.
     * Devuelve false si no se ha podido.
     */
    static boolean pressQuitForTest() {
        try {
            return Glass.quit();
        } catch (final Throwable e) {
            NeoDuelBridge.log("Cmd+Q en el mapa: no se ha podido pedir el Salir (" + e + ")");
            return false;
        }
    }

    /**
     * Solo pruebas: si el envoltorio pasa a JavaFX todo lo que Glass le puede
     * decir. Devuelve lo que le falta, o null si nada.
     */
    static String missingForTest() {
        return Glass.missing();
    }

    /** En el hilo de JavaFX: si este "Salir" cierra la Aventura por su lado. Ante la duda, no. */
    private static boolean decide() {
        try {
            return closesForge(javaFxWindowShowing());
        } catch (final RuntimeException e) {
            NeoDuelBridge.log("Cmd+Q en el mapa: " + e);
            return false;
        }
    }

    private static boolean javaFxWindowShowing() {
        for (final Window w : Window.getWindows()) {
            if (w.isShowing()) {
                return true;
            }
        }
        return false;
    }

    /** En el hilo de libGDX: lo que hace el boton rojo del mapa. */
    private static void closeLikeRedButton() {
        try {
            if (!(Gdx.graphics instanceof Lwjgl3Graphics)) {
                NeoDuelBridge.log("Cmd+Q en el mapa: no es la ventana de libGDX de escritorio");
                return;
            }
            final Lwjgl3Window window = ((Lwjgl3Graphics) Gdx.graphics).getWindow();
            final Lwjgl3WindowListener listener = window.getWindowListener();
            NeoDuelBridge.log("Cmd+Q en el mapa: se cierra como con el boton rojo");
            // Como el aviso de cierre de libGDX (Lwjgl3Window): el oyente decide;
            // si dice que si, se cierra la ventana. El de Forge sale el solo y dice que no.
            if (listener == null || listener.closeRequested()) {
                window.closeWindow();
            }
        } catch (final RuntimeException e) {
            NeoDuelBridge.log("Cmd+Q en el mapa: al cerrar: " + e);
        }
    }

    /**
     * Lo que toca Glass, aparte: si {@code com.sun.glass.ui} no esta al alcance,
     * falla al cargar esta clase y no {@link MacQuitMenu}.
     */
    private static final class Glass extends Application.EventHandler {

        private final Application.EventHandler inner;

        private Glass(final Application.EventHandler inner) {
            this.inner = inner;
        }

        /** Devuelve null si queda puesto, o por que no. */
        static String wrap() {
            final Application app = Application.GetApplication();
            if (app == null) {
                return "sin aplicacion de Glass";
            }
            final Application.EventHandler now = app.getEventHandler();
            if (now == null) {
                return "Glass sin quien atienda sus avisos";
            }
            if (now instanceof Glass) {
                return null;
            }
            final String missing = missing();
            if (missing != null) {
                // Un JavaFX mas nuevo con avisos que no sabemos pasar: mejor no tocar.
                return "este JavaFX tiene avisos que no se pasarian: " + missing;
            }
            app.setEventHandler(new Glass(now));
            return null;
        }

        static boolean quit() {
            final Application app = Application.GetApplication();
            final Application.EventHandler h = app == null ? null : app.getEventHandler();
            if (h == null) {
                return false;
            }
            h.handleQuitAction(app, System.nanoTime());
            return true;
        }

        static String missing() {
            final StringBuilder sb = new StringBuilder();
            for (final Method m : Application.EventHandler.class.getDeclaredMethods()) {
                final int mod = m.getModifiers();
                if (Modifier.isStatic(mod) || Modifier.isPrivate(mod) || m.isSynthetic()) {
                    continue;
                }
                try {
                    Glass.class.getDeclaredMethod(m.getName(), m.getParameterTypes());
                } catch (final NoSuchMethodException e) {
                    sb.append(sb.length() == 0 ? "" : ", ").append(m.getName());
                }
            }
            return sb.length() == 0 ? null : sb.toString();
        }

        @Override
        public void handleQuitAction(final Application app, final long time) {
            // Antes de pasarlo: la ventana que JavaFX cierre ahora ya no contaria.
            final boolean forge = decide();
            inner.handleQuitAction(app, time);
            if (!forge) {
                return;
            }
            try {
                if (Gdx.app == null) {
                    NeoDuelBridge.log("Cmd+Q en el mapa: libGDX aun no ha arrancado");
                    return;
                }
                Gdx.app.postRunnable(MacQuitMenu::closeLikeRedButton);
            } catch (final RuntimeException e) {
                NeoDuelBridge.log("Cmd+Q en el mapa: " + e);
            }
        }

        @Override
        public void handleWillFinishLaunchingAction(final Application app, final long time) {
            inner.handleWillFinishLaunchingAction(app, time);
        }

        @Override
        public void handleDidFinishLaunchingAction(final Application app, final long time) {
            inner.handleDidFinishLaunchingAction(app, time);
        }

        @Override
        public void handleWillBecomeActiveAction(final Application app, final long time) {
            inner.handleWillBecomeActiveAction(app, time);
        }

        @Override
        public void handleDidBecomeActiveAction(final Application app, final long time) {
            inner.handleDidBecomeActiveAction(app, time);
        }

        @Override
        public void handleWillResignActiveAction(final Application app, final long time) {
            inner.handleWillResignActiveAction(app, time);
        }

        @Override
        public void handleDidResignActiveAction(final Application app, final long time) {
            inner.handleDidResignActiveAction(app, time);
        }

        @Override
        public void handleDidReceiveMemoryWarning(final Application app, final long time) {
            inner.handleDidReceiveMemoryWarning(app, time);
        }

        @Override
        public void handleWillHideAction(final Application app, final long time) {
            inner.handleWillHideAction(app, time);
        }

        @Override
        public void handleDidHideAction(final Application app, final long time) {
            inner.handleDidHideAction(app, time);
        }

        @Override
        public void handleWillUnhideAction(final Application app, final long time) {
            inner.handleWillUnhideAction(app, time);
        }

        @Override
        public void handleDidUnhideAction(final Application app, final long time) {
            inner.handleDidUnhideAction(app, time);
        }

        @Override
        public void handleOpenFilesAction(final Application app, final long time, final String[] files) {
            inner.handleOpenFilesAction(app, time, files);
        }

        @Override
        public boolean handleThemeChanged(final String themeName) {
            return inner.handleThemeChanged(themeName);
        }
    }
}
