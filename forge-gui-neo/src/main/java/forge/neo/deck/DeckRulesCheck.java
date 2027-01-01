package forge.neo.deck;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import forge.deck.Deck;
import forge.deck.DeckSection;
import forge.item.PaperCard;
import forge.model.FModel;
import forge.neo.ascent.AscentRelics;
import forge.neo.match.NeoFormat;

/**
 * Comprueba que el editor aplica de verdad las reglas de construccion.
 *
 * <p>Existe porque estas reglas <b>no se ven en una captura</b>: que no te deje
 * meter dos copias en Commander, o una carta fuera de la identidad de color de
 * tu comandante, solo se comprueba intentandolo. Es la unica forma de validar
 * el deck builder sin sentarse a montar un mazo a mano.
 *
 * <p>Se ejecuta con {@code run.cmd deckcheck}.
 */
public final class DeckRulesCheck {

    private DeckRulesCheck() {
    }

    private static int passed;
    private static int failed;

    public static void run() {
        passed = 0;
        failed = 0;

        commanderIsSingleton();
        attractionsGoApart();
        schemesAndPlanesGoApart();
        deckCoverIsChosenAndSaved();
        houseRulesArePerDeck();
        commanderColourIdentity();
        wildColourCompanion();
        basicLandsAreUnlimited();
        constructedAllowsFour();
        sideboardCountsTowardsTheLimit();
        constructedIsSixtyAndHasNoCommander();
        deckProblemsAreTranslated();
        changingCommanderFindsIllegalCards();
        searchIsFastEnough();
        fineFiltersNarrow();
        rulesTextSearchFinds();
        deckStatsAddUp();
        cardTextFollowsTheLanguage();
        searchFindsTranslatedNames();
        colourNamesSearch();
        interfaceTextIsTranslated();
        importFindsTheCommander();
        importKeepsWhatDoesNotFit();
        importFromTheDeckPicker();
        decksCanBeDeleted();
        renamingDoesNotLeaveACopy();
        copyKeepsArtAndFoil();
        updateFromLinkTakesItsName();
        collectionsKeepDecksApart();
        otherFormatsFilterThePool();
        oldSchool();
        generatesADeckForTheCommander();
        generatedDeckSkipsWhatIsAlreadyInTheDeck();
        completeKeepsWhatYouPut();
        generatedDeckFitsTheCommandZone();
        generatesARandomOpponentDeck();
        unfinishedDecksAreNotRivals();
        bannedDecksAreNotRivals();
        adventureIgnoresTheBanList();
        newestFirstOrdersByAcquisition();
        adventureOffersTheFiveBasics();
        catalogueSorts();
        collectionCountAndUsedUp();
        oathbreakerHasTwoSlots();
        oathbreakerDoesNotChangeCommander();
        companionGoesToTheSideboard();
        foilAllAtOnce();
        limitedArtsDoNotMultiply();
        ascentCardsStayOutOfGeneratedDecks();
        bracketsMarkFilterAndRivals();
        bracketRulesOfDecember2026();
        comparingTwoDecks();
        // La ultima: mete las reliquias de Ascenso en el catalogo del motor y
        // ya no las saca. Ver su javadoc.
        ascentCardsStayOutOfTheCatalogue();

        System.out.println();
        System.out.printf("  %d comprobaciones OK, %d fallos%n", passed, failed);
        if (failed > 0) {
            System.out.println("  *** HAY FALLOS ***");
        }
    }

    // ---------------------------------------------------------------

    /**
     * Las cartas se leen en el idioma elegido.
     *
     * <p>Forge trae los nombres traducidos y los precarga, pero <b>no los
     * aplica solo</b>: hay que pedirlos. Esto comprueba las dos mitades — que
     * el idioma ha llegado al motor, y que nuestra capa
     * ({@code CardText} / {@code CardTranslation}) devuelve la traduccion.
     *
     * <p>Vale para cualquier idioma, incluido el ingles: ahi lo correcto es que
     * NO cambie nada.
     */
    private static void cardTextFollowsTheLanguage() {
        final String language = forge.neo.NeoLanguage.current();
        // needsTranslation() es privado, asi que se pregunta por el idioma que
        // CardTranslation dice tener cargado: es la misma respuesta.
        final boolean translated =
                !"en-US".equals(forge.util.CardTranslation.getLanguageSelected());
        final String name = forge.util.CardTranslation.getTranslatedName("Sol Ring");
        System.out.printf(java.util.Locale.ROOT,
                "        (idioma %s | Sol Ring -> \"%s\")%n", language, name);

        if (translated) {
            check("Idioma: los nombres de carta llegan traducidos",
                    !"Sol Ring".equals(name) && !name.isBlank());
        } else {
            // En ingles no hay traduccion cargada y todo tiene que pasar tal
            // cual: la capa no puede costar nada ni romper nada.
            check("Idioma en ingles: los nombres pasan tal cual",
                    "Sol Ring".equals(name));
        }
    }

    /**
     * El buscador encuentra por el nombre que se VE.
     *
     * <p>Jugando en castellano la carta pone "Anillo solar" y el catalogo lo
     * ensenya asi, pero el indice guardaba solo el nombre ingles: escribias lo
     * que estabas leyendo y no salia nada. Se comprueban los dos sentidos —
     * el nombre ingles tiene que seguir valiendo siempre, porque es el que se
     * pega desde Moxfield.
     */
    private static void searchFindsTranslatedNames() {
        final DeckEditor editor = DeckEditor.createNew(NeoFormat.ESTANDAR, "idioma");
        check("Buscador: el nombre ingles siempre encuentra",
                found(editor, "Sol Ring"));

        final String translated = forge.util.CardTranslation.getTranslatedName("Sol Ring");
        if ("Sol Ring".equals(translated)) {
            // En ingles no hay nada mas que comprobar: es el mismo nombre.
            return;
        }
        System.out.printf(java.util.Locale.ROOT,
                "        (buscando \"%s\")%n", translated);
        check("Buscador: el nombre traducido tambien encuentra",
                found(editor, translated));
    }

    /**
     * Los nombres de combinaciones de colores en los buscadores (Discord,
     * 11-10-2026: "if I search Boros, W/R creatures will show up ... And WUBRG
     * for 5 color"). Ver {@code forge.neo.card.ColorNames}.
     *
     * <p>Las dos mitades: que "boros" traiga lo de identidad EXACTA blanca y
     * roja (y nada con otro color, que es lo que fallaba buscando "white red"),
     * y que un nombre que tambien es palabra normal ("witch") siga encontrando
     * lo que encontraba: anyade, no quita.
     */
    private static void colourNamesSearch() {
        final DeckEditor editor = DeckEditor.createNew(NeoFormat.ESTANDAR, "colores");
        final int boros = forge.neo.card.ColorNames.maskOf("Boros");
        int wrong = 0;
        boolean charm = false;
        final List<PaperCard> hits = editor.search("boros", false, null, 2000);
        for (final PaperCard c : hits) {
            charm |= "Boros Charm".equals(c.getName());
            if (!forge.neo.card.ColorNames.identityIs(c, boros)
                    && !c.getName().toLowerCase(java.util.Locale.ROOT).contains("boros")) {
                wrong++;
            }
        }
        check("Colores: \"boros\" trae " + hits.size() + " cartas blancas y rojas (Boros Charm entre ellas)"
                + (wrong > 0 ? ", y " + wrong + " de otro color" : ""), charm && wrong == 0 && hits.size() > 50);

        final List<PaperCard> five = editor.search("WUBRG", false, null, 2000);
        boolean allFive = !five.isEmpty();
        for (final PaperCard c : five) {
            allFive &= c.getRules().getColorIdentity().countColors() == 5;
        }
        check("Colores: \"WUBRG\" trae solo cartas de cinco colores (" + five.size() + ")", allFive);

        final List<PaperCard> witch = editor.search("witch", false, null, 2000);
        boolean witchStill = false;
        for (final PaperCard c : witch) {
            witchStill |= "Witch's Oven".equals(c.getName());
        }
        check("Colores: \"witch\" sigue encontrando Witch's Oven (un nombre anyade, no quita)", witchStill);

        // El filtro de color (ColourFilter, Discord 17-10-2026): negro solo son
        // las negras y las tierras que dan negro; las doradas, con "M".
        final byte black = forge.card.MagicColor.BLACK;
        final byte blackRed = (byte) (forge.card.MagicColor.BLACK | forge.card.MagicColor.RED);
        final PaperCard specter = FModel.getMagicDb().getCommonCards().getCard("Hypnotic Specter");
        final PaperCard solkanar = FModel.getMagicDb().getCommonCards().getCard("Sol'kanar the Swamp King");
        final PaperCard rakdos = FModel.getMagicDb().getCommonCards().getCard("Rakdos Cackler");
        final PaperCard badlands = FModel.getMagicDb().getCommonCards().getCard("Badlands");
        final PaperCard wormwood = FModel.getMagicDb().getCommonCards().getCard("Wormwood Treefolk");
        final PaperCard solRing = FModel.getMagicDb().getCommonCards().getCard("Sol Ring");
        check("Color: con el negro sale Hypnotic Specter", ColourFilter.matches(specter, black, false, false));
        check("Color: con el negro solo NO sale Sol'kanar (azul, negro y rojo)",
                !ColourFilter.matches(solkanar, black, false, false));
        check("Color: con el negro y M si sale Sol'kanar", ColourFilter.matches(solkanar, black, false, true));
        check("Color: con negro y rojo sale una negro-roja", ColourFilter.matches(rakdos, blackRed, false, false));
        check("Color: con el negro solo sale Badlands (la tierra da negro)",
                ColourFilter.matches(badlands, black, false, false));
        check("Color: con el negro NO sale Wormwood Treefolk (verde con {B} en una habilidad)",
                !ColourFilter.matches(wormwood, black, false, false));
        check("Color: Sol Ring solo con C", !ColourFilter.matches(solRing, black, false, true)
                && ColourFilter.matches(solRing, (byte) 0, true, false));

        final PaperCard aurelia = FModel.getMagicDb().getCommonCards().getCard("Aurelia, the Warleader");
        final PaperCard atraxa = FModel.getMagicDb().getCommonCards().getCard("Atraxa, Praetors' Voice");
        final PaperCard krenko = FModel.getMagicDb().getCommonCards().getCard("Krenko, Mob Boss");
        if (aurelia == null || atraxa == null || krenko == null) {
            check("Colores: estan Aurelia, Atraxa y Krenko", false);
            return;
        }
        check("Colores: el buscador de comandante de Ascenso -- \"boros angel\" da Aurelia, \"boros\" no da a"
                        + " Krenko (rojo solo) y \"witch\" da a Atraxa (los cuatro sin rojo)",
                forge.neo.ascent.CommanderSearch.matches(aurelia, "boros angel")
                        && !forge.neo.ascent.CommanderSearch.matches(krenko, "boros")
                        && forge.neo.ascent.CommanderSearch.matches(atraxa, "Witch-Maw")
                        && !forge.neo.ascent.CommanderSearch.matches(atraxa, "esper"));
    }

    /** Si una busqueda devuelve el Sol Ring. */
    private static boolean found(final DeckEditor editor, final String query) {
        for (final PaperCard c : editor.search(query, false, null, 50)) {
            if ("Sol Ring".equals(c.getName())) {
                return true;
            }
        }
        return false;
    }

    /**
     * Nuestro propio cromo esta traducido, y los dos ficheros van a la par.
     *
     * <p>El riesgo real de una tabla de textos no es que falle al leerla: es
     * que alguien anyada una clave a UN fichero y no al otro. Eso no se ve
     * jugando en castellano y deja la pantalla a medias en ingles, asi que se
     * comparan las dos listas de claves enteras.
     *
     * <p>Y se comprueba el ultimo escalon: una clave que no existe tiene que
     * salir tal cual, para que un hueco se VEA en vez de quedarse en blanco.
     */
    private static void interfaceTextIsTranslated() {
        final java.util.Properties mine = readLang(forge.neo.NeoLanguage.current());
        final java.util.Properties english = readLang("en-US");

        check("Textos: hay fichero del idioma en uso", !mine.isEmpty() || !english.isEmpty());
        check("Textos: hay fichero de respaldo en ingles", !english.isEmpty());

        if (!mine.isEmpty() && mine != english) {
            final java.util.Set<Object> onlyMine = new java.util.TreeSet<>(mine.keySet());
            onlyMine.removeAll(english.keySet());
            // Las tgt.* son el vocabulario de EngineText y en ingles no existen
            // a proposito: su lado ingles es el texto del propio motor. Ver
            // tambien tools/comprobar-idiomas.py.
            onlyMine.removeIf(k -> String.valueOf(k).startsWith("tgt."));
            final java.util.Set<Object> onlyEnglish = new java.util.TreeSet<>(english.keySet());
            onlyEnglish.removeAll(mine.keySet());
            if (!onlyMine.isEmpty() || !onlyEnglish.isEmpty()) {
                System.out.printf(java.util.Locale.ROOT,
                        "        (solo en el idioma: %s | solo en ingles: %s)%n",
                        onlyMine, onlyEnglish);
            }
            check("Textos: las mismas claves en los dos ficheros",
                    onlyMine.isEmpty() && onlyEnglish.isEmpty());
        }

        check("Textos: una clave conocida se traduce",
                !"menu.title".equals(forge.neo.NeoText.get("menu.title")));
        check("Textos: los huecos se rellenan",
                forge.neo.NeoText.get("turn.number", 7).contains("7"));
        check("Textos: una clave que no existe se ve",
                "no.existe.esta.clave".equals(
                        forge.neo.NeoText.get("no.existe.esta.clave")));
    }

    /** Lee un fichero de textos nuestro, o vacio si no hay. */
    private static java.util.Properties readLang(final String id) {
        final java.util.Properties p = new java.util.Properties();
        try (java.io.InputStream in = DeckRulesCheck.class
                .getResourceAsStream("/forge/neo/lang/neo-" + id + ".properties")) {
            if (in != null) {
                p.load(new java.io.InputStreamReader(in, java.nio.charset.StandardCharsets.UTF_8));
            }
        } catch (final java.io.IOException e) {
            System.err.println("[neo] no se ha podido leer neo-" + id + ".properties: " + e);
        }
        return p;
    }

    /**
     * Los filtros finos tienen que RECORTAR, y recortar lo que dicen.
     *
     * <p>Un filtro que no filtra no se distingue de uno que si mientras no te
     * fijas en el numero, y un filtro que filtra de mas te deja mirando un
     * catalogo vacio sin saber por que.
     */
    private static void fineFiltersNarrow() {
        final DeckEditor editor = DeckEditor.createNew(NeoFormat.ESTANDAR, "filtros");

        final int all = editor.find("", false, null, 5000).total;

        // Rareza: solo miticas.
        final DeckEditor.SearchResult mythic = editor.find("", false,
                c -> c.getRarity() == forge.card.CardRarity.MythicRare, 5000);
        boolean onlyMythic = true;
        for (final PaperCard c : mythic.cards) {
            onlyMythic &= c.getRarity() == forge.card.CardRarity.MythicRare;
        }
        check("Filtro de rareza: recorta", mythic.total > 0 && mythic.total < all);
        check("Filtro de rareza: y todas son miticas", onlyMythic);

        // Coste: solo las de coste 1.
        final DeckEditor.SearchResult cheap = editor.find("", false,
                c -> c.getRules().getManaCost().getCMC() == 1, 5000);
        boolean allOne = true;
        for (final PaperCard c : cheap.cards) {
            allOne &= c.getRules().getManaCost().getCMC() == 1;
        }
        check("Filtro de coste: recorta", cheap.total > 0 && cheap.total < all);
        check("Filtro de coste: y todas cuestan 1", allOne);

        // Los dos a la vez recortan mas que cada uno por su cuenta.
        final int both = editor.find("", false,
                c -> c.getRarity() == forge.card.CardRarity.MythicRare
                        && c.getRules().getManaCost().getCMC() == 1, 5000).total;
        check("Filtros combinados: recortan mas que cada uno",
                both > 0 && both < mythic.total && both < cheap.total);
        System.out.printf(java.util.Locale.ROOT,
                "        (catalogo %d | miticas %d | coste 1 %d | ambas %d)%n",
                all, mythic.total, cheap.total, both);
    }

    /**
     * Buscar en el texto de reglas encuentra lo que el nombre no.
     *
     * <p>Es la diferencia entre buscar una carta que ya conoces y buscar una
     * carta que HAGA algo, que es lo que se pregunta montando un mazo.
     */
    private static void rulesTextSearchFinds() {
        final DeckEditor editor = DeckEditor.createNew(NeoFormat.ESTANDAR, "texto");

        final long t0 = System.currentTimeMillis();
        final int byName = editor.find("flying", false, null, 5000, false).total;
        final int byText = editor.find("flying", false, null, 5000, true).total;
        final long ms = System.currentTimeMillis() - t0;

        System.out.printf(java.util.Locale.ROOT,
                "        (\"flying\": %d por nombre y tipo, %d mirando el texto, %d ms)%n",
                byName, byText, ms);
        check("Texto de reglas: encuentra MUCHAS mas que el nombre", byText > byName * 10);
        // Nunca menos: la busqueda por texto incluye la del nombre.
        check("Texto de reglas: no pierde ninguna de las de antes", byText >= byName);
        check("Texto de reglas: sigue siendo instantanea", ms < 3000);

        // ELIGIENDO COMANDANTE TAMBIEN (Discord, 11-10-2026: "defender" solo
        // encontraba comandantes con defender en el NOMBRE). Arcades, the
        // Strategist lo dice en su texto y no en su nombre.
        final DeckEditor cmd = DeckEditor.createNew(NeoFormat.COMMANDER, "texto-comandante");
        final java.util.function.Predicate<PaperCard> arcades =
                c -> "Arcades, the Strategist".equals(c.getName());
        check("Comandante: sin texto de reglas, 'defender' no encuentra a Arcades",
                cmd.commanderCandidates("defender", 5000, null, false).stream().noneMatch(arcades));
        check("Comandante: con texto de reglas, si",
                cmd.commanderCandidates("defender", 5000, null, true).stream().anyMatch(arcades));
        // Y los filtros de la barra (aqui, solo blancas): antes no hacian nada.
        final List<PaperCard> white = cmd.commanderCandidates("", 5000,
                c -> c.getRules().getColorIdentity().isMonoColor()
                        && c.getRules().getColorIdentity().hasWhite(), false);
        check("Comandante: el filtro de la barra se aplica",
                !white.isEmpty() && white.stream().allMatch(
                        c -> c.getRules().getColorIdentity().hasWhite()));
        check("Comandante: 'golgari' encuentra la identidad, como el catalogo",
                cmd.commanderCandidates("golgari", 5000).stream().anyMatch(
                        c -> "Meren of Clan Nel Toth".equals(c.getName())));
    }

    /**
     * Las estadisticas del mazo tienen que cuadrar con el mazo.
     *
     * <p>Un numero mal en un panel de estadisticas no se nota: parece un dato.
     * Aqui se monta un mazo del que se sabe la respuesta de antemano.
     */
    private static void deckStatsAddUp() {
        final DeckEditor editor = DeckEditor.createNew(NeoFormat.ESTANDAR, "numeros");

        // 4 Lightning Bolt ({R}) y 10 Mountain: 4 simbolos rojos, 10 tierras,
        // y coste medio 1 (las tierras no cuentan).
        editor.add(card("Lightning Bolt"), 4);
        editor.add(card("Mountain"), 10);

        final int[] pips = editor.colourPips();
        check("Estadisticas: 4 simbolos rojos", pips[3] == 4);
        check("Estadisticas: y ninguno de los otros colores",
                pips[0] == 0 && pips[1] == 0 && pips[2] == 0 && pips[4] == 0);
        check("Estadisticas: 10 tierras", editor.landCount() == 10);
        check("Estadisticas: coste medio 1 (sin contar tierras)",
                Math.abs(editor.averageCmc() - 1.0) < 0.001);

        // Que colores DAN las tierras (LandColours).
        check("Tierras: diez montanyas dan 10 de rojo y nada mas",
                java.util.Arrays.equals(editor.landColours(), new int[] {0, 0, 0, 10, 0}));
        editor.add(card("Steam Vents"), 1);
        editor.add(card("City of Brass"), 1);
        editor.add(card("Karplusan Forest"), 1);
        editor.add(card("Evolving Wilds"), 1);
        // Doble por tipos (UR), dolorosa (RG) y la que da cualquiera, que en un
        // mazo solo rojo cuenta como roja. La que busca tierras, nada.
        check("Tierras: dobles en sus dos colores, 'cualquiera' en los del mazo: "
                        + java.util.Arrays.toString(editor.landColours()),
                java.util.Arrays.equals(editor.landColours(), new int[] {0, 1, 0, 13, 1}));

        // Una carta con DOS simbolos del mismo color cuenta dos veces: es todo
        // el sentido de contar simbolos en vez de cartas.
        final PaperCard twoRed = card("Goblin Chainwhirler");
        if (twoRed != null) {
            final int before = editor.colourPips()[3];
            editor.add(twoRed, 1);
            final int after = editor.colourPips()[3];
            System.out.printf(java.util.Locale.ROOT,
                    "        (Goblin Chainwhirler suma %d simbolos rojos)%n", after - before);
            check("Estadisticas: una carta de {R}{R}{R} suma 3, no 1", after - before == 3);
        }
    }

    /**
     * "Todas foil" (Discord, 03-10-2026): todo el mazo de golpe, comandante
     * incluido, y vuelta atras; y sin cambiar ni la edicion ni el numero de
     * copias de nada.
     */
    private static void foilAllAtOnce() {
        final DeckEditor editor = DeckEditor.createNew(NeoFormat.COMMANDER, "foil");
        editor.setCommander(card("Krenko, Mob Boss"));
        editor.add(card("Lightning Bolt"), 1);
        editor.add(card("Mountain"), 5);
        final int before = editor.getDeck().getMain().countAll();
        check("Todas foil: un mazo nuevo no es todo foil", !editor.isAllFoil());
        final int changed = editor.setAllFoil(true);
        check("Todas foil: cambian las 7 copias (" + changed + ")", changed == 7);
        check("Todas foil: ahora lo es entero, comandante incluido", editor.isAllFoil());
        boolean commanderFoil = true;
        for (final java.util.Map.Entry<PaperCard, Integer> e : editor.getDeck().get(forge.deck.DeckSection.Commander)) {
            commanderFoil &= e.getKey().isFoil();
        }
        check("Todas foil: el comandante tambien", commanderFoil);
        check("Todas foil: las mismas cartas en el principal", editor.getDeck().getMain().countAll() == before);
        editor.setAllFoil(false);
        boolean anyFoil = false;
        for (final java.util.Map.Entry<PaperCard, Integer> e : editor.getDeck().getMain()) {
            anyFoil |= e.getKey().isFoil();
        }
        check("Todas foil: quitarlo las deja normales otra vez", !anyFoil && !editor.isAllFoil());

        // Quest y aventura (Ana, 03-10-2026): "solo se ponga foil si tienes
        // foil, sino no". Tienes el Rayo normal y el Shock foil; de la Montana,
        // ninguna foil. Las basicas son la trampa: el contexto de la aventura
        // contesta null ("cualquier arte") y eso no puede valer para el brillo.
        final PaperCard bolt = card("Lightning Bolt");
        final PaperCard shock = card("Shock");
        final PaperCard mountain = card("Mountain");
        final DeckEditor quest = new DeckEditor(new OwnedPrintings(java.util.Map.of(
                bolt.getName(), List.of(bolt),
                shock.getName(), List.of(shock, shock.getFoiled()))),
                new Deck("coleccion"));
        quest.add(bolt, 1);
        quest.add(shock, 1);
        quest.add(mountain, 3);
        check("Todas foil en tu coleccion: es limitado", quest.isLimited());
        check("Todas foil en tu coleccion: el mazo tiene las 5 cartas de la prueba",
                quest.getDeck().getMain().countAll() == 5);
        final int owned = quest.setAllFoil(true);
        int foils = 0;
        boolean boltFoil = false;
        boolean mountainFoil = false;
        for (final java.util.Map.Entry<PaperCard, Integer> c : quest.getDeck().getMain()) {
            if (c.getKey().isFoil()) {
                foils += c.getValue();
                boltFoil |= c.getKey().getName().equals(bolt.getName());
                mountainFoil |= c.getKey().getName().equals(mountain.getName());
            }
        }
        check("Todas foil en tu coleccion: solo el Shock, que lo tienes foil (" + owned + ")",
                owned == 1 && foils == 1);
        check("Todas foil en tu coleccion: el Rayo normal se queda normal", !boltFoil);
        check("Todas foil en tu coleccion: la basica tampoco, aunque su arte sea libre", !mountainFoil);
        check("Foil de una carta: la misma regla (Shock si, Rayo y Montana no)",
                !quest.canFoil(bolt) && !quest.canFoil(mountain)
                        && editor.canFoil(mountain));
    }

    /** Una coleccion con los artes que has abierto, y las basicas libres (como la aventura). */
    private static final class OwnedPrintings implements DeckContext {

        private final java.util.Map<String, List<PaperCard>> printings;

        OwnedPrintings(final java.util.Map<String, List<PaperCard>> printings) {
            this.printings = printings;
        }

        @Override
        public String getLabel() {
            return "Quest";
        }

        @Override
        public forge.deck.DeckFormat deckFormat() {
            return forge.game.GameType.Constructed.getDeckFormat();
        }

        @Override
        public forge.util.storage.IStorage<Deck> storage() {
            return new forge.util.storage.StorageBase<>("quest", "quest", new java.util.HashMap<>());
        }

        @Override
        public List<PaperCard> pool() {
            final List<PaperCard> out = new java.util.ArrayList<>();
            printings.values().forEach(out::addAll);
            return out;
        }

        @Override
        public int owned(final PaperCard card) {
            return Integer.MAX_VALUE;
        }

        @Override
        public List<PaperCard> printingsOf(final PaperCard card) {
            if (card.getRules().getType().isBasicLand()) {
                return null;
            }
            return printings.getOrDefault(card.getName(), List.of());
        }
    }

