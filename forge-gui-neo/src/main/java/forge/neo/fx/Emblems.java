package forge.neo.fx;

import static forge.neo.fx.Shapes.arc;
import static forge.neo.fx.Shapes.circle;
import static forge.neo.fx.Shapes.gear;
import static forge.neo.fx.Shapes.leaf;
import static forge.neo.fx.Shapes.line;
import static forge.neo.fx.Shapes.oval;
import static forge.neo.fx.Shapes.ovalRing;
import static forge.neo.fx.Shapes.poly;
import static forge.neo.fx.Shapes.rect;
import static forge.neo.fx.Shapes.ring;
import static forge.neo.fx.Shapes.round;
import static forge.neo.fx.Shapes.star;

import java.util.Locale;

/**
 * <b>Los emblemas</b>: lo que llevan pintado las reliquias de Ascenso, las cartas
 * de la Horda y las de Rogue Commander, que no existen en Magic y no tienen
 * ilustracion que bajar. Dibujados con {@link Relief}, el estandar del 22-12-2026.
 *
 * <p>Cada funcion dibuja <b>un objeto</b> con los materiales que le pasa un
 * {@link Style}: el metal que manda es el de la rareza (acero, acero azul, oro,
 * violeta), y lo que brilla, su acento. Asi dos reliquias con el mismo objeto no
 * se ven iguales y la rareza se sigue leyendo de lejos.
 *
 * <p>Para anyadir uno: una funcion aqui, su nombre en {@link #draw} y en
 * {@code RelicEmblem.Motif}. Lo que no se conoce sale como el sigilo.
 */
public final class Emblems {

    private Emblems() {
    }

    // ==================================================================
    //  Los materiales de cada uno
    // ==================================================================

    /** De que se hace un emblema. */
    public static final class Style {
        /** El que manda: dice la rareza. */
        final Mat metal;
        /** El segundo metal: aros, cantoneras, remates. */
        final Mat trim;
        final Mat gem;
        final Mat cloth;
        /** Lo que da luz: llamas, almas, runas. */
        final Mat light;
        /** El resplandor de detras (ARGB). */
        final int halo;

        Style(final Mat metal, final Mat trim, final Mat gem, final Mat cloth, final Mat light, final int halo) {
            this.metal = metal;
            this.trim = trim;
            this.gem = gem;
            this.cloth = cloth;
            this.light = light;
            this.halo = halo;
        }

        public int halo() {
            return halo;
        }

        Style with(final Accent a) {
            return a == null ? this : new Style(metal, a.trim == null ? trim : a.trim, a.gem, a.cloth, a.light, halo);
        }
    }

    /** De que va: lo que cambia de una reliquia a otra con el mismo objeto. */
    public enum Accent {
        FIRE(Mat.TOPAZ, Mat.CLOTH_RED, Mat.FIRE),
        ICE(Mat.SAPPHIRE, Mat.CLOTH_BLUE, Mat.AQUA),
        DEATH(Mat.AMETHYST, Mat.CLOTH_DARK, Mat.VENOM),
        NATURE(Mat.EMERALD, Mat.LEAF, Mat.VENOM),
        LIGHT(Mat.DIAMOND, Mat.CLOTH_WHITE, Mat.LIGHT),
        BLOOD(Mat.RUBY, Mat.CLOTH_RED, Mat.FIRE),
        ARCANE(Mat.AMETHYST, Mat.CLOTH_VIOLET, Mat.MAGIC),
        /** Con los remates de oro, sea de la rareza que sea. */
        GILDED(Mat.TOPAZ, Mat.CLOTH_RED, Mat.LIGHT, Mat.GOLD);

        final Mat gem;
        final Mat cloth;
        final Mat light;
        /** El segundo metal, o null: el de la rareza. */
        final Mat trim;

        Accent(final Mat gem, final Mat cloth, final Mat light) {
            this(gem, cloth, light, null);
        }

        Accent(final Mat gem, final Mat cloth, final Mat light, final Mat trim) {
            this.gem = gem;
            this.cloth = cloth;
            this.light = light;
            this.trim = trim;
        }
    }

    private static final Style COMMON =
            new Style(Mat.STEEL, Mat.BRONZE, Mat.DIAMOND, Mat.CLOTH_DARK, Mat.LIGHT, 0x4A8EA0B8);
    private static final Style RARE =
            new Style(Mat.SAPPHIRE_STEEL, Mat.SILVER, Mat.SAPPHIRE, Mat.CLOTH_BLUE, Mat.FIRE_BLUE, 0x664A9BE0);
    private static final Style BOSS =
            new Style(Mat.GOLD, Mat.BRONZE, Mat.RUBY, Mat.CLOTH_RED, Mat.FIRE, 0x66E0A63C);
    private static final Style LEGENDARY =
            new Style(Mat.VIOLET_STEEL, Mat.GOLD, Mat.AMETHYST, Mat.CLOTH_VIOLET, Mat.MAGIC, 0x70C071E8);
    private static final Style RED =
            new Style(Mat.RED_STEEL, Mat.IRON, Mat.RUBY, Mat.CLOTH_RED, Mat.FIRE, 0x66D9534F);

    /**
     * El de ese tono.
     *
     * @param tone una rareza de reliquia ({@code COMMON, RARE, BOSS, LEGENDARY}) o un
     *             tono de Rogue ({@code STEEL, BLUE, GOLD, VIOLET, RED})
     */
    public static Style style(final String tone, final Accent accent) {
        final Style s;
        switch (tone == null ? "" : tone.toUpperCase(Locale.ROOT)) {
            case "RARE":
            case "BLUE":
                s = RARE;
                break;
            case "BOSS":
            case "GOLD":
                s = BOSS;
                break;
            case "LEGENDARY":
            case "VIOLET":
                s = LEGENDARY;
                break;
            case "RED":
                s = RED;
                break;
            default:
                s = COMMON;
        }
        return s.with(accent);
    }

    /** El de una horda: su metal es del color de su marco. */
    public static Style horde(final int frame) {
        final int rgb = frame & 0x00FFFFFF;
        return new Style(Mat.STEEL.toward(0xFF000000 | rgb, 0.35), Mat.BRONZE, Mat.RUBY, Mat.CLOTH_RED, Mat.FIRE,
                0x70000000 | rgb);
    }

    // ==================================================================
    //  La lista
    // ==================================================================

    /** El dibujo de ese motivo ({@code RelicEmblem.Motif}); el sigilo si no se conoce. */
    public static Relief draw(final String motif, final Style s) {
        switch (motif) {
            case "CROWN": return crown(s);
            case "HEART": return heart(s);
            case "HOURGLASS": return hourglass(s);
            case "GAUNTLET": return gauntlet(s);
            case "GEM": return gem(s);
            case "BANNER": return banner(s, false);
            case "TARGET": return banner(s, true);
            case "FANG": return fang(s);
            case "CHALICE": return chalice(s);
            case "RING": return fingerRing(s);
            case "COIN": return coin(s);
            case "MAP": return map(s);
            case "COMPASS": return compass(s);
            case "SHIELD": return shield(s);
            case "SUN": return sun(s);
            case "COIL": return coil(s);
            case "MASK": return mask(s);
            case "BOOK": return book(s);
            case "WINGS": return wings(s);
            case "TOTEM": return totem(s);
            case "EYE": return eye(s);
            case "ANVIL": return anvil(s);
            case "BLADE": return blade(s);
            case "IDOL": return idol(s);
            case "SEAL": return seal(s);
            case "FLAME": return flame(s);
            case "ARROW": return arrow(s);
            case "BOOT": return boot(s);
            case "CLOAK": return cloak(s);
            case "SCROLL": return scroll(s);
            case "FONT": return font(s);
            case "HORN": return horn(s);
            case "DIE": return die(s);
            case "LANTERN": return lantern(s);
            case "GEAR": return gears(s);
            case "SKULL": return skull(s);
            case "WARD": return ward(s);
            case "GOBLIN": return goblin(s);
            case "BULL": return bull(s);
            case "SWORDS": return swords(s);
            case "CLAWS": return claws(s);
            case "TRACK": return track(s);
            case "SLIVER": return sliver(s);
            case "KRAKEN": return kraken(s);
            case "KEY": return key(s);
            case "QUILL": return quill(s);
            case "LAUREL": return laurel(s);
            case "MIRROR": return mirror(s);
            case "LENS": return lens(s);
            case "WHETSTONE": return whetstone(s);
            case "STANDARD": return standard(s);
            case "TORCH": return torch(s);
            case "CENSER": return censer(s);
            case "SHELL": return shell(s);
            case "URN": return urn(s);
            case "FLINT": return flint(s);
            case "PAULDRON": return pauldron(s);
            case "CROOK": return crook(s);
            case "BUCKLER": return buckler(s);
            case "SIGNUM": return signum(s);
            case "MOUND": return mound(s);
            case "CANDLE": return candles(s);
            case "BELL": return bell(s);
            case "RATTLE": return rattle(s);
            case "ZOMBIE": return zombie(s);
            case "PHYREXIAN": return phyrexian(s);
            case "PEAK": return peak(s);
            case "AMULET": return amulet(s);
            case "CUP": return cup(s);
            case "SUNSHIELD": return sunShield(s);
            default: return sigil(s);
        }
    }

    // ==================================================================
    //  Piezas que se repiten
    // ==================================================================

    /** Una espada en vertical, la punta en (0,-48) y el pomo en (0,46). */
    static Relief sword(final Mat blade, final Mat guard, final Mat grip, final Mat gem) {
        final Relief d = new Relief();
        d.fill("M0,-49 L6.5,-39 L5.2,18 L-5.2,18 L-6.5,-39 Z", blade).chisel().high(1.25);
        d.cut("M0,-34 L0,12", 1.6);
        d.line("M0,22 L0,40", 6.4, grip);
        d.cut("M-3,26 L3,24 M-3,31 L3,29 M-3,36 L3,34", 1.1);
        d.fill("M-20,15 C-13,20 13,20 20,15 C23,18 21,24 17,24 C8,22 -8,22 -17,24 C-21,24 -23,18 -20,15 Z", guard).bevel(4);
        d.fill(circle(0, 43.5, 5.6), guard);
        d.fill(circle(0, 19.6, 3.4), gem);
        return d;
    }

    /** Una llama con su corazon. Mide unos 80 de alto, con la base en y = 40. */
    private static void fire(final Relief d, final Mat light, final double k, final double dx, final double dy) {
        d.fill("M0,40 C-22,40 -32,24 -28,6 C-26,-6 -18,-10 -17,-22 C-10,-18 -8,-11 -8,-5 C-2,-14 4,-28 -2,-44 "
                + "C16,-34 22,-16 21,-4 C24,-7 25,-11 25,-15 C31,-4 32,10 28,20 C23,33 13,40 0,40 Z", light)
                .tone(-0.14).size(k, k).move(dx, dy);
        d.fill("M1,38 C-12,38 -19,27 -15,14 C-12,5 -5,4 -4,-8 C5,-2 9,6 9,13 C12,11 13,8 13,5 C18,13 18,24 13,31 "
                + "C10,36 6,38 1,38 Z", light).tone(0.16).glow(0).bare().size(k, k).move(dx, dy);
    }

    private static void rivets(final Relief d, final Mat m, final double r, final double... at) {
        for (int i = 0; i < at.length; i += 2) {
            d.fill(circle(at[i], at[i + 1], r), m).outline(0.6).shadow(0.6);
        }
    }

    /** Una pluma de ala: de la base a la punta. */
    private static void plume(final Relief d, final Mat m, final double x, final double y, final double len,
            final double wide, final double deg, final double tone) {
        d.fill(leaf(x, y, len, wide, deg), m).bevel(3.4).high(0.8).tone(tone).outline(0.75);
        final double a = Math.toRadians(deg);
        d.cut(line(x + Math.sin(a) * len * 0.15, y - Math.cos(a) * len * 0.15,
                x + Math.sin(a) * len * 0.82, y - Math.cos(a) * len * 0.82), 0.7).fade(0.7);
    }

    // ==================================================================
    //  Los objetos
    // ==================================================================

    private static Relief crown(final Style s) {
        final Relief d = new Relief();
        d.fill(poly(-31, 16, -30, -10, -17, 6, -7, -20, 0, 2, 7, -20, 17, 6, 30, -10, 31, 16), s.metal).tone(-0.30);
        d.fill("M-39,24 L-46,-16 L-26,3 L-15,-30 L0,-3 L15,-30 L26,3 L46,-16 L39,24 Q0,38 -39,24 Z", s.metal).bevel(9);
        d.fill("M-41,16 Q0,31 41,16 L39,33 Q0,49 -39,33 Z", s.trim).flat();
        d.cut("M-40,20 Q0,35 40,20 M-39,29.5 Q0,45 39,29.5", 0.9);
        d.fill("M0,3 L5.5,12 L0,21 L-5.5,12 Z", s.gem).chisel();
        d.fill(oval(0, 32.6, 6.4, 5), s.gem).bevel(5);
        d.fill(oval(-21, 28.6, 4, 3.6), s.metal).bevel(4);
        d.mirror();
        for (final double[] c : new double[][] {{-15, -32, 5.2}, {-46, -18, 4.6}}) {
            d.fill(circle(c[0], c[1], c[2]), s.trim);
            d.mirror();
        }
        return d;
    }

    private static Relief heart(final Style s) {
        final Relief d = new Relief();
        final String h = "M0,42 C-15,27 -46,9 -46,-13 C-46,-35 -16,-43 0,-20 C16,-43 46,-35 46,-13 C46,9 15,27 0,42 Z";
        if (s.light == Mat.FIRE) {
            for (final double[] f : new double[][] {{-30, -22, 24, 7, -20}, {-14, -26, 28, 7, -6}, {4, -20, 30, 8, 4},
                {20, -26, 26, 7, 10}, {34, -20, 20, 6, 24}}) {
                d.fill(leaf(f[0], f[1], f[2], f[3], f[4]), s.light);
            }
        }
        d.fill(h, s.metal).bevel(6);
        d.fill(h, s.gem).size(0.76, 0.76).move(0, 0.5).chisel().high(1.2);
        d.cut("M0,-14.5 L0,30 M-33,-8 L0,6 L33,-8 M-22,-24 L0,6 L22,-24", 0.7).fade(0.55);
        d.fill("M-46,-16 C-44,-20 -38,-20 -34,-14 L-38,-9 C-42,-9 -46,-11 -46,-16 Z", s.trim);
        d.mirror();
        d.fill("M-5,43 L-4,30 L0,26 L4,30 L5,43 Q0,47 -5,43 Z", s.trim).bevel(3);
        d.fill("M-7,-22 L0,-10 L7,-22 L4,-28 L-4,-28 Z", s.trim).bevel(3);
        return d;
    }

