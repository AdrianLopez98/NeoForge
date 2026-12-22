package forge.neo.match;

import forge.neo.match.LayeredSignature.Beams;
import forge.neo.match.LayeredSignature.Burst;
import forge.neo.match.LayeredSignature.Drift;
import forge.neo.match.LayeredSignature.Flow;
import forge.neo.match.LayeredSignature.Halo;
import forge.neo.match.LayeredSignature.Meteor;
import forge.neo.match.LayeredSignature.Orbit;
import forge.neo.match.LayeredSignature.Pillar;
import forge.neo.match.LayeredSignature.Rise;
import forge.neo.match.LayeredSignature.Shock;
import forge.neo.match.LayeredSignature.Sweep;
import forge.neo.match.LayeredSignature.Twinkle;

/**
 * <b>Las coreografias de {@link SpellSignature}</b>: las mismas capas que las
 * entradas de comandante, sin carta. Aqui la "carta" de las capas es el centro
 * de lo que se golpea: la mesa entera en las limpiezas (un rectangulo de medio
 * alto en el centro) o la carta objetivo en las quitadas. {@code landAt} es el
 * golpe ({@link SpellSignature#IMPACT_AT}): lo de antes prepara, y al golpe
 * estalla. Ninguna pasa de 40 dibujos.
 *
 * <p>Cada una cuenta <b>lo que hace la carta</b>, no solo su color (22-12-2026):
 * Cyclonic Rift se traga cartas, Chaos Warp las baraja, Swords deja espigas.
 */
final class SpellBlasts {

    private SpellBlasts() {
    }

    /** Blasphemous Act: un meteorito en diagonal y, al caer, la bola de fuego, dos ondas, rocas, llamas y humo negro. */
    static LayeredSignature blasphemousAct(final double w, final double h) {
        return new LayeredSignature(w, h,
                new Burst(5, 360, 0.75, -0.05, true, 0xB1A6L, SignatureSprite.SMOKE_BLACK),
                new Meteor(6, 0.55),
                new Shock(SignatureSprite.AURA.in(0xFF9A3C), 0, 3.6, 0.50, 1, 0),
                new Shock(SignatureSprite.FIREBALL, 0, 1.75, 0.46, 1, 70),
                new Shock(SignatureSprite.SHOCK.in(0xFFC878), 0, 3.4, 0.55, 0.42, 0),
                new Shock(SignatureSprite.SHOCK.in(0xFF6A2A), 0.09, 2.6, 0.55, 0.42, 0),
                new Burst(22, 360, 0.24, 0.8, true, 0xB1A5L,
                        SignatureSprite.ROCK_HOT, SignatureSprite.FLAME, SignatureSprite.EMBER_R, SignatureSprite.SPARK_GOLD));
    }

    /** Wrath of God: la luz entra a rayos por toda la mesa y, al golpe, una columna revienta en el centro con estrellas y plumas. */
    static LayeredSignature wrathOfGod(final double w, final double h) {
        return new LayeredSignature(w, h,
                new Beams(6, 0.0, 0.05, 0.80, 0x3A70L, false),
                new Shock(SignatureSprite.AURA.in(0xFFE2A0), 0, 4.4, 0.70, 1, 0),
                new Pillar(),
                new Shock(SignatureSprite.GLORY, 0, 2.4, 0.75, 1, 40),
                new Shock(SignatureSprite.SHOCK.in(0xFFF0C4), 0.0, 4.6, 0.60, 0.42, 0),
                new Shock(SignatureSprite.SHOCK.in(0xFFD98A), 0.10, 3.2, 0.60, 0.42, 0),
                new Twinkle(10, false, 0.07, 1, 0x3A71L, SignatureSprite.STAR_GOLD),
                new Burst(14, 360, 0.24, 0.12, true, 0x3A72L, SignatureSprite.STAR_GOLD, SignatureSprite.FEATHER_WHITE,
                        SignatureSprite.SPARK_GOLD));
    }

