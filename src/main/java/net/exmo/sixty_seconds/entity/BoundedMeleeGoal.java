package net.exmo.sixty_seconds.entity;

import net.exmo.sixty_seconds.logic.AiWorkBudget;
import net.exmo.sixty_seconds.logic.TickWorkBudget.Work;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.Goal;
import java.util.EnumSet;

/** 攻击计时与导航重算分离，受阻时退避，避免尸潮同时重复计算路径。 */
final class BoundedMeleeGoal extends Goal {
    private final SixtySecondsMonsterEntity mob;
    private long nextPath, nextAttack;
    private int failures;
    private double targetX = Double.NaN, targetZ;

    BoundedMeleeGoal(SixtySecondsMonsterEntity mob) {
        this.mob = mob;
        setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
    }

    @Override public boolean canUse() {
        LivingEntity target = mob.getTarget();
        return target != null && target.isAlive() && target.level() == mob.level() && mob.canAttack(target)
                && mob.distanceToSqr(target) <= 48 * 48;
    }
    @Override public boolean canContinueToUse() { return canUse(); }
    @Override public boolean requiresUpdateEveryTick() { return true; }
    @Override public void start() { mob.setAggressive(true); }
    @Override public void stop() { mob.setAggressive(false); mob.getNavigation().stop(); }

    @Override public void tick() {
        LivingEntity target = mob.getTarget();
        if (target == null || !(mob.level() instanceof ServerLevel level)) return;
        if (mob instanceof BossActor boss && boss.bossCombat().busy()) {
            mob.getNavigation().stop();
            return;
        }
        long now = level.getGameTime();
        mob.getLookControl().setLookAt(target, 30, 30);
        double reach = mob.getBbWidth() * .5 + target.getBbWidth() * .5 + .8;
        if (mob.distanceToSqr(target) <= reach * reach) {
            mob.getNavigation().stop();
            if (now >= nextAttack && mob.getSensing().hasLineOfSight(target)) {
                nextAttack = now + 20;
                mob.doHurtTarget(target);
            }
            return;
        }
        if (now < nextPath || !level.hasChunkAt(target.blockPosition())) return;
        double dx = target.getX() - targetX, dz = target.getZ() - targetZ;
        if (!mob.getNavigation().isDone() && Double.isFinite(dx) && dx*dx + dz*dz < 4) return;
        if (!AiWorkBudget.take(level, Work.PATH)) { nextPath = now + 3 + mob.getId() % 7; return; }
        mob.getNavigation().setMaxVisitedNodesMultiplier(.5F);
        boolean found = mob.getNavigation().moveTo(target, 1.0);
        failures = found ? 0 : Math.min(4, failures + 1);
        nextPath = now + (found ? 16 : 20 + failures * 20) + mob.getId() % 5;
        targetX = target.getX();
        targetZ = target.getZ();
    }
}
