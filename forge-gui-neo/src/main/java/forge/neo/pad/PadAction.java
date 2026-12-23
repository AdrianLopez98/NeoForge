package forge.neo.pad;

/**
 * Lo que hace cada boton del mando ademas del clic. Ninguno hace por su cuenta
 * nada que no se deshaga: "pasar" es el MISMO boton grande de la mesa, con sus
 * mismas preguntas. Pasar el turno entero y rendirse no tienen boton a proposito.
 */
public enum PadAction {
    /** Clic derecho: leer la carta. En Android, dejar el dedo puesto. */
    READ(PadState.WEST, "read"),
    /** Escape: cierra lo que haya delante; sin nada, la pausa. */
    BACK(PadState.EAST, "back"),
    /** El boton grande: OK o pasar prioridad. */
    PASS(PadState.NORTH, "pass"),
    UNDO(PadState.L1, "undo"),
    LOG(PadState.R1, "log"),
    MENU(PadState.START, "menu");

    private final int button;
    private final String id;

    PadAction(final int button, final String id) {
        this.button = button;
        this.id = id;
    }

    public int button() {
        return button;
    }

    /** Para las claves de texto: {@code pad.does.<id>}. */
    public String id() {
        return id;
    }
}
