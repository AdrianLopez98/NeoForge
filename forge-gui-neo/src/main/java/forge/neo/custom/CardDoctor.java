package forge.neo.custom;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import forge.StaticData;
import forge.card.CardRules;
import forge.card.CardType;
import forge.card.ICardFace;
import forge.card.mana.ManaCostShard;
import forge.deck.Deck;
import forge.game.Game;
import forge.game.GameRules;
import forge.game.GameType;
import forge.game.Match;
import forge.game.card.Card;
import forge.game.keyword.Keyword;
import forge.game.player.RegisteredPlayer;
import forge.game.spellability.SpellAbility;
import forge.game.trigger.Trigger;
import forge.item.PaperCard;
import forge.neo.NeoText;

/**
 * <b>¿Esta bien escrita esta carta?</b> Lo que se mira antes de dejar guardarla.
 *
 * <p>El lector de Forge se traga en silencio casi todo lo que no entiende: una linea
 * suelta, una habilidad que no existe ({@code K:Volar}), un coste ("uno rojo") o un
 * parametro mal escrito ({@code NumCrds$}), que deja la carta haciendo otra cosa. Por
 * eso se repasa linea a linea, y ademas se monta de verdad en una partida de usar y
 * tirar, que es donde salta un efecto que no existe.
 *
 * <p>Java puro, en el jar: lo comparte Android.
 */
public final class CardDoctor {

    private CardDoctor() {
    }

    /** Algo que decir de la carta. Un error no deja guardar; un aviso si. */
    public static final class Problem {
        public final boolean error;
        public final String key;
        private final Object[] args;

        Problem(final boolean error, final String key, final Object... args) {
            this.error = error;
            this.key = key;
            this.args = args;
        }

        public String text() {
            return NeoText.get("custom.problem." + key, args);
        }

        @Override
        public String toString() {
            return (error ? "ERROR " : "aviso ") + key + " " + List.of(args);
        }
    }

    /** Las lineas que lee Forge en una carta de una sola cara. */
    private static final Set<String> KEYS = Set.of("Name", "ManaCost", "Types", "PT", "K", "A", "T", "S", "R",
            "SVar", "Oracle", "Text", "Colors", "Loyalty", "Defense", "AI", "DeckHints", "DeckNeeds", "DeckHas",
            "DeckRule");
    /** Las que Forge lee pero son de cartas de dos caras o de otros juegos: aqui no. */
    private static final Set<String> TWO_FACED = Set.of("ALTERNATE", "AlternateMode", "CopyFaceFrom", "MeldPair",
            "Variant");

    private static final Pattern PARAM = Pattern.compile("(?:^|\\|)\\s*([A-Za-z][A-Za-z0-9]*)\\$");
    private static final Pattern LINK =
            Pattern.compile("(?:Execute|SubAbility|ReplaceWith|TrueSubAbility|FalseSubAbility|RepeatSubAbility)\\$\\s*([A-Za-z0-9]+)");
    private static final Pattern NUMBER = Pattern.compile("-?\\d{1,3}|\\*|\\d+\\+\\*|\\*\\+\\d+|X");

    /** Todo lo que hay que decir de esta carta, menos el nombre (eso es {@link CustomCards#nameProblem}). */
    public static List<Problem> check(final CustomCard card) {
        final List<Problem> out = new ArrayList<>();
        final List<String> script = card.script();
        if (card.advanced == null) {
            buttons(card, out);
        }
        lines(card, script, out);
        // Sin nombre no se puede montar, y de eso ya avisa quien mira el nombre.
        if (out.stream().noneMatch(p -> p.error) && !card.cardName().isBlank()) {
            engine(script, out);
        }
        return out;
    }

    public static boolean canSave(final List<Problem> problems) {
        return problems.stream().noneMatch(p -> p.error);
    }

