package net.exmo.sixty_seconds.logic;

import net.exmo.sixty_seconds.SixtySeconds;
import net.exmo.sixty_seconds.Sixty_seconds;
import net.exmo.sixty_seconds.entity.OceanCreatureEntity;
import net.exmo.sixty_seconds.entity.OceanSeaMonsterEntity;
import net.exmo.sixty_seconds.entity.OceanSharkEntity;
import net.exmo.sixty_seconds.entity.OceanTitanEntity;
import net.exmo.sixty_seconds.entity.SixtySecondsMonsterEntity;
import net.exmo.sixty_seconds.island.IslandEncounters;
import net.exmo.sixty_seconds.island.OceanGeneration;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;

import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;

/** 只记录已加载海洋实体的 UUID，不持有 ServerLevel 或强载区块。 */
public final class OceanPopulation {
    private static final Map<ServerLevel, Set<UUID>> LOADED = new WeakHashMap<>();
    private static final String OWNER = "60sSummoner";
    private OceanPopulation() {}

    public static void joined(ServerLevel level, Entity mob) {
        if (mob instanceof OceanCreatureEntity) LOADED.computeIfAbsent(level, k -> new HashSet<>()).add(mob.getUUID());
    }

    public static void left(ServerLevel level, Entity mob) {
        var ids = LOADED.get(level);
        if (ids != null && mob instanceof OceanCreatureEntity) ids.remove(mob.getUUID());
    }

    /** 换日、关停时连同已加载但未参与模拟的实体一起回收，卸载实体在下次激活时验证。 */
    public static void sweep(ServerLevel level) {
        var ids = LOADED.get(level);
        if (ids == null || ids.isEmpty()) return;
        for (var id : Set.copyOf(ids)) {
            if (level.getEntity(id) instanceof OceanCreatureEntity mob && expired(level, mob)) mob.discard();
        }
    }

    static int count(ServerLevel level, Class<?> type, boolean deep) {
        int count = 0;
        for (var id : LOADED.getOrDefault(level, Set.of())) {
            var mob = level.getEntity(id);
            if (type.isInstance(mob) && mob.isAlive() && (!deep || mob instanceof OceanSeaMonsterEntity sea && sea.isSeafloorBoss())) count++;
        }
        return count;
    }

    public static boolean expired(ServerLevel level, OceanCreatureEntity mob) {
        if (mob.getTags().contains(SixtySecondsMonsterEntity.ADMIN_SPAWN_TAG)) return false;
        var tag = mob.getPersistentData();
        if (!mob.getTags().contains(OceanCreatureSpawner.NATURAL_OCEAN_TAG) && !tag.hasUUID(OWNER)) return false;
        if (!EncounterState.playing(level) || !EncounterState.rules(level).ocean()
                || !EncounterState.rules(level).pve() || !EncounterState.current(mob, EncounterState.book(level))
                || tag.getInt(EncounterState.DAY) != EncounterState.data(level).dayNumber) return true;
        if (!tag.hasUUID(OWNER)) return false;
        var owner = level.getEntity(tag.getUUID(OWNER));
        return owner == null || !owner.isAlive();
    }

    static boolean spawn(ServerLevel level, OceanCreatureEntity mob, boolean natural) {
        if (!natural) return level.addFreshEntity(mob);
        mob.refreshDimensions();
        int depth = (int) Math.ceil(mob.getBbHeight());
        if (level.dimension() == SixtySeconds.OCEAN_DIMENSION) {
            int maximum = OceanGeneration.of(level).seaY() - depth;
            if (mob.getY() > maximum) mob.setPos(mob.getX(), maximum, mob.getZ());
        } else {
            for (int i = 0; i < depth && !level.getFluidState(mob.blockPosition().above(depth - 1)).is(FluidTags.WATER); i++) {
                mob.setPos(mob.getX(), mob.getY() - 1, mob.getZ());
            }
        }
        if (!safe(level, mob)) return false;
        mob.addTag(OceanCreatureSpawner.NATURAL_OCEAN_TAG);
        EncounterState.mark(level, mob);
        if (!level.addFreshEntity(mob)) return false;
        String group = mob instanceof OceanTitanEntity ? "titan" : mob instanceof OceanSeaMonsterEntity sea
                && sea.isSeafloorBoss() ? "deep" : null;
        if (group != null) EncounterState.own(level, mob, group + "/" + level.dimension().location());
        return true;
    }

    private static boolean safe(ServerLevel level, OceanCreatureEntity mob) {
        var pos = mob.blockPosition();
        AABB box = mob.getBoundingBox().deflate(0.001);
        int radius = (int) Math.ceil(mob.getBbWidth() / 2) + 2;
        if (!level.hasChunksAt(pos.offset(-radius, 0, -radius), pos.offset(radius, 0, radius))
                || IslandEncounters.protectedWater(level, pos) || IslandEncounters.blocksExit(level, pos, radius)
                || !level.noCollision(mob, box)
                || !level.getEntities(mob, box.inflate(0.2), Entity::isAlive).isEmpty()
                || SixtySecondsAreaLevels.isSafeZone(level, pos)) return false;
        for (var player : level.players()) {
            if (!player.isSpectator() && box.distanceToSqr(player.position()) < 64) return false;
        }
        // 整体碰撞已排除实体方块。另测四角和中心上下层的水体，至少留一条游出路线。
        for (double x : new double[]{box.minX, mob.getX(), box.maxX}) {
            for (double z : new double[]{box.minZ, mob.getZ(), box.maxZ}) {
                if (!level.getFluidState(BlockPos.containing(x, box.minY, z)).is(FluidTags.WATER)
                        || !level.getFluidState(BlockPos.containing(x, box.maxY, z)).is(FluidTags.WATER)) return false;
            }
        }
        for (var d : Direction.Plane.HORIZONTAL) {
            if (level.getFluidState(pos.relative(d, radius)).is(FluidTags.WATER)
                    && level.noCollision(mob, box.move(d.getStepX() * 2, 0, d.getStepZ() * 2))) return true;
        }
        return false;
    }

    public static void summon(ServerLevel level, OceanCreatureEntity owner, boolean sharks) {
        if (!EncounterState.playing(level) || !EncounterState.rules(level).ocean() || !EncounterState.rules(level).pve()) return;
        int cap = sharks ? Sixty_seconds.SHARK_AREA_CAP : 5;
        int nearby = level.getEntitiesOfClass(OceanCreatureEntity.class, owner.getBoundingBox().inflate(sharks ? Sixty_seconds.SHARK_AREA_RADIUS : 64),
                e -> e.isAlive() && (sharks ? e instanceof OceanSharkEntity : e instanceof net.exmo.sixty_seconds.entity.OceanFaunaEntity)).size();
        int room = Math.min(3, cap - nearby);
        if (sharks) room = Math.min(room, Sixty_seconds.SHARK_GLOBAL_CAP - count(level, OceanSharkEntity.class, false));
        for (int i = 0; i < room; i++) {
            double angle = level.random.nextDouble() * Math.PI * 2;
            double r = owner.getBbWidth() * 0.5 + 5;
            var pos = BlockPos.containing(owner.getX() + Math.cos(angle) * r, owner.getY() + 1, owner.getZ() + Math.sin(angle) * r);
            if (!level.hasChunkAt(pos)) continue;
            OceanCreatureEntity child = sharks ? OceanCreatureSpawner.spawnShark(level, pos, level.random, 0.5, true)
                    : OceanCreatureSpawner.spawnOceanFauna(level, pos, level.random, true, null);
            if (child != null) child.getPersistentData().putUUID(OWNER, owner.getUUID());
        }
    }
}
