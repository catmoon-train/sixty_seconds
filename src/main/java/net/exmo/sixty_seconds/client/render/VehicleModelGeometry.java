package net.exmo.sixty_seconds.client.render;

import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.*;

/** 使用 Mojang 模型 API；X 为宽度，Y 为离地高度，-Z 向前；保留原车 3.2 倍渲染比例。 */
final class VehicleModelGeometry {
    private final MeshDefinition mesh = new MeshDefinition();
    private final PartDefinition root = mesh.getRoot();
    private final PartDefinition body = root.addOrReplaceChild("body",CubeListBuilder.create(),PartPose.offset(0,24,0));
    private int sequence;
    private static final int PAINT=0, STRIPE=1, DARK=2, RUBBER=3, METAL=4, GLASS=5,
            LAMP=6, RED=7, ORANGE=8, DECK=9, WHITE=10, BRASS=11, SOLAR=12, SEAT=13, BLUE=14, MARK=15;

    static LayerDefinition create(boolean boat) {
        var g = new VehicleModelGeometry();
        if (boat) g.boat(); else g.rv();
        String[] names={"wheel_fl","wheel_fr","wheel_r1l","wheel_r1r","wheel_r2l","wheel_r2r"};
        float[] stations=boat ? new float[]{-11,10,17} : new float[]{-16,10,17};
        for(int i=0;i<6;i++) g.wheel(names[i],i%2==0 ? -1:1,stations[i/2]);
        return LayerDefinition.create(g.mesh,512,512);
    }
    private void box(PartDefinition parent,int m,float x,float y,float z,float w,float h,float d,float rx,float ry,float rz) {
        parent.addOrReplaceChild("p"+sequence++,CubeListBuilder.create().texOffs(m%4*128+8,m/4*128+8)
                .addBox(-w/2,-h/2,-d/2,w,h,d),PartPose.offsetAndRotation(x,-y,z,rx,ry,rz));
    }
    private void b(int m,float x,float y,float z,float w,float h,float d) { box(body,m,x,y,z,w,h,d,0,0,0); }
    private void r(int m,float x,float y,float z,float w,float h,float d,float rx,float ry,float rz) { box(body,m,x,y,z,w,h,d,rx,ry,rz); }

    private void wheel(String name,int s,float z) {
        var p=root.addOrReplaceChild(name,CubeListBuilder.create(),PartPose.offset(s*7.7F,21.5F,z));
        for(int i=0;i<16;i++) {
            float a=i*(float)Math.PI/8, y=(float)Math.cos(a), t=(float)Math.sin(a);
            box(p,RUBBER,0,2.14F*y,2.14F*t,2,.78F,.97F,-a,0,0);
            box(p,DARK,s*.9F,1.7F*y,1.7F*t,.28F,.55F,.75F,-a,0,0);
            box(p,METAL,s*1.03F,1.25F*y,1.25F*t,.18F,.24F,.55F,-a,0,0);
            box(p,SEAT,0,2.52F*y,2.52F*t,1.7F,.10F,.18F,-a,0,0);
        }
        for(int i=0;i<6;i++) {
            float a=i*(float)Math.PI/3;
            box(p,METAL,s*.96F,.65F*(float)Math.cos(a),.65F*(float)Math.sin(a),.22F,1.1F,.27F,-a,0,0);
            box(p,WHITE,s*1.13F,.46F*(float)Math.cos(a),.46F*(float)Math.sin(a),.14F,.14F,.14F,0,0,0);
        }
        box(p,DARK,0,0,0,1.9F,.9F,.9F,0,0,0);
        box(p,METAL,s*1.08F,0,0,.28F,.52F,.52F,0,0,0);
    }
    private void window(float side,float x,float y,float z,float length,float height) {
        b(DARK,side*x,y,z,.23F,height+.65F,length+.65F);
        b(METAL,side*(x+.13F),y,z,.12F,height+.30F,length+.30F);
        b(GLASS,side*(x+.21F),y,z,.10F,height,length);
        b(DARK,side*(x+.29F),y,z,.08F,height,.15F);
        b(WHITE,side*(x+.30F),y+height*.37F,z,.06F,.12F,length-.2F);
    }

