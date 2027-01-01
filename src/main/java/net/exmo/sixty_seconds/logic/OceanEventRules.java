package net.exmo.sixty_seconds.logic;

import net.minecraft.nbt.CompoundTag;

/** 无世界访问的配额与波次策略，供调度、续档及大样本回归共用。 */
public final class OceanEventRules {
    public static final int DAY_TICKS=net.exmo.sixty_seconds.SixtySecondsDayCycle.DAY_TOTAL_TICKS, GAP=6000, MAX_DURATION=4800;
    private OceanEventRules() {}
    /** Independent, stable streams; saved daily decisions are never rolled again. */
    public static java.util.Random dailyRandom(java.util.UUID round,String team,int day,boolean regionalWeather) {
        long seed=round.getLeastSignificantBits()^Long.rotateLeft(round.getMostSignificantBits(),23)
                ^(long)team.hashCode()*0x9E3779B97F4A7C15L^(long)day*6364136223846793005L
                ^(regionalWeather?0x524547494F4E414CL:0x5345414556454E54L);
        seed=(seed^(seed>>>30))*0xBF58476D1CE4E5B9L;
        seed=(seed^(seed>>>27))*0x94D049BB133111EBL;
        return new java.util.Random(seed^(seed>>>31));
    }
    public static int dailyCap(int day) { return day<=3?1:2; }
    public static double dailyChance(int day) { return day<=3?.60:day<8?.75:day<15?.80:.85; }
    public static int waves(int day) { return day<=3?1:day<8?2:day<15?3:4; }
    public static int totalCap(int day) { return day<=3?2:day<8?6:day<15?10:16; }
    public static int aliveCap(int day) { return day<=3?2:day<8?4:day<15?6:8; }
    public static boolean cooldown(CompoundTag team,long now) {
        return !team.contains("end") || now>=team.getLong("end") && now-team.getLong("end")>=GAP;
    }
    public static boolean quota(CompoundTag team,int day) {
        return team.getInt("day")!=day || team.getInt("used")<dailyCap(day);
    }
    public static void consume(CompoundTag team,int day,int event,long now) {
        int used=team.getInt("day")==day?team.getInt("used"):0;
        team.putInt("day",day); team.putInt("used",used+1); team.putLong("start",now);
        team.putInt("last"+event,day);
        team.putInt("lastEncounterDay",day);
    }
    public static boolean recent(CompoundTag team,int day,int event) {
        return team.contains("last"+event) && day-team.getInt("last"+event)<=2;
    }
    public static void plan(CompoundTag team,int day,java.util.random.RandomGenerator random) {
        if(team.getInt("plannedDay")==day) return;
        team.putInt("plannedDay",day);
        boolean due=random.nextDouble()<dailyChance(day) || day-team.getInt("lastEncounterDay")>=2;
        team.putInt("window",due?1600+random.nextInt(4200):-1);
        team.putBoolean("second",day>=4 && due && random.nextDouble()<.35);
    }
    public static boolean scheduled(CompoundTag team,int elapsed) {
        return team.getInt("window")>=0 && elapsed>=team.getInt("window")
                && (team.getInt("used")==0 || team.getBoolean("second"));
    }
}
