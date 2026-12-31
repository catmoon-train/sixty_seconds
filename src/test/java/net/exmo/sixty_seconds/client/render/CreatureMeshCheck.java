package net.exmo.sixty_seconds.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import net.exmo.sixty_seconds.client.model.*;
import net.exmo.sixty_seconds.entity.ShoreSpecies;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import java.io.*;
import java.nio.file.*;
import com.mojang.blaze3d.vertex.VertexConsumer;

/** 离线导出烘焙顶点与 UV，供 tools/creature_art.py 绘制贴图和生成预览。 */
public final class CreatureMeshCheck {
    public static void main(String[] args) throws Exception {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        Path path = Path.of(args[0]);
        Files.createDirectories(path.toAbsolutePath().getParent());
        try (var out = new PrintWriter(Files.newBufferedWriter(path))) {
            var mob = SixtySecondsMobModelV3.createLayer().bakeRoot();
            new SixtySecondsMobModelV3(mob);
            dump(out, "mob", mob);
            var boss = SixtySecondsBossModel.createLayer().bakeRoot();
            new SixtySecondsBossModel(boss);
            dump(out, "boss", boss);
            var fauna = OceanFaunaModel.createLayer().bakeRoot();
            new OceanFaunaModel(fauna);
            dump(out, "fauna", fauna);
            var floor = OceanFloorMonsterModel.createLayer().bakeRoot();
            new OceanFloorMonsterModel(floor);
            dump(out, "floor", floor);
            var titan = OceanTitanModel.createLayer().bakeRoot();
            new OceanTitanModel(titan);
            dump(out, "titan", titan);
            var sea = OceanSeaMonsterModel.create().bakeRoot();
            new OceanSeaMonsterModel(sea);
            dump(out, "sea", sea);
            var shark = OceanSharkModel.create().bakeRoot();
            new OceanSharkModel(shark);
            dump(out, "shark", shark);
            for (var b : ShoreSpecies.Body.values()) dump(out, "shore/"+b.name(), ShoreRenderer.Model.shape(b));
            if (out.checkError()) throw new IOException("Failed to write mesh");
        }
    }

    private static void dump(PrintWriter out, String group, ModelPart model) {
        model.visit(new PoseStack(), (pose, path, index, cube) -> {
            out.print(group + path);
            cube.compile(pose, new Recorder(out), 0, 0, -1);
            out.println();
        });
    }

    private record Recorder(PrintWriter out) implements VertexConsumer {
        public VertexConsumer addVertex(float x, float y, float z) {
            if (!Float.isFinite(x + y + z)) throw new AssertionError("Non-finite vertex");
            out.print(" " + x * 16 + " " + y * 16 + " " + z * 16);
            return this;
        }
        public VertexConsumer setUv(float u, float v) {
            if (!(u >= 0 && v >= 0 && u <= 1 && v <= 1)) throw new AssertionError("UV outside atlas");
            out.print(" " + u + " " + v);
            return this;
        }
        public VertexConsumer setColor(int r, int g, int b, int a) { return this; }
        public VertexConsumer setUv1(int u, int v) { return this; }
        public VertexConsumer setUv2(int u, int v) { return this; }
        public VertexConsumer setNormal(float x, float y, float z) { return this; }
    }
}