    private static void buttons(final CustomCard card, final List<Problem> out) {
        if (card.isSpell() && card.powers.isEmpty()) {
            // Un conjuro que no hace nada: casi seguro que se le ha olvidado.
            out.add(new Problem(true, "spellEmpty"));
        }
        if (card.cost.isBlank() && !card.kind.equals("Land")) {
            // Sin coste no es que sea gratis: es que NO se puede lanzar.
            out.add(new Problem(true, "noCost"));
        }
        for (final CardPower p : card.powers) {
            if (!CardPower.whenFor(card.isSpell(), card.isCreature()).contains(p.when)
                    || !CardPower.whatFor(p.when).contains(p.what)) {
                out.add(new Problem(true, "powerKind", p.text()));
            } else if (!card.isCreature() && p.what.aboutSelf()) {
                out.add(new Problem(true, "selfNotCreature", p.text()));
            } else if (p.when == CardPower.When.PAY && !p.tap && p.mana.isBlank()) {
                out.add(new Problem(true, "payNothing", p.text()));
            } else if (p.when == CardPower.When.PAY) {
                costTokens(p.mana, out);
            }
        }
    }

    private static void costTokens(final String cost, final List<Problem> out) {
        if (cost.isBlank()) {
            return;
        }
        for (final String s : cost.trim().split("\\s+")) {
            boolean ok = s.matches("\\d{1,3}");
            if (!ok) {
                try {
                    ok = s.matches("[WUBRGCXSP0-9/]{1,5}") && ManaCostShard.parseNonGeneric(s) != null;
                } catch (final RuntimeException e) {
                    ok = false;
                }
            }
            if (!ok) {
                out.add(new Problem(true, "cost", s));
                return;
            }
        }
    }

    private static void lines(final CustomCard card, final List<String> script, final List<Problem> out) {
        final Set<String> svars = new HashSet<>();
        for (final String line : script) {
            if (line.startsWith("SVar:")) {
                final String rest = line.substring(5);
                final int c = rest.indexOf(':');
                svars.add(c < 0 ? rest : rest.substring(0, c));
            }
        }
        boolean creature = false;
        boolean pt = false;
        boolean types = false;
        boolean castable = false;
        for (final String line : script) {
            final int c = line.indexOf(':');
            final String key = c < 0 ? "" : line.substring(0, c);
            final String value = c < 0 ? "" : line.substring(c + 1).trim();
            if (TWO_FACED.contains(c < 0 ? line.trim() : key)) {
                out.add(new Problem(true, "twoFaces", line));
                continue;
            }
            if (!KEYS.contains(key)) {
                out.add(new Problem(true, "line", cut(line)));
                continue;
            }
            switch (key) {
                case "ManaCost":
                    if (!value.equals("no cost")) {
                        castable = true;
                        costTokens(value, out);
                    }
                    break;
                case "Types":
                    types = true;
                    creature = types(value, out);
                    break;
                case "PT":
                    pt = true;
                    final String[] n = value.split("/", -1);
                    if (n.length != 2 || !NUMBER.matcher(n[0].trim()).matches()
                            || !NUMBER.matcher(n[1].trim()).matches()) {
                        out.add(new Problem(true, "pt", value));
                    }
                    break;
                case "K":
                    if (!knownKeyword(value)) {
                        out.add(new Problem(true, "keyword", cut(value)));
                    }
                    break;
                case "A": case "T": case "S": case "R": case "SVar":
                    final String body = key.equals("SVar") && value.indexOf(':') >= 0
                            ? value.substring(value.indexOf(':') + 1) : value;
                    params(body, out);
                    final Matcher m = LINK.matcher(body);
                    while (m.find()) {
                        if (!svars.contains(m.group(1))) {
                            out.add(new Problem(true, "svar", m.group(1)));
                        }
                    }
                    break;
                default:
                    break;
            }
        }
        if (!types) {
            out.add(new Problem(true, "types", ""));
        }
        if (creature && !pt) {
            out.add(new Problem(true, "ptMissing"));
        }
        if (card.advanced != null && !castable && types
                && !String.valueOf(CustomCard.value(script, "Types")).contains("Land")) {
            out.add(new Problem(false, "noCost"));
        }
    }

    /** @return si es una criatura */
    private static boolean types(final String value, final List<Problem> out) {
        final CardType type;
        try {
            type = CardType.parse(value, false);
        } catch (final RuntimeException e) {
            out.add(new Problem(true, "types", value));
            return false;
        }
        if (!type.getCoreTypes().iterator().hasNext()) {
            out.add(new Problem(true, "types", value));
            return false;
        }
        for (final String sub : type.getSubtypes()) {
            // Un tipo inventado vale (es su carta), pero no cuenta como el de verdad:
            // "Dragón" no es "Dragon", y nada que mire dragones lo va a ver.
            if (!CardType.isASubType(sub)) {
                out.add(new Problem(false, "subtype", sub));
            }
        }
        return type.isCreature();
    }

