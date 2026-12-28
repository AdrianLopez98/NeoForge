package forge.neo.ascent;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.function.Predicate;

import forge.card.CardRarity;
import forge.deck.Deck;
import forge.deck.DeckFormat;
import forge.deck.DeckSection;
import forge.deck.DeckgenUtil;
import forge.deck.generation.DeckGenPool;
import forge.deck.generation.DeckGenerator2Color;
import forge.deck.generation.DeckGenerator3Color;
import forge.deck.generation.DeckGenerator5Color;
import forge.deck.generation.DeckGeneratorBase;
import forge.deck.generation.DeckGeneratorMonoColor;
import forge.item.PaperCard;
import forge.localinstance.properties.ForgePreferences;
import forge.model.FModel;
import forge.neo.deck.GeneratedDecks;
import forge.util.MyRandom;

/**
 * El mazo con el que empieza una run. <b>Generado, y flojo a proposito.</b>
 *
 * <h2>Las dos cosas que tiene que ser</h2>
 *
 * <p><b>1. Distinto cada vez.</b> Un roguelike vive de que dos runs no se
 * parezcan. Si el mazo de salida fuera fijo, las primeras cuatro o cinco
 * decisiones serian identicas siempre — y son las que marcan el resto.
 *
 * <p><b>2. Malo.</b> Y esto es igual de importante, o mas. Todo el modo consiste
 * en <i>mejorar</i> un mazo eligiendo cartas nodo a nodo. Si el mazo de salida
 * ya fuera bueno, las recompensas no se notarian y el bucle entero se queda sin
 * su recompensa. <b>Un mazo semilla fuerte se carga el modo</b> mas que uno
 * aburrido.
 *
 * <h2>Como se consigue cada modo</h2>
 *
 * <table>
 *   <tr><th>Estandar</th><td>Uno o <b>dos colores como mucho</b>, y solo cartas
 *       <b>comunes e infrecuentes</b>. Es el mazo de principiante: hace lo que
 *       dice, sin cartas que ganen la partida solas.</td></tr>
 *   <tr><th>Commander</th><td>El comandante lo <b>eliges tu</b> (o sale uno al
 *       azar si no eliges), y el mazo se monta a su alrededor con su mecanica —
 *       eso lo hace el motor. Pero con <b>bracket 1 o 2</b>, que es la escala
 *       oficial de potencia de Commander: bracket 1-2 es mazo casual, sin
 *       combos ni cartas que rompen la partida.</td></tr>
 * </table>
 *
 * <p>Ninguna de las dos cosas es logica nuestra: los colores los limita
 * {@code buildColorDeck} con la seleccion que se le pasa, la rareza un
 * {@code Predicate} que el propio generador acepta, y el bracket es el
 * parametro {@code maxBracket} de {@code generateRandomCommanderDeck}. Nosotros
 * solo decidimos que pedir.
 *
 * <h2>Flojo NO quiere decir incoherente (20-09-2026)</h2>
 *
 * <p>Hasta hoy el mazo de Commander se pedia con {@code isCardGen = false}, o
 * sea <b>99 cartas legales del color</b> sin mirar que hace el comandante.
 * Reportado por un jugador en Reddit, y tenia toda la razon: <i>"the deckgen is
 * a bit sad, it prevents using synergetic commanders at all"</i>. Y lo dicho en
 * el §"Malo" no lo justificaba — una cosa es que el mazo sea <b>debil</b>, que
 * es lo que hace que mejorarlo se note, y otra que <b>no vaya de nada</b>, que
 * es lo que hace que el comandante que elegiste de siete mil de nada.
 *
 * <p>Asi que se pide con {@code isCardGen = true}, que es el generador del
 * boton <i>"Generar mazo"</i> de Forge: tira de la matriz de mazos reales
 * ({@link AscentSynergy}) y devuelve algo que va de lo que va el comandante. No
 * sube la potencia — el {@code maxBracket} sigue siendo el mismo — sube la
 * <b>coherencia</b>, que son cosas distintas.
 *
 * <p>Con dos cuidados, y los dos importan:
 * <ul>
 *   <li><b>La matriz no conoce a todos los comandantes.</b> Solo a los que
 *       aparecen en los mazos que Forge trae; de los 10.824 jugables, la
 *       mayoria no esta. Al que no, se le monta el mazo como siempre: mejor un
 *       mazo por color que ninguno.</li>
 *   <li><b>El recorte se comia justo la parte coherente</b>, y por eso existe
 *       {@link #signature}. Ver ahi.</li>
 * </ul>
 *
 * <h2>El recorte</h2>
 *
 * <p>El motor genera mazos de 60 y de 100; una run empieza con 30 (Estandar) o
 * 60 (Commander). Recortar si es nuestro, y no es tonto: se guarda la
 * proporcion de tierras y se prefieren los costes bajos. Un recorte al azar
 * deja mazos de nueve tierras y cuatro bombas de coste siete, que no es
 * "variado": es roto.
 *
 * <p>Y con <b>dos colores pedidos</b> en Estandar, un tercio de los hechizos y
 * de las basicas es de cada uno (06-10-2026, {@link #COLOUR_SHARE}): el recorte
 * por coste, a secas, sacaba blanco-negro con una sola carta negra.
 *
 * <p><b>Lo que tiene que variar son las cartas, no si el mazo se puede jugar.</b>
 */
public final class AscentSeedDeck {

    private AscentSeedDeck() {
    }

    /** Cuantas cartas tiene el mazo de salida en Estandar. */
    public static final int STANDARD_SIZE = 30;

    /**
     * Y en Commander, sin contar al comandante.
     *
     * <p><b>Sesenta, y no veinte como al principio.</b> Reportado jugando
     * (05-09-2026): <i>"no puede ser que el mazo que se me genere sea de veinte
     * cartas y el del rival de 99"</i>. Y no es una cuestion de sensacion: en
     * Commander se sale con 40 vidas y las partidas duran, asi que con veinte
     * cartas el riesgo real no es perder el duelo — es <b>quedarse sin
     * biblioteca</b> y perder por decking con vidas de sobra, que es la forma
     * mas absurda de terminar una run de cuarenta minutos.
     *
     * <p>Lo que cuesta: una carta de premio se nota menos dentro de sesenta que
     * dentro de veinte. Se acepta a proposito — un mazo que no se puede jugar
     * hasta el final no se mejora, se pierde.
     *
     * <p><b>Estandar se queda en {@link #STANDARD_SIZE}</b>: ahi sales con 20
     * vidas y las partidas se acaban mucho antes de agotar treinta cartas.
     */
    public static final int COMMANDER_SIZE = 60;

    /** Que parte del mazo son tierras. Doce de treinta es la proporcion de siempre. */
    private static final double LAND_RATIO = 0.40;

    /**
     * Cuantas cartas se salvan del recorte <b>por pegar con el comandante</b>.
     *
     * <p>Son las <i>cartas de salida</i> de un personaje de Slay the Spire: no
     * hacen el mazo bueno, pero dicen <b>a que juega</b>. Sin ellas, activar el
     * generador coherente no serviria de nada — {@link #trim} se queda con los
     * hechizos mas baratos, y lo primero que se lleva por delante es justo el
     * remate caro alrededor del cual se habia montado el mazo.
     *
     * <p>Seis de los ~36 hechizos que caben. No mas: el mazo de salida tiene que
     * seguir siendo <b>flojo</b>, y seis cartas tematicas son un plan que se
     * reconoce, mientras que veinte serian ya un mazo hecho y las recompensas
     * dejarian de notarse.
     */
    private static final int SIGNATURE = 6;

    /**
     * Entre que costes se salva una.
     *
     * <p><b>El techo</b>: salvar la bomba de ocho del pozo no es dar tematica,
     * es meter en un mazo de 24 tierras una carta que no se va a lanzar nunca.
     *
     * <p><b>Y el suelo, que es el que costo una corrida de {@code ascentcheck}
     * entenderlo.</b> La primera version salvaba las cartas <b>mas asociadas</b>
     * al comandante sin mirar el coste, que suena bien y no hace nada: lo mas
     * asociado a cualquier comandante de Commander es <i>Sol Ring</i>,
     * <i>Command Tower</i>, <i>Arcane Signet</i> — cartas de uno y dos que el
     * relleno por coste ascendente <b>ya iba a coger igual</b>. O sea que los
     * seis huecos reservados se gastaban en cartas que no necesitaban hueco, y
     * el mazo seguia saliendo sin una sola carta de cuatro para arriba: la
     * sonda lo midio en 3 de cada 5 mazos.
     *
     * <p>Reservar solo tiene sentido para lo que <b>se iba a caer</b>. De ahi el
     * suelo: lo barato se defiende solo.
     */
    private static final int SIGNATURE_MAX_CMC = 6;

    /** Ver {@link #SIGNATURE_MAX_CMC}: lo barato no necesita que se le reserve nada. */
    private static final int SIGNATURE_MIN_CMC = 4;

    /**
     * El techo de potencia del mazo de Commander de salida.
     *
     * <p>Es la escala oficial de brackets de Commander, que el motor calcula con
     * {@code CommanderBracketCalculator}: 1 es "exhibicion", 2 "nucleo". A
     * partir de 3 empiezan los mazos afilados, y eso aqui sobra.
     */
    private static final int MAX_BRACKET = 2;