    /** En Commander no puede haber dos copias de nada que no sea tierra basica. */
    private static void commanderIsSingleton() {
        final DeckEditor editor = DeckEditor.createNew(NeoFormat.COMMANDER, "prueba");
        final PaperCard solRing = card("Sol Ring");

        check("Commander: la primera copia entra", editor.add(solRing, 1) == 1);
        check("Commander: la segunda NO entra", editor.add(solRing, 1) == 0);
        check("Commander: sigue habiendo una sola", editor.countOf(solRing) == 1);
        check("Commander: y lo explica",
                editor.rejectionReason(solRing) != null);
    }

    /**
     * Las Atracciones van a su mazo aparte, no al principal (Discord,
     * 07-11-2026: Myra the Magnificent). Y el motor las valida alli.
     */
    private static void attractionsGoApart() {
        final DeckEditor editor = DeckEditor.createNew(NeoFormat.COMMANDER, "prueba");
        final PaperCard balloon = card("Balloon Stand");
        check("Atracciones: Balloon Stand es de su mazo aparte",
                DeckEditor.extraSectionOf(balloon) == forge.deck.DeckSection.Attractions);
        check("Atracciones: Sol Ring no", DeckEditor.extraSectionOf(card("Sol Ring")) == null);
        boolean inCatalogue = false;
        final CardIndex index = CardIndex.get();
        for (int i = 0; i < index.size() && !inCatalogue; i++) {
            inCatalogue = "Balloon Stand".equals(index.cardAt(i).getName());
        }
        check("Atracciones: salen en el catalogo", inCatalogue);
        check("Atracciones: entra", editor.add(balloon, 1) == 1);
        check("Atracciones: y no cuenta en el principal", editor.mainCount() == 0
                && editor.extraCount(forge.deck.DeckSection.Attractions) == 1);
        check("Atracciones: una de cada", editor.add(balloon, 1) == 0);
        check("Atracciones: con una sola, el motor pide diez",
                String.valueOf(forge.deck.DeckFormat.Commander.getAttractionDeckConformanceProblem(
                        editor.getDeck())).contains("10"));
        editor.remove(balloon, 1);
        check("Atracciones: se quita de su mazo", editor.extraCount(forge.deck.DeckSection.Attractions) == 0);

        // Y las hojas de pegatinas (Discord, 07-11-2026: "_____ Goblin").
        final PaperCard sheet = card("Ancestral Hot Dog Minotaur");
        check("Pegatinas: una hoja es de su mazo aparte",
                DeckEditor.extraSectionOf(sheet) == forge.deck.DeckSection.Stickers);
        boolean sheetInCatalogue = false;
        for (int i = 0; i < index.size() && !sheetInCatalogue; i++) {
            sheetInCatalogue = "Ancestral Hot Dog Minotaur".equals(index.cardAt(i).getName());
        }
        check("Pegatinas: salen en el catalogo", sheetInCatalogue);
        check("Pegatinas: entra, y no cuenta en el principal", editor.add(sheet, 1) == 1
                && editor.mainCount() == 0 && editor.extraCount(forge.deck.DeckSection.Stickers) == 1);
        check("Pegatinas: una de cada", editor.add(sheet, 1) == 0);
        check("Pegatinas: con una sola, el motor pide diez",
                String.valueOf(forge.deck.DeckFormat.Commander.getStickerSheetConformanceProblem(
                        editor.getDeck())).contains("10"));
        editor.remove(sheet, 1);
        check("Pegatinas: se quita de su mazo", editor.extraCount(forge.deck.DeckSection.Stickers) == 0);
    }

    /**
     * Los esquemas y los planos van a su mazo aparte, en cualquier formato y
     * sin mirar la identidad (Discord, 03-12-2026: "how do you make a custom
     * scheme deck in the app"). Y el mazo sigue siendo el mismo para el motor.
     */
    private static void schemesAndPlanesGoApart() {
        final forge.deck.DeckSection schemes = forge.deck.DeckSection.Schemes;
        final forge.deck.DeckSection planes = forge.deck.DeckSection.Planes;
        final PaperCard scheme = card("Behold the Power of Destruction");
        final PaperCard plane = card("Academy at Tolaria West");
        final PaperCard phenomenon = card("Chaotic Aether");
        check("Esquemas: un esquema es de su mazo aparte", DeckEditor.extraSectionOf(scheme) == schemes);
        check("Planos: un plano y un fenomeno, del suyo",
                DeckEditor.extraSectionOf(plane) == planes && DeckEditor.extraSectionOf(phenomenon) == planes);
        boolean schemeIn = false;
        boolean planeIn = false;
        final CardIndex index = CardIndex.get();
        for (int i = 0; i < index.size(); i++) {
            final String n = index.cardAt(i).getName();
            schemeIn |= scheme.getName().equals(n);
            planeIn |= plane.getName().equals(n);
        }
        check("Esquemas y planos: salen en el catalogo", schemeIn && planeIn);

        // En Commander, con un comandante mono-rojo: no tienen color, entran.
        final DeckEditor editor = DeckEditor.createNew(NeoFormat.COMMANDER, "prueba");
        editor.setCommander(card("Krenko, Mob Boss"));
        check("Esquemas: entra en Commander", editor.add(scheme, 1) == 1);
        check("Esquemas: y no cuenta en el principal",
                editor.mainCount() == 0 && editor.extraCount(schemes) == 1);
        check("Esquemas: dos copias si", editor.add(scheme, 1) == 1);
        check("Esquemas: la tercera no", editor.add(scheme, 1) == 0 && editor.rejectionReason(scheme) != null);
        check("Esquemas: con dos, avisa de que faltan 18",
                String.valueOf(editor.extraSectionWarning(schemes)).contains("18"));
        check("Planos: entra", editor.add(plane, 1) == 1 && editor.extraCount(planes) == 1);
        check("Planos: uno de cada", editor.add(plane, 1) == 0);
        check("Planos: un fenomeno, dos", editor.add(phenomenon, 2) == 2);
        check("Esquemas y planos: el motor no los cuenta en el mazo",
                editor.getDeck().getAllCardsInASinglePool().countAll() == 1);

        // Con 20, Archenemy usa los del mazo y el aviso se va.
        int added = 0;
        for (final PaperCard c : forge.model.FModel.getArchenemyCards().toFlatList()) {
            if (editor.extraCount(schemes) >= 20) {
                break;
            }
            if (!c.getName().equals(scheme.getName())) {
                added += editor.add(c, 1);
            }
        }
        check("Esquemas: con 20, sin aviso", editor.extraCount(schemes) == 20
                && editor.extraSectionWarning(schemes) == null);
        check("Esquemas: Archenemy usa los del mazo",
                forge.neo.match.Archenemy.schemesFor(editor.getDeck()).contains(scheme));

        // Y en un construido con pozo de cartas (Estandar), tambien.
        final DeckEditor standard = DeckEditor.createNew(NeoFormat.STANDARD, "prueba");
        check("Esquemas: entran tambien en Estandar", standard.add(scheme, 1) == 1
                && standard.rejectionReason(plane) == null);
        editor.remove(scheme, 2);
        check("Esquemas: se quitan de su mazo", editor.extraCount(schemes) == 18 && added == 18);
    }

    /** Con comandante puesto, lo que no encaje en su identidad se rechaza. */
    private static void commanderColourIdentity() {
        final DeckEditor editor = DeckEditor.createNew(NeoFormat.COMMANDER, "prueba");
        // Un comandante mono-rojo: nada azul deberia poder entrar.
        check("Commander: se acepta un comandante legal",
                editor.setCommander(card("Krenko, Mob Boss")));

        check("Commander: una carta roja entra",
                editor.add(card("Lightning Bolt"), 1) == 1);
        check("Commander: una carta azul NO entra",
                editor.add(card("Counterspell"), 1) == 0);
        // Contra el texto del idioma en uso, no contra el castellano: la
        // bateria se pasa en el idioma que tenga puesto el jugador.
        check("Commander: y dice que es por la identidad de color",
                String.valueOf(editor.rejectionReason(card("Counterspell"))).equals(
                        forge.neo.NeoText.get("reject.identity",
                                forge.neo.card.CardText.nameOf(card("Counterspell")))));
    }

    /**
     * Clara Oswald con un Doctor: "choose a color" le da al mazo UN color mas,
     * y el motor lo acepta al guardar. El editor no lo sabia y no dejaba
     * guardar (itch.io, 30-09-2026).
     */
    private static void wildColourCompanion() {
        final DeckEditor editor = DeckEditor.createNew(NeoFormat.COMMANDER, "prueba");
        check("Clara: entra el Doctor (UR)", editor.setCommander(card("The Twelfth Doctor")));
        check("Clara: entra Clara como companera", editor.setCommander(card("Clara Oswald")));
        check("Clara: son dos comandantes", editor.commanders().size() == 2);
        check("Clara: una verde entra (el color comodin)",
                editor.add(card("Llanowar Elves"), 1) == 1);
        check("Clara: otra verde tambien", editor.add(card("Growth Spiral"), 1) == 1);
        check("Clara: pero una negra ya NO (el comodin es uno)",
                editor.add(card("Doom Blade"), 1) == 0);
        check("Clara: el editor no marca nada", editor.illegalCards().isEmpty());
        final String engine = forge.deck.DeckFormat.Commander.getDeckConformanceProblem(editor.getDeck());
        check("Clara: y el motor tampoco se queja de la identidad",
                engine == null || !engine.contains("color identity"));
    }

    /** Las tierras basicas no tienen limite en ningun formato. */
    private static void basicLandsAreUnlimited() {
        final DeckEditor editor = DeckEditor.createNew(NeoFormat.COMMANDER, "prueba");
        check("Commander: 30 Montanyas entran aunque sea singleton",
                editor.add(card("Mountain"), 30) == 30);
    }

    /** En Estandar caben cuatro copias, la quinta no. */
    private static void constructedAllowsFour() {
        final DeckEditor editor = DeckEditor.createNew(NeoFormat.ESTANDAR, "prueba");
        final PaperCard c = card("Llanowar Elves");
        check("Estandar: entran 4 copias", editor.add(c, 4) == 4);
        check("Estandar: la quinta no", editor.add(c, 1) == 0);
        check("Estandar: pedir 10 mete solo las que caben",
                DeckEditor.createNew(NeoFormat.ESTANDAR, "x").add(c, 10) == 4);
    }

    /**
     * El banquillo cuenta para el limite de copias. Y otra impresion tambien.
     *
     * <p>Las dos cosas salieron del mismo fallo, jugando: un preconstruido de
     * la aventura trae tres Experimental Frenzy en un banquillo que ninguna
     * pantalla ensenya, el editor dejaba meter tres mas en el principal, y el
     * mazo se quedaba con seis y <b>sin poder jugarse</b> — con solo tres a la
     * vista.
     *
     * <p>La causa es que se contaba por impresion y solo en el principal,
     * mientras {@code DeckFormat.getDeckConformanceProblem} agrupa por
     * <b>nombre</b> sobre {@code getAllCardsInASinglePool()}, que suma el
     * banquillo. Aqui se comprueba la parte que no depende de la aventura: en
     * un mazo cualquiera de Estandar, cuatro copias en el banquillo dejan sitio
     * para cero en el principal.
     *
     * <p>Y que quitarlas empiece por el banquillo, que es lo que hace que el
     * jugador pueda salir del atolladero: si se quitara del principal se le
     * vaciaria justo lo que esta mirando para dejar intacto lo que no puede
     * abrir.
     */
    private static void sideboardCountsTowardsTheLimit() {
        final PaperCard c = card("Llanowar Elves");

        // 4 en el banquillo: en el principal ya no cabe ninguna.
        final Deck withSide = new Deck("banquillo");
        withSide.getOrCreate(forge.deck.DeckSection.Sideboard).add(c, 4);
        final DeckEditor editor = new DeckEditor(NeoFormat.ESTANDAR, withSide);
        check("Estandar: el banquillo cuenta (4 fuera -> el editor cuenta 4)",
                editor.countOf(c) == 4);
        check("Estandar: y con 4 en el banquillo no entra ninguna mas",
                editor.add(c, 1) == 0);

        // Y con 2 + 3 = 5, se marca y se arregla quitando del BANQUILLO.
        final Deck over = new Deck("pasado");
        over.getMain().add(c, 2);
        over.getOrCreate(forge.deck.DeckSection.Sideboard).add(c, 3);
        final DeckEditor fix = new DeckEditor(NeoFormat.ESTANDAR, over);
        check("Estandar: 2 + 3 son 5 copias y se marcan",
                fix.illegalCards().stream().anyMatch(x -> x.getName().equals(c.getName())));
        fix.removeIllegal();
        check("Estandar: al arreglarlo quedan 4", fix.countOf(c) == 4);
        check("Estandar: y las que se quitan salen del banquillo, no del principal",
                over.getMain().count(c) == 2
                        && over.get(forge.deck.DeckSection.Sideboard).count(c) == 2);

        // Otra IMPRESION de la misma carta es la misma carta.
        final List<PaperCard> arts = FModel.getMagicDb().getCommonCards().getAllCards(c);
        if (arts.size() >= 2) {
            final Deck twoArts = new Deck("artes");
            twoArts.getMain().add(arts.get(0), 4);
            final DeckEditor mixed = new DeckEditor(NeoFormat.ESTANDAR, twoArts);
            check("Estandar: 4 de una edicion y el editor cuenta 4 mirando la otra",
                    mixed.countOf(arts.get(1)) == 4);
            check("Estandar: y no deja meter una quinta con otro arte",
                    mixed.add(arts.get(1), 1) == 0);

            // Arte por copia (Discord, 06-10-2026: nueve Nazgul con nueve artes).
            final int one = mixed.switchPrinting(arts.get(0), arts.get(1), 1);
            check("Arte por copia: cambia UNA copia, y quedan 3 de un arte y 1 del otro, 4 por nombre",
                    one == 1 && twoArts.getMain().count(arts.get(0)) == 3
                            && twoArts.getMain().count(arts.get(1)) == 1 && mixed.countOf(arts.get(0)) == 4);
            check("Arte por copia: no se puede cambiar una que no esta en el mazo",
                    mixed.switchPrinting(arts.size() > 2 ? arts.get(2) : arts.get(1), arts.get(0), 1) == 0
                            || arts.size() <= 2);
            Deck back = null;
            try {
                final java.io.File tmp = java.io.File.createTempFile("neocheck-arts", ".dck");
                forge.deck.io.DeckSerializer.writeDeck(twoArts, tmp);
                back = forge.deck.io.DeckSerializer.fromFile(tmp);
                tmp.delete();
            } catch (final java.io.IOException e) {
                System.out.println("  no se pudo escribir el mazo de prueba: " + e);
            }
            check("Arte por copia: se guarda y se lee con los dos artes",
                    back != null && back.getMain().count(arts.get(0)) == 3 && back.getMain().count(arts.get(1)) == 1);
            check("Arte por copia: cambiar todas las de un arte no toca las del otro",
                    mixed.switchPrinting(arts.get(1), arts.get(0)) == 1
                            && twoArts.getMain().count(arts.get(0)) == 4);
        }
        // Un banquillo de mas en Commander (Discord, 06-10-2026): se ve que sobra
        // y se vacia, y el motor deja de quejarse de el.
        final Deck bigSide = new Deck("banquillo");
        bigSide.getOrCreate(forge.deck.DeckSection.Sideboard).add(
                FModel.getMagicDb().getCommonCards().getCard("Plains"), 15);
        final DeckEditor sideEd = new DeckEditor(NeoFormat.COMMANDER, bigSide);
        final java.util.List<java.util.Map.Entry<PaperCard, Integer>> seen = sideEd.sideboardCards();
        final boolean movedToMain = sideEd.moveSideboardToMain(seen.isEmpty() ? null : seen.get(0).getKey());
        check("Banquillo: se ve (1 fila, 15) y se puede pasar una al mazo",
                seen.size() == 1 && seen.get(0).getValue() == 15 && movedToMain
                        && bigSide.getMain().countAll() == 1 && sideEd.sideboardCards().get(0).getValue() == 14);
        // Y meter: del mazo al banquillo, y del catalogo directo al banquillo.
        final boolean back = sideEd.moveMainToSideboard(seen.get(0).getKey());
        final String added = sideEd.addToSideboard(FModel.getMagicDb().getCommonCards().getCard("Sol Ring"));
        check("Banquillo: una del mazo vuelve al banquillo y se anyade otra del catalogo",
                back && added == null && bigSide.getMain().countAll() == 0
                        && bigSide.get(forge.deck.DeckSection.Sideboard).countAll() == 16);
        // Un mazo que no se puede leer se aparta, no se borra.
        try {
            final java.io.File dir = java.nio.file.Files.createTempDirectory("neocheck-roto").toFile();
            final java.io.File good = new java.io.File(dir, "bueno.dck");
            final java.io.File bad = new java.io.File(dir, "roto.dck");
            java.nio.file.Files.writeString(good.toPath(), "[metadata]\nName=bueno\n[Main]\n4 Plains\n");
            java.nio.file.Files.write(bad.toPath(), new byte[] {(byte) 0xEF, (byte) 0xBB, (byte) 0xBF, 'x'});
            final java.util.List<String> moved = BrokenDecks.quarantine(dir);
            BrokenDecks.takePending();
            check("Mazo roto: se aparta (roto.dck -> roto.dck.roto) y el bueno se queda",
                    moved.equals(java.util.List.of("roto.dck")) && good.isFile() && !bad.exists()
                            && new java.io.File(dir, "roto.dck.roto").isFile());
            for (final java.io.File f : dir.listFiles()) {
                f.delete();
            }
            dir.delete();
        } catch (final java.io.IOException e) {
            check("Mazo roto: no se pudo preparar la prueba (" + e + ")", false);
        }
        bigSide.getMain().clear();
        bigSide.get(forge.deck.DeckSection.Sideboard).clear();
        bigSide.get(forge.deck.DeckSection.Sideboard).add(seen.get(0).getKey(), 14);
        bigSide.get(forge.deck.DeckSection.Sideboard).add(seen.get(0).getKey(), 1);
        final int overflow = sideEd.sideboardOverflow();
        final int cleared = sideEd.clearSideboard();
        final String after = String.valueOf(forge.game.GameType.Commander.getDeckFormat()
                .getDeckConformanceProblem(bigSide));
        check("Banquillo: 15 en Commander sobran 5; se vacia y el motor ya no se queja del banquillo",
                overflow == 5 && cleared == 15 && sideEd.sideboardOverflow() == 0
                        && !after.toLowerCase(java.util.Locale.ROOT).contains("sideboard"));
        // Treinta llanuras, quince de cada arte (Ana, 06-10-2026).
        final PaperCard plains = FModel.getMagicDb().getCommonCards().getCard("Plains");
        final List<PaperCard> plainsArts = FModel.getMagicDb().getCommonCards().getAllCards(plains);
        if (plainsArts.size() >= 2) {
            final Deck lands = new Deck("llanuras");
            lands.getMain().add(plainsArts.get(0), 30);
            final DeckEditor basics = new DeckEditor(NeoFormat.ESTANDAR, lands);
            final int moved = basics.switchPrinting(plainsArts.get(0), plainsArts.get(1), 15);
            check("Arte por copia: 30 llanuras, 15 de un arte y 15 de otro",
                    moved == 15 && lands.getMain().count(plainsArts.get(0)) == 15
                            && lands.getMain().count(plainsArts.get(1)) == 15 && basics.countOf(plains) == 30);
        }
    }

    /**
     * Estandar es un mazo de 60 cartas y SIN comandante.
     *
     * <p>Las dos mitades hacen falta. Que el minimo sea 60 lo contesta el motor
     * ({@code DeckFormat.Constructed}) y no lo escribimos nosotros, pero si algo
     * de la interfaz lo diera por 40 o por 100 no habria forma de enterarse
     * hasta intentar jugar. Y lo del comandante no es cosmetico: es lo que
     * decide si la pantalla ensenya el boton de elegirlo, la fila de la zona de
     * mando y el marco dorado de la portada.
     */
    private static void constructedIsSixtyAndHasNoCommander() {
        final DeckEditor editor = DeckEditor.createNew(NeoFormat.ESTANDAR, "sesenta");
        check("Estandar: el formato NO lleva comandante", !editor.usesCommander());
        check("Estandar: y el motor tampoco lo pide",
                !NeoFormat.ESTANDAR.deckFormat().hasCommander());

        // Ni aunque se lo pidas: un legendario no puede ser comandante aqui.
        check("Estandar: no se puede nombrar comandante",
                !editor.setCommander(card("Krenko, Mob Boss"))
                        && editor.commanders().isEmpty());

        final PaperCard land = card("Mountain");
        editor.add(land, 59);
        check("Estandar: con 59 cartas el mazo aun no vale",
                editor.mainCount() == 59 && !editor.isPlayable());
        final String falta = editor.problem();
        check("Estandar: y el motor dice que faltan para 60",
                falta != null && falta.contains("60"));

        editor.add(land, 1);
        check("Estandar: con 60 ya se puede jugar",
                editor.mainCount() == 60 && editor.isPlayable());

        // Y no hay techo por arriba: 60 es un minimo, no una talla.
        editor.add(land, 5);
        check("Estandar: 65 tambien vale (60 es minimo, no maximo)",
                editor.mainCount() == 65 && editor.isPlayable());
    }

    /**
     * Que "que le falta al mazo" salga en el idioma en que se juega.
     *
     * <p>El motor compone esas frases a mano y sin {@code Localizer}, asi que
     * llegan en ingles siempre. Se reconocen desde fuera ({@link DeckProblem}),
     * y lo que importa comprobar son las dos mitades: que lo conocido se
     * traduzca <b>quedandose con el numero</b>, y que lo desconocido pase tal
     * cual — traducir a ciegas una frase que no se ha visto nunca es la forma
     * de acabar diciendo otra cosa.
     */
    private static void deckProblemsAreTranslated() {
        // Se compara con NUESTRO texto del idioma en uso, no con "distinto del
        // ingles": jugando en ingles la frase traducida puede ser identica a
        // la del motor, y la comprobacion salia en rojo sin que nada fallara
        // (28-09-2026, con el juego puesto en ingles).
        final String menos = DeckProblem.translate("should have at least 60 cards");
        check("Problema del mazo: 'al menos 60' se traduce",
                menos.equals(forge.neo.NeoText.get("deck.problem.atLeast", "60")));

        final String mas = DeckProblem.translate("should have no more than 100 cards");
        check("Problema del mazo: 'no mas de 100' se traduce",
                mas.equals(forge.neo.NeoText.get("deck.problem.atMost", "100")));

        final String copias =
                DeckProblem.translate("must not contain more than 4 copies of the card Lightning Bolt");
        check("Problema del mazo: las copias de mas se traducen y dicen la carta",
                copias.equals(forge.neo.NeoText.get("deck.problem.copies", "4", "Lightning Bolt"))
                        && copias.contains("Lightning Bolt"));

        final String id = DeckProblem.translate(
                "contains one or more cards that do not match the commanders color identity:"
                + System.lineSeparator() + "Lightning Bolt");
        check("Problema del mazo: la identidad de color se traduce",
                id.startsWith(forge.neo.NeoText.get("deck.problem.identity")));
        check("Problema del mazo: y NO se come la lista de cartas",
                id.contains("Lightning Bolt"));

        // Las dos de Oathbreaker, que son las que mas se leen ahi: salen en
        // cuanto abres un mazo nuevo y no se van hasta llenar los dos huecos.
        final String sinOath = DeckProblem.translate("is missing an oathbreaker");
        check("Problema del mazo: 'sin oathbreaker' se traduce",
                sinOath.equals(forge.neo.NeoText.get("deck.problem.noOathbreaker")));
        final String sinSpell = DeckProblem.translate("is missing a signature spell");
        check("Problema del mazo: 'sin hechizo insignia' se traduce",
                sinSpell.equals(forge.neo.NeoText.get("deck.problem.noSignature")));

        // Lo que no conocemos, intacto. Ni traducido a medias ni tragado.
        final String raro = "contains the nonexisting card Blorble";
        check("Problema del mazo: lo desconocido pasa tal cual",
                raro.equals(DeckProblem.translate(raro)));
        check("Problema del mazo: null sigue siendo null",
                DeckProblem.translate(null) == null);

        // Y por el camino de verdad, no solo sobre la funcion suelta.
        final DeckEditor editor = DeckEditor.createNew(NeoFormat.ESTANDAR, "idioma-problema");
        final String real = editor.problem();
        check("Problema del mazo: el editor lo devuelve ya traducido",
                real != null && real.equals(forge.neo.NeoText.get("deck.problem.atLeast", "60")));
    }

    /** Cambiar de comandante detecta lo que se ha quedado fuera. */
    private static void changingCommanderFindsIllegalCards() {
        final DeckEditor editor = DeckEditor.createNew(NeoFormat.COMMANDER, "prueba");
        editor.setCommander(card("Krenko, Mob Boss"));
        editor.add(card("Lightning Bolt"), 1);
        check("Con el comandante rojo el mazo esta limpio",
                editor.illegalCards().isEmpty());

        // Al cambiar a un comandante verde, el Rayo se queda fuera.
        editor.setCommander(card("Ezuri, Renegade Leader"));
        final List<PaperCard> bad = editor.illegalCards();
        check("Al cambiar de comandante se detecta la carta que ya no cabe",
                bad.size() == 1 && bad.get(0).getName().equals("Lightning Bolt"));
        check("Y se puede quitar", editor.removeIllegal() == 1);
        check("Despues el mazo esta limpio", editor.illegalCards().isEmpty());
    }

