package forge.neo.deck;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Predicate;

import forge.card.CardRules;
import forge.card.ColorSet;
import forge.deck.CardPool;
import forge.deck.Deck;
import forge.deck.DeckFormat;
import forge.deck.DeckSection;
import forge.game.GameFormat;
import forge.item.PaperCard;
import forge.model.FModel;

/**
 * El mazo que se esta editando, y todo lo que se puede preguntar sobre el.
 *
 * <p><b>Aqui no hay ni una regla de construccion escrita por nosotros.</b> Si
 * un mazo es legal lo dice {@link DeckFormat#getDeckConformanceProblem}; si una
 * carta puede ser comandante lo dice {@code isLegalCommander}; y que cartas
 * caben con un comandante dado — la identidad de color, que es donde todo el
 * mundo se equivoca — lo dice
 * {@code DeckFormat.isLegalCardForCommanderPredicate}. Nosotros preguntamos y
 * presentamos la respuesta.
 *
 * <p>Sin JavaFX a proposito: la pantalla es reemplazable, esto no. Ademas asi
 * se puede probar desde una linea de comandos.
 */
public final class DeckEditor {

    /** Cuantas casillas tiene la curva de mana: 0,1,2,...,6 y "7 o mas". */
    public static final int CURVE_SLOTS = 8;

    private final DeckContext format;
    private final Deck deck;
    private boolean dirty;

    /**
     * El indice del catalogo.
     *
     * <p>Con catalogo limitado (la aventura) es un indice sobre TU coleccion,
     * construido al abrir el editor. Con catalogo completo es el global, que se
     * comparte y se construye una sola vez.
     */
    private CardIndex index;

    /**
     * Con que nombre esta guardado este mazo AHORA MISMO, o {@code null} si
     * todavia no lo esta.
     *
     * <p>Existe por el renombrado, que sin esto no renombraba nada: guardar es
     * {@code storage().add(deck)}, o sea que con el nombre nuevo se escribia un
     * fichero nuevo y <b>el viejo se quedaba donde estaba</b>. Reportado tal
     * cual: <i>"lo renombro y se crea una copia"</i>.
     *
     * <p>No vale mirar el nombre de ahora ni el de partida: hay que llevar la
     * cuenta de con cual esta el {@code .dck} en el disco, que cambia con cada
     * guardado.
     */
    private String savedAs;

    public DeckEditor(final DeckContext format, final Deck deck) {
        this.format = format;
        this.deck = deck;
        this.index = buildIndex(format);
        // Si el mazo ya existe con este nombre, es el que hay que sustituir al
        // renombrar. Y si no — un preconstruido de Forge, uno de internet, uno
        // nuevo — no hay nada que borrar nunca: se guarda y punto.
        if (deck != null && deck.getName() != null && format.storage().contains(deck.getName())) {
            this.savedAs = deck.getName();
        }
    }

    private static CardIndex buildIndex(final DeckContext format) {
        return format.isLimited() ? CardIndex.of(format.pool())
                : format.poolFormat() != null ? CardIndex.of(poolCards(format.poolFormat()))
                : CardIndex.get();
    }

    /**
     * El interruptor "Todas las cartas / Mis cartas" del catalogo (la Quest).
     * Rehace el indice sin tocar el mazo: lo que se lleva puesto, guardado o
     * no, se queda tal cual. Ver {@link DeckContext#canShowAllCards()}.
     */
    public void setShowAllCards(final boolean on) {
        if (!format.canShowAllCards() || on == format.showsAllCards()) {
            return;
        }
        // Los dos indices se guardan: el de todas son ~33.000 cartas (y fuera
        // del ingles, con nombre y tipo traducidos), y rehacerlo en cada ida y
        // vuelta del interruptor congelaba el catalogo cada vez.
        if (on) {
            ownIndex = index;
            format.setShowAllCards(true);
            if (allIndex == null) {
                allIndex = buildIndex(format);
            }
            index = allIndex;
        } else {
            format.setShowAllCards(false);
            index = ownIndex != null ? ownIndex : buildIndex(format);
        }
    }

    /** Los dos catalogos del interruptor, para no rehacerlos (ver setShowAllCards). */
    private CardIndex ownIndex;
    private CardIndex allIndex;

    /**
     * Si buscando por ilustrador (a:) se puede ensenyar otra impresion de la
     * carta. Donde las cartas se consiguen, no: seria un arte que no tienes.
     */
    private boolean anyPrinting() {
        return !format.isLimited() && !format.canShowAllCards();
    }

    /** Si el catalogo ensenya ahora todas las cartas. */
    public boolean showsAllCards() {
        return format.showsAllCards();
    }

    /** Si aqui existe ese interruptor. */
    public boolean canShowAllCards() {
        return format.canShowAllCards();
    }

    /**
     * El techo de lo que TIENES al anyadir: con "Todas las cartas" no hay
     * (se monta la lista de deseos), y si no, lo que tienes.
     */
    private int ownedCap(final PaperCard card) {
        return format.showsAllCards() ? Integer.MAX_VALUE : format.owned(card);
    }

    /**
     * Cuantas copias de esa carta lleva el mazo que NO tienes (por nombre, en
     * el principal, la zona de mando y el BANQUILLO: el motor carga el
     * banquillo, y de ahi salen el companero y lo que busca un Wish). Cero
     * fuera de la Quest, y cero para las basicas normales, que el motor da por
     * gratis (no las quita de un mazo al venderlas: {@code QuestUtilCards.removeCard}).
     */
    public int missingOf(final PaperCard card) {
        if (card == null || !format.allowsMissing() || (card.isVeryBasicLand() && !card.isFoil())) {
            return 0;
        }
        final int have = format.owned(card);
        if (have == Integer.MAX_VALUE) {
            return 0;
        }
        // Las de arte deseado necesitan su impresion; las demas, la carta con
        // cualquier arte (ArtWishes).
        final int[] miss = ArtWishes.missing(deck, card.getName(), have, format::ownedExact);
        return miss[0] + miss[1];
    }

    /**
     * Si tienes ESA impresion (o no hace falta: fuera de la Quest, o una basica
     * normal). Lo que no, sale en gris en "Todos los artes" y, si se elige, es
     * un arte deseado ({@link ArtWishes}).
     */
    public boolean ownsPrinting(final PaperCard p) {
        if (p == null || !format.allowsMissing() || (p.isVeryBasicLand() && !p.isFoil())) {
            return true;
        }
        return format.ownedExact(p) > 0;
    }

    /** Si este editor deja elegir artes que no tienes (la Quest: "Mis artes / Todos"). */
    public boolean allowsArtWishes() {
        return format.allowsMissing();
    }

    /**
     * TODAS las impresiones de la carta, con la actual la primera: lo que sale
     * con "Todos" en el selector de arte de la Quest (Ana, 16-10-2026: "que te
     * deje cambiar arte siempre aunque no tengas el arte pero ... que no te
     * deje jugar"). Fuera de la Quest es {@link #printingsOf}.
     */
    public List<PaperCard> allPrintingsOf(final PaperCard card) {
        if (card == null || !format.allowsMissing()) {
            return printingsOf(card);
        }
        final List<PaperCard> all =
                new ArrayList<>(FModel.getMagicDb().getCommonCards().getAllCards(card.getName()));
        all.sort(Comparator.comparing(PaperCard::getEdition)
                .thenComparing(PaperCard::getCollectorNumber));
        if (all.remove(card)) {
            all.add(0, card);
        }
        return all;
    }

    /** Tras cambiar de arte: si el nuevo no es tuyo es un deseo; y fuera las marcas viejas. */
    private void noteArtWish(final PaperCard to) {
        if (!format.allowsMissing()) {
            return;
        }
        ArtWishes.setWished(deck, to, !ownsPrinting(to));
        ArtWishes.prune(deck);
    }

    /**
     * Cuantas copias del mazo entero (principal, zona de mando y banquillo) NO
     * tienes: la suma de {@link #missingOf} por carta, contada una vez por nombre.
     */
    public int missingTotal() {
        if (!format.allowsMissing()) {
            return 0;
        }
        final java.util.Set<String> seen = new java.util.HashSet<>();
        int total = 0;
        for (final DeckSection section : new DeckSection[] {
                DeckSection.Commander, DeckSection.Main, DeckSection.Sideboard}) {
            final CardPool pool = deck.get(section);
            if (pool == null) {
                continue;
            }
            for (final Map.Entry<PaperCard, Integer> e : pool) {
                if (seen.add(normalized(e.getKey().getName()))) {
                    total += missingOf(e.getKey());
                }
            }
        }
        return total;
    }

    /**
     * Cuantas copias mas de esa carta caben con lo que TIENES (por nombre,
     * contando todo el mazo). Sin limite si no se cuenta (todo Magic, o una
     * basica de las que salen gratis).
     */
    private int ownedRoom(final PaperCard card) {
        if (card.isVeryBasicLand() && !card.isFoil()) {
            return Integer.MAX_VALUE;
        }
        final int have = format.owned(card);
        if (have == Integer.MAX_VALUE) {
            return Integer.MAX_VALUE;
        }
        final String key = normalized(card.getName());
        int placed = 0;
        for (final DeckSection section : new DeckSection[] {
                DeckSection.Commander, DeckSection.Main, DeckSection.Sideboard}) {
            final CardPool pool = deck.get(section);
            if (pool == null) {
                continue;
            }
            for (final Map.Entry<PaperCard, Integer> e : pool) {
                if (normalized(e.getKey().getName()).equals(key)) {
                    placed += e.getValue();
                }
            }
        }
        return Math.max(0, have - placed);
    }

    /**
     * Las cartas del mazo que NO tienes, una por nombre y con cuantas copias
     * faltan, en el orden del mazo (mando, principal, banquillo). Para
     * preguntar antes de {@link #removeMissing()}.
     */
    public java.util.LinkedHashMap<PaperCard, Integer> missingCards() {
        final java.util.LinkedHashMap<PaperCard, Integer> out = new java.util.LinkedHashMap<>();
        if (!format.allowsMissing()) {
            return out;
        }
        final java.util.Set<String> seen = new java.util.HashSet<>();
        for (final DeckSection section : new DeckSection[] {
                DeckSection.Commander, DeckSection.Main, DeckSection.Sideboard}) {
            final CardPool pool = deck.get(section);
            if (pool == null) {
                continue;
            }
            for (final Map.Entry<PaperCard, Integer> e : pool) {
                if (seen.add(normalized(e.getKey().getName()))) {
                    final int n = missingOf(e.getKey());
                    if (n > 0) {
                        out.put(e.getKey(), n);
                    }
                }
            }
        }
        return out;
    }

    /**
     * Las cartas del mazo que NO tienes, como lista para copiar ("2 Sol
     * Ring"), una linea por nombre con las copias que faltan. Discord,
     * 18-10-2026: <i>"export a list of just the cards we are missing from a
     * deck in quest mode"</i>. Vacio fuera de la Quest o si no falta nada.
     */
    public String missingText() {
        final StringBuilder sb = new StringBuilder();
        for (final Map.Entry<PaperCard, Integer> e : missingCards().entrySet()) {
            sb.append(e.getValue()).append(' ').append(e.getKey().getName()).append('\n');
        }
        return sb.toString();
    }

    /**
     * "Quitar las que no tengo": deja el mazo con lo que TIENES. Es lo que
     * hacia "Limpiar" antes de la lista de deseos, cuando lo que no tenias era
     * ilegal: quien importa una lista y quiere quedarse con lo suyo no tiene
     * que quitarlas una a una. Se quita primero del banquillo, luego del
     * principal y por ultimo de la zona de mando (un comandante que no tienes).
     *
     * @return cuantas copias se han quitado
     */
    public int removeMissing() {
        int removed = 0;
        for (final Map.Entry<PaperCard, Integer> e : missingCards().entrySet()) {
            removed += drop(e.getKey(), e.getValue(),
                    new DeckSection[] {DeckSection.Sideboard, DeckSection.Main, DeckSection.Commander});
        }
        return removed;
    }

    /**
     * El catalogo recortado a lo que vale en este {@link GameFormat} (Modern,
     * Pioneer, Pauper...).
     *
     * <p>Se mira {@code getFilterRules()}, no {@code getFilterPrinted()}: la
     * pregunta es "esta CARTA vale aqui" (¿se imprimio alguna vez en un set
     * legal, a una rareza legal?), no "esta IMPRESION concreta vale". Es lo que
     * hace que Pauper — el caso mas estricto — no se fije en de que edicion sale
     * la impresion unica de {@code getUniqueCards()}: si el Rayo se imprimio
     * alguna vez como comun, cuenta, aunque {@code CardIndex} este enseñando la
     * portada de una reimpresion rara.
     */
    private static List<PaperCard> poolCards(final GameFormat pool) {
        final List<PaperCard> out = new ArrayList<>();
        for (final PaperCard card : FModel.getMagicDb().getCommonCards().getUniqueCards()) {
            if (pool.getFilterRules().test(card)) {
                out.add(card);
            }
        }
        // Y los esquemas y los planos, que no son de ningun formato: valen en
        // cualquier mazo (ver isVariantSide).
        for (final PaperCard card : FModel.getMagicDb().getVariantCards().getUniqueCards()) {
            if (isVariantSide(card)) {
                out.add(card);
            }
        }
        // Y las creadas por el jugador: valen en todos SUS mazos (CustomCards).
        out.addAll(forge.neo.custom.CustomCards.cards());
        return out;
    }

    /** Un mazo vacio con nombre. */
    public static DeckEditor createNew(final DeckContext format, final String name) {
        final DeckEditor editor = new DeckEditor(format, new Deck(name));
        editor.dirty = true;
        // Un mazo nuevo NO esta guardado, aunque por casualidad se llame igual
        // que uno que si lo esta. Sin esto, renombrarlo borraria el de aquel
        // nombre — un mazo que el jugador no ha abierto siquiera.
        editor.savedAs = null;
        return editor;
    }

    /**
     * Una copia editable de un mazo existente.
     *
     * <p>Se copia en vez de editar el original porque los mazos preconstruidos
     * que trae Forge no son nuestros para modificarlos, y porque asi "descartar
     * los cambios" es simplemente no guardar.
     */
    public static DeckEditor copyOf(final DeckContext format, final Deck source) {
        return new DeckEditor(format, new Deck(source, source.getName()));
    }

    // ---------------------------------------------------------------
    // Consulta

    public Deck getDeck() {
        return deck;
    }

    /**
     * Las notas del mazo ({@link DeckNotes}). Se ponen en el mazo que se esta
     * editando y se escriben con el resto al guardar, como el nombre (Discord,
     * 23-11-2026: <i>"add the note button also to the deck build view"</i>).
     */
    public String getNotes() {
        return DeckNotes.of(deck);
    }

    public void setNotes(final String notes) {
        final String clean = notes == null ? "" : notes.strip();
        if (clean.equals(getNotes().strip())) {
            return;
        }
        DeckNotes.set(deck, clean);
        dirty = true;
    }

    /** Si esta carta es la portada elegida del mazo. Ver {@link DeckCover}. */
    public boolean isCover(final PaperCard card) {
        return DeckCover.isCover(deck, card);
    }

    /** La pone de portada, o la quita si ya lo era. Solo sin comandante. */
    public void toggleCover(final PaperCard card) {
        if (isCover(card)) {
            DeckCover.clear(deck, card);
        } else {
            DeckCover.set(deck, card);
        }
        dirty = true;
    }

    public DeckContext getFormat() {
        return format;
    }

    /** Si el catalogo es un pool cerrado (tu coleccion) en vez de todo Magic. */
    public boolean isLimited() {
        return format.isLimited();
    }

    /**
     * Lo que suma una carta en la cabecera de su grupo del catalogo
     * («Criaturas (130)»): en una coleccion o un pool, las COPIAS que tienes;
     * en todo Magic (o con «Todas las cartas»), una. Discord, 15-10-2026:
     * <i>"these summary lines should show the total number of cards that you
     * hold, duplicate or not"</i> — como ya hacen las del mazo.
     */
    public int catalogueCopies(final PaperCard card) {
        if (!format.isLimited() || format.showsAllCards()) {
            return 1;
        }
        final int n = format.owned(card);
        // Las basicas que se dan gratis (la Aventura) no se cuentan: una.
        return n == Integer.MAX_VALUE ? 1 : Math.max(0, n);
    }

    /** Cuantas copias de esta carta TIENES. Sin limite fuera de la aventura. */
    public int owned(final PaperCard card) {
        return format.owned(card);
    }

    public String getName() {
        return deck.getName();
    }

    public void setName(final String name) {
        if (name != null && !name.isBlank() && !name.equals(deck.getName())) {
            deck.setName(name.trim());
            dirty = true;
        }
    }

    public boolean isDirty() {
        return dirty;
    }

    /** Con que nombre se guardo por ultima vez, o null si no se ha guardado. */
    public String getSavedName() {
        return savedAs;
    }

    // ---------------------------------------------------------------
    // La funda del mazo

    /**
     * La funda de este mazo (el identificador de un {@code LookItem}), o null
     * si no lleva ninguna y hay que usar la de Personalizar.
     *
     * <p>Vive en las <b>etiquetas</b> del mazo, que el motor ya guarda y relee
     * del {@code .dck}: asi la funda viaja con el mazo. Ver
     * {@code NeoLook.setDeckSleeve}.
     */
    public String getSleeve() {
        return forge.neo.look.NeoLook.deckSleeveId(deck);
    }

    /** Le pone funda al mazo, o se la quita con {@code null}. */
    public void setSleeve(final String id) {
        if (java.util.Objects.equals(id, getSleeve())) {
            return;
        }
        forge.neo.look.NeoLook.setDeckSleeve(deck, id);
        dirty = true;
    }

    /** El arte elegido para esa ficha en este mazo, o null si va en automatico. Ver {@code TokenArt}. */
    public forge.neo.card.TokenArt.Printing getTokenArt(final String script) {
        return forge.neo.card.TokenArt.chosen(deck, script);
    }

    /** Elige el arte de una ficha para este mazo, o vuelve al automatico con {@code null}. */
    public void setTokenArt(final String script, final forge.neo.card.TokenArt.Printing printing) {
        forge.neo.card.TokenArt.choose(deck, script, printing);
        dirty = true;
    }

    /** Cartas del mazo principal, sin contar el comandante. */
    public int mainCount() {
        return deck.getMain().countAll();
    }

    /**
     * Cuantas copias de esta carta hay en el mazo, <b>contando como cuenta el
     * motor</b>: por NOMBRE y en TODAS las zonas.
     *
     * <p>Las dos mitades de esa frase salieron del mismo fallo, y ninguna es un
     * detalle. {@code DeckFormat.getDeckConformanceProblem} agrupa
     * {@code getAllCardsInASinglePool()} — principal <b>mas banquillo</b> mas
     * zona de mando — por {@code getNormalizedName}. Esto contaba solo el
     * principal y ademas por <b>impresion</b>, asi que decia 0 en los dos casos
     * en que el motor dice 4:
     *
     * <ul>
     *   <li>Un preconstruido de la aventura llega con banquillo (el de
     *       <i>Cavalcade Charge</i> trae 3 Experimental Frenzy ahi). El editor
     *       no lo veia, dejaba meter 3 mas en el principal, y el mazo se
     *       quedaba con 6 y <b>sin poder jugarse</b> — reportado tal cual.</li>
     *   <li>El catalogo ensenya UNA impresion por carta, que no tiene por que
     *       ser la que ya esta en el mazo. Contando por impresion, cuatro
     *       Montanyas de M20 y veinte de ECL eran cero copias cada vez.</li>
     * </ul>
     *
     * <p>Y por lo mismo tapaba el otro techo, el de la coleccion: se podian
     * meter mas copias de las que tienes con solo cambiar de arte.
     */
    public int countOf(final PaperCard card) {
        return card == null ? 0 : countByName(card.getName());
    }

    /** Si "Solo lo que cabe" sale encendido al abrir (ver DeckContext). */
    public boolean onlyFitsByDefault() {
        return format.onlyFitsByDefault();
    }

    /** Si se puede ordenar el catalogo por lo ultimo conseguido (ver DeckContext). */
    public boolean tracksAcquisition() {
        return format.tracksAcquisition();
    }

    /**
     * El catalogo, de lo ultimo conseguido a lo primero.
     *
     * <p>Se ordena AQUI, dentro de {@link #find}, y no en la pantalla: la
     * busqueda se corta en las mil primeras, y con una coleccion mas grande
     * ordenar despues del corte dejaria fuera justo lo que acaba de entrar.
     */
    public void setNewestFirst(final boolean on) {
        sort = on ? Sort.NEWEST : Sort.NAME;
    }

    /**
     * Como se ordena el catalogo. Los mismos criterios que las columnas del
     * editor de Forge ({@code SColumnUtil}: coste, color, tipo, rareza,
     * edicion, fuerza, resistencia...), pedidos en itch.io el 29-09-2026 para
     * la Aventura: <i>"a lot fewer sorting and filtering options ... than in
     * standard forge adventure"</i>. {@link Sort#NEWEST} solo tiene sentido
     * donde se lleva la cuenta ({@link #tracksAcquisition}).
     *
     * <p>{@link Sort#COUNT} (cuantas TIENES, de mas a menos) vino de Discord el
     * 03-10-2026 (<i>"by quantities, mana cost, cardprice, alphabetical, or by
     * the time it's collected"</i>), y solo vale con coleccion
     * ({@link #isLimited}): fuera de ella todas son infinitas.
     *
     * <p>{@link Sort#PLAYED}, lo mas jugado con tu comandante
     * ({@link PlayedWith}), solo donde hay comandante ({@link #usesCommander}).
     */
    public enum Sort { NAME, COST, COLOR, TYPE, RARITY, SET, POWER, TOUGHNESS, COUNT, PRICE, NEWEST, PLAYED }

