package forge.web;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import forge.localinstance.properties.ForgeConstants;
import forge.util.Localizer;
import forge.web.protocol.MessageJson;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;
import java.util.concurrent.ConcurrentHashMap;

/**
 * La pagina de Forge vestida de NeoForge: nuestro logo, nuestros colores,
 * nuestro nombre y el idioma de quien entra.
 *
 * <p>No se copia su pagina: se sirve la suya con cuatro retoques al vuelo, y lo
 * nuestro vive en {@code /forge/neo/webpage}. Si manana cambian un boton de
 * sitio, nos llega. Y si cambian justo lo que se retoca, se veria su nombre en
 * vez del nuestro — {@code webgatecheck} lo dice.
 */
final class NeoPage {
    private static final String OURS = "/forge/neo/webpage/";
    private static final String KEYS = "/forge/web/page-text.keys";
    private static final List<String> LANGUAGES = List.of("en-US", "es-ES", "de-DE", "fr-FR", "it-IT", "pt-BR",
            "ja-JP", "ko-KR", "ru-RU", "zh-CN", "ar-MA");
    private static final Map<String, byte[]> TEXTS = new ConcurrentHashMap<>();

    private NeoPage() {
    }

    /** El fichero nuestro que va en lugar del suyo, o null si se sirve el suyo. */
    static byte[] own(final String resource) throws IOException {
        if (!NeoGate.on() || resource.contains("..")) {
            return null;
        }
        // css/neo.css es nuevo; los demas (iconos, manifiesto) sustituyen a los suyos
        final String name = "css/neo.css".equals(resource) ? "neo.css" : resource;
        try (InputStream in = name.contains("/") ? null : NeoPage.class.getResourceAsStream(OURS + name)) {
            return in == null ? null : in.readAllBytes();
        }
    }

    /** Un fichero suyo, con lo que hay que cambiarle. */
    static byte[] dressed(final String resource, final byte[] body) {
        if (!NeoGate.on() || body == null) {
            return body;
        }
        if ("index.html".equals(resource)) {
            return replace(body, "<title>Forge</title>", "<title>Neo Forge</title>",
                    "</head>", "<link rel=\"stylesheet\" href=\"css/neo.css\">\n</head>",
                    "content=\"#161b25\"", "content=\"#12161c\"");
        }
        if (resource.startsWith("js/")) {
            // El menu y las opciones: la descarga, el Ko-fi y nuestro Discord. Y
            // el enlace a Forge se queda, dicho: la pagina es suya.
            return replace(body, "[{name:\"Discord\",", links() + "{name:\"Discord\",",
                    "{name:\"GitHub\",", "{name:\"Based on Forge\",",
                    "children:[\"Forge\",", "children:[\"Neo Forge\",",
                    "\"aria-label\":\"Forge\"", "\"aria-label\":\"Neo Forge\"",
                    "https://discord.gg/3v9JCVr", "https://discord.gg/fF5Tn7Z2pv");
        }
        return body;
    }

