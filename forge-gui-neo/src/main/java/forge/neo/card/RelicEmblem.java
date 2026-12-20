package forge.neo.card;

import java.util.LinkedHashMap;
import java.util.Map;

import javafx.scene.Group;
import javafx.scene.Node;
import javafx.scene.paint.Color;
import javafx.scene.shape.Circle;
import javafx.scene.shape.CubicCurveTo;
import javafx.scene.shape.Ellipse;
import javafx.scene.shape.Line;
import javafx.scene.shape.MoveTo;
import javafx.scene.shape.Path;
import javafx.scene.shape.Polygon;
import javafx.scene.shape.Polyline;
import javafx.scene.shape.Rectangle;
import javafx.scene.shape.Shape;
import javafx.scene.shape.StrokeLineCap;
import javafx.scene.shape.StrokeLineJoin;

/**
 * El emblema de cada reliquia, dibujado con figuras.
 *
 * <h2>Por que dibujado</h2>
 *
 * <p>Una reliquia es una carta <b>nuestra</b>: no existe en Magic, asi que
 * Scryfall no tiene arte que bajar y nunca lo va a tener. Hasta el 03-09-2026
 * eso se veia tal cual — la reliquia salia como un rectangulo oscuro con el
 * nombre arriba, y al ampliarla no habia nada mas que leer.
 *
 * <p>Encargar o generar 37 ilustraciones no era una opcion: hay que
 * mantenerlas, reescalarlas y meterlas en el zip (que ya son 455 MB). Es la
 * misma decision que ya se tomo dos veces en este proyecto — {@code FlagIcon}
 * para las banderas y {@link forge.neo.ui.AscentIcon} para los nodos del mapa —
 * y por los mismos motivos: <b>escala a cualquier resolucion, se tine con un
 * parametro y no anyade un byte a la descarga</b>.
 *
 * <h2>Se reconoce por la SILUETA</h2>
 *
 * <p>Principio 3 del las notas de diseño: <i>el estado se ve, no se lee</i>. Llevas hasta
 * ocho reliquias en la barra del mapa, asi que lo que tiene que distinguirlas
 * de un vistazo es el contorno, no un detalle interior. Las siluetas de aqui
 * son distintas <b>en negro</b>.
 *
 * <h2>El motivo NO se deduce del efecto, sino del NOMBRE</h2>
 *
 * <p>Podria dibujarse por familia de efecto (todas las de "+1/+1" con la misma
 * espada). Seria peor: el jugador conoce la reliquia por su nombre — es lo que
 * pone la pastilla del mapa — y una <i>Copper Ring</i> que se dibuja como una
 * gema no se reconoce. Asi que la tabla va por {@code id} de reliquia, y una
 * reliquia nueva sin entrada cae en {@link Motif#SIGIL}, que es un emblema
 * generico digno: <b>anyadir una reliquia no puede reventar el dibujo</b>.
 *
 * <p>Todo se dibuja dentro de un cuadrado de {@code size} x {@code size} con el
 * origen en su centro, para que colocarlo sea poner el centro y ya. Igual que
 * {@code AscentIcon}.
 */
public final class RelicEmblem {

    private RelicEmblem() {
    }

    /** Las siluetas disponibles. */
    public enum Motif {
        CROWN, HEART, HOURGLASS, GAUNTLET, GEM, BANNER, FANG, CHALICE, RING,
        COIN, MAP, COMPASS, SHIELD, SUN, COIL, MASK, BOOK, WINGS, TOTEM, EYE,
        ANVIL, BLADE, IDOL, SEAL, FLAME, ARROW, BOOT, CLOAK, SCROLL, FONT,
        HORN, SIGIL,
        // El lote del 05-11-2026: en rara solo quedaban cinco libres y hacian
        // falta siete. Cuatro formas que no se parecen a ninguna de antes.
        DIE, LANTERN, GEAR, SKULL,
        // El escudo que se rompe (10-11-2026): un escudo con su grieta. El
        // SHIELD a secas ya lo llevan cuatro, y en rara solo quedaban la
        // flecha y la bota.
        WARD,
        // Las de la Horda (20-12-2026), una por horda; zombis y pirexianos usan
        // la calavera y el engranaje. Ver forge.neo.horde.HordeFace.
        GOBLIN, BULL, SWORDS, CLAWS, TRACK, SLIVER, KRAKEN
    }

    /**
     * Que silueta le toca a cada reliquia.
     *
     * <p>Por {@code id} y no por nombre de carta: el id es la clave que no
     * cambia nunca (una run guardada busca por ahi), el nombre podria
     * reescribirse.
     */
    private static final Map<String, Motif> MOTIFS = new LinkedHashMap<>();