    public void setSort(final Sort s) {
        sort = s == null ? Sort.NAME : s;
    }

    public Sort getSort() {
        return sort;
    }

    private Sort sort = Sort.NAME;

    /**
     * <b>Los grupos del catalogo</b>, como el "Groups" del editor de Forge
     * (Discord, 12-10-2026: <i>"present your cards in their types (creature,
     * land etc), but then ALSO have the sort there to sort your cards by mana
     * cost"</i>). El catalogo se parte en grupos y cada grupo se ordena con
     * {@link #getSort}: por tipo y, dentro, por coste. Los de tipo son los
     * mismos que los del mazo ({@link #groupOf}).
     */
    public enum Group { NONE, TYPE, COLOR, COST, RARITY }

    private Group group = Group.NONE;

    public void setGroup(final Group g) {
        group = g == null ? Group.NONE : g;
    }

    public Group getGroup() {
        return group;
    }

    /**
     * En que grupo cae una carta del catalogo, como clave para comparar y para
     * {@link #catalogueGroupLabel}; {@code null} sin grupos.
     */
    public String catalogueGroupOf(final PaperCard c) {
        return groupKey(group, c);
    }

    /**
     * En que grupo cae una carta con el criterio {@code g} (el del catalogo o
     * el de la vista del mazo); {@code null} con {@link Group#NONE}.
     */
    public static String groupKey(final Group g, final PaperCard c) {
        switch (g == null ? Group.NONE : g) {
            case TYPE:
                return groupOf(c);
            case COLOR: {
                final ColorSet col = c.getRules().getColor();
                if (col.isColorless()) {
                    return "colorless";
                }
                if (col.countColors() > 1) {
                    return "multi";
                }
                return col.hasWhite() ? "white" : col.hasBlue() ? "blue" : col.hasBlack() ? "black"
                        : col.hasRed() ? "red" : "green";
            }
            case COST:
                return c.getRules().getType().isLand() ? LANDS
                        : "cost" + Math.min(c.getRules().getManaCost().getCMC(), 7);
            case RARITY:
                return rarityGroup(c.getRarity());
            default:
                return null;
        }
    }

    /** El orden de los grupos: el de su clave en esta lista. */
    private static final List<String> GROUP_ORDER = List.of(
            DeckEditor.CREATURES, DeckEditor.SPELLS, DeckEditor.ARTIFACTS, DeckEditor.ENCHANTMENTS,
            DeckEditor.PLANESWALKERS, DeckEditor.BATTLES, DeckEditor.LANDS, DeckEditor.OTHER,
            "white", "blue", "black", "red", "green", "multi", "colorless",
            "cost0", "cost1", "cost2", "cost3", "cost4", "cost5", "cost6", "cost7",
            "mythic", "rare", "special", "uncommon", "common", "basic", "unknown");

    private int groupRank(final PaperCard c) {
        final String key = catalogueGroupOf(c);
        if (key == null) {
            return 0;
        }
        // Por coste las tierras van al final, detras del 7+.
        if (group == Group.COST && LANDS.equals(key)) {
            return Integer.MAX_VALUE;
        }
        final int i = GROUP_ORDER.indexOf(key);
        return i < 0 ? Integer.MAX_VALUE - 1 : i;
    }

    /** Como se llama en pantalla un grupo del catalogo ({@link #catalogueGroupOf}). */
    public static String catalogueGroupLabel(final String key) {
        if (key == null) {
            return "";
        }
        if (key.startsWith("cost")) {
            final String n = key.substring(4);
            return forge.neo.NeoText.get("deck.group.costN", "7".equals(n) ? "7+" : n);
        }
        for (final String g : GROUPS) {
            if (g.equals(key)) {
                return groupLabel(key);
            }
        }
        return forge.neo.NeoText.get("deck.group." + key);
    }

    private static String rarityGroup(final forge.card.CardRarity r) {
        if (r == null) {
            return "unknown";
        }
        switch (r) {
            case MythicRare:
                return "mythic";
            case Rare:
                return "rare";
            case Special:
                return "special";
            case Uncommon:
                return "uncommon";
            case Common:
                return "common";
            case BasicLand:
                return "basic";
            default:
                return "unknown";
        }
    }

    /**
     * El orden del catalogo AL REVES (itch.io, 03-10-2026: <i>"You can't change
     * sort ascending or decending, usually when you tapping the sort category
     * again it will change"</i>). Da la vuelta al criterio, no a la lista: lo
     * que no aplica (la fuerza de un conjuro, una incolora por color, una carta
     * sin hora) sigue al final, y los empates siguen por nombre de la A a la Z.
     */
    private boolean sortReversed;

    public void setSortReversed(final boolean reversed) {
        sortReversed = reversed;
    }

    public boolean isSortReversed() {
        return sortReversed;
    }

    /**
     * Si un orden va, sin invertir, de menos a mas. Es lo que deja pintar la
     * flecha bien en las dos pantallas: el coste va hacia arriba y la rareza,
     * de mitica a comun, hacia abajo.
     */
    public static boolean ascendingByDefault(final Sort s) {
        switch (s == null ? Sort.NAME : s) {
            case PRICE:
            case NEWEST:
            case PLAYED:
            case COUNT:
            case RARITY:
            case SET:
            case POWER:
            case TOUGHNESS:
                return false;
            default:
                return true;
        }
    }

    /**
     * Como se ordena el MAZO dentro de cada grupo de tipo (itch.io, 03-10-2026:
     * <i>"No sort in deck, Why ?"</i>). Los grupos siguen siendo los tipos; esto
     * decide el orden de dentro. De fabrica, por coste: es lo que habia.
     */
    private Sort deckSort = Sort.COST;
    private boolean deckSortReversed;

    public void setDeckSort(final Sort s, final boolean reversed) {
        deckSort = s == null || !deckSorts().contains(s) ? Sort.COST : s;
        deckSortReversed = reversed;
    }

    public Sort getDeckSort() {
        return deckSort;
    }

    public boolean isDeckSortReversed() {
        return deckSortReversed;
    }

    /**
     * Los ordenes que tienen sentido en el mazo. Sin TIPO (los grupos ya son
     * los tipos) ni CANTIDAD (es de la coleccion, no del mazo); precio y "lo
     * ultimo" solo donde existen.
     */
    public List<Sort> deckSorts() {
        final List<Sort> out = new ArrayList<>();
        out.add(Sort.NAME);
        out.add(Sort.COST);
        out.add(Sort.COLOR);
        out.add(Sort.RARITY);
        out.add(Sort.SET);
        out.add(Sort.POWER);
        out.add(Sort.TOUGHNESS);
        if (format.hasPrices()) {
            out.add(Sort.PRICE);
        }
        if (format.tracksAcquisition()) {
            out.add(Sort.NEWEST);
        }
        return out;
    }

    /** Si el catalogo tiene precios (ver DeckContext.hasPrices). */
    public boolean hasPrices() {
        return format.hasPrices();
    }

    /** Cuantas copias de esa carta lleva el mazo que se esta editando. */
    public int copiesInDeck(final PaperCard card) {
        return countOf(card);
    }

    /**
     * "Autovender lo filtrado", o null si aqui no se vende. Protege las copias
     * de este mazo aunque no este guardado, igual que el menu de una carta.
     */
    public DeckContext.BulkSell bulkAutoSell(final List<PaperCard> cards) {
        return format.bulkAutoSell(cards, this::countOf);
    }

    /** El autovender de esa carta como interruptor, o null si aqui no se vende (ver DeckContext). */
    public DeckContext.AutoSellToggle autoSellToggle(final PaperCard card) {
        return format.autoSellToggle(card, countOf(card));
    }

    /** Lo que el contexto anyade al menu de una carta del catalogo (ver DeckContext). */
    public List<DeckContext.Action> contextActions(final PaperCard card) {
        return format.catalogueActions(card, countOf(card));
    }

    /** Todas las copias de ese nombre en el mazo, mire donde mire el motor. */
    private int countByName(final String name) {
        final String key = normalized(name);
        int sum = 0;
        for (final Map.Entry<DeckSection, CardPool> section : deck) {
            for (final Map.Entry<PaperCard, Integer> e : section.getValue()) {
                if (normalized(e.getKey().getName()).equals(key)) {
                    sum += e.getValue();
                }
            }
        }
        return sum;
    }

    /**
     * El nombre con el que el motor agrupa esta carta.
     *
     * <p>Es lo que hace que la mitad de una aventura y su hechizo, o una carta
     * con nombre de ambientacion, cuenten como la misma. Lo decide
     * {@code CardDb.getNormalizedName}; aqui solo se pregunta.
     */
    private static String normalized(final String name) {
        if (name == null) {
            return "";
        }
        return forge.StaticData.instance().getCommonCards().getNormalizedName(name);
    }

    public List<PaperCard> commanders() {
        return deck.getCommanders();
    }

    /**
     * Rellena el mazo principal con uno que genera el motor PARA el
     * comandante actual, sustituyendo lo que hubiera.
     *
     * <p>{@code DeckgenUtil.generateRandomCommanderDeck} es la misma fachada
     * que usaría un generador de mazo de rival; aquí el comandante ya viene
     * fijado por el jugador, no lo elige el motor. Con {@code isCardGen=true}
     * usa los mazos genéticos de IA
     * ({@code res/geneticaidecks}) para que el resultado tenga algo de
     * sinergia real y no sea 99 cartas sueltas del mismo color.
     *
     * <p>{@code generateRandomCommanderDeck} ya filtra por la identidad de
     * color y el pozo del formato, pero NO por el limite de copias de la
     * propia carta (Gleemox, {@code DeckLimit:0}) ni por lo que el jugador
     * ya tiene en la zona de mando y el banquillo (el hechizo insignia, el
     * companero), que no se le pasa: eso lo limpia
     * {@link GeneratedDecks#fixCopyLimits}. Y aun asi se mete con
     * {@link #addAnyway} y no con {@link #add}, igual que una lista pegada,
     * por si el motor alguna vez se pasa de otra forma.
     *
     * <p><b>Con un comandante que admite companero</b> (Partner, Background,
     * Doctor...) no se llama al generador: le busca un companero suyo al azar
     * y monta para la identidad de los dos, que no es la del jugador. Ahi se
     * monta con {@link GeneratedDecks#forCommandZone}, para el segundo
     * comandante que tenga puesto o para ninguno.
     *
     * @return cuantas cartas ha metido, o -1 si no hay comandante o el motor
     *         no ha podido generar nada
     */
    /**
     * Lo que devuelve {@link #generateForCommander} cuando HAY comandante pero
     * el generador del motor no da mazo (Discord, 06-11-2026: con Nick Fury,
     * Agent of S.H.I.E.L.D. el aviso decia "elige antes un comandante" con el
     * comandante puesto). -1 sigue siendo "no hay comandante".
     */
    public static final int GENERATOR_FAILED = -2;

    public int generateForCommander() {
        // mainCommander() y no commanders().get(0): en Oathbreaker el hechizo
        // insignia esta en la misma zona y puede salir el primero, y generar el
        // mazo "para" un instantaneo no tiene ningun sentido.
        final PaperCard head = mainCommander();
        if (head == null) {
            return -1;
        }
        final Deck generated = generatedForCommander(head);
        if (generated == null) {
            return GENERATOR_FAILED;
        }
        deck.getOrCreate(DeckSection.Main).clear();
        // En la Quest con "Mis cartas", solo lo que TIENES: el generador tira
        // de todo Magic. Antes lo que no tenias salia ilegal y "Limpiar" lo
        // quitaba; con la lista de deseos (que no es ilegal) se quedaba entero
        // y el mazo generado no se podia jugar. Con "Todas", el mazo entero,
        // como lista de deseos: es lo que se ha pedido.
        final boolean onlyOwned = format.allowsMissing() && !format.showsAllCards();
        int added = 0;
        for (final Map.Entry<PaperCard, Integer> e : generated.getMain()) {
            int n = e.getValue();
            if (onlyOwned) {
                n = Math.min(n, ownedRoom(e.getKey()));
            }
            if (n > 0) {
                added += addAnyway(e.getKey(), n);
            }
        }
        dirty = true;
        return added;
    }

    /**
     * El mazo que genera el motor para este comandante, sin tocar el del
     * editor: lo usan "Generar mazo" (que sustituye) y "Completar" (que solo
     * rellena). null si el motor no da mazo.
     */
    private Deck generatedForCommander(final PaperCard head) {
        Deck generated;
        try {
            if (GeneratedDecks.picksItsOwnPartner(head, deckFormat())) {
                // Fuera de Oathbreaker, head es commanders().get(0): el
                // segundo, si lo hay, es su companero.
                final List<PaperCard> zone = commanders();
                final PaperCard partner = zone.size() > 1 ? zone.get(1) : null;
                generated = GeneratedDecks.forCommandZone(head, partner, deckFormat(), outsideMain());
                if (generated == null) {
                    // La matriz no conoce a ninguno de los dos: su tema.
                    generated = GeneratedDecks.themed(head, partner, deckFormat(), outsideMain(), false);
                }
            } else if (!forge.neo.ascent.AscentSynergy.knows(head)) {
                // Un comandante que Forge no conoce (uno recien llegado): el
                // tema de su carta antes que sus colores sin mas (16-11-2026).
                generated = GeneratedDecks.themed(head, null, deckFormat(), outsideMain(), false);
            } else {
                generated = forge.deck.DeckgenUtil.generateRandomCommanderDeck(
                        head, deckFormat(), false, true);
            }
        } catch (final RuntimeException e) {
            // El generador "por cartas" busca al comandante en la matriz de
            // cartas que van juntas, que sale de mazos reales: una carta recien
            // llegada no esta, y DeckgenUtil hace new ArrayList(null) (Discord,
            // 06-11-2026, Nick Fury, Agent of S.H.I.E.L.D.). No se toca el
            // motor: se le pide el mazo por colores, el de siempre de Forge.
            System.err.println("[generar] sin datos de " + head.getName() + " (" + e
                    + "): mazo por colores");
            generated = null;
        }
        if (generated == null) {
            try {
                generated = forge.deck.DeckgenUtil.generateRandomCommanderDeck(
                        head, deckFormat(), false, false);
            } catch (final RuntimeException e) {
                System.err.println("[generar] el motor no ha podido con " + head.getName() + ": " + e);
                return null;
            }
        }
        if (generated == null) {
            System.err.println("[generar] el motor no ha devuelto mazo para " + head.getName());
            return null;
        }
        // Sin Gleemox (DeckLimit:0) y sin lo que el jugador ya tiene fuera del
        // principal: el generador solo conoce el comandante, asi que el
        // hechizo insignia y el companero los podia repetir aqui (ver
        // GeneratedDecks). Si se colaran, addAnyway los meteria y el mazo
        // recien generado saldria ya sin poderse guardar.
        GeneratedDecks.fixCopyLimits(generated, deckFormat(), outsideMain());
        return generated;
    }

    /**
     * Lo que el mazo lleva fuera del principal y el motor cuenta con el para
     * el limite de copias: el banquillo y, si el formato la tiene, la zona de
     * mando ({@code Deck.getAllCardsInASinglePool(hasCommander, false)} sin el
     * principal).
     */
    private CardPool outsideMain() {
        final CardPool out = new CardPool();
        if (deck.has(DeckSection.Sideboard)) {
            out.addAll(deck.get(DeckSection.Sideboard));
        }
        if (deckFormat().hasCommander() && deck.has(DeckSection.Commander)) {
            out.addAll(deck.get(DeckSection.Commander));
        }
        return out;
    }

    /** El formato de construccion que aplica, que sale del {@code GameType}. */
    public DeckFormat deckFormat() {
        return format.deckFormat();
    }

    /**
     * Que le falta al mazo para ser legal, o null si ya lo es.
     *
     * <p>Lo contesta el motor entero: numero de cartas, copias de mas, cartas
     * prohibidas, identidad de color del comandante. No lo comprobamos nosotros.
     */
    public String problem() {
        // Traducido: el motor compone estas frases a mano y NUNCA pasa por
        // Localizer, asi que llegan en ingles en los once idiomas. Ver
        // DeckProblem; lo que no se reconoce sale tal cual.
        return DeckProblem.translate(format.conformanceProblem(deck));
    }

    /** Si el formato juega con comandante. */
    public boolean usesCommander() {
        return deckFormat().hasCommander();
    }

    /**
     * Si el formato tiene <b>dos</b> huecos en la zona de mando: el comandante
     * y un <i>hechizo insignia</i>.
     *
     * <p>Solo Oathbreaker ({@code DeckFormat.hasSignatureSpell}). Todo lo que
     * cuelga de aqui es una rama aparte a proposito: Commander, Brawl y Tiny
     * Leaders no entran nunca, asi que no hay forma de que esto les cambie
     * nada. El motor ya sabe de los dos huecos — {@code Deck.getOathbreaker} y
     * {@code Deck.getSignatureSpell} los separan leyendo la misma zona — y lo
     * unico que faltaba era que la interfaz supiera rellenar el segundo.
     */
    public boolean usesSignatureSpell() {
        return deckFormat().hasSignatureSpell();
    }

    /**
     * Si esta carta vale como hechizo insignia <b>en este formato</b>.
     *
     * <p>{@code canBeSignatureSpell} es instantaneo o conjuro, y lo decide el
     * motor. Fuera de Oathbreaker devuelve siempre false, que es lo que
     * mantiene a Commander sin enterarse de que esto existe.
     */
    public boolean isSignatureSpell(final PaperCard card) {
        return card != null && usesSignatureSpell()
                && card.getRules() != null && card.getRules().canBeSignatureSpell();
    }

    /** El hechizo insignia que tiene puesto el mazo, o null. */
    public PaperCard signatureSpell() {
        return usesSignatureSpell() ? deck.getSignatureSpell() : null;
    }

    /**
     * El comandante de verdad, separado del hechizo.
     *
     * <p>En Oathbreaker {@link #commanders()} devuelve los dos: el planeswalker
     * y el hechizo viven en la MISMA zona ({@code DeckSection.Commander}), que
     * es como lo guarda Forge. Quien quiera "el comandante" a secas tiene que
     * pedirlo asi, o acaba ensenyando un instantaneo donde va la carta grande.
     */
    public PaperCard mainCommander() {
        if (usesSignatureSpell()) {
            return deck.getOathbreaker();
        }
        final List<PaperCard> cmd = commanders();
        return cmd.isEmpty() ? null : cmd.get(0);
    }

    /**
     * La curva de mana del mazo principal.
     *
     * <p>Las tierras NO cuentan: no se lanzan, y meterlas en la casilla del 0
     * aplasta el resto de la grafica y no dice nada.
     */
    public int[] manaCurve() {
        return manaCurveOf(deck);
    }

    /** La misma cuenta para un mazo suelto: el de una run de Rogue Commander no pasa por el editor. */
    public static int[] manaCurveOf(final Deck deck) {
        final int[] curve = new int[CURVE_SLOTS];
        for (final Map.Entry<PaperCard, Integer> e : deck.getMain()) {
            final CardRules rules = e.getKey().getRules();
            if (rules.getType().isLand()) {
                continue;
            }
            final int cmc = Math.min(rules.getManaCost().getCMC(), CURVE_SLOTS - 1);
            curve[cmc] += e.getValue();
        }
        return curve;
    }

    /** Cuantas cartas hay de cada grupo, en el orden en que se ensenyan. */
    public Map<String, Integer> typeCounts() {
        final Map<String, Integer> counts = new LinkedHashMap<>();
        for (final String group : GROUPS) {
            counts.put(group, 0);
        }
        for (final Map.Entry<PaperCard, Integer> e : deck.getMain()) {
            final String group = groupOf(e.getKey());
            counts.merge(group, e.getValue(), Integer::sum);
        }
        counts.values().removeIf(v -> v == 0);
        return counts;
    }

    /**
     * Cuantos simbolos de cada color pide el mazo.
     *
     * <p>Se cuentan los <b>simbolos del coste</b>, no las cartas: un mazo con
     * diez cartas que piden {G} y una que pide {2}{G}{G}{G} no es "once cartas
     * verdes", es un mazo que necesita mucho mas verde del que parece. Es lo que
     * de verdad decide cuantas tierras de cada color hacen falta.
     *
     * <p>El orden es el de Magic: blanco, azul, negro, rojo, verde.
     */
    public int[] colourPips() {
        return colourPipsOf(deck, commanders());
    }

    /** Cuantas tierras del mazo dan cada color ({@link LandColours}). */
    public int[] landColours() {
        return LandColours.of(deck, commanders());
    }

    /** @see #manaCurveOf */
    public static int[] colourPipsOf(final Deck deck, final Iterable<PaperCard> commanders) {
        final int[] pips = new int[5];
        for (final Map.Entry<PaperCard, Integer> e : deck.getMain()) {
            countPips(pips, e.getKey(), e.getValue());
        }
        for (final PaperCard c : commanders) {
            countPips(pips, c, 1);
        }
        return pips;
    }

