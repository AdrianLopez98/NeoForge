package forge.neo.match;

import forge.MulliganDefs;
import forge.game.card.CardCollection;
import forge.game.card.CardCollectionView;

/**
 * EL MULLIGAN AMISTOSO: cuantas veces quieras, y siempre a siete.
 *
 * <p>Pedido en Discord (06-10-2026): <i>"Some groups don't care how many times
 * you mulligan"</i>. Es una regla de la casa de Commander, y el motor no la
 * trae: sus cinco reglas son un {@code enum} ({@code MulliganDefs.MulliganRule})
 * y {@code MulliganService} elige la clase con un {@code switch}. No se le
 * puede anyadir una sexta sin tocar Forge.
 *
 * <p>Asi que se juega con <b>London</b> — barajar y robar siete — y lo que se
 * quita es lo unico que la hace cara: devolver cartas al fondo. Eso lo pide el
 * motor a cada jugador por su controlador ({@code tuckCardsViaMulligan}), y el
 * del jugador, que ya envolvemos ({@link SafeActions.Guarded}, debajo de
 * {@link ManaColor}), lo contesta con "ninguna". Tambien le dice a la pregunta
 * de "¿te quedas la mano?" que no va a costar nada.
 *
 * <p><b>Solo el jugador</b> (decision del autor, 06-10-2026): la IA sigue con
 * London normal. Hacerlo tambien para ella obligaba a envolverla antes de
 * repartir — su envoltorio llega en el {@code startGameHook}, que corre
 * despues de los mulligans — y no merecia la pena.
 *
 * <p>El tope lo pone el propio London: deja de ofrecer mulligan cuando habria
 * que devolver mas cartas de las que caben en la mano, o sea tras unos ocho.
 * Ocho manos nuevas de siete es "las que quieras" en la practica.
 *
 * <p>Compartida con Android por el jar.
 */
public final class FriendlyMulligan {

    /** El nombre en los ajustes ({@code mulliganRule}). No es de Forge. */
    public static final String RULE = "Friendly";

    /**
     * <b>El primero gratis</b> (Discord, 26-12-2026, clutchthee: <i>"first one is
     * free then you put one away every muly after that ... but not in a
     * 1v1"</i>): Forge solo lo da con tres jugadores o mas. Es London
     * devolviendo una menos ({@link FirstFree}). Tampoco es de Forge, y
     * tambien es solo para el jugador.
     */
    public static final String FIRST_FREE_RULE = "LondonFirstFree";

    /**
     * <b>Ascenso juega siempre London</b>, se tenga el ajuste que se tenga
     * (decision del autor, 06-10-2026). Con las semillas, una run se compara con la
     * de otros con el mismo codigo, y un mulligan gratis — o el Vancouver de
     * otro — seria jugar con otras reglas. Lo aplican {@code NeoMatchUI.openView}
     * (con {@code Ending.ASCENT}) y el {@code AndroidMatchUI} de los nodos.
     */
    public static final String ASCENT_RULE = "London";

    private static volatile boolean active;
    private static volatile boolean firstFree;

    private FriendlyMulligan() {
    }

    /**
     * La regla del motor para el valor del ajuste, y de paso enciende o apaga
     * la amistosa. Se llama al montar cada partida.
     */
    public static MulliganDefs.MulliganRule apply(final String setting) {
        active = RULE.equals(setting);
        firstFree = FIRST_FREE_RULE.equals(setting);
        return active || firstFree ? MulliganDefs.MulliganRule.London : MulliganDefs.GetRuleByName(setting);
    }

    public static boolean isActive() {
        return active;
    }


    /**
     * Cuantas hay que devolver con la regla del primero gratis. Uno por jugador
     * y partida: lleva la cuenta de si el motor YA lo regala.
     *
     * <p>Eso se le nota en lo que pide, sin copiar su condicion (tres jugadores,
     * Brawl, Rogue Commander...): si el primero es gratis, empieza pidiendo cero;
     * si no, uno. Asi con cuatro jugadores no salen dos gratis.
     */
    static final class FirstFree {
        private boolean fromEngine;

