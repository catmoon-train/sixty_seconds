package net.exmo.sixty_seconds.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.exmo.sixty_seconds.SixtySeconds;
import net.exmo.sixty_seconds.entity.ShoreAnimal;
import net.exmo.sixty_seconds.entity.ShoreSpecies;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.*;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

import java.util.EnumMap;
import java.util.Map;

import static net.exmo.sixty_seconds.entity.ShoreSpecies.Body;

public final class ShoreRenderer extends MobRenderer<ShoreAnimal, ShoreRenderer.Model> {
    private final Map<ShoreSpecies, ResourceLocation> skins = new EnumMap<>(ShoreSpecies.class);

    public ShoreRenderer(EntityRendererProvider.Context context) {
        super(context, new Model(), .35f);
        for (var species : ShoreSpecies.values()) skins.put(species, SixtySeconds.id("textures/entity/shore_" + species.key + ".png"));
    }

    @Override public ResourceLocation getTextureLocation(ShoreAnimal animal) { return skins.get(animal.species()); }

    static final class Model extends EntityModel<ShoreAnimal> {
        private final Map<Body, ModelPart> shapes = new EnumMap<>(Body.class);
        private ModelPart active;

        Model() {
            for (Body body : Body.values()) shapes.put(body, shape(body));
        }

        private static void part(PartDefinition root, String name, int u, int v, float x, float y, float z,
                                 float w, float h, float d) {
            root.addOrReplaceChild(name, CubeListBuilder.create().texOffs(u, v).addBox(-w/2, 0, -d/2, w, h, d),
                    PartPose.offset(x, y, z));
        }

        private static ModelPart shape(Body b) {
            var mesh = new MeshDefinition();
            var root = mesh.getRoot();
            boolean bird = b == Body.BIRD || b == Body.GULL;
            boolean low = b == Body.CRAB || b == Body.BEETLE || b == Body.LIZARD || b == Body.RAY;
            boolean wings = b == Body.GULL || b == Body.GLIDER || b == Body.BAT || b == Body.MOTH || b == Body.RAY;
            int y = low ? 19 : bird ? 15 : 16;
            if (b == Body.CLAM) {
                part(root, "base", 0, 20, 0, 21, 0, 11, 3, 8);
                part(root, "pearl", 48, 18, 0, 19, -2, 2, 2, 2);
                root.addOrReplaceChild("lid", CubeListBuilder.create().texOffs(0, 0).addBox(-5.5f, -2, -8, 11, 2, 8), PartPose.offset(0, 21, 4));
            } else {
                part(root,"body",0,0,0,y,0, b == Body.CRAB ? 11 : b == Body.MOTH ? 3 : 7, low ? 3 : 5, b == Body.SEAL ? 13 : 9);
                int head = bird ? y-4 : y-1;
                if (b != Body.CRAB && b != Body.RAY) part(root,"head",0,34,0,head,-5,5,4,4);
                if (bird) part(root,"beak",48,36,0,head+2,-8,3,1,2);
                else if (b == Body.DOG || b == Body.RAT) part(root,"nose",48,48,0,head+2,-8,2,1,2);
                if (!bird && b != Body.CRAB && b != Body.BEETLE && b != Body.MOTH)
                    part(root,"tail",0,48,0,y+1,7,2,2,b == Body.HARE ? 2 : 7);
                for (int s : new int[]{-1,1}) {
                    part(root,"eye"+s,48,48, s*1.7f, head+1,b == Body.CRAB || b == Body.RAY ? -4.5f : -7,1,1,1);
                    if (b == Body.HARE || b == Body.BAT || b == Body.DOG || b == Body.RAM || b == Body.RAT || b == Body.GLIDER)
                        part(root,"ear"+s,0,45,s*2,head-(b == Body.HARE ? 5 : 2),-4,2,b == Body.HARE ? 5 : 2,b == Body.RAM ? 4 : 1);
                    if (wings || b == Body.SEAL) {
                        int w = b == Body.SEAL ? 4 : b == Body.RAY ? 7 : 8;
                        root.addOrReplaceChild("fin"+s,CubeListBuilder.create().texOffs(0,20)
                                .addBox(s < 0 ? -w : 0,0,-3,w,1,b == Body.MOTH || b == Body.RAY ? 9 : 6),
                                PartPose.offset(s*(b == Body.MOTH ? 1 : 3),y+1,0));
                    }
                    if (b == Body.CRAB) part(root,"claw"+s,0,35,s*5,18,-6,4,3,4);
                    int pairs = low && b != Body.LIZARD ? 3 : bird ? 1 : 2;
                    if (b != Body.SEAL && b != Body.RAY && b != Body.BAT && b != Body.MOTH)
                        for (int k = 0; k < pairs; k++) part(root,"leg"+s+"_"+k,0,48,s*(low ? 5 : 2),y+2,
                                pairs == 1 ? 0 : k*6f/(pairs-1)-3,low ? 3 : 2,22-y,2);
                }
            }
            return LayerDefinition.create(mesh,64,64).bakeRoot();
        }

        @Override public void setupAnim(ShoreAnimal mob,float stride,float amount,float age,float yaw,float pitch) {
            var body = mob.species().body;
            active = shapes.get(body);
            boolean alert = mob.state() == ShoreAnimal.State.ALERT || mob.state() == ShoreAnimal.State.FLEE;
            if (body == Body.CLAM) {
                active.getChild("lid").xRot = alert ? 0 : -.38f + .09f * Mth.sin(age*.1f);
                return;
            }
            float flap = Mth.sin(age * (body == Body.MOTH ? .85f : .38f));
            for (int s : new int[]{-1,1}) {
                if (active.hasChild("fin"+s)) active.getChild("fin"+s).zRot = s * flap * (alert ? .8f : .3f);
                if (active.hasChild("claw"+s)) active.getChild("claw"+s).xRot = alert ? -.8f : .1f * flap;
                for (int k = 0; k < 3; k++) {
                    String key = "leg"+s+"_"+k;
                    if (active.hasChild(key)) active.getChild(key).xRot = s * (k == 1 ? -1 : 1) * Mth.cos(stride) * amount;
                }
            }
            if (active.hasChild("tail")) active.getChild("tail").yRot = .22f * flap;
        }

        @Override public void renderToBuffer(PoseStack pose, VertexConsumer buffer, int light, int overlay, int color) {
            active.render(pose, buffer, light, overlay, color);
        }
    }
}
