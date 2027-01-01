package forge.neo.custom;

import java.io.File;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

import forge.StaticData;
import forge.deck.Deck;
import forge.deck.DeckFormat;
import forge.deck.DeckSection;
import forge.deck.io.DeckSerializer;
import forge.game.Game;
import forge.game.GameRules;
import forge.game.GameType;
import forge.game.Match;
import forge.game.ability.AbilityUtils;
import forge.game.card.Card;
import forge.game.card.CounterEnumType;
import forge.game.player.Player;
import forge.game.player.RegisteredPlayer;
import forge.game.spellability.SpellAbility;
import forge.game.trigger.Trigger;
import forge.game.zone.ZoneType;
import forge.item.PaperCard;
import forge.neo.card.PhotoTurn;

/**
 * {@code run.cmd customcardcheck}: el creador de cartas ({@link CustomCards}).
 *
 * <p>Monta TODAS las parejas de "cuando" y "que hace" que se pueden elegir, comprueba
 * que ninguna sale mal escrita y las resuelve con el motor. Mide las que se pueden
 * medir (cartas en la mano, vidas, fichas...). Y lo que no puede pasar: que una carta
 * tuya pise a una de verdad, que una rota se lleve a las demas, o que salga en un sorteo.
 */
public final class CustomCardCheck {

    /** Los primeros 120 bytes de un JPEG con giro, y donde lo dice. */
    private static final String PHOTO = "ffd8ffe000104a46494600010100000100010000ffe100224578696600004d4d002a0000000800010112000300000001"
            + "0006000000000000ffdb004300ffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffff";
    private static final int PHOTO_TURN = 49;

    private static int passed;
    private static int failed;

    private CustomCardCheck() {
    }

