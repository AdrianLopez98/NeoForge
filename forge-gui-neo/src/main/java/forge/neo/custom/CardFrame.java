package forge.neo.custom;

import java.util.ArrayList;
import java.util.List;

import forge.card.CardRules;
import forge.card.ColorSet;
import forge.card.MagicColor;
import forge.neo.NeoText;
import forge.neo.card.ManaSymbols;
import forge.neo.card.TypeIcons;

/**
 * <b>El marco de una carta creada</b> (hugorocha8618, Discord, 31-12-2026): unos cuantos
 * dibujados por nosotros y el que cargue cada uno.
 *
 * <p>Aqui esta el dibujo ENTERO, en Java puro y en el jar: donde va cada cosa, de que color
 * y como se parte el texto. El PC y Android solo ponen el pincel ({@link Brush}), asi que una
 * carta sale igual en los dos. El marco de siempre ({@link #STANDARD}) no pasa por aqui: lo
 * siguen dibujando {@code CustomFace} y el {@code CardFace} de Android, como hasta ahora.
 *
 * <p>Los marcos de Wizards no se meten: irian dentro del zip y del repositorio publico. El
 * que carga el jugador se queda en su ordenador.
 *
 * <p>El hueco de la foto cubre siempre el de una carta normal ({@code CardNode.artBox}): es lo
 * que recorta "solo el arte" en la mesa.
 */
public final class CardFrame {

    /** El tamanyo de la carta dibujada. */
    public static final int W = 672;
    public static final int H = 936;

    /** El de siempre. Vacio, para que las cartas de antes no cambien ni en el fichero. */
    public static final String STANDARD = "";
    public static final String OLD = "old";
    public static final String MODERN = "modern";
    public static final String FULL = "full";
    public static final String DARK = "dark";
    /** El que ha cargado el jugador. */
    public static final String OWN = "own";

    /** Los nuestros, en el orden en que se ofrecen. */
    public static final List<String> OURS = List.of(STANDARD, OLD, MODERN, FULL, DARK);

    private static final double[] USUAL = {46, 102, 580, 416};

    private static final int BLACK = 0xFF0B0C0E;
    private static final int INK = 0xFF14171C;
    private static final int LIGHT = 0xFFF3F1EA;
    private static final int[] WUBRG = {0xFFD9CFA9, 0xFF3F7FB8, 0xFF514A55, 0xFFBB5139, 0xFF4C8A56};
    private static final int GOLD = 0xFFC3A24D;
    private static final int GREY = 0xFF8F979F;
    private static final int LAND = 0xFF8A7A63;

    private CardFrame() {
    }

    /** Lo que pone cada plataforma. Medidas en pixeles de una carta de {@link #W} x {@link #H}. */
    public interface Brush {
        /** Todo lo que se dibuje despues queda dentro de ese recuadro redondeado. */
        void clip(double x, double y, double w, double h, double radius);

        /** Relleno de {@code from} a {@code to}, en horizontal o de arriba abajo. */
        void fill(double x, double y, double w, double h, double radius, int from, int to, boolean sideways);

        void outline(double x, double y, double w, double h, double radius, double thick, int argb);

        /** Lo que ocupa una linea. */
        double width(String text, double size, boolean bold);

        void text(String text, double x, double baseline, double size, boolean bold, int argb);

        void symbol(ManaSymbols.Cell cell, double x, double y, double size);

        /** Un trazado de {@link TypeIcons}, centrado. */
        void icon(String svg, double cx, double cy, double size, int argb);

        /** El tamanyo de la foto del jugador, o null si no hay. */
        double[] picture();

        /** El trozo {@code from} de la foto (x, y, ancho, alto) en ese hueco de la carta. */
        void picture(double[] from, double[] to);

        /** El marco cargado, sobre toda la carta. */
        void frame();

        /** Un pixel del marco cargado (de {@link #W} x {@link #H}), o null si no hay marco. */
        Pixels pixels();
    }

