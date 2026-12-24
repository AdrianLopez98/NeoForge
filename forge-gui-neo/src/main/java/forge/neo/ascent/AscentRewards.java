package forge.neo.ascent;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

import forge.card.CardRarity;
import forge.card.ColorSet;
import forge.deck.Deck;
import forge.deck.DeckFormat;
import forge.deck.DeckSection;
import forge.item.PaperCard;
import forge.model.FModel;

/**
 * Que te llevas de cada nodo: las tres cartas, los creditos y la reliquia.
 *
 * <h2>Las tres cartas son el modo</h2>
 *
 * <p>Elegir <b>una de tres</b> despues de cada combate es el bucle entero: es
 * lo unico que hace que el mazo del final de la run no se parezca al del
 * principio, y por eso el mazo de salida es flojo a proposito
 * ({@link AscentSeedDeck}). Si las cartas ofrecidas no se notaran, no habria
 * modo.
 *
 * <h2>Y por eso suben de calidad nodo a nodo</h2>
 *
 * <p>El suelo son las <b>infrecuentes</b>: las comunes no se ofrecen. Por
 * encima, la rareza se <b>tira carta a carta</b> contra la altura de la run
 * ({@link AscentBattle#progress}), no contra el acto:
 *
 * <table>
 *   <tr><th></th><th>infrecuente</th><th>rara</th><th>mitica</th>
 *       <th>gamechanger</th></tr>
 *   <tr><th>primer nodo</th><td>65%</td><td>30%</td><td>5%</td><td>—</td></tr>
 *   <tr><th>mitad de la run</th><td>~33%</td><td>~43%</td><td>~20%</td>
 *       <td>~2%</td></tr>
 *   <tr><th>el jefe final</th><td>10%</td><td>55%</td><td>35%</td>
 *       <td>20%</td></tr>
 * </table>
 *
 * <p><b>Contra la altura y no contra el acto</b>, y eso es lo que se reporto
 * jugando (05-09-2026): <i>"practicamente en el piso 1 hasta el boss no he
 * mejorado apenas"</i>. Con la calidad atada al acto, los doce nodos de un acto
 * ofrecen lo mismo — mientras el rival, que si va por altura, sube en cada uno.
 *
 * <p><b>Y el 5% de mitica ya en el primer nodo no es un descuido</b>: es la
 * tirada de <i>Binding of Isaac</i>, donde la sala 1 puede darte un objeto que
 * cambia la partida. Sin ella, los primeros premios no tienen nada en juego.
 *
 * <p>Arriba del todo entran los <b>gamechangers</b>, que no son una lista
 * nuestra: es {@code res/lists/gamechangers.txt}, la que el motor usa para
 * calcular el bracket de un mazo de Commander — el mismo sistema con el que
 * {@link AscentSeedDeck} limita el mazo de salida.
 *
 * <h2>Lo que se ofrece se puede jugar</h2>
 *
 * <p>Las cartas se filtran por los colores que el mazo ya juega. En Commander
 * eso es una <b>regla</b> (la identidad del comandante), pero en Estandar es
 * una <b>decision nuestra</b> y conviene saber por que: un mazo de run son
 * treinta cartas con doce tierras de uno o dos colores, asi que una carta de un
 * tercer color no es "una opcion arriesgada", es una carta que no se puede
 * lanzar. Ofrecerla seria ofrecer dos opciones de tres.
 *
 * <p>Los incoloros entran siempre: valen en cualquier mazo, y son la unica
 * forma de que un artefacto bueno pueda salir en una run monocolor.
 *
 * <h2>Ni las reliquias ni las cartas raras del motor</h2>
 *
 * <p>El pozo sale de {@code getUniqueCards()}, que es el mismo del buscador del
 * deck builder: una impresion por carta. Las reliquias no estan ahi (son
 * {@link CardRarity#Special} y ademas lo comprueba {@code ascentcheck}), y las
 * cartas sin coste de mana — esquemas, planos, emblemas, avatares — se caen
 * solas al pedir rareza.
 */
public final class AscentRewards {

    private AscentRewards() {
    }

    /**
     * Cuantas cartas se ofrecen <b>por carta que te llevas</b>.
     *
     * <p>Tres, y no es un numero al azar: elegir 1 de 3 es el bucle del genero
     * entero. Lo que cambia entre modos no es esta proporcion sino cuantas
     * cartas te llevas — ver {@link #choices} y {@link AscentRun#cardBatch()}.
     */
    public static final int CHOICES = 3;

    /**
     * Cuantas cartas ensenya un nodo en ese modo: <b>3 en Estandar, 6 en
     * Commander</b>.
     *
     * <p>Es {@link #CHOICES} por lo que se lleva uno ({@link
     * AscentRun#cardBatch()}), asi que la <b>proporcion se mantiene</b>: sigue
     * siendo 1 de cada 3, solo que en Commander se hace dos veces. Doblar solo
     * las que te llevas sin doblar las ofrecidas habria hecho el premio mas
     * generoso Y menos interesante a la vez — con 2 de 3, elegir es casi
     * descartar.
     */
    public static int choices(final AscentRun.Mode mode) {
        return CHOICES * AscentRun.cardBatch(mode);
    }

    /** Creditos de un combate normal, por acto. */
    private static final int[] CREDITS_BY_ACT = {25, 40, 60};

    /** Lo que sube la calidad de las cartas de una mesa de cuatro, en altura de run. */
    static final double MELEE_CLIMB = 0.15;

    /** Y lo que multiplica sus creditos sobre los de un combate. */
    static final double MELEE_CREDITS = 1.5;

    // ------------------------------------------------------------------

    /** Cuantas reliquias ofrece un jefe para que elijas una. */
    public static final int RELIC_CHOICES = 3;

    /** Lo que da un nodo. */
    public static final class Reward {
        /** Las cartas entre las que elegir una. Vacia si el nodo no da cartas. */
        public final List<PaperCard> cards;
        /** Creditos, que se gastan en la tienda. */
        public final int credits;
        /**
         * Las reliquias del nodo. Vacia si no da ninguna.
         *
         * <p>Un <b>jefe ofrece {@link #RELIC_CHOICES} y eliges una</b> (decision
         * del autor, 02-09-2026): la reliquia de jefe es el salto con el que se
         * aguanta el acto siguiente, y darla al azar convierte el momento mas
         * importante de la run en una tirada. Los demas nodos dan una y ya.
         */
        public final List<AscentRelic> relics;
        /** Si hay que elegir una de las de arriba, o se llevan todas. */
        public final boolean chooseOne;
        /**
         * Cuantas de las cartas ofrecidas te puedes llevar.
         *
         * <p>1 en Estandar y <b>2 en Commander</b> ({@link
         * AscentRun#cardBatch()}): ahi el mazo es de 60 cartas y una sola no se
         * notaria. Cambiar por tierras gasta <b>una</b> de estas, asi que en
         * Commander se puede coger una carta y dos tierras, o cuatro tierras.
         */
        public final int picks;
        /**
         * Las tierras que se pueden coger <b>en vez de</b> una carta.
         *
         * <p>Van en el premio y no se piden aparte por la misma razon que todo
         * lo demas: sembradas con la clave del nodo, o sea que <b>no se pueden
         * rerodar</b> saliendo del juego y volviendo. Ver {@link #landsFor}.
         */
        public final List<PaperCard> lands;

        Reward(final List<PaperCard> cards, final int credits,
               final List<AscentRelic> relics, final boolean chooseOne, final int picks,
               final List<PaperCard> lands) {
            this.cards = Collections.unmodifiableList(cards);
            this.credits = credits;
            this.relics = Collections.unmodifiableList(relics);
            this.chooseOne = chooseOne;
            this.picks = picks;
            this.lands = Collections.unmodifiableList(lands);
        }

        /** La unica reliquia de un nodo que da una sola, o {@code null}. */
        public AscentRelic singleRelic() {
            return chooseOne || relics.isEmpty() ? null : relics.get(0);
        }

        @Override
        public String toString() {
            return cards.size() + " cartas (eliges " + picks + ") | " + credits + " creditos"
                    + (relics.isEmpty() ? ""
                    : " | " + relics.size() + (chooseOne ? " reliquias a elegir" : " reliquia"));
        }
    }

