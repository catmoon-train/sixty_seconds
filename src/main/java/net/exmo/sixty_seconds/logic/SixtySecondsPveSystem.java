package net.exmo.sixty_seconds.logic;

import net.exmo.sixty_seconds.island.IslandEncounters;
import net.exmo.sixty_seconds.island.SixtySecondsIslands;
import net.exmo.sixty_seconds.SixtySeconds;
import net.exmo.sixty_seconds.SixtySecondsBalance;
import net.exmo.sixty_seconds.SixtySecondsDayCycle;
import net.exmo.sixty_seconds.arena.SixtySecondsSearchZones;
import net.exmo.sixty_seconds.component.SixtySecondsStatsComponent;
import net.exmo.sixty_seconds.entity.SixtySecondsBossEntity;
import net.exmo.sixty_seconds.entity.SixtySecondsMonsterEntity;
import net.exmo.sixty_seconds.entity.SixtySecondsMonsterEntity.Variant;
import net.exmo.sixty_seconds.loot.SixtySecondsLootStore;
import net.exmo.sixty_seconds.loot.SixtySecondsLootTable;
import net.exmo.sixty_seconds.state.SixtySecondsState;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;

/**
 * 60s PVE 总控（自研怪物生态，与家门攻防 {@link SixtySecondsDefenseSystem} 互补）：
 * <ul>
 *   <li><b>探索区游荡怪</b>：探索区内的玩家周围按概率刷小股怪（强度/数量随天数与区域危险等级），
 *       刷新时对附近玩家 actionbar + 音效预警；</li>
 *   <li><b>Boss 尸潮领主</b>：每晚开始按概率（第 3/5/7 天保底）在探索区刷 Boss——
 *       等级随天数/区域等级，刷新/击杀全服播报，死亡掉落丰厚物资（见 {@link #onBossDied}）；</li>
 *   <li><b>哨戒炮</b>：通电时自动射击范围内的怪与<b>敌队</b>玩家（{@link #tickTurrets}）；</li>
 *   <li><b>陷阱对玩家</b>：尖刺/铁丝网对<b>敌队</b>玩家同样生效（{@link #tickTraps}，对怪的结算也在这里统一做，
 *       覆盖夜袭怪之外的游荡怪）。</li>
 * </ul>
 * 开关：按图配置 {@code pveEnabled}（默认开），{@code /60s pve on|off} 切换。
 * 全部怪物为 {@link SixtySecondsMonsterEntity} 自研实体：和平难度不被清、可正常攻击玩家。
 */
public final class SixtySecondsPveSystem {

    /** level → 当前活跃夜晚 Boss 记录（UUID + 刷出游戏日）。同一时间最多一只；超 2 天自动消失。 */
    private record ActiveBoss(UUID id, int spawnDay) {
    }

    private static final Map<ServerLevel, ActiveBoss> ACTIVE_BOSS = new WeakHashMap<>();

    /** 夜晚 Boss 最大存活天数：超过后直接消失，允许新 Boss 刷新（防被卡住永久阻挡）。 */
    private static final int BOSS_MAX_LIFETIME_DAYS = 2;
    /** level → (哨戒炮位置 → 状态)。 */
    private static final Map<ServerLevel, Map<BlockPos, Turret>> TURRETS = new WeakHashMap<>();
    /** level → 上次游荡怪刷新判定 tick。 */
    private static final Map<ServerLevel, Long> LAST_AMBIENT_CHECK = new WeakHashMap<>();
    /** 已保底刷过 Boss 的游戏日（防跨晚重复保底）。 */
    private static final Map<ServerLevel, Integer> LAST_BOSS_DAY = new WeakHashMap<>();
    /** 每玩家「每日保底刷怪」上次触发的游戏日（缺省=未触发）。每日首次进入探索区按星级保底刷怪。 */
    private static final Map<UUID, Integer> LAST_GUARANTEED_DAY = new HashMap<>();
    private static final Map<UUID, Integer> LAST_GUARANTEED_AREA_LEVEL = new HashMap<>();
    /** 每玩家待刷出的保底怪数量（分批刷：每次 tick 刷 {@link SixtySecondsBalance#GUARANTEED_BATCH_SIZE} 只直至清零）。 */
    private static final Map<UUID, Integer> PENDING_GUARANTEED = new HashMap<>();

    private static final class Turret {
        final int teamId;
        long nextFireTick = 0;

        Turret(int teamId) {
            this.teamId = teamId;
        }
    }

    private SixtySecondsPveSystem() {
    }

    /** init 注册一次：游荡怪（非夜袭 tag、非 Boss）死亡掉 1~2 废料（与夜袭掉落一致的打怪奖励闭环）。 */
    public static void register() {
        net.exmo.sixty_seconds.bridge.fabric.ServerLivingEntityEvents.AFTER_DEATH.register(
                (entity, damageSource) -> {
                    if (!(entity.level() instanceof ServerLevel level)
                            || !(entity instanceof SixtySecondsMonsterEntity)
                            || entity instanceof SixtySecondsBossEntity
                            || entity.getTags().contains(SixtySecondsDefenseSystem.ASSAULT_TAG)) {
                        return; // 夜袭怪掉落由 DefenseSystem 负责；Boss 掉落见 onBossDied
                    }
                    if (level.getRandom().nextDouble() >= SixtySecondsBalance.MONSTER_SCRAP_DROP_CHANCE) {
                        return;
                    }
                    int count = 1 + level.getRandom().nextInt(2);
                    ItemEntity drop = new ItemEntity(level, entity.getX(), entity.getY() + 0.3D, entity.getZ(),
                            new ItemStack(net.exmo.sixty_seconds.registry.ModItems.SIXTY_SECONDS_SCRAP, count));
                    drop.setDefaultPickUpDelay();
                    level.addFreshEntity(drop);
                });
    }

    // ── 注册（哨戒炮方块放置/拆除时调用）─────────────────────────────────
    public static void registerTurret(ServerLevel level, BlockPos pos, int teamId) {
        TURRETS.computeIfAbsent(level, ignored -> new HashMap<>()).put(pos.immutable(), new Turret(teamId));
    }

    public static void unregisterTurret(ServerLevel level, BlockPos pos) {
        Map<BlockPos, Turret> turrets = TURRETS.get(level);
        if (turrets != null) {
            turrets.remove(pos);
        }
    }

    /** 按图配置 PVE 开关（默认开：游荡怪 + Boss）。 */
    public static boolean pveEnabled(ServerLevel level) {
        return EncounterState.rules(level).pve();
    }

    // ── 主 tick（SixtySecondsManager DAY 相位每 tick 调）───────────────────
    public static void tick(ServerLevel level) {
        SixtySecondsState.Data data = SixtySecondsState.get(level);
        long now = level.getGameTime();
        if (now % 20 == 0) {
            tickTraps(level, data);
            tickTurrets(level, data, now);
        }
        if (!pveEnabled(level)) {
            return;
        }
        // 游荡怪：每 AMBIENT_CHECK_INTERVAL 对探索区里的每名玩家做一次刷新判定
        long lastCheck = LAST_AMBIENT_CHECK.getOrDefault(level, 0L);
        if (now - lastCheck >= SixtySecondsBalance.AMBIENT_CHECK_INTERVAL) {
            LAST_AMBIENT_CHECK.put(level, now);
            tickAmbientSpawns(level, data);
        }
        // Boss：夜晚首 tick 判定（概率 + 第 3/5/7 天保底）
        long elapsed = SixtySecondsDayCycle.elapsed(data, now);
        if (SixtySecondsDayCycle.isNight(data, now)
                && elapsed == SixtySecondsDayCycle.startOf(SixtySecondsDayCycle.SubPhase.NIGHT, data)) {
            tryNightBoss(level, data);
        }
    }

