package forge.neo.quest;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import forge.item.PaperCard;
import forge.model.FModel;

/**
 * <b>Lo que tienes y lo que te falta</b>, para la tienda y el cuartel de la
 * Quest (Discord, 07-10-2026: <i>"could we add a New tag to singles in the
 * shop that aren't in your collection? Also, would it be hard to add the count
 * of cards your collection is missing from the current world?"</i>).
 *
 * <p>Todo <b>por nombre</b>, no por impresion: quien colecciona un mundo quiere
 * saber si tiene la <i>carta</i>, y un Shivan Dragon de 4ED cuenta igual que
 * uno de 2ED. Las basicas no cuentan (no se coleccionan: te las dan).
 *
 * <p>Pura y compartida con Android por el jar.
 */
public final class NeoQuestCollection {

    private NeoQuestCollection() {
    }

    /** Los nombres de tu coleccion (cualquier impresion). Vacio sin Quest. */
    public static Set<String> ownedNames() {
        final Set<String> out = new HashSet<>();
        try {
            for (final Map.Entry<PaperCard, Integer> e : NeoQuest.collection()) {
                if (e.getKey() != null && e.getValue() > 0) {
                    out.add(e.getKey().getName());
                }
            }
        } catch (final RuntimeException ex) {
            // sin Quest cargada: no tienes nada
        }
        return out;
    }

    /**
     * Tu coleccion en texto, para llevarla a otro programa (itch.io,
     * 21-10-2026: <i>"export our collection in quest mode to import into
     * another deck building tool? Its a handy feature we already have in
     * adventure mode"</i>).
     *
     * <p>Una linea por <b>impresion</b>: {@code 2 Sol Ring (C21) 263}, y
     * {@code *F*} detras si es foil. Es lo que leen al importar una coleccion
     * Moxfield, Archidekt o ManaBox, y con la edicion se conserva lo que has
     * abierto de verdad (el Adventure de Forge solo da el nombre). El codigo es
     * el de Scryfall, que es el que usan ellos; si no lo hay, el de Forge.
     * Ordenada por nombre y, dentro, por edicion. Vacia sin Quest.
     */
    public static String exportText() {
        final java.util.TreeMap<String, Integer> lines = new java.util.TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        try {
            for (final Map.Entry<PaperCard, Integer> e : NeoQuest.collection()) {
                final PaperCard c = e.getKey();
                if (c == null || e.getValue() <= 0) {
                    continue;
                }
                final StringBuilder line = new StringBuilder(c.getName());
                String set = c.getEdition();
                final forge.card.CardEdition ed = FModel.getMagicDb().getEditions().get(set);
                if (ed != null && ed.getScryfallCode() != null && !ed.getScryfallCode().isEmpty()) {
                    set = ed.getScryfallCode();
                }
                if (set != null && !set.isEmpty() && !"???".equals(set)) {
                    line.append(" (").append(set.toUpperCase(java.util.Locale.ROOT)).append(')');
                    final String cn = c.getCollectorNumber();
                    if (cn != null && !cn.isEmpty() && !PaperCard.NO_COLLECTOR_NUMBER.equals(cn)) {
                        line.append(' ').append(cn);
                    }
                }
                if (c.isFoil()) {
                    line.append(" *F*");
                }
                lines.merge(line.toString(), e.getValue(), Integer::sum);
            }
        } catch (final RuntimeException ex) {
            // sin Quest cargada: nada que exportar
        }
        final StringBuilder sb = new StringBuilder();
        for (final Map.Entry<String, Integer> e : lines.entrySet()) {
            sb.append(e.getValue()).append(' ').append(e.getKey()).append('\n');
        }
        return sb.toString();
    }

    /** Si esa carta es NUEVA para ti: no tienes ninguna con su nombre. */
    public static boolean isNew(final PaperCard card, final Set<String> owned) {
        return card != null && owned != null && !owned.contains(card.getName());
    }

    /** Cuanto llevas de un mundo. */
    public static final class Progress {
        /** El nombre del mundo (o de la Quest, si se limito a unas expansiones). */
        public final String world;
        /** Cartas distintas que existen en el (sin basicas). */
        public final int total;
        /** De esas, cuantas tienes. */
        public final int owned;

        Progress(final String world, final int total, final int owned) {
            this.world = world;
            this.total = total;
            this.owned = owned;
        }

        public int missing() {
            return Math.max(0, total - owned);
        }
    }

