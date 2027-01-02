package net.exmo.sixty_seconds.client.useanim;

import net.exmo.sixty_seconds.client.useanim.vanilla.*;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import java.util.*;

/** Real resource/model loading and rendered geometry, including hand motion after the entry pose. */
public final class VanillaFoodAnimationCheck {
    private static final class Capture implements UseAnimCanvas {
        int faces;
        AnimPoint hand;
        AnimFrame vessel;
        public void face(AnimPoint a,AnimPoint b,AnimPoint c,AnimPoint d,int color) {
            for(var p:List.of(a,b,c,d)) if(!Double.isFinite(p.x()+p.y()+p.z())) throw new AssertionError("nonfinite geometry");
            faces++;
        }
        public void texturedFace(AnimPoint a,AnimPoint b,AnimPoint c,AnimPoint d,int color,float u,float v,float w,float h) {}
        public void handPosition(int side,AnimPoint palm,AnimPoint elbow) {if(side==1) hand=palm;}
        public void vesselPose(AnimFrame frame) {vessel=frame;}
    }
    public static void main(String[] args) {
        SharedConstants.tryDetectVersion();Bootstrap.bootStrap();
        int models=0;
        for(var spec:VanillaFoodCatalog.all()) {
            var model=VoxelFoodModel.get(spec);
            if(spec.group()!=13 && spec.group()!=17) {
                require(model!=null && model.isSliced(),"missing bite model "+spec.itemId());
                require(!model.state(0).isEmpty(),"invisible food "+spec.itemId());
                require(!model.state(0).equals(model.state(spec.maxBites())),"unchanging bite mesh "+spec.itemId());
                models++;
            }
            var before=new Capture();var peak=new Capture();
            var animation=new VanillaFoodAnimation(spec,before,HandMesh.skin(false,true,true));
            double bite=spec.bites()[0];
            animation.render(Math.max(.25,bite-.5));
            new VanillaFoodAnimation(spec,peak,HandMesh.skin(false,true,true)).render(bite-.03);
            require(before.faces>0 && peak.faces>0,"no geometry "+spec.itemId());
            require(before.hand!=null && peak.hand!=null,"missing hand "+spec.itemId());
            // Bowl and berry pickups animate their second hand independently of the holding hand.
            var motion=before.hand.subtract(peak.hand);
            if(spec.group()!=13 && spec.group()!=9) require(motion.dot(motion)>.0025,"stuck eating pose "+spec.itemId());
            if(spec.group()==17) for(int side:new int[]{-1,1}) {
                var tilted=new Capture();
                var drinking=new VanillaFoodAnimation(spec,tilted,HandMesh.skin(false,true,true));
                drinking.heldSide=side;
                drinking.render(bite-.03);
                require(tilted.vessel!=null && tilted.vessel.j().z()>.65,"milk bucket tips away from player");
            }
        }
        for(var spec:VanillaBottleSpec.ALL) for(int side:new int[]{-1,1}) {
            var tilted=new Capture();
            var drinking=new VanillaBottleAnimation(spec,tilted,HandMesh.skin(false,true,true));
            drinking.heldSide=side;
            drinking.render(1.2);
            require(tilted.vessel!=null && tilted.vessel.j().z()>.65,"bottle tips away from player "+spec.modelName());
        }
        require(models>=35,"food coverage");
        System.out.println("VanillaFoodAnimationCheck passed: "+models+" bite models, bowls and milk bucket");
    }
    private static void require(boolean value,String message) {if(!value) throw new AssertionError(message);}
}
