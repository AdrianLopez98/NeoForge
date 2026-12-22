package forge.neo.fx;

import java.util.ArrayList;
import java.util.List;

/**
 * <b>EL ESTANDAR DE DIBUJO DE NEOFORGE</b> (22-12-2026): un dibujo hecho de
 * piezas, cada una con su forma (un trazado SVG) y su material ({@link Mat}), y
 * la luz la pone siempre esta clase, desde arriba a la izquierda.
 *
 * <p>Hasta ahora las reliquias, las hordas y el mapa eran siluetas planas de una
 * tinta. Aqui se escribe lo mismo que antes, la silueta, y el volumen sale
 * solo: el canto de cada pieza se redondea o se afila midiendo a que distancia
 * esta su borde, y de ahi salen la cara iluminada, la sombra, el punto de luz, el
 * contorno oscuro que la separa de lo de detras y la sombra que echa en la de
 * debajo.
 *
 * <p>Como se dibuja algo nuevo:
 * <ol>
 *   <li>Una caja de 100 x 100 con el <b>centro en (0,0)</b> y la {@code y} hacia
 *       abajo. El dibujo ocupa de -46 a 46.</li>
 *   <li>Primero lo de detras. {@link #fill} rellena, {@link #line} traza,
 *       {@link #cut} graba una linea en lo que ya hay y {@link #hole} abre un
 *       hueco oscuro.</li>
 *   <li>De materiales, dos o tres por dibujo, y que manden dos. Un solo acento
 *       que brille (una gema, una llama).</li>
 *   <li>Se tiene que reconocer <b>por la silueta</b>: se mira a 28 px, que es lo
 *       que mide en la barra del jugador, antes que en grande.</li>
 * </ol>
 *
 * <p>Java puro y sin estado: se hornea <b>una vez</b> en una imagen y no vuelve a
 * costar nada. El escritorio lo hace en otro hilo ({@code ReliefImages}) y Android
 * lleva las imagenes ya hechas.
 */
public final class Relief {

    /** Lo que mide la caja del dibujo. */
    public static final double BOX = 100;

    /** Como sube el canto. */
    private enum Edge { ROUND, CHISEL, FLAT }

    /** Una pieza. Se retoca encadenando: {@code d.fill(...).chisel().bevel(8)}. */
    public static final class Part {
        final String path;
        final Mat mat;
        /** 0 = relleno; si no, el grosor del trazo. */
        double width;
        double taper = 1;
        Edge edge = Edge.ROUND;
        double bevel = 7;
        double height = 1;
        double shadow = 1;
        double outline = 1;
        double tone;
        double alpha = 1;
        double glow = -1;
        boolean engraved;
        boolean hole;
        Part clip;
        // La matriz: x' = a x + c y + e, y' = b x + d y + f.
        double a = 1;
        double b;
        double c;
        double d = 1;
        double e;
        double f;

        Part(final String path, final Mat mat) {
            this.path = path;
            this.mat = mat;
        }

        /** Hasta donde llega el canto, en unidades del dibujo. */
        public Part bevel(final double v) {
            bevel = v;
            return this;
        }

        /** Con filo: el canto sube recto hasta el centro (una hoja, una gema). */
        public Part chisel() {
            edge = Edge.CHISEL;
            return this;
        }

        /** Una chapa: canto corto y cara plana. */
        public Part flat() {
            edge = Edge.FLAT;
            return this;
        }

        /** Cuanto sobresale: 1 normal, mas = mas contraste. */
        public Part high(final double v) {
            height = v;
            return this;
        }

        /** Mas clara o mas oscura que su material (-0.5 a 0.5). */
        public Part tone(final double v) {
            tone = v;
            return this;
        }

        public Part fade(final double v) {
            alpha = v;
            return this;
        }

        /** Sin contorno (algo que va pegado a lo de debajo). */
        public Part bare() {
            outline = 0;
            shadow = 0;
            return this;
        }

        public Part outline(final double v) {
            outline = v;
            return this;
        }

