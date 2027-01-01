package net.exmo.sixty_seconds.client.render;

import net.exmo.sixty_seconds.SixtySeconds;
import net.exmo.sixty_seconds.entity.*;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.entity.*;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import java.util.EnumMap;

public final class OceanEventVesselRenderer extends EntityRenderer<OceanEventVesselEntity> {
    private final EnumMap<OceanSceneKind,OceanEventSceneModel> models=new EnumMap<>(OceanSceneKind.class);
    private final EnumMap<OceanSceneKind,ResourceLocation> textures=new EnumMap<>(OceanSceneKind.class);
    public OceanEventVesselRenderer(EntityRendererProvider.Context ctx) {
        super(ctx);shadowRadius=1;
        for(var kind:OceanSceneKind.values()) {
            models.put(kind,new OceanEventSceneModel(OceanEventSceneModel.create(kind).bakeRoot(),kind.ship));
            textures.put(kind,SixtySeconds.id("textures/entity/ocean_event_"+kind.key()+".png"));
        }
    }
    @Override public ResourceLocation getTextureLocation(OceanEventVesselEntity e) {
        return textures.get(e.sceneKind());
    }
    @Override public void render(OceanEventVesselEntity e,float yaw,float partial,PoseStack pose,MultiBufferSource buffers,int light) {
        pose.pushPose();pose.mulPose(Axis.YP.rotationDegrees(180-yaw));
        float scale=e.sceneKind().ship?2:1;pose.scale(-scale,-scale,scale);pose.translate(0,-1.5,0);
        var model=models.get(e.sceneKind());
        boolean near=e.distanceToSqr(net.minecraft.client.Minecraft.getInstance().gameRenderer.getMainCamera().getPosition())<48*48;
        model.detail(near);
        model.animate(e.sceneKind(),near?e.tickCount+partial:0);
        model.objectives(e);
        model.renderToBuffer(pose,buffers.getBuffer(model.renderType(getTextureLocation(e))),light,OverlayTexture.NO_OVERLAY,-1);
        pose.popPose();super.render(e,yaw,partial,pose,buffers,light);
    }
}