    static {
        MOTIFS.put("crown_of_ascent", Motif.CROWN);
        MOTIFS.put("crown_of_the_eternal", Motif.CROWN);
        MOTIFS.put("phoenix_heart", Motif.HEART);
        MOTIFS.put("font_of_souls", Motif.FONT);
        MOTIFS.put("hourglass_of_kings", Motif.HOURGLASS);
        MOTIFS.put("titans_grasp", Motif.GAUNTLET);
        MOTIFS.put("ascendant_geode", Motif.GEM);
        MOTIFS.put("wellspring_stone", Motif.GEM);
        MOTIFS.put("banner_of_legions", Motif.BANNER);
        MOTIFS.put("warlords_standard", Motif.HORN);
        MOTIFS.put("sharpened_fang", Motif.FANG);
        MOTIFS.put("pilgrims_chalice", Motif.CHALICE);
        MOTIFS.put("chalice_of_ages", Motif.CHALICE);
        MOTIFS.put("copper_ring", Motif.RING);
        MOTIFS.put("swiftfoot_anklet", Motif.BOOT);
        MOTIFS.put("lucky_coin", Motif.COIN);
        MOTIFS.put("scouts_map", Motif.MAP);
        MOTIFS.put("wanderers_compass", Motif.COMPASS);
        MOTIFS.put("aegis_eternal", Motif.SHIELD);
        MOTIFS.put("pilgrims_ward", Motif.SHIELD);
        MOTIFS.put("sunlit_aegis", Motif.SUN);
        MOTIFS.put("serpent_coil", Motif.COIL);
        MOTIFS.put("berserkers_mask", Motif.MASK);
        MOTIFS.put("the_infinite_tome", Motif.BOOK);
        MOTIFS.put("chronicle_page", Motif.SCROLL);
        MOTIFS.put("wings_of_the_ascended", Motif.WINGS);
        MOTIFS.put("windrider_cloak", Motif.CLOAK);
        MOTIFS.put("ember_totem", Motif.TOTEM);
        MOTIFS.put("oracle_lens", Motif.EYE);
        MOTIFS.put("smiths_blessing", Motif.ANVIL);
        MOTIFS.put("whetstone_sigil", Motif.BLADE);
        MOTIFS.put("stoneheart_idol", Motif.IDOL);
        MOTIFS.put("warden_seal", Motif.SEAL);
        MOTIFS.put("heart_of_the_mountain", Motif.FLAME);
        MOTIFS.put("hunters_charm", Motif.ARROW);
        // ---- las de color (22-09-2026) ----
        //
        // Reusan silueta a proposito: las 31 ya estaban todas cogidas, y
        // dibujar 19 formas nuevas seria mucho codigo para poca diferencia.
        // Lo que NO se puede repetir es silueta + rareza, que es lo unico
        // indistinguible en la barra del mapa — ya paso con Font of Souls /
        // Chalice of Ages. Lo vigila ahora AscentCheck.siluetasDistinguibles(),
        // asi que anyadir la numero 55 ya no depende de acordarse.
        MOTIFS.put("recruiters_pennant", Motif.BANNER);
        MOTIFS.put("chalice_of_welcome", Motif.FONT);
        MOTIFS.put("reliquary_of_dawn", Motif.SUN);
        MOTIFS.put("muster_horn", Motif.HORN);
        MOTIFS.put("ledger_of_mercies", Motif.BOOK);
        MOTIFS.put("heralds_laurel", Motif.CROWN);
        MOTIFS.put("bulwark_pauldron", Motif.GAUNTLET);
        MOTIFS.put("shepherds_lantern", Motif.FLAME);
        MOTIFS.put("seraphs_accord", Motif.WINGS);
        MOTIFS.put("gravebound_censer", Motif.SEAL);
        MOTIFS.put("standard_of_kin", Motif.IDOL);

        MOTIFS.put("gravecallers_tithe", Motif.HEART);
        MOTIFS.put("rotting_hourglass", Motif.HOURGLASS);
        MOTIFS.put("charnel_mound", Motif.TOTEM);
        MOTIFS.put("whispering_debt", Motif.COIN);
        MOTIFS.put("midnight_offering", Motif.RING);
        MOTIFS.put("widows_toll", Motif.FANG);
        MOTIFS.put("tyrants_mirror", Motif.EYE);
        MOTIFS.put("coffers_key", Motif.MAP);

        // ---- azules, rojas y verdes (23-09-2026) ----
        //
        // Con 81 reliquias y 31 siluetas no quedaba forma tematica libre
        // para todas, asi que aqui se hizo AL REVES: el nombre sale de la
        // silueta que quedaba libre en su rareza (Unbroken Seal, Swindler's
        // Mask, Behemoth Bestiary). El jugador reconoce la reliquia por el
        // nombre, y una 'Satchel' pintada como corona no se reconoce.
        MOTIFS.put("scholars_quill", Motif.SCROLL);
        MOTIFS.put("hoarders_crown", Motif.CROWN);
        MOTIFS.put("denial_codex", Motif.BOOK);
        MOTIFS.put("frostbound_heart", Motif.HEART);
        MOTIFS.put("echoing_cadence", Motif.HOURGLASS);
        MOTIFS.put("mindwell_charm", Motif.FONT);
        MOTIFS.put("tidal_compass", Motif.COMPASS);
        MOTIFS.put("mirrorwake_shield", Motif.SHIELD);
        MOTIFS.put("swindlers_mask", Motif.MASK);
        MOTIFS.put("rummagers_torch", Motif.FLAME);
        MOTIFS.put("vanguards_gauntlet", Motif.GAUNTLET);
        MOTIFS.put("forgefathers_anvil", Motif.ANVIL);
        MOTIFS.put("kindling_blade", Motif.BLADE);
        MOTIFS.put("taunting_banner", Motif.BANNER);
        MOTIFS.put("smoldering_vein", Motif.FLAME);
        MOTIFS.put("relentless_totem", Motif.TOTEM);
        MOTIFS.put("scrappers_anvil", Motif.ANVIL);
        MOTIFS.put("rootsong_horn", Motif.HORN);
        MOTIFS.put("canopy_mantle", Motif.CLOAK);
        MOTIFS.put("unbroken_seal", Motif.SEAL);
        MOTIFS.put("stampede_idol", Motif.IDOL);
        MOTIFS.put("pathfinders_map", Motif.MAP);
        MOTIFS.put("wildwood_compass", Motif.COMPASS);
        MOTIFS.put("thornveil_cloak", Motif.CLOAK);
        MOTIFS.put("predators_fang", Motif.FANG);
        MOTIFS.put("earthwaker_ring", Motif.RING);
        MOTIFS.put("behemoth_bestiary", Motif.BOOK);

        // ---- el lote del 05-11-2026 ----
        MOTIFS.put("kindlers_flint", Motif.GEM);
        MOTIFS.put("bone_rattle", Motif.SKULL);
        MOTIFS.put("skyreef_shell", Motif.COIL);
        MOTIFS.put("tinkers_gear", Motif.GEAR);
        MOTIFS.put("rusted_buckler", Motif.SHIELD);
        MOTIFS.put("cracked_lens", Motif.EYE);
        MOTIFS.put("firebrand_urn", Motif.CHALICE);
        MOTIFS.put("gamblers_die", Motif.DIE);
        MOTIFS.put("ghouls_lantern", Motif.LANTERN);
        MOTIFS.put("mossgrown_sigil", Motif.SIGIL);
        MOTIFS.put("shattering_ward", Motif.WARD);
        MOTIFS.put("gilded_gear", Motif.GEAR);
        MOTIFS.put("hungering_skull", Motif.SKULL);
        MOTIFS.put("glass_wings", Motif.WINGS);
        MOTIFS.put("bloodsworn_blade", Motif.BLADE);

        // El "segundo aliento" del jefe del acto 3 (Ascension 10). No es un
        // premio y no esta en el catalogo, pero SE VE: entra en la zona de
        // mando del jefe y ahi la mesa la pinta como cualquier otra carta.
        MOTIFS.put("cornered_fury", Motif.FLAME);
        MOTIFS.put("tyrants_last_stand", Motif.FLAME);
    }

    /** La silueta de esa reliquia. Nunca {@code null}: lo que no este, sale como {@link Motif#SIGIL}. */
    public static Motif motifOf(final String relicId) {
        final Motif m = relicId == null ? null : MOTIFS.get(relicId);
        return m == null ? Motif.SIGIL : m;
    }

    /**
     * El emblema, listo para colocar por su centro.
     *
     * @param motif que se dibuja
     * @param size  el lado del cuadrado en el que cabe
     * @param ink   la tinta del metal
     * @param hole  el color de los HUECOS (los ojos de la mascara, la piedra de
     *              un anillo). Tiene que ser el <b>fondo sobre el que se
     *              pinta</b>, no un gris cualquiera: es el mismo fallo que se
     *              vio en los iconos del mapa, donde un hueco claro sobre chapa
     *              oscura no se lee como hueco sino como mancha
     */
    public static Group of(final Motif motif, final double size,
                           final Color ink, final Color hole) {
        final Group g = new Group();
        switch (motif) {
            case CROWN:     crown(g, size, ink, hole); break;
            case HEART:     heart(g, size, ink); break;
            case HOURGLASS: hourglass(g, size, ink, hole); break;
            case GAUNTLET:  gauntlet(g, size, ink, hole); break;
            case GEM:       gem(g, size, ink, hole); break;
            case BANNER:    banner(g, size, ink, hole); break;
            case FANG:      fang(g, size, ink); break;
            case CHALICE:   chalice(g, size, ink, hole); break;
            case RING:      ring(g, size, ink, hole); break;
            case COIN:      coin(g, size, ink, hole); break;
            case MAP:       map(g, size, ink, hole); break;
            case COMPASS:   compass(g, size, ink, hole); break;
            case SHIELD:    shield(g, size, ink, hole); break;
            case SUN:       sun(g, size, ink, hole); break;
            case COIL:      coil(g, size, ink); break;
            case MASK:      mask(g, size, ink, hole); break;
            case BOOK:      book(g, size, ink, hole); break;
            case WINGS:     wings(g, size, ink, hole); break;
            case TOTEM:     totem(g, size, ink, hole); break;
            case EYE:       eye(g, size, ink, hole); break;
            case ANVIL:     anvil(g, size, ink); break;
            case BLADE:     blade(g, size, ink, hole); break;
            case IDOL:      idol(g, size, ink, hole); break;
            case SEAL:      seal(g, size, ink, hole); break;
            case FLAME:     flame(g, size, ink, hole); break;
            case ARROW:     arrow(g, size, ink); break;
            case BOOT:      boot(g, size, ink, hole); break;
            case CLOAK:     cloak(g, size, ink, hole); break;
            case SCROLL:    scroll(g, size, ink, hole); break;
            case FONT:      font(g, size, ink, hole); break;
            case HORN:      horn(g, size, ink, hole); break;
            case DIE:       die(g, size, ink, hole); break;
            case LANTERN:   lantern(g, size, ink, hole); break;
            case GEAR:      gear(g, size, ink, hole); break;
            case SKULL:     skull(g, size, ink, hole); break;
            case WARD:      ward(g, size, ink, hole); break;
            case GOBLIN:    goblin(g, size, ink, hole); break;
            case BULL:      bull(g, size, ink, hole); break;
            case SWORDS:    swords(g, size, ink, hole); break;
            case CLAWS:     claws(g, size, ink); break;
            case TRACK:     track(g, size, ink); break;
            case SLIVER:    sliver(g, size, ink, hole); break;
            case KRAKEN:    kraken(g, size, ink, hole); break;
            case SIGIL:
            default:        sigil(g, size, ink, hole); break;
        }
        // Puntas y esquinas redondeadas en todo: una silueta de metal viejo no
        // tiene cantos de vector. Se hace aqui una vez y no figura a figura.
        for (final Node n : g.getChildren()) {
            if (n instanceof Shape) {
                ((Shape) n).setStrokeLineCap(StrokeLineCap.ROUND);
                ((Shape) n).setStrokeLineJoin(StrokeLineJoin.ROUND);
            }
        }
        g.setMouseTransparent(true);
        return g;
    }

