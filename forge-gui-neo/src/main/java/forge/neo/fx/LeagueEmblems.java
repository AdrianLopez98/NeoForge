package forge.neo.fx;

import static forge.neo.fx.Shapes.circle;
import static forge.neo.fx.Shapes.leaf;
import static forge.neo.fx.Shapes.oval;
import static forge.neo.fx.Shapes.poly;
import static forge.neo.fx.Shapes.star;

/**
 * Los emblemas de las seis ligas ({@code forge.neo.league}), con el estandar de
 * {@code DIBUJOS.md}. Suben contando algo: el escudo pelado de Bronce gana una
 * espada en Plata, laureles en Oro y alas en Platino; en Diamante el escudo ya es la
 * piedra, y en Leyenda no queda escudo, solo la corona con el sol detras. Se
 * distinguen por la silueta, no solo por el color.
 */
public final class LeagueEmblems {

    public static final int COUNT = 6;

    private static final String SHIELD = "M0,-40 C12,-34 24,-32 35,-33 C37,-6 29,24 0,42 C-29,24 -37,-6 -35,-33 C-24,-32 -12,-34 0,-40 Z";
    private static final Mat PLATINUM = Mat.SILVER.toward(0xFF63C7C9, 0.42);

    private LeagueEmblems() {
    }

    /** El de esa liga: 0 es Bronce y 5, Leyenda. */
    public static Relief of(final int division) {
        switch (division) {
            case 0:
                return bronze();
            case 1:
                return silver();
            case 2:
                return gold();
            case 3:
                return platinum();
            case 4:
                return diamond();
            default:
                return legend();
        }
    }

    /** Redondo, de soldado raso: madera, aro y clavos. */
    private static Relief bronze() {
        final Relief d = new Relief();
        d.fill(circle(0, 0, 41), Mat.BRONZE).bevel(6);
        d.fill(circle(0, 0, 32), Mat.WOOD).bevel(4);
        d.cut("M-11,-30 L-11,30 M11,-30 L11,30", 1.2);
        d.fill(poly(-32, -6, 32, -6, 32, 6, -32, 6), Mat.BRONZE).bevel(3);
        d.fill(circle(0, 0, 13), Mat.BRONZE).bevel(12);
        for (int i = 0; i < 8; i++) {
            d.fill(circle(0, -36.5, 2.4), Mat.GOLD).turn(22.5 + i * 45);
        }
        return d;
    }

    /** Ya con forma de escudo, y una espada delante. */
    private static Relief silver() {
        final Relief d = new Relief();
        d.fill(SHIELD, Mat.SILVER).bevel(6);
        d.fill(SHIELD, Mat.CLOTH_BLUE).size(0.80, 0.80).bevel(7).high(0.7);
        sword(d, Mat.SILVER, Mat.GOLD, 0);
        return d;
    }

    /** El escudo entre dos ramas de laurel, con una estrella. */
    private static Relief gold() {
        final Relief d = new Relief();
        final Relief wreath = new Relief();
        laurel(wreath, Mat.GOLD);
        d.add(wreath, 0.93, 0, 0, 0);
        d.add(plain(Mat.GOLD, Mat.CLOTH_RED), 0.80, 0, 0, -4);
        d.fill(star(0, -8, 5, 17, 7.2, 0), Mat.GOLD).chisel();
        return d;
    }

    /** Alas a los lados y dos espadas cruzadas detras. */
    private static Relief platinum() {
        final Relief d = new Relief();
        final Relief one = new Relief();
        for (int i = 0; i < 5; i++) {
            one.fill(leaf(-12 - i * 1.2, 14 - i * 7.5, 40 - i * 2.2, 7.4, -84 + i * 15), PLATINUM).bevel(4).tone(-0.05 + i * 0.03);
        }
        d.add(one, 1, 0, 0, 0);
        d.add(one.flip(), 1, 0, 0, 0);
        d.add(plain(PLATINUM, Mat.CLOTH_DARK), 0.74, 0, 0, 2);
        d.fill(poly(0, -19, 13, -2, 0, 20, -13, -2), Mat.SAPPHIRE).chisel();
        return d;
    }

