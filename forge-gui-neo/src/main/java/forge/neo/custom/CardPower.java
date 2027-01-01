package forge.neo.custom;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import forge.neo.NeoLanguage;
import forge.neo.NeoText;

/**
 * <b>Un efecto de una carta creada por el jugador</b>: CUANDO pasa y QUE hace.
 *
 * <p>Es lo que evita tener que escribir el idioma de Forge a mano: cada pareja se
 * convierte en las lineas de guion que usan las cartas de verdad (las formas estan
 * copiadas de cartas que ya existen: Divination, Mulldrifter, Phyrexian Arena...).
 * {@code customcardcheck} monta y RESUELVE todas las parejas posibles.
 *
 * <p>Java puro, en el jar: lo comparte Android.
 */
public final class CardPower {

    /** Cuando pasa. */
    public enum When {
        /** Al resolverse: lo unico que tienen instantaneos y conjuros. */
        CAST(null),
        ENTERS("Mode$ ChangesZone | Origin$ Any | Destination$ Battlefield | ValidCard$ Card.Self"),
        DIES("Mode$ ChangesZone | Origin$ Battlefield | Destination$ Graveyard | ValidCard$ Card.Self"),
        /** Cuando deja la mesa por lo que sea: tambien exiliada o devuelta a la mano. */
        LEAVES("Mode$ ChangesZone | Origin$ Battlefield | Destination$ Any | ValidCard$ Card.Self"),
        ATTACKS("Mode$ Attacks | ValidCard$ Card.Self"),
        HITS("Mode$ DamageDone | ValidSource$ Card.Self | ValidTarget$ Player | CombatDamage$ True"),
        UPKEEP("Mode$ Phase | Phase$ Upkeep | ValidPlayer$ You | TriggerZones$ Battlefield"),
        END_STEP("Mode$ Phase | Phase$ End of Turn | ValidPlayer$ You | TriggerZones$ Battlefield"),
        YOU_CAST("Mode$ SpellCast | ValidCard$ Card | ValidActivatingPlayer$ You | TriggerZones$ Battlefield"),
        CREATURE_ENTERS("Mode$ ChangesZone | Origin$ Any | Destination$ Battlefield"
                + " | ValidCard$ Creature.Other+YouCtrl | TriggerZones$ Battlefield"),
        CREATURE_DIES("Mode$ ChangesZone | Origin$ Battlefield | Destination$ Graveyard"
                + " | ValidCard$ Creature.Other+YouCtrl | TriggerZones$ Battlefield"),
        /** Una habilidad que se paga: girarla, mana, o las dos cosas. */
        PAY(null),
        /** Mientras este en la mesa. */
        ALWAYS(null);

        final String trigger;

        When(final String trigger) {
            this.trigger = trigger;
        }

        /** Si es algo que hace una criatura en combate. */
        public boolean needsCreature() {
            return this == ATTACKS || this == HITS;
        }

        /** Si es un disparo, que es lo unico que puede ser "si quieres". */
        public boolean isTrigger() {
            return trigger != null;
        }

        public String label() {
            return NeoText.get("custom.when." + key());
        }

