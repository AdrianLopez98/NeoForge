package forge.neo.fx;

import static forge.neo.fx.Shapes.arc;
import static forge.neo.fx.Shapes.circle;
import static forge.neo.fx.Shapes.gear;
import static forge.neo.fx.Shapes.leaf;
import static forge.neo.fx.Shapes.line;
import static forge.neo.fx.Shapes.oval;
import static forge.neo.fx.Shapes.poly;
import static forge.neo.fx.Shapes.ring;
import static forge.neo.fx.Shapes.round;
import static forge.neo.fx.Shapes.star;

import forge.neo.match.SignatureSprite;

/**
 * <b>Los objetos que vuelan en los efectos</b>: hojas, monedas, murcielagos,
 * calaveras. Se dibujan con el estandar de la casa ({@link Relief}), igual que
 * una reliquia, pero pensados para verse a 30-120 px y <b>moviendose</b>: pocas
 * piezas, gordas, y el contorno oscuro que las separa de la mesa.
 *
 * <p>La caja es la de {@link Relief} (centro en el 0,0, de -50 a 50). Lo que
 * reusa el trazado de {@link SignatureSprite}, que tiene la base en el (0,0) y la
 * punta en -100, lo baja 50 con {@code move(0, 50)}.
 */
final class SpriteArt {

    private SpriteArt() {
    }

    /** El dibujo de esa pieza, o {@code null} si no es un objeto. */
    static Relief of(final SignatureSprite s, final String name) {
        switch (name) {
            case "mapleLeaf": return maple(s);
            case "leafGreen": return leafGreen();
            case "bat": return bat();
            case "bloodDrop": return drop(BLOOD);
            case "waterDrop": return drop(WATER);
            case "oilDrop": return drop(OIL);
            case "inkDrop": return drop(CREAM);
            case "inkDropRed": return drop(BLOOD);
            case "rock": return rock();
            case "rockHot": return rockHot();
            case "moth": return moth();
            case "faeWing": return faeWing();
            case "cardBack": return cardBack();
            case "shuriken": return shuriken();
            case "coin": return coin();
            case "gear": return cog();
            case "crown": return crown();
            case "shield": return shield();
            case "acorn": return acorn();
            case "scarab": return scarab();
            case "ring": return ringBand();
            case "musicNote": return note();
            case "straw": return straw();
            case "paw": return paw();
            case "die": return die();
            case "apple": return apple();
            case "lilyPad": return lily();
            case "sprout": return sprout();
            case "egg": return egg();
            case "blitzball": return ball();
            case "heart": return heart();
            case "skull": return Emblems.skullHead(Mat.BONE, Mat.VENOM);
            case "pumpkinBomb": return pumpkin();
            case "boomerang": return boomerang();
            case "clock": return clock();
            case "shard": return shard(Mat.ICE);
            case "shardGold": return shard(Mat.GOLD);
            default: return null;
        }
    }

    // ------------------------------------------------------------------
    //  Materiales de aqui
    // ------------------------------------------------------------------

    private static final Mat BLOOD = wet(0xFF22020A, 0xFF6E0711, 0xFFBE1420, 0xFFFF6A62, 0xFFFFE6E0);
    private static final Mat WATER = wet(0xFF0A2C5A, 0xFF1D69B4, 0xFF4CAEEC, 0xFFB2E6FF, 0xFFFFFFFF);
    private static final Mat OIL = wet(0xFF08060F, 0xFF1B1530, 0xFF43386C, 0xFFA48EE8, 0xFFFFFFFF);
    private static final Mat CREAM = wet(0xFF6E6452, 0xFFB4A88E, 0xFFEAE0CC, 0xFFFFFAF0, 0xFFFFFFFF);
    private static final Mat MAPLE = Mat.LEAF.toward(0xFFE2431E, 0.94);
    private static final Mat WING = Mat.LEATHER.toward(0xFF7E1D3C, 0.80);
    private static final Mat FUR = Mat.HIDE.toward(0xFF3E2030, 0.72);
    private static final Mat FAIRY = Mat.ICE.toward(0xFFB49AF0, 0.55);
    private static final Mat PINK = Mat.CLOTH_RED.toward(0xFFF07A98, 0.7);

