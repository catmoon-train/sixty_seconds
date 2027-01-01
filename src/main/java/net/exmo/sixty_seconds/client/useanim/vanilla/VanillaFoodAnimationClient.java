package net.exmo.sixty_seconds.client.useanim.vanilla;

import com.mojang.blaze3d.vertex.PoseStack;
import net.exmo.sixty_seconds.SixtySeconds;
import net.exmo.sixty_seconds.client.useanim.HandMesh;
import net.exmo.sixty_seconds.client.useanim.ImmediateUseAnimCanvas;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.PlayerModelPart;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderHandEvent;
import org.joml.Matrix4f;

import java.util.HashMap;
import java.util.Map;

/**
 * 原版食物/杯饮的第一人称动画接入：接管使用中的手部渲染，播放动作表配套音效。
 */
@EventBusSubscriber(modid = SixtySeconds.MOD_ID, value = Dist.CLIENT)
public final class VanillaFoodAnimationClient {

    private static final Map<Integer, HandMesh> HAND_CACHE = new HashMap<>();

    private static SoundInstance activeSound;
    private static LocalPlayer soundPlayer;
    private static VanillaFoodSpec soundSpec;
    private static InteractionHand soundHand;
    private static int lastUsedTicks = -1;

    private VanillaFoodAnimationClient() {
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onRenderHand(RenderHandEvent event) {
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer player = minecraft.player;
        if (player == null || !player.isAlive() || player.isInvisible()) {
            return;
        }
        if (!minecraft.options.getCameraType().isFirstPerson() || !player.isUsingItem()) {
            return;
        }
        ItemStack using = player.getUseItem();
        VanillaFoodSpec spec = VanillaFoodCatalog.find(using);
        if (spec == null || player.getUsedItemHand() != event.getHand()) {
            return;
        }
        event.setCanceled(true);

        int duration = Math.max(1, using.getUseDuration(player));
        double progress = Math.min(1.0, Math.max(0.0, (player.getTicksUsingItem() + event.getPartialTick()) / duration));
        double animSeconds = progress * Math.max(0.2, spec.seconds());
        int side = event.getHand() == InteractionHand.MAIN_HAND == (player.getMainArm() == HumanoidArm.RIGHT) ? 1 : -1;
        ResourceLocation itemId = ResourceLocation.parse(spec.itemId());
        ResourceLocation itemTexture = ResourceLocation.fromNamespaceAndPath(
                itemId.getNamespace(), "textures/item/" + itemId.getPath() + ".png");

        PoseStack poseStack = event.getPoseStack();
        poseStack.pushPose();
        try {
            poseStack.scale(0.14F, 0.14F, 0.1F);
            Matrix4f matrix = new Matrix4f(poseStack.last().pose());
            ImmediateUseAnimCanvas canvas = new ImmediateUseAnimCanvas(
                    event.getMultiBufferSource(),
                    matrix,
                    event.getPackedLight(),
                    player.getSkin().texture(),
                    itemTexture
            );
            VanillaFoodAnimation animation = new VanillaFoodAnimation(spec, canvas, handFor(player));
            animation.heldSide = side;
            animation.render(animSeconds);
        } finally {
            poseStack.popPose();
        }
    }

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer player = minecraft.player;
        boolean active = player != null
                && !minecraft.isPaused()
                && player.isAlive()
                && !player.isSpectator()
                && player.isUsingItem();
        VanillaFoodSpec spec = active ? VanillaFoodCatalog.find(player.getUseItem()) : null;
        int usedTicks = spec == null ? -1 : player.getTicksUsingItem();
        InteractionHand hand = spec == null ? null : player.getUsedItemHand();
        if (player != soundPlayer || spec != soundSpec || hand != soundHand || usedTicks < lastUsedTicks) {
            stopSound(minecraft);
            if (spec != null && player != null) {
                startSound(minecraft, spec);
            }
        }
        soundPlayer = player;
        soundSpec = spec;
        soundHand = hand;
        lastUsedTicks = usedTicks;
    }

    private static void startSound(Minecraft minecraft, VanillaFoodSpec spec) {
        float pitch = Math.max(0.5F, Math.min(2.0F, spec.frames() / (3.0F * Math.max(1, spec.ticks()))));
        ResourceLocation soundId = ResourceLocation.fromNamespaceAndPath(SixtySeconds.MOD_ID, spec.sound());
        activeSound = new SimpleSoundInstance(
                soundId,
                SoundSource.PLAYERS,
                0.94F,
                pitch,
                SoundInstance.createUnseededRandom(),
                false,
                0,
                SoundInstance.Attenuation.NONE,
                0.0,
                0.0,
                0.0,
                true
        );
        minecraft.getSoundManager().play(activeSound);
    }

    private static void stopSound(Minecraft minecraft) {
        if (activeSound != null) {
            minecraft.getSoundManager().stop(activeSound);
            activeSound = null;
        }
    }

    private static HandMesh handFor(LocalPlayer player) {
        boolean slim = player.getSkin().model() == PlayerSkin.Model.SLIM;
        boolean leftSleeve = player.isModelPartShown(PlayerModelPart.LEFT_SLEEVE);
        boolean rightSleeve = player.isModelPartShown(PlayerModelPart.RIGHT_SLEEVE);
        int key = (slim ? 4 : 0) + (leftSleeve ? 2 : 0) + (rightSleeve ? 1 : 0);
        return HAND_CACHE.computeIfAbsent(key, ignored -> HandMesh.skin(slim, leftSleeve, rightSleeve));
    }
}
