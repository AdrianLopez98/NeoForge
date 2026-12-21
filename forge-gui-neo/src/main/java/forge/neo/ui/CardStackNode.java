package forge.neo.ui;

import java.util.ArrayList;
import java.util.List;

import forge.game.card.CardView;
import forge.neo.card.CardNode;
import javafx.geometry.Pos;
import javafx.scene.control.Label;
import javafx.scene.layout.Pane;
import javafx.scene.paint.Color;
import javafx.scene.shape.Rectangle;

/**
 * Un hueco del campo de batalla: una carta suelta, o una pila de fichas
 * identicas con su contador.
 *
 * <p>Como en Arena: la pila se dibuja como la carta de delante con dos bordes
 * asomando por detras, y una insignia "x11" en la esquina. Ocupa el sitio de
 * una sola carta pase lo que pase, que es justo lo que evita que un mazo de
 * fichas inunde la mesa.
 */
public class CardStackNode extends Pane {

    /** Cuantas cartas "de atras" se dibujan como mucho. */
    private static final int MAX_SHADOWS = 2;

    /** Tamano de lo enganchado respecto a la carta anfitriona. */
    private static final double ATTACH_SCALE = 0.42;

    /**
     * Que parte de lo enganchado se mete DEBAJO de la anfitriona.
     *
     * <p>Poca, y a proposito: lo justo para que se lea como algo pegado a esa
     * criatura y no como una carta suelta de la fila. Lo demas asoma por abajo.
     *
     * <p>Y siempre por DETRAS. Un equipo no puede taparle nada a la criatura
     * que equipa — ni el arte, ni el nombre, ni el numero de la esquina, que es
     * el que mas se mira de toda la mesa. Va debajo, como en Arena.
     */
    private static final double ATTACH_TUCK = 0.18;

    private final CardNode front;
    private final Rectangle[] shadows = new Rectangle[MAX_SHADOWS];
    private final Label count = new Label();

    /**
     * Cuanto de esta pila se VE, de izquierda a derecha, cuando la fila no
     * cabe y la de al lado se monta encima (itch.io, 04-10-2026, con captura:
     * <i>"can this number be put on top instead of being able to be buried
     * like this?"</i>). El "xN" iba en la esquina de arriba a la derecha de la
     * carta entera, que es justo lo primero que tapa la vecina; ahora va en la
     * esquina de la parte visible. Lo pone {@code BattlefieldPane}; fuera de
     * una fila apretada no hay tope.
     */
    private double visibleWidth = Double.MAX_VALUE;

    public void setVisibleWidth(final double width) {
        final double w = width <= 0 ? Double.MAX_VALUE : width;
        if (w != visibleWidth) {
            visibleWidth = w;
            layoutAutoTap();
            requestLayout();
        }
    }
    private final int size;

    private double cardWidth;

    public CardStackNode(final double cardWidth, final CardView card, final int size) {
        // Arabe (de derecha a izquierda): esto se dibuja como siempre. Ver Rtl.
        Rtl.keepLtr(this);
        this.size = size;
        this.front = new CardNode(cardWidth);
        // Solo el arte (CardNode.ART_ONLY) vale en la mesa; en la zona de mando,
        // que tambien usa esto, lo descarta el propio nodo por la zona.
        this.front.setArtOnlyEligible(true);
        this.front.setCard(card);

        setPickOnBounds(false);

        for (int i = 0; i < MAX_SHADOWS; i++) {
            final Rectangle r = new Rectangle();
            r.setFill(Color.rgb(20, 25, 32));
            r.setStroke(Color.rgb(0, 0, 0, 0.8));
            r.setStrokeWidth(1);
            r.setVisible(size > i + 1);
            shadows[i] = r;
            getChildren().add(r);
        }
        getChildren().add(front);

        count.getStyleClass().add("stack-count");
        count.setAlignment(Pos.CENTER);
        count.setText("x" + size);
        count.setVisible(size > 1);
        count.setMouseTransparent(true);
        getChildren().add(count);
        // Con el raton encima la carta se pone delante de todo (viewOrder -1)
        // y crece, y el "xN" se quedaba DEBAJO, tapado: justo cuando vas a
        // clicarlo (22-10-2026, eligiendo cuantas fichas). Siempre por encima
        // de la carta, y siguiendola al crecer y al subir.
        count.setViewOrder(-2);
        front.scaleXProperty().addListener((o, a, b) -> followFront());
        front.translateXProperty().addListener((o, a, b) -> followFront());
        front.translateYProperty().addListener((o, a, b) -> followFront());

        setCardWidth(cardWidth);

        // Apilado, lo enganchado se abre en abanico al pasar el raton (ver
        // AttachFan). Solo en la mesa: fuera de ella no hay abanico.
        front.hoverProperty().addListener((o, was, is) -> {
            if (!stacked() || attachments.isEmpty()) {
                return;
            }
            final AttachFan fan = fan();
            if (fan != null) {
                if (is) {
                    fan.open(this);
                } else {
                    fan.leaving(this);
                }
            }
        });
    }

