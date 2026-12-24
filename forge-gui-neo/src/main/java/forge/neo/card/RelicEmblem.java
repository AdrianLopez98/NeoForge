package forge.neo.card;

import java.util.Locale;
import java.util.LinkedHashMap;
import java.util.Map;

import forge.neo.ascent.AscentRelic;
import forge.neo.fx.Emblems;
import forge.neo.fx.Emblems.Accent;
import forge.neo.fx.Relief;
import forge.neo.horde.HordeFace;
import forge.neo.rogue.RogueEmblems;
import forge.neo.ui.ReliefImages;
import javafx.scene.Group;

/**
 * <b>Que lleva pintado cada reliquia</b>, y tambien las cartas de la Horda y las
 * de Rogue Commander: que objeto y con que acento. El dibujo en si vive en
 * {@link Emblems}, que es Java puro.
 *
 * <h2>Por que dibujado</h2>
 *
 * <p>Una reliquia es una carta <b>nuestra</b>: no existe en Magic, asi que
 * Scryfall no tiene arte que bajar y nunca lo va a tener. Hasta el 03-09-2026
 * salia como un rectangulo oscuro con el nombre arriba; despues, como una
 * silueta de una sola tinta; y desde el 22-12-2026, como un objeto con su metal,
 * sus gemas y su luz ({@link Relief}, el estandar de dibujo). Sigue siendo
 * codigo: <b>escala a cualquier resolucion y no anyade un byte a la descarga</b>.
 *
 * <h2>Se reconoce por la SILUETA</h2>
 *
 * <p>Principio 3 del las notas de diseño: <i>el estado se ve, no se lee</i>. Llevas hasta
 * ocho reliquias en la barra del mapa, a 20 px: lo que las distingue de un
 * vistazo es el contorno. El color del metal dice la rareza (acero, azul, oro,
 * violeta).
 *
 * <h2>El motivo NO se deduce del efecto, sino del NOMBRE</h2>
 *
 * <p>El jugador conoce la reliquia por su nombre — es lo que pone la pastilla del
 * mapa — y una <i>Copper Ring</i> que se dibuja como una gema no se reconoce. Asi
 * que la tabla va por {@code id} de reliquia, y una reliquia nueva sin entrada
 * cae en {@link Motif#SIGIL}, que es un emblema generico digno: <b>anyadir una
 * reliquia no puede reventar el dibujo</b>.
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
        // Las de la Horda (20-12-2026), una por horda. Ver forge.neo.horde.HordeFace.
        GOBLIN, BULL, SWORDS, CLAWS, TRACK, SLIVER, KRAKEN,
        // Las del 22-12-2026, al redibujarlas todas: con mas objetos, cada
        // reliquia lleva el suyo (una llave, una campana, un farol de pastor)
        // en vez de compartir silueta con otra de su rareza.
        KEY, QUILL, LAUREL, MIRROR, LENS, WHETSTONE, STANDARD, TORCH, CENSER, SHELL,
        URN, FLINT, PAULDRON, CROOK, BUCKLER, SIGNUM, MOUND, CANDLE, BELL, RATTLE,
        ZOMBIE, PHYREXIAN, PEAK, AMULET, CUP, SUNSHIELD, TARGET
    }

    /**
     * Que silueta le toca a cada reliquia.
     *
     * <p>Por {@code id} y no por nombre de carta: el id es la clave que no
     * cambia nunca (una run guardada busca por ahi), el nombre podria
     * reescribirse.
     */
    private static final Map<String, Motif> MOTIFS = new LinkedHashMap<>();
    /** De que va cada una: cambia la gema, la tela y la luz. Sin acento, los de su rareza. */
    private static final Map<String, Accent> ACCENTS = new LinkedHashMap<>();

    private static void put(final String relicId, final Motif motif) {
        MOTIFS.put(relicId, motif);
    }

    private static void put(final String relicId, final Motif motif, final Accent accent) {
        MOTIFS.put(relicId, motif);
        ACCENTS.put(relicId, accent);
    }

    static {
        put("crown_of_ascent", Motif.CROWN);
        put("crown_of_the_eternal", Motif.CROWN);
        put("phoenix_heart", Motif.HEART, Accent.FIRE);
        put("font_of_souls", Motif.FONT, Accent.ICE);
        put("hourglass_of_kings", Motif.HOURGLASS);
        put("titans_grasp", Motif.GAUNTLET);
        put("ascendant_geode", Motif.GEM, Accent.ARCANE);
        put("wellspring_stone", Motif.GEM, Accent.ICE);
        put("banner_of_legions", Motif.BANNER);
        put("warlords_standard", Motif.STANDARD, Accent.BLOOD);
        put("sharpened_fang", Motif.FANG, Accent.BLOOD);
        put("pilgrims_chalice", Motif.CHALICE);
        put("chalice_of_ages", Motif.CHALICE);
        put("copper_ring", Motif.RING);
        put("swiftfoot_anklet", Motif.BOOT);
        put("lucky_coin", Motif.COIN);
        put("scouts_map", Motif.MAP);
        put("wanderers_compass", Motif.COMPASS);
        put("aegis_eternal", Motif.SHIELD, Accent.LIGHT);
        put("pilgrims_ward", Motif.SHIELD);
        put("sunlit_aegis", Motif.SUNSHIELD, Accent.LIGHT);
        put("serpent_coil", Motif.COIL, Accent.NATURE);
        put("berserkers_mask", Motif.MASK, Accent.BLOOD);
        put("the_infinite_tome", Motif.BOOK);
        put("chronicle_page", Motif.SCROLL);
        put("wings_of_the_ascended", Motif.WINGS, Accent.LIGHT);
        put("windrider_cloak", Motif.CLOAK, Accent.ICE);
        put("ember_totem", Motif.TOTEM, Accent.FIRE);
        put("oracle_lens", Motif.EYE);
        put("smiths_blessing", Motif.ANVIL, Accent.FIRE);
        put("whetstone_sigil", Motif.WHETSTONE);
        put("stoneheart_idol", Motif.IDOL);
        put("warden_seal", Motif.SEAL);
        put("heart_of_the_mountain", Motif.PEAK, Accent.FIRE);
        put("hunters_charm", Motif.ARROW, Accent.NATURE);
        // ---- las de color (22-09-2026) ----
        //
        // Lo que NO se puede repetir es silueta + rareza, que es lo unico
        // indistinguible en la barra del mapa — ya paso con Font of Souls /
        // Chalice of Ages. Lo vigila ahora AscentCheck.siluetasDistinguibles(),
        // asi que anyadir la numero 55 ya no depende de acordarse.
        put("recruiters_pennant", Motif.BANNER, Accent.LIGHT);
        put("chalice_of_welcome", Motif.CUP, Accent.LIGHT);
        put("reliquary_of_dawn", Motif.SUN, Accent.LIGHT);
        put("muster_horn", Motif.HORN, Accent.LIGHT);
        put("ledger_of_mercies", Motif.BOOK, Accent.LIGHT);
        put("heralds_laurel", Motif.LAUREL, Accent.LIGHT);
        put("bulwark_pauldron", Motif.PAULDRON);
        put("shepherds_lantern", Motif.CROOK, Accent.LIGHT);
        put("seraphs_accord", Motif.WINGS, Accent.LIGHT);
        put("gravebound_censer", Motif.CENSER, Accent.ARCANE);
        put("standard_of_kin", Motif.SIGNUM, Accent.LIGHT);

        put("gravecallers_tithe", Motif.HEART, Accent.DEATH);
        put("rotting_hourglass", Motif.HOURGLASS, Accent.DEATH);
        put("charnel_mound", Motif.MOUND, Accent.DEATH);
        put("whispering_debt", Motif.COIN, Accent.DEATH);
        put("midnight_offering", Motif.CANDLE, Accent.ARCANE);
        put("widows_toll", Motif.BELL, Accent.ARCANE);
        put("tyrants_mirror", Motif.MIRROR, Accent.DEATH);
        put("coffers_key", Motif.KEY);

        // ---- azules, rojas y verdes (23-09-2026) ----
        //
        // Con 81 reliquias y 31 siluetas no quedaba forma tematica libre
        // para todas, asi que aqui se hizo AL REVES: el nombre sale de la
        // silueta que quedaba libre en su rareza (Unbroken Seal, Swindler's
        // Mask, Behemoth Bestiary). El jugador reconoce la reliquia por el
        // nombre, y una 'Satchel' pintada como corona no se reconoce.
        put("scholars_quill", Motif.QUILL, Accent.ICE);
        put("hoarders_crown", Motif.CROWN, Accent.ICE);
        put("denial_codex", Motif.BOOK, Accent.ICE);
        put("frostbound_heart", Motif.HEART, Accent.ICE);
        put("echoing_cadence", Motif.HOURGLASS, Accent.ICE);
        put("mindwell_charm", Motif.AMULET, Accent.ICE);
        put("tidal_compass", Motif.COMPASS, Accent.ICE);
        put("mirrorwake_shield", Motif.SHIELD, Accent.ICE);
        put("swindlers_mask", Motif.MASK, Accent.ARCANE);
        put("rummagers_torch", Motif.TORCH, Accent.FIRE);
        put("vanguards_gauntlet", Motif.GAUNTLET, Accent.BLOOD);
        put("forgefathers_anvil", Motif.ANVIL, Accent.FIRE);
        put("kindling_blade", Motif.BLADE, Accent.FIRE);
        put("taunting_banner", Motif.TARGET, Accent.BLOOD);
        put("smoldering_vein", Motif.FLAME, Accent.FIRE);
        put("relentless_totem", Motif.TOTEM, Accent.BLOOD);
        put("scrappers_anvil", Motif.ANVIL, Accent.FIRE);
        put("rootsong_horn", Motif.HORN, Accent.NATURE);
        put("canopy_mantle", Motif.CLOAK, Accent.NATURE);
        put("unbroken_seal", Motif.SEAL, Accent.NATURE);
        put("stampede_idol", Motif.IDOL, Accent.NATURE);
        put("pathfinders_map", Motif.MAP, Accent.NATURE);
        put("wildwood_compass", Motif.COMPASS, Accent.NATURE);
        put("thornveil_cloak", Motif.CLOAK, Accent.NATURE);
        put("predators_fang", Motif.FANG, Accent.NATURE);
        put("earthwaker_ring", Motif.RING, Accent.NATURE);
        put("behemoth_bestiary", Motif.BOOK, Accent.NATURE);

        // ---- el lote del 05-11-2026 ----
        put("kindlers_flint", Motif.FLINT, Accent.FIRE);
        put("bone_rattle", Motif.RATTLE, Accent.DEATH);
        put("skyreef_shell", Motif.SHELL, Accent.ICE);
        put("tinkers_gear", Motif.GEAR);
        put("rusted_buckler", Motif.BUCKLER);
        put("cracked_lens", Motif.LENS);
        put("firebrand_urn", Motif.URN, Accent.FIRE);
        put("gamblers_die", Motif.DIE, Accent.BLOOD);
        put("ghouls_lantern", Motif.LANTERN, Accent.DEATH);
        put("mossgrown_sigil", Motif.SIGIL, Accent.NATURE);
        put("shattering_ward", Motif.WARD);
        put("gilded_gear", Motif.GEAR, Accent.GILDED);
        put("patient_shell", Motif.SHELL, Accent.NATURE);
        put("hungering_skull", Motif.SKULL, Accent.BLOOD);
        put("glass_wings", Motif.WINGS, Accent.ICE);
        put("bloodsworn_blade", Motif.BLADE, Accent.BLOOD);

        // El "segundo aliento" del jefe del acto 3 (Ascension 10). No es un
        // premio y no esta en el catalogo, pero SE VE: entra en la zona de
        // mando del jefe y ahi la mesa la pinta como cualquier otra carta.
        put("cornered_fury", Motif.CLAWS, Accent.BLOOD);
        put("tyrants_last_stand", Motif.SWORDS, Accent.BLOOD);
    }

    /** La silueta de esa reliquia. Nunca {@code null}: lo que no este, sale como {@link Motif#SIGIL}. */
    public static Motif motifOf(final String relicId) {
        final Motif m = relicId == null ? null : MOTIFS.get(relicId);
        return m == null ? Motif.SIGIL : m;
    }

    // ==================================================================
    //  El dibujo
    // ==================================================================

    /** El de esa reliquia, listo para colocar por su centro. */
    public static Group of(final AscentRelic relic, final double size) {
        final String id = relic == null ? null : relic.getId();
        return ReliefImages.centred("relic:" + id, size, px -> bake(relic, px));
    }

    /** El de esa carta de Rogue Commander. */
    public static Group of(final RogueEmblems.Emblem e, final double size) {
        return ReliefImages.centred("rogue:" + e.key(), size, px -> bake(e, px));
    }

    /** El de esa carta de la Horda. */
    public static Group of(final HordeFace face, final double size) {
        return ReliefImages.centred("horde:" + face.id, size, px -> bake(face, px));
    }

    // Sin JavaFX: los usa tambien la exportacion a Android.

    public static Relief.Baked bake(final AscentRelic relic, final int px) {
        final String id = relic == null ? null : relic.getId();
        final String rarity = relic == null || relic.getRarity() == null ? "COMMON" : relic.getRarity().name();
        return paint(motifOf(id).name(), Emblems.style(rarity, id == null ? null : ACCENTS.get(id)), px);
    }

    public static Relief.Baked bake(final RogueEmblems.Emblem e, final int px) {
        return paint(e.motif, Emblems.style(e.tone.name(), null), px);
    }

    public static Relief.Baked bake(final HordeFace face, final int px) {
        return paint(face.motif.toUpperCase(Locale.ROOT), Emblems.horde(Integer.parseInt(face.frame.substring(1), 16)), px);
    }

    /** Un dibujo por motivo, para el comprobador. */
    public static Map<String, Relief> drawings() {
        final Map<String, Relief> out = new java.util.TreeMap<>();
        for (final Motif m : Motif.values()) {
            out.put(m.name(), Emblems.draw(m.name(), Emblems.style("RARE", null)));
        }
        for (final RogueEmblems.Emblem e : RogueEmblems.all()) {
            out.put("rogue " + e.motif, Emblems.draw(e.motif, Emblems.style(e.tone.name(), null)));
        }
        for (final HordeFace f : HordeFace.all()) {
            out.put("horda " + f.motif, Emblems.draw(f.motif.toUpperCase(Locale.ROOT), Emblems.horde(0xC46A3A)));
        }
        return out;
    }

    private static Relief.Baked paint(final String motif, final Emblems.Style style, final int px) {
        return Emblems.draw(motif, style).bake(px, style.halo());
    }
}
