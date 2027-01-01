package net.exmo.sixty_seconds.logic;

/** 每个游戏 tick 的固定工作量预算，拒绝的 AI 工作由调用方延后重试。 */
public final class TickWorkBudget {
    public enum Work {
        PATH(8), CAST_START(4), CAST_RELEASE(4), SUMMON(2), PROJECTILE(16), PARTICLE_PACKET(12), WEATHER_PULL(24), WEATHER_PULSE(24);
        public final int limit;
        Work(int limit) { this.limit = limit; }
    }

    private long tick = Long.MIN_VALUE;
    private final int[] used = new int[Work.values().length];
    private final long[] deferred = new long[Work.values().length];

    public boolean take(long now, Work work) {
        if (now != tick) {
            tick = now;
            java.util.Arrays.fill(used, 0);
        }
        int id = work.ordinal();
        if (used[id] >= work.limit) { deferred[id]++; return false; }
        used[id]++;
        return true;
    }

    public long deferred(Work work) { return deferred[work.ordinal()]; }
}