    private static Relief hourglass(final Style s) {
        final Relief d = new Relief();
        d.line("M-27,-32 L-27,32", 5, s.trim);
        d.mirror();
        d.fill("M-22,-33 L22,-33 C22,-14 5,-8 4,0 C5,8 22,14 22,33 L-22,33 C-22,14 -5,8 -4,0 C-5,-8 -22,-14 -22,-33 Z",
                Mat.GLASS).bevel(9);
        d.fill("M-15.5,-19 Q0,-15 15.5,-19 C12,-10 3,-6 2,0 L-2,0 C-3,-6 -12,-10 -15.5,-19 Z", s.light).glow(0.35);
        d.line("M0,-2 L0,24", 1.7, s.light).glow(0).bare();
        d.fill("M-19,31 C-16,22 -6,16 0,13 C6,16 16,22 19,31 Z", s.light).glow(0.35);
        d.line("M-17,-27 C-17,-17 -9,-11 -7,-5", 2.4, Mat.LIGHT).fade(0.55).glow(0).bare().taper(0.2);
        d.line("M-16,27 C-16,18 -9,12 -7,6", 1.8, Mat.LIGHT).fade(0.4).glow(0).bare().taper(0.2);
        d.fill(round(-35, -44, 35, -33, 4), s.metal).bevel(5);
        d.fill(round(-35, 33, 35, 44, 4), s.metal).bevel(5);
        d.fill(oval(0, -38.5, 6, 4), s.gem).bevel(4);
        d.fill(oval(0, 38.5, 6, 4), s.gem).bevel(4);
        rivets(d, s.trim, 2.7, -27, -38.5, 27, -38.5, -27, 38.5, 27, 38.5);
        return d;
    }

    private static Relief gauntlet(final Style s) {
        final Relief d = new Relief();
        // El pulgar, por detras.
        d.fill("M-22,2 C-34,-2 -42,-12 -41,-20 C-38,-26 -31,-24 -28,-17 C-26,-11 -20,-9 -17,-6 Z", s.metal).bevel(6);
        d.cut("M-39,-13 L-30,-17 M-31,-3 L-24,-11", 1.1);
        final double[][] f = {{-15.5, -34, -7}, {-5, -42, -2}, {6, -41, 3}, {16.5, -32, 8}};
        for (final double[] g : f) {
            d.fill(round(g[0] - 5.4, g[1], g[0] + 5.4, 2, 5), s.metal).bevel(5);
            final double y = g[1];
            d.cut(line(g[0] - 5, y + 11, g[0], y + 14, g[0] + 5, y + 11), 1.2);
            d.cut(line(g[0] - 5, y + 21, g[0], y + 24, g[0] + 5, y + 21), 1.2);
        }
        d.fill("M-22,-7 Q0,-15 23,-7 L20,18 Q0,23 -19,18 Z", s.metal).bevel(8);
        d.fill("M-22,-9 Q0,-17 23,-9 L22,0 Q0,-7 -21,0 Z", s.trim).bevel(3);
        rivets(d, s.metal, 2.6, -15.5, -6.4, -5, -9, 6, -9, 16.5, -6.4);
        d.fill("M0,-2 L6,5 L0,13 L-6,5 Z", s.gem).chisel();
        d.fill("M-19,15 Q0,20 20,15 L30,42 Q0,49 -29,42 Z", s.metal).bevel(6);
        d.fill("M-27,35 Q0,42 28,35 L31,43 Q0,50 -30,43 Z", s.trim).bevel(3);
        d.cut("M-20,22 Q0,27 21,22 M-23,29 Q0,35 24,29", 1.1);
        return d;
    }

    /** Una gema tallada, faceta a faceta: cada cara mira a un sitio y lleva su tono. */
    private static Relief gem(final Style s) {
        final Relief d = new Relief();
        final Mat g = s.gem;
        d.fill(poly(-20, -42, 20, -42, 38, -14, 0, 45, -38, -14), g).outline(1.3).tone(-0.2);
        facet(d, g, 0.34, -20, -42, -10, -28, -38, -14);
        facet(d, g, 0.46, -20, -42, 20, -42, 10, -28, -10, -28);
        facet(d, g, 0.10, 20, -42, 38, -14, 10, -28);
        facet(d, g, 0.20, -10, -28, -20, -12, -38, -14);
        facet(d, g, 0.02, 10, -28, 38, -14, 20, -12);
        facet(d, g, 0.28, -10, -28, 10, -28, 20, -12, -20, -12);
        facet(d, g, -0.02, -38, -14, -20, -12, 0, 45);
        facet(d, g, 0.16, -20, -12, 0, -12, 0, 45);
        facet(d, g, -0.08, 0, -12, 20, -12, 0, 45);
        facet(d, g, -0.24, 20, -12, 38, -14, 0, 45);
        d.line("M-17,-39.5 L17,-39.5", 1.5, Mat.LIGHT).bare().glow(0).fade(0.8);
        d.line("M-20,-12.5 L20,-12.5", 1, Mat.LIGHT).bare().glow(0).fade(0.6);
        // Las cuatro garras del engaste.
        d.fill("M-46,-6 C-45,-16 -40,-20 -33,-20 L-31,-13 C-36,-12 -36,-8 -34,-2 L-14,26 L-18,31 Z", s.metal).bevel(3);
        d.mirror();
        d.fill("M-9,34 L0,26 L9,34 L5,46 Q0,50 -5,46 Z", s.metal).bevel(4);
        d.fill(star(-19, -29, 4, 9, 1.4, 0), Mat.LIGHT).bare().glow(0.3).fade(0.95);
        return d;
    }

    private static void facet(final Relief d, final Mat m, final double tone, final double... p) {
        d.fill(poly(p), m).flat().high(0.25).tone(tone).bare().glow(0);
        d.cut(poly(p), 0.55).fade(0.5);
    }

    /** @param target con una diana y el borde hecho jirones: la que provoca */
    private static Relief banner(final Style s, final boolean target) {
        final Relief d = new Relief();
        d.line("M-28,-38 L-28,47", 5, Mat.WOOD);
        final Relief.Part flag = d.fill(target ? "M-26,-39 C-10,-45 6,-33 22,-37 C32,-40 40,-40 48,-37 L38,-28 L46,-21 L37,-13 L45,-4 L36,1 L43,11 "
                + "C32,7 22,9 8,12 C-4,14 -14,5 -26,10 Z" : "M-26,-37 C-12,-44 2,-28 18,-34 C28,-38 36,-38 43,-35 C36,-22 34,-14 40,2 "
                + "C28,-2 20,2 8,5 C-4,8 -14,-2 -26,5 Z", s.cloth).bevel(5).high(0.8);
        // Los pliegues, con el tono: donde la tela se hunde, mas oscura.
        d.fill("M-10,-42 C-4,-36 -6,-10 -12,6 L-2,8 C2,-10 4,-26 2,-38 Z", s.cloth).tone(-0.16).bare().high(0.3).in(flag);
        d.fill("M20,-38 C26,-28 22,-12 20,4 L30,2 C32,-12 32,-26 30,-38 Z", s.cloth).tone(-0.14).bare().high(0.3).in(flag);
        if (target) {
            d.fill(circle(6, -14, 18), Mat.IVORY).bevel(2.4);
            d.fill(ring(6, -14, 13.6, 8.8), Mat.CLOTH_RED).tone(0.1).outline(0.7);
            d.fill(circle(6, -14, 4.6), Mat.CLOTH_RED).tone(0.1).outline(0.7);
        } else {
            d.line("M-26,-32 C-12,-39 2,-23 18,-29 C28,-33 36,-33 43,-30", 2.2, s.metal).bare().in(flag);
            d.line("M-26,0 C-14,-7 -4,3 8,0 C20,-3 28,-7 40,-3", 2.2, s.metal).bare().in(flag);
            d.fill(star(6, -15, 5, 10, 4.4, 4), s.metal).bevel(4);
        }
        d.fill("M-28,-50 L-23,-41 L-28,-34 L-33,-41 Z", s.metal).chisel();
        d.fill(round(-33, -36, -23, -31, 2), s.trim).bevel(2.5);
        d.fill(round(-32, 1, -24, 6, 2), s.trim).bevel(2.5);
        return d;
    }

    private static Relief fang(final Style s) {
        final Relief d = new Relief();
        d.line("M-32,-46 C-24,-36 -14,-32 -4,-30 M30,-46 C22,-36 12,-32 2,-30", 3.4, Mat.LEATHER);
        d.fill("M-17,-18 C-20,6 -12,30 14,46 C12,28 20,4 17,-18 Z", Mat.IVORY).bevel(15).high(1.1);
        d.cut("M-9,-10 C-10,8 -4,24 6,34 M9,-10 C9,4 8,14 8,22", 0.8).fade(0.5);
        d.fill("M-20,-27 Q0,-34 20,-27 L18,-9 L10,-14 L0,-6 L-10,-14 L-18,-9 Z", s.metal).bevel(5);
        d.fill(round(-21, -31, 21, -23, 4), s.trim).bevel(4);
        d.fill(circle(0, -18, 4.6), s.gem);
        d.fill(ring(0, -35, 7, 3.6), s.metal).bevel(2);
        return d;
    }

    private static Relief chalice(final Style s) {
        final Relief d = new Relief();
        d.fill("M-22,45 C-21,38 -8,36 -5,29 L5,29 C8,36 21,38 22,45 Q0,50 -22,45 Z", s.metal).bevel(6);
        d.fill("M-4,12 L4,12 L5,31 L-5,31 Z", s.metal).bevel(4);
        d.fill(oval(0, 20, 8.5, 5.4), s.trim).bevel(5);
        d.fill(oval(0, -34, 32, 9), s.metal).tone(-0.30).bevel(3);
        d.fill(oval(0, -32.5, 28, 6.6), s.light).glow(0.5);
        d.fill("M-32,-34 C-32,-3 -17,13 0,14 C17,13 32,-3 32,-34 C26,-24 -26,-24 -32,-34 Z", s.metal).bevel(13);
        d.fill("M-31.5,-24 Q0,-12 31.5,-24 L30,-15 Q0,-4 -30,-15 Z", s.trim).flat();
        d.fill(oval(0, -11.5, 5.6, 5), s.gem).bevel(5);
        d.fill(oval(-17, -14.5, 3.6, 3.6), s.gem).bevel(3);
        d.mirror();
        d.cut("M-20,2 C-14,8 -8,10 -4,11 M20,2 C14,8 8,10 4,11", 0.9);
        d.line("M-25,-17 C-23,-7 -18,1 -12,6", 2, Mat.LIGHT).bare().glow(0).fade(0.45).taper(0.2);
        return d;
    }

    private static Relief fingerRing(final Style s) {
        final Relief d = new Relief();
        final Mat m = s.metal == Mat.STEEL ? Mat.BRONZE : s.metal;
        final Mat t = s.metal == Mat.STEEL ? Mat.STEEL : s.trim;
        d.fill(ovalRing(0, 16, 30, 30, 20.5, 20.5), m).bevel(5).high(1.15);
        d.cut(arc(0, 16, 25.2, 60, 300), 1);
        for (int i = -2; i <= 2; i++) {
            if (i != 0) {
                d.fill(circle(Math.sin(i * 0.62 + Math.PI) * 25.2, 16 - Math.cos(i * 0.62 + Math.PI) * 25.2, 2.1), s.gem);
            }
        }
        d.fill("M-17,-8 L17,-8 L11,4 L-11,4 Z", t).bevel(3);
        d.fill(poly(-13, -40, 13, -40, 23, -26, 13, -9, -13, -9, -23, -26), s.gem).outline(1.2).tone(-0.05);
        facet(d, s.gem, 0.36, -13, -40, -7, -32, -23, -26);
        facet(d, s.gem, 0.44, -13, -40, 13, -40, 7, -32, -7, -32);
        facet(d, s.gem, 0.08, 13, -40, 23, -26, 7, -32);
        facet(d, s.gem, 0.24, -7, -32, 7, -32, 11, -25, 7, -18, -7, -18, -11, -25);
        facet(d, s.gem, -0.06, -23, -26, -11, -25, -7, -18, -13, -9);
        facet(d, s.gem, 0.10, -13, -9, -7, -18, 7, -18, 13, -9);
        facet(d, s.gem, -0.24, 13, -9, 7, -18, 11, -25, 23, -26);
        d.fill("M-25,-20 L-17,-26 L-13,-10 L-19,-6 Z", m).bevel(3);
        d.mirror();
        d.fill(star(-9, -33, 4, 8, 1.3, 0), Mat.LIGHT).bare().glow(0.3);
        return d;
    }

    private static Relief coin(final Style s) {
        final Relief d = new Relief();
        final Mat m = s.metal == Mat.STEEL ? Mat.BRONZE : s.metal;
        d.fill(circle(11, 9, 32), m).tone(-0.18).bevel(4);
        d.fill(ring(11, 9, 28, 25), m).tone(-0.18).bare();
        d.fill(circle(-6, -5, 37), m).bevel(4);
        for (int i = 0; i < 36; i++) {
            final double a = Math.toRadians(i * 10);
            d.cut(line(-6 + Math.sin(a) * 34, -5 - Math.cos(a) * 34, -6 + Math.sin(a) * 37, -5 - Math.cos(a) * 37), 0.9)
                    .fade(0.7);
        }
        d.fill(ring(-6, -5, 32, 28.6), m).bevel(1.8).outline(0.5);
        d.fill(star(-6, -5, 8, 22, 9, 0), m).chisel().high(1.3).outline(0.7);
        d.fill(circle(-6, -5, 6.6), s.gem);
        return d;
    }