    /**
     * El premio de ese nodo.
     *
     * <p>Sembrado con la clave del nodo, igual que el rival
     * ({@link AscentBattle}): si se sorteara suelto, salir del juego antes de
     * elegir y volver daria otras tres cartas — o sea, tirar hasta que salga la
     * que quieres.
     */
    public static Reward of(final AscentRun run, final AscentNode node) {
        final Random rnd = rng(run, node);
        final int act = Math.max(1, Math.min(AscentRun.ACTS, run.getAct()));
        // La MISMA altura con la que AscentBattle calcula al rival: si el
        // premio subiera solo al cambiar de acto, los doce nodos de un acto
        // ofrecerian lo mismo mientras enfrente la cosa sube nodo a nodo — que
        // es justo lo que se reporto ("del piso 1 al jefe no he mejorado apenas").
        final double climb = AscentBattle.progress(act, node.getRow());
        // Cuantas te llevas. Las RELIQUIAS no escalan: una reliquia es una
        // pasiva permanente, no una carta del mazo — dos por jefe convertiria
        // el acto siguiente en un paseo, que es justo lo que playerEdge existe
        // para evitar.
        final int picks = run.cardBatch();
        switch (node.getKind()) {
            case COMBAT:
                return new Reward(pickCards(run, climb, rnd),
                        credits(run, CREDITS_BY_ACT[act - 1], rnd), List.of(), false, picks,
                        landsFor(run, act, rnd));
            case MELEE:
                // Una mesa de cuatro paga mejor que un duelo (Ana, 27-10-2026):
                // cartas como de un poco mas arriba y la mitad mas de creditos.
                // Sin reliquia: eso es lo de la elite.
                return new Reward(pickCards(run, Math.min(1.0, climb + MELEE_CLIMB), rnd),
                        credits(run, (int) Math.round(CREDITS_BY_ACT[act - 1] * MELEE_CREDITS), rnd),
                        List.of(), false, picks, landsFor(run, act, rnd));
            case ELITE:
                // Una elite da carta, mas creditos Y reliquia: es el nodo que
                // se elige a proposito sabiendo que puede costarte la run.
                return new Reward(pickCards(run, climb, rnd),
                        credits(run, CREDITS_BY_ACT[act - 1] * 2, rnd),
                        one(relic(run, AscentRelic.Rarity.RARE, rnd)), false, picks,
                        landsFor(run, act, rnd));
            case BOSS:
                // TRES reliquias de jefe, y eliges. Es el momento en el que se
                // decide si el acto siguiente se aguanta.
                return new Reward(pickCards(run, climb, rnd),
                        credits(run, CREDITS_BY_ACT[act - 1] * 3, rnd),
                        relics(run, AscentRelic.Rarity.BOSS, RELIC_CHOICES, rnd), true, picks,
                        landsFor(run, act, rnd));
            case TREASURE:
                return new Reward(new ArrayList<>(), 0,
                        one(relic(run, AscentRelic.Rarity.COMMON, rnd)), false, picks, List.of());
            default:
                // Descanso, tienda y evento no dan premio: lo suyo lo decide su
                // propia pantalla.
                return new Reward(new ArrayList<>(), 0, List.of(), false, picks, List.of());
        }
    }

    /**
     * Mete la carta elegida en el mazo de la run y lo guarda.
     *
     * @return el mazo ya con la carta dentro, o {@code null} si no habia mazo
     */
    public static Deck take(final AscentRun run, final PaperCard card) {
        final Deck deck = AscentDecks.load(run);
        if (deck == null || card == null) {
            return deck;
        }
        // Con tu arte favorito, aunque sea de otra rareza (AscentArt.forDeck).
        deck.getMain().add(AscentArt.forDeck(card, run.getPool()));
        AscentDecks.save(deck);
        return deck;
    }

    /**
     * <b>Devuelve</b> una carta que acabas de coger de ESTE premio (Discord,
     * 08-10-2026: <i>"Add the ability to deselect a choice. I meant to long
     * press and examine this card, not select it before I could read it. Now
     * it's stuck"</i>). En Android tocar coge y mantener pulsado lee, y un
     * toque de mas se llevaba la carta sin vuelta atras.
     *
     * <p>Quita <b>una copia de la misma impresion</b> que entro con
     * {@link #take}, asi que el mazo queda exactamente como estaba, aunque ya
     * tuvieras otra igual. No cuenta como "quitada" ({@code AscentRun.noteCut}):
     * no la has rechazado, te has equivocado de dedo. Solo tiene sentido
     * mientras sigues en la pantalla del premio; eso lo controla quien llama.
     */
    public static Deck untake(final AscentRun run, final PaperCard card) {
        final Deck deck = AscentDecks.load(run);
        if (deck == null || card == null) {
            return deck;
        }
        // La misma impresion que metio take: la de tu arte favorito si la hay.
        final PaperCard put = AscentArt.forDeck(card, run.getPool());
        deck.getMain().remove(deck.getMain().contains(put) ? put : card);
        AscentDecks.save(deck);
        return deck;
    }

    /**
     * Lo mismo con la tierra extra: quita las {@code copies} que entraron con
     * {@link #takeLands}. Las copias las da quien llama (las que se ofrecieron),
     * no {@link #copiesOf}: con la tierra ya en el mazo, esa cuenta dice 0.
     */
    public static Deck untakeLands(final AscentRun run, final PaperCard land, final int copies) {
        final Deck deck = AscentDecks.load(run);
        if (deck == null || land == null || copies <= 0) {
            return deck;
        }
        deck.getMain().remove(land, copies);
        AscentDecks.save(deck);
        return deck;
    }

    /**
     * Cuantas copias entran al coger la tierra del premio. <b>Una.</b>
     *
     * <p>Eran dos cuando la tierra <b>costaba</b> tu carta: una sola a cambio
     * de una rara de acto 3 no la habria cogido nadie, y una opcion que nadie
     * coge no es una opcion. Desde el 05-09-2026 la tierra es <b>gratis</b>
     * (§24.9), asi que esa razon desaparece — y la de enfrente aparece:
     * <i>"que puedas llevartela o no, no que te la den siempre, porque entonces
     * al final de la run acabas con tierras de mas"</i>.
     *
     * <p>Una por nodo y opcional: si la coges siempre, el mazo mantiene su
     * proporcion de tierras mientras crece; si no, no.
     */
    public static final int LANDS_INSTEAD = 1;

    /**
     * Cambia la carta del premio por <b>tierras basicas</b>.
     *
     * <h2>Por que existe</h2>
     *
     * <p>Reportado jugando (05-09-2026): <i>"tu vas anyadiendo cartas al mazo
     * pero no tenemos la opcion de anyadir tierras"</i>. Y la cuenta le daba la
     * razon — empiezas con 30 cartas y 12 tierras, terminas con 40 y <b>las
     * mismas 12</b>, porque lo que el premio ofrece son siempre hechizos (y
     * debe serlo: una tierra entre las tres opciones seria una opcion vacia).
     * O sea que la run entera empeoraba tu base de mana sin que hubiera ni un
     * sitio donde arreglarla.
     *
     * <h2>Por que aqui y no en el descanso</h2>
     *
     * <p>Porque es <b>al mismo ritmo al que crece el mazo</b>: se ofrece
     * exactamente en el momento en el que el mazo gana cartas. En el descanso
     * habria competido con curarse, que es otra pregunta.
     *
     * <h2>Y no cuesta tu carta</h2>
     *
     * <p>Al principio si: cambiabas la carta por tierras. Reportado jugando
     * (05-09-2026): <i>"que no te haga elegir entre tierra o criatura, porque
     * todo escala muy rapido"</i> — y tenia razon, sobre todo en Estandar,
     * donde con <b>una</b> sola eleccion arreglar el mana significaba renunciar
     * al premio entero mientras enfrente la curva seguia subiendo.
     *
     * <p>Ahora es un <b>extra opcional</b>: te llevas tus cartas <i>y</i>, si
     * quieres, una tierra. Una, y hay que cogerla — no se regala — porque
     * <i>"si te la dan siempre, al final de la run acabas con tierras de
     * mas"</i>.
     *
     * @return el mazo ya con las tierras dentro, o {@code null} si no habia mazo
     */
    public static Deck takeLands(final AscentRun run, final PaperCard land) {
        final Deck deck = AscentDecks.load(run);
        if (deck == null || land == null) {
            return deck;
        }
        // ⚠️ NO son siempre dos: en Commander una tierra que no sea basica es
        // de UNA copia. Lo decide el motor, no nosotros. Ver copiesOf().
        final int copies = copiesOf(run, land);
        if (copies <= 0) {
            return deck;
        }
        deck.getMain().add(land, copies);
        AscentDecks.save(deck);
        return deck;
    }

