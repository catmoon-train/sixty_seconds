package net.exmo.sixty_seconds.bridge;

import net.exmo.sixty_seconds.logic.SixtySecondsWhisperSystem;
import net.exmo.sixty_seconds.logic.OceanPopulation;
import net.exmo.sixty_seconds.SixtySeconds;

import net.exmo.sixty_seconds.bridge.event.AllowPlayerDeathWithKiller;
import net.exmo.sixty_seconds.bridge.fabric.AttackEntityCallback;
import net.exmo.sixty_seconds.bridge.fabric.CommandRegistrationCallback;
import net.exmo.sixty_seconds.bridge.fabric.ServerEntityEvents;
import net.exmo.sixty_seconds.bridge.fabric.ServerLivingEntityEvents;
import net.exmo.sixty_seconds.bridge.fabric.ServerMessageEvents;
import net.exmo.sixty_seconds.bridge.fabric.ServerPlayConnectionEvents;
import net.exmo.sixty_seconds.bridge.fabric.ServerTickEvents;
import net.exmo.sixty_seconds.bridge.fabric.UseBlockCallback;
import net.exmo.sixty_seconds.bridge.fabric.UseEntityCallback;
import net.exmo.sixty_seconds.bridge.fabric.UseItemCallback;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.ServerChatEvent;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.AttackEntityEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import net.exmo.sixty_seconds.SixtySecondsMod;
import net.exmo.sixty_seconds.logic.SixtySecondsDailyEvents;
import net.exmo.sixty_seconds.registry.ModItems;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;

public final class NeoForgeEvents {
    private NeoForgeEvents() {
    }

