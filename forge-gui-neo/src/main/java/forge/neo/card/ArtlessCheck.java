package forge.neo.card;

import java.util.Locale;

import forge.deck.CardPool;
import forge.item.PaperCard;
import forge.model.FModel;

/**
 * <b>Con "Ocultar las cartas sin arte", no queda ninguna en el juego</b>
 * ({@code run.cmd artlesscheck}). Ver {@link ArtlessCards}.
 *
 * <p>Arranca el motor con el ajuste puesto ({@code NeoMain} pone
 * {@code -Dneo.cards.hideArtless} antes de cargar) y mira:
 * <ol>
 *   <li>que no quede ninguna carta en la edicion desconocida ("???") salida de
 *       un fichero de carta;</li>
 *   <li>que el motor SI conozca A-Faceless Haven (su fichero esta) y aun asi no
 *       la deje en el juego: ni en la base de cartas, ni en el catalogo, ni entre
 *       los comandantes (A-Baba Lysaga);</li>
 *   <li>que un mazo tuyo con A-Faceless Haven la conserve (el motor la carga a
 *       peticion: el ajuste quita lo que se ofrece, no toca tus mazos);</li>
 *   <li>que una A- CON expansion e imagen (A-Dawnbringer Cleric) siga: el ajuste
 *       quita las sin arte, no todas las Alchemy;</li>
 *   <li>que las reliquias de Ascenso, que tambien van a "???" pero son nuestras,
 *       sigan estando.</li>
 * </ol>
 */
public final class ArtlessCheck {

    private ArtlessCheck() {
    }

    private static int passed;
    private static int failed;

