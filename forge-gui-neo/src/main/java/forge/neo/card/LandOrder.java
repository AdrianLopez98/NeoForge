package forge.neo.card;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import forge.card.CardRules;
import forge.card.CardTypeView;
import forge.card.ColorSet;
import forge.card.MagicColor;
import forge.game.card.CardView;
import forge.game.card.CardView.CardStateView;

/**
 * Las tierras de la mesa, juntas por color y luego por nombre.
 *
 * <p>Pedido en Discord (11-10-2026), con capturas de un movil plegable: con
 * «Apilar las cartas iguales» apagado, las tierras salian en el orden en que se
 * jugaron — bosque, pantano, pantano, bosque, pantano, yermo — y para saber
 * cuanto mana de cada color tienes habia que contarlas una a una. Apiladas casi
 * no se notaba (las iguales se juntan solas), pero las pilas tambien iban en
 * orden de juego.
 *
 * <p>El color de una tierra no es el suyo (las tierras son incoloras) sino <b>el
 * que da</b>: sus tipos basicos (un Bosque nevado o un Watery Grave los
 * llevan) y, si no tiene ninguno, su identidad de color, que son los simbolos de
 * mana de su texto. El orden es el de {@link ColorSet#getOrderWeight()}, el
 * mismo que usa la mano ({@link HandOrder}): incoloras, blanco, azul, negro,
 * rojo, verde y luego las de varios colores. Es estable: dos iguales siguen en
 * el orden en que se jugaron.
 *
 * <p>Clase pura: la usan la mesa del escritorio ({@code PlayerField}) y la de
 * Android por el jar.
 */
public final class LandOrder {

    private static final String[] BASIC_TYPES = {"Plains", "Island", "Swamp", "Mountain", "Forest"};
    private static final byte[] BASIC_COLORS = {
        MagicColor.WHITE, MagicColor.BLUE, MagicColor.BLACK, MagicColor.RED, MagicColor.GREEN};

    private LandOrder() {
    }

    /** Los colores que da esa tierra, como mascara de {@link MagicColor}. 0 si ninguno o no se sabe. */
    public static int colorsOf(final CardView cv) {
        final CardStateView st = cv == null ? null : cv.getCurrentState();
        if (st == null) {
            return 0;
        }
        int mask = 0;
        final CardTypeView type = st.getType();
        if (type != null) {
            for (int i = 0; i < BASIC_TYPES.length; i++) {
                if (type.hasSubtype(BASIC_TYPES[i])) {
                    mask |= BASIC_COLORS[i];
                }
            }
        }
        if (mask == 0 && st.getName() != null) {
            try {
                final CardRules rules = forge.StaticData.instance().getCommonCards().getRules(st.getName(), false);
                if (rules != null && rules.getColorIdentity() != null) {
                    mask = rules.getColorIdentity().getColor();
                }
            } catch (final RuntimeException ignored) {
                // Una ficha o una carta que la base no conoce: incolora.
            }
        }
        return mask;
    }

    /** La clave de orden de una tierra: el peso de su color y su nombre. */
    public static String keyOf(final CardView cv) {
        final CardStateView st = cv == null ? null : cv.getCurrentState();
        final String name = st == null || st.getName() == null ? "" : st.getName().toLowerCase(Locale.ROOT);
        final float weight = ColorSet.fromMask(colorsOf(cv)).getOrderWeight();
        return String.format(Locale.ROOT, "%09.4f|%s", weight, name);
    }

    /** Una copia ordenada; la lista que llega no se toca. */
    public static List<CardView> sorted(final List<CardView> lands) {
        final List<CardView> out = new ArrayList<>(lands);
        // La clave se calcula UNA vez por carta: mirar la base de reglas en cada
        // comparacion seria hacerlo n·log n veces en cada repintado de la mesa.
        final Map<CardView, String> keys = new HashMap<>();
        for (final CardView cv : out) {
            keys.put(cv, keyOf(cv));
        }
        out.sort(Comparator.comparing(keys::get));
        return out;
    }

    // ---------------------------------------------------------------
    // Apilar las tierras por el mana que dan (Discord, 01-12-2026: "stack
    // lands by mana they produce and not by name ... Lands make a very long
    // line on the bottom in commander-like formats"). Ajuste apagado de
    // fabrica: NeoSettings.STACK_LANDS_BY_MANA.
    // ---------------------------------------------------------------

    private static final java.util.concurrent.ConcurrentHashMap<String, String> MANA_KEYS =
            new java.util.concurrent.ConcurrentHashMap<>();

