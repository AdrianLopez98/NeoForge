package forge.neo.pad;

/**
 * Quien manda en los menus de la Aventura, donde hay DOS mandos: la cruceta es de
 * Forge (salta de boton en boton) y la palanca es nuestra (mueve el puntero). La
 * regla es una: <b>manda lo ultimo que se movio</b> (y si Forge acaba de encender
 * una opcion, es para ella: {@code MenuPointer.marked}). Asi la A/✕ hace una sola cosa,
 * o pulsar lo marcado o hacer clic en el puntero, y nunca las dos.
 *
 * <p>Fuera de los menus la palanca ANDA. Si sale un dialogo andando, la palanca
 * sigue inclinada sin querer mover nada: no cuenta hasta que vuelve al centro, y
 * la A/✕ sigue siendo de Forge.
 *
 * <p>Clase pura, compartida con Android. {@code run.cmd padcheck}.
 */
public final class PadGate {

    private boolean menu;
    private boolean centred = true;
    private boolean armed = true;
    private boolean pointer;

    private void look(final boolean inMenu) {
        if (inMenu != menu) {
            menu = inMenu;
            armed = centred;
            pointer = false;
        }
    }

    /**
     * Una lectura de la palanca izquierda.
     *
     * @return si ha de mover el puntero
     */
    public boolean stick(final boolean inMenu, final double x, final double y) {
        look(inMenu);
        centred = Math.hypot(x, y) <= PadPointer.DEAD;
        if (centred) {
            armed = true;
        }
        final boolean moves = menu && armed && !centred;
        if (moves) {
            pointer = true;
        }
        return moves;
    }

    /** La cruceta: vuelve a mandar Forge. */
    public void dpad() {
        pointer = false;
    }

    /** Si la A/✕ es un clic en el puntero; si no, es de Forge. */
    public boolean clicks(final boolean inMenu) {
        look(inMenu);
        return menu && pointer;
    }
}
