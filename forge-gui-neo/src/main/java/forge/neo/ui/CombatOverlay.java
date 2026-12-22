package forge.neo.ui;

import java.util.ArrayList;
import java.util.List;

import forge.neo.card.CardNode;
import forge.neo.match.ArrowShape;
import forge.neo.match.SignatureSprite;
import javafx.animation.AnimationTimer;
import javafx.geometry.BoundingBox;
import javafx.geometry.Bounds;
import javafx.scene.Group;
import javafx.scene.image.ImageView;
import javafx.scene.layout.Pane;
import javafx.scene.paint.Color;
import javafx.scene.paint.CycleMethod;
import javafx.scene.paint.LinearGradient;
import javafx.scene.paint.Stop;
import javafx.scene.shape.Polygon;
import javafx.scene.shape.StrokeLineJoin;
import javafx.scene.transform.Affine;

/**
 * Las flechas de combate y de objetivo, como en Arena.
 *
 * <p>Es una capa transparente por encima de toda la mesa. Nunca recibe clicks:
 * lo que pinta es informacion, no controles.
 *
 * <p>Tres cosas que hacen que se lea bien, copiadas del lenguaje visual de
 * Arena:
 *
 * <ol>
 *   <li><b>Curva, no recta.</b> Una Bezier con la panza hacia fuera separa
 *       visualmente flechas que salen del mismo sitio. Con lineas rectas, seis
 *       atacantes contra el mismo jugador son un borron.</li>
 *   <li><b>Color por significado.</b> Rojo = ataque, dorado = bloqueo (como
 *       Arena, y Ajustes deja elegir los dos), ambar = objetivo de un
 *       hechizo. Se distingue sin leer nada.</li>
 *   <li><b>La punta toca el borde de la carta</b>, no su centro: asi se ve a
 *       quien apunta aunque las cartas esten solapadas.</li>
 * </ol>
 *
 * <p>En cada pulso se mira donde esta cada carta: se mueven con animaciones
 * (avance del atacante, hover, tapado) y una flecha que no sigue a su carta se
 * ve peor que no tener flecha. Pero solo se vuelve a dibujar <b>la que se ha
 * movido</b> ({@link ArrowShape}). Hasta el 22-12-2026 esto era un lienzo del
 * tamanyo de la mesa, con una sombra calculada, que se borraba y se pintaba
 * entero en cada fotograma mientras durase el combate, aunque nadie moviera
 * nada: 24 MB en una pantalla 4K y otro tanto para la sombra.
 */
public class CombatOverlay extends Pane {

    /** Que significa la flecha. El color sale de aqui. */
    public enum Kind {
        /** Atacante -> a quien ataca. */
        ATTACK,
        /** Bloqueador -> atacante al que bloquea. */
        BLOCK,
        /** Hechizo o habilidad -> lo que tiene por objetivo. */
        TARGET,
        /** La que sigue al raton mientras arrastras. */
        DRAG
    }

    /** Traduce una entidad del motor (CardView / PlayerView) a un rectangulo. */
    public interface Locator {
        /** Rectangulo de la entidad en coordenadas de esta capa, o null si no se ve. */
        Bounds boundsOf(Object entity);
    }

    private static final class Link {
        private final Object from;
        private final Object to;
        private final Kind kind;
        /** Este atacante lo para alguien: su flecha al jugador se queda en un hilo (ya no llega). */
        private boolean stopped;
        /** La carta que se esta mirando es de otra pareja: esta se apaga. */
        private boolean dimmed;
        private Arrow arrow;

        Link(final Object from, final Object to, final Kind kind) {
            this.from = from;
            this.to = to;
            this.kind = kind;
        }
    }

    /** Las flechas; los bloqueos, encima de los ataques; y la que sigue al raton, encima de todo. */
    private final Group low = new Group();
    private final Group high = new Group();
    private final Group top = new Group();
    private final List<Link> links = new ArrayList<>();
    private Arrow dragArrow;
    private Locator locator;

    /** Arrastre en curso: origen real y punta pegada al raton. */
    private Object dragSource;
    private double dragX;
    private double dragY;
    private boolean dragValid;

    /**
     * La carta bajo el raton (25-11-2026, Discord: <i>"I find blocking very
     * confusing"</i>). Si esta en el combate, su pareja se pinta entera y el
     * resto de flechas se apaga: con seis atacantes y cuatro bloqueos se ve de
     * un vistazo quien para a quien.
     */
    private Object focus;

    private final AnimationTimer pulse = new AnimationTimer() {
        @Override
        public void handle(final long now) {
            draw(now, false);
        }
    };
    private boolean running;

