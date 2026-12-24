package forge.deck;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import forge.StaticData;
import forge.item.PaperCard;

/**
 * <b>Las cartas personalizadas de un mazo de Archidekt.</b>
 *
 * <p>Fichero NUESTRO, en {@code forge.deck} por lo mismo que
 * {@link NeoDeckUrlLoader}: usa piezas de Forge que son de paquete, sin tocar
 * ninguna.
 *
 * <p>Discord, 24-12-2026: <i>"I have some custom artwork for real, already
 * existing cards saved in one of my Archidekt decks but they don't import
 * despite having regular card names"</i>. Archidekt las manda en una lista
 * aparte ({@code customCards}) y {@code ArchidektDeckUrlProvider} solo lee
 * {@code cards}: desaparecian del mazo sin decirlo. Aqui se leen: si el nombre
 * es el de una carta de verdad, entra esa carta; si no, se devuelve el nombre
 * para poder contarlo.
 *
 * <p>Los filtros son los MISMOS del proveedor (borradas, categorias que no van
 * en el mazo, comandante, banquillo): si no, las del "Maybeboard" entrarian en
 * el principal.
 *
 * <p>{@link #read} no toca la red: {@code netcheck} le da un mazo inventado.
 */
public final class ArchidektCustomCards {

    private ArchidektCustomCards() {
    }

    /**
     * Una carta personalizada que va en el mazo, tal como viene. Las
     * direcciones de sus dibujos pueden ser null, y NO son de fiar: ver
     * {@link forge.neo.deck.LinkedArt#isTrusted}.
     */
    public record Entry(String name, int quantity, DeckSection section, String front, String back) {
    }

    /** Las que van en el mazo, en su orden. Lo que no se entienda se salta. */
    public static List<Entry> read(final Map<?, ?> root) {
        final List<Entry> out = new ArrayList<>();
        if (root == null || !(root.get("customCards") instanceof List<?> cards)) {
            return out;
        }
        final Set<String> excluded = excludedCategories(root);
        for (final Object value : cards) {
            if (!(value instanceof Map<?, ?> entry) || entry.get("deletedAt") != null) {
                continue;
            }
            final int quantity = DeckUrlLoader.getInt(entry.get("quantity"), 1);
            final String name = DeckUrlLoader.getNestedString(entry, "card", "frontName");
            final List<String> categories = categoriesOf(entry);
            if (quantity <= 0 || name == null || categories.stream().anyMatch(excluded::contains)) {
                continue;
            }
            out.add(new Entry(name.trim(), quantity, section(entry, categories),
                    DeckUrlLoader.getNestedString(entry, "card", "frontImageUrl"),
                    DeckUrlLoader.getNestedString(entry, "card", "backImageUrl")));
        }
        return out;
    }

    private static Set<String> excludedCategories(final Map<?, ?> root) {
        final Set<String> out = new HashSet<>();
        if (root.get("categories") instanceof List<?> categories) {
            for (final Object value : categories) {
                if (value instanceof Map<?, ?> category && Boolean.FALSE.equals(category.get("includedInDeck"))) {
                    final String name = DeckUrlLoader.getString(category.get("name"), null);
                    if (name != null && !"Sideboard".equalsIgnoreCase(name)) {
                        out.add(name);
                    }
                }
            }
        }
        return out;
    }

    private static List<String> categoriesOf(final Map<?, ?> entry) {
        final List<String> out = new ArrayList<>();
        if (entry.get("categories") instanceof List<?> categories) {
            for (final Object value : categories) {
                if (value instanceof String s) {
                    out.add(s);
                }
            }
        }
        return out;
    }

    private static DeckSection section(final Map<?, ?> entry, final List<String> categories) {
        if (Boolean.TRUE.equals(entry.get("companion"))) {
            return DeckSection.Sideboard;
        }
        for (final String category : categories) {
            if ("Commander".equalsIgnoreCase(category)) {
                return DeckSection.Commander;
            }
            if ("Sideboard".equalsIgnoreCase(category)) {
                return DeckSection.Sideboard;
            }
        }
        return DeckSection.Main;
    }

    /**
     * La carta de verdad que se llama asi, o {@code null}. Mucha gente escribe
     * el nombre de su version y el de verdad entre parentesis, en un orden o en
     * el otro ("Basilisk Gate (Serpentguard Gate)"): se prueba el nombre
     * entero, lo de delante y lo de dentro, por ese orden.
     */
    public static PaperCard realCard(final String rawName) {
        if (rawName == null) {
            return null;
        }
        final String name = clean(rawName);
        PaperCard found = lookup(name);
        final int open = name.lastIndexOf('(');
        if (found == null && open > 0 && name.endsWith(")")) {
            found = lookup(name.substring(0, open).trim());
            if (found == null) {
                found = lookup(name.substring(open + 1, name.length() - 1).trim());
            }
        }
        return found;
    }

    private static String clean(final String name) {
        return name.replace('\u2019', '\'').replace('\u2018', '\'').replace('\u00A0', ' ')
                .replaceAll("\\s+", " ").trim();
    }

    private static PaperCard lookup(final String name) {
        // "Nombre|SET" es la forma de Forge de pedir una impresion: aqui no.
        if (name.isEmpty() || name.indexOf('|') >= 0) {
            return null;
        }
        final StaticData data = StaticData.instance();
        PaperCard card = data.getCommonCards().getCard(name);
        if (card == null) {
            card = data.getVariantCards().getCard(name);
        }
        return card;
    }
}
