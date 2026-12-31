package net.exmo.sixty_seconds.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.exmo.sixty_seconds.SixtySeconds;
import net.exmo.sixty_seconds.client.model.CreatureAtlas;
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
            active = shapes.get(Body.CRAB);
        }

        private static void part(CreatureAtlas atlas, PartDefinition root, String name, float x, float y, float z,
                                 float w, float h, float d) {
            root.addOrReplaceChild(name, atlas.box(-w/2, 0, -d/2, w, h, d),
                    PartPose.offset(x, y, z));
        }

        static ModelPart shape(Body b) {
            var mesh = new MeshDefinition();
            var atlas = new CreatureAtlas();
            var root = mesh.getRoot();
            boolean bird = b == Body.BIRD || b == Body.GULL;
            boolean low = b == Body.CRAB || b == Body.BEETLE || b == Body.LIZARD || b == Body.RAY;
            boolean wings = b == Body.GULL || b == Body.GLIDER || b == Body.BAT || b == Body.MOTH || b == Body.RAY;
            int y = low || b == Body.SEAL ? 19 : bird ? 15 : 16;
            int head = bird ? y-4 : y-1;
            if (b == Body.CLAM) {
                part(atlas, root, "base", 0, 21, 0, 11, 3, 8);
                part(atlas, root, "pearl", 0, 19, -2, 2, 2, 2);
                root.addOrReplaceChild("lid", atlas.box(-5.5f, -2, -8, 11, 2, 8), PartPose.offset(0, 21, 4));
            } else {
                part(atlas, root, "body", 0,y,0, b == Body.CRAB ? 11 : b == Body.MOTH ? 3 : 7, low ? 3 : 5, b == Body.SEAL ? 13 : 9);

                if (b != Body.CRAB && b != Body.RAY) part(atlas, root, "head", 0,head,-5,5,4,4);
                if (bird) part(atlas, root, "beak", 0,head+2,-8,3,1,2);
                else if (b == Body.DOG || b == Body.RAT) part(atlas, root, "nose", 0,head+2,-8,2,1,2);
                if (!bird && b != Body.CRAB && b != Body.BEETLE && b != Body.MOTH)
                    part(atlas, root, "tail", 0,y+1,7,2,2,b == Body.HARE ? 2 : 7);
                for (int s : new int[]{-1,1}) {
                    part(atlas, root, "eye"+s, s*1.7f, head+1,b == Body.CRAB || b == Body.RAY ? -4.5f : -7,1,1,1);
                    if (b == Body.HARE || b == Body.BAT || b == Body.DOG || b == Body.RAM || b == Body.RAT || b == Body.GLIDER)
                        part(atlas, root, "ear"+s, s*2,head-(b == Body.HARE ? 5 : 2),-4,2,b == Body.HARE ? 5 : 2,b == Body.RAM ? 4 : 1);
                    if (wings || b == Body.SEAL) {
                        int w = b == Body.SEAL ? 4 : b == Body.RAY ? 7 : 8;
                        root.addOrReplaceChild("fin"+s,atlas.box(s < 0 ? -w : 0,0,-3,w,1,b == Body.MOTH || b == Body.RAY ? 9 : 6),
                                PartPose.offset(s*(b == Body.MOTH ? 1 : 3),y+1,0));
                    }
                    if (b == Body.CRAB) part(atlas, root, "claw"+s, s*5,18,-6,4,3,4);
                    int pairs = low && b != Body.LIZARD ? 3 : bird ? 1 : 2;
                    if (b != Body.SEAL && b != Body.RAY && b != Body.BAT && b != Body.MOTH)
                        for (int k = 0; k < pairs; k++) part(atlas, root, "leg"+s+"_"+k, s*(low ? 5 : 2),y+2,
                                pairs == 1 ? 0 : k*6f/(pairs-1)-3,low ? 3 : 2,22-y,2);
                }
            }
            for (int s : new int[]{-1, 1}) {
                if (wings || b == Body.SEAL) {
                    var wing = root.getChild("fin"+s);
                    int length = b == Body.SEAL ? 4 : b == Body.RAY ? 7 : 8;
                    for (int i=0; i<3; i++) {
                        atlas.detail(wing,"tip",s*(length-i*2),.45f,3-i,2,1,6+i,0,-s*.28f,0);
                    }
                }
                switch (b) {
                    case CRAB -> {
                        var claw = root.getChild("claw"+s);
                        atlas.detail(claw,"fang",s,1,-3,2,2,3,0,.3f*s,0);
                        atlas.detail(claw,"fang",-s,1,-3,1,1,3,0,-.24f*s,0);
                        atlas.detail(root,"plate",s*3,19,0,5,2,7,0,0,.31f*s);
                    }
                    case CLAM -> {
                        for (int i=0; i<3; i++) atlas.detail(root.getChild("lid"),"ridge",s*(1+i*1.6f),-2,-4,1,1,8,0,-s*.15f,0);
                        atlas.detail(root,"foot",s*3,23,0,4,2,6,0,0,0);
                    }
                    case BIRD, GULL -> {
                        atlas.detail(root,"feather",s*2,16,5,3,1,6,.36f,0,0);
                        atlas.detail(root,"foot",s*2,23.5f,-1,2,1,4,0,0,0);
                        if (!wings) atlas.detail(root,"wing",s*3.4f,17,1,2,4,8,.2f,0,0);
                    }
                    case LIZARD -> {
                        for (int i=0; i<4; i++) atlas.detail(root,"spike",s,19,-3+i*2,1,3,1,-.45f,0,.33f*s);
                    }
                    case RAM -> {
                        atlas.detail(root,"horn",s*3,14,-4,2,4,5,.4f,0,0);
                        atlas.detail(root,"horn",s*3.5f,16,-2,1,3,3,-.4f,0,0);
                    }
                    case MOTH, BEETLE -> {
                        atlas.detail(root,"barb",s*2,head-1,-7,1,5,1,.6f,0,.5f*s);
                        if (!wings) atlas.detail(root,"shell",s*2,19,0,4,3,8,0,0,s*.32f);
                    }
                    case SEAL -> {
                        atlas.detail(root,"fluke",s*2,22,8,4,1,6,0,-s*.4f,0);
                        atlas.detail(root,"whisker",s*2,head+2,-7,4,1,1,0,0,.22f*s);
                    }
                    case RAY -> atlas.detail(root,"ceph",s*2,20,-5,1,1,4,0,s*.25f,0);
                    case DOG, RAT, HARE, GLIDER, BAT -> {
                        atlas.detail(root,"muzzle",s,head+2.7f,-7,2,2,2,0,0,0);
                        if (b == Body.DOG) atlas.detail(root,"collar",s*2,18,-3,4,2,3,0,0,0);
                    }
                }
            }
            return CreatureAtlas.layer(mesh).bakeRoot();
        }

        @Override public void setupAnim(ShoreAnimal mob,float stride,float amount,float age,float yaw,float pitch) {
            boolean alert = mob.state() == ShoreAnimal.State.ALERT || mob.state() == ShoreAnimal.State.FLEE;
            setupPose(mob.species().body, alert, stride, amount, age);
        }

        void setupPose(Body body, boolean alert, float stride, float amount, float age) {
            active = shapes.get(body);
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
            if (active.hasChild("tail")) active.getChild("tail").yRot = (alert ? .48f : .22f) * flap;
            boolean flying = body == Body.BAT || body == Body.MOTH || body == Body.GLIDER;
            active.y = flying ? -.8f + .6f * flap : 0;
            active.zRot = body == Body.RAY || flying ? .06f * flap : 0;
            if (active.hasChild("ear1")) {
                active.getChild("ear1").zRot = alert ? .12f : .27f + .09f * flap;
                active.getChild("ear-1").zRot = -active.getChild("ear1").zRot;
            }
        }

        @Override public void renderToBuffer(PoseStack pose, VertexConsumer buffer, int light, int overlay, int color) {
            active.render(pose, buffer, light, overlay, color);
        }
    }
}
