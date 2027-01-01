package net.exmo.sixty_seconds.client.render;

import net.exmo.sixty_seconds.entity.SixtySecondsNpcEntity;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.HumanoidMobRenderer;
import net.minecraft.resources.ResourceLocation;

/** 五类 NPC 使用自有分件服装、稳定外观和真实手持物渲染。 */
public class SixtySecondsNpcRenderer extends HumanoidMobRenderer<SixtySecondsNpcEntity,
        SixtySecondsNpcModel> {

    public SixtySecondsNpcRenderer(EntityRendererProvider.Context context) {
        super(context, new SixtySecondsNpcModel(SixtySecondsNpcModel.createLayer().bakeRoot()), 0.5F);
        addLayer(new net.minecraft.client.renderer.entity.layers.ItemInHandLayer<>(this, context.getItemInHandRenderer()));
    }

    @Override
    public ResourceLocation getTextureLocation(SixtySecondsNpcEntity entity) {
        return entity.textureLocation();
    }
}
