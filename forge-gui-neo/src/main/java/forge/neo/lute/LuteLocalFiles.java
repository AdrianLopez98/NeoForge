package forge.neo.lute;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.*;

/** Small atomic metadata/preset writes, never into the base game's stores. */
final class LuteLocalFiles {
    private LuteLocalFiles() {}
    /** Con lo demas del jugador: en la portable y en el paquete va dentro de datos, como la Liga. */
    static Path root() {
        return new java.io.File(forge.neo.look.NeoLook.root(), "lute").toPath();
    }
    static void write(Path target, byte[] bytes) throws IOException {
        Path dir=target.getParent();
        Files.createDirectories(dir);
        Path temp=Files.createTempFile(dir,"lute-meta-",".tmp");
        try {
            try(var channel=FileChannel.open(temp,StandardOpenOption.WRITE,StandardOpenOption.TRUNCATE_EXISTING)) {
                var buffer=ByteBuffer.wrap(bytes);
                while(buffer.hasRemaining()) channel.write(buffer);
                channel.force(true);
            }
            Files.move(temp,target,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
        } finally { Files.deleteIfExists(temp); }
    }
    static byte[] read(Path target,int max) throws IOException {
        if(!Files.isRegularFile(target,LinkOption.NOFOLLOW_LINKS)||Files.size(target)>max)
            throw new IOException("Invalid L.U.T.E. metadata: "+target.getFileName());
        var bytes=Files.readAllBytes(target);
        if(bytes.length>max) throw new IOException("L.U.T.E. metadata too large.");
        return bytes;
    }
    static String name(String name) {
        if(name==null) throw new IllegalArgumentException("Enter a name.");
        String value=name.strip();
        if(value.isEmpty()||value.length()>80||value.codePoints().anyMatch(Character::isISOControl))
            throw new IllegalArgumentException("Enter a name of 1–80 characters without line breaks.");
        return value;
    }

    /** InputStream.readNBytes no esta en Android hasta la 13. */
    static byte[] some(java.io.InputStream in, int count) throws IOException {
        byte[] out = new byte[count];
        int done = 0;
        while (done < count) {
            int n = in.read(out, done, count - done);
            if (n < 0) {
                break;
            }
            done += n;
        }
        return done == count ? out : java.util.Arrays.copyOf(out, done);
    }
}
