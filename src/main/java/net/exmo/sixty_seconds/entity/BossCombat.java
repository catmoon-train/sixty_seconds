package net.exmo.sixty_seconds.entity;

import net.exmo.sixty_seconds.logic.AiWorkBudget;
import net.exmo.sixty_seconds.logic.TickWorkBudget.Work;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.network.syncher.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.Vec3;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import org.joml.Vector3f;

/** Boss 招式的前摇、锁定方向、结算和恢复。服务器只同步阶段变化，预警粒子由客户端生成。 */
public final class BossCombat {
    public record Sync(EntityDataAccessor<Integer> move, EntityDataAccessor<Integer> start, EntityDataAccessor<Integer> end,
                       EntityDataAccessor<BlockPos> base, EntityDataAccessor<Vector3f> origin,
                       EntityDataAccessor<Vector3f> aim, EntityDataAccessor<CompoundTag> marks) {
        public static Sync create(Class<? extends Entity> type) {
            return new Sync(SynchedEntityData.defineId(type, EntityDataSerializers.INT),
                    SynchedEntityData.defineId(type, EntityDataSerializers.INT),
                    SynchedEntityData.defineId(type, EntityDataSerializers.INT),
                    SynchedEntityData.defineId(type, EntityDataSerializers.BLOCK_POS),
                    SynchedEntityData.defineId(type, EntityDataSerializers.VECTOR3),
                    SynchedEntityData.defineId(type, EntityDataSerializers.VECTOR3),
                    SynchedEntityData.defineId(type, EntityDataSerializers.COMPOUND_TAG));
        }
        public void define(SynchedEntityData.Builder builder) {
            builder.define(move, 0);
            builder.define(start, 0);
            builder.define(end, 0);
            builder.define(base, BlockPos.ZERO);
            builder.define(origin, new Vector3f());
            builder.define(aim, new Vector3f());
            builder.define(marks, new CompoundTag());
        }
    }

    private final Mob owner;
    private final Sync sync;
    private Runnable pending;
    private final java.util.ArrayDeque<net.minecraft.world.entity.projectile.Projectile> projectiles = new java.util.ArrayDeque<>();
    private LivingEntity victim;
    private long releaseAt, recoverUntil, deadline;
    private boolean releasing, channeling;
    private BossMove releasingMove;
    private Vec3 aim = Vec3.ZERO, origin = Vec3.ZERO;

    public BossCombat(Mob owner, Sync sync) { this.owner = owner; this.sync = sync; }
    public boolean busy() { return channeling || pending != null || owner.level().getGameTime() < recoverUntil; }
    public boolean windingUp() { return owner.getEntityData().get(sync.move) > 0; }
    public BossMove move() { return BossMove.fromId(owner.getEntityData().get(sync.move)); }
    public Vec3 aim() { return aim; }
    public Vec3 origin() { return origin; }
    public void launch(net.minecraft.world.entity.projectile.Projectile projectile) {
        if (projectiles.size() < 24) projectiles.addLast(projectile);
    }
    private void tickProjectiles(ServerLevel level) {
        if (!owner.isAlive() || !valid(owner.getTarget())) { projectiles.clear(); return; }
        for (int i = 0; i < 4 && !projectiles.isEmpty(); i++) {
            if (!AiWorkBudget.take(level, Work.PROJECTILE)) return;
            var projectile = projectiles.removeFirst();
            if (level.hasChunkAt(projectile.blockPosition())) level.addFreshEntity(projectile);
        }
    }
    public boolean atLockedAim(LivingEntity target, double radius) {
        return valid(target) && target.position().distanceToSqr(aim) <= radius * radius;
    }
    public Vec3 direction() {
        Vec3 delta = aim.subtract(origin).multiply(1, 0, 1);
        if (delta.lengthSqr() < .01) return new Vec3(0, 0, 1);
        return delta.normalize();
    }
    public float progress() {
        BossMove move = move();
        if (move == null) return 0;
        int end = owner.getEntityData().get(sync.end);
        int left = end - (int) owner.level().getGameTime();
        int duration = Math.max(1, end - owner.getEntityData().get(sync.start));
        return net.minecraft.util.Mth.clamp(1 - (float) left / duration, 0, 1);
    }

