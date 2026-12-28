package forge.neo.ui;

import forge.neo.NeoText;
import java.util.ArrayList;
import java.util.List;

import com.google.common.collect.Multiset;

import forge.game.card.CardView;
import forge.game.card.CardView.CardStateView;
import forge.game.card.CounterType;
import forge.neo.card.CardImages;
import forge.neo.card.CardNode;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.scene.shape.Rectangle;

/**
 * Panel de detalle de la carta bajo el cursor.
 *
 * <p>Arena hace esto y es la razon de que se pueda jugar con cartas pequenas en
 * la mesa: no hace falta que el texto de reglas sea legible ahi, porque tienes
 * la carta grande a un lado en cuanto pasas el raton.
 *
 * <p>Decision de diseno: <b>la carta se ve SIEMPRE a tamano completo</b>, aunque
 * no quepa. Lo que se hace scrollable es el panel entero, con el texto de
 * reglas debajo. Encoger la imagen para que cupiera todo la dejaba demasiado
 * pequena, que es justo lo contrario de para lo que sirve este panel.
 *
 * <p>El texto de reglas se muestra ademas como TEXTO, no solo dentro de la
 * imagen: es mas legible, se puede leer con cualquier resolucion y funciona
 * aunque la imagen no haya llegado a descargarse.
 */
public class CardDetailPanel extends ScrollPane {

    private final double width;
    private final ImageView big = new ImageView();
    private final Rectangle bigClip = new Rectangle();
    private final Label name = new Label();
    private final Label type = new Label();
    private final Label rules = new Label();
    /**
     * El nombre con su coste y el texto de reglas CON los simbolos de mana de
     * Forge dentro (itch.io, 06-11-2026). Sustituyen a {@link #name} y
     * {@link #rules} cuando el ajuste esta puesto, y copian su letra y su color
     * (los del CSS, con el Ctrl+rueda aplicado).
     */
    private final javafx.scene.text.TextFlow nameFlow = new javafx.scene.text.TextFlow();
    private final javafx.scene.text.TextFlow rulesFlow = new javafx.scene.text.TextFlow();
    /**
     * Los contadores, escritos.
     *
     * <p>Sobre la carta caben tres pastillas; aqui caben todos y con su nombre
     * completo. Es la salida para lo que la mesa recorta.
     */
    private final Label countersText = new Label();
    private final Label hint = new Label(NeoText.get("detail.hint"));
    /** "Le afecta": lo que otras cartas le hacen (ver forge.neo.card.AffectedBy). */
    private final Label affected = new Label();
    private final VBox content = new VBox(10);

    private CardView current;

