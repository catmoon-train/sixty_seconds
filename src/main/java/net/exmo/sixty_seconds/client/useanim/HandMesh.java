package net.exmo.sixty_seconds.client.useanim;

import java.util.ArrayList;
import java.util.List;

/**
 * 由玩家 64x64 皮肤 UV 生成的第一人称手臂网格（支持经典/纤细手臂与袖子层）。
 * 每个面都带归一化皮肤贴图坐标，绘制时再按当前手腕坐标系变换。
 */
public final class HandMesh {

    private static final int[][] FACE_CORNERS = {
            {2, 3, 1, 0}, {7, 6, 4, 5}, {3, 7, 5, 1}, {6, 2, 0, 4}, {6, 7, 3, 2}, {0, 1, 5, 4}
    };

    private final List<Face> faces = new ArrayList<>();
    private double scale = 0.56;
    private int armWidth;

    private HandMesh() {
    }

    public int armWidth() {
        return armWidth;
    }

    public double scale() {
        return scale;
    }

    /** 按皮肤信息生成手臂：slim=纤细手臂，袖层可选。 */
    public static HandMesh skin(boolean slim, boolean leftSleeve, boolean rightSleeve) {
        HandMesh mesh = new HandMesh();
        mesh.scale = 0.53;
        int width = mesh.armWidth = slim ? 3 : 4;
        AnimPoint zero = AnimPoint.ZERO;
        for (boolean left : new boolean[]{true, false}) {
            for (int layer = 0; layer <= 1; layer++) {
                if (layer == 1 && !(left ? leftSleeve : rightSleeve)) {
                    continue;
                }
                int u = left ? 32 + layer * 16 : 40;
                int v = left ? 48 : 16 + layer * 16;
                int vTop = v + 4;
                float[][] uvs = new float[][]{
                        {u + 4, vTop, width, 12.0F},
                        {u + 8 + width, vTop, width, 12.0F},
                        {u + 4 + width, vTop, 4.0F, 12.0F},
                        {u, vTop, 4.0F, 12.0F},
                        {u + 4, v, width, 4.0F},
                        {u + 4 + width, v + 4, width, -4.0F}
                };
                for (float[] faceUv : uvs) {
                    for (int k = 0; k < 4; k++) {
                        faceUv[k] /= 64.0F;
                    }
                }
                double inflate = layer * 0.25;
                mesh.addCube(
                        left,
                        false,
                        new AnimPoint(-width * 0.5 - inflate, -inflate, -2.0 - inflate),
                        new AnimPoint(width + 2.0 * inflate, 12.0 + 2.0 * inflate, 4.0 + 2.0 * inflate),
                        zero,
                        zero,
                        zero,
                        uvs
                );
            }
        }
        return mesh;
    }

    private void addCube(boolean left, boolean palm, AnimPoint origin, AnimPoint size, AnimPoint pivot,
                         AnimPoint rotation, AnimPoint wristPivot, float[][] uvs) {
        AnimPoint[] corners = new AnimPoint[8];
        AnimFrame frame = new AnimFrame(pivot.subtract(wristPivot), AnimPoint.UNIT_X, AnimPoint.UNIT_Y, AnimPoint.UNIT_Z)
                .rotate(rotation.x(), rotation.y(), rotation.z());
        for (int i = 0; i < 8; i++) {
            AnimPoint local = origin.subtract(pivot).add(new AnimPoint(
                    (i & 1) * size.x(),
                    (i >> 1 & 1) * size.y(),
                    (i >> 2 & 1) * size.z()
            ));
            corners[i] = frame.point(local.x(), local.y(), local.z()).scale(scale);
        }
        for (int face = 0; face < 6; face++) {
            float[] faceUv = uvs[face];
            if (faceUv == null) {
                continue;
            }
            int[] index = FACE_CORNERS[face];
            faces.add(new Face(
                    left, palm,
                    corners[index[0]], corners[index[1]], corners[index[2]], corners[index[3]],
                    faceUv[0], faceUv[1], faceUv[2], faceUv[3]
            ));
        }
    }

    public void draw(UseAnimCanvas canvas, boolean leftArm, AnimFrame palmFrame, AnimFrame armFrame) {
        for (Face piece : faces) {
            if (piece.left != leftArm) {
                continue;
            }
            AnimFrame frame = piece.palm ? palmFrame : armFrame;
            AnimPoint a = transform(frame, piece.a);
            AnimPoint b = transform(frame, piece.b);
            AnimPoint c = transform(frame, piece.c);
            AnimPoint d = transform(frame, piece.d);
            AnimPoint normal = b.subtract(a).cross(d.subtract(a)).normalized();
            if (normal.dot(a) >= 0.0) {
                continue;
            }
            double light = Math.max(0.0, normal.dot(new AnimPoint(-0.53, 0.71, 0.38)));
            canvas.texturedFace(
                    a, b, c, d,
                    ActionRenderer.tint(16777215, 0.69 + 0.36 * light, 0.74 + 0.31 * light, 0.8 + 0.21 * light),
                    piece.u, piece.v, piece.w, piece.h
            );
        }
    }

    private static AnimPoint transform(AnimFrame frame, AnimPoint point) {
        return frame.point(point.x(), point.y(), point.z());
    }

    private record Face(boolean left, boolean palm, AnimPoint a, AnimPoint b, AnimPoint c, AnimPoint d,
                        float u, float v, float w, float h) {
    }
}
