package forge.neo.adventure;

import com.badlogic.gdx.Gdx;
import javafx.application.Platform;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Hacer algo en el hilo de libGDX (el del Adventure) y esperar a que acabe.
 *
 * <p><b>Por que no basta un CountDownLatch.</b> En Mac, Forge arranca libGDX
 * con {@code useGlfwAsync()}: las llamadas de GLFW de su hilo (glfwPollEvents,
 * en cada vuelta) se ejecutan en el hilo principal de AppKit, que es el de
 * JavaFX. Si el de JavaFX se queda bloqueado esperando, el de libGDX no da la
 * vuelta y la tarea no se hace hasta que salta el tope. 28-12-2026, jugando:
 * mandar una carta a autovender (o guardar el mazo) desde nuestro editor
 * tardaba 10 s exactos, el tope de AdventureDeckContext.onGdx. Medido con
 * jcmd: JavaFX en CountDownLatch.await, libGDX en glfwPollEvents.
 *
 * <p>Desde el hilo de JavaFX en Mac se espera con un bucle de eventos anidado:
 * el hilo principal sigue atendiendo a AppKit (y a GLFW) mientras tanto, y
 * para quien llama sigue siendo "esperar a que acabe". En Windows y Linux, o
 * desde cualquier otro hilo, como siempre.
 *
 * <p>Mientras se espera, JavaFX sigue atendiendo clics: si el jugador pide
 * otra cosa que tambien espera, se anida otro bucle; JavaFX los cierra en
 * orden (el de fuera no vuelve hasta que vuelve el de dentro).
 */
final class GdxWait {

    private GdxWait() {
    }

    /** El hilo de libGDX (lo apunta WindowPlacement en el primer fotograma). */
    private static volatile Thread gdxThread;

    static void rememberGdxThread() {
        gdxThread = Thread.currentThread();
    }

    /**
     * Ejecuta {@code task} en el hilo de libGDX y espera. {@code timeoutMs} 0 o
     * menos: sin tope. Devuelve si acabo a tiempo. Una linea en el registro si
     * tardo mas de un segundo.
     */
    static boolean run(final Runnable task, final long timeoutMs, final String what) {
        if (Thread.currentThread() == gdxThread) {
            task.run();
            return true;
        }
        final long t0 = System.nanoTime();
        final CountDownLatch done = new CountDownLatch(1);
        // canStartNestedEventLoop: en mitad de una animacion o de un layout
        // JavaFX no deja anidar; ahi se espera como siempre (puede tardar el
        // tope, pero no se cuelga).
        final boolean nested = forge.neo.platform.NeoOs.MAC && Platform.isFxApplicationThread()
                && Platform.canStartNestedEventLoop();
        final Object key = new Object();
        final AtomicBoolean left = new AtomicBoolean();
        // Solo una salida por bucle (acabar y el tope pueden llegar los dos):
        // salir de un bucle que ya no esta activo lanza IllegalArgumentException.
        final Runnable leave = () -> {
            if (left.compareAndSet(false, true)) {
                Platform.exitNestedEventLoop(key, null);
            }
        };
        Gdx.app.postRunnable(() -> {
            try {
                task.run();
            } finally {
                done.countDown();
                if (nested) {
                    Platform.runLater(leave);
                }
            }
        });
        final boolean ok;
        if (nested) {
            if (timeoutMs > 0) {
                final Thread watch = new Thread(() -> {
                    try {
                        if (!done.await(timeoutMs, TimeUnit.MILLISECONDS)) {
                            Platform.runLater(leave);
                        }
                    } catch (final InterruptedException e) {
                        Platform.runLater(leave);
                    }
                }, "neo-gdx-wait");
                watch.setDaemon(true);
                watch.start();
            }
            try {
                Platform.enterNestedEventLoop(key);
            } catch (final IllegalStateException e) {
                // Por si acaso (ya lo mira canStartNestedEventLoop): se espera
                // como siempre, y left impide salir de un bucle que no existe.
                left.set(true);
                await(done, timeoutMs);
            }
            ok = done.getCount() == 0;
        } else {
            ok = await(done, timeoutMs);
        }
        final long ms = (System.nanoTime() - t0) / 1_000_000;
        if (ms > 1000 || !ok) {
            NeoDuelBridge.log("esperando a la Aventura (" + what + "): " + ms + " ms" + (ok ? "" : ", sin acabar"));
        }
        return ok;
    }

    private static boolean await(final CountDownLatch done, final long timeoutMs) {
        try {
            if (timeoutMs > 0) {
                return done.await(timeoutMs, TimeUnit.MILLISECONDS);
            }
            done.await();
            return true;
        } catch (final InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        }
    }
}