    private static Mat wet(final int... r) {
        return Mat.wet(r[0], r[1], r[2], r[3], r[4]);
    }

    // ------------------------------------------------------------------
    //  Hojas y bichos
    // ------------------------------------------------------------------

    private static Relief maple(final SignatureSprite s) {
        final Relief d = new Relief();
        d.line("M0,34 L1,49", 3, MAPLE).tone(-0.2);
        d.fill(s.path, MAPLE).move(0, 50).bevel(9).high(0.85);
        d.cut("M0,50 L0,-34 M0,30 L-32,16 M0,30 L32,16 M0,22 L-36,-2 M0,22 L36,-2 M0,8 L-23,-17 M0,8 L23,-17", 1.7)
                .fade(0.85);
        return d;
    }

    private static Relief leafGreen() {
        final Relief d = new Relief();
        d.line("M0,40 L1,49", 3, Mat.LEAF).tone(-0.15);
        d.fill("M0,44 C-31,22 -29,-20 2,-49 C31,-18 31,22 0,44 Z", Mat.LEAF).bevel(16);
        d.fill("M1,43 C31,22 31,-18 2,-49 C5,-16 4,16 1,43 Z", Mat.LEAF).tone(-0.12).bare().bevel(12);
        d.cut("M0,46 C4,14 4,-16 2,-42", 2);
        d.cut("M2,28 L-15,13 M3,12 L-19,-6 M4,-6 L-13,-22 M2,28 L17,16 M4,12 L21,-3 M4,-6 L17,-20", 1.1).fade(0.75);
        return d;
    }

    private static Relief bat() {
        final Relief d = new Relief();
        // Las alas: los dedos y la membrana festoneada entre ellos.
        d.fill("M-5,-4 C-12,-22 -26,-30 -40,-26 C-50,-23 -58,-12 -59,4 C-52,-4 -45,-5 -40,1 C-36,-5 -29,-4 -25,5 "
                + "C-21,-1 -13,0 -7,10 Z", WING).bevel(5).high(0.8);
        d.mirror().tone(-0.06);
        d.cut("M-8,-6 C-20,-22 -30,-25 -41,-24 M-41,-24 L-58,2 M-41,-24 L-40,0 M-38,-24 L-25,4", 1.7);
        d.cut("M8,-6 C20,-22 30,-25 41,-24 M41,-24 L58,2 M41,-24 L40,0 M38,-24 L25,4", 1.7);
        d.fill("M0,-14 C9,-14 10,0 7,10 C5,18 2,22 0,25 C-2,22 -5,18 -7,10 C-10,0 -9,-14 0,-14 Z", FUR).bevel(9);
        d.fill("M-9,-12 L-10,-27 L-3,-20 L3,-20 L10,-27 L9,-12 C7,-5 -7,-5 -9,-12 Z", FUR).bevel(5).tone(0.06);
        d.fill(circle(-3.8, -13.5, 1.7), Mat.FIRE).outline(0).glow(0.6);
        d.mirror();
        // Con las alas abiertas no cabia: se le cortaban las puntas.
        return new Relief().add(d, 0.94, 0, 0, 0);
    }