    /** Damnation: la luz se la traga un anillo morado y del humo sale una calavera. */
    static LayeredSignature damnation(final double w, final double h) {
        return new LayeredSignature(w, h,
                new Drift(10, Flow.FALL, 0.05, 1, true, false, 0xDA4AL, SignatureSprite.ASH),
                new Halo(SignatureSprite.VORTEX.in(0x7A3CC0), true, 0.0, 1.9, -260, 0, 0, 0),
                new Shock(SignatureSprite.AURA.in(0x8A3FE0), 0, 3.4, 0.65, 1, 0),
                new Burst(8, 360, 0.85, 0, true, 0xDA4BL, SignatureSprite.SMOKE),
                new Shock(SignatureSprite.SHOCK.in(0xC48CFF), 0, 3.6, 0.60, 1, 0),
                new Shock(SignatureSprite.SKULL, 0.03, 0.95, 0.90, 1, 0),
                new Burst(10, 360, 0.26, -0.15, true, 0xDA4CL, SignatureSprite.FLAME_PURPLE, SignatureSprite.EMBER_B));
    }

    /** Toxic Deluge: sube la marea: nubes verdes, burbujas y gotas de veneno. */
    static LayeredSignature toxicDeluge(final double w, final double h) {
        return new LayeredSignature(w, h,
                new Drift(9, Flow.RISE, 0.42, 0.6, true, false, 0x7070L, SignatureSprite.SMOKE_GREEN),
                new Drift(12, Flow.RISE, 0.055, 1, false, false, 0x7071L, SignatureSprite.MOTE_GREEN),
                new Shock(SignatureSprite.AURA.in(0x7CCB3C), 0, 3.4, 0.60, 1, 0),
                new Shock(SignatureSprite.SHOCK.in(0xB4F06A), 0, 3.4, 0.62, 0.42, 0),
                new Burst(6, 360, 0.7, -0.1, true, 0x7073L, SignatureSprite.SMOKE_GREEN),
                new Burst(10, 360, 0.18, 0.5, false, 0x7072L, SignatureSprite.SPARK_GREEN, SignatureSprite.MOTE_GREEN));
    }

    /** Cyclonic Rift: un remolino que se traga cartas de toda la mesa, y al cerrarse estalla en agua. */
    static LayeredSignature cyclonicRift(final double w, final double h) {
        return new LayeredSignature(w, h,
                new Halo(SignatureSprite.AURA.in(0x3E8FE0), true, 0.0, 2.6, 0, 0, 0, 0),
                new Halo(SignatureSprite.VORTEX, true, 0.0, 2.3, -420, 0, 0, 0),
                new Orbit(10, 0.0, 0.42, 1.25, 0.9, 0.24, true, SignatureSprite.CARD_BACK),
                new Orbit(12, 0.0, 0.46, 1.0, 1.3, 0.13, true, SignatureSprite.SPARK_BLUE, SignatureSprite.MOTE_TEAL),
                new Shock(SignatureSprite.AURA.in(0x8FD0FF), 0, 3.2, 0.50, 1, 0),
                new Shock(SignatureSprite.SHOCK.in(0xA8E0FF), 0, 3.8, 0.60, 1, 0),
                new Burst(12, 360, 0.20, 0.7, false, 0xC7C1L, SignatureSprite.WATER_DROP, SignatureSprite.SPARK_BLUE));
    }

    /** Farewell: un barrido de luz de lado a lado y todo se vuelve estrellas y plumas que suben. */
    static LayeredSignature farewell(final double w, final double h) {
        return new LayeredSignature(w, h,
                new Sweep(SignatureSprite.SLASH_GLOW_WHITE, SignatureSprite.SLASH_WHITE, 3.2,
                        new double[] {0.26}, new double[] {90}),
                new Shock(SignatureSprite.AURA.in(0xF4F1FF), 0, 4.4, 0.70, 0.55, 0),
                new Shock(SignatureSprite.GLORY, 0, 2.2, 0.80, 1, 30),
                new Drift(10, Flow.RISE, 0.10, 0.6, true, false, 0xFA2DL, SignatureSprite.FEATHER_WHITE),
                new Twinkle(12, false, 0.07, 1, 0xFA2EL, SignatureSprite.STAR_SILVER),
                new Burst(12, 360, 0.22, -0.05, true, 0xFA2FL, SignatureSprite.STAR_SILVER));
    }