    private static void countPips(final int[] pips, final PaperCard card, final int copies) {
        final forge.card.mana.ManaCost cost = card.getRules().getManaCost();
        if (cost == null) {
            return;
        }
        pips[0] += cost.getShardCount(forge.card.mana.ManaCostShard.WHITE) * copies;
        pips[1] += cost.getShardCount(forge.card.mana.ManaCostShard.BLUE) * copies;
        pips[2] += cost.getShardCount(forge.card.mana.ManaCostShard.BLACK) * copies;
        pips[3] += cost.getShardCount(forge.card.mana.ManaCostShard.RED) * copies;
        pips[4] += cost.getShardCount(forge.card.mana.ManaCostShard.GREEN) * copies;
    }

    /**
     * El coste medio de lo que se lanza.
     *
     * <p>Sin tierras, por lo mismo que la curva: no se lanzan y meterlas
     * hundiria la media hasta un numero que no significa nada.
     */
    public double averageCmc() {
        return averageCmcOf(deck);
    }

    /** @see #manaCurveOf */
    public static double averageCmcOf(final Deck deck) {
        int total = 0;
        int count = 0;
        for (final Map.Entry<PaperCard, Integer> e : deck.getMain()) {
            if (e.getKey().getRules().getType().isLand()) {
                continue;
            }
            total += e.getKey().getRules().getManaCost().getCMC() * e.getValue();
            count += e.getValue();
        }
        return count == 0 ? 0 : total / (double) count;
    }

    /** Cuantas tierras lleva el mazo. Es el numero que mas se mira. */
    public int landCount() {
        int lands = 0;
        for (final Map.Entry<PaperCard, Integer> e : deck.getMain()) {
            if (e.getKey().getRules().getType().isLand()) {
                lands += e.getValue();
            }
        }
        return lands;
    }

    /** Identificadores de grupo. No se ensenyan: se traducen al pintar. */
    public static final String CREATURES = "creatures";
    /** @see #CREATURES */
    public static final String SPELLS = "spells";
    /** @see #CREATURES */
    public static final String ARTIFACTS = "artifacts";
    /** @see #CREATURES */
    public static final String ENCHANTMENTS = "enchantments";
    /** @see #CREATURES */
    public static final String PLANESWALKERS = "planeswalkers";
    /** @see #CREATURES */
    public static final String BATTLES = "battles";
    /** @see #CREATURES */
    public static final String LANDS = "lands";
    /** @see #CREATURES */
    public static final String OTHER = "other";

    /**
     * Los grupos en los que se parte la lista del mazo, en orden de lectura.
     *
     * <p>Son <b>identificadores</b>, no textos de pantalla: se usan como clave
     * de mapa y para comparar. Lo que se ensenya lo da {@link #groupLabel}.
     */
    public static final String[] GROUPS = {
        CREATURES, SPELLS, ARTIFACTS, ENCHANTMENTS,
        PLANESWALKERS, BATTLES, LANDS, OTHER,
    };

    /** Como se llama un grupo en pantalla, en el idioma elegido. */
    public static String groupLabel(final String group) {
        return group == null ? "" : forge.neo.NeoText.get("group." + group);
    }

    /**
     * En que grupo cae una carta.
     *
     * <p>El orden de las preguntas importa: un "Artifact Creature" es una
     * criatura, y una "Artifact Land" es una tierra. Se pregunta de lo mas
     * especifico a lo mas general, que es como lo lee un jugador.
     */
    public static String groupOf(final PaperCard card) {
        final forge.card.CardType type = card.getRules().getType();
        if (type.isLand()) {
            return LANDS;
        }
        if (type.isCreature()) {
            return CREATURES;
        }
        if (type.isPlaneswalker()) {
            return PLANESWALKERS;
        }
        if (type.isBattle()) {
            return BATTLES;
        }
        if (type.isInstant() || type.isSorcery()) {
            return SPELLS;
        }
        if (type.isArtifact()) {
            return ARTIFACTS;
        }
        if (type.isEnchantment()) {
            return ENCHANTMENTS;
        }
        return OTHER;
    }

    /**
     * EL MAZO PARTIDO CON CUALQUIER CRITERIO (Discord, 24-10-2026: ver el mazo
     * por coste, color o rareza, no solo por tipo). Por tipo es exactamente lo
     * de siempre ({@link #typeCounts} + {@link #cardsInGroup}); con los demas,
     * los grupos van en el orden del catalogo ({@code GROUP_ORDER}, las tierras
     * al final por coste) y cada uno ordenado como la lista del mazo.
     */
    public Map<String, List<Map.Entry<PaperCard, Integer>>> deckGroups(final Group g) {
        final Map<String, List<Map.Entry<PaperCard, Integer>>> out = new LinkedHashMap<>();
        if (g == null || g == Group.NONE || g == Group.TYPE) {
            for (final String type : typeCounts().keySet()) {
                out.put(type, cardsInGroup(type));
            }
            return out;
        }
        final List<Map.Entry<PaperCard, Integer>> all = new ArrayList<>();
        for (final Map.Entry<PaperCard, Integer> e : deck.getMain()) {
            all.add(e);
        }
        final Comparator<PaperCard> order = orderOf(deckSort, deckSortReversed, "");
        all.sort((a, b) -> order.compare(a.getKey(), b.getKey()));
        final List<String> keys = new ArrayList<>();
        final Map<String, List<Map.Entry<PaperCard, Integer>>> buckets = new LinkedHashMap<>();
        for (final Map.Entry<PaperCard, Integer> e : all) {
            final String key = groupKey(g, e.getKey());
            buckets.computeIfAbsent(key, k -> {
                keys.add(k);
                return new ArrayList<>();
            }).add(e);
        }
        keys.sort(Comparator.comparingInt(k -> {
            if (g == Group.COST && LANDS.equals(k)) {
                return Integer.MAX_VALUE;
            }
            final int i = GROUP_ORDER.indexOf(k);
            return i < 0 ? Integer.MAX_VALUE - 1 : i;
        }));
        for (final String k : keys) {
            out.put(k, buckets.get(k));
        }
        return out;
    }

    /** Las cartas del mazo de un grupo, ordenadas por coste y nombre. */
    public List<Map.Entry<PaperCard, Integer>> cardsInGroup(final String group) {
        final List<Map.Entry<PaperCard, Integer>> out = new ArrayList<>();
        for (final Map.Entry<PaperCard, Integer> e : deck.getMain()) {
            if (groupOf(e.getKey()).equals(group)) {
                out.add(e);
            }
        }
        // El orden que haya elegido el jugador (ver deckSort); de fabrica, por
        // coste y luego por nombre, que es lo que habia.
        final Comparator<PaperCard> order = orderOf(deckSort, deckSortReversed, "");
        out.sort((a, b) -> order.compare(a.getKey(), b.getKey()));
        return out;
    }

    // ---------------------------------------------------------------
    // Edicion

    /**
     * Por que NO se puede meter esta carta, o null si si se puede.
     *
     * <p>Son las tres razones por las que un mazo deja de ser legal, y las tres
     * las contesta el motor:
     *
     * <ol>
     *   <li><b>No es legal en el formato</b> — prohibida, o fuera del pool de
     *       cartas del formato ({@code isLegalCard}).</li>
     *   <li><b>No respeta la identidad de color del comandante</b>. Es el error
     *       clasico de Commander y no se ve a simple vista: una carta con maná
     *       hibrido o con un simbolo en el texto de reglas cuenta
     *       ({@code isLegalCardForCommanderPredicate}).</li>
     *   <li><b>Ya tienes el maximo de copias</b>: 1 en Commander, 4 en Estandar
     *       — salvo las tierras basicas y las cartas que dicen en su texto que
     *       puedes llevar las que quieras, o un numero concreto como los Seven
     *       Dwarves. Todo eso lo resuelve {@code getMaxCardCopies(card)}.</li>
     * </ol>
     *
     * <p>Comprobarlo AL ANYADIR y no solo al guardar es la diferencia entre un
     * editor que te ayuda y uno que te deja montar un mazo invalido y te lo
     * cuenta al final.
     */
    public String rejectionReason(final PaperCard card) {
        if (card == null) {
            return forge.neo.NeoText.get("reject.noCard");
        }
        final DeckFormat df = deckFormat();

        // Un esquema o un plano no es de ningun formato ni tiene color: solo
        // cuenta el tope de copias (2 esquemas, 1 plano, 2 fenomenos), que ya
        // lo sabe el motor.
        if (isVariantSide(card)) {
            final int max = df.getMaxCardCopies(card);
            return max != Integer.MAX_VALUE && countOf(card) >= max
                    ? forge.neo.NeoText.get("reject.maxCopies", max,
                            forge.neo.card.CardText.nameOf(card), format.getLabel())
                    : null;
        }

        if (!inCardPool(card)) {
            return forge.neo.NeoText.get("reject.notLegal",
                    forge.neo.card.CardText.nameOf(card), format.getLabel());
        }

        final GameFormat pool = format.poolFormat();
        if (pool != null && !pool.getFilterRules().test(card)) {
            // Misma frase que "no es legal en el formato": para quien juega da
            // igual si la razon es la regla de construccion o el pozo de
            // cartas, las dos dicen lo mismo — esta carta no vale aqui.
            return forge.neo.NeoText.get("reject.notLegal",
                    forge.neo.card.CardText.nameOf(card), format.getLabel());
        }

        final Predicate<PaperCard> identity = identityFilter();
        if (identity != null && !identity.test(card)) {
            return forge.neo.NeoText.get("reject.identity",
                    forge.neo.card.CardText.nameOf(card));
        }

        final int max = df.getMaxCardCopies(card);
        if (max != Integer.MAX_VALUE && countOf(card) >= max) {
            return max == 1
                    ? forge.neo.NeoText.get("reject.singleton",
                            format.getLabel(), forge.neo.card.CardText.nameOf(card))
                    : forge.neo.NeoText.get("reject.maxCopies",
                            max, forge.neo.card.CardText.nameOf(card), format.getLabel());
        }

        // Y el otro techo, que no es una regla de Magic: las que TIENES. En la
        // aventura no se monta con lo que existe, se monta con lo que has
        // ganado y comprado.
        final int have = ownedCap(card);
        // Por el mismo motivo que en roomFor: en limitado lo colocado es lo que
        // hay en el PRINCIPAL, porque el pozo ya cuenta la banda.
        final int placed = format.poolInSideboard() ? countInMain(card) : countOf(card);
        if (have != Integer.MAX_VALUE && placed >= have) {
            return have == 0
                    ? forge.neo.NeoText.get("reject.notOwned",
                            forge.neo.card.CardText.nameOf(card))
                    : forge.neo.NeoText.get(have == 1 ? "reject.ownOne" : "reject.ownSome",
                            have, forge.neo.card.CardText.nameOf(card));
        }
        // Y en limitado, ESTA impresion: lo que queda de ella en la banda (el
        // pozo). Con una Elenda de cada arte, la tuya ya puesta se apaga y queda
        // la otra para meter; sin esto el techo por nombre dejaba meter dos de
        // la misma (itch.io, 27-10-2026).
        if (pooledPrinting(card) && poolLeft(card) <= 0) {
            final int exact = catalogueOf(card);
            return exact == 0
                    ? forge.neo.NeoText.get("reject.notOwned", forge.neo.card.CardText.nameOf(card))
                    : forge.neo.NeoText.get(exact == 1 ? "reject.ownOne" : "reject.ownSome",
                            exact, forge.neo.card.CardText.nameOf(card));
        }
        return null;
    }

    /**
     * Una basica de las que en limitado se ponen gratis, sin salir del pool.
     *
     * <p>Las NEVADAS no: <i>Snow-Covered Forest</i> es "Basic Snow Land" y
     * {@code isBasicLand()} dice que si, pero en Kaldheim o Coldsnap salen del
     * sobre y son una carta que has draftado. Tratadas como gratis no contaban
     * en el pool, el catalogo solo ofrecia las cinco de siempre y parecia que
     * se habian convertido en basicas normales (Discord, 12-12-2026).
     */
    public static boolean isFreeBasic(final PaperCard card) {
        return card != null && card.getRules() != null
                && card.getRules().getType().isBasicLand() && !card.getRules().getType().isSnow();
    }

    /** {@link #isFreeBasic} en ESTE mazo: sin basicas gratis no lo es ninguna. */
    private boolean freeHere(final PaperCard card) {
        return format.basicsAreFree() && isFreeBasic(card);
    }

    /** Si esta carta se cuenta POR IMPRESION: en limitado, menos las basicas (que no salen del pozo). */
    private boolean pooledPrinting(final PaperCard card) {
        return format.poolInSideboard() && card != null && !format.showsAllCards()
                && !freeHere(card);
    }

    /** Cuantas quedan de ESTA impresion en el pozo (la banda). */
    private int poolLeft(final PaperCard card) {
        final CardPool side = deck.get(DeckSection.Sideboard);
        return side == null ? 0 : side.count(card);
    }

    /**
     * El primer numero de la pastilla del catalogo: cuantas lleva el mazo.
     *
     * <p>En limitado, de ESTA impresion y solo en el principal: la banda es el
     * pozo, y contarla hacia que el numero no bajara nunca — siempre "2/2"
     * (itch.io, 27-10-2026: <i>"Adding a card from the pool to the deck doesn't
     * change the first number"</i>). Fuera, como siempre: por nombre.
     */
    public int catalogueHave(final PaperCard card) {
        if (pooledPrinting(card)) {
            return deck.getMain().count(card) + inConspiracies(card);
        }
        return countOf(card);
    }

    /**
     * El segundo: de cuantas. En limitado, las que tienes de ESTA impresion
     * (mazo mas pozo): dos Elendas de distinto arte son "1/1" y "1/1", no dos
     * "2/2" que parecen cuatro. Fuera, {@link #owned}.
     */
    public int catalogueOf(final PaperCard card) {
        if (pooledPrinting(card)) {
            return deck.getMain().count(card) + inConspiracies(card) + poolLeft(card);
        }
        return owned(card);
    }

    /**
     * Si esta carta esta en el pozo de cartas del formato.
     *
     * <p>Un solo sitio para las cuatro preguntas que hay que contestar igual
     * — rechazar al anyadir, marcar lo que sobra en el mazo, quitarlo y filtrar
     * el catalogo —, porque contestarlas distinto deja al jugador con un mazo
     * que se puede montar pero no guardar. Y porque hay un contexto que dice
     * que no, la Aventura: ver {@link DeckContext#enforcesCardPool()}.
     */
    private boolean inCardPool(final PaperCard card) {
        return !format.enforcesCardPool() || deckFormat().isLegalCard(card);
    }

    /**
     * Si hay que marcarla como Game Changer: solo donde hay brackets (los
     * formatos de comandante; en la Quest o en limitado no pintan nada).
     */
    public boolean isGameChanger(final PaperCard card) {
        return card != null && format instanceof forge.neo.match.NeoFormat f && DeckBracket.appliesTo(f)
                && DeckBracket.isGameChanger(card.getName());
    }

    /**
     * Si esta carta no vale en el formato: prohibida (tu lista manda, ver
     * {@link BanList}) o de una edicion que no entra. Para el comandante, que
     * {@link #illegalCards} no mira.
     */
    public boolean isBanned(final PaperCard card) {
        final GameFormat pool = format.poolFormat();
        return card != null && (!inCardPool(card) || (pool != null && !pool.getFilterRules().test(card)));
    }

    /**
     * Cuantas copias mas de esta carta caben, o {@code Integer.MAX_VALUE}.
     *
     * <p><b>Los dos techos no se miden sobre lo mismo, y juntarlos rompia el
     * limitado.</b>
     *
     * <ul>
     *   <li>El del <b>formato</b> ("cuatro copias de cada carta") lo mide el
     *       motor sobre <b>todas las zonas</b>: cuatro Rayos en el principal y
     *       dos en la banda son seis Rayos para
     *       {@code getDeckConformanceProblem}. Ahi {@link #countOf} es lo
     *       correcto.</li>
     *   <li>El de <b>lo que tienes</b> mide cuantas te quedan por colocar. En
     *       la aventura, las que estan en el mazo ya estan usadas y
     *       {@code countOf} tambien vale. Pero en <b>limitado</b> el pozo
     *       {@code owned} <b>YA INCLUYE</b> las que estan en el mazo y en la
     *       banda - es una sola pila repartida en dos (ver
     *       {@link DeckContext#poolInSideboard}) -, asi que restarle
     *       {@code countOf} da <b>cero para todas las cartas, siempre</b>.</li>
     * </ul>
     *
     * <p>Y cero quiere decir que el catalogo de un sellado <b>no dejaba meter
     * ni una carta</b>: se podia vaciar el mazo y no habia forma de volver a
     * montarlo. Encontrado probando el sellado en Android (12-09-2026), justo
     * despues del otro fallo de la misma pila.
     */
    public int roomFor(final PaperCard card) {
        final int byRules = deckFormat().getMaxCardCopies(card);
        final int roomByRules = byRules == Integer.MAX_VALUE
                ? Integer.MAX_VALUE : Math.max(0, byRules - countOf(card));

        final int owned = ownedCap(card);
        // En limitado, lo que esta en la banda es JUSTO lo que se puede mover al
        // mazo: lo colocado es lo que hay en el principal, y nada mas.
        final int used = format.poolInSideboard() ? countInMain(card) : countOf(card);
        final int roomByOwned = owned == Integer.MAX_VALUE
                ? Integer.MAX_VALUE : Math.max(0, owned - used);
        // Y de ESTA impresion, lo que queda en el pozo (ver rejectionReason).
        final int roomByPrinting = pooledPrinting(card) ? poolLeft(card) : Integer.MAX_VALUE;

        return Math.min(Math.min(roomByRules, roomByOwned), roomByPrinting);
    }

    /**
     * Los nombres de lo que ya no cabe en el mazo PORQUE YA ESTA EN EL: todas
     * las copias que tienes (en una coleccion) o el maximo que dejan las reglas
     * (cuatro, una en Commander). Es el "Ocultar las ya puestas" del catalogo
     * (Discord, 03-10-2026: <i>"having it still in the list is really
     * cluttering the list"</i>).
     *
     * <p>Lo que no cabe por otra razon — fuera de la identidad del comandante —
     * no esta en el mazo y por tanto no sale aqui: para eso es "Solo lo que
     * cabe".
     *
     * <p>Se calcula sobre el mazo, no sobre el catalogo: {@link #countOf}
     * recorre el mazo entero en cada llamada, y preguntarlo carta a carta con
     * el buscador vacio serian 33.000 recorridos. Asi son cien.
     */
    public java.util.Set<String> usedUpNames() {
        final java.util.Set<String> out = new java.util.HashSet<>();
        for (final PaperCard c : commanders()) {
            if (roomFor(c) <= 0) {
                out.add(c.getName());
            }
        }
        for (final Map.Entry<PaperCard, Integer> e : deck.getMain()) {
            if (roomFor(e.getKey()) <= 0) {
                out.add(e.getKey().getName());
            }
        }
        return out;
    }

    /**
     * Mete copias en el mazo, sin pasarse del limite.
     *
     * @return cuantas ha metido de verdad; 0 si no cabia ninguna
     */
    public int add(final PaperCard card, final int amount) {
        if (card == null || amount <= 0 || rejectionReason(card) != null) {
            return 0;
        }
        final int fit = Math.min(amount, roomFor(card));
        if (fit <= 0) {
            return 0;
        }
        deck.getOrCreate(sectionFor(card)).add(card, fit);
        takeFromPool(card, fit);
        dirty = true;
        return fit;
    }

    /**
     * Mete copias <b>sin preguntar si caben</b>.
     *
     * <p>Solo para importar una lista de fuera. La regla normal — no dejar
     * entrar lo que no cabe — es la correcta cuando montas el mazo carta a
     * carta: el editor te ayuda y te ahorra el disgusto. Pero al pegar una
     * lista entera es justo al reves, y salio de importar un mazo de verdad:
     * se colaron cuarenta y seis cartas, se rechazaron treinta y ocho <b>y no
     * quedaba forma de saber cuales</b> ni de recuperarlas sin volver a
     * buscarlas a mano una por una.
     *
     * <p>Asi que la lista entra entera y lo que no cabe se ve <b>puesto en el
     * mazo</b>, que es donde se puede mirar, cambiar de comandante o quitar de
     * golpe. Nada se escapa por eso: {@link #blockingProblem()} ya impide
     * guardarlo y {@link #isPlayable()} impide jugarlo mientras siga habiendo
     * algo que no cabe.
     *
     * @return cuantas ha metido
     */
    public int addAnyway(final PaperCard imported, final int amount) {
        if (imported == null || amount <= 0) {
            return 0;
        }
        final PaperCard card = ownedArt(imported);
        deck.getOrCreate(sectionFor(card)).add(card, amount);
        takeFromPool(card, amount);
        dirty = true;
        return amount;
    }

    public void remove(final PaperCard card, final int amount) {
        if (card == null || amount <= 0) {
            return;
        }
        // Una Atraccion se quita de su mazo aparte, que es donde la puso add.
        final DeckSection extra = inConspiracies(card) > 0 ? DeckSection.Conspiracy : extraSectionOf(card);
        final CardPool from = extra != null && deck.has(extra) && deck.get(extra).count(card) > 0
                ? deck.get(extra) : deck.getMain();
        final int had = from.count(card);
        from.remove(card, amount);
        backToPool(card, Math.min(amount, had));
        dirty = true;
    }