    private static Relief map(final Style s) {
        final Relief d = new Relief();
        final Relief.Part paper = d.fill("M-41,-28 C-30,-34 -22,-24 -13,-29 C-4,-34 6,-36 15,-31 C24,-27 32,-34 42,-31 "
                + "C38,-18 44,-6 40,6 C37,16 43,24 39,33 C30,36 22,30 13,33 C3,37 -6,37 -15,32 C-24,28 -32,36 -41,33 "
                + "C-37,22 -44,10 -40,-2 C-37,-12 -44,-20 -41,-28 Z", Mat.PARCHMENT).bevel(4).high(0.7);
        d.fill("M-13,-29 C-4,-34 6,-36 15,-31 L13,33 C3,37 -6,37 -15,32 Z", Mat.PARCHMENT).tone(-0.13).bare().high(0.2)
                .in(paper);
        d.cut("M-13,-29 C-15,-8 -12,12 -15,32 M15,-31 C12,-10 16,12 13,33", 1).fade(0.7);
        // Montes, un rio y la ruta hasta la cruz.
        d.cut("M-34,-12 L-28,-21 L-23,-13 M-27,-9 L-21,-18 L-15,-9 M22,22 L27,14 L32,22", 1.5);
        d.line("M-35,24 C-26,18 -24,10 -14,12 C-4,14 -2,22 8,20", 2.2, Mat.CLOTH_BLUE).bare().tone(0.12);
        d.fill(circle(-30, 4, 3), Mat.CLOTH_RED).outline(0.5);
        d.line("M-23,3 L-18,1 M-13,-1 L-7,-2 M-2,-3 L4,-3 M9,-5 L14,-8", 2.6, Mat.CLOTH_RED).bare();
        d.line("M20,-20 L32,-8 M32,-20 L20,-8", 4.4, Mat.CLOTH_RED).outline(0.6);
        d.fill(circle(-30, 27, 6.4), s.metal).bevel(5);
        d.fill(star(-30, 27, 4, 5.6, 1.6, 0), s.trim).chisel().outline(0.4);
        return d;
    }

    private static Relief compass(final Style s) {
        final Relief d = new Relief();
        d.fill(ring(0, -43, 7, 3.6), s.trim).bevel(2);
        d.fill(round(-5, -40, 5, -31, 2), s.metal).bevel(3);
        d.fill(circle(0, 4, 40), s.metal).bevel(7);
        d.fill(circle(0, 4, 31), Mat.PARCHMENT).flat().high(0.8).tone(0.05).outline(1);
        for (int i = 0; i < 24; i++) {
            final double a = Math.toRadians(i * 15);
            final double in = i % 6 == 0 ? 24 : 27;
            d.cut(line(Math.sin(a) * in, 4 - Math.cos(a) * in, Math.sin(a) * 29.4, 4 - Math.cos(a) * 29.4),
                    i % 6 == 0 ? 1.6 : 0.8);
        }
        d.fill(star(0, 4, 4, 22, 5, 45), Mat.PARCHMENT).chisel().tone(-0.22).outline(0.4).shadow(0.3);
        d.fill(star(0, 4, 4, 24, 4.6, 0), s.trim).chisel().tone(-0.08).outline(0.5).shadow(0.4);
        d.fill(poly(0, -25, 5.4, 4, -5.4, 4), Mat.CLOTH_RED).turn(0).chisel().high(1.3);
        d.fill(poly(0, 33, 5.4, 4, -5.4, 4), Mat.STEEL).chisel();
        d.fill(circle(0, 4, 5), s.metal);
        d.fill(circle(0, 4, 2.4), s.gem);
        d.fill("M-22,-14 A30,30 0 0 1 14,-22 C2,-20 -12,-12 -18,2 Z", Mat.LIGHT).bare().glow(0).fade(0.20);
        return d;
    }

    private static final String HEATER = "M-36,-40 Q0,-48 36,-40 C38,-8 32,24 0,46 C-32,24 -38,-8 -36,-40 Z";

    private static Relief shield(final Style s) {
        final Relief d = new Relief();
        d.fill(HEATER, s.metal).bevel(6);
        final Relief.Part field = d.fill(HEATER, s.cloth).size(0.80, 0.80).bevel(9).high(0.7);
        d.fill(rect(-5.5, -40, 5.5, 44), s.trim).bevel(3).in(field).shadow(0.8);
        d.fill(rect(-34, -15, 34, -4), s.trim).bevel(3).in(field).shadow(0.8);
        d.fill(circle(0, -9.5, 11), s.metal).bevel(9);
        d.fill(circle(0, -9.5, 5.6), s.gem);
        rivets(d, s.trim, 2.3, -29, -36, 0, -40.5, 29, -36, -31.5, -8, 31.5, -8, -23, 18, 23, 18, 0, 39);
        return d;
    }

    /** El escudo que se rompe: el mismo, partido y con luz por la grieta. */
    private static Relief ward(final Style s) {
        final Relief d = new Relief();
        d.line("M6,-48 L-4,-22 L10,-10 L-7,8 L6,20 L-2,46", 9, s.light);
        d.fill("M-39,-40 Q-18,-46 0,-46 L-9,-21 L4,-10 L-12,8 L0,20 L-5,43 C-34,24 -41,-8 -39,-40 Z", s.metal).bevel(6);
        d.fill("M12,-46 Q26,-45 39,-40 C41,-8 34,24 2,46 L11,20 L-1,8 L16,-10 L3,-22 Z", s.metal).bevel(6);
        d.fill("M-32,-34 Q-20,-38 -8,-39 L-15,-20 L-3,-9 L-19,9 L-7,21 L-10,31 C-29,16 -34,-8 -32,-34 Z", s.cloth)
                .bevel(6).high(0.7);
        d.fill("M17,-39 Q25,-38 32,-34 C34,-8 28,16 9,33 L17,20 L6,8 L22,-9 L10,-22 Z", s.cloth).bevel(6).high(0.7);
        d.line("M6,-46 L-3,-22 L10,-10 L-6,8 L6,20 L-1,44", 2.6, s.light).bare();
        rivets(d, s.trim, 2.3, -33, -36, 33, -36, -35, -8, 35, -8, -24, 20, 25, 20);
        d.fill(poly(-20, -47, -14, -50, -12, -45), s.metal);
        d.fill(poly(22, 36, 29, 34, 27, 41), s.metal);
        return d;
    }

    private static Relief sun(final Style s) {
        final Relief d = new Relief();
        for (int i = 0; i < 8; i++) {
            d.fill(poly(-6.4, -22, 0, -48, 6.4, -22), s.metal).chisel().turn(i * 45);
        }
        for (int i = 0; i < 8; i++) {
            d.fill(leaf(0, -20, 19, 3.4, 0), s.light).turn(i * 45 + 22.5).glow(0.6);
        }
        d.fill(circle(0, 0, 25), s.metal).bevel(6);
        d.fill(circle(0, 0, 18), s.trim).bevel(3).tone(-0.08);
        for (int i = 0; i < 16; i++) {
            d.cut(line(0, -12.4, 0, -16.6), 1).turn(i * 22.5);
        }
        d.fill(circle(0, 0, 11), s.gem).bevel(11);
        return d;
    }

    /** La serpiente: el cuerpo en tres vueltas y la cabeza alzada. */
    private static Relief coil(final Style s) {
        final Relief d = new Relief();
        final Mat skin = s.gem == Mat.EMERALD ? Mat.SCALES_GREEN : Mat.SCALES_GREEN.toward(0xFF4A9BE0, 0.6);
        d.line("M30,44 C40,42 46,36 44,31", 5, skin).taper(0.35);
        d.line("M-34,28 C-34,42 34,44 34,28 C34,18 -30,18 -34,28 Z", 14, skin);
        d.line("M-27,14 C-27,26 27,28 27,14 C27,5 -23,5 -27,14 Z", 12.5, skin).tone(0.03);
        d.line("M-18,2 C-18,11 18,13 18,2 C18,-6 -13,-6 -18,2 Z", 11, skin).tone(0.05);
        d.line("M12,2 C22,-8 18,-20 6,-24", 11.5, skin).tone(0.06);
        d.fill("M10,-15 C0,-13 -13,-15 -20,-23 C-23,-28 -21,-34 -13,-36 C-2,-39 14,-38 17,-28 C18,-21 16,-16 10,-15 Z", skin)
                .bevel(9).tone(0.08);
        d.cut("M-20,-25 C-12,-21 -4,-21 2,-23", 1.3);
        d.line("M-20,-25 L-30,-23 M-30,-23 L-35,-27 M-30,-23 L-35,-19", 1.7, Mat.CLOTH_RED).bare();
        d.fill(oval(-5, -30, 3.6, 3), Mat.TOPAZ).outline(0.7);
        d.fill(oval(-5.4, -30, 0.9, 2.5), Mat.INK).bare();
        return d;
    }

    private static Relief shell(final Style s) {
        final Relief d = new Relief();
        final Mat m = Mat.BONE.toward(0xFFE89A7A, 0.32);
        d.fill("M-44,14 C-46,-18 -20,-42 10,-40 C34,-38 46,-20 44,0 C42,18 28,28 12,26 C22,34 34,34 44,30 "
                + "C34,46 2,50 -20,42 C-36,36 -43,28 -44,14 Z", m).bevel(16);
        d.cut("M-40,8 C-30,-4 -20,-8 -8,-6 M-38,-8 C-26,-16 -16,-16 -6,-10 M-28,-24 C-18,-26 -10,-22 -2,-14 M-12,-35 C-6,-32 0,-26 3,-17 "
                + "M10,-39 C12,-32 12,-26 10,-18 M30,-32 C28,-26 22,-20 16,-16 M43,-12 C36,-12 26,-12 19,-9 M-42,24 C-30,14 -20,8 -8,4", 1.3)
                .fade(0.7);
        d.line("M13,25 C-6,27 -16,10 -8,-4 C0,-18 22,-16 24,0 C25,12 10,16 5,7 C2,1 9,-5 13,0", 4.4, m).tone(0.12).taper(0.3);
        d.fill("M12,26 C22,34 34,34 44,30 C34,46 2,50 -20,42 C-4,42 10,38 12,26 Z", Mat.FLESH).bevel(5).tone(0.10);
        d.fill(circle(12, 37, 4.6), Mat.DIAMOND);
        return d;
    }

    private static Relief mask(final Style s) {
        final Relief d = new Relief();
        d.fill("M-30,-26 C-42,-32 -46,-42 -40,-49 C-38,-40 -28,-38 -18,-36 Z", Mat.IVORY).bevel(5);
        d.mirror();
        final Relief.Part face = d.fill("M0,-41 C18,-41 34,-36 35,-20 C36,2 28,20 16,33 C10,42 4,46 0,47 C-4,46 -10,42 -16,33 "
                + "C-28,20 -36,2 -35,-20 C-34,-36 -18,-41 0,-41 Z", s.metal).bevel(13);
        d.fill("M0,-41 L8,-40 L4,-6 L0,0 L-4,-6 L-8,-40 Z", s.cloth).bare().bevel(3).in(face);
        d.fill("M-36,4 L-16,12 L-13,18 L-30,14 Z", s.cloth).bare().bevel(2).in(face);
        d.mirror();
        d.fill("M-31,-20 L-7,-10 L-5,-3 L-30,-13 Z", s.metal).bevel(4).tone(0.05);
        d.mirror();
        d.hole("M-28,-11 C-20,-11 -11,-6 -8,-1 C-14,3 -24,1 -28,-11 Z");
        d.hole("M28,-11 C20,-11 11,-6 8,-1 C14,3 24,1 28,-11 Z");
        d.fill(circle(-17, -4.4, 2.3), s.light).bare();
        d.mirror();
        d.fill("M0,-6 L6,14 L0,18 L-6,14 Z", s.metal).bevel(4).tone(0.05);
        d.hole("M-18,21 C-8,25 8,25 18,21 C14,33 7,36 0,36 C-7,36 -14,33 -18,21 Z");
        d.fill(poly(-13, 23, -7, 24.6, -9.6, 33), Mat.IVORY).outline(0.5);
        d.mirror();
        d.fill(poly(-4.4, 25, 0, 25.2, -2, 30), Mat.IVORY).outline(0.5);
        d.mirror();
        return d;
    }

    private static Relief book(final Style s) {
        final Relief d = new Relief();
        d.fill("M-45,-26 L-45,33 C-30,29 -14,31 0,38 C14,31 30,29 45,33 L45,-26 C30,-30 14,-28 0,-21 C-14,-28 -30,-30 -45,-26 Z",
                s.cloth).bevel(4);
        for (int i = 0; i < 3; i++) {
            d.fill("M0,-20 C-12,-30 -28,-33 -41,-29 L-41,25 C-28,21 -12,24 0,33 Z", Mat.PARCHMENT).bevel(5).high(0.6)
                    .move(0, 2 - i * 1.6).outline(i == 2 ? 0.6 : 0.8);
            d.mirror();
        }
        d.fill("M0,-22 C-4,-26 -8,-28 -12,-29 L-12,21 C-8,23 -4,26 0,30 Z", Mat.PARCHMENT).tone(-0.20).bare().high(0.2);
        d.mirror();
        d.cut("M-35,-20 C-28,-22 -21,-20 -14,-17 M-35,4 C-28,2 -21,4 -14,7 M-35,11 C-28,9 -21,11 -14,14 M-35,18 C-28,16 -21,17 -14,20 "
                + "M14,-17 C21,-20 28,-22 35,-20 M14,-10 C21,-13 28,-15 35,-13 M14,-3 C21,-6 28,-8 35,-6 M14,14 C21,11 28,9 35,11", 1.4).fade(0.75);
        d.fill(star(-25, -8, 6, 8.4, 3.6, 0), s.light).glow(0.55).outline(0.4);
        d.fill(circle(25, 3.6, 5), s.light).glow(0.55).outline(0.4);
        d.fill("M3,-26 L10,-28 L11,44 L7,39 L3,45 Z", s.trim).bevel(2);
        d.fill(poly(-47, -30, -36, -32, -47, -18), s.metal).bevel(3);
        d.mirror();
        d.fill(poly(-47, 37, -36, 33, -47, 23), s.metal).bevel(3);
        d.mirror();
        return d;
    }

    private static Relief wings(final Style s) {
        final Relief d = new Relief();
        // Las raras (Glass Wings) son de cristal.
        final Mat feather = s.metal == Mat.SAPPHIRE_STEEL ? Mat.ICE : Mat.CLOTH_WHITE.toward(0xFF000000 | s.halo & 0xFFFFFF, 0.30);
        final Relief one = new Relief();
        // De abajo arriba: primero las largas, y las cortas encima de sus raices.
        for (int i = 0; i < 7; i++) {
            plume(one, feather, -8 - i * 3.2, 4 - i * 4.0, 24 + i * 4.4, 5.6, -158 + i * 15, -0.06);
        }
        for (int i = 0; i < 6; i++) {
            plume(one, feather, -7 - i * 3.6, -1 - i * 4.0, 15 + i * 2.6, 4.6, -150 + i * 16, 0.05);
        }
        one.line("M-5,4 C-10,-10 -20,-22 -34,-31", 7, feather).tone(0.14).taper(0.55);
        d.add(one, 0.715, 0, 0, 1);
        d.add(one.flip(), 0.715, 0, 0, 1);
        d.fill("M0,-24 L11,-6 L9,16 L0,32 L-9,16 L-11,-6 Z", s.metal).bevel(6);
        d.fill("M0,-14 L6.5,-1 L0,20 L-6.5,-1 Z", s.gem).chisel();
        return d;
    }

