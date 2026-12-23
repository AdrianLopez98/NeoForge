package forge.neo.adventure;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.InputProcessor;
import com.badlogic.gdx.Input;
import com.badlogic.gdx.controllers.Controller;
import com.badlogic.gdx.controllers.ControllerListener;
import com.badlogic.gdx.controllers.Controllers;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.Stage;
import com.badlogic.gdx.scenes.scene2d.ui.Button;
import com.badlogic.gdx.scenes.scene2d.ui.SelectBox;
import com.badlogic.gdx.scenes.scene2d.ui.Slider;

import forge.Forge;
import forge.adventure.scene.DeckEditScene;
import forge.adventure.scene.DuelScene;
import forge.adventure.scene.ForgeScene;
import forge.adventure.scene.HudScene;
import forge.adventure.scene.Scene;
import forge.adventure.scene.TileMapScene;
import forge.adventure.scene.UIScene;
import forge.adventure.stage.GameHUD;
import forge.adventure.stage.MapStage;
import forge.adventure.stage.WorldStage;
import forge.adventure.util.KeyBinding;
import forge.adventure.util.Selector;
import forge.neo.pad.GdxPadReader;
import forge.neo.pad.PadAction;
import forge.neo.pad.PadGate;
import forge.neo.pad.PadPointer;
import forge.neo.pad.PadSettings;
import forge.neo.pad.PadState;
import forge.sound.SoundSystem;

/**
 * <b>La palanca mueve el puntero tambien en los menus de la Aventura</b> (Ana,
 * 23-12-2026: que el mando se maneje igual en toda la app). La cruceta y los demas
 * botones siguen siendo de Forge; quien se queda la A/✕ lo decide {@link PadGate}.
 *
 * <p>Sin tocar nada suyo: es un oyente mas del mando, puesto DELANTE de los dos de
 * Forge para poder quedarse una A (libGDX para en el primero que dice que si). El
 * clic no es del sistema: se le da a la pantalla que este puesta, asi que no puede
 * caer en otro programa. En el mapa no hace nada, que ahi la palanca anda.
 *
 * <p>Solo con el mando elegido en Ajustes. Todo en el hilo de libGDX. Android usa
 * de aqui {@link #menuOpen}: alli el puntero es {@code Mando.kt}. Se prueba con
 * {@code -Dneo.adventure.selftest=padpointer}.
 */
public final class MenuPointer implements ControllerListener, PadPointer.Output {

    private static final MenuPointer LISTENER = new MenuPointer();
    private static volatile boolean mapStage;

    private final PadGate gate = new PadGate();
    private final PadPointer pointer = new PadPointer(this);
    private final PadState state = new PadState();
    private Controller pad;
    private boolean beating;
    /** Lo que setCursorPosition, que va por pixeles enteros, se come. */
    private double restX;
    private double restY;
    /** La pantalla que recibio el clic, mientras dura. */
    private InputProcessor pressed;
    /** Lo ultimo que apago la palanca. */
    private static Actor unmarked;

    private MenuPointer() {
    }

    /** Con la Aventura ya en su primera pantalla: antes no existen los oyentes de Forge. */
    static void install() {
        try {
            final ControllerListener[] theirs = {
                theirs(Forge.class, "controllerListener"), theirs(Scene.class, "listener")};
            Controllers.removeListener(LISTENER);
            Controllers.addListener(LISTENER);
            for (final ControllerListener l : theirs) {
                if (l != null) {
                    Controllers.removeListener(l);
                    Controllers.addListener(l);
                }
            }
        } catch (final ReflectiveOperationException | RuntimeException e) {
            // Sin ir delante, la A contaria dos veces: mejor solo la cruceta.
            Controllers.removeListener(LISTENER);
            NeoDuelBridge.log("mando en los menus: sin puntero (" + e + ")");
        }
    }

    private static ControllerListener theirs(final Class<?> owner, final String field)
            throws ReflectiveOperationException {
        final java.lang.reflect.Field f = owner.getDeclaredField(field);
        f.setAccessible(true);
        return (ControllerListener) f.get(null);
    }

    /** Si hay delante algo que se maneja con un puntero. En el hilo de libGDX. */
    static boolean menu() {
        final Scene scene = Forge.getCurrentScene();
        if (scene instanceof HudScene) {
            return MapStage.getInstance().isDialogOnlyInput() || WorldStage.getInstance().isDialogOnlyInput();
        }
        return scene instanceof UIScene
                || scene instanceof ForgeScene && !(scene instanceof DuelScene) && !(scene instanceof DeckEditScene);
    }

    /**
     * Lo mismo desde otro hilo (Android), y al instante: contestando con lo de la
     * vez anterior se perdia el primer golpe de palanca sobre un dialogo recien
     * abierto. Los escenarios se crean al pedirlos, y eso solo puede hacerlo el hilo
     * de libGDX: aqui se pide unicamente el que la escena puesta ya tiene.
     */
    public static boolean menuOpen() {
        final Scene scene = Forge.getCurrentScene();
        if (!(scene instanceof HudScene)) {
            return scene instanceof UIScene || scene instanceof ForgeScene;
        }
        if (scene instanceof TileMapScene) {
            return MapStage.getInstance().isDialogOnlyInput();
        }
        if (!mapStage && Gdx.app != null) {
            Gdx.app.postRunnable(() -> {
                MapStage.getInstance();
                mapStage = true;
            });
        }
        return WorldStage.getInstance().isDialogOnlyInput()
                || mapStage && MapStage.getInstance().isDialogOnlyInput();
    }

    private static boolean ours() {
        return PadSettings.enabled() && SoundSystem.instance.hasWindowFocus() && menu();
    }

