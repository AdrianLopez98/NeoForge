package forge.neo.ui;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;

import forge.neo.NeoText;
import javafx.application.Platform;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.ScrollPane;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.StackPane;
import javafx.stage.Stage;
import javafx.stage.StageStyle;

/**
 * Que las rejillas que se paginan a lo que cabe ({@link Pager#fitTo}) <b>se
 * queden quietas</b>: {@code run.cmd pagercheck}.
 *
 * <p>Discord, 18-12-2026: en "Draft nuevo", al pasar de "Mezclar" o "Un cubo" a
 * "Bloque", la rejilla se quedaba vacia y el numero de paginas bailaba sin
 * parar, hasta cambiar el tamanyo de la ventana. Dependia del alto exacto del
 * hueco, asi que probar un tamanyo no demuestra nada: esto monta la pantalla DE
 * VERDAD y recorre muchos altos, varias escalas (la del juego Y la de Windows, que
 * es la que lo provocaba) y los cambios de pestanya,
 * colocando hasta que deja de moverse. Si a las {@value #SETTLE} vueltas la
 * rejilla sigue cambiando, es el bucle.
 */
public final class PagerCheck {

    private static final int SETTLE = 40;

    private static Stage stage;
    private static int passed;
    private static int failed;

    private PagerCheck() {
    }

    public static void run() throws Exception {
        final CountDownLatch fx = new CountDownLatch(1);
        Platform.startup(fx::countDown);
        Platform.setImplicitExit(false);
        fx.await();

        final Throwable[] error = new Throwable[1];
        final CountDownLatch done = new CountDownLatch(1);
        Platform.runLater(() -> {
            try {
                stage = new Stage(StageStyle.UNDECORATED);
                stage.setX(-6000);
                stage.setY(-6000);
                // {ancho, alto de, alto a, escala de Windows, escala del juego}.
                // Las medidas son las de DENTRO de la ventana: 2560x1440 con
                // Windows al 125% son 2048x1152, el caso de Discord.
                sweep(2048, 1080, 1152, 1.25, 1.5);
                sweep(2048, 1080, 1152, 1.25, 1);
                sweep(1707, 890, 960, 1.5, 1.25);
                sweep(1536, 800, 864, 1.25, 1);
                sweep(1463, 760, 823, 1.75, 1);
                sweep(1920, 1000, 1080, 1, 1);
                sweep(2560, 1370, 1440, 1, 1.5);
                stage.hide();
            } catch (final Throwable t) {
                error[0] = t;
            } finally {
                UiScale.setOverride(null);
                done.countDown();
            }
        });
        done.await();
        // Sin esto, si algo sale mal el proceso se queda abierto: el hilo de
        // JavaFX sigue vivo y la bateria lo da por colgado.
        Platform.exit();
        if (error[0] != null) {
            throw new IllegalStateException(error[0]);
        }
        System.out.println();
        System.out.printf("  %d bien, %d mal%n", passed, failed);
        if (failed > 0) {
            throw new IllegalStateException(failed + " rejillas que no se quedan quietas");
        }
    }

    /** Una ventana, por muchos altos: en cada uno, los cambios de pestanya. */
    private static void sweep(final double width, final int from, final int to, final double windows,
                              final double scale) {
        UiScale.setOverride(scale);
        int transitions = 0;
        int empty = 0;
        final List<String> loops = new ArrayList<>();
        for (int height = from; height <= to; height += 3) {
            // Antes de montarla, como en la app: UiScale.px sale de aqui.
            final String style = UiScale.rootStyle(height);
            final DraftSetupScreen screen = newScreen();
            final Scene scene = new Scene(new StackPane(), width, height);
            final var css = PagerCheck.class.getResource("/forge/neo/neo.css");
            scene.getStylesheets().add(css.toExternalForm());
            screen.setStyle(style);
            scene.setRoot(screen);
            stage.setScene(scene);
            stage.sizeToScene();
            stage.show();
            // La escala de Windows, sin depender del monitor: es con la que
            // JavaFX redondea las medidas, y el bucle nacia de ese redondeo.
            stage.setRenderScaleX(windows);
            stage.setRenderScaleY(windows);
            settle(screen);
            // Todas las parejas "de una pestanya a otra": lo que falla depende
            // de la anterior (el alto de casilla que se aprendio en ella).
            final String[] tabs = {"draftNew.mix", "draftNew.block", "draftNew.cube", "draftNew.block",
                    "draftNew.oneSet", "draftNew.mix", "draftNew.allCards", "draftNew.block"};
            for (int i = 0; i < tabs.length; i++) {
                button(screen, NeoText.get(tabs[i])).fire();
                transitions++;
                final boolean quiet = settle(screen);
                if (!quiet) {
                    loops.add((i == 0 ? "inicio" : tabs[i - 1]) + " -> " + tabs[i] + " con " + height + " de alto");
                } else if (!"draftNew.allCards".equals(tabs[i]) && grid(screen).getChildren().isEmpty()) {
                    empty++;
                }
            }
            // Se saca de la escena, como al salir en la app: es lo que para su reloj (el
            // del draft diario). Sin esto cada pantalla se queda viva y no cabe en 2 GB.
            scene.setRoot(new StackPane());
        }
        final String where = (int) width + " de ancho, Windows " + Math.round(windows * 100) + "%, juego "
                + Math.round(scale * 100) + "%";
        check(where + ": " + transitions + " cambios de pestanya y la rejilla se queda quieta"
                + (loops.isEmpty() ? "" : " (NO en " + loops.size() + ": "
                        + String.join(" | ", loops.subList(0, Math.min(4, loops.size()))) + ")"), loops.isEmpty());
        check(where + ": ninguna rejilla acaba vacia" + (empty == 0 ? "" : " (" + empty + ")"), empty == 0);
    }

    /** Coloca hasta que se para. False si a las {@link #SETTLE} vueltas sigue moviendose. */
    private static boolean settle(final Parent root) {
        String last = null;
        int still = 0;
        for (int i = 0; i < SETTLE; i++) {
            root.applyCss();
            root.layout();
            final FlowPane grid = grid(root);
            final String now = grid.getChildren().size() + "/" + System.identityHashCode(
                    grid.getChildren().isEmpty() ? grid : grid.getChildren().get(0)) + "/" + grid.getHeight();
            still = now.equals(last) ? still + 1 : 0;
            if (still >= 5) {
                return true;
            }
            last = now;
        }
        return false;
    }

    private static FlowPane grid(final Node root) {
        for (final Node n : root.lookupAll(".dialog-scroll")) {
            if (n instanceof ScrollPane s && s.getContent() instanceof FlowPane f) {
                return f;
            }
        }
        throw new IllegalStateException("la pantalla no tiene rejilla");
    }

    private static Button button(final Parent root, final String text) {
        for (final Node n : root.lookupAll(".button")) {
            if (n instanceof Button b && text.equals(b.getText())) {
                return b;
            }
        }
        throw new IllegalStateException("no hay boton \"" + text + "\"");
    }

    private static DraftSetupScreen newScreen() {
        return new DraftSetupScreen(new DraftSetupScreen.Actions() {
            @Override
            public void start(final forge.card.CardEdition edition) {
            }

            @Override
            public void startCube(final String cubeName) {
            }

            @Override
            public void startMix(final forge.neo.draft.PackMix mix) {
            }

            @Override
            public void back() {
            }

            @Override
            public void editNeighbors() {
            }
        });
    }

    private static void check(final String what, final boolean ok) {
        System.out.println((ok ? "  [BIEN] " : "  [MAL]  ") + what);
        if (ok) {
            passed++;
        } else {
            failed++;
        }
    }
}
