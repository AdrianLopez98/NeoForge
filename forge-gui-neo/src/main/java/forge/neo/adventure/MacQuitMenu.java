package forge.neo.adventure;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3Graphics;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3Window;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3WindowListener;
import com.sun.glass.ui.Application;
import com.sun.glass.ui.Menu;
import com.sun.glass.ui.MenuItem;
import forge.neo.platform.NeoOs;
import javafx.application.Platform;
import javafx.stage.Stage;
import javafx.stage.StageStyle;
import javafx.stage.Window;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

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
 * <p><b>Y el menu tiene que existir</b> (revision, 29-12-2026). Glass no crea
 * el menu de la aplicacion (el de "Salir") al arrancar: lo crea
 * {@code GlassSystemMenu.createMenuBar} ({@code Application.createMenuBar} y
 * {@code MacApplication.installDefaultMenus} -&gt; {@code installAppleMenu}),
 * y a ese solo lo llama {@code WindowStage.init}, la primera vez que se ensenya
 * una ventana de JavaFX. En este proceso la unica es la de {@link NeoWindow}, y
 * no sale hasta el primer duelo o el editor: con un mapa recien abierto no hay
 * menu y Cmd+Q no llega a nadie, con envoltorio o sin el. En una Aventura que
 * ya habia abierto el editor si estaba: "Apple, java", con "Hide java, Hide
 * Others, Show All, -, Quit java". Por eso, al armarlo, se ensenya y se
 * esconde en el acto una ventana de usar y tirar ({@link #primeMenu}): de 1x1,
 * transparente, fuera de la pantalla, y antes de que exista la ventana de GLFW
 * ({@link AdventureNeoMain} espera a que este armado antes de arrancar el
 * Adventure). Se esconde enseguida porque un gestor de ventanas en mosaico
 * (Amethyst y parecidos) la colocaria como una ventana mas y moveria las otras.
 *
 * <p>Que el menu se queda al esconderla, segun javafx-graphics 21.0.5 (javap)
 * y las fuentes de jfx21u: el {@code GlassSystemMenu} es uno por toolkit
 * (campo {@code systemMenu} de {@code QuantumToolkit}, que se lo pasa a cada
 * {@code WindowStage.init}), y {@code createMenuBar} solo crea la barra si su
 * campo {@code glassSystemMenuBar} es null: la misma barra para todas las
 * ventanas, guardada en Java. {@code WindowStage.init} hace
 * {@code platformWindow.setMenuBar(barra)}, que en Mac es
 * {@code MacWindow._setMenubar} -&gt; {@code [NSApp setMainMenu:]}
 * (GlassWindow.m). Lo unico mas que toca {@code setMainMenu} es
 * {@code windowDidBecomeKey} de una ventana de Glass (la misma barra otra
 * vez); cerrar o esconder una ventana ({@code MacWindow._close},
 * {@code WindowStage.setVisible(false)}) no lo toca. El menu de la aplicacion
 * en si vive en {@code MacApplication.appleMenu}. Esto hay que confirmarlo en
 * un Mac de verdad: la linea "menu de JavaFX" de la salida y los menus que
 * ensenya macOS (ver {@code -Dneo.adventure.selftest=cmdq}).
 *
 * <p>JavaFX va en el classpath (tambien en el .app de {@code mac/empaquetar.sh},
 * con {@code --main-jar}), asi que {@code com.sun.glass.ui} se usa sin
 * {@code --add-exports}. Si algo de esto falla, una linea en la salida y Cmd+Q
 * queda como estaba. En Windows y Linux no se arma (ni se carga nada de Glass).
 * Lo comprueba {@link AdventureMacCheck}; en un Mac,
 * {@code -Dneo.adventure.selftest=cmdq}.
 */
public final class MacQuitMenu {

    /** {@code -Dneo.adventure.cmdq=false}: no armarlo (el control negativo de la autoprueba). */
    static final String PROPERTY = "neo.adventure.cmdq";

    /**
     * Lo mas que espera el arranque a que este armado. Es un momento en el hilo
     * de JavaFX; si se pasa, el Adventure arranca igual (y quiza sin menu).
     */
    private static final long ARM_WAIT_MS = 3000;

    /** El modificador Cmd de Glass ({@code KeyEvent.MODIFIER_COMMAND}; constante, no carga Glass). */
    private static final int COMMAND = com.sun.glass.events.KeyEvent.MODIFIER_COMMAND;

    private MacQuitMenu() {
    }

    /**
     * El "Salir" del menu de JavaFX se reconoce por su atajo, Cmd+Q
     * ({@code MacApplication.installAppleMenu} lo crea con la tecla 'q' y el
     * modificador Cmd), no por su titulo, que lleva el nombre de la aplicacion.
     */
    static boolean isQuitShortcut(final int key, final int modifiers) {
        return key == 'q' && (modifiers & COMMAND) != 0;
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

    /**
     * Despues de {@code Platform.startup} y de {@code Platform.setImplicitExit(false)},
     * y antes de arrancar el Adventure: espera (como mucho {@link #ARM_WAIT_MS})
     * a que el menu este hecho, para que la ventana de usar y tirar salga antes
     * que la de GLFW. Desde cualquier hilo. Nunca lanza.
     */
    static void arm() {
        if (!wanted(NeoOs.MAC, System.getProperty(PROPERTY))) {
            if (NeoOs.MAC) {
                NeoDuelBridge.log("Cmd+Q en el mapa: apagado (" + PROPERTY + "=false)");
            }
            return;
        }
        try {
            if (Platform.isFxApplicationThread()) {
                install();
                return;
            }
            final CountDownLatch done = new CountDownLatch(1);
            Platform.runLater(() -> {
                try {
                    install();
                } finally {
                    done.countDown();
                }
            });
            if (!done.await(ARM_WAIT_MS, TimeUnit.MILLISECONDS)) {
                NeoDuelBridge.log("Cmd+Q en el mapa: JavaFX no lo ha armado en " + ARM_WAIT_MS
                        + " ms; el Adventure arranca igual");
            }
        } catch (final InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (final RuntimeException e) {
            NeoDuelBridge.log("Cmd+Q en el mapa: no se ha podido armar (" + e + "); queda como estaba");
        }
    }

    /** En el hilo de JavaFX. */
    private static void install() {
        try {
            primeMenu();
        } catch (final RuntimeException e) {
            NeoDuelBridge.log("Cmd+Q en el mapa: no se ha podido crear el menu de JavaFX (" + e + ")");
        }
        try {
            final String why = Glass.wrap();
            NeoDuelBridge.log("Cmd+Q en el mapa: " + (why == null ? "armado" : why + "; queda como estaba"));
        } catch (final Throwable e) {
            // LinkageError incluido: JavaFX en el module path sin com.sun.glass.ui exportado.
            NeoDuelBridge.log("Cmd+Q en el mapa: no se ha podido enganchar (" + e + "); queda como estaba");
            return;
        }
        try {
            NeoDuelBridge.log("Cmd+Q en el mapa: menu de JavaFX: " + Glass.describeAppleMenu());
        } catch (final Throwable e) {
            NeoDuelBridge.log("Cmd+Q en el mapa: menu de JavaFX: no se ha podido mirar (" + e + ")");
        }
    }

    /**
     * En el hilo de JavaFX: ensenya y esconde en el acto una ventana invisible,
     * para que {@code WindowStage.init} cree el menu de la aplicacion (ver la
     * cabecera). Sin {@code setImplicitExit(false)} no se hace: esconder la
     * unica ventana de JavaFX la apagaria entera. JavaFX no deja crear una
     * ventana que no coja el foco: lo coge un instante, cuando aun no hay
     * ninguna otra ventana de la Aventura a la que quitarselo.
     */
    private static void primeMenu() {
        if (Platform.isImplicitExit()) {
            NeoDuelBridge.log("Cmd+Q en el mapa: JavaFX se apagaria al esconder la ventana; sin menu");
            return;
        }
        final Stage stage = new Stage(StageStyle.TRANSPARENT);
        stage.setTitle("");
        stage.setOpacity(0);
        stage.setWidth(1);
        stage.setHeight(1);
        stage.setX(-10000);
        stage.setY(-10000);
        try {
            stage.show();
        } finally {
            stage.hide();
        }
    }

    /**
     * Solo pruebas, en el hilo de JavaFX: el titulo del "Salir" del menu de
     * JavaFX, o null si no hay menu (Cmd+Q no haria nada). Lanza si hay menu y
     * no tiene "Salir".
     */
    static String quitItemTitleForTest() throws ReflectiveOperationException {
        return Glass.quitTitle();
    }

    /**
     * Solo pruebas, en el hilo de JavaFX: pulsa el "Salir" del menu de JavaFX
     * como lo pulsa macOS, llamando al {@code action()} de su callback
     * ({@code MacApplication$4}, que pide {@code getEventHandler().handleQuitAction}).
     * Sin el arreglo armado, ese es el de JavaFX. Lanza si no hay "Salir".
     */
    static void pressQuitForTest() throws ReflectiveOperationException {
        Glass.pressQuit();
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
            // setEventHandler le vuelve a mandar al nuevo los ficheros con los que se
            // abrio la aplicacion (handleOpenFilesAction): aqui no hay ninguno, y si
            // los hubiera iria a JavaFX como siempre. Inofensivo.
            app.setEventHandler(new Glass(now));
            return null;
        }

        /**
         * El menu de la aplicacion de Glass, o null si aun no lo hay.
         * {@code getAppleMenu} es publico, pero de {@code MacApplication}, que no
         * lo es: por reflexion, con {@code setAccessible}.
         */
        static Menu appleMenu() throws ReflectiveOperationException {
            final Application app = Application.GetApplication();
            if (app == null) {
                return null;
            }
            final Method m = app.getClass().getMethod("getAppleMenu");
            m.setAccessible(true);
            return (Menu) m.invoke(app);
        }

        static String describeAppleMenu() throws ReflectiveOperationException {
            final Menu menu = appleMenu();
            if (menu == null) {
                return "NO hay (Cmd+Q no haria nada)";
            }
            final StringBuilder sb = new StringBuilder();
            for (final Object o : menu.getItems()) {
                sb.append(sb.length() == 0 ? "" : ", ");
                if (o instanceof MenuItem) {
                    sb.append(o == MenuItem.Separator ? "-" : ((MenuItem) o).getTitle());
                } else if (o instanceof Menu) {
                    sb.append(((Menu) o).getTitle());
                }
            }
            return "si (" + sb + ")";
        }

        /** El "Salir" (el de Cmd+Q), o null si no hay menu. Lanza si hay menu sin "Salir". */
        static MenuItem quitItem() throws ReflectiveOperationException {
            final Menu menu = appleMenu();
            if (menu == null) {
                return null;
            }
            for (final Object o : menu.getItems()) {
                if (o instanceof MenuItem && o != MenuItem.Separator) {
                    final MenuItem item = (MenuItem) o;
                    if (isQuitShortcut(item.getShortcutKey(), item.getShortcutModifiers())) {
                        return item;
                    }
                }
            }
            throw new IllegalStateException("el menu de JavaFX no tiene Salir: " + describeAppleMenu());
        }

        static String quitTitle() throws ReflectiveOperationException {
            final MenuItem item = quitItem();
            return item == null ? null : item.getTitle();
        }

        static void pressQuit() throws ReflectiveOperationException {
            final MenuItem item = quitItem();
            if (item == null || item.getCallback() == null) {
                throw new IllegalStateException("no hay Salir que pulsar");
            }
            item.getCallback().action();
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