        String key() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    /** Que hace. La {@code N} es el numero que elige el jugador y {@code ARG}, la ficha o la habilidad. */
    public enum What {
        DRAW(true, "Draw | Defined$ You | NumCards$ N"),
        GAIN(true, "GainLife | Defined$ You | LifeAmount$ N"),
        LOSE(true, "LoseLife | Defined$ You | LifeAmount$ N"),
        OPP_LOSE(true, "LoseLife | Defined$ Player.Opponent | LifeAmount$ N"),
        DAMAGE_ANY(true, "DealDamage | ValidTgts$ Any | NumDmg$ N"),
        DAMAGE_CREATURE(true, "DealDamage | ValidTgts$ Creature | NumDmg$ N"),
        DAMAGE_OPPONENTS(true, "DealDamage | Defined$ Player.Opponent | NumDmg$ N"),
        DAMAGE_ALL(true, "DamageAll | NumDmg$ N | ValidCards$ Creature | ValidDescription$ each creature."),
        DESTROY_CREATURE(false, "Destroy | ValidTgts$ Creature"),
        DESTROY_ARTIFACT(false, "Destroy | ValidTgts$ Artifact,Enchantment"),
        DESTROY_NONLAND(false, "Destroy | ValidTgts$ Permanent.nonLand"),
        DESTROY_ALL(false, "DestroyAll | ValidCards$ Creature"),
        EXILE_CREATURE(false, "ChangeZone | ValidTgts$ Creature | Origin$ Battlefield | Destination$ Exile"),
        EXILE_NONLAND(false, "ChangeZone | ValidTgts$ Permanent.nonLand | Origin$ Battlefield | Destination$ Exile"),
        BOUNCE(false, "ChangeZone | ValidTgts$ Creature | Origin$ Battlefield | Destination$ Hand"),
        TOKEN(true, "Token | TokenAmount$ N | TokenScript$ ARG | TokenOwner$ You"),
        COUNTER_SELF(true, "PutCounter | Defined$ Self | CounterType$ P1P1 | CounterNum$ N"),
        COUNTER_TARGET(true, "PutCounter | ValidTgts$ Creature | CounterType$ P1P1 | CounterNum$ N"),
        PUMP_SELF(true, "Pump | Defined$ Self | NumAtt$ +N | NumDef$ +N"),
        PUMP_TARGET(true, "Pump | ValidTgts$ Creature | NumAtt$ +N | NumDef$ +N"),
        PUMP_YOURS(true, "PumpAll | ValidCards$ Creature.YouCtrl | NumAtt$ +N | NumDef$ +N"),
        WEAKEN(true, "Pump | ValidTgts$ Creature | NumAtt$ -N | NumDef$ -N | IsCurse$ True"),
        KEYWORD_TARGET(false, "Pump | ValidTgts$ Creature | KW$ ARG"),
        TAP_TARGET(false, "Tap | ValidTgts$ Creature"),
        DISCARD(true, "Discard | Defined$ Player.Opponent | NumCards$ N | Mode$ TgtChoose"),
        MILL(true, "Mill | Defined$ Player.Opponent | NumCards$ N"),
        SCRY(true, "Scry | ScryNum$ N"),
        SAC_OPPONENT(false, "Sacrifice | Defined$ Player.Opponent | SacValid$ Creature"),
        LAND(false, "ChangeZone | Origin$ Library | Destination$ Battlefield | ChangeType$ Land.Basic"
                + " | ChangeTypeDesc$ basic land | Tapped$ True | ChangeNum$ 1"),
        REGROW(false, "ChangeZone | Origin$ Graveyard | Destination$ Hand | ValidTgts$ Creature.YouCtrl"),
        REANIMATE(false, "ChangeZone | Origin$ Graveyard | Destination$ Battlefield | ValidTgts$ Creature.YouCtrl"),
        MANA(true, "Mana | Produced$ Any | Amount$ N"),
        COUNTER_SPELL(false, "Counter | TargetType$ Spell | ValidTgts$ Card"),
        EXTRA_TURN(false, "AddTurn | Defined$ You | NumTurns$ 1"),
        /** Las de "siempre", que van en una linea S: y no son una accion. */
        BUFF_YOURS(true, "Affected$ Creature.YouCtrl | AddPower$ N | AddToughness$ N"),
        BUFF_OTHERS(true, "Affected$ Creature.Other+YouCtrl | AddPower$ N | AddToughness$ N"),
        BUFF_KEYWORD(false, "Affected$ Creature.YouCtrl | AddKeyword$ ARG");

        public final boolean hasNumber;
        final String script;

        What(final boolean hasNumber, final String script) {
            this.hasNumber = hasNumber;
            this.script = script;
        }

        public boolean isStatic() {
            return this == BUFF_YOURS || this == BUFF_OTHERS || this == BUFF_KEYWORD;
        }

