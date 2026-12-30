package forge.neo.card;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import forge.StaticData;
import forge.card.ICardFace;
import forge.game.card.Card;
import forge.game.card.CardView;
import forge.item.PaperCard;
import forge.item.PaperToken;

/**
 * <b>Las fichas que crea una carta</b>, para ensenyarlas al ampliarla fuera de
 * una partida — la enciclopedia, el constructor (Discord, 23-10-2026: <i>"it
 * would be nice if this extended detail view (including created tokens) be
 * available in the Card Encyclopedia"</i>). Asi se ve si su imagen esta sin
 * tener que jugar la carta.
 *
 * <p>No hay reglas nuestras: se LEE el guion de la carta. Dos formas de crear
 * una ficha cubren casi todas: un guion de ficha ({@code TokenScript$
 * w_1_1_soldier,...}, que da la ficha de su expansion en {@code TokenDb}) y
 * copiar una carta por su nombre ({@code DefinedName$ Gingerbrute}, con la
 * imagen que buscaria la partida: {@code StaticData.getOtherImageKey} +
 * {@link TokenKeys}). Lo que se crea de otra manera (investigar, amasar...)
 * no sale: mejor no ensenyar una ficha que ensenyar una equivocada.
 *
 * <p>En el jar: la usan el escritorio ({@code CardZoom}) y NeoForge Android.
 */
public final class CardTokens {

    private CardTokens() {
    }

    private static final Pattern SCRIPT = Pattern.compile("TokenScript\\$\\s*([^|]+)");
    private static final Pattern NAMED = Pattern.compile("CopyPermanent.*?DefinedName\\$\\s*([^|]+)");

    /**
     * Las que el motor crea sin nombrarlas en el guion: el efecto (o la palabra
     * clave) las lleva escritas dentro. Sin esto, un Thraben Inspector "no
     * creaba" ninguna ficha. De {@code InvestigateEffect}, {@code AmassEffect}...
     * y de {@code CardFactoryUtil}.
     */
    private static final Map<Pattern, String> IMPLICIT = new java.util.LinkedHashMap<>();
    static {
        IMPLICIT.put(Pattern.compile("\\$\\s*Investigate\\b"), "c_a_clue_draw");
        IMPLICIT.put(Pattern.compile("\\$\\s*Incubate\\b"), "incubator_c_0_0_a_phyrexian");
        IMPLICIT.put(Pattern.compile("\\$\\s*Endure\\b"), "w_x_x_spirit");
        IMPLICIT.put(Pattern.compile("\\$\\s*Recruit\\b"), "w_1_1_human_soldier");
        IMPLICIT.put(Pattern.compile("^Afterlife\\b"), "wb_1_1_spirit_flying");
        IMPLICIT.put(Pattern.compile("^Fabricate\\b"), "c_1_1_a_servo");
        IMPLICIT.put(Pattern.compile("^For Mirrodin\\b"), "r_2_2_rebel");
        IMPLICIT.put(Pattern.compile("^Job select\\b"), "c_1_1_hero");
        IMPLICIT.put(Pattern.compile("^Living Weapon\\b"), "b_0_0_phyrexian_germ");
        IMPLICIT.put(Pattern.compile("^Mobilize\\b"), "r_1_1_warrior");
    }
    /** "Amass Zombies" crea el Ejercito de ese tipo; "Empower Jace", el planeswalker. */
    private static final Pattern TYPED = Pattern.compile("\\$\\s*(Amass|Empower)\\b.*?\\bType\\$\\s*([A-Za-z]+)");