    /**
     * <b>Cuantas copias entran de verdad</b> al cambiar la carta por esa tierra.
     *
     * <h2>La trampa del singleton</h2>
     *
     * <p>En Commander el formato es de <b>una copia</b> para todo lo que no sea
     * una basica, y Ascenso lo respeta: una tierra que ya llevas no vuelve a
     * entrar, salvo con la casilla de copias ({@link #maxCopies}). (Se creia que
     * el motor rechazaba el mazo; comprobado el 17-11-2026 con {@code run.cmd
     * ascenttable --copies} que no: el singleton solo lo miran el lobby de Forge
     * y nuestro constructor.)
     *
     * <p>No se codifica la excepcion a mano ("las basicas no cuentan"): la
     * contesta <b>el motor</b>, con {@code DeckFormat.getMaxCardCopies(card)},
     * que ya sabe de basicas, de <i>Wastes</i> y de las cartas que dicen "puedes
     * tener cualquier numero". Es la misma regla que aplica el deck builder.
     *
     * @return cuantas caben, entre 0 y {@link #LANDS_INSTEAD}
     */
    public static int copiesOf(final AscentRun run, final PaperCard land) {
        if (land == null) {
            return 0;
        }
        final int max = maxCopies(run, land);
        int have = 0;
        final Deck deck = AscentDecks.load(run);
        if (deck != null) {
            for (final Map.Entry<PaperCard, Integer> e : deck.getMain()) {
                // Por NOMBRE, que es como cuenta el motor: dos impresiones
                // distintas de la misma tierra siguen siendo la misma carta.
                if (e.getKey().getName().equals(land.getName())) {
                    have += e.getValue();
                }
            }
        }
        return Math.max(0, Math.min(LANDS_INSTEAD, max - have));
    }

    /** Con que reglas se construye el mazo de este modo. Lo dice el motor. */
    private static DeckFormat formatOf(final AscentRun.Mode mode) {
        return (mode == AscentRun.Mode.COMMANDER
                ? forge.game.GameType.Commander
                : forge.game.GameType.Constructed).getDeckFormat();
    }

    /**
     * Cuantas tierras <b>no basicas</b> puede ensenyar un nodo, y con que
     * probabilidad cada una.
     *
     * <p>Sube con el acto a proposito. Pedido asi (05-09-2026): <i>"que no solo
     * sean basicas, que haya posibilidad de duales o triples, obviamente con
     * menos chance que las basicas, pero que a raiz que vas avanzando sea mas
     * comun"</i>. Es la probabilidad de que <b>cada hueco</b> de tierra saque
     * una buena en vez de una basica.
     */
    private static final double[] FANCY_CHANCE = {0.35, 0.60, 0.85};


    /**
     * Las tierras que ofrece un nodo: las basicas <b>siempre</b>, y con suerte
     * alguna buena.
     *
     * <h2>Que cuenta como "buena", sin inventarse un criterio</h2>
     *
     * <p>Una tierra no basica entra si esta dentro de tus colores (lo mismo que
     * exigen las cartas), si su rareza es la del acto —{@link #rarityFits}, la
     * misma escalera que todo lo demas del modo— <b>y</b> si ademas cumple una
     * de estas dos:
     *
     * <ul>
     *   <li>produce <b>dos colores o mas</b> de los tuyos: una dual o una
     *       triple, que es lo que de verdad arregla una base de mana;
     *   <li>o es <b>rara o mitica</b>: ahi caben las monocolor y las incoloras
     *       que valen por si solas (una <i>Nykthos</i>, una <i>Ancient Tomb</i>).
     * </ul>
     *
     * <p>Eso es literalmente lo que se pidio — <i>"duales o triples o monocolor
     * pero muy buenas"</i> — y de regalo hace la progresion sola: en el acto 1
     * solo hay comunes e infrecuentes, o sea que <b>solo</b> pueden salir
     * duales; a partir del 2 entran las raras.
     *
     * <p>⚠️ En Commander se descarta la que <b>ya lleves</b>: el formato es de
     * una copia, asi que ofrecerla seria ofrecer un boton que no hace nada.
     */
    /**
     * Solo las tierras <b>buenas</b> de ese acto: duales, triples y las
     * monocolor que valen por si solas. Sin basicas.
     *
     * <p>{@link #landsFor} mezcla basicas y buenas con su tirada, que es lo que
     * quiere el monton de premio. Quien necesita <b>arreglar</b> una base de
     * mana —el evento de la veta— necesita las buenas y solo esas: cambiar una
     * basica por otra basica no es arreglar nada.
     */
    public static List<PaperCard> fancyLandsFor(final AscentRun run, final int act) {
        return fancyLandPool(run, act);
    }

    public static List<PaperCard> landsFor(final AscentRun run, final int act, final Random rnd) {
        final int slots = run.cardBatch();
        final double chance = FANCY_CHANCE[Math.max(0, Math.min(2, act - 1))];
        final List<PaperCard> fancy = fancyLandPool(run, act);
        final List<PaperCard> basics = basicsByNeed(run);
        final List<PaperCard> out = new ArrayList<>();
        final Set<String> seen = new HashSet<>();
        int next = 0;
        for (int i = 0; i < slots; i++) {
            PaperCard pick = null;
            if (!fancy.isEmpty() && rnd.nextDouble() < chance) {
                for (int t = 0; t < 60 && pick == null; t++) {
                    final PaperCard c = fancy.get(rnd.nextInt(fancy.size()));
                    if (!seen.contains(c.getName())) {
                        pick = c;
                    }
                }
            }
            while (pick == null && next < basics.size()) {
                final PaperCard c = basics.get(next++);
                if (!seen.contains(c.getName())) {
                    pick = c;
                }
            }
            if (pick == null) {
                // Se acabaron las opciones DISTINTAS. Pasa de verdad: un mazo
                // monocolor en el acto 1 solo tiene una tierra que exista — su
                // basica, porque una dual necesita dos colores y las raras no
                // entran hasta el acto 2. Ofrecer una es lo correcto; repetir
                // la misma Montanya en los dos huecos seria ensenyar dos veces
                // lo mismo y llamarlo eleccion.
                break;
            }
            seen.add(pick.getName());
            out.add(pick);
        }
        return out;
    }

    /**
     * Las basicas <b>ordenadas por la que te falta</b>.
     *
     * <h2>Por que no salen todas, y por que en este orden</h2>
     *
     * <p>El premio ensenya {@link AscentRun#cardBatch()} tierras, no la lista
     * entera de tus colores: eliges {@code picks} cosas de las
     * {@link #choices} cartas <b>mas</b> estas, todo del mismo monton — <i>"seis
     * conjuros y dos tierras, y eliges dos"</i>, que pueden ser una dual y una
     * criatura. Ensenyar las cinco basicas de un comandante de cinco colores no
     * anyadia una sola decision: solo te puedes llevar dos igual.
     *
     * <p>Pero con dos huecos, cual sale <b>si</b> importa, y dejarlo al azar
     * convertiria arreglar la base de mana en una tombola. Sale la del color
     * del que <b>menos tienes</b>, que es exactamente la que cogerias tu. No es
     * una ayuda de mas: la decision sigue siendo <i>tierra o carta</i>, que es
     * la que importa.
     */
    private static List<PaperCard> basicsByNeed(final AscentRun run) {
        final List<PaperCard> basics = new ArrayList<>(basicLandsFor(run));
        final Deck deck = AscentDecks.load(run);
        final Map<String, Integer> have = new java.util.HashMap<>();
        if (deck != null) {
            for (final Map.Entry<PaperCard, Integer> e : deck.getMain()) {
                have.merge(e.getKey().getName(), e.getValue(), Integer::sum);
            }
        }
        // Por nombre a igualdad de cuenta: sin desempate, dos runs con el mismo
        // mazo darian ordenes distintos segun como salga el recorrido del pool.
        basics.sort(java.util.Comparator
                .comparingInt((PaperCard c) -> have.getOrDefault(c.getName(), 0))
                .thenComparing(PaperCard::getName));
        return basics;
    }

