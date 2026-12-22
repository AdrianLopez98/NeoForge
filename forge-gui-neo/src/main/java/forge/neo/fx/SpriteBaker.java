package forge.neo.fx;

import forge.neo.match.SignatureSprite;

/**
 * <b>Pinta las piezas de los efectos</b> ({@link SignatureSprite}): chispas,
 * tajos, llamas, plumas, monedas. Cada una <b>una vez</b>, en una imagen que
 * luego solo se mueve, gira y escala; por eso aqui se puede gastar en ruido,
 * estrias y luz sin que un movil modesto lo note.
 *
 * <p>Hasta el 22-12-2026 cada pieza era su trazado relleno con un degradado:
 * una chispa era un rombo, un rayo una raya de papel y las monedas parecian
 * huevos. Ahora cada familia tiene su manera de pintarse:
 *
 * <ul>
 *   <li><b>Luz</b> (chispas, tajos, rayos, destellos, haces): el centro blanco,
 *       el color alrededor y la cola apagandose por detras.</li>
 *   <li><b>Fuego y humo</b>: ruido por capas, con lenguas y volutas.</li>
 *   <li><b>Objetos</b> (monedas, hojas, calaveras): {@link SpriteArt}, con el
 *       mismo volumen que las reliquias ({@link Relief}).</li>
 *   <li><b>Tinta, papel, kanji y los gusanos de Dune</b>: tal cual estaban, que
 *       son planos a proposito o ya llevaban su volumen a mano.</li>
 * </ul>
 *
 * <p>Java puro. El escritorio lo llama desde otro hilo ({@code SpriteImages}) y
 * Android lleva las imagenes ya hechas ({@code run.cmd fxexport}).
 */
public final class SpriteBaker {

    private SpriteBaker() {
    }

    /** Una pieza pintada. {@code baseX, baseY}: donde cae en la imagen el (0,0) del dibujo, su base. */
    public static final class Baked {
        public final int width;
        public final int height;
        public final int[] argb;
        public final double baseX;
        public final double baseY;
        public final double pxPerUnit;

        Baked(final int width, final int height, final int[] argb, final double baseX, final double baseY,
                final double pxPerUnit) {
            this.width = width;
            this.height = height;
            this.argb = argb;
            this.baseX = baseX;
            this.baseY = baseY;
            this.pxPerUnit = pxPerUnit;
        }
    }

    /** El color de un punto del dibujo. Deja r, g, b (0 a 1) y cuanto tapa. */
    private interface Field {
        void at(double x, double y, float[] out);
    }

    /**
     * Si ese dibujo es solo luz de un color, el que se pida
     * ({@link SignatureSprite#in}). Los demas llevan los suyos.
     */
    public static boolean isLight(final SignatureSprite s) {
        return s.is(SignatureSprite.RAYS) || s.is(SignatureSprite.AURA) || s.is(SignatureSprite.SHOCK) || s.is(SignatureSprite.FRAME)
                || s.is(SignatureSprite.VORTEX) || s.is(SignatureSprite.HIT) || s.is(SignatureSprite.BEAD);
    }

    /**
     * Le da su color a una luz pintada en negro ({@code s.in(0)}): lo que alli es
     * negro sale del color, y lo blanco (el corazon) se queda blanco. Sale lo mismo
     * que pintarla de ese color, y asi Android lleva una de cada y no una por color.
     */
    public static void colour(final int[] argb, final int width, final double baseX, final double baseY, final double pxPerUnit,
            final SignatureSprite s) {
        if (s.colors.length == 1 || !s.is(SignatureSprite.RAYS)) {
            colour(argb, s.colors[0]);
            return;
        }
        // El abanico de varios colores: cada haz, del suyo.
        final double cy = baseY - 50 * pxPerUnit;
        for (int i = 0; i < argb.length; i++) {
            final int p = argb[i];
            if (p >>> 24 != 0) {
                final double a = Math.atan2(i / width + 0.5 - cy, i % width + 0.5 - baseX) / (2 * Math.PI) + 0.5;
                argb[i] = tinted(p, beamColor(s.colors, a));
            }
        }
    }

    private static void colour(final int[] argb, final int rgb) {
        for (int i = 0; i < argb.length; i++) {
            final int p = argb[i];
            if (p >>> 24 != 0) {
                argb[i] = tinted(p, rgb);
            }
        }
    }

    private static int tinted(final int p, final int rgb) {
        final int r = rgb >> 16 & 0xFF;
        final int g = rgb >> 8 & 0xFF;
        final int b = rgb & 0xFF;
        final int k = p & 0xFF;
        return p & 0xFF000000 | r + (255 - r) * k / 255 << 16 | g + (255 - g) * k / 255 << 8 | b + (255 - b) * k / 255;
    }

    /** Lo que es todo degradado no gana nada pintado a mas de esto. */
    private static final double SOFT = 2.6;
    /** Ni un fogonazo, que dura dos decimas. */
    private static final double FLASH = 3.4;

    /**
     * A cuantos pixeles por unidad se pinta de verdad si se pide a esos. Quien las
     * guarda tiene que mirarlo: pedida a 3,4 y a 5,2, una luz suave es la misma
     * imagen, y se guardaba dos veces.
     */
    public static double scaleOf(final SignatureSprite s, final double pxPerUnit) {
        final double sc = Math.max(0.3, pxPerUnit);
        final String n = s.base();
        switch (n) {
            case "glory":
            case "glowBlue":
            case "rays":
            case "shock":
            case "aura":
            case "sandPuff":
            case "dust":
            case "beam":
            case "spice":
                return Math.min(sc, SOFT);
            case "frame":
            case "hit":
                return Math.min(sc, FLASH);
            default:
                return n.startsWith("smoke") || n.startsWith("mote") || n.startsWith("slashGlow") || n.startsWith("lightningGlow")
                        ? Math.min(sc, SOFT) : sc;
        }
    }