    // ---------------------------------------------------------------
    // ATRACCIONES (y Contraptions)
    // ---------------------------------------------------------------
    //
    // Discord, 07-11-2026: "is there one for attractions in commander?", con
    // Myra the Magnificent. Unfinity (Atracciones) y Unstable (Contraptions)
    // juegan con un mazo APARTE que no es el principal ni el banquillo. El
    // motor ya lo sabe todo: RegisteredPlayer lo lleva a su zona al empezar y
    // DeckFormat lo valida (10 o mas, una de cada; en limitado, 3 y sin tope).
    // Lo unico que faltaba era poder meterlas ahi: anyadir una Atraccion la
    // ponia en el principal, contando como una de las 99.
    //
    // Asi que no hay un boton nuevo: la carta va SOLA a su mazo, como en el
    // editor de Forge (DeckSection.matchingSection), y la lista del mazo lo
    // ensenya debajo del banquillo.

    // Y las HOJAS DE PEGATINAS de Unfinity (Discord, 07-11-2026: "_____
    // Goblin" y compania). Lo mismo: su mazo aparte, que el motor valida (10
    // o mas, una de cada; en limitado, 3 como mucho) y reparte al empezar.

    // Y LOS ESQUEMAS Y LOS PLANOS (Discord, 03-12-2026: "how do you make a
    // custom scheme deck in the app"). Archenemy y Planechase ya usaban el
    // mazo de esquemas o de planos que trajera el mazo (Archenemy.schemesFor,
    // Planechase) y si no, uno al azar; pero aqui no habia forma de montarlo.
    // Mismo camino que las Atracciones: la carta va sola a su seccion. No
    // son de ningun formato ni tienen color, asi que se saltan la legalidad y
    // la identidad (isVariantSide), y el motor no los cuenta al validar el
    // mazo (Deck.getAllCardsInASinglePool los deja fuera): un mazo de
    // Commander con esquemas sigue siendo el mismo mazo de Commander.

    /** Las secciones que van aparte, en el orden en que se ensenyan. */
    public static final DeckSection[] EXTRA_SECTIONS =
            {DeckSection.Attractions, DeckSection.Contraptions, DeckSection.Stickers,
             DeckSection.Schemes, DeckSection.Planes, DeckSection.Conspiracy};

    // Y LAS CONSPIRACIONES, solo en limitado (Discord, 24-12-2026: "Is there a
    // way to add a conspiracy to command zone in a draft?"). Se drafteaban y
    // solo se podian meter en la biblioteca, donde no sirven de nada. El motor
    // lo trae hecho (DeckSection.Conspiracy); faltaba llevarlas ahi, y que la
    // partida las sentara. Fuera de limitado no valen en ningun formato, asi
    // que alli todo sigue igual: extraSectionOf no las conoce.

    /** Si esta carta, en ESTE mazo, va a la zona de mando como conspiracion. */
    private boolean goesToConspiracies(final PaperCard card) {
        return format.playsConspiracies() && isConspiracy(card);
    }

    /** Si es una carta de conspiracion. */
    public static boolean isConspiracy(final PaperCard card) {
        return card != null && card.getRules() != null && card.getRules().getType().isConspiracy();
    }

    /** Cuantas de esta impresion hay en la zona de conspiraciones. */
    private int inConspiracies(final PaperCard card) {
        return deck.has(DeckSection.Conspiracy) ? deck.get(DeckSection.Conspiracy).count(card) : 0;
    }

    /** Si es un esquema, un plano o un fenomeno: cartas de mazo aparte que valen en cualquier formato. */
    public static boolean isVariantSide(final PaperCard card) {
        final DeckSection s = extraSectionOf(card);
        return s == DeckSection.Schemes || s == DeckSection.Planes;
    }

    /** El mazo aparte al que va esta carta (Atracciones o Contraptions), o null. */
    public static DeckSection extraSectionOf(final PaperCard card) {
        if (card == null) {
            return null;
        }
        for (final DeckSection s : EXTRA_SECTIONS) {
            if (s != DeckSection.Conspiracy && s.validate(card)) {
                return s;
            }
        }
        return null;
    }

    /** Donde cae esta carta al anyadirla: su mazo aparte, o el principal. */
    private DeckSection sectionFor(final PaperCard card) {
        if (goesToConspiracies(card)) {
            return DeckSection.Conspiracy;
        }
        final DeckSection extra = extraSectionOf(card);
        return extra != null && !format.poolInSideboard() ? extra : DeckSection.Main;
    }

    /** Las cartas de ese mazo aparte, por nombre; vacio si no hay. */
    public List<Map.Entry<PaperCard, Integer>> extraCards(final DeckSection section) {
        final List<Map.Entry<PaperCard, Integer>> out = new ArrayList<>();
        if (section == null || !deck.has(section)) {
            return out;
        }
        for (final Map.Entry<PaperCard, Integer> e : deck.get(section)) {
            out.add(new java.util.AbstractMap.SimpleEntry<>(e.getKey(), e.getValue()));
        }
        out.sort(Comparator.comparing((Map.Entry<PaperCard, Integer> e) -> sortName(e.getKey())));
        return out;
    }

    /** "Atracciones", "Contraptions" u "Hojas de pegatinas", sin el numero (cada interfaz pone el suyo). */
    public static String extraSectionLabel(final DeckSection section) {
        if (section == DeckSection.Attractions) {
            return forge.neo.NeoText.get("deck.attractions");
        }
        if (section == DeckSection.Schemes) {
            return forge.neo.NeoText.get("deck.schemes");
        }
        if (section == DeckSection.Planes) {
            return forge.neo.NeoText.get("deck.planes");
        }
        if (section == DeckSection.Conspiracy) {
            return forge.neo.NeoText.get("deck.conspiracies");
        }
        return forge.neo.NeoText.get(section == DeckSection.Stickers ? "deck.stickers" : "deck.contraptions");
    }

    /**
     * Lo que le falta a ese mazo aparte para que se juegue, o {@code null} si
     * nada. Solo los esquemas y los planos: si no cumplen (20 esquemas; 10
     * planos con 2 fenomenos como mucho), Archenemy y Planechase sacan uno al
     * azar en su lugar, y sin decirlo parece que el mazo no se ha guardado.
     * La regla es la del motor ({@code DeckFormat.get*SectionConformanceProblem});
     * aqui solo se cuenta cuantos faltan.
     */
    public String extraSectionWarning(final DeckSection section) {
        if (section != DeckSection.Schemes && section != DeckSection.Planes) {
            return null;
        }
        final CardPool pool = deck.has(section) ? deck.get(section) : null;
        if (pool == null || pool.isEmpty()) {
            return null;
        }
        final boolean schemes = section == DeckSection.Schemes;
        final String problem = schemes ? DeckFormat.getSchemeSectionConformanceProblem(pool)
                : DeckFormat.getPlaneSectionConformanceProblem(pool);
        if (problem == null) {
            return null;
        }
        final int need = (schemes ? 20 : 10) - pool.countAll();
        if (need > 0) {
            return forge.neo.NeoText.get(schemes ? "deck.schemes.short" : "deck.planes.short", need);
        }
        return forge.neo.NeoText.get(schemes ? "deck.schemes.invalid" : "deck.planes.invalid");
    }

    /** Cuantas cartas hay en ese mazo aparte. */
    public int extraCount(final DeckSection section) {
        return section == null || !deck.has(section) ? 0 : deck.get(section).countAll();
    }

    /**
     * Vacia el mazo principal y devuelve cada carta al pool.
     *
     * <p>Solo en limitado ({@link DeckContext#poolInSideboard}): alli es "empezar
     * a montar desde cero", y hasta el 23-09-2026 no existia — con el mazo que
     * el motor montaba solo, habia que sacar las 23 cartas una a una. Las
     * basicas no vuelven a ningun sitio, como en {@link #remove}.
     *
     * @return cuantas cartas se han sacado
     */
    public int clearToPool() {
        if (!format.poolInSideboard()) {
            return 0;
        }
        final CardPool main = deck.getMain();
        int moved = 0;
        // Sobre una copia: backToPool escribe en la banda mientras se recorre.
        for (final Map.Entry<PaperCard, Integer> e : entries(main)) {
            moved += e.getValue();
            backToPool(e.getKey(), e.getValue());
        }
        main.clear();
        if (format.playsConspiracies() && deck.has(DeckSection.Conspiracy)) {
            for (final Map.Entry<PaperCard, Integer> e : entries(deck.get(DeckSection.Conspiracy))) {
                moved += e.getValue();
                backToPool(e.getKey(), e.getValue());
            }
            deck.get(DeckSection.Conspiracy).clear();
        }
        if (moved > 0) {
            dirty = true;
        }
        return moved;
    }

    private static List<Map.Entry<PaperCard, Integer>> entries(final CardPool pool) {
        final List<Map.Entry<PaperCard, Integer>> out = new ArrayList<>();
        for (final Map.Entry<PaperCard, Integer> e : pool) {
            out.add(Map.entry(e.getKey(), e.getValue()));
        }
        return out;
    }

    /** Si este editor ofrece "Montar solo". */
    public boolean canAutoBuild() {
        return format.poolInSideboard() && format.canAutoBuild();
    }

    /**
     * Monta el mazo con el pool, como lo haria el motor. Solo a peticion.
     *
     * <p>Primero vacia el principal (todo vuelve al pool) y luego mete lo que
     * elija el motor, sacandolo de la banda. Asi el pool no cambia nunca de
     * tamanyo, que es lo que de verdad importa aqui.
     *
     * @return cuantas cartas ha metido, o -1 si el motor no ha podido
     */
    public int autoBuildFromPool() {
        if (!canAutoBuild()) {
            return -1;
        }
        final List<PaperCard> pool = new ArrayList<>();
        for (final CardPool section : new CardPool[] {deck.get(DeckSection.Sideboard), deck.getMain(),
                deck.get(DeckSection.Conspiracy)}) {
            if (section == null) {
                continue;
            }
            for (final Map.Entry<PaperCard, Integer> e : section) {
                if (freeHere(e.getKey())) {
                    continue;
                }
                for (int i = 0; i < e.getValue(); i++) {
                    pool.add(e.getKey());
                }
            }
        }
        // Commander Draft: el mazo entero, comandante incluido (DeckContext.autoBuildDeck).
        final List<PaperCard> chosen = commanders();
        final List<PaperCard> withCommanders = new ArrayList<>(pool);
        withCommanders.addAll(chosen);
        final forge.deck.Deck whole = format.autoBuildDeck(withCommanders, chosen);
        if (whole != null) {
            clearToPool();
            for (final PaperCard old : new ArrayList<>(chosen)) {
                removeCommander(old);
            }
            final List<PaperCard> cmds = whole.get(DeckSection.Commander).toFlatList();
            setCommander(cmds.get(0));
            if (cmds.size() > 1 && !acceptsPartner(cmds.get(1))) {
                addSecondCommander(cmds.get(1));
            } else if (cmds.size() > 1) {
                setCommander(cmds.get(1));
            }
            int added = 0;
            for (final Map.Entry<PaperCard, Integer> e : whole.getMain()) {
                added += addAnyway(e.getKey(), e.getValue());
            }
            added += addPoolConspiracies();
            dirty = true;
            return added;
        }
        final CardPool built = format.autoBuild(pool);
        if (built == null) {
            return -1;
        }
        clearToPool();
        int added = 0;
        for (final Map.Entry<PaperCard, Integer> e : built) {
            added += addAnyway(e.getKey(), e.getValue());
        }
        added += addPoolConspiracies();
        dirty = true;
        return added;
    }

    /**
     * Las conspiraciones drafteadas, todas: es lo que hace el motor con los
     * rivales (LimitedDeckBuilder), y no ocupan sitio en la biblioteca. Menos
     * Sovereign's Realm, que prohibe las tierras basicas y te deja con cinco
     * cartas en la mano: esa cambia el mazo entero y la elige el jugador.
     */
    private int addPoolConspiracies() {
        int added = 0;
        if (format.playsConspiracies() && deck.has(DeckSection.Sideboard)) {
            for (final Map.Entry<PaperCard, Integer> e : entries(deck.get(DeckSection.Sideboard))) {
                if (isConspiracy(e.getKey()) && !"Sovereign's Realm".equals(e.getKey().getName())) {
                    added += addAnyway(e.getKey(), e.getValue());
                }
            }
        }
        return added;
    }

    // ---------------------------------------------------------------
    // COMPLETAR EL MAZO (Discord, 14-11-2026: "some sort of auto fill to an
    // uncompleted deck ... with a little human guidance")
    // ---------------------------------------------------------------
    //
    // "Generar mazo" y "Montar solo" SUSTITUYEN el mazo. Completar no quita
    // nada: lo que has puesto manda, y el motor solo rellena el hueco hasta el
    // tamanyo minimo del formato. La fuente es la misma que la de esos dos
    // botones (el generador de Commander, el constructor de limitado) y, en un
    // mazo de 60 sin comandante, el generador por colores de Forge con los
    // colores de lo que ya hay. De esa sugerencia se coge lo que no tienes,
    // primero hechizos y luego tierras, con la proporcion de tierras de la
    // sugerencia: asi un mazo a medio hacer no acaba con 30 tierras ni con 5.

    /** {@link #completeDeck}: no hay de donde sacar sugerencia (sin comandante, o sin colores). */
    public static final int COMPLETE_NO_SOURCE = -1;

    /** Las cartas que tiene que tener el principal para ser legal (el minimo). */
    public int mainTarget() {
        int min = deckFormat().getMainRange().getMinimum();
        // Dos comandantes = 98 (DeckFormat.getDeckConformanceProblem).
        if (usesCommander() && !usesSignatureSpell() && commanders().size() == 2) {
            min--;
        }
        // Completar hasta otro tamanyo que el minimo (la Quest a 60): ver completeSizes.
        if (completingTo > 0) {
            return completingTo;
        }
        return min;
    }

    /** Mientras {@link #completeDeck(int)} rellena: hasta cuantas. */
    private int completingTo = 0;

    /**
     * A que tamanyos puede "Completar" este mazo: uno solo (el minimo) o, en la
     * QUEST sin comandante, 40 o 60 a elegir (Discord, 15-11-2026: <i>"the
     * opponents always have 60 cards, and ... having 20 fewer cards gives you
     * an advantage"</i>). Forge deja jugarla con 40 ({@code DeckFormat.QuestDeck})
     * y eso no se toca; lo que se pregunta es hasta donde rellenar.
     */
    public int[] completeSizes() {
        final int min = mainTarget();
        if (!usesCommander() && deckFormat() == forge.deck.DeckFormat.QuestDeck && min < 60) {
            return new int[] {min, 60};
        }
        return new int[] {min};
    }

    /** {@link #completeDeck()} hasta {@code size} cartas (uno de {@link #completeSizes}). */
    public int completeDeck(final int size) {
        completingTo = size;
        try {
            return completeDeck();
        } finally {
            completingTo = 0;
        }
    }

    /** Si este editor ofrece "Completar": hay de donde sacar una sugerencia. */
    public boolean canComplete() {
        if (format.poolInSideboard()) {
            // En Commander Draft hace falta el comandante: es quien manda.
            return canAutoBuild() && (!usesCommander() || mainCommander() != null);
        }
        if (usesCommander()) {
            return mainCommander() != null;
        }
        return deckFormat().getMainRange().getMinimum() > 0;
    }

    /**
     * Rellena el principal hasta {@link #mainTarget} sin quitar nada.
     *
     * @return cuantas ha metido (0 si ya estaba completo), {@link #COMPLETE_NO_SOURCE}
     *         si no hay de donde sugerir, o {@link #GENERATOR_FAILED}
     */
    public int completeDeck() {
        final int need = mainTarget() - mainCount();
        if (need <= 0) {
            return 0;
        }
        final CardPool suggestion;
        if (format.poolInSideboard()) {
            if (!canComplete()) {
                return COMPLETE_NO_SOURCE;
            }
            suggestion = limitedSuggestion();
        } else if (usesCommander()) {
            final PaperCard head = mainCommander();
            if (head == null) {
                return COMPLETE_NO_SOURCE;
            }
            final Deck generated = generatedForCommander(head);
            suggestion = generated == null ? null : generated.getMain();
        } else {
            return completeAroundKeyCards(need);
        }
        if (suggestion == null || suggestion.isEmpty()) {
            return GENERATOR_FAILED;
        }
        return fillFrom(suggestion, need);
    }

    /**
     * Sin comandante: ALREDEDOR DE TUS CARTAS (Discord, 14-11-2026, en la
     * Quest: <i>"suggest a card and have you recommend other cards that could
     * complement it"</i>). Primero el generador por sinergia de Forge
     * ({@code DeckgenUtil.buildLDACardGenDeck}: las cartas que salen junto a
     * esa en mazos de verdad, con un arquetipo al azar cada vez), empezando
     * por la carta de la que mas copias has puesto; y lo que falte, por
     * colores. Lo que no tienes, en una coleccion con "Mis cartas", no entra.
     */
    private int completeAroundKeyCards(final int need) {
        int added = 0;
        final CardPool around = keyCardSuggestion();
        if (around != null && !around.isEmpty()) {
            added += fillFrom(around, need);
        }
        if (added < need) {
            final List<String> colours = mainColours();
            if (colours.isEmpty()) {
                return added > 0 ? added : COMPLETE_NO_SOURCE;
            }
            final CardPool byColour = colourSuggestion(colours);
            if (byColour != null) {
                added += fillFrom(byColour, need - added);
            } else if (added == 0) {
                return GENERATOR_FAILED;
            }
        }
        return added;
    }

    /** El mazo que monta Forge alrededor de la primera de tus cartas que sale en sus tablas. */
    private CardPool keyCardSuggestion() {
        final List<Map.Entry<PaperCard, Integer>> keys = new ArrayList<>();
        for (final Map.Entry<PaperCard, Integer> e : entries(deck.getMain())) {
            if (e.getKey().getRules() != null && !e.getKey().getRules().getType().isLand()) {
                keys.add(e);
            }
        }
        // La que mas copias tiene manda (la que has elegido a proposito).
        keys.sort((a, b) -> Integer.compare(b.getValue(), a.getValue()));
        final java.util.Map<String, java.util.Map<String, List<List<org.apache.commons.lang3.tuple.Pair<String, Double>>>>> lda =
                forge.deck.CardArchetypeLDAGenerator.ldaPools;
        for (final Map.Entry<PaperCard, Integer> k : keys) {
            final String name = k.getKey().getName();
            for (final String f : new ArrayList<>(lda.keySet())) {
                final java.util.Map<String, ?> table = lda.get(f);
                if (table == null || !table.containsKey(name)) {
                    continue;
                }
                final forge.game.GameFormat gf = forge.model.FModel.getFormats().get(f);
                if (gf == null) {
                    continue;
                }
                try {
                    final Deck built = forge.deck.DeckgenUtil.buildLDACardGenDeck(k.getKey(), gf, false);
                    if (built != null && !built.getMain().isEmpty()) {
                        return built.getMain();
                    }
                } catch (final RuntimeException e) {
                    System.err.println("[completar] " + name + " en " + f + ": " + e);
                }
            }
        }
        return null;
    }

    /** El mazo que montaria "Montar solo" con el pool entero, sin tocar el editor. */
    private CardPool limitedSuggestion() {
        final List<PaperCard> pool = new ArrayList<>();
        for (final CardPool section : new CardPool[] {deck.get(DeckSection.Sideboard), deck.getMain()}) {
            if (section == null) {
                continue;
            }
            for (final Map.Entry<PaperCard, Integer> e : section) {
                if (freeHere(e.getKey())) {
                    continue;
                }
                for (int i = 0; i < e.getValue(); i++) {
                    pool.add(e.getKey());
                }
            }
        }
        final List<PaperCard> chosen = commanders();
        if (!chosen.isEmpty()) {
            final List<PaperCard> withCommanders = new ArrayList<>(pool);
            withCommanders.addAll(chosen);
            final forge.deck.Deck whole = format.autoBuildDeck(withCommanders, chosen);
            if (whole != null) {
                return whole.getMain();
            }
        }
        return format.autoBuild(pool);
    }

    /** Los colores de lo que ya hay en el principal, por su nombre largo ("white"...). */
    private List<String> mainColours() {
        byte mask = 0;
        for (final Map.Entry<PaperCard, Integer> e : deck.getMain()) {
            if (e.getKey().getRules() != null) {
                mask |= e.getKey().getRules().getColor().getColor();
            }
        }
        final List<String> out = new ArrayList<>();
        for (final byte c : forge.card.MagicColor.WUBRG) {
            if ((mask & c) != 0) {
                out.add(forge.card.MagicColor.toLongString(c));
            }
        }
        return out;
    }

