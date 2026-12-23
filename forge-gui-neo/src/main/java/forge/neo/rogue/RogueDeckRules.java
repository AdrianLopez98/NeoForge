package forge.neo.rogue;

import forge.gamemodes.rogue.RogueIO;
import forge.gamemodes.rogue.RogueRun;
import forge.item.PaperCard;
import forge.localinstance.achievements.RogueCommanderAchievements;
import forge.neo.ascent.AscentDecks;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

/**
 * Las reglas del mazo DURANTE una run, como las aplica Forge en
 * {@code CEditorRogue} (forge-gui-desktop) y, desde Forge #13023,
 * {@code RogueDeckEdits} y {@code RogueRun.basicLands} (forge-gui):
 * <ul>
 *   <li>tierras basicas: las que quieras, de la edicion del comandante y de
 *       sus colores (y Wastes si es incoloro o el mazo las lleva);</li>
 *   <li>quitar una carta que no es tierra basica gasta un credito de
 *       eliminacion, y sin creditos no se puede;</li>
 *   <li>deshacer devuelve la carta y el credito;</li>
 *   <li>cada anyadir, quitar y deshacer se guarda en el acto; al salir del editor, guardar y
 *       evaluar logros.</li>
 * </ul>
 * Y una nuestra: cambiar el arte de una carta ({@link #switchPrinting}).
 * Sin JavaFX: la pantalla solo llama. Ver {@link RogueSources}.
 */
public final class RogueDeckRules {

    /** {@code art} no nulo: se cambio el arte de {@code copies} copias, de {@code card} a {@code art}. */
    private record Undo(boolean add, PaperCard card, int credits, PaperCard art, int copies) {
        Undo(final boolean add, final PaperCard card, final int credits) {
            this(add, card, credits, null, 0);
        }
    }

    private final RogueRun run;
    private final Deque<Undo> undo = new ArrayDeque<>();

    public RogueDeckRules(final RogueRun run) {
        this.run = run;
    }

    /**
     * Las basicas que se pueden anyadir (el pool infinito). Desde Forge #13023
     * lo calcula el propio {@code RogueRun}, para las dos interfaces de Forge.
     */
    public List<PaperCard> basicLands() {
        if (run.getSelectedRogueDeck() == null || run.getSelectedRogueDeck().getStartDeck() == null
                || run.getSelectedRogueDeck().getStartDeck().getCommanders().isEmpty()) {
            return new ArrayList<>();
        }
        return run.basicLands();
    }

    /**
     * Anyadir una basica ({@code onAddItems}: solo basicas) y guardar, como
     * Forge desde #13023 ({@code RogueDeckEdits.added}).
     */
    public boolean add(final PaperCard card) {
        if (card == null || !card.getRules().getType().isBasicLand()) {
            return false;
        }
        run.getCurrentDeck().getMain().add(card);
        undo.push(new Undo(true, card, 0));
        RogueIO.saveRun(run);
        return true;
    }

    /** Si se puede quitar: una basica siempre; lo demas, con creditos. */
    public boolean canRemove(final PaperCard card) {
        if (card == null || !run.getCurrentDeck().getMain().contains(card)) {
            return false;
        }
        return card.getRules().getType().isBasicLand() || run.getRemovalCredits() > 0;
    }

    /** Quitar una ({@code onRemoveItems}): gasta un credito si no es basica, y guarda. */
    public boolean remove(final PaperCard card) {
        if (!canRemove(card)) {
            return false;
        }
        final int credits = card.getRules().getType().isBasicLand() ? 0 : 1;
        run.getCurrentDeck().getMain().remove(card);
        run.setRemovalCredits(run.getRemovalCredits() - credits);
        undo.push(new Undo(false, card, credits));
        RogueIO.saveRun(run);
        return true;
    }

    /**
     * Los artes de esa carta (Discord, 23-12-2026: <i>"add Change Card Art
     * option in Rogue Commander"</i>). Es solo el dibujo: Forge cuenta, premia
     * y filtra por NOMBRE, y la run guarda edicion y numero.
     */
    public List<PaperCard> printingsOf(final PaperCard card) {
        return AscentDecks.printingsOf(card);
    }

    /** Cuantas copias de esta impresion lleva el mazo, el comandante incluido. */
    public int copiesOf(final PaperCard card) {
        return AscentDecks.copiesOf(run.getCurrentDeck(), card);
    }

    /**
     * Cambia el arte y guarda. No gasta nada. Entra en la pila de deshacer
     * porque las otras dos apuntan a una IMPRESION: sin apuntarlo, deshacer un
     * anyadido despues de cambiarle el arte no encontraba la carta.
     */
    public int switchPrinting(final PaperCard from, final PaperCard to, final int copies) {
        final int changed = AscentDecks.switchPrinting(run.getCurrentDeck(), from, to, copies);
        if (changed > 0) {
            undo.push(new Undo(false, from, 0, from.isFoil() && !to.isFoil() ? to.getFoiled() : to, changed));
            RogueIO.saveRun(run);
        }
        return changed;
    }

    public boolean canUndo() {
        return !undo.isEmpty();
    }

    /** {@code undoLastRemoval}: deshace lo ultimo y guarda. */
    public void undo() {
        if (undo.isEmpty()) {
            return;
        }
        final Undo last = undo.pop();
        if (last.art() != null) {
            AscentDecks.switchPrinting(run.getCurrentDeck(), last.art(), last.card(), last.copies());
        } else if (last.add()) {
            run.getCurrentDeck().getMain().remove(last.card());
        } else {
            run.getCurrentDeck().getMain().add(last.card());
            run.setRemovalCredits(run.getRemovalCredits() + last.credits());
        }
        RogueIO.saveRun(run);
    }

    /**
     * Al salir del editor ({@code canSwitchAway}): guardar y evaluar logros.
     * Se llama desde el hilo de la run, no el de JavaFX (los logros avisan).
     */
    public void leave() {
        RogueIO.saveRun(run);
        RogueCommanderAchievements.getInstance().evaluateRunAchievements(run);
    }
}