    // ------------------------------------------------------------------
    // Ayudas: todo se dibuja con estas tres para que las 27 siluetas se
    // parezcan entre si (mismo grosor relativo, mismo acabado).
    // ------------------------------------------------------------------

    private static Polygon fill(final Group g, final Color c, final double... pts) {
        final Polygon p = new Polygon(pts);
        p.setFill(c);
        g.getChildren().add(p);
        return p;
    }

    private static Line stroke(final Group g, final Color c, final double w,
                               final double x1, final double y1,
                               final double x2, final double y2) {
        final Line l = new Line(x1, y1, x2, y2);
        l.setStroke(c);
        l.setStrokeWidth(w);
        g.getChildren().add(l);
        return l;
    }

    private static Circle dot(final Group g, final Color c, final double x,
                              final double y, final double r) {
        final Circle o = new Circle(x, y, r);
        o.setFill(c);
        g.getChildren().add(o);
        return o;
    }

    // ------------------------------------------------------------------
    // Las siluetas
    // ------------------------------------------------------------------

    /** Corona: base ancha, tres puntas y sus joyas. */
    private static void crown(final Group g, final double s, final Color c, final Color h) {
        fill(g, c,
                -0.42 * s, 0.10 * s, 0.42 * s, 0.10 * s, 0.34 * s, -0.30 * s,
                0.16 * s, -0.06 * s, 0.00, -0.38 * s, -0.16 * s, -0.06 * s,
                -0.34 * s, -0.30 * s);
        fill(g, c, -0.44 * s, 0.12 * s, 0.44 * s, 0.12 * s, 0.44 * s, 0.30 * s, -0.44 * s, 0.30 * s);
        dot(g, h, 0, 0.21 * s, 0.065 * s);
        dot(g, h, -0.24 * s, 0.21 * s, 0.05 * s);
        dot(g, h, 0.24 * s, 0.21 * s, 0.05 * s);
    }

    /** Corazon: dos lobulos y la punta. Con curvas, que un corazon a base de triangulos no se lee. */
    private static void heart(final Group g, final double s, final Color c) {
        final Path p = new Path();
        p.getElements().add(new MoveTo(0, 0.40 * s));
        p.getElements().add(new CubicCurveTo(-0.62 * s, 0.00, -0.44 * s, -0.46 * s, 0, -0.16 * s));
        p.getElements().add(new CubicCurveTo(0.44 * s, -0.46 * s, 0.62 * s, 0.00, 0, 0.40 * s));
        p.setFill(c);
        g.getChildren().add(p);
    }

    /** Reloj de arena: dos conos que se tocan, con sus tapas. */
    private static void hourglass(final Group g, final double s, final Color c, final Color h) {
        fill(g, c, -0.30 * s, -0.30 * s, 0.30 * s, -0.30 * s, 0.03 * s, 0, -0.03 * s, 0);
        fill(g, c, -0.30 * s, 0.30 * s, 0.30 * s, 0.30 * s, 0.03 * s, 0, -0.03 * s, 0);
        fill(g, c, -0.40 * s, -0.42 * s, 0.40 * s, -0.42 * s, 0.40 * s, -0.30 * s, -0.40 * s, -0.30 * s);
        fill(g, c, -0.40 * s, 0.30 * s, 0.40 * s, 0.30 * s, 0.40 * s, 0.42 * s, -0.40 * s, 0.42 * s);
        // La arena que ya cayo: es lo que dice de un vistazo que es un reloj.
        fill(g, h, -0.19 * s, 0.30 * s, 0.19 * s, 0.30 * s, 0.02 * s, 0.06 * s, -0.02 * s, 0.06 * s);
    }

    /**
     * Guantelete: cuatro dedos SUELTOS, pulgar, palma y munyequera.
     *
     * <p>Los dedos van como piezas separadas y no como rayas sobre un bloque:
     * asi lo hacia la primera version y se leia como una caja de madera (se vio
     * en la primera captura). Lo que hace que se reconozca una mano es el
     * contorno dentado de arriba y el pulgar saliendo por un lado.
     */
    private static void gauntlet(final Group g, final double s, final Color c, final Color h) {
        for (int i = 0; i < 4; i++) {
            final double x = -0.28 * s + i * 0.155 * s;
            // El corazon mas largo, como en una mano de verdad: cuatro dedos
            // iguales parecen los dientes de un peine.
            final double top = (i == 1 || i == 2 ? -0.44 : -0.36) * s;
            final Rectangle f = new Rectangle(x, top, 0.13 * s, -top - 0.02 * s);
            f.setArcWidth(0.10 * s);
            f.setArcHeight(0.10 * s);
            f.setFill(c);
            g.getChildren().add(f);
        }
        // El pulgar, saliendo por la izquierda: es lo que dice "mano".
        fill(g, c, -0.30 * s, -0.10 * s, -0.44 * s, 0.02 * s, -0.40 * s, 0.16 * s, -0.26 * s, 0.12 * s);
        final Rectangle palm = new Rectangle(-0.30 * s, -0.06 * s, 0.60 * s, 0.26 * s);
        palm.setArcWidth(0.10 * s);
        palm.setArcHeight(0.10 * s);
        palm.setFill(c);
        g.getChildren().add(palm);
        // Los nudillos: tres remaches, que es lo que lo hace de metal.
        for (int i = 0; i < 3; i++) {
            dot(g, h, -0.15 * s + i * 0.15 * s, 0.04 * s, 0.035 * s);
        }
        fill(g, c, -0.36 * s, 0.22 * s, 0.36 * s, 0.22 * s, 0.30 * s, 0.44 * s, -0.30 * s, 0.44 * s);
        stroke(g, h, 0.035 * s, -0.24 * s, 0.32 * s, 0.24 * s, 0.32 * s);
    }

    /** Gema: octogono tallado con sus facetas. */
    private static void gem(final Group g, final double s, final Color c, final Color h) {
        fill(g, c, 0, -0.42 * s, 0.32 * s, -0.16 * s, 0.32 * s, 0.16 * s, 0, 0.42 * s,
                -0.32 * s, 0.16 * s, -0.32 * s, -0.16 * s);
        stroke(g, h, 0.03 * s, -0.32 * s, -0.16 * s, 0.32 * s, -0.16 * s);
        stroke(g, h, 0.03 * s, -0.16 * s, -0.16 * s, 0, 0.42 * s);
        stroke(g, h, 0.03 * s, 0.16 * s, -0.16 * s, 0, 0.42 * s);
    }

    /** Estandarte: asta, panyo con cola de golondrina y travesanyo. */
    private static void banner(final Group g, final double s, final Color c, final Color h) {
        stroke(g, c, 0.06 * s, -0.26 * s, -0.44 * s, -0.26 * s, 0.44 * s);
        fill(g, c, -0.26 * s, -0.36 * s, 0.36 * s, -0.36 * s, 0.36 * s, 0.14 * s,
                0.05 * s, -0.02 * s, -0.26 * s, 0.14 * s);
        stroke(g, h, 0.035 * s, -0.14 * s, -0.22 * s, 0.24 * s, -0.22 * s);
        stroke(g, h, 0.035 * s, -0.14 * s, -0.08 * s, 0.24 * s, -0.08 * s);
        dot(g, c, -0.26 * s, -0.44 * s, 0.055 * s);
    }

