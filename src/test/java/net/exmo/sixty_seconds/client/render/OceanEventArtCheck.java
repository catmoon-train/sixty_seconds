package net.exmo.sixty_seconds.client.render;

import net.exmo.sixty_seconds.entity.*;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import com.mojang.blaze3d.vertex.*;
import java.nio.file.*;
import java.io.*;

/** 从正式模型的真实 VertexConsumer 输出导出 UV 网格，供审查图使用。 */
public final class OceanEventArtCheck {
    private static void require(boolean value,String reason) {if(!value) throw new AssertionError(reason);}
    public static void main(String[] args) throws Exception {
        SharedConstants.tryDetectVersion();Bootstrap.bootStrap();
        Path project=Path.of(".").toAbsolutePath().normalize();
        while(project!=null && !Files.isDirectory(project.resolve("src/main/resources"))) project=project.getParent();
        require(project!=null,"project root not found");
        Path out=project.resolve("build/ocean-events-check/mesh.txt");Files.createDirectories(out.getParent());
        int models=0,total=0,nearTotal=0,farTotal=0;
        try(var writer=new PrintWriter(Files.newBufferedWriter(out))) {
            String[] names={"merchant","soldier","bandit","traveler","pirate"};
            for(int variant=0;variant<5;variant++) for(int style=0;style<3;style++) {
                var model=new SixtySecondsNpcModel(SixtySecondsNpcModel.createLayer().bakeRoot());
                model.wardrobe(variant,PirateRole.SCAVENGER,style,false);
                var path="src/main/resources/assets/sixty_seconds/textures/entity/sixty_seconds_npc_"+names[variant]+"_"+style+".png";
                require(Files.exists(project.resolve(path)),"missing texture "+path);
                writer.println("model npc_"+names[variant]+"_"+style+" "+path+" 256 256");
                var recorder=new Recorder(writer);model.renderToBuffer(new PoseStack(),recorder,0,0,-1);
                require(recorder.count>250,"empty NPC model");total+=recorder.count;models++;
            }
            for(var role:PirateRole.values()) {
                var model=new SixtySecondsNpcModel(SixtySecondsNpcModel.createLayer().bakeRoot());
                model.wardrobe(4,role,role.ordinal()%3,false);
                if(role.ranged()) {model.rightArm.xRot=-1.35F;model.leftArm.xRot=-1.2F;model.leftArm.yRot=.4F;}
                writer.println("model pirate_"+role.key()+" src/main/resources/assets/sixty_seconds/textures/entity/sixty_seconds_npc_pirate_"+role.ordinal()%3+".png 256 256");
                var rec=new Recorder(writer);model.renderToBuffer(new PoseStack(),rec,0,0,-1);total+=rec.count;models++;
            }
            new RescueBoatHull().validateClosedShell();
            for(var kind:OceanSceneKind.values()) {
                var model=new OceanEventSceneModel(OceanEventSceneModel.create(kind).bakeRoot(),kind.ship);
                String path="src/main/resources/assets/sixty_seconds/textures/entity/ocean_event_"+kind.key()+".png";
                require(Files.exists(project.resolve(path)),"missing scene texture "+path);
                writer.println("model scene_"+kind.key()+" "+path+" 512 512");
                var rec=new Recorder(writer);model.renderToBuffer(new PoseStack(),rec,0,0,-1);
                require(rec.count>100 && rec.count<30000,"scene mesh budget "+kind);total+=rec.count;models++;
                nearTotal+=rec.count;
                model.detail(false);
                var far=new Recorder(null);model.renderToBuffer(new PoseStack(),far,0,0,-1);farTotal+=far.count;
                require(far.count<=rec.count,"LOD increases geometry "+kind);
                model.detail(true);model.animate(kind,133.5F);
                var animated=new Recorder(null);model.renderToBuffer(new PoseStack(),animated,0,0,-1);
                require(animated.count==rec.count,"animation loses geometry "+kind);
                System.out.println(kind+": near="+rec.count+", far="+far.count+" vertices");
            }
            require(!writer.checkError(),"mesh write error");
        }
        System.out.println("PASS: "+models+" actual model variants, "+total+" vertices, finite geometry and UVs in atlas; closed hull validated. Mesh: "+out);
        require(farTotal<nearTotal*.8,"insufficient distant detail reduction");
        System.out.println("Scene LOD aggregate: "+nearTotal+" -> "+farTotal+" vertices");
    }
    private static final class Recorder implements VertexConsumer {
        private final PrintWriter out;private final float[] q=new float[20];int index,count;
        Recorder(PrintWriter out) {this.out=out;}
        public VertexConsumer addVertex(float x,float y,float z) {
            require(Float.isFinite(x+y+z),"nonfinite vertex");q[index++]=x*16;q[index++]=y*16;q[index++]=z*16;count++;return this;
        }
        public VertexConsumer setUv(float u,float v) {
            require(u>=0 && u<=1 && v>=0 && v<=1,"UV outside atlas");q[index++]=u;q[index++]=v;
            if(index==20) {if(out!=null) {out.print("face");for(float n:q) out.print(" "+n);out.println();}index=0;}return this;
        }
        public VertexConsumer setColor(int r,int g,int b,int a) {return this;}
        public VertexConsumer setUv1(int u,int v) {return this;}
        public VertexConsumer setUv2(int u,int v) {return this;}
        public VertexConsumer setNormal(float x,float y,float z) {require(Float.isFinite(x+y+z),"nonfinite normal");return this;}
    }
}
