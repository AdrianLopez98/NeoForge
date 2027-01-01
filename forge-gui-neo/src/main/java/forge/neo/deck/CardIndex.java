package forge.neo.deck;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import forge.item.PaperCard;
import forge.model.FModel;
import forge.neo.ascent.AscentRelics;

/**
 * El catalogo de cartas preparado para buscar deprisa.
 *
 * <p>Buscar sobre las cartas tal cual obliga a construir, <b>por cada tecla que
 * se pulsa</b>, el nombre en minusculas y el texto de tipos de 33.000 cartas.
 * Son decenas de miles de cadenas nuevas que se tiran acto seguido, y es lo que
 * hace que un buscador de cartas se sienta pastoso.
 *
 * <p>Aqui eso se hace <b>una sola vez</b>: dos arrays paralelos con el nombre y
 * el tipo ya en minusculas. A partir de ahi cada busqueda es recorrer arrays y
 * hacer {@code contains}, sin reservar memoria.
 *
 * <p>Se trabaja sobre {@code getUniqueCards()} — una impresion por carta — y no
 * sobre las 95.218 impresiones. Para montar un mazo da igual de que edicion sale
 * el Sol Ring; cuando importa de verdad (cambiar el arte de una carta que ya
 * llevas) se piden las impresiones de <i>esa</i> carta y solo de esa, que es
 * instantaneo.
 */
final class CardIndex {

    private static CardIndex instance;

    private final PaperCard[] cards;
    private final String[] names;
    private final String[] types;

    /**
     * El nombre y el tipo TRADUCIDOS, o null si se juega en ingles.
     *
     * <p>Sin esto, jugando en castellano se busca "Anillo solar" y no sale
     * nada: el indice solo tenia el nombre ingles, que es justamente el que ya
     * no se ve en pantalla. Se construye solo cuando hay traduccion cargada, o
     * sea que en ingles no cuesta ni memoria ni tiempo.
     */
    private final String[] translated;

    /**
     * La linea de tipo en ingles y traducida (null en ingles): lo unico que
     * mira {@code t:} (SearchTerms). Hecho aqui para no reservar en cada tecla.
     */
    private final String[][] typeLines;

    private CardIndex(final Collection<PaperCard> source) {
        cards = withoutOurCustomCards(source);
        names = new String[cards.length];
        types = new String[cards.length];
        final boolean localized =
                !forge.neo.NeoLanguage.DEFAULT.equals(forge.neo.NeoLanguage.current());
        translated = localized ? new String[cards.length] : null;
        typeLines = new String[cards.length][];
        for (int i = 0; i < cards.length; i++) {
            names[i] = cards[i].getName().toLowerCase(Locale.ROOT);
            types[i] = cards[i].getRules().getType().toString().toLowerCase(Locale.ROOT);
            String typeShown = null;
            if (localized) {
                typeShown = forge.neo.card.CardText.typeOf(cards[i]).toLowerCase(Locale.ROOT);
                translated[i] = forge.neo.card.CardText.nameOf(cards[i]).toLowerCase(Locale.ROOT)
                        + " " + typeShown;
            }
            typeLines[i] = new String[] {types[i], typeShown};
        }
    }

    /**
     * Las cartas de {@code getUniqueCards()} sin las nuestras: las reliquias
     * de Ascenso y el segundo aliento del jefe.
     *
     * <p><b>Hace falta de verdad, no es paranoia.</b> {@code AscentRelics}
     * las registra con {@code AI:RemoveDeck:All}, que solo evita que un mazo
     * ALEATORIO las incluya — no las saca de {@code getUniqueCards()}, que es
     * de donde tira este catalogo. Nada mas registrarlas no aparecen, pero
     * <b>si</b> en cuanto el motor reindexa la base entera: hasta Forge #11763
     * pasaba en la primera partida, y hoy NeoForge no lo dispara, pero el
     * proximo rebase puede (ver {@code AscentRelics.exposeInUniqueCardsForTest}).
     * Sin este filtro, quien abriera el deck builder despues podria buscar
     * "Crown of the Eternal" y metersela en un mazo de Commander de verdad.
     */
    private static PaperCard[] withoutOurCustomCards(final Collection<PaperCard> source) {
        final Set<String> ours = AscentRelics.allCardNames();
        if (ours.isEmpty()) {
            return source.toArray(new PaperCard[0]);
        }
        final List<PaperCard> out = new ArrayList<>(source.size());
        for (final PaperCard c : source) {
            if (!ours.contains(c.getName())) {
                out.add(c);
            }
        }
        return out.toArray(new PaperCard[0]);
    }

