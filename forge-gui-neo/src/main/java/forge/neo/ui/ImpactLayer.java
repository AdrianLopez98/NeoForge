package forge.neo.ui;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Random;

import forge.neo.match.ImpactMotion;
import javafx.animation.AnimationTimer;
import javafx.geometry.Bounds;
import javafx.scene.Group;
import javafx.scene.layout.Pane;
import javafx.scene.paint.Color;

/**
 * <b>Los destellos de "esto acaba de pasar"</b>: el hechizo que vuela a su
 * objetivo y estalla en su color, el permanente que se posa, el numero del dano
 * y la carta que muere, se exilia o vuelve a la mano.
 *
 * <p>Pedido en Discord el 17-10-2026: <i>"would it be possible to give some
 * sort of animation to cards hitting other cards? Even just a colored sparkle
 * effect ... to indicate what got targeted before it whisks off to the
 * grave"</i>. Y es informacion, no solo adorno: la IA resuelve en
 * milisegundos, y una criatura que se va sin que nada la senyale es una
 * criatura que no sabes quien te quito (principio 9).
 *
 * <p>Tres decisiones que salen de lo que se temia (Ana, el mismo dia: <i>"si
 * aumenta la memoria, te acerca al limite"</i>):
 * <ul>
 *   <li><b>Nada de un lienzo a pantalla completa.</b> Un {@code Canvas} del
 *       tamanyo de la mesa son 15-33 MB de textura viva toda la partida. Aqui
 *       cada efecto son como mucho 30 imagenes ya pintadas
 *       ({@link MotionPainter}) que viven medio segundo y se van.</li>
 *   <li><b>Un solo reloj</b>, y solo mientras hay algo en pantalla. Se para
 *       solo al vaciarse, y al salir de la escena se para y se vacia (principio
 *       11: lo que vive mas que la pantalla no puede agarrarla).</li>
 *   <li><b>Tope de efectos a la vez</b> ({@link #MAX_LIVE}). Trescientos
 *       disparos con objetivo no son trescientos efectos: los que no caben, no
 *       salen.</li>
 * </ul>
 *
 * <p>No coge el raton nunca: lo que pinta es informacion, y el motor puede
 * estar esperando justo un clic en la carta que destella.
 *
 * <p>Se apaga en Ajustes (Pantalla → "Destellos de hechizos") y tambien con las
 * animaciones. {@code --impact-test} los dispara sin partida para capturarlos.
 */
public final class ImpactLayer extends Pane {

    /** Donde se pinta cada cosa. El mismo de las flechas, con los fantasmas. */
    private CombatOverlay.Locator locator;

    /** Efectos a la vez, como mucho. */
    static final int MAX_LIVE = 12;

    /** Lo que espera a que su carta aparezca (la que entra la pinta el refresco). */
    private static final double LOCATE_TIMEOUT = 0.7;

    private static volatile boolean enabled = true;

    /** -Dneo.impact.freezeAt=S: cada destello se queda quieto en ese instante, para capturarlo. */
    static final double FREEZE_AT = Double.parseDouble(System.getProperty("neo.impact.freezeAt", "1e9"));

    /** -Dneo.impact.log=true: donde ha caido cada destello, para probarlo sin mirar. */
    private static final boolean LOG = Boolean.getBoolean("neo.impact.log");

    public static void setEnabled(final boolean on) {
        enabled = on;
    }

    private static volatile boolean entranceEnabled = true;

    /** La entrada de tu comandante ({@link CommanderEntrance}), con su propio ajuste. */
    public static void setEntranceEnabled(final boolean on) {
        entranceEnabled = on;
    }

    public static boolean isEntranceEnabled() {
        return entranceEnabled && forge.neo.card.CardNode.areAnimationsEnabled();
    }

    /** La que se esta viendo, y las que esperan turno (dos comandantes a la vez). */
    private CommanderEntrance entrance;
    private final java.util.ArrayDeque<Object[]> entrancesWaiting = new java.util.ArrayDeque<>();