    /**
     * El buscador tiene que responder mientras se teclea.
     *
     * <p>El editor viejo de Forge se arrastraba, y es el motivo por el que este
     * trabaja sobre {@code getUniqueCards()} (una impresion por carta) en vez de
     * sobre las 95.000 impresiones. Aqui se mide, para que no se degrade sin que
     * nadie se entere.
     */
    private static void searchIsFastEnough() {
        final DeckEditor editor = DeckEditor.createNew(NeoFormat.COMMANDER, "prueba");
        editor.setCommander(card("Krenko, Mob Boss"));

        final String[] queries = {"s", "so", "sol", "sol ", "sol r", "goblin", "lightning"};
        long worst = 0;
        for (final String q : queries) {
            final long t0 = System.nanoTime();
            editor.search(q, true, null, 60);
            final long ms = (System.nanoTime() - t0) / 1_000_000;
            worst = Math.max(worst, ms);
            System.out.printf("       busqueda \"%s\": %d ms%n", q, ms);
        }
        check("El buscador responde en menos de 150 ms por tecla", worst < 150);

        final long t0 = System.nanoTime();
        final int printings = editor.printingsOf(card("Sol Ring")).size();
        final long ms = (System.nanoTime() - t0) / 1_000_000;
        System.out.printf("       %d ediciones de Sol Ring en %d ms%n", printings, ms);
        check("Las ediciones de UNA carta se traen al instante", ms < 50 && printings > 1);
    }

    /**
     * De donde saca el importador al comandante.
     *
     * <p>Las dos convenciones que se usan por ahi, y las dos han fallado:
     *
     * <ul>
     *   <li><b>Un bloque suelto al final</b>, sin etiqueta (Archidekt, Arena).
     *       Eso ya lo traducia {@code withSectionHeaders}.</li>
     *   <li><b>{@code SIDEBOARD:}</b>, que es lo que exporta Moxfield — y ahi
     *       es donde mete a los comandantes. Ese encabezado <b>si</b> lo
     *       reconoce Forge, asi que el traductor se apartaba y el mazo entraba
     *       SIN comandante: se quedaba el de antes. Con un comandante viejo
     *       mono blanco y una lista de cuatro colores, se rechazaba media
     *       lista "por identidad de color" y nada apuntaba al culpable.</li>
     * </ul>
     */
    private static void importFindsTheCommander() {
        final String moxfield = String.join(System.lineSeparator(),
                "1 Sol Ring",
                "1 Counterspell",
                "1 Island",
                "",
                "SIDEBOARD:",
                "1 Yarok, the Desecrated");
        final DeckImporter.Result fromSide = DeckImporter.importCommander(moxfield, "prueba");
        System.out.printf(java.util.Locale.ROOT,
                "        (SIDEBOARD: mazo=%s comandantes=%s principal=%d banquillo=%d aceptadas=%d desconocidas=%d %s)%n",
                fromSide.deck != null,
                fromSide.deck == null ? "-" : fromSide.deck.getCommanders(),
                fromSide.deck == null ? -1 : DeckImporter.sectionSize(fromSide.deck, forge.deck.DeckSection.Main),
                fromSide.deck == null ? -1 : DeckImporter.sectionSize(fromSide.deck, forge.deck.DeckSection.Sideboard),
                fromSide.accepted, fromSide.unknown, fromSide.problems);
        check("Importar: el comandante del SIDEBOARD se reconoce",
                fromSide.deck != null && fromSide.deck.getCommanders().size() == 1
                        && fromSide.deck.getCommanders().get(0).getName()
                                .equals("Yarok, the Desecrated"));
        check("Importar: y el resto se queda en el mazo",
                fromSide.deck != null && fromSide.deck.getMain().countAll() == 3);

        final String loose = String.join(System.lineSeparator(),
                "1 Sol Ring",
                "1 Counterspell",
                "",
                "1 Yarok, the Desecrated");
        final DeckImporter.Result fromBlock = DeckImporter.importCommander(loose, "prueba");
        check("Importar: el comandante suelto al final sigue funcionando",
                fromBlock.deck != null && fromBlock.deck.getCommanders().size() == 1);

        // Y un banquillo DE VERDAD (sellado, draft) no se confunde con la zona
        // de mando: si tiene mas de dos cartas, se queda donde esta.
        final String realSide = String.join(System.lineSeparator(),
                "1 Sol Ring",
                "",
                "SIDEBOARD:",
                "1 Island", "1 Forest", "1 Swamp");
        final DeckImporter.Result big = DeckImporter.importCommander(realSide, "prueba");
        check("Importar: un banquillo grande NO se toma por comandante",
                big.deck != null && big.deck.getCommanders().isEmpty());

        // EXPORTAR CON EL BANQUILLO (Discord, 05-11-2026) y volver a importarlo:
        // el comandante, el mazo y el banquillo, cada uno en su sitio, aunque
        // el banquillo sea de UNA carta (Moxfield la tomaria por comandante).
        final DeckImporter.Result withSide = DeckImporter.importCommander(String.join(System.lineSeparator(),
                "1 Sol Ring", "1 Counterspell", "", "SIDEBOARD:", "1 Yarok, the Desecrated"), "prueba");
        if (withSide.deck != null) {
            withSide.deck.getOrCreate(forge.deck.DeckSection.Sideboard).add(
                    FModel.getMagicDb().getCommonCards().getCard("Negate"), 1);
            final DeckEditor exp = new DeckEditor(forge.neo.match.NeoFormat.COMMANDER, withSide.deck);
            final String text = exp.toText();
            System.out.println("        (exportado: " + text.replace("\n", " | ") + ")");
            final DeckImporter.Result back = DeckImporter.importCommander(text, "prueba");
            check("Exportar: lleva el banquillo, y al importarlo vuelve cada cosa a su sitio"
                            + " (comandante, mazo y una carta de banquillo)",
                    text.contains("Sideboard") && text.contains("1 Negate")
                            && back.deck != null && back.deck.getCommanders().size() == 1
                            && back.deck.getCommanders().get(0).getName().equals("Yarok, the Desecrated")
                            && back.deck.getMain().countAll() == 2
                            && DeckImporter.sectionSize(back.deck, forge.deck.DeckSection.Sideboard) == 1);
        } else {
            check("Exportar: el mazo de prueba se importa", false);
        }

        // EXPORTAR CON EDICION Y NUMERO (Discord, 07-11-2026): "1 Sol Ring
        // (C21) 263", y al importarlo vuelve LA MISMA impresion, no la de
        // fabrica. Con dos cartas en una impresion que no es la primera.
        {
            final forge.deck.Deck d = new forge.deck.Deck("prueba");
            final List<PaperCard> picked = new ArrayList<>();
            for (final String name : new String[] {"Sol Ring", "Counterspell", "Yarok, the Desecrated"}) {
                final List<PaperCard> all = new ArrayList<>(
                        FModel.getMagicDb().getCommonCards().getAllCards(name));
                all.removeIf(c -> c.getCollectorNumber() == null
                        || forge.item.IPaperCard.NO_COLLECTOR_NUMBER.equals(c.getCollectorNumber()));
                final PaperCard pc = all.isEmpty() ? null : all.get(all.size() / 2);
                if (pc != null) {
                    picked.add(pc);
                }
            }
            if (picked.size() == 3) {
                d.getMain().add(picked.get(0), 1);
                d.getMain().add(picked.get(1), 1);
                d.getOrCreate(forge.deck.DeckSection.Commander).add(picked.get(2), 1);
                final DeckEditor exp = new DeckEditor(forge.neo.match.NeoFormat.COMMANDER, d);
                final String plain = exp.toText(false);
                final String text = exp.toText(true);
                System.out.println("        (exportado con edicion: " + text.replace("\n", " | ") + ")");
                final DeckImporter.Result back = DeckImporter.importCommander(text, "prueba");
                boolean same = back.deck != null && back.deck.getCommanders().size() == 1
                        && back.deck.getMain().countAll() == 2;
                if (same) {
                    final List<PaperCard> got = new ArrayList<>();
                    got.addAll(back.deck.getCommanders());
                    for (final java.util.Map.Entry<PaperCard, Integer> e : back.deck.getMain()) {
                        got.add(e.getKey());
                    }
                    for (final PaperCard want : picked) {
                        same &= got.stream().anyMatch(c -> c.getName().equals(want.getName())
                                && c.getEdition().equals(want.getEdition())
                                && c.getCollectorNumber().equals(want.getCollectorNumber()));
                    }
                }
                check("Exportar con edicion: cada linea lleva (SET) y numero, y la de siempre no",
                        text.contains("1 " + picked.get(0).getName() + " (" + picked.get(0).getEdition() + ") "
                                + picked.get(0).getCollectorNumber())
                                && !plain.contains("(" + picked.get(0).getEdition() + ")"));
                check("Exportar con edicion: al importarlo vuelve la misma impresion de cada carta", same);
            } else {
                check("Exportar con edicion: hay impresiones de prueba", false);
            }
        }

        // Lo prohibido en Commander tambien entra (Discord, 30-10-2026: Old
        // School de 60 con 49). Lo que diga el formato, lo dice el editor.
        final String oldSchool = String.join(System.lineSeparator(),
                "4 Savannah Lions", "1 Black Lotus", "1 Mox Pearl", "1 Time Walk",
                "1 Ancestral Recall", "1 Library of Alexandria", "1 Chaos Orb", "1 Balance");
        final DeckImporter.Result banned = DeckImporter.importCommander(oldSchool, "prueba");
        check("Importar: lo prohibido en Commander (Black Lotus, Moxen...) no se pierde",
                banned.deck != null && banned.deck.getMain().countAll() == 11);
        // ...pero se DICE (Discord, 03-11-2026: "the import doesn't give you
        // any feedback that it failed, nor why"). Es lo que pregunta la
        // importacion de Android al guardar (su decision 614).
        if (banned.deck != null) {
            final DeckEditor ed = new DeckEditor(forge.neo.match.NeoFormat.COMMANDER, banned.deck);
            final PaperCard lotus = ed.illegalCards().stream()
                    .filter(c -> "Black Lotus".equals(c.getName())).findFirst().orElse(null);
            check("Importar: lo prohibido sale en la lista de ilegales, con su motivo",
                    lotus != null && ed.rejectionReason(lotus) != null);
        }

        // "Solo full art" en el selector de arte (Discord, 03-11-2026). La
        // lista viaja en el jar (tools/full-art.py); Forge solo no lo sabe.
        {
            final List<PaperCard> islands = new ArrayList<>(
                    FModel.getMagicDb().getCommonCards().getAllCards("Island"));
            final List<PaperCard> full = FullArt.only(islands);
            final boolean zen = full.stream().anyMatch(c -> "ZEN".equals(c.getEdition()));
            final boolean m21 = islands.stream().filter(c -> "M21".equals(c.getEdition()))
                    .noneMatch(FullArt::is);
            System.out.printf(java.util.Locale.ROOT, "        (full art: lista=%d, Islands %d de %d)%n",
                    FullArt.listSize(), full.size(), islands.size());
            check("Full art: la lista viaja en el jar", FullArt.listSize() > 1000);
            check("Full art: las Islands de Zendikar lo son y las de M21 no", zen && m21);
            check("Full art: con las Islands se ofrece el filtro, con Divination no",
                    FullArt.worthFiltering(islands) && !FullArt.worthFiltering(new ArrayList<>(
                            FModel.getMagicDb().getCommonCards().getAllCards("Divination"))));
        }

        // El arte de una carta del BANQUILLO (Discord, 03-11-2026): cambia las
        // copias de alli, cuantas se pidan, y no toca el principal.
        {
            final forge.deck.Deck sb = new forge.deck.Deck("prueba-banquillo");
            final List<PaperCard> rings = new ArrayList<>(
                    FModel.getMagicDb().getCommonCards().getAllCards("Sol Ring"));
            final PaperCard a = rings.get(0);
            final PaperCard b = rings.get(rings.size() - 1);
            sb.getOrCreate(DeckSection.Sideboard).add(a, 3);
            sb.getMain().add(a, 1);
            final DeckEditor ed = new DeckEditor(NeoFormat.COMMANDER, sb);
            final int one = ed.switchSideboardPrinting(a, b, 1);
            check("Banquillo: cambiar el arte de UNA copia deja las otras dos",
                    rings.size() > 1 && one == 1 && ed.copiesOfPrintingInSideboard(a) == 2
                            && ed.copiesOfPrintingInSideboard(b) == 1);
            ed.switchSideboardPrinting(a, b, 99);
            check("Banquillo: y todas, sin tocar la del principal",
                    ed.copiesOfPrintingInSideboard(a) == 0 && ed.copiesOfPrintingInSideboard(b) == 3
                            && ed.copiesOfPrintingInMain(a) == 1);
        }

        // Una carta que existe, con una edicion que Forge no tiene (Discord,
        // 31-10-2026: "Comet Storm [P10]"): entra por su nombre. Una que Forge
        // aun no ha programado sigue sin reconocerse. Una INVENTADA: la de
        // antes (Galvanizing Tenor, TRC) la programo Forge el 07-11-2026 y la
        // prueba se puso roja sin que el importador hiciera nada mal.
        final DeckImporter.Result promo = DeckImporter.importCommander(String.join(System.lineSeparator(),
                "Comet Storm [P10]", "1 Sol Ring", "1 Neoforge Imaginary Testcard (TRC) 67"), "prueba");
        System.out.printf(java.util.Locale.ROOT, "        (promo: principal=%d desconocidas=%d %s)%n",
                promo.deck == null ? -1 : promo.deck.getMain().countAll(), promo.unknown, promo.problems);
        check("Importar: una edicion que Forge no tiene no tira la carta (Comet Storm [P10])",
                promo.deck != null && promo.deck.getMain().countByName("Comet Storm") == 1
                        && promo.deck.getMain().countAll() == 2);
        check("Importar: y la que Forge no tiene sigue saliendo como no reconocida",
                promo.unknown == 1);

        // "Actualizar desde el enlace" (Discord, 30-10-2026): el enlace viaja
        // en el .dck y vuelve igual al leerlo.
        try {
            final forge.deck.Deck withLink = new forge.deck.Deck("prueba");
            DeckSource.set(withLink, "https://moxfield.com/decks/AbC-123_x");
            final java.io.File tmp = java.io.File.createTempFile("neo-source", ".dck");
            tmp.deleteOnExit();
            forge.deck.io.DeckSerializer.writeDeck(withLink, tmp);
            final forge.deck.Deck back = forge.deck.io.DeckSerializer.fromFile(tmp);
            check("Enlace del mazo: se guarda en el .dck y vuelve igual",
                    "https://moxfield.com/decks/AbC-123_x".equals(DeckSource.of(back)));
            DeckSource.set(withLink, "https://moxfield.com/decks/otro");
            check("Enlace del mazo: cambiarlo no deja el viejo",
                    withLink.getTags().size() == 1 && DeckSource.of(withLink).endsWith("/otro"));
            check("Enlace del mazo: uno con comas no se apunta",
                    !DeckSource.set(new forge.deck.Deck("x"), "https://a.com/b,c"));
        } catch (final java.io.IOException e) {
            check("Enlace del mazo: fichero temporal (" + e + ")", false);
        }

        importAPrecon();
    }

    /**
     * Un preconstruido de verdad (99 + comandante), pegado como lo exportan las
     * webs (itch.io, 09-10-2026: <i>"why does it fail even when you import the
     * precons?"</i>). El lector de Forge subia a la zona de mando otra carta del
     * principal sin encabezado "Main", y contaba dos veces el comandante cuando
     * va dentro de las cien y ademas en su seccion. Ver
     * {@code DeckImporter.tidyCommandZone}.
     */
    private static void importAPrecon() {
        Deck precon = null;
        for (final Deck d : forge.model.FModel.getDecks().getCommanderPrecons()) {
            if (d.getCommanders().size() == 1 && d.getMain().countAll() == 99) {
                precon = d;
                break;
            }
        }
        if (precon == null) {
            check("Importar un precon: hay alguno de un solo comandante", false);
            return;
        }
        final String cmd = "1 " + precon.getCommanders().get(0).getName();
        final StringBuilder sb = new StringBuilder();
        for (final java.util.Map.Entry<forge.item.PaperCard, Integer> e : precon.getMain()) {
            sb.append(e.getValue()).append(' ').append(e.getKey().getName()).append('\n');
        }
        final String main = sb.toString();
        final String[][] ways = {
            {"comandante en el bloque final", main + "\n" + cmd + "\n"},
            {"comandante en la primera linea", cmd + "\n" + main},
            {"Moxfield, comandante en SIDEBOARD", main + "\nSIDEBOARD:\n" + cmd + "\n"},
            {"Arena, Commander y Deck", "Commander\n" + cmd + "\n\nDeck\n" + main},
            {"el comandante dentro de las cien Y en su bloque", cmd + "\n" + main + "\n" + cmd + "\n"},
            {"Moxfield con el comandante dentro de las cien", cmd + "\n" + main + "\nSIDEBOARD:\n" + cmd + "\n"},
            {"Arena con el comandante tambien en Deck", "Commander\n" + cmd + "\n\nDeck\n" + cmd + "\n" + main},
        };
        final forge.deck.DeckFormat fmt = forge.deck.DeckFormat.Commander;
        for (final String[] w : ways) {
            final DeckImporter.Result r = DeckImporter.importCommander(w[1], "prueba");
            final String problem = r.deck == null ? "sin mazo" : fmt.getDeckConformanceProblem(r.deck);
            check("Importar un precon (" + w[0] + "): 99 + comandante y legal"
                    + (problem == null ? "" : " -- " + problem
                    + " (principal " + (r.deck == null ? -1 : r.deck.getMain().countAll())
                    + ", mando " + (r.deck == null ? "-" : r.deck.getCommanders()) + ")"),
                    problem == null && r.deck.getMain().countAll() == 99 && r.deck.getCommanders().size() == 1);
        }
    }

    /**
     * Una lista de fuera entra ENTERA, quepa o no.
     *
     * <p>Filtrar al anyadir esta bien montando el mazo carta a carta; al pegar
     * una lista es lo contrario de lo que hace falta, porque lo que se queda
     * fuera no se puede ni mirar. Ahora entra todo, se marca, y lo que impide
     * que se cuele es que el mazo no se pueda guardar mientras siga ahi.
     */
    private static void importKeepsWhatDoesNotFit() {
        final DeckEditor editor = DeckEditor.createNew(NeoFormat.COMMANDER, "prueba");
        editor.setCommander(card("Krenko, Mob Boss"));

        check("Importar: lo que no cabe entra igual",
                editor.addAnyway(card("Counterspell"), 1) == 1);
        check("Importar: y queda marcado como que no cabe",
                editor.illegalCards().size() == 1);
        check("Importar: mientras siga ahi, el mazo NO se puede guardar",
                editor.blockingProblem() != null);
        check("Importar: ni jugar", !editor.isPlayable());
        check("Importar: y se puede quitar de golpe", editor.removeIllegal() == 1);
        check("Importar: despues ya se puede guardar", editor.blockingProblem() == null);

        // El banquillo de una lista pegada (Discord, 14-11-2026): entraba solo
        // el principal y lo de "Sideboard" se perdia sin decirlo.
        final DeckEditor std = DeckEditor.createNew(NeoFormat.ESTANDAR, "banquillo");
        check("Importar: el banquillo pegado entra en el banquillo",
                std.addSideboardAnyway(card("Red Elemental Blast"), 3) == 3
                        && std.getDeck().get(DeckSection.Sideboard).count(card("Red Elemental Blast")) == 3
                        && std.getDeck().getMain().countAll() == 0);
        check("Importar: en Commander no hay banquillo y no se mete nada",
                DeckEditor.createNew(NeoFormat.COMMANDER, "sin-banquillo").addSideboardAnyway(card("Shatter"), 1) == 0
                        || DeckEditor.createNew(NeoFormat.COMMANDER, "sin-banquillo").hasSideboard());

        // Y el lector de Android en Estandar (DeckImportBridge.parsearDecklist,
        // lo mismo): la lista del video empezaba por "Sideboard" y el lector la
        // deja en su seccion. Lo que fallaba era meterla en el editor.
        final Deck parsed = androidParse("Sideboard\n3 Red Elemental Blast\n2 Storm World\n1 Shatter\n");
        check("Importar (Android, Estandar): 'Sideboard' arriba deja las cartas en el banquillo",
                parsed != null && parsed.getMain().countAll() == 0
                        && parsed.has(DeckSection.Sideboard) && parsed.get(DeckSection.Sideboard).countAll() == 6);
    }

    /**
     * "Importar" del selector de mazos (itch.io, 16-11-2026): DeckImportNew
     * guarda lo que se puede guardar, con nombre libre, y lo que lleva cartas
     * que no valen NO se guarda: vuelve el editor para arreglarlo.
     */
    private static void importFromTheDeckPicker() {
        final NeoFormat format = NeoFormat.COMMANDER;
        final String name = "__neocheck-importar__";
        final String list = String.join(System.lineSeparator(),
                "1 Sol Ring", "30 Mountain", "", "1 Krenko, Mob Boss");
        final DeckImporter.Result parsed = DeckImporter.importCommander(list, name);
        final DeckImportNew.Result r = parsed.deck == null ? null
                : DeckImportNew.apply(format, parsed.deck, name, null);
        check("Importar desde el selector: se guarda con su comandante",
                r != null && r.saved() != null && r.editor() == null
                        && r.saved().getCommanders().size() == 1
                        && r.saved().getMain().countAll() == 31);
        // Otra vez la misma: no pisa la primera, se llama "(2)".
        final DeckImporter.Result again = DeckImporter.importCommander(list, name);
        final DeckImportNew.Result r2 = DeckImportNew.apply(format, again.deck, name, null);
        check("Importar desde el selector: la segunda vez no pisa la primera",
                r2.saved() != null && r2.saved().getName().equals(name + " (2)")
                        && format.storage().contains(name));
        // Con una carta fuera de la identidad: nada guardado, editor de vuelta.
        final String bad = String.join(System.lineSeparator(),
                "1 Counterspell", "30 Mountain", "", "1 Krenko, Mob Boss");
        final DeckImportNew.Result r3 = DeckImportNew.apply(format,
                DeckImporter.importCommander(bad, name + "-mal").deck, name + "-mal", null);
        check("Importar desde el selector: con algo que no vale no se guarda y se abre el editor",
                r3.saved() == null && r3.editor() != null && r3.editor().blockingProblem() != null
                        && !format.storage().contains(name + "-mal"));
        check("Importar desde el selector: reconoce un enlace y no una lista",
                DeckImportNew.looksLikeUrl("https://moxfield.com/decks/abc")
                        && !DeckImportNew.looksLikeUrl(list));
        format.storage().delete(name);
        format.storage().delete(name + " (2)");
        importFromFile(name + "-fichero");
        netDeckZip(name + "-internet");
    }

    /** Una coleccion de internet sin descomprimir (Android, decision 903), con un zip hecho aqui: sin red. */
    private static void netDeckZip(final String name) {
        final Deck precon = new Deck(forge.model.FModel.getDecks().getCommanderPrecons().iterator().next(), name);
        java.io.File zip = null;
        java.io.File part = null;
        java.io.File dck = null;
        try {
            zip = java.io.File.createTempFile("neocheck", ".zip");
            part = new java.io.File(zip.getPath() + ".part");
            final String text = String.join("\n", forge.deck.io.DeckSerializer.serializeDeck(precon));
            // El nombre en IBM437, como los de Forge: con UTF-8 Java no abre el zip.
            try (java.util.zip.ZipOutputStream z = new java.util.zip.ZipOutputStream(
                    new java.io.FileOutputStream(part), java.nio.charset.Charset.forName("IBM437"))) {
                z.putNextEntry(new java.util.zip.ZipEntry("average/"));
                z.closeEntry();
                for (final String path : new String[] {"average/Pi\u00f1ata.dck", "otra/Pi\u00f1ata.dck", "leeme.txt"}) {
                    z.putNextEntry(new java.util.zip.ZipEntry(path));
                    z.write(text.getBytes(java.nio.charset.StandardCharsets.UTF_8));
                    z.closeEntry();
                }
            }
            final java.util.List<NetDeckZip.Entry> fresh = NetDeckZip.install(part, zip, () -> false);
            final java.util.List<NetDeckZip.Entry> noted = NetDeckZip.entries(zip);
            check("Coleccion de internet: dos mazos iguales en dos carpetas, con su nombre y su comandante",
                    fresh.size() == 2 && fresh.get(0).getName().equals(name)
                            && !fresh.get(0).getPath().equals(fresh.get(1).getPath())
                            && fresh.get(0).getCommander().startsWith(precon.getCommanders().get(0).getName()));
            check("Coleccion de internet: del indice apuntado sale lo mismo",
                    noted.size() == 2 && noted.get(1).getPath().equals(fresh.get(1).getPath())
                            && noted.get(1).getCommander().equals(fresh.get(1).getCommander()));
            dck = java.io.File.createTempFile("neocheck", ".dck");
            java.nio.file.Files.writeString(dck.toPath(), NetDeckZip.read(zip, noted.get(0)));
            final Deck back = DeckImportNew.readFile(dck).deck();
            check("Coleccion de internet: el mazo que se saca es el mismo",
                    back != null && back.getMain().countAll() == precon.getMain().countAll()
                            && back.getCommanders().size() == precon.getCommanders().size());
            // Una actualizacion que llega rota no se lleva lo que habia.
            java.nio.file.Files.writeString(part.toPath(), "no es un zip");
            boolean refused = false;
            try {
                NetDeckZip.install(part, zip, () -> false);
            } catch (final java.io.IOException expected) {
                refused = true;
            }
            check("Coleccion de internet: una descarga rota no borra la que tenias",
                    refused && NetDeckZip.entries(zip).size() == 2);
        } catch (final java.io.IOException e) {
            check("Coleccion de internet: " + e, false);
        } finally {
            for (final java.io.File f : new java.io.File[] {zip, part, dck,
                    zip == null ? null : new java.io.File(zip.getPath() + ".idx")}) {
                if (f != null) {
                    f.delete();
                }
            }
        }
    }

