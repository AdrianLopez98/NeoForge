package forge.neo.platform;

import java.util.ArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import javafx.application.Platform;
import javafx.stage.Window;

/**
 * <b>Cerrar en un Mac sin el "NeoForge quit unexpectedly"</b> (GitHub, 19-12-2026,
 * con el informe de macOS).
 *
 * <p>En Mac, JavaFX no cierra la ventana en el acto: {@code MacWindow._close}
 * deja el cierre <i>en cola</i> en el hilo principal. Y al apagarse, JavaFX
 * cierra las ventanas que queden, suelta Java de ese hilo y pone a {@code NULL}
 * su puntero ({@code GlassApplication.m}). El cierre en cola corre despues, la
 * ventana avisa de que pierde el foco, y ese aviso usa el puntero vacio: el
 * proceso muere justo al salir. No se arregla esperando tras apagar JavaFX —
 * seria darle mas tiempo a fallar —, sino <b>cerrando las ventanas antes</b> y
 * dejando que el hilo principal atienda esos cierres con Java todavia puesto.
 *
 * <p>Se llama desde {@code NeoApp.stop()}, por donde pasan todas las salidas (la
 * X, Cmd+Q, el menu, actualizar, importar), y al cerrarse la Aventura, que es
 * otro proceso ({@code AdventureNeoMain}). En Windows y Linux no hace nada.
 */
public final class MacQuit {

    /** Lo que se atiende la cola. Lo normal son un par de vueltas. */
    private static final long DRAIN_MS = 300;

    /** {@code -Dneo.macQuit.test=true}: hacerlo tambien fuera de Mac, para probar que no se cuelga. */
    private static final boolean ON = NeoOs.MAC || Boolean.getBoolean("neo.macQuit.test");

    private MacQuit() {
    }

    /** Lo que espera quien no esta en el hilo de JavaFX. Con el hilo atascado, se sale igual. */
    private static final long WAIT_MS = 3000;

    /**
     * Lo mismo desde un hilo que NO es el de JavaFX: espera a que esten cerradas.
     * La Aventura sale por el hilo de libGDX (28-12-2026). Nunca lanza.
     */
    public static void closeWindowsAndWait() {
        if (!ON) {
            return;
        }
        final CountDownLatch done = new CountDownLatch(1);
        try {
            Platform.runLater(() -> {
                try {
                    closeWindowsFirst();
                } finally {
                    done.countDown();
                }
            });
            done.await(WAIT_MS, TimeUnit.MILLISECONDS);
        } catch (final InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (final RuntimeException e) {
            System.err.println("[neo] al cerrar las ventanas antes de salir: " + e);
        }
    }

    /** En el hilo de JavaFX, antes de que se apague. Nunca lanza. */
    public static void closeWindowsFirst() {
        if (!ON) {
            return;
        }
        try {
            for (final Window w : new ArrayList<>(Window.getWindows())) {
                w.hide();
            }
            if (!Platform.canStartNestedEventLoop()) {
                return;
            }
            final Object key = new Object();
            final Thread wake = new Thread(() -> {
                try {
                    Thread.sleep(DRAIN_MS);
                } catch (final InterruptedException e) {
                    // se sale igual
                }
                Platform.runLater(() -> Platform.exitNestedEventLoop(key, null));
            }, "neo-mac-quit");
            wake.setDaemon(true);
            wake.start();
            Platform.enterNestedEventLoop(key);
            System.out.println("[neo] ventanas cerradas antes de salir");
        } catch (final RuntimeException e) {
            System.err.println("[neo] al cerrar las ventanas antes de salir: " + e);
        }
    }
}
