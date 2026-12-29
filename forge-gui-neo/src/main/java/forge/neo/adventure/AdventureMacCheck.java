package forge.neo.adventure;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.List;

import forge.neo.data.DataPlaces;

/**
 * {@code adventuremaccheck}: lo de la Aventura en Mac que se puede comprobar sin
 * un Mac. Las reglas reciben el sistema como parametro, asi que da lo mismo en
 * que maquina se corra; {@code mac/probar.sh} lo pasa ademas en los de GitHub.
 *
 * <p>Cuatro cosas. Tres del estreno en Mac (sh4ka, GitHub #23, 28-12-2026): las
 * medidas de la ventana ({@link WindowUnits}), en que carpeta guarda el
 * Adventure ({@link DataPlaces#adventureShares}) y que los ajustes de Forge que
 * se le cambian mientras juega vuelven a como estaban
 * ({@link AdventureSettings#restore}). Y la del 29-12-2026: que hace el Cmd+Q
 * ({@link MacQuitMenu}), sin pulsarlo. Sin motor y sin ventanas.
 */
public final class AdventureMacCheck {

    private static int passed;
    private static int failed;

    private AdventureMacCheck() {
    }

    public static void run() {
        passed = 0;
        failed = 0;
        window();
        folder();
        quit();
        try {
            preferences();
        } catch (final IOException e) {
            check(false, "los ajustes de Forge: " + e);
        }
        System.out.println();
        if (failed > 0) {
            System.out.println("FALLO - " + failed + " de " + (passed + failed) + " comprobaciones");
            throw new IllegalStateException(failed + " comprobacion(es) de la Aventura en Mac han fallado");
        }
        System.out.println("OK - " + passed + " comprobaciones");
    }

    private static void window() {
        System.out.println("  La ventana: de puntos de JavaFX a unidades de GLFW");
        check(WindowUnits.scale(1.5, false) == 1.5, "Windows y Linux al 150 %: por 1,5, como siempre");
        check(WindowUnits.scale(1, false) == 1, "Windows y Linux al 100 %: igual");
        check(WindowUnits.scale(2, true) == 1, "Mac Retina (escala 2): los puntos se quedan como estan");
    }

    private static void folder() {
        System.out.println("  La carpeta de sus partidas");
        final File root = new File("Forge");
        final File shared = new File(root, "adventure");
        final File own = new File(root, "neo" + File.separator + "adventure" + File.separator + "Forge"
                + File.separator + "adventure");
        check(DataPlaces.adventure(root, true, false).equals(shared), "con perfil (el paquete de Windows y Linux): la de Forge");
        check(DataPlaces.adventure(root, false, false).equals(own), "sin perfil en Windows y Linux: una propia");
        check(DataPlaces.adventure(root, false, true).equals(shared), "en Mac: la de Forge, que alli no mira APPDATA");
        check(DataPlaces.adventure(root, true, true).equals(shared), "en Mac con perfil: tambien");
    }

    /**
     * El Cmd+Q: en el mapa cierra como el boton rojo; con nuestra ventana, se lo
     * deja a JavaFX; y el "Salir" que pulsa la autoprueba es el de Cmd+Q.
     */
    private static void quit() {
        System.out.println("  Cmd+Q en la Aventura");
        check(!MacQuitMenu.wanted(false, null), "en Windows y Linux no se arma");
        check(MacQuitMenu.wanted(true, null), "en Mac, si");
        check(!MacQuitMenu.wanted(true, "false"), "en Mac con " + MacQuitMenu.PROPERTY + "=false, no (el control negativo)");
        check(MacQuitMenu.closesForge(false), "en el mapa (ninguna ventana de JavaFX a la vista): cierra como el boton rojo");
        check(!MacQuitMenu.closesForge(true), "con un duelo o el editor delante: solo lo de JavaFX, para no salir dos veces");
        check(MacQuitMenu.isQuitShortcut('q', 16), "el Salir del menu de JavaFX se reconoce por Cmd+Q");
        check(!MacQuitMenu.isQuitShortcut('h', 16) && !MacQuitMenu.isQuitShortcut('q', 0),
                "y no Cmd+H (Ocultar) ni una Q sin Cmd");
        String missing;
        try {
            missing = MacQuitMenu.missingForTest();
        } catch (final Throwable e) {
            missing = e.toString();
        }
        check(missing == null, "el envoltorio pasa a JavaFX todos los avisos de Glass"
                + (missing == null ? "" : ": le falta " + missing));
    }

    /** Un Mac con Forge instalado comparte forge.preferences: al salir, como estaba. */
    private static void preferences() throws IOException {
        System.out.println("  Los ajustes de Forge, al salir de la Aventura");
        final File dir = Files.createTempDirectory("neo-aventura-mac").toFile();
        final File file = new File(dir, "forge.preferences");
        try {
            Files.write(file.toPath(), Arrays.asList("UI_LANGUAGE=es-ES", "UI_VOL_MUSIC=70", "OTRO=1"),
                    StandardCharsets.UTF_8);
            final var before = AdventureSettings.remember(dir);
            // Lo que le ponemos nosotros, y lo que el juego escribe por su cuenta.
            Files.write(file.toPath(), Arrays.asList("UI_LANGUAGE=en-US", "UI_VOL_MUSIC=0", "OTRO=2",
                    "UI_SELECTOR_MODE=Adventure"), StandardCharsets.UTF_8);
            AdventureSettings.restore(dir, before);
            final List<String> now = Files.readAllLines(file.toPath(), StandardCharsets.UTF_8);
            check(now.contains("UI_LANGUAGE=es-ES") && now.contains("UI_VOL_MUSIC=70"),
                    "su idioma y su musica vuelven " + now);
            check(now.stream().noneMatch(l -> l.startsWith("UI_SELECTOR_MODE")), "lo que no estaba puesto se quita");
            check(now.contains("OTRO=2"), "lo demas se queda como lo dejo el juego");
            Files.delete(file.toPath());
            final var none = AdventureSettings.remember(dir);
            Files.write(file.toPath(), Arrays.asList("UI_VOL_MUSIC=0", "OTRO=3"), StandardCharsets.UTF_8);
            AdventureSettings.restore(dir, none);
            check(Files.readAllLines(file.toPath(), StandardCharsets.UTF_8).equals(Arrays.asList("OTRO=3")),
                    "sin fichero antes (Mac sin Forge): quedan los de fabrica");
        } finally {
            Files.deleteIfExists(file.toPath());
            Files.deleteIfExists(dir.toPath());
        }
    }

    private static void check(final boolean ok, final String what) {
        if (ok) {
            passed++;
        } else {
            failed++;
        }
        System.out.println((ok ? "  [OK ] " : "  [MAL] ") + what);
    }
}