    /** El .dck de Forge (Discord, 27-12-2026): un preconstruido, ida y vuelta por el fichero. */
    private static void importFromFile(final String name) {
        final NeoFormat format = NeoFormat.COMMANDER;
        final Deck precon = new Deck(forge.model.FModel.getDecks().getCommanderPrecons().iterator().next(), name);
        java.io.File dck = null;
        java.io.File txt = null;
        java.io.File junk = null;
        try {
            dck = java.io.File.createTempFile("neocheck", ".dck");
            final java.util.List<String> lines = new java.util.ArrayList<>(
                    String.join("\n", forge.deck.io.DeckSerializer.serializeDeck(precon)).lines().toList());
            // Una carta que Forge no conoce, dentro del principal.
            lines.add(lines.indexOf("[Main]") + 1, "1 Carta Que No Existe Neocheck");
            java.nio.file.Files.write(dck.toPath(), lines);
            final DeckImportNew.FromFile read = DeckImportNew.readFile(dck);
            check("Importar un .dck: lo desconocido se quita y se dice",
                    read.deck() != null && read.unknown().size() == 1
                            && read.unknown().get(0).contains("Neocheck"));
            final DeckImportNew.Result r = DeckImportNew.apply(format, read.deck(), name, null);
            check("Importar un .dck: entra entero, con su comandante y sus mismas impresiones",
                    r.saved() != null && r.saved().getName().equals(name)
                            && new java.util.HashSet<>(r.saved().getCommanders())
                                    .equals(new java.util.HashSet<>(precon.getCommanders()))
                            && r.saved().getMain().countAll() == precon.getMain().countAll()
                            && r.saved().getMain().toFlatList().containsAll(precon.getMain().toFlatList()));
            txt = java.io.File.createTempFile("neocheck", ".txt");
            java.nio.file.Files.writeString(txt.toPath(), "1 Sol Ring\n30 Mountain\n\n1 Krenko, Mob Boss\n");
            final Deck list = DeckImportNew.readFile(txt).deck();
            check("Importar un .txt: una lista normal tambien vale",
                    list != null && list.getMain().countAll() == 31 && list.getCommanders().size() == 1);
            junk = java.io.File.createTempFile("neocheck", ".dck");
            java.nio.file.Files.writeString(junk.toPath(), "esto no es un mazo\n");
            final Deck none = DeckImportNew.readFile(junk).deck();
            check("Importar un fichero que no es un mazo: nada, sin reventar",
                    none == null || none.isEmpty());
        } catch (final java.io.IOException e) {
            check("Importar un .dck: " + e, false);
        } finally {
            format.storage().delete(name);
            for (final java.io.File f : new java.io.File[] {dck, txt, junk}) {
                if (f != null) {
                    f.delete();
                }
            }
        }
    }

    /** Lo mismo que DeckImportBridge.parsearDecklist de Android para un formato sin comandante. */
    private static Deck androidParse(final String text) {
        final forge.deck.DeckImportController controller = new forge.deck.DeckImportController(
                new HeadlessWidgets.CheckBox(false),
                new HeadlessWidgets.ComboBox<String>(),
                new HeadlessWidgets.ComboBox<Integer>(),
                false);
        controller.setGameFormat(NeoFormat.ESTANDAR.getGameType());
        controller.setAllowedSections(new java.util.ArrayList<>(NeoFormat.ESTANDAR.deckFormat().getPrimaryDeckSections()));
        controller.importBannedAndRestrictedCards(true);
        controller.parseInput(text);
        return controller.accept("prueba");
    }

    /**
     * La papelera del selector de mazos.
     *
     * <p>Borrar es lo unico del selector que <b>no se puede deshacer</b>, y
     * escribe en la MISMA carpeta que la instalacion normal de Forge. Asi que
     * hay que comprobar las dos mitades: que borra de verdad (si no, la
     * papelera es un boton que no hace nada y el mazo reaparece al volver a
     * entrar) y que <b>no</b> se ofrece donde no debe — un preconstruido de
     * Forge se lee de {@code res/} y volveria a salir al arrancar.
     *
     * <p>El mazo de prueba se llama raro a proposito: si algo peta a medias, se
     * ve de un vistazo cual es y que no es del usuario.
     */
    private static void decksCanBeDeleted() {
        final String name = "__neocheck-borrar__";
        final NeoFormat format = NeoFormat.COMMANDER;

        final DeckEditor editor = DeckEditor.createNew(format, name);
        editor.setCommander(card("Krenko, Mob Boss"));
        editor.add(card("Mountain"), 10);
        editor.save();

        Deck saved = null;
        for (final Deck d : format.decks()) {
            if (d.getName().equals(name)) {
                saved = d;
                break;
            }
        }
        check("Papelera: el mazo de prueba se ha guardado", saved != null);
        if (saved == null) {
            return;
        }

        // Un preconstruido que se llama IGUAL que uno tuyo: retocas "Abzan
        // Armor [TDC] [2025]" y lo guardas tal cual, y decks() trae los dos.
        // Hace de preconstruido una copia suelta del mismo mazo — mismo
        // nombre, otro objeto y fuera de tu carpeta —, que es justo lo que
        // llega en ese caso, sin escribir en el disco un fichero con el
        // nombre de un precon de verdad. Preguntando por el nombre salia
        // tuyo, con papelera, y esa papelera borraba TU fichero.
        final Deck twin = new Deck(saved, name);
        check("Papelera: un preconstruido con el nombre de uno tuyo no es tuyo",
                !format.isMine(twin));
        check("Papelera: ni lleva papelera", !format.canDelete(twin));
        check("Papelera: y borrarlo no se lleva el tuyo",
                !format.delete(twin) && format.storage().get(name) == saved);

        check("Papelera: un mazo tuyo se puede borrar", format.canDelete(saved));
        check("Papelera: y se borra de verdad", format.delete(saved));

        boolean stillThere = false;
        for (final Deck d : format.decks()) {
            if (d.getName().equals(name)) {
                stillThere = true;
                break;
            }
        }
        check("Papelera: ya no esta en la lista", !stillThere);

        // Y lo que NO se puede borrar: un preconstruido de Forge.
        Deck precon = null;
        for (final Deck d : format.decks()) {
            if (!format.isMine(d)) {
                precon = d;
                break;
            }
        }
        check("Papelera: un preconstruido de Forge no la lleva",
                precon != null && !format.canDelete(precon));
        check("Papelera: y no se borra ni pidiendoselo",
                precon != null && !format.delete(precon));
    }

    /**
     * Las colecciones de mazos ({@link DeckCollections}, pedidas en itch.io el
     * 27-09-2026) no pierden ni duplican mazos.
     *
     * <p>Lo que se vigila es lo que no se ve en una captura: que editar y
     * renombrar un mazo DENTRO de una coleccion no lo copie a "Mis mazos"
     * (el constructor guardaba siempre en la carpeta del formato), que mover
     * no deje el original detras, y que borrar una coleccion devuelva sus
     * mazos en vez de llevarselos.
     */
    private static void collectionsKeepDecksApart() {
        final NeoFormat format = NeoFormat.ESTANDAR;
        final String col = "__neocheck-coleccion__";
        final String col2 = "__neocheck-coleccion-b__";
        final String a = "__neocheck-col-a__";
        final String b = "__neocheck-col-b__";
        for (final String c : new String[] {col, col2}) {
            if (DeckCollections.storage(format, c) != null) {
                DeckCollections.delete(format, c);
            }
        }
        for (final String n : new String[] {a, b, a + " (2)"}) {
            if (format.storage().contains(n)) {
                format.storage().delete(n);
            }
        }

        check("Colecciones: Estandar las admite", DeckCollections.isSupported(format));
        check("Colecciones: draft no", !DeckCollections.isSupported(NeoFormat.DRAFT));
        check("Colecciones: un nombre con barra no vale",
                DeckCollections.problem(format, "a/b", null) != null);
        check("Colecciones: se crea", DeckCollections.create(format, col)
                && DeckCollections.list(format).contains(col));
        check("Colecciones: el mismo nombre en mayusculas es el mismo",
                DeckCollections.problem(format, col.toUpperCase(java.util.Locale.ROOT), null) != null);

        // Un mazo nuevo montado con la pestanya de la coleccion abierta.
        final DeckEditor inside = DeckEditor.createNew(new CollectionContext(format, col), a);
        inside.add(card("Mountain"), 20);
        inside.save();
        check("Colecciones: el mazo nuevo se guarda en la coleccion",
                DeckCollections.storage(format, col).contains(a));
        check("Colecciones: y NO en Mis mazos", !format.storage().contains(a));

        // Abrirlo y renombrarlo como lo hace el constructor.
        final DeckEditor reopened = DeckEditor.copyOf(new CollectionContext(format, col),
                DeckCollections.storage(format, col).get(a));
        check("Colecciones: al abrirlo se sabe que esta guardado",
                a.equals(reopened.getSavedAs()));
        reopened.setName(b);
        reopened.save();
        check("Colecciones: renombrar dentro lo renombra",
                DeckCollections.storage(format, col).contains(b)
                        && !DeckCollections.storage(format, col).contains(a));
        check("Colecciones: y no aparece ninguna copia en Mis mazos",
                !format.storage().contains(a) && !format.storage().contains(b));

        // Mover a otra coleccion y de vuelta a Mis mazos.
        DeckCollections.create(format, col2);
        final Deck deck = DeckCollections.storage(format, col).get(b);
        check("Colecciones: mover a otra coleccion",
                DeckCollections.move(format, deck, col, true, col2) == null);
        check("Colecciones: y no se queda en la de antes",
                !DeckCollections.storage(format, col).contains(b)
                        && DeckCollections.storage(format, col2).contains(b));
        check("Colecciones: el .dck esta en su carpeta",
                new java.io.File(forge.localinstance.properties.ForgeConstants.DECK_CONSTRUCTED_DIR,
                        col2 + java.io.File.separator + b + ".dck").isFile());

        // Un mazo que no es tuyo se copia; el de origen ni se toca.
        final Deck precon = NeoFormat.precons().isEmpty() ? null : NeoFormat.precons().get(0);
        if (precon != null) {
            check("Colecciones: un preconstruido se copia a la coleccion",
                    DeckCollections.move(format, precon, null, false, col) == null
                            && DeckCollections.storage(format, col).contains(precon.getName()));
            DeckCollections.storage(format, col).delete(precon.getName());
        }

        // Dos con el mismo nombre en el mismo sitio: no se pisa.
        final DeckEditor clash = DeckEditor.createNew(format, b);
        clash.add(card("Mountain"), 20);
        clash.save();
        check("Colecciones: mover encima de otro con el mismo nombre se niega",
                DeckCollections.move(format, DeckCollections.storage(format, col2).get(b),
                        col2, true, null) != null
                        && DeckCollections.storage(format, col2).contains(b));

        // Borrar la coleccion devuelve sus mazos (con " (2)" si choca).
        final int moved = DeckCollections.delete(format, col2);
        check("Colecciones: borrarla devuelve sus mazos a Mis mazos",
                moved == 1 && format.storage().contains(b + " (2)")
                        && format.storage().contains(b));
        check("Colecciones: y la carpeta ya no esta",
                !DeckCollections.list(format).contains(col2));

        // Renombrar la coleccion se lleva sus mazos.
        DeckCollections.storage(format, col).add(new Deck(a));
        check("Colecciones: renombrarla",
                DeckCollections.rename(format, col, col2)
                        && DeckCollections.storage(format, col2).contains(a)
                        && DeckCollections.storage(format, col) == null);

        DeckCollections.delete(format, col2);
        for (final String n : new String[] {a, b, b + " (2)"}) {
            if (format.storage().contains(n)) {
                format.storage().delete(n);
            }
        }
        check("Colecciones: la prueba no deja nada detras",
                !DeckCollections.list(format).contains(col) && !DeckCollections.list(format).contains(col2)
                        && !format.storage().contains(a) && !format.storage().contains(b)
                        && !format.storage().contains(b + " (2)"));
    }

    /**
     * Renombrar renombra; no deja una copia con el nombre viejo.
     *
     * <p>Guardar es {@code storage().add(deck)}, asi que con el nombre nuevo se
     * escribia un fichero nuevo y el viejo se quedaba donde estaba: abrias un
     * mazo, lo renombrabas, lo guardabas y te encontrabas <b>dos</b>. Y no se
     * ve en una captura — el mazo nuevo sale perfecto, el que sobra esta en la
     * otra pantalla.
     *
     * <p>Se comprueba tambien lo que abre este arreglo: que renombrar hacia el
     * nombre de OTRO mazo tuyo avise antes de pisarlo, y que guardar encima de
     * ti mismo NO avise, que es lo normal.
     */
    /**
     * <b>Guardar una copia</b> (Discord, 08-10-2026: copiaba el mazo
     * exportando e importando la lista y perdia los artes y el foil). La copia
     * lleva cada impresion y cada foil, el comandante tambien; el original se
     * queda; y lo que se cambia despues va a la copia.
     */
    private static void copyKeepsArtAndFoil() {
        final NeoFormat format = NeoFormat.COMMANDER;
        final String base = "__neocheck-copia__";
        final String second = base + " (2)";
        for (final String n : new String[] {base, second}) {
            if (format.storage().contains(n)) {
                format.storage().delete(n);
            }
        }
        final PaperCard foilBolt = FModel.getMagicDb().getCommonCards().getCard("Lightning Bolt", "M11").getFoiled();
        final PaperCard domMountain = FModel.getMagicDb().getCommonCards().getCard("Mountain", "DOM");
        final DeckEditor first = DeckEditor.createNew(format, base);
        first.setCommander(card("Krenko, Mob Boss"));
        first.add(foilBolt, 1);
        first.add(domMountain, 10);
        first.save();

        final DeckEditor open = DeckEditor.copyOf(format, format.storage().get(base));
        check("Copia: propone \"Nombre (2)\"", second.equals(open.copyName()));
        check("Copia: se guarda", open.saveAsCopy(open.copyName()));
        final Deck copy = format.storage().get(second);
        check("Copia: existe con el nombre nuevo", copy != null);
        check("Copia: el original sigue ahi", format.storage().contains(base));
        check("Copia: el foil se queda", copy != null && copy.getMain().count(foilBolt) == 1);
        check("Copia: la impresion (el arte) se queda", copy != null && copy.getMain().count(domMountain) == 10);
        check("Copia: y el comandante", copy != null && copy.getCommanders().contains(card("Krenko, Mob Boss")));

        open.add(card("Goblin Guide"), 1);
        open.save();
        check("Copia: lo que se cambia despues va a la copia",
                format.storage().get(second).getMain().countByName("Goblin Guide") == 1);
        check("Copia: y no al original",
                format.storage().get(base).getMain().countByName("Goblin Guide") == 0);
        check("Copia: con el nombre de otro mazo no se guarda", !open.saveAsCopy(base));

        for (final String n : new String[] {base, second}) {
            if (format.storage().contains(n)) {
                format.storage().delete(n);
            }
        }
    }

    /**
     * <b>Actualizar desde el enlace tambien trae el nombre</b> (Discord,
     * 04-12-2026: <i>"Update from link should also update the name of the
     * deck"</i>). Sin red: la lista "bajada" es un mazo hecho aqui. Se cambia
     * el nombre, el viejo no se queda como copia, no se pisa OTRO mazo que ya
     * se llame asi ("(2)"), y un cambio de solo mayusculas no se lleva el
     * fichero por delante (en Windows "A" y "a" son el mismo fichero, y
     * borrar el viejo borraba el nuevo).
     */
    private static void updateFromLinkTakesItsName() {
        final NeoFormat format = NeoFormat.COMMANDER;
        final String mine = "__neocheck-enlace__";
        final String there = "__neocheck-Enlace-Nuevo__";
        final String upper = "__NEOCHECK-ENLACE-NUEVO__";
        final String[] all = {mine, there, there + " (2)", upper};
        for (final String n : all) {
            if (format.storage().contains(n)) {
                format.storage().delete(n);
            }
        }
        final DeckEditor first = DeckEditor.createNew(format, mine);
        first.setCommander(card("Krenko, Mob Boss"));
        first.add(card("Mountain"), 20);
        first.save();

        final forge.deck.Deck loaded = new forge.deck.Deck(there);
        loaded.getOrCreate(forge.deck.DeckSection.Commander).add(card("Krenko, Mob Boss"));
        loaded.getMain().add(card("Goblin Guide"), 1);
        loaded.getMain().add(card("Mountain"), 30);
        final DeckContext where = format;
        DeckUpdate.Result r = DeckUpdate.apply(where, format.storage().get(mine), loaded);
        check("Enlace: se guarda", r.saved() != null);
        check("Enlace: con el nombre de alli", r.saved() != null && there.equals(r.saved().getName()));
        check("Enlace: el nombre viejo no se queda como copia", !format.storage().contains(mine));
        check("Enlace: y con la lista nueva",
                format.storage().get(there) != null && format.storage().get(there).getMain().countByName("Goblin Guide") == 1);

        // Otra vez, con el mismo nombre: no cambia nada ni sale "(2)".
        r = DeckUpdate.apply(where, format.storage().get(there), loaded);
        check("Enlace: sin cambio de nombre se queda el suyo",
                r.saved() != null && there.equals(r.saved().getName()) && !format.storage().contains(there + " (2)"));

        // Solo mayusculas: el mazo tiene que seguir en el disco.
        final forge.deck.Deck shouting = new forge.deck.Deck(loaded, upper);
        r = DeckUpdate.apply(where, format.storage().get(there), shouting);
        final java.io.File dir = new java.io.File(forge.localinstance.properties.ForgeConstants.DECK_COMMANDER_DIR);
        final String[] files = dir.list((d, n) -> n.equalsIgnoreCase(upper + ".dck"));
        check("Enlace: un cambio de solo mayusculas no borra el fichero",
                r.saved() != null && files != null && files.length == 1);

        // Y si ya hay OTRO mazo con ese nombre, no se pisa.
        final DeckEditor other = DeckEditor.createNew(format, mine);
        other.setCommander(card("Krenko, Mob Boss"));
        other.save();
        final forge.deck.Deck named = new forge.deck.Deck(loaded, upper);
        r = DeckUpdate.apply(where, format.storage().get(mine), named);
        check("Enlace: no pisa otro mazo con ese nombre",
                r.saved() != null && (upper + " (2)").equals(r.saved().getName()) && format.storage().contains(upper));

        for (final String n : new String[] {mine, there, there + " (2)", upper, upper + " (2)"}) {
            if (format.storage().contains(n)) {
                format.storage().delete(n);
            }
        }
    }

    private static void renamingDoesNotLeaveACopy() {
        final NeoFormat format = NeoFormat.COMMANDER;
        final String first = "__neocheck-nombre-a__";
        final String second = "__neocheck-nombre-b__";
        final String other = "__neocheck-otro__";
        for (final String n : new String[] {first, second, other}) {
            if (format.storage().contains(n)) {
                format.storage().delete(n);
            }
        }

        final DeckEditor editor = DeckEditor.createNew(format, first);
        editor.setCommander(card("Krenko, Mob Boss"));
        editor.add(card("Mountain"), 10);
        editor.save();
        check("Renombrar: el mazo se guarda con su nombre", format.storage().contains(first));

        // Y ahora lo de siempre: abrirlo como lo abre el deck builder.
        final DeckEditor reopened = DeckEditor.copyOf(format, format.storage().get(first));
        check("Renombrar: al abrirlo se sabe con que nombre esta guardado",
                first.equals(reopened.getSavedAs()));
        reopened.setName(second);
        reopened.save();
        check("Renombrar: aparece con el nombre nuevo", format.storage().contains(second));
        check("Renombrar: y NO se queda una copia con el viejo",
                !format.storage().contains(first));

        // Guardar otra vez sin tocar el nombre no puede borrar nada.
        reopened.save();
        check("Renombrar: guardar dos veces seguidas lo deja donde esta",
                format.storage().contains(second));

        // Pisar OTRO mazo si tiene que avisar; pisarte a ti mismo, no.
        final DeckEditor third = DeckEditor.createNew(format, other);
        third.add(card("Mountain"), 10);
        third.save();
        check("Renombrar: avisa si el nombre es el de otro mazo tuyo",
                reopened.wouldOverwriteAnother(other));
        check("Renombrar: y NO avisa al guardarte encima de ti mismo",
                !reopened.wouldOverwriteAnother(second));

        // Y el caso feo: un mazo NUEVO que por casualidad se llama igual que
        // uno guardado. No esta guardado, asi que renombrarlo no puede borrar
        // el otro — que el jugador ni ha abierto.
        final DeckEditor sameName = DeckEditor.createNew(format, other);
        check("Renombrar: un mazo nuevo no se adueña de un nombre que ya existe",
                sameName.getSavedAs() == null);
        sameName.add(card("Mountain"), 5);
        sameName.setName("__neocheck-nombre-c__");
        sameName.save();
        check("Renombrar: y al renombrarlo el otro sigue ahi",
                format.storage().contains(other));
        format.storage().delete("__neocheck-nombre-c__");

        format.storage().delete(second);
        format.storage().delete(other);
        check("Renombrar: la prueba no deja nada detras",
                !format.storage().contains(first) && !format.storage().contains(second)
                        && !format.storage().contains(other));
    }

    /**
     * El pozo de "Otros formatos" (la auditoría del motor, apartado C1) se aplica de verdad al
     * catalogo, no solo al mazo guardado.
     *
     * <p><b>Pauper es el caso de prueba de §1.6</b>: es el mas estricto y el
     * que antes canta. La comprobacion no puede limitarse a "el catalogo
     * cumple {@code getFilterRules()}" — eso seria circular, porque es
     * literalmente como se construyo el catalogo. Hace falta una lista
     * independiente: cartas que NUNCA fueron comunes (no pueden aparecer) y
     * cartas comunes de sobra conocidas (tienen que aparecer).
     */
    /**
     * Old School 93/94 (itch.io, 29-10-2026), que Forge no trae y se monta en
     * {@link forge.neo.match.OldSchool}: el pozo con sus reglas, y los mazos
     * de los rivales que van en el jar — que existan TODAS sus cartas (una que
     * Forge no conoce se cae en silencio y el mazo se queda en 59), que sean
     * legales, con el arte de su edicion y sin nada que la IA tenga apartado.
     */
    private static void oldSchool() {
        final NeoFormat os = NeoFormat.OLD_SCHOOL;
        final forge.game.GameFormat pool = os.poolFormat();
        check("Old School: hay pozo (" + (pool == null ? "null" : pool.getName()) + ")", pool != null);
        if (pool == null) {
            return;
        }
        final java.util.function.Function<String, forge.item.PaperCard> card =
                n -> forge.model.FModel.getMagicDb().getCommonCards().getCard(n);
        final java.util.function.BiFunction<String, Integer, Boolean> legal = (n, copies) -> {
            final forge.item.PaperCard c = card.apply(n);
            if (c == null) {
                return null;
            }
            final Deck d = new Deck("prueba");
            d.getMain().add(c, copies);
            return pool.isDeckLegal(d);
        };
        check("Old School: Juzam Djinn (Arabian Nights) vale", Boolean.TRUE.equals(legal.apply("Juzam Djinn", 4)));
        check("Old School: las duales de Revised valen", Boolean.TRUE.equals(legal.apply("Tundra", 4)));
        check("Old School: Hymn to Tourach (Fallen Empires) vale", Boolean.TRUE.equals(legal.apply("Hymn to Tourach", 4)));
        check("Old School: Nalathni Dragon (promo de HarperPrism) vale",
                Boolean.TRUE.equals(legal.apply("Nalathni Dragon", 1)));
        check("Old School: Necropotence (Ice Age, 1995) no", Boolean.FALSE.equals(legal.apply("Necropotence", 1)));
        check("Old School: Jeweled Bird (ante) no", Boolean.FALSE.equals(legal.apply("Jeweled Bird", 1)));
        check("Old School: un Black Lotus si", Boolean.TRUE.equals(legal.apply("Black Lotus", 1)));
        check("Old School: dos Black Lotus no (restringida)", Boolean.FALSE.equals(legal.apply("Black Lotus", 2)));
        check("Old School: cuatro Strip Mine si (en Eternal Central no esta restringida)",
                Boolean.TRUE.equals(legal.apply("Strip Mine", 4)));

        final List<Deck> bundled = forge.neo.match.OldSchool.decks();
        check("Old School: los " + bundled.size() + " mazos del jar se leen",
                bundled.size() == forge.neo.match.OldSchool.decksInJar());
        for (final Deck d : bundled) {
            final int main = d.getMain().countAll();
            final String rules = os.deckFormat().getDeckConformanceProblem(d);
            final String cards = pool.getDeckConformanceProblem(d);
            final List<String> aiOut = new ArrayList<>();
            final List<String> modernArt = new ArrayList<>();
            for (final java.util.Map.Entry<forge.item.PaperCard, Integer> e : d.getMain()) {
                if (e.getKey().getRules().getAiHints().getRemAIDecks()) {
                    aiOut.add(e.getKey().getName());
                }
                if (!forge.neo.match.OldSchool.SETS.contains(e.getKey().getEdition())) {
                    modernArt.add(e.getKey().getName() + "|" + e.getKey().getEdition());
                }
            }
            check("Old School: \"" + d.getName() + "\" tiene 60 cartas (" + main + "), es legal"
                            + (rules == null ? "" : " [" + rules + "]") + (cards == null ? "" : " [" + cards + "]"),
                    main == 60 && rules == null && cards == null);
            check("  y la IA no tiene apartada ninguna" + (aiOut.isEmpty() ? "" : " " + aiOut), aiOut.isEmpty());
            check("  y todas con el arte de su edicion antigua" + (modernArt.isEmpty() ? "" : " " + modernArt),
                    modernArt.isEmpty());
        }
        final List<Deck> toPlay = os.decks();
        int fromJar = 0;
        for (final Deck d : toPlay) {
            if (d.getName() != null && d.getName().startsWith("Old School - ")) {
                fromJar++;
            }
        }
        check("Old School: la lista para jugar trae los mazos del jar (" + fromJar + " de " + toPlay.size() + ")",
                fromJar == bundled.size());
    }

