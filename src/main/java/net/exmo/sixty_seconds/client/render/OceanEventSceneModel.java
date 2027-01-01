package net.exmo.sixty_seconds.client.render;

import net.exmo.sixty_seconds.entity.*;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.geom.*;
import net.minecraft.client.model.geom.builders.*;
import com.mojang.blaze3d.vertex.*;

/** 连续截面船壳与分件上层结构；二十种场景共用有限材质图集。 */
public final class OceanEventSceneModel extends EntityModel<OceanEventVesselEntity> {
    private final ModelPart root,detail; private final boolean ship;private boolean signalOn;
    private static final RescueBoatHull HULL=new RescueBoatHull();
    public OceanEventSceneModel(ModelPart root,boolean ship) {this.root=root;this.ship=ship;detail=root.getChild("detail");}
    public ModelPart root() {return root;}
    public void detail(boolean visible) {detail.visible=visible;}
    private static final class Builder {
        final MeshDefinition mesh=new MeshDefinition();
        final PartDefinition root=mesh.getRoot(),body=root.addOrReplaceChild("body",CubeListBuilder.create(),PartPose.offset(0,24,0));
        final PartDefinition detail=root.addOrReplaceChild("detail",CubeListBuilder.create(),PartPose.offset(0,24,0));
        PartDefinition target=body;
        int seq;
        void fine(boolean value) {target=value?detail:body;}
        void box(int m,float x,float y,float z,float w,float h,float d) {box(m,x,y,z,w,h,d,0,0,0);}
        void box(int m,float x,float y,float z,float w,float h,float d,float rx,float ry,float rz) {
            target.addOrReplaceChild("p"+seq++,CubeListBuilder.create().texOffs(8+m%4*128,8+m/4*128)
                    .addBox(-w/2,-h/2,-d/2,w,h,d),PartPose.offsetAndRotation(x,-y,z,rx,ry,rz));
        }
        void beam(int m,float x,float y,float z,float a,float b,float c,float thickness) {
            float dx=a-x,dy=b-y,dz=c-z,length=(float)Math.sqrt(dx*dx+dy*dy+dz*dz);
            box(m,(x+a)/2,(y+b)/2,(z+c)/2,thickness,length,thickness,
                    (float)Math.atan2(Math.sqrt(dx*dx+dz*dz),dy),(float)Math.atan2(-dx,-dz),0);
        }
        void ring(int m,float x,float y,float z,float radius,float thickness,boolean vertical) {
            for(int i=0;i<12;i++) {
                double a=i*Math.PI/6,b=(i+1)*Math.PI/6;
                float u=(float)Math.sin(a)*radius,v=(float)Math.cos(a)*radius;
                float s=(float)Math.sin(b)*radius,t=(float)Math.cos(b)*radius;
                if(vertical) beam(m,x+u,y+v,z,x+s,y+t,z,thickness);
                else beam(m,x+u,y,z+v,x+s,y,z+t,thickness);
            }
        }
        void fittings(boolean combat) {
            for(int s:new int[]{-1,1}) {
                for(int i=0;i<4;i++) {
                    float z=-12+i*10,x=s*(i==0?6.1F:7.7F);
                    box(4,x,7.3F,z,.3F,4.3F,.3F);
                    if(i<3) beam(4,x,9.3F,z,s*7.7F,9.3F,z+10,.25F);
                }
                beam(4,s*6.1F,9.3F,-12,s*2,9.8F,-22,.25F);
                fine(true);
                for(float z:new float[]{-14,19}) {
                    float x=s*(z<0?5:7.1F);
                    box(4,x,5.5F,z,1.2F,.25F,.65F);box(4,x,5.9F,z,.4F,.7F,.4F);box(4,x,6.2F,z,2,.3F,.4F);
                }
                for(float z:new float[]{-5,15}) {
                    box(3,s*8.8F,3.8F,z,1.1F,3.4F,1.5F,0,0,s*.15F);
                    beam(9,s*8.1F,6,z,s*8.8F,5,z,.18F);
                }
                if(!combat) {ring(8,s*6.9F,11.3F,9,1.9F,.65F,true);box(14,s*6.9F,11.3F,8.9F,3.8F,.5F,.25F);}
                fine(false);
            }
            box(2,0,4.65F,-15,5.4F,.3F,4.4F);box(0,0,4.9F,-15,5,.3F,4);
            fine(true);for(int s:new int[]{-1,1}) box(4,s*1.5F,5.1F,-13.3F,.7F,.3F,.6F);
            box(4,0,5.2F,-16,1.2F,.25F,.4F);
            for(int i=0;i<4;i++) box(4,-4+i*.6F,4.75F,-4,.3F,.15F,2.6F);
            fine(false);
        }
        void mast(float z) {
            box(4,0,19,z,.7F,27,.7F);box(6,0,32,z,1.8F,1.5F,1.8F);box(4,0,27,z,10,.45F,.45F);
            box(15,3.5F,26,z,5.5F,4,.2F);
            fine(true);beam(4,-5,14,z,0,29,z,.16F);beam(4,5,14,z,0,29,z,.16F);
            for(int i=0;i<5;i++) box(4,0,13+i*2,z-.5F,1.8F,.2F,.5F);
            var old=target;
            target=detail.addOrReplaceChild("radar",CubeListBuilder.create(),PartPose.offset(0,-30,z));
            box(10,0,0,0,7,.6F,1.2F);box(2,0,-.5F,0,1,1,1);target=old;fine(false);
        }
        void crate(float x,float z) {
            box(9,x,7,z,5,4,5);
            fine(true);
            for(int s:new int[]{-1,1}) {box(4,x+s*1.7F,7,z,.35F,4.2F,5.3F);box(4,x,7,z+s*1.7F,5.3F,4.2F,.35F);}
            box(14,x,7.1F,z-2.7F,2,1.6F,.15F);fine(false);
        }
        void engine(float x) {
            box(2,x,7.8F,23.5F,3.2F,5,3);box(4,x,3.5F,24,1,5,1);
            box(4,x,1.5F,25,4,.7F,.7F);box(7,x,9.3F,25.1F,2,.6F,.2F);
            box(0,x,10.5F,23.5F,2.9F,.65F,2.8F);
            fine(true);for(int i=0;i<4;i++) box(3,x,9-i*.5F,25.1F,2.2F,.22F,.2F);
            ring(4,x,1.5F,25.5F,1,.18F,true);box(2,x,1.5F,25.6F,2.1F,.24F,.22F,0,0,.65F);
            beam(3,x,5,22,x-1,6.5F,20,.3F);fine(false);
        }
        void cabin(boolean armed) {
            // 舱板只保留下半部；窗框、后门和内部驾驶设备各自独立。
            box(0,0,7,5,12,4.5F,12);box(10,0,14,5,13,.8F,13);
            box(2,0,13.45F,5,12.6F,.3F,12.6F);
            for(int s:new int[]{-1,1}) {
                box(0,s*5.8F,11.4F,5,.45F,5.1F,11.8F);
                box(5,s*6.04F,11.5F,3,.15F,3.3F,7);
                for(int i=0;i<3;i++) box(4,s*6.16F,11.6F,-.6F+i*3.55F,.22F,4.1F,.22F);
                box(4,s*6.16F,9.6F,3,.22F,.22F,7.3F);box(4,s*6.16F,13.6F,3,.22F,.22F,7.3F);
                box(0,s*4.6F,8.3F,11,2.3F,6.5F,.4F);
                fine(true);box(4,s*5.3F,8.4F,11.3F,.7F,.22F,.3F);
                box(4,s*6.4F,7.8F,8,.3F,.3F,1.3F);
                for(float y:new float[]{6.2F,9.7F}) box(4,s*6.3F,y,10.5F,.35F,.7F,.35F);
                fine(false);
            }
            box(5,0,11.5F,-1.15F,11.2F,3.4F,.18F,-.12F,0,0);
            for(int s:new int[]{-1,0,1}) box(4,s*5.6F,11.5F,-1.3F,.25F,4,.3F,-.12F,0,0);
            box(4,0,9.7F,-1.3F,11.5F,.25F,.3F);box(4,0,13.3F,-1,11.5F,.25F,.3F);
            box(2,-2,6,6,3.1F,1.2F,3);box(3,-2,8,7.2F,3.1F,3.5F,.7F,-.12F,0,0);
            box(12,0,9,2,9,1.3F,2.2F);
            fine(true);ring(4,-2,10.1F,3.3F,1,.18F,true);beam(4,-2,9,2.2F,-2,10.1F,3.3F,.3F);
            for(int i=0;i<3;i++) {box(2,i*1.7F,9.8F,2,1.2F,.15F,.8F);box(6,i*1.7F,9.9F,2,.55F,.12F,.45F);}
            box(4,3.6F,10,2.4F,.2F,1.2F,.2F,0,0,-.3F);
            for(int s:new int[]{-1,1}) {
                beam(2,s*2.5F,10,-1.5F,s*3.7F,12.5F,-1.2F,.12F);
                box(2,s*3.6F,12.4F,-1.3F,1.6F,.12F,.15F,0,0,-.2F);
            }
            box(2,1.5F,14.5F,6,3,.5F,2.6F);
            for(int i=0;i<4;i++) box(4,.5F+i*.65F,14.8F,6,.25F,.18F,2.2F);
            fine(false);
            if(armed) {box(2,0,6.3F,-8,10,2.5F,.65F,.1F,0,0);for(int s:new int[]{-1,1}) box(0,s*5.6F,7.6F,-6,2,4,.45F,0,s*.4F,0);}
            box(6,-6,14.7F,1,.9F,.6F,1);box(7,6,14.7F,1,.9F,.6F,1);
        }
        void platform() {
            for(int i=-2;i<=2;i++) box(9,i*5,1,0,4.8F,2,26);
            for(int s:new int[]{-1,1}) {box(3,s*9,-1,0,5,3,25);box(4,s*12,4,0,.6F,6,.6F);}
            fine(true);for(int s:new int[]{-1,1}) for(int i=-1;i<=1;i++) box(4,s*9,1,i*8,5.3F,.2F,.6F);fine(false);
        }
        void buoy(boolean beacon) {
            for(int i=0;i<12;i++) {
                float a=i*(float)Math.PI/6;
                box(8,(float)Math.sin(a)*4,3,(float)Math.cos(a)*4,2.3F,5,1.2F,0,a,0);
            }
            for(int s:new int[]{-1,1}) {beam(4,s*3,5,0,s*1,13,0,.4F);beam(4,0,5,s*3,0,13,s*1,.4F);}
            box(4,0,13,0,3.8F,.6F,3.8F);box(6,0,15,0,2.5F,2.5F,2.5F);box(2,0,16.5F,0,3.5F,.4F,3.5F);
            if(beacon) {box(4,0,24,0,.5F,18,.5F);box(15,2,28,0,4,4,.2F);}
            box(14,0,10,-2.1F,2.6F,3,.2F);
            fine(true);ring(4,0,7,0,2.8F,.2F,false);box(2,0,-.7F,0,1,3,1);
            if(beacon) {box(12,0,18,-1,5,.3F,3,.25F,0,0);for(int i=0;i<4;i++) box(5,-1.8F+i*1.2F,18.2F,-1,.85F,.2F,2.5F,.25F,0,0);}
            fine(false);
        }
    }
    public static LayerDefinition create(OceanSceneKind kind) {
        var b=new Builder();
        if(kind.ship) {
            b.fittings(kind==OceanSceneKind.PIRATE_SKIFF || kind==OceanSceneKind.RAIDER || kind==OceanSceneKind.FLAGSHIP);
            switch(kind) {
                case PIRATE_SKIFF -> {
                    b.mast(-2);b.crate(0,12);b.engine(0);b.box(9,0,6,5,14,.7F,3);b.box(12,0,8,2,4,3,2);
                    b.fine(true);for(int s:new int[]{-1,1}) b.beam(9,s*7,7,5,s*12,3,-4,.35F);b.fine(false);
                }
                case RAIDER -> {b.cabin(true);b.engine(-4);b.engine(4);b.crate(0,-13);}
                case FLAGSHIP -> {
                    b.cabin(true);b.mast(8);b.engine(-4);b.engine(4);b.crate(-4,-12);b.crate(4,-12);b.box(0,0,16,8,11,2,7);
                    for(int s:new int[]{-1,1}) {b.box(4,s*5.7F,18.7F,8,.3F,3.4F,.3F);b.box(4,s*5.7F,20.4F,8,.3F,.3F,8);}
                }
                case TRANSPORT -> {b.cabin(false);for(int s:new int[]{-1,1}) {b.crate(s*4,-12);b.crate(s*4,-5);}b.engine(0);}
                case MERCHANT -> {
                    for(int s:new int[]{-1,1}) {b.box(4,s*6,12,2,.5F,15,.5F);b.crate(s*3,-9);}
                    for(int s:new int[]{-1,1}) b.box(13,s*3.5F,20,2,7.1F,.45F,17,0,0,s*.14F);
                    b.engine(0);b.box(9,0,10,4,10,.8F,5);b.box(15,0,16,-6.6F,9,2.2F,.25F);
                    for(int i=0;i<4;i++) b.box(i%2==0?12:8,-3.3F+i*2.2F,10.9F,4,1.6F,1,2);
                    b.box(3,0,8,13,4,3,2);
                }
                case LAB -> {
                    b.cabin(false);b.mast(10);b.box(10,0,6,-9,10,1,9);b.box(12,0,9,-9,8,4.5F,6);b.box(5,0,10,-12.15F,5.5F,2,.2F);b.engine(0);
                    b.fine(true);for(int i=0;i<3;i++) {b.box(10,-2.3F+i*2.3F,12,-9,1.5F,2,1.5F);b.box(7,-2.3F+i*2.3F,13.1F,-9,1.1F,.3F,1.1F);}
                    b.box(14,0,8,-12.3F,2,.7F,.1F);b.fine(false);
                }
                case WRECK -> {b.box(0,2,6,5,9,4,9,0,.3F,.15F);b.box(4,-4,10,-7,.4F,14,.4F,0,0,.35F);b.crate(2,-12);}
                default -> {
                    b.cabin(false);b.mast(12);b.engine(0);b.crate(0,-12);
                    b.beam(4,6,6,-4,6,21,-4,.65F);b.beam(4,6,21,-4,0,21,-15,.65F);b.beam(4,6,15,-4,0,21,-15,.4F);
                    b.beam(9,0,21,-15,0,11,-15,.2F);b.ring(4,0,10,-15,.8F,.25F,true);
                }
            }
        } else switch(kind) {
            case ARROW -> {
                b.buoy(true);
                b.beam(14,0,36,8,0,36,-13,1.6F);
                b.beam(14,0,36,-13,-6,36,-6,1.6F);
                b.beam(14,0,36,-13,6,36,-6,1.6F);
                b.fine(true);b.box(4,0,35,0,2,.5F,16);b.fine(false);
            }
            case CARCASS -> {
                b.beam(0,0,3,-28,0,3,28,2);
                for(int z=-20;z<=20;z+=8) for(int s:new int[]{-1,1}) {
                    b.beam(0,0,3,z,s*14,10,z,1.5F);
                    b.beam(0,s*14,10,z,s*10,23,z,1.3F);
                    b.fine(true);b.beam(0,s*10,23,z,s*6,27,z,1);b.fine(false);
                }
                b.box(1,0,5,-29,11,7,9);b.crate(0,0);
                b.fine(true);for(int z=-16;z<=16;z+=8) b.box(2,7,2,z,5,1,4);b.fine(false);
            }
            case BUOY,BEACON -> b.buoy(kind==OceanSceneKind.BEACON);
            case LIFERAFT -> {
                b.platform();for(int s:new int[]{-1,1}) {b.box(8,s*13,3,0,4,5,27);b.box(8,0,3,s*13,27,5,4);}
                for(int s:new int[]{-1,1}) {
                    b.beam(4,s*10,3,8,s*8,15,0,.4F);b.beam(4,s*8,15,0,s*10,3,-8,.4F);
                    b.box(13,s*4.5F,14,0,9.4F,.4F,19,0,0,s*.25F);
                    b.fine(true);for(int i=-1;i<=1;i++) b.box(14,s*15.1F,3,i*8,.2F,1,2);b.fine(false);
                }
                b.crate(0,5);b.box(7,0,2,-7,7,.5F,4);
            }
            case CONTAINER -> {
                b.platform();b.box(0,0,9,0,23,14,20);
                for(int i=-4;i<=4;i++) b.box(4,i*2.5F,9,-10.2F,.4F,13,.35F);
                for(int s:new int[]{-1,1}) {b.box(4,s*6,9,-10.6F,.5F,12,.5F);b.box(9,s*6,9,-11.1F,1.4F,.7F,.4F);}
                for(int s:new int[]{-1,1}) {
                    b.box(4,0,s<0?2.2F:15.8F,0,23.7F,.7F,20.7F);
                    for(int i=-4;i<=4;i++) b.box(0,s*11.7F,9,i*2,.45F,12,1);
                    b.box(4,s*11.4F,9,-10.25F,.7F,14.7F,.7F);
                    b.fine(true);for(int i=0;i<3;i++) b.box(4,s*6,4+i*5,-10.8F,1.2F,.5F,.55F);b.fine(false);
                }
                b.box(2,0,9,-10.3F,.2F,13,.2F);b.box(15,-5,11,-10.4F,5,2,.18F);
            }
            case MINE -> {
                for(int i=0;i<8;i++) {float a=i*(float)Math.PI/4;b.box(2,(float)Math.sin(a)*3.5F,5,(float)Math.cos(a)*3.5F,3.2F,7,2.2F,0,a,0);}
                b.box(2,0,5,0,6,10,6);
                for(int s:new int[]{-1,1}) {b.box(4,s*7,5,0,5,.8F,.8F);b.box(4,0,5,s*7,.8F,.8F,5);}
                b.box(4,0,12,0,1,5,1);b.box(7,0,15,0,1.6F,1.2F,1.6F);b.box(8,0,3,-5.2F,4,2,.3F);
            }
            case DRONE -> {
                b.box(0,0,9,0,7,3,10);b.box(2,0,7,0,4,2,5);
                for(int s:new int[]{-1,1}) for(int t:new int[]{-1,1}) {
                    b.beam(4,s*2,9,t*3,s*10,9,t*9,.8F);b.box(2,s*10,9.5F,t*9,2,2,2);
                    var old=b.target;b.target=b.body.addOrReplaceChild("rotor"+s+"_"+t,CubeListBuilder.create(),PartPose.offset(s*10,-11,t*9));
                    b.box(3,0,0,0,9,.2F,.7F);b.box(4,0,.2F,0,.7F,.5F,.7F);b.target=old;
                }
                for(int s:new int[]{-1,1}) {b.box(4,s*3,4,0,.3F,4,.3F);b.box(3,s*3,2,0,.5F,.4F,9);}
                b.box(4,0,6,-3,3,2,2);b.box(5,0,6,-4.1F,1.4F,1.4F,.4F);b.box(7,0,9,-5.2F,.7F,.7F,.2F);
            }
            case CAGE -> {
                b.platform();
                for(int s:new int[]{-1,1}) for(int i=-2;i<=2;i++) {b.box(4,s*11,11,i*5,.4F,19,.4F);b.box(4,i*5,11,s*11,.4F,19,.4F);}
                b.box(4,0,21,0,23,.7F,23);b.crate(0,0);
                for(int s:new int[]{-1,1}) for(int y:new int[]{3,12}) {b.box(4,0,y,s*11,22,.5F,.5F);b.box(4,s*11,y,0,.5F,.5F,22);}
                b.box(2,0,10.5F,-11.3F,7.8F,16.8F,.25F);b.box(4,0,10.5F,-11.5F,7.3F,.5F,.35F);
                b.box(11,2,10,-11.8F,1.4F,2,.5F);b.fine(true);b.ring(4,0,23,0,1.3F,.3F,true);b.fine(false);
            }
            case THERMAL -> {
                b.platform();b.box(4,0,10,0,9,16,9);
                for(int s:new int[]{-1,1}) {b.box(8,s*7,7,0,5,8,5);b.box(4,s*7,12,0,.8F,4,.8F);}
                b.box(7,0,14,-4.7F,5,4,.3F);b.box(6,0,14,-4.95F,3,2,.3F);b.mast(10);
                b.box(2,0,18.3F,0,10,.7F,10);b.box(4,0,21,0,2,6,2);b.box(2,0,24,0,3,.6F,3);
                b.fine(true);b.ring(7,5,12,-1,1.6F,.3F,true);b.box(4,5,12,-1,3.2F,.2F,.25F);
                b.box(14,0,9,-4.7F,2.2F,1.8F,.2F);b.box(2,0,9,-4.85F,.2F,1.4F,.2F,0,0,-.5F);b.fine(false);
            }
            case SIGNAL -> {b.platform();b.mast(0);b.box(2,0,6,0,9,7,7);b.box(5,0,8,-3.6F,5,3,.3F);}
            case FAUNA -> {
                b.platform();b.ring(9,0,3,0,6,1,false);b.ring(9,0,3.8F,0,5,.7F,false);
                for(int i=-1;i<=1;i++) b.box(14,i*2.5F,3.3F,0,1.6F,2,2);
                b.fine(true);for(int i=0;i<5;i++) b.box(12,-8+i*1.1F,2.2F,7,1,.25F,8,0,i*.2F,0);b.fine(false);
            }
            default -> {
                b.platform();b.crate(-5,-4);b.crate(4,5);
                if(kind==OceanSceneKind.PLATFORM) {for(int s:new int[]{-1,1}) b.box(4,s*10,9,8,.4F,15,.4F);b.box(13,0,17,0,25,.6F,25);}
            }
        }
        var mechanism=b.root.addOrReplaceChild("mechanism",CubeListBuilder.create(),PartPose.offset(0,24,0));
        b.root.addOrReplaceChild("signal",CubeListBuilder.create().texOffs(392,136).addBox(-2,-50,-2,4,4,4),PartPose.offset(0,24,0));
        mechanism.addOrReplaceChild("cargo",CubeListBuilder.create().texOffs(8,8).addBox(-3,-12,-3,6,5,6),PartPose.ZERO);
        mechanism.addOrReplaceChild("valve",CubeListBuilder.create().texOffs(8+4*0,8+128).addBox(-2,-1,-.3F,4,2,.6F),PartPose.offset(0,-8,-5));
        mechanism.addOrReplaceChild("seals",CubeListBuilder.create().texOffs(8+128,8+256)
                .addBox(-5,-10,-4.5F,.35F,9,9).addBox(4.65F,-10,-4.5F,.35F,9,9),PartPose.ZERO);
        return LayerDefinition.create(b.mesh,512,512);
    }
    public void objectives(OceanEventVesselEntity e) {
        signalOn=e.signalOn();
        var mechanism=root.getChild("mechanism");
        mechanism.getChild("cargo").y=-e.mechanismOffset()*8;
        mechanism.getChild("valve").zRot=(3-e.pressure())*1.2F;
        mechanism.getChild("seals").visible=e.objectiveStep()<2;
        mechanism.visible=e.node()==0 && e.sceneKind()!=OceanSceneKind.FAUNA;
    }
    public void animate(OceanSceneKind kind,float age) {
        if(detail.hasChild("radar")) detail.getChild("radar").yRot=age*.025F;
        if(kind==OceanSceneKind.DRONE) for(int s:new int[]{-1,1}) for(int t:new int[]{-1,1})
            root.getChild("body").getChild("rotor"+s+"_"+t).yRot=age*.9F*s*t;
    }
    @Override public void setupAnim(OceanEventVesselEntity e,float swing,float amount,float age,float yaw,float pitch) {animate(e.sceneKind(),age);}
    @Override public void renderToBuffer(PoseStack pose,VertexConsumer out,int light,int overlay,int color) {
        var signal=root.getChild("signal");signal.visible=false;
        root.render(pose,out,light,overlay,color);if(ship) HULL.render(pose,out,light,overlay,color);
        if(signalOn) {signal.visible=true;signal.render(pose,out,net.minecraft.client.renderer.LightTexture.FULL_BRIGHT,overlay,color);signal.visible=false;}
    }
}
