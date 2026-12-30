package forge.neo.horde;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;

import forge.deck.Deck;
import forge.game.zone.ZoneType;
import forge.localinstance.properties.ForgePreferences.FPref;
import forge.model.FModel;
import forge.neo.match.NeoFormat;
import forge.neo.net.NetHorde;

/**
 * {@code run.cmd myhordecheck}: las hordas hechas por el jugador ({@link MyHordes}).
 * Leer una lista, guardarla, cambiarla, un fichero roto, las semillas de los demas
 * modos intactas y partidas de verdad sin fichas, con muchas y con cartas raras.
 */
public final class MyHordesCheck {

    private static int passed;
    private static int failed;

    private MyHordesCheck() {
    }

    private static void check(final boolean ok, final String what) {
        if (ok) {
            passed++;
        } else {
            failed++;
        }
        System.out.println((ok ? "  [OK ] " : "  [MAL] ") + what);
    }

    private static final String LIST = "4 Goblin Guide\n12 Goblin Chieftain\n2x Goblin King (10E) 207\n3 Lightning Bolt\n"
            + "1 Goblin Rabblemaster\n1 Mold Demon\n1 Fireball\n20 Mountain\n2 Cartaque Noexiste\n1 Counterspell\n";

    public static void run() {
        try {
            all();
        } catch (final Exception e) {
            throw e instanceof RuntimeException ? (RuntimeException) e : new IllegalStateException(e);
        }
    }

    private static void all() throws Exception {
        passed = 0;
        failed = 0;
        FModel.getPreferences().setPref(FPref.MATCH_AI_TIMEOUT, "2");
        final File dir = Files.createTempDirectory("hordas").toFile();
        System.setProperty("neo.horde.dir", dir.getPath());
        final List<Horde> before = Horde.everything();

        names();
        reading();
        saving(dir);
        broken(dir);
        tokens();
        check("Aura of Courage".equals(MyHordes.nameFrom("Aura of Courage [AFC] [2021]")) && "Borg [v2] rojo".equals(MyHordes.nameFrom("Borg [v2] rojo")),
                "de un mazo, su nombre sin las coletillas del final");
        check(Horde.everything().equals(before) && before.stream().noneMatch(Horde::isMine),
                "las del juego siguen siendo las mismas " + before.size() + ": las semillas de Ascenso no cambian");
        games();
        System.out.println("  La pantalla del PC");
        forge.neo.ui.MyHordeEditorCheck.run((ok, what) -> check(ok, what));

        System.out.printf(Locale.ROOT, "%n  %d bien, %d mal%n", passed, failed);
        if (failed > 0) {
            throw new IllegalStateException(failed + " comprobacion(es) de las hordas propias han fallado");
        }
    }

    private static void names() {
        System.out.println("  El nombre");
        boolean ok = true;
        for (final String n : new String[] {"Borg", "The Ñandú Horde", "ゴブリンの群れ", "الحشد", "A, b] c: d", "👾👾👾", "zombies", "x"}) {
            final String id = MyHordes.idOf(MyHordes.cleanName(n));
            ok &= n.equals(Horde.name(id)) && id.matches("my-[0-9a-f]+") && MyHordes.isId(id)
                    && n.equals(HordeFace.of(HordeFace.rulesKey(horde(n))).title());
        }
        check(ok, "va dentro del identificador y vuelve igual, tambien en japones, arabe y con emojis");
        check(MyHordes.cleanName("  a|b$c\nd  ").equals("a b c d") && MyHordes.cleanName(String.join("", Collections.nCopies(99, "ñ"))).length() == MyHordes.NAME,
                "sin lo que rompe un guion de carta y sin pasarse de " + MyHordes.NAME);
        check(!MyHordes.isId("zombies") && !MyHordes.isId("my-") && !MyHordes.isId("my-zz") && !MyHordes.isId("my-4") && !MyHordes.isId(null)
                && Horde.byId("my-41") == Horde.all().get(0), "un identificador que no vale no es de nadie");
        final NetHorde net = NetHorde.defaults().withHorde(MyHordes.idOf("Borg, el [cubo]"));
        final NetHorde back = NetHorde.parse(NetHorde.message(net));
        check(net.equals(back) && back.describe().startsWith("Borg, el [cubo]"),
                "por la sala viaja entera y el invitado, que no la tiene, lee su nombre: " + (back == null ? null : back.describe()));
    }

    private static Horde horde(final String name) {
        return Horde.custom(MyHordes.idOf(name), name, "Goblin Guide", MyHordes.Share.SOME, new LinkedHashMap<>(), new LinkedHashMap<>());
    }

