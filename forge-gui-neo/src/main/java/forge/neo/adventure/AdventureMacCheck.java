package forge.neo.adventure;

/**
 * La Aventura en Mac: lo que se puede comprobar sin abrir ventanas.
 *
 * <p>27-12-2026, preparando la Aventura para macOS (la primera vez que se
 * probo en un Mac de verdad, un MacBook Pro M2 Pro):
 * <ul>
 *   <li><b>La ventana, al doble en Retina.</b> NeoForge le pasa al Adventure
 *       donde esta su ventana en pixeles (puntos de JavaFX por la escala de la
 *       pantalla), y GLFW en Windows y Linux trabaja en pixeles. En macOS, con
 *       el {@code HdpiMode.Logical} que pone Forge, trabaja en PUNTOS: con la
 *       escala 2 de un Retina la ventana salia al doble y desplazada. Ver
 *       {@link WindowUnits}.</li>
 *   <li><b>La carpeta de datos.</b> Sin perfil, en Windows y Linux se le da al
 *       Adventure una carpeta propia cambiandole {@code APPDATA}; Forge en Mac
 *       no mira {@code APPDATA} (siempre
 *       {@code ~/Library/Application Support/Forge}), asi que los ajustes que se
 *       le preparaban iban a una carpeta que nunca leia. Ver
 *       {@link AdventureLauncher#sharesForgeFolder}.</li>
 * </ul>
 *
 * <p>No carga el motor ni abre ventanas: las cuentas se comprueban con el
 * sistema como parametro, asi que da lo mismo en que maquina se corra.
 */
public final class AdventureMacCheck {

    private AdventureMacCheck() {
    }

    private static int passed;
    private static int failed;

    public static void run() {
        passed = 0;
        failed = 0;

        System.out.println("  Coordenadas de ventana (JavaFX en puntos -> GLFW)");
        check(WindowUnits.toGlfw(100.0, 1.5, false) == 150, "Windows al 150 %: 100 puntos son 150 pixeles");
        check(WindowUnits.fromGlfw(150, 1.5, false) == 100.0, "Windows al 150 %: y 150 pixeles, 100 puntos");
        check(WindowUnits.toGlfw(100.0, 1.0, false) == 100, "Windows al 100 %: sin cambios");
        check(WindowUnits.toGlfw(100.0, 2.0, true) == 100, "Mac Retina: 100 puntos siguen siendo 100");
        check(WindowUnits.fromGlfw(100, 2.0, true) == 100.0, "Mac Retina: y de vuelta, igual");
        check(WindowUnits.glfwInPoints() == forge.neo.platform.NeoOs.MAC,
                "GLFW en puntos solo en Mac (este sistema: " + System.getProperty("os.name") + ")");
        System.out.println();

        System.out.println("  Carpeta de datos del Adventure");
        check(AdventureLauncher.sharesForgeFolder(true, false), "con perfil (el .exe): la misma que NeoForge");
        check(AdventureLauncher.sharesForgeFolder(true, true), "con perfil en Mac: la misma que NeoForge");
        check(!AdventureLauncher.sharesForgeFolder(false, false), "Windows y Linux sin perfil: una propia");
        check(AdventureLauncher.sharesForgeFolder(false, true), "Mac sin perfil: la misma (APPDATA no vale alli)");
        System.out.println();

        if (failed == 0) {
            System.out.println("OK - " + passed + " comprobaciones");
        } else {
            System.out.println("[MAL] " + failed + " de " + (passed + failed) + " comprobaciones");
        }
    }

    private static void check(final boolean ok, final String what) {
        if (ok) {
            passed++;
            System.out.println("    [ok]  " + what);
        } else {
            failed++;
            System.out.println("    [MAL] " + what);
        }
    }
}
