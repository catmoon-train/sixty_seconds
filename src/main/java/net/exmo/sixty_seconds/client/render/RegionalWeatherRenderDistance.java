package net.exmo.sixty_seconds.client.render;

import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import org.lwjgl.opengl.GL32;

/** Scoped distant weather draw. Keeps the terrain projection/depth and restores all changed GL state. */
public final class RegionalWeatherRenderDistance {
    private RegionalWeatherRenderDistance() {}
    public static void flush(MultiBufferSource.BufferSource buffers,RenderType layer,double reach) {
        float start=RenderSystem.getShaderFogStart(),end=RenderSystem.getShaderFogEnd();
        boolean clamped=GL32.glIsEnabled(GL32.GL_DEPTH_CLAMP);
        try {
            // Fog extension alone does not prevent the vanilla projection's far plane clipping clouds.
            // Depth clamp keeps that projection unchanged, so loaded terrain still occludes the storm.
            if(!clamped) GL32.glEnable(GL32.GL_DEPTH_CLAMP);
            RenderSystem.setShaderFogStart((float)Math.max(start,reach*.65));
            RenderSystem.setShaderFogEnd((float)Math.max(end,reach+544));
            buffers.endBatch(layer);
        } finally {
            RenderSystem.setShaderFogStart(start);RenderSystem.setShaderFogEnd(end);
            if(!clamped) GL32.glDisable(GL32.GL_DEPTH_CLAMP);
        }
    }
}
