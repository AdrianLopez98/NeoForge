package forge.neo.horde;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;

import forge.card.CardRules;
import forge.deck.Deck;
import forge.deck.DeckSection;
import forge.game.card.Card;
import forge.game.zone.ZoneType;
import forge.item.PaperCard;
import forge.localinstance.properties.ForgePreferences.FPref;
import forge.model.FModel;
import forge.neo.match.NeoFormat;
import forge.neo.match.NeoGame;
import forge.neo.match.NeoMatchUI;

/**
 * <b>La Horda, jugada</b> ({@code run.cmd hordecheck}).
 *
 * <p>Las listas (que existan las cartas y sumen 100), que nuestras cartas no se
 * cuelen en la base comun, cada regla de una en una sobre partidas preparadas, y
 * una partida entera por horda mirando que se cumplan de principio a fin.
 *
 * <p>{@code -Dneo.horde.measure=N} no comprueba nada: juega N partidas de cada
 * horda y nivel y dice cuantas gana el superviviente. De ahi salen las
 * dificultades que se ensenyan.
 */
public final class HordeCheck {

    private static int passed;
    private static int failed;

    private HordeCheck() {
    }

    private static void check(final boolean ok, final String what) {
        if (ok) {
            passed++;
            System.out.println("  [OK ] " + what);
        } else {
            failed++;
            System.out.println("  [MAL] " + what);
        }
    }

    public static void run() {
        if (Integer.getInteger("neo.horde.streaks", 0) > 0) {
            streaks(Integer.getInteger("neo.horde.streaks"));
            return;
        }
        final String show = System.getProperty("neo.horde.list");
        if (show != null) {
            // -Dneo.horde.list=elves,rats: que cartas les tocan, para mirarlas a ojo.
            for (final String id : show.split(",")) {
                System.out.println("  [lista] " + id + ": " + Horde.byId(id).rolled(new Random()).getCards());
            }
            return;
        }
        passed = 0;
        failed = 0;
        FModel.getPreferences().setPref(FPref.MATCH_AI_TIMEOUT, "2");
        final int measure = Integer.getInteger("neo.horde.measure", 0);
        if (measure > 0) {
            measure(measure);
            return;
        }
        final int again = Integer.getInteger("neo.horde.alliesCheck", 0);
        if (again > 0) {
            // Solo lo de los aliados, muchas veces: sus partidas son al azar.
            for (int i = 0; i < again; i++) {
                allies();
            }
            System.out.printf(Locale.ROOT, "%n  %d bien, %d mal%n", passed, failed);
            return;
        }
        lists();
        rules();
        startingLife();
        formats();
        stalemate();
        games();
        allies();
        table();
        System.out.printf(Locale.ROOT, "%n  %d bien, %d mal%n", passed, failed);
        if (failed > 0) {
            throw new IllegalStateException(failed + " comprobacion(es) de la Horda han fallado");
        }
    }

    private static HordeBattle battle(final Horde h, final HordeBattle.Level level, final HordeBattle.Size size,
                                      final NeoFormat format, final long seed) {
        return new HordeBattle(h, level, size, HordeBattle.Life.valueOf(System.getProperty("neo.horde.life", "FORTY")),
                format, "The Horde", new Random(seed));
    }

    /** Igual, con {@code allies} aliados que juegan mazos de fabrica de ese formato. */
    private static HordeBattle battle(final Horde h, final HordeBattle.Level level, final HordeBattle.Size size,
                                      final NeoFormat format, final long seed, final int allies) {
        final List<Deck> decks = survivors(format);
        if (decks.isEmpty()) {
            // Formatos sin mazos de fabrica (Estandar en las pruebas): uno hecho a mano.
            decks.add(handmade(format));
        }
        final List<Deck> chosen = new ArrayList<>();
        for (int j = 0; j < allies; j++) {
            chosen.add(decks.get((int) ((seed * 7 + j * 3 + 1) % decks.size())));
        }
        return new HordeBattle(h, level, size, HordeBattle.Life.valueOf(System.getProperty("neo.horde.life", "FORTY")),
                format, "The Horde", new Random(seed), chosen);
    }

    // ------------------------------------------------------------------

    private static void lists() {
        System.out.println("  Las listas");
        for (final Horde listed : Horde.everything()) {
            // Las de un tipo de criatura no tienen lista hasta que se juegan: se
            // miran varias, que cada una sale con cartas distintas.
            for (long seed = 0; seed < (listed.isRandom() ? 5 : 1); seed++) {
                list(listed.rolled(new Random(seed)), seed == 0);
            }
        }
        randomLists();
        faces();
    }

