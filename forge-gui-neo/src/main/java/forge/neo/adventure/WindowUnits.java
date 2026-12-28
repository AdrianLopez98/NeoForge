package forge.neo.adventure;

import forge.neo.platform.NeoOs;

/**
 * Pasar medidas de ventana entre JavaFX (la nuestra) y GLFW (la del Adventure).
 *
 * <p>JavaFX mide siempre en puntos. GLFW, en Windows y Linux, en pixeles: hay
 * que multiplicar por la escala de la pantalla. En un Mac tambien mide en
 * puntos, y multiplicando, en una pantalla Retina la ventana del Adventure salia
 * al doble y descolocada (sh4ka, GitHub #23, 27-12-2026, la primera prueba en un
 * Mac de verdad). Lo comprueba {@link AdventureMacCheck}.
 */
final class WindowUnits {

    private WindowUnits() {
    }

    /** Por cuanto hay que multiplicar los puntos de JavaFX para dar unidades de GLFW aqui. */
    static double scale(final double outputScale) {
        return scale(outputScale, NeoOs.MAC);
    }

    static double scale(final double outputScale, final boolean mac) {
        return mac ? 1 : outputScale;
    }
}
