package forge.neo.lute;

import forge.neo.NeoText;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import static forge.neo.lute.LutePools.Rarity;

/** Small versioned, card-independent settings files. Last-used and named presets
 * are distinct files; applying a preset creates no event until Generate. */
public final class LutePresetStore {
    private final Path root;
    public record Preset(String id,String name,LuteEventOptions options) {
        @Override public String toString(){return name;}
    }
    public LutePresetStore(Path luteRoot){root=luteRoot.resolve("presets");}
    private Path path(String id){
        if(!"last".equals(id)&&!UUID.fromString(id).toString().equals(id)) throw new IllegalArgumentException(NeoText.get("lute.invalidPresetIdentity"));
        return root.resolve(id+".properties");
    }
    public Preset last() throws IOException {
        return Files.exists(path("last"))?read("last"):null;
    }
    public List<Preset> named() throws IOException {
        if(!Files.isDirectory(root)) return List.of();
        var result=new ArrayList<Preset>();
        try(var files=Files.list(root)) {
            for(Path file:files.toList()) {
                String n=file.getFileName().toString();
                if(!n.endsWith(".properties")||n.equals("last.properties")) continue;
                String id=n.substring(0,n.length()-11);
                try { result.add(read(id)); }
                catch(Exception error){System.err.println("LUTE preset kept but unreadable: "+n+": "+error.getMessage());}
            }
        }
        result.sort(Comparator.comparing(Preset::name,String.CASE_INSENSITIVE_ORDER));
        return List.copyOf(result);
    }
    public Preset create(String name,LuteEventOptions options) throws IOException {
        var p=new Preset(UUID.randomUUID().toString(),LuteLocalFiles.name(name),options);
        write(p);return p;
    }
    public void remember(LuteEventOptions options) throws IOException {
        write(new Preset("last",NeoText.get("lute.lastTournamentSettings"),options));
    }
    public void delete(Preset preset) throws IOException {
        if("last".equals(preset.id())) throw new IllegalArgumentException(NeoText.get("lute.cannotDeleteLastSettingsHere"));
        Files.deleteIfExists(path(preset.id()));
    }
    private static void put(Properties p,String key,Object value){p.setProperty(key,Objects.toString(value,""));}
    private static String get(Properties p,String key){
        String s=p.getProperty(key);
        if(s==null) throw new IllegalArgumentException(NeoText.get("lute.missingPresetField")+key);
        return s;
    }
    private static int integer(Properties p,String key){return Integer.parseInt(get(p,key));}
    private static boolean bool(Properties p,String key){
        String s=get(p,key);
        if(!s.equals("true")&&!s.equals("false"))throw new IllegalArgumentException(NeoText.get("lute.invalidPresetFlag")+key);
        return Boolean.parseBoolean(s);
    }
    static Properties encode(Preset preset) {
        var p=new Properties();var o=preset.options();var pool=o.pool();var t=o.tournament();var r=o.rewards();var trade=o.trading();
        boolean mixed=pool.mixedExpansions();
        boolean colors=pool.colors().enabled()||mixed;
        int baseVersion=pool.completeExpansions()?13:mixed?12:pool.colors().expandedRivalOptions()?11:LuteBattleRoyal.enabled(t)?10:pool.colors().lockAi()?9:colors?8:o.protectReinforcements()?7:o.recycleEliminated()?6:o.collectionLimit().enabled()?5:r.lootSource().anteSource()!=null?4:o.sharedCopies()>0?3:o.progression().ongoing()?2:1;
        boolean extended=LuteBattleRoyal.enabled(t)&&(r.anteEscalationInterval()>0||t.rounds()>64);
        boolean custom=o.qualifyingPlaces()>1;
        boolean choice=r.choosesAnte();
        int innerVersion=choice?16:extended?14:custom?15:baseVersion;
        int outerVersion=pool.sealed()?17:innerVersion;
        int previousVersion=r.extended()?19:trade.extended()?18:outerVersion;
        int wrappedVersion=pool.restrictedOpening()?(pool.partialOpening()?21:20):previousVersion;
        int previousOuter=r.expandedAnte()?23:trade.aiTrading()?22:wrappedVersion;
        int tradeVersion=trade.downgradeQuantity()>1?24:previousOuter;
        put(p,"version",trade.perRound()?25:tradeVersion);
        put(p,"tradeStyleMask",trade.styleMask());
        if(trade.perRound()){put(p,"tradePeriodBaseVersion",tradeVersion);put(p,"tradeLimitPeriod",trade.limitPeriod().name());}
        if(trade.downgradeQuantity()>1)put(p,"downgradeBaseVersion",previousOuter);
        if(r.expandedAnte()){put(p,"anteRollBaseVersion",trade.aiTrading()?22:wrappedVersion);put(p,"anteRollMode",r.anteRollMode().name());}
        if(trade.aiTrading())put(p,"rivalTradeBaseVersion",wrappedVersion);
        if(pool.restrictedOpening()){put(p,"openingBaseVersion",previousVersion);put(p,"startingSets",String.join(",",new TreeSet<>(pool.openingSets())));if(pool.partialOpening())pool.startingQuantities().forEach((code,n)->put(p,"opening."+code,n));}
        if(r.extended()){
            put(p,"rewardBaseVersion",trade.extended()?18:outerVersion);put(p,"winnerChoosesAnte",r.winnerChoosesAnte());put(p,"careerRecoveryLimit",r.careerRecoveryLimit());
            put(p,"reinforcementSets",String.join(",",new TreeSet<>(r.reinforcementSets())));
            put(p,"reinforcementPackSets",String.join(",",new TreeSet<>(r.reinforcementPacks().keySet())));r.reinforcementPacks().forEach((code,n)->put(p,"reinforcementPack."+code,n));
        }
        if(trade.extended()){
            put(p,"tradeBaseVersion",outerVersion);put(p,"upgradeCost",trade.upgradeCost());
            put(p,"downgradeCost",trade.downgradeCost());put(p,"reserveVisibility",trade.visibility().name());
        }
        if(pool.sealed()){
            put(p,"sealedBaseVersion",innerVersion);
            for(String set:pool.sets())put(p,"booster."+set,pool.boosterPacks().get(set));
        }
        if(choice){put(p,"baseVersion",baseVersion);put(p,"anteEscalationInterval",r.anteEscalationInterval());put(p,"qualifyingPlaces",o.qualifyingPlaces());}
        if(custom){put(p,"baseVersion",baseVersion);put(p,"qualifyingPlaces",o.qualifyingPlaces());}
        if(extended){put(p,"baseVersion",baseVersion);put(p,"anteEscalationInterval",r.anteEscalationInterval());}
        if(colors||o.collectionLimit().enabled()||o.sharedCopies()>0||r.lootSource().anteSource()!=null)put(p,"sharedCopies",o.sharedCopies());
        if(colors||o.protectReinforcements())put(p,"recycleEliminated",o.recycleEliminated());
        if(mixed||pool.colors().lockAi()||pool.colors().expandedRivalOptions())put(p,"lockAiColors",pool.colors().lockAi());
        if(colors){put(p,"protectReinforcements",o.protectReinforcements());put(p,"humanColors",pool.colors().human());put(p,"aiColors",pool.colors().ai());}
        if(colors||o.collectionLimit().enabled()||o.recycleEliminated()||o.protectReinforcements())put(p,"collectionMaximum",o.collectionLimit().maximum());
        if(colors||o.collectionLimit().enabled()||o.progression().ongoing()||o.sharedCopies()>0||r.lootSource().anteSource()!=null)put(p,"progression",o.progression().name());put(p,"name",preset.name());put(p,"sets",String.join(",",pool.sets()));
        if(mixed)for(String set:pool.sets())put(p,"expansion."+set,pool.expansionQuantities().get(set));
        put(p,"distribution",pool.distribution());put(p,"humanSet",pool.humanSet());put(p,"deckSize",pool.deckSize());
        put(p,"players",o.players());put(p,"format",t==null?"PRACTICE":t.format());
        put(p,"aiProfiles",String.join(",",o.aiProfiles()));
        if(t!=null){
            put(p,"lossLimit",t.lossLimit());put(p,"winLimit",t.winLimit());put(p,"rounds",t.rounds());put(p,"matchFormat",t.matchFormat());put(p,"fixedBracket",t.fixedBracket());
        }
        put(p,"reinforcement",r.reinforcement());put(p,"aiReinforcement",r.aiReinforcement());
        put(p,"everyLoss",r.recovery().everyLosses());put(p,"maxRecoveries",r.recovery().maxRecoveries());
        put(p,"reinforcementScope",r.scope());put(p,"preserveRewardSingleton",r.preserveSingleton());
        put(p,"victory",r.victory().enabled());put(p,"aiVictory",r.victory().aiEnabled());put(p,"everyWin",r.victory().everyWins());
        put(p,"drawPrize",r.victory().drawPrize());put(p,"lootSource",r.lootSource());
        put(p,"trading",trade.enabled());put(p,"randomCost",trade.randomCost());put(p,"colorCost",trade.colorCost());
        put(p,"tradeLimit",trade.limit());put(p,"tradeScope",trade.scope());put(p,"preserveTradeSingleton",trade.preserveSingleton());
        for(var rarity:Rarity.values()){
            String key=rarity.name();
            put(p,key+".quantity",pool.rules().get(rarity).quantity());put(p,key+".singleton",pool.rules().get(rarity).singleton());
            put(p,key+".reinforcement",r.reinforcementAmounts().get(rarity));put(p,key+".chance",r.lootChance().get(rarity));put(p,key+".loot",r.lootAmounts().get(rarity));
        }
        return p;
    }
    private void write(Preset preset) throws IOException {
        var bytes=new ByteArrayOutputStream();
        encode(preset).store(bytes,"L.U.T.E. setup preset");
        LuteLocalFiles.write(path(preset.id()),bytes.toByteArray());
    }
    private Preset read(String id) throws IOException {
        var p=new Properties();p.load(new ByteArrayInputStream(LuteLocalFiles.read(path(id),65536)));
        return decode(id,p);
    }
    static Preset decode(String id,Properties p) throws IOException {
        try{
            int version=integer(p,"version");
            if(version<1||version>25) throw new IllegalArgumentException(NeoText.get("lute.unsupportedPresetVersion"));
            var rollMode=LuteRewardConfig.AnteRollMode.CLASSIC;
            var limitPeriod=LuteTradeConfig.LimitPeriod.TOURNAMENT;
            if(version==25){version=integer(p,NeoText.get("lute.tradeperiodbaseversion"));if(version<1||version>24)throw new IllegalArgumentException(NeoText.get("lute.invalidTradePeriodPreset"));limitPeriod=LuteTradeConfig.LimitPeriod.valueOf(get(p,NeoText.get("lute.tradelimitperiod")));if(limitPeriod!=LuteTradeConfig.LimitPeriod.ROUND)throw new IllegalArgumentException(NeoText.get("lute.invalidRoundLimitPreset"));}
            boolean multiDowngrade=version==24;
            if(multiDowngrade){version=integer(p,NeoText.get("lute.downgradebaseversion"));if(version<18||version>23)throw new IllegalArgumentException(NeoText.get("lute.invalidDowngradeExchangePreset"));}
            if(version==23){version=integer(p,NeoText.get("lute.anterollbaseversion"));rollMode=LuteRewardConfig.AnteRollMode.valueOf(get(p,NeoText.get("lute.anterollmode")));if(version<4||version>22||rollMode==LuteRewardConfig.AnteRollMode.CLASSIC)throw new IllegalArgumentException(NeoText.get("lute.invalidExpandedAntePreset"));}
            boolean rivalTrades=version==22;
            if(rivalTrades){version=integer(p,NeoText.get("lute.rivaltradebaseversion"));if(version<3||version>21)throw new IllegalArgumentException(NeoText.get("lute.invalidRivalTradingPreset"));}
            var startingQuantities=new LinkedHashMap<String,Integer>();
            if(version>=20){boolean partial=version==21;version=integer(p,NeoText.get("lute.openingbaseversion"));if(version<13||version>19)throw new IllegalArgumentException(NeoText.get("lute.invalidOpeningExpansionPreset"));for(String code:get(p,NeoText.get("lute.startingsets")).split(",",-1)){int quantity=partial?integer(p,"opening."+code):-1;if(code.isBlank()||partial&&quantity<1||startingQuantities.put(code,quantity)!=null)throw new IllegalArgumentException(NeoText.get("lute.invalidStartingExpansion"));}}
            boolean winnerChooses=false,careerLimit=false;
            var reinforcementSets=new LinkedHashSet<String>();var reinforcementPacks=new LinkedHashMap<String,Integer>();
            if(version==19){
                version=integer(p,NeoText.get("lute.rewardbaseversion"));if(version<1||version>18)throw new IllegalArgumentException(NeoText.get("lute.invalidExtendedRewardPreset"));
                winnerChooses=bool(p,"winnerChoosesAnte");careerLimit=bool(p,"careerRecoveryLimit");
                if(!get(p,"reinforcementSets").isEmpty())reinforcementSets.addAll(List.of(get(p,"reinforcementSets").split(",")));
                if(!get(p,"reinforcementPackSets").isEmpty())for(String code:get(p,"reinforcementPackSets").split(","))reinforcementPacks.put(code,integer(p,"reinforcementPack."+code));
            }
            int upgrade=0,downgrade=0;
            var visibility=LuteTradeConfig.ReserveVisibility.HIDDEN;
            if(version==18){
                version=integer(p,NeoText.get("lute.tradebaseversion"));if(version<1||version>17)throw new IllegalArgumentException(NeoText.get("lute.invalidTradePreset"));
                upgrade=integer(p,NeoText.get("lute.upgradecost"));downgrade=integer(p,NeoText.get("lute.downgradecost"));if(downgrade>1&&!multiDowngrade)throw new IllegalArgumentException(NeoText.get("lute.legacyDowngradeCostIsUnsupportedInThis"));visibility=LuteTradeConfig.ReserveVisibility.valueOf(get(p,NeoText.get("lute.reservevisibility")));
            }
            boolean sealed=version==17;
            if(sealed){version=integer(p,NeoText.get("lute.sealedbaseversion"));if(version<1||version>16)throw new IllegalArgumentException(NeoText.get("lute.invalidSealedPreset"));}
            boolean choice=version==16;
            boolean extended=version==14;
            int qualifyingPlaces=0;
            if(version==15){version=integer(p,NeoText.get("lute.baseversion"));qualifyingPlaces=integer(p,NeoText.get("lute.qualifyingplaces"));if(version<2||version>13||qualifyingPlaces<2)throw new IllegalArgumentException(NeoText.get("lute.invalidIronmanPreset"));}
            int anteEscalationInterval=0;
            if(extended){
                version=integer(p,"baseVersion");anteEscalationInterval=integer(p,"anteEscalationInterval");
                if(version<10||version>13)throw new IllegalArgumentException(NeoText.get("lute.invalidExtendedBattleRoyalPreset"));
                // Version 14's original writer already stored a custom Ironman
                // cutoff, but the reader overlooked it when escalation was active.
                if(p.containsKey("qualifyingPlaces")){
                    qualifyingPlaces=integer(p,"qualifyingPlaces");
                    if(qualifyingPlaces<2||qualifyingPlaces>31)throw new IllegalArgumentException(NeoText.get("lute.invalidIronmanPreset"));
                }
            }
            if(choice){version=integer(p,NeoText.get("lute.baseversion"));anteEscalationInterval=integer(p,NeoText.get("lute.anteescalationinterval"));qualifyingPlaces=integer(p,NeoText.get("lute.qualifyingplaces"));if(version<4||version>13||qualifyingPlaces<0||qualifyingPlaces>31)throw new IllegalArgumentException(NeoText.get("lute.invalidAnteChoicePreset"));}
            var rules=new EnumMap<Rarity,LutePools.Rule>(Rarity.class);
            var pack=new EnumMap<Rarity,Integer>(Rarity.class);var chance=new EnumMap<Rarity,Integer>(Rarity.class);var loot=new EnumMap<Rarity,Integer>(Rarity.class);
            for(var rarity:Rarity.values()){
                String key=rarity.name();
                rules.put(rarity,new LutePools.Rule(integer(p,key+".quantity"),bool(p,key+".singleton")));
                pack.put(rarity,integer(p,key+".reinforcement"));chance.put(rarity,integer(p,key+".chance"));loot.put(rarity,integer(p,key+".loot"));
            }
            String human=get(p,"humanSet");
            var sets=List.of(get(p,"sets").split(",",-1));var quantities=new LinkedHashMap<String,Integer>();
            if(version>=12)for(String set:sets)quantities.put(set,integer(p,"expansion."+set));
            var boosters=new LinkedHashMap<String,Integer>();
            if(sealed)for(String set:sets)boosters.put(set,integer(p,"booster."+set));
            startingQuantities.replaceAll((code,nq)->nq<0?quantities.getOrDefault(code,0):nq);
            var pool=new LutePools.Settings(sets,LutePools.Distribution.valueOf(get(p,"distribution")),human.isEmpty()?null:human,rules,true,integer(p,"deckSize"),version>=8?new LuteColorPlan(integer(p,"humanColors"),integer(p,"aiColors"),version>=9&&bool(p,"lockAiColors")):LuteColorPlan.NONE,quantities,version>=13,boosters,startingQuantities);
            if(version<12&&pool.colors().expandedRivalOptions()!=(version==11))throw new IllegalArgumentException(NeoText.get("lute.invalidRivalColorOptionsPresetVersion"));
            int players=integer(p,"players");
            String format=get(p,"format");
            var t="PRACTICE".equals(format)?null:new LuteTournament.Settings(LuteTournament.Format.valueOf(format),players,integer(p,"lossLimit"),integer(p,"winLimit"),integer(p,"rounds"),LuteMatchSeries.Format.valueOf(get(p,"matchFormat")),bool(p,"fixedBracket"));
            if(extended&&(!LuteBattleRoyal.enabled(t)||anteEscalationInterval==0&&t.rounds()<=64)
                    ||!extended&&!choice&&LuteBattleRoyal.enabled(t)&&t.rounds()>64)throw new IllegalArgumentException(NeoText.get("lute.invalidExtendedBattleRoyalPreset"));
            if(version<=10&&LuteBattleRoyal.enabled(t)!=(version==10))throw new IllegalArgumentException(NeoText.get("lute.invalidBattleRoyalPresetVersion"));
            var rewards=new LuteRewardConfig(bool(p,"reinforcement"),bool(p,"aiReinforcement"),
                    new LuteRewardPolicy.Recovery(integer(p,"everyLoss"),integer(p,"maxRecoveries")),LuteRewardConfig.Scope.valueOf(get(p,"reinforcementScope")),bool(p,"preserveRewardSingleton"),pack,
                    new LuteRewardPolicy.Victory(bool(p,"victory"),bool(p,"aiVictory"),integer(p,"everyWin"),LuteRewardPolicy.DrawPrize.valueOf(get(p,"drawPrize"))),
                    LuteRewardConfig.LootSource.valueOf(get(p,"lootSource")),chance,loot,anteEscalationInterval,choice&&!winnerChooses,winnerChooses,reinforcementSets,reinforcementPacks,careerLimit,rollMode);
            var trade=new LuteTradeConfig(bool(p,"trading"),integer(p,"randomCost"),integer(p,"colorCost"),integer(p,"tradeLimit"),LuteRewardConfig.Scope.valueOf(get(p,"tradeScope")),bool(p,"preserveTradeSingleton"),upgrade,downgrade,visibility,rivalTrades,limitPeriod,p.containsKey("tradeStyleMask")?integer(p,"tradeStyleMask"):LuteTradeStyle.STRATEGIST.bit);
            var progression=version>=2?LuteSeries.Mode.valueOf(get(p,"progression")):LuteSeries.Mode.STANDALONE;
            if(progression==LuteSeries.Mode.IRONMAN&&qualifyingPlaces==0)qualifyingPlaces=1;
            return new Preset(id,LuteLocalFiles.name(get(p,"name")),new LuteEventOptions(pool,players,t,rewards,trade,List.of(get(p,"aiProfiles").split(",",-1)),
                    progression,version>=3?integer(p,"sharedCopies"):0,version>=5?new LuteCollectionLimit(integer(p,"collectionMaximum")):LuteCollectionLimit.UNLIMITED,version==6||version>=7&&bool(p,"recycleEliminated"),version==7||version>=8&&bool(p,"protectReinforcements"),qualifyingPlaces));
        }catch(RuntimeException e){throw new IOException(NeoText.get("lute.cannotLoadPreset")+e.getMessage(),e);}
    }
}