    /** Que las que se sortean cambien de una partida a otra, y con la misma semilla no. */
    private static void randomLists() {
        final List<String> bad = new ArrayList<>();
        for (final Horde h : Horde.tribes()) {
            final Map<String, Integer> a = h.rolled(new Random(1)).getCards();
            if (!a.equals(h.rolled(new Random(1)).getCards()) || a.equals(h.rolled(new Random(2)).getCards())
                    || !h.getCards().isEmpty() || a.size() < 20) {
                bad.add(h + " (" + a.size() + " cartas distintas)");
            }
        }
        check(bad.isEmpty(), "las " + Horde.tribes().size() + " por criatura cambian en cada partida" + (bad.isEmpty() ? "" : " " + bad));
        // Mold Demon (Discord): pide dos pantanos o se muere. Y que el filtro no se pase.
        final List<String> wrong = new ArrayList<>();
        for (final String n : new String[] {"Mold Demon", "Rathi Dragon", "Scythe Tiger", "Champion of Dusk",
                "Mire Triton", "Kor Skyfisher", "Vile Mutilator", "Traxos, Scourge Eternal"}) {
            if (fits(n)) {
                wrong.add(n + " entra");
            }
        }
        for (final String n : new String[] {"Llanowar Elves", "Vampire Nocturnus", "Shivan Dragon", "Serra Angel",
                "Grave Titan", "Gisela, Blade of Goldnight", "Typhoid Rats", "Goblin Chieftain", "Sheoldred, Whispering One"}) {
            if (!fits(n)) {
                wrong.add(n + " no entra");
            }
        }
        check(wrong.isEmpty(), "las que se mueren solas o le gastan la biblioteca no entran al azar" + (wrong.isEmpty() ? "" : " " + wrong));
        check(Horde.find("no-existe") == null && Horde.byId("no-existe") == Horde.all().get(0),
                "una horda que no existe se nota al buscarla");
        for (final Horde h : Horde.community()) {
            check(h.getAuthor() != null, h + " dice quien la hizo: " + h.getAuthor());
        }
    }

    private static boolean fits(final String name) {
        final PaperCard c = FModel.getMagicDb().getCommonCards().getCard(name);
        return HordeTribe.fits(c, c.getRules());
    }

    private static void list(final Horde h, final boolean say) {
        final List<String> bad = new ArrayList<>();
        for (final Map.Entry<String, Integer> e : h.getCards().entrySet()) {
            final PaperCard c = FModel.getMagicDb().getCommonCards().getCard(e.getKey());
            if (c == null) {
                bad.add("no existe " + e.getKey());
            } else if (c.getRules().getType().isLand()) {
                bad.add("es una tierra " + e.getKey());
            } else if (c.getRules().getOracleText().matches("(?is).*shuffles? (it|[^.]*graveyard)[^.]*librar.*")) {
                // Su biblioteca es su vida: una que se baraje (Vigor, Kozilek)
                // la cura, y si es la ultima la partida no acaba nunca.
                bad.add("vuelve a la biblioteca " + e.getKey());
            }
        }
        for (final String t : h.getTokens().keySet()) {
            if (FModel.getMagicDb().getAllTokens().getToken(t) == null) {
                bad.add("no existe la ficha " + t);
            }
        }
        if (h.size() != 100) {
            bad.add("suma " + h.size());
        }
        if (HordeBattle.face(h) == null) {
            bad.add("sin cara: " + h.getFace());
        }
        if (say || !bad.isEmpty()) {
            check(bad.isEmpty(), h + ": " + h.tokenCount() + " fichas y " + h.cardCount() + " cartas"
                    + (bad.isEmpty() ? "" : " " + bad));
        }
        for (final HordeBattle.Size s : HordeBattle.Size.values()) {
            final Deck d = battle(h, HordeBattle.Level.NORMAL, s, NeoFormat.COMMANDER, 7).getDeck();
            if (d.getMain().countAll() != s.cards) {
                check(false, h + " " + s + ": " + d.getMain().countAll() + " cartas");
            }
        }
    }

    private static void faces() {
        // Las de reglas, dibujadas por nosotros y con su texto: nunca el arte de
        // una carta de Magic, que traia escrito lo que hace ESA carta.
        final List<String> faces = new ArrayList<>();
        for (final PaperCard c : HordeBattle.rulesCards()) {
            final String key = c.getImageKey(false);
            final HordeFace f = HordeFace.of(key);
            if (f == null || "SIGIL".equals(f.motif) || (f.title() + f.type() + f.text()).contains("horde.")
                    || c.getRules().getOracleText().contains("horde.")) {
                faces.add(c.getName() + " (" + key + ")");
            }
        }
        check(faces.isEmpty(), "las cartas de reglas llevan su propia cara" + (faces.isEmpty() ? "" : ": " + faces));
        // Ni una de las nuestras en la base de cartas: si entraran, saldrian en
        // el constructor, en la Quest y en la enciclopedia.
        final List<String> leaked = new ArrayList<>();
        for (final Horde h : Horde.everything()) {
            for (final String name : HordeCards.tokenNames(h).keySet()) {
                if (FModel.getMagicDb().getCommonCards().contains(name)) {
                    leaked.add(name);
                }
            }
        }
        final PaperCard powerPlay = FModel.getMagicDb().getVariantCards().getCard(HordeCards.FIRST_TURN);
        final CardRules pp = powerPlay == null ? null : powerPlay.getRules();
        check(leaked.isEmpty() && !FModel.getMagicDb().getCommonCards().contains("The Horde")
                        && (pp == null || !pp.isCustom()),
                "nuestras cartas no estan en la base de cartas comun" + (leaked.isEmpty() ? "" : " " + leaked));
    }

