package net.exmo.sixty_seconds.logic;

import net.exmo.sixty_seconds.entity.OceanCreatureEntity;
import net.exmo.sixty_seconds.island.OceanSeabedTerrain;
import net.exmo.sixty_seconds.island.OceanGeneration;
import net.exmo.sixty_seconds.entity.SixtySecondsMonsterEntity;
import net.exmo.sixty_seconds.island.IslandEncounters;
import net.exmo.sixty_seconds.Sixty_seconds;
import net.exmo.sixty_seconds.SixtySeconds;
import net.exmo.sixty_seconds.entity.OceanSeaMonsterEntity;
import net.exmo.sixty_seconds.entity.OceanSharkEntity;
import net.exmo.sixty_seconds.entity.OceanFloorMonsterEntity;
import net.exmo.sixty_seconds.entity.OceanFaunaEntity;
import net.exmo.sixty_seconds.entity.OceanTitanEntity;
import net.exmo.sixty_seconds.init.ModOceanEntities;
import net.exmo.sixty_seconds.registry.ModEntities;
import net.exmo.sixty_seconds.state.SixtySecondsState;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.MobSpawnType;
import net.exmo.sixty_seconds.registry.ModEffects;
import org.jetbrains.annotations.Nullable;


/**
 * 海洋生物刷新系统。
 *
 * <h3>鲨鱼（受控刷新，上限/节奏在本类内把关）</h3>
 * <p>{@code ocean_shark} 不再走 biome_modifier 的 add_spawns（自定义海洋生成器在
 * CHUNK_GENERATION 阶段会把鲨鱼刷在虚空 Y 并瞬间死亡）；改由本类在海洋维度
 * {@code tick} 内以受控概率刷新，数量上限与局部密度上限读取
 * {@code Sixty_seconds.SHARK_GLOBAL_CAP} / {@code SHARK_AREA_CAP} / {@code SHARK_AREA_RADIUS}，
 * 避免“一进海域就刷一大堆、数量无上限”。变体稀有度由实体 {@code finalizeSpawn} 内按天数随机决定。
 *
 * <h3>海怪 KRAKEN / SERPENT（手动刷，含出场特效）</h3>
 * <p>保留手动刷怪以维持播报/浓雾/音效等出场特效。</p>
 *
 * <h3>利维坦 LEVIATHAN（定时刷）</h3>
 * <p>仅当玩家处于<b>海洋维度</b>时，在游戏天数达到 {@link #LEVIATHAN_PERIOD_DAYS}（6）及其倍数天（6、12、18…）刷一只；
 * 与鲨鱼/海怪独立、不计入刷怪上限、可与其他 Boss 共存，优先刷在玩家附近海域。游戏开始首日（非倍数天）不会刷。</p>
 *
 * <h3>难度按天数比例递增</h3>
 * <p>基础概率 × dayRatio = 当前概率。dayRatio = currentDay / totalDays。
 * 前三天有额外压降（dayRatio × 0.3），保证前几天几乎不刷强怪。
 *
 * <h3>海怪出场特效</h3>
 * <ul>
 *   <li>全服金色播报</li>
 *   <li>附近玩家获得 {@code VISION_FOG} 浓雾效果（8s）</li>
 *   <li>深海守卫号角音效</li>
 *   <li>海浪粒子爆发</li>
 * </ul>
 */
public final class OceanCreatureSpawner {

    /** Natural ocean spawning is deliberately infrequent: one roll every
     * five minutes, with a hard three-refresh limit per game day. */
    public static final int CHECK_INTERVAL = 20 * 60 * 5;

    /** 利维坦（LEVIATHAN）固定刷新周期：仅在游戏天数为 {@code 6} 及其倍数（6、12、18…）时刷新（固定刷新，不计入深海 Boss 全局唯一限制）。 */
    public static final int LEVIATHAN_PERIOD_DAYS = 6;

    private static final int MAX_NEARBY_MONSTERS = 2;
    private static final double NEARBY_RADIUS = 64.0;
    private static final double MONSTER_FOG_RADIUS = 32.0; // 海怪浓雾作用半径
    private static final int FLOOR_MONSTER_AREA_CAP = 4;  // 海底小怪局部上限
    private static final int FAUNA_AREA_CAP = 5;          // 海洋生物群系（第二批次）局部上限
    private static final int TITAN_CAP = 1;               // 海洋霸主全局上限（同时最多 1 只）

    private static final int SPAWN_MIN_DIST = 14;
    private static final int SPAWN_MAX_DIST = 36;

    private OceanCreatureSpawner() {}

    static OceanSharkEntity.Variant naturalShark(OceanSharkEntity.Variant variant,int day,boolean lowCoast) {
        return day<=3 || lowCoast?OceanSharkEntity.Variant.REEF_SHARK:variant;
    }
    static OceanFaunaEntity.Variant naturalFauna(OceanFaunaEntity.Variant variant,int day) {
        // Keep the existing AI. Only weak fauna are admitted during early protection.
        return day<=3 && variant!=OceanFaunaEntity.Variant.STARFISH
                ?OceanFaunaEntity.Variant.SEAHORSE:variant;
    }

    static boolean habitatDue(net.minecraft.nbt.CompoundTag book, String key, int day, long now) {
        return book.getInt(key + "/day") != day
                && (!book.contains(key + "/attempt") || now - book.getLong(key + "/attempt") >= 200);
    }

