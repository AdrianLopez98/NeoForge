package forge.neo.card;

import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.Iterator;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.ImageOutputStream;

/**
 * Leer los WebP de Scryfall en el escritorio, y pasarlos a JPEG.
 *
 * <p>Desde el 1-1-2027 el recorte de arte y la calidad "alta" solo existen en
 * WebP (ver {@link ScryfallVersions}). JavaFX no sabe abrir WebP, y Java
 * tampoco: lo lee el plugin de TwelveMonkeys ({@code imageio-webp}), el mismo
 * que ha elegido Forge para su escritorio (#12983), que se engancha solo a
 * {@code javax.imageio} por estar en el classpath.
 *
 * <p>Lo que se baja se guarda <b>en JPEG</b> ({@link ImageSave}), con el
 * nombre de siempre: la cache de imagenes la comparten la Aventura (libGDX,
 * que no lee WebP) y el Forge que el jugador tenga instalado, y un {@code .jpg}
 * con un WebP dentro seria una carta sin foto para ellos. Y lo que ya este en
 * disco en WebP (lo que baje Forge el dia que entre su cambio, o una descarga
 * por expansion, que guarda los bytes tal cual) se lee aqui y, si se llama
 * {@code .jpg}, se arregla en el sitio ({@link #healInPlace}).
 *
 * <p><b>Solo escritorio</b>: {@code javax.imageio} no existe en Android, que
 * ademas lee WebP de fabrica. Nada del jar que use Android puede llamar aqui.
 * La prueba {@code run.cmd imagecheck}.
 */
public final class WebpImages {

    private WebpImages() {
    }

    /** Calidad del JPEG que sale. Alta: la foto ya viene comprimida una vez. */
    private static final float JPEG_QUALITY = 0.92f;

    private static volatile boolean scanned;

    /** Si hay quien lea WebP (el plugin en el classpath). */
    public static boolean canRead() {
        if (readerAvailable()) {
            return true;
        }
        if (!scanned) {
            // Por si ImageIO se inicio con otro cargador de clases y no lo vio.
            scanned = true;
            ImageIO.scanForPlugins();
        }
        return readerAvailable();
    }

    private static boolean readerAvailable() {
        final Iterator<ImageReader> it = ImageIO.getImageReadersByFormatName("webp");
        return it != null && it.hasNext();
    }

    /** El WebP decodificado, o null si no se puede. */
    public static BufferedImage read(final byte[] webp) throws IOException {
        if (!ScryfallVersions.isWebp(webp) || !canRead()) {
            return null;
        }
        return ImageIO.read(new ByteArrayInputStream(webp));
    }

    /** El fichero decodificado si es un WebP, o null. */
    public static BufferedImage read(final File file) throws IOException {
        if (!ScryfallVersions.isWebp(file)) {
            return null;
        }
        return read(Files.readAllBytes(file.toPath()));
    }

    /**
     * El mismo WebP en JPEG, o null si no se puede leer. Lo transparente (las
     * esquinas, si las trae) se pinta en negro, que es el borde de casi todas
     * las cartas: el escritor JPEG de Java no admite transparencia.
     */
    public static byte[] toJpeg(final byte[] webp) throws IOException {
        final BufferedImage in = read(webp);
        if (in == null) {
            return null;
        }
        final BufferedImage rgb = new BufferedImage(in.getWidth(), in.getHeight(), BufferedImage.TYPE_INT_RGB);
        final Graphics2D g = rgb.createGraphics();
        try {
            g.setColor(java.awt.Color.BLACK);
            g.fillRect(0, 0, in.getWidth(), in.getHeight());
            g.drawImage(in, 0, 0, null);
        } finally {
            g.dispose();
        }
        final Iterator<ImageWriter> writers = ImageIO.getImageWritersByFormatName("jpg");
        if (!writers.hasNext()) {
            return null;
        }
        final ImageWriter writer = writers.next();
        final ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (ImageOutputStream ios = ImageIO.createImageOutputStream(out)) {
            final ImageWriteParam param = writer.getDefaultWriteParam();
            param.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
            param.setCompressionQuality(JPEG_QUALITY);
            writer.setOutput(ios);
            writer.write(null, new IIOImage(rgb, null, null), param);
        } finally {
            writer.dispose();
        }
        final byte[] bytes = out.toByteArray();
        return bytes.length == 0 ? null : bytes;
    }

    /**
     * Un {@code .jpg} con un WebP dentro, pasado a JPEG de verdad en el mismo
     * sitio. Los que se llaman {@code .webp} se dejan: los ha puesto Forge con
     * ese nombre y con ese nombre los busca.
     *
     * @return si se ha cambiado
     */
    public static boolean healInPlace(final File file) {
        if (file == null || !file.getName().toLowerCase(java.util.Locale.ROOT).endsWith(".jpg")
                || !ScryfallVersions.isWebp(file)) {
            return false;
        }
        try {
            final byte[] jpeg = toJpeg(Files.readAllBytes(file.toPath()));
            if (jpeg == null) {
                return false;
            }
            final long when = file.lastModified();
            final File tmp = new File(file.getPath() + ".tmp");
            Files.write(tmp.toPath(), jpeg);
            try {
                // Encima, de una vez: si falla, el WebP sigue ahi y se sigue leyendo.
                Files.move(tmp.toPath(), file.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            } catch (final IOException e) {
                tmp.delete();
                return false;
            }
            // La fecha de antes: la busqueda de imagenes HD la compara con la
            // de Scryfall, y una mas nueva la daria por actualizada.
            file.setLastModified(when);
            return true;
        } catch (final IOException | RuntimeException e) {
            return false;
        }
    }
}