    public interface Pixels {
        int argb(int x, int y);
    }

    public static boolean isStandard(final CustomCard card) {
        return card.frame.isEmpty();
    }

    public static String label(final String frame) {
        return NeoText.get("custom.frame." + (frame.isEmpty() ? "standard" : frame));
    }

    static boolean known(final String frame) {
        return OURS.contains(frame) || OWN.equals(frame);
    }

    /** Pone uno de los nuestros. */
    public static void use(final CustomCard card, final String frame) {
        card.frame = frame;
        card.frameHole = null;
    }

    /** Pone el que ha cargado el jugador: su hueco se busca una vez y se apunta en la carta. */
    public static void useOwn(final CustomCard card, final Pixels frame) {
        card.frame = OWN;
        card.frameHole = findHole(frame);
    }

    /**
     * La carta que se puede dibujar: si su marco es uno cargado y ya no esta (te la ha pasado un
     * amigo sin el), con el de siempre.
     */
    public static CustomCard drawable(final CustomCard card, final boolean hasOwn) {
        if (!OWN.equals(card.frame) || hasOwn) {
            return card;
        }
        final CustomCard c = card.copy();
        use(c, STANDARD);
        return c;
    }

    /** Donde se ve la foto: x, y, ancho y alto. */
    public static double[] hole(final CustomCard card) {
        switch (card.frame) {
            case OLD: return new double[] {46, 98, 580, 424};
            case MODERN: return new double[] {30, 78, 612, 454};
            case FULL: return new double[] {0, 0, W, H};
            case OWN: return card.frameHole == null ? USUAL.clone() : card.frameHole.clone();
            default: return USUAL.clone();
        }
    }

    // ------------------------------------------------------------- fichero

    static String encode(final CustomCard card) {
        if (!card.frame.equals(OWN) || card.frameHole == null) {
            return card.frame;
        }
        final double[] h = card.frameHole;
        return String.format(java.util.Locale.ROOT, "%s %.0f %.0f %.0f %.0f", OWN, h[0], h[1], h[2], h[3]);
    }

    /** Lo de {@link #encode}. Un marco que no existe (de una version posterior) se queda en el de siempre. */
    static void decode(final CustomCard card, final String s) {
        final String[] p = s.trim().split(" ");
        if (!known(p[0])) {
            return;
        }
        use(card, p[0]);
        if (p[0].equals(OWN) && p.length == 5) {
            try {
                final double[] h = new double[4];
                for (int i = 0; i < 4; i++) {
                    h[i] = Double.parseDouble(p[i + 1]);
                }
                if (h[0] >= 0 && h[1] >= 0 && h[2] >= 40 && h[3] >= 40 && h[0] + h[2] <= W && h[1] + h[3] <= H) {
                    card.frameHole = h;
                }
            } catch (final NumberFormatException e) {
                card.frameHole = null;
            }
        }
    }

    static void copy(final CustomCard from, final CustomCard to) {
        to.frame = from.frame;
        to.frameHole = from.frameHole == null ? null : from.frameHole.clone();
    }

    // ------------------------------------------------------------- el marco cargado

    private static final int STEP = 4;