        public Part shadow(final double v) {
            shadow = v;
            return this;
        }

        /** Cuanta luz da (si no se dice, la de su material). */
        public Part glow(final double v) {
            glow = v;
            return this;
        }

        /** Las puntas del trazo acaban en pico (0) o igual de gordas (1). */
        public Part taper(final double v) {
            taper = v;
            return this;
        }

        /** Solo donde este esa otra pieza. */
        public Part in(final Part other) {
            clip = other;
            return this;
        }

        public Part move(final double dx, final double dy) {
            e += dx;
            f += dy;
            return this;
        }

        /** Gira alrededor del centro del dibujo, en el sentido del reloj. */
        public Part turn(final double deg) {
            final double r = Math.toRadians(deg);
            return apply(Math.cos(r), Math.sin(r), -Math.sin(r), Math.cos(r));
        }

        public Part size(final double sx, final double sy) {
            return apply(sx, 0, 0, sy);
        }

        private Part apply(final double ma, final double mb, final double mc, final double md) {
            final double na = ma * a + mc * b;
            final double nb = mb * a + md * b;
            final double nc = ma * c + mc * d;
            final double nd = mb * c + md * d;
            final double ne = ma * e + mc * f;
            final double nf = mb * e + md * f;
            a = na;
            b = nb;
            c = nc;
            d = nd;
            e = ne;
            f = nf;
            return this;
        }

        Part copy() {
            final Part p = new Part(path, mat);
            p.width = width;
            p.taper = taper;
            p.edge = edge;
            p.bevel = bevel;
            p.height = height;
            p.shadow = shadow;
            p.outline = outline;
            p.tone = tone;
            p.alpha = alpha;
            p.glow = glow;
            p.engraved = engraved;
            p.hole = hole;
            p.clip = clip;
            p.a = a;
            p.b = b;
            p.c = c;
            p.d = d;
            p.e = e;
            p.f = f;
            return p;
        }

        PathFlat flat(final double step) {
            final PathFlat p = PathFlat.of(path, step);
            if (a != 1 || b != 0 || c != 0 || d != 1 || e != 0 || f != 0) {
                for (final double[] l : p.lines) {
                    for (int i = 0; i < l.length; i += 2) {
                        final double x = l[i];
                        final double y = l[i + 1];
                        l[i] = a * x + c * y + e;
                        l[i + 1] = b * x + d * y + f;
                    }
                }
            }
            return p;
        }
    }

    private final List<Part> parts = new ArrayList<>();

    /** Una pieza rellena. */
    public Part fill(final String path, final Mat mat) {
        final Part p = new Part(path, mat);
        parts.add(p);
        return p;
    }

    /** Un trazo de ese grosor, con las puntas redondas. */
    public Part line(final String path, final double width, final Mat mat) {
        final Part p = new Part(path, mat);
        p.width = width;
        p.bevel = width / 2;
        parts.add(p);
        return p;
    }

    /** Una linea grabada en lo que ya hay. */
    public Part cut(final String path, final double width) {
        final Part p = new Part(path, Mat.INK);
        p.width = width;
        p.engraved = true;
        parts.add(p);
        return p;
    }

    /** Un hueco: se ve oscuro por dentro, con el canto de arriba en sombra. */
    public Part hole(final String path) {
        final Part p = new Part(path, Mat.INK);
        p.hole = true;
        parts.add(p);
        return p;
    }

    /** La ultima pieza otra vez, en espejo (lo de la izquierda, a la derecha). */
    public Part mirror() {
        final Part last = parts.get(parts.size() - 1);
        final Part p = last.copy();
        p.apply(-1, 0, 0, 1);
        parts.add(p);
        return p;
    }

    /** El dibujo entero, en espejo. */
    public Relief flip() {
        for (final Part p : parts) {
            p.apply(-1, 0, 0, 1);
        }
        return this;
    }