    private static Relief totem(final Style s) {
        final Relief d = new Relief();
        fire(d, s.light, 0.34, 0, -37.5);
        d.fill("M-17,-19 C-32,-28 -42,-24 -46,-14 C-38,-16 -34,-10 -34,-4 C-28,-8 -22,-6 -17,-2 Z", s.cloth).bevel(5);
        d.mirror();
        d.fill(round(-18, -28, 18, 1, 5), Mat.WOOD).bevel(8);
        d.fill(round(-20, 0, 20, 27, 5), Mat.WOOD).bevel(8).tone(-0.05);
        d.fill(round(-26, 26, 26, 46, 4), Mat.STONE).bevel(6);
        d.fill(round(-20, -32, 20, -26, 3), s.metal).bevel(3);
        d.fill(round(-21, -2, 21, 3, 2.4), s.metal).bevel(2.6);
        d.fill(round(-22, 24, 22, 29, 2.4), s.metal).bevel(2.6);
        d.hole("M-13,-21 L-4,-16 L-5,-11 L-13,-14 Z");
        d.hole("M13,-21 L4,-16 L5,-11 L13,-14 Z");
        d.fill(circle(-8.6, -15.6, 1.9), s.light).bare();
        d.mirror();
        d.fill("M0,-15 L4,-7 L-4,-7 Z", Mat.WOOD).bevel(3).tone(0.14);
        d.fill(oval(-9, 9, 4.4, 4.4), s.metal).bevel(4);
        d.mirror();
        d.fill(circle(-9, 9, 2), Mat.INK).bare();
        d.mirror();
        d.hole("M-13,16 L13,16 L9,23 L-9,23 Z");
        d.fill(poly(-9, 16.4, -4, 16.4, -6.4, 21), Mat.IVORY).outline(0.4);
        d.mirror();
        d.cut("M-20,34 L-8,34 L-8,40 M8,40 L8,34 L20,34", 1.5);
        return d;
    }

    private static Relief eye(final Style s) {
        final Relief d = new Relief();
        for (int i = -2; i <= 2; i++) {
            d.fill(poly(-3.6, -24, 0, i == 0 ? -47 : -42, 3.6, -24), s.metal).chisel().turn(i * 27);
            d.fill(poly(-3, 24, 0, i == 0 ? 42 : 36, 3, 24), s.metal).chisel().turn(i * 27);
        }
        final String almond = "M-47,0 C-30,-29 30,-29 47,0 C30,29 -30,29 -47,0 Z";
        d.fill(almond, s.metal).bevel(6);
        final Relief.Part white = d.fill(almond, Mat.IVORY).size(0.82, 0.74).bevel(10).high(0.6);
        d.fill(circle(0, 0, 17), s.gem).bevel(17).in(white).shadow(0.6);
        for (int i = 0; i < 20; i++) {
            d.cut(line(0, -8.5, 0, -15.4), 0.8).turn(i * 18).fade(0.45);
        }
        d.fill(oval(0, 0, 5, 9), Mat.INK).bare();
        d.fill(circle(-6, -7, 3.4), Mat.LIGHT).bare().glow(0);
        d.fill(circle(-44, 0, 3.6), s.trim);
        d.mirror();
        return d;
    }

    private static Relief mirror(final Style s) {
        final Relief d = new Relief();
        d.line("M0,16 L0,42", 7, s.metal);
        d.fill(oval(0, 22, 7, 4.4), s.trim).bevel(4);
        d.fill(circle(0, 44, 5.4), s.trim);
        for (int i = 0; i < 12; i++) {
            d.fill(circle(Math.sin(i * Math.PI / 6) * 28, -16 - Math.cos(i * Math.PI / 6) * 30.5, 4.2), s.metal);
        }
        d.fill(oval(0, -16, 29, 31.5), s.metal).bevel(6);
        final Relief.Part glass = d.fill(oval(0, -16, 21.5, 24), Mat.SILVER).flat().tone(0.06);
        d.fill(oval(3, -9, 10, 14), s.gem).bare().fade(0.45).bevel(10).in(glass).glow(0.3);
        d.hole("M-6,-14 C-3,-16 -1,-14 0,-11 C-3,-10 -5,-11 -6,-14 Z").fade(0.8);
        d.hole("M12,-14 C9,-16 7,-14 6,-11 C9,-10 11,-11 12,-14 Z").fade(0.8);
        d.fill("M-24,-30 L-8,-46 L-2,-46 L-26,-16 Z", Mat.LIGHT).bare().glow(0).fade(0.5).in(glass);
        d.fill("M-22,-8 L14,-46 L18,-44 L-20,-4 Z", Mat.LIGHT).bare().glow(0).fade(0.35).in(glass);
        d.fill("M0,-50 L7,-41 L0,-34 L-7,-41 Z", s.gem).chisel();
        return d;
    }

    private static Relief lens(final Style s) {
        final Relief d = new Relief();
        d.line("M14,14 L40,40", 9, Mat.WOOD);
        d.line("M12,12 L20,20", 8, s.trim);
        d.fill(circle(41, 41, 5.4), s.trim);
        d.fill(ring(-9, -9, 33, 26), s.metal).bevel(4);
        final Relief.Part glass = d.fill(circle(-9, -9, 26.4), Mat.GLASS).bevel(18).high(0.5).outline(0.4);
        d.fill("M-30,-14 A24,24 0 0 1 4,-30 C-8,-28 -20,-18 -24,-6 Z", Mat.LIGHT).bare().glow(0).fade(0.5).in(glass);
        d.line("M8,-34 L-3,-20 L4,-10 L-9,2 L-5,16", 2, Mat.LIGHT).bare().glow(0).in(glass);
        d.line("M-3,-20 L-18,-22 M4,-10 L16,-4 M-9,2 L-24,8", 1.3, Mat.LIGHT).bare().glow(0).fade(0.85).in(glass);
        rivets(d, s.trim, 2.5, -9, -38.6, -38.6, -9, -30, 12.4, 12.4, -30);
        return d;
    }

    private static Relief anvil(final Style s) {
        final Relief d = new Relief();
        d.fill("M-20,30 L20,30 L25,47 L-25,47 Z", Mat.DARK_WOOD).bevel(5);
        d.fill(round(-23, 34, 23, 39, 2), s.trim).bevel(2.5);
        d.fill("M-12,2 C-10,12 -14,18 -24,24 L-24,32 L24,32 L24,24 C14,18 10,12 12,2 Z", s.metal).bevel(7).tone(-0.12);
        d.fill("M-46,-13 C-38,-14 -30,-17 -26,-19 L40,-19 L40,-9 C32,-6 24,0 20,6 L-14,6 C-20,-3 -34,-8 -46,-13 Z", s.metal)
                .bevel(6);
        d.fill("M-26,-20 L40,-20 L40,-15 L-26,-15 Z", s.metal).tone(0.26).flat().bare();
        // La pieza al rojo y el martillo.
        d.fill(round(-8, -26, 20, -19.5, 2), Mat.FIRE).glow(0.9);
        d.line("M4,-31 L36,-46", 4.4, Mat.WOOD);
        d.fill("M-9,-37 L3,-43 L9,-30 L-3,-24 Z", s.trim).bevel(4);
        for (final double[] p : new double[][] {{-18, -32, 2.4}, {-24, -26, 1.7}, {26, -30, 2}, {-14, -42, 1.6}, {-30, -36, 1.4}}) {
            d.fill(circle(p[0], p[1], p[2]), Mat.LIGHT).bare().glow(0.5);
        }
        return d;
    }

    private static Relief blade(final Style s) {
        final Relief d = new Relief();
        final Relief one = sword(s.metal, s.trim, Mat.LEATHER, s.gem);
        one.line("M0,-36 L0,12", 2.2, s.light).bare().glow(0.8);
        one.line("M-2.6,-26 L2.6,-22 M-2.6,-12 L2.6,-8 M-2.6,2 L2.6,6", 1.3, s.light).bare().glow(0.4);
        d.add(one, 1.06, 45, 0, 0);
        return d;
    }

    private static Relief whetstone(final Style s) {
        final Relief d = new Relief();
        d.fill("M-44,24 L-30,12 L44,12 L36,26 L36,44 L-44,44 Z", Mat.STONE).bevel(3).tone(-0.10);
        d.fill("M-44,24 L-30,12 L44,12 L34,24 Z", Mat.STONE).tone(0.16).flat().bare();
        d.cut("M-44,24 L34,24 L34,44", 1);
        final Relief one = sword(s.metal, s.trim, Mat.LEATHER, s.gem);
        d.add(one, 0.86, 62, 2, -8);
        d.line("M22,8 L34,2 M24,12 L40,10 M20,4 L28,-6", 1.6, Mat.LIGHT).glow(0.6).taper(0.2).bare();
        d.fill(star(18, 9, 4, 9, 1.6, 20), Mat.LIGHT).glow(0.7).bare();
        return d;
    }

    private static Relief idol(final Style s) {
        final Relief d = new Relief();
        final Mat st = s.metal == Mat.GOLD ? Mat.GOLD : Mat.STONE;
        d.fill(round(-30, 34, 30, 47, 3), Mat.DARK_STONE).bevel(5);
        d.fill("M-25,8 C-36,12 -36,30 -26,36 L-12,36 L-12,10 Z", st).bevel(8).tone(-0.08);
        d.mirror();
        d.fill(round(-19, 2, 19, 37, 7), st).bevel(9);
        d.fill("M-24,-40 Q0,-50 24,-40 L27,-6 Q24,7 0,8 Q-24,7 -27,-6 Z", st).bevel(10).tone(0.04);
        d.fill("M-27,-26 Q0,-34 27,-26 L25,-17 L4,-19 L0,-15 L-4,-19 L-25,-17 Z", st).bevel(4).tone(0.08);
        d.hole("M-19,-17 L-6,-17 L-7,-11 L-18,-12 Z");
        d.hole("M19,-17 L6,-17 L7,-11 L18,-12 Z");
        d.fill(circle(-12.4, -14.2, 2.4), s.light).bare();
        d.mirror();
        d.fill("M-3,-18 L3,-18 L6,-4 L-6,-4 Z", st).bevel(4).tone(0.08);
        d.hole("M-13,-1 L13,-1 L11,4 L-11,4 Z");
        d.cut("M-7,-1 L-7,4 M-1,-1 L-1,4 M5,-1 L5,4", 1.2);
        d.fill("M0,11 L8.4,19 L0,31 L-8.4,19 Z", s.gem).chisel();
        d.line("M-15,16 C-12,28 -7,32 -2,33 M15,16 C12,28 7,32 2,33", 5.4, st).tone(0.05);
        return d;
    }

    private static Relief seal(final Style s) {
        final Relief d = new Relief();
        d.fill("M-16,14 L-30,46 L-19,41 L-13,49 L0,18 Z", s.cloth).bevel(4);
        d.fill("M16,14 L30,46 L19,41 L13,49 L0,18 Z", s.cloth).bevel(4).tone(-0.06);
        d.cut("M-13,20 L-23,43 M13,20 L23,43", 0.9).fade(0.6);
        d.fill("M0,-43 C8,-46 14,-37 21,-37 C31,-36 28,-26 33,-20 C40,-12 32,-6 33,1 C34,11 24,12 20,18 C14,27 6,20 0,23 "
                + "C-8,27 -13,20 -19,18 C-29,16 -27,7 -32,1 C-38,-6 -32,-12 -33,-20 C-34,-31 -24,-31 -20,-37 C-14,-44 -7,-40 0,-43 Z",
                s.metal).bevel(9).high(0.9);
        d.fill(circle(0, -10, 21), s.metal).bevel(4).tone(-0.10).outline(0.4).shadow(0.4);
        d.cut(Shapes.circle(0, -10, 18.4), 1);
        d.fill(star(0, -10, 6, 14.5, 6, 0), s.metal).chisel().tone(0.06).outline(0.5).shadow(0.5);
        d.fill(circle(0, -10, 4.4), s.gem);
        return d;
    }

    private static Relief flame(final Style s) {
        final Relief d = new Relief();
        fire(d, s.light, 1.12, 0, -1);
        d.fill("M2,42 C-4,42 -8,36 -5,29 C-2,24 1,23 2,17 C8,23 10,30 8,36 C7,40 5,42 2,42 Z", Mat.LIGHT).bare().tone(0.3).glow(0);
        d.fill(leaf(-30, -20, 12, 3, -10), s.light);
        d.fill(leaf(30, -28, 11, 3, 12), s.light);
        d.fill(circle(-34, -4, 1.8), Mat.LIGHT).bare();
        d.fill(circle(24, -42, 1.6), Mat.LIGHT).bare();
        return d;
    }

    private static Relief torch(final Style s) {
        final Relief d = new Relief();
        fire(d, s.light, 0.70, 4, -19);
        d.line("M-2,6 L-16,46", 8, Mat.WOOD);
        d.cut("M-8,22 L-4,24 M-12,33 L-7,35", 1.2);
        d.fill("M-13,-2 L18,7 L11,18 L-9,12 Z", s.metal).bevel(4);
        d.fill("M-15,-5 L20,5 L18,10 L-15,0 Z", s.trim).bevel(2.6);
        d.line("M-6,13 L-9,22", 8.6, Mat.LEATHER);
        return d;
    }

    private static Relief arrow(final Style s) {
        final Relief d = new Relief();
        final Relief a = new Relief();
        a.line("M0,-24 L0,40", 4.2, Mat.WOOD);
        a.fill("M0,-52 L12,-24 L3,-29 L-3,-29 L-12,-24 Z", s.metal).chisel().high(1.3);
        a.fill(round(-3.6, -29, 3.6, -21, 1.6), s.trim).bevel(2.4);
        a.fill("M-2,18 L-13,27 L-13,46 L-2,37 Z", s.cloth).bevel(3);
        a.mirror().tone(-0.08);
        a.cut("M-4,24 L-12,31 M-4,30 L-12,37 M-4,36 L-12,43 M4,24 L12,31 M4,30 L12,37 M4,36 L12,43", 0.8).fade(0.7);
        d.add(a, 1.02, 45, 0, 0);
        // El amuleto: dos plumas y una piedra colgando.
        d.line("M0,4 C2,12 4,16 4,22", 1.8, Mat.LEATHER);
        plume(d, Mat.CLOTH_WHITE, 4, 21, 22, 4, 172, 0);
        plume(d, s.cloth, 5, 21, 19, 3.6, 150, 0);
        d.fill(circle(4, 21, 4.2), s.gem);
        return d;
    }

