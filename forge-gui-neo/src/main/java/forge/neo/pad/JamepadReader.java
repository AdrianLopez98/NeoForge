package forge.neo.pad;

import com.studiohartman.jamepad.Configuration;
import com.studiohartman.jamepad.ControllerAxis;
import com.studiohartman.jamepad.ControllerButton;
import com.studiohartman.jamepad.ControllerIndex;
import com.studiohartman.jamepad.ControllerManager;
import com.studiohartman.jamepad.ControllerUnpluggedException;

/**
 * El mando por SDL, con la libreria que ya viene en el paquete porque la usa la
 * Aventura de Forge ({@code jamepad}, que trae la de cada sistema y su lista de
 * mandos conocidos): Xbox, PlayStation, Switch y los genericos, por cable o
 * Bluetooth, sin internet.
 *
 * <p>Solo se carga si el jugador elige "Mando". Todo desde UN hilo.
 */
final class JamepadReader implements PadReader {

    /** Cuantos puestos se miran. Los ocupa cualquier "dispositivo de juego", no solo los mandos. */
    private static final int SLOTS = 16;

    private final ControllerManager manager;

    /**
     * ⚠️ En Windows el mando manda sus avisos (WM_INPUT, unos 250 por segundo) a
     * una ventana oculta de SDL, del hilo que lo abre. Ese hilo es el nuestro y no
     * atiende mensajes de Windows, asi que se amontonaban: cada uno gasta un objeto
     * USER, y a los 10.000 (minuto y medio) Windows ya no deja abrir NINGUNA
     * ventana — al salir de la Aventura el juego no volvia (Ana, 23-12-2026). Con
     * esta opcion SDL pone su propio hilo, que si los atiende.
     *
     * <p>Si no se puede poner, mejor sin mando que con el juego roto: la excepcion
     * sube y {@link PadMouse} vuelve al teclado. En la Aventura no hace falta: el
     * mando lo abre el hilo de la ventana, que ya atiende mensajes.
     */
    static boolean prepare() {
        return !com.sun.jna.Platform.isWindows() || com.sun.jna.platform.win32.Kernel32.INSTANCE
                .SetEnvironmentVariable("SDL_JOYSTICK_THREAD", "1");
    }

    /** Objetos USER de este proceso, o -1 fuera de Windows. Para {@link PadCheck}. */
    static int userObjects() {
        return !com.sun.jna.Platform.isWindows() ? -1
                : com.sun.jna.Function.getFunction("user32", "GetGuiResources").invokeInt(new Object[] {
                        com.sun.jna.platform.win32.Kernel32.INSTANCE.GetCurrentProcess(), 1});
    }

    JamepadReader() {
        if (!prepare()) {
            throw new IllegalStateException("SDL_JOYSTICK_THREAD");
        }
        final Configuration config = new Configuration();
        config.maxNumControllers = SLOTS;
        manager = new ControllerManager(config);
        manager.initSDLGamepad();
    }

    @Override
    public boolean read(final PadState into) {
        manager.update();
        final ControllerIndex c = current();
        if (c == null) {
            return false;
        }
        try {
            into.clear();
            into.leftX = c.getAxisState(ControllerAxis.LEFTX);
            // SDL da la Y creciendo hacia abajo y la libreria no la toca.
            into.leftY = c.getAxisState(ControllerAxis.LEFTY);
            into.rightX = c.getAxisState(ControllerAxis.RIGHTX);
            into.rightY = c.getAxisState(ControllerAxis.RIGHTY);
            into.l2 = c.getAxisState(ControllerAxis.TRIGGERLEFT);
            into.r2 = c.getAxisState(ControllerAxis.TRIGGERRIGHT);
            into.set(PadState.SOUTH, c.isButtonPressed(ControllerButton.A));
            into.set(PadState.EAST, c.isButtonPressed(ControllerButton.B));
            into.set(PadState.WEST, c.isButtonPressed(ControllerButton.X));
            into.set(PadState.NORTH, c.isButtonPressed(ControllerButton.Y));
            into.set(PadState.L1, c.isButtonPressed(ControllerButton.LEFTBUMPER));
            into.set(PadState.R1, c.isButtonPressed(ControllerButton.RIGHTBUMPER));
            into.set(PadState.START, c.isButtonPressed(ControllerButton.START));
            into.set(PadState.SELECT, c.isButtonPressed(ControllerButton.BACK));
            into.set(PadState.UP, c.isButtonPressed(ControllerButton.DPAD_UP));
            into.set(PadState.DOWN, c.isButtonPressed(ControllerButton.DPAD_DOWN));
            into.set(PadState.LEFT, c.isButtonPressed(ControllerButton.DPAD_LEFT));
            into.set(PadState.RIGHT, c.isButtonPressed(ControllerButton.DPAD_RIGHT));
            return true;
        } catch (final ControllerUnpluggedException e) {
            return false;
        }
    }

    /**
     * ⚠️ Se miran TODOS los puestos, no los {@code getNumControllers()} primeros:
     * eso cuenta mandos, pero el puesto es el de Windows, que tambien da uno a
     * teclados y ratones que se presentan como "dispositivo de juego". Con un
     * Keychron en el 0 y el mando en el 1, la cuenta decia 1 y el mando no
     * salia nunca (Ana, 23-12-2026).
     */
    private ControllerIndex current() {
        for (int i = 0; i < SLOTS; i++) {
            final ControllerIndex c = manager.getControllerIndex(i);
            if (c != null && c.isConnected()) {
                return c;
            }
        }
        return null;
    }

    @Override
    public String name() {
        final ControllerIndex c = current();
        try {
            return c == null ? null : c.getName();
        } catch (final ControllerUnpluggedException e) {
            return null;
        }
    }

    @Override
    public void close() {
        manager.quitSDLGamepad();
    }
}