    /**
     * El hueco transparente mas grande del marco, que es donde va la foto; null si no tiene (un
     * JPG, por ejemplo): entonces la foto va ENCIMA, donde siempre. Las esquinas redondeadas
     * tambien son transparentes, y son pequenyas: no cuentan.
     */
    public static double[] findHole(final Pixels frame) {
        if (frame == null) {
            return null;
        }
        final int cols = W / STEP;
        final int rows = H / STEP;
        final boolean[] seen = new boolean[cols * rows];
        final int[] queue = new int[cols * rows];
        int best = 0;
        double[] out = null;
        for (int start = 0; start < seen.length; start++) {
            if (seen[start] || !clear(frame, start, cols)) {
                continue;
            }
            int head = 0;
            int tail = 0;
            queue[tail++] = start;
            seen[start] = true;
            int left = cols;
            int right = 0;
            int top = rows;
            int bottom = 0;
            while (head < tail) {
                final int at = queue[head++];
                final int x = at % cols;
                final int y = at / cols;
                left = Math.min(left, x);
                right = Math.max(right, x);
                top = Math.min(top, y);
                bottom = Math.max(bottom, y);
                final int[] next = {x > 0 ? at - 1 : -1, x < cols - 1 ? at + 1 : -1, at - cols, at + cols};
                for (final int n : next) {
                    if (n >= 0 && n < seen.length && !seen[n] && clear(frame, n, cols)) {
                        seen[n] = true;
                        queue[tail++] = n;
                    }
                }
            }
            // Menos de una decima parte de la carta no es el hueco del dibujo.
            if (tail > best && tail > cols * rows / 10) {
                best = tail;
                // Un poco mas por cada lado: el borde del hueco suele ser medio transparente.
                final double x = Math.max(0, left * STEP - STEP);
                final double y = Math.max(0, top * STEP - STEP);
                out = new double[] {x, y, Math.min(W, (right + 2) * STEP) - x, Math.min(H, (bottom + 2) * STEP) - y};
            }
        }
        return out;
    }

    private static boolean clear(final Pixels frame, final int at, final int cols) {
        return frame.argb(at % cols * STEP + STEP / 2, at / cols * STEP + STEP / 2) >>> 24 < 128;
    }

    /** Si en ese trozo del marco se puede escribir encima, y con que tinta; 0 si hace falta una placa. */
    static int inkOn(final Pixels frame, final double[] r) {
        double sum = 0;
        double square = 0;
        int n = 0;
        for (double y = r[1]; y < r[1] + r[3]; y += STEP) {
            for (double x = r[0]; x < r[0] + r[2]; x += STEP) {
                final int c = frame.argb((int) x, (int) y);
                if (c >>> 24 < 230) {
                    return 0;
                }
                final double light = 0.299 * (c >> 16 & 255) + 0.587 * (c >> 8 & 255) + 0.114 * (c & 255);
                sum += light;
                square += light * light;
                n++;
            }
        }
        final double mean = sum / n;
        final double spread = Math.sqrt(Math.max(0, square / n - mean * mean));
        // Ni liso ni claramente claro u oscuro: no se leeria.
        if (spread > 16 || mean > 95 && mean < 145) {
            return 0;
        }
        return mean >= 145 ? INK : LIGHT;
    }

    // ------------------------------------------------------------- el dibujo

    /** Dibuja la carta. Con {@link #STANDARD} no hace nada: ese no es de aqui. */
    public static void paint(final CustomCard card, final Brush b) {
        final Painter p = new Painter(card, b);
        b.clip(0, 0, W, H, 34);
        switch (card.frame) {
            case OLD: p.old(); break;
            case MODERN: p.modern(); break;
            case FULL: p.full(); break;
            case DARK: p.dark(); break;
            case OWN: p.own(); break;
            default: break;
        }
    }

    private static int mix(final int a, final int b, final double k) {
        int out = 0;
        for (int s = 0; s <= 24; s += 8) {
            out |= (int) Math.round((a >>> s & 255) * (1 - k) + (b >>> s & 255) * k) << s;
        }
        return out;
    }

    private static int alpha(final int argb, final double a) {
        return argb & 0xFFFFFF | (int) Math.round(a * 255) << 24;
    }

    private static final class Painter {
        private final CustomCard card;
        private final Brush b;
        private final CardRules rules;
        private final ColorSet colours;
        private final boolean creature;
        /** Un color, el mismo dos veces; dos, los dos; mas, dorado; ninguno, gris. */
        private final int one;
        private final int two;