    // ── 探索区游荡怪 ──────────────────────────────────────────────────────
    private static void tickAmbientSpawns(ServerLevel level, SixtySecondsState.Data data) {
        for (ServerPlayer player : level.players()) {
            if (!SixtySecondsMonsterEntity.isValidPrey(player)) {
                continue;
            }
            // 海洋主局与跨维度远征均只消费岛上守卫预算，避免主局再叠加每日保底怪。
            if (level.dimension() == SixtySeconds.OCEAN_DIMENSION
                    && (SixtySecondsIslands.levelAt(level, player.blockPosition()) > 0
                    || IslandEncounters.protectedWater(level, player.blockPosition()))) continue;
            int areaLevel = SixtySecondsAreaLevels.levelAt(level, player.blockPosition());
            boolean inSearchZone = SixtySecondsSearchZones.isInSearchZone(player);
            if (!inSearchZone && areaLevel < 4) {
                continue;
            }
            if (!isPveSpawnAnchor(level, player, 40.0)) {
                continue;
            }
            // 安全区（0 级）：不刷游荡怪，也不计保底刷怪
            if (areaLevel <= 0) {
                continue;
            }
            UUID uuid = player.getUUID();

            // ── 每日保底刷怪（分批）：每玩家每日首次进入探索区，按星级保底刷 areaLevel 只 ──
            // 「每天进入固定根据星级刷几只，分批刷」：5 星保底 5 只，每次 tick 最多刷 GUARANTEED_BATCH_SIZE 只。
            int lastDay = LAST_GUARANTEED_DAY.getOrDefault(uuid, -1);
            int lastAreaLevel = lastDay == data.dayNumber
                    ? LAST_GUARANTEED_AREA_LEVEL.getOrDefault(uuid, 0) : 0;
            if (lastDay != data.dayNumber || areaLevel > lastAreaLevel) {
                if (lastDay != data.dayNumber) PENDING_GUARANTEED.remove(uuid);
                LAST_GUARANTEED_DAY.put(uuid, data.dayNumber);
                // 4 星=6 只、5 星=9 只的每日保底，分批生成，避免一次性刷怪峰值。
                int guaranteed = areaLevel >= 4 ? areaLevel + (areaLevel - 3) * 2 : areaLevel;
                int previousTarget = lastAreaLevel >= 4
                        ? lastAreaLevel + (lastAreaLevel - 3) * 2 : lastAreaLevel;
                PENDING_GUARANTEED.merge(uuid, Math.max(0, guaranteed - previousTarget), Integer::sum);
                LAST_GUARANTEED_AREA_LEVEL.put(uuid, Math.max(lastAreaLevel, areaLevel));
            }
            int pending = PENDING_GUARANTEED.getOrDefault(uuid, 0);
            if (pending > 0) {
                // 4/5 星区域不受前三天的 PVP 保护期影响：保护期只禁止
                // 玩家互殴，不应把高危区域变成安全区。高危区提高附近容量，
                // 但仍按单个玩家附近的上限控制，避免实体海导致卡顿。
                boolean highDanger = areaLevel >= 4;
                int gCap = SixtySecondsBalance.AMBIENT_MAX_NEARBY + areaLevel
                        + (highDanger ? (areaLevel - 3) * 3 : 0);
                List<SixtySecondsMonsterEntity> gNear = level.getEntitiesOfClass(SixtySecondsMonsterEntity.class,
                        player.getBoundingBox().inflate(40), Entity::isAlive);
                int room = gCap - gNear.size();
                if (room > 0) {
                    AABB gZone = SixtySecondsSearchZones.confineBox(player);
                    int batch = Math.min(pending, Math.min(
                            highDanger ? SixtySecondsBalance.GUARANTEED_BATCH_SIZE + 1
                                    : SixtySecondsBalance.GUARANTEED_BATCH_SIZE,
                            room));
                    int spawned = spawnPack(level, data, player, areaLevel, batch, gZone);
                    PENDING_GUARANTEED.put(uuid, pending - spawned);
                }
                continue; // 保底刷怪本 tick 不再叠加概率刷新
            }

            // ── 概率刷新：每星+5%（1星×1.05 … 5星×1.25）──
            double chance = SixtySecondsBalance.AMBIENT_SPAWN_CHANCE
                    * (1.0 + SixtySecondsBalance.AMBIENT_SPAWN_CHANCE_PER_AREA_LEVEL * areaLevel);
            // 前期天数倍率：前两天刷新概率大幅降低，逐步爬升
            // 前三天安全期是 PvP 保护期，不适用于 4/5 星区域的 PVE。
            // 高危区从第 1 天就按完整刷新率运行，低星区域仍保留原来的前期缓冲。
            if (areaLevel < 4) {
                chance *= SixtySecondsBalance.ambientSpawnDayMult(data.dayNumber,
                        SixtySecondsDifficulty.get(level));
            } else {
                chance *= 1.35D + 0.10D * (areaLevel - 4);
            }
            if (SixtySecondsDayCycle.isNight(data, level.getGameTime())) {
                chance *= SixtySecondsBalance.AMBIENT_NIGHT_CHANCE_MULT;
                // 只在前 2 分钟刷新怪物（超出窗口不再刷游荡怪，但已有怪继续存在）
                long nightElapsed = SixtySecondsDayCycle.elapsed(data, level.getGameTime())
                        - SixtySecondsDayCycle.startOf(SixtySecondsDayCycle.SubPhase.NIGHT, data);
                if (nightElapsed >= SixtySecondsBalance.NIGHT_MONSTER_SPAWN_WINDOW_TICKS) {
                    continue;
                }
            }
            // 怪物整体刷新频率 +30%（叠加在原有 +40% 之上）
            chance *= SixtySecondsBalance.MONSTER_SPAWN_FREQ_MULT;
            // 特质：优雅降低、万众瞩目提高惊动怪物概率
            chance *= net.exmo.sixty_seconds.traits.SixtySecondsTraitSystem.startleMultiplier(player);
            // 难度联动：夜袭刷怪频率提高（最高 ×1.5）
            if (SixtySecondsDayCycle.isNight(data, level.getGameTime())) {
                chance *= SixtySecondsDifficulty.nightSpawnMultiplier(SixtySecondsDifficulty.get(level));
            }
            if (level.random.nextDouble() >= chance) {
                continue;
            }
            // 附近怪已达上限则不再刷（防怪海）
            boolean highDanger = areaLevel >= 4;
            int cap = SixtySecondsBalance.AMBIENT_MAX_NEARBY + areaLevel
                    + (highDanger ? (areaLevel - 3) * 3 : 0);
            List<SixtySecondsMonsterEntity> near = level.getEntitiesOfClass(SixtySecondsMonsterEntity.class,
                    player.getBoundingBox().inflate(40), Entity::isAlive);
            if (near.size() >= cap) {
                continue;
            }
            AABB zone = SixtySecondsSearchZones.confineBox(player);
            int packSize = 1 + level.random.nextInt(1 + (areaLevel + 1) / 2)
                    + (data.dayNumber >= 4 ? 1 : 0);
            if (highDanger) {
                packSize += 1 + level.random.nextInt(2);
            }
            // 难度联动：夜袭刷怪数量提高（最高 ×1.5）
            packSize = (int) (packSize * SixtySecondsDifficulty.nightSpawnMultiplier(SixtySecondsDifficulty.get(level)));
            packSize = Math.min(packSize, cap - near.size());
            spawnPack(level, data, player, areaLevel, packSize, zone);
        }
    }

