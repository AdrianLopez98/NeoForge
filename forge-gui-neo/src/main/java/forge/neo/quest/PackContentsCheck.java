package forge.neo.quest;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import forge.card.CardEdition;
import forge.item.BoosterPack;
import forge.item.PaperCard;

/**
 * <b>Lo que dice "Qué puede salir" es lo que sale</b> ({@code run.cmd packcheck}).
 *
 * <p>{@link PackContents} recorre las plantillas de los sobres en vez de
 * abrirlos, asi que aqui se abren de verdad, con el generador de Forge, y
 * <b>cada carta que sale tiene que estar en la lista</b>. Es la promesa que
 * importa: "esta carta no sale en este sobre" no puede ser mentira, porque
 * entonces alguien se pasa la Quest comprando el sobre equivocado.
 *
 * <ol>
 *   <li>Todas las expansiones de la tienda: unos sobres de cada una, y ni una
 *       carta fuera de la lista. Y el sobre de colector de NeoForge, igual.</li>
 *   <li>La probabilidad, contra lo que sale: en Bloomburrow, las miticas por
 *       sobre que dice la lista contra las que salen en mil sobres.</li>
 *   <li>El buscador: una carta de Bloomburrow sale en el sobre de Bloomburrow.</li>
 *   <li>Que no tarde: montar todas las listas cabe en unos segundos.</li>
 * </ol>
 */
public final class PackContentsCheck {

    private PackContentsCheck() {
    }

    /** Sobres de cada expansion: 12 en la bateria; -Dneo.packcheck.packs=200 para una pasada a fondo. */
    private static final int PACKS = Integer.getInteger("neo.packcheck.packs", 12);

    private static int passed;
    private static int failed;

