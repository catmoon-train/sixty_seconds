package net.exmo.sixty_seconds.client.useanim;

/**
 * 动画几何输出接口：面片由具体渲染器写入顶点缓冲，动作代码只负责姿态与颜色。
 */
public interface UseAnimCanvas {

    /** 纯色面片（使用白色纹理 + 顶点色 + 伪光照）。 */
    void face(AnimPoint a, AnimPoint b, AnimPoint c, AnimPoint d, int color);

    /** 贴图面片（手臂/皮肤贴图），u/v/w/h 均为 0~1 归一化纹理坐标。 */
    void texturedFace(AnimPoint a, AnimPoint b, AnimPoint c, AnimPoint d, int color, float u, float v, float w, float h);

    /** 物品图标贴图面片，用于第一人称手持物品的 3D 贴图面。 */
    default void itemTexturedFace(AnimPoint a, AnimPoint b, AnimPoint c, AnimPoint d, int color, float u, float v, float w, float h) {
        texturedFace(a, b, c, d, color, u, v, w, h);
    }

    /** 半透明白色面片（热气/液体等），alpha 为 0~255。 */
    default void mist(AnimPoint a, AnimPoint b, AnimPoint c, AnimPoint d, int alpha) {
        face(a, b, c, d, 16777215);
    }

    /** 手部位置回调，当前渲染器无需处理。 */
    default void handPosition(int side, AnimPoint palm, AnimPoint elbow) {
    }

    /** Actual vessel frame, observed by geometry checks to verify the rim tips toward the camera. */
    default void vesselPose(AnimFrame frame) {
    }

    /** Actual case motion and dressing anchors, observed by the headless regression. */
    default void medicalKitPose(int stage, double opening, double extraction, double placement,
                                double compression, AnimPoint dressing, AnimPoint forearmAnchor) {
    }
}