        int toReturn(final int engineAsks) {
            if (engineAsks == 0) {
                fromEngine = true;
            }
            return !firstFree || fromEngine ? engineAsks : engineAsks - 1;
        }
    }

    /**
     * Si el mulligan que se ofrece ahora no cuesta nada: con la amistosa, todos;
     * si no, el primero, cuando lo regala nuestra regla o el motor (la misma
     * condicion que {@code MulliganService.initializeMulligans}, que no la
     * publica: {@code mulligancheck} vigila que no se separen).
     */
    static boolean isFree(final int taken, final forge.game.Game game) {
        return active || taken == 0 && (firstFree || game.getPlayers().size() > 2
                || game.getRules().hasAppliedVariant(forge.game.GameType.Brawl)
                || game.getRules().getGameType() == forge.game.GameType.RogueCommander);
    }

    /**
     * "Este mulligan es gratis" para la pregunta de la mano, o {@code null}
     * (Discord, 27-12-2026: <i>"I still see the normal options there"</i>, con
     * el primero gratis ya puesto). El invitado de una sala no tiene el motor:
     * a el no le sale. Lo usa Android por el jar.
     */
    public static String freeNote(final forge.interfaces.IGameController controller) {
        try {
            // El de la interfaz es el original; el nuestro lo lleva el jugador (ManaColor).
            return controller instanceof forge.player.PlayerControllerHuman human && human.getPlayer() != null
                    && human.getPlayer().getController() instanceof SafeActions.Guarded guarded
                    && guarded.isOfferingFreeMulligan()
                    ? forge.neo.NeoText.get("mulligan.free") : null;
        } catch (final RuntimeException e) {
            return null;
        }
    }

    /** Lo que se le dice a la pregunta de quedarse la mano. */
    static int toReturn(final int engineSays) {
        return active ? 0 : engineSays;
    }

    // ---- solo pruebas (MulliganCheck) ----

    /** Cuantos mulligans mas tiene que pedir el humano sin preguntar; -1 fuera de una prueba. */
    private static final java.util.concurrent.atomic.AtomicInteger FORCED =
            new java.util.concurrent.atomic.AtomicInteger(-1);


    /** "H:cartas en mano" cada vez que se pregunta si quedarse la mano. */
    private static final java.util.List<String> PROMPTS =
            java.util.Collections.synchronizedList(new java.util.ArrayList<>());

    static void resetForTest(final int forcedHumanMulligans) {
        FORCED.set(forcedHumanMulligans);
        PROMPTS.clear();
        FREE.clear();
    }

    /** Si cada uno de esos mulligans se anuncio como gratis. */
    private static final java.util.List<Boolean> FREE =
            java.util.Collections.synchronizedList(new java.util.ArrayList<>());

    static java.util.List<Boolean> freeForTest() {
        synchronized (FREE) {
            return new java.util.ArrayList<>(FREE);
        }
    }

    static java.util.List<String> promptsForTest() {
        synchronized (PROMPTS) {
            return new java.util.ArrayList<>(PROMPTS);
        }
    }

    /**
     * Se apunta la mano que se esta mirando y, si la prueba lo pide, se
     * contesta "mulligan" sin preguntar. {@code null} = que conteste quien toque.
     */
    static Boolean noteKeepPrompt(final forge.game.player.Player p, final boolean free) {
        if (FORCED.get() < 0) {
            return null; // fuera de una prueba: ni se apunta
        }
        PROMPTS.add("H:" + p.getCardsIn(forge.game.zone.ZoneType.Hand).size());
        FREE.add(free);
        return FORCED.getAndUpdate(n -> Math.max(0, n - 1)) > 0 ? Boolean.FALSE : null;
    }

    /** {@code null} = que conteste el motor como siempre. */
    static CardCollectionView tuck(final int cardsToReturn) {
        if (!active) {
            return null;
        }
        if (cardsToReturn > 0) {
            System.out.println("[neo] mulligan amistoso: no se devuelve ninguna de " + cardsToReturn);
        }
        return new CardCollection();
    }
}