        /** Si hay que elegir una ficha. */
        public boolean needsToken() {
            return this == TOKEN;
        }

        /** Si hay que elegir una habilidad (volar, arrollar...). */
        public boolean needsKeyword() {
            return this == KEYWORD_TARGET || this == BUFF_KEYWORD;
        }

        /** Si habla de "esta carta", que solo tiene sentido en la mesa. */
        boolean aboutSelf() {
            return this == COUNTER_SELF || this == PUMP_SELF;
        }

        public String label() {
            return NeoText.get("custom.what." + key());
        }

        String key() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    /** Las fichas que se ofrecen: los guiones de Forge. */
    public static final List<String> TOKENS = List.of("w_1_1_soldier", "w_1_1_human", "w_1_1_cat",
            "w_1_1_spirit_flying", "w_4_4_angel_flying", "u_1_1_bird_flying", "u_1_1_merfolk", "b_1_1_rat",
            "b_2_2_zombie", "r_1_1_goblin", "r_1_1_elemental", "r_5_5_dragon_flying", "g_1_1_saproling",
            "g_1_1_elf_warrior", "g_2_2_wolf", "g_3_3_beast", "g_4_4_elemental", "c_1_1_a_thopter_flying",
            "c_a_treasure_sac", "c_a_clue_draw", "c_a_food_sac", "c_a_blood_draw");

    /** Las habilidades sencillas que se ofrecen, con el nombre que entiende Forge. */
    public static final List<String> KEYWORDS = List.of("Flying", "Trample", "Haste", "Vigilance", "Lifelink",
            "Deathtouch", "First Strike", "Double Strike", "Reach", "Menace", "Defender", "Hexproof",
            "Indestructible", "Flash", "Prowess", "Shroud", "Skulk", "Fear", "Intimidate", "Infect", "Wither",
            "Exalted", "Undying", "Persist", "Cascade", "Convoke", "Changeling");

    /** Tope del numero: mas no cabe en la carta ni hace falta. */
    public static final int MAX_NUMBER = 99;

    public final When when;
    public final What what;
    public final int number;
    /** La ficha o la habilidad, si la lleva. */
    public final String arg;
    /** El mana de una habilidad que se paga ({@code 2 R}), vacio si no cuesta. */
    public final String mana;
    /** Si esa habilidad tambien la gira. */
    public final boolean tap;
    /** Si se puede decir que no ("puedes..."). Solo en los disparos. */
    public final boolean may;

    public CardPower(final When when, final What what, final int number, final String arg, final String mana,
                     final boolean tap) {
        this(when, what, number, arg, mana, tap, false);
    }

    public CardPower(final When when, final What what, final int number, final String arg, final String mana,
                     final boolean tap, final boolean may) {
        this.when = when;
        this.what = what;
        this.number = Math.max(1, Math.min(MAX_NUMBER, number));
        this.arg = arg == null ? "" : arg;
        this.mana = mana == null ? "" : mana.trim();
        this.tap = tap;
        this.may = may && when.isTrigger();
    }

    /** Lo que se puede elegir de "que hace" con ese "cuando". */
    public static List<What> whatFor(final When when) {
        final List<What> out = new ArrayList<>();
        for (final What w : What.values()) {
            final boolean ok;
            if (when == When.ALWAYS) {
                ok = w.isStatic();
            } else if (w.isStatic()) {
                ok = false;
            } else if (w == What.MANA) {
                // Con objetivo o en un disparo seria mana que se pierde sin poder usarlo.
                ok = when == When.PAY || when == When.CAST;
            } else if (w == What.COUNTER_SPELL) {
                ok = when == When.CAST || when == When.PAY;
            } else if (w.aboutSelf()) {
                // Al morir o al resolverse ya no esta en la mesa.
                ok = when != When.CAST && when != When.DIES && when != When.LEAVES;
            } else {
                ok = true;
            }
            if (ok) {
                out.add(w);
            }
        }
        return out;
    }