    private static void reading() {
        System.out.println("  La lista");
        final long t = System.nanoTime();
        final MyHordes.Reading r = MyHordes.reading(LIST);
        System.out.println("  [dato] " + r.cards + " · mal: " + r.useless + " · " + r.lands + " tierras · no estan: " + r.unknown
                + " · " + (System.nanoTime() - t) / 1000000 + " ms");
        check(Integer.valueOf(12).equals(r.cards.get("Goblin Chieftain")) && Integer.valueOf(2).equals(r.cards.get("Goblin King"))
                && MyHordes.total(r.cards) == 23, "las repetidas entran con su cantidad, y con edicion tambien");
        check(r.useless.keySet().containsAll(Arrays.asList("Mold Demon", "Fireball")) && r.lands == 20 && r.unknown.size() == 1,
                "avisa de las que juega mal, quita las tierras y dice la que no existe");
        check(MyHordes.reading("").cards.isEmpty() && MyHordes.reading("hola\n\nque tal").cards.isEmpty()
                && MyHordes.reading(null).cards.isEmpty(), "vacia o con cualquier cosa, no se rompe");
        for (final String many : new String[] {"99999 Goblin Guide", "250 Goblin Guide", "99 Goblin Guide\n99 Goblin Guide"}) {
            check(MyHordes.total(MyHordes.reading(many).cards) <= 99, "de una misma carta, 99 como mucho: " + many.replace('\n', ','));
        }
        final MyHordes.Reading again = MyHordes.reading(MyHordes.textOf(r.kept(true)));
        check(again.kept(true).equals(r.kept(true)), "al volver a abrirla sale la misma lista");
        // Que el aviso no se pase: las listas del juego estan hechas y medidas a mano.
        int all = 0;
        final List<String> warned = new ArrayList<>();
        for (final Horde h : Horde.everything()) {
            for (final String n : h.getCards().keySet()) {
                all++;
                if (HordeTribe.useless(MyHordes.card(n).getRules())) {
                    warned.add(n);
                }
            }
        }
        check(warned.size() < all / 4, "en las listas del juego avisaria de " + warned.size() + " de " + all + ": " + warned);
    }

    private static void saving(final File dir) throws IOException {
        System.out.println("  Guardar");
        final Map<String, Integer> cards = MyHordes.reading(LIST).cards;
        check("horde.my.few".equals(MyHordes.problem("Borg", 9, null)) && "horde.my.noName".equals(MyHordes.problem(" $ ", 23, null))
                && MyHordes.problem("Borg", 23, null) == null, "pide un nombre y " + MyHordes.MIN_CARDS + " cartas");
        final Horde h = MyHordes.save("Borg", cards, Arrays.asList("r_1_1_goblin", "b_2_2_zombie"), MyHordes.Share.SOME, null, null);
        final Horde read = Horde.find(h.getId());
        check(read != null && read.isMine() && read.getCards().equals(cards) && read.getTokens().equals(h.getTokens())
                && read.getName().equals("Borg") && read.getShare() == MyHordes.Share.SOME && read.getFace() != null,
                "se guarda y se lee igual: " + read.getTokens() + ", portada " + read.getFace());
        check(Math.abs(read.tokenCount() * 100.0 / read.size() - 55) < 3 && Horde.byId(h.getId()) == read, "mas de la mitad son fichas: "
                + read.tokenCount() + " de " + read.size());
        check("horde.my.taken".equals(MyHordes.problem("bORG", 23, null)) && MyHordes.problem("borg", 23, read) == null,
                "no deja dos con el mismo nombre, pero si cambiar la tuya");
        final Horde renamed = MyHordes.save("Los Borg", cards, Collections.<String>emptyList(), MyHordes.Share.MANY, "Goblin King", read);
        check(MyHordes.list().size() == 1 && Horde.find(h.getId()) == null && "Goblin King".equals(Horde.find(renamed.getId()).getFace())
                && Horde.find(renamed.getId()).getTokens().isEmpty() && dir.list().length == 1, "al cambiarle el nombre no se queda la vieja");
        check(MyHordes.online().size() == 1, "sin cartas del creador, vale para jugar en red");
        check(MyHordes.delete(renamed) && MyHordes.list().isEmpty() && dir.list().length == 0, "se borra");
        final Deck d = new Deck("mio");
        d.getMain().add(MyHordes.card("Goblin Guide"), 4);
        d.getMain().add(MyHordes.card("Mountain"), 20);
        check(MyHordes.textOf(d).equals("4 Goblin Guide\n"), "de un mazo salen sus cartas sin las tierras");
    }