    /** One small habitat encounter per visited 160-block area and day, shared by all players.
     * Boss rolls retain their independent five-minute schedule and original daily limits. */
    private static void tickHabitat(ServerLevel level, int day, long now) {
        var world = OceanGeneration.of(level);
        var book = EncounterState.book(level);
        if (OceanPopulation.count(level, OceanFloorMonsterEntity.class, false)
                + OceanPopulation.count(level, OceanFaunaEntity.class, false) >= 48) return;
        var random = level.getRandom();
        for (var player : level.players()) {
            if (!eligible(player, true) || !player.isEyeInFluid(FluidTags.WATER)
                    || !isNearSeafloor(level, player.blockPosition()) || OceanPopulation.hasMajorThreat(level, player.blockPosition())) continue;
            var type = OceanSeabedTerrain.pick(world, player.getBlockX(), player.getBlockZ());
            String key = "habitat/" + level.dimension().location() + "/" + Math.floorDiv(player.getBlockX(), 160)
                    + "/" + Math.floorDiv(player.getBlockZ(), 160) + "/" + type.name();
            if (!habitatDue(book, key, day, now)) continue;
            if (countNearby(level, player, OceanFloorMonsterEntity.class, NEARBY_RADIUS)
                    + countNearby(level, player, OceanFaunaEntity.class, NEARBY_RADIUS) >= 3) continue;
            book.putLong(key + "/attempt", now);
            BlockPos spot = findSeafloorSpot(level, player.blockPosition(), SPAWN_MIN_DIST, SPAWN_MAX_DIST, random);
            if (spot == null || OceanSeabedTerrain.pick(world, spot.getX(), spot.getZ()) != type) continue;
            Entity mob = day > 3 && random.nextInt(4) == 0
                    ? spawnFloorMonster(level, spot, random, true, OceanHabitatSpawns.floor(type, random.nextBoolean()))
                    : spawnOceanFauna(level, spot, random, true, OceanHabitatSpawns.fauna(type, random.nextBoolean()));
            if (mob != null) {
                book.putInt(key + "/day", day);
                return; // At most one arrival spawn per dimension and check.
            }
        }
    }

    static final int MAX_NATURAL_REFRESHES_PER_DAY = 3;
    public static final String NATURAL_OCEAN_TAG = "sixty_seconds_natural_ocean";

    static int usedToday(net.minecraft.nbt.CompoundTag book, String key, int day, long now) {
        if (book.contains(key + "/last") && now - book.getLong(key + "/last") < CHECK_INTERVAL) return -1;
        int used = book.getInt(key + "/day") == day ? book.getInt(key) : 0;
        return used >= MAX_NATURAL_REFRESHES_PER_DAY ? -1 : used;
    }

    static boolean leviathanDue(int today, int lastSpawn) {
        return today >= LEVIATHAN_PERIOD_DAYS && today % LEVIATHAN_PERIOD_DAYS == 0 && lastSpawn != today;
    }

    private static boolean eligible(ServerPlayer player, boolean ocean) {
        return SixtySecondsMonsterEntity.isValidPrey(player)
                && (ocean || net.exmo.sixty_seconds.arena.SixtySecondsSearchZones.isInSearchZone(player))
                && !SixtySecondsAreaLevels.isSafeZone(player.serverLevel(), player.blockPosition())
                && !IslandEncounters.protectedWater(player.serverLevel(), player.blockPosition());
    }

