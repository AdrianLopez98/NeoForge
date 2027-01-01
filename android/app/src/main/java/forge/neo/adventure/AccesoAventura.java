package forge.neo.adventure;

import forge.adventure.player.AdventurePlayer;
import forge.card.ColorSet;
import forge.deck.Deck;
import forge.item.PaperCard;
import forge.neo.deck.DeckContext;

import java.util.List;

/**
 * LA UNICA PUERTA A LA COLECCION DEL PERSONAJE, Y POR QUE ESTA EN ESTE PAQUETE.
 *
 * {@code AdventureDeckContext} - el que sabe que cartas tienes, cuantas copias
 * te caben y donde se guarda el mazo del Adventure - vive en el proyecto de
 * escritorio y es <b>de paquete</b>: ni la clase ni su constructor ni
 * {@code currentDeck()} son publicos.  Desde {@code forge.neo.android.aventura}
 * no se puede ni nombrar.
 *
 * <p>Asi que esta clase se declara en <b>su</b> paquete, que es lo que da
 * acceso.  <b>No copia ni una linea suya</b>: solo lo construye y lo devuelve,
 * que es exactamente lo que pide la regla 2.2 - referenciar, no duplicar.
 * Reimplementar aqui esas 273 lineas de logica de coleccion seria una segunda
 * copia que se queda atras en silencio.
 *
 * <p>Esta en Java y no en Kotlin a proposito: el acceso de paquete es una regla
 * del lenguaje Java y aqui se esta usando tal cual, sin depender de como lo
 * traduzca otro compilador.
 *
 * <p>Si algun dia el escritorio renombra o mueve esa clase, <b>esto no compila</b>
 * - que es como tiene que enterarse uno, y no jugando.
 */
public final class AccesoAventura {

    private AccesoAventura() {
    }

    /** El contexto de coleccion del personaje que hay abierto. */
    public static DeckContext contextoDe(final AdventurePlayer player) {
        return new AdventureDeckContext(player);
    }

    /**
     * El mazo que se esta editando.
     *
     * @param contexto el que devolvio {@link #contextoDe}
     * @return su mazo, o null si ese contexto no es de la Aventura
     */
    public static Deck mazoDe(final DeckContext contexto) {
        return contexto instanceof AdventureDeckContext
                ? ((AdventureDeckContext) contexto).currentDeck() : null;
    }

    // ---------------------------------------------------------------------
    // EL MAZO DE SALIDA DE COMMANDER.  Lo mismo, y por lo mismo.
    //
    // `StarterDeck` tambien es de paquete, y su logica -las cinco listas de
    // comandantes de EDHREC que van dentro del jar, el generador de mazos de
    // Forge, el bracket 2, las 39 tierras- es exactamente la que hace falta
    // aqui.  Lo unico suyo que NO vale es como ENSENYA los tres comandantes,
    // que es JavaFX; esa pantalla es la que se escribe en Compose.
    // ---------------------------------------------------------------------

    /** Tres comandantes al azar de los mas jugados de ese color. */
    public static List<PaperCard> comandantesDeSalida(final ColorSet color) {
        return StarterDeck.options(color);
    }

    /** Otros tres, sin repetir los ya vistos (Discord, 01-11-2026: "reroll"). */
    public static List<PaperCard> otrosTresComandantes(final ColorSet color,
                                                       final java.util.Collection<PaperCard> vistos) {
        return StarterDeck.reroll(color, vistos);
    }

    /**
     * Cualquier comandante de ese color que case con lo buscado ("elegir el mio");
     * con {@code todosLosColores}, de cualquier identidad.
     */
    public static List<PaperCard> buscarComandantes(final ColorSet color, final String texto,
                                                    final boolean todosLosColores) {
        return StarterDeck.search(color, texto, todosLosColores);
    }

    /** El mazo completo alrededor de ese comandante, o null si no ha salido. */
    public static Deck mazoDeSalida(final PaperCard comandante, final ColorSet color) {
        return StarterDeck.generate(comandante, color);
    }

    /** Cambia el mazo fijo del personaje por el generado, y ajusta su coleccion. */
    public static void ponerMazoDeSalida(final AdventurePlayer player, final Deck generado) {
        StarterDeck.apply(player, generado);
    }

    /**
     * Si la senal {@code onLoad} viene de crear un mundo y no de cargarlo.
     *
     * Hay que preguntarlo **dentro** del propio {@code onLoad}: mira la pila de
     * llamadas.  Sin esto, abrir una partida guardada tambien ofreceria elegir
     * comandante, y cambiaria el mazo de una aventura empezada.
     */
    public static boolean vieneDeMundoNuevo() {
        return StarterDeck.fromNewWorld();
    }

    // ---------------------------------------------------------------------
    // CUANDO CONSEGUISTE CADA CARTA (decision 238).  `AcquiredLedger` es el
    // registro del escritorio, y tambien de paquete: sin el, "Lo ultimo
    // conseguido" no tenia ninguna hora y ordenaba por nombre.
    // ---------------------------------------------------------------------

    /** Arranca el registro. Una vez por proceso: llamarlo mas no hace nada. */
    public static void armarRegistroDeCartas() {
        AcquiredLedger.arm();
    }

    /**
     * Pone el registro al dia ya.  <b>En el hilo de libGDX</b>, que es donde se
     * tocan las cartas del jugador.
     */
    public static void registroAlDia() {
        AcquiredLedger.syncNow();
    }
}