    public CombatOverlay() {
        getStyleClass().add("combat-overlay");
        // Informacion, no controles: los clicks pasan de largo hasta la mesa.
        setMouseTransparent(true);
        for (final Group g : new Group[] {low, high, top}) {
            g.setManaged(false);
            getChildren().add(g);
        }
        // Fuera de la pantalla no se pinta: ver sync().
        sceneProperty().addListener((o, was, is) -> sync());
    }

    public void setLocator(final Locator locator) {
        this.locator = locator;
    }

    // ---------------------------------------------------------------
    // Contenido
    // ---------------------------------------------------------------

    /**
     * Sustituye todas las flechas de una vez.
     *
     * @param triples cada elemento es {origen, destino, Kind}
     */
    public void setLinks(final List<Object[]> triples) {
        final List<Link> old = new ArrayList<>(links);
        links.clear();
        if (triples != null) {
            for (final Object[] t : triples) {
                if (t != null && t.length == 3 && t[0] != null && t[1] != null) {
                    links.add(new Link(t[0], t[1], (Kind) t[2]));
                }
            }
        }
        // La que ya estaba sigue siendo la misma: esto llega en cada refresco de
        // la mesa y no puede volver a salir disparada cada vez.
        for (final Link l : links) {
            for (final Link was : old) {
                if (was.arrow != null && was.kind == l.kind && same(was.from, l.from) && same(was.to, l.to)) {
                    l.arrow = was.arrow;
                    was.arrow = null;
                    break;
                }
            }
        }
        for (final Link was : old) {
            if (was.arrow != null) {
                was.arrow.remove();
            }
        }
        for (final Link l : links) {
            l.stopped = false;
            if (l.arrow == null) {
                l.arrow = new Arrow(l.kind == Kind.BLOCK ? high : low);
            }
            if (l.kind == Kind.ATTACK) {
                for (final Link b : links) {
                    l.stopped |= b.kind == Kind.BLOCK && same(b.to, l.from);
                }
            }
        }
        attackColor = colorOf(Kind.ATTACK);
        blockColor = colorOf(Kind.BLOCK);
        applyFocus();
        sync();
    }

    private Color attackColor = colorOf(Kind.ATTACK);
    private Color blockColor = colorOf(Kind.BLOCK);

    /** Que flechas se ven enteras con la carta que hay bajo el raton. */
    private void applyFocus() {
        final List<Link> lit = litBy(focus);
        for (final Link l : links) {
            l.dimmed = lit != null && !lit.contains(l);
        }
    }

    /** Fuerza un repintado inmediato. Lo usa la captura disparada por combate. */
    public void redrawNow() {
        draw(System.nanoTime(), true);
    }

    /** Cuantas flechas hay pintadas. Lo usa la captura disparada por combate. */
    public int linkCount() {
        return links.size();
    }

    /** Solo las de combate (ataque y bloqueo), sin contar objetivos de hechizo. */
    public int fightLinkCount() {
        int n = 0;
        for (final Link l : links) {
            if (l.kind == Kind.ATTACK || l.kind == Kind.BLOCK) {
                n++;
            }
        }
        return n;
    }

    public void clearLinks() {
        setLinks(null);
    }

    /** Empieza a pintar la flecha que sigue al raton. */
    public void startDrag(final Object source) {
        this.dragSource = source;
        this.dragValid = false;
        // Hasta que se mueva el raton no se sabe adonde apunta.
        this.dragX = Double.NaN;
        sync();
    }

    /**
     * Mueve la punta de la flecha de arrastre.
     *
     * @param valid true si debajo del raton hay un destino aceptable; la flecha
     *              se pinta en verde para decirlo sin texto, como Arena
     */
    public void moveDrag(final double x, final double y, final boolean valid) {
        this.dragX = x;
        this.dragY = y;
        this.dragValid = valid;
    }

    /**
     * La carta bajo el raton, o null. Solo cambia el dibujo: la capa sigue
     * siendo transparente al raton.
     */
    public void setFocus(final Object entity) {
        if (DEBUG) {
            System.out.println("[flecha] foco " + entity);
        }
        this.focus = entity;
        applyFocus();
    }

    public void endDrag() {
        this.dragSource = null;
        if (dragArrow != null) {
            dragArrow.remove();
            dragArrow = null;
        }
        sync();
    }

    public boolean isDragging() {
        return dragSource != null;
    }

