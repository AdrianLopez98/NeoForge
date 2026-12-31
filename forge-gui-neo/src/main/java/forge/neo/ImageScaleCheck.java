package forge.neo;

import java.util.Locale;
import java.util.Random;

import forge.neo.card.Resample;

/**
 * El reescalado de las cartas, sin ventana ({@code run.cmd imagecheck}).
 *
 * <p>Lo que se comprueba es lo que haria que las cartas se vieran MAL sin dar
 * ningun error: que el tamano no sea el pedido, que un color plano cambie de
 * tono, que la imagen se oscurezca o aclare al reducirla, que los pixeles
 * transparentes de las esquinas destinan a sus vecinos, o que los pesos
 * negativos de Lanczos se salgan de 0-255. Ver {@link Resample}.
 */
public final class ImageScaleCheck {

    private ImageScaleCheck() {
    }

    private static int passed;
    private static int failed;

    public static void run() {
        passed = 0;
        failed = 0;

        // 1. El tamano que se pide.
        final int[] big = solid(488, 680, 0xFF336699);
        final int[] small = Resample.downscale(big, 488, 680, 150, 209);
        check(small.length == 150 * 209, "sale del tamano pedido (150x209)");

        // 2. Un color plano no cambia de tono (los pesos suman 1, tambien en el borde).
        boolean same = true;
        for (final int p : small) {
            if (p != 0xFF336699) {
                same = false;
                break;
            }
        }
        check(same, "un color plano sigue siendo exactamente el mismo, bordes incluidos");

        // 3. Blanco y negro alternos: la media es gris, no uno de los dos.
        final int[] checker = {0xFF000000, 0xFFFFFFFF, 0xFFFFFFFF, 0xFF000000};
        final int grey = Resample.downscale(checker, 2, 2, 1, 1)[0];
        final int g = (grey >> 8) & 0xFF;
        check(g >= 126 && g <= 129, "un ajedrezado blanco y negro promedia a gris (" + g + ")");

        // 4. Una imagen cualquiera no se oscurece ni se aclara al reducirla,
        //    tampoco con una proporcion que no es entera (97 -> 31).
        final Random rnd = new Random(14092026);
        final int[] noise = new int[97 * 131];
        for (int i = 0; i < noise.length; i++) {
            noise[i] = 0xFF000000 | rnd.nextInt(0x1000000);
        }
        final int[] reduced = Resample.downscale(noise, 97, 131, 31, 43);
        final double before = meanGreen(noise);
        final double after = meanGreen(reduced);
        check(Math.abs(before - after) < 2.0, String.format(Locale.ROOT,
                "el brillo medio se conserva con proporcion no entera (%.2f -> %.2f)", before, after));

        // 5. Lo transparente no destine: rojo opaco al lado de un "blanco"
        //    transparente sigue siendo rojo, medio transparente.
        final int[] edge = {0x00FFFFFF, 0xFFFF0000};
        final int mixed = Resample.downscale(edge, 2, 1, 1, 1)[0];
        final int a = (mixed >>> 24) & 0xFF;
        final int r = (mixed >> 16) & 0xFF;
        final int gg = (mixed >> 8) & 0xFF;
        check(a >= 126 && a <= 129 && r >= 250 && gg <= 5,
                "un borde transparente no destine al color de al lado (a=" + a + " r=" + r + " g=" + gg + ")");

        // 6. Sin reducir, la imagen sale igual.
        final int[] copy = Resample.downscale(noise, 97, 131, 97, 131);
        check(java.util.Arrays.equals(copy, noise), "al mismo tamano sale identica");

        // 7. Un borde duro (media carta negra, media blanca): los pesos negativos
        //    no pueden sacar ningun canal de 0-255 ni dar la vuelta al color.
        final int[] hard = new int[200 * 10];
        for (int y = 0; y < 10; y++) {
            for (int x = 0; x < 200; x++) {
                hard[y * 200 + x] = x < 100 ? 0xFF000000 : 0xFFFFFFFF;
            }
        }
        final int[] hardSmall = Resample.downscale(hard, 200, 10, 37, 2);
        final int left = (hardSmall[0] >> 8) & 0xFF;
        final int right = (hardSmall[36] >> 8) & 0xFF;
        check(left <= 5 && right >= 250, "un borde duro deja negro el negro y blanco el blanco (" + left + ", " + right + ")");

        // 8. Tamanos imposibles no se tragan en silencio.
        boolean refused = false;
        try {
            Resample.downscale(big, 488, 680, 0, 10);
        } catch (final IllegalArgumentException e) {
            refused = true;
        }
        check(refused, "un tamano de cero se rechaza en vez de devolver una imagen vacia");

        // 9. Guardar lo bajado (forge.neo.card.ImageSave). Discord, 14-10-2026:
        //    en calidad "Maxima" no bajaba ni una carta suelta, porque el PNG de
        //    Scryfall trae transparencia y se volvia a escribir en JPG.
        savingKeepsTheBytes();
        failedDownloads();
        planesInEveryQuality();
        // 10. La imagen de relleno de Scryfall ("Localized Image Not
        //     Available"), 24-11-2026. Ver forge.neo.card.LocalizedPlaceholder.
        localizedPlaceholders();
        // 11. Las imagenes de Scryfall de despues del 1-1-2027: nombres nuevos
        //     con los de antes de reserva, y el WebP guardado en JPEG.
        //     18-12-2026. Ver forge.neo.card.ScryfallVersions y WebpImages.
        scryfallWebp();

        System.out.println();
        System.out.printf(Locale.ROOT, "  %d bien, %d mal%n", passed, failed);
        if (failed > 0) {
            throw new IllegalStateException(failed + " comprobacion(es) del reescalado han fallado");
        }
    }

