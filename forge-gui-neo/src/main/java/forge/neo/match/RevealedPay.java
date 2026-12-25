package forge.neo.match;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import forge.game.Game;
import forge.game.ability.AbilityUtils;
import forge.game.card.Card;
import forge.game.card.CardCollectionView;
import forge.game.card.CardView;
import forge.game.spellability.SpellAbility;

/**
 * "¿Quieres pagar 4 vidas?"... ¿por que carta?
 *
 * <p><b>De donde sale esto.</b> Discord, 25-12-2026, con Protection Racket:
 * <i>"any way of displaying what was revealed for the choice instead of having
 * to go back to battlefield then view the log?"</i>. El efecto revela una
 * carta y DESPUES cobra: pagar o no depende entero de cual ha salido, y la
 * pregunta solo ensenyaba el encantamiento. Igual Sword-Point Diplomacy,
 * Moonlight Bargain, Wand of Denial o Lim-Dul's Vault.
 *
 * <p>El motor no manda esas cartas con la pregunta (solo los objetivos). Aqui
 * se juntan dos cosas que si sabe: lo ultimo que le ha ensenyado a ESTE
 * jugador ({@link #note}) y las cartas de las que habla el efecto que cobra.
 * Solo sale lo que esta en las dos: <b>nunca se ensenya una carta que el
 * jugador no haya visto ya</b>.
 *
 * <p>Sin JavaFX: Android lo usa por el jar, dentro de {@link CostConfirm}.
 */
final class RevealedPay {

    private final Set<Integer> seen = new HashSet<>();
    private Game game;
    private int turn = -1;

    /** Lo que se le acaba de ensenyar al jugador. Manda lo ultimo: lo de antes ya no es lo que se cobra. */
    void note(final Game g, final CardCollectionView cards) {
        seen.clear();
        game = g;
        turn = g == null ? -1 : g.getPhaseHandler().getTurn();
        if (cards != null) {
            for (final Card c : cards) {
                seen.add(c.getId());
            }
        }
    }

    /** Las cartas ya vistas de las que habla este cobro; vacia si no es un "salvo que pagues" de lo revelado. */
    List<Card> of(final Game g, final SpellAbility sa) {
        final List<Card> out = new ArrayList<>();
        if (seen.isEmpty() || sa == null || sa.getHostCard() == null || !sa.hasParam("UnlessCost")
                || g != game || g.getPhaseHandler().getTurn() != turn) {
            return out;
        }
        if (sa.hasParam("Defined")) {
            add(out, AbilityUtils.getDefinedCards(sa.getHostCard(), sa.getParam("Defined"), sa));
        }
        if (out.isEmpty()) {
            add(out, sa.getHostCard().getRemembered());
        }
        return out;
    }

    private void add(final List<Card> out, final Iterable<?> from) {
        for (final Object o : from) {
            if (o instanceof Card c && seen.contains(c.getId()) && c.getPaperCard() != null
                    && out.stream().noneMatch(x -> x.getId() == c.getId())) {
                out.add(c);
            }
        }
    }

    /**
     * Las vistas para pintarlas: sueltas, hechas de la carta en papel. La de la
     * partida sigue en la biblioteca, oculta otra vez en cuanto acaba el revelado.
     */
    static List<CardView> views(final List<Card> cards) {
        final List<CardView> out = new ArrayList<>();
        for (final Card c : cards) {
            out.add(CardView.getCardForUi(c.getPaperCard()));
        }
        return out;
    }

    static String names(final List<Card> cards) {
        final List<String> out = new ArrayList<>();
        for (final Card c : cards) {
            out.add(c.getTranslatedName());
        }
        return String.join(", ", out);
    }
}
