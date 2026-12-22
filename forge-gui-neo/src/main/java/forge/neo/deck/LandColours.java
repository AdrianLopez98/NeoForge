package forge.neo.deck;

import java.util.Map;

import forge.card.CardRules;
import forge.card.ColorSet;
import forge.card.ICardFace;
import forge.card.MagicColor;
import forge.deck.Deck;
import forge.item.PaperCard;
import forge.neo.card.LandOrder;

/**
 * <b>Que colores dan las tierras de un mazo</b> (Discord, 22-12-2026: <i>"does it
 * show the color distribution of your lands anywhere? ... a little cheat bar with
 * the summation from the lands would be cool"</i>). Al lado de los simbolos que
 * piden los hechizos ({@link DeckEditor#colourPipsOf}) se ve si faltan fuentes.
 *
 * <p>Se cuentan <b>tierras</b>, no manas: una doble cuenta una vez en cada uno de
 * sus colores. Sale del guion de la carta, sin partida:
 *
 * <ul>
 *   <li>los tipos basicos (Forest, y una Breeding Pool);</li>
 *   <li>las habilidades de mana, cuesten lo que cuesten (una de las que hacen dano
 *       tambien da color);</li>
 *   <li>la que da <b>cualquiera</b> (Command Tower, City of Brass) cuenta en los
 *       colores DEL MAZO: en uno azul y negro, una City of Brass no es una fuente
 *       blanca.</li>
 * </ul>
 *
 * <p>Las que buscan otra tierra (Evolving Wilds) no cuentan: no dan mana.
 *
 * <p>Java sin nada que Android no tenga: la usan los dos.
 */
public final class LandColours {

    private static final byte[] COLORS = {MagicColor.WHITE, MagicColor.BLUE, MagicColor.BLACK, MagicColor.RED, MagicColor.GREEN};
    private static final String LETTERS = "WUBRG";
    private static final String[] TYPES = {"Plains", "Island", "Swamp", "Mountain", "Forest"};

    private LandColours() {
    }

    /** Cuantas tierras del mazo dan cada color, en el orden WUBRG. */
    public static int[] of(final Deck deck, final Iterable<PaperCard> commanders) {
        final int[] out = new int[5];
        if (deck == null) {
            return out;
        }
        final int used = usedColours(deck, commanders);
        for (final Map.Entry<PaperCard, Integer> e : deck.getMain()) {
            final CardRules rules = e.getKey().getRules();
            if (rules == null || !rules.getType().isLand()) {
                continue;
            }
            final int mask = maskOf(rules, used);
            for (int i = 0; i < 5; i++) {
                if ((mask & 1 << i) != 0) {
                    out[i] += e.getValue();
                }
            }
        }
        return out;
    }

    /** Los colores del mazo: los de su comandante, o los que piden sus hechizos. */
    private static int usedColours(final Deck deck, final Iterable<PaperCard> commanders) {
        int mask = 0;
        boolean any = false;
        for (final PaperCard c : commanders) {
            any = true;
            final ColorSet id = c.getRules().getColorIdentity();
            for (int i = 0; i < 5; i++) {
                if (id.hasAnyColor(COLORS[i])) {
                    mask |= 1 << i;
                }
            }
        }
        if (any) {
            return mask;
        }
        final int[] pips = DeckEditor.colourPipsOf(deck, commanders);
        for (int i = 0; i < 5; i++) {
            if (pips[i] > 0) {
                mask |= 1 << i;
            }
        }
        return mask;
    }

    /** Los colores de esa tierra (un bit por color, WUBRG), con {@code used} donde da cualquiera. */
    static int maskOf(final CardRules rules, final int used) {
        int mask = faceMask(rules.getMainPart(), used);
        final ICardFace other = rules.getOtherPart();
        if (other != null && other.getType() != null && other.getType().isLand()) {
            // Las dos caras son tierra (Brightclimb Pathway): da una o la otra.
            mask |= faceMask(other, used);
        }
        return mask;
    }

    private static int faceMask(final ICardFace face, final int used) {
        int mask = 0;
        if (face == null) {
            return mask;
        }
        for (int i = 0; i < TYPES.length; i++) {
            if (face.getType().hasSubtype(TYPES[i])) {
                mask |= 1 << i;
            }
        }
        if (face.getAbilities() == null) {
            return mask;
        }
        for (final String line : face.getAbilities()) {
            final Map<String, String> params = LandOrder.params(line);
            if ("ManaReflected".equals(params.get("AB"))) {
                // Reflecting Pool, Exotic Orchard: lo que den las demas.
                mask |= used;
                continue;
            }
            final String produced = "Mana".equals(params.get("AB")) ? params.get("Produced") : null;
            if (produced == null) {
                continue;
            }
            for (final String one : produced.trim().split("\\s+")) {
                final int i = one.length() == 1 ? LETTERS.indexOf(one.charAt(0)) : -1;
                if (i >= 0) {
                    mask |= 1 << i;
                } else if (one.equals("Any") || one.equals("Chosen") || one.equals("ColorIdentity")) {
                    mask |= used;
                }
            }
        }
        return mask;
    }
}