    /** Supreme Verdict: tres rayos, y al tercero la mesa se rompe en esquirlas de cristal. */
    static LayeredSignature supremeVerdict(final double w, final double h) {
        return new LayeredSignature(w, h,
                new Sweep(SignatureSprite.LIGHTNING_GLOW, SignatureSprite.LIGHTNING, 2.2,
                        new double[] {0.22, 0.32, 0.42}, new double[] {-14, 18, -4}),
                new Shock(SignatureSprite.AURA.in(0xA8D8FF), 0, 3.6, 0.50, 1, 0),
                new Shock(SignatureSprite.HIT.in(0xD8EEFF), 0, 2.6, 0.30, 1, 20),
                new Shock(SignatureSprite.SHOCK.in(0xD8EEFF), 0, 3.6, 0.55, 1, 0),
                new Burst(14, 360, 0.34, 0.7, true, 0x5E7EL, SignatureSprite.SHARD),
                new Burst(12, 360, 0.20, 0.1, false, 0x5E7DL, SignatureSprite.SPARK_BLUE, SignatureSprite.STAR_SILVER));
    }

    /** Swords to Plowshares: un tajo de luz sobre el objetivo, y de el salen espigas. */
    static LayeredSignature swords(final double w, final double h) {
        return new LayeredSignature(w, h,
                new Sweep(SignatureSprite.SLASH_GLOW_WHITE, SignatureSprite.SLASH_WHITE, 1.45,
                        new double[] {0.30, 0.42}, new double[] {-55, 48}).centred(),
                new Shock(SignatureSprite.AURA.in(0xFFE2A0), 0, 2.2, 0.50, 1, 0),
                new Shock(SignatureSprite.SHOCK.in(0xFFEFC8), 0.02, 2.2, 0.50, 1, 0),
                new Burst(7, 360, 0.42, 0.5, true, 0x5D02L, SignatureSprite.STRAW),
                new Burst(12, 360, 0.24, 0.3, false, 0x5D01L, SignatureSprite.SPARK_GOLD, SignatureSprite.STAR_GOLD));
    }

    /** Path to Exile: un portal que gira, el contorno de la carta que se abre y todo sube en estrellas. */
    static LayeredSignature path(final double w, final double h) {
        return new LayeredSignature(w, h,
                new Halo(SignatureSprite.RAYS.in(0xFFE8B4), true, 0.0, 1.9, 90, 0, 0, 0),
                new Halo(SignatureSprite.GLORY, true, 0.02, 1.4, -60, 0, 0, 0),
                new Shock(SignatureSprite.FRAME.in(0xFFF4D4), 0, 1.35, 0.55, 1, 0),
                new Shock(SignatureSprite.AURA.in(0xFFF0C8), 0, 2.4, 0.55, 1, 0),
                new Shock(SignatureSprite.SHOCK.in(0xFFF0C8), 0.03, 2.4, 0.55, 1, 0),
                new Rise(12, 0.14, 1.1, 1, 0x9A70L, SignatureSprite.STAR_SILVER, SignatureSprite.MOTE_GOLD),
                new Burst(12, 360, 0.30, -0.1, true, 0x9A71L, SignatureSprite.STAR_SILVER, SignatureSprite.STAR_GOLD));
    }

    /** Chaos Warp: un remolino que se traga el objetivo y escupe cartas barajadas. */
    static LayeredSignature chaosWarp(final double w, final double h) {
        return new LayeredSignature(w, h,
                new Halo(SignatureSprite.VORTEX.in(0xC04AE0), true, 0.0, 2.3, 460, 0, 0, 0),
                new Halo(SignatureSprite.VORTEX.in(0xFF5A32), true, 0.0, 1.5, -380, 0, 0, 0),
                new Orbit(12, 0.0, 0.42, 1.3, 1.3, 0.17, true, SignatureSprite.SPARK_RED, SignatureSprite.SPARK_PURPLE),
                new Shock(SignatureSprite.AURA.in(0xE05AA0), 0, 2.4, 0.50, 1, 0),
                new Shock(SignatureSprite.SHOCK.in(0xFF9A6A), 0, 2.4, 0.50, 1, 0),
                new Burst(7, 360, 0.42, 0.4, true, 0xC4A1L, SignatureSprite.CARD_BACK),
                new Burst(12, 360, 0.26, 0.2, false, 0xC4A0L, SignatureSprite.SPARK_RED, SignatureSprite.SPARK_PURPLE));
    }
}