    // ------------------------------------------------------------------
    //  Regla a regla
    // ------------------------------------------------------------------

    private static void rules() {
        System.out.println("  Regla a regla");
        final Horde zombies = Horde.byId("zombies");
        for (final HordeBattle.Level level : HordeBattle.Level.values()) {
            // Dos veces: quien empieza no puede depender de la moneda.
            for (int i = 0; i < 2; i++) {
                final HordeSim s = new HordeSim(battle(zombies, level, HordeBattle.Size.SHORT, NeoFormat.STANDARD, i),
                        basics("Plains", 60), NeoFormat.STANDARD).play(60);
                check(s.survivorFirst && s.turnsBeforeHorde == level.setupTurns,
                        level + ": empiezas tu y la Horda llega tras " + level.setupTurns + " turnos tuyos ("
                                + s.turnsBeforeHorde + (s.survivorFirst ? "" : ", empezo ella") + ")");
                check(s.finished && !s.survivorWon() && s.attacksSeen > 0,
                        level + ": contra un mazo de tierras gana la Horda en el turno " + s.turn());
            }
        }

        for (int i = Integer.getInteger("neo.horde.repeat", 1); i > 0; i--) {
            lifeAndHand(zombies);
        }
        belowZero(zombies);
        lastCards(zombies, true, 1);
        lastCards(zombies, true, 3);
        for (int i = 0; i < 4; i++) {
            lastCards(zombies, false, 1);
        }
    }

    /**
     * El danyo, el veneno, la vida y la mano, uno detras de otro en el primer
     * turno del superviviente.
     */
    private static void lifeAndHand(final Horde zombies) {
        final int[] lib = new int[9];
        final int[] step = new int[1];
        final String[] bounced = new String[2];
        final HordeSim s = new HordeSim(battle(zombies, HordeBattle.Level.NORMAL, HordeBattle.Size.LONG,
                NeoFormat.STANDARD, 3), basics("Plains", 60), NeoFormat.STANDARD).atMain(sim -> {
                    final boolean mine = sim.game.getPhaseHandler().isPlayerTurn(sim.survivor);
                    if (step[0] == 0 && mine) {
                        step[0] = 1;
                        lib[0] = sim.library();
                        sim.horde.loseLife(5, false, false, null);
                        lib[1] = sim.library();
                        final forge.game.GameEntityCounterTable poison = new forge.game.GameEntityCounterTable();
                        sim.horde.addPoisonCounters(2, sim.survivor, poison);
                        poison.replaceCounterEffect(sim.game, null);
                        lib[2] = sim.library();
                        // Y como llega en una partida: danyo de una criatura con infectar.
                        final Card infector = Card.fromPaperCard(
                                FModel.getMagicDb().getCommonCards().getCard("Plague Stinger"), sim.survivor);
                        sim.game.getAction().moveToPlay(infector, null, null);
                        final forge.game.card.CardDamageTable hit = new forge.game.card.CardDamageTable();
                        hit.put(infector, sim.horde, 4);
                        final int before = sim.library();
                        sim.game.getAction().dealDamage(true, hit, new forge.game.card.CardDamageTable(),
                                new forge.game.GameEntityCounterTable(), null);
                        lib[8] = before - sim.library();
                        sim.game.getAction().exile(infector, null, null);
                        final int life = sim.horde.getLife();
                        sim.horde.gainLife(10, null, null);
                        lib[3] = sim.horde.getLife() - life;
                        lib[4] = sim.horde.cantLoseForZeroOrLessLife() ? 1 : 0;
                        // Sin lo que limpia mesas (Damnation) ni lo que se sacrifica: aqui se
                        // cuentan sus criaturas, y una de cada cincuenta veces salia primero.
                        for (final Card c : new ArrayList<>(sim.horde.getCardsIn(ZoneType.Library))) {
                            if (!c.isCreature() || c.getName().equals("Fleshbag Marauder")) {
                                sim.game.getAction().exile(c, null, null);
                            }
                        }
                        // Una carta y una ficha de la Horda en su mano: las juega ella sola.
                        for (final Card c : new ArrayList<>(sim.horde.getCardsIn(ZoneType.Library))) {
                            if (c.getName().startsWith(HordeCards.TOKEN_PREFIX)) {
                                sim.game.getAction().moveToHand(c, null);
                                break;
                            }
                        }
                        for (final Card c : new ArrayList<>(sim.horde.getCardsIn(ZoneType.Graveyard))) {
                            if (c.isCreature() && bounced[0] == null) {
                                bounced[0] = c.getName();
                                sim.game.getAction().moveToHand(c, null);
                            }
                        }
                    } else if (step[0] == 1 && sim.hordeTurns > 0 && mine) {
                        // Su primer turno ya ha pasado.
                        step[0] = 2;
                        lib[5] = sim.horde.getCardsIn(ZoneType.Hand).size();
                        lib[6] = sim.creatures();
                        // Y ahora se queda sin biblioteca y sin mesa.
                        for (final Card c : new ArrayList<>(sim.horde.getCreaturesInPlay())) {
                            sim.game.getAction().exile(c, null, null);
                        }
                        sim.horde.loseLife(sim.library() + 20, false, false, null);
                        lib[7] = sim.library();
                    }
                }).play(90);
        check(lib[0] - lib[1] == 5, "5 de danyo muelen 5 cartas (" + lib[0] + " -> " + lib[1] + ")");
        check(lib[1] - lib[2] == 2, "2 de veneno muelen 2 (" + lib[1] + " -> " + lib[2] + ")");
        check(lib[8] == 4, "4 de danyo con infectar muelen 4 (" + lib[8] + ")");
        check(lib[3] == 0, "no gana vida (" + lib[3] + ")");
        check(lib[4] == 1, "no pierde por quedarse sin vida");
        check(step[0] == 2 && lib[5] == 0 && lib[6] > 0,
                "lo que tenia en la mano (" + bounced[0] + " y una ficha) lo ha jugado (" + lib[6] + " criaturas)");
        check(s.survivorWon() && lib[7] == 0, "sin biblioteca y sin criaturas, pierde");
        check(s.broken.isEmpty(), "sin reglas rotas" + (s.broken.isEmpty() ? "" : " " + s.broken));
        if (step[0] != 2 || lib[5] != 0 || lib[6] == 0 || !s.survivorWon()) {
            System.out.println("  [detalle] paso " + step[0] + ", mano " + lib[5] + ", criaturas " + lib[6] + ", turno "
                    + s.turn() + ", acabada " + s.finished + ", tu vida " + s.survivor.getLife() + ", gana "
                    + (s.survivorWon() ? "tu" : "la Horda") + ", turnos suyos " + s.hordeTurns + ", " + s.stuck);
            final List<forge.game.GameLogEntry> log = s.game.getGameLog().getLogEntries(null);
            for (int i = Math.min(60, log.size()) - 1; i >= 0; i--) {
                System.out.println("  [registro] " + log.get(i));
            }
        }
    }

