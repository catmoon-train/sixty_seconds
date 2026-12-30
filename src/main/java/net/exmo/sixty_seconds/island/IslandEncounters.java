package net.exmo.sixty_seconds.island;

import net.exmo.sixty_seconds.SixtySeconds;
import net.exmo.sixty_seconds.SixtySecondsBalance;
import net.exmo.sixty_seconds.entity.SixtySecondsBossEntity;
import net.exmo.sixty_seconds.entity.SixtySecondsMonsterEntity;
import net.exmo.sixty_seconds.logic.EncounterState;
import net.exmo.sixty_seconds.logic.SixtySecondsAreaLevels;
import net.exmo.sixty_seconds.logic.SixtySecondsPveSystem;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;

import java.util.List;

/** 仅由已登岛的生存玩家驱动，每岛每秒一次。已消耗的守卫名额不因离开或击杀退还。 */
public final class IslandEncounters {
    private IslandEncounters() {}
    private static final String HOME = "60sGarrison";

    static void visit(ServerLevel level, SixtySecondsIsland island, ServerPlayer player, SixtySecondsIslands.Data data) {
        if (island.isEvacuation || island.type == SixtySecondsIsland.Type.EVACUATION
                || !EncounterState.playing(level) || !SixtySecondsPveSystem.pveEnabled(level)) return;
        String key = level.dimension().location() + "/" + island.centerX + "/" + island.centerZ + "/" + island.seed;
        var book = EncounterState.book(level);
        int count = book.getInt(key);
        boolean danger = island.level >= SixtySecondsBalance.AREA_BOSS_MIN_AREA_LEVEL;
        int pack = 1 + island.level + (int) (OceanGeneration.mix(island.seed) & 1) + (danger ? 2 : 0)
                + (island.hardcore ? SixtySecondsBalance.HARDCORE_GUARD_EXTRA : 0);
        String slot = "garrison/" + key;
        var game = EncounterState.data(level);
        boolean wantBoss = (danger || island.hardcore && island.bossVariant != null)
                && game.dayNumber - game.areaBossKillCooldownDay.getOrDefault(slot, -100) >= SixtySecondsBalance.AREA_BOSS_KILL_COOLDOWN_DAYS
                && (!book.hasUUID(slot) || level.getEntity(book.getUUID(slot)) == null);
        if (count >= pack && !wantBoss) return;
        List<RuinPlan> sites = island.shaped && level.dimension() == SixtySeconds.OCEAN_DIMENSION ? OceanRuinPlanner.sites(island, OceanGeneration.of(level)) : List.of();
        // 玩家靠近实际院落时才布防，避免大岛边缘登岛后在远处提前消耗名额。
        BlockPos hub = sites.isEmpty() ? new BlockPos(island.centerX, island.seaY, island.centerZ) : sites.getFirst().origin();
        if (wantBoss && nearby(level, hub, SixtySecondsBalance.HARDCORE_BOSS_SPAWN_DIST)) {
            BlockPos spot = find(level, island, sites, player, data, true, 0);
            if (spot != null) {
                int tier = Math.clamp(island.level - 1 + (island.hardcore ? SixtySecondsBalance.HARDCORE_BOSS_LEVEL_BONUS : 0),
                        1, SixtySecondsBalance.AREA_BOSS_MAX_LEVEL);
                var variant = island.bossVariant != null ? island.bossVariant
                        : !sites.isEmpty() && sites.getFirst().template() == CoastalSites.POST ? SixtySecondsBossEntity.BossVariant.COLOSSUS
                        : SixtySecondsPveSystem.pickBossVariantPublic(level.random, game.dayNumber);
                var boss = SixtySecondsPveSystem.spawnBoss(level, spot, tier, false, variant, false, false);
                if (boss != null) {
                    boss.setHomeIslandId(island.id);
                    boss.getPersistentData().putLong(HOME, hub.asLong());
                    EncounterState.own(level, boss, slot);
                }
            }
        }
        double health = (1 + 0.15 * (island.level - 1)) * (danger ? 1.3 : 1)
                * (island.hardcore ? SixtySecondsBalance.HARDCORE_GUARD_HEALTH_MULT : 1);
        for (int i = 0; i < 2 && count < pack; i++) {
            BlockPos spot = find(level, island, sites, player, data, false, count);
            if (spot == null) break;
            var pool = SixtySecondsBalance.HARDCORE_GUARD_VARIANTS;
            var variant = danger || island.hardcore ? pool[Math.floorMod(OceanGeneration.mix(island.seed + count), pool.length)]
                    : SixtySecondsIslandGenerator.rollVariant(level.random, island.level);
            if (island.level <= 2 && !island.hardcore) variant = count == 0 && (island.seed & 3) == 0
                    ? SixtySecondsMonsterEntity.Variant.RUNNER : SixtySecondsMonsterEntity.Variant.SHAMBLER;
            if (island.level == 3 && island.type == SixtySecondsIsland.Type.JUNGLE && count == 0)
                variant = SixtySecondsMonsterEntity.Variant.STALKER;
            if (island.level == 3 && island.type == SixtySecondsIsland.Type.QUARANTINE && count == 0)
                variant = SixtySecondsMonsterEntity.Variant.HOWLER;
            if (danger && count == 0 && island.type == SixtySecondsIsland.Type.FROST) variant = SixtySecondsMonsterEntity.Variant.FROSTLING;
            if (danger && count == 0 && island.type == SixtySecondsIsland.Type.VOLCANIC) variant = SixtySecondsMonsterEntity.Variant.CINDERLING;
            if (SixtySecondsPveSystem.createMonster(level, spot, variant, health, 1) == null) break;
            book.putInt(key, ++count);
        }
    }