    /** @param pxPerUnit cuantos pixeles por unidad: el dibujo mide 100 de la base a la punta. */
    public static Baked bake(final SignatureSprite s, final double pxPerUnit) {
        final String n = s.base();
        final double sc = scaleOf(s, pxPerUnit);
        if (n.startsWith("spark") || n.startsWith("ember")) {
            return field(sc, -31, -122, 31, 5, spark(tint(s, 0)));
        }
        if (n.startsWith("slashGlow")) {
            return field(sc, -34, -108, 32, 8, slashGlow(tint(s, 1)));
        }
        if (n.startsWith("slash")) {
            return field(sc, -17, -103, 14, 3, slash(tint(s, 0)));
        }
        if (n.startsWith("lightning")) {
            return n.contains("Glow") ? bolt(sc, tint(s, 1), true) : bolt(sc, tint(s, 0), false);
        }
        if (n.startsWith("flame") || "soul".equals(n)) {
            return field(sc, -44, -112, 44, 8, flame(s, "soul".equals(n)));
        }
        if (n.startsWith("star")) {
            return grown(sc, 1.55, glint(tint(s, 1)));
        }
        if (n.startsWith("mote") || "spice".equals(n)) {
            return grown(sc, 1.45, mote(tint(s, 1)));
        }
        switch (n) {
            case "glory":
                return field(sc, -56, -106, 56, 6, glory(0xFFFFD98A, 0.95));
            case "glowBlue":
                return field(sc, -56, -106, 56, 6, glory(0xFF6CC6FF, 0.75));
            case "rays":
                return field(sc, -100, -150, 100, 50, rays(s.colors));
            case "shock":
                return field(sc, -56, -106, 56, 6, shock(tint(s, 0)));
            case "aura":
                return field(sc, -56, -106, 56, 6, aura(tint(s, 0)));
            case "frame":
                return field(sc, -48, -112, 48, 12, frame(tint(s, 0)));
            case "vortex":
                return field(sc, -56, -106, 56, 6, vortex(tint(s, 0)));
            case "hit":
                return field(sc, -56, -106, 56, 6, hit(tint(s, 0)));
            case "sun":
                return field(sc, -60, -110, 60, 10, sun(s));
            case "fireball":
                return field(sc, -60, -110, 60, 10, fireball(s));
            case "smoke":
                return field(sc, -56, -106, 56, 6, smoke(0xFF2A1238, 0xFFA06CC8, 0.92));
            case "smokeBlack":
                return field(sc, -56, -106, 56, 6, smoke(0xFF12070A, 0xFF8A3A34, 0.92));
            case "smokeGreen":
                return field(sc, -56, -106, 56, 6, smoke(0xFF14300E, 0xFF9CDC62, 0.88));
            case "sandPuff":
                return field(sc, -56, -106, 56, 6, smoke(0xFF6A431E, 0xFFE8BC82, 0.92));
            case "dust":
                return field(sc, -56, -106, 56, 6, smoke(0xFF3A3630, 0xFFC8BEAE, 0.85));
            case "beam":
                return field(sc, -30, -102, 30, 2, beam());
            case "planet":
                return field(sc, -62, -96, 62, -4, planet());
            case "moon":
                return field(sc, -46, -112, 26, 12, moon());
            case "ash":
                return field(sc, -46, -102, 46, 2, ash());
            case "eye":
                return field(sc, -68, -104, 68, 4, eye());
            case "airWisp":
                // Del tamanyo de siempre, con sitio para el rizo que se sale.
                final Field curls = wisp();
                return grown(sc, 1.62, (x, y, o) -> curls.at(x * 1.62 / 1.4, -50 + (y + 50) * 1.62 / 1.4, o));
            default:
                break;
        }
        if (n.startsWith("feather")) {
            return feather(s, sc);
        }
        if (n.startsWith("petal")) {
            return petal(s, sc);
        }
        final Relief art = SpriteArt.of(s, n);
        if (art != null) {
            return relief(art, sc, "ring".equals(n) ? 0x80FFB040 : 0);
        }
        return flat(s, sc);
    }

    // ==================================================================
    //  Lo comun
    // ==================================================================

    private static double clamp(final double v) {
        return v < 0 ? 0 : v > 1 ? 1 : v;
    }

    /** De 0 a 1 entre {@code a} y {@code b}, suave por los dos lados. Vale al reves. */
    private static double smooth(final double a, final double b, final double v) {
        final double t = clamp((v - a) / (b - a));
        return t * t * (3 - 2 * t);
    }

    private static double sq(final double v) {
        return v * v;
    }

    /** El color de esa parada, opaco: lo que tapa lo decide cada dibujo. */
    private static int tint(final SignatureSprite s, final int stop) {
        return s.colors[Math.min(stop, s.colors.length - 1)] | 0xFF000000;
    }

    /** El color del degradado del dibujo en {@code t}, con su alfa. */
    private static int ramp(final SignatureSprite s, final double t) {
        final float[] st = s.stops;
        if (t <= st[0]) {
            return s.colors[0];
        }
        for (int i = 1; i < st.length; i++) {
            if (t <= st[i]) {
                return Plate.mix(s.colors[i - 1], s.colors[i], (t - st[i - 1]) / (st[i] - st[i - 1]));
            }
        }
        return s.colors[st.length - 1];
    }

    private static void set(final float[] o, final int rgb, final double white, final double a) {
        final float k = (float) clamp(white);
        o[0] = Plate.red(rgb) + (1 - Plate.red(rgb)) * k;
        o[1] = Plate.green(rgb) + (1 - Plate.green(rgb)) * k;
        o[2] = Plate.blue(rgb) + (1 - Plate.blue(rgb)) * k;
        o[3] = (float) clamp(a);
    }

    private static Baked field(final double sc, final double x0, final double y0, final double x1, final double y1,
            final Field f) {
        final int w = (int) Math.ceil((x1 - x0) * sc);
        final int h = (int) Math.ceil((y1 - y0) * sc);
        final Plate p = new Plate(w, h);
        final float[] c = new float[4];
        for (int y = 0; y < h; y++) {
            final double uy = y0 + (y + 0.5) / sc;
            for (int x = 0; x < w; x++) {
                c[3] = 0;
                f.at(x0 + (x + 0.5) / sc, uy, c);
                if (c[3] > 0) {
                    p.over(y * w + x, c[0], c[1], c[2], c[3]);
                }
            }
        }
        return new Baked(w, h, p.toArgb(), -x0 * sc, -y0 * sc, sc);
    }

    private static Baked relief(final Relief art, final double sc, final int halo) {
        final double half = 60;
        final int px = (int) Math.ceil(half * 2 * sc);
        final Plate p = new Plate(px, px);
        // La caja del relieve tiene el centro en el (0,0); la del dibujo, la base.
        art.paint(p, sc, px / 2.0, px / 2.0);
        if (halo != 0) {
            p.under(p.coverage().blur(9 * sc), halo);
        }
        return new Baked(px, px, p.toArgb(), px / 2.0, px / 2.0 + 50 * sc, sc);
    }

    // ==================================================================
    //  Luz
    // ==================================================================

    /** Una chispa que viaja con la punta por delante: cabeza al rojo blanco y cola que se apaga. */
    private static Field spark(final int color) {
        return (x, y, o) -> {
            final double v = -y / 100;
            final double head = 0.84;
            final double along = Math.pow(clamp(v / head), 1.5);
            final double w = 8.6 * (v > head ? Math.sqrt(Math.max(0, 1 - sq((v - head) / (1 - head))))
                    : Math.pow(clamp(v / head), 0.8)) + 1e-4;
            final double core = v <= 0 || v >= 1 ? 0 : smooth(1.05, 0.2, Math.abs(x) / w) * along;
            final double ahead = v > head ? Math.exp(-sq((v - head) / 0.13)) : 1;
            final double glow = Math.exp(-sq(x / (5 + 11 * clamp(v)))) * along * ahead * 0.62;
            final double halo = Math.exp(-(x * x + sq(y + head * 100)) / 185) * 0.62;
            set(o, color, Math.pow(core, 1.3) * 1.1 + halo * 0.25, 1 - (1 - core) * (1 - glow) * (1 - halo));
        };
    }

