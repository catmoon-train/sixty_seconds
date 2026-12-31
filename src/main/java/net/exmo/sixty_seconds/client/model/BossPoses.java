package net.exmo.sixty_seconds.client.model;

import net.exmo.sixty_seconds.entity.BossMove;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.util.Mth;

/** Small additive poses applied after each model's ordinary animation. */
public final class BossPoses {
    private BossPoses() {}
    public static float tension(boolean windingUp, float progress) {
        float p = Mth.clamp(progress, 0, 1);
        return windingUp ? p * p * (3 - 2 * p) : -(1 - p) * .45F;
    }
    public static void aquatic(ModelPart root, BossMove.Kind kind, boolean windingUp, float progress) {
        float tension = tension(windingUp, progress);
        root.xRot += tension * (kind == BossMove.Kind.CHARGE ? -.20F : -.10F);
        root.zRot += tension * (kind == BossMove.Kind.SLAM ? .07F : 0);
    }
}