    @SubscribeEvent
    public static void onPausedActorTick(net.neoforged.neoforge.event.tick.EntityTickEvent.Pre event) {
        var entity=event.getEntity();
        if(!(entity.level() instanceof ServerLevel level) || !net.exmo.sixty_seconds.logic.RoundTimeStop.paused(level)) return;
        if(entity instanceof net.exmo.sixty_seconds.entity.OceanEventVesselEntity
                || entity instanceof net.exmo.sixty_seconds.entity.SixtySecondsNpcEntity
                || entity instanceof net.exmo.sixty_seconds.entity.SixtySecondsBossEntity
                || entity instanceof net.exmo.sixty_seconds.entity.OceanCreatureEntity
                || !(entity instanceof net.minecraft.world.entity.player.Player)
                    && entity.getPersistentData().hasUUID(net.exmo.sixty_seconds.logic.OceanEventDirector.EVENT)) {
            for(var passenger:entity.getIndirectPassengers()) if(passenger instanceof net.minecraft.world.entity.player.Player) return;
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onOceanActorTick(net.neoforged.neoforge.event.tick.EntityTickEvent.Post event) {
        var entity=event.getEntity();
        if(!(entity.level() instanceof ServerLevel level)) return;
        if(net.exmo.sixty_seconds.logic.RoundTimeStop.paused(level)) return;
        if(entity.getTags().contains(net.exmo.sixty_seconds.logic.OceanNightRaid.TAG) && entity.tickCount%20==0 && net.exmo.sixty_seconds.logic.OceanNightRaid.expired(level,entity)) {entity.discard();return;}
        net.exmo.sixty_seconds.logic.OceanWeatherProtection.tickMount(entity);
        net.exmo.sixty_seconds.logic.OceanMountedEquipment.tick(level,entity);
        if(entity.tickCount%20==0 && entity.getPersistentData().hasUUID(net.exmo.sixty_seconds.logic.OceanEventDirector.EVENT)
                && !net.exmo.sixty_seconds.logic.OceanEventDirector.managedAlive(level,entity)) entity.discard();
    }

    @SubscribeEvent
    public static void onOceanMount(net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.EntityInteract event) {
        if(event.getEntity() instanceof ServerPlayer p && event.getHand()==net.minecraft.world.InteractionHand.MAIN_HAND
                && net.exmo.sixty_seconds.logic.OceanWeatherProtection.install(p,event.getTarget())) {
            event.setCancellationResult(InteractionResult.SUCCESS);event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onOceanActorDrops(net.neoforged.neoforge.event.entity.living.LivingDropsEvent event) {
        if(event.getEntity().getPersistentData().hasUUID(net.exmo.sixty_seconds.logic.OceanEventDirector.EVENT)) event.getDrops().clear();
    }

    @SubscribeEvent
    public static void onCommands(RegisterCommandsEvent event) {
        for (CommandRegistrationCallback callback : CommandRegistrationCallback.EVENT.invokers()) {
            callback.register(event.getDispatcher(), event.getBuildContext(), event.getCommandSelection());
        }
    }

    @SubscribeEvent
    public static void onServerTickPre(ServerTickEvent.Pre event) {
        for (ServerTickEvents.StartServerTick listener : ServerTickEvents.START_SERVER_TICK.invokers()) {
            listener.onStartTick(event.getServer());
        }
    }

    @SubscribeEvent
    public static void onServerTickPost(ServerTickEvent.Post event) {
        if(!net.exmo.sixty_seconds.logic.RoundTimeStop.paused(event.getServer())) GameUtils.tickTaskQueue(event.getServer());
        for(var player:event.getServer().getPlayerList().getPlayers()) net.exmo.sixty_seconds.logic.OceanRoundContext.enforce(player);
        net.exmo.sixty_seconds.weather.WeatherSync.serverTick(event.getServer());
        // 迭代前做快照，避免事件列表在别处被并发注册/注销导致 ConcurrentModificationException
        for (ServerTickEvents.EndServerTick listener : new java.util.ArrayList<>(ServerTickEvents.END_SERVER_TICK.invokers())) {
            listener.onEndTick(event.getServer());
        }
    }

    @SubscribeEvent
    public static void onLevelTick(LevelTickEvent.Post event) {
        if (event.getLevel() instanceof ServerLevel level) {
            // Save independently of the game-mode callback.  In an
            // integrated server the runtime GameStatus can be stale while
            // the persisted 60s phase is already DAY, so this is the stable
            // world-tick persistence entry point.
            if (level.dimension() == Level.OVERWORLD) {
                net.exmo.sixty_seconds.logic.SixtySecondsSaveManager.autoSaveIfNeeded(level);
            }
            net.exmo.sixty_seconds.island.SixtySecondsIslands.tickChartWatchers(level);
            if(net.exmo.sixty_seconds.logic.RoundTimeStop.paused(level)) {
                // Player movement, seats and grappling protection stay usable while the round waits.
                net.exmo.sixty_seconds.content.item.SixtySecondsGrapplingHookItem.tick(level);
                if(level.getServer().getTickCount()%100==0) for(var p:level.players()) net.exmo.sixty_seconds.logic.RoundTimeStop.sync(p);
                for(var p:level.players()) if((level.getServer().getTickCount()+p.getId())%20==0 && isFullDivingSuit(p))
                    p.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.WATER_BREATHING,240,0,false,false));
                return;
            }
            net.exmo.sixty_seconds.lostcities.SixtySecondsBuildingTitles.tick(level);
            SixtySecGameWorldComponent.KEY.get(level).serverTick();
            net.exmo.sixty_seconds.logic.RegionalWeatherDirector.tick(level);
            // 停局后 DAY 调度停止，仍需回收已加载但不再模拟的自然海怪。
            if (level.getGameTime() % 100 == 0) OceanPopulation.sweep(level);
            OceanPopulation.tickSummons(level);
            // Boss 轮廓只在 64 格内开启，并且每 10 tick 检查一次，避免全实体高频扫描。
            net.exmo.sixty_seconds.logic.SixtySecondsBossOutlineSystem.tick(level);
            // 海洋（海岛）维度：独立于主世界对局，自行驱动海洋生物刷新、海盗 NPC 与海岛登岛检测
            if (level.dimension() == SixtySeconds.OCEAN_DIMENSION) {
                net.exmo.sixty_seconds.island.SixtySecondsIslands.ensureOceanStarted(level);
                net.exmo.sixty_seconds.island.SixtySecondsIslands.tickSiteKnowledge(level);
                net.exmo.sixty_seconds.island.SixtySecondsIslands.tick(level);
                net.exmo.sixty_seconds.island.ShoreHabitats.tick(level);
                net.exmo.sixty_seconds.logic.OceanVoyageProgress.tick(level);
                net.exmo.sixty_seconds.logic.SixtySecondsNpcSystem.tickWater(level);
            }
            // 迭代前做快照，避免事件列表在别处被并发注册/注销导致 ConcurrentModificationException
            for (ServerTickEvents.EndWorldTick listener : new java.util.ArrayList<>(ServerTickEvents.END_WORLD_TICK.invokers())) {
                listener.onEndTick(level);
            }
            // 潜水服套装效果：穿戴全套时获得水下呼吸
            for (net.minecraft.world.entity.player.Player player : level.players()) {
                if ((level.getGameTime() + player.getId()) % 20 == 0 && isFullDivingSuit(player)) {
                    player.addEffect(new net.minecraft.world.effect.MobEffectInstance(
                            net.minecraft.world.effect.MobEffects.WATER_BREATHING, 240, 0, false, false));
                }
            }
        }
    }

    /** 玩家是否穿戴整套潜水服（头盔/胸甲/护腿/靴）。 */
    private static boolean isFullDivingSuit(net.minecraft.world.entity.player.Player player) {
        return player.level().dimension()==SixtySeconds.OCEAN_DIMENSION && net.exmo.sixty_seconds.logic.OceanEquipment.diving(player);
    }

    @SubscribeEvent
    public static void onUseBlock(PlayerInteractEvent.RightClickBlock event) {
        if (event.getEntity() instanceof ServerPlayer player && event.getHand() == net.minecraft.world.InteractionHand.MAIN_HAND
                && player.getMainHandItem().isEmpty() && SixtySeconds.isOcean(player.serverLevel())
                && net.exmo.sixty_seconds.island.ShoreHabitats.forage(player, event.getPos())) {
            event.setCancellationResult(InteractionResult.SUCCESS);
            event.setCanceled(true);
            return;
        }
        for (UseBlockCallback callback : UseBlockCallback.EVENT.invokers()) {
            InteractionResult result = callback.interact(event.getEntity(), event.getLevel(), event.getHand(),
                    event.getHitVec());
            if (result != InteractionResult.PASS) {
                event.setCancellationResult(result);
                event.setCanceled(true);
                return;
            }
        }
    }

    @SubscribeEvent
    public static void onUseItem(PlayerInteractEvent.RightClickItem event) {
        for (UseItemCallback callback : UseItemCallback.EVENT.invokers()) {
            var holder = callback.interact(event.getEntity(), event.getLevel(), event.getHand());
            if (holder.getResult() != InteractionResult.PASS) {
                event.setCancellationResult(holder.getResult());
                event.setCanceled(true);
                return;
            }
        }
    }

    @SubscribeEvent
    public static void onUseEntity(PlayerInteractEvent.EntityInteract event) {
        for (UseEntityCallback callback : UseEntityCallback.EVENT.invokers()) {
            InteractionResult result = callback.interact(event.getEntity(), event.getLevel(), event.getHand(),
                    event.getTarget(), null);
            if (result != InteractionResult.PASS) {
                event.setCancellationResult(result);
                event.setCanceled(true);
                return;
            }
        }
    }

    @SubscribeEvent
    public static void onAttackEntity(AttackEntityEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        for (AttackEntityCallback callback : AttackEntityCallback.EVENT.invokers()) {
            InteractionResult result = callback.interact(player, player.level(), player.getUsedItemHand(),
                    event.getTarget(), null);
            if (result == InteractionResult.FAIL) {
                event.setCanceled(true);
                return;
            }
        }
    }

    @SubscribeEvent
    public static void onEntityJoin(EntityJoinLevelEvent event) {
        if (event.getLevel() instanceof ServerLevel level) {
            if(!SixtySeconds.isOcean(level) && (event.getEntity() instanceof net.exmo.sixty_seconds.entity.OceanCreatureEntity
                    || event.getEntity() instanceof net.exmo.sixty_seconds.entity.OceanEventVesselEntity
                    || event.getEntity() instanceof net.exmo.sixty_seconds.content.entity.SixtySecondsRescueBoatEntity)) {
                event.setCanceled(true);return;
            }
            if (event.loadedFromDisk() && event.getEntity() instanceof net.minecraft.world.entity.monster.Vex vex
                    && vex.getTags().contains(SixtySecondsWhisperSystem.WHISPER_TAG)
                    && !SixtySecondsWhisperSystem.restore(level, vex)) {
                event.setCanceled(true);
                return;
            }
            // 难度：怪物加入世界时按当前难度缩放攻击/血量（幂等）
            if (event.getEntity() instanceof LivingEntity mob) {
                net.exmo.sixty_seconds.logic.SixtySecondsDifficulty.applyToMob(mob);
            }
            OceanPopulation.joined(level, event.getEntity());
            net.exmo.sixty_seconds.network.SixtySecondsSeaChartPositionsS2CPacket.joined(level,event.getEntity());
            net.exmo.sixty_seconds.logic.SixtySecondsNpcSpawner.indexJoined(level,event.getEntity());
            for (ServerEntityEvents.Load listener : ServerEntityEvents.ENTITY_LOAD.invokers()) {
                listener.onLoad(event.getEntity(), level);
            }
        }
    }

    @SubscribeEvent
    public static void onEntityLeave(EntityLeaveLevelEvent event) {
        if(event.getLevel() instanceof ServerLevel level) net.exmo.sixty_seconds.network.SixtySecondsSeaChartPositionsS2CPacket.left(level,event.getEntity());
        if (event.getLevel() instanceof ServerLevel level) OceanPopulation.left(level, event.getEntity());
        if (event.getLevel() instanceof ServerLevel level) net.exmo.sixty_seconds.logic.SixtySecondsNpcSpawner.indexLeft(level,event.getEntity());
        if(event.getLevel() instanceof ServerLevel level && event.getEntity() instanceof LivingEntity living && living.getHealth()<=0
                && living.getPersistentData().hasUUID(net.exmo.sixty_seconds.logic.OceanEventDirector.EVENT)) {
            var record=net.exmo.sixty_seconds.logic.OceanEventDirector.record(level,living.getPersistentData().getUUID(net.exmo.sixty_seconds.logic.OceanEventDirector.EVENT));
            if(record.hasUUID("objectiveBoss") && record.getUUID("objectiveBoss").equals(living.getUUID())) record.putBoolean("bossDefeated",true);
        }
    }

    @SubscribeEvent
    public static void onIncomingDamage(LivingIncomingDamageEvent event) {
        LivingEntity entity = event.getEntity();
        if(entity.level() instanceof ServerLevel level && net.exmo.sixty_seconds.logic.RoundTimeStop.paused(level)
                && !(entity instanceof net.minecraft.world.entity.player.Player)
                && entity.getPersistentData().hasUUID(net.exmo.sixty_seconds.logic.OceanEventDirector.EVENT)) {
            event.setCanceled(true);return;
        }
        for (ServerLivingEntityEvents.AllowDamage listener : ServerLivingEntityEvents.ALLOW_DAMAGE.invokers()) {
            if (!listener.allowDamage(entity, event.getSource(), event.getAmount())) {
                event.setCanceled(true);
                return;
            }
        }
    }

    @SubscribeEvent
    public static void onDeath(LivingDeathEvent event) {
        LivingEntity entity = event.getEntity();
        for (ServerLivingEntityEvents.AllowDeath listener : ServerLivingEntityEvents.ALLOW_DEATH.invokers()) {
            if (!listener.allowDeath(entity, event.getSource(), entity.getHealth())) {
                event.setCanceled(true);
                return;
            }
        }
        if (entity instanceof ServerPlayer victim) {
            ServerPlayer killer = event.getSource().getEntity() instanceof ServerPlayer sp ? sp : null;
            for (AllowPlayerDeathWithKiller listener : AllowPlayerDeathWithKiller.EVENT.invokers()) {
                if (!listener.allowDeath(victim, killer, SixtySeconds.id("vanilla_death"))) {
                    event.setCanceled(true);
                    return;
                }
            }
        }
        for (ServerLivingEntityEvents.AfterDeath listener : ServerLivingEntityEvents.AFTER_DEATH.invokers()) {
            listener.afterDeath(entity, event.getSource());
        }
    }

    @SubscribeEvent(priority = net.neoforged.bus.api.EventPriority.LOWEST)
    public static void oceanObjectiveDeath(LivingDeathEvent event) {
        if(!event.isCanceled() && event.getEntity().level() instanceof net.minecraft.server.level.ServerLevel level) {
            if(event.getSource().getEntity() instanceof ServerPlayer player)
                net.exmo.sixty_seconds.logic.OceanEventDirector.combatContribution(level,event.getEntity(),player);
            net.exmo.sixty_seconds.logic.OceanEventDirector.removed(level,event.getEntity());
        }
    }

    @SubscribeEvent
    public static void onChat(ServerChatEvent event) {
        for (ServerMessageEvents.AllowChatMessage listener : ServerMessageEvents.ALLOW_CHAT_MESSAGE.invokers()) {
            if (!listener.allowChatMessage(event.getMessage(), event.getPlayer(), event.getRawText())) {
                event.setCanceled(true);
                return;
            }
        }
    }

    @SubscribeEvent
    public static void onJoin(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            ServerPlayConnectionEvents.Handler handler = new ServerPlayConnectionEvents.Handler(player);
            for (ServerPlayConnectionEvents.Join listener : ServerPlayConnectionEvents.JOIN.invokers()) {
                listener.onPlayReady(handler, null, player.getServer());
            }
            // 重载世界后，首位玩家加入时自动恢复上一局存档
            net.exmo.sixty_seconds.logic.SixtySecondsSaveManager.onPlayerJoin(player);
            net.exmo.sixty_seconds.logic.SixtySecondsTechTree.refresh(player);
            net.exmo.sixty_seconds.weather.WeatherSync.resend(player);
            net.exmo.sixty_seconds.logic.RoundTimeStop.sync(player);
        }
    }

    /**
     * 服务器停止（单人游戏里即「退出到主菜单 / 关闭存档」）时清空模组运行时状态。
     *
     * <p>本模组的存档相关状态是 static 的，而单人游戏换世界并不会重启 JVM，
     * 静态字段会原样带到下一个世界。残留的待恢复快照会让新世界的一局被上一世界的存档覆盖，
     * 表现为天数为 0、状态栏与 HUD 不显示、背包只剩 2 格等随机症状。</p>
     */
    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        for(var world:event.getServer().getAllLevels()) net.exmo.sixty_seconds.island.SixtySecondsIslands.saveSiteKnowledge(world);
        // 服务器即将关闭：立即保存当前对局进度，避免退出存档后进度丢失
        ServerLevel level = event.getServer().getLevel(Level.OVERWORLD);
        if (level != null) {
            net.exmo.sixty_seconds.logic.SixtySecondsSaveManager.saveIfUnfinished(level);
        }
        // 星图「已发现建筑」登记同步落盘（等待在途异步写结束，保证退出前写完）
        net.exmo.sixty_seconds.lostcities.SixtySecondsDiscoveredBuildings.saveAllNow();
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        net.exmo.sixty_seconds.island.SixtySecondsIslands.closeSiteKnowledge();
        net.exmo.sixty_seconds.logic.RoundTimeStop.forget(event.getServer());
        net.exmo.sixty_seconds.weather.WeatherSync.clearRuntime();
        net.exmo.sixty_seconds.logic.OceanEventWeather.clearRuntime();
        net.exmo.sixty_seconds.logic.RegionalWeatherDirector.clearRuntime();
        net.exmo.sixty_seconds.logic.SixtySecondsEventSystem.clearRuntime();
        // 先重置 RUNNING 标志，否则重进存档时 onPlayerJoin 检查 !RUNNING 为 false，不会触发 resume
        SixtySecondsMod.RUNNING = false;
        net.exmo.sixty_seconds.logic.SixtySecondsSaveManager.resetRuntimeState();
        net.exmo.sixty_seconds.logic.SixtySecondsReconnect.reset();
        // 清空星图「已发现建筑」内存表（单人换世界不残留上一个世界的静态状态）
        net.exmo.sixty_seconds.lostcities.SixtySecondsDiscoveredBuildings.resetAll();
    }