    public static void run() {
        passed = 0;
        failed = 0;
        final forge.card.CardDb db = FModel.getMagicDb().getCommonCards();

        check(ArtlessCards.hiddenThisSession(), "el motor ha arrancado con las cartas sin arte fuera",
                "el ajuste no ha llegado al motor: se arranco con ellas dentro");

        final int left = ArtlessCards.present().size();
        check(left == 0, "ninguna carta sin expansion en el juego",
                left + " cartas sin expansion siguen en el juego: " + ArtlessCards.present());

        final String faceless = "A-Faceless Haven";
        check(db.getRules(faceless, false) != null && db.getCard(faceless) == null,
                faceless + ": el motor la conoce (su fichero esta) y no la deja en el juego",
                faceless + ": reglas " + (db.getRules(faceless, false) != null) + ", carta " + db.getCard(faceless));

        boolean inCatalog = false;
        for (final PaperCard p : db.getUniqueCards()) {
            inCatalog |= faceless.equals(p.getName());
        }
        check(!inCatalog, "y no sale en el catalogo (constructor y Enciclopedia)",
                faceless + " sigue en el catalogo");

        boolean baba = false;
        for (final java.util.Map.Entry<PaperCard, Integer> e : FModel.getCommanderPool()) {
            baba |= "A-Baba Lysaga, Night Witch".equals(e.getKey().getName());
        }
        check(!baba, "A-Baba Lysaga, Night Witch no esta entre los comandantes",
                "A-Baba Lysaga, Night Witch sigue entre los comandantes");

        // Un mazo TUYO que la lleve la conserva: el motor la carga a peticion
        // al leerlo (StaticData.attemptToLoadCard, sin mirar el interruptor).
        // Es lo que se quiere: el ajuste quita lo que se OFRECE, no cambia tus
        // mazos sin preguntar. Va al final de lo que mira la base de cartas,
        // porque desde aqui esa carta vuelve a existir en esta sesion.
        final CardPool deck = new CardPool();
        deck.add(faceless, 1);
        String loaded = null;
        for (final java.util.Map.Entry<PaperCard, Integer> e : deck) {
            loaded = e.getKey().getName();
        }
        check(faceless.equals(loaded), "un mazo tuyo que la lleve la conserva (" + loaded + ")",
                "un mazo con " + faceless + " carga " + loaded);

        final PaperCard withArt = db.getCard("A-Dawnbringer Cleric");
        check(withArt != null, "A-Dawnbringer Cleric, Alchemy con expansion e imagen, sigue ("
                        + (withArt == null ? "-" : withArt.getEdition()) + ")",
                "A-Dawnbringer Cleric ha desaparecido: el ajuste quita mas de la cuenta");

        forge.neo.ascent.AscentRelics.install();
        final java.util.List<forge.neo.ascent.AscentRelic> relics = forge.neo.ascent.AscentRelics.all();
        final PaperCard relic = relics.isEmpty() ? null : forge.neo.ascent.AscentRelics.cardOf(relics.get(0));
        check(relic != null, "las reliquias de Ascenso siguen (" + (relic == null ? "-" : relic.getName()) + ")",
                "las reliquias de Ascenso han desaparecido");

        // Las fichas que llegan sin expansion (Discord, 23-10-2026: el Gingerbrute
        // de Ginger, Queen of Sweets salia sin imagen). Ver TokenKeys.
        final String ginger = TokenKeys.complete("t:gingerbrute");
        check("t:gingerbrute|FRC|12".equals(ginger),
                "una ficha sin expansion se completa con la que la lista (" + ginger + ")",
                "el Gingerbrute sigue sin expansion: " + ginger);
        check("t:w_1_1_soldier|M10".equals(TokenKeys.complete("t:w_1_1_soldier|M10")),
                "una ficha que ya trae expansion no se toca", "se ha tocado una ficha con expansion");
        check("t:no_existe_esta_ficha".equals(TokenKeys.complete("t:no_existe_esta_ficha")),
                "una ficha que nadie lista se queda como estaba", "se ha inventado una expansion");

        checkTokenBackFace();

        // La imagen propia y las fichas que crea una carta (Discord, 23-10-2026).
        final String tokenPath = String.valueOf(OwnImage.shownPath("t:gingerbrute"));
        check("tokens/FRC/12_gingerbrute.jpg".equals(tokenPath),
                "la imagen propia de una ficha va donde la buscaria el juego (" + tokenPath + ")",
                "la ficha iria a " + tokenPath);
        final forge.item.PaperCard krenko = forge.model.FModel.getMagicDb().getCommonCards().getCard("Krenko, Mob Boss");
        final forge.item.PaperCard gingerCard = forge.model.FModel.getMagicDb().getCommonCards().getCard("Ginger, Queen of Sweets");
        final String cardPath = gingerCard == null ? "null" : String.valueOf(OwnImage.shownPath(gingerCard.getImageKey(false)));
        check(cardPath.startsWith("cards/FRC/Ginger, Queen of Sweets") && cardPath.endsWith(".jpg"),
                "y la de una carta, en su impresion (" + cardPath + ")", "la carta iria a " + cardPath);
        check(".png".equals(OwnImage.extensionOf("mia.PNG")) && OwnImage.extensionOf("mia.gif") == null,
                "se aceptan JPG y PNG y nada mas", "las extensiones no van bien");
        checkOwnFolder(db);
        final java.util.List<String> krenkoTokens = new java.util.ArrayList<>();
        for (final forge.game.card.CardView t : CardTokens.of(krenko)) {
            krenkoTokens.add(t.getName());
        }
        check(krenkoTokens.size() == 1 && krenkoTokens.get(0).contains("Goblin"),
                "Krenko crea su Goblin (" + krenkoTokens + ")", "las fichas de Krenko: " + krenkoTokens);
        final java.util.List<forge.game.card.CardView> gingerTokens = CardTokens.of(gingerCard);
        check(gingerTokens.size() == 1 && gingerTokens.get(0).getCurrentState().getImageKey(null).startsWith("t:gingerbrute|FRC"),
                "Ginger crea su Gingerbrute, con la imagen de FRC", "las fichas de Ginger: " + gingerTokens.size());
        check(CardTokens.of(forge.model.FModel.getMagicDb().getCommonCards().getCard("Grizzly Bears")).isEmpty(),
                "una carta que no crea fichas no ensenya ninguna", "Grizzly Bears crea fichas?");

        // "Bajar todas las fichas" tambien las de borde antiguo que Scryfall no
        // tiene y Forge sirve de su lista (Discord, 25-10-2026: OBC, PAST, TDLS).
        final String djinn = TokenArtDownload.hostedUrlForTest("c_5_5_a_djinn_flying");
        check(djinn != null && djinn.contains("/PAST/"),
                "una ficha que solo esta en Astral Cards sale de la lista de Forge (" + djinn + ")",
                "la ficha de Astral Cards no encuentra su direccion: " + djinn);
        // Y todas las que SOLO salen en esas expansiones (Scryfall no las tiene).
        final java.util.Set<String> oldBorder = java.util.Set.of("OBC", "PAST", "TDLS");
        int only = 0;
        final java.util.List<String> lost = new java.util.ArrayList<>();
        for (final java.util.Map.Entry<String, java.util.List<String[]>> e : TokenArtDownload.allPrintings().entrySet()) {
            if (e.getValue().stream().allMatch(w -> w.length > 2 && oldBorder.contains(w[2]))) {
                only++;
                if (TokenArtDownload.hostedUrlForTest(e.getKey()) == null) {
                    lost.add(e.getKey());
                }
            }
        }
        check(only > 0 && lost.isEmpty(),
                "las " + only + " fichas que solo estan en OBC, PAST o TDLS tienen todas su direccion",
                only + " fichas solo de borde antiguo; sin direccion: " + lost);

        // Y de verdad: una imagen propia para una ficha que no tiene, y el juego la encuentra.
        try {
            final String key = "t:zz_ficha_de_prueba";
            final java.io.File src = java.io.File.createTempFile("neo-propia", ".png");
            final java.awt.image.BufferedImage img = new java.awt.image.BufferedImage(4, 4,
                    java.awt.image.BufferedImage.TYPE_INT_RGB);
            javax.imageio.ImageIO.write(img, "png", src);
            final boolean before = CardImages.hasImageOnDisk(key);
            final java.io.File written = CardImages.useOwnImage(key, src);
            final boolean after = CardImages.hasImageOnDisk(key);
            check(!before && written != null && written.getName().equals("zz_ficha_de_prueba.png") && after,
                    "una imagen propia se copia y el juego la encuentra (" + written + ")",
                    "la imagen propia no se encuentra: antes=" + before + " despues=" + after + " en " + written);
            check(OwnImage.isOwn(key), "y queda marcada como tuya", "no queda marcada como propia");
            // Lo que CardImages.load mira ANTES que la calidad elegida y la
            // traducida (Discord, 24-11-2026: con la impresion en alta bajada,
            // la propia no se veia).
            check(written != null && written.equals(OwnImage.ownFile(key)),
                    "y es la que se pinta antes que ninguna (ownFile)", "ownFile da " + OwnImage.ownFile(key));
            OwnImage.restore(key);
            check(OwnImage.ownFile(key) == null, "sin la propia, ownFile no da nada", "ownFile sigue dando algo");
            check(written != null && !written.exists() && !OwnImage.isOwn(key),
                    "volver a la original la quita (no habia otra)", "la propia sigue ahi tras volver");

            // Sobre una imagen que YA estaba (25-10-2026, constructor): se aparta y vuelve.
            final java.io.File downloaded = OwnImage.target(key, ".jpg");
            downloaded.getParentFile().mkdirs();
            javax.imageio.ImageIO.write(img, "jpg", downloaded);
            final long size = downloaded.length();
            // Forge recuerda el .jpg que acaba de encontrar (ImageKeys.cachedCards)...
            forge.ImageKeys.getImageFile(key);
            final java.io.File mine = CardImages.useOwnImage(key, src);
            // ...y con la propia en .png tiene que dar la .png, no el .jpg que ya
            // no esta (Discord, 26-10-2026: "the image replacement doesn't work").
            final java.io.File found = forge.ImageKeys.getImageFile(key);
            check(found != null && mine != null && found.getPath().equals(mine.getPath()),
                    "Forge encuentra la propia en .png, no el .jpg que recordaba",
                    "Forge sigue dando " + found + " en vez de " + mine);
            check(mine != null && mine.isFile() && !downloaded.exists()
                            && new java.io.File(downloaded.getPath() + ".original").isFile(),
                    "la imagen que habia se aparta, no se borra", "la que habia: " + downloaded.exists()
                            + ", apartada: " + new java.io.File(downloaded.getPath() + ".original").isFile());
            CardImages.restoreOriginalImage(key);
            check(downloaded.isFile() && downloaded.length() == size && !mine.exists() && !OwnImage.isOwn(key),
                    "y al volver a la original esta igual que antes", "no ha vuelto la original");
            downloaded.delete();
            src.delete();

            // Un fondo de pantalla (25-10-2026): se queda con forma de carta y
            // a tamanyo de Scryfall, no aplastado ni con 8 millones de pixeles.
            final java.io.File wall = java.io.File.createTempFile("neo-fondo", ".jpg");
            javax.imageio.ImageIO.write(new java.awt.image.BufferedImage(3840, 2160,
                    java.awt.image.BufferedImage.TYPE_INT_RGB), "jpg", wall);
            final java.io.File fitted = CardImages.useOwnImage(key, wall);
            final java.awt.image.BufferedImage got = fitted == null ? null : javax.imageio.ImageIO.read(fitted);
            final double ratio = got == null ? 0 : (double) got.getWidth() / got.getHeight();
            check(got != null && got.getWidth() <= OwnImage.MAX_WIDTH && got.getHeight() <= OwnImage.MAX_HEIGHT
                            && Math.abs(ratio - 5.0 / 7.0) < 0.02,
                    "un fondo de pantalla de 3840x2160 se recorta a forma de carta y se reduce ("
                            + (got == null ? "?" : got.getWidth() + "x" + got.getHeight()) + ")",
                    "el fondo de pantalla se ha guardado como " + (got == null ? "nada" : got.getWidth() + "x" + got.getHeight()));
            OwnImage.restore(key);
            wall.delete();

            // La otra cara de una carta de transformar (Discord, 30-11-2026: "don't
            // see an option for the back of the transformed side"): el
            // constructor la pone con getImageKey(true), y va a SU fichero, sin
            // tocar el de delante.
            final forge.item.PaperCard delver = forge.model.FModel.getMagicDb().getCommonCards().getCard("Delver of Secrets");
            if (delver == null) {
                check(false, "", "no esta Delver of Secrets para probar la otra cara");
            } else {
                final String frontKey = delver.getImageKey(false);
                final String backKey = delver.getImageKey(true);
                final String backPath = String.valueOf(OwnImage.shownPath(backKey));
                check(backPath.contains("Insectile Aberration") && !backPath.equals(OwnImage.shownPath(frontKey)),
                        "la otra cara va a su propio fichero (" + backPath + ")",
                        "la otra cara iria a " + backPath + " (delante: " + OwnImage.shownPath(frontKey) + ")");
                final boolean frontWasOwn = OwnImage.isOwn(frontKey);
                final java.io.File back = CardImages.useOwnImage(backKey, src2(img));
                check(back != null && OwnImage.isOwn(backKey) && OwnImage.isOwn(frontKey) == frontWasOwn
                                && back.equals(OwnImage.ownFile(backKey)),
                        "la propia de la otra cara se pone sin tocar la de delante",
                        "otra cara: " + back + ", propia=" + OwnImage.isOwn(backKey)
                                + ", delante cambiada=" + (OwnImage.isOwn(frontKey) != frontWasOwn));
                CardImages.restoreOriginalImage(backKey);
                check(!OwnImage.isOwn(backKey) && (back == null || !back.exists() || !OwnImage.isOwn(backKey)),
                        "y se puede volver a la original de la otra cara", "la otra cara sigue con la propia");
            }
        } catch (final Exception e) {
            check(false, "", "no se pudo probar la imagen propia: " + e);
        }

        // El arte de las fichas de tu mazo (Discord, 23-12-2026). Ver TokenArt.
        // Al final: arranca JavaFX, y entonces una imagen de las de arriba se
        // estaria leyendo cuando toca borrarla.
        try {
            TokenArtCheck.run((ok, what) -> check(ok, what, "NO: " + what));
        } catch (final Exception e) {
            check(false, "", "el arte de las fichas ha fallado: " + e);
        }

        System.out.printf(Locale.ROOT, "%n  %d bien, %d mal%n", passed, failed);
        if (failed > 0) {
            // TokenArtCheck arranca JavaFX: sin esto, en rojo no se cierra nunca.
            javafx.application.Platform.exit();
            throw new IllegalStateException(failed + " comprobacion(es) de las cartas sin arte han fallado");
        }
    }

