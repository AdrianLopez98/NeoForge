package forge.neo.look;

import java.io.File;

import javafx.scene.image.Image;

/**
 * Una cosa que se puede elegir: un avatar, una funda, un tapete.
 *
 * <p>Da igual que venga de una hoja de sprites de Forge o de un PNG que hayas
 * traido tu: la pantalla las trata igual y solo pregunta por su
 * {@link #image()}. Esa es toda la gracia de esta clase.
 *
 * <p>La imagen se resuelve <b>tarde y una sola vez</b>. Trocear la hoja de
 * avatares son 130 recortes y leer un tapete es un JPEG de un mega: hacerlo al
 * construir la lista se notaria al abrir la pantalla, y la mayoria no se llegan
 * a ver nunca.
 */
public final class LookItem {

    /** {@code sprite:avatar:12}, {@code file:foto.png}, {@code skin:bg_match.jpg}, {@code none}. */
    private final String id;
    private final String label;
    private final File file;
    private final java.util.function.Supplier<Image> source;

    /**
     * Lado maximo de un GIF, o 0 sin tope. Un GIF animado se decodifica ENTERO,
     * todos los fotogramas a su tamanyo: 48 de 500 px son 48 MB y, ademas, cada
     * fotograma nuevo vuelve a subir a la grafica. Para un retrato sobra.
     */
    private final int gifLimit;

    private Image cached;
    private boolean resolved;

    private LookItem(final String id, final String label, final File file,
                     final java.util.function.Supplier<Image> source, final int gifLimit) {
        this.gifLimit = gifLimit;
        this.id = id;
        this.label = label;
        this.file = file;
        this.source = source;
    }

    /** Uno que sale de una hoja de sprites de Forge. */
    static LookItem ofSprite(final String id, final String label,
                             final java.util.function.Supplier<Image> source) {
        return new LookItem(id, label, null, source, 0);
    }

    /** Uno que es un fichero: importado por el jugador, o del skin. */
    static LookItem ofFile(final String id, final String label, final File file) {
        return new LookItem(id, label, file, null, 0);
    }

    /** Un avatar o una funda importados: si es un GIF, se lee como mucho a ese lado. */
    static LookItem ofSmallFile(final String id, final String label, final File file, final int gifLimit) {
        return new LookItem(id, label, file, null, gifLimit);
    }

    /** "Ninguno": el tapete vacio, la mesa de siempre. */
    public static LookItem none() {
        return new LookItem(NeoLook.NO_PLAYMAT, "", null, null, 0);
    }

    public String getId() {
        return id;
    }

    public String getLabel() {
        return label;
    }

    /** El fichero, si lo tiene. Null para los sprites y para "ninguno". */
    public File getFile() {
        return file;
    }

    /** Si lo ha traido el jugador (y por tanto se puede borrar). */
    public boolean isImported() {
        return id.startsWith("file:");
    }

    /** Si es el "ninguno". */
    public boolean isNone() {
        return NeoLook.NO_PLAYMAT.equals(id);
    }

    /**
     * La imagen, o null si no hay ninguna o no se ha podido leer.
     *
     * <p>Un fichero corrupto o un formato que JavaFX no entienda no puede
     * tumbar la pantalla: se devuelve null y quien pinte que ponga lo suyo.
     */
    public Image image() {
        if (resolved) {
            return cached;
        }
        resolved = true;
        try {
            if (file != null) {
                final int side = gifLimit > 0 && gifSide(file) > gifLimit ? gifLimit : 0;
                cached = new Image(file.toURI().toString(), side, side, true, true, false);
                if (cached.isError()) {
                    // JavaFX no abre WebP, y las tiendas y Google Imagenes lo dan
                    // hasta con nombre .png: salia un "?" (25-12-2026).
                    cached = forge.neo.card.ScryfallVersions.isWebp(file)
                            ? forge.neo.card.CardImages.webp(file) : null;
                }
            } else if (source != null) {
                cached = source.get();
            }
        } catch (final RuntimeException e) {
            System.err.println("[neo] no se ha podido leer " + id + ": " + e);
            cached = null;
        }
        return cached;
    }

    /** El lado mayor de un GIF, leido de su cabecera, o 0 si no es un GIF. */
    static int gifSide(final File f) {
        try (java.io.InputStream in = new java.io.FileInputStream(f)) {
            final byte[] h = in.readNBytes(10);
            if (h.length < 10 || h[0] != 'G' || h[1] != 'I' || h[2] != 'F') {
                return 0;
            }
            return Math.max((h[6] & 0xFF) | (h[7] & 0xFF) << 8, (h[8] & 0xFF) | (h[9] & 0xFF) << 8);
        } catch (final java.io.IOException e) {
            return 0;
        }
    }

    @Override
    public String toString() {
        return label.isEmpty() ? id : label;
    }
}