    /** Por donde va el filo de un tajo a esa altura (0 base, 1 punta): el arco del trazado de siempre. */
    private static double arc(final double v) {
        double t = clamp(v);
        for (int i = 0; i < 4; i++) {
            final double q = 1 - t;
            final double y = 0.84 * q * q * t + 2.16 * q * t * t + t * t * t;
            final double d = 0.84 * (q * q - 2 * q * t) + 2.16 * (2 * q * t - t * t) + 3 * t * t;
            t = clamp(t - (y - v) / Math.max(0.2, d));
        }
        return 30 * t * (1 - t);
    }

    /** Un tajo: el filo blanco en el arco de fuera y, por detras, la estela en estrias. */
    private static Field slash(final int color) {
        return (x, y, o) -> {
            final double v = -y / 100;
            if (v <= 0 || v >= 1) {
                return;
            }
            final double bell = Math.pow(4 * v * (1 - v), 0.62);
            final double d = arc(v) - x;
            final double edge = Math.exp(-sq(d / (0.35 + 1.0 * bell))) * smooth(0, 0.10, bell);
            final double wide = 0.5 + 15 * bell;
            double trail = 0;
            if (d > 0 && d < wide) {
                // Las estrias siguen el arco: ruido rapido hacia dentro y lento a lo largo.
                final double lines = 0.30 + 1.15 * Mask.noise(d * 1.1 + 9, v * 2.2, 7)
                        * (0.45 + 0.75 * Mask.noise(d * 3.4, v * 3, 3));
                trail = clamp(Math.pow(1 - d / wide, 1.25) * lines * Math.pow(bell, 1.4));
            }
            final double out = d < 0 ? Math.exp(-sq(d / 1.7)) * 0.45 * bell : 0;
            set(o, color, edge * 1.15 + trail * 0.40, 1 - (1 - edge) * (1 - trail * 0.95) * (1 - out));
        };
    }

    private static Field slashGlow(final int color) {
        return (x, y, o) -> {
            final double v = -y / 100;
            final double bell = Math.pow(Math.max(0, 4 * clamp(v) * (1 - clamp(v))), 0.7);
            final double tips = v < 0 || v > 1 ? 0 : 1;
            final double d = arc(v) - x;
            final double g = d > 0 ? Math.exp(-sq(d / (4 + 14 * bell))) : Math.exp(-sq(d / (2 + 8 * bell)));
            set(o, color, 0.12 * g, g * bell * tips * 0.66);
        };
    }

    /** Un destello de cuatro puntas, como el de una estrella en una foto. */
    private static Field glint(final int color) {
        return (x, y, o) -> {
            final double px = Math.abs(x) / 48;
            final double py = Math.abs(y + 50) / 50;
            final double r = Math.hypot(px, py);
            if (r >= 1.05) {
                return;
            }
            final double up = sq(clamp(1 - py)) * Math.exp(-sq(px / (0.035 + 0.02 * (1 - clamp(py)))));
            final double side = sq(clamp(1 - px)) * Math.exp(-sq(py / (0.035 + 0.02 * (1 - clamp(px)))));
            final double dx = (px + py) * 0.7071;
            final double dy = Math.abs(px - py) * 0.7071;
            final double diag = sq(clamp(1 - dx / 0.42)) * Math.exp(-sq(dy / 0.03)) * 0.55;
            final double core = Math.exp(-sq(r / 0.10));
            final double halo = Math.exp(-sq(r / 0.30)) * 0.42;
            final double line = Math.max(up, side);
            set(o, color, core + line * 0.8 + diag * 0.5,
                    1 - (1 - core) * (1 - line) * (1 - diag) * (1 - halo));
        };
    }

    /**
     * Lo que es casi todo resplandor se pinta {@code k} veces mayor alrededor de
     * su centro: el dibujo mide lo que su nucleo, y el nucleo de una estrella es
     * un punto. Sin esto, a su tamanyo de siempre no se veia.
     */
    private static Baked grown(final double sc, final double k, final Field f) {
        return field(sc, -52 * k, -50 - 52 * k, 52 * k, -50 + 52 * k, (x, y, o) -> f.at(x / k, -50 + (y + 50) / k, o));
    }

    /** El contorno de una carta (5:7): un filo de luz con su resplandor, mas por fuera que por dentro. */
    private static Field frame(final int color) {
        final double hw = 50 * 5.0 / 7;
        final double round = 4.5;
        return (x, y, o) -> {
            final double qx = Math.abs(x) - hw + round;
            final double qy = Math.abs(y + 50) - 50 + round;
            final double d = Math.hypot(Math.max(0, qx), Math.max(0, qy)) + Math.min(0, Math.max(qx, qy)) - round;
            final double core = Math.exp(-sq(d / 0.95));
            final double halo = Math.exp(-Math.abs(d) / (d > 0 ? 4.2 : 2.6)) * 0.60 * smooth(12, 7, d);
            set(o, color, core * 0.85, 1 - (1 - core) * (1 - halo));
        };
    }

    /** Una mota: un punto vivo con su resplandor. */
    private static Field mote(final int color) {
        return (x, y, o) -> {
            final double r = Math.hypot(x, y + 50) / 50;
            if (r >= 1) {
                return;
            }
            final double core = Math.exp(-sq(r / 0.17));
            final double halo = Math.exp(-sq(r / 0.42)) * 0.62 * (1 - r);
            set(o, color, core * 1.1, 1 - (1 - core) * (1 - halo));
        };
    }

    /** La gloria: luz por el centro y rayos finos, cada uno hasta donde llega. */
    private static Field glory(final int color, final double k) {
        return (x, y, o) -> {
            final double r = Math.hypot(x, y + 50) / 54;
            if (r >= 1) {
                return;
            }
            final double a = Math.atan2(y + 50, x) / (2 * Math.PI) + 0.5;
            final double ray = rayAt(a, 46, 5);
            final double wide = rayAt(a, 17, 9);
            final double reach = 0.68 + 0.32 * wide;
            final double beams = (0.25 + 0.75 * wide) * ray * Math.pow(clamp(1 - r / reach), 1.1) * 0.95;
            final double core = Math.exp(-sq(r / 0.27));
            final double halo = Math.exp(-sq(r / 0.56)) * 0.55 * smooth(1, 0.6, r);
            set(o, color, core * 0.95 + beams * 0.25, k * (1 - (1 - core * 0.92) * (1 - beams) * (1 - halo)));
        };
    }

    /** Ruido alrededor del circulo, sin costura: 0 a 1, con los picos marcados. */
    private static double rayAt(final double turn, final int count, final int seed) {
        final double f = turn * count;
        final int i = (int) Math.floor(f);
        final double u = f - i;
        final double s = u * u * (3 - 2 * u);
        final double p = Mask.hash(Math.floorMod(i, count), 0, seed);
        final double q = Mask.hash(Math.floorMod(i + 1, count), 0, seed);
        final double v = p + (q - p) * s;
        return v * v;
    }

