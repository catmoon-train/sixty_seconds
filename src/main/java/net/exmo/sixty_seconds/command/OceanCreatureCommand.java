package net.exmo.sixty_seconds.command;

import com.mojang.brigadier.arguments.BoolArgumentType;
import com.mojang.brigadier.context.CommandContext;
import net.exmo.sixty_seconds.SixtySeconds;
import net.exmo.sixty_seconds.config.SixtySecondsConfigStore;
import net.exmo.sixty_seconds.island.OceanGeneration;
import net.exmo.sixty_seconds.island.SixtySecondsIsland;
import net.exmo.sixty_seconds.island.SixtySecondsIslandGenerator;
import net.exmo.sixty_seconds.island.SixtySecondsOceanWorldGen;
import net.exmo.sixty_seconds.bridge.fabric.CommandRegistrationCallback;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.ChatFormatting;

import java.util.List;

/**
 * 海洋维度管理命令：开关/状态/传送。
 * 生物生成（鲨鱼/海怪/海洋 Boss）已统一到 /60s spawn（见 SixtySecondsStartCommand）。
 *
 * <pre>{@code
 * /60s ocean toggle true|false                 — 开关海洋生物自然刷新（默认开）
 * /60s ocean status                        — 查看当前开关状态
 * /60s ocean tp [player]                   — 传送到海洋（海岛）维度
 * }</pre>
 */
public final class OceanCreatureCommand {

    private OceanCreatureCommand() {}

