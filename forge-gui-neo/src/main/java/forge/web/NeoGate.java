package forge.web;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import forge.gamemodes.net.server.FServerManager;
import forge.gui.GuiBase;
import forge.localinstance.properties.ForgePreferences.FPref;
import forge.model.FModel;
import io.netty.bootstrap.Bootstrap;
import io.netty.bootstrap.ServerBootstrap;
import io.netty.channel.Channel;
import io.netty.channel.ChannelFutureListener;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelInboundHandlerAdapter;
import io.netty.channel.ChannelInitializer;
import io.netty.channel.ChannelOption;
import io.netty.channel.DefaultEventLoopGroup;
import io.netty.channel.EventLoopGroup;
import io.netty.channel.local.LocalServerChannel;
import io.netty.channel.nio.NioEventLoopGroup;
import io.netty.channel.socket.nio.NioSocketChannel;
import io.netty.util.ReferenceCountUtil;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.PrintStream;
import java.net.InetAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.Deque;

/**
 * La puerta web: el proceso que deja entrar a NUESTRA sala desde un navegador.
 *
 * <p>La interfaz web la trae Forge (modulo {@code forge-gui-web}, #13386) y se
 * usa tal cual. Pero esta hecha para que el anfitrion tambien juegue en un
 * navegador, dentro de su mismo proceso y con su {@code IGuiBase}; aqui el
 * anfitrion juega en nuestra mesa. Por eso va <b>en su propio proceso</b>, como
 * la Aventura: alli {@code GuiBase} es el de la web y no hay dos interfaces
 * peleandose por un estatico.
 *
 * <p><b>El truco.</b> Cada navegador juega con un {@code FGameClient} que se
 * conecta a {@link FServerManager#LOOPBACK}, una direccion que solo existe
 * dentro del proceso. Aqui escucha un cable ({@link Pipe}): lo que entra por
 * ella sale por TCP al servidor de NeoForge, que lo ve como a un invitado mas.
 * Ni el motor ni la sesion web se enteran.
 *
 * <p>Vive en el paquete {@code forge.web} porque {@code WebHub} no es publico.
 * Lo que hubo que cambiar de Forge son dos copias sombra, {@code WebHub} y
 * {@code WebServer}, con sus bloques {@code NEOFORGE}; las vigila
 * {@code webgatecheck}.
 *
 * <p>Habla con NeoForge por la entrada y la salida, una linea JSON cada vez
 * (las de salida empiezan por {@link #MARK}). Si NeoForge se cierra, la entrada
 * se acaba y este proceso tambien.
 */
public final class NeoGate {

    /** Delante de cada linea para NeoForge; lo demas de la salida es registro. */
    public static final String MARK = "@neo:";

    /**
     * Las propiedades de este proceso, en una variable de entorno
     * ({@code clave=valor} por lineas): al {@code .exe} no se le pasan {@code -D}.
     */
    public static final String PROPS_ENV = "NEO_WEBGATE_PROPS";

    /** El puerto de la web de Forge, por si no se pide otro. */
    public static final int DEFAULT_PORT = 36743;

    private static volatile boolean on;
    private static volatile boolean playing;
    private static volatile int hostPort;
    private static PrintStream out;
    private static final EventLoopGroup WIRES = new NioEventLoopGroup(2);

    private NeoGate() {
    }

    /** Si este proceso es la puerta. Lo preguntan los bloques NEOFORGE. */
    static boolean on() {
        return on;
    }

    /** Si la sala esta jugando: a una partida empezada no entra nadie. */
    static boolean playing() {
        return playing;
    }

    /** Alguien ha hablado desde un navegador: lo reparte NeoForge. */
    static void said(final String who, final String text) {
        final JsonObject m = message("say");
        m.addProperty("from", who);
        m.addProperty("text", text);
        send(m);
    }

    /** El cable de un Forge de escritorio o de movil que entra por el enlace. */
    static void wire(final Channel ch) {
        ch.pipeline().addLast(new Pipe());
    }

