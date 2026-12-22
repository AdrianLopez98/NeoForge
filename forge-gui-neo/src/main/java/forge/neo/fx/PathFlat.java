package forge.neo.fx;

import java.util.ArrayList;
import java.util.List;

/**
 * <b>Un trazado SVG convertido en lineas rectas</b>, sin JavaFX, sin AWT y sin
 * Compose: es lo que deja que el MISMO dibujo se pinte igual en el PC y en
 * Android ({@link Mask}, {@link SpriteBaker}, {@link Relief}).
 *
 * <p>Entiende lo que se usa para dibujar a mano: {@code M L H V C S Q T A Z}, en
 * mayusculas (absoluto) y minusculas (relativo), y repetir coordenadas sin
 * repetir la letra. Lo que no entiende lanza {@link IllegalArgumentException}: un
 * dibujo mal escrito tiene que fallar en el comprobador ({@code fxcheck}), no
 * salir a medias en la partida.
 */
public final class PathFlat {

    /** Cada tramo seguido: x0, y0, x1, y1... */
    final List<double[]> lines = new ArrayList<>();
    /** Si ese tramo se cerro con {@code Z}. */
    final List<Boolean> closed = new ArrayList<>();

    private double[] cur = new double[64];
    private int n;

    private PathFlat() {
    }

    /** {@code step}: lo mas que se separa la recta de la curva, en unidades del dibujo. */
    static PathFlat of(final String d, final double step) {
        final PathFlat p = new PathFlat();
        p.parse(d, Math.max(1e-4, step));
        p.end(false);
        return p;
    }

    /** minX, minY, maxX, maxY; null si no hay nada. */
    double[] bounds() {
        double x0 = Double.MAX_VALUE;
        double y0 = Double.MAX_VALUE;
        double x1 = -Double.MAX_VALUE;
        double y1 = -Double.MAX_VALUE;
        for (final double[] l : lines) {
            for (int i = 0; i < l.length; i += 2) {
                x0 = Math.min(x0, l[i]);
                x1 = Math.max(x1, l[i]);
                y0 = Math.min(y0, l[i + 1]);
                y1 = Math.max(y1, l[i + 1]);
            }
        }
        return lines.isEmpty() ? null : new double[] {x0, y0, x1, y1};
    }

    private void add(final double x, final double y) {
        if (n + 2 > cur.length) {
            cur = java.util.Arrays.copyOf(cur, cur.length * 2);
        }
        cur[n++] = x;
        cur[n++] = y;
    }

    private void end(final boolean close) {
        if (n >= 4) {
            lines.add(java.util.Arrays.copyOf(cur, n));
            closed.add(close);
        }
        n = 0;
    }

    // ------------------------------------------------------------------

    private String s;
    private int i;

    private void parse(final String d, final double step) {
        s = d;
        i = 0;
        double x = 0;
        double y = 0;
        double sx = 0;
        double sy = 0;
        // El ultimo punto de control, para S y T.
        double kx = 0;
        double ky = 0;
        char cmd = 0;
        char last = 0;
        while (true) {
            skip();
            if (i >= s.length()) {
                return;
            }
            final char c = s.charAt(i);
            if (Character.isLetter(c)) {
                cmd = c;
                i++;
            } else if (cmd == 'M') {
                cmd = 'L';
            } else if (cmd == 'm') {
                cmd = 'l';
            } else if (cmd == 'Z' || cmd == 'z' || cmd == 0) {
                throw new IllegalArgumentException("Trazado mal escrito en " + i + ": " + d);
            }
            final boolean rel = Character.isLowerCase(cmd);
            final double ox = rel ? x : 0;
            final double oy = rel ? y : 0;
            final char up = Character.toUpperCase(cmd);
            switch (up) {
                case 'M':
                    end(false);
                    x = ox + num();
                    y = oy + num();
                    sx = x;
                    sy = y;
                    add(x, y);
                    break;
                case 'L':
                    start(x, y);
                    x = ox + num();
                    y = oy + num();
                    add(x, y);
                    break;
                case 'H':
                    start(x, y);
                    x = ox + num();
                    add(x, y);
                    break;
                case 'V':
                    start(x, y);
                    y = oy + num();
                    add(x, y);
                    break;
                case 'C':
                case 'S': {
                    start(x, y);
                    final double x1;
                    final double y1;
                    if (up == 'C') {
                        x1 = ox + num();
                        y1 = oy + num();
                    } else {
                        final boolean smooth = last == 'C' || last == 'S';
                        x1 = smooth ? 2 * x - kx : x;
                        y1 = smooth ? 2 * y - ky : y;
                    }
                    final double x2 = ox + num();
                    final double y2 = oy + num();
                    final double x3 = ox + num();
                    final double y3 = oy + num();
                    cubic(x, y, x1, y1, x2, y2, x3, y3, step);
                    kx = x2;
                    ky = y2;
                    x = x3;
                    y = y3;
                    break;
                }
                case 'Q':
                case 'T': {
                    start(x, y);
                    final double qx;
                    final double qy;
                    if (up == 'Q') {
                        qx = ox + num();
                        qy = oy + num();
                    } else {
                        final boolean smooth = last == 'Q' || last == 'T';
                        qx = smooth ? 2 * x - kx : x;
                        qy = smooth ? 2 * y - ky : y;
                    }
                    final double x3 = ox + num();
                    final double y3 = oy + num();
                    cubic(x, y, x + (qx - x) * 2 / 3, y + (qy - y) * 2 / 3,
                            x3 + (qx - x3) * 2 / 3, y3 + (qy - y3) * 2 / 3, x3, y3, step);
                    kx = qx;
                    ky = qy;
                    x = x3;
                    y = y3;
                    break;
                }
                case 'A': {
                    start(x, y);
                    final double rx = num();
                    final double ry = num();
                    final double rot = num();
                    final boolean large = num() != 0;
                    final boolean sweep = num() != 0;
                    final double x3 = ox + num();
                    final double y3 = oy + num();
                    arc(x, y, rx, ry, rot, large, sweep, x3, y3, step);
                    x = x3;
                    y = y3;
                    break;
                }
                case 'Z':
                    if (n > 0) {
                        add(sx, sy);
                    }
                    end(true);
                    x = sx;
                    y = sy;
                    break;
                default:
                    throw new IllegalArgumentException("Orden '" + cmd + "' desconocida en " + d);
            }
            last = up;
        }
    }

