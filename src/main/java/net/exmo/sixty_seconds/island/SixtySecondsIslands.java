package net.exmo.sixty_seconds.island;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import net.exmo.sixty_seconds.SixtySecondsBalance;
import net.exmo.sixty_seconds.SixtySecondsMod;
import net.exmo.sixty_seconds.entity.SixtySecondsMonsterEntity;
import net.exmo.sixty_seconds.arena.SixtySecondsSearchZones;
import net.exmo.sixty_seconds.component.SixtySecondsStatsComponent;
import net.exmo.sixty_seconds.logic.SixtySecondsDifficulty;
import net.exmo.sixty_seconds.logic.SixtySecondsPveSystem;
import net.exmo.sixty_seconds.network.SixtySecondsSeaChartArrivalS2CPacket;
import net.exmo.sixty_seconds.network.SixtySecondsSeaChartPositionsS2CPacket;
import net.exmo.sixty_seconds.network.SixtySecondsSeaChartReturnCancelS2CPacket;
import net.exmo.sixty_seconds.network.SixtySecondsSeaChartReturnStartS2CPacket;
import net.exmo.sixty_seconds.network.SixtySecondsSeaChartS2CPacket;
import net.exmo.sixty_seconds.network.SixtySecondsSeaChartSailStartS2CPacket;
import net.exmo.sixty_seconds.state.SixtySecondsState;
import net.exmo.sixty_seconds.bridge.stubs.SubtitleCommand;
import net.exmo.sixty_seconds.bridge.fabric.UseItemCallback;
import net.exmo.sixty_seconds.bridge.fabric.ServerLivingEntityEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.AABB;
import net.exmo.sixty_seconds.SixtySeconds;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.Reader;
import net.exmo.sixty_seconds.util.AtomicFileStore;
import net.exmo.sixty_seconds.util.SaveIoQueue;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;

/**
 * 60s 海岛远征总控（指令开关，独立于对局；对局中提供玩法钩子）：
 * <ul>
 *   <li><b>生成/还原</b>：{@code /60s island start|stop} 异步建造/回滚整片群岛
 *       （{@link SixtySecondsIslandGenerator}）；元数据按维度落盘，兼容读取旧 {@code sixty_seconds_islands.json}。</li>
 *   <li><b>登岛提示</b>：踏上新岛 → SubTitle 报幕岛名+危险等级，4 级以上红色特别警报 + 音效；
 *       首次登岛为全队解锁该岛并刷一小队守岛怪。</li>
 *   <li><b>海图</b>：{@link SixtySecondsSeaChartS2CPacket} 把岛屿元数据（含解锁迷雾）同步给客户端
 *       SeaChartScreen；点击已解锁岛屿=扬帆（{@link #sail}）。</li>
 *   <li><b>情报解锁</b>：探索踏足 / 收音机侦听（{@link #tryRadioIntel}，每队每日一次）/
 *       每日事件（{@code SixtySecondsDailyEvents} 的 island_* 事件）三条途径点亮海图。</li>
 *   <li><b>等级联动</b>：{@code SixtySecondsAreaLevels.levelAt} 优先返回岛屿等级——物资箱稀有度
 *       与 PVE 游荡怪强度自动随岛等级缩放。</li>
 * </ul>
 */
public final class SixtySecondsIslands {

    public static final String LANG = SixtySecondsIsland.LANG;
    public static final String FILE_NAME = "sixty_seconds_islands.json";
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    /** 扬帆冷却（tick）。 */
    private static final int SAIL_COOLDOWN_TICKS = 20 * 10;
    /** 扬帆划船动画时长（tick）。 */
    public static final int SAIL_DURATION_TICKS = SixtySecondsBalance.ISLAND_SAIL_DURATION_TICKS;
    /** 登岛后禁止返航的锁定时长（tick）。 */
    private static final int LANDING_RETURN_LOCK_TICKS = SixtySecondsBalance.ISLAND_LANDING_RETURN_LOCK_TICKS;
    /** 收音机侦听到岛屿情报的概率（每队每日一次机会）。 */
    private static final double RADIO_INTEL_CHANCE = 0.45;
    /** 战斗状态持续 tick（受伤/攻击后 X 秒内视为战斗中）。 */
    private static final long COMBAT_TIMEOUT_TICKS = 20 * 5;
    /** 返回住所倒计时（10 秒）。 */
    public static final int RETURN_DURATION_TICKS = 20 * 10;
    /** 返回住所时需站在登岛点周围多少格以内。 */
    private static final double RETURN_NEARBY_RANGE = 16.0;
    /** 玩家间最小间隔（生成不同登岛落点时）。 */
    private static final int PLAYER_SPAWN_MIN_SEPARATION = 4;

    private static final Map<ServerLevel, Data> STATES = java.util.Collections.synchronizedMap(new WeakHashMap<>());

    private SixtySecondsIslands() {
    }

    /** 落盘部分（Gson）。 */
    public static class SaveData {
        public String dimension;
        public Long seed;
        // Gson 读取缺字段的旧群岛时为 0；仅首次创建的海洋启用新版。
        public int terrainVersion;
        public int oceanSeaY;
        public float evacuationChance;
        public boolean enabled = false;
        public List<SixtySecondsIsland> islands = new ArrayList<>();
        public List<OceanSiteKnowledge.Site> knownSites = new ArrayList<>();
        public Set<Long> surveyedChunks = new HashSet<>();

        /** Reject incomplete metadata before applying defaults, allowing backup recovery. */
        static SaveData parse(Gson gson, Reader reader) throws IOException {
            try {
                JsonObject object = gson.fromJson(reader, JsonObject.class);
                if (object == null || !object.has("enabled")
                        || !object.get("enabled").isJsonPrimitive()
                        || !object.getAsJsonPrimitive("enabled").isBoolean()
                        || !object.has("islands") || !object.get("islands").isJsonArray()) {
                    throw new IOException("Island metadata requires boolean enabled and array islands");
                }
                SaveData value = gson.fromJson(object, SaveData.class);
                if (value.islands == null || value.islands.contains(null)
                        || !Float.isFinite(value.evacuationChance) || value.knownSites==null || value.surveyedChunks==null
                        || value.surveyedChunks.contains(null) || value.knownSites.stream().anyMatch(s->s==null || !s.valid())) {
                    throw new IOException("Invalid island metadata values");
                }
                return value;
            } catch (RuntimeException e) {
                throw new IOException("Invalid island JSON", e);
            }
        }
    }

    /** 每世界运行态。 */
    public static final class Data {
        public final SaveData save = new SaveData();
        public boolean building = false;
        /** teamId → 已解锁岛 id（海图可见）。 */
        public final Map<Integer, Set<Integer>> teamUnlocked = new HashMap<>();
        /** teamId → 已亲自踏足的岛 id。 */
        public final Map<Integer, Set<Integer>> teamVisited = new HashMap<>();
        /** 玩家 → 当前所在岛 id（登岛沿检测）。 */
        public final Map<UUID, Integer> lastIsland = new HashMap<>();
        /** teamId → 已用收音机侦听情报的游戏日。 */
        public final Map<Integer, Integer> radioIntelDay = new HashMap<>();
        /** 玩家 → 扬帆冷却截止 tick。 */
        public final Map<UUID, Long> sailCooldown = new HashMap<>();
        /** 玩家 → 本次登岛的安全落点（每人不同）。 */
        public final Map<UUID, BlockPos> playerArrivalPositions = new HashMap<>();
        /** 玩家 → 最后一次受伤/攻击的 tick（用于脱战检测）。 */
        public final Map<UUID, Long> playerLastCombatTick = new HashMap<>();
        /** 玩家 → 返回住所预约截止 tick（倒计时中；0 或已过期=空闲）。 */
        public final Map<UUID, Long> playerReturningUntil = new HashMap<>();
        /** 玩家 → 扬帆去程预约（划船动画中；到期传送上岛）。 */
        public final Map<UUID, SailOrder> playerSailing = new HashMap<>();
        /** 玩家 → 登岛返航锁截止 tick：刚登岛的 30 秒内不许返航（{@link #LANDING_RETURN_LOCK_TICKS}）。 */
        public final Map<UUID, Long> playerReturnLockUntil = new HashMap<>();
        /** Radar scan leases. Dynamic snapshots are requested only after completed sweeps. */
        public final Set<UUID> chartWatchers = new HashSet<>();
        public final Map<UUID,Long> chartLease = new HashMap<>();
        /** 生成快照（还原用，仅本进程内存）。 */
        public final LinkedHashMap<BlockPos, SixtySecondsIslandGenerator.Snapshot> snapshots =
                new LinkedHashMap<>();
        private boolean loaded = false;
        private boolean migrateAfterLoad;
        OceanGeneration world;
        final OceanSiteKnowledge siteKnowledge=new OceanSiteKnowledge();
        final java.util.Queue<Long> siteSurveys=new java.util.concurrent.ConcurrentLinkedQueue<>();
        final Set<Long> queuedSiteSurveys=java.util.concurrent.ConcurrentHashMap.newKeySet();
        private volatile long savedSiteRevision;
        // 按维度随运行态回收。区块装饰可能并行，统计不参与抽签或存档。
        final java.util.concurrent.atomic.LongAdder generated = new java.util.concurrent.atomic.LongAdder();
        final java.util.concurrent.atomic.LongAdder generationNanos = new java.util.concurrent.atomic.LongAdder();
        final java.util.concurrent.atomic.LongAdder patrolPaths = new java.util.concurrent.atomic.LongAdder();
    }

