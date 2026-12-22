package forge.neo.fx;

import java.util.Arrays;

/**
 * <b>Una mascara de grises</b> (0 a 1 por pixel) y lo que hace falta para
 * trabajar con ella: rellenar y trazar un {@link PathFlat} con los bordes
 * suaves, desenfocar, medir a que distancia esta el borde y ruido.
 *
 * <p>Java puro. Se usa <b>una vez por dibujo</b>, al hornearlo
 * ({@link SpriteBaker}, {@link Relief}), nunca en cada fotograma: aqui se gasta
 * la CPU para que luego mover el dibujo no cueste nada.
 */
final class Mask {

    final int w;
    final int h;
    final float[] a;

    Mask(final int w, final int h) {
        this.w = w;
        this.h = h;
        this.a = new float[w * h];
    }

    private Mask(final int w, final int h, final float[] a) {
        this.w = w;
        this.h = h;
        this.a = a;
    }

    Mask copy() {
        return new Mask(w, h, a.clone());
    }

    // ------------------------------------------------------------------
    //  Dibujar
    // ------------------------------------------------------------------

    /**
     * El relleno de un trazado, escalado por {@code sc} y llevado a
     * ({@code ox}, {@code oy}). Por area firmada: cada borde apunta cuanto tapa y al
     * final se suma la fila. Los bordes salen con su cobertura exacta y un
     * contorno interior en sentido contrario es un hueco, como en un SVG.
     */
    static Mask fill(final PathFlat p, final double sc, final double ox, final double oy, final int w, final int h) {
        final float[] acc = new float[w * h + 2];
        for (final double[] l : p.lines) {
            final int k = l.length;
            double x0 = l[k - 2] * sc + ox;
            double y0 = l[k - 1] * sc + oy;
            for (int i = 0; i < k; i += 2) {
                final double x1 = l[i] * sc + ox;
                final double y1 = l[i + 1] * sc + oy;
                edge(acc, w, h, x0, y0, x1, y1);
                x0 = x1;
                y0 = y1;
            }
        }
        final Mask m = new Mask(w, h);
        for (int y = 0; y < h; y++) {
            float sum = 0;
            final int row = y * w;
            for (int x = 0; x < w; x++) {
                sum += acc[row + x];
                final float v = Math.abs(sum);
                m.a[row + x] = v > 1 ? 1 : v < 0.002f ? 0 : v;
            }
        }
        return m;
    }

    private static void edge(final float[] acc, final int w, final int h, final double ax, final double ay,
            final double bx, final double by) {
        if (ay == by) {
            return;
        }
        final double dir = ay < by ? 1 : -1;
        double x = dir > 0 ? ax : bx;
        double y0 = dir > 0 ? ay : by;
        final double xEnd = dir > 0 ? bx : ax;
        final double y1 = Math.min(h, dir > 0 ? by : ay);
        final double yTop = y0;
        final double dxdy = (xEnd - x) / ((dir > 0 ? by : ay) - y0);
        if (y1 <= 0 || y0 >= h) {
            return;
        }
        if (y0 < 0) {
            x += (0 - yTop) * dxdy;
            y0 = 0;
        }
        for (int y = (int) y0; y < h && y < y1; y++) {
            final double dy = Math.min(y + 1, y1) - Math.max(y, y0);
            if (dy <= 0) {
                continue;
            }
            final double next = x + dxdy * dy;
            final double d = dy * dir;
            final double lo = clampX(Math.min(x, next), w);
            final double hi = clampX(Math.max(x, next), w);
            final int row = y * w;
            final int i0 = (int) lo;
            final int i1 = (int) Math.ceil(hi);
            if (i1 <= i0 + 1) {
                final double mid = 0.5 * (lo + hi) - i0;
                acc[row + i0] += d - d * mid;
                put(acc, row, i0 + 1, w, d * mid);
            } else {
                final double s = 1 / (hi - lo);
                final double f0 = lo - i0;
                final double a0 = 0.5 * s * (1 - f0) * (1 - f0);
                final double f1 = hi - i1 + 1;
                final double am = 0.5 * s * f1 * f1;
                acc[row + i0] += d * a0;
                if (i1 == i0 + 2) {
                    put(acc, row, i0 + 1, w, d * (1 - a0 - am));
                } else {
                    final double a1 = s * (1.5 - f0);
                    put(acc, row, i0 + 1, w, d * (a1 - a0));
                    for (int xi = i0 + 2; xi < i1 - 1; xi++) {
                        put(acc, row, xi, w, d * s);
                    }
                    final double a2 = a1 + (i1 - i0 - 3) * s;
                    put(acc, row, i1 - 1, w, d * (1 - a2 - am));
                }
                put(acc, row, i1, w, d * am);
            }
            x = next;
        }
    }