    /** 招式方法首次调用时排入前摇，到点时由控制器再次调用原方法并执行技能体。 */
    public boolean prepare(BossMove move, LivingEntity target, Runnable release) {
        if (releasing) return move != releasingMove;
        if (!(owner.level() instanceof ServerLevel level) || busy()) return true;
        if (!valid(target) || !AiWorkBudget.take(level, Work.CAST_START)) return true;
        victim = target;
        pending = release;
        origin = owner.position();
        aim = target.position();
        releaseAt = level.getGameTime() + move.kind.windup;
        deadline = releaseAt + 20;
        syncPositions();
        owner.getEntityData().set(sync.marks, new CompoundTag());
        owner.getEntityData().set(sync.move, move.ordinal() + 1);
        owner.getEntityData().set(sync.start, (int) level.getGameTime());
        owner.getEntityData().set(sync.end, (int) releaseAt);
        owner.getNavigation().stop();
        owner.playSound(SoundEvents.NOTE_BLOCK_BELL.value(), .7F, move.kind == BossMove.Kind.NOVA ? .6F : 1.1F);
        return true;
    }

    private void syncPositions() {
        BlockPos base = BlockPos.containing(origin);
        Vec3 offset = Vec3.atLowerCornerOf(base);
        owner.getEntityData().set(sync.base, base);
        owner.getEntityData().set(sync.origin, origin.subtract(offset).toVector3f());
        owner.getEntityData().set(sync.aim, aim.subtract(offset).toVector3f());
    }

    public void showChannel(BossMove move, int ticks, java.util.List<Vec3> marks) {
        channeling = true;
        origin = owner.position();
        aim = marks.isEmpty() ? origin : marks.getFirst();
        syncPositions();
        CompoundTag tag = new CompoundTag();
        ListTag list = new ListTag();
        for (Vec3 mark : marks.stream().limit(16).toList()) {
            CompoundTag point = new CompoundTag();
            point.putDouble("x", mark.x); point.putDouble("y", mark.y); point.putDouble("z", mark.z);
            list.add(point);
        }
        tag.put("points", list);
        owner.getEntityData().set(sync.marks, tag);
        owner.getEntityData().set(sync.move, move.ordinal() + 1);
        owner.getEntityData().set(sync.start, (int) owner.level().getGameTime());
        owner.getEntityData().set(sync.end, (int) (owner.level().getGameTime() + ticks));
    }

    public void endChannel() {
        channeling = false;
        recoverUntil = owner.level().getGameTime() + 20;
        owner.getEntityData().set(sync.move, -Math.abs(owner.getEntityData().get(sync.move)));
        owner.getEntityData().set(sync.start, (int) owner.level().getGameTime());
        owner.getEntityData().set(sync.end, (int) recoverUntil);
    }

    private boolean valid(LivingEntity target) {
        return owner.isAlive() && target != null && target.isAlive() && target.level() == owner.level()
                && owner.canAttack(target) && owner.distanceToSqr(target) <= 64 * 64
                && owner.level().hasChunkAt(target.blockPosition());
    }

    /** 返回 true 表示当前 tick 由前摇或恢复独占，调用方应停止选择其它主动技能。 */
    public boolean tick() {
        if (owner.level().isClientSide()) { clientTelegraph(); return false; }
        if (owner.level() instanceof ServerLevel level) tickProjectiles(level);
        if (channeling) return true;
        long now = owner.level().getGameTime();
        if (pending == null) {
            if (now < recoverUntil) return true;
            if (owner.getEntityData().get(sync.move) != 0) owner.getEntityData().set(sync.move, 0);
            return false;
        }
        if (!valid(victim) || now > deadline || owner.position().distanceToSqr(origin) > 4) { cancel(); return true; }
        owner.getNavigation().stop();
        owner.getMoveControl().setWantedPosition(owner.getX(), owner.getY(), owner.getZ(), 0);
        owner.getLookControl().setLookAt(aim.x, aim.y + victim.getBbHeight() * .5, aim.z);
        owner.setDeltaMovement(owner.getDeltaMovement().multiply(.25, 1, .25));
        if (now < releaseAt) return true;
        if (!(owner.level() instanceof ServerLevel level) || !AiWorkBudget.take(level, Work.CAST_RELEASE)) return true;
        if (!owner.getSensing().hasLineOfSight(victim)) { cancel(); return true; }
        Runnable action = pending;
        pending = null;
        channeling = false;
        BossMove move = move();
        boolean phaseTwo = owner.getHealth() <= owner.getMaxHealth() * .4F;
        recoverUntil = now + Math.max(10, move.kind.recovery - (phaseTwo ? 4 : 0));
        owner.getEntityData().set(sync.move, -owner.getEntityData().get(sync.move));
        owner.getEntityData().set(sync.start, (int) now);
        owner.getEntityData().set(sync.end, (int) recoverUntil);
        releasing = true;
        releasingMove = move;
        try { action.run(); }
        finally { releasing = false; releasingMove = null; victim = null; }
        return true;
    }