    public static void tick(ServerLevel level) {
        if(level.dimension()!=SixtySeconds.OCEAN_DIMENSION) return;
        if (level.players().isEmpty() || !EncounterState.playing(level)) return;
        var rules = EncounterState.rules(level);
        if (!rules.ocean() || !rules.pve()) return;
        var game = EncounterState.data(level);
        boolean inOcean = level.dimension() == SixtySeconds.OCEAN_DIMENSION;
        int dayNumber = game.dayNumber;
        var book = game.encounters;
        String key = "water/" + level.dimension().location();
        long now = level.getGameTime();
        if (inOcean && now % 100 == 0 && OceanGeneration.of(level).version() >= 8) tickHabitat(level, dayNumber, now);
        // 固定事件有自己的判定周期，不能被普通刷新次数或五分钟冷却阻塞。
        boolean event = inOcean && now % 200 == 0 && tickLeviathan(level, dayNumber, true);
        if (event) return;
        int used = usedToday(book, key, dayNumber, now);
        if (used < 0) return;
        var players = level.players().stream().filter(p -> eligible(p, inOcean)).toList();
        if (players.isEmpty()) return;
        book.putLong(key + "/last", now);
        book.putInt(key + "/day", dayNumber);
        double dayRatio = Math.min(1, (double) dayNumber / Math.max(1, rules.days()));
        boolean night = net.exmo.sixty_seconds.SixtySecondsDayCycle.isNight(game, now);

        // 前三天额外压降 ×0.3（保证前几天几乎不刷强怪）
        double earlyDayMult = dayNumber <= 3 ? 0.3 : 1.0;
        // 海怪基础概率
        double monsterBase = (night ? 0.012 : 0.002) * dayRatio * earlyDayMult;

        RandomSource random = level.getRandom();
        double spawnMult = net.exmo.sixty_seconds.traits.SixtySecondsTraitSystem.spawnMultiplier(level);

        int successfulRefreshes = 0;
        boolean spawnedSeaMonster = false;
        boolean reserveEvent = inOcean && leviathanDue(dayNumber, game.leviathanLastSpawnDay);
        boolean spawnedShark = false;

        boolean spawnedFloorMonster = false;
        boolean spawnedFauna = false;

        // 仅在自然抽签时遍历已加载海洋生物 UUID。
        int globalSharks = OceanPopulation.count(level, OceanSharkEntity.class, false);

        for (ServerPlayer player : players) {
            if (!isNearOpenWater(level, player.blockPosition())) {
                continue;
            }

            int nearbyMonsters = countNearby(level, player, OceanSeaMonsterEntity.class, NEARBY_RADIUS);

            // ── 海怪刷新（KRAKEN / SERPENT，含出场特效）───────────────────
            if (!spawnedSeaMonster && !reserveEvent && successfulRefreshes + used < MAX_NATURAL_REFRESHES_PER_DAY
                    && dayNumber > 3 && nearbyMonsters < MAX_NEARBY_MONSTERS
                    && random.nextDouble() < monsterBase * spawnMult) {
                BlockPos spot = findBossWaterSpot(level, player.blockPosition(),
                        SPAWN_MIN_DIST + 8, SPAWN_MAX_DIST + 12, random);
                if (spot != null) {
                    OceanSeaMonsterEntity monster = spawnSeaMonster(level, spot, random, dayRatio,
                            net.minecraft.util.Mth.clamp(1 + (int) (dayRatio * 4), 1,
                                    net.exmo.sixty_seconds.SixtySecondsBalance.BOSS_MAX_LEVEL), null, true);
                    if (monster != null) {
                        spawnedSeaMonster = true;
                        successfulRefreshes++;
                        announceSeaMonster(level, monster, player);
                    }
                }
            }

            // ── 鲨鱼刷新 ───────────────────────────────────────────────
            // 不再依赖 biome_modifier 的 add_spawns：自定义海洋生成器在 CHUNK_GENERATION
            // 阶段会把鲨鱼刷在虚空 Y 并瞬间“掉出世界”死亡，且每区块都刷 → 洪流。
            // 改为这里可控刷新：Y 由 findWaterSpot 保证落在真实水面，受总数/局部/天数约束。
            int areaSharks = countNearby(level, player, OceanSharkEntity.class, Sixty_seconds.SHARK_AREA_RADIUS);
            if (!spawnedShark && successfulRefreshes + used < MAX_NATURAL_REFRESHES_PER_DAY
                    && globalSharks < Sixty_seconds.SHARK_GLOBAL_CAP
                    && areaSharks < Sixty_seconds.SHARK_AREA_CAP
                    && random.nextDouble() < 0.35 * dayRatio * earlyDayMult * spawnMult) {
                BlockPos spot = findWaterSpot(level, player.blockPosition(),
                        SPAWN_MIN_DIST, SPAWN_MAX_DIST, random);
                if (spot != null) {
                    OceanSharkEntity shark = spawnShark(level, spot, random, dayRatio, true);
                    if (shark != null) {
                        spawnedShark = true;
                        successfulRefreshes++;
                    }
                }
            }
        }

        // ── 深海 Boss 刷新（ABYSS_KRAKEN / TRENCH_SERPENT / SUNKEN_LEVIATHAN）──
        // 规则：全局仅存在一个（所有深海 Boss 共享位置）；前三天不刷；一天至多尝试刷新一次；
        // 有概率（随难度/天数浮动，非必刷）；仅在玩家真正处于海里、贴海底时刷新（房子/庇护所内不刷）。
        if (inOcean && !reserveEvent) {
            SixtySecondsState.Data data = EncounterState.data(level);
            if (dayNumber > 3) {
                int deepSeaCount = OceanPopulation.count(level, OceanSeaMonsterEntity.class, true);
                boolean attemptedToday = data.deepSeaBossLastAttemptDay == dayNumber;
                if (successfulRefreshes + used < MAX_NATURAL_REFRESHES_PER_DAY
                        && deepSeaCount < 1 && !attemptedToday) {
                    ServerPlayer trigger = null;
                    for (ServerPlayer player : players) {
                        if (!player.isEyeInFluid(net.minecraft.tags.FluidTags.WATER)) continue; // 必须在水里，排除房子/庇护所
                        if (!isNearSeafloor(level, player.blockPosition()) || OceanPopulation.hasMajorThreat(level, player.blockPosition())) continue;
                        trigger = player;
                        break;
                    }
                    if (trigger != null) {
                        // 概率随天数（dayRatio）与难度/特质（spawnMult）浮动；非必刷
                        data.deepSeaBossLastAttemptDay = dayNumber;
                        double prob = 0.06 * dayRatio * earlyDayMult * spawnMult;
                        if (random.nextDouble() < prob) {
                            OceanSeaMonsterEntity boss = spawnSeafloorBoss(level, trigger.blockPosition(), random);
                            if (boss != null) {
                                successfulRefreshes++;
                                announceSeaMonster(level, boss, trigger);
                            }
                        }
                    }
                }
            }
        }

        // ── 海底小怪刷新（仅贴近海底的玩家附近触发，远离海底由实体自行消失）──
        for (ServerPlayer player : players) {
            if (!isNearSeafloor(level, player.blockPosition())) continue;
            int nearbyFloor = countNearby(level, player, OceanFloorMonsterEntity.class, NEARBY_RADIUS);
            if (!spawnedFloorMonster && successfulRefreshes + used < MAX_NATURAL_REFRESHES_PER_DAY
                    && nearbyFloor < FLOOR_MONSTER_AREA_CAP
                    && random.nextDouble() < 0.06 * dayRatio * earlyDayMult * spawnMult) {
                var dive = IslandEncounters.dive(level, player.blockPosition());
                OceanFloorMonsterEntity floorMonster = null;
                if (dive != null) {
                    var variant = dive.threat(random.nextBoolean());
                    floorMonster = spawnFloorMonster(level, dive.pos(), random, true, variant);
                    if (floorMonster != null) station(level, dive, floorMonster);
                }
                if (floorMonster == null) {
                    BlockPos spot = findSeafloorSpot(level, player.blockPosition(), SPAWN_MIN_DIST, SPAWN_MAX_DIST, random);
                    if (spot != null) floorMonster = spawnFloorMonster(level, spot, random, true, null);
                }
                if (floorMonster != null) {
                    spawnedFloorMonster = true;
                    successfulRefreshes++;
                }
            }
        }

        // ── 海洋生物群系（第二批次 10 变体）：水中自然刷新，与海底小怪共用上限口径 ──
        for (ServerPlayer player : players) {
            int nearbyFauna = countNearby(level, player, OceanFaunaEntity.class, NEARBY_RADIUS);
            if (!spawnedFauna && successfulRefreshes + used < MAX_NATURAL_REFRESHES_PER_DAY
                    && nearbyFauna < FAUNA_AREA_CAP
                    && random.nextDouble() < 0.05 * dayRatio * earlyDayMult * spawnMult) {
                var dive = isNearSeafloor(level, player.blockPosition()) ? IslandEncounters.dive(level, player.blockPosition()) : null;
                OceanFaunaEntity fauna = null;
                if (dive != null) {
                    fauna = spawnOceanFauna(level, dive.pos(), random, true,
                            random.nextBoolean() ? OceanFaunaEntity.Variant.JELLYFISH : OceanFaunaEntity.Variant.BARRACUDA);
                    if (fauna != null) station(level, dive, fauna);
                }
                if (fauna == null) {
                    BlockPos spot = findWaterSpot(level, player.blockPosition(), SPAWN_MIN_DIST, SPAWN_MAX_DIST, random);
                    if (spot != null) {
                        if (inOcean && isNearSeafloor(level, player.blockPosition())) {
                            BlockPos floorSpot = findSeafloorSpot(level, player.blockPosition(), SPAWN_MIN_DIST, SPAWN_MAX_DIST, random);
                            if (floorSpot != null) spot = floorSpot;
                        }
                        fauna = spawnOceanFauna(level, spot, random, true, null);
                    }
                }
                if (fauna != null) {
                    spawnedFauna = true;
                    successfulRefreshes++;
                }
            }
        }

        // ── 海洋霸主（10 个独立建模 Boss）：低概率、全局限 1 只 ──
        if (successfulRefreshes + used < MAX_NATURAL_REFRESHES_PER_DAY
                && !reserveEvent && dayNumber > 3 && OceanPopulation.count(level, OceanTitanEntity.class, false) < TITAN_CAP
                && random.nextDouble() < 0.0008 * dayRatio * earlyDayMult * spawnMult) {
            for (ServerPlayer player : players) {
                BlockPos spot = findBossWaterSpot(level, player.blockPosition(),
                        SPAWN_MIN_DIST + 8, SPAWN_MAX_DIST + 8, random);
                if (spot == null) continue;
                OceanTitanEntity.Variant[] vs = OceanTitanEntity.Variant.values();
                int lv = net.minecraft.util.Mth.clamp(1 + (int) (dayRatio * 4), 1,
                        net.exmo.sixty_seconds.SixtySecondsBalance.BOSS_MAX_LEVEL);
                var choice = vs[random.nextInt(vs.length)];
                if (inOcean && random.nextBoolean()) {
                    choice = switch (OceanSeabedTerrain.pick(OceanGeneration.of(level), spot.getX(), spot.getZ())) {
                        case CORAL_FIELD, SPONGE_BED -> OceanTitanEntity.Variant.CORAL_COLOSSUS;
                        case WRECK_FIELD, TRENCH -> OceanTitanEntity.Variant.WRECK_WRAITH;
                        default -> choice;
                    };
                }
                OceanTitanEntity titan = spawnTitan(level, spot, choice, lv, true);
                if (titan != null) {
                    successfulRefreshes++;
                    break;
                }
            }
        }
        book.putInt(key, Math.min(MAX_NATURAL_REFRESHES_PER_DAY, used + successfulRefreshes));
    }