    private static void otherFormatsFilterThePool() {
        // La lista para JUGAR, no solo el catalogo (Discord, 12-10-2026: en
        // Premodern salian los 441 mazos de Estandar, con uno de M19 delante).
        final long t0 = System.nanoTime();
        final List<Deck> premodern = NeoFormat.PREMODERN.decks();
        final long ms = (System.nanoTime() - t0) / 1_000_000L;
        final int estandar = NeoFormat.ESTANDAR.decks().size();
        final forge.game.GameFormat premodernPool = NeoFormat.PREMODERN.poolFormat();
        boolean allLegal = premodernPool != null;
        for (final Deck d : premodern) {
            allLegal &= premodernPool != null && premodernPool.isDeckLegal(d);
        }
        check("Premodern: la lista para jugar solo trae mazos legales (" + premodern.size()
                        + " de los " + estandar + " de Estandar, en " + ms + " ms)",
                !premodern.isEmpty() && premodern.size() < estandar && allLegal);

        // Filtrar la lista por formato y por epoca (DeckEra, misma peticion):
        // la epoca de un preconstruido conocido, que el filtro de formato diga
        // lo mismo que la lista de Premodern, y lo que cuesta la lista entera.
        final List<Deck> all = NeoFormat.ESTANDAR.decks();
        final long t1 = System.nanoTime();
        final List<java.util.Map.Entry<forge.card.CardEdition, Integer>> eras = DeckEra.erasIn(all);
        final long erasMs = (System.nanoTime() - t1) / 1_000_000L;
        Deck ajani = null;
        int premodernByFilter = 0;
        for (final Deck d : all) {
            if ("Ajani, Wise Counselor".equals(d.getName())) {
                ajani = d;
            }
            if (DeckEra.legalIn(d, NeoFormat.PREMODERN)) {
                premodernByFilter++;
            }
        }
        final forge.card.CardEdition ajaniEra = DeckEra.eraOf(ajani);
        check("Epoca: \"Ajani, Wise Counselor\" es de " + DeckEra.label(ajaniEra)
                        + "; " + eras.size() + " epocas en " + all.size() + " mazos, en " + erasMs + " ms",
                ajani != null && ajaniEra != null && "M19".equals(ajaniEra.getCode())
                        && eras.size() > 10 && DeckEra.appliesTo(NeoFormat.ESTANDAR)
                        && DeckEra.appliesTo(NeoFormat.COMMANDER));
        // La cuenta con memoria tiene que decir lo mismo que la de Forge.
        int sameEra = 0;
        final List<Deck> both = new ArrayList<>(all);
        both.addAll(NeoFormat.COMMANDER.decks());
        for (final Deck d : both) {
            final forge.deck.CardPool pool = d.getAllCardsInASinglePool();
            if (DeckEra.latestOriginal(pool) == forge.StaticData.instance().getEditions()
                    .getTheLatestOfAllTheOriginalEditionsOfCardsIn(pool)) {
                sameEra++;
            }
        }
        check("Epoca: la misma que da Forge en " + sameEra + " de " + both.size() + " mazos",
                sameEra == both.size());
        check("Formato: filtrar Estandar por Premodern da los mismos " + premodern.size()
                        + " que la lista de Premodern (" + premodernByFilter + ")",
                premodernByFilter == premodern.size());

        final DeckEditor pauper = new DeckEditor(NeoFormat.PAUPER, new Deck("__neocheck-pauper__"));
        final List<PaperCard> catalogue = pauper.find("", false, null, 200_000, false).cards;

        check("Pauper: el catalogo no esta vacio", !catalogue.isEmpty());

        final java.util.Set<String> names = new java.util.HashSet<>();
        for (final PaperCard c : catalogue) {
            names.add(c.getName());
        }
        // Nunca se imprimieron como comunes: si aparecen, el filtro esta mal.
        // (Sol Ring SI es Pauper-legal de verdad — se imprimio comun en varios
        // precons de Commander — asi que no vale como ejemplo de lo contrario.)
        for (final String rare : new String[] {"Black Lotus", "Time Walk",
                "Ragavan, Nimble Pilferer", "Tarmogoyf"}) {
            check("Pauper: " + rare + " NO esta en el catalogo (nunca fue comun)",
                    !names.contains(rare));
        }
        // Comunes de sobra conocidas: si faltan, el filtro recorto de mas.
        for (final String common : new String[] {"Lightning Bolt", "Counterspell",
                "Llanowar Elves", "Plains"}) {
            check("Pauper: " + common + " SI esta en el catalogo", names.contains(common));
        }

        // Y una pasada completa: NINGUNA carta del catalogo deja de cumplir
        // lo que dice Pauper.txt ("Rarities:L, C"). Confirma que el pozo
        // llega de verdad hasta el indice y no solo hasta
        // rejectionReason/conformanceProblem.
        //
        // OJO: "L" es CardRarity.BasicLand, y no es lo mismo que
        // CardType.isBasicLand(). Forge marca con esa rareza las tierras NO
        // basicas que ocupan el hueco de tierra basica en un sobre — las
        // "surveil lands" de Duskmourn, las de las colaboraciones (Marvel,
        // Avatar, Tortugas Ninja, Final Fantasy)... — que estan en el pozo de
        // Pauper por eso, no porque sean comunes. Medir por TIPO de carta en
        // vez de por RAREZA de impresion habria marcado 55 aciertos como
        // fallos.
        final forge.card.CardDb db = forge.StaticData.instance().getCommonCards();
        final java.util.function.Predicate<? super PaperCard> everCommon =
                db.wasPrintedAtRarity(forge.card.CardRarity.Common);
        final java.util.function.Predicate<? super PaperCard> everBasicLandSlot =
                db.wasPrintedAtRarity(forge.card.CardRarity.BasicLand);
        int notCommon = 0;
        for (final PaperCard c : catalogue) {
            // Los esquemas y los planos no van en el mazo: valen en cualquier
            // formato (DeckEditor.isVariantSide).
            if (!everCommon.test(c) && !everBasicLandSlot.test(c) && !DeckEditor.isVariantSide(c)) {
                notCommon++;
                if (notCommon <= 20) {
                    System.out.println("        NO COMUN: " + c.getName() + " [" + c.getEdition() + "]");
                }
            }
        }
        System.out.printf(java.util.Locale.ROOT,
                "        (Pauper: %d cartas en el catalogo, %d que nunca fueron comunes)%n",
                catalogue.size(), notCommon);
        check("Pauper: cero cartas en el catalogo que no sean comunes", notCommon == 0);

        // Y otro formato con pozo (Modern) rechaza una carta que Pauper SI
        // deja: confirma que cada NeoFormat lee SU PROPIO GameFormat y no
        // comparten uno cacheado por error.
        final DeckEditor modern = new DeckEditor(NeoFormat.MODERN, new Deck("__neocheck-modern__"));
        check("Modern: acepta Ragavan (formato mas permisivo que Pauper)",
                modern.rejectionReason(card("Ragavan, Nimble Pilferer")) == null);
        check("Pauper: rechaza Ragavan (no es comun)",
                pauper.rejectionReason(card("Ragavan, Nimble Pilferer")) != null);
    }

    /**
     * "Generar mazo" (la auditoría del motor, apartado B6): {@code DeckEditor.generateForCommander}.
     *
     * <p>No comprueba que el mazo generado sea BUENO — eso es cosa del motor,
     * que ya trae sus propios mazos genéticos de IA — sino que lo que
     * {@code DeckgenUtil} devuelve entra por el camino normal del editor
     * ({@code addAnyway} + {@code illegalCards}) y no se cuela nada fuera de
     * la identidad de color ni por encima del límite de copias.
     */
    private static void generatesADeckForTheCommander() {
        final DeckEditor sinComandante = DeckEditor.createNew(NeoFormat.COMMANDER, "prueba-gen-0");
        check("Generar: sin comandante no hace nada",
                sinComandante.generateForCommander() == -1);

        final DeckEditor editor = DeckEditor.createNew(NeoFormat.COMMANDER, "prueba-gen-1");
        check("Generar: se acepta el comandante",
                editor.setCommander(card("Krenko, Mob Boss")));

        final int added = editor.generateForCommander();
        System.out.printf(java.util.Locale.ROOT,
                "        (Generar: %d cartas para Krenko, Mob Boss)%n", added);
        check("Generar: mete un montón de cartas", added > 50);
        check("Generar: el principal no se pasa del hueco de Commander",
                editor.mainCount() <= 99);
        check("Generar: nada se cuela fuera de la identidad de color ni de copias",
                editor.illegalCards().isEmpty());

        // Generar dos veces SUSTITUYE, no amontona: si sumara, el segundo
        // mazo tendria hasta 198 cartas en vez de <=99.
        final int addedAgain = editor.generateForCommander();
        check("Generar otra vez: sustituye el mazo, no lo amontona",
                editor.mainCount() <= 99 && addedAgain > 0);

        // Discord, 06-11-2026: Nick Fury, Agent of S.H.I.E.L.D. (cinco colores
        // solo por el coste de su habilidad, de una expansion recien llegada).
        final DeckEditor fury = DeckEditor.createNew(NeoFormat.COMMANDER, "prueba-gen-fury");
        final PaperCard furyCard = card("Nick Fury, Agent of S.H.I.E.L.D.");
        if (furyCard != null && fury.setCommander(furyCard)) {
            final int got = fury.generateForCommander();
            System.out.printf(java.util.Locale.ROOT, "        (Generar: %d cartas para Nick Fury)%n", got);
            check("Generar: Nick Fury, Agent of S.H.I.E.L.D. tiene mazo", got > 50);
        }

        // LAS SEMILLAS (07-11-2026): el mismo mazo con la misma semilla (retos
        // del dia, codigos de Ascenso). Con el filtro "la juega Flat MC" de
        // Forge, que desde el 07-11-2026 ya es rapido (precalcula la lista y
        // normaliza sin expresiones regulares): el nuestro con memoria
        // (FlatMcKeptCache, por el cuelgue de Ascenso en Android) sobraba.
        final java.util.Random previous = forge.util.MyRandom.getRandom();
        String first;
        String second;
        long ms;
        try {
            final long t0 = System.nanoTime();
            first = seededDecks();
            ms = (System.nanoTime() - t0) / 1_000_000L;
            second = seededDecks();
        } finally {
            forge.util.MyRandom.setRandom(previous);
        }
        System.out.printf(java.util.Locale.ROOT, "        (Semillas: tres mazos en %d ms)%n", ms);
        check("Semillas: con la misma semilla salen LOS MISMOS mazos (blanco-azul y Commander)",
                !first.isEmpty() && first.equals(second));
    }

    /** Tres mazos sembrados (dos por colores y uno de Commander), en texto, para comparar. */
    private static String seededDecks() {
        final StringBuilder out = new StringBuilder();
        for (final long seed : new long[] {12345L, 777L}) {
            forge.util.MyRandom.setRandom(new java.util.Random(seed));
            out.append(listOf(forge.deck.DeckgenUtil.buildColorDeck(
                    java.util.List.of("White", "Blue"), null, false))).append('|');
        }
        final PaperCard cmd = card("Atraxa, Praetors' Voice");
        if (cmd != null) {
            forge.util.MyRandom.setRandom(new java.util.Random(99L));
            out.append(listOf(forge.deck.DeckgenUtil.generateRandomCommanderDeck(
                    cmd, forge.deck.DeckFormat.Commander, true, false)));
        }
        return out.toString();
    }

    /** Las cartas del mazo con su edicion y copias, en orden: la huella para comparar. */
    private static String listOf(final forge.deck.Deck d) {
        if (d == null) {
            return "null";
        }
        final java.util.List<String> rows = new java.util.ArrayList<>();
        for (final java.util.Map.Entry<PaperCard, Integer> e : d.getMain()) {
            rows.add(e.getKey().getName() + "@" + e.getKey().getEdition() + "x" + e.getValue());
        }
        java.util.Collections.sort(rows);
        return String.join(";", rows);
    }

    /**
     * "Generar mazo" con el hechizo insignia o el companero ya puestos.
     *
     * <p>El generador de Forge solo recibe el comandante: el hechizo insignia
     * del jugador (Oathbreaker) y el companero del banquillo no los conoce, y
     * los metia tambien en el principal. Medido el 02-10-2026: 18 de 30 mazos
     * de Arlinn Kord traian su Moonmist y 18 de 30 de Runo Stromkirk su
     * Gyruda, y salian ya sin poderse guardar (<i>"must not contain more than
     * 1 copies"</i>). Lo limpia {@code GeneratedDecks.fixCopyLimits} con lo
     * que el mazo lleva fuera del principal.
     *
     * <p>Primero a mano, que no depende del azar: con el hechizo metido en el
     * principal el motor rechaza el mazo, y el arreglo lo cambia por una
     * basica. Despues por el editor de verdad, seis veces cada uno: con 3 de
     * cada 5 mazos trayendolo, seis seguidos limpios sin el arreglo saldrian
     * un 0,4% de las veces.
     */
    /**
     * "Completar" (Discord, 14-11-2026): lo que has puesto se queda, y el
     * motor rellena hasta el minimo del formato sin pasarse ni colar nada que
     * no quepa.
     */
    private static void completeKeepsWhatYouPut() {
        final DeckEditor cmd = DeckEditor.createNew(NeoFormat.COMMANDER, "completar");
        check("Completar: sin comandante no se ofrece en Commander", !cmd.canComplete());
        cmd.setCommander(card("Krenko, Mob Boss"));
        check("Completar: con comandante, si", cmd.canComplete());
        final String[] mine = {"Goblin Bushwhacker", "Goblin Chieftain", "Skirk Prospector", "Goblin Matron",
            "Lightning Bolt", "Sol Ring"};
        for (final String n : mine) {
            cmd.add(card(n), 1);
        }
        cmd.add(card("Mountain"), 14);
        final int before = cmd.mainCount();
        final int added = cmd.completeDeck();
        boolean kept = cmd.getDeck().getMain().countByName("Mountain") >= 14;
        for (final String n : mine) {
            kept &= cmd.getDeck().getMain().countByName(n) == 1;
        }
        int lands = 0;
        for (final java.util.Map.Entry<PaperCard, Integer> e : cmd.getDeck().getMain()) {
            if (e.getKey().getRules().getType().isLand()) {
                lands += e.getValue();
            }
        }
        System.out.println("  [completar] Commander: " + before + " + " + added + " = " + cmd.mainCount()
                + " (tierras " + lands + ")");
        check("Completar (Commander): llega a 99 sin quitar nada", cmd.mainCount() == 99 && kept && added == 99 - before);
        check("Completar (Commander): nada fuera de la identidad ni repetido", cmd.illegalCards().isEmpty()
                && cmd.problem() == null);
        check("Completar (Commander): una proporcion de tierras normal (30-45)", lands >= 30 && lands <= 45);
        check("Completar: un mazo ya completo no cambia", cmd.completeDeck() == 0 && cmd.mainCount() == 99);

        final DeckEditor std = DeckEditor.createNew(NeoFormat.ESTANDAR, "completar-60");
        check("Completar (60): sin cartas no hay colores de donde tirar",
                std.completeDeck() == DeckEditor.COMPLETE_NO_SOURCE);
        final List<PaperCard> legal = new ArrayList<>();
        for (final PaperCard c : FModel.getMagicDb().getCommonCards().getUniqueCards()) {
            if (legal.size() >= 3) {
                break;
            }
            if (c.getRules().getColor().isMonoColor() && c.getRules().getColor().hasRed()
                    && c.getRules().getType().isCreature() && std.rejectionReason(c) == null) {
                legal.add(c);
            }
        }
        for (final PaperCard c : legal) {
            std.add(c, 4);
        }
        final int stdBefore = std.mainCount();
        final int stdAdded = std.completeDeck();
        System.out.println("  [completar] Estandar: " + stdBefore + " + " + stdAdded + " = " + std.mainCount());
        boolean stdKept = true;
        for (final PaperCard c : legal) {
            stdKept &= std.getDeck().getMain().count(c) == 4;
        }
        check("Completar (Estandar): llega a 60 con lo tuyo dentro",
                legal.size() == 3 && std.mainCount() == 60 && stdKept);
        check("Completar (Estandar): todo legal", std.illegalCards().isEmpty() && std.problem() == null);

        // Alrededor de UNA carta (la idea de la Quest): 4 Lightning Bolt y nada
        // mas. Sale en las tablas de sinergia de Forge, asi que el resto lo
        // eligen mazos de verdad, no solo el color.
        final DeckEditor bolt = DeckEditor.createNew(NeoFormat.ESTANDAR, "completar-bolt");
        bolt.add(card("Lightning Bolt"), 4);
        final int boltAdded = bolt.completeDeck();
        System.out.println("  [completar] alrededor de Lightning Bolt: 4 + " + boltAdded + " = " + bolt.mainCount());
        check("Completar alrededor de una carta: 60, legal y con los 4 Bolt",
                bolt.mainCount() == 60 && bolt.problem() == null
                        && bolt.getDeck().getMain().countByName("Lightning Bolt") == 4);

        // La Quest: Forge deja 40 (DeckFormat.QuestDeck), y Completar pregunta
        // si hasta 40 o hasta 60, como los rivales (Discord, 15-11-2026).
        final DeckEditor quest = new DeckEditor(new DeckContext() {
            @Override public String getLabel() { return "Quest"; }
            @Override public forge.deck.DeckFormat deckFormat() { return forge.game.GameType.Quest.getDeckFormat(); }
            @Override public forge.util.storage.IStorage<Deck> storage() {
                return new forge.util.storage.StorageBase<>("quest", "quest", new java.util.HashMap<>());
            }
        }, new Deck("completar-quest"));
        check("Completar (Quest): se elige entre 40 y 60",
                java.util.Arrays.equals(quest.completeSizes(), new int[] {40, 60}) && quest.mainTarget() == 40);
        quest.add(card("Lightning Bolt"), 4);
        final int questAdded = quest.completeDeck(60);
        System.out.println("  [completar] Quest: 4 + " + questAdded + " = " + quest.mainCount());
        check("Completar (Quest): con 60 llega a 60 con los 4 Bolt", quest.mainCount() == 60
                && quest.getDeck().getMain().countByName("Lightning Bolt") == 4 && quest.mainTarget() == 40);
        check("Completar: fuera de la Quest no se pregunta", std.completeSizes().length == 1);
    }

    private static void generatedDeckSkipsWhatIsAlreadyInTheDeck() {
        final PaperCard arlinn = card("Arlinn Kord");
        // El hechizo que mas se juega con ella: el que mas le sale al generador.
        final PaperCard spell = mostPlayedWith("Oathbreaker", arlinn,
                c -> c.getRules().canBeSignatureSpell());
        check("Generar con hechizo insignia: la matriz de Oathbreaker le da hechizos a "
                + arlinn.getName() + (spell == null ? "" : " (" + spell.getName() + ")"), spell != null);
        if (spell == null) {
            return;
        }

        // 1. A mano.
        final DeckEditor byHand = DeckEditor.createNew(NeoFormat.OATHBREAKER, "prueba-gen-insignia");
        byHand.setCommander(arlinn);
        byHand.setCommander(spell);
        byHand.add(card("Forest"), 57);
        byHand.addAnyway(spell, 1);
        final Deck deck = byHand.getDeck();
        final String before = byHand.problem();
        check("Generar con hechizo insignia: el motor rechaza el hechizo repetido en el principal ("
                + before + ")", before != null);
        final int swapped = GeneratedDecks.fixCopyLimits(deck, byHand.deckFormat(),
                deck.get(forge.deck.DeckSection.Commander));
        final String after = byHand.problem();
        check("Generar con hechizo insignia: sale del principal por una basica y el mazo es legal"
                        + (after == null ? "" : " -> " + after),
                swapped == 1 && deck.getMain().countByName(spell.getName()) == 0
                        && deck.getMain().countAll() == 58 && after == null);
        check("Generar con hechizo insignia: y el de la zona de mando sigue puesto",
                spell.equals(byHand.signatureSpell()));

        // 2. Por el editor, como el boton.
        generatesWithout(NeoFormat.OATHBREAKER, arlinn, spell, null, spell);

        final PaperCard runo = card("Runo Stromkirk");
        final PaperCard gyruda = card("Gyruda, Doom of Depths");
        check("Generar con companero: la matriz de Commander trae a Gyruda para Runo Stromkirk",
                mostPlayedWith("Commander", runo, c -> c.getName().equals(gyruda.getName())) != null);
        generatesWithout(NeoFormat.COMMANDER, runo, null, gyruda, gyruda);
    }

    /** Seis mazos generados con esa zona de mando y ese companero: ninguno repite {@code watch}. */
    private static void generatesWithout(final NeoFormat format, final PaperCard head,
            final PaperCard signature, final PaperCard companion, final PaperCard watch) {
        int repeated = 0;
        int bad = 0;
        String last = null;
        for (int i = 0; i < 6; i++) {
            final DeckEditor editor = DeckEditor.createNew(format, "prueba-gen-fuera-" + i);
            editor.setCommander(head);
            if (signature != null) {
                editor.setCommander(signature);
            }
            if (companion != null) {
                editor.setCompanion(companion);
            }
            if (editor.generateForCommander() < 0) {
                bad++;
                last = "el generador no ha devuelto nada";
                continue;
            }
            if (editor.getDeck().getMain().countByName(watch.getName()) > 0) {
                repeated++;
            }
            final String problem = editor.problem();
            if (problem != null) {
                bad++;
                last = problem;
            }
        }
        check("Generar " + format + " (" + head.getName() + " + " + watch.getName()
                        + "): seis mazos sin repetirlo y legales"
                        + (last == null ? "" : " -> " + repeated + " lo repiten; " + last),
                repeated == 0 && bad == 0);
    }

    /** La carta de la matriz del generador que mas se juega con ese comandante y cumple {@code which}. */
    private static PaperCard mostPlayedWith(final String matrix, final PaperCard commander,
            final java.util.function.Predicate<PaperCard> which) {
        final java.util.Map<String, List<java.util.Map.Entry<PaperCard, Integer>>> pools =
                forge.deck.CardRelationMatrixGenerator.cardPools.get(matrix);
        final List<java.util.Map.Entry<PaperCard, Integer>> pool =
                pools == null ? null : pools.get(commander.getName());
        if (pool == null) {
            return null;
        }
        PaperCard best = null;
        int most = 0;
        for (final java.util.Map.Entry<PaperCard, Integer> e : pool) {
            if (which.test(e.getKey()) && e.getValue() > most) {
                best = e.getKey();
                most = e.getValue();
            }
        }
        return best;
    }

    /**
     * "Generar mazo" con un comandante que admite companero de mando (Partner,
     * Background, Doctor...).
     *
     * <p>El generador de Forge le busca <b>siempre</b> un companero suyo, al
     * azar, y monta 98 cartas para la identidad de los dos; el editor tiraba
     * ese companero y se quedaba el principal. Medido el 02-10-2026: Thrasios
     * solo, <b>20 de 20</b> mazos con 7-30 cartas fuera de su identidad y una
     * carta de menos (98 + 1); Thrasios con Tymna, <b>14 de 30</b> fuera de
     * identidad (cuando el generador le elegia a Rograkh o a Kraum). Ahora se
     * monta para la zona de mando del jugador:
     * {@link GeneratedDecks#forCommandZone}.
     *
     * <p>Seis mazos de cada. Sin el arreglo, Thrasios solo sale en rojo
     * siempre, y la pareja sale seis veces limpia un 2% de las veces. Y lo
     * mismo en Tiny Leaders, que el generador monta con la misma matriz y el
     * mismo companero al azar.
     */
    private static void generatedDeckFitsTheCommandZone() {
        final PaperCard thrasios = card("Thrasios, Triton Hero");
        final PaperCard tymna = card("Tymna the Weaver");
        generatesForCommandZone(NeoFormat.COMMANDER, thrasios, null);
        generatesForCommandZone(NeoFormat.COMMANDER, thrasios, tymna);
        generatesForCommandZone(NeoFormat.TINY_LEADERS, thrasios, tymna);
    }

    /**
     * Seis mazos para esa zona de mando: dentro de su identidad, legales, con
     * la zona de mando tal cual y, si hay companero, con cartas de sus colores.
     * La identidad se calcula aqui aparte, sin preguntarle al editor: es
     * justo lo que se esta comprobando.
     */
    private static void generatesForCommandZone(final NeoFormat format, final PaperCard head,
                                                final PaperCard partner) {
        final forge.card.ColorSet own = head.getRules().getColorIdentity();
        final forge.card.ColorSet identity = partner == null ? own
                : forge.card.ColorSet.combine(own, partner.getRules().getColorIdentity());
        final String who = format.deckFormat() + " " + head.getName()
                + (partner == null ? " solo" : " + " + partner.getName());
        int outside = 0;
        int withPartnerColours = 0;
        int bad = 0;
        String last = null;
        for (int i = 0; i < 6; i++) {
            final DeckEditor editor = DeckEditor.createNew(format, "prueba-gen-partner-" + i);
            editor.setCommander(head);
            if (partner != null && !editor.setCommander(partner)) {
                bad++;
                last = "el editor no acepta a " + partner.getName() + " de companero";
                continue;
            }
            if (editor.generateForCommander() < 0) {
                bad++;
                last = "el generador no ha devuelto nada";
                continue;
            }
            boolean partnerColours = false;
            for (final java.util.Map.Entry<PaperCard, Integer> e : editor.getDeck().getMain()) {
                final forge.card.ColorSet ci = e.getKey().getRules().getColorIdentity();
                if (!ci.hasNoColorsExcept(identity)) {
                    outside += e.getValue();
                } else if (!ci.hasNoColorsExcept(own)) {
                    partnerColours = true;
                }
            }
            if (partnerColours) {
                withPartnerColours++;
            }
            if (editor.commanders().size() != (partner == null ? 1 : 2)) {
                bad++;
                last = "la zona de mando ha cambiado: " + editor.commanders();
                continue;
            }
            final String problem = editor.problem();
            if (problem != null) {
                bad++;
                last = problem;
            }
        }
        check("Generar " + who + ": seis mazos dentro de su identidad y legales"
                        + (outside == 0 && last == null ? ""
                                : " -> " + outside + " cartas fuera de la identidad"
                                        + (last == null ? "" : "; " + last)),
                outside == 0 && bad == 0);
        if (partner != null) {
            check("Generar " + who + ": con cartas de los colores del companero ("
                    + withPartnerColours + " de 6)", withPartnerColours == 6);
        }
    }

