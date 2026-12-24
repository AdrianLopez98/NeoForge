package forge.neo.card;

import java.awt.image.BufferedImage;
import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.BiConsumer;

import forge.StaticData;
import forge.card.CardEdition;
import forge.deck.Deck;
import forge.deck.io.DeckSerializer;
import forge.game.card.CardView;
import forge.game.player.PlayerView;
import forge.item.PaperCard;
import forge.item.PaperToken;
import forge.trackable.TrackableProperty;
import forge.trackable.Tracker;

/**
 * Comprueba {@link TokenArt} sin ventana: que la clave de cada impresion es la
 * del motor, que la eleccion sobrevive a guardar el mazo, que en la mesa solo
 * cambian TUS fichas y que la impresion elegida gana a la imagen generica. Lo
 * llama {@code artlesscheck}.
 */
final class TokenArtCheck {

    private TokenArtCheck() {
    }

    /** Emblemas y cartas recordatorio (Discord, 24-12-2026): misma eleccion, otra seccion de Forge. */
    private static void emblems(final BiConsumer<Boolean, String> check, final StaticData data) throws Exception {
        for (final String[] c : new String[][] {{"Daretti, Scrap Savant", "emblem_daretti_scrap_savant", "4"},
                {"Dovin Baan", "emblem_dovin_baan", "1"}, {"Palace Jailer", "monarch", "16"},
                {"Frodo, Sauron's Bane", "the_ring", "1"}, {"Bonecrusher Giant", "adventure", "3"},
                {"Tendershoot Dryad", "blessing", "8"}, {"Behold the Multiverse", "foretell", "2"},
                {"Willbender", "morph", "5"}, {"Whisperwood Elemental", "manifest", "8"},
                {"Seasoned Dungeoneer", "initiative", "1"}}) {
            final PaperCard card = data.getCommonCards().getCard(c[0]);
            final Map<String, CardView> all = card == null ? Map.of() : TokenArt.tokensOf(card);
            final List<TokenArt.Printing> prints = TokenArt.printingsOf(c[1]);
            check.accept(all.containsKey(c[1]) && prints.size() >= Integer.parseInt(c[2]), c[0] + ": " + all.keySet()
                    + ", " + prints.size() + " artes de " + c[1]);
            // La clave del motor (la que pinta la mesa) tiene que ser una de la lista.
            final String engine = TokenKeys.complete(data.getOtherImageKey(c[1], card == null ? "" : card.getEdition()));
            check.accept(TokenArt.find(prints, engine) != null, "  y la del motor esta entre ellas " + engine);
            check.accept(engine.split("\\|").length == 3, "  con su numero, que sin el no se descarga");
            final File file = File.createTempFile("neo-emblema", ".dck");
            try {
                final Deck deck = new Deck("prueba");
                final TokenArt.Printing pick = prints.get(prints.size() - 1);
                TokenArt.choose(deck, c[1], pick);
                DeckSerializer.writeDeck(deck, file);
                final Deck back = DeckSerializer.fromFile(file);
                final PlayerView me = new PlayerView(1, new Tracker());
                final CardView mine = all.get(c[1]);
                mine.set(TrackableProperty.Owner, me);
                TokenArt.play(back, me);
                check.accept(pick.imageKey().equals(TokenArt.keyFor(mine, engine)) && pick.view() != null,
                        "  elegido, guardado y leido, sale en la mesa " + TokenArt.keyFor(mine, engine));
            } finally {
                TokenArt.play(null, null);
                file.delete();
            }
        }
        final PaperCard bolt = data.getCommonCards().getCard("Lightning Bolt");
        check.accept(TokenArt.tokensOf(bolt).isEmpty(), "una carta sin nada de eso no ofrece nada");
        final PaperCard giant = data.getCommonCards().getCard("Bonecrusher Giant");
        check.accept(CardTokens.emblemsOf(giant, false).isEmpty(), "y al ampliar una aventura no sale su recordatorio");
    }