    private static double clampX(final double x, final int w) {
        return x < 0 ? 0 : x > w - 1 ? w - 1 : x;
    }

    /** Lo que se sale por la derecha de la fila no puede tapar la siguiente. */
    private static void put(final float[] acc, final int row, final int x, final int w, final double v) {
        if (x < w) {
            acc[row + x] += v;
        }
    }

    /**
     * El trazado como linea de grosor {@code width} (en unidades del dibujo), con
     * las puntas redondas. {@code taper}: 1 = igual de gorda entera; 0 = acaba en
     * punta por los dos lados.
     */
    static Mask stroke(final PathFlat p, final double sc, final double ox, final double oy, final int w, final int h,
            final double width, final double taper) {
        final Mask m = new Mask(w, h);
        for (final double[] l : p.lines) {
            double total = 0;
            for (int i = 2; i < l.length; i += 2) {
                total += Math.hypot(l[i] - l[i - 2], l[i + 1] - l[i - 1]);
            }
            double at = 0;
            for (int i = 2; i < l.length; i += 2) {
                final double seg = Math.hypot(l[i] - l[i - 2], l[i + 1] - l[i - 1]);
                final double r0 = radius(width * sc / 2, taper, total <= 0 ? 0.5 : at / total);
                final double r1 = radius(width * sc / 2, taper, total <= 0 ? 0.5 : (at + seg) / total);
                m.capsule(l[i - 2] * sc + ox, l[i - 1] * sc + oy, l[i] * sc + ox, l[i + 1] * sc + oy, r0, r1);
                at += seg;
            }
        }
        return m;
    }

    private static double radius(final double r, final double taper, final double at) {
        return r * (taper + (1 - taper) * Math.sin(Math.PI * Math.max(0, Math.min(1, at))));
    }

    private void capsule(final double x0, final double y0, final double x1, final double y1, final double r0,
            final double r1) {
        final double rm = Math.max(r0, r1) + 1;
        final int ax = Math.max(0, (int) Math.floor(Math.min(x0, x1) - rm));
        final int bx = Math.min(w - 1, (int) Math.ceil(Math.max(x0, x1) + rm));
        final int ay = Math.max(0, (int) Math.floor(Math.min(y0, y1) - rm));
        final int by = Math.min(h - 1, (int) Math.ceil(Math.max(y0, y1) + rm));
        final double dx = x1 - x0;
        final double dy = y1 - y0;
        final double len2 = dx * dx + dy * dy;
        for (int y = ay; y <= by; y++) {
            for (int x = ax; x <= bx; x++) {
                final double px = x + 0.5 - x0;
                final double py = y + 0.5 - y0;
                final double t = len2 <= 0 ? 0 : Math.max(0, Math.min(1, (px * dx + py * dy) / len2));
                final double d = Math.hypot(px - dx * t, py - dy * t);
                final double c = r0 + (r1 - r0) * t - d + 0.5;
                if (c > 0) {
                    final float v = c > 1 ? 1 : (float) c;
                    if (v > a[y * w + x]) {
                        a[y * w + x] = v;
                    }
                }
            }
        }
    }