    /** Colmillo: curvo, o parece una punta de flecha. */
    private static void fang(final Group g, final double s, final Color c) {
        final Path p = new Path();
        p.getElements().add(new MoveTo(-0.22 * s, -0.38 * s));
        p.getElements().add(new CubicCurveTo(0.14 * s, -0.34 * s, 0.20 * s, 0.06 * s, 0.02 * s, 0.42 * s));
        p.getElements().add(new CubicCurveTo(-0.06 * s, 0.06 * s, -0.20 * s, -0.10 * s, -0.22 * s, -0.38 * s));
        p.setFill(c);
        g.getChildren().add(p);
    }

    /** Caliz: copa, pie y lo que lleva dentro. */
    private static void chalice(final Group g, final double s, final Color c, final Color h) {
        fill(g, c, -0.30 * s, -0.28 * s, 0.30 * s, -0.28 * s, 0.16 * s, 0.10 * s, -0.16 * s, 0.10 * s);
        stroke(g, c, 0.06 * s, 0, 0.08 * s, 0, 0.30 * s);
        fill(g, c, -0.26 * s, 0.30 * s, 0.26 * s, 0.30 * s, 0.30 * s, 0.40 * s, -0.30 * s, 0.40 * s);
        fill(g, h, -0.25 * s, -0.22 * s, 0.25 * s, -0.22 * s, 0.20 * s, -0.10 * s, -0.20 * s, -0.10 * s);
    }

    /** Anillo: aro y su piedra. */
    private static void ring(final Group g, final double s, final Color c, final Color h) {
        final Circle band = new Circle(0, 0.08 * s, 0.30 * s);
        band.setFill(Color.TRANSPARENT);
        band.setStroke(c);
        band.setStrokeWidth(0.10 * s);
        g.getChildren().add(band);
        fill(g, c, 0, -0.44 * s, 0.15 * s, -0.26 * s, 0, -0.09 * s, -0.15 * s, -0.26 * s);
        dot(g, h, 0, -0.27 * s, 0.045 * s);
    }

    /** Moneda: canto, borde y la marca de dentro. */
    private static void coin(final Group g, final double s, final Color c, final Color h) {
        dot(g, c, 0, 0, 0.40 * s);
        final Circle inner = new Circle(0, 0, 0.30 * s);
        inner.setFill(Color.TRANSPARENT);
        inner.setStroke(h);
        inner.setStrokeWidth(0.035 * s);
        g.getChildren().add(inner);
        // Una estrella de cuatro puntas: se lee acunyada a cualquier tamanyo.
        fill(g, h, 0, -0.20 * s, 0.07 * s, -0.06 * s, 0.20 * s, 0, 0.07 * s, 0.06 * s,
                0, 0.20 * s, -0.07 * s, 0.06 * s, -0.20 * s, 0, -0.07 * s, -0.06 * s);
    }

    /** Mapa: pergamino con la ruta y la cruz. */
    private static void map(final Group g, final double s, final Color c, final Color h) {
        fill(g, c, -0.40 * s, -0.30 * s, -0.02 * s, -0.38 * s, 0.36 * s, -0.28 * s,
                0.40 * s, 0.32 * s, 0.00, 0.40 * s, -0.38 * s, 0.30 * s);
        final Polyline route = new Polyline(
                -0.24 * s, 0.18 * s, -0.10 * s, -0.04 * s, 0.06 * s, 0.06 * s, 0.18 * s, -0.16 * s);
        route.setStroke(h);
        route.setStrokeWidth(0.035 * s);
        route.setFill(Color.TRANSPARENT);
        route.getStrokeDashArray().addAll(0.06 * s, 0.05 * s);
        g.getChildren().add(route);
        stroke(g, h, 0.05 * s, 0.12 * s, -0.22 * s, 0.24 * s, -0.10 * s);
        stroke(g, h, 0.05 * s, 0.24 * s, -0.22 * s, 0.12 * s, -0.10 * s);
    }

    /** Brujula: caja redonda y la aguja de dos colores. */
    private static void compass(final Group g, final double s, final Color c, final Color h) {
        final Circle body = new Circle(0, 0, 0.40 * s);
        body.setFill(Color.TRANSPARENT);
        body.setStroke(c);
        body.setStrokeWidth(0.08 * s);
        g.getChildren().add(body);
        fill(g, c, 0, -0.28 * s, 0.13 * s, 0, 0, 0.06 * s, -0.13 * s, 0);
        fill(g, h, 0, 0.28 * s, 0.13 * s, 0, 0, 0.06 * s, -0.13 * s, 0);
        dot(g, h, 0, -0.44 * s, 0.05 * s);
    }

    /** Escudo: contorno de punta y su nervadura. */
    private static void shield(final Group g, final double s, final Color c, final Color h) {
        fill(g, c, -0.34 * s, -0.36 * s, 0.34 * s, -0.36 * s, 0.34 * s, 0.06 * s,
                0, 0.42 * s, -0.34 * s, 0.06 * s);
        stroke(g, h, 0.04 * s, 0, -0.26 * s, 0, 0.26 * s);
        stroke(g, h, 0.04 * s, -0.20 * s, -0.16 * s, 0.20 * s, -0.16 * s);
    }

    /**
     * Escudo agrietado: la silueta del escudo, mas ancha y sin la cruz, con una
     * grieta en zigzag de arriba abajo. Que se lea "escudo que se va a romper"
     * y no se confunda con los cuatro escudos enteros.
     */
    private static void ward(final Group g, final double s, final Color c, final Color h) {
        fill(g, c, -0.38 * s, -0.38 * s, 0.38 * s, -0.38 * s, 0.38 * s, 0.04 * s,
                0, 0.44 * s, -0.38 * s, 0.04 * s);
        final double[] crack = {0.04, -0.31, -0.08, -0.15, 0.07, -0.01, -0.06, 0.14, 0.03, 0.29};
        for (int i = 0; i + 3 < crack.length; i += 2) {
            stroke(g, h, 0.06 * s, crack[i] * s, crack[i + 1] * s, crack[i + 2] * s, crack[i + 3] * s);
        }
        // Una esquirla suelta, a un lado.
        fill(g, h, 0.16 * s, -0.20 * s, 0.24 * s, -0.12 * s, 0.15 * s, -0.08 * s);
    }

    /** Sol: disco y ocho rayos. */
    private static void sun(final Group g, final double s, final Color c, final Color h) {
        for (int i = 0; i < 8; i++) {
            final double a = i * Math.PI / 4;
            stroke(g, c, 0.055 * s, Math.cos(a) * 0.26 * s, Math.sin(a) * 0.26 * s,
                    Math.cos(a) * 0.44 * s, Math.sin(a) * 0.44 * s);
        }
        dot(g, c, 0, 0, 0.22 * s);
        dot(g, h, 0, 0, 0.09 * s);
    }

    /** Serpiente enroscada: tres vueltas y la cabeza. */
    private static void coil(final Group g, final double s, final Color c) {
        for (int i = 0; i < 3; i++) {
            final double r = 0.38 * s - i * 0.11 * s;
            final Ellipse e = new Ellipse(0, 0.06 * s - i * 0.03 * s, r, r * 0.72);
            e.setFill(Color.TRANSPARENT);
            e.setStroke(c);
            e.setStrokeWidth(0.055 * s);
            g.getChildren().add(e);
        }
        fill(g, c, 0.24 * s, -0.42 * s, 0.46 * s, -0.30 * s, 0.24 * s, -0.18 * s);
    }

    /** Mascara: cara, ojos huecos y los colmillos. */
    private static void mask(final Group g, final double s, final Color c, final Color h) {
        fill(g, c, -0.32 * s, -0.36 * s, 0.32 * s, -0.36 * s, 0.26 * s, 0.14 * s,
                0, 0.42 * s, -0.26 * s, 0.14 * s);
        fill(g, h, -0.22 * s, -0.20 * s, -0.06 * s, -0.14 * s, -0.22 * s, -0.04 * s);
        fill(g, h, 0.22 * s, -0.20 * s, 0.06 * s, -0.14 * s, 0.22 * s, -0.04 * s);
        fill(g, h, -0.13 * s, 0.10 * s, 0.13 * s, 0.10 * s, 0.07 * s, 0.24 * s, -0.07 * s, 0.24 * s);
    }