    /** El abanico de la mesa en la que esta esta pila, si esta en una. */
    private AttachFan fan() {
        for (javafx.scene.Parent p = getParent(); p != null; p = p.getParent()) {
            if (p instanceof TableScreen t) {
                return t.attachFan();
            }
        }
        return null;
    }

    /** Lo enganchado esta prestado al abanico ({@link AttachFan}). */
    private boolean lent;

    /**
     * Presta lo enganchado al abanico: salen de esta pila y las pone el. Vacio
     * si no va apilado o no hay nada.
     */
    List<CardNode> lendAttachments() {
        if (lent || !stacked() || attachments.isEmpty()) {
            return List.of();
        }
        lent = true;
        getChildren().removeAll(attachments);
        return new ArrayList<>(attachments);
    }

    /** Y las devuelve: vuelven escondidas detras de la carta. */
    void takeBackAttachments(final List<CardNode> nodes) {
        lent = false;
        for (final CardNode n : nodes) {
            if (attachments.contains(n) && n.getParent() == null) {
                getChildren().add(n);
            }
        }
        layoutAttachments();
    }

    /**
     * Lleva el "xN" a donde queda su esquina en la carta ampliada: la carta
     * crece desde su centro, asi que un punto p acaba en c + zoom·(p − c), mas
     * lo que haya subido.
     */
    private void followFront() {
        final double zoom = front.getScaleX();
        final double cx = front.getLayoutX() + front.getWidth() / 2;
        final double cy = front.getLayoutY() + front.getHeight() / 2;
        final double bx = count.getLayoutX() + count.getWidth() / 2;
        final double by = count.getLayoutY() + count.getHeight() / 2;
        count.setScaleX(zoom);
        count.setScaleY(zoom);
        count.setTranslateX((zoom - 1) * (bx - cx) + front.getTranslateX());
        count.setTranslateY((zoom - 1) * (by - cy) + front.getTranslateY());
    }

    /**
     * Equipamientos, auras y todo lo enganchado a esta carta.
     *
     * <p>Como en Arena: viajan con la criatura en vez de ocupar su propio hueco
     * en la mesa, y van <b>por debajo y por detras</b> de ella, sin taparle
     * nada.
     *
     * <p>Antes asomaban un dedo y el resultado era que un aura encima de una
     * criatura no se veia: casi entera detras de su anfitriona, fuera del
     * recorte de la fila y sin responder al raton. O sea que la mitad de las
     * auras que importan — las que te cambian la criatura — no habia forma de
     * leerlas, y un equipo no habia forma de clicarlo para moverlo.
     */
    private final List<CardNode> attachments = new ArrayList<>();

    /** Que hacer cuando se clica o se pasa el raton por lo enganchado. */
    private java.util.function.Consumer<CardNode> onAttachClick;
    private java.util.function.Consumer<CardNode> onAttachHover;

    public void setAttachmentHandlers(final java.util.function.Consumer<CardNode> click,
                                      final java.util.function.Consumer<CardNode> hover) {
        this.onAttachClick = click;
        this.onAttachHover = hover;
    }