    /**
     * Con la vida ya por debajo de cero, el danyo sigue moliendo. Empieza con
     * tanta vida como cartas, asi que solo pasa si algo le devuelve cartas.
     */
    private static void belowZero(final Horde horde) {
        final int[] lib = {-1, -1, 0};
        new HordeSim(battle(horde, HordeBattle.Level.HARD, HordeBattle.Size.LONG, NeoFormat.STANDARD, 5),
                basics("Plains", 60), NeoFormat.STANDARD).atMain(sim -> {
                    sim.horde.loseLife(sim.horde.getLife() + 4, false, false, null);
                    // Algo le devuelve cartas (un Chaos Warp, un bounce a la biblioteca).
                    for (final forge.game.card.Card c : new ArrayList<>(sim.horde.getCardsIn(ZoneType.Graveyard)).subList(0, 10)) {
                        sim.game.getAction().moveToLibrary(c, null);
                    }
                    lib[0] = sim.library();
                    sim.horde.loseLife(3, false, false, null);
                    lib[1] = sim.library();
                    lib[2] = sim.horde.getLife();
                    sim.game.setGameOver(forge.game.GameEndReason.Draw);
                }).play(60);
        check(lib[2] < 0 && lib[0] > 0 && lib[0] - lib[1] == 3,
                "con " + lib[2] + " de vida, 3 de danyo muelen 3 (" + lib[0] + " -> " + lib[1] + ")");
    }

    /** Lo ultimo de la biblioteca, sean fichas o una carta, tambien sale. */
    private static void lastCards(final Horde horde, final boolean tokens, final int keep) {
        final int[] step = new int[1];
        final int[] after = {-1};
        final HordeSim s = new HordeSim(battle(horde, HordeBattle.Level.HARD, HordeBattle.Size.SHORT, NeoFormat.STANDARD, 5),
                basics("Plains", 60), NeoFormat.STANDARD).atMain(sim -> {
                    final boolean mine = sim.game.getPhaseHandler().isPlayerTurn(sim.survivor);
                    if (step[0] == 0 && mine) {
                        step[0] = 1;
                        int kept = 0;
                        for (final Card c : new ArrayList<>(sim.horde.getCardsIn(ZoneType.Library))) {
                            final boolean token = c.getName().startsWith(HordeCards.TOKEN_PREFIX);
                            if (kept < keep && token == tokens && (token || c.isCreature()
                                    // Estas dos se mueren solas al entrar, y con razon.
                                    && c.getNetToughness() > 0 && !c.getName().equals("Fleshbag Marauder"))) {
                                kept++;
                            } else {
                                sim.game.getAction().exile(c, null, null);
                            }
                        }
                    } else if (step[0] == 1 && mine && sim.hordeTurns > 0) {
                        step[0] = 2;
                        after[0] = sim.library();
                        sim.game.setGameOver(forge.game.GameEndReason.Draw);
                    }
                }).play(60);
        check(after[0] == 0, "con " + keep + (tokens ? " ficha(s)" : " criatura(s)")
                + " de biblioteca, la revela y se queda a " + after[0]
                + " (turno " + s.turn() + ", " + s.hordeTurns + " de la Horda" + (s.survivorWon() ? ", ganas" : "")
                + (s.broken.isEmpty() ? "" : " " + s.broken) + ")");
    }

