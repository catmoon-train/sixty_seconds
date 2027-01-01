package net.exmo.sixty_seconds.client.useanim;

/**
 * 第一人称手臂骨骼解算：根据目标握点与法向角度反推肘部/手掌坐标系，并负责画出手臂。
 */
public final class ArmRig {

    public static final double ARM_LENGTH = 6.36;
    private static final double REACH_RADIUS = 40.449600000000004;

    private ArmRig() {
    }

    public record Arm(AnimPoint elbow, AnimPoint palm, AnimFrame frame, int side) {
        public AnimPoint innerEdge(HandMesh hand) {
            return frame.point(-side * ArmRig.palmWidth(hand), 0.0, 0.0);
        }
    }

    public static double palmWidth(HandMesh hand) {
        return hand.armWidth() == 0 ? 0.49 : hand.armWidth() * hand.scale() * 0.5;
    }

    /** 让整条手臂指向目标点，roll 控制绕手臂轴的翻转角。 */
    public static Arm aim(AnimPoint joint, AnimPoint grip, int side, double roll) {
        AnimPoint direction = joint.subtract(grip).normalized();
        AnimPoint axisI = ActionRenderer.X.subtract(direction.scale(direction.x())).normalized();
        AnimFrame frame = new AnimFrame(grip, axisI, direction, axisI.cross(direction)).rotate(0.0, side * roll, 0.0);
        return new Arm(frame.point(0.0, ARM_LENGTH, 0.0), grip, frame, side);
    }

    /**
     * 给定抬臂角度与伸展量，沿固定半径圆弧求解握点。
     */
    public static Arm bend(int side, double angleDegrees, double reach, double yOffset, double zOffset, double roll) {
        double dx = 4.13 - reach;
        double arc = Math.sqrt(Math.max(0.0, REACH_RADIUS - dx * dx));
        double angle = Math.toRadians(angleDegrees);
        AnimPoint joint = new AnimPoint(side * 4.13, -7.55 + yOffset, -5.69 + zOffset);
        AnimPoint grip = joint.add(new AnimPoint(-side * dx, arc * Math.sin(angle), -arc * Math.cos(angle)));
        return aim(joint, grip, side, roll);
    }

    public static void draw(ActionRenderer renderer, Arm arm) {
        AnimFrame frame = arm.frame();
        renderer.canvas.handPosition(arm.side(), arm.palm(), arm.elbow());
        renderer.hand.draw(renderer.canvas, arm.side() < 0, frame, frame);
    }

    /** 另一只手扶住物体：沿手臂方向迭代估算握点，strength=1 时完全收回。 */
    public static void support(ActionRenderer renderer, int side, AnimPoint target, double strength, double roll, double gripScale) {
        double t = Math.min(1.0, Math.max(0.0, strength));
        if (t >= 1.0) {
            return;
        }
        AnimPoint joint = new AnimPoint(side * (4.23 + 0.31 * t), -7.43 - 2.79 * t, -5.28);
        AnimPoint grip = target;
        for (int i = 0; i < 3; i++) {
            Arm arm = aim(joint, grip, side, roll);
            grip = target.add(arm.frame().i().scale(side * gripScale * palmWidth(renderer.hand)));
        }
        grip = AnimPoint.mix(grip, new AnimPoint(4.76 * side, -7.02, -6.58), t)
                .add(new AnimPoint(
                        side * 0.934 * Math.sin(Math.PI * t),
                        0.176 * Math.sin(Math.PI * t),
                        0.594 * Math.sin(Math.PI * t)
                ));
        draw(renderer, aim(joint, grip, side, roll - 13.0 * t));
    }
}