    /** El abanico de luz de detras de la carta: haces anchos y blandos, ninguno igual. Se gira despacio. */
    private static Field rays(final int[] colors) {
        return (x, y, o) -> {
            final double r = Math.hypot(x, y + 50) / 100;
            if (r >= 1) {
                return;
            }
            final double a = Math.atan2(y + 50, x) / (2 * Math.PI) + 0.5;
            // Once haces repartidos, desiguales: solo al azar, medio circulo se quedaba a oscuras.
            final double beat = 0.5 + 0.5 * Math.cos(2 * Math.PI * beamAt(a));
            final double wide = smooth(0.30, 0.74, Math.sqrt(0.52 * beat + 0.48 * rayAt(a, 26, 43)));
            final double fine = rayAt(a, 64, 37);
            final double reach = 0.60 + 0.40 * rayAt(a, 13, 41);
            final double fall = Math.pow(clamp(1 - r / reach), 1.30);
            final double k = clamp((1.10 * wide + 0.70 * fine * wide + 0.03) * fall);
            set(o, beamColor(colors, a), 0.35 * sq(clamp(1 - r * 2.4)), k * smooth(0.02, 0.16, r));
        };
    }

    private static final int BEAMS = 11;

    /** En que haz del abanico cae ese angulo (de 0 a 1): entero en el centro de cada uno. */
    private static double beamAt(final double a) {
        return BEAMS * a + 0.55 * rayAt(a, 9, 47);
    }

    /** De que color es el abanico en ese angulo: cada haz de uno, y se funden en el hueco entre dos. */
    private static int beamColor(final int[] colors, final double a) {
        if (colors.length == 1) {
            return colors[0] | 0xFF000000;
        }
        final double x = beamAt(a);
        final double i = Math.floor(x);
        final int one = colors[Math.floorMod((int) i, BEAMS) % colors.length] | 0xFF000000;
        final int next = colors[Math.floorMod((int) i + 1, BEAMS) % colors.length] | 0xFF000000;
        return one == next ? one : Plate.mix(one, next, smooth(0.36, 0.64, x - i));
    }

    /** La onda de choque: un anillo con el borde de fuera nitido y el de dentro deshecho. */
    private static Field shock(final int color) {
        return (x, y, o) -> {
            final double r = Math.hypot(x, y + 50) / 50;
            final double a = Math.atan2(y + 50, x) / (2 * Math.PI) + 0.5;
            final double d = 0.94 - r;
            final double edge = Math.exp(-sq(d / 0.022));
            final double in = d > 0 ? Math.exp(-d / 0.16) * (0.45 + 0.55 * rayAt(a, 60, 3)) * 0.62 : 0;
            final double out = d < 0 ? Math.exp(-sq(d / 0.05)) * 0.4 : 0;
            set(o, color, edge * 0.85, 1 - (1 - edge) * (1 - in) * (1 - out));
        };
    }

    /** Un resplandor redondo, sin mas. */
    private static Field aura(final int color) {
        return (x, y, o) -> {
            final double r = Math.hypot(x, y + 50) / 54;
            if (r < 1) {
                set(o, color, 0.30 * Math.exp(-sq(r / 0.22)), Math.exp(-sq(r / 0.40)) * smooth(1, 0.72, r) * 0.9);
            }
        };
    }

    /** El remolino de Cyclonic Rift: brazos de agua y viento que giran hacia el ojo. */
    private static Field vortex(final int color) {
        return (x, y, o) -> {
            final double r = Math.hypot(x, y + 50) / 52;
            if (r >= 1 || r < 0.02) {
                return;
            }
            final double a = Math.atan2(y + 50, x);
            final double twist = a + 3.4 * Math.log(r + 0.08);
            double k = 0;
            for (int i = 0; i < 3; i++) {
                final double w = Math.cos(twist * (i == 2 ? 5 : 3) + i * 2.1 + r * i * 3);
                k = Math.max(k, Math.pow(clamp(w * 0.5 + 0.5), 5 + 3 * i) * (1 - 0.22 * i));
            }
            final double tx = Math.cos(twist) * 2.2;
            final double ty = Math.sin(twist) * 2.2;
            k *= 0.55 + 0.75 * Mask.fbm(tx + r * 6, ty + 5, 13, 3);
            final double body = smooth(0.06, 0.24, r) * smooth(1, 0.62, r);
            final double eye = Math.exp(-sq((r - 0.13) / 0.06)) * 0.7;
            set(o, color, sq(clamp(k)) * 0.9 + eye * 0.6, clamp((k * 0.95 + 0.20) * body + eye));
        };
    }

    /** El golpe de un combate: una estrella rota, picos desiguales y el centro blanco. */
    private static Field hit(final int color) {
        return (x, y, o) -> {
            final double r = Math.hypot(x, y + 50) / 54;
            if (r >= 1) {
                return;
            }
            final double a = Math.atan2(y + 50, x) / (2 * Math.PI) + 0.5;
            final int n = 9;
            final double f = a * n;
            final int i = Math.floorMod((int) Math.floor(f), n);
            final double u = Math.abs(f - Math.floor(f) - 0.5) * 2;
            final double reach = 0.42 + 0.56 * Mask.hash(i, 1, 77);
            final double wide = 0.80 + 0.45 * Mask.hash(i, 2, 77);
            final double spike = smooth(1, 0.30, u / wide / Math.max(0.04, Math.pow(Math.max(0, 1 - r / reach), 0.8)));
            final double p = r < reach ? spike * (0.55 + 0.45 * (1 - r / reach)) : 0;
            final double core = Math.exp(-sq(r / 0.22));
            final double halo = Math.exp(-sq(r / 0.42)) * 0.5;
            set(o, color, core + p * 0.7 * (1 - r), 1 - (1 - core) * (1 - p) * (1 - halo));
        };
    }

    /** Un haz de luz que baja: nace y muere suave, con hebras dentro. */
    private static Field beam() {
        return (x, y, o) -> {
            // Nace estrecho (la base) y se abre; por dentro, hebras que siguen el
            // cono, y se deshace antes de llegar abajo.
            final double v = -y / 100;
            final double half = 6 + 20 * clamp(v);
            final double d = x / half;
            if (v <= 0 || v >= 1 || Math.abs(d) >= 1.4) {
                return;
            }
            final double ends = smooth(0, 0.10, v) * Math.pow(smooth(1, 0.35, v), 0.8);
            final double threads = 0.42 + 0.95 * Mask.noise(d * 3.1 + 30, v * 0.8, 19) * (0.6 + 0.5 * Mask.noise(d * 8 + 7, v, 21));
            final double body = Math.exp(-sq(d / 0.62)) * smooth(1.4, 0.8, Math.abs(d)) * threads;
            final double core = Math.exp(-sq(d / 0.20)) * smooth(0.9, 0.1, v) * 0.55;
            set(o, 0xFFFFDC96, core + body * 0.30, ends * (1 - (1 - core) * (1 - body * 0.72)));
        };
    }