    private static Relief quill(final Style s) {
        final Relief d = new Relief();
        d.fill("M-36,20 C-38,14 -30,12 -28,8 L-12,8 C-10,12 -2,14 -4,20 L-2,40 Q-20,48 -38,40 Z", Mat.GLASS_DARK).bevel(8);
        d.fill("M-36,26 Q-20,31 -4,26 L-3,39 Q-20,46 -37,39 Z", s.gem).bevel(6).glow(0.2);
        d.fill(round(-30, 2, -10, 9, 2.4), s.metal).bevel(3);
        d.line("M-18,16 L10,-14", 2.8, Mat.IVORY);
        d.fill("M4,-8 C2,-22 14,-42 42,-48 C44,-28 34,-6 12,2 L10,-3 L7,0 Z", s.cloth == Mat.CLOTH_DARK ? Mat.CLOTH_WHITE : Mat.CLOTH_WHITE.toward(0xFF5FA0F0, 0.35))
                .bevel(8).high(0.8);
        d.cut("M8,-10 C16,-24 28,-38 40,-46", 1.4);
        d.cut("M14,-19 L10,-30 M20,-27 L18,-38 M27,-35 L27,-43 M14,-18 L26,-12 M20,-26 L34,-20 M27,-33 L40,-31", 0.8).fade(0.6);
        d.fill("M-20,19 L-15,11 L-12,14 Z", s.metal).bevel(1.4);
        return d;
    }

    private static Relief laurel(final Style s) {
        final Relief d = new Relief();
        d.line(arc(0, 0, 35, 192, 340), 3, Mat.GOLD);
        d.mirror();
        for (int i = 0; i < 7; i++) {
            final double a = 200 + i * 21;
            final double r = Math.toRadians(a);
            final double x = Math.sin(r) * 35;
            final double y = -Math.cos(r) * 35;
            for (int side = 0; side < 2; side++) {
                d.fill(leaf(x, y, 17, 4.6, a + 90 + (side == 0 ? -38 : 34)), s.metal).bevel(4).tone(side == 0 ? 0.06 : -0.08);
                d.mirror();
            }
        }
        d.fill("M-12,40 C-4,34 4,34 12,40 L8,48 L0,42 L-8,48 Z", s.cloth).bevel(4);
        d.fill(circle(0, 36, 5.6), s.gem);
        return d;
    }

    private static Relief key(final Style s) {
        final Relief d = new Relief();
        final Relief k = new Relief();
        k.line("M0,-14 L0,40", 7, s.metal);
        k.fill("M3,24 L17,24 L17,30 L12,30 L12,34 L17,34 L17,41 L3,41 Z", s.metal).bevel(3);
        k.fill(round(-6, -13, 6, -7, 2.4), s.trim).bevel(3);
        k.fill(round(-5.4, 14, 5.4, 19, 2), s.trim).bevel(2.4);
        k.fill(ring(-11, -26, 11, 5.4), s.metal).bevel(3);
        k.mirror();
        k.fill(ring(0, -38, 11, 5.4), s.metal).bevel(3);
        k.fill("M0,-36 L7,-27 L0,-17 L-7,-27 Z", s.gem).chisel();
        k.fill(circle(0, 43, 4.6), s.trim);
        d.add(k, 1.02, 36, 1, -1);
        return d;
    }

    private static Relief boot(final Style s) {
        final Relief d = new Relief();
        // El ala del tobillo, por detras.
        for (int i = 0; i < 4; i++) {
            plume(d, Mat.CLOTH_WHITE, -9, 6 - i * 2.4, 32 - i * 4.0, 5.2, -112 + i * 17, -0.02 + i * 0.03);
        }
        d.fill("M-14,-42 Q4,-47 22,-42 C20,-24 18,-10 20,4 C30,8 44,14 45,27 L45,34 L-16,34 C-18,20 -10,8 -11,-8 C-12,-20 -14,-30 -14,-42 Z",
                Mat.LEATHER).bevel(10);
        d.fill("M-17,33 L46,33 L46,40 L10,40 L8,46 L-17,46 Z", Mat.DARK_WOOD).bevel(3);
        d.fill("M-16,-45 Q4,-51 24,-45 L23,-35 Q4,-41 -15,-35 Z", s.cloth).bevel(4);
        d.cut("M22,8 C16,12 14,18 14,24 M28,11 C23,15 21,20 21,26", 1).fade(0.7);
        // La tobillera: el metal y su piedra.
        d.fill("M-13,0 Q4,8 20,0 L21,10 Q4,18 -13,10 Z", s.metal).bevel(4);
        d.fill(oval(5, 9, 5.4, 5), s.gem).bevel(5);
        rivets(d, s.trim, 1.8, -8, 7, 16, 7);
        return d;
    }

    private static Relief cloak(final Style s) {
        final Relief d = new Relief();
        final Relief.Part body = d.fill("M0,-20 C18,-20 24,-6 28,10 C33,26 40,36 44,44 C30,40 22,48 12,43 C4,40 -4,40 -12,43 C-22,48 -30,40 -44,44 "
                + "C-40,36 -33,26 -28,10 C-24,-6 -18,-20 0,-20 Z", s.cloth).bevel(9);
        d.fill("M-18,-10 C-20,12 -28,30 -34,42 L-22,44 C-16,28 -12,10 -12,-10 Z", s.cloth).tone(-0.18).bare().high(0.4).in(body);
        d.mirror().in(body);
        d.fill("M-5,-8 C-6,14 -8,30 -10,44 L-1,42 L0,-8 Z", s.cloth).tone(0.12).bare().high(0.4).in(body);
        d.fill("M7,-8 C8,14 10,30 14,44 L20,46 C16,28 12,10 11,-8 Z", s.cloth).tone(-0.14).bare().high(0.4).in(body);
        d.line("M-44,43 C-30,39 -22,47 -12,42 C-4,39 4,39 12,42 C22,47 30,39 44,43", 2.6, s.metal).bare();
        d.fill("M0,-49 C20,-48 26,-30 24,-14 C16,-6 8,-4 0,-4 C-8,-4 -16,-6 -24,-14 C-26,-30 -20,-48 0,-49 Z", s.cloth).bevel(10).tone(0.05);
        d.hole("M0,-39 C13,-38 17,-26 15,-15 C10,-10 5,-9 0,-9 C-5,-9 -10,-10 -15,-15 C-17,-26 -13,-38 0,-39 Z");
        d.line("M0,-39 C13,-38 17,-26 15,-15 M0,-39 C-13,-38 -17,-26 -15,-15", 2, s.metal).bare();
        d.fill(circle(0, -6, 7), s.metal).bevel(5);
        d.fill(circle(0, -6, 4), s.gem);
        return d;
    }

    private static Relief scroll(final Style s) {
        final Relief d = new Relief();
        d.fill("M-27,-30 C-24,-20 -30,-10 -27,0 C-24,10 -30,20 -27,31 L27,31 C30,20 24,10 27,0 C30,-10 24,-20 27,-30 Z", Mat.PARCHMENT)
                .bevel(3).high(0.6);
        d.cut("M-19,-18 L19,-18 M-19,-10 L14,-10 M-19,-2 L19,-2 M-19,6 L10,6", 1.7).fade(0.75);
        for (final double y : new double[] {-34, 34}) {
            d.fill(round(-36, y - 7, 36, y + 7, 6), Mat.PARCHMENT).bevel(7).tone(0.04);
            d.cut(line(-34, y + 2.6, 34, y + 2.6), 0.8).fade(0.5);
            d.fill(round(-44, y - 4, -35, y + 4, 2.4), Mat.WOOD).bevel(4);
            d.mirror();
            d.fill(circle(-45, y, 4.8), s.metal);
            d.mirror();
        }
        d.fill("M10,12 L4,30 L10,27 L13,32 L17,14 Z", s.cloth).bevel(2.4);
        d.fill(circle(14, 14, 8), s.metal).bevel(6);
        d.fill(star(14, 14, 5, 5, 2.2, 0), s.gem).bare();
        return d;
    }

    private static Relief font(final Style s) {
        final Relief d = new Relief();
        d.fill(round(-24, 38, 24, 47, 3), Mat.STONE).bevel(4);
        d.fill("M-9,18 L9,18 L15,39 L-15,39 Z", Mat.STONE).bevel(6).tone(-0.05);
        d.fill(oval(0, 1, 42, 10), Mat.STONE).tone(-0.22).bevel(3);
        d.fill(oval(0, 2, 36, 7), s.light).glow(0.7);
        d.fill("M-42,1 C-38,16 -20,24 0,24 C20,24 38,16 42,1 C30,13 -30,13 -42,1 Z", Mat.STONE).bevel(8);
        d.line("M-41,4 C-28,15 28,15 41,4", 2.6, s.metal).bare();
        for (final double[] w : new double[][] {{-16, -6, 24, 5.4, -10}, {1, -10, 34, 6.6, 3}, {18, -6, 22, 5, 12}}) {
            d.fill(leaf(w[0], w[1], w[2], w[3], w[4]), s.light).glow(0.5);
            final double a = Math.toRadians(w[4]);
            d.fill(circle(w[0] + Math.sin(a) * w[2] * 0.42, w[1] - Math.cos(a) * w[2] * 0.42, w[3] * 0.42), Mat.LIGHT).bare().glow(0.2);
        }
        d.fill(oval(0, 29, 5, 5), s.gem).bevel(5);
        return d;
    }

    private static Relief horn(final Style s) {
        final Relief d = new Relief();
        d.line("M-28,6 C-22,34 18,36 28,2", 2.6, Mat.LEATHER);
        d.fill("M-46,-24 C-38,-20 -34,-10 -33,2 C-22,14 4,14 20,2 C32,-7 38,-22 40,-41 L46,-38 C48,-12 38,16 14,27 C-10,37 -38,28 -45,10 C-48,0 -48,-12 -46,-24 Z",
                Mat.IVORY).bevel(11).high(1.05);
        d.cut("M-20,14 C-18,20 -18,26 -20,30 M-6,16 C-4,22 -4,28 -4,32 M22,2 C26,6 30,10 32,14 M32,-10 C36,-6 40,-4 43,-2", 0.9).fade(0.5);
        d.fill("M-49,-28 C-42,-30 -34,-16 -31,4 L-42,12 C-50,4 -52,-14 -49,-28 Z", s.metal).bevel(5);
        d.hole("M-46,-20 C-42,-16 -40,-6 -40,2 C-45,-2 -47,-12 -46,-20 Z");
        d.fill("M5,13 L13,9 L20,22 L11,27 Z", s.metal).bevel(3);
        d.fill("M35,-24 L48,-21 L46,-13 L34,-17 Z", s.metal).bevel(3);
        d.fill("M37,-46 L49,-43 L47,-34 L38,-37 Z", s.trim).bevel(3);
        d.fill(circle(12.4, 17.6, 3.2), s.gem);
        return d;
    }

    /** El estandarte de guerra: el panyo cuelga de un travesanyo, con su remate. */
    private static Relief standard(final Style s) {
        final Relief d = new Relief();
        d.line("M0,-36 L0,48", 5, Mat.WOOD);
        d.line("M-30,-28 L30,-28", 4.6, s.metal);
        d.fill(circle(-32, -28, 4), s.trim);
        d.mirror();
        final Relief.Part c = d.fill("M-25,-25 L25,-25 L25,20 L13,31 L0,21 L-13,31 L-25,20 Z", s.cloth).bevel(4).high(0.8);
        d.fill("M-16,-25 L-9,-25 L-8,26 L-15,30 Z M8,-25 L16,-25 L15,30 L10,28 Z", s.cloth).tone(-0.14).bare().high(0.2).in(c);
        d.line("M-22,-25 L-22,19 L-13,27 L0,17 L13,27 L22,19 L22,-25", 1.8, s.metal).bare();
        d.add(skullHead(Mat.IVORY, s.light), 0.36, 0, 0, -3);
        d.fill("M0,-52 L6,-40 L0,-33 L-6,-40 Z", s.metal).chisel();
        d.fill("M-18,-36 C-14,-44 -8,-44 -4,-39 L-5,-34 C-9,-37 -13,-36 -18,-36 Z", s.trim).bevel(3);
        d.mirror();
        return d;
    }

    private static Relief die(final Style s) {
        final Relief d = new Relief();
        final Mat m = s.metal;
        d.fill(poly(0, -46, 40, -24, 40, 22, 0, 46, -40, 22, -40, -24), m).bevel(5).outline(1.3);
        d.fill(poly(0, -43, 36, -23.6, 0, -4, -36, -23.6), m).tone(0.24).flat().bare();
        d.fill(poly(-37, -20, -1.6, -1, -1.6, 42, -37, 20.6), m).tone(-0.02).flat().bare();
        d.fill(poly(37, -20, 1.6, -1, 1.6, 42, 37, 20.6), m).tone(-0.24).flat().bare();
        d.line("M-38,-22 L0,-2.4 L38,-22 M0,-2.4 L0,44", 1.4, Mat.LIGHT).bare().glow(0).fade(0.5);
        for (final double[] p : new double[][] {{0, -23.6}, {-18, -23.6}, {18, -23.6}, {0, -33}, {0, -14}}) {
            d.fill(oval(p[0], p[1], 4.4, 2.8), s.gem).outline(0.6);
        }
        for (final double[] p : new double[][] {{-28, -4}, {-19, 11}, {-10, 26}}) {
            d.fill(oval(p[0], p[1], 3.2, 4.4), s.gem).outline(0.6);
        }
        for (final double[] p : new double[][] {{27, -6}, {12, 26}}) {
            d.fill(oval(p[0], p[1], 3.2, 4.4), s.gem).outline(0.6);
        }
        return d;
    }

