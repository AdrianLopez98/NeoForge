package forge.neo.net;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import forge.deck.Deck;
import forge.gamemodes.match.LobbySlot;
import forge.gamemodes.match.LobbySlotType;
import forge.gamemodes.net.event.UpdateLobbyPlayerEvent;
import forge.gamemodes.net.server.FServerManager;
import forge.gamemodes.net.server.ServerGameLobby;
import forge.localinstance.properties.ForgeNetPreferences;
import forge.model.FModel;
import forge.neo.match.NeoFormat;
import forge.neo.match.NeoMatchUI;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.WebSocket;
import java.util.List;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;
import java.util.function.Predicate;

/**
 * {@code run.cmd webgatecheck}: un navegador entra en nuestra sala por el
 * enlace, elige mazo y juega contra el anfitrion y una IA.
 *
 * <p>De verdad y entero: la sala de siempre, la puerta web en su proceso
 * ({@link WebInvite}) y un navegador de mentira que habla su mismo idioma
 * (WebSocket y JSON). Lo que NO mira es la pagina: eso, con los ojos.
 */
public final class WebGateCheck {

    private static final int PORT = Integer.getInteger("neo.webgate.check.port", 36831);
    private static int good;
    private static int bad;

    private WebGateCheck() {
    }

    private static boolean check(final String what, final boolean ok) {
        System.out.println((ok ? "  [ok] " : "  [NO] ") + what);
        if (ok) {
            good++;
        } else {
            bad++;
        }
        return ok;
    }

    private static boolean until(final BooleanSupplier what, final long millis) throws InterruptedException {
        final long end = System.currentTimeMillis() + millis;
        while (System.currentTimeMillis() < end) {
            if (what.getAsBoolean()) {
                return true;
            }
            Thread.sleep(50);
        }
        return what.getAsBoolean();
    }

