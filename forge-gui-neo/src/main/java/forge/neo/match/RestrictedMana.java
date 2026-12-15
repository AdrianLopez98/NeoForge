package forge.neo.match;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import forge.card.CardRules;
import forge.game.Game;
import forge.game.card.Card;
import forge.game.mana.Mana;
import forge.game.player.Player;
import forge.game.player.PlayerView;
import forge.gamemodes.match.AbstractGuiGame;
import forge.util.CardTranslation;

/**
 * <b>El maná de la reserva que solo vale para algunas cosas</b> (08-12-2026,
 * jugador: <i>"When using Shang-Chi, Master of Kung Fu, there's no way to
 * differentiate that the mana can only be used for creature activated
 * abilities. It groups everything into the same color"</i>; y Karolina Dean,
 * Runaway).
 *
 * <p>{@code PlayerView.getMana(color)} da solo cuántos hay de cada color: el
 * {G}{G} de Shang-Chi y el {G} de un Bosque salen como un pip de 3. Quien sabe
 * qué maná está restringido es cada {@link Mana} de la reserva
 * ({@code isRestricted}), y eso no lo publica ninguna vista.
 *
 * <p>Se lee desde la interfaz, en cada refresco de la barra, como
 * {@link SpellsThisTurn}: <b>solo getters de campo</b> ({@code isRestricted},
 * {@code getSourceCard}, {@code getColor}, el nombre y las reglas de la
 * carta). Nada que reciba una {@code SpellAbility} ni que acabe en
 * {@code checkStaticAbilities} ({@code meetsManaRestrictions}, {@code canPlay}):
 * eso es lo que rompió la 1.0.61 (ver {@link EngineThread}). Y no puede ir en
 * la prioridad ({@code SafeActions.Guarded}): el maná de Shang-Chi aparece a
 * mitad de un pago, sin prioridad nueva. La reserva se copia de golpe y si el
 * motor la toca justo entonces sale la {@code RuntimeException}: se devuelve
 * vacío y la barra pinta los pips de siempre hasta el siguiente refresco.
 *
 * <p>Sin partida en este proceso (invitado en red, repetición) también sale
 * vacío: los pips de siempre, sin marca.
 *
 * <p>No traduce los códigos de restricción ({@code Activated.Creature},
 * {@code CantCastSpellFromHand}, {@code nonSpell}...: hay muchos y saldrían
 * once idiomas por cada uno): enseña la frase de la propia carta que lo dice,
 * que ya viene traducida. Sin JavaFX, para que Android la pueda usar.
 */
public final class RestrictedMana {

    private RestrictedMana() {
    }

    /** {@code amount} de color {@code colour} restringido, de la carta {@code card}. */
    public record Source(byte colour, int amount, String card, String line) {
    }

    /**
     * El maná restringido de la reserva de {@code p}, por color (codificación
     * de {@code ManaAtom}, la de la reserva). Vacío si no hay o no se sabe.
     * Nunca lanza.
     */
    public static Map<Byte, List<Source>> of(final AbstractGuiGame ui, final PlayerView p) {
        if (ui == null || p == null) {
            return Collections.emptyMap();
        }
        try {
            final Game game = SpellsThisTurn.gameOf(ui);
            final Player who = game == null ? null : game.getPlayer(p);
            if (who == null) {
                return Collections.emptyMap();
            }
            final List<Mana> pool = new ArrayList<>();
            for (final Mana m : who.getManaPool()) {
                pool.add(m);
            }
            // Color -> (carta -> cuantos), en el orden en que llegaron.
            final Map<Byte, Map<String, int[]>> count = new LinkedHashMap<>();
            final Map<String, String> lines = new LinkedHashMap<>();
            for (final Mana m : pool) {
                if (m == null || !m.isRestricted()) {
                    continue;
                }
                final Card src = m.getSourceCard();
                final String name = src == null ? "?" : src.getName();
                count.computeIfAbsent(m.getColor(), k -> new LinkedHashMap<>())
                        .computeIfAbsent(name, k -> new int[1])[0]++;
                if (!lines.containsKey(name)) {
                    lines.put(name, src == null ? "" : manaLine(name, src.getRules()));
                }
            }
            if (count.isEmpty()) {
                return Collections.emptyMap();
            }
            final Map<Byte, List<Source>> out = new LinkedHashMap<>();
            for (final Map.Entry<Byte, Map<String, int[]>> e : count.entrySet()) {
                final List<Source> list = new ArrayList<>();
                for (final Map.Entry<String, int[]> s : e.getValue().entrySet()) {
                    list.add(new Source(e.getKey(), s.getValue()[0],
                            translatedName(s.getKey()), lines.getOrDefault(s.getKey(), "")));
                }
                out.put(e.getKey(), list);
            }
            return out;
        } catch (final RuntimeException e) {
            // ConcurrentModification si el motor toca la reserva justo ahora:
            // el siguiente refresco lo arregla.
            return Collections.emptyMap();
        }
    }