    /**
     * Las cartas de cada mundo (nombre y una impresion de sus expansiones), que
     * no cambian: recorrerlas son ~95.000 impresiones.
     */
    private static final Map<String, Map<String, PaperCard>> CARDS_BY_SETS = new HashMap<>();

    /** El nombre del mundo en que estas y sus expansiones. */
    private static final class Scope {
        final String name;
        final List<String> codes;

        Scope(final String name, final List<String> codes) {
            this.name = name;
            this.codes = codes;
        }
    }

    /**
     * Lo que llevas del mundo en que estas, o {@code null} si el mundo no tiene
     * expansiones propias (el principal juega con todas: "te faltan 33.000" no
     * le dice nada a nadie). Una Quest limitada a unas expansiones cuenta esas.
     */
    public static Progress worldProgress() {
        final Scope scope = scope();
        final Set<String> names = scope == null ? Set.of() : namesIn(scope.codes);
        if (names.isEmpty()) {
            return null;
        }
        int owned = 0;
        for (final String n : ownedNames()) {
            if (names.contains(n)) {
                owned++;
            }
        }
        return new Progress(scope.name, names.size(), owned);
    }

    /**
     * Los nombres de las cartas del mundo en que estas: con ellos se filtra la
     * coleccion («De Shandalar»; Discord, 13-12-2026: <i>"cards we have that
     * are from the pool of the current world"</i>). Por nombre, como la cuenta
     * de {@link #worldProgress}: la pantalla ensenya las mismas que dice el
     * cuartel. Vacio donde no hay cuenta.
     */
    public static Set<String> worldNames() {
        final Scope scope = scope();
        return scope == null ? Set.of() : namesIn(scope.codes);
    }

    /**
     * <b>Las que te faltan del mundo</b>, una por nombre y con una impresion de
     * sus expansiones (la misma peticion: <i>"it would be good to somehow see
     * these 385 cards"</i>). Son tantas como dice {@link Progress#missing()}.
     * No son tuyas: quien las pinte no puede dejar venderlas.
     */
    public static List<PaperCard> missingFromWorld() {
        final List<PaperCard> out = new java.util.ArrayList<>();
        final Scope scope = scope();
        if (scope == null) {
            return out;
        }
        final Set<String> owned = ownedNames();
        for (final Map.Entry<String, PaperCard> e : cardsIn(scope.codes).entrySet()) {
            if (!owned.contains(e.getKey())) {
                out.add(e.getValue());
            }
        }
        return out;
    }

    private static Scope scope() {
        if (!NeoQuest.isActive()) {
            return null;
        }
        List<String> codes = null;
        String name = null;
        try {
            final forge.gamemodes.quest.data.GameFormatQuest f = NeoQuest.engine().getWorldFormat();
            if (f != null && f.getAllowedSetCodes() != null && !f.getAllowedSetCodes().isEmpty()) {
                codes = f.getAllowedSetCodes();
                final forge.gamemodes.quest.QuestWorld w = NeoQuest.engine().getWorld();
                name = w == null ? f.getName() : w.getName();
            }
        } catch (final RuntimeException ex) {
            codes = null;
        }
        if (codes == null) {
            final Set<String> chosen = NeoQuest.chosenSets();
            if (chosen == null || chosen.isEmpty()) {
                return null;
            }
            codes = new java.util.ArrayList<>(chosen);
            name = NeoQuest.engine().getName();
        }
        return new Scope(name, codes);
    }

    /** Las cartas distintas (por nombre, sin basicas) con alguna impresion en esas expansiones. */
    static Set<String> namesIn(final List<String> codes) {
        return cardsIn(codes).keySet();
    }

    private static synchronized Map<String, PaperCard> cardsIn(final List<String> codes) {
        final List<String> key = new java.util.ArrayList<>(codes);
        java.util.Collections.sort(key);
        final String k = String.join(",", key);
        Map<String, PaperCard> cards = CARDS_BY_SETS.get(k);
        if (cards == null) {
            final Set<String> sets = new HashSet<>(codes);
            cards = new HashMap<>();
            for (final PaperCard c : FModel.getMagicDb().getCommonCards().getAllCards()) {
                if (c == null || !sets.contains(c.getEdition())) {
                    continue;
                }
                if (c.getRules() != null && c.getRules().getType().isBasicLand()) {
                    continue;
                }
                cards.putIfAbsent(c.getName(), c);
            }
            CARDS_BY_SETS.put(k, cards);
        }
        return cards;
    }
}
