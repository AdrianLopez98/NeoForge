package forge.neo.adventure;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3Graphics;
import com.badlogic.gdx.graphics.OrthographicCamera;
import com.badlogic.gdx.scenes.scene2d.Stage;
import com.badlogic.gdx.scenes.scene2d.ui.Dialog;
import forge.Forge;
import forge.adventure.scene.Scene;
import forge.adventure.scene.UIScene;
import forge.adventure.stage.GameHUD;
import forge.adventure.stage.GameStage;
import forge.adventure.stage.MapStage;
import forge.adventure.stage.WorldStage;
import java.lang.reflect.Field;
import org.lwjgl.glfw.GLFW;

/**
 * Que la Aventura siga a su ventana en Mac: al redimensionarla o cambiarla de
 * pantalla, Forge recoloca donde pinta su HUD, sus dialogos, la escena abierta,
 * el mundo y sus pantallas clasicas (su camara), para que los dialogos se vean
 * y se puedan pulsar.
 *
 * <p><b>Por que.</b> Forge fija el tamanyo de todo eso al arrancar
 * ({@code Forge.create}: "only change upon restarting the app"). 28-12-2026,
 * jugando en un MacBook con un monitor externo: en una cueva, el aviso de su
 * efecto ("Circle of Flame", con su OK) existia entero pero no se veia ni se
 * podia pulsar; medido en vivo, ventana 1280x1317, HUD pintandose en
 * 2560x1317 y el mundo en 5120x1318. No se podia avanzar. Recolocar solo
 * donde se pinta el HUD lo desbloqueo a medias: con el lienzo aun en las
 * medidas viejas el texto con scroll se recortaba mal y el clic caia unos
 * pixeles desplazado. Por eso se recoloca todo lo que se pinta, no solo el HUD.
 *
 * <p><b>Lo que NO cambia:</b> el recuadro de Forge (480x270,
 * {@code ConfigData.screenWidth/screenHeight}); con el sale el tamanyo de los
 * trozos del mapa del mundo (World.getChunkSize) y cambiarlo rompia el mapa y
 * las partidas. Ni la camara del mundo: ve los 480x270 de Forge, estirados a la
 * ventana como en Forge. Una camara mas estrecha escondia los bordes de los
 * mapas, porque GameStage.act la limita como si viera 480x270 (revision del
 * 28-12-2026). Los menus y el HUD con UI Scaling al 100 % siguen estirados
 * sobre 480x270, como en Forge; con menos, su lienzo sigue la proporcion de la
 * ventana (Scene.getUIWidth).
 *
 * <p>Las escenas que no estaban abiertas al reajustar guardan donde se pintaban
 * al construirse, y {@code fitToUICanvas} no lo toca si el lienzo no cambio:
 * al entrar en una despues de un reajuste, se reajusta ella sola en la
 * siguiente vuelta del vigia (hasta 250 ms despues de abrirse).
 *
 * <p><b>Solo Mac</b> ({@link WindowFit#armsHere}); en Windows y Linux nadie lo
 * arma y Android no pasa por {@link WindowPlacement}. Nada de reajustes a medio
 * arrastrar: espera a que la ventana lleve {@link WindowFit#SETTLE_MS} quieta
 * ({@link WindowFit.Settle}). Ni con la ventana oculta (nuestro duelo o editor).
 *
 * <p>Todo con funciones publicas de Forge menos su tamanyo de pantalla, que es
 * privado: reflexion, como {@link UiFileClash}. Si Forge lo cambia, una linea
 * en el registro y la Aventura sigue como antes, sin seguir a la ventana. Otro
 * fallo al reajustar: una linea (solo la primera vez) y se vuelve a probar con
 * el siguiente tamanyo.
 */
final class WindowFollow {

    private WindowFollow() {
    }

    private static final WindowFit.Settle SETTLE = new WindowFit.Settle();
    private static boolean started;
    private static boolean broken;
    private static boolean logged;
    private static Scene lastScene;

    /** Solo pruebas: cuantas veces se ha reajustado. */
    static volatile int fits;

    /** Con la ventana ya a la vista (WindowPlacement). */
    static void arm() {
        if (!WindowFit.armsHere()) {
            return;
        }
        final Thread t = new Thread(() -> {
            while (true) {
                try {
                    Thread.sleep(250);
                } catch (final InterruptedException e) {
                    return;
                }
                Gdx.app.postRunnable(WindowFollow::sample);
            }
        }, "neo-adventure-window-follow");
        t.setDaemon(true);
        t.start();
    }

