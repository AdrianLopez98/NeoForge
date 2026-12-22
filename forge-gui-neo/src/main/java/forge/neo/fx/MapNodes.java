package forge.neo.fx;

import static forge.neo.fx.Shapes.arc;
import static forge.neo.fx.Shapes.circle;
import static forge.neo.fx.Shapes.oval;
import static forge.neo.fx.Shapes.rect;
import static forge.neo.fx.Shapes.round;
import static forge.neo.fx.Shapes.star;

/**
 * <b>Los nodos del mapa de Ascenso</b>: que hay en cada parada, de un vistazo.
 * Con el estandar de la casa ({@link Relief}); a 30-60 px mandan la silueta y
 * el material, no el detalle.
 *
 * <p>El menu principal NO lleva este estilo: alli los dibujos son una linea fina
 * y se quedan asi (Ana, 22-12-2026: <i>"me gustaba mas ... minimalista"</i>).
 */
public final class MapNodes {

    private MapNodes() {
    }

    /** El dibujo de esa clase de nodo ({@code AscentNode.Kind}). */
    public static Relief of(final String kind) {
        switch (kind) {
            case "COMBAT": return swords(Mat.STEEL, Mat.GOLD, Mat.RUBY);
            case "ELITE": return Emblems.skullHead(Mat.BONE, Mat.FIRE);
            case "REST": return campfire();
            case "SHOP": return stall();
            case "TREASURE": return chest();
            case "EVENT": return question();
            case "MELEE": return table();
            default: return Emblems.draw("CROWN", Emblems.style("BOSS", null));
        }
    }

    private static Relief swords(final Mat blade, final Mat guard, final Mat gem) {
        final Relief d = new Relief();
        final Relief one = Emblems.sword(blade, guard, Mat.LEATHER, gem);
        d.add(one, 1.06, 42, 0, 0);
        d.add(one, 1.06, -42, 0, 0);
        return d;
    }

    private static Relief campfire() {
        final Relief d = new Relief();
        for (final double[] s : new double[][] {{-32, 38, 7}, {-18, 43, 6.4}, {0, 45, 7}, {18, 43, 6.4}, {32, 38, 7}}) {
            d.fill(oval(s[0], s[1], s[2], s[2] * 0.72), Mat.STONE);
        }
        d.line("M-28,36 L22,22", 9, Mat.WOOD);
        d.line("M28,36 L-22,22", 9, Mat.WOOD);
        d.fill("M0,30 C-22,30 -31,14 -27,-4 C-25,-16 -17,-20 -16,-31 C-9,-27 -7,-20 -7,-14 C-1,-22 5,-34 0,-47 C17,-38 22,-22 20,-12 "
                + "C24,-15 25,-19 25,-23 C31,-12 32,0 28,12 C23,24 13,30 0,30 Z", Mat.FIRE).tone(-0.12);
        d.fill("M1,29 C-12,29 -19,18 -15,5 C-12,-4 -5,-5 -4,-16 C5,-10 9,-3 9,4 C12,2 13,-1 13,-4 C18,4 18,15 13,22 C10,27 6,29 1,29 Z",
                Mat.FIRE).tone(0.18).glow(0).bare();
        return d;
    }

    private static Relief stall() {
        final Relief d = new Relief();
        d.line("M-36,-14 L-36,46 M36,-14 L36,46", 5.4, Mat.WOOD);
        d.fill(rect(-34, -6, 34, 24), Mat.CLOTH_DARK).bare().tone(-0.2);
        d.fill("M-40,20 L40,20 L40,28 L-40,28 Z", Mat.WOOD).bevel(3).tone(0.08);
        d.fill("M-37,28 L37,28 L37,46 L-37,46 Z", Mat.WOOD).bevel(3).tone(-0.05);
        d.cut("M-18,29 L-18,45 M0,29 L0,45 M18,29 L18,45", 1.2);
        d.fill("M-30,20 C-32,10 -26,8 -26,4 L-20,4 C-20,8 -14,10 -16,20 Z", Mat.RUBY);
        d.fill("M-2,20 C-9,14 -6,6 1,5 L0,1 L10,1 L9,5 C16,6 19,14 12,20 Z", Mat.LEATHER).bevel(6);
        d.fill(circle(5, 13, 4), Mat.GOLD);
        d.fill("M19,20 L22,6 L31,6 L33,20 Z", Mat.EMERALD);
        // El toldo a rayas, con su borde ondulado.
        final Mat[] m = {Mat.CLOTH_RED, Mat.CLOTH_WHITE};
        for (int i = 0; i < 6; i++) {
            final double x0 = -46 + i * 92 / 6.0;
            final double x1 = x0 + 92 / 6.0;
            final double t0 = -33 + i * 11;
            d.fill("M" + t0 + ",-44 L" + (t0 + 11) + ",-44 L" + x1 + ",-14 C" + x1 + ",-3 " + x0 + ",-3 " + x0 + ",-14 Z", m[i % 2]).bevel(4)
                    .outline(0.8);
        }
        d.fill(round(-35, -48, 35, -41, 3), Mat.WOOD).bevel(3);
        return d;
    }

