package forge.neo.adventure;

/**
 * Pasar medidas de ventana entre JavaFX y GLFW (la ventana del Adventure).
 *
 * <p>JavaFX trabaja siempre en puntos. GLFW, con el {@code HdpiMode.Logical}
 * que pone el lanzador de Forge, trabaja en pixeles en Windows y Linux, pero en
 * PUNTOS en macOS. Multiplicar por la escala de la pantalla solo vale en los
 * dos primeros: en un Mac Retina (escala 2) la ventana del Adventure salia al
 * doble de tamanyo y desplazada (27-12-2026, la primera prueba en un Mac de
 * verdad). Ver AdventureMacCheck.
 */
final class WindowUnits {

    private WindowUnits() {
    }

    /** Si GLFW mide en puntos en este sistema. */
    static boolean glfwInPoints() {
        return forge.neo.platform.NeoOs.MAC;
    }

    /** De puntos de JavaFX a unidades de GLFW. */
    static int toGlfw(final double points, final double scale, final boolean inPoints) {
        return (int) Math.round(inPoints ? points : points * scale);
    }

    /** De unidades de GLFW a puntos de JavaFX. */
    static double fromGlfw(final int glfw, final double scale, final boolean inPoints) {
        return inPoints ? glfw : glfw / scale;
    }
}
