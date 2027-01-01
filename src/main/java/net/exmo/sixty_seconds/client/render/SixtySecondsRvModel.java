package net.exmo.sixty_seconds.client.render;

import net.exmo.sixty_seconds.content.entity.SixtySecondsRvEntity;
import net.exmo.sixty_seconds.content.entity.SixtySecondsRvPart;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.builders.LayerDefinition;

/** 分件式房车及救援艇；512×512 材质图集由 tools/vehicle_art.py 绘制。 */
public class SixtySecondsRvModel extends EntityModel<SixtySecondsRvEntity> {
    private final ModelPart root;
    private final ModelPart[] wheels;
    private final RescueBoatHull hull;
    private static final String[] WHEELS = {"wheel_fl","wheel_fr","wheel_r1l","wheel_r1r","wheel_r2l","wheel_r2r"};

    public SixtySecondsRvModel(ModelPart root) {
        this.root = root;
        hull = root.hasChild("propeller_l") ? new RescueBoatHull() : null;
        wheels = java.util.Arrays.stream(WHEELS).map(root::getChild).toArray(ModelPart[]::new);
    }

    public static LayerDefinition createRv() { return VehicleModelGeometry.create(false); }
    public static LayerDefinition createRescueBoat() { return VehicleModelGeometry.create(true); }

    @Override
    public void setupAnim(SixtySecondsRvEntity entity, float limbSwing, float limbSwingAmount,
            float ageInTicks, float netHeadYaw, float headPitch) {
        for (ModelPart wheel : wheels) {
            wheel.visible = !entity.isRescueBoat() || entity.hasPart(SixtySecondsRvPart.LAND_DRIVE);
            wheel.xRot = entity.wheelRotation;
        }
        wheels[0].yRot = wheels[1].yRot = entity.steering() * 0.5F;
        if (root.hasChild("propeller_l")) {
            root.getChild("propeller_l").zRot = ageInTicks * entity.throttle() * 1.8F;
            root.getChild("propeller_r").zRot = -ageInTicks * entity.throttle() * 1.8F;
        }
    }

    @Override
    public void renderToBuffer(com.mojang.blaze3d.vertex.PoseStack stack,
            com.mojang.blaze3d.vertex.VertexConsumer buffer, int light, int overlay, int color) {
        root.render(stack, buffer, light, overlay, color);
        if (hull != null) hull.render(stack, buffer, light, overlay, color);
    }
}