    // ------------------------------------------------------------------
    //  Partidas que no acaban
    // ------------------------------------------------------------------

    /**
     * Las tablas de verdad (Ghostly Prison: a la Horda le cuesta mana atacarte y
     * no tiene) se cortan y no son un fallo; el jugador sale de ellas matando lo
     * que queda; y un motor parado sigue saliendo como "sin acabar".
     */
    private static void stalemate() {
        System.out.println("  Partidas que no acaban");
        final HordeSim tied = prison(-1, 0, 120, 60);
        check(tied.finished && tied.stalemate && !tied.survivorWon(),
                "la Horda sin biblioteca y sin poder atacar: tablas a los " + HordeSim.STALEMATE_TURNS + " turnos ("
                        + tied.stalemateText() + ", turno " + tied.turn() + ")");
        final HordeSim out = prison(4, 0, 120, 60);
        check(out.finished && !out.stalemate && out.survivorWon(),
                "y en cuanto matas la criatura que le queda, ganas (turno " + out.turn() + ")");
        final HordeSim slow = prison(-1, 3000, 20, 60);
        check(slow.finished && slow.stalemate && slow.emptyTurns < HordeSim.STALEMATE_TURNS,
                "si salta el tope de tiempo pero los turnos siguen pasando, tambien (" + slow.stalemateText() + ")");
        final HordeSim hung = prison(-1, 60000, 20, 4);
        check(!hung.finished && !hung.stalemate && hung.emptyTurns >= 3,
                "y con el motor parado en ese mismo punto, no: sin acabar (" + hung.stuck + ")");
    }

    /**
     * Una partida en ese punto: tu con Ghostly Prison y sin nada mas, la Horda
     * con una criatura y sin biblioteca.
     *
     * @param killAt con 0 o mas, la criatura muere cuando la Horda lleva esos turnos asi
     * @param stallMs lo que tarda cada turno desde el tercero asi
     */
    private static HordeSim prison(final int killAt, final long stallMs, final int seconds, final long aliveSeconds) {
        final boolean[] ready = new boolean[1];
        final HordeSim out = new HordeSim(battle(Horde.byId("goblins"), HordeBattle.Level.NORMAL, HordeBattle.Size.SHORT,
                NeoFormat.STANDARD, 1), basics("Plains", 60), NeoFormat.STANDARD).atMain(sim -> {
                    if (!ready[0]) {
                        ready[0] = true;
                        put(sim, "Ghostly Prison", sim.survivor);
                        put(sim, "Runeclaw Bear", sim.horde);
                        for (final Card c : new ArrayList<>(sim.horde.getCardsIn(ZoneType.Library))) {
                            sim.game.getAction().exile(c, null, null);
                        }
                    } else if (killAt >= 0 && sim.emptyTurns >= killAt) {
                        for (final Card c : new ArrayList<>(sim.horde.getCreaturesInPlay())) {
                            sim.game.getAction().destroy(c, null, false, null);
                        }
                    } else if (stallMs > 0 && sim.emptyTurns >= 3) {
                        try {
                            Thread.sleep(stallMs);
                        } catch (final InterruptedException e) {
                            Thread.currentThread().interrupt();
                        }
                    }
                });
        out.aliveSeconds = aliveSeconds;
        return out.play(seconds);
    }

    private static void put(final HordeSim sim, final String name, final forge.game.player.Player who) {
        sim.game.getAction().moveToPlay(Card.fromPaperCard(FModel.getMagicDb().getCommonCards().getCard(name), who),
                null, null);
    }

    // ------------------------------------------------------------------
    //  Partidas enteras
    // ------------------------------------------------------------------

    private static void games() {
        System.out.println("  Una partida entera por horda");
        final List<Deck> decks = survivors(NeoFormat.COMMANDER);
        int i = 0;
        // De las que se sortean, cuatro: la que mas vuela, la que menos fichas
        // lleva y dos normales. Las veinte serian diez minutos mas de bateria.
        final List<Horde> all = new ArrayList<>(Horde.all());
        all.addAll(Horde.community());
        for (final String id : new String[] {"faeries", "dragons", "elves", "snakes"}) {
            all.add(Horde.find(id));
        }
        for (final Horde h : all) {
            final Deck d = decks.get(i++ % decks.size());
            final HordeSim s = new HordeSim(battle(h, HordeBattle.Level.NORMAL, HordeBattle.Size.SHORT,
                    NeoFormat.COMMANDER, i), d, NeoFormat.COMMANDER).play(240);
            check(s.finished && s.broken.isEmpty(), result(h, d, s) + (s.broken.isEmpty() ? "" : " " + s.broken));
            if (s.survivorWon()) {
                check(s.library() == 0 && s.creatures() == 0 || s.horde.getOutcome() != null,
                        "  y se gano con " + s.library() + " en la biblioteca y " + s.creatures() + " criaturas");
            }
        }
    }