    /**
     * De que rarezas se monta el mazo de principiante.
     *
     * <p>Sin raras ni miticas. Es la forma mas limpia de que el mazo sea flojo
     * sin tener que juzgar carta por carta: las cartas que ganan solas casi
     * siempre son raras.
     */
    private static final Predicate<PaperCard> BEGINNER =
            c -> {
                // La rareza de siempre, no la del arte que tengas puesto.
                final CardRarity r = StablePrint.rarity(c);
                return r == CardRarity.Common || r == CardRarity.Uncommon || r == CardRarity.BasicLand;
            };

    /**
     * Monta el mazo de salida de una run nueva, sin Ascension.
     *
     * @param mode      con que reglas se juega
     * @param commander en Commander, el que eligio el jugador; {@code null} para
     *                  que salga uno al azar. En Estandar se ignora
     * @param name      como se va a llamar el {@code .dck}
     */
    public static Deck generate(final AscentRun.Mode mode, final PaperCard commander,
                                final String name) {
        return generate(mode, commander, name, 0);
    }

    /**
     * Igual, con Ascension: a partir del nivel 3 el mazo sale con una carta
     * maldita (§curse).
     */
    public static Deck generate(final AscentRun.Mode mode, final PaperCard commander,
                                final String name, final int ascension) {
        return generate(mode, commander, name, ascension, NO_COLOURS);
    }

    /** Ningun color pedido: el mazo de Estandar se sortea como siempre. */
    public static final byte NO_COLOURS = 0;

    /**
     * Igual, con los <b>colores que pidio el jugador</b> para el mazo de
     * Estandar.
     *
     * <h2>Por que solo en Estandar, y por que dos como mucho</h2>
     *
     * <p>En Commander los colores no son una eleccion: los manda la identidad
     * del comandante, y el motor rechaza el mazo si te sales. En Estandar si lo
     * son, y hasta el 22-09-2026 los sorteaba el juego — o sea que la decision
     * mas grande de la run (con que vas a jugar cuarenta minutos) se tomaba
     * sola.
     *
     * <p>El <b>tope de dos</b> no es un limite de la pantalla por comodidad: es
     * que el mazo de salida son {@value #STANDARD_SIZE} cartas con doce
     * tierras. A tres colores, la mitad de las manos no se pueden lanzar; a
     * cinco no se puede jugar. Ofrecerlo seria ofrecer una opcion que rompe la
     * run sin decirlo (principio 6: lo que no se puede deshacer, hay que evitar
     * que pase).
     *
     * @param colours mascara de {@code MagicColor}, o {@link #NO_COLOURS} para
     *                que salgan al azar. Se ignora en Commander
     */
    public static Deck generate(final AscentRun.Mode mode, final PaperCard commander,
                                final String name, final int ascension, final byte colours) {
        return generate(mode, commander, name, ascension, colours, AscentPool.ALL);
    }

    /**
     * Igual, con las cartas de solo unas expansiones ({@link AscentPool}).
     *
     * <p>El generador de Estandar ya admite un filtro y se le pasa; el de
     * Commander no, asi que su mazo se convierte despues ({@link AscentPool#restrict}).
     * Y se convierte tambien el de Estandar, por si el generador colara una
     * tierra o una carta que el filtro no ve: el mazo de salida de una run
     * "hasta Fourth Edition" no puede traer UNA sola carta moderna. La
     * maldicion va despues, porque es una carta de la Ascension y no del pozo.
     */
    public static Deck generate(final AscentRun.Mode mode, final PaperCard commander,
                                final String name, final int ascension, final byte colours,
                                final AscentPool pool) {
        return generate(mode, commander, null, name, ascension, colours, pool);
    }

    /** Igual, con companero de mando ({@link #partnersFor}); null = sin el. */
    public static Deck generate(final AscentRun.Mode mode, final PaperCard commander, final PaperCard partner,
                                final String name, final int ascension, final byte colours,
                                final AscentPool pool) {
        return generate(mode, commander, partner, name, ascension, colours, pool, null);
    }

    /**
     * Igual, con el <b>tema</b> del mazo de Estandar ({@link AscentDeckTheme});
     * null = sin tema, y entonces no se tira ni un dado de mas: los codigos sin
     * tema dan el mismo mazo que daban.
     */
    static Deck generate(final AscentRun.Mode mode, final PaperCard commander, final PaperCard partner,
                         final String name, final int ascension, final byte asked,
                         final AscentPool pool, final String theme) {
        final AscentPool p = pool == null ? AscentPool.ALL : pool;
        final boolean themed = theme != null && mode == AscentRun.Mode.STANDARD;
        // El azar de lo que viene DESPUES del generador, apartado antes: los
        // generadores de Forge acaban eligiendo dibujos con el mismo azar
        // (Deck.optimiseCardArt), y gastan mas o menos tiradas segun el arte.
        final Random after = new Random(MyRandom.getRandom().nextLong());
        final byte colours = themed && asked == NO_COLOURS
                ? AscentDeckTheme.coloursFor(theme, p, MyRandom.getRandom()) : asked;
        Deck deck = mode == AscentRun.Mode.COMMANDER
                ? commander(commander, partner, name, p)
                : standard(name, colours, p);
        if (!p.isAll()) {
            deck = p.restrict(deck, mode, after);
        }
        if (themed) {
            AscentDeckTheme.apply(deck, theme, colours, p, after);
        }
        // Tus artes favoritos, si los recuerdas (AscentArt): con "todas" el
        // mazo no ha pasado por printing(). Solo el dibujo: misma carta.
        deck = AscentArt.withFavourites(deck, p);
        if (ascension >= 3) {
            curse(deck);
        }
        return deck;
    }

    /** Igual, dejando que el comandante salga al azar. */
    public static Deck generate(final AscentRun.Mode mode, final String name) {
        return generate(mode, null, name);
    }

    /**
     * Ascension 3: una carta maldita en el mazo de salida.
     *
     * <p>No se AÑADE: el tamano del mazo es una invariante que se da por
     * sentada en el resto del modo (30 en Estandar, 60 + comandante en
     * Commander), y el suelo de la tienda ({@code AscentShop.MIN_DECK}) cuenta
     * sobre ese numero. Se <b>sustituye</b> un hechizo cualquiera por
     * {@link #CURSED_CARD}.
     *
     * <p>Y es una carta <b>real</b> del motor, no un invento nuestro:
     * {@code Millstone}, un artefacto sin color que no hace nada por ti — la
     * unica forma de que dane a alguien es activarla sobre OTRO jugador, asi
     * que lo unico que te cuesta es el hueco del mazo. Sin color a proposito:
     * vale igual en un Estandar mono-color que en cualquier identidad de
     * Commander, sin tener que elegir una version por color.
     */
    static void curse(final Deck deck) {
        final PaperCard cursed = FModel.getMagicDb().getCommonCards().getCard(CURSED_CARD);
        if (cursed == null) {
            return; // no deberia faltar nunca; mejor un mazo sin maldicion que uno roto
        }
        PaperCard toDrop = null;
        for (final Map.Entry<PaperCard, Integer> e : StablePrint.inOrder(deck.getMain())) {
            if (!e.getKey().getRules().getType().isLand()) {
                toDrop = e.getKey();
                break;
            }
        }
        if (toDrop == null) {
            return; // mazo sin hechizos (no deberia pasar): mejor dejarlo tal cual
        }
        deck.getMain().remove(toDrop);
        deck.getMain().add(cursed);
    }

    /** La carta maldita de la Ascension 3. */
    private static final String CURSED_CARD = "Millstone";

    // ------------------------------------------------------------------
    //  Estandar: mono o dos colores, y de principiante
    // ------------------------------------------------------------------

    private static Deck standard(final String name, final byte colours, final AscentPool pool) {
        return standard(name, colours, pool, STANDARD_SIZE);
    }

    /** Cuantas cartas tiene el mazo de salida de una Quest de Estandar por colores. */
    public static final int QUEST_SIZE = 60;

    /**
     * El mazo de salida de una <b>Quest</b> de Estandar eligiendo solo los
     * colores (Discord, 13-10-2026: <i>"another mode that we only choose the
     * starting color just like ascension"</i>). El mismo mazo flojo de Ascenso
     * (comunes e infrecuentes, uno o dos colores), pero de {@link #QUEST_SIZE}:
     * la Quest juega con las reglas de construido de siempre.
     *
     * @param colours mascara de {@code MagicColor}, o {@link #NO_COLOURS} al azar
     */
    public static Deck questStarter(final String name, final byte colours, final AscentPool pool) {
        final AscentPool p = pool == null ? AscentPool.ALL : pool;
        if (Integer.bitCount(colours & 0xFF) > MAX_COLOURS) {
            return manyColours(name, colours, p, QUEST_SIZE);
        }
        return standard(name, colours, p, QUEST_SIZE);
    }

    /** Cuantos colores como mucho se pueden pedir en la Quest (Ascenso: {@link #MAX_COLOURS}). */
    public static final int QUEST_MAX_COLOURS = 5;

