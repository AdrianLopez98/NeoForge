package forge.neo.card;

import java.io.File;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import forge.ImageKeys;
import forge.StaticData;
import forge.card.CardEdition;
import forge.card.CardRules;
import forge.deck.Deck;
import forge.game.card.CardView;
import forge.game.player.PlayerView;
import forge.item.PaperToken;

/**
 * El arte de las fichas <b>y de los emblemas y cartas recordatorio</b>
 * (24-12-2026: el Monarca, el Anillo, De aventura...; en Forge son la seccion
 * {@code [other]} de cada expansion y llevan la misma clase de clave) que crea TU mazo (Discord, 23-12-2026: <i>"its possible
 * to select the printing of the tokens my deck produce?"</i>).
 *
 * <p><b>Solo cambia la imagen que se pinta.</b> El motor elige la impresion de
 * una ficha por la carta que la crea y la fija para toda la partida y para
 * TODOS los jugadores ({@code TokenInfo.TOKEN_EDITION_PINS}, privado): tocar eso
 * seria vestir tambien las fichas del rival, y entre varios artes de la misma
 * expansion elige al azar. Aqui se cambia la clave de imagen al pintar
 * ({@link #keyFor}), solo de las fichas que son tuyas.
 *
 * <p>La eleccion vive en las etiquetas del mazo, como su funda
 * ({@code NeoLook.setDeckSleeve}): una por ficha, {@code neo-token=guion|SET|numero}.
 * Las etiquetas se separan por comas, y ninguna de las tres partes las lleva.
 * Una eleccion que ya no existe (Forge mueve fichas de lista) se ignora.
 *
 * <p>Sin JavaFX: la usa Android por el jar.
 */
public final class TokenArt {

    private TokenArt() {
    }

    private static final String TAG = "neo-token=";

    /**
     * Una impresion de una ficha. {@code number} vacio si la expansion no lo da;
     * {@code token} null en un emblema o recordatorio, que no es carta de papel.
     */
    public record Printing(String script, String set, String number, PaperToken token) {

        /**
         * La clave que le pone el motor a esa impresion. No es
         * {@code getImageKey}: si la expansion repite el numero (dos artistas,
         * ROE 1a), esa sortea el ultimo tramo en cada llamada.
         */
        public String imageKey() {
            if (token == null) {
                // La forma exacta de StaticData.getOtherImageKey.
                return ImageKeys.getTokenKey(script + "|" + set + "|" + number);
            }
            return ImageKeys.getTokenKey(token.getImageFilename(1).replace(" ", "_"));
        }

        /** La carta para pintarla en el selector. */
        public CardView view() {
            return token != null ? CardView.getCardForUi(token)
                    : CardTokens.effectView(titleOf(script), "", imageKey());
        }

        public boolean sameAs(final Printing other) {
            return other != null && script.equals(other.script) && set.equals(other.set) && number.equals(other.number);
        }

        /** "MH2 · Modern Horizons 2 · 21", como el selector de las cartas. */
        public String label() {
            final StringBuilder sb = new StringBuilder(set);
            final CardEdition e = StaticData.instance().getEditions().get(set);
            if (e != null && e.getName() != null && !e.getName().equals(set)) {
                sb.append(" · ").append(e.getName());
            }
            if (!number.isEmpty()) {
                sb.append(" · ").append(number);
            }
            return sb.toString();
        }

        private String tag() {
            return TAG + script + "|" + set + "|" + number;
        }
    }

    // ---------------------------------------------------------------
    // Que impresiones hay
    // ---------------------------------------------------------------

    /** El guion de la ficha de esa clave ("t:c_a_treasure_sac|MH2|21|1"), o null si no es de una ficha. */
    public static String scriptOf(final String imageKey) {
        if (imageKey == null || !imageKey.startsWith(ImageKeys.TOKEN_PREFIX)) {
            return null;
        }
        final int bar = imageKey.indexOf('|');
        final String name = bar < 0 ? imageKey.substring(ImageKeys.TOKEN_PREFIX.length())
                : imageKey.substring(ImageKeys.TOKEN_PREFIX.length(), bar);
        return name.isEmpty() ? null : TokenKeys.fixCase(name);
    }

