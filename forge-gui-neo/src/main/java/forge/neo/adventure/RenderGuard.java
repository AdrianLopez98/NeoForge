package forge.neo.adventure;

import com.badlogic.gdx.ApplicationListener;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3Graphics;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3Window;
import org.lwjgl.glfw.GLFW;

import java.lang.reflect.Field;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Mac: el Adventure no dibuja mientras su ventana esta oculta o cambiando.
 *
 * <p><b>El fallo.</b> 28-12-2026, MacBook Pro M2 Pro con macOS 27.2.1, tras
 * dos horas y media jugando: al volver de un duelo al mapa, el proceso del
 * Adventure se cerro de golpe (SIGSEGV, sin excepcion de Java) en
 * {@code AppleMetalOpenGLRenderer GLDTextureRec::getTextureResource} &lt;-
 * {@code gldClearFramebufferData} &lt;- {@code glClear} &lt;-
 * {@code org.lwjgl.opengl.GL11C.glClear} &lt;- {@code Lwjgl3Window.update()}
 * (con {@code Forge.render} metido dentro por el JIT), en el hilo "main" de libGDX.
 *
 * <p><b>Por que.</b> En Mac Forge usa {@code useGlfwAsync()}: libGDX dibuja en
 * su hilo y AppKit lleva la ventana en el hilo principal (que aqui es el de
 * JavaFX). Durante el duelo y el editor la ventana del Adventure esta OCULTA
 * ({@link NeoWindow#show}), pero libGDX sigue dibujando en ella; al volver
 * ({@link NeoWindow#giveBack}) se ensenya, se maximiza o se redimensiona, y un
 * gestor de ventanas en mosaico (Amethyst) la vuelve a redimensionar (en el
 * registro, 1280x1317 y luego 2560x1317 en cada vuelta). Cada cambio hace que
 * macOS rehaga la superficie de la ventana en el hilo principal mientras el
 * hilo de libGDX esta dibujando en ella: de vez en cuando, el cierre.
 *
 * <p><b>Por que no basta {@code setContinuousRendering(false)}.</b> En libGDX
 * 1.14.2 {@code Lwjgl3Window.update()} dibuja un fotograma si en esa vuelta se
 * ejecuto alguna tarea de {@code postRunnable}, si el dibujo es continuo o si
 * se pidio con {@code requestRendering}; y al redimensionarse la ventana
 * ({@code asyncResized}) llama en el acto a {@code resize}, {@code render} y
 * {@code glfwSwapBuffers}. O sea, se dibuja aunque no se pida. Lo unico que lo
 * para es que el {@code render()} del oyente no haga nada.
 *
 * <p><b>Que se hace.</b> Mientras dura la pausa, el oyente de la ventana
 * ({@code Lwjgl3Window.listener}, que es {@code forge.Forge}) se cambia por un
 * envoltorio ({@link Wrapper}): {@code create/resize/pause/resume/dispose}
 * pasan siempre a Forge, {@code render()} no. Se pausa al ocultar la ventana (y
 * al ensenyarla por primera vez) y se reanuda cuando lleva 500 ms visible y con
 * el mismo tamanyo ({@link Settle}); como mucho, a los 5 s pase lo que pase.
 * Pausado, el mapa no avanza (ni animaciones ni enemigos), pero las tareas que
 * se le mandan al hilo de libGDX se siguen ejecutando: de ahi depende la vuelta
 * del duelo.
 *
 * <p><b>Solo durante la pausa.</b> El envoltorio no se deja puesto: Forge hace
 * {@code ((Forge) Gdx.app.getApplicationListener())} en {@code ImageCache}, y con
 * el envoltorio eso es un {@code ClassCastException}. Se pone al pausar y Forge
 * vuelve a su sitio al EMPEZAR el primer fotograma tras reanudar, antes de que
 * Forge dibuje nada: en ese fotograma ya lo ve todo el mundo. Mientras tanto el
 * Adventure esta oculto o recien ensenyado, y esas llamadas salen de pantallas
 * (ajustes, cambio de modo) que alli no se pueden abrir.
 *
 * <p>Solo Mac: en Windows y Linux nada de esto se instala. El campo
 * {@code listener} es {@code final}: se escribe por reflexion, que en JDK 17 se
 * permite en una clase normal del classpath.
 */
final class RenderGuard {

    /** Visible y con el mismo tamanyo durante esto: ya se puede dibujar. */
    static final long STABLE_MS = 500;
    /** Y si no se asienta, se reanuda igual pasado esto: nunca se queda sin dibujar. */
    static final long CAP_MS = 5000;

    /** Fotogramas que no se dibujaron por la pausa (para las pruebas). */
    static volatile long skipped;
    /**
     * Veces que se reanudo el dibujo: el primer fotograma tras cada pausa, que
     * el envoltorio pasa a Forge y en el que se retira (para las pruebas).
     */
    static volatile long resumes;

    private static volatile boolean paused;
    /**
     * Ya se pidio salir desde nuestra ventana ({@link #resumeForExit}): no se
     * vuelve a pausar nunca (29-12-2026). La despedida de Forge
     * ({@code ClosingScreen}) solo avanza dibujando; si despues de pedir el
     * cierre llegaba otro {@link NeoWindow#show} (otra pantalla nuestra), su
     * pausa la congelaba otra vez y el Adventure no se cerraba. No se quita:
     * {@code Forge.exit(true)} no pregunta, y tras el el proceso se acaba.
     */
    private static volatile boolean closing;
    private static volatile Wrapper guard;
    private static Field field;
    private static Lwjgl3Window window;
    private static Thread gdxThread;
    /** Cada pausa y cada espera la cambian: un vigilante viejo deja de mirar. */
    private static final AtomicInteger GENERATION = new AtomicInteger();

    private RenderGuard() {
    }

    /** En el hilo de libGDX, con su ventana ya creada. Solo hace algo en Mac. */
    static boolean install() {
        return install(forge.neo.platform.NeoOs.MAC);
    }

    static boolean install(final boolean mac) {
        if (!mac) {
            return false;
        }
        if (guard != null) {
            return true;
        }
        try {
            if (!(Gdx.graphics instanceof Lwjgl3Graphics)) {
                NeoDuelBridge.log("sin pausa de dibujo: no es la ventana de LWJGL3");
                return false;
            }
            final Lwjgl3Window w = ((Lwjgl3Graphics) Gdx.graphics).getWindow();
            final Field f = Lwjgl3Window.class.getDeclaredField("listener");
            f.setAccessible(true);
            final ApplicationListener now = (ApplicationListener) f.get(w);
            // Se prueba a escribirlo ya (el mismo valor): si no se deja, mejor
            // saberlo aqui que en mitad de un duelo.
            f.set(w, now);
            field = f;
            window = w;
            gdxThread = Thread.currentThread();
            guard = new Wrapper(now);
            return true;
        } catch (final Throwable e) {
            NeoDuelBridge.log("sin pausa de dibujo: " + e);
            return false;
        }
    }

    static boolean installed() {
        return guard != null;
    }

    static boolean isPaused() {
        return paused;
    }

    /**
     * Desde el hilo de JavaFX ({@link NeoWindow#show}) o el de libGDX: deja de
     * dibujar. Sin instalar, o tras pedir salir ({@link #closing}), nada. El
     * cerrojo es con {@link #resumeForExit}: sin el, una pausa que ya habia
     * mirado {@code closing} podia poner {@code paused} despues de la
     * reanudacion para salir y congelar la despedida.
     */
    static void pause() {
        if (guard == null) {
            return;
        }
        synchronized (RenderGuard.class) {
            if (closing) {
                return;
            }
            GENERATION.incrementAndGet();
            paused = true;
        }
        if (Thread.currentThread() == gdxThread) {
            swap(true);
        } else {
            Gdx.app.postRunnable(() -> swap(true));
        }
    }

    /**
     * Desde cualquier hilo: vuelve a dibujar cuando la ventana se asiente (ver
     * {@link Settle}). Mira cada 100 ms, en el hilo de libGDX, si es visible y
     * su tamanyo (logico y de la superficie). Si se vuelve a pausar antes, el
     * vigilante se retira.
     */
    static void resumeWhenSettled() {
        if (guard == null) {
            return;
        }
        final int gen = GENERATION.incrementAndGet();
        final Settle settle = new Settle(System.currentTimeMillis());
        final Thread t = new Thread(() -> watch(gen, settle), "neo-render-guard");
        t.setDaemon(true);
        t.start();
    }

    /**
     * En el hilo de libGDX, desde la tarea de cierre de nuestra ventana
     * ({@link NeoWindow#show}), justo antes de {@code Forge.exit}: deja de
     * pausar para siempre ({@link #closing}) y, si la ventana del mapa esta
     * oculta, vuelve a dibujar YA. Sin instalar (Windows, Linux), nada.
     *
     * <p>Para cerrar el Adventure desde nuestra mesa o el editor (29-12-2026):
     * {@code Forge.exit} no sale en el acto, pone su {@code ClosingScreen} y el
     * proceso acaba cuando termina su animacion, que solo avanza dentro de
     * {@code Forge.render}. Con la pausa puesta no avanzaba nunca, y el Adventure
     * seguia abierto hasta volver al mapa.
     *
     * <p>Solo con la ventana del mapa OCULTA: dibujar en ella asi es lo que Forge
     * hizo siempre. Si ya se ve, el cierre ha coincidido con la vuelta del duelo
     * ({@link NeoWindow#giveBack} la acaba de ensenyar y quiza redimensionar), y
     * eso es justo lo que la pausa cubre (el cierre en {@code glClear}): se deja
     * al vigilante de {@link #resumeWhenSettled}, que ya esta mirando (giveBack
     * lo arranca en la misma tarea que la ensenya) y la reanuda en 5 s como
     * mucho. La visibilidad se mira FUERA del cerrojo: con {@code useGlfwAsync}
     * GLFW puede esperar al hilo principal (el de JavaFX), que puede estar
     * esperando el cerrojo en {@link #pause}.
     *
     * <p>Apunta "cierre pedido desde nuestra ventana" (solo instalado, o sea en
     * Mac): la autoprueba closeduel lo busca. No cuenta en {@link #resumes}.
     * {@code -Dneo.adventure.closeResume=false} lo apaga (solo pruebas: closeduel
     * tiene que fallar sin el).
     */
    static void resumeForExit() {
        if (guard == null) {
            return;
        }
        NeoDuelBridge.log("cierre pedido desde nuestra ventana");
        if ("false".equals(System.getProperty("neo.adventure.closeResume"))) {
            NeoDuelBridge.log("sin reanudar el dibujo para salir (neo.adventure.closeResume=false)");
            return;
        }
        final boolean visible = mapVisible();
        synchronized (RenderGuard.class) {
            closing = true;
            if (!paused) {
                return;
            }
            if (visible) {
                NeoDuelBridge.log("la ventana del mapa ya se ve: el dibujo lo reanuda el vigilante");
                return;
            }
            GENERATION.incrementAndGet();
            paused = false;
            swap(false);
        }
        Gdx.graphics.requestRendering();
    }

    /** En el hilo de libGDX. Si no se puede mirar, oculta: mejor salir que quedarse abierto. */
    private static boolean mapVisible() {
        try {
            return GLFW.glfwGetWindowAttrib(window.getWindowHandle(), GLFW.GLFW_VISIBLE) == GLFW.GLFW_TRUE;
        } catch (final Throwable e) {
            NeoDuelBridge.log("no se pudo mirar si se ve la ventana del mapa: " + e);
            return false;
        }
    }

    private static void watch(final int gen, final Settle settle) {
        final AtomicBoolean pending = new AtomicBoolean();
        while (GENERATION.get() == gen && paused) {
            if (pending.compareAndSet(false, true)) {
                Gdx.app.postRunnable(() -> {
                    try {
                        check(gen, settle);
                    } finally {
                        pending.set(false);
                    }
                });
            }
            try {
                Thread.sleep(100);
            } catch (final InterruptedException e) {
                return;
            }
        }
    }

    /** En el hilo de libGDX. */
    private static void check(final int gen, final Settle settle) {
        if (GENERATION.get() != gen || !paused) {
            return;
        }
        try {
            final Lwjgl3Graphics g = (Lwjgl3Graphics) Gdx.graphics;
            final boolean visible = GLFW.glfwGetWindowAttrib(g.getWindow().getWindowHandle(),
                    GLFW.GLFW_VISIBLE) == GLFW.GLFW_TRUE;
            final long now = System.currentTimeMillis();
            if (!settle.ready(now, visible, g.getWidth(), g.getHeight(),
                    g.getBackBufferWidth(), g.getBackBufferHeight())) {
                return;
            }
            final String size = g.getWidth() + "x" + g.getHeight();
            if (settle.capped(now)) {
                NeoDuelBridge.log("dibujo reanudado a los " + settle.elapsed(now)
                        + "ms sin que la ventana se asentara (ventana " + size + ", visible " + visible + ")");
            } else {
                NeoDuelBridge.log("dibujo reanudado tras " + settle.elapsed(now) + "ms (ventana " + size + ")");
            }
        } catch (final Throwable e) {
            NeoDuelBridge.log("dibujo reanudado sin mirar la ventana: " + e);
        }
        paused = false;
        Gdx.graphics.requestRendering();
    }

    /** En el hilo de libGDX: pone el envoltorio o devuelve a Forge su sitio. */
    private static void swap(final boolean in) {
        final Wrapper gd = guard;
        if (gd == null || in != paused) {
            return;
        }
        try {
            field.set(window, in ? gd : gd.original);
        } catch (final Throwable e) {
            NeoDuelBridge.log("no se pudo " + (in ? "pausar" : "reanudar") + " el dibujo: " + e);
        }
    }

    /** El oyente que se pone en lugar de Forge mientras dura la pausa. */
    private static final class Wrapper implements ApplicationListener {
        private final ApplicationListener original;

        private Wrapper(final ApplicationListener original) {
            this.original = original;
        }

        @Override
        public void create() {
            original.create();
        }

        @Override
        public void resize(final int width, final int height) {
            original.resize(width, height);
        }

        @Override
        public void render() {
            if (paused) {
                skipped++;
                return;
            }
            // Forge vuelve a ser el oyente ANTES de dibujar: durante su render()
            // ImageCache ya ve a Forge (ver el javadoc de la clase). Este
            // fotograma no se pierde: Lwjgl3Window.update ya leyo el campo.
            swap(false);
            resumes++;
            original.render();
        }

        @Override
        public void pause() {
            original.pause();
        }

        @Override
        public void resume() {
            original.resume();
        }

        @Override
        public void dispose() {
            original.dispose();
        }
    }

    /**
     * La regla de "ya se ha asentado", sin libGDX para poder probarla
     * (AdventureMacCheck): visible y con los cuatro tamanyos iguales durante
     * {@link #STABLE_MS}, o pasados {@link #CAP_MS} desde que se empezo a esperar.
     */
    static final class Settle {
        private final long start;
        private long since = -1;
        private int[] last;

        Settle(final long start) {
            this.start = start;
        }

        boolean ready(final long now, final boolean visible, final int w, final int h,
                      final int backW, final int backH) {
            final int[] sizes = {w, h, backW, backH};
            if (!visible) {
                since = -1;
                last = null;
            } else if (last == null || !java.util.Arrays.equals(last, sizes)) {
                last = sizes;
                since = now;
            }
            return capped(now) || (since >= 0 && now - since >= STABLE_MS);
        }

        boolean capped(final long now) {
            return now - start >= CAP_MS;
        }

        long elapsed(final long now) {
            return now - start;
        }
    }
}