    /** El pozo de tierras buenas de ese acto. Ver {@link #landsFor}. */
    private static List<PaperCard> fancyLandPool(final AscentRun run, final int act) {
        final ColorSet allowed = colorsOf(run);
        final boolean singleton = run.getMode() == AscentRun.Mode.COMMANDER;
        Owned owned = null;
        if (singleton) {
            final Deck deck = AscentDecks.load(run);
            if (deck != null) {
                owned = new Owned(deck);
            }
        }
        final List<PaperCard> out = new ArrayList<>();
        for (final PaperCard raw : FModel.getMagicDb().getCommonCards().getUniqueCards()) {
            // Solo las de las expansiones de la run, y con su impresion de
            // ahi (AscentPool). Con "todas", la carta tal cual — menos las
            // rebalanceadas de Arena (rebalanced).
            if (!run.getPool().allows(raw) || rebalanced(raw)) {
                continue;
            }
            final PaperCard c = run.getPool().printing(raw);
            if (c.getRules() == null || !c.getRules().getType().isLand()
                    || c.getRules().getType().isBasicLand()) {
                continue;
            }
            // La rareza es regla: la de la run, no la del arte (AscentPool.rarity).
            final CardRarity rarity = run.getPool().rarity(raw);
            if (!rarityFits(rarity, act)) {
                continue;
            }
            final ColorSet id = c.getRules().getColorIdentity();
            if (!id.hasNoColorsExcept(allowed)) {
                continue;
            }
            // Arcane Signet y compania no dan nada sin colores (Discord,
            // 07-11-2026, Molecule Man). Ver GeneratedDecks.deadWithoutColours.
            if (allowed.isColorless() && forge.neo.deck.GeneratedDecks.deadWithoutColours(c)) {
                continue;
            }
            // Dual o triple, o buena de verdad. Una tierra infrecuente que solo
            // produce un color y entra girada no es un premio, es un hueco.
            if (id.countColors() < 2
                    && rarity != CardRarity.Rare
                    && rarity != CardRarity.MythicRare) {
                continue;
            }
            if (owned != null && owned.full(run, c)) {
                continue;
            }
            out.add(c);
        }
        return out;
    }

    /**
     * Que basicas se pueden coger: las de los colores en los que se premia.
     *
     * <p>En Commander eso es la identidad del comandante, o sea que no se puede
     * ensanchar — meter una Isla en un mazo verde-rojo dejaria el mazo
     * <b>ilegal</b> y el motor lo rechazaria al empezar la partida siguiente.
     * En Estandar son los colores del mazo, y ahi <b>si</b> se ensancha: ver
     * {@link #colorsOf}.
     *
     * <p>Un mazo sin un solo simbolo de color (todo artefactos) recibe
     * {@code Wastes}, que es lo que hace {@code AscentSeedDeck.ensureManaBase}
     * por lo mismo: las basicas de color no le sirven de nada.
     */
    public static List<PaperCard> basicLandsFor(final AscentRun run) {
        final ColorSet allowed = colorsOf(run);
        final List<PaperCard> out = new ArrayList<>();
        for (int i = 0; i < forge.card.MagicColor.WUBRG.length; i++) {
            if (!allowed.hasAnyColor(forge.card.MagicColor.WUBRG[i])) {
                continue;
            }
            final PaperCard basic = run.getPool().printing(FModel.getMagicDb().getCommonCards()
                    .getCard(forge.card.MagicColor.Constant.BASIC_LANDS.get(i)));
            if (basic != null) {
                out.add(basic);
            }
        }
        if (out.isEmpty()) {
            final PaperCard wastes = FModel.getMagicDb().getCommonCards().getCard("Wastes");
            if (wastes != null) {
                out.add(wastes);
            }
        }
        return out;
    }

    // ------------------------------------------------------------------
    //  Las cartas
    // ------------------------------------------------------------------

    /**
     * Tres cartas distintas, del pozo del acto y de los colores del mazo.
     *
     * <p>Si el pozo se queda corto (un mazo de un color muy raro en el acto 3)
     * se devuelven las que haya: <b>menos de tres es peor que tres, pero
     * infinitamente mejor que colgarse buscando</b>.
     */
    private static List<PaperCard> pickCards(final AscentRun run, final double climb,
                                             final Random rnd) {
        return offer(run, climb, rnd, choices(run.getMode()));
    }

    /**
     * El mismo sorteo, pidiendo cuantas cartas se quieran.
     *
     * <p>Lo usa la <b>tienda</b> ({@link AscentShop}): su mostrador sale del
     * mismo pozo que los premios a proposito — la rareza del acto y los colores
     * del mazo son las dos reglas que hacen que una carta ofrecida sea una
     * carta jugable, y valen igual se pague por ella o no.
     */
    public static List<PaperCard> offer(final AscentRun run, final int act,
                                        final Random rnd, final int count) {
        // Sin nodo no hay altura exacta: se toma la mitad del acto, que es el
        // valor medio de lo que ese acto ofrece. Lo usan el evento del maestro
        // y cualquier sitio que pida cartas sin estar en un nodo.
        return offer(run, midClimb(act), rnd, count);
    }

    /**
     * El mismo sorteo, pero sabiendo <b>lo alto que estas</b>.
     *
     * <p>La altura (0 en el primer nodo del acto 1, 1 en el jefe del acto 3) es
     * la misma que usa {@link AscentBattle#progress} para la dificultad, y por
     * eso se pide en vez del acto: el rival crece nodo a nodo, y si el premio
     * solo crecia al cambiar de mapa, los doce nodos de un acto ofrecian lo
     * mismo mientras enfrente subia la cosa.
     */
    public static List<PaperCard> offer(final AscentRun run, final double climb,
                                        final Random rnd, final int count) {
        final Pools pools = poolsFor(run);
        final List<PaperCard> out = new ArrayList<>();
        if (pools.isEmpty()) {
            return out;
        }
        final Set<String> seen = new HashSet<>();
        // SIEMPRE UNA CARTA LIBRE (Discord, 08-10-2026: "that should be my
        // choice as the player"). Cada carta se sortea por su lado, asi que
        // arriba del todo (2 de 3 tematicas) uno de cada tres premios salia
        // con las TRES de la sinergia de tu comandante: ni una que mirara a
        // tus reliquias o a lo que la run te ha ido pidiendo. Si al llegar al
        // ultimo hueco no ha salido ninguna libre, ese se tira de las que no
        // pegan con el comandante. Lo demas, la curva incluida, no cambia.
        final boolean wantsFree = count >= 2 && pools.hasSynergy();
        boolean gotFree = false;
        boolean forced = false;
        // Se tira un numero acotado de veces en vez de barajar el pozo entero:
        // son miles de cartas y esto se llama al acabar cada combate.
        for (int tries = 0; tries < 400 && out.size() < count; tries++) {
            final boolean free = wantsFree && !gotFree && out.size() == count - 1;
            final PaperCard c = pools.roll(climb, rnd, free);
            if (c != null && seen.add(c.getName())) {
                out.add(c);
                gotFree |= !pools.isSynergy(c);
                forced |= free;
            }
        }
        // La libre no va siempre a la derecha: eso seria una pista de mas.
        if (forced && out.size() > 1) {
            final int at = rnd.nextInt(out.size());
            out.add(at, out.remove(out.size() - 1));
        }
        return out;
    }

    /** La altura del punto medio de un acto, para quien no tiene nodo. */
    private static double midClimb(final int act) {
        return AscentBattle.progress(act, AscentMap.ROWS / 2);
    }

    // ------------------------------------------------------------------
    //  De que calidad es una carta de premio
    // ------------------------------------------------------------------

    /**
     * La probabilidad de que una carta ofrecida sea <b>mitica</b>, abajo del
     * todo y arriba del todo.
     *
     * <p>Reportado jugando (05-09-2026): <i>"siento que practicamente en el
     * piso 1 hasta el boss no he mejorado apenas... en Binding of Isaac existe
     * la chance de que en la sala 1 te den un super item, aqui estamos dando
     * cartas de mierda"</i>.
     *
     * <p>Por eso el suelo <b>no</b> es cero: ya en el primer nodo hay un 5% de
     * que salga una mitica. Es la tirada de Isaac — lo que hace que abrir el
     * premio tenga algo en juego aunque estes empezando.
     */
    private static final double MYTHIC_LOW = 0.05;
    private static final double MYTHIC_HIGH = 0.35;

