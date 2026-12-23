package forge.neo.net;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import forge.gamemodes.net.server.PortForward;
import forge.localinstance.properties.ForgeConstants;
import forge.neo.platform.NeoOs;
import forge.web.NeoGate;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;

/**
 * Invitar con un enlace: enciende la puerta web ({@link NeoGate}) junto a
 * nuestra sala y habla con ella.
 *
 * <p>Este lado no sabe nada de paginas ni de sockets: lanza el proceso, le pasa
 * el chat y si se esta jugando, y recibe lo que escriben los del navegador. Los
 * asientos no pasan por aqui — un navegador entra en la sala como un invitado
 * mas, por el puerto de siempre.
 *
 * <p>La puerta tiene <b>sus propios datos</b> ({@code <datos>/neo/web}): los
 * mazos y ajustes del anfitrion no salen en la pagina de nadie, y dos procesos
 * no escriben el mismo fichero de preferencias. Las imagenes si son las mismas.
 */
public final class WebInvite {

    /** Lo que la sala tiene que saber. Llega en un hilo cualquiera. */
    public interface Listener {
        /** Ya se puede entrar. */
        void ready(WebInvite invite);

        /** No ha arrancado, o se ha parado sola. */
        void failed(String why);

        /** Alguien ha escrito desde un navegador. */
        void said(String who, String text);
    }

    /** En el .exe no se pueden pasar {@code -D}: van en esta variable. */
    static final String PROPS_ENV = NeoGate.PROPS_ENV;

    private final Listener listener;
    private final String token = newToken();
    private volatile Process process;
    private volatile PrintWriter toGate;
    private volatile int port;
    private volatile boolean stopping;
    private volatile boolean playing;
    private volatile PortForward forward;

    public WebInvite(final Listener listener) {
        this.listener = listener;
    }

    private static String newToken() {
        final byte[] bytes = new byte[8];
        new SecureRandom().nextBytes(bytes);
        return HexFormat.of().formatHex(bytes);
    }

    /**
     * Enciende la puerta. Vuelve enseguida: avisa por {@link Listener#ready}
     * cuando ha leido las cartas (unos segundos).
     *
     * @param hostPort el puerto de NUESTRA sala
     * @param webPort  el del enlace; 0 = uno libre
     */
    public synchronized void start(final int hostPort, final int webPort) throws IOException {
        if (process != null) {
            return;
        }
        final List<String> props = new ArrayList<>();
        props.add("neo.gate.host=" + hostPort);
        props.add("neo.gate.port=" + webPort);
        props.add("neo.gate.token=" + token);
        props.add("neo.gate.language=" + forge.model.FModel.getPreferences().getPref(
                forge.localinstance.properties.ForgePreferences.FPref.UI_LANGUAGE));

        final ProcessBuilder pb = NeoOs.relaunch(command());
        pb.environment().put(PROPS_ENV, String.join("\n", props));
        // La web busca res\ desde la carpeta de trabajo hacia arriba.
        pb.directory(new File(ForgeConstants.ASSETS_DIR).getCanonicalFile());
        pb.redirectErrorStream(true);
        final File root = new File(ForgeConstants.USER_DIR, "neo" + File.separator + "web");
        root.mkdirs();
        if (!new File(ForgeConstants.PROFILE_FILE).isFile()) {
            pb.environment().put("APPDATA", root.getPath());
        }
        final Process p = pb.start();
        process = p;
        toGate = new PrintWriter(new OutputStreamWriter(p.getOutputStream(), StandardCharsets.UTF_8), true);
        final Thread reader = new Thread(() -> read(p, new File(root, "web.log")), "neo-web-gate");
        reader.setDaemon(true);
        reader.start();
    }