    public static void run() {
        passed = 0;
        failed = 0;
        // Las alternativas se anyaden de fondo al arrancar (AltArtsInPacks);
        // aqui se espera a que esten, antes del primer sobre.
        forge.neo.card.AltArtsInPacks.install();
        final List<CardEdition> editions = NeoQuestShop.editions();
        final List<CardEdition> collector = NeoQuestShop.collectorEditions();

        // 4 primero: el tiempo de montar todas las listas, en frio.
        final long t0 = System.nanoTime();
        final List<String> names = PackContents.namesIn(editions, collector);
        final double secs = (System.nanoTime() - t0) / 1e9;
        check(secs < 60 && !names.isEmpty(), String.format(Locale.ROOT,
                "las listas de los %d sobres de la tienda (y %d de colector) se montan en %.1f s: %d cartas distintas",
                editions.size(), collector.size(), secs, names.size()),
                String.format(Locale.ROOT, "montar las listas tarda %.1f s (%d cartas)", secs, names.size()));

        // 1. Sobres de verdad: ni una carta fuera de la lista.
        int packs = 0;
        int cards = 0;
        final List<String> misses = new ArrayList<>();
        final List<String> empty = new ArrayList<>();
        for (final CardEdition e : editions) {
            final Set<PaperCard> listed = new HashSet<>();
            for (final PackContents.Pull p : PackContents.of(e)) {
                listed.add(p.getCard());
            }
            if (listed.isEmpty()) {
                empty.add(e.getCode());
                continue;
            }
            for (int i = 0; i < PACKS; i++) {
                // El de la TIENDA: tambien los sobres propios de los sets de Commander.
                final BoosterPack pack = NeoQuestShop.boosterOf(e);
                if (pack == null) {
                    continue;
                }
                packs++;
                for (final PaperCard c : pack.getCards()) {
                    cards++;
                    final PaperCard plain = c.isFoil() ? c.getUnFoiled() : c;
                    if (!listed.contains(plain) && misses.size() < 30) {
                        misses.add(e.getCode() + ": " + plain.getName() + " [" + plain.getEdition() + "]");
                    }
                }
            }
        }
        check(misses.isEmpty() && empty.isEmpty(), String.format(Locale.ROOT,
                "%d sobres de %d expansiones abiertos de verdad: las %d cartas que salen estan todas en su lista",
                packs, editions.size(), cards),
                "cartas que salen y la lista no dice: " + misses + (empty.isEmpty() ? "" : "; sin lista: " + empty));

        // 1b. El de colector de NeoForge.
        final List<String> collectorMisses = new ArrayList<>();
        int collectorPacks = 0;
        for (final CardEdition e : collector) {
            final Set<PaperCard> listed = new HashSet<>();
            for (final PackContents.Pull p : PackContents.ofCollector(e)) {
                listed.add(p.getCard());
            }
            for (int i = 0; i < 4; i++) {
                final BoosterPack pack = NeoQuestShop.collectorBooster(e);
                if (pack == null) {
                    continue;
                }
                collectorPacks++;
                for (final PaperCard c : pack.getCards()) {
                    final PaperCard plain = c.isFoil() ? c.getUnFoiled() : c;
                    if (!listed.contains(plain) && collectorMisses.size() < 20) {
                        collectorMisses.add(e.getCode() + ": " + plain.getName() + " [" + plain.getEdition() + "]");
                    }
                }
            }
        }
        check(collectorMisses.isEmpty(), collectorPacks + " sobres de colector abiertos: todo en su lista",
                "cartas de colector fuera de la lista: " + collectorMisses);

        // 1b1. Y por RAREZA dentro de cada hoja de arte (Discord, 27-10-2026: el
        // poster mitico de Sauron salia 1 de cada 75, mas facil que el normal).
        final CardEdition ltr = forge.model.FModel.getMagicDb().getEditions().get("LTR");
        double poster = 0;
        double plainSauron = 0;
        double borderlessCommon = 0;
        if (ltr != null) {
            for (final PackContents.Pull p : PackContents.ofCollector(ltr)) {
                final PaperCard c = p.getCard();
                if ("Sauron, the Dark Lord".equals(c.getName()) && "744".equals(c.getCollectorNumber())) {
                    poster = p.getPerPack();
                }
                if ("Sauron, the Dark Lord".equals(c.getName()) && "224".equals(c.getCollectorNumber())) {
                    plainSauron = p.getPerPack();
                }
                if (c.getRarity() == forge.card.CardRarity.Common
                        && forge.model.FModel.getMagicDb().getPrintSheets().get("LTR borderless") != null
                        && forge.model.FModel.getMagicDb().getPrintSheets().get("LTR borderless").contains(c)) {
                    borderlessCommon = Math.max(borderlessCommon, p.getPerPack());
                }
            }
        }
        if (ltr != null) {
            // Como queda la hoja con peso: cuantas cartas y que parte se lleva cada rareza.
            final forge.card.PrintSheet base = forge.model.FModel.getMagicDb().getPrintSheets().get("LTR borderless");
            final forge.card.PrintSheet w = forge.model.FModel.getMagicDb().getPrintSheets()
                    .get(NeoQuestShop.weightedSheet(ltr, "borderless"));
            final java.util.Map<forge.card.CardRarity, Integer> by = new java.util.TreeMap<>();
            for (final PaperCard c : w.toFlatList()) {
                by.merge(c.getRarity(), 1, Integer::sum);
            }
            System.out.println("  [i  ] LTR borderless: " + base.toFlatList().size() + " entradas, con peso "
                    + w.toFlatList().size() + " " + by);
        }
        check(ltr != null && poster > 0 && poster < plainSauron
                        && (borderlessCommon == 0 || poster < borderlessCommon),
                String.format(java.util.Locale.ROOT,
                        "colector de LTR por rareza: el poster de Sauron 1 de cada %d (una comun borderless 1 de cada %d; el normal 1 de cada %d)",
                        Math.round(1 / Math.max(poster, 1e-9)),
                        borderlessCommon == 0 ? 0 : Math.round(1 / borderlessCommon),
                        Math.round(1 / Math.max(plainSauron, 1e-9))),
                "colector de LTR: el poster mitico no es el mas raro (" + poster + " / normal " + plainSauron + " / comun " + borderlessCommon + ")");

        // 1b1. Las Nazgul de otra ilustracion, en el sobre NORMAL de LTR
        // (AltArtsInPacks, Discord 31-10-2026: faltaba la #339). Las nueve,
        // cada una como una infrecuente mas.
        if (ltr != null) {
            final java.util.Map<String, Double> nazgul = new java.util.TreeMap<>();
            for (final PackContents.Pull p : PackContents.of(ltr)) {
                if ("Nazgûl".equals(p.getCard().getName())) {
                    nazgul.put(p.getCard().getCollectorNumber(), p.getPerPack());
                }
            }
            final Double first = nazgul.get("100");
            final Double last = nazgul.get("339");
            check(nazgul.size() == 9 && first != null && last != null && Math.abs(first - last) < first * 0.01,
                    "sobre normal de LTR: las 9 Nazgul (" + nazgul.keySet() + "), la #339 tanto como la #100",
                    "sobre normal de LTR: Nazgul que pueden salir " + nazgul);
        }

        // 1b2. Las que Forge trae sin sobre y se les monta uno (22-10-2026):
        // Assassin's Creed de 7, Mystery Booster 2 y sus cartas de prueba de 12, y
        // (24-10-2026) el Mystery Booster Commander de 20, como el de verdad.
        final java.util.List<String> built = new java.util.ArrayList<>();
        for (final String code : new String[] {"ACR", "MB2", "CMB1", "MBC", "MAT", "BIG"}) {
            final CardEdition e = forge.model.FModel.getMagicDb().getEditions().get(code);
            final BoosterPack pack = e == null ? null : NeoQuestShop.boosterOf(e);
            final int want = "ACR".equals(code) ? 7 : "MBC".equals(code) ? 20 : "MAT".equals(code) ? 5
                    : "BIG".equals(code) ? 3 : 12;
            boolean inList = pack != null;
            if (pack != null) {
                final java.util.Set<PaperCard> listed = new java.util.HashSet<>();
                for (final PackContents.Pull p : PackContents.of(e)) {
                    listed.add(p.getCard());
                }
                for (final PaperCard c : pack.getCards()) {
                    inList &= listed.contains(c.isFoil() ? c.getUnFoiled() : c);
                }
            }
            if (e == null || !editions.contains(e) || pack == null || pack.getCards().size() != want || !inList) {
                built.add(code + (e == null ? " (no existe)" : !editions.contains(e) ? " (no esta en la tienda)"
                        : pack == null ? " (sin sobre)" : " (" + pack.getCards().size() + " cartas, en lista: " + inList + ")"));
            }
        }
        check(built.isEmpty(), "Assassin's Creed (7), Mystery Booster 2 y sus cartas de prueba (12), MBC (20), MAT (5) y BIG (3) en la tienda, con su sobre",
                "sobres montados que fallan: " + built);

        // 1b2b. The Big Score (Discord, 27-12-2026): tres miticas distintas, y
        // pueden salir las 30. Y no sale a cuenta comprarlo para vender.
        final CardEdition bigScore = forge.model.FModel.getMagicDb().getEditions().get("BIG");
        final java.util.Map<String, Integer> bigSeen = new java.util.TreeMap<>();
        String bigBad = bigScore == null ? "BIG no existe" : null;
        for (int i = 0; i < 2000 && bigBad == null; i++) {
            final java.util.Set<String> inPack = new java.util.HashSet<>();
            for (final PaperCard c : NeoQuestShop.boosterOf(bigScore).getCards()) {
                if (!inPack.add(c.getName()) || c.getRarity() != forge.card.CardRarity.MythicRare
                        || !"BIG".equals(c.getEdition())) {
                    bigBad = "sobre con " + c.getName() + " repetida o que no toca";
                }
                bigSeen.merge(c.getName(), 1, Integer::sum);
            }
        }
        final int least = bigSeen.isEmpty() ? 0 : java.util.Collections.min(bigSeen.values());
        final int bigPrice = bigScore == null ? 0 : NeoQuestShop.priceOf(NeoQuestShop.boosterOf(bigScore));
        check(bigBad == null && bigSeen.size() == 30 && least >= 120 && bigPrice == NeoQuestShop.BIG_SCORE_PRICE,
                "The Big Score: 2.000 sobres de tres miticas distintas, salen las 30 (la que menos, " + least
                        + " veces) y cuesta " + bigPrice,
                "The Big Score: " + bigBad + ", " + bigSeen.size() + " cartas, la que menos " + least
                        + " veces, precio " + bigPrice);

        // 1b3. El Mystery Booster Commander, hueco a hueco como el de verdad:
        // en cada sobre, UN comandante nuevo (de los 60) y UNA carta de prueba.
        final CardEdition mbc = forge.model.FModel.getMagicDb().getEditions().get("MBC");
        final java.util.Set<String> mbcNew = new java.util.HashSet<>();
        if (mbc != null) {
            for (final CardEdition.EditionEntry en : mbc.getAllCardsInSet()) {
                try {
                    if (Integer.parseInt(en.collectorNumber()) <= 60) {
                        mbcNew.add(en.name());
                    }
                } catch (final RuntimeException ignored) {
                    // sin numero: no es de los 60
                }
            }
        }
        final String mbcBad = mbc == null ? "MBC no existe" : mysteryCommanderSlotsBad(mbc, mbcNew);
        check(mbcBad == null, "Mystery Booster Commander: 20 cartas y 1 comandante nuevo en cada sobre"
                + (mbc != null && mbc.hasBoosterTemplate() ? " (el sobre de Forge)" : ", y 1 de prueba (el nuestro)"),
                String.valueOf(mbcBad));

        // 1c. Los sets de Commander (09-10-2026): en la tienda, con su sobre,
        // y una carta que solo esta en uno se encuentra.
        int commanderSets = 0;
        for (final CardEdition e : editions) {
            if (NeoQuestShop.isCommanderSet(e)) {
                commanderSets++;
            }
        }
        final CardEdition c13 = forge.model.FModel.getMagicDb().getEditions().get("C13");
        boolean marath = false;
        for (final PackContents.Source s : PackContents.whereIs("Marath, Will of the Wild", editions, collector)) {
            marath |= s.getEdition() == c13;
        }
        final BoosterPack c13Pack = NeoQuestShop.boosterOf(c13);
        check(commanderSets >= 40 && marath && c13Pack != null
                        && c13Pack.getCards().size() == NeoQuestShop.COMMANDER_PACK_SIZE
                        && NeoQuestShop.priceOf(c13Pack) == NeoQuestShop.COMMANDER_PACK_PRICE,
                commanderSets + " sets de Commander en la tienda con su sobre de " + NeoQuestShop.COMMANDER_PACK_SIZE
                        + " cartas; Marath, Will of the Wild sale en el de Commander 2013",
                "sets de Commander: " + commanderSets + " en la tienda, Marath en C13: " + marath
                        + ", sobre de C13: " + (c13Pack == null ? "ninguno" : c13Pack.getCards().size() + " cartas"));

        // 1d. Los mazos de Commander (09-10-2026).
        checkCommanderDecks();

        // 2. La probabilidad, en Bloomburrow: miticas por sobre.
        final CardEdition blb = forge.model.FModel.getMagicDb().getEditions().get("BLB");
        if (blb != null) {
            double predicted = 0;
            for (final PackContents.Pull p : PackContents.of(blb)) {
                if (p.getCard().getRarity() == forge.card.CardRarity.MythicRare) {
                    predicted += p.getPerPack();
                }
            }
            int mythics = 0;
            final int n = 1000;
            for (int i = 0; i < n; i++) {
                for (final PaperCard c : BoosterPack.fromSet(blb).getCards()) {
                    if (c.getRarity() == forge.card.CardRarity.MythicRare) {
                        mythics++;
                    }
                }
            }
            final double seen = mythics / (double) n;
            check(predicted > 0 && Math.abs(seen - predicted) <= Math.max(0.05, predicted * 0.3),
                    String.format(Locale.ROOT, "Bloomburrow: la lista dice %.3f miticas por sobre y en %d sobres salen %.3f",
                            predicted, n, seen),
                    String.format(Locale.ROOT, "Bloomburrow: la lista dice %.3f miticas por sobre pero salen %.3f",
                            predicted, seen));

            // 3. El buscador: la mitica mas probable de BLB sale en el sobre de BLB.
            String someMythic = null;
            for (final PackContents.Pull p : PackContents.of(blb)) {
                if (p.getCard().getRarity() == forge.card.CardRarity.MythicRare) {
                    someMythic = p.getCard().getName();
                    break;
                }
            }
            boolean found = false;
            int oneIn = 0;
            if (someMythic != null) {
                for (final PackContents.Source s : PackContents.whereIs(someMythic, editions, collector)) {
                    if (s.getEdition() == blb && !s.isCollector()) {
                        found = true;
                        oneIn = s.getPull().getOneIn();
                    }
                }
            }
            check(found, "buscar " + someMythic + ": sale en el sobre de Bloomburrow, 1 de cada " + oneIn,
                    "buscar " + someMythic + " no da el sobre de Bloomburrow");
        } else {
            check(false, "", "no esta Bloomburrow: la prueba de probabilidad no prueba nada");
        }

        System.out.printf(Locale.ROOT, "%n  %d bien, %d mal%n", passed, failed);
        if (failed > 0) {
            throw new IllegalStateException(failed + " comprobacion(es) de lo que sale en un sobre han fallado");
        }
    }

