package net.exmo.sixty_seconds.logic;

import com.google.gson.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** 事件定义只加载一次；稳定 ID、操作步骤和奖励均取模组自带数据。 */
public record OceanEventDefinition(int id,int minDay,int danger,int category,String scene,String weather,
                                   String reward,List<Step> steps) {
    public enum Operation { INSPECT, TRACE, SALVAGE, SORT, REPAIR, RESCUE, ESCORT, TRADE, NEGOTIATE,
        COMBAT, OBSERVE, NAVIGATE, DECODE, VALVE, SHUTDOWN, POWER, CHOOSE }
    public record Step(Operation operation,String text,String item,int count,int seconds) {}
    public static final int[] WEIGHTS={16,12,10,10,12,6,8,6,10,10};
    private static final class Loaded { static final List<OceanEventDefinition> ALL=load(); }
    public static List<OceanEventDefinition> all() { return Loaded.ALL; }
    public static OceanEventDefinition get(int id) { return all().get(Math.max(1,Math.min(100,id))-1); }
    public String key() { return String.format(java.util.Locale.ROOT,"e%03d",id); }
    public boolean pirate() { return category==4; }
    public boolean hasWeather() { return !weather.isEmpty(); }
    public boolean harmfulWeather() { return hasWeather() && !weather.equals("phosphor_fog"); }
    public static boolean eligible(OceanEventDefinition d,int day,boolean pve,boolean weatherAvailable,boolean major) {
        return day>=d.minDay && (day>3 || d.danger==0 && !d.harmfulWeather())
                && (pve || d.danger==0) && (!d.harmfulWeather() || weatherAvailable)
                && (!major || d.danger<2 && !d.harmfulWeather());
    }
    public static OceanEventDefinition choose(int day,boolean pve,boolean weather,boolean major,
                                             Set<Integer> recent,java.util.random.RandomGenerator random) {
        var groups=new ArrayList<List<OceanEventDefinition>>(); int sum=0;
        for(int c=0;c<10;c++) {
            int category=c;
            var pool=all().stream().filter(d->d.category==category && !recent.contains(d.id)
                    && eligible(d,day,pve,weather,major)).toList();
            groups.add(pool); if(!pool.isEmpty()) sum+=WEIGHTS[c];
        }
        if(sum==0) return null;
        int roll=random.nextInt(sum);
        for(int c=0;c<10;c++) if(!groups.get(c).isEmpty()) {
            if(roll<WEIGHTS[c]) { var pool=groups.get(c); return pool.get(random.nextInt(pool.size())); }
            roll-=WEIGHTS[c];
        }
        return null;
    }
    private static List<OceanEventDefinition> load() {
        try(var input=OceanEventDefinition.class.getResourceAsStream("/data/sixty_seconds/ocean_events/catalog.json")) {
            if(input==null) throw new IllegalStateException("Missing ocean event catalog");
            var result=new ArrayList<OceanEventDefinition>();
            for(var element:JsonParser.parseReader(new InputStreamReader(input,StandardCharsets.UTF_8)).getAsJsonArray()) {
                var obj=element.getAsJsonObject(); var steps=new ArrayList<Step>();
                for(var entry:obj.getAsJsonArray("steps")) {
                    var s=entry.getAsJsonObject();
                    steps.add(new Step(Operation.valueOf(s.get("operation").getAsString()),s.get("text").getAsString(),
                            s.has("item")?s.get("item").getAsString():"",s.has("count")?s.get("count").getAsInt():0,
                            s.has("seconds")?s.get("seconds").getAsInt():3));
                }
                var d=new OceanEventDefinition(obj.get("id").getAsInt(),obj.get("minDay").getAsInt(),
                        obj.get("danger").getAsInt(),obj.get("category").getAsInt(),obj.get("scene").getAsString(),
                        obj.get("weather").getAsString(),obj.get("reward").getAsString(),List.copyOf(steps));
                if(d.id!=result.size()+1 || d.category!=(d.id-1)/10 || d.steps.isEmpty() || d.steps.size()>8
                        || d.minDay<1 || d.danger<0 || d.danger>3) throw new IllegalStateException("Invalid event "+d.id);
                result.add(d);
            }
            if(result.size()!=100) throw new IllegalStateException("Expected 100 ocean events");
            return List.copyOf(result);
        } catch(IOException|RuntimeException ex) { throw new IllegalStateException("Invalid ocean event definitions",ex); }
    }
}
