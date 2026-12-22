package forge.neo.fx;

/**
 * <b>Letras con volumen</b>: el nombre de un comandante cuando entra, el numero
 * de un dano. La misma luz y los mismos materiales que los dibujos
 * ({@link Relief}), para que un rotulo de oro sea el oro de las reliquias.
 *
 * <p>La forma de la letra la pone cada interfaz (su letra, su idioma: aqui no
 * se sabe escribir en arabe), pintada en cualquier color sobre transparente.
 * De ahi solo se mira la transparencia. Se hace una vez y es una imagen.
 */
public final class Letters {

    private Letters() {
    }

    /** El numero de un dano. */
    public static final Mat WOUND = Mat.of(0xFF5A0508, 0xFFC01A1C, 0xFFFF5A3C, 0xFFFFC9A6, 0xFFFFFFFF);
    /** Y el de un veneno. */
    public static final Mat POISON = Mat.of(0xFF123A0C, 0xFF2F8F22, 0xFF7ADF52, 0xFFDCFFB4, 0xFFFFFFFF);

    /** Lo que hay que dejar libre alrededor del texto, en tamanyos de letra. */
    public static final double MARGIN = 0.34;

    /**
     * @param text el texto ya pintado, ARGB fila a fila, con {@link #MARGIN} libre por cada lado
     * @param size lo que mide la letra, en pixeles de esa imagen
     */
    public static Relief.Baked emboss(final int[] text, final int w, final int h, final Mat mat, final double size) {
        final Mask m = new Mask(w, h);
        for (int i = 0; i < m.a.length; i++) {
            m.a[i] = (text[i] >>> 24) / 255f;
        }
        final Plate plate = new Plate(w, h);
        final Mask rim = m.grown(Math.max(1, 0.042 * size));
        // La sombra, ancha y caida: es lo que la despega de un fondo claro.
        final int fall = (int) Math.round(0.05 * size);
        final Mask far = rim.blur(0.22 * size);
        final Mask near = rim.blur(0.07 * size);
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                final float a = Math.min(1, 1.15f * far.a[y * w + x]) * 0.62f;
                final float b = y >= fall ? near.a[(y - fall) * w + x] * 0.70f : 0;
                plate.over(y * w + x, 0, 0, 0, a + b * (1 - a));
            }
        }
        plate.over(rim, Plate.mix(mat.ramp[0], 0xFF000000, 0.6));
        Relief.shade(plate, m, 0, 0, w / 2.0, h / 2.0, new Relief.Part("", mat).chisel().high(1.15), size / 100);
        return new Relief.Baked(w, h, plate.toArgb());
    }
}
