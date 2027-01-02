package net.exmo.sixty_seconds.client;

import net.exmo.sixty_seconds.SixtySeconds;
import net.exmo.sixty_seconds.bridge.SixtySecGameWorldComponent;
import net.exmo.sixty_seconds.bridge.client.CommonHudRenderCallback;
import net.exmo.sixty_seconds.bridge.client.FakeGuiGraphics;
import net.exmo.sixty_seconds.bridge.client.SixtySecBridgeClient;
import net.exmo.sixty_seconds.bridge.client.TaskBlockOverlayRenderer;
import net.exmo.sixty_seconds.bridge.entity.PlayerBodyEntity;
import net.exmo.sixty_seconds.bridge.fabric.ClientPlayConnectionEvents;
import net.exmo.sixty_seconds.bridge.fabric.ClientPlayNetworking;
import net.exmo.sixty_seconds.bridge.fabric.ClientTickEvents;
import net.exmo.sixty_seconds.bridge.fabric.HudRenderCallback;
import net.exmo.sixty_seconds.bridge.fabric.ItemTooltipCallback;
import net.exmo.sixty_seconds.bridge.fabric.KeyBindingHelper;
import net.exmo.sixty_seconds.bridge.fabric.WorldRenderContext;
import net.exmo.sixty_seconds.bridge.fabric.WorldRenderEvents;
import net.exmo.sixty_seconds.client.map.AreaMapHud;
import net.exmo.sixty_seconds.client.map.AreaMapManager;
import net.exmo.sixty_seconds.client.map.StarMapHud;
import net.exmo.sixty_seconds.client.map.StarMapManager;
import net.exmo.sixty_seconds.client.SeaChartReturnHud;
import net.exmo.sixty_seconds.client.render.CanyuesaHorseRenderer;
import net.exmo.sixty_seconds.client.render.OceanSeaMonsterRenderer;
import net.exmo.sixty_seconds.client.render.OceanSharkRenderer;
import net.exmo.sixty_seconds.client.render.OceanFloorMonsterRenderer;
import net.exmo.sixty_seconds.client.render.OceanFaunaRenderer;
import net.exmo.sixty_seconds.client.render.SixtySecondsBossRenderer;
import net.exmo.sixty_seconds.client.render.OceanTitanRenderer;
import net.exmo.sixty_seconds.client.render.SixtySecondsSubmarineRenderer;
import net.exmo.sixty_seconds.entity.OceanFloorMonsterEntity;
import net.exmo.sixty_seconds.client.render.RainbowHorseRenderer;
import net.exmo.sixty_seconds.client.render.SuperPigHorseRenderer;
import net.exmo.sixty_seconds.client.render.SixtySecondsArrowRenderer;
import net.exmo.sixty_seconds.client.render.SixtySecondsFlyingVehicleRenderer;
import net.exmo.sixty_seconds.client.render.SixtySecondsMonsterRenderer;
import net.exmo.sixty_seconds.client.render.SixtySecondsNpcRenderer;
import net.exmo.sixty_seconds.client.render.SixtySecondsRvRenderer;
import net.exmo.sixty_seconds.client.render.SixtySecondsSeaVehicleRenderer;
import net.exmo.sixty_seconds.client.render.SixtySecondsTurretRenderer;
import net.exmo.sixty_seconds.client.render.SixtySecondsVehicleRenderer;
import net.exmo.sixty_seconds.client.render.PlayerBodyRenderer;
import net.exmo.sixty_seconds.client.gui.screen.NewspaperScreen;
import net.exmo.sixty_seconds.client.gui.screen.RadioChannelScreen;
import net.exmo.sixty_seconds.client.screen.SixtySecondsInventoryScreen;
import net.exmo.sixty_seconds.client.screen.SpecialInventoryScreen;
import com.sighs.petiteinventory.client.ClientInventoryContext;
import com.sighs.petiteinventory.client.ScreenLayoutSettings;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.player.LocalPlayer;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.exmo.sixty_seconds.client.screen.AirdropLootEditScreen;
import net.exmo.sixty_seconds.client.screen.BreakInSelectScreen;
import net.exmo.sixty_seconds.client.screen.DismantleScreen;
import net.exmo.sixty_seconds.client.screen.LootTableEditScreen;
import net.exmo.sixty_seconds.client.screen.NpcDialogueScreen;
import net.exmo.sixty_seconds.client.screen.NpcShopEditScreen;
import net.exmo.sixty_seconds.client.screen.NpcShopScreen;
import net.exmo.sixty_seconds.client.screen.PowerPanelScreen;
import net.exmo.sixty_seconds.client.screen.RandomSupplyBoxConfigScreen;
import net.exmo.sixty_seconds.client.screen.ShelterDoorScreen;
import net.exmo.sixty_seconds.client.screen.ShelterPanelScreen;
import net.exmo.sixty_seconds.client.screen.SixtySecondsDoorScreen;
import net.exmo.sixty_seconds.client.screen.StarMapScreen;
import net.exmo.sixty_seconds.client.screen.SixtySecondsRvScreen;
import net.exmo.sixty_seconds.client.screen.StationCraftScreen;
import net.exmo.sixty_seconds.client.screen.TeamLobbyScreen;
import net.exmo.sixty_seconds.client.screen.TechTreeScreen;
import net.exmo.sixty_seconds.client.screen.TradeScreen;
import net.exmo.sixty_seconds.integration.PetiteInventoryIntegration;
import net.exmo.sixty_seconds.client.screen.VisitChatScreen;
import net.exmo.sixty_seconds.client.screen.VisitPromptScreen;
import net.exmo.sixty_seconds.client.screen.VisitRequestScreen;
import net.exmo.sixty_seconds.content.entity.SixtySecondsFlyingVehicleEntity;
import net.exmo.sixty_seconds.content.entity.SixtySecondsRvEntity;
import net.exmo.sixty_seconds.content.entity.SixtySecondsSeaVehicleEntity;
import net.exmo.sixty_seconds.content.entity.SixtySecondsVehicleEntity;
import net.exmo.sixty_seconds.content.entity.WheelchairEntity;
import net.exmo.sixty_seconds.network.GunTracerS2CPacket;
import net.exmo.sixty_seconds.network.OpenAirdropEditS2CPacket;
import net.exmo.sixty_seconds.network.OpenBreakInSelectS2CPacket;
import net.exmo.sixty_seconds.network.OpenDismantleS2CPacket;
import net.exmo.sixty_seconds.network.OpenLootTableEditS2CPacket;
import net.exmo.sixty_seconds.network.OpenNpcDialogueS2CPacket;
import net.exmo.sixty_seconds.network.OpenNpcShopEditS2CPacket;
import net.exmo.sixty_seconds.network.OpenNpcShopS2CPacket;
import net.exmo.sixty_seconds.network.OpenPowerPanelS2CPacket;
import net.exmo.sixty_seconds.network.OpenRadioChannelS2CPacket;
import net.exmo.sixty_seconds.network.OpenRandomSupplyBoxConfigS2CPacket;
import net.exmo.sixty_seconds.network.OpenWeightConfigS2CPacket;
import net.exmo.sixty_seconds.network.ComponentSyncS2CPacket;
import net.exmo.sixty_seconds.network.CreateClientMarkingAreaPacket;
import net.exmo.sixty_seconds.network.SixtySecondsGunShootC2SPacket;
import net.exmo.sixty_seconds.bridge.event.OpenPhoneDialScreen;
import net.exmo.sixty_seconds.bridge.event.ClientGunFire;
import net.exmo.sixty_seconds.client.ComponentSyncClient;
import net.exmo.sixty_seconds.client.ClientMarkingAreaManager;
import net.exmo.sixty_seconds.client.screen.minigame.PhoneDialScreen;
import net.minecraft.client.CameraType;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.exmo.sixty_seconds.client.WeightConfigClient;
import net.exmo.sixty_seconds.client.screen.WeightConfigScreen;
import net.exmo.sixty_seconds.client.screen.SixtySecondsTraitScreen;
import net.exmo.sixty_seconds.network.OpenRvConsoleS2CPacket;
import net.exmo.sixty_seconds.network.OpenShelterDoorS2CPacket;
import net.exmo.sixty_seconds.network.OpenShelterPanelS2CPacket;
import net.exmo.sixty_seconds.network.OpenSixtySecondsDoorS2CPacket;
import net.exmo.sixty_seconds.network.OpenStationS2CPacket;
import net.exmo.sixty_seconds.network.OpenTeamLobbyS2CPacket;
import net.exmo.sixty_seconds.network.OpenTechTreeS2CPacket;
import net.exmo.sixty_seconds.network.OpenTradeS2CPacket;
import net.exmo.sixty_seconds.network.OpenVaultLockpickS2CPacket;
import net.exmo.sixty_seconds.network.OpenVisitChatS2CPacket;
import net.exmo.sixty_seconds.network.OpenVisitPromptS2CPacket;
import net.exmo.sixty_seconds.network.OpenVisitRequestS2CPacket;
import net.exmo.sixty_seconds.network.PlayerHealthS2CPacket;
import net.exmo.sixty_seconds.network.ShowCustomNewspaperPacket;
import net.exmo.sixty_seconds.network.SleepBlackoutS2CPacket;
import net.exmo.sixty_seconds.network.SixtySecondsCorpseMarkS2CPacket;
import net.exmo.sixty_seconds.network.SixtySecondsIntroPayload;
import net.exmo.sixty_seconds.network.SixtySecondsMapZoneS2CPacket;
import net.exmo.sixty_seconds.network.SixtySecondsSeaChartArrivalS2CPacket;
import net.exmo.sixty_seconds.network.SixtySecondsSeaChartPositionsS2CPacket;
import net.exmo.sixty_seconds.network.SixtySecondsSeaChartReturnCancelS2CPacket;
import net.exmo.sixty_seconds.network.SixtySecondsSeaChartReturnStartS2CPacket;
import net.exmo.sixty_seconds.network.SixtySecondsSeaChartS2CPacket;
import net.exmo.sixty_seconds.network.SixtySecondsSeaChartSailStartS2CPacket;
import net.exmo.sixty_seconds.network.SixtySecondsStarMapRequestC2SPacket;
import net.exmo.sixty_seconds.network.SixtySecondsStarMapS2CPacket;
import net.exmo.sixty_seconds.network.SixtySecondsStationStockS2CPacket;
import net.exmo.sixty_seconds.network.SupplySearchS2CPacket;
import net.exmo.sixty_seconds.network.VaultLockpickCompleteC2SPacket;
import net.exmo.sixty_seconds.client.screen.minigame.LockpickMinigameScreen;
import net.exmo.sixty_seconds.network.VehicleCameraS2CPacket;
import net.exmo.sixty_seconds.network.VisitChatMessageS2CPacket;
import net.exmo.sixty_seconds.registry.ModBlocks;
import net.exmo.sixty_seconds.registry.ModEntities;
import net.exmo.sixty_seconds.registry.ModParticles;
import net.exmo.sixty_seconds.client.weather.WeatherParticle;
import net.exmo.sixty_seconds.client.weather.WeatherParticleSpawner;
import net.minecraft.client.Minecraft;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.HumanoidMobRenderer;
import net.minecraft.client.renderer.entity.ThrownItemRenderer;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.exmo.sixty_seconds.content.entity.WheelchairEntityModel;
import net.exmo.sixty_seconds.content.entity.WheelchairEntityRenderer;
import net.exmo.sixty_seconds.content.entity.WheelchairFieldItemRenderer;
import net.exmo.sixty_seconds.content.item.NewspaperItem;
import net.exmo.sixty_seconds.content.item.SixtySecondsNoteItem;
import net.exmo.sixty_seconds.content.item.SeaChartItem;
import net.exmo.sixty_seconds.content.item.StarMapItem;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.event.RegisterParticleProvidersEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.event.RenderTooltipEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.ItemTooltipEvent;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.platform.Window;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.exmo.sixty_seconds.client.weather.WeatherTheme;
import net.exmo.sixty_seconds.client.weather.WeatherThemes;
import net.exmo.sixty_seconds.weather.ClientWeatherState;
import net.exmo.sixty_seconds.network.WeatherS2CPacket;
import net.exmo.sixty_seconds.weather.WeatherVisualConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.KeyMapping;
import net.neoforged.neoforge.client.settings.KeyConflictContext;
import net.neoforged.neoforge.client.settings.KeyModifier;
import com.mojang.blaze3d.platform.InputConstants;
import org.lwjgl.glfw.GLFW;
import net.exmo.sixty_seconds.bridge.fabric.KeyBindingHelper;
import net.exmo.sixty_seconds.content.entity.SixtySecondsSubmarineEntity;