    /**
     * Lo bajado se guarda tal cual: un PNG con transparencia (las esquinas de
     * la carta) y un JPG salen identicos byte a byte, y lo que no es una imagen
     * no deja nada en la cache. Sin red: las imagenes se fabrican aqui.
     */
    private static void savingKeepsTheBytes() {
        java.io.File dir = null;
        try {
            dir = java.nio.file.Files.createTempDirectory("neo-imgsave-").toFile();
            final java.awt.image.BufferedImage card = new java.awt.image.BufferedImage(
                    60, 84, java.awt.image.BufferedImage.TYPE_INT_ARGB);
            for (int y = 0; y < 84; y++) {
                for (int x = 0; x < 60; x++) {
                    // Esquinas transparentes, como el PNG de Scryfall.
                    final boolean corner = (x < 4 || x > 55) && (y < 4 || y > 79);
                    card.setRGB(x, y, corner ? 0x00000000 : 0xFF000000 | (x * 4 << 16) | (y * 3 << 8) | 0x40);
                }
            }
            final java.io.ByteArrayOutputStream png = new java.io.ByteArrayOutputStream();
            javax.imageio.ImageIO.write(card, "png", png);

            // La causa, escrita: el escritor JPG de Java no sabe con alfa.
            final boolean oldWay = javax.imageio.ImageIO.write(card, "jpg",
                    new java.io.File(dir, "viejo.jpg"));
            check(!oldWay, "la causa: re-escribir en JPG un PNG con transparencia no escribe nada");

            final java.io.File asPng = new java.io.File(dir, "SET/Carta.fullborder.jpg");
            final boolean savedPng = forge.neo.card.ImageSave.save(png.toByteArray(), asPng);
            check(savedPng && java.util.Arrays.equals(png.toByteArray(),
                    java.nio.file.Files.readAllBytes(asPng.toPath())),
                    "un PNG con transparencia se guarda, y byte a byte igual (sin recomprimir)");
            check(javax.imageio.ImageIO.read(asPng) != null && javax.imageio.ImageIO.read(asPng).getColorModel().hasAlpha(),
                    "y se lee aunque el fichero se llame .jpg (se mira el contenido)");

            final java.awt.image.BufferedImage opaque = new java.awt.image.BufferedImage(
                    60, 84, java.awt.image.BufferedImage.TYPE_INT_RGB);
            final java.io.ByteArrayOutputStream jpg = new java.io.ByteArrayOutputStream();
            javax.imageio.ImageIO.write(opaque, "jpg", jpg);
            final java.io.File asJpg = new java.io.File(dir, "SET/Otra.fullborder.jpg");
            check(forge.neo.card.ImageSave.save(jpg.toByteArray(), asJpg)
                    && java.util.Arrays.equals(jpg.toByteArray(), java.nio.file.Files.readAllBytes(asJpg.toPath())),
                    "un JPG se guarda tal cual, sin volver a comprimirlo");

            final java.io.File junk = new java.io.File(dir, "SET/Basura.fullborder.jpg");
            final boolean savedJunk = forge.neo.card.ImageSave.save(
                    "<html>Too Many Requests</html>".getBytes(java.nio.charset.StandardCharsets.UTF_8), junk);
            check(!savedJunk && !junk.exists() && !new java.io.File(junk.getPath() + ".tmp").exists(),
                    "lo que no es una imagen no deja nada (ni el fichero ni el .tmp)");
        } catch (final java.io.IOException e) {
            check(false, "guardar imagenes sin excepciones: " + e);
        } finally {
            if (dir != null) {
                deleteTree(dir);
            }
        }
    }