    /** Libro abierto: dos paginas, lomo y renglones. */
    private static void book(final Group g, final double s, final Color c, final Color h) {
        fill(g, c, -0.42 * s, -0.26 * s, -0.02 * s, -0.16 * s, -0.02 * s, 0.34 * s, -0.42 * s, 0.24 * s);
        fill(g, c, 0.42 * s, -0.26 * s, 0.02 * s, -0.16 * s, 0.02 * s, 0.34 * s, 0.42 * s, 0.24 * s);
        for (int i = 0; i < 3; i++) {
            final double y = -0.06 * s + i * 0.11 * s;
            stroke(g, h, 0.03 * s, -0.34 * s, y, -0.10 * s, y);
            stroke(g, h, 0.03 * s, 0.10 * s, y, 0.34 * s, y);
        }
    }

    /** Alas: dos plumas abiertas y la joya del centro. */
    private static void wings(final Group g, final double s, final Color c, final Color h) {
        for (final int dir : new int[]{1, -1}) {
            fill(g, c,
                    0.05 * s * dir, -0.22 * s, 0.46 * s * dir, -0.30 * s,
                    0.40 * s * dir, -0.04 * s, 0.30 * s * dir, 0.14 * s,
                    0.10 * s * dir, 0.10 * s);
            stroke(g, h, 0.03 * s, 0.14 * s * dir, -0.16 * s, 0.36 * s * dir, -0.18 * s);
            stroke(g, h, 0.03 * s, 0.16 * s * dir, -0.04 * s, 0.34 * s * dir, -0.04 * s);
        }
        fill(g, c, 0, -0.40 * s, 0.11 * s, -0.24 * s, 0, -0.06 * s, -0.11 * s, -0.24 * s);
    }

    /** Totem: tres cuerpos apilados y la brasa de arriba. */
    private static void totem(final Group g, final double s, final Color c, final Color h) {
        fill(g, c, -0.24 * s, -0.12 * s, 0.24 * s, -0.12 * s, 0.20 * s, 0.08 * s, -0.20 * s, 0.08 * s);
        fill(g, c, -0.28 * s, 0.10 * s, 0.28 * s, 0.10 * s, 0.24 * s, 0.30 * s, -0.24 * s, 0.30 * s);
        fill(g, c, -0.34 * s, 0.32 * s, 0.34 * s, 0.32 * s, 0.34 * s, 0.44 * s, -0.34 * s, 0.44 * s);
        dot(g, h, -0.10 * s, -0.02 * s, 0.04 * s);
        dot(g, h, 0.10 * s, -0.02 * s, 0.04 * s);
        stroke(g, h, 0.035 * s, -0.14 * s, 0.20 * s, 0.14 * s, 0.20 * s);
        final Path ember = new Path();
        ember.getElements().add(new MoveTo(0, -0.46 * s));
        ember.getElements().add(new CubicCurveTo(0.19 * s, -0.32 * s, 0.18 * s, -0.20 * s, 0, -0.14 * s));
        ember.getElements().add(new CubicCurveTo(-0.18 * s, -0.20 * s, -0.19 * s, -0.32 * s, 0, -0.46 * s));
        ember.setFill(c);
        g.getChildren().add(ember);
    }

    /** Ojo: lente, iris y pupila. */
    private static void eye(final Group g, final double s, final Color c, final Color h) {
        final Path p = new Path();
        p.getElements().add(new MoveTo(-0.46 * s, 0));
        p.getElements().add(new CubicCurveTo(-0.20 * s, -0.34 * s, 0.20 * s, -0.34 * s, 0.46 * s, 0));
        p.getElements().add(new CubicCurveTo(0.20 * s, 0.34 * s, -0.20 * s, 0.34 * s, -0.46 * s, 0));
        p.setFill(c);
        g.getChildren().add(p);
        dot(g, h, 0, 0, 0.17 * s);
        dot(g, c, 0, 0, 0.075 * s);
    }

    /** Yunque: el cuerno, el cuerpo y la peana. */
    private static void anvil(final Group g, final double s, final Color c) {
        fill(g, c, -0.44 * s, -0.24 * s, 0.30 * s, -0.24 * s, 0.44 * s, -0.12 * s,
                0.28 * s, -0.06 * s, -0.30 * s, -0.06 * s);
        fill(g, c, -0.16 * s, -0.06 * s, 0.16 * s, -0.06 * s, 0.10 * s, 0.22 * s, -0.10 * s, 0.22 * s);
        fill(g, c, -0.34 * s, 0.22 * s, 0.34 * s, 0.22 * s, 0.34 * s, 0.40 * s, -0.34 * s, 0.40 * s);
    }

    /** Hoja sobre la piedra de afilar, con su chispa. */
    private static void blade(final Group g, final double s, final Color c, final Color h) {
        fill(g, c, -0.34 * s, 0.16 * s, 0.34 * s, 0.16 * s, 0.40 * s, 0.36 * s, -0.40 * s, 0.36 * s);
        fill(g, c, 0.02 * s, -0.46 * s, 0.13 * s, -0.22 * s, 0.13 * s, 0.06 * s,
                -0.07 * s, 0.06 * s, -0.07 * s, -0.24 * s);
        fill(g, c, -0.16 * s, 0.06 * s, 0.20 * s, 0.06 * s, 0.20 * s, 0.14 * s, -0.16 * s, 0.14 * s);
        stroke(g, h, 0.03 * s, -0.28 * s, -0.16 * s, -0.16 * s, -0.28 * s);
        stroke(g, h, 0.03 * s, -0.30 * s, -0.02 * s, -0.18 * s, -0.06 * s);
    }

    /** Idolo de piedra: figura achaparrada sobre su peana. */
    private static void idol(final Group g, final double s, final Color c, final Color h) {
        fill(g, c, -0.20 * s, -0.42 * s, 0.20 * s, -0.42 * s, 0.24 * s, -0.16 * s, -0.24 * s, -0.16 * s);
        fill(g, c, -0.30 * s, -0.14 * s, 0.30 * s, -0.14 * s, 0.34 * s, 0.24 * s, -0.34 * s, 0.24 * s);
        fill(g, c, -0.40 * s, 0.26 * s, 0.40 * s, 0.26 * s, 0.40 * s, 0.42 * s, -0.40 * s, 0.42 * s);
        dot(g, h, -0.09 * s, -0.30 * s, 0.045 * s);
        dot(g, h, 0.09 * s, -0.30 * s, 0.045 * s);
        stroke(g, h, 0.035 * s, -0.18 * s, 0.04 * s, 0.18 * s, 0.04 * s);
    }

    /** Sello de lacre: disco festoneado, cintas y la marca. */
    private static void seal(final Group g, final double s, final Color c, final Color h) {
        fill(g, c, -0.22 * s, 0.12 * s, -0.06 * s, 0.12 * s, -0.10 * s, 0.44 * s, -0.28 * s, 0.36 * s);
        fill(g, c, 0.22 * s, 0.12 * s, 0.06 * s, 0.12 * s, 0.10 * s, 0.44 * s, 0.28 * s, 0.36 * s);
        for (int i = 0; i < 10; i++) {
            final double a = i * Math.PI / 5;
            dot(g, c, Math.cos(a) * 0.30 * s, Math.sin(a) * 0.30 * s - 0.08 * s, 0.08 * s);
        }
        dot(g, c, 0, -0.08 * s, 0.28 * s);
        stroke(g, h, 0.04 * s, -0.12 * s, -0.18 * s, 0.12 * s, -0.18 * s);
        stroke(g, h, 0.04 * s, 0.12 * s, -0.18 * s, -0.12 * s, 0.02 * s);
        stroke(g, h, 0.04 * s, -0.12 * s, 0.02 * s, 0.12 * s, 0.02 * s);
    }