    /** Un mazo de 60 de esos colores, del generador de Forge, solo con lo que cabe aqui. */
    private CardPool colourSuggestion(final List<String> colours) {
        final forge.card.CardDb db = forge.StaticData.instance().getCommonCards();
        // Y en una coleccion con "Mis cartas", solo lo que tienes: si no, el
        // generador elegiria cartas que luego no entran y el mazo se quedaria corto.
        final boolean onlyOwned = format.allowsMissing() && !format.showsAllCards();
        final java.util.function.Predicate<PaperCard> fits = c -> rejectionReason(c) == null
                && (!onlyOwned || ownedRoom(c) > 0);
        final DeckFormat df = DeckFormat.Constructed;
        try {
            final forge.deck.generation.DeckGeneratorBase gen;
            if (colours.size() == 1) {
                gen = new forge.deck.generation.DeckGeneratorMonoColor(db, df, fits, colours.get(0));
            } else if (colours.size() == 2) {
                gen = new forge.deck.generation.DeckGenerator2Color(db, df, fits, colours.get(0), colours.get(1));
            } else if (colours.size() == 3) {
                gen = new forge.deck.generation.DeckGenerator3Color(db, df, fits,
                        colours.get(0), colours.get(1), colours.get(2));
            } else {
                gen = new forge.deck.generation.DeckGenerator5Color(db, df, fits);
            }
            return gen.getDeck(Math.max(60, mainTarget()), false);
        } catch (final RuntimeException e) {
            System.err.println("[completar] el generador por colores ha fallado: " + e);
            return null;
        }
    }

    /**
     * Mete de la sugerencia lo que falta: primero hechizos, luego tierras,
     * con la proporcion de tierras de la sugerencia. Nada que no quepa
     * ({@link #rejectionReason}, {@link #roomFor}) ni, en una coleccion con
     * "Mis cartas", que no tengas.
     */
    private int fillFrom(final CardPool suggestion, final int need) {
        final boolean onlyOwned = format.allowsMissing() && !format.showsAllCards();
        final List<Map.Entry<PaperCard, Integer>> spells = new ArrayList<>();
        final List<Map.Entry<PaperCard, Integer>> lands = new ArrayList<>();
        int suggestedLands = 0;
        for (final Map.Entry<PaperCard, Integer> e : entries(suggestion)) {
            final boolean land = e.getKey().getRules() != null && e.getKey().getRules().getType().isLand();
            if (land) {
                suggestedLands += e.getValue();
                // Las que no son basicas, antes: las basicas rellenan al final.
                if (e.getKey().getRules().getType().isBasicLand()) {
                    lands.add(e);
                } else {
                    lands.add(0, e);
                }
            } else {
                spells.add(e);
            }
        }
        int currentLands = 0;
        for (final Map.Entry<PaperCard, Integer> e : deck.getMain()) {
            if (e.getKey().getRules() != null && e.getKey().getRules().getType().isLand()) {
                currentLands += e.getValue();
            }
        }
        final int total = Math.max(1, suggestion.countAll());
        final int wantedLands = Math.round((float) suggestedLands * mainTarget() / total);
        final int landsToAdd = Math.max(0, Math.min(need, wantedLands - currentLands));

        int added = addSome(spells, need - landsToAdd, onlyOwned);
        added += addSome(lands, need - added, onlyOwned);
        // Si faltaban hechizos que meter, el hueco lo tapan tierras, y al reves.
        if (added < need) {
            added += addSome(spells, need - added, onlyOwned);
        }
        if (added > 0) {
            dirty = true;
        }
        return added;
    }

    private int addSome(final List<Map.Entry<PaperCard, Integer>> from, final int wanted, final boolean onlyOwned) {
        int added = 0;
        for (final Map.Entry<PaperCard, Integer> e : from) {
            if (added >= wanted) {
                break;
            }
            final PaperCard c = e.getKey();
            if (rejectionReason(c) != null) {
                continue;
            }
            int n = Math.min(e.getValue(), roomFor(c));
            if (onlyOwned) {
                n = Math.min(n, ownedRoom(c));
            }
            n = Math.min(n, wanted - added);
            if (n > 0) {
                added += addAnyway(c, n);
            }
        }
        return added;
    }

    /**
     * Lo que ENTRA en el mazo sale de la banda, cuando la banda es el pozo.
     *
     * <p>Solo en limitado ({@link DeckContext#poolInSideboard}). Ahí el pool es
     * una sola pila repartida entre las dos zonas, y si el mazo crece sin que
     * la banda mengue, el pool <b>crece solo</b>: la próxima vez que se abra el
     * editor habrá más cartas de las que salieron de los sobres.
     *
     * <p>Se quita lo que HAYA, nunca más: las tierras básicas del catálogo no
     * están en la banda (no salieron de ningún sobre) y ahí esto no hace nada,
     * que es justo lo correcto.
     *
     * <p>Y las básicas NO se sacan nunca, aunque haya una igual en la banda:
     * {@link #backToPool} no las devuelve, así que una básica de sobre con la
     * misma impresión que la del catálogo entraba en el mazo y al quitarla (o
     * al volver a pulsar "Montar solo") desaparecía del evento. Las del mazo
     * son siempre del catálogo; las de los sobres se quedan en la banda.
     */
    private void takeFromPool(final PaperCard card, final int amount) {
        if (card == null || amount <= 0 || !format.poolInSideboard()) {
            return;
        }
        if (freeHere(card)) {
            return;
        }
        final CardPool side = deck.get(DeckSection.Sideboard);
        if (side == null) {
            return;
        }
        final int there = side.count(card);
        int left = amount;
        if (there > 0) {
            side.remove(card, Math.min(left, there));
            left -= Math.min(left, there);
        }
        // Y si de ESA impresion no queda, sale otra de la misma carta. El techo
        // ({@link #roomFor}) cuenta por nombre, asi que con una Elenda de cada
        // arte el catalogo deja meter dos de la misma; sacando solo la exacta
        // la segunda no salia de ningun sitio, y al quitarla volvia a la banda
        // como carta NUEVA: el pool crecia una cada vez (itch.io, 27-10-2026,
        // "giving you two free cards. You can seemingly repeat this").
        if (left > 0) {
            final String key = normalized(card.getName());
            final List<PaperCard> others = new ArrayList<>();
            for (final Map.Entry<PaperCard, Integer> e : side) {
                if (normalized(e.getKey().getName()).equals(key)) {
                    others.add(e.getKey());
                }
            }
            for (final PaperCard other : others) {
                final int n = Math.min(left, side.count(other));
                side.remove(other, n);
                left -= n;
                if (left <= 0) {
                    break;
                }
            }
        }
    }

    /**
     * Y lo que SALE del mazo vuelve a la banda, por lo mismo.
     *
     * <p>Sin esto, quitar una carta del mazo de un sellado <b>la borra del
     * evento</b>: no vuelve al catálogo, no se puede volver a meter, y el pool
     * se queda con una carta menos para siempre. Sin ningún error.
     *
     * <p>Las básicas <b>no</b> vuelven: las pone {@code SealedDeckBuilder} al
     * montar el mazo y nunca estuvieron en el pool. Devolverlas lo iría
     * inflando con tierras a cada edición.
     */
    private void backToPool(final PaperCard card, final int amount) {
        if (card == null || amount <= 0 || !format.poolInSideboard()) {
            return;
        }
        if (freeHere(card)) {
            return;
        }
        deck.getOrCreate(DeckSection.Sideboard).add(card, amount);
    }

    /**
     * Nombra un comandante.
     *
     * <p>Devuelve false si esa carta no puede serlo en este formato — lo decide
     * {@code DeckFormat.isLegalCommander}, que ya sabe que Oathbreaker quiere un
     * planeswalker y Brawl un legendario del formato.
     *
     * <p>La carta se saca del mazo principal si estaba: el comandante vive en su
     * propia zona y contarlo dos veces haria que el mazo nunca fuera legal.
     */
    /**
     * En la Quest, el ARTE que entra por importar es uno que TIENES (Discord,
     * 16-10-2026: "some of them came with alt art that I don't own yet and I
     * can't change it ... You can get an alt art by just importing the deck").
     * La lista trae una impresion concreta, y se metia tal cual: un showcase
     * que no has abierto, gratis, y encima sin poder cambiarlo por el tuyo.
     * Ahora: si tienes la carta, con un arte tuyo; si no la tienes, con su arte
     * de siempre, como al anyadirla a mano con "Todas las cartas". Y lo mismo en
     * todo lo que tenga coleccion (Liga, Planar Conquest, draft): el arte se gana
     * igual. Con todas las cartas a tu alcance no cambia nada. Y no se hace al
     * guardar: desharia los artes pagados con creditos ({@code NeoQuestArt}).
     */
    private PaperCard ownedArt(final PaperCard card) {
        if (card == null || !format.allowsMissing() && format.owned(card) == Integer.MAX_VALUE) {
            return card;
        }
        final List<PaperCard> mine = format.printingsOf(card);
        if (mine == null || mine.contains(card)) {
            return card;
        }
        if (!mine.isEmpty()) {
            return mine.get(0);
        }
        if (!format.allowsMissing()) {
            return card;
        }
        final PaperCard plain = FModel.getMagicDb().getCommonCards().getCard(card.getName());
        return plain == null ? card : plain;
    }

    /** El enlace del que se importo el mazo ({@link DeckSource}), o null. */
    public String source() {
        return DeckSource.of(deck);
    }

    public void setSource(final String url) {
        if (DeckSource.set(deck, url)) {
            dirty = true;
        }
    }

    /**
     * Vacia el principal y la zona de mando para volver a traer el mazo de su
     * enlace ({@link DeckSource}). El banquillo se queda: la importacion por
     * enlace no lo trae (solo el companero, que se vuelve a poner).
     */
    public void clearForUpdate() {
        artSwaps.clear();
        deck.getMain().clear();
        for (final PaperCard c : new ArrayList<>(commanders())) {
            removeCommander(c);
        }
        dirty = true;
    }

    /** Si el mazo lleva reglas de la casa ({@link HouseRules}). */
    public boolean isHouseRules() {
        return format.allowsHouseRules() && HouseRules.isOn(deck);
    }

    public void setHouseRules(final boolean on) {
        if (format.allowsHouseRules() && on != HouseRules.isOn(deck)) {
            HouseRules.set(deck, on);
            dirty = true;
        }
    }

    /**
     * "Anyadir como segundo comandante": con reglas de la casa, una segunda
     * carta en la zona de mando aunque no sean companeros (el reto "todos tienen
     * Partner", Discord 23-10-2026). Solo si ya hay UNO y esta no podria entrar
     * de pareja por las buenas (entonces lo hace {@link #setCommander}).
     */
    public boolean canAddSecondCommander(final PaperCard card) {
        if (card == null || !isHouseRules() || !usesCommander() || usesSignatureSpell()) {
            return false;
        }
        final List<PaperCard> now = commanders();
        return now.size() == 1 && !now.get(0).getName().equals(card.getName())
                && deckFormat().isLegalCommander(card.getRules()) && !acceptsPartner(card);
    }

    public boolean addSecondCommander(final PaperCard picked) {
        final PaperCard card = ownedArt(picked);
        if (!canAddSecondCommander(card) || (!format.allowsMissing() && ownedCap(card) <= 0)) {
            return false;
        }
        mainToPool(card);
        fromPool(card);
        deck.getOrCreate(DeckSection.Commander).add(card, 1);
        dirty = true;
        return true;
    }

    /**
     * Quita del mazo todas las copias de la que pasa a ser comandante. En draft y
     * sellado las que sobran VUELVEN a tus cartas: alli puedes tener dos, y la
     * segunda se perdia del todo (el pool es el banquillo, no hay otra lista).
     */
    private void mainToPool(final PaperCard card) {
        final int had = deck.getMain().count(card);
        if (had > 0) {
            deck.getMain().remove(card, had);
            backToPool(card, had);
        }
    }

    /**
     * En limitado ({@link DeckContext#poolInSideboard}) el pool es la banda, y
     * el comandante SALE de ella al ponerlo y VUELVE al quitarlo, como en el
     * editor de Commander Draft de Forge ({@code CEditorCommanderDraftLimited}).
     * Si no, la misma carta contaba dos veces: en la zona de mando y en el pool.
     * Los comandantes gratis no estan en la banda: no se toca nada.
     */
    private void fromPool(final PaperCard card) {
        if (format.poolInSideboard() && deck.has(DeckSection.Sideboard)
                && deck.get(DeckSection.Sideboard).count(card) > 0) {
            deck.get(DeckSection.Sideboard).remove(card, 1);
        }
    }

    private void backToPool(final PaperCard card) {
        if (format.poolInSideboard() && ownedCap(card) != Integer.MAX_VALUE
                && !format.isFreeCommander(card)) {
            deck.getOrCreate(DeckSection.Sideboard).add(card, 1);
        }
    }

    public boolean setCommander(final PaperCard picked) {
        final PaperCard card = ownedArt(picked);
        // Primero: que el formato TENGA zona de mando.
        //
        // El motor no contesta eso. {@code isLegalCommander} responde a otra
        // pregunta — "puede esta carta ser comandante" — y para Estandar cae al
        // caso general y dice que si a cualquier legendaria, porque a nadie se
        // le ocurre preguntarselo ahi. La pantalla no ensenya el boton, pero
        // por aqui se entra tambien al pegar una lista: una decklist de
        // Commander pegada en un mazo de Estandar le colaba el comandante, y de
        // ahi salia un .dck de construido con zona de mando dentro.
        if (card == null || !usesCommander()) {
            return false;
        }
        // Oathbreaker tiene DOS huecos en la misma zona. isLegalCommander solo
        // contesta por el primero (para ese formato es canBeOathbreaker, o sea
        // planeswalkers), asi que sin esta segunda puerta el hechizo insignia
        // no habia forma de ponerlo: ni desde el catalogo ni pegando una lista.
        // El mazo se quedaba en "is missing a signature spell" para siempre.
        final boolean spell = isSignatureSpell(card);
        if (!spell && !deckFormat().isLegalCommander(card.getRules())) {
            return false;
        }
        // Y tienes que TENERLO. Por el catalogo no puede colarse — solo ensenya
        // lo tuyo — pero por la importacion de una lista si, y un mazo con un
        // comandante que no tienes no se puede jugar. Salvo en la Quest, donde
        // entra como cualquier otra carta que te falta (la lista de deseos): lo
        // cuenta missingOf y lo impide jugar NeoQuest.problemWith. Si no, al
        // importar una lista con "Mis cartas" se perdia el comandante.
        if (!format.allowsMissing() && ownedCap(card) <= 0) {
            return false;
        }
        mainToPool(card);
        // Y si era el companero, deja de serlo: la misma carta en el banquillo
        // y en la zona de mando son dos copias, y en singleton el mazo no vale.
        final PaperCard companion = companion();
        if (companion != null && normalized(companion.getName()).equals(normalized(card.getName()))) {
            removeCompanion();
        }
        final CardPool pool = deck.getOrCreate(DeckSection.Commander);
        if (usesSignatureSpell()) {
            // Aqui NO se vacia la zona: se sustituye la carta DEL MISMO HUECO.
            // Vaciarla (que es lo que hace la rama de abajo) borraria el
            // planeswalker al elegir el hechizo, y al reves. Es lo mismo que
            // hace la GUI vieja en CEditorConstructed.onAddItems: compara
            // canBeOathbreaker() de la nueva con el de la que ya esta.
            final PaperCard previous = spell ? deck.getSignatureSpell() : deck.getOathbreaker();
            if (previous != null) {
                pool.remove(previous, pool.count(previous));
            }
        } else if (!pool.isEmpty() && !acceptsPartner(card)) {
            // Un comandante nuevo sustituye al anterior salvo que sean
            // companeros; de las parejas ya sabe el motor, asi que se deja
            // anyadir un segundo solo si el mazo sigue siendo conforme con los
            // dos.
            for (final PaperCard old : pool.toFlatList()) {
                backToPool(old);
            }
            pool.clear();
        }
        fromPool(card);
        pool.add(card, 1);
        dirty = true;
        return true;
    }

    /**
     * Las cartas del mazo que ya NO caben.
     *
     * <p>Pasa al cambiar de comandante: el mazo estaba bien y de repente medio
     * mazo se sale de la identidad de color. El motor lo diria al guardar en una
     * sola linea; poder ensenyar la lista y ofrecer quitarlas es la diferencia
     * entre un aviso y una solucion.
     */
    public List<PaperCard> illegalCards() {
        final List<PaperCard> out = new ArrayList<>();
        final java.util.Set<String> seen = new java.util.HashSet<>();
        final Predicate<PaperCard> identity = identityFilter();
        final GameFormat pool = format.poolFormat();

        // 1. El principal: todo lo que puede estar mal, y en el orden en que el
        //    jugador ve su mazo.
        for (final Map.Entry<PaperCard, Integer> e : deck.getMain()) {
            final PaperCard card = e.getKey();
            if (!seen.add(normalized(card.getName()))) {
                continue;
            }
            if (!inCardPool(card)
                    || (pool != null && !pool.getFilterRules().test(card))
                    || (identity != null && !identity.test(card))
                    || overCopies(card) || overOwned(card)) {
                out.add(card);
            }
        }

        // 2. Y el banquillo, pero SOLO por el limite de copias del formato.
        //
        //    Que ahi haya copias de mas deja el mazo injugable — el motor las
        //    suma — y sin mirarlo el jugador se quedaba encerrado: las copias
        //    que sobran estan en una zona que ninguna pantalla ensenya.
        final CardPool side = deck.get(DeckSection.Sideboard);
        if (side != null) {
            for (final Map.Entry<PaperCard, Integer> e : side) {
                final PaperCard card = e.getKey();
                if (!seen.add(normalized(card.getName()))) {
                    continue;
                }
                // Y el companero, ademas, como una carta del mazo: el motor
                // juzga el banquillo por identidad y por el pozo. Ponerlo antes
                // que el comandante y elegir luego uno de otro color dejaba el
                // mazo sin guardar y sin nada marcado (27-09-2026).
                final boolean badCompanion = isCompanionCard(card) && usesCompanion()
                        && (!inCardPool(card) || (pool != null && !pool.getFilterRules().test(card))
                                || (identity != null && !identity.test(card)));
                if (overCopies(card) || badCompanion) {
                    out.add(card);
                }
            }
        }
        return out;
    }

    /**
     * Se pasa del limite de copias del formato.
     *
     * <p>Se mide como lo mide el motor: <b>todas las zonas</b>. Cuatro Rayos en
     * el principal y dos en el banquillo son seis Rayos para
     * {@code getDeckConformanceProblem}, y el mazo no se puede jugar.
     */
    private boolean overCopies(final PaperCard card) {
        final int max = deckFormat().getMaxCardCopies(card);
        return max != Integer.MAX_VALUE && countOf(card) > max;
    }

    /**
     * Lleva mas copias de las que TIENES.
     *
     * <p>Este techo no es una regla de Magic — es el de la aventura y el del
     * draft — y por eso se mide <b>solo sobre el mazo principal</b>, que es lo
     * que el jugador pone. El banquillo de un mazo montado por el motor al
     * acabar un draft trae los ultimos picks de cada sobre, <b>que casi nunca
     * son tuyos</b>: contarlos aqui marcaba veinte cartas que nadie ha puesto e
     * impedia guardar un mazo perfectamente legal.
     */
    private boolean overOwned(final PaperCard card) {
        // En la Quest lo que no tienes no es ilegal: es la lista de deseos, y
        // se guarda (ver DeckContext.allowsMissing).
        if (format.allowsMissing()) {
            return false;
        }
        final int have = format.owned(card);
        return have != Integer.MAX_VALUE && countInMain(card) > have;
    }

    /** Copias de esa carta (por nombre) en el mazo principal. */
    private int countInMain(final PaperCard card) {
        final String key = normalized(card.getName());
        int sum = 0;
        for (final Map.Entry<PaperCard, Integer> e : deck.getMain()) {
            if (normalized(e.getKey().getName()).equals(key)) {
                sum += e.getValue();
            }
        }
        if (goesToConspiracies(card) && deck.has(DeckSection.Conspiracy)) {
            for (final Map.Entry<PaperCard, Integer> e : deck.get(DeckSection.Conspiracy)) {
                if (normalized(e.getKey().getName()).equals(key)) {
                    sum += e.getValue();
                }
            }
        }
        return sum;
    }

    /**
     * Lo que impide GUARDAR el mazo, o null si se puede guardar.
     *
     * <p>Hay dos clases muy distintas de "mazo no legal", y tratarlas igual seria
     * un error:
     *
     * <ul>
     *   <li><b>Incompleto</b> — le faltan cartas para llegar a 100. Eso es un
     *       trabajo a medias, no una trampa: se guarda sin rechistar, porque
     *       perder cuarenta cartas ya elegidas por salir de la pantalla seria
     *       mucho peor que guardar algo que todavia no se puede jugar.</li>
     *   <li><b>Ilegal</b> — lleva cartas prohibidas, fuera de la identidad de
     *       color del comandante, o mas copias de las permitidas. Eso si se
     *       bloquea: es lo que nunca deberia llegar a una partida.</li>
     * </ul>
     *
     * <p>Jugarlo es otra cosa: para eso hace falta {@link #problem()} a null.
     *
     * <p><b>Con reglas de la casa no se bloquea nada</b>: saltarse las reglas
     * es justo lo que el jugador ha pedido. Si no, la marca no se podia guardar
     * en el unico mazo que la necesita (Discord, 04-11-2026: un mazo de Brawl
     * tras pasar Forge a 100 cartas, con el boton de Guardar apagado).
     */
    public String blockingProblem() {
        if (isHouseRules()) {
            return null;
        }
        final List<PaperCard> bad = illegalCards();
        if (bad.isEmpty()) {
            return null;
        }
        final StringBuilder sb = new StringBuilder();
        sb.append(bad.size() == 1
                ? forge.neo.NeoText.get("deck.illegal.one")
                : forge.neo.NeoText.get("deck.illegal.many", bad.size()));
        final int shown = Math.min(10, bad.size());
        for (int i = 0; i < shown; i++) {
            sb.append(System.lineSeparator()).append("  ").append(bad.get(i).getName());
        }
        if (bad.size() > shown) {
            sb.append(System.lineSeparator())
              .append("  ").append(forge.neo.NeoText.get("list.more", bad.size() - shown));
        }
        return sb.toString();
    }