    /** Un farol, con su llama dentro; lo de alrededor se ilumina. */
    private static Relief lantern(final Style s) {
        final Relief d = new Relief();
        d.line(arc(0, -33, 13, -100, 100), 3, s.metal);
        d.fill("M-9,-38 L9,-38 L24,-22 L-24,-22 Z", s.metal).bevel(5);
        d.fill(circle(0, -40, 4.6), s.trim);
        d.fill("M-19,-20 L19,-20 L22,30 L-22,30 Z", Mat.GLASS_DARK).bevel(5);
        d.fill("M-19,-20 L19,-20 L22,30 L-22,30 Z", s.light).bare().fade(0.28).glow(0.5);
        fire(d, s.light, 0.46, 0, 10);
        for (final double x : new double[] {-20.5, 0, 20.5}) {
            d.line(line(x * 0.93, -20, x * 1.06, 30), x == 0 ? 1.8 : 4, s.metal);
        }
        d.fill(round(-26, -24, 26, -17, 3), s.metal).bevel(3.4);
        d.fill("M-27,28 L27,28 L31,43 Q0,49 -31,43 Z", s.metal).bevel(5);
        d.fill(oval(0, 36.6, 5, 4), s.gem).bevel(4);
        rivets(d, s.trim, 2, -21, -20.6, 21, -20.6, -21, 36, 21, 36);
        return d;
    }

    /** El cayado del pastor con su farol colgando. */
    private static Relief crook(final Style s) {
        final Relief d = new Relief();
        d.line("M-24,48 L-20,-14 C-18,-48 22,-50 24,-22 C24,-14 16,-12 13,-17", 6.4, Mat.WOOD);
        d.fill(round(-26, 0, -15, 6, 2), s.metal).bevel(3);
        d.fill(round(-27, 30, -17, 36, 2), s.metal).bevel(3);
        d.line("M14,-17 L14,-6", 2, s.trim);
        final Relief f = new Relief();
        f.fill("M-9,-38 L9,-38 L24,-22 L-24,-22 Z", s.metal).bevel(5);
        f.fill("M-20,-20 L20,-20 L22,30 L-22,30 Z", s.light).tone(-0.05).glow(0.9);
        fire(f, Mat.LIGHT, 0.44, 0, 10);
        f.line("M-19,-20 L-22,30 M19,-20 L22,30", 4.6, s.metal);
        f.fill(round(-26, -24, 26, -16, 3), s.metal).bevel(3.4);
        f.fill("M-27,27 L27,27 L30,42 L-30,42 Z", s.metal).bevel(5);
        d.add(f, 0.60, 0, 14, 17);
        return d;
    }

    /** Un incensario: la bola calada en sus tres cadenas, y el humo que se va por los lados. */
    private static Relief censer(final Style s) {
        final Relief d = new Relief();
        d.line("M-15,-14 C-34,-20 -20,-32 -34,-44 M15,-14 C34,-20 22,-30 36,-42", 8.6, s.light).fade(0.8).taper(0.12).glow(0.8);
        d.line("M0,-46 L-25,2 M0,-46 L25,2 M0,-46 L0,-14", 1.8, s.trim);
        d.fill(ring(0, -45, 5.4, 2.8), s.metal).bevel(2);
        d.fill("M-24,4 C-22,-10 -10,-17 0,-19 C10,-17 22,-10 24,4 Z", s.metal).bevel(7);
        // Ranuras, no agujeros redondos: con dos parecia una calabaza con cara.
        for (int i = -2; i <= 2; i++) {
            final double x = i * 7.4;
            final double top = -11 + 1.9 * Math.abs(i);
            d.hole(round(x - 1.5, top, x + 1.5, -1.6, 1.4));
            d.fill(round(x - 0.9, top + 1, x + 0.9, -2.2, 0.9), s.light).bare();
        }
        d.fill("M-28,6 C-26,26 -14,33 0,33 C14,33 26,26 28,6 Z", s.metal).bevel(11);
        d.fill(round(-30, 1, 30, 9, 3.4), s.trim).bevel(4);
        d.cut("M-22,15 C-10,22 10,22 22,15", 1.2);
        d.fill("M-14,45 C-12,38 -6,37 -5,31 L5,31 C6,37 12,38 14,45 Q0,49 -14,45 Z", s.metal).bevel(5);
        d.fill("M0,13 L5,20 L0,27 L-5,20 Z", s.gem).chisel();
        d.fill(circle(-28, 5, 3), s.metal);
        d.mirror();
        return d;
    }

    private static Relief urn(final Style s) {
        final Relief d = new Relief();
        fire(d, s.light, 0.50, 0, -30);
        d.line("M-22,-14 C-42,-16 -42,10 -27,14", 4.6, s.metal);
        d.mirror();
        d.fill("M-17,-18 L17,-18 C18,-10 32,-4 32,12 C32,28 18,34 14,40 L-14,40 C-18,34 -32,28 -32,12 C-32,-4 -18,-10 -17,-18 Z", s.metal)
                .bevel(14);
        d.fill(round(-22, -24, 22, -16, 3.4), s.trim).bevel(4);
        d.fill(round(-18, 39, 18, 47, 3), s.trim).bevel(4);
        d.fill("M-31.5,6 Q0,16 31.5,6 L31,18 Q0,28 -31,18 Z", s.trim).flat();
        d.cut("M-24,12 L-18,18 L-12,13 L-6,20 L0,14 L6,20 L12,13 L18,18 L24,12", 1.4);
        d.fill("M0,-10 L5,-3 L0,5 L-5,-3 Z", s.gem).chisel();
        return d;
    }

    private static Relief flint(final Style s) {
        final Relief d = new Relief();
        d.fill("M-40,18 L-30,-12 L-10,-26 L6,-14 L12,8 L-2,30 L-26,34 Z", Mat.DARK_STONE).chisel().high(1.2);
        d.cut("M-30,-12 L-14,4 L12,8 M-14,4 L-26,34 M-14,4 L-10,-26", 1.2);
        final Relief steel = new Relief();
        steel.line("M-22,0 C-30,-14 -14,-22 -8,-12 M22,0 C30,-14 14,-22 8,-12", 5, s.metal).taper(0.4);
        steel.fill("M-24,-3 L24,-3 L21,8 L-21,8 Z", s.metal).bevel(4);
        d.add(steel, 1, 40, 22, 20);
        d.fill(star(14, -10, 8, 26, 4, 10), Mat.FIRE).glow(0.9).bare();
        d.fill(star(14, -10, 4, 16, 2.6, 0), Mat.LIGHT).glow(0.4).bare();
        for (final double[] p : new double[][] {{34, -30, 2.4}, {22, -42, 2}, {40, -14, 1.8}, {2, -40, 1.6}, {44, -34, 1.3}}) {
            d.fill(circle(p[0], p[1], p[2]), Mat.LIGHT).bare().glow(0.6);
        }
        return d;
    }

    /** Una coraza con sus dos hombreras. La hombrera sola, de frente, era un escarabajo. */
    private static Relief pauldron(final Style s) {
        final Relief d = new Relief();
        // Lo de abajo del hombro, la hombrera y su pua.
        d.fill("M-47,-6 C-51,6 -49,16 -44,21 C-37,20 -31,15 -29,7 L-28,-6 C-34,0 -42,-1 -47,-6 Z", s.metal).bevel(5).tone(-0.14);
        d.mirror();
        d.fill("M-15,-36 C-10,-27 10,-27 15,-36 L31,-30 C28,-14 31,2 27,19 C23,34 12,43 0,47 C-12,43 -23,34 -27,19 C-31,2 -28,-14 -31,-30 Z", s.metal)
                .bevel(14);
        d.cut("M0,-24 L0,12 M-26,-3 C-18,8 -5,8 0,1 C5,8 18,8 26,-3", 1.7);
        d.line("M-26,17 C-14,25 14,25 26,17 M-21,30 C-10,37 10,37 21,30", 2.4, s.trim).outline(0.6);
        d.line("M-15,-35 C-10,-26 10,-26 15,-35", 4.4, s.trim);
        d.fill("M-43,-31 C-46,-37 -47,-41 -50,-45 C-43,-46 -37,-43 -33,-38 Z", s.trim).bevel(4);
        d.mirror();
        d.fill("M-22,-37 C-38,-43 -52,-29 -52,-9 C-46,-2 -35,-2 -27,-9 C-21,-17 -19,-28 -22,-37 Z", s.metal).bevel(11).tone(0.05);
        d.mirror();
        d.line("M-52,-9 C-46,-2 -35,-2 -27,-9", 3, s.trim).outline(0.6);
        d.mirror();
        d.fill("M0,-19 L8,-9 L0,1 L-8,-9 Z", s.gem).chisel();
        return new Relief().add(d, 0.95, 0, 0, 0);
    }

    private static Relief buckler(final Style s) {
        final Relief d = new Relief();
        d.fill(circle(0, 0, 45), s.trim).bevel(5);
        d.fill(circle(0, 0, 38), Mat.WOOD).bevel(8).high(0.5);
        d.cut("M-22,-31 L-22,31 M-8,-37 L-8,37 M8,-37 L8,37 M22,-31 L22,31", 1.1);
        for (int i = 0; i < 4; i++) {
            d.fill("M-4,-12 L-6,-42 L6,-42 L4,-12 Z", s.metal).bevel(3).turn(i * 90 + 45);
        }
        d.fill(circle(0, 0, 16), s.metal).bevel(14);
        d.fill(ring(0, 0, 19, 15.4), s.trim).bevel(2);
        for (int i = 0; i < 12; i++) {
            d.fill(circle(0, -41.6, 2.3), s.metal).outline(0.6).turn(i * 30);
        }
        // El orin y un mordisco de hacha: es el oxidado.
        d.cut("M24,-30 L34,-16 M-34,12 L-24,24 M-30,16 L-24,20", 1.8);
        return d;
    }

    private static Relief gears(final Style s) {
        final Relief d = new Relief();
        d.fill(gear(25, 25, 9, 21, 15.6, 6, 12), s.trim).bevel(3).tone(-0.06);
        d.fill(gear(-8, -8, 10, 38, 29, 0, 0), s.metal).bevel(4);
        d.fill(circle(-8, -8, 23), s.metal).bevel(3).tone(-0.16).outline(0.7).shadow(0);
        for (int i = 0; i < 5; i++) {
            final double a = Math.toRadians(i * 72);
            d.hole(circle(-8 + Math.sin(a) * 15.4, -8 - Math.cos(a) * 15.4, 5));
        }
        d.fill(circle(-8, -8, 10), s.trim).bevel(5);
        d.fill(circle(-8, -8, 5), s.gem);
        return d;
    }

    /** El estandarte de un clan: tres anillos enlazados sobre una tela partida en dos. */
    private static Relief signum(final Style s) {
        final Relief d = new Relief();
        final Mat cloth = Mat.CLOTH_WHITE;
        d.line("M0,-36 L0,49", 5, Mat.WOOD);
        d.line("M-32,-29 L32,-29", 4.6, s.metal);
        d.fill(circle(-34, -29, 4.2), s.trim);
        d.mirror();
        final Relief.Part c = d.fill("M-27,-26 L27,-26 L27,35 L0,19 L-27,35 Z", cloth).bevel(4).high(0.8);
        d.fill("M-19,-26 L-12,-26 L-10,25 L-18,30 Z M10,-26 L18,-26 L17,29 L11,25 Z", cloth).tone(-0.16).bare().high(0.2).in(c);
        d.line("M-23.6,-26 L-23.6,29 L0,15 L23.6,29 L23.6,-26", 2.2, s.metal).bare();
        for (final double[] r : new double[][] {{-8, 1}, {8, 1}, {0, -12}}) {
            d.fill(ring(r[0], r[1], 10, 6.4), s.metal).bevel(2.4).outline(1);
        }
        // Donde se enlazan: el de arriba pasa por debajo del de la derecha.
        d.fill("M9.4,-9 L13,-5.4 L8,-2.4 L5.6,-6.4 Z", s.metal).bevel(1.6).outline(0);
        // Arriba, un ala a cada lado de la gema.
        for (int i = 0; i < 3; i++) {
            d.fill(leaf(-5, -40, 17 - 3 * i, 4, -52 - 24 * i), s.trim).bevel(3).tone(0.06 - 0.06 * i);
            d.mirror();
        }
        d.fill("M0,-50 L6,-41 L0,-33 L-6,-41 Z", s.gem).chisel();
        return d;
    }

    /** Un monton de huesos. */
    private static Relief mound(final Style s) {
        final Relief d = new Relief();
        final Relief bone = new Relief();
        bone.line("M-22,0 L22,0", 6.4, Mat.BONE);
        for (final double[] k : new double[][] {{-24, -4}, {-24, 4}, {24, -4}, {24, 4}}) {
            bone.fill(circle(k[0], k[1], 5), Mat.BONE);
        }
        d.fill("M-47,46 C-42,24 -22,8 0,6 C22,8 42,24 47,46 Z", Mat.DARK_STONE).bevel(9);
        d.add(bone, 0.9, -34, -24, 16);
        d.add(bone, 0.9, 38, 25, 18);
        d.add(bone, 0.95, 6, 2, 40);
        d.add(skullHead(Mat.BONE.toward(0xFF8A8072, 0.25), null), 0.42, -14, -27, 27);
        d.add(skullHead(Mat.BONE.toward(0xFF8A8072, 0.15), null), 0.42, 12, 27, 28);
        d.add(skullHead(Mat.BONE, s.light), 0.62, 0, 0, -8);
        return d;
    }

    private static Relief candles(final Style s) {
        final Relief d = new Relief();
        d.line(arc(-2, -8, 34, 200, 350), 7, s.metal).taper(0).tone(0.08);
        d.fill(oval(0, 38, 36, 9), s.metal).bevel(5);
        d.fill(oval(0, 36, 30, 6), s.metal).tone(-0.20).bevel(2).outline(0.6);
        for (final double[] c : new double[][] {{-17, 4, 7}, {17, 10, 7}, {0, -10, 8}}) {
            final double x = c[0];
            final double y = c[1];
            final double r = c[2];
            d.fill("M" + (x - r) + "," + y + " L" + (x + r) + "," + y + " L" + (x + r) + ",36 Q" + x + ",41 " + (x - r) + ",36 Z", Mat.IVORY)
                    .bevel(6);
            d.fill("M" + (x - r - 0.6) + "," + (y - 1) + " Q" + x + "," + (y - 5) + " " + (x + r + 0.6) + "," + (y - 1) + " L" + (x + r) + ","
                    + (y + 9) + " C" + (x + r - 2) + "," + (y + 14) + " " + (x + r - 4) + "," + (y + 8) + " " + (x + 1) + "," + (y + 6) + " C"
                    + (x - 1) + "," + (y + 18) + " " + (x - 5) + "," + (y + 16) + " " + (x - r) + "," + (y + 5) + " Z", Mat.IVORY).tone(0.08).bevel(3)
                    .outline(0.6);
            d.line("M" + x + "," + (y - 2) + " L" + x + "," + (y - 7), 1.4, Mat.INK).bare();
            d.fill("M" + x + "," + (y - 4) + " c-7,-5 -6,-12 0,-23 c6,11 7,18 0,23 Z", s.light);
        }
        d.fill("M0,28 L5,35 L0,42 L-5,35 Z", s.gem).chisel();
        return d;
    }

