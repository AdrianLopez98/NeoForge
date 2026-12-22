package forge.neo.rogue;

import java.util.Locale;

/**
 * <b>El dibujo de las cartas de Rogue Commander que no tienen imagen</b>
 * (Discord, 29-11-2026: <i>"can you add some placeholder images (traits,
 * planar dice, etc) for new rogue mode like you did for relics in
 * ascent?"</i>).
 *
 * <p>Los rasgos, maldiciones, heridas y curiosidades de Rogue son cartas de
 * Forge que no existen en Magic: Scryfall no tiene arte que bajar. Se pintaban
 * como una carta vacia (PC) o con el arte inventado de colores (Android). Aqui
 * se elige, para cada una, una silueta de las de las reliquias de Ascenso
 * ({@code forge.neo.card.RelicEmblem.Motif}, por NOMBRE: esta clase no toca
 * JavaFX porque Android la usa por el jar) y un tono:
 *
 * <ul>
 *   <li>la silueta, por la palabra que lleva el nombre ("Banner Of War" es un
 *       estandarte, "Idol Of Luck" un idolo, "Wound - Arm" un colmillo...);</li>
 *   <li>el tono, por la familia: lo que te da el cofre en azul, lo de los
 *       personajes y eventos en dorado, las maldiciones y heridas en rojo, las
 *       curiosidades de Gonti en violeta y el dado planar en acero.</li>
 * </ul>
 *
 * <p>Lo que no se reconoce devuelve null y se pinta como siempre: una carta
 * nueva de Forge no puede romper el dibujo. Los colores van aqui, en
 * hexadecimal, para que el PC y Android pinten el mismo tono.
 */
public final class RogueEmblems {

    private RogueEmblems() {
    }

    /** Los cinco tonos: fondo de la ventana, marco, tinta y huecos (hex "#RRGGBB"). */
    public enum Tone {
        /** El dado planar y los modificadores: acero, como las reliquias comunes. */
        STEEL("#7A8798", "#D3DCE7", "#1A2028"),
        /** Lo que da el cofre: azul, como las raras. */
        BLUE("#4A9BE0", "#B7DBFF", "#0F1922"),
        /** Rasgos de personaje (Henzie, Narset, Tyvar) y de evento: dorado, como las de jefe. */
        GOLD("#E0A63C", "#FFDFA0", "#1E1709"),
        /** Las curiosidades de Gonti: violeta, como las legendarias. */
        VIOLET("#C071E8", "#F0CCFF", "#190D26"),
        /** Maldiciones, ira y heridas: el rojo de peligro de la mesa. */
        RED("#D9534F", "#F6C9C7", "#241012");

        public final String frame;
        public final String ink;
        public final String hole;

        Tone(final String frame, final String ink, final String hole) {
            this.frame = frame;
            this.ink = ink;
            this.hole = hole;
        }
    }

    /** La silueta (un nombre de {@code RelicEmblem.Motif}) y el tono de una carta. */
    public static final class Emblem {
        public final String motif;
        public final Tone tone;

        Emblem(final String motif, final Tone tone) {
            this.motif = motif;
            this.tone = tone;
        }

        /** El nombre del PNG exportado para Android: {@code die_steel}. */
        public String key() {
            return motif.toLowerCase(Locale.ROOT) + "_" + tone.name().toLowerCase(Locale.ROOT);
        }
    }

    /** El dado planar: lo crea el motor en la zona de mando con Planechase. */
    public static final String PLANAR_DICE = "Planar Dice";