    /**
     * El mazo de Quest de TRES A CINCO colores (13-10-2026, Ana: <i>"si alguien
     * elige un mazo de cinco colores, que le genere lo mas usable posible"</i>).
     * Solo la Quest llega aqui: en Ascenso el selector no deja pasar de dos y
     * {@link #standard} no cambia, asi que las semillas dan el mismo mazo.
     *
     * <p>El generador de Forge sabe de 3 y de 5 colores; con 4 tira del de 5.
     * Por eso el filtro se queda con lo que este <b>dentro</b> de los colores
     * pedidos (identidad, tierras incluidas): sin el, pedir cuatro traeria el
     * quinto. Y luego lo mismo que con dos: cada color con su parte de
     * hechizos ({@link #topUpColours}, {@link #colourFloor}) y de basicas
     * ({@link #ensureColorSources}), con la parte que da {@link #shareFor}.
     */
    private static Deck manyColours(final String name, final byte colours, final AscentPool pool,
                                    final int size) {
        final Predicate<PaperCard> inColours =
                c -> (c.getRules().getColorIdentity().getColor() & ~colours) == 0;
        final Predicate<PaperCard> filter = (pool.isAll() ? BEGINNER : BEGINNER.and(pool::allows)).and(inColours);
        final Deck full = colourDeck(namesOf(colours, QUEST_MAX_COLOURS), filter);
        topUpColours(full, colours, filter, size);
        return shown(trim(full, null, null, size, name, colours));
    }

    /**
     * Que parte de los huecos se le guarda a cada color pedido: un tercio con
     * dos ({@link #COLOUR_SHARE}, lo de siempre), y con tres o mas, la mitad
     * de un reparto a partes iguales (1/6 con tres, 1/10 con cinco): lo justo
     * para que ninguno se quede fuera, y el resto para lo que traiga el
     * generador. Con uno o ninguno da {@link #COLOUR_SHARE}, que es lo que se
     * usaba antes en todos los casos.
     */
    private static int shareFor(final byte wanted) {
        final int n = Integer.bitCount(wanted & 0xFF);
        return n <= MAX_COLOURS ? COLOUR_SHARE : 2 * n;
    }

    /**
     * {@code DeckgenUtil.buildColorDeck}, pero con las impresiones FIJAS
     * ({@link StablePrint}) en vez de las de tu arte preferido.
     *
     * <p>Es el mismo generador de Forge con el mismo filtro; lo que cambia es de
     * donde saca las cartas. El suyo tira de {@code getUniqueCards()}, y aunque
     * el filtro ya no mire el arte, por dentro completa el mazo sorteando entre
     * las que ya lleva EN EL ORDEN de su {@code ItemPool}, que depende de la
     * expansion de cada una ({@code DeckGeneratorBase.adjustDeckSize}): con otro
     * ajuste salia otro mazo. Las impresiones que se ensenyan se ponen al final
     * ({@link #shown}).
     */
    private static Deck colourDeck(final List<String> selection, final Predicate<PaperCard> filter) {
        final DeckGenPool pool = new DeckGenPool();
        for (final PaperCard c : FModel.getMagicDb().getCommonCards().getUniqueCards()) {
            pool.add(StablePrint.of(c));
        }
        final ForgePreferences prefs = FModel.getPreferences();
        RuntimeException last = null;
        // Como el suyo, se reintenta si el generador revienta; con un tope.
        for (int attempt = 0; attempt < 20; attempt++) {
            try {
                final DeckGeneratorBase gen;
                switch (selection.size()) {
                    case 1:
                        gen = new DeckGeneratorMonoColor(pool, DeckFormat.Constructed, filter, selection.get(0));
                        break;
                    case 2:
                        gen = new DeckGenerator2Color(pool, DeckFormat.Constructed, filter,
                                selection.get(0), selection.get(1));
                        break;
                    case 3:
                        gen = new DeckGenerator3Color(pool, DeckFormat.Constructed, filter,
                                selection.get(0), selection.get(1), selection.get(2));
                        break;
                    default:
                        gen = new DeckGenerator5Color(pool, DeckFormat.Constructed, filter);
                        break;
                }
                gen.setSingleton(prefs.getPrefBoolean(ForgePreferences.FPref.DECKGEN_SINGLETONS));
                gen.setUseArtifacts(!prefs.getPrefBoolean(ForgePreferences.FPref.DECKGEN_ARTIFACTS));
                final Deck deck = new Deck("Random deck : " + String.join(", ", selection));
                deck.getMain().addAll(gen.getDeck(60, false));
                return deck;
            } catch (final RuntimeException e) {
                last = e;
            }
        }
        throw last;
    }

    /**
     * El mazo ya montado, con el arte de los Ajustes: la impresion por defecto de
     * cada carta y el repaso de Forge ({@code Deck.optimiseCardArt}), que es lo
     * que hacia {@code buildColorDeck} antes del recorte. Solo el dibujo, y con
     * su propio azar.
     */
    private static Deck shown(final Deck deck) {
        final forge.deck.CardPool main = deck.getMain();
        final List<Map.Entry<PaperCard, Integer>> cards = StablePrint.inOrder(main);
        main.clear();
        for (final Map.Entry<PaperCard, Integer> e : cards) {
            final PaperCard unique = FModel.getMagicDb().getCommonCards().getUniqueByName(e.getKey().getName());
            final boolean same = unique != null && unique.getName().equals(e.getKey().getName());
            main.add(same ? unique : e.getKey(), e.getValue());
        }
        final Random shared = MyRandom.getRandom();
        MyRandom.setRandom(new Random(cards.size()));
        try {
            deck.optimiseCardArt(null);
        } finally {
            MyRandom.setRandom(shared);
        }
        return deck;
    }

    private static Deck standard(final String name, final byte colours, final AscentPool pool,
                                 final int size) {
        // El motor ofrece {1,2,3} y {1,2,3,5} colores; ninguno vale para un
        // mazo de 30 cartas, asi que se le pasa la seleccion a mano.
        //
        // Los nombres que entiende son los de MagicColor.Constant ("white",
        // "blue"...). Cualquier otra cosa —el "Random" de toda la vida— cae en
        // el `fromName(...) == 0` de DeckGeneratorMonoColor y le hace sortear
        // el color. O sea que pedir y no pedir es el MISMO camino, solo cambia
        // la cadena: por eso esto no anyade un generador nuevo que mantener.
        final List<String> selection = new ArrayList<>();
        if (colours != NO_COLOURS) {
            for (final String nombre : namesOf(colours)) {
                selection.add(nombre);
            }
        }
        if (selection.isEmpty()) {
            final int howMany = 1 + MyRandom.getRandom().nextInt(2);
            for (int i = 0; i < howMany; i++) {
                selection.add("Random");
            }
        }
        final Predicate<PaperCard> filter = pool.isAll() ? BEGINNER : BEGINNER.and(pool::allows);
        final Deck full = colourDeck(selection, filter);
        // La mascara de lo que de verdad se ha pedido: namesOf ya ha recortado
        // a dos, asi que tres letras marcadas no llegan aqui como tres. Y el
        // "Random" de toda la vida da 0, o sea que sin pedir nada esto no hace
        // nada.
        byte wanted = NO_COLOURS;
        for (final String nombre : selection) {
            wanted |= forge.card.MagicColor.fromName(nombre);
        }
        if (Integer.bitCount(wanted & 0xFF) == MAX_COLOURS) {
            topUpColours(full, wanted, filter, size);
        } else {
            wanted = NO_COLOURS; // uno o al azar: el recorte de siempre
        }
        return shown(trim(full, null, null, size, name, wanted));
    }

    /**
     * Que parte de los hechizos se le guarda <b>a cada uno de los dos colores
     * pedidos</b>: un tercio ({@code 1 / COLOUR_SHARE}). Y lo mismo de las
     * basicas, en {@link #ensureColorSources}.
     *
     * <p><b>Un fallo medido (06-10-2026), no una preferencia.</b> Pidiendo
     * blanco-negro, 1 mazo de cada 40 salia mono-color y 25 de cada 40 dejaban
     * uno de los dos por debajo de un tercio — W=13 B=1, por ejemplo. Y
     * {@code ascentcheck} se ponia en rojo de vez en cuando con <i>"pidiendo
     * blanco-negro el mazo solo usa B"</i>.
     *
     * <p>La culpa era sobre todo del recorte, no del generador. El generador de
     * Forge mete unas <b>16 cartas distintas</b> con hasta cuatro copias, y
     * {@link #trim} se queda con los 18 hechizos mas baratos: unas <b>ocho
     * distintas</b>, casi todas del tramo de coste 0-2. Ocho tiradas de
     * "blanca o negra" salen torcidas mas a menudo de lo que parece: un mazo
     * bruto equilibrado (W=13 B=16) salia recortado W=13 B=1. A veces, ademas,
     * el generador ya viene torcido (W=4 B=21), y ahi no hay recorte que lo
     * salve: por eso existe {@link #topUpColours}.
     *
     * <p>Un tercio y no la mitad: deja otro tercio libre para lo que el
     * generador quiera (artefactos, multicolores, lo barato de cualquiera de
     * los dos), que es lo que hace que dos mazos blanco-negro no salgan
     * calcados.
     *
     * <p>⚠️ <b>Solo con DOS colores pedidos.</b> Con uno, o sin pedir, el
     * mazo sale exactamente como antes: asi los codigos de run de Commander,
     * de mono-color y del reto de la semana (que no pide colores) siguen
     * dando el mismo mazo que daban. Los de dos colores de la 1.0.15 previos
     * a esto, no.
     */
    private static final int COLOUR_SHARE = 3;

