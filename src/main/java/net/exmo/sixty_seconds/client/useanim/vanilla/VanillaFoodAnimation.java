package net.exmo.sixty_seconds.client.useanim.vanilla;

import net.exmo.sixty_seconds.client.useanim.ActionRenderer;
import net.exmo.sixty_seconds.client.useanim.AnimFrame;
import net.exmo.sixty_seconds.client.useanim.AnimPoint;
import net.exmo.sixty_seconds.client.useanim.ArmRig;
import net.exmo.sixty_seconds.client.useanim.HandMesh;
import net.exmo.sixty_seconds.client.useanim.UseAnimCanvas;

import java.util.List;

/**
 * 原版食物/杯饮的第一人称程序化动画：按动作表的各口时间点抬手、送到嘴边并逐口缩小/切换体素切片。
 * 有体素模型的物品使用参考实现的模型数据，其余物品使用带物品图标贴图的 3D 厚片模型。
 */
public final class VanillaFoodAnimation extends ActionRenderer {

    private static final int TEXTURE_TINT = 16777215;

    private final VanillaFoodSpec spec;
    private final VoxelFoodModel model;
    private final boolean twoHanded;

    public VanillaFoodAnimation(VanillaFoodSpec spec, UseAnimCanvas canvas, HandMesh hand) {
        super(canvas, hand);
        this.spec = spec;
        this.model = VoxelFoodModel.get(spec);
        this.twoHanded = spec.group() == 4 || spec.group() == 5 || spec.group() == 6 || spec.group() == 11 || spec.group() == 12 || spec.group() == 13
                || spec.group() == 14 || spec.group() == 16 || spec.group() == 17;
    }

    @Override
    public void render(double seconds) {
        double total = Math.max(0.2, spec.seconds());
        double pulse = 0.0;
        int eaten = 0;
        for (double bite : spec.bites()) {
            pulse = Math.max(pulse, ramp(seconds, bite - 0.42, bite - 0.12) - ramp(seconds, bite + 0.06, bite + 0.36));
            if (seconds >= bite + 0.05) {
                eaten++;
            }
        }
        double start = ramp(seconds, 0.0, 0.24);
        double end = ramp(seconds, total - 0.30, total);
        double lowering=1-start+end;
        boolean bowl=spec.group()==13,bucket=spec.group()==17,berries=spec.group()==9;
        boolean meat=spec.group()==4 || spec.group()==5,fish=spec.group()==6;
        double transfer=bowl || berries?pulse*.12:pulse;
        double turn=eaten*(fish?24:spec.group()==10?32:9);
        // Camera is at z=0, objects are at negative z: a positive X tilt brings the rim inward.
        double tilt=bucket?62:pulse*(fish?24:meat?-14:18);
        AnimPoint rest=new AnimPoint(heldSide*(bowl?.6:1.7),bowl?-3.6:-3.2,-8.0);
        AnimPoint mouth=new AnimPoint(heldSide*.18,-2.15,-3.75);
        AnimPoint origin=AnimPoint.mix(rest,mouth,transfer)
                .add(new AnimPoint(heldSide*lowering*2.2,-lowering*4.5,-lowering*1.3));
        AnimFrame frame=new AnimFrame(origin,X,Y,Z)
                .rotate(12+(bucket?tilt*pulse:tilt),heldSide*(-18+turn),heldSide*(fish?24:5));
        if(bucket) canvas.vesselPose(frame);
        if(bowl || bucket) drawVessel(frame,eaten,bucket);
        else if(model!=null) drawVoxel(frame,eaten,1);
        else drawTexturedSlab(frame,Math.max(.1,1-eaten/(double)Math.max(1,spec.maxBites())));

        AnimPoint grip=frame.point(heldSide*.55,-.35,0);
        ArmRig.draw(this,ArmRig.aim(new AnimPoint(heldSide*4.13,-7.55,-5.69),grip,heldSide,-8+pulse*14));
        if(bowl || berries) {
            // The other hand moves a spoon or a picked berry independently of the vessel/stem.
            AnimPoint pickup=frame.point(-heldSide*.35,.4,.1);
            AnimPoint food=AnimPoint.mix(pickup,mouth,pulse);
            AnimFrame utensil=new AnimFrame(food,X,Y,Z).rotate(-15+55*pulse,0,heldSide*25);
            if(bowl) {
                box(utensil,0,0,0,.13,.10,.36,0xB9BBC0);
                box(utensil,-heldSide*.28,-.02,0,.55,.07,.09,0x8E9094);
            } else if(pulse>.08 && pulse<.94) box(utensil,0,0,0,.22,.23,.22,spec.averageColor());
            ArmRig.support(this,-heldSide,food.add(new AnimPoint(-heldSide*.45,-.08,0)),lowering,-12+24*pulse,.9);
        } else if(twoHanded) {
            double tug=meat?Math.sin(Math.PI*pulse)*.45:0;
            ArmRig.support(this,-heldSide,frame.point(-heldSide*(.6+tug),-.12,.08),
                    Math.min(1,lowering),6-12*pulse,.92);
        }
    }