    /**
     * La de esa carta, o null si no es de Rogue (o no se reconoce).
     *
     * @param name     el nombre de la carta (en ingles, el del script)
     * @param typeLine la linea de tipo tal cual ("Trait", "Cursed"...), o null
     */
    public static Emblem of(final String name, final String typeLine) {
        if (name == null) {
            return null;
        }
        if (PLANAR_DICE.equals(name)) {
            return new Emblem("DIE", Tone.STEEL);
        }
        // El motor DESCARTA los tipos que no son de Magic ("Trait", "Cursed",
        // "Wound"...): la linea de tipo de estas cartas llega vacia. Se
        // reconocen por el prefijo del nombre ("Chest Trait - ..."), y solo si
        // no tienen un tipo de Magic: una carta de verdad siempre lo tiene.
        // Sin lo que lleve delante: las pantallas de Rogue lo escriben "- Trait"
        // (supertipo vacio, guion y tipo).
        final String type = typeLine == null ? "" : typeLine.replaceFirst("^[^A-Za-z]+", "").trim();
        if (!type.isEmpty() && !ROGUE_TYPE.matcher(type).lookingAt()) {
            return null;
        }
        final String n = name.toLowerCase(Locale.ROOT);
        if (n.startsWith("cursed - ")) {
            return new Emblem("SKULL", Tone.RED);
        }
        if (n.startsWith("wrathful - ")) {
            return new Emblem("FLAME", Tone.RED);
        }
        if (n.startsWith("wound - ") || n.startsWith("descension wound - ")) {
            return new Emblem("FANG", Tone.RED);
        }
        if (n.startsWith("gonti curio - ")) {
            return new Emblem("LANTERN", Tone.VIOLET);
        }
        if (n.startsWith("rogue - ")) {
            return new Emblem("MAP", Tone.STEEL);
        }
        if (n.startsWith("aetherwork - ")) {
            return new Emblem("GEAR", Tone.BLUE);
        }
        if (n.startsWith("henzie trait - ")) {
            return new Emblem("MASK", Tone.GOLD);
        }
        if (n.startsWith("narset trait - ")) {
            return new Emblem("BOOK", Tone.GOLD);
        }
        if (n.startsWith("tyvar trait - ")) {
            return new Emblem("GAUNTLET", Tone.GOLD);
        }
        if (n.startsWith("event trait - ")) {
            return new Emblem("SCROLL", Tone.GOLD);
        }
        if (!n.startsWith("chest trait - ")) {
            return null;
        }
        // Lo del cofre: por la palabra del nombre.
        if (n.contains("banner")) {
            return new Emblem("BANNER", Tone.BLUE);
        }
        if (n.contains("charm")) {
            return new Emblem("GEM", Tone.BLUE);
        }
        if (n.contains("idol")) {
            return new Emblem("IDOL", Tone.BLUE);
        }
        if (n.contains("omen")) {
            return new Emblem("EYE", Tone.BLUE);
        }
        if (n.contains("shield")) {
            return new Emblem("SHIELD", Tone.BLUE);
        }
        if (n.contains("sigil")) {
            return new Emblem("SIGIL", Tone.BLUE);
        }
        if (n.contains("relic")) {
            return new Emblem("CHALICE", Tone.BLUE);
        }
        return new Emblem("SEAL", Tone.BLUE);
    }

    /** Por si algun dia el motor si deja pasar esos tipos. */
    private static final java.util.regex.Pattern ROGUE_TYPE = java.util.regex.Pattern.compile(
            "(Trait|Cursed|Wrathful|Wound|Weird Item|RogueCommander)\\b");

    /** Todas las que pueden salir, para exportar los PNG de Android. */
    public static java.util.List<Emblem> all() {
        final String[][] pairs = {
            {"DIE", "STEEL"}, {"MAP", "STEEL"},
            {"SKULL", "RED"}, {"FLAME", "RED"}, {"FANG", "RED"},
            {"LANTERN", "VIOLET"},
            {"MASK", "GOLD"}, {"BOOK", "GOLD"}, {"GAUNTLET", "GOLD"}, {"SCROLL", "GOLD"},
            {"GEAR", "BLUE"}, {"BANNER", "BLUE"}, {"GEM", "BLUE"}, {"IDOL", "BLUE"}, {"EYE", "BLUE"},
            {"SHIELD", "BLUE"}, {"SEAL", "BLUE"}, {"CHALICE", "BLUE"}, {"SIGIL", "BLUE"},
        };
        final java.util.List<Emblem> out = new java.util.ArrayList<>();
        for (final String[] p : pairs) {
            out.add(new Emblem(p[0], Tone.valueOf(p[1])));
        }
        return out;
    }
}