    static void run(final BiConsumer<Boolean, String> check) throws Exception {
        final StaticData data = StaticData.instance();
        final List<TokenArt.Printing> every = new ArrayList<>();
        final List<String> badKey = new ArrayList<>();
        final java.util.Set<String> scripts = new java.util.TreeSet<>();
        for (final CardEdition e : data.getEditions()) {
            if (e.getType() != CardEdition.Type.CUSTOM_SET) {
                scripts.addAll(e.getTokens().keySet());
            }
        }
        for (final String script : scripts) {
            for (final TokenArt.Printing p : TokenArt.printingsOf(script)) {
                every.add(p);
                // Entre las que da el motor para esa expansion tiene que estar esta.
                boolean found = false;
                final int n = data.getEditions().get(p.set()).getTokens().get(script).size();
                for (int i = 1; i <= n && !found; i++) {
                    final PaperToken t = data.getAllTokens().getToken(script, p.set(), i);
                    found = t != null && TokenArt.find(List.of(p), t.getImageKey(false)) != null;
                }
                if (!found) {
                    badKey.add(p.imageKey());
                }
            }
        }
        check.accept(every.size() > 2000 && badKey.isEmpty(), "las " + every.size() + " impresiones de "
                + scripts.size() + " fichas llevan la clave del motor " + badKey.stream().limit(5).toList());

        // Guardar y volver a leer: TODAS las impresiones, de cien en cien fichas.
        final List<String> lost = new ArrayList<>();
        final File file = File.createTempFile("neo-fichas", ".dck");
        int at = 0;
        while (at < every.size()) {
            final Deck deck = new Deck("prueba");
            final List<TokenArt.Printing> put = new ArrayList<>();
            final java.util.Set<String> used = new java.util.HashSet<>();
            while (at < every.size() && put.size() < 100 && used.add(every.get(at).script())) {
                TokenArt.choose(deck, every.get(at).script(), every.get(at));
                put.add(every.get(at++));
            }
            DeckSerializer.writeDeck(deck, file);
            final Deck back = DeckSerializer.fromFile(file);
            for (final TokenArt.Printing p : put) {
                final TokenArt.Printing q = TokenArt.chosen(back, p.script());
                if (q == null || !q.imageKey().equals(p.imageKey())) {
                    lost.add(p.imageKey());
                }
            }
        }
        file.delete();
        check.accept(lost.isEmpty(), "elegidas, guardadas en el .dck y vueltas a leer, son las mismas "
                + lost.stream().limit(5).toList());

        // Las que el motor crea sin nombrarlas en el guion (CardTokens.IMPLICIT).
        for (final String[] c : new String[][] {{"Thraben Inspector", "c_a_clue_draw"},
                {"Dreadhorde Invasion", "b_0_0_zombie_army"}, {"Chrome Host Seedshark", "incubator_c_0_0_a_phyrexian"},
                {"Weaponcraft Enthusiast", "c_1_1_a_servo"}, {"Ministrant of Obligation", "wb_1_1_spirit_flying"},
                {"Flayer Husk", "b_0_0_phyrexian_germ"}, {"Hexplate Wallbreaker", "r_2_2_rebel"}}) {
            final PaperCard c0 = data.getCommonCards().getCard(c[0]);
            check.accept(c0 != null && TokenArt.tokensOf(c0).containsKey(c[1]), c[0] + " crea " + c[1]
                    + (c0 == null ? " (no esta)" : " " + TokenArt.tokensOf(c0).keySet()));
        }

        emblems(check, data);

        // La casilla "Automatico" ensenya la ficha con la clave del motor; tu imagen puesta ahi tiene que
        // caer en el fichero de una impresion de la lista, que es la que queda elegida (Android la busca asi).
        int automatic = 0;
        int unprinted = 0;   // Forge no conoce ninguna impresion de esa ficha, o no en esa expansion
        final List<String> apart = new ArrayList<>();
        for (final PaperCard c : data.getCommonCards().getUniqueCards()) {
            for (final Map.Entry<String, CardView> t : TokenArt.tokensOf(c).entrySet()) {
                final String shown = t.getValue().getCurrentState().getImageKey();
                final TokenArt.Printing p = TokenArt.find(TokenArt.printingsOf(t.getKey()), shown);
                automatic++;
                if (p == null) {
                    unprinted++;
                } else if (!java.util.Objects.equals(OwnImage.target(p.imageKey(), ".jpg"),
                        OwnImage.target(shown, ".jpg"))) {
                    apart.add(c.getName() + " " + shown + " -> " + p.imageKey());
                }
            }
        }
        check.accept(automatic > 1000 && unprinted < automatic / 20 && apart.isEmpty(), "de " + automatic
                + " fichas automaticas, " + unprinted + " sin impresion en la lista y el resto comparte su fichero "
                + apart.stream().limit(12).toList());

        final PaperCard maker = data.getCommonCards().getCard("Dockside Extortionist");
        final Map<String, CardView> tokens = TokenArt.tokensOf(maker);
        check.accept(tokens.size() == 1, "Dockside Extortionist crea una ficha " + tokens.keySet());
        final String script = tokens.keySet().iterator().next();
        final List<TokenArt.Printing> all = TokenArt.printingsOf(script);
        check.accept(all.size() > 20, "el Tesoro tiene " + all.size() + " impresiones");
        final TokenArt.Printing pick = all.get(all.size() / 2);

        final Deck deck = new Deck("prueba");
        TokenArt.choose(deck, script, all.get(0));
        TokenArt.choose(deck, script, pick);
        check.accept(deck.getTags().size() == 1, "elegir otra sustituye a la de antes " + deck.getTags());
        TokenArt.choose(deck, script, null);
        check.accept(deck.getTags().isEmpty(), "y volver a la automatica no deja rastro");
        deck.getTags().add("neo-token=" + script + "|ZZZ|99");
        check.accept(TokenArt.chosen(deck, script) == null, "una impresion que ya no existe se ignora");
        deck.getTags().clear();

        // En la mesa: solo las tuyas.
        final Tracker tracker = new Tracker();
        final PlayerView me = new PlayerView(1, tracker);
        final PlayerView rival = new PlayerView(2, tracker);
        final String engine = all.get(0).imageKey();
        final CardView mine = CardView.getCardForUi(all.get(0).token());
        mine.set(TrackableProperty.Owner, me);
        final CardView theirs = CardView.getCardForUi(all.get(1).token());
        theirs.set(TrackableProperty.Owner, rival);
        TokenArt.play(deck, me);
        check.accept(TokenArt.keyFor(mine, engine).equals(engine), "sin nada elegido, la ficha sale como siempre");
        TokenArt.choose(deck, script, pick);
        TokenArt.play(deck, me);
        check.accept(TokenArt.keyFor(mine, engine).equals(pick.imageKey()),
                "tu ficha sale con la elegida (" + TokenArt.keyFor(mine, engine) + ")");
        check.accept(TokenArt.keyFor(theirs, engine).equals(engine), "la del rival no cambia");
        final String card = maker.getImageKey(false);
        check.accept(TokenArt.keyFor(mine, card).equals(card), "una carta que no es ficha no cambia");
        TokenArt.play(null, null);
        check.accept(TokenArt.keyFor(mine, engine).equals(engine), "y la partida siguiente empieza de cero");

        // Una ficha inventada: no pisa el arte del jugador, y de una expansion
        // que no existe no se pide nada a internet.
        images(check, "t:zz_arte_de_prueba|ZZZ|12|1", "zz_arte_de_prueba");
    }

