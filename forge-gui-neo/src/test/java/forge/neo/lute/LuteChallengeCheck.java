package forge.neo.lute;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.zip.GZIPOutputStream;
import static forge.neo.lute.LutePools.*;

/** Portable rules must round-trip exactly and must not mutate the local preset store. */
final class LuteChallengeCheck {
    private static void check(boolean pass,String label){
        if(!pass)throw new AssertionError(label);
        System.out.println("[LUTE CHALLENGE OK] "+label);
    }
    private static void reject(String code,String label){
        try{LuteChallengeCode.decode(code);throw new AssertionError("Accepted "+label);}
        catch(Exception expected){check(true,label);}
    }
    private static void roundtrip(LuteEventOptions o) throws Exception {
        String code=LuteChallengeCode.encode(o);
        check(o.equals(LuteChallengeCode.decode(code)),"exact "+(o.tournament()==null?"practice":o.tournament().format())+" "+o.progression()+" "+o.rewards().anteSelectionLabel()+" "+o.trading().visibility());
        check(code.equals(LuteChallengeCode.encode(o))&&LuteChallengeCode.id(o).matches("[0-9A-F]{12}"),"stable portable code and identifier");
    }
    static void run(Settings base) {
        try{
            var profiles=List.of("Default");
            var ordinary=new LuteEventOptions(base,4,null,LuteRewardConfig.defaults(null),LuteTradeConfig.defaults(),profiles);
            roundtrip(ordinary);
            var t=new LuteTournament.Settings(LuteTournament.Format.SWISS,4,0,0,3,LuteMatchSeries.Format.BO1);
            var sealed=LuteSealedPool.settings(List.of("FIN","TDM"),Map.of("FIN",3,"TDM",3),40);
            roundtrip(new LuteEventOptions(sealed,4,t,LuteRewardConfig.defaults(t),LuteTradeConfig.defaults(),profiles,LuteSeries.Mode.CAREER));
            var pool=new Settings(List.of("FIN","TDM","FRA"),Distribution.EVERYONE_RANDOM,"FIN",base.rules(),true,40,
                    new LuteColorPlan(5,LuteColorPlan.TWO_OR_THREE,true),Map.of("FIN",4,"TDM",3,"FRA",2),true,Map.of(),Map.of("FIN",2,"TDM",1));
            var br=new LuteTournament.Settings(LuteTournament.Format.BATTLE_ROYAL,8,0,0,128,LuteMatchSeries.Format.BO1);
            var scope=LuteRewardConfig.Scope.TOURNAMENT_SETS;
            String previous="";
            LuteEventOptions last=null;
            for(var mode:LuteRewardConfig.AnteSelection.values()){
                var rewards=new LuteRewardConfig(true,true,new LuteRewardPolicy.Recovery(1,1),scope,true,
                    LuteRewardConfig.values(1,2,3,4),new LuteRewardPolicy.Victory(true,true,1,LuteRewardPolicy.DrawPrize.NONE),
                    LuteRewardConfig.LootSource.ANTE_RANDOM,LuteRewardConfig.values(10,15,25,50),LuteRewardConfig.values(1,2,3,4),4,
                    mode==LuteRewardConfig.AnteSelection.STANDARD,mode==LuteRewardConfig.AnteSelection.BRUTAL,Set.of("FIN","TDM"),Map.of(),true);
                var trade=new LuteTradeConfig(true,2,3,12,scope,true,4,1,LuteTradeConfig.ReserveVisibility.KNOWN,true);
                last=new LuteEventOptions(pool,8,br,rewards,trade,profiles,LuteSeries.Mode.IRONMAN,4,new LuteCollectionLimit(70),true,true,3);
                roundtrip(last);
                String id=LuteChallengeCode.id(last);
                check(!id.equals(previous),"Ante mode changes challenge identity");previous=id;
            }
            var dir=Files.createTempDirectory("lute-challenge");
            var presets=new LutePresetStore(dir);presets.remember(ordinary);
            String code=LuteChallengeCode.encode(last);
            String tampered=code.substring(0,code.length()-1)+(code.endsWith("0")?"1":"0");
            reject(tampered,"changed checksum rejected");reject("LUTE2"+code.substring(5),"unsupported version rejected");
            reject("LUTE1.broken","truncated code rejected");reject("x".repeat(96001),"oversized text rejected");
            var bytes=new ByteArrayOutputStream();
            try(var gz=new GZIPOutputStream(bytes)){gz.write(new byte[65537]);}
            reject("LUTE1."+Base64.getUrlEncoder().withoutPadding().encodeToString(bytes.toByteArray())+"."+"0".repeat(64),"oversized decompression rejected");
            check(LuteChallengeCode.decode(" \n"+code+"\n ").equals(last),"surrounding whitespace tolerated");
            check(presets.last().options().equals(ordinary),"decoding and failure do not change local presets");
            presets.remember(last);check(presets.last().options().equals(last),"existing local preset roundtrip unchanged");
            System.out.println("[LUTE CHALLENGE PASS]");
        }catch(Exception ex){throw new RuntimeException(ex);}
    }
}