    /** La piedra, tallada, en un engaste de puntas. */
    private static Relief diamond() {
        final Relief d = new Relief();
        for (int i = 0; i < 6; i++) {
            d.fill(poly(-9, -30, 0, -49, 9, -30), i % 2 == 0 ? Mat.SAPPHIRE_STEEL : Mat.SILVER).chisel().turn(i * 60);
        }
        final String stone = poly(-19, -31, 19, -31, 36, -9, 0, 38, -36, -9);
        d.fill(stone, Mat.SAPPHIRE_STEEL).bevel(4).size(1.12, 1.12);
        final Mat g = Mat.DIAMOND.toward(0xFF6FC3FF, 0.30);
        d.fill(stone, g).outline(1.0).tone(-0.15);
        facet(d, g, 0.30, -19, -31, -36, -9, -15, -9);
        facet(d, g, 0.42, -19, -31, 0, -31, -15, -9);
        facet(d, g, 0.20, 0, -31, 15, -9, -15, -9);
        facet(d, g, 0.10, 0, -31, 19, -31, 15, -9);
        facet(d, g, -0.02, 19, -31, 36, -9, 15, -9);
        facet(d, g, 0.10, -36, -9, -15, -9, 0, 38);
        facet(d, g, 0.24, -15, -9, 15, -9, 0, 38);
        facet(d, g, -0.20, 15, -9, 36, -9, 0, 38);
        d.fill(star(-17, -20, 4, 9, 1.5, 0), Mat.LIGHT).bare().glow(0.4);
        return d;
    }

    /** La corona, con el sol detras. */
    private static Relief legend() {
        final Relief d = new Relief();
        for (int i = 0; i < 12; i++) {
            d.fill(poly(-5, -20, 0, i % 2 == 0 ? -51 : -41, 5, -20), i % 2 == 0 ? Mat.VIOLET_STEEL : Mat.GOLD)
                    .chisel().turn(i * 30);
        }
        d.fill(circle(0, 0, 31), Mat.VIOLET_STEEL).bevel(5);
        d.fill(circle(0, 0, 25.5), Mat.CLOTH_VIOLET).bevel(5).high(0.6);
        final Relief crown = new Relief();
        crown.fill("M-39,24 L-46,-16 L-26,3 L-15,-30 L0,-3 L15,-30 L26,3 L46,-16 L39,24 Q0,38 -39,24 Z", Mat.GOLD).bevel(9);
        crown.fill("M-41,16 Q0,31 41,16 L39,33 Q0,49 -39,33 Z", Mat.GOLD).flat();
        crown.cut("M-40,20 Q0,35 40,20 M-39,29.5 Q0,45 39,29.5", 0.9);
        crown.fill(oval(0, 31.5, 7.5, 6), Mat.AMETHYST).bevel(5);
        for (final double[] c : new double[][] {{-15, -32, 6}, {-46, -18, 5.4}}) {
            crown.fill(circle(c[0], c[1], c[2]), Mat.AMETHYST);
            crown.mirror();
        }
        d.add(crown, 0.66, 0, 0, -3);
        return d;
    }

    private static Relief plain(final Mat edge, final Mat field) {
        final Relief d = new Relief();
        d.fill(SHIELD, edge).bevel(6);
        d.fill(SHIELD, field).size(0.80, 0.80).bevel(7).high(0.7);
        return d;
    }

    private static void sword(final Relief d, final Mat blade, final Mat hilt, final double deg) {
        d.fill(poly(-5, -40, 0, -50, 5, -40, 5, 18, -5, 18), blade).chisel().turn(deg);
        d.fill("M-17,17 Q0,12 17,17 L16,23 Q0,19 -16,23 Z", hilt).bevel(3).turn(deg);
        d.fill(poly(-3.4, 21, 3.4, 21, 3, 37, -3, 37), Mat.LEATHER).bevel(3).turn(deg);
        d.fill(circle(0, 40.5, 5), hilt).bevel(5).turn(deg);
    }

    /** Dos ramas que se juntan abajo. */
    private static void laurel(final Relief d, final Mat m) {
        final Relief one = new Relief();
        one.line("M-3,45 C-30,40 -47,16 -42,-20", 3, m);
        final double[][] at = {{-14, 42, -100}, {-25, 35, -82}, {-34, 25, -62}, {-40, 12, -44}, {-43, -2, -28}, {-42, -16, -10}};
        for (final double[] a : at) {
            one.fill(leaf(a[0], a[1], 19, 5.4, a[2]), m).bevel(3).tone(0.04);
            one.fill(leaf(a[0], a[1], 15, 4.4, a[2] + 72), m).bevel(3).tone(-0.06);
        }
        d.add(one, 1, 0, 0, 0);
        d.add(one.flip(), 1, 0, 0, 0);
    }

    private static void facet(final Relief d, final Mat m, final double tone, final double... p) {
        d.fill(poly(p), m).flat().high(0.25).tone(tone).bare().glow(0);
        d.cut(poly(p), 0.6).fade(0.5);
    }
}