import java.util.List;

@EventBusSubscriber(modid = SixtySeconds.MOD_ID, value = Dist.CLIENT)
public final class SixtySecondsClient {
    private SixtySecondsClient() {
    }

    /** 潜水艇下潜键（左 Ctrl）：抬头/低头控制见 SixtySecondsSubmarineEntity。 */
    public static final KeyMapping SUBMARINE_DESCEND = KeyBindingHelper.registerKeyBinding(
            new KeyMapping("key.sixty_seconds.submarine_descend",
                    KeyConflictContext.IN_GAME, KeyModifier.CONTROL,
                    InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_LEFT_CONTROL,
                    "key.categories.sixty_seconds"));

    /** 天赋特质界面键（C）：60s 未启动为预览，已启动方可加点；游戏结束重置。 */
    public static final KeyMapping TRAIT_KEY = KeyBindingHelper.registerKeyBinding(
            new KeyMapping("key.sixty_seconds.trait",
                    KeyConflictContext.IN_GAME, KeyModifier.NONE,
                    InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_C,
                    "key.categories.sixty_seconds"));

    /** 上一次已上报服务端的潜水艇升降状态，用于只在状态变化时才发包。 */
    private static boolean lastSubAscend = false;
    private static boolean lastSubDescend = false;
    /** 潜水艇控制包心跳计数（定期强制上报，防止状态失步）。 */
    private static int subHeartbeat = 0;