    private static Relief bell(final Style s) {
        final Relief d = new Relief();
        d.line("M-30,-42 L30,-42", 7, Mat.WOOD);
        d.fill(ring(0, -34, 8.4, 4.4), s.trim).bevel(2.4);
        d.line("M0,20 L0,38", 3.4, s.trim);
        d.fill(circle(0, 40, 6.4), s.trim);
        d.fill("M0,-30 C15,-30 20,-20 21,-4 C22,12 28,20 38,28 L38,33 L-38,33 L-38,28 C-28,20 -22,12 -21,-4 C-20,-20 -15,-30 0,-30 Z", s.metal)
                .bevel(16);
        d.fill("M-38,27 C-20,33 20,33 38,27 L39,34 C20,40 -20,40 -39,34 Z", s.trim).bevel(3);
        d.line("M-20.4,-8 C-10,-4 10,-4 20.4,-8", 2.6, s.trim).outline(0.6);
        // La viuda: su marca en la campana.
        d.fill(oval(0, 11, 4.6, 6), Mat.INK).outline(0.4);
        d.cut("M-3,8 C-10,4 -12,8 -13,14 M-4,11 C-9,10 -11,14 -11,19 M3,8 C10,4 12,8 13,14 M4,11 C9,10 11,14 11,19", 1.6);
        d.fill("M-2.4,8.4 L2.4,8.4 L-2.4,14 L2.4,14 Z", s.gem).bare();
        d.line("M-13,-22 C-16,-14 -16,-2 -18,8", 2.6, Mat.LIGHT).bare().glow(0).fade(0.45).taper(0.2);
        return d;
    }

    private static Relief rattle(final Style s) {
        final Relief d = new Relief();
        final Relief r = new Relief();
        r.line("M0,8 L0,52", 6.4, Mat.BONE);
        r.fill(circle(-4, 54, 5), Mat.BONE);
        r.mirror();
        r.line("M-3.4,20 L3.4,23 M-3.4,25 L3.4,28 M-3.4,30 L3.4,33", 2.4, s.cloth).outline(0.5);
        plume(r, s.cloth, -3, 20, 24, 4.4, 208, 0);
        plume(r, Mat.CLOTH_WHITE, -4, 18, 20, 4, 232, 0);
        plume(r, s.cloth, 3, 20, 24, 4.4, 152, -0.06);
        plume(r, Mat.CLOTH_WHITE, 4, 18, 20, 4, 128, 0);
        r.add(skullHead(Mat.BONE, s.light), 0.78, 0, 0, -16);
        d.add(r, 0.88, 16, 4, -1);
        for (final double[] w : new double[][] {{-34, -30, 250, 290}, {-40, -30, 254, 286}, {34, -20, 70, 110}, {40, -20, 74, 106}}) {
            d.line(arc(w[0] < 0 ? -8 : 10, w[1] + 4, Math.abs(w[0]) - 2, w[2], w[3]), 2.2, s.metal).outline(0.4).taper(0.3);
        }
        return d;
    }

    /** La cabeza de la calavera, que tambien lleva el estandarte. */
    static Relief skullHead(final Mat bone, final Mat eyes) {
        final Relief d = new Relief();
        d.fill("M-17,18 L17,18 L15,43 Q0,48 -15,43 Z", bone).bevel(5).tone(-0.06);
        d.fill("M0,-46 C27,-46 40,-28 38,-6 C37,6 32,12 26,16 C24,20 24,26 20,29 L-20,29 C-24,26 -24,20 -26,16 "
                + "C-32,12 -37,6 -38,-6 C-40,-28 -27,-46 0,-46 Z", bone).bevel(20);
        d.fill("M-30,-9 C-26,-16 -10,-15 -6,-7 L-8,-2 L-29,-3 Z", bone).bevel(4).tone(0.10).bare();
        d.mirror();
        d.hole("M-27,-5 C-24,-12 -10,-11 -7,-3 C-6,7 -13,12 -19,11 C-26,10 -29,2 -27,-5 Z");
        d.hole("M27,-5 C24,-12 10,-11 7,-3 C6,7 13,12 19,11 C26,10 29,2 27,-5 Z");
        if (eyes != null) {
            d.fill(circle(-16, 1, 3.6), eyes).bare().glow(0.9);
            d.mirror();
        }
        d.hole("M0,8 C4,13 6,18 5,21 L1,19 L-1,19 L-5,21 C-6,18 -4,13 0,8 Z");
        d.hole("M-15,29.6 L15,29.6 L14,32.6 L-14,32.6 Z");
        d.cut("M-9,26 L-9,42 M-3,26 L-3,44 M3,26 L3,44 M9,26 L9,42", 1.5);
        d.cut("M10,-44 L6,-34 L14,-28 L10,-20", 1.1).fade(0.8);
        return d;
    }

    private static Relief skull(final Style s) {
        final boolean plain = s.metal == Mat.STEEL;
        final Mat bone = plain ? Mat.BONE : Mat.BONE.toward(0xFF000000 | s.halo & 0xFFFFFF, 0.22);
        return skullHead(bone, s.light);
    }

    // ==================================================================
    //  Los de la Horda
    // ==================================================================

    /** Un zombi: la calavera con la carne verde a medio caer. */
    static Relief zombie(final Style s) {
        final Relief d = new Relief();
        d.add(skullHead(Mat.BONE.toward(0xFF9CC08A, 0.30), Mat.VENOM), 1, 0, 0, 0);
        d.fill("M-36,-16 C-36,-36 -20,-47 -2,-46 C-8,-38 -4,-32 -12,-28 C-18,-24 -16,-18 -24,-16 C-28,-14 -32,-6 -38,-6 Z", Mat.ROT).bevel(5);
        d.fill("M38,-4 C37,6 32,12 26,16 C25,22 24,27 20,29 L12,29 C15,24 13,18 20,15 C28,12 30,2 38,-4 Z", Mat.ROT).bevel(4);
        d.fill("M-26,14 C-24,20 -24,26 -20,29 L-12,29 C-14,24 -16,20 -20,18 Z", Mat.ROT).bevel(3);
        d.cut("M-28,-28 L-20,-34 M-25,-24 L-17,-30 M-29,-32 L-16,-26", 1.2);
        return d;
    }

    /** Pirexia: su letra en hueso sobre un engranaje, y el aceite que gotea. */
    static Relief phyrexian(final Style s) {
        final Relief d = new Relief();
        d.fill(gear(0, 0, 12, 46, 37, 0, 0), s.metal).bevel(4).tone(-0.20);
        d.fill(circle(0, 0, 33), s.metal).bevel(3).tone(-0.34).outline(0.8);
        for (int i = 0; i < 6; i++) {
            d.fill(circle(0, -28.6, 2.2), s.trim).outline(0.6).turn(i * 60 + 30);
        }
        d.fill(ovalRing(0, 0, 21, 21, 12.4, 14), Mat.BONE).bevel(5);
        d.fill("M0,-46 L5.6,-34 L4,0 L5.6,30 L0,47 L-5.6,30 L-4,0 L-5.6,-34 Z", Mat.BONE).chisel().high(1.2);
        d.fill("M-20,6 C-18,16 -10,21 0,21 C10,21 18,16 20,6 C20,18 16,22 15,34 C14.4,39 11,39 10.6,34 C10,28 8,26 6,26 L-6,26 C-9,26 -8,31 -9,37 "
                + "C-9.8,42 -13,42 -13.6,37 C-14,28 -20,20 -20,6 Z", Mat.OBSIDIAN).bevel(4).fade(0.96);
        d.fill(leaf(12.8, 48, 7, 2.6, 0), Mat.OBSIDIAN);
        return d;
    }

    private static Relief goblin(final Style s) {
        final Relief d = new Relief();
        final Mat skin = Mat.GOBLIN;
        d.fill("M-22,-6 C-34,-14 -42,-26 -50,-28 C-48,-12 -40,6 -24,14 Z", skin).bevel(6);
        d.mirror().tone(-0.05);
        d.fill("M-24,-4 C-34,-10 -40,-18 -45,-22 C-42,-10 -36,2 -25,8 Z", Mat.FLESH).bevel(4).bare().tone(-0.16);
        d.mirror();
        d.fill("M0,-37 C18,-38 28,-24 28,-8 C28,8 18,24 9,36 C5,43 -5,43 -9,36 C-18,24 -28,8 -28,-8 C-28,-24 -18,-38 0,-37 Z", skin).bevel(15);
        d.fill("M-27,-17 C-18,-20 -8,-14 -2,-6 L-5,-1 C-12,-8 -20,-10 -27,-8 Z", skin).bevel(4).tone(0.10);
        d.mirror();
        d.hole("M-24,-8 C-17,-9 -9,-5 -6,1 C-12,5 -21,3 -24,-8 Z");
        d.hole("M24,-8 C17,-9 9,-5 6,1 C12,5 21,3 24,-8 Z");
        d.fill(oval(-14.6, -2, 4.4, 3.4), Mat.TOPAZ).bare().glow(0.5);
        d.mirror();
        d.fill(oval(-14, -2, 1.1, 3), Mat.INK).bare();
        d.mirror();
        d.fill("M-3,-6 L3,-6 C5,2 10,8 8,13 C5,17 -5,17 -8,13 C-10,8 -5,2 -3,-6 Z", skin).bevel(6).tone(0.12);
        d.hole("M-17,18 C-8,23 8,23 17,18 C14,28 7,33 0,33 C-7,33 -14,28 -17,18 Z");
        for (final double[] t : new double[][] {{-12, 20.4, 5}, {-6, 21.8, 7}, {0, 22, 5}}) {
            d.fill(poly(t[0] - 2.8, t[1], t[0] + 2.8, t[1] + 0.4, t[0], t[1] + t[2]), Mat.IVORY).outline(0.4);
            if (t[0] != 0) {
                d.mirror();
            }
        }
        d.fill(poly(-9, 31, -6, 24, -3.4, 32.4), Mat.IVORY).outline(0.4);
        d.mirror();
        d.fill(ring(-39, 2, 5, 2.8), Mat.GOLD).bevel(1.4);
        d.fill("M-10,-38 L-4,-47 L0,-39 L5,-48 L9,-38 Z", Mat.CLOTH_RED).bevel(3);
        return d;
    }

    private static Relief bull(final Style s) {
        final Relief d = new Relief();
        final Mat hide = Mat.HIDE;
        d.fill("M-22,-18 C-36,-16 -46,-24 -46,-47 C-38,-36 -30,-34 -16,-32 Z", Mat.IVORY).bevel(7);
        d.mirror();
        d.fill("M-20,-20 C-32,-18 -40,-12 -44,-4 C-34,-2 -26,-6 -20,-10 Z", hide).bevel(5).tone(-0.10);
        d.mirror();
        d.fill("M0,-36 C14,-37 26,-30 27,-18 C28,-6 20,2 17,14 C15,24 16,32 11,38 C7,43 -7,43 -11,38 C-16,32 -15,24 -17,14 "
                + "C-20,2 -28,-6 -27,-18 C-26,-30 -14,-37 0,-36 Z", hide).bevel(14);
        d.fill("M-15,-40 C-8,-46 8,-46 15,-40 C12,-30 8,-22 4,-26 C2,-18 -2,-18 -4,-26 C-8,-22 -12,-30 -15,-40 Z", Mat.DARK_WOOD).bevel(4);
        d.fill("M-26,-14 C-18,-17 -9,-12 -5,-5 L-8,-1 C-14,-7 -20,-8 -26,-7 Z", hide).bevel(4).tone(0.08);
        d.mirror();
        d.hole("M-22,-7 C-16,-8 -10,-4 -8,1 C-13,3 -20,1 -22,-7 Z");
        d.hole("M22,-7 C16,-8 10,-4 8,1 C13,3 20,1 22,-7 Z");
        d.fill(oval(-14.6, -2.2, 3, 2.4), Mat.FIRE).bare().glow(0.9);
        d.mirror();
        d.fill("M0,14 C11,13 17,20 16,29 C15,38 8,42 0,42 C-8,42 -15,38 -16,29 C-17,20 -11,13 0,14 Z", Mat.FLESH).bevel(9).tone(-0.14);
        d.hole("M-10,24 C-7,21 -4,23 -4,27 C-7,30 -10,28 -10,24 Z");
        d.hole("M10,24 C7,21 4,23 4,27 C7,30 10,28 10,24 Z");
        d.fill(ovalRing(0, 37, 8.6, 9, 5.4, 5.8), Mat.GOLD).bevel(1.8);
        return d;
    }

    private static Relief swords(final Style s) {
        final Relief d = new Relief();
        d.add(sword(Mat.STEEL, Mat.GOLD, Mat.LEATHER, s.gem), 1.02, 42, 0, 0);
        d.add(sword(Mat.STEEL, Mat.GOLD, Mat.LEATHER, s.gem), 1.02, -42, 0, 0);
        return d;
    }

    /** Una montanya con el corazon encendido por dentro. */
    private static Relief peak(final Style s) {
        final Relief d = new Relief();
        final Mat m = Mat.DARK_STONE;
        d.fill("M-51,45 L-33,10 L-24,16 L-3,-45 L7,-37 L24,2 L33,-6 L51,45 Z", m).bevel(6).outline(1.4);
        d.fill("M-3,-45 L7,-37 L24,2 L33,-6 L51,45 L20,45 L14,10 L3,-14 Z", m).tone(-0.20).bare().high(0.4);
        d.fill("M-33,10 L-24,16 L-18,0 L-14,18 L-26,45 L-51,45 Z", m).tone(0.12).bare().high(0.4);
        d.fill("M-3,-45 L-14,-13 L-8,-18 L-3,-8 L3,-17 L9,-10 L12,-26 L7,-37 Z", Mat.CLOTH_WHITE).bevel(4).tone(0.05);
        d.line("M-14,24 L-26,34 L-30,43 M14,24 L25,32 L28,43 M-1,40 L-3,47", 2.6, s.light).glow(0.8).outline(0.6).taper(0.35);
        final String h = "M0,42 C-15,27 -46,9 -46,-13 C-46,-35 -16,-43 0,-20 C16,-43 46,-35 46,-13 C46,9 15,27 0,42 Z";
        d.fill(h, s.metal).size(0.52, 0.52).move(0, 19).bevel(3.4);
        d.fill(h, s.light).size(0.38, 0.38).move(0, 19).glow(1);
        d.fill(h, Mat.LIGHT).size(0.17, 0.17).move(0, 18).bare().glow(0.4).fade(0.9);
        return d;
    }