    private static boolean knownKeyword(final String value) {
        if (Vocabulary.get().keywords.contains(value)) {
            return true;
        }
        final int c = value.indexOf(':');
        final String head = c < 0 ? value : value.substring(0, c);
        try {
            return Keyword.getInstance(value).getKeyword() != Keyword.UNDEFINED
                    || c > 0 && Vocabulary.get().keywordHeads.contains(head);
        } catch (final RuntimeException e) {
            return false;
        }
    }

    private static void params(final String body, final List<Problem> out) {
        final Matcher m = PARAM.matcher(body);
        while (m.find()) {
            if (!Vocabulary.get().params.contains(m.group(1))) {
                out.add(new Problem(true, "param", m.group(1)));
            }
        }
    }

    private static String cut(final String s) {
        return s.length() <= 60 ? s : s.substring(0, 60) + "…";
    }

    /** La carta, montada en una partida de usar y tirar: ahi salta un efecto que no existe. */
    private static void engine(final List<String> script, final List<Problem> out) {
        try {
            final CardRules rules = CardRules.fromScript(script);
            final List<RegisteredPlayer> players = new ArrayList<>();
            for (int i = 0; i < 2; i++) {
                players.add(new RegisteredPlayer(new Deck()).setPlayer(new forge.ai.LobbyPlayerAi("doctor" + i, null)));
            }
            final Game game = new Match(new GameRules(GameType.Constructed), players, "doctor").createGame();
            final Card c = Card.fromPaperCard(new PaperCard(rules, CustomCards.EDITION, forge.card.CardRarity.Rare),
                    game.getPlayers().get(0));
            for (final SpellAbility sa : c.getSpellAbilities()) {
                chain(sa);
            }
            for (final Trigger t : c.getTriggers()) {
                chain(t.ensureAbility());
            }
            c.getStaticAbilities().forEach(s -> s.toString());
            // Las ordenes que se montan al usarse (SubAbility, ReplaceWith) tambien.
            for (final Map.Entry<String, String> v : rules.getMainPart().getVariables()) {
                if (v.getValue().startsWith("DB$")) {
                    chain(forge.game.ability.AbilityFactory.getAbility(v.getValue(), c));
                }
            }
        } catch (final Throwable t) {
            Throwable root = t;
            while (root.getCause() != null && root.getCause() != root) {
                root = root.getCause();
            }
            out.add(new Problem(true, "engine", cut(String.valueOf(root.getMessage()))));
        }
    }

    private static void chain(final SpellAbility first) {
        for (SpellAbility sa = first; sa != null; sa = sa.getSubAbility()) {
            // Quien la usa: sin eso, describir "pon un contador" revienta por nada.
            sa.setActivatingPlayer(sa.getHostCard().getController());
            sa.getDescription();
            sa.getStackDescription();
        }
    }

    /**
     * Las palabras que usan las cartas de verdad: que parametros y que habilidades
     * existen. Sale de lo que ya hay en memoria, la primera vez que se comprueba una
     * carta, asi que las que traiga Forge entran solas.
     */
    static final class Vocabulary {
        final Set<String> params = new HashSet<>();
        final Set<String> keywords = new HashSet<>();
        final Set<String> keywordHeads = new HashSet<>();

        private static Vocabulary instance;

        static synchronized Vocabulary get() {
            if (instance == null) {
                instance = new Vocabulary();
            }
            return instance;
        }

        private Vocabulary() {
            for (final ICardFace face : StaticData.instance().getCommonCards().getAllFaces()) {
                add(face.getAbilities());
                add(face.getTriggers());
                add(face.getStaticAbilities());
                add(face.getReplacements());
                if (face.getKeywords() != null) {
                    for (final String k : face.getKeywords()) {
                        keywords.add(k);
                        final int c = k.indexOf(':');
                        if (c > 0) {
                            keywordHeads.add(k.substring(0, c));
                        }
                    }
                }
                if (face.getVariables() != null) {
                    face.getVariables().forEach(v -> add(v.getValue()));
                }
            }
        }

        private void add(final Iterable<String> lines) {
            if (lines != null) {
                lines.forEach(this::add);
            }
        }

        private void add(final String line) {
            final Matcher m = PARAM.matcher(line);
            while (m.find()) {
                params.add(m.group(1));
            }
        }
    }
}
