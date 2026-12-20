package forge.neo.rogue;

import forge.gamemodes.rogue.RogueRun;
import forge.gamemodes.rogue.effect.EffectResultContext;
import forge.gamemodes.rogue.effect.RogueEffect;
import forge.util.MyRandom;
import java.util.Random;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * El d20 de los eventos, que Forge tira por dentro y no cuenta a nadie.
 *
 * <p>Discord, 20-12-2026: <i>"if I have to roll a D20 dice from a random event,
 * the effect takes place after a pause, but no dice rolling or result of the
 * roll is shown on screen"</i>. Pasa tambien en las pantallas de Forge:
 * {@code RogueEffect.rollD20} se llama dentro de {@code applyEffect} y el numero
 * se queda en una variable local.
 *
 * <p>Para saberlo sin tocarlo: {@link MyRandom} es por hilo y se puede poner, asi
 * que se tira una vez con una semilla nuestra y se aplica el efecto con LA MISMA.
 * Lo que sale es igual de al azar (la semilla sale del azar de siempre) y el
 * azar del hilo se devuelve al acabar. Vale mientras el dado sea lo primero que
 * tira el efecto; {@code RogueCheck} lo comprueba con muchas tiradas.
 */
final class RogueDice {

    /** Lo que ha salido y el renglon de la carta que le toca ("2-9: Enemies - ..."). */
    static final class Roll {
        final int sides;
        final int result;
        final String text;

        Roll(final int sides, final int result, final String text) {
            this.sides = sides;
            this.result = result;
            this.text = text;
        }
    }

    private static final Pattern ROW = Pattern.compile("^(\\d+)(?:-(\\d+))?:\\s*(.+)$");

    private RogueDice() {
    }

    /** Si el efecto tira un d20. */
    static boolean rolls(final RogueEffect effect) {
        return effect.getRawDescription().startsWith("Roll a d20");
    }

    /**
     * Aplica el efecto. Si tira un d20, ANTES de aplicarlo le pasa a {@code show} lo
     * que va a salir (montar el mazo de un enemigo tarda, y la espera iba delante
     * del dado); {@code show} puede quedarse esperando a que lo cierren.
     */
    static Roll apply(final RogueEffect effect, final RogueRun run, final EffectResultContext ctx,
                      final Consumer<Roll> show) {
        if (!rolls(effect)) {
            effect.applyEffect(run, ctx);
            return null;
        }
        final Random before = MyRandom.getRandom();
        final long seed = before.nextLong();
        try {
            MyRandom.setRandom(new Random(seed));
            final int result = effect.rollD20();
            final Roll roll = new Roll(20, result, row(effect.getDescription(), result));
            show.accept(roll);
            MyRandom.setRandom(new Random(seed));
            effect.applyEffect(run, ctx);
            return roll;
        } finally {
            MyRandom.setRandom(before);
        }
    }

    /** El renglon de la descripcion que le toca a ese numero, o "" si no lo hay. */
    static String row(final String description, final int result) {
        for (final String line : description.split("\n")) {
            final Matcher m = ROW.matcher(line.trim());
            if (m.matches()) {
                final int from = Integer.parseInt(m.group(1));
                final int to = m.group(2) == null ? from : Integer.parseInt(m.group(2));
                if (result >= from && result <= to) {
                    return m.group(3).replace("**", ""); // Forge marca asi el nombre de una carta
                }
            }
        }
        return "";
    }
}
