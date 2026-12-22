package forge.neo.fx;

/**
 * <b>De que esta hecho algo</b> en un dibujo ({@link Relief}): cinco colores, de
 * la sombra mas honda al brillo, y como responde a la luz.
 *
 * <p>Es la mitad del estandar de dibujo de NeoForge (la otra es que la luz viene
 * SIEMPRE de arriba a la izquierda): lo que se dibuja no lleva colores sueltos,
 * lleva materiales. Asi una espada de una reliquia, la del mapa y la que cae en
 * una entrada son el mismo acero. Si hace falta uno nuevo se anyade aqui.
 */
public final class Mat {

    enum Grain { NONE, BRUSHED, WOOD, STONE, LEATHER, PAPER, FUR, SCALE }

    /** De la sombra a la luz: a 0, 0.25, 0.5, 0.78 y 1. */
    final int[] ramp;
    /** El punto de luz: cuanto y como de cerrado. */
    final double shine;
    final double hard;
    final Grain grain;
    final double rough;
    /** Una piedra tallada: la luz la atraviesa y sale por el lado contrario. */
    final boolean gem;
    /** Da luz: aclara lo de alrededor. */
    final double glow;

    private Mat(final int[] ramp, final double shine, final double hard, final Grain grain, final double rough,
            final boolean gem, final double glow) {
        this.ramp = ramp;
        this.shine = shine;
        this.hard = hard;
        this.grain = grain;
        this.rough = rough;
        this.gem = gem;
        this.glow = glow;
    }

    private static Mat metal(final int a, final int b, final int c, final int d, final int e) {
        return new Mat(new int[] {a, b, c, d, e}, 0.85, 26, Grain.BRUSHED, 0.05, false, 0);
    }

    /** Un metal nuevo, de la sombra al brillo. */
    static Mat of(final int a, final int b, final int c, final int d, final int e) {
        return metal(a, b, c, d, e);
    }

    private static Mat matte(final Grain g, final double rough, final int a, final int b, final int c, final int d,
            final int e) {
        return new Mat(new int[] {a, b, c, d, e}, 0.12, 9, g, rough, false, 0);
    }

    // ------------------------------------------------------------------
    //  Metales
    // ------------------------------------------------------------------

    public static final Mat STEEL = metal(0xFF1B222C, 0xFF4A5768, 0xFF8796A8, 0xFFC9D5E2, 0xFFFFFFFF);
    public static final Mat IRON = metal(0xFF101319, 0xFF2A313B, 0xFF4E5967, 0xFF8694A5, 0xFFD6E0EA);
    public static final Mat GOLD = metal(0xFF3E2205, 0xFF8C5A12, 0xFFD79A2B, 0xFFFFD873, 0xFFFFFBE2);
    public static final Mat BRONZE = metal(0xFF2B1508, 0xFF6B3D1A, 0xFFAD6D34, 0xFFE4AC6C, 0xFFFFEBCB);
    public static final Mat SILVER = metal(0xFF2A3140, 0xFF66738A, 0xFFA9B7CB, 0xFFE4ECF7, 0xFFFFFFFF);
    public static final Mat SAPPHIRE_STEEL = metal(0xFF0B1E38, 0xFF1F5388, 0xFF4A9BE0, 0xFFA6DBFF, 0xFFFFFFFF);
    public static final Mat VIOLET_STEEL = metal(0xFF260D3C, 0xFF62308C, 0xFFB068DC, 0xFFE9BEFF, 0xFFFFFFFF);
    public static final Mat RED_STEEL = metal(0xFF30090A, 0xFF7C1F1D, 0xFFD0473A, 0xFFFF9E82, 0xFFFFF0E6);
    public static final Mat OBSIDIAN = metal(0xFF07060B, 0xFF16141F, 0xFF2B2839, 0xFF6C6588, 0xFFE6DFFF);

    // ------------------------------------------------------------------
    //  Lo demas
    // ------------------------------------------------------------------

