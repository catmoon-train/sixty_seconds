package net.exmo.sixty_seconds.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import net.exmo.sixty_seconds.content.entity.SixtySecondsRvEntity;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.resources.ResourceLocation;
import net.exmo.sixty_seconds.SixtySeconds;

/** 房车渲染器：自研盒子模型，整体放大到载具尺寸。 */
public class SixtySecondsRvRenderer
        extends LivingEntityRenderer<SixtySecondsRvEntity, SixtySecondsRvModel> {

    private static final ResourceLocation TEXTURE =
            SixtySeconds.id("textures/entity/sixty_seconds_rv.png");
    private static final ResourceLocation BOAT_TEXTURE =
            SixtySeconds.id("textures/entity/sixty_seconds_rescue_boat.png");
    private static final float MODEL_SCALE = 3.2F;

    public SixtySecondsRvRenderer(EntityRendererProvider.Context context) {
        this(context, false);
    }

    public SixtySecondsRvRenderer(EntityRendererProvider.Context context, boolean boat) {
        super(context, new SixtySecondsRvModel((boat ? SixtySecondsRvModel.createRescueBoat()
                : SixtySecondsRvModel.createRv()).bakeRoot()), 3.0F);
    }

    @Override
    protected void scale(SixtySecondsRvEntity entity, PoseStack poseStack, float partialTick) {
        poseStack.scale(MODEL_SCALE, MODEL_SCALE, MODEL_SCALE);
    }

    @Override
    public ResourceLocation getTextureLocation(SixtySecondsRvEntity entity) {
        return entity.isRescueBoat() ? BOAT_TEXTURE : TEXTURE;
    }

    @Override
    protected boolean shouldShowName(SixtySecondsRvEntity entity) {
        return false;
    }
}