    private static Relief moth() {
        final Relief d = new Relief();
        final Mat wing = Mat.PARCHMENT.toward(0xFFA99A76, 0.6);
        d.fill("M-3,2 C-18,2 -34,10 -36,24 C-37,36 -22,40 -14,30 C-8,22 -4,14 -3,2 Z", wing).bevel(5).tone(-0.10);
        d.mirror();
        d.fill("M-3,-6 C-14,-30 -40,-42 -54,-32 C-58,-16 -44,4 -26,8 C-14,10 -6,6 -3,4 Z", wing).bevel(5);
        d.mirror();
        // Los ojos de las alas, que alumbran.
        d.fill(circle(-34, -16, 7.4), Mat.INK).flat();
        d.mirror();
        d.fill(circle(-34, -16, 4.6), Mat.VENOM).glow(0.9);
        d.mirror();
        d.fill(circle(-22, 24, 3.6), Mat.VENOM).glow(0.7);
        d.mirror();
        d.cut("M-6,-6 L-48,-30 M-6,-2 L-46,-8 M-6,2 L-30,4 M6,-6 L48,-30 M6,-2 L46,-8 M6,2 L30,4", 1).fade(0.8);
        d.line("M-2,-16 C-6,-28 -14,-32 -20,-30 M2,-16 C6,-28 14,-32 20,-30", 1.8, FUR);
        d.fill("M0,-20 C7,-20 7,-8 5,2 C4,14 2,22 0,28 C-2,22 -4,14 -5,2 C-7,-8 -7,-20 0,-20 Z", Mat.HIDE).bevel(6);
        return d;
    }

    private static Relief faeWing() {
        final Relief d = new Relief();
        d.fill("M-2,2 C-16,2 -34,12 -34,28 C-32,40 -16,36 -10,26 C-6,18 -3,10 -2,2 Z", FAIRY).fade(0.80).bevel(8);
        d.mirror();
        d.fill("M-2,-2 C-10,-30 -36,-48 -52,-38 C-58,-20 -40,2 -20,6 C-10,8 -4,4 -2,-2 Z", FAIRY).fade(0.86).bevel(10);
        d.mirror();
        d.cut("M-3,-2 L-48,-36 M-3,0 L-50,-20 M-3,2 L-34,0 M-24,-18 L-30,-38 M3,-2 L48,-36 M3,0 L50,-20 M3,2 L34,0 "
                + "M24,-18 L30,-38 M-3,4 L-28,30 M3,4 L28,30", 1).fade(0.75);
        d.line("M0,-12 L0,20", 3.4, Mat.MAGIC).taper(0.2).glow(0.5);
        return d;
    }

    private static Relief scarab() {
        final Relief d = new Relief();
        d.line("M-22,-14 L-40,-26 M-26,4 L-45,4 M-22,20 L-38,34 M22,-14 L40,-26 M26,4 L45,4 M22,20 L38,34", 4.4, Mat.GOLD);
        d.fill("M0,46 C-30,42 -34,2 -24,-18 L24,-18 C34,2 30,42 0,46 Z", Mat.SAPPHIRE_STEEL).bevel(18);
        d.fill("M-25,-16 C-24,-32 24,-32 25,-16 C14,-9 -14,-9 -25,-16 Z", Mat.GOLD).bevel(7);
        d.fill("M-13,-28 C-12,-42 12,-42 13,-28 Z", Mat.SAPPHIRE_STEEL).bevel(6);
        d.line("M0,-14 L0,45", 2.4, Mat.GOLD).outline(0.6);
        d.cut("M-10,-8 C-18,8 -17,26 -9,39 M10,-8 C18,8 17,26 9,39", 1.3).fade(0.7);
        d.fill(circle(0, -21, 4.6), Mat.RUBY);
        return d;
    }

    // ------------------------------------------------------------------
    //  Gotas y piedras
    // ------------------------------------------------------------------

    private static Relief drop(final Mat m) {
        final Relief d = new Relief();
        d.fill("M0,49 C-28,49 -31,14 -3,-49 Q0,-54 3,-49 C31,14 28,49 0,49 Z", m).bevel(24).glow(0);
        d.line("M-11,26 C-13,14 -9,2 -6,-8", 5, Mat.CLOTH_WHITE).bare().taper(0.1).fade(0.85).tone(0.4);
        d.fill(oval(6, 37, 7, 3), m).tone(0.40).bare().glow(0).fade(0.7);
        return d;
    }

