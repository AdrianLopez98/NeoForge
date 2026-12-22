package forge.neo.fx;

/**
 * <b>La lamina</b>: el color de un dibujo mientras se hornea, en flotantes y
 * con el alfa ya multiplicado, que es como se mezcla sin bordes sucios. Al
 * acabar se saca en ARGB corriente ({@link #toArgb()}), que es lo que entienden
 * {@code WritableImage} (escritorio) y {@code Bitmap} (Android).
 */
final class Plate {

    final int w;
    final int h;
    final float[] r;
    final float[] g;
    final float[] b;
    final float[] a;

    Plate(final int w, final int h) {
        this.w = w;
        this.h = h;
        r = new float[w * h];
        g = new float[w * h];
        b = new float[w * h];
        a = new float[w * h];
    }

    static float red(final int c) {
        return ((c >> 16) & 0xFF) / 255f;
    }

    static float green(final int c) {
        return ((c >> 8) & 0xFF) / 255f;
    }

    static float blue(final int c) {
        return (c & 0xFF) / 255f;
    }

    static float alpha(final int c) {
        return (c >>> 24) / 255f;
    }

    /** Pone un pixel encima de lo que haya. */
    void over(final int i, final float cr, final float cg, final float cb, final float ca) {
        if (ca <= 0) {
            return;
        }
        final float k = 1 - ca;
        r[i] = cr * ca + r[i] * k;
        g[i] = cg * ca + g[i] * k;
        b[i] = cb * ca + b[i] * k;
        a[i] = ca + a[i] * k;
    }

    /** Pone un pixel por debajo de lo que haya. */
    void under(final int i, final float cr, final float cg, final float cb, final float ca) {
        final float k = (1 - a[i]) * ca;
        if (k <= 0) {
            return;
        }
        r[i] += cr * k;
        g[i] += cg * k;
        b[i] += cb * k;
        a[i] += k;
    }

    /** Suma luz: aclara lo que hay y, donde no hay nada, deja un resplandor. */
    void light(final int i, final float cr, final float cg, final float cb, final float k) {
        if (k <= 0) {
            return;
        }
        r[i] = Math.min(1, r[i] + cr * k * (1 - r[i]));
        g[i] = Math.min(1, g[i] + cg * k * (1 - g[i]));
        b[i] = Math.min(1, b[i] + cb * k * (1 - b[i]));
        a[i] = Math.min(1, a[i] + k * (1 - a[i]));
    }

    void over(final Mask m, final int argb) {
        final float ca = alpha(argb);
        for (int i = 0; i < a.length; i++) {
            if (m.a[i] > 0) {
                over(i, red(argb), green(argb), blue(argb), m.a[i] * ca);
            }
        }
    }

    void under(final Mask m, final int argb) {
        final float ca = alpha(argb);
        for (int i = 0; i < a.length; i++) {
            if (m.a[i] > 0) {
                under(i, red(argb), green(argb), blue(argb), m.a[i] * ca);
            }
        }
    }

    void light(final Mask m, final int argb, final double k) {
        final float ca = (float) (alpha(argb) * k);
        for (int i = 0; i < a.length; i++) {
            if (m.a[i] > 0) {
                light(i, red(argb), green(argb), blue(argb), m.a[i] * ca);
            }
        }
    }

    /** Lo que tapa el dibujo entero, para sacarle la sombra o el resplandor. */
    Mask coverage() {
        final Mask m = new Mask(w, h);
        System.arraycopy(a, 0, m.a, 0, a.length);
        return m;
    }

    /** ARGB sin multiplicar, fila a fila. */
    int[] toArgb() {
        final int[] out = new int[w * h];
        for (int i = 0; i < out.length; i++) {
            final float al = a[i];
            if (al < 0.002f) {
                continue;
            }
            final float k = 255f / al;
            out[i] = (byte8(al * 255f) << 24) | (byte8(r[i] * k) << 16) | (byte8(g[i] * k) << 8) | byte8(b[i] * k);
        }
        return out;
    }

    private static int byte8(final float v) {
        return v <= 0 ? 0 : v >= 255 ? 255 : (int) (v + 0.5f);
    }

    /** Entre dos colores, por canales. */
    static int mix(final int c0, final int c1, final double t) {
        final double k = t < 0 ? 0 : t > 1 ? 1 : t;
        final int al = (int) Math.round((c0 >>> 24) + ((c1 >>> 24) - (c0 >>> 24)) * k);
        final int rr = (int) Math.round(((c0 >> 16) & 0xFF) + (((c1 >> 16) & 0xFF) - ((c0 >> 16) & 0xFF)) * k);
        final int gg = (int) Math.round(((c0 >> 8) & 0xFF) + (((c1 >> 8) & 0xFF) - ((c0 >> 8) & 0xFF)) * k);
        final int bb = (int) Math.round((c0 & 0xFF) + ((c1 & 0xFF) - (c0 & 0xFF)) * k);
        return (al << 24) | (rr << 16) | (gg << 8) | bb;
    }
}
