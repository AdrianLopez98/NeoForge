package forge.gamemodes.net.client;

import java.io.File;
import java.io.IOException;

import forge.gamemodes.net.CompatibleObjectDecoder;
import forge.gamemodes.net.event.IdentifiableNetEvent;
import forge.gamemodes.net.event.NetEvent;
import forge.gamemodes.replay.ReplayReader;
import forge.gui.interfaces.IGuiGame;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import io.netty.channel.embedded.EmbeddedChannel;
import io.netty.handler.codec.serialization.ClassResolvers;

/**
 * Runs a whole replay through Forge's network client as fast as it goes, for the statistics.
 *
 * <p><b>Our own file, not Forge's.</b> It is in this package only because {@code GameClientHandler} is not visible from
 * outside, like {@code forge.gamemodes.match.input.NeoPaymentPeek}. It changes nothing of the engine.
 */
public final class NeoStatsReplayFeed {

    private static final int MAX_FRAME_BYTES = 64 * 1024 * 1024;

    private NeoStatsReplayFeed() {
    }

    /** Nobody to answer to: whatever the screen would send is dropped. */
    private static final class Mute extends FGameClient {
        Mute(final IGuiGame gui) {
            super("stats", gui, "replay", 0);
        }

        @Override
        public void send(final NetEvent event) {
        }

        @Override
        public Object sendAndWait(final IdentifiableNetEvent event) {
            return null;
        }
    }

    /**
     * Feeds every frame to {@code gui}. Not to be called from the interface thread: the messages are applied there.
     *
     * @return how long the game lasted, in milliseconds
     */
    public static int run(final File file, final IGuiGame gui) throws IOException {
        final Mute client = new Mute(gui);
        final EmbeddedChannel channel = new EmbeddedChannel(
                new CompatibleObjectDecoder(MAX_FRAME_BYTES, ClassResolvers.cacheDisabled(null)));
        // Added with the channel already live, so that it does not try to log in to a server.
        channel.pipeline().addLast(new GameClientHandler(client));
        int last = 0;
        try (ReplayReader reader = ReplayReader.open(file)) {
            while (reader.next() && channel.isOpen()) {
                last = Math.max(last, reader.getTimeMs());
                final byte[] payload = reader.getPayload();
                final ByteBuf frame = Unpooled.buffer(payload.length + 4, payload.length + 4);
                frame.writeInt(payload.length).writeBytes(payload);
                channel.writeInbound(frame);
            }
        } finally {
            channel.close();
            client.beginShutdown();
        }
        return last;
    }
}