    /**
     * "Genérame uno" en el selector de rival (la auditoría del motor, apartado B6, segunda
     * mitad): {@code DeckgenUtil.generateCommanderDeck}, la fachada que
     * elige el comandante Y monta el mazo en la misma llamada.
     *
     * <p>Aquí el mazo NO pasa por {@code DeckEditor} — se le da directo al
     * {@code RegisteredPlayer} del rival, como cualquier mazo elegido a mano
     * — así que la comprobación es independiente: que el motor lo declare
     * conforme con {@code DeckFormat.Commander.getDeckConformanceProblem}.
     *
     * <p>Se prueba {@link GeneratedDecks#commanderDeck}, que es lo que recibe
     * el jugador, y no el generador pelado: el 02-10-2026 esto falló UNA vez
     * con Brad Boimler y tres pasadas seguidas salieron verdes. Era Gleemox
     * ({@code DeckLimit:0}), que el generador mete en ~1 de cada 100 mazos.
     * Si vuelve a fallar, el motivo del motor sale en la propia linea.
     */
    private static void generatesARandomOpponentDeck() {
        Deck generated = null;
        try {
            generated = GeneratedDecks.commanderDeck(true, forge.game.GameType.Commander);
        } catch (final RuntimeException e) {
            System.out.println("        (Generar rival: excepcion " + e + ")");
        }
        check("Generar rival: el motor monta un mazo de verdad", generated != null);
        if (generated == null) {
            return;
        }
        check("Generar rival: tiene comandante", !generated.getCommanders().isEmpty());
        final String problem = commanderProblem(generated);
        check("Generar rival: cumple las reglas de construcción de Commander"
                + (problem == null ? "" : " -> " + problem), problem == null);
        System.out.printf(java.util.Locale.ROOT,
                "        (Generar rival: comandante %s, %d cartas en el principal)%n",
                generated.getCommanders().isEmpty() ? "?" : generated.getCommanders().get(0).getName(),
                generated.getMain().countAll());

        // Con otro problema ya puesto, la prueba de Gleemox saldria en rojo
        // por arrastre: un fallo de verdad contado tres veces.
        if (problem == null) {
            generatedDecksDropGleemox(generated);
        }
    }

    /**
     * Los que has marcado para que no les toquen a los rivales (Discord,
     * 24-12-2026: "blacklist decks from the ai's random pool"). Con los
     * preconstruidos de verdad y por los sorteos de la sala y de la Horda, que
     * son los del juego; el del inicio usa las mismas dos funciones.
     */
    private static void bannedDecksAreNotRivals() {
        final forge.neo.match.NeoFormat cmd = forge.neo.match.NeoFormat.COMMANDER;
        final java.util.List<Deck> all = cmd.decks();
        final java.util.List<String> stock = new java.util.ArrayList<>();
        for (final Deck d : all) {
            if (!cmd.isMine(d) && !stock.contains(d.getName())) {
                stock.add(d.getName());
            }
        }
        final java.util.List<String> touched = new java.util.ArrayList<>();
        for (final String n : stock) {
            if (!RivalDecks.banned(cmd, n)) {
                touched.add(n);
            }
        }
        try {
            if (touched.size() == stock.size()) {
                final java.util.List<Deck> two = java.util.List.of(new Deck("neo-ban-a"), new Deck("neo-ban-b"));
                check("Rival vetado: sin ninguno marcado, la lista es la misma",
                        RivalDecks.allowed(cmd, two) == two && RivalDecks.allowedOrAll(cmd, two) == two);
            }
            // Todos menos dos: el sorteo solo puede dar uno de esos dos.
            final java.util.List<String> left = touched.subList(0, Math.min(2, touched.size()));
            for (final String n : touched) {
                if (!left.contains(n)) {
                    RivalDecks.ban(cmd, n, true);
                }
            }
            boolean lobby = true;
            boolean horde = true;
            final java.util.Random rnd = new java.util.Random(24);
            for (int i = 0; i < 40; i++) {
                final Deck a = forge.neo.net.NeoLobby.randomAiDeck(cmd);
                final Deck b = forge.neo.horde.HordeBattle.randomAlly(cmd, rnd);
                lobby &= a != null && !RivalDecks.banned(cmd, a);
                horde &= b != null && !RivalDecks.banned(cmd, b);
            }
            check("Rival vetado: de " + stock.size() + " con " + (touched.size() - left.size())
                    + " marcados, la IA de la sala nunca saca uno", lobby);
            check("Rival vetado: ni un aliado de la Horda", horde);
            final java.util.List<Deck> torneo = forge.neo.tournament.TournamentRivals.playable(all, cmd);
            check("Rival vetado: ni un torneo (" + torneo.size() + " jugables)",
                    !torneo.isEmpty() && torneo.stream().noneMatch(d -> RivalDecks.banned(cmd, d)));
            check("Rival vetado: es por formato, en Brawl no cuenta",
                    touched.size() < 3 || !RivalDecks.banned(forge.neo.match.NeoFormat.BRAWL, touched.get(2)));
            // Marcados TODOS: nadie se queda sin mazo.
            for (final String n : left) {
                RivalDecks.ban(cmd, n, true);
            }
            final java.util.List<Deck> onlyStock = new java.util.ArrayList<>();
            for (final Deck d : all) {
                if (stock.contains(d.getName())) {
                    onlyStock.add(d);
                }
            }
            check("Rival vetado: con todos marcados no queda ninguno, y entonces vale la lista entera",
                    RivalDecks.allowed(cmd, onlyStock).isEmpty()
                            && RivalDecks.allowedOrAll(cmd, onlyStock) == onlyStock
                            && forge.neo.net.NeoLobby.randomAiDeck(cmd) != null);
        } finally {
            for (final String n : touched) {
                RivalDecks.ban(cmd, n, false);
            }
        }
        // Renombrar se la lleva; la copia de duplicar, no.
        final String from = "neo-ban-origen";
        final String to = "neo-ban-destino";
        final String copy = "neo-ban-copia";
        try {
            final Deck d = new Deck(from);
            cmd.storage().add(d);
            RivalDecks.ban(cmd, from, true);
            DeckCollections.duplicateDeck(cmd, null, true, cmd.storage().get(from), copy);
            check("Rival vetado: la copia de duplicar no lleva la marca", !RivalDecks.banned(cmd, copy));
            DeckCollections.renameDeck(cmd, null, cmd.storage().get(from), to);
            check("Rival vetado: al renombrar, la marca va con el mazo",
                    RivalDecks.banned(cmd, to) && !RivalDecks.banned(cmd, from));
            // Y desde el editor (nombre nuevo + Guardar), con el bracket puesto a mano.
            DeckBracket.mark(cmd, to, 4);
            final DeckEditor editor = new DeckEditor(cmd, new Deck(cmd.storage().get(to), to));
            editor.setName(from);
            editor.save();
            check("Rival vetado: renombrar desde el editor se lleva la marca y el bracket",
                    RivalDecks.banned(cmd, from) && !RivalDecks.banned(cmd, to)
                            && Integer.valueOf(4).equals(DeckBracket.marked(cmd, from))
                            && DeckBracket.marked(cmd, to) == null);
        } finally {
            for (final String n : java.util.List.of(from, to, copy)) {
                RivalDecks.ban(cmd, n, false);
                DeckBracket.mark(cmd, n, null);
                if (cmd.storage().contains(n)) {
                    cmd.storage().delete(n);
                }
            }
        }
    }

    /**
     * Un mazo a medio hacer no sale de rival al azar (Discord, 07-10-2026:
     * "the ai rolled the unfinished deck ... I hadn't added lands yet"). Con
     * uno a medias y uno legal, el legal va delante; el orden de los legales no
     * cambia; y si solo hay a medias, salen igual.
     */
    private static void unfinishedDecksAreNotRivals() {
        final Deck full;
        try {
            full = GeneratedDecks.commanderDeck(true, forge.game.GameType.Commander);
        } catch (final RuntimeException e) {
            check("Rival al azar: no se pudo generar un mazo legal (" + e + ")", false);
            return;
        }
        final Deck half = new Deck("a medias");
        half.getOrCreate(forge.deck.DeckSection.Commander).add(full.getCommanders().get(0), 1);
        int n = 0;
        for (final java.util.Map.Entry<forge.item.PaperCard, Integer> e : full.getMain()) {
            if (!e.getKey().getRules().getType().isLand() && n < 25) {
                half.getMain().add(e.getKey(), 1);
                n++;
            }
        }
        final forge.game.GameType t = forge.game.GameType.Commander;
        final java.util.List<Deck> order = RivalDecks.readyFirst(java.util.List.of(half, full), t);
        check("Rival al azar: un mazo de 25 cartas sin tierras no vale de rival",
                !RivalDecks.ready(half, t) && RivalDecks.ready(full, t));
        check("Rival al azar: el legal sale antes que el que esta a medias",
                order.get(0) == full && order.get(1) == half);
        check("Rival al azar: si solo hay mazos a medias, siguen saliendo",
                RivalDecks.readyFirst(java.util.List.of(half), t).size() == 1);

        // Lo mismo mirando solo los que van saliendo (firstFree, 08-10-2026):
        // el legal antes que el de delante a medias, no repite, y si solo
        // queda uno a medias sale ese. Y el que vale corta la busqueda: el
        // de detras no se llega a comprobar.
        final java.util.Set<String> used = new java.util.HashSet<>();
        final java.util.Map<Deck, Boolean> seen = new java.util.IdentityHashMap<>();
        final Deck behind = new Deck("detras");
        final Deck first = RivalDecks.firstFree(java.util.List.of(half, full, behind), t, used, seen);
        final Deck second = RivalDecks.firstFree(java.util.List.of(half, full), t, used, seen);
        final Deck third = RivalDecks.firstFree(java.util.List.of(half, full), t, used, seen);
        check("Rival al azar (uno a uno): el legal primero, luego el que queda, y sin repetir",
                first == full && second == half && third == null && !seen.containsKey(behind));

        // Dos rivales con el mismo comandante y otro nombre (Discord, 31-12-2026).
        final Deck twin = new Deck(full, "el mismo con otro nombre");
        Deck other = null;
        for (int i = 0; i < 20 && other == null; i++) {
            final Deck d = GeneratedDecks.commanderDeck(true, t);
            if (!d.getCommanders().get(0).getName().equals(full.getCommanders().get(0).getName())) {
                other = new Deck(d, "otro comandante");
            }
        }
        used.clear();
        final java.util.List<Deck> bag = java.util.List.of(full, twin, other);
        final java.util.Map<Deck, Boolean> known = new java.util.IdentityHashMap<>();
        check("Rival al azar: antes otro comandante que el mismo con otro nombre, y si no queda otro, ese",
                RivalDecks.firstFree(bag, t, used, known) == full && RivalDecks.firstFree(bag, t, used, known) == other
                        && RivalDecks.firstFree(bag, t, used, known) == twin);
        check("Rival al azar: el torneo deja los repetidos para el final",
                RivalDecks.spread(bag).equals(java.util.List.of(full, other, twin)));
        check("Rival al azar: en la sala y con los aliados de la Horda, tampoco; y si solo quedan repetidos, sale uno",
                RivalDecks.different(bag, java.util.List.of(full)).equals(java.util.List.of(other))
                        && RivalDecks.different(java.util.List.of(twin), java.util.List.of(full)).equals(java.util.List.of(twin)));
    }

    /**
     * Lo que arregla {@link GeneratedDecks#fixCopyLimits}, sin esperar al 1%
     * en que el generador saca Gleemox: se le mete a mano en el sitio de un
     * hechizo y se mira que salga por una basica, con el mazo en su tamaño.
     *
     * <p>Antes, que el motor la rechace de verdad: si algun dia Forge le quita
     * el {@code DeckLimit:0}, el arreglo sobra y esta prueba lo dice en vez de
     * dar un verde que no demuestra nada.
     */
    private static void generatedDecksDropGleemox(final Deck deck) {
        final PaperCard gleemox = FModel.getMagicDb().getCommonCards().getCard("Gleemox");
        if (gleemox == null) {
            System.out.println("        (Gleemox ya no esta en Forge: nada que probar)");
            return;
        }
        PaperCard spell = null;
        for (final java.util.Map.Entry<PaperCard, Integer> e : deck.getMain()) {
            if (!e.getKey().getRules().getType().isLand()) {
                spell = e.getKey();
                break;
            }
        }
        if (spell == null) {
            check("Gleemox: el mazo generado trae algun hechizo que cambiar", false);
            return;
        }
        final int size = deck.getMain().countAll();
        deck.getMain().remove(spell, 1);
        deck.getMain().add(gleemox, 1);
        final String before = commanderProblem(deck);
        check("Gleemox: el motor la da por ilegal (" + before + ")",
                before != null && before.contains("Gleemox"));

        final int swapped = GeneratedDecks.fixCopyLimits(deck, forge.deck.DeckFormat.Commander);
        final String after = commanderProblem(deck);
        check("Gleemox: se cambia por una basica y el mazo vuelve a ser legal"
                        + (after == null ? "" : " -> " + after),
                swapped == 1 && deck.getMain().countByName("Gleemox") == 0
                        && deck.getMain().countAll() == size && after == null);
        check("Gleemox: un mazo sin nada de mas no se toca",
                GeneratedDecks.fixCopyLimits(deck, forge.deck.DeckFormat.Commander) == 0
                        && deck.getMain().countAll() == size);

        // MANA DE LA IDENTIDAD CON UN COMANDANTE INCOLORO (Discord, 07-11-2026,
        // Ascenso con Molecule Man): Arcane Signet y compania no dan nada.
        check("Sin colores: Arcane Signet, Commander's Sphere y Command Tower no dan nada; Opal Palace y Sol Ring si",
                GeneratedDecks.deadWithoutColours(card("Arcane Signet"))
                        && GeneratedDecks.deadWithoutColours(card("Commander's Sphere"))
                        && GeneratedDecks.deadWithoutColours(card("Command Tower"))
                        && !GeneratedDecks.deadWithoutColours(card("Opal Palace"))
                        && !GeneratedDecks.deadWithoutColours(card("Sol Ring")));
        for (final String cmdName : new String[] {"Kozilek, the Great Distortion", "Krenko, Mob Boss"}) {
            final Deck d = new Deck("prueba");
            d.getOrCreate(forge.deck.DeckSection.Commander).add(card(cmdName), 1);
            for (final String n : new String[] {"Arcane Signet", "Commander's Sphere", "Command Tower",
                    "Opal Palace", "Sol Ring"}) {
                d.getMain().add(card(n), 1);
            }
            final boolean colourless = cmdName.startsWith("Kozilek");
            final int out = GeneratedDecks.fixCopyLimits(d, forge.deck.DeckFormat.Commander);
            check("Sin colores: con " + cmdName + (colourless
                            ? " salen las tres y entran basicas (quedan Opal Palace y Sol Ring)"
                            : " no se toca nada"),
                    d.getMain().countAll() == 5 && (colourless
                            ? out == 3 && d.getMain().countByName("Arcane Signet") == 0
                                    && d.getMain().countByName("Command Tower") == 0
                                    && d.getMain().countByName("Opal Palace") == 1
                                    && d.getMain().countByName("Sol Ring") == 1
                            : out == 0 && d.getMain().countByName("Arcane Signet") == 1));
        }
    }

    private static String commanderProblem(final Deck deck) {
        return forge.game.GameType.Commander.getDeckFormat().getDeckConformanceProblem(deck);
    }

    /** Cuantos mazos crudos se generan para buscar reliquias coladas. */
    private static final int RELIC_DECKS = 30;

    /**
     * Que un mazo generado no traiga cartas de Ascenso.
     *
     * <p>Discord, 10-10-2026, con captura: <i>"Forgefather's Anvil is broken.
     * Can't play it"</i> — una reliquia en el mazo de salida de una run de
     * Commander. El generador sin {@code isCardGen} baraja
     * {@code getAllCards()} entero para un mazo <b>humano</b>, sin mirar
     * ninguna marca, y {@code CardDb.addCard} las deja ahi nada mas
     * registrarlas (al reves que {@code getUniqueCards()}, no hace falta
     * reindexar). Es el camino del mazo de salida de Ascenso cuando la matriz
     * no conoce al comandante, el de "Generar mazo" y el de la Quest.
     *
     * <p>Primero se mira que el caso <b>existe</b>, con la semilla fija: si el
     * generador crudo no colara ninguna, el verde de la limpieza no
     * demostraria nada. Si un dia Forge las aparta solo, este primer punto se
     * pone en rojo y la limpieza sobra — pero eso hay que saberlo.
     */
    private static void ascentCardsStayOutOfGeneratedDecks() {
        AscentRelics.install();
        final Set<String> ours = AscentRelics.allCardNames();
        final PaperCard head = FModel.getMagicDb().getCommonCards().getCard("Giada, Font of Hope");
        if (head == null || ours.isEmpty()) {
            check("reliquias en mazos generados: estan Giada y las reliquias", false);
            return;
        }
        final java.util.Random previous = forge.util.MyRandom.getRandom();
        int raw = 0;
        int rawCards = 0;
        int dirty = 0;
        boolean sameSize = true;
        forge.util.MyRandom.setRandom(new java.util.Random(20261010L));
        try {
            for (int i = 0; i < RELIC_DECKS; i++) {
                final Deck d = forge.deck.DeckgenUtil.generateRandomCommanderDeck(
                        head, forge.deck.DeckFormat.Commander, false, false, 2);
                final int n = countByNames(d, ours);
                if (n > 0) {
                    raw++;
                    rawCards += n;
                }
                final int size = d.getMain().countAll();
                GeneratedDecks.fixCopyLimits(d, forge.deck.DeckFormat.Commander);
                if (countByNames(d, ours) > 0) {
                    dirty++;
                }
                sameSize &= d.getMain().countAll() == size;
            }
        } finally {
            forge.util.MyRandom.setRandom(previous);
        }
        check("reliquias: el generador crudo de un mazo humano las cuela (" + raw + " de "
                + RELIC_DECKS + " mazos de Giada, " + rawCards + " cartas), que es lo que hay"
                + " que limpiar", raw > 0);
        check("reliquias: limpiado, ningun mazo generado trae una"
                        + (dirty > 0 ? " (" + dirty + " con alguna)" : "")
                        + ", y todos siguen con su tamanyo",
                dirty == 0 && sameSize);

        // Y una run montada ANTES del arreglo, con la reliquia ya dentro.
        final PaperCard anvil = FModel.getMagicDb().getCommonCards().getCard("Forgefather's Anvil");
        final PaperCard plains = FModel.getMagicDb().getCommonCards().getCard("Plains");
        final PaperCard swords = FModel.getMagicDb().getCommonCards().getCard("Swords to Plowshares");
        if (anvil == null || plains == null || swords == null) {
            check("reliquias: estan Forgefather's Anvil, Plains y Swords to Plowshares", false);
            return;
        }
        final Deck old = new Deck("ascenso-de-antes");
        old.getOrCreate(forge.deck.DeckSection.Commander).add(head);
        old.getMain().add(plains, 30);
        old.getMain().add(swords, 1);
        old.getMain().add(anvil, 1);
        final int swapped = GeneratedDecks.dropCustomCards(old);
        check("reliquias: en un mazo que ya la traia, se cambia por su basica y el mazo sigue"
                        + " con 32",
                swapped == 1 && old.getMain().countByName(anvil.getName()) == 0
                        && old.getMain().countByName("Plains") == 31
                        && old.getMain().countByName(swords.getName()) == 1
                        && old.getMain().countAll() == 32);
        check("reliquias: la segunda vez no hay nada que cambiar",
                GeneratedDecks.dropCustomCards(old) == 0 && old.getMain().countAll() == 32);

        // Y las que no se pueden jugar (Discord, 04-11-2026: Garruk the Slayer,
        // de los Prerelease Challenge, en un mazo de Ascenso). Las de
        // suspender, si.
        final PaperCard slayer = FModel.getMagicDb().getCommonCards().getCard("Garruk the Slayer");
        final PaperCard vision = FModel.getMagicDb().getCommonCards().getCard("Ancestral Vision");
        final PaperCard bloom = FModel.getMagicDb().getCommonCards().getCard("Lotus Bloom");
        check("sin coste: Garruk the Slayer no va en ningun mazo; Ancestral Vision, Lotus Bloom"
                        + " y Plains si",
                slayer != null && GeneratedDecks.notForDecks(slayer)
                        && vision != null && !GeneratedDecks.notForDecks(vision)
                        && bloom != null && !GeneratedDecks.notForDecks(bloom)
                        && !GeneratedDecks.notForDecks(plains));
        if (slayer != null) {
            old.getMain().add(slayer, 1);
            check("sin coste: en un mazo que ya la traia, se cambia por su basica",
                    GeneratedDecks.dropCustomCards(old) == 1
                            && old.getMain().countByName(slayer.getName()) == 0
                            && old.getMain().countAll() == 33);
        }
    }

    private static int countByNames(final Deck deck, final Set<String> names) {
        int n = 0;
        for (final java.util.Map.Entry<PaperCard, Integer> e : deck.getMain()) {
            if (names.contains(e.getKey().getName())) {
                n += e.getValue();
            }
        }
        return n;
    }

    /**
     * Que el catalogo del deck builder NO enseñe las cartas de Ascenso
     * (las 35 reliquias y el segundo aliento del jefe).
     *
     * <p><b>No es paranoia, es un fallo real que se cazo aqui mismo.</b>
     * {@code AscentRelics} las registra con {@code AI:RemoveDeck:All}, que
     * solo evita que un mazo ALEATORIO las incluya — no las saca de
     * {@code getUniqueCards()}, que es de donde tira {@link CardIndex}.
     * Nada mas registrarlas no aparecen ahi ({@code CardDb.addCard} no
     * reindexa), pero <b>si</b> en cuanto el motor rehace la base entera.
     *
     * <p>⚠️ Y eso hay que <b>forzarlo</b>. Hasta el 02-10-2026 esto miraba
     * justo despues de {@code install()}, contando con que la reindexacion
     * "llega jugando" — y desde Forge #11763 (rebase del 09-09-2026) ya no
     * llega: el catalogo no traia ni una reliquia y el verde no demostraba
     * nada, con o sin filtro. Ahora se meten a la fuerza
     * ({@code AscentRelics.exposeInUniqueCardsForTest}), se exige que esten
     * todas, y solo entonces se construye el {@link CardIndex} de verdad,
     * que es el camino que sigue la pantalla del jugador. Va la ultima del
     * comprobador porque ya no se pueden sacar.
     */
    private static void ascentCardsStayOutOfTheCatalogue() {
        AscentRelics.install();
        final Set<String> ours = AscentRelics.allCardNames();
        if (ours.isEmpty()) {
            check("hay reliquias de Ascenso que comprobar", false);
            return;
        }
        final int solas = AscentRelics.countInUniqueCards();
        final int dentro = AscentRelics.exposeInUniqueCardsForTest();
        check("las " + ours.size() + " cartas de Ascenso estan en el catalogo del motor, que es"
                + " el caso que el filtro tiene que aguantar (forzado: " + dentro
                + "; solas habia " + solas + ")", dentro == ours.size());
        if (dentro != ours.size()) {
            return;
        }
        final CardIndex index = CardIndex.of(FModel.getMagicDb().getCommonCards().getUniqueCards());
        int intrusas = 0;
        for (int i = 0; i < index.size(); i++) {
            if (ours.contains(index.cardAt(i).getName())) {
                intrusas++;
            }
        }
        check("el catalogo del deck builder no ensenya ninguna de las " + ours.size()
                + " cartas de Ascenso" + (intrusas > 0 ? " (" + intrusas + " coladas)" : ""),
                intrusas == 0);
    }

    // ---------------------------------------------------------------

    /**
     * Oathbreaker tiene DOS huecos en la zona de mando, y los dos se rellenan.
     *
     * <p>Reportado por un jugador el 21-09-2026: no habia forma de poner el
     * hechizo insignia. El editor solo conocia "comandante", y para este
     * formato eso es {@code canBeOathbreaker()} — planeswalkers — asi que un
     * instantaneo no salia en el selector y {@code setCommander} lo rechazaba.
     * El mazo se quedaba para siempre en "is missing a signature spell", y
     * pegar una lista de Moxfield <b>perdia</b> el hechizo por el mismo sitio.
     */
    private static void oathbreakerHasTwoSlots() {
        final DeckEditor editor = DeckEditor.createNew(NeoFormat.OATHBREAKER, "prueba");
        final PaperCard oath = card("Chandra, Fire Artisan");
        final PaperCard spell = card("Lightning Bolt");

        check("Oathbreaker: el formato declara los dos huecos",
                editor.usesCommander() && editor.usesSignatureSpell());
        check("Oathbreaker: entra el planeswalker", editor.setCommander(oath));
        check("Oathbreaker: entra el hechizo insignia", editor.setCommander(spell));

        // Lo que fallaba: el segundo vaciaba la zona y se llevaba al primero.
        check("Oathbreaker: el planeswalker sigue puesto",
                oath.equals(editor.mainCommander()));
        check("Oathbreaker: y el hechizo tambien",
                spell.equals(editor.signatureSpell()));
        check("Oathbreaker: la zona de mando tiene exactamente 2",
                editor.commanders().size() == 2);

        // Cambiar de planeswalker sustituye SOLO al planeswalker.
        final PaperCard other = card("Jaya, Venerated Firemage");
        check("Oathbreaker: se cambia de oathbreaker", editor.setCommander(other));
        check("Oathbreaker: el nuevo esta puesto", other.equals(editor.mainCommander()));
        check("Oathbreaker: y el hechizo NO se ha ido",
                spell.equals(editor.signatureSpell()));
        check("Oathbreaker: siguen siendo 2", editor.commanders().size() == 2);

        // La identidad de color la fija el oathbreaker, no el hechizo: si el
        // hechizo contara, la interfaz daria por buenas cartas que el motor
        // rechaza al guardar.
        check("Oathbreaker: una carta roja entra",
                editor.add(card("Goblin Guide"), 1) == 1);
        check("Oathbreaker: una azul NO entra",
                editor.add(card("Counterspell"), 1) == 0);

        // Y el selector del hueco del hechizo ofrece instantaneos y conjuros.
        final List<PaperCard> spells = editor.signatureCandidates("Lightning Bolt", 20);
        check("Oathbreaker: el selector del hechizo encuentra el instantaneo",
                spells.stream().anyMatch(c -> "Lightning Bolt".equals(c.getName())));
        check("Oathbreaker: y el del comandante NO lo ofrece",
                editor.commanderCandidates("Lightning Bolt", 20).isEmpty());

        // El mazo entero: 58 + oathbreaker + hechizo = 60, y el motor lo da por
        // bueno. Es la comprobacion de verdad — las demas miran piezas.
        final DeckEditor full = DeckEditor.createNew(NeoFormat.OATHBREAKER, "completo");
        full.setCommander(oath);
        full.setCommander(spell);
        full.add(card("Mountain"), 58);
        check("Oathbreaker: un mazo con los dos huecos es legal",
                full.problem() == null);

        // Y sin hechizo no lo es, que es justo el estado en el que se quedaban
        // todos los mazos antes de esto.
        final DeckEditor half = DeckEditor.createNew(NeoFormat.OATHBREAKER, "sin hechizo");
        half.setCommander(oath);
        half.add(card("Mountain"), 58);
        check("Oathbreaker: sin hechizo insignia NO es legal",
                half.problem() != null);
    }