    private void drawVessel(AnimFrame frame,int eaten,boolean bucket) {
        double w=bucket?1.7:2.0,h=bucket?1.8:.8,d=bucket?1.5:1.6;
        int shell=bucket?0xA6ADB4:0x80502B;
        if (bucket) {
            box(frame,0,-h*.5,0,w*.72,.18,d*.72,shell);
            box(frame,-w*.46,0,0,.16,h,d,shell);box(frame,w*.46,0,0,.16,h,d,shell);
            box(frame,0,0,-d*.46,w,h,.16,shell);box(frame,0,0,d*.46,w,h,.16,shell);
        } else {
            // Closed foot, layered bowl wall, and a rolled rim replace the generic open-sided crate bowl.
            box(frame,0,-.34,0,1.34,.16,1.12,0x68401F);
            box(frame,0,-.25,0,1.66,.12,1.40,0x80502B);
            box(frame,-.82,-.02,0,.16,.50,1.56,0x80502B);box(frame,.82,-.02,0,.16,.50,1.56,0x80502B);
            box(frame,0,-.02,-.64,1.60,.50,.16,0x80502B);box(frame,0,-.02,.64,1.60,.50,.16,0x80502B);
            box(frame,0,.235,0,1.92,.09,1.52,0x9A6638);
            box(frame,0,.17,0,1.58,.04,1.20,0xD4B68A);
        }
        double fraction=1-eaten/(double)Math.max(1,spec.maxBites());
        if(fraction>0) {
            int broth=bucket?0xF3EFD8:spec.itemId().contains("beetroot")?0xA23639:
                    spec.itemId().contains("suspicious")?0x677540:0xB58A50;
            double soupY=bucket?-.4+h*.7*fraction:.10;
            box(frame,0,soupY,0,w*(bucket?.8:.72),.07,d*(bucket?.78:.60),broth);
            if (!bucket) drawStewIngredients(frame, soupY);
        }
        if(bucket) {
            for(int side:new int[]{-1,1}) box(frame,side*w*.58,.6,0,.10,1.4,.10,0x555C63);
            box(frame,0,1.25,0,w*1.15,.12,.12,0x555C63);
        }
    }

    private void drawStewIngredients(AnimFrame frame,double y) {
        String id=spec.itemId();
        if (id.endsWith("mushroom_stew")) {
            oval(frame,-.34,y+.07,-.13,.38,.10,.29,0xD8D0B4);
            oval(frame,.28,y+.075,.16,.34,.10,.27,0x80543A);
            box(frame,.28,y+.13,.16,.07,.09,.07,0xE9DAB7);
        } else if (id.endsWith("rabbit_stew")) {
            oval(frame,-.38,y+.07,-.14,.31,.10,.24,0xC8874B);
            oval(frame,.02,y+.08,.15,.28,.10,.22,0xD7B879);
            box(frame,.37,y+.09,-.10,.28,.11,.20,0xE1C873);
            oval(frame,-.05,y+.10,-.18,.22,.10,.18,0x6F8C48);
        } else if (id.endsWith("beetroot_soup")) {
            for (int n=0;n<5;n++) {
                double x=((n*3)%5-2)*.20,z=((n*2)%5-2)*.11;
                oval(frame,x,y+.075,z,.22,.09,.20,n%2==0?0xBE4545:0x8D3039);
            }
        } else if (id.endsWith("suspicious_stew")) {
            oval(frame,-.31,y+.08,-.10,.25,.10,.22,0x5D793B);
            oval(frame,.05,y+.08,.15,.24,.10,.22,0x9A7A35);
            oval(frame,.34,y+.08,-.08,.20,.10,.19,0x657D45);
            for (int n=0;n<3;n++) box(frame,-.22+n*.21,y+.13,.25,.035,.10,.035,0xB5C474);
        }
    }

