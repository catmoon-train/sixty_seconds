package net.exmo.sixty_seconds.client.useanim.vanilla;

import net.exmo.sixty_seconds.client.useanim.ActionRenderer;
import net.exmo.sixty_seconds.client.useanim.AnimFrame;
import net.exmo.sixty_seconds.client.useanim.AnimPoint;
import net.exmo.sixty_seconds.client.useanim.ArmRig;
import net.exmo.sixty_seconds.client.useanim.HandMesh;
import net.exmo.sixty_seconds.client.useanim.UseAnimCanvas;

import java.util.List;

/**
 * 原版食物/杯饮的第一人称程序化动画：按动作表的各口时间点抬手、送到嘴边并逐口缩小/切换体素切片。
 * 有体素模型的物品使用参考实现的模型数据，其余物品使用带物品图标贴图的 3D 厚片模型。
 */
public final class VanillaFoodAnimation extends ActionRenderer {

    private static final int TEXTURE_TINT = 16777215;

    private final VanillaFoodSpec spec;
    private final VoxelFoodModel model;
    private final boolean twoHanded;

    public VanillaFoodAnimation(VanillaFoodSpec spec, UseAnimCanvas canvas, HandMesh hand) {
        super(canvas, hand);
        this.spec = spec;
        this.model = VoxelFoodModel.get(spec);
        this.twoHanded = spec.group() == 11 || spec.group() == 12 || spec.group() == 13
                || spec.group() == 14 || spec.group() == 16 || spec.group() == 17;
    }

    @Override
    public void render(double seconds) {
        double total = Math.max(0.2, spec.seconds());
        double pulse = 0.0;
        int eaten = 0;
        for (double bite : spec.bites()) {
            pulse = Math.max(pulse, ramp(seconds, bite - 0.42, bite - 0.12) - ramp(seconds, bite + 0.06, bite + 0.36));
            if (seconds >= bite + 0.05) {
                eaten++;
            }
        }
        double start = ramp(seconds, 0.0, 0.24);
        double end = ramp(seconds, total - 0.30, total);
        double lift = (1.0 - end) * (0.28 + 0.72 * Math.max(start, pulse));
        double shrink = model != null && model.isSliced() ? 1.0 : Math.max(0.42, 1.0 - 0.16 * eaten);

        ArmRig.Arm arm = ArmRig.bend(
                heldSide,
                58.0 + 22.0 * lift,
                2.18 - 0.36 * lift,
                0.42 - 0.12 * lift,
                -0.08 - 0.10 * lift,
                -8.0 + 8.0 * lift
        );
        AnimFrame frame = new AnimFrame(arm.innerEdge(hand), X, Y, Z)
                .rotate(12.0 + 40.0 * lift, heldSide * (10.0 + 10.0 * lift), heldSide * (4.0 - 6.0 * lift))
                .translate(heldSide * -0.28, 0.18 + 0.16 * lift, 0.08 + 0.12 * lift);

        if (model != null) {
            drawVoxel(frame, eaten, shrink);
        } else {
            drawTexturedSlab(frame, shrink);
        }

        ArmRig.draw(this, arm);
        if (twoHanded) {
            ArmRig.support(
                    this,
                    -heldSide,
                    frame.point(heldSide * 0.32, -0.16, 0.08),
                    0.62 + 0.18 * lift,
                    6.0 - 6.0 * lift,
                    0.92
            );
        }
    }

    private void drawVoxel(AnimFrame frame, int eaten, double shrink) {
        List<VoxelFoodModel.Quad> quads = model.state(eaten);
        for (VoxelFoodModel.Quad quad : quads) {
            int axis = Math.floorMod(quad.axis(), 3);
            int next = (axis + 1) % 3;
            int next2 = (axis + 2) % 3;
            double[][] corners = new double[4][3];
            setCorner(corners[0], axis, next, next2, quad.plane(), quad.a(), quad.b());
            setCorner(corners[1], axis, next, next2, quad.plane(), quad.a() + quad.w(), quad.b());
            setCorner(corners[2], axis, next, next2, quad.plane(), quad.a() + quad.w(), quad.b() + quad.h());
            setCorner(corners[3], axis, next, next2, quad.plane(), quad.a(), quad.b() + quad.h());
            AnimPoint p0 = model.transform(frame, corners[0][0], corners[0][1], corners[0][2], shrink);
            AnimPoint p1 = model.transform(frame, corners[1][0], corners[1][1], corners[1][2], shrink);
            AnimPoint p2 = model.transform(frame, corners[2][0], corners[2][1], corners[2][2], shrink);
            AnimPoint p3 = model.transform(frame, corners[3][0], corners[3][1], corners[3][2], shrink);
            if (quad.side() == 1) {
                face(p0, p1, p2, p3, quad.color());
            } else {
                face(p0, p3, p2, p1, quad.color());
            }
        }
    }

    private static void setCorner(double[] target, int axis, int next, int next2, double plane, double a, double b) {
        target[axis] = plane;
        target[next] = a;
        target[next2] = b;
    }

    private void drawTexturedSlab(AnimFrame frame, double shrink) {
        double width = spec.width() * shrink;
        double height = spec.height() * shrink;
        double depth = spec.depth();
        int sideColor = shade(spec.averageColor(), 0.92);
        box(frame, 0.0, 0.0, 0.0, width, height, depth * 0.45, sideColor);

        double halfW = width * 0.5;
        double halfH = height * 0.5;
        double z = depth * 0.5 + 0.006;
        AnimPoint frontBottomLeft = frame.point(-halfW, -halfH, z);
        AnimPoint frontBottomRight = frame.point(halfW, -halfH, z);
        AnimPoint frontTopRight = frame.point(halfW, halfH, z);
        AnimPoint frontTopLeft = frame.point(-halfW, halfH, z);
        canvas.itemTexturedFace(frontBottomLeft, frontBottomRight, frontTopRight, frontTopLeft,
                TEXTURE_TINT, 0.0F, 1.0F, 1.0F, -1.0F);

        AnimPoint backBottomLeft = frame.point(halfW, -halfH, -z);
        AnimPoint backBottomRight = frame.point(-halfW, -halfH, -z);
        AnimPoint backTopRight = frame.point(-halfW, halfH, -z);
        AnimPoint backTopLeft = frame.point(halfW, halfH, -z);
        canvas.itemTexturedFace(backBottomLeft, backBottomRight, backTopRight, backTopLeft,
                TEXTURE_TINT, 0.0F, 1.0F, 1.0F, -1.0F);
    }
}