    private static void station(ServerLevel level, IslandEncounters.Dive dive, OceanCreatureEntity mob) {
        EncounterState.book(level).putInt(dive.key(), EncounterState.data(level).dayNumber);
        EncounterState.station(mob, dive.pos(), 18);
        EncounterState.warnNearby(level, mob, "dive", 44);
    }

    /**
     * 利维坦（LEVIATHAN）固定刷新规则：
     * <ul>
     *   <li>仅在玩家处于<b>海洋维度</b>（{@code inOcean}）时才允许刷新；</li>
     *   <li>仅在游戏天数达到 {@link #LEVIATHAN_PERIOD_DAYS}（6）及其<b>倍数天</b>（6、12、18…）刷新，此前不刷；</li>
     *   <li>当天只刷新一次（记录 {@code leviathanLastSpawnDay}），避免一日内重复触发；</li>
     * </ul>
     * 与鲨鱼/海怪完全独立，不计入 {@code MAX_NEARBY_MONSTERS} 上限，同一片水域已有 Boss 时延后。
     * 优先刷新在最近存活玩家的附近开阔海域。
     *
     * @param dayNumber 当前由对局推进的游戏天数（SixtySecondsState.Data.dayNumber）
     * @param inOcean   当前维度是否为海洋维度（只有海洋维度才允许利维坦固定刷新）
     */
    private static boolean tickLeviathan(ServerLevel level, int dayNumber, boolean inOcean) {
        SixtySecondsState.Data data = EncounterState.data(level);
        if (data == null) return false;
        // ① 仅当玩家处于海洋维度时才允许利维坦固定刷新
        if (!inOcean) return false;
        if (!leviathanDue(dayNumber, data.leviathanLastSpawnDay)) return false;

        // 选最近存活玩家作为刷新锚点；无人则本轮跳过（等下次 tick）
        ServerPlayer target = null;
        double best = Double.MAX_VALUE;
        for (ServerPlayer player : level.players()) {
            if (!eligible(player, true) || OceanPopulation.hasMajorThreat(level, player.blockPosition())) continue;
            BlockPos anchor = level.getSharedSpawnPos();
            double d = player.distanceToSqr(anchor.getX() + 0.5D, anchor.getY(), anchor.getZ() + 0.5D);
            if (d < best) {
                best = d;
                target = player;
            }
        }
        if (target == null) return false;
        BlockPos spot = findBossWaterSpot(level, target.blockPosition(),
                36, 52, level.getRandom());
        if (spot == null) return false;
        OceanSeaMonsterEntity monster = ModOceanEntities.OCEAN_SEA_MONSTER.create(level);
        if (monster == null) return false;
        monster.moveTo(spot.getX() + 0.5, spot.getY(), spot.getZ() + 0.5,
                level.getRandom().nextFloat() * 360.0F, 0.0F);
        monster.applyVariant(OceanSeaMonsterEntity.Variant.LEVIATHAN);
        monster.finalizeSpawn(level, level.getCurrentDifficultyAt(spot), MobSpawnType.COMMAND, null);
        if (!OceanPopulation.spawn(level, monster, true)) return false;
        data.leviathanLastSpawnDay = dayNumber;
        announceSeaMonster(level, monster, target);
        return true;
    }