    public static void main(final String[] args) throws Exception {
        on = true;
        final String props = System.getenv(PROPS_ENV);
        for (final String line : props == null ? new String[0] : props.split("\n")) {
            final int eq = line.indexOf('=');
            if (eq > 0) {
                System.setProperty(line.substring(0, eq), line.substring(eq + 1));
            }
        }
        // La salida de verdad para nosotros, y la de Forge por el mismo sitio.
        out = new PrintStream(System.out, true, StandardCharsets.UTF_8);
        hostPort = Integer.getInteger("neo.gate.host", 0);
        final String token = System.getProperty("neo.gate.token", "");
        final int port = Integer.getInteger("neo.gate.port", DEFAULT_PORT);
        try {
            final WebGuiBase ui = new WebGuiBase();
            GuiBase.setInterface(ui);
            final String language = System.getProperty("neo.gate.language");
            FModel.initialize(null, prefs -> {
                if (language != null) {
                    prefs.setPref(FPref.UI_LANGUAGE, language);
                }
                // En la sala se juega a una partida (NetHostedMatch), y es lo
                // que la pagina ensenya como "al mejor de".
                prefs.setPref(FPref.UI_MATCHES_PER_GAME, "1");
                return null;
            }, false);

            new ServerBootstrap().group(new DefaultEventLoopGroup(1), new DefaultEventLoopGroup())
                    .channel(LocalServerChannel.class)
                    .childHandler(new ChannelInitializer<Channel>() {
                        @Override
                        protected void initChannel(final Channel ch) {
                            wire(ch);
                        }
                    })
                    .bind(FServerManager.LOOPBACK).sync();

            final WebHub hub = new WebHub(ui, Integer.MAX_VALUE, () -> { });
            hub.quitWhenEmpty(false);
            final WebServer server = new WebServer(hub, token, port);
            hub.setServer(server);
            final JsonObject ready = message("ready");
            ready.addProperty("port", server.port());
            send(ready);
            listen(hub);
            hub.shutdown();
            server.close();
        } catch (final Throwable e) {
            e.printStackTrace();
            final JsonObject failed = message("failed");
            failed.addProperty("why", String.valueOf(e.getMessage() == null ? e : e.getMessage()));
            send(failed);
        }
        System.exit(0);
    }

    /** Lo que dice NeoForge, hasta que cierre. */
    private static void listen(final WebHub hub) throws java.io.IOException {
        final BufferedReader in = new BufferedReader(new InputStreamReader(System.in, StandardCharsets.UTF_8));
        String line;
        while ((line = in.readLine()) != null) {
            final JsonObject m;
            try {
                m = JsonParser.parseString(line).getAsJsonObject();
            } catch (final RuntimeException e) {
                System.out.println("[puerta] linea que no se entiende: " + e);
                continue;
            }
            switch (m.get("t").getAsString()) {
                case "chat" -> hub.relay(m.get("from").getAsString(), m.get("text").getAsString());
                case "playing" -> {
                    playing = m.get("on").getAsBoolean();
                    if (!playing) {
                        // La sala vuelve a tener sitio: los que esperaban, dentro.
                        hub.hostGameOpened();
                    }
                }
                case "quit" -> {
                    return;
                }
                default -> { }
            }
        }
    }

    private static JsonObject message(final String type) {
        final JsonObject m = new JsonObject();
        m.addProperty("t", type);
        return m;
    }

    private static synchronized void send(final JsonObject m) {
        if (out != null) {
            out.println(MARK + m);
        }
    }

    /**
     * Un extremo del cable. Al abrirse conecta con el servidor de NeoForge y
     * desde ahi pasa los bytes tal cual en los dos sentidos.
     */
    private static final class Pipe extends ChannelInboundHandlerAdapter {
        private final Deque<Object> early = new ArrayDeque<>();
        private Channel far;

        @Override
        public void channelActive(final ChannelHandlerContext ctx) {
            final Channel near = ctx.channel();
            new Bootstrap().group(WIRES).channel(NioSocketChannel.class)
                    .option(ChannelOption.TCP_NODELAY, true)
                    .handler(new ChannelInboundHandlerAdapter() {
                        @Override
                        public void channelRead(final ChannelHandlerContext c, final Object msg) {
                            near.writeAndFlush(msg);
                        }

                        @Override
                        public void channelInactive(final ChannelHandlerContext c) {
                            near.close();
                        }

                        @Override
                        public void exceptionCaught(final ChannelHandlerContext c, final Throwable e) {
                            c.close();
                        }
                    })
                    .connect(InetAddress.getLoopbackAddress(), hostPort)
                    .addListener((ChannelFutureListener) f -> near.eventLoop().execute(() -> {
                        if (!f.isSuccess() || !near.isActive()) {
                            f.channel().close();
                            near.close();
                            return;
                        }
                        far = f.channel();
                        while (!early.isEmpty()) {
                            far.write(early.poll());
                        }
                        far.flush();
                    }));
        }

        @Override
        public void channelRead(final ChannelHandlerContext ctx, final Object msg) {
            if (far == null) {
                early.add(msg);
            } else {
                far.writeAndFlush(msg);
            }
        }

        @Override
        public void channelInactive(final ChannelHandlerContext ctx) {
            while (!early.isEmpty()) {
                ReferenceCountUtil.release(early.poll());
            }
            if (far != null) {
                far.close();
            }
        }

        @Override
        public void exceptionCaught(final ChannelHandlerContext ctx, final Throwable e) {
            ctx.close();
        }
    }
}