    /** El fondo de la noche: un planeta de gas con sus bandas, el borde de aire que brilla y el anillo. */
    private static Field planet() {
        final double tilt = Math.toRadians(-13);
        final double ct = Math.cos(tilt);
        final double st = Math.sin(tilt);
        return (x, y, o) -> {
            final double dy = y + 50;
            final double u = x * ct + dy * st;
            final double v = -x * st + dy * ct;
            final double big = 33;
            final double r = Math.hypot(x, dy) / big;
            // La luz viene de arriba a la izquierda.
            final double air = r > 1 ? Math.exp(-(r - 1) / 0.055) * clamp(0.55 - (x + dy) / big * 0.42) : 0;
            set(o, 0xFF7CC8FF, 0.1, air * 0.75 * smooth(1.7, 1.3, r));
            ring(u, v, x, dy, big, false, o);
            if (r < 1.02) {
                final double nx = x / big;
                final double ny = dy / big;
                final double nz = Math.sqrt(Math.max(0, 1 - nx * nx - ny * ny));
                final double lat = v / big / Math.max(0.25, Math.sqrt(1 - Math.min(0.94, sq(u / big)) * 0.35));
                final double curl = Mask.fbm(u * 0.055 / Math.max(0.35, nz) + 4, v * 0.16, 201, 3) - 0.5;
                final double band = Mask.noise(lat * 5.2 + curl * 1.1 + 20, 0.5, 203);
                final double fine = Mask.noise(lat * 15 + curl * 2.4, 3.5, 207);
                int c = Plate.mix(0xFF0E3270, 0xFF3C98DC, clamp(band * 1.5 - 0.20 + (fine - 0.5) * 0.45));
                c = Plate.mix(c, 0xFFE4F6FF, clamp((band + fine * 0.35 - 0.80) * 2.2));
                final double lit = clamp(0.10 + 1.12 * (nx * -0.50 + ny * -0.52 + nz * 0.69));
                final double edge = Math.pow(1 - nz, 2.6) * lit;
                final double k = Math.pow(lit, 0.85) * 1.08;
                final double in = smooth(1.02, 0.97, r);
                o[0] += (float) ((clamp(Plate.red(c) * k + edge * 0.45) - o[0]) * in);
                o[1] += (float) ((clamp(Plate.green(c) * k + edge * 0.70) - o[1]) * in);
                o[2] += (float) ((clamp(Plate.blue(c) * k + edge) - o[2]) * in);
                o[3] += (float) ((1 - o[3]) * in);
            }
            ring(u, v, x, dy, big, true, o);
        };
    }

    /** El anillo: la mitad de atras antes que el planeta y la de delante despues. */
    private static void ring(final double u, final double v, final double x, final double dy, final double big,
            final boolean front, final float[] o) {
        if (v < 0 == front) {
            return;
        }
        final double r = Math.hypot(u, v / 0.26) / big;
        if (r < 1.20 || r > 1.76) {
            return;
        }
        final double grain = Mask.noise(r * 26, 2.5, 211) * 0.55 + Mask.noise(r * 9, 7.5, 213) * 0.6;
        final double k = smooth(1.20, 1.27, r) * smooth(1.76, 1.68, r) * (Math.abs(r - 1.53) < 0.022 ? 0.18 : 0.45 + 0.65 * grain);
        // La sombra del planeta, sobre la parte de atras.
        final double shade = !front && Math.hypot(x - 9, dy - 9) < big ? 0.35 : 1;
        final int c = Plate.mix(0xFF8A6A44, 0xFFFFE9BC, clamp(grain * 1.05 + 0.05));
        final double a = clamp(k);
        for (int i = 0; i < 3; i++) {
            final double v0 = (i == 0 ? Plate.red(c) : i == 1 ? Plate.green(c) : Plate.blue(c)) * shade;
            o[i] = (float) (o[3] <= 0 ? v0 : o[i] + (v0 - o[i]) * a);
        }
        o[3] += (float) ((1 - o[3]) * a);
    }

    /** La luna creciente: una bola con su terminador, sus mares y sus crateres. */
    private static Field moon() {
        final double cx = 20.4;
        final double big = 49.4;
        final double[][] pits = {{-20, -16, 5}, {-17, 11, 6.4}, {-8, 31, 4.4}, {-9, -33, 4}, {-25, 1, 3}, {-12, -3, 3.4}, {-22, 21, 2.6},
            {-14, -24, 2.4}, {-4, -40, 2.6}, {-13, 22, 2.2}, {-26, -9, 2.2}, {0, 40, 2.6}, {-19, 3, 1.8}, {-15, -10, 1.6}};
        return (x, y, o) -> {
            final double dy = y + 50;
            final double nx = (x - cx) / big;
            final double ny = dy / big;
            final double r = Math.hypot(nx, ny);
            final double row = Math.sqrt(Math.max(1e-6, 1 - Math.min(0.9999, ny * ny)));
            // 0 en el terminador, 1 en el borde iluminado.
            final double s = (-nx / row - 0.52) / 0.48;
            if (r > 1 || Math.abs(ny) >= 1) {
                final double out = (r - 1) * big;
                set(o, 0xFFAEC8FF, 0.1, Math.exp(-out / 5.5) * 0.55 * smooth(0.15, 0.75, -nx) * smooth(0, 3, 18 - out));
                return;
            }
            double k = 0.10 + 0.95 * smooth(-0.10, 0.62, s);
            k *= 0.78 + 0.40 * Mask.fbm(x * 0.075 + 3, dy * 0.075, 221, 4);
            for (final double[] c : pits) {
                final double d = Math.hypot(x - c[0], dy - c[1]) / c[2];
                if (d < 1.25) {
                    final double side = (x - c[0]) / c[2];
                    k += d < 1 ? 0.34 * side * smooth(0, 0.8, d) - 0.13 * (1 - d) : 0.12 * smooth(1.25, 1, d);
                }
            }
            final double a = smooth(-0.10, 0.10, s) * smooth(1, 0.985, r);
            final int c = Plate.mix(0xFF2C3A5C, 0xFFF2F6FF, clamp(k));
            set(o, c, clamp(k - 0.95) * 0.8, a);
        };
    }

    /** Un copo de ceniza: papel quemado, con el borde todavia encendido. */
    private static Field ash() {
        return (x, y, o) -> {
            final double dy = y + 50;
            final double a = Math.atan2(dy, x);
            final double r = Math.hypot(x / 33, dy / 40);
            final double edge = 0.52 + 0.62 * (Mask.noise(Math.cos(a) * 1.7 + 5, Math.sin(a) * 1.7 + 9, 231) - 0.25)
                    + 0.20 * (Mask.noise(x * 0.19, dy * 0.19, 233) - 0.5);
            final double in = (edge - r) / 0.42;
            final double body = smooth(0, 0.10, in);
            final double fold = Mask.fbm(x * 0.05 + dy * 0.09, dy * 0.03, 237, 3);
            final double hot = smooth(0.46, 0.05, in) * smooth(0.30, 0.62, Mask.noise(x * 0.07 + 40, dy * 0.07, 239));
            final int c = Plate.mix(Plate.mix(0xFF1E1B1C, 0xFF9A938C, clamp(fold * 1.7 - 0.35 - dy * 0.004)), 0xFFFF7A1E, hot);
            final double glow = Math.exp(-sq(Math.max(0, r - edge) / 0.16)) * 0.35 * hot;
            set(o, c, hot * hot * 0.55, Math.max(body, glow));
        };
    }