    private static Relief chest() {
        final Relief d = new Relief();
        d.fill(round(-42, -2, 42, 42, 4), Mat.WOOD).bevel(6);
        d.cut("M-40,13 L40,13 M-40,28 L40,28", 1.2);
        d.fill("M-44,-2 C-44,-30 -30,-40 0,-40 C30,-40 44,-30 44,-2 Z", Mat.WOOD).bevel(12).tone(0.06);
        d.cut("M-40,-14 C-20,-20 20,-20 40,-14 M-33,-27 C-14,-32 14,-32 33,-27", 1.2);
        for (final double x : new double[] {-33, 25}) {
            d.fill("M" + x + ",-34 L" + (x + 8) + ",-37 L" + (x + 8) + ",43 L" + x + ",43 Z", Mat.GOLD).bevel(3);
        }
        d.fill(round(-45, -6, 45, 4, 2), Mat.GOLD).bevel(3);
        d.fill("M-11,-11 L11,-11 L11,8 C11,16 5,19 0,20 C-5,19 -11,16 -11,8 Z", Mat.GOLD).bevel(4).tone(0.05);
        d.hole("M0,-5 C5,-5 6,1 3,3 L5,12 L-5,12 L-3,3 C-6,1 -5,-5 0,-5 Z");
        for (final double x : new double[] {-29, 29}) {
            d.fill(circle(x, 34, 2.2), Mat.BRONZE).outline(0.5);
            d.fill(circle(x, -22, 2.2), Mat.BRONZE).outline(0.5);
        }
        return d;
    }

    private static Relief question() {
        final Relief d = new Relief();
        d.line("M-18,-20 C-18,-44 20,-46 20,-20 C20,-3 0,-5 0,15", 13, Mat.GOLD).bevel(6);
        d.fill(circle(0, 36, 8.6), Mat.AMETHYST);
        for (final double[] s : new double[][] {{-32, -36, 7}, {34, 6, 6}, {-26, 22, 5}}) {
            d.fill(star(s[0], s[1], 4, s[2], s[2] * 0.2, 0), Mat.LIGHT).bare().glow(0.6);
        }
        return d;
    }

    private static Relief table() {
        final Relief d = new Relief();
        final Mat[] m = {Mat.CLOTH_RED, Mat.CLOTH_BLUE, Mat.LEAF, Mat.CLOTH_VIOLET};
        for (int i = 0; i < 4; i++) {
            final double a = Math.toRadians(45 + i * 90);
            d.fill(circle(Math.sin(a) * 43, -Math.cos(a) * 43, 11.5), Mat.WOOD).bevel(3).tone(-0.10);
            d.fill(circle(Math.sin(a) * 43, -Math.cos(a) * 43, 8.6), m[i]).bevel(6).outline(0.6);
        }
        d.fill(circle(0, 0, 30), Mat.WOOD).bevel(4);
        d.fill(circle(0, 0, 25), Mat.LEAF).flat().tone(-0.14).outline(0.7);
        d.cut(arc(0, 0, 21, 0, 359), 0.9).fade(0.6);
        for (int i = 0; i < 4; i++) {
            d.fill(round(-3.6, -19, 3.6, -9, 1), Mat.IVORY).bevel(1).turn(i * 90 + 45).outline(0.6);
        }
        d.fill("M0,-5.4 L5.4,0 L0,5.4 L-5.4,0 Z", Mat.TOPAZ).chisel();
        return d;
    }
}