    /**
     * Si el generador trae <b>menos de un tercio</b> de hechizos de alguno de los
     * dos colores pedidos, se completa con los mas baratos de ese color sacados
     * de un mazo mono-color <b>del mismo generador</b>.
     *
     * <p>No se elige ninguna carta a mano: es {@code buildColorDeck} con el
     * mismo filtro (principiante y el pozo de la run), asi que lo que entra es
     * lo mismo que habria entrado en un mazo de ese color. Solo se anyaden
     * <b>los que faltan</b> — meter el mazo mono entero torceria el recorte
     * hacia el otro lado.
     *
     * <p>Y con el tope de copias del generador: las dos tiradas no se conocen,
     * asi que sin mirarlo podria salir una quinta copia.
     *
     * <p>Tira del mismo azar que el resto del mazo ({@code MyRandom}, que
     * {@link AscentRun#begin} siembra con la semilla de la run): la misma
     * semilla sigue dando el mismo mazo, en este ordenador y en otro. Lo vigila
     * {@code seedcheck}, que tiene una receta blanco-negro.
     */
    private static void topUpColours(final Deck full, final byte wanted,
                                     final Predicate<PaperCard> filter, final int size) {
        final int need = (size - landsFor(size)) / shareFor(wanted);
        final int maxCopies = FModel.getPreferences().getPrefBoolean(
                forge.localinstance.properties.ForgePreferences.FPref.DECKGEN_SINGLETONS) ? 1 : 4;
        for (int idx = 0; idx < forge.card.MagicColor.WUBRG.length; idx++) {
            final byte colour = forge.card.MagicColor.WUBRG[idx];
            if ((wanted & colour) == 0) {
                continue;
            }
            int have = 0;
            for (final Map.Entry<PaperCard, Integer> e : full.getMain()) {
                if (!e.getKey().getRules().getType().isLand() && hasColour(e.getKey(), colour)) {
                    have += e.getValue();
                }
            }
            if (have >= need) {
                continue;
            }
            final String colourName = forge.card.MagicColor.Constant.ONLY_COLORS.get(idx);
            final Deck mono = colourDeck(List.of(colourName), filter);
            final List<PaperCard> candidates = new ArrayList<>();
            for (final Map.Entry<PaperCard, Integer> e : StablePrint.inOrder(mono.getMain())) {
                if (!e.getKey().getRules().getType().isLand() && hasColour(e.getKey(), colour)) {
                    for (int i = 0; i < e.getValue(); i++) {
                        candidates.add(e.getKey());
                    }
                }
            }
            candidates.sort(Comparator.comparingInt(c -> c.getRules().getManaCost().getCMC()));
            final int before = have;
            for (final PaperCard c : candidates) {
                if (have >= need) {
                    break;
                }
                if (copiesOf(full, c.getName()) >= maxCopies) {
                    continue;
                }
                full.getMain().add(c);
                have++;
            }
            System.out.println("[ascenso] mazo de salida: el generador trajo " + before
                    + " hechizos " + colourName + " (hacen falta " + need + "); se anyaden "
                    + (have - before) + " de un mazo " + colourName);
        }
    }

    /** Si el coste de la carta lleva ese color (un multicolor cuenta para los dos). */
    private static boolean hasColour(final PaperCard card, final byte colour) {
        return (card.getRules().getManaCost().getColorProfile() & colour) != 0;
    }

    /** Cuantas copias hay de esa carta en el mazo, de cualquier edicion. */
    private static int copiesOf(final Deck deck, final String cardName) {
        int n = 0;
        for (final Map.Entry<PaperCard, Integer> e : deck.getMain()) {
            if (e.getKey().getName().equals(cardName)) {
                n += e.getValue();
            }
        }
        return n;
    }

    /**
     * Los nombres que el generador entiende, para esa mascara.
     *
     * <p>Recortado a <b>dos</b>: la pantalla ya no deja marcar mas, pero esto
     * lo llaman tambien los comprobadores y una run de tres colores con 30
     * cartas es injugable. El limite vive donde se construye el mazo, no solo
     * donde se pulsa — un limite que solo esta en la interfaz no es un limite.
     */
    private static List<String> namesOf(final byte colours) {
        return namesOf(colours, MAX_COLOURS);
    }

    private static List<String> namesOf(final byte colours, final int max) {
        final List<String> out = new ArrayList<>();
        if ((colours & forge.card.MagicColor.WHITE) != 0) {
            out.add(forge.card.MagicColor.Constant.WHITE);
        }
        if ((colours & forge.card.MagicColor.BLUE) != 0) {
            out.add(forge.card.MagicColor.Constant.BLUE);
        }
        if ((colours & forge.card.MagicColor.BLACK) != 0) {
            out.add(forge.card.MagicColor.Constant.BLACK);
        }
        if ((colours & forge.card.MagicColor.RED) != 0) {
            out.add(forge.card.MagicColor.Constant.RED);
        }
        if ((colours & forge.card.MagicColor.GREEN) != 0) {
            out.add(forge.card.MagicColor.Constant.GREEN);
        }
        while (out.size() > max) {
            out.remove(out.size() - 1);
        }
        return out;
    }

    /** Cuantos colores como mucho puede pedir un mazo de Estandar. */
    public static final int MAX_COLOURS = 2;

    // ------------------------------------------------------------------
    //  Commander: el que elijas, y con techo de potencia
    // ------------------------------------------------------------------

    private static Deck commander(final PaperCard chosen, final PaperCard partner, final String name,
                                  final AscentPool pool) {
        final PaperCard cmd = chosen != null ? chosen : randomCommander(pool);
        // El azar del tema, apartado antes del generador (ver generate).
        final long themeDice = MyRandom.getRandom().nextLong();
        if (cmd == null) {
            // Sin comandante no hay mazo de Commander. Falla ruidoso: montar
            // uno sin comandante daria una run rarisima sin decir por que.
            throw new IllegalStateException("no se ha podido elegir comandante para la run");
        }
        // CON COMPANERO (Discord, 21-10-2026): el generador de Forge solo
        // recibe un comandante y, si admite companero, le busca uno suyo al
        // azar. Se monta como "Generar mazo" del constructor
        // (GeneratedDecks.forCommandZone): para los dos, con su identidad
        // juntos y con el mismo techo de potencia de la run.
        if (chosen != null && partner != null) {
            Deck both = null;
            try {
                both = GeneratedDecks.forCommandZone(cmd, partner, DeckFormat.Commander,
                        new forge.deck.CardPool(), MAX_BRACKET);
            } catch (final RuntimeException e) {
                System.out.println("[ascenso] el mazo para " + cmd.getName() + " y " + partner.getName()
                        + " ha fallado: " + e);
            }
            if (both != null && both.getMain().countAll() > 0) {
                GeneratedDecks.fixCopyLimits(both, DeckFormat.Commander);
                return themed(trim(both, cmd, partner, COMMANDER_SIZE, name, NO_COLOURS), cmd, partner, themeDice);
            }
        }
        // El cuarto parametro es isCardGen, y es la diferencia entre un mazo
        // QUE PEGA con el comandante y noventa y nueve cartas legales de su
        // color. Ver el javadoc de arriba.
        // EL MISMO GENERADOR QUE LA QUEST (Ana, 03-11-2026: "que los dos modos
        // usen el mismo generador"). NeoCommanderDuels.starter: los candidatos de
        // la matriz de mazos reales y, si no conoce al comandante, el tema de su
        // carta (CommanderTheme), casi todo comunes y bracket 2. Ascenso solo
        // recorta despues a 60. Con un companero elegido sigue arriba, y si eso
        // falla o el de la Quest no sale, el de Forge de antes.
        Deck full = partner == null ? forge.neo.quest.NeoCommanderDuels.starter(cmd) : null;
        if ((full == null || full.getMain().countAll() == 0) && AscentSynergy.knows(cmd)) {
            try {
                full = DeckgenUtil.generateRandomCommanderDeck(
                        cmd, DeckFormat.Commander, false, true, MAX_BRACKET);
            } catch (final RuntimeException e) {
                // El generador coherente tira con comandantes raros. No es
                // motivo para quedarse sin run: se cae al de siempre.
                System.out.println("[ascenso] el generador coherente ha fallado con "
                        + cmd.getName() + ": " + e);
            }
        }
        if (full == null || full.getMain().countAll() == 0) {
            // maxBracket es lo que limita la potencia, y lo aplica el motor
            // (limitCardsToCommanderBracket). Solo hace caso entre 1 y 3.
            full = DeckgenUtil.generateRandomCommanderDeck(
                    cmd, DeckFormat.Commander, false, false, MAX_BRACKET);
        }
        // Antes de recortar: Gleemox cuesta 0, y el recorte se queda primero
        // con lo barato. Ver GeneratedDecks.
        GeneratedDecks.fixCopyLimits(full, DeckFormat.Commander);
        // EL COMPANERO QUE ELIGIO EL GENERADOR SE QUEDA (Discord, 24-10-2026:
        // "Since when is Wyll Red/blue?!"). Con un comandante que admite
        // companero (Wyll: "Choose a Background"), Forge le busca uno al azar y
        // monta el mazo con la identidad DE LOS DOS. El recorte solo ponia el
        // comandante en la zona de mando: se perdia el Background y quedaba un
        // mazo rojo y azul con un comandante rojo.
        // Y LA QUE ELIGIO EL JUGADOR, ANTES QUE NADA (Discord, 28-10-2026: "Jenny
        // ... her wife isn't around in the deck"). Si la matriz de mazos reales no
        // conoce a ninguno de los dos (Jenny Flint y Madame Vastra, de Doctor Who),
        // el mazo de los dos sale vacio y se llega aqui con un mazo de uno solo:
        // la pareja elegida iba al recorte como "ninguna" y desaparecia.
        final PaperCard pair = partner != null ? partner : generatedPartner(full, cmd);
        return themed(trim(full, cmd, pair, COMMANDER_SIZE, name, NO_COLOURS), cmd, pair, themeDice);
    }