    public static final Mat WOOD = matte(Grain.WOOD, 0.16, 0xFF221208, 0xFF4E2D14, 0xFF7F4E26, 0xFFB27D46, 0xFFE9C48E);
    public static final Mat DARK_WOOD = matte(Grain.WOOD, 0.14, 0xFF150B06, 0xFF30190C, 0xFF532F17, 0xFF835530, 0xFFC79A66);
    public static final Mat LEATHER = matte(Grain.LEATHER, 0.10, 0xFF1D0F0A, 0xFF47261A, 0xFF74432C, 0xFFA96E4B, 0xFFE3B28A);
    public static final Mat STONE = matte(Grain.STONE, 0.22, 0xFF1E2126, 0xFF434A54, 0xFF747E8B, 0xFFA9B3BF, 0xFFE2E8EF);
    public static final Mat DARK_STONE = matte(Grain.STONE, 0.20, 0xFF101217, 0xFF262B34, 0xFF454D59, 0xFF737E8D, 0xFFB4BFCC);
    public static final Mat SAND_STONE = matte(Grain.STONE, 0.16, 0xFF3A2816, 0xFF7A5C38, 0xFFB8935E, 0xFFE2C792, 0xFFFFF3D2);
    public static final Mat PARCHMENT = matte(Grain.PAPER, 0.10, 0xFF5B4326, 0xFFA5835A, 0xFFDCC096, 0xFFF4E3BF, 0xFFFFFBEC);
    public static final Mat BONE = matte(Grain.PAPER, 0.07, 0xFF3A3328, 0xFF857A63, 0xFFCDC2A6, 0xFFF1EAD6, 0xFFFFFFFF);
    public static final Mat CLOTH_RED = matte(Grain.LEATHER, 0.05, 0xFF2C0609, 0xFF6E1218, 0xFFB52A2A, 0xFFE8655A, 0xFFFFC2B2);
    public static final Mat CLOTH_BLUE = matte(Grain.LEATHER, 0.05, 0xFF0A1530, 0xFF1C3A72, 0xFF3464AE, 0xFF76A4E2, 0xFFCFE4FF);
    public static final Mat CLOTH_VIOLET = matte(Grain.LEATHER, 0.05, 0xFF180A2C, 0xFF3F1F6A, 0xFF6C3CA6, 0xFFA880DA, 0xFFE8D6FF);
    public static final Mat CLOTH_DARK = matte(Grain.LEATHER, 0.05, 0xFF0B0D13, 0xFF1D222D, 0xFF343C4B, 0xFF5E6A7E, 0xFFA7B4C8);
    public static final Mat CLOTH_WHITE = matte(Grain.LEATHER, 0.04, 0xFF3C4354, 0xFF8892A8, 0xFFC9D1E0, 0xFFF2F5FB, 0xFFFFFFFF);
    public static final Mat LEAF = matte(Grain.LEATHER, 0.08, 0xFF0B2410, 0xFF1E5426, 0xFF3F8E3C, 0xFF86CB62, 0xFFE0FFC0);
    public static final Mat GOBLIN = matte(Grain.LEATHER, 0.10, 0xFF16230A, 0xFF3C5C18, 0xFF6F9A2E, 0xFFAED45C, 0xFFEFFFC0);
    public static final Mat HIDE = matte(Grain.FUR, 0.18, 0xFF1C0E08, 0xFF452415, 0xFF764226, 0xFFAF7248, 0xFFE6B78A);
    public static final Mat SCALES_GREEN = matte(Grain.SCALE, 0.16, 0xFF0A1D12, 0xFF1F4C2B, 0xFF3F8050, 0xFF82C287, 0xFFDDFFD4);
    public static final Mat CHITIN = new Mat(new int[] {0xFF1B0A24, 0xFF4A1E5E, 0xFF84409C, 0xFFCB8BDA, 0xFFFFE6FF},
            0.7, 18, Grain.SCALE, 0.08, false, 0);
    public static final Mat ROT = matte(Grain.LEATHER, 0.14, 0xFF141B10, 0xFF36472A, 0xFF667F4C, 0xFFA3BC7F, 0xFFE4F2C6);
    public static final Mat FLESH = matte(Grain.LEATHER, 0.06, 0xFF3A150F, 0xFF84402E, 0xFFC97F5E, 0xFFF1BC97, 0xFFFFEBD9);
    public static final Mat IVORY = new Mat(new int[] {0xFF4B4030, 0xFF9C8D70, 0xFFDFD2B4, 0xFFFAF4E3, 0xFFFFFFFF},
            0.5, 22, Grain.NONE, 0, false, 0);
    public static final Mat INK = matte(Grain.NONE, 0, 0xFF05060A, 0xFF0D1017, 0xFF171C26, 0xFF2C3443, 0xFF56637A);

