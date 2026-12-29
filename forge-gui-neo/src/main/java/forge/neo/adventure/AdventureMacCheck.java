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
 * <p>Seis cosas. Tres del estreno en Mac (sh4ka, GitHub #23, 28-12-2026): las
 * medidas de la ventana ({@link WindowUnits}), en que carpeta guarda el
 * Adventure ({@link DataPlaces#adventureShares}) y que los ajustes de Forge que
 * se le cambian mientras juega vuelven a como estaban
 * ({@link AdventureSettings#restore}). La cuarta, de la cueva del mismo dia:
 * que la ventana se sigue al redimensionarla y nace apaisada
 * ({@link WindowFit}). La quinta, del cierre nativo en {@code glClear} al
 * volver de un duelo (28-12-2026): cuando se da por asentada la ventana del
 * Adventure para volver a dibujar ({@link RenderGuard}), y que sin instalarlo
 * (Windows y Linux) pausar y reanudar para salir desde la mesa (29-12-2026) no
 * hacen nada. Y la sexta, del 29-12-2026: que hace el Cmd+Q
 * ({@link MacQuitMenu}), sin pulsarlo. 45 comprobaciones, sin motor y sin
 * ventanas.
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
        follow();
        drawing();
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

    /**
     * La ventana, despues de abrirse (28-12-2026): tras redimensionarla o
     * pasarla a otro monitor, los dialogos de una cueva dejaban de verse y de
     * poder pulsarse, porque Forge calcula sus medidas una vez, al arrancar; y
     * una ventana nacida mas alta que ancha abria la Aventura en modo vertical
     * de movil. Ver {@link WindowFit} y {@link WindowFollow}.
     */
    private static void follow() {
        System.out.println("  La Aventura sigue a su ventana (WindowFit)");
        check(WindowFit.armsHere() == forge.neo.platform.NeoOs.MAC,
                "solo se arma en Mac (este sistema: " + System.getProperty("os.name") + ")");
        final String[] base = {"width=1280", "height=1317"};
        check(WindowFit.withLandscape(base, false) == base, "fuera de Mac, los argumentos tal cual");
        final String[] mac = WindowFit.withLandscape(base, true);
        check(mac.length == 3 && "landscape".equals(mac[2]), "en Mac, con landscape");
        check(WindowFit.withLandscape(mac, true).length == 3, "landscape una sola vez");

        final WindowFit.Settle s = new WindowFit.Settle();
        s.baseline(1280, 800, 2560, 1600);
        check(!s.sample(1280, 800, 2560, 1600, 0) && !s.sample(1280, 800, 2560, 1600, 1000),
                "como al arrancar: no se reajusta");
        check(!s.sample(1000, 800, 2000, 1600, 1000), "redimensionando: espera");
        check(!s.sample(1000, 800, 2000, 1600, 1300), "300 ms quieta: todavia no");
        check(s.sample(1000, 800, 2000, 1600, 1600), "600 ms quieta: reajusta");
        check(!s.sample(1000, 800, 2000, 1600, 2500), "y solo una vez");
        check(!s.sample(1000, 800, 1000, 800, 3000) && s.sample(1000, 800, 1000, 800, 3600),
                "otra pantalla (Retina -> 1x), mismo tamanyo en puntos: reajusta");
        check(!s.sample(0, 0, 0, 0, 5000) && !s.sample(0, 0, 0, 0, 9000), "minimizada (0x0): nada");
        boolean jitter = false;
        for (int i = 0; i < 20; i++) {
            jitter |= s.sample(900 + i, 700, 900 + i, 700, 10_000 + i * 250L);
        }
        check(!jitter, "arrastrando sin parar: nunca a medias");
        check(s.sample(919, 700, 919, 700, 15_250), "al soltarla tras arrastrar: reajusta");

        final WindowFit.Settle b = new WindowFit.Settle();
        b.baseline(1280, 800, 2560, 1600);
        check(!b.sample(1000, 800, 2000, 1600, 0) && b.sample(1000, 800, 2000, 1600, 500),
                "justo 500 ms quieta: reajusta");

        final WindowFit.Settle r = new WindowFit.Settle();
        r.baseline(1280, 800, 2560, 1600);
        check(!r.sample(1000, 800, 2000, 1600, 0) && !r.sample(1000, 800, 2000, 1600, 300)
                && !r.sample(1280, 800, 2560, 1600, 300) && !r.sample(1280, 800, 2560, 1600, 1300),
                "vuelve al tamanyo que ya tenia: nada");

        final WindowFit.Settle n = new WindowFit.Settle();
        check(!n.sample(1280, 800, 2560, 1600, 0) && n.sample(1280, 800, 2560, 1600, 500)
                && !n.sample(1280, 800, 2560, 1600, 1000),
                "sin baseline: reajusta una vez (WindowFollow tiene que llamarlo)");
        check(!n.sample(1280, 800, 0, 0, 2000) && !n.sample(1280, 800, 0, 0, 3000), "sin pixeles (0x0): nada");
    }

    /** Cuando vuelve a dibujar el Adventure tras ocultarse o cambiar su ventana. Ver RenderGuard. */
    private static void drawing() {
        System.out.println("  Dibujo en pausa (RenderGuard)");
        final RenderGuard.Settle hidden = new RenderGuard.Settle(0);
        boolean never = true;
        for (long t = 0; t < RenderGuard.CAP_MS; t += 100) {
            never &= !hidden.ready(t, false, 1280, 800, 2560, 1600);
        }
        check(never, "oculta: no se reanuda (hasta el tope)");
        final RenderGuard.Settle moving = new RenderGuard.Settle(0);
        boolean still = true;
        for (long t = 0; t < 2000; t += 100) {
            final int w = t % 200 == 0 ? 1280 : 2560;
            still &= !moving.ready(t, true, w, 1317, w * 2, 2634);
        }
        check(still, "visible pero cambiando de tamanyo (el mosaico de Amethyst): no");
        final RenderGuard.Settle steady = new RenderGuard.Settle(0);
        steady.ready(1000, true, 2560, 1317, 5120, 2634);
        check(!steady.ready(1400, true, 2560, 1317, 5120, 2634), "visible y quieta 400 ms: todavia no");
        check(steady.ready(1500, true, 2560, 1317, 5120, 2634), "visible y quieta 500 ms: se reanuda");
        final RenderGuard.Settle backbuffer = new RenderGuard.Settle(0);
        backbuffer.ready(0, true, 2560, 1317, 2560, 1317);
        check(!backbuffer.ready(600, true, 2560, 1317, 5120, 2634),
                "solo cambia la superficie (Retina): vuelve a contar");
        final RenderGuard.Settle capped = new RenderGuard.Settle(0);
        check(capped.ready(RenderGuard.CAP_MS, true, 1280, 1317, 2560, 2634) && capped.capped(RenderGuard.CAP_MS),
                "a los 5 s se reanuda aunque siga cambiando");
        check(!RenderGuard.install(false) && !RenderGuard.installed(), "fuera del Mac no se instala");
        RenderGuard.pause();
        check(!RenderGuard.isPaused(), "sin instalar, pausar no hace nada");
        check(resumeForExitIsQuiet(), "sin instalar, reanudar para salir (cerrar desde la mesa) no hace nada");
    }

    /**
     * 29-12-2026: la X de nuestra mesa lo llama en todos los sistemas; fuera del
     * Mac no hay pausa y no puede tocar libGDX (aqui ni siquiera existe). La
     * rama del Mac (reanudar solo con la ventana del mapa oculta, y no volver a
     * pausar despues) necesita ventanas de verdad: solo la cubre la autoprueba
     * {@code -Dneo.adventure.selftest=closeduel}, lanzada a mano.
     */
    private static boolean resumeForExitIsQuiet() {
        try {
            RenderGuard.resumeForExit();
            return !RenderGuard.isPaused() && RenderGuard.resumes == 0;
        } catch (final RuntimeException e) {
            return false;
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