    /** Tras un {@code Z}, seguir dibujando empieza en el punto de partida. */
    private void start(final double x, final double y) {
        if (n == 0) {
            add(x, y);
        }
    }

    private void skip() {
        while (i < s.length()) {
            final char c = s.charAt(i);
            if (c != ' ' && c != ',' && c != '\n' && c != '\t' && c != '\r') {
                return;
            }
            i++;
        }
    }

    private double num() {
        skip();
        final int from = i;
        if (i < s.length() && (s.charAt(i) == '-' || s.charAt(i) == '+')) {
            i++;
        }
        boolean dot = false;
        while (i < s.length()) {
            final char c = s.charAt(i);
            if (c >= '0' && c <= '9') {
                i++;
            } else if (c == '.' && !dot) {
                dot = true;
                i++;
            } else if ((c == 'e' || c == 'E') && i > from) {
                i++;
                if (i < s.length() && (s.charAt(i) == '-' || s.charAt(i) == '+')) {
                    i++;
                }
            } else {
                break;
            }
        }
        if (i == from) {
            throw new IllegalArgumentException("Falta un numero en " + from + ": " + s);
        }
        return Double.parseDouble(s.substring(from, i));
    }

    private void cubic(final double x0, final double y0, final double x1, final double y1, final double x2,
            final double y2, final double x3, final double y3, final double step) {
        // Cuantos trozos: por lo que se dobla la curva (la segunda diferencia).
        final double dd = Math.max(Math.hypot(x0 - 2 * x1 + x2, y0 - 2 * y1 + y2),
                Math.hypot(x1 - 2 * x2 + x3, y1 - 2 * y2 + y3));
        final int k = Math.max(1, Math.min(200, (int) Math.ceil(Math.sqrt(0.75 * dd / step))));
        for (int j = 1; j <= k; j++) {
            final double t = (double) j / k;
            final double u = 1 - t;
            final double a = u * u * u;
            final double b = 3 * u * u * t;
            final double c = 3 * u * t * t;
            final double e = t * t * t;
            add(a * x0 + b * x1 + c * x2 + e * x3, a * y0 + b * y1 + c * y2 + e * y3);
        }
    }

    /** El arco de SVG, pasado a centro y angulos (apendice F.6 de la norma). */
    private void arc(final double x0, final double y0, final double rx0, final double ry0, final double rotDeg,
            final boolean large, final boolean sweep, final double x1, final double y1, final double step) {
        double rx = Math.abs(rx0);
        double ry = Math.abs(ry0);
        if (rx < 1e-9 || ry < 1e-9 || Math.hypot(x1 - x0, y1 - y0) < 1e-9) {
            add(x1, y1);
            return;
        }
        final double phi = Math.toRadians(rotDeg);
        final double cos = Math.cos(phi);
        final double sin = Math.sin(phi);
        final double dx = (x0 - x1) / 2;
        final double dy = (y0 - y1) / 2;
        final double px = cos * dx + sin * dy;
        final double py = -sin * dx + cos * dy;
        final double over = px * px / (rx * rx) + py * py / (ry * ry);
        if (over > 1) {
            rx *= Math.sqrt(over);
            ry *= Math.sqrt(over);
        }
        final double num = rx * rx * ry * ry - rx * rx * py * py - ry * ry * px * px;
        final double den = rx * rx * py * py + ry * ry * px * px;
        final double k = (large == sweep ? -1 : 1) * Math.sqrt(Math.max(0, num / den));
        final double cxp = k * rx * py / ry;
        final double cyp = -k * ry * px / rx;
        final double cx = cos * cxp - sin * cyp + (x0 + x1) / 2;
        final double cy = sin * cxp + cos * cyp + (y0 + y1) / 2;
        final double a0 = Math.atan2((py - cyp) / ry, (px - cxp) / rx);
        double da = Math.atan2((-py - cyp) / ry, (-px - cxp) / rx) - a0;
        if (sweep && da < 0) {
            da += Math.PI * 2;
        } else if (!sweep && da > 0) {
            da -= Math.PI * 2;
        }
        final double r = Math.max(rx, ry);
        final double each = 2 * Math.acos(Math.max(0.5, 1 - step / r));
        final int m = Math.max(2, Math.min(400, (int) Math.ceil(Math.abs(da) / each)));
        for (int j = 1; j <= m; j++) {
            final double a = a0 + da * j / m;
            final double ex = rx * Math.cos(a);
            final double ey = ry * Math.sin(a);
            add(cx + cos * ex - sin * ey, cy + sin * ex + cos * ey);
        }
    }
}