    /**
     * Tu comandante acaba de entrar en la mesa. Una a una: si entran dos a la
     * vez (compañeros), la segunda espera a que acabe la primera.
     */
    public void commander(final forge.game.card.CardView card, final List<Color> colors, final String subtitle,
            final forge.neo.match.CommanderSignature signature) {
        if (card == null || !isEntranceEnabled() || getScene() == null) {
            return;
        }
        if (entrance != null) {
            if (entrancesWaiting.size() < 3) {
                entrancesWaiting.add(new Object[] {card, colors, subtitle, signature});
            }
            return;
        }
        // Delante de todo cuando arranca, no antes: mientras espera a sus piezas no se
        // ve nada, y la mesa no puede dejar de responder sin que se vea por que.
        final CommanderEntrance started = new CommanderEntrance(this, card, colors, subtitle, signature,
                () -> entranceOnTop(true), this::nextEntrance);
        entrance = started;
        started.start();
        // EL TOPE: lo normal es soltar en cuanto acaba (onDone), pero con esta
        // capa delante y comiendose los clics, una entrada que no acabara (un
        // fallo dentro de su temporizador) dejaria la mesa sin respuesta. Asi
        // que, pase lo que pase, a los MAX_ENTRANCE_SECONDS se para y suelta
        // (idea del autor, 19-10-2026). La mas larga dura 2,2 s (1,8 + 0,4 de las
        // firmas). Salvo con la bandera que la congela a proposito.
        if (System.getProperty("neo.entrance.freezeAt") == null) {
            final javafx.animation.PauseTransition guard =
                    new javafx.animation.PauseTransition(javafx.util.Duration.seconds(MAX_ENTRANCE_SECONDS));
            guard.setOnFinished(e -> {
                if (entrance == started) {
                    System.err.println("[entrada] tope de " + MAX_ENTRANCE_SECONDS + " s: se para y suelta la mesa");
                    started.stop();
                    nextEntrance();
                }
            });
            guard.play();
        }
    }

    /**
     * Mientras dura una entrada de comandante (o la cola de ellas), NADA por
     * encima: Ana, 19-10-2026, <i>"al entrar mi comandante se disparaba un
     * encantamiento en la mesa rival y salia el pop up de ese encantamiento
     * encima de la animacion"</i>. Esta capa va de normal DEBAJO de carteles,
     * avisos y dialogos (que es lo correcto para los efectos de hechizo); durante
     * la entrada se pone delante de todos sus hermanos de la mesa y al acabar
     * vuelve a su sitio. Lo que el motor pregunte mientras tanto no se pierde:
     * sigue debajo y aparece en cuanto acaba (dura menos de dos segundos).
     *
     * <p>Y se queda con los clics mientras tanto: delante y transparente al raton,
     * un clic podria contestar sin querer a una pregunta que no se ve.
     */
    private void entranceOnTop(final boolean on) {
        setViewOrder(on ? ENTRANCE_VIEW_ORDER : 0);
        setMouseTransparent(!on);
        setPickOnBounds(on);
        if (LOG) {
            System.out.println(on ? "[entrada] delante de todo" : "[entrada] vuelve a su sitio (deja pasar el raton)");
        }
    }

    /** Lo que una entrada puede tener la mesa para ella como mucho. Ver {@link #commander}. */
    static final double MAX_ENTRANCE_SECONDS = 3;

    /** Por delante de todo lo de la mesa (lo mas adelantado ahi va a -1). */
    private static final double ENTRANCE_VIEW_ORDER = -1000;

    @SuppressWarnings("unchecked")
    private void nextEntrance() {
        entrance = null;
        // Hasta que arranque la siguiente (que puede esperar a sus piezas), la mesa responde.
        entranceOnTop(false);
        final Object[] next = entrancesWaiting.poll();
        if (next != null) {
            commander((forge.game.card.CardView) next[0], (List<Color>) next[1], (String) next[2],
                    (forge.neo.match.CommanderSignature) next[3]);
        }
    }

    /** Los efectos de hechizo famoso en marcha ({@link SpellBlast}); como mucho dos a la vez. */
    private final java.util.List<SpellBlast> blasts = new java.util.ArrayList<>();