    /** Si el mazo se puede jugar tal cual (legal y completo). */
    public boolean isPlayable() {
        return problem() == null;
    }

    /**
     * Quita del mazo todo lo que ya no cabe.
     *
     * <p>De las que solo se pasan de copias se quitan las sobrantes, no la carta
     * entera: llevar cinco Rayos en Estandar es un error de cantidad, no de
     * eleccion.
     *
     * @return cuantas copias se han quitado en total
     */
    public int removeIllegal() {
        int removed = 0;
        final DeckFormat df = deckFormat();
        final Predicate<PaperCard> id = identityFilter();
        for (final PaperCard card : illegalCards()) {
            if (!inCardPool(card) || (id != null && !id.test(card))) {
                // Prohibida o fuera de la identidad de color: fuera entera.
                removed += dropCopies(card, countOf(card));
                continue;
            }
            // Los dos techos se arreglan por separado porque no se miden sobre
            // lo mismo. Primero el de la coleccion, que es del PRINCIPAL — ahi
            // hay que quitar del principal, es donde sobran.
            final int have = format.owned(card);
            if (have != Integer.MAX_VALUE && !format.allowsMissing()) {
                removed += dropFromMain(card, Math.max(0, countInMain(card) - have));
            }
            // Y luego el del formato, que cuenta todo: ahi se empieza por el
            // banquillo, que es lo que el jugador no ve.
            final int max = df.getMaxCardCopies(card);
            if (max != Integer.MAX_VALUE) {
                removed += dropCopies(card, Math.max(0, countOf(card) - max));
            }
        }
        return removed;
    }

    /**
     * Quita N copias de esa carta, <b>del banquillo primero</b>.
     *
     * <p>El orden importa y no es cosmetico: el banquillo no se ve en ninguna
     * pantalla y en un duelo de la aventura no se usa nunca (cada duelo es UNA
     * partida). Quitando del principal se le vaciaria al jugador la parte que
     * si esta mirando para dejar intacta la que no puede ni abrir.
     *
     * <p>Se quita por NOMBRE, porque por nombre es como se ha contado de mas:
     * las copias sobrantes pueden ser de otra impresion.
     */
    /**
     * Quita N copias de esa carta, por nombre y solo del mazo principal.
     *
     * <p>En limitado vuelven a la banda, igual que con {@link #remove}: esto
     * saca del principal cartas de las que hay más copias de las que tienes, y
     * esas copias <b>existen</b> - están de más en el mazo, no de más en el
     * mundo.
     */
    private int dropFromMain(final PaperCard card, final int amount) {
        final int gone = drop(card, amount, new DeckSection[] {DeckSection.Main});
        backToPool(card, gone);
        return gone;
    }

    /**
     * Quita N copias de donde sea.
     *
     * <p>Estas <b>no</b> vuelven al pozo, y es la diferencia con
     * {@link #dropFromMain}: aquí se quitan copias que se pasan del límite del
     * formato o cartas prohibidas, o sea copias que no deberían existir.
     * Devolverlas a la banda sería deshacer la limpieza que acaba de pedir el
     * jugador.
     */
    private int dropCopies(final PaperCard card, final int amount) {
        return drop(card, amount, new DeckSection[] {DeckSection.Sideboard, DeckSection.Main});
    }

    /** Quita N copias por NOMBRE, recorriendo las zonas en el orden que se le diga. */
    private int drop(final PaperCard card, final int amount, final DeckSection[] order) {
        if (card == null || amount <= 0) {
            return 0;
        }
        final String key = normalized(card.getName());
        int left = amount;
        for (final DeckSection where : order) {
            final CardPool pool = deck.get(where);
            if (pool == null || left <= 0) {
                continue;
            }
            // La lista se copia antes de tocar nada: quitar mientras se recorre
            // el pool lo revienta.
            final List<Map.Entry<PaperCard, Integer>> entries = new ArrayList<>();
            for (final Map.Entry<PaperCard, Integer> e : pool) {
                if (normalized(e.getKey().getName()).equals(key)) {
                    entries.add(Map.entry(e.getKey(), e.getValue()));
                }
            }
            for (final Map.Entry<PaperCard, Integer> e : entries) {
                if (left <= 0) {
                    break;
                }
                final int take = Math.min(left, e.getValue());
                pool.remove(e.getKey(), take);
                left -= take;
                dirty = true;
            }
        }
        return amount - left;
    }

    /** Si el comandante actual admite a este de companyero (regla del motor). */
    private boolean acceptsPartner(final PaperCard candidate) {
        final List<PaperCard> current = deck.getCommanders();
        if (current.size() != 1) {
            return false;
        }
        return format.canPartner(deck, current.get(0), candidate);
    }

    public void removeCommander(final PaperCard card) {
        if (card == null) {
            return;
        }
        if (commanderPool().count(card) > 0) {
            commanderPool().remove(card, 1);
            backToPool(card);
        }
        dirty = true;
    }

    // ---------------------------------------------------------------
    // Companero (la palabra clave Companion)

    /**
     * Si esta carta tiene la palabra clave <i>Companion</i> (Lurrus, Yorion,
     * Kaheera...).
     *
     * <p>Se mira el renglon {@code K:Companion:} del script, que es el mismo
     * que lee el motor. Con {@code startsWith} y los dos puntos: hay otra
     * palabra clave que contiene la palabra, <i>Doctor's companion</i>, y esa
     * es de parejas de comandantes, no de esto.
     */
    public static boolean isCompanionCard(final PaperCard card) {
        if (card == null || card.getRules() == null) {
            return false;
        }
        for (final String k : card.getRules().getMainPart().getKeywords()) {
            if (k.startsWith("Companion:")) {
                return true;
            }
        }
        return false;
    }

    /**
     * Si este mazo puede llevar companero.
     *
     * <p>El companero vive <b>en el banquillo</b>: es donde lo busca el motor
     * al empezar la partida ({@code Match} llama a
     * {@code Player.assignCompanion} si el mazo trae banquillo), comprueba la
     * condicion y deja elegirlo. Asi que basta con que el formato admita
     * banquillo. En limitado no: ahi el banquillo es el pool entero, y el motor
     * ya ofrece solo cualquier companero que haya en el si el mazo cumple.
     *
     * <p>Hasta el 27-09-2026 no habia forma de ponerlo (informe de itch.io:
     * Lurrus pegado en una lista salia como "no se pudo hacer comandante").
     */
    public boolean usesCompanion() {
        if (format.poolInSideboard()) {
            return false;
        }
        final org.apache.commons.lang3.Range<Integer> side = deckFormat().getSideRange();
        return side != null && side.getMaximum() > 0;
    }

    /**
     * El que se eligio en esta sesion. Un banquillo de verdad (15 cartas en
     * construido, los precons de la Aventura) puede traer mas de una carta con
     * la palabra clave; el motor ofrece todas las que cumplan, pero la fila
     * ensenya una y tiene que ser la que acabas de poner.
     */
    private PaperCard chosenCompanion;

    /**
     * Cuantas cartas sobran en el BANQUILLO por el limite del formato (Commander:
     * de 0 a 10), o 0. Discord, 06-10-2026: un mazo importado con un banquillo
     * grande (el "maybeboard" de Moxfield) no se podia guardar ni jugar —
     * <i>"I don't know where the sideboard is"</i> — porque ninguna pantalla lo
     * ensenya. En limitado no cuenta: alli el banquillo es el pozo.
     */
    public int sideboardOverflow() {
        if (format.poolInSideboard() || !deck.has(DeckSection.Sideboard)) {
            return 0;
        }
        final org.apache.commons.lang3.Range<Integer> range = deckFormat().getSideRange();
        if (range == null || range.getMaximum() == null) {
            return 0;
        }
        return Math.max(0, deck.get(DeckSection.Sideboard).countAll() - range.getMaximum());
    }

    /**
     * Las cartas del BANQUILLO, sin el companero (tiene su fila), ordenadas por
     * nombre; vacio en limitado, donde el banquillo es el pozo y ya se ve en el
     * catalogo. Ana, 06-10-2026: "no es normal que se anyadan cosas al
     * banquillo y no se pueda consultar".
     */
    public List<Map.Entry<PaperCard, Integer>> sideboardCards() {
        final List<Map.Entry<PaperCard, Integer>> out = new ArrayList<>();
        if (format.poolInSideboard() || !deck.has(DeckSection.Sideboard)) {
            return out;
        }
        final PaperCard keep = companion();
        for (final Map.Entry<PaperCard, Integer> e : deck.get(DeckSection.Sideboard)) {
            if (!e.getKey().equals(keep)) {
                out.add(new java.util.AbstractMap.SimpleEntry<>(e.getKey(), e.getValue()));
            }
        }
        out.sort(Comparator.comparing((Map.Entry<PaperCard, Integer> e) -> sortName(e.getKey())));
        return out;
    }

    /**
     * Cambia el arte de {@code copies} copias de una carta del BANQUILLO
     * (Discord, 03-11-2026: <i>"you can change arts for the cards on the main
     * deck, but you can't do it for the sideboard cards"</i>). Lo mismo que
     * {@link #switchPrinting(PaperCard, PaperCard, int)} en el principal, y
     * como alli, si son todas se recuerda como arte preferido. El companero no
     * pasa por aqui: no sale en {@link #sideboardCards()} y lo cambia
     * {@link #switchPrinting(PaperCard, PaperCard)}.
     *
     * @return cuantas se han cambiado
     */
    public int switchSideboardPrinting(final PaperCard from, final PaperCard to, final int copies) {
        if (from == null || to == null || from.equals(to) || copies <= 0
                || format.poolInSideboard() || !deck.has(DeckSection.Sideboard)) {
            return 0;
        }
        final CardPool side = deck.get(DeckSection.Sideboard);
        final int n = Math.min(copies, side.count(from));
        if (n <= 0) {
            return 0;
        }
        side.remove(from, n);
        side.add(to, n);
        dirty = true;
        if (n == copies && side.count(from) == 0) {
            rememberArt(to);
        }
        noteArtWish(to);
        return n;
    }

    /** Cuantas copias de ESTA impresion hay en el banquillo. */
    public int copiesOfPrintingInSideboard(final PaperCard card) {
        return card == null || !deck.has(DeckSection.Sideboard) ? 0 : deck.get(DeckSection.Sideboard).count(card);
    }

    /** Quita N copias de esa carta del banquillo. */
    public void removeFromSideboard(final PaperCard card, final int amount) {
        if (card == null || amount <= 0 || format.poolInSideboard() || !deck.has(DeckSection.Sideboard)) {
            return;
        }
        final CardPool side = deck.get(DeckSection.Sideboard);
        final int had = side.count(card);
        side.remove(card, Math.min(had, amount));
        if (had > 0) {
            dirty = true;
        }
    }

    /**
     * Pasa una copia del banquillo al mazo principal. Los limites de copias
     * cuentan las dos zonas juntas ({@link #countOf}), asi que moverla no puede
     * pasarse de ninguno.
     *
     * @return true si se ha movido
     */
    public boolean moveSideboardToMain(final PaperCard card) {
        if (card == null || format.poolInSideboard() || !deck.has(DeckSection.Sideboard)
                || deck.get(DeckSection.Sideboard).count(card) <= 0) {
            return false;
        }
        deck.get(DeckSection.Sideboard).remove(card, 1);
        deck.getMain().add(card, 1);
        dirty = true;
        return true;
    }

    /** Si este mazo tiene banquillo que se pueda tocar (no en limitado, ni en la Aventura). */
    public boolean hasSideboard() {
        return !format.poolInSideboard() && format.allowsSideboard() && deckFormat().getSideRange() != null
                && (deckFormat().getSideRange().getMaximum() == null || deckFormat().getSideRange().getMaximum() > 0);
    }

    /** Pasa una copia del mazo principal al banquillo (el contrario de {@link #moveSideboardToMain}). */
    public boolean moveMainToSideboard(final PaperCard card) {
        if (card == null || !hasSideboard() || deck.getMain().count(card) <= 0) {
            return false;
        }
        deck.getMain().remove(card, 1);
        deck.getOrCreate(DeckSection.Sideboard).add(card, 1);
        dirty = true;
        return true;
    }

    /**
     * Pone una copia del catalogo directamente en el banquillo. Las reglas son
     * las de anyadir al mazo ({@link #rejectionReason}): los limites de copias
     * cuentan las dos zonas juntas.
     *
     * @return null si se ha puesto; si no, por que
     */
    public String addToSideboard(final PaperCard card) {
        if (card == null || !hasSideboard()) {
            return forge.neo.NeoText.get("reject.noCard");
        }
        final String no = rejectionReason(card);
        if (no != null) {
            return no;
        }
        deck.getOrCreate(DeckSection.Sideboard).add(card, 1);
        dirty = true;
        return null;
    }

    /**
     * <b>El banquillo de una lista pegada</b> (Discord, 14-11-2026: "I am
     * trying to add sideboard cards to my deck... they are not being added").
     * Al meter un mazo dentro del editor solo entraba el principal: lo que
     * venia bajo "Sideboard" se perdia sin decirlo. Entra como el principal en
     * {@link #addAnyway}: ENTERO, quepa o no — lo que no cabe se marca y no
     * deja guardar.
     *
     * @return cuantas ha metido (0 si este mazo no tiene banquillo)
     */
    public int addSideboardAnyway(final PaperCard imported, final int amount) {
        if (imported == null || amount <= 0 || !hasSideboard()) {
            return 0;
        }
        final PaperCard card = ownedArt(imported);
        deck.getOrCreate(DeckSection.Sideboard).add(card, amount);
        takeFromPool(card, amount);
        dirty = true;
        return amount;
    }

    /** Cuantas cartas hay en el banquillo, sin contar al companero. */
    public int sideboardWithoutCompanion() {
        if (!deck.has(DeckSection.Sideboard)) {
            return 0;
        }
        final PaperCard keep = companion();
        final CardPool side = deck.get(DeckSection.Sideboard);
        return side.countAll() - (keep == null ? 0 : side.count(keep));
    }

    /**
     * Vacia el banquillo, menos el companero si lo hay (va ahi por las reglas).
     *
     * @return cuantas cartas se han quitado
     */
    public int clearSideboard() {
        if (format.poolInSideboard() || !deck.has(DeckSection.Sideboard)) {
            return 0;
        }
        final PaperCard keep = companion();
        final CardPool side = deck.get(DeckSection.Sideboard);
        final int keepCount = keep == null ? 0 : side.count(keep);
        final int removed = side.countAll() - keepCount;
        if (removed <= 0) {
            return 0;
        }
        side.clear();
        if (keep != null) {
            side.add(keep, keepCount);
        }
        dirty = true;
        return removed;
    }

    /** El companero que lleva el mazo, o null. */
    public PaperCard companion() {
        if (!usesCompanion() || !deck.has(DeckSection.Sideboard)) {
            return null;
        }
        if (chosenCompanion != null && deck.get(DeckSection.Sideboard).count(chosenCompanion) > 0) {
            return chosenCompanion;
        }
        for (final Map.Entry<PaperCard, Integer> e : deck.get(DeckSection.Sideboard)) {
            if (isCompanionCard(e.getKey())) {
                return e.getKey();
            }
        }
        return null;
    }

    /**
     * Pone esta carta de companero, sustituyendo al que hubiera.
     *
     * <p><b>La condicion del companero no se mira aqui</b> ("todos los
     * permanentes cuestan 2 o menos"). La comprueba el motor al empezar cada
     * partida con el mazo de ese momento, y si no se cumple simplemente no lo
     * ofrece: escribirla aqui seria duplicar diez reglas del motor, y el mazo
     * cambia despues de elegirlo.
     *
     * <p>Lo que si se mira es lo de cualquier carta ({@link #rejectionReason}):
     * que la tengas, que no pase de copias y que quepa en la identidad del
     * comandante — el motor tambien juzga el banquillo con esas reglas, y un
     * companero de otro color dejaba el mazo sin poder guardarse.
     *
     * <p>Si la carta estaba en el principal, <b>se saca de ahi</b>: es el gesto
     * de "este Lurrus no va en el mazo, va fuera", y en singleton contarla dos
     * veces haria el mazo ilegal.
     *
     * @return null si se ha puesto; si no, el motivo, para ensenyarlo
     */
    public String setCompanion(final PaperCard card) {
        if (!usesCompanion() || !isCompanionCard(card)) {
            return forge.neo.NeoText.get("deck.notCompanion",
                    forge.neo.card.CardText.nameOf(card));
        }
        final CardPool side = deck.getOrCreate(DeckSection.Sideboard);
        // El de antes se quita solo si el banquillo era SOLO el: en un
        // banquillo de verdad (15 cartas) ese Yorion lo puso el jugador, y
        // borrarlo en silencio seria perderle una carta. Ahi se quedan los dos
        // y al empezar el motor pregunta cual.
        PaperCard previous = companion();
        if (previous != null && side.countAll() == 1) {
            side.remove(previous, 1);
        } else {
            previous = null;
        }
        PaperCard fromMain = null;
        final String key = normalized(card.getName());
        for (final Map.Entry<PaperCard, Integer> e : deck.getMain()) {
            if (normalized(e.getKey().getName()).equals(key)) {
                fromMain = e.getKey();
                break;
            }
        }
        if (fromMain != null) {
            deck.getMain().remove(fromMain, 1);
        }
        final String no = rejectionReason(card);
        if (no != null) {
            // Todo como estaba: un "no" no puede costarte el companero de antes.
            if (fromMain != null) {
                deck.getMain().add(fromMain, 1);
            }
            if (previous != null) {
                side.add(previous, 1);
            }
            return no;
        }
        side.add(card, 1);
        chosenCompanion = card;
        dirty = true;
        return null;
    }

    /** Quita el companero del mazo (vuelve al catalogo, no al principal). */
    public void removeCompanion() {
        final PaperCard current = companion();
        if (current == null) {
            return;
        }
        deck.get(DeckSection.Sideboard).remove(current, 1);
        dirty = true;
    }

    /** Reserva vacia compartida: {@code countOf} se llama miles de veces. */
    private static final CardPool NO_COMMANDER = new CardPool();

    private CardPool commanderPool() {
        return deck.has(DeckSection.Commander)
                ? deck.get(DeckSection.Commander) : NO_COMMANDER;
    }

    // ---------------------------------------------------------------
    // Ediciones

    /**
     * Todas las impresiones de una carta, para poder elegir el arte.
     *
     * <p>El catalogo trabaja con {@code getUniqueCards()} — una impresion por
     * carta — porque para montar un mazo da igual de que edicion sale el Sol
     * Ring. Pero una vez esta dentro si importa: es lo que se ve en la mesa.
     *
     * <p>Se ordenan por edicion, que es como se buscan ("la de Modern Horizons").
     */
    public List<PaperCard> printingsOf(final PaperCard card) {
        if (card == null) {
            return List.of();
        }
        // Quien manda es el contexto: en la aventura solo se ofrecen los artes
        // que has abierto, y fuera de ella todos. Ver DeckContext.printingsOf.
        final List<PaperCard> mine = format.printingsOf(card);
        if (mine != null) {
            // Si el arte que LLEVAS no es de los tuyos (un mazo importado antes
            // de ownedArt), va el primero: asi "Cambiar arte" se enciende y se
            // puede pasar a uno tuyo. Con uno solo se apagaba, como si ese
            // fuera el que ya llevas.
            if (!mine.isEmpty() && !mine.contains(card)) {
                final List<PaperCard> withCurrent = new ArrayList<>(mine.size() + 1);
                withCurrent.add(card);
                withCurrent.addAll(mine);
                return withCurrent;
            }
            return mine;
        }
        final List<PaperCard> all =
                new ArrayList<>(FModel.getMagicDb().getCommonCards().getAllCards(card));
        all.sort(Comparator.comparing(PaperCard::getEdition)
                .thenComparing(PaperCard::getCollectorNumber));
        return all;
    }

    /**
     * Cambia el arte de SOLO {@code copies} copias del mazo principal (Discord,
     * 06-10-2026: <i>"alt arts for the same cards, like for 9 Nazgul"</i>; y
     * Ana: 30 llanuras, 15 de un arte y 15 de otro). Las cambiadas salen como su
     * propia fila; el motor guarda el mazo por impresion, asi que se juega y se
     * guarda tal cual, y los limites de copias cuentan por NOMBRE
     * ({@link #countOf}). Si son todas, es {@link #switchPrinting} (que ademas lo
     * recuerda como arte preferido); si son unas pocas, no se recuerda: es para
     * esas copias, no para la carta.
     *
     * @return cuantas se han cambiado
     */
    public int switchPrinting(final PaperCard from, final PaperCard to, final int copies) {
        final int inMain = deck.getMain().count(from);
        if (copies >= inMain) {
            return switchPrinting(from, to);
        }
        if (from == null || to == null || from.equals(to) || copies <= 0) {
            return 0;
        }
        deck.getMain().remove(from, copies);
        deck.getMain().add(to, copies);
        dirty = true;
        noteArtWish(to);
        return copies;
    }