    /** @return true si todo esta bien */
    public static boolean run() {
        System.out.println("== La puerta web: jugar en nuestra sala desde un navegador ==");
        shadowsAreFresh();
        final AtomicReference<String> heard = new AtomicReference<>();
        final CountDownLatch ready = new CountDownLatch(1);
        final AtomicReference<String> failure = new AtomicReference<>();
        final WebInvite gate = new WebInvite(new WebInvite.Listener() {
            @Override
            public void ready(final WebInvite invite) {
                ready.countDown();
            }

            @Override
            public void failed(final String why) {
                failure.set(why);
                ready.countDown();
            }

            @Override
            public void said(final String who, final String text) {
                heard.set(who + ": " + text);
            }
        });
        Browser browser = null;
        try {
            FModel.getNetPreferences().setPref(ForgeNetPreferences.FNetPref.UPnP, "NEVER");
            FModel.getNetPreferences().setPref(ForgeNetPreferences.FNetPref.NET_PORT, String.valueOf(PORT));
            final HostUi hostUi = new HostUi();
            final ServerGameLobby lobby = NeoLobby.host(() -> hostUi);
            final SeatMemory memory = new SeatMemory();
            lobby.setListener(new forge.interfaces.IUpdateable() {
                @Override
                public void update(final boolean fullUpdate) {
                    memory.update(lobby, () -> FServerManager.getInstance().updateLobbyState());
                    FServerManager.getInstance().updateLobbyState();
                }

                @Override
                public void update(final int slot, final LobbySlotType type) {
                }
            });
            NeoLobby.setFormat(lobby, NeoFormat.COMMANDER);

            final long t = System.currentTimeMillis();
            gate.start(PORT, 0);
            ready.await(120, TimeUnit.SECONDS);
            if (!check("la puerta web se abre (" + (System.currentTimeMillis() - t) / 1000 + " s)"
                    + (failure.get() == null ? "" : ": " + failure.get()), gate.isReady())) {
                return false;
            }

            // -Dneo.webgate.check.hold=true: la sala se queda esperando a un
            // navegador de verdad, para MIRAR la pagina y jugarla a mano.
            if (Boolean.getBoolean("neo.webgate.check.hold")) {
                System.out.println("  ENLACE " + gate.link("127.0.0.1"));
                hold(lobby, gate);
                return true;
            }

            // La pagina: con la llave, si; sin ella, no.
            final HttpClient http = HttpClient.newHttpClient();
            final String base = "http://127.0.0.1:" + gate.port();
            final HttpResponse<String> page = http.send(HttpRequest.newBuilder(URI.create(gate.link("127.0.0.1")))
                    .build(), HttpResponse.BodyHandlers.ofString());
            check("el enlace abre la pagina", page.statusCode() == 200 && page.body().contains("<html"));
            final String js = script(http, gate);
            check("la pagina se llama Neo Forge y lleva nuestro estilo",
                    page.body().contains("<title>Neo Forge</title>") && page.body().contains("css/neo.css")
                            && js.contains("children:[\"Neo Forge\","));
            check("con la descarga, el Ko-fi, nuestro Discord y el credito a Forge", js.contains("ko-fi.com/dokkodolabs")
                    && js.contains("dokkodolabs.itch.io") && js.contains("discord.gg/fF5Tn7Z2pv")
                    && !js.contains("discord.gg/3v9JCVr") && js.contains("Based on Forge"));
            final HttpResponse<String> shut = http.send(HttpRequest.newBuilder(URI.create(base + "/"))
                    .header("Accept-Language", "es-ES,es;q=0.9").build(), HttpResponse.BodyHandlers.ofString());
            check("sin la llave no se entra", shut.statusCode() == 403);
            check("y se lo explica, en su idioma y con nuestro nombre", shut.body().contains("<title>Neo Forge</title>")
                    && shut.body().contains("P\u00eddele un enlace") && !shut.body().contains("lblWeb"));

            // Con el MISMO enlace, desde la aplicacion (PC o Android).
            final NeoLobby.Guest app = NeoLobby.join(gate.link("127.0.0.1"), 0, "Bruno",
                    new NeoMatchUI(NeoMatchUI.Mode.AUTO_PLAY, false), null, null, null);
            check("con el enlace tambien se entra desde NeoForge", until(() -> seatOf(lobby, "Bruno") >= 0, 15_000));
            app.close();
            check("y al irse deja el sitio libre", until(() -> seatOf(lobby, "Bruno") < 0, 15_000));
            check("un enlace pegado en 'unirse' no se estropea",
                    gate.link("10.0.0.2").equals(NetReach.normaliseAddress(" " + gate.link("10.0.0.2") + " ")));

            browser = new Browser(http, gate, "Nadia");
            check("el navegador conecta", browser.await("hello", m -> true, 20) != null);
            final JsonObject hello = browser.last("hello");
            check("y no puede quedarse con la sala", hello != null && !hello.get("canClaimHost").getAsBoolean()
                    && !hello.get("host").getAsBoolean());
            browser.send("setName", "name", "Nadia");
            check("se sienta en nuestra sala", until(() -> seatOf(lobby, "Nadia") >= 0, 30_000));
            final int seat = seatOf(lobby, "Nadia");
            if (seat < 0) {
                System.out.println("  " + NeoLobby.describe(lobby));
                return false;
            }
            check("como un invitado mas", lobby.getSlot(seat).getType() == LobbySlotType.REMOTE);

            // El chat, en los dos sentidos.
            browser.send("chat", "text", "hola desde el navegador");
            check("lo que escribe llega a la sala",
                    until(() -> "Nadia: hola desde el navegador".equals(heard.get()), 10_000));
            gate.chat("Ana", "hola desde la mesa");
            final Browser b = browser;
            check("y lo de la sala, al navegador", browser.await("chat",
                    m -> m.has("text") && "hola desde la mesa".equals(m.get("text").getAsString()), 10) != null);

            // Su mazo: uno de los que trae Forge.
            browser.send("decks");
            final JsonObject decks = browser.await("decks", m -> m.getAsJsonArray("decks").size() > 0, 30);
            check("le salen mazos de Commander", decks != null);
            final String key = decks == null ? null : legalDeck(decks);
            check("y ninguno es del anfitrion", decks != null && onlyShipped(decks));
            final JsonObject choose = Browser.message("setSeat");
            choose.addProperty("index", seat);
            choose.addProperty("deck", key);
            browser.send(choose);
            check("el mazo que elige llega a la sala",
                    until(() -> lobby.getSlot(seat).getDeck() != null, 20_000));
            final JsonObject set = Browser.message("ready");
            set.addProperty("ready", true);
            browser.send(set);
            check("y se pone listo", until(() -> lobby.getSlot(seat).isReady(), 20_000));

            // El anfitrion y a jugar.
            readyHost(lobby);
            final Runnable start = lobby.startGame();
            if (!check("la sala deja empezar", start != null)) {
                System.out.println("  " + NeoLobby.describe(lobby));
                return false;
            }
            browser.play();
            start.run();
            gate.playing(true);
            check("al navegador le llega la mesa", browser.await("state", m -> true, 60) != null);
            check("y le preguntan (mulligan, prioridad)", browser.await("prompt", m -> true, 60) != null);
            check("la partida avanza con el jugando (turno 5)", until(() -> {
                final forge.game.GameView g = hostUi.getGameView();
                return g != null && (g.getTurn() >= 5 || g.isGameOver());
            }, 120_000));
            final forge.game.GameView g = hostUi.getGameView();
            System.out.println("  Turno " + (g == null ? "?" : g.getTurn()) + ", " + b.answers + " respuestas del navegador");
            check("el navegador ha contestado de verdad", b.answers > 3);

            // Recargar la pagina en mitad de la partida.
            final int before = b.answers;
            b.reload();
            check("al recargar la pagina vuelve a su asiento",
                    b.await("state", m -> true, 30) != null);
            check("y sigue jugando", until(() -> b.answers > before
                    || hostUi.getGameView() != null && hostUi.getGameView().isGameOver(), 60_000));

            // Se rinde, y todos de vuelta a la MISMA sala, a por otra.
            b.plays = false;
            Thread.sleep(300);
            b.send("concede");
            check("se rinde y le sale el final", b.await("gameOver", m -> true, 30) != null);
            b.got.clear();
            // Lo mismo que hace su boton "Volver a la sala": dejarlo y levantarse.
            b.send("nextGame", "decision", "QUIT");
            b.send("leave");
            check("la sala deja de estar jugando", until(() -> !lobby.isMatchActive(), 30_000));
            gate.playing(false);
            check("al navegador le vuelve la sala", b.await("lobby", m -> m.has("table")
                    && m.get("table").isJsonObject(), 30) != null);
            check("y se sienta otra vez en ella", until(() -> seatOf(lobby, "Nadia") >= 0, 20_000));
            final int seat2 = seatOf(lobby, "Nadia");
            check("con el mazo que tenia", until(() -> lobby.getSlot(seat2).getDeck() != null, 20_000));
            readyHost(lobby);
            final JsonObject again = Browser.message("ready");
            again.addProperty("ready", true);
            b.send(again);
            check("puede volver a ponerse listo para otra", until(() -> lobby.getSlot(seat2).isReady(), 20_000));
        } catch (final Exception e) {
            e.printStackTrace();
            check("sin excepciones: " + e, false);
        } finally {
            if (browser != null) {
                browser.close();
            }
            gate.stop();
            NeoLobby.stopHosting();
        }
        System.out.println();
        System.out.println(good + " bien, " + bad + " mal");
        return bad == 0;
    }