    /** Y de que sea rara. El resto, infrecuente. */
    private static final double RARE_LOW = 0.30;
    private static final double RARE_HIGH = 0.55;

    /**
     * Cuando empiezan a salir <b>gamechangers</b>, y hasta cuanto.
     *
     * <p>Nada hasta pasada casi la mitad de la run, y de ahi hacia arriba hasta
     * una de cada cinco. Es lo que se pidio — <i>"que a medida que avanzas
     * mejoren aun mas, llegando a que sean staples y gamechangers"</i> — y lo
     * que hace que el acto 3 no se sienta como el 1 con numeros mas grandes.
     */
    private static final double GC_START = 0.45;
    private static final double GC_TOP = 0.20;

    /**
     * Que parte de los premios <b>pegan con tu comandante</b>, abajo y arriba
     * de la run.
     *
     * <p>Una de cada tres al empezar, dos de cada tres en el jefe final. Es lo
     * que pidio el jugador que reporto esto — <i>"maybe a system of the deeper
     * you go the more you get"</i> — y responde a algo que se notaba jugando:
     * al principio quieres <b>cartas</b>, porque tu mazo esta medio vacio y
     * casi cualquier cosa lo mejora; al final ya tienes un plan y lo que
     * quieres son <b>las piezas de ese plan</b>.
     *
     * <p>Y no sube a 1: un premio en el que las tres cartas van del mismo tema
     * deja de ser una eleccion. Dos de tres tematicas y una suelta es lo que
     * mantiene la decision viva.
     *
     * <p>⚠️ En Estandar solo cuenta si la run empezo con un TEMA
     * ({@link AscentDeckTheme}, 17-12-2026), que hace de comandante. Sin el, el
     * cubo sinergico se queda vacio y el sorteo es el de siempre.
     */
    public static double synergyChance(final double climb) {
        final double c = Math.max(0.0, Math.min(1.0, climb));
        return SYN_LOW + (SYN_HIGH - SYN_LOW) * c;
    }

    private static final double SYN_LOW = 1.0 / 3.0;
    private static final double SYN_HIGH = 2.0 / 3.0;

    /** Que parte de las cartas ofrecidas a esa altura son gamechangers. */
    public static double gameChangerChance(final double climb) {
        final double c = Math.max(0.0, Math.min(1.0, climb));
        return c <= GC_START ? 0.0 : GC_TOP * (c - GC_START) / (1.0 - GC_START);
    }

    /** Y que parte son miticas. */
    public static double mythicChance(final double climb) {
        final double c = Math.max(0.0, Math.min(1.0, climb));
        return MYTHIC_LOW + (MYTHIC_HIGH - MYTHIC_LOW) * c;
    }

    /**
     * Los pozos de un premio, <b>en una sola pasada</b>.
     *
     * <p>Antes se recorrian las 33.000 cartas una vez por premio para quedarse
     * con las de la rareza del acto. Ahora la rareza se tira <b>carta a
     * carta</b>, asi que harian falta tres pasadas — o una, repartiendo en
     * cubos, que es lo que hace esto.
     */
    private static final class Pools {

        /**
         * Los tres cubos de rareza. Hay <b>dos</b> juegos: el de todo lo
         * jugable y el de lo que pega con el comandante.
         */
        private static final class Tier {
            private final List<PaperCard> uncommon = new ArrayList<>();
            private final List<PaperCard> rare = new ArrayList<>();
            private final List<PaperCard> mythic = new ArrayList<>();

            boolean isEmpty() {
                return uncommon.isEmpty() && rare.isEmpty() && mythic.isEmpty();
            }

            /** Con la rareza de la RUN, no la de la impresion que se ensenya ({@link AscentPool#rarity}). */
            void add(final PaperCard c, final CardRarity rarity) {
                if (rarity == null) {
                    return;
                }
                switch (rarity) {
                    case Uncommon:
                        uncommon.add(c);
                        break;
                    case Rare:
                        rare.add(c);
                        break;
                    case MythicRare:
                        mythic.add(c);
                        break;
                    default:
                        // Comunes, fichas, especiales: fuera. El suelo es
                        // infrecuente (ver el javadoc de poolsFor).
                        break;
                }
            }

            /**
             * Una carta de este juego de cubos, en el orden de rareza pedido.
             *
             * <p>Si el cubo que sale esta vacio se baja al siguiente: un mazo
             * de un color raro puede no tener ni una mitica jugable, y devolver
             * {@code null} ahi seria ofrecer dos cartas de tres.
             */
            PaperCard pick(final int order, final Random rnd) {
                final List<List<PaperCard>> buckets = order == 0
                        ? List.of(mythic, rare, uncommon)
                        : order == 1
                        ? List.of(rare, mythic, uncommon)
                        : List.of(uncommon, rare, mythic);
                for (final List<PaperCard> bucket : buckets) {
                    if (!bucket.isEmpty()) {
                        return bucket.get(rnd.nextInt(bucket.size()));
                    }
                }
                return null;
            }
        }

        private final Tier all = new Tier();
        private final Tier synergy = new Tier();
        /** Lo que NO pega con tu comandante: de aqui sale la carta libre. */
        private final Tier open = new Tier();
        private final Set<String> synergyNames = new HashSet<>();

        boolean hasSynergy() {
            return !synergy.isEmpty();
        }

        boolean isSynergy(final PaperCard c) {
            return c != null && synergyNames.contains(c.getName());
        }
        private final List<PaperCard> gameChangers = new ArrayList<>();

        boolean isEmpty() {
            return all.isEmpty();
        }

        /**
         * Una carta de la calidad que toque a esa altura, y <b>a ser posible</b>
         * de las que pegan con tu comandante.
         *
         * <p>La sinergia es un <b>filtro</b>, no un cubo aparte: primero se
         * decide la rareza igual que siempre y luego se busca en el juego de
         * cubos que toque. Asi la curva de calidad de la run no cambia ni un
         * punto por meter esto — lo unico que cambia es <i>cual</i> de las
         * cartas de esa calidad sale.
         *
         * <p>Y si el juego sinergico no tiene nada de esa rareza, se cae al
         * general en vez de devolver {@code null}: ofrecer dos cartas de tres
         * por ser tiquismiquis con la tematica seria un premio peor, no mejor.
         */
        PaperCard roll(final double climb, final Random rnd) {
            return roll(climb, rnd, false);
        }

        /**
         * @param free la carta LIBRE del premio: de la misma calidad, pero de
         *             las que no pegan con tu comandante. Ver {@link #offer}.
         */
        PaperCard roll(final double climb, final Random rnd, final boolean free) {
            if (!gameChangers.isEmpty() && rnd.nextDouble() < gameChangerChance(climb)) {
                final PaperCard gc = gameChangers.get(rnd.nextInt(gameChangers.size()));
                // En la libre, uno de tu comandante no vale: se sigue al pozo libre.
                if (!free || !isSynergy(gc)) {
                    return gc;
                }
            }
            final double r = rnd.nextDouble();
            final double mythicP = mythicChance(climb);
            final double rareP = RARE_LOW + (RARE_HIGH - RARE_LOW) * Math.max(0, Math.min(1, climb));
            final int order = r < mythicP ? 0 : r < mythicP + rareP ? 1 : 2;
            if (free) {
                final PaperCard c = open.pick(order, rnd);
                return c != null ? c : all.pick(order, rnd);
            }
            if (!synergy.isEmpty() && rnd.nextDouble() < synergyChance(climb)) {
                final PaperCard c = synergy.pick(order, rnd);
                if (c != null) {
                    return c;
                }
            }
            return all.pick(order, rnd);
        }
    }

