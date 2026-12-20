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

    private final Horde horde;
    private final Level level;
    private final Life life;
    private final NeoFormat format;
    private final String name;
    private final Map<String, String> tokens;
    private final PaperCard controller;
    private final Deck deck;
    /** A quien acaba de sentar {@link #opponent}: NeoGame pide el jugador justo despues. */
    private boolean seatingHorde;

    /**
     * @param name como se llama la Horda en la mesa (traducido, lo pone la interfaz)
     */
    public HordeBattle(final Horde horde, final Level level, final Size size, final Life life, final NeoFormat format,
                       final String name, final Random random) {
        this.horde = horde;
        this.level = level;
        this.life = life;
        this.format = format;
        this.name = name;
        this.tokens = HordeCards.tokenNames(horde);
        this.controller = HordeCards.controller(name, level.setupTurns, tokens, HordeFace.rulesKey(horde));
        this.deck = buildDeck(size.cards, random);
    }

    /** La carta que representa a la horda, para pintarla en la pantalla de elegir. */
    public static PaperCard face(final Horde horde) {
        return FModel.getMagicDb().getCommonCards().getCard(horde.getFace());
    }

    /** La carta de reglas de cada horda y una de las del primer turno: para la maqueta y el comprobador. */
    public static List<PaperCard> rulesCards() {
        final List<PaperCard> out = new ArrayList<>();
        for (final Horde h : Horde.all()) {
            out.add(HordeCards.controller(forge.neo.NeoText.get("horde.name." + h.getId()), Level.NORMAL.setupTurns,
                    HordeCards.tokenNames(h), HordeFace.rulesKey(h)));
        }
        out.add(HordeCards.firstTurn(HordeFace.firstTurnKey(Horde.all().get(0))));
        return out;
    }

    /**
     * La biblioteca: las cartas de la horda al azar, con la misma proporcion de
     * fichas que la lista entera. Sin esa proporcion, una partida corta podia
     * salir casi sin fichas o casi sin cartas.
     */
    private Deck buildDeck(final int size, final Random random) {
        final List<PaperCard> tokenCards = new ArrayList<>();
        for (final Map.Entry<String, String> e : tokens.entrySet()) {
            final PaperCard c = HordeCards.tokenCard(e.getKey(), HordeCards.token(e.getValue()));
            tokenCards.addAll(Collections.nCopies(horde.getTokens().get(e.getValue()), c));
        }
        final List<PaperCard> cards = new ArrayList<>();
        for (final Map.Entry<String, Integer> e : horde.getCards().entrySet()) {
            final PaperCard c = FModel.getMagicDb().getCommonCards().getCard(e.getKey());
            if (c == null) {
                throw new IllegalStateException("la horda " + horde + " pide una carta que no existe: " + e.getKey());
            }
            cards.addAll(Collections.nCopies(e.getValue(), c));
        }
        Collections.shuffle(tokenCards, random);
        Collections.shuffle(cards, random);
        final int total = Math.min(size, horde.size());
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
        final RegisteredPlayer p = format.register(yours, seats);
        p.setStartingLife(life.points);
        p.addExtraCardsInCommandZone(Collections.<IPaperCard>singletonList(HordeCards.firstTurn(HordeFace.firstTurnKey(horde))));
        return p;
    }

    /**
     * La Horda es el asiento que lleva su mazo. Mirando a dos IA (el
     * comprobador) el motor llama aqui para las dos: la otra es el superviviente.
     */
    @Override
    public RegisteredPlayer opponent(final int i, final Deck rival, final int seats) {
        seatingHorde = rival == deck;
        if (!seatingHorde) {
            return human(rival, seats);
        }
        final RegisteredPlayer p = new RegisteredPlayer(rival);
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