    /** Llama: la lengua grande y el corazon dentro. */
    private static void flame(final Group g, final double s, final Color c, final Color h) {
        final Path p = new Path();
        p.getElements().add(new MoveTo(0, -0.46 * s));
        p.getElements().add(new CubicCurveTo(0.34 * s, -0.12 * s, 0.36 * s, 0.20 * s, 0, 0.44 * s));
        p.getElements().add(new CubicCurveTo(-0.36 * s, 0.20 * s, -0.34 * s, -0.12 * s, 0, -0.46 * s));
        p.setFill(c);
        g.getChildren().add(p);
        final Path core = new Path();
        core.getElements().add(new MoveTo(0, -0.12 * s));
        core.getElements().add(new CubicCurveTo(0.18 * s, 0.06 * s, 0.16 * s, 0.24 * s, 0, 0.34 * s));
        core.getElements().add(new CubicCurveTo(-0.16 * s, 0.24 * s, -0.18 * s, 0.06 * s, 0, -0.12 * s));
        core.setFill(h);
        g.getChildren().add(core);
    }

    /**
     * Flecha: punta ancha, astil y plumas.
     *
     * <p>La punta va GRANDE. La primera version la tenia del ancho del astil y
     * el conjunto se leia como una antena, no como una flecha.
     */
    private static void arrow(final Group g, final double s, final Color c) {
        fill(g, c, 0, -0.46 * s, 0.32 * s, -0.06 * s, 0.13 * s, -0.06 * s,
                0.13 * s, 0.02 * s, -0.13 * s, 0.02 * s, -0.13 * s, -0.06 * s,
                -0.32 * s, -0.06 * s);
        stroke(g, c, 0.07 * s, 0, -0.02 * s, 0, 0.42 * s);
        fill(g, c, 0, 0.14 * s, -0.26 * s, 0.36 * s, -0.24 * s, 0.44 * s, 0, 0.26 * s);
        fill(g, c, 0, 0.14 * s, 0.26 * s, 0.36 * s, 0.24 * s, 0.44 * s, 0, 0.26 * s);
    }

    /**
     * Bota con alita: <i>swiftfoot</i>.
     *
     * <p>Llevaba el mismo anillo que <i>Copper Ring</i>, y las dos son comunes
     * — o sea mismo dibujo Y mismo color, que en la barra del mapa es
     * indistinguible. Se vio en la maqueta de las 35 juntas.
     */
    private static void boot(final Group g, final double s, final Color c, final Color h) {
        fill(g, c, -0.10 * s, -0.38 * s, 0.14 * s, -0.38 * s, 0.14 * s, 0.08 * s,
                0.42 * s, 0.14 * s, 0.44 * s, 0.32 * s, -0.10 * s, 0.32 * s);
        // La suela, en hueco: es lo que separa el pie de la canya y hace que
        // el conjunto deje de leerse como una simple L.
        stroke(g, h, 0.04 * s, -0.08 * s, 0.24 * s, 0.40 * s, 0.24 * s);
        stroke(g, h, 0.035 * s, -0.08 * s, 0.02 * s, 0.12 * s, 0.02 * s);
        // Y la velocidad: tres rayas detras del tobillo. El ala pegada al
        // tobillo que habia antes se fundia con la bota en una sola mancha
        // (se vio en la maqueta de las 35). Separadas no se pueden fundir.
        for (int i = 0; i < 3; i++) {
            final double y = -0.24 * s + i * 0.13 * s;
            stroke(g, c, 0.055 * s, -0.20 * s, y, (-0.48 + i * 0.06) * s, y);
        }
    }

    /** Capa con capucha: cuerpo acampanado, capucha y el broche. */
    private static void cloak(final Group g, final double s, final Color c, final Color h) {
        fill(g, c, -0.16 * s, -0.20 * s, 0.16 * s, -0.20 * s, 0.42 * s, 0.40 * s,
                0.16 * s, 0.30 * s, -0.16 * s, 0.30 * s, -0.42 * s, 0.40 * s);
        final Circle hood = new Circle(0, -0.24 * s, 0.20 * s);
        hood.setFill(c);
        g.getChildren().add(hood);
        final Circle inner = new Circle(0, -0.22 * s, 0.11 * s);
        inner.setFill(h);
        g.getChildren().add(inner);
        dot(g, h, 0, -0.02 * s, 0.055 * s);
    }

    /** Pergamino enrollado: los dos rollos y el renglon. */
    private static void scroll(final Group g, final double s, final Color c, final Color h) {
        fill(g, c, -0.34 * s, -0.24 * s, 0.34 * s, -0.24 * s, 0.34 * s, 0.24 * s, -0.34 * s, 0.24 * s);
        for (final int dir : new int[]{1, -1}) {
            final Ellipse roll = new Ellipse(0.34 * s * dir, 0, 0.09 * s, 0.28 * s);
            roll.setFill(c);
            g.getChildren().add(roll);
            final Ellipse eye2 = new Ellipse(0.34 * s * dir, 0, 0.035 * s, 0.12 * s);
            eye2.setFill(h);
            g.getChildren().add(eye2);
        }
        for (int i = 0; i < 3; i++) {
            stroke(g, h, 0.03 * s, -0.24 * s, -0.10 * s + i * 0.10 * s,
                    0.24 * s, -0.10 * s + i * 0.10 * s);
        }
    }

    /** Fuente de almas: pila sobre su pie y tres animas subiendo. */
    private static void font(final Group g, final double s, final Color c, final Color h) {
        fill(g, c, -0.40 * s, 0.02 * s, 0.40 * s, 0.02 * s, 0.28 * s, 0.22 * s, -0.28 * s, 0.22 * s);
        fill(g, h, -0.34 * s, 0.05 * s, 0.34 * s, 0.05 * s, 0.28 * s, 0.13 * s, -0.28 * s, 0.13 * s);
        stroke(g, c, 0.07 * s, 0, 0.20 * s, 0, 0.34 * s);
        fill(g, c, -0.28 * s, 0.34 * s, 0.28 * s, 0.34 * s, 0.32 * s, 0.44 * s, -0.32 * s, 0.44 * s);
        // Las tres animas, de tamanyos distintos: iguales parecerian burbujas.
        dot(g, c, 0, -0.20 * s, 0.11 * s);
        dot(g, c, -0.24 * s, -0.30 * s, 0.075 * s);
        dot(g, c, 0.22 * s, -0.36 * s, 0.055 * s);
    }

    /**
     * Cuerno de guerra: la curva que se ensancha, la campana y sus aros.
     *
     * <p>La primera version era una sola curva cerrada y se leia como una
     * hoja. Lo que hace que se reconozca un cuerno son dos cosas: que
     * <b>se ensanche</b> de la boquilla a la campana, y que la campana tenga
     * boca — el ovalo hueco del final.
     */
    private static void horn(final Group g, final double s, final Color c, final Color h) {
        final Path p = new Path();
        p.getElements().add(new MoveTo(-0.40 * s, 0.30 * s));
        p.getElements().add(new CubicCurveTo(-0.34 * s, -0.14 * s, -0.02 * s, -0.36 * s,
                0.30 * s, -0.32 * s));
        p.getElements().add(new CubicCurveTo(0.34 * s, -0.12 * s, 0.36 * s, 0.02 * s,
                0.34 * s, 0.14 * s));
        p.getElements().add(new CubicCurveTo(0.02 * s, 0.10 * s, -0.16 * s, 0.26 * s,
                -0.26 * s, 0.42 * s));
        p.setFill(c);
        g.getChildren().add(p);
        // La boca de la campana.
        final Ellipse bell = new Ellipse(0.32 * s, -0.09 * s, 0.10 * s, 0.24 * s);
        bell.setFill(c);
        g.getChildren().add(bell);
        final Ellipse mouth = new Ellipse(0.33 * s, -0.09 * s, 0.05 * s, 0.16 * s);
        mouth.setFill(h);
        g.getChildren().add(mouth);
        // Los dos aros de refuerzo.
        stroke(g, h, 0.035 * s, -0.20 * s, 0.06 * s, -0.10 * s, -0.20 * s);
        stroke(g, h, 0.035 * s, 0.02 * s, 0.02 * s, 0.06 * s, -0.26 * s);
        // La boquilla.
        fill(g, c, -0.46 * s, 0.24 * s, -0.30 * s, 0.20 * s, -0.22 * s, 0.42 * s, -0.40 * s, 0.44 * s);
    }