    /**
     * Con un comandante que la matriz de mazos reales no conoce, el mazo solo
     * casa con sus colores: se le da un poco de su tribu (Discord, 31-10-2026,
     * Vona y Munda "a random mishmash"). Ver {@link AscentTheme}: criaturas por
     * criaturas del mismo coste, pocas, y con el mismo techo de bracket.
     * Con uno que si conoce, el mazo ya pega y no se toca.
     */
    private static Deck themed(final Deck deck, final PaperCard cmd, final PaperCard partner, final long dice) {
        if (AscentSynergy.knows(cmd) || partner != null && AscentSynergy.knows(partner)) {
            return deck;
        }
        final Random shared = MyRandom.getRandom();
        MyRandom.setRandom(new Random(dice));
        try {
            final int n = AscentTheme.apply(deck, cmd, partner, MAX_BRACKET);
            if (n > 0) {
                System.out.println("[ascenso] " + cmd.getName() + ": " + n + " criaturas de su tema ("
                        + String.join(", ", CommanderTheme.clues(cmd)) + ")");
            }
        } catch (final RuntimeException e) {
            // Un tema es un adorno: si falla, el mazo de sus colores de siempre.
            System.out.println("[ascenso] sin tema para " + cmd.getName() + ": " + e);
        } finally {
            MyRandom.setRandom(shared);
        }
        return deck;
    }

    /** El otro de la zona de mando que trae un mazo generado, o {@code null}. */
    static PaperCard generatedPartner(final Deck generated, final PaperCard cmd) {
        final forge.deck.CardPool zone = generated.get(DeckSection.Commander);
        if (zone == null) {
            return null;
        }
        for (final Map.Entry<PaperCard, Integer> e : zone) {
            if (!e.getKey().getName().equals(cmd.getName())) {
                return e.getKey();
            }
        }
        return null;
    }

    /**
     * Un comandante al azar de los que se pueden jugar.
     *
     * <p>Es la opcion "que elija el juego": no todo el mundo quiere leerse
     * ochocientos legendarios antes de empezar una run de cuarenta minutos.
     */
    public static PaperCard randomCommander() {
        return randomCommander(AscentPool.ALL);
    }

    /** Uno al azar de los que deja el pozo. */
    public static PaperCard randomCommander(final AscentPool pool) {
        // ⚠️ Del pozo YA filtrado, no de FModel.getCommanderPool() en crudo.
        // Aquel trae UNA ENTRADA POR IMPRESION, y eso rompia el sorteo de dos
        // maneras que no se ven: un comandante con ocho ediciones salia ocho
        // veces mas que uno con una, y ademas podian tocarte las cartas
        // rebalanceadas de Arena ("A-algo"), que el selector de al lado si
        // esconde. O sea que "Que elija el juego" y la lista que tienes
        // delante no ofrecian lo mismo. Cazado el 22-09-2026.
        final List<PaperCard> candidates = commanderPool(pool);
        if (candidates.isEmpty()) {
            return null;
        }
        return candidates.get(MyRandom.getRandom().nextInt(candidates.size()));
    }

    /**
     * Todos los comandantes que se pueden elegir, para la pantalla de montar la run.
     *
     * <p><b>Sin las rebalanceadas de Arena</b> (las que se llaman {@code A-algo}).
     * No es un capricho: ordenadas por nombre se van todas al principio, asi que
     * la primera pantalla del selector salia entera de cartas <i>A-</i> — que no
     * son las que nadie busca al elegir comandante, y encima parecen un fallo.
     * <p>Se filtran por <b>dos</b> condiciones y hacen falta las dos:
     * {@code isRebalanced()} sola solo quitaba 33 de las 10.824 — pregunta
     * {@code StaticData.isRebalanced(name)} con el nombre que <i>ya</i> lleva el
     * prefijo, asi que casi ninguna casa. El prefijo {@code A-} lo pone Forge
     * literal y no hay ninguna carta de Magic de verdad que empiece asi.
     */
    public static List<PaperCard> commanderPool() {
        return commanderPool(AscentPool.ALL);
    }

    /**
     * Los que deja el pozo de la run, con SU impresion: quien elige "hasta
     * Fourth Edition" quiere ver a los de Legends con el arte de Legends.
     */
    public static List<PaperCard> commanderPool(final AscentPool pool) {
        final List<PaperCard> all = allCommanders();
        if (pool == null || pool.isAll()) {
            return all;
        }
        final List<PaperCard> out = new ArrayList<>();
        for (final PaperCard c : all) {
            if (pool.allows(c)) {
                out.add(pool.printing(c));
            }
        }
        return out;
    }

    /**
     * El comandante que pide un codigo de run ({@link AscentSeed}): por nombre
     * si la receta es de aqui, o por su huella si se ha leido de un codigo.
     * {@code null} si no lo tienes (otra version de las cartas, u otro pozo).
     */
    public static PaperCard commanderFor(final AscentSeed.Recipe r) {
        if (r == null || !r.hasCommander()) {
            return null;
        }
        for (final PaperCard c : commanderPool(r.pool)) {
            if (r.commander != null ? c.getName().equals(r.commander)
                    : AscentSeed.commanderHash(c.getName()).equals(r.commanderHash)) {
                return c;
            }
        }
        return null;
    }

    /**
     * Los que pueden ir con ese comandante en la zona de mando: Partner con
     * Partner, "Partner with", los Friends forever y demas tipos, Background con
     * "Choose a Background" y Doctor con su companion. Lo dice el motor
     * ({@code CardRules.canBePartnerCommanders}); del mismo pozo que el
     * comandante. Vacio si no admite companero.
     */
    public static List<PaperCard> partnersFor(final PaperCard commander, final AscentPool pool) {
        final List<PaperCard> out = new ArrayList<>();
        if (commander == null || !commander.getRules().canBePartnerCommander()) {
            return out;
        }
        for (final PaperCard c : commanderPool(pool)) {
            if (!c.getName().equals(commander.getName())
                    && commander.getRules().canBePartnerCommanders(c.getRules())) {
                out.add(c);
            }
        }
        return out;
    }

    /**
     * La pareja FIJA de un comandante con "Partner with X" (Jenny Flint y
     * Madame Vastra, Alisaie y Alphinaud), o {@code null}. Sale marcada de
     * fabrica al elegirlo: sin ella el mazo se montaba para uno solo y nadie
     * echaba en falta un boton que ni sabia que existia (Discord, 28-10-2026:
     * <i>"Jenny Flint, for example, is missing her wife"</i>). Se puede quitar.
     */
    public static PaperCard fixedPartner(final PaperCard commander, final AscentPool pool) {
        if (commander == null) {
            return null;
        }
        final String mate = commander.getRules().getPartnerWith();
        if (mate == null || mate.isEmpty()) {
            return null;
        }
        for (final PaperCard c : partnersFor(commander, pool)) {
            if (c.getName().equals(mate)) {
                return c;
            }
        }
        return null;
    }

    /**
     * Ni prohibida en Commander ({@code res/formats/Casual/Commander.txt}) ni
     * solo impresa en ediciones de broma (tipo {@code FUNNY}: las Un-, las
     * Celebration Cards...). {@code DeckFormat.Commander} no mira ninguna de
     * las dos: no tiene filtro de cartas.
     */
    public static boolean seriousAndLegal(final PaperCard pc) {
        final forge.game.GameFormat cmd = FModel.getFormats().get("Commander");
        if (cmd != null && cmd.getFilterRules() != null && !cmd.getFilterRules().test(pc)) {
            return false;
        }
        for (final PaperCard p : FModel.getMagicDb().getCommonCards().getAllCards(pc.getName())) {
            final forge.card.CardEdition ed = FModel.getMagicDb().getEditions().get(p.getEdition());
            if (ed == null || ed.getType() != forge.card.CardEdition.Type.FUNNY) {
                return true;
            }
        }
        return false;
    }