        Painter(final CustomCard card, final Brush b) {
            this.card = card;
            this.b = b;
            rules = CardForm.rules(card);
            colours = rules == null ? ColorSet.C : rules.getColor();
            creature = rules != null && rules.getType().isCreature();
            final List<Integer> mine = new ArrayList<>();
            for (int i = 0; i < 5; i++) {
                if (colours.hasAnyColor(MagicColor.WUBRG[i])) {
                    mine.add(WUBRG[i]);
                }
            }
            one = mine.isEmpty() ? rules != null && rules.getType().isLand() ? LAND : GREY
                    : mine.size() > 2 ? GOLD : mine.get(0);
            two = mine.size() == 2 ? mine.get(1) : one;
        }

        // ----- los cuatro

        /** Marco grueso con bisel, y el nombre y el tipo escritos sobre el propio marco. */
        void old() {
            b.fill(0, 0, W, H, 34, BLACK, BLACK, false);
            b.fill(24, 24, W - 48, H - 62, 12, one, two, true);
            // Vetas, siempre las mismas: liso parecia plastico.
            final java.util.Random r = new java.util.Random(7);
            for (int i = 0; i < 420; i++) {
                final double w = 14 + r.nextInt(90);
                b.fill(24 + r.nextInt(W - 48 - (int) w), 26 + r.nextInt(H - 68), w, 1 + r.nextInt(3), 1,
                        r.nextBoolean() ? 0x12FFFFFF : 0x16000000, r.nextBoolean() ? 0x08FFFFFF : 0x0A000000, true);
            }
            bevel(24, 24, W - 48, H - 62, 5, true);
            art();
            bevel(46, 98, 580, 424, 6, false);
            final int paper = mix(mix(one, two, 0.5), 0xFFF6F0DF, 0.80);
            b.fill(58, 582, 556, 260, 0, mix(paper, 0xFFFFFFFF, 0.25), mix(paper, 0xFF6A5A3C, 0.12), false);
            bevel(58, 582, 556, 260, 5, false);

            title(54, 60, 564, 34, LIGHT, true);
            line(CardForm.typeLine(card), 54, 561, 564, 28, LIGHT, true);
            rules(78, 594, 516, 236, INK);
            if (creature) {
                final String pt = CardForm.pt(card);
                shadowed(pt, 618 - b.width(pt, 42, true), 884, 42, LIGHT);
            }
            mark();
        }

        /** La foto a lo ancho y las barras en pastilla, montadas sobre ella. */
        void modern() {
            b.fill(0, 0, W, H, 34, BLACK, BLACK, false);
            b.fill(22, 22, W - 44, H - 60, 22, mix(one, BLACK, 0.12), mix(two, BLACK, 0.12), true);
            art();
            final int pale = mix(one, 0xFFFFFFFF, 0.74);
            final int pale2 = mix(two, 0xFFFFFFFF, 0.74);
            b.fill(42, 556, W - 84, 306, 10, mix(pale, 0xFFFFFFFF, 0.45), mix(pale2, 0xFFFFFFFF, 0.45), true);
            b.outline(42, 556, W - 84, 306, 10, 2, mix(mix(one, two, 0.5), BLACK, 0.45));
            for (final double[] at : new double[][] {{32, 36, W - 64, 58}, {32, 506, W - 64, 54}}) {
                b.fill(at[0] + 2, at[1] + 4, at[2], at[3], at[3] / 2, 0x70000000, 0x70000000, false);
                b.fill(at[0], at[1], at[2], at[3], at[3] / 2, pale, pale2, true);
                b.outline(at[0], at[1], at[2], at[3], at[3] / 2, 3, mix(mix(one, two, 0.5), BLACK, 0.60));
            }
            title(56, 65, W - 112, 31, INK, false);
            line(CardForm.typeLine(card), 56, 542, W - 112, 25, INK, false);
            rules(64, 576, W - 128, creature ? 244 : 270, INK);
            plate(836, 58, 29, mix(two, BLACK, 0.45), mix(two, BLACK, 0.62), pale2, LIGHT);
            mark();
        }