    /**
     * Los PLANOS en alta calidad (Discord, 16-10-2026: "High: 293 missing" con
     * los ficheros ahi). Su clave del motor no lleva ".full" y el descargador
     * los guarda como ".fullborder": {@code exactFile} tiene que encontrarlos.
     */
    private static void failedDownloads() {
        // Una descarga que falla por la red se vuelve a pedir; un 404, no.
        final forge.neo.card.FetchRetry retry = new forge.neo.card.FetchRetry();
        final String[] urls = {"https://api.scryfall.com/cards/plst/E01-89/en"};
        final Runnable told = () -> { };
        final String[] seen = new String[2];
        final forge.neo.card.FetchRetry.Maker maker = (u, d, n) -> {
            seen[0] = d;
            seen[1] = retry.current();
            return n;
        };
        check(retry.again("c:Sword|PLST|1", maker) == null, "lo que no ha fallado sigue el camino de Forge");
        retry.asking("c:Sword|PLST|1");
        final String key = retry.current();
        retry.asked();
        retry.start();
        retry.exhausted(key, urls, "a.jpg", told);
        check(retry.again(key, maker) == null, "un 404 no se vuelve a pedir");
        retry.start();
        retry.transientFailure();
        retry.exhausted(key, urls, "a.jpg", told);
        check(retry.again(key, maker) == told && "a.jpg".equals(seen[0]) && key.equals(seen[1]),
                "un fallo de red se repite, con el mismo destino y el mismo aviso");
        check(retry.current() == null && retry.again(key, maker) == null, "y solo una vez por fallo");
        retry.start();
        retry.exhausted(key, urls, "a.jpg", told);
        check(retry.again(key, maker) == null, "el fallo de una tarea no se queda para la siguiente del mismo hilo");

        // Un fichero vacio o a ceros es una descarga cortada; lo demas no se toca.
        try {
            final java.io.File dir = java.nio.file.Files.createTempDirectory("neo-rotas").toFile();
            final java.io.File empty = new java.io.File(dir, "vacia.jpg");
            final java.io.File zeros = new java.io.File(dir, "ceros.jpg");
            final java.io.File odd = new java.io.File(dir, "rara.jpg");
            java.nio.file.Files.write(empty.toPath(), new byte[0]);
            java.nio.file.Files.write(zeros.toPath(), new byte[4096]);
            java.nio.file.Files.write(odd.toPath(), new byte[] {0, 0, 0, 24, 'f', 't', 'y', 'p'});
            check(forge.neo.card.BrokenImage.discard(empty) && !empty.exists()
                    && forge.neo.card.BrokenImage.discard(zeros) && !zeros.exists(),
                    "una imagen vacia o a ceros se borra, para volver a bajarla");
            check(!forge.neo.card.BrokenImage.discard(odd) && odd.exists()
                    && !forge.neo.card.BrokenImage.discard(empty), "un formato raro no se borra, y lo que no esta no es una rota");
            deleteTree(dir);
        } catch (final java.io.IOException e) {
            check(false, "imagenes rotas sin excepciones: " + e);
        }
    }

    private static void planesInEveryQuality() {
        java.io.File root = null;
        try {
            root = java.nio.file.Files.createTempDirectory("neo-planes-").toFile();
            final java.io.File set = new java.io.File(root, "ZZNEOPLN");
            set.mkdirs();
            final java.io.File plane = new java.io.File(set, "Bloodhill Bastion.fullborder.jpg");
            final java.io.File card = new java.io.File(set, "Skullclamp.fullborder.jpg");
            java.nio.file.Files.write(plane.toPath(), new byte[] {1});
            java.nio.file.Files.write(card.toPath(), new byte[] {1});
            check(plane.equals(forge.neo.card.ImageQuality.findIn(root, "ZZNEOPLN/Bloodhill Bastion")),
                    "un plano (clave sin \".full\") se encuentra en alta como .fullborder");
            check(card.equals(forge.neo.card.ImageQuality.findIn(root, "ZZNEOPLN/Skullclamp.full")),
                    "y una carta normal (\".full\") sigue encontrandose");
            check(forge.neo.card.ImageQuality.findIn(root, "ZZNEOPLN/Chaotic Aether") == null,
                    "y lo que no esta sigue sin estar");
        } catch (final java.io.IOException e) {
            check(false, "planos en alta sin excepciones: " + e);
        } finally {
            if (root != null) {
                deleteTree(root);
            }
        }
    }

