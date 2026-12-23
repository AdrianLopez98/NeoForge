package forge.neo.pad;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.controllers.Controller;
import com.badlogic.gdx.controllers.ControllerMapping;
import com.badlogic.gdx.controllers.Controllers;

/**
 * El mando dentro del proceso de la Aventura. Alli ya lo tiene abierto Forge
 * (el mapa se juega con el), asi que se lee el SUYO: abrir la libreria dos veces
 * en el mismo programa es pedir problemas.
 *
 * <p>Los mandos de libGDX se leen en su hilo, que sigue vivo con el duelo
 * delante; aqui se pide la lectura y se devuelve la ultima.
 */
public final class GdxPadReader implements PadReader {

    private final PadState latest = new PadState();
    private boolean there;
    private String name;
    private volatile boolean asking;

    @Override
    public boolean read(final PadState into) {
        if (!asking && Gdx.app != null) {
            asking = true;
            Gdx.app.postRunnable(() -> {
                try {
                    sample();
                } finally {
                    asking = false;
                }
            });
        }
        synchronized (latest) {
            into.leftX = latest.leftX;
            into.leftY = latest.leftY;
            into.rightX = latest.rightX;
            into.rightY = latest.rightY;
            into.l2 = latest.l2;
            into.r2 = latest.r2;
            into.buttons = latest.buttons;
            return there;
        }
    }

    private void sample() {
        final Controller c = Controllers.getControllers().size == 0 ? null : Controllers.getControllers().first();
        synchronized (latest) {
            latest.clear();
            there = c != null && c.isConnected();
            if (!there) {
                name = null;
                return;
            }
            name = c.getName();
            fill(c, latest);
        }
    }

    /** Lo que dice ese mando ahora mismo. En el hilo de libGDX. */
    public static void fill(final Controller c, final PadState into) {
        final ControllerMapping m = c.getMapping();
        into.leftX = c.getAxis(m.axisLeftX);
        into.leftY = c.getAxis(m.axisLeftY);
        into.rightX = c.getAxis(m.axisRightX);
        into.rightY = c.getAxis(m.axisRightY);
        // En PC los gatillos son los ejes 4 y 5 (lo mismo que mira Forge).
        into.l2 = c.getAxisCount() > 4 ? c.getAxis(4) : 0;
        into.r2 = c.getAxisCount() > 5 ? c.getAxis(5) : 0;
        into.buttons = 0;
        button(c, into, m.buttonA, PadState.SOUTH);
        button(c, into, m.buttonB, PadState.EAST);
        button(c, into, m.buttonX, PadState.WEST);
        button(c, into, m.buttonY, PadState.NORTH);
        button(c, into, m.buttonL1, PadState.L1);
        button(c, into, m.buttonR1, PadState.R1);
        button(c, into, m.buttonStart, PadState.START);
        button(c, into, m.buttonBack, PadState.SELECT);
        button(c, into, m.buttonDpadUp, PadState.UP);
        button(c, into, m.buttonDpadDown, PadState.DOWN);
        button(c, into, m.buttonDpadLeft, PadState.LEFT);
        button(c, into, m.buttonDpadRight, PadState.RIGHT);
    }

    private static void button(final Controller c, final PadState into, final int code, final int bit) {
        into.set(bit, code != ControllerMapping.UNDEFINED && c.getButton(code));
    }

    @Override
    public String name() {
        synchronized (latest) {
            return name;
        }
    }

    @Override
    public void close() {
        // Es de Forge: lo cierra el.
    }
}