    public CardDetailPanel(final double width) {
        this.width = width;

        getStyleClass().addAll("detail-panel", "dialog-scroll");
        setFitToWidth(true);
        setPannable(true);
        setHbarPolicy(ScrollBarPolicy.NEVER);
        setVbarPolicy(ScrollBarPolicy.AS_NEEDED);
        // Minimo CERO, no el ancho nominal. La columna de la mesa no mide
        // sideWidth: TableScreen la reparte con min(sideWidth, 14,5% de la
        // ventana), y sideWidth sale del 19%. Con un minimo fijo el VBox de la
        // columna respetaba el minimo y el panel se salia por la derecha — a
        // 1920 px, 63 px de carta cortada (reportado el 16-09-2026). El ancho de
        // la imagen ya lo corrige el visor, mas abajo.
        setMinWidth(0);
        setPrefWidth(width + 28);

        content.setPadding(new Insets(CONTENT_PADDING));
        content.setAlignment(Pos.TOP_CENTER);
        content.setFillWidth(true);

        big.setPreserveRatio(false);
        big.setSmooth(true);
        big.setClip(bigClip);
        setImageWidth(width);

        // El ancho de la imagen NO puede ser una constante.
        //
        // Con fitToWidth(true) el ancho real del contenido lo decide el visor, y
        // el visor encoge cuando aparece la barra de scroll vertical. Fijando la
        // imagen al ancho nominal, esos pocos pixeles de barra hacian que la
        // carta se saliera y se viera CORTADA por la derecha, justo por donde
        // van los costes de mana.
        //
        // Pero NO se mide el visor: su ancho depende de si hay barra, y la barra
        // depende del alto de la carta, que depende de su ancho. Sin barra la
        // carta crece, deja de caber y sale la barra; con barra encoge, cabe y
        // la barra se va — y asi a cada fotograma: el PARPADEO del panel al
        // pasar el raton (grabado jugando el 17-09-2026). Se mide el panel
        // entero y se descuenta SIEMPRE el hueco de la barra, este o no: la
        // carta ya no cambia de tamano con ella y el bucle no tiene de donde
        // salir.
        final javafx.beans.InvalidationListener fit = o -> setImageWidth(getWidth()
                - snappedLeftInset() - snappedRightInset()
                - SCROLLBAR_RESERVE - CONTENT_PADDING * 2);
        widthProperty().addListener(fit);
        insetsProperty().addListener(fit);
        big.setVisible(false);
        big.setManaged(false);

        // Hueco reservado para la imagen: asi el texto no salta cuando la
        // imagen aparece o desaparece.
        final Region imageSlot = new Region();
        imageSlot.setMinHeight(0);
        imageSlot.setPrefHeight(0);

        name.getStyleClass().add("detail-name");
        type.getStyleClass().add("detail-type");
        rules.getStyleClass().add("detail-text");
        countersText.getStyleClass().add("detail-counters");
        hint.getStyleClass().add("detail-type");

        // Con fitToWidth(true) el ancho lo pone el visor. NO fijar aqui
        // prefWidth: si la etiqueta pide mas ancho que el visor y la barra
        // horizontal esta desactivada, el texto se recorta por la derecha sin
        // forma de llegar a el.
        for (final Label l : new Label[] {name, type, rules, countersText}) {
            l.setWrapText(true);
            l.setMinHeight(Region.USE_PREF_SIZE);
            l.setMaxWidth(Double.MAX_VALUE);
        }

        final VBox imageBox = new VBox(big);
        imageBox.setAlignment(Pos.CENTER);
        imageBox.setMinHeight(Region.USE_PREF_SIZE);

        affected.getStyleClass().add("detail-affected");
        affected.setWrapText(true);
        affected.setMinHeight(Region.USE_PREF_SIZE);
        affected.setMaxWidth(Double.MAX_VALUE);
        affected.setVisible(false);
        affected.setManaged(false);
        for (final javafx.scene.text.TextFlow f : new javafx.scene.text.TextFlow[] {nameFlow, rulesFlow}) {
            f.setMinHeight(Region.USE_PREF_SIZE);
            f.setMaxWidth(Double.MAX_VALUE);
            f.setVisible(false);
            f.setManaged(false);
        }
        content.getChildren().addAll(imageBox, name, nameFlow, type, countersText, affected, rules, rulesFlow, hint);
        setContent(content);

        // Ctrl + rueda = tamano del texto. Un planeswalker tiene parrafos y
        // parrafos; poder agrandarlos sin tocar el resto de la interfaz es mas
        // comodo que forzar la vista.
        addEventFilter(javafx.scene.input.ScrollEvent.SCROLL, e -> {
            if (forge.neo.platform.NeoOs.ctrl(e)) {
                setTextZoom(textZoom + (e.getDeltaY() > 0 ? 0.1 : -0.1));
                e.consume();
            }
        });
        applyTextZoom();
    }

    /** Factor de tamano del texto de reglas. */
    private double textZoom = 1.15;

    public void setTextZoom(final double z) {
        this.textZoom = Math.max(0.8, Math.min(2.4, z));
        applyTextZoom();
        // Los TextFlow copian la letra de las etiquetas: hay que rehacerlos.
        refresh();
    }

