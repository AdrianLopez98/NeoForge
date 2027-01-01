package forge.neo.deck;

import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import forge.card.CardEdition;
import forge.card.CardRarity;
import forge.game.GameFormat;
import forge.item.PaperCard;
import forge.model.FModel;
import forge.neo.ascent.AscentRelics;

/**
 * Que la enciclopedia ensenye lo que dice y NADA MAS ({@code run.cmd librarycheck}).
 *
 * <p>Es la regla de la auditoría del motor aplicada a una pantalla que no juega: un
 * filtro mal puesto no da error, solo ensenya cartas que no tocan — una rara
 * en Pauper, una carta de otra expansion, una reliquia de Ascenso — y en una
 * rejilla de 33.000 eso no lo ve nadie.
 */
public final class LibraryCheck {

    private static int passed;
    private static int failed;

    private LibraryCheck() {
    }

    public static void run() {
        passed = 0;
        failed = 0;
        // Las reliquias, registradas de verdad: es cuando se podrian colar.
        AscentRelics.install();
        final CardLibrary lib = CardLibrary.get();

        final List<PaperCard> all = lib.find(new CardLibrary.Query());
        check("sin filtros salen todas (" + all.size() + ")",
                all.size() == lib.size() && all.size() > 20000);

        final Set<String> relics = AscentRelics.allCardNames();
        boolean relicSeen = false;
        for (final PaperCard c : all) {
            relicSeen |= relics.contains(c.getName());
        }
        check("ninguna reliquia de Ascenso en la enciclopedia", !relicSeen);

        // Expansion: solo sus cartas, con SU impresion.
        final CardEdition latest = lib.latestRelease();
        check("hay una ultima expansion publicada", latest != null
                && latest.getDate() != null && !latest.getDate().after(new Date()));
        if (latest != null) {
            final CardLibrary.Query q = new CardLibrary.Query();
            q.setCode = latest.getCode();
            final List<PaperCard> inSet = lib.find(q);
            boolean ownPrinting = !inSet.isEmpty();
            for (final PaperCard c : inSet) {
                ownPrinting &= latest.getCode().equals(c.getEdition());
            }
            check("la expansion " + latest.getCode() + " ensenya solo sus cartas ("
                    + inSet.size() + "), con su impresion", ownPrinting
                    && inSet.size() == lib.countIn(latest.getCode()));
        }
        boolean relicSet = false;
        for (final CardEdition ed : lib.editions()) {
            final CardLibrary.Query q = new CardLibrary.Query();
            q.setCode = ed.getCode();
            for (final PaperCard c : lib.find(q)) {
                relicSet |= relics.contains(c.getName());
            }
        }
        check("ni se cuelan por ninguna expansion", !relicSet);

        // Formato: Pauper es el caso de prueba (AUDITORIA §1.6).
        final GameFormat pauper = FModel.getFormats().getPauper();
        final CardLibrary.Query pq = new CardLibrary.Query();
        pq.format = pauper;
        final List<PaperCard> pauperCards = lib.find(pq);
        int bad = 0;
        for (final PaperCard c : pauperCards) {
            if (!pauper.getFilterRules().test(c)) {
                bad++;
            }
        }
        check("Pauper: todas pasan el pozo del motor (" + pauperCards.size() + ")",
                bad == 0 && !pauperCards.isEmpty() && pauperCards.size() < all.size());
        check("Pauper: el Rayo si, el Black Lotus no",
                hasName(pauperCards, "Lightning Bolt") && !hasName(pauperCards, "Black Lotus"));
        final CardLibrary.Query vq = new CardLibrary.Query();
        vq.format = FModel.getFormats().getVintage();
        check("Vintage: el Black Lotus si (restringida, no prohibida)",
                hasName(lib.find(vq), "Black Lotus"));

        // Con expansion Y formato a la vez: Pauper mira la carta, no la
        // impresion, asi que una rara de esta expansion que fue comun en otra
        // sale igual. Lo que no puede salir es algo que el motor rechace.
        if (latest != null) {
            final CardLibrary.Query both = new CardLibrary.Query();
            both.setCode = latest.getCode();
            both.format = pauper;
            boolean ok = true;
            for (final PaperCard c : lib.find(both)) {
                ok &= pauper.getFilterRules().test(c) && latest.getCode().equals(c.getEdition());
            }
            check("expansion + formato: las dos cosas a la vez", ok);
        }

        // Rareza con expansion: la de ESA impresion.
        if (latest != null) {
            final CardLibrary.Query rq = new CardLibrary.Query();
            rq.setCode = latest.getCode();
            rq.extra = c -> c.getRarity() == CardRarity.MythicRare;
            boolean mythic = true;
            for (final PaperCard c : lib.find(rq)) {
                mythic &= c.getRarity() == CardRarity.MythicRare;
            }
            check("rareza mitica en " + latest.getCode() + ": solo miticas", mythic);
        }

        // Lo mas nuevo primero.
        final CardLibrary.Query nq = new CardLibrary.Query();
        nq.sort = CardLibrary.Sort.NEWEST;
        final List<PaperCard> newest = lib.find(nq);
        boolean ordered = true;
        Date prev = null;
        for (final PaperCard c : newest) {
            final Date d = lib.firstPrinted(c);
            if (d == null) {
                continue;
            }
            if (prev != null && d.after(prev)) {
                ordered = false;
                break;
            }
            prev = d;
        }
        check("\"lo mas nuevo\" va de la mas nueva a la mas vieja", ordered);
        final PaperCard alpha = FModel.getMagicDb().getCommonCards().getCard("Black Lotus");
        check("el Black Lotus salio en 1993", alpha != null && lib.firstPrinted(alpha) != null
                && 1900 + lib.firstPrinted(alpha).getYear() == 1993);

        // "Lo ultimo": por llegada a FORGE, no por expansion. La tabla la
        // genera tools/fechas-cartas.py con el historial de git.
        final CardLibrary.Query aq = new CardLibrary.Query();
        aq.sort = CardLibrary.Sort.ADDED;
        final List<PaperCard> arrived = lib.find(aq);
        final List<String> undated = new java.util.ArrayList<>();
        boolean addedOrdered = true;
        boolean datedSeen = false;
        String prevAdded = null;
        for (final PaperCard c : arrived) {
            final String d = lib.addedToForge(c);
            if (d == null) {
                // Las que no trae la tabla, todas delante.
                addedOrdered &= !datedSeen;
                undated.add(c.getName());
                continue;
            }
            datedSeen = true;
            if (prevAdded != null && d.compareTo(prevAdded) > 0) {
                addedOrdered = false;
            }
            prevAdded = d;
        }
        check("\"lo ultimo\" va de lo que llego a Forge ayer a lo de siempre", addedOrdered);
        // Unas pocas sin fecha es lo normal si ha llegado algo despues de
        // generar la tabla; muchas es que el nombre no casa (partidas, caras).
        check("casi todas las cartas saben cuando llegaron a Forge (" + undated.size()
                + " sin fecha" + (undated.isEmpty() ? "" : ": "
                + String.join(", ", undated.subList(0, Math.min(8, undated.size())))) + ")",
                undated.size() < arrived.size() / 200);
        final PaperCard solRing = FModel.getMagicDb().getCommonCards().getCard("Sol Ring");
        final PaperCard split = FModel.getMagicDb().getCommonCards().getCard("Fire // Ice");
        check("el Sol Ring llego hace mucho y las partidas tambien tienen fecha",
                solRing != null && lib.addedToForge(solRing) != null
                        && lib.addedToForge(solRing).compareTo("2014") < 0
                        && split != null && lib.addedToForge(split) != null);
        // "Ver sus artes": todas las impresiones, de la mas nueva a la mas vieja.
        final List<PaperCard> arts = lib.printingsOf(solRing);
        boolean sameCard = !arts.isEmpty();
        boolean artsOrdered = true;
        Date prevArt = null;
        final CardEdition.Collection eds = FModel.getMagicDb().getEditions();
        for (final PaperCard p : arts) {
            sameCard &= "Sol Ring".equals(p.getName());
            final CardEdition ed = eds.get(p.getEdition());
            final Date d = ed == null || ed.getDate() == null ? new Date(0) : ed.getDate();
            if (prevArt != null && d.after(prevArt)) {
                artsOrdered = false;
            }
            prevArt = d;
        }
        check("los artes del Sol Ring: todos (" + arts.size() + "), solo suyos y de lo nuevo a lo viejo",
                arts.size() == FModel.getMagicDb().getCommonCards().getAllCards("Sol Ring").size()
                        && arts.size() > 50 && sameCard && artsOrdered);
        if (!arrived.isEmpty()) {
            final PaperCard top = arrived.get(0);
            System.out.println("  [info] lo ultimo en Forge: " + top.getName()
                    + " (" + lib.addedToForge(top) + ", " + top.getEdition() + ")");
        }

        // Coleccion: por NOMBRE.
        final Set<String> owned = Set.of("sol ring", "lightning bolt");
        final CardLibrary.Query oq = new CardLibrary.Query();
        oq.ownership = CardLibrary.Ownership.OWNED;
        oq.owned = owned;
        final List<PaperCard> mine = lib.find(oq);
        check("las que tengo: exactamente esas dos", mine.size() == 2
                && hasName(mine, "Sol Ring") && hasName(mine, "Lightning Bolt"));
        oq.ownership = CardLibrary.Ownership.MISSING;
        final List<PaperCard> missing = lib.find(oq);
        check("las que me faltan: todas menos esas", missing.size() == all.size() - 2
                && !hasName(missing, "Sol Ring"));

        // Buscar por texto de reglas.
        final CardLibrary.Query tq = new CardLibrary.Query();
        tq.text = "add {c}{c}";
        tq.rulesText = true;
        check("buscar en el texto encuentra el Sol Ring", hasName(lib.find(tq), "Sol Ring"));
        tq.rulesText = false;
        check("y sin texto de reglas no", !hasName(lib.find(tq), "Sol Ring"));

        // Cada palabra, en cualquier orden y en cualquier sitio (SearchTerms,
        // 16-10-2026): "flying, dou" sacaba a Zetalpa y "flying, vigi" no,
        // porque entre las dos tiene "double strike".
        tq.rulesText = true;
        tq.text = "flying, vigilance";
        check("\"flying, vigilance\" encuentra a Zetalpa (tiene otra cosa en medio)",
                hasName(lib.find(tq), "Zetalpa, Primal Dawn"));
        tq.text = "vigilance flying";
        check("y en el otro orden, sin coma, tambien", hasName(lib.find(tq), "Zetalpa, Primal Dawn"));
        tq.text = "defender";
        check("\"defender\" encuentra los muros por su texto", hasName(lib.find(tq), "Wall of Omens"));
        tq.text = "\"double strike\" indestructible";
        check("entre comillas, la frase exacta", hasName(lib.find(tq), "Zetalpa, Primal Dawn"));
        tq.rulesText = false;
        tq.text = "bolt lightning";
        check("un nombre de dos palabras sale en cualquier orden", hasName(lib.find(tq), "Lightning Bolt"));
        tq.text = "";
        final String[] parsed = SearchTerms.parse("\"Double Strike\", elf;  ");
        check("las palabras: la frase entre comillas y \"elf\" (" + String.join("|", parsed) + ")",
                parsed.length == 2 && parsed[0].equals("double strike") && parsed[1].equals("elf"));

        // t: solo en la linea de tipo (Discord, 29-10-2026: el mazo de Shrines)
        tq.rulesText = true;
        tq.text = "shrine";
        check("\"shrine\" a secas trae tambien Shrine of Burning Rage (por el nombre)",
                hasName(lib.find(tq), "Shrine of Burning Rage"));
        tq.text = "t:shrine";
        check("t:shrine trae Sanctum of Stone Fangs (Enchantment - Shrine)",
                hasName(lib.find(tq), "Sanctum of Stone Fangs"));
        check("y deja fuera Shrine of Burning Rage, que es un artefacto",
                !hasName(lib.find(tq), "Shrine of Burning Rage"));
        tq.text = "t:\"elf warrior\" t:legendary";
        check("t: con comillas y combinado trae a Ezuri (Legendary Creature - Elf Warrior)",
                hasName(lib.find(tq), "Ezuri, Renegade Leader"));
        check("y no a Lathril, que es Elf Noble", !hasName(lib.find(tq), "Lathril, Blade of the Elves"));
        tq.text = "t:";
        check("\"t:\" a medio escribir no vacia el catalogo", !lib.find(tq).isEmpty());
        tq.text = "";
        tq.rulesText = false;
        final String[] typed = SearchTerms.parse("t:\"elf warrior\" flying");
        check("t:\"...\" es una sola palabra (" + String.join("|", typed) + ")",
                typed.length == 2 && typed[0].equals("t:elf warrior") && typed[1].equals("flying"));
        check("allInTyped: t: no mira el nombre",
                !SearchTerms.allInTyped(SearchTerms.parse("t:shrine"), new String[] {"artifact"},
                        "shrine of burning rage", "artifact"));

        artists(lib);
        artPolicy();

        System.out.println();
        System.out.printf("  %d comprobaciones OK, %d fallos%n", passed, failed);
        if (failed > 0) {
            System.out.println("  *** HAY FALLOS ***");
        }
    }

