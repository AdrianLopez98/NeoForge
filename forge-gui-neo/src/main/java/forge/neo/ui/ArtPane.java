package forge.neo.ui;

import forge.item.PaperCard;
import forge.neo.card.CardImages;
import javafx.application.Platform;
import javafx.geometry.Rectangle2D;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.layout.Region;
import javafx.scene.shape.Rectangle;

/**
 * <b>Solo la ilustracion de una carta</b>, llenando el hueco que le den y sin
 * deformarla: las casillas y las regiones de Planar Conquest. No es un
 * {@code CardNode} con solo el arte: ese mantiene la forma de carta de pie, y esto
 * es un paisaje de cualquier proporcion.
 *
 * <p>Se apunta a los avisos de imagen <b>mientras esta en una escena</b> y se borra
 * al salir (principio 11 de las notas de diseño): un mapa tiene mas de cincuenta.
 */
public final class ArtPane extends Region implements CardImages.Listener {

    private final String key;
    private final ImageView art = new ImageView();
    private Image full;

    public ArtPane(final PaperCard card, final boolean back, final double arc) {
        this.key = card == null ? null : card.getImageKey(back);
        getStyleClass().add("art-pane");
        setMouseTransparent(true);
        art.setManaged(false);
        art.setSmooth(true);
        getChildren().add(art);
        if (arc > 0) {
            final Rectangle clip = new Rectangle();
            clip.widthProperty().bind(widthProperty());
            clip.heightProperty().bind(heightProperty());
            clip.setArcWidth(arc);
            clip.setArcHeight(arc);
            setClip(clip);
        }
        sceneProperty().addListener((o, was, is) -> {
            if (is == null) {
                CardImages.removeListener(this);
            } else if (was == null) {
                CardImages.addListener(this);
                refresh();
            }
        });
    }

    @Override
    public void imagesReady() {
        if (Platform.isFxApplicationThread()) {
            refresh();
        } else {
            Platform.runLater(this::refresh);
        }
    }

    private void refresh() {
        if (key == null || getScene() == null) {
            return;
        }
        final Image image = CardImages.get(key);
        if (image != null) {
            full = image;
            requestLayout();
        }
    }

    @Override
    protected void layoutChildren() {
        final double w = getWidth();
        final double h = getHeight();
        if (full == null || full.getWidth() <= 0 || w < 1 || h < 1) {
            return;
        }
        // El recuadro del dibujo en un marco normal; una imagen apaisada ya es el arte.
        final boolean crop = full.getWidth() > full.getHeight();
        final double x = crop ? 0 : 0.10;
        final double y = crop ? 0 : 0.125;
        final double rw = crop ? 1 : 0.80;
        final double rh = crop ? 1 : 0.42;
        // Reducida a los pixeles que hacen falta: JavaFX no tiene mipmaps y una carta
        // de 745 px encogida a 200 sale con dientes.
        final double scale = getScene() == null || getScene().getWindow() == null ? 1
                : getScene().getWindow().getRenderScaleX();
        final double need = Math.max(w / rw, h / rh * full.getWidth() / full.getHeight()) * scale;
        final Image small = CardImages.scaled(key, full, (int) Math.ceil(need),
                (int) Math.ceil(need * full.getHeight() / full.getWidth()));
        final Image img = small != null ? small : full;
        final double iw = img.getWidth() * rw;
        final double ih = img.getHeight() * rh;
        final double ratio = w / h;
        final double cw = Math.min(iw, ih * ratio);
        final double ch = cw / ratio;
        art.setImage(img);
        // Si sobra alto, se queda la parte de arriba: es donde estan las caras.
        art.setViewport(new Rectangle2D(img.getWidth() * x + (iw - cw) / 2, img.getHeight() * y + (ih - ch) * 0.3, cw, ch));
        art.setFitWidth(w);
        art.setFitHeight(h);
    }
}