    /** Lo que se puede elegir de "cuando" en ese tipo de carta. */
    public static List<When> whenFor(final boolean spell, final boolean creature) {
        final List<When> out = new ArrayList<>();
        for (final When w : When.values()) {
            if (spell ? w == When.CAST : w != When.CAST && (creature || !w.needsCreature())) {
                out.add(w);
            }
        }
        return out;
    }

    /** La accion, sin el prefijo {@code SP$}/{@code AB$}/{@code DB$}. */
    String action() {
        return what.script.replace("ARG", arg).replaceAll("(?<=[$ +\\-])N(?= |$)", String.valueOf(number));
    }

    /** El coste de una habilidad que se paga, como lo escribe Forge. */
    String cost() {
        final String c = (mana + (tap ? " T" : "")).trim();
        return c.isEmpty() ? "0" : c;
    }

    // ------------------------------------------------------------- texto

    /** "roba dos cartas", sin mayuscula ni punto. */
    public String doText() {
        final String k = "custom.do." + what.key();
        final String one = number == 1 && what.hasNumber ? NeoText.own(k + ".one") : null;
        final String who = what.needsToken() ? tokenName(arg) : what.needsKeyword() ? keywordInside(arg) : "";
        return one != null ? one.replace("{0}", "1").replace("{1}", who) : NeoText.get(k, number, who);
    }

    /** La frase entera, como se lee en la carta. */
    public String text() {
        final String end = NeoText.get("custom.end");
        switch (when) {
            case CAST:
            case ALWAYS:
                return capital(doText()) + end;
            case PAY:
                return costText() + ": " + capital(doText()) + end;
            default:
                return NeoText.get("custom.sentence", NeoText.get("custom.when." + when.key() + ".text"), doText()) + end
                        + (may ? " " + NeoText.get("custom.may.text") : "");
        }
    }

    private String costText() {
        final StringBuilder sb = new StringBuilder();
        for (final String s : cost().split(" ")) {
            if (s.equals("T") && sb.length() > 0) {
                sb.append(", ");
            }
            sb.append('{').append(s).append('}');
        }
        return sb.toString();
    }

    /** Una habilidad en medio de la frase: en minuscula, menos en aleman y en ruso, que las llevan con mayuscula. */
    static String keywordInside(final String keyword) {
        final String language = NeoLanguage.current();
        return language.startsWith("de") || language.startsWith("ru") ? keywordName(keyword)
                : keywordName(keyword).toLowerCase(Locale.ROOT);
    }

    /** El nombre de una ficha del menu ({@code custom.token.*}). */
    public static String tokenName(final String script) {
        return NeoText.get("custom.token." + script);
    }

    /** El nombre de una habilidad en el idioma del jugador; si el motor no lo da, el suyo. */
    public static String keywordName(final String keyword) {
        final String key = "custom.kw." + keyword.toLowerCase(Locale.ROOT).replace(' ', '_');
        final String own = NeoText.get(key);
        return own.equals(key) ? keyword : own;
    }

    static String capital(final String s) {
        return s.isEmpty() ? s : s.substring(0, 1).toUpperCase(Locale.ROOT) + s.substring(1);
    }

    // ------------------------------------------------------------- guardar

    String encode() {
        return when + "|" + what + "|" + number + "|" + arg + "|" + mana + "|" + tap + (may ? "|true" : "");
    }

    /** Lo que escribio {@link #encode}, o null si no se entiende (una version mas nueva, un fichero tocado). */
    static CardPower decode(final String s) {
        try {
            final String[] p = s.split("\\|", -1);
            final CardPower out = new CardPower(When.valueOf(p[0]), What.valueOf(p[1]), Integer.parseInt(p[2]),
                    p[3], p[4], Boolean.parseBoolean(p[5]), p.length > 6 && Boolean.parseBoolean(p[6]));
            return (!out.what.needsToken() || TOKENS.contains(out.arg))
                    && (!out.what.needsKeyword() || KEYWORDS.contains(out.arg)) ? out : null;
        } catch (final RuntimeException e) {
            return null;
        }
    }
}
