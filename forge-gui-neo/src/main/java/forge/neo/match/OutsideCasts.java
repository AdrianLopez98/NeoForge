package forge.neo.match;

import java.util.ArrayList;
import java.util.List;

import forge.ai.PlayerControllerAi;
import forge.game.card.Card;
import forge.game.card.CardView;
import forge.game.keyword.Keyword;
import forge.game.player.Player;
import forge.game.spellability.SpellAbility;
import forge.game.staticability.StaticAbility;
import forge.game.zone.ZoneType;

/**
 * Lo que el motor sabe <b>lanzar</b> desde fuera de la mano pero se olvida de
 * <b>publicar</b>.
 *
 * <p>Las interfaces saben que se puede lanzar desde el cementerio o el exilio
 * por {@code PlayerView.getFlashback()}, que sale de
 * {@code PlayerZone.OwnCardsActivationFilter}. Ese filtro conoce flashback,
 * retrace, jump-start, escape, disturb, el presagio y la aventura... y se deja
 * dos mecanismos que {@code GameActionUtil} si sabe lanzar:
 *
 * <ul>
 *   <li><b>Lo planeado</b> (Plot, OTJ), en el exilio. Reportado en itch.io el
 *       27-09-2026 (Sunbird's Invocation con Make Your Own Luck).</li>
 *   <li><b>El caos</b> (Mayhem, SPM), en el cementerio. Reportado en itch.io el
 *       28-09-2026 (Spider-Islanders).</li>
 *   <li><b>Armonizar</b> (Harmonize, TDM: 12 cartas) y <b>"Beam me up"</b>
 *       (Open Communications), en el cementerio. Reportado el 30-09-2026
 *       (Nature's Rhythm): el visor decia "25 cartas se pueden lanzar desde
 *       aqui" y justo esa no.</li>
 *   <li><b>"Lanzala desde tu cementerio como aventura"</b> al morir
 *       (Hildibrand Manderville y Mosswood Dreadknight), en el cementerio.
 *       Discord, 26-12-2026. Los tres de arriba ya los publica Forge
 *       (dic. 2026); este no.</li>
 * </ul>
 *
 * <p>En los dos casos la carta se veia y no habia forma de jugarla, porque el
 * visor solo deja tocar lo de esa lista. Regla de oro: no se toca el filtro;
 * se pregunta a la carta del motor con <b>las mismas condiciones</b> que
 * {@code GameActionUtil}, copiadas aqui y en ningun otro sitio. El dia que
 * Forge los meta en su lista, esto sobra y no estorba.
 *
 * <p>La usan las dos interfaces: {@code NeoMatchUI} en el escritorio y
 * {@code AndroidMatchUI} en Android, que la recibe por el jar (su regla 2.2:
 * el codigo compartido no se copia). Por eso nada de API de Java que Android
 * no tenga en la 26. Y la vigilan {@code PlotCheck} y {@code MayhemCheck}.
 *
 * <p>Lee el {@code Card} vivo del motor: solo en partida local (el invitado en
 * red no tiene {@code Game}), y mejor desde el hilo del motor.
 */
public final class OutsideCasts {

    private OutsideCasts() {
    }

    /**
     * {@code GameActionUtil}, rama "Mayhem": en el cementerio, con Mayhem,
     * descartada y llegada este turno. El momento ("timing rules still
     * apply") no entra: eso lo decide el motor al lanzarla.
     */
    public static boolean mayhem(final Card c) {
        return c != null && c.isInZone(ZoneType.Graveyard)
                && c.hasKeyword(Keyword.MAYHEM)
                && c.wasDiscarded() && c.enteredThisTurn();
    }

    /**
     * {@code GameActionUtil}, ramas "Harmonize" y "Beam me up": en el
     * cementerio y con la palabra clave. Nada mas: ni que haya llegado este
     * turno ni que se descartara. Lo que cueste (girar una criatura para
     * rebajar, devolver una a la mano) y el momento lo decide el motor al
     * lanzarla. La unica rama que el motor descarta ("Harmonize" sin coste
     * propio en una carta sin coste de mana) no la tiene ninguna carta.
     */
    public static boolean graveyardKeyword(final Card c) {
        return c != null && c.isInZone(ZoneType.Graveyard)
                && (c.hasKeyword(Keyword.HARMONIZE) || c.hasKeyword(Keyword.BEAM_ME_UP));
    }