    public static void register() {
        CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) -> {
            var root = Commands.literal("60s");
            root.then(Commands.literal("seaevent").requires(src->src.hasPermission(2))
                    .then(Commands.literal("status").executes(ctx->{
                        var source=ctx.getSource();var events=net.exmo.sixty_seconds.logic.OceanEventDirector.active(source.getLevel());
                        source.sendSuccess(()->Component.literal("Sea events: "+events.size()+" / 3"),false);
                        for(var event:events) {
                            var at=BlockPos.of(event.getLong("center"));
                            source.sendSuccess(()->Component.literal(String.format(java.util.Locale.ROOT,
                                    "E%03d at %d %d | task=%d | waves=%d/%d | spawned=%d/%d | arrivals=%d | weather=%s",
                                    event.getInt("type"),at.getX(),at.getZ(),event.getInt("step")+1,event.getInt("wave"),event.getInt("waves"),
                                    event.getInt("spawned"),event.getInt("maxTotal"),event.getInt("arrivals"),event.getString("weather"))),false);
                        }
                        for(var line:net.exmo.sixty_seconds.logic.OceanEventDirector.diagnostics(source.getLevel())) source.sendSuccess(()->line,false);
                        return events.size();
                    }))
                    .then(Commands.literal("start").then(Commands.argument("id",com.mojang.brigadier.arguments.IntegerArgumentType.integer(1,100))
                            .executes(ctx->{
                                var p=ctx.getSource().getPlayerOrException();
                                var def=net.exmo.sixty_seconds.logic.OceanEventDefinition.get(com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(ctx,"id"));
                                var id=net.exmo.sixty_seconds.logic.OceanEventDirector.start(p.serverLevel(),p,def,true);
                                if(id==null) {ctx.getSource().sendFailure(Component.translatable("sea.debug.start_failed"));return 0;}
                                ctx.getSource().sendSuccess(()->Component.literal(id.toString()),false);return 1;
                            })))
                    .then(Commands.literal("stop").executes(ctx->{net.exmo.sixty_seconds.logic.OceanEventDirector.reset(ctx.getSource().getLevel());return 1;})));

            // 生物生成已统一到 /60s spawn（见 SixtySecondsStartCommand），此处仅保留开关/状态/传送。
            root.then(Commands.literal("ocean")
                .requires(src -> src.hasPermission(2))
                // /60s ocean toggle true|false
                .then(Commands.literal("toggle")
                        .then(Commands.argument("enabled", BoolArgumentType.bool())
                                .executes(OceanCreatureCommand::toggleOceanCreatures)))
                // /60s ocean status
                .then(Commands.literal("status")
                        .executes(OceanCreatureCommand::showStatus))
                // /60s ocean tp [player]  — 传送到海洋（海岛）维度
                .then(Commands.literal("tp")
                        .executes(ctx -> teleportToOcean(ctx.getSource(), null))
                        .then(Commands.argument("target", EntityArgument.player())
                                .executes(ctx -> teleportToOcean(ctx.getSource(), EntityArgument.getPlayer(ctx, "target"))))));

        root.then(Commands.literal("performance").requires(src -> src.hasPermission(2))
                .executes(ctx -> performance(ctx.getSource())));
        dispatcher.register(root);
        });
    }

    private static int toggleOceanCreatures(CommandContext<CommandSourceStack> ctx) {
        boolean enabled = BoolArgumentType.getBool(ctx, "enabled");
        ServerLevel level = net.exmo.sixty_seconds.logic.EncounterState.source(ctx.getSource().getLevel());
        var configOpt = SixtySecondsConfigStore.current(level);
        if (configOpt.isEmpty()) {
            ctx.getSource().sendFailure(Component.translatable("command.sixty_seconds.ocean.no_config"));
            return 0;
        }
        configOpt.get().oceanCreaturesEnabled = enabled;
        SixtySecondsConfigStore.save(level, configOpt.get());
        ctx.getSource().sendSuccess(() -> Component.translatable(
                "command.sixty_seconds.ocean.toggle_" + (enabled ? "on" : "off"))
                .withStyle(enabled ? ChatFormatting.GREEN : ChatFormatting.RED), true);
        return 1;
    }

    private static int performance(CommandSourceStack source) {
        for (var work : net.exmo.sixty_seconds.logic.WorkTimings.Work.values()) {
            var sample = net.exmo.sixty_seconds.logic.WorkTimings.snapshot(source.getServer(), work);
            source.sendSuccess(() -> Component.translatable("command.sixty_seconds.performance.work", work.name(),
                    sample.count(), String.format(java.util.Locale.ROOT, "%.2f", sample.maxNanos() / 1_000_000.0),
                    String.format(java.util.Locale.ROOT, "%.2f", sample.recentP95Nanos() / 1_000_000.0)), false);
        }
        var io = net.exmo.sixty_seconds.util.SaveIoQueue.status();
        source.sendSuccess(() -> Component.translatable("command.sixty_seconds.performance.io",
                String.format(java.util.Locale.ROOT, "%.2f", source.getServer().getAverageTickTimeNanos() / 1_000_000.0),
                io.running(), io.pendingFiles(), io.failures(), io.lastMillis(), io.maxMillis()), false);
        for (ServerLevel level : source.getServer().getAllLevels()) {
            var budget = net.exmo.sixty_seconds.logic.AiWorkBudget.get(level);
            var work = net.exmo.sixty_seconds.logic.TickWorkBudget.Work.values();
            source.sendSuccess(() -> Component.translatable("command.sixty_seconds.performance.ai",
                    level.dimension().location().toString(), level.getChunkSource().getLoadedChunksCount(),
                    net.exmo.sixty_seconds.logic.OceanPopulation.loadedBosses(level).size(),
                    budget.deferred(work[0]), budget.deferred(work[1]), budget.deferred(work[2]),
                    budget.deferred(work[3]), budget.deferred(work[4]), budget.deferred(work[5])), false);
        }
        return 1;
    }

    private static int showStatus(CommandContext<CommandSourceStack> ctx) {
        ServerLevel level = net.exmo.sixty_seconds.logic.EncounterState.source(ctx.getSource().getLevel());
        var configOpt = SixtySecondsConfigStore.current(level);
        boolean enabled = configOpt.map(c -> c.oceanCreaturesEnabled).orElse(false);
        ctx.getSource().sendSuccess(() -> Component.translatable(
                "command.sixty_seconds.ocean.status",
                enabled ? Component.translatable("command.sixty_seconds.ocean.on")
                        .withStyle(ChatFormatting.GREEN)
                        : Component.translatable("command.sixty_seconds.ocean.off")
                        .withStyle(ChatFormatting.RED))
                .withStyle(ChatFormatting.YELLOW), false);
        ServerLevel ocean = ctx.getSource().getServer().getLevel(SixtySeconds.OCEAN_DIMENSION);
        if (ocean != null) ctx.getSource().sendSuccess(() ->
                net.exmo.sixty_seconds.island.SixtySecondsIslands.generationStats(ocean), false);
        return 1;
    }

    /** 将玩家传送到海洋（海岛）维度 {@code sixty_seconds:ocean}。 */
    private static int teleportToOcean(CommandSourceStack source, ServerPlayer target) {
        MinecraftServer server = source.getServer();
        ServerLevel ocean = server.getLevel(SixtySeconds.OCEAN_DIMENSION);
        if (ocean == null) {
            source.sendFailure(Component.translatable("command.sixty_seconds.ocean.dim_not_loaded"));
            return 0;
        }
        ServerPlayer player = target != null ? target : source.getPlayer();
        if (player == null) {
            source.sendFailure(Component.translatable("command.sixty_seconds.ocean.no_player"));
            return 0;
        }
        BlockPos dest = computeOceanSpawn(ocean);
        player.teleportTo(ocean, dest.getX() + 0.5, dest.getY(), dest.getZ() + 0.5,
                player.getYRot(), player.getXRot());
        source.sendSuccess(() -> Component.translatable("command.sixty_seconds.ocean.teleported",
                        player.getName()).withStyle(ChatFormatting.AQUA), true);
        return 1;
    }

    /** 计算海洋维度的安全落点：优先落在 region(0,0) 的第一座岛屿中心，否则落在维度出生点上方。 */
    /**
     * Returns the shared safe arrival point used by both the manual ocean TP
     * command and the ocean game start flow.
     */
    public static BlockPos computeOceanSpawn(ServerLevel ocean) {
        OceanGeneration world = OceanGeneration.of(ocean);
        List<SixtySecondsIsland> islands = SixtySecondsOceanWorldGen.planRegion(0, 0, world);
        if (islands != null && !islands.isEmpty()) {
            SixtySecondsIsland island = islands.get(0);
            // 落在首岛外侧的水面（避免直接卡进岛心陆地），再游/航行上岛
            int offX = island.centerX + SixtySecondsIslandGenerator.terrainRadius(island) + 8;
            return new BlockPos(offX, island.seaY + 2, island.centerZ);
        }
        BlockPos spawn = ocean.getSharedSpawnPos();
        return new BlockPos(spawn.getX(), world.seaY() + 2, spawn.getZ());
    }
}
