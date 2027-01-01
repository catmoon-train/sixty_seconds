package net.exmo.sixty_seconds.client.useanim;

/**
 * 动画局部坐标系：原点 + 三条正交轴，所有姿态都在局部坐标中拼接。
 */
public record AnimFrame(AnimPoint origin, AnimPoint i, AnimPoint j, AnimPoint k) {

    public static final AnimFrame IDENTITY = new AnimFrame(AnimPoint.ZERO, AnimPoint.UNIT_X, AnimPoint.UNIT_Y, AnimPoint.UNIT_Z);

    public AnimPoint point(double x, double y, double z) {
        return new AnimPoint(
                origin.x() + i.x() * x + j.x() * y + k.x() * z,
                origin.y() + i.y() * x + j.y() * y + k.y() * z,
                origin.z() + i.z() * x + j.z() * y + k.z() * z
        );
    }

    public AnimFrame translate(double x, double y, double z) {
        return new AnimFrame(point(x, y, z), i, j, k);
    }

    /**
     * 依次绕局部 Z、Y、X 轴旋转（角度制），与物品动画的欧拉角约定一致。
     */
    public AnimFrame rotate(double rotX, double rotY, double rotZ) {
        double rx = Math.toRadians(rotX);
        double ry = Math.toRadians(rotY);
        double rz = Math.toRadians(rotZ);
        AnimPoint i1 = i.scale(Math.cos(rz)).add(j.scale(Math.sin(rz)));
        AnimPoint j1 = j.scale(Math.cos(rz)).subtract(i.scale(Math.sin(rz)));
        AnimPoint i2 = i1.scale(Math.cos(ry)).subtract(k.scale(Math.sin(ry)));
        AnimPoint k2 = k.scale(Math.cos(ry)).add(i1.scale(Math.sin(ry)));
        return new AnimFrame(
                origin,
                i2,
                j1.scale(Math.cos(rx)).add(k2.scale(Math.sin(rx))),
                k2.scale(Math.cos(rx)).subtract(j1.scale(Math.sin(rx)))
        );
    }
}
