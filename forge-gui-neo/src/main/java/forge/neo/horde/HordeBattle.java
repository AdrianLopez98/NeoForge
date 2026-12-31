package forge.neo.horde;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Random;

import forge.LobbyPlayer;
import forge.deck.Deck;
import forge.game.GameType;
import forge.game.player.RegisteredPlayer;
import forge.item.IPaperCard;
import forge.item.PaperCard;
import forge.model.FModel;
import forge.neo.match.NeoFormat;
import forge.neo.match.NeoGame;
import forge.player.GamePlayerUtil;

/**
 * Una partida contra la Horda: su mazo, sus reglas y como se sienta cada uno.
 *
 * <p>Entra por {@link NeoGame.Seating}, la costura que ya usan Ascenso y Rogue
 * Commander, asi que la partida es una de {@code NeoGame.play} como las demas y
 * los otros modos no se enteran de que este existe.
 */
public final class HordeBattle implements NeoGame.Seating {

    /**
     * Cuantos turnos tienes antes de que llegue: lo que cambia la dificultad en la mesa.
     *
     * <p>Medido el 19-12-2026 con la IA de Forge contra las nueve hordas cortas
     * (54 a 75 partidas por numero). Con preconstruidos de Commander, con 6
     * turnos gana el 66%, con 5 el 41%, con 4 el 37% y con 3 el 18%; con los
     * mazos de fabrica de Modern, 40%, 19%, 7% y 0%. Los 3 son los de las
     * reglas originales. Una persona lo hace mejor que la IA, que no guarda
     * bloqueadores.
     * Se repite con {@code hordecheck -Dneo.horde.measure=12 -Dneo.horde.size=SHORT}.
     */
    public enum Level {
        EASY(6), NORMAL(5), HARD(3);

        public final int setupTurns;

        Level(final int setupTurns) {
            // -Dneo.horde.extraTurns=N (solo para medir): desplaza los tres niveles.
            this.setupTurns = setupTurns + Integer.getInteger("neo.horde.extraTurns", 0);
        }
    }

    /**
     * Cuantas cartas trae. Las reglas originales dan 45 para un superviviente y
     * 100 para cuatro.
     */
    public enum Size {
        SHORT(45), MEDIUM(60), LONG(100);

        public final int cards;

        Size(final int cards) {
            this.cards = cards;
        }
    }

    /**
     * Con cuantas vidas empiezas, en cualquier formato: lo elige el jugador
     * (Ana, 19-12-2026). Las reglas originales son 20: "Battle the Horde" de
     * Wizards (2014) usa las normales de Magic y Horde Magic (2011) da 20 por
     * superviviente. De fabrica son 40 porque con 20 la IA ganaba 7 de 162 con
     * mazos construidos, y un 8% de las veces la Horda mataba en su primer
     * turno a quien no tuviera bloqueadores.
     */
    public enum Life {
        TWENTY(20), FORTY(40);

        public final int points;

        Life(final int points) {
            this.points = points;
        }
    }

    /** Cuantos aliados IA puede llevar el jugador: cuatro supervivientes, como en las reglas originales. */
    public static final int MAX_ALLIES = 3;

    /** El equipo de los supervivientes y el de la Horda, cuando hay aliados. */
    private static final int SURVIVORS_TEAM = 0;
    private static final int HORDE_TEAM = 1;

    private final Horde horde;
    private final Level level;
    /** Con cuantas vidas empieza cada superviviente. */
    private final int life;
    /** Lo que lleva de mas el jugador en la zona de mando: sus reliquias de Ascenso. */
    private final List<PaperCard> relics;
    private final NeoFormat format;
    private final String name;
    private final Map<String, String> tokens;
    private final PaperCard controller;
    private final Deck deck;
    /** Los mazos de los aliados IA, ya elegidos (los "al azar" ya tirados). Vacia: juegas solo. */
    private final List<Deck> allies;
    /** A quien acaba de sentar {@link #opponent}: NeoGame pide el jugador justo despues. */
    private boolean seatingHorde;

    /**
     * Solo contra la Horda, como antes de los aliados. Android entra por aqui.
     *
     * @param name como se llama la Horda en la mesa (traducido, lo pone la interfaz)
     */
    public HordeBattle(final Horde horde, final Level level, final Size size, final Life life, final NeoFormat format,
                       final String name, final Random random) {
        this(horde, level, size, life, format, name, random, java.util.Collections.<Deck>emptyList());
    }

