package forge.neo.match;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * <b>La puesta en escena de la entrada de un comandante</b>, en numeros y para
 * las dos interfaces: donde esta la carta en cada instante, cuanto se oscurece
 * la mesa, cuando sale el nombre, y las piezas que lleva cualquier comandante
 * ({@link SignatureMotion}) por debajo de su firma si tiene una.
 *
 * <p>Pedida por Ana el 18-10-2026 (<i>"algo epico ... que no sean
 * particulas"</i>) y rehecha el 22-12-2026. La cuenta:
 * <ol>
 *   <li><b>Cae</b> ({@link #SLAM_AT}): la carta viene de cerca y se planta en el
 *       centro de un golpe, con su onda y el abanico de luz abriendose detras.</li>
 *   <li><b>Se luce</b>: avanza muy despacio, le cruza un brillo y sale el nombre.
 *       Detras, <b>la corona de sus colores</b> ({@link Element}): plumas de luz,
 *       hielo, fuego morado, llamas u hojas, y mezcladas si tiene varios. Quien
 *       lleva una firma con algo grande que mirar, no la lleva: seria taparlo.</li>
 *   <li><b>Vuela</b> ({@link #FLY_AT}): se echa atras, y va a su sitio en arco,
 *       inclinada y con su estela.</li>
 *   <li><b>Se posa</b> ({@link #LAND_AT}): fogonazo, dos ondas a ras de mesa, polvo
 *       y unas piezas de su color.</li>
 * </ol>
 *
 * <p>Las firmas cuentan con {@link #LAND_AT}: moverlo las descoloca.
 */
public final class EntranceStage implements SignatureMotion {

    /** Lo que dura entera (mas {@link CommanderSignature#EXTRA_SECONDS} si lleva firma). */
    public static final double DURATION = 1.8;
    /** Cuando se planta en el centro. */
    public static final double SLAM_AT = 0.17;
    /** Cuando sale volando. */
    public static final double FLY_AT = 0.95;
    /** Cuando se posa en su sitio. */
    public static final double LAND_AT = 1.32;

    /** Donde esta el centro de la escena, en altos de la mesa. */
    private static final double CENTRE = 0.46;
    /** Lo alta que es la carta grande, en altos de la mesa. */
    private static final double CARD = 0.6;
    /**
     * Y lo ancha como mucho, en anchos de la mesa. Solo manda en un movil de pie:
     * ahi 0,6 altos son la pantalla de lado a lado, y ni la corona ni los rayos se
     * veian (Discord, 25-12-2026). Tumbado y en un monitor no llega nunca.
     */
    private static final double CARD_WIDE = 0.54;
    /** Lo que ha crecido la carta cuando sale volando. */
    private static final double GROWN = 1.05;
    /** Hasta donde puede subir la carta si hay que apretarla: encima va la franja del rival. */
    private static final double TOP = 0.085;

    /**
     * Lo que oscurece la mesa desde el centro de la carta (0) hasta los bordes (1):
     * negro, y se multiplica por {@link #shade}. Sin unos bordes bien a oscuras, los
     * rayos lo llenan todo y la carta no destaca.
     */
    public static double vignette(final double r) {
        final double mid = 0.45;
        return r <= mid ? 0.24 + 0.38 * r / mid : 0.62 + 0.32 * Math.min(1, (r - mid) / (1 - mid));
    }

    private static final int CROWN = 14;
    private static final int TRAIL = 5;
    private static final int DEBRIS = 8;

    // Donde empieza cada grupo de piezas.
    private static final int RAYS_A = 0;
    private static final int RAYS_B = 1;
    private static final int HALO = 2;
    private static final int SLAM_LIGHT = 3;
    private static final int SLAM_RING = 4;
    private static final int COMET = 5;
    private static final int LAND_LIGHT = 6;
    private static final int LAND_RING = 7;
    private static final int LAND_RING_2 = 8;
    private static final int PUFFS = 9;
    private static final int EXTRAS = 13;

    private final double width;
    private final double height;
    /** {@link #CENTRE} y {@link #CARD}, o lo que quepa. */
    private final double centre;
    private final double card;
    private final boolean signed;
    private final boolean crowned;
    private final boolean mixed;
    private final SignatureSprite[] sprites;
    private final double[] dice;

    // ---- La pose de lo demas: la deja {@link #pose}. ----

    public double cardX;
    public double cardY;
    /** 1 = la carta grande ({@link #cardHeight}). */
    public double cardScale;
    /** Grados, en el sentido del reloj. */
    public double cardTilt;
    public double cardAlpha;
    /** Lo que se oscurece la mesa, de 0 a 1. */
    public double shade;
    /** Lo abierta que esta la banda del nombre, y lo que se ve. */
    public double bandOpen;
    public double bandAlpha;
    public double nameAlpha;
    public double nameScale;
    /** Por donde va el brillo que cruza la carta: 0 aun fuera, 1 ya fuera por el otro lado. */
    public double gloss;
    public double glossAlpha;

    private double flightDx;
    private double flightDy;

    /**
     * @param signature la suya, o NONE: con firma no hay piezas sueltas, y la
     *                  corona solo si la firma es menuda ({@link CommanderSignature#crowned})
     */
    public EntranceStage(final double width, final double height, final List<Element> colors, final CommanderSignature signature) {
        this(width, height, colors, signature, height, 0);
    }

    /**
     * @param free hasta donde se ve, desde arriba: en un movil la mano va por delante y
     *             tapa lo de abajo. La carta y su nombre se colocan enteros por encima.
     * @param band lo alta que es la banda del nombre
     */
    public EntranceStage(final double width, final double height, final List<Element> colors, final CommanderSignature signature,
            final double free, final double band) {
        this.width = width;
        this.height = height;
        final double floor = (free - band) / height - 0.014;
        final double most = Math.min(CARD, CARD_WIDE * width * 7 / 5 / height);
        final boolean fits = band <= 0 || floor >= CENTRE + most / 2 * GROWN;
        this.card = fits ? most : Math.min(most, Math.max(0.3, (floor - TOP) / GROWN));
        this.centre = fits ? CENTRE : floor - card / 2 * GROWN;
        this.signed = signature != CommanderSignature.NONE;
        this.crowned = signature.crowned();
        final List<Element> es = colors.isEmpty() ? List.of(Element.GOLD) : colors;
        final int first = es.get(0).rgb;
        final List<SignatureSprite> s = new ArrayList<>();
        // Dos abanicos. Con un solo color, uno encendido y otro hondo; con varios, el
        // mismo dos veces, y cada haz de uno: mezclados, el rojo se comia al verde.
        mixed = es.size() > 1;
        if (mixed) {
            final int[] all = new int[es.size()];
            for (int i = 0; i < all.length; i++) {
                all[i] = es.get(i).beam;
            }
            s.add(SignatureSprite.RAYS.in(all));
            s.add(SignatureSprite.RAYS.in(all));
        } else {
            s.add(SignatureSprite.RAYS.in(es.get(0).deep));
            s.add(SignatureSprite.RAYS.in(first));
        }
        s.add(SignatureSprite.AURA.in(es.get(es.size() - 1).rgb));
        s.add(SignatureSprite.AURA.in(Element.GOLD.rgb));
        s.add(SignatureSprite.SHOCK.in(Element.GOLD.rgb));
        s.add(comet(es.get(0)));
        s.add(SignatureSprite.AURA.in(Element.GOLD.rgb));
        s.add(SignatureSprite.SHOCK.in(Element.GOLD.rgb));
        s.add(SignatureSprite.SHOCK.in(first));
        for (int i = 0; i < EXTRAS - PUFFS; i++) {
            s.add(SignatureSprite.DUST);
        }
        if (crowned) {
            for (int i = 0; i < CROWN; i++) {
                // Igual por los dos lados, desde arriba: un escudo, no una ruleta.
                s.add(crown(es.get(Math.min(i, CROWN - i) % es.size())));
            }
        }
        if (!signed) {
            for (int i = 0; i < TRAIL; i++) {
                s.add(crumb(es.get(i % es.size())));
            }
            for (int i = 0; i < DEBRIS; i++) {
                s.add(crumb(es.get(i % es.size())));
            }
        }
        sprites = s.toArray(new SignatureSprite[0]);
        dice = new double[sprites.length];
        final Random random = new Random(41);
        for (int i = 0; i < dice.length; i++) {
            dice[i] = random.nextDouble();
        }
    }

    private static SignatureSprite crown(final Element e) {
        switch (e) {
            case LIGHT: return SignatureSprite.FEATHER_WHITE;
            case WATER: return SignatureSprite.SHARD;
            case SMOKE: return SignatureSprite.FLAME_PURPLE;
            case FIRE: return SignatureSprite.FLAME;
            case NATURE: return SignatureSprite.LEAF_GREEN;
            default: return SignatureSprite.SHARD_GOLD;
        }
    }

    private static SignatureSprite comet(final Element e) {
        switch (e) {
            case LIGHT: return SignatureSprite.EMBER_W;
            case WATER: return SignatureSprite.EMBER_U;
            case SMOKE: return SignatureSprite.EMBER_B;
            case FIRE: return SignatureSprite.EMBER_R;
            case NATURE: return SignatureSprite.EMBER_G;
            default: return SignatureSprite.SPARK_GOLD;
        }
    }

    private static SignatureSprite crumb(final Element e) {
        switch (e) {
            case LIGHT: return SignatureSprite.FEATHER_WHITE;
            case WATER: return SignatureSprite.WATER_DROP;
            case SMOKE: return SignatureSprite.EMBER_B;
            case FIRE: return SignatureSprite.EMBER_R;
            case NATURE: return SignatureSprite.LEAF_GREEN;
            default: return SignatureSprite.SPARK_GOLD;
        }
    }

    private static double in(final double from, final double to, final double t) {
        return SignatureMotion.clamp01((t - from) / (to - from));
    }

    private static double smooth(final double p) {
        return p * p * (3 - 2 * p);
    }

    /** Lo alta que es la carta grande. */
    public double cardHeight() {
        return height * card;
    }

    /** Donde empieza la banda del nombre: justo debajo de la carta, que su fuerza y su resistencia se lean. */
    public double bandTop() {
        return height * (centre + card / 2 * GROWN + 0.006);
    }

    /** Pasa de largo y vuelve. */
    private static double overshoot(final double p) {
        final double q = p - 1;
        return 1 + 2.3 * q * q * q + 1.3 * q * q;
    }

    /**
     * Donde esta todo lo que no son piezas en el instante {@code t}.
     *
     * @param slotX su sitio en la mesa (NaN si no se sabe: se apaga en el centro)
     * @param slotH lo alto de su sitio; {@code slotW}, lo ancho
     */
    public void pose(final double t, final double slotX, final double slotY, final double slotW, final double slotH) {
        final double cx = width / 2;
        final double cy = height * centre;
        final double bigH = height * card;
        cardX = cx;
        cardY = cy;
        cardTilt = 0;
        cardAlpha = 1;
        final boolean home = !Double.isNaN(slotX) && slotH > 0;
        if (t < SLAM_AT) {
            final double p = SignatureMotion.clamp01(t / SLAM_AT);
            final double e = p * p * p;
            cardScale = 1.75 - 0.75 * e;
            cardTilt = -7 * (1 - e);
            cardY = cy - height * 0.05 * (1 - e);
            cardAlpha = smooth(in(0, 0.5, p));
        } else {
            final double p = in(SLAM_AT, SLAM_AT + 0.24, t);
            // El golpe: se comprime y vuelve. Y despues avanza, casi sin notarse.
            cardScale = 1 - 0.05 * Math.sin(Math.PI * p) * (1 - p) + (GROWN - 1) * smooth(in(0.30, FLY_AT, t));
        }
        if (t > FLY_AT) {
            if (home) {
                fly(t, cx, cy, bigH, slotX, slotY, slotW, slotH);
            } else {
                cardAlpha = 1 - in(FLY_AT, FLY_AT + 0.3, t);
            }
        }
        shade = smooth(in(0, 0.15, t)) * (1 - smooth(in(1.02, 1.42, t)));
        bandOpen = SignatureMotion.easeOutCubic(in(0.22, 0.46, t));
        bandAlpha = in(0.22, 0.32, t) * (1 - in(0.84, 0.97, t));
        nameAlpha = in(0.27, 0.42, t) * (1 - in(0.82, 0.95, t));
        nameScale = 1.07 - 0.07 * SignatureMotion.easeOutCubic(in(0.27, 0.55, t));
        gloss = in(0.40, 0.80, t);
        glossAlpha = gloss <= 0 || gloss >= 1 ? 0 : Math.min(1, 5 * Math.min(gloss, 1 - gloss));
    }

    private void fly(final double t, final double cx, final double cy, final double bigH, final double slotX, final double slotY,
            final double slotW, final double slotH) {
        final double target = Math.min(slotW / (bigH * 5 / 7), slotH / bigH);
        // Primero se echa atras un poco, como quien coge impulso.
        final double back = Math.sin(Math.PI * in(FLY_AT, FLY_AT + 0.11, t));
        final double p = in(FLY_AT + 0.05, LAND_AT, t);
        final double e = p * p * (0.35 + 0.65 * p);
        final double dx = slotX - cx;
        final double dy = slotY - cy;
        // En arco: sale hacia arriba y cae sobre su sitio.
        final double arc = Math.min(height * 0.16, 0.22 * Math.hypot(dx, dy)) * 4 * e * (1 - e);
        cardX = cx + dx * e - dx * 0.03 * back;
        cardY = cy + dy * e - arc - dy * 0.03 * back;
        cardScale = (GROWN + 0.05 * back) * Math.pow(target / GROWN, e);
        final double lean = Math.max(-1, Math.min(1, dx / (width * 0.25)));
        cardTilt = (dx == 0 ? 0 : 11 * lean) * Math.sin(Math.PI * Math.pow(p, 1.4));
        cardAlpha = t < LAND_AT ? 1 : 1 - in(LAND_AT, LAND_AT + 0.08, t);
        // Hacia donde va, para la estela: la derivada, que la curva es de grado bajo.
        final double q = Math.max(0, p - 0.04);
        final double e0 = q * q * (0.35 + 0.65 * q);
        final double arc0 = Math.min(height * 0.16, 0.22 * Math.hypot(dx, dy)) * 4 * e0 * (1 - e0);
        flightDx = dx * (e - e0);
        flightDy = dy * (e - e0) - (arc - arc0);
    }

    /**
     * Las piezas de la firma en este escenario, despues de {@link #pose}: van con
     * la carta mientras esta en el centro; cuando vuela, lo que quede de ellas cae
     * donde estaba, no detras de ella.
     */
    public void signature(final SignatureMotion motion, final double t, final double duration, final double slotX, final double slotY,
            final double slotH, final double[] out) {
        final boolean flying = t >= FLY_AT;
        final double h = height * card * (flying ? 1 : Math.min(1.08, cardScale));
        motion.frame(t, duration, flying ? width / 2 : cardX, flying ? height * centre : cardY, h * 5 / 7, h, LAND_AT, slotX, slotY, slotH, out);
    }

    /** Lo que dura con esa firma. */
    public static double seconds(final CommanderSignature signature) {
        return DURATION + (signature == CommanderSignature.NONE ? 0 : CommanderSignature.EXTRA_SECONDS);
    }

    // ------------------------------------------------------------------
    //  Las piezas
    // ------------------------------------------------------------------

    @Override
    public int count() {
        return sprites.length;
    }

    @Override
    public SignatureSprite sprite(final int i) {
        return sprites[i];
    }

    @Override
    public boolean big(final int i) {
        return i <= COMET;
    }

    @Override
    public boolean inFront(final int i) {
        return i >= LAND_LIGHT && (i < EXTRAS || i >= EXTRAS + CROWN + TRAIL || crowned && forward(i - EXTRAS));
    }

    /**
     * Las piezas en el instante {@code t}, que ya tiene que haber pasado por
     * {@link #pose}. De la carta solo mira lo que dejo {@code pose}; el sitio, si.
     */
    @Override
    public void frame(final double t, final double duration, final double x, final double y, final double cardW,
            final double cardH, final double landAt, final double slotX, final double slotY, final double slotH,
            final double[] out) {
        final double cx = width / 2;
        final double cy = height * centre;
        final double h = height * card;
        for (int i = 0; i < sprites.length; i++) {
            SignatureMotion.hide(out, i);
        }
        backdrop(t, cx, cy, h, out);
        if (crowned) {
            crown(t, cx, cy, h, out);
        }
        if (!Double.isNaN(slotX) && slotH > 0) {
            flight(t, h, out);
            landing(t - LAND_AT, slotX, slotY, slotH, out);
        }
    }

    private void backdrop(final double t, final double cx, final double cy, final double h, final double[] out) {
        final double open = SignatureMotion.easeOutCubic(in(SLAM_AT - 0.03, SLAM_AT + 0.42, t));
        // Con firma, el fondo se aparta: lo que se mira es la firma.
        final double on = in(SLAM_AT - 0.03, SLAM_AT + 0.14, t) * (1 - smooth(in(0.90, 1.22, t))) * (signed ? 0.72 : 1);
        final double reach = 1.02 * Math.hypot(width, height);
        if (on > 0) {
            SignatureMotion.putCentered(out, RAYS_A, cx, cy, 24 * t, reach * (0.35 + 0.65 * open), 1, 0.74 * on);
            // El segundo, por los huecos del primero: con varios colores va con el, que no se crucen.
            SignatureMotion.putCentered(out, RAYS_B, cx, cy, mixed ? 16.4 + 19 * t : 11 - 16 * t, reach * 0.74 * (0.30 + 0.70 * open), 1,
                    (mixed ? 0.62 : 0.50) * on);
            SignatureMotion.putCentered(out, HALO, cx, cy, 0, h * (1.62 + 0.05 * Math.sin(7 * t)), 0.92, 0.85 * on);
        }
        final double u = t - SLAM_AT;
        if (u > 0 && u < 0.5) {
            final double e = SignatureMotion.easeOutCubic(u / 0.5);
            SignatureMotion.putCentered(out, SLAM_LIGHT, cx, cy, 0, h * (1.3 + 1.0 * e), 0.9, SignatureMotion.clamp01(1 - u / 0.34));
            SignatureMotion.putCentered(out, SLAM_RING, cx, cy, 0, h * (0.95 + 1.75 * e), 0.86, 0.95 * (1 - u / 0.5));
        }
    }

    /** Las tres de la corona que pasan por DELANTE del marco: las de abajo, que detras del rotulo no se veian. */
    private static final int FRONT_FROM = 6;
    private static final int FRONT_TO = 8;
    /** Donde nacen (en altos de carta desde su centro), hacia donde miran y lo largas que son. Ni el nombre, ni el coste, ni la fuerza. */
    private static final double[][] FRONT = {{-0.335, 0.37, -34, 0.40}, {0.345, 0.05, 50, 0.31}, {-0.345, -0.20, -58, 0.29}};

    private static boolean forward(final int i) {
        return i >= FRONT_FROM && i <= FRONT_TO;
    }

    /**
     * La corona: catorce piezas alrededor de la carta, con el pie escondido
     * detras de ella, menos tres que le pasan por delante. Se abre de golpe al
     * plantarse, respira, y se apaga cuando la carta sale volando.
     */
    private void crown(final double t, final double cx, final double cy, final double h, final double[] out) {
        for (int i = 0; i < CROWN; i++) {
            // De arriba hacia los dos lados: se abre como una cola, no como un reloj.
            final double from = SLAM_AT + 0.02 + 0.016 * Math.min(i, CROWN - i);
            final double p = in(from, from + 0.26, t);
            final double gone = in(0.86 + 0.05 * dice[EXTRAS + i], 1.04, t);
            if (p <= 0 || gone >= 1) {
                continue;
            }
            final SignatureSprite s = sprites[EXTRAS + i];
            final double grow = overshoot(p);
            final double die = dice[EXTRAS + (i + 5) % CROWN];
            // Desiguales: catorce iguales a la misma distancia son un girasol.
            final double a = Math.PI * 2 * (i + 0.7 * (die - 0.5)) / CROWN + 0.10 * (t - 0.3);
            final double sway = Math.sin(3.4 * t + 1.9 * i);
            final double rx = 0.335 * h;
            final double ry = 0.455 * h;
            final double r = (0.55 + 0.45 * grow) + 0.55 * gone * gone;
            final double px = cx + Math.sin(a) * rx * r;
            final double py = cy - Math.cos(a) * ry * r;
            // Mira hacia fuera, segun la elipse y no segun el centro.
            final double rot = Math.toDegrees(Math.atan2(Math.sin(a) / rx, Math.cos(a) / ry)) + 3.5 * sway + 60 * gone * (dice[EXTRAS + i] - 0.5);
            final double long0 = (0.24 + 0.19 * dice[EXTRAS + i]) * (1 + 0.22 * Math.cos(a)) * size(s);
            final double alive = s.travel == SignatureSprite.Travel.FLAME ? 1 + 0.08 * Math.sin(21 * t + 2.3 * i) : 1;
            if (forward(i)) {
                final double[] f = FRONT[i - FRONT_FROM];
                SignatureMotion.put(out, EXTRAS + i, cx + f[0] * h, cy + f[1] * h, f[2] + 5 * sway, h * f[3] * size(s) * grow * alive * (1 - 0.35 * gone),
                        (f[0] < 0 ? -1 : 1) * wide(s), SignatureMotion.clamp01(p * 3) * (1 - gone));
                continue;
            }
            SignatureMotion.put(out, EXTRAS + i, px, py, rot, h * long0 * grow * alive * (1 - 0.35 * gone), (i % 3 == 0 ? -1 : 1) * wide(s),
                    SignatureMotion.clamp01(p * 3) * (1 - gone));
        }
    }

    /** Lo larga que va en la corona cada pieza: una pluma mas que una hoja. */
    private static double size(final SignatureSprite s) {
        return s == SignatureSprite.FEATHER_WHITE ? 1.12 : s == SignatureSprite.LEAF_GREEN ? 0.95
                : s.travel == SignatureSprite.Travel.FLAME ? 1.15 : 1.08;
    }

    private static double wide(final SignatureSprite s) {
        return s == SignatureSprite.FEATHER_WHITE ? 1.15 : 1;
    }

    private void flight(final double t, final double h, final double[] out) {
        final double on = in(FLY_AT + 0.08, FLY_AT + 0.18, t) * (1 - in(LAND_AT - 0.02, LAND_AT + 0.10, t));
        final double cardH = h * cardScale;
        if (on > 0 && t < LAND_AT + 0.10 && Math.hypot(flightDx, flightDy) > 0.01) {
            final double rot = Math.toDegrees(Math.atan2(flightDx, -flightDy));
            final double rad = Math.toRadians(rot);
            final double len = cardH * 1.3 + h * 0.35;
            // La cabeza, detras de la carta: lo que se ve es la cola.
            final double tip = cardH * 0.12;
            SignatureMotion.put(out, COMET, cardX - Math.sin(rad) * (len - tip), cardY + Math.cos(rad) * (len - tip), rot, len,
                    3.2 * cardH / len, 0.9 * on);
        }
        if (signed) {
            return;
        }
        for (int i = 0; i < TRAIL; i++) {
            final int k = EXTRAS + CROWN + i;
            final double born = FLY_AT + 0.16 + 0.036 * i;
            final double u = (t - born) / 0.42;
            if (u <= 0 || u >= 1) {
                trailX[i] = Double.NaN;
                continue;
            }
            if (Double.isNaN(trailX[i])) {
                trailX[i] = cardX + (dice[k] - 0.5) * cardH * 0.5;
                trailY[i] = cardY + (dice[(k + 3) % dice.length] - 0.5) * cardH * 0.6;
                trailTo[i] = Math.toDegrees(Math.atan2(flightDx, -flightDy));
            }
            final SignatureSprite.Travel how = sprites[k].travel;
            final double rot = how == SignatureSprite.Travel.TUMBLE ? 360 * dice[k] + 220 * u
                    : how == SignatureSprite.Travel.DROP ? trailTo[i] + 180 : trailTo[i];
            SignatureMotion.putCentered(out, k, trailX[i], trailY[i] + h * 0.10 * u * u, rot, h * 0.15 * (1 - 0.5 * u), 1,
                    Math.min(1, 6 * u) * (1 - u));
        }
    }

    /** Donde se solto cada pieza de la estela: se queda ahi, no persigue a la carta. */
    private final double[] trailX = {Double.NaN, Double.NaN, Double.NaN, Double.NaN, Double.NaN};
    private final double[] trailY = new double[TRAIL];
    private final double[] trailTo = new double[TRAIL];

    private void landing(final double u, final double sx, final double sy, final double sh, final double[] out) {
        if (u <= 0 || u >= 0.5) {
            return;
        }
        final double sw = sh * 5 / 7;
        final double floor = sy + sh * 0.42;
        final double e = SignatureMotion.easeOutCubic(SignatureMotion.clamp01(u / 0.46));
        SignatureMotion.putCentered(out, LAND_LIGHT, sx, sy, 0, sh * (1.6 + 1.3 * e), 0.9, SignatureMotion.clamp01(1 - u / 0.40));
        SignatureMotion.putCentered(out, LAND_RING, sx, floor, 0, sw * (0.40 + 1.10 * e), 3.1, 1 - u / 0.5);
        final double v = u - 0.07;
        if (v > 0) {
            final double e2 = SignatureMotion.easeOutCubic(SignatureMotion.clamp01(v / 0.42));
            SignatureMotion.putCentered(out, LAND_RING_2, sx, floor, 0, sw * (0.28 + 0.80 * e2), 3.1, 0.9 * SignatureMotion.clamp01(1 - v / 0.42));
        }
        for (int i = 0; i < EXTRAS - PUFFS; i++) {
            final double side = i % 2 == 0 ? -1 : 1;
            final double far = (i < 2 ? 0.55 : 0.95) + 0.2 * dice[PUFFS + i];
            SignatureMotion.putCentered(out, PUFFS + i, sx + side * sw * (0.45 + far * e), floor - sh * 0.10 * e, 360 * dice[PUFFS + i] + side * 50 * u,
                    sh * (0.30 + 0.45 * e), 1, 0.7 * (1 - u / 0.5) * SignatureMotion.clamp01(u / 0.04));
        }
        if (signed) {
            return;
        }
        for (int i = 0; i < DEBRIS; i++) {
            final int k = EXTRAS + CROWN + TRAIL + i;
            final double a = Math.toRadians(-72 + 144 * (i + 0.2 + 0.6 * dice[k]) / DEBRIS);
            final double speed = sh * (2.2 + 1.8 * dice[(k + 5) % dice.length]);
            final double gone = (1 - Math.exp(-3.2 * u)) / 3.2;
            final double left = Math.exp(-3.2 * u);
            final double dx = Math.sin(a) * speed;
            final double dy = -Math.cos(a) * speed;
            final double fall = sh * 5;
            final double px = sx + Math.sin(a) * sw * 0.4 + dx * gone;
            final double py = floor - sh * 0.1 + dy * gone + fall * u * u / 2;
            final SignatureSprite.Travel how = sprites[k].travel;
            final double ahead = Math.toDegrees(Math.atan2(dx * left, -(dy * left + fall * u)));
            final double rot = how == SignatureSprite.Travel.TUMBLE ? 360 * dice[k] + (i % 2 == 0 ? 300 : -300) * u
                    : how == SignatureSprite.Travel.DROP ? ahead + 180 : ahead;
            SignatureMotion.putCentered(out, k, px, py, rot, sh * (0.36 + 0.14 * dice[k]) * (1 - 0.6 * u), 1, SignatureMotion.clamp01(2.2 * (1 - u / 0.48)));
        }
    }
}