    /** La Horda llega y revela en todos los formatos que se pueden elegir, con un mazo de fabrica. */
    private static void formats() {
        System.out.println("  Cada formato que se puede elegir");
        final Horde goblins = Horde.byId("goblins");
        for (final NeoFormat f : HordeBattle.formats()) {
            final List<Deck> decks = survivors(f);
            if (decks.isEmpty()) {
                decks.add(handmade(f));
            }
            final int[] seen = {0, -1, 0};
            final HordeSim s = new HordeSim(battle(goblins, HordeBattle.Level.HARD, HordeBattle.Size.SHORT, f, 2),
                    decks.get(0), f).atMain(sim -> {
                        if (seen[0] == 0) {
                            seen[0] = sim.survivor.getLife();
                        } else if (sim.hordeTurns > 0 && sim.game.getPhaseHandler().isPlayerTurn(sim.survivor)) {
                            seen[1] = sim.library();
                            seen[2] = sim.attacksSeen;
                            sim.game.setGameOver(forge.game.GameEndReason.Draw);
                        }
                    }).play(90);
            // Lo que cuenta es que haya revelado, no cuantas le quedan: Memory Lapse (Air
            // Forces, de Premodern) le devuelve la carta y se queda con las 45 del principio.
            check(s.survivorFirst && seen[1] >= 0 && s.revealed > 0 && s.broken.isEmpty(),
                    f + " con " + decks.get(0).getName() + ": " + seen[0] + " vidas, la Horda llega y se queda a "
                            + seen[1] + " cartas con " + seen[2] + " ataques" + (s.broken.isEmpty() ? "" : " " + s.broken));
        }
    }

    /** Las vidas elegidas, tal cual: con 20, Commander tambien empieza a 20. */
    private static void startingLife() {
        for (final NeoFormat f : new NeoFormat[] {NeoFormat.COMMANDER, NeoFormat.STANDARD, NeoFormat.BRAWL}) {
            for (final HordeBattle.Life life : HordeBattle.Life.values()) {
                final int[] at = new int[1];
                new HordeSim(new HordeBattle(Horde.byId("goblins"), HordeBattle.Level.NORMAL, HordeBattle.Size.SHORT,
                        life, f, "The Horde", new Random(1)), handmade(f), f).atMain(sim -> {
                            at[0] = sim.survivor.getLife();
                            sim.game.setGameOver(forge.game.GameEndReason.Draw);
                        }).play(30);
                check(at[0] == life.points, f + " eligiendo " + life.points + " vidas: empiezas con " + at[0]);
            }
        }
    }

    private static String result(final Horde h, final Deck d, final HordeSim s) {
        return String.format(Locale.ROOT, "%s contra %s: %s en el turno %d (vida %d, le quedan %d cartas y %d criaturas)",
                h, d.getName(), !s.finished ? "SIN ACABAR (" + s.stuck + ")" : s.stalemate
                        ? "TABLAS (" + s.stalemateText() + ")" : s.survivorWon() ? "gana el superviviente"
                        : "gana la Horda", s.turn(), s.survivor.getLife(), s.library(), s.creatures());
    }

    // ------------------------------------------------------------------
    //  Con aliados
    // ------------------------------------------------------------------

    /**
     * Con aliados IA: la espera es por RONDAS, la Horda crece, todos los
     * supervivientes van en el mismo equipo y se gana en equipo aunque caigas tu.
     */
    private static void allies() {
        System.out.println("  Con aliados");
        final Horde zombies = Horde.byId("zombies");
        final List<Deck> decks = survivors(NeoFormat.COMMANDER);
        for (final int n : new int[] {1, 3}) {
            final HordeBattle b = battle(zombies, HordeBattle.Level.NORMAL, HordeBattle.Size.SHORT,
                    NeoFormat.COMMANDER, n, n);
            check(b.getDeck().getMain().countAll() == HordeBattle.cards(HordeBattle.Size.SHORT, n + 1),
                    n + " aliado(s): la Horda trae " + b.getDeck().getMain().countAll() + " cartas");
            final boolean[] teams = new boolean[1];
            final HordeSim s = new HordeSim(b, decks.get(0), NeoFormat.COMMANDER).atMain(sim -> {
                boolean ok = true;
                for (final forge.game.player.Player a : sim.survivors) {
                    ok &= sim.horde.isOpponentOf(a);
                    for (final forge.game.player.Player c : sim.survivors) {
                        ok &= a == c || !a.isOpponentOf(c);
                    }
                }
                teams[0] = ok;
            }).play(300);
            check(teams[0], n + " aliado(s): los supervivientes son un equipo contra la Horda");
            final int wait = HordeBattle.Level.NORMAL.setupTurns * (n + 1);
            // Pegandole fuerte puede caer antes de jugar: el danyo le quita biblioteca.
            final boolean fell = s.turnsBeforeHorde < 0 && s.survivorWon();
            check(s.survivorFirst && (fell || s.turnsBeforeHorde == wait), n + " aliado(s): empiezas tu y la Horda llega tras "
                    + wait + " turnos de supervivientes (" + s.turnsBeforeHorde + ")");
            check(fell || s.firstTurnSpells >= Math.min(n + 1, s.spellsLeft), n + " aliado(s): en su primer turno revela una vez por superviviente ("
                    + s.firstTurnSpells + " cartas que no son fichas, y le quedaban " + s.spellsLeft + ")");
            check(s.finished && s.broken.isEmpty(), n + " aliado(s): " + result(zombies, decks.get(0), s)
                    + (s.broken.isEmpty() ? "" : " " + s.broken));
        }
        teamWins(zombies);
    }