    @Override
    public boolean axisMoved(final Controller controller, final int axis, final float value) {
        pad = controller;
        GdxPadReader.fill(controller, state);
        gate.stick(ours(), state.leftX, state.leftY);
        if (!beating && !still()) {
            beating = true;
            Gdx.app.postRunnable(this::beat);
        }
        return false;
    }

    private boolean still() {
        return Math.hypot(state.leftX, state.leftY) < 0.1 && Math.abs(state.rightY) < 0.1;
    }

    /** Un fotograma. Solo corre mientras una palanca este fuera del centro. */
    private void beat() {
        GdxPadReader.fill(pad, state);
        final boolean here = ours();
        if (!gate.stick(here, state.leftX, state.leftY)) {
            state.leftX = state.leftY = 0;
        }
        // Los botones van aparte, en buttonDown: aqui solo palancas y gatillos.
        state.buttons = 0;
        if (here) {
            pointer.update(state, Gdx.graphics.getDeltaTime(), Gdx.graphics.getHeight(), PadSettings.speed());
        }
        GdxPadReader.fill(pad, state);
        if (still()) {
            beating = false;
        } else {
            Gdx.app.postRunnable(this::beat);
        }
    }

    @Override
    public boolean buttonDown(final Controller controller, final int button) {
        final int key = KeyBinding.controllerButtonToKey(controller, button);
        if (key == Input.Keys.DPAD_UP || key == Input.Keys.DPAD_DOWN
                || key == Input.Keys.DPAD_LEFT || key == Input.Keys.DPAD_RIGHT) {
            gate.dpad();
            remark();
            return false;
        }
        if (key != Input.Keys.BUTTON_A || !gate.clicks(ours()) || marked()) {
            return false;
        }
        press(true);
        return true;
    }

    @Override
    public boolean buttonUp(final Controller controller, final int button) {
        if (pressed == null || KeyBinding.controllerButtonToKey(controller, button) != Input.Keys.BUTTON_A) {
            return false;
        }
        press(false);
        return true;
    }

    @Override
    public void press(final boolean down) {
        final InputProcessor now = Gdx.input.getInputProcessor();
        if (down) {
            pressed = now;
            if (now != null) {
                now.touchDown(Gdx.input.getX(), Gdx.input.getY(), 0, Input.Buttons.LEFT);
            }
            return;
        }
        final InputProcessor then = pressed;
        pressed = null;
        if (then == now && then != null) {
            then.touchUp(Gdx.input.getX(), Gdx.input.getY(), 0, Input.Buttons.LEFT);
        } else if (then instanceof Stage stage) {
            // Cambio de pantalla con el boton apretado: no es un clic en la de antes.
            stage.cancelTouchFocus();
        }
    }

    @Override
    public void move(final double dx, final double dy) {
        final double x = clamp(Gdx.input.getX() + restX + dx, Gdx.graphics.getWidth());
        final double y = clamp(Gdx.input.getY() + restY + dy, Gdx.graphics.getHeight());
        restX = x - Math.rint(x);
        restY = y - Math.rint(y);
        Gdx.input.setCursorPosition((int) Math.rint(x), (int) Math.rint(y));
        if (pressed != null && pressed == Gdx.input.getInputProcessor()) {
            pressed.touchDragged((int) Math.rint(x), (int) Math.rint(y), 0);
        }
        unmark();
    }

    /** Donde vive lo marcado: la pantalla, o el marcador si es un dialogo del mapa. */
    private static Stage focusStage() {
        final Scene scene = Forge.getCurrentScene();
        return scene instanceof UIScene ui ? ui.getUI().getStage()
                : scene instanceof HudScene ? GameHUD.getInstance() : null;
    }

    /**
     * Si hay algo encendido por la cruceta o por Forge, que al abrir un dialogo marca
     * su primera opcion: entonces la A es para eso, aunque el puntero este en otro
     * sitio. Encendido y que no haga nada al pulsar es peor que no tenerlo. Mover la
     * palanca lo apaga ({@link #unmark}). Se puede llamar desde otro hilo.
     */
    public static boolean marked() {
        final Stage stage = focusStage();
        final Actor a = stage == null ? null : stage.getKeyboardFocus();
        return a instanceof Button || a instanceof SelectBox || a instanceof Slider || a instanceof Selector;
    }

    /** Apaga lo marcado. Escribiendo no, que perderia el cursor. En el hilo de libGDX. */
    public static void unmark() {
        if (marked()) {
            unmarked = focusStage().getKeyboardFocus();
            focusStage().setKeyboardFocus(null);
        }
    }

    /**
     * La cruceta vuelve a encender lo que apago la palanca si es la UNICA opcion:
     * Forge no hace caso a la cruceta en un dialogo del mapa de un solo boton, y
     * apagado se quedaria sin forma de pulsarlo con ella. Con mas de uno, lo enciende
     * Forge. En el hilo de libGDX.
     */
    public static void remark() {
        final Actor a = unmarked;
        unmarked = null;
        if (a != null && !marked() && a.getStage() != null && a.getStage() == focusStage()
                && a.getParent() != null && a.getParent().getChildren().size == 1) {
            a.getStage().setKeyboardFocus(a);
        }
    }

    private static double clamp(final double v, final int size) {
        return Math.max(1, Math.min(v, Math.max(1, size - 2)));
    }

    @Override
    public void scroll(final int notches) {
        final InputProcessor now = Gdx.input.getInputProcessor();
        if (now != null) {
            now.scrolled(0, notches);
        }
    }

    @Override
    public void action(final PadAction action) {
        // Los demas botones son de Forge.
    }

    @Override
    public void connected(final Controller controller) {
    }

    @Override
    public void disconnected(final Controller controller) {
        if (pressed != null) {
            press(false);
        }
    }
}