    /**
     * Los pozos de un premio: colores del mazo, y repartidos por calidad.
     *
     * <p>Se recalcula en cada nodo a proposito: los colores del mazo cambian
     * dentro de la run (una carta incolora no, pero el comandante puede no ser
     * el unico que aporte identidad), y cachear dejaria de casar en cuanto eso
     * pasara. Recorrer 33.000 cartas una vez por combate no se nota al lado de
     * la propia partida.
     *
     * <p><b>Y desde el 20-09-2026, con sesgo de sinergia.</b> Antes el unico
     * criterio de "esta carta te viene bien" era el color y la rareza, o sea
     * que en un mazo azul de robar cartas te podia salir tres veces seguidas
     * una criatura grande sin nada que ver con tu plan. Ahora una parte de las
     * cartas ofrecidas — de un tercio a dos tercios segun {@link
     * #synergyChance} — sale del pozo de <b>tu comandante</b>
     * ({@link AscentSynergy}). Sigue habiendo cartas sueltas a proposito: un
     * premio de tres cartas del mismo tema no es una eleccion.
     *
     * <p><b>Las comunes ya no entran.</b> Reportado jugando: en el acto 1 se
     * ofrecian comunes e infrecuentes, o sea que llegar al jefe con el mazo
     * casi igual que al empezar era lo normal. El suelo es <b>infrecuente</b>,
     * y por encima manda la altura de la run.
     */
    private static Pools poolsFor(final AscentRun run) {
        final ColorSet allowed = colorsOf(run);
        // ⚠️ En Commander no se ofrece lo que ya llevas: el formato es de UNA
        // copia y el premio ni siquiera pregunta, mete la carta y guarda (el
        // motor no lo rechazaria al jugar: ascenttable --copies; es la regla
        // del formato, que se salta solo con la casilla). Salio al doblar el premio
        // a 2 de 6 (§24.6), que multiplica por dos las ocasiones de que pase,
        // pero el agujero estaba desde el principio.
        // Y lo que has QUITADO tampoco (Discord, 08-10-2026: "Cut cards don't
        // appear again"), en los dos modos: si la has quitado, ya has dicho
        // que no la quieres. Ver AscentRun.noteCut.
        // Desde el 17-11-2026 no es "lo que ya llevas" sino "lo que ya llevas
        // TODAS LAS COPIAS QUE CABEN" (Owned.full): Relentless Rats y las
        // demas de "any number of cards named" seguian saliendo una sola vez
        // (Discord: "does can have any number of them in the deck exist in
        // ascent?"). Cuantas caben lo dice el motor (maxCopies).
        final Set<String> owned = new HashSet<>(run.getCut());
        final Deck mine = run.getMode() == AscentRun.Mode.COMMANDER ? AscentDecks.load(run) : null;
        final Owned have = mine == null ? null : new Owned(mine);
        final Set<String> changers = gameChangerNames();
        // Lo que pega con TU comandante, segun los mazos reales que trae Forge.
        // Vacio en Estandar sin tema (no hay comandante) y vacio tambien si la matriz no
        // conoce al tuyo, que es el caso normal: entonces el premio se sortea
        // como se sorteaba antes de todo esto.
        final Set<String> synergy = run.getMode() == AscentRun.Mode.COMMANDER && mine != null
                ? AscentSynergy.namesFor(mine.getCommanders())
                // En Estandar, el tema elegido al montar la run (AscentDeckTheme):
                // asi las cartas fuertes del tema van llegando segun subes.
                : run.getMode() == AscentRun.Mode.STANDARD ? AscentDeckTheme.names(run.getTheme())
                : Set.of();
        final Pools out = new Pools();
        // Todas las tematicas por NOMBRE, tambien los gamechangers (que van a
        // su propio cubo): para la carta libre, un gamechanger de tu
        // comandante no es libre.
        out.synergyNames.addAll(synergy);
        for (final PaperCard raw : FModel.getMagicDb().getCommonCards().getUniqueCards()) {
            // Solo las de las expansiones de la run, y con su impresion de
            // ahi (AscentPool). Con "todas", la carta tal cual — menos las
            // rebalanceadas de Arena (rebalanced).
            if (!run.getPool().allows(raw) || rebalanced(raw)) {
                continue;
            }
            final PaperCard c = run.getPool().printing(raw);
            if (owned.contains(c.getName()) || (have != null && have.full(run, c))) {
                continue;
            }
            if (c.getRules() == null || c.getRules().getType().isLand()) {
                // Las tierras no se ofrecen ENTRE LOS CONJUROS: una tierra al
                // lado de dos hechizos es una opcion vacia, o sea ofrecer dos
                // opciones de tres. Van en su propio hueco del monton — ver
                // landsFor() y takeLands().
                continue;
            }
            if (!castable(c)) {
                continue;
            }
            final ColorSet id = c.getRules().getColorIdentity();
            if (!id.hasNoColorsExcept(allowed)) {
                continue;
            }
            // Arcane Signet y compania no dan nada sin colores (Discord,
            // 07-11-2026, Molecule Man). Ver GeneratedDecks.deadWithoutColours.
            if (allowed.isColorless() && forge.neo.deck.GeneratedDecks.deadWithoutColours(c)) {
                continue;
            }
            // Un gamechanger va a SU cubo y solo a ese: si estuviera ademas en
            // el de su rareza, saldria por los dos lados y su probabilidad no
            // seria la que dice gameChangerChance().
            if (changers.contains(c.getName())) {
                out.gameChangers.add(c);
                continue;
            }
            // Al juego general SIEMPRE, y ademas al sinergico si pega. No es
            // "o uno u otro" como con los gamechangers: aqui el cubo sinergico
            // es un subconjunto del general, y tiene que serlo — si la carta
            // solo estuviera en el sinergico, apagarlo la haria desaparecer del
            // premio en vez de dejar de favorecerla.
            final CardRarity rarity = run.getPool().rarity(raw);
            out.all.add(c, rarity);
            if (synergy.contains(c.getName())) {
                out.synergy.add(c, rarity);
            } else {
                out.open.add(c, rarity);
            }
        }
        return out;
    }

    /**
     * Lo que ya llevas en un mazo de Commander, por nombre: el principal
     * <b>y la zona de mando</b>.
     *
     * <p>Discord (09-10-2026, Minty): <i>"Giada, my commander, appeared in the
     * rewards pool"</i>. Se miraba solo el principal, y el comandante vive en
     * su propia seccion — o sea que salia como premio una carta que ya
     * llevas, y cogerla dejaba el mazo con dos copias: ilegal. Pasa con
     * cualquier comandante que sea infrecuente o mejor y entre en el pozo de
     * la run, y con mas facilidad si pega con su propia sinergia.
     */
    private static final class Owned {
        /** Copias de cada carta en el principal, por NOMBRE (como cuenta el motor). */
        private final Map<String, Integer> copies = new HashMap<>();
        /** Los comandantes: esos no se repiten nunca. */
        private final Set<String> commanders = new HashSet<>();

        Owned(final Deck deck) {
            for (final Map.Entry<PaperCard, Integer> e : deck.getMain()) {
                copies.merge(e.getKey().getName(), e.getValue(), Integer::sum);
            }
            for (final PaperCard cmd : deck.getCommanders()) {
                commanders.add(cmd.getName());
            }
        }

        /** Si ya no cabe otra copia de esa carta en el mazo de la run. */
        boolean full(final AscentRun run, final PaperCard c) {
            if (commanders.contains(c.getName())) {
                return true;
            }
            // Al motor solo se le pregunta por lo que ya llevas: esto corre para
            // las 33.000 cartas del catalogo en cada nodo.
            final int have = copies.getOrDefault(c.getName(), 0);
            return have > 0 && have >= maxCopies(run, c);
        }
    }

    /**
     * <b>Las rebalanceadas de Arena</b> ({@code A-algo}, las de Alchemy) no son
     * premio. Con unas expansiones elegidas ya no entraban ({@code
     * AscentPool.index} las quita); con "todas", {@code AscentPool.allows} deja
     * pasar cualquier carta y se colaban: visto el 17-11-2026, una {@code
     * A-Dungeon Descent} en el monton de tierras. Se filtra aqui y no en
     * {@code allows}, que usan tambien los rivales de la Quest. Las dos
     * condiciones, como el selector de comandante ({@code
     * AscentSeedDeck.commanderPool}): {@code isRebalanced()} sola casi no casa,
     * porque el nombre ya lleva el prefijo.
     */
    static boolean rebalanced(final PaperCard c) {
        return c.isRebalanced() || c.getName().startsWith("A-");
    }