    private static void broken(final File dir) throws IOException {
        System.out.println("  Ficheros estropeados");
        write(dir, "a.txt", "name: Buena\nface: No Existe\ntoken: 5 no_existe\ntoken: x\ncard: 12 Goblin Guide\ncard: 3 Carta Borrada\ncard: z\nshare: ???\n");
        write(dir, "b.txt", "card: 3 Goblin Guide\n");
        write(dir, "c.txt", "name: Vacia\n");
        write(dir, "d.txt", "\u0000\u0001 basura : : :\n");
        MyHordes.delete(horde("nada"));
        final List<Horde> list = MyHordes.list();
        check(list.size() == 1 && "Buena".equals(list.get(0).getName()) && list.get(0).size() == 12 && "Goblin Guide".equals(list.get(0).getFace()),
                "lo que ya no existe se cae y lo demas sigue: " + list);
        for (final File f : dir.listFiles()) {
            f.delete();
        }
        MyHordes.delete(horde("nada"));
    }

    private static void write(final File dir, final String name, final String text) throws IOException {
        Files.write(new File(dir, name).toPath(), text.getBytes(StandardCharsets.UTF_8));
    }

    private static void tokens() {
        System.out.println("  Las fichas que propone");
        final List<String> s = MyHordes.suggestions(Arrays.asList("Goblin Rabblemaster", "Goblin Guide", "Grave Titan"));
        check(s.size() > 20 && s.subList(0, 3).contains("r_1_1_goblin") || s.subList(0, 3).toString().contains("goblin"),
                s.size() + ", primero las de sus cartas: " + s.subList(0, Math.min(6, s.size())));
        check(s.stream().allMatch(x -> MyHordes.token(x) != null), "todas existen y son criaturas");
        check(MyHordes.suggestions(Collections.<String>emptyList()).size() > 20, "sin lista tambien hay donde elegir");
    }

    /** Partidas enteras con las reglas de verdad: lo que no hace ninguna de las del juego. */
    private static void games() {
        System.out.println("  Partidas");
        final Map<String, Integer> goblins = new LinkedHashMap<>();
        goblins.put("Goblin Chieftain", 4);
        goblins.put("Raging Goblin", 12);
        goblins.put("Lightning Bolt", 4);
        play("sin fichas", goblins, Collections.<String>emptyList(), MyHordes.Share.SOME);
        play("con muchas, de seis clases", goblins, Arrays.asList("r_1_1_goblin", "b_2_2_zombie", "g_3_3_beast", "w_1_1_human",
                "w_1_1_soldier", "g_1_1_elf_warrior"), MyHordes.Share.MANY);
        final Map<String, Integer> odd = new LinkedHashMap<>();
        for (final String n : new String[] {"Mold Demon", "Fireball", "Counterspell", "Wall of Stone", "Pacifism", "Brazen Borrower",
            "Fire // Ice", "Delver of Secrets", "Sol Ring", "Jace Beleren", "Sengir Vampire"}) {
            check(MyHordes.card(n) != null, "existe " + n);
            odd.put(n, 1);
        }
        play("solo con cartas que no sabe usar", odd, Arrays.asList("b_2_2_zombie"), MyHordes.Share.FEW);
    }

    private static void play(final String what, final Map<String, Integer> cards, final List<String> tokens, final MyHordes.Share share) {
        final List<String> real = new ArrayList<>();
        for (final String t : tokens) {
            if (MyHordes.token(t) != null) {
                real.add(t);
            }
        }
        check(real.size() == tokens.size(), what + ": las fichas existen " + real);
        final Horde h = Horde.custom(MyHordes.idOf(what), what, "Goblin Guide", share,
                MyHordes.tokenCounts(MyHordes.total(cards), real, share), cards);
        final HordeBattle b = new HordeBattle(h, HordeBattle.Level.HARD, HordeBattle.Size.SHORT, HordeBattle.Life.TWENTY,
                NeoFormat.STANDARD, h.getName(), new Random(3));
        check(b.getDeck().getMain().countAll() == HordeBattle.Size.SHORT.cards, what + ": trae las 45 cartas");
        final Deck lands = new Deck("tierras");
        lands.getMain().add(MyHordes.card("Forest"), 60);
        final HordeSim s = new HordeSim(b, lands, NeoFormat.STANDARD).play(120);
        check(s.finished && s.revealed > 0 && s.broken.isEmpty(), what + ": la partida acaba en el turno " + s.turn() + ", revela "
                + s.revealed + ", ataca " + s.attacksSeen + " veces, le quedan " + s.library() + " cartas, "
                + (s.survivorWon() ? "gana el superviviente" : "gana la Horda") + (s.stuck == null ? "" : " " + s.stuck)
                + (s.broken.isEmpty() ? "" : " " + s.broken));
        check(s.horde.getCardsIn(ZoneType.Hand).isEmpty(), what + ": no se le quedan cartas en la mano");
    }
}