    /** Las fichas de esta carta, ya listas para pintar; vacio si no crea ninguna que se sepa. */
    public static List<CardView> of(final PaperCard card) {
        final List<CardView> out = new ArrayList<>();
        if (card == null || card.getRules() == null) {
            return out;
        }
        final Set<String> scripts = new LinkedHashSet<>();
        final Set<String> named = new LinkedHashSet<>();
        collect(linesOf(card), scripts, named);
        final StaticData data = StaticData.instance();
        for (final String script : scripts) {
            try {
                PaperToken t = data.getAllTokens().getToken(script, card.getEdition());
                if (t == null) {
                    t = data.getAllTokens().getToken(script);
                }
                if (t != null) {
                    out.add(CardView.getCardForUi(t));
                }
            } catch (final RuntimeException e) {
                // Un guion raro no puede romper la carta ampliada.
            }
        }
        for (final String name : named) {
            try {
                final PaperCard copied = data.getCommonCards().getCard(name);
                if (copied == null) {
                    continue;
                }
                final Card c = Card.fromPaperCard(copied, null);
                final String tokenName = name.replace(",", "").replace(" ", "_").toLowerCase(Locale.ROOT);
                c.getCurrentState().setImageKey(TokenKeys.complete(
                        data.getOtherImageKey(tokenName, card.getEdition())));
                out.add(c.getView());
            } catch (final RuntimeException e) {
                // Igual.
            }
        }
        return out;
    }

    /** Los guiones de las fichas que crea esta carta, esten o no en la base de fichas. */
    public static Set<String> scriptsOf(final PaperCard card) {
        final Set<String> scripts = new LinkedHashSet<>();
        if (card != null && card.getRules() != null) {
            collect(linesOf(card), scripts, new LinkedHashSet<>());
        }
        return scripts;
    }

    /** Todos los renglones del guion, de todas sus caras. */
    private static List<String> linesOf(final PaperCard card) {
        final List<String> out = new ArrayList<>();
        for (final ICardFace face : card.getRules().getAllFaces()) {
            if (face == null) {
                continue;
            }
            final List<Iterable<String>> parts = new ArrayList<>();
            parts.add(face.getAbilities());
            parts.add(face.getTriggers());
            parts.add(face.getStaticAbilities());
            parts.add(face.getReplacements());
            parts.add(face.getKeywords());
            for (final Iterable<String> part : parts) {
                if (part != null) {
                    part.forEach(out::add);
                }
            }
            for (final Map.Entry<String, String> v : face.getVariables()) {
                out.add(v.getValue());
            }
        }
        return out;
    }

    // ---------------------------------------------------------------
    // Emblemas y cartas recordatorio (Discord, 24-12-2026: "can we get the same
    // for emblems and/or reminder cards (The Ring, On an Adventure, etc.) too?")
    // ---------------------------------------------------------------

    private static final Pattern EMBLEM = Pattern.compile("(?:^|\\|)\\s*Name\\$\\s*(Emblem[^|]*)");
    private static final Pattern EMBLEM_IMAGE = Pattern.compile("\\|\\s*Image\\$\\s*([^|]+)");
    private static final Pattern EMBLEM_TEXT = Pattern.compile("emblem with \"(.+)\"");

    /** Una carta recordatorio: como se reconoce en el guion, su imagen en Forge y el nombre que le pone el motor. */
    private record Reminder(Pattern script, String image, String name, boolean shown) {
    }

    private static final List<Reminder> REMINDERS = List.of(
            new Reminder(Pattern.compile("\\$\\s*RingTemptsYou\\b"), "the_ring", "The Ring", true),
            new Reminder(Pattern.compile("\\$\\s*BecomeMonarch\\b"), "monarch", "The Monarch", true),
            new Reminder(Pattern.compile("\\$\\s*TakeInitiative\\b"), "initiative", "The Initiative", true),
            new Reminder(Pattern.compile("\\$\\s*Radiation\\b"), "radiation", "Radiation", true),
            new Reminder(Pattern.compile("^Ascend\\b"), "blessing", "City's Blessing", true),
            // Estas visten la carta boca abajo o de viaje: tienen arte que elegir,
            // pero en la carta ampliada no explican nada.
            new Reminder(Pattern.compile("^Foretell\\b"), "foretell", "Foretell", false),
            new Reminder(Pattern.compile("^(?:Morph|Megamorph)\\b"), "morph", "Morph", false),
            new Reminder(Pattern.compile("^Disguise\\b|\\$\\s*Cloak\\b"), "cloaked", "Cloaked", false),
            new Reminder(Pattern.compile("\\$\\s*Manifest(?:Dread)?\\b"), "manifest", "Manifest", false));