    // ══════════════════════════════════════════════════════════════
    //  鲨鱼生成
    // ══════════════════════════════════════════════════════════════

    @Nullable
    public static OceanSharkEntity spawnShark(ServerLevel level, BlockPos waterPos,
            RandomSource random, double dayRatio) {
        return spawnShark(level, waterPos, random, dayRatio, false);
    }

    static OceanSharkEntity spawnShark(ServerLevel level, BlockPos waterPos,
            RandomSource random, double dayRatio, boolean natural) {
        OceanSharkEntity shark = ModOceanEntities.OCEAN_SHARK.create(level);
        if (shark == null) {
            return null;
        }
        shark.moveTo(waterPos.getX() + 0.5, waterPos.getY(), waterPos.getZ() + 0.5,
                random.nextFloat() * 360.0F, 0.0F);

        // 变体概率随天数提升：前期只有小鲨，后期有大白鲨
        OceanSharkEntity.Variant variant;
        float r = random.nextFloat();
        if (r < 0.04 * dayRatio) {
            variant = OceanSharkEntity.Variant.MEGALODON; // 极低概率，随天数上升
        } else if (r < 0.07 + 0.12 * dayRatio) {
            variant = OceanSharkEntity.Variant.GREAT_WHITE;
        } else if (r < 0.18 + 0.20 * dayRatio) {
            variant = OceanSharkEntity.Variant.HAMMERHEAD;
        } else if (r < 0.40 + 0.20 * dayRatio) {
            variant = OceanSharkEntity.Variant.TIGER_SHARK;
        } else {
            variant = OceanSharkEntity.Variant.REEF_SHARK;
        }
        if (natural) variant = naturalShark(variant,EncounterState.data(level).dayNumber,IslandEncounters.lowCoast(level,waterPos));
        shark.applyVariant(variant);
        // 手动/指令来源用 COMMAND：直接完成 finalizeSpawn，保证指令必定生效
        shark.finalizeSpawn(level, level.getCurrentDifficultyAt(waterPos),
                MobSpawnType.COMMAND, null);
        if (!OceanPopulation.spawn(level, shark, natural)) return null;
        return shark;
    }

    // ══════════════════════════════════════════════════════════════
    //  海怪生成（KRAKEN / SERPENT；利维坦改由 tickLeviathan 定时刷）
    // ══════════════════════════════════════════════════════════════

    @Nullable
    public static OceanSeaMonsterEntity spawnSeaMonster(ServerLevel level, BlockPos waterPos,
            RandomSource random, double dayRatio, int bossLevel,
            @Nullable OceanSeaMonsterEntity.Variant forced) {
        return spawnSeaMonster(level, waterPos, random, dayRatio, bossLevel, forced, false);
    }