    private static String links() {
        try (InputStream in = NeoPage.class.getResourceAsStream(OURS + "links.txt")) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8).strip();
        } catch (final IOException | RuntimeException e) {
            return "[";
        }
    }

    private static byte[] replace(final byte[] body, final String... pairs) {
        String s = new String(body, StandardCharsets.UTF_8);
        for (int i = 0; i < pairs.length; i += 2) {
            s = s.replace(pairs[i], pairs[i + 1]);
        }
        return s.getBytes(StandardCharsets.UTF_8);
    }

    /**
     * Los textos de la pagina en el idioma del navegador ({@code Accept-Language}):
     * cada invitado puede ser de un sitio. Lo que Forge no tiene traducido sale
     * de nuestro {@code text-<idioma>.properties} y, si no, en ingles.
     */
    static byte[] text(final String acceptLanguage) {
        return TEXTS.computeIfAbsent(language(acceptLanguage), NeoPage::build);
    }

    static String language(final String acceptLanguage) {
        if (acceptLanguage != null) {
            try {
                for (final Locale.LanguageRange r : Locale.LanguageRange.parse(acceptLanguage)) {
                    final String wanted = r.getRange().split("-")[0];
                    for (final String l : LANGUAGES) {
                        if (l.startsWith(wanted + "-")) {
                            return l;
                        }
                    }
                }
            } catch (final IllegalArgumentException e) {
                // Una cabecera rara: en ingles.
            }
        }
        return "en-US";
    }

    /**
     * Lo que ve quien abre la direccion sin la llave (una de otra sala, o
     * copiada a medias): la pagina de Forge, con nuestro nombre y en su idioma.
     */
    static byte[] noToken(final String acceptLanguage, final byte[] theirs) {
        if (!NeoGate.on()) {
            return theirs;
        }
        final Properties english = forge("en-US");
        final String lang = language(acceptLanguage);
        final Properties chosen = "en-US".equals(lang) ? english : forge(lang);
        final Properties ours = ours(lang);
        String page = new String(theirs, StandardCharsets.UTF_8)
                .replace("<title>Forge</title>", "<title>Neo Forge</title>")
                .replace("<html>", "<html lang=\"" + lang + "\"" + ("ar-MA".equals(lang) ? " dir=\"rtl\"" : "") + ">")
                .replace("#161b25", "#12161c");
        for (final String key : List.of("lblWebNoTokenTitle", "lblWebNoTokenAbout")) {
            final String own = chosen.getProperty(key, ours.getProperty(key, english.getProperty(key, "")));
            // El proceso puede ir en ingles o en el idioma del anfitrion.
            page = page.replace(Localizer.getInstance().getMessage(key), named(own));
        }
        return page.getBytes(StandardCharsets.UTF_8);
    }

    private static byte[] build(final String lang) {
        final Properties english = forge("en-US");
        final Properties chosen = "en-US".equals(lang) ? english : forge(lang);
        final Properties ours = ours(lang);
        final JsonObject text = new JsonObject();
        for (final String key : keys(english)) {
            final String pattern = chosen.getProperty(key, ours.getProperty(key, english.getProperty(key)));
            if (pattern != null) {
                text.addProperty(key, key.startsWith("lblWeb") ? named(pattern) : pattern);
            }
        }
        final JsonObject out = new JsonObject();
        out.addProperty("lang", lang);
        out.add("text", text);
        return MessageJson.WRITER.toJson(out).getBytes(StandardCharsets.UTF_8);
    }

    private static Properties ours(final String lang) {
        final Properties p = new Properties();
        try (InputStream in = NeoPage.class.getResourceAsStream(OURS + "text-" + lang + ".properties")) {
            if (in != null) {
                p.load(new InputStreamReader(in, StandardCharsets.UTF_8));
            }
        } catch (final IOException e) {
            e.printStackTrace();
        }
        return p;
    }

    /** "Forge" es, aqui, NeoForge. */
    private static String named(final String pattern) {
        return pattern.replaceAll("(?<!Neo )\\bForge\\b", "Neo Forge");
    }

    private static List<String> keys(final Properties english) {
        try (InputStream in = NeoPage.class.getResourceAsStream(KEYS)) {
            if (in != null) {
                return new String(in.readAllBytes(), StandardCharsets.UTF_8).lines().filter(k -> !k.isBlank()).toList();
            }
        } catch (final IOException e) {
            e.printStackTrace();
        }
        return List.copyOf(english.stringPropertyNames());
    }

    private static Properties forge(final String lang) {
        final Properties p = new Properties();
        try (Reader in = Files.newBufferedReader(Path.of(ForgeConstants.LANG_DIR, lang + ".properties"),
                StandardCharsets.UTF_8)) {
            p.load(in);
        } catch (final IOException e) {
            System.out.println("[puerta] sin idioma " + lang + ": " + e);
        }
        return p;
    }

    /**
     * Lo que un navegador no tiene que ver: las marcas que NeoForge se manda
     * por el chat (la version, la Horda). Ver {@code NetBuild} y {@code NetHorde}.
     */
    static boolean hidden(final JsonObject message) {
        return NeoGate.on() && message.has("text") && message.get("text").isJsonPrimitive()
                && message.get("text").getAsString().startsWith("[neoforge-");
    }

    /**
     * Lo que sale hacia un navegador. El asiento del anfitrion es LOCAL, y la
     * pagina llama a ese "Tu": en la suya el anfitrion es otro navegador.
     */
    static JsonObject outgoing(final JsonObject message) {
        if (NeoGate.on() && message.has("table") && message.get("table").isJsonObject()) {
            relabel(message.getAsJsonObject("table"));
        } else if (NeoGate.on()) {
            relabel(message);
        }
        return message;
    }

    private static void relabel(final JsonObject table) {
        if (table.get("seats") instanceof JsonArray seats) {
            for (final JsonElement e : seats) {
                if (e.isJsonObject() && e.getAsJsonObject().has("type")
                        && "LOCAL".equals(e.getAsJsonObject().get("type").getAsString())) {
                    e.getAsJsonObject().addProperty("type", "REMOTE");
                }
            }
        }
    }
}
