package net.exmo.sixty_seconds.island;

import net.exmo.sixty_seconds.client.radar.RadarRasterCache;
import net.exmo.sixty_seconds.network.SixtySecondsSeaChartS2CPacket;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LadderBlock;
import net.minecraft.world.level.block.state.BlockState;
import java.util.*;
import java.nio.file.*;
import java.awt.image.BufferedImage;
import javax.imageio.ImageIO;

/** Exercises the real block plans, navigation metadata, access and chunk replay for all thirty designs. */
public final class IslandMegastructureCheck {
    public static void main(String[] args) throws Exception {
        SharedConstants.tryDetectVersion();Bootstrap.bootStrap();
        require(MegastructureKind.values().length==30,"catalogue size");
        var seeds=new HashMap<String,Long>();var random=new Random(20270102);
        while(seeds.size()<120) {var i=new SixtySecondsIsland();i.seed=random.nextLong();
            seeds.putIfAbsent(IslandMegastructures.kind(i).name()+"/"+IslandMegastructures.rotation(i).ordinal(),i.seed);}
        Path output=Path.of(System.getProperty("megastructure.output","build/megastructures/atlas"));Files.createDirectories(output);
        var report=new ArrayList<String>();report.add("key,stars,width,depth,boxes,advanced,blocks");
        long total=0;var outlines=new HashSet<Integer>();
        for(int orientation=0;orientation<4;orientation++) for(var kind:MegastructureKind.values()) {
            var i=new SixtySecondsIsland();i.seed=seeds.get(kind.name()+"/"+orientation);i.seaY=80;i.centerX=-1003;i.centerZ=2011;
            IslandMegastructures.configure(i);i.applyTerrainVersion(13);IslandMegastructures.dock(i);
            require(i.level==kind.stars && i.level>=3 && i.level<=5,"stars");
            var plan=IslandMegastructures.plan(i);
            require(MegastructureKind.fromTemplate(plan.template())==kind,"template catalogue mismatch");
            var knowledge=new OceanSiteKnowledge();var site=OceanSiteKnowledge.describe(plan,new OceanGeneration(73,80,0,13));
            knowledge.recordChunk(net.minecraft.world.level.ChunkPos.asLong(i.dockX>>4,i.dockZ>>4),List.of(site));
            require(knowledge.entrance(i.dockPos()).equals(site),"worldgen site registration rejected "+kind);
            require(MegastructureBlueprints.load(kind).buildings().size()>=4,"missing authored functional districts");
            var furnished=plan.blocks().values().stream().map(BlockState::getBlock).distinct().count();
            require(furnished>=20,"insufficient architectural detail "+kind+" "+furnished);
            require(plan.boxes().size()==IslandMegastructures.lootTarget(i),"loot budget "+kind);
            var advanced=plan.boxes().values().stream().filter(RuinPlan.Supply::advanced).count();
            require(advanced>=plan.boxes().size()*.35,"advanced supply share");
            require(!plan.blocks().get(i.dockPos().below()).isAir() && passable(plan.blocks().get(i.dockPos()))
                    && passable(plan.blocks().get(i.dockPos().above())),"arrival blocked "+kind);
            var reachable=reachable(plan,i);
            for(var at:plan.boxes().keySet()) {
                require(solid(plan.blocks().get(at.below()),at.below()),"unsupported box "+kind+" "+at);
                require(passable(plan.blocks().get(at.above())),"box has no headroom "+kind);
                require(adjacent(reachable,at),"unreachable box "+kind+" "+at);
            }
            require(i.isOnIsland(i.dockPos()),"dry arrival not recognized "+kind);
            if(kind.deckOffset<0) require(i.isOnIsland(IslandMegastructures.world(i,0,kind.deckOffset+1,0)),"submerged island detection");
            var entry=new SixtySecondsSeaChartS2CPacket.Entry(1,i.level,2,3,i.centerX,i.centerZ,i.radius,i.seed,true,true,i.type.ordinal(),false,false,0);
            var metadata=RadarRasterCache.metadata(new RadarRasterCache.Key(entry,13,80));
            require(metadata.name().equals(i.name()),"radar name "+kind);
            for(int x=-i.radius;x<=i.radius;x+=3) for(int z=-i.radius;z<=i.radius;z+=3) {
                int wx=i.centerX+x,wz=i.centerZ+z;
                boolean footprint=IslandMegastructures.footprint(i,wx,wz);
                require((SixtySecondsIslandGenerator.landValue(metadata,wx,wz)>SixtySecondsIslandGenerator.LAND_THRESHOLD)==footprint,"radar geometry");
                if(footprint) {
                    int y=IslandMegastructures.surface(i,wx,wz);
                    require(solid(plan.blocks().get(new BlockPos(wx,y,wz)),new BlockPos(wx,y,wz)),"radar footprint has no constructed deck "+kind+" "+wx+","+y+","+wz+" "+plan.blocks().get(new BlockPos(wx,y,wz)));
                }
            }
            // Every output chunk clips the shared plan exactly once, including negative chunk coordinates.
            int written=0,stock=0;
            for(int cx=plan.bounds().x0()&~15;cx<=plan.bounds().x1();cx+=16) for(int cz=plan.bounds().z0()&~15;cz<=plan.bounds().z1();cz+=16) {
                int[] count={0,0};final int x0=cx,z0=cz;
                plan.writeChunk(cx,cz,(p,s)->{require(p.getX()>=x0&&p.getX()<x0+16&&p.getZ()>=z0&&p.getZ()<z0+16,"chunk escape");count[0]++;},(p,s)->count[1]++);
                written+=count[0];stock+=count[1];
            }
            require(written==plan.blocks().size() && stock==plan.boxes().size(),"incomplete chunk replay");
            int[] raster=RadarRasterCache.raster(new RadarRasterCache.Key(entry,13,80),new java.util.concurrent.atomic.AtomicLong());
            if(orientation==0) {
                outlines.add(Arrays.hashCode(raster));
                render(plan,i,output.resolve(kind.key()+".png"),Integer.MAX_VALUE);
                render(plan,i,output.resolve(kind.key()+"_interior.png"),i.seaY+kind.deckOffset+3);
            }
            String line=kind.key()+","+i.level+","+(2*i.radius+1)+","+(kind.deckOffset<0?"submerged":"floating")+","+plan.boxes().size()+","+advanced+","+plan.blocks().size();
            if(orientation==0)report.add(line);System.out.println("rotation="+orientation+" "+line);total+=plan.blocks().size();IslandMegastructures.clearCache();
        }
        require(outlines.size()>=28,"missing silhouette diversity");
        // Generation selection is independent of rendering, and every variant occurs in normal region planning.
        var found=EnumSet.noneOf(MegastructureKind.class);
        var world=new OceanGeneration(73,80,0,13);
        for(int rx=-12;rx<=12;rx++) for(int rz=-12;rz<=12;rz++) for(var i:SixtySecondsOceanWorldGen.planRegion(rx,rz,world))
            if(IslandMegastructures.is(i)) {found.add(IslandMegastructures.kind(i));require(i.isOnIsland(i.dockPos()),"generated arrival");}
        require(found.size()==30,"missing natural variants "+found.size());
        for(var i:SixtySecondsOceanWorldGen.planRegion(0,0,new OceanGeneration(73,80,0,11))) require(!IslandMegastructures.is(i),"old layout changed");
        Files.write(output.resolve("catalogue.csv"),report);
        System.out.println("IslandMegastructureCheck passed: 30 designs in all 4 rotations, "+total+" blocks, "+outlines.size()+" silhouettes; all variants naturally available.");
    }
    private static boolean solid(BlockState s,BlockPos p) {return s!=null&&s.isSolidRender(null,p);}
    private static boolean passable(BlockState s) {return s==null||s.isAir()||s.is(Blocks.WATER)||s.is(Blocks.LADDER);}
    private static boolean adjacent(Set<BlockPos> reached,BlockPos at) {for(var d:Direction.Plane.HORIZONTAL) if(reached.contains(at.relative(d))) return true;return false;}
    private static Set<BlockPos> reachable(RuinPlan p,SixtySecondsIsland i) {
        var reached=new HashSet<BlockPos>();var queue=new ArrayDeque<BlockPos>();queue.add(i.dockPos());
        int min=i.seaY+Math.min(0,IslandMegastructures.kind(i).deckOffset)+1,max=i.seaY+69;
        while(!queue.isEmpty()) {
            var at=queue.removeFirst();if(at.getY()<min||at.getY()>max||reached.contains(at)||p.boxes().containsKey(at)||p.boxes().containsKey(at.above())) continue;
            if(!IslandMegastructures.footprint(i,at.getX(),at.getZ())||!passable(p.blocks().get(at))||!passable(p.blocks().get(at.above()))) continue;
            boolean water=at.getY()<=i.seaY,ladder=p.blocks().get(at)!=null&&p.blocks().get(at).is(Blocks.LADDER);
            boolean floor=solid(p.blocks().get(at.below()),at.below());
            if(!water&&!ladder&&!floor) continue;
            reached.add(at);
            for(var d:Direction.Plane.HORIZONTAL) {var next=at.relative(d);queue.add(next);
                if(passable(p.blocks().get(at.above(2)))) queue.add(next.above());queue.add(next.below());}
            if(water||ladder) {queue.add(at.above());queue.add(at.below());}
        }
        return reached;
    }
    private static void render(RuinPlan plan,SixtySecondsIsland i,Path target,int cut) throws Exception {
        int r=i.radius+3,n=r*2+1;var image=new BufferedImage(n,n,BufferedImage.TYPE_INT_RGB);int[] heights=new int[n*n];Arrays.fill(heights,-2048);
        for(int x=0;x<n;x++) for(int z=0;z<n;z++) image.setRGB(x,z,0x122f43);
        plan.blocks().forEach((p,s)-> {
            if(!s.isAir()&&!s.is(Blocks.WATER)&&p.getY()<=cut) {
                int x=p.getX()-i.centerX+r,z=p.getZ()-i.centerZ+r;if(x<0||z<0||x>=n||z>=n)return;
                if(p.getY()>heights[z*n+x]) {heights[z*n+x]=p.getY();int h=Math.clamp(85+(p.getY()-i.seaY)*3,45,235);
                    String id=net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(s.getBlock()).getPath();
                    int color=(h<<16)|((int)(h*.95)<<8)|(int)(h*.85);
                    if(id.contains("glass"))color=0x5596ac;
                    else if(id.contains("copper"))color=0x458b76;
                    else if(id.contains("green")||id.contains("leaves")||id.contains("potted"))color=0x517a44;
                    else if(id.contains("blue")||id.contains("cyan"))color=0x346b88;
                    else if(id.contains("orange")||id.contains("yellow"))color=0xb58b45;
                    else if(id.contains("red")||id.contains("cracked"))color=0x97554c;
                    else if(id.contains("bookshelf")||id.contains("crafting")||id.contains("lectern"))color=0x94744e;
                    else if(id.contains("lantern")||id.contains("lamp"))color=0xc1e9ce;
                    else if(id.contains("deepslate"))color=0x414653;
                    image.setRGB(x,z,color);}
            }
        });
        plan.boxes().keySet().forEach(p->{int x=p.getX()-i.centerX+r,z=p.getZ()-i.centerZ+r;if(x>=0&&z>=0&&x<n&&z<n)image.setRGB(x,z,0xffbb22);});
        ImageIO.write(image,"png",target.toFile());
    }
    private static void require(boolean v,String m) {if(!v)throw new AssertionError(m);}
}
