package forge.neo.draft;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import forge.deck.Deck;
import forge.deck.DeckGroup;
import forge.deck.DeckSection;
import forge.gamemodes.limited.LimitedPoolType;
import forge.item.PaperCard;

/**
 * Draftea un draft entero sin abrir una ventana.
 *
 * <p>Mismo papel que {@code DeckRulesCheck} para el deck builder: la pantalla
 * de picks se puede comprobar con una captura, pero <b>el ciclo</b> — 3 sobres
 * x 15 picks, los siete rivales eligiendo a la vez, y el resultado guardado con
 * ocho mazos — no. Aqui se recorre entero cogiendo siempre la primera carta.
 *
 * <p>{@code run.cmd draftcheck}
 */
public final class DraftCheck {

    private DraftCheck() {
    }

    public static void run() {
        final long t0 = System.currentTimeMillis();
        final NeoDraft draft = NeoDraft.start(LimitedPoolType.Full);
        if (draft == null) {
            System.out.println("  FALLO: el motor no ha podido generar los sobres.");
            return;
        }

        int picks = 0;
        int lastRound = -1;
        // El orden de la pantalla de picks (PackOrder, como en Arena), en cada
        // sobre de verdad: las mismas cartas, la rareza de mayor a menor y la
        // basica al final.
        boolean ordered = true;
        while (!draft.isDone() && picks < 200) {
            final List<PaperCard> pack = draft.currentCards();
            if (pack.isEmpty()) {
                break;
            }
            final List<PaperCard> shown = PackOrder.sort(pack);
            if (picks == 0) {
                final StringBuilder sb = new StringBuilder("  Primer sobre, como se ensenya:");
                for (final PaperCard c : shown) {
                    sb.append(' ').append(c.getName()).append(" (")
                            .append(c.getRarity() == null ? "?" : c.getRarity().toString()).append(')');
                }
                System.out.println(sb);
            }
            boolean sameCards = shown.size() == pack.size() && shown.containsAll(pack);
            for (int k = 1; k < shown.size(); k++) {
                final PaperCard a = shown.get(k - 1);
                final PaperCard b = shown.get(k);
                if (PackOrder.basicLast(a) > PackOrder.basicLast(b)
                        || (PackOrder.basicLast(a) == PackOrder.basicLast(b)
                            && PackOrder.rarityRank(a) > PackOrder.rarityRank(b))) {
                    sameCards = false;
                }
                // Y dentro de la misma rareza, por color (el de la carta).
                if (PackOrder.basicLast(a) == PackOrder.basicLast(b)
                        && PackOrder.rarityRank(a) == PackOrder.rarityRank(b)
                        && PackOrder.landLast(a) == PackOrder.landLast(b)
                        && PackOrder.colourRank(a) > PackOrder.colourRank(b)) {
                    sameCards = false;
                }
            }
            ordered &= sameCards;
            if (draft.round() != lastRound) {
                lastRound = draft.round();
                System.out.printf(Locale.ROOT, "  Ronda %d: sobre de %d cartas%n",
                        lastRound, pack.size());
            }
            final PaperCard got = draft.pick(pack.get(0));
            if (got != null) {
                picks++;
            }
        }

        // Lo que el jugador fue poniendo en el mazo durante el draft (la tira
        // de la pantalla de picks) tiene que llegar al mazo guardado.
        final List<PaperCard> planned = new java.util.ArrayList<>(
                draft.picked().subList(0, Math.min(23, draft.picked().size())));
        draft.planMain(planned);
        final DeckGroup group = draft.save("neo-draftcheck");
        final Deck mine = group.getHumanDeck();
        final int pool = poolTotal(mine) + basicsIn(mine);
        // El mazo sale VACIO (23-09-2026): montarlo es cosa del jugador. Y el
        // boton "Montar solo" tiene que seguir dando un mazo jugable.
        final int emptyAtSave = mine.getMain().countAll();
        final int main = autoBuildSaved(DraftRun.of("neo-draftcheck")).getMain().countAll();

        System.out.println();
        System.out.printf(Locale.ROOT,
                "  Picks: %d | pool: %d cartas | mazo al guardar: %d | montado solo: %d"
                + " | rivales: %d mazos | %ds%n",
                picks, pool, emptyAtSave, main, group.getAiDecks().size(),
                (System.currentTimeMillis() - t0) / 1000);

        System.out.printf(Locale.ROOT, "  Los sobres se ensenyan por rareza con la basica al final: %s%n",
                ordered ? "si, en todos" : "NO");
        final boolean ok = picks >= 40 && pool == picks && emptyAtSave == planned.size() && main >= 40
                && group.getAiDecks().size() == 7 && ordered;
        System.out.println(ok
                ? "  OK - el draft se completa y deja ocho mazos"
                : "  FALLO - revisa el ciclo de picks");

        checkSetDraft("DOM", 7);
        // Y una de las dos expansiones que piden mesa de CUATRO: ahi el evento
        // no son siete rivales, son tres. Ver checkSetDraft.
        checkSetDraft("SPM", 3);
        checkRivals(draft, group);
        checkSeats();
        checkEditor();
        checkSnowBasics();
        checkOldFormat();
        checkRun();
        if (!Boolean.getBoolean("neo.draftcheck.noGames")) {
            checkGames();
        }
        checkCubeDraft();
        checkCubeCobra();
        checkRanking();

        // No dejar basura en los mazos del usuario: es SU carpeta.
        borrar("neo-draftcheck");
    }