    private void rv() {
        for(float z:new float[]{-12.5F,12.5F}) b(DARK,0,1.5F,z,14,1.5F,25);
        b(PAINT,0,9,9,15,13,32); b(WHITE,0,16,9,15.4F,1.2F,32.4F);
        b(PAINT,0,11.6F,-15,14.8F,2.7F,16); b(WHITE,0,13.3F,-15,15.1F,.7F,16.4F);
        b(PAINT,0,5,-23,14,5,4); r(PAINT,0,7.1F,-23,14,1,4,-.13F,0,0);
        b(DARK,0,3,-25.4F,14.6F,1.8F,1); b(METAL,0,2.8F,-25.95F,12,.45F,.25F);
        b(DARK,0,5.1F,-25.1F,8.1F,2.2F,.28F);
        for(int i=0;i<5;i++) b(METAL,0,4.3F+i*.35F,-25.3F,7.5F,.09F,.16F);
        b(MARK,0,2.9F,-26.13F,3.2F,.85F,.08F);
        b(DARK,0,9,-21.1F,13.6F,3.5F,.3F); r(GLASS,0,9,-21.29F,12.8F,2.9F,.12F,-.08F,0,0);
        b(PAINT,0,9,-21.4F,.22F,3.3F,.18F);
        for(int s:new int[]{-1,1}) {
            b(PAINT,s*7.15F,4.5F,-15.4F,.7F,5,11);
            for(float z:new float[]{-20.6F,-10.2F}) b(PAINT,s*7.15F,9,z,.6F,4.3F,.6F);
            b(DARK,s*7.56F,9,-15.4F,.15F,3.6F,9.4F); b(GLASS,s*7.67F,9,-15.4F,.12F,3,8.8F);
            b(PAINT,s*7.76F,9,-18,.11F,3.2F,.2F); b(METAL,s*7.61F,6.4F,-12,.2F,.3F,1.3F);
            b(DARK,s*8.2F,8.8F,-19,.9F,2,1.4F); b(GLASS,s*8.2F,8.8F,-18.26F,.65F,1.7F,.12F);
            b(METAL,s*7.7F,8.5F,-19,.9F,.2F,.25F);
            r(DARK,s*3,8,-21.5F,3.5F,.14F,.14F,0,0,s*.18F);
            for(float z:new float[]{-1,14.5F}) window(s,7.57F,12,z,8.2F,3.6F);
            b(STRIPE,s*7.57F,8,9,.15F,1,31.5F); b(BRASS,s*7.59F,6.9F,9,.12F,.23F,31.5F);
            b(DARK,s*7.58F,3.1F,9,.18F,1.6F,31.5F);
            for(float z:new float[]{-5,5,22}) {
                b(METAL,s*7.69F,4.8F,z,.1F,.65F,1.3F); b(DARK,s*7.64F,5.7F,z,.08F,.08F,4);
            }
            b(DARK,s*5.2F,5.3F,-25.23F,3,2.2F,.22F); b(METAL,s*5.2F,5.3F,-25.4F,2.7F,1.9F,.2F);
            b(LAMP,s*5.2F,5.4F,-25.52F,2.1F,1.2F,.18F); b(ORANGE,s*6.6F,5,-25.51F,.45F,1.2F,.2F);
            b(DARK,s*5.8F,4.4F,25.24F,1.8F,3.5F,.25F); b(RED,s*5.8F,5.1F,25.42F,1.2F,1.5F,.2F);
            b(ORANGE,s*5.8F,3.9F,25.42F,1.2F,.6F,.2F);
            for(float z:new float[]{-16,10,17}) {
                b(PAINT,s*7.52F,5.3F,z,.28F,.8F,6.1F); b(DARK,s*7.71F,4.8F,z,.32F,.3F,5.6F);
            }
            b(METAL,s*7.8F,1.4F,-3,.8F,.35F,14); b(SEAT,s*3.5F,4.3F,-15,3.1F,.6F,3.5F);
            b(SEAT,s*3.5F,6.2F,-13.6F,3.1F,3.8F,.65F);
            for(float z:new float[]{-4,4,12,20}) b(METAL,s*6.4F,17.1F,z,.22F,.9F,.22F);
            b(METAL,s*6.4F,17.6F,8,.24F,.24F,25);
            for(int i=0;i<9;i++) b(METAL,s*7.67F,9.3F,-6.8F+i*3.8F,.08F,.14F,.14F);
        }
        b(DARK,7.71F,8,6.3F,.13F,10,4.5F); b(PAINT,7.82F,8,6.3F,.12F,9.6F,4.1F);
        b(GLASS,7.92F,10.6F,6.3F,.08F,3,2.7F); b(METAL,7.96F,7.5F,7.6F,.12F,.35F,.9F);
        b(DECK,8.2F,2,6.3F,1.6F,.45F,4.5F);
        b(DARK,0,9.5F,25.1F,9.3F,4.5F,.25F); b(GLASS,0,9.5F,25.3F,8.5F,3.7F,.12F);
        b(STRIPE,0,7,25.35F,14,.7F,.12F); b(DARK,0,2.6F,25.5F,15,1.6F,1); b(MARK,0,3,26.06F,3.2F,.9F,.12F);
        for(int s:new int[]{-1,1}) b(METAL,4+s*.95F,10.7F,25.7F,.18F,11.5F,.22F);
        for(int i=0;i<10;i++) b(METAL,4,5.2F+i*1.2F,25.8F,2.1F,.16F,.25F);
        b(DARK,-2.5F,17,7,5.5F,.6F,7.5F); b(SOLAR,-2.5F,17.4F,7,5.1F,.25F,7.1F);
        b(WHITE,1,17.6F,19,5.5F,2,6);
        for(int i=0;i<7;i++) b(DARK,1,18.64F,16.7F+i*.65F,4.3F,.1F,.25F);
        b(METAL,4.8F,17.2F,0,1.4F,.8F,1.4F); b(WHITE,4.8F,17.7F,0,2.2F,.25F,2.2F);
        b(DARK,0,7,-19.5F,12,.8F,2);
    }