    /** Un jiron de viento: tres hebras que se enroscan. */
    private static Field wisp() {
        final double[][] curls = {{0, -46, 34, 0.2}, {6, -40, 24, 1.4}, {-6, -56, 42, 2.9}};
        return (x, y, o) -> {
            double k = 0;
            for (final double[] c : curls) {
                final double dx = (x - c[0]) / 1.25;
                final double dy = y - c[1];
                final double r = Math.hypot(dx, dy);
                final double a = Math.atan2(dy, dx) - c[3];
                final double turn = (a / (2 * Math.PI) % 1 + 1) % 1;
                final double want = c[2] * (0.35 + 0.65 * turn);
                k = Math.max(k, Math.exp(-sq((r - want) / (0.7 + 2.4 * turn * (1 - turn) * 4)))
                        * Math.pow(Math.sin(Math.PI * turn), 0.8));
            }
            set(o, 0xFFA8DCFF, k * 0.8, k * 0.85);
        };
    }

    // ==================================================================
    //  El rayo
    // ==================================================================

    /** Un rayo de verdad: quebrado en quiebros cada vez mas cortos, con ramas. Siempre el mismo. */
    private static PathFlat boltPath(final boolean branches) {
        final StringBuilder d = new StringBuilder();
        final double[] xs = zigzag(1, -100, 0, 0, 24, 9.5, 101);
        if (!branches) {
            polyline(d, xs);
        } else {
            final int[] from = {5, 11, 16};
            final double[][] to = {{26, -52}, {-27, -24}, {21, -6}};
            for (int i = 0; i < from.length; i++) {
                polyline(d, zigzag(xs[from[i] * 2], xs[from[i] * 2 + 1], to[i][0], to[i][1], 9, 4.5, 211 + i));
            }
        }
        return PathFlat.of(d.toString(), 0.2);
    }

    /** De un punto a otro en {@code n} tramos quebrados: primero los quiebros grandes y luego los pequenyos. */
    private static double[] zigzag(final double x0, final double y0, final double x1, final double y1, final int n,
            final double amp, final int seed) {
        final double[] p = new double[(n + 1) * 2];
        final double len = Math.hypot(x1 - x0, y1 - y0);
        final double nx = -(y1 - y0) / len;
        final double ny = (x1 - x0) / len;
        for (int i = 0; i <= n; i++) {
            final double t = i / (double) n;
            double off = 0;
            double a = amp;
            for (int k = 4; k <= 16; k *= 2) {
                final double f = t * k;
                final int c = (int) Math.floor(f);
                final double u = f - c;
                final double h0 = c % k == 0 ? 0 : Mask.hash(c, k, seed) * 2 - 1;
                final double h1 = (c + 1) % k == 0 ? 0 : Mask.hash(c + 1, k, seed) * 2 - 1;
                off += (h0 + (h1 - h0) * u) * a;
                a *= 0.55;
            }
            p[i * 2] = x0 + (x1 - x0) * t + nx * off;
            p[i * 2 + 1] = y0 + (y1 - y0) * t + ny * off;
        }
        return p;
    }

    private static void polyline(final StringBuilder d, final double[] p) {
        for (int i = 0; i < p.length; i += 2) {
            d.append(i == 0 ? "M" : "L").append((float) p[i]).append(',').append((float) p[i + 1]).append(' ');
        }
    }

    private static Baked bolt(final double sc, final int color, final boolean glow) {
        final double x0 = -42;
        final double y0 = -110;
        final int w = (int) Math.ceil(84 * sc);
        final int h = (int) Math.ceil(120 * sc);
        final Plate p = new Plate(w, h);
        final PathFlat main = boltPath(false);
        final PathFlat side = boltPath(true);
        final double ox = -x0 * sc;
        final double oy = -y0 * sc;
        if (glow) {
            final Mask m = Mask.stroke(main, sc, ox, oy, w, h, 11, 0.55)
                    .union(Mask.stroke(side, sc, ox, oy, w, h, 5, 0.2));
            p.over(m.blur(9 * sc), (color & 0xFFFFFF) | 0xB0000000);
            return new Baked(w, h, p.toArgb(), ox, oy, sc);
        }
        final Mask wide = Mask.stroke(main, sc, ox, oy, w, h, 4.6, 0.45)
                .union(Mask.stroke(side, sc, ox, oy, w, h, 2.2, 0.1));
        p.over(wide.blur(5 * sc), (color & 0xFFFFFF) | 0x90000000);
        p.over(wide.blur(1.2 * sc), (color & 0xFFFFFF) | 0xE0000000);
        p.over(Mask.stroke(main, sc, ox, oy, w, h, 2.3, 0.45), 0xFFFFFFFF);
        p.over(Mask.stroke(side, sc, ox, oy, w, h, 1.0, 0.1), 0xE8FFFFFF);
        return new Baked(w, h, p.toArgb(), ox, oy, sc);
    }

    // ==================================================================
    //  Fuego y humo
    // ==================================================================

    /** Una llama: ancha abajo, lenguas arriba y el corazon claro. Los colores, los de su degradado. */
    private static Field flame(final SignatureSprite s, final boolean soul) {
        return (x, y, o) -> {
            final double v = -y / 100;
            if (v < -0.06 || v > 1.1) {
                return;
            }
            final double t = clamp(v);
            final double sway = 9 * Math.sin(t * 4.2 + 0.4) * t + 12 * (Mask.noise(t * 3.1, 4.5, 61) - 0.5) * t;
            final double wide = 29 * Math.pow(Math.sin(Math.PI * Math.pow(clamp(t * 0.97 + 0.03), 0.60)), 0.85) + 0.01;
            double f = 1 - Math.abs(x - sway) / wide;
            // Las lenguas: el ruido sube con la llama y arriba muerde mas.
            f += (Mask.fbm(x * 0.062 + 7, t * 3.6, 67, 3) - 0.52) * (0.35 + 1.5 * t);
            f -= sq(clamp((t - 0.72) / 0.36)) * 0.8;
            if (v < 0) {
                f -= -v * 14;
            }
            final double heat = clamp(f) * (1.28 - 0.62 * t);
            final double body = smooth(0.02, 0.22, f);
            final int c = ramp(s, 1 - clamp(heat * 1.05));
            double a = body * Math.max(Plate.alpha(c), smooth(0.10, 0.45, f));
            set(o, c, heat > 0.82 ? (heat - 0.82) * 1.6 : 0, a);
            if (soul) {
                // Un alma tiene cara: dos ojos y la boca abierta, apenas.
                final double eyes = Math.min(Math.hypot((x + 8.5) / 4.4, (y + 41) / 6.2),
                        Math.hypot((x - 7.5) / 4.4, (y + 41) / 6.2));
                final double mouth = Math.hypot((x + 0.5) / 4.2, (y + 24) / 7.5);
                final double k = Math.max(smooth(1.15, 0.7, eyes), smooth(1.15, 0.7, mouth)) * 0.8;
                o[0] *= 1 - k * 0.93;
                o[1] *= 1 - k * 0.80;
                o[2] *= 1 - k * 0.80;
                o[3] = (float) (o[3] * 0.92);
            }
        };
    }