    static OceanSeaMonsterEntity spawnSeaMonster(ServerLevel level, BlockPos waterPos,
            RandomSource random, double dayRatio, int bossLevel,
            @Nullable OceanSeaMonsterEntity.Variant forced, boolean natural) {
        OceanSeaMonsterEntity monster = ModOceanEntities.OCEAN_SEA_MONSTER.create(level);
        if (monster == null) return null;
        monster.moveTo(waterPos.getX() + 0.5, waterPos.getY(), waterPos.getZ() + 0.5,
                random.nextFloat() * 360.0F, 0.0F);

        // forced != null 时按指定变体生成（指令召唤）；否则按 dayRatio 随机（自然刷新）
        OceanSeaMonsterEntity.Variant variant;
        if (forced != null) {
            variant = forced;
        } else if (random.nextFloat() < 0.20 + 0.15 * dayRatio) {
            variant = OceanSeaMonsterEntity.Variant.SERPENT;
        } else {
            variant = OceanSeaMonsterEntity.Variant.KRAKEN;
        }
        monster.applyVariant(variant, bossLevel);
        monster.finalizeSpawn(level, level.getCurrentDifficultyAt(waterPos),
                MobSpawnType.EVENT, null);
        if (!OceanPopulation.spawn(level, monster, natural)) return null;
        return monster;
    }

    // ══════════════════════════════════════════════════════════════
    //  海怪出场特效：浓雾 + 音乐 + 全图播报 + 文字提醒
    // ══════════════════════════════════════════════════════════════

    private static void announceSeaMonster(ServerLevel level, OceanSeaMonsterEntity monster,
            ServerPlayer triggeringPlayer) {
        String variantKey = monster.getVariant().nameKey();

        // ① 全服金色播报
        Component globalMsg = Component.translatable(
                "message.sixty_seconds.ocean.monster_spawned",
                Component.translatable(variantKey))
                .withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD);
        level.getServer().getPlayerList().broadcastSystemMessage(globalMsg, false);

        // ② 触发玩家个人文字警告（醒目红色）
        triggeringPlayer.displayClientMessage(
                Component.translatable("message.sixty_seconds.ocean.monster_sighted")
                        .withStyle(ChatFormatting.RED, ChatFormatting.BOLD), true);
        triggeringPlayer.displayClientMessage(
                Component.translatable("message.sixty_seconds.ocean.monster_warning")
                        .withStyle(ChatFormatting.DARK_RED), false);