    /**
     * Lo que dice "esta tierra hace lo mismo que aquella": las opciones de maná
     * que da al girarla, ordenadas ("B,G"), o {@code null} si no se puede
     * apilar con otras de nombre distinto. Un Forest y una tierra que solo
     * dice "{T}: Add {G}" dan "G"; Overgrown Tomb (tipos Swamp Forest) y
     * Woodland Cemetery ("Combo B G") dan "B,G"; Gruul Turf ("R G" de una
     * vez) da "RG", que no es lo mismo.
     *
     * <p>Solo si girarla para maná es <b>lo unico</b> que hace en la mesa:
     * sin otras habilidades activadas (Rogue's Passage), sin coste mas que
     * {T}, sin nada detras del maná (las de dolor: Karplusan Forest te hace
     * daño), sin estaticas (Urborg) ni disparos que no sean al entrar. Lo de
     * entrar girada ("unless you control...") da igual: ya ha entrado. Y nunca
     * si ahora es criatura. Se mira el GUION (por nombre, una vez), no lo que
     * la carta tiene ahora: con Blood Moon seguirian apiladas por lo impreso.
     */
    public static String manaStackKey(final CardView cv) {
        final CardStateView st = cv == null ? null : cv.getCurrentState();
        if (st == null || st.getName() == null || st.getName().isEmpty()) {
            return null;
        }
        final CardTypeView type = st.getType();
        if (type == null || !type.isLand() || type.isCreature()) {
            return null;
        }
        final String key = MANA_KEYS.computeIfAbsent(st.getName(), LandOrder::scriptManaKey);
        return key.isEmpty() ? null : key;
    }

    /** "" si no se apila por maná. */
    static String scriptManaKey(final String name) {
        try {
            final CardRules rules = forge.StaticData.instance().getCommonCards().getRules(name, false);
            if (rules == null || rules.getOtherPart() != null) {
                return "";
            }
            return manaKeyOf(rules.getMainPart());
        } catch (final RuntimeException e) {
            return "";
        }
    }

    /** La clave de una cara, o "" (publica para el comprobador). */
    public static String manaKeyOf(final forge.card.ICardFace face) {
        if (face == null || face.getType() == null || !face.getType().isLand()) {
            return "";
        }
        final java.util.TreeSet<String> options = new java.util.TreeSet<>();
        for (int i = 0; i < BASIC_TYPES.length; i++) {
            if (face.getType().hasSubtype(BASIC_TYPES[i])) {
                options.add(MagicColor.toShortString(BASIC_COLORS[i]));
            }
        }
        for (final String a : face.getAbilities()) {
            final Map<String, String> params = params(a);
            if (!"Mana".equals(params.get("AB")) || !"T".equals(params.get("Cost"))) {
                return "";
            }
            for (final String k : params.keySet()) {
                if (!ALLOWED_MANA_PARAMS.contains(k)) {
                    return "";
                }
            }
            final String produced = params.get("Produced");
            if (produced == null || produced.isBlank()) {
                return "";
            }
            final String amount = params.getOrDefault("Amount", "1");
            if (produced.startsWith("Combo ") && "1".equals(amount)) {
                for (final String one : produced.substring(6).trim().split("\\s+")) {
                    options.add(one);
                }
            } else {
                options.add(produced.replace(" ", "") + ("1".equals(amount) ? "" : "x" + amount));
            }
        }
        if (face.getStaticAbilities() != null && face.getStaticAbilities().iterator().hasNext()) {
            return "";
        }
        for (final String t : face.getTriggers()) {
            final Map<String, String> params = params(t);
            if (!"ChangesZone".equals(params.get("Mode")) || !"Battlefield".equals(params.get("Destination"))
                    || !"Card.Self".equals(params.get("ValidCard"))) {
                return "";
            }
        }
        for (final String k : face.getKeywords()) {
            if (!k.toLowerCase(Locale.ROOT).contains("cycling")) {
                return "";
            }
        }
        return options.isEmpty() ? "" : String.join(",", options);
    }

    private static final java.util.Set<String> ALLOWED_MANA_PARAMS =
            java.util.Set.of("AB", "Cost", "Produced", "Amount", "SpellDescription", "AILogic");

    /** "AB$ Mana | Cost$ T | Produced$ G" -> {AB=Mana, Cost=T, Produced=G}. */
    private static Map<String, String> params(final String line) {
        final Map<String, String> out = new HashMap<>();
        for (final String part : line.split("\\|")) {
            final int d = part.indexOf('$');
            if (d > 0) {
                out.put(part.substring(0, d).trim(), part.substring(d + 1).trim());
            }
        }
        return out;
    }
}
