package net.exmo.sixty_seconds.logic;

import net.exmo.sixty_seconds.island.IslandEncounters;
import net.exmo.sixty_seconds.SixtySeconds;
import net.exmo.sixty_seconds.SixtySecondsBalance;
import net.exmo.sixty_seconds.config.SixtySecondsConfig;
import net.exmo.sixty_seconds.config.SixtySecondsConfigStore;
import net.exmo.sixty_seconds.content.entity.SixtySecondsRvEntity;
import net.exmo.sixty_seconds.entity.SixtySecondsNpcEntity;
import net.exmo.sixty_seconds.state.SixtySecondsState;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.exmo.sixty_seconds.registry.ModEntities;
import net.exmo.sixty_seconds.registry.ModItems;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * NPC 生成（纯生成逻辑，调度在 {@link SixtySecondsNpcSystem}）。覆盖计划里的 5 条生成路径：
 * <ol>
 *   <li>创造手动放置（{@code SixtySecondsConfig.npcSpawns}）→ {@link #spawnConfigured}</li>
 *   <li>每日随机刷在搜刮区 → {@link #spawnDaily}</li>
 *   <li>每日事件（流浪商人来访 / 强盗团夜袭）→ {@link #spawnAt} / {@link #spawnAssaultBandits}</li>
 *   <li>夜袭混入强盗 → {@link #spawnAssaultBandits}</li>
 *   <li>搜刮区绑定门门口概率刷 → {@link #spawnAtDoors}</li>
 * </ol>
 */
public final class SixtySecondsNpcSpawner {
    private static final Map<net.minecraft.server.level.ServerLevel, Long> LAST_PIRATE_CHECK = new WeakHashMap<>();
    private SixtySecondsNpcSpawner() {
    }

    /**
     * 批量刷新期间对世界 NPC 数的本地计数；{@code null} 表示不在批量中。
     *
     * <p>{@link #countNpcs} 要遍历 {@code getAllEntities()}（O(实体总数)）。
     * 视距 28 下实体数可达数千，而 {@link #populateConfigured} 会对<b>每个配置点 × 每队</b>
     * 都调一次 {@link #spawnAt}——若每次都重数一遍，就是每 10 秒几十万次无谓迭代。
     * 批量期间改由 {@link #beginBatch} 数一次，之后靠「刷成功就 +1」维护，
     * 语义与逐次重数完全等价（中途唯一能改变真实数量的就是我们自己刷出来的新 NPC）。</p>
     *
     * <p>用 {@code ThreadLocal}：批量一定发生在服务端线程的单次调用内，
     * 但这样可避免万一被其他线程调用时相互串扰。</p>
     */
    private static final ThreadLocal<int[]> BATCH_COUNT = new ThreadLocal<>();

    /** 开启一次批量刷新：以当前世界 NPC 数为基准，之后本地自增。 */
    private static void beginBatch(ServerLevel level) {
        BATCH_COUNT.set(new int[] { countNpcs(level) });
    }

    /** 结束批量刷新，释放计数。 */
    private static void endBatch() {
        BATCH_COUNT.remove();
    }

    /** 批量中返回本地计数，成功加入才递增；不在批量中返回 -1。 */
    private static int takeBatchSlot() {
        int[] c = BATCH_COUNT.get();
        if (c == null) {
            return -1;
        }
        return c[0];
    }

    /** 普通生成入口：在 pos 造一只 NPC 并装配变体/朝向/驻守/归属队；受世界数量上限约束。 */
    public static SixtySecondsNpcEntity spawnAt(ServerLevel level, BlockPos pos,
            SixtySecondsNpcEntity.Variant variant, float yaw, String profile, int garrisonRadius,
            int ownerTeamId) {
        return spawnAt(level, pos, variant, yaw, profile, garrisonRadius, ownerTeamId, false);
    }

    /**
     * 生成入口（可绕过世界数量上限）。
     *
     * @param ignoreCap 是否无视 {@link SixtySecondsBalance#NPC_WORLD_CAP}。
     *        仅两类调用方置 true：<b>搭图预览</b>（管理员手动摆放的立牌，不该被上限挡住）与
     *        <b>夜袭强盗</b>（脚本化事件，数量由事件本身决定；被上限截断会让夜袭空场，
     *        而它们清晨就由 DefenseSystem 统一消散，不会长期堆积）。
     */
    public static SixtySecondsNpcEntity spawnAt(ServerLevel level, BlockPos pos,
            SixtySecondsNpcEntity.Variant variant, float yaw, String profile, int garrisonRadius,
            int ownerTeamId, boolean ignoreCap) {
        // 世界 NPC 总数硬上限：所有常规刷新路径共用这一道闸门。
        // 批量刷新中直接取本地计数（beginBatch 已数过一次），避免每个点都全量遍历实体。
        int slot = takeBatchSlot();
        int current = slot >= 0 ? slot : countNpcs(level);
        if (!ignoreCap && current >= SixtySecondsBalance.NPC_WORLD_CAP) {
            return null;
        }
        SixtySecondsNpcEntity npc = ModEntities.SIXTY_SECONDS_NPC.create(level);
        if (npc == null) {
            return null;
        }
        npc.moveTo(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, yaw, 0.0F);
        npc.setYHeadRot(yaw);
        npc.finalizeSpawn(level, level.getCurrentDifficultyAt(pos), MobSpawnType.EVENT, null);
        npc.applyVariant(variant);
        npc.setShopProfile(profile == null ? "default" : profile);
        npc.setOwnerTeamId(ownerTeamId);
        // 商人/军人站桩：驻守在生成点附近（强盗/旅者自由游荡）
        if (variant == SixtySecondsNpcEntity.Variant.MERCHANT
                || variant == SixtySecondsNpcEntity.Variant.SOLDIER) {
            npc.setGarrison(pos, Math.max(2, garrisonRadius));
        }
        if (variant == SixtySecondsNpcEntity.Variant.TRAVELER) {
            fillCarry(level, npc);
        }
        EncounterState.mark(level, npc);
        if (!level.addFreshEntity(npc)) return null;
        if (slot >= 0) BATCH_COUNT.get()[0]++;
        // 强盗刷在了某队的避难所/住宅内 → 提醒该队成员
        if (variant == SixtySecondsNpcEntity.Variant.BANDIT) {
            shelterBanditAlert(level, pos);
        }
        return npc;
    }

    /**
     * 搭图预览生成（NPC 放置器 / {@code /60s npc} 指令）：立在登记点当立牌，
     * 模式外不自毁、不自散、不参与局内逻辑；开局由 {@link #spawnConfigured} 清掉并按配置重生成。
     */
    public static SixtySecondsNpcEntity spawnPreview(ServerLevel level, BlockPos pos,
            SixtySecondsNpcEntity.Variant variant, float yaw, String profile, int garrisonRadius) {
        // 管理员手动摆放：绕过世界上限
        SixtySecondsNpcEntity npc = spawnAt(level, pos, variant, yaw, profile, garrisonRadius, -1, true);
        if (npc != null) {
            npc.setEditorPreview(true);
        }
        return npc;
    }

    /**
     * 清掉全世界的搭图预览 NPC。开局前调用（{@link #spawnConfigured}）——预览会按 config.npcSpawns
     * 重新生成为正式 NPC，不清就会和正式的重成两份。
     *
     * @return 清掉的数量
     */
    public static int clearPreviews(ServerLevel level) {
        // 先收集再删除：遍历 getAllEntities() 途中 discard 会并发修改实体存储
        List<SixtySecondsNpcEntity> previews = new ArrayList<>();
        for (net.minecraft.world.entity.Entity entity : level.getAllEntities()) {
            if (entity instanceof SixtySecondsNpcEntity npc && npc.isEditorPreview()) {
                previews.add(npc);
            }
        }
        for (SixtySecondsNpcEntity npc : previews) {
            npc.discard();
        }
        return previews.size();
    }

    /** 旅者随身物资（被偷抽一格、被杀全掉）：2~4 件常见物资。 */
    private static void fillCarry(ServerLevel level, SixtySecondsNpcEntity npc) {
        RandomSource random = level.getRandom();
        int count = 2 + random.nextInt(3);
        for (int i = 0; i < count && i < npc.getCarry().size(); i++) {
            npc.getCarry().set(i, randomCarryItem(random));
        }
    }

    private static ItemStack randomCarryItem(RandomSource random) {
        return switch (random.nextInt(5)) {
            case 0 -> new ItemStack(ModItems.SIXTY_SECONDS_CANNED_FOOD, 1);
            case 1 -> new ItemStack(ModItems.SIXTY_SECONDS_WATER_SMALL, 1);
            case 2 -> new ItemStack(ModItems.SIXTY_SECONDS_BANDAGE, 1);
            case 3 -> new ItemStack(ModItems.SIXTY_SECONDS_SCRAP, 2 + random.nextInt(3));
            default -> new ItemStack(ModItems.SIXTY_SECONDS_COIN, 1 + random.nextInt(4));
        };
    }

    // ── 路径 1：按配置的手动放置点生成（开局第一天） ─────────────────────────

    /**
     * 开局第一天：按 {@code config.npcSpawns} 落位手动放置的 NPC。
     *
     * <p>先清掉搭图期留下的预览立牌（下面会按同一份 config 重新具现为正式 NPC，不清就是两份），
     * 再走 {@link #populateConfigured} 的同一套具现逻辑。<b>只调用一次</b>；
     * 此后的补刷一律由 {@link #populateConfigured} 驱动。</p>
     */
    public static void spawnConfigured(ServerLevel level, SixtySecondsState.Data data) {
        // 搭图期留下的预览立牌先清掉：下面会按同一份 config 重新生成正式 NPC，不清就是两份
        int cleared = clearPreviews(level);
        if (cleared > 0) {
            net.exmo.sixty_seconds.SixtySeconds.LOGGER.info("[60s] Cleared {} build-preview NPCs, regenerating per config.", cleared);
        }
        populateConfigured(level, data);
    }

    /**
     * 配置刷新点的<b>动态具现</b>：只把「玩家已经走近」的点补上 NPC。
     *
     * <p>点落在住宅/避难所模板盒内 → <b>每队各克隆一份</b>（模板相对偏移 + 队伍网格偏移，
     * 与 {@code SixtySecondsArena.spawnFor} 的换算一致）；否则（搜索区/野外）→
     * <b>只生成一份</b>（全队共用，不克隆）。</p>
     *
     * <p>NPC 现已改为「远离玩家即消失」，配置点若只在第一天具现一次，
     * 那些 NPC 会在玩家离开后消失且<b>再也不回来</b>，商栈就成了永久空摊位。
     * 故改为周期性（{@link SixtySecondsBalance#NPC_POPULATE_INTERVAL}）调用本方法：
     * 点上有活体 NPC 就跳过，没有且玩家在附近就补一只。</p>
     */
    public static void populateConfigured(ServerLevel level, SixtySecondsState.Data data) {
        SixtySecondsConfig config = SixtySecondsConfigStore.current(level).orElse(null);
        if (config == null || config.npcSpawns == null || config.npcSpawns.isEmpty()) {
            return;
        }
        // 批量：世界 NPC 数只数一次，后续由「刷成功就 +1」维护（见 BATCH_COUNT 说明）
        beginBatch(level);
        try {
            for (SixtySecondsConfig.NpcSpawn spawn : config.npcSpawns) {
                if (spawn.pos == null) {
                    continue;
                }
                BlockPos template = spawn.pos.toBlockPos();
                SixtySecondsNpcEntity.Variant variant = SixtySecondsNpcEntity.Variant.byId(spawn.variant);
                if (!isInPerTeamTemplate(config, template)) {
                    // 野外/搜索区：单份，全队共用（搜索区不克隆）
                    populateAt(level, template, spawn, variant, -1);
                    continue;
                }
                // 住宅/避难所：每队一份。点已是模板<b>绝对</b>坐标且落在模板盒内，
                // 故换算与 SixtySecondsArena.spawnFor 一致——直接叠加该队的网格偏移即可。
                int index = 0;
                for (SixtySecondsState.TeamData team : data.teams.values()) {
                    populateAt(level, template.offset(config.teamOffset(index)), spawn, variant, team.teamId);
                    index++;
                }
            }
        } finally {
            endBatch();
        }
    }

    /** 单个具现点：玩家在附近 + 未被占位 + 未达世界上限，才补刷一只。 */
    private static void populateAt(ServerLevel level, BlockPos at, SixtySecondsConfig.NpcSpawn spawn,
            SixtySecondsNpcEntity.Variant variant, int ownerTeamId) {
        // 只围绕玩家刷新：附近没人就不具现
        if (!hasPlayerWithin(level, at, SixtySecondsBalance.NPC_SPAWN_PLAYER_RADIUS)) {
            return;
        }
        // 该点已有活体 NPC（上一只还没被回收）→ 不重复刷
        AABB around = new AABB(at).inflate(SixtySecondsBalance.NPC_POINT_OCCUPIED_RADIUS);
        for (SixtySecondsNpcEntity npc : level.getEntitiesOfClass(SixtySecondsNpcEntity.class, around)) {
            if (npc.isAlive() && !npc.isEditorPreview()) {
                return;
            }
        }
        // spawnAt 内部还会再校验一次世界数量上限
        spawnAt(level, at, variant, spawn.yaw, spawn.profile, spawn.garrisonRadius, ownerTeamId);
    }

    /** 该模板点是否落在「每队克隆」的模板盒（住宅/避难所）内——是则要按队各生成一份。 */
    private static boolean isInPerTeamTemplate(SixtySecondsConfig config, BlockPos pos) {
        return (config.residentialTemplate != null && config.residentialTemplate.toBox().isInside(pos))
                || (config.shelterTemplate != null && config.shelterTemplate.toBox().isInside(pos));
    }

    // ── 路径 2：搜刮区每日刷新 ────────────────────────────────────────────

    /** 强盗刷在了某队的避难所/住宅内 → 队伍全体聊天+音效提醒。 */
    private static void shelterBanditAlert(ServerLevel level, BlockPos pos) {
        SixtySecondsState.Data data = SixtySecondsState.get(level);
        if (data == null) return;
        for (SixtySecondsState.TeamData team : data.teams.values()) {
            if (team.members == null || team.members.isEmpty()) continue;
            boolean inside = (team.shelterBox != null && team.shelterBox.contains(pos.getX(), pos.getY(), pos.getZ()))
                    || (team.residentialBox != null && team.residentialBox.contains(pos.getX(), pos.getY(), pos.getZ()));
            if (!inside) continue;
            Component msg = Component.translatable(
                    "message.sixty_seconds.sixty_seconds.npc.bandit_in_shelter")
                    .withStyle(ChatFormatting.DARK_RED);
            for (java.util.UUID uuid : team.members) {
                if (level.getPlayerByUUID(uuid) instanceof ServerPlayer member) {
                    member.displayClientMessage(msg, false);
                    member.playNotifySound(SoundEvents.ZOMBIE_ATTACK_WOODEN_DOOR,
                            SoundSource.HOSTILE, 1.0F, 0.8F);
                }
            }
        }
    }

    /**
     * 指定坐标 {@code radius} 格内是否存在「有效玩家」。
     *
     * <p>有效玩家 = 非旁观、非创造、未被淘汰（{@code GameUtils.isPlayerEliminated}）：
     * 旁观者与已出局者不该凭空撑起一片刷新区。
     * 本方法是<b>刷新与回收共用的唯一判据</b>——生成要求它为 true，存活同样要求它为 true；
     * 二者靠半径差（{@link SixtySecondsBalance#NPC_SPAWN_PLAYER_RADIUS} 与
     * {@link SixtySecondsBalance#NPC_DESPAWN_PLAYER_RADIUS}）形成滞回带，
     * 避免玩家在边界上徘徊时把 NPC 反复刷出来又刷掉。</p>
     */
    public static boolean hasPlayerWithin(ServerLevel level, double x, double y, double z, double radius) {
        double radiusSq = radius * radius;
        for (ServerPlayer player : level.players()) {
            if (player.isSpectator() || player.isCreative()
                    || net.exmo.sixty_seconds.bridge.GameUtils.isPlayerEliminated(player)) {
                continue;
            }
            if (player.distanceToSqr(x, y, z) <= radiusSq) {
                return true;
            }
        }
        return false;
    }

    /** {@link #hasPlayerWithin(ServerLevel, double, double, double, double)} 的方块坐标版。 */
    public static boolean hasPlayerWithin(ServerLevel level, BlockPos spot, double radius) {
        return hasPlayerWithin(level, spot.getX() + 0.5, spot.getY() + 0.5, spot.getZ() + 0.5, radius);
    }

    /**
     * 世界内现存 NPC 总数（所有变体，含夜袭强盗；不含搭图预览立牌）。
     *
     * <p>遍历 {@code getAllEntities()} 是 O(实体总数)，但<b>只在刷新时刻调用</b>
     * （每日刷新 / 门口刷新 / 海盗遭遇 / 配置点补刷，且全部经由 {@link #spawnAt} 这一统一入口），
     * 不在每 tick 的热路径上。</p>
     */
    public static int countNpcs(ServerLevel level) {
        int count = 0;
        for (var id : NPC_INDEX.getOrDefault(level,java.util.Set.of())) {
            var entity=level.getEntity(id);
            if (entity instanceof SixtySecondsNpcEntity npc && npc.isAlive() && !npc.isEditorPreview()) {
                count++;
            }
        }
        return count;
    }
    private static final Map<ServerLevel,java.util.Set<java.util.UUID>> NPC_INDEX=new WeakHashMap<>();
    public static void indexJoined(ServerLevel level,net.minecraft.world.entity.Entity e) {
        if(e instanceof SixtySecondsNpcEntity) NPC_INDEX.computeIfAbsent(level,k->new java.util.HashSet<>()).add(e.getUUID());
    }
    public static void indexLeft(ServerLevel level,net.minecraft.world.entity.Entity e) {
        var set=NPC_INDEX.get(level);if(set!=null) set.remove(e.getUUID());
    }

    /**
     * 该搜刮区（外扩 {@link SixtySecondsBalance#NPC_SPAWN_PLAYER_RADIUS}）内是否有有效玩家。
     * 没人踏足的区域整块跳过——这是「只围绕玩家刷新」的主闸门。
     */
    private static boolean isPlayerNearZone(ServerLevel level, AABB zone) {
        AABB reach = zone.inflate(SixtySecondsBalance.NPC_SPAWN_PLAYER_RADIUS);
        for (ServerPlayer player : level.players()) {
            if (player.isSpectator() || player.isCreative()
                    || net.exmo.sixty_seconds.bridge.GameUtils.isPlayerEliminated(player)) {
                continue;
            }
            if (reach.contains(player.getX(), player.getY(), player.getZ())) {
                return true;
            }
        }
        return false;
    }

    /**
     * 落点是否合格：<b>必须有玩家在附近</b>（{@link SixtySecondsBalance#NPC_SPAWN_PLAYER_RADIUS}，
     * 只围绕玩家刷新），同时又<b>不能贴着玩家</b>（24 格，避免强盗直接刷在脸上）。
     */
    private static boolean isSpawnSpotSuitable(ServerLevel level, BlockPos spot) {
        return hasPlayerWithin(level, spot, SixtySecondsBalance.NPC_SPAWN_PLAYER_RADIUS)
                && !hasPlayerWithin(level, spot, 24);
    }

    /** 白天刷商人/旅者，夜晚刷强盗。每个搜刮区（多队共用的去重后）各刷若干。每晚每区最多 2 只强盗。 */
    public static void spawnDaily(ServerLevel level, SixtySecondsState.Data data, boolean night) {
        RandomSource random = level.getRandom();
        int base = SixtySecondsBalance.NPC_DAILY_PER_ZONE_BASE + data.dayNumber / 2;
        // 批量：世界 NPC 数只数一次（每区每只都重数会退化为 O(区数×配额×实体总数)）
        beginBatch(level);
        try {
            for (AABB zone : searchZones(data)) {
                // 只围绕玩家刷新：没玩家踏足的搜刮区整块跳过，不在世界各处凭空堆 NPC
                if (!isPlayerNearZone(level, zone)) {
                    continue;
                }
                int existing = level.getEntitiesOfClass(SixtySecondsNpcEntity.class, zone).size();
                int want = Math.min(base, SixtySecondsBalance.NPC_ZONE_CAP - existing);
                // 夜晚刷强盗：每区最多 2 只
                if (night) {
                    want = Math.min(want, 2);
                }
                int banditSpawned = 0;
                for (int i = 0; i < want; i++) {
                    BlockPos spot = findGroundSpot(level, zone, random);
                    // 落点要「有玩家在附近」且「不贴脸」，否则换一个点重试一次
                    if (spot == null || !isSpawnSpotSuitable(level, spot)) {
                        // 重试一次：换个位置
                        spot = findGroundSpot(level, zone, random);
                        if (spot == null || !isSpawnSpotSuitable(level, spot)) {
                            continue;
                        }
                    }
                    SixtySecondsNpcEntity.Variant variant = night
                            ? SixtySecondsNpcEntity.Variant.BANDIT
                            : (random.nextFloat() < SixtySecondsBalance.NPC_DAY_TRAVELER_RATIO
                                    ? SixtySecondsNpcEntity.Variant.TRAVELER
                                    : SixtySecondsNpcEntity.Variant.MERCHANT);
                    if (spawnAt(level, spot, variant, random.nextFloat() * 360.0F, "default", 8, -1) != null
                            && night) {
                        banditSpawned++;
                    }
                }
                // 强盗提示：通知搜刮区内的玩家
                if (banditSpawned > 0) {
                    Component banditMsg = Component.translatable(
                            "message.sixty_seconds.sixty_seconds.npc.bandit_sighted")
                            .withStyle(ChatFormatting.RED);
                    for (ServerPlayer player : level.players()) {
                        if (zone.contains(player.getX(), player.getY(), player.getZ())) {
                            player.displayClientMessage(banditMsg, true);
                            player.playNotifySound(SoundEvents.ZOMBIE_AMBIENT,
                                    SoundSource.HOSTILE, 0.8F, 0.7F);
                        }
                    }
                }
            }
        } finally {
            endBatch();
        }
    }

    /** 各队搜刮区盒去重（多队常共用同一个搜索区，不去重会按队数倍刷）。 */
    private static Set<AABB> searchZones(SixtySecondsState.Data data) {
        Set<AABB> zones = new LinkedHashSet<>();
        for (SixtySecondsState.TeamData team : data.teams.values()) {
            if (team.searchZoneBox != null) {
                zones.add(team.searchZoneBox);
            }
            for (SixtySecondsState.TeamData.SearchLink link : team.searchDoors.values()) {
                if (link.box() != null) {
                    zones.add(link.box());
                }
            }
        }
        return zones;
    }

    /**
     * 在盒内随机 XZ 找一个可站立的地面点（自写，不动 {@code DefenseSystem.findSpawnSpot}——那是 private）。
     * 从盒顶向下扫第一个「实心地面 + 上方两格通透」的位置；找不到返回 null。
     */
    @Nullable
    public static BlockPos findGroundSpot(ServerLevel level, AABB box, RandomSource random) {
        for (int attempt = 0; attempt < 12; attempt++) {
            int x = (int) (box.minX + random.nextDouble() * (box.maxX - box.minX));
            int z = (int) (box.minZ + random.nextDouble() * (box.maxZ - box.minZ));
            int top = (int) box.maxY;
            int bottom = (int) box.minY;
            for (int y = top; y >= bottom; y--) {
                BlockPos ground = new BlockPos(x, y, z);
                BlockPos feet = ground.above();
                if (level.getBlockState(ground).isSolidRender(level, ground)
                        && level.getBlockState(feet).isAir()
                        && level.getBlockState(feet.above()).isAir()) {
                    return feet;
                }
            }
        }
        return null;
    }

    // ── 路径 5：搜刮区绑定门门口概率刷 ─────────────────────────────────────

    /** 每队每扇绑定门按概率在其「出门落点」旁刷一只 NPC——玩家一出门就撞见。 */
    public static void spawnAtDoors(ServerLevel level, SixtySecondsState.Data data, boolean night) {
        RandomSource random = level.getRandom();
        for (SixtySecondsState.TeamData team : data.teams.values()) {
            for (SixtySecondsState.TeamData.SearchLink link : team.searchDoors.values()) {
                if (link.spawn() == null
                        || random.nextFloat() >= SixtySecondsBalance.NPC_DOOR_SPAWN_CHANCE) {
                    continue;
                }
                // findSafeSpot 是现成的 public 工具（探索区落点找安全位）
                BlockPos spot = net.exmo.sixty_seconds.arena.SixtySecondsSearchZones
                        .findSafeSpot(level, link.spawn());
                // findSafeSpot 找不到安全位时会返回 null，原代码没判空会 NPE
                if (spot == null) {
                    continue;
                }
                // 只围绕玩家刷新：没人走到门外就不刷
                if (!hasPlayerWithin(level, spot, SixtySecondsBalance.NPC_SPAWN_PLAYER_RADIUS)) {
                    continue;
                }
                SixtySecondsNpcEntity.Variant variant = night
                        ? SixtySecondsNpcEntity.Variant.BANDIT
                        : (random.nextFloat() < SixtySecondsBalance.NPC_DAY_TRAVELER_RATIO
                                ? SixtySecondsNpcEntity.Variant.TRAVELER
                                : SixtySecondsNpcEntity.Variant.MERCHANT);
                spawnAt(level, spot, variant, random.nextFloat() * 360.0F, "default", 6, -1);
            }
        }
    }

    // ── 路径 5b：房车门口概率刷（一天一次，早晚各判定）─────────────────────────

    /**
     * 每天早晚各判定一次：10-20% 概率在每队房车门口刷 1~3 个 NPC。<b>一天只刷一次</b>
     * （{@code lastNpcRvSpawnDay == dayNumber} 时跳过）。早上（进白天）刷商人/旅者，
     * 晚上（进夜晚）刷强盗。门口 = 房车朝向前方 4 格的安全点。
     */
    public static void spawnAtRvDoors(ServerLevel level, SixtySecondsState.Data data, boolean night) {
        // 一天只刷一次：今天已刷过就跳过
        if (data.lastNpcRvSpawnDay == data.dayNumber) {
            return;
        }
        RandomSource random = level.getRandom();
        // 10-20% 概率触发（每次判定随机取一个 10-20 的阈值）
        float threshold = 0.10F + random.nextFloat() * 0.10F;
        if (random.nextFloat() >= threshold) {
            return;
        }
        // 刷 1~2 个 NPC（夜晚强盗限制最多 2 只）
        int count = 1 + random.nextInt(2);
        int spawnedTotal = 0;
        for (SixtySecondsState.TeamData team : data.teams.values()) {
            SixtySecondsRvEntity rv = SixtySecondsRvSystem.getTeamRv(level, team);
            if (rv == null) {
                continue;
            }
            // 房车门口：车头前方 4 格（按房车朝向 getLookAngle）
            Vec3 forward = rv.getLookAngle();
            BlockPos doorPos = BlockPos.containing(
                    rv.getX() + forward.x * 12.0,
                    rv.getY(),
                    rv.getZ() + forward.z * 12.0);
            BlockPos spot = net.exmo.sixty_seconds.arena.SixtySecondsSearchZones
                    .findSafeSpot(level, doorPos);
            if (spot == null) {
                continue;
            }
            // 只围绕玩家刷新：没人靠近房车就不刷
            if (!hasPlayerWithin(level, spot, SixtySecondsBalance.NPC_SPAWN_PLAYER_RADIUS)) {
                continue;
            }
            int banditSpawned = 0;
            int spawnedHere = 0;
            for (int i = 0; i < count; i++) {
                SixtySecondsNpcEntity.Variant variant = night
                        ? SixtySecondsNpcEntity.Variant.BANDIT
                        : (random.nextFloat() < SixtySecondsBalance.NPC_DAY_TRAVELER_RATIO
                                ? SixtySecondsNpcEntity.Variant.TRAVELER
                                : SixtySecondsNpcEntity.Variant.MERCHANT);
                // 在门口附近散开刷，避免 NPC 叠在一起
                BlockPos scatter = spot.offset(
                        random.nextInt(5) - 2,
                        0,
                        random.nextInt(5) - 2);
                BlockPos safeScatter = net.exmo.sixty_seconds.arena.SixtySecondsSearchZones
                        .findSafeSpot(level, scatter);
                // 散开后的落点仍要确认在玩家附近（可能飘出了范围）
                if (safeScatter == null
                        || !hasPlayerWithin(level, safeScatter, SixtySecondsBalance.NPC_SPAWN_PLAYER_RADIUS)) {
                    continue;
                }
                if (spawnAt(level, safeScatter, variant, random.nextFloat() * 360.0F, "default", 6, -1) != null) {
                    spawnedHere++;
                    if (night) {
                        banditSpawned++;
                    }
                }
            }
            spawnedTotal += spawnedHere;
            // 强盗提示：通知本队在线成员
            if (banditSpawned > 0 && team.members != null) {
                Component banditMsg = Component.translatable(
                        "message.sixty_seconds.sixty_seconds.npc.bandit_sighted")
                        .withStyle(ChatFormatting.RED);
                for (java.util.UUID uuid : team.members) {
                    if (level.getPlayerByUUID(uuid) instanceof ServerPlayer member) {
                        member.displayClientMessage(banditMsg, true);
                        member.playNotifySound(SoundEvents.ZOMBIE_AMBIENT,
                                SoundSource.HOSTILE, 0.8F, 0.7F);
                    }
                }
            }
        }
        // 只有真刷出来了才记「今天已刷」：早上玩家不在房车附近的话，
        // 晚上那次判定仍可重试，否则整天都没机会刷。
        if (spawnedTotal > 0) {
            data.lastNpcRvSpawnDay = data.dayNumber;
        }
    }

    // ── 路径 6：海盗（海上乘船随机遭遇）────────────────────────────────────

    /**
     * 海盗刷新：对每名<b>在水面附近</b>的玩家做一次判定，在其 20~44 格外的开阔水面刷 1~2 名海盗，
     * <b>每人一条船</b>。判定只看「玩家周围能不能找到像样的海面」——这样群岛海域与探索区的
     * 河/海自然都覆盖到，不用分两套系统。船靠 {@code SixtySecondsNpcEntity.tickPirateBoat} 划向玩家。
     */
    public static void spawnPirates(ServerLevel level, SixtySecondsState.Data data, boolean night) {
        long now = level.getGameTime();
        long last = LAST_PIRATE_CHECK.getOrDefault(level, Long.MIN_VALUE);
        if (last != Long.MIN_VALUE && now - last < SixtySecondsBalance.PIRATE_CHECK_INTERVAL) {
            return;
        }
        LAST_PIRATE_CHECK.put(level, now);
        RandomSource random = level.getRandom();
        double chance = SixtySecondsBalance.PIRATE_SPAWN_CHANCE
                * (night ? SixtySecondsBalance.PIRATE_NIGHT_CHANCE_MULT : 1.0);
        for (net.minecraft.server.level.ServerPlayer player : level.players()) {
            if (player.isSpectator() || player.isCreative()
                    || net.exmo.sixty_seconds.bridge.GameUtils.isPlayerEliminated(player)) {
                continue;
            }
            // 只找<b>出了门</b>的人：在家的玩家哪怕住在水边也不该被海盗堵门，那是夜袭的活。
            // 这条同时把「扬帆去海岛」的玩家收进来——出海本来就走的是探索区状态。
            // 海洋维度内身处即视为在外海探索，无需搜索区状态也照常刷新海盗。
            boolean ocean = level.dimension() == SixtySeconds.OCEAN_DIMENSION;
            if (!net.exmo.sixty_seconds.arena.SixtySecondsSearchZones.isInSearchZone(player) && !ocean) {
                continue;
            }
            if (!net.exmo.sixty_seconds.entity.SixtySecondsMonsterEntity.isValidPrey(player)
                    || IslandEncounters.protectedWater(level, player.blockPosition())
                    || SixtySecondsAreaLevels.isSafeZone(level, player.blockPosition()) || random.nextDouble() >= chance) continue;
            // 附近海盗已够多就不再刷（防海盗海）
            AABB near = player.getBoundingBox().inflate(SixtySecondsBalance.PIRATE_NEARBY_RADIUS);
            int existing = 0;
            for (SixtySecondsNpcEntity npc : level.getEntitiesOfClass(SixtySecondsNpcEntity.class, near)) {
                if (npc.getVariant() == SixtySecondsNpcEntity.Variant.PIRATE) {
                    existing++;
                }
            }
            if (existing >= SixtySecondsBalance.PIRATE_MAX_NEARBY) {
                continue;
            }
            int pack = SixtySecondsBalance.PIRATE_PACK_MIN + random.nextInt(
                    SixtySecondsBalance.PIRATE_PACK_MAX - SixtySecondsBalance.PIRATE_PACK_MIN + 1);
            pack = Math.min(pack, SixtySecondsBalance.PIRATE_MAX_NEARBY - existing);
            int spawned = 0;
            for (int i = 0; i < pack; i++) {
                BlockPos sea = findSeaSpot(level, player.blockPosition(), random);
                if (sea == null) {
                    break; // 这名玩家周围没海面，直接放弃（不是海边就不该有海盗）
                }
                if (IslandEncounters.protectedWater(level, sea) || IslandEncounters.blocksExit(level, sea, 2) || SixtySecondsAreaLevels.isSafeZone(level, sea)
                        || hasPlayerWithin(level, sea, 12)
                    || IslandEncounters.lowCoast(level, sea) && OceanPopulation.coastalThreat(level, sea)) continue;
                if (spawnPirateOnBoat(level, sea, random) != null) {
                    spawned++;
                }
            }
            if (spawned > 0) {
                player.displayClientMessage(net.minecraft.network.chat.Component.translatable(
                        "message.sixty_seconds.sixty_seconds.npc.pirate_sighted")
                        .withStyle(net.minecraft.ChatFormatting.RED), true);
                player.playNotifySound(net.minecraft.sounds.SoundEvents.BOAT_PADDLE_WATER,
                        net.minecraft.sounds.SoundSource.HOSTILE, 0.7F, 0.8F);
            }
        }
    }

    /** 造一条船 + 船上一名海盗。船挂 {@code PIRATE_BOAT_TAG}，海盗死/散时随之清掉。 */
    @Nullable
    public static SixtySecondsNpcEntity spawnPirateOnBoat(ServerLevel level, BlockPos waterPos,
            RandomSource random) {
        net.minecraft.world.entity.vehicle.Boat boat = new net.minecraft.world.entity.vehicle.Boat(
                net.minecraft.world.entity.EntityType.BOAT, level);
        boat.setVariant(net.minecraft.world.entity.vehicle.Boat.Type.DARK_OAK);
        boat.setPos(waterPos.getX() + 0.5, waterPos.getY() + 0.5, waterPos.getZ() + 0.5);
        boat.setYRot(random.nextFloat() * 360.0F);
        boat.addTag(SixtySecondsNpcEntity.PIRATE_BOAT_TAG);
        if (!level.hasChunksAt(waterPos.offset(-2, 0, -2), waterPos.offset(2, 0, 2))
                || !level.noCollision(boat) || !level.addFreshEntity(boat)) {
            return null;
        }
        SixtySecondsNpcEntity pirate = spawnAt(level, waterPos, SixtySecondsNpcEntity.Variant.PIRATE,
                boat.getYRot(), "default", 8, -1);
        if (pirate == null) {
            boat.discard();
            return null;
        }
        fillCarry(level, pirate); // 海盗身上也有货：打赢了有得捞
        if (!pirate.startRiding(boat, true)) {
            pirate.discard();
            boat.discard();
            return null;
        }
        return pirate;
    }

    /**
     * 在玩家周围 {@code PIRATE_SPAWN_MIN_DIST}~{@code MAX_DIST} 找一处开阔水面（水面格：本格是水、
     * 上方两格空气、下方也是水=有深度，不刷在一格水洼里）。找不到返回 null——玩家不在海边就不该冒出海盗。
     * 搜索半径控制在加载区块内，不会触发同步区块加载。
     */
    @Nullable
    private static BlockPos findSeaSpot(ServerLevel level, BlockPos near, RandomSource random) {
        int min = SixtySecondsBalance.PIRATE_SPAWN_MIN_DIST;
        int max = SixtySecondsBalance.PIRATE_SPAWN_MAX_DIST;
        for (int attempt = 0; attempt < 16; attempt++) {
            double angle = random.nextDouble() * Math.PI * 2.0;
            double dist = min + random.nextDouble() * (max - min);
            int x = near.getX() + (int) (Math.cos(angle) * dist);
            int z = near.getZ() + (int) (Math.sin(angle) * dist);
            if (!level.hasChunkAt(new BlockPos(x, near.getY(), z))) {
                continue; // 区块没加载：跳过而不是强载，免得刷海盗把主线程拖住
            }
            for (int y = near.getY() + 8; y >= near.getY() - 16; y--) {
                BlockPos pos = new BlockPos(x, y, z);
                if (!level.getFluidState(pos).is(net.minecraft.tags.FluidTags.WATER)) {
                    continue;
                }
                boolean surface = level.getBlockState(pos.above()).isAir()
                        && level.getBlockState(pos.above(2)).isAir();
                boolean deep = level.getFluidState(pos.below()).is(net.minecraft.tags.FluidTags.WATER);
                if (surface && deep) {
                    return pos;
                }
                break; // 撞到水但不合格（浅水/被盖住）：这一列不用再往下找了
            }
        }
        return null;
    }

    // ── 路径 3/4：夜袭强盗 ───────────────────────────────────────────────

    /**
     * 生成混入夜袭的强盗：挂 {@code ASSAULT_TAG} + 队伍 tag 后，清晨消散 / 破门涌入 / 死亡掉废料 /
     * {@code discardTaggedMobs} 兜底<b>全部由 DefenseSystem 自动覆盖</b>，无需本类重复实现。
     *
     * @param mobs 夜袭追踪表，生成的强盗要登记进去才会被 tickAssault 驱动冲门
     */
    public static void spawnAssaultBandits(ServerLevel level, SixtySecondsState.TeamData team,
            BlockPos door, int count, List<java.util.UUID> mobs) {
        RandomSource random = level.getRandom();
        List<BlockPos> spots = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            BlockPos spot = door.offset(random.nextInt(7) - 3, 0, random.nextInt(7) - 3);
            spots.add(spot);
        }
        for (BlockPos spot : spots) {
            // 夜袭是脚本化事件：绕过世界上限，否则上限一满夜袭就空场
            SixtySecondsNpcEntity npc = spawnAt(level, spot, SixtySecondsNpcEntity.Variant.BANDIT,
                    random.nextFloat() * 360.0F, "default", 8, team.teamId, true);
            if (npc == null) {
                continue;
            }
            npc.addTag(SixtySecondsDefenseSystem.ASSAULT_TAG);
            npc.addTag(SixtySecondsDefenseSystem.ASSAULT_TEAM_TAG_PREFIX + team.teamId);
            npc.setGlowingTag(true);
            npc.setBattleMob(true); // 战场怪：无人也不自散（离线也要冲门）
            mobs.add(npc.getUUID());
        }
    }
}
