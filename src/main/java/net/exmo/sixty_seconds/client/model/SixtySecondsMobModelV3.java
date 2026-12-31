package net.exmo.sixty_seconds.client.model;

import net.exmo.sixty_seconds.entity.SixtySecondsMonsterEntity;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.builders.LayerDefinition;

public final class SixtySecondsMobModelV3 extends WastelandModel<SixtySecondsMonsterEntity> {
    public SixtySecondsMobModelV3(ModelPart root) { super(root, false); }
    public static LayerDefinition createLayer() { return layer(false); }

    @Override public void setupAnim(SixtySecondsMonsterEntity entity, float stride, float amount,
                                    float age, float yaw, float pitch) {
        int index = entity.getVariant().id;
        boolean hover = switch (entity.getVariant()) {
            case RAVENOR, WAILER -> true;
            default -> false;
        };
        pose(index, stride, amount, age, yaw, pitch, hover);
    }
}
