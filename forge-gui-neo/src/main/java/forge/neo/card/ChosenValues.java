package forge.neo.card;

import forge.game.card.CardView;
import forge.game.player.PlayerView;
import forge.util.CardTranslation;
import forge.util.Localizer;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Lo que se ELIGIO para una carta: el tipo de criatura (Herald's Horn, Roaming
 * Throne, Cavern of Souls), el color, la carta nombrada (Pithing Needle), el
 * jugador, el numero, la direccion o par/impar.
 *
 * <p>Discord, 13-10-2026: <i>"Any way to indicate what someone chooses when
 * someone needs to choose a creature type?"</i>. El motor lo publica todo en el
 * {@code CardView}; no lo ensenyabamos en ningun sitio, asi que habia que
 * acordarse. Ahora sale en la mesa (una etiqueta en la carta) y en la carta
 * ampliada, en el escritorio y en Android.
 *
 * <p>Java puro y sin JavaFX: Android lo usa por el jar (nada de API que no
 * tenga Android 8). Los VALORES salen ya en el idioma del juego cuando el motor
 * los traduce (colores, direccion, nombre de carta); los tipos de criatura van
 * como los escribe Forge. Los ROTULOS ("Tipo de criatura") los pone cada
 * interfaz con su sistema de textos, por la {@link Entry#kind}.
 */
public final class ChosenValues {

    private ChosenValues() {
    }

    /** Que clase de eleccion: el rotulo lo pone la interfaz. */
    public enum Kind { TYPE, NOTED, COLOR, CARD, PLAYER, NUMBER, DIRECTION, PARITY }

    /** Una eleccion y su valor, ya escrito para ensenyarlo. */
    public static final class Entry {
        public final Kind kind;
        public final String value;

        Entry(final Kind kind, final String value) {
            this.kind = kind;
            this.value = value;
        }
    }

    /** Todo lo elegido para esta carta, en orden; vacio si nada. */
    public static List<Entry> of(final CardView card) {
        if (card == null) {
            return Collections.emptyList();
        }
        final List<Entry> out = new ArrayList<>();
        try {
            final List<String> noted = noted(card);
            if (!noted.contains(card.getChosenType()) && !expiredType(card, card.getChosenType())) {
                add(out, Kind.TYPE, card.getChosenType());
            }
            if (!noted.contains(card.getChosenType2()) && !expiredType(card, card.getChosenType2())) {
                add(out, Kind.TYPE, card.getChosenType2());
            }
            add(out, Kind.NOTED, String.join(", ", noted));
            final List<String> colors = card.getChosenColors();
            if (colors != null && !colors.isEmpty()) {
                final StringBuilder sb = new StringBuilder();
                for (final String c : colors) {
                    if (sb.length() > 0) {
                        sb.append(", ");
                    }
                    sb.append(colorName(c));
                }
                add(out, Kind.COLOR, sb.toString());
            }
            final List<String> named = card.getNamedCard();
            if (named != null) {
                for (final String n : named) {
                    add(out, Kind.CARD, n == null || n.isEmpty() ? null : CardTranslation.getTranslatedName(n));
                }
            }
            final PlayerView player = card.getChosenPlayer();
            if (player != null) {
                add(out, Kind.PLAYER, players(card, player));
            }
            add(out, Kind.NUMBER, card.getChosenNumber());
            if (card.getChosenDirection() != null) {
                final String d = card.getChosenDirection().toString();
                add(out, Kind.DIRECTION, "Left".equalsIgnoreCase(d) ? msg("lblLeft", d)
                        : "Right".equalsIgnoreCase(d) ? msg("lblRight", d) : d);
            }
            if (card.getChosenEvenOdd() != null) {
                add(out, Kind.PARITY, card.getChosenEvenOdd().toString());
            }
        } catch (final RuntimeException e) {
            // Un CardView a medias (un invitado en red, una carta que se va) no
            // vale una excepcion en la mesa: lo que se haya leido, se ensenya.
        }
        return out;
    }

    /**
     * La etiqueta corta para la carta en la mesa: los valores, sin rotulos
     * ("Elf", "Green", "Sol Ring"), o null si no hay nada elegido.
     */
    public static String badge(final CardView card) {
        final List<Entry> all = of(card);
        if (all.isEmpty()) {
            return null;
        }
        final StringBuilder sb = new StringBuilder();
        for (final Entry e : all) {
            if (sb.length() > 0) {
                sb.append(" · ");
            }
            sb.append(e.kind == Kind.NOTED ? shortNoted(noted(card)) : e.value);
        }
        return sb.toString();
    }

    /**
     * Los tipos APUNTADOS ("note a creature type": Banescale Serpent, Favored
     * Enemy, Volo's Journal), en orden y sin repetir. Van aparte del elegido y
     * el motor los publica en otra propiedad.
     *
     * <p>Discord, 29-12-2026: <i>"This buddy doesn't show what it got protection
     * from"</i>.
     */
    public static List<String> noted(final CardView card) {
        final List<String> all = card == null ? null : card.getNotedTypes();
        if (all == null) {
            return Collections.emptyList();
        }
        final java.util.LinkedHashSet<String> out = new java.util.LinkedHashSet<>();
        for (final String t : new ArrayList<>(all)) {
            if (t != null && !t.trim().isEmpty()) {
                out.add(t.trim());
            }
        }
        return new ArrayList<>(out);
    }

    /** En la mesa caben tres; Volo's Journal puede apuntar veinte. */
    private static String shortNoted(final List<String> noted) {
        final int max = 3;
        return noted.size() <= max ? String.join(", ", noted)
                : String.join(", ", noted.subList(0, max)) + " +" + (noted.size() - max);
    }

    /**
     * El jugador elegido y, si la carta eligio MAS de uno, los demas.
     *
     * <p>Bitter Feud elige dos (Discord, 19-10-2026: <i>"I'm not seeing a way
     * to see both players effected by Bitter Feud ... it only showed my name"</i>).
     * Su guion elige el primero y lo RECUERDA ({@code RememberChosen}), y luego
     * elige el segundo, que pisa al primero como "elegido": la vista solo
     * publica ese. Los recordados no tienen propiedad publica en el
     * {@code CardView}, pero el motor los escribe al final de su texto
     * ({@code getText}: "Remembered:" y uno por linea, un jugador por su
     * nombre). Se cogen de ahi los que son el nombre de un jugador de la
     * partida, y solo si la carta ya tiene un jugador elegido: los recordados
     * sirven para muchas otras cosas.
     */
    private static String players(final CardView card, final PlayerView chosen) {
        final java.util.LinkedHashSet<String> names = new java.util.LinkedHashSet<>();
        try {
            final java.util.Set<String> inGame = new java.util.HashSet<>();
            for (final PlayerView p : new PlayerView[] {card.getController(), card.getOwner()}) {
                if (p != null) {
                    inGame.add(p.getName());
                    if (p.getOpponents() != null) {
                        for (final PlayerView o : p.getOpponents()) {
                            inGame.add(o.getName());
                        }
                    }
                }
            }
            final String text = card.getText();
            final int at = text == null ? -1 : text.indexOf("Remembered:");
            if (at >= 0) {
                for (final String line : text.substring(at + "Remembered:".length()).split("[\r\n]+")) {
                    final String n = line.trim();
                    if (!n.isEmpty() && inGame.contains(n)) {
                        names.add(n);
                    }
                }
            }
        } catch (final RuntimeException e) {
            // Sin los recordados, al menos el elegido.
        }
        names.add(chosen.getName());
        return String.join(", ", names);
    }

    /** "...gains landwalk of the chosen type until end of turn" / "until the end of that turn". */
    private static final java.util.regex.Pattern UNTIL_EOT = java.util.regex.Pattern.compile(
            "of the chosen type until (the )?end of (that )?turn", java.util.regex.Pattern.CASE_INSENSITIVE);

    /**
     * Si el tipo elegido ya NO vale: era para un landwalk de un turno y la
     * carta ya no lo tiene.
     *
     * <p>Discord, 05-11-2026: Giant Slug seguia con la etiqueta "Swamp" turnos
     * despues de que se le acabara el swampwalk, y el jugador ataco creyendo
     * que no se le podia bloquear. El motor no borra el tipo elegido nunca
     * (sigue en el {@code CardView}); lo que caduca es la palabra clave. Asi
     * que en las cartas cuyo texto dice que el tipo se gana <i>hasta el final
     * del turno</i> (Giant Slug, Illusionary Presence, Barbarian Guides), el
     * tipo solo se ensenya mientras la carta tenga un landwalk de ese tipo. Las
     * demas (Cavern of Souls, Camato Scout, Traveler's Cloak) no cambian.
     */
    static boolean expiredType(final CardView card, final String type) {
        if (type == null || type.trim().isEmpty()) {
            return false;
        }
        try {
            final CardView.CardStateView state = card.getCurrentState();
            final String oracle = state == null ? null : state.getOracleText();
            if (oracle == null || !UNTIL_EOT.matcher(oracle).find()) {
                return false;
            }
            final String want = type.trim().toLowerCase(java.util.Locale.ROOT);
            final forge.game.keyword.KeywordCollectionView kws = state.getKeywords();
            if (kws != null) {
                for (final forge.game.keyword.KeywordView k : kws.getValues(forge.game.keyword.Keyword.LANDWALK)) {
                    final String o = k.original();
                    if (o != null && o.toLowerCase(java.util.Locale.ROOT).contains(want)) {
                        return false;
                    }
                }
            }
            return true;
        } catch (final RuntimeException e) {
            return false;
        }
    }

    private static void add(final List<Entry> out, final Kind kind, final String value) {
        if (value != null && !value.trim().isEmpty()) {
            out.add(new Entry(kind, value.trim()));
        }
    }

    /** "green" -> "Verde": la palabra del motor en el idioma del juego. */
    private static String colorName(final String c) {
        if (c == null) {
            return "";
        }
        switch (c.trim().toLowerCase(java.util.Locale.ROOT)) {
            case "white": return msg("lblWhite", "White");
            case "blue": return msg("lblBlue", "Blue");
            case "black": return msg("lblBlack", "Black");
            case "red": return msg("lblRed", "Red");
            case "green": return msg("lblGreen", "Green");
            case "colorless": return msg("lblColorless", "Colorless");
            default: return c;
        }
    }

    private static String msg(final String key, final String fallback) {
        try {
            final String s = Localizer.getInstance().getMessage(key);
            return s == null || s.isEmpty() ? fallback : s;
        } catch (final RuntimeException e) {
            return fallback;
        }
    }
}
