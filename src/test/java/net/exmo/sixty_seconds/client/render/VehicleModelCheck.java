package net.exmo.sixty_seconds.client.render;

import com.mojang.blaze3d.vertex.*;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.exmo.sixty_seconds.content.entity.*;
import net.exmo.sixty_seconds.logic.*;
import java.nio.file.*;
import java.io.PrintWriter;
import java.util.*;

/** 无需游戏窗口的载具规则、选址和实际渲染顶点检查，同时导出预览网格。 */
public final class VehicleModelCheck {
    private static void require(boolean value,String reason) { if(!value) throw new AssertionError(reason); }

    public static void main(String[] args) throws Exception {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        new RescueBoatHull().validateClosedShell();
        require(SixtySecondsRvPart.MARINE_MOD.ordinal()==20 && SixtySecondsRvPart.LAND_DRIVE.ordinal()==21,
                "Existing network/save module ordinals changed");
        for(boolean water:new boolean[]{false,true}) for(boolean module:new boolean[]{false,true}) {
            float expected=water||module ? 1:.04F;
            require(SixtySecondsRescueBoatEntity.movementMultiplier(water,module)==expected,
                    "Incorrect rescue boat terrain speed");
        }
        for(String id:new String[]{"rv_marine_mod","rv_land_drive","rv_navigation_array"}) {
            var recipe=new SixtySecondsRecipes.Recipe(id,SixtySecondsRecipes.Station.LATHE,
                    "rv_upgrade_2",true,List.of(),null,1,null);
            for(var mode:SixtySecondsTechTree.Mode.values()) {
                boolean expected=mode==SixtySecondsTechTree.Mode.PREVIEW || id.equals("rv_navigation_array")
                        || (id.equals("rv_land_drive") ? mode==SixtySecondsTechTree.Mode.OCEAN
                        : mode==SixtySecondsTechTree.Mode.NORMAL);
                require(recipe.availableIn(mode)==expected,id+" / "+mode);
            }
        }
        for(int sign:new int[]{-1,1}) {
            int cx=sign*512,cz=sign*1031;
            var spot=OceanVehicleSpawn.find(cx,cz,81,40,.31,(x,z)-> {
                long dx=(long)x-cx,dz=(long)z-cz;
                // 不规则延伸岬角与另一个障碍区，模拟相邻岛及浅滩。
                return dx*dx+dz*dz>40*40 && !(dx>30 && dz<50 && dz> -50);
            });
            require(spot!=null && spot.getY()==81,"Missing water site");
            require(spot.distSqr(new net.minecraft.core.BlockPos(cx,81,cz))>=64*64,"Insufficient shore distance");
            require(!OceanVehicleSpawn.clear(0,0,(x,z)->x!=17||z!= -3),"Missed single blocked water column");
        }
        int[] visits={0};
        require(OceanVehicleSpawn.find(0,0,81,40,0,(x,z)->{visits[0]++;return false;})==null,
                "Invalid land fallback");
        require(visits[0]==7*24,"Unbounded spawn search");
        Path mesh=Path.of(args.length>0?args[0]:"build/vehicle-art/mesh.txt");
        Files.createDirectories(mesh.toAbsolutePath().getParent());
        try(var out=new PrintWriter(Files.newBufferedWriter(mesh))) {
            for(String name:new String[]{"rv","rescue_boat","rescue_boat_land"}) {
                var root=(name.equals("rv")?SixtySecondsRvModel.createRv():SixtySecondsRvModel.createRescueBoat()).bakeRoot();
                var model=new SixtySecondsRvModel(root);
                for(String wheel:new String[]{"wheel_fl","wheel_fr","wheel_r1l","wheel_r1r","wheel_r2l","wheel_r2r"})
                    root.getChild(wheel).visible=!name.equals("rescue_boat");
                var recorder=new Recorder(out,name);
                model.renderToBuffer(new PoseStack(),recorder,0,0,-1);
                require(recorder.count>1000 && recorder.count<30000 && recorder.count%4==0,"Unexpected model size");
                System.out.println(name+" vertices="+recorder.count);
            }
            var hull = new RescueBoatHull();
            hull.validateClosedShell();
            hull.render(new PoseStack(),new Recorder(out,"rescue_hull"),0,0,-1);
            if(out.checkError()) throw new java.io.IOException("Mesh write failed");
        }
        System.out.println("Vehicle rules, recipe modes, shore clearance, mesh UVs and connected watertight hull passed");
    }
    private static final class Recorder implements VertexConsumer {
        final PrintWriter out; final String name; int count,index; final float[] quad=new float[20];
        Recorder(PrintWriter out,String name) { this.out=out;this.name=name; }
        public VertexConsumer addVertex(float x,float y,float z) {
            require(Float.isFinite(x+y+z),"Nonfinite vertex");
            quad[index++]=x*16;quad[index++]=y*16;quad[index++]=z*16;count++;return this;
        }
        public VertexConsumer setUv(float u,float v) {
            require(u>=0&&u<=1&&v>=0&&v<=1,"UV outside atlas");
            quad[index++]=u;quad[index++]=v;
            if(index==20) {out.print(name);for(float n:quad) out.print(" "+n);out.println();index=0;}
            return this;
        }
        public VertexConsumer setColor(int r,int g,int b,int a) {return this;}
        public VertexConsumer setUv1(int u,int v) {return this;}
        public VertexConsumer setUv2(int u,int v) {return this;}
        public VertexConsumer setNormal(float x,float y,float z) {
            require(Float.isFinite(x+y+z),"Nonfinite surface normal");return this;
        }
    }
}