    private void read(final Process p, final File log) {
        String why = null;
        try (BufferedReader in = new BufferedReader(new InputStreamReader(p.getInputStream(), StandardCharsets.UTF_8));
             PrintWriter out = new PrintWriter(new OutputStreamWriter(new FileOutputStream(log),
                     StandardCharsets.UTF_8), true)) {
            String line;
            while ((line = in.readLine()) != null) {
                if (!line.startsWith(NeoGate.MARK)) {
                    // El enlace lleva la llave de la sala: no se queda escrita.
                    out.println(line.replace(token, "***"));
                    continue;
                }
                final JsonObject m = JsonParser.parseString(line.substring(NeoGate.MARK.length())).getAsJsonObject();
                switch (m.get("t").getAsString()) {
                    case "ready" -> {
                        port = m.get("port").getAsInt();
                        System.out.println("[web] la puerta web esta abierta en el puerto " + port);
                        listener.ready(this);
                    }
                    case "say" -> listener.said(m.get("from").getAsString(), m.get("text").getAsString());
                    case "failed" -> why = m.get("why").getAsString();
                    default -> { }
                }
            }
        } catch (final IOException | RuntimeException e) {
            why = String.valueOf(e);
        }
        port = 0;
        if (!stopping) {
            System.out.println("[web] la puerta web se ha cerrado: " + why);
            listener.failed(why == null ? "" : why);
        }
    }

    /** Si ya se puede entrar por el enlace. */
    public boolean isReady() {
        return port > 0;
    }

    public int port() {
        return port;
    }

    /** El enlace para quien llegue a esta maquina por {@code address}. */
    public String link(final String address) {
        final String host = address.indexOf(':') >= 0 && !address.startsWith("[")
                ? "[" + address + "]" : address;
        return "http://" + host + ":" + port + "/?token=" + token;
    }

    /** Una linea del chat de la sala, para los del navegador. */
    public void chat(final String who, final String text) {
        final JsonObject m = new JsonObject();
        m.addProperty("t", "chat");
        m.addProperty("from", who);
        m.addProperty("text", text);
        send(m);
    }

    /** Si la sala esta jugando: a una partida empezada no entra nadie nuevo. */
    public void playing(final boolean on) {
        if (playing == on) {
            return;
        }
        playing = on;
        final JsonObject m = new JsonObject();
        m.addProperty("t", "playing");
        m.addProperty("on", on);
        send(m);
    }

    /** Le pide al router que deje pasar el puerto del enlace (UPnP). */
    public void openRouter(final java.util.function.Consumer<Boolean> result) {
        final PortForward f = new PortForward(port);
        forward = f;
        f.open(result);
    }

    private void send(final JsonObject m) {
        final PrintWriter w = toGate;
        if (w != null) {
            synchronized (w) {
                w.println(m);
            }
        }
    }

    /** Cierra la puerta. Los del navegador se van de la sala. */
    public synchronized void stop() {
        stopping = true;
        final PortForward f = forward;
        if (f != null) {
            f.close();
        }
        final Process p = process;
        if (p == null) {
            return;
        }
        final PrintWriter w = toGate;
        if (w != null) {
            // Con la entrada cerrada la puerta se va sola, ordenadamente.
            w.close();
        }
        p.onExit().orTimeout(5, java.util.concurrent.TimeUnit.SECONDS).exceptionally(e -> {
            p.destroyForcibly();
            return p;
        });
    }

    private static List<String> command() {
        final List<String> cmd = new ArrayList<>();
        final File bin = new File(System.getProperty("java.home"), "bin");
        File java = new File(bin, "java.exe");
        if (!java.isFile()) {
            java = new File(bin, "java");
        }
        final String app = System.getProperty("jpackage.app-path");
        if (!java.isFile() && app != null) {
            // El Java del paquete no trae ejecutable: se relanza el propio
            // programa, y NeoMain lo manda a NeoGate.
            cmd.add(app);
            cmd.add("webgate");
            return cmd;
        }
        cmd.add(java.getPath());
        cmd.add("--add-opens");
        cmd.add("java.base/java.util=ALL-UNNAMED");
        cmd.add("--add-opens");
        cmd.add("java.base/java.lang=ALL-UNNAMED");
        cmd.add("-Dfile.encoding=UTF-8");
        // Lee JPEG para las miniaturas, pero no abre ninguna ventana.
        cmd.add("-Djava.awt.headless=true");
        cmd.add("-Xmx2g");
        cmd.add("-cp");
        final StringBuilder cp = new StringBuilder();
        for (final String entry : System.getProperty("java.class.path").split(File.pathSeparator)) {
            if (!entry.isEmpty()) {
                cp.append(cp.length() > 0 ? File.pathSeparator : "").append(new File(entry).getAbsolutePath());
            }
        }
        cmd.add(cp.toString());
        cmd.add(NeoGate.class.getName());
        return cmd;
    }
}