    /**
     * Arranca o para el repintado segun haya algo que dibujar Y la mesa este
     * en pantalla.
     *
     * <p>Lo de la pantalla no es un detalle: un {@code AnimationTimer} en marcha
     * vive en la lista global de JavaFX, y con el a esta capa y a TODA su mesa
     * — la partida, las cartas, las imagenes y sus texturas. Una partida que
     * acababa con alguna flecha puesta (el ataque letal, lo normal al ganar)
     * dejaba su mesa viva y repintandose para siempre. En la Aventura, una por
     * duelo, hasta llenar la memoria de video y dejar la pantalla en blanco
     * (itch.io, 23 y 25-09-2026; encontrado con un volcado del heap).
     */
    private void sync() {
        final boolean want = (!links.isEmpty() || dragSource != null) && getScene() != null;
        if (want && !running) {
            running = true;
            pulse.start();
        } else if (!want && running) {
            running = false;
            pulse.stop();
        }
    }

    // ---------------------------------------------------------------
    // Dibujo
    // ---------------------------------------------------------------

    /** Lo que tarda en llegar a su destino la que acaba de salir. */
    private static final double GROW = 0.2;
    /** Cuanto tarda una chispa en recorrerla. */
    private static final double FLOW = 1.15;
    /** Chispas a la vez en toda la mesa, como mucho. */
    private static final int MAX_BEADS = 16;

    /** @param whole las que acaban de salir, ya enteras (para una captura) */
    private void draw(final long now, final boolean whole) {
        if (locator == null) {
            return;
        }
        final boolean moving = CardNode.areAnimationsEnabled();
        // En una pantalla alta, algo mas gruesas: a 2160 de alto una de 4 no se ve.
        final double size = Math.max(1, Math.min(2, getHeight() / 900));
        // La luz que las recorre es la de lo que VA A LLEGAR: el ataque que nadie
        // para y el hechizo a su objetivo. Un bloqueo es un muro, y esta quieto.
        int flowing = 0;
        int arriving = 0;
        for (final Link l : links) {
            flowing += flows(l) ? 1 : 0;
            arriving += l.kind == Kind.ATTACK && !l.stopped ? 1 : 0;
        }
        final double attack = ArrowShape.attack(arriving);
        final int beads = !moving || flowing == 0 ? 0 : Math.min(2, MAX_BEADS / flowing);
        for (final Link link : links) {
            final Bounds a = locator.boundsOf(link.from);
            final Bounds b = locator.boundsOf(link.to);
            if (a == null || b == null) {
                link.arrow.hide();
                continue;
            }
            final boolean block = link.kind == Kind.BLOCK;
            final Color c = block ? blockColor : link.kind == Kind.ATTACK ? attackColor : colorOf(link.kind);
            final double alpha = (link.dimmed ? 0.18 : 1) * (link.stopped ? 0.45 : 1);
            final double thick = size * (block ? ArrowShape.BLOCK : link.stopped ? ArrowShape.STOPPED
                    : link.kind == Kind.ATTACK ? attack : ArrowShape.TARGET);
            if (link.arrow.show(a, b, block, link.kind == Kind.ATTACK, thick, c, alpha, whole || !moving, now) && DEBUG) {
                System.out.printf("[flecha] %s  %s -> %s   %s => %s%n", link.kind, link.from, link.to, fmt(a), fmt(b));
            }
            link.arrow.flow(flows(link) ? beads : 0, now, thick, c);
        }

        if (dragSource != null && !Double.isNaN(dragX)) {
            final Bounds a = locator.boundsOf(dragSource);
            if (a != null) {
                if (dragArrow == null) {
                    dragArrow = new Arrow(top);
                }
                final Bounds tip = new BoundingBox(dragX, dragY, 0, 0);
                final double cx = a.getMinX() + a.getWidth() / 2;
                final double cy = a.getMinY() + a.getHeight() / 2;
                // Desde el centro de la carta que llevas, no desde su borde: la llevas en la mano.
                dragArrow.show(new BoundingBox(cx, cy, 0, 0), tip, false, false, size * ArrowShape.attack(1), dragValid ? DRAG_VALID : DRAG_FREE, 1, true, now);
            }
        }
    }

    private static final Color DRAG_VALID = Color.web("#4FB477");
    private static final Color DRAG_FREE = Color.web("#4A9BE0");

    private static boolean flows(final Link l) {
        return l.kind != Kind.BLOCK && !l.stopped && !l.dimmed;
    }