    /**
     * Los mazos de Commander de la tienda: que esten, que su precio tenga
     * sentido (ni todos al minimo ni todos al tope), que se puedan jugar en
     * una Quest de Commander tal cual, y que comprarlos funcione en las dos
     * modalidades — en la de Estandar, con el comandante dentro del mazo.
     */
    private static void checkCommanderDecks() {
        final List<forge.item.PreconDeck> decks = NeoQuestShop.commanderDecks();
        final List<Integer> prices = new ArrayList<>();
        final List<String> illegal = new ArrayList<>();
        int atMin = 0;
        int atMax = 0;
        for (final forge.item.PreconDeck p : decks) {
            final int price = NeoQuestShop.commanderDeckPrice(p);
            prices.add(price);
            atMin += price == NeoQuestShop.COMMANDER_DECK_MIN ? 1 : 0;
            atMax += price == NeoQuestShop.COMMANDER_DECK_MAX ? 1 : 0;
            final String problem = forge.deck.DeckFormat.Commander.getDeckConformanceProblem(p.getDeck());
            if (problem != null) {
                illegal.add(p.getName() + ": " + problem);
            }
        }
        java.util.Collections.sort(prices);
        final String spread = prices.isEmpty() ? "ninguno" : String.format(Locale.ROOT,
                "%d / %d / %d creditos (minimo / mediana / maximo), %d en el suelo y %d en el tope",
                prices.get(0), prices.get(prices.size() / 2), prices.get(prices.size() - 1), atMin, atMax);
        check(decks.size() >= 150 && atMin < decks.size() / 3 && atMax < decks.size() / 3,
                decks.size() + " mazos de Commander a la venta: " + spread,
                "mazos de Commander: " + decks.size() + ", precios " + spread);
        // Los que el motor no deja jugar en Commander se dicen, pero no
        // tumban la prueba: son los de Forge, y en la tienda se ve el motivo
        // al ir a jugarlos (y sus cartas valen igual para la coleccion).
        System.out.println("  [i  ] " + illegal.size() + " no pasan las reglas de Commander del motor"
                + (illegal.isEmpty() ? "" : ": " + illegal.subList(0, Math.min(5, illegal.size()))));

        if (decks.isEmpty()) {
            return;
        }
        // Uno de cada: con dos comandantes y con uno.
        forge.item.PreconDeck single = null;
        for (final forge.item.PreconDeck p : decks) {
            if (single == null && p.getDeck().getCommanders().size() == 1
                    && forge.deck.DeckFormat.Commander.getDeckConformanceProblem(p.getDeck()) == null) {
                single = p;
            }
        }
        if (single == null) {
            check(false, "", "ningun mazo de Commander con un solo comandante y legal");
            return;
        }
        buyIn(NeoQuest.Modalidad.COMMANDER, single);
        buyIn(NeoQuest.Modalidad.ESTANDAR, single);
    }