    /** "emblem_dovin_baan" -> "Emblem Dovin Baan": lo que se lee mientras no llega su foto. */
    private static String titleOf(final String script) {
        final StringBuilder sb = new StringBuilder();
        for (final String word : script.split("_")) {
            if (!word.isEmpty()) {
                sb.append(sb.length() == 0 ? "" : " ").append(Character.toUpperCase(word.charAt(0)))
                        .append(word.substring(1));
            }
        }
        return sb.toString();
    }

    /**
     * Los numeros con los que esa expansion trae ese emblema o recordatorio.
     *
     * <p>Forge no publica la lista: {@code findOther} da UNO, al azar si hay
     * varios (Commander Masters trae dos Daretti). Se pregunta hasta tenerlos
     * todos; con tres, fallar uno en {@link #ASKS} intentos es uno entre cien
     * mil millones.
     */
    static Collection<String> othersOf(final CardEdition e, final String name) {
        final java.util.TreeSet<String> out = new java.util.TreeSet<>();
        if (!e.getCode().equals(e.getOtherSet(name))) {
            return out;
        }
        for (int i = 0; i < ASKS; i++) {
            final CardEdition.EditionEntry t = e.findOther(name);
            if (t != null) {
                out.add(t.collectorNumber() == null ? "" : t.collectorNumber());
            }
        }
        return out;
    }

    private static final int ASKS = 64;

    /**
     * Todas las impresiones de una ficha, la mas nueva primero. Vacio para las
     * que no tienen guion propio (las copias con nombre, como las de Gingerbrute):
     * esas solo admiten imagen propia.
     */
    public static List<Printing> printingsOf(final String script) {
        final List<Printing> out = new ArrayList<>();
        final StaticData data = StaticData.instance();
        if (script == null || data == null) {
            return out;
        }
        final List<CardEdition> sets = new ArrayList<>();
        for (final CardEdition e : data.getEditions()) {
            if (e.getType() != CardEdition.Type.CUSTOM_SET && (e.getTokens().containsKey(script)
                    || e.getCode().equals(e.getOtherSet(script)))) {
                sets.add(e);
            }
        }
        sets.sort(Comparator.comparing((CardEdition e) -> e.getDate() == null ? new java.util.Date(0) : e.getDate())
                .reversed().thenComparing(CardEdition::getCode));
        for (final CardEdition e : sets) {
            if (!e.getTokens().containsKey(script)) {
                for (final String number : othersOf(e, script)) {
                    out.add(new Printing(script, e.getCode(), number, null));
                }
                continue;
            }
            final PaperToken any = anyOf(script, e);
            if (any == null) {
                continue;
            }
            final Set<String> numbers = new java.util.HashSet<>();
            for (final CardEdition.EditionEntry t : e.getTokens().get(script)) {
                final Printing p = printing(any.getRules(), e, script, t);
                // Un numero repetido es la misma foto: una vez.
                if (numbers.add(p.number())) {
                    out.add(p);
                }
            }
        }
        return out;
    }

    /** Hay expansiones que nombran una ficha sin guion, y ahi TokenDb lanza ("wrong token name"). */
    private static PaperToken anyOf(final String script, final CardEdition e) {
        try {
            return StaticData.instance().getAllTokens().getToken(script, e.getCode());
        } catch (final RuntimeException ex) {
            return null;
        }
    }

    private static Printing printing(final CardRules rules, final CardEdition e, final String script,
                                     final CardEdition.EditionEntry t) {
        final String number = t.collectorNumber() == null ? "" : t.collectorNumber();
        return new Printing(script, e.getCode(), number,
                new PaperToken(rules, e, script, number, t.artistName()));
    }

    // ---------------------------------------------------------------
    // La eleccion del mazo
    // ---------------------------------------------------------------

    /** La impresion que este mazo tiene elegida para esa ficha, o null si va en automatico. */
    public static Printing chosen(final Deck deck, final String script) {
        if (deck == null || script == null) {
            return null;
        }
        for (final String tag : deck.getTags()) {
            final Printing p = tag != null && tag.startsWith(TAG + script + "|") ? parse(tag) : null;
            if (p != null) {
                return p;
            }
        }
        return null;
    }