    /** Dado: el cubo en perspectiva (cara, techo y lado) y sus puntos. */
    private static void die(final Group g, final double s, final Color c, final Color h) {
        fill(g, c, -0.36 * s, -0.12 * s, 0.12 * s, -0.12 * s, 0.12 * s, 0.36 * s, -0.36 * s, 0.36 * s);
        fill(g, c, -0.36 * s, -0.12 * s, 0.12 * s, -0.12 * s, 0.36 * s, -0.34 * s, -0.12 * s, -0.34 * s);
        fill(g, c, 0.12 * s, -0.12 * s, 0.36 * s, -0.34 * s, 0.36 * s, 0.14 * s, 0.12 * s, 0.36 * s);
        // Las aristas, en el color del hueco: es lo que hace que se lea cubo y no hexagono.
        // Sin llegar al borde: con la punta redonda, una arista hasta la
        // esquina asoma por fuera del cubo.
        stroke(g, h, 0.025 * s, -0.33 * s, -0.12 * s, 0.12 * s, -0.12 * s);
        stroke(g, h, 0.025 * s, 0.12 * s, -0.12 * s, 0.12 * s, 0.33 * s);
        stroke(g, h, 0.025 * s, 0.12 * s, -0.12 * s, 0.33 * s, -0.31 * s);
        // El cinco en la cara, el uno arriba.
        dot(g, h, -0.12 * s, 0.12 * s, 0.05 * s);
        dot(g, h, -0.25 * s, -0.01 * s, 0.045 * s);
        dot(g, h, 0.01 * s, -0.01 * s, 0.045 * s);
        dot(g, h, -0.25 * s, 0.25 * s, 0.045 * s);
        dot(g, h, 0.01 * s, 0.25 * s, 0.045 * s);
        dot(g, h, 0.0, -0.23 * s, 0.045 * s);
    }

    /** Farol: el asa, el tejadillo, el cristal con su llama y la peana. */
    private static void lantern(final Group g, final double s, final Color c, final Color h) {
        final Circle handle = new Circle(0, -0.37 * s, 0.08 * s);
        handle.setFill(Color.TRANSPARENT);
        handle.setStroke(c);
        handle.setStrokeWidth(0.05 * s);
        g.getChildren().add(handle);
        fill(g, c, -0.18 * s, -0.30 * s, 0.18 * s, -0.30 * s, 0.30 * s, -0.18 * s, -0.30 * s, -0.18 * s);
        fill(g, c, -0.24 * s, -0.18 * s, 0.24 * s, -0.18 * s, 0.24 * s, 0.30 * s, -0.24 * s, 0.30 * s);
        fill(g, h, -0.16 * s, -0.10 * s, 0.16 * s, -0.10 * s, 0.16 * s, 0.22 * s, -0.16 * s, 0.22 * s);
        final Path flame = new Path();
        flame.getElements().add(new MoveTo(0, -0.04 * s));
        flame.getElements().add(new CubicCurveTo(0.12 * s, 0.06 * s, 0.10 * s, 0.18 * s, 0, 0.18 * s));
        flame.getElements().add(new CubicCurveTo(-0.10 * s, 0.18 * s, -0.12 * s, 0.06 * s, 0, -0.04 * s));
        flame.setFill(c);
        g.getChildren().add(flame);
        fill(g, c, -0.30 * s, 0.30 * s, 0.30 * s, 0.30 * s, 0.30 * s, 0.40 * s, -0.30 * s, 0.40 * s);
    }

    /** Engranaje: rueda con ocho dientes y el eje hueco. */
    private static void gear(final Group g, final double s, final Color c, final Color h) {
        for (int i = 0; i < 8; i++) {
            final double a = i * Math.PI / 4;
            final double r1 = 0.26 * s;
            final double r2 = 0.44 * s;
            final double w1 = 0.24;
            final double w2 = 0.15;
            fill(g, c,
                    Math.cos(a - w1) * r1, Math.sin(a - w1) * r1,
                    Math.cos(a - w2) * r2, Math.sin(a - w2) * r2,
                    Math.cos(a + w2) * r2, Math.sin(a + w2) * r2,
                    Math.cos(a + w1) * r1, Math.sin(a + w1) * r1);
        }
        dot(g, c, 0, 0, 0.32 * s);
        dot(g, h, 0, 0, 0.12 * s);
    }

    /** Calavera: el craneo, la mandibula con sus dientes y las cuencas. */
    private static void skull(final Group g, final double s, final Color c, final Color h) {
        dot(g, c, 0, -0.08 * s, 0.32 * s);
        final Rectangle jaw = new Rectangle(-0.18 * s, 0.10 * s, 0.36 * s, 0.30 * s);
        jaw.setArcWidth(0.10 * s);
        jaw.setArcHeight(0.10 * s);
        jaw.setFill(c);
        g.getChildren().add(jaw);
        final Ellipse left = new Ellipse(-0.12 * s, -0.06 * s, 0.085 * s, 0.10 * s);
        left.setFill(h);
        g.getChildren().add(left);
        final Ellipse right = new Ellipse(0.12 * s, -0.06 * s, 0.085 * s, 0.10 * s);
        right.setFill(h);
        g.getChildren().add(right);
        fill(g, h, 0, 0.07 * s, -0.045 * s, 0.16 * s, 0.045 * s, 0.16 * s);
        for (int i = -1; i <= 1; i++) {
            stroke(g, h, 0.03 * s, i * 0.08 * s, 0.27 * s, i * 0.08 * s, 0.40 * s);
        }
    }

    // ---- las de la Horda ----

    /** Una forma cerrada de curvas: el punto de salida y luego seis numeros por curva. */
    private static Path curved(final Group g, final Color c, final double s, final double... v) {
        final Path p = new Path();
        p.getElements().add(new MoveTo(v[0] * s, v[1] * s));
        for (int i = 2; i + 5 < v.length; i += 6) {
            p.getElements().add(new CubicCurveTo(v[i] * s, v[i + 1] * s, v[i + 2] * s, v[i + 3] * s,
                    v[i + 4] * s, v[i + 5] * s));
        }
        p.setFill(c);
        p.setStroke(null);
        g.getChildren().add(p);
        return p;
    }

    /** Trasgo: cara en punta, orejas enormes, ojos torcidos y la sonrisa con dientes. */
    private static void goblin(final Group g, final double s, final Color c, final Color h) {
        for (int m = -1; m <= 1; m += 2) {
            fill(g, c, m * 0.14 * s, -0.14 * s, m * 0.50 * s, -0.30 * s, m * 0.38 * s, -0.04 * s, m * 0.17 * s, 0.12 * s);
            stroke(g, h, 0.025 * s, m * 0.25 * s, -0.08 * s, m * 0.40 * s, -0.20 * s);
        }
        curved(g, c, s, 0, -0.36, 0.20, -0.36, 0.27, -0.18, 0.23, 0.02, 0.20, 0.18, 0.10, 0.34, 0, 0.42,
                -0.10, 0.34, -0.20, 0.18, -0.23, 0.02, -0.27, -0.18, -0.20, -0.36, 0, -0.36);
        for (int m = -1; m <= 1; m += 2) {
            fill(g, h, m * 0.05 * s, -0.04 * s, m * 0.18 * s, -0.15 * s, m * 0.17 * s, -0.04 * s, m * 0.10 * s, 0.01 * s);
        }
        fill(g, h, 0, -0.02 * s, 0.05 * s, 0.10 * s, -0.05 * s, 0.10 * s);
        curved(g, h, s, -0.15, 0.14, -0.06, 0.19, 0.06, 0.19, 0.15, 0.14, 0.10, 0.30, -0.10, 0.30, -0.15, 0.14);
        for (int i = -1; i <= 1; i++) {
            final double x = i * 0.065;
            fill(g, c, (x - 0.025) * s, 0.16 * s, (x + 0.025) * s, 0.16 * s, x * s, 0.215 * s);
        }
    }

