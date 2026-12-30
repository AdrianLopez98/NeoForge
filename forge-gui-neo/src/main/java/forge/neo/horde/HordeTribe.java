package forge.neo.horde;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.TreeMap;
import java.util.regex.Pattern;

import forge.card.CardEdition;
import forge.card.CardRules;
import forge.item.PaperCard;
import forge.model.FModel;

/**
 * <b>La horda al azar de un tipo de criatura</b>: que cartas le tocan esta vez.
 *
 * <p>La idea es de Justin (Discord, 27-12-2026), de su addon de hordas. Las
 * fichas y la portada son fijas ({@code tribes.txt}); las cartas se sortean de
 * todas las de Magic en cada partida, asi que nunca es la misma.
 *
 * <p>No vale cualquiera: la Horda revela y juega gratis sin decidir nada, no
 * tiene mana y su biblioteca es su vida. {@link #fits} deja fuera lo que ahi no
 * hace nada (X, defensores), lo que se la carga sola (mantenimientos que no
 * puede pagar, "sacrificala a menos que...") y lo que se baraja (la curaria sin fin).
 *
 * <p>Sin JavaFX y sin API que Android no tenga en la 26.
 */
final class HordeTribe {

    /** De las cartas, cuantas no son criaturas, como mucho. */
    private static final double SPELLS = 0.12;
    /** Por encima de esto, una revelacion decide la partida. */
    private static final int MAX_CMC = 7;

    /** Se baraja en la biblioteca (su vida), o necesita que alguien pague. */
    private static final Pattern BAD = Pattern.compile("(?is).*("
            + "shuffles? (it|them|[^.]*graveyard)[^.]*librar"
            + "|cumulative upkeep|\\becho\\b"
            + "|at the beginning of your (upkeep|end step), (sacrifice|you lose|return [^.]*owner's hand)"
            + "|unless you pay|can't attack|enters (the battlefield )?tapped"
            + "|you lose the game|lose the game|skip your"
            + ").*");

    private static final String LAND = "(lands?|plains|islands?|swamps?|mountains?|forests?)";

    /**
     * Lo que se la carga sola o la gasta en balde (Discord, 29-12-2026: Mold Demon, que
     * pide dos pantanos o se muere, y la Horda no tiene tierras): sacrificarla "a menos
     * que", costes de mas al lanzarla (gratis no los quita), pedir tierras, volverse a la
     * mano, no enderezarse, y perder vidas o cartas de la biblioteca, que es su vida.
     * Se lleva entre un 2 y un 9 % de cada tipo.
     */
    private static final Pattern USELESS = Pattern.compile("(?is).*("
            + "sacrifice [^.]*\\bunless|sacrifices? [^.]*\\b" + LAND + "\\b"
            + "|as an additional cost to cast this"
            + "|you control no " + LAND + "\\b|unless you control (a|an|two|three|another) [^.]*\\b" + LAND + "\\b"
            + "|return [^.]*you control to (its|their) owner's hand"
            + "|doesn't untap during your untap step"
            + "|you lose [^.]*life|deals [^.]*damage to you\\b"
            + "|\\bmill (a|an|one|two|three|four|five|six|x|that many|\\d+)\\b"
            + "|top [^.]*of your library into your graveyard"
            + ").*");

    /** "{3}, {T}: Create..." */
    private static final Pattern PAID = Pattern.compile("(?is).*\\{[0-9XWUBRG]\\}[^.\n]*:.*");

    private HordeTribe() {
    }

