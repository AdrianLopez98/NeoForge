package forge.neo.card;

/**
 * Cuanto hay que girar una foto de movil para verla de pie. La camara guarda la foto como
 * salio del sensor y apunta el giro en el EXIF; ni JavaFX ni {@code BitmapFactory} lo miran.
 * Java puro: PC y Android.
 */
public final class PhotoTurn {

    private PhotoTurn() {
    }

    /** 0, 90, 180 o 270 grados a la derecha; 0 si no lo dice o no es un JPG. */
    public static int degrees(final byte[] b) {
        try {
            if (b.length < 4 || (b[0] & 0xFF) != 0xFF || (b[1] & 0xFF) != 0xD8) {
                return 0;
            }
            int at = 2;
            while (at + 4 <= b.length && (b[at] & 0xFF) == 0xFF) {
                final int marker = b[at + 1] & 0xFF;
                if (marker == 0xDA || marker == 0xD9) {
                    return 0;
                }
                final int size = (b[at + 2] & 0xFF) << 8 | b[at + 3] & 0xFF;
                if (marker == 0xE1 && b[at + 4] == 'E' && b[at + 5] == 'x' && b[at + 6] == 'i' && b[at + 7] == 'f') {
                    return fromTiff(b, at + 10);
                }
                at += 2 + size;
            }
        } catch (final ArrayIndexOutOfBoundsException e) {
            // Un EXIF cortado: la foto se queda como esta.
        }
        return 0;
    }

    private static int fromTiff(final byte[] b, final int start) {
        final boolean little = b[start] == 'I';
        final int dir = start + (int) read(b, start + 4, 4, little);
        final int entries = (int) read(b, dir, 2, little);
        for (int i = 0; i < entries; i++) {
            final int e = dir + 2 + i * 12;
            if (read(b, e, 2, little) == 0x0112) {
                final int v = (int) read(b, e + 8, 2, little);
                return v == 3 ? 180 : v == 6 ? 90 : v == 8 ? 270 : 0;
            }
        }
        return 0;
    }

    private static long read(final byte[] b, final int at, final int bytes, final boolean little) {
        long out = 0;
        for (int i = 0; i < bytes; i++) {
            out = out << 8 | b[at + (little ? bytes - 1 - i : i)] & 0xFF;
        }
        return out;
    }
}