    private static Relief rock() {
        final Relief d = new Relief();
        final Mat m = Mat.STONE.toward(0xFF9A8268, 0.55);
        d.fill("M-30,45 L-41,8 L-20,-32 L12,-47 L39,-14 L32,34 L4,47 Z", m).bevel(5).outline(1.3);
        // Las caras talladas: cada una con su luz.
        d.fill("M-20,-32 L12,-47 L16,-16 L-12,-4 Z", m).tone(0.20).flat().bare();
        d.fill("M12,-47 L39,-14 L16,-16 Z", m).tone(0.02).flat().bare();
        d.fill("M-41,8 L-20,-32 L-12,-4 L-22,22 Z", m).tone(0.10).flat().bare();
        d.fill("M16,-16 L39,-14 L32,34 L10,20 Z", m).tone(-0.20).flat().bare();
        d.fill("M-12,-4 L16,-16 L10,20 L-22,22 Z", m).tone(-0.02).flat().bare();
        d.fill("M-22,22 L10,20 L32,34 L4,47 L-30,45 Z", m).tone(-0.28).flat().bare();
        return d;
    }

    /** Un trozo de roca recien arrancado: por fuera aun negro, y por las grietas y los cantos, lava. */
    private static Relief rockHot() {
        final Relief d = new Relief();
        final Mat m = Mat.INK.toward(0xFF4A2214, 0.5);
        d.fill("M-30,45 L-41,8 L-20,-32 L12,-47 L39,-14 L32,34 L4,47 Z", Mat.FIRE).outline(1.3).glow(0.2);
        d.fill("M-18,-27 L10,-41 L13,-19 L-11,-9 Z", m).tone(0.10).bevel(3).bare();
        d.fill("M16,-37 L34,-13 L18,-18 Z", m).tone(0.05).bevel(2).bare();
        d.fill("M-36,7 L-20,-25 L-14,-5 L-23,17 Z", m).tone(0.10).bevel(3).bare();
        d.fill("M18,-12 L35,-9 L29,29 L13,17 Z", m).tone(-0.16).bevel(3).bare();
        d.fill("M-9,-3 L14,-12 L9,16 L-19,18 Z", m).tone(0.02).bevel(3).bare();
        d.fill("M-20,24 L9,22 L27,34 L4,42 L-26,40 Z", m).tone(-0.22).bevel(3).bare();
        return d;
    }

    /** Una esquirla de cristal o de hielo, larga y tallada. */
    private static Relief shard(final Mat m) {
        final Relief d = new Relief();
        d.fill("M0,-49 L13,-14 L7,38 L-1,49 L-10,30 L-12,-16 Z", m).chisel().high(1.3).glow(0);
        d.fill("M0,-49 L13,-14 L7,38 L1,-8 Z", m).tone(-0.22).flat().bare().glow(0);
        d.line("M-7,-14 L-1,-40", 1.6, Mat.LIGHT).bare().glow(0);
        return d;
    }

    // ------------------------------------------------------------------
    //  Metal
    // ------------------------------------------------------------------

    private static Relief coin() {
        final Relief d = new Relief();
        d.fill(circle(0, 0, 46), Mat.GOLD).bevel(5).outline(1.4);
        d.fill(ring(0, 0, 39, 34), Mat.GOLD).bevel(2).tone(-0.10).outline(0.5);
        d.fill(star(0, 0, 8, 27, 11, 0), Mat.GOLD).chisel().high(1.3).tone(0.05);
        d.fill(circle(0, 0, 7), Mat.GOLD).bevel(6).tone(0.1);
        return d;
    }

    private static Relief cog() {
        final Relief d = new Relief();
        d.fill(gear(0, 0, 9, 47, 36, 0, 0), Mat.BRONZE).bevel(5).outline(1.4);
        d.fill(ring(0, 0, 29, 20), Mat.GOLD).bevel(3);
        d.hole(circle(0, 0, 15));
        d.line("M0,-24 L0,24 M-21,-12 L21,12 M-21,12 L21,-12", 5, Mat.BRONZE).outline(0.7);
        d.fill(circle(0, 0, 8), Mat.GOLD).bevel(6);
        return d;
    }

