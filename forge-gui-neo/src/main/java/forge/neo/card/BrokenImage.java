package forge.neo.card;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;

/**
 * <b>Un fichero de imagen vacio no es una imagen: es una descarga cortada.</b>
 *
 * <p>El descargador de Forge ({@code GuiDownloadService}, el de "todas las
 * impresiones" y "por expansion") escribe directamente en el fichero final: si
 * se corta la red o se cierra el juego, queda vacio. Y un movil que se apaga a
 * mitad de una escritura deja el tamanyo puesto y todo a ceros. Como el
 * fichero EXISTE, nadie volvia a pedir esa carta: sin arte para siempre, ni
 * reiniciando ni volviendo a bajar el arte. Visto el 17-12-2026 (108 asi en el
 * emulador).
 *
 * <p>A proposito solo se mira eso, vacio o a ceros, y no "no se puede abrir":
 * en esa carpeta tambien hay imagenes que pone el jugador, y una en un formato
 * raro no se borra.
 *
 * <p>Clase pura: la usa tambien Android.
 */
public final class BrokenImage {

    private static final int HEAD = 16;

    private BrokenImage() {
    }

    public static boolean isBroken(final File f) {
        if (f == null || !f.isFile()) {
            return false;
        }
        if (f.length() == 0) {
            return true;
        }
        try (FileInputStream in = new FileInputStream(f)) {
            for (int i = 0; i < HEAD; i++) {
                final int b = in.read();
                if (b < 0) {
                    break;
                }
                if (b != 0) {
                    return false;
                }
            }
            return true;
        } catch (final IOException e) {
            // No se puede leer ahora (un antivirus, permisos): no es cosa nuestra.
            return false;
        }
    }

    /** La borra si esta rota. true si lo estaba y ya no esta. */
    public static boolean discard(final File f) {
        return isBroken(f) && f.delete();
    }
}