    public static void run() {
        try {
            all();
        } catch (final java.io.IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }

    private static void all() throws java.io.IOException {
        passed = 0;
        failed = 0;
        final File dir = Files.createTempDirectory("neo-cartas").toFile();
        System.setProperty("neo.custom.dir", dir.getPath());
        try {
            undoing();
        everyPower();
            measured();
            badOnes();
            realOnes();
            names();
            files(dir);
            fromReal();
            rename();
            everywhere();
            starters();
            campaigns();
            inEditor();
            roomRivals();
            photos();
            handTypes();
            picture();
            frames();
            guide();
        } finally {
            CustomEverywhere.set(false);
            System.clearProperty("neo.custom.dir");
            final File[] left = dir.listFiles();
            for (final File f : left == null ? new File[0] : left) {
                f.delete();
            }
            dir.delete();
        }
        System.out.printf(Locale.ROOT, "%n  %d bien, %d mal%n", passed, failed);
        if (failed > 0) {
            throw new IllegalStateException(failed + " comprobacion(es) del creador de cartas han fallado");
        }
    }

    // ------------------------------------------------- lo que se elige con botones

    private static CustomCard make(final String kind, final CardPower... powers) {
        final CustomCard c = new CustomCard();
        c.name = "Prueba del autor";
        c.kind = kind;
        c.cost = kind.equals("Land") ? "" : "1 G";
        c.powers.addAll(List.of(powers));
        return c;
    }

    private static CardPower power(final CardPower.When when, final CardPower.What what, final int n) {
        return new CardPower(when, what, n, what.needsToken() ? "w_1_1_soldier" : what.needsKeyword() ? "Flying" : "",
                when == CardPower.When.PAY ? "2 R" : "", when == CardPower.When.PAY);
    }

    /** Deshacer, y la habilidad que salia dos veces (Discord, 31-12-2026: "haste haste"). */
    private static void undoing() {
        System.out.println("\n  Deshacer:");
        final CustomCard twice = make("Creature");
        twice.keyword("Haste", true);
        twice.keyword("Haste", true);
        check("dos toques seguidos no repiten la habilidad: " + twice.keywords, twice.keywords.equals(List.of("Haste")));
        final CustomCard old = make("Creature");
        old.keywords.addAll(List.of("Haste", "Haste"));
        final CustomCard healed = CustomCard.parse(old.toFile());
        check("y una guardada con la repetida se cura al abrirla: " + healed.keywords,
                healed.advanced == null && healed.keywords.equals(List.of("Haste")));

        final CardHistory h = new CardHistory();
        CustomCard c = new CustomCard();
        h.start(c);
        check("recien abierta no hay nada que deshacer", !h.canUndo() && h.undo() == null);
        final List<String> steps = new ArrayList<>();
        long t = 10_000;
        for (final String part : List.of("P", "Pr", "Pru", "Prueba")) {
            c.name = part;
            h.changed(c, t += 200);
        }
        steps.add(c.toFile());
        c.cost = "1";
        h.changed(c, t += 100);
        steps.add(c.toFile());
        c.cost = "1 G";
        h.changed(c, t += 100);
        steps.add(c.toFile());
        c.keyword("Haste", true);
        h.changed(c, t += 100);
        h.changed(c, t += 100);
        steps.add(c.toFile());
        c.powers.add(power(CardPower.When.PAY, CardPower.What.DRAW, 2));
        h.changed(c, t += 100);
        steps.add(c.toFile());
        c.kind = "Instant";
        CardForm.tidy(c);
        h.changed(c, t += 100);
        steps.add(c.toFile());
        c = c.toAdvanced();
        h.changed(c, t += 100);
        c.advanced += "\nK:Flying";
        h.changed(c, t += 100);
        c = h.undo();
        check("lo escrito a mano se deshace y sigue a mano", c.advanced != null && !c.advanced.contains("Flying"));
        String bad = "";
        for (int i = steps.size() - 1; i >= 0; i--) {
            c = h.undo();
            if (c == null || c.advanced != null || !c.toFile().equals(steps.get(i))) {
                bad += " " + i;
            }
        }
        check("cada paso vuelve exactamente a como estaba, y a los botones" + bad, bad.isEmpty());
        c = h.undo();
        check("un nombre escrito de seguido es un solo paso", c != null && c.name.isEmpty() && !h.canUndo());
    }

    private static void everyPower() {
        System.out.println("\n  Todas las parejas de cuando y que hace:");
        int pairs = 0;
        final List<String> bad = new ArrayList<>();
        for (final String kind : List.of("Creature", "Sorcery", "Instant", "Enchantment", "Artifact", "Land")) {
            final CustomCard k = make(kind);
            for (final CardPower.When when : CardPower.whenFor(k.isSpell(), k.isCreature())) {
                for (final CardPower.What what : CardPower.whatFor(when)) {
                    final CustomCard c = make(kind, power(when, what, 2));
                    if (!k.isCreature() && (what == CardPower.What.COUNTER_SELF || what == CardPower.What.PUMP_SELF)) {
                        if (CardDoctor.canSave(CardDoctor.check(c))) {
                            bad.add(kind + " que crece, y deja guardarla");
                        }
                        continue;
                    }
                    pairs++;
                    final String id = kind + " " + when + " " + what;
                    final List<CardDoctor.Problem> problems = CardDoctor.check(c);
                    if (!problems.isEmpty()) {
                        bad.add(id + ": " + problems);
                        continue;
                    }
                    final CustomCard back = CustomCard.parse(c.toFile());
                    if (back.advanced != null || !back.toFile().equals(c.toFile())) {
                        bad.add(id + ": no vuelve igual del fichero");
                    }
                    if (String.join("", c.rulesText()).contains("custom.")) {
                        bad.add(id + ": texto sin traducir " + c.rulesText());
                    }
                    try {
                        final Table t = new Table();
                        t.use(c);
                    } catch (final Throwable e) {
                        bad.add(id + ": " + e);
                    }
                    // Y "si quieres": mismo efecto, y se guarda y vuelve.
                    if (when.isTrigger()) {
                        final CardPower p = c.powers.get(0);
                        final CustomCard m = make(kind, new CardPower(p.when, p.what, p.number, p.arg, p.mana, p.tap, true));
                        if (!CardDoctor.check(m).isEmpty() || !String.join("\n", m.script()).contains("OptionalDecider$ You")
                                || m.toFile().equals(c.toFile())
                                || !CustomCard.parse(m.toFile()).toFile().equals(m.toFile())
                                || String.join("", m.rulesText()).contains("custom.")) {
                            bad.add(id + ", opcional: " + CardDoctor.check(m) + " " + m.rulesText());
                        }
                    }
                }
            }
        }
        check(pairs + " parejas: todas bien escritas, se guardan y se resuelven " + first(bad), bad.isEmpty() && pairs > 300);
        bad.clear();
        for (final String token : CardPower.TOKENS) {
            final CustomCard c = make("Sorcery", new CardPower(CardPower.When.CAST, CardPower.What.TOKEN, 1, token, "", false));
            final Table t = new Table();
            final int before = t.me.getCardsIn(ZoneType.Battlefield).size();
            t.use(c);
            if (t.me.getCardsIn(ZoneType.Battlefield).size() != before + 1) {
                bad.add(token);
            }
        }
        check("las " + CardPower.TOKENS.size() + " fichas salen " + first(bad), bad.isEmpty());
        bad.clear();
        for (final String k : CardPower.KEYWORDS) {
            final CustomCard c = make("Creature");
            c.keywords.add(k);
            if (!CardDoctor.check(c).isEmpty() || !new Table().put(c).hasKeyword(k)) {
                bad.add(k);
            }
        }
        check("las " + CardPower.KEYWORDS.size() + " habilidades existen " + first(bad), bad.isEmpty());
    }

    /** Una partida de usar y tirar, con cosas en todas partes para que haya a que apuntar. */
    private static final class Table {
        final Game game;
        final Player me;
        final Player foe;

        Table() {
            final List<RegisteredPlayer> players = new ArrayList<>();
            for (int i = 0; i < 2; i++) {
                players.add(new RegisteredPlayer(new Deck()).setPlayer(new forge.ai.LobbyPlayerAi("p" + i, null)));
            }
            game = new Match(new GameRules(GameType.Constructed), players, "prueba").createGame();
            me = game.getPlayers().get(0);
            foe = game.getPlayers().get(1);
            for (final Player p : List.of(me, foe)) {
                for (int i = 0; i < 6; i++) {
                    add("Forest", p, ZoneType.Library);
                }
                for (int i = 0; i < 3; i++) {
                    add("Forest", p, ZoneType.Hand);
                }
                add("Grizzly Bears", p, ZoneType.Battlefield);
                add("Sol Ring", p, ZoneType.Battlefield);
                add("Elvish Mystic", p, ZoneType.Graveyard);
            }
            game.getPhaseHandler().devModeSet(forge.game.phase.PhaseType.MAIN1, me);
        }

        static void add(final String name, final Player p, final ZoneType zone) {
            p.getZone(zone).add(Card.fromPaperCard(StaticData.instance().getCommonCards().getCard(name), p));
        }

        Card card(final CustomCard c) {
            return Card.fromPaperCard(new PaperCard(forge.card.CardRules.fromScript(c.script()), CustomCards.EDITION,
                    forge.card.CardRarity.Rare), me);
        }

        Card put(final CustomCard c) {
            final Card out = card(c);
            me.getZone(c.isSpell() ? ZoneType.Hand : ZoneType.Battlefield).add(out);
            game.getAction().checkStaticAbilities();
            return out;
        }

        /** Hace todo lo que hace la carta, eligiendo el primer objetivo que valga. */
        Card use(final CustomCard c) {
            final Card out = put(c);
            for (final SpellAbility sa : new ArrayList<>(out.getSpellAbilities())) {
                if (c.isSpell() || sa.isActivatedAbility()) {
                    resolve(sa);
                }
            }
            for (final Trigger t : new ArrayList<>(out.getTriggers())) {
                resolve(t.ensureAbility());
            }
            return out;
        }

        private void resolve(final SpellAbility first) {
            for (SpellAbility sa = first; sa != null; sa = sa.getSubAbility()) {
                sa.setActivatingPlayer(me);
                if (sa.usesTargeting()) {
                    if (sa.getApi() == forge.game.ability.ApiType.Counter) {
                        return;
                    }
                    final List<forge.game.GameEntity> all = sa.getTargetRestrictions().getAllCandidates(sa);
                    if (all.isEmpty()) {
                        throw new IllegalStateException("sin objetivo");
                    }
                    // El del rival si lo hay: es a quien se apunta casi siempre.
                    sa.getTargets().add(all.stream().filter(o -> o instanceof Card
                            && ((Card) o).getController() == foe).findFirst().orElse(all.get(0)));
                }
            }
            AbilityUtils.resolve(first);
            game.getAction().checkStateEffects(true);
        }
    }

    /** Las que se pueden medir: que hagan justo lo que dicen y con ese numero. */
    private static void measured() {
        System.out.println("\n  Y hacen lo que dicen:");
        Table t = cast(CardPower.What.DRAW, 2);
        is("roba 2", t.me.getCardsIn(ZoneType.Hand).size(), 3 + 1 + 2);
        t = cast(CardPower.What.GAIN, 12);
        is("ganas 12 vidas", t.me.getLife(), 32);
        t = cast(CardPower.What.LOSE, 3);
        is("pierdes 3", t.me.getLife(), 17);
        t = cast(CardPower.What.OPP_LOSE, 4);
        is("el rival pierde 4", t.foe.getLife() * 100 + t.me.getLife(), 1620);
        t = cast(CardPower.What.DAMAGE_OPPONENTS, 5);
        is("5 de daño al rival", t.foe.getLife(), 15);
        t = cast(CardPower.What.DAMAGE_ALL, 2);
        is("2 de daño a todas: mueren los osos", creatures(t.me) + creatures(t.foe), 0);
        t = cast(CardPower.What.DESTROY_CREATURE, 1);
        is("destruir: solo la del rival", creatures(t.me) * 10 + creatures(t.foe), 10);
        t = cast(CardPower.What.EXILE_NONLAND, 1);
        is("exiliar lo que no sea tierra: algo del rival", t.foe.getCardsIn(ZoneType.Exile).size(), 1);
        t = cast(CardPower.What.TOKEN, 3);
        is("tres fichas", creatures(t.me), 4);
        t = cast(CardPower.What.DISCARD, 2);
        is("el rival descarta 2", t.foe.getCardsIn(ZoneType.Hand).size(), 1);
        t = cast(CardPower.What.MILL, 4);
        is("el rival muele 4", t.foe.getCardsIn(ZoneType.Library).size(), 2);
        t = cast(CardPower.What.LAND, 1);
        is("una tierra de la biblioteca a la mesa", t.me.getCardsIn(ZoneType.Library).size(), 5);
        t = cast(CardPower.What.REANIMATE, 1);
        is("una criatura del cementerio a la mesa", creatures(t.me), 2);
        t = cast(CardPower.What.WEAKEN, 2);
        is("-2/-2 mata al oso del rival", creatures(t.foe), 0);

        final CustomCard lord = make("Enchantment", power(CardPower.When.ALWAYS, CardPower.What.BUFF_YOURS, 3));
        t = new Table();
        t.put(lord);
        is("+3/+3 a las tuyas y no a las suyas", t.me.getCreaturesInPlay().get(0).getNetPower() * 10
                + t.foe.getCreaturesInPlay().get(0).getNetPower(), 52);
        final CustomCard grows = make("Creature", power(CardPower.When.ENTERS, CardPower.What.COUNTER_SELF, 2));
        t = new Table();
        is("dos contadores al entrar", t.use(grows).getCounters(CounterEnumType.P1P1), 2);

        // Dos efectos en un conjuro: los dos, uno detras de otro.
        t = new Table();
        t.use(make("Sorcery", power(CardPower.When.CAST, CardPower.What.DAMAGE_OPPONENTS, 2),
                power(CardPower.When.CAST, CardPower.What.GAIN, 2), power(CardPower.When.CAST, CardPower.What.DRAW, 1)));
        is("un conjuro con tres efectos los hace los tres",
                t.foe.getLife() * 10000 + t.me.getLife() * 100 + t.me.getCardsIn(ZoneType.Hand).size(), 182205);
    }

    private static Table cast(final CardPower.What what, final int n) {
        final Table t = new Table();
        t.use(make("Sorcery", power(CardPower.When.CAST, what, n)));
        return t;
    }

    private static int creatures(final Player p) {
        return p.getCreaturesInPlay().size();
    }

    // ------------------------------------------------- las mal escritas

    private static void badOnes() {
        System.out.println("\n  Las mal escritas no se guardan, y dicen por que:");
        final String ok = "Name:Mala\nManaCost:1 R\nTypes:Creature Goblin\nPT:1/1\n";
        final Map<String, String> bad = new TreeMap<>();
        bad.put(ok + "Cuando entre, roba dos cartas", "line");
        bad.put(ok + "K:Volar", "keyword");
        bad.put(ok.replace("1 R", "uno rojo"), "cost");
        bad.put(ok.replace("1/1", "uno/uno"), "pt");
        bad.put(ok.replace("PT:1/1\n", ""), "ptMissing");
        bad.put(ok.replace("Creature Goblin", "Criatura"), "types");
        bad.put(ok + "ALTERNATE", "twoFaces");
        bad.put(ok + "T:Mode$ Attacks | ValidCard$ Card.Self | Execute$ TrigX | TriggerDescription$ x", "svar");
        bad.put(ok + "A:AB$ Draw | Cost$ T | NumCrds$ 2 | SpellDescription$ x", "param");
        bad.put(ok + "A:AB$ Robar | Cost$ T | SpellDescription$ x", "engine");
        bad.put(ok + "T:Mode$ Atacar | ValidCard$ Card.Self | Execute$ TrigX | TriggerDescription$ x\nSVar:TrigX:DB$ Draw", "engine");
        for (final Map.Entry<String, String> e : bad.entrySet()) {
            final CustomCard c = CustomCard.parse(e.getKey());
            final List<CardDoctor.Problem> p = CardDoctor.check(c);
            check(e.getValue() + " " + p, !CardDoctor.canSave(p) && p.stream().anyMatch(x -> x.key.equals(e.getValue())
                    && !x.text().startsWith("custom.")));
        }
        check("y la buena si", CardDoctor.check(CustomCard.parse(ok)).isEmpty());
        final List<CardDoctor.Problem> odd = CardDoctor.check(CustomCard.parse(ok.replace("Goblin", "Unicornio")));
        check("un tipo inventado solo avisa " + odd, odd.size() == 1 && CardDoctor.canSave(odd));
        check("un conjuro vacio, no", !CardDoctor.canSave(CardDoctor.check(make("Sorcery"))));
    }

    /** Con cartas de verdad: el que revisa no puede quejarse de lo que esta bien. */
    private static void realOnes() throws java.io.IOException {
        int seen = 0;
        int i = 0;
        final Map<String, String> wrong = new TreeMap<>();
        final File zip = new File(forge.localinstance.properties.ForgeConstants.CARD_DATA_DIR);
        final List<File> all = new ArrayList<>();
        final File[] letters = zip.listFiles(File::isDirectory);
        for (final File l : letters == null ? new File[0] : letters) {
            final File[] f = l.listFiles((d, n) -> n.endsWith(".txt"));
            if (f != null) {
                all.addAll(List.of(f));
            }
        }
        for (final File f : all) {
            if (i++ % 23 != 0) {
                continue;
            }
            final String text = Files.readString(f.toPath());
            if (text.contains("AlternateMode") || text.contains("Variant:") || text.contains("MeldPair")
                    || text.contains("Draft:") || text.contains("HandLifeModifier") || text.contains("Lights:")) {
                continue;
            }
            seen++;
            final List<CardDoctor.Problem> p = CardDoctor.check(CustomCard.parse(text));
            if (!CardDoctor.canSave(p)) {
                wrong.put(f.getName(), p.toString());
            }
        }
        System.out.println();
        wrong.entrySet().stream().limit(25).forEach(e -> System.out.println("     " + e));
        check(seen + " cartas de verdad revisadas, " + wrong.size() + " rechazadas",
                all.isEmpty() || seen > 500 && wrong.size() * 200 <= seen);
    }

    private static void names() {
        System.out.println("\n  El nombre:");
        for (final String[] n : new String[][] {{"Lightning Bolt", "nameReal"}, {"lightning  bolt", "nameReal"},
                {"Relámpago", "es"}, {"Bonecrusher Giant", "nameReal"}, {"Stomp", "nameReal"}, {"", "nameEmpty"},
                {"Dos|barras", "nameChars"}, {"Un+mas", "nameChars"}, {"x".repeat(41), "nameLong"},
                {"A-Dragon", "nameChars"}, {"Dragón del autor", null}, {"O'Brien, the 2nd", null}, {"龍王の怒り", null}}) {
            final CardDoctor.Problem p = CustomCards.nameProblem(n[0], null);
            if (!"es".equals(n[1])) {
                check("\"" + n[0] + "\" -> " + p, n[1] == null ? p == null : p != null && p.key.equals(n[1]));
            }
        }
    }

    // ------------------------------------------------- la carpeta y el motor

    private static void files(final File dir) throws java.io.IOException {
        System.out.println("\n  La carpeta, los mazos y el motor:");
        final StaticData data = StaticData.instance();
        final int common = data.getCommonCards().getAllCards().size();
        final int unique = data.getCommonCards().getUniqueCards().size();
        final CustomCard c = make("Creature", power(CardPower.When.ENTERS, CardPower.What.DRAW, 1));
        c.name = "Dragón del autor";
        c.subtypes = "Dragon";
        c.keywords.add("Flying");
        check("se guarda", CardDoctor.canSave(CustomCards.save(c, null)));
        final CustomCards.Entry e = CustomCards.byName("Dragón del autor");
        check("y ya esta, sin reiniciar", e != null && CustomCards.isMine(e.paper()) && e.file.exists());
        check("no se puede repetir el nombre",
                !CardDoctor.canSave(CustomCards.save(make2("dragon de adri"), null)));

        final Deck deck = new Deck("Mazo de prueba");
        deck.getOrCreate(DeckSection.Commander).add(data.getCommonCards().getCard("Omnath, Locus of Mana"));
        deck.getMain().add(e.paper(), 1);
        deck.getMain().add(data.getCommonCards().getCard("Forest"), 98);
        check("en un mazo de Commander vale: " + DeckFormat.Commander.getDeckConformanceProblem(deck),
                DeckFormat.Commander.getDeckConformanceProblem(deck) == null);
        final Deck back = reload(deck);
        check("el mazo la recuerda al guardarlo", back.getMain().contains(e.paper()) && back.getMain().countAll() == 99);
        check("y se sabe que la lleva", CustomCards.inDeck(back) && !CustomCards.inDeck(CustomCards.without(back))
                && CustomCards.without(back).getMain().countAll() == 98 && back.getMain().countAll() == 99);
        final forge.neo.deck.DeckEditor editor = forge.neo.deck.DeckEditor.createNew(
                forge.neo.match.NeoFormat.COMMANDER, "otro");
        editor.add(e.paper(), 1);
        check("el editor la mete en el mazo y no aparte", editor.getDeck().getMain().contains(e.paper()));

        // Editarla: el mismo objeto con las reglas nuevas, tambien en el mazo abierto.
        final CustomCard changed = e.card.copy();
        changed.power = "7";
        changed.toughness = "7";
        check("se edita", CardDoctor.canSave(CustomCards.save(changed, e)));
        final CustomCards.Entry e2 = CustomCards.byName("Dragón del autor");
        check("y el mazo abierto ve la nueva", e2.paper() == e.paper() && e2.file.equals(e.file)
                && back.getMain().get(back.getMain().countAll()).getRules() != null
                && e.paper().getRules().getIntPower() == 7 && CustomCards.all().size() == 1);

        // En ningun sorteo.
        check("no toca las cartas del juego", data.getCommonCards().getAllCards().size() == common
                && data.getCommonCards().getUniqueCards().size() == unique
                && data.getCommonCards().getCard("Dragón del autor") == null);

        // Una rota, y una con el nombre de una de verdad puesta a mano en la carpeta.
        Files.writeString(new File(dir, "a_rota.txt").toPath(), "Name:Rota\nTypes:Creature\nesto no es nada");
        Files.writeString(new File(dir, "b_basura.txt").toPath(), "\u0000\u0001 hola");
        Files.writeString(new File(dir, "c_rayo.txt").toPath(),
                "Name:Lightning Bolt\nManaCost:R\nTypes:Creature Goblin\nPT:9/9\nOracle:");
        CustomCards.atStartup();
        final CustomCards.Entry again = CustomCards.byName("Dragón del autor");
        check("una rota no se lleva a las demas", again != null && again.paper() != null
                && CustomCards.byName("Rota") != null && CustomCards.byName("Rota").paper() == null);
        final List<String> told = CustomCards.takePending();
        check("y se avisa una vez " + told, told.size() == 3 && CustomCards.takePending().isEmpty());
        final PaperCard bolt = data.getCommonCards().getCard("Lightning Bolt");
        check("el Lightning Bolt de verdad sigue siendo el de verdad", bolt.getRules().getType().isInstant());
        final Deck two = new Deck("dos");
        two.getMain().add(bolt, 1);
        two.getMain().add(CustomCards.byName("Lightning Bolt").paper(), 1);
        final Deck twoBack = reload(two);
        int instants = 0;
        for (final Map.Entry<PaperCard, Integer> x : twoBack.getMain()) {
            instants += x.getKey().getRules().getType().isInstant() ? 1 : 0;
        }
        check("y en un mazo con las dos, cada una es la suya", twoBack.getMain().countAll() == 2 && instants == 1);

        // Borrarla: el mazo que la lleva no la pierde al guardarse.
        final Deck lost = new Deck("perdida");
        lost.getMain().add("Carta que ya no existe|USER", 2);
        final Deck lostBack = reload(lost);
        check("un mazo no pierde el nombre de una carta borrada " + lostBack.getMain(),
                lostBack.getMain().countAll() == 2 && lostBack.getMain().get(1).getName().equals("Carta que ya no existe"));
        check("se borra", CustomCards.delete(again) && !again.file.exists() && CustomCards.byName("Dragón del autor") == null);
    }

    /** Partir de una carta de Magic: la copia hace lo mismo y se puede guardar. */
    private static void fromReal() {
        System.out.println("\n  Partir de una carta que existe:");
        final List<PaperCard> all = new ArrayList<>(StaticData.instance().getCommonCards().getUniqueCards());
        all.sort(java.util.Comparator.comparing(PaperCard::getName));
        final List<String> bad = new ArrayList<>();
        int unread = 0;
        int refused = 0;
        int buttons = 0;
        int hand = 0;
        for (int i = 0; i < all.size(); i += 23) {
            final PaperCard real = all.get(i);
            final String script = CustomCards.realScript(real);
            if (script == null) {
                unread++;
                continue;
            }
            final CustomCard c = CustomCard.fromReal(script);
            if (c == null) {
                refused++;
                // Las de una cara que cambian segun la version (casi todas, Un-sets) tampoco.
                if (!real.getRules().getSplitType().equals(forge.card.CardSplitType.None)
                        || script.contains("Variant:") || script.contains("AlternateMode")) {
                    continue;
                }
                bad.add(real.getName() + ": no se copia y es de una cara");
                continue;
            }
            c.rename("Copia de prueba");
            if (c.advanced == null) {
                buttons++;
            } else {
                hand++;
            }
            final forge.card.CardRules mine = forge.card.CardRules.fromScript(c.script());
            final forge.card.CardRules his = real.getRules();
            if (!mine.getName().equals("Copia de prueba") || !mine.getType().toString().equals(his.getType().toString())
                    || !mine.getManaCost().toString().equals(his.getManaCost().toString())
                    || !String.valueOf(mine.getPower()).equals(String.valueOf(his.getPower()))
                    || !String.valueOf(mine.getToughness()).equals(String.valueOf(his.getToughness()))) {
                bad.add(real.getName() + ": sale distinta");
            }
            if (c.advanced == null && c.keywords.size() != count(his.getMainPart().getKeywords())) {
                bad.add(real.getName() + ": con botones pierde algo");
            }
        }
        check("se leen todas (" + buttons + " con botones, " + hand + " a mano, " + refused + " de dos caras)",
                unread == 0 && buttons > 20 && hand > 500);
        check("y la copia es igual " + first(bad), bad.isEmpty());
        final CustomCard drake = CustomCard.fromReal(CustomCards.realScript(
                StaticData.instance().getCommonCards().getCard("Mulldrifter")));
        drake.rename("Pez de prueba");
        check("el texto dice su nombre nuevo", drake.rulesText().toString().contains("When Pez de prueba enters"));
        check("y se puede guardar " + CardDoctor.check(drake), CardDoctor.canSave(CardDoctor.check(drake)));
    }

    private static int count(final Iterable<String> it) {
        int n = 0;
        for (final String ignored : it) {
            n++;
        }
        return n;
    }

    /** Cambiarle el nombre cambia los mazos que la llevan. */
    private static void rename() throws java.io.IOException {
        System.out.println("\n  Cambiar el nombre:");
        CustomCards.save(make2("Primer nombre"), null);
        final CustomCards.Entry e = CustomCards.byName("Primer nombre");
        final Deck d = new Deck("neo-prueba-cartas");
        d.getOrCreate(DeckSection.Commander).add(StaticData.instance().getCommonCards().getCard("Omnath, Locus of Mana"));
        d.getMain().add(e.paper(), 1);
        final var store = forge.neo.match.NeoFormat.COMMANDER.storage();
        store.add(d);
        try {
            check("se sabe que mazos la llevan", CustomCards.decksWith(e.paper()).equals(List.of("neo-prueba-cartas")));
            final CustomCard c = e.card.copy();
            c.rename("Segundo nombre");
            check("se guarda con el nombre nuevo", CardDoctor.canSave(CustomCards.save(c, e)));
            final CustomCards.Entry now = CustomCards.byName("Segundo nombre");
            check("el viejo ya no esta, y el fichero (y su foto) es el mismo", CustomCards.byName("Primer nombre") == null
                    && now != null && now.file.equals(e.file));
            check("y el mazo lleva la nueva " + store.get("neo-prueba-cartas").getMain(),
                    now != null && store.get("neo-prueba-cartas").getMain().contains(now.paper())
                            && store.get("neo-prueba-cartas").getMain().countAll() == 1);
            CustomCards.delete(now);
        } finally {
            store.delete("neo-prueba-cartas");
        }
    }

    private static int mineIn(final Iterable<PaperCard> cards) {
        int n = 0;
        for (final PaperCard c : cards) {
            n += CustomCards.isMine(c) ? 1 : 0;
        }
        return n;
    }

    /** Las tuyas que habia antes y no despues (o al reves), por nombre, expansion y arte. */
    private static Map<String, Integer> lost(final Iterable<Map.Entry<PaperCard, Integer>> before,
            final Iterable<Map.Entry<PaperCard, Integer>> after) {
        final Map<String, Integer> out = new java.util.TreeMap<>();
        for (final Map.Entry<PaperCard, Integer> e : before) {
            if (CustomCards.EDITION.equals(e.getKey().getEdition())) {
                out.merge(key(e.getKey()), e.getValue(), Integer::sum);
            }
        }
        for (final Map.Entry<PaperCard, Integer> e : after) {
            if (CustomCards.EDITION.equals(e.getKey().getEdition())) {
                out.merge(key(e.getKey()), -e.getValue(), Integer::sum);
            }
        }
        out.values().removeIf(n -> n == 0);
        return out;
    }

    private static String key(final PaperCard c) {
        return c.getName() + "|" + c.getEdition() + "|" + c.getArtIndex() + (c.isFoil() ? "|foil" : "")
                + (CustomCards.isMine(c) ? "" : "|SUELTA");
    }

    /** En la Liga y en la Quest salen en los sobres, y al volver a abrirlas siguen ahi (TheCleaner, Discord, 30-12-2026). */
    private static void campaigns() throws java.io.IOException {
        System.out.println("\n  En la Liga y en la Quest:");
        CustomCards.save(make2("Prueba de campanya"), null);
        CustomEverywhere.set(true);
        final forge.neo.league.League l = forge.neo.league.League.create(
                forge.neo.ascent.AscentPool.sets(List.of("DOM")), false, null);
        try {
            int opened = 0;
            while (l.packs() > 0) {
                opened += mineIn(l.open(l.boosterSets().get(0), 1).cards());
            }
            final forge.deck.CardPool before = l.cards();
            final forge.neo.league.League again = forge.neo.league.League.byId(l.id());
            final Map<String, Integer> lost = lost(before, again.cards());
            check("en los sobres de la Liga salen " + opened + ", y al reabrirla estan " + lost, opened > 0 && lost.isEmpty());
            final PaperCard mine = again.cards().toFlatList().stream().filter(CustomCards::isMine).findFirst().orElse(null);
            final Deck d = new Deck("Con una mia");
            if (mine != null) {
                d.getMain().add(mine, 1);
            }
            d.getMain().add("Mountain", "DOM", 59);
            final String problem = new forge.neo.league.LeagueDeckContext(again).conformanceProblem(d);
            check("y su mazo vale en la Liga (" + problem + ")", mine != null && problem == null);
        } finally {
            l.delete();
        }
        final String name = "NeoCartasMiasCheck";
        forge.neo.quest.NeoQuest.start(name, forge.neo.quest.NeoQuest.Modalidad.ESTANDAR,
                forge.neo.quest.NeoQuest.Dificultad.NORMAL,
                forge.neo.quest.NeoQuest.starterDecks(forge.neo.quest.NeoQuest.Modalidad.ESTANDAR).get(0));
        try {
            int opened = 0;
            for (int i = 0; i < 30; i++) {
                opened += mineIn(forge.neo.quest.NeoQuestShop.grantFree(
                        forge.item.BoosterPack.fromSet(StaticData.instance().getEditions().get("DOM"))).getCards());
            }
            // Y una de cada una, que en los sobres salen las que toca.
            final forge.deck.CardPool pool = new forge.deck.CardPool();
            CustomCards.forPacks().forEach(c -> pool.add(c, 1));
            forge.neo.quest.NeoQuest.engine().getCards().addAllCards(pool.toFlatList());
            opened += pool.countAll();
            final forge.deck.CardPool had = new forge.deck.CardPool();
            forge.neo.quest.NeoQuest.engine().getCards().getCardpool().forEach(e -> had.add(e.getKey(), e.getValue()));
            forge.neo.quest.NeoQuest.save();
            forge.neo.quest.NeoQuest.load(name);
            final Map<String, Integer> lost = lost(had, forge.neo.quest.NeoQuest.engine().getCards().getCardpool());
            check("ninguna se pierde al reabrir la Quest " + lost, lost.isEmpty());
            int kept = 0;
            for (final Map.Entry<PaperCard, Integer> e : forge.neo.quest.NeoQuest.engine().getCards().getCardpool()) {
                kept += CustomCards.isMine(e.getKey()) ? e.getValue() : 0;
            }
            check("en treinta sobres de la Quest salen " + opened + ", y al reabrirla quedan " + kept, opened > 0 && kept == opened);
        } finally {
            forge.neo.quest.NeoQuest.delete(name);
            CustomEverywhere.set(false);
        }
    }

    /** El ajuste de que salgan en todos lados: apagado, ni una; encendido, en lo que dice. */
    private static void everywhere() throws java.io.IOException {
        System.out.println("\n  Que salgan en todos lados:");
        check("viene apagado", !CustomEverywhere.isOn());
        for (final String colour : List.of("W", "U", "B", "R", "G")) {
            final CustomCard c = make2("Prueba " + colour);
            c.cost = "1 " + colour;
            CustomCards.save(c, null);
        }
        final forge.card.CardEdition set = StaticData.instance().getEditions().get("DOM");
        for (final boolean on : new boolean[] {false, true}) {
            CustomEverywhere.set(on);
            final String how = on ? "encendido, " : "apagado, ";
            final List<PaperCard> opened = forge.neo.draft.NeoSealed.openBoosters(set, 60);
            final int packs = mineIn(opened);
            check(how + "en 60 sobres salen " + packs, on ? packs >= 8 && packs <= 34 : packs == 0);
            int decks = 0;
            int size = 0;
            for (int i = 0; i < 6; i++) {
                final Deck d = CustomEverywhere.intoDeck(forge.neo.deck.GeneratedDecks.commanderDeck(true,
                        forge.game.GameType.Commander), DeckFormat.Commander);
                decks += mineIn(d.getMain().toFlatList());
                size += d.getAllCardsInASinglePool().countAll() == 100 ? 1 : 0;
                final String problem = DeckFormat.Commander.getDeckConformanceProblem(d);
                if (problem != null) {
                    check("el mazo del rival vale: " + problem, false);
                }
            }
            check(how + "en seis mazos de rival salen " + decks + ", y siguen teniendo 100 cartas",
                    size == 6 && (on ? decks > 0 && decks <= 18 : decks == 0));
            int drafted = 0;
            int first = 0;
            String code = null;
            for (int i = 0; i < 4; i++) {
                final forge.neo.draft.NeoDraft d = forge.neo.draft.NeoDraft.start(set);
                code = d.code();
                first = Math.max(first, d.currentPack().countAll());
                while (!d.isDone()) {
                    final List<PaperCard> now = d.currentPack().toFlatList();
                    drafted += mineIn(now);
                    d.pick(now.get(0));
                }
            }
            check(how + "en cuatro drafts enteros se ven " + drafted + " (codigo: " + code + ")",
                    first >= 14 && (on ? drafted > 0 && code == null : drafted == 0 && code != null));
        }
        CustomEverywhere.set(false);
    }

    /** Empezar una Quest o una Liga con una leyenda tuya, tambien con pocas expansiones (Discord, 31-12-2026). */
    private static void starters() throws java.io.IOException {
        System.out.println("\n  De comandante, al empezar:");
        final String name = "Prueba de leyenda";
        final CustomCard c = make2(name);
        c.legendary = true;
        c.cost = "1 W";
        CustomCards.save(c, null);
        CustomCards.save(make2("Prueba sin corona"), null);
        final forge.neo.ascent.AscentPool dom = forge.neo.ascent.AscentPool.sets(List.of("DOM"));
        final List<PaperCard> base = forge.neo.ascent.AscentSeedDeck.commanderPool(dom);
        check("apagado, la lista de siempre", CustomEverywhere.withCommanders(base) == base);
        CustomEverywhere.set(true);
        final String quest = "NeoLeyendaMiaCheck";
        forge.neo.league.League l = null;
        try {
            final List<PaperCard> offered = CustomEverywhere.withCommanders(base);
            final PaperCard mine = offered.get(0);
            check("encendido, la tuya delante y ninguna que no sea leyenda", mineIn(offered) == offered.size() - base.size()
                    && offered.stream().filter(CustomCards::isMine).allMatch(p -> p.getRules().canBeCommander())
                    && offered.stream().anyMatch(p -> p.getName().equals(name))
                    && offered.stream().noneMatch(p -> p.getName().equals("Prueba sin corona")));
            check("Ascenso sigue sin verla", mineIn(forge.neo.ascent.AscentSeedDeck.commanderPool(dom)) == 0);
            final PaperCard cmd = offered.stream().filter(p -> p.getName().equals(name)).findFirst().orElse(mine);
            for (final forge.neo.ascent.AscentPool pool : List.of(forge.neo.ascent.AscentPool.ALL, dom)) {
                forge.neo.quest.NeoQuest.start(quest, forge.neo.quest.NeoQuest.Modalidad.COMMANDER,
                        forge.neo.quest.NeoQuest.Dificultad.NORMAL, forge.neo.quest.NeoCommanderDuels.starter(cmd),
                        null, pool);
                forge.neo.quest.NeoQuest.save();
                forge.neo.quest.NeoQuest.load(quest);
                Deck d = null;
                for (final Deck x : forge.neo.quest.NeoQuest.engine().getMyDecks()) {
                    d = x;
                }
                check("la Quest empieza con ella (" + (pool.isAll() ? "todas" : "solo Dominaria") + "): " + about(d),
                        d != null && d.getCommanders().size() == 1 && d.getCommanders().get(0).getName().equals(name)
                                && DeckFormat.Commander.getDeckConformanceProblem(d) == null);
                forge.neo.quest.NeoQuest.delete(quest);
            }
            l = forge.neo.league.League.create(dom, false, cmd);
            final forge.neo.league.League again = l == null ? null : forge.neo.league.League.byId(l.id());
            final Deck d = again == null ? null : again.deck();
            check("y la Liga, tambien al reabrirla: " + about(d) + " " + (again == null ? "" : again.deckProblem()),
                    d != null && d.getCommanders().size() == 1 && d.getCommanders().get(0).getName().equals(name)
                            && again.deckProblem() == null && again.cards().countByName(name) == 1);
        } finally {
            CustomEverywhere.set(false);
            if (l != null) {
                l.delete();
            }
        }
    }

    private static String about(final Deck d) {
        return d == null ? "sin mazo" : d.getCommanders() + ", " + d.getAllCardsInASinglePool().countAll() + " cartas";
    }

    private static CustomCard make2(final String name) {
        final CustomCard c = make("Creature");
        c.name = name;
        return c;
    }

    private static Deck reload(final Deck deck) throws java.io.IOException {
        final File f = File.createTempFile("neo-mazo", ".dck");
        try {
            DeckSerializer.writeDeck(deck, f);
            return DeckSerializer.fromFile(f);
        } finally {
            f.delete();
        }
    }

    private static String first(final List<String> bad) {
        return bad.isEmpty() ? "" : bad.size() + " mal: " + bad.subList(0, Math.min(8, bad.size()));
    }

    /** En el editor de mazos se busca, se pone y se guarda como cualquier otra. */
    private static void inEditor() {
        final PaperCard mine = CustomCards.cards().get(0);
        for (final var f : List.of(forge.neo.match.NeoFormat.COMMANDER, forge.neo.match.NeoFormat.ESTANDAR)) {
            final var ed = forge.neo.deck.DeckEditor.createNew(f, "neo-prueba-editor");
            final List<PaperCard> hits = ed.search(mine.getName(), false, null, 50);
            check(f + ": sale en el catalogo al buscar " + mine.getName(), hits.contains(mine));
            ed.add(mine, 1);
            ed.save();
            try {
                final Deck saved = f.storage().get("neo-prueba-editor");
                check(f + ": y se guarda en el mazo", saved != null && saved.getMain().contains(mine));
            } finally {
                f.storage().delete("neo-prueba-editor");
            }
        }
    }

    /** La IA de una sala en red nunca se sienta con un mazo que lleve cartas creadas. */
    private static void roomRivals() {
        final forge.neo.match.NeoFormat brawl = forge.neo.match.NeoFormat.BRAWL;
        final Deck mine = new Deck("neo-prueba-sala");
        mine.getMain().add(CustomCards.cards().get(0), 1);
        brawl.storage().add(mine);
        try {
            check("el mazo de prueba esta entre los de Brawl", brawl.decks().stream().anyMatch(CustomCards::inDeck));
            boolean leaked = false;
            for (int i = 0; i < 4; i++) {
                final Deck d = forge.neo.net.NeoLobby.randomAiDeck(brawl);
                leaked |= d == null || CustomCards.inDeck(d);
            }
            check("la IA de una sala no juega con tus cartas creadas", !leaked);
        } finally {
            brawl.storage().delete(mine.getName());
        }
    }

    /** La linea de tipo de una escrita a mano: con los textos de los botones, y tal cual si no los hay. */
    private static void handTypes() {
        final String[][] lines = {
            {"Creature Elemental", forge.neo.NeoText.get("custom.kind.Creature") + " \u2014 Elemental"},
            {"Legendary Artifact Creature Golem", forge.neo.NeoText.get("custom.legend.artifactCreature") + " \u2014 Golem"},
            {"Instant", forge.neo.NeoText.get("custom.kind.Instant")},
            {"Legendary Planeswalker Jace", "Legendary Planeswalker \u2014 Jace"},
            {"Basic Land Forest", "Basic Land \u2014 Forest"},
        };
        for (final String[] l : lines) {
            final CustomCard c = new CustomCard();
            c.advanced = "ManaCost:1\nTypes:" + l[0];
            final String got = CardForm.typeLine(c);
            check("tipo a mano: " + l[0] + " -> " + got, got.equals(l[1]));
        }
    }

    /** Que trozo de la foto se ve ({@link CardPicture}). */
    private static void picture() {
        System.out.println("\n  La foto:");
        final CustomCard c = make("Creature");
        // Una de pie y otra tumbada: sin tocar nada, lo mismo que en la 1.0.85.
        final int[][] sizes = {{800, 1200}, {1200, 500}, {580, 416}, {300, 300}};
        for (final int[] z : sizes) {
            final double k = Math.max(580.0 / z[0], 416.0 / z[1]);
            final double[] old = {(z[0] - 580 / k) / 2, (z[1] - 416 / k) * 0.3, 580 / k, 416 / k};
            check("sin tocar nada, una de " + z[0] + "x" + z[1] + " se recorta como siempre",
                    same(CardPicture.region(c, z[0], z[1]), old));
        }
        final String untouched = c.toFile();
        check("y el fichero no cambia", !untouched.contains("crop="));
        // Bajar la foto ensenya lo de arriba: la luna de hugorocha8618.
        CardPicture.drag(c, 800, 1200, 0, 5);
        check("arrastrada hasta abajo, se ve desde el borde de arriba", CardPicture.region(c, 800, 1200)[1] == 0);
        CardPicture.drag(c, 800, 1200, 0.3, 0);
        check("por los lados cabe justa: no se mueve", CardPicture.region(c, 800, 1200)[0] == 0 && c.pictureX == 0.5);
        final double[] a = CardPicture.region(c, 800, 1200);
        CardPicture.zoom(c, 800, 1200, 2);
        final double[] b = CardPicture.region(c, 800, 1200);
        check("acercarla no mueve el centro", Math.abs(a[0] + a[2] / 2 - b[0] - b[2] / 2) < 0.01
                && Math.abs(a[1] + a[3] / 2 - b[1] - b[3] / 2) < 0.01 && Math.abs(b[2] * 2 - a[2]) < 0.01);
        CardPicture.drag(c, 800, 1200, -0.25, 0);
        check("y ya se puede mover de lado", Math.abs(CardPicture.region(c, 800, 1200)[0] - b[0] - b[2] / 4) < 0.01);
        final double[] tall = CardPicture.slot(c, 800, 1200, 0.9);
        final double[] mine = CardPicture.region(c, 800, 1200);
        check("en un hueco mas alto se ve todo el ancho elegido, y mas foto", Math.abs(tall[0] - mine[0]) < 0.01 && Math.abs(tall[2] - mine[2]) < 0.01
                && tall[3] > mine[3] && tall[1] <= mine[1] && tall[1] + tall[3] >= mine[1] + mine[3]);
        final java.util.Random r = new java.util.Random(5);
        boolean inside = true;
        for (int i = 0; i < 4000; i++) {
            final int[] z = sizes[r.nextInt(sizes.length)];
            if (r.nextInt(3) == 0) {
                CardPicture.zoom(c, z[0], z[1], r.nextDouble() * 6);
            } else {
                CardPicture.drag(c, z[0], z[1], r.nextGaussian(), r.nextGaussian());
            }
            c.wholePicture = r.nextBoolean();
            final double[] v = CardPicture.region(c, z[0], z[1]);
            final double[] s = CardPicture.slot(c, z[0], z[1], 0.6 + r.nextDouble() * 2);
            inside &= s[0] >= -0.001 && s[1] >= -0.001 && s[0] + s[2] <= z[0] + 0.001 && s[1] + s[3] <= z[1] + 0.001;
            inside &= same(CardPicture.slot(c, z[0], z[1], CardPicture.ratio(c)), v);
            inside &= v[0] >= -0.001 && v[1] >= -0.001 && v[0] + v[2] <= z[0] + 0.001 && v[1] + v[3] <= z[1] + 0.001
                    && Math.abs(v[2] / v[3] - CardPicture.ratio(c)) < 0.001;
        }
        check("se mueva como se mueva, nunca se sale de la foto ni se deforma", inside);
        c.wholePicture = false;
        CardPicture.reset(c);
        check("y vuelve a como estaba", c.toFile().equals(untouched));
        CardPicture.zoom(c, 800, 1200, 1.7);
        CardPicture.drag(c, 800, 1200, 0.2, -0.1);
        for (final CustomCard x : List.of(c, c.toAdvanced())) {
            final CustomCard back = CustomCard.parse(x.toFile());
            check("se guarda con la carta, " + (x == c ? "con botones" : "a mano"), back.toFile().equals(x.toFile())
                    && Math.abs(back.pictureX - c.pictureX) < 0.001 && Math.abs(back.pictureZoom - 1.7) < 0.001
                    && (back.advanced != null) == (x != c) && CardDoctor.canSave(CardDoctor.check(back)));
        }
        final CustomCard broken = CustomCard.parse(c.toFile().replaceAll("crop=.*", "crop=ninguno"));
        check("estropeada por fuera, sale como siempre", !CardPicture.isMoved(broken) && broken.advanced == null);
    }

    private static boolean same(final double[] a, final double[] b) {
        for (int i = 0; i < a.length; i++) {
            if (Math.abs(a[i] - b[i]) > 0.01) {
                return false;
            }
        }
        return true;
    }

    /** La ayuda de escribir a mano ({@link CardGuide}): lo que ensenya tiene que funcionar. */
    private static void guide() throws java.io.IOException {
        System.out.println("\n  La ayuda de escribir a mano:");
        final CustomCard all = blank();
        for (final CardGuide.Example e : CardGuide.EXAMPLES) {
            final CustomCard c = blank();
            CardGuide.add(c, e);
            check("«" + e.text() + "» " + CardDoctor.check(c), CardDoctor.check(c).isEmpty() && CardGuide.has(c, e)
                    && c.rulesText().equals(List.of(e.text())) && !e.text().startsWith("custom.")
                    && !e.lines().toString().contains("TEXT"));
            CardGuide.add(all, e);
        }
        final String once = all.advanced;
        CardGuide.EXAMPLES.forEach(e -> CardGuide.add(all, e));
        check("todos juntos en una carta valen, y dos veces el mismo no " + CardDoctor.check(all),
                CardDoctor.check(all).isEmpty() && all.advanced.equals(once)
                        && all.rulesText().size() == CardGuide.EXAMPLES.size());
        final CustomCard mine = blank();
        CardForm.setHandText(mine, "ManaCost:1 G\nTypes:Creature Elf\nPT:1/1\nK:Flying\nOracle:Flying\n");
        CardGuide.add(mine, CardGuide.EXAMPLES.get(0));
        check("lo que ya estaba escrito se queda", mine.advanced.startsWith("Name:Prueba a mano\nManaCost:1 G\nTypes:Creature Elf\n"
                + "PT:1/1\nK:Flying\nT:") && mine.rulesText().size() == 2 && mine.rulesText().get(0).equals("Flying"));
        final StringBuilder script = new StringBuilder("Name:Prueba a mano\n");
        CardGuide.BASICS.forEach(l -> script.append(l.code).append('\n'));
        check("las lineas basicas hacen una carta " + CardDoctor.check(CustomCard.parse(script.toString())),
                CardDoctor.check(CustomCard.parse(script.toString())).isEmpty());

        // Y hacen lo que dicen.
        Table t = new Table();
        t.use(with("drain"));
        is("el rival pierde 1 y tu ganas 1", t.foe.getLife() * 100 + t.me.getLife(), 1921);
        t = new Table();
        t.use(with("spells"));
        is("roba una", t.me.getCardsIn(ZoneType.Hand).size(), 4);
        t = new Table();
        is("crece con las otras tuyas", t.put(with("grow")).getNetPower(), 3);
        t = new Table();
        t.put(with("weaken"));
        is("las del rival, -1/-1", t.foe.getCreaturesInPlay().get(0).getNetPower() * 10
                + t.me.getCreaturesInPlay().get(0).getNetPower(), 12);
        t = new Table();
        t.use(with("mana"));
        is("dos manas", t.me.getManaPool().totalMana(), 2);

        // En cada idioma, lo de detras de los dos puntos es lo que hace: sin ellos se repetiria el coste.
        final List<String> bad = new ArrayList<>();
        for (final String l : List.of("ar-MA", "de-DE", "en-US", "es-ES", "fr-FR", "it-IT", "ja-JP", "ko-KR", "pt-BR",
                "ru-RU", "zh-CN")) {
            final java.util.Properties p = new java.util.Properties();
            try (java.io.Reader in = new java.io.InputStreamReader(CustomCardCheck.class.getResourceAsStream(
                    "/forge/neo/lang/neo-" + l + ".properties"), java.nio.charset.StandardCharsets.UTF_8)) {
                p.load(in);
            }
            for (final String k : List.of("sacrifice", "mana")) {
                final String s = p.getProperty("custom.guide.ex." + k, "");
                if (!s.matches("[^:\uFF1A]+[:\uFF1A]\\s*[^:\uFF1A]+")) {
                    bad.add(l + " " + k);
                }
            }
            for (final CardGuide.Example e : CardGuide.EXAMPLES) {
                if (p.getProperty("custom.guide.ex." + e.key, "|").contains("|")) {
                    bad.add(l + " " + e.key);
                }
            }
            if (!p.getProperty("custom.guide.oracle", "").contains("\\n")) {
                bad.add(l + " oracle");
            }
        }
        check("los ejemplos estan bien en los once idiomas " + bad, bad.isEmpty());
    }

    private static CustomCard blank() {
        return CustomCard.parse("Name:Prueba a mano\nManaCost:2 B G\nTypes:Creature Elf\nPT:2/2\n");
    }

    private static CustomCard with(final String example) {
        final CustomCard c = blank();
        CardGuide.EXAMPLES.stream().filter(e -> e.key.equals(example)).forEach(e -> CardGuide.add(c, e));
        return c;
    }

    /** Las fotos de movil van tumbadas y dicen en su cabecera (EXIF) cuanto hay que girarlas. */
    private static CardFrame.Pixels paper(final int ink, final double[]... holes) {
        return (x, y) -> {
            for (final double[] h : holes) {
                if (x >= h[0] && y >= h[1] && x < h[0] + h[2] && y < h[1] + h[3]) {
                    return 0;
                }
            }
            return ink;
        };
    }

    /** Los marcos (hugorocha8618, Discord, 31-12-2026). */
    private static void frames() {
        System.out.println("\n  Los marcos:");
        final CustomCard c = make("Creature", power(CardPower.When.ENTERS, CardPower.What.DAMAGE_ALL, 2));
        final String before = c.toFile();
        check("sin tocarlo, ni una letra de mas en el fichero", !before.contains("frame"));
        check("y el hueco de siempre", same(CardFrame.hole(c), new double[] {46, 102, 580, 416})
                && CardPicture.ratio(c) == CardPicture.ART_RATIO);
        for (final String f : CardFrame.OURS) {
            CardFrame.use(c, f);
            final CustomCard back = CustomCard.parse(c.toFile());
            check("\"" + f + "\" va y vuelve", back.frame.equals(f) && back.toFile().equals(c.toFile())
                    && c.copy().frame.equals(f) && same(CardFrame.hole(back), CardFrame.hole(c)));
            final CustomCard hand = back.toAdvanced();
            final CustomCard handBack = CustomCard.parse(hand.toFile());
            check("y escrita a mano tambien", hand.frame.equals(f) && handBack.advanced != null && handBack.frame.equals(f));
            final double[] h = CardFrame.hole(c);
            final double[] v = CardPicture.region(c, 800, 1200);
            check("la foto no se deforma", Math.abs(v[2] / v[3] - h[2] / h[3]) < 0.001);
            // "Solo el arte" recorta de la carta entera este trozo: no puede pillar marco.
            check("y llena lo que se recorta en la mesa", h[0] <= 672 * 0.072 && h[1] <= 936 * 0.16
                    && h[0] + h[2] >= 672 * 0.93 && h[1] + h[3] >= 936 * 0.552);
        }
        CardFrame.use(c, CardFrame.STANDARD);
        check("y de vuelta al de siempre, el mismo fichero que al principio", c.toFile().equals(before));
        check("un marco de una version posterior: el de siempre", CustomCard.parse(before.replace("# neo:kind=",
                "# neo:frame=hologram\n# neo:kind=")).frame.isEmpty());

        final double[] window = CardFrame.findHole(paper(0xFFEEEEEE, new double[] {60, 120, 552, 400},
                new double[] {0, 0, 20, 20}));
        check("el hueco de un marco cargado se encuentra solo, sin contar las esquinas " + java.util.Arrays.toString(window),
                window != null && Math.abs(window[0] - 60) <= 8 && Math.abs(window[1] - 120) <= 8
                        && Math.abs(window[2] - 552) <= 16 && Math.abs(window[3] - 400) <= 16);
        check("sin hueco, donde siempre", CardFrame.findHole(paper(0xFF222222)) == null);
        CardFrame.useOwn(c, paper(0xFFEEEEEE, new double[] {60, 120, 552, 400}));
        final CustomCard own = CustomCard.parse(c.toFile());
        check("el cargado va y vuelve con su hueco", own.frame.equals(CardFrame.OWN)
                && same(CardFrame.hole(own), CardFrame.hole(c)) && own.toFile().equals(c.toFile()));
        check("con un hueco estropeado en el fichero, el de siempre", same(CardFrame.hole(CustomCard.parse(
                c.toFile().replaceAll("frame=own .*", "frame=own 1 2 3 -4"))), new double[] {46, 102, 580, 416}));
        check("sin su fichero se dibuja con el de siempre", CardFrame.drawable(own, false).frame.isEmpty()
                && own.frame.equals(CardFrame.OWN) && CardFrame.drawable(own, true) == own);
        check("sobre papel claro, tinta oscura; sobre oscuro, clara", CardFrame.inkOn(paper(0xFFEEEEEE), new double[] {40, 40, 500, 40}) == 0xFF14171C
                && CardFrame.inkOn(paper(0xFF202020), new double[] {40, 40, 500, 40}) == 0xFFF3F1EA);
        check("y si no se leeria, una placa", CardFrame.inkOn((x, y) -> (x / 8 + y / 8) % 2 == 0 ? 0xFFFFFFFF : 0xFF000000,
                new double[] {40, 40, 500, 40}) == 0 && CardFrame.inkOn(paper(0), new double[] {40, 40, 500, 40}) == 0);

        // Deshacer el marco es un paso suyo, tambien en una escrita a mano.
        final CustomCard typed = make("Creature").toAdvanced();
        final CardHistory h = new CardHistory();
        h.start(typed);
        CardPicture.drag(typed, 800, 1200, 0, 5);
        h.changed(typed);
        CardFrame.use(typed, CardFrame.DARK);
        h.changed(typed);
        final CustomCard one = h.undo();
        check("deshacer quita el marco y deja la foto donde estaba", one.frame.isEmpty() && one.pictureY == typed.pictureY);

        // Todo lo escrito cabe en la carta, con cualquier marco y en los alfabetos raros.
        final CustomCard full = make("Creature", power(CardPower.When.ENTERS, CardPower.What.DAMAGE_ALL, 2),
                power(CardPower.When.DIES, CardPower.What.DRAW, 3), power(CardPower.When.PAY, CardPower.What.PUMP_SELF, 1));
        full.keywords.addAll(CardPower.KEYWORDS);
        full.name = "The Extremely Long Name of a Creature That Never Ends";
        final String chinese = "当此生物进战场时，它对每个生物各造成两点伤害。然后你抓三张牌，再弃掉一张牌，直到回合结束。";
        final List<String> texts = List.of("", "Name:Prueba china\nManaCost:2 W U\nTypes:Creature\nPT:1/1\nOracle:" + chinese.repeat(4),
                "Name:Prueba arabe\nManaCost:2 W U\nTypes:Creature\nPT:1/1\nOracle:" + "عندما تدخل هذه البطاقة ساحة المعركة {T} اسحب 3 بطاقات. ".repeat(6));
        for (final String f : List.of(CardFrame.OLD, CardFrame.MODERN, CardFrame.FULL, CardFrame.DARK, CardFrame.OWN)) {
            int written = 0;
            for (final String t : texts) {
                final CustomCard x = full.copy();
                if (!t.isEmpty()) {
                    x.advanced = t;
                }
                if (f.equals(CardFrame.OWN)) {
                    CardFrame.useOwn(x, paper(0xFFEEEEEE, new double[] {60, 120, 552, 400}));
                } else {
                    CardFrame.use(x, f);
                }
                final Ruler r = new Ruler();
                CardFrame.paint(x, r);
                written += r.texts;
                check((f + ": nada se sale de la carta " + (t.isEmpty() ? "" : t.substring(5, 18))).trim() + " " + r.bad, r.bad.isEmpty());
            }
            check(f + ": y se ha escrito", written > 20);
        }

        // El fichero del marco va con su carta: al cambiarle el nombre y al borrarla.
        try {
            final CustomCard saved = make("Creature");
            saved.name = "Marco Guardado";
            CardFrame.use(saved, CardFrame.OLD);
            CustomCards.save(saved, null);
            final CustomCards.Entry e = CustomCards.byName("Marco Guardado");
            java.nio.file.Files.write(CustomCards.frameFile(e).toPath(), new byte[] {1});
            saved.name = "Marco Renombrado";
            CustomCards.save(saved, e);
            final CustomCards.Entry now = CustomCards.byName("Marco Renombrado");
            check("al renombrarla, su marco sigue", now != null && now.card.frame.equals(CardFrame.OLD)
                    && CustomCards.frameFile(now).isFile());
            CustomCards.delete(now);
            check("y al borrarla, se borra", !CustomCards.frameFile(now).exists());
        } catch (final java.io.IOException x) {
            check("guardar con marco: " + x, false);
        }
    }

    /** Un pincel que no pinta: mide y apunta lo que se sale. */
    private static final class Ruler implements CardFrame.Brush {
        private final List<String> bad = new java.util.ArrayList<>();
        private int texts;

        private void in(final String what, final double x, final double y, final double w, final double h) {
            if (!(x >= -8 && y >= -8 && x + w <= CardFrame.W + 8 && y + h <= CardFrame.H + 8)) {
                bad.add(String.format(Locale.ROOT, "%s %.0f,%.0f %.0fx%.0f", what, x, y, w, h));
            }
        }

        @Override public void clip(final double x, final double y, final double w, final double h, final double r) {
        }

        @Override public void fill(final double x, final double y, final double w, final double h, final double r,
                                   final int from, final int to, final boolean sideways) {
            in("relleno", x, y, w, h);
        }

        @Override public void outline(final double x, final double y, final double w, final double h, final double r,
                                      final double thick, final int argb) {
            in("filo", x, y, w, h);
        }

        @Override public double width(final String text, final double size, final boolean bold) {
            double w = 0;
            for (final char c : text.toCharArray()) {
                w += size * (c >= 0x2E80 && c < 0xFFF0 ? 1 : bold ? 0.6 : 0.54);
            }
            return w;
        }

        @Override public void text(final String text, final double x, final double baseline, final double size,
                                   final boolean bold, final int argb) {
            texts++;
            in("texto \"" + text + "\"", x, baseline - size, width(text, size, bold), size);
        }

        @Override public void symbol(final forge.neo.card.ManaSymbols.Cell cell, final double x, final double y, final double size) {
            in("simbolo", x, y, size, size);
        }

        @Override public void icon(final String svg, final double cx, final double cy, final double size, final int argb) {
            in("dibujo", cx - size / 2, cy - size / 2, size, size);
        }

        @Override public double[] picture() {
            return null;
        }

        @Override public void picture(final double[] from, final double[] to) {
        }

        @Override public void frame() {
        }

        @Override public CardFrame.Pixels pixels() {
            return null;
        }
    }

    private static void photos() {
        // El principio de un JPEG de verdad, con el giro en el byte PHOTO_TURN.
        final int[][] turns = {{1, 0}, {3, 180}, {6, 90}, {8, 270}, {0, 0}, {99, 0}};
        for (final int[] t : turns) {
            final byte[] b = java.util.HexFormat.of().parseHex(PHOTO);
            b[PHOTO_TURN] = (byte) t[0];
            is("una foto con el giro " + t[0] + " se gira " + t[1], PhotoTurn.degrees(b), t[1]);
        }
        is("un PNG no se gira", PhotoTurn.degrees(java.util.HexFormat.of().parseHex("89504e470d0a1a0a0000000d49484452")), 0);
        final byte[] cut = java.util.Arrays.copyOf(java.util.HexFormat.of().parseHex(PHOTO), 26);
        is("una foto cortada no se gira ni revienta", PhotoTurn.degrees(cut), 0);
        is("un fichero vacio tampoco", PhotoTurn.degrees(new byte[0]), 0);
    }

    private static void is(final String what, final int got, final int want) {
        check(what + (got == want ? "" : " (sale " + got + ", tenia que ser " + want + ")"), got == want);
    }

    private static void check(final String what, final boolean ok) {
        if (ok) {
            passed++;
        } else {
            failed++;
        }
        System.out.println((ok ? "   [ok]  " : "   [MAL] ") + what);
    }
}
