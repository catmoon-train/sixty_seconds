package net.exmo.sixty_seconds.client.render;

import net.exmo.sixty_seconds.entity.PirateRole;
import net.exmo.sixty_seconds.entity.SixtySecondsNpcEntity;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.*;
import net.minecraft.client.model.geom.builders.*;
import java.util.*;

/** 自有分件服装共用人形骨架；预览导出同一套实际网格。 */
public final class SixtySecondsNpcModel extends HumanoidModel<SixtySecondsNpcEntity> {
    private final Map<String,ModelPart> gear=new LinkedHashMap<>();
    private static final String[] NAMES={"head_cap","head_brim","head_wrap","head_mask","head_goggles",
            "coat","vest","pack","bedroll","belt","pouches","sash","lifejacket","pauldron","radio","ammo","rope","medic"};
    public SixtySecondsNpcModel(ModelPart root) {
        super(root);
        for(String name:NAMES) gear.put(name,(name.startsWith("head_")?head:body).getChild(name));
    }
    private static CubeListBuilder cube(int m,float x,float y,float z,float w,float h,float d) {
        return CubeListBuilder.create().texOffs(4+m%4*64,4+m/4*64).addBox(x,y,z,w,h,d);
    }
    private static void part(PartDefinition p,String n,int m,float x,float y,float z,float w,float h,float d) {
        p.addOrReplaceChild(n,cube(m,x,y,z,w,h,d),PartPose.ZERO);
    }
    public static LayerDefinition createLayer() {
        var mesh=new MeshDefinition(); var root=mesh.getRoot();
        var head=root.addOrReplaceChild("head",cube(0,-4,-8,-4,8,8,8),PartPose.ZERO);
        root.addOrReplaceChild("hat",CubeListBuilder.create(),PartPose.ZERO);
        var body=root.addOrReplaceChild("body",cube(1,-4,0,-2,8,12,4),PartPose.ZERO);
        var ra=root.addOrReplaceChild("right_arm",cube(1,-3,-2,-2,4,8,4),PartPose.offset(-5,2,0));
        var la=root.addOrReplaceChild("left_arm",cube(1,-1,-2,-2,4,8,4),PartPose.offset(5,2,0));
        part(ra,"hand",0,-3,6,-2,4,4,4); part(la,"hand",0,-1,6,-2,4,4,4);
        part(ra,"cuff",3,-3.15F,5,-2.15F,4.3F,1.3F,4.3F);
        part(la,"cuff",3,-1.15F,5,-2.15F,4.3F,1.3F,4.3F);
        for(int s:new int[]{-1,1}) {
            var leg=root.addOrReplaceChild(s<0?"right_leg":"left_leg",cube(2,-2,0,-2,4,9,4),PartPose.offset(s*1.9F,12,0));
            part(leg,"boot",10,-2.1F,8,-2.4F,4.2F,4,4.8F);
            part(leg,"sole",7,-2.15F,11.4F,-2.5F,4.3F,.65F,4.95F);
            for(int i=0;i<3;i++) part(leg,"lace"+i,8,-1.25F,8.5F+i*.65F,-2.5F,2.5F,.15F,.15F);
            part(leg,"knee",3,-1.55F,4,-2.25F,3.1F,2.1F,.4F);
        }
        part(head,"head_cap",1,-4.3F,-8.7F,-4.3F,8.6F,2.2F,8.6F);
        part(head.getChild("head_cap"),"band",3,-4.34F,-7.4F,-4.34F,8.68F,.6F,8.68F);
        part(head.getChild("head_cap"),"badge",9,-.7F,-8,-4.5F,1.4F,1.3F,.25F);
        part(head,"head_brim",3,-4.5F,-6.8F,-6.1F,9,.6F,10.5F);
        part(head,"head_wrap",8,-4.16F,-3.9F,-4.2F,8.32F,2.2F,8.4F);
        part(head.getChild("head_wrap"),"knot",8,3.9F,-3.4F,2.5F,1.1F,1.4F,1.4F);
        part(head.getChild("head_wrap"),"tail",8,4.1F,-2.2F,2.9F,.5F,3.4F,1.15F);
        var mask=head.addOrReplaceChild("head_mask",cube(7,-2.9F,-3.8F,-5.2F,5.8F,3.3F,1.6F),PartPose.ZERO);
        part(mask,"filter",4,-1.2F,-2.8F,-6.1F,2.4F,2.4F,1.1F);
        for(int s:new int[]{-1,1}) {
            part(mask,"vent"+s,2,s*2.3F-.65F,-2.9F,-5.75F,1.3F,2,.65F);
            part(mask,"strap"+s,3,s*4.15F-.15F,-4.5F,-3.4F,.3F,1.1F,6.5F);
        }
        var glasses=head.addOrReplaceChild("head_goggles",cube(3,-4.2F,-6.3F,-4.8F,8.4F,2.4F,.9F),PartPose.ZERO);
        for(int s:new int[]{-1,1}) part(glasses,"lens"+s,6,s*2.2F-1.4F,-5.95F,-5,2.8F,1.6F,.3F);
        part(body,"coat",1,-4.4F,8,-2.5F,8.8F,6.2F,5);
        var coat=body.getChild("coat");
        for(int s:new int[]{-1,1}) {
            part(coat,"lapel"+s,1,s*1.8F-1.1F,.2F,-2.7F,2.2F,5,.65F);
            part(coat,"pocket"+s,1,s*2.5F-1.1F,7.2F,-2.9F,2.2F,2.2F,.5F);
            part(coat,"flap"+s,8,s*2.5F-1.2F,7.1F,-3,2.4F,.5F,.55F);
        }
        for(int i=0;i<4;i++) part(coat,"button"+i,9,-.25F,2+i*2,-2.95F,.5F,.5F,.25F);
        part(body,"vest",3,-4.25F,.4F,-2.45F,8.5F,8.5F,4.9F);
        var vest=body.getChild("vest");
        for(int s:new int[]{-1,1}) {
            part(vest,"panel"+s,2,s*2.2F-1.7F,1.1F,-2.75F,3.4F,5.8F,.5F);
            part(vest,"seam"+s,8,s*2.2F-1.65F,6.4F,-2.9F,3.3F,.2F,.15F);
        }
        var pack=body.addOrReplaceChild("pack",cube(3,-3.5F,1.7F,2.2F,7,8,3.4F),PartPose.ZERO);
        part(pack,"flap",8,-3.7F,1.5F,2.3F,7.4F,2.4F,3.7F);
        for(int s:new int[]{-1,1}) {
            part(pack,"fastener"+s,4,s*2.2F-.45F,3.5F,5.7F,.9F,1.2F,.35F);
            part(pack,"sidepocket"+s,8,s*4-.7F,5.2F,2.9F,1.4F,3.3F,2.4F);
        }
        for(int s:new int[]{-1,1}) part(pack,"strap"+s,3,s*2.7F-.5F,.2F,-2.6F,1,10,5.3F);
        part(body,"bedroll",8,-4,9.8F,2.7F,8,2.6F,3);
        part(body,"belt",3,-4.6F,9.7F,-2.65F,9.2F,1.3F,5.3F);
        part(body.getChild("belt"),"clasp",4,-.85F,9.8F,-2.9F,1.7F,1.1F,.4F);
        var pouch=body.addOrReplaceChild("pouches",CubeListBuilder.create(),PartPose.ZERO);
        for(int s:new int[]{-1,1}) {
            part(pouch,"bag"+s,3,s*4.4F-1,8,-1.5F,2,3.5F,3.3F);
            part(pouch,"buckle"+s,4,s*4.4F-.35F,8.4F,-1.8F,.7F,.6F,.3F);
        }
        body.addOrReplaceChild("sash",cube(5,-.6F,-.8F,-2.8F,1.2F,12.5F,.5F),PartPose.rotation(0,0,-.48F));
        var life=body.addOrReplaceChild("lifejacket",CubeListBuilder.create(),PartPose.ZERO);
        for(int s:new int[]{-1,1}) {
            part(life,"float"+s,5,s*2.25F-1.6F,1,-3.5F,3.2F,7.5F,1.6F);
            part(life,"reflect"+s,14,s*2.25F-.7F,2.1F,-3.7F,1.4F,1,.3F);
            for(int i=0;i<2;i++) part(life,"strap"+s+"_"+i,3,s*2.25F-1.65F,4.3F+i*2.4F,-3.72F,3.3F,.55F,.22F);
        }
        part(body,"pauldron",4,-7,-.9F,-2.7F,4,2.8F,5.4F);
        var radio=body.addOrReplaceChild("radio",cube(7,2.3F,2,-3.3F,2,3,1.2F),PartPose.ZERO);
        part(radio,"aerial",4,3,0,-3,.25F,2.6F,.25F);
        var ammo=body.addOrReplaceChild("ammo",CubeListBuilder.create(),PartPose.ZERO);
        for(int i=0;i<5;i++) part(ammo,"round"+i,9,-3.6F+i*1.4F,5,-3.1F,.6F,2.3F,.65F);
        var rope=body.addOrReplaceChild("rope",CubeListBuilder.create(),PartPose.ZERO);
        for(int i=0;i<5;i++) part(rope,"coil"+i,8,3.1F,4+i*.65F,1.8F,2,.4F,3.4F);
        part(body,"medic",14,-1.5F,3,-3,3,3,.4F);
        var medic=body.getChild("medic");part(medic,"vertical",15,-.35F,3.4F,-3.25F,.7F,2.2F,.1F);
        part(medic,"horizontal",15,-1.1F,4.15F,-3.26F,2.2F,.7F,.1F);
        return LayerDefinition.create(mesh,256,256);
    }
    public void wardrobe(int variant,PirateRole role,int style,boolean distant) {
        gear.values().forEach(p->p.visible=false); show("belt","pouches");
        switch(variant) {
            case 0 -> show("coat","pack","head_cap","head_brim","sash");
            case 1 -> show("vest","head_cap","pauldron","radio","ammo");
            case 2 -> show("vest","head_wrap","pauldron","sash");
            case 3 -> show("coat","pack","bedroll","head_brim","head_cap");
            case 4 -> {
                show("lifejacket","rope");
                switch(role) {
                    case HELMSMAN -> show("head_cap","head_goggles","radio");
                    case BOARDER -> show("head_wrap","pauldron");
                    case SPEARMAN -> show("head_wrap","sash");
                    case CROSSBOWMAN,GUNSLINGER -> show("head_cap","ammo");
                    case SHOTGUNNER,RIFLEMAN -> show("vest","ammo","head_wrap","pauldron");
                    case GRENADIER -> show("vest","head_mask","head_goggles","pouches");
                    case CAPTAIN -> show("coat","head_cap","head_brim","radio","sash");
                    default -> show("head_wrap");
                }
            }
            default -> {}
        }
        if(style==1 && variant!=4) show("head_goggles");
        if(style==2 && variant==3) show("medic");
        if(distant) for(String key:new String[]{"pouches","radio","ammo","rope","bedroll","head_goggles"}) gear.get(key).visible=false;
    }
    private void show(String...names) { for(String n:names) gear.get(n).visible=true; }
    @Override public void setupAnim(SixtySecondsNpcEntity e,float swing,float amount,float age,float yaw,float pitch) {
        rightArmPose=e.getMainHandItem().isEmpty()?ArmPose.EMPTY:ArmPose.ITEM; leftArmPose=ArmPose.EMPTY;
        super.setupAnim(e,swing,amount,age,yaw,pitch);
        wardrobe(e.getVariant().id,e.pirateRole(),e.appearance(),
                e.distanceToSqr(net.minecraft.client.Minecraft.getInstance().gameRenderer.getMainCamera().getPosition())>32*32);
        if(e.aiming()) {
            rightArm.xRot=-1.35F+head.xRot; rightArm.yRot=head.yRot-.12F;
            leftArm.xRot=-1.2F+head.xRot; leftArm.yRot=head.yRot+.42F;
        }
        if(e.weaponState()==2) {rightArm.xRot=-.65F;leftArm.xRot=-1.2F;leftArm.yRot=.65F+(float)Math.sin(age*.35)*.15F;}
        if(e.weaponState()==3) {rightArm.xRot=-2.5F;rightArm.zRot=.3F;}
        if(e.weaponState()==4) {rightArm.xRot=-.8F+(float)Math.sin(age*.4)*.25F;leftArm.xRot=-.7F;}
    }
}