    /**
     * Y Commander no se entera de nada de lo anterior.
     *
     * <p>Todo el hueco del hechizo cuelga de {@code hasSignatureSpell()}, que
     * solo es cierto en Oathbreaker. Esta prueba existe para que se vea en rojo
     * el dia que alguien lo saque de ahi.
     */
    private static void oathbreakerDoesNotChangeCommander() {
        final DeckEditor editor = DeckEditor.createNew(NeoFormat.COMMANDER, "prueba");
        check("Commander: no tiene hechizo insignia", !editor.usesSignatureSpell());
        check("Commander: un instantaneo no es hechizo insignia",
                !editor.isSignatureSpell(card("Lightning Bolt")));
        check("Commander: un instantaneo NO puede ser comandante",
                !editor.setCommander(card("Lightning Bolt")));

        // El reemplazo de siempre: un comandante que no es companyero sustituye
        // al anterior y la zona se queda con uno.
        check("Commander: entra el primero", editor.setCommander(card("Krenko, Mob Boss")));
        check("Commander: entra el segundo", editor.setCommander(card("Talrand, Sky Summoner")));
        check("Commander: y sustituye al primero", editor.commanders().size() == 1);
        check("Commander: mainCommander devuelve ese",
                "Talrand, Sky Summoner".equals(
                        editor.mainCommander() == null ? null : editor.mainCommander().getName()));
    }

    /**
     * En la Aventura, la lista de prohibidas del formato no pinta nada — pero
     * las reglas de construccion si, y fuera de la Aventura no cambia nada.
     *
     * <p>Las tres mitades hacen falta. Quitar la comprobacion del pozo de
     * cartas es aflojar una regla, y aflojarla de mas seria peor que el fallo
     * que arregla: un mazo de Commander normal tiene que seguir rechazando lo
     * mismo que rechazaba ayer.
     *
     * <p>Sale de un informe de Reddit del 22-09-2026 sobre una partida de
     * <i>Realm of Legends</i> traida de Forge: <i>"it tells me that a lot of
     * the cards are not legal in adventure, when in fact I am using them in
     * Forge's Realm of Legends deck"</i>. Eran las 58 prohibidas en Commander y
     * las 216 rebalanceadas de Alchemy que la Aventura reparte como premio; su
     * editor no las mira nunca. Ver {@link DeckContext#enforcesCardPool()}.
     */
    private static void adventureIgnoresTheBanList() {
        final PaperCard banned = card("Mana Crypt");
        final PaperCard alchemy = card("A-Blood Artist");
        final PaperCard normal = card("Sol Ring");
        final PaperCard commander = card("Yahenni, Undying Partisan");
        final PaperCard offColour = card("Lightning Bolt");

        // 1. Fuera de la Aventura manda el formato, hoy igual que ayer.
        final DeckEditor cmd = new DeckEditor(NeoFormat.COMMANDER, new Deck("__neocheck-ban__"));
        check("Commander: Mana Crypt sigue prohibida",
                cmd.rejectionReason(banned) != null);
        check("Commander: las rebalanceadas de Arena siguen fuera",
                cmd.rejectionReason(alchemy) != null);

        // 2. Dentro, no.
        final DeckEditor adv = new DeckEditor(
                new AdventureLike(List.of(banned, alchemy, normal, commander, offColour)),
                new Deck("__neocheck-adv__"));
        check("Aventura: una prohibida en Commander entra (la dio el propio modo)",
                adv.rejectionReason(banned) == null);
        check("Aventura: una rebalanceada de Arena entra",
                adv.rejectionReason(alchemy) == null);
        check("Aventura: y lo de siempre sigue entrando",
                adv.rejectionReason(normal) == null);
        adv.add(banned, 1);
        adv.add(alchemy, 1);
        check("Aventura: puestas en el mazo, no salen marcadas como ilegales",
                adv.illegalCards().isEmpty());

        // 3. Pero las reglas de construccion, las mismas de siempre.
        check("Aventura: el singleton de Commander se sigue aplicando",
                adv.rejectionReason(banned) != null);
        check("Aventura: el comandante se acepta igual",
                adv.setCommander(commander));
        check("Aventura: la identidad de color se sigue aplicando",
                adv.rejectionReason(offColour) != null);
    }

    /**
     * <b>Lo ultimo primero</b> (pedido en itch.io el 27-09-2026): el catalogo
     * de la Aventura ordenado por cuando entro cada carta.
     *
     * <p>Lo que se rompe sin verse es el ORDEN respecto al corte: la busqueda
     * se queda con las N primeras, y ordenar despues del corte dejaria fuera
     * justo lo ultimo que ha entrado en una coleccion grande. Por eso se pide
     * con un tope menor que el pool.
     */
    private static void newestFirstOrdersByAcquisition() {
        final List<PaperCard> pool = List.of(card("Counterspell"), card("Lightning Bolt"),
                card("Llanowar Elves"), card("Serra Angel"), card("Sol Ring"));
        final DeckEditor adv = new DeckEditor(new AdventureLike(pool, java.util.Map.of(
                "Sol Ring", 300L, "Lightning Bolt", 100L, "Llanowar Elves", 200L)),
                new Deck("__neocheck-newest__"));
        check("Lo ultimo primero: el contexto de la Aventura lo ofrece", adv.tracksAcquisition());
        // Por el nombre que SE VE, que en otro idioma es otro orden, y sin
        // tildes (DeckEditor.sortName): en castellano "Angel de Serra" con
        // tilde va el primero, no detras de la Z.
        final List<PaperCard> sorted = new java.util.ArrayList<>(pool);
        sorted.sort(java.util.Comparator.comparing((PaperCard c) ->
                org.apache.commons.lang3.StringUtils.stripAccents(
                        forge.neo.card.CardText.nameOf(c).toLowerCase(java.util.Locale.ROOT))));
        final List<String> byName = names(adv.find("", false, null, 3, false).cards);
        check("Lo ultimo primero: apagado, por nombre -> " + byName,
                byName.equals(names(sorted.subList(0, 3))));
        adv.setNewestFirst(true);
        final List<String> newest = names(adv.find("", false, null, 3, false).cards);
        check("Lo ultimo primero: encendido, por hora y ANTES del corte -> " + newest,
                newest.equals(List.of("Sol Ring", "Llanowar Elves", "Lightning Bolt")));
        final List<String> all = names(adv.find("", false, null, 10, false).cards);
        final List<String> undated = new java.util.ArrayList<>(names(sorted));
        undated.retainAll(List.of("Counterspell", "Serra Angel"));
        check("Lo ultimo primero: lo que no tiene hora va detras, por nombre -> " + all,
                all.subList(3, 5).equals(undated));
        final DeckEditor cmd = new DeckEditor(NeoFormat.COMMANDER, new Deck("__neocheck-newest2__"));
        check("Lo ultimo primero: fuera de una coleccion no se ofrece", !cmd.tracksAcquisition());
    }

    /**
     * Los ordenes del catalogo que tiene el editor de Forge (itch.io,
     * 29-09-2026): cada uno pone lo esperado arriba, y se ordena ANTES del
     * corte (se pide con un tope menor que el pool).
     */
    private static void catalogueSorts() {
        final List<PaperCard> pool = List.of(card("Counterspell"), card("Lightning Bolt"),
                card("Llanowar Elves"), card("Serra Angel"), card("Sol Ring"), card("Forest"));
        final DeckEditor adv = new DeckEditor(new AdventureLike(pool, java.util.Map.of()),
                new Deck("__neocheck-sort__"));
        adv.setSort(DeckEditor.Sort.COST);
        final List<String> cost = names(adv.find("", false, null, 2, false).cards);
        check("Orden por coste: primero lo de coste 0 -> " + cost,
                new java.util.HashSet<>(cost).equals(java.util.Set.of("Forest", "Lightning Bolt"))
                        || cost.contains("Forest"));
        adv.setSort(DeckEditor.Sort.POWER);
        final List<String> power = names(adv.find("", false, null, 1, false).cards);
        check("Orden por fuerza: la criatura mas fuerte arriba -> " + power,
                power.equals(List.of("Serra Angel")));
        adv.setSort(DeckEditor.Sort.TYPE);
        final List<String> type = names(adv.find("", false, null, 10, false).cards);
        check("Orden por tipo: criaturas primero y tierras al final -> " + type,
                type.get(0).equals("Llanowar Elves") || type.get(0).equals("Serra Angel"));
        check("Orden por tipo: la tierra la ultima", type.get(type.size() - 1).equals("Forest"));
        adv.setSort(DeckEditor.Sort.COLOR);
        final List<String> colour = names(adv.find("", false, null, 10, false).cards);
        check("Orden por color: el incoloro al final -> " + colour,
                colour.indexOf("Sol Ring") > colour.indexOf("Counterspell"));

        // Lo mas jugado con tu comandante (PlayedWith, 30-12-2026): con uno que
        // Forge conoce manda el, y con uno que no, lo mas jugado en general.
        final PaperCard atraxa = card("Atraxa, Praetors' Voice");
        PaperCard unknown = null;
        for (final PaperCard c : forge.model.FModel.getMagicDb().getCommonCards().getUniqueCards()) {
            if (unknown == null && forge.deck.DeckFormat.Commander.isLegalCommander(c.getRules())
                    && !forge.neo.ascent.AscentSynergy.knows(c)) {
                unknown = c;
            }
        }
        for (final PaperCard leader : new PaperCard[] {atraxa, unknown}) {
            final Deck led = new Deck("__neocheck-played__");
            led.getOrCreate(DeckSection.Commander).add(leader);
            final DeckEditor cmd = new DeckEditor(NeoFormat.COMMANDER, led);
            cmd.setSort(DeckEditor.Sort.PLAYED);
            final long t0 = System.nanoTime();
            final List<PaperCard> top = cmd.find("", true, null, 40, false).cards;
            final long ms = (System.nanoTime() - t0) / 1_000_000;
            final PlayedWith with = PlayedWith.of(cmd.commanders());
            boolean down = top.size() == 40;
            for (int i = 1; i < top.size(); i++) {
                final int a = with.decksWith(top.get(i - 1));
                final int b = with.decksWith(top.get(i));
                down &= !top.get(i).getRules().getType().isBasicLand();
                down &= a > b || a == b && PlayedWith.decksOverall(top.get(i - 1)) >= PlayedWith.decksOverall(top.get(i));
            }
            check("Mas jugadas con " + leader.getName() + ", de mas a menos (" + ms + " ms) -> "
                    + names(top.subList(0, Math.min(6, top.size()))), down
                    && (leader == atraxa ? with.decksWith(top.get(0)) > 0 : PlayedWith.decksOverall(top.get(0)) > 100));
        }
        check("Mas jugadas no se ofrece donde no hay comandante",
                !new DeckEditor(NeoFormat.ESTANDAR, new Deck("x")).usesCommander());

        // AL REVES (itch.io, 03-10-2026: "You can't change sort ascending or
        // decending"). Se invierte el criterio, no la lista: lo que no aplica
        // sigue al final, y se ordena ANTES del corte.
        adv.setSort(DeckEditor.Sort.COST);
        adv.setSortReversed(true);
        final List<String> costDown = names(adv.find("", false, null, 1, false).cards);
        check("Coste al reves: lo mas caro arriba, antes del corte -> " + costDown,
                costDown.equals(List.of("Serra Angel")));
        adv.setSort(DeckEditor.Sort.POWER);
        final List<String> powerUp = names(adv.find("", false, null, 10, false).cards);
        check("Fuerza al reves: la mas debil arriba y lo que no es criatura sigue al final -> " + powerUp,
                powerUp.get(0).equals("Llanowar Elves")
                        && powerUp.indexOf("Serra Angel") < powerUp.indexOf("Counterspell")
                        && powerUp.indexOf("Serra Angel") < powerUp.indexOf("Forest"));
        // Por nombre, justo la lista de al derecho dada la vuelta. Sin nombres
        // escritos: se ordena por el TRADUCIDO, y eso depende del idioma.
        adv.setSort(DeckEditor.Sort.NAME);
        final List<String> nameDown = names(adv.find("", false, null, 10, false).cards);
        adv.setSortReversed(false);
        final List<String> nameUp = new java.util.ArrayList<>(names(adv.find("", false, null, 10, false).cards));
        java.util.Collections.reverse(nameUp);
        check("Nombre al reves: la lista de la A a la Z dada la vuelta -> " + nameDown,
                nameDown.equals(nameUp));

        // EL ORDEN DEL MAZO, dentro de cada tipo (itch.io: "No sort in deck, Why ?").
        adv.add(card("Serra Angel"), 1);
        adv.add(card("Llanowar Elves"), 1);
        final String creatures = groupWith(adv, "Serra Angel");
        check("De fabrica el mazo va por coste, como antes -> " + groupNames(adv, creatures),
                groupNames(adv, creatures).equals(List.of("Llanowar Elves", "Serra Angel")));
        adv.setDeckSort(DeckEditor.Sort.COST, true);
        check("El mazo por coste al reves -> " + groupNames(adv, creatures),
                groupNames(adv, creatures).equals(List.of("Serra Angel", "Llanowar Elves")));
        adv.setDeckSort(DeckEditor.Sort.TYPE, false);
        check("TIPO no es un orden del mazo (los grupos ya son los tipos): vuelve a coste",
                adv.getDeckSort() == DeckEditor.Sort.COST);
        adv.setDeckSort(DeckEditor.Sort.COST, false);

        // EL FILTRO DEL MAZO (itch.io: "the best a filter can do ... only split
        // the deck into 2"): tipo, coste y rareza, ademas de color y texto.
        final java.util.Set<forge.card.CardType.CoreType> none = java.util.Collections.emptySet();
        final java.util.Set<Integer> noCost = java.util.Collections.emptySet();
        final java.util.Set<forge.card.CardRarity> noRarity = java.util.Collections.emptySet();
        check("Filtro del mazo: un instantaneo pasa por tipo Instantaneo",
                DeckFilter.accepts(card("Counterspell"), 0, false, "",
                        java.util.EnumSet.of(forge.card.CardType.CoreType.Instant), noCost, noRarity));
        check("Filtro del mazo: una criatura no pasa por tipo Instantaneo",
                !DeckFilter.accepts(card("Serra Angel"), 0, false, "",
                        java.util.EnumSet.of(forge.card.CardType.CoreType.Instant), noCost, noRarity));
        check("Filtro del mazo: por coste, 7 es 7 o mas y el 5 no entra en el 2",
                !DeckFilter.accepts(card("Serra Angel"), 0, false, "", none, java.util.Set.of(2), noRarity)
                        && DeckFilter.accepts(card("Serra Angel"), 0, false, "", none, java.util.Set.of(5), noRarity));
        check("Filtro del mazo: las incoloras solo con su boton",
                DeckFilter.accepts(card("Sol Ring"), 0, true, "", none, noCost, noRarity)
                        && !DeckFilter.accepts(card("Sol Ring"),
                        forge.card.MagicColor.GREEN, false, "", none, noCost, noRarity));
        adv.setSort(DeckEditor.Sort.NAME);
    }

    /** El grupo del mazo en el que esta esa carta. */
    private static String groupWith(final DeckEditor ed, final String name) {
        for (final String g : DeckEditor.GROUPS) {
            for (final java.util.Map.Entry<PaperCard, Integer> e : ed.cardsInGroup(g)) {
                if (e.getKey().getName().equals(name)) {
                    return g;
                }
            }
        }
        return "";
    }

    private static List<String> groupNames(final DeckEditor ed, final String group) {
        final List<String> out = new java.util.ArrayList<>();
        for (final java.util.Map.Entry<PaperCard, Integer> e : ed.cardsInGroup(group)) {
            out.add(e.getKey().getName());
        }
        return out;
    }

    /**
     * Ordenar por cuantas tienes y "Ocultar las ya puestas" (Discord,
     * 03-10-2026). La cantidad pone arriba la que mas tienes y las infinitas
     * (las basicas de la Aventura) al final; y lo que ya esta puesto del todo
     * sale en {@code usedUpNames}, pero no la basica ni lo que no esta en el
     * mazo. Sin empates de cantidad a proposito: a igual numero manda el
     * nombre TRADUCIDO, y eso depende del idioma con que se pase.
     */
    private static void collectionCountAndUsedUp() {
        final List<PaperCard> pool = List.of(card("Counterspell"), card("Lightning Bolt"),
                card("Llanowar Elves"), card("Serra Angel"), card("Forest"));
        final DeckEditor adv = new DeckEditor(new AdventureLike(pool, java.util.Map.of(),
                java.util.Map.of("Counterspell", 1, "Lightning Bolt", 4,
                        "Llanowar Elves", 2, "Serra Angel", 3)),
                new Deck("__neocheck-count__"));
        adv.setSort(DeckEditor.Sort.COUNT);
        final List<String> byCount = names(adv.find("", false, null, 10, false).cards);
        check("Orden por cantidad: de la que mas tienes a la que menos, las infinitas al final -> "
                        + byCount,
                byCount.equals(List.of("Lightning Bolt", "Serra Angel", "Llanowar Elves",
                        "Counterspell", "Forest")));
        final List<String> firstTwo = names(adv.find("", false, null, 2, false).cards);
        check("Orden por cantidad: ANTES del corte -> " + firstTwo,
                firstTwo.equals(List.of("Lightning Bolt", "Serra Angel")));
        adv.setSort(DeckEditor.Sort.NAME);

        // Este contexto juega con las reglas de Commander: una copia de cada.
        adv.add(card("Lightning Bolt"), 1);
        adv.add(card("Forest"), 3);
        final java.util.Set<String> used = adv.usedUpNames();
        check("Ya puestas: el Rayo (una en Commander) si; la basica y lo que no esta, no -> " + used,
                used.equals(java.util.Set.of("Lightning Bolt")));
    }

    private static List<String> names(final List<PaperCard> cards) {
        final List<String> out = new java.util.ArrayList<>();
        for (final PaperCard c : cards) {
            out.add(c.getName());
        }
        return out;
    }

    /**
     * El companero (Lurrus, Kaheera...) va al BANQUILLO, que es donde lo busca
     * el motor al empezar ({@code Player.assignCompanion}).
     *
     * <p>Informe de itch.io del 27-09-2026: no habia forma de ponerlo. El
     * editor no ensenyaba banquillo y el importador, con Lurrus solo en el
     * banquillo de Moxfield, lo tomaba por comandante: en un mazo sin zona de
     * mando salia "no se pudo hacer comandante" y ya.
     */
    private static void companionGoesToTheSideboard() {
        final PaperCard kaheera = card("Kaheera, the Orphanguard");
        final PaperCard lions = card("Savannah Lions");
        check("Companero: se reconoce la palabra clave",
                DeckEditor.isCompanionCard(kaheera) && !DeckEditor.isCompanionCard(lions));
        check("Companero: 'Doctor's companion' no es esto",
                !DeckEditor.isCompanionCard(card("Rose Tyler")));

        // 1. A mano, en un construido.
        final DeckEditor vintage = DeckEditor.createNew(NeoFormat.VINTAGE, "companero");
        check("Companero: un construido lo admite", vintage.usesCompanion());
        vintage.add(kaheera, 1);
        check("Companero: se pone", vintage.setCompanion(kaheera) == null);
        check("Companero: va al banquillo y sale del principal",
                vintage.companion() == kaheera
                        && vintage.getDeck().getMain().countByName(kaheera.getName()) == 0
                        && vintage.getDeck().get(forge.deck.DeckSection.Sideboard).count(kaheera) == 1);
        check("Companero: una carta sin la palabra clave no",
                vintage.setCompanion(lions) != null && vintage.companion() == kaheera);
        vintage.removeCompanion();
        check("Companero: y se quita", vintage.companion() == null);

        // 2. Importando: Moxfield lo deja solo en el banquillo -> el
        // importador lo toma por comandante; sin zona de mando es companero.
        final String moxfield = String.join(System.lineSeparator(),
                "4 Savannah Lions", "", "SIDEBOARD:", "1 Kaheera, the Orphanguard");
        final DeckImporter.Result mox = DeckImporter.importCommander(moxfield, "prueba");
        check("Companero: importado sin zona de mando, sale como companero",
                DeckImporter.companionsOf(mox.deck, false).contains(kaheera));
        check("Companero: y con zona de mando, un Lurrus solo sigue siendo comandante",
                DeckImporter.companionsOf(mox.deck, true).isEmpty());

        // 3. Arena: encabezado "Companion", que Forge no conoce.
        final String arena = String.join(System.lineSeparator(),
                "Companion", "1 Kaheera, the Orphanguard (IKO) 16", "",
                "Deck", "4 Savannah Lions");
        final DeckImporter.Result ar = DeckImporter.importCommander(arena, "prueba");
        System.out.printf(java.util.Locale.ROOT,
                "        (Arena: comandantes=%s principal=%d banquillo=%s desconocidas=%s)%n",
                ar.deck == null ? "-" : ar.deck.getCommanders(),
                ar.deck == null ? -1 : DeckImporter.sectionSize(ar.deck, forge.deck.DeckSection.Main),
                ar.deck == null || !ar.deck.has(forge.deck.DeckSection.Sideboard) ? "-"
                        : ar.deck.get(forge.deck.DeckSection.Sideboard).toFlatList(),
                ar.problems);
        check("Companero: el encabezado 'Companion' de Arena no es una carta desconocida",
                ar.unknown == 0);
        check("Companero: y lo deja en el banquillo, no de comandante",
                ar.deck != null && ar.deck.getCommanders().isEmpty()
                        && DeckImporter.companionsOf(ar.deck, true).contains(
                                ar.deck.get(forge.deck.DeckSection.Sideboard).toFlatList().get(0)));

        // 4. Moxfield con comandante Y companero en el banquillo.
        final String both = String.join(System.lineSeparator(),
                "1 Sol Ring", "", "SIDEBOARD:",
                "1 Kaheera, the Orphanguard", "1 Yarok, the Desecrated");
        final DeckImporter.Result mixed = DeckImporter.importCommander(both, "prueba");
        check("Companero: comandante y companero juntos se separan",
                mixed.deck != null && mixed.deck.getCommanders().size() == 1
                        && mixed.deck.getCommanders().get(0).getName().equals("Yarok, the Desecrated")
                        && DeckImporter.companionsOf(mixed.deck, true).size() == 1);

        // 5. En Commander, la identidad cuenta tambien para el companero (el
        // motor juzga el banquillo con ella).
        final DeckEditor cmd = DeckEditor.createNew(NeoFormat.COMMANDER, "companero");
        cmd.setCommander(card("Krenko, Mob Boss"));
        check("Companero: en Commander, uno fuera de la identidad no entra",
                cmd.setCompanion(kaheera) != null && cmd.companion() == null);
        check("Companero: en limitado no hay hueco (el banquillo es el pool)",
                !DeckEditor.createNew(NeoFormat.DRAFT, "companero").usesCompanion());
        // 6. Companero puesto antes que el comandante, y luego un comandante de
        //    otro color: se marca y "quitar lo que no cabe" lo quita.
        final DeckEditor late = DeckEditor.createNew(NeoFormat.COMMANDER, "companero");
        check("Companero: sin comandante todavia, se pone", late.setCompanion(kaheera) == null);
        late.setCommander(card("Krenko, Mob Boss"));
        check("Companero: con un comandante de otro color sale como lo que no cabe",
                late.illegalCards().contains(kaheera));
        late.removeIllegal();
        check("Companero: y se quita con lo que no cabe", late.companion() == null);

        // 7. En un banquillo de verdad, cambiar de companero no borra el otro.
        final DeckEditor real = DeckEditor.createNew(NeoFormat.VINTAGE, "companero");
        real.getDeck().getOrCreate(forge.deck.DeckSection.Sideboard).add(card("Yorion, Sky Nomad"), 1);
        real.getDeck().getOrCreate(forge.deck.DeckSection.Sideboard).add(card("Swords to Plowshares"), 1);
        check("Companero: en un banquillo de verdad se pone el nuevo",
                real.setCompanion(kaheera) == null && real.companion() == kaheera);
        check("Companero: y el Yorion del jugador sigue ahi",
                real.getDeck().get(forge.deck.DeckSection.Sideboard).countByName("Yorion, Sky Nomad") == 1);
    }

    /**
     * Un contexto como el de la Aventura: coleccion cerrada, reglas de
     * Commander y <b>sin</b> pozo de cartas del formato.
     *
     * <p>Copia de lo que contesta {@code AdventureDeckContext} en las tres
     * preguntas que importan aqui. No se usa el de verdad porque cuelga de un
     * {@code AdventurePlayer} y del hilo de libGDX, que sin ventana no existen.
     */
    private static final class AdventureLike implements DeckContext {

        private final List<PaperCard> pool;
        private final java.util.Map<String, Long> acquired;
        /** Cuantas tienes de cada una; la que no esta, sin techo. */
        private final java.util.Map<String, Integer> ownedBy;

        AdventureLike(final List<PaperCard> pool) {
            this(pool, java.util.Map.of());
        }

        AdventureLike(final List<PaperCard> pool, final java.util.Map<String, Long> acquired) {
            this(pool, acquired, java.util.Map.of());
        }

        AdventureLike(final List<PaperCard> pool, final java.util.Map<String, Long> acquired,
                      final java.util.Map<String, Integer> ownedBy) {
            this.pool = pool;
            this.acquired = acquired;
            this.ownedBy = ownedBy;
        }

        @Override
        public boolean tracksAcquisition() {
            return true;
        }