    /** Engordada {@code r} pixeles por todos los lados: el contorno de algo que no tiene trazado. */
    Mask grown(final double r) {
        final int k = (int) Math.ceil(r);
        final Mask out = new Mask(w, h);
        for (int dy = -k; dy <= k; dy++) {
            for (int dx = -k; dx <= k; dx++) {
                final double near = r + 0.5 - Math.hypot(dx, dy);
                if (near <= 0) {
                    continue;
                }
                final float c = near > 1 ? 1 : (float) near;
                for (int y = Math.max(0, dy); y < Math.min(h, h + dy); y++) {
                    for (int x = Math.max(0, dx); x < Math.min(w, w + dx); x++) {
                        final float v = a[(y - dy) * w + x - dx] * c;
                        if (v > out.a[y * w + x]) {
                            out.a[y * w + x] = v;
                        }
                    }
                }
            }
        }
        return out;
    }

    /** Se queda con lo mayor de las dos (unir). */
    Mask union(final Mask o) {
        for (int i = 0; i < a.length; i++) {
            if (o.a[i] > a[i]) {
                a[i] = o.a[i];
            }
        }
        return this;
    }

    /** Se quita lo que tape la otra. */
    Mask minus(final Mask o) {
        for (int i = 0; i < a.length; i++) {
            a[i] *= 1 - o.a[i];
        }
        return this;
    }

    /** Se queda con lo que tapen las dos. */
    Mask times(final Mask o) {
        for (int i = 0; i < a.length; i++) {
            a[i] *= o.a[i];
        }
        return this;
    }

    // ------------------------------------------------------------------
    //  Desenfocar
    // ------------------------------------------------------------------

    /** Desenfocada: tres pasadas de caja, que a ojo es una campana de Gauss de radio {@code r}. */
    Mask blur(final double r) {
        if (r < 0.4) {
            return copy();
        }
        float[] src = a.clone();
        float[] tmp = new float[a.length];
        // El ancho de cada caja para que las tres sumen la desviacion pedida.
        final double sigma = r / 2;
        final int box = Math.max(1, (int) Math.round(Math.sqrt(4 * sigma * sigma + 1)));
        final int half = Math.max(1, box / 2);
        for (int k = 0; k < 3; k++) {
            boxH(src, tmp, w, h, half);
            boxV(tmp, src, w, h, half);
        }
        return new Mask(w, h, src);
    }

    private static void boxH(final float[] s, final float[] d, final int w, final int h, final int r) {
        final float inv = 1f / (2 * r + 1);
        for (int y = 0; y < h; y++) {
            final int row = y * w;
            float sum = 0;
            for (int x = -r; x <= r; x++) {
                sum += x >= 0 && x < w ? s[row + x] : 0;
            }
            for (int x = 0; x < w; x++) {
                d[row + x] = sum * inv;
                final int out = x - r;
                final int in = x + r + 1;
                sum += (in < w ? s[row + in] : 0) - (out >= 0 ? s[row + out] : 0);
            }
        }
    }

    private static void boxV(final float[] s, final float[] d, final int w, final int h, final int r) {
        final float inv = 1f / (2 * r + 1);
        final float[] sum = new float[w];
        for (int y = 0; y <= r && y < h; y++) {
            for (int x = 0; x < w; x++) {
                sum[x] += s[y * w + x];
            }
        }
        for (int y = 0; y < h; y++) {
            final int row = y * w;
            final int out = (y - r) * w;
            final int in = (y + r + 1) * w;
            for (int x = 0; x < w; x++) {
                d[row + x] = sum[x] * inv;
                sum[x] += (y + r + 1 < h ? s[in + x] : 0) - (y - r >= 0 ? s[out + x] : 0);
            }
        }
    }

    // ------------------------------------------------------------------
    //  Distancia al borde
    // ------------------------------------------------------------------