    /** Huellas de los originales copiados. Al volver a copiarlos, reponer los bloques NEOFORGE y poner estas. */
    private static final java.util.Map<String, String> SHADOWS = java.util.Map.of(
            "WebHub", "2b7a422b806ab92853e8b74233001f9084d58ce9b53efa6c95aba6911ede6dd5",
            "WebServer", "86bb163b0eaae563141c916c2385dde52ef9ca725d355fd2133f04a1344a5a2b");

    /** Las dos copias de Forge siguen al dia y se cargan las nuestras. Ver {@code forge.web.NeoGate}. */
    private static void shadowsAreFresh() {
        for (final java.util.Map.Entry<String, String> e : SHADOWS.entrySet()) {
            final String name = e.getKey();
            final java.io.File original = new java.io.File("../forge-gui-web/src/main/java/forge/web/" + name + ".java");
            if (original.isFile()) {
                String now = "";
                try {
                    now = java.util.HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(
                            java.nio.file.Files.readString(original.toPath()).replace("\r\n", "\n")
                                    .getBytes(java.nio.charset.StandardCharsets.UTF_8)));
                } catch (final java.io.IOException | java.security.NoSuchAlgorithmException ex) {
                    System.out.println("  " + ex);
                }
                check(name + " de Forge no ha cambiado desde que se copio (si no: volver a copiarlo y reponer"
                        + " los bloques NEOFORGE; huella " + now + ")", e.getValue().equals(now));
            }
            try {
                final String from = String.valueOf(Class.forName("forge.web." + name, false,
                        WebGateCheck.class.getClassLoader()).getProtectionDomain().getCodeSource().getLocation());
                check("se carga nuestra copia de " + name + ", no la de Forge", !from.contains("forge-gui-web"));
            } catch (final ClassNotFoundException ex) {
                check("esta " + name, false);
            }
        }
    }

    /** Espera a que el del navegador este listo, y a jugar hasta que se cierre el proceso. */
    private static void hold(final ServerGameLobby lobby, final WebInvite gate) throws InterruptedException {
        readyHost(lobby);
        until(() -> {
            for (int i = 0; i < lobby.getNumberOfSlots(); i++) {
                final LobbySlot s = lobby.getSlot(i);
                if (s.getType() == LobbySlotType.REMOTE && s.isReady() && s.getDeck() != null) {
                    return true;
                }
            }
            return false;
        }, 1_800_000);
        final Runnable start = lobby.startGame();
        if (start != null) {
            start.run();
            gate.playing(true);
            System.out.println("  PARTIDA EMPEZADA");
        }
        Thread.sleep(3_600_000);
    }

    private static void readyHost(final ServerGameLobby lobby) {
        final Deck mine = NeoFormat.COMMANDER.decks().stream().findFirst()
                .orElseGet(() -> NeoLobby.generateDeck(NeoFormat.COMMANDER));
        for (int i = 0; i < lobby.getNumberOfSlots(); i++) {
            if (lobby.getSlot(i).getType() == LobbySlotType.LOCAL) {
                lobby.applyToSlot(i, UpdateLobbyPlayerEvent.deckUpdate(mine));
                lobby.applyToSlot(i, UpdateLobbyPlayerEvent.isReadyUpdate(true));
            }
        }
    }

    /** El programa de la pagina: el trozo gordo, que es donde estan el logo y los enlaces. */
    private static String script(final HttpClient http, final WebInvite gate) throws Exception {
        final String loader = get(http, gate, "js/app.js");
        final java.util.regex.Matcher m = java.util.regex.Pattern.compile("main-[A-Z0-9]+\\.js").matcher(loader);
        return m.find() ? get(http, gate, "js/chunks/" + m.group()) : loader;
    }

    private static String get(final HttpClient http, final WebInvite gate, final String path) throws Exception {
        return http.send(HttpRequest.newBuilder(URI.create(gate.link("127.0.0.1").replace("/?", "/" + path + "?")))
                .build(), HttpResponse.BodyHandlers.ofString()).body();
    }

    private static int seatOf(final ServerGameLobby lobby, final String name) {
        for (int i = 0; i < lobby.getNumberOfSlots(); i++) {
            final LobbySlot s = lobby.getSlot(i);
            if (s != null && name.equals(s.getName()) && s.getType() == LobbySlotType.REMOTE) {
                return i;
            }
        }
        return -1;
    }

    private static String legalDeck(final JsonObject decks) {
        System.out.println("  un mazo: " + decks.getAsJsonArray("decks").get(0));
        for (final JsonElement e : decks.getAsJsonArray("decks")) {
            final JsonObject d = e.getAsJsonObject();
            final String key = d.get("key").getAsString();
            if (!key.startsWith("gen:") && (!d.has("problem") || d.get("problem").isJsonNull())) {
                return key;
            }
        }
        return decks.getAsJsonArray("decks").get(0).getAsJsonObject().get("key").getAsString();
    }

    private static boolean onlyShipped(final JsonObject decks) {
        final List<String> own = new java.util.ArrayList<>();
        FModel.getDecks().getCommander().forEach(d -> own.add(d.getName()));
        for (final JsonElement e : decks.getAsJsonArray("decks")) {
            if (own.contains(e.getAsJsonObject().get("name").getAsString())) {
                System.out.println("  del anfitrion: " + e.getAsJsonObject().get("name"));
                return false;
            }
        }
        return true;
    }

    /** El anfitrion, en automatico. */
    private static final class HostUi extends NeoMatchUI {
        HostUi() {
            super(NeoMatchUI.Mode.AUTO_PLAY, false);
        }
    }

    /** Un navegador de mentira: lo justo del idioma de la pagina para jugar. */
    private static final class Browser implements WebSocket.Listener {
        private final HttpClient http;
        private final WebInvite gate;
        private final String id;
        private final List<JsonObject> got = new CopyOnWriteArrayList<>();
        private final StringBuilder part = new StringBuilder();
        private final ScheduledExecutorService hands = Executors.newSingleThreadScheduledExecutor(r -> {
            final Thread t = new Thread(r, "navegador");
            t.setDaemon(true);
            return t;
        });
        private volatile WebSocket socket;
        private volatile boolean plays;
        private volatile JsonObject prompt;
        private volatile int answers;

        Browser(final HttpClient http, final WebInvite gate, final String id) {
            this.http = http;
            this.gate = gate;
            this.id = id;
            open();
        }

        private void open() {
            final String host = "127.0.0.1:" + gate.port();
            final String token = gate.link("x").replaceAll(".*token=", "");
            socket = http.newWebSocketBuilder().header("Origin", "http://" + host)
                    .buildAsync(URI.create("ws://" + host + "/ws?token=" + token + "&client=" + id), this).join();
        }

        void reload() throws InterruptedException {
            socket.abort();
            Thread.sleep(500);
            got.clear();
            open();
        }

        void close() {
            socket.abort();
            hands.shutdownNow();
        }

        void play() {
            plays = true;
        }

        static JsonObject message(final String type) {
            final JsonObject m = new JsonObject();
            m.addProperty("t", type);
            return m;
        }

        void send(final String type) {
            send(message(type));
        }

        void send(final String type, final String field, final String value) {
            final JsonObject m = message(type);
            m.addProperty(field, value);
            send(m);
        }

        synchronized void send(final JsonObject m) {
            socket.sendText(m.toString(), true).join();
        }

        @Override
        public CompletionStage<?> onText(final WebSocket ws, final CharSequence data, final boolean last) {
            part.append(data);
            if (last) {
                final JsonObject m = JsonParser.parseString(part.toString()).getAsJsonObject();
                part.setLength(0);
                got.add(m);
                react(m);
            }
            ws.request(1);
            return null;
        }

        private void react(final JsonObject m) {
            final String type = m.get("t").getAsString();
            if ("error".equals(type)) {
                System.out.println("  (la pagina dice: " + m.get("message") + ")");
            }
            if ("request".equals(type)) {
                final JsonObject r = message("reply");
                r.addProperty("id", m.get("id").getAsInt());
                r.add("value", m.get("default"));
                hands.schedule(() -> {
                    answers++;
                    send(r);
                }, 20, TimeUnit.MILLISECONDS);
            } else if ("prompt".equals(type) && plays) {
                prompt = m;
                hands.schedule(() -> press(m), 60, TimeUnit.MILLISECONDS);
            }
        }

        private void press(final JsonObject m) {
            if (prompt != m) {
                return;
            }
            final boolean ok = m.getAsJsonObject("ok").get("enabled").getAsBoolean();
            final boolean cancel = m.getAsJsonObject("cancel").get("enabled").getAsBoolean();
            if (ok || cancel) {
                answers++;
                send(ok ? "ok" : "cancel");
            } else if (m.has("selectable") && m.get("selectable") instanceof JsonArray a) {
                // Descartar, elegir objetivo...: la primera que no este ya elegida.
                final String chosen = String.valueOf(m.get("highlighted"));
                for (final JsonElement e : a) {
                    final int key = e.getAsJsonObject().get("ref").getAsInt();
                    if (!chosen.matches(".*\\b" + key + "\\b.*")) {
                        final JsonObject pick = message("selectCard");
                        pick.addProperty("key", key);
                        pick.addProperty("menu", false);
                        pick.addProperty("x", 0);
                        pick.addProperty("y", 0);
                        answers++;
                        send(pick);
                        return;
                    }
                }
            }
        }

        JsonObject last(final String type) {
            JsonObject out = null;
            for (final JsonObject m : got) {
                if (type.equals(m.get("t").getAsString())) {
                    out = m;
                }
            }
            return out;
        }

        JsonObject await(final String type, final Predicate<JsonObject> wanted, final int seconds)
                throws InterruptedException {
            final AtomicReference<JsonObject> found = new AtomicReference<>();
            until(() -> {
                for (final JsonObject m : got) {
                    if (type.equals(m.get("t").getAsString()) && wanted.test(m)) {
                        found.set(m);
                        return true;
                    }
                }
                return false;
            }, seconds * 1000L);
            return found.get();
        }
    }
}