    @SubscribeEvent
    public static void onLeave(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            net.exmo.sixty_seconds.logic.SixtySecondsSleepSystem.releasePlayer(player);
            net.exmo.sixty_seconds.island.SixtySecondsIslands.clearTravel(player);
            net.exmo.sixty_seconds.logic.RegionalWeatherMechanics.remove(player);
            ServerPlayConnectionEvents.Handler handler = new ServerPlayConnectionEvents.Handler(player);
            // Capture the player's inventory/component snapshot first.  The
            // save manager can then include it even when the integrated server
            // immediately shuts down after the last player logs out.
            for (ServerPlayConnectionEvents.Disconnect listener : ServerPlayConnectionEvents.DISCONNECT.invokers()) {
                listener.onPlayDisconnect(handler, player.getServer());
            }
            // In singleplayer this callback is earlier than server shutdown;
            // save while the round component is still unfinished.
            net.exmo.sixty_seconds.logic.SixtySecondsSaveManager.queueIfUnfinished(player.serverLevel());
        }
    }

    @SubscribeEvent
    public static void onOceanDimensionTravel(net.neoforged.neoforge.event.entity.EntityTravelToDimensionEvent event) {
        if(event.getEntity() instanceof ServerPlayer p && net.exmo.sixty_seconds.logic.OceanRoundContext.blocksExit(p,event.getDimension())) {
            event.setCanceled(true);p.displayClientMessage(Component.translatable("sea.round.dimension_locked"),true);
        }
    }
    @SubscribeEvent
    public static void onRegionalDimensionChange(PlayerEvent.PlayerChangedDimensionEvent event) {
        if(event.getEntity() instanceof ServerPlayer player) net.exmo.sixty_seconds.island.SixtySecondsIslands.clearTravel(player);
        if(event.getEntity() instanceof ServerPlayer p) {net.exmo.sixty_seconds.logic.OceanRoundContext.enforce(p);net.exmo.sixty_seconds.logic.RoundTimeStop.sync(p);}
        if(event.getEntity() instanceof ServerPlayer player) net.exmo.sixty_seconds.logic.RegionalWeatherMechanics.remove(player);
    }

    @SubscribeEvent
    public static void onRegionalRespawn(PlayerEvent.PlayerRespawnEvent event) {
        if(event.getEntity() instanceof ServerPlayer p) net.exmo.sixty_seconds.logic.SixtySecondsSleepSystem.releasePlayer(p);
        if(event.getEntity() instanceof ServerPlayer player) net.exmo.sixty_seconds.island.SixtySecondsIslands.clearTravel(player);
        if(event.getEntity() instanceof ServerPlayer p) {net.exmo.sixty_seconds.logic.OceanRoundContext.enforce(p);net.exmo.sixty_seconds.logic.RoundTimeStop.sync(p);}
        if(event.getEntity() instanceof ServerPlayer player) net.exmo.sixty_seconds.logic.RegionalWeatherMechanics.remove(player);
    }

    // 庇护所内禁止使用采掘镐 / 采掘锹 / 采掘剪刀挖掘方块。
    @SubscribeEvent
    public static void onOceanChunkLoad(net.neoforged.neoforge.event.level.ChunkEvent.Load event) {
        if(event.getLevel() instanceof ServerLevel level && !event.isNewChunk())
            net.exmo.sixty_seconds.island.SixtySecondsIslands.queueSiteSurvey(level,event.getChunk().getPos().toLong());
    }

    @SubscribeEvent
    public static void onBlockBreak(BlockEvent.BreakEvent event) {
        if (!(event.getPlayer() instanceof ServerPlayer player)) {
            return;
        }
        Level level = player.level();
        if (!SixtySecondsMod.isActive(level) || !SixtySecondsDailyEvents.isPlayerInShelter(player)) {
            return;
        }
        Item held = player.getMainHandItem().getItem();
        if (held == ModItems.SIXTY_SECONDS_MINING_PICKAXE
                || held == ModItems.SIXTY_SECONDS_MINING_SHOVEL
                || held == ModItems.SIXTY_SECONDS_MINING_SHEARS) {
            event.setCanceled(true);
            player.displayClientMessage(Component.translatable(
                    "message.sixty_seconds.sixty_seconds.mining_tool.disabled_in_shelter").withStyle(ChatFormatting.RED), true);
        }
    }
}