    public void setAttachments(final List<CardView> attached) {
        final List<CardView> now = attached == null ? List.of() : attached;

        // Reutilizar los nodos mientras siga enganchado lo mismo. Esto se llama
        // en CADA aviso del motor, o sea decenas de veces por turno: recrear la
        // carta cada vez pierde la imagen ya descargada y reinicia sus
        // animaciones. Es la regla de rendimiento de las notas de diseño.
        if (lent && !sameCards(now)) {
            // Ha cambiado lo que lleva encima con el abanico abierto: se
            // cierra (devuelve las viejas) antes de rehacerlas.
            final AttachFan fan = fan();
            if (fan != null) {
                fan.close();
            }
            lent = false;
        }
        if (sameCards(now)) {
            for (int i = 0; i < attachments.size(); i++) {
                attachments.get(i).setCard(now.get(i));
                markExiled(attachments.get(i), now.get(i));
            }
            layoutAttachments();
            return;
        }

        for (final CardNode n : attachments) {
            getChildren().remove(n);
        }
        attachments.clear();
        for (final CardView cv : now) {
            final CardNode n = new CardNode(cardWidth * ATTACH_SCALE);
            n.setArtOnlyEligible(true);
            n.setCard(cv);
            n.setAttached(true);
            markExiled(n, cv);
            n.getStyleClass().add("attachment");
            wireAttachment(n);
            attachments.add(n);
            getChildren().add(n);
        }
        layoutAttachments();
    }

    /**
     * Lo que asoma por estar EXILIADO por esta carta, no enganchado a ella
     * ({@code PlayerField.linkedExile}): desvaido y con "Exilio", que no se
     * confunda con un aura. Es solo informacion; la carta sigue en el exilio.
     */
    private static void markExiled(final CardNode n, final CardView cv) {
        n.setOrigin(cv != null && cv.getZone() == forge.game.zone.ZoneType.Exile
                ? forge.neo.NeoText.get("hand.from.exile") : null);
    }

    private boolean sameCards(final List<CardView> now) {
        if (now.size() != attachments.size()) {
            return false;
        }
        for (int i = 0; i < now.size(); i++) {
            final CardView was = attachments.get(i).getCard();
            final CardView is = now.get(i);
            if (was == null || is == null || was.getId() != is.getId()) {
                return false;
            }
        }
        return true;
    }

    private void wireAttachment(final CardNode n) {
        n.hoverProperty().addListener((o, was, is) -> {
            if (is && onAttachHover != null) {
                onAttachHover.accept(n);
            }
        });
        n.setOnMouseClicked(e -> {
            // El derecho lo usa la mesa para ampliar la carta.
            if (onAttachClick != null && e.getButton() == javafx.scene.input.MouseButton.PRIMARY) {
                onAttachClick.accept(n);
            }
        });
    }

    public List<CardNode> getAttachments() {
        return attachments;
    }

    /** Cuanto asoma lo enganchado por debajo del anfitrion, en pixeles. */
    public double attachOverhang() {
        if (attachments.isEmpty() || stacked()) {
            return 0;
        }
        return overhangFor(cardWidth);
    }

    /**
     * Lo mismo, sabiendo solo el ancho de carta.
     *
     * <p>Existe para que <b>el reparto de la mesa</b> pueda dejar ese hueco
     * ANTES de pintar nada ({@code PlayerField}): si no, el aura se dibuja
     * encima de la fila de atras, que es donde estan tus tierras. Y la cuenta
     * tiene que salir de un solo sitio, o el hueco reservado y el que se usa
     * acaban siendo distintos.
     */
    public static double overhangFor(final double cardWidth) {
        return cardWidth * ATTACH_SCALE * CardNode.ASPECT * (1 - ATTACH_TUCK);
    }

    /** ¿Lo enganchado va apilado detras (ajuste) en vez de en abanico? */
    private static boolean stacked() {
        return forge.neo.NeoSettings.attachmentsStacked();
    }

    /**
     * Que hacer al clicar el contador de lo enganchado (modo apilado): lo
     * abre la mesa en el visor de zonas, en grande y clicable.
     */
    private java.util.function.BiConsumer<CardView, List<CardView>> onAttachPeek;

    public void setOnAttachPeek(
            final java.util.function.BiConsumer<CardView, List<CardView>> handler) {
        this.onAttachPeek = handler;
    }