    /** Caes tu, la partida sigue con tu aliado, y si cae la Horda habeis ganado. */
    private static void teamWins(final Horde horde) {
        final int[] step = new int[1];
        final boolean[] goneOn = new boolean[1];
        final HordeSim s = new HordeSim(battle(horde, HordeBattle.Level.HARD, HordeBattle.Size.SHORT,
                NeoFormat.STANDARD, 2, 1), basics("Plains", 60), NeoFormat.STANDARD).atMain(sim -> {
                    final boolean yours = sim.game.getPhaseHandler().isPlayerTurn(sim.survivor);
                    if (step[0] == 0 && yours) {
                        step[0] = 1;
                        sim.survivor.loseConditionMet(forge.game.player.GameLossReason.LifeReachedZero, null);
                    } else if (step[0] == 1 && !yours && sim.hordeTurns > 0
                            && !sim.game.getPhaseHandler().isPlayerTurn(sim.horde)) {
                        step[0] = 2;
                        goneOn[0] = !sim.game.isGameOver();
                        for (final Card c : new ArrayList<>(sim.horde.getCardsIn(ZoneType.Library))) {
                            sim.game.getAction().exile(c, null, null);
                        }
                        for (final Card c : new ArrayList<>(sim.horde.getCreaturesInPlay())) {
                            sim.game.getAction().exile(c, null, null);
                        }
                    }
                }).play(120);
        check(goneOn[0] && s.survivor.hasLost(), "caes tu y la partida sigue con tu aliado (paso " + step[0] + ")");
        // Eran dos supervivientes y queda uno: la Horda revela UNA vez, no dos.
        check(!s.spellsByHordeTurn.isEmpty() && s.spellsByHordeTurn.get(0) == 1,
                "caes tu y la Horda revela una vez menos (" + s.spellsByHordeTurn + ")");
        check(s.survivorWon(), "cae la Horda y gana tu equipo: " + result(horde, basics("Plains", 60), s));
    }

    /** Por el camino de verdad: NeoGame con un humano que juega solo. */
    private static void table() {
        System.out.println("  Por NeoGame, como desde el menu");
        final HordeBattle b = battle(Horde.byId("zombies"), HordeBattle.Level.HARD, HordeBattle.Size.SHORT,
                NeoFormat.STANDARD, 1);
        final NeoGame.Result r = NeoGame.play(basics("Plains", 60), 1, NeoMatchUI.Mode.AUTO_PLAY, 120, false,
                null, null, true, NeoFormat.STANDARD, java.util.Collections.singletonList(b.getDeck()), 1, b,
                NeoMatchUI.Ending.NORMAL);
        check(r.completed && "The Horde".equals(r.winner), "la partida acaba y gana la Horda: "
                + r.winner + " en " + r.turns + " turnos");

        // Y con un aliado, que la Horda se siente la ultima.
        final HordeBattle two = battle(Horde.byId("zombies"), HordeBattle.Level.HARD, HordeBattle.Size.SHORT,
                NeoFormat.STANDARD, 1, 1);
        final NeoGame.Result r2 = NeoGame.play(basics("Plains", 60), two.seatDecks().size(), NeoMatchUI.Mode.AUTO_PLAY,
                180, false, null, null, true, NeoFormat.STANDARD, two.seatDecks(), 1, two, NeoMatchUI.Ending.NORMAL);
        check(r2.completed, "con un aliado, la partida acaba: gana " + r2.winner + " en " + r2.turns + " turnos");
    }

    // ------------------------------------------------------------------

    private static void measure(final int n) {
        final String only = System.getProperty("neo.horde.only", "");
        final NeoFormat format = NeoFormat.valueOf(System.getProperty("neo.horde.format", "COMMANDER"));
        final HordeBattle.Size size = HordeBattle.Size.valueOf(System.getProperty("neo.horde.size", "MEDIUM"));
        // -Dneo.horde.allies=N: con N aliados IA (y -Dneo.horde.growth=F, cuanto crece la Horda con cada uno).
        final int allies = Integer.getInteger("neo.horde.allies", 0);
        final List<Deck> decks = survivors(format);
        // -Dneo.horde.deck=nombre: siempre con ese mazo, para repetir una partida rara.
        final String deckName = System.getProperty("neo.horde.deck");
        if (deckName != null) {
            decks.removeIf(d -> !d.getName().replace(' ', '_').startsWith(deckName));
        }
        final HordeBattle.Level[] levels = System.getProperty("neo.horde.level") == null
                ? HordeBattle.Level.values()
                : new HordeBattle.Level[] {HordeBattle.Level.valueOf(System.getProperty("neo.horde.level"))};
        for (final Horde h : Horde.everything()) {
            if (!only.isEmpty() && !("," + only + ",").contains("," + h.getId() + ",")) {
                continue;
            }
            for (final HordeBattle.Level level : levels) {
                int won = 0;
                int done = 0;
                int turns = 0;
                int early = 0;
                int ties = 0;
                final List<String> bad = new ArrayList<>();
                for (int i = 0; i < n; i++) {
                    final HordeSim s = new HordeSim(battle(h, level, size, format, i, allies),
                            decks.get(i * 7 % decks.size()), format).play(150 + 120 * allies);
                    if (s.finished) {
                        done++;
                        turns += s.turn();
                        won += s.survivorWon() ? 1 : 0;
                        ties += s.stalemate ? 1 : 0;
                        early += !s.survivorWon() && s.hordeTurns <= 1 ? 1 : 0;
                    }
                    if (s.stuck != null) {
                        System.out.println("  [medida] sin acabar: " + h + " " + level + " contra "
                                + decks.get(i * 7 % decks.size()).getName() + ": " + s.stuck);
                    }
                    bad.addAll(s.broken);
                }
                System.out.printf(Locale.ROOT, "  [medida] %-11s %-7s %-7s %-9s +%d aliados (%d cartas) gana %2d de %2d (%d caen en el primer turno de la Horda, %d tablas), %4.1f turnos%s%n",
                        h, level, size, format, allies, HordeBattle.cards(size, allies + 1), won, done, early, ties,
                        done == 0 ? 0 : turns / (double) done,
                        bad.isEmpty() ? "" : "  ROTO: " + bad);
            }
        }
    }