    /** El companero que pide una receta, o {@code null} (como {@link #commanderFor}). */
    public static PaperCard partnerFor(final AscentSeed.Recipe r) {
        if (r == null || !r.hasPartner()) {
            return null;
        }
        for (final PaperCard c : partnersFor(commanderFor(r), r.pool)) {
            if (r.partner != null ? c.getName().equals(r.partner)
                    : AscentSeed.commanderHash(c.getName()).equals(r.partnerHash)) {
                return c;
            }
        }
        return null;
    }

    private static List<PaperCard> allCommanders() {
        // ⚠️ UNA CARTA POR NOMBRE. FModel.getCommanderPool() se construye con
        // getAllCards(), o sea TODAS LAS IMPRESIONES: el mismo legendario
        // aparecia cuatro u ocho veces seguidas en la rejilla. Reportado
        // jugando el 22-09-2026 ("the duplicates fill too much room and made it
        // hard to choose"), con 11.054 entradas para ~10.800 comandantes.
        //
        // Y explica el segundo sintoma del mismo reporte — "muestra todo el
        // rato el mismo arte" —, que no era un fallo aparte: cuando la
        // impresion exacta no esta en la cache, CardImages cae en OfflineArt,
        // que resuelve el fichero POR NOMBRE. Asi que las ocho impresiones
        // acababan pintando la misma ilustracion. A quien las tiene bajadas no
        // le pasa, que es justo por lo que no se veia desde aqui.
        //
        // Se queda la impresion canonica, la misma que ensenya el resto de la
        // aplicacion (getUniqueByName); si el motor no la da, la primera que
        // llegue, que es mejor que dejar fuera al comandante.
        final forge.card.CardDb db = FModel.getMagicDb().getCommonCards();
        final Map<String, PaperCard> byName = new java.util.LinkedHashMap<>();
        for (final Map.Entry<PaperCard, Integer> e : FModel.getCommanderPool()) {
            final PaperCard c = e.getKey();
            if (c.isRebalanced() || c.getName().startsWith("A-")) {
                continue;
            }
            byName.computeIfAbsent(c.getName(), n -> {
                final PaperCard best = db.getUniqueByName(n);
                return best != null && n.equals(best.getName()) ? best : c;
            });
        }
        final List<PaperCard> pool = new ArrayList<>(byName.values());
        pool.sort(Comparator.comparing(PaperCard::getName));
        return pool;
    }

    // ------------------------------------------------------------------

    /**
     * Garantiza que el mazo tenga base de mana, pase lo que pase.
     *
     * <p><b>Esto no es paranoia: es un fallo medido.</b> Los generadores del
     * motor devuelven de vez en cuando un mazo con <b>cero tierras</b> — una de
     * cada cuarenta aproximadamente, en los dos modos, comprobado con el
     * contador en bruto de {@link #lastRawLandCount()}. Un mazo sin tierras no
     * es un mazo flojo: es una run que se pierde en el primer nodo sin que el
     * jugador pueda hacer nada, y encima parecerria culpa del modo.
     *
     * <p>No se arregla en el motor (regla de oro) ni se reintenta la generacion
     * — reintentar tapa el sintoma y deja el mazo a merced de la siguiente
     * tirada. Se completa con <b>basicas de los colores que el mazo ya juega</b>,
     * que es lo que haria cualquiera montando el mazo a mano.
     *
     * <p>Si hace falta sitio, lo que se quita son los hechizos <b>mas caros</b>:
     * en un mazo de treinta cartas, la carta de coste siete es lo primero que
     * sobra.
     *
     * <p>⚠️ {@code wantLands} son las tierras que el mazo <b>necesita</b>, no
     * las que trajo el generador. Parece una obviedad y no lo es: la primera
     * version recibia {@code min(las que hay, las que hacen falta)}, asi que en
     * el unico caso que importa — el mazo que llega con <b>cero</b> tierras —
     * se le pedia "garantizame cero" y devolvia el mazo injugable tal cual. El
     * fallo no revienta y solo sale 1 de cada 40 mazos: lo caza la sonda 7 de
     * {@code ascentcheck}, y aun asi tardo dos corridas en aparecer.
     */
    private static void ensureManaBase(final Deck deck, final int wantLands, final int size) {
        int have = 0;
        // WUBRG y BASIC_LANDS estan en el MISMO orden (blanco, azul, negro,
        // rojo, verde), asi que el indice sirve para los dos.
        final java.util.Set<Integer> colors = new java.util.LinkedHashSet<>();
        for (final Map.Entry<PaperCard, Integer> e : StablePrint.inOrder(deck.getMain())) {
            if (e.getKey().getRules().getType().isLand()) {
                have += e.getValue();
            } else {
                for (int i = 0; i < forge.card.MagicColor.WUBRG.length; i++) {
                    if (e.getKey().getRules().getColorIdentity()
                            .hasAnyColor(forge.card.MagicColor.WUBRG[i])) {
                        colors.add(i);
                    }
                }
            }
        }
        if (have >= wantLands) {
            return;
        }

        final List<PaperCard> basics = new ArrayList<>();
        for (final int idx : colors) {
            final PaperCard b = FModel.getMagicDb().getCommonCards()
                    .getCard(forge.card.MagicColor.Constant.BASIC_LANDS.get(idx));
            if (b != null) {
                basics.add(b);
            }
        }
        if (basics.isEmpty()) {
            // Mazo sin un solo hechizo de color (todo artefactos): las basicas
            // de color no le sirven de nada, pero un Yermo si.
            final PaperCard wastes = FModel.getMagicDb().getCommonCards().getCard("Wastes");
            if (wastes != null) {
                basics.add(wastes);
            } else {
                return; // sin nada que anyadir, mejor dejarlo como esta que reventar
            }
        }

        int i = 0;
        while (have < wantLands) {
            if (deck.getMain().countAll() >= size && !dropCostliestSpell(deck)) {
                break; // no queda hechizo que quitar: el mazo se queda como esta
            }
            deck.getMain().add(basics.get(i++ % basics.size()));
            have++;
        }
    }