    /**
     * 刷出一批游荡怪（保底/概率刷新共用）：在玩家附近选点创建 count 只怪，
     * 生命按星级加成（每星+10%：1星×1.10 … 5星×1.50），返回实际刷出数量并预警附近玩家。
     * 每只怪刷出前检查落点附近是否有其他非目标玩家，有则跳过（避免怪刷在别人脸上）。
     */
    private static boolean isPveSpawnAnchor(ServerLevel level, ServerPlayer player, double radius) {
        double radiusSqr = radius * radius;
        UUID own = player.getUUID();
        for (ServerPlayer other : level.players()) {
            if (other == player || other.isSpectator()
                    || !SixtySecondsMonsterEntity.isValidPrey(other)
                    || (!SixtySecondsSearchZones.isInSearchZone(other)
                        && SixtySecondsAreaLevels.levelAt(level, other.blockPosition()) < 4)
                    || other.distanceToSqr(player) > radiusSqr) {
                continue;
            }
            if (other.getUUID().compareTo(own) < 0) {
                return false;
            }
        }
        return true;
    }

    private static int spawnPack(ServerLevel level, SixtySecondsState.Data data, ServerPlayer player,
            int areaLevel, int count, AABB zone) {
        int spawned = 0;
        for (int i = 0; i < count; i++) {
            BlockPos spot = findSpawnSpot(level, player.blockPosition(),
                    SixtySecondsBalance.AMBIENT_SPAWN_MIN_DIST,
                    SixtySecondsBalance.AMBIENT_SPAWN_RAND_DIST, 5, 24, zone, data);
            if (spot == null) {
                continue;
            }
            // 检查落点附近（24 格）是否有其他非目标存活玩家——避免怪刷在别人脸上
            if (hasOtherPlayerNearby(level, spot, player, 24) || SixtySecondsAreaLevels.isSafeZone(level, spot)
                    || IslandEncounters.protectedWater(level, spot)
                    || level.dimension() == SixtySeconds.OCEAN_DIMENSION && SixtySecondsIslands.levelAt(level, spot) > 0) {
                continue;
            }
            Variant variant = rollAmbientVariant(level, data.dayNumber, areaLevel);
            double dangerHealth = 1.0 + SixtySecondsBalance.AMBIENT_HEALTH_PER_AREA_LEVEL * areaLevel;
            if (areaLevel >= 4) {
                dangerHealth *= areaLevel >= 5 ? 1.45D : 1.30D;
            }
            SixtySecondsMonsterEntity mob = createMonster(level, spot, variant,
                    dangerHealth, areaLevel >= 4 ? 1.08D : 1.0D);
            if (mob != null) {
                spawned++;
            }
        }
        if (spawned > 0) {
            alertNearby(level, player.blockPosition(), 28, Component
                    .translatable("message.sixty_seconds.sixty_seconds.pve_ambient_warn", spawned)
                    .withStyle(ChatFormatting.RED));
        }
        return spawned;
    }

    /**
     * 检查刷怪落点 {radius} 格内是否有其他存活非怪玩家（排除 targetPlayer）。
     * 防止怪物刷在探索区里路过的其他玩家脸上。
     */
    private static boolean hasOtherPlayerNearby(ServerLevel level, BlockPos spot,
            ServerPlayer targetPlayer, double radius) {
        double radiusSq = radius * radius;
        for (ServerPlayer p : level.players()) {
            if (p == targetPlayer) continue;
            if (!SixtySecondsMonsterEntity.isValidPrey(p)) continue;
            if (p.distanceToSqr(spot.getX() + 0.5, spot.getY() + 0.5, spot.getZ() + 0.5) <= radiusSq) {
                return true;
            }
        }
        return false;
    }

    /** 第二批扩充的 10 种常规小怪池（ambient 刷怪按天数比例混入）。 */
    private static final SixtySecondsMonsterEntity.Variant[] NEW_MONSTER_VARIANTS = {
            SixtySecondsMonsterEntity.Variant.CINDERLING, SixtySecondsMonsterEntity.Variant.FROSTLING,
            SixtySecondsMonsterEntity.Variant.HUSKBRUTE, SixtySecondsMonsterEntity.Variant.RAVENOR,
            SixtySecondsMonsterEntity.Variant.WAILER, SixtySecondsMonsterEntity.Variant.BURSTER,
            SixtySecondsMonsterEntity.Variant.GOREHOUND, SixtySecondsMonsterEntity.Variant.SHADOWMUTE,
            SixtySecondsMonsterEntity.Variant.BONELORD, SixtySecondsMonsterEntity.Variant.SPINEWALKER
    };

    /** 游荡怪变体权重：天数/区域等级越高，精英变体（装甲重锤/潜袭者/嚎叫者/爆裂怪）占比越大。 */
    private static Variant rollAmbientVariant(ServerLevel level, int day, int areaLevel) {
        // 高危区本身就是强度来源，不能等到第 4 天以后才变危险。
        // 这样第 1 天 4/5 星区域也会稳定混入精英怪，但仍由附近数量上限控量。
        float danger = (day + (areaLevel >= 4 ? areaLevel * 2 : areaLevel)) / 12.0F;
        float r = level.random.nextFloat();
        // 第二批小怪（第 2 天起按天数比例混入，越往后越多）
        if (day >= 2) {
            float newChance = Math.min(0.42F, 0.16F + 0.05F * day);
            if (r < newChance) {
                return NEW_MONSTER_VARIANTS[level.random.nextInt(NEW_MONSTER_VARIANTS.length)];
            }
            r = level.random.nextFloat();
        }
        // 高危精英怪（越往后越常见）
        if (areaLevel >= 4 && r < 0.16F + 0.06F * (areaLevel - 4)) {
            return Variant.JUGGERNAUT;
        }
        if (danger > 0.45F && r < danger * 0.12F) {
            return Variant.JUGGERNAUT;
        }
        if (danger > 0.30F && r < 0.06F + danger * 0.16F) {
            // 潜袭者/嚎叫者/爆裂怪三选一
            return switch (level.random.nextInt(3)) {
                case 0 -> Variant.STALKER;
                case 1 -> Variant.HOWLER;
                default -> Variant.BLOATER;
            };
        }
        if (r < 0.10F + danger * 0.15F) {
            return Variant.BRUTE;
        }
        if (r < 0.30F + danger * 0.25F) {
            return level.random.nextBoolean() ? Variant.RUNNER : Variant.SPITTER;
        }
        return Variant.SHAMBLER;
    }

    /** 造一只自研怪（变体装配 + 加入世界）；失败返回 null。供本系统/夜袭/召唤哨复用。
     *  全局血量乘数 {@link SixtySecondsBalance#MONSTER_HEALTH_GLOBAL_MULT} 在此统一施加（让所有怪更耐打）。 */
    public static SixtySecondsMonsterEntity createMonster(ServerLevel level, BlockPos spawn, Variant variant,
            double healthMult, double speedMult) {
        SixtySecondsMonsterEntity mob = net.exmo.sixty_seconds.registry.ModEntities.SIXTY_SECONDS_MONSTER.create(level);
        if (mob == null) {
            return null;
        }
        mob.setPos(spawn.getX() + 0.5D, spawn.getY(), spawn.getZ() + 0.5D);
        mob.applyVariant(variant, healthMult * SixtySecondsBalance.MONSTER_HEALTH_GLOBAL_MULT, speedMult);
        EncounterState.mark(level, mob);
        if (!level.addFreshEntity(mob)) return null;
        return mob;
    }

