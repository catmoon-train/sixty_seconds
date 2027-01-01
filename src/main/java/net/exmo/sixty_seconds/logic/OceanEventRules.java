package net.exmo.sixty_seconds.logic;

import net.minecraft.nbt.CompoundTag;

/** 无世界访问的配额与波次策略，供调度、续档及大样本回归共用。 */
public final class OceanEventRules {
    public static final int DAY_TICKS=11400, GAP=6000, MAX_DURATION=4800;
    private OceanEventRules() {}
    public static int dailyCap(int day) { return day<8?1:2; }
    public static double dailyChance(int day) { return day<=3?.45:day<8?.60:day<15?.70:.75; }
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
    }
    public static boolean recent(CompoundTag team,int day,int event) {
        return team.contains("last"+event) && day-team.getInt("last"+event)<=2;
    }
    public static void plan(CompoundTag team,int day,java.util.random.RandomGenerator random) {
        if(team.getInt("plannedDay")==day) return;
        team.putInt("plannedDay",day);
        boolean due=random.nextDouble()<dailyChance(day);
        team.putInt("window",due?1600+random.nextInt(4200):-1);
        team.putBoolean("second",day>=8 && due && random.nextDouble()<.25);
    }
    public static boolean scheduled(CompoundTag team,int elapsed) {
        return team.getInt("window")>=0 && elapsed>=team.getInt("window")
                && (team.getInt("used")==0 || team.getBoolean("second"));
    }
}