    private static Relief crown() {
        final Relief d = new Relief();
        d.fill("M-40,34 L-47,-24 L-24,4 L0,-42 L24,4 L47,-24 L40,34 Q0,44 -40,34 Z", Mat.GOLD).bevel(8).outline(1.3);
        d.fill("M-41,22 Q0,33 41,22 L39,38 Q0,49 -39,38 Z", Mat.BRONZE).flat();
        d.fill("M0,-8 L8,5 L0,18 L-8,5 Z", Mat.RUBY).chisel();
        d.fill(circle(0, -43, 5.4), Mat.GOLD);
        d.fill(circle(-46, -26, 4.8), Mat.GOLD);
        d.mirror();
        d.fill(circle(-22, 32, 4.4), Mat.SAPPHIRE);
        d.mirror();
        return d;
    }

    private static Relief shield() {
        final Relief d = new Relief();
        final String h = "M0,49 C-28,38 -43,12 -43,-28 L-43,-44 Q-20,-46 0,-49 Q20,-46 43,-44 L43,-28 C43,12 28,38 0,49 Z";
        d.fill(h, Mat.STEEL).bevel(6).outline(1.4);
        d.fill(h, Mat.CLOTH_BLUE).size(0.78, 0.78).bevel(9).high(0.8);
        d.fill("M-5,-39 L5,-39 L5,37 L0,40 L-5,37 Z", Mat.STEEL).bevel(3);
        d.fill("M-33,-14 L33,-14 L32,-4 L-32,-4 Z", Mat.STEEL).bevel(3);
        d.fill(circle(0, -9, 10), Mat.GOLD).bevel(8);
        return d;
    }

    private static Relief shuriken() {
        final Relief d = new Relief();
        d.fill("M0,-49 L9,-9 L49,0 L9,9 L0,49 L-9,9 L-49,0 L-9,-9 Z", Mat.STEEL).chisel().high(1.35).outline(1.3);
        d.cut("M0,-46 L0,46 M-46,0 L46,0", 0.9).fade(0.6);
        d.fill(ring(0, 0, 11, 6.5), Mat.IRON).bevel(2);
        d.hole(circle(0, 0, 6));
        return d;
    }

    private static Relief ringBand() {
        final Relief d = new Relief();
        d.fill(ring(0, 0, 47, 31), Mat.GOLD).bevel(8).outline(1.3);
        // Las letras de fuego, por dentro del aro.
        d.line(arc(0, 0, 39, 118, 242), 2.4, Mat.FIRE).bare().glow(0.6).fade(0.9);
        d.line(arc(0, 0, 39, -48, 48), 2.4, Mat.FIRE).bare().glow(0.6).fade(0.9);
        for (int i = 0; i < 17; i++) {
            final double a = Math.toRadians(-48 + i * 6);
            d.cut(line(Math.sin(a) * 36.5, -Math.cos(a) * 36.5, Math.sin(a + 0.04) * 41.5, -Math.cos(a + 0.04) * 41.5), 1.1);
            d.cut(line(Math.sin(a + Math.PI) * 36.5, -Math.cos(a + Math.PI) * 36.5, Math.sin(a + 3.18) * 41.5,
                    -Math.cos(a + 3.18) * 41.5), 1.1);
        }
        return d;
    }