    @SubscribeEvent
    public static void onClientSetup(FMLClientSetupEvent event) {
        event.enqueueWork(() -> {
            net.minecraft.client.renderer.item.ItemProperties.register(net.exmo.sixty_seconds.registry.ModItems.HOLD_STAR_MAP.get(),
                    net.exmo.sixty_seconds.SixtySeconds.id("ocean_radar"),(stack,world,entity,seed)->
                    world!=null && world.dimension()==net.exmo.sixty_seconds.SixtySeconds.OCEAN_DIMENSION?1:0);
            // PetiteInventory defaults this switch to false.  Without it,
            // normal chest/storage screens never contribute their container
            // slots to PetiteInventory's grid, so item footprints appear as
            // ordinary one-cell stacks even when the rules are registered.
            ScreenLayoutSettings.setDefaultEnabled(true);
            ClientInventoryContext.invalidate();
            // Reapply after all common-setup listeners have loaded
            // PetiteInventory's persisted rule table.  This guarantees that
            // the weight footprints are the final exact rules on the client.
            PetiteInventoryIntegration.installWeightRules();
            registerPayloadReceivers();
            NewspaperItem.runner = (stack, hand) -> {
                Minecraft minecraft = Minecraft.getInstance();
                if (!hand.equals(InteractionHand.MAIN_HAND)) {
                    return false;
                }
                minecraft.setScreen(new NewspaperScreen(stack, hand));
                return true;
            };
            // 便签：右键打开纸张书写页（可打字并保存，不署名）。
            SixtySecondsNoteItem.runner = (stack, hand) -> {
                Minecraft minecraft = Minecraft.getInstance();
                if (!hand.equals(InteractionHand.MAIN_HAND)) {
                    return false;
                }
                if (minecraft.screen == null) {
                    minecraft.setScreen(new NewspaperScreen(stack, hand, false));
                    return true;
                }
                return false;
            };
            // 星图物品右键打开全屏星图：加载本地已探索缓存 → 请求服务端刷新星级区域 → 打开界面。
            StarMapItem.openScreenCallback = () -> {
                Minecraft minecraft = Minecraft.getInstance();
                if (minecraft.player == null) {
                    return;
                }
                if(minecraft.level!=null && minecraft.level.dimension()==net.exmo.sixty_seconds.SixtySeconds.OCEAN_DIMENSION) {
                    SeaChartReturnHud.openFullScreenChart();return;
                }
                StarMapManager.loadExploredChunks();
                ClientPlayNetworking.send(new SixtySecondsStarMapRequestC2SPacket());
                minecraft.setScreen(new StarMapScreen());
            };
            // 海图物品右键打开全屏海图：请求服务端下发海图数据并打开界面（与 StarMapItem 同模式）。
            SeaChartItem.openScreenCallback = () -> {
                Minecraft minecraft = Minecraft.getInstance();
                if (minecraft.player == null) {
                    return;
                }
                SeaChartReturnHud.openFullScreenChart();
            };
            SixtySecondsHud.register();
            SixtySecondsCombatHud.register();
            SixtySecondsSearchHud.register();
            SixtySecondsSleepOverlay.register();
            SixtySecondsRvHud.register();
            SixtySecondsBlockNameHud.register();
            SixtySecondsTooltips.register();
            SixtySecondsNameTag.register();
            SixtySecondsClientMapZone.register();
            TeamPingClientHandler.register();
            SixtySecondsHelicopterClient.register();
            SixtySecondsEndGameClient.register();
            SeaChartReturnHud.register();
            StarMapManager.register();
            StarMapHud.register();
            AreaMapManager.register();
            AreaMapHud.register();
            // 电话拨号界面：公共物品类通过 OpenPhoneDialScreen 钩子打开（避免服务端加载客户端类）
            OpenPhoneDialScreen.EVENT.register((stack, hand) ->
                    Minecraft.getInstance().setScreen(new PhoneDialScreen(stack, hand)));
            // 车辆摄像机切换：接收器必须在客户端类注册，不能写在 payload 里
            // （payload 类在专用服务端注册时也会被加载，内嵌客户端类会导致 dist 崩溃）
            ClientPlayNetworking.registerGlobalReceiver(VehicleCameraS2CPacket.ID, (payload, context) ->
                    context.client().execute(() -> {
                        if (payload.thirdPerson()) {
                            Minecraft.getInstance().options.setCameraType(CameraType.THIRD_PERSON_BACK);
                        } else {
                            Minecraft.getInstance().options.setCameraType(CameraType.FIRST_PERSON);
                        }
                    }));
            // CCA 组件同步：接收逻辑在客户端类（ComponentSyncClient），payload 只保留编解码
            ClientPlayNetworking.registerGlobalReceiver(ComponentSyncS2CPacket.ID, (payload, context) ->
                    context.client().execute(() -> ComponentSyncClient.handle(payload)));
            // 标记弹区域：服务端广播 → 客户端创建粒子区域（收包 + tick 都在客户端侧）
            ClientPlayNetworking.registerGlobalReceiver(CreateClientMarkingAreaPacket.ID, (payload, context) ->
                    context.client().execute(() -> {
                        if (context.client().level != null) {
                            ClientMarkingAreaManager.createMarkingArea(context.client().level,
                                    payload.position(), payload.radius(), payload.durationTicks());
                        }
                    }));
            // 枪械客户端开火：发送 C2S 的逻辑在客户端类，公共物品类只调用 ClientGunFire 钩子
            ClientGunFire.EVENT.register((gun, user, stack) -> {
                HitResult result = gun.getGunTarget(user, gun.range());
                int targetId = result instanceof EntityHitResult ehr ? ehr.getEntity().getId() : -1;
                ClientPlayNetworking.send(new SixtySecondsGunShootC2SPacket(targetId));
            });
            ClientPlayNetworking.registerGlobalReceiver(OpenRadioChannelS2CPacket.ID, (payload, context) ->
                    context.client().execute(() -> context.client().setScreen(new RadioChannelScreen(payload.currentChannel()))));
            ClientPlayNetworking.registerGlobalReceiver(ShowCustomNewspaperPacket.ID, (payload, context) ->
                    context.client().execute(() -> context.client().setScreen(new NewspaperScreen(payload.pages(),
                            payload.title().orElse(Component.literal("")),
                            payload.author().orElse(Component.literal(""))))));
            // 小游戏镶板：创造模式打开配置界面；冒险模式打开小游戏界面
            ClientPlayNetworking.registerGlobalReceiver(net.exmo.sixty_seconds.network.MinigameQuestPayload.OpenConfig.ID,
                    (payload, context) -> context.client().execute(() -> context.client().setScreen(
                            new net.exmo.sixty_seconds.client.screen.minigame.MinigameQuestConfigScreen(
                                    payload.pos(),
                                    payload.data().getString("MinigameId"),
                                    payload.data().getInt("MarkerColor"),
                                    payload.data().getBoolean("IsTaskMarker")))));
            ClientPlayNetworking.registerGlobalReceiver(net.exmo.sixty_seconds.network.MinigameQuestPayload.OpenGame.ID,
                    (payload, context) -> context.client().execute(() -> {
                        Runnable onSuccess = () -> net.exmo.sixty_seconds.bridge.fabric.ClientPlayNetworking.send(
                                new net.exmo.sixty_seconds.network.MinigameQuestPayload.CompleteGame(payload.pos()));
                        net.minecraft.client.gui.screens.Screen screen =
                                net.exmo.sixty_seconds.client.screen.minigame.MinigameScreenFactory.create(
                                        payload.minigameId(), payload.pos(), onSuccess);
                        if (screen != null) {
                            context.client().setScreen(screen);
                        }
                    }));
            // 天气粒子生成器监听（即使下方粒子提供器注册异常也不影响生成器 tick）
            NeoForge.EVENT_BUS.addListener(SixtySecondsClient::onClientTick);
            NeoForge.EVENT_BUS.addListener(SixtySecondsClient::onLogout);
            NeoForge.EVENT_BUS.addListener(SixtySecondsClient::onWorldRender);
            NeoForge.EVENT_BUS.addListener(SixtySecondsClient::onTooltip);
            NeoForge.EVENT_BUS.addListener(SixtySecondsClient::onScreenOpening);
        });
    }

