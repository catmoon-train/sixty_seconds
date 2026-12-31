package net.exmo.sixty_seconds.client.model;

import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;

/** 每个变体独用一张图。按建模顺序分配展开区，烘焙后由 tools/creature_art.py 逐面绘制。 */
public final class CreatureAtlas {
    private static final int WIDTH = 256, HEIGHT = 128;
    private final int[] skyline = new int[WIDTH];
    private int serial;

    public static LayerDefinition layer(MeshDefinition mesh) {
        return LayerDefinition.create(mesh, WIDTH, HEIGHT);
    }

    public CubeListBuilder box(float x, float y, float z, float w, float h, float d) {
        return box(x, y, z, w, h, d, false);
    }

    public CubeListBuilder box(float x, float y, float z, float w, float h, float d, boolean mirror) {
        int width = (int) Math.ceil(2 * (w + d)), height = (int) Math.ceil(h + d);
        int u = -1, v = HEIGHT;
        for (int left = 0; left + width <= WIDTH; left++) {
            int top = 0;
            for (int i = left; i < left + width && top < v; i++) top = Math.max(top, skyline[i]);
            if (top < v) {
                u = left;
                v = top;
                if (v == 0) break;
            }
        }
        if (u < 0 || v + height > HEIGHT) throw new IllegalStateException("Creature atlas overflow");
        java.util.Arrays.fill(skyline, u, u + width, v + height);
        return CubeListBuilder.create().texOffs(u, v).mirror(mirror).addBox(x, y, z, w, h, d);
    }

    public PartDefinition detail(PartDefinition parent, String material, float x, float y, float z,
                                 int w, int h, int d, float rx, float ry, float rz) {
        return parent.addOrReplaceChild(material + "_" + serial++, box(-w*.5f, -h*.5f, -d*.5f, w, h, d),
                PartPose.offsetAndRotation(x, y, z, rx, ry, rz));
    }
}
