package forge.neo.custom;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import forge.StaticData;
import forge.item.PaperCard;
import forge.neo.card.CardText;

/**
 * Lo que hace el formulario del creador de cartas y no es pintar: igual en el PC y en
 * Android. Java puro.
 */
public final class CardForm {

    /** Los simbolos que se ponen con un toque. */
    public static final List<String> MANA = List.of("W", "U", "B", "R", "G", "C", "X");

    private static final Pattern SYMBOL = Pattern.compile("\\{([^}]*)\\}|\\d+|\\S");

    private CardForm() {
    }

    /** «2 W/U» → «2{W/U}»: lo normal junto, y entre llaves lo que lleva barra. */
    public static String shownCost(final String engine) {
        final StringBuilder sb = new StringBuilder();
        for (final String s : engine.trim().split("\\s+")) {
            sb.append(s.length() > 1 && !s.matches("\\d+") ? "{" + s + "}" : s);
        }
        return sb.toString();
    }

    /** Lo que escribe el jugador («2wu», «{2}{W/U}», «2 W U») como lo quiere Forge («2 W U»). */
    public static String engineCost(final String typed) {
        final List<String> out = new ArrayList<>();
        final Matcher m = SYMBOL.matcher(typed);
        while (m.find()) {
            final String s = m.group(1) != null ? m.group(1).trim() : m.group();
            if (!s.isEmpty()) {
                out.add(s.toUpperCase(Locale.ROOT));
            }
        }
        return String.join(" ", out);
    }

    /** Un efecto con otra eleccion: lo que ya no encaje pasa a lo primero que encaje. */
    public static CardPower fix(final CardPower.When when, final CardPower.What wanted, final int number,
                                final String arg, final String mana, final boolean tap,
                                final boolean may) {
        final List<CardPower.What> can = CardPower.whatFor(when);
        final CardPower.What what = can.contains(wanted) ? wanted : can.get(0);
        final List<String> args = args(what);
        final String a = args.isEmpty() ? "" : args.contains(arg) ? arg : args.get(0);
        final boolean pays = when == CardPower.When.PAY;
        return new CardPower(when, what, number, a, pays ? mana : "", pays && (tap || mana.isBlank()), may);
    }

    /** Las fichas o las habilidades entre las que elige ese efecto; vacia si no elige. */
    public static List<String> args(final CardPower.What what) {
        return what.needsToken() ? CardPower.TOKENS : what.needsKeyword() ? CardPower.KEYWORDS : List.of();
    }

    public static String argName(final CardPower.What what, final String arg) {
        return what.needsToken() ? CardPower.tokenName(arg) : CardPower.keywordName(arg);
    }

    /** Lo que se puede elegir para ese momento en esa carta. */
    public static List<CardPower.What> choices(final CustomCard card, final CardPower.When when) {
        final List<CardPower.What> can = new ArrayList<>(CardPower.whatFor(when));
        if (!card.isCreature()) {
            can.removeIf(CardPower.What::aboutSelf);
        }
        return can;
    }

    /** Al cambiar de tipo, los efectos que ya no valen pasan al primero que valga; lo demas se queda. */
    public static void tidy(final CustomCard card) {
        final List<CardPower.When> ok = CardPower.whenFor(card.isSpell(), card.isCreature());
        for (int i = 0; i < card.powers.size(); i++) {
            final CardPower p = card.powers.get(i);
            final CardPower.When when = ok.contains(p.when) ? p.when : ok.get(0);
            final CardPower.What what = choices(card, when).contains(p.what) ? p.what : choices(card, when).get(0);
            card.powers.set(i, fix(when, what, p.number, p.arg, p.mana, p.tap, p.may));
        }
    }

    /** Un efecto nuevo, para empezar por algo. */
    public static void addPower(final CustomCard card) {
        card.powers.add(new CardPower(CardPower.whenFor(card.isSpell(), card.isCreature()).get(0),
                CardPower.What.DRAW, 1, "", "", false));
    }

    /**
     * El guion que se edita a mano, sin el nombre (que va en su casilla).
     */
    public static String handText(final CustomCard card) {
        return card.advanced == null ? "" : card.advanced.replaceFirst("(?m)^Name:.*(\\R|$)", "");
    }

    /** Lo que ha escrito a mano. Si pega un guion entero, manda el nombre que traiga. */
    public static void setHandText(final CustomCard card, final String text) {
        final String before = card.cardName();
        final Matcher own = Pattern.compile("(?m)^Name:(.*)$").matcher(text);
        card.advanced = text;
        card.rename(own.find() ? own.group(1).trim() : before);
    }

