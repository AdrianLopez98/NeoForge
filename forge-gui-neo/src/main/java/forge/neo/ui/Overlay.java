package forge.neo.ui;

import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;

/**
 * Capa oscurecida por encima de la mesa, para los dialogos.
 *
 * <p>Cuando el motor te pide algo que no cabe en la mesa (elige 2 de estas 7
 * cartas, ordena estos triggers, reparte dano) se levanta esta capa. Oscurece
 * el fondo para que quede claro que el juego esta esperando por ti, que es lo
 * que hace Arena.
 *
 * <p>Mientras esta visible se traga los clicks: el motor esta bloqueado
 * esperando una respuesta concreta y clicar la mesa por detras no haria nada
 * util.
 */
public class Overlay extends StackPane {

    public Overlay() {
        getStyleClass().add("overlay");
        setAlignment(Pos.CENTER);
        setPadding(new Insets(40));
        setVisible(false);
        setManaged(false);
        // Traga los clicks que no vayan al dialogo.
        setPickOnBounds(true);
        // Donde EMPEZO el clic. JavaFX manda el MOUSE_CLICKED al antepasado
        // comun de donde se pulso y donde se solto: pulsar en el campo de un
        // dialogo, arrastrar para seleccionar el texto y soltar fuera le llega
        // a ESTA capa como si se hubiera clicado el fondo (Discord, 21-12-2026:
        // "the modal closes before the user can type"). En el filtro, que va
        // antes que nadie: un campo de texto se come su MOUSE_PRESSED.
        addEventFilter(javafx.scene.input.MouseEvent.MOUSE_PRESSED,
                e -> pressedInside = e.getTarget() != this);
        setOnMouseClicked(e -> {
            e.consume();
            final boolean startedInside = pressedInside;
            pressedInside = false;
            // SOLO cuenta como "click fuera" si de verdad se ha clicado el
            // fondo. Un click en un boton del dialogo BURBUJEA hasta aqui, y
            // sin esta comprobacion se trataba tambien como click de fondo: si
            // ese boton abria otro dialogo, el mismo click lo cerraba acto
            // seguido. Sintoma real: "cambiar edicion no hace nada".
            if (e.getTarget() == this && !startedInside && onBackgroundClick != null) {
                onBackgroundClick.run();
            }
        });
    }

    private Runnable onBackgroundClick;

    /** El ultimo clic empezo dentro del dialogo (ver el constructor). */
    private boolean pressedInside;

    /**
     * Que hacer al clicar fuera del contenido.
     *
     * <p>Por defecto no hace nada: un dialogo que el motor esta esperando NO se
     * puede cerrar clicando al lado. Solo lo usa la carta ampliada, que es pura
     * consulta y se cierra a la minima.
     */
    public void setOnBackgroundClick(final Runnable handler) {
        this.onBackgroundClick = handler;
    }

    /**
     * Escape fuera de partida: cierra la capa de mas arriba que se cierra
     * clicando fuera, igual que ese clic.
     *
     * <p>Discord, 11-10-2026, con el menu de una carta del constructor delante:
     * <i>"make it so pressing esc in tabs like this work as hitting close
     * instead of opening the config tab"</i>. Escape abria los ajustes por
     * encima de lo que el jugador estaba mirando. Lo que se deja cerrar con un
     * clic al lado (un menu, una consulta) se cierra con Escape; lo que espera
     * una respuesta no tiene ese clic y no se toca.
     *
     * <p>"De mas arriba" es la ultima en el orden del arbol: la que JavaFX
     * pinta encima.
     *
     * @return si ha cerrado alguna; si no, Escape sigue siendo lo de siempre
     */
    public static boolean dismissTopmost(final javafx.scene.Parent root) {
        final Overlay top = topmostDismissable(root, null);
        if (top == null) {
            return false;
        }
        top.onBackgroundClick.run();
        return true;
    }

    private static Overlay topmostDismissable(final javafx.scene.Node node, final Overlay found) {
        if (node == null || !node.isVisible()) {
            return found;
        }
        Overlay top = found;
        if (node instanceof Overlay o && o.onBackgroundClick != null && o.getContent() != null) {
            top = o;
        }
        if (node instanceof javafx.scene.Parent p) {
            for (final javafx.scene.Node child : p.getChildrenUnmodifiable()) {
                top = topmostDismissable(child, top);
            }
        }
        return top;
    }

    /** Muestra un dialogo centrado. */
    public void show(final Region content) {
        showWith(content, !peekOnRequest);
    }