    // ------------------------------------------------------------------
    //  Piedras preciosas y luz
    // ------------------------------------------------------------------

    private static Mat jewel(final int a, final int b, final int c, final int d, final int e) {
        return new Mat(new int[] {a, b, c, d, e}, 1.0, 44, Grain.NONE, 0, true, 0.35);
    }

    public static final Mat RUBY = jewel(0xFF2F0308, 0xFF8A0D1C, 0xFFDC2A38, 0xFFFF8B80, 0xFFFFFFFF);
    public static final Mat SAPPHIRE = jewel(0xFF04143A, 0xFF10479E, 0xFF2E8DF0, 0xFF93D6FF, 0xFFFFFFFF);
    public static final Mat EMERALD = jewel(0xFF03250F, 0xFF0B6A30, 0xFF25B65A, 0xFF8FF2A4, 0xFFFFFFFF);
    public static final Mat AMETHYST = jewel(0xFF1D0538, 0xFF56189A, 0xFFA044E8, 0xFFE3A8FF, 0xFFFFFFFF);
    public static final Mat TOPAZ = jewel(0xFF3E1A02, 0xFFA2560A, 0xFFF3A126, 0xFFFFE48A, 0xFFFFFFFF);
    public static final Mat DIAMOND = jewel(0xFF33465E, 0xFF7E9DBE, 0xFFC3DDF4, 0xFFF0FAFF, 0xFFFFFFFF);

    /** Cristal: casi transparente a la vista, con su brillo arriba a la izquierda. */
    public static final Mat GLASS = new Mat(new int[] {0xFF2A3A4C, 0xFF3C5268, 0xFF557089, 0xFFA8C4DA, 0xFFFFFFFF},
            1.0, 30, Grain.NONE, 0, false, 0);
    public static final Mat GLASS_DARK = new Mat(new int[] {0xFF0B1118, 0xFF16212D, 0xFF24343F, 0xFF5E7F92, 0xFFFFFFFF},
            1.0, 30, Grain.NONE, 0, false, 0);

    /** Cristal azul claro, que deja pasar la luz (las alas de cristal). */
    public static final Mat ICE = new Mat(new int[] {0xFF17405E, 0xFF3F86B4, 0xFF82C6EA, 0xFFCFF0FF, 0xFFFFFFFF},
            1.0, 24, Grain.NONE, 0, true, 0.12);

    /** Mojado o esmaltado: la luz entra por arriba y sale por abajo, sin el tallado de una gema. */
    static Mat wet(final int a, final int b, final int c, final int d, final int e) {
        return new Mat(new int[] {a, b, c, d, e}, 1.0, 34, Grain.NONE, 0, true, 0);
    }

    private static Mat lit(final double glow, final int a, final int b, final int c, final int d, final int e) {
        return new Mat(new int[] {a, b, c, d, e}, 0, 1, Grain.NONE, 0, false, glow);
    }