    private static Field fireball(final SignatureSprite s) {
        return (x, y, o) -> {
            final double dy = y + 50;
            final double r = Math.hypot(x, dy) / 50;
            if (r > 1.18) {
                return;
            }
            final double a = Math.atan2(dy, x);
            final double lick = Mask.fbm(Math.cos(a) * 2.6 + 11, Math.sin(a) * 2.6 + r * 2.4, 71, 4);
            final double edge = 0.66 + 0.52 * lick;
            final double f = clamp((edge - r) / edge);
            final double boil = Mask.fbm(x * 0.06 + 3, dy * 0.06, 73, 4);
            final double heat = clamp(Math.pow(f, 0.62) * (0.72 + 0.62 * boil));
            set(o, ramp(s, 1 - heat), heat > 0.85 ? (heat - 0.85) * 2 : 0, smooth(0, 0.16, f));
        };
    }

    private static Field sun(final SignatureSprite s) {
        return (x, y, o) -> {
            final double dy = y + 50;
            final double r = Math.hypot(x, dy) / 50;
            if (r > 1.18) {
                return;
            }
            final double a = Math.atan2(dy, x);
            final double turn = a / (2 * Math.PI) + 0.5;
            final double disc = 0.56;
            // La corona: llamas cortas y largas, y el resplandor.
            final double tongue = 0.16 * rayAt(turn, 46, 87) + 0.30 * rayAt(turn, 17, 89) + 0.10;
            final double d = Math.max(0, r - disc) / (0.08 + tongue);
            final double f = clamp(1 - d) * (0.7 + 0.5 * Mask.fbm(Math.cos(a) * 3 + 5, Math.sin(a) * 3 + r * 4, 91, 3));
            final double halo = Math.exp(-sq((r - disc) / 0.30)) * 0.62 * smooth(1.18, 0.9, r);
            set(o, ramp(s, 0.35 + 0.42 * clamp(d)), f * 0.35, Math.max(f, halo));
            final double in = smooth(disc * 1.02, disc * 0.96, r);
            if (in <= 0) {
                return;
            }
            final double q = Math.min(1, r / disc);
            final double lit = Math.sqrt(1 - q * q * 0.86) * (0.80 + 0.36 * Mask.fbm(x * 0.13, dy * 0.13, 83, 3));
            final int c = Plate.mix(0xFFFF7A12, 0xFFFFE884, lit);
            final double white = sq(clamp(lit - 0.45)) * 1.9;
            o[0] += (float) ((Plate.red(c) + (1 - Plate.red(c)) * white - o[0]) * in);
            o[1] += (float) ((Plate.green(c) + (1 - Plate.green(c)) * white - o[1]) * in);
            o[2] += (float) ((Plate.blue(c) + (1 - Plate.blue(c)) * white - o[2]) * in);
            o[3] += (float) ((1 - o[3]) * in);
        };
    }

    /** Humo: volutas de ruido con la luz por arriba. {@code dark} la sombra y {@code lit} lo que da la luz. */
    private static Field smoke(final int dark, final int lit, final double k) {
        return (x, y, o) -> {
            final double dy = y + 50;
            final double r = Math.hypot(x, dy) / 52;
            if (r >= 1) {
                return;
            }
            // Bolas de humo: el ruido, doblado por si mismo, abomba el borde y da el relieve.
            final double bx = x * 0.034 + 0.55 * Mask.noise(x * 0.05, dy * 0.05, 151);
            final double by = dy * 0.034 + 0.55 * Mask.noise(x * 0.05 + 9, dy * 0.05, 157);
            final double n = Mask.fbm(bx + 3, by + 9, 97, 3);
            final double up = Mask.fbm(bx + 3 - 0.16, by + 9 - 0.24, 97, 3);
            final double body = 1 - r / (0.62 + 0.62 * n);
            final double light = clamp(0.40 + (n - up) * 2.1 - dy * 0.0085 + body * 0.12);
            set(o, Plate.mix(dark, lit, light), 0, smooth(0, 0.50, body) * k * smooth(1, 0.86, r));
        };
    }

    /** El Ojo de Sauron: la almendra de fuego, la pupila rasgada y las llamas que se le escapan. */
    private static Field eye() {
        final int[] fire = {0xFFFFF6C0, 0xFFFFC040, 0xFFF2621A, 0xFF9A1406, 0xFF3A0502};
        return (x, y, o) -> {
            final double dy = y + 50;
            final double half = 25 * Math.pow(Math.max(0, 1 - sq(x / 52)), 0.85);
            final double e = half <= 0.2 ? 9 : Math.abs(dy) / half;
            final double a = Math.atan2(dy, x);
            // Fuera: llamas pegadas al parpado, mas largas por arriba.
            final double gone = half <= 0.2 ? Math.hypot(Math.max(0, Math.abs(x) - 51), dy) : Math.max(0, Math.abs(dy) - half);
            final double len = (11 + 10 * smooth(6, -12, dy)) * (0.35 + 1.1 * Mask.fbm(x * 0.09 + 5, dy * 0.045, 107, 3));
            final double f = clamp(1 - gone / len);
            final double halo = Math.exp(-sq(gone / 15)) * 0.34;
            final double k = Math.max(Math.pow(f, 0.8), halo) * smooth(68, 54, Math.abs(x)) * smooth(54, 44, Math.abs(dy));
            set(o, Plate.mix(0xFFD8300A, 0xFFFFB038, f), 0, k);
            final double in = smooth(1.05, 0.94, e);
            if (in <= 0) {
                return;
            }
            final double slit = Math.abs(x) / (5.6 * Math.pow(Math.max(0, 1 - sq(dy / 25)), 0.7) + 0.01);
            final double r = Math.hypot(x / 50, dy / 30);
            final double h = clamp(r * 1.18 + (Mask.noise(a * 13 + 40, r * 3.4, 103) - 0.5) * 0.52);
            final int i = Math.min(3, (int) (h * 4));
            final int c = Plate.mix(fire[i], fire[i + 1], h * 4 - i);
            final double white = slit < 2.6 ? smooth(2.6, 1, slit) * 0.45 : 0;
            final double lum = slit < 1.15 ? 1 - smooth(1.15, 0.75, slit) : 1;
            o[0] += (float) (((Plate.red(c) + (1 - Plate.red(c)) * white) * lum - o[0]) * in);
            o[1] += (float) (((Plate.green(c) + (1 - Plate.green(c)) * white) * lum - o[1]) * in);
            o[2] += (float) (((Plate.blue(c) + (1 - Plate.blue(c)) * white) * lum - o[2]) * in);
            o[3] += (float) ((1 - o[3]) * in);
        };
    }

    // ==================================================================
    //  Plumas y petalos
    // ==================================================================

