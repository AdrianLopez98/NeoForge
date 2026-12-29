package forge.neo.adventure;

import javafx.application.Platform;

/**
 * arranca el Adventure de Forge tal cual, con JavaFX ya vivo al lado
 * para que sus combates salgan en la mesa de NeoForge.
 */
public final class AdventureNeoMain {

    static {
        // Los informes de fallos a Forge, apagados (Ana, 24-12-2026: "que no
        // se envie nada a su servidor"). Desde #13459 su forge.app.Main arranca
        // Sentry, que manda cada excepcion sin preguntar al jugador. Se le dice
        // por su configuracion externa, que BugReporter.initSentry respeta.
        // Lo vigila AdventureCheck.
        System.setProperty("sentry.enabled", "false");
    }

    private AdventureNeoMain() {
    }

    /**
     * Las opciones que manda el menu. Normalmente llegan como {@code -D}; desde
     * el {@code .exe} no se pueden pasar {@code -D} al proceso, y llegan en esta
     * variable de entorno ({@code clave=valor} separados por saltos de linea).
     */
    static final String PROPS_ENV = "NEO_ADVENTURE_PROPS";

    public static void main(final String[] args) {
        final String props = System.getenv(PROPS_ENV);
        if (props != null) {
            for (final String line : props.split("\n")) {
                final int eq = line.indexOf('=');
                if (eq > 0) {
                    System.setProperty(line.substring(0, eq), line.substring(eq + 1));
                }
            }
        }
        System.setProperty(forge.neo.NeoSettings.ADVENTURE_PROCESS, "true");
        // JavaFX primero, en su propio hilo; el principal se lo queda libGDX.
        // Tambien aqui, y antes de arrancar JavaFX: este proceso no pasa por
        // NeoMain. Es donde se reporto la pantalla en blanco (ver PrismGuard).
        forge.neo.platform.PrismGuard.beforeJavaFx();
        Platform.startup(() -> NeoDuelBridge.log("JavaFX listo"));
        forge.neo.platform.PrismGuard.install(NeoDuelBridge::log);
        Platform.setImplicitExit(false);
        // En Mac, el Cmd+Q del mapa (29-12-2026). Ver MacQuitMenu. Despues de
        // setImplicitExit(false) (esconde una ventana de JavaFX, la unica) y antes
        // de forge.app.Main (espera a tener el menu antes de que exista la de GLFW).
        MacQuitMenu.arm();
        NeoDuelBridge.log("puente " + (NeoDuelBridge.enabled() ? "ENCENDIDO" : "apagado")
                + ", arrancando el Adventure de Forge");
        SelfTest.arm();
        SceneTrace.arm();
        StarterDeck.arm();
        AcquiredLedger.arm();
        WindowPlacement.arm();
        // Al cerrar la ventana del Adventure, se cierra todo. Y pase lo que
        // pase: si su bucle revienta (el libro de misiones en espanyol,
        // 19-09-2026), la excepcion sale por aqui, y sin el finally el proceso
        // se quedaba vivo, sin ventana y con la musica sonando — y NeoForge no
        // dejaba volver a abrir la Aventura porque la creia abierta.
        try {
            forge.app.Main.main(WindowPlacement.launcherArgs(args));
        } catch (final Throwable e) {
            NeoDuelBridge.log("el Adventure se ha cerrado por un error: " + e);
            e.printStackTrace();
        } finally {
            // En Mac, cerrar las ventanas con JavaFX aun vivo, o el proceso muere
            // al salir ("quit unexpectedly"). Ver MacQuit.
            forge.neo.platform.MacQuit.closeWindowsAndWait();
            Platform.exit();
            System.exit(0);
        }
    }
}