    private static Relief clock() {
        final Relief d = new Relief();
        d.fill(circle(0, 0, 48), Mat.GOLD).bevel(6).outline(1.4);
        d.fill(circle(0, 0, 38), Mat.IVORY).flat().tone(-0.05);
        for (int i = 0; i < 12; i++) {
            final double a = Math.toRadians(i * 30);
            final double in = i % 3 == 0 ? 27 : 31;
            d.line(line(Math.sin(a) * in, -Math.cos(a) * in, Math.sin(a) * 35, -Math.cos(a) * 35), i % 3 == 0 ? 3.4 : 2, Mat.INK)
                    .bare();
        }
        d.line("M0,5 L0,-29", 3.8, Mat.INK).shadow(0.7).outline(0);
        d.line("M-4,-2 L19,11", 4.4, Mat.INK).shadow(0.7).outline(0);
        d.fill(circle(0, 0, 5), Mat.GOLD).bevel(4);
        return d;
    }

    private static Relief boomerang() {
        final Relief d = new Relief();
        d.fill("M0,46 C-9,6 -28,-22 -49,-39 C-45,-49 -36,-49 -31,-42 C-18,-22 -5,-4 0,10 C5,-4 18,-22 31,-42 "
                + "C36,-49 45,-49 49,-39 C28,-22 9,6 0,46 Z", Mat.SAPPHIRE_STEEL).chisel().high(1.2).outline(1.3);
        d.line("M-41,-39 C-24,-20 -8,4 0,30 M41,-39 C24,-20 8,4 0,30", 2.2, Mat.SILVER).outline(0.4).shadow(0.4);
        d.fill(circle(0, 22, 6), Mat.TOPAZ);
        return d;
    }

    private static Relief note() {
        final Relief d = new Relief();
        d.fill("M4,30 L4,-47 L11,-47 C15,-32 37,-28 34,-6 C30,-18 20,-24 11,-26 L11,32 Z", Mat.GOLD).bevel(4).outline(1.3);
        d.fill(oval(-8, 36, 19, 12.5), Mat.GOLD).bevel(10).outline(1.3);
        return d;
    }

    // ------------------------------------------------------------------
    //  Lo demas
    // ------------------------------------------------------------------

    private static Relief cardBack() {
        final Relief d = new Relief();
        d.fill(round(-35, -49, 35, 49, 6), Mat.DARK_WOOD).flat().outline(1.4);
        d.fill(round(-30, -44, 30, 44, 4), Mat.LEATHER).bevel(4).tone(-0.02);
        d.fill(Shapes.ovalRing(0, 0, 24, 35, 20, 31), Mat.GOLD).bevel(2);
        d.fill(oval(0, 0, 18, 28), Mat.CLOTH_DARK).bevel(12);
        d.fill("M0,-20 Q3,-3 13,0 Q3,3 0,20 Q-3,3 -13,0 Q-3,-3 0,-20 Z", Mat.GOLD).chisel().high(1.2);
        return d;
    }

    private static Relief acorn() {
        final Relief d = new Relief();
        d.line("M1,-38 C2,-44 5,-47 8,-49", 5, Mat.DARK_WOOD);
        d.fill("M0,49 C-26,40 -32,12 -30,-10 L30,-10 C32,12 26,40 0,49 Z", Mat.WOOD.toward(0xFFC27C2C, 0.5)).bevel(22);
        d.fill("M-36,-6 C-42,-20 -30,-40 0,-40 C30,-40 42,-20 36,-6 C18,1 -18,1 -36,-6 Z", Mat.DARK_WOOD).bevel(12);
        d.cut("M-30,-24 L-18,-4 M-18,-34 L0,-3 M-2,-38 L18,-4 M12,-37 L30,-10 M30,-24 L18,-4 M18,-34 L0,-3 M2,-38 L-18,-4 "
                + "M-12,-37 L-30,-10", 1.4).fade(0.75);
        return d;
    }

    private static Relief paw() {
        final Relief d = new Relief();
        d.fill("M0,49 C-32,49 -36,24 -23,10 C-12,-2 12,-2 23,10 C36,24 32,49 0,49 Z", PINK).bevel(16);
        for (final double[] c : new double[][] {{-37, -6, 9.5, 13, -22}, {-14, -28, 10, 15, -6}, {14, -28, 10, 15, 6},
            {37, -6, 9.5, 13, 22}}) {
            d.fill(oval(0, 0, c[2], c[3]), PINK).bevel(9).turn(c[4]).move(c[0], c[1]);
        }
        return d;
    }