    /** Minotauro: los cuernos, el testuz, el hocico y su aro. */
    private static void bull(final Group g, final double s, final Color c, final Color h) {
        for (int m = -1; m <= 1; m += 2) {
            curved(g, c, s, m * 0.12, -0.26, m * 0.34, -0.28, m * 0.42, -0.34, m * 0.40, -0.48,
                    m * 0.54, -0.30, m * 0.46, -0.10, m * 0.16, -0.10, m * 0.14, -0.15, m * 0.12, -0.20, m * 0.12, -0.26);
            fill(g, c, m * 0.18 * s, -0.07 * s, m * 0.36 * s, -0.02 * s, m * 0.20 * s, 0.05 * s);
        }
        curved(g, c, s, 0, -0.30, 0.16, -0.30, 0.24, -0.20, 0.21, -0.04, 0.18, 0.10, 0.14, 0.16, 0.16, 0.26,
                0.16, 0.40, 0.08, 0.43, 0, 0.43, -0.08, 0.43, -0.16, 0.40, -0.16, 0.26,
                -0.14, 0.16, -0.18, 0.10, -0.21, -0.04, -0.24, -0.20, -0.16, -0.30, 0, -0.30);
        for (int m = -1; m <= 1; m += 2) {
            fill(g, h, m * 0.05 * s, 0.02 * s, m * 0.15 * s, -0.06 * s, m * 0.14 * s, 0.03 * s);
            dot(g, h, m * 0.075 * s, 0.28 * s, 0.03 * s);
        }
        final Circle ring = new Circle(0, 0.40 * s, 0.07 * s);
        ring.setFill(Color.TRANSPARENT);
        ring.setStroke(h);
        ring.setStrokeWidth(0.03 * s);
        g.getChildren().add(ring);
    }

    /** Dos espadas cruzadas. */
    private static void swords(final Group g, final double s, final Color c, final Color h) {
        for (int m = -1; m <= 1; m += 2) {
            final Group one = new Group();
            fill(one, c, -0.05 * s, 0.16 * s, -0.05 * s, -0.44 * s, 0, -0.54 * s, 0.05 * s, -0.44 * s, 0.05 * s, 0.16 * s);
            stroke(one, h, 0.018 * s, 0, -0.42 * s, 0, 0.12 * s);
            stroke(one, c, 0.07 * s, -0.15 * s, 0.19 * s, 0.15 * s, 0.19 * s);
            stroke(one, c, 0.06 * s, 0, 0.22 * s, 0, 0.38 * s);
            dot(one, c, 0, 0.44 * s, 0.055 * s);
            one.getTransforms().add(new javafx.scene.transform.Rotate(m * 40, 0, 0));
            g.getChildren().add(one);
        }
    }

    /** Tres zarpazos. */
    private static void claws(final Group g, final double s, final Color c) {
        for (int i = -1; i <= 1; i++) {
            final double x = i * 0.25;
            final double y = i == 0 ? 0 : 0.05;
            curved(g, c, s, x + 0.17, -0.44 + y, x + 0.15, -0.12 + y, x + 0.02, 0.22 + y, x - 0.17, 0.42 + y,
                    x - 0.10, 0.14 + y, x - 0.02, -0.16 + y, x + 0.17, -0.44 + y);
        }
    }

    /** La pisada de un dinosaurio: tres dedos con su garra y el talon. */
    private static void track(final Group g, final double s, final Color c) {
        for (int i = -1; i <= 1; i++) {
            final Group toe = new Group();
            curved(toe, c, s, 0, 0.10, -0.12, 0, -0.10, -0.22, -0.05, -0.34, -0.03, -0.40, -0.01, -0.46, 0, -0.52,
                    0.01, -0.46, 0.03, -0.40, 0.05, -0.34, 0.10, -0.22, 0.12, 0, 0, 0.10);
            toe.getTransforms().addAll(new javafx.scene.transform.Translate(i * 0.10 * s, 0.10 * s),
                    new javafx.scene.transform.Rotate(i * 38, 0, 0),
                    new javafx.scene.transform.Scale(i == 0 ? 1.08 : 0.92, i == 0 ? 1.08 : 0.92));
            g.getChildren().add(toe);
        }
        curved(g, c, s, 0, 0.14, 0.16, 0.14, 0.18, 0.28, 0.08, 0.42, 0.04, 0.47, -0.04, 0.47, -0.08, 0.42,
                -0.18, 0.28, -0.16, 0.14, 0, 0.14);
    }

    /** Fragmentado: la cresta en punta, los dos garfios y la cola. */
    private static void sliver(final Group g, final double s, final Color c, final Color h) {
        curved(g, c, s, -0.06, -0.10, -0.12, 0.10, 0.16, 0.16, 0.04, 0.34, 0.00, 0.40, -0.08, 0.42, -0.14, 0.50,
                0.06, 0.52, 0.20, 0.40, 0.18, 0.24, 0.16, 0.10, 0.06, 0.06, 0.08, -0.10);
        for (int m = -1; m <= 1; m += 2) {
            curved(g, c, s, m * 0.05, -0.10, m * 0.26, -0.20, m * 0.50, -0.06, m * 0.34, 0.26,
                    m * 0.36, 0.06, m * 0.24, -0.04, m * 0.05, 0.00);
        }
        curved(g, c, s, 0, -0.52, 0.10, -0.36, 0.20, -0.24, 0.15, -0.10, 0.10, 0.00, 0.04, 0.04, 0, 0.08,
                -0.04, 0.04, -0.10, 0.00, -0.15, -0.10, -0.20, -0.24, -0.10, -0.36, 0, -0.52);
        stroke(g, h, 0.028 * s, 0, -0.36 * s, 0, -0.06 * s);
        stroke(g, h, 0.022 * s, -0.07 * s, -0.22 * s, -0.04 * s, -0.04 * s);
        stroke(g, h, 0.022 * s, 0.07 * s, -0.22 * s, 0.04 * s, -0.04 * s);
    }

    /** Eldrazi: una cupula con un solo ojo y los tentaculos. */
    private static void kraken(final Group g, final double s, final Color c, final Color h) {
        for (int i = -2; i <= 2; i++) {
            final double x = i * 0.10;
            final double end = i * 0.19;
            final double side = i % 2 == 0 ? 0.10 : -0.10;
            final Path p = new Path();
            p.getElements().add(new MoveTo(x * s, 0));
            p.getElements().add(new CubicCurveTo((x + side) * s, 0.16 * s, (end - side) * s, 0.26 * s,
                    end * s, (i == 0 ? 0.48 : Math.abs(i) == 1 ? 0.44 : 0.34) * s));
            p.setFill(null);
            p.setStroke(c);
            p.setStrokeWidth(0.065 * s);
            g.getChildren().add(p);
        }
        curved(g, c, s, 0, -0.48, 0.22, -0.48, 0.34, -0.28, 0.30, 0.04, 0.16, 0.12, -0.16, 0.12, -0.30, 0.04,
                -0.34, -0.28, -0.22, -0.48, 0, -0.48);
        curved(g, h, s, -0.20, -0.16, -0.10, -0.32, 0.10, -0.32, 0.20, -0.16, 0.10, -0.02, -0.10, -0.02, -0.20, -0.16);
        dot(g, c, 0, -0.165 * s, 0.075 * s);
        stroke(g, h, 0.03 * s, 0, -0.21 * s, 0, -0.12 * s);
    }

    /**
     * El generico: un sigilo dentro de un aro.
     *
     * <p>Es el que le toca a una reliquia nueva que todavia no tiene silueta
     * propia. Digno a proposito: tiene que poder salir en el juego sin que
     * parezca que falta algo.
     */
    private static void sigil(final Group g, final double s, final Color c, final Color h) {
        final Circle o = new Circle(0, 0, 0.40 * s);
        o.setFill(Color.TRANSPARENT);
        o.setStroke(c);
        o.setStrokeWidth(0.07 * s);
        g.getChildren().add(o);
        fill(g, c, 0, -0.26 * s, 0.24 * s, 0.20 * s, -0.24 * s, 0.20 * s);
        dot(g, h, 0, 0.02 * s, 0.07 * s);
        final Rectangle spark = new Rectangle(-0.03 * s, -0.46 * s, 0.06 * s, 0.12 * s);
        spark.setFill(c);
        g.getChildren().add(spark);
    }
}
