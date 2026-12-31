package net.exmo.sixty_seconds.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.exmo.sixty_seconds.client.model.*;
import net.exmo.sixty_seconds.entity.*;
import net.minecraft.SharedConstants;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.server.Bootstrap;

import java.lang.reflect.Method;
import java.util.Locale;

/** 无需世界的动画回归，覆盖复用模型切换变体、攻击、受击和极限转头。 */
public final class CreaturePoseCheck {
    private static int samples, largest;

    public static void main(String[] args) throws Exception {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        var mobRoot = SixtySecondsMobModelV3.createLayer().bakeRoot();
        var mobs = new SixtySecondsMobModelV3(mobRoot);
        var bossRoot = SixtySecondsBossModel.createLayer().bakeRoot();
        var bosses = new SixtySecondsBossModel(bossRoot);
        Method landPose = mobs.getClass().getSuperclass().getDeclaredMethod("pose", int.class, float.class,
                float.class, float.class, float.class, float.class, boolean.class);
        landPose.setAccessible(true);
        var faunaRoot = OceanFaunaModel.createLayer().bakeRoot();
        var fauna = new OceanFaunaModel(faunaRoot);
        var floorRoot = OceanFloorMonsterModel.createLayer().bakeRoot();
        var floor = new OceanFloorMonsterModel(floorRoot);
        var titanRoot = OceanTitanModel.createLayer().bakeRoot();
        var titans = new OceanTitanModel(titanRoot);
        var seaRoot = OceanSeaMonsterModel.create().bakeRoot();
        var sea = new OceanSeaMonsterModel(seaRoot);
        var sharkRoot = OceanSharkModel.create().bakeRoot();
        var sharks = new OceanSharkModel(sharkRoot);
        var shore = new ShoreRenderer.Model();
        var shoreRoots = new java.util.EnumMap<ShoreSpecies.Body, ModelPart>(ShoreSpecies.Body.class);
        for (var body : ShoreSpecies.Body.values()) shoreRoots.put(body, ShoreRenderer.Model.shape(body));

        for (int frame = 0; frame < 32; frame++) {
            float age = frame * 6.7f, stride = frame * .7f, amount = frame % 3 * .5f;
            float yaw = frame % 2 == 0 ? -65 : 65, pitch = frame % 2 == 0 ? -35 : 35;
            float attack = frame % 8 / 7f;
            int hurt = frame % 11;
            mobs.attackTime = bosses.attackTime = attack;
            for (var v : SixtySecondsMonsterEntity.Variant.values()) {
                boolean hover = v == SixtySecondsMonsterEntity.Variant.RAVENOR || v == SixtySecondsMonsterEntity.Variant.WAILER;
                landPose.invoke(mobs, v.id, stride, amount, age, yaw, pitch, hover);
                check("mob/" + v, mobs, mobRoot.getChild(key(v)));
            }
            for (int id = 0; id <= SixtySecondsBossEntity.BossVariant.values().length; id++) {
                String key = id == SixtySecondsBossEntity.BossVariant.values().length
                        ? "apex" : key(SixtySecondsBossEntity.BossVariant.values()[id]);
                boolean hover = key.equals("apex") || key.equals("specter") || key.equals("voidweaver") || key.equals("stormherald");
                landPose.invoke(bosses, id, stride, amount, age, yaw, pitch, hover);
                check("boss/" + key, bosses, bossRoot.getChild(key));
                for (boolean winding : new boolean[]{true, false}) {
                    landPose.invoke(bosses, id, stride, amount, age, yaw, pitch, hover);
                    bosses.applyCombatPose(BossMove.Kind.values()[frame % BossMove.Kind.values().length], winding, frame % 8 / 7F);
                    check("boss-cast/" + key, bosses, bossRoot.getChild(key));
                }
            }
            for (var v : OceanFaunaEntity.Variant.values()) {
                fauna.setupPose(v, stride, amount, age, yaw, pitch, hurt);
                check("fauna/" + v, fauna, faunaRoot.getChild(key(v)));
            }
            for (var v : OceanFloorMonsterEntity.Variant.values()) {
                floor.setupPose(v, stride, amount, age, yaw, pitch, hurt);
                check("floor/" + v, floor, floorRoot.getChild(key(v)));
            }
            for (var v : OceanTitanEntity.Variant.values()) {
                titans.setupPose(v, stride, amount, age, yaw, pitch, hurt);
                check("titan/" + v, titans, titanRoot.getChild(key(v)));
                for (boolean winding : new boolean[]{true, false}) {
                    titans.setupPose(v, stride, amount, age, yaw, pitch, hurt);
                    titans.applyCombatPose(BossMove.Kind.values()[frame % BossMove.Kind.values().length], winding, frame % 8 / 7F);
                    check("titan-cast/" + v, titans, titanRoot.getChild(key(v)));
                }
            }
            for (var v : OceanSeaMonsterEntity.Variant.values()) {
                sea.setupPose(v, stride, amount, age, yaw, pitch, hurt);
                String key = switch (v) {
                    case LEVIATHAN -> "classic";
                    case SERPENT -> "sea_serpent";
                    default -> key(v);
                };
                check("sea/" + v, sea, seaRoot.getChild(key));
                for (boolean winding : new boolean[]{true, false}) {
                    sea.setupPose(v, stride, amount, age, yaw, pitch, hurt);
                    sea.applyCombatPose(BossMove.Kind.values()[frame % BossMove.Kind.values().length], winding, frame % 8 / 7F);
                    check("sea-cast/" + v, sea, seaRoot.getChild(key));
                }
            }
            for (var v : OceanSharkEntity.Variant.values()) {
                sharks.attackTime = attack;
                sharks.setupPose(v, stride, amount, age, yaw, pitch, hurt);
                check("shark/" + v, sharks, sharkRoot.getChild(v.name()));
            }
            for (var body : ShoreSpecies.Body.values()) {
                shore.setupPose(body, frame % 2 == 0, stride, amount, age);
                check("shore/" + body, shore, shoreRoots.get(body));
            }
        }

        // 静止的陆地模型须触地，武器和爪尖不得伸到地面下。
        for (var v : SixtySecondsMonsterEntity.Variant.values()) {
            var rest = new Counter();
            mobRoot.getChild(key(v)).getAllParts().forEach(ModelPart::resetPose);
            mobRoot.getChild(key(v)).render(new PoseStack(), rest, 0, 0, -1);
            if (Math.abs(rest.maxY - 24) > .01f) throw new AssertionError(v + " rest bottom " + rest.maxY);
        }
        System.out.println(samples + " animation samples passed, largest variant " + largest + " vertices");
    }

