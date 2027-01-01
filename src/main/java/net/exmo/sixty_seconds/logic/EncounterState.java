package net.exmo.sixty_seconds.logic;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Mob;
import net.minecraft.core.BlockPos;
import net.exmo.sixty_seconds.SixtySecondsDayCycle;
import net.exmo.sixty_seconds.SixtySeconds;
import net.exmo.sixty_seconds.SixtySecondsMod;
import net.exmo.sixty_seconds.SixtySecondsPhase;
import net.exmo.sixty_seconds.config.SixtySecondsConfigStore;
import net.exmo.sixty_seconds.entity.SixtySecondsMonsterEntity;
import net.exmo.sixty_seconds.state.SixtySecondsState;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;

/** 复用主对局快照，远征维度只读主局时钟。键含实际维度，卸载区块不会释放名额。 */
public final class EncounterState {
    public static final String ROUND = "60sRound", SLOT = "60sEncounter", DAY = "60sSpawnDay";
    private static final Map<ServerLevel, Rules> SETTINGS = new WeakHashMap<>();
    public record Rules(long tick, boolean pve, boolean ocean, int days, net.exmo.sixty_seconds.config.SixtySecondsConfig config) {}

    private EncounterState() {}

    public static void invalidate(ServerLevel level) { SETTINGS.remove(level); }

    public static Rules rules(ServerLevel level) {
        var source = source(level);
        long now = source.getGameTime();
        Rules rules = SETTINGS.get(source);
        if (rules == null || now < rules.tick || now - rules.tick >= 100) {
            var config = SixtySecondsConfigStore.current(source).orElse(null);
            rules = new Rules(now, config == null || config.pveEnabled, config != null && config.oceanCreaturesEnabled,
                    config == null ? 7 : config.totalDays, config);
            SETTINGS.put(source, rules);
        }
        return rules;
    }

    public static ServerLevel source(ServerLevel level) {
        if (level.dimension() == SixtySeconds.OCEAN_DIMENSION && !SixtySecondsMod.isActive(level)
                && SixtySecondsMod.isActive(level.getServer().overworld())) return level.getServer().overworld();
        return level;
    }

    public static SixtySecondsState.Data data(ServerLevel level) { return SixtySecondsState.get(source(level)); }

    public static boolean active(ServerLevel level) {
        return SixtySecondsMod.RUNNING && SixtySecondsMod.isActive(source(level));
    }

    public static boolean playing(ServerLevel level) {
        var game = data(level);
        return playing(active(level), game.phase, game.dayNumber);
    }

    static boolean playing(boolean active, SixtySecondsPhase phase, int day) {
        return active && phase == SixtySecondsPhase.DAY && day > 0;
    }

    public static CompoundTag book(ServerLevel level) { return data(level).encounters; }

    public static void mark(ServerLevel level, Entity mob) {
        mob.getPersistentData().putUUID(ROUND, book(level).getUUID(ROUND));
        mob.getPersistentData().putInt(DAY, data(level).dayNumber);
    }

    public static void own(ServerLevel level, Entity mob, String slot) {
        mark(level, mob);
        mob.getPersistentData().putString(SLOT, slot);
        book(level).putUUID(slot, mob.getUUID());
        book(level).putInt(slot+"/day",data(level).dayNumber);
    }

    /** Unloading retains ownership; confirmed death/discard releases only this entity's slot. */
    public static void releaseSlot(CompoundTag book,CompoundTag tag,UUID id) {
        String slot=tag.getString(SLOT);
        if(!slot.isEmpty() && book.hasUUID(slot) && id.equals(book.getUUID(slot))) {
            book.remove(slot);book.remove(slot+"/day");book.remove(slot+"/observedDay");
        }
    }

    public static boolean expiredLand(ServerLevel level, Entity mob) {
        var game = data(level);
        var tag = mob.getPersistentData();
        if (!active(level) || !current(mob, game.encounters)) return true;
        if (mob.getTags().contains(SixtySecondsDefenseSystem.ASSAULT_TAG)) {
            return !mob.getTags().contains(SixtySecondsDefenseSystem.ASSAULT_MANUAL_TAG)
                    && (!SixtySecondsDayCycle.isNight(game, level.getGameTime()) || tag.getInt(DAY) != game.dayNumber);
        }
        if (!rules(level).pve()) return true;
        if (tag.hasUUID("60sSummoner")) {
            var owner = level.getEntity(tag.getUUID("60sSummoner"));
            if (owner == null || !owner.isAlive()) return true;
        }
        if (mob instanceof net.exmo.sixty_seconds.entity.SixtySecondsBossEntity boss) {
            if (net.exmo.sixty_seconds.island.IslandEncounters.retired(level, boss)) return true;
            String region = SixtySecondsAreaBossSystem.regionKeyOf(boss);
            if (region != null && region.startsWith("island_")) return true;
            return tag.getString(SLOT).startsWith("night/") && game.dayNumber - tag.getInt(DAY) >= 2;
        }
        return false;
    }