    /** Un colgante: la gema en forma de gota, con su remolino, en la cadena. */
    private static Relief amulet(final Style s) {
        final Relief d = new Relief();
        for (int i = 0; i < 8; i++) {
            final double v = i / 7.0;
            d.fill(circle(-34 + 30 * Math.pow(v, 1.5), -47 + 30 * v, 3.3), i % 2 == 0 ? s.trim : s.metal).bevel(3).outline(0.9);
            d.mirror();
        }
        d.fill(ring(0, -17, 6, 3), s.trim).bevel(2.4);
        d.fill("M0,-14 C9,0 27,8 27,24 C27,40 14,49 0,49 C-14,49 -27,40 -27,24 C-27,8 -9,0 0,-14 Z", s.metal).bevel(6);
        d.fill("M0,-2 C7,8 20,13 20,25 C20,36 10,42 0,42 C-10,42 -20,36 -20,25 C-20,13 -7,8 0,-2 Z", s.gem).bevel(12);
        d.line("M1,25 C4,21 9,25 6,30 C1,36 -10,33 -10,24 C-10,15 4,11 12,19", 3, s.light).glow(0.7).outline(0).taper(0.3);
        d.fill(circle(1, 26, 2.6), Mat.LIGHT).bare().glow(0.5);
        d.line("M-14,20 C-12,13 -7,10 -3,6", 2, Mat.LIGHT).bare().glow(0).fade(0.6).taper(0.2);
        return d;
    }

    /** La copa de dos asas con la que se brinda por quien llega. */
    private static Relief cup(final Style s) {
        final Relief d = new Relief();
        d.line("M-24,-25 C-52,-31 -50,5 -17,2", 5.4, s.trim);
        d.mirror();
        d.fill("M-20,47 C-19,39 -8,38 -5,31 L5,31 C8,38 19,39 20,47 Q0,51 -20,47 Z", s.metal).bevel(6);
        d.fill("M-4,10 L4,10 L5.4,33 L-5.4,33 Z", s.metal).bevel(4);
        d.fill(oval(0, 20, 8, 4.6), s.trim).bevel(4.4);
        d.fill("M-27,-33 L27,-33 C29,-6 17,12 0,14 C-17,12 -29,-6 -27,-33 Z", s.metal).bevel(13);
        d.fill(round(-30, -38, 30, -30, 3.6), s.trim).bevel(4);
        d.fill("M0,42 C-15,27 -46,9 -46,-13 C-46,-35 -16,-43 0,-20 C16,-43 46,-35 46,-13 C46,9 15,27 0,42 Z", Mat.RUBY).size(0.25, 0.25).move(0, -11).bevel(6);
        d.line("M-20,-26 C-20,-12 -15,-2 -9,4", 2.2, Mat.LIGHT).bare().glow(0).fade(0.5).taper(0.2);
        for (final double[] p : new double[][] {{-13, -46, 5}, {3, -48, 6}, {17, -45, 4.4}}) {
            d.fill(star(p[0], p[1], 4, p[2], p[2] * 0.3, 0), s.light).glow(0.9).outline(0);
        }
        return d;
    }

    /** Un escudo redondo con el sol encima. */
    private static Relief sunShield(final Style s) {
        final Relief d = new Relief();
        d.fill(circle(0, 0, 47), s.metal).bevel(6);
        d.fill(circle(0, 0, 38.5), s.cloth).bevel(3);
        for (int i = 0; i < 16; i++) {
            final boolean big = i % 2 == 0;
            d.fill(big ? poly(-5.6, -14, 0, -36, 5.6, -14) : poly(-3.4, -14, 0, -27, 3.4, -14), Mat.GOLD).chisel().outline(1).turn(i * 22.5);
        }
        d.fill(circle(0, 0, 16.5), Mat.GOLD).bevel(12);
        d.fill(circle(0, 0, 8), s.light).glow(0.7).outline(0.8);
        for (int i = 0; i < 8; i++) {
            d.fill(circle(0, -42.6, 2.3), s.trim).outline(0.7).turn(i * 45 + 22.5);
        }
        return d;
    }

    /** La huella de una zarpa: el pelo, las almohadillas y las cuatro unyas. */
    private static Relief claws(final Style s) {
        final Relief d = new Relief();
        final Mat fur = Mat.HIDE;
        final Mat pad = Mat.INK.toward(0xFF5A2A26, 0.55);
        for (final double[] c : new double[][] {{39, -16, 30, 0.92}, {15, -31, 8, 1.06}}) {
            d.fill("M-5,3 C-6,-6 -4,-14 2,-20 C6,-13 6,-5 5,3 Z", Mat.IVORY).bevel(6).size(c[3], c[3]).turn(c[2]).move(c[0], c[1]);
            d.mirror();
        }
        d.fill("M0,-7 C19,-8 34,6 37,23 C39,41 20,50 0,46 C-20,50 -39,41 -37,23 C-34,6 -19,-8 0,-7 Z", fur).bevel(12);
        for (final double[] c : new double[][] {{34, -3, 26, 11.5, 16}, {13.5, -17, 8, 12, 17.5}}) {
            d.fill(oval(0, 0, c[3], c[4]), fur).bevel(9).turn(c[2]).move(c[0], c[1]).tone(0.05);
            d.mirror();
        }
        for (final double[] c : new double[][] {{34, -2, 26, 6.2, 9}, {13.5, -16, 8, 6.6, 10}}) {
            d.fill(oval(0, 0, c[3], c[4]), pad).bevel(5).turn(c[2]).move(c[0], c[1]);
            d.mirror();
        }
        d.fill("M0,6 C11,5 23,15 25,27 C26,38 12,39 0,34 C-12,39 -26,38 -25,27 C-23,15 -11,5 0,6 Z", pad).bevel(9);
        d.cut("M-31,16 L-27,21 M31,16 L27,21 M-26,41 L-23,36 M26,41 L23,36 M0,44 L0,39", 1.1).fade(0.7);
        return d;
    }

    /** La cabeza de un tiranosaurio, de perfil y con la boca abierta. */
    private static Relief track(final Style s) {
        final Relief d = new Relief();
        final Mat skin = Mat.SCALES_GREEN.toward(0xFFC08A34, 0.42);
        // Por dentro de la boca, y los dientes de abajo por detras del labio.
        d.fill("M10,6 L-42,-4 L-38,22 C-20,22 -4,20 12,18 Z", Mat.CLOTH_RED).tone(-0.25).outline(0);
        d.fill("M-34,17 C-24,12 -8,12 4,16 C-8,21 -24,22 -34,20 Z", Mat.CLOTH_RED).bevel(3).tone(0.12).outline(0.6);
        for (final double[] c : new double[][] {{-35, 21, 9}, {-27, 21, 7.5}, {-19, 20.5, 7}, {-11, 20, 6.4}}) {
            d.fill(poly(c[0] - 3, c[1] + 2, c[0], c[1] - c[2], c[0] + 3, c[1] + 2), Mat.IVORY).bevel(2.4).outline(0.8);
        }
        d.fill("M13,7 C4,14 -16,19 -37,18 C-43,19 -45,25 -40,29 C-26,36 -2,37 15,31 C22,25 22,14 13,7 Z", skin).bevel(7).tone(-0.10);
        for (final double[] c : new double[][] {{-43, -3, 10}, {-35, -2, 9}, {-27, -1, 10.5}, {-19, 0, 8.5}, {-11, 1.4, 7}}) {
            d.fill(poly(c[0] - 3.4, c[1] - 3, c[0], c[1] + c[2], c[0] + 3.4, c[1] - 3), Mat.IVORY).bevel(2.4).outline(0.8);
        }
        d.fill("M-49,-9 C-52,-20 -45,-28 -35,-30 C-28,-32 -23,-33 -19,-38 C-11,-46 4,-45 11,-38 C27,-35 41,-20 46,-2 C50,14 51,32 49,47 "
                + "L17,47 C20,34 16,20 6,10 C0,5 -4,3 -10,3 L-44,-2 C-47,-3 -48,-6 -49,-9 Z", skin).bevel(13);
        // La ceja, que es lo que le da la mala leche, el ojo y el morro.
        d.fill("M-24,-30 C-16,-39 -2,-41 8,-34 C4,-30 -4,-30 -10,-28 C-15,-26 -20,-26 -24,-30 Z", skin).bevel(5).tone(0.12);
        d.fill(oval(-6, -23.5, 6, 4.8), Mat.TOPAZ).glow(0.5).outline(1.2);
        d.fill(oval(-7, -23.5, 1.5, 4.2), Mat.INK).flat().bare();
        d.hole(oval(-42, -20, 2.6, 2));
        d.cut("M-38,-12 C-30,-15 -22,-15 -14,-12 M-10,3 C-4,-2 2,-3 8,-1", 1.3).fade(0.8);
        d.fill("M22,-28 C20,-20 22,-12 27,-6 C30,-14 29,-22 22,-28 Z M34,-18 C31,-8 33,2 38,8 C41,-2 40,-10 34,-18 Z M42,2 C38,12 39,22 43,28 C46,18 46,10 42,2 Z",
                Mat.INK.toward(0xFF3A4A22, 0.5)).bare().fade(0.75).high(0.2);
        return d;
    }

    private static Relief sliver(final Style s) {
        final Relief d = new Relief();
        final Mat c = Mat.CHITIN;
        // La cola, los dos garfios y la cresta.
        d.line("M2,10 C14,22 16,36 0,46", 8.4, c).taper(0.35);
        d.fill("M-6,2 C-22,-6 -40,2 -44,26 C-36,14 -26,12 -20,18 C-18,28 -22,36 -28,42 C-12,38 -4,24 -4,12 Z", c).bevel(6);
        d.fill("M6,2 C22,-6 40,2 44,26 C36,14 26,12 20,18 C18,28 22,36 28,42 C12,38 4,24 4,12 Z", c).bevel(6).tone(-0.06);
        d.fill("M0,-49 C8,-36 18,-22 15,-6 C13,6 7,16 0,18 C-7,16 -13,6 -15,-6 C-18,-22 -8,-36 0,-49 Z", c).bevel(12).tone(0.05);
        d.cut("M0,-44 L0,-14 M-6,-32 C-9,-22 -9,-14 -7,-8 M6,-32 C9,-22 9,-14 7,-8", 1.3);
        d.fill("M-12,-6 C-8,-8 -4,-4 -3,1 C-7,2 -11,0 -12,-6 Z", Mat.VENOM).glow(0.8).outline(0.6);
        d.mirror();
        d.cut("M-6,8 C-2,11 2,11 6,8 M-4,12 C-1,14 1,14 4,12", 1.1);
        return d;
    }

    private static Relief kraken(final Style s) {
        final Relief d = new Relief();
        final Mat flesh = Mat.CHITIN.toward(0xFF8C93C8, 0.45);
        for (final double[] t : new double[][] {{0, 0}, {1, 0}, {2, 0}}) {
            final String p = t[0] == 0 ? "M-20,4 C-36,10 -44,24 -36,38 C-32,44 -25,42 -27,36"
                    : t[0] == 1 ? "M-11,10 C-18,24 -22,34 -14,45 C-9,49 -5,44 -9,40" : "M-3,12 C-4,24 4,32 1,46";
            d.line(p, t[0] == 2 ? 7 : 8, flesh).taper(0.4).tone(-0.06);
            if (t[0] != 2) {
                d.mirror();
            }
        }
        d.fill("M0,-47 C22,-47 33,-30 32,-10 C31,4 24,14 14,16 C6,18 -6,18 -14,16 C-24,14 -31,4 -32,-10 C-33,-30 -22,-47 0,-47 Z", flesh)
                .bevel(16);
        // La cresta de hueso: tres puas y un ceno liso.  En zigzag parecia una cascara de huevo.
        d.fill("M-33,-14 C-40,-28 -38,-41 -30,-50 C-28,-41 -22,-38 -14,-39 C-8,-41 -3,-45 0,-51 C3,-45 8,-41 14,-39 C22,-38 28,-41 30,-50 "
                + "C38,-42 40,-28 33,-14 C27,-25 12,-29 0,-22 C-12,-29 -27,-25 -33,-14 Z", Mat.BONE).bevel(7);
        d.cut("M0,-46 L0,-28 M-29,-43 C-31,-34 -30,-28 -27,-24 M29,-43 C31,-34 30,-28 27,-24 M-13,-36 L-12,-29 M13,-36 L12,-29", 1.3);
        final Relief.Part eye = d.fill("M-22,-7 C-12,-20 12,-20 22,-7 C12,6 -12,6 -22,-7 Z", Mat.IVORY).bevel(6).tone(-0.10);
        d.fill(circle(0, -7, 9.4), Mat.FIRE).in(eye).glow(0.7).bare();
        d.fill(oval(0, -7, 2.6, 8.6), Mat.INK).bare().in(eye);
        d.fill(circle(-3.4, -11, 2), Mat.LIGHT).bare().glow(0);
        d.cut("M-14,9 L-12,14 M-7,11 L-6,16 M0,11.6 L0,17 M7,11 L6,16 M14,9 L12,14", 1.4);
        return d;
    }

    /** El que sale cuando no hay otro: una piedra con su runa. */
    private static Relief sigil(final Style s) {
        final Relief d = new Relief();
        d.fill("M-12,-46 L16,-45 L38,-28 L46,-2 L38,26 L18,43 L-14,46 L-37,29 L-46,2 L-38,-27 Z", Mat.STONE).bevel(8);
        d.fill(ring(0, 0, 32, 28.4), s.metal).bevel(1.8);
        d.line("M0,-21 L0,21 M-14,-10 L0,-21 L14,-10 M-14,12 L14,-2 M-8,21 L8,21", 4.2, s.light).glow(0.9).outline(0.5);
        for (int i = 0; i < 4; i++) {
            d.fill("M0,-37 L3.6,-31 L0,-25 L-3.6,-31 Z", s.gem).chisel().turn(i * 90);
        }
        if (s.gem == Mat.EMERALD) {
            d.fill("M-46,4 C-40,-2 -34,6 -28,4 C-24,14 -32,20 -26,28 C-32,32 -40,26 -42,18 Z", Mat.LEAF).bevel(4);
            d.fill("M20,-44 C28,-40 26,-32 34,-30 C40,-26 42,-20 44,-14 C36,-14 32,-22 26,-26 C20,-30 16,-38 20,-44 Z", Mat.LEAF).bevel(4);
        }
        return d;
    }
}