    public static final Mat FIRE = lit(0.9, 0xFFB01E06, 0xFFE8501A, 0xFFFF9A2A, 0xFFFFD860, 0xFFFFFFE8);
    public static final Mat FIRE_BLUE = lit(0.9, 0xFF0A2E9C, 0xFF1C66E8, 0xFF4CA8FF, 0xFFA8E4FF, 0xFFFFFFFF);
    public static final Mat MAGIC = lit(0.9, 0xFF3A1496, 0xFF6E34E0, 0xFFA673FF, 0xFFDCC2FF, 0xFFFFFFFF);
    public static final Mat LIGHT = lit(0.9, 0xFFC78A1E, 0xFFF2BE4E, 0xFFFFE28E, 0xFFFFF6D2, 0xFFFFFFFF);
    public static final Mat VENOM = lit(0.8, 0xFF135A12, 0xFF3AA01E, 0xFF82E03A, 0xFFD2FF86, 0xFFFFFFF0);
    public static final Mat AQUA = lit(0.6, 0xFF0A4A74, 0xFF1F86BE, 0xFF55C2EE, 0xFFB4EEFF, 0xFFFFFFFF);

    /** El mismo material llevado hacia un color: la rareza de una reliquia, el color de una horda. */
    public Mat toward(final int argb, final double k) {
        final int[] out = new int[5];
        final double[] lum = {0.18, 0.45, 0.8, 1.15, 1.45};
        for (int i = 0; i < 5; i++) {
            final int rr = clamp(((argb >> 16) & 0xFF) * lum[i]);
            final int gg = clamp(((argb >> 8) & 0xFF) * lum[i]);
            final int bb = clamp((argb & 0xFF) * lum[i]);
            out[i] = 0xFF000000 | (Plate.mix(ramp[i], 0xFF000000 | rr << 16 | gg << 8 | bb, i == 4 ? k * 0.3 : k)
                    & 0x00FFFFFF);
        }
        return new Mat(out, shine, hard, grain, rough, gem, glow);
    }

    private static int clamp(final double v) {
        return v > 255 ? 255 : (int) v;
    }

    /** El color a esa altura de la escala (0 sombra, 1 brillo). */
    int at(final double tone) {
        final double t = tone < 0 ? 0 : tone > 1 ? 1 : tone;
        if (t < 0.25) {
            return Plate.mix(ramp[0], ramp[1], t / 0.25);
        }
        if (t < 0.5) {
            return Plate.mix(ramp[1], ramp[2], (t - 0.25) / 0.25);
        }
        if (t < 0.78) {
            return Plate.mix(ramp[2], ramp[3], (t - 0.5) / 0.28);
        }
        return Plate.mix(ramp[3], ramp[4], (t - 0.78) / 0.22);
    }

    /** Lo que la veta mueve la luz en ese punto (en unidades del dibujo). */
    double grainAt(final double x, final double y) {
        switch (grain) {
            case BRUSHED:
                return rough * (Mask.noise(x * 0.25, y * 2.6, 11) - 0.5);
            case WOOD: {
                final double wave = Mask.noise(x * 0.10, y * 0.05, 23) * 9;
                final double ring = Math.sin((x + wave) * 1.35) * 0.5;
                return rough * (ring + Mask.noise(x * 1.8, y * 0.16, 29) - 0.5);
            }
            case STONE:
                return rough * (Mask.fbm(x * 0.16, y * 0.16, 41, 4) - 0.5) * 2;
            case LEATHER:
                return rough * (Mask.fbm(x * 0.30, y * 0.30, 53, 3) - 0.5) * 2;
            case PAPER:
                return rough * (Mask.fbm(x * 0.10, y * 0.10, 67, 4) - 0.5) * 2;
            case FUR:
                return rough * (Mask.noise(x * 1.3 + Mask.noise(x * 0.2, y * 0.2, 5) * 3, y * 0.32, 71) - 0.5) * 1.6;
            case SCALE: {
                final double row = Math.floor(y / 5.0);
                final double sx = x / 5.6 + (((long) row) % 2 == 0 ? 0 : 0.5);
                final double fx = sx - Math.floor(sx) - 0.5;
                final double fy = y / 5.0 - row;
                return rough * (0.55 - Math.hypot(fx * 1.5, fy) * 0.9);
            }
            default:
                return 0;
        }
    }
}