    /**
     * La imagen de relleno de Scryfall: la ficha (JSON) y los pixeles. Sin red
     * ni imagenes de Scryfall: la carta de relleno se fabrica aqui pintando la
     * misma mascara que busca el detector sobre un dibujo cualquiera.
     *
     * <p>Con {@code -Dneo.placeholder.scan=<carpeta>} cuenta ademas las de
     * relleno de una cache DE VERDAD (por ejemplo {@code pics/cards-es}), sin
     * quitar ni marcar nada.
     */
    private static void localizedPlaceholders() {
        // La ficha.
        check(forge.neo.card.LocalizedPlaceholder.isNotAvailable("{\"image_status\":\"placeholder\"}")
                && forge.neo.card.LocalizedPlaceholder.isNotAvailable("{\"image_status\":\"missing\"}"),
                "una ficha 'placeholder' o 'missing' no es la carta traducida");
        check(!forge.neo.card.LocalizedPlaceholder.isNotAvailable("{\"image_status\":\"lowres\"}")
                && !forge.neo.card.LocalizedPlaceholder.isNotAvailable("{\"image_status\":\"highres_scan\"}")
                && !forge.neo.card.LocalizedPlaceholder.isNotAvailable("no es json")
                && !forge.neo.card.LocalizedPlaceholder.isNotAvailable(null),
                "'lowres', 'highres_scan' o una ficha que no se entiende si cuentan (no se marca nada por dudar)");
        final String single = "{\"image_uris\":{\"normal\":\"https://cards.scryfall.io/normal/front/a/b/x.jpg?1\"}}";
        final String faces = "{\"card_faces\":[{\"image_uris\":{\"normal\":\"https://c/f.jpg\"}},"
                + "{\"image_uris\":{\"normal\":\"https://c/b.jpg\"}}]}";
        check("https://cards.scryfall.io/normal/front/a/b/x.jpg?1".equals(
                        forge.neo.card.LocalizedPlaceholder.imageUrl(single, true)),
                "la imagen de una carta de una cara sale de image_uris (tambien si se pide 'back')");
        check("https://c/f.jpg".equals(forge.neo.card.LocalizedPlaceholder.imageUrl(faces, false))
                        && "https://c/b.jpg".equals(forge.neo.card.LocalizedPlaceholder.imageUrl(faces, true)),
                "la de dos caras, de card_faces: la primera o la segunda");
        check(forge.neo.card.LocalizedPlaceholder.imageUrl("{}", false) == null
                        && forge.neo.card.LocalizedPlaceholder.imageUrl(
                                "{\"image_uris\":{\"normal\":\"file:///c:/x.jpg\"}}", false) == null,
                "sin url (o con una que no es https) no se inventa ninguna");

        // Los pixeles.
        final java.awt.image.BufferedImage maskImg;
        try (java.io.InputStream in = ImageScaleCheck.class
                .getResourceAsStream("/forge/neo/card/localized-placeholder-mask.png")) {
            maskImg = in == null ? null : javax.imageio.ImageIO.read(in);
        } catch (final java.io.IOException e) {
            check(false, "leer la mascara: " + e);
            return;
        }
        check(maskImg != null && maskImg.getWidth() == 245 && maskImg.getHeight() == 72,
                "la mascara viaja en el jar (245x72)");
        if (maskImg == null) {
            return;
        }
        final java.awt.image.BufferedImage real = artwork(488, 680, 11);
        final java.awt.image.BufferedImage fake = artwork(488, 680, 11);
        for (int y = 0; y < maskImg.getHeight(); y++) {
            for (int x = 0; x < maskImg.getWidth(); x++) {
                final int kind = maskImg.getRaster().getSample(x, y, 0);
                final int px = 150 + x;
                final int py = 233 + y;
                if (kind == 255) {
                    fake.setRGB(px, py, 0xF5F5F5);
                } else if (kind == 0) {
                    final int c = fake.getRGB(px, py);
                    final int r = ((c >> 16) & 0xff) / 4;
                    final int g = ((c >> 8) & 0xff) / 4;
                    final int b = (c & 0xff) / 4;
                    fake.setRGB(px, py, (r << 16) | (g << 8) | b);
                }
            }
        }
        check(forge.neo.card.LocalizedPlaceholder.looksLikePlaceholder(fake),
                "una carta con la banda 'Localized Image Not Available' se reconoce");
        check(!forge.neo.card.LocalizedPlaceholder.looksLikePlaceholder(real),
                "la misma carta sin la banda, no");
        check(!forge.neo.card.LocalizedPlaceholder.looksLikePlaceholder(flat(488, 680, 0xFFFFFF))
                        && !forge.neo.card.LocalizedPlaceholder.looksLikePlaceholder(flat(488, 680, 0x101010)),
                "ni una carta toda blanca (las letras si, el fondo no) ni una toda negra (al reves)");
        check(!forge.neo.card.LocalizedPlaceholder.looksLikePlaceholder(flat(680, 488, 0x101010)),
                "una imagen tumbada no tiene forma de carta: no se mira");

        // Del disco: la carpeta se repasa, se quita la de relleno con su marca
        // de "no hay" y la buena se queda.
        java.io.File dir = null;
        try {
            dir = java.nio.file.Files.createTempDirectory("neo-placeholder").toFile();
            final java.io.File set = new java.io.File(dir, "4E");
            set.mkdirs();
            final java.io.File bad = new java.io.File(set, "Abomination.fullborder.jpg");
            final java.io.File good = new java.io.File(set, "Balance.fullborder.jpg");
            javax.imageio.ImageIO.write(fake, "jpg", bad);
            javax.imageio.ImageIO.write(real, "jpg", good);
            // Y una "grande" (672x936): con la banda, pero reescalada. El arte
            // traducido se baja siempre en 488x680, asi que otro tamanyo no se
            // mira: mejor dejar una de relleno que quitar una buena.
            final java.awt.image.BufferedImage big = new java.awt.image.BufferedImage(672, 936,
                    java.awt.image.BufferedImage.TYPE_INT_RGB);
            final java.awt.Graphics2D g2 = big.createGraphics();
            g2.setRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION,
                    java.awt.RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            g2.drawImage(fake, 0, 0, 672, 936, null);
            g2.dispose();
            final java.io.File large = new java.io.File(set, "Armageddon.fullborder.jpg");
            javax.imageio.ImageIO.write(big, "jpg", large);
            check(forge.neo.card.LocalizedPlaceholder.looksLikePlaceholder(bad)
                            && !forge.neo.card.LocalizedPlaceholder.looksLikePlaceholder(good)
                            && !forge.neo.card.LocalizedPlaceholder.looksLikePlaceholder(large),
                    "en JPG, leyendo solo la franja: la de relleno si, la buena no, y otro tamanyo no se mira");
            final int[] dry = forge.neo.card.LocalizedPlaceholder.sweep(dir, true);
            check(dry[0] == 3 && dry[1] == 1 && bad.exists() && large.exists()
                            && !forge.neo.card.LocalizedPlaceholder.isSwept(dir),
                    "contar en seco no quita nada ni deja la marca (" + dry[0] + " miradas, " + dry[1] + " de relleno)");
            final int[] wet = forge.neo.card.LocalizedPlaceholder.sweep(dir, false);
            check(wet[1] == 1 && !bad.exists() && good.exists() && large.exists()
                            && new java.io.File(bad.getPath() + ".none").exists()
                            && !new java.io.File(good.getPath() + ".none").exists()
                            && forge.neo.card.LocalizedPlaceholder.isSwept(dir),
                    "el repaso quita las de relleno, les deja su '.none' (se vera la inglesa) y marca la carpeta");
            check(new java.io.File(bad.getPath() + ".placeholder").isFile()
                            && !new java.io.File(good.getPath() + ".placeholder").exists(),
                    "la de relleno queda APARTADA (.placeholder): sin red y sin la inglesa, mejor eso que nada");
            final int[] again = forge.neo.card.LocalizedPlaceholder.sweep(dir, true);
            check(again[0] == 2 && again[1] == 0,
                    "lo apartado no se vuelve a contar (" + again[0] + " miradas, " + again[1] + " de relleno)");
        } catch (final java.io.IOException | RuntimeException e) {
            check(false, "repasar una carpeta sin excepciones: " + e);
        } finally {
            if (dir != null) {
                deleteTree(dir);
            }
        }

        final String scan = System.getProperty("neo.placeholder.scan");
        if (scan != null && !scan.isEmpty()) {
            final long t0 = System.currentTimeMillis();
            final int[] counts = forge.neo.card.LocalizedPlaceholder.sweep(new java.io.File(scan), true);
            System.out.printf(Locale.ROOT, "    ...  %s: %d de relleno de %d cartas (%d ms, sin tocar nada)%n",
                    scan, counts[1], counts[0], System.currentTimeMillis() - t0);
        }
    }

