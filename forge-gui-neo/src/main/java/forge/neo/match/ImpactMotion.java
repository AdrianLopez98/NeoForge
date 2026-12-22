package forge.neo.match;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * <b>Los destellos de la mesa</b>, en numeros: el hechizo que vuela y estalla en
 * su objetivo, el permanente que entra, el golpe de un combate, la carta que
 * muere o se exilia. Los pintan las dos interfaces con el mismo pintor que las
 * firmas ({@link SignatureMotion}), porque es lo mismo: dibujos pintados una vez
 * que se mueven, giran y escalan.
 *
 * <p>Pedido en Discord el 17-10-2026: <i>"some sort of animation to cards
 * hitting other cards ... to indicate what got targeted before it whisks off to
 * the grave"</i>. Es informacion antes que adorno: cada color tiene su elemento
 * ({@link Element}) y cada manera de irse, la suya.
 *
 * <p>Lo que recibe {@link #frame}: la "carta" es lo que recibe el efecto (una
 * carta o el retrato de un jugador), {@code landAt} cuando le llega y el "sitio"
 * de donde sale el proyectil. Todo se mide en {@code S}, su lado corto: vale igual
 * en una carta grande que en un retrato pequenyo. Nunca mas de {@link #MAX}
 * dibujos.
 */
public final class ImpactMotion implements SignatureMotion {

    /** Dibujos por efecto, como mucho. */
    public static final int MAX = 30;

    // ---- El numero del dano ("-3"), el mismo salto en las dos interfaces. ----

    /** Lo que dura el numero. */
    public static final double NUMBER_SECONDS = 1.0;

    /** Lo grande que va: salta con rebote y se queda en 1. */
    public static double numberScale(final double u) {
        return u < 0.09 ? 0.45 + 0.95 * SignatureMotion.easeOutCubic(u / 0.09)
                : 1 + 0.4 * (1 - SignatureMotion.easeOutCubic(SignatureMotion.clamp01((u - 0.09) / 0.16)));
    }

    /** Un -1 no es un -12: lo grande que es segun el danyo. */
    public static double numberSize(final int amount) {
        return Math.min(1.25, 0.84 + 0.04 * Math.max(1, amount));
    }

    /** Lo que ha subido, en S (el lado corto de quien lo recibe). */
    public static double numberRise(final double u, final boolean card) {
        return (card ? 0.35 : 0.5) * SignatureMotion.easeOutCubic(SignatureMotion.clamp01(u / 0.95));
    }

    public static double numberAlpha(final double u) {
        return u < 0.62 ? 1 : SignatureMotion.clamp01(1 - (u - 0.62) / (NUMBER_SECONDS - 0.62));
    }

    /** Como se va una carta de la mesa: muere, se exilia, vuelve con su duenyo o solo se gasta. */
    public enum Exit { DIES, EXILED, RETURNS, SPENT }

    /** Que se ve cuando esa carta de la mesa se va a esa zona; null, nada. */
    public static Exit exitTo(final forge.game.zone.ZoneType to, final forge.game.card.CardView card) {
        if (to == null) {
            return null;
        }
        switch (to) {
            case Graveyard:
                return wasAlive(card) ? Exit.DIES : Exit.SPENT;
            case Exile:
                return Exit.EXILED;
            case Hand:
            case Library:
            case Command:
                return Exit.RETURNS;
            default:
                return null;
        }
    }

    /**
     * Arde la que estaba viva. Un Tesoro que se gasta o una tierra que se
     * sacrifica para buscar otra pasan varias veces por turno: con humo y ceniza
     * parecia que se perdia algo.
     */
    private static boolean wasAlive(final forge.game.card.CardView card) {
        final forge.game.card.CardView.CardStateView s = card == null ? null : card.getCurrentState();
        return s == null || s.getType() == null || s.isCreature() || s.isPlaneswalker() || s.isBattle() || s.isVehicle();
    }

    /** Una pieza: donde nace, como se mueve y como se apaga. Todo en S y segundos. */
    private static final class Bit {
        final SignatureSprite sprite;
        double delay;
        double life = 0.5;
        /** De donde sale: en anchos y altos de la carta, desde su centro. */
        double ox;
        double oy;
        /** Y un desplazamiento mas, en S. */
        double dx;
        double dy;
        double vx;
        double vy;
        double drag;
        double gravity;
        /** Espiral: de que angulo, cuanto gira (vueltas) y de que radio a que radio. */
        double a0;
        double turns;
        double r0;
        double r1;
        double from = 1;
        double to = 1;
        /** Mirando a donde va (y con la cola por detras). */
        boolean ahead;
        boolean trails;
        double rot;
        double spin;
        double flip = 1;
        double tumble;
        double in = 0.1;
        double out = 0.5;
        double alpha = 1;
        double flicker;
        /** Se encaja en la carta: mide su alto (y su ancho), por {@link #from} y {@link #to}. */
        boolean fits;
        boolean front = true;
        final double seed;

        Bit(final SignatureSprite sprite, final double seed) {
            this.sprite = sprite;
            this.seed = seed;
        }

        Bit when(final double at, final double seconds) {
            delay = at;
            life = seconds;
            return this;
        }

        Bit at(final double x, final double y) {
            ox = x;
            oy = y;
            return this;
        }

        Bit moved(final double x, final double y) {
            dx = x;
            dy = y;
            return this;
        }

        /** Sale hacia ese angulo (0 arriba, 90 a la derecha), a esa velocidad. */
        Bit thrown(final double degrees, final double speed, final double d, final double g) {
            final double a = Math.toRadians(degrees);
            vx = Math.sin(a) * speed;
            vy = -Math.cos(a) * speed;
            drag = d;
            gravity = g;
            return this;
        }

        Bit spiral(final double angle, final double laps, final double near, final double far) {
            a0 = Math.toRadians(angle);
            turns = laps;
            r0 = near;
            r1 = far;
            return this;
        }

        Bit size(final double a, final double b) {
            from = a;
            to = b;
            return this;
        }

        Bit turned(final double degrees, final double perSecond) {
            rot = degrees;
            spin = perSecond;
            return this;
        }

        Bit facing(final boolean tailBehind) {
            ahead = true;
            trails = tailBehind;
            return this;
        }

        Bit fade(final double fadeIn, final double fadeOut, final double peak) {
            in = fadeIn;
            out = fadeOut;
            alpha = peak;
            return this;
        }
    }

    private final List<Bit> bits = new ArrayList<>();
    private final Random random;
    /** El proyectil: cabeza y estela. 0 si no vuela nada. */
    private int shot;
    private SignatureSprite[] shotSprites = {};
    private double bend;
    private double seconds;

    private ImpactMotion(final long seed) {
        random = new Random(seed);
    }

    // ------------------------------------------------------------------
    //  Los cuatro efectos
    // ------------------------------------------------------------------

    /**
     * Un hechizo sobre su objetivo.
     *
     * @param flies si sale de alguna parte (hay que decir cual en {@link #frame})
     */
    public static ImpactMotion hit(final List<Element> elements, final boolean flies, final long seed) {
        final ImpactMotion m = new ImpactMotion(seed);
        final List<Element> es = elements.isEmpty() ? List.of(Element.METAL) : elements;
        if (flies) {
            m.shoot(es);
        }
        final double share = es.size() == 1 ? 1 : es.size() == 2 ? 0.6 : 0.4;
        m.flash(es.get(0));
        for (final Element e : es) {
            m.burst(e, share);
        }
        return m.close();
    }

    /** Un permanente que acaba de entrar porque lo han lanzado: su contorno se cierra sobre el y se posa. */
    public static ImpactMotion arrive(final List<Element> elements, final long seed) {
        final ImpactMotion m = new ImpactMotion(seed);
        final List<Element> es = elements.isEmpty() ? List.of(Element.METAL) : elements;
        final int rgb = es.get(0).rgb;
        m.outline(SignatureSprite.FRAME.in(rgb), 0, 0.42, 1.30, 1.0);
        m.ground(rgb, 0.17);
        final double share = es.size() == 1 ? 1 : es.size() == 2 ? 0.6 : 0.4;
        for (final Element e : es) {
            m.settle(e, share);
        }
        return m.close();
    }

    /**
     * El golpe que acaba de recibir.
     *
     * @param combat de una criatura que le pega (con su chasquido) o de otra cosa
     * @param poison veneno, infectar, marchitar: en verde
     * @param player un retrato: mas grande, que es pequenyo
     */
    public static ImpactMotion blow(final boolean combat, final boolean poison, final boolean player, final long seed) {
        final ImpactMotion m = new ImpactMotion(seed);
        final double k = player ? 1.25 : 1;
        final int rgb = poison ? 0x86E05A : 0xFF5A3C;
        m.add(SignatureSprite.AURA.in(rgb)).when(0, player ? 0.42 : 0.30).size(0.9 * k, 1.9 * k).fade(0.05, 0.25, 0.85);
        if (combat) {
            m.add(SignatureSprite.HIT.in(poison ? 0xB8FF7A : 0xFFB46A)).when(0, 0.20).size(0.8 * k, 1.95 * k)
                    .turned(m.rnd(0, 90), 40).fade(0.03, 0.35, 1);
            for (int i = 0; i < 7; i++) {
                m.add(poison ? SignatureSprite.SPARK_GREEN : i % 3 == 0 ? SignatureSprite.SPARK_GOLD : SignatureSprite.EMBER_R)
                        .when(m.rnd(0, 0.03), m.rnd(0.26, 0.46)).thrown(360.0 * (i + m.rnd(0.1, 0.9)) / 7, m.rnd(2.6, 5.4) * k, 5, 6)
                        .size(0.42 * k, 0.12 * k).facing(false).fade(0.05, 0.5, 1);
            }
        }
        m.add(SignatureSprite.SHOCK.in(rgb)).when(0, 0.34).size(0.5 * k, 1.75 * k).fade(0.05, 0.2, 0.9);
        if (poison) {
            for (int i = 0; i < 4; i++) {
                m.add(i < 2 ? SignatureSprite.SMOKE_GREEN : SignatureSprite.MOTE_GREEN).when(m.rnd(0, 0.12), m.rnd(0.5, 0.7))
                        .at(m.rnd(-0.3, 0.3), m.rnd(-0.1, 0.3)).thrown(m.rnd(-25, 25), 0.8, 1, 0)
                        .size(i < 2 ? 0.4 : 0.3, i < 2 ? 0.95 : 0.12).fade(0.15, 0.4, 0.8);
            }
        }
        return m.close();
    }

    /** Una carta que se va de la mesa: ceniza si muere, luz si se exilia, aire si vuelve a la mano, polvo si se gasta. */
    public static ImpactMotion leave(final Exit how, final long seed) {
        final ImpactMotion m = new ImpactMotion(seed);
        switch (how) {
            case DIES:
                m.add(SignatureSprite.AURA.in(0xB0452C)).when(0, 0.40).size(1.7, 1.2).fade(0.10, 0.3, 0.6);
                for (int i = 0; i < 3; i++) {
                    m.add(SignatureSprite.SMOKE_BLACK).when(0.03 + 0.05 * i, m.rnd(0.5, 0.7)).at(m.slot(i, 3, 0.36), m.rnd(-0.1, 0.25))
                            .thrown(m.rnd(-20, 20), 0.7, 1, 0).size(0.6, m.rnd(1.0, 1.3)).turned(m.rnd(0, 360), m.rnd(-60, 60)).fade(0.2, 0.35, 0.7);
                }
                for (int i = 0; i < 8; i++) {
                    m.add(SignatureSprite.ASH).when(m.rnd(0, 0.16), m.rnd(0.50, 0.85))
                            .at(m.slot(i, 8, 0.44), m.rnd(-0.40, 0.42)).thrown(m.rnd(-38, 38), m.rnd(0.7, 1.7), 1.6, -0.3)
                            .size(m.rnd(0.26, 0.44), 0.12).turned(m.rnd(0, 360), m.rnd(-200, 200)).fade(0.08, 0.45, 0.95).tumble = 5;
                }
                for (int i = 0; i < 4; i++) {
                    m.add(SignatureSprite.EMBER_R).when(m.rnd(0.02, 0.22), m.rnd(0.4, 0.65)).at(m.rnd(-0.4, 0.4), m.rnd(-0.1, 0.4))
                            .thrown(m.rnd(-20, 20), m.rnd(1.2, 2.2), 1, 0).size(0.22, 0.08).facing(false).fade(0.1, 0.4, 0.9);
                }
                break;
            case EXILED:
                m.beam(0.62, 0.85, 2.6);
                m.outline(SignatureSprite.FRAME.in(0xFFF2CF), 0, 0.36, 1.0, 1.22);
                m.add(SignatureSprite.AURA.in(0xFFF2CF)).when(0, 0.45).size(1.2, 2.0).fade(0.12, 0.3, 0.8);
                for (int i = 0; i < 7; i++) {
                    m.add(SignatureSprite.STAR_SILVER).when(m.rnd(0, 0.28), m.rnd(0.32, 0.5)).at(m.slot(i, 7, 0.46), m.rnd(-0.3, 0.42))
                            .thrown(0, m.rnd(0.6, 1.8), 1, 0).size(0.12, m.rnd(0.24, 0.36)).turned(0, 60).fade(0.35, 0.35, 1);
                }
                break;
            case SPENT:
                // Un poco de polvo de oro que cae, y ya: se gastan de tres en tres.
                m.add(SignatureSprite.AURA.in(0xFFE2A0)).when(0, 0.26).size(0.8, 1.35).fade(0.12, 0.3, 0.4);
                for (int i = 0; i < 6; i++) {
                    m.add(SignatureSprite.MOTE_GOLD).when(m.rnd(0, 0.10), m.rnd(0.28, 0.42)).at(m.slot(i, 6, 0.42), m.rnd(-0.35, 0.30))
                            .thrown(m.rnd(-30, 30), m.rnd(0.2, 0.6), 1, 5).size(m.rnd(0.12, 0.18), 0.06).fade(0.12, 0.4, 0.9);
                }
                break;
            default:
                m.add(SignatureSprite.AURA.in(0x9FD4FF)).when(0, 0.34).size(1.1, 1.9).fade(0.1, 0.3, 0.6);
                for (int i = 0; i < 2; i++) {
                    m.add(SignatureSprite.AIR_WISP).when(0.07 * i, 0.40).at(0, 0.28 - 0.42 * i).thrown(0, 1.6, 1, 0)
                            .size(0.6, 1.15).turned(150 * i, 300).fade(0.15, 0.4, 0.55);
                }
                for (int i = 0; i < 6; i++) {
                    m.add(SignatureSprite.SPARK_BLUE).when(m.rnd(0, 0.14), m.rnd(0.3, 0.46)).at(m.slot(i, 6, 0.42), m.rnd(0, 0.4))
                            .thrown(0, m.rnd(2.2, 3.8), 2, 0).size(0.42, 0.18).facing(false).fade(0.1, 0.45, 0.9);
                }
                break;
        }
        return m.close();
    }

    // ------------------------------------------------------------------
    //  Los elementos
    // ------------------------------------------------------------------

    /** El resplandor, y la onda de cada uno: el agua hace dos, el humo se traga la suya, el fuego no tiene. */
    private void flash(final Element e) {
        add(SignatureSprite.AURA.in(e.rgb)).when(0, 0.40).size(0.9, 2.15).fade(0.06, 0.22, 0.9);
        final SignatureSprite ring = SignatureSprite.SHOCK.in(e.rgb);
        switch (e) {
            case WATER:
                add(ring).when(0.02, 0.50).size(0.40, 2.25).fade(0.06, 0.15, 0.95);
                add(ring).when(0.13, 0.46).size(0.30, 1.55).fade(0.08, 0.2, 0.75);
                break;
            case SMOKE:
                add(ring).when(0, 0.24).size(2.1, 0.35).fade(0.35, 0.7, 0.85);
                break;
            case FIRE:
                break;
            case NATURE:
                add(ring).when(0.02, 0.46).size(0.45, 1.9).fade(0.08, 0.1, 0.55);
                break;
            default:
                add(ring).when(0.02, 0.38).size(0.45, 2.25).fade(0.06, 0.15, 0.95);
                break;
        }
    }

    private void burst(final Element e, final double share) {
        switch (e) {
            case FIRE:
                add(SignatureSprite.FIREBALL).when(0, 0.36).size(0.45, 1.35).turned(rnd(0, 360), 70).fade(0.08, 0.35, 1);
                flames(some(6, share), 0.78);
                for (int i = 0, n = some(8, share); i < n; i++) {
                    add(i % 3 == 0 ? SignatureSprite.SPARK_GOLD : SignatureSprite.EMBER_R).when(rnd(0, 0.10), rnd(0.42, 0.75))
                            .thrown(-120 + 240 * (i + rnd(0, 1)) / n, rnd(2.0, 4.6), 3.6, 3.2).size(0.38, 0.12).facing(false)
                            .fade(0.06, 0.45, 1);
                }
                break;
            case WATER:
                for (int i = 0, n = some(8, share); i < n; i++) {
                    // La corona de una salpicadura: nacen ya en circulo, no todas del mismo
                    // punto. Y desiguales: once gotas iguales en fila son una peineta.
                    final double to = -78 + 156 * (i + rnd(-0.2, 1.2)) / n;
                    add(SignatureSprite.WATER_DROP).when(rnd(0, 0.07), rnd(0.48, 0.80))
                            .moved(Math.sin(Math.toRadians(to)) * 0.30, 0.14 - Math.cos(Math.toRadians(to)) * 0.16)
                            .thrown(to, rnd(2.0, 5.4), 1.0, 9).size(rnd(0.18, 0.46), 0.14).facing(true).fade(0.05, 0.3, 1);
                }
                for (int i = 0, n = some(4, share); i < n; i++) {
                    add(SignatureSprite.MOTE_TEAL).when(rnd(0, 0.2), rnd(0.4, 0.6)).at(rnd(-0.4, 0.4), rnd(-0.3, 0.3))
                            .thrown(0, 0.6, 0, 0).size(0.12, 0.30).fade(0.3, 0.4, 0.9);
                }
                break;
            case SMOKE:
                for (int i = 0, n = some(5, share); i < n; i++) {
                    add(SignatureSprite.SMOKE).when(0.03 * i, rnd(0.78, 1.0)).spiral(360.0 * i / n + rnd(-20, 20), 0.12, 0.08, rnd(0.34, 0.52))
                            .thrown(0, 0.45, 0.5, 0).size(0.55, rnd(1.15, 1.55)).turned(rnd(0, 360), rnd(-50, 50)).fade(0.14, 0.45, 0.82);
                }
                for (int i = 0, n = some(6, share); i < n; i++) {
                    add(SignatureSprite.EMBER_B).when(rnd(0, 0.16), rnd(0.5, 0.75)).spiral(360.0 * i / n, 0.55, 0.12, rnd(0.6, 0.95))
                            .thrown(0, 0.4, 0, 0).size(0.40, 0.14).facing(false).fade(0.1, 0.45, 1);
                }
                break;
            case NATURE:
                for (int i = 0, n = some(9, share); i < n; i++) {
                    final double side = i % 2 == 0 ? 1 : -1;
                    final Bit leaf = add(SignatureSprite.LEAF_GREEN).when(rnd(0, 0.10), rnd(0.68, 0.98))
                            .spiral(360.0 * (i + rnd(0, 0.6)) / n, side * rnd(0.35, 0.7), 0.12, rnd(0.75, 1.15)).thrown(0, 0, 0, 0.9)
                            .size(rnd(0.28, 0.42), 0.20).turned(rnd(0, 360), side * rnd(160, 380)).fade(0.08, 0.4, 1);
                    leaf.tumble = rnd(3, 7);
                }
                for (int i = 0, n = some(5, share); i < n; i++) {
                    add(SignatureSprite.MOTE_GREEN).when(rnd(0.05, 0.3), rnd(0.45, 0.65)).at(rnd(-0.45, 0.45), rnd(-0.1, 0.4))
                            .thrown(rnd(-12, 12), rnd(0.7, 1.3), 0.6, 0).size(0.10, 0.28).fade(0.3, 0.4, 0.95);
                }
                break;
            case LIGHT:
                beam(0.62, 1.0, 3.0);
                add(SignatureSprite.GLORY).when(0, 0.50).size(0.8, 2.1).turned(0, 50).fade(0.08, 0.3, 0.95);
                for (int i = 0, n = some(8, share); i < n; i++) {
                    add(i % 3 == 0 ? SignatureSprite.STAR_SILVER : SignatureSprite.STAR_GOLD).when(rnd(0.02, 0.36), rnd(0.32, 0.48))
                            .at(slot(i, n, 0.66), rnd(-0.55, 0.5)).thrown(0, 0.25, 0, 0).size(0.16, rnd(0.40, 0.62)).turned(rnd(0, 40), 70)
                            .fade(0.25, 0.5, 1);
                }
                break;
            default:
                add(SignatureSprite.HIT.in(0xBFD8F4)).when(0, 0.22).size(0.8, 1.9).turned(rnd(0, 90), 30).fade(0.04, 0.35, 1);
                for (int i = 0, n = some(11, share); i < n; i++) {
                    add(i % 4 == 0 ? SignatureSprite.SPARK_GOLD : SignatureSprite.SPARK_STEEL).when(rnd(0, 0.04), rnd(0.30, 0.55))
                            .thrown(360.0 * (i + rnd(0.1, 0.9)) / n, rnd(3.0, 6.4), 5, 7).size(0.46, 0.14).facing(false).fade(0.05, 0.5, 1);
                }
                break;
        }
    }

    /** Lo mismo, mas discreto: lo que entra pasa muchas veces por partida. */
    private void settle(final Element e, final double share) {
        switch (e) {
            case FIRE:
                for (int i = 0, n = some(5, share); i < n; i++) {
                    final double big = rnd(0.36, 0.52);
                    add(i % 3 == 1 ? SignatureSprite.FLAME_GOLD : SignatureSprite.FLAME).when(0.14 + rnd(0, 0.10), rnd(0.36, 0.52))
                            .at(slot(i, n, 0.52), 0.42).thrown(0, rnd(0.4, 0.9), 0.8, 0).size(big, big * 0.45).turned(rnd(-10, 10), 0)
                            .fade(0.16, 0.45, 0.95).flicker = rnd(18, 30);
                }
                for (int i = 0, n = some(6, share); i < n; i++) {
                    add(SignatureSprite.EMBER_R).when(rnd(0.12, 0.30), rnd(0.4, 0.65)).at(slot(i, n, 0.46), 0.4)
                            .thrown(rnd(-16, 16), rnd(1.3, 2.6), 1.6, 0).size(0.26, 0.08).facing(false).fade(0.1, 0.45, 1);
                }
                break;
            case WATER:
                for (int i = 0, n = some(6, share); i < n; i++) {
                    add(SignatureSprite.WATER_DROP).when(rnd(0.14, 0.22), rnd(0.40, 0.62)).at(slot(i, n, 0.52), 0.46)
                            .thrown(-66 + 132 * (i + rnd(0, 1)) / n, rnd(1.4, 3.6), 1, 8).size(rnd(0.15, 0.34), 0.10).facing(true).fade(0.06, 0.3, 1);
                }
                break;
            case SMOKE:
                for (int i = 0, n = some(6, share); i < n; i++) {
                    final double x = slot(i, n, 0.5);
                    // A sus pies: mas arriba tapaba la fuerza y la resistencia.
                    add(SignatureSprite.SMOKE).when(0.12 + rnd(0, 0.08), rnd(0.55, 0.8)).at(x, 0.60)
                            .thrown(x * 170, 0.9, 2.2, 0).size(0.24, rnd(0.44, 0.62)).turned(rnd(0, 360), rnd(-60, 60))
                            .fade(0.15, 0.4, 0.7);
                }
                break;
            case NATURE:
                for (int i = 0, n = some(7, share); i < n; i++) {
                    final double x = slot(i, n, 0.5);
                    final Bit leaf = add(SignatureSprite.LEAF_GREEN).when(rnd(0.12, 0.20), rnd(0.55, 0.85)).at(x, 0.42)
                            .thrown(x * 130, rnd(1.8, 3.2), 2.2, 1.4).size(rnd(0.22, 0.32), 0.16).turned(rnd(0, 360), rnd(-260, 260))
                            .fade(0.1, 0.4, 1);
                    leaf.tumble = rnd(3, 7);
                }
                break;
            case LIGHT:
                beam(0.55, 0.62, 2.0);
                for (int i = 0, n = some(6, share); i < n; i++) {
                    add(SignatureSprite.STAR_GOLD).when(rnd(0.08, 0.36), rnd(0.28, 0.42)).at(slot(i, n, 0.56), rnd(-0.5, 0.5))
                            .thrown(0, 0.3, 0, 0).size(0.08, rnd(0.20, 0.32)).turned(rnd(0, 40), 60).fade(0.4, 0.4, 1);
                }
                break;
            default:
                for (int i = 0, n = some(8, share); i < n; i++) {
                    add(i % 4 == 0 ? SignatureSprite.SPARK_GOLD : SignatureSprite.SPARK_STEEL).when(0.16 + rnd(0, 0.03), rnd(0.28, 0.46))
                            .at(slot(i, n, 0.42), 0.44).thrown(-85 + 170 * (i + 0.5) / n, rnd(2.4, 4.4), 4, 6).size(0.32, 0.10).facing(false)
                            .fade(0.05, 0.5, 1);
                }
                break;
        }
    }

    private void flames(final int n, final double size) {
        for (int i = 0; i < n; i++) {
            final double big = rnd(0.75, 1.2) * size;
            add(i % 3 == 1 ? SignatureSprite.FLAME_GOLD : SignatureSprite.FLAME).when(0.02 + rnd(0, 0.20), rnd(0.46, 0.72))
                    .at(slot(i, n, 0.46), rnd(0.18, 0.38)).thrown(rnd(-8, 8), rnd(0.8, 1.5), 0.8, 0).size(big, big * 0.45)
                    .turned(rnd(-8, 8), 0).fade(0.16, 0.45, 0.95).flicker = rnd(18, 30);
        }
    }

    /** Un haz de luz que cae sobre la carta desde {@code tall} S de alto. */
    private void beam(final double life, final double peak, final double tall) {
        final Bit b = add(SignatureSprite.BEAM).when(0, life).moved(0, 0.62 - tall / 2).size(tall, tall).turned(180, 0)
                .fade(0.14, 0.45, peak);
        b.flip = 0.78;
    }

    /** El contorno de la carta, que se cierra sobre ella (o se abre). */
    private void outline(final SignatureSprite s, final double at, final double life, final double a, final double b) {
        add(s).when(at, life).size(a, b).fade(0.18, 0.55, 1).fits = true;
    }

    /** Se posa: la onda tumbada a sus pies y dos bocanadas de polvo. */
    private void ground(final int rgb, final double at) {
        final Bit ring = add(SignatureSprite.SHOCK.in(rgb)).when(at, 0.46).at(0, 0.44).size(0.20, 0.62).fade(0.08, 0.15, 0.95);
        ring.flip = 3.3;
        for (int i = 0; i < 2; i++) {
            final double side = i == 0 ? -1 : 1;
            add(SignatureSprite.DUST).when(at, 0.50).at(side * 0.40, 0.46).thrown(side * 78, 1.5, 3.4, 0).size(0.28, 0.72)
                    .turned(rnd(0, 360), side * 50).fade(0.10, 0.25, 0.55);
        }
    }

    // ------------------------------------------------------------------
    //  El proyectil
    // ------------------------------------------------------------------

    private static final int TRAIL = 6;

    private void shoot(final List<Element> es) {
        bend = (random.nextBoolean() ? 1 : -1) * rnd(0.13, 0.22);
        final SignatureSprite[] s = new SignatureSprite[2 + TRAIL];
        s[0] = comet(es.get(0));
        s[1] = head(es.get(0));
        for (int i = 0; i < TRAIL; i++) {
            s[2 + i] = crumb(es.get(i % es.size()));
        }
        shotSprites = s;
        shot = s.length;
    }

    private static SignatureSprite comet(final Element e) {
        switch (e) {
            case LIGHT: return SignatureSprite.EMBER_W;
            case WATER: return SignatureSprite.EMBER_U;
            case SMOKE: return SignatureSprite.EMBER_B;
            case FIRE: return SignatureSprite.EMBER_R;
            case NATURE: return SignatureSprite.EMBER_G;
            default: return SignatureSprite.SPARK_STEEL;
        }
    }

    private static SignatureSprite head(final Element e) {
        switch (e) {
            case LIGHT: return SignatureSprite.STAR_GOLD;
            case WATER: return SignatureSprite.WATER_DROP;
            case SMOKE: return SignatureSprite.SMOKE;
            case FIRE: return SignatureSprite.FIREBALL;
            case NATURE: return SignatureSprite.LEAF_GREEN;
            default: return SignatureSprite.STAR_SILVER;
        }
    }

    private static SignatureSprite crumb(final Element e) {
        switch (e) {
            case LIGHT: return SignatureSprite.STAR_GOLD;
            case WATER: return SignatureSprite.MOTE_TEAL;
            case SMOKE: return SignatureSprite.SMOKE;
            case FIRE: return SignatureSprite.FLAME;
            case NATURE: return SignatureSprite.MOTE_GREEN;
            default: return SignatureSprite.STAR_SILVER;
        }
    }

    /** Lo que tarda en llegar desde esa distancia, con la mesa de ese alto. */
    public static double travel(final double distance, final double height) {
        return Math.max(0.20, Math.min(0.36, distance / (1.3 * Math.max(1, height))));
    }

    /** Un punto de su camino (0 donde sale, 1 donde llega): una curva, no una recta. */
    private void path(final double p, final double sx, final double sy, final double tx, final double ty, final double[] xy) {
        final double mx = (sx + tx) / 2 - (ty - sy) * bend;
        final double my = (sy + ty) / 2 + (tx - sx) * bend;
        final double q = 1 - p;
        xy[0] = q * q * sx + 2 * q * p * mx + p * p * tx;
        xy[1] = q * q * sy + 2 * q * p * my + p * p * ty;
    }

    private final double[] a = new double[2];
    private final double[] b = new double[2];

    private void fly(final double t, final double landAt, final double sx, final double sy, final double tx, final double ty,
            final double s, final double[] out) {
        for (int i = 0; i < shot; i++) {
            SignatureMotion.hide(out, i);
        }
        if (Double.isNaN(sx) || landAt <= 0) {
            return;
        }
        final double p = t / landAt;
        if (p > 0 && p < 1) {
            // Arranca y acelera: llega con fuerza.
            final double e = 0.35 * p + 0.65 * p * p;
            path(e, sx, sy, tx, ty, a);
            path(Math.max(0, e - 0.05), sx, sy, tx, ty, b);
            final double rot = Math.toDegrees(Math.atan2(a[0] - b[0], -(a[1] - b[1])));
            final double on = SignatureMotion.clamp01(p / 0.12);
            final double len = s * (0.8 + 0.7 * p);
            final double rad = Math.toRadians(rot);
            // La punta del cometa es la que va por el camino.
            SignatureMotion.put(out, 0, a[0] - Math.sin(rad) * len * 0.9, a[1] + Math.cos(rad) * len * 0.9, rot, len, 1.25, on);
            final SignatureSprite.Travel kind = shotSprites[1].travel;
            final double turn = kind == SignatureSprite.Travel.DROP ? rot + 180 : kind == SignatureSprite.Travel.TUMBLE ? 900 * t : 300 * t;
            SignatureMotion.putCentered(out, 1, a[0], a[1], turn, s * 0.42, 1, on);
        }
        // La estela se queda donde nacio y se apaga: no persigue a la cabeza.
        for (int i = 0; i < TRAIL; i++) {
            final double born = landAt * (0.22 + 0.72 * (i + 0.5) / TRAIL);
            final double u = (t - born) / 0.26;
            if (u <= 0 || u >= 1) {
                continue;
            }
            final double bp = born / landAt;
            path(0.35 * bp + 0.65 * bp * bp, sx, sy, tx, ty, a);
            final double side = ((i * 0.618) % 1 - 0.5) * s * 0.22;
            SignatureMotion.putCentered(out, 2 + i, a[0] + side, a[1] + side * 0.6 - s * 0.10 * u, 40 * i,
                    s * (0.34 - 0.18 * u), 1, 0.85 * (1 - u));
        }
    }

    // ------------------------------------------------------------------
    //  Lo comun
    // ------------------------------------------------------------------

    private Bit add(final SignatureSprite s) {
        final Bit bit = new Bit(s, random.nextDouble());
        bits.add(bit);
        return bit;
    }

    private double rnd(final double lo, final double hi) {
        return lo + random.nextDouble() * (hi - lo);
    }

    /** El sitio {@code i} de {@code n}, repartidos de lado a lado con un poco de azar. */
    private double slot(final int i, final int n, final double half) {
        return ((i + rnd(0.15, 0.85)) / n * 2 - 1) * half;
    }

    private static int some(final int base, final double share) {
        return Math.max(2, (int) Math.round(base * share));
    }

    private ImpactMotion close() {
        while (bits.size() + shot > MAX) {
            bits.remove(bits.size() - 1);
        }
        for (final Bit x : bits) {
            seconds = Math.max(seconds, x.delay + x.life);
        }
        return this;
    }

    /** Lo que dura desde que llega. */
    public double seconds() {
        return seconds;
    }

    @Override
    public int count() {
        return shot + bits.size();
    }

    @Override
    public SignatureSprite sprite(final int i) {
        return i < shot ? shotSprites[i] : bits.get(i - shot).sprite;
    }

    @Override
    public boolean big(final int i) {
        return false;
    }

    @Override
    public boolean inFront(final int i) {
        return i < shot || bits.get(i - shot).front;
    }

    @Override
    public void frame(final double t, final double duration, final double cardX, final double cardY, final double cardW,
            final double cardH, final double landAt, final double slotX, final double slotY, final double slotH,
            final double[] out) {
        final double s = Math.max(24, Math.min(cardW, cardH));
        if (shot > 0) {
            fly(t, landAt, slotX, slotY, cardX, cardY, s, out);
        }
        final double u = t - landAt;
        for (int i = 0; i < bits.size(); i++) {
            final Bit k = bits.get(i);
            final double tau = u - k.delay;
            final double p = tau / k.life;
            if (tau <= 0 || p >= 1) {
                SignatureMotion.hide(out, shot + i);
                continue;
            }
            final double left = k.drag <= 0 ? 1 : Math.exp(-k.drag * tau);
            final double gone = k.drag <= 0 ? tau : (1 - left) / k.drag;
            double x = k.dx + k.vx * gone;
            double y = k.dy + k.vy * gone + k.gravity * tau * tau / 2;
            double vx = k.vx * left;
            double vy = k.vy * left + k.gravity * tau;
            if (k.r1 > 0) {
                final double e = SignatureMotion.easeOutCubic(p);
                final double an = k.a0 + k.turns * Math.PI * 2 * e;
                final double r = k.r0 + (k.r1 - k.r0) * e;
                x += Math.sin(an) * r;
                y -= Math.cos(an) * r;
                vx += Math.cos(an) * k.turns * 5 + Math.sin(an);
                vy += Math.sin(an) * k.turns * 5 - Math.cos(an);
            }
            final double grow = SignatureMotion.easeOutCubic(p);
            double len = (k.from + (k.to - k.from) * grow) * (k.fits ? cardH : s);
            double flip = k.flip;
            if (k.fits) {
                flip = cardW / Math.max(1, cardH) / FRAME_RATIO;
            } else if (k.tumble > 0) {
                flip = 0.35 + 0.65 * Math.abs(Math.cos(k.tumble * tau + k.seed * 6));
            }
            if (k.flicker > 0) {
                len *= 0.92 + 0.12 * Math.sin(k.flicker * tau + k.seed * 6);
                flip *= 0.92 + 0.14 * Math.sin(k.flicker * 0.7 * tau + k.seed * 9);
            }
            final double rot = k.ahead ? Math.toDegrees(Math.atan2(vx, -vy)) + (k.trails ? 180 : 0) : k.rot + k.spin * tau;
            final double alpha = k.alpha * SignatureMotion.clamp01(p / k.in) * SignatureMotion.clamp01((1 - p) / (1 - k.out));
            SignatureMotion.putCentered(out, shot + i, cardX + k.ox * cardW + x * s, cardY + k.oy * cardH + y * s, rot, len, flip, alpha);
        }
    }

    /** Lo ancho que es una carta por cada alto: el contorno se dibuja asi. */
    static final double FRAME_RATIO = 5.0 / 7;
}