    /**
     * Boss 召唤小怪（也供 Boss 实体调用）：在锚点周围 2~6 格找落点。
     * 周围 16 格内的自研怪物 ≥ {@link SixtySecondsBalance#BOSS_MINION_CAP} 只时跳过召唤
     * （防止 Boss 无限堆小弟形成怪海）。
     */
    public static void spawnMinion(ServerLevel level, SixtySecondsBossEntity owner, Variant variant) {
        owner.queueMinion(variant);
    }

    public static void spawnMinionNow(ServerLevel level, SixtySecondsBossEntity owner, Variant variant) {
        BlockPos around = owner.blockPosition();
        // 周围怪物数量上限检查
        List<SixtySecondsMonsterEntity> nearby = level.getEntitiesOfClass(SixtySecondsMonsterEntity.class,
                new net.minecraft.world.phys.AABB(around).inflate(16), Entity::isAlive);
        if (nearby.size() >= SixtySecondsBalance.BOSS_MINION_CAP) {
            return;
        }
        BlockPos spot = findSpawnSpot(level, around, 2, 5, 3, 12, null, null);
        if (spot == null || SixtySecondsAreaLevels.isSafeZone(level, spot)
                || !EncounterState.inPatrol(owner, spot) || IslandEncounters.protectedWater(level, spot)
                || !level.getEntitiesOfClass(SixtySecondsMonsterEntity.class, new AABB(spot).inflate(0.5)).isEmpty()) return;
        var minion = createMonster(level, spot, variant, 1.0, 1.0);
        if (minion != null) {
            minion.getPersistentData().putUUID("60sSummoner", owner.getUUID());
            minion.getPersistentData().putLong("60sMinionExpires", level.getGameTime() + 1200);
            if (owner.isGarrisonBoss()) EncounterState.station(minion, owner.getRestrictCenter(), 48);
        }
    }

    // ── Boss ─────────────────────────────────────────────────────────────
    private static void tryNightBoss(ServerLevel level, SixtySecondsState.Data data) {
        if (LAST_BOSS_DAY.getOrDefault(level, 0) >= data.dayNumber) {
            return;
        }
        // 终焉之王（apex）：刷新不被任何情况阻挡，可与普通 Boss 共存——跳过活跃 Boss 锁与概率判定。
        boolean apex = !SixtySecondsManager.isEndless(level)
                && data.dayNumber >= SixtySecondsManager.totalDays(level);

        // 前三天是全局保护期：高危 4/5 级区域和岛屿仍由各自的区域系统负责 PVE，
        // 但全局夜袭 Boss 不应绕过保护期提前出现。
        if (!apex && data.dayNumber <= 3) {
            LAST_BOSS_DAY.put(level, data.dayNumber);
            return;
        }

        if (!apex) {
            // 普通 Boss：同一时间最多一只；若上一只还活着但已超 2 天存活上限，则强制消失并允许新 Boss。
            ActiveBoss rec = ACTIVE_BOSS.get(level);
            String slot = "night/" + level.dimension().location();
            if (rec == null && data.encounters.hasUUID(slot)
                    && level.getEntity(data.encounters.getUUID(slot)) instanceof SixtySecondsBossEntity restored) {
                rec = new ActiveBoss(restored.getUUID(), restored.getPersistentData().getInt(EncounterState.DAY));
                ACTIVE_BOSS.put(level, rec);
            }
            if (rec != null) {
                SixtySecondsBossEntity boss = level.getEntity(rec.id()) instanceof SixtySecondsBossEntity b
                        && b.isAlive() ? b : null;
                if (boss != null) {
                    if (data.dayNumber - rec.spawnDay() >= BOSS_MAX_LIFETIME_DAYS) {
                        boss.discard();          // 超期：直接消失
                        ACTIVE_BOSS.remove(level);
                    } else {
                        return;                  // 还在存活窗口内，本晚不再刷普通 Boss
                    }
                } else {
                    ACTIVE_BOSS.remove(level);   // 上一只已死/不存在
                }
            }

            int bossShift = SixtySecondsDifficulty.bossEarlyDayShift(SixtySecondsDifficulty.get(level));
            boolean guaranteed = data.dayNumber == 3 - bossShift
                    || data.dayNumber == 5 - bossShift
                    || data.dayNumber == 7 - bossShift;
            double chance = SixtySecondsBalance.BOSS_NIGHT_CHANCE
                    + SixtySecondsBalance.BOSS_NIGHT_CHANCE_PER_DAY * data.dayNumber;
            // 非保底日应用天数倍率（前两天 Boss 概率大幅降低）
            if (!guaranteed) {
                chance *= SixtySecondsBalance.bossSpawnDayMult(data.dayNumber);
            }
            // 怪物整体刷新频率 +30%（叠加在原有 +40% 之上）
            chance *= SixtySecondsBalance.MONSTER_SPAWN_FREQ_MULT;
            if (!guaranteed && level.random.nextDouble() >= chance) {
                return;
            }
        }

        // 落点：随机一个有锚点的队伍的探索区门外远处（20~36 格）；找不到落点则放弃本晚
        List<SixtySecondsState.TeamData> candidates = new ArrayList<>();
        for (SixtySecondsState.TeamData team : data.teams.values()) {
            if (SixtySecondsDefenseSystem.assaultAnchor(team) != null) {
                candidates.add(team);
            }
        }
        if (candidates.isEmpty()) {
            return;
        }
        SixtySecondsState.TeamData team = candidates.get(level.random.nextInt(candidates.size()));
        BlockPos anchor = SixtySecondsDefenseSystem.assaultAnchor(team);
        BlockPos spot = findSpawnSpot(level, anchor, 20, 17, 6, 32, team.searchZoneBox, data);
        if (spot == null) {
            spot = findSpawnSpot(level, anchor, 8, 8, 4, 16, team.searchZoneBox, data);
        }
        if (spot == null) {
            return;
        }
        int areaLevel = SixtySecondsAreaLevels.levelAt(level, spot);
        // 安全区（0 级）不刷 Boss——安全区是绝对和平区
        if (areaLevel <= 0) {
            return;
        }
        int bossLevel = Mth.clamp((data.dayNumber + 1) / 2 + (areaLevel - 1) / 2, 1,
                SixtySecondsBalance.BOSS_MAX_LEVEL);
        // apex 不进 ACTIVE_BOSS 全局锁，可与其它 Boss 并存；普通 Boss 进入锁并受 2 天上限约束。
        if (spawnBoss(level, spot, bossLevel, apex, pickBossVariantPublic(level.random, data.dayNumber), !apex) == null) return;
        LAST_BOSS_DAY.put(level, data.dayNumber);
    }

    /**
     * 按天数与随机权重抽取 Boss 变体。
     * 特殊变体仅在第 3 天及之后出现；越晚越多特殊 Boss。
     */
    public static SixtySecondsBossEntity.BossVariant pickBossVariantPublic(
            net.minecraft.util.RandomSource random, int dayNumber) {
        return pickBossVariant(random, dayNumber);
    }

