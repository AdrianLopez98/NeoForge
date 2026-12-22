package forge.neo.fx;

import java.util.Locale;

/** Las formas de siempre, escritas como trazados SVG para {@link Relief}. */
public final class Shapes {

    private Shapes() {
    }

    private static String n(final double v) {
        return String.format(Locale.ROOT, "%.3f", v);
    }

    public static String circle(final double cx, final double cy, final double r) {
        return oval(cx, cy, r, r);
    }

    public static String oval(final double cx, final double cy, final double rx, final double ry) {
        return "M" + n(cx - rx) + "," + n(cy) + " A" + n(rx) + "," + n(ry) + " 0 1 1 " + n(cx + rx) + "," + n(cy)
                + " A" + n(rx) + "," + n(ry) + " 0 1 1 " + n(cx - rx) + "," + n(cy) + " Z";
    }

    /** Un aro: el circulo de dentro va al reves, asi que es un hueco. */
    public static String ring(final double cx, final double cy, final double r, final double in) {
        return ovalRing(cx, cy, r, r, in, in);
    }

    public static String ovalRing(final double cx, final double cy, final double rx, final double ry, final double ix,
            final double iy) {
        return oval(cx, cy, rx, ry) + " M" + n(cx - ix) + "," + n(cy) + " A" + n(ix) + "," + n(iy) + " 0 1 0 "
                + n(cx + ix) + "," + n(cy) + " A" + n(ix) + "," + n(iy) + " 0 1 0 " + n(cx - ix) + "," + n(cy) + " Z";
    }

    public static String rect(final double x0, final double y0, final double x1, final double y1) {
        return poly(x0, y0, x1, y0, x1, y1, x0, y1);
    }

    public static String round(final double x0, final double y0, final double x1, final double y1, final double r) {
        final String a = " A" + n(r) + "," + n(r) + " 0 0 1 ";
        return "M" + n(x0 + r) + "," + n(y0) + " L" + n(x1 - r) + "," + n(y0) + a + n(x1) + "," + n(y0 + r)
                + " L" + n(x1) + "," + n(y1 - r) + a + n(x1 - r) + "," + n(y1)
                + " L" + n(x0 + r) + "," + n(y1) + a + n(x0) + "," + n(y1 - r)
                + " L" + n(x0) + "," + n(y0 + r) + a + n(x0 + r) + "," + n(y0) + " Z";
    }

    public static String poly(final double... p) {
        final StringBuilder b = new StringBuilder();
        for (int i = 0; i < p.length; i += 2) {
            b.append(i == 0 ? "M" : " L").append(n(p[i])).append(',').append(n(p[i + 1]));
        }
        return b.append(" Z").toString();
    }

    public static String line(final double... p) {
        final String s = poly(p);
        return s.substring(0, s.length() - 2);
    }

    /** Una estrella de {@code k} puntas. {@code rot} 0 = una punta hacia arriba. */
    public static String star(final double cx, final double cy, final int k, final double out, final double in,
            final double rot) {
        final double[] p = new double[k * 4];
        for (int i = 0; i < k * 2; i++) {
            final double a = Math.toRadians(rot) + Math.PI * i / k;
            final double r = i % 2 == 0 ? out : in;
            p[i * 2] = cx + Math.sin(a) * r;
            p[i * 2 + 1] = cy - Math.cos(a) * r;
        }
        return poly(p);
    }

    /** Un engranaje de {@code k} dientes, con su agujero ({@code hole} 0 = macizo). */
    public static String gear(final double cx, final double cy, final int k, final double out, final double in,
            final double hole, final double rot) {
        final double[] p = new double[k * 8];
        final double step = Math.PI * 2 / k;
        final double[] at = {-0.30, -0.19, 0.19, 0.30};
        final double[] rr = {in, out, out, in};
        for (int i = 0; i < k; i++) {
            for (int j = 0; j < 4; j++) {
                final double a = Math.toRadians(rot) + step * (i + at[j]);
                p[(i * 4 + j) * 2] = cx + Math.sin(a) * rr[j];
                p[(i * 4 + j) * 2 + 1] = cy - Math.cos(a) * rr[j];
            }
        }
        final String g = poly(p);
        if (hole <= 0) {
            return g;
        }
        return g + " M" + n(cx - hole) + "," + n(cy) + " A" + n(hole) + "," + n(hole) + " 0 1 0 " + n(cx + hole) + ","
                + n(cy) + " A" + n(hole) + "," + n(hole) + " 0 1 0 " + n(cx - hole) + "," + n(cy) + " Z";
    }

    /** Un arco de circulo, de un angulo a otro (0 = arriba, en el sentido del reloj). Para trazar. */
    public static String arc(final double cx, final double cy, final double r, final double from, final double to) {
        final int k = Math.max(2, (int) Math.ceil(Math.abs(to - from) / 6));
        final double[] p = new double[(k + 1) * 2];
        for (int i = 0; i <= k; i++) {
            final double a = Math.toRadians(from + (to - from) * i / k);
            p[i * 2] = cx + Math.sin(a) * r;
            p[i * 2 + 1] = cy - Math.cos(a) * r;
        }
        return line(p);
    }

    /** Una hoja (o una llama pequenya, o un petalo): de la base a la punta, con su panza. */
    public static String leaf(final double x, final double y, final double len, final double wide, final double deg) {
        final double a = Math.toRadians(deg);
        final double ux = Math.sin(a);
        final double uy = -Math.cos(a);
        final double tx = x + ux * len;
        final double ty = y + uy * len;
        final double px = -uy * wide;
        final double py = ux * wide;
        return "M" + n(x) + "," + n(y)
                + " C" + n(x + ux * len * 0.25 + px) + "," + n(y + uy * len * 0.25 + py)
                + " " + n(x + ux * len * 0.72 + px * 0.9) + "," + n(y + uy * len * 0.72 + py * 0.9)
                + " " + n(tx) + "," + n(ty)
                + " C" + n(x + ux * len * 0.72 - px * 0.9) + "," + n(y + uy * len * 0.72 - py * 0.9)
                + " " + n(x + ux * len * 0.25 - px) + "," + n(y + uy * len * 0.25 - py)
                + " " + n(x) + "," + n(y) + " Z";
    }

    /** Un poligono regular. */
    public static String ngon(final double cx, final double cy, final int k, final double r, final double rot) {
        final double[] p = new double[k * 2];
        for (int i = 0; i < k; i++) {
            final double a = Math.toRadians(rot) + Math.PI * 2 * i / k;
            p[i * 2] = cx + Math.sin(a) * r;
            p[i * 2 + 1] = cy - Math.cos(a) * r;
        }
        return poly(p);
    }
}