    /** Compra el mazo dos veces en una Quest nueva de esa modalidad y mira que ha llegado bien. */
    private static void buyIn(final NeoQuest.Modalidad mode, final forge.item.PreconDeck precon) {
        final String quest = "neo-packcheck-cmd-" + mode.name().toLowerCase(Locale.ROOT);
        // Empezar una Quest la apunta como "la de ahora" en las preferencias de
        // Forge (las del jugador), y borrarla deja eso en blanco: se apunta la
        // que hubiera y se repone al acabar, o la suya ya no se reanudaria sola.
        final forge.gamemodes.quest.data.QuestPreferences prefs = forge.model.FModel.getQuestPreferences();
        final String current = prefs.getPref(forge.gamemodes.quest.data.QuestPreferences.QPref.CURRENT_QUEST);
        NeoQuest.delete(quest);
        try {
            final List<forge.deck.Deck> starters = NeoQuest.starterDecks(mode);
            NeoQuest.start(quest, mode, NeoQuest.Dificultad.NORMAL, starters.isEmpty() ? null : starters.get(0));
            final int price = NeoQuestShop.commanderDeckPrice(precon);
            final boolean refused = NeoQuest.credits() >= price || NeoQuestShop.buyCommanderDeck(precon) == null;
            NeoQuest.engine().getAssets().addCredits(price * 2L + 100);
            final long before = NeoQuest.credits();
            final NeoQuestShop.Opened first = NeoQuestShop.buyCommanderDeck(precon);
            final NeoQuestShop.Opened second = NeoQuestShop.buyCommanderDeck(precon);
            final String name = NeoQuestShop.cleanDeckName(precon.getName());
            final forge.deck.Deck mine = NeoQuest.engine().getMyDecks().get(name);
            final boolean twice = NeoQuest.engine().getMyDecks().contains(name + " (2)");
            final String commander = precon.getDeck().getCommanders().get(0).getName();
            final boolean placed;
            if (mine == null) {
                placed = false;
            } else if (mode == NeoQuest.Modalidad.COMMANDER) {
                placed = mine.getCommanders().size() == 1 && commander.equals(mine.getCommanders().get(0).getName());
            } else {
                placed = mine.getCommanders().isEmpty() && mine.getMain().contains(
                        precon.getDeck().getCommanders().get(0));
            }
            final String problem = mine == null ? "no esta" : NeoQuest.problemWith(mine);
            final boolean untouched = precon.getDeck().getCommanders().size() == 1;
            check(refused && first != null && second != null && before - NeoQuest.credits() == price * 2L
                            && placed && twice && problem == null && untouched
                            && first.getCards().size() == precon.getDeck().getAllCardsInASinglePool().countAll(),
                    String.format(Locale.ROOT, "Quest de %s: %s por %d cr. dos veces -> \"%s\" y \"%s (2)\", %s, jugable",
                            mode.name(), name, price, name, name,
                            mode == NeoQuest.Modalidad.COMMANDER ? commander + " en la zona de mando" : commander + " dentro del mazo"),
                    String.format(Locale.ROOT, "Quest de %s, %s: sin dinero no se vende %s, compras %s/%s, pagado %d de %d,"
                                    + " comandante en su sitio %s, segunda copia %s, problema: %s, el de la tienda intacto %s",
                            mode.name(), name, refused, first != null, second != null, before - NeoQuest.credits(),
                            price * 2L, placed, twice, problem, untouched));
            // "Comprado x2" en la tienda (QuestPurchases, Discord 28-10-2026). La
            // compra rechazada sin dinero no cuenta.
            final int counted = QuestPurchases.count(precon);
            check(counted == 2,
                    String.format(Locale.ROOT, "Quest de %s: la tienda apunta %s como comprado x2", mode.name(), name),
                    String.format(Locale.ROOT, "Quest de %s: %s apuntado como comprado x%d, no x2", mode.name(), name, counted));
        } finally {
            NeoQuest.delete(quest);
            prefs.setPref(forge.gamemodes.quest.data.QuestPreferences.QPref.CURRENT_QUEST, current);
            prefs.save();
        }
    }