    private static SixtySecondsBossEntity.BossVariant pickBossVariant(net.minecraft.util.RandomSource random, int dayNumber) {
        if (dayNumber < 3) {
            return SixtySecondsBossEntity.BossVariant.RAVAGER;
        }
        double dayBonus = SixtySecondsBalance.BOSS_VARIANT_DAY_BONUS * dayNumber;
        double r = random.nextDouble();
        double colW = SixtySecondsBalance.BOSS_VARIANT_COLOSSUS_WEIGHT * (1.0 + dayBonus);
        double necW = SixtySecondsBalance.BOSS_VARIANT_NECROMANCER_WEIGHT * (1.0 + dayBonus);
        double plaW = SixtySecondsBalance.BOSS_VARIANT_PLAGUEBEARER_WEIGHT * (1.0 + dayBonus);
        double speW = SixtySecondsBalance.BOSS_VARIANT_SPECTER_WEIGHT * (1.0 + dayBonus);
        double infW = dayNumber >= 4 ? SixtySecondsBalance.BOSS_VARIANT_INFERNO_WEIGHT * (1.0 + dayBonus) : 0;
        double frzW = dayNumber >= 4 ? SixtySecondsBalance.BOSS_VARIANT_FROSTBITE_WEIGHT * (1.0 + dayBonus) : 0;
        double swmW = dayNumber >= 5 ? SixtySecondsBalance.BOSS_VARIANT_SWARMKEEPER_WEIGHT * (1.0 + dayBonus) : 0;
        double stmW = dayNumber >= 5 ? SixtySecondsBalance.BOSS_VARIANT_STORMHERALD_WEIGHT * (1.0 + dayBonus) : 0;
        double vodW = dayNumber >= 6 ? SixtySecondsBalance.BOSS_VARIANT_VOIDWEAVER_WEIGHT * (1.0 + dayBonus) : 0;
        double acc = speW;
        if (r < acc) return SixtySecondsBossEntity.BossVariant.SPECTER;
        acc += plaW; if (r < acc) return SixtySecondsBossEntity.BossVariant.PLAGUEBEARER;
        acc += necW; if (r < acc) return SixtySecondsBossEntity.BossVariant.NECROMANCER;
        acc += colW; if (r < acc) return SixtySecondsBossEntity.BossVariant.COLOSSUS;
        acc += infW; if (r < acc) return SixtySecondsBossEntity.BossVariant.INFERNO;
        acc += frzW; if (r < acc) return SixtySecondsBossEntity.BossVariant.FROSTBITE;
        acc += swmW; if (r < acc) return SixtySecondsBossEntity.BossVariant.SWARMKEEPER;
        acc += stmW; if (r < acc) return SixtySecondsBossEntity.BossVariant.STORMHERALD;
        acc += vodW; if (r < acc) return SixtySecondsBossEntity.BossVariant.VOIDWEAVER;
        return SixtySecondsBossEntity.BossVariant.RAVAGER;
    }

    /** 生成普通尸潮领主（管理指令 {@code /60s boss} 默认）。 */
    public static SixtySecondsBossEntity spawnBoss(ServerLevel level, BlockPos pos, int bossLevel) {
        return spawnBoss(level, pos, bossLevel, false, SixtySecondsBossEntity.BossVariant.RAVAGER);
    }

    /** 生成 Boss（夜晚判定/管理指令共用）：全服播报坐标 + 音效。apex=终焉之王终极形态。 */
    public static SixtySecondsBossEntity spawnBoss(ServerLevel level, BlockPos pos, int bossLevel, boolean apex) {
        return spawnBoss(level, pos, bossLevel, apex,
                pickBossVariant(level.random, SixtySecondsState.get(level).dayNumber));
    }

    /** 生成指定变体 Boss。 */
    public static SixtySecondsBossEntity spawnBoss(ServerLevel level, BlockPos pos, int bossLevel,
            boolean apex, SixtySecondsBossEntity.BossVariant variant) {
        return spawnBoss(level, pos, bossLevel, apex, variant, true);
    }

    /**
     * 生成指定变体 Boss。{@code trackActive=true}（默认）登记进全局唯一锁 {@link #ACTIVE_BOSS}——
     * 夜晚判定/管理指令生成的「尸潮领主」最多同时一只；{@code trackActive=false} 不登记——
     * 供 4-5 星区域固定 Boss / 1-5 星「伤害 Boss」使用，它们可多只并存、不挤占夜晚 Boss 名额。
     */
    public static SixtySecondsBossEntity spawnBoss(ServerLevel level, BlockPos pos, int bossLevel,
            boolean apex, SixtySecondsBossEntity.BossVariant variant, boolean trackActive) {
        return spawnBoss(level, pos, bossLevel, apex, variant, trackActive, true);
    }

    /**
     * Creates a boss, optionally without a global announcement.  Area and
     * island garrison bosses are proximity-driven world content, so they must
     * not use the loud global boss-spawn notification.
     */
    public static SixtySecondsBossEntity spawnBoss(ServerLevel level, BlockPos pos, int bossLevel,
            boolean apex, SixtySecondsBossEntity.BossVariant variant, boolean trackActive,
            boolean announce) {
        SixtySecondsBossEntity boss = net.exmo.sixty_seconds.registry.ModEntities.SIXTY_SECONDS_BOSS.create(level);
        if (boss == null) {
            return null;
        }
        boss.setPos(pos.getX() + 0.5D, pos.getY(), pos.getZ() + 0.5D);
        boss.applyBossLevel(bossLevel, apex, variant);
        boss.refreshDimensions();
        boolean automatic = !announce || trackActive || apex;
        if (automatic && level.dimension() == SixtySeconds.OCEAN_DIMENSION
                && (IslandEncounters.protectedWater(level, pos) || OceanPopulation.hasMajorThreat(level, pos))) return null;
        if (automatic && (!level.hasChunksAt(boss.blockPosition().offset(-3, 0, -3), boss.blockPosition().offset(3, 0, 3))
                || !level.noCollision(boss, boss.getBoundingBox()))) return null;
        EncounterState.mark(level, boss);
        if (!level.addFreshEntity(boss)) return null;
        if (trackActive) {
            EncounterState.own(level, boss, "night/" + level.dimension().location());
            ACTIVE_BOSS.put(level, new ActiveBoss(boss.getUUID(), SixtySecondsState.get(level).dayNumber));
        }
        if (!announce) {
            return boss;
        }
        Component message;
        if (variant == SixtySecondsBossEntity.BossVariant.RAVAGER) {
            message = Component.translatable(apex
                    ? "message.sixty_seconds.sixty_seconds.boss_apex_spawned"
                    : "message.sixty_seconds.sixty_seconds.boss_spawned",
                    bossLevel, pos.getX(), pos.getY(), pos.getZ())
                    .withStyle(apex ? ChatFormatting.DARK_PURPLE : ChatFormatting.DARK_RED);
        } else {
            message = Component.translatable(apex
                    ? "message.sixty_seconds.sixty_seconds.boss_variant_apex_spawned"
                    : "message.sixty_seconds.sixty_seconds.boss_variant_spawned",
                    Component.translatable(variant.nameKey()), bossLevel,
                    pos.getX(), pos.getY(), pos.getZ())
                    .withStyle(apex ? ChatFormatting.DARK_PURPLE : ChatFormatting.DARK_RED);
        }
        for (ServerPlayer player : level.players()) {
            player.displayClientMessage(message, false);
            player.playNotifySound(SoundEvents.WITHER_SPAWN, SoundSource.HOSTILE, 0.7F, apex ? 0.5F : 0.75F);
        }
        return boss;
    }