        /** La foto es la carta entera; lo escrito, sobre sombra. */
        void full() {
            b.fill(0, 0, W, H, 34, BLACK, BLACK, false);
            art();
            b.fill(0, 0, W, 150, 0, 0xD0000000, 0x00000000, false);
            b.fill(0, 470, W, 130, 0, 0x00000000, 0xB8000000, false);
            b.fill(0, 600, W, H - 600, 0, 0xB8000000, 0xE6000000, false);
            title(40, 66, W - 80, 36, LIGHT, true);
            line(CardForm.typeLine(card), 40, 574, W - 80, 27, LIGHT, true);
            b.fill(40, 590, W - 80, 4, 2, one, two, true);
            rules(40, 610, W - 80, creature ? 226 : 262, LIGHT);
            plate(840, 58, 29, 0xF0101318, 0xF0101318, two, LIGHT);
            b.outline(3, 3, W - 6, H - 6, 31, 6, BLACK);
            mark();
        }

        /** Todo oscuro, con el color solo en los filos. */
        void dark() {
            b.fill(0, 0, W, H, 34, BLACK, BLACK, false);
            b.fill(24, 24, W - 48, H - 62, 18, 0xFF262C35, 0xFF14181E, false);
            edge(24, 24, W - 48, H - 62, 18, 4);
            art();
            edge(46, 102, 580, 416, 0, 3);
            b.fill(40, 40, W - 80, 54, 12, 0xFF323A46, 0xFF20262F, false);
            edge(40, 40, W - 80, 54, 12, 3);
            b.fill(40, 526, W - 80, 48, 12, 0xFF323A46, 0xFF20262F, false);
            edge(40, 526, W - 80, 48, 12, 3);
            b.fill(46, 582, 580, 280, 8, 0xFF1B2028, 0xFF11151A, false);
            b.outline(46, 582, 580, 280, 8, 2, 0xFF3C4655);
            title(58, 67, W - 116, 31, LIGHT, false);
            line(CardForm.typeLine(card), 58, 559, W - 116, 25, LIGHT, false);
            rules(66, 596, 540, creature ? 228 : 254, 0xFFE6EBF2);
            plate(832, 56, 14, 0xFF323A46, 0xFF1B2028, two, LIGHT);
            mark();
        }

        /** El del jugador: la foto asoma por su hueco, y donde no se pueda leer va una placa. */
        void own() {
            final Pixels px = b.pixels();
            if (card.frameHole != null) {
                b.fill(card.frameHole[0], card.frameHole[1], card.frameHole[2], card.frameHole[3], 0,
                        BLACK, BLACK, false);
                art();
                b.frame();
            } else {
                b.frame();
                if (b.picture() != null) {
                    art();
                }
            }
            title(58, 67, W - 116, 31, ink(px, 40, 40, W - 80, 54, 12), false);
            line(CardForm.typeLine(card), 58, 559, W - 116, 25, ink(px, 40, 526, W - 80, 48, 12), false);
            rules(66, 596, 540, creature ? 228 : 254, ink(px, 46, 582, 580, 280, 6));
            if (creature) {
                final String pt = CardForm.pt(card);
                final double w = Math.max(118, b.width(pt, 36, true) + 32);
                final int ink = ink(px, W - 36 - w, 832, w, 56, 14);
                b.text(pt, W - 36 - w / 2 - b.width(pt, 36, true) / 2, 873, 36, true, ink);
            }
            mark();
        }

        private int ink(final Pixels px, final double x, final double y, final double w, final double h, final double r) {
            final int ink = px == null ? 0 : inkOn(px, new double[] {x + 14, y + 12, w - 28, h - 24});
            if (ink != 0) {
                return ink;
            }
            b.fill(x, y, w, h, r, 0xF0E7E1CD, 0xF0E7E1CD, false);
            b.outline(x, y, w, h, r, 3, BLACK);
            return INK;
        }

        // ----- piezas