    public void cancel() {
        channeling = false;
        pending = null;
        victim = null;
        recoverUntil = owner.level().getGameTime() + 10;
        owner.getEntityData().set(sync.move, 0);
    }

    /** 环形、走廊和锁定落点共用少量客户端粒子，不发送逐点网络包。 */
    private void clientTelegraph() {
        if (!owner.isAlive() || !windingUp() || (owner.tickCount + owner.getId()) % 4 != 0) return;
        BossMove move = move();
        if (move == null || owner.level().getNearestPlayer(owner, 56) == null) return;
        var data = owner.getEntityData();
        Vec3 base = Vec3.atLowerCornerOf(data.get(sync.base));
        Vec3 center = base.add(new Vec3(data.get(sync.origin))), end = base.add(new Vec3(data.get(sync.aim)));
        Vec3 dir = end.subtract(center).multiply(1, 0, 1).normalize();
        if (dir.lengthSqr() < .01) dir = new Vec3(0, 0, 1);
        Vec3 side = new Vec3(-dir.z, 0, dir.x);
        Vector3f color = switch (move.kind) {
            case BREATH, SUMMON -> new Vector3f(.45F, .95F, .2F);
            case BLINK, MARK, NOVA, DRAIN -> new Vector3f(.8F, .25F, .95F);
            default -> new Vector3f(1, .55F, .14F);
        };
        var particle = new DustParticleOptions(color, 1.4F);
        ListTag points = data.get(sync.marks).getList("points", Tag.TAG_COMPOUND);
        if (!points.isEmpty()) {
            for (int n = 0; n < Math.min(16, points.size()); n++) {
                CompoundTag point = points.getCompound(n);
                for (int j = 0; j < 4; j++) {
                    double a = j * Math.PI / 2 + owner.tickCount * .25;
                    owner.level().addParticle(particle, point.getDouble("x") + Math.cos(a) * move.radius,
                            point.getDouble("y") + .2, point.getDouble("z") + Math.sin(a) * move.radius, 0, .015, 0);
                }
            }
            return;
        }
        boolean line = move.shape == BossMove.Shape.LINE;
        if (move.shape == BossMove.Shape.TARGET_CIRCLE) center = end;
        for (int i = 0; i < 16; i++) {
            Vec3 point;
            if (line) {
                double length = move.radius * (i / 2 + 1) / 8;
                double width = move.halfWidth();
                point = center.add(dir.scale(length)).add(side.scale((i % 2 == 0 ? 1 : -1) * width));
            } else if (move.shape == BossMove.Shape.CONE) {
                double angle = Math.atan2(dir.z, dir.x) + (i / 15.0 * 2 - 1) * Math.acos(.35);
                point = center.add(Math.cos(angle) * move.radius, .15, Math.sin(angle) * move.radius);
            } else {
                double inner = move == BossMove.SEA_MAELSTROM ? 14 : move == BossMove.SEA_SUNKEN_MAELSTROM ? 16 : 0;
                double radius = inner > 0 && i % 2 == 0 ? inner : move.radius;
                double angle = inner > 0 ? i / 2 * Math.PI / 4 : i * Math.PI / 8;
                point = center.add(Math.cos(angle) * radius, .15, Math.sin(angle) * radius);
            }
            owner.level().addParticle(particle, point.x, point.y + .12, point.z, 0, .005, 0);
        }
    }

    /** 只给技能命中/阶段切换发送少量粒子包，维度预算阻止同屏 Boss 产生包风暴。 */
    public static void particles(Mob owner, ParticleOptions particle, double x, double y, double z, int count) {
        if (owner.level() instanceof ServerLevel level && AiWorkBudget.take(level, Work.PARTICLE_PACKET)) {
            level.sendParticles(particle, x, y, z, Math.min(12, Math.max(1, count)), .4, .5, .4, .025);
        }
    }
}

