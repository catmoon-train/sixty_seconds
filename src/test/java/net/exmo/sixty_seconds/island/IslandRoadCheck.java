package net.exmo.sixty_seconds.island;

import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SlabBlock;
import java.util.*;
import java.nio.file.*;
import java.awt.Color;
import java.awt.image.BufferedImage;
import javax.imageio.ImageIO;

/** Check the road surface data consumed by chunk generation, including complete breaks and crossings. */
public final class IslandRoadCheck {
    private static int assertions;
    public static void main(String[] args) throws Exception {
        SharedConstants.tryDetectVersion();Bootstrap.bootStrap();
        var island=new SixtySecondsIsland();island.seed=73;island.seaY=80;
        island.type=SixtySecondsIsland.Type.NUCLEAR;
        var preview=new BufferedImage(1152,560,BufferedImage.TYPE_INT_RGB);
        var g=preview.createGraphics();g.setColor(new Color(0x19201d));g.fillRect(0,0,preview.getWidth(),preview.getHeight());
        int row=0,totalPits=0,totalDebris=0;
        for(var paving:IslandRoads.Paving.values()) {
            var points=new ArrayList<BlockPos>();
            for(int n=0;n<256;n++) points.add(new BlockPos(n-139,84,-33));
            var road=new IslandRoads.Road(0,1,List.copyOf(points),IslandRoads.Style.ORTHOGONAL,paving,
                    paving==IslandRoads.Paving.DIRT?0:paving==IslandRoads.Paving.TIMBER?1:2,
                    OceanGeneration.mix(73+paving.ordinal()));
            var network=IslandRoads.surfaceNetwork(island,List.of(road));
            var again=IslandRoads.surfaceNetwork(island,List.of(road));
            require(network.equals(again),paving+" changes after rebuilding its cache");
            var widths=new HashSet<Integer>();int run=0,longestGap=0,missing=0;
            for(int n=0;n<256;n++) {
                int x=n-139,width=0;
                for(int z=-36;z<=-30;z++) if(network.surface(x,z)!=null) width++;
                if(n>=8 && n<248) {
                    if(width==0) {run++;missing++;longestGap=Math.max(run,longestGap);}
                    else {run=0;widths.add(width);}
                }
                if(n<6 || n>=250) {
                    var at=network.surface(x,-33);
                    require(at!=null && !at.sunken() && at.debris()==null,paving+" damaged entrance");
                }
                require(network.contains(x,-33,0),paving+" lost corridor at a break");
            }
            require(longestGap>=3,paving+" has no full-width break");
            require(missing>20 && missing<120,paving+" is either continuous or mostly missing");
            require(widths.size()>=2,paving+" has constant width");
            require(network.surfaces().size()>network.columns().size()*.35,paving+" too little road remains");
            var blocks=new HashSet<Object>();
            for(var entry:network.surfaces().entrySet()) {
                int x=ChunkPos.getX(entry.getKey()),z=ChunkPos.getZ(entry.getKey());
                require(network.contains(x,z,0),"paving exceeds its reserved corridor");
                require(Math.abs(z+33)<=3,"road exceeds seven blocks in width");
                var surface=entry.getValue();blocks.add(surface.ground().getBlock());
                if(surface.sunken()) {totalPits++;require(paving!=IslandRoads.Paving.TIMBER,"sunken timber pavement");}
                if(surface.debris()!=null) {
                    totalDebris++;require(surface.debris().getBlock() instanceof SlabBlock,"impassable road rubble");
                    require(!surface.sunken(),"floating rubble in a pothole");
                }
            }
            require(blocks.size()>=3,paving+" lacks weathered materials");
            if(paving==IslandRoads.Paving.ASPHALT) require(blocks.contains(Blocks.YELLOW_TERRACOTTA),"missing faded road markings");
            // Replay in reversed chunk order across zero and negative coordinates.
            var chunks=new TreeSet<Long>();
            network.surfaces().keySet().forEach(key->chunks.add(ChunkPos.asLong(ChunkPos.getX(key)>>4,ChunkPos.getZ(key)>>4)));
            var replay=new HashMap<Long,IslandRoads.Surface>();
            for(long chunk:chunks.descendingSet()) {
                int cx=ChunkPos.getX(chunk)*16,cz=ChunkPos.getZ(chunk)*16;
                for(int dz=0;dz<16;dz++) for(int dx=0;dx<16;dx++) {
                    var surface=again.surface(cx+dx,cz+dz);
                    if(surface!=null) replay.put(ChunkPos.asLong(cx+dx,cz+dz),surface);
                }
            }
            require(replay.equals(network.surfaces()),paving+" chunk-order seam");
            g.setColor(Color.WHITE);g.drawString(paving.name(),16,row*70+20);
            for(int x=-142;x<120;x++) for(int z=-37;z<=-29;z++) {
                var surface=network.surface(x,z);
                int color=surface==null?0x435539:surface.ground().getMapColor(EmptyBlockGetter.INSTANCE,BlockPos.ZERO).col;
                if(surface!=null && surface.sunken()) color=new Color(color).darker().getRGB();
                if(surface!=null && surface.debris()!=null) color=new Color(color).brighter().getRGB();
                g.setColor(new Color(color));g.fillRect(48+(x+142)*4,row*70+28+(z+37)*4,4,4);
            }
            System.out.println(paving+": widths="+widths+", longest full break="+longestGap+", missing sections="+missing);row++;
        }
        require(totalPits>20 && totalDebris>5,"missing potholes or rubble");
        checkCrossings(island);
        g.dispose();Path output=Path.of("build/island-roads/atlas.png");Files.createDirectories(output.getParent());
        ImageIO.write(preview,"png",output.toFile());
        System.out.println("IslandRoadCheck passed: "+assertions+" assertions; pits="+totalPits+", rubble="+totalDebris+"; "+output);
    }

    private static void checkCrossings(SixtySecondsIsland island) {
        var vertical=new ArrayList<BlockPos>();var horizontal=new ArrayList<BlockPos>();
        for(int n=-60;n<=60;n++) {
            vertical.add(new BlockPos(-16,84,n-16));horizontal.add(new BlockPos(n-16,84,-16));
        }
        var a=new IslandRoads.Road(0,1,List.copyOf(vertical),IslandRoads.Style.COASTAL,IslandRoads.Paving.TIMBER,1,18);
        var b=new IslandRoads.Road(2,3,List.copyOf(horizontal),IslandRoads.Style.ORTHOGONAL,IslandRoads.Paving.CONCRETE,2,91);
        var first=IslandRoads.surfaceNetwork(island,List.of(a));var second=IslandRoads.surfaceNetwork(island,List.of(b));
        var both=IslandRoads.surfaceNetwork(island,List.of(a,b));
        for(long key:first.surfaces().keySet()) require(both.surfaces().containsKey(key),"crossing erased an existing remnant");
        for(long key:second.surfaces().keySet()) require(both.surfaces().containsKey(key),"crossing erased a later remnant");
        require(both.contains(-16,-16,4),"crossing not reserved");
    }

    private static void require(boolean value,String message) {assertions++;if(!value) throw new AssertionError(message);}
}