    /** Lo que se puede lanzar desde el cementerio y el motor no publica. */
    public static boolean fromGraveyard(final Card c) {
        return mayhem(c) || graveyardKeyword(c);
    }

    /**
     * {@code GameActionUtil}, rama "Plotted": planeada, en el exilio, tuya,
     * no llegada este turno, y tu puedes lanzar a velocidad de conjuro.
     */
    public static boolean plotted(final Card c, final Player activator) {
        return c != null && activator != null && c.isPlotted()
                && c.isInZone(ZoneType.Exile)
                && activator.equals(c.getOwner())
                && !c.enteredThisTurn()
                && activator.canCastSorcery();
    }

    /**
     * <b>"Puedes lanzarla desde tu cementerio como aventura"</b>. El permiso es
     * de la cara de aventura ({@code Affected$ Card.IsRemembered+Adventure}) y
     * la carta esta en el cementerio con la otra, asi que el motor no lo apunta
     * en {@code mayPlay} ni la publica; al clicarla si lo encuentra, porque
     * mira la carta ya vuelta. Se busca el efecto que la recuerda, en tu zona
     * de mando: solo lee, vale desde cualquier hilo como lo demas de aqui.
     */
    public static boolean asAdventure(final Card c) {
        if (c == null || !c.isAdventureCard() || !c.isInZone(ZoneType.Graveyard) || c.getOwner() == null) {
            return false;
        }
        for (final Card effect : c.getOwner().getCardsIn(ZoneType.Command)) {
            if (!effect.isRemembered(c)) {
                continue;
            }
            for (final StaticAbility st : effect.getStaticAbilities()) {
                if (st.hasParam("MayPlay") && st.getParamOrDefault("Affected", "").contains("+Adventure")
                        && "Graveyard".equals(st.getParam("AffectedZone"))) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * De esas, las que se pueden lanzar <b>y pagar</b> ahora. Pregunta al
     * motor: SOLO en el hilo de la partida ({@code SafeActions.Guarded}, al
     * empezar la prioridad). Va por el canal de {@link TapToPay}: brilla, sale
     * junto a la mano y el pase automatico no se la salta. Nunca lanza.
     */
    public static List<CardView> payableAdventures(final Player p) {
        final List<CardView> out = new ArrayList<>();
        if (p == null) {
            return out;
        }
        try {
            for (final Card c : p.getCardsIn(ZoneType.Graveyard)) {
                if (!asAdventure(c)) {
                    continue;
                }
                p.runWithController(() -> {
                    for (final SpellAbility sa : c.getAllPossibleAbilities(p, true)) {
                        if (sa.isSpell() && NewlyCastable.affordable(sa, p)) {
                            out.add(c.getView());
                            return;
                        }
                    }
                }, new PlayerControllerAi(p.getGame(), p, p.getOriginalLobbyPlayer()));
            }
        } catch (final RuntimeException e) {
            System.out.println("[neo] no se pudo mirar la aventura del cementerio: " + e);
        }
        return out;
    }

    /**
     * Las cartas de {@code player} que se pueden lanzar ahora por uno de esos
     * caminos: lo que {@code getFlashback()} se deja.
     */
    public static List<Card> missedBy(final Player player) {
        final List<Card> out = new ArrayList<>();
        if (player == null) {
            return out;
        }
        for (final Card c : player.getCardsIn(ZoneType.Graveyard)) {
            if (fromGraveyard(c) || asAdventure(c)) {
                out.add(c);
            }
        }
        for (final Card c : player.getCardsIn(ZoneType.Exile)) {
            if (plotted(c, player)) {
                out.add(c);
            }
        }
        return out;
    }
}