    private void boat() {
        // 船壳、甲板和连续护舷由 RescueBoatHull 放样。
        b(PAINT,0,7.2F,5.8F,13.8F,6,13.5F); b(WHITE,0,13.9F,0,14,1,25);
        b(ORANGE,0,14.6F,0,14.6F,.65F,25.8F); b(WHITE,0,10.8F,11.8F,13.8F,6,1);
        for(int s:new int[]{-1,1}) {
            b(WHITE,s*6.6F,7.5F,-5.6F,.6F,6,10);
            for(float z:new float[]{-1.2F,-10.6F}) b(ORANGE,s*6.6F,11,z,.6F,5.2F,.8F);
            window(s,6.98F,11,-5.7F,7.8F,3.6F); window(s,6.98F,11,5.2F,6.8F,3.1F);
            for(float z:new float[]{14,20}) b(METAL,s*7.5F,5.3F,z,.22F,1.2F,.22F);
            b(METAL,s*7.5F,6,17,.25F,.25F,6.6F);
            for(float z:new float[]{-7,5,17}) {
                b(RUBBER,s*8.8F,2.8F,z,.7F,2.6F,.9F); b(METAL,s*8.8F,4.1F,z,.2F,.5F,.2F);
            }
            for(int i=0;i<12;i++) {
                float a=i*(float)Math.PI/6;
                r(i%3==0?WHITE:ORANGE,s*7.35F,8.1F+1.6F*(float)Math.cos(a),8.3F+1.6F*(float)Math.sin(a),.4F,.65F,.9F,-a,0,0);
            }
            b(DARK,s*4.7F,4.2F,24.4F,2.4F,5,2.5F); b(ORANGE,s*4.7F,6.7F,24.4F,2.7F,1.6F,3);
            b(METAL,s*4.7F,1.8F,25.2F,.6F,2.4F,.7F);
            var p=root.addOrReplaceChild(s<0?"propeller_l":"propeller_r",CubeListBuilder.create(),PartPose.offset(s*4.7F,23.1F,26));
            for(int i=0;i<3;i++) box(p,METAL,0,0,0,.5F,2.5F,.22F,0,0,i*(float)Math.PI/3);
            b(SEAT,s*3.5F,4.5F,-4.5F,3.1F,.55F,3.5F); b(SEAT,s*3.5F,6.3F,-3,3.1F,3.7F,.65F);
            b(DARK,s*3.5F,15.4F,2.5F,3.1F,.4F,3.5F); b(SEAT,s*3.5F,16.2F,4,3.1F,1.4F,.5F);
            b(LAMP,s*4.9F,14.2F,-13.1F,1.7F,1.1F,.5F); b(s<0?RED:STRIPE,s*7.3F,13,-8,.55F,.55F,1.4F);
            for(int i=0;i<9;i++) b(METAL,s*8.74F,3.8F,-7+i*3.6F,.12F,.18F,.18F);
        }
        b(DARK,0,11,-11.2F,12.8F,4.5F,.4F); r(GLASS,0,11,-11.5F,12.1F,3.8F,.13F,-.1F,0,0);
        b(ORANGE,0,11,-11.65F,.25F,4.1F,.14F);
        for(int s:new int[]{-1,1}) r(DARK,s*3,9.7F,-11.7F,3,.12F,.12F,0,0,s*.2F);
        b(DARK,0,7.7F,-9.3F,12,1,2); b(DARK,0,9.4F,12.5F,4.6F,7.8F,.3F);
        b(WHITE,0,9.4F,12.7F,4.2F,7.4F,.17F); b(GLASS,0,11.2F,12.85F,3.2F,3,.13F);
        b(METAL,1.5F,8.5F,12.9F,.7F,.3F,.2F); b(DECK,0,4.2F,21.8F,5.3F,.6F,2);
        for(int s:new int[]{-1,1}) b(METAL,s*1.2F,3,23.4F,.18F,2.8F,.22F);
        for(int i=0;i<3;i++) b(METAL,0,2+i,23.55F,2.5F,.18F,.25F);
        b(METAL,0,17.1F,6,.25F,4.4F,.25F); b(WHITE,0,18.7F,6,6,.5F,1.4F);
        b(DARK,0,15.5F,-9,6,.5F,1.3F); b(RED,-2,16,-9,1.7F,.65F,1.1F); b(BLUE,2,16,-9,1.7F,.65F,1.1F);
        b(METAL,5,17,9,.1F,4,.1F); b(DARK,-2,15.3F,8,5,.4F,5.5F); b(SOLAR,-2,15.6F,8,4.6F,.15F,5.1F);
        b(METAL,0,5.3F,-19,3,.35F,.35F);
        for(int s:new int[]{-1,1}) b(METAL,s,5.3F,-19.4F,.22F,.8F,.22F);
        b(WHITE,-5,5.5F,19,3.4F,2,3); b(RED,-5,6.6F,19,.7F,.1F,2); b(RED,-5,6.61F,19,2,.1F,.7F);
    }
}