    /** Las cartas de Magic con eso en el nombre (en ingles o en tu idioma), para partir de una. */
    public static List<PaperCard> search(final String typed, final int most) {
        final String q = typed.trim().toLowerCase(Locale.ROOT);
        final List<PaperCard> out = new ArrayList<>();
        if (q.length() < 2) {
            return out;
        }
        for (final PaperCard c : StaticData.instance().getCommonCards().getUniqueCards()) {
            if (c.getName().toLowerCase(Locale.ROOT).contains(q)
                    || CardText.nameOf(c).toLowerCase(Locale.ROOT).contains(q)) {
                out.add(c);
            }
        }
        // Las que empiezan por lo escrito, delante.
        out.sort(Comparator.comparing((PaperCard c) -> !CardText.nameOf(c).toLowerCase(Locale.ROOT).startsWith(q))
                .thenComparing(CardText::nameOf));
        return new ArrayList<>(out.subList(0, Math.min(most, out.size())));
    }

    /** Una carta nueva a partir de esa, o null si es de las que no se pueden copiar. */
    public static CustomCard startFrom(final PaperCard real) {
        final String script = CustomCards.realScript(real);
        return script == null ? null : CustomCard.fromReal(script);
    }

    /** Lo que le falta para poderse guardar. {@code before} es el nombre que tenia, o null si es nueva. */
    public static List<CardDoctor.Problem> check(final CustomCard card, final String before) {
        final List<CardDoctor.Problem> found = new ArrayList<>();
        final CardDoctor.Problem name = CustomCards.nameProblem(card.cardName(), before);
        if (name != null) {
            found.add(name);
        }
        found.addAll(CardDoctor.check(card));
        return found;
    }

    /** «Criatura legendaria — Dragon», con los tipos en el idioma del jugador. */
    public static String typeLine(final CustomCard card) {
        if (card.advanced != null) {
            return handTypeLine(CustomCard.value(card.script(), "Types"));
        }
        final String base = forge.neo.NeoText.get((card.legendary ? "custom.legend." : "custom.kind.")
                + (card.artifact && card.isCreature() ? "artifactCreature" : card.kind));
        return card.subtypes.isBlank() ? base : base + " — " + card.subtypes.trim();
    }

    /** Los tipos con texto propio (`custom.kind.*`). */
    private static final java.util.Set<String> HAND_KINDS = java.util.Set.of(
            "Creature", "Instant", "Sorcery", "Artifact", "Enchantment", "Land", "artifactCreature");

    /** Lo mismo para una escrita a mano; en ingles si es un tipo que los botones no tienen. */
    private static String handTypeLine(final String written) {
        if (written == null || written.isBlank()) {
            return "";
        }
        final forge.card.CardType type = forge.card.CardType.parse(written.trim(), false);
        final java.util.Set<String> core = new java.util.TreeSet<>();
        type.getCoreTypes().forEach(c -> core.add(c.name()));
        final java.util.Set<String> supers = new java.util.TreeSet<>();
        type.getSupertypes().forEach(c -> supers.add(c.name()));
        final boolean legend = supers.remove("Legendary");
        final String kind = core.equals(java.util.Set.of("Artifact", "Creature")) ? "artifactCreature"
                : core.size() == 1 ? core.iterator().next() : "";
        if (!HAND_KINDS.contains(kind) || !supers.isEmpty()) {
            return type.toString().replace(" - ", " \u2014 ");
        }
        final String subs = String.join(" ", type.getSubtypes());
        return forge.neo.NeoText.get((legend ? "custom.legend." : "custom.kind.") + kind) + (subs.isEmpty() ? "" : " — " + subs);
    }

    /** El coste para dibujarlo, simbolo a simbolo; vacio en una tierra. */
    public static List<String> costSymbols(final CustomCard card) {
        final String c = CustomCard.value(card.script(), "ManaCost");
        final List<String> out = new ArrayList<>();
        if (c != null && !c.equals("no cost") && !c.isBlank()) {
            for (final String s : c.trim().split("\\s+")) {
                out.add(s.replace("/", ""));
            }
        }
        return out;
    }

    /** Fuerza y resistencia para dibujarlas, o null si no es una criatura. */
    public static String pt(final CustomCard card) {
        return CustomCard.value(card.script(), "PT");
    }

    /** Las reglas para dibujarla, aunque aun no tenga nombre; null si no se entiende. */
    public static forge.card.CardRules rules(final CustomCard card) {
        try {
            final List<String> script = new ArrayList<>(card.script());
            script.removeIf(l -> l.startsWith("Name:"));
            script.add(0, "Name:Card");
            return forge.card.CardRules.fromScript(script);
        } catch (final RuntimeException e) {
            return null;
        }
    }
}