    /**
     * Con aliados IA (Ana, 21-12-2026): supervivientes de tu lado, cada uno con
     * su turno, su mazo y sus vidas. Es la base de la Horda con amigos en red.
     *
     * @param allies el mazo de cada aliado, de 0 a {@link #MAX_ALLIES}
     */
    public HordeBattle(final Horde horde, final Level level, final Size size, final Life life, final NeoFormat format,
                       final String name, final Random random, final List<Deck> allies) {
        this(horde, level, level.setupTurns, false, cards(size, allies.size() + 1), life.points, format, name, random, allies,
                Collections.<PaperCard>emptyList());
    }

    /**
     * Una horda a medida, para un combate suelto dentro de otro modo: el evento
     * de Ascenso ({@code forge.neo.ascent.AscentHorde}). Juegas solo.
     *
     * <p>Con tan pocas cartas, los turnos de preparacion bastaban para vaciarle
     * la biblioteca sin que llegara a moverse (Discord, justincasen1,
     * 29-12-2026: <i>"it was turn 5 and the hoard didnt do anything and i just
     * beated it down from 20 hp to 0"</i>). Por eso a esta no se le puede hacer
     * danyo hasta que llega: siempre juega al menos un turno. Medido ese dia con
     * la IA en el acto 2: antes no se movia en 14 de 28 partidas. Se probo que el
     * primer golpe la despertara, y dejaba de ser tranquila (la IA ganaba 10 de
     * 28, y asi 17).
     *
     * @param setupTurns cuantos turnos tienes, como mucho, antes de que llegue
     * @param cards      cuantas cartas trae
     * @param relics     lo que llevas tu en la zona de mando
     */
    public static HordeBattle raid(final Horde horde, final int setupTurns, final int cards, final int life,
                                   final NeoFormat format, final String name, final Random random,
                                   final List<PaperCard> relics) {
        final HordeBattle b = new HordeBattle(horde, Level.NORMAL, setupTurns, true, cards, life, format, name, random,
                Collections.<Deck>emptyList(), relics);
        b.raid = true;
        return b;
    }

    /** La de {@link #raid}: es una casilla de Ascenso, no una Horda suelta. */
    private boolean raid;

    public boolean isRaid() {
        return raid;
    }

    private HordeBattle(final Horde horde, final Level level, final int setupTurns, final boolean untouchable,
                        final int cards, final int life, final NeoFormat format, final String name, final Random random, final List<Deck> allies,
                        final List<PaperCard> relics) {
        if (allies.size() > MAX_ALLIES) {
            throw new IllegalArgumentException("como mucho " + MAX_ALLIES + " aliados: " + allies.size());
        }
        // Las de un tipo de criatura estrenan lista aqui; las demas, la de siempre.
        this.horde = horde.rolled(random);
        this.level = level;
        this.life = life;
        this.format = format;
        this.name = name;
        this.allies = new ArrayList<>(allies);
        this.relics = new ArrayList<>(relics);
        this.tokens = HordeCards.tokenNames(this.horde);
        this.controller = HordeCards.controller(name, setupTurns, untouchable, survivors(), tokens,
                HordeFace.rulesKey(this.horde));
        this.deck = buildDeck(cards, random);
    }

    /**
     * Cuantas cartas trae la Horda con tantos supervivientes.
     *
     * <p>Con aliados revela una vez por superviviente en pie (la regla de
     * "Battle the Horde"), y gasta la biblioteca mucho antes; ademas cada
     * superviviente le pega en su turno. Por eso crece con cada uno, un 25%.
     * MEDIDO el 21-12-2026 (normal, corta, cuatro hordas, mazos de Commander):
     * solo gana el superviviente el 62%; con +25%, 52% con un aliado y 60% con
     * tres; con +50%, 46%; con +75%, 37%; con +100%, 21%. (Las reglas originales
     * dan 45 cartas a uno y 100 a cuatro, +41%, pero con el turno compartido.)
     * Sin aliados es el tamanyo elegido, tal cual.
     */
    public static int cards(final Size size, final int survivors) {
        return (int) Math.round(size.cards * growth(survivors));
    }

    /** Lo que se multiplica el tamanyo con tantos supervivientes. Ver {@link #cards}. */
    static double growth(final int survivors) {
        // -Dneo.horde.growth=F (solo para medir): cada superviviente de mas suma F.
        final double each = Double.parseDouble(System.getProperty("neo.horde.growth", "0.25"));
        return 1 + each * (Math.max(1, survivors) - 1);
    }