    /** Elige la impresion de esa ficha para el mazo, o vuelve a la automatica con {@code null}. */
    public static void choose(final Deck deck, final String script, final Printing printing) {
        if (deck == null || script == null) {
            return;
        }
        deck.getTags().removeIf(tag -> tag != null && tag.startsWith(TAG + script + "|"));
        if (printing != null) {
            deck.getTags().add(printing.tag());
        }
    }

    /** null si esa impresion ya no existe. */
    private static Printing parse(final String tag) {
        final String[] parts = tag.substring(TAG.length()).split("\\|", -1);
        final StaticData data = StaticData.instance();
        if (parts.length != 3 || data == null) {
            return null;
        }
        try {
            final CardEdition e = data.getEditions().get(parts[1]);
            final Collection<CardEdition.EditionEntry> listed = e == null ? List.of() : e.getTokens().get(parts[0]);
            for (final CardEdition.EditionEntry t : listed) {
                final String number = t.collectorNumber() == null ? "" : t.collectorNumber();
                if (number.equals(parts[2])) {
                    final PaperToken any = anyOf(parts[0], e);
                    return any == null ? null : printing(any.getRules(), e, parts[0], t);
                }
            }
            if (e != null && othersOf(e, parts[0]).contains(parts[2])) {
                return new Printing(parts[0], e.getCode(), parts[2], null);
            }
        } catch (final RuntimeException ex) {
            // Una etiqueta rara no puede romper un mazo.
        }
        return null;
    }

    // ---------------------------------------------------------------
    // En la mesa
    // ---------------------------------------------------------------

    /** Lo elegido en la partida en curso: nombre de ficha (el de su clave) -> clave elegida. */
    private record InPlay(int owner, Map<String, String> keys) {
    }

    private static volatile InPlay inPlay;

    /**
     * El mazo con el que se juega y de quien es. Se llama en {@code openView},
     * por donde pasan todas las partidas; con {@code null}, ninguna ficha cambia.
     */
    public static void play(final Deck deck, final PlayerView me) {
        final Map<String, String> keys = new HashMap<>();
        if (deck != null && me != null) {
            for (final String tag : deck.getTags()) {
                final Printing p = tag != null && tag.startsWith(TAG) ? parse(tag) : null;
                if (p == null) {
                    continue;
                }
                put(keys, p.script(), p.imageKey());
                // La otra cara de una ficha que se transforma lleva SU nombre en la clave.
                if (p.token() != null && p.token().hasBackFace()) {
                    final String back = p.token().getImageKey(true);
                    put(keys, scriptOf(back), back);
                }
            }
        }
        inPlay = keys.isEmpty() ? null : new InPlay(me.getId(), Map.copyOf(keys));
    }

    private static PlayerView first(final Iterable<PlayerView> players) {
        final java.util.Iterator<PlayerView> it = players.iterator();
        return it.hasNext() ? it.next() : null;
    }

    /** El mazo de tu asiento en esa partida, o null (una repeticion, el invitado en red). */
    public static Deck seatDeck(final forge.game.Game game, final Iterable<PlayerView> mine) {
        final PlayerView me = game == null || mine == null ? null : first(mine);
        final forge.game.player.Player seat = me == null ? null : game.getPlayer(me);
        return seat == null || seat.getRegisteredPlayer() == null ? null : seat.getRegisteredPlayer().getDeck();
    }

    /**
     * Lo mismo, sacando el mazo del asiento de la partida: asi vale para todos
     * los modos sin que cada uno lo diga (la Quest monta la suya por su
     * cuenta). El invitado en red no tiene partida, y va con el arte de siempre.
     *
     * @return las claves elegidas: quien pinta tiene que pedir su impresion
     *         exacta ({@code CardImages.wantExactToken})
     */
    public static Collection<String> playIn(final forge.game.Game game, final Iterable<PlayerView> mine) {
        try {
            final PlayerView me = game == null || mine == null ? null : first(mine);
            Deck deck = seatDeck(game, mine);
            // Para probarlo sin montar un mazo: -Dneo.tokenArt="w_1_1_soldier|MSH|3".
            final String forced = System.getProperty("neo.tokenArt");
            if (forced != null && deck != null) {
                deck = new Deck(deck);
                deck.getTags().add(TAG + forced);
            }
            play(deck, me);
        } catch (final RuntimeException e) {
            // Es adorno: no puede impedir que empiece una partida.
            inPlay = null;
        }
        final InPlay now = inPlay;
        return now == null ? List.of() : now.keys().values();
    }