    /** El contador de lo enganchado, solo en modo apilado. */
    private final Label attachCount = new Label();

    private final Rectangle[] attachShadows = new Rectangle[MAX_SHADOWS];

    private void layoutAttachments() {
        final int n = attachments.size();
        if (n == 0) {
            front.setBottomInset(0);
            showAttachPile(0);
            return;
        }
        if (stacked()) {
            // Apilado: lo enganchado no se ve y no ocupa NADA fuera de la
            // carta. Se dibuja detras (los bordes asomando) y se dice cuanto
            // hay. Para verlo o elegirlo, el contador (o el abanico al pasar
            // el raton, y entonces no se tocan: las tiene prestadas el).
            for (final CardNode a : attachments) {
                if (!lent) {
                    a.setVisible(false);
                }
                a.setManaged(false);
            }
            front.setBottomInset(0);
            showAttachPile(n);
            return;
        }
        for (final CardNode a : attachments) {
            a.setVisible(true);
            a.setManaged(true);
        }
        showAttachPile(0);
        final double w = cardWidth * ATTACH_SCALE;
        final double h = w * CardNode.ASPECT;
        final double hostH = cardWidth * CardNode.ASPECT;

        // Se reparten a lo ancho del borde de abajo. Si no caben sin salirse,
        // se solapan entre ellas: lo que no puede pasar es que la ultima
        // cuelgue fuera del hueco de la carta y se meta en la de al lado.
        final double step = n == 1 ? 0
                : Math.min(w * 0.85, Math.max(w * 0.18, (cardWidth - w) / (n - 1.0)));
        final double used = (n - 1) * step + w;
        final double x0 = Math.max(0, (cardWidth - used) / 2);

        for (int i = 0; i < n; i++) {
            final CardNode a = attachments.get(i);
            a.setCardWidth(w);
            a.resize(w, h);
            a.setLayoutX(x0 + i * step);
            a.setLayoutY(hostH - h * ATTACH_TUCK);
            // Por DETRAS de la anfitriona (los ordenes positivos se pintan
            // despues), y cada una por delante de la de su izquierda. Al pasar
            // el raton por encima se adelanta ella sola; ver CardNode.hoverIn.
            a.setBaseViewOrder(1 - i * 0.001);
        }

        // La P/T se queda donde va impresa: ahora no hay nada tapandola.
        front.setBottomInset(0);
    }

    /**
     * La pila de lo enganchado: los bordes que asoman por detras y el contador.
     *
     * <p>Se monta la primera vez que hace falta y no en el constructor: la
     * inmensa mayoria de las cartas de la mesa no llevan nada encima, y son
     * tres nodos por carta en una pantalla que se repinta constantemente.
     *
     * @param n cuantas cosas lleva encima; 0 la apaga
     */
    private void showAttachPile(final int n) {
        if (n == 0) {
            if (attachCount.getParent() != null) {
                attachCount.setVisible(false);
                for (final Rectangle r : attachShadows) {
                    if (r != null) {
                        r.setVisible(false);
                    }
                }
            }
            return;
        }
        if (attachCount.getParent() == null) {
            for (int i = 0; i < MAX_SHADOWS; i++) {
                final Rectangle r = new Rectangle();
                r.setFill(Color.rgb(28, 34, 44));
                r.setStroke(Color.rgb(0, 0, 0, 0.8));
                r.setStrokeWidth(1);
                // Por DETRAS de la carta: en JavaFX se pinta antes lo que
                // tiene el viewOrder mas alto.
                r.setViewOrder(1.5);
                r.setMouseTransparent(true);
                attachShadows[i] = r;
                getChildren().add(r);
            }
            attachCount.getStyleClass().addAll("stack-count", "attach-count");
            attachCount.setAlignment(Pos.CENTER);
            attachCount.setCursor(javafx.scene.Cursor.HAND);
            // Y ESTE si se clica: es la unica forma de llegar a lo que lleva
            // encima cuando esta apilado. El izquierdo solo — el derecho es de
            // la mesa, que amplia la carta.
            attachCount.setOnMouseClicked(e -> {
                if (e.getButton() != javafx.scene.input.MouseButton.PRIMARY) {
                    return;
                }
                e.consume();
                if (onAttachPeek != null && front.getCard() != null) {
                    final List<CardView> cards = new ArrayList<>();
                    for (final CardNode a : attachments) {
                        if (a.getCard() != null) {
                            cards.add(a.getCard());
                        }
                    }
                    onAttachPeek.accept(front.getCard(), cards);
                }
            });
            getChildren().add(attachCount);
        }
        for (int i = 0; i < MAX_SHADOWS; i++) {
            attachShadows[i].setVisible(n > i);
        }
        attachCount.setText("+" + n);
        attachCount.setVisible(true);
        layoutAttachPile();
    }