    /**
     * Draft de cubo (la auditoría del motor, apartado C2), de principio a fin.
     *
     * <p>No hace falta un nombre fijo: cualquier cubo de {@code res/cube}
     * sirve, así que se coge el primero que {@link NeoDraft#cubes()} liste —
     * eso prueba de paso que la propia lista no está vacía, que ya es la
     * mitad de lo que puede romperse aquí (leer 96 ficheros {@code .draft}
     * sin que ninguno tumbe la lista entera).
     *
     * <p>Lo que de verdad hay que confirmar es que {@link NeoDraft#startCube}
     * — que contesta la pregunta del motor ANTES de que se haga, con un
     * elegidor de usar-y-tirar — deja el elegidor de siempre <b>tal y como
     * estaba</b>: se comprueba haciendo un segundo draft de una expansión
     * normal justo después, que tiene que funcionar exactamente igual que si
     * el cubo no se hubiera tocado.
     */
    private static void checkCubeDraft() {
        final List<forge.gamemodes.limited.CustomLimited> cubes = NeoDraft.cubes();
        System.out.printf(Locale.ROOT, "%n  Cubos encontrados: %d%n", cubes.size());
        if (cubes.isEmpty()) {
            System.out.println("  FALLO: no se ha leido ni un cubo de res/cube");
            return;
        }
        final String name = cubes.get(0).getName();
        final NeoDraft cubeDraft = NeoDraft.startCube(name);
        if (cubeDraft == null) {
            System.out.println("  FALLO: no se ha podido empezar el draft de \"" + name + "\"");
            return;
        }

        int picks = 0;
        while (!cubeDraft.isDone() && picks < 60) {
            final List<PaperCard> pack = cubeDraft.currentCards();
            if (pack.isEmpty()) {
                break;
            }
            if (cubeDraft.pick(pack.get(0)) != null) {
                picks++;
            }
        }
        final DeckGroup cubeGroup = cubeDraft.save("neo-draftcheck-cubo");
        final int cubePool = cubeGroup.getHumanDeck().get(DeckSection.Sideboard).countAll();
        System.out.printf(Locale.ROOT,
                "  Cubo \"%s\": %d picks | pool %d cartas | rivales %d mazos%n",
                name, picks, cubePool, cubeGroup.getAiDecks().size());
        final boolean cubeOk = picks >= 40 && cubePool >= 40 && cubeGroup.getAiDecks().size() == 7;
        System.out.println(cubeOk
                ? "  OK - el draft de cubo se completa y deja ocho mazos"
                : "  FALLO - revisa el ciclo de picks del cubo");
        borrar("neo-draftcheck-cubo");

        // El elegidor de usar-y-tirar de startCube tiene que haberse quitado
        // solo: un draft normal, justo despues, tiene que preguntar por
        // dialogo como siempre (o resolverse por su cuenta sin ventana, que
        // es lo que pasa aqui) y no devolver el cubo de antes por error.
        final forge.card.CardEdition dom = forge.model.FModel.getMagicDb().getEditions().get("DOM");
        if (dom != null) {
            final NeoDraft afterCube = NeoDraft.start(dom);
            System.out.println(afterCube != null
                    ? "  OK - un draft normal despues del cubo sigue funcionando"
                    : "  FALLO - el elegidor de usar-y-tirar se quedo puesto");
        }
    }