    /** Abre 30 sobres de MBC; null si todos cumplen, y si no, lo que falla. */
    private static String mysteryCommanderSlotsBad(final CardEdition mbc, final java.util.Set<String> news) {
        final CardEdition cmb1 = forge.model.FModel.getMagicDb().getEditions().get("CMB1");
        final java.util.Set<String> playtest = new java.util.HashSet<>();
        if (cmb1 != null) {
            for (final CardEdition.EditionEntry en : cmb1.getAllCardsInSet()) {
                playtest.add(en.name());
            }
        }
        for (int i = 0; i < 30; i++) {
            final BoosterPack pack = NeoQuestShop.boosterOf(mbc);
            if (pack == null) {
                return "sin sobre";
            }
            final List<PaperCard> cards = pack.getCards();
            int n = 0;
            int p = 0;
            for (final PaperCard c : cards) {
                if (news.contains(c.getName())) {
                    n++;
                }
                if (playtest.contains(c.getName())) {
                    p++;
                }
            }
            // DESDE FORGE bba9296c1d (16-11-2026) MBC trae su sobre de verdad y
            // el nuestro se apaga solo (NeoQuestShop.hasBuiltPack).  En el suyo
            // la carta de prueba sale de MB2, no de CMB1: ahi solo se exige lo
            // que dice su fichero, 20 cartas y UN comandante nuevo.
            final boolean ours = !mbc.hasBoosterTemplate();
            if (cards.size() != 20 || n != 1 || (ours && p != 1)) {
                final StringBuilder list = new StringBuilder();
                for (final PaperCard c : cards) {
                    list.append(c.getName()).append(" [").append(c.getEdition()).append(' ').append(c.getRarity()).append("]; ");
                }
                return "sobre con " + cards.size() + " cartas, " + n + " comandantes nuevos y " + p + " de prueba: " + list;
            }
        }
        return null;
    }

    private static void check(final boolean ok, final String good, final String bad) {
        if (ok) {
            passed++;
            System.out.println("  [OK ] " + good);
        } else {
            failed++;
            System.out.println("  [MAL] " + bad);
        }
    }
}