    /** Cuantas copias de ESTA impresion hay en el principal: si son varias, se puede cambiar solo una. */
    public int copiesOfPrintingInMain(final PaperCard card) {
        return card == null ? 0 : deck.getMain().count(card);
    }

    /**
     * Cambia el arte de una carta del mazo.
     *
     * <p>Se cambian TODAS las copias de golpe (de esta impresion): es lo que
     * quiere casi siempre. Para llevar varios artes de la misma carta esta
     * {@link #switchPrinting(PaperCard, PaperCard, int)}.
     *
     * <p>Ademas se guarda como arte preferido en las preferencias de Forge, que
     * es lo que hace que la eleccion valga tambien la proxima vez y en el resto
     * de la aplicacion. Es el mecanismo que ya usa la GUI vieja con las
     * estrellitas del catalogo.
     *
     * @return cuantas copias se han cambiado
     */
    public int switchPrinting(final PaperCard from, final PaperCard to) {
        if (from == null || to == null || from.equals(to)) {
            return 0;
        }
        int changed = 0;

        final int inMain = deck.getMain().count(from);
        if (inMain > 0) {
            deck.getMain().remove(from, inMain);
            deck.getMain().add(to, inMain);
            changed += inMain;
        }

        final CardPool cmd = commanderPool();
        final int asCommander = cmd.count(from);
        if (asCommander > 0) {
            cmd.remove(from, asCommander);
            cmd.add(to, asCommander);
            changed += asCommander;
        }

        // El companero vive en el banquillo. Solo el: el resto del banquillo
        // tiene su propio "Cambiar arte" (switchSideboardPrinting), y cambiar
        // el del principal no puede cambiarle el arte a esas copias a la vez.
        if (isCompanionCard(from) && deck.has(DeckSection.Sideboard)) {
            final CardPool side = deck.get(DeckSection.Sideboard);
            final int asCompanion = side.count(from);
            if (asCompanion > 0) {
                side.remove(from, asCompanion);
                side.add(to, asCompanion);
                changed += asCompanion;
                if (from.equals(chosenCompanion)) {
                    chosenCompanion = to;
                }
            }
        }

        if (changed > 0) {
            dirty = true;
            rememberArt(to);
            noteArtWish(to);
        }
        return changed;
    }

    // ---------------------------------------------------------------
    // Foil para todo el mazo

    /**
     * Si TODAS las cartas del mazo (principal, zona de mando y companero) son
     * foil. Con el mazo vacio, no.
     */
    public boolean isAllFoil() {
        boolean any = false;
        final CardPool side = deck.has(DeckSection.Sideboard) ? deck.get(DeckSection.Sideboard) : null;
        for (final CardPool pool : foilPools()) {
            for (final java.util.Map.Entry<PaperCard, Integer> e : pool) {
                if (pool != side || isCompanionCard(e.getKey())) {
                    any = true;
                    if (!e.getKey().isFoil()) {
                        return false;
                    }
                }
            }
        }
        return any;
    }

    /**
     * Pone (o quita) el foil a TODAS las cartas del mazo de golpe (Discord,
     * 03-10-2026: <i>"foil all cards option in your deck editing"</i>).
     *
     * <p>Las mismas reglas que el foil de una carta ({@code foilAction} en el
     * constructor): fuera de un pool cerrado, libre; en Quest, draft o sellado
     * solo las cartas cuya version foil tienes de verdad. Quitarlo, siempre.
     *
     * <p><b>No toca el arte preferido de cada carta</b>, a diferencia de
     * {@link #switchPrinting}: el foil no cambia ni la edicion ni el arte, y
     * guardar las preferencias de cien cartas solo por ponerles brillo seria
     * cambiar algo que el jugador no ha pedido (y escribir el fichero cien
     * veces).
     *
     * @return cuantas copias han cambiado
     */
    public int setAllFoil(final boolean foil) {
        int changed = 0;
        final CardPool side = deck.has(DeckSection.Sideboard) ? deck.get(DeckSection.Sideboard) : null;
        for (final CardPool pool : foilPools()) {
            final List<PaperCard> cards = new java.util.ArrayList<>();
            for (final java.util.Map.Entry<PaperCard, Integer> e : pool) {
                cards.add(e.getKey());
            }
            for (final PaperCard from : cards) {
                if (from.isFoil() == foil) {
                    continue;
                }
                // Del banquillo, solo el companero: el resto no se ve en
                // ninguna pantalla, y en un draft o un sellado es tu pool.
                if (pool == side && !isCompanionCard(from)) {
                    continue;
                }
                final PaperCard to = foil ? from.getFoiled() : from.getUnFoiled();
                if (to == null || to.equals(from)) {
                    continue;
                }
                if (foil && !canFoil(from)) {
                    continue;
                }
                final int n = pool.count(from);
                pool.remove(from, n);
                pool.add(to, n);
                changed += n;
                if (from.equals(chosenCompanion)) {
                    chosenCompanion = to;
                }
            }
        }
        if (changed > 0) {
            dirty = true;
        }
        return changed;
    }

    /**
     * Si se le puede poner el foil a esa carta: fuera de un pool cerrado,
     * siempre; en Quest, la aventura, draft o sellado, <b>solo si tienes la
     * version foil de esa impresion</b> (Ana, 03-10-2026: "solo se ponga foil
     * si tienes foil, sino no").
     *
     * <p>Se mira lo que dice el CONTEXTO, no {@link #printingsOf}: para las
     * basicas el contexto contesta null ("todas las impresiones, salen
     * gratis") y {@code printingsOf} lo traduce a las 95.000 de Forge, foil
     * incluido. Gratis es el arte, no el brillo: una basica foil tambien hay
     * que haberla abierto.
     */
    public boolean canFoil(final PaperCard card) {
        if (card == null || card.isFoil()) {
            return false;
        }
        if (!isLimited()) {
            return true;
        }
        final List<PaperCard> mine = format.printingsOf(card);
        return mine != null && mine.contains(card.getFoiled());
    }

    /** Donde se mira el foil: el principal, la zona de mando y el banquillo (por el companero). */
    private List<CardPool> foilPools() {
        final List<CardPool> out = new java.util.ArrayList<>();
        out.add(deck.getMain());
        if (deck.has(DeckSection.Commander)) {
            out.add(deck.get(DeckSection.Commander));
        }
        if (deck.has(DeckSection.Sideboard)) {
            out.add(deck.get(DeckSection.Sideboard));
        }
        return out;
    }

    // ---------------------------------------------------------------
    // El arte de todo el mazo (Reddit, 25-12-2026). Ver DeckArtSwap.

    /** Los cambios hechos en esta sesion, el ultimo arriba: para volver atras. */
    private final java.util.ArrayDeque<List<DeckArtSwap.Change>> artSwaps = new java.util.ArrayDeque<>();

    /**
     * Si se ofrece cambiar el arte de golpe: solo donde los artes son libres.
     * En la Quest, la Aventura, un draft o un sellado son los que te han salido.
     */
    public boolean canSwapAllArt() {
        return !format.isLimited() && !format.poolInSideboard() && !format.allowsMissing();
    }

    /** Que expansiones hay y cuantas cartas cambiaria cada una, con el mazo de ahora. */
    public DeckArtSwap artSwap() {
        return new DeckArtSwap(this, deck);
    }

    /**
     * Pone a cada carta su impresion de esas expansiones, si la tiene. Como
     * {@link #setAllFoil}, <b>no lo recuerda como arte preferido</b>: serian
     * cien escrituras, y cambiaria el arte de los demas mazos que hagas.
     *
     * @return cuantas copias han cambiado
     */
    public int swapAllArt(final DeckArtSwap swap, final java.util.Collection<String> codes) {
        if (!canSwapAllArt()) {
            return 0;
        }
        final List<DeckArtSwap.Change> done = applyArt(swap.changes(codes));
        if (!done.isEmpty()) {
            artSwaps.push(done);
        }
        return copiesIn(done);
    }

    /** Si hay un cambio de golpe que deshacer. */
    public boolean canUndoArtSwap() {
        return !artSwaps.isEmpty();
    }

    /** Deshace el ultimo cambio de golpe. Devuelve cuantas copias han vuelto. */
    public int undoArtSwap() {
        return artSwaps.isEmpty() ? 0 : copiesIn(applyArt(DeckArtSwap.back(artSwaps.pop())));
    }

    private List<DeckArtSwap.Change> applyArt(final List<DeckArtSwap.Change> changes) {
        final PaperCard companion = chosenCompanion;
        final List<DeckArtSwap.Change> done = DeckArtSwap.apply(deck, changes);
        for (final DeckArtSwap.Change c : done) {
            if (c.section == DeckSection.Sideboard && c.from.equals(companion)) {
                chosenCompanion = c.to;
            }
        }
        if (!done.isEmpty()) {
            dirty = true;
        }
        return done;
    }

    private static int copiesIn(final List<DeckArtSwap.Change> changes) {
        int n = 0;
        for (final DeckArtSwap.Change c : changes) {
            n += c.copies;
        }
        return n;
    }

    /** Deja esta impresion como la preferida para esa carta, en todo Forge. */
    private static void rememberArt(final PaperCard card) {
        try {
            final forge.gui.card.CardPreferences prefs =
                    forge.gui.card.CardPreferences.getPrefs(card);
            prefs.setPreferredArt(card.getEdition(), card.getArtIndex());
            forge.gui.card.CardPreferences.save();
        } catch (final RuntimeException e) {
            // Que no se recuerde el arte no puede tumbar el editor: la carta ya
            // se ha cambiado en el mazo, que es lo que el jugador pidio.
            System.err.println("[neo] no se ha podido guardar el arte preferido: " + e);
        }
    }

    // ---------------------------------------------------------------
    // Catalogo

    /**
     * Busca en TODAS las cartas de Magic.
     *
     * <p>Se busca sobre {@code getUniqueCards()} — una impresion por carta, la
     * que Forge considera mejor — y no sobre las 95.000 impresiones: al jugador
     * le da igual de que edicion sale el Sol Ring, y con las impresiones la
     * lista sale llena de duplicados.
     *
     * @param query      texto a buscar en el nombre; vacio devuelve las primeras
     * @param onlyLegal  filtrar por lo que cabe en este mazo (formato + identidad
     *                   de color del comandante)
     * @param extra      filtro adicional de la pantalla (color, tipo), o null
     * @param limit      cuantas devolver como mucho
     */
    /** Lo que se ensenya de una busqueda, y cuantas habia en total. */
    public static final class SearchResult {
        public final List<PaperCard> cards;
        public final int total;

        SearchResult(final List<PaperCard> cards, final int total) {
            this.cards = cards;
            this.total = total;
        }
    }

    /**
     * Busca, y de paso cuenta.
     *
     * <p>Una sola pasada sobre el catalogo: la pantalla necesita las dos cosas
     * (que ensenyar y cuantas hay) y recorrer 33.000 cartas dos veces por cada
     * tecla pulsada era el doble de trabajo del necesario.
     */
    public SearchResult find(final String query, final boolean onlyLegal,
                             final Predicate<PaperCard> extra, final int limit) {
        return find(query, onlyLegal, extra, limit, false);
    }

    /**
     * <b>Las basicas que se ofrecen aunque no las tengas</b>, y de que edicion
     * (la Aventura y sus <i>Landscape Sketchbook</i>, 08-10-2026). Vacio fuera
     * de ella: ver {@link DeckContext#basicLandEditions()}.
     */
    public List<forge.card.CardEdition> basicLandEditions() {
        if (basicLandSets == null) {
            final List<forge.card.CardEdition> l = format.basicLandEditions();
            basicLandSets = l == null ? List.of() : List.copyOf(l);
        }
        return basicLandSets;
    }

    /** La edicion de la que salen ahora las basicas ofrecidas; la primera de entrada. */
    public forge.card.CardEdition basicLandSet() {
        if (basicLandSet == null && !basicLandEditions().isEmpty()) {
            basicLandSet = basicLandEditions().get(0);
        }
        return basicLandSet;
    }

    /** Cambia la edicion de las basicas ofrecidas (solo una de {@link #basicLandEditions()}). */
    public void setBasicLandSet(final forge.card.CardEdition edition) {
        if (edition != null && basicLandEditions().contains(edition) && edition != basicLandSet) {
            basicLandSet = edition;
            basicIndex = null;
        }
    }

    private List<forge.card.CardEdition> basicLandSets;
    private forge.card.CardEdition basicLandSet;
    private CardIndex basicIndex;

    private static final String[] BASICS = {"Plains", "Island", "Swamp", "Mountain", "Forest"};

    /** Las cinco basicas de la edicion elegida, indexadas como el catalogo. */
    private CardIndex basicIndex() {
        if (basicIndex == null) {
            final List<PaperCard> five = new ArrayList<>();
            final forge.card.CardEdition ed = basicLandSet();
            for (final String name : BASICS) {
                final PaperCard c = ed == null ? null
                        : FModel.getMagicDb().getCommonCards().getCard(name, ed.getCode());
                if (c != null) {
                    five.add(c);
                }
            }
            basicIndex = CardIndex.of(five);
        }
        return basicIndex;
    }

    /**
     * @param searchRules buscar tambien en el texto de reglas, no solo en el
     *                    nombre y el tipo
     */
    public SearchResult find(final String query, final boolean onlyLegal,
                             final Predicate<PaperCard> extra, final int limit,
                             final boolean searchRules) {
        final String q = query == null ? "" : query.trim().toLowerCase(Locale.ROOT);
        final Predicate<PaperCard> legal = onlyLegal ? legalFilter() : null;
        // "boros", "esper", "wubrg": tambien la identidad exacta (ColorNames).
        final int colors = forge.neo.card.ColorNames.maskOf(q);

        // Con basicas ofrecidas (la Aventura), las cinco salen de la edicion
        // elegida y no de la coleccion: ni repetidas ni solo las que tengas.
        final boolean offeredBasics = !basicLandEditions().isEmpty();
        final String[] artists = CardIndex.artistsIn(q);
        final List<PaperCard> hits = new ArrayList<>();
        for (final CardIndex in : offeredBasics ? List.of(index, basicIndex()) : List.of(index)) {
            final boolean theBasics = in != index;
            for (int i = 0; i < in.size(); i++) {
                // El filtro mas barato primero: descarta casi todo sin tocar reglas
                // ni reservar memoria.
                if (searchRules ? !in.matchesText(i, q) : !in.matches(i, q)) {
                    if (colors < 0 || !forge.neo.card.ColorNames.identityIs(in.cardAt(i), colors)) {
                        continue;
                    }
                }
                final PaperCard card = in.cardAt(i);
                if (offeredBasics && !theBasics && card.isVeryBasicLand()) {
                    continue;
                }
                if (legal != null && !legal.test(card)) {
                    continue;
                }
                if (extra != null && !extra.test(card)) {
                    continue;
                }
                // Lo ultimo: los filtros miran la carta, esto cambia cual se ensenya.
                final PaperCard seen = in.forArtists(card, artists, anyPrinting(), null);
                if (seen != null) {
                    hits.add(seen);
                }
            }
        }

        // Se ordena ANTES de cortar en las mil primeras: despues del corte
        // faltaria lo de abajo (lo ultimo, lo mas caro, de lo que mas tienes).
        hits.sort(group == Group.NONE ? orderOf(sort, sortReversed, q)
                : Comparator.comparingInt(this::groupRank).thenComparing(orderOf(sort, sortReversed, q)));

        final int total = hits.size();
        return new SearchResult(
                total > limit ? new ArrayList<>(hits.subList(0, limit)) : hits, total);
    }

    /**
     * El criterio de cada orden, el mismo para el catalogo y para el mazo.
     *
     * <p>Tres capas, y por eso se puede invertir sin estropear nada: primero
     * lo que <b>no aplica</b> va al final (la fuerza de un conjuro, el color de
     * una incolora, la hora de lo que se consiguio antes de llevar la cuenta, las
     * infinitas por cantidad), luego el criterio en el sentido pedido, y los
     * empates por nombre de la A a la Z. Todo sale de la carta en papel o del
     * contexto: no se inventa nada.
     *
     * @param q lo buscado, para que por nombre salga primero lo que EMPIEZA
     *          por ello (escribes "sol" y quieres el Sol Ring arriba)
     */
    private Comparator<PaperCard> orderOf(final Sort wanted, final boolean reversed, final String q) {
        final Comparator<PaperCard> byName = Comparator.comparing(DeckEditor::sortName);
        final Sort s = wanted == null ? Sort.NAME : wanted;
        Predicate<PaperCard> missing = c -> false;
        Comparator<PaperCard> key;
        switch (s) {
            case PRICE:
                if (!format.hasPrices()) {
                    return byNameFirst(q, reversed);
                }
                // La mas cara primero, como la columna PRICE de Forge (DESC).
                key = Comparator.comparingInt((PaperCard c) -> format.price(c)).reversed();
                break;
            case NEWEST:
                if (!format.tracksAcquisition()) {
                    return byNameFirst(q, reversed);
                }
                missing = c -> format.acquiredAt(c) <= 0;
                key = Comparator.comparingLong((PaperCard c) -> format.acquiredAt(c)).reversed();
                break;
            case COUNT:
                if (!format.isLimited()) {
                    return byNameFirst(q, reversed);
                }
                // Lo que no tiene techo (las basicas de la Aventura, que salen
                // gratis) va al final: "infinitas" arriba taparia lo que se busca.
                missing = c -> format.owned(c) == Integer.MAX_VALUE;
                key = Comparator.comparingInt((PaperCard c) -> format.owned(c)).reversed();
                break;
            case PLAYED: {
                if (!usesCommander()) {
                    return byNameFirst(q, reversed);
                }
                final PlayedWith with = PlayedWith.of(commanders());
                // Las basicas las lleva todo el mundo: arriba no dicen nada.
                missing = c -> c.getRules().getType().isBasicLand()
                        || with.decksWith(c) == 0 && PlayedWith.decksOverall(c) == 0;
                key = Comparator.comparingInt((PaperCard c) -> with.decksWith(c))
                        .thenComparingInt(PlayedWith::decksOverall).reversed();
                break;
            }
            case COST:
                key = Comparator.comparingInt(c -> c.getRules().getManaCost().getCMC());
                break;
            case COLOR:
                missing = DeckEditor::colorless;
                key = BY_COLOR;
                break;
            case TYPE:
                // Y dentro de cada tipo, por coste: por nombre el coste salia
                // a saltos, un 5 entre un 3 y un 2 (Discord, 12-10-2026).
                key = Comparator.comparingInt(DeckEditor::typeRank)
                        .thenComparingInt(c -> c.getRules().getManaCost().getCMC());
                break;
            case RARITY:
                // De la mas rara a la mas comun.
                key = Comparator.comparingInt((PaperCard c) -> rarityRank(c.getRarity())).reversed();
                break;
            case SET:
                // La edicion mas nueva primero.
                key = Comparator.comparing((PaperCard c) -> editionDate(c), Comparator.reverseOrder());
                break;
            case POWER:
                missing = c -> !c.getRules().getType().isCreature();
                key = Comparator.comparingInt((PaperCard c) -> c.getRules().getIntPower()).reversed();
                break;
            case TOUGHNESS:
                missing = c -> !c.getRules().getType().isCreature();
                key = Comparator.comparingInt((PaperCard c) -> c.getRules().getIntToughness()).reversed();
                break;
            default:
                return byNameFirst(q, reversed);
        }
        if (reversed) {
            key = key.reversed();
        }
        final Predicate<PaperCard> last = missing;
        return Comparator.comparing((PaperCard c) -> last.test(c)).thenComparing(key).thenComparing(byName);
    }

    /** Los cinco colores en el orden de Magic, luego las multicolor. */
    private static final Comparator<PaperCard> BY_COLOR =
            Comparator.comparingDouble(c -> c.getRules().getColor().getOrderWeight());

    private static boolean colorless(final PaperCard c) {
        return c.getRules().getColor().isColorless();
    }

    /** Por color, con las incoloras al final (como en la curva), y dentro por nombre. Tambien para la coleccion de la Quest. */
    public static Comparator<PaperCard> colorOrder() {
        return Comparator.comparing(DeckEditor::colorless).thenComparing(BY_COLOR).thenComparing(DeckEditor::sortName);
    }

    /** Por nombre: lo que empieza por lo buscado primero, y luego A-Z (o Z-A). */
    private static Comparator<PaperCard> byNameFirst(final String q, final boolean reversed) {
        final Comparator<PaperCard> byName = Comparator.comparing(DeckEditor::sortName);
        final String typed = q == null ? "" : q;
        return Comparator
                .comparingInt((PaperCard c) -> !typed.isEmpty() && displayName(c).startsWith(typed) ? 0 : 1)
                .thenComparing(reversed ? byName.reversed() : byName);
    }

    /** El orden de tipos de un mazo: criaturas primero, tierras al final. */
    private static int typeRank(final PaperCard c) {
        final forge.card.CardType t = c.getRules().getType();
        if (t.isCreature()) {
            return 0;
        }
        if (t.isPlaneswalker()) {
            return 1;
        }
        if (t.isBattle()) {
            return 2;
        }
        if (t.isInstant()) {
            return 3;
        }
        if (t.isSorcery()) {
            return 4;
        }
        if (t.isArtifact()) {
            return 5;
        }
        if (t.isEnchantment()) {
            return 6;
        }
        if (t.isLand()) {
            return 8;
        }
        return 7;
    }

