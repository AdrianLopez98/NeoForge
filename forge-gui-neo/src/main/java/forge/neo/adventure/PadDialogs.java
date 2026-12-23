package forge.neo.adventure;

import com.badlogic.gdx.controllers.Controller;
import com.badlogic.gdx.controllers.ControllerAdapter;
import com.badlogic.gdx.controllers.Controllers;
import com.badlogic.gdx.Input;

import forge.Forge;
import forge.adventure.scene.UIScene;
import forge.adventure.util.KeyBinding;
import forge.sound.SoundSystem;

import java.lang.reflect.Field;

/**
 * <b>La cruceta del mando, tambien en los dialogos de la Aventura</b> (Ana,
 * 23-12-2026: en "Exit Forge" no habia forma de llegar a OK ni a Abort).
 *
 * <p>Es de Forge: {@code UIScene.createGenericDialog} pone {@code textboxOpen},
 * que sirve para que las letras W/A/S/D no muevan el cursor mientras se escribe,
 * y con eso apaga TODA la navegacion, tambien la cruceta. Aqui no se toca su
 * fichero: se escucha el mismo mando y, solo con un dialogo abierto y esa marca
 * puesta, se llama a SU navegacion con la marca quitada un instante.
 *
 * <p>Solo la cruceta: la tecla A y volver ya las atiende Forge. Si algun dia lo
 * arreglan, la marca no estara puesta y esto deja de hacer nada. Lo usa tambien
 * Android, por el jar. Se prueba con {@code -Dneo.adventure.selftest=paddialog}.
 */
public final class PadDialogs extends ControllerAdapter {

    private static final PadDialogs LISTENER = new PadDialogs();
    private static Field flag;
    private static boolean broken;

    private PadDialogs() {
    }

    /** En el hilo de libGDX. Llamarlo mas veces no lo pone dos. */
    public static void install() {
        Controllers.removeListener(LISTENER);
        Controllers.addListener(LISTENER);
    }

    @Override
    public boolean buttonDown(final Controller controller, final int button) {
        if (!broken && SoundSystem.instance.hasWindowFocus()) {
            press(KeyBinding.controllerButtonToKey(controller, button));
        }
        return false;
    }

    /** @return si se ha movido el cursor por el dialogo. */
    static boolean press(final int key) {
        if (key != Input.Keys.DPAD_UP && key != Input.Keys.DPAD_DOWN
                && key != Input.Keys.DPAD_LEFT && key != Input.Keys.DPAD_RIGHT) {
            return false;
        }
        if (!(Forge.getCurrentScene() instanceof UIScene scene) || scene.dialogs.isEmpty()) {
            return false;
        }
        try {
            if (flag == null) {
                flag = UIScene.class.getDeclaredField("textboxOpen");
                flag.setAccessible(true);
            }
            if (!flag.getBoolean(scene)) {
                return false; // Forge ya se ha movido el solo
            }
            flag.setBoolean(scene, false);
            try {
                scene.keyPressed(key);
            } finally {
                flag.setBoolean(scene, true);
            }
            return true;
        } catch (final ReflectiveOperationException | RuntimeException e) {
            broken = true;
            NeoDuelBridge.log("mando en los dialogos: no se puede (" + e + ")");
            return false;
        }
    }
}