    private static void put(final Map<String, String> keys, final String name, final String key) {
        if (name != null && key != null) {
            keys.put(name, key);
        }
    }

    /**
     * La clave con la que se pinta esa carta: la elegida si es una ficha TUYA y
     * tu mazo tiene una puesta; si no, la misma que llega. Se llama en cada
     * refresco: sin nada elegido no hace nada.
     */
    public static String keyFor(final CardView card, final String key) {
        final InPlay now = inPlay;
        if (now == null || card == null || key == null || !key.startsWith(ImageKeys.TOKEN_PREFIX)) {
            return key;
        }
        final PlayerView owner = card.getOwner();
        if (owner == null || owner.getId() != now.owner()) {
            return key;
        }
        final String name = scriptOf(key);
        final String picked = name == null ? null : now.keys().get(name);
        return picked == null ? key : picked;
    }

    // ---------------------------------------------------------------
    // La imagen EXACTA
    // ---------------------------------------------------------------
    //
    // ⚠️ ImageKeys.getImageFile cae a la imagen generica de la ficha
    // (tokens/<nombre>.jpg, la que baja TokenArtDownload) para CUALQUIER
    // impresion: con las fichas descargadas, todas las del selector salian con
    // el mismo dibujo y la elegida no se pedia nunca. Las que alguien ha
    // elegido, o esta mirando para elegir, piden la suya.

    private static final Set<String> EXACT = ConcurrentHashMap.newKeySet();

    /** Apunta que de esa ficha se quiere su impresion y no la generica. true si es nueva. */
    public static boolean wantExact(final String imageKey) {
        return imageKey != null && imageKey.startsWith(ImageKeys.TOKEN_PREFIX) && EXACT.add(printingPart(imageKey));
    }

    public static boolean wantsExact(final String imageKey) {
        return imageKey != null && !EXACT.isEmpty() && imageKey.startsWith(ImageKeys.TOKEN_PREFIX)
                && EXACT.contains(printingPart(imageKey));
    }

    /** Ficha, expansion y numero: lo que decide la foto. El cuarto tramo ("|1", "|2") no. */
    private static String printingPart(final String imageKey) {
        final String[] parts = imageKey.split("\\|");
        return parts.length < 4 ? imageKey : parts[0] + "|" + parts[1] + "|" + parts[2];
    }

    /** La impresion de esa clave entre las de la lista, o null. */
    public static Printing find(final List<Printing> printings, final String imageKey) {
        for (final Printing p : printings) {
            if (imageKey != null && printingPart(p.imageKey()).equals(printingPart(imageKey))) {
                return p;
            }
        }
        return null;
    }

    /** La imagen de ESA impresion en el disco (bajada o propia), o null. */
    public static File exactFile(final String imageKey) {
        for (final String ext : new String[] {".jpg", ".png"}) {
            final File f = OwnImage.target(imageKey, ext);
            if (f != null && f.isFile()) {
                return f;
            }
        }
        return null;
    }

    /** Las fichas que crea una carta, sus emblemas y sus recordatorios, uno por guion: clave de su imagen -> carta. */
    public static Map<String, CardView> tokensOf(final forge.item.PaperCard card) {
        final Map<String, CardView> out = new LinkedHashMap<>();
        final List<CardView> all = new ArrayList<>(CardTokens.of(card));
        all.addAll(CardTokens.emblemsOf(card, true));
        for (final CardView t : all) {
            final String key = t.getCurrentState() == null ? null : t.getCurrentState().getImageKey(null);
            final String script = scriptOf(key);
            if (script != null) {
                out.putIfAbsent(script, t);
            }
        }
        return out;
    }
}