    public static void recordStructureVisit(ServerPlayer player) {
        if(!SixtySeconds.isOcean(player.serverLevel())) return;
        var site=get(player.serverLevel()).siteKnowledge.entrance(player.blockPosition());
        if(site!=null) {
            net.exmo.sixty_seconds.logic.OceanVoyageProgress.note(player,"structure");
            net.exmo.sixty_seconds.logic.OceanVoyageProgress.note(player,"structure/"+site.template());
        }
    }
    public static BlockPos nearestRuin(ServerLevel level, BlockPos from) {
        return SixtySeconds.isOcean(level) ? get(level).siteKnowledge.nearest(from) : null;
    }
    public static BlockPos informationTarget(ServerLevel level,BlockPos from,int event) {
        return SixtySeconds.isOcean(level)?get(level).siteKnowledge.information(from,event):null;
    }
    static void recordSites(ServerLevel level,long chunk,List<RuinPlan> seabed,List<RuinPlan> land,OceanGeneration world) {
        var sites=new ArrayList<OceanSiteKnowledge.Site>();
        for(var plan:seabed) sites.add(OceanSiteKnowledge.describe(plan,world));
        for(var plan:land) sites.add(OceanSiteKnowledge.describe(plan,world));
        get(level).siteKnowledge.recordChunk(chunk,sites);
    }
    public static void queueSiteSurvey(ServerLevel level,long chunk) {
        if(!SixtySeconds.isOcean(level)) return;
        var data=get(level);
        if(!data.siteKnowledge.surveyed(chunk) && data.queuedSiteSurveys.add(chunk)) data.siteSurveys.add(chunk);
    }
    public static boolean siteSurveyPending(ServerLevel level,BlockPos from) {
        var data=get(level);
        for(long chunk:data.queuedSiteSurveys) {
            long dx=(long)net.minecraft.world.level.ChunkPos.getX(chunk)*16+8-from.getX();
            long dz=(long)net.minecraft.world.level.ChunkPos.getZ(chunk)*16+8-from.getZ();
            if(dx*dx+dz*dz<=800L*800) return true;
        }
        return false;
    }
    public static void tickSiteKnowledge(ServerLevel level) {
        if(!SixtySeconds.isOcean(level) || level.getGameTime()%20!=0) return;
        var data=get(level);
        for(int i=0;i<4;i++) {
            Long chunk=data.siteSurveys.poll();if(chunk==null) break;
            if(data.siteKnowledge.surveyed(chunk) || !level.hasChunk(net.minecraft.world.level.ChunkPos.getX(chunk),net.minecraft.world.level.ChunkPos.getZ(chunk))) {
                data.queuedSiteSurveys.remove(chunk);continue;
            }
            if(!OceanSiteSurveyor.submit(data.world,chunk,data.siteKnowledge,()->data.queuedSiteSurveys.remove(chunk))) {
                data.siteSurveys.add(chunk);break;
            }
        }
        if(level.getGameTime()%1200==0 && data.siteKnowledge.revision()!=data.savedSiteRevision) save(level,data);
    }
    public static void saveSiteKnowledge(ServerLevel level) {
        var data=STATES.get(level);if(data!=null && data.loaded && data.siteKnowledge.revision()!=data.savedSiteRevision) save(level,data);
    }
    public static void closeSiteKnowledge() {OceanSiteSurveyor.close();}

    public static void recordPatrolPath(ServerLevel level) {
        var data = STATES.get(level);
        if (data != null) data.patrolPaths.increment();
    }

    /** 仅管理员主动查看时统计正在模拟的实体，不加载额外区块。 */
    public static Component generationStats(ServerLevel level) {
        var data = get(level);
        int active = 0;
        for (var entity : level.getAllEntities()) {
            if (entity.isAlive() && level.isPositionEntityTicking(entity.blockPosition())) active++;
        }
        return Component.translatable("command.sixty_seconds.ocean.generation_stats", data.save.terrainVersion,
                data.generated.sum(), data.generationNanos.sum() / 1_000_000, data.patrolPaths.sum(),
                level.getChunkSource().getLoadedChunksCount(), active, OceanRuinPlanner.cacheSize(),
                String.format(java.util.Locale.ROOT, "%.2f", level.getServer().getAverageTickTimeNanos() / 1_000_000.0));
    }

    /** 一次在途的扬帆去程：目的岛、到期 tick、出发坐标（结算航程消耗用）。 */
    public record SailOrder(int islandId, long untilTick, BlockPos origin) {
    }

    public static synchronized Data get(ServerLevel level) {
        Data data = STATES.computeIfAbsent(level, ignored -> new Data());
        if (!data.loaded) {
            load(level, data);
            if (data.save.terrainVersion >= 1 && level.dimension().equals(SixtySeconds.OCEAN_DIMENSION)) {
                // 同一个新群岛的生成参数只读取一次，登岛、箱子和守卫查询不反复读配置文件。
                if (data.save.oceanSeaY <= 0) {
                    var configured = OceanGeneration.configured(level, true);
                    data.world = new OceanGeneration(level.getSeed(), configured.seaY(), configured.evacuationChance(), data.save.terrainVersion);
                    data.save.oceanSeaY = data.world.seaY();
                    data.save.evacuationChance = data.world.evacuationChance();
                } else {
                    data.world = new OceanGeneration(level.getSeed(), data.save.oceanSeaY, data.save.evacuationChance, data.save.terrainVersion);
                }
            }
            if (data.world == null && level.dimension() == SixtySeconds.OCEAN_DIMENSION) {
                data.world = OceanGeneration.configured(level, false);
            }
            data.siteKnowledge.load(data.save.knownSites,data.save.surveyedChunks);
            data.loaded = true;
            if (data.migrateAfterLoad) {
                data.migrateAfterLoad = false;
                save(level, data);
            }
        }
        return data;
    }

    public static boolean enabled(ServerLevel level) {
        return get(level).save.enabled;
    }

    /**
     * 海图是否允许扬帆传送与返航（按图配置 {@code seaChartTeleportEnabled}，默认<b>关</b>）。
     * 关闭时海图只是导航图——岛屿/庇护所/队友照常显示，但要自己乘船去、走门回家。
     */
    public static boolean teleportAllowed(ServerLevel level) {
        return net.exmo.sixty_seconds.config.SixtySecondsConfigStore.current(level)
                .map(config -> config.seaChartTeleportEnabled)
                .orElse(false);
    }

    /**
     * 海洋（海岛）维度专用：维度首次 tick 时若群岛尚未生成，则按海洋配置异步生成。
     * 使登岛检测、扬帆、返航等海岛远征玩法在该维度内开箱即用，与主世界对局互不干扰。
     */
    public static void ensureOceanStarted(ServerLevel level) {
        Data data = get(level);
        if (data.building || data.save.enabled) {
            return;
        }
        // 海洋维度：岛屿地形由 SixtySecondsOceanFeature 在区块生成阶段按 planRegion 确定性写入，
        // 这里只补齐玩法元数据（海图/登岛/返航）。扫描出生点周边若干区域一次性登记，
        // 与地形共用同一套 planRegion（同 seed/同坐标），保证海图与实地完全一致。
        OceanGeneration world = OceanGeneration.of(level);
        List<SixtySecondsIsland> all = new ArrayList<>();
        int scan = 3;
        for (int rx = -scan; rx <= scan; rx++) {
            for (int rz = -scan; rz <= scan; rz++) {
                all.addAll(SixtySecondsOceanWorldGen.planRegion(rx, rz, world));
            }
        }
        data.save.islands = all;
        data.save.enabled = true;
        save(level, data);
        syncChartAll(level);
    }

    /** {@code /60s sea_teleport off} 时把在途的扬帆/返航一并作废，并重发海图刷新客户端按钮态。 */
    public static void onTeleportToggled(ServerLevel level, boolean enabled) {
        Data data = STATES.get(level);
        if (data != null && !enabled) {
            for (ServerPlayer player : level.players()) {
                if (data.playerSailing.remove(player.getUUID()) != null
                        || data.playerReturningUntil.remove(player.getUUID()) != null) {
                    SixtySecondsSeaChartReturnCancelS2CPacket.send(player);
                    player.displayClientMessage(Component.translatable(LANG + "teleport_disabled")
                            .withStyle(ChatFormatting.YELLOW), true);
                }
            }
        }
        syncChartAll(level);
    }