    /** Un mazo al azar para un aliado: los de fabrica del formato, y si no tiene, los tuyos. */
    public static Deck randomAlly(final NeoFormat format, final Random random) {
        return randomAlly(format, random, List.of());
    }

    /** Y que no repita, si se puede, los mazos que ya estan en la mesa. */
    public static Deck randomAlly(final NeoFormat format, final Random random, final Iterable<Deck> taken) {
        final List<Deck> stock = new ArrayList<>();
        final List<Deck> mine = new ArrayList<>();
        // Sin los que has marcado para que no le toquen a la IA (RivalDecks).
        for (final Deck d : forge.neo.deck.RivalDecks.allowedOrAll(format, format.decks())) {
            (format.isMine(d) ? mine : stock).add(d);
        }
        final List<Deck> from = forge.neo.deck.RivalDecks.different(stock.isEmpty() ? mine : stock, taken);
        return from.isEmpty() ? null : from.get(random.nextInt(from.size()));
    }

    /** Tu y tus aliados. */
    public int survivors() {
        return allies.size() + 1;
    }

    /** Los mazos de los aliados, en el orden en que se sientan (y juegan). */
    public List<Deck> getAllies() {
        return java.util.Collections.unmodifiableList(allies);
    }

    /**
     * Los mazos de los rivales para {@code NeoGame.play}: los aliados y la Horda
     * la ULTIMA, para que juegue cuando ya han jugado todos los supervivientes.
     */
    public List<Deck> seatDecks() {
        final List<Deck> out = new ArrayList<>(allies);
        out.add(deck);
        return out;
    }

    /** La carta que representa a la horda, para pintarla en la pantalla de elegir. */
    public static PaperCard face(final Horde horde) {
        return FModel.getMagicDb().getCommonCards().getCard(horde.getFace());
    }

    /** La carta de reglas de cada horda y una de las del primer turno: para la maqueta y el comprobador. */
    public static List<PaperCard> rulesCards() {
        final List<PaperCard> out = new ArrayList<>();
        for (final Horde h : Horde.everything()) {
            out.add(HordeCards.controller(h.getName(), Level.NORMAL.setupTurns, false, 1,
                    HordeCards.tokenNames(h), HordeFace.rulesKey(h)));
        }
        out.add(HordeCards.firstTurn(HordeFace.firstTurnKey(Horde.all().get(0))));
        return out;
    }

    /**
     * La biblioteca: las cartas de la horda al azar, con la misma proporcion de
     * fichas que la lista entera. Sin esa proporcion, una partida corta podia
     * salir casi sin fichas o casi sin cartas.
     *
     * <p>Si pide mas cartas que la lista (con aliados), la lista entra varias
     * veces. Con una vez basta, la de siempre: baraja y reparte igual que antes.
     */
    private Deck buildDeck(final int size, final Random random) {
        final int copies = Math.max(1, (size + horde.size() - 1) / horde.size());
        final List<PaperCard> tokenCards = new ArrayList<>();
        for (final Map.Entry<String, String> e : tokens.entrySet()) {
            final PaperCard c = HordeCards.tokenCard(e.getKey(), HordeCards.token(e.getValue()));
            tokenCards.addAll(Collections.nCopies(horde.getTokens().get(e.getValue()) * copies, c));
        }
        final List<PaperCard> cards = new ArrayList<>();
        for (final Map.Entry<String, Integer> e : horde.getCards().entrySet()) {
            final PaperCard c = FModel.getMagicDb().getCommonCards().getCard(e.getKey());
            if (c == null) {
                throw new IllegalStateException("la horda " + horde + " pide una carta que no existe: " + e.getKey());
            }
            cards.addAll(Collections.nCopies(e.getValue() * copies, c));
        }
        Collections.shuffle(tokenCards, random);
        Collections.shuffle(cards, random);
        final int total = Math.min(size, horde.size() * copies);
        final int wanted = Math.min(tokenCards.size(),
                (int) Math.round(total * (double) horde.tokenCount() / horde.size()));
        final Deck out = new Deck(name);
        for (final PaperCard c : tokenCards.subList(0, wanted)) {
            out.getMain().add(c);
        }
        for (final PaperCard c : cards.subList(0, Math.min(cards.size(), total - wanted))) {
            out.getMain().add(c);
        }
        return out;
    }

    /** El mazo de la Horda, para pasarselo a {@code NeoGame.play}. */
    public Deck getDeck() {
        return deck;
    }

    public Horde getHorde() {
        return horde;
    }

    public Level getLevel() {
        return level;
    }

    public String getName() {
        return name;
    }

