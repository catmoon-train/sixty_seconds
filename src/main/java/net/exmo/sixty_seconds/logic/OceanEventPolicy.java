package net.exmo.sixty_seconds.logic;

import net.minecraft.nbt.CompoundTag;
import java.util.*;
import java.util.random.RandomGenerator;

/** Candidate policy is shared by runtime selection, diagnostics and simulation. */
public final class OceanEventPolicy {
    private OceanEventPolicy() {}
    public record Context(int day, boolean pve, boolean weather, boolean major, boolean ocean,
                          int participants, int equipment, int depth, int islandTheme,int totalDays) {
        public Context(int day,boolean pve,boolean weather,boolean major,boolean ocean,int participants,int equipment,int depth,int islandTheme) {
            this(day,pve,weather,major,ocean,participants,equipment,depth,islandTheme,0);
        }
    }
    public static int effectiveMinDay(int minimum,int totalDays) {
        if(totalDays<=0 || totalDays>=15 || minimum<=3) return minimum;
        return Math.max(4,Math.min(minimum,1+(int)Math.ceil((minimum-1)*Math.max(1,totalDays-1)/14.0)));
    }

    public static String rejection(OceanEventDefinition d, Context c, CompoundTag team) {
        if (effectiveMinDay(d.minDay(),c.totalDays()) > c.day()) return "min_day";
        if (c.day() <= 3 && (d.danger() > 0 || d.harmfulWeather())) return "early_protection";
        if (!c.pve() && (d.danger() > 0 || d.steps().stream().anyMatch(s->s.operation()==OceanEventDefinition.Operation.COMBAT))) return "pve_disabled";
        if (d.harmfulWeather() && !c.weather()) return "weather_quota";
        if (c.major() && (d.danger() >= 2 || d.harmfulWeather())) return "nearby_threat";
        if (!c.ocean() && (d.danger() >= 2 || d.hasWeather())) return "expedition_pool";
        if (OceanEventRules.recent(team, c.day(), d.id())) return "recent_type";
        if (d.danger() >= 2 && team.contains("majorDay") && c.day() - team.getInt("majorDay") <= 2) return "major_cooldown";
        if (d.danger() >= 2 && c.equipment() < 2 && c.participants() < 2) return "equipment";
        if (Set.of(2,8,18,34,67,70,78,100).contains(d.id()) && c.depth() < 8) return "water_depth";
        if (d.id() == 29 && (team.getInt("rescues") == 0 || team.getInt("repaid") >= team.getInt("rescues"))) return "no_rescue_debt";
        return "";
    }

    public static int weight(OceanEventDefinition d, Context c, CompoundTag team) {
        int last = team.getInt("categoryDay" + d.category());
        int pity = Math.min(3, Math.max(0, c.day() - last) / 3);
        int seen=team.contains("last"+d.id())?0:5;
        return 10 + pity * 3 + seen;
    }

    static int categoryWeight(int category,Context c,CompoundTag team) {
        int absent=Math.min(3,Math.max(0,c.day()-team.getInt("categoryDay"+category))/3);
        int theme=c.islandTheme()==category?2:1;
        int related=OceanVoyageProgress.relevance(team.getCompound("voyage"),"category/"+category,c.day());
        return OceanEventDefinition.WEIGHTS[category]*(10+absent*3+related*2)*theme;
    }

    public static OceanEventDefinition choose(Context c, CompoundTag team, RandomGenerator random) {
        var groups = new ArrayList<List<OceanEventDefinition>>();
        boolean rareWindow = random.nextDouble() < Math.min(.15,.05+Math.max(0,c.day()-team.getInt("rareDay")-3)*.02);
        int sum = 0;int[] groupWeights=new int[10];
        for (int category = 0; category < 10; category++) {
            var pool = new ArrayList<OceanEventDefinition>();
            for (var d : OceanEventDefinition.all()) if (d.category() == category
                    && rejection(d, c, team).isEmpty() && (d.danger() < 3 || rareWindow)) pool.add(d);
            groups.add(pool);
            groupWeights[category]=categoryWeight(category,c,team);
            if (!pool.isEmpty()) sum += groupWeights[category];
        }
        if (sum == 0) return null;
        int group = random.nextInt(sum);
        for (int i = 0; i < groups.size(); i++) if (!groups.get(i).isEmpty()) {
            if (group >= groupWeights[i]) { group -= groupWeights[i]; continue; }
            var pool = groups.get(i);
            int total = pool.stream().mapToInt(d -> weight(d, c, team)).sum(), roll = random.nextInt(total);
            for (var d : pool) { roll -= weight(d, c, team); if (roll < 0) return d; }
        }
        return null;
    }

    public static int crewCap(Context c) { return crewCap(c.day(),c.participants()); }
    static int crewCap(int day,int participants) {return Math.min(OceanEventRules.aliveCap(day),2+Math.max(0,participants-1));}
    public static void consume(CompoundTag team, int day, OceanEventDefinition d, long now) {
        OceanEventRules.consume(team, day, d.id(), now);
        team.putInt("categoryDay" + d.category(), day);
        if (d.danger() >= 2) team.putInt("majorDay", day);
        if (d.danger() >= 3) team.putInt("rareDay",day);
        if (d.harmfulWeather()) team.putInt("weatherDay", day);
    }
}