    /** 坐标所在岛的危险等级；不在任何岛单元格内返回 0（{@code SixtySecondsAreaLevels} 反查用）。 */
    public static int levelAt(ServerLevel level, BlockPos pos) {
        Data data = STATES.get(level);
        if (data == null || !data.save.enabled) {
            return 0;
        }
        if (usesCoastline(level, data)) {
            var island = owner(level, pos);
            return island != null && island.inCell(pos) ? island.level : 0;
        }
        for (SixtySecondsIsland island : data.save.islands) {
            if (island.inCell(pos)) {
                return island.level;
            }
        }
        return 0;
    }

    private static boolean usesCoastline(ServerLevel level, Data data) {
        return data.save.terrainVersion >= 1 && level.dimension().equals(SixtySeconds.OCEAN_DIMENSION);
    }

    /** 拼坡只抬高已有陆地，不改变 columnAt 的归属。按坐标查询也覆盖初始海图之外的区域。 */
    public static SixtySecondsIsland owner(ServerLevel level, BlockPos pos) {
        int x = pos.getX(), z = pos.getZ();
        var islands = SixtySecondsOceanWorldGen.islandsForChunk(x, z, x, z, OceanGeneration.of(level));
        var column = SixtySecondsIslandGenerator.columnAt(islands, x, z);
        return column != null && column.isLand() ? column.island() : null;
    }

    public static boolean belongsTo(ServerLevel level, SixtySecondsIsland island, BlockPos pos) {
        if (!island.shaped) return island.isOnIsland(pos);
        var actual = owner(level, pos);
        return actual != null && actual.seed == island.seed && actual.centerX == island.centerX && actual.centerZ == island.centerZ;
    }

    /** 全群岛外包盒（扬帆后的活动限制盒；含所有单元格）。 */
    public static AABB regionBox(Data data) {
        AABB union = null;
        for (SixtySecondsIsland island : data.save.islands) {
            AABB cell = island.cellBox();
            union = union == null ? cell : union.minmax(cell);
        }
        return union;
    }

    // ── 注册（init 一次）：收音机侦听钩子 + 战斗追踪 ──────────────────────────