    /** Mete las piezas de otro dibujo, colocadas. */
    public Relief add(final Relief other, final double scale, final double deg, final double dx, final double dy) {
        final java.util.Map<Part, Part> made = new java.util.HashMap<>();
        for (final Part o : other.parts) {
            final Part p = o.copy();
            p.size(scale, scale).turn(deg).move(dx, dy);
            if (p.width > 0) {
                p.width *= scale;
            }
            p.bevel *= scale;
            p.clip = o.clip == null ? null : made.get(o.clip);
            made.put(o, p);
            parts.add(p);
        }
        return this;
    }

    public int count() {
        return parts.size();
    }

    // ==================================================================
    //  La luz
    // ==================================================================

    private static final double LX = -0.46;
    private static final double LY = -0.70;
    private static final double LZ = 0.55;
    /** A medio camino entre la luz y el que mira: donde cae el punto de luz. */
    private static final double HX;
    private static final double HY;
    private static final double HZ;

    static {
        final double n = Math.sqrt(LX * LX + LY * LY + (LZ + 1) * (LZ + 1));
        HX = LX / n;
        HY = LY / n;
        HZ = (LZ + 1) / n;
    }

    /** Un dibujo ya pintado: ARGB fila a fila. */
    public static final class Baked {
        public final int width;
        public final int height;
        public final int[] argb;

        /** Tambien desde fuera: Android lee el dibujo ya hecho y solo lo lava. */
        public Baked(final int width, final int height, final int[] argb) {
            this.width = width;
            this.height = height;
            this.argb = argb;
        }

        /** Descolorido hacia ese tono: {@code k} 0 como esta, 1 de un solo color. Para lo ya gastado. */
        public Baked wash(final int tint, final double k) {
            final int[] out = new int[argb.length];
            for (int i = 0; i < argb.length; i++) {
                final int c = argb[i];
                final double l = ((c >> 16 & 255) * 0.30 + (c >> 8 & 255) * 0.59 + (c & 255) * 0.11) / 255;
                final double lit = 0.40 + l * 0.75;
                int o = c >>> 24;
                for (int s = 16; s >= 0; s -= 8) {
                    final double v = c >> s & 255;
                    o = o << 8 | (int) Math.min(255, v + ((tint >> s & 255) * lit - v) * k);
                }
                out[i] = o;
            }
            return new Baked(width, height, out);
        }
    }

    /**
     * El dibujo en un cuadrado de {@code px} pixeles.
     *
     * @param halo color del resplandor de detras (ARGB), 0 sin el
     */
    public Baked bake(final int px, final int halo) {
        return bake(px, halo, 0.92);
    }

    /** @param fit que parte del cuadrado ocupa la caja del dibujo (deja sitio al resplandor y la sombra). */
    public Baked bake(final int px, final int halo, final double fit) {
        final Plate plate = new Plate(px, px);
        paint(plate, px * fit / BOX, px / 2.0, px / 2.0);
        final double u = px / 100.0;
        // La sombra que echa el dibujo entero en el fondo, y el resplandor.
        final Mask all = plate.coverage();
        final Mask drop = shift(all.blur(5 * u), 1.6 * u, 3.4 * u);
        plate.under(fade(drop, 7 * u), 0x9A000000);
        if (halo != 0) {
            plate.under(fade(all.blur(16 * u), 9 * u), halo);
        }
        return new Baked(px, px, plate.toArgb());
    }

    /**
     * Hasta donde llega el dibujo desde su centro, en unidades (sin sombra ni
     * resplandor). La caja acaba en 50 y la imagen, en 54: mas alla se corta.
     */
    public double reach() {
        final int px = 160;
        final Plate plate = new Plate(px, px);
        paint(plate, 1, px / 2.0, px / 2.0);
        final Mask m = plate.coverage();
        double far = 0;
        for (int y = 0; y < px; y++) {
            for (int x = 0; x < px; x++) {
                if (m.a[y * px + x] > 0.12f) {
                    far = Math.max(far, Math.max(Math.abs(x + 0.5 - px / 2.0), Math.abs(y + 0.5 - px / 2.0)));
                }
            }
        }
        return far;
    }