    /** Coloca esa pila. Depende del ancho de carta, asi que se rehace con el. */
    private void layoutAttachPile() {
        if (attachCount.getParent() == null || !attachCount.isVisible()) {
            return;
        }
        final double w = cardWidth;
        final double h = w * CardNode.ASPECT;
        final double off = Math.max(2, w * 0.035);
        for (int i = 0; i < MAX_SHADOWS; i++) {
            final Rectangle r = attachShadows[i];
            final double d = off * (i + 1);
            // Hacia ABAJO y a la izquierda, al reves que la pila de fichas:
            // son dos cosas distintas (varias copias de la misma carta, o
            // cosas pegadas a esta) y tienen que distinguirse de un vistazo.
            r.setX(-d);
            r.setY(d);
            r.setWidth(w);
            r.setHeight(h);
            r.setArcWidth(w * 0.1);
            r.setArcHeight(w * 0.1);
        }
        final double badge = Math.max(16, w * 0.26);
        final double badgeW = badge * Math.max(1, 0.46 * attachCount.getText().length());
        attachCount.setStyle("-fx-font-size:" + (badge * 0.58) + "px;");
        attachCount.setMinSize(badgeW, badge * 0.72);
        attachCount.setPrefSize(badgeW, badge * 0.72);
        attachCount.setLayoutX(-badgeW * 0.1);
        attachCount.setLayoutY(h - badge * 0.62);
    }

    public CardNode getFront() {
        return front;
    }

    /**
     * Cuantas de esta pila giraria el boton "Auto" (Discord, 22-11-2026, con
     * una maqueta: "*1" encima de cada tierra en vez de la lista en texto). El
     * borde ambar de una pila de ocho Montanyas no dice si gira una o las ocho;
     * esto si. En medio de lo que se ve de la carta, que en una tierra no tapa
     * nada que haya que leer. 0 lo quita. Lo pone {@code TableScreen.setActionable}.
     */
    public void setAutoTapCount(final int n) {
        if (n == autoTapCount) {
            return;
        }
        autoTapCount = n;
        if (n <= 0) {
            if (autoTap != null) {
                autoTap.setVisible(false);
            }
            return;
        }
        if (autoTap == null) {
            autoTap = new Label();
            autoTap.getStyleClass().add("stack-auto-tap");
            autoTap.setAlignment(Pos.CENTER);
            autoTap.setMouseTransparent(true);
            autoTap.setViewOrder(-2);
            getChildren().add(autoTap);
        }
        autoTap.setText("×" + n);
        autoTap.setVisible(true);
        layoutAutoTap();
    }

    /** Cuantas giraria "Auto" de esta pila (0 = ninguna). Para las pruebas. */
    public int getAutoTapCount() {
        return autoTap != null && autoTap.isVisible() ? autoTapCount : 0;
    }

    private Label autoTap;
    private int autoTapCount;

    private void layoutAutoTap() {
        if (autoTap == null || !autoTap.isVisible()) {
            return;
        }
        final double w = cardWidth;
        final double h = w * CardNode.ASPECT;
        final double badge = Math.max(18, w * 0.30);
        final double badgeW = badge * Math.max(1, 0.42 * autoTap.getText().length());
        autoTap.setStyle("-fx-font-size:" + (badge * 0.62) + "px;");
        autoTap.setMinSize(badgeW, badge * 0.78);
        autoTap.setPrefSize(badgeW, badge * 0.78);
        autoTap.resize(badgeW, badge * 0.78);
        final double seen = visibleWidth > 0 ? Math.min(w, visibleWidth) : w;
        autoTap.setLayoutX(Math.max(0, (seen - badgeW) / 2));
        autoTap.setLayoutY((h - badge * 0.78) / 2);
    }

