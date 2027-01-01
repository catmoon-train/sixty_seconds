package net.exmo.sixty_seconds.client.useanim;

/**
 * 第一人称程序化物品动作基类：提供盒体、框架盒、伪光照和分段缓动等通用几何工具。
 * <p>动作完全由“动画秒数”驱动，不依赖关键帧 JSON 或额外动画库。</p>
 */
public abstract class ActionRenderer {

    public static final AnimPoint X = new AnimPoint(1.0, 0.0, 0.0);
    public static final AnimPoint Y = new AnimPoint(0.0, 1.0, 0.0);
    public static final AnimPoint Z = new AnimPoint(0.0, 0.0, 1.0);

    protected final UseAnimCanvas canvas;
    protected final HandMesh hand;
    public int heldSide = 1;

    protected ActionRenderer(UseAnimCanvas canvas, HandMesh hand) {
        this.canvas = canvas;
        this.hand = hand;
    }

    /** 按动画秒数绘制并写出几何。 */
    public abstract void render(double seconds);

    public static int limit(double value) {
        return (int) Math.min(255.0, Math.max(0.0, value));
    }

    public static int tint(int color, double red, double green, double blue) {
        return limit((color >> 16 & 0xFF) * red) * 65536
                + limit((color >> 8 & 0xFF) * green) * 256
                + limit((color & 0xFF) * blue);
    }

    public static int shade(int color, double factor) {
        return tint(color, factor, factor, factor);
    }

    public static double smooth(double t) {
        t = Math.min(1.0, Math.max(0.0, t));
        return t * t * (3.0 - 2.0 * t);
    }

    /** 在 [from, to] 动画秒区间内从 0 平滑过渡到 1。 */
    public static double ramp(double seconds, double from, double to) {
        return smooth((seconds - from) / (to - from));
    }

    protected void face(AnimPoint a, AnimPoint b, AnimPoint c, AnimPoint d, int color) {
        AnimPoint normal = b.subtract(a).cross(d.subtract(a)).normalized();
        if (normal.dot(a) >= 0.0) {
            return;
        }
        double keyLight = Math.max(0.0, -0.48 * normal.x() + 0.78 * normal.y() + 0.4 * normal.z());
        double fillLight = Math.max(0.0, 0.8 * normal.x() + 0.2 * normal.z() + 0.4 * normal.y());
        canvas.face(a, b, c, d, tint(
                color,
                0.68 + 0.58 * keyLight + 0.23 * fillLight,
                0.75 + 0.45 * keyLight + 0.1 * fillLight,
                0.85 + 0.29 * keyLight
        ));
    }

    /** 在给定局部坐标系中绘制一个中心在 (cx, cy, cz) 的长方体。 */
    protected void box(AnimFrame frame, double cx, double cy, double cz, double width, double height, double depth, int color) {
        double x0 = cx - width / 2.0;
        double x1 = cx + width / 2.0;
        double yTop = cy + height / 2.0;
        double yBottom = cy - height / 2.0;
        double zFront = cz + depth / 2.0;
        double zBack = cz - depth / 2.0;
        AnimPoint p000 = frame.point(x0, yBottom, zFront);
        AnimPoint p100 = frame.point(x1, yBottom, zFront);
        AnimPoint p110 = frame.point(x1, yTop, zFront);
        AnimPoint p010 = frame.point(x0, yTop, zFront);
        AnimPoint p001 = frame.point(x0, yBottom, zBack);
        AnimPoint p101 = frame.point(x1, yBottom, zBack);
        AnimPoint p111 = frame.point(x1, yTop, zBack);
        AnimPoint p011 = frame.point(x0, yTop, zBack);
        face(p000, p100, p110, p010, color);
        face(p101, p001, p011, p111, color);
        face(p100, p101, p111, p110, color);
        face(p001, p000, p010, p011, color);
        face(p010, p110, p111, p011, color);
        face(p001, p101, p100, p000, color);
    }

    /** 沿 X/Z 四边围成一圈盒框，用于罐口、瓶口等。 */
    public void boxFrame(AnimFrame frame, double width, double depth, double corner, double height, int color) {
        for (int side : new int[]{-1, 1}) {
            box(frame, side * (width - corner) / 2.0, 0.0, 0.0, corner, height, depth, color);
            box(frame, 0.0, 0.0, side * (depth - corner) / 2.0, width - corner * 2.0, height, corner, color);
        }
    }
}