    /**
     * {@code -Dneo.horde.streaks=N}: cuantas fichas salen en la primera
     * revelacion y cuanto pegan, barajando N veces cada horda.
     */
    private static void streaks(final int n) {
        for (final Horde h : Horde.all()) {
            final int[] atLeast = new int[25];
            final int[] kills = new int[2];
            for (int i = 0; i < n; i++) {
                new HordeSim(battle(h, HordeBattle.Level.NORMAL, HordeBattle.Size.SHORT, NeoFormat.STANDARD, i),
                        basics("Plains", 60), NeoFormat.STANDARD).atMain(sim -> {
                            int run = 0;
                            int hit = 0;
                            for (final Card c : sim.horde.getCardsIn(ZoneType.Library)) {
                                hit += c.isCreature() ? c.getNetPower() : 0;
                                if (!c.getName().startsWith(HordeCards.TOKEN_PREFIX)) {
                                    break;
                                }
                                run++;
                            }
                            for (int k = 0; k <= Math.min(run, 24); k++) {
                                atLeast[k]++;
                            }
                            kills[0] += hit >= 20 ? 1 : 0;
                            kills[1] += hit >= 40 ? 1 : 0;
                            sim.game.setGameOver(forge.game.GameEndReason.Draw);
                        }).play(30);
            }
            final double p = h.tokenCount() / (double) h.size();
            System.out.printf(Locale.ROOT, "  [racha] %-11s fichas %2.0f%%: 4+ %4.1f%% (azar %4.1f%%), 8+ %4.1f%% (azar %4.1f%%),"
                    + " 12+ %4.1f%%; pega 20 o mas %4.1f%%, 40 o mas %4.1f%%%n", h, 100 * p, 100.0 * atLeast[4] / n,
                    100 * Math.pow(p, 4), 100.0 * atLeast[8] / n, 100 * Math.pow(p, 8), 100.0 * atLeast[12] / n,
                    100.0 * kills[0] / n, 100.0 * kills[1] / n);
        }
    }

    /** Mazos de fabrica, para que sea igual en cualquier ordenador. */
    private static List<Deck> survivors(final NeoFormat format) {
        final List<Deck> out = new ArrayList<>();
        for (final Deck d : format.decks()) {
            if (!format.isMine(d)) {
                out.add(d);
            }
        }
        out.sort(java.util.Comparator.comparing(Deck::getName));
        return out;
    }

    /** Un mazo de ese formato, para los que no traen ninguno de fabrica. */
    private static Deck handmade(final NeoFormat format) {
        final Deck d = basics("Forest", 24);
        d.setName("uno hecho a mano");
        final int copies = format.isCommanderStyle() ? 1 : 4;
        for (final String name : new String[] {"Llanowar Elves", "Grizzly Bears", "Giant Growth", "Elvish Mystic",
            "Runeclaw Bear", "Centaur Courser", "Giant Spider", "Rampant Growth", "Kalonian Tusker"}) {
            d.getMain().add(FModel.getMagicDb().getCommonCards().getCard(name), copies);
        }
        if (format == NeoFormat.OATHBREAKER) {
            d.getOrCreate(DeckSection.Commander).add(FModel.getMagicDb().getCommonCards().getCard("Garruk Wildspeaker"));
            d.getOrCreate(DeckSection.Commander).add(FModel.getMagicDb().getCommonCards().getCard("Overrun"));
        } else if (format.isCommanderStyle()) {
            d.getOrCreate(DeckSection.Commander).add(FModel.getMagicDb().getCommonCards().getCard("Azusa, Lost but Seeking"));
        }
        return d;
    }

    private static Deck basics(final String land, final int n) {
        final Deck d = new Deck(land);
        d.getOrCreate(DeckSection.Main).add(FModel.getMagicDb().getCommonCards().getCard(land, "M21"), n);
        return d;
    }
}