    /**
     * Todas las cartas de la pila, la de delante la primera. Para el "xN"
     * clicable: con un clic en el contador atacan todas, como en Arena
     * (Discord, 17-10-2026: <i>"clicking the upper right corner number (x5)
     * has all copies of that creature attack with one click"</i>). Lo pone
     * {@code BattlefieldPane} en cada reparto.
     */
    private List<CardView> members = List.of();

    public void setMembers(final List<CardView> cards) {
        this.members = cards == null ? List.of() : List.copyOf(cards);
    }

    public List<CardView> getMembers() {
        return members;
    }

    /**
     * Si ese punto (de la escena) cae sobre el contador "xN". El contador no
     * coge el raton —si lo cogiera, al pasar por encima la carta dejaria de
     * estar "bajo el raton" y se encogeria—: es el clic de la carta el que
     * pregunta esto.
     */
    /** El centro del "xN" en la escena, o null si no se ve. Para las pruebas ({@code --field-click x:}). */
    public javafx.geometry.Point2D countCenterInScene() {
        if (size <= 1 || !count.isVisible()) {
            return null;
        }
        final javafx.geometry.Bounds b = count.localToScene(count.getBoundsInLocal());
        return new javafx.geometry.Point2D(b.getCenterX(), b.getCenterY());
    }

    public boolean countHit(final double sceneX, final double sceneY) {
        return size > 1 && count.isVisible()
                && count.localToScene(count.getBoundsInLocal()).contains(sceneX, sceneY);
    }

    public int getStackSize() {
        return size;
    }

    public final void setCardWidth(final double w) {
        if (Math.abs(w - cardWidth) < 0.5) {
            return;
        }
        this.cardWidth = w;
        front.setCardWidth(w);

        final double h = w * CardNode.ASPECT;
        final double off = Math.max(2, w * 0.035);
        final double radius = w * 0.05;

        for (int i = 0; i < MAX_SHADOWS; i++) {
            final Rectangle r = shadows[i];
            final double d = off * (i + 1);
            r.setX(d);
            r.setY(-d);
            r.setWidth(w);
            r.setHeight(h);
            r.setArcWidth(radius * 2);
            r.setArcHeight(radius * 2);
        }

        final double badge = Math.max(16, w * 0.26);
        // Y se ensancha con las cifras. Una insignia cuadrada le vale a "x2",
        // pero "x11" no cabe y la etiqueta lo recorta a "x...", que es
        // justamente perder el numero — lo unico que la insignia dice.
        final double badgeW = badge * Math.max(1, 0.44 * count.getText().length());
        // ALTO PARA LA LINEA ENTERA, no para la letra (Ana, 20-12-2026: el
        // "x5" salia cortado por arriba y por abajo). Una linea de texto mide
        // ~1,35 veces la letra, y el borde (1,5 por lado) se come 3 px mas:
        // con 0,58 de letra y 0,72 de alto no cabia.
        final double font = badge * 0.54;
        final double badgeH = font * 1.4 + 3;
        count.setStyle("-fx-font-size:" + font + "px; -fx-padding: 0;");
        count.setMinSize(badgeW, badgeH);
        count.setPrefSize(badgeW, badgeH);
        count.setMaxSize(badgeW, badgeH);
        // En la esquina de lo que se VE (ver visibleWidth), y DENTRO de la
        // carta: asomando por arriba la recortaba el borde de la fila.
        count.setLayoutX(Math.max(0, Math.min(w - badgeW - 2, visibleWidth - badgeW - 2)));
        count.setLayoutY(badge * 0.08);

        setPrefSize(w, h);
        setMinSize(w, h);
        setMaxSize(w, h);
        front.resize(w, h);
        resize(w, h);
        layoutAttachments();
        layoutAttachPile();
        layoutAutoTap();
    }
}