        private void bevel(final double x, final double y, final double w, final double h, final double t,
                           final boolean raised) {
            final int up = raised ? 0x70FFFFFF : 0x80000000;
            final int down = raised ? 0x80000000 : 0x70FFFFFF;
            b.fill(x, y, w, t, 0, up, up, false);
            b.fill(x, y, t, h, 0, up, up, false);
            b.fill(x, y + h - t, w, t, 0, down, down, false);
            b.fill(x + w - t, y, t, h, 0, down, down, false);
        }

        /** Un filo del color de la carta; con dos, uno a cada lado. */
        private void edge(final double x, final double y, final double w, final double h, final double r,
                          final double t) {
            final int c = mix(one, 0xFFFFFFFF, 0.12);
            b.outline(x, y, w, h, r, t, c);
            if (two != one) {
                final int d = mix(two, 0xFFFFFFFF, 0.12);
                b.fill(x + w / 2, y - t / 2, w / 2 - r, t, 0, c, d, true);
                b.fill(x + w / 2, y + h - t / 2, w / 2 - r, t, 0, c, d, true);
                b.fill(x + w - t / 2, y + r, t, h - 2 * r, 0, d, d, false);
            }
        }

        private void art() {
            final double[] h = hole(card);
            final double[] size = b.picture();
            if (size != null) {
                b.picture(CardPicture.region(card, size[0], size[1]), h);
                return;
            }
            // Sin foto: su color y el dibujo de su tipo, como en el marco de siempre.
            final int tint = 0xFF000000 | TypeIcons.colourOf(colours.getColor(), true);
            b.fill(h[0], h[1], h[2], h[3], 0, mix(0xFF1B212A, tint, 0.34), 0xFF12161C, false);
            final String path = rules == null ? null : TypeIcons.pathFor(rules.getType());
            if (path != null) {
                // En la foto entera, por encima de lo escrito.
                final double tall = Math.min(h[3], 500);
                b.icon(path, h[0] + h[2] / 2, h[1] + tall / 2 + (h[3] > 700 ? 60 : 0), Math.min(tall, h[2]) * 0.52,
                        alpha(tint, 0.85));
            }
        }

        private void shadowed(final String s, final double x, final double y, final double size, final int ink) {
            b.text(s, x + 2, y + 2, size, true, 0xB0000000);
            b.text(s, x, y, size, true, ink);
        }

        /** El nombre a la izquierda y el coste a la derecha, centrados en {@code middle}. */
        private void title(final double x, final double middle, final double w, final double size, final int ink,
                           final boolean shadow) {
            final double pip = size * 1.12;
            double right = x + w;
            final List<String> cost = CardForm.costSymbols(card);
            for (int i = cost.size() - 1; i >= 0; i--) {
                final ManaSymbols.Cell cell = ManaSymbols.enabled() ? ManaSymbols.cell(cost.get(i)) : null;
                if (cell != null) {
                    right -= pip;
                    if (shadow) {
                        b.fill(right + 1, middle - pip / 2 + 3, pip, pip, pip / 2, 0x90000000, 0x90000000, false);
                    }
                    b.symbol(cell, right, middle - pip / 2, pip);
                } else {
                    right -= b.width(cost.get(i), size * 0.85, true);
                    b.text(cost.get(i), right, middle + size * 0.3, size * 0.85, true, ink);
                }
                right -= 3;
            }
            line(card.cardName(), x, middle + size * 0.35, right - 12 - x, size, ink, shadow);
        }

        /** Una linea, con la letra mas pequenya si no cabe. */
        private void line(final String s, final double x, final double baseline, final double room, final double from,
                          final int ink, final boolean shadow) {
            double size = from;
            while (size > 13 && b.width(s, size, true) > room) {
                size--;
            }
            final double at = rtl(s) ? x + room - b.width(s, size, true) : x;
            if (shadow) {
                shadowed(s, at, baseline, size, ink);
            } else {
                b.text(s, at, baseline, size, true, ink);
            }
        }

