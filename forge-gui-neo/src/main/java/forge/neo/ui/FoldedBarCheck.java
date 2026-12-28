package forge.neo.ui;

import java.util.Locale;
import java.util.concurrent.CountDownLatch;

import forge.neo.NeoSettings;
import javafx.application.Platform;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.layout.StackPane;
import javafx.stage.Stage;
import javafx.stage.StageStyle;

/**
 * Que tu barra <b>mida siempre lo mismo</b> con la columna de la derecha
 * plegada: {@code run.cmd foldedbarcheck}.
 *
 * <p>Ahi van dentro el prompt y los botones, y su alto se le cobra a la mesa
 * entera. Ha vuelto tres veces por tres sitios: el borde rojo (24-11-2026), el
 * prompt largo que no se iba (30-11-2026) y "Resolverlo todo", que ponia una
 * fila mas con dos cosas en el stack y dejaba la barra grande al vaciarse
 * (19-12-2026). Asi que esto monta la mesa DE VERDAD y pasa por lo que pasa en
 * un turno, en varios tamanyos y escalas.
 */
public final class FoldedBarCheck {

    private static final String QUIET = "Waiting for Alonso...";
    private static final String TURN = "YOUR TURN\nTurn 7 \u00b7 Main 1";
    private static final String STACK = "YOUR TURN\nTurn 7 \u00b7 Main 1\nOn the stack: 2";

    private static int passed;
    private static int failed;

    private FoldedBarCheck() {
    }

    public static void run() throws Exception {
        final CountDownLatch fx = new CountDownLatch(1);
        Platform.startup(fx::countDown);
        Platform.setImplicitExit(false);
        fx.await();

        final Throwable[] error = new Throwable[1];
        final CountDownLatch done = new CountDownLatch(1);
        final boolean wasFolded = NeoSettings.getBool(NeoSettings.SIDE_FOLDED, false);
        Platform.runLater(() -> {
            final Stage stage = new Stage(StageStyle.UNDECORATED);
            try {
                stage.setX(-6000);
                stage.setY(-6000);
                NeoSettings.setBool(NeoSettings.SIDE_FOLDED, true);
                // {ancho, alto, escala de Windows, escala del juego; 0 = Auto}
                size(stage, 1920, 1080, 1, 0);
                size(stage, 2560, 1440, 1, 0);
                size(stage, 3840, 2160, 1, 0);
                size(stage, 1536, 864, 1.25, 0);
                size(stage, 1920, 1080, 1, 1.5);
                size(stage, 1280, 720, 1, 1);
            } catch (final Throwable t) {
                error[0] = t;
            } finally {
                UiScale.setOverride(null);
                NeoSettings.setBool(NeoSettings.SIDE_FOLDED, wasFolded);
                stage.hide();
                done.countDown();
            }
        });
        done.await();
        Platform.exit();
        if (error[0] != null) {
            throw new IllegalStateException(error[0]);
        }
        System.out.printf("%n  %d bien, %d mal%n", passed, failed);
        if (failed > 0) {
            throw new IllegalStateException(failed + " veces la barra cambia de alto o corta un boton");
        }
    }