    /**
     * La cara de atras de Incubator (Discord, 06-12-2026): la clave que da el
     * motor tiene que encontrar el fichero que deja el descargador de Forge.
     */
    private static void checkTokenBackFace() {
        final forge.item.PaperToken incubator = forge.model.FModel.getMagicDb().getAllTokens()
                .getToken("incubator_c_0_0_a_phyrexian", "MOM");
        final String key = incubator == null ? "" : incubator.getImageKey(true);
        final String[] parts = key.replace("$alt", "").replace("t:", "").split("\\|");
        check(key.endsWith("$alt") && parts.length == 3 && "phyrexian".equals(parts[0]),
                "Incubator tiene cara de atras (" + key + ")", "la clave de su cara de atras: " + key);
        if (parts.length != 3) {
            return;
        }
        check(key.equals(TokenKeys.complete(key)), "al pedirla sigue siendo la cara de atras",
                "se pediria la cara de delante: " + TokenKeys.complete(key));
        final java.io.File saved = new java.io.File(forge.localinstance.properties.ForgeConstants.CACHE_TOKEN_PICS_DIR,
                parts[1] + "/" + parts[2] + "_" + parts[0] + ".jpg");
        final boolean mine = !saved.exists();
        try {
            if (mine) {
                saved.getParentFile().mkdirs();
                java.nio.file.Files.write(saved.toPath(), new byte[] {1});
            }
            forge.ImageKeys.clearMissingCards();
            final java.io.File found = forge.ImageKeys.getImageFile(TokenKeys.fileKey(key));
            check(found != null && found.getName().equals(saved.getName()),
                    "y una vez bajada se encuentra (" + saved.getName() + ")", "bajada, pero no se encuentra: " + found);
        } catch (final java.io.IOException e) {
            check(false, "", "no se pudo probar: " + e);
        } finally {
            if (mine) {
                saved.delete();
            }
        }
    }