    private static BlockPos find(ServerLevel level, SixtySecondsIsland island, List<RuinPlan> sites,
                                 ServerPlayer player, SixtySecondsIslands.Data data, boolean boss, int index) {
        for (int i = 0; i < sites.size(); i++) {
            var site = sites.get((i + index) % sites.size());
            for (var pos : site.encounterPoints()) {
                if (safe(level, island, pos, data, boss)) return pos;
            }
            if (boss) break;
        }
        for (int n = 0; n < 8; n++) {
            var anchor = boss && !sites.isEmpty() ? sites.getFirst().origin() : player.blockPosition();
            int x = anchor.getX() + level.random.nextIntBetweenInclusive(-32, 32);
            int z = anchor.getZ() + level.random.nextIntBetweenInclusive(-32, 32);
            if (!level.hasChunk(x >> 4, z >> 4)) continue;
            var pos = new BlockPos(x, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z), z);
            if (sites.stream().anyMatch(site -> site.bounds().intersects(x, z, x, z))) continue;
            if (safe(level, island, pos, data, boss)) return pos;
        }
        return null;
    }

    private static boolean safe(ServerLevel level, SixtySecondsIsland island, BlockPos p,
                                SixtySecondsIslands.Data data, boolean boss) {
        if (!nearby(level, p, 60) || nearby(level, p, boss ? 18 : 12) || p.getY() < island.seaY
                || p.distSqr(island.dockPos()) < 18 * 18 || p.distSqr(level.getSharedSpawnPos()) < 24 * 24
                || !level.hasChunksAt(p.offset(-3, 0, -3), p.offset(3, 0, 3))
                || !SixtySecondsIslands.belongsTo(level, island, p)) return false;
        for (BlockPos arrival : data.playerArrivalPositions.values()) if (arrival.distSqr(p) < 144) return false;
        return level.getBlockState(p.below()).isSolidRender(level, p.below()) && level.getFluidState(p).isEmpty()
                && level.noCollision(new AABB(p).expandTowards(0, boss ? 9 : 1, 0).inflate(boss ? 1 : 0, 0, boss ? 1 : 0))
                && level.getEntitiesOfClass(SixtySecondsMonsterEntity.class, new AABB(p).inflate(2)).isEmpty()
                && SixtySecondsAreaLevels.levelAt(level, p, EncounterState.rules(level).config()) > 0;
    }

    private static boolean nearby(ServerLevel level, BlockPos pos, double radius) {
        for (var p : level.players()) if (pos.closerToCenterThan(p.position(), radius)
                && SixtySecondsMonsterEntity.isValidPrey(p)) return true;
        return false;
    }

    public static boolean retired(ServerLevel level, SixtySecondsBossEntity boss) {
        var tag = boss.getPersistentData();
        if (!tag.contains(HOME)) return boss.isGarrisonBoss(); // 升级前无地点键的旧驻军
        return !nearby(level, BlockPos.of(tag.getLong(HOME)), SixtySecondsBalance.HARDCORE_BOSS_DESPAWN_DIST);
    }

    public static void killed(ServerLevel level, SixtySecondsBossEntity boss) {
        var tag = boss.getPersistentData();
        if (tag.contains(HOME) && EncounterState.current(boss, EncounterState.book(level))) {
            var game = EncounterState.data(level);
            game.areaBossKillCooldownDay.put(tag.getString(EncounterState.SLOT), game.dayNumber);
        }
    }

    /** 实际海床与保留建筑的已加载锚点。只在自然抽签成功后查询，禁用生成线程刷怪。 */
    public static int seabed(ServerLevel level, int x, int z) {
        var world = OceanGeneration.of(level);
        return OceanSeabedTerrain.topAt(world.seed(), x, z, world.seaY(), world.modern());
    }

    /** 只在选自然落点时查询。浮标下潜区、主入口和上浮井上方整列均不占用。 */
    public static boolean blocksExit(ServerLevel level, BlockPos pos, int radius) {
        if (level.dimension() != SixtySeconds.OCEAN_DIMENSION) return false;
        var world = OceanGeneration.of(level);
        if (!world.landmarks()) return false;
        int grid = OceanSeabedRuins.SPACING;
        int x = Math.floorDiv(pos.getX(), grid), z = Math.floorDiv(pos.getZ(), grid);
        for (int gx = x - 1; gx <= x + 1; gx++) for (int gz = z - 1; gz <= z + 1; gz++) {
            var site = OceanSeabedRuins.plan(gx, gz, world.seed());
            if (site == null || !CoastalSites.researchSite(site)) continue;
            var station = OceanRuinPlanner.candidate(gx, gz, world);
            if (station == null) continue;
            var shaft = station.origin().offset(new BlockPos(13, 0, -9).rotate(station.rotation()));
            if (shaft.atY(pos.getY()).distSqr(pos) < (radius + 4) * (radius + 4)
                    || station.entrance().atY(pos.getY()).distSqr(pos) < (radius + 6) * (radius + 6)) return true;
        }
        return false;
    }

    public static boolean protectedWater(ServerLevel level, BlockPos pos) {
        if (level.dimension() != SixtySeconds.OCEAN_DIMENSION) return false;
        int x = pos.getX(), z = pos.getZ();
        if (Math.abs(x) < 24 && Math.abs(z) < 24 || level.getSharedSpawnPos().atY(pos.getY()).distSqr(pos) < 24 * 24) return true;
        var world = OceanGeneration.of(level);
        for (var island : SixtySecondsOceanWorldGen.islandsForChunk(x, z, x, z, world)) {
            if (island.isEvacuation || island.type == SixtySecondsIsland.Type.EVACUATION
                    || Math.abs(x - island.dockX) <= 20 && Math.abs(z - island.dockZ) <= 20) return true;
        }
        for (var arrival : SixtySecondsIslands.get(level).playerArrivalPositions.values()) if (arrival.distSqr(pos) < 144) return true;
        return false;
    }

    public record Dive(BlockPos pos, OceanSeabedTerrain.Type habitat, String key) {}

    public static Dive dive(ServerLevel level, BlockPos near) {
        if (level.dimension() != SixtySeconds.OCEAN_DIMENSION) return null;
        var world = OceanGeneration.of(level);
        int grid = OceanSeabedRuins.SPACING;
        int cx = Math.floorDiv(near.getX(), grid), cz = Math.floorDiv(near.getZ(), grid);
        for (int gx = cx - 1; gx <= cx + 1; gx++) for (int gz = cz - 1; gz <= cz + 1; gz++) {
            var plan = OceanRuinPlanner.candidate(gx, gz, world);
            if (plan == null || !OceanRuinPlanner.wins(gx, gz, plan.bounds(), world)) continue;
            String key = plan.siteKey().storageKey();
            if (EncounterState.book(level).getInt(key) == EncounterState.data(level).dayNumber) continue;
            for (var p : plan.encounterPoints()) {
                if (p.distSqr(near) > 36 * 36 || p.distSqr(near) < 14 * 14 || p.distSqr(plan.entrance()) < 36
                        || !level.hasChunkAt(p)) continue;
                return new Dive(p, OceanSeabedTerrain.pick(world.seed(), p.getX(), p.getZ()), key);
            }
        }
        return null;
    }
}
