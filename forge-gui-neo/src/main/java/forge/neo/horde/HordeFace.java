package forge.neo.horde;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import forge.neo.NeoText;

/**
 * <b>La cara de las cartas de reglas de la Horda</b>: que se pinta, de que
 * color y que pone.
 *
 * <p>Las cartas que hacen que la Horda sea la Horda ({@link HordeCards}) son
 * nuestras y no tienen imagen en ningun sitio. Llevaban la de una carta de Magic
 * de su tribu (Grave Titan los zombis), y al activarse salia en la pila ese arte
 * <b>con el texto de esa carta</b>, que no tiene nada que ver (Ana,
 * 20-12-2026: <i>"puede ser confuso"</i>). Ahora se dibujan enteras, como las
 * reliquias de Ascenso: silueta de la horda, nombre y lo que hacen.
 *
 * <p>Se reconocen por la <b>clave de imagen</b> ({@link #PREFIX}) y no por el
 * nombre, que va traducido. Quien cargue imagenes tiene que saltarselas
 * ({@link #isKey}): no hay nada que buscar ni que bajar.
 *
 * <p>Sin JavaFX: Android la usa por el jar y pinta la silueta exportada a PNG
 * ({@code assets/horde/<id>.webp}, {@code run.cmd fxexport}).
 * Los colores van aqui, en hexadecimal, para que las dos pinten el mismo tono.
 */
public final class HordeFace {

    /** Lo que llevan delante las claves de imagen de estas cartas. */
    public static final String PREFIX = "neohorde:";

    private static final String FIRST = "first:";

    /** El identificador de la horda ("zombies"). */
    public final String id;
    /** Un nombre de {@code forge.neo.card.RelicEmblem.Motif}. */
    public final String motif;
    /** Fondo, marco, tinta y huecos (hex "#RRGGBB"). */
    public final String back;
    public final String frame;
    public final String ink;
    public final String hole;
    /** La que te da el primer turno, en vez de la de las reglas. */
    public final boolean first;

    private HordeFace(final String id, final String motif, final String back, final String frame,
                      final String ink, final String hole, final boolean first) {
        this.id = id;
        this.motif = motif;
        this.back = back;
        this.frame = frame;
        this.ink = ink;
        this.hole = hole;
        this.first = first;
    }

    /** El dibujo de las que se hace el jugador: una para todas. */
    private static final String MINE = "mine";

    /** Como se llama su dibujo en Android ({@code assets/horde/<esto>.webp}). */
    public String art() {
        return MyHordes.isId(id) ? MINE : id;
    }

    /** Si esa clave de imagen es de una de estas cartas: no hay imagen que buscar. */
    public static boolean isKey(final String imageKey) {
        return imageKey != null && imageKey.startsWith(PREFIX);
    }

    /**
     * Si ese jugador es la Horda: lleva su carta de reglas en la zona de mando.
     * Por la carta y no por el nombre, que va traducido y en red lo pone el
     * idioma del ANFITRION: asi lo reconoce cualquiera, en local, en red (de
     * anfitrion o de invitado), en Android y en las repeticiones.
     */
    public static boolean isHorde(final forge.game.player.PlayerView p) {
        if (p == null) {
            return false;
        }
        final Iterable<forge.game.card.CardView> command = p.getCards(forge.game.zone.ZoneType.Command);
        if (command == null) {
            return false;
        }
        for (final forge.game.card.CardView c : command) {
            final forge.game.card.CardView.CardStateView s = c == null ? null : c.getCurrentState();
            final String key = s == null ? null : s.getImageKey();
            if (isKey(key) && !key.startsWith(PREFIX + FIRST)) {
                return true;
            }
        }
        return false;
    }

    /** La clave de la carta que lleva las reglas de esa horda. */
    static String rulesKey(final Horde horde) {
        return PREFIX + horde.getId();
    }

    /** La clave de la que te da el primer turno. */
    static String firstTurnKey(final Horde horde) {
        return PREFIX + FIRST + horde.getId();
    }

    /** La de esa clave de imagen, o null si no es de estas. */
    public static HordeFace of(final String imageKey) {
        if (!isKey(imageKey)) {
            return null;
        }
        String id = imageKey.substring(PREFIX.length());
        final boolean first = id.startsWith(FIRST);
        if (first) {
            id = id.substring(FIRST.length());
        }
        return make(id, first);
    }

    /** Una por horda, para exportar las siluetas y para la maqueta. */
    public static List<HordeFace> all() {
        final List<HordeFace> out = new ArrayList<>();
        for (final Horde h : Horde.everything()) {
            out.add(make(h.getId(), false));
        }
        out.add(make(MINE, false));
        return Collections.unmodifiableList(out);
    }