    /**
     * El indice, construido la primera vez que se pide.
     *
     * <p>Se construye tarde a proposito: arrancar una partida no tiene por que
     * pagar el coste de preparar el deck builder.
     */
    /** Se tira: la impresion por defecto de las cartas ha cambiado (ver CardLibrary.invalidate). */
    static synchronized void invalidate() {
        instance = null;
    }

    static synchronized CardIndex get() {
        if (instance == null) {
            // Y las Atracciones y Contraptions, que el motor guarda con las
            // cartas "variantes" (planos, esquemas...) y no en la base comun:
            // sin ellas no se podia montar su mazo aparte (Discord, 07-11-2026,
            // Myra the Magnificent). Y desde el 03-12-2026 tambien los esquemas
            // y los planos, para montar el mazo de Archenemy o de Planechase
            // (DeckEditor.isVariantSide).
            final List<PaperCard> all = new ArrayList<>(FModel.getMagicDb().getCommonCards().getUniqueCards());
            for (final PaperCard c : FModel.getMagicDb().getVariantCards().getUniqueCards()) {
                if (DeckEditor.extraSectionOf(c) != null) {
                    all.add(c);
                }
            }
            // Y las que ha creado el jugador, que estan con esas (CustomCards).
            all.addAll(forge.neo.custom.CustomCards.cards());
            instance = new CardIndex(all);
        }
        return instance;
    }

    /**
     * Un indice sobre un pool concreto: tu coleccion de la aventura.
     *
     * <p>No se cachea, y no hace falta: son unos cientos de cartas y el indice
     * se construye en microsegundos. Ademas la coleccion CRECE — cada sobre que
     * abres — asi que un indice cacheado se quedaria viejo justo despues del
     * momento en el que mas ganas tienes de mirarla.
     */
    static CardIndex of(final Collection<PaperCard> cards) {
        return new CardIndex(cards);
    }

    int size() {
        return cards.length;
    }

    PaperCard cardAt(final int i) {
        return cards[i];
    }

    /**
     * Si la carta numero {@code i} encaja con lo buscado.
     *
     * <p>Se mira el nombre y tambien el tipo, que es como se busca cuando no
     * recuerdas el nombre exacto: "elfo", "instant", "equipment".
     */
    boolean matches(final int i, final String lowerQuery) {
        // Cada palabra, en cualquier orden y en cualquiera de los campos
        // (SearchTerms): "elf warrior" encuentra el tipo entero.
        return lowerQuery.isEmpty() || SearchTerms.matchesButArtists(lowerQuery, typeLines[i],
                names[i], types[i], translated == null ? null : translated[i]);
    }

    /**
     * Lo que falta por mirar despues de {@link #matches}: los {@code a:} de
     * la consulta. Devuelve la carta que hay que ENSENYAR, o null si no encaja.
     *
     * <p>El catalogo lleva una impresion por carta y el ilustrador es de cada
     * impresion: mirando solo esa, "a:guay" encontraria las pocas cartas cuya
     * impresion de fabrica es suya. Asi que se miran todas y se ensenya la SUYA,
     * que es a lo que se viene.
     *
     * @param anyPrinting si se puede ensenyar otra impresion. Con {@code false}
     *        solo cuenta la que hay: en una coleccion (Quest, draft) otro arte
     *        es una carta que no tienes
     * @param setCode solo las de esta expansion, o null
     */
    PaperCard forArtists(final PaperCard card, final String[] wanted, final boolean anyPrinting,
            final String setCode) {
        return wanted.length == 0 ? card : forArtists(card, p -> by(p, wanted), anyPrinting, setCode);
    }