        // ③ 浓雾：给附近所有玩家套 VISION_FOG（level=0 = 2格视野，8秒）
        for (ServerPlayer p : level.players()) {
            if (!p.isSpectator() && p.distanceToSqr(monster) < MONSTER_FOG_RADIUS * MONSTER_FOG_RADIUS) {
                // VISION_FOG amplifier 0 → 雾距 2 格（最强），时长 8 秒
                p.addEffect(new MobEffectInstance(ModEffects.VISION_FOG, 20 * 8, 0,
                        false, true, true));
                p.displayClientMessage(
                        Component.translatable("message.sixty_seconds.ocean.fog_warning")
                                .withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC), true);
            }
        }

        // ④ 吓人音效：对触发玩家播深海守卫警告
        triggeringPlayer.playNotifySound(SoundEvents.ELDER_GUARDIAN_AMBIENT,
                SoundSource.HOSTILE, 1.0F, 0.6F);
        // 第二声音效延迟（深沉的号角）
        level.getServer().tell(new net.minecraft.server.TickTask(20, () -> {
            if (monster.isAlive()) {
                for (ServerPlayer p : level.players()) {
                    if (!p.isSpectator() && p.distanceToSqr(monster) < 48.0 * 48.0) {
                        p.playNotifySound(SoundEvents.WARDEN_NEARBY_CLOSE,
                                SoundSource.HOSTILE, 0.4F, 0.3F);
                    }
                }
            }
        }));

        // ⑤ 海浪粒子爆发（在怪物位置）
        level.sendParticles(net.minecraft.core.particles.ParticleTypes.BUBBLE_COLUMN_UP,
                monster.getX(), monster.getY() + 2, monster.getZ(),
                40, 3.0, 1.5, 3.0, 0.05);
    }

    // ══════════════════════════════════════════════════════════════
    //  水域检测工具
    // ══════════════════════════════════════════════════════════════

    // ── 海底 Boss 相关工具 ──────────────────────────────────────────────

    public static boolean isNearSeafloor(ServerLevel level, BlockPos center) {
        if (!level.hasChunkAt(center) || !level.getFluidState(center).is(FluidTags.WATER)) return false;
        // Check the loaded floor, including rock groups and ruin decks, rather than only the noise prediction.
        for (int d = 1; d <= 18; d++) if (level.getBlockState(center.below(d)).isSolid()) return true;
        return false;
    }

    @Nullable
    private static OceanSeaMonsterEntity spawnSeafloorBoss(ServerLevel level, BlockPos anchor, RandomSource random) {
        BlockPos spawn = findSeafloorSpot(level, anchor, 32, 52, random);
        if (spawn == null) return null;
        OceanSeaMonsterEntity monster = ModOceanEntities.OCEAN_SEA_MONSTER.create(level);
        if (monster == null) return null;
        OceanSeaMonsterEntity.Variant[] seafloor = {
                OceanSeaMonsterEntity.Variant.ABYSS_KRAKEN,
                OceanSeaMonsterEntity.Variant.TRENCH_SERPENT,
                OceanSeaMonsterEntity.Variant.SUNKEN_LEVIATHAN };
        var habitat = OceanSeabedTerrain.pick(OceanGeneration.of(level), spawn.getX(), spawn.getZ());
        boolean trench = habitat == OceanSeabedTerrain.Type.TRENCH || habitat == OceanSeabedTerrain.Type.SINKHOLE;
        monster.applyVariant(seafloor[random.nextInt(trench && random.nextBoolean() ? 2 : 3)]);
        monster.moveTo(spawn.getX() + 0.5, spawn.getY(), spawn.getZ() + 0.5,
                random.nextFloat() * 360.0F, 0.0F);
        monster.finalizeSpawn(level, level.getCurrentDifficultyAt(spawn), MobSpawnType.EVENT, null);
        return OceanPopulation.spawn(level, monster, true) ? monster : null;
    }

    /** 在玩家脚下的海底附近生成一只随机海底小怪。 */
    @Nullable
    public static OceanFloorMonsterEntity spawnFloorMonster(ServerLevel level, BlockPos waterPos, RandomSource random) {
        return spawnFloorMonster(level, waterPos, random, false, null);
    }

    static OceanFloorMonsterEntity spawnFloorMonster(ServerLevel level, BlockPos waterPos, RandomSource random, boolean natural, OceanFloorMonsterEntity.Variant forced) {
        if(natural && EncounterState.data(level).dayNumber<=3) return null;
        OceanFloorMonsterEntity monster = ModEntities.OCEAN_FLOOR_MONSTER.create(level);
        if (monster == null) return null;
        OceanFloorMonsterEntity.Variant[] variants = OceanFloorMonsterEntity.Variant.values();
        if (forced == null && natural && level.dimension() == SixtySeconds.OCEAN_DIMENSION)
            forced = OceanHabitatSpawns.floor(OceanSeabedTerrain.pick(OceanGeneration.of(level), waterPos.getX(), waterPos.getZ()), random.nextBoolean());
        monster.applyVariant(forced != null ? forced : variants[random.nextInt(variants.length)]);
        monster.moveTo(waterPos.getX() + 0.5, waterPos.getY(), waterPos.getZ() + 0.5,
                random.nextFloat() * 360.0F, 0.0F);
        monster.finalizeSpawn(level, level.getCurrentDifficultyAt(waterPos), MobSpawnType.EVENT, null);
        if (!OceanPopulation.spawn(level, monster, natural)) return null;
        return monster;
    }

    /**
     * 生成海洋霸主（10 个独立建模 Boss 之一）。<b>生成方式与既有 Boss 一致</b>：
     * 全服播报坐标 + 音效 + {@code BossEvent} 血条登记。
     */
    @Nullable
    public static OceanTitanEntity spawnTitan(ServerLevel level, BlockPos pos,
                                              OceanTitanEntity.Variant variant, int bossLevel) {
        return spawnTitan(level, pos, variant, bossLevel, false);
    }

    static OceanTitanEntity spawnTitan(ServerLevel level, BlockPos pos,
                                              OceanTitanEntity.Variant variant, int bossLevel, boolean natural) {
        OceanTitanEntity titan = ModEntities.OCEAN_TITAN.create(level);
        if (titan == null) return null;
        titan.setPos(pos.getX() + 0.5D, pos.getY(), pos.getZ() + 0.5D);
        titan.applyVariant(variant, bossLevel);
        if (!OceanPopulation.spawn(level, titan, natural)) return null;

        // 血条由各实体自管理（见 OceanTitanEntity.bossEvent），此处只做世界播报
        net.minecraft.network.chat.Component message = net.minecraft.network.chat.Component
                .translatable("message.sixty_seconds.ocean.titan_awaken",
                        net.minecraft.network.chat.Component.translatable(variant.nameKey()),
                        bossLevel, pos.getX(), pos.getY(), pos.getZ());
        for (ServerPlayer player : level.players()) {
            player.displayClientMessage(message, false);
            player.playNotifySound(net.minecraft.sounds.SoundEvents.WITHER_SPAWN,
                    net.minecraft.sounds.SoundSource.HOSTILE, 0.7F, 0.75F);
        }
        return titan;
    }

    /** 海洋霸主血条现由各实体自行管理（见 OceanTitanEntity.bossEvent）。 */

    /**
     * 在给定水体位置生成一只<b>随机</b>海洋生物群系生物（第二批次 10 变体之一）。
     * 具体变体由指令侧通过 {@code applyVariant} 覆盖；自然刷新则在此随机挑选。
     */
    @Nullable
    public static OceanFaunaEntity spawnOceanFauna(ServerLevel level, BlockPos waterPos, RandomSource random) {
        return spawnOceanFauna(level, waterPos, random, false, null);
    }

    static OceanFaunaEntity spawnOceanFauna(ServerLevel level, BlockPos waterPos, RandomSource random, boolean natural, OceanFaunaEntity.Variant forced) {
        OceanFaunaEntity mob = ModEntities.OCEAN_FAUNA.create(level);
        if (mob == null) return null;
        OceanFaunaEntity.Variant[] variants = OceanFaunaEntity.Variant.values();
        if (forced == null && natural && level.dimension() == SixtySeconds.OCEAN_DIMENSION && isNearSeafloor(level, waterPos))
            forced = OceanHabitatSpawns.fauna(OceanSeabedTerrain.pick(OceanGeneration.of(level), waterPos.getX(), waterPos.getZ()), random.nextBoolean());
        var variant=forced != null ? forced : variants[random.nextInt(variants.length)];
        mob.applyVariant(natural?naturalFauna(variant,EncounterState.data(level).dayNumber):variant);
        mob.moveTo(waterPos.getX() + 0.5, waterPos.getY(), waterPos.getZ() + 0.5,
                random.nextFloat() * 360.0F, 0.0F);
        mob.finalizeSpawn(level, level.getCurrentDifficultyAt(waterPos), MobSpawnType.EVENT, null);
        if (!OceanPopulation.spawn(level, mob, natural)) return null;
        return mob;
    }

    /** 在玩家 XZ 附近找一块贴近海底的水方块位置。 */
    @Nullable
    private static BlockPos findSeafloorSpot(ServerLevel level, BlockPos anchor,
            int minDist, int maxDist, RandomSource random) {
        for (int attempt = 0; attempt < 12; attempt++) {
            double angle = random.nextDouble() * Math.PI * 2;
            double dist = minDist + random.nextDouble() * (maxDist - minDist);
            int x = anchor.getX() + (int) (Math.cos(angle) * dist);
            int z = anchor.getZ() + (int) (Math.sin(angle) * dist);
            if (!level.hasChunk(x >> 4, z >> 4)) continue;
            int floor;
            if (level.dimension() == SixtySeconds.OCEAN_DIMENSION) {
                floor = IslandEncounters.seabed(level, x, z);
            } else {
                floor = anchor.getY();
                while (floor > anchor.getY() - 20 && !level.getBlockState(new BlockPos(x, floor, z)).isSolid()) floor--;
                if (floor <= anchor.getY() - 20) continue;
            }
            for (int y = floor + 14; y >= floor - 2; y--) {
                var ground = new BlockPos(x, y, z);
                if (!level.getBlockState(ground).isSolid()) continue;
                BlockPos pos = ground.above(2);
                if (level.getFluidState(pos).is(FluidTags.WATER) && level.getFluidState(pos.above()).is(FluidTags.WATER)) return pos;
            }
        }
        return null;
    }

    private static boolean isNearOpenWater(ServerLevel level, BlockPos center) {
        for (int dx = -4; dx <= 4; dx += 2) {
            for (int dz = -4; dz <= 4; dz += 2) {
                BlockPos check = center.offset(dx * 8, 0, dz * 8);
                if (!level.hasChunkAt(check)) continue;
                BlockPos surface = findWaterSurface(level, check);
                if (surface != null) return true;
            }
        }
        return false;
    }

    @Nullable
    public static BlockPos findWaterSpot(ServerLevel level, BlockPos near,
            int minDist, int maxDist, RandomSource random) {
        for (int attempt = 0; attempt < 12; attempt++) {
            double angle = random.nextDouble() * Math.PI * 2;
            double dist = minDist + random.nextDouble() * (maxDist - minDist);
            int x = near.getX() + (int) (Math.cos(angle) * dist);
            int z = near.getZ() + (int) (Math.sin(angle) * dist);
            if (!level.hasChunkAt(new BlockPos(x, near.getY(), z))) continue;
            BlockPos surface = findWaterSurface(level, new BlockPos(x, near.getY(), z));
            if (surface != null) return surface;
        }
        return null;
    }

    /** Returns a submerged position for large bosses, rather than the first
     * water block directly under the surface.  This prevents their feet from
     * being placed at the surface while the hitbox visibly hangs in air. */
    @Nullable
    private static BlockPos findBossWaterSpot(ServerLevel level, BlockPos near,
            int minDist, int maxDist, RandomSource random) {
        for (int attempt = 0; attempt < 12; attempt++) {
            BlockPos surface = findWaterSpot(level, near, minDist, maxDist, random);
            if (surface == null) return null;
            BlockPos submerged = surface.below(3);
            if (level.getFluidState(submerged).is(FluidTags.WATER)
                    && level.getFluidState(submerged.above()).is(FluidTags.WATER)
                    && level.getFluidState(submerged.below()).is(FluidTags.WATER)) {
                return submerged;
            }
        }
        return null;
    }

    @Nullable
    private static BlockPos findWaterSurface(ServerLevel level, BlockPos column) {
        int surfaceY = level.dimension() == SixtySeconds.OCEAN_DIMENSION ? OceanGeneration.of(level).seaY() : column.getY();
        int startY = surfaceY + 6;
        int endY = surfaceY - 8;
        for (int y = startY; y >= endY; y--) {
            BlockPos pos = new BlockPos(column.getX(), y, column.getZ());
            if (!level.getFluidState(pos).is(FluidTags.WATER)) continue;
            boolean surface = level.getBlockState(pos.above()).isAir()
                    && level.getBlockState(pos.above(2)).isAir();
            boolean deep = level.getFluidState(pos.below()).is(FluidTags.WATER)
                    && level.getFluidState(pos.below(2)).is(FluidTags.WATER)
                    && level.getFluidState(pos.below(3)).is(FluidTags.WATER);
            if (surface && deep) return pos;
            break;
        }
        return null;
    }

    @SuppressWarnings("unchecked")
    private static <T extends net.minecraft.world.entity.Entity> int countNearby(
            ServerLevel level, ServerPlayer player, Class<T> clazz, double radius) {
        int count = 0;
        for (T e : level.getEntitiesOfClass(clazz, player.getBoundingBox().inflate(radius))) {
            if (e.isAlive()) count++;
        }
        return count;
    }

}