    /**
     * Un cubo de CubeCobra (Discord, 25-10-2026), SIN red: el {@code .dck}
     * que devolveria CubeCobra se escribe a mano con cartas de un cubo de
     * Forge y se guarda con {@link CubeCobra#save} en una carpeta de usar y
     * tirar ({@code -Dneo.cubes.dir}). Luego, como uno de verdad: sale en
     * {@link NeoDraft#cubes}, se draftea entero y se monta un sellado.
     */
    private static void checkCubeCobra() {
        final String before = System.getProperty("neo.cubes.dir");
        final java.io.File dir;
        try {
            dir = java.nio.file.Files.createTempDirectory("neo-cubos").toFile();
        } catch (final java.io.IOException e) {
            System.out.println("  FALLO - no se ha podido crear la carpeta de prueba: " + e);
            return;
        }
        System.setProperty("neo.cubes.dir", dir.getPath());
        try {
            final boolean ids = "abc-123".equals(CubeCobra.parseId("https://cubecobra.com/cube/overview/abc-123?tab=1"))
                    && "abc-123".equals(CubeCobra.parseId("cubecobra.com/cube/list/abc-123/"))
                    && "vintage".equals(CubeCobra.parseId("  vintage "))
                    && CubeCobra.parseId("no vale!") == null && CubeCobra.parseId("") == null;
            System.out.println(ids ? "  OK - el ID sale del enlace o del ID solo, y lo raro no vale"
                    : "  FALLO - CubeCobra.parseId no saca bien el ID");

            final List<forge.gamemodes.limited.CustomLimited> forgeCubes = NeoDraft.cubes();
            final StringBuilder dck = new StringBuilder("[metadata]\nName=Cubo de prueba NeoForge\n[Main]\n");
            int n = 0;
            for (final java.util.Map.Entry<PaperCard, Integer> e : forgeCubes.get(0).getCardPool()) {
                if (n++ >= 360) {
                    break;
                }
                dck.append("1 ").append(e.getKey().getName()).append('\n');
            }
            String name = null;
            try {
                CubeCobra.save("zz-prueba", "<html>no es un cubo</html>".getBytes(java.nio.charset.StandardCharsets.UTF_8));
                System.out.println("  FALLO - una pagina que no es un cubo se ha guardado");
            } catch (final CubeCobra.ImportException e) {
                System.out.println("  OK - una pagina que no es un cubo no se guarda (" + e.reason + ")");
            }
            try {
                name = CubeCobra.save("zz-prueba", dck.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8));
            } catch (final CubeCobra.ImportException e) {
                System.out.println("  FALLO - el cubo de prueba no se ha guardado: " + e);
                return;
            }
            forge.gamemodes.limited.CustomLimited mine = null;
            for (final forge.gamemodes.limited.CustomLimited c : NeoDraft.cubes()) {
                if (c.getName().equals(name)) {
                    mine = c;
                }
            }
            System.out.println(mine != null && CubeCobra.isImported(mine) && mine.getCardPool().countAll() == 360
                    ? "  OK - el importado sale en la lista de cubos (" + name + ", 360 cartas)"
                    : "  FALLO - el importado no sale en la lista: " + name);
            if (mine == null) {
                return;
            }
            final forge.gamemodes.limited.CustomLimited cube = mine;

            final NeoDraft draft = NeoDraft.startCube(name);
            int picks = 0;
            while (draft != null && !draft.isDone() && picks < 60) {
                final List<PaperCard> pack = draft.currentCards();
                if (pack.isEmpty()) {
                    break;
                }
                if (draft.pick(pack.get(0)) != null) {
                    picks++;
                }
            }
            if (draft != null) {
                final DeckGroup g = draft.save("neo-draftcheck-cubecobra");
                System.out.println(picks >= 40 && g.getAiDecks().size() == 7
                        ? "  OK - el cubo importado se draftea entero (" + picks + " picks)"
                        : "  FALLO - draft del importado: " + picks + " picks, " + g.getAiDecks().size() + " rivales");
                borrar("neo-draftcheck-cubecobra");
            } else {
                System.out.println("  FALLO - no se ha podido empezar el draft del importado");
            }

            final DeckGroup sealed = NeoSealed.createCube("neo-draftcheck-cubo-sellado", cube, 6);
            final int pool = sealed == null ? 0 : sealed.getHumanDeck().get(DeckSection.Sideboard).countAll();
            final boolean single = sealed != null && sealed.getHumanDeck().get(DeckSection.Sideboard).toFlatList().stream()
                    .map(PaperCard::getName).distinct().count() == pool;
            System.out.println(sealed != null && pool == 90 && single && sealed.getAiDecks().size() == 7
                    ? "  OK - sellado de cubo: 6 sobres, 90 cartas sin repetir y 7 rivales"
                    : "  FALLO - sellado de cubo: pool " + pool + ", sin repetir " + single
                            + ", rivales " + (sealed == null ? 0 : sealed.getAiDecks().size()));
            if (sealed != null) {
                DraftRun.Kind.SEALED.storage().delete("neo-draftcheck-cubo-sellado");
            }

            System.out.println(CubeCobra.delete(cube) && NeoDraft.cubes().stream().noneMatch(c -> c.getName().equals(cube.getName()))
                    ? "  OK - quitarlo lo quita de la lista"
                    : "  FALLO - el cubo quitado sigue en la lista");
        } finally {
            if (before == null) {
                System.clearProperty("neo.cubes.dir");
            } else {
                System.setProperty("neo.cubes.dir", before);
            }
            final java.io.File[] left = dir.listFiles();
            for (final java.io.File f : left == null ? new java.io.File[0] : left) {
                f.delete();
            }
            dir.delete();
        }
    }

    /**
     * El rating de pick del sobre (la auditoría del motor, apartado C3): que el numero que se
     * pinta en la esquina de la carta ({@code CardRanker.getRawScore}, la
     * misma llamada que hace {@code DraftScreen}) sea siempre un numero de
     * verdad y quede dentro del 0-99 que la pastilla puede pintar.
     *
     * <p>Una tierra basica es <b>unpickable</b> a proposito
     * ({@code CardRanker.SCORE_UNPICKABLE}), asi que tiene que salir pinchada
     * al suelo (0), y una carta cualquiera del sobre tiene que dar el MISMO
     * numero las dos veces que se pregunta — si no fuera determinista, la
     * pastilla parpadearia de pick en pick sin que la carta cambiara.
     */
    private static void checkRanking() {
        final PaperCard plains = forge.model.FModel.getMagicDb().getCommonCards()
                .getCard("Plains");
        boolean ok = plains != null;
        int landClamped = -1;
        if (plains != null) {
            landClamped = (int) Math.round(Math.max(0, Math.min(99,
                    forge.gamemodes.limited.CardRanker.getRawScore(plains))));
            ok &= landClamped == 0;
        }

        final NeoDraft draft = NeoDraft.start(LimitedPoolType.Full);
        int sample = -1;
        int sampleAgain = -1;
        String sampleName = null;
        if (draft != null && !draft.currentCards().isEmpty()) {
            final PaperCard card = draft.currentCards().get(0);
            sampleName = card.getName();
            sample = (int) Math.round(Math.max(0, Math.min(99,
                    forge.gamemodes.limited.CardRanker.getRawScore(card))));
            sampleAgain = (int) Math.round(Math.max(0, Math.min(99,
                    forge.gamemodes.limited.CardRanker.getRawScore(card))));
            ok &= sample >= 0 && sample <= 99 && sample == sampleAgain;
        } else {
            ok = false;
        }

        System.out.println();
        System.out.printf(Locale.ROOT,
                "  Rating: Plains -> %d (tierra basica) | %s -> %d (repetido: %d)%n",
                landClamped, sampleName, sample, sampleAgain);
        System.out.println(ok
                ? "  OK - el rating de CardRanker es determinista y cabe en la pastilla"
                : "  FALLO - revisa DraftScreen.refresh/refreshRanking");
    }

    /**
     * Que un draft de UNA expansion traiga sobres de esa expansion.
     *
     * <p>Reportado jugando: <i>"los sobres que se abren llevan cartas de
     * expansiones diferentes"</i>. Era verdad y era lo esperable:
     * {@code LimitedPoolType.Full} arma sobres genericos con todas las cartas
     * de Forge, asi que en el mismo sobre salia una carta de 1994 y una de este
     * anyo. Un draft de verdad es de un set.
     *
     * <p>Se comprueba carta por carta y en los tres sobres, que es lo unico que
     * lo demuestra: mirar una captura del primero no dice nada — el fallo se
     * ve a la tercera carta rara, no a la primera.
     */
    private static void checkSetDraft(final String code, final int expectedRivals) {
        final forge.card.CardEdition set = forge.model.FModel.getMagicDb()
                .getEditions().get(code);
        if (set == null || !set.hasBoosterTemplate()) {
            System.out.println("  (sin " + code + ": me salto el draft de una expansion)");
            return;
        }

        final NeoDraft draft = NeoDraft.start(set);
        if (draft == null) {
            System.out.println("  FALLO: no se ha podido montar un draft de " + code);
            return;
        }

        // Todo lo que ESTA EDICION declara, hojas extra incluidas.
        //
        // Hace falta porque "de fuera" NO es "lleva otro codigo de edicion":
        // los sets modernos meten HOJAS EXTRA en el sobre y sus cartas se
        // imprimen con el codigo de OTRO set a proposito. El ejemplo con el
        // que se pillo: un sobre de Marvel's Spider-Man (SPM) saca
        // "Rest in Peace [MAR]" o "Feed the Swarm [MAR]" el 4,16% de las
        // veces, porque la edicion las declara en su seccion
        // [source material] y el hueco Common-Borderless tira de esa hoja.
        //
        // ⚠️ Y hacen falta las DOS listas, que no es evidente:
        //   · getAllCardsInSet() son las secciones que el motor conoce por su
        //     nombre ([cards], [borderless], [promo]...).
        //   · getPrintSheetsBySection() trae ademas las hojas HECHAS A MANO
        //     por el set ([source material], [scene cards], [webslinger]...),
        //     que el motor guarda aparte como "custom print sheets" y que
        //     getCardInSet NO ve. Con solo la primera, la prueba seguia
        //     dando FALLO — solo que ya no siempre, que es peor.
        //
        // La prueba sigue sirviendo para lo que se escribio (que los sobres no
        // sean genericos): una carta de 1994 en un sobre de hoy no esta
        // declarada en ninguna seccion ni hoja de este set.
        final java.util.Set<String> declared = new java.util.HashSet<>();
        for (final forge.card.CardEdition.EditionEntry e : set.getAllCardsInSet()) {
            declared.add(e.name());
        }
        for (final forge.card.PrintSheet sheet : set.getPrintSheetsBySection()) {
            declared.addAll(sheet.toNameLookup().keySet());
        }

        int seen = 0;
        int foreign = 0;
        String firstForeign = null;
        int rounds = 0;
        int lastRound = -1;
        while (!draft.isDone()) {
            final List<PaperCard> pack = draft.currentCards();
            if (pack.isEmpty()) {
                break;
            }
            if (draft.round() != lastRound) {
                lastRound = draft.round();
                rounds++;
            }
            for (final PaperCard c : pack) {
                seen++;
                if (!code.equals(c.getEdition()) && !declared.contains(c.getName())) {
                    foreign++;
                    if (firstForeign == null) {
                        firstForeign = c.getName() + " [" + c.getEdition() + "]";
                    }
                }
            }
            final boolean first = draft.round() == 1 && draft.pickNumber() == 1;
            final String note = draft.pickNote();
            draft.pick(pack.get(0));
            // El aviso de "dos cartas por pick" (PickNote) contra lo que hace la mesa:
            // si tras coger una sigue delante el mismo sobre, tocan dos.
            if (first) {
                final List<PaperCard> left = new ArrayList<>(pack.subList(1, pack.size()));
                final boolean same = new java.util.HashSet<>(left).equals(new java.util.HashSet<>(draft.currentCards()));
                System.out.println("  aviso de picks de " + code + ": " + PickNote.of(set) + " / " + note
                        + (same == (note != null) && same == (PickNote.of(set) != null) ? "  OK"
                                : "  FALLO - la mesa " + (same ? "deja" : "no deja") + " coger dos"));
            }
        }

        // Y el evento que sale de ahi tiene que cuadrar con la mesa que pide
        // el set. Dos expansiones (Spider-Man y las Tortugas) declaran
        // RecommendedPodSize=4, o sea TRES rivales y no siete: si algo diera
        // por hecho el siete, se veria justo aqui.
        final String name = "neo-setcheck-" + code;
        borrar(name);
        final DeckGroup group = draft.save(name);
        final DraftRun run = DraftRun.of(name);
        final int rivals = run.opponents().size();

        final boolean ok = foreign == 0 && rounds == 3 && seen > 100
                && draft.productName().contains(code)
                && rivals == expectedRivals
                && group.getHumanDeck().getMain().countAll() == 0
                && group.getHumanDeck().get(DeckSection.Sideboard).countAll() >= 40
                && !run.isOver() && run.nextOpponent() != null;
        System.out.println();
        System.out.printf(Locale.ROOT,
                "  Draft de %s: %d rondas, %d cartas vistas, %d de fuera | %d rivales"
                + " (se esperaban %d) | mazo de %d%s%n",
                draft.productName(), rounds, seen, foreign, rivals, expectedRivals,
                group.getHumanDeck().getMain().countAll(),
                firstForeign == null ? "" : " | p.ej. " + firstForeign);
        System.out.println(ok
                ? "  OK - los tres sobres son de la expansion elegida y el evento cuadra"
                : "  FALLO - revisa el draft de una expansion");
        borrar(name);
    }

    /**
     * Que los siete rivales jueguen con lo que DRAFTEARON.
     *
     * <p>Es la pregunta que se hace cualquiera al terminar un draft: si el de
     * al lado lleva de verdad lo que le fui pasando o un mazo inventado. La
     * respuesta esta en el motor — {@code LimitedPlayerAI.buildDeck} monta cada
     * mazo con {@code BoosterDeckBuilder} sobre el pool de ESE jugador y los
     * colores que fue acumulando — pero eso no se ve jugando: solo se ve
     * comparando carta por carta.
     *
     * <p>Las tierras basicas no cuentan: no salen de ningun sobre, las anyade
     * el constructor de mazos hasta llegar a 40.
     */
    private static void checkRivals(final NeoDraft draft, final DeckGroup group) {
        final List<forge.deck.CardPool> pools = draft.rivalPools();
        final List<Deck> decks = group.getAiDecks();
        boolean ok = pools.size() == decks.size() && !decks.isEmpty();

        int checked = 0;
        int cards = 0;
        String culprit = null;
        for (int i = 0; i < decks.size() && i < pools.size(); i++) {
            final forge.deck.CardPool pool = pools.get(i);
            for (final java.util.Map.Entry<PaperCard, Integer> e : decks.get(i).getMain()) {
                if (e.getKey().getRules().getType().isBasicLand()) {
                    continue;
                }
                cards += e.getValue();
                if (pool.count(e.getKey()) < e.getValue()) {
                    ok = false;
                    if (culprit == null) {
                        culprit = "rival " + (i + 1) + ": " + e.getKey().getName();
                    }
                }
            }
            checked++;
        }

        System.out.println();
        System.out.printf(Locale.ROOT,
                "  Rivales: %d mazos, %d cartas (sin basicas) contrastadas con su pool%s%n",
                checked, cards, culprit == null ? "" : " | sobra " + culprit);
        System.out.println(ok
                ? "  OK - cada rival juega con las cartas que drafteo, montadas por el motor"
                : "  FALLO - hay cartas en los mazos rivales que no salieron del draft");
    }

    /**
     * <b>Los asientos con nombre</b> ({@link DraftSeats}; Discord, 18-11-2026:
     * <i>"knowing Ajani was to my left and Chandra was to my right"</i>).
     *
     * <ol>
     *   <li><b>A quien pasas, mirado y no supuesto</b>: lo que dejas en el
     *       sobre lo recibe un rival, que se lleva una de ESAS cartas. Se mira
     *       que rival es, en el sobre 1 y en el 2, y tiene que ser el que dice
     *       {@link DraftSeats#passesTo}.</li>
     *   <li><b>El mazo del rival N sigue siendo el del asiento N al releerlo
     *       del disco</b> ({@code ai-N.dck}), que es lo que usa el evento.</li>
     *   <li>Los asientos: uno por rival, ninguno repetido ni con tu nombre, se
     *       guardan con el evento y se borran con el.</li>
     * </ol>
     */
    private static void checkSeats() {
        final NeoDraft draft = NeoDraft.start(LimitedPoolType.Full);
        if (draft == null) {
            System.out.println("  FALLO - asientos: no se ha podido empezar el draft");
            return;
        }
        final int rivals = draft.rivalPools().size();
        boolean ok = true;

        // 1. A quien pasas, en el sobre 1 y en el 2.
        final int[] expected = {DraftSeats.passesTo(1, rivals), DraftSeats.passesTo(2, rivals)};
        final int[] seen = {-2, -2};
        for (int round = 1; round <= 2; round++) {
            while (!draft.isDone() && draft.round() < round) {
                draft.pick(draft.currentCards().get(0));
            }
            // Varios intentos: en un sobre de "todas las cartas" dos sobres
            // pueden traer la misma carta, y entonces no se sabe quien la cogio.
            for (int attempt = 0; attempt < 4 && seen[round - 1] == -2 && draft.round() == round; attempt++) {
                final List<PaperCard> pack = draft.currentCards();
                if (pack.size() < 3) {
                    break;
                }
                final List<PaperCard> left = new java.util.ArrayList<>(pack);
                left.remove(pack.get(0));
                // La foto ANTES y DESPUES de un mismo pick tuyo. Los rivales
                // eligen dentro de nextChoice, que corre al final de tu pick
                // (BoosterDraft.setChoice pasa los sobres y NeoDraft.advance
                // pide el siguiente): cuando tu pick vuelve, el que recibe tu
                // sobre ya ha cogido de el.
                final List<forge.deck.CardPool> s1 = copies(draft.rivalPools());
                draft.pick(pack.get(0));
                final List<forge.deck.CardPool> s2 = copies(draft.rivalPools());
                int who = -1;
                int matches = 0;
                for (int k = 0; k < s2.size() && k < s1.size(); k++) {
                    for (final java.util.Map.Entry<PaperCard, Integer> e : s2.get(k)) {
                        if (e.getValue() > s1.get(k).count(e.getKey()) && left.contains(e.getKey())) {
                            who = k;
                            matches++;
                        }
                    }
                }
                if (matches == 1) {
                    seen[round - 1] = who;
                }
            }
        }
        final boolean passOk = seen[0] == expected[0] && seen[1] == expected[1];
        ok &= passOk;
        System.out.printf(Locale.ROOT,
                "  Asientos: en el sobre 1 tu sobre lo recibe el rival %d (esperado %d); en el 2, el %d (esperado %d)%n",
                seen[0] + 1, expected[0] + 1, seen[1] + 1, expected[1] + 1);

        // 3. Los asientos, antes de guardar.
        final List<DraftSeats.Seat> seats = draft.seats();
        final java.util.Set<String> names = new java.util.HashSet<>();
        for (final DraftSeats.Seat s : seats) {
            names.add(s.name);
        }
        final String you = forge.neo.look.NeoLook.playerName();
        final boolean seatsOk = seats.size() == rivals && names.size() == rivals
                && (you == null || you.isBlank() || !names.contains(you));
        ok &= seatsOk;

        // 2. Guardado y releido del disco: el rival N es el asiento N.
        while (!draft.isDone()) {
            final List<PaperCard> pack = draft.currentCards();
            if (pack.isEmpty()) {
                break;
            }
            draft.pick(pack.get(0));
        }
        final String name = "neo-draftcheck-asientos";
        borrar(name);
        final DeckGroup group = draft.save(name);
        final java.io.File dir = new java.io.File(forge.localinstance.properties.ForgeConstants.DECK_DRAFT_DIR,
                group.getBestFileName());
        boolean orderOk = !group.getAiDecks().isEmpty();
        for (int i = 0; i < group.getAiDecks().size(); i++) {
            final Deck reread = forge.deck.io.DeckSerializer.fromFile(new java.io.File(dir, "ai-" + (i + 1) + ".dck"));
            if (reread == null || !poolKey(reread.getMain()).equals(poolKey(group.getAiDecks().get(i).getMain()))) {
                orderOk = false;
            }
        }
        ok &= orderOk;
        final List<DraftSeats.Seat> stored = DraftRun.of(name).seats();
        boolean storedOk = stored.size() == seats.size();
        for (int i = 0; storedOk && i < seats.size(); i++) {
            storedOk = stored.get(i).name.equals(seats.get(i).name)
                    && stored.get(i).face.equals(seats.get(i).face)
                    && stored.get(i).savedRival == seats.get(i).savedRival;
        }
        ok &= storedOk;
        // 4. En la partida: el rival 3 del evento se sienta con el nombre del
        // asiento 3, sea cual sea su silla en la mesa; y donde no hay asiento,
        // como antes (null: lo pone NeoGame).
        final forge.neo.match.NeoGame.Seating sitting = DraftSeats.seating(null,
                forge.neo.match.NeoFormat.DRAFT,
                DraftSeats.chairs(stored, java.util.Arrays.asList(2, 99)),
                (seat, profile) -> forge.player.GamePlayerUtil.createAiPlayer(seat.name, 0, 0, null, profile));
        final forge.LobbyPlayer third = sitting.player(0, "");
        final boolean seatedOk = stored.size() > 2 && third != null && third.getName().equals(stored.get(2).name)
                && sitting.player(1, "") == null
                && sitting.variants().contains(forge.neo.match.NeoFormat.DRAFT.getGameType());
        ok &= seatedOk;
        // Un sellado no tiene asientos, y la Quest tampoco (NeoDraft.of).
        final boolean sealedQuiet = DraftRun.of(name, DraftRun.Kind.SEALED).seats().isEmpty();
        ok &= sealedQuiet;
        DraftRun.of(name).discard();
        final boolean wiped = forge.neo.NeoSettings.get("draft." + name + ".seats", null) == null;
        ok &= wiped;
        borrar(name);

        System.out.printf(Locale.ROOT,
                "  Asientos: %d con nombre (%s...), distintos=%s, releidos del disco en orden=%s,"
                        + " guardados=%s, sellado sin asientos=%s, se borran con el evento=%s, en la partida=%s%n",
                seats.size(), seats.isEmpty() ? "-" : seats.get(0).name, seatsOk, orderOk, storedOk,
                sealedQuiet, wiped, seatedOk);
        System.out.println(ok
                ? "  OK - cada rival tiene su asiento y es el mismo en los picks, el evento y el disco"
                : "  FALLO - los asientos del draft no cuadran");
    }

    /** Un mazo como texto comparable: nombre x copias, ordenado. */
    private static String poolKey(final forge.deck.CardPool pool) {
        final List<String> out = new java.util.ArrayList<>();
        for (final java.util.Map.Entry<PaperCard, Integer> e : pool) {
            out.add(e.getKey().getName() + " x" + e.getValue());
        }
        java.util.Collections.sort(out);
        return String.join("|", out);
    }

    private static List<forge.deck.CardPool> copies(final List<forge.deck.CardPool> pools) {
        final List<forge.deck.CardPool> out = new java.util.ArrayList<>();
        for (final forge.deck.CardPool p : pools) {
            final forge.deck.CardPool c = new forge.deck.CardPool();
            c.addAll(p);
            out.add(c);
        }
        return out;
    }

    /**
     * Que el mazo del draft se pueda EDITAR y que lo editado se guarde.
     *
     * <p>Tres cosas que no se ven mirando la pantalla y que rompen el modo
     * entero si fallan:
     *
     * <ol>
     *   <li>El catalogo es tu pool: ni una carta de fuera, y las cinco basicas
     *       sin techo.</li>
     *   <li>El techo de copias es lo que draftaste. Meter una carta que no
     *       tienes tiene que dar motivo, no colarse.</li>
     *   <li>Guardar escribe dentro del EVENTO — el mazo humano cambia y los
     *       siete rivales siguen ahi. Si esto falla, editar el mazo se lleva
     *       por delante el draft.</li>
     * </ol>
     */
    private static void checkEditor() {
        final String name = "neo-editcheck";
        borrar(name);

        final NeoDraft draft = NeoDraft.start(LimitedPoolType.Full);
        if (draft == null) {
            System.out.println("  FALLO: no se ha podido montar el draft de prueba del editor.");
            return;
        }
        while (!draft.isDone()) {
            final List<PaperCard> pack = draft.currentCards();
            if (pack.isEmpty()) {
                break;
            }
            draft.pick(pack.get(0));
        }
        draft.save(name);

        final DraftRun run = DraftRun.of(name);
        autoBuildSaved(run);
        final int poolAtStart = poolTotal(run.getDeck());
        final DraftDeckContext context = new DraftDeckContext(run);
        final forge.neo.deck.DeckEditor editor =
                forge.neo.deck.DeckEditor.copyOf(context, run.getDeck());

        boolean ok = context.isLimited() && !context.canRename() && !editor.canSwapAllArt();

        // 0. lo primero de todo: abrir el editor con el mazo recien montado NO
        //    puede dar un mazo ilegal. El motor lo monta con SealedDeckBuilder,
        //    y si ese devolviera OTRA impresion de la misma carta, el pool no
        //    la reconoceria: las 23 cartas del mazo saldrian marcadas como "no
        //    la tienes" y no se podria ni guardar.
        final List<PaperCard> bad = editor.illegalCards();
        if (!bad.isEmpty()) {
            System.out.printf(Locale.ROOT,
                    "  FALLO: %d cartas del mazo no se reconocen en el pool (p.ej. %s)%n",
                    bad.size(), bad.get(0).getName() + " [" + bad.get(0).getEdition() + "]");
        }
        ok &= bad.isEmpty() && editor.blockingProblem() == null && editor.isPlayable();

        // 1. el catalogo son tus picks y las basicas, NADA mas
        //
        // Y se comprueba sobre el BUSCADOR, no sobre la lista: el catalogo que
        // se ve sale de DeckEditor.find, y que el pool este bien no demuestra
        // que la busqueda no se vaya a las 33.000 cartas de Magic.
        int basics = 0;
        for (final PaperCard c : context.pool()) {
            if (DraftDeckContext.isBasic(c)) {
                basics++;
            }
        }
        ok &= basics == 5;
        ok &= context.pool().size() > basics;

        final java.util.List<PaperCard> catalogue =
                editor.find("", false, null, 5000, false).cards;
        int intruders = 0;
        String firstIntruder = null;
        for (final PaperCard c : catalogue) {
            if (DraftDeckContext.isBasic(c)) {
                continue;
            }
            // Mazo y banda son disjuntos: lo tuyo es la suma de los dos.
            if (run.getDeck().get(DeckSection.Sideboard).count(c) == 0
                    && run.getDeck().getMain().count(c) == 0) {
                intruders++;
                if (firstIntruder == null) {
                    firstIntruder = c.getName() + " [" + c.getEdition() + "]";
                }
            }
        }
        System.out.printf(Locale.ROOT,
                "  Catalogo: %d cartas | de fuera del draft: %d%s%n",
                catalogue.size(), intruders,
                firstIntruder == null ? "" : " (p.ej. " + firstIntruder + ")");
        ok &= intruders == 0;

        // 2. el techo es lo que tienes
        final PaperCard drafted = run.getDeck().get(DeckSection.Sideboard).toFlatList().get(0);
        ok &= context.owned(drafted) >= 1;
        final PaperCard outsider = outsider(context);
        if (outsider != null) {
            ok &= context.owned(outsider) == 0
                    && editor.rejectionReason(outsider) != null
                    && editor.add(outsider, 1) == 0;
        }

        // 3. lo que se edita se guarda, y los rivales siguen ahi
        //
        // Se quita una carta que este DE VERDAD en el mazo: el pool son 45
        // cartas y solo 23 entraron, asi que la primera del pool casi nunca es
        // una de ellas — quitarla no quitaria nada y la comprobacion mentiria.
        final PaperCard swamp = basic(context, "Swamp");
        final PaperCard inDeck = firstSpellInDeck(editor.getDeck());
        final int before = editor.mainCount();
        final int added = swamp == null ? 0 : editor.add(swamp, 3);
        final int removed = inDeck == null ? 0 : 1;
        if (inDeck != null) {
            editor.remove(inDeck, 1);
        }
        editor.save();

        final DeckGroup saved = group(name);
        ok &= saved != null && saved.getAiDecks().size() == 7;
        if (saved != null) {
            final Deck human = saved.getHumanDeck();
            ok &= human.getName().equals(name);
            ok &= human.getMain().countAll() == before + added - removed;
            ok &= inDeck == null
                    || human.getMain().count(inDeck) == editor.getDeck().getMain().count(inDeck);
            ok &= swamp == null || human.getMain().count(swamp) >= added;
            // Y el pool sigue entero: editar el mazo no toca lo que draftaste.
            // Antes del 23-09-2026 quitar una carta del mazo de un draft la
            // DUPLICABA en la banda, y esta comprobacion comparaba el mazo
            // guardado consigo mismo, asi que no lo veia.
            ok &= poolTotal(human) == poolAtStart;
        }

        // 4. vaciar y volver a montar no crea ni destruye cartas
        final int cleared = editor.clearToPool();
        final boolean clearOk = editor.mainCount() == 0 && poolTotal(editor.getDeck()) == poolAtStart;
        final int rebuilt = editor.autoBuildFromPool();
        final boolean rebuildOk = rebuilt >= 40 && editor.isPlayable()
                && poolTotal(editor.getDeck()) == poolAtStart;
        System.out.printf(Locale.ROOT,
                "  Vaciar: %d cartas al pool (%s) | montar solo: %d cartas (%s) | pool %d%n",
                cleared, clearOk ? "bien" : "MAL", rebuilt, rebuildOk ? "bien" : "MAL",
                poolTotal(editor.getDeck()));
        ok &= clearOk && rebuildOk;

        System.out.println();
        System.out.printf(Locale.ROOT,
                "  Editor: catalogo de %d (5 basicas) | +%d pantanos | -%d | mazo %d -> %d%n",
                context.pool().size(), added, removed, before,
                saved == null ? -1 : saved.getHumanDeck().getMain().countAll());
        System.out.println(ok
                ? "  OK - el mazo del draft se edita con tu pool y se guarda en el evento"
                : "  FALLO - revisa DraftDeckContext");

        borrar(name);
    }

    /**
     * Las basicas NEVADAS que draftas son tuyas (Discord, 12-12-2026: <i>"all
     * of the basic snow lands that I drafted were seemingly converted into
     * regular basics"</i>).
     *
     * <p>Un draft de Kaldheim cogiendo las nevadas que salgan: tienen que estar
     * en el catalogo con su cuenta, salir del pool al meterlas en el mazo y
     * volver al quitarlas. Antes contaban como basicas gratis
     * ({@code isBasicLand()} dice que si) y no salian en ningun sitio.
     */
    private static void checkSnowBasics() {
        final forge.card.CardEdition khm = forge.model.FModel.getMagicDb().getEditions().get("KHM");
        if (khm == null || !khm.hasBoosterTemplate()) {
            System.out.println("  (sin KHM: me salto las basicas nevadas)");
            return;
        }
        final String name = "neo-snowcheck";
        borrar(name);
        final NeoDraft draft = NeoDraft.start(khm);
        if (draft == null) {
            System.out.println("  FALLO: no se ha podido montar un draft de KHM");
            return;
        }
        while (!draft.isDone()) {
            final List<PaperCard> pack = draft.currentCards();
            if (pack.isEmpty()) {
                break;
            }
            PaperCard pick = pack.get(0);
            for (final PaperCard c : pack) {
                if (isSnowBasic(c)) {
                    pick = c;
                    break;
                }
            }
            draft.pick(pick);
        }
        draft.save(name);

        final DraftRun run = DraftRun.of(name);
        final Deck deck = run.getDeck();
        PaperCard snow = null;
        int drafted = 0;
        for (final forge.deck.CardPool section : new forge.deck.CardPool[] {
                deck.get(DeckSection.Sideboard), deck.getMain()}) {
            for (final java.util.Map.Entry<PaperCard, Integer> e : section) {
                if (isSnowBasic(e.getKey())) {
                    drafted += e.getValue();
                    if (snow == null) {
                        snow = e.getKey();
                    }
                }
            }
        }
        if (snow == null) {
            System.out.println("  FALLO: el draft de KHM no ha dado ninguna basica nevada");
            borrar(name);
            return;
        }
        final DraftDeckContext context = new DraftDeckContext(run);
        final forge.neo.deck.DeckEditor editor = forge.neo.deck.DeckEditor.copyOf(context, deck);
        // owned() cuenta por NOMBRE: con dos artes de la misma, una sola vez.
        final java.util.Map<String, Integer> byName = new java.util.HashMap<>();
        for (final PaperCard c : context.pool()) {
            if (isSnowBasic(c)) {
                byName.put(c.getName(), context.owned(c));
            }
        }
        final int ownedSnow = byName.values().stream().mapToInt(Integer::intValue).sum();
        boolean inCatalogue = false;
        for (final PaperCard c : editor.find("", false, null, 5000, false).cards) {
            if (isSnowBasic(c)) {
                inCatalogue = true;
                break;
            }
        }
        final int poolBefore = poolTotal(editor.getDeck());
        final int sideBefore = editor.getDeck().get(DeckSection.Sideboard).count(snow);
        final int inMainBefore = editor.getDeck().getMain().count(snow);
        final int added = sideBefore > 0 ? editor.add(snow, 1) : 0;
        final boolean tookFromPool = sideBefore == 0
                || (added == 1 && editor.getDeck().get(DeckSection.Sideboard).count(snow) == sideBefore - 1);
        if (added == 1) {
            editor.remove(snow, 1);
        }
        final boolean backInPool = editor.getDeck().get(DeckSection.Sideboard).count(snow) == sideBefore
                && editor.getDeck().getMain().count(snow) == inMainBefore
                && poolTotal(editor.getDeck()) == poolBefore;
        final boolean ok = ownedSnow == drafted && inCatalogue && tookFromPool && backInPool
                && !DraftDeckContext.isBasic(snow);
        System.out.printf(Locale.ROOT,
                "  Nevadas de KHM: %d draftadas | %d en el catalogo como tuyas (%s) | meter %s | quitar %s%n",
                drafted, ownedSnow, inCatalogue ? "se ven" : "NO SE VEN",
                tookFromPool ? "sale del pool" : "NO sale del pool", backInPool ? "vuelve" : "NO vuelve");
        System.out.println(ok
                ? "  OK - las basicas nevadas que draftas son cartas tuyas"
                : "  FALLO - las nevadas se tratan como basicas gratis (DeckEditor.isFreeBasic)");
        borrar(name);
    }

    private static boolean isSnowBasic(final PaperCard c) {
        return c.getRules() != null && c.getRules().getType().isBasicLand() && c.getRules().getType().isSnow();
    }

    /**
     * Un draft guardado con el formato de antes del 23-09-2026 — banda con el
     * pool ENTERO y el mazo como copia — se pasa al de ahora al abrirlo, una
     * sola vez, sin perder ni ganar cartas.
     */
    private static void checkOldFormat() {
        final String name = "neo-oldformatcheck";
        borrar(name);
        final NeoDraft draft = NeoDraft.start(LimitedPoolType.Full);
        if (draft == null) {
            System.out.println("  FALLO: no se ha podido montar el draft de prueba del formato viejo.");
            return;
        }
        while (!draft.isDone()) {
            final List<PaperCard> pack = draft.currentCards();
            if (pack.isEmpty()) {
                break;
            }
            draft.pick(pack.get(0));
        }
        final DeckGroup group = draft.save(name);
        final Deck human = group.getHumanDeck();
        final int poolSize = poolTotal(human);

        // Como lo dejaba el codigo viejo: el mazo es una COPIA, la banda intacta.
        final forge.deck.CardPool built = LimitedAutoBuild.build(
                LimitedAutoBuild.poolOf(human), null);
        human.getMain().clear();
        if (built != null) {
            human.getMain().addAll(built);
        }
        forge.model.FModel.getDecks().getDraft().add(group);
        forge.neo.NeoSettings.set("draft." + name + ".split", null);
        forge.neo.NeoSettings.save();

        final DraftRun run = DraftRun.of(name);           // aqui se pasa
        final int afterFirst = poolTotal(run.getDeck());
        final int mainAfter = run.getDeck().getMain().countAll();
        final int afterSecond = poolTotal(DraftRun.of(name).getDeck());   // y no otra vez

        final boolean ok = built != null && afterFirst == poolSize && afterSecond == poolSize
                && mainAfter == built.countAll();
        System.out.printf(Locale.ROOT,
                "  Formato viejo: pool %d -> %d al abrirlo -> %d la segunda vez | mazo %d%n",
                poolSize, afterFirst, afterSecond, mainAfter);
        System.out.println(ok
                ? "  OK - un draft de antes se pasa al formato nuevo sin perder cartas"
                : "  FALLO - revisa DraftRun.splitIfNeeded");
        borrar(name);
    }

    /**
     * Las partidas de un evento, JUGADAS (el motor contesta por el humano), con
     * los mismos parametros que manda el marcador ({@code NeoAppDraft
     * .playEventMatch}): la tanda o una libre contra un rival, una libre
     * contra tres al azar a la vez, y al mejor de tres con banquillo.
     *
     * <p>Es lo que no se ve comprobando reglas: que el motor arranque una
     * partida de Draft a cuatro con mazos de 40, y que el Bo3 entre partidas
     * se lleve bien con el pool en la banda.
     */
    private static void checkGames() {
        final String name = "neo-gamescheck";
        borrar(name);
        final NeoDraft draft = NeoDraft.start(LimitedPoolType.Full);
        if (draft == null) {
            System.out.println("  FALLO: no se ha podido montar el draft de las partidas.");
            return;
        }
        while (!draft.isDone()) {
            final List<PaperCard> pack = draft.currentCards();
            if (pack.isEmpty()) {
                break;
            }
            draft.pick(pack.get(0));
        }
        draft.save(name);
        final DraftRun run = DraftRun.of(name);
        final Deck mine = autoBuildSaved(run);
        final List<Deck> rivals = run.opponents();

        final forge.neo.match.NeoGame.Result one = play(mine, List.of(rivals.get(0)), 1);
        final List<Deck> shuffled = new java.util.ArrayList<>(rivals);
        java.util.Collections.shuffle(shuffled);
        final forge.neo.match.NeoGame.Result three = play(mine, shuffled.subList(0, 3), 1);
        final forge.neo.match.NeoGame.Result bo3 = play(mine, List.of(rivals.get(1)), 3);

        final boolean ok = done(one) && done(three) && done(bo3)
                && existe(name) && poolTotal(run.getDeck()) == poolTotal(mine);
        System.out.printf(Locale.ROOT,
                "  Partidas: 1v1 %s | 1 contra 3 %s | Bo3 %s%n",
                describe(one), describe(three), describe(bo3));
        System.out.println(ok
                ? "  OK - el mazo del evento se juega: uno contra uno, contra varios y al mejor de tres"
                : "  FALLO - revisa NeoAppDraft.playEventMatch / NeoGame con mazos de limitado");
        borrar(name);
    }

    private static boolean done(final forge.neo.match.NeoGame.Result r) {
        return r != null && r.completed && r.turns > 0;
    }

    private static String describe(final forge.neo.match.NeoGame.Result r) {
        return r == null ? "REVENTADA" : (r.completed ? "acabada" : "SIN ACABAR")
                + " en " + r.turns + " turnos, gana " + r.winner;
    }

    private static forge.neo.match.NeoGame.Result play(final Deck mine, final List<Deck> rivals,
                                                       final int games) {
        try {
            return forge.neo.match.NeoGame.play(mine, rivals.size(),
                    forge.neo.match.NeoMatchUI.Mode.AUTO_PLAY, 240, false, null, null, true,
                    forge.neo.match.NeoFormat.DRAFT, rivals, games);
        } catch (final Exception e) {
            System.out.println("  FALLO: la partida ha reventado: " + e);
            e.printStackTrace();
            return null;
        }
    }

    /**
     * Pulsa "Montar solo" sobre el evento guardado y lo guarda, como haria el
     * jugador. Devuelve el mazo ya releido del almacen.
     */
    static Deck autoBuildSaved(final DraftRun run) {
        final forge.neo.deck.DeckEditor editor = forge.neo.deck.DeckEditor.copyOf(
                new DraftDeckContext(run), run.getDeck());
        editor.autoBuildFromPool();
        editor.save();
        return run.getDeck();
    }

    private static int basicsIn(final Deck deck) {
        int n = 0;
        for (final forge.deck.CardPool section : new forge.deck.CardPool[] {
                deck.get(DeckSection.Sideboard), deck.getMain()}) {
            for (final java.util.Map.Entry<PaperCard, Integer> e : section) {
                if (DraftDeckContext.isBasic(e.getKey())) {
                    n += e.getValue();
                }
            }
        }
        return n;
    }

    /** Las cartas del pool que no son basicas, mazo y banda juntos. */
    static int poolTotal(final Deck deck) {
        return LimitedAutoBuild.poolOf(deck).size();
    }

    /** La primera carta del mazo que no sea una tierra basica. */
    private static PaperCard firstSpellInDeck(final Deck deck) {
        for (final java.util.Map.Entry<PaperCard, Integer> e : deck.getMain()) {
            if (!e.getKey().getRules().getType().isBasicLand()) {
                return e.getKey();
            }
        }
        return null;
    }

    /** Una carta que NO esta en el pool, para probar que no se cuela. */
    private static PaperCard outsider(final DraftDeckContext context) {
        for (final PaperCard c : forge.model.FModel.getMagicDb().getCommonCards().getUniqueCards()) {
            if (!c.getRules().getType().isBasicLand() && context.owned(c) == 0) {
                return c;
            }
        }
        return null;
    }

    private static PaperCard basic(final DraftDeckContext context, final String name) {
        for (final PaperCard c : context.pool()) {
            if (c.getName().equals(name)) {
                return c;
            }
        }
        return null;
    }

    private static DeckGroup group(final String name) {
        for (final DeckGroup g : forge.model.FModel.getDecks().getDraft()) {
            if (g.getName().equals(name)) {
                return g;
            }
        }
        return null;
    }

    /**
     * Las reglas del evento: dos derrotas y el draft se borra.
     *
     * <p>Es la parte que NO se puede comprobar jugando de verdad sin echar dos
     * partidas enteras, y la que peor se lleva un fallo: si el borrado no
     * funciona te quedas con un draft eliminado ocupando sitio; si funciona de
     * mas, te borra uno vivo.
     */
    private static void checkRun() {
        final String name = "neo-runcheck";
        borrar(name);

        final NeoDraft draft = NeoDraft.start(LimitedPoolType.Full);
        if (draft == null) {
            System.out.println("  FALLO: no se ha podido montar el draft de prueba del evento.");
            return;
        }
        while (!draft.isDone()) {
            final List<PaperCard> pack = draft.currentCards();
            if (pack.isEmpty()) {
                break;
            }
            draft.pick(pack.get(0));
        }
        draft.save(name);

        final DraftRun run = DraftRun.of(name);
        // De fabrica NO es Arena: la tanda de Forge, que no borra nada.
        boolean ok = !run.isArena() && run.canChangeArena();

        // --- la tanda: se juega contra todos, gane o pierda, y se repite ---
        // Y lo que queda baja con CADA partida, tambien con las derrotas:
        // Android pinta getRemaining tal cual, y hasta el 02-10-2026 decia
        // "quedan 7" tras seis derrotas.
        boolean remainingOk = run.getRemaining() == run.opponents().size();
        for (int i = 0; i < run.opponents().size(); i++) {
            run.record(i % 2 == 0);
            remainingOk &= run.getRemaining() == run.opponents().size() - (i + 1);
        }
        final boolean gauntletOk = run.isCompleted() && !run.isEliminated() && existe(name)
                && run.getWins() + run.getLosses() == run.opponents().size()
                && run.getRemaining() == 0
                && !run.canChangeArena();
        System.out.printf(Locale.ROOT,
                "  Tanda: lo que queda baja con cada partida, gane o pierda: %s%n",
                remainingOk ? "si" : "NO");
        ok &= remainingOk;
        run.restart();
        final boolean restartOk = run.getWins() == 0 && run.getLosses() == 0 && !run.isOver()
                && run.canChangeArena();
        System.out.printf(Locale.ROOT,
                "  Tanda: acaba tras %d partidas sin borrar nada: %s | se repite: %s%n",
                run.opponents().size(), gauntletOk ? "si" : "NO", restartOk ? "si" : "NO");
        ok &= gauntletOk && restartOk;

        // --- modo Arena: dos derrotas y se borra ---
        run.setArena(true);
        ok &= run.isArena() && run.opponents().size() == 7
                && !run.isOver()
                && run.nextOpponent() != null;

        run.record(true);                       // una victoria
        ok &= run.getWins() == 1 && !run.isOver();

        run.record(false);                      // primera derrota: sigue vivo
        ok &= run.getLosses() == 1 && !run.isOver() && existe(name);
        // En Arena perder no acerca el final: quedan los que faltan por batir.
        ok &= run.getRemaining() == run.opponents().size() - 1;

        run.record(false);                      // segunda: fuera y borrado
        ok &= run.isEliminated() && run.isOver() && !existe(name);

        System.out.println();
        System.out.println(ok
                ? "  OK - el evento cuenta bien y a la segunda derrota borra el draft"
                : "  FALLO - las reglas del evento no se aplican");

        // Por si el borrado fallo, que no quede rastro en la carpeta del usuario.
        borrar(name);
    }

    /** Borra solo si existe: el almacen de Forge lanza NPE si no esta. */
    private static void borrar(final String name) {
        if (existe(name)) {
            forge.model.FModel.getDecks().getDraft().delete(name);
        }
        // Y su marca de formato (DraftRun.markSplit): no dejar rastro en el
        // neo.properties del jugador.
        for (final String field : new String[] {"split", "arena", "wins", "losses", "seats"}) {
            forge.neo.NeoSettings.set("draft." + name + "." + field, null);
        }
        forge.neo.NeoSettings.save();
    }

    private static boolean existe(final String name) {
        for (final DeckGroup g : forge.model.FModel.getDecks().getDraft()) {
            if (g.getName().equals(name)) {
                return true;
            }
        }
        return false;
    }
}