    /**
     * Boss 死亡结算（Boss 实体 die 时回调）：全服播报（含击杀者）+ 丰厚掉落——
     * 按等级掷 {@code BOSS_LOOT_ROLLS_BASE + 每级加成} 件（高价值类别权重更高、按等级压平稀有度），
     * 外加保底废料与概率图纸。
     */
    public static void onBossDied(ServerLevel level, SixtySecondsBossEntity boss, DamageSource source) {
        ActiveBoss tracked = ACTIVE_BOSS.get(level);
        if (tracked != null && tracked.id().equals(boss.getUUID())) ACTIVE_BOSS.remove(level);
        String killer = source != null && source.getEntity() instanceof ServerPlayer player
                ? player.getGameProfile().getName() : null;
        Component message = killer == null
                ? Component.translatable("message.sixty_seconds.sixty_seconds.boss_died", boss.bossLevel())
                        .withStyle(ChatFormatting.GOLD)
                : Component.translatable("message.sixty_seconds.sixty_seconds.boss_killed",
                        boss.bossLevel(), killer).withStyle(ChatFormatting.GOLD);
        for (ServerPlayer player : level.players()) {
            player.displayClientMessage(message, false);
            player.playNotifySound(SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, SoundSource.PLAYERS, 0.6F, 1.0F);
        }
        // 掉落：加权类别 × N 件（等级越高件数越多、稀有物越容易）
        SixtySecondsLootTable table = SixtySecondsLootStore.get(level);
        int lvl = boss.bossLevel();
        int rolls = SixtySecondsBalance.BOSS_LOOT_ROLLS_BASE + SixtySecondsBalance.BOSS_LOOT_ROLLS_PER_LEVEL * lvl;
        // Lv1-3 掉落丰厚程度 -30%
        if (lvl <= 3) {
            rolls = (int) (rolls * 0.7);
        }
        // 稀有度压平：Boss 掉落用 lvl+2 压得更平，比同区域物资箱更容易出稀有物
        double exponent = SixtySecondsAreaLevels.lootExponent(
                Math.min(lvl + 2, SixtySecondsBalance.AREA_LEVEL_MAX));
        // 扩展掉落池：含高级类别 + 空投（权重偏向高价值）。
        // Lv1-3 奖励类型较少、空投权重降低（-30% 丰厚程度）。
        String[] pool;
        if (boss.isApex()) {
            // 终焉之王专属池：advanced_rare 占 3/10，大量高品质掉落
            pool = new String[] { "airdrop", "airdrop", "airdrop",
                    "advanced_rare", "advanced_rare", "advanced_rare",
                    "advanced_weapon", "advanced_tool", "advanced_medicine", "advanced_material" };
        } else if (lvl >= 4) {
            pool = new String[] { "airdrop", "airdrop", "airdrop", "airdrop",
                    "advanced_weapon", "advanced_rare",
                    "advanced_tool", "advanced_medicine", "advanced_material", "weapon" };
        } else if (lvl >= 3) {
            // Lv3: 5 类（空投×2/高级武器/高级材料/武器/药品/材料/食品）
            pool = new String[] { "airdrop", "airdrop",
                    "advanced_weapon", "advanced_material",
                    "weapon", "medicine", "material", "food" };
        } else if (lvl >= 2) {
            // Lv2: 5 类（空投×1/高级武器/武器/药品/材料/食品）
            pool = new String[] { "airdrop",
                    "advanced_weapon",
                    "weapon", "medicine", "material", "food" };
        } else {
            // Lv1: 4 类（空投×1/武器/药品/材料/食品）
            pool = new String[] { "airdrop",
                    "weapon", "medicine", "material", "food" };
        }
        for (int i = 0; i < rolls; i++) {
            String category = pool[level.random.nextInt(pool.length)];
            ItemStack stack = table.roll(category, level.random, exponent);
            if (!stack.isEmpty()) {
                dropAt(level, boss, stack);
            }
        }
        dropAt(level, boss, new ItemStack(net.exmo.sixty_seconds.registry.ModItems.SIXTY_SECONDS_SCRAP,
                (int) ((SixtySecondsBalance.BOSS_SCRAP_BASE + SixtySecondsBalance.BOSS_SCRAP_PER_LEVEL * lvl)
                        * (lvl <= 3 ? 0.7 : 1.0))));
        // ── 额外保底奖励（等级越高越多；Lv1-3 -30%）─────────────────
        // 弹药：4 + 4/级（TACZ 子弹，未装 TACZ 时降级为本模组弹药）
        dropAt(level, boss, taczAmmoDrop(level,
                (int) ((4 + 4 * lvl) * (lvl <= 3 ? 0.7 : 1.0))));
        // 高级材料：Lv2+ 钢材 ×2/级，Lv3+ 电子元件 ×1/级，Lv4+ 齿轮 ×1/级
        if (lvl >= 2) {
            dropAt(level, boss, new ItemStack(net.exmo.sixty_seconds.registry.ModItems.SIXTY_SECONDS_STEEL_INGOT,
                    (int) (2 * lvl * (lvl <= 3 ? 0.7 : 1.0))));
        }
        if (lvl >= 3) {
            dropAt(level, boss, new ItemStack(net.exmo.sixty_seconds.registry.ModItems.SIXTY_SECONDS_ELECTRONICS,
                    (int) (lvl * (lvl <= 3 ? 0.7 : 1.0))));
        }
        if (lvl >= 4) {
            dropAt(level, boss, new ItemStack(net.exmo.sixty_seconds.registry.ModItems.SIXTY_SECONDS_GEAR,
                    lvl));
        }
        // 终焉之王额外：大电池 ×2、合金板 ×2、全效补药 ×1
        if (boss.isApex()) {
            dropAt(level, boss, new ItemStack(net.exmo.sixty_seconds.registry.ModItems.SIXTY_SECONDS_BATTERY_LARGE,
                    2));
            dropAt(level, boss, new ItemStack(net.exmo.sixty_seconds.registry.ModItems.SIXTY_SECONDS_ALLOY_PLATE,
                    2));
            dropAt(level, boss, new ItemStack(net.exmo.sixty_seconds.registry.ModItems.SIXTY_SECONDS_OMNI_TONIC,
                    1));
        }
        // 蓝图概率：40% + 15%/级（原 35% + 15%/级；Lv1=55%, Lv3=85%, Lv5=115%）
        if (level.random.nextFloat() < 0.40F + 0.15F * lvl) {
            dropAt(level, boss, new ItemStack(net.exmo.sixty_seconds.registry.ModItems.SIXTY_SECONDS_BLUEPRINT));
        }
    }