    /**
     * La politica de arte de Ajustes se cumple en la impresion por defecto
     * ({@code forge.neo.card.UniquePrints}, Discord 09-10-2026: "no matter what
     * you select for art preferences, the program seems to pick a random card").
     * Va la ULTIMA: recalcula el indice entero, y con las reliquias ya
     * registradas las mete en el (lo aguantan los filtros, ver AscentRelics).
     */
    /** a: busca por ilustrador, en cualquier impresion, y ensenya la suya (Discord, 30-12-2026). */
    private static void artists(final CardLibrary lib) {
        final CardLibrary.Query q = new CardLibrary.Query();
        q.text = "a:guay";
        final long t0 = System.nanoTime();
        final List<PaperCard> guay = lib.find(q);
        final long ms = (System.nanoTime() - t0) / 1_000_000;
        check("a:guay encuentra " + guay.size() + " cartas, y todas con un arte suyo",
                guay.size() > 100 && guay.stream().allMatch(c -> c.getArtist().toLowerCase(java.util.Locale.ROOT).contains("guay")));
        check("en " + ms + " ms", ms < 1500);
        q.text = "a:\"rebecca guay\" t:enchantment";
        final List<PaperCard> both = lib.find(q);
        check("con comillas y con t: (" + both.size() + ")", !both.isEmpty() && both.size() < guay.size()
                && both.stream().allMatch(c -> c.getRules().getType().isEnchantment()));
        q.text = "a:";
        check("\"a:\" a medio escribir no vacia el catalogo", lib.find(q).size() == lib.size());
        q.text = "a:loic";
        check("sin acentos: loic encuentra a Loïc Canavaggia", lib.find(q).stream()
                .anyMatch(c -> c.getArtist().startsWith("Loïc")));
        q.text = "a:guay";
        q.setCode = "MMQ";
        final List<PaperCard> mmq = lib.find(q);
        check("con expansion, solo sus artes de ahi (" + mmq.size() + ")", !mmq.isEmpty()
                && mmq.stream().allMatch(c -> c.getEdition().equals("MMQ") && c.getArtist().contains("Guay")));

        // Elegido de la lista: por el nombre entero, y con la impresion suya.
        final List<String> all = lib.artists();
        check("la lista de ilustradores: " + all.size() + ", en orden y sin repetir", all.size() > 1500
                && all.contains("Rebecca Guay") && all.stream().noneMatch(a -> a.trim().isEmpty() || a.contains(" & "))
                && all.stream().map(CardIndex::plain).distinct().count() == all.size());
        final CardLibrary.Query one = new CardLibrary.Query();
        one.artist = "Rebecca Guay";
        final long t1 = System.nanoTime();
        final List<PaperCard> hers = lib.find(one);
        final long ms1 = (System.nanoTime() - t1) / 1_000_000;
        check("elegida Rebecca Guay: " + hers.size() + " cartas suyas, en " + ms1 + " ms", hers.size() > 100
                && ms1 < 1500 && hers.stream().allMatch(c -> CardLibrary.isBy(c, "Rebecca Guay")));
        one.artist = "Phil Foglio";
        check("las hechas a medias salen tambien por el segundo", lib.find(one).stream()
                .anyMatch(c -> c.getArtist().equals("Kaja Foglio & Phil Foglio")));
        check("y clicar ese credito lleva al primero", "Kaja Foglio".equals(CardLibrary.creditIn(lib, "Kaja Foglio & Phil Foglio"))
                && CardLibrary.creditIn(lib, "Nadie de Nadie") == null);
        int empty = 0;
        for (final String a : List.of(all.get(0), all.get(all.size() / 2), all.get(all.size() - 1))) {
            one.artist = a;
            empty += lib.find(one).isEmpty() ? 1 : 0;
        }
        check("ninguno de la lista sale vacio (el primero, el de en medio y el ultimo)", empty == 0);
        final PaperCard notGuay = lib.printingsOf(hers.get(0)).stream().filter(c -> !CardLibrary.isBy(c, "Rebecca Guay"))
                .findFirst().orElse(null);
        check("un arte elegido a mano de otro no se cuela en su filtro", notGuay == null
                || !CardLibrary.artFits(notGuay, null, "Rebecca Guay", "") && CardLibrary.artFits(notGuay, null, null, ""));
        final forge.neo.card.PrintingLabel label = forge.neo.card.PrintingLabel.of(hers.get(0).getImageKey(false));
        check("y la carta ampliada dice quien la ilustro: " + (label == null ? null : label.artist),
                label != null && label.artist != null && label.artist.contains("Rebecca Guay"));

        // En el editor: libre, ensenya el arte pedido; en una coleccion, solo lo que tienes.
        final DeckEditor free = new DeckEditor(forge.neo.match.NeoFormat.COMMANDER, new forge.deck.Deck("prueba-artista"));
        final PaperCard want = guay.get(0);
        check("en el editor sale el mismo arte", free.find("a:guay", false, null, 5000, false).cards
                .stream().anyMatch(c -> c.getName().equals(want.getName()) && c.getArtist().contains("Guay")));
        final PaperCard notHers = FModel.getMagicDb().getCommonCards().getAllCards(want.getRules()).stream()
                .filter(c -> !c.getArtist().contains("Guay")).findFirst().orElse(null);
        final CardIndex mine = notHers == null ? null : CardIndex.of(List.of(notHers));
        check("en una lista propia (Quest), la impresion que tienes manda",
                CardLibrary.ofArtists(want, "a:guay") && (notHers == null || !CardLibrary.ofArtists(notHers, "a:guay"))
                        && CardLibrary.ofArtists(want, "dragon"));
        check("y con otra impresion en tu coleccion, no te ofrece la suya", mine == null
                || mine.forArtists(notHers, CardIndex.artistsIn("a:guay"), false, null) == null);
    }