    public static void register() {
        UseItemCallback.EVENT.register((player, world, hand) -> {
            if (world instanceof ServerLevel serverLevel && player instanceof ServerPlayer serverPlayer
                    && player.getItemInHand(hand).getItem()
                            instanceof net.exmo.sixty_seconds.content.item.RadioItem) {
                tryRadioIntel(serverLevel, serverPlayer);
            }
            return InteractionResultHolder.pass(ItemStack.EMPTY);
        });

        // 战斗状态追踪：受伤/攻击时标记（用于脱战检测）
        ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, baseDamageTaken, damageTaken,
                blocked) -> {
            if (!blocked && entity instanceof ServerPlayer player) {
                markCombat(player);
            }
            // 攻击者也标记（如果伤害来源是玩家）
            if (source.getEntity() instanceof ServerPlayer attacker) {
                markCombat(attacker);
            }
        });
    }



    private static net.exmo.sixty_seconds.config.SixtySecondsConfig.Vec vec(int x, int y, int z) {
        return new net.exmo.sixty_seconds.config.SixtySecondsConfig.Vec(x, y, z);
    }

    private static void clearRuntime(Data data) {
        data.teamUnlocked.clear();
        data.teamVisited.clear();
        data.lastIsland.clear();
        data.radioIntelDay.clear();
        data.sailCooldown.clear();
        data.playerArrivalPositions.clear();
        data.playerLastCombatTick.clear();
        data.playerReturningUntil.clear();
        data.playerSailing.clear();
        data.playerReturnLockUntil.clear();
        data.chartWatchers.clear();
        data.chartLease.clear();
    }

    /** 开局钩子（{@code SixtySecondsManager.begin}）：清跨局解锁态，为每队默认解锁全部 1 级港湾岛。 */
    public static void onGameStart(ServerLevel level) {
        Data data = get(level);
        clearRuntime(data);
        if (!data.save.enabled) {
            return;
        }
        SixtySecondsState.Data state = SixtySecondsState.get(level);
        for (Integer teamId : state.teams.keySet()) {
            Set<Integer> unlocked = data.teamUnlocked.computeIfAbsent(teamId, ignored -> new HashSet<>());
            for (SixtySecondsIsland island : data.save.islands) {
                if (island.level <= 1) {
                    unlocked.add(island.id);
                }
            }
        }
    }

    /** 返回该维度当前所有岛屿（含等级、包围盒信息），供区域 Boss 系统枚举 4/5 星岛。 */
    public static List<SixtySecondsIsland> islandList(ServerLevel level) {
        Data data = STATES.get(level);
        if (data == null) return List.of();
        return data.save.islands;
    }

    // ── tick：登岛沿检测 + 返回住所倒计时完成（Manager DAY 相位每 tick 调，内部 10 tick 一次）──────────

    public static void tick(ServerLevel level) {
        Data data = STATES.get(level);
        if (data == null || !data.save.enabled || data.save.islands.isEmpty()
                || level.getGameTime() % 10 != 0) {
            return;
        }
        long now = level.getGameTime();

        // 扬帆去程倒计时：到期落地上岛（中断条件与返航一致——受伤即取消，防止用划船动画躲伤害）
        for (ServerPlayer player : level.players()) {
            SailOrder order = data.playerSailing.get(player.getUUID());
            if (order == null) {
                continue;
            }
            if (!canTravel(player) || isInCombat(player)) {
                data.playerSailing.remove(player.getUUID());
                SixtySecondsSeaChartReturnCancelS2CPacket.send(player);
                player.displayClientMessage(Component.translatable(LANG + "sail_cancelled_combat")
                        .withStyle(ChatFormatting.RED), true);
            } else if (now >= order.untilTick()) completeSail(player, order);
        }

        // 返回住所倒计时检查：到期执行传送，或被中断
        for (ServerPlayer player : level.players()) {
            Long returningUntil = data.playerReturningUntil.get(player.getUUID());
            if (returningUntil == null) {
                continue;
            }
            if(!canTravel(player) || isInCombat(player)) {
                cancelReturn(player,Component.translatable(LANG+"return_cancelled_combat").withStyle(ChatFormatting.RED));
            } else if (now >= returningUntil) {
                completeReturn(player);
            } else {
                // 中断检查：受伤则取消
                if (isInCombat(player)) {
                    cancelReturn(player,
                            Component.translatable(LANG + "return_cancelled_combat").withStyle(ChatFormatting.RED));
                    continue;
                }
                // 中断检查：离开登岛点太远
                BlockPos arrival = data.playerArrivalPositions.get(player.getUUID());
                if (arrival != null) {
                    double dx = player.getX() - (arrival.getX() + 0.5);
                    double dz = player.getZ() - (arrival.getZ() + 0.5);
                    if (dx * dx + dz * dz > RETURN_NEARBY_RANGE * RETURN_NEARBY_RANGE) {
                        cancelReturn(player,
                                Component.translatable(LANG + "return_cancelled_moved").withStyle(ChatFormatting.RED));
                    }
                }
            }
        }

        Set<BlockPos> checked = new HashSet<>();
        for (ServerPlayer player : level.players()) {
            if (player.isSpectator()) continue;
            BlockPos pos = player.blockPosition();
            SixtySecondsIsland current = null;
            if (usesCoastline(level, data)) {
                current = owner(level, pos);
                if (current != null && pos.getY() < current.seaY - 2) current = null;
            } else {
                for (SixtySecondsIsland island : data.save.islands) {
                    if (island.isOnIsland(pos)) {
                        current = island;
                        break;
                    }
                }
            }
            Integer lastId = data.lastIsland.get(player.getUUID());
            if (current == null) {
                data.lastIsland.remove(player.getUUID());
                continue;
            }
            if (now % 20 == 0 && SixtySecondsMonsterEntity.isValidPrey(player) && checked.add(current.dockPos())) {
                IslandEncounters.visit(level, current, player, data);
            }
            // Eligibility can change while waiting on the same island (new day, rescue, etc.).
            if((current.isEvacuation || current.type==SixtySecondsIsland.Type.EVACUATION) && tryEvacuate(level,player)) continue;
            if (lastId != null && lastId == current.id) {
                continue;
            }
            data.lastIsland.put(player.getUUID(), current.id);
            onLanded(level, data, player, current);
            net.exmo.sixty_seconds.logic.OceanPollutionSystem.landed(player, current);
        }

    }

    // ── 海图点位订阅（庇护所 + 队友；只在有人开着海图时推）──────────────────────

    /** Completed radar scan / screen close. No continuous position push. */
    public static void setChartWatching(ServerPlayer player, boolean watching) {
        Data data = get(player.serverLevel());
        if (watching) {
            if(net.exmo.sixty_seconds.content.item.SeaChartItem.radarCoolingDown(player)) return;
            if(SixtySeconds.isOcean(player.serverLevel()) && !player.isCreative() && SixtySecondsMonsterEntity.isValidPrey(player)) {
                var memory=net.exmo.sixty_seconds.logic.OceanVoyageProgress.memory(player.serverLevel(),net.exmo.sixty_seconds.logic.OceanEventDirector.teamKey(player));
                boolean changed=false;
                for(var island:data.save.islands) if(island.distSqr(player.getX(),player.getZ())<=512*512 && !memory.getBoolean("knownIsland/"+island.id)) {memory.putBoolean("knownIsland/"+island.id,true);changed=true;}
                if(changed) syncChart(player,false);
            }
            data.chartWatchers.add(player.getUUID());
            data.chartLease.put(player.getUUID(),(long)player.server.getTickCount()+220);
            SixtySecondsSeaChartPositionsS2CPacket.send(player);
        } else {
            if(data.chartWatchers.remove(player.getUUID()))
                net.exmo.sixty_seconds.content.item.SeaChartItem.startRadarCooldown(player);
            data.chartLease.remove(player.getUUID());
        }
    }

    /** Cheap lease cleanup, driven by server ticks even during timestop. */
    public static void tickChartWatchers(ServerLevel level) {
        Data data=STATES.get(level);long now=level.getServer().getTickCount();
        if (data==null || data.chartWatchers.isEmpty() || now % 100 != 0) {
            return;
        }
        data.chartWatchers.removeIf(uuid -> {
            ServerPlayer watcher = level.getServer().getPlayerList().getPlayer(uuid);
            if (watcher == null || watcher.serverLevel()!=level || now>data.chartLease.getOrDefault(uuid,0L)) {
                data.chartLease.remove(uuid);
                return true;
            }
            return false;
        });
    }

    static boolean evacuationEligible(boolean playing,int day,int total,boolean alive,boolean downed,boolean monster) {
        return playing && total>0 && day>=total && alive && !downed && !monster;
    }
    private static boolean tryEvacuate(ServerLevel level,ServerPlayer player) {
        var state=net.exmo.sixty_seconds.logic.EncounterState.data(level);
        var stats=SixtySecondsStatsComponent.KEY.get(player);
        int total=net.exmo.sixty_seconds.logic.SixtySecondsManager.totalDays(net.exmo.sixty_seconds.logic.EncounterState.source(level));
        if(!evacuationEligible(net.exmo.sixty_seconds.logic.EncounterState.playing(level),state.dayNumber,total,
                net.exmo.sixty_seconds.bridge.GameUtils.isPlayerAliveAndSurvival(player),stats.downed,stats.monster)
                || !state.teams.containsKey(stats.teamId) || !state.teams.get(stats.teamId).members.contains(player.getUUID())
                || state.helicopterEvacuated.contains(player.getUUID())) return false;
        state.helicopterEvacuated.add(player.getUUID());
        clearTravel(player);
        player.removeVehicle();
        player.setGameMode(net.minecraft.world.level.GameType.SPECTATOR);
        player.displayClientMessage(Component.translatable(LANG+"evac_success").withStyle(ChatFormatting.GREEN),false);
        level.getServer().getPlayerList().broadcastSystemMessage(Component.translatable(LANG+"evac_broadcast",player.getDisplayName()).withStyle(ChatFormatting.GOLD),false);
        return true;
    }

    static boolean travelEligible(boolean creative,boolean playing,boolean validPlayer,boolean registered) {
        return creative || playing && validPlayer && registered;
    }
    private static boolean canTravel(ServerPlayer player) {
        var game=net.exmo.sixty_seconds.logic.EncounterState.data(player.serverLevel());
        return travelEligible(player.isCreative(),net.exmo.sixty_seconds.logic.EncounterState.playing(player.serverLevel()),
                SixtySecondsMonsterEntity.isValidPrey(player),game.teams.values().stream().anyMatch(t->t.members.contains(player.getUUID())));
    }
    /** Disconnect/dimension change must not leave an overdue teleport waiting in another level. */
    public static synchronized void clearTravel(ServerPlayer player) {
        boolean canceled=false;
        for(var data:STATES.values()) {
            boolean sailing=data.playerSailing.remove(player.getUUID())!=null;
            boolean returning=data.playerReturningUntil.remove(player.getUUID())!=null;
            canceled|=sailing || returning;
            data.playerArrivalPositions.remove(player.getUUID());
            data.playerReturnLockUntil.remove(player.getUUID());
        }
        if(canceled) SixtySecondsSeaChartReturnCancelS2CPacket.send(player);
    }

    /** 登岛：SubTitle 报幕 + 高危警报 + 全队解锁 + 首登刷守岛怪 + 区域地图切到本岛。 */
    private static void onLanded(ServerLevel level, Data data, ServerPlayer player, SixtySecondsIsland island) {
        net.exmo.sixty_seconds.logic.OceanVoyageProgress.note(player,"island");
        if(island.type!=null) net.exmo.sixty_seconds.logic.OceanVoyageProgress.note(player,"island/"+island.type.name());
        if(island.type==SixtySecondsIsland.Type.NUCLEAR || island.type==SixtySecondsIsland.Type.QUARANTINE || island.type==SixtySecondsIsland.Type.OIL) net.exmo.sixty_seconds.logic.OceanVoyageProgress.note(player,"polluted");
        // 撤离点岛屿：不触发常规探岛流程（不刷守岛怪、不返航锁）；最后一天登岛即撤离
        if (island.isEvacuation || island.type == SixtySecondsIsland.Type.EVACUATION) {
            var state = net.exmo.sixty_seconds.logic.EncounterState.data(level);
            int total=net.exmo.sixty_seconds.logic.SixtySecondsManager.totalDays(net.exmo.sixty_seconds.logic.EncounterState.source(level));
            boolean lastDay = total > 0 && state.dayNumber >= total;
            SubtitleCommand.sendToPlayerTop(player,
                    Component.literal(island.name().getString()).withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD),
                    Component.translatable(LANG + (lastDay ? "evac_now" : "evac_wait"))
                            .withStyle(ChatFormatting.YELLOW),
                    90, false);
            return;
        }

        int lv = island.level;
        ChatFormatting nameColor = lv >= 4 ? ChatFormatting.RED : lv >= 3 ? ChatFormatting.GOLD
                : ChatFormatting.AQUA;
        Component main = island.name().copy().withStyle(nameColor, ChatFormatting.BOLD);
        // 危险等级按「星级对应的颜色」逐档上色（与星图 StarRegion.STAR_COLORS 完全一致：绿→青→金→橙→红）
        final int[] STAR_COLORS = {
                0xFF55CC55, 0xFF4AB8C0, 0xFFFFD700, 0xFFE07B39, 0xFFD94040
        };
        int subColor = STAR_COLORS[Math.max(0, Math.min(lv, STAR_COLORS.length) - 1)];
        Component sub = Component.translatable(LANG + "level", lv)
                .withColor(subColor);
        SubtitleCommand.sendToPlayerTop(player, main, sub, 90, false);
        // 登岛返航锁：上岛后 30 秒内不许返航——否则「扬帆→抓一箱→立刻撤」能把海岛刷成零风险自助餐。
        // 用 gameTime 时间戳记一次，到点自然失效（不 tick 递减、不同步；见 ai_doc.md）。
        data.playerReturnLockUntil.put(player.getUUID(), level.getGameTime() + LANDING_RETURN_LOCK_TICKS);
        if (lv >= 4) {
            // 高危岛特别提醒：追加红色警报字幕 + 阴森音效
            SubtitleCommand.sendToPlayerTop(player,
                    Component.translatable(LANG + "enter_danger").withStyle(ChatFormatting.DARK_RED,
                            ChatFormatting.BOLD),
                    Component.translatable(LANG + "enter_danger_sub").withStyle(ChatFormatting.RED),
                    70, false);
            player.playNotifySound(SoundEvents.ELDER_GUARDIAN_CURSE, SoundSource.HOSTILE, 0.8F, 0.85F);
        } else {
            player.playNotifySound(SoundEvents.EXPERIENCE_ORB_PICKUP, SoundSource.PLAYERS, 0.7F, 0.8F);
        }
        // 区域地图切到本岛单元格
        net.exmo.sixty_seconds.network.SixtySecondsMapZoneS2CPacket.ensureZone(
                player, island.cellBox(), island.dockPos(), false);
        // 全队解锁 + 踏足登记
        int teamId = SixtySecondsStatsComponent.KEY.get(player).teamId;
        if (teamId >= 0) {
            data.teamVisited.computeIfAbsent(teamId, ignored -> new HashSet<>()).add(island.id);
            net.exmo.sixty_seconds.logic.OceanVoyageProgress.memory(level,"t"+teamId).putBoolean("landedIsland/"+island.id,true);
            unlockForTeam(level, teamId, island,
                    Component.translatable(LANG + "unlocked_by_visit", island.name(), island.level));
        }
        if (island.hardcore && SixtySecondsPveSystem.pveEnabled(level)) {
            SubtitleCommand.sendToPlayerTop(player,
                    Component.translatable(LANG + "enter_hardcore").withStyle(ChatFormatting.DARK_RED, ChatFormatting.BOLD),
                    Component.translatable(LANG + "enter_hardcore_sub").withStyle(ChatFormatting.RED), 80, false);
        }
    }

    // ── 解锁（消息系统的统一出口）───────────────────────────────────────────

    /** 为一支队伍解锁一座岛：首次解锁时向全队播报 {@code message} 并重发海图。 */
    public static boolean unlockForTeam(ServerLevel level, int teamId, SixtySecondsIsland island,
            Component message) {
        Data data = get(level);
        net.exmo.sixty_seconds.logic.OceanVoyageProgress.memory(level,"t"+teamId).putBoolean("knownIsland/"+island.id,true);
        Set<Integer> unlocked = data.teamUnlocked.computeIfAbsent(teamId, ignored -> new HashSet<>());
        if (!unlocked.add(island.id)) {
            return false;
        }
        SixtySecondsState.TeamData team = SixtySecondsState.get(level).teams.get(teamId);
        if (team != null) {
            for (UUID uuid : team.members) {
                ServerPlayer member = level.getServer().getPlayerList().getPlayer(uuid);
                if (member != null) {
                    member.displayClientMessage(message.copy().withStyle(ChatFormatting.GOLD), false);
                    member.playNotifySound(SoundEvents.NOTE_BLOCK_CHIME.value(), SoundSource.PLAYERS,
                            0.8F, 1.4F);
                    syncChart(member, false);
                }
            }
        }
        return true;
    }

    /**
     * 情报解锁一座随机未解锁岛（收音机/每日事件共用）。返回解锁的岛，全部已解锁返回 null。
     * 低等级岛更容易被打听到（权重 = 6 - level）。
     */
    public static SixtySecondsIsland unlockRandomLocked(ServerLevel level, int teamId, String reasonKey) {
        Data data = get(level);
        if (!data.save.enabled) {
            return null;
        }
        Set<Integer> unlocked = data.teamUnlocked.computeIfAbsent(teamId, ignored -> new HashSet<>());
        List<SixtySecondsIsland> locked = new ArrayList<>();
        int totalWeight = 0;
        for (SixtySecondsIsland island : data.save.islands) {
            if (!unlocked.contains(island.id)) {
                locked.add(island);
                totalWeight += 6 - island.level;
            }
        }
        if (locked.isEmpty()) {
            return null;
        }
        int roll = level.random.nextInt(Math.max(1, totalWeight));
        SixtySecondsIsland picked = locked.get(locked.size() - 1);
        for (SixtySecondsIsland island : locked) {
            roll -= 6 - island.level;
            if (roll < 0) {
                picked = island;
                break;
            }
        }
        unlockForTeam(level, teamId, picked,
                Component.translatable(reasonKey, picked.name(), picked.level));
        return picked;
    }

    /** 每日事件效果入口：为该队解锁一座岛；没有可解锁的返回 false（事件文案自行兜底）。 */
    public static boolean intelEvent(ServerLevel level, SixtySecondsState.TeamData team) {
        return get(level).save.enabled
                && unlockRandomLocked(level, team.teamId, LANG + "unlocked_by_intel") != null;
    }

    /** 收音机侦听：海岛开启的对局中，每队每日一次机会，成功则解锁一座岛。 */
    private static void tryRadioIntel(ServerLevel level, ServerPlayer player) {
        Data data = STATES.get(level);
        boolean ocean = level.dimension() == SixtySeconds.OCEAN_DIMENSION;
        // 海洋维度没有对局进行中，但收音机侦听仍可用（按天推进无效时视为第 1 天）
        if (data == null || !data.save.enabled
                || (!SixtySecondsMod.isActive(level) && !ocean)) {
            return;
        }
        int teamId = SixtySecondsStatsComponent.KEY.get(player).teamId;
        if (teamId < 0) {
            return;
        }
        int day = SixtySecondsState.get(level).dayNumber;
        if (day <= 0) {
            // 海洋维度按天推进无效，使用第 1 天情报
            day = 1;
        }
        Integer lastDay = data.radioIntelDay.get(teamId);
        if (lastDay != null && lastDay >= day) {
            return; // 今天已侦听过，静默（对讲机原功能不受影响）
        }
        data.radioIntelDay.put(teamId, day);
        if (level.random.nextDouble() < RADIO_INTEL_CHANCE) {
            SixtySecondsIsland unlocked = unlockRandomLocked(level, teamId, LANG + "unlocked_by_radio");
            if (unlocked != null) {
                return;
            }
        }
        player.displayClientMessage(
                Component.translatable(LANG + "radio_noise").withStyle(ChatFormatting.GRAY), false);
        player.playNotifySound(SoundEvents.UI_BUTTON_CLICK.value(), SoundSource.PLAYERS, 0.4F, 0.6F);
    }

    // ── 扬帆 / 返航 ──────────────────────────────────────────────────────

    /**
     * 扬帆前往指定岛（海图点击/命令）：要求海岛开启、{@code sea_teleport} 开关打开、对局进行中、
     * 玩家已出门探索、目标岛已解锁、未处于战斗中。
     * <p>
     * 校验通过后<b>不立即传送</b>，而是启动 {@link #SAIL_DURATION_TICKS} 的划船去程动画
     * （与返航同一套演出），到期由 {@link #tick} 调 {@link #completeSail} 落地——
     * 出海是有过程的，点一下就瞬移到对岸没有代价感。创造模式跳过全部校验与动画，直接落地。
     * </p>
     */
    public static boolean quickSailAllowed(ServerPlayer player) { return player.isCreative(); }
    public static boolean radarReturnAllowed(ServerPlayer player) {
        return player.isCreative() || net.exmo.sixty_seconds.logic.OceanRoundContext.lockedRound(player)==null;
    }
    public static void sail(ServerPlayer player, int islandId) {
        if(!quickSailAllowed(player)) {player.displayClientMessage(Component.translatable("sea.radar.creative_only"),true);return;}
        if (!net.exmo.sixty_seconds.logic.RegionalWeatherDirector.checkRadar(player)) return;
        if(!canTravel(player)) return;
        ServerLevel level = player.serverLevel();
        Data data = get(level);
        boolean ocean = level.dimension() == SixtySeconds.OCEAN_DIMENSION;
        if (!data.save.enabled || data.building) {
            player.displayClientMessage(Component.translatable(LANG + "sail_unavailable")
                    .withStyle(ChatFormatting.RED), true);
            return;
        }
        SixtySecondsIsland island = byId(data, islandId);
        if (island == null) {
            return;
        }
        boolean creative = player.isCreative();
        if (creative) {
            // 创造=管理员巡查：不走动画/消耗，直接落地
            completeSail(player, new SailOrder(islandId, 0L, player.blockPosition().immutable()));
            return;
        }
        // sea_teleport 关闭 = 只能自己开船去，海图不提供扬帆；海洋维度内扬帆始终可用
        if (!teleportAllowed(level) && !ocean) {
            player.displayClientMessage(Component.translatable(LANG + "sail_teleport_disabled")
                    .withStyle(ChatFormatting.RED), true);
            return;
        }
        // 主世界要求「对局进行中且在搜索区」；海洋维度内身处即视为在外海探索
        if ((!SixtySecondsMod.isActive(level) && !ocean)
                || (!SixtySecondsSearchZones.isInSearchZone(player) && !ocean)) {
            player.displayClientMessage(Component.translatable(LANG + "sail_not_in_zone")
                    .withStyle(ChatFormatting.RED), true);
            return;
        }
        SixtySecondsStatsComponent stats = SixtySecondsStatsComponent.KEY.get(player);
        if (stats.downed) {
            return;
        }
        int teamId = stats.teamId;
        Set<Integer> unlocked = data.teamUnlocked.get(teamId);
        // 海洋维度内所有岛默认可达（无需先为某队解锁）；主世界仍需本队已解锁
        if (!ocean && (teamId < 0 || unlocked == null || !unlocked.contains(island.id))) {
            player.displayClientMessage(Component.translatable(LANG + "sail_locked")
                    .withStyle(ChatFormatting.RED), true);
            return;
        }
        long now = level.getGameTime();
        // 已在划船（去程或回程）中：不允许再点一次
        if (data.playerSailing.containsKey(player.getUUID())) {
            player.displayClientMessage(Component.translatable(LANG + "sail_already")
                    .withStyle(ChatFormatting.YELLOW), true);
            return;
        }
        Long returningUntil = data.playerReturningUntil.get(player.getUUID());
        if (returningUntil != null && now < returningUntil) {
            player.displayClientMessage(Component.translatable(LANG + "return_already")
                    .withStyle(ChatFormatting.YELLOW), true);
            return;
        }
        // 战斗中不许扬帆——否则划船动画就成了脱战外挂
        if (isInCombat(player)) {
            player.displayClientMessage(Component.translatable(LANG + "sail_in_combat")
                    .withStyle(ChatFormatting.RED), true);
            return;
        }
        Long cooldownEnd = data.sailCooldown.get(player.getUUID());
        if (cooldownEnd != null && now < cooldownEnd) {
            player.displayClientMessage(Component.translatable(LANG + "sail_cooldown",
                    (int) Math.ceil((cooldownEnd - now) / 20.0)).withStyle(ChatFormatting.YELLOW), true);
            return;
        }
        data.sailCooldown.put(player.getUUID(), now + SAIL_COOLDOWN_TICKS);

        // 记下出发点：到岸时按「出发点 → 登岛点」的水平距离结算航程消耗
        data.playerSailing.put(player.getUUID(),
                new SailOrder(islandId, now + SAIL_DURATION_TICKS, player.blockPosition().immutable()));
        SixtySecondsSeaChartSailStartS2CPacket.send(player, SAIL_DURATION_TICKS, islandId);
        level.playSound(null, player.blockPosition(), SoundEvents.BOAT_PADDLE_WATER, SoundSource.PLAYERS,
                0.8F, 1.0F);
        player.displayClientMessage(Component.translatable(LANG + "sail_started", island.name())
                .withStyle(ChatFormatting.AQUA), true);
    }

    /**
     * 扬帆到岸（由 {@link #tick} 倒计时触发，或创造模式直接调用）：
     * 生成<b>每人不同</b>的安全登岛落点、传送、把活动限制盒切成整片群岛（可乘船在岛间穿行）、
     * 同步登岛坐标给客户端海图，并结算本趟航程的污染与饱食/口渴消耗。
     */
    private static void completeSail(ServerPlayer player, SailOrder order) {
        if(!quickSailAllowed(player)) {clearTravel(player);return;}
        ServerLevel level = player.serverLevel();
        Data data = get(level);
        data.playerSailing.remove(player.getUUID());
        if(!canTravel(player) || !player.isCreative() && isInCombat(player) || !net.exmo.sixty_seconds.logic.RegionalWeatherDirector.checkRadar(player)) {
            SixtySecondsSeaChartReturnCancelS2CPacket.send(player);return;
        }
        SixtySecondsIsland island = byId(data, order.islandId());
        if (island == null) {
            return;
        }
        boolean creative = player.isCreative();

        BlockPos uniqueArrival = findUniqueArrivalSpot(level, data, island, player.getUUID());
        if (uniqueArrival == null) {
            player.displayClientMessage(Component.translatable(LANG + "sail_no_safe_landing").withStyle(ChatFormatting.RED), true);
            return;
        }
        player.teleportTo(level, uniqueArrival.getX() + 0.5D, uniqueArrival.getY(),
                uniqueArrival.getZ() + 0.5D, player.getYRot(), player.getXRot());
        data.playerArrivalPositions.put(player.getUUID(), uniqueArrival.immutable());

        AABB region = regionBox(data);
        if (!creative && region != null) {
            SixtySecondsSearchZones.updateConfine(player, region, uniqueArrival);
        }
        SixtySecondsSeaChartArrivalS2CPacket.send(player, uniqueArrival);

        if (!creative) {
            applyTripCost(player, order.origin(), uniqueArrival);
        }

        level.playSound(null, uniqueArrival, SoundEvents.BOAT_PADDLE_WATER, SoundSource.PLAYERS, 0.8F, 1.0F);
        player.displayClientMessage(Component.translatable(LANG + "sail_success", island.name())
                .withStyle(ChatFormatting.AQUA), true);
    }

    /**
     * 结算一趟航程（去程/回程各算一次）的代价：固定累积一点污染，
     * 并按<b>水平航距</b>线性折算饱食度与口渴值消耗（每 100 格的量见 {@code SixtySecondsBalance.ISLAND_TRIP_*}，
     * 各自封顶，防跨群岛长途一趟饿死）。四值均 clamp 到 0。
     */
    private static void applyTripCost(ServerPlayer player, BlockPos from, BlockPos to) {
        double dx = to.getX() - from.getX();
        double dz = to.getZ() - from.getZ();
        double distance = Math.sqrt(dx * dx + dz * dz);
        double per100 = distance / 100.0;
        int hunger = Math.min(SixtySecondsBalance.ISLAND_TRIP_HUNGER_CAP,
                (int) Math.ceil(per100 * SixtySecondsBalance.ISLAND_TRIP_HUNGER_PER_100_BLOCKS));
        int thirst = Math.min(SixtySecondsBalance.ISLAND_TRIP_THIRST_CAP,
                (int) Math.ceil(per100 * SixtySecondsBalance.ISLAND_TRIP_THIRST_PER_100_BLOCKS));

        SixtySecondsStatsComponent stats = SixtySecondsStatsComponent.KEY.get(player);
        stats.hunger = Math.max(0, stats.hunger - hunger);
        stats.thirst = Math.max(0, stats.thirst - thirst);
        int tripPollution = SixtySecondsDifficulty.scalePollutionGain(player.level(),
                SixtySecondsBalance.ISLAND_TRIP_POLLUTION);
        stats.pollution = Math.min(100, stats.pollution + tripPollution);
        stats.sync();

        player.displayClientMessage(Component.translatable(LANG + "trip_cost",
                (int) distance, hunger, thirst, tripPollution)
                .withStyle(ChatFormatting.GRAY), false);
    }

    /**
     * 为该玩家在此岛上找一个与其他玩家不同的安全登岛落点。
     * 在 dockPos 周围搜索，优先避开已被占用的坐标。
     */
    private static BlockPos findUniqueArrivalSpot(ServerLevel level, Data data, SixtySecondsIsland island,
            UUID playerUuid) {
        BlockPos dock = island.dockPos();
        RandomSource rng = RandomSource.create(level.random.nextLong() ^ playerUuid.hashCode());

        // 收集已被其他玩家占用的登岛落点
        Set<BlockPos> occupied = new HashSet<>();
        for (Map.Entry<UUID, BlockPos> entry : data.playerArrivalPositions.entrySet()) {
            if (!entry.getKey().equals(playerUuid)) {
                occupied.add(entry.getValue());
            }
        }

        if (island.shaped) {
            // 按离码头的距离找落脚面，先检查已生成的真实方块，避开水、岩浆、细雪及玩家改造的障碍。
            for (int radius = 0; radius <= 5; radius++) {
                for (int dx = -radius; dx <= radius; dx++) for (int dz = -radius; dz <= radius; dz++) {
                    if (Math.max(Math.abs(dx), Math.abs(dz)) != radius) continue;
                    BlockPos target = dock.offset(dx, 0, dz);
                    if (!belongsTo(level, island, target)) continue;
                    BlockPos safe = SixtySecondsSearchZones.findSafeSpot(level, target);
                    if (safeLanding(level, island, safe) && occupied.stream().noneMatch(p ->
                            safe.distSqr(p) < PLAYER_SPAWN_MIN_SEPARATION * PLAYER_SPAWN_MIN_SEPARATION)) return safe;
                }
            }
        }

        // 在 dockPos 周围搜索（±12 格随机偏移），优先找没人占用的安全点
        BlockPos best = null;
        for (int attempt = 0; attempt < 20; attempt++) {
            int dx = rng.nextIntBetweenInclusive(-12, 12);
            int dz = rng.nextIntBetweenInclusive(-12, 12);
            BlockPos candidate = dock.offset(dx, 0, dz);

            // 确保在岛上（有陆地）
            if (!island.isOnIsland(candidate)) {
                continue;
            }

            BlockPos safe = SixtySecondsSearchZones.findSafeSpot(level, candidate);
            if (safe == null || (island.shaped && !safeLanding(level, island, safe))) {
                continue;
            }

            // 检查与其他玩家落点的距离
            boolean tooClose = false;
            for (BlockPos occ : occupied) {
                if (safe.distSqr(occ) < PLAYER_SPAWN_MIN_SEPARATION * PLAYER_SPAWN_MIN_SEPARATION) {
                    tooClose = true;
                    break;
                }
            }

            if (!tooClose) {
                return safe;
            }
            if (best == null) {
                best = safe;
            }
        }

        // 兜底：找不到不冲突的点就用 dock 安全校正
        BlockPos fallback = best != null ? best : SixtySecondsSearchZones.findSafeSpot(level, dock);
        return !island.shaped || safeLanding(level, island, fallback) ? fallback : null;
    }

    private static boolean safeLanding(ServerLevel level, SixtySecondsIsland island, BlockPos pos) {
        if (pos == null || pos.getY() <= island.seaY || !belongsTo(level, island, pos)) return false;
        var floor = level.getBlockState(pos.below());
        return floor.isSolidRender(level, pos.below()) && !floor.is(Blocks.MAGMA_BLOCK)
                && !floor.is(Blocks.POWDER_SNOW) && level.getBlockState(pos).isAir() && level.getBlockState(pos.above()).isAir();
    }

    public static SixtySecondsIsland byId(Data data, int islandId) {
        for (SixtySecondsIsland island : data.save.islands) {
            if (island.id == islandId) {
                return island;
            }
        }
        return null;
    }

    // ── 战斗状态追踪 ─────────────────────────────────────────────────────

    /**
     * 标记玩家进入战斗（用于脱战检测）。
     * 在受伤/攻击事件中调用；战斗状态保持 {@link #COMBAT_TIMEOUT_TICKS} tick。
     */
    public static void markCombat(ServerPlayer player) {
        Data data = STATES.get(player.serverLevel());
        if (data == null) {
            return;
        }
        data.playerLastCombatTick.put(player.getUUID(), player.serverLevel().getGameTime());
    }

    /**
     * 检查玩家是否处于战斗中。
     */
    public static boolean isInCombat(ServerPlayer player) {
        Data data = STATES.get(player.serverLevel());
        if (data == null) {
            return false;
        }
        Long last = data.playerLastCombatTick.get(player.getUUID());
        if (last == null) {
            return false;
        }
        return (player.serverLevel().getGameTime() - last) < COMBAT_TIMEOUT_TICKS;
    }

    // ── 返回住所（新：脱战校验 + 位置校验 + 10s 划船动画）───────────

    /**
     * 客户端海图「返回住所」请求——由 {@code SixtySecondsSeaChartReturnC2SPacket} 触发。
     * <p>
     * 校验：1) 未处于战斗中；2) 玩家在登岛点附近（{@link #RETURN_NEARBY_RANGE} 格内）；
     * 3) 不处于冷却/倒计时中；4) 已在搜索区（出门探索状态）。
     * </p>
     * <p>
     * 校验通过后向客户端发送 {@link SixtySecondsSeaChartReturnStartS2CPacket}
     * 启动 10 秒划船动画；同时记录 {@code playerReturningUntil} 截止 tick。
     * 动画期间 tick 倒计时，到期后执行真正的传送回家。
     * </p>
     */
    public static void requestReturn(ServerPlayer player) {
        if(!radarReturnAllowed(player)) {player.displayClientMessage(Component.translatable("sea.radar.creative_only"),true);return;}
        if (!net.exmo.sixty_seconds.logic.RegionalWeatherDirector.checkRadar(player)) return;
        if(!canTravel(player)) return;
        ServerLevel level = player.serverLevel();
        Data data = get(level);
        boolean ocean = level.dimension() == SixtySeconds.OCEAN_DIMENSION;
        if (!data.save.enabled || data.building) {
            player.displayClientMessage(Component.translatable(LANG + "return_unavailable")
                    .withStyle(ChatFormatting.RED), true);
            return;
        }

        if(data.playerSailing.containsKey(player.getUUID()) || data.playerReturningUntil.containsKey(player.getUUID())) {
            player.displayClientMessage(Component.translatable(LANG+"return_already").withStyle(ChatFormatting.YELLOW),true);return;
        }
        if(isInCombat(player)) {
            player.displayClientMessage(Component.translatable(LANG+"return_in_combat").withStyle(ChatFormatting.RED),true);return;
        }
        var timing=returnTimingError(player,data);
        if(timing!=null) {player.displayClientMessage(timing,true);return;}
        // Retain unrestricted ocean return distance; a primary ocean round returns to its own shelter.
        if (ocean) {
            if(net.exmo.sixty_seconds.logic.EncounterState.source(level)==level && !player.isCreative()) {
                var team=SixtySecondsState.get(level).teams.get(SixtySecondsStatsComponent.KEY.get(player).teamId);
                if(team==null || team.shelterSpawn==null) {
                    player.displayClientMessage(Component.translatable(LANG+"return_unavailable"),true);return;
                }
            }
            long now = level.getGameTime();
            data.playerReturningUntil.put(player.getUUID(), now + RETURN_DURATION_TICKS);
            SixtySecondsSeaChartReturnStartS2CPacket.send(player, RETURN_DURATION_TICKS);
            level.playSound(null, player.blockPosition(), SoundEvents.BOAT_PADDLE_WATER,
                    SoundSource.PLAYERS, 0.8F, 1.0F);
            player.displayClientMessage(Component.translatable(LANG + "return_started")
                    .withStyle(ChatFormatting.AQUA), true);
            return;
        }

        // sea_teleport 关闭 = 海图不提供返航，得自己开船回去走门
        if (!player.isCreative() && !teleportAllowed(level)) {
            player.displayClientMessage(Component.translatable(LANG + "return_teleport_disabled")
                    .withStyle(ChatFormatting.RED), true);
            return;
        }

        // 必须在搜索区（出门探索状态）
        if (!SixtySecondsSearchZones.isInSearchZone(player)) {
            player.displayClientMessage(Component.translatable(LANG + "return_need_explore")
                    .withStyle(ChatFormatting.RED), true);
            return;
        }

        // 战斗状态检查
        if (isInCombat(player)) {
            player.displayClientMessage(Component.translatable(LANG + "return_in_combat")
                    .withStyle(ChatFormatting.RED), true);
            return;
        }

        // 登岛点位置检查
        BlockPos arrival = data.playerArrivalPositions.get(player.getUUID());
        if (arrival == null) {
            player.displayClientMessage(Component.translatable(LANG + "return_no_arrival")
                    .withStyle(ChatFormatting.RED), true);
            return;
        }
        double dx = player.getX() - (arrival.getX() + 0.5);
        double dz = player.getZ() - (arrival.getZ() + 0.5);
        if (dx * dx + dz * dz > RETURN_NEARBY_RANGE * RETURN_NEARBY_RANGE) {
            player.displayClientMessage(Component.translatable(LANG + "return_need_nearby")
                    .withStyle(ChatFormatting.RED), true);
            return;
        }

        // 是否已在返回倒计时中
        long now = level.getGameTime();
        Long returningUntil = data.playerReturningUntil.get(player.getUUID());
        if (returningUntil != null && now < returningUntil) {
            player.displayClientMessage(Component.translatable(LANG + "return_already")
                    .withStyle(ChatFormatting.YELLOW), true);
            return;
        }

        // 启动返回倒计时
        data.playerReturningUntil.put(player.getUUID(), now + RETURN_DURATION_TICKS);

        // 发 S2C 包启动客户端划船动画
        SixtySecondsSeaChartReturnStartS2CPacket.send(player, RETURN_DURATION_TICKS);

        // 播放划船音效
        level.playSound(null, player.blockPosition(), SoundEvents.BOAT_PADDLE_WATER,
                SoundSource.PLAYERS, 0.8F, 1.0F);

        player.displayClientMessage(Component.translatable(LANG + "return_started")
                .withStyle(ChatFormatting.AQUA), true);
    }

    static boolean returnTimingAllowed(long now,long landingLock,long exploreCooldown) {return now>=landingLock && now>=exploreCooldown;}
    private static Component returnTimingError(ServerPlayer player,Data data) {
        if(player.isCreative()) return null;
        long now=player.serverLevel().getGameTime(),lock=data.playerReturnLockUntil.getOrDefault(player.getUUID(),0L);
        long cooldown=SixtySecondsStatsComponent.KEY.get(player).exploreCooldownEndTick;
        if(returnTimingAllowed(now,lock,cooldown)) return null;
        return now<lock?Component.translatable(LANG+"return_landing_lock",(int)Math.ceil((lock-now)/20.0))
                :Component.translatable("message.sixty_seconds.sixty_seconds.return_cooldown",(int)Math.ceil((cooldown-now)/20.0));
    }
    static boolean withinReturnRange(double x,double z,BlockPos arrival) {
        if(arrival==null) return true;
        double dx=x-arrival.getX()-.5,dz=z-arrival.getZ()-.5;
        return dx*dx+dz*dz<=RETURN_NEARBY_RANGE*RETURN_NEARBY_RANGE;
    }
    /** Complete only after rechecking the final tick, including movement and newly applied locks. */
    private static void completeReturn(ServerPlayer player) {
        if(!radarReturnAllowed(player)) {clearTravel(player);return;}
        if(!canTravel(player) || isInCombat(player) || !net.exmo.sixty_seconds.logic.RegionalWeatherDirector.checkRadar(player)) {
            cancelReturn(player,Component.translatable(LANG+"return_unavailable"));return;
        }
        ServerLevel level = player.serverLevel();
        Data data = get(level);
        var timing=returnTimingError(player,data);
        if(timing!=null) {cancelReturn(player,timing);return;}
        if(!withinReturnRange(player.getX(),player.getZ(),data.playerArrivalPositions.get(player.getUUID()))) {
            cancelReturn(player,Component.translatable(LANG+"return_cancelled_moved"));return;
        }
        if(level.dimension()==SixtySeconds.OCEAN_DIMENSION
                && net.exmo.sixty_seconds.logic.EncounterState.source(level)==level && !player.isCreative()) {
            var team=SixtySecondsState.get(level).teams.get(SixtySecondsStatsComponent.KEY.get(player).teamId);
            if(team==null || team.shelterSpawn==null) {cancelReturn(player,Component.translatable(LANG+"return_unavailable"));return;}
        }

        // 清除本岛状态
        BlockPos origin = data.playerArrivalPositions.remove(player.getUUID());
        data.playerReturningUntil.remove(player.getUUID());
        data.playerReturnLockUntil.remove(player.getUUID());

        // 绕过归来冷却（已在 requestReturn 中校验过）
        SixtySecondsStatsComponent stats = SixtySecondsStatsComponent.KEY.get(player);
        stats.exploreCooldownEndTick = 0;
        stats.sync();

        // A primary ocean game owns its shelter here. Ordinary ocean expeditions keep their original exit.
        if (level.dimension() == SixtySeconds.OCEAN_DIMENSION) {
            boolean primary=net.exmo.sixty_seconds.logic.EncounterState.source(level)==level
                    && net.exmo.sixty_seconds.logic.EncounterState.playing(level);
            ServerLevel destination=primary?level:level.getServer().getLevel(Level.OVERWORLD);
            var team=SixtySecondsState.get(level).teams.get(stats.teamId);
            BlockPos home=primary && team!=null && team.shelterSpawn!=null?team.shelterSpawn
                    :destination!=null?destination.getSharedSpawnPos():player.blockPosition();
            if (origin == null) {
                origin = player.blockPosition();
            }
            if (destination != null) {
                BlockPos safe = SixtySecondsSearchZones.findSafeSpot(destination, home);
                SixtySecondsSearchZones.clearReturnEntry(player);
                player.removeVehicle();
                player.teleportTo(destination, safe.getX() + 0.5, safe.getY(), safe.getZ() + 0.5,
                        player.getYRot(), player.getXRot());
                if(primary && team!=null) {
                    net.exmo.sixty_seconds.network.SixtySecondsMapZoneS2CPacket.send(player,team.shelterBox,team.shelterSpawn,true);
                    player.removeEffect(net.exmo.sixty_seconds.registry.ModEffects.BREAK_IN_INTRUDER);
                }
            }
            if (!player.isCreative()) {
                applyTripCost(player, origin, home);
            }
            player.displayClientMessage(Component.translatable(LANG + "return_complete")
                    .withStyle(ChatFormatting.GREEN), true);
            return;
        }

        // 回程航距按「登岛点 → 本队庇护所」算（returnPlayer 的落点就是庇护所出生点）；
        // 拿不到队伍信息时退回玩家当前位置，至少不会算成 0 距离白嫖一趟
        SixtySecondsState.TeamData team = SixtySecondsState.get(level).teams.get(stats.teamId);
        BlockPos home = team != null && team.shelterSpawn != null ? team.shelterSpawn : player.blockPosition();
        if (origin == null) {
            origin = player.blockPosition();
        }

        // 走搜索区回家流程
        SixtySecondsSearchZones.returnPlayer(player);
        if (!player.isCreative()) {
            applyTripCost(player, origin, home);
        }

        player.displayClientMessage(Component.translatable(LANG + "return_complete")
                .withStyle(ChatFormatting.GREEN), true);
    }

    /**
     * 取消返回（受伤/离开登岛点/海图关停等原因）。
     */
    private static void cancelReturn(ServerPlayer player, Component reason) {
        ServerLevel level = player.serverLevel();
        Data data = get(level);
        data.playerReturningUntil.remove(player.getUUID());
        player.displayClientMessage(reason, true);
        // 通知客户端取消划船动画
        SixtySecondsSeaChartReturnCancelS2CPacket.send(player);
        // 播放取消音效
        level.playSound(null, player.blockPosition(), SoundEvents.UI_BUTTON_CLICK.value(),
                SoundSource.PLAYERS, 0.5F, 0.6F);
    }

    // ── 海图同步 ─────────────────────────────────────────────────────────

    /** 给一名玩家同步海图（openScreen=true 时客户端直接打开界面）。 */
    public static void syncChart(ServerPlayer player, boolean openScreen) {
        if(openScreen && net.exmo.sixty_seconds.content.item.SeaChartItem.radarCoolingDown(player)) return;
        SixtySecondsSeaChartS2CPacket.send(player, openScreen);
    }

    public static void syncChartAll(ServerLevel level) {
        for (ServerPlayer player : level.players()) {
            syncChart(player, false);
        }
    }

    // ── 落盘 ────────────────────────────────────────────────────────────

    private static Path path(ServerLevel level) {
        var dimension = level.dimension().location();
        return AtomicFileStore.dimensionFile(level.getServer().getWorldPath(LevelResource.ROOT),
                "sixty_seconds_islands", dimension.getNamespace(), dimension.getPath());
    }

    private static void load(ServerLevel level, Data data) {
        Path file = path(level);
        boolean legacy = !AtomicFileStore.exists(file);
        if (legacy) file = level.getServer().getWorldPath(LevelResource.ROOT).resolve(FILE_NAME);
        if (!AtomicFileStore.exists(file)) {
            if (level.dimension().equals(SixtySeconds.OCEAN_DIMENSION)) data.save.terrainVersion = SixtySecondsOceanWorldGen.CURRENT_VERSION;
            return;
        }
        try {
            SaveData loaded = AtomicFileStore.read(file, candidate -> {
                if (Files.size(candidate) > 32L * 1024 * 1024) throw new IOException("Island metadata too large");
                try (BufferedReader reader = Files.newBufferedReader(candidate, StandardCharsets.UTF_8)) {
                    return SaveData.parse(GSON, reader);
                }
            });
            String expected = level.dimension().location().toString();
            String owner = loaded.dimension != null ? loaded.dimension
                    : loaded.terrainVersion >= 1 ? SixtySeconds.OCEAN_DIMENSION.location().toString() : expected;
            if (legacy && loaded.dimension == null && loaded.terrainVersion == 0)
                SixtySeconds.LOGGER.warn("[60s] Legacy v0 islands have no dimension header, preserving their settings separately for {}", expected);
            if (legacy && !expected.equals(owner)) {
                if (level.dimension().equals(SixtySeconds.OCEAN_DIMENSION)) data.save.terrainVersion = SixtySecondsOceanWorldGen.CURRENT_VERSION;
                return;
            }
            if (!expected.equals(owner) || loaded.seed != null && loaded.seed != level.getSeed())
                throw new IOException("Island metadata belongs to another dimension or seed");
            if (loaded.terrainVersion > SixtySecondsOceanWorldGen.CURRENT_VERSION || loaded.terrainVersion < 0)
                throw new AtomicFileStore.UnsupportedFormatException("Unsupported terrain version " + loaded.terrainVersion);
            if (loaded != null) {
                // v12 changes island identity and footprint. Keep v11 worlds coherent with their existing chunks.
                data.save.terrainVersion = loaded.terrainVersion >= 11 ? loaded.terrainVersion : SixtySecondsOceanWorldGen.CURRENT_VERSION;
                data.save.oceanSeaY = loaded.oceanSeaY;
                data.save.evacuationChance = loaded.evacuationChance;
                data.save.enabled = loaded.enabled;
                data.save.islands = loaded.islands != null ? loaded.islands : new ArrayList<>();
                data.save.knownSites=loaded.knownSites;data.save.surveyedChunks=loaded.surveyedChunks;
                for (var island : data.save.islands) island.applyTerrainVersion(data.save.terrainVersion);
                data.migrateAfterLoad = legacy;
            }
        } catch (IOException | RuntimeException e) {
            SixtySeconds.LOGGER.warn("[60s] Failed to read {}: {}", FILE_NAME, e.toString());
            throw new IllegalStateException("Island metadata could not be recovered, refusing to regenerate with different terrain settings", e);
        }
    }

    public static void save(ServerLevel level, Data data) {
        Path file = path(level);
        var knowledge=data.siteKnowledge.snapshot();
        data.save.knownSites=knowledge.sites();data.save.surveyedChunks=knowledge.chunks();
        data.save.dimension = level.dimension().location().toString();
        data.save.seed = level.getSeed();
        byte[] snapshot = GSON.toJson(data.save).getBytes(StandardCharsets.UTF_8);
        data.savedSiteRevision=knowledge.revision();
        SaveIoQueue.submit(file, () -> AtomicFileStore.write(file, out -> out.write(snapshot)))
                .whenComplete((ok, error) -> {
                    if (error != null) {data.savedSiteRevision=-1;SixtySeconds.LOGGER.error("[60s] Failed to write island metadata {}", file, error);}
                });
    }
}
