package forge.neo.custom;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Random;

import forge.card.ColorSet;
import forge.deck.CardPool;
import forge.deck.Deck;
import forge.deck.DeckFormat;
import forge.item.PaperCard;
import forge.neo.NeoSettings;
import forge.util.MyRandom;

/**
 * <b>«Que salgan en todos lados»</b> (Ana, 28-12-2026): con el ajuste encendido, las
 * cartas creadas aparecen tambien en los sobres y en los mazos al azar de los rivales.
 * Apagado de fabrica, y apagado aqui no se hace NADA: ni una tirada de dado.
 *
 * <p>No se meten en la base de datos comun de Forge, que seria lo corto: de alli salen
 * tambien las recompensas de Ascenso y los codigos para compartir drafts, que tienen que
 * dar lo mismo a todo el mundo, y las reglas de que cartas son legales. En vez de eso se
 * cambian unas pocas cartas de lo que ya ha salido, y solo en lo que no lleva codigo.
 */
public final class CustomEverywhere {

    private static final String KEY = "custom.everywhere";
    /** De cada cuantos sobres trae uno una carta tuya. */
    private static final int ONE_IN = 3;
    /** Como mucho, estas cartas tuyas distintas en un mazo de rival. */
    private static final int PER_DECK = 3;

    private CustomEverywhere() {
    }

    public static boolean isOn() {
        return Boolean.parseBoolean(NeoSettings.get(KEY, "false"));
    }

    public static void set(final boolean on) {
        NeoSettings.set(KEY, String.valueOf(on));
        NeoSettings.save();
    }

    /** Si ahora mismo hay algo que meter. */
    public static boolean active() {
        return isOn() && !CustomCards.forPacks().isEmpty();
    }

    /**
     * Los comandantes para EMPEZAR una Quest o una Liga, con los tuyos delante (Nemhain,
     * Discord, 31-12-2026). Los mazos de los rivales y Ascenso siguen pidiendo la lista de
     * siempre. Con el ajuste apagado devuelve la misma lista, sin copiarla.
     */
    public static List<PaperCard> withCommanders(final List<PaperCard> offered) {
        if (!active()) {
            return offered;
        }
        final List<PaperCard> out = new ArrayList<>();
        for (final PaperCard c : CustomCards.forPacks()) {
            if (DeckFormat.Commander.isLegalCommander(c.getRules()) && !c.getRules().canBeBackground()) {
                out.add(c);
            }
        }
        if (out.isEmpty()) {
            return offered;
        }
        out.addAll(offered);
        return out;
    }

    /**
     * Un sobre recien abierto: a veces, una de sus cartas pasa a ser una tuya. No toca las
     * tierras basicas ni cambia cuantas cartas hay.
     */
    public static void intoPack(final List<PaperCard> pack) {
        if (pack == null || pack.size() < 5 || !active()) {
            return;
        }
        final Random r = MyRandom.getRandom();
        if (r.nextInt(ONE_IN) != 0) {
            return;
        }
        final List<PaperCard> mine = CustomCards.forPacks();
        for (int tries = 0; tries < 20; tries++) {
            final int at = r.nextInt(pack.size());
            final PaperCard old = pack.get(at);
            if (!old.getRules().getType().isBasicLand() && !CustomCards.isMine(old)) {
                pack.set(at, mine.get(r.nextInt(mine.size())));
                return;
            }
        }
    }

    /**
     * El mazo generado para un rival: alguna carta tuya de sus colores, en el sitio de una
     * parecida (criatura por criatura y de coste parecido), con las mismas copias.
     */
    public static Deck intoDeck(final Deck deck, final DeckFormat format) {
        if (deck == null || !active()) {
            return deck;
        }
        final Random r = MyRandom.getRandom();
        final List<PaperCard> mine = new ArrayList<>(CustomCards.forPacks());
        Collections.shuffle(mine, r);
        final CardPool main = deck.getMain();
        byte identity = 0;
        if (deck.getCommanders().isEmpty()) {
            for (final Map.Entry<PaperCard, Integer> e : main) {
                identity |= e.getKey().getRules().getColor().getColor();
            }
        } else {
            for (final PaperCard c : deck.getCommanders()) {
                identity |= c.getRules().getColorIdentity().getColor();
            }
        }
        final ColorSet colours = ColorSet.fromMask(identity);
        int done = 0;
        for (final PaperCard card : mine) {
            if (done >= PER_DECK) {
                break;
            }
            if (!colours.containsAllColorsFrom(card.getRules().getColorIdentity().getColor())
                    || card.getRules().getType().isLand() || format != null && !format.isLegalCard(card)
                    || main.countByName(card.getName()) > 0) {
                continue;
            }
            final PaperCard out = nearest(main, card);
            if (out == null) {
                continue;
            }
            final int n = main.count(out);
            main.remove(out, n);
            main.add(card, n);
            done++;
        }
        return deck;
    }

    private static PaperCard nearest(final CardPool main, final PaperCard card) {
        PaperCard best = null;
        int gap = Integer.MAX_VALUE;
        for (final Map.Entry<PaperCard, Integer> e : main) {
            final PaperCard c = e.getKey();
            if (c.getRules().getType().isLand() || CustomCards.isMine(c)
                    || c.getRules().getType().isCreature() != card.getRules().getType().isCreature()) {
                continue;
            }
            final int g = Math.abs(c.getRules().getManaCost().getCMC() - card.getRules().getManaCost().getCMC());
            if (g < gap) {
                gap = g;
                best = c;
            }
        }
        return best;
    }
}
