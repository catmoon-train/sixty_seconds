package net.exmo.sixty_seconds.island;

import java.util.function.Predicate;
import net.exmo.sixty_seconds.entity.OceanFloorMonsterEntity;
import net.minecraft.util.RandomSource;
import net.minecraft.nbt.CompoundTag;
import net.exmo.sixty_seconds.entity.SixtySecondsMonsterEntity.Variant;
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
                || !EncounterState.playing(level)) return;
        List<RuinPlan> sites = island.shaped && level.dimension() == SixtySeconds.OCEAN_DIMENSION ? OceanRuinPlanner.sites(island, OceanGeneration.of(level)) : List.of();
        populateBases(level, island, sites);
        if (!SixtySecondsPveSystem.pveEnabled(level)) return;
        String key = level.dimension().location() + "/" + island.centerX + "/" + island.centerZ + "/" + island.seed;
        var book = EncounterState.book(level);
        int count = book.getInt(key);
        boolean danger = island.level >= SixtySecondsBalance.AREA_BOSS_MIN_AREA_LEVEL;
        int pack = 1 + island.level + (int) (OceanGeneration.mix(island.seed) & 1) + (danger ? 2 : 0)
                + (island.hardcore ? SixtySecondsBalance.HARDCORE_GUARD_EXTRA : 0);
        if (!island.hardcore && island.level <= 2) pack = (island.seed & 3) == 0 ? 1 : island.level;
        if (island.type == SixtySecondsIsland.Type.NUCLEAR) pack = 32;
        if (island.type == SixtySecondsIsland.Type.SUNKEN_CITY) pack = 48;
        if (island.type == SixtySecondsIsland.Type.FLESH_MOUNTAIN) pack = 40;
        if (sites.stream().anyMatch(s -> ApocalypseSites.breached(s.template()))) pack = Math.max(pack, 10);
        cityBosses(level, island, sites, data, key);
        String slot = "garrison/" + key;
        var game = EncounterState.data(level);
        boolean wantBoss = (danger || island.hardcore && island.bossVariant != null)
                && garrisonAvailable(book,slot,game.dayNumber,game.areaBossKillCooldownDay);
        if (count >= pack && !wantBoss) return;
        // 玩家靠近实际院落时才布防，避免大岛边缘登岛后在远处提前消耗名额。
        BlockPos hub = sites.isEmpty() ? new BlockPos(island.centerX, island.seaY, island.centerZ) : sites.getFirst().origin();
        boolean nearHub = nearby(level, hub, SixtySecondsBalance.HARDCORE_BOSS_SPAWN_DIST);
        boolean bossSpawned = false;
        if (wantBoss && nearHub) {
            BlockPos spot = find(level, island, sites, hub, data, true, sites.isEmpty() ? null : sites.getFirst());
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
                    EncounterState.station(boss, hub, 48);
                    EncounterState.warnNearby(level, boss, "garrison", 80);
                    bossSpawned = true;
                }
            }
        }
        double health = (1 + 0.15 * (island.level - 1)) * (danger ? 1.3 : 1)
                * (island.hardcore ? SixtySecondsBalance.HARDCORE_GUARD_HEALTH_MULT : 1);
        if (island.type == SixtySecondsIsland.Type.FLESH_MOUNTAIN) health *= 1.8;
        // 先保留主点名额。支点在玩家靠近后独立消费，不能在海滩用尽整岛预算。
        for (int i = 0; i < 2 && count < pack; i++) {
            RuinPlan site = sites.isEmpty() ? null : choose(sites, book, pack, count, nearHub, s -> nearby(level, s.origin(), 60));
            if (site == null && !sites.isEmpty()) break;
            if (site != null && ApocalypseSites.safe(site.template())) {
                book.putInt(site.siteKey().storageKey(), Math.max(1, book.getInt(site.siteKey().storageKey())));
                break;
            }
            var anchor = site == null ? player.blockPosition() : site.origin();
            BlockPos spot = find(level, island, sites, anchor, data, false, site);
            if (spot == null) break;
            String local = site == null ? null : site.siteKey().storageKey();
            int order = local == null ? count : book.getInt(local);
            int template = site == null ? -1 : site.template();
            Variant variant = guard(island, template, order);
            var mob = SixtySecondsPveSystem.createMonster(level, spot, variant, health, 1);
            if (mob == null) break;
            if (site != null) {
                book.putInt(local, order + 1);
                EncounterState.station(mob, spot, isLandmark(template) ? 30 : 20);
                if (order == 0 && island.level >= 3 && !bossSpawned) {
                    var theme = ExpeditionTheme.template(template);
                    EncounterState.warnNearby(level, mob, theme == null ? "guard" : theme.key, 64);
                }
            }
            book.putInt(key, ++count);
        }
    }

    private static boolean isLandmark(int template) {
        return template == CoastalSites.POST || ExpeditionTheme.template(template) != null || ApocalypseSites.major(template);
    }

    static int mainQuota(int pack, int sites) {
        return Math.max((pack + 1) / 2, pack - (sites - 1));
    }

    static RuinPlan choose(List<RuinPlan> sites, CompoundTag book, int pack, int used,
                           boolean nearHub, Predicate<RuinPlan> nearSide) {
        if (sites.isEmpty() || used >= pack) return null;
        if (sites.stream().anyMatch(s -> ApocalypseSites.major(s.template()) || ApocalypseSites.breached(s.template()))) {
            int quota = (pack + sites.size() - 1) / sites.size();
            for (var site : sites) if (!ApocalypseSites.safe(site.template())
                    && book.getInt(site.siteKey().storageKey()) < quota && nearSide.test(site)) return site;
            return null;
        }
        var main = sites.getFirst();
        int remaining = ApocalypseSites.safe(main.template()) ? 0
                : mainQuota(pack, sites.size()) - book.getInt(main.siteKey().storageKey());
        if (nearHub && remaining > 0) return main;
        if (pack - used <= remaining) return null;
        for (int n = 1; n < sites.size(); n++) {
            var site = sites.get(n);
            if (!ApocalypseSites.safe(site.template()) && !book.contains(site.siteKey().storageKey()) && nearSide.test(site)) return site;
        }
        return null;
    }

    /** 每处主威胁按用途选择，后续成员用普通守卫支援。 */
    static Variant guard(SixtySecondsIsland island, int template, int order) {
        if (ApocalypseSites.breached(template)) return (order & 1) == 0 ? Variant.RUNNER : Variant.SPITTER;
        if (island.level <= 2 && !island.hardcore)
            return order == 0 && (island.seed & 3) == 0 ? Variant.RUNNER : Variant.SHAMBLER;
        if (island.type == SixtySecondsIsland.Type.FLESH_MOUNTAIN)
            return switch (order % 4) { case 0 -> Variant.JUGGERNAUT; case 1 -> Variant.BRUTE; case 2 -> Variant.SPITTER; default -> Variant.HOWLER; };
        if (island.type == SixtySecondsIsland.Type.NUCLEAR) return order % 3 == 0 ? Variant.SPITTER : Variant.RUNNER;
        long seed = OceanGeneration.mix(island.seed ^ (template * 0x5EEDL) ^ order);
        if (order == 0) {
            var theme = ExpeditionTheme.template(template);
            if (theme != null) return theme.guard;
            if (island.type == SixtySecondsIsland.Type.FROST) return Variant.FROSTLING;
            if (island.type == SixtySecondsIsland.Type.VOLCANIC || island.type == SixtySecondsIsland.Type.INFERNO) return Variant.CINDERLING;
            if (island.type == SixtySecondsIsland.Type.JUNGLE) return Variant.STALKER;
            if (island.type == SixtySecondsIsland.Type.QUARANTINE) return Variant.HOWLER;
            return switch (template) {
                case CoastalSites.POST, 10, 29 -> island.level >= 4 && (seed & 1) == 0 ? Variant.JUGGERNAUT : Variant.BRUTE;
                case 1, 5, 13, 24, 28 -> Variant.SPITTER;
                case 7, 11, 19, 20 -> Variant.HOWLER;
                case 6, 9, 14, 17, 38, 39 -> Variant.STALKER;
                default -> SixtySecondsIslandGenerator.rollVariant(RandomSource.create(seed), island.level);
            };
        }
        if (isLandmark(template) && order == 1) return (seed & 1) == 0 ? Variant.SPITTER : Variant.HOWLER;
        if (island.hardcore) {
            var pool = SixtySecondsBalance.HARDCORE_GUARD_VARIANTS;
            return pool[Math.floorMod(seed, pool.length)];
        }
        return (seed & 3) == 0 ? Variant.RUNNER : Variant.SHAMBLER;
    }

    private static BlockPos find(ServerLevel level, SixtySecondsIsland island, List<RuinPlan> sites,
                                 BlockPos anchor, SixtySecondsIslands.Data data, boolean boss, RuinPlan site) {
        if (site != null) for (var pos : site.encounterPoints()) {
            if (site.entrance().distSqr(pos) < 16) continue;
            if (safe(level, island, pos, data, boss)) return pos;
        }
        for (int n = 0; n < 8; n++) {
            int radius = site == null || boss ? 32 : isLandmark(site.template()) ? 24 : 15;
            int x = anchor.getX() + level.random.nextIntBetweenInclusive(-radius, radius);
            int z = anchor.getZ() + level.random.nextIntBetweenInclusive(-radius, radius);
            if (!level.hasChunk(x >> 4, z >> 4)) continue;
            var pos = new BlockPos(x, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z), z);
            if (sites.stream().anyMatch(other -> other.bounds().intersects(x, z, x, z) || other.entrance().distSqr(pos) < 36)) continue;
            if (safe(level, island, pos, data, boss)) return pos;
        }
        return null;
    }

    private static boolean safe(ServerLevel level, SixtySecondsIsland island, BlockPos p,
                                SixtySecondsIslands.Data data, boolean boss) {
        if (sanctuary(level, p)) return false;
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

    public static boolean sanctuary(ServerLevel level, BlockPos pos) {
        if (level.dimension() != SixtySeconds.OCEAN_DIMENSION || OceanGeneration.of(level).version() < 9) return false;
        var island = SixtySecondsIslands.owner(level, pos);
        if (island == null) return false;
        if (island.isEvacuation) return true;
        for (var site : OceanRuinPlanner.sites(island, OceanGeneration.of(level)))
            if (ApocalypseSites.friendly(site.template()) && site.bounds().intersects(
                    pos.getX()-8,pos.getZ()-8,pos.getX()+8,pos.getZ()+8)) return true;
        return false;
    }
    private static void populateBases(ServerLevel level, SixtySecondsIsland island, List<RuinPlan> sites) {
        var book = EncounterState.book(level);
        for (var site : sites) {
            if (!ApocalypseSites.friendly(site.template()) || !nearby(level, site.origin(), 64)) continue;
            int quota = ApocalypseSites.military(site.template()) ? 3 : 2;
            for (int n=0;n<quota;n++) {
                String slot = "baseNpc/" + site.siteKey().storageKey() + "/" + n;
                if (book.hasUUID(slot)) continue; // An unloaded or killed resident never duplicates on re-entry.
                if (!net.exmo.sixty_seconds.logic.AiWorkBudget.take(level,net.exmo.sixty_seconds.logic.TickWorkBudget.Work.SUMMON)) return;
                BlockPos at = site.encounterPoints().isEmpty() ? site.entrance().north(3)
                        : site.encounterPoints().get(n % site.encounterPoints().size());
                if (!level.hasChunksAt(at.offset(-2,0,-2),at.offset(2,0,2))
                        || !level.noCollision(new AABB(at).expandTowards(0,2,0))) continue;
                var npc = net.exmo.sixty_seconds.logic.SixtySecondsNpcSpawner.spawnAt(level,at,
                        ApocalypseSites.military(site.template()) ? net.exmo.sixty_seconds.entity.SixtySecondsNpcEntity.Variant.SOLDIER
                                : n==0 ? net.exmo.sixty_seconds.entity.SixtySecondsNpcEntity.Variant.MERCHANT
                                : net.exmo.sixty_seconds.entity.SixtySecondsNpcEntity.Variant.TRAVELER,0,"default",14,-1);
                if (npc != null) {
                    EncounterState.own(level,npc,slot);npc.setPersistenceRequired();npc.setGarrison(site.origin(),18);
                    npc.getPersistentData().putBoolean("60sBaseResident",true);
                }
                return; // At most one resident per island per second.
            }
        }
    }
    private static void cityBosses(ServerLevel level, SixtySecondsIsland island,List<RuinPlan> sites,
                                    SixtySecondsIslands.Data data,String key) {
        if (island.type != SixtySecondsIsland.Type.SUNKEN_CITY || sites.size()<5) return;
        var book=EncounterState.book(level);
        int extra = 1 + (int)(OceanGeneration.mix(island.seed ^ 0xB055L) & 1);
        for(int n=0;n<extra;n++) {
            var site=sites.get(n==0?2:4); String slot="cityBoss/"+key+"/"+n;
            if(book.hasUUID(slot) || !nearby(level,site.origin(),70)) continue;
            var spot=find(level,island,sites,site.origin(),data,true,site);
            if(spot==null || !net.exmo.sixty_seconds.logic.AiWorkBudget.take(level,net.exmo.sixty_seconds.logic.TickWorkBudget.Work.SUMMON)) continue;
            var boss=SixtySecondsPveSystem.spawnBoss(level,spot,4,false,
                    SixtySecondsPveSystem.pickBossVariantPublic(level.random,EncounterState.data(level).dayNumber),false,false);
            if(boss!=null) {
                boss.setHomeIslandId(island.id);boss.getPersistentData().putLong(HOME,site.origin().asLong());
                EncounterState.own(level,boss,slot);EncounterState.station(boss,site.origin(),50);
                EncounterState.warnNearby(level,boss,"garrison",80);
            }
            return;
        }
    }

    public static boolean retired(ServerLevel level, SixtySecondsBossEntity boss) {
        var tag = boss.getPersistentData();
        if (!tag.contains(HOME)) return boss.isGarrisonBoss(); // 升级前无地点键的旧驻军
        boolean retired=!nearby(level, BlockPos.of(tag.getLong(HOME)), SixtySecondsBalance.HARDCORE_BOSS_DESPAWN_DIST);
        if(retired) releaseGarrison(EncounterState.book(level),tag.getString(EncounterState.SLOT),boss.getUUID());
        return retired;
    }

    static boolean garrisonAvailable(CompoundTag book,String slot,int day,java.util.Map<String,Integer> killed) {
        return !book.hasUUID(slot) && day-killed.getOrDefault(slot,-100)>=SixtySecondsBalance.AREA_BOSS_KILL_COOLDOWN_DAYS;
    }
    static void releaseGarrison(CompoundTag book,String slot,java.util.UUID id) {
        // City residents retain their one-time slots. Only confirmed death/retreat frees a normal garrison.
        if(slot.startsWith("garrison/") && book.hasUUID(slot) && id.equals(book.getUUID(slot))) book.remove(slot);
    }

    public static void killed(ServerLevel level, SixtySecondsBossEntity boss) {
        var tag = boss.getPersistentData();
        if (tag.contains(HOME) && EncounterState.current(boss, EncounterState.book(level))) {
            var game = EncounterState.data(level);
            String slot=tag.getString(EncounterState.SLOT);
            game.areaBossKillCooldownDay.put(slot, game.dayNumber);
            releaseGarrison(game.encounters,slot,boss.getUUID());
        }
    }

    /** 实际海床与保留建筑的已加载锚点。只在自然抽签成功后查询，禁用生成线程刷怪。 */
    public static int seabed(ServerLevel level, int x, int z) {
        var world = OceanGeneration.of(level);
        return OceanSeabedTerrain.topAt(world, x, z);
    }

    /** 只在选自然落点时查询。浮标下潜区、主入口和上浮井上方整列均不占用。 */
    public static boolean blocksExit(ServerLevel level, BlockPos pos, int radius) {
        if (level.dimension() != SixtySeconds.OCEAN_DIMENSION) return false;
        var world = OceanGeneration.of(level);
        if (!world.landmarks()) return false;
        int grid = OceanSeabedRuins.SPACING;
        int x = Math.floorDiv(pos.getX(), grid), z = Math.floorDiv(pos.getZ(), grid);
        for (int gx = x - 1; gx <= x + 1; gx++) for (int gz = z - 1; gz <= z + 1; gz++) {
            var site = OceanSeabedRuins.plan(gx, gz, world);
            if (site == null || site.kind != OceanSeabedRuins.Kind.CORE
                    || world.version() < 5 && !CoastalSites.researchSite(site)) continue;
            var station = OceanRuinPlanner.candidate(gx, gz, world);
            if (station == null || !OceanRuinPlanner.wins(gx, gz, station.bounds(), world)) continue;
            var theme = ExpeditionTheme.template(station.template());
            if (theme == null && station.template() != CoastalSites.STATION) continue;
            var shaft = theme != null ? theme.shaft(station) : ExpeditionTheme.local(station, 13, 0, -9);
            var buoy = theme != null ? theme.buoy(station) : ExpeditionTheme.local(station, -4, 0, 17);
            if (theme == ExpeditionTheme.WIND && ExpeditionTheme.local(station, -9, 0, -10)
                    .atY(pos.getY()).distSqr(pos) < (radius + 4) * (radius + 4)) return true;
            if (buoy.atY(pos.getY()).distSqr(pos) < (radius + 5) * (radius + 5)
                    || shaft.atY(pos.getY()).distSqr(pos) < (radius + 4) * (radius + 4)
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

    /** 只有海洋维度且远离岸坡的深水区允许自然巨型乌贼，浅池和舱室均排除。 */
    public static boolean offshore(ServerLevel level, BlockPos pos) {
        if (level.dimension() != SixtySeconds.OCEAN_DIMENSION) return false;
        var world = OceanGeneration.of(level);
        int x = pos.getX(), z = pos.getZ();
        if (!SixtySecondsOceanWorldGen.islandsForChunk(x - 24, z - 24, x + 24, z + 24, world).isEmpty()) return false;
        if (pos.getY() - seabed(level, x, z) < 16 || pos.getY() < world.seaY() - 12) return false;
        for (int i = 1; i <= 12; i++) if (!level.getFluidState(pos.below(i)).is(net.minecraft.tags.FluidTags.WATER)) return false;
        return true;
    }

    public static boolean lowCoast(ServerLevel level, BlockPos pos) {
        if (level.dimension() != SixtySeconds.OCEAN_DIMENSION) return false;
        int x = pos.getX(), z = pos.getZ();
        for (var island : SixtySecondsOceanWorldGen.islandsForChunk(x - 32, z - 32, x + 32, z + 32, OceanGeneration.of(level))) {
            if (island.level <= 2) return true;
        }
        return false;
    }

    public record Dive(BlockPos pos, OceanSeabedTerrain.Type habitat, String key, int template) {
        public OceanFloorMonsterEntity.Variant threat(boolean alternate) {
            var theme = ExpeditionTheme.template(template);
            if (theme != null) return theme.diver;
            return switch (template) {
                case CoastalSites.STATION, 13, 14 -> OceanFloorMonsterEntity.Variant.EEL;
                case 6, 10 -> OceanFloorMonsterEntity.Variant.WRAITH;
                case 20 -> OceanFloorMonsterEntity.Variant.GUARDIAN;
                default -> switch (habitat) {
                    case CORAL_FIELD, SPONGE_BED -> alternate ? OceanFloorMonsterEntity.Variant.URCHIN : OceanFloorMonsterEntity.Variant.HERMIT_CRAB;
                    case WRECK_FIELD, SUNKEN_FOREST -> OceanFloorMonsterEntity.Variant.WRAITH;
                    case TRENCH, SINKHOLE, SCULK_ABYSS -> OceanFloorMonsterEntity.Variant.LURKER;
                    default -> OceanFloorMonsterEntity.Variant.EEL;
                };
            };
        }
    }

    public static Dive dive(ServerLevel level, BlockPos near) {
        if (level.dimension() != SixtySeconds.OCEAN_DIMENSION) return null;
        var world = OceanGeneration.of(level);
        int grid = OceanSeabedRuins.SPACING;
        int cx = Math.floorDiv(near.getX(), grid), cz = Math.floorDiv(near.getZ(), grid);
        for (int gx = cx - 1; gx <= cx + 1; gx++) for (int gz = cz - 1; gz <= cz + 1; gz++) {
            var candidate = world.modern() ? OceanSeabedRuins.plan(gx, gz, world)
                    : OceanSeabedRuins.legacyPlan(gx, gz, world.seed());
            if (candidate == null || !level.hasChunk(candidate.centerX >> 4, candidate.centerZ >> 4)) continue;
            var plan = OceanRuinPlanner.candidate(gx, gz, world);
            if (plan == null || !OceanRuinPlanner.wins(gx, gz, plan.bounds(), world)) continue;
            String key = plan.siteKey().storageKey();
            if (EncounterState.book(level).getInt(key) == EncounterState.data(level).dayNumber) continue;
            for (var p : plan.encounterPoints()) {
                if (p.distSqr(near) > 36 * 36 || p.distSqr(near) < 14 * 14 || p.distSqr(plan.entrance()) < 36
                        || !level.hasChunkAt(p)) continue;
                return new Dive(p, OceanSeabedTerrain.pick(world, p.getX(), p.getZ()), key, plan.template());
            }
        }
        return null;
    }
}