    public double getTextZoom() {
        return textZoom;
    }

    /**
     * Solo el dibujo y, debajo, el texto mas grande. Ver
     * {@code NeoSettings.HOVER_DETAIL_TEXT}: la letra IMPRESA de la carta no se
     * lee a este tamanyo, y el texto de verdad quedaba debajo de una carta
     * entera, muchas veces fuera del panel.
     */
    private boolean artAndText;

    /** Cuanto crece la letra con {@link #artAndText}, sobre la de Ctrl + rueda. */
    private static final double ART_AND_TEXT_ZOOM = 1.2;

    /** El ultimo ancho repartido a la imagen. Ver {@link #setImageWidth}. */
    private double imageWidth;

    public void setArtAndText(final boolean on) {
        if (artAndText != on) {
            artAndText = on;
            applyTextZoom();
            refresh();
        }
    }

    private void applyTextZoom() {
        final double textZoom = this.textZoom * (artAndText ? ART_AND_TEXT_ZOOM : 1);
        rules.setStyle("-fx-font-size: " + String.format(java.util.Locale.ROOT, "%.2f", textZoom) + "em;");
        name.setStyle("-fx-font-size: " + String.format(java.util.Locale.ROOT, "%.2f", 1.15 * textZoom) + "em;");
        type.setStyle("-fx-font-size: " + String.format(java.util.Locale.ROOT, "%.2f", 0.92 * textZoom) + "em;");
    }

    public void show(final CardView card) {
        this.current = card;
        refresh();
        // Al cambiar de carta, volver arriba: si no, te quedas mirando el
        // final del texto de la carta anterior.
        setVvalue(0);
    }

    public void refresh() {
        if (current == null) {
            return;
        }
        final CardStateView st = current.getCurrentState();
        if (st == null) {
            return;
        }
        hint.setVisible(false);
        hint.setManaged(false);

        // Sin coste, nada: ManaCost.toString() escribe "no cost" literal y en
        // ingles, que junto al nombre de una tierra parecia parte del nombre.
        final String cost = st.getManaCost() == null || st.getManaCost().isNoCost()
                ? "" : st.getManaCost().toString();
        // En el idioma elegido: Forge trae los nombres y el texto de las cartas
        // traducidos y hay que PEDIRLOS. Ver CardText. Este panel es donde mas
        // se nota, porque es donde se lee de verdad.
        name.setText(forge.neo.card.CardText.nameOf(st)
                + (cost.isEmpty() ? "" : "   " + cost));
        type.setText(forge.neo.card.CardText.typeOf(st));

        String text = forge.neo.card.CardText.rulesOf(st);
        if (st.isCreature()) {
            final String pt = st.getPower() + " / " + st.getToughness();
            text = (text == null ? "" : text + "\n\n") + pt;
        }
        // La lealtad con la que entra solo esta en la carta impresa: sin ella
        // delante hay que escribirla.
        if (artAndText && st.isPlaneswalker() && st.getLoyalty() != null && !st.getLoyalty().isEmpty()) {
            text = (text == null ? "" : text + "\n\n")
                    + forge.util.Localizer.getInstance().getMessage("lblLoyalty") + ": " + st.getLoyalty();
        }
        rules.setText(text == null ? "" : text.replace("\\n", "\n"));
        showWithSymbols(name, nameFlow);
        showWithSymbols(rules, rulesFlow);

        // Lo que OTRAS cartas le hacen (Discord, 23-10-2026), encima del texto
        // y en color de aviso: es justo lo que la carta no dice.
        final List<forge.neo.card.AffectedBy.Line> hits = forge.neo.card.AffectedBy.of(current);
        final StringBuilder sb = new StringBuilder();
        // Y el mareo de invocacion, que la mesa ensenya con un reloj.
        if (current.isSick()) {
            sb.append(NeoText.get("zoom.sick"));
        }
        for (final forge.neo.card.AffectedBy.Line l : hits) {
            if (sb.length() > 0) {
                sb.append('\n');
            }
            sb.append("⚠ ").append(l.text().contains(l.source()) ? l.text() : l.source() + ": " + l.text());
        }
        affected.setText(sb.toString());
        affected.setVisible(sb.length() > 0);
        affected.setManaged(sb.length() > 0);

        final Image img = CardImages.get(forge.neo.card.TokenArt.keyFor(current, st.getImageKey()));
        big.setImage(img);
        // Las que no llevan el dibujo en su sitio (Sagas, partidas, batallas...)
        // y las de imagen propia, enteras.
        big.setViewport(artAndText && img != null && CardNode.hasPlainFrame(current, st)
                ? artOf(img, st) : null);
        setImageWidth(imageWidth);
        big.setVisible(img != null);
        big.setManaged(img != null);
    }