    private static void artPolicy() {
        final forge.card.CardDb db = forge.model.FModel.getMagicDb().getCommonCards();

        // 1. "La mas reciente de todas": dentro de su expansion, la impresion 1.
        forge.model.FModel.getMagicDb().setCardArtPreference(true, false);
        forge.neo.card.UniquePrints.rebuild();
        int notFirst = 0;
        String example = null;
        for (final PaperCard u : db.getUniqueCards()) {
            if (u.getArtIndex() <= 1 || db.hasPreferredArt(u.getName())
                    && !forge.neo.card.UniquePrints.isOurs(u.getName())) {
                continue;
            }
            final PaperCard first = db.getCard(u.getName(), u.getEdition(), 1);
            if (first != null && first.getArtIndex() == 1 && u.getEdition().equals(first.getEdition())
                    && first.getRarity() != forge.card.CardRarity.Special) {
                notFirst++;
                if (example == null) {
                    example = u.getName() + " " + u.getEdition() + " #" + u.getCollectorNumber();
                }
            }
        }
        check("arte: dentro de su expansion sale la impresion normal, no la de numero \"menor como texto\""
                + (example == null ? "" : " (" + notFirst + ", p. ej. " + example + ")"), notFirst == 0);
        final PaperCard crop = db.getUniqueByName("Crop Rotation");
        check("arte: Crop Rotation no sale en japones (" + (crop == null ? "?" : crop.getEdition()
                + " #" + crop.getCollectorNumber()) + ")", crop != null && crop.getArtIndex() == 1);

        // 2. "Solo expansiones normales": si la carta tiene alguna, sale de una.
        forge.model.FModel.getMagicDb().setCardArtPreference(true, true);
        forge.neo.card.UniquePrints.rebuild();
        final forge.card.CardDb.CardArtPreference core = db.getCardArtPreference();
        int outside = 0;
        String outsideExample = null;
        for (final PaperCard u : db.getUniqueCards()) {
            if (db.hasPreferredArt(u.getName()) && !forge.neo.card.UniquePrints.isOurs(u.getName())) {
                continue;
            }
            final forge.card.CardEdition ed = forge.model.FModel.getMagicDb().getEditions().get(u.getEdition());
            if (ed == null || core.accept(ed)) {
                continue;
            }
            boolean hasNormal = false;
            for (final PaperCard p : db.getAllCards(u.getName())) {
                final forge.card.CardEdition pe = forge.model.FModel.getMagicDb().getEditions().get(p.getEdition());
                if (pe != null && core.accept(pe) && p.getRarity() != forge.card.CardRarity.Special) {
                    hasNormal = true;
                    break;
                }
            }
            if (hasNormal) {
                outside++;
                if (outsideExample == null) {
                    outsideExample = u.getName() + " " + u.getEdition();
                }
            }
        }
        check("arte: con \"solo expansiones normales\" ninguna sale de un producto especial teniendo normal"
                + (outsideExample == null ? "" : " (" + outside + ", p. ej. " + outsideExample + ")"), outside == 0);

        // 3. La que el jugador elige a mano sobrevive al recalculo.
        PaperCard pick = null;
        final PaperCard ringNow = db.getUniqueByName("Sol Ring");
        for (final PaperCard p : db.getAllCards("Sol Ring")) {
            if (ringNow != null && !p.getEdition().equals(ringNow.getEdition())) {
                pick = p;
                break;
            }
        }
        if (pick != null) {
            db.setPreferredArt("Sol Ring", pick.getEdition(), pick.getArtIndex());
            forge.neo.card.UniquePrints.rebuild();
            final PaperCard after = db.getUniqueByName("Sol Ring");
            check("arte: el Sol Ring elegido a mano (" + pick.getEdition() + ") sigue despues de recalcular",
                    after != null && after.getEdition().equals(pick.getEdition()));
        }

        // Y lo de Ajustes, como estaba.
        forge.neo.NeoSettings.applyCardArtToEngine();
    }

    private static boolean hasName(final List<PaperCard> cards, final String name) {
        final String n = name.toLowerCase(Locale.ROOT);
        for (final PaperCard c : cards) {
            if (c.getName().toLowerCase(Locale.ROOT).equals(n)) {
                return true;
            }
        }
        return false;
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