        @Override
        public long acquiredAt(final PaperCard card) {
            return acquired.getOrDefault(card.getName(), 0L);
        }

        @Override
        public String getLabel() {
            return "Adventure";
        }

        @Override
        public forge.deck.DeckFormat deckFormat() {
            return forge.game.GameType.Commander.getDeckFormat();
        }

        @Override
        public forge.util.storage.IStorage<Deck> storage() {
            return new forge.util.storage.StorageBase<>("adv", "adv", new java.util.HashMap<>());
        }

        @Override
        public List<PaperCard> pool() {
            return pool;
        }

        @Override
        public int owned(final PaperCard card) {
            return ownedBy.getOrDefault(card.getName(), Integer.MAX_VALUE);
        }

        @Override
        public boolean enforcesCardPool() {
            return false;
        }

        /** Las ediciones de los Landscape Sketchbook; null = sin basicas ofrecidas. */
        private List<forge.card.CardEdition> landSets;

        @Override
        public List<forge.card.CardEdition> basicLandEditions() {
            return landSets;
        }
    }

    /**
     * <b>Las basicas de la Aventura y sus Landscape Sketchbook</b> (Discord,
     * 08-10-2026). Salen las cinco aunque no las tengas, de la edicion elegida
     * — la primera de entrada — y la que tienes de otra edicion no sale
     * repetida. Cambiar de edicion las cambia todas. Y fuera de la Aventura no
     * cambia nada.
     */
    private static void adventureOffersTheFiveBasics() {
        final forge.card.CardEdition dom = FModel.getMagicDb().getEditions().get("DOM");
        final forge.card.CardEdition jmp = FModel.getMagicDb().getEditions().get("JMP");
        final PaperCard myIsland = FModel.getMagicDb().getCommonCards().getCard("Island", "M21");
        final PaperCard elves = card("Llanowar Elves");
        final AdventureLike ctx = new AdventureLike(List.of(myIsland, elves));
        ctx.landSets = List.of(dom, jmp);
        final DeckEditor adv = new DeckEditor(ctx, new Deck("__neocheck-basics__"));

        List<PaperCard> hits = adv.find("", false, null, 100).cards;
        final java.util.Set<String> names = new java.util.TreeSet<>();
        int islands = 0;
        boolean allDom = true;
        for (final PaperCard c : hits) {
            if (c.isVeryBasicLand()) {
                names.add(c.getName());
                allDom &= "DOM".equals(c.getEdition());
                islands += "Island".equals(c.getName()) ? 1 : 0;
            }
        }
        check("Aventura: salen las cinco basicas aunque no las tengas (" + names + ")", names.size() == 5);
        check("Aventura: de la edicion del primer cuaderno (DOM)", allDom);
        check("Aventura: la Island de la coleccion no sale repetida", islands == 1);
        check("Aventura: lo demas de la coleccion sigue en el catalogo", hits.contains(elves));

        adv.setBasicLandSet(jmp);
        hits = adv.find("island", false, null, 100).cards;
        check("Aventura: cambiar de edicion las cambia (Island de JMP)",
                hits.size() == 1 && "JMP".equals(hits.get(0).getEdition()));
        check("Aventura: y entran las que quieras",
                adv.add(FModel.getMagicDb().getCommonCards().getCard("Swamp", "JMP"), 30) == 30);

        check("Fuera de la Aventura no se ofrece ninguna edicion",
                DeckEditor.createNew(NeoFormat.COMMANDER, "x").basicLandEditions().isEmpty());
    }

    /**
     * <b>Dos artes de la misma carta en un sellado no se multiplican</b>
     * (itch.io, 27-10-2026). Con una Elenda de cada arte, el techo por nombre
     * deja meter dos de la misma impresion; la segunda no salia de la banda y
     * al quitarla volvia como carta nueva: 3/2, 4/2... y el .dck guardado con
     * cartas gratis. Ahora la segunda sale de la otra impresion.
     */
    private static void limitedArtsDoNotMultiply() {
        final List<PaperCard> arts = new ArrayList<>();
        for (final PaperCard p : FModel.getMagicDb().getCommonCards().getAllCards("Elenda, Saint of Dusk")) {
            if (arts.stream().noneMatch(a -> a.getEdition().equals(p.getEdition())
                    && a.getCollectorNumber().equals(p.getCollectorNumber()))) {
                arts.add(p);
            }
        }
        if (arts.size() < 2) {
            check("Limitado: hay dos artes de Elenda para probar", false);
            return;
        }
        final PaperCard a = arts.get(0);
        final PaperCard b = arts.get(1);
        final Deck deck = new Deck("__neocheck-limited-arts__");
        deck.getOrCreate(DeckSection.Sideboard).add(a, 1);
        deck.getOrCreate(DeckSection.Sideboard).add(b, 1);
        final DeckEditor ed = new DeckEditor(new LimitedLike(), deck);
        for (int round = 0; round < 3; round++) {
            ed.add(a, 2);
            ed.remove(a, 2);
            ed.add(b, 2);
            ed.remove(b, 2);
        }
        int total = 0;
        for (final DeckSection s : new DeckSection[] {DeckSection.Main, DeckSection.Sideboard}) {
            for (final java.util.Map.Entry<PaperCard, Integer> e : ed.getDeck().getOrCreate(s)) {
                total += e.getKey().getName().equals(a.getName()) ? e.getValue() : 0;
            }
        }
        check("Limitado: meter y quitar dos de un arte no crea cartas (quedan " + total + " de 2)",
                total == 2);
        // Por impresion (itch.io, 27-10-2026): cada arte cuenta lo suyo.
        check("Limitado: cada arte dice 0/1 (" + ed.catalogueHave(a) + "/" + ed.catalogueOf(a) + ")",
                ed.catalogueHave(a) == 0 && ed.catalogueOf(a) == 1);
        check("Limitado: de un arte con una copia entra una", ed.add(a, 2) == 1);
        check("Limitado: y el numero sube: 1/1", ed.catalogueHave(a) == 1 && ed.catalogueOf(a) == 1);
        check("Limitado: la segunda de ese arte se rechaza", ed.rejectionReason(a) != null);
        check("Limitado: el otro arte sigue entrando", ed.rejectionReason(b) == null && ed.add(b, 1) == 1);
        check("Limitado: el arte puesto no se cambia por otro",
                ed.getDeck().getMain().count(a) == 1 && ed.getDeck().getMain().count(b) == 1);
    }

    /** Un sellado de mentira: dos Elendas en la banda, que es el pool. */
    private static final class LimitedLike implements DeckContext {
        @Override
        public String getLabel() {
            return "Sealed";
        }

        @Override
        public forge.deck.DeckFormat deckFormat() {
            return forge.game.GameType.Sealed.getDeckFormat();
        }

        @Override
        public forge.util.storage.IStorage<Deck> storage() {
            return new forge.util.storage.StorageBase<>("lim", "lim", new java.util.HashMap<>());
        }

        @Override
        public List<PaperCard> pool() {
            return List.of();
        }

        @Override
        public int owned(final PaperCard card) {
            return card.getName().startsWith("Elenda") ? 2 : 0;
        }

        @Override
        public boolean poolInSideboard() {
            return true;
        }
    }

    private static PaperCard card(final String name) {
        PaperCard c = FModel.getMagicDb().getCommonCards().getCard(name);
        if (c == null) {
            // Las Atracciones viven con las cartas variantes.
            c = FModel.getMagicDb().getVariantCards().getCard(name);
        }
        if (c == null) {
            throw new IllegalStateException("No existe la carta de prueba: " + name);
        }
        return c;
    }

    /**
     * La portada de un mazo sin comandante (Discord, 23-10-2026): sin elegir es
     * la carta de mayor coste sin contar tierras (Discord, 01-11-2026: antes la
     * primera, muchas veces una basica); elegida, sale ella aunque cueste menos,
     * sobrevive a guardar y leer el .dck (va en las cartas clave de Forge) y
     * quitarla devuelve a la de mayor coste. Con comandante, siempre el
     * comandante, haya o no carta elegida.
     */
    private static void deckCoverIsChosenAndSaved() {
        final forge.card.CardDb db = FModel.getMagicDb().getCommonCards();
        final PaperCard land = db.getCard("Forest");
        final PaperCard biggest = db.getCard("Serra Angel");
        final PaperCard chosen = db.getCard("Grizzly Bears");
        final forge.deck.Deck deck = new forge.deck.Deck("Portada");
        deck.getMain().add(land, 10);
        deck.getMain().add(chosen, 4);
        deck.getMain().add(biggest, 2);
        deck.addKeyCard("Llanowar Elves");
        check("Portada: sin elegir es la de mayor coste, no una tierra (una clave que no esta en el mazo no cuenta)",
                DeckCover.of(deck) == biggest);
        DeckCover.set(deck, chosen);
        boolean saved = false;
        try {
            final java.io.File f = java.io.File.createTempFile("neo-portada", ".dck");
            forge.deck.io.DeckSerializer.writeDeck(deck, f);
            final forge.deck.Deck back = forge.deck.io.DeckSerializer.fromFile(f);
            saved = back != null && DeckCover.of(back) != null
                    && "Grizzly Bears".equals(DeckCover.of(back).getName())
                    && back.getKeyCards().contains("Llanowar Elves");
            f.delete();
        } catch (final java.io.IOException e) {
            System.out.println("    " + e);
        }
        check("Portada: elegida, sale ella aunque cueste menos y sigue tras guardar y leer el .dck (sin perder las otras claves)",
                DeckCover.of(deck) == chosen && saved);
        DeckCover.clear(deck, chosen);
        check("Portada: al quitarla vuelve a la de mayor coste", DeckCover.of(deck) == biggest);

        final PaperCard cmd = db.getCard("Krenko, Mob Boss");
        final forge.deck.Deck withCommander = new forge.deck.Deck("Portada con comandante");
        withCommander.getOrCreate(forge.deck.DeckSection.Commander).add(cmd, 1);
        withCommander.getMain().add(db.getCard("Shivan Dragon"), 1);
        DeckCover.set(withCommander, db.getCard("Shivan Dragon"));
        check("Portada: con comandante es siempre el comandante, aunque haya otra elegida",
                DeckCover.of(withCommander) == cmd);
    }

    /**
     * Reglas de la casa (Discord, 23-10-2026, el reto "todos tienen Partner"):
     * se importa tal cual con dos comandantes que no son companeros, el mazo es
     * ilegal y no se juega SIN la marca; con ella si, la marca sobrevive al
     * .dck, y solo la ofrecen las partidas libres.
     */
    private static void houseRulesArePerDeck() {
        final String list = String.join(System.lineSeparator(),
                "Commander", "1 Krenko, Mob Boss", "1 Teysa Karlov", "Deck", "98 Plains");
        final DeckImporter.Result r = DeckImporter.importCommander(list, "reto partner");
        final forge.deck.Deck deck = r.deck;
        check("Reglas de la casa: importar dos comandantes que no son companeros los deja a los dos",
                deck != null && deck.getCommanders().size() == 2);
        if (deck == null) {
            return;
        }
        final String problem = forge.game.GameType.Commander.getDeckFormat().getDeckConformanceProblem(deck);
        check("Reglas de la casa: sin la marca, el mazo es ilegal y no se juega (" + problem + ")",
                problem != null && !HouseRules.letsPlay(deck, problem));
        HouseRules.set(deck, true);
        boolean kept = false;
        try {
            final java.io.File f = java.io.File.createTempFile("neo-casa", ".dck");
            forge.deck.io.DeckSerializer.writeDeck(deck, f);
            final forge.deck.Deck back = forge.deck.io.DeckSerializer.fromFile(f);
            kept = back != null && HouseRules.isOn(back) && back.getCommanders().size() == 2;
            f.delete();
        } catch (final java.io.IOException e) {
            System.out.println("    " + e);
        }
        check("Reglas de la casa: con la marca se juega, y la marca sigue tras guardar el .dck",
                HouseRules.letsPlay(deck, problem) && kept);
        final DeckEditor ed = DeckEditor.createNew(NeoFormat.COMMANDER, "casa");
        final PaperCard krenko = FModel.getMagicDb().getCommonCards().getCard("Krenko, Mob Boss");
        final PaperCard teysa = FModel.getMagicDb().getCommonCards().getCard("Teysa Karlov");
        ed.setCommander(krenko);
        final boolean before = ed.canAddSecondCommander(teysa);
        ed.setHouseRules(true);
        final boolean added = ed.canAddSecondCommander(teysa) && ed.addSecondCommander(teysa);
        check("Reglas de la casa: el segundo comandante solo se ofrece con la marca, y entra",
                !before && added && ed.commanders().size() == 2);
        // Discord, 04-11-2026: un mazo de Brawl de los de antes (Forge #12523 lo
        // paso a 100 cartas y le puso lista de prohibidas) no dejaba guardar la
        // marca: Guardar se apagaba por la carta prohibida.
        final DeckEditor brawl = DeckEditor.createNew(NeoFormat.BRAWL, "casa brawl");
        brawl.setCommander(FModel.getMagicDb().getCommonCards().getCard("Kenrith, the Returned King"));
        brawl.addAnyway(FModel.getMagicDb().getCommonCards().getCard("Oko, Thief of Crowns"), 1);
        final boolean blockedBefore = brawl.blockingProblem() != null;
        brawl.setHouseRules(true);
        check("Reglas de la casa: un Brawl con una prohibida no se guarda sin la marca y con ella si",
                blockedBefore && brawl.blockingProblem() == null);
        check("Reglas de la casa: Brawl es de 100 cartas (Forge #12523) y admite la marca",
                forge.game.GameType.Brawl.getDeckFormat().getMainRange().getMinimum() == 99
                        && NeoFormat.BRAWL.allowsHouseRules());
        check("Reglas de la casa: solo en las partidas libres (Commander y Estandar si; draft no)",
                NeoFormat.COMMANDER.allowsHouseRules() && NeoFormat.ESTANDAR.allowsHouseRules()
                        && !NeoFormat.DRAFT.allowsHouseRules());
    }

    /** Un mazo de Krenko con esas cartas y montanyas, y su bracket calculado. */
    private static int bracketWith(final String... cards) {
        final Deck d = new Deck("neo-bracketcheck");
        d.getOrCreate(forge.deck.DeckSection.Commander)
                .add(forge.model.FModel.getMagicDb().getCommonCards().getCard("Krenko, Mob Boss"));
        for (final String c : cards) {
            d.getMain().add(forge.model.FModel.getMagicDb().getCommonCards().getCard(c));
        }
        d.getMain().add(forge.model.FModel.getMagicDb().getCommonCards().getCard("Mountain"), 99 - cards.length);
        return DeckBracket.minimum(d);
    }

    /** Las reglas de brackets de Wizards del 14-12-2026, que Forge aun no tiene (DeckBracket). */
    private static void bracketRulesOfDecember2026() {
        check("brackets 2026: son 59 Game Changers (12 de mana rapido) y todos son cartas de Forge",
                DeckBracket.GAME_CHANGERS.size() == 59 && DeckBracket.FAST_MANA.size() == 12
                        && DeckBracket.GAME_CHANGERS.stream().allMatch(
                                n -> forge.model.FModel.getMagicDb().getCommonCards().getCard(n) != null));
        // El dia que esto se ponga en rojo, Forge ya ha cambiado su lista: se
        // compara con la nuestra y se mira si DeckBracket sobra.
        final java.util.Set<String> theirs = DeckBracket.read(
                forge.localinstance.properties.ForgeConstants.COMMANDER_BRACKET_GAMECHANGERS_FILE);
        check("brackets 2026: la lista de Forge sigue siendo la de antes (" + theirs.size()
                        + ", con Biorhythm y sin Griselbrand); si no, comparar con DeckBracket",
                theirs.size() == 53 && theirs.contains("Biorhythm") && !theirs.contains("Griselbrand"));
        check("brackets 2026: 1 y 3 Game Changers, un 3", bracketWith("Rhystic Study") == 3
                && bracketWith("Rhystic Study", "Cyclonic Rift", "Griselbrand") == 3);
        check("brackets 2026: los que salieron de la lista ya no suben (Biorhythm, Consecrated Sphinx)",
                bracketWith("Biorhythm", "Consecrated Sphinx") == 2);
        check("brackets 2026: 4 y 6 Game Changers, un 4; 7, un 5",
                bracketWith("Rhystic Study", "Cyclonic Rift", "Griselbrand", "Entomb") == 4
                        && bracketWith("Rhystic Study", "Cyclonic Rift", "Griselbrand", "Entomb", "Farewell",
                                "Gamble") == 4
                        && bracketWith("Rhystic Study", "Cyclonic Rift", "Griselbrand", "Entomb", "Farewell",
                                "Gamble", "Intuition") == 5);
        check("brackets 2026: un solo Game Changer de mana rapido ya es un 4, y cuatro, un 5 (Sol Ring no cuenta)",
                bracketWith("Mox Opal") == 4 && bracketWith("Mox Opal", "Mox Amber", "Mana Vault") == 4
                        && bracketWith("Mox Opal", "Mox Amber", "Mana Vault", "Ancient Tomb") == 5
                        && bracketWith("Sol Ring") == 2);
        check("brackets 2026: destruir tierras en masa es un 5", bracketWith("Armageddon") == 5);
        check("brackets 2026: un turno extra suelto no sube; dos cartas, o una que encadena, un 4",
                bracketWith("Time Warp") == 2 && bracketWith("Time Warp", "Temporal Manipulation") == 4
                        && bracketWith("Time Stretch") == 4);
        check("brackets 2026: un combo de dos cartas es un 4",
                bracketWith("Sheoldred, the Apocalypse", "Peer into the Abyss") == 4);
        check("brackets 2026: una carta de dos caras se reconoce (Tergrid)", bracketWith("Tergrid, God of Fright") == 3);
        // Para mirarlo, no se comprueba: que sale en los preconstruidos (deberian rondar el 2 y el 3).
        final java.util.Map<Integer, java.util.List<String>> precons = new java.util.TreeMap<>();
        for (final Deck d : forge.model.FModel.getDecks().getCommanderPrecons()) {
            precons.computeIfAbsent(DeckBracket.minimum(d), k -> new java.util.ArrayList<>()).add(d.getName());
        }
        precons.forEach((b, names) -> System.out.println("  preconstruidos de bracket " + b + ": " + names.size()
                + (b > 3 ? " " + names : "")));
    }

    /**
     * EL BRACKET DE COMMANDER (DeckBracket; Discord, 19-11-2026): el calculado
     * por Forge, la marca a mano, el filtro y el orden de los rivales al azar.
     * Deja neo.properties como estaba (marca y limite, quitados al final).
     */
    private static void bracketsMarkFilterAndRivals() {
        final forge.neo.match.NeoFormat cmd = forge.neo.match.NeoFormat.COMMANDER;
        final forge.card.CardDb db = forge.model.FModel.getMagicDb().getCommonCards();
        final Deck plain = new Deck("neo-bracketcheck-plain");
        plain.getOrCreate(forge.deck.DeckSection.Commander).add(db.getCard("Krenko, Mob Boss"));
        plain.getMain().add(db.getCard("Mountain"), 99);
        final Deck strong = new Deck("neo-bracketcheck-strong");
        strong.getOrCreate(forge.deck.DeckSection.Commander).add(db.getCard("Krenko, Mob Boss"));
        strong.getMain().add(db.getCard("Ancient Tomb"));
        strong.getMain().add(db.getCard("Chrome Mox"));
        strong.getMain().add(db.getCard("Bolas's Citadel"));
        strong.getMain().add(db.getCard("Ad Nauseam"));
        strong.getMain().add(db.getCard("Mountain"), 95);
        final DeckBracket.Limit before = DeckBracket.limit(cmd);
        try {
            check("bracket: un mazo sin nada sale 2 calculado, como los preconstruidos (no 1)", DeckBracket.calculated(plain) == 2);
            check("bracket: y el porque dice por que es 2", DeckBracket.explanation(plain).startsWith(forge.neo.NeoText.get("bracket.floor")));
            check("bracket: con 4 Game Changers, el 4 calculado (" + DeckBracket.calculated(strong) + ")",
                    DeckBracket.calculated(strong) == 4);
            check("bracket: sin marca, vale el calculado y no esta marcado",
                    DeckBracket.of(cmd, plain) == 2 && DeckBracket.marked(cmd, plain) == null);
            DeckBracket.mark(cmd, plain, 5);
            check("bracket: marcado a mano manda (5) y el filtro lo encuentra",
                    DeckBracket.of(cmd, plain) == 5 && DeckBracket.matches(cmd, plain, 5)
                            && !DeckBracket.matches(cmd, plain, 2)
                            && !DeckBracket.matches(cmd, plain, DeckBracket.FILTER_UNMARKED));
            check("bracket: \"sin poner\" encuentra el no marcado",
                    DeckBracket.matches(cmd, strong, DeckBracket.FILTER_UNMARKED));
            DeckBracket.mark(cmd, plain, null);
            check("bracket: quitar la marca vuelve al calculado", DeckBracket.of(cmd, plain) == 2);
            DeckBracket.mark(cmd, plain, 1);
            check("bracket: el 1 se puede poner a mano", DeckBracket.of(cmd, plain) == 1);
            DeckBracket.mark(cmd, plain, null);

            final java.util.List<Deck> pool = java.util.List.of(strong, plain);
            DeckBracket.setLimit(cmd, DeckBracket.Limit.AT_MOST);
            check("bracket: rivales como mucho el tuyo (2): el de bracket 2 primero",
                    DeckBracket.rivalsFirst(cmd, pool, plain).get(0) == plain);
            DeckBracket.setLimit(cmd, DeckBracket.Limit.AT_LEAST);
            check("bracket: rivales como poco el tuyo (4): el de bracket 4 primero",
                    DeckBracket.rivalsFirst(cmd, java.util.List.of(plain, strong), strong).get(0) == strong);
            check("bracket: nadie se queda sin mazo (los que no encajan, detras)",
                    DeckBracket.rivalsFirst(cmd, pool, strong).size() == 2);
            DeckBracket.setLimit(cmd, DeckBracket.Limit.ANY);
            check("bracket: con \"cualquiera\" la bolsa no cambia",
                    DeckBracket.rivalsFirst(cmd, pool, plain) == pool);
            check("bracket: fuera de Commander no aplica",
                    !DeckBracket.appliesTo(forge.neo.match.NeoFormat.STANDARD)
                            && DeckBracket.rivalsFirst(forge.neo.match.NeoFormat.STANDARD, pool, plain) == pool);
            check("bracket: los textos estan (filtro corto y nombres)",
                    !DeckBracket.shortFilterLabel(DeckBracket.FILTER_UNMARKED).startsWith("bracket.")
                            && !DeckBracket.name(5).startsWith("bracket."));
        } finally {
            DeckBracket.mark(cmd, plain, null);
            DeckBracket.setLimit(cmd, before);
        }
    }

    /**
     * COMPARAR DOS MAZOS (DeckDiff, Discord 18-12-2026): por nombre y no por
     * impresion, cada seccion por su lado, el comandante el primero.
     */
    private static void comparingTwoDecks() {
        final var db = FModel.getMagicDb().getCommonCards();
        final PaperCard bolt = db.getCard("Lightning Bolt");
        final PaperCard otherBolt = db.getAllCards("Lightning Bolt").stream()
                .filter(p -> !p.getEdition().equals(bolt.getEdition())).findFirst().orElse(bolt);
        final PaperCard mountain = db.getCard("Mountain");
        final PaperCard shock = db.getCard("Shock");
        final PaperCard krenko = db.getCard("Krenko, Mob Boss");
        final PaperCard purphoros = db.getCard("Purphoros, God of the Forge");

        final Deck a = new Deck("A");
        a.getOrCreate(DeckSection.Commander).add(krenko, 1);
        a.getMain().add(bolt, 1);
        a.getMain().add(mountain, 5);
        a.getMain().add(shock, 2);
        final Deck b = new Deck("B");
        b.getOrCreate(DeckSection.Commander).add(purphoros, 1);
        b.getMain().add(otherBolt, 1);
        b.getMain().add(mountain, 3);
        b.getOrCreate(DeckSection.Sideboard).add(shock, 2);

        final DeckDiff d = DeckDiff.of(a, b);
        check("comparar: otra impresion de Lightning Bolt NO es un cambio ("
                + bolt.getEdition() + " / " + otherBolt.getEdition() + ")",
                d.sections().stream().flatMap(x -> java.util.stream.Stream.concat(x.removed().stream(), x.added().stream()))
                        .noneMatch(c -> c.name().equals("Lightning Bolt")));
        check("comparar: el comandante va primero y cambia Krenko por Purphoros",
                !d.sections().isEmpty() && d.sections().get(0).section() == DeckSection.Commander
                        && d.sections().get(0).removed().equals(List.of(new DeckDiff.Change("Krenko, Mob Boss", 1)))
                        && d.sections().get(0).added().equals(List.of(new DeckDiff.Change("Purphoros, God of the Forge", 1))));
        check("comparar: en el mazo salen 2 Mountain y 2 Shock, y no entra nada",
                d.sections().stream().filter(x -> x.section() == DeckSection.Main).findFirst()
                        .map(x -> x.removed().equals(List.of(new DeckDiff.Change("Mountain", 2),
                                new DeckDiff.Change("Shock", 2))) && x.added().isEmpty()).orElse(false));
        check("comparar: los 2 Shock entran en el banquillo",
                d.sections().stream().filter(x -> x.section() == DeckSection.Sideboard).findFirst()
                        .map(x -> x.added().equals(List.of(new DeckDiff.Change("Shock", 2)))).orElse(false));
        check("comparar: 4 copias en comun (Bolt y 3 Mountain), 5 fuera y 3 dentro (comunes="
                + d.common() + " fuera=" + d.removedCopies() + " dentro=" + d.addedCopies() + ")",
                d.common() == 4 && d.removedCopies() == 5 && d.addedCopies() == 3);
        check("comparar: un mazo consigo mismo no tiene cambios", DeckDiff.of(a, a).isSame());
    }

    private static void check(final String what, final boolean ok) {
        System.out.printf("  [%s] %s%n", ok ? "OK " : "MAL", what);
        if (ok) {
            passed++;
        } else {
            failed++;
        }
    }
}