    public static boolean current(Entity mob, CompoundTag book) {
        return current(mob.getPersistentData(), mob.getUUID(), book);
    }

    static boolean current(CompoundTag tag, UUID id, CompoundTag book) {
        if (tag.hasUUID(ROUND) && !tag.getUUID(ROUND).equals(book.getUUID(ROUND))) return false;
        String slot = tag.getString(SLOT);
        return slot.isEmpty() || (book.hasUUID(slot) && id.equals(book.getUUID(slot)));
    }

    public static CompoundTag fresh() {
        CompoundTag tag = new CompoundTag();
        tag.putUUID(ROUND, UUID.randomUUID());
        return tag;
    }

    private static final String POST = "60sPatrolPost", RANGE = "60sPatrolRange";

    /** 只给建筑守卫设置驻地。原版的活动范围不会随实体存档保留。 */
    public static void station(Mob mob, BlockPos at, int radius) {
        var tag = mob.getPersistentData();
        tag.putLong(POST, at.asLong());
        tag.putInt(RANGE, radius);
        mob.restrictTo(at, radius);
    }

    static boolean inside(BlockPos center, int radius, BlockPos pos) {
        return center.distSqr(pos) <= (double) radius * radius;
    }

    public static boolean inPatrol(Mob mob, BlockPos pos) {
        var tag = mob.getPersistentData();
        return !tag.contains(POST) || inside(BlockPos.of(tag.getLong(POST)), tag.getInt(RANGE), pos);
    }

    /** 每秒检查一次。脱离驻地时停止追杀，陆地回程最多三秒寻路一次，水中沿用直游。 */
    public static boolean patrol(Mob mob, boolean water) {
        var tag = mob.getPersistentData();
        if (!tag.contains(POST)) return true;
        BlockPos home = BlockPos.of(tag.getLong(POST));
        int range = tag.getInt(RANGE);
        if (!mob.hasRestriction()) mob.restrictTo(home, range);
        var target = mob.getTarget();
        if (target != null && !inside(home, range, target.blockPosition())) {
            mob.setTarget(null);
            mob.getNavigation().stop();
        }
        if (inside(home, range, mob.blockPosition())) return true;
        mob.setTarget(null);
        if (mob.level().hasChunkAt(home)) {
            if (water) mob.getMoveControl().setWantedPosition(home.getX() + 0.5, home.getY(), home.getZ() + 0.5, 1);
            else if (mob.getNavigation().isDone() && (mob.tickCount + mob.getId()) % 60 == 0) {
                if (mob.level() instanceof ServerLevel level && level.dimension() == SixtySeconds.OCEAN_DIMENSION)
                    net.exmo.sixty_seconds.island.SixtySecondsIslands.recordPatrolPath(level);
                mob.getNavigation().moveTo(home.getX() + 0.5, home.getY(), home.getZ() + 0.5, 1);
            }
        }
        return false;
    }

    public static void warnNearby(ServerLevel level, Mob mob, String key, int radius) {
        var message = Component.translatable("message.sixty_seconds.encounter." + key, mob.getDisplayName())
                .withStyle(ChatFormatting.GOLD);
        for (var player : level.players()) if (player.distanceToSqr(mob) <= radius * radius
                && SixtySecondsMonsterEntity.isValidPrey(player)) player.displayClientMessage(message, true);
    }

    /** 跳过无效近邻，避免旁观者或倒地者遮掉可攻击目标。 */
    public static ServerPlayer nearest(Entity mob, double radius) {
        return nearest(mob, radius, false);
    }

    public static ServerPlayer nearest(Entity mob, double radius, boolean visible) {
        double best = radius * radius;
        ServerPlayer target = null;
        if (mob.level() instanceof ServerLevel level) for (ServerPlayer p : level.players()) {
            double distance = mob.distanceToSqr(p);
            if (distance < best && SixtySecondsMonsterEntity.isValidPrey(p)
                    && (!visible || mob instanceof Mob guard && inPatrol(guard, p.blockPosition()) && guard.hasLineOfSight(p))) {
                best = distance;
                target = p;
            }
        }
        return target;
    }
}