    /**
     * 用 registerSpriteSet 注册天气粒子提供器：引擎会在粒子图集加载完成后，
     * 把对应 particles.json 中声明的 SpriteSet（rain/smoke）传入 Provider，
     * 从而避免手动 getTextureAtlas(...).apply(...) 在图集未就绪时抛 NPE。
     */
    @SubscribeEvent
    public static void registerMenuScreens(net.neoforged.neoforge.client.event.RegisterMenuScreensEvent event) {
        event.register(net.exmo.sixty_seconds.registry.ModMenuTypes.SUPPLY_SEARCH.get(),
                net.exmo.sixty_seconds.client.screen.SupplySearchScreen::new);
        event.register(net.exmo.sixty_seconds.registry.ModMenuTypes.SPECIAL_INVENTORY.get(),
                SpecialInventoryScreen::new);
    }

    @SubscribeEvent
    public static void registerParticleProviders(RegisterParticleProvidersEvent event) {
        ModParticles.REGIONAL_WEATHER.values().forEach(type->event.registerSpriteSet(type,
                sprites->new net.exmo.sixty_seconds.client.weather.RegionalWeatherParticle.Provider(sprites,false)));
        event.registerSpriteSet(ModParticles.REGIONAL_SPRAY,sprites->new net.exmo.sixty_seconds.client.weather.RegionalWeatherParticle.Provider(sprites,true));
        ModParticles.OCEAN_WEATHER.values().forEach(type->event.registerSpriteSet(type,
                (SpriteSet sprites)->new WeatherParticle.Provider(sprites)));
        event.registerSpriteSet(ModParticles.WEATHER_STREAK,
                (SpriteSet sprites) -> new WeatherParticle.Provider(sprites));
        event.registerSpriteSet(ModParticles.WEATHER_DUST,
                (SpriteSet sprites) -> new WeatherParticle.Provider(sprites));
        event.registerSpriteSet(ModParticles.WEATHER_POLLUTION_RAIN,
                (SpriteSet sprites) -> new WeatherParticle.Provider(sprites));
        event.registerSpriteSet(ModParticles.WEATHER_BLOOD_MOTE,
                (SpriteSet sprites) -> new WeatherParticle.Provider(sprites));
        event.registerSpriteSet(ModParticles.WEATHER_SPARK,
                (SpriteSet sprites) -> new WeatherParticle.Provider(sprites));
        event.registerSpriteSet(ModParticles.WEATHER_RADIATION,
                (SpriteSet sprites) -> new WeatherParticle.Provider(sprites));
        event.registerSpriteSet(ModParticles.WEATHER_EMBER,
                (SpriteSet sprites) -> new WeatherParticle.Provider(sprites));
        event.registerSpriteSet(ModParticles.WEATHER_SNOW,
                (SpriteSet sprites) -> new WeatherParticle.Provider(sprites));
        event.registerSpriteSet(ModParticles.WEATHER_BUBBLE,
                (SpriteSet sprites) -> new WeatherParticle.Provider(sprites));
        event.registerSpriteSet(ModParticles.WEATHER_SAND,
                (SpriteSet sprites) -> new WeatherParticle.Provider(sprites));
        event.registerSpriteSet(ModParticles.WEATHER_SPORE,
                (SpriteSet sprites) -> new WeatherParticle.Provider(sprites));
        event.registerSpriteSet(ModParticles.WEATHER_ASH,
                (SpriteSet sprites) -> new WeatherParticle.Provider(sprites));
        event.registerSpriteSet(ModParticles.WEATHER_FIRE_RAIN,
                (SpriteSet sprites) -> new WeatherParticle.Provider(sprites));
        event.registerSpriteSet(ModParticles.WEATHER_CRYSTAL,
                (SpriteSet sprites) -> new WeatherParticle.Provider(sprites));
        event.registerSpriteSet(ModParticles.WEATHER_TOXIC_SPORE,
                (SpriteSet sprites) -> new WeatherParticle.Provider(sprites));
        event.registerSpriteSet(ModParticles.WEATHER_SOLAR,
                (SpriteSet sprites) -> new WeatherParticle.Provider(sprites));
        event.registerSpriteSet(ModParticles.WEATHER_SOUL,
                (SpriteSet sprites) -> new WeatherParticle.Provider(sprites));
        event.registerSpriteSet(ModParticles.WEATHER_EMBER_STORM,
                (SpriteSet sprites) -> new WeatherParticle.Provider(sprites));
    }

