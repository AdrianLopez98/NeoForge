package forge.neo.pad;

/**
 * Lo que dice un mando en un instante. Sin JavaFX ni libreria de mandos: lo
 * rellenan los lectores de cada plataforma (tambien Android, por el jar).
 *
 * <p>Los botones se llaman por su SITIO y no por su letra, que cambia de marca:
 * {@code SOUTH} es la A de Xbox y la ✕ de PlayStation.
 */
public final class PadState {

    public static final int SOUTH = 1;
    public static final int EAST = 1 << 1;
    public static final int WEST = 1 << 2;
    public static final int NORTH = 1 << 3;
    public static final int L1 = 1 << 4;
    public static final int R1 = 1 << 5;
    public static final int START = 1 << 6;
    public static final int SELECT = 1 << 7;
    public static final int UP = 1 << 8;
    public static final int DOWN = 1 << 9;
    public static final int LEFT = 1 << 10;
    public static final int RIGHT = 1 << 11;

    /** Palancas, de -1 a 1; la Y crece hacia ABAJO, como la pantalla. */
    public float leftX;
    public float leftY;
    public float rightX;
    public float rightY;
    /** Gatillos, de 0 a 1. */
    public float l2;
    public float r2;
    public int buttons;

    public boolean has(final int button) {
        return (buttons & button) != 0;
    }

    public void set(final int button, final boolean on) {
        buttons = on ? buttons | button : buttons & ~button;
    }

    public void clear() {
        leftX = leftY = rightX = rightY = l2 = r2 = 0;
        buttons = 0;
    }
}