    /** En el hilo de libGDX. */
    private static void sample() {
        if (broken || !(Gdx.graphics instanceof Lwjgl3Graphics g)) {
            return;
        }
        try {
            final long handle = g.getWindow().getWindowHandle();
            if (GLFW.glfwGetWindowAttrib(handle, GLFW.GLFW_VISIBLE) != GLFW.GLFW_TRUE) {
                return;
            }
            final int w = g.getWidth();
            final int h = g.getHeight();
            final int pw = g.getBackBufferWidth();
            final int ph = g.getBackBufferHeight();
            if (!started) {
                SETTLE.baseline(Forge.getScreenWidth(), Forge.getScreenHeight(), pw, ph);
                started = true;
            }
            final Scene scene = Forge.getCurrentScene();
            if (SETTLE.sample(w, h, pw, ph, System.nanoTime() / 1_000_000)) {
                fit(w, h, pw, ph);
            } else if (scene != lastScene && fits > 0 && scene instanceof UIScene ui) {
                fitScene(ui, w, h);
            }
            lastScene = scene;
        } catch (final ReflectiveOperationException | LinkageError e) {
            // LinkageError (NoSuchFieldError, NoSuchMethodError): Forge cambio
            // algo publico que usamos (MapStage.instance, UIScene.dialogs...);
            // volver a probar no sirve de nada.
            broken = true;
            NeoDuelBridge.log("la ventana no se podra seguir: " + e);
        } catch (final RuntimeException e) {
            if (!logged) {
                logged = true;
                NeoDuelBridge.log("no se pudo reajustar a la ventana: " + e);
            }
        }
    }

    /** En el hilo de libGDX: todo, para una ventana de w x h puntos. */
    static void fit(final int w, final int h, final int pw, final int ph) throws ReflectiveOperationException {
        setForgeScreen(w, h);
        // La camara de las pantallas clasicas, como la crea Forge.create.
        if (Forge.camera instanceof OrthographicCamera c) {
            c.viewportWidth = w;
            c.viewportHeight = h;
            c.position.set(w / 2f, h / 2f, 0);
            c.update();
        }
        final GameHUD hud = GameHUD.instance;
        if (hud != null) {
            hud.ui.fitToUICanvas();
            // fitToUICanvas no toca el viewport si el lienzo no cambio; donde
            // se pinta puede haber cambiado igual.
            hud.getViewport().update(w, h, true);
            fitWorld(MapStage.instance, w, h);
            // Sin miedo a crearlo: GameHUD.getInstance ya lo creo.
            fitWorld(WorldStage.getInstance(), w, h);
        }
        if (Forge.getCurrentScene() instanceof UIScene ui) {
            fitScene(ui, w, h);
        }
        fits++;
        NeoDuelBridge.log("ventana " + w + "x" + h + " (" + pw + "x" + ph + " pixeles): lienzo "
                + Math.round(Scene.getUIWidth()) + "x" + Math.round(Scene.getUIHeight())
                + ", Forge " + Scene.getIntendedWidth() + "x" + Scene.getIntendedHeight());
    }

    /** Una escena de menus: su lienzo, donde se pinta y sus dialogos. */
    private static void fitScene(final UIScene ui, final int w, final int h) {
        ui.getUI().fitToUICanvas();
        ui.resize(w, h);
        for (final Dialog d : ui.dialogs) {
            center(d);
        }
    }

    /**
     * El mundo o el mapa: solo donde se pinta, la camara se queda con los
     * 480x270 de Forge (ver la clase). NI update NI apply en estos viewports:
     * su worldWidth es el tamanyo del MAPA (GameStage.setBounds) y la camara se
     * quedaria viendo el mapa entero.
     */
    private static void fitWorld(final GameStage stage, final int w, final int h) {
        if (stage == null) {
            return;
        }
        stage.getViewport().setScreenBounds(0, 0, w, h);
        center(stage.getDialog());
    }

    /** Un dialogo a la vista, en el centro de su lienzo, como lo pone Forge al abrirlo. */
    private static void center(final Dialog d) {
        final Stage s = d == null ? null : d.getStage();
        if (s != null) {
            // Redondeado: la letra es de pixeles.
            d.setPosition(Math.round((s.getWidth() - d.getWidth()) / 2),
                    Math.round((s.getHeight() - d.getHeight()) / 2));
        }
    }

    private static void setForgeScreen(final int w, final int h) throws ReflectiveOperationException {
        final Field fw = Forge.class.getDeclaredField("screenWidth");
        final Field fh = Forge.class.getDeclaredField("screenHeight");
        fw.setAccessible(true);
        fh.setAccessible(true);
        fw.setInt(null, w);
        fh.setInt(null, h);
    }
}