    /** Una pluma: las barbas salen del canyon hacia la punta, alguna abierta, y el canto coge la luz. */
    private static Baked feather(final SignatureSprite s, final double sc) {
        final double x0 = -21;
        final double y0 = -106;
        final int w = (int) Math.ceil(36 * sc);
        final int h = (int) Math.ceil(122 * sc);
        final double ox = -x0 * sc;
        final double oy = -y0 * sc;
        final Mask m = Mask.fill(PathFlat.of(s.path, 0.2 / sc), sc, ox, oy, w, h);
        final float[] in = m.inside();
        final Plate p = new Plate(w, h);
        final int rim = s.rim | 0xFF000000;
        final double rimA = Plate.alpha(s.rim);
        for (int y = 0; y < h; y++) {
            final double v = -(y0 + (y + 0.5) / sc) / 100;
            final double q = 1.5 * Math.sin(Math.PI * clamp(v));
            for (int x = 0; x < w; x++) {
                final int i = y * w + x;
                float cov = m.a[i];
                if (cov <= 0) {
                    continue;
                }
                final double ux = x0 + (x + 0.5) / sc;
                final double off = ux - q;
                final double side = Math.abs(off) / 14;
                final double root = v - side * 0.19;
                final double barb = Mask.noise(root * 92, off < 0 ? 3.5 : 8.5, 113);
                final double wave = Mask.noise(root * 13, off < 0 ? 3.5 : 8.5, 117);
                // Donde las barbas se separan.
                final double split = Mask.noise(root * 24 + (off < 0 ? 5 : 31), 1.5, 119);
                if (split > 0.76 && side > 0.42) {
                    cov *= (float) (1 - smooth(0.76, 0.86, split) * smooth(0.42, 0.66, side) * 0.9);
                }
                // El plumon de la base.
                cov *= (float) (0.35 + 0.65 * smooth(0, 0.14, v));
                final int c = ramp(s, clamp((ux + 15) / 24));
                double k = 0.74 + 0.40 * barb + 0.16 * (wave - 0.5) + (off < 0 ? 0.10 : -0.10);
                k *= 0.88 + 0.22 * v;
                final double sheen = Math.exp(-sq((side - 0.34) / 0.20)) * (off < 0 ? 0.34 : 0.14) * (0.5 + wave)
                        + Math.exp(-in[i] / (0.9 * sc)) * 0.55;
                final double g = clamp(sheen * (0.50 + rimA));
                p.over(i, (float) clamp(Plate.red(c) * k + (Plate.red(rim) - Plate.red(c)) * g),
                        (float) clamp(Plate.green(c) * k + (Plate.green(rim) - Plate.green(c)) * g),
                        (float) clamp(Plate.blue(c) * k + (Plate.blue(rim) - Plate.blue(c)) * g), cov);
            }
        }
        final PathFlat quill = PathFlat.of(s.accent, 0.2 / sc);
        p.over(Mask.stroke(quill, sc, ox + 0.5 * sc, oy, w, h, 2.5, 0.35), 0x70000000);
        p.over(Mask.stroke(quill, sc, ox, oy, w, h, 1.7, 0.30), Plate.mix(s.accentColor | 0xFF000000, 0xFFFFFFFF, 0.25));
        return new Baked(w, h, p.toArgb(), ox, oy, sc);
    }

    /** Un petalo: fino, se clarea hacia el borde y lleva los nervios desde el nacimiento. */
    private static Baked petal(final SignatureSprite s, final double sc) {
        final double x0 = -26;
        final double y0 = -104;
        final int w = (int) Math.ceil(52 * sc);
        final int h = (int) Math.ceil(108 * sc);
        final double ox = -x0 * sc;
        final double oy = -y0 * sc;
        // Con su mella en la punta, como el de un cerezo.
        final Mask m = Mask.fill(PathFlat.of("M0,0 C-26,-18 -25,-72 -7,-98 Q-3,-99 0,-90 Q3,-99 7,-98 C25,-72 26,-18 0,0 Z",
                0.2 / sc), sc, ox, oy, w, h);
        final float[] in = m.inside();
        final Plate p = new Plate(w, h);
        final int deep = tint(s, 2);
        final int light = tint(s, 1);
        for (int y = 0; y < h; y++) {
            final double uy = y0 + (y + 0.5) / sc;
            final double v = -uy / 100;
            for (int x = 0; x < w; x++) {
                final int i = y * w + x;
                if (m.a[i] <= 0) {
                    continue;
                }
                final double ux = x0 + (x + 0.5) / sc;
                final double fan = Math.atan2(ux, 14 - uy);
                final double vein = Mask.noise(fan * 26 + 50, v * 1.4, 127);
                double t = 0.16 + 0.78 * smooth(0, 0.72, v) + (vein - 0.5) * 0.26;
                t -= ux > 0 ? 0.10 * clamp(ux / 18) : -0.08 * clamp(-ux / 18);
                final double lip = Math.exp(-in[i] / (1.5 * sc));
                final int c = Plate.mix(deep, light, t);
                final double g = lip * 0.55 + Math.exp(-sq((ux + 6) / 5)) * 0.20 * v;
                p.over(i, (float) (Plate.red(c) + (1 - Plate.red(c)) * g), (float) (Plate.green(c) + (1 - Plate.green(c)) * g),
                        (float) (Plate.blue(c) + (1 - Plate.blue(c)) * g), m.a[i] * 0.96f);
            }
        }
        return new Baked(w, h, p.toArgb(), ox, oy, sc);
    }

    // ==================================================================
    //  Plano
    // ==================================================================

    /** El trazado relleno con su degradado, su borde y su raya: tinta, papel, kanji, dunas y gusanos. */
    private static Baked flat(final SignatureSprite s, final double sc) {
        final PathFlat path = PathFlat.of(s.path, 0.15 / sc);
        final PathFlat accent = s.accent == null ? null : PathFlat.of(s.accent, 0.15 / sc);
        final double[] b = path.bounds();
        final double line = sc >= 2.5 ? 2.8 / 4.4 : 1.5 / 1.3;
        final double[] all = b.clone();
        if (accent != null) {
            final double[] c = accent.bounds();
            all[0] = Math.min(all[0], c[0]);
            all[1] = Math.min(all[1], c[1]);
            all[2] = Math.max(all[2], c[2]);
            all[3] = Math.max(all[3], c[3]);
        }
        final double pad = line + 1.5 / sc;
        final double x0 = all[0] - pad;
        final double y0 = all[1] - pad;
        final int w = (int) Math.ceil((all[2] + pad - x0) * sc);
        final int h = (int) Math.ceil((all[3] + pad - y0) * sc);
        final double ox = -x0 * sc;
        final double oy = -y0 * sc;
        final Plate p = new Plate(w, h);
        final Mask m = Mask.fill(path, sc, ox, oy, w, h);
        final double cx = (b[0] + b[2]) / 2;
        final double cy = (b[1] + b[3]) / 2;
        final double rx = Math.max(1e-6, (b[2] - b[0]) / 2);
        final double ry = Math.max(1e-6, (b[3] - b[1]) / 2);
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                final int i = y * w + x;
                if (m.a[i] <= 0) {
                    continue;
                }
                final double ux = x0 + (x + 0.5) / sc;
                final double t = s.radial ? Math.hypot((ux - cx) / rx, (y0 + (y + 0.5) / sc - cy) / ry)
                        : (ux - b[0]) / (2 * rx);
                final int c = ramp(s, clamp(t));
                p.over(i, Plate.red(c), Plate.green(c), Plate.blue(c), m.a[i] * Plate.alpha(c));
            }
        }
        if (s.rim != 0) {
            p.over(Mask.stroke(path, sc, ox, oy, w, h, line, 1), s.rim);
        }
        if (accent != null) {
            p.over(Mask.stroke(accent, sc, ox, oy, w, h, line * 1.2, 1), s.accentColor);
        }
        return new Baked(w, h, p.toArgb(), ox, oy, sc);
    }
}