    /** El dibujo; el de un planeswalker acaba antes, que su linea de tipo va mas arriba. */
    private static javafx.geometry.Rectangle2D artOf(final Image img, final CardStateView st) {
        final javafx.geometry.Rectangle2D box = CardNode.artBox(img);
        return !st.isPlaneswalker() || img.getWidth() > img.getHeight() ? box
                : new javafx.geometry.Rectangle2D(box.getMinX(), box.getMinY(),
                        box.getWidth(), box.getHeight() * 0.83);
    }

    /**
     * Si el texto de la etiqueta lleva simbolos de mana y el ajuste esta
     * puesto, lo ensenya el TextFlow con los iconos (con la letra y el color
     * de la etiqueta) y la etiqueta se esconde; si no, la etiqueta de siempre.
     */
    private static void showWithSymbols(final Label label, final javafx.scene.text.TextFlow flow) {
        final String text = label.getText();
        final boolean icons = forge.neo.card.ManaSymbols.enabled()
                && forge.neo.card.ManaSymbols.hasSymbols(text);
        if (icons) {
            label.applyCss();
            ManaIcons.fill(flow, text, label.getFont(), label.getTextFill());
        } else {
            flow.getChildren().clear();
        }
        flow.setVisible(icons);
        flow.setManaged(icons);
        label.setVisible(!icons);
        label.setManaged(!icons);
    }

    /** "3 +1/+1, 1 STUN". Vacio si la carta no lleva ninguno. */
    private static String countersOf(final CardView card) {
        final Multiset<CounterType> all = card == null ? null : card.getCounters();
        if (all == null || all.isEmpty()) {
            return "";
        }
        final List<String> parts = new ArrayList<>();
        for (final CounterType t : all.elementSet()) {
            parts.add(all.count(t) + " " + t.getCounterOnCardDisplayName());
        }
        java.util.Collections.sort(parts);
        return String.join(" · ", parts);
    }

    /** La carta que se esta ensenyando, para poder ampliarla desde fuera. */
    public CardView getCurrent() {
        return current;
    }

    public double getCardWidth() {
        return width;
    }

    /** Margen interior del contenido, a cada lado. */
    private static final double CONTENT_PADDING = 14;

    /** Lo que ocupa la barra vertical ({@code .dialog-scroll}, 8 px) y un poco de aire. */
    private static final double SCROLLBAR_RESERVE = 10;

    /** Ajusta la imagen al ancho que de verdad hay disponible. */
    private void setImageWidth(final double w) {
        imageWidth = w;
        final double clamped = Math.max(60, w);
        final javafx.geometry.Rectangle2D box = big.getViewport();
        final double h = box == null ? clamped * CardNode.ASPECT
                : clamped * box.getHeight() / box.getWidth();
        big.setFitWidth(clamped);
        big.setFitHeight(h);
        bigClip.setWidth(clamped);
        bigClip.setHeight(h);
        bigClip.setArcWidth(clamped * 0.1);
        bigClip.setArcHeight(clamped * 0.1);
    }
}
