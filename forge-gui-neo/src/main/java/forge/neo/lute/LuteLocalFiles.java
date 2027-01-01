package forge.neo.lute;

import forge.neo.NeoText;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.*;

/** Small atomic metadata/preset writes, never into the base game's stores. */
final class LuteLocalFiles {
    private LuteLocalFiles() {}
    static Path root() {
        var data = forge.neo.NeoPortable.dataDir();
        // Unpackaged development runs have no launcher-provided data directory.
        return (data == null ? Path.of("datos") : data.toPath()).resolve("lute");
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
            throw new IOException(NeoText.get("lute.invalidLUTEMetadata")+target.getFileName());
        var bytes=Files.readAllBytes(target);
        if(bytes.length>max) throw new IOException(NeoText.get("lute.lUTEMetadataTooLarge"));
        return bytes;
    }
    static String name(String name) {
        if(name==null) throw new IllegalArgumentException(NeoText.get("lute.enterAName"));
        String value=name.strip();
        if(value.isEmpty()||value.length()>80||value.codePoints().anyMatch(Character::isISOControl))
            throw new IllegalArgumentException(NeoText.get("lute.enterANameOf180Characters"));
        return value;
    }
}
