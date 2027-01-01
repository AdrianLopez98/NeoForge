package forge.neo.lute;

import forge.neo.NeoText;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.*;
import java.util.zip.*;

/**
 * Portable, settings-only challenge code. No event identity, player name,
 * random seed, cards, recorded results or user files. The digest detects
 * accidental corruption and identifies equal configurations; it is not a
 * signature or an attestation of a player's results.
 */
public final class LuteChallengeCode {
    private LuteChallengeCode() {}
    private static final String PREFIX="LUTE1";
    private static final int MAX_RAW=65536, MAX_CODE=96000;
    private static final String NAME=NeoText.get("lute.sharedChallenge");

    private static byte[] canonical(LuteEventOptions options) throws IOException {
        Properties props=LutePresetStore.encode(new LutePresetStore.Preset("last",NAME,options));
        var bytes=new ByteArrayOutputStream();
        props.store(bytes,null);
        // Properties.store escapes arbitrary text and emits one property per
        // line. Discard the dynamic timestamp, then sort the property lines.
        String body=String.join("\n",bytes.toString(StandardCharsets.ISO_8859_1).lines()
                .filter(line->!line.startsWith("#")&&!line.isEmpty()).sorted().toList())+"\n";
        byte[] result=body.getBytes(StandardCharsets.ISO_8859_1);
        if(result.length>MAX_RAW)throw new IllegalArgumentException(NeoText.get("lute.challengeSettingsAreTooLarge"));
        return result;
    }
    private static String fingerprint(byte[] body){
        try{
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(body));
        }catch(NoSuchAlgorithmException impossible){throw new IllegalStateException(impossible);}
    }
    public static String encode(LuteEventOptions options) throws IOException {
        byte[] body=canonical(options);
        var props=new Properties();props.load(new ByteArrayInputStream(body));
        // A versioned preset codec must not silently normalize any settings.
        if(!options.equals(LutePresetStore.decode("last",props).options()))
            throw new IllegalArgumentException(NeoText.get("lute.theseSavedSettingsCannotBeSharedExactly"));
        var zipped=new ByteArrayOutputStream();
        try(var gzip=new GZIPOutputStream(zipped)){gzip.write(body);}
        String code=PREFIX+"."+Base64.getUrlEncoder().withoutPadding().encodeToString(zipped.toByteArray())+"."+fingerprint(body);
        if(code.length()>MAX_CODE)throw new IllegalArgumentException(NeoText.get("lute.challengeCodeIsTooLarge"));
        return code;
    }
    /** Compact identifier for display alongside a local, unverified record. */
    public static String id(LuteEventOptions options) throws IOException {
        String code=encode(options);
        return code.substring(code.lastIndexOf('.')+1,code.lastIndexOf('.')+13).toUpperCase(Locale.ROOT);
    }
    public static LuteEventOptions decode(String code) throws IOException {
        if(code==null||code.length()>MAX_CODE)throw new IllegalArgumentException(NeoText.get("lute.missingOrOversizedChallengeCode"));
        var pieces=code.strip().split("\\.",-1);
        if(pieces.length!=3||!PREFIX.equals(pieces[0])||!pieces[1].matches("[A-Za-z0-9_-]+")||!pieces[2].matches("[0-9a-f]{64}"))
            throw new IllegalArgumentException(NeoText.get("lute.expectedALute1ChallengeCode"));
        byte[] zipped=Base64.getUrlDecoder().decode(pieces[1]);
        byte[] raw;
        try(var gzip=new GZIPInputStream(new ByteArrayInputStream(zipped))){
            raw=gzip.readNBytes(MAX_RAW+1);
            if(raw.length>MAX_RAW||gzip.read()!=-1)throw new IllegalArgumentException(NeoText.get("lute.challengeSettingsExceedTheSizeLimit"));
        }
        if(!fingerprint(raw).equals(pieces[2]))throw new IllegalArgumentException(NeoText.get("lute.challengeChecksumMismatchCopyTheFullCode"));
        var props=new Properties();props.load(new ByteArrayInputStream(raw));
        if(!NAME.equals(props.getProperty("name")))throw new IllegalArgumentException(NeoText.get("lute.thisIsNotASettingsOnlyChallenge"));
        var options=LutePresetStore.decode("last",props).options();
        // Reject duplicate, foreign, ignored and noncanonical fields. The
        // payload is a standalone validated configuration, never save data.
        if(!Arrays.equals(raw,canonical(options)))throw new IllegalArgumentException(NeoText.get("lute.challengeIsNotAnExactSupportedConfiguration"));
        return options;
    }
}
