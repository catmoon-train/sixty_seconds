package net.exmo.sixty_seconds.command;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.exmo.sixty_seconds.bridge.SixtySecConfig;
import net.exmo.sixty_seconds.bridge.ParticipationComponent;
import net.exmo.sixty_seconds.bridge.SixtySecGameWorldComponent;
import net.exmo.sixty_seconds.bridge.GameUtils;
import net.exmo.sixty_seconds.SixtySeconds;
import net.exmo.sixty_seconds.SixtySecondsMod;
import net.exmo.sixty_seconds.island.SixtySecondsIslands;
import net.exmo.sixty_seconds.bridge.fabric.CommandRegistrationCallback;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.exmo.sixty_seconds.registry.ModItems;

import java.util.List;
import java.util.UUID;

import static net.minecraft.commands.Commands.argument;
import static net.minecraft.commands.Commands.literal;

/** {@code /60s start [normal|ocean] [days]} 启动末日60秒模式（也可 {@code /60s start}）。normal=仅主世界玩法；ocean=额外启用海岛远征。同时包含 sick/cure 调试指令。 */
public final class SixtySecondsStartCommand {
    private SixtySecondsStartCommand() {
    }

    public static void register() {
        CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) -> dispatcher.register(
                literal("60s")
                        .then(literal("start")
                                .requires(source -> source.hasPermission(SixtySecConfig.instance().startGameRequiredPermission))
                                // 60s start [模式] [days] [force_all_players]
                                //   模式 normal|ocean 可省略（默认 normal）
                                //   normal：仅主世界末日玩法（住宅/庇护所/搜索区由竞技场生成）
                                //   ocean ：在 normal 基础上额外启用海岛远征——海洋维度群岛（含各岛庇护所自动门
                                //           绑定与地形/装饰生成）在此显式就绪；生成全部落在岛屿陆地，不会落在大海
                                .then(argument("mode", StringArgumentType.word())
                                        .suggests((context, builder) -> {
                                            builder.suggest("normal");
                                            builder.suggest("ocean");
                                            return builder.buildFuture();
                                        })
                                        .then(argument("days", IntegerArgumentType.integer(-1))
                                                .then(literal("force_all_players")
                                                        .executes(context -> start(context.getSource(),
                                                                parseMode(StringArgumentType.getString(context, "mode")),
                                                                IntegerArgumentType.getInteger(context, "days"), true)))
                                                .executes(context -> start(context.getSource(),
                                                        parseMode(StringArgumentType.getString(context, "mode")),
                                                        IntegerArgumentType.getInteger(context, "days"), false)))
                                        .then(literal("force_all_players")
                                                .executes(context -> start(context.getSource(),
                                                        parseMode(StringArgumentType.getString(context, "mode")), -1, true)))
                                        .executes(context -> start(context.getSource(),
                                                parseMode(StringArgumentType.getString(context, "mode")), -1, false)))
                                // 60s start [days] [force_all_players] —— 省略模式，默认 normal（向后兼容旧用法）
                                .then(argument("days", IntegerArgumentType.integer(-1))
                                        .then(literal("force_all_players")
                                                .executes(context -> start(context.getSource(), StartMode.NORMAL,
                                                        IntegerArgumentType.getInteger(context, "days"), true)))
                                        .executes(context -> start(context.getSource(), StartMode.NORMAL,
                                                IntegerArgumentType.getInteger(context, "days"), false)))
                                .then(literal("force_all_players")
                                        .executes(context -> start(context.getSource(), StartMode.NORMAL, -1, true)))
                                .executes(context -> start(context.getSource(), StartMode.NORMAL, -1, false)))
                        // 预建：开局前先把住宅/避难所建好，start 时跳过建造阶段直接进入建筑（不开始游戏）
                        .then(literal("build")
                                .requires(source -> source.hasPermission(2))
                                .then(argument("type", StringArgumentType.word())
                                        .suggests((context, builder) -> {
                                            builder.suggest("all");
                                            builder.suggest("房子");
                                            builder.suggest("庇护所");
                                            return builder.buildFuture();
                                        })
                                        .executes(context -> buildCommand(context.getSource(),
                                                StringArgumentType.getString(context, "type"), null))
                                        .then(argument("name", StringArgumentType.word())
                                                .executes(context -> buildCommand(context.getSource(),
                                                        StringArgumentType.getString(context, "type"),
                                                        StringArgumentType.getString(context, "name"))))))
                        // 赛前组队大厅（对所有玩家开放；游戏进行中不可用）
                        .then(literal("team").executes(context -> openTeamLobby(context.getSource())))
                        // 科技树（对所有玩家开放；仅本模式进行中可用）
                        .then(literal("tech").executes(context -> openTechTree(context.getSource())))
                        // 队伍信息汇总（家门/供电/科技/共享代币/成员状态）
                        .then(literal("info").executes(context -> showInfo(context.getSource())))
                        // 管理指令：跳到指定游戏日 / 跳到日内指定时间（清晨/白天/晚上/睡觉）
                        .then(literal("day")
                                .requires(source -> source.hasPermission(2))
                                .then(argument("day", IntegerArgumentType.integer(1, 7))
                                        .executes(context -> setDay(context.getSource(),
                                                IntegerArgumentType.getInteger(context, "day")))))
                        .then(literal("time")
                                .requires(source -> source.hasPermission(2))
                                .then(literal("morning").executes(c -> setTime(c.getSource(), "morning")))
                                .then(literal("daytime").executes(c -> setTime(c.getSource(), "daytime")))
                                .then(literal("twilight").executes(c -> setTime(c.getSource(), "twilight")))
                                .then(literal("night").executes(c -> setTime(c.getSource(), "night")))
                                .then(literal("sleep").executes(c -> setTime(c.getSource(), "sleep"))))
                        // 管理指令：直接设置玩家的生存状态值 / 状态位
                        // /60s set <player> health|hunger|thirst|sanity|pollution <0..100>
                        // /60s set <player> downed|monster|sick <true|false>
                        // /60s set <player> revive — 救起倒地玩家（等价 downed false）
                        .then(buildSetCommand())
                        // 自我解脱：san 归零变怪倒计时中，玩家可牺牲以换队伍安全（对所有玩家开放）
                        .then(literal("sacrifice").executes(context -> sacrifice(context.getSource())))
                        // 抵达幸存者阵营（触发点为后续设计；此命令供 OP 触发/测试）
                        .then(literal("reach_survivors")
                                .requires(source -> source.hasPermission(2))
                                .executes(context -> reachSurvivors(context.getSource())))
                        // 玩家NPC 敲门喊话：/60s ask <文字>（创造模式，先右键敲避难所门）
                        .then(literal("ask")
                                .then(argument("text", com.mojang.brigadier.arguments.StringArgumentType.greedyString())
                                        .executes(context -> npcAsk(context.getSource(),
                                                com.mojang.brigadier.arguments.StringArgumentType
                                                        .getString(context, "text")))))
                        // 末日日报：点击聊天栏提醒打开当日报纸
                        .then(literal("newspaper")
                                .executes(context -> openNewspaper(context.getSource()))
                                .then(literal("give").executes(context -> giveNewspaper(context.getSource()))))
                        // 热线电话：聊天栏按钮回调（/60s hotline <type> <action> [args]）
                        .then(literal("hotline")
                                .then(literal("express")
                                        .then(literal("send").executes(context -> hotlineExpressSend(context.getSource())))
                                        .then(literal("cancel").executes(context -> hotlineExpressCancel(context.getSource())))
                                        .then(literal("team")
                                                .then(argument("team", IntegerArgumentType.integer(0))
                                                        .executes(context -> hotlineExpressTeam(context.getSource(),
                                                                IntegerArgumentType.getInteger(context, "team"))))))
                                .then(literal("shop")
                                        .then(literal("buy")
                                                .then(argument("index", IntegerArgumentType.integer(0))
                                                        .executes(context -> hotlineShopBuy(context.getSource(),
                                                                IntegerArgumentType.getInteger(context, "index")))))
                                        .then(literal("cancel").executes(context -> hotlineShopCancel(context.getSource()))))
                                .then(literal("rescue")
                                        .then(literal("request").executes(context -> hotlineRescueRequest(context.getSource())))
                                        .then(literal("cancel").executes(context -> hotlineRescueCancel(context.getSource()))))
                                .then(literal("hire")
                                        .then(literal("confirm").executes(context -> hotlineHireConfirm(context.getSource())))
                                        .then(literal("cancel").executes(context -> hotlineHireCancel(context.getSource()))))
                                .then(literal("black_market")
                                        .then(literal("buy").executes(context -> hotlineBlackMarketBuy(context.getSource())))
                                        .then(literal("cancel").executes(context -> hotlineBlackMarketCancel(context.getSource()))))
                                .then(literal("recycle")
                                        .then(literal("confirm").executes(context -> hotlineRecycleConfirm(context.getSource())))
                                        .then(literal("cancel").executes(context -> hotlineRecycleCancel(context.getSource())))))
                        // 每日事件门：玩家点击聊天栏选项（/60s event <token> <option>）+ 管理员强制触发
                        .then(literal("event")
                                .then(literal("force")
                                        .requires(source -> source.hasPermission(2))
                                        .then(argument("id", com.mojang.brigadier.arguments.StringArgumentType.word())
                                                .suggests((context, builder) -> net.minecraft.commands
                                                        .SharedSuggestionProvider.suggest(
                                                                net.exmo.sixty_seconds.logic
                                                                        .SixtySecondsDailyEvents.eventIds(), builder))
                                                .executes(context -> forceEvent(context.getSource(),
                                                        com.mojang.brigadier.arguments.StringArgumentType
                                                                .getString(context, "id")))))
                                .then(argument("token", IntegerArgumentType.integer(1))
                                        .then(argument("option", IntegerArgumentType.integer(1, 2))
                                                .executes(context -> chooseEvent(context.getSource(),
                                                        IntegerArgumentType.getInteger(context, "token"),
                                                        IntegerArgumentType.getInteger(context, "option"))))))
                        // 管理员：晚上是否自动刷新夜袭者（按图配置持久化；默认关。关闭时可用召唤哨手动放怪）
                        .then(literal("assault")
                                .requires(source -> source.hasPermission(2))
                                .then(literal("on").executes(c -> setNightAssault(c.getSource(), true)))
                                .then(literal("off").executes(c -> setNightAssault(c.getSource(), false)))
                                .executes(c -> showNightAssault(c.getSource())))
                        // 管理员：PVE 开关（探索区游荡怪 + 夜晚 Boss；按图配置持久化，默认开）
                        .then(literal("pve")
                                .requires(source -> source.hasPermission(2))
                                .then(literal("on").executes(c -> setPve(c.getSource(), true)))
                                .then(literal("off").executes(c -> setPve(c.getSource(), false)))
                                .executes(c -> showPve(c.getSource())))
                        // 管理员：本局总游戏日数（默认 7，按图持久化）；-1 表示无尽；不带参数=查看当前值
                        .then(literal("days")
                                .requires(source -> source.hasPermission(2))
                                .then(argument("count", IntegerArgumentType.integer(-1,
                                        net.exmo.sixty_seconds.logic.SixtySecondsManager.MAX_TOTAL_DAYS))
                                        .executes(c -> setTotalDays(c.getSource(),
                                                IntegerArgumentType.getInteger(c, "count"))))
                                .executes(c -> showTotalDays(c.getSource())))
                        // 管理员：自动复活开关 + 复活间隔 + 次数上限（默认开 / 240 秒 / -1=无限，按图持久化）
                        .then(literal("autorevive")
                                .requires(source -> source.hasPermission(2))
                                .then(literal("on").executes(c -> setAutoRevive(c.getSource(), true)))
                                .then(literal("off").executes(c -> setAutoRevive(c.getSource(), false)))
                                .then(literal("interval")
                                        .then(argument("seconds", IntegerArgumentType.integer(5, 3600))
                                                .executes(c -> setReviveInterval(c.getSource(),
                                                        IntegerArgumentType.getInteger(c, "seconds")))))
                                // limit <count>：-1=无限（默认），0=禁用，n>0=每名玩家本局最多复活 n 次
                                .then(literal("limit")
                                        .then(argument("count", IntegerArgumentType.integer(-1, 1000))
                                                .executes(c -> setReviveLimit(c.getSource(),
                                                        IntegerArgumentType.getInteger(c, "count")))))
                                .executes(c -> showAutoRevive(c.getSource())))
                        // 管理员：NPC 搭图指令树（与 NPC 放置器/调校器等价的键盘操作；见 buildNpcCommand）
                        .then(buildNpcCommand())
                        // 管理员：避难所直接生成在探索区出口门上（锚点=避难所锚点门↔出口门；默认开，按图持久化）
                        .then(literal("shelter_at_door")
                                .requires(source -> source.hasPermission(2))
                                .then(literal("on").executes(c -> setShelterAtDoor(c.getSource(), true)))
                                .then(literal("off").executes(c -> setShelterAtDoor(c.getSource(), false)))
                                .executes(c -> showShelterAtDoor(c.getSource())))
                        // 管理员：海图扬帆传送 / 返回住所开关（默认关=玩家自己乘船去岛，按图持久化）
                        .then(literal("sea_teleport")
                                .requires(source -> source.hasPermission(2))
                                .then(literal("on").executes(c -> setSeaTeleport(c.getSource(), true)))
                                .then(literal("off").executes(c -> setSeaTeleport(c.getSource(), false)))
                                .executes(c -> showSeaTeleport(c.getSource())))
                        // 管理员：中途自动入队开关（新玩家自动补入未满四人的队伍；默认开，按图持久化）
                        .then(literal("autojoin")
                                .requires(source -> source.hasPermission(2))
                                .then(literal("on").executes(c -> setAutoJoin(c.getSource(), true)))
                                .then(literal("off").executes(c -> setAutoJoin(c.getSource(), false)))
                                .executes(c -> showAutoJoin(c.getSource())))
                        // 海岛远征：/60s island start|stop（OP，独立于对局的地图机制开关）
                        // map=打开海图（所有玩家）、sail <id>=扬帆（海图点击触发）、home=返回住所
                        // 海岛远征：/60s island（OP，独立于对局的地图机制开关）。
                        // 地形由海洋维度（sixty_seconds:ocean）确定性生成，不再手动生成。
                        // map=打开海图、sail <id>=扬帆、home=返回住所、list=列表、unlock=解锁队伍
                        .then(literal("island")
                                .then(literal("journal").executes(c->{var p=c.getSource().getPlayerOrException();net.exmo.sixty_seconds.logic.OceanVoyageProgress.journal(p);return 1;}))
                                .then(literal("investigate").then(argument("species",IntegerArgumentType.integer(0,9)).executes(c->net.exmo.sixty_seconds.logic.OceanTitanInvestigation.investigate(c.getSource().getPlayerOrException(),IntegerArgumentType.getInteger(c,"species")))))
                                .then(literal("challenge").executes(c->net.exmo.sixty_seconds.logic.OceanTitanInvestigation.challenge(c.getSource().getPlayerOrException())))
                                .then(literal("map").executes(c -> islandMap(c.getSource())))
                                .then(literal("home").executes(c -> islandHome(c.getSource())))
                                .then(literal("list")
                                        .requires(source -> source.hasPermission(2))
                                        .executes(c -> islandList(c.getSource())))
                                .then(literal("unlock")
                                        .requires(source -> source.hasPermission(2))
                                        .then(argument("id", IntegerArgumentType.integer(0))
                                                .executes(c -> islandUnlock(c.getSource(),
                                                        IntegerArgumentType.getInteger(c, "id")))))
                                .then(literal("sail")
                                        .then(argument("id", IntegerArgumentType.integer(0))
                                                .executes(c -> islandSail(c.getSource(),
                                                        IntegerArgumentType.getInteger(c, "id"))))))
                        // 管理员：统一生成 60 秒生物 —— /60s spawn <boss|monster|shark> ...
                        .then(literal("spawn")
                                .requires(source -> source.hasPermission(2))
                                // 陆地 Boss：/60s spawn boss [等级] [变体]
                                .then(literal("boss")
                                        .then(argument("level", IntegerArgumentType.integer(1,
                                                net.exmo.sixty_seconds.SixtySecondsBalance.BOSS_MAX_LEVEL))
                                                .then(argument("variant", StringArgumentType.word())
                                                        .suggests((ctx, builder) -> {
                                                            for (var v : net.exmo.sixty_seconds.entity.SixtySecondsBossEntity.BossVariant.values()) {
                                                                builder.suggest(v.name().toLowerCase());
                                                            }
                                                            return builder.buildFuture();
                                                        })
                                                        .executes(c -> spawnBoss(c.getSource(),
                                                                IntegerArgumentType.getInteger(c, "level"),
                                                                StringArgumentType.getString(c, "variant"))))
                                                .executes(c -> spawnBoss(c.getSource(),
                                                        IntegerArgumentType.getInteger(c, "level"))))
                                        .executes(c -> spawnBoss(c.getSource(), 1)))
                                // 海洋 Boss / 海怪：/60s spawn monster <6 个变体>
                                // 不要求 60s 模式运行，可在海洋（海岛）维度使用。
                                .then(literal("monster")
                                        .then(argument("type", StringArgumentType.word())
                                                .suggests((ctx, builder) -> {
                                                    for (String t : new String[]{"kraken", "serpent", "leviathan",
                                                            "abyss_kraken", "trench_serpent", "sunken_leviathan"}) {
                                                        builder.suggest(t);
                                                    }
                                                    return builder.buildFuture();
                                                })
                                                .then(argument("level", IntegerArgumentType.integer(1,
                                                        net.exmo.sixty_seconds.SixtySecondsBalance.BOSS_MAX_LEVEL))
                                                        .executes(c -> spawnOceanMonster(c.getSource(),
                                                                StringArgumentType.getString(c, "type"),
                                                                IntegerArgumentType.getInteger(c, "level"))))
                                                .executes(c -> spawnOceanMonster(c.getSource(),
                                                        StringArgumentType.getString(c, "type"), 1))))
                                // 海底小怪：/60s spawn floor <6 个变体>
                                .then(literal("floor")
                                        .then(argument("type", StringArgumentType.word())
                                                .suggests((ctx, builder) -> {
                                                    for (var v : net.exmo.sixty_seconds.entity.OceanFloorMonsterEntity.Variant.values()) {
                                                        builder.suggest(v.name().toLowerCase(java.util.Locale.ROOT));
                                                    }
                                                    return builder.buildFuture();
                                                })
                                                .executes(c -> spawnFloorMonster(c.getSource(),
                                                        StringArgumentType.getString(c, "type")))))
                                // 常规小怪（僵尸系）：/60s spawn mob <17 个变体>
                                .then(literal("mob")
                                        .then(argument("type", StringArgumentType.word())
                                                .suggests((ctx, builder) -> {
                                                    for (var v : net.exmo.sixty_seconds.entity.SixtySecondsMonsterEntity.Variant.values()) {
                                                        builder.suggest(v.name().toLowerCase(java.util.Locale.ROOT));
                                                    }
                                                    return builder.buildFuture();
                                                })
                                                .executes(c -> spawnSmallMonster(c.getSource(),
                                                        StringArgumentType.getString(c, "type")))))
                                // 海洋生物群系（第二批次，10 变体）：/60s spawn fauna <变体>
                                .then(literal("fauna")
                                        .then(argument("type", StringArgumentType.word())
                                                .suggests((ctx, builder) -> {
                                                    for (var v : net.exmo.sixty_seconds.entity.OceanFaunaEntity.Variant.values()) {
                                                        builder.suggest(v.name().toLowerCase(java.util.Locale.ROOT));
                                                    }
                                                    return builder.buildFuture();
                                                })
                                                .executes(c -> spawnOceanFauna(c.getSource(),
                                                        StringArgumentType.getString(c, "type")))))
                                // 海洋霸主（10 个独立建模 Boss）：/60s spawn titan <变体>
                                .then(literal("titan")
                                        .then(argument("type", StringArgumentType.word())
                                                .suggests((ctx, builder) -> {
                                                    for (var v : net.exmo.sixty_seconds.entity.OceanTitanEntity.Variant.values()) {
                                                        builder.suggest(v.name().toLowerCase(java.util.Locale.ROOT));
                                                    }
                                                    return builder.buildFuture();
                                                })
                                                .then(argument("level", IntegerArgumentType.integer(1,
                                                        net.exmo.sixty_seconds.SixtySecondsBalance.BOSS_MAX_LEVEL))
                                                        .executes(c -> spawnOceanTitan(c.getSource(),
                                                                StringArgumentType.getString(c, "type"),
                                                                IntegerArgumentType.getInteger(c, "level"))))
                                                .executes(c -> spawnOceanTitan(c.getSource(),
                                                        StringArgumentType.getString(c, "type"), 1))))
                                // 潜水艇载具：/60s spawn submarine
                                .then(literal("submarine")
                                        .executes(c -> spawnSubmarine(c.getSource())))
                                // 鲨鱼：/60s spawn shark <reef_shark|tiger_shark|hammerhead|great_white|megalodon>
                                .then(literal("shark")
                                        .then(argument("type", StringArgumentType.word())
                                                .suggests((ctx, builder) -> {
                                                    for (String t : new String[]{"reef_shark", "tiger_shark",
                                                            "hammerhead", "great_white", "megalodon"}) {
                                                        builder.suggest(t);
                                                    }
                                                    return builder.buildFuture();
                                                })
                                                .executes(c -> spawnSharkCommand(c.getSource(),
                                                        StringArgumentType.getString(c, "type"))))))
                        // 管理员：Boss 刷新点绑定（与 Boss 魔杖物品等效；落盘 sixty_seconds_config.json）
                        .then(literal("boss_spawn")
                                .requires(source -> source.hasPermission(2))
                                .then(literal("add")
                                        .then(argument("pos", net.minecraft.commands.arguments.coordinates.BlockPosArgument.blockPos())
                                                .executes(c -> bossSpawnAdd(c.getSource(),
                                                        net.minecraft.commands.arguments.coordinates.BlockPosArgument
                                                                .getLoadedBlockPos(c, "pos")))))
                                .then(literal("remove")
                                        .then(argument("index", IntegerArgumentType.integer(0))
                                                .executes(c -> bossSpawnRemove(c.getSource(),
                                                        IntegerArgumentType.getInteger(c, "index")))))
                                .then(literal("clear").executes(c -> bossSpawnClear(c.getSource())))
                                .executes(c -> bossSpawnList(c.getSource())))
                        // 管理员：开局保底物资开关（按图配置持久化；默认关=全靠准备阶段搜刮）
                        .then(literal("starter")
                                .requires(source -> source.hasPermission(2))
                                .then(literal("on").executes(c -> setStarterSupplies(c.getSource(), true)))
                                .then(literal("off").executes(c -> setStarterSupplies(c.getSource(), false)))
                                .executes(c -> showStarterSupplies(c.getSource())))
                        // 管理员：投放空投（缺省=探索区内随机；带坐标=指定 x z）
                        .then(literal("airdrop")
                                .requires(source -> source.hasPermission(2))
                                .then(argument("x", IntegerArgumentType.integer())
                                        .then(argument("z", IntegerArgumentType.integer())
                                                .executes(context -> airdrop(context.getSource(),
                                                        IntegerArgumentType.getInteger(context, "x"),
                                                        IntegerArgumentType.getInteger(context, "z")))))
                                .executes(context -> airdropRandom(context.getSource())))
                        // 管理员：打开空投物资自定义编辑 GUI（创造模式）
                        .then(literal("airdrop_edit")
                                .requires(source -> source.hasPermission(2))
                                .executes(context -> openAirdropEdit(context.getSource())))
                        // 管理员：列出所有队伍的家（住宅/避难所/探索区）坐标，点击一键传送
                        .then(literal("homes")
                                .requires(source -> source.hasPermission(2))
                                .executes(context -> listHomes(context.getSource())))
                        // 管理员：强制给予/移除生病状态（给指定玩家施加/解除疾病）
                        .then(literal("sick")
                                .requires(source -> source.hasPermission(2))
                                .then(argument("player", net.minecraft.commands.arguments.EntityArgument.player())
                                        .executes(context -> forceSick(context.getSource(),
                                                net.minecraft.commands.arguments.EntityArgument
                                                        .getPlayer(context, "player")))))
                        .then(literal("cure")
                                .requires(source -> source.hasPermission(2))
                                .then(argument("player", net.minecraft.commands.arguments.EntityArgument.player())
                                        .executes(context -> forceCure(context.getSource(),
                                                net.minecraft.commands.arguments.EntityArgument
                                                        .getPlayer(context, "player")))))
                        // 掉线备份：手动 保存/恢复/查看（掉线-重连时会自动触发，见 SixtySecondsReconnect）
                        .then(literal("backup")
                                .requires(source -> source.hasPermission(2))
                                .then(literal("save")
                                        .then(argument("player", net.minecraft.commands.arguments.EntityArgument.player())
                                                .executes(context -> backupSave(context.getSource(),
                                                        net.minecraft.commands.arguments.EntityArgument
                                                                .getPlayer(context, "player")))))
                                .then(literal("restore")
                                        .then(argument("player", net.minecraft.commands.arguments.EntityArgument.player())
                                                .executes(context -> backupRestore(context.getSource(),
                                                        net.minecraft.commands.arguments.EntityArgument
                                                                .getPlayer(context, "player")))))
                                .then(literal("list").executes(context -> backupList(context.getSource()))))));
    }

    /** 玩家NPC 敲门喊话（创造模式；需先右键敲过一扇避难所门）。 */
    private static int npcAsk(CommandSourceStack source, String text) {
        if (!(source.getEntity() instanceof ServerPlayer player) || !SixtySecondsMod.isActive(player.level())) {
            return 0;
        }
        net.exmo.sixty_seconds.logic.SixtySecondsNpcKnock.ask(player, text);
        return 1;
    }

    /** 末日日报：打开当日报纸（对所有玩家开放）。 */
    private static int openNewspaper(CommandSourceStack source) {
        if (!(source.getEntity() instanceof ServerPlayer player) || !SixtySecondsMod.isActive(player.level())) {
            return 0;
        }
        net.exmo.sixty_seconds.logic.SixtySecondsNewspaper.open(player);
        return 1;
    }

    /** 测试用：强制生成一份当日报纸并打开（即使60s未启动也能模拟） */
    private static int giveNewspaper(CommandSourceStack source) {
        if (!(source.getEntity() instanceof ServerPlayer player)) return 0;
        ServerLevel level = player.serverLevel();
        net.exmo.sixty_seconds.state.SixtySecondsState.Data data =
                net.exmo.sixty_seconds.state.SixtySecondsState.get(level);
        int teamId = net.exmo.sixty_seconds.component.SixtySecondsStatsComponent.KEY.get(player).teamId;

        if (SixtySecondsMod.isActive(level) && !data.teams.isEmpty()) {
            // 游戏活跃：强制发布真实报纸
            net.exmo.sixty_seconds.logic.SixtySecondsNewspaper.forcePublish(level, data);
            net.exmo.sixty_seconds.logic.SixtySecondsNewspaper.open(player);
        } else {
            // 60s 未启动或无队伍：生成模拟报纸
            net.exmo.sixty_seconds.logic.SixtySecondsNewspaper.openMock(player);
        }

        // 给玩家一份带真内容的报纸物品（可右键阅读）
        ItemStack stack = net.exmo.sixty_seconds.logic.SixtySecondsNewspaper.createMockNewspaper(level);
        if (!player.getInventory().add(stack)) player.drop(stack, false);
        source.sendSuccess(() -> Component.translatable(
                "message.sixty_seconds.sixty_seconds.newspaper_given"), true);
        return 1;
    }

    /** 每日事件门：玩家点击聊天栏选项（仅由 ClickEvent 触发）。 */
    private static int chooseEvent(CommandSourceStack source, int token, int option) {
        if (!(source.getEntity() instanceof ServerPlayer player) || !SixtySecondsMod.isActive(player.level())) {
            return 0;
        }
        net.exmo.sixty_seconds.logic.SixtySecondsDailyEvents.choose(player, token, option);
        return 1;
    }

    /** 管理员：给自己所在队强制触发指定每日事件（测试用）。 */
    private static int forceEvent(CommandSourceStack source, String eventId) {
        if (!(source.getEntity() instanceof ServerPlayer player)) {
            source.sendFailure(Component.literal("Only a player can force a daily event"));
            return 0;
        }
        if (!SixtySecondsMod.isActive(player.level())
                || !net.exmo.sixty_seconds.logic.SixtySecondsDailyEvents.force(player, eventId)) {
            source.sendFailure(Component.translatable("message.sixty_seconds.sixty_seconds.devent.force_fail"));
            return 0;
        }
        return 1;
    }

    private static int airdrop(CommandSourceStack source, int x, int z) {
        if (net.exmo.sixty_seconds.logic.SixtySecondsAirdrop.drop(source.getLevel(), x, z)) {
            return 1;
        }
        source.sendFailure(Component.translatable("message.sixty_seconds.sixty_seconds.airdrop_no_ground"));
        return 0;
    }

    private static int airdropRandom(CommandSourceStack source) {
        if (net.exmo.sixty_seconds.logic.SixtySecondsAirdrop.dropRandom(source.getLevel())) {
            return 1;
        }
        source.sendFailure(Component.translatable("message.sixty_seconds.sixty_seconds.airdrop_no_zone"));
        return 0;
    }

    /** 打开空投资源自定义编辑 GUI（创造模式）。 */
    private static int openAirdropEdit(CommandSourceStack source) {
        if (!(source.getEntity() instanceof ServerPlayer player)) {
            return 0;
        }
        net.exmo.sixty_seconds.bridge.fabric.ServerPlayNetworking.send(player,
                new net.exmo.sixty_seconds.network.OpenAirdropEditS2CPacket(
                        net.exmo.sixty_seconds.loot.SixtySecondsLootStore.get(player.serverLevel())));
        return 1;
    }

    /** 管理员：列出所有队伍的 住宅/避难所/探索区 出生点坐标；点击坐标一键传送（悬浮显示提示）。 */
    private static int listHomes(CommandSourceStack source) {
        if (!(source.getEntity() instanceof net.minecraft.server.level.ServerPlayer player)) {
            source.sendFailure(Component.literal("Only a player can use this"));
            return 0;
        }
        net.exmo.sixty_seconds.state.SixtySecondsState.Data data =
                net.exmo.sixty_seconds.state.SixtySecondsState.get(player.serverLevel());
        if (data.teams.isEmpty()) {
            source.sendFailure(Component.translatable("message.sixty_seconds.sixty_seconds.homes_empty"));
            return 0;
        }
        source.sendSuccess(() -> Component.translatable("message.sixty_seconds.sixty_seconds.homes_header",
                data.teams.size()).withStyle(ChatFormatting.GOLD), false);
        for (net.exmo.sixty_seconds.state.SixtySecondsState.TeamData team : data.teams.values()) {
            // 成员名列表
            StringBuilder members = new StringBuilder();
            for (java.util.UUID uuid : team.members) {
                var member = player.getServer().getPlayerList().getPlayer(uuid);
                if (members.length() > 0) {
                    members.append(", ");
                }
                members.append(member != null ? member.getGameProfile().getName() : "?");
            }
            net.minecraft.network.chat.MutableComponent line = Component.literal("§e#" + (team.teamId + 1) + " §7[")
                    .append(Component.literal(members.toString()).withStyle(ChatFormatting.GRAY))
                    .append(Component.literal("§7] "));
            line.append(tpLink("message.sixty_seconds.sixty_seconds.homes_residential",
                    team.residentialSpawn, ChatFormatting.GREEN));
            line.append(tpLink("message.sixty_seconds.sixty_seconds.homes_shelter",
                    team.shelterSpawn, ChatFormatting.AQUA));
            line.append(tpLink("message.sixty_seconds.sixty_seconds.homes_search",
                    team.searchZoneSpawn, ChatFormatting.LIGHT_PURPLE));
            source.sendSuccess(() -> line, false);
        }
        return data.teams.size();
    }

    /** 一段可点击的传送链接：`名称(x,y,z)`，点击执行 /tp，悬浮显示提示；坐标缺失显示灰色占位。 */
    private static Component tpLink(String nameKey, net.minecraft.core.BlockPos pos, ChatFormatting color) {
        if (pos == null) {
            return Component.literal(" ").append(
                    Component.translatable(nameKey).withStyle(ChatFormatting.DARK_GRAY))
                    .append(Component.literal("(-)").withStyle(ChatFormatting.DARK_GRAY));
        }
        String coords = pos.getX() + " " + pos.getY() + " " + pos.getZ();
        return Component.literal(" ").append(Component.translatable(nameKey)
                .append(Component.literal("(" + pos.getX() + "," + pos.getY() + "," + pos.getZ() + ")"))
                .withStyle(style -> style.withColor(color)
                        .withClickEvent(new net.minecraft.network.chat.ClickEvent(
                                net.minecraft.network.chat.ClickEvent.Action.RUN_COMMAND, "/tp @s " + coords))
                        .withHoverEvent(new net.minecraft.network.chat.HoverEvent(
                                net.minecraft.network.chat.HoverEvent.Action.SHOW_TEXT,
                                Component.translatable("message.sixty_seconds.sixty_seconds.homes_click_tp")))));
    }

    private static int backupSave(CommandSourceStack source, net.minecraft.server.level.ServerPlayer target) {
        if (net.exmo.sixty_seconds.logic.SixtySecondsReconnect.save(target)) {
            source.sendSuccess(() -> Component.translatable(
                    "message.sixty_seconds.sixty_seconds.backup_saved", target.getGameProfile().getName()), true);
            return 1;
        }
        source.sendFailure(Component.translatable("message.sixty_seconds.sixty_seconds.backup_no_team"));
        return 0;
    }

    private static int backupRestore(CommandSourceStack source, net.minecraft.server.level.ServerPlayer target) {
        if (net.exmo.sixty_seconds.logic.SixtySecondsReconnect.restore(target)) {
            source.sendSuccess(() -> Component.translatable(
                    "message.sixty_seconds.sixty_seconds.backup_restored", target.getGameProfile().getName()), true);
            return 1;
        }
        source.sendFailure(Component.translatable("message.sixty_seconds.sixty_seconds.backup_none"));
        return 0;
    }

    private static int backupList(CommandSourceStack source) {
        source.sendSuccess(() -> Component.translatable("message.sixty_seconds.sixty_seconds.backup_count",
                net.exmo.sixty_seconds.logic.SixtySecondsReconnect.backupCount()), false);
        return 1;
    }

    private static int showInfo(CommandSourceStack source) {
        if (!(source.getEntity() instanceof net.minecraft.server.level.ServerPlayer player)) {
            source.sendFailure(Component.literal("Only a player can view team info"));
            return 0;
        }
        net.exmo.sixty_seconds.logic.SixtySecondsTeamInfo.send(player);
        return 1;
    }

    private static int openTechTree(CommandSourceStack source) {
        if (!(source.getEntity() instanceof net.minecraft.server.level.ServerPlayer player)) {
            source.sendFailure(Component.literal("Only a player can open the tech tree"));
            return 0;
        }
        net.exmo.sixty_seconds.logic.SixtySecondsTechTree.open(player);
        return 1;
    }

    private static int setDay(CommandSourceStack source, int day) {
        if (!SixtySecondsMod.isActive(source.getLevel())) {
            source.sendFailure(Component.translatable("message.sixty_seconds.sixty_seconds.cmd_not_running"));
            return 0;
        }
        if (!net.exmo.sixty_seconds.logic.SixtySecondsManager.forceDay(source.getLevel(), day)) {
            source.sendFailure(Component.translatable("message.sixty_seconds.sixty_seconds.cmd_not_running"));
            return 0;
        }
        source.sendSuccess(() -> Component.translatable("message.sixty_seconds.sixty_seconds.cmd_day_set", day), true);
        return 1;
    }

    private static int setTime(CommandSourceStack source, String timeName) {
        if (!SixtySecondsMod.isActive(source.getLevel())
                || !net.exmo.sixty_seconds.logic.SixtySecondsManager.forceTime(source.getLevel(), timeName)) {
            source.sendFailure(Component.translatable("message.sixty_seconds.sixty_seconds.cmd_not_running"));
            return 0;
        }
        source.sendSuccess(() -> Component.translatable("message.sixty_seconds.sixty_seconds.cmd_time_set", timeName), true);
        return 1;
    }

    private static int openTeamLobby(CommandSourceStack source) {
        if (!(source.getEntity() instanceof net.minecraft.server.level.ServerPlayer player)) {
            source.sendFailure(Component.literal("Only a player can open the team lobby"));
            return 0;
        }
        net.exmo.sixty_seconds.logic.SixtySecondsTeamLobby.open(player);
        return 1;
    }

    private static int reachSurvivors(CommandSourceStack source) {
        if (!(source.getEntity() instanceof net.minecraft.server.level.ServerPlayer player)
                || !SixtySecondsMod.isActive(player.level())) {
            return 0;
        }
        return net.exmo.sixty_seconds.logic.SixtySecondsWinConditions.reachSurvivorCamp(player) ? 1 : 0;
    }

    /** 数值状态字段（0..100）。 */
    private static final String[] NUMERIC_FIELDS = { "health", "hunger", "thirst", "sanity", "pollution" };
    /** 布尔状态字段。 */
    private static final String[] FLAG_FIELDS = { "downed", "monster", "sick" };

    /**
     * {@code /60s set <player> <field> <value>} 管理指令树：
     * 五个数值状态（0..100）+ 三个状态位（downed/monster/sick）+ revive 快捷救起。
     */
    private static com.mojang.brigadier.builder.LiteralArgumentBuilder<CommandSourceStack> buildSetCommand() {
        var playerNode = argument("player", net.minecraft.commands.arguments.EntityArgument.player());
        for (String field : NUMERIC_FIELDS) {
            playerNode.then(literal(field)
                    .then(argument("value", IntegerArgumentType.integer(0, 100))
                            .executes(context -> setNumericStat(context.getSource(),
                                    net.minecraft.commands.arguments.EntityArgument.getPlayer(context, "player"),
                                    field, IntegerArgumentType.getInteger(context, "value")))));
        }
        for (String field : FLAG_FIELDS) {
            playerNode.then(literal(field)
                    .then(argument("value", com.mojang.brigadier.arguments.BoolArgumentType.bool())
                            .executes(context -> setFlagStat(context.getSource(),
                                    net.minecraft.commands.arguments.EntityArgument.getPlayer(context, "player"),
                                    field, com.mojang.brigadier.arguments.BoolArgumentType.getBool(context, "value")))));
        }
        playerNode.then(literal("revive").executes(context -> setFlagStat(context.getSource(),
                net.minecraft.commands.arguments.EntityArgument.getPlayer(context, "player"), "downed", false)));
        return literal("set")
                .requires(source -> source.hasPermission(2))
                .then(playerNode);
    }

    private static int setNumericStat(CommandSourceStack source, ServerPlayer target, String field, int value) {
        if (!SixtySecondsMod.isActive(source.getLevel())) {
            source.sendFailure(Component.translatable("message.sixty_seconds.sixty_seconds.cmd_not_running"));
            return 0;
        }
        var stats = net.exmo.sixty_seconds.component.SixtySecondsStatsComponent.KEY.get(target);
        switch (field) {
            case "health" -> stats.health = value;
            case "hunger" -> stats.hunger = value;
            case "thirst" -> stats.thirst = value;
            case "sanity" -> stats.sanity = value;
            case "pollution" -> stats.pollution = value;
            default -> {
                return 0;
            }
        }
        stats.sync();
        // health 设 0 按正常受伤归零流程走（首次倒地 / 当日第二次直接死亡）
        if ("health".equals(field) && value <= 0 && !stats.downed && !stats.monster) {
            net.exmo.sixty_seconds.logic.SixtySecondsHealthSystem.onHealthZero(target, true, null);
        }
        source.sendSuccess(() -> Component.translatable("message.sixty_seconds.sixty_seconds.cmd_stat_set",
                target.getGameProfile().getName(), field, value), true);
        return 1;
    }

    private static int setFlagStat(CommandSourceStack source, ServerPlayer target, String field, boolean value) {
        if (!SixtySecondsMod.isActive(source.getLevel())) {
            source.sendFailure(Component.translatable("message.sixty_seconds.sixty_seconds.cmd_not_running"));
            return 0;
        }
        var stats = net.exmo.sixty_seconds.component.SixtySecondsStatsComponent.KEY.get(target);
        switch (field) {
            case "downed" -> {
                if (value) {
                    net.exmo.sixty_seconds.logic.SixtySecondsHealthSystem.forceDown(target);
                } else if (stats.downed) {
                    net.exmo.sixty_seconds.logic.SixtySecondsHealthSystem.revive(target, stats);
                }
            }
            case "monster" -> {
                stats.monster = value;
                if (!value) {
                    stats.sanZeroTick = 0;
                }
                stats.sync();
            }
            case "sick" -> {
                if (value) {
                    net.exmo.sixty_seconds.logic.SixtySecondsSicknessSystem.makeSick(target);
                } else {
                    net.exmo.sixty_seconds.logic.SixtySecondsSicknessSystem.cure(target);
                }
            }
            default -> {
                return 0;
            }
        }
        source.sendSuccess(() -> Component.translatable("message.sixty_seconds.sixty_seconds.cmd_stat_set",
                target.getGameProfile().getName(), field, value), true);
        return 1;
    }

    private static int sacrifice(CommandSourceStack source) {
        if (!(source.getEntity() instanceof net.minecraft.server.level.ServerPlayer player)) {
            source.sendFailure(Component.literal("Only a player can sacrifice"));
            return 0;
        }
        if (!SixtySecondsMod.isActive(player.level())) {
            return 0;
        }
        return net.exmo.sixty_seconds.logic.SixtySecondsMonsterSystem.sacrifice(player) ? 1 : 0;
    }

    /** 对局模式：{@code NORMAL} 仅主世界末日玩法；{@code OCEAN} 额外启用海岛远征（海洋维度群岛）。 */
    private enum StartMode {
        NORMAL, OCEAN
    }

    /** 将命令中的模式词解析为 {@link StartMode}；未知值回退 normal 并提示。 */
    private static StartMode parseMode(String raw) {
        if ("ocean".equalsIgnoreCase(raw)) {
            return StartMode.OCEAN;
        }
        if (raw != null && !"normal".equalsIgnoreCase(raw)) {
            // 容错：非 normal/ocean 视为拼写错误，回退 normal
        }
        return StartMode.NORMAL;
    }

    /**
     * /60s build <all|房子|庇护所> [建筑名称] —— 仅预建住宅/避难所（不开始游戏）。
     * 先按当前在线人数预计算队伍、算出所需建造数量，再在指令输入玩家脚下就地建好（整座竞技场水平平移到玩家处）。
     * 建好后把几何数据存入 SixtySecondsMod.PREBUILT_*，/60s start 若队伍数一致则跳过建造阶段直接进入建筑。
     */
    private static int buildCommand(CommandSourceStack source, String type, String name) {
        ServerPlayer player = source.getPlayer();
        if (player == null) {
            source.sendFailure(Component.translatable("message.sixty_seconds.sixty_seconds.build_need_player"));
            return 0;
        }
        ServerLevel level = player.serverLevel();
        if (SixtySecondsMod.RUNNING) {
            source.sendFailure(Component.translatable("message.sixty_seconds.sixty_seconds.build_running"));
            return 0;
        }
        // 解析并补全区域配置（与 begin 的自动套用默认区配置一致）
        net.exmo.sixty_seconds.config.SixtySecondsConfig config =
                net.exmo.sixty_seconds.config.SixtySecondsConfigStore.current(level).orElse(null);
        if (config == null || !config.isComplete()) {
            config = net.exmo.sixty_seconds.logic.SixtySecondsManager.buildDefaultArenaConfig(level, config);
        }
        if (config == null || !config.isComplete()) {
            source.sendFailure(Component.translatable("message.sixty_seconds.sixty_seconds.build_config_incomplete"));
            return 0;
        }
        int mask;
        String typeKey;
        if ("房子".equals(type)) {
            mask = net.exmo.sixty_seconds.arena.SixtySecondsArena.BUILD_RESIDENTIAL;
            typeKey = "message.sixty_seconds.sixty_seconds.build_type_residential";
        } else if ("庇护所".equals(type)) {
            mask = net.exmo.sixty_seconds.arena.SixtySecondsArena.BUILD_SHELTER;
            typeKey = "message.sixty_seconds.sixty_seconds.build_type_shelter";
        } else {
            mask = net.exmo.sixty_seconds.arena.SixtySecondsArena.BUILD_ALL;
            typeKey = "message.sixty_seconds.sixty_seconds.build_type_all";
        }
        // 名称覆盖：深拷贝配置后再改模板文件名，避免污染 /60s_area 持久化的区域配置
        if (name != null && !name.isBlank()) {
            if (net.exmo.sixty_seconds.arena.SixtySecondsArena.loadTemplate(level, name) == null) {
                source.sendFailure(Component.translatable("message.sixty_seconds.sixty_seconds.build_template_not_found", name));
            } else {
                com.google.gson.Gson gson = new com.google.gson.Gson();
                net.exmo.sixty_seconds.config.SixtySecondsConfig copy =
                        gson.fromJson(gson.toJson(config), net.exmo.sixty_seconds.config.SixtySecondsConfig.class);
                if (mask != net.exmo.sixty_seconds.arena.SixtySecondsArena.BUILD_SHELTER) copy.residentialTemplateFile = name;
                if (mask != net.exmo.sixty_seconds.arena.SixtySecondsArena.BUILD_RESIDENTIAL) copy.shelterTemplateFile = name;
                config = copy;
            }
        }
        // 先按当前在线人数预计算队伍，确定要建造的队伍/建筑数量
        java.util.List<java.util.UUID> participants = new java.util.ArrayList<>();
        for (ServerPlayer p : level.players()) participants.add(p.getUUID());
        net.exmo.sixty_seconds.logic.SixtySecondsTeamAllocator.Result alloc =
                net.exmo.sixty_seconds.logic.SixtySecondsTeamAllocator.allocate(participants,
                        net.exmo.sixty_seconds.logic.SixtySecondsTeamLobby.partiesForAllocation(level.getServer()),
                        new java.util.Random(level.getRandom().nextLong()));
        int teamCount = Math.max(1, alloc.teams().size());
        // 在指令输入玩家脚下就地预建：以玩家坐标为锚点，整座竞技场水平平移到此处
        net.minecraft.core.BlockPos anchor = player.blockPosition();
        net.exmo.sixty_seconds.state.SixtySecondsState.Data data = new net.exmo.sixty_seconds.state.SixtySecondsState.Data();
        for (int i = 0; i < teamCount; i++) {
            data.teams.put(i, new net.exmo.sixty_seconds.state.SixtySecondsState.TeamData(i));
        }
        source.sendSuccess(() -> Component.translatable("message.sixty_seconds.sixty_seconds.build_start",
                        Component.translatable(typeKey), teamCount, teamCount)
                .withStyle(net.minecraft.ChatFormatting.YELLOW), true);
        net.exmo.sixty_seconds.arena.SixtySecondsArena.build(level, data, config, () -> {
            SixtySecondsMod.PREBUILT_DATA = data;
            SixtySecondsMod.PREBUILT_MASK = mask;
            SixtySecondsMod.PREBUILT_ANCHOR = anchor;
            for (ServerPlayer p : level.players()) {
                p.displayClientMessage(Component.translatable("message.sixty_seconds.sixty_seconds.build_done", teamCount)
                        .withStyle(net.minecraft.ChatFormatting.GREEN), true);
            }
        }, mask, anchor);
        return 1;
    }

    private static int start(CommandSourceStack source, StartMode mode, int days, boolean forceAll) {
        if (SixtySecondsMod.MODE == null) {
            source.sendFailure(Component.literal("60s mode not initialized"));
            return 0;
        }
        var mainLevel = source.getLevel();
        ServerLevel ocean = mainLevel.getServer().getLevel(SixtySeconds.OCEAN_DIMENSION);
        // 游戏可能运行在主世界或海洋维度，二者任一在跑都视为进行中
        boolean running = SixtySecGameWorldComponent.KEY.get(mainLevel).isRunning()
                || (ocean != null && SixtySecGameWorldComponent.KEY.get(ocean).isRunning());
        if (running) {
            source.sendFailure(Component.translatable("game.start_error.game_running"));
            return 0;
        }

        // 配置按地图名共享（主世界与海洋维度同名地图读同一文件），天数写入当前世界即可
        var config = net.exmo.sixty_seconds.config.SixtySecondsConfigStore.current(mainLevel)
                .orElseGet(net.exmo.sixty_seconds.config.SixtySecondsConfig::new);
        // days：-1 表示无尽模式；>=0 直接用指定天数；缺省（/60s start 不带 days）一律用默认 7 天，
        // 避免旧 bug（曾误用 MODE.defaultStartTime=60 被钳成 30）在配置文件里残留的污染值继续生效。
        int resolvedDays = days >= 0 ? days
                : net.exmo.sixty_seconds.logic.SixtySecondsManager.DEFAULT_TOTAL_DAYS;
        config.totalDays = resolvedDays;
        net.exmo.sixty_seconds.config.SixtySecondsConfigStore.save(mainLevel, config);

        // force_all_players: 将所有参与中的玩家（未 opt-out）强制纳入就绪列表，
        // 使其无论身处何地都能加入游戏
        if (forceAll) {
            ParticipationComponent participation = ParticipationComponent.KEY.get(mainLevel);
            List<ServerPlayer> allPlayers = mainLevel.getServer().getPlayerList().getPlayers();
            List<UUID> forcedReady = allPlayers.stream()
                    .filter(participation::isParticipating)
                    .map(ServerPlayer::getUUID)
                    .toList();
            GameUtils.setForcedReadyPlayers(forcedReady);
        }

        if (mode == StartMode.OCEAN) {
            // 海岛模式：整局 60 秒运行于海洋维度。
            // 住宅与庇护所（竞技场）直接生成在海洋维度内（Y=-40 地板），房车落在岛屿陆地返回本维度庇护所。
            if (ocean == null) {
                source.sendFailure(Component.translatable("commands.60s.start_ocean_dim_missing"));
                return 0;
            }
            SixtySecondsIslands.ensureOceanStarted(ocean);
            // The ocean game must be started from inside the ocean dimension.
            // GameUtils intentionally collects participants from the whole
            // server, so merely passing `ocean` here does not move them there.
            // Move the selected participants first; the normal 60s build
            // callback will later place them in their assigned shelters.
            List<ServerPlayer> oceanPlayers = GameUtils.getStartingPlayers(mainLevel);
            net.minecraft.core.BlockPos oceanSpawn = OceanCreatureCommand.computeOceanSpawn(ocean);
            for (int i = 0; i < oceanPlayers.size(); i++) {
                ServerPlayer player = oceanPlayers.get(i);
                // Keep players from spawning on top of each other while the
                // ocean arena is being prepared. The final shelter teleport
                // remains handled by SixtySecondsManager.
                int column = i % 5;
                int row = i / 5;
                double x = oceanSpawn.getX() + 0.5D + (column - 2) * 2.0D;
                double z = oceanSpawn.getZ() + 0.5D + row * 2.0D;
                player.teleportTo(ocean, x, oceanSpawn.getY(), z,
                        player.getYRot(), player.getXRot());
            }
            GameUtils.startGame(ocean, SixtySecondsMod.MODE, 0);
            if (resolvedDays < 0) {
                source.sendSuccess(() -> Component.translatable("commands.60s.start_endless",
                        SixtySecondsMod.MODE.toString()).withStyle(ChatFormatting.GREEN), true);
            } else {
                source.sendSuccess(() -> Component.translatable("commands.60s.start_days",
                        SixtySecondsMod.MODE.toString(), resolvedDays).withStyle(ChatFormatting.GREEN), true);
            }
            source.sendSuccess(() -> Component.translatable("commands.60s.start_ocean_enabled")
                    .withStyle(ChatFormatting.AQUA), true);
            return 1;
        }

        // 常规：主世界开局（分钟倒计时为框架兼容占位，实际由天数决定结束）
        GameUtils.startGame(mainLevel, SixtySecondsMod.MODE, 0);
        if (resolvedDays < 0) {
            source.sendSuccess(() -> Component.translatable("commands.60s.start_endless",
                    SixtySecondsMod.MODE.toString()).withStyle(ChatFormatting.GREEN), true);
        } else {
            source.sendSuccess(() -> Component.translatable("commands.60s.start_days",
                    SixtySecondsMod.MODE.toString(), resolvedDays).withStyle(ChatFormatting.GREEN), true);
        }
        return 1;
    }

    /** 管理员：切换「晚上自动刷新夜袭者」（按图配置持久化，默认关）。 */
    private static int setNightAssault(CommandSourceStack source, boolean enabled) {
        var level = source.getLevel();
        var config = net.exmo.sixty_seconds.config.SixtySecondsConfigStore.current(level)
                .orElseGet(net.exmo.sixty_seconds.config.SixtySecondsConfig::new);
        config.nightAssaultEnabled = enabled;
        net.exmo.sixty_seconds.config.SixtySecondsConfigStore.save(level, config);
        source.sendSuccess(() -> Component.translatable(enabled
                ? "message.sixty_seconds.sixty_seconds.assault_enabled"
                : "message.sixty_seconds.sixty_seconds.assault_disabled").withStyle(ChatFormatting.GREEN), true);
        return 1;
    }

    /** 管理员：查看「晚上自动刷新夜袭者」当前状态。 */
    private static int showNightAssault(CommandSourceStack source) {
        boolean enabled = net.exmo.sixty_seconds.config.SixtySecondsConfigStore.current(source.getLevel())
                .map(config -> config.nightAssaultEnabled).orElse(false);
        source.sendSuccess(() -> Component.translatable(enabled
                ? "message.sixty_seconds.sixty_seconds.assault_enabled"
                : "message.sixty_seconds.sixty_seconds.assault_disabled"), false);
        return 1;
    }

    /** 管理员：切换 PVE 开关（探索区游荡怪 + 夜晚 Boss，按图配置持久化，默认开）。 */
    private static int setPve(CommandSourceStack source, boolean enabled) {
        var level = net.exmo.sixty_seconds.logic.EncounterState.source(source.getLevel());
        var config = net.exmo.sixty_seconds.config.SixtySecondsConfigStore.current(level)
                .orElseGet(net.exmo.sixty_seconds.config.SixtySecondsConfig::new);
        config.pveEnabled = enabled;
        net.exmo.sixty_seconds.config.SixtySecondsConfigStore.save(level, config);
        source.sendSuccess(() -> Component.translatable(enabled
                ? "message.sixty_seconds.sixty_seconds.pve_enabled"
                : "message.sixty_seconds.sixty_seconds.pve_disabled").withStyle(ChatFormatting.GREEN), true);
        return 1;
    }

    /** 管理员：查看 PVE 开关当前状态。 */
    private static int showPve(CommandSourceStack source) {
        boolean enabled = net.exmo.sixty_seconds.config.SixtySecondsConfigStore.current(net.exmo.sixty_seconds.logic.EncounterState.source(source.getLevel()))
                .map(config -> config.pveEnabled).orElse(true);
        source.sendSuccess(() -> Component.translatable(enabled
                ? "message.sixty_seconds.sixty_seconds.pve_enabled"
                : "message.sixty_seconds.sixty_seconds.pve_disabled"), false);
        return 1;
    }

    /**
     * 管理员：设置本局总游戏日数（按图配置持久化，默认 7）。
     * 已开局时立即生效：下发新的 totalDays 给客户端 HUD，并按新值重新判定是否已到最终日。
     */
    private static int setTotalDays(CommandSourceStack source, int days) {
        var level = source.getLevel();
        var config = net.exmo.sixty_seconds.config.SixtySecondsConfigStore.current(level)
                .orElseGet(net.exmo.sixty_seconds.config.SixtySecondsConfig::new);
        config.totalDays = days;
        net.exmo.sixty_seconds.config.SixtySecondsConfigStore.save(level, config);
        // 局中改：把新总日数补发给在场玩家，HUD 的「第 X/N 天」立刻更新
        net.exmo.sixty_seconds.logic.SixtySecondsManager.resyncTotalDays(level);
        source.sendSuccess(() -> Component.translatable(
                "message.sixty_seconds.sixty_seconds.days_set", days).withStyle(ChatFormatting.GREEN), true);
        return 1;
    }

    /** 管理员：查看本局总游戏日数。 */
    private static int showTotalDays(CommandSourceStack source) {
        int days = net.exmo.sixty_seconds.logic.SixtySecondsManager.totalDays(source.getLevel());
        source.sendSuccess(() -> Component.translatable(
                "message.sixty_seconds.sixty_seconds.days_show", days), false);
        return 1;
    }

    /** 管理员：切换中途自动入队开关（新玩家自动补入未满队伍，按图配置持久化，默认开）。 */
    private static int setAutoJoin(CommandSourceStack source, boolean enabled) {
        var level = source.getLevel();
        var config = net.exmo.sixty_seconds.config.SixtySecondsConfigStore.current(level)
                .orElseGet(net.exmo.sixty_seconds.config.SixtySecondsConfig::new);
        config.autoJoinEnabled = enabled;
        net.exmo.sixty_seconds.config.SixtySecondsConfigStore.save(level, config);
        source.sendSuccess(() -> Component.translatable(enabled
                ? "message.sixty_seconds.sixty_seconds.autojoin_enabled"
                : "message.sixty_seconds.sixty_seconds.autojoin_disabled").withStyle(ChatFormatting.GREEN), true);
        return 1;
    }

    /**
     * 管理员：切换「避难所生成在探索区出口门上」（按图配置持久化，默认开）。
     * 下一次建图生效；未登记锚点门时给出提示（建图会回退网格克隆）。
     */
    private static int setShelterAtDoor(CommandSourceStack source, boolean enabled) {
        var level = source.getLevel();
        var config = net.exmo.sixty_seconds.config.SixtySecondsConfigStore.current(level)
                .orElseGet(net.exmo.sixty_seconds.config.SixtySecondsConfig::new);
        config.shelterAtSearchDoorEnabled = enabled;
        net.exmo.sixty_seconds.config.SixtySecondsConfigStore.save(level, config);
        source.sendSuccess(() -> Component.translatable(enabled
                ? "message.sixty_seconds.sixty_seconds.shelter_at_door_enabled"
                : "message.sixty_seconds.sixty_seconds.shelter_at_door_disabled").withStyle(ChatFormatting.GREEN), true);
        if (enabled && config.shelterAnchorDoor == null) {
            source.sendSuccess(() -> Component.translatable(
                    "message.sixty_seconds.sixty_seconds.shelter_at_door_no_anchor")
                    .withStyle(ChatFormatting.YELLOW), false);
        }
        return 1;
    }

    /** 管理员：查看「避难所生成在探索区出口门上」当前状态。 */
    private static int showShelterAtDoor(CommandSourceStack source) {
        boolean enabled = net.exmo.sixty_seconds.config.SixtySecondsConfigStore.current(source.getLevel())
                .map(config -> config.shelterAtSearchDoorEnabled).orElse(true);
        source.sendSuccess(() -> Component.translatable(enabled
                ? "message.sixty_seconds.sixty_seconds.shelter_at_door_enabled"
                : "message.sixty_seconds.sixty_seconds.shelter_at_door_disabled"), false);
        return 1;
    }

    /**
     * 管理员：切换「海图扬帆传送 / 返回住所」（按图配置持久化，默认关=玩家自己乘船去岛）。
     * 立即生效；关闭时把在途的扬帆/返航倒计时一并取消，海图重发以更新客户端按钮状态。
     */
    private static int setSeaTeleport(CommandSourceStack source, boolean enabled) {
        var level = source.getLevel();
        var config = net.exmo.sixty_seconds.config.SixtySecondsConfigStore.current(level)
                .orElseGet(net.exmo.sixty_seconds.config.SixtySecondsConfig::new);
        config.seaChartTeleportEnabled = enabled;
        net.exmo.sixty_seconds.config.SixtySecondsConfigStore.save(level, config);
        net.exmo.sixty_seconds.island.SixtySecondsIslands.onTeleportToggled(level, enabled);
        source.sendSuccess(() -> Component.translatable(enabled
                ? "message.sixty_seconds.sixty_seconds.sea_teleport_enabled"
                : "message.sixty_seconds.sixty_seconds.sea_teleport_disabled").withStyle(ChatFormatting.GREEN), true);
        return 1;
    }

    /** 管理员：查看「海图扬帆传送 / 返回住所」当前状态。 */
    private static int showSeaTeleport(CommandSourceStack source) {
        boolean enabled = net.exmo.sixty_seconds.config.SixtySecondsConfigStore.current(source.getLevel())
                .map(config -> config.seaChartTeleportEnabled).orElse(false);
        source.sendSuccess(() -> Component.translatable(enabled
                ? "message.sixty_seconds.sixty_seconds.sea_teleport_enabled"
                : "message.sixty_seconds.sixty_seconds.sea_teleport_disabled"), false);
        return 1;
    }

    /**
     * 管理员：切换自动复活（按图持久化，默认开）。关掉时正在等复活的人会在下一秒被
     * {@code SixtySecondsAutoRevive.tick} 作废倒计时——不复活，也不让 HUD 一直挂着。
     */
    private static int setAutoRevive(CommandSourceStack source, boolean enabled) {
        var level = source.getLevel();
        var config = net.exmo.sixty_seconds.config.SixtySecondsConfigStore.current(level)
                .orElseGet(net.exmo.sixty_seconds.config.SixtySecondsConfig::new);
        config.autoReviveEnabled = enabled;
        net.exmo.sixty_seconds.config.SixtySecondsConfigStore.save(level, config);
        source.sendSuccess(() -> Component.translatable(enabled
                ? "message.sixty_seconds.sixty_seconds.autorevive_enabled"
                : "message.sixty_seconds.sixty_seconds.autorevive_disabled",
                config.autoReviveIntervalSeconds).withStyle(ChatFormatting.GREEN), true);
        return 1;
    }

    /**
     * 管理员：设置复活间隔（秒，按图持久化）。只影响<b>此后</b>的死亡——已在倒计时中的按死亡当时的间隔走完，
     * 免得改一下把在等的人瞬间拉活或永久卡住。
     */
    private static int setReviveInterval(CommandSourceStack source, int seconds) {
        var level = source.getLevel();
        var config = net.exmo.sixty_seconds.config.SixtySecondsConfigStore.current(level)
                .orElseGet(net.exmo.sixty_seconds.config.SixtySecondsConfig::new);
        config.autoReviveIntervalSeconds = seconds;
        net.exmo.sixty_seconds.config.SixtySecondsConfigStore.save(level, config);
        source.sendSuccess(() -> Component.translatable(
                "message.sixty_seconds.sixty_seconds.autorevive_interval_set", seconds)
                .withStyle(ChatFormatting.GREEN), true);
        return seconds;
    }

    /**
     * 管理员：设置本局自动复活次数上限（-1=无限，0=禁用，n>0=每名玩家本局最多 n 次；按图持久化）。
     * 局中改会立即影响<b>已在等待中</b>的玩家——若其 {@code reviveCount} 已 ≥ 新上限，倒计时作废、不复活。
     */
    private static int setReviveLimit(CommandSourceStack source, int count) {
        var level = source.getLevel();
        var config = net.exmo.sixty_seconds.config.SixtySecondsConfigStore.current(level)
                .orElseGet(net.exmo.sixty_seconds.config.SixtySecondsConfig::new);
        config.autoReviveMaxUses = count;
        net.exmo.sixty_seconds.config.SixtySecondsConfigStore.save(level, config);
        source.sendSuccess(() -> Component.translatable(
                "message.sixty_seconds.sixty_seconds.autorevive_limit_set", count)
                .withStyle(ChatFormatting.GREEN), true);
        return count;
    }

    /** 管理员：查看自动复活开关、间隔与次数上限。 */
    private static int showAutoRevive(CommandSourceStack source) {
        var config = net.exmo.sixty_seconds.config.SixtySecondsConfigStore.current(source.getLevel())
                .orElseGet(net.exmo.sixty_seconds.config.SixtySecondsConfig::new);
        source.sendSuccess(() -> Component.translatable(
                "message.sixty_seconds.sixty_seconds.autorevive_status",
                config.autoReviveEnabled ? "§aON" : "§cOFF",
                config.autoReviveIntervalSeconds,
                config.autoReviveMaxUses < 0 ? "∞" : String.valueOf(config.autoReviveMaxUses))
                .withStyle(ChatFormatting.GRAY), false);
        return 1;
    }

    // ═══════════════════════════════════════════════════════════
    // NPC 搭图指令（/60s npc ...）——与 NPC 放置器/调校器等价的键盘操作
    // ═══════════════════════════════════════════════════════════

    private static final String NPC_LANG = "message.sixty_seconds.sixty_seconds.npc.";

    /** 变体名 → 枚举（指令补全用）。 */
    private static java.util.List<String> npcVariantNames() {
        java.util.List<String> names = new java.util.ArrayList<>();
        for (var variant : net.exmo.sixty_seconds.entity.SixtySecondsNpcEntity.Variant.values()) {
            names.add(variant.name().toLowerCase(java.util.Locale.ROOT));
        }
        return names;
    }

    /**
     * {@code /60s npc ...} 指令树（全 OP）：
     * <ul>
     *   <li>{@code add <variant> [profile] [radius]} —— 在脚下登记一个生成点并放预览（=放置器右键）</li>
     *   <li>{@code list} —— 列出全部生成点（点击传送）</li>
     *   <li>{@code remove <index>} / {@code clear} —— 删单个 / 清空</li>
     *   <li>{@code preview} / {@code hide} —— 按配置重放全部预览 / 收起预览</li>
     *   <li>{@code profile <index> <name>} / {@code radius <index> <n>} —— 改已登记点的货架档案/驻守半径</li>
     *   <li>{@code pirate} —— 在准星附近海面立刻放一船海盗（测试用）</li>
     * </ul>
     */
    private static com.mojang.brigadier.builder.LiteralArgumentBuilder<CommandSourceStack> buildNpcCommand() {
        var add = literal("add");
        for (String name : npcVariantNames()) {
            add.then(literal(name)
                    .executes(c -> npcAdd(c.getSource(), name, "default", 8))
                    .then(argument("profile", StringArgumentType.word())
                            .executes(c -> npcAdd(c.getSource(), name,
                                    StringArgumentType.getString(c, "profile"), 8))
                            .then(argument("radius", IntegerArgumentType.integer(1, 64))
                                    .executes(c -> npcAdd(c.getSource(), name,
                                            StringArgumentType.getString(c, "profile"),
                                            IntegerArgumentType.getInteger(c, "radius"))))));
        }
        return literal("npc")
                .requires(source -> source.hasPermission(2))
                .then(add)
                .then(literal("list").executes(c -> npcList(c.getSource())))
                .then(literal("remove")
                        .then(argument("index", IntegerArgumentType.integer(1))
                                .executes(c -> npcRemove(c.getSource(),
                                        IntegerArgumentType.getInteger(c, "index")))))
                .then(literal("clear").executes(c -> npcClear(c.getSource())))
                .then(literal("preview").executes(c -> npcPreview(c.getSource())))
                .then(literal("hide").executes(c -> npcHide(c.getSource())))
                .then(literal("profile")
                        .then(argument("index", IntegerArgumentType.integer(1))
                                .then(argument("name", StringArgumentType.word())
                                        .executes(c -> npcProfile(c.getSource(),
                                                IntegerArgumentType.getInteger(c, "index"),
                                                StringArgumentType.getString(c, "name"))))))
                .then(literal("radius")
                        .then(argument("index", IntegerArgumentType.integer(1))
                                .then(argument("value", IntegerArgumentType.integer(1, 64))
                                        .executes(c -> npcRadius(c.getSource(),
                                                IntegerArgumentType.getInteger(c, "index"),
                                                IntegerArgumentType.getInteger(c, "value"))))))
                .then(literal("pirate").executes(c -> npcPirate(c.getSource())));
    }

    private static net.exmo.sixty_seconds.config.SixtySecondsConfig npcConfig(CommandSourceStack source) {
        return net.exmo.sixty_seconds.config.SixtySecondsConfigStore.current(source.getLevel())
                .orElseGet(net.exmo.sixty_seconds.config.SixtySecondsConfig::new);
    }

    private static void npcSave(CommandSourceStack source,
            net.exmo.sixty_seconds.config.SixtySecondsConfig config) {
        net.exmo.sixty_seconds.config.SixtySecondsConfigStore.save(source.getLevel(), config);
    }

    /** {@code npc add <variant> [profile] [radius]}：在执行者脚下登记生成点 + 放一只预览立牌。 */
    private static int npcAdd(CommandSourceStack source, String variantName, String profile, int radius) {
        if (!(source.getEntity() instanceof ServerPlayer player)) {
            source.sendFailure(Component.literal("Only a player can add an NPC spawn point"));
            return 0;
        }
        var variant = net.exmo.sixty_seconds.entity.SixtySecondsNpcEntity.Variant
                .valueOf(variantName.toUpperCase(java.util.Locale.ROOT));
        var config = npcConfig(source);
        if (config.npcSpawns == null) {
            config.npcSpawns = new java.util.ArrayList<>();
        }
        net.minecraft.core.BlockPos pos = player.blockPosition();
        var spawn = new net.exmo.sixty_seconds.config.SixtySecondsConfig.NpcSpawn(variant.id,
                new net.exmo.sixty_seconds.config.SixtySecondsConfig.Vec(pos.getX(), pos.getY(), pos.getZ()),
                player.getYRot());
        spawn.profile = profile;
        spawn.garrisonRadius = radius;
        config.npcSpawns.add(spawn);
        npcSave(source, config);
        net.exmo.sixty_seconds.logic.SixtySecondsNpcSpawner.spawnPreview(source.getLevel(), pos, variant,
                player.getYRot(), profile, radius);
        int count = config.npcSpawns.size();
        source.sendSuccess(() -> Component.translatable(NPC_LANG + "placed",
                Component.translatable(variant.nameKey()), pos.getX(), pos.getY(), pos.getZ(), count)
                .withStyle(ChatFormatting.GREEN), true);
        return count;
    }

    /** {@code npc list}：列出全部生成点（序号 = remove/profile/radius 用的 index，点击传送）。 */
    private static int npcList(CommandSourceStack source) {
        var config = npcConfig(source);
        if (config.npcSpawns == null || config.npcSpawns.isEmpty()) {
            source.sendFailure(Component.translatable(NPC_LANG + "list_empty"));
            return 0;
        }
        source.sendSuccess(() -> Component.translatable(NPC_LANG + "list_header", config.npcSpawns.size())
                .withStyle(ChatFormatting.GOLD), false);
        for (int i = 0; i < config.npcSpawns.size(); i++) {
            var spawn = config.npcSpawns.get(i);
            var variant = net.exmo.sixty_seconds.entity.SixtySecondsNpcEntity.Variant.byId(spawn.variant);
            int index = i + 1;
            var line = Component.literal("§e#" + index + " ")
                    .append(Component.translatable(variant.nameKey()).withStyle(ChatFormatting.AQUA))
                    .append(Component.literal(" §7[" + spawn.profile + " r=" + spawn.garrisonRadius + "]"))
                    .append(tpLink(NPC_LANG + "list_tp",
                            spawn.pos == null ? null : spawn.pos.toBlockPos(), ChatFormatting.LIGHT_PURPLE));
            source.sendSuccess(() -> line, false);
        }
        return config.npcSpawns.size();
    }

    /** {@code npc remove <index>}：删掉第 index 个生成点（1 起）。 */
    private static int npcRemove(CommandSourceStack source, int index) {
        var config = npcConfig(source);
        if (config.npcSpawns == null || index > config.npcSpawns.size()) {
            source.sendFailure(Component.translatable(NPC_LANG + "bad_index", index));
            return 0;
        }
        var removed = config.npcSpawns.remove(index - 1);
        npcSave(source, config);
        // 顺手清掉那附近的预览，免得配置删了立牌还杵着
        if (removed.pos != null) {
            net.minecraft.core.BlockPos at = removed.pos.toBlockPos();
            for (var npc : source.getLevel().getEntitiesOfClass(
                    net.exmo.sixty_seconds.entity.SixtySecondsNpcEntity.class,
                    new net.minecraft.world.phys.AABB(at).inflate(2.0),
                    net.exmo.sixty_seconds.entity.SixtySecondsNpcEntity::isEditorPreview)) {
                npc.discard();
            }
        }
        int left = config.npcSpawns.size();
        source.sendSuccess(() -> Component.translatable(NPC_LANG + "removed_index", index, left)
                .withStyle(ChatFormatting.YELLOW), true);
        return 1;
    }

    /** {@code npc clear}：清空全部生成点 + 收起预览。 */
    private static int npcClear(CommandSourceStack source) {
        var config = npcConfig(source);
        int had = config.npcSpawns == null ? 0 : config.npcSpawns.size();
        config.npcSpawns = new java.util.ArrayList<>();
        npcSave(source, config);
        net.exmo.sixty_seconds.logic.SixtySecondsNpcSpawner.clearPreviews(source.getLevel());
        source.sendSuccess(() -> Component.translatable(NPC_LANG + "cleared", had)
                .withStyle(ChatFormatting.YELLOW), true);
        return had;
    }

    /** {@code npc preview}：按当前配置重放全部预览立牌（先收起旧的，避免重影）。 */
    private static int npcPreview(CommandSourceStack source) {
        var level = source.getLevel();
        net.exmo.sixty_seconds.logic.SixtySecondsNpcSpawner.clearPreviews(level);
        var config = npcConfig(source);
        if (config.npcSpawns == null || config.npcSpawns.isEmpty()) {
            source.sendFailure(Component.translatable(NPC_LANG + "list_empty"));
            return 0;
        }
        int shown = 0;
        for (var spawn : config.npcSpawns) {
            if (spawn.pos == null) {
                continue;
            }
            net.exmo.sixty_seconds.logic.SixtySecondsNpcSpawner.spawnPreview(level, spawn.pos.toBlockPos(),
                    net.exmo.sixty_seconds.entity.SixtySecondsNpcEntity.Variant.byId(spawn.variant),
                    spawn.yaw, spawn.profile, spawn.garrisonRadius);
            shown++;
        }
        int count = shown;
        source.sendSuccess(() -> Component.translatable(NPC_LANG + "preview_shown", count)
                .withStyle(ChatFormatting.GREEN), true);
        return shown;
    }

    /** {@code npc hide}：收起全部预览立牌（配置不动）。 */
    private static int npcHide(CommandSourceStack source) {
        int n = net.exmo.sixty_seconds.logic.SixtySecondsNpcSpawner.clearPreviews(source.getLevel());
        source.sendSuccess(() -> Component.translatable(NPC_LANG + "preview_hidden", n)
                .withStyle(ChatFormatting.YELLOW), true);
        return n;
    }

    /** {@code npc profile <index> <name>}：改第 index 个生成点的商人货架档案。 */
    private static int npcProfile(CommandSourceStack source, int index, String name) {
        var config = npcConfig(source);
        if (config.npcSpawns == null || index > config.npcSpawns.size()) {
            source.sendFailure(Component.translatable(NPC_LANG + "bad_index", index));
            return 0;
        }
        config.npcSpawns.get(index - 1).profile = name;
        npcSave(source, config);
        source.sendSuccess(() -> Component.translatable(NPC_LANG + "profile_set", index, name)
                .withStyle(ChatFormatting.GREEN), true);
        return 1;
    }

    /** {@code npc radius <index> <n>}：改第 index 个生成点的驻守半径。 */
    private static int npcRadius(CommandSourceStack source, int index, int value) {
        var config = npcConfig(source);
        if (config.npcSpawns == null || index > config.npcSpawns.size()) {
            source.sendFailure(Component.translatable(NPC_LANG + "bad_index", index));
            return 0;
        }
        config.npcSpawns.get(index - 1).garrisonRadius = value;
        npcSave(source, config);
        source.sendSuccess(() -> Component.translatable(NPC_LANG + "radius_set", index, value)
                .withStyle(ChatFormatting.GREEN), true);
        return 1;
    }

    /** {@code npc pirate}：在执行者附近海面立刻放一船海盗（测试海上遭遇；不写配置）。 */
    private static int npcPirate(CommandSourceStack source) {
        if (!(source.getEntity() instanceof ServerPlayer player)) {
            source.sendFailure(Component.literal("Only a player can spawn a pirate"));
            return 0;
        }
        var level = source.getLevel();
        // 脚下得是水：否则船会摆在旱地上，看着像 bug（自动刷新走 findSeaSpot，这里是手动版的同等校验）
        if (!level.getFluidState(player.blockPosition()).is(net.minecraft.tags.FluidTags.WATER)) {
            source.sendFailure(Component.translatable(NPC_LANG + "pirate_fail"));
            return 0;
        }
        var pirate = net.exmo.sixty_seconds.logic.SixtySecondsNpcSpawner.spawnPirateOnBoat(level,
                player.blockPosition(), level.getRandom());
        if (pirate == null) {
            source.sendFailure(Component.translatable(NPC_LANG + "pirate_fail"));
            return 0;
        }
        source.sendSuccess(() -> Component.translatable(NPC_LANG + "pirate_spawned")
                .withStyle(ChatFormatting.GREEN), true);
        return 1;
    }

    /** 管理员：查看中途自动入队开关当前状态。 */
    private static int showAutoJoin(CommandSourceStack source) {
        boolean enabled = net.exmo.sixty_seconds.config.SixtySecondsConfigStore.current(source.getLevel())
                .map(config -> config.autoJoinEnabled).orElse(true);
        source.sendSuccess(() -> Component.translatable(enabled
                ? "message.sixty_seconds.sixty_seconds.autojoin_enabled"
                : "message.sixty_seconds.sixty_seconds.autojoin_disabled"), false);
        return 1;
    }

    /** 管理员：在自身位置立即刷指定等级 Boss（本模式进行中）。 */
    private static int spawnBoss(CommandSourceStack source, int bossLevel) {
        return spawnBoss(source, bossLevel, null);
    }

    /** 管理员：在自身/指令位置刷指定等级+变体 Boss。variantName 为 null 或无法识别时默认破坏者。
     *  不要求 60s 模式运行——任何维度、控制台均可刷。 */
    private static int spawnBoss(CommandSourceStack source, int bossLevel, String variantName) {
        net.minecraft.server.level.ServerLevel level = source.getLevel();
        net.minecraft.core.BlockPos raw = source.getEntity() instanceof ServerPlayer player
                ? player.blockPosition().relative(player.getDirection(), 4)
                : net.minecraft.core.BlockPos.containing(source.getPosition());
        // 找一个合法空位生成，避免体型大的 Boss 卡进方块被世界立即移除
        net.minecraft.core.BlockPos anchor = net.exmo.sixty_seconds.logic.SixtySecondsPveSystem
                .findSpawnSpot(level, raw, 1, 6, 2, 12, null, null);
        if (anchor == null) anchor = raw.above(2);
        final net.exmo.sixty_seconds.entity.SixtySecondsBossEntity.BossVariant variant;
        if (variantName != null) {
            try {
                variant = net.exmo.sixty_seconds.entity.SixtySecondsBossEntity.BossVariant.valueOf(variantName.toUpperCase());
            } catch (IllegalArgumentException e) {
                source.sendFailure(Component.translatable("commands.60s.boss_unknown_variant", variantName));
                return 0;
            }
        } else {
            variant = net.exmo.sixty_seconds.entity.SixtySecondsBossEntity.BossVariant.RAVAGER;
        }
        var boss = net.exmo.sixty_seconds.logic.SixtySecondsPveSystem.spawnBoss(
                level, anchor, bossLevel, false, variant, false, true);
        if (boss == null) {
            source.sendFailure(Component.literal("§c[60s] Boss 生成失败（位置可能不合法）。"));
            return 0;
        }
        boss.addTag(net.exmo.sixty_seconds.entity.SixtySecondsMonsterEntity.ADMIN_SPAWN_TAG);
        source.sendSuccess(() -> Component.literal("§c[60s] 已生成 Boss：")
                .append(Component.translatable(variant.nameKey()))
                .append(Component.literal(" §7(Lv." + bossLevel + ")")), true);
        return 1;
    }

    /**
     * 管理员：在自身/指令位置刷海洋 Boss / 海怪。
     * leviathan=海洋终极 Boss（定时刷的那种）；kraken/serpent=普通海怪。
     * 不要求 60s 模式运行——可在海洋（海岛）维度使用；落点取执行者脚下。
     */
    private static int spawnOceanMonster(CommandSourceStack source, String type, int bossLevel) {
        net.minecraft.server.level.ServerLevel level = source.getLevel();
        net.minecraft.core.BlockPos pos = source.getEntity() instanceof ServerPlayer player
                ? player.blockPosition() : net.minecraft.core.BlockPos.containing(source.getPosition());
        net.exmo.sixty_seconds.entity.OceanSeaMonsterEntity.Variant variant = switch (type.toLowerCase()) {
            case "kraken" -> net.exmo.sixty_seconds.entity.OceanSeaMonsterEntity.Variant.KRAKEN;
            case "serpent" -> net.exmo.sixty_seconds.entity.OceanSeaMonsterEntity.Variant.SERPENT;
            case "leviathan" -> net.exmo.sixty_seconds.entity.OceanSeaMonsterEntity.Variant.LEVIATHAN;
            case "abyss_kraken" -> net.exmo.sixty_seconds.entity.OceanSeaMonsterEntity.Variant.ABYSS_KRAKEN;
            case "trench_serpent" -> net.exmo.sixty_seconds.entity.OceanSeaMonsterEntity.Variant.TRENCH_SERPENT;
            case "sunken_leviathan" -> net.exmo.sixty_seconds.entity.OceanSeaMonsterEntity.Variant.SUNKEN_LEVIATHAN;
            default -> {
                source.sendFailure(Component.translatable("commands.60s.ocean_boss_unknown_type", type));
                yield null;
            }
        };
        if (variant == null) return 0;
        net.exmo.sixty_seconds.entity.OceanSeaMonsterEntity monster =
                net.exmo.sixty_seconds.logic.OceanCreatureSpawner.spawnSeaMonster(level, pos, level.getRandom(), 1.0, bossLevel, variant);
        if (monster == null) {
            source.sendFailure(Component.translatable("commands.60s.ocean_boss_spawn_failed"));
            return 0;
        }
        monster.addTag(net.exmo.sixty_seconds.entity.SixtySecondsMonsterEntity.ADMIN_SPAWN_TAG);
        source.sendSuccess(() -> Component.translatable("command.sixty_seconds.ocean.monster_spawned",
                Component.translatable(variant.nameKey())).withStyle(ChatFormatting.DARK_PURPLE), true);
        return 1;
    }

    /**
     * 管理员：在自身/指令位置刷海底小怪。<b>不要求 60s 模式运行</b>。
     * 落点优先取脚下水面/海底，由生成器负责定位。
     */
    private static int spawnFloorMonster(CommandSourceStack source, String type) {
        net.minecraft.server.level.ServerLevel level = source.getLevel();
        net.minecraft.core.BlockPos pos = source.getEntity() instanceof ServerPlayer player
                ? player.blockPosition() : net.minecraft.core.BlockPos.containing(source.getPosition());
        net.exmo.sixty_seconds.entity.OceanFloorMonsterEntity.Variant variant;
        try {
            variant = net.exmo.sixty_seconds.entity.OceanFloorMonsterEntity.Variant.valueOf(type.toUpperCase());
        } catch (IllegalArgumentException e) {
            source.sendFailure(Component.translatable("commands.60s.ocean_floor_unknown_type", type));
            return 0;
        }
        net.exmo.sixty_seconds.entity.OceanFloorMonsterEntity mob =
                net.exmo.sixty_seconds.logic.OceanCreatureSpawner.spawnFloorMonster(level, pos, level.getRandom());
        if (mob == null) {
            source.sendFailure(Component.literal("§c[60s] 海底小怪生成失败（需在海洋且附近有海底）。"));
            return 0;
        }
        mob.applyVariant(variant);
        mob.addTag(net.exmo.sixty_seconds.entity.SixtySecondsMonsterEntity.ADMIN_SPAWN_TAG);
        source.sendSuccess(() -> Component.literal("§9[60s] 已生成海底小怪：")
                .append(Component.translatable(variant.nameKey())), true);
        return 1;
    }

    /**
     * 管理员：在自身/指令位置刷海洋生物群系（第二批次 10 变体）。<b>不要求 60s 模式运行</b>。
     * 落点取执行者位置；若在水中则原地生成，否则向上寻找水体。
     */
    private static int spawnOceanFauna(CommandSourceStack source, String type) {
        net.minecraft.server.level.ServerLevel level = source.getLevel();
        net.minecraft.core.BlockPos pos = source.getEntity() instanceof ServerPlayer player
                ? player.blockPosition() : net.minecraft.core.BlockPos.containing(source.getPosition());
        net.exmo.sixty_seconds.entity.OceanFaunaEntity.Variant variant;
        try {
            variant = net.exmo.sixty_seconds.entity.OceanFaunaEntity.Variant.valueOf(type.toUpperCase());
        } catch (IllegalArgumentException e) {
            source.sendFailure(Component.translatable("commands.60s.ocean_fauna_unknown_type", type));
            return 0;
        }
        net.exmo.sixty_seconds.entity.OceanFaunaEntity mob =
                net.exmo.sixty_seconds.logic.OceanCreatureSpawner.spawnOceanFauna(level, pos, level.getRandom());
        if (mob == null) {
            source.sendFailure(Component.literal("§c[60s] 海洋生物生成失败（需在海洋且附近有水体）。"));
            return 0;
        }
        mob.applyVariant(variant);
        mob.addTag(net.exmo.sixty_seconds.entity.SixtySecondsMonsterEntity.ADMIN_SPAWN_TAG);
        source.sendSuccess(() -> Component.literal("§b[60s] 已生成海洋生物：")
                .append(Component.translatable(variant.nameKey())), true);
        return 1;
    }

    /**
     * 管理员：刷海洋霸主（10 个独立建模 Boss 之一）。<b>不要求 60s 模式运行</b>。
     * 生成方式与既有 Boss 一致（全服播报 + 血条）。
     */
    private static int spawnOceanTitan(CommandSourceStack source, String type, int bossLevel) {
        net.minecraft.server.level.ServerLevel level = source.getLevel();
        net.minecraft.core.BlockPos pos = source.getEntity() instanceof ServerPlayer player
                ? player.blockPosition() : net.minecraft.core.BlockPos.containing(source.getPosition());
        net.exmo.sixty_seconds.entity.OceanTitanEntity.Variant variant;
        try {
            variant = net.exmo.sixty_seconds.entity.OceanTitanEntity.Variant.valueOf(type.toUpperCase());
        } catch (IllegalArgumentException e) {
            source.sendFailure(Component.translatable("commands.60s.ocean_titan_unknown_type", type));
            return 0;
        }
        net.exmo.sixty_seconds.entity.OceanTitanEntity titan =
                net.exmo.sixty_seconds.logic.OceanCreatureSpawner.spawnTitan(level, pos, variant, bossLevel);
        if (titan == null) {
            source.sendFailure(Component.literal("§c[60s] 海洋霸主生成失败。"));
            return 0;
        }
        titan.addTag(net.exmo.sixty_seconds.entity.SixtySecondsMonsterEntity.ADMIN_SPAWN_TAG);
        source.sendSuccess(() -> Component.literal("§b[60s] 已生成海洋霸主：")
                .append(Component.translatable(variant.nameKey())), true);
        return 1;
    }

    /**
     * 管理员：在自身/指令位置刷常规小怪（僵尸系）。<b>不要求 60s 模式运行</b>。
     */
    private static int spawnSmallMonster(CommandSourceStack source, String type) {
        net.minecraft.server.level.ServerLevel level = source.getLevel();
        net.minecraft.core.BlockPos raw = source.getEntity() instanceof ServerPlayer player
                ? player.blockPosition() : net.minecraft.core.BlockPos.containing(source.getPosition());
        net.minecraft.core.BlockPos pos = net.exmo.sixty_seconds.logic.SixtySecondsPveSystem
                .findSpawnSpot(level, raw, 1, 4, 1, 8, null, null);
        if (pos == null) pos = raw;
        net.exmo.sixty_seconds.entity.SixtySecondsMonsterEntity.Variant variant;
        try {
            variant = net.exmo.sixty_seconds.entity.SixtySecondsMonsterEntity.Variant.valueOf(type.toUpperCase());
        } catch (IllegalArgumentException e) {
            source.sendFailure(Component.translatable("commands.60s.monster_unknown_type", type));
            return 0;
        }
        net.exmo.sixty_seconds.entity.SixtySecondsMonsterEntity mob =
                net.exmo.sixty_seconds.registry.ModEntities.SIXTY_SECONDS_MONSTER.create(level);
        if (mob == null) {
            source.sendFailure(Component.literal("§c[60s] 小怪生成失败。"));
            return 0;
        }
        mob.applyVariant(variant, 1.0, 1.0);
        mob.setBattleMob(true); // 管理员召唤的怪不应被孤独自散清除
        mob.addTag(net.exmo.sixty_seconds.entity.SixtySecondsMonsterEntity.ADMIN_SPAWN_TAG);
        mob.moveTo(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, 0, 0);
        level.addFreshEntity(mob);
        source.sendSuccess(() -> Component.literal("§a[60s] 已生成小怪：")
                .append(Component.translatable(variant.nameKey())), true);
        return 1;
    }

    /**
     * 管理员：在自身/指令位置刷潜水艇载具。<b>不要求 60s 模式运行</b>。
     */
    private static int spawnSubmarine(CommandSourceStack source) {
        net.minecraft.server.level.ServerLevel level = source.getLevel();
        net.minecraft.core.BlockPos pos = source.getEntity() instanceof ServerPlayer player
                ? player.blockPosition() : net.minecraft.core.BlockPos.containing(source.getPosition());
        float yaw = source.getEntity() instanceof ServerPlayer player ? player.getYRot() : 0F;
        net.exmo.sixty_seconds.content.entity.SixtySecondsSubmarineEntity sub =
                net.exmo.sixty_seconds.registry.ModEntities.SIXTY_SECONDS_SUBMARINE.create(level);
        if (sub == null) {
            source.sendFailure(Component.literal("§c[60s] 潜水艇生成失败。"));
            return 0;
        }
        sub.setPos(pos.getX() + 0.5, pos.getY() + 1.0, pos.getZ() + 0.5);
        sub.setYRot(yaw);
        level.addFreshEntity(sub);
        source.sendSuccess(() -> Component.literal("§b[60s] 已生成潜水艇。"), true);
        return 1;
    }

    /**
     * 管理员：在自身/指令位置刷鲨鱼。落点取执行者脚下，优先水面。
     */
    private static int spawnSharkCommand(CommandSourceStack source, String type) {
        net.minecraft.server.level.ServerLevel level = source.getLevel();
        net.minecraft.core.BlockPos pos = source.getEntity() instanceof ServerPlayer player
                ? player.blockPosition() : net.minecraft.core.BlockPos.containing(source.getPosition());
        net.exmo.sixty_seconds.entity.OceanSharkEntity.Variant variant = switch (type.toLowerCase()) {
            case "reef_shark", "reef" -> net.exmo.sixty_seconds.entity.OceanSharkEntity.Variant.REEF_SHARK;
            case "tiger_shark", "tiger" -> net.exmo.sixty_seconds.entity.OceanSharkEntity.Variant.TIGER_SHARK;
            case "hammerhead", "hammer" -> net.exmo.sixty_seconds.entity.OceanSharkEntity.Variant.HAMMERHEAD;
            case "great_white", "greatwhite", "white" -> net.exmo.sixty_seconds.entity.OceanSharkEntity.Variant.GREAT_WHITE;
            case "megalodon", "mega" -> net.exmo.sixty_seconds.entity.OceanSharkEntity.Variant.MEGALODON;
            default -> {
                source.sendFailure(Component.translatable("commands.60s.shark_unknown_type", type));
                yield null;
            }
        };
        if (variant == null) return 0;
        net.exmo.sixty_seconds.entity.OceanSharkEntity shark =
                net.exmo.sixty_seconds.logic.OceanCreatureSpawner.spawnShark(level, pos, level.getRandom(), 1.0);
        if (shark != null) {
            shark.applyVariant(variant);
            shark.addTag(net.exmo.sixty_seconds.entity.SixtySecondsMonsterEntity.ADMIN_SPAWN_TAG);
            shark.setPersistenceRequired();
            source.sendSuccess(() -> Component.translatable("command.sixty_seconds.ocean.shark_spawned",
                    Component.translatable(variant.nameKey())).withStyle(ChatFormatting.AQUA), true);
            return 1;
        }
        source.sendFailure(Component.translatable("commands.60s.shark_spawn_failed"));
        return 0;
    }

    // ── Boss 刷新点绑定（boss_spawn add/remove/list/clear）──────────────
    private static int bossSpawnAdd(CommandSourceStack source, net.minecraft.core.BlockPos pos) {
        var level = source.getLevel();
        var config = net.exmo.sixty_seconds.config.SixtySecondsConfigStore.current(level)
                .orElseGet(net.exmo.sixty_seconds.config.SixtySecondsConfig::new);
        if (config.bossSpawnPoints == null) {
            config.bossSpawnPoints = new java.util.ArrayList<>();
        }
        for (var v : config.bossSpawnPoints) {
            if (v != null && v.x == pos.getX() && v.y == pos.getY() && v.z == pos.getZ()) {
                source.sendFailure(Component.translatable("commands.60s.boss_spawn_already"));
                return 0;
            }
        }
        config.bossSpawnPoints.add(new net.exmo.sixty_seconds.config.SixtySecondsConfig.Vec(
                pos.getX(), pos.getY(), pos.getZ()));
        net.exmo.sixty_seconds.config.SixtySecondsConfigStore.save(level, config);
        source.sendSuccess(() -> Component.translatable("commands.60s.boss_spawn_added",
                pos.getX(), pos.getY(), pos.getZ(), config.bossSpawnPoints.size())
                .withStyle(ChatFormatting.AQUA), false);
        return 1;
    }

    private static int bossSpawnRemove(CommandSourceStack source, int index) {
        var level = source.getLevel();
        var config = net.exmo.sixty_seconds.config.SixtySecondsConfigStore.current(level).orElse(null);
        if (config == null || config.bossSpawnPoints == null || index >= config.bossSpawnPoints.size()) {
            source.sendFailure(Component.translatable("commands.60s.boss_spawn_index_oob"));
            return 0;
        }
        var removed = config.bossSpawnPoints.remove(index);
        net.exmo.sixty_seconds.config.SixtySecondsConfigStore.save(level, config);
        source.sendSuccess(() -> Component.translatable("commands.60s.boss_spawn_removed",
                index, removed.x, removed.y, removed.z).withStyle(ChatFormatting.GREEN), false);
        return 1;
    }

    private static int bossSpawnList(CommandSourceStack source) {
        var level = source.getLevel();
        var config = net.exmo.sixty_seconds.config.SixtySecondsConfigStore.current(level).orElse(null);
        if (config == null || config.bossSpawnPoints == null || config.bossSpawnPoints.isEmpty()) {
            source.sendSuccess(() -> Component.translatable("commands.60s.boss_spawn_none")
                    .withStyle(ChatFormatting.YELLOW), false);
            return 0;
        }
        source.sendSuccess(() -> Component.translatable("commands.60s.boss_spawn_list",
                config.bossSpawnPoints.size()).withStyle(ChatFormatting.AQUA), false);
        for (int i = 0; i < config.bossSpawnPoints.size(); i++) {
            var v = config.bossSpawnPoints.get(i);
            final int idx = i;
            source.sendSuccess(() -> Component.literal(
                    "  #" + idx + " (" + v.x + ", " + v.y + ", " + v.z + ")"), false);
        }
        return config.bossSpawnPoints.size();
    }

    private static int bossSpawnClear(CommandSourceStack source) {
        var level = source.getLevel();
        var config = net.exmo.sixty_seconds.config.SixtySecondsConfigStore.current(level)
                .orElseGet(net.exmo.sixty_seconds.config.SixtySecondsConfig::new);
        int n = config.bossSpawnPoints == null ? 0 : config.bossSpawnPoints.size();
        config.bossSpawnPoints = new java.util.ArrayList<>();
        net.exmo.sixty_seconds.config.SixtySecondsConfigStore.save(level, config);
        final int count = n;
        source.sendSuccess(() -> Component.translatable("commands.60s.boss_spawn_cleared", count)
                .withStyle(ChatFormatting.GREEN), false);
        return 1;
    }

    /** 管理员：切换「开局保底物资」（按图配置持久化，默认关）。 */
    private static int setStarterSupplies(CommandSourceStack source, boolean enabled) {
        var level = source.getLevel();
        var config = net.exmo.sixty_seconds.config.SixtySecondsConfigStore.current(level)
                .orElseGet(net.exmo.sixty_seconds.config.SixtySecondsConfig::new);
        config.starterSuppliesEnabled = enabled;
        net.exmo.sixty_seconds.config.SixtySecondsConfigStore.save(level, config);
        source.sendSuccess(() -> Component.translatable(enabled
                ? "message.sixty_seconds.sixty_seconds.starter_enabled"
                : "message.sixty_seconds.sixty_seconds.starter_disabled").withStyle(ChatFormatting.GREEN), true);
        return 1;
    }

    /** 管理员：查看「开局保底物资」当前状态。 */
    private static int showStarterSupplies(CommandSourceStack source) {
        boolean enabled = net.exmo.sixty_seconds.config.SixtySecondsConfigStore.current(source.getLevel())
                .map(config -> config.starterSuppliesEnabled).orElse(false);
        source.sendSuccess(() -> Component.translatable(enabled
                ? "message.sixty_seconds.sixty_seconds.starter_enabled"
                : "message.sixty_seconds.sixty_seconds.starter_disabled"), false);
        return 1;
    }

    private static final String ISLAND_LANG = net.exmo.sixty_seconds.island.SixtySecondsIsland.LANG;



    /** 打开海图（服务端下发数据并令客户端弹出界面；聊天栏点击也走这里）。 */
    private static int islandMap(CommandSourceStack source) {
        if (!(source.getEntity() instanceof ServerPlayer player)) {
            return 0;
        }
        net.exmo.sixty_seconds.island.SixtySecondsIslands.syncChart(player, true);
        return 1;
    }

    /**
     * 海图「返回住所」：与海图按钮走同一条 {@code requestReturn} 路径——脱战/在登岛点附近/登岛冷却/
     * sea_teleport 开关等校验全部复用，通过后启动划船动画再传送（旧实现直接 returnPlayer，绕过了这些校验）。
     */
    private static int islandHome(CommandSourceStack source) {
        if (!(source.getEntity() instanceof ServerPlayer player) || !SixtySecondsMod.isActive(player.level())) {
            return 0;
        }
        net.exmo.sixty_seconds.island.SixtySecondsIslands.requestReturn(player);
        return 1;
    }

    /** 扬帆前往指定岛（海图点击触发；服务端做解锁/位置/冷却校验）。 */
    private static int islandSail(CommandSourceStack source, int islandId) {
        if (!(source.getEntity() instanceof ServerPlayer player)) {
            return 0;
        }
        net.exmo.sixty_seconds.island.SixtySecondsIslands.sail(player, islandId);
        return 1;
    }

    /** 管理员：列出所有岛（id/名字/等级/坐标，点击传送）。 */
    private static int islandList(CommandSourceStack source) {
        var data = net.exmo.sixty_seconds.island.SixtySecondsIslands.get(source.getLevel());
        if (data.save.islands.isEmpty()) {
            source.sendFailure(Component.translatable(ISLAND_LANG + "none"));
            return 0;
        }
        for (var island : data.save.islands) {
            var line = Component.literal("§e#" + island.id + " ")
                    .append(island.name())
                    .append(Component.literal(" §7Lv." + island.level + " "))
                    .append(tpLink(ISLAND_LANG + "list_tp", island.dockPos(), ChatFormatting.AQUA));
            source.sendSuccess(() -> line, false);
        }
        return data.save.islands.size();
    }

    /** 管理员：给自己所在队解锁指定岛（测试情报链路用）。 */
    private static int islandUnlock(CommandSourceStack source, int islandId) {
        if (!(source.getEntity() instanceof ServerPlayer player)) {
            return 0;
        }
        var level = source.getLevel();
        var data = net.exmo.sixty_seconds.island.SixtySecondsIslands.get(level);
        var island = net.exmo.sixty_seconds.island.SixtySecondsIslands.byId(data, islandId);
        if (island == null) {
            source.sendFailure(Component.translatable(ISLAND_LANG + "none"));
            return 0;
        }
        int teamId = net.exmo.sixty_seconds.component.SixtySecondsStatsComponent.KEY.get(player).teamId;
        if (teamId < 0) {
            source.sendFailure(Component.literal("no team"));
            return 0;
        }
        net.exmo.sixty_seconds.island.SixtySecondsIslands.unlockForTeam(level, teamId, island,
                Component.translatable(ISLAND_LANG + "unlocked_by_intel", island.name(), island.level));
        return 1;
    }

    /** 管理员：强制给予指定玩家生病状态。 */
    private static int forceSick(CommandSourceStack source, ServerPlayer target) {
        net.exmo.sixty_seconds.logic.SixtySecondsSicknessSystem.makeSick(target);
        source.sendSuccess(() -> Component.translatable("message.sixty_seconds.sixty_seconds.cmd_sick",
                target.getGameProfile().getName()).withStyle(ChatFormatting.GREEN), true);
        return 1;
    }

    /** 管理员：强制治愈指定玩家（清除生病和感染风险）。 */
    private static int forceCure(CommandSourceStack source, ServerPlayer target) {
        net.exmo.sixty_seconds.logic.SixtySecondsSicknessSystem.cure(target);
        source.sendSuccess(() -> Component.translatable("message.sixty_seconds.sixty_seconds.cmd_cure",
                target.getGameProfile().getName()).withStyle(ChatFormatting.GREEN), true);
        return 1;
    }

    // ═══════════════════════════════════════════════════════════
    // 热线电话命令回调
    // ═══════════════════════════════════════════════════════════

    private static int hotlineExpressSend(CommandSourceStack src) {
        if (!(src.getEntity() instanceof ServerPlayer p) || !SixtySecondsMod.isActive(p.level())) return 0;
        net.exmo.sixty_seconds.logic.SixtySecondsHotlineSystem.handleExpressSend(p);
        return 1;
    }
    private static int hotlineExpressCancel(CommandSourceStack src) {
        if (!(src.getEntity() instanceof ServerPlayer p) || !SixtySecondsMod.isActive(p.level())) return 0;
        net.exmo.sixty_seconds.logic.SixtySecondsHotlineSystem.handleExpressCancel(p);
        return 1;
    }
    private static int hotlineExpressTeam(CommandSourceStack src, int team) {
        if (!(src.getEntity() instanceof ServerPlayer p) || !SixtySecondsMod.isActive(p.level())) return 0;
        net.exmo.sixty_seconds.logic.SixtySecondsHotlineSystem.handleExpressTeam(p, team);
        return 1;
    }
    private static int hotlineShopBuy(CommandSourceStack src, int index) {
        if (!(src.getEntity() instanceof ServerPlayer p) || !SixtySecondsMod.isActive(p.level())) return 0;
        net.exmo.sixty_seconds.logic.SixtySecondsHotlineSystem.handleShopBuy(p, index);
        return 1;
    }
    private static int hotlineShopCancel(CommandSourceStack src) {
        if (!(src.getEntity() instanceof ServerPlayer p) || !SixtySecondsMod.isActive(p.level())) return 0;
        net.exmo.sixty_seconds.logic.SixtySecondsHotlineSystem.handleShopCancel(p);
        return 1;
    }
    private static int hotlineRescueRequest(CommandSourceStack src) {
        if (!(src.getEntity() instanceof ServerPlayer p) || !SixtySecondsMod.isActive(p.level())) return 0;
        net.exmo.sixty_seconds.logic.SixtySecondsHotlineSystem.handleRescueRequest(p);
        return 1;
    }
    private static int hotlineRescueCancel(CommandSourceStack src) {
        if (!(src.getEntity() instanceof ServerPlayer p) || !SixtySecondsMod.isActive(p.level())) return 0;
        net.exmo.sixty_seconds.logic.SixtySecondsHotlineSystem.handleRescueCancel(p);
        return 1;
    }

    // ── 第二批热线 ──
    private static int hotlineHireConfirm(CommandSourceStack src) {
        if (!(src.getEntity() instanceof ServerPlayer p) || !SixtySecondsMod.isActive(p.level())) return 0;
        net.exmo.sixty_seconds.logic.SixtySecondsHotlineSystem.handleHireConfirm(p);
        return 1;
    }
    private static int hotlineHireCancel(CommandSourceStack src) {
        if (!(src.getEntity() instanceof ServerPlayer p) || !SixtySecondsMod.isActive(p.level())) return 0;
        net.exmo.sixty_seconds.logic.SixtySecondsHotlineSystem.handleHireCancel(p);
        return 1;
    }
    private static int hotlineBlackMarketBuy(CommandSourceStack src) {
        if (!(src.getEntity() instanceof ServerPlayer p) || !SixtySecondsMod.isActive(p.level())) return 0;
        net.exmo.sixty_seconds.logic.SixtySecondsHotlineSystem.handleBlackMarketBuy(p);
        return 1;
    }
    private static int hotlineBlackMarketCancel(CommandSourceStack src) {
        if (!(src.getEntity() instanceof ServerPlayer p) || !SixtySecondsMod.isActive(p.level())) return 0;
        net.exmo.sixty_seconds.logic.SixtySecondsHotlineSystem.handleBlackMarketCancel(p);
        return 1;
    }
    private static int hotlineRecycleConfirm(CommandSourceStack src) {
        if (!(src.getEntity() instanceof ServerPlayer p) || !SixtySecondsMod.isActive(p.level())) return 0;
        net.exmo.sixty_seconds.logic.SixtySecondsHotlineSystem.handleRecycleConfirm(p);
        return 1;
    }
    private static int hotlineRecycleCancel(CommandSourceStack src) {
        if (!(src.getEntity() instanceof ServerPlayer p) || !SixtySecondsMod.isActive(p.level())) return 0;
        net.exmo.sixty_seconds.logic.SixtySecondsHotlineSystem.handleRecycleCancel(p);
        return 1;
    }

}