    /**
     * Como {@link #show}, y ESTE dialogo se puede apartar para mirar la mesa
     * aunque la capa solo lo ofrezca a quien lo pide ({@link #setPeekOnRequest}).
     * Lo usa el reparto del ataque (Ana, 20-12-2026: <i>"que sea accesible el
     * ver las mesas de los rivales a los que vas a atacar"</i>).
     */
    public void showPeekable(final Region content) {
        showWith(content, true);
    }

    private void showWith(final Region content, final boolean pill) {
        setPeeking(false);
        peekNow = peekable && pill;
        getChildren().setAll(content);
        if (peekNow) {
            getChildren().add(peekPill);
        }
        setVisible(true);
        setManaged(true);
        toFront();
    }

    public void hide() {
        setPeeking(false);
        peekNow = false;
        getChildren().clear();
        setVisible(false);
        setManaged(false);
    }

    // ---------- mirar la mesa sin contestar ----------

    /**
     * Si esta capa ofrece "Ver la mesa".
     *
     * <p>Pedido jugando: con un tutor, lo que buscas depende de lo que hay en la
     * mesa, y el dialogo la tapa entera. Solo la capa de los dialogos de la
     * partida lo activa; la carta ampliada y los menus no.
     */
    private boolean peekable;
    private boolean peeking;
    /** Si el dialogo de AHORA lleva la pastilla (ver {@link #setPeekOnRequest}). */
    private boolean peekNow;
    /**
     * La capa del menu lleva de todo (zonas, chat, la pila abierta): ahi la
     * pastilla solo sale en el dialogo que la pide con {@link #showPeekable}.
     */
    private boolean peekOnRequest;

    public void setPeekOnRequest(final boolean on) {
        this.peekOnRequest = on;
    }
    private final javafx.scene.control.Label peekPill = new javafx.scene.control.Label();
    private String peekText = "";
    private String backText = "";

    public void setPeekable(final String peek, final String back) {
        this.peekable = true;
        this.peekText = peek;
        this.backText = back;
        // Una etiqueta y no un boton: un boton se queda el foco y el siguiente
        // Espacio lo "pulsaria" en vez de ir al dialogo.
        peekPill.getStyleClass().add("peek-pill");
        UiScale.fixedFont(peekPill, 13);
        peekPill.setText(peek);
        StackPane.setAlignment(peekPill, Pos.TOP_CENTER);
        // En la franja del margen, por encima del dialogo y sin taparlo.
        peekPill.setTranslateY(-30);
        peekPill.setOnMouseClicked(e -> {
            e.consume();
            setPeeking(!peeking);
        });
    }

    /**
     * El dialogo se esconde pero SIGUE ahi, con lo que llevaras marcado: la
     * capa deja de oscurecer y de tragarse el raton (menos la pastilla de
     * volver), y la mesa se puede mirar, ampliar y abrir sus zonas. Nada de
     * eso contesta al motor, que sigue esperando este dialogo.
     *
     * <p>{@link #isShowing()} sigue diciendo que si a proposito: los atajos de
     * partida (Espacio pasa la prioridad) no pueden despertarse mientras hay
     * una pregunta sin contestar.
     */
    public void setPeeking(final boolean on) {
        if (!peekNow || peeking == on) {
            return;
        }
        peeking = on;
        for (final javafx.scene.Node n : getChildren()) {
            if (n != peekPill) {
                n.setVisible(!on);
            }
        }
        // Sin fondo NI recogida por limites: el raton atraviesa la capa.
        setStyle(on ? "-fx-background-color: null;" : "");
        setPickOnBounds(!on);
        peekPill.setText(on ? backText : peekText);
        peekPill.pseudoClassStateChanged(PEEKING, on);
        // Mirando, mas grande: es lo unico que te devuelve a la pregunta. El
        // tamanyo va en linea (UiScale), que el CSS no lo pisaria.
        peekPill.setStyle("");
        UiScale.fixedFont(peekPill, on ? 15 : 13);
    }

    public boolean isPeeking() {
        return peeking;
    }

    private static final javafx.css.PseudoClass PEEKING =
            javafx.css.PseudoClass.getPseudoClass("peeking");

    public boolean isShowing() {
        return isVisible();
    }

    /**
     * Lo que esta ensenyando ahora mismo, o {@code null}.
     *
     * <p>La pastilla de "ver la mesa" no cuenta: es cromo de la capa, no el
     * contenido. Lo pregunta {@code TableScreen} para saber si el dialogo que
     * el motor espera sigue puesto o se lo ha llevado algo por delante.
     */
    public Region getContent() {
        for (final javafx.scene.Node n : getChildren()) {
            if (n != peekPill && n instanceof Region r) {
                return r;
            }
        }
        return null;
    }
}