    /** Lo mismo, con la pregunta ya hecha: el filtro de artista de la enciclopedia es por nombre entero. */
    PaperCard forArtists(final PaperCard card, final java.util.function.Predicate<PaperCard> his,
            final boolean anyPrinting, final String setCode) {
        if ((setCode == null || setCode.equals(card.getEdition())) && his.test(card)) {
            return card;
        }
        if (!anyPrinting) {
            return null;
        }
        PaperCard best = null;
        java.util.Date when = null;
        for (final PaperCard p : FModel.getMagicDb().getCommonCards().getAllCards(card.getRules())) {
            if ((setCode != null && !setCode.equals(p.getEdition())) || !his.test(p)) {
                continue;
            }
            final forge.card.CardEdition ed = FModel.getMagicDb().getEditions().get(p.getEdition());
            final java.util.Date date = ed == null || ed.getDate() == null ? new java.util.Date(0) : ed.getDate();
            // La mas nueva: la que mas facil es que tenga foto buena.
            if (best == null || date.after(when)) {
                best = p;
                when = date;
            }
        }
        return best;
    }

    static boolean by(final PaperCard card, final String[] wanted) {
        final String artist = ARTISTS.computeIfAbsent(card.getArtist(), CardIndex::plain);
        for (final String w : wanted) {
            if (!artist.contains(w)) {
                return false;
            }
        }
        return true;
    }

    /** Los ilustradores buscados, sin acentos: "loic" encuentra a Loïc Canavaggia. */
    static String[] artistsIn(final String lowerQuery) {
        final String[] wanted = SearchTerms.artists(lowerQuery);
        for (int i = 0; i < wanted.length; i++) {
            wanted[i] = plain(wanted[i]);
        }
        return wanted;
    }

    static String plain(final String s) {
        return org.apache.commons.lang3.StringUtils.stripAccents(s).toLowerCase(Locale.ROOT);
    }

    /** Unos pocos miles de nombres para cien mil impresiones. */
    private static final java.util.Map<String, String> ARTISTS = new java.util.concurrent.ConcurrentHashMap<>();

    /** Si el nombre EMPIEZA por lo buscado, para poner esas primero. */
    boolean startsWith(final int i, final String lowerQuery) {
        return names[i].startsWith(lowerQuery)
                || (translated != null && translated[i].startsWith(lowerQuery));
    }

    /**
     * Igual que {@link #matches} pero mirando tambien el TEXTO DE REGLAS.
     *
     * <p>Es como se busca cuando no sabes el nombre de nada: "sacrifice",
     * "flying", "draw a card". Buscar asi encuentra las cartas que HACEN algo,
     * que es lo que se pregunta al montar un mazo.
     */
    boolean matchesText(final int i, final String lowerQuery) {
        if (lowerQuery.isEmpty()) {
            return true;
        }
        // "flying, vigilance" encuentra lo que tenga las dos, en el orden que
        // sea y aunque haya mas cosas en medio (SearchTerms, 16-10-2026).
        return SearchTerms.matchesButArtists(lowerQuery, typeLines[i], names[i], types[i],
                translated == null ? null : translated[i], rulesText()[i]);
    }

    /**
     * El texto de reglas de todas las cartas, en minusculas.
     *
     * <p>Se construye la PRIMERA VEZ que alguien busca por texto y no antes:
     * son 33.000 cadenas largas, bastante mas caras que los nombres, y la
     * mayoria de las busquedas no lo necesitan. Quien no encienda el filtro no
     * paga nada.
     */
    private synchronized String[] rulesText() {
        if (texts == null) {
            final String[] built = new String[cards.length];
            for (int i = 0; i < cards.length; i++) {
                final String oracle = cards[i].getRules() == null ? ""
                        : cards[i].getRules().getOracleText();
                built[i] = oracle == null ? "" : oracle.toLowerCase(Locale.ROOT);
            }
            texts = built;
        }
        return texts;
    }

    private String[] texts;
}
