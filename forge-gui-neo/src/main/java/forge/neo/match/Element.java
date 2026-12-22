package forge.neo.match;

import java.util.ArrayList;
import java.util.List;

/**
 * UN ELEMENTO POR COLOR (Ana, 18-10-2026: <i>"cuando juegas un instantaneo
 * negro que salga como humillo morado, cuando juegas uno rojo algo de
 * fuego"</i>). De que esta hecho el efecto de una carta; una multicolor mezcla
 * los suyos.
 */
public enum Element {
    /** Blanco: luz que cae y estrellas. */
    LIGHT(0xFFE6A8, 0xE39A34, 0xFFF1D2),
    /** Azul: ondas y gotas. */
    WATER(0x62B8FF, 0x2C5FE6, 0x3E8CFF),
    /** Negro: humo morado. */
    SMOKE(0xA66CF0, 0x5E22C4, 0x8A3FF0),
    /** Rojo: fuego y brasas. */
    FIRE(0xFF8036, 0xE3260F, 0xFF3A18),
    /** Verde: hojas y motas de luz. */
    NATURE(0x6EDC7A, 0x149A60, 0x2CCB62),
    /** Incoloro: chispas de metal. */
    METAL(0xC4D8EE, 0x6488B8, 0xA8C4E4),
    /** El de un comandante incoloro: oro, que es un comandante. */
    GOLD(0xF2C66D, 0xD2741E, 0xF2B44A);

    /** Su luz: la de los rayos, las ondas y los resplandores. */
    public final int rgb;
    /** La misma luz, honda: lo que hay lejos del foco. Con un solo tono, un naranja sobre negro se ve marron. */
    public final int deep;
    /** La de su haz en un abanico de varios colores: mas viva, que ahi se ve a medio gas sobre la mesa oscura. */
    public final int beam;

    Element(final int rgb, final int deep, final int beam) {
        this.rgb = rgb;
        this.deep = deep;
        this.beam = beam;
    }

    /** Los de esos colores de mana, en el orden WUBRG. Vacio si es incoloro. */
    public static List<Element> of(final boolean w, final boolean u, final boolean b, final boolean r, final boolean g) {
        final List<Element> out = new ArrayList<>(5);
        if (w) {
            out.add(LIGHT);
        }
        if (u) {
            out.add(WATER);
        }
        if (b) {
            out.add(SMOKE);
        }
        if (r) {
            out.add(FIRE);
        }
        if (g) {
            out.add(NATURE);
        }
        return out;
    }
}
