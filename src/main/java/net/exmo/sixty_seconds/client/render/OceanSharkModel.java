package net.exmo.sixty_seconds.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.exmo.sixty_seconds.client.model.CreatureAtlas;
import net.exmo.sixty_seconds.entity.OceanSharkEntity;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.*;
import net.minecraft.util.Mth;

/** 从吻部到尾柄逐段收窄。胸鳍、上下尾叶和齿列跟随各自的关节。 */
public class OceanSharkModel extends EntityModel<OceanSharkEntity> {
    private final ModelPart[] forms = new ModelPart[OceanSharkEntity.Variant.values().length];
    private ModelPart body;

    public OceanSharkModel(ModelPart root) {
        for (var v : OceanSharkEntity.Variant.values()) forms[v.ordinal()] = root.getChild(v.name());
        body = forms[0];
    }

    private static PartDefinition joint(PartDefinition p, String name, float x, float y, float z) {
        return p.addOrReplaceChild(name, CubeListBuilder.create(), PartPose.offset(x, y, z));
    }

    public static LayerDefinition create() {
        var mesh = new MeshDefinition();
        for (var v : OceanSharkEntity.Variant.values()) sculpt(mesh.getRoot(), v);
        return CreatureAtlas.layer(mesh);
    }

    private static void sculpt(PartDefinition root, OceanSharkEntity.Variant variant) {
        var a = new CreatureAtlas();
        boolean hammer = variant == OceanSharkEntity.Variant.HAMMERHEAD;
        boolean giant = variant == OceanSharkEntity.Variant.MEGALODON;
        int r = switch (variant) {
            case REEF_SHARK, HAMMERHEAD -> 3;
            case MEGALODON -> 5;
            default -> 4;
        };
        int nose = switch (variant) {
            case TIGER_SHARK -> 7;
            case HAMMERHEAD -> 6;
            case REEF_SHARK -> 10;
            default -> 9;
        };
        var body = joint(root, variant.name(), 0, 16, 0);
        a.detail(body,"back",0,0,-3,2*r,2*r,16,0,0,0);
        a.detail(body,"belly",0,r-.3f,-3,2*r-2,2,14,0,0,0);
        a.detail(body,"peduncle",0,0,8,2*r-1,2*r-1,7,0,0,0);
        var head = joint(body,"head",0,0,-10);
        a.detail(head,"skull",0,-.5f,-3,r*2-1,r*2-1,7,0,0,0);
        a.detail(head,"snout",0,-1,-nose+2,r*2-2,3,6,-.09f,0,0);
        if (hammer) a.detail(head,"hammer",0,-1,-7,18,3,4,0,0,0);
        a.detail(head,"mouth",0,1,-nose+2,2*r-1,1,5,0,0,0);
        var jaw = joint(head,"jaw",0,1,-1);
        a.detail(jaw,"jaw",0,1,-nose*.45f,2*r-2,2,nose-1,0,0,0);
        for (int i=1-r; i<r; i+=2) {
            a.detail(head,"fang",i,1.5f,-nose,1,giant?3:1,1,0,0,0);
            a.detail(jaw,"fang",i+.3f,0,-nose+1,1,giant?2:1,1,0,0,0);
        }
        for (int i=0; i<3; i++) {
            a.detail(body,"dorsal",0,-r-1-2*i,-1+i,1,3,7-2*i,-.33f,0,0);
        }
        a.detail(body,"fin",0,-r,9,1,3,3,-.48f,0,0);
        for (int s : new int[]{-1,1}) {
            a.detail(head,"eye",s*(hammer?8.5f:r-.6f),-1,hammer?-8:-5,2,2,2,0,0,0);
            for (int i=0; i<4; i++) a.detail(body,"gill",s*r,0,-10+i*1.4f,1,r+1,1,.19f,0,0);
            var fin = joint(body,s<0?"right":"left",s*(r-1),r-2,-5);
            for (int i=0; i<3; i++) a.detail(fin,"pectoral",s*(2+3*i),0,i*2,4,1,6-2*i,0,-s*.31f,0);
            a.detail(body,"fin",s*r,r-2,7,3,1,5,0,-s*.46f,s*.22f);
            if (giant) a.detail(body,"plate",s*4,-3,-3,4,3,12,-.15f,0,s*.55f);
        }
        var tail = joint(body,"tail",0,0,11);
        a.detail(tail,"tail",0,0,3,r,r+1,8,0,0,0);
        var fin = joint(tail,"fluke",0,0,6);
        a.detail(fin,"caudal",0,0,2,2,6,4,0,0,0);
        for (int s : new int[]{-1,1}) {
            a.detail(fin,"caudal",0,s*4,4,1,7,4,s*.48f,0,0);
            a.detail(fin,"tip",0,s*7,6,1,s<0?7:3,2,s*.48f,0,0);
        }
    }

    @Override public void setupAnim(OceanSharkEntity entity, float stride, float amount, float age, float yaw, float pitch) {
        setupPose(entity.getVariant(), stride, amount, age, yaw, pitch, entity.hurtTime);
    }

    /** 动画姿态单独计算，供客户端和离线美术检查共用。 */
    public void setupPose(OceanSharkEntity.Variant variant, float stride, float amount, float age,
                          float yaw, float pitch, int hurtTicks) {
        body = forms[variant.ordinal()];
        float t = age*.26f;
        body.yRot = Mth.sin(t)*.06f;
        var tail = body.getChild("tail");
        tail.yRot = Mth.sin(t-.7f)*.29f;
        tail.getChild("fluke").yRot = Mth.sin(t-1.2f)*.38f;
        body.getChild("left").zRot = .29f+.16f*Mth.sin(t);
        body.getChild("right").zRot = -body.getChild("left").zRot;
        var head = body.getChild("head");
        head.yRot = Mth.clamp(yaw,-65,65)*.005f;
        head.xRot = pitch*.005f;
        head.getChild("jaw").xRot = .16f + .04f*Mth.sin(t) + (hurtTicks>0 ? .25f : 0) + attackTime*.35f;
    }

    @Override public void renderToBuffer(PoseStack pose, VertexConsumer buffer, int light, int overlay, int color) {
        body.render(pose, buffer, light, overlay, color);
    }
}