    /**
     * Un hechizo famoso acaba de resolverse ({@link forge.neo.match.SpellSignature}).
     * {@code target} en coordenadas de la mesa (la carta objetivo), o null para
     * la mesa entera. {@code onStart}, cuando arranca (puede esperar un momento a
     * sus piezas); {@code onImpact} es el temblor, al golpe.
     *
     * @return si se va a ver
     */
    public boolean spell(final forge.neo.match.SpellSignature signature, final Bounds target,
            final Runnable onStart, final Runnable onImpact) {
        if (signature == null || signature == forge.neo.match.SpellSignature.NONE || !isEnabled()
                || getScene() == null || blasts.size() >= 2) {
            return false;
        }
        final SpellBlast[] b = new SpellBlast[1];
        b[0] = new SpellBlast(this, signature, target, onStart, onImpact, () -> blasts.remove(b[0]));
        blasts.add(b[0]);
        b[0].start();
        return true;
    }

    /** Si hay un efecto de hechizo en marcha. Para las pruebas. */
    public boolean blastShowing() {
        return !blasts.isEmpty();
    }

    /** Si hay una entrada en marcha. Para las pruebas. */
    public boolean entranceShowing() {
        return entrance != null;
    }

    /** Donde esta pintada esa entidad ahora mismo (o su fantasma), o null. */
    Bounds locate(final Object entity) {
        return locator == null ? null : locator.boundsOf(entity);
    }

    /** Encendido en Ajustes, y las animaciones tambien. */
    public static boolean isEnabled() {
        return enabled && forge.neo.card.CardNode.areAnimationsEnabled();
    }

    private enum Kind {
        /** Lo que tenia por objetivo: vuela hasta el y estalla su elemento. */
        HIT,
        /** Lo que acaba de entrar lanzado: su contorno se materializa. */
        ARRIVE,
        /** El numero del dano que acaba de recibir, como en Arena ({@link #damage}). */
        DAMAGE,
        /** Se va de la mesa: ceniza, luz o aire segun adonde ({@link #leave}). */
        LEAVE
    }

    /** Lo que tarda el atacante en llegar con su golpe ({@code Anim.strike}). */
    private static final double COMBAT_REACH = 0.11;
    /**
     * Cuanto espera el numero de un dano que NO es de combate a que aparezca el
     * hechizo que lo hace: el motor avisa del dano antes que de que se ha
     * resuelto, y el proyectil sale despues. Sin proyectil (un barrido sin
     * objetivo, un disparo), sale pasado esto.
     */
    private static final double WAIT_FOR_PROJECTILE = 0.2;

    private final List<Effect> live = new ArrayList<>();
    private final Random random = new Random();
    private boolean running;

    private final AnimationTimer timer = new AnimationTimer() {
        @Override
        public void handle(final long now) {
            step(now);
        }
    };

    public ImpactLayer() {
        setMouseTransparent(true);
        setPickOnBounds(false);
        // Solo recibe raton durante una entrada (entranceOnTop): ahi se lo come.
        addEventHandler(javafx.scene.input.MouseEvent.ANY, javafx.event.Event::consume);
        addEventHandler(javafx.scene.input.ScrollEvent.ANY, javafx.event.Event::consume);
        getStyleClass().add("impact-layer");
        sceneProperty().addListener((o, was, is) -> {
            if (is == null) {
                clear();
            }
        });
    }

    public void setLocator(final CombatOverlay.Locator locator) {
        this.locator = locator;
    }

    /** Cuantos efectos hay en marcha. Para las pruebas. */
    public int liveCount() {
        return live.size();
    }

    /**
     * Esto acaba de ser el objetivo de algo que se ha resuelto.
     *
     * @param entity {@code CardView} o {@code PlayerView}
     * @param colors los del hechizo; vacio = incoloro
     * @param source de donde sale volando antes de impactar (quien lo lanzo,
     *               o el permanente de la habilidad); null = impacta sin viaje
     */
    public void hit(final Object entity, final List<Color> colors, final Object source) {
        start(entity, colors, Kind.HIT, source);
    }

    public void hit(final Object entity, final List<Color> colors) {
        hit(entity, colors, null);
    }