    /** Con la generica bajada (4x4), la elegida (8x8) y la propia (12x12): cada una gana a la anterior. */
    private static void images(final BiConsumer<Boolean, String> check, final String key, final String script)
            throws Exception {
        final File exact = OwnImage.target(key, ".jpg");
        final File generic = new File(forge.localinstance.properties.ForgeConstants.CACHE_TOKEN_PICS_DIR, script + ".jpg");
        // Leer una imagen pide JavaFX arrancado, y esta prueba va sin ventana.
        final java.util.concurrent.CountDownLatch fx = new java.util.concurrent.CountDownLatch(1);
        javafx.application.Platform.setImplicitExit(false);
        javafx.application.Platform.startup(fx::countDown);
        fx.await(20, java.util.concurrent.TimeUnit.SECONDS);
        exact.getParentFile().mkdirs();
        final File src = File.createTempFile("neo-propia", ".png");
        try {
            images(check, key, exact, generic, src);
        } finally {
            CardImages.restoreOriginalImage(key);
            src.delete();
            exact.delete();
            generic.delete();
            exact.getParentFile().delete();   // solo si se ha quedado vacia
        }
    }

    private static void images(final BiConsumer<Boolean, String> check, final String key, final File exact,
                               final File generic, final File src) throws Exception {
        write(generic, 4);
        forge.ImageKeys.clearMissingCards();
        CardImages.wantExactToken(key);
        check.accept(width(key, 4) == 4, "sin la suya bajada se ve la generica");
        write(exact, 8);
        CardImages.forgetForTest(key);
        check.accept(width(key, 8) == 8, "con la suya bajada, la suya y no la generica");
        write(src, 12);
        CardImages.useOwnImage(key, src);
        CardImages.forgetForTest(key);
        final int own = width(key, 12);
        check.accept(own != 8 && own != 4 && own > 0, "y la propia gana a las dos (" + own + ")");
        CardImages.restoreOriginalImage(key);
        CardImages.forgetForTest(key);
        check.accept(width(key, 8) == 8, "al quitarla vuelve la suya");
    }

    private static void write(final File f, final int width) throws java.io.IOException {
        final BufferedImage img = new BufferedImage(width, width * 7 / 5, BufferedImage.TYPE_INT_RGB);
        javax.imageio.ImageIO.write(img, f.getName().endsWith(".png") ? "png" : "jpg", f);
    }

    private static int width(final String key, final int wanted) throws InterruptedException {
        int got = 0;
        for (int i = 0; i < 60 && got != wanted; i++) {
            final javafx.scene.image.Image img = CardImages.get(key);
            got = img == null ? 0 : (int) img.getWidth();
            Thread.sleep(50);
        }
        return got;
    }
}
