package forge.neo.conquest;

import forge.gamemodes.planarconquest.ConquestEvent.ChaosWheelOutcome;
import java.util.List;

/**
 * La Rueda del Caos: que hay en cada hueco. El orden es el de Forge
 * ({@code ChaosWheelOutcome.wheelSpots}, que es privado) porque el es quien dice
 * cuanto hay que girarla; {@code conquestcheck} comprueba que coinciden, o la rueda
 * se pararia en una cosa y daria otra.
 */
public final class ConquestWheel {

    public static final List<ChaosWheelOutcome> SPOTS = List.of(
            ChaosWheelOutcome.CHAOS, ChaosWheelOutcome.BOOSTER, ChaosWheelOutcome.SHARDS, ChaosWheelOutcome.DOUBLE_BOOSTER,
            ChaosWheelOutcome.PLANESWALK, ChaosWheelOutcome.BOOSTER, ChaosWheelOutcome.DOUBLE_SHARDS, ChaosWheelOutcome.BOOSTER);

    public static final double DEGREES = 360.0 / SPOTS.size();

    private ConquestWheel() {
    }

    /** Donde esta dibujado el centro de un hueco: grados en el sentido del reloj desde arriba, sin girar. */
    public static double centre(final int spot) {
        return -(spot + 0.5) * DEGREES;
    }

    /** Que hueco queda arriba con la rueda girada {@code rotation} grados. */
    public static ChaosWheelOutcome at(final double rotation) {
        final double r = ((rotation % 360) + 360) % 360;
        return SPOTS.get((int) (r / DEGREES) % SPOTS.size());
    }

    public static double rotationFor(final ChaosWheelOutcome outcome) {
        return ChaosWheelOutcome.restingRotation(outcome);
    }
}