    /** Este permanente acaba de entrar en la mesa porque lo han lanzado. */
    public void arrive(final Object entity, final List<Color> colors) {
        start(entity, colors, Kind.ARRIVE, null);
    }

    /**
     * <b>El numero del dano</b>, como en Arena (Discord, 18-10-2026: <i>"the
     * animation that the creature does when it hits another creature or
     * another player, with the floating number"</i>): "-3" salta sobre la
     * carta o el retrato que lo recibe, sube un poco y se apaga, con un anillo
     * del golpe. Sale cuando el golpe LLEGA: en combate, cuando la criatura
     * que ataca alcanza a su victima; de un hechizo, cuando su proyectil
     * impacta (lo busca entre lo que hay en marcha).
     *
     * @param poison veneno o contadores -1/-1 (infectar, marchitar): en verde
     * @param onPop lo que pasa en el instante del golpe (sacudir el retrato,
     *              el destello rojo de la carta)
     */
    public void damage(final Object entity, final int amount, final boolean combat, final boolean poison,
            final Runnable onPop) {
        if (amount <= 0) {
            return;
        }
        final int before = live.size();
        start(entity, List.of(poison ? GREEN : RED), Kind.DAMAGE, null);
        if (live.size() > before) {
            final Effect e = live.get(live.size() - 1);
            e.amount = amount;
            e.combat = combat;
            e.poison = poison;
            e.onPop = onPop;
        } else if (onPop != null) {
            // Sin sitio para el numero (o apagado): el golpe se cuenta igual.
            onPop.run();
        }
    }

    /** Las que se van, a la vez, como mucho: en un barrido, que quede sitio para lo demas. */
    private static final int MAX_EXITS = 6;

    /**
     * Esta carta se va de la mesa (22-12-2026). Hasta ahora morir, exiliarse y
     * volver a la mano se veian igual, encoger y apagarse, y son tres cosas muy
     * distintas para el que la pierde.
     *
     * @param at donde se ve ahora mismo
     */
    public void leave(final Object entity, final ImpactMotion.Exit exit, final Bounds at) {
        if (exit == null || at == null) {
            return;
        }
        int going = 0;
        for (final Effect e : live) {
            if (e.kind != Kind.LEAVE) {
                continue;
            }
            going++;
            // Varias fichas de la misma pila: con una vez basta.
            if (e.exit == exit && e.where != null && Math.abs(e.where.getCenterX() - at.getCenterX()) < 2
                    && Math.abs(e.where.getCenterY() - at.getCenterY()) < 2) {
                return;
            }
        }
        if (going >= MAX_EXITS) {
            return;
        }
        final int before = live.size();
        start(entity, List.of(), Kind.LEAVE, null);
        if (live.size() > before) {
            final Effect e = live.get(live.size() - 1);
            e.exit = exit;
            e.where = at;
        }
    }

    private void start(final Object entity, final List<Color> colors, final Kind kind, final Object source) {
        if (entity == null || !isEnabled() || getScene() == null || live.size() >= MAX_LIVE) {
            return;
        }
        live.add(new Effect(entity, colors == null || colors.isEmpty() ? List.of(COLORLESS) : colors, kind,
                source));
        if (!running) {
            running = true;
            timer.start();
        }
    }

    /** Fuera de la escena, o se ha apagado: nada sigue vivo. */
    public void clear() {
        timer.stop();
        running = false;
        entrancesWaiting.clear();
        for (final SpellBlast b : new java.util.ArrayList<>(blasts)) {
            b.stop();
        }
        blasts.clear();
        if (entrance != null) {
            final CommanderEntrance e = entrance;
            entrance = null;
            e.stop();
        }
        entranceOnTop(false);
        for (final Effect e : live) {
            getChildren().remove(e.group);
        }
        live.clear();
    }

    private void step(final long now) {
        if (getScene() == null || !isEnabled()) {
            clear();
            return;
        }
        final Iterator<Effect> it = live.iterator();
        while (it.hasNext()) {
            final Effect e = it.next();
            if (!e.advance(now)) {
                getChildren().remove(e.group);
                it.remove();
            }
        }
        if (live.isEmpty()) {
            timer.stop();
            running = false;
        }
    }