    @SubscribeEvent
    public static void registerRenderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerBlockEntityRenderer(ModBlocks.SIXTY_SECONDS_TURRET_ENTITY, SixtySecondsTurretRenderer::new);
        event.registerEntityRenderer(ModEntities.SIXTY_SECONDS_RAFT,
                ctx -> new SixtySecondsSeaVehicleRenderer(ctx, SixtySecondsSeaVehicleEntity.Kind.RAFT));
        event.registerEntityRenderer(ModEntities.SIXTY_SECONDS_MOTORBOAT,
                ctx -> new SixtySecondsSeaVehicleRenderer(ctx, SixtySecondsSeaVehicleEntity.Kind.MOTORBOAT));
        event.registerEntityRenderer(ModEntities.SIXTY_SECONDS_FISHING_BOAT,
                ctx -> new SixtySecondsSeaVehicleRenderer(ctx, SixtySecondsSeaVehicleEntity.Kind.FISHING_BOAT));
        event.registerEntityRenderer(ModEntities.SIXTY_SECONDS_MOTORCYCLE,
                ctx -> new SixtySecondsVehicleRenderer(ctx, SixtySecondsVehicleEntity.Kind.MOTORCYCLE));
        event.registerEntityRenderer(ModEntities.SIXTY_SECONDS_CAR,
                ctx -> new SixtySecondsVehicleRenderer(ctx, SixtySecondsVehicleEntity.Kind.CAR));
        event.registerEntityRenderer(ModEntities.SIXTY_SECONDS_RV, SixtySecondsRvRenderer::new);
        event.registerEntityRenderer(ModEntities.SIXTY_SECONDS_RESCUE_BOAT,
                context -> new SixtySecondsRvRenderer(context, true));
        event.registerEntityRenderer(ModEntities.SIXTY_SECONDS_FLYER,
                ctx -> new SixtySecondsFlyingVehicleRenderer(ctx, SixtySecondsFlyingVehicleEntity.Kind.FLYER));
        event.registerEntityRenderer(ModEntities.SIXTY_SECONDS_HELICOPTER,
                ctx -> new SixtySecondsFlyingVehicleRenderer(ctx, SixtySecondsFlyingVehicleEntity.Kind.HELICOPTER));
        event.registerEntityRenderer(ModEntities.SIXTY_SECONDS_AIRPLANE,
                ctx -> new SixtySecondsFlyingVehicleRenderer(ctx, SixtySecondsFlyingVehicleEntity.Kind.AIRPLANE));
        event.registerEntityRenderer(ModEntities.SIXTY_SECONDS_MONSTER, SixtySecondsMonsterRenderer::new);
        event.registerEntityRenderer(ModEntities.SIXTY_SECONDS_BOSS, SixtySecondsBossRenderer::new);
        event.registerEntityRenderer(ModEntities.SIXTY_SECONDS_ACID_SPIT, ThrownItemRenderer::new);
        event.registerEntityRenderer(ModEntities.SIXTY_SECONDS_ARROW, SixtySecondsArrowRenderer::new);
        event.registerEntityRenderer(ModEntities.SIXTY_SECONDS_NPC, SixtySecondsNpcRenderer::new);
        event.registerEntityRenderer(ModEntities.OCEAN_EVENT_VESSEL.get(), net.exmo.sixty_seconds.client.render.OceanEventVesselRenderer::new);
        event.registerEntityRenderer(ModEntities.OCEAN_SHARK, OceanSharkRenderer::new);
        event.registerEntityRenderer(ModEntities.OCEAN_SEA_MONSTER, OceanSeaMonsterRenderer::new);
        event.registerEntityRenderer(ModEntities.OCEAN_FLOOR_MONSTER, OceanFloorMonsterRenderer::new);
        event.registerEntityRenderer(ModEntities.SHORE_ANIMAL.get(), net.exmo.sixty_seconds.client.render.ShoreRenderer::new);
        event.registerEntityRenderer(ModEntities.OCEAN_FAUNA, OceanFaunaRenderer::new);
        event.registerEntityRenderer(ModEntities.OCEAN_TITAN, OceanTitanRenderer::new);
        event.registerEntityRenderer(ModEntities.SIXTY_SECONDS_SUBMARINE, SixtySecondsSubmarineRenderer::new);
        event.registerEntityRenderer(ModEntities.SUPER_PIG_HORSE, SuperPigHorseRenderer::new);
        event.registerEntityRenderer(ModEntities.RAINBOW_HORSE, RainbowHorseRenderer::new);
        event.registerEntityRenderer(ModEntities.CANYUESA_HORSE, CanyuesaHorseRenderer::new);
        event.registerEntityRenderer(ModEntities.SIXTY_SECONDS_GRENADE, ThrownItemRenderer::new);
        event.registerEntityRenderer(ModEntities.WHEELCHAIR, WheelchairEntityRenderer::new);
        event.registerEntityRenderer(ModEntities.WHEELCHAIR_FIELD_ITEM, WheelchairFieldItemRenderer::new);
        event.registerEntityRenderer(ModEntities.PLAYER_BODY, PlayerBodyRenderer::new);
    }

    @SubscribeEvent
    public static void registerLayerDefinitions(EntityRenderersEvent.RegisterLayerDefinitions event) {
        event.registerLayerDefinition(WheelchairEntityModel.LAYER_LOCATION, WheelchairEntityModel::createBodyLayer);
    }

    @SubscribeEvent
    public static void registerKeys(RegisterKeyMappingsEvent event) {
        for (var key : KeyBindingHelper.KEYS) {
            event.register(key);
        }
    }

    private static void onClientTick(ClientTickEvent.Post event) {
        Minecraft client = Minecraft.getInstance();
        if (TRAIT_KEY.consumeClick() && client.screen == null && client.player != null) {
            client.setScreen(new SixtySecondsTraitScreen());
        }
        if (client.level != null) {
            SixtySecGameWorldComponent.KEY.get(client.level).clientTick();
        }
        ClientMarkingAreaManager.tick(); // 标记弹粒子区域推进/过期
        WeatherParticleSpawner.tick(client);
        net.exmo.sixty_seconds.client.weather.RegionalWeatherEffects.tick(client);
        // 潜水艇：把空格(上浮)/左 Ctrl(下潜) 通过网络包发给服务端。
        // 注意：不能直接 sub.setAscending(...) —— entityData 由服务端权威持有，
        // 客户端写入不会同步，服务端永远读到 false，升降就会失效。
        if (client.player != null && client.player.getVehicle() instanceof SixtySecondsSubmarineEntity sub) {
            boolean ascend = client.options.keyJump.isDown();
            boolean descend = SUBMARINE_DESCEND.isDown();
            // 本地同步一份，供客户端渲染平滑（真正驱动移动的是服务端那份）
            sub.setAscending(ascend);
            sub.setDescending(descend);
            // 状态变化时才发包，避免每 tick 刷屏；另加 20 tick 心跳防止边缘情况失步
            if (ascend != lastSubAscend || descend != lastSubDescend || subHeartbeat++ % 20 == 0) {
                lastSubAscend = ascend;
                lastSubDescend = descend;
                net.exmo.sixty_seconds.bridge.fabric.ClientPlayNetworking.send(
                        new net.exmo.sixty_seconds.network.SubmarineControlC2SPacket(ascend, descend));
            }
        } else {
            lastSubAscend = false;
            lastSubDescend = false;
        }
        for (ClientTickEvents.EndTick listener : ClientTickEvents.END_CLIENT_TICK.invokers()) {
            listener.onEndTick(client);
        }
    }

    private static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        net.exmo.sixty_seconds.weather.RoundTimeStopClient.set(false);
        Minecraft client = Minecraft.getInstance();
        // 离开世界/切换存档时清空天气预览，避免旧世界状态带入新世界
        net.exmo.sixty_seconds.weather.ClientWeatherState.reset();
        net.exmo.sixty_seconds.client.weather.RegionalWeatherEffects.reset();
        skyTintFade=0;lastSkyTheme=null;
        net.exmo.sixty_seconds.client.render.RegionalVolumeRenderer.reset();
        SixtySecBridgeClient.clearSpecialInventoryOverride();
        net.exmo.sixty_seconds.client.screen.SixtySecondsSearchZonesClient.setInSearchZone(false);
        for (ClientPlayConnectionEvents.Disconnect listener : ClientPlayConnectionEvents.DISCONNECT.invokers()) {
            listener.onPlayDisconnect(client.getConnection(), client);
        }
    }

    private static void onWorldRender(RenderLevelStageEvent event) {
        if(event.getStage()==RenderLevelStageEvent.Stage.AFTER_WEATHER) {
            net.exmo.sixty_seconds.client.render.RegionalFunnelRenderer.render(event);
        }
        if(event.getStage()==RenderLevelStageEvent.Stage.AFTER_LEVEL) {
            net.exmo.sixty_seconds.client.render.RegionalVolumeRenderer.render(event);
        }
        if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_SKY) {
            renderSkyTint(event);
            return;
        }
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) {
            return;
        }
        WorldRenderContext context = new WorldRenderContext.Simple(event.getCamera(), event.getPoseStack(),
                event.getLevelRenderer() != null ? Minecraft.getInstance().renderBuffers().bufferSource() : null);
        if (context.consumers() == null) {
            return;
        }
        TaskBlockOverlayRenderer.render(context);
        GunTracerRenderer.render(context);
        SixtySecondsDoorOverlay.render(context);
        for (WorldRenderEvents.AfterTranslucent listener : WorldRenderEvents.AFTER_TRANSLUCENT.invokers()) {
            listener.afterTranslucent(context);
        }
    }

    /** 天气激活时天空染色的淡入淡出系数 (0..1)。 */
    private static float skyTintFade = 0f;
    private static WeatherTheme lastSkyTheme = null;

    /**
     * 在天空阶段之后绘制一个全屏半透明色块为天空染色。地形在天空之后渲染且写入深度，
     * 会自然盖在染色之上，因此染色只出现在天空区域（地平线以上）。
     * 颜色取自当前天气主题色，强度由配置 skyTintStrength 与主题 skyA 共同决定，并带淡入淡出。
     */
    private static void renderSkyTint(RenderLevelStageEvent event) {
        if (!WeatherVisualConfig.SKY_TINT_ENABLED.get()) {
            return;
        }
        WeatherTheme theme = WeatherThemes.current();
        if (theme != null) {
            lastSkyTheme = theme;
        }
        float target = theme != null ? 1f : 0f;
        skyTintFade += (target - skyTintFade) * 0.06f; // 每帧缓动
        if (skyTintFade < 0.01f || lastSkyTheme == null) {
            return;
        }
        float strength = (float) WeatherVisualConfig.SKY_TINT_STRENGTH.get().doubleValue();
        float a = strength * lastSkyTheme.skyA * skyTintFade;
        if(ClientWeatherState.usingLocal()) a*=net.exmo.sixty_seconds.weather.OceanWeatherClient.strength();
        if(ClientWeatherState.usingRegional()) a*=WeatherVisualConfig.REGIONAL_ENABLED.get()?Math.min(1,net.exmo.sixty_seconds.weather.RegionalWeatherClient.strength()):0;
        if (a <= 0.001f) {
            return;
        }

        PoseStack pose = event.getPoseStack();
        pose.pushPose();
        // 沿用当前透视投影与相机变换：沿相机视线方向(-Z)平移一段距离后，画一个足够大的面片覆盖整个视野。
        // 天空阶段地形尚未绘制，关闭深度测试后该面片只染到天空区域，地形随后会盖在上面。
        // 沿用当前透视投影与相机变换：沿相机视线方向(-Z)平移一段距离后，画一个足够大的面片覆盖整个视野。
        // 天空阶段地形尚未绘制，关闭深度测试后该面片只染到天空区域，地形随后会盖在上面。
        float fovDeg = (float) Minecraft.getInstance().options.fov().get().intValue();
        float fov = (float) Math.toRadians(fovDeg);
        Window window = Minecraft.getInstance().getWindow();
        float aspect = window.getWidth() / (float) Math.max(1, window.getHeight());
        float distance = 100f;
        float margin = 1.5f; // 安全余量，覆盖动态 FOV / 超宽屏
        float h = margin * (float) (distance * Math.tan(fov / 2.0));
        float w = h * aspect;
        pose.translate(0f, 0f, -distance);

        RenderSystem.depthMask(false);
        RenderSystem.disableDepthTest();
        RenderSystem.disableCull();
        RenderSystem.enableBlend();
        RenderSystem.blendFuncSeparate(GlStateManager.SourceFactor.SRC_ALPHA,
                GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA,
                GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ZERO);

        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        BufferBuilder buf = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
        buf.addVertex(pose.last().pose(), -w, -h, 0f).setColor(lastSkyTheme.skyR, lastSkyTheme.skyG, lastSkyTheme.skyB, a);
        buf.addVertex(pose.last().pose(), -w,  h, 0f).setColor(lastSkyTheme.skyR, lastSkyTheme.skyG, lastSkyTheme.skyB, a);
        buf.addVertex(pose.last().pose(),  w,  h, 0f).setColor(lastSkyTheme.skyR, lastSkyTheme.skyG, lastSkyTheme.skyB, a);
        buf.addVertex(pose.last().pose(),  w, -h, 0f).setColor(lastSkyTheme.skyR, lastSkyTheme.skyG, lastSkyTheme.skyB, a);
        BufferUploader.drawWithShader(buf.build());

        RenderSystem.enableDepthTest();
        RenderSystem.depthMask(true);
        RenderSystem.enableCull();
        RenderSystem.disableBlend();
        pose.popPose();
    }

    private static void onTooltip(ItemTooltipEvent event) {
        List<Component> lines = event.getToolTip();
        ItemStack stack = event.getItemStack();
        for (ItemTooltipCallback callback : ItemTooltipCallback.EVENT.invokers()) {
            callback.getTooltip(stack, event.getContext(), event.getFlags(), lines);
        }
        SixtySecondsTooltips.wrapDescriptions(lines);
    }

    /**
     * 只呈现当前可用槽位（被 SixtySecondsInventoryLimit 屏障锁定的槽位不在界面上显示）。
     */
    private static void onScreenOpening(ScreenEvent.Opening event) {
        Screen screen = event.getScreen();
        if (!(screen instanceof InventoryScreen)) {
            return;
        }
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null || player.isCreative() || player.isSpectator()) {
            return;
        }
        // 受限背包：60s 模式会对锁定槽位塞入屏障占位方块。只要检测到占位即切换受限界面，
        // 不依赖客户端 mode 标记（避免 gameComponent 未及时刷新的边界情况导致仍显示原版物品栏）。
        boolean restricted = SixtySecBridgeClient.inSixtySecondsMode() || hasBarrierSlots(player.getInventory());
        if (!restricted) {
            return;
        }
        event.setNewScreen(new SixtySecondsInventoryScreen(player));
    }

    private static boolean hasBarrierSlots(net.minecraft.world.entity.player.Inventory inv) {
        for (ItemStack s : inv.items) {
            if (s.is(Items.BARRIER)) {
                return true;
            }
        }
        for (ItemStack s : inv.armor) {
            if (s.is(Items.BARRIER)) {
                return true;
            }
        }
        for (ItemStack s : inv.offhand) {
            if (s.is(Items.BARRIER)) {
                return true;
            }
        }
        return false;
    }

    private static void registerPayloadReceivers() {
        ClientPlayNetworking.registerGlobalReceiver(net.exmo.sixty_seconds.network.RoundTimeStopS2CPacket.TYPE,(payload,context)->context.client().execute(()->{
            var level=context.client().level;
            net.exmo.sixty_seconds.weather.RoundTimeStopClient.set(payload.paused());
            if(level!=null && payload.dimension().equals(level.dimension().location().toString())) {
                level.setGameTime(payload.gameTime());level.setDayTime(payload.dayTime());
            }
            if(payload.paused()) net.exmo.sixty_seconds.weather.RegionalWeatherVehicleMotion.clear();
        }));
        ClientPlayNetworking.registerGlobalReceiver(net.exmo.sixty_seconds.network.RegionalWeatherImpactS2CPacket.TYPE,(payload,context)->
                context.client().execute(()->net.exmo.sixty_seconds.client.weather.RegionalWeatherEffects.receive(payload)));
        ClientPlayNetworking.registerGlobalReceiver(net.exmo.sixty_seconds.network.RegionalWeatherS2CPacket.TYPE,(payload,context)->
                context.client().execute(()->net.exmo.sixty_seconds.weather.RegionalWeatherClient.set(payload)));
        ClientPlayNetworking.registerGlobalReceiver(net.exmo.sixty_seconds.network.RegionalWeatherPushS2CPacket.TYPE,(payload,context)->context.client().execute(()->{
            var player=context.client().player;if(player==null) return;var root=player.getRootVehicle();
            if(root==player || root.getId()!=payload.entity() || root.getControllingPassenger()!=player) return;
            var force=new net.minecraft.world.phys.Vec3(payload.x(),payload.y(),payload.z());
            if(root instanceof net.exmo.sixty_seconds.content.entity.SixtySecondsSeaVehicleEntity || root instanceof net.exmo.sixty_seconds.content.entity.SixtySecondsRvEntity)
                net.exmo.sixty_seconds.weather.RegionalWeatherVehicleMotion.push(root,force,payload.speed(),payload.ceiling(),payload.windDriven(),payload.ticks());
            else {
                var velocity=net.exmo.sixty_seconds.weather.RegionalWeatherRegion.accelerate(root.getDeltaMovement().multiply(payload.speed(),1,payload.speed()),force);
                if(velocity.y>0) velocity=new net.minecraft.world.phys.Vec3(velocity.x,Math.min(velocity.y,Math.max(0,payload.ceiling()-root.getY())),velocity.z);
                root.setDeltaMovement(velocity);
            }
            root.setYRot(root.getYRot()+payload.yaw());
        }));
        ClientPlayNetworking.registerGlobalReceiver(net.exmo.sixty_seconds.network.OceanWeatherS2CPacket.TYPE,(payload,context)->
                context.client().execute(()->net.exmo.sixty_seconds.weather.OceanWeatherClient.set(payload)));
        ClientPlayNetworking.registerGlobalReceiver(net.exmo.sixty_seconds.network.OceanEventPackets.Open.TYPE,(payload,context)->
                context.client().execute(()->context.client().setScreen(new net.exmo.sixty_seconds.client.screen.OceanEventScreen(payload))));
        ClientPlayNetworking.registerGlobalReceiver(OpenSixtySecondsDoorS2CPacket.ID, (payload, context) ->
                context.client().execute(() -> context.client().setScreen(new SixtySecondsDoorScreen(payload.purpose()))));
        ClientPlayNetworking.registerGlobalReceiver(OpenShelterDoorS2CPacket.ID, (payload, context) ->
                context.client().execute(() -> context.client().setScreen(new ShelterDoorScreen(payload))));
        ClientPlayNetworking.registerGlobalReceiver(OpenNpcDialogueS2CPacket.ID, (payload, context) ->
                context.client().execute(() -> context.client().setScreen(new NpcDialogueScreen(payload))));
        ClientPlayNetworking.registerGlobalReceiver(OpenNpcShopS2CPacket.ID, (payload, context) ->
                context.client().execute(() -> context.client().setScreen(new NpcShopScreen(payload))));
        ClientPlayNetworking.registerGlobalReceiver(OpenNpcShopEditS2CPacket.ID, (payload, context) ->
                context.client().execute(() -> context.client().setScreen(new NpcShopEditScreen(payload))));
        ClientPlayNetworking.registerGlobalReceiver(OpenLootTableEditS2CPacket.ID, (payload, context) ->
                context.client().execute(() -> context.client().setScreen(new LootTableEditScreen(payload.table()))));
        ClientPlayNetworking.registerGlobalReceiver(OpenRandomSupplyBoxConfigS2CPacket.ID, (payload, context) ->
                context.client().execute(() -> context.client().setScreen(
                        new RandomSupplyBoxConfigScreen(payload.pos(), payload.tier(),
                                payload.allCategories(), payload.enabledCategories()))));
        ClientPlayNetworking.registerGlobalReceiver(OpenWeightConfigS2CPacket.ID, (payload, context) ->
                context.client().execute(() -> {
                    WeightConfigClient.set(payload.config());
                    context.client().setScreen(new WeightConfigScreen(payload.config()));
                }));
        ClientPlayNetworking.registerGlobalReceiver(OpenAirdropEditS2CPacket.ID, (payload, context) ->
                context.client().execute(() -> context.client().setScreen(new AirdropLootEditScreen(payload.table()))));
        ClientPlayNetworking.registerGlobalReceiver(OpenVisitRequestS2CPacket.ID, (payload, context) ->
                context.client().execute(() -> context.client().setScreen(
                        new VisitRequestScreen(payload.teamIds(), payload.labels()))));
        ClientPlayNetworking.registerGlobalReceiver(OpenVisitPromptS2CPacket.ID, (payload, context) ->
                context.client().execute(() -> context.client().setScreen(
                        new VisitPromptScreen(payload.visitor(), payload.visitorName(), payload.requestType()))));
        ClientPlayNetworking.registerGlobalReceiver(OpenVisitChatS2CPacket.ID, (payload, context) ->
                context.client().execute(() -> context.client().setScreen(new VisitChatScreen(payload.partnerName()))));
        ClientPlayNetworking.registerGlobalReceiver(VisitChatMessageS2CPacket.ID, (payload, context) ->
                context.client().execute(() -> {
                    VisitChatScreen.record(payload.sender(), payload.text());
                    if (!(context.client().screen instanceof VisitChatScreen)
                            && !(context.client().screen instanceof TradeScreen)
                            && context.client().player != null) {
                        context.client().player.displayClientMessage(
                                Component.translatable("message.sixty_seconds.sixty_seconds.visit_chat_incoming"), true);
                    }
                }));
        ClientPlayNetworking.registerGlobalReceiver(OpenBreakInSelectS2CPacket.ID, (payload, context) ->
                context.client().execute(() -> context.client().setScreen(
                        new BreakInSelectScreen(payload.teamIds(), payload.labels(), payload.alarms()))));
        ClientPlayNetworking.registerGlobalReceiver(OpenVaultLockpickS2CPacket.ID, (payload, context) ->
                context.client().execute(() -> {
                    // 收到开保险库指令：弹出模组内撬锁小游戏，完成小游戏后才把完成包发回服务端开箱
                    net.minecraft.core.BlockPos pos = payload.vaultPos();
                    context.client().setScreen(new LockpickMinigameScreen(pos, () ->
                            ClientPlayNetworking.send(new VaultLockpickCompleteC2SPacket(pos))));
                }));
        ClientPlayNetworking.registerGlobalReceiver(OpenTradeS2CPacket.ID, (payload, context) ->
                context.client().execute(() -> context.client().setScreen(new TradeScreen(payload.partnerName()))));
        ClientPlayNetworking.registerGlobalReceiver(SupplySearchS2CPacket.ID, (payload, context) ->
                context.client().execute(() -> SixtySecondsSearchHud.onPacket(payload)));
        ClientPlayNetworking.registerGlobalReceiver(SleepBlackoutS2CPacket.ID, (payload, context) ->
                context.client().execute(() -> SixtySecondsSleepOverlay.start(payload.durationTicks())));
        ClientPlayNetworking.registerGlobalReceiver(SixtySecondsIntroPayload.ID, (payload, context) ->
                context.client().execute(() -> context.client().setScreen(new SixtySecondsIntroScreen())));
        ClientPlayNetworking.registerGlobalReceiver(SixtySecondsMapZoneS2CPacket.ID, (payload, context) ->
                context.client().execute(() -> {
                    if (payload.active()) {
                        SixtySecondsClientMapZone.setZone(payload.toAabb(), payload.hasHome() ? payload.home() : null,
                                payload.safeZone(), payload.shelterDoors());
                    } else {
                        SixtySecondsClientMapZone.clearZone();
                    }
                }));
        ClientPlayNetworking.registerGlobalReceiver(SixtySecondsCorpseMarkS2CPacket.ID, (payload, context) ->
                context.client().execute(() -> {
                    if (payload.add()) {
                        SixtySecondsClientMapZone.setCorpseMarker(payload.x() + 0.5, payload.z() + 0.5);
                    } else {
                        SixtySecondsClientMapZone.clearCorpseMarker();
                    }
                }));
        ClientPlayNetworking.registerGlobalReceiver(PlayerHealthS2CPacket.ID, (payload, context) ->
                context.client().execute(() -> PlayerHealthS2CPacket.CLIENT_HEALTH
                        .put(payload.playerId(), new int[]{payload.health(), payload.healthMax()})));
        ClientPlayNetworking.registerGlobalReceiver(SixtySecondsSeaChartS2CPacket.ID, (payload, context) ->
                context.client().execute(() -> SixtySecondsClientSeaChart.accept(payload)));
        ClientPlayNetworking.registerGlobalReceiver(SixtySecondsStarMapS2CPacket.ID, (payload, context) ->
                context.client().execute(() -> SixtySecondsClientStarMap.accept(payload)));
        ClientPlayNetworking.registerGlobalReceiver(SixtySecondsSeaChartReturnStartS2CPacket.ID, (payload, context) ->
                context.client().execute(() -> SeaChartReturnHud.onReturnStart(payload)));
        ClientPlayNetworking.registerGlobalReceiver(SixtySecondsSeaChartArrivalS2CPacket.ID, (payload, context) ->
                context.client().execute(() -> SeaChartReturnHud.onArrivalSync(payload)));
        ClientPlayNetworking.registerGlobalReceiver(SixtySecondsSeaChartReturnCancelS2CPacket.ID, (payload, context) ->
                context.client().execute(() -> SeaChartReturnHud.cancel()));
        ClientPlayNetworking.registerGlobalReceiver(SixtySecondsSeaChartSailStartS2CPacket.ID, (payload, context) ->
                context.client().execute(() -> SeaChartReturnHud.onSailStart(payload)));
        ClientPlayNetworking.registerGlobalReceiver(SixtySecondsSeaChartPositionsS2CPacket.ID, (payload, context) ->
                context.client().execute(() -> SeaChartReturnHud.onPositions(payload)));
        ClientPlayNetworking.registerGlobalReceiver(OpenPowerPanelS2CPacket.ID, (payload, context) ->
                context.client().execute(() -> context.client().setScreen(new PowerPanelScreen(payload.remainingTicks()))));
        ClientPlayNetworking.registerGlobalReceiver(OpenShelterPanelS2CPacket.ID, (payload, context) ->
                context.client().execute(() -> context.client().setScreen(new ShelterPanelScreen(payload))));
        ClientPlayNetworking.registerGlobalReceiver(OpenRvConsoleS2CPacket.ID, (payload, context) ->
                context.client().execute(() -> {
                    if (context.client().level != null
                            && context.client().level.getEntity(payload.entityId()) instanceof SixtySecondsRvEntity rv) {
                        context.client().setScreen(new SixtySecondsRvScreen(rv));
                    }
                }));
        ClientPlayNetworking.registerGlobalReceiver(OpenTeamLobbyS2CPacket.ID, (payload, context) ->
                context.client().execute(() -> {
                    if (payload.forceOpen()) {
                        context.client().setScreen(new TeamLobbyScreen(payload));
                    } else if (context.client().screen instanceof TeamLobbyScreen lobby) {
                        lobby.refresh(payload);
                    }
                }));
        ClientPlayNetworking.registerGlobalReceiver(OpenTechTreeS2CPacket.ID, (payload, context) ->
                context.client().execute(() -> {
                    if (context.client().screen instanceof TechTreeScreen tech) {
                        tech.refresh(payload);
                    } else if (payload.open()) {
                        context.client().setScreen(new TechTreeScreen(payload));
                    } else if (context.client().screen instanceof StationCraftScreen station) {
                        station.refreshTech(payload);
                    }
                }));
        ClientPlayNetworking.registerGlobalReceiver(OpenStationS2CPacket.ID, (payload, context) ->
                context.client().execute(() -> context.client().setScreen(new StationCraftScreen(payload))));
        ClientPlayNetworking.registerGlobalReceiver(SixtySecondsStationStockS2CPacket.ID, (payload, context) ->
                context.client().execute(() -> StationCraftScreen.updateHomeStock(payload.stock())));
        ClientPlayNetworking.registerGlobalReceiver(OpenDismantleS2CPacket.ID, (payload, context) ->
                context.client().execute(() -> context.client().setScreen(new DismantleScreen(payload))));
        ClientPlayNetworking.registerGlobalReceiver(GunTracerS2CPacket.ID, (payload, context) ->
                context.client().execute(() -> GunTracerRenderer.onPacket(payload)));
        // 主题化天气同步：接收逻辑在客户端（写 ClientWeatherState 槽位），payload 只保留编解码
        ClientPlayNetworking.registerGlobalReceiver(WeatherS2CPacket.TYPE, (payload, context) ->
                context.client().execute(() -> {
                    if (payload.forced()) {
                        ClientWeatherState.setPreview(payload.weatherId());
                    } else {
                        ClientWeatherState.setEvent(payload.weatherId());
                    }
                }));
    }
}