    private static void size(final Stage stage, final double w, final double h, final double windows,
                             final double scale) {
        UiScale.setOverride(scale > 0 ? scale : null);
        UiScale.setScreenSize(w, h);
        final String style = UiScale.rootStyle(h);
        final TableScreen table = new TableScreen(110, 300);
        final Scene scene = new Scene(new StackPane(), w, h);
        scene.getStylesheets().add(FoldedBarCheck.class.getResource("/forge/neo/neo.css").toExternalForm());
        table.setStyle(style);
        scene.setRoot(table);
        stage.setScene(scene);
        stage.sizeToScene();
        stage.show();
        stage.setRenderScaleX(windows);
        stage.setRenderScaleY(windows);

        final ActionBar bar = table.getActionBar();
        final String where = String.format(Locale.ROOT, "%.0fx%.0f, Windows %.0f%%, escala %s", w, h,
                windows * 100, scale > 0 ? String.valueOf(scale) : "Auto");

        step(bar, QUIET, "OK", "Cancel", null, null);
        final double quiet = height(table);
        step(bar, TURN, "OK", "End turn", null, null);
        final double turn = height(table);
        step(bar, STACK, "OK", "Undo", "Resolve all (2)", null);
        final double stack = height(table);
        final boolean fits = buttonsFit(bar);
        step(bar, "Use this ability?", "Yes", "No", null, "Yes to all (12)");
        final double yes = height(table);
        // La pregunta de Kotis: "Ver la carta" y "Si a todo" a la vez.
        step(bar, "Do you want to play Finale of Revelation?", "Yes", "No", null, "Yes to all (12)");
        bar.setSeeCards("See the card", () -> { });
        final double see = height(table);
        final boolean seeFits = buttonsFit(bar);
        bar.setSeeCards(null, null);
        step(bar, STACK, "Verrechnen", "R\u00fcckg\u00e4ngig", "Alles verrechnen (12)", null);
        final double german = height(table);
        final boolean germanFits = buttonsFit(bar);
        // Manteniendo el boton de pararse, esperando y ya parado (28-12-2026).
        step(bar, QUIET, "OK", "Cancel", null, null);
        bar.setHolding(true);
        final double held = height(table);
        step(bar, STACK, "OK", "Undo", "Resolve all (2)", null);
        bar.setHolding(true);
        final double heldStack = height(table);
        bar.setHolding(false);
        step(bar, TURN, "OK", "End turn", null, null);
        final double after = height(table);
        check(same(quiet, held, heldStack), String.format(Locale.ROOT,
                "%s: ni manteniendo el boton de pararse (%.1f, %.1f)", where, held, heldStack));
        check(same(quiet, turn, stack, yes, see, german, after), String.format(Locale.ROOT,
                "%s: la barra no cambia de alto (esperando %.1f, tu turno %.1f, \"Resolverlo todo\" %.1f, "
                        + "\"Si a todo\" %.1f, con \"Ver la carta\" %.1f, en aleman %.1f, stack vacio %.1f)",
                where, quiet, turn, stack, yes, see, german, after));
        check(fits && seeFits && germanFits, where + ": los botones salen enteros");

        // Y lo raro crece solo mientras esta (30-11-2026).
        bar.setPrompt(String.join("\n", java.util.Collections.nCopies(12, "Each opponent reveals a card.")));
        final double big = height(table);
        step(bar, TURN, "OK", "End turn", null, null);
        check(big > after + 1 && same(after, height(table)),
                where + ": un prompt de doce lineas la agranda (" + Math.round(big) + ") y luego vuelve");
    }

    private static void step(final ActionBar bar, final String prompt, final String ok, final String cancel,
                             final String resolveAll, final String yesToAll) {
        bar.setPrompt(prompt);
        bar.setButtons(ok, cancel, true, true);
        bar.setResolveAll(resolveAll, null, () -> { });
        bar.setYesToAll(yesToAll, null, () -> { });
    }

    private static double height(final TableScreen table) {
        for (int i = 0; i < 6; i++) {
            table.applyCss();
            table.layout();
        }
        return table.getSelfBar().getHeight();
    }

    private static boolean same(final double... h) {
        for (final double v : h) {
            if (Math.abs(v - h[0]) > 0.5) {
                return false;
            }
        }
        return true;
    }

    /** Cada boton visible, con su texto entero y dentro de la caja. */
    private static boolean buttonsFit(final ActionBar bar) {
        for (final Node n : bar.lookupAll(".button")) {
            if (n instanceof Button b && b.isVisible() && b.isManaged()) {
                final double right = bar.sceneToLocal(b.localToScene(b.getLayoutBounds())).getMaxX();
                if (b.getWidth() < b.prefWidth(-1) - 1 || right > bar.getWidth() + 1) {
                    System.out.printf(Locale.ROOT, "      cortado: %s (%.1f de %.1f, acaba en %.1f de %.1f)%n",
                            b.getText(), b.getWidth(), b.prefWidth(-1), right, bar.getWidth());
                    return false;
                }
            }
        }
        return true;
    }

    private static void check(final boolean ok, final String what) {
        System.out.println((ok ? "  [BIEN] " : "  [MAL]  ") + what);
        if (ok) {
            passed++;
        } else {
            failed++;
        }
    }
}