    /**
     * <b>Cuantas copias de esa carta puede llevar el mazo de la run.</b> Lo
     * dice el motor ({@code DeckFormat.getMaxCardCopies}): en Commander una,
     * salvo las basicas, las de "A deck can have any number of cards named..."
     * (Relentless Rats, Shadowborn Apostle...) y las de un numero fijo (Seven
     * Dwarves, siete). Antes del 17-11-2026 Ascenso daba una de todo, tambien
     * de esas: elegir un comandante de ratas no servia de nada.
     *
     * <p>Y con la casilla de copias ({@link AscentRun#allowsCopies}), al menos
     * {@link #COPIES} de cualquier carta: el premio te la puede volver a
     * ofrecer, y una tierra no basica que ya llevas tambien.
     */
    public static int maxCopies(final AscentRun run, final PaperCard card) {
        final int engine = formatOf(run.getMode()).getMaxCardCopies(card);
        return run.getMode() == AscentRun.Mode.COMMANDER && run.allowsCopies()
                ? Math.max(engine, COPIES) : engine;
    }

    /**
     * <b>Cuantas copias de una carta</b> con la casilla puesta. Dos y no cuatro
     * (Ana, 17-11-2026): da el gusto de roguelike de repetir tu mejor carta
     * sin que un mazo de Commander acabe siendo cuatro veces lo mismo.
     */
    public static final int COPIES = 2;

