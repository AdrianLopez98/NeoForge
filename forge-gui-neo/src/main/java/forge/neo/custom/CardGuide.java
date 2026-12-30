package forge.neo.custom;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import forge.neo.NeoText;

/**
 * <b>La ayuda de escribir una carta a mano</b> (hugorocha8618, Discord, 29-12-2026): lo
 * basico de como escribe Forge sus cartas y unos ejemplos que se anyaden con un toque.
 *
 * <p>Los ejemplos hacen cosas que los botones no hacen: quien llega aqui es porque los
 * botones se le quedan cortos. {@code customcardcheck} los guarda todos, asi que si
 * Forge cambia su idioma algun dia, la ayuda no se queda ensenyando algo que falla.
 *
 * <p>Java puro, en el jar: lo comparte Android.
 */
public final class CardGuide {

    /** La guia entera de Forge. En ingles, y solo se abre si el jugador la pide. */
    public static final String FULL =
            "https://github.com/Card-Forge/forge/blob/master/docs/Card-scripting-API/Card-scripting-API.md";

    private CardGuide() {
    }

    /** Una linea de guion y lo que significa. */
    public static final class Line {
        public final String code;
        private final String key;

        Line(final String code, final String key) {
            this.code = code;
            this.key = key;
        }

        public String text() {
            return NeoText.get("custom.guide." + key);
        }
    }

    public static final List<Line> BASICS = List.of(
            new Line("ManaCost:2 R R", "cost"),
            new Line("Types:Legendary Creature Dragon", "types"),
            new Line("PT:4/4", "pt"),
            new Line("K:Flying", "k"),
            new Line("Oracle:Flying\\nWhen this enters, draw a card.", "oracle"));

    public static final List<Line> EFFECTS = List.of(
            new Line("A:", "a"),
            new Line("T:", "t"),
            new Line("S:", "s"),
            new Line("R:", "r"),
            new Line("SVar:", "svar"));

    /** Un efecto listo para anyadir. En sus lineas, {@code TEXT} es lo que se lee en la carta. */
    public static final class Example {
        final String key;
        private final List<String> lines;

        Example(final String key, final String... lines) {
            this.key = key;
            this.lines = List.of(lines);
        }

        /** Como se lee en la carta. */
        public String text() {
            return NeoText.get("custom.guide.ex." + key);
        }

        public List<String> lines() {
            final List<String> out = new ArrayList<>();
            for (final String l : lines) {
                // El motor ya escribe el coste delante de lo que hace una habilidad que se paga.
                out.add(l.replace("TEXT", l.startsWith("A:") ? text().replaceFirst("^[^:\uFF1A]*[:\uFF1A]\\s*", "") : text()));
            }
            return out;
        }
    }

    public static final List<Example> EXAMPLES = List.of(
            new Example("drain",
                    "T:Mode$ ChangesZone | Origin$ Battlefield | Destination$ Graveyard | ValidCard$ Creature.Other"
                            + " | TriggerZones$ Battlefield | Execute$ MyDrain | TriggerDescription$ TEXT",
                    "SVar:MyDrain:DB$ LoseLife | Defined$ Player.Opponent | LifeAmount$ 1 | SubAbility$ MyGain",
                    "SVar:MyGain:DB$ GainLife | Defined$ You | LifeAmount$ 1"),
            new Example("spells",
                    "T:Mode$ SpellCast | ValidCard$ Instant,Sorcery | ValidActivatingPlayer$ You"
                            + " | TriggerZones$ Battlefield | Execute$ MyDraw | TriggerDescription$ TEXT",
                    "SVar:MyDraw:DB$ Draw | Defined$ You | NumCards$ 1"),
            new Example("sacrifice", "A:AB$ Draw | Cost$ Sac<1/Creature> | NumCards$ 1 | SpellDescription$ TEXT"),
            new Example("mana", "A:AB$ Mana | Cost$ T | Produced$ G | Amount$ 2 | SpellDescription$ TEXT"),
            new Example("grow",
                    "S:Mode$ Continuous | Affected$ Card.Self | AddPower$ MyCount | AddToughness$ MyCount | Description$ TEXT",
                    "SVar:MyCount:Count$Valid Creature.YouCtrl+Other"),
            new Example("weaken",
                    "S:Mode$ Continuous | Affected$ Creature.OppCtrl | AddPower$ -1 | AddToughness$ -1 | Description$ TEXT"),
            new Example("tax", "S:Mode$ CantAttackUnless | ValidCard$ Creature | Target$ You | Cost$ 2 | Description$ TEXT"),
            new Example("tapped",
                    "R:Event$ Moved | ValidCard$ Creature.OppCtrl | Destination$ Battlefield | ReplaceWith$ MyTapped"
                            + " | ReplacementResult$ Updated | ActiveZones$ Battlefield | Description$ TEXT",
                    "SVar:MyTapped:DB$ Tap | ETB$ True | Defined$ ReplacedCard"));

    /** Si la carta ya lleva ese ejemplo tal cual. */
    public static boolean has(final CustomCard card, final Example e) {
        return Arrays.asList(CardForm.handText(card).split("\\R")).containsAll(e.lines());
    }

    /**
     * Anyade el ejemplo a una carta escrita a mano: sus lineas delante de {@code Oracle:} y
     * su frase al final de lo que se lee. Lo que ya estaba escrito no se toca.
     */
    public static void add(final CustomCard card, final Example e) {
        if (has(card, e)) {
            return;
        }
        final List<String> out = new ArrayList<>(Arrays.asList(CardForm.handText(card).stripTrailing().split("\\R")));
        out.removeIf(String::isBlank);
        int at = out.size();
        for (int i = 0; i < out.size(); i++) {
            if (out.get(i).startsWith("Oracle:")) {
                at = i;
            }
        }
        if (at == out.size()) {
            out.add("Oracle:" + e.text());
        } else {
            final String before = out.get(at).stripTrailing();
            out.set(at, before + (before.equals("Oracle:") ? "" : "\\n") + e.text());
        }
        out.addAll(at, e.lines());
        CardForm.setHandText(card, String.join("\n", out));
    }
}
