package forge.neo.ui;

import forge.game.card.CardView;
import forge.item.PaperCard;
import forge.neo.card.CardNode;
import javafx.scene.Group;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;

/**
 * Base de las pantallas de Rogue Commander: el contenido y DOS capas encima.
 *
 * <ul>
 *   <li>{@link #dialogs()}: lo que CONTESTA a la logica del modo (premios,
 *       eventos, bazar, cofre...). Solo una cosa a la vez: la logica espera.</li>
 *   <li>{@link #consult()}: lo que solo se MIRA (el mazo) mientras hay una
 *       pregunta abierta. Va por encima y al cerrarla vuelve la pregunta.</li>
 * </ul>
 *
 * <p>Son dos por el principio 10 de las notas de diseño: abrir algo de consulta en la
 * capa de las preguntas borra la pregunta de la pantalla, y la logica se queda
 * esperando una respuesta que ya no se puede dar.
 */
public class RogueScreen extends StackPane {

    private final Overlay dialogs = new Overlay();
    private final Overlay consult = new Overlay();

    public RogueScreen() {
        getStyleClass().addAll("rogue-screen");
        dialogs.setVisible(false);
        consult.setVisible(false);
        // Clic derecho en cualquier carta = la carta grande, como en todo el
        // juego. Faltaba (24-11-2026, Ana: "no puedo hacerlas grandes para
        // leerlas" en los premios). Ver NeoAppRogue.shown().
        CardZoom.install(this);
    }

    /** Pone el contenido de la pantalla, por debajo de las dos capas. */
    protected void setContent(final Region content) {
        getChildren().setAll(content, dialogs, consult);
    }

    public Overlay dialogs() {
        return dialogs;
    }

    public Overlay consult() {
        return consult;
    }

    /** Un plano como carta suelta (de pie: quien lo pinta lo gira). */
    protected static CardNode planeCard(final PaperCard plane, final double cardWidth) {
        final CardNode card = new CardNode(cardWidth);
        card.setRotationEnabled(false);
        card.setMouseTransparent(true);
        card.setCard(CardView.getCardForUi(plane));
        return card;
    }

    /** {@code showZoom}: el plano grande y en horizontal, en la capa de mirar (principio 10). */
    protected void showPlane(final PaperCard plane) {
        final double sceneW = getScene() == null ? 1280 : getScene().getWidth();
        final double sceneH = getScene() == null ? 720 : getScene().getHeight();
        // Girada, la carta mide (ancho x ASPECT) de ancho y su ancho de alto.
        final double cardW = Math.min(sceneH * 0.8, sceneW * 0.9 / CardNode.ASPECT);
        final Group turned = new Group(planeCard(plane, cardW));
        turned.setRotate(90);
        final StackPane box = new StackPane(new Group(turned));
        box.setMaxSize(Region.USE_PREF_SIZE, Region.USE_PREF_SIZE);
        box.setOnMouseClicked(e -> consult().hide());
        consult().setOnBackgroundClick(() -> consult().hide());
        consult().show(box);
    }
}
