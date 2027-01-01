package forge.neo.custom;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * <b>Una carta creada por el jugador</b>, tal y como esta en su fichero.
 *
 * <p>El fichero es un guion de carta de Forge normal y corriente, asi que se puede
 * mandar a un amigo y tambien valdria en Forge. Lo que se eligio con los botones va
 * delante, en comentarios ({@code # neo:}) que el lector de Forge se salta.
 *
 * <p>Hay dos formas de escribirla: con botones (nombre, coste, tipo y
 * {@link CardPower}) o a mano ({@link #advanced}). Si alguien toca el fichero por
 * fuera, su huella deja de coincidir y se trata como escrita a mano: nunca se le
 * pisa lo que haya puesto.
 *
 * <p>Java puro, en el jar: lo comparte Android.
 */
public final class CustomCard {

    /** Los tipos que se eligen con botones. */
    public static final List<String> KINDS =
            List.of("Creature", "Instant", "Sorcery", "Artifact", "Enchantment", "Land");

    private static final String MARK = "# neo:";

    public String name = "";
    /** Como lo escribe Forge: {@code 2 W W}. */
    public String cost = "";
    public String kind = "Creature";
    /** Artefacto criatura. */
    public boolean artifact;
    public boolean legendary;
    /** Los subtipos, separados por espacios. */
    public String subtypes = "";
    public String power = "2";
    public String toughness = "2";
    public final List<String> keywords = new ArrayList<>();
    public final List<CardPower> powers = new ArrayList<>();
    /** Si la foto que puso el jugador es ya la carta entera, con su marco y su texto. */
    public boolean wholePicture;
    /** Que trozo de la foto se ve ({@link CardPicture}): por donde se corta lo que sobra y cuanto se acerca. */
    public double pictureX = CardPicture.MIDDLE;
    public double pictureY = CardPicture.HIGH;
    public double pictureZoom = 1;
    /** Su marco ({@link CardFrame}); vacio, el de siempre. */
    public String frame = CardFrame.STANDARD;
    /** El hueco de la foto en el marco que ha cargado el jugador, o null. */
    double[] frameHole;
    /** El guion entero, si esta escrita a mano; null si va con botones. */
    public String advanced;

    public CustomCard copy() {
        return parse(toFile());
    }

    public boolean isSpell() {
        return kind.equals("Instant") || kind.equals("Sorcery");
    }

    public boolean isCreature() {
        return kind.equals("Creature");
    }

    /** El guion que lee el motor. */
    public List<String> script() {
        if (advanced != null) {
            final List<String> out = new ArrayList<>();
            for (final String line : advanced.split("\\R")) {
                if (!line.isBlank() && !line.startsWith("#")) {
                    out.add(line.strip());
                }
            }
            // CARDNAME en el texto que se lee: el motor solo lo cambia en las habilidades.
            final String n = value(out, "Name");
            if (n != null && !n.isEmpty()) {
                out.replaceAll(l -> l.startsWith("Oracle:") ? l.replace("CARDNAME", n) : l);
            }
            return out;
        }
        final List<String> out = new ArrayList<>();
        out.add("Name:" + name.trim());
        out.add("ManaCost:" + (kind.equals("Land") || cost.isBlank() ? "no cost" : cost.trim()));
        out.add("Types:" + types());
        if (isCreature()) {
            out.add("PT:" + power.trim() + "/" + toughness.trim());
        }
        if (!isSpell()) {
            for (final String k : keywords) {
                out.add("K:" + k);
            }
        }
        final List<CardPower> cast = new ArrayList<>();
        int n = 0;
        for (final CardPower p : powers) {
            n++;
            switch (p.when) {
                case CAST:
                    cast.add(p);
                    break;
                case PAY:
                    out.add("A:AB$ " + withCost(p) + " | SpellDescription$ " + safe(CardPower.capital(p.doText())
                            + forge.neo.NeoText.get("custom.end")));
                    break;
                case ALWAYS:
                    out.add("S:Mode$ Continuous | " + p.action() + " | Description$ " + safe(p.text()));
                    break;
                default:
                    out.add("T:" + p.when.trigger + (p.may ? " | OptionalDecider$ You" : "")
                            + " | Execute$ NeoDo" + n + " | TriggerDescription$ " + safe(p.text()));
                    out.add("SVar:NeoDo" + n + ":DB$ " + p.action());
            }
        }
        // Los efectos de un conjuro van EN CADENA, uno detras de otro: dos lineas
        // A:SP$ serian dos formas distintas de lanzarlo.
        for (int i = 0; i < cast.size(); i++) {
            final CardPower p = cast.get(i);
            out.add((i == 0 ? "A:SP$ " : "SVar:NeoThen" + i + ":DB$ ") + p.action()
                    + (i + 1 < cast.size() ? " | SubAbility$ NeoThen" + (i + 1) : "")
                    + " | SpellDescription$ " + safe(p.text()));
        }
        out.add("Oracle:" + safe(String.join("\\n", rulesText())));
        return out;
    }

    private static String withCost(final CardPower p) {
        final String action = p.action();
        final int cut = action.indexOf(" | ");
        return cut < 0 ? action + " | Cost$ " + p.cost()
                : action.substring(0, cut) + " | Cost$ " + p.cost() + action.substring(cut);
    }

    /** Una barra partiria la linea del guion en dos. */
    private static String safe(final String s) {
        return s.replace('|', '/');
    }

    public String types() {
        final StringBuilder sb = new StringBuilder();
        if (legendary) {
            sb.append("Legendary ");
        }
        if (artifact && isCreature()) {
            sb.append("Artifact ");
        }
        sb.append(kind);
        if (!subtypes.isBlank()) {
            sb.append(' ').append(subtypes.trim().replaceAll("\\s+", " "));
        }
        return sb.toString();
    }

    /** Lo que se lee en la carta, un parrafo por linea. */
    public List<String> rulesText() {
        final List<String> out = new ArrayList<>();
        if (advanced != null) {
            final String oracle = value(script(), "Oracle");
            if (oracle != null && !oracle.isBlank()) {
                // Sin nombre todavia: "~", como se escribe en Magic.
                out.addAll(Arrays.asList(oracle.replace("CARDNAME", "~").split("\\\\n")));
            }
            return out;
        }
        if (!keywords.isEmpty() && !isSpell()) {
            final List<String> names = new ArrayList<>();
            for (final String k : keywords) {
                names.add(names.isEmpty() ? CardPower.keywordName(k) : CardPower.keywordInside(k));
            }
            out.add(String.join(", ", names));
        }
        for (final CardPower p : powers) {
            out.add(p.text());
        }
        return out;
    }

    /** El valor de una linea {@code Clave:valor} del guion, o null. */
    static String value(final List<String> script, final String key) {
        for (final String line : script) {
            if (line.startsWith(key + ":")) {
                return line.substring(key.length() + 1).trim();
            }
        }
        return null;
    }

    /** El nombre que va a ver el motor. */
    public String cardName() {
        if (advanced == null) {
            return name.trim();
        }
        final String n = value(script(), "Name");
        return n == null ? "" : n;
    }

    /** Le pone nombre, vaya con botones o a mano. */
    public void rename(final String n) {
        if (advanced == null) {
            name = n;
            return;
        }
        final List<String> out = new ArrayList<>(Arrays.asList(advanced.split("\\R", -1)));
        out.removeIf(l -> l.startsWith("Name:"));
        out.add(0, "Name:" + n);
        advanced = String.join("\n", out);
    }

    // ------------------------------------------------------------- fichero

    public String toFile() {
        final StringBuilder sb = new StringBuilder();
        final List<String> script = script();
        if (advanced == null) {
            settings().forEach(s -> line(sb, s));
            line(sb, "print=" + print(script));
            script.forEach(l -> sb.append(l).append('\n'));
        } else {
            if (wholePicture) {
                line(sb, "whole=true");
            }
            if (CardPicture.isMoved(this)) {
                line(sb, "crop=" + CardPicture.encode(this));
            }
            if (!CardFrame.isStandard(this)) {
                line(sb, "frame=" + CardFrame.encode(this));
            }
            sb.append(advanced.strip()).append('\n');
        }
        return sb.toString();
    }

    /** Lo elegido con los botones, una linea por cosa. */
    List<String> settings() {
        final List<String> out = new ArrayList<>();
        out.add("name=" + name.trim());
        out.add("cost=" + cost.trim());
        out.add("kind=" + kind);
        out.add("artifact=" + artifact);
        out.add("legendary=" + legendary);
        out.add("subtypes=" + subtypes.trim());
        out.add("pt=" + power.trim() + "/" + toughness.trim());
        out.add("keywords=" + String.join(",", keywords));
        for (final CardPower p : powers) {
            out.add("power=" + p.encode());
        }
        out.add("whole=" + wholePicture);
        if (CardPicture.isMoved(this)) {
            out.add("crop=" + CardPicture.encode(this));
        }
        if (!CardFrame.isStandard(this)) {
            out.add("frame=" + CardFrame.encode(this));
        }
        return out;
    }

    /** Pone o quita una habilidad. Nunca dos veces la misma: dos toques muy seguidos la dejaban repetida. */
    public void keyword(final String k, final boolean on) {
        keywords.removeIf(k::equals);
        if (on) {
            keywords.add(k);
        }
    }

    private static void line(final StringBuilder sb, final String s) {
        sb.append(MARK).append(s).append('\n');
    }

    /** La huella del guion: si alguien lo toca por fuera, deja de coincidir. */
    private static String print(final List<String> script) {
        return Integer.toHexString(String.join("\n", script).hashCode());
    }

    /** Lee un fichero. Nunca falla: lo que no se entiende sale como escrita a mano. */
    public static CustomCard parse(final String text) {
        final CustomCard c = new CustomCard();
        final List<String> body = new ArrayList<>();
        String print = null;
        boolean ok = true;
        for (final String raw : text.replace("\uFEFF", "").split("\\R")) {
            if (!raw.startsWith(MARK)) {
                if (!raw.isBlank() && !raw.startsWith("#")) {
                    body.add(raw.strip());
                }
                continue;
            }
            final String s = raw.substring(MARK.length());
            final int eq = s.indexOf('=');
            if (eq < 0) {
                continue;
            }
            final String v = s.substring(eq + 1);
            switch (s.substring(0, eq)) {
                case "name": c.name = v; break;
                case "cost": c.cost = v; break;
                case "kind": c.kind = v; ok &= KINDS.contains(v); break;
                case "artifact": c.artifact = Boolean.parseBoolean(v); break;
                case "legendary": c.legendary = Boolean.parseBoolean(v); break;
                case "subtypes": c.subtypes = v; break;
                case "pt":
                    final int bar = v.indexOf('/');
                    c.power = bar < 0 ? v : v.substring(0, bar);
                    c.toughness = bar < 0 ? "" : v.substring(bar + 1);
                    break;
                case "keywords":
                    for (final String k : v.split(",")) {
                        if (!k.isBlank()) {
                            c.keyword(k.trim(), true);
                        }
                    }
                    break;
                case "power":
                    final CardPower p = CardPower.decode(v);
                    if (p == null) {
                        ok = false;
                    } else {
                        c.powers.add(p);
                    }
                    break;
                case "whole": c.wholePicture = Boolean.parseBoolean(v); break;
                case "crop": CardPicture.decode(c, v); break;
                case "frame": CardFrame.decode(c, v); break;
                case "print": print = v; break;
                default: break;
            }
        }
        if (print == null || !ok || !print.equals(print(body))) {
            final CustomCard hand = new CustomCard();
            hand.advanced = String.join("\n", body);
            hand.name = hand.cardName();
            hand.wholePicture = c.wholePicture;
            CardPicture.copy(c, hand);
            CardFrame.copy(c, hand);
            return hand;
        }
        return c;
    }

    /** La misma carta, pero para seguir a mano. */
    public CustomCard toAdvanced() {
        final CustomCard c = new CustomCard();
        c.advanced = String.join("\n", script());
        c.name = cardName();
        c.wholePicture = wholePicture;
        CardPicture.copy(this, c);
        CardFrame.copy(this, c);
        return c;
    }

    /**
     * Una carta nueva a partir de una de Magic: su guion, sin el nombre. Si todo lo que
     * hace cabe en los botones (una criatura con volar), con botones; si no, a mano.
     *
     * @return null si es de las que aun no se pueden hacer (dos caras y demas)
     */
    public static CustomCard fromReal(final String script) {
        final CustomCard c = new CustomCard();
        final List<String> keep = new ArrayList<>();
        boolean simple = true;
        for (final String raw : script.replace("\uFEFF", "").split("\\R")) {
            final String line = raw.strip();
            if (line.isEmpty() || line.startsWith("#")) {
                continue;
            }
            final int at = line.indexOf(':');
            final String key = at < 0 ? line : line.substring(0, at);
            final String value = at < 0 ? "" : line.substring(at + 1).trim();
            switch (key) {
                case "ALTERNATE": case "AlternateMode": case "Variant": case "MeldPair": case "CopyFaceFrom":
                    return null;
                case "Name":
                    keep.add("Name:");
                    break;
                case "ManaCost":
                    keep.add(line);
                    c.cost = value.equals("no cost") ? "" : value;
                    break;
                case "Types":
                    keep.add(line);
                    simple &= c.readTypes(value);
                    break;
                case "PT":
                    keep.add(line);
                    c.power = value.substring(0, Math.max(0, value.indexOf('/')));
                    c.toughness = value.substring(value.indexOf('/') + 1);
                    break;
                case "K":
                    keep.add(line);
                    simple &= CardPower.KEYWORDS.contains(value);
                    c.keyword(value, true);
                    break;
                case "Oracle":
                    keep.add(line);
                    break;
                case "DeckHints": case "DeckNeeds": case "DeckHas": case "AI":
                    break;
                default:
                    keep.add(line);
                    // Las pistas para la IA no son lo que hace la carta.
                    simple &= value.startsWith("Play") || value.startsWith("AI") || value.startsWith("BuffedBy")
                            || value.startsWith("SacMe") || value.startsWith("NonStacking");
            }
        }
        // Un conjuro sin efectos seria una carta vacia; y una basica tiene su mana de serie.
        if (simple && !c.isSpell() && !script.contains("Basic Land")) {
            return c;
        }
        // El texto que se lee dice el nombre de la original (y el corto de un legendario).
        final String old = value(List.of(script.split("\\R")), "Name");
        if (old != null) {
            final String brief = old.contains(",") ? old.substring(0, old.indexOf(',')) : old;
            keep.replaceAll(l -> l.startsWith("Oracle:") ? l.replace(old, "CARDNAME").replace(brief, "CARDNAME") : l);
        }
        final CustomCard hand = new CustomCard();
        hand.advanced = String.join("\n", keep);
        return hand;
    }

    private boolean readTypes(final String value) {
        final List<String> subs = new ArrayList<>();
        kind = "";
        for (final String t : value.split("\\s+")) {
            if (t.equals("Legendary")) {
                legendary = true;
            } else if (KINDS.contains(t) && (kind.isEmpty() || kind.equals("Artifact") && t.equals("Creature"))) {
                artifact = kind.equals("Artifact");
                kind = t;
            } else if (KINDS.contains(t) || forge.card.CardType.isASupertype(t) || forge.card.CardType.isACardType(t)) {
                return false;
            } else {
                subs.add(t);
            }
        }
        subtypes = String.join(" ", subs);
        return !kind.isEmpty();
    }
}