    /**
     * Las cartas de una horda de {@code type}: {@code count} en total, de una o
     * dos copias cada una (si el tipo tiene pocas, mas).
     */
    static Map<String, Integer> cards(final String type, final int count, final Random random) {
        // Cuanto pesa cada una en el sorteo (ver weight).
        final Map<String, Double> weights = new TreeMap<>();
        final List<String> single = new ArrayList<>();
        final List<String> spells = new ArrayList<>();
        // "Elves you control", "Other Elf creatures", "Elf creature token": lo que ayuda a los suyos.
        final Pattern helps = Pattern.compile("(?is).*\\b" + plural(type) + "\\b[^.]*(you control|creatures? (tokens?|get)).*");
        for (final PaperCard c : FModel.getMagicDb().getCommonCards().getUniqueCards()) {
            final CardRules r = c.getRules();
            if (!fits(c, r)) {
                continue;
            }
            if (r.getType().isCreature()) {
                if (r.getType().hasCreatureType(type) && r.getIntPower() > 0 && r.getIntToughness() > 0) {
                    weights.put(c.getName(), weight(r, helps));
                    if (r.getType().isLegendary()) {
                        single.add(c.getName());
                    }
                }
            } else if (!r.getType().isPlaneswalker() && !r.getType().hasSubtype("Aura")
                    && !r.getType().hasSubtype("Equipment") && !r.getType().isBattle()
                    && r.getOracleText().contains(type.substring(0, type.length() - 1))
                    && helps.matcher(r.getOracleText()).matches() && !needsMana(r)) {
                spells.add(c.getName());
            }
        }
        if (weights.isEmpty()) {
            throw new IllegalStateException("no hay criaturas de tipo " + type);
        }
        // Por nombre (el TreeMap), no como vengan de la base: la misma semilla da
        // siempre la misma horda.
        Collections.sort(spells);
        final List<String> creatures = draw(weights, random);
        Collections.shuffle(spells, random);
        final Map<String, Integer> out = new LinkedHashMap<>();
        int left = count;
        final int wanted = Math.min(spells.size(), (int) Math.round(count * SPELLS));
        for (int i = 0; i < wanted; i++) {
            out.put(spells.get(i), 1);
            left--;
        }
        // Una de cada y, si no llega, otra vuelta: las legendarias solo una vez.
        while (left > 0) {
            boolean added = false;
            for (final String name : creatures) {
                if (left == 0) {
                    break;
                }
                if (out.containsKey(name) && single.contains(name)) {
                    continue;
                }
                out.merge(name, 1, Integer::sum);
                added = true;
                left--;
            }
            if (!added) {
                out.merge(creatures.get(0), left, Integer::sum);
                left = 0;
            }
        }
        return out;
    }

    /**
     * Cuanto pesa una criatura en el sorteo. A partes iguales la horda salia
     * floja: la mayoria de las de un tipo son de una o dos manas, y como aqui
     * todo es gratis eso es medio turno perdido. Medido con la IA: con las
     * elfas a partes iguales se ganaba 15 de 20, y con las nueve de siempre 6
     * o 7 de 14.
     */
    private static double weight(final CardRules r, final Pattern helps) {
        final int cmc = Math.max(1, Math.min(6, r.getManaCost().getCMC()));
        // La que mejora a las suyas es la que convierte veinte fichas en un ejercito.
        final String text = r.getOracleText();
        final boolean lord = helps.matcher(text).matches() && text.matches("(?is).*\\bget \\+[1-9].*");
        return cmc * cmc * (lord ? 6 : 1);
    }

    /** Todas, en un orden al azar en el que las que mas pesan suelen ir delante. */
    private static List<String> draw(final Map<String, Double> weights, final Random random) {
        final Map<String, Double> key = new HashMap<>();
        for (final Map.Entry<String, Double> e : weights.entrySet()) {
            key.put(e.getKey(), Math.log(1 - random.nextDouble()) / e.getValue());
        }
        final List<String> out = new ArrayList<>(weights.keySet());
        out.sort(Comparator.comparing(key::get, Comparator.reverseOrder()));
        return out;
    }

    /**
     * Si la jugaria mal o para nada, por lo que dice la carta. Vale para cualquier
     * carta que no sea tierra: con ella se avisa al hacerse una horda ({@link MyHordes}).
     */
    static boolean useless(final CardRules r) {
        if (r.getManaCost().isNoCost() || r.getManaCost().countX() > 0 || r.getAiHints().getRemAIDecks()) {
            return true;
        }
        final String text = r.getOracleText();
        return text == null || text.toLowerCase(Locale.ROOT).contains("defender") || BAD.matcher(text).matches()
                || USELESS.matcher(text).matches();
    }

    /** Si la Horda sabe jugarla: se revela y se lanza gratis, sin nadie que decida. */
    static boolean fits(final PaperCard c, final CardRules r) {
        if (useless(r) || r.isCustom() || r.getType().isLand() || c.getName().startsWith("A-")
                || r.getManaCost().getCMC() > MAX_CMC) {
            return false;
        }
        final CardEdition ed = FModel.getMagicDb().getEditions().get(c.getEdition());
        return ed != null && ed.getType() != CardEdition.Type.FUNNY;
    }

    /** Un artefacto o encantamiento que hace lo suyo pagando: la Horda no tiene mana. */
    private static boolean needsMana(final CardRules r) {
        return r.getType().isPermanent() && PAID.matcher(r.getOracleText()).matches();
    }

    /** El tipo en singular o en plural, como sale en las cartas. */
    private static String plural(final String type) {
        return type.endsWith("f") ? "(" + type + "|" + type.substring(0, type.length() - 1) + "ves)" : type + "s?";
    }
}
