package forge.neo.pad;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import forge.neo.ui.ChoiceDialog;
import javafx.application.Platform;
import javafx.scene.Scene;
import javafx.scene.control.Button;

/**
 * El triangulo (Y) del mando en una ventana de elegir ({@code run.cmd padconfirmcheck}).
 *
 * <p>Confirma lo que TU has marcado y nada mas: Y es tambien "pasar", asi que con
 * nada marcado, o solo con lo que venia marcado, no puede contestar al motor.
 */
public final class PadConfirmCheck {

    private static int bad;

    private PadConfirmCheck() {
    }

    public static int run() {
        final CountDownLatch done = new CountDownLatch(1);
        final Runnable body = () -> {
            try {
                checks();
            } catch (final Throwable t) {
                t.printStackTrace();
                bad++;
            } finally {
                done.countDown();
            }
        };
        try {
            Platform.startup(body);
        } catch (final IllegalStateException yaArrancado) {
            Platform.runLater(body);
        }
        try {
            if (!done.await(60, TimeUnit.SECONDS)) {
                bad++;
                System.out.println("  MAL no ha terminado");
            }
        } catch (final InterruptedException e) {
            bad++;
        }
        System.out.println(bad == 0 ? "OK" : bad + " MAL");
        Platform.exit();
        return bad == 0 ? 0 : 1;
    }

    private static void checks() {
        final List<List<String>> said = new ArrayList<>();

        ChoiceDialog<String> d = dialog(1, 1, null, said);
        check(!d.pressFromPad() && said.isEmpty(), "sin marcar nada, Y no contesta");
        option(d, "Bosque").fire();
        check(d.pressFromPad() && said.equals(List.of(List.of("Bosque"))), "marcada una, Y la confirma: " + said);

        said.clear();
        d = dialog(0, 2, null, said);
        check(!d.pressFromPad() && said.isEmpty(), "\"hasta dos\" sin marcar: Y no contesta \"ninguna\"");
        option(d, "Isla").fire();
        option(d, "Isla").fire();
        check(!d.pressFromPad() && said.isEmpty(), "marcada y desmarcada: tampoco");

        said.clear();
        d = dialog(2, 2, null, said);
        option(d, "Isla").fire();
        check(!d.pressFromPad() && said.isEmpty(), "faltan por elegir: Y no contesta");
        option(d, "Llanura").fire();
        check(d.pressFromPad() && said.equals(List.of(List.of("Isla", "Llanura"))), "completas: Y confirma " + said);

        said.clear();
        d = dialog(1, 1, List.of("Bosque"), said);
        check(!d.pressFromPad() && said.isEmpty(), "lo que venia marcado no se confirma solo");
        option(d, "Isla").fire();
        check(d.pressFromPad() && said.equals(List.of(List.of("Isla"))), "cambiada a mano, si: " + said);

        said.clear();
        d = dialog(0, 0, null, said);
        check(d.pressFromPad() && said.size() == 1, "solo para mirar: Y es \"Entendido\"");
    }

    private static ChoiceDialog<String> dialog(final int min, final int max, final List<String> marked,
                                               final List<List<String>> said) {
        final ChoiceDialog<String> d = new ChoiceDialog<>("Elige", List.of("Bosque", "Isla", "Llanura"),
                min, max, o -> o, 120, marked, r -> said.add(new ArrayList<>(r)));
        new Scene(d, 900, 600);
        d.applyCss();
        d.layout();
        return d;
    }

    private static Button option(final ChoiceDialog<String> d, final String text) {
        return d.lookupAll(".choice-item").stream().filter(n -> n instanceof Button b && text.equals(b.getText()))
                .map(n -> (Button) n).findFirst().orElseThrow();
    }

    private static void check(final boolean ok, final String what) {
        System.out.println((ok ? "  OK  " : "  MAL ") + what);
        if (!ok) {
            bad++;
        }
    }
}