    /**
     * Reparte las basicas entre los colores que el mazo <b>de verdad juega</b>.
     *
     * <p><b>Esto tapa un fallo reportado jugando (11-09-2026):</b> <i>"me he
     * jugado un ascenso en estandar y me ha creado un mazo rojo con criaturas
     * blancas que necesitaban blanco, y no me ha metido tierras blancas.
     * Entonces seria imposible de jugar"</i>. Y es exactamente lo que pasaba.
     *
     * <p>El fallo NO estaba en el numero de tierras — {@link #ensureManaBase}
     * ya garantiza que haya doce — sino en <b>cuales</b>. {@link #trim} coge las
     * {@code needLands} primeras tierras <b>en el orden en que salen del
     * generador</b>, sin mirar el color. En un mazo de dos colores eso es una
     * loteria: si las doce primeras resultan ser Montanyas, las criaturas
     * blancas se quedan en la mano toda la partida. Y el mazo pasa todas las
     * comprobaciones que habia, porque tiene su cuenta de tierras entera.
     *
     * <p>Lo que se hace es lo que haria cualquiera montando el mazo a mano:
     * contar los <b>simbolos de color</b> de los hechizos que han entrado — no
     * su identidad de color, que cuenta igual un {W} obligatorio que un hibrido
     * — y repartir las basicas en esa proporcion, con <b>al menos una de cada
     * color que el mazo necesite</b>.
     *
     * <p>Solo se tocan las <b>basicas</b>. Una tierra no basica que trajo el
     * generador (una dual, una de utilidad) se queda donde esta: casi siempre es
     * mejor que la basica que la sustituiria, y quitarla para meter un Bosque
     * seria empeorar el mazo mientras se arregla.
     *
     * <p><b>No cambia el tamanyo del mazo</b>: se quitan N basicas y se ponen
     * N. Es una invariante del modo entero y no un detalle de esta funcion
     * — {@link #COMMANDER_SIZE} se da por sentado desde {@link #curse} hasta
     * los premios —, y se rompio de verdad con los mazos de cinco colores y
     * tres basicas (ver el bucle del presupuesto). Por eso ademas se comprueba
     * antes de tocar el mazo, en vez de confiar en que las cuentas salgan.
     *
     * <p>Con <b>dos colores pedidos</b> ({@code wanted}), el suelo de cada uno
     * no es una basica sino <b>un tercio</b> de los huecos ({@link #COLOUR_SHARE}):
     * es lo mismo que se le guarda en los hechizos, y un mazo con seis cartas
     * blancas de {W} y doce negras de {B}{B} se quedaria, por simbolos, con dos
     * Llanuras de diez.
     */
    private static void ensureColorSources(final Deck deck, final byte wanted) {
        // 1. Que colores PIDEN los hechizos, y cuanto. Los simbolos y no la
        //    identidad: un mazo con una sola carta blanca de coste {4}{W} no
        //    necesita la mitad de sus tierras blancas.
        final int[] pips = new int[forge.card.MagicColor.WUBRG.length];
        int totalPips = 0;
        for (final Map.Entry<PaperCard, Integer> e : deck.getMain()) {
            if (e.getKey().getRules().getType().isLand()) {
                continue;
            }
            final int[] shards = e.getKey().getRules().getManaCost().getColorShardCounts();
            for (int i = 0; i < pips.length; i++) {
                pips[i] += shards[i] * e.getValue();
                totalPips += shards[i] * e.getValue();
            }
        }
        if (totalPips == 0) {
            return; // mazo sin un solo simbolo de color: no hay nada que repartir
        }

        // 2. Cuantas basicas hay para repartir. Las no basicas se quedan como
        //    estan y ademas cuentan como fuente, asi que un mazo con duales
        //    necesita menos basicas de ese color.
        int slots = 0;
        final List<PaperCard> basicsOut = new ArrayList<>();
        final int[] fromNonBasic = new int[pips.length];
        for (final Map.Entry<PaperCard, Integer> e : deck.getMain()) {
            final PaperCard card = e.getKey();
            if (!card.getRules().getType().isLand()) {
                continue;
            }
            if (card.getRules().getType().isBasicLand()) {
                slots += e.getValue();
                for (int i = 0; i < e.getValue(); i++) {
                    basicsOut.add(card);
                }
            } else {
                for (int i = 0; i < pips.length; i++) {
                    if (card.getRules().getColorIdentity()
                            .hasAnyColor(forge.card.MagicColor.WUBRG[i])) {
                        fromNonBasic[i] += e.getValue();
                    }
                }
            }
        }
        if (slots == 0) {
            return; // solo tierras no basicas: no hay huecos que reasignar
        }

        // 3. El reparto, por resto mayor. Y con SUELO de una por color que el
        //    mazo pida: el caso que rompe la run no es "pocas blancas", es
        //    "ninguna blanca".
        final int[] want = new int[pips.length];
        final double[] rest = new double[pips.length];
        int given = 0;
        for (int i = 0; i < pips.length; i++) {
            if (pips[i] == 0) {
                continue;
            }
            final double exact = (double) slots * pips[i] / totalPips;
            final int floor = (wanted & forge.card.MagicColor.WUBRG[i]) != 0
                    ? Math.max(1, slots / shareFor(wanted)) : 1;
            want[i] = Math.max(floor, (int) Math.floor(exact));
            rest[i] = exact - Math.floor(exact);
            given += want[i];
        }
        if (given == 0) {
            return;
        }
        // Si el suelo de "una por color" se ha pasado del presupuesto, se le
        // quita al color mas servido. Pasa con un mazo de tres colores y pocas
        // basicas, y sin esto el mazo crece de tamanyo.
        while (given > slots) {
            int worst = -1;
            for (int i = 0; i < want.length; i++) {
                if (want[i] > 1 && (worst < 0 || want[i] > want[worst])) {
                    worst = i;
                }
            }
            if (worst >= 0) {
                want[worst]--;
                given--;
                continue;
            }
            // Todos a uno y AUN sobran colores: hay menos huecos de basica que
            // colores que pagar, asi que el suelo de "una por color" no cabe y
            // hay que dejar alguno fuera.
            //
            // ⚠️ Aqui se cortaba el bucle ("se deja como esta"), y era justo
            // lo que hacia CRECER el mazo: abajo se quitan {@code slots}
            // basicas y se ponen {@code given}, asi que salir de aqui con
            // given > slots devuelve un mazo de 61 o 62 cartas. Lo cazaba
            // {@code ascentcheck} una corrida de cada varias — "1 mazo con un
            // tamanyo que no es el pedido" — y al repetir salia en verde,
            // porque depende del comandante que toque. El caso real: Ashling,
            // the Limitless, identidad WUBRG, 24 tierras de las que solo TRES
            // son basicas (el generador le da duales y de utilidad) y cinco
            // colores que pagar: 3 huecos, 5 suelos, mazo de 62.
            //
            // Se queda fuera el color que MENOS se paga y, a igualdad, el que
            // ya tenga mas fuentes no basicas — que es ademas el motivo de que
            // queden tan pocos huecos.
            int drop = -1;
            for (int i = 0; i < want.length; i++) {
                if (want[i] <= 0) {
                    continue;
                }
                if (drop < 0 || pips[i] < pips[drop]
                        || (pips[i] == pips[drop] && fromNonBasic[i] > fromNonBasic[drop])) {
                    drop = i;
                }
            }
            if (drop < 0) {
                break; // no puede pasar: given > slots >= 0 obliga a algun want > 0
            }
            given -= want[drop];
            want[drop] = 0;
        }
        // Y lo que sobre, al color con el resto mas alto. Sin esto un mazo
        // mono-color con doce huecos se quedaria con once tierras.
        while (given < slots) {
            int best = -1;
            for (int i = 0; i < want.length; i++) {
                if (pips[i] == 0) {
                    continue;
                }
                // El descuento por las no basicas entra aqui: un color que ya
                // tiene fuentes de una dual pide menos basicas que otro que no
                // tiene ninguna.
                final double score = rest[i] - 0.15 * fromNonBasic[i];
                if (best < 0 || score > rest[best] - 0.15 * fromNonBasic[best]) {
                    best = i;
                }
            }
            if (best < 0) {
                break;
            }
            want[best]++;
            rest[best] -= 1;
            given++;
        }

        // 4. Fuera las viejas, dentro las nuevas. Si alguna basica no existe en
        //    la base de datos (no deberia pasar nunca) se deja el mazo como
        //    estaba: mejor un mazo desequilibrado que uno corto.
        final List<PaperCard> basicsIn = new ArrayList<>();
        for (int i = 0; i < want.length; i++) {
            if (want[i] <= 0) {
                continue;
            }
            final PaperCard b = FModel.getMagicDb().getCommonCards()
                    .getCard(forge.card.MagicColor.Constant.BASIC_LANDS.get(i));
            if (b == null) {
                return;
            }
            for (int n = 0; n < want[i]; n++) {
                basicsIn.add(b);
            }
        }
        // Y la red, porque "se quitan N y se ponen N" es hasta aqui un
        // RAZONAMIENTO, y un razonamiento no se ejecuta: si las cuentas no
        // cuadran se deja el mazo COMO ESTABA. Un mazo con las basicas mal
        // repartidas se puede jugar; uno de 61 cartas rompe el tamanyo que el
        // resto del modo da por sentado (COMMANDER_SIZE / STANDARD_SIZE, ver
        // curse()) y enciende ascentcheck de forma intermitente.
        if (basicsIn.size() != basicsOut.size()) {
            System.out.println("[ascenso] el reparto de basicas no cuadra ("
                    + basicsOut.size() + " huecos -> " + basicsIn.size()
                    + " tierras): se deja el mazo tal cual");
            return;
        }
        for (final PaperCard old : basicsOut) {
            deck.getMain().remove(old);
        }
        for (final PaperCard neu : basicsIn) {
            deck.getMain().add(neu);
        }
    }

    /**
     * Las cartas del mazo generado que <b>hay que salvar del recorte</b>.
     *
     * <p>Las mas asociadas a este comandante en la matriz de Forge
     * ({@link AscentSynergy}), hasta {@link #SIGNATURE} y de coste entre
     * {@link #SIGNATURE_MIN_CMC} y {@link #SIGNATURE_MAX_CMC} — lo barato no se
     * salva porque no hace falta salvarlo, ver ahi.
     *
     * <p><b>Por que hace falta, aunque el mazo ya venga coherente:</b>
     * {@link #trim} se queda con los hechizos <b>mas baratos</b>, y esa regla
     * existe por un motivo que sigue en pie (una run empieza con poco mana).
     * Pero aplicada a secas se come justo lo que hacia que el mazo fuera de
     * este comandante y no de cualquiera: el remate de cinco o seis. Asi que en
     * vez de cambiar la regla se le <b>reservan seis huecos</b> a lo tematico y
     * el resto se recorta igual que antes.
     *
     * <p>En Estandar no hay comandante, y entonces esto no hace nada: devuelve
     * la lista vacia y el recorte es exactamente el de siempre.
     */
    private static List<PaperCard> signature(final List<PaperCard> spells,
                                             final PaperCard commander) {
        final List<PaperCard> out = new ArrayList<>();
        if (commander == null) {
            return out;
        }
        // Lo que hay en el mazo, por nombre: la matriz habla de nombres y aqui
        // se necesita la impresion concreta que trajo el generador.
        final java.util.Map<String, PaperCard> inDeck = new java.util.HashMap<>();
        for (final PaperCard c : spells) {
            final int cmc = c.getRules().getManaCost().getCMC();
            if (cmc >= SIGNATURE_MIN_CMC && cmc <= SIGNATURE_MAX_CMC) {
                inDeck.putIfAbsent(c.getName(), c);
            }
        }
        for (final PaperCard weighted : AscentSynergy.byWeight(commander)) {
            final PaperCard mine = inDeck.remove(weighted.getName());
            if (mine != null) {
                out.add(mine);
                if (out.size() >= SIGNATURE) {
                    break;
                }
            }
        }
        return out;
    }

    /** Quita el hechizo mas caro del mazo. Devuelve si quito alguno. */
    private static boolean dropCostliestSpell(final Deck deck) {
        PaperCard worst = null;
        int worstCmc = -1;
        for (final Map.Entry<PaperCard, Integer> e : StablePrint.inOrder(deck.getMain())) {
            if (e.getKey().getRules().getType().isLand()) {
                continue;
            }
            final int cmc = e.getKey().getRules().getManaCost().getCMC();
            if (cmc > worstCmc) {
                worstCmc = cmc;
                worst = e.getKey();
            }
        }
        if (worst == null) {
            return false;
        }
        deck.getMain().remove(worst);
        return true;
    }