    // ---------------------------------------------------------------
    // Los colores
    // ---------------------------------------------------------------

    /** Los del mana, pero que brillen sobre la mesa oscura (el negro, violeta). */
    public static final Color WHITE = Color.web("#FFF1C9");
    public static final Color BLUE = Color.web("#5AB0FF");
    public static final Color BLACK = Color.web("#B07CE8");
    public static final Color RED = Color.web("#FF6B47");
    public static final Color GREEN = Color.web("#5FD38A");
    public static final Color COLORLESS = Color.web("#D3DEEA");

    /** Los colores de una carta, en el orden WUBRG. Vacio si es incolora. */
    public static List<Color> colorsOf(final forge.card.ColorSet set) {
        final List<Color> out = new ArrayList<>(5);
        if (set == null) {
            return out;
        }
        if (set.hasWhite()) {
            out.add(WHITE);
        }
        if (set.hasBlue()) {
            out.add(BLUE);
        }
        if (set.hasBlack()) {
            out.add(BLACK);
        }
        if (set.hasRed()) {
            out.add(RED);
        }
        if (set.hasGreen()) {
            out.add(GREEN);
        }
        return out;
    }

    // ---------------------------------------------------------------
    // Un efecto
    // ---------------------------------------------------------------

    /** De que esta hecho lo de ese color (los de arriba, por identidad). El que no se conoce, metal. */
    private static forge.neo.match.Element elementOf(final Color c) {
        return c == WHITE ? forge.neo.match.Element.LIGHT
                : c == BLUE ? forge.neo.match.Element.WATER
                : c == BLACK ? forge.neo.match.Element.SMOKE
                : c == RED ? forge.neo.match.Element.FIRE
                : c == GREEN ? forge.neo.match.Element.NATURE
                : forge.neo.match.Element.METAL;
    }

    /** Un elemento por color, sin repetir. Ver {@link forge.neo.match.Element}. */
    static List<forge.neo.match.Element> elementsOf(final List<Color> colors) {
        final List<forge.neo.match.Element> out = new ArrayList<>(5);
        for (final Color c : colors) {
            final forge.neo.match.Element e = elementOf(c);
            if (!out.contains(e)) {
                out.add(e);
            }
        }
        return out;
    }

    /**
     * Uno en marcha. Lo que se ve lo dice {@link ImpactMotion}, la misma cuenta que
     * en Android; aqui se sabe DONDE (siguiendo a la carta, o a su fantasma, o
     * donde estuvo por ultima vez) y CUANDO.
     */
    private final class Effect {
        private final Object entity;
        private final Object source;
        private final List<forge.neo.match.Element> elements;
        private final Kind kind;
        private final Group group = new Group();
        private final long seed = random.nextLong();
        private long startNs = -1;
        /** Ultimo sitio conocido: la carta puede irse a mitad del efecto. */
        private Bounds where;
        /** De donde sale el proyectil; NaN si no vuela nada. */
        private double fromX = Double.NaN;
        private double fromY;
        /** Null hasta que se sabe donde esta. */
        private ImpactMotion motion;
        private MotionPainter pieces;
        private double travel;
        private double duration;
        // DAMAGE: cuanto, de donde y que hacer al golpe.
        private int amount;
        private boolean combat;
        private boolean poison;
        private Runnable onPop;
        private Group number;
        private final javafx.scene.transform.Scale numberSize = new javafx.scene.transform.Scale(1, 1);
        // LEAVE: como se va.
        private ImpactMotion.Exit exit;

        Effect(final Object entity, final List<Color> colors, final Kind kind, final Object source) {
            this.entity = entity;
            this.kind = kind;
            this.source = source;
            this.elements = elementsOf(colors);
            group.setMouseTransparent(true);
            group.setManaged(false);
        }

        private boolean built() {
            return motion != null;
        }