    /** A cuantos pixeles esta el borde, por dentro (0 fuera). Exacta, de Felzenszwalb. */
    float[] inside() {
        final int n = Math.max(w, h);
        final double inf = 1e12;
        final double[] g = new double[w * h];
        for (int i = 0; i < g.length; i++) {
            g[i] = a[i] >= 0.5f ? inf : 0;
        }
        final double[] f = new double[n + 2];
        final double[] d = new double[n + 2];
        final int[] v = new int[n + 2];
        final double[] z = new double[n + 3];
        // El borde de la imagen cuenta como fuera: una fila y una columna de mas.
        for (int x = 0; x < w; x++) {
            f[0] = 0;
            f[h + 1] = 0;
            for (int y = 0; y < h; y++) {
                f[y + 1] = g[y * w + x];
            }
            dt(f, d, v, z, h + 2);
            for (int y = 0; y < h; y++) {
                g[y * w + x] = d[y + 1];
            }
        }
        final float[] out = new float[w * h];
        for (int y = 0; y < h; y++) {
            f[0] = 0;
            f[w + 1] = 0;
            System.arraycopy(g, y * w, f, 1, w);
            dt(f, d, v, z, w + 2);
            for (int x = 0; x < w; x++) {
                final int i = y * w + x;
                // La cobertura del borde afina la distancia por debajo del pixel.
                out[i] = a[i] <= 0 ? 0 : (float) Math.max(a[i] * 0.5, Math.sqrt(d[x + 1]) - 0.5);
            }
        }
        return out;
    }

    private static void dt(final double[] f, final double[] d, final int[] v, final double[] z, final int n) {
        int k = 0;
        v[0] = 0;
        z[0] = -1e20;
        z[1] = 1e20;
        for (int q = 1; q < n; q++) {
            double s = (f[q] + (double) q * q - (f[v[k]] + (double) v[k] * v[k])) / (2.0 * q - 2.0 * v[k]);
            while (s <= z[k]) {
                k--;
                s = (f[q] + (double) q * q - (f[v[k]] + (double) v[k] * v[k])) / (2.0 * q - 2.0 * v[k]);
            }
            k++;
            v[k] = q;
            z[k] = s;
            z[k + 1] = 1e20;
        }
        k = 0;
        for (int q = 0; q < n; q++) {
            while (z[k + 1] < q) {
                k++;
            }
            d[q] = (double) (q - v[k]) * (q - v[k]) + f[v[k]];
        }
    }

    static float max(final float[] v) {
        float m = 0;
        for (final float x : v) {
            if (x > m) {
                m = x;
            }
        }
        return m;
    }

    /** La misma cuenta para un campo suelto (la altura, antes de sacar la luz). */
    static float[] blur(final float[] v, final int w, final int h, final double r) {
        return new Mask(w, h, v).blur(r).a;
    }

    // ------------------------------------------------------------------
    //  Ruido
    // ------------------------------------------------------------------

    /** Un numero de 0 a 1 que siempre es el mismo para esa casilla: nada de {@code Random}. */
    static double hash(final int x, final int y, final int seed) {
        int n = x * 374761393 + y * 668265263 + seed * 974634777;
        n = (n ^ (n >>> 13)) * 1274126177;
        n ^= n >>> 16;
        return (n & 0x7FFFFFFF) / (double) 0x7FFFFFFF;
    }

    /** Ruido suave: 0 a 1. */
    static double noise(final double x, final double y, final int seed) {
        final int xi = (int) Math.floor(x);
        final int yi = (int) Math.floor(y);
        final double fx = x - xi;
        final double fy = y - yi;
        final double u = fx * fx * (3 - 2 * fx);
        final double v = fy * fy * (3 - 2 * fy);
        final double a = hash(xi, yi, seed);
        final double b = hash(xi + 1, yi, seed);
        final double c = hash(xi, yi + 1, seed);
        final double d = hash(xi + 1, yi + 1, seed);
        return a + (b - a) * u + (c - a) * v + (a - b - c + d) * u * v;
    }

    /** Varias capas de ruido, cada una mas fina: nubes, humo, piedra. 0 a 1. */
    static double fbm(final double x, final double y, final int seed, final int octaves) {
        double sum = 0;
        double amp = 0.5;
        double f = 1;
        double norm = 0;
        for (int i = 0; i < octaves; i++) {
            sum += amp * noise(x * f, y * f, seed + i * 17);
            norm += amp;
            amp *= 0.5;
            f *= 2.03;
        }
        return sum / norm;
    }

    Mask fillWith(final float v) {
        Arrays.fill(a, v);
        return this;
    }
}
