package forge.neo.ui;

import java.util.List;
import java.util.function.Supplier;

import javafx.stage.Stage;
import javafx.stage.WindowEvent;

/**
 * Preguntar antes de cerrar la ventana con una partida a medias.
 *
 * <p>Idea sacada del fork de un jugador (08-12-2026): la X de la ventana o
 * Alt+F4 cerraban el juego al instante, con la partida dentro y sin una
 * palabra. Es el principio 6 otra vez: cerrar no se deshace, asi que lo que hay
 * que arreglar es el gesto. Solo la Aventura preguntaba, y en su propia ventana
 * ({@code adventure.NeoWindow}).
 *
 * <p>Lo que importa del diseño, y en que se aparta del fork:
 *
 * <ul>
 *   <li><b>Solo con una partida en juego.</b> En el menu, mirando una
 *       repeticion, viendo a las IA o con la partida ya acabada no hay nada que
 *       perder y la X cierra como siempre. Lo decide {@code atStake}, que lee la
 *       pantalla de AHORA en cada intento (principio 11: esto cuelga de la
 *       {@code Stage}, que vive mas que cualquier mesa, y no agarra ninguna).</li>
 *   <li><b>Dentro de la ventana, en la capa de consulta</b> (la del menu de
 *       pausa), no en una ventana nueva ni en la capa de los dialogos del
 *       motor: lo que el motor este preguntando sigue ahi debajo (principio
 *       10), y en pantalla completa una ventana aparte se esconde detras.</li>
 *   <li><b>Lo seguro marcado</b>: "Seguir jugando" es el boton principal y va
 *       a la derecha; "Cerrar" a la izquierda (principios 6b y 12).</li>
 *   <li><b>Cerrar hace lo mismo que hacia la X</b>: {@code stage.close()}, que
 *       no vuelve a pasar por aqui (JavaFX solo manda
 *       {@code WINDOW_CLOSE_REQUEST} cuando lo pide el sistema). No es un
 *       camino nuevo de abandonar la partida: es el de siempre, con pregunta.</li>
 * </ul>
 *
 * <p><b>Ante la duda, cierra.</b> Si la mesa no es la raiz de la escena (algo
 * la tapa: la vista previa de una expansion, el tutorial) no se pregunta,
 * porque la pregunta saldria debajo y la ventana se quedaria sin cerrar. Y con
 * la pregunta ya puesta, una segunda X cierra.
 *
 * <p>Los cierres del propio programa (relanzar para cambiar de idioma o para
 * actualizar, {@code --snapshot}, los comprobadores) salen por
 * {@code Platform.exit()} y no generan esa peticion: no se enteran de esto.
 *
 * <p>Ajuste: {@link #SETTING}, encendido de fabrica. Prueba:
 * {@code run.cmd ui --live --snapshot=f.png -Dneo.closeGuard.fire=6}.
 */
public final class CloseGuard {

    /** Preguntar antes de cerrar con una partida en juego. Encendido de fabrica. */
    public static final String SETTING = "askBeforeClosing";

    private CloseGuard() {
    }

    /** Si esta encendido. */
    public static boolean enabled() {
        return forge.neo.NeoSettings.getBool(SETTING, true);
    }

    /**
     * Engancha la pregunta a la ventana principal.
     *
     * @param atStake la capa donde preguntar si ahora mismo hay una partida que
     *     se perderia al cerrar, o {@code null} si no la hay
     */
    public static void install(final Stage stage, final Supplier<Overlay> atStake) {
        stage.addEventFilter(WindowEvent.WINDOW_CLOSE_REQUEST, e -> {
            if (!enabled()) {
                return;
            }
            final Overlay layer;
            try {
                layer = atStake.get();
            } catch (final RuntimeException ex) {
                // Una pregunta que revienta no puede dejar la ventana sin cerrar.
                System.err.println("[neo] CloseGuard: " + ex);
                return;
            }
            // Sin partida, o con la pregunta ya puesta: cierra. La segunda X es
            // la valvula de escape (principio 7): si por lo que sea la pregunta
            // no se ve, insistir cierra igual.
            if (layer == null || layer.isShowing() && layer.getContent() instanceof Asking) {
                return;
            }
            e.consume();
            ask(stage, layer);
        });
        // -Dneo.closeGuard.fire=SEGUNDOS: pide cerrar como lo haria la X, para
        // capturar la pregunta sin raton.
        final Integer fire = Integer.getInteger("neo.closeGuard.fire");
        if (fire != null) {
            final javafx.animation.PauseTransition later =
                    new javafx.animation.PauseTransition(javafx.util.Duration.seconds(fire));
            later.setOnFinished(ev -> stage.fireEvent(
                    new WindowEvent(stage, WindowEvent.WINDOW_CLOSE_REQUEST)));
            later.play();
        }
    }

    /** El dialogo, con su clase propia para no abrirlo dos veces. */
    private static final class Asking extends ConfirmDialog {
        Asking(final List<String> options, final java.util.function.Consumer<Integer> onChoice) {
            super(forge.neo.NeoText.get("closeGuard.title"),
                    forge.neo.NeoText.get("closeGuard.message"), options, 1, onChoice);
        }
    }

    private static void ask(final Stage stage, final Overlay layer) {
        final List<String> options = List.of(
                forge.neo.NeoText.get("closeGuard.close"),
                forge.neo.NeoText.get("closeGuard.stay"));
        final Asking dialog = new Asking(options, i -> {
            layer.hide();
            if (i == 0) {
                stage.close();
            }
        });
        layer.show(dialog);
        // El foco en lo seguro: un Enter o un Espacio de inercia no cierra.
        javafx.application.Platform.runLater(() -> dialog.option(1).requestFocus());
        // -Dneo.closeGuard.answer=close|stay: contesta solo al segundo, para
        // probar que "Cerrar" cierra de verdad (y suelta el cerrojo).
        final String answer = System.getProperty("neo.closeGuard.answer");
        if (answer != null) {
            final javafx.animation.PauseTransition later =
                    new javafx.animation.PauseTransition(javafx.util.Duration.seconds(1));
            later.setOnFinished(ev -> dialog.option("close".equals(answer) ? 0 : 1).fire());
            later.play();
        }
    }
}