    /**
     * 海洋霸主（titan）死亡结算：全服播报 + 与 Boss 同级别的丰厚掉落。
     * 海洋霸主不进入 ACTIVE_BOSS、且非终焉之王（无 apex 额外奖励），其余掉落规则与 onBossDied 一致。
     */
    public static void onOceanTitanDied(ServerLevel level, LivingEntity titan, int lvl, DamageSource source) {
        String killer = source != null && source.getEntity() instanceof ServerPlayer player
                ? player.getGameProfile().getName() : null;
        Component message = killer == null
                ? Component.translatable("message.sixty_seconds.ocean.titan_died", lvl).withStyle(ChatFormatting.GOLD)
                : Component.translatable("message.sixty_seconds.ocean.titan_killed_by", killer, lvl).withStyle(ChatFormatting.GOLD);
        for (ServerPlayer player : level.players()) {
            player.displayClientMessage(message, false);
            player.playNotifySound(SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, SoundSource.PLAYERS, 0.6F, 1.0F);
        }
        // 掉落：加权类别 × N 件（与 Boss 一致）
        SixtySecondsLootTable table = SixtySecondsLootStore.get(level);
        int rolls = SixtySecondsBalance.BOSS_LOOT_ROLLS_BASE + SixtySecondsBalance.BOSS_LOOT_ROLLS_PER_LEVEL * lvl;
        if (lvl <= 3) rolls = (int) (rolls * 0.7);
        double exponent = SixtySecondsAreaLevels.lootExponent(
                Math.min(lvl + 2, SixtySecondsBalance.AREA_LEVEL_MAX));
        String[] pool;
        if (lvl >= 4) {
            pool = new String[] { "airdrop", "airdrop", "airdrop", "airdrop",
                    "advanced_weapon", "advanced_rare",
                    "advanced_tool", "advanced_medicine", "advanced_material", "weapon" };
        } else if (lvl >= 3) {
            pool = new String[] { "airdrop", "airdrop",
                    "advanced_weapon", "advanced_material",
                    "weapon", "medicine", "material", "food" };
        } else if (lvl >= 2) {
            pool = new String[] { "airdrop",
                    "advanced_weapon",
                    "weapon", "medicine", "material", "food" };
        } else {
            pool = new String[] { "airdrop",
                    "weapon", "medicine", "material", "food" };
        }
        for (int i = 0; i < rolls; i++) {
            String category = pool[level.random.nextInt(pool.length)];
            ItemStack stack = table.roll(category, level.random, exponent);
            if (!stack.isEmpty()) dropAt(level, titan, stack);
        }
        dropAt(level, titan, new ItemStack(net.exmo.sixty_seconds.registry.ModItems.SIXTY_SECONDS_SCRAP,
                (int) ((SixtySecondsBalance.BOSS_SCRAP_BASE + SixtySecondsBalance.BOSS_SCRAP_PER_LEVEL * lvl)
                        * (lvl <= 3 ? 0.7 : 1.0))));
        dropAt(level, titan, taczAmmoDrop(level,
                (int) ((4 + 4 * lvl) * (lvl <= 3 ? 0.7 : 1.0))));
        if (lvl >= 2) {
            dropAt(level, titan, new ItemStack(net.exmo.sixty_seconds.registry.ModItems.SIXTY_SECONDS_STEEL_INGOT,
                    (int) (2 * lvl * (lvl <= 3 ? 0.7 : 1.0))));
        }
        if (lvl >= 3) {
            dropAt(level, titan, new ItemStack(net.exmo.sixty_seconds.registry.ModItems.SIXTY_SECONDS_ELECTRONICS,
                    (int) (lvl * (lvl <= 3 ? 0.7 : 1.0))));
        }
        if (lvl >= 4) {
            dropAt(level, titan, new ItemStack(net.exmo.sixty_seconds.registry.ModItems.SIXTY_SECONDS_GEAR, lvl));
        }
        if (level.random.nextFloat() < 0.40F + 0.15F * lvl) {
            dropAt(level, titan, new ItemStack(net.exmo.sixty_seconds.registry.ModItems.SIXTY_SECONDS_BLUEPRINT));
        }
    }

        private static ItemStack taczAmmoDrop(ServerLevel level, int count) {  
        var ammo = taczItem("tacz:ammo");  
        if (ammo == null) {  
            return new ItemStack(net.exmo.sixty_seconds.registry.ModItems.SIXTY_SECONDS_AMMO, count);  
        }  
        String[] ids = { "tacz:9mm", "tacz:22wmr", "tacz:12g", "tacz:762x39",  
                "tacz:5.56mm", "tacz:7.62mm" };  
        String ammoId = ids[level.random.nextInt(ids.length)];  
        ItemStack stack = new ItemStack(ammo, count); 
        var tag = new net.minecraft.nbt.CompoundTag();  
        tag.putString("AmmoId", ammoId);  
        stack.set(net.minecraft.core.component.DataComponents.CUSTOM_DATA,  
                net.minecraft.world.item.component.CustomData.of(tag));  
        return stack;  
    }  
    private static net.minecraft.world.item.Item taczItem(String id) {  
        var item = net.minecraft.core.registries.BuiltInRegistries.ITEM  
                .get(net.minecraft.resources.ResourceLocation.tryParse(id));  
        return item == net.minecraft.world.item.Items.AIR ? null : item;  
    }  

private static void dropAt(ServerLevel level, LivingEntity source, ItemStack stack) {
        double angle = level.random.nextDouble() * Math.PI * 2;
        double dist = level.random.nextDouble() * 1.5;
        ItemEntity drop = new ItemEntity(level,
                source.getX() + Math.cos(angle) * dist, source.getY() + 0.5, source.getZ() + Math.sin(angle) * dist,
                stack);
        drop.setDefaultPickUpDelay();
        level.addFreshEntity(drop);
    }

    // ── 哨戒炮：通电时自动射击范围内的怪 / 敌队玩家 ───────────────────────────
    private static void tickTurrets(ServerLevel level, SixtySecondsState.Data data, long now) {
        Map<BlockPos, Turret> turrets = TURRETS.get(level);
        if (turrets == null || turrets.isEmpty()) {
            return;
        }
        for (Map.Entry<BlockPos, Turret> entry : turrets.entrySet()) {
            Turret turret = entry.getValue();
            if (now < turret.nextFireTick) {
                continue;
            }
            SixtySecondsState.TeamData team = data.teams.get(turret.teamId);
            if (team == null || team.powerEndTick <= now) {
                continue; // 需供电（发电机烧燃料）
            }
            BlockPos pos = entry.getKey();
            Vec3 muzzle = Vec3.atCenterOf(pos).add(0, 0.6, 0);
            LivingEntity target = pickTurretTarget(level, turret, pos, muzzle);
            if (target == null) {
                continue;
            }
            turret.nextFireTick = now + SixtySecondsBalance.TURRET_COOLDOWN_TICKS;
            fireTurret(level, muzzle, target, turret);
        }
    }

    /** 目标优先级：最近的 60s 怪（含 Boss/低语怪/旧夜袭 tag）→ 最近的敌队玩家。 */
    private static LivingEntity pickTurretTarget(ServerLevel level, Turret turret, BlockPos pos, Vec3 muzzle) {
        double range = SixtySecondsBalance.TURRET_RANGE;
        AABB box = new AABB(pos).inflate(range);
        LivingEntity best = null;
        double bestDist = range * range;
        for (Mob mob : level.getEntitiesOfClass(Mob.class, box, m -> m.isAlive()
                && (m instanceof SixtySecondsMonsterEntity
                        || m.getTags().contains(SixtySecondsDefenseSystem.ASSAULT_TAG)
                        || m.getTags().contains(SixtySecondsWhisperSystem.WHISPER_TAG)))) {
            double dist = mob.distanceToSqr(muzzle.x, muzzle.y, muzzle.z);
            if (dist <= bestDist && hasLineOfSight(level, muzzle, mob)) {
                bestDist = dist;
                best = mob;
            }
        }
        if (best != null) {
            return best;
        }
        for (ServerPlayer player : level.players()) {
            if (!SixtySecondsMonsterEntity.isValidPrey(player)) {
                continue;
            }
            SixtySecondsStatsComponent stats = SixtySecondsStatsComponent.KEY.get(player);
            if (stats.teamId < 0 || stats.teamId == turret.teamId) {
                continue; // 只打敌队；无队伍（旁观等）不打
            }
            double dist = player.distanceToSqr(muzzle.x, muzzle.y, muzzle.z);
            if (dist <= bestDist && hasLineOfSight(level, muzzle, player)) {
                bestDist = dist;
                best = player;
            }
        }
        return best;
    }