        /** @return false cuando ya ha terminado (o no ha encontrado su carta) */
        boolean advance(final long now) {
            if (startNs < 0) {
                startNs = now;
            }
            final Bounds b = locate(entity);
            // Lo que se va deja su efecto donde estaba (lo dice leave): su carta encoge,
            // se mueve, y la que vuelve a tu mano ya esta en ella.
            if (b != null && b.getWidth() > 1 && b.getHeight() > 1 && kind != Kind.LEAVE) {
                where = b;
            }
            // La que se va espera a recibir el golpe que la mata (GhostHold): se
            // deshace cuando se empieza a ir su fantasma, no antes. Del golpe se
            // puede saber un instante despues que de la salida: entonces vuelve
            // atras, como hace su carta.
            if (kind == Kind.LEAVE && entity instanceof forge.game.card.CardView cv
                    && GhostHold.remainingMs(cv.getId()) > 0) {
                if (built()) {
                    dismantle();
                }
                return true;
            }
            // El numero espera a que el golpe llegue (startNs es, hasta que se
            // construye, cuando se pidio).
            if (kind == Kind.DAMAGE && !built() && !readyToPop(now)) {
                return (now - startNs) / 1e9 < LOCATE_TIMEOUT + 1.0;
            }
            if (!built()) {
                if (where == null) {
                    // Todavia no esta pintada (la que entra) o ya no se ve.
                    final boolean waiting = (now - startNs) / 1e9 < LOCATE_TIMEOUT;
                    if (!waiting && LOG) {
                        System.out.println("[destellos] no se ve " + entity);
                    }
                    return waiting;
                }
                build();
                if (LOG) {
                    System.out.printf("[destellos] %d %s %s sobre %s, impacta en %d ms%n",
                            System.nanoTime() / 1_000_000L, kind, elements, entity, Math.round(travel * 1000));
                }
                // El reloj empieza cuando se ve: si no, lo que tardo en
                // aparecer se comeria el principio del efecto.
                startNs = now;
            }
            final double t = Math.min((now - startNs) / 1e9, FREEZE_AT);
            if (t >= duration) {
                return false;
            }
            at(t, pieces.pose);
            pieces.paint();
            if (number != null) {
                paintNumber(t);
            }
            return true;
        }

        private void dismantle() {
            ImpactLayer.this.getChildren().remove(group);
            group.getChildren().clear();
            motion = null;
            pieces = null;
        }

        private double size() {
            return Math.max(24, Math.min(where.getWidth(), where.getHeight()));
        }

        /** Si ya ha llegado el golpe de este dano (ver {@link #damage}). */
        private boolean readyToPop(final long now) {
            final double waited = (now - startNs) / 1e9;
            final Effect shot = projectileFor(entity);
            if (shot != null) {
                if (!shot.built()) {
                    return waited >= LOCATE_TIMEOUT;
                }
                return now >= shot.startNs + (long) (shot.travel * 1e9);
            }
            return waited >= (combat ? COMBAT_REACH : WAIT_FOR_PROJECTILE);
        }

        private void at(final double t, final double[] out) {
            motion.frame(t, duration, where.getCenterX(), where.getCenterY(), where.getWidth(), where.getHeight(), travel,
                    fromX, fromY, 0, out);
        }

        private void build() {
            final boolean card = entity instanceof forge.game.card.CardView;
            switch (kind) {
                case HIT: {
                    final Bounds from = source == null ? null : locate(source);
                    final double far = from == null || from.getWidth() < 1 ? 0
                            : Math.hypot(where.getCenterX() - from.getCenterX(), where.getCenterY() - from.getCenterY());
                    // Sale de quien lo lanza, si no esta ya encima.
                    final boolean flies = far >= size() * 0.8;
                    if (flies) {
                        fromX = from.getCenterX();
                        fromY = from.getCenterY();
                        travel = ImpactMotion.travel(far, ImpactLayer.this.getHeight());
                    }
                    motion = ImpactMotion.hit(elements, flies, seed);
                    break;
                }
                case ARRIVE:
                    motion = ImpactMotion.arrive(elements, seed);
                    break;
                case LEAVE:
                    motion = ImpactMotion.leave(exit, seed);
                    break;
                default:
                    motion = ImpactMotion.blow(combat, poison, !card, seed);
                    number = Lettering.damage(amount, poison);
                    number.setManaged(false);
                    number.getTransforms().add(numberSize);
                    break;
            }
            duration = Math.max(travel + motion.seconds(), number == null ? 0 : ImpactMotion.NUMBER_SECONDS);
            pieces = new MotionPainter(motion, this::at, duration);
            group.getChildren().addAll(pieces.back, pieces.front);
            if (number != null) {
                group.getChildren().add(number);
            }
            ImpactLayer.this.getChildren().add(group);
            if (onPop != null) {
                onPop.run();
            }
        }