    /** Un "dibujo" cualquiera: manchas de color suaves y algo de ruido, con semilla. */
    private static java.awt.image.BufferedImage artwork(final int w, final int h, final long seed) {
        final Random rnd = new Random(seed);
        final java.awt.image.BufferedImage img = new java.awt.image.BufferedImage(w, h,
                java.awt.image.BufferedImage.TYPE_INT_RGB);
        final double fx = 0.01 + rnd.nextDouble() * 0.03;
        final double fy = 0.01 + rnd.nextDouble() * 0.03;
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                final int base = (int) (120 + 70 * Math.sin(x * fx) * Math.cos(y * fy));
                final int n = rnd.nextInt(30) - 15;
                final int r = clamp(base + n);
                final int g = clamp(base - 20 + n);
                final int b = clamp(base + 25 - n);
                img.setRGB(x, y, (r << 16) | (g << 8) | b);
            }
        }
        return img;
    }

    private static java.awt.image.BufferedImage flat(final int w, final int h, final int rgb) {
        final java.awt.image.BufferedImage img = new java.awt.image.BufferedImage(w, h,
                java.awt.image.BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                img.setRGB(x, y, rgb);
            }
        }
        return img;
    }

    private static int clamp(final int v) {
        return v < 0 ? 0 : v > 255 ? 255 : v;
    }

    /** Un WebP de 24x32 de un azul plano (51,102,153), hecho con Pillow. */
    private static final String WEBP_OPAQUE = "UklGRkgAAABXRUJQVlA4IDwAAABQAwCdASoYACAAPjEYikOiIaEUBAAgAwSygDsAfgAASesIAAD+8ZWP//npmvMH9eH//zsFqm89RAAAAAA=";
    /** Uno rojo (200,30,30) con la esquina de arriba (4x4) transparente. */
    private static final String WEBP_ALPHA = "UklGRpAAAABXRUJQVlA4WAoAAAAQAAAAFwAAHwAAQUxQSBYAAAABDzD/ERFCSED8f+uBJhkQ0f8JQMMzVlA4IFQAAACwAwCdASoYACAAPjEYikOiIaEUBAAgAwSxgDsAfgAiVX9AAIq2sAD+9r4H//w1pZK9+y/YqaGZPah//+CB/2v/B/sqn/2WvaO6G/S4P0uD/0XAAAA=";

    private static void scryfallWebp() {
        final String api = "https://api.scryfall.com/cards/kld/235/?format=image&version=";
        final String cdn = "https://cards.scryfall.io/%s/front/7/8/x.%s?1783937147";
        // Los nombres: lo nuevo, y lo de antes de reserva.
        check((api + "jpeg").equals(forge.neo.card.ScryfallVersions.modern(api + "normal"))
                        && (api + "art").equals(forge.neo.card.ScryfallVersions.modern(api + "art_crop"))
                        && (api + "display").equals(forge.neo.card.ScryfallVersions.modern(api + "large"))
                        && (api + "jpeg").equals(forge.neo.card.ScryfallVersions.modern(api + "grid")),
                "la API pide los nombres nuevos: normal y grid -> jpeg, art_crop -> art, large -> display");
        check(String.format(cdn, "art", "webp").equals(
                        forge.neo.card.ScryfallVersions.modern(String.format(cdn, "art_crop", "jpg")))
                        && String.format(cdn, "display", "webp").equals(
                        forge.neo.card.ScryfallVersions.modern(String.format(cdn, "large", "jpg")))
                        && String.format(cdn, "normal", "jpg").equals(
                        forge.neo.card.ScryfallVersions.modern(String.format(cdn, "grid", "webp")))
                        && String.format(cdn, "normal", "jpg").equals(
                        forge.neo.card.ScryfallVersions.modern(String.format(cdn, "normal", "jpg"))),
                "la CDN igual (con su .webp), y la carta entera sigue en /normal/...jpg");
        // Lo que da de verdad el motor, no una direccion escrita aqui: si vuelve a cambiarla, salta.
        final String engine = forge.gui.download.CdnUuidCache.cdnUrl("78x", "front", "normal");
        final String at = "https://cards.scryfall.io/%s/front/7/8/78x.%s";
        check(String.format(at, "normal", "jpg").equals(forge.neo.card.ImageQuality.NORMAL.rewrite(engine))
                        && String.format(at, "display", "webp").equals(
                        forge.neo.card.ImageQuality.LARGE.rewrite(engine))
                        && String.format(at, "png", "png").equals(
                        forge.neo.card.ImageQuality.PNG.rewrite(engine)),
                "la direccion que da Forge baja en las tres calidades: " + engine);
        check((api + "normal").equals(forge.neo.card.ScryfallVersions.legacy(api + "jpeg"))
                        && (api + "art_crop").equals(forge.neo.card.ScryfallVersions.legacy(api + "art"))
                        && String.format(cdn, "large", "jpg").equals(
                        forge.neo.card.ScryfallVersions.legacy(String.format(cdn, "display", "webp")))
                        && String.format(cdn, "art_crop", "jpg").equals(
                        forge.neo.card.ScryfallVersions.legacy(String.format(cdn, "art", "webp"))),
                "y de reserva, tras un 404, los de antes del 1-1-2027");
        check("https://example.com/x?version=normalish".equals(
                        forge.neo.card.ScryfallVersions.modern("https://example.com/x?version=normalish"))
                        && forge.neo.card.ScryfallVersions.modern(null) == null
                        && "https://c.io/png/front/a/b/x.png?1".equals(
                        forge.neo.card.ScryfallVersions.modern("https://c.io/png/front/a/b/x.png?1")),
                "lo que no es un nombre de Scryfall entero no se toca");
        // La calidad de Ajustes, encima.
        check((api + "jpeg").equals(forge.neo.card.ImageQuality.NORMAL.rewrite(api + "normal"))
                        && (api + "display").equals(forge.neo.card.ImageQuality.LARGE.rewrite(api + "normal"))
                        && (api + "png").equals(forge.neo.card.ImageQuality.PNG.rewrite(api + "normal"))
                        && (api + "display").equals(forge.neo.card.ImageQuality.LARGE.rewrite(api + "grid")),
                "la calidad elegida pide jpeg, display o png (venga normal o grid)");
        check(String.format(cdn, "display", "webp").equals(
                        forge.neo.card.ImageQuality.LARGE.rewrite(String.format(cdn, "normal", "jpg")))
                        && String.format(cdn, "png", "png").equals(
                        forge.neo.card.ImageQuality.PNG.rewrite(String.format(cdn, "normal", "jpg")))
                        && (api + "art").equals(forge.neo.card.ImageQuality.LARGE.rewrite(api + "art_crop")),
                "en la CDN igual, y el recorte de arte sigue siendo recorte en alta");
        // Las claves de image_uris: la nueva, y si la ficha no la trae, la de antes.
        final com.google.gson.JsonObject both = com.google.gson.JsonParser.parseString(
                "{\"jpeg\":\"J\",\"normal\":\"N\",\"art\":\"A\",\"png\":\"P\"}").getAsJsonObject();
        final com.google.gson.JsonObject old = com.google.gson.JsonParser.parseString(
                "{\"normal\":\"N\",\"art_crop\":\"C\",\"large\":\"L\"}").getAsJsonObject();
        check("J".equals(forge.neo.card.ScryfallVersions.imageUri(both, "jpeg"))
                        && "A".equals(forge.neo.card.ScryfallVersions.imageUri(both, "art"))
                        && "P".equals(forge.neo.card.ScryfallVersions.imageUri(both, "png"))
                        && "N".equals(forge.neo.card.ScryfallVersions.imageUri(old, "jpeg"))
                        && "C".equals(forge.neo.card.ScryfallVersions.imageUri(old, "art"))
                        && "L".equals(forge.neo.card.ScryfallVersions.imageUri(old, "display"))
                        && forge.neo.card.ScryfallVersions.imageUri(old, "png") == null,
                "image_uris: jpeg/art/display, y si no estan, normal/art_crop/large");
        check(forge.neo.card.LocalizedPlaceholder.imageUrl(
                        "{\"image_uris\":{\"jpeg\":\"https://cards.scryfall.io/normal/front/a/b/j.jpg?1\"}}", false)
                        != null,
                "la carta traducida tambien sale de una ficha que solo trae 'jpeg'");

        // El WebP: se reconoce, se lee y se guarda en JPEG.
        final byte[] webp = java.util.Base64.getDecoder().decode(WEBP_OPAQUE);
        final byte[] alpha = java.util.Base64.getDecoder().decode(WEBP_ALPHA);
        check(forge.neo.card.ScryfallVersions.isWebp(webp) && forge.neo.card.ScryfallVersions.isWebp(alpha)
                        && !forge.neo.card.ScryfallVersions.isWebp(new byte[] {(byte) 0xFF, (byte) 0xD8, 0, 0,
                        0, 0, 0, 0, 0, 0, 0, 0}),
                "un WebP se reconoce por dentro (RIFF....WEBP) y un JPEG no");
        check(forge.neo.card.WebpImages.canRead(),
                "hay quien lea WebP (el plugin de TwelveMonkeys en el classpath)");
        java.io.File root = null;
        try {
            root = java.nio.file.Files.createTempDirectory("neo-webp-").toFile();
            final java.io.File saved = new java.io.File(root, "Card.fullborder.jpg");
            check(forge.neo.card.ImageSave.save(webp, saved), "un WebP recien bajado se guarda");
            final byte[] got = java.nio.file.Files.readAllBytes(saved.toPath());
            final java.awt.image.BufferedImage back = javax.imageio.ImageIO.read(saved);
            check(got.length > 2 && (got[0] & 0xFF) == 0xFF && (got[1] & 0xFF) == 0xD8
                            && !forge.neo.card.ScryfallVersions.isWebp(saved),
                    "...en JPEG de verdad, para la Aventura y el Forge instalado");
            check(back != null && back.getWidth() == 24 && back.getHeight() == 32
                            && near(back.getRGB(12, 16), 51, 102, 153),
                    "...del mismo tamanyo y color");
            final java.io.File corner = new java.io.File(root, "Alpha.jpg");
            check(forge.neo.card.ImageSave.save(alpha, corner), "uno con transparencia tambien se guarda");
            final java.awt.image.BufferedImage c = javax.imageio.ImageIO.read(corner);
            check(c != null && near(c.getRGB(1, 1), 0, 0, 0) && near(c.getRGB(12, 16), 200, 30, 30),
                    "...con lo transparente en negro (el borde de la carta) y lo demas igual");
            // Uno que ya estaba en disco en WebP con nombre .jpg se arregla en el sitio.
            final java.io.File stale = new java.io.File(root, "Old.artcrop.jpg");
            java.nio.file.Files.write(stale.toPath(), webp);
            stale.setLastModified(1_700_000_000_000L);
            check(forge.neo.card.WebpImages.healInPlace(stale) && !forge.neo.card.ScryfallVersions.isWebp(stale)
                            && javax.imageio.ImageIO.read(stale) != null
                            && stale.lastModified() / 1000L == 1_700_000_000L,
                    "un .jpg con un WebP dentro pasa a JPEG en el sitio, con su fecha de antes");
            final java.io.File named = new java.io.File(root, "Forge.fullborder.webp");
            java.nio.file.Files.write(named.toPath(), webp);
            check(!forge.neo.card.WebpImages.healInPlace(named) && forge.neo.card.ScryfallVersions.isWebp(named)
                            && forge.neo.card.WebpImages.read(named) != null,
                    "uno que Forge llamo .webp se lee pero no se toca");
            // Y lo que Forge guarde en .webp cuenta como que esta (no se vuelve a bajar).
            final java.io.File set = new java.io.File(root, "ZZNEOWBP");
            set.mkdirs();
            final java.io.File twin = new java.io.File(set, "Skullclamp.fullborder.webp");
            java.nio.file.Files.write(twin.toPath(), webp);
            check(twin.equals(forge.neo.card.ImageQuality.findIn(root, "ZZNEOWBP/Skullclamp.full"))
                            && twin.equals(forge.neo.card.ScryfallVersions.existing(
                            new java.io.File(set, "Skullclamp.fullborder.jpg"))),
                    "lo guardado como .webp se encuentra por su nombre .jpg");
            final java.io.File jpgToo = new java.io.File(set, "Skullclamp.fullborder.jpg");
            java.nio.file.Files.copy(saved.toPath(), jpgToo.toPath());
            check(jpgToo.equals(forge.neo.card.ImageQuality.findIn(root, "ZZNEOWBP/Skullclamp.full")),
                    "y si estan los dos, manda el .jpg de siempre");
        } catch (final java.io.IOException e) {
            check(false, "WebP sin excepciones: " + e);
        } finally {
            if (root != null) {
                deleteTree(root);
            }
        }
    }

    /** Si el color se parece (JPEG y WebP pierden un poco). */
    private static boolean near(final int argb, final int r, final int g, final int b) {
        return Math.abs(((argb >> 16) & 0xFF) - r) <= 12 && Math.abs(((argb >> 8) & 0xFF) - g) <= 12
                && Math.abs((argb & 0xFF) - b) <= 12;
    }

    private static void deleteTree(final java.io.File f) {
        final java.io.File[] kids = f.listFiles();
        if (kids != null) {
            for (final java.io.File k : kids) {
                deleteTree(k);
            }
        }
        f.delete();
    }

    private static int[] solid(final int w, final int h, final int argb) {
        final int[] p = new int[w * h];
        java.util.Arrays.fill(p, argb);
        return p;
    }

    private static double meanGreen(final int[] px) {
        double sum = 0;
        for (final int p : px) {
            sum += (p >> 8) & 0xFF;
        }
        return sum / px.length;
    }

    private static void check(final boolean ok, final String what) {
        if (ok) {
            passed++;
            System.out.println("    OK   " + what);
        } else {
            failed++;
            System.out.println("    MAL  " + what);
        }
    }
}
