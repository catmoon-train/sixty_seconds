package net.exmo.sixty_seconds.client.useanim.vanilla;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.exmo.sixty_seconds.SixtySeconds;
import net.exmo.sixty_seconds.client.useanim.AnimPoint;
import net.exmo.sixty_seconds.client.useanim.HandMesh;
import net.exmo.sixty_seconds.client.useanim.UseAnimCanvas;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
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
 * 原版药水/蜂蜜瓶的第一人称动画接入：接管 RenderHandEvent，
 * 根据原版使用进度绘制程序化手臂与瓶身，并同步播放对应饮用音效。
 */
@EventBusSubscriber(modid = SixtySeconds.MOD_ID, value = Dist.CLIENT)
public final class VanillaDrinkAnimationClient {

    private static final ResourceLocation WHITE_TEXTURE =
            ResourceLocation.fromNamespaceAndPath(SixtySeconds.MOD_ID, "textures/item/vanilla_drink/white.png");
    private static final Map<Integer, HandMesh> HAND_CACHE = new HashMap<>();

    private static SoundInstance activeSound;
    private static LocalPlayer soundPlayer;
    private static VanillaBottleSpec soundSpec;
    private static InteractionHand soundHand;
    private static int lastUsedTicks = -1;

    private VanillaDrinkAnimationClient() {
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onRenderHand(RenderHandEvent event) {
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer player = minecraft.player;
        if (player == null || !player.isAlive() || player.isInvisible()) {
            return;
        }
        if (!minecraft.options.getCameraType().isFirstPerson()) {
            return;
        }
        if (!player.isUsingItem()) {
            return;
        }
        ItemStack using = player.getUseItem();
        VanillaBottleSpec spec = VanillaBottleSpec.find(using);
        if (spec == null || player.getUsedItemHand() != event.getHand()) {
            return;
        }
        event.setCanceled(true);

        int duration = Math.max(1, using.getUseDuration(player));
        double progress = Math.min(1.0, Math.max(0.0, (player.getTicksUsingItem() + event.getPartialTick()) / duration));
        double seconds = 2.0 * progress;
        int side = event.getHand() == InteractionHand.MAIN_HAND == (player.getMainArm() == HumanoidArm.RIGHT) ? 1 : -1;

        PoseStack poseStack = event.getPoseStack();
        poseStack.pushPose();
        try {
            poseStack.scale(0.14F, 0.14F, 0.1F);
            Matrix4f matrix = new Matrix4f(poseStack.last().pose());
            BufferCanvas canvas = new BufferCanvas(
                    event.getMultiBufferSource(),
                    matrix,
                    event.getPackedLight(),
                    player.getSkin().texture()
            );
            VanillaBottleAnimation animation = new VanillaBottleAnimation(spec, canvas, handFor(player));
            animation.heldSide = side;
            animation.render(seconds);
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
        VanillaBottleSpec spec = active ? VanillaBottleSpec.find(player.getUseItem()) : null;
        int usedTicks = spec == null ? -1 : player.getTicksUsingItem();
        InteractionHand hand = spec == null ? null : player.getUsedItemHand();
        if (player != soundPlayer || spec != soundSpec || hand != soundHand || usedTicks < lastUsedTicks) {
            stopSound(minecraft);
            if (spec != null && player != null) {
                startSound(minecraft, player, spec);
            }
        }
        soundPlayer = player;
        soundSpec = spec;
        soundHand = hand;
        lastUsedTicks = usedTicks;
    }

    private static void startSound(Minecraft minecraft, LocalPlayer player, VanillaBottleSpec spec) {
        ItemStack using = player.getUseItem();
        int duration = Math.max(1, using.getUseDuration(player));
        float pitch = Math.max(0.5F, Math.min(2.0F, spec.animationFrames() / (3.0F * duration)));
        ResourceLocation soundId = ResourceLocation.fromNamespaceAndPath(SixtySeconds.MOD_ID, spec.loopSound());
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
        boolean slim = player.getSkin().model() == net.minecraft.client.resources.PlayerSkin.Model.SLIM;
        boolean leftSleeve = player.isModelPartShown(PlayerModelPart.LEFT_SLEEVE);
        boolean rightSleeve = player.isModelPartShown(PlayerModelPart.RIGHT_SLEEVE);
        int key = (slim ? 4 : 0) + (leftSleeve ? 2 : 0) + (rightSleeve ? 1 : 0);
        return HAND_CACHE.computeIfAbsent(key, ignored -> HandMesh.skin(slim, leftSleeve, rightSleeve));
    }

    /** 将动画面片写入实体渲染缓冲：0=纯色盒体，1=皮肤贴图，2=半透明。 */
    private static final class BufferCanvas implements UseAnimCanvas {

        private final MultiBufferSource buffers;
        private final Matrix4f matrix;
        private final int packedLight;
        private final ResourceLocation skinTexture;
        private VertexConsumer currentBuffer;
        private int currentMaterial = -1;

        private BufferCanvas(MultiBufferSource buffers, Matrix4f matrix, int packedLight, ResourceLocation skinTexture) {
            this.buffers = buffers;
            this.matrix = matrix;
            this.packedLight = packedLight;
            this.skinTexture = skinTexture;
        }

        private VertexConsumer buffer(int material) {
            if (currentMaterial != material) {
                currentMaterial = material;
                RenderType type = switch (material) {
                    case 1 -> RenderType.entityTranslucent(skinTexture);
                    case 2 -> RenderType.entityTranslucent(WHITE_TEXTURE);
                    default -> RenderType.entitySolid(WHITE_TEXTURE);
                };
                currentBuffer = buffers.getBuffer(type);
            }
            return currentBuffer;
        }

        private void vertex(VertexConsumer buffer, AnimPoint point, int color, float u, float v) {
            buffer.addVertex(matrix, (float) point.x(), (float) point.y(), (float) point.z())
                    .setColor(color >> 16 & 0xFF, color >> 8 & 0xFF, color & 0xFF, 255)
                    .setUv(u, v)
                    .setOverlay(OverlayTexture.NO_OVERLAY)
                    .setLight(currentMaterial == 2 ? 15728880 : packedLight)
                    .setNormal(0.0F, 1.0F, 0.0F);
        }

        @Override
        public void face(AnimPoint a, AnimPoint b, AnimPoint c, AnimPoint d, int color) {
            VertexConsumer buffer = buffer(0);
            vertex(buffer, a, color, 0.5F, 0.5F);
            vertex(buffer, b, color, 0.5F, 0.5F);
            vertex(buffer, c, color, 0.5F, 0.5F);
            vertex(buffer, d, color, 0.5F, 0.5F);
        }

        @Override
        public void texturedFace(AnimPoint a, AnimPoint b, AnimPoint c, AnimPoint d, int color, float u, float v, float w, float h) {
            VertexConsumer buffer = buffer(1);
            vertex(buffer, a, color, u, v);
            vertex(buffer, b, color, u + w, v);
            vertex(buffer, c, color, u + w, v + h);
            vertex(buffer, d, color, u, v + h);
        }
    }
}