    // ------------------------------------------------------------------
    //  Los asientos
    // ------------------------------------------------------------------

    /** Los formatos con mazos propios: los limitados y los que se generan solos no tienen que elegir. */
    public static java.util.List<NeoFormat> formats() {
        final java.util.List<NeoFormat> out = new java.util.ArrayList<>();
        for (final NeoFormat f : NeoFormat.values()) {
            if (f != NeoFormat.DRAFT && f != NeoFormat.SELLADO && !f.isAutoGenerated()) {
                out.add(f);
            }
        }
        return out;
    }

    @Override
    public EnumSet<GameType> variants() {
        return EnumSet.of(format.getGameType());
    }

    @Override
    public boolean warnsAboutAICards() {
        return false;
    }

    @Override
    public RegisteredPlayer human(final Deck yours, final int seats) {
        final RegisteredPlayer p = survivor(yours, seats);
        // Solo tu: con esta carta el motor te da el primer turno, y luego van
        // tus aliados en el orden en que se sientan.
        p.addExtraCardsInCommandZone(Collections.<IPaperCard>singletonList(HordeCards.firstTurn(HordeFace.firstTurnKey(horde))));
        if (!relics.isEmpty()) {
            p.addExtraCardsInCommandZone(new ArrayList<IPaperCard>(relics));
        }
        return p;
    }

    private boolean isAlly(final Deck d) {
        for (final Deck a : allies) {
            if (a == d) {
                return true;
            }
        }
        return false;
    }

    /** Un superviviente: tu o un aliado, con las vidas elegidas y, si hay aliados, en tu equipo. */
    private RegisteredPlayer survivor(final Deck d, final int seats) {
        final RegisteredPlayer p = format.register(d, seats);
        p.setStartingLife(life);
        if (!allies.isEmpty()) {
            p.setTeamNumber(SURVIVORS_TEAM);
        }
        return p;
    }

    /**
     * La Horda es el asiento que lleva su mazo, y un aliado el que lleva el de
     * un aliado. Observando (o en el comprobador) hay una IA mas que juega tu
     * mazo en tu sitio: esa es "tu", con su primer turno.
     *
     * <p>Se reconoce por el MAZO (el mismo objeto), no por {@code i}: el
     * escritorio cuenta los rivales desde 0 y Android desde 1, contigo en el 0.
     */
    @Override
    public RegisteredPlayer opponent(final int i, final Deck rival, final int seats) {
        seatingHorde = rival == deck;
        if (!seatingHorde) {
            return isAlly(rival) ? survivor(rival, seats) : human(rival, seats);
        }
        return hordeRegistered();
    }

    /**
     * Un superviviente que ya ha montado otro: la sala de red
     * ({@code NetHorde.seat}), que registra cada asiento con su mazo y su
     * comandante. Aqui solo se le ponen las vidas, el equipo y, al primero,
     * el primer turno.
     */
    public void dressSurvivor(final RegisteredPlayer p, final boolean first) {
        p.setStartingLife(life);
        if (!allies.isEmpty()) {
            p.setTeamNumber(SURVIVORS_TEAM);
        }
        if (first) {
            p.addExtraCardsInCommandZone(Collections.<IPaperCard>singletonList(
                    HordeCards.firstTurn(HordeFace.firstTurnKey(horde))));
        }
    }

    /** El asiento de la Horda, con su jugador IA: para una partida que no monta {@code NeoGame}. */
    public RegisteredPlayer hordeSeat() {
        final RegisteredPlayer p = hordeRegistered();
        p.setPlayer(GamePlayerUtil.createAiPlayer(name, Math.floorMod(horde.getId().hashCode(), 12), 0));
        return p;
    }

    private RegisteredPlayer hordeRegistered() {
        final RegisteredPlayer p = new RegisteredPlayer(deck);
        if (!allies.isEmpty()) {
            p.setTeamNumber(HORDE_TEAM);
        }
        p.setStartingHand(0);
        // La vida no decide nada (no puede perder por ella), pero tiene que ser
        // sensata para las cartas que la miran. Con tantas como cartas, nunca
        // baja de lo que le queda en la biblioteca.
        p.setStartingLife(deck.getMain().countAll());
        p.addExtraCardsInCommandZone(Collections.<IPaperCard>singletonList(controller));
        return p;
    }

    @Override
    public LobbyPlayer player(final int i, final String aiProfile) {
        if (!seatingHorde) {
            return null;
        }
        return GamePlayerUtil.createAiPlayer(name, Math.floorMod(horde.getId().hashCode(), 12), 0);
    }
}