    private static Relief straw() {
        final Relief d = new Relief();
        final Mat m = Mat.PARCHMENT.toward(0xFFE8B83C, 0.7);
        // Una espiga: el tallo, los granos por parejas y las barbas.
        d.line("M-3,49 C-4,26 1,10 1,-6", 3.6, m).tone(-0.16);
        for (int i = 0; i < 4; i++) {
            final double y = 6 - 12 * i;
            d.line("M8," + (y - 6) + " L" + (15 - i) + "," + (y - 32), 1.5, m).taper(0.3).tone(0.10);
            d.line("M-6," + (y - 6) + " L" + (-13 + i) + "," + (y - 32), 1.5, m).taper(0.3).tone(0.10);
        }
        for (int i = 0; i < 4; i++) {
            final double y = 8 - 12 * i;
            d.fill("M1," + (y + 5) + " C12," + (y + 3) + " 15," + (y - 9) + " 9," + (y - 17) + " C1," + (y - 12) + " -1," + (y - 3) + " 1," + (y + 5) + " Z", m)
                    .bevel(5).tone(-0.05);
            d.fill("M1," + (y + 5) + " C-10," + (y + 3) + " -13," + (y - 9) + " -7," + (y - 17) + " C1," + (y - 12) + " 3," + (y - 3) + " 1," + (y + 5) + " Z", m)
                    .bevel(5).tone(0.06);
        }
        d.fill("M1,-28 C9,-34 8,-44 1,-50 C-6,-44 -7,-34 1,-28 Z", m).bevel(5).tone(0.10);
        return new Relief().add(d, 0.84, 0, 0, 4);
    }

    private static Relief die() {
        final Relief d = new Relief();
        d.fill(round(-45, -45, 45, 45, 12), Mat.IVORY).bevel(11).outline(1.4);
        for (final double[] p : new double[][] {{-23, -23}, {23, -23}, {0, 0}, {-23, 23}, {23, 23}}) {
            d.hole(circle(p[0], p[1], 7.6));
        }
        return d;
    }

    private static Relief apple() {
        final Relief d = new Relief();
        d.line("M0,-22 C0,-34 4,-42 10,-48", 4.6, Mat.DARK_WOOD);
        d.fill(leaf(4, -31, 30, 8, 62), Mat.LEAF).bevel(6);
        d.fill("M0,42 C-20,52 -45,38 -45,8 C-45,-20 -22,-30 0,-20 C22,-30 45,-20 45,8 C45,38 20,52 0,42 Z", BLOOD)
                .bevel(30).glow(0).outline(1.3);
        d.fill(oval(0, -18, 11, 4), Mat.INK).bare().fade(0.45);
        d.line("M-31,8 C-31,-4 -26,-12 -18,-14", 6, Mat.CLOTH_WHITE).bare().taper(0.1).tone(0.4).fade(0.8);
        return d;
    }

    private static Relief lily() {
        final Relief d = new Relief();
        d.fill("M4,2 L42,30 C30,45 4,50 -14,45 C-44,37 -56,2 -40,-24 C-24,-48 10,-52 34,-36 C48,-26 54,-10 52,-2 Z", Mat.LEAF)
                .bevel(6).high(0.8).outline(1.3);
        d.cut("M4,2 L-36,24 M4,2 L-44,-4 M4,2 L-30,-32 M4,2 L4,-42 M4,2 L32,-30 M4,2 L-8,42 M4,2 L18,40", 1.6).fade(0.8);
        d.fill(oval(-14, -12, 7, 4), WATER).glow(0).outline(0.5);
        return d;
    }