    /** Small voxel-rounded ingredient built from stacked, progressively narrower cubes. */
    private void oval(AnimFrame frame,double x,double y,double z,double w,double h,double d,int color) {
        box(frame,x,y-h*.24,z,w*.68,h*.52,d*.68,color);
        box(frame,x,y+h*.12,z,w*.88,h*.24,d*.88,color);
        box(frame,x,y-h*.38,z,w*.46,h*.24,d*.46,shade(color,.86));
    }

    private void drawVoxel(AnimFrame frame, int eaten, double shrink) {
        List<VoxelFoodModel.Quad> quads = model.state(eaten);
        for (VoxelFoodModel.Quad quad : quads) {
            AnimPoint p0 = corner(frame,quad,quad.a(),quad.b(),shrink);
            AnimPoint p1 = corner(frame,quad,quad.a()+quad.w(),quad.b(),shrink);
            AnimPoint p2 = corner(frame,quad,quad.a()+quad.w(),quad.b()+quad.h(),shrink);
            AnimPoint p3 = corner(frame,quad,quad.a(),quad.b()+quad.h(),shrink);
            if (quad.side() == 1) {
                face(p0, p1, p2, p3, quad.color());
            } else {
                face(p0, p3, p2, p1, quad.color());
            }
        }
    }

    private AnimPoint corner(AnimFrame frame,VoxelFoodModel.Quad quad,double a,double b,double scale) {
        return switch(Math.floorMod(quad.axis(),3)) {
            case 0 -> model.transform(frame,quad.plane(),a,b,scale);
            case 1 -> model.transform(frame,b,quad.plane(),a,scale);
            default -> model.transform(frame,a,b,quad.plane(),scale);
        };
    }

    private void drawTexturedSlab(AnimFrame frame, double shrink) {
        double width = spec.width() * shrink;
        double height = spec.height() * shrink;
        double depth = spec.depth();
        int sideColor = shade(spec.averageColor(), 0.92);
        box(frame, 0.0, 0.0, 0.0, width, height, depth * 0.45, sideColor);

        double halfW = width * 0.5;
        double halfH = height * 0.5;
        double z = depth * 0.5 + 0.006;
        AnimPoint frontBottomLeft = frame.point(-halfW, -halfH, z);
        AnimPoint frontBottomRight = frame.point(halfW, -halfH, z);
        AnimPoint frontTopRight = frame.point(halfW, halfH, z);
        AnimPoint frontTopLeft = frame.point(-halfW, halfH, z);
        canvas.itemTexturedFace(frontBottomLeft, frontBottomRight, frontTopRight, frontTopLeft,
                TEXTURE_TINT, 0.0F, 1.0F, 1.0F, -1.0F);

        AnimPoint backBottomLeft = frame.point(halfW, -halfH, -z);
        AnimPoint backBottomRight = frame.point(-halfW, -halfH, -z);
        AnimPoint backTopRight = frame.point(-halfW, halfH, -z);
        AnimPoint backTopLeft = frame.point(halfW, halfH, -z);
        canvas.itemTexturedFace(backBottomLeft, backBottomRight, backTopRight, backTopLeft,
                TEXTURE_TINT, 0.0F, 1.0F, 1.0F, -1.0F);
    }
}