    private static String key(Enum<?> variant) {
        return variant.name().toLowerCase(Locale.ROOT);
    }

    private static void check(String name, EntityModel<?> model, ModelPart active) {
        var expected = new Counter();
        active.render(new PoseStack(), expected, 0, 0, -1);
        var actual = new Counter();
        model.renderToBuffer(new PoseStack(), actual, 0, 0, -1);
        if (actual.count == 0 || actual.count != expected.count) {
            throw new AssertionError(name + " rendered " + actual.count + " vertices, expected " + expected.count);
        }
        samples++;
        largest = Math.max(largest, actual.count);
    }

    private static final class Counter implements VertexConsumer {
        int count;
        float maxY = -Float.MAX_VALUE;
        public VertexConsumer addVertex(float x, float y, float z) {
            if (!Float.isFinite(x + y + z)) throw new AssertionError("Non-finite animated vertex");
            maxY = Math.max(maxY, y * 16);
            count++;
            return this;
        }
        public VertexConsumer setUv(float u, float v) {
            if (!(u >= 0 && v >= 0 && u <= 1 && v <= 1)) throw new AssertionError("Animated UV outside atlas");
            return this;
        }
        public VertexConsumer setColor(int r, int g, int b, int a) { return this; }
        public VertexConsumer setUv1(int u, int v) { return this; }
        public VertexConsumer setUv2(int u, int v) { return this; }
        public VertexConsumer setNormal(float x, float y, float z) { return this; }
    }
}