        private void plate(final double y, final double h, final double r, final int from, final int to, final int edge,
                           final int ink) {
            if (!creature) {
                return;
            }
            final String pt = CardForm.pt(card);
            final double w = Math.max(118, b.width(pt, 36, true) + 40);
            b.fill(W - 36 - w, y, w, h, r, from, to, false);
            b.outline(W - 36 - w, y, w, h, r, 3, edge);
            b.text(pt, W - 36 - w / 2 - b.width(pt, 36, true) / 2, y + h / 2 + 13, 36, true, ink);
        }

        private void mark() {
            if (card.frame.equals(OWN)) {
                b.text(NeoText.get("custom.mark"), 47, 920, 17, false, 0xE0000000);
            }
            b.text(NeoText.get("custom.mark"), 46, 919, 17, false, 0xFFC9CED6);
        }

        /** El texto, con la letra tan grande como quepa. */
        private void rules(final double x, final double y, final double w, final double h, final int ink) {
            for (double size = 28; size >= 12; size--) {
                final List<Line> lines = wrap(card.rulesText(), w, size);
                double tall = 0;
                for (final Line l : lines) {
                    tall += size * (l.last ? 1.75 : 1.3);
                }
                if (tall - size * 0.45 > h && size > 12) {
                    continue;
                }
                double at = y;
                for (final Line l : lines) {
                    write(l, x, at + size * 0.98, w, size, ink);
                    at += size * (l.last ? 1.75 : 1.3);
                }
                return;
            }
        }

        // ----- partir el texto en lineas

        /** Lo que no se puede separar: una palabra, un simbolo con sus dos puntos. */
        private final class Word {
            private final List<ManaSymbols.Piece> pieces = new ArrayList<>();
            private boolean space;
            private double width;
        }

        private final class Line {
            private final List<Word> words = new ArrayList<>();
            private boolean rtl;
            private boolean last;
            private double width;
        }

        private List<Line> wrap(final List<String> paragraphs, final double w, final double size) {
            final double gap = b.width("n n", size, false) - b.width("nn", size, false);
            final List<Line> out = new ArrayList<>();
            for (final String p : paragraphs) {
                Line line = new Line();
                line.rtl = rtl(p);
                out.add(line);
                for (final Word word : words(p, size)) {
                    final double room = line.words.isEmpty() ? 0 : word.space ? gap : 0;
                    if (!line.words.isEmpty() && line.width + room + word.width > w) {
                        final Line next = new Line();
                        next.rtl = line.rtl;
                        out.add(next);
                        line = next;
                    } else {
                        line.width += room;
                    }
                    line.words.add(word);
                    line.width += word.width;
                }
                line.last = true;
            }
            return out;
        }

        private List<Word> words(final String paragraph, final double size) {
            final List<Word> out = new ArrayList<>();
            Word now = null;
            boolean space = false;
            final List<ManaSymbols.Piece> pieces = ManaSymbols.enabled() ? ManaSymbols.split(paragraph)
                    : List.of(ManaSymbols.plain(paragraph));
            for (final ManaSymbols.Piece p : pieces) {
                if (p.symbol != null) {
                    if (now == null) {
                        now = begin(out, space);
                        space = false;
                    }
                    now.pieces.add(p);
                    now.width += size * 1.05;
                    continue;
                }
                final StringBuilder run = new StringBuilder();
                for (int i = 0; i < p.text.length(); i++) {
                    final char c = p.text.charAt(i);
                    final boolean blank = Character.isWhitespace(c) && c != '\u00a0' && c != '\u202f';
                    // El chino y el japones no llevan espacios: se parte entre dos letras cualesquiera,
                    // menos delante de un punto o de lo que cierra.
                    if (blank || wide(c) && !closes(c)) {
                        now = flush(out, now, run, space, size);
                        space = blank || now == null && space;
                        now = null;
                    }
                    if (!blank) {
                        if (now == null && run.length() == 0) {
                            now = begin(out, space);
                            space = false;
                        }
                        run.append(c);
                    }
                }
                now = flush(out, now, run, space, size);
            }
            return out;
        }