    private static int rarityRank(final forge.card.CardRarity r) {
        if (r == null) {
            return 0;
        }
        switch (r) {
            case MythicRare:
                return 5;
            case Rare:
                return 4;
            case Special:
                return 3;
            case Uncommon:
                return 2;
            case Common:
                return 1;
            default:
                return 0;
        }
    }

    private static java.util.Date editionDate(final PaperCard c) {
        final forge.card.CardEdition ed = forge.StaticData.instance().getEditions().get(c.getEdition());
        return ed == null || ed.getDate() == null ? new java.util.Date(0) : ed.getDate();
    }

    /** El nombre por el que se ordena y se compara: el que se ve. */
    private static String displayName(final PaperCard card) {
        return forge.neo.card.CardText.nameOf(card).toLowerCase(Locale.ROOT);
    }

    /**
     * El nombre por el que se ORDENA: el que se ve, sin tildes. Sin esto
     * "Ultimo" con tilde iba detras de la Z (se compara letra a letra por su
     * codigo), y con el orden al reves salia el primero.
     */
    private static String sortName(final PaperCard card) {
        return org.apache.commons.lang3.StringUtils.stripAccents(displayName(card));
    }

    /** Solo las cartas, cuando el total da igual. */
    public List<PaperCard> search(final String query, final boolean onlyLegal,
                                  final Predicate<PaperCard> extra, final int limit) {
        return find(query, onlyLegal, extra, limit).cards;
    }

    /**
     * Que cartas caben en este mazo.
     *
     * <p>Tres preguntas, las tres al motor: si la carta esta en el pozo del
     * formato ({@link #inCardPool}, que en la Aventura no aplica),
     * si vale en el pozo de {@link GameFormat} cuando lo hay (Modern, Pioneer,
     * Pauper...), y — cuando ya hay comandante — si respeta su identidad de
     * color. La ultima es la que hace util el buscador en Commander: sin ella
     * te ofrece 33.000 cartas de las que la mayoria no puedes jugar. La del
     * pozo es en la practica redundante con el indice ya recortado
     * ({@link #DeckEditor}), pero es la misma pregunta que hace
     * {@link #rejectionReason} y conviene que las dos respondan igual.
     */
    public Predicate<PaperCard> legalFilter() {
        final GameFormat pool = format.poolFormat();
        final Predicate<PaperCard> identity = identityFilter();
        Predicate<PaperCard> p = this::inCardPool;
        if (pool != null) {
            p = p.and(pool.getFilterRules());
        }
        if (identity != null) {
            p = p.and(identity);
        }
        // Los esquemas y los planos valen en cualquier mazo (isVariantSide).
        return p.or(DeckEditor::isVariantSide);
    }

    /**
     * El filtro de identidad de color del comandante, o null si no aplica.
     *
     * <p><b>Cacheado.</b> Construirlo recorre los comandantes y compone varios
     * predicados, y siempre da lo mismo mientras no cambie el comandante.
     * Hacerlo por cada carta — que es lo que pasaba al pintar 60 resultados o al
     * repasar las 100 del mazo — se notaba. Se rehace solo al cambiar de
     * comandante.
     */
    private Predicate<PaperCard> identityFilter() {
        final List<PaperCard> cmd = identitySource();
        if (!deckFormat().hasCommander() || cmd.isEmpty()) {
            cachedIdentityKey = null;
            cachedIdentity = null;
            return null;
        }
        final String key = cmd.toString();
        if (!key.equals(cachedIdentityKey)) {
            cachedIdentity = deckFormat().isLegalCardForCommanderPredicate(cmd);
            cachedIdentityKey = key;
        }
        return withWildColors(cachedIdentity, cmd);
    }

    private String cachedIdentityKey;
    private Predicate<PaperCard> cachedIdentity;

    /**
     * El color comodin de Clara Oswald, The Prismatic Piper o Faceless One.
     *
     * <p>"If X is your commander, choose a color before the game begins": el
     * motor lo cuenta al GUARDAR — {@code getDeckConformanceProblem} suma un
     * color libre por cada comandante con {@code getAddsWildCardColor()} y lo
     * va gastando con las cartas del mazo — pero
     * {@code isLegalCardForCommanderPredicate} no lo sabe. Resultado: el
     * Duodecimo Doctor (UR) con Clara no dejaba guardar ni una verde
     * (reportado en itch.io, 30-09-2026).
     *
     * <p>Se replica ese reparto: los colores que el mazo ya ha cogido quedan
     * dentro de la identidad, y lo que sobre de comodines deja entrar cartas
     * con tantos colores de fuera como comodines libres. No en Oathbreaker: ahi
     * el motor no reparte comodines.
     */
    private Predicate<PaperCard> withWildColors(final Predicate<PaperCard> base,
                                                final List<PaperCard> cmd) {
        if (usesSignatureSpell()) {
            return base;
        }
        int wild = 0;
        byte ci = 0;
        for (final PaperCard c : cmd) {
            ci |= c.getRules().getColorIdentity().getColor();
            wild += c.getRules().getAddsWildCardColor() ? 1 : 0;
        }
        if (wild == 0) {
            return base;
        }
        // Mismo recorrido que el motor: el principal, en orden, gastando.
        for (final Map.Entry<PaperCard, Integer> e : deck.getMain()) {
            if (wild == 0) {
                break;
            }
            final PaperCard card = e.getKey();
            if (base.test(card)) {
                continue;
            }
            final ColorSet missing = card.getRules().getColorIdentity().getMissingColors(ci);
            if (missing.countColors() > 0 && missing.countColors() <= wild) {
                wild -= missing.countColors();
                ci |= missing.getColor();
            }
        }
        final byte identity = ci;
        final int left = wild;
        return card -> base.test(card)
                || card.getRules().getColorIdentity().getMissingColors(identity).countColors() <= left;
    }

    /**
     * Quien FIJA la identidad de color del mazo.
     *
     * <p>Normalmente los comandantes, y ya esta. Pero en Oathbreaker el hechizo
     * insignia vive en la misma zona y {@link #commanders()} lo devuelve
     * tambien: pasarselo a {@code isLegalCardForCommanderPredicate} ensancharia
     * la identidad con los colores del hechizo, y entonces la interfaz daria
     * por buenas cartas que el motor rechaza al guardar. El motor saca
     * {@code cmdCI} <b>solo del oathbreaker</b>
     * ({@code DeckFormat.getDeckConformanceProblem}), asi que aqui igual.
     */
    private List<PaperCard> identitySource() {
        if (!usesSignatureSpell()) {
            return commanders();
        }
        final PaperCard oath = deck.getOathbreaker();
        return oath == null ? List.of() : List.of(oath);
    }

    /** Las cartas que pueden ser comandante en este formato. */
    public List<PaperCard> commanderCandidates(final String query, final int limit) {
        return commandZoneCandidates(query, limit, false, null, false);
    }

    /**
     * Igual, pero con los filtros del catalogo: el texto de reglas y el
     * predicado fino (color, tipo, rareza, coste, fuerza, edicion, formato).
     *
     * <p>Discord, 11-10-2026: <i>"when making a commander deck and selecting
     * your commander the rules text filter doesn't seem to work ... I only
     * find possible commanders with defender in the name"</i>. La barra de
     * filtros seguia a la vista al elegir comandante, pero esta busqueda solo
     * miraba el nombre y el tipo: ni "Texto de reglas", ni los colores, ni el
     * tipo, ni el coste hacian nada. Lo que NO entra aqui es "solo lo que
     * cabe": eso pregunta por la identidad del comandante, que es justo lo que
     * se esta eligiendo.
     *
     * @param extra       el filtro fino del catalogo, o null
     * @param searchRules buscar tambien en el texto de reglas
     */
    public List<PaperCard> commanderCandidates(final String query, final int limit,
                                               final Predicate<PaperCard> extra,
                                               final boolean searchRules) {
        return commandZoneCandidates(query, limit, false, extra, searchRules);
    }

    /**
     * Las cartas que pueden ser <b>hechizo insignia</b>: instantaneos y
     * conjuros, y solo en Oathbreaker.
     *
     * <p>No se filtran por la identidad de color del oathbreaker <b>a
     * proposito</b>. El motor no la comprueba para esta carta — el bucle de
     * identidad de {@code getDeckConformanceProblem} solo recorre el mazo
     * principal y la banda — y esconder aqui lo que el motor acepta seria
     * inventarnos una regla de construccion, que es justo lo que no hacemos.
     */
    public List<PaperCard> signatureCandidates(final String query, final int limit) {
        return signatureCandidates(query, limit, null, false);
    }

    /** El hechizo insignia con los filtros del catalogo (ver el otro {@code commanderCandidates}). */
    public List<PaperCard> signatureCandidates(final String query, final int limit,
                                               final Predicate<PaperCard> extra,
                                               final boolean searchRules) {
        return usesSignatureSpell()
                ? commandZoneCandidates(query, limit, true, extra, searchRules) : List.of();
    }

    private List<PaperCard> commandZoneCandidates(final String query, final int limit,
                                                  final boolean spell,
                                                  final Predicate<PaperCard> extra,
                                                  final boolean searchRules) {
        final String q = query == null ? "" : query.trim().toLowerCase(Locale.ROOT);
        // "golgari", "esper": la identidad exacta, como en el catalogo (find).
        final int colors = forge.neo.card.ColorNames.maskOf(q);
        final DeckFormat df = deckFormat();
        final String[] artists = CardIndex.artistsIn(q);
        final List<PaperCard> hits = new ArrayList<>();
        for (int i = 0; i < index.size(); i++) {
            final PaperCard c = index.cardAt(i);
            // Sin las rebalanceadas de Arena ("A-..."): no son las que nadie
            // busca al elegir comandante y, ordenadas por nombre, se ponian
            // delante. Las dos condiciones, como en AscentSeedDeck.commanderPool:
            // isRebalanced() sola casi no casa, porque el nombre ya lleva el prefijo.
            if (c.isRebalanced() || c.getName().startsWith("A-")) {
                continue;
            }
            final boolean fits = spell
                    ? c.getRules() != null && c.getRules().canBeSignatureSpell()
                            && df.isLegalCard(c)
                    : df.isLegalCommander(c.getRules());
            if (!fits) {
                continue;
            }
            if (searchRules ? !index.matchesText(i, q) : !index.matches(i, q)) {
                if (colors < 0 || !forge.neo.card.ColorNames.identityIs(c, colors)) {
                    continue;
                }
            }
            if (extra == null || extra.test(c)) {
                final PaperCard seen = index.forArtists(c, artists, anyPrinting(), null);
                if (seen != null) {
                    hits.add(seen);
                }
            }
        }
        hits.sort(Comparator
                .comparingInt((PaperCard c) -> displayName(c).startsWith(q) ? 0 : 1)
                .thenComparing(DeckEditor::sortName));
        return hits.size() > limit ? new ArrayList<>(hits.subList(0, limit)) : hits;
    }

    // ---------------------------------------------------------------
    // Persistencia

    /**
     * Guarda el mazo en la carpeta del formato.
     *
     * <p>El {@code IStorage} de Forge escribe el {@code .dck} y ademas deja el
     * mazo disponible para la pantalla de inicio sin reiniciar.
     */
    /**
     * Guarda el mazo, y si le has cambiado el nombre lo <b>renombra</b>.
     *
     * <p>El orden importa: primero se escribe el nuevo y despues se borra el
     * viejo. Al reves, un fallo a mitad dejaria el mazo sin ninguna de las dos
     * copias.
     */
    public void save() {
        // Una COPIA, no el mazo que se sigue editando. Los almacenes guardan la
        // referencia (QuestDeckMap: map.put(nombre, mazo)), asi que con el mismo
        // objeto todo lo que viniera despues se colaba en lo guardado: los
        // cambios SIN guardar, y "Guardar una copia" le cambiaba el nombre al
        // ORIGINAL, que se quedaba con el de la copia bajo su clave de siempre y
        // ya no se podia elegir (Ana, "Quest 5", 15-10-2026).
        format.storage().add(new Deck(deck, deck.getName()));
        final String now = deck.getName();
        if (savedAs != null && !savedAs.equals(now) && format.storage().contains(savedAs)) {
            format.storage().delete(savedAs);
            moveMarks(savedAs, now);
            // "Atraxa" -> "atraxa": en Windows los dos nombres son EL MISMO
            // fichero, asi que borrar el viejo se ha llevado el nuevo que se
            // acababa de escribir. Se vuelve a escribir.
            if (sameFile(savedAs, now)) {
                format.storage().add(new Deck(deck, now));
            }
        }
        savedAs = now;
        dirty = false;
    }

    /**
     * <b>Guardar una copia</b> (Discord, 08-10-2026: <i>"when i copy it i get
     * all the cards ... but the art style and foil i chose for the cards in the
     * orginal deck i made are gone"</i> — copiaba exportando la lista e
     * importandola, y la lista es solo cantidad y nombre).
     *
     * <p>El mazo tal cual — cada impresion, cada foil, el banquillo, el
     * comandante, la funda — con otro nombre, y <b>desde ahi se edita la
     * copia</b>: es "Guardar como". El original se queda como estaba guardado
     * porque lo que se edita ya es una copia suya ({@link #copyOf}) y aqui se
     * olvida su nombre antes de guardar: {@link #save()} no lo borra.
     *
     * @return false si el nombre esta vacio o ya es de otro mazo
     */
    public boolean saveAsCopy(final String name) {
        if (name == null || name.isBlank() || format.storage().contains(name.trim())) {
            return false;
        }
        deck.setName(name.trim());
        forge.neo.stats.DeckIdentity.forget(deck); // a copy starts its own statistics
        savedAs = null;
        save();
        return true;
    }

    /** Si dos nombres de mazo acaban en el mismo fichero (Windows no distingue mayusculas). */
    private static boolean sameFile(final String a, final String b) {
        return new Deck(a).getBestFileName().equalsIgnoreCase(new Deck(b).getBestFileName());
    }

    /**
     * El nombre que trae el mazo de internet, al actualizarlo desde su enlace
     * (Discord, 04-12-2026: <i>"Update from link should also update the name of
     * the deck"</i>). Sin pisar otro mazo ("(2)", "(3)"...), y nada si el
     * formato no deja renombrar o si viene sin nombre. Se guarda con
     * {@link #save()}, que borra el fichero del nombre viejo.
     *
     * @return true si ha cambiado el nombre
     */
    public boolean adoptName(final String fromLink) {
        if (!format.canRename() || fromLink == null || fromLink.isBlank()) {
            return false;
        }
        final String name = freeName(fromLink);
        if (name.equals(deck.getName())) {
            return false;
        }
        setName(name);
        return true;
    }

    /** Un nombre libre para la copia: "Nombre (2)", "(3)"... */
    public String copyName() {
        final String base = deck.getName() == null ? "" : deck.getName().replaceAll(" \\(\\d+\\)$", "");
        int n = 2;
        while (format.storage().contains(base + " (" + n + ")")) {
            n++;
        }
        return base + " (" + n + ")";
    }

    /** Con que nombre esta guardado, o null si todavia no lo esta. */
    public String getSavedAs() {
        return savedAs;
    }

    /**
     * Si guardar con este nombre pisaria OTRO mazo distinto.
     *
     * <p>No es lo mismo que {@link #nameExists}: guardar encima de <i>ti
     * mismo</i> es lo normal, y hay que poder hacerlo sin que nadie pregunte
     * nada.
     */
    public boolean wouldOverwriteAnother(final String name) {
        return name != null && !name.equals(savedAs) && nameExists(name);
    }

    /**
     * Ese nombre, o "Nombre (2)", "(3)"... si ya lo tiene OTRO mazo guardado:
     * para ponerle a un mazo nuevo un nombre que no pise ninguno.
     */
    public String freeName(final String base) {
        final String b = base == null ? "" : base.trim();
        if (b.isEmpty() || !wouldOverwriteAnother(b)) {
            return b;
        }
        int n = 2;
        while (wouldOverwriteAnother(b + " (" + n + ")")) {
            n++;
        }
        return b + " (" + n + ")";
    }

    /**
     * El bracket a mano y el "no para rivales" van por NOMBRE: al renombrar se
     * van con el mazo, como en {@link DeckCollections#renameDeck}. En Quest y
     * en draft no hay marcas.
     */
    private void moveMarks(final String from, final String to) {
        final forge.neo.match.NeoFormat f = neoFormat();
        if (f == null) {
            return;
        }
        final Integer bracket = DeckBracket.marked(f, from);
        if (bracket != null) {
            DeckBracket.mark(f, from, null);
            DeckBracket.mark(f, to, bracket);
        }
        if (RivalDecks.banned(f, from)) {
            RivalDecks.ban(f, from, false);
            RivalDecks.ban(f, to, true);
        }
        DeckRecord.rename(f, from, to);
    }

    /** El formato de las marcas por nombre, o null en Quest y draft. */
    private forge.neo.match.NeoFormat neoFormat() {
        return format instanceof forge.neo.match.NeoFormat n ? n
                : format instanceof CollectionContext c ? c.getNeoFormat() : null;
    }

    /** Si ya existe un mazo guardado con ese nombre en este formato. */
    public boolean nameExists(final String name) {
        return format.storage().contains(name);
    }

    public void delete() {
        format.storage().delete(deck.getName());
        final forge.neo.match.NeoFormat f = neoFormat();
        if (f != null) {
            DeckRecord.clear(f, deck.getName());
        }
    }

    /**
     * El mazo como texto, en el formato que entienden Moxfield y compania.
     *
     * <p>Es el mismo que lee {@link DeckImporter}: cantidad, nombre, y el
     * comandante al final tras una linea en blanco.
     */
    public String toText() {
        return toText(false);
    }

    /**
     * Igual, y con {@code printings} cada linea lleva ademas la impresion que
     * tienes puesta, como Moxfield y Arena: {@code 1 Sol Ring (C21) 263}
     * (Discord, 07-11-2026: <i>"an option on deck export to include the
     * edition and collector id"</i>). Es lo que ya lee {@link DeckImporter}
     * (el {@code DeckRecognizer} de Forge), asi que exportar e importar
     * devuelve el mismo arte.
     */
    public String toText(final boolean printings) {
        // CON EL BANQUILLO (Discord, 05-11-2026: "when exporting a deck, it\n        // doesnt export the sideboard"). Entonces con encabezados, como Arena:
        // Commander / Deck / Sideboard, que leen Moxfield, Arena y nuestro
        // importador sin confundir un banquillo corto con el comandante (ver
        // DeckImporter.withSectionHeaders). Sin banquillo, como siempre.
        final List<Map.Entry<PaperCard, Integer>> side = sideboardForExport();
        if (!side.isEmpty()) {
            final StringBuilder sb = new StringBuilder();
            final List<PaperCard> cmd = commanders();
            if (!cmd.isEmpty()) {
                sb.append("Commander\n");
                for (final PaperCard c : cmd) {
                    appendLine(sb, 1, c, printings);
                }
                sb.append('\n');
            }
            sb.append("Deck\n");
            for (final String group : GROUPS) {
                for (final Map.Entry<PaperCard, Integer> e : cardsInGroup(group)) {
                    appendLine(sb, e.getValue(), e.getKey(), printings);
                }
            }
            sb.append("\nSideboard\n");
            for (final Map.Entry<PaperCard, Integer> e : side) {
                appendLine(sb, e.getValue(), e.getKey(), printings);
            }
            return sb.toString();
        }
        final StringBuilder sb = new StringBuilder();
        for (final String group : GROUPS) {
            for (final Map.Entry<PaperCard, Integer> e : cardsInGroup(group)) {
                appendLine(sb, e.getValue(), e.getKey(), printings);
            }
        }
        final List<PaperCard> cmd = commanders();
        if (!cmd.isEmpty()) {
            sb.append('\n');
            for (final PaperCard c : cmd) {
                appendLine(sb, 1, c, printings);
            }
        }
        return sb.toString();
    }

    /**
     * Una linea de la lista: "4 Nombre", o "4 Nombre (SET) 123". Sin numero de\n     * coleccionista (Forge pone "N.A."), solo la edicion.
     */
    static void appendLine(final StringBuilder sb, final int count, final PaperCard card,
                           final boolean printings) {
        sb.append(count).append(' ').append(card.getName());
        if (printings) {
            final String set = card.getEdition();
            if (set != null && !set.isBlank()) {
                sb.append(" (").append(set).append(')');
                final String num = card.getCollectorNumber();
                if (num != null && !num.isBlank()
                        && !forge.item.IPaperCard.NO_COLLECTOR_NUMBER.equals(num)) {
                    sb.append(' ').append(num);
                }
            }
        }
        sb.append('\n');
    }

    /**
     * El banquillo que se exporta: el entero, companero incluido (es donde lo
     * busca el motor), por nombre. Vacio en limitado: ahi el banquillo es el
     * pozo, no parte del mazo.
     */
    private List<Map.Entry<PaperCard, Integer>> sideboardForExport() {
        final List<Map.Entry<PaperCard, Integer>> out = new ArrayList<>();
        if (format.poolInSideboard() || !deck.has(DeckSection.Sideboard)) {
            return out;
        }
        for (final Map.Entry<PaperCard, Integer> e : deck.get(DeckSection.Sideboard)) {
            out.add(new java.util.AbstractMap.SimpleEntry<>(e.getKey(), e.getValue()));
        }
        out.sort(java.util.Comparator.comparing(e -> e.getKey().getName()));
        return out;
    }
}