    /** Se apaga antes de llegar al filo: si no, sobre un fondo liso se ve el cuadrado de la imagen. */
    private static Mask fade(final Mask m, final double width) {
        final Mask out = new Mask(m.w, m.h);
        for (int y = 0; y < m.h; y++) {
            final double ky = ease(Math.min(y, m.h - 1 - y) / width);
            for (int x = 0; x < m.w; x++) {
                out.a[y * m.w + x] = (float) (m.a[y * m.w + x] * ky * ease(Math.min(x, m.w - 1 - x) / width));
            }
        }
        return out;
    }

    private static double ease(final double v) {
        final double k = Math.min(1, v);
        return k * k * (3 - 2 * k);
    }

    private static Mask shift(final Mask m, final double dx, final double dy) {
        final Mask out = new Mask(m.w, m.h);
        final int ix = (int) Math.round(dx);
        final int iy = (int) Math.round(dy);
        for (int y = Math.max(0, iy); y < Math.min(m.h, m.h + iy); y++) {
            for (int x = Math.max(0, ix); x < Math.min(m.w, m.w + ix); x++) {
                out.a[y * m.w + x] = m.a[(y - iy) * m.w + x - ix];
            }
        }
        return out;
    }

    /** Pinta las piezas, escaladas por {@code sc} y con el centro en ({@code ox}, {@code oy}). */
    void paint(final Plate plate, final double sc, final double ox, final double oy) {
        final java.util.Map<Part, Mask> masks = new java.util.HashMap<>();
        final java.util.Set<Part> clips = new java.util.HashSet<>();
        for (final Part p : parts) {
            if (p.clip != null) {
                clips.add(p.clip);
            }
        }
        for (final Part p : parts) {
            final PathFlat flat = p.flat(0.18 / sc);
            final double[] bb = flat.bounds();
            if (bb == null) {
                continue;
            }
            // Solo el trozo de lamina que toca: una pieza pequenya no cuesta como una grande.
            final double pad = (p.width / 2 + 3.2) * sc + 3;
            final int x0 = Math.max(0, (int) Math.floor(bb[0] * sc + ox - pad));
            final int y0 = Math.max(0, (int) Math.floor(bb[1] * sc + oy - pad));
            final int x1 = Math.min(plate.w, (int) Math.ceil(bb[2] * sc + ox + pad));
            final int y1 = Math.min(plate.h, (int) Math.ceil(bb[3] * sc + oy + pad));
            if (x1 <= x0 || y1 <= y0) {
                continue;
            }
            final int w = x1 - x0;
            final int h = y1 - y0;
            Mask m = p.width > 0
                    ? Mask.stroke(flat, sc, ox - x0, oy - y0, w, h, p.width, p.taper)
                    : Mask.fill(flat, sc, ox - x0, oy - y0, w, h);
            if (p.clip != null && masks.get(p.clip) != null) {
                final Mask whole = masks.get(p.clip);
                for (int y = 0; y < h; y++) {
                    for (int x = 0; x < w; x++) {
                        m.a[y * w + x] *= whole.a[(y + y0) * plate.w + x + x0];
                    }
                }
            }
            if (clips.contains(p)) {
                final Mask whole = new Mask(plate.w, plate.h);
                for (int y = 0; y < h; y++) {
                    System.arraycopy(m.a, y * w, whole.a, (y + y0) * plate.w + x0, w);
                }
                masks.put(p, whole);
            }
            if (p.engraved) {
                engrave(plate, m, x0, y0, p, sc);
                continue;
            }
            if (p.hole) {
                carve(plate, m, x0, y0, p, sc);
                continue;
            }
            if (p.shadow > 0) {
                castShadow(plate, m, x0, y0, sc, p.shadow * p.alpha);
            }
            if (p.outline > 0) {
                contour(plate, flat, m, x0, y0, ox, oy, p, sc);
            }
            shade(plate, m, x0, y0, ox, oy, p, sc);
        }
        for (final Part p : parts) {
            final double g = p.glow >= 0 ? p.glow : p.mat.glow;
            if (g > 0 && !p.engraved && !p.hole) {
                bloom(plate, p, sc, ox, oy, g);
            }
        }
    }

