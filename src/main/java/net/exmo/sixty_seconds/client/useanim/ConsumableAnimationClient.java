package net.exmo.sixty_seconds.client.useanim;

import net.exmo.sixty_seconds.SixtySeconds;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.PlayerModelPart;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderHandEvent;
import org.joml.Matrix4f;

/** No client timers or effects: cancellation, pause and completion follow the real use state. */
@EventBusSubscriber(modid = SixtySeconds.MOD_ID, value = Dist.CLIENT)
public final class ConsumableAnimationClient {
    private static final HandMesh[] HANDS = new HandMesh[8];
    private ConsumableAnimationClient() {}

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void render(RenderHandEvent event) {
        var mc = Minecraft.getInstance();
        var player = mc.player;
        if (player == null || !player.isAlive() || player.isInvisible() || player.isSpectator()
                || !mc.options.getCameraType().isFirstPerson() || !player.isUsingItem()) return;
        var stack = player.getUseItem();
        var spec = ConsumableCatalog.find(stack);
        if (spec == null) return;
        var artwork = ConsumableArtwork.of(spec);
        // Both arms are supplied by this renderer. Suppress the vanilla offhand to avoid a third arm.
        event.setCanceled(true);
        if (event.getHand() != player.getUsedItemHand()) return;
        int ticks = Math.max(1, stack.getUseDuration(player));
        double seconds = Math.min(ticks, player.getTicksUsingItem() + (mc.isPaused() ? 0 : event.getPartialTick())) / 20.0;
        int side = (event.getHand() == InteractionHand.MAIN_HAND) == (player.getMainArm() == HumanoidArm.RIGHT) ? 1 : -1;
        boolean slim = player.getSkin().model() == PlayerSkin.Model.SLIM;
        boolean left = player.isModelPartShown(PlayerModelPart.LEFT_SLEEVE);
        boolean right = player.isModelPartShown(PlayerModelPart.RIGHT_SLEEVE);
        int key = (slim ? 4 : 0) | (left ? 2 : 0) | (right ? 1 : 0);
        if (HANDS[key] == null) HANDS[key] = HandMesh.skin(slim, left, right);
        var poses = event.getPoseStack();
        poses.pushPose();
        try {
            poses.scale(.14F, .14F, .1F);
            var canvas = new ImmediateUseAnimCanvas(event.getMultiBufferSource(), new Matrix4f(poses.last().pose()),
                    event.getPackedLight(), player.getSkin().texture(), artwork.texture);
            var animation = new ConsumableAnimation(spec, canvas, HANDS[key], ticks / 20.0);
            animation.heldSide = side;
            canvas.beginItemLayer();
            animation.render(seconds);
            canvas.finishItemLayer();
        } finally {
            poses.popPose();
        }
    }
}
