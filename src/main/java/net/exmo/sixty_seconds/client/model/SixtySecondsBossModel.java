package net.exmo.sixty_seconds.client.model;

import net.exmo.sixty_seconds.entity.SixtySecondsBossEntity;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.builders.LayerDefinition;

public final class SixtySecondsBossModel extends WastelandModel<SixtySecondsBossEntity> {
    private static final int APEX = SixtySecondsBossEntity.BossVariant.values().length;
    public SixtySecondsBossModel(ModelPart root) { super(root, true); }
    public static LayerDefinition createLayer() { return layer(true); }

    @Override public void setupAnim(SixtySecondsBossEntity entity, float stride, float amount,
                                    float age, float yaw, float pitch) {
        var variant = entity.getBossVariant();
        boolean hover = entity.isApex() || switch (variant) {
            case VOIDWEAVER, SPECTER, STORMHERALD -> true;
            default -> false;
        };
        int index = entity.isApex() ? APEX : variant.id;
        pose(index, stride, amount, age, yaw, pitch, hover);
        var combat = entity.bossCombat();
        if (combat.move() != null) applyCombatPose(combat.move().kind, combat.windingUp(), combat.progress());
    }
}