    /**
     * La carpeta pics/own (Discord, 04-11-2026: 12.000 cartas en su idioma que
     * la inglesa bajada tapaba). Con su nombre de arte, se encuentra; sin ella,
     * nada. Lo de dentro de load() - que gana a la bajada - es una linea antes
     * de todo lo demas; lo que puede romperse es el NOMBRE, y eso es esto.
     */
    private static void checkOwnFolder(final forge.card.CardDb db) {
        final PaperCard sol = db.getCard("Sol Ring");
        if (sol == null) {
            check(false, "", "no esta Sol Ring para probar pics/own");
            return;
        }
        final String key = sol.getImageKey(false);
        final java.io.File f = new java.io.File(new java.io.File(OfflineArt.ownDir(), "s"), "Sol Ring.jpg");
        final boolean was = f.exists();
        try {
            OfflineArt.forget();
            if (!was) {
                f.getParentFile().mkdirs();
                java.nio.file.Files.write(f.toPath(), new byte[] {1});
            }
            final java.io.File found = OfflineArt.own(key, false);
            check(f.equals(found), "pics/own/s/Sol Ring.jpg se encuentra por el nombre de la carta",
                    "pics/own no encuentra Sol Ring: " + found);
            check(OfflineArt.own(key, true) == null, "y sin su .artcrop.jpg, el recorte no sale de ahi",
                    "el recorte sale de pics/own sin fichero");
        } catch (final java.io.IOException e) {
            check(false, "", "no se ha podido escribir en pics/own: " + e);
        } finally {
            if (!was) {
                f.delete();
            }
            OfflineArt.forget();
        }
    }

    /** Un PNG de prueba de 4x4 en un temporal. */
    private static java.io.File src2(final java.awt.image.BufferedImage img) throws java.io.IOException {
        final java.io.File f = java.io.File.createTempFile("neo-propia-detras", ".png");
        f.deleteOnExit();
        javax.imageio.ImageIO.write(img, "png", f);
        return f;
    }

    private static void check(final boolean ok, final String good, final String bad) {
        if (ok) {
            passed++;
            System.out.println("  [OK ] " + good);
        } else {
            failed++;
            System.out.println("  [MAL] " + bad);
        }
    }
}
