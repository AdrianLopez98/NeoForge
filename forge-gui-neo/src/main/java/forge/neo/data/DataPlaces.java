package forge.neo.data;

import java.io.File;

import forge.neo.NeoLog;
import forge.neo.NeoPortable;

/**
 * Donde viven tus datos EN EL ESCRITORIO, para {@link NeoBackup}. Sin tocar
 * ForgeConstants: se usa tambien en el arranque, antes del motor.
 *
 * <p>La Aventura es la unica que cambia: el {@code .exe} portable lleva perfil
 * y la guarda donde Forge ({@code datos/adventure}); sin perfil (desarrollo) se
 * lanza con su propio APPDATA y queda en
 * {@code <datos>/neo/adventure/Forge/adventure}. En Mac, siempre donde Forge. La
 * regla es {@link #adventureShares}, la misma que usa {@code AdventureLauncher}.
 */
public final class DataPlaces {

    private DataPlaces() {
    }

    public static NeoBackup.Places desktop() {
        final File root = NeoLog.dataRoot();
        return new NeoBackup.Places(root,
                adventure(root, NeoPortable.dataDir() != null, forge.neo.platform.NeoOs.MAC));
    }

    /** Donde quedan las partidas de la Aventura. */
    public static File adventure(final File root, final boolean profile, final boolean mac) {
        return adventureShares(profile, mac)
                ? new File(root, "adventure")
                : new File(root, "neo" + File.separator + "adventure" + File.separator + "Forge"
                        + File.separator + "adventure");
    }

    /**
     * Si la Aventura usa la misma carpeta de Forge que NeoForge.
     *
     * <p>Con perfil si, porque el perfil manda. Sin el, en Windows y Linux se le
     * da una propia cambiandole {@code APPDATA}. En Mac eso no sirve: Forge usa
     * alli siempre {@code ~/Library/Application Support/Forge}
     * ({@code ForgeProfileProperties}), y los ajustes que se le preparaban en la
     * "propia" no los leia nadie (sh4ka, GitHub #23, 27-12-2026).
     */
    public static boolean adventureShares(final boolean profile, final boolean mac) {
        return profile || mac;
    }

    /** "windows", "mac" o "linux": para el manifest y para decir de donde viene un zip. */
    public static String platform() {
        final String os = System.getProperty("os.name", "").toLowerCase(java.util.Locale.ROOT);
        return os.contains("win") ? "windows" : os.contains("mac") ? "mac" : "linux";
    }
}
