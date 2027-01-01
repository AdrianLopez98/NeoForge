package forge.neo.custom;

import java.io.IOException;
import java.nio.file.Files;

/**
 * Tres cartas de prueba para las capturas ({@code -Dneo.custom.mock=true}), en una
 * carpeta temporal: nunca en la del jugador.
 */
public final class CustomCardMock {

    private CustomCardMock() {
    }

    /**
     * Una copia del mazo con 40 de sus hechizos cambiados por cartas creadas al azar de sus
     * colores: de todos los tipos, con uno o dos efectos (partidas de prueba de GamesCheck).
     */
    public static forge.deck.Deck fill(final forge.deck.Deck deck, final java.util.Random r) {
        if (System.getProperty("neo.custom.dir") == null) {
            fill();
        }
        final forge.deck.Deck out = (forge.deck.Deck) deck.copyTo(deck.getName());
        byte mask = 0;
        for (final forge.item.PaperCard c : out.getCommanders()) {
            mask |= c.getRules().getColorIdentity().getColor();
        }
        final java.util.List<String> colours = new java.util.ArrayList<>();
        for (final String s : java.util.List.of("W", "U", "B", "R", "G")) {
            if ((mask & forge.card.MagicColor.fromName(s)) != 0) {
                colours.add(s);
            }
        }
        final java.util.List<forge.item.PaperCard> old = new java.util.ArrayList<>(out.getMain().toFlatList());
        old.removeIf(c -> c.getRules().getType().isLand());
        java.util.Collections.shuffle(old, r);
        for (int i = 0, n = 0; i < Math.min(40, old.size()); i++) {
            final CustomCard c = new CustomCard();
            c.name = "Prueba " + deck.getName().replaceAll("[^A-Za-z ]", "") + " " + (++serial);
            c.kind = java.util.List.of("Creature", "Creature", "Creature", "Instant", "Sorcery", "Artifact",
                    "Enchantment").get(r.nextInt(7));
            c.cost = r.nextInt(4) + (colours.isEmpty() ? "" : " " + colours.get(r.nextInt(colours.size())));
            c.power = String.valueOf(1 + r.nextInt(4));
            c.toughness = String.valueOf(1 + r.nextInt(4));
            c.subtypes = c.kind.equals("Creature") ? "Wizard" : "";
            if (c.kind.equals("Creature")) {
                c.keywords.add(CardPower.KEYWORDS.get(r.nextInt(CardPower.KEYWORDS.size())));
            }
            final java.util.List<CardPower.When> whens = CardPower.whenFor(c.isSpell(), c.isCreature());
            for (int k = 0; k < 1 + r.nextInt(2); k++) {
                final CardPower.When when = whens.get(r.nextInt(whens.size()));
                final java.util.List<CardPower.What> whats = CardPower.whatFor(when);
                final CardPower.What what = whats.get(r.nextInt(whats.size()));
                c.powers.add(new CardPower(when, what, 1 + r.nextInt(3), what.needsToken()
                        ? CardPower.TOKENS.get(r.nextInt(CardPower.TOKENS.size())) : what.needsKeyword()
                        ? CardPower.KEYWORDS.get(r.nextInt(CardPower.KEYWORDS.size())) : "",
                        when == CardPower.When.PAY ? "2" : "", when == CardPower.When.PAY && c.isCreature()));
            }
            try {
                if (CardDoctor.canSave(CustomCards.save(c, null))) {
                    out.getMain().remove(old.get(i), 1);
                    out.getMain().add(CustomCards.byName(c.name).paper(), 1);
                    n++;
                }
            } catch (final IOException e) {
                throw new java.io.UncheckedIOException(e);
            }
            if (i == Math.min(40, old.size()) - 1) {
                System.out.println("    " + n + " cartas creadas en " + deck.getName());
            }
        }
        return out;
    }

    private static int serial;

    public static void fill() {
        try {
            if (System.getProperty("neo.custom.dir") == null) {
                System.setProperty("neo.custom.dir", Files.createTempDirectory("neo-cartas-mock").toString());
            }
            final CustomCard dragon = new CustomCard();
            dragon.name = "Cinder, the Last Ember";
            dragon.cost = "3 R R";
            dragon.legendary = true;
            dragon.subtypes = "Dragon";
            dragon.power = "5";
            dragon.toughness = "4";
            dragon.keywords.add("Flying");
            dragon.keywords.add("Haste");
            dragon.powers.add(new CardPower(CardPower.When.ENTERS, CardPower.What.DAMAGE_ALL, 2, "", "", false));
            dragon.powers.add(new CardPower(CardPower.When.PAY, CardPower.What.PUMP_SELF, 1, "", "R", false));
            dragon.powers.add(new CardPower(CardPower.When.LEAVES, CardPower.What.EXILE_NONLAND, 1, "", "", false, true));
            CustomCards.save(dragon, null);
            final CustomCard spell = new CustomCard();
            spell.name = "Quiet Harvest";
            spell.kind = "Sorcery";
            spell.cost = "2 G W";
            spell.powers.add(new CardPower(CardPower.When.CAST, CardPower.What.TOKEN, 2, "g_1_1_saproling", "", false));
            spell.powers.add(new CardPower(CardPower.When.CAST, CardPower.What.GAIN, 4, "", "", false));
            CustomCards.save(spell, null);
            Files.writeString(new java.io.File(CustomCards.dir(), "rota.txt").toPath(),
                    "Name:Broken One\nManaCost:1 U\nTypes:Creature Wizard\nPT:1/1\nK:Volar\n");
            CustomCards.atStartup();
            if (!Boolean.getBoolean("neo.custom.warn")) {
                CustomCards.takePending();
            }
        } catch (final IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }
}