    /** Cuántos de {@code colour} están restringidos, como mucho {@code total}. */
    public static int restricted(final Map<Byte, List<Source>> map, final byte colour, final int total) {
        final List<Source> list = map == null ? null : map.get(colour);
        int n = 0;
        if (list != null) {
            for (final Source s : list) {
                n += s.amount();
            }
        }
        // Las dos lecturas (la vista y la reserva) pueden ir un refresco
        // desfasadas: nunca mas restringido que lo que se ve.
        return Math.max(0, Math.min(n, total));
    }

    /**
     * La explicación de un color de la reserva, la misma en las dos interfaces
     * (el globo del escritorio y la pulsación larga de Android): cuánto está
     * restringido y, de cada carta, cuánto y su frase. Vacía si no hay nada.
     */
    public static String describe(final Map<Byte, List<Source>> map, final byte colour, final int amount) {
        final int locked = restricted(map, colour, amount);
        if (locked <= 0) {
            return "";
        }
        final StringBuilder tip = new StringBuilder(locked >= amount
                ? forge.neo.NeoText.get("bar.mana.restricted.all")
                : forge.neo.NeoText.get("bar.mana.restricted", locked, amount));
        for (final Source s : map.get(colour)) {
            tip.append("\n\n").append(forge.neo.NeoText.get("bar.mana.restricted.from", s.amount(), s.card()));
            if (!s.line().isEmpty()) {
                tip.append('\n').append(s.line());
            }
        }
        return tip.toString();
    }

    private static String translatedName(final String name) {
        try {
            final String t = CardTranslation.getTranslatedName(name);
            return t == null || t.isBlank() ? name : t;
        } catch (final RuntimeException e) {
            return name;
        }
    }

    /**
     * La línea del texto de la carta que dice para qué vale su maná, en el
     * idioma del jugador si la traducción tiene las mismas líneas. Se busca en
     * inglés ("this mana": <i>"Spend this mana only..."</i>, <i>"This mana
     * can't be spent..."</i>); si no aparece, la línea que añade maná.
     */
    static String manaLine(final String name, final CardRules rules) {
        if (rules == null) {
            return "";
        }
        final String oracle = rules.getOracleText();
        if (oracle == null || oracle.isBlank()) {
            return "";
        }
        final String[] en = splitLines(oracle);
        int at = find(en, "this mana");
        if (at < 0) {
            at = find(en, "add ");
        }
        if (at < 0) {
            return "";
        }
        try {
            final String translated = CardTranslation.getTranslatedOracle(name);
            if (translated != null && !translated.isBlank()) {
                final String[] tr = splitLines(translated);
                if (tr.length == en.length) {
                    return tr[at].trim();
                }
            }
        } catch (final RuntimeException ignored) {
            // sin traduccion: la inglesa
        }
        return en[at].trim();
    }

    private static String[] splitLines(final String text) {
        // El oracle de las reglas trae saltos de verdad; el de las
        // traducciones, "\r\n\r\n" (CardTranslation cambia asi cada "\n"
        // escrito del fichero). Sin las lineas vacias, las dos casan.
        final List<String> out = new ArrayList<>();
        for (final String line : text.replace("\\n", "\n").replace("\r", "").split("\n")) {
            if (!line.isBlank()) {
                out.add(line);
            }
        }
        return out.toArray(new String[0]);
    }

    private static int find(final String[] lines, final String needle) {
        for (int i = 0; i < lines.length; i++) {
            if (lines[i].toLowerCase(Locale.ROOT).contains(needle)) {
                return i;
            }
        }
        return -1;
    }
}