    /**
     * Si esa carta podria salir en un premio de esta run, a cualquier altura.
     * Solo para {@link AscentCheck}: los premios se sortean, y comprobar a base
     * de sorteos que algo NO sale no prueba nada.
     */
    static boolean offerable(final AscentRun run, final String name) {
        final Pools pools = poolsFor(run);
        for (final List<PaperCard> bucket : List.of(pools.all.uncommon, pools.all.rare,
                pools.all.mythic, pools.gameChangers)) {
            for (final PaperCard c : bucket) {
                if (c.getName().equals(name)) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * Si esa carta se puede <b>lanzar</b> desde la mano, sin mas.
     *
     * <h2>El fallo que tapa</h2>
     *
     * <p>Reportado jugando (22-09-2026): <i>"sometimes player artifacts are
     * added as playing card and they are only discard fodder since they cant be
     * used"</i>. Son las cartas de <b>Suspender</b> sin coste de mana, y en el
     * pozo hay seis: <i>Lotus Bloom</i> y <i>Mox Tantalite</i> (los dos
     * artefactos, que es lo que se reporto), mas <i>Living End</i>,
     * <i>Hypergenesis</i>, <i>Restore Balance</i> y <i>Glimpse of Tomorrow</i>.
     *
     * <p>No es que sean malas: es que <b>no se pueden lanzar nunca</b>. Su
     * unica forma de salir de la mano es suspenderlas y esperar tres o seis
     * turnos, y una partida de Ascenso no siempre llega. Y encima <b>parecen un
     * premiazo</b> — un Mox y un Lotus — asi que el premio en el que salen es
     * peor que no coger nada, que es justo lo que la pantalla deja hacer.
     *
     * <p>Se mira el <b>coste</b> y no una lista de nombres a proposito: una
     * lista habria que mantenerla, y la carta de Suspender que Wizards imprima
     * manyana entraria sola. Las tierras ya se han filtrado antes, asi que aqui
     * "sin coste de mana" solo deja fuera lo que de verdad no se puede lanzar.
     */
    static boolean castable(final PaperCard c) {
        final forge.card.mana.ManaCost cost = c.getRules().getManaCost();
        // Las de apuesta no: el motor las quita del mazo al empezar la partida.
        return cost != null && !cost.isNoCost() && !AscentPool.isAnte(c);
    }

    /**
     * Las cartas que <b>Forge</b> marca como gamechanger.
     *
     * <p>No es una lista nuestra: es {@code res/lists/gamechangers.txt}, la que
     * el propio motor usa para calcular el <i>bracket</i> de un mazo de
     * Commander ({@code CommanderBracketCalculator}) — el mismo sistema con el
     * que {@link AscentSeedDeck} limita el mazo de salida. Inventarse una lista
     * de "cartas buenas" a mano seria mantenerla para siempre y equivocarse; y
     * al leer el fichero, las que Forge anyada manyana entran solas.
     *
     * <p>Se lee una vez: son 53 nombres y no cambian durante la partida.
     */
    private static Set<String> gameChangerNames() {
        Set<String> names = gameChangers;
        if (names != null) {
            return names;
        }
        names = new HashSet<>();
        for (final String line : forge.util.FileUtil.readFile(
                forge.localinstance.properties.ForgeConstants
                        .COMMANDER_BRACKET_GAMECHANGERS_FILE)) {
            // El fichero admite comentarios con '#', igual que lo lee Forge.
            final int hash = line.indexOf('#');
            final String name = (hash < 0 ? line : line.substring(0, hash)).trim();
            if (!name.isEmpty()) {
                names.add(name);
            }
        }
        gameChangers = names;
        return names;
    }

    private static volatile Set<String> gameChangers;

    /** Que rarezas de TIERRA se ofrecen en cada acto. Ver {@link #fancyLandPool}. */
    private static boolean rarityFits(final CardRarity rarity, final int act) {
        switch (act) {
            case 1:
                return rarity == CardRarity.Common || rarity == CardRarity.Uncommon;
            case 2:
                return rarity == CardRarity.Uncommon || rarity == CardRarity.Rare;
            default:
                return rarity == CardRarity.Rare || rarity == CardRarity.MythicRare;
        }
    }

    /**
     * Los colores en los que se puede premiar.
     *
     * <p>En Commander los manda el <b>comandante</b>, y eso no es una eleccion
     * nuestra: una carta fuera de su identidad es ilegal en el mazo y el motor
     * la rechazaria. En Estandar son los del mazo.
     */
    public static ColorSet colorsOf(final AscentRun run) {
        final Deck deck = AscentDecks.load(run);
        if (deck == null) {
            return ColorSet.fromMask(forge.card.MagicColor.ALL_COLORS);
        }
        if (run.getMode() == AscentRun.Mode.COMMANDER && deck.has(DeckSection.Commander)) {
            byte mask = 0;
            for (final PaperCard cmd : deck.getCommanders()) {
                mask |= cmd.getRules().getColorIdentity().getColor();
            }
            return ColorSet.fromMask(mask);
        }
        byte mask = 0;
        for (final Map.Entry<PaperCard, Integer> e : deck.getMain()) {
            final PaperCard c = e.getKey();
            if (!c.getRules().getType().isLand()) {
                // Por el coste, no por la identidad: lo que decide de que
                // colores es un mazo es lo que hay que PAGAR. Contar la
                // identidad mete el tercer color de una tierra que solo produce
                // mana (el plan de Ascenso 2b).
                mask |= c.getRules().getManaCost().getColorProfile();
            } else if (c.getRules().getType().isBasicLand()) {
                // ⚠️ Y las BASICAS si, desde el 05-09-2026. Es lo que hace que
                // {@link #basicLandsFor} sea una decision de verdad y no solo
                // un parche a la base de mana: reportado jugando — "si te daba
                // un mono rojo era todo rojo; ahora, si te metes una Isla, ya
                // tu mazo es azul y rojo y te puede mostrar cartas azules".
                //
                // Solo las basicas, no toda tierra: el motivo por el que las
                // tierras estaban fuera sigue en pie para las demas — una
                // tri-tierra que solo produce mana no convierte tu mazo en
                // tricolor. Una basica, en cambio, solo esta en el mazo porque
                // alguien la puso ahi a proposito.
                mask |= c.getRules().getColorIdentity().getColor();
            }
        }
        return mask == 0 ? ColorSet.fromMask(forge.card.MagicColor.ALL_COLORS) : ColorSet.fromMask(mask);
    }

    // ------------------------------------------------------------------
    //  Creditos y reliquias
    // ------------------------------------------------------------------

    /** Los creditos del nodo, con su pellizco de azar y la Ascension aplicada. */
    private static int credits(final AscentRun run, final int base, final Random rnd) {
        int amount = base + rnd.nextInt(Math.max(1, base / 4));
        if (run.getAscension() >= 6) {
            // Ascension 6: menos creditos en todo.
            amount = amount * 3 / 4;
        }
        return amount;
    }

    /**
     * Una reliquia de esa rareza que <b>no lleves ya</b>.
     *
     * <p>Repetirla no haria nada (las estaticas no se apilan y
     * {@link AscentRun#addRelic} las rechaza), asi que una reliquia repetida es
     * un premio vacio disfrazado de premio. Si no queda ninguna de su rareza se
     * baja a las comunes; si tampoco, se devuelve {@code null} y quien llame
     * dara creditos en su lugar.
     */
    public static AscentRelic relic(final AscentRun run, final AscentRelic.Rarity rarity,
                                    final Random rnd) {
        return relic(run, rarity, rnd, false);
    }

    /**
     * Igual, y con {@code shield} el escudo entra en el sorteo
     * ({@link AscentRelics#SHIELD}): lo piden los eventos que dan una rara.
     * Los premios de nodo no lo piden nunca.
     */
    public static AscentRelic relic(final AscentRun run, final AscentRelic.Rarity rarity,
                                    final Random rnd, final boolean shield) {
        return pickRelic(run, owned(run), colorsOf(run), rollRarity(rarity, rnd), rnd, shield);
    }

    /** Si el escudo se le puede ofrecer todavia: ni lo llevas, ni se rompio, ni lo vendiste. */
    public static boolean shieldAvailable(final AscentRun run) {
        return AscentRelics.byId(AscentRelics.SHIELD) != null
                && !owned(run).contains(AscentRelics.SHIELD);
    }

    /**
     * De que rareza acaba saliendo una reliquia que "deberia" ser de esta.
     *
     * <h2>Aqui viven las legendarias</h2>
     *
     * <p>Las rotas <b>no tienen nodo propio</b>: se cuelan en el sorteo de las
     * demas con muy poca probabilidad. Es como funciona Isaac, y es lo que hace
     * que salga una sea una historia y no un tramite — si tuvieran su propio
     * nodo, saldrian cuando toca y dejarian de sorprender.
     *
     * <table>
     *   <tr><th>El nodo paga</th><th>y sale</th></tr>
     *   <tr><td>comun (tesoro, tienda)</td><td>78% comun · 18% rara · <b>4% legendaria</b></td></tr>
     *   <tr><td>rara (elite)</td><td>85% rara · <b>15% legendaria</b></td></tr>
     *   <tr><td>de jefe</td><td>92% de jefe · <b>8% legendaria</b></td></tr>
     * </table>
     *
     * <p>Un 4% por tesoro suena a poco y no lo es: una run pasa por varios
     * tesoros, varias tiendas y hasta tres jefes, asi que <b>ver una legendaria
     * es raro pero no excepcional</b> — que es exactamente el punto. Lo que
     * tiene que ser raro es verla <i>pronto</i>.
     */
    public static AscentRelic.Rarity rollRarity(final AscentRelic.Rarity base, final Random rnd) {
        final int roll = rnd.nextInt(100);
        switch (base) {
            case COMMON:
                return roll < 4 ? AscentRelic.Rarity.LEGENDARY
                        : roll < 22 ? AscentRelic.Rarity.RARE : AscentRelic.Rarity.COMMON;
            case RARE:
                return roll < 15 ? AscentRelic.Rarity.LEGENDARY : AscentRelic.Rarity.RARE;
            case BOSS:
                return roll < 8 ? AscentRelic.Rarity.LEGENDARY : AscentRelic.Rarity.BOSS;
            default:
                return base;
        }
    }

    /**
     * El orden en el que se baja de rareza cuando no queda ninguna libre.
     *
     * <p>Hace falta porque las reliquias no se repiten: al final de una run
     * larga puede no quedar ninguna de la rareza pedida. Se baja, nunca se
     * sube: rellenar un hueco con una legendaria seria regalar la mejor carta
     * del juego <b>justo por haber tenido suerte antes</b>.
     */
    private static final AscentRelic.Rarity[] FALLBACK = {
        AscentRelic.Rarity.LEGENDARY, AscentRelic.Rarity.BOSS,
        AscentRelic.Rarity.RARE, AscentRelic.Rarity.COMMON};

    /** Las rarezas a probar, empezando por la pedida y bajando. */
    private static List<AscentRelic.Rarity> tiersFrom(final AscentRelic.Rarity from) {
        final List<AscentRelic.Rarity> out = new ArrayList<>();
        boolean started = false;
        for (final AscentRelic.Rarity r : FALLBACK) {
            if (r == from) {
                started = true;
            }
            if (started) {
                out.add(r);
            }
        }
        if (out.isEmpty()) {
            out.add(from);
        }
        return out;
    }

    /**
     * Varias reliquias distintas de esa rareza, ninguna que ya lleves.
     *
     * <p>Si no quedan suficientes de su rareza se completa con las de abajo:
     * <b>menos de tres es peor que tres, pero un hueco vacio en la pantalla del
     * jefe es mucho peor que las dos cosas</b>. Con seis reliquias de jefe en el
     * catalogo esto solo hace falta en el tercer jefe de una run redonda.
     */
    public static List<AscentRelic> relics(final AscentRun run, final AscentRelic.Rarity rarity,
                                           final int howMany, final Random rnd) {
        final List<AscentRelic> out = new ArrayList<>();
        final Set<String> taken = owned(run);
        final ColorSet mios = colorsOf(run);
        // La rareza se tira POR HUECO, no una vez para los tres: asi las tres
        // que ofrece un jefe pueden no ser del mismo escalon, y de vez en
        // cuando una de ellas es legendaria. Tirarla una sola vez daria tres
        // legendarias juntas o ninguna, que son los dos extremos malos.
        while (out.size() < howMany) {
            final AscentRelic pick = pickRelic(run, taken, mios, rollRarity(rarity, rnd), rnd, false);
            if (pick == null) {
                break;
            }
            out.add(pick);
            taken.add(pick.getId());
        }
        return out;
    }

    /** Una lista con esa reliquia, o vacia si es {@code null}. */
    private static List<AscentRelic> one(final AscentRelic relic) {
        return relic == null ? List.of() : List.of(relic);
    }

    /**
     * Una reliquia libre de esa rareza, <b>de tus colores</b>, bajando de
     * escalon si no queda ninguna.
     *
     * <h2>El filtro de color (22-09-2026)</h2>
     *
     * <p>Este es el <b>unico</b> sitio por el que sale una reliquia para ti:
     * tesoro, tienda, elite, jefe y los eventos que dan reliquia llaman todos a
     * {@link #relic} o a {@link #relics}, y las dos acaban aqui. El principio 8
     * otra vez — una regla que vale para todas las reliquias va en el punto por
     * el que pasan todas, no en cada camino.
     *
     * <p>Las 37 de siempre no piden color, asi que <b>siguen saliendo
     * igual</b>: lo que el filtro decide es solo si ademas ves las nuevas. O
     * sea que un mazo mono-blanco no se queda con medio catalogo, se queda con
     * el catalogo entero <i>mas</i> las blancas — mas variedad relevante, no
     * menos. Por eso tampoco hace falta red por si no encaja ninguna.
     */
    private static AscentRelic pickRelic(final AscentRun run, final Set<String> taken, final ColorSet colors,
                                         final AscentRelic.Rarity rarity, final Random rnd,
                                         final boolean shield) {
        final Deck deck = AscentDecks.load(run);
        for (final AscentRelic.Rarity tier : tiersFrom(rarity)) {
            final List<AscentRelic> pool = new ArrayList<>();
            for (final AscentRelic r : AscentRelics.all()) {
                if (r.getRarity() == tier && !taken.contains(r.getId()) && r.fitsColors(colors)
                        && AscentRelics.fitsCommander(r, run.getMode(), deck)
                        && (shield || !AscentRelics.isShield(r))) {
                    pool.add(r);
                }
            }
            if (!pool.isEmpty()) {
                return pool.get(rnd.nextInt(pool.size()));
            }
        }
        return null;
    }

    /**
     * Las que ya llevas puestas, y las que has <b>vendido</b>: si la vendiste es
     * que no la querias, y ofrecertela otra vez seria un premio vacio. Por aqui
     * pasan los premios, la tienda y los eventos.
     */
    private static Set<String> owned(final AscentRun run) {
        final Set<String> mine = new HashSet<>(run.getRelicsGone());
        for (final AscentRelic r : run.relics()) {
            mine.add(r.getId());
        }
        return mine;
    }

    // ------------------------------------------------------------------

    /** El mismo sorteo sembrado que {@link AscentBattle}, y por lo mismo. */
    private static Random rng(final AscentRun run, final AscentNode node) {
        long h = run.getSeed() * 131L + run.getAct() * 17L;
        for (final char c : node.key().toCharArray()) {
            h = h * 31L + c;
        }
        return new Random(h);
    }
}