    private static Relief sprout() {
        final Relief d = new Relief();
        d.line("M0,49 C-3,30 2,18 0,2", 6, Mat.LEAF).tone(-0.10);
        d.fill("M-1,4 C-14,8 -44,0 -48,-34 C-46,-44 -40,-44 -32,-42 C-14,-36 -4,-18 -1,4 Z", Mat.LEAF).bevel(10);
        d.mirror().tone(-0.06);
        d.cut("M-2,2 C-14,-10 -26,-24 -38,-34 M2,2 C14,-10 26,-24 38,-34", 1.8);
        return d;
    }

    private static Relief egg() {
        final Relief d = new Relief();
        final Relief.Part shell = d.fill("M0,49 C-36,49 -42,16 -36,-6 C-28,-34 -14,-49 0,-49 C14,-49 28,-34 36,-6 C42,16 36,49 0,49 Z",
                Mat.IVORY).bevel(34).outline(1.3);
        final Mat spot = Mat.WOOD.toward(0xFFA87040, 0.5);
        for (final double[] c : new double[][] {{-14, -12, 6, 5}, {12, 10, 7, 6}, {8, -28, 5, 4}, {-19, 20, 6, 5}, {-2, 34, 5, 4},
            {25, -8, 4, 5}, {-28, 2, 3, 4}}) {
            d.fill(oval(c[0], c[1], c[2], c[3]), spot).bare().fade(0.75).in(shell);
        }
        return d;
    }

    private static Relief ball() {
        final Relief d = new Relief();
        final Mat sea = Mat.wet(0xFF0A2A50, 0xFF1C62A8, 0xFF4AA6EC, 0xFFB6E6FF, 0xFFFFFFFF);
        final Relief.Part p = d.fill(circle(0, 0, 46), sea).bevel(42).glow(0).outline(1.3);
        d.line("M-48,0 C-26,-14 26,-14 48,0 M-10,-48 C-32,-20 -32,20 -10,48", 5, Mat.CLOTH_WHITE).in(p).outline(0.5).shadow(0.4);
        for (final double[] c : new double[][] {{20, -26}, {30, 14}, {6, 24}, {-34, -20}, {-32, 18}}) {
            d.fill(circle(c[0], c[1], 5), sea).tone(0.18).outline(0.5).shadow(0.3).glow(0).in(p);
        }
        return d;
    }

    private static Relief heart() {
        final Relief d = new Relief();
        final Mat m = Mat.wet(0xFF4A0420, 0xFFA01648, 0xFFEC3E74, 0xFFFFA2BE, 0xFFFFFFFF);
        d.fill("M0,46 C-18,28 -48,8 -48,-16 C-48,-40 -18,-48 0,-26 C18,-48 48,-40 48,-16 C48,8 18,28 0,46 Z", m)
                .bevel(22).glow(0).outline(1.3);
        d.line("M-34,-14 C-34,-25 -27,-31 -18,-30", 6, Mat.CLOTH_WHITE).bare().taper(0.1).tone(0.4).fade(0.85);
        return d;
    }

    private static Relief pumpkin() {
        final Relief d = new Relief();
        final Mat m = Mat.GOBLIN.toward(0xFFF0801A, 0.95);
        d.line("M0,-32 C0,-42 5,-46 11,-47", 7, Mat.LEAF).tone(-0.15);
        d.fill(oval(-26, 4, 21, 36), m).bevel(16).tone(-0.10);
        d.mirror();
        d.fill(oval(-13, 5, 19, 39), m).bevel(15);
        d.mirror();
        d.fill(oval(0, 5, 14, 40), m).bevel(13).tone(0.05);
        d.fill("M-30,2 L-19,-15 L-8,2 Z", Mat.FIRE);
        d.mirror();
        d.fill(poly(-32, 14, -20, 20, -14, 14, -6, 21, 0, 14, 6, 21, 14, 14, 20, 20, 32, 14, 20, 34, -20, 34), Mat.FIRE);
        return d;
    }
}