    private static boolean hasLineOfSight(ServerLevel level, Vec3 from, LivingEntity target) {
        Vec3 to = target.getEyePosition();
        HitResult hit = level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE, target));
        return hit.getType() == HitResult.Type.MISS
                || hit.getLocation().distanceToSqr(to) < 1.0;
    }

    private static void fireTurret(ServerLevel level, Vec3 muzzle, LivingEntity target, Turret turret) {
        // 弹迹粒子 + 射击音
        Vec3 to = target.getEyePosition();
        Vec3 delta = to.subtract(muzzle);
        int steps = Math.max(2, (int) (delta.length() * 2));
        for (int i = 0; i <= steps; i++) {
            Vec3 point = muzzle.add(delta.scale(i / (double) steps));
            level.sendParticles(net.minecraft.core.particles.ParticleTypes.CRIT,
                    point.x, point.y, point.z, 1, 0, 0, 0, 0);
        }
        level.playSound(null, muzzle.x, muzzle.y, muzzle.z, SoundEvents.DISPENSER_LAUNCH,
                SoundSource.BLOCKS, 0.7F, 1.5F);
        if (target instanceof ServerPlayer player) {
            SixtySecondsHealthSystem.applyInjury(player, null, SixtySecondsBalance.TURRET_PLAYER_INJURY);
        } else {
            target.hurt(level.damageSources().generic(), SixtySecondsBalance.TURRET_MOB_DAMAGE);
        }
    }

    // ── 陷阱（尖刺/铁丝网）统一每秒结算：怪（含游荡怪）+ 敌队玩家 ─────────────────
    private static void tickTraps(ServerLevel level, SixtySecondsState.Data data) {
        Map<BlockPos, Float> traps = SixtySecondsDefenseSystem.traps(level);
        if (traps.isEmpty()) {
            return;
        }
        for (Map.Entry<BlockPos, Float> entry : traps.entrySet()) {
            BlockPos pos = entry.getKey();
            float damage = entry.getValue();
            int ownerTeam = SixtySecondsDefenseSystem.trapOwner(level, pos);
            AABB box = new AABB(pos);
            for (LivingEntity entity : level.getEntitiesOfClass(LivingEntity.class, box.inflate(0.1),
                    LivingEntity::isAlive)) {
                if (entity instanceof ServerPlayer player) {
                    // 对玩家：只伤敌队（放置队友免疫；未注册归属的模板陷阱伤所有非本队=-1 恒不匹配也生效）
                    if (!SixtySecondsMonsterEntity.isValidPrey(player)) {
                        continue;
                    }
                    int teamId = SixtySecondsStatsComponent.KEY.get(player).teamId;
                    if (ownerTeam >= 0 && teamId == ownerTeam) {
                        continue;
                    }
                    SixtySecondsHealthSystem.applyInjury(player, null,
                            Math.max(1, Math.round(damage * SixtySecondsBalance.TRAP_PLAYER_INJURY_MULT)));
                    player.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 30, 1,
                            false, false, false));
                } else if (entity instanceof Mob mob
                        && (mob instanceof SixtySecondsMonsterEntity
                                || mob.getTags().contains(SixtySecondsDefenseSystem.ASSAULT_TAG))) {
                    mob.hurt(level.damageSources().cactus(), damage);
                    mob.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 30, 1,
                            false, false, false));
                }
            }
        }
    }

    /** 附近玩家预警（actionbar + 低吼音效）。 */
    private static void alertNearby(ServerLevel level, BlockPos center, double radius, Component message) {
        for (ServerPlayer player : level.players()) {
            if (player.distanceToSqr(center.getX() + 0.5, center.getY() + 0.5, center.getZ() + 0.5)
                    <= radius * radius) {
                player.displayClientMessage(message, true);
                player.playNotifySound(SoundEvents.ZOMBIE_AMBIENT, SoundSource.HOSTILE, 0.9F, 0.6F);
            }
        }
    }

    /**
     * 锚点周围找可站立落点（与 {@code SixtySecondsDefenseSystem.findSpawnSpot} 同构）：
     * 距离 minDist~minDist+randDist-1、垂直 ±vertRange、attempts 次尝试；
     * zone/data 非空时约束「留在探索区盒内（XZ）、不落进任何队伍的家」。
     */
    public static BlockPos findSpawnSpot(ServerLevel level, BlockPos anchor, int minDist, int randDist,
            int vertRange, int attempts, AABB zone, SixtySecondsState.Data data) {
        for (int attempt = 0; attempt < attempts; attempt++) {
            double angle = level.getRandom().nextDouble() * Math.PI * 2;
            int dist = minDist + level.getRandom().nextInt(Math.max(1, randDist));
            int x = anchor.getX() + (int) Math.round(Math.cos(angle) * dist);
            int z = anchor.getZ() + (int) Math.round(Math.sin(angle) * dist);
            if (!level.hasChunk(x >> 4, z >> 4)) continue;
            for (int dy = vertRange; dy >= -vertRange; dy--) {
                BlockPos pos = new BlockPos(x, anchor.getY() + dy, z);
                if (level.getBlockState(pos).isAir() && level.getBlockState(pos.above()).isAir()
                        && level.getBlockState(pos.below()).isSolidRender(level, pos.below())
                        && isValidSpot(data, zone, pos)) {
                    return pos;
                }
            }
        }
        return null;
    }

    private static boolean isValidSpot(SixtySecondsState.Data data, AABB zone, BlockPos pos) {
        double cx = pos.getX() + 0.5;
        double cy = pos.getY() + 0.5;
        double cz = pos.getZ() + 0.5;
        if (zone != null && (cx < zone.minX || cx > zone.maxX || cz < zone.minZ || cz > zone.maxZ)) {
            return false;
        }
        if (data != null) {
            for (SixtySecondsState.TeamData team : data.teams.values()) {
                if (insideInflated(team.residentialBox, cx, cy, cz)
                        || insideInflated(team.shelterBox, cx, cy, cz)) {
                    return false;
                }
            }
        }
        return true;
    }

    private static boolean insideInflated(AABB box, double x, double y, double z) {
        return box != null && box.inflate(1, 2, 1).contains(x, y, z);
    }

    /** 局末清理：Boss/游荡怪按 tag 全图扫掉（实体自身 isActive 自毁是一重，这里兜底），哨戒炮/计时表清空。 */
    public static void reset(ServerLevel level) {
        List<Entity> toRemove = new ArrayList<>();
        for (var dimension : level.getServer().getAllLevels()) {
            if (dimension != level && dimension.dimension() != net.exmo.sixty_seconds.SixtySeconds.OCEAN_DIMENSION) continue;
            for (Entity entity : dimension.getAllEntities()) {
                if (entity.getTags().contains(SixtySecondsMonsterEntity.ADMIN_SPAWN_TAG)) continue;
                if (entity instanceof SixtySecondsMonsterEntity || entity.getTags().contains(SixtySecondsMonsterEntity.PVE_TAG)
                        || entity.getTags().contains(OceanCreatureSpawner.NATURAL_OCEAN_TAG)
                        || entity.getTags().contains(net.exmo.sixty_seconds.entity.SixtySecondsNpcEntity.PIRATE_BOAT_TAG)
                        || entity instanceof net.exmo.sixty_seconds.entity.SixtySecondsNpcEntity npc
                        && !npc.isEditorPreview() && npc.getVariant() == net.exmo.sixty_seconds.entity.SixtySecondsNpcEntity.Variant.PIRATE) {
                    toRemove.add(entity);
                }
            }
        }
        for (Entity entity : toRemove) {
            if (!entity.isRemoved()) {
                entity.discard();
            }
        }
        ACTIVE_BOSS.remove(level);
        TURRETS.remove(level);
        LAST_AMBIENT_CHECK.remove(level);
        LAST_BOSS_DAY.remove(level);
        PENDING_GUARANTEED.clear();
        LAST_GUARANTEED_DAY.clear();
        LAST_GUARANTEED_AREA_LEVEL.clear();
    }
}
