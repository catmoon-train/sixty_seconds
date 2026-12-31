package net.exmo.sixty_seconds.logic;

import net.minecraft.server.level.ServerLevel;
import java.util.Map;
import java.util.WeakHashMap;

/** 仅由服务器线程访问，各维度独立记账。 */
public final class AiWorkBudget {
    private static final Map<ServerLevel, TickWorkBudget> LEVELS = new WeakHashMap<>();
    private static final Map<net.minecraft.world.entity.Mob, PathRetry> PATHS = new WeakHashMap<>();
    private static final class PathRetry {
        long next;
        int failures;
        net.minecraft.core.BlockPos target;
    }
    private AiWorkBudget() {}

    public static boolean take(ServerLevel level, TickWorkBudget.Work work) {
        return get(level).take(level.getGameTime(), work);
    }

    public static TickWorkBudget get(ServerLevel level) {
        return LEVELS.computeIfAbsent(level, ignored -> new TickWorkBudget());
    }

    public static void navigate(ServerLevel level, net.minecraft.world.entity.Mob mob,
                                net.minecraft.world.phys.Vec3 target, double speed) {
        if (!mob.isAlive() || mob.level() != level
                || mob instanceof net.exmo.sixty_seconds.entity.BossActor boss && boss.blocksMovement()) return;
        var pos = net.minecraft.core.BlockPos.containing(target);
        if (!level.hasChunkAt(pos)) return;
        PathRetry retry = PATHS.computeIfAbsent(mob, key -> new PathRetry());
        long now = level.getGameTime();
        if (now < retry.next) return;
        if (!mob.getNavigation().isDone() && pos.equals(retry.target)) return;
        if (!take(level, TickWorkBudget.Work.PATH)) { retry.next = now + 3 + mob.getId() % 7; return; }
        mob.getNavigation().setMaxVisitedNodesMultiplier(.5F);
        boolean found = mob.getNavigation().moveTo(target.x, target.y, target.z, speed);
        retry.failures = found ? 0 : Math.min(4, retry.failures + 1);
        retry.target = pos;
        retry.next = now + (found ? 20 : 20L << retry.failures) + mob.getId() % 7;
    }
}