    /**
     * Los emblemas que da esta carta y las cartas recordatorio que saca (el
     * Anillo, el Monarca...), con la imagen que les pone el motor.
     *
     * @param all tambien las que solo visten otra carta (Morph, De aventura...):
     *            para elegir su arte, no para ensenyarlas al ampliar
     */
    public static List<CardView> emblemsOf(final PaperCard card, final boolean all) {
        final Map<String, CardView> out = new java.util.LinkedHashMap<>();
        if (card == null || card.getRules() == null) {
            return List.of();
        }
        final Map<String, String[]> found = new java.util.LinkedHashMap<>();
        for (final String line : linesOf(card)) {
            if (line == null) {
                continue;
            }
            final Matcher m = EMBLEM.matcher(line);
            if (m.find()) {
                final String name = m.group(1).trim();
                final Matcher image = EMBLEM_IMAGE.matcher(line);
                final Matcher text = EMBLEM_TEXT.matcher(line);
                // Igual que EffectEffect: la imagen dicha, o el nombre hecho clave.
                found.putIfAbsent(TokenKeys.fixCase(image.find() ? image.group(1).trim()
                        : name.toLowerCase(Locale.ROOT).replace(" \u2014 ", "_").replace(",", "").replace(" ", "_")),
                        new String[] {name, text.find() ? text.group(1) : ""});
            }
            for (final Reminder r : REMINDERS) {
                if ((all || r.shown()) && r.script().matcher(line).find()) {
                    found.putIfAbsent(r.image(), new String[] {r.name(), ""});
                }
            }
        }
        if (all && card.getRules().getSplitType() == forge.card.CardSplitType.Adventure) {
            found.putIfAbsent("adventure", new String[] {"On an Adventure", ""});
        }
        for (final Map.Entry<String, String[]> e : found.entrySet()) {
            try {
                out.put(e.getKey(), effectView(e.getValue()[0], e.getValue()[1], TokenKeys.complete(
                        StaticData.instance().getOtherImageKey(e.getKey(), card.getEdition()))));
            } catch (final RuntimeException ex) {
                // Un guion raro no puede romper la carta ampliada.
            }
        }
        return new ArrayList<>(out.values());
    }

    /** Una carta suelta que solo tiene nombre, texto e imagen: un emblema no es de ningun papel. */
    static CardView effectView(final String name, final String text, final String imageKey) {
        final Card c = new Card(-1, null);
        c.setName(name);
        c.setEmblem(true);
        c.setOracleText(text);
        c.setImageKey(imageKey);
        return c.getView();
    }

    private static void collect(final Iterable<String> lines, final Set<String> scripts, final Set<String> named) {
        if (lines == null) {
            return;
        }
        for (final String line : lines) {
            if (line == null) {
                continue;
            }
            final Matcher m = SCRIPT.matcher(line);
            while (m.find()) {
                for (final String s : m.group(1).split(",")) {
                    final String t = s.trim();
                    // Lo que no parece el nombre de un guion (una variable, "Remembered"...) no se busca.
                    if (!t.isEmpty() && t.equals(t.toLowerCase(Locale.ROOT)) && t.indexOf(' ') < 0) {
                        scripts.add(t);
                    }
                }
            }
            for (final Map.Entry<Pattern, String> i : IMPLICIT.entrySet()) {
                if (i.getKey().matcher(line).find()) {
                    scripts.add(i.getValue());
                }
            }
            final Matcher typed = TYPED.matcher(line);
            while (typed.find()) {
                final String type = typed.group(2).toLowerCase(Locale.ROOT);
                scripts.add("Amass".equals(typed.group(1)) ? "b_0_0_" + type + "_army" : "u_empower_" + type);
            }
            final Matcher n = NAMED.matcher(line);
            while (n.find()) {
                final String t = n.group(1).trim();
                if (!t.isEmpty()) {
                    named.add(t);
                }
            }
        }
    }
}
