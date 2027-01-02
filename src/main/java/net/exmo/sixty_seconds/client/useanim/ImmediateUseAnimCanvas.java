package net.exmo.sixty_seconds.client.useanim;

import com.mojang.blaze3d.vertex.VertexConsumer;
import net.exmo.sixty_seconds.SixtySeconds;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import org.joml.Matrix4f;

import java.util.ArrayList;
import java.util.List;

/**
 * 第一人称动画的即时顶点输出画布，支持纯色、皮肤、物品图标与半透明四种材质。
 */
public final class ImmediateUseAnimCanvas implements UseAnimCanvas {

    private static final ResourceLocation WHITE_TEXTURE =
            ResourceLocation.fromNamespaceAndPath(SixtySeconds.MOD_ID, "textures/item/vanilla_drink/white.png");

    private final MultiBufferSource buffers;
    private final Matrix4f matrix;
    private final int packedLight;
    private final ResourceLocation skinTexture;
    private final ResourceLocation itemTexture;
    private VertexConsumer currentBuffer;
    private int currentMaterial = -1;
    private int alpha = 255;
    private List<ItemFace> itemLayer;
    private record ItemFace(AnimPoint a, AnimPoint b, AnimPoint c, AnimPoint d, int color,
                            float u, float v, float w, float h) {}

    /** A cutout pass after the solid geometry avoids a buffer switch per relief pixel. */
    public void beginItemLayer() { itemLayer = new ArrayList<>(); }

    public void finishItemLayer() {
        var faces = itemLayer;
        itemLayer = null;
        for (var face : faces) itemTexturedFace(face.a(), face.b(), face.c(), face.d(), face.color(),
                face.u(), face.v(), face.w(), face.h());
    }

    public ImmediateUseAnimCanvas(MultiBufferSource buffers, Matrix4f matrix, int packedLight,
                                  ResourceLocation skinTexture, ResourceLocation itemTexture) {
        this.buffers = buffers;
        this.matrix = matrix;
        this.packedLight = packedLight;
        this.skinTexture = skinTexture;
        this.itemTexture = itemTexture;
    }

    private VertexConsumer buffer(int material) {
        if (currentMaterial != material) {
            currentMaterial = material;
            RenderType type = switch (material) {
                case 1 -> RenderType.entityTranslucent(skinTexture);
                case 2 -> RenderType.entityTranslucent(WHITE_TEXTURE);
                case 3 -> RenderType.entityCutoutNoCull(itemTexture);
                default -> RenderType.entitySolid(WHITE_TEXTURE);
            };
            currentBuffer = buffers.getBuffer(type);
        }
        return currentBuffer;
    }

    private void vertex(VertexConsumer buffer, AnimPoint point, int color, float u, float v) {
        buffer.addVertex(matrix, (float) point.x(), (float) point.y(), (float) point.z())
                .setColor(color >> 16 & 0xFF, color >> 8 & 0xFF, color & 0xFF, alpha)
                .setUv(u, v)
                .setOverlay(OverlayTexture.NO_OVERLAY)
                .setLight(currentMaterial == 2 ? 15728880 : packedLight)
                .setNormal(0.0F, 1.0F, 0.0F);
    }

    @Override
    public void face(AnimPoint a, AnimPoint b, AnimPoint c, AnimPoint d, int color) {
        VertexConsumer buffer = buffer(0);
        alpha = 255;
        vertex(buffer, a, color, 0.5F, 0.5F);
        vertex(buffer, b, color, 0.5F, 0.5F);
        vertex(buffer, c, color, 0.5F, 0.5F);
        vertex(buffer, d, color, 0.5F, 0.5F);
    }

    @Override
    public void texturedFace(AnimPoint a, AnimPoint b, AnimPoint c, AnimPoint d, int color, float u, float v, float w, float h) {
        VertexConsumer buffer = buffer(1);
        alpha = 255;
        vertex(buffer, a, color, u, v);
        vertex(buffer, b, color, u + w, v);
        vertex(buffer, c, color, u + w, v + h);
        vertex(buffer, d, color, u, v + h);
    }

    @Override
    public void itemTexturedFace(AnimPoint a, AnimPoint b, AnimPoint c, AnimPoint d, int color, float u, float v, float w, float h) {
        if (itemLayer != null) {
            itemLayer.add(new ItemFace(a, b, c, d, color, u, v, w, h));
            return;
        }
        VertexConsumer buffer = buffer(3);
        alpha = 255;
        vertex(buffer, a, color, u, v);
        vertex(buffer, b, color, u + w, v);
        vertex(buffer, c, color, u + w, v + h);
        vertex(buffer, d, color, u, v + h);
    }

    @Override
    public void mist(AnimPoint a, AnimPoint b, AnimPoint c, AnimPoint d, int alpha) {
        VertexConsumer buffer = buffer(2);
        this.alpha = Math.min(255, Math.max(0, alpha));
        vertex(buffer, a, 16777215, 0.5F, 0.5F);
        vertex(buffer, b, 16777215, 0.5F, 0.5F);
        vertex(buffer, c, 16777215, 0.5F, 0.5F);
        vertex(buffer, d, 16777215, 0.5F, 0.5F);
        this.alpha = 255;
    }
}