    /**
     * Recorta un mazo del motor a {@code size} cartas, sin romperlo.
     *
     * <p>Tierras primero, hasta la proporcion; luego hechizos por coste
     * ascendente. Lo que sobra se tira. Y al final,
     * {@link #ensureManaBase} se asegura de que haya con que jugar.
     */
    /** Cuantas tierras trajo el ultimo mazo del generador, ANTES de recortar. */
    private static volatile int lastRawLands = -1;

    /** Solo para el comprobador: distinguir un fallo del generador de uno del recorte. */
    public static int lastRawLandCount() {
        return lastRawLands;
    }

    /** Cuantas tierras lleva un mazo de salida de ese tamanyo. */
    /**
     * La curva objetivo de los hechizos de un mazo de salida de Commander, en
     * 36avos: de coste 0-1, 2, 3, 4, 5 y 6 o mas. Baja a proposito (una run
     * empieza con poco mana) pero con algo arriba que jugar.
     */
    private static final int[] CURVE = {4, 9, 9, 7, 4, 3};

    /**
     * Rellena {@code out} hasta {@code spellSlots} hechizos siguiendo
     * {@link #CURVE}: a cada tramo le toca su parte, descontando lo que ya
     * hay (lo tematico y el suelo de colores). Lo que se usa sale de
     * {@code spells}; si un tramo no tiene bastantes, el hueco lo llena luego
     * el recorte de siempre, con lo mas barato.
     */
    private static void curveFill(final List<PaperCard> spells, final Deck out, final int spellSlots) {
        final int total = java.util.Arrays.stream(CURVE).sum();
        final int[] want = new int[CURVE.length];
        int given = 0;
        for (int b = 0; b < CURVE.length; b++) {
            want[b] = (int) Math.round((double) spellSlots * CURVE[b] / total);
            given += want[b];
        }
        want[2] += spellSlots - given;
        for (final Map.Entry<PaperCard, Integer> e : out.getMain()) {
            if (!e.getKey().getRules().getType().isLand()) {
                want[bucket(e.getKey())] -= e.getValue();
            }
        }
        // Lo tematico puede traer mas de un coste de lo que le toca a su tramo
        // (seis de coste 5 y caben cuatro): lo que sobra se quita de los otros,
        // empezando por los mas caros. Si no, cada tramo se llenaba igual y el
        // mazo salia con 61 o 62 cartas (26-12-2026).
        int over = 0;
        for (int b = 0; b < want.length; b++) {
            if (want[b] < 0) {
                over -= want[b];
                want[b] = 0;
            }
        }
        for (int b = want.length - 1; b >= 0 && over > 0; b--) {
            final int less = Math.min(over, want[b]);
            want[b] -= less;
            over -= less;
        }
        for (final java.util.Iterator<PaperCard> it = spells.iterator(); it.hasNext(); ) {
            final PaperCard c = it.next();
            final int b = bucket(c);
            if (want[b] > 0) {
                want[b]--;
                out.getMain().add(c);
                it.remove();
            }
        }
    }

    private static int bucket(final PaperCard c) {
        return Math.max(0, Math.min(CURVE.length - 1, c.getRules().getManaCost().getCMC() - 1));
    }

    private static int landsFor(final int size) {
        return (int) Math.round(size * LAND_RATIO);
    }

    /**
     * Los hechizos que se guardan <b>a cada uno de los dos colores pedidos</b>
     * antes de recortar por coste: un tercio de los huecos para cada uno
     * ({@link #COLOUR_SHARE}), y de cada color <b>los mas baratos</b>, que es
     * el mismo criterio que el recorte.
     *
     * <p>Un multicolor de los dos cuenta para los dos. Y si el mazo no trae
     * bastantes de un color se guardan los que haya: completar es cosa de
     * {@link #topUpColours}, que ya ha pasado antes.
     *
     * <p>Sin dos colores pedidos devuelve la lista vacia, y el recorte es
     * exactamente el de siempre.
     *
     * @param spells los hechizos, <b>ya ordenados por coste</b>
     * @param slots  los huecos de hechizo que quedan en el mazo
     */
    private static List<PaperCard> colourFloor(final List<PaperCard> spells, final byte wanted,
                                               final int slots) {
        final List<PaperCard> out = new ArrayList<>();
        // Con dos colores pedidos, o con tres o mas (la Quest): ver shareFor.
        if (Integer.bitCount(wanted & 0xFF) < MAX_COLOURS || slots <= 0) {
            return out;
        }
        final int floor = slots / shareFor(wanted);
        // Por posicion y no por carta: la lista trae una entrada por COPIA, y
        // guardar "Doom Blade" no puede gastar las cuatro.
        final boolean[] taken = new boolean[spells.size()];
        for (final byte colour : forge.card.MagicColor.WUBRG) {
            if ((wanted & colour) == 0) {
                continue;
            }
            int have = 0;
            for (int i = 0; i < taken.length; i++) {
                if (taken[i] && hasColour(spells.get(i), colour)) {
                    have++;
                }
            }
            for (int i = 0; i < taken.length && have < floor; i++) {
                if (!taken[i] && hasColour(spells.get(i), colour)) {
                    taken[i] = true;
                    out.add(spells.get(i));
                    have++;
                }
            }
        }
        return out;
    }

    static Deck trim(final Deck full, final PaperCard commander, final PaperCard partner,
                             final int size, final String name, final byte wanted) {
        final List<PaperCard> lands = new ArrayList<>();
        final List<PaperCard> spells = new ArrayList<>();
        for (final Map.Entry<PaperCard, Integer> e : StablePrint.inOrder(full.getMain())) {
            for (int i = 0; i < e.getValue(); i++) {
                if (e.getKey().getRules().getType().isLand()) {
                    lands.add(e.getKey());
                } else {
                    spells.add(e.getKey());
                }
            }
        }
        // Los hechizos baratos primero: una run empieza con poco mana, y un
        // mazo de bombas es un mazo que pierde el primer nodo.
        lastRawLands = lands.size();
        spells.sort(Comparator.comparingInt(c -> c.getRules().getManaCost().getCMC()));

        // Dos numeros distintos, y confundirlos fue un fallo de verdad:
        //   needLands  cuantas tierras hacen falta para que el mazo se pueda jugar
        //   takeLands  cuantas se pueden coger de las que trajo el generador
        // Pasandole a ensureManaBase el segundo, un mazo que llegaba con CERO
        // tierras le pedia "garantizame cero" y se iba de vacio: justo el caso
        // que esa funcion existe para tapar. Ver el comentario de ensureManaBase.
        final int needLands = landsFor(size);
        final int takeLands = Math.min(lands.size(), needLands);
        final Deck out = new Deck(name);
        for (int i = 0; i < takeLands; i++) {
            out.getMain().add(lands.get(i));
        }
        // Primero lo que pega con el comandante, que si no se lo lleva el
        // recorte por caro; luego lo barato, como siempre.
        for (final PaperCard sign : signature(spells, commander)) {
            spells.remove(sign);
            out.getMain().add(sign);
        }
        // Con dos colores pedidos, un tercio para cada uno antes del recorte
        // por coste: si no, ocho cartas distintas del tramo barato deciden
        // solas el color del mazo. Ver COLOUR_SHARE.
        for (final PaperCard pick : colourFloor(spells, wanted, size - out.getMain().countAll())) {
            spells.remove(pick);
            out.getMain().add(pick);
        }
        // En Commander, por CURVA y no solo lo barato (Ana, 03-11-2026: "que con
        // ese recorte se quede buena curva de mana"): quedarse con lo mas barato
        // de cien cartas dejaba 30 de 36 hechizos de coste 1 y 2 y ni uno de 3.
        if (commander != null) {
            curveFill(spells, out, size - needLands);
            // Y si un tramo se queda sin cartas (el mazo de origen trae pocas
            // caras), el hueco lo llena lo mas cercano al centro de la curva y
            // no lo mas barato: con Meren salian 14 de coste 1 (03-11-2026).
            spells.sort(java.util.Comparator.comparingInt((PaperCard c) ->
                    Math.abs(c.getRules().getManaCost().getCMC() - 3))
                    .thenComparing(java.util.Comparator.comparingInt(
                            (PaperCard c) -> -c.getRules().getManaCost().getCMC())));
        }
        for (int i = 0; i < spells.size() && out.getMain().countAll() < size; i++) {
            out.getMain().add(spells.get(i));
        }
        // Si el generador dio pocos hechizos, se completa con tierras: mejor un
        // mazo con tierras de mas que uno corto, que barajaria distinto.
        for (int i = takeLands; i < lands.size() && out.getMain().countAll() < size; i++) {
            out.getMain().add(lands.get(i));
        }

        ensureManaBase(out, needLands, size);
        ensureColorSources(out, wanted);

        if (commander != null) {
            out.getOrCreate(DeckSection.Commander).add(commander);
            if (partner != null) {
                out.get(DeckSection.Commander).add(partner);
            }
        }
        return out;
    }
}
