package net.exmo.sixty_seconds.client.useanim;

/**
 * 第一人称物品动画使用的轻量三维点/向量工具，避免每帧分配 JOML 对象。
 */
public record AnimPoint(double x, double y, double z) {

    public static final AnimPoint ZERO = new AnimPoint(0.0, 0.0, 0.0);
    public static final AnimPoint UNIT_X = new AnimPoint(1.0, 0.0, 0.0);
    public static final AnimPoint UNIT_Y = new AnimPoint(0.0, 1.0, 0.0);
    public static final AnimPoint UNIT_Z = new AnimPoint(0.0, 0.0, 1.0);

    public AnimPoint add(AnimPoint other) {
        return new AnimPoint(x + other.x, y + other.y, z + other.z);
    }

    public AnimPoint subtract(AnimPoint other) {
        return new AnimPoint(x - other.x, y - other.y, z - other.z);
    }

    public AnimPoint scale(double factor) {
        return new AnimPoint(x * factor, y * factor, z * factor);
    }

    public AnimPoint cross(AnimPoint other) {
        return new AnimPoint(
                y * other.z - z * other.y,
                z * other.x - x * other.z,
                x * other.y - y * other.x
        );
    }

    public double dot(AnimPoint other) {
        return x * other.x + y * other.y + z * other.z;
    }

    public AnimPoint normalized() {
        return scale(1.0 / Math.sqrt(Math.max(1.0E-12, dot(this))));
    }

    public static AnimPoint mix(AnimPoint from, AnimPoint to, double t) {
        return from.scale(1.0 - t).add(to.scale(t));
    }
}