    private static HordeFace make(final String id, final boolean first) {
        switch (id) {
            case "zombies":
                return new HordeFace(id, "ZOMBIE", "#1B2620", "#6F9A7E", "#CFE6D5", "#121A15", first);
            case "goblins":
                return new HordeFace(id, "GOBLIN", "#33190F", "#D9693F", "#FFD2BC", "#21100A", first);
            case "minotaurs":
                return new HordeFace(id, "BULL", "#321513", "#C8504A", "#F8CFCB", "#200D0C", first);
            case "humans":
                return new HordeFace(id, "SWORDS", "#2D2818", "#D8BE7A", "#FFF1CC", "#1D190E", first);
            case "beasts":
                return new HordeFace(id, "CLAWS", "#182A18", "#62AE5C", "#D2F0CC", "#0F1B0F", first);
            case "dinosaurs":
                return new HordeFace(id, "TRACK", "#2C2812", "#B9A846", "#F3EBB4", "#1C190B", first);
            case "slivers":
                return new HordeFace(id, "SLIVER", "#251438", "#C071E8", "#F0CCFF", "#190D26", first);
            case "phyrexians":
                return new HordeFace(id, "PHYREXIAN", "#1C2420", "#8FB09A", "#E2EFE4", "#111713", first);
            case "eldrazi":
                return new HordeFace(id, "KRAKEN", "#1F2233", "#8C93C8", "#DEE1FA", "#141623", first);
            // Las de «Mas hordas» (27-12-2026): siluetas que ya habia, cada una con su color.
            case "elves":
                return new HordeFace(id, "LAUREL", "#15291B", "#58B374", "#CFF2D9", "#0D1B12", first);
            case "vampires":
                return new HordeFace(id, "CHALICE", "#2B1019", "#B8405E", "#F6C9D4", "#1B0A10", first);
            case "merfolk":
                return new HordeFace(id, "SHELL", "#10263A", "#4C9BD0", "#CBE7FA", "#0A1825", first);
            case "spirits":
                return new HordeFace(id, "LANTERN", "#1D2838", "#93B4D8", "#E6F1FD", "#121A26", first);
            case "skeletons":
                return new HordeFace(id, "SKULL", "#25241F", "#B5AD94", "#F2EEDF", "#181713", first);
            case "dragons":
                return new HordeFace(id, "FLAME", "#341A0C", "#E8863A", "#FFE0C0", "#221007", first);
            case "elementals":
                return new HordeFace(id, "PEAK", "#2F1F14", "#C98A4E", "#F8E2CB", "#1E130C", first);
            case "insects":
                return new HordeFace(id, "AMULET", "#20280F", "#93B03E", "#EAF4C2", "#141A08", first);
            case "rats":
                return new HordeFace(id, "MOUND", "#262022", "#93808A", "#E9DDE3", "#181416", first);
            case "wolves":
                return new HordeFace(id, "FANG", "#1F2629", "#7F9AA6", "#DCE9EF", "#13181A", first);
            case "cats":
                return new HordeFace(id, "EYE", "#30240F", "#E0AE48", "#FFEBC0", "#1F1708", first);
            case "knights":
                return new HordeFace(id, "SHIELD", "#232B38", "#A9BAD2", "#F0F5FC", "#161C26", first);
            case "angels":
                return new HordeFace(id, "WINGS", "#33301F", "#F0DC98", "#FFF9E2", "#211F13", first);
            case "demons":
                return new HordeFace(id, "HORN", "#2A0F0F", "#D03A34", "#FFCBC6", "#1A0909", first);
            case "pirates":
                return new HordeFace(id, "COMPASS", "#12282A", "#4AA8A8", "#CDF2F1", "#0B1A1B", first);
            case "faeries":
                return new HordeFace(id, "MIRROR", "#2A1A38", "#B48AE0", "#EEDFFF", "#1B1025", first);
            case "spiders":
                return new HordeFace(id, "TOTEM", "#1C1B2B", "#7F78BE", "#DDDAF6", "#11111C", first);
            case "snakes":
                return new HordeFace(id, "COIL", "#17291F", "#4FA583", "#CDF0E1", "#0E1A14", first);
            case "birds":
                return new HordeFace(id, "SUN", "#16283A", "#7FC0EC", "#E1F3FF", "#0D1926", first);
            case "soldiers":
                return new HordeFace(id, "STANDARD", "#2E1D1D", "#CC8A72", "#FCE3DA", "#1D1212", first);
            case "darkelves":
                return new HordeFace(id, "MASK", "#1B1E16", "#7D9A52", "#E0ECC9", "#11130E", first);
            case "aether":
                return new HordeFace(id, "GEAR", "#122A2E", "#3FC0C8", "#C8F6F8", "#0A1B1E", first);
            case "horses":
                return new HordeFace(id, "BANNER", "#2D2114", "#CFA06A", "#FAE8D2", "#1D150C", first);
            case "frogs":
                return new HordeFace(id, "CUP", "#1B2C10", "#7CC44A", "#DFF7CC", "#101C09", first);
            case "infectious":
                return new HordeFace(id, "SEAL", "#1A2614", "#86C06A", "#DDF3D2", "#10190C", first);
            case "oozes":
                return new HordeFace(id, "URN", "#14281A", "#4FC878", "#C9F8D8", "#0C1A11", first);
            default:
                // Una horda nueva sin dibujo no puede romper nada: el sigilo generico.
                return new HordeFace(id, "SIGIL", "#212832", "#7A8798", "#D3DCE7", "#1A2028", first);
        }
    }

    /** El nombre que se pinta. */
    public String title() {
        return first ? NeoText.get("horde.card.first") : Horde.name(id);
    }

    /** La linea de tipo. */
    public String type() {
        return NeoText.get("horde.card.type");
    }

    /** Lo que hace, en corto: es lo que cabe en la carta. Entera, en el Oracle. */
    public String text() {
        return first ? NeoText.get("horde.card.first.text")
                : NeoText.get("horde.card.turn") + "\n" + NeoText.get("horde.card.creatures") + "\n"
                        + NeoText.get("horde.card.mill") + "\n" + NeoText.get("horde.card.lose");
    }
}