        private Word begin(final List<Word> out, final boolean space) {
            final Word w = new Word();
            w.space = space;
            out.add(w);
            return w;
        }

        private Word flush(final List<Word> out, final Word now, final StringBuilder run, final boolean space,
                           final double size) {
            if (run.length() == 0) {
                return now;
            }
            final Word w = now == null ? begin(out, space) : now;
            w.pieces.add(ManaSymbols.plain(run.toString()));
            w.width += b.width(run.toString(), size, false);
            run.setLength(0);
            return w;
        }

        private void write(final Line l, final double x, final double baseline, final double w, final double size,
                           final int ink) {
            final double gap = b.width("n n", size, false) - b.width("nn", size, false);
            if (!l.rtl) {
                double at = x;
                for (int i = 0; i < l.words.size(); i++) {
                    at += i > 0 && l.words.get(i).space ? gap : 0;
                    at = word(l.words.get(i), at, baseline, size, ink, false);
                }
                return;
            }
            // En arabe la linea empieza por la derecha; lo que lleve en ingles dentro, seguido y del derecho.
            double at = x + w;
            for (int i = 0; i < l.words.size(); ) {
                int end = i + 1;
                double wide = l.words.get(i).width;
                if (!rtl(textOf(l.words.get(i)))) {
                    while (end < l.words.size() && latin(textOf(l.words.get(end))) && latin(textOf(l.words.get(i)))) {
                        wide += (l.words.get(end).space ? gap : 0) + l.words.get(end).width;
                        end++;
                    }
                }
                at -= (i > 0 && l.words.get(i).space ? gap : 0) + wide;
                double from = at;
                for (int k = i; k < end; k++) {
                    from += k > i && l.words.get(k).space ? gap : 0;
                    from = word(l.words.get(k), from, baseline, size, ink, rtl(textOf(l.words.get(k))) || end == i + 1);
                }
                i = end;
            }
        }

        private double word(final Word word, final double x, final double baseline, final double size, final int ink,
                            final boolean backwards) {
            double at = x;
            for (int i = 0; i < word.pieces.size(); i++) {
                final ManaSymbols.Piece p = word.pieces.get(backwards ? word.pieces.size() - 1 - i : i);
                if (p.symbol != null) {
                    b.symbol(p.symbol, at, baseline - size * 0.86, size * 1.05);
                    at += size * 1.05;
                } else {
                    b.text(p.text, at, baseline, size, false, ink);
                    at += b.width(p.text, size, false);
                }
            }
            return at;
        }

        private static String textOf(final Word w) {
            final StringBuilder sb = new StringBuilder();
            for (final ManaSymbols.Piece p : w.pieces) {
                sb.append(p.symbol == null ? p.text : "");
            }
            return sb.toString();
        }
    }

    private static boolean rtl(final String s) {
        for (int i = 0; i < s.length(); i++) {
            final byte d = Character.getDirectionality(s.charAt(i));
            if (d == Character.DIRECTIONALITY_RIGHT_TO_LEFT || d == Character.DIRECTIONALITY_RIGHT_TO_LEFT_ARABIC) {
                return true;
            }
        }
        return false;
    }

    private static boolean latin(final String s) {
        return !s.isEmpty() && Character.getDirectionality(s.charAt(0)) == Character.DIRECTIONALITY_LEFT_TO_RIGHT;
    }

    /** Las letras que ocupan un cuadrado (chino, japones); el coreano si separa con espacios. */
    private static boolean wide(final char c) {
        return c >= 0x2E80 && c <= 0x9FFF || c >= 0xF900 && c <= 0xFAFF || c >= 0xFF00 && c <= 0xFFEF;
    }

    private static boolean closes(final char c) {
        return "、。，．：；！？）」』】〉》ー々ぁぃぅぇぉっゃゅょァィゥェォッャュョ・％".indexOf(c) >= 0;
    }
}
