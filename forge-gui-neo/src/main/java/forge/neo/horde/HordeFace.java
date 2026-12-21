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
 * ({@code assets/horde/<id>.png}, {@code --mock-relics -Dneo.horde.emblems.export}).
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
        for (final Horde h : Horde.all()) {
            out.add(make(h.getId(), false));
        }
        return Collections.unmodifiableList(out);
    }

    private static HordeFace make(final String id, final boolean first) {
        switch (id) {
            case "zombies":
                return new HordeFace(id, "SKULL", "#1B2620", "#6F9A7E", "#CFE6D5", "#121A15", first);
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
                return new HordeFace(id, "GEAR", "#1C2420", "#8FB09A", "#E2EFE4", "#111713", first);
            case "eldrazi":
                return new HordeFace(id, "KRAKEN", "#1F2233", "#8C93C8", "#DEE1FA", "#141623", first);
            default:
                // Una horda nueva sin dibujo no puede romper nada: el sigilo generico.
                return new HordeFace(id, "SIGIL", "#212832", "#7A8798", "#D3DCE7", "#1A2028", first);
        }
    }

    /** El nombre que se pinta. */
    public String title() {
        return NeoText.get(first ? "horde.card.first" : "horde.name." + id);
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