    /** Una flecha en pantalla: cuatro figuras y, si algo la recorre, sus chispas. */
    private static final class Arrow {
        private final Group group = new Group();
        private final ArrowShape shape = new ArrowShape();
        /** El contorno oscuro: lo que la separa de cualquier ilustracion. Hace de sombra, sin calcular ninguna. */
        private final Polygon under = new Polygon();
        private final Polygon body = new Polygon();
        private final Polygon light = new Polygon();
        private final Polygon shade = new Polygon();
        private final ImageView[] beads = new ImageView[2];
        private final Affine[] places = new Affine[2];
        private SpriteImages.Piece spark;
        private Color sparkColor;
        private final double[] at = new double[2];
        private long bornNs = -1;
        private Color color;

        Arrow(final Group parent) {
            for (final Polygon p : new Polygon[] {under, body, shade, light}) {
                p.setManaged(false);
                group.getChildren().add(p);
            }
            under.setFill(Color.rgb(9, 11, 16));
            under.setStroke(Color.rgb(9, 11, 16));
            under.setStrokeLineJoin(StrokeLineJoin.ROUND);
            shade.setFill(Color.rgb(0, 0, 0, 0.30));
            group.setManaged(false);
            group.setVisible(false);
            parent.getChildren().add(group);
        }

        void remove() {
            if (group.getParent() instanceof Group g) {
                g.getChildren().remove(group);
            }
        }

        void hide() {
            group.setVisible(false);
            bornNs = -1;
        }

        /** @return si ha habido que volver a dibujarla */
        boolean show(final Bounds a, final Bounds b, final boolean block, final boolean rise, final double thick, final Color c,
                final double alpha, final boolean whole, final long now) {
            if (bornNs < 0) {
                bornNs = now;
            }
            final double u = whole ? 1 : Math.min(1, (now - bornNs) / 1e9 / GROW);
            // Sale disparada y frena al llegar: dice de quien sale sin buscar la punta.
            final double grow = u >= 1 ? 1 : Math.max(0.08, 1 - (1 - u) * (1 - u) * (1 - u));
            final boolean moved = shape.aim(a.getMinX(), a.getMinY(), a.getWidth(), a.getHeight(),
                    b.getMinX(), b.getMinY(), b.getWidth(), b.getHeight(), block, rise, thick, grow);
            group.setVisible(!shape.isEmpty());
            if (moved || !c.equals(color)) {
                color = c;
                trace(block, thick);
            }
            // La opacidad, en cada figura: en el grupo obligaria a pintarlo aparte.
            under.setOpacity(0.72 * alpha);
            body.setOpacity(alpha);
            light.setOpacity(alpha);
            shade.setOpacity(alpha);
            return moved;
        }

        private void trace(final boolean block, final double thick) {
            points(under, shape.body);
            points(body, shape.body);
            points(light, shape.light);
            points(shade, shape.shade);
            under.setStrokeWidth(Math.max(2.4, thick * 0.55));
            shape.point(0, at);
            final double x = at[0];
            final double y = at[1];
            shape.point(1, at);
            final Color deep = color.interpolate(Color.BLACK, 0.45);
            final Color hot = color.interpolate(Color.WHITE, 0.28);
            // La del bloqueo, solida de punta a punta: con el bloqueador justo
            // debajo de su atacante, una que nace transparente es un trazo de un
            // dedo que no se ve (Discord, 25-11-2026).
            body.setFill(new LinearGradient(x, y, at[0], at[1], false, CycleMethod.NO_CYCLE,
                    new Stop(0, block ? deep : deep.deriveColor(0, 1, 1, 0.45)),
                    new Stop(0.45, color),
                    new Stop(1, hot)));
            light.setFill(new LinearGradient(x, y, at[0], at[1], false, CycleMethod.NO_CYCLE,
                    new Stop(0, Color.rgb(255, 255, 255, block ? 0.30 : 0)),
                    new Stop(0.5, Color.rgb(255, 255, 255, 0.42)),
                    new Stop(1, Color.rgb(255, 255, 255, 0.80))));
        }

        private static void points(final Polygon p, final double[] xy) {
            final Double[] all = new Double[xy.length];
            for (int i = 0; i < all.length; i++) {
                all[i] = xy[i];
            }
            p.getPoints().setAll(all);
        }