    /** La luz de una pieza: el canto da la altura, la altura la cara que mira a la luz. */
    static void shade(final Plate plate, final Mask m, final int x0, final int y0, final double ox,
            final double oy, final Part p, final double sc) {
        final int w = m.w;
        final int h = m.h;
        final float[] dist = m.inside();
        final float deepest = Mask.max(dist);
        if (deepest <= 0) {
            return;
        }
        final Mat mat = p.mat;
        final double b = p.edge == Edge.CHISEL ? Math.max(deepest, 1) : Math.max(1, Math.min(p.bevel * sc, deepest));
        final double rise = (p.edge == Edge.CHISEL ? 0.62 : p.edge == Edge.FLAT ? 0.55 : 0.92) * p.height;
        final double flatEdge = Math.max(1, Math.min(b, 1.6 * sc));
        float[] hh = new float[dist.length];
        for (int i = 0; i < hh.length; i++) {
            final double d = dist[i];
            if (d <= 0) {
                continue;
            }
            switch (p.edge) {
                case CHISEL:
                    hh[i] = (float) (d * rise);
                    break;
                case FLAT: {
                    final double q = Math.min(1, d / flatEdge);
                    hh[i] = (float) (flatEdge * (1 - (1 - q) * (1 - q)) * rise);
                    break;
                }
                default: {
                    final double q = Math.min(1, d / b);
                    hh[i] = (float) (b * Math.sqrt(Math.max(0, q * (2 - q))) * rise);
                }
            }
        }
        // El canto suave: sin esto, el eje del dibujo sale como una arista.
        hh = Mask.blur(hh, w, h, p.edge == Edge.CHISEL ? 0.8 : Math.max(0.9, b * 0.28));
        final double g = p.glow >= 0 ? p.glow : mat.glow;
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                final int i = y * w + x;
                final float cov = m.a[i];
                if (cov <= 0) {
                    continue;
                }
                final double dx = (hh[y * w + Math.min(w - 1, x + 1)] - hh[y * w + Math.max(0, x - 1)]) / 2;
                final double dy = (hh[Math.min(h - 1, y + 1) * w + x] - hh[Math.max(0, y - 1) * w + x]) / 2;
                final double nn = 1 / Math.sqrt(dx * dx + dy * dy + 1);
                final double nx = -dx * nn;
                final double ny = -dy * nn;
                final double nz = nn;
                final double ux = (x + x0 + 0.5 - ox) / sc;
                final double uy = (y + y0 + 0.5 - oy) / sc;
                final double diff = nx * LX + ny * LY + nz * LZ;
                double tone;
                if (mat.gem) {
                    // La luz entra por arriba y sale por abajo.
                    if (mat.glow > 0) {
                        tone = 0.42 - (diff - LZ) * 0.55 + 0.30 * Math.max(0, nx * 0.5 + ny * 0.8);
                        tone += diff > 0.80 ? (diff - 0.80) * 2.6 : 0;
                    } else {
                        // Mojado: la cara de arriba clara y, abajo, la luz que lo atraviesa.
                        tone = 0.44 + (diff - LZ) * 0.42 + 0.46 * Math.max(0, nx * 0.5 + ny * 0.8 - 0.22);
                    }
                } else if (mat.glow > 0) {
                    // Da luz: lo claro es el centro, no la cara de arriba.
                    tone = 0.18 + 0.82 * Math.pow(Math.min(1, dist[i] / Math.max(1, deepest)), 0.65);
                } else {
                    tone = 0.5 + (diff - LZ) * 0.92;
                    // Lo que rebota del suelo, por abajo a la derecha.
                    tone += 0.16 * Math.max(0, nx * 0.52 + ny * 0.60 - 0.15);
                    // Arriba, mas claro que abajo: la luz esta arriba.
                    tone -= 0.0016 * uy;
                }
                tone += p.tone + mat.grainAt(ux, uy);
                final int c = mat.at(tone);
                float r = Plate.red(c);
                float gg = Plate.green(c);
                float bb = Plate.blue(c);
                if (mat.shine > 0) {
                    final double nh = nx * HX + ny * HY + nz * HZ;
                    final double s = nh <= 0 ? 0 : Math.pow(nh, mat.hard) * mat.shine;
                    // Una cara plana no puede brillar entera: solo cuenta lo que se inclina.
                    final double k = Math.min(1, s * Math.min(1, Math.hypot(dx, dy) * 2.4));
                    final int top = mat.ramp[4];
                    r += (Plate.red(top) - r) * k;
                    gg += (Plate.green(top) - gg) * k;
                    bb += (Plate.blue(top) - bb) * k;
                }
                plate.over((y + y0) * plate.w + x + x0, r, gg, bb, (float) (cov * p.alpha));
            }
        }
        if (g > 0 && mat.gem) {
            // El destello de una gema: un punto blanco arriba a la izquierda.
            sparkle(plate, m, dist, deepest, x0, y0);
        }
    }

    private static void sparkle(final Plate plate, final Mask m, final float[] dist, final float deepest,
            final int x0, final int y0) {
        double cx = 0;
        double cy = 0;
        double sum = 0;
        for (int y = 0; y < m.h; y++) {
            for (int x = 0; x < m.w; x++) {
                final float v = m.a[y * m.w + x];
                cx += x * v;
                cy += y * v;
                sum += v;
            }
        }
        if (sum <= 0) {
            return;
        }
        cx = cx / sum - deepest * 0.38;
        cy = cy / sum - deepest * 0.45;
        final double r = Math.max(0.9, deepest * 0.26);
        for (int y = Math.max(0, (int) (cy - 3 * r)); y < Math.min(m.h, cy + 3 * r); y++) {
            for (int x = Math.max(0, (int) (cx - 3 * r)); x < Math.min(m.w, cx + 3 * r); x++) {
                final double d = Math.hypot(x + 0.5 - cx, y + 0.5 - cy) / r;
                final double k = Math.exp(-d * d * 1.3) * 0.95 * m.a[y * m.w + x];
                plate.over((y + y0) * plate.w + x + x0, 1, 1, 1, (float) k);
            }
        }
    }

    /** La sombra que echa en lo de debajo (y solo ahi: por fuera la pone el dibujo entero). */
    private static void castShadow(final Plate plate, final Mask m, final int x0, final int y0, final double sc,
            final double k) {
        final Mask s = shift(m.blur(2.6 * sc), 0.9 * sc, 1.7 * sc);
        for (int y = 0; y < m.h; y++) {
            for (int x = 0; x < m.w; x++) {
                final float v = (float) (s.a[y * m.w + x] * 0.62 * k);
                if (v > 0) {
                    final int i = (y + y0) * plate.w + x + x0;
                    plate.r[i] *= 1 - v;
                    plate.g[i] *= 1 - v;
                    plate.b[i] *= 1 - v;
                }
            }
        }
    }

    /** El contorno oscuro de su material: lo que la separa de lo de detras y se lee a 28 px. */
    private static void contour(final Plate plate, final PathFlat flat, final Mask m, final int x0, final int y0,
            final double ox, final double oy, final Part p, final double sc) {
        final double ow = Math.max(0.9, 1.15 * sc) * p.outline;
        final Mask o = Mask.stroke(flat, sc, ox - x0, oy - y0, m.w, m.h, p.width + 2 * ow / sc, p.width > 0 ? p.taper : 1);
        final int c = Plate.mix(p.mat.ramp[0], 0xFF000000, p.mat.glow > 0 ? 0 : 0.45);
        final float k = (float) ((p.mat.glow > 0 && !p.mat.gem ? 0.35 : 0.94) * p.alpha);
        for (int y = 0; y < m.h; y++) {
            for (int x = 0; x < m.w; x++) {
                final int i = y * m.w + x;
                final float v = Math.max(0, o.a[i] - (p.clip != null ? 1 - m.a[i] : 0));
                if (v > 0) {
                    plate.over((y + y0) * plate.w + x + x0, Plate.red(c), Plate.green(c), Plate.blue(c), v * k);
                }
            }
        }
    }

    /** Un surco: oscuro, con luz en el canto de abajo. Solo sobre lo que ya hay. */
    private static void engrave(final Plate plate, final Mask m, final int x0, final int y0, final Part p,
            final double sc) {
        final int off = Math.max(1, (int) Math.round(0.55 * sc));
        for (int y = 0; y < m.h; y++) {
            for (int x = 0; x < m.w; x++) {
                final int i = (y + y0) * plate.w + x + x0;
                if (plate.a[i] <= 0) {
                    continue;
                }
                final float v = m.a[y * m.w + x];
                final float up = y >= off && x >= off ? m.a[(y - off) * m.w + x - off] : 0;
                final float dark = (float) (v * 0.62 * p.alpha);
                plate.r[i] *= 1 - dark;
                plate.g[i] *= 1 - dark;
                plate.b[i] *= 1 - dark;
                final float lit = (float) (Math.max(0, up - v) * 0.34 * p.alpha) * plate.a[i];
                plate.r[i] += (plate.a[i] - plate.r[i]) * lit;
                plate.g[i] += (plate.a[i] - plate.g[i]) * lit;
                plate.b[i] += (plate.a[i] - plate.b[i]) * lit;
            }
        }
    }

    /** Un hueco: negro azulado, mas hondo hacia arriba a la izquierda (el canto le hace sombra). */
    private static void carve(final Plate plate, final Mask m, final int x0, final int y0, final Part p,
            final double sc) {
        final Mask in = shift(m.blur(2.2 * sc), 1.3 * sc, 1.9 * sc);
        for (int y = 0; y < m.h; y++) {
            for (int x = 0; x < m.w; x++) {
                final int j = y * m.w + x;
                final float v = m.a[j];
                if (v <= 0) {
                    continue;
                }
                final int i = (y + y0) * plate.w + x + x0;
                final double k = 0.35 + 0.65 * in.a[j];
                final int c = Plate.mix(0xFF020307, 0xFF1A202C, k);
                plate.over(i, Plate.red(c), Plate.green(c), Plate.blue(c), (float) (v * p.alpha));
            }
        }
    }

    /** Lo que da luz aclara lo de alrededor. */
    private static void bloom(final Plate plate, final Part p, final double sc, final double ox, final double oy,
            final double g) {
        final PathFlat flat = p.flat(0.4 / sc);
        final double[] bb = flat.bounds();
        if (bb == null) {
            return;
        }
        final double reach = (p.mat.gem ? 5 : 11) * sc;
        final int x0 = Math.max(0, (int) Math.floor(bb[0] * sc + ox - reach * 1.6));
        final int y0 = Math.max(0, (int) Math.floor(bb[1] * sc + oy - reach * 1.6));
        final int x1 = Math.min(plate.w, (int) Math.ceil(bb[2] * sc + ox + reach * 1.6));
        final int y1 = Math.min(plate.h, (int) Math.ceil(bb[3] * sc + oy + reach * 1.6));
        if (x1 <= x0 || y1 <= y0) {
            return;
        }
        final Mask m = p.width > 0
                ? Mask.stroke(flat, sc, ox - x0, oy - y0, x1 - x0, y1 - y0, p.width, p.taper)
                : Mask.fill(flat, sc, ox - x0, oy - y0, x1 - x0, y1 - y0);
        final Mask far = m.blur(reach);
        final int c = p.mat.ramp[2];
        for (int y = 0; y < m.h; y++) {
            for (int x = 0; x < m.w; x++) {
                final float v = far.a[y * m.w + x];
                if (v > 0.004f) {
                    plate.light((y + y0) * plate.w + x + x0, Plate.red(c), Plate.green(c), Plate.blue(c),
                            (float) (v * g * 0.55 * p.alpha));
                }
            }
        }
    }
}