        /** EL NUMERO: salta con rebote, sube un poco y se apaga. */
        private void paintNumber(final double u) {
            final boolean card = entity instanceof forge.game.card.CardView;
            final double s = size();
            final double k = ImpactMotion.numberScale(u) * ImpactMotion.numberSize(amount)
                    * Math.max(24, Math.min(80, s * (card ? 0.46 : 0.62))) / Lettering.DIGITS;
            numberSize.setX(k);
            numberSize.setY(k);
            number.setLayoutX(where.getCenterX());
            number.setLayoutY(where.getCenterY() - s * ImpactMotion.numberRise(u, card));
            number.setOpacity(ImpactMotion.numberAlpha(u));
        }
    }

    /** El hechizo que va hacia esa carta o ese jugador, si hay uno en marcha. */
    private Effect projectileFor(final Object entity) {
        for (final Effect e : live) {
            if (e.kind == Kind.HIT && sameEntity(e.entity, entity)) {
                return e;
            }
        }
        return null;
    }

    private static boolean sameEntity(final Object a, final Object b) {
        if (a instanceof forge.game.card.CardView ca && b instanceof forge.game.card.CardView cb) {
            return ca.getId() == cb.getId();
        }
        if (a instanceof forge.game.player.PlayerView pa && b instanceof forge.game.player.PlayerView pb) {
            return pa.getId() == pb.getId();
        }
        return a != null && a.equals(b);
    }

    // ---------------------------------------------------------------
    // Tenerlo pintado antes de que haga falta
    // ---------------------------------------------------------------

    /**
     * Pide las piezas de los destellos, a lo que mide una carta en esta mesa. Se
     * pintan en otro hilo mientras se reparte la mano: el primer hechizo ya las
     * encuentra hechas.
     */
    public void warmImpacts(final double cardWidth) {
        if (!isEnabled() || cardWidth < 10) {
            return;
        }
        Lettering.warmDigits();
        final double w = cardWidth;
        final double h = cardWidth * 7 / 5;
        final List<ImpactMotion> all = new ArrayList<>();
        for (final forge.neo.match.Element e : forge.neo.match.Element.values()) {
            all.add(ImpactMotion.hit(List.of(e), true, 1));
            all.add(ImpactMotion.arrive(List.of(e), 1));
        }
        all.add(ImpactMotion.blow(true, false, false, 1));
        for (final ImpactMotion.Exit x : ImpactMotion.Exit.values()) {
            all.add(ImpactMotion.leave(x, 1));
        }
        for (final ImpactMotion m : all) {
            MotionPainter.warm(m, (t, out) -> m.frame(t, 1, 400, 400, w, h, 0.3, 0, 0, 0, out), 0.3 + m.seconds());
        }
    }

    /** Las de un hechizo famoso que acaba de ir al stack. */
    public void warmSpell(final forge.neo.match.SpellSignature signature, final double cardWidth) {
        if (isEnabled() && getWidth() > 10 && getHeight() > 10) {
            SpellBlast.warm(signature, getWidth(), getHeight(), cardWidth * 7 / 5);
        }
    }

    /** Y las de la entrada de ese comandante. */
    public void warmCommander(final List<Color> colors, final forge.neo.match.CommanderSignature signature) {
        if (isEntranceEnabled() && getWidth() > 10 && getHeight() > 10) {
            CommanderEntrance.warm(getWidth(), getHeight(), colors, signature);
            if (LOG) {
                System.out.println("[piezas] pedidas para " + signature + ": " + SpriteImages.usage());
            }
        }
    }
}