        /** La luz que la recorre: {@code n} chispas de su color, del que ataca al que recibe. */
        void flow(final int n, final long now, final double thick, final Color c) {
            if (n > 0 && !c.equals(sparkColor)) {
                sparkColor = c;
                final int rgb = (int) (c.getRed() * 255) << 16 | (int) (c.getGreen() * 255) << 8 | (int) (c.getBlue() * 255);
                spark = SpriteImages.get(SignatureSprite.BEAD.in(rgb), thick * 7 * MotionPainter.outputScale() / SignatureSprite.UNIT,
                        true);
                for (final ImageView v : beads) {
                    if (v != null) {
                        v.setImage(null);
                    }
                }
            }
            for (int i = 0; i < beads.length; i++) {
                if (i >= n || spark == null || spark.image == null) {
                    if (beads[i] != null) {
                        beads[i].setVisible(false);
                    }
                    continue;
                }
                if (beads[i] == null) {
                    beads[i] = new ImageView();
                    beads[i].setSmooth(true);
                    beads[i].setManaged(false);
                    places[i] = new Affine();
                    beads[i].getTransforms().add(places[i]);
                    group.getChildren().add(beads[i]);
                }
                if (beads[i].getImage() == null) {
                    beads[i].setImage(spark.image);
                }
                final double t = ((now - bornNs) / 1e9 / FLOW + (double) i / n) % 1;
                // Se enciende al salir y se apaga justo en la punta.
                final double lit = Math.min(1, Math.min(t / 0.18, (1 - t) / 0.10));
                shape.point(t * 0.97, at);
                final double rad = Math.toRadians(shape.heading(t * 0.97));
                final double k = thick * 7 * (0.65 + 0.35 * t) / (SignatureSprite.UNIT * spark.pxPerUnit);
                final double cos = Math.cos(rad) * k;
                final double sin = Math.sin(rad) * k;
                // Centrada en su cabeza, con la cola por detras.
                final double py = spark.baseY - 84 * spark.pxPerUnit;
                places[i].setToTransform(cos, -sin, at[0] - cos * spark.baseX + sin * py, sin, cos, at[1] - sin * spark.baseX - cos * py);
                beads[i].setOpacity(lit);
                beads[i].setVisible(true);
            }
        }
    }

    /**
     * Las flechas que se ven enteras con {@code focus} bajo el raton, o null si
     * no toca a ninguna (entonces se ven todas). Un atacante enciende su ataque
     * y sus bloqueos; un bloqueador, los de cada atacante que bloquea (asi se
     * ven tambien los demas que paran a ese mismo); y un objetivo de hechizo,
     * su flecha.
     */
    private List<Link> litBy(final Object focus) {
        if (focus == null) {
            return null;
        }
        final List<Object> attackers = new ArrayList<>();
        for (final Link l : links) {
            if (l.kind == Kind.ATTACK && same(l.from, focus)) {
                attackers.add(l.from);
            } else if (l.kind == Kind.BLOCK && (same(l.from, focus) || same(l.to, focus))) {
                attackers.add(l.to);
            }
        }
        final List<Link> out = new ArrayList<>();
        for (final Link l : links) {
            final boolean mine = switch (l.kind) {
                case ATTACK -> containsSame(attackers, l.from);
                case BLOCK -> containsSame(attackers, l.to);
                default -> same(l.from, focus) || same(l.to, focus);
            };
            if (mine) {
                out.add(l);
            }
        }
        return out.isEmpty() ? null : out;
    }

    /**
     * La misma entidad aunque sean dos objetos: el motor rehace sus
     * {@code CardView} y la carta bajo el raton puede no ser la instancia de la
     * flecha.
     */
    private static boolean same(final Object a, final Object b) {
        if (a == b) {
            return true;
        }
        if (a instanceof forge.game.card.CardView ca && b instanceof forge.game.card.CardView cb) {
            // Las de una maqueta no son de ninguna partida y llevan todas el mismo.
            return ca.getId() == cb.getId() && ca.getId() >= 0;
        }
        return a != null && a.equals(b);
    }

    private static boolean containsSame(final List<Object> list, final Object o) {
        for (final Object x : list) {
            if (same(x, o)) {
                return true;
            }
        }
        return false;
    }

    /** Traza las coordenadas de cada flecha. Se enciende con -Dneo.arrows.debug=true */
    private static final boolean DEBUG = Boolean.getBoolean("neo.arrows.debug");

    private static String fmt(final Bounds b) {
        return String.format("(%.0f,%.0f %.0fx%.0f)",
                b.getMinX(), b.getMinY(), b.getWidth(), b.getHeight());
    }

    private static Color colorOf(final Kind kind) {
        switch (kind) {
            case ATTACK:
                return safeColor(forge.neo.NeoSettings.arrowColor(true), "#D9534F");
            case BLOCK:
                return safeColor(forge.neo.NeoSettings.arrowColor(false), "#F2C14E");
            case TARGET:
                return Color.web("#E0A63C");
            default:
                return Color.web("#4FB477");
        }
    }

    private static Color safeColor(final String hex, final String fallback) {
        try {
            return Color.web(hex);
        } catch (final RuntimeException e) {
            return Color.web(fallback);
        }
    }
}
