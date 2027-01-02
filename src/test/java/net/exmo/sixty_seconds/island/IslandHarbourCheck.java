package net.exmo.sixty_seconds.island;

import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import java.util.*;
import java.nio.file.*;
import java.awt.image.BufferedImage;
import javax.imageio.ImageIO;

/** Authored geometry, all ecology palettes, rotated coast fitting, sea access and chunk replay. */
public final class IslandHarbourCheck {
    private static int assertions,plans;
    private static Path output;
    public static void main(String[] args) throws Exception {
        SharedConstants.tryDetectVersion();Bootstrap.bootStrap();
        output=Path.of(System.getProperty("harbour.output","build/harbours/atlas"));Files.createDirectories(output);
        require(IslandHarbours.designs().size()==16,"harbour layout catalogue");
        var tiers=new int[4];var silhouettes=new HashSet<Set<Long>>();var cards=new ArrayList<String>();
        int failures=0;
        for(var design:IslandHarbours.designs()) try {
            tiers[design.tier()]++;
            for(var type:SixtySecondsIsland.Type.values()) if(type!=SixtySecondsIsland.Type.MEGASTRUCTURE) {
                var layout=IslandHarbours.layout(design,type,false);
                require(layout.inaccessibleSupplies().isEmpty(),design.key()+" / "+type+" stock aisle "+layout.inaccessibleSupplies());
                var rotation=Rotation.values()[type.ordinal()%4];
                var plan=fit(design,type,rotation,83,false);
                check(plan,design,type,83);
                if(type==SixtySecondsIsland.Type.TROPICAL) {
                    var footprint=new HashSet<Long>();
                    plan.blocks().forEach((p,b)->{if(p.getY()==plan.origin().getY()-1 && !b.isAir()) footprint.add(net.minecraft.world.level.ChunkPos.asLong(p.getX(),p.getZ()));});
                    silhouettes.add(Set.copyOf(footprint));
                    preview(plan,design.key()+"-top.png",false);preview(plan,design.key()+"-interior.png",true);
                    int width=plan.bounds().x1()-plan.bounds().x0()+1,depth=plan.bounds().z1()-plan.bounds().z0()+1;
                    String size=new String[]{"微型","小型","中型","大型"}[design.tier()];
                    cards.add("<article><h2>"+design.name()+"</h2><p>"+width+" × "+depth+" 格 · "+size+"</p><img src='"+design.key()+"-top.png'><img src='"+design.key()+"-interior.png'></article>");
                }
            }
            // Four rotations, low shore and forced no-loot mode are checked independently of the palette sweep.
            for(var rotation:Rotation.values()) {
                var plan=fit(design,SixtySecondsIsland.Type.MILITARY,rotation,80,false);check(plan,design,SixtySecondsIsland.Type.MILITARY,80);
                var empty=fit(design,SixtySecondsIsland.Type.NUCLEAR,rotation,83,true);
                require(empty.boxes().isEmpty(),"evacuation flag retained port loot");
            }
            System.out.println("OK "+design.key()+"; all 29 ecologies, four rotations, low/high coasts");
        } catch(Throwable failure) {failures++;System.out.println("FAIL "+design.key()+": "+failure);}
        require(failures==0,"harbour geometry failures="+failures);
        require(Arrays.equals(tiers,new int[]{4,4,4,4}),"missing harbour size tier");
        require(silhouettes.size()==16,"layouts only change palettes");
        checkChoices();
        Files.writeString(output.resolve("index.html"),"<!doctype html><meta charset='utf-8'><title>港口布局图册</title><style>body{background:#161d25;color:#e0e9ee;font:16px system-ui;margin:30px}main{display:grid;grid-template-columns:repeat(auto-fit,minmax(380px,1fr));gap:20px}article{background:#253340;padding:16px;border-radius:8px}img{width:49%;image-rendering:pixelated}</style><h1>16 种港口建筑布局</h1><p>左：俯视；右：首层剖切。此图册为方块数据预览，并非 Minecraft 截图。全部布局支持 29 类岛屿生态主题。</p><main>"+String.join("",cards)+"</main>");
        System.out.println("IslandHarbourCheck passed: "+plans+" plans; "+assertions+" assertions; 16 silhouettes, 29 ecology themes; "+output);
    }

    private static RuinPlan fit(IslandHarbours.Design design,SixtySecondsIsland.Type type,Rotation rotation,int shore,boolean evacuation) {
        int template=IslandDistricts.definitions().stream().filter(d->d.kind().equals("harbour") && d.types().contains(type)).findFirst().orElseThrow().template();
        var layout=IslandHarbours.layout(design,type,evacuation);var extension=new BlockPos(1,0,0).rotate(rotation);
        var key=new RuinPlan.SiteKey(false,0,0,73,300000);
        var plan=layout.fit(key,template,73,rotation,1000,-1000,(x,z)->(x-1000)*extension.getX()+(z+1000)*extension.getZ()>=7?74:shore,80,16);
        require(plan!=null,"cannot fit "+design.key()+" / "+type+" / "+rotation+" shore="+shore);
        plans++;return IslandDistricts.landing(plan,80,design.berths().getFirst());
    }

    private static void check(RuinPlan plan,IslandHarbours.Design design,SixtySecondsIsland.Type type,int shore) {
        require(plan.boxes().isEmpty()==(type==SixtySecondsIsland.Type.EVACUATION),"port loot policy "+type);
        var knowledge=new OceanSiteKnowledge();var site=OceanSiteKnowledge.describe(plan,new OceanGeneration(73,80,0,12));
        knowledge.recordChunk(0,List.of(site));require(knowledge.entrance(plan.entrance()).equals(site),"site registration");
        var reached=reachable(plan,shore);
        for(var berth:design.berths()) {
            var at=plan.origin().offset(berth.rotate(plan.rotation()));
            require(reached.contains(at),design.key()+" blocked berth "+berth+" / "+type);
        }
        if(shore>81) {
            var berth=plan.origin().offset(design.berths().getFirst().rotate(plan.rotation()));
            require(reached.contains(new BlockPos(berth.getX()-2*new BlockPos(1,0,0).rotate(plan.rotation()).getX(),81,
                    berth.getZ()-2*new BlockPos(1,0,0).rotate(plan.rotation()).getZ())),design.key()+" cannot reach water-level pontoon");
        }
        for(var at:plan.boxes().keySet()) {
            require(solid(state(plan,at.below(),shore),at.below()),"unsupported port supplies");
            require(passable(state(plan,at.above(),shore)),"port stock headroom");
            require(Arrays.stream(Direction.values()).filter(d->d.getAxis().isHorizontal()).anyMatch(d->reached.contains(at.relative(d))),
                    design.key()+" unreachable stock "+at);
        }
        int ladders=0;
        for(var e:plan.blocks().entrySet()) {
            var at=e.getKey();require(plan.bounds().intersects(at.getX(),at.getZ(),at.getX(),at.getZ()),"port writes outside its bounds");
            if(e.getValue().is(Blocks.LADDER)) {
                ladders++;var facing=e.getValue().getValue(LadderBlock.FACING);
                require(solid(state(plan,at.relative(facing.getOpposite()),shore),at),"unsupported boarding ladder");
                require(passable(state(plan,at.relative(facing),shore)),"blocked boarding ladder");
            }
        }
        if(shore>81) require(ladders>0,"high shore without boarding ladder");
        // Exercise real chunk clipping for all designs and orientations, including negative chunk coordinates.
        if(type==SixtySecondsIsland.Type.MILITARY) {
            int[] count={0,0};var bounds=plan.bounds();
            for(int x=bounds.x0()&~15;x<=bounds.x1();x+=16) for(int z=bounds.z0()&~15;z<=bounds.z1();z+=16)
                plan.writeChunk(x,z,(p,b)->{require(b.equals(plan.blocks().get(p)),"chunk replay changed block");count[0]++;},(p,s)->count[1]++);
            require(count[0]==plan.blocks().size() && count[1]==plan.boxes().size(),"chunk replay lost port data");
        }
    }

    private static Set<BlockPos> reachable(RuinPlan plan,int shore) {
        var seen=new HashSet<BlockPos>();var queue=new ArrayDeque<BlockPos>();queue.add(plan.entrance());
        while(!queue.isEmpty()) {
            var at=queue.removeFirst();if(at.getY()<80 || at.getY()>plan.origin().getY()+2 || !plan.bounds().intersects(at.getX(),at.getZ(),at.getX(),at.getZ()) || !seen.add(at)) continue;
            if(!passable(state(plan,at,shore)) || !passable(state(plan,at.above(),shore))) {seen.remove(at);continue;}
            boolean ladder=state(plan,at,shore).is(Blocks.LADDER),support=solid(state(plan,at.below(),shore),at.below());
            if(!ladder && !support) {seen.remove(at);continue;}
            for(var d:Direction.Plane.HORIZONTAL) for(int dy=-1;dy<=1;dy++) {
                var next=at.relative(d).offset(0,dy,0);
                if(dy==0 || passable(state(plan,at.above(),shore))) if(!seen.contains(next)) queue.addLast(next);
            }
            if(ladder) {queue.addLast(at.above());queue.addLast(at.below());}
        }
        return seen;
    }
    private static BlockState state(RuinPlan plan,BlockPos pos,int shore) {
        if(plan.boxes().containsKey(pos)) return Blocks.BARREL.defaultBlockState();
        var found=plan.blocks().get(pos);if(found!=null) return found;
        var axis=new BlockPos(1,0,0).rotate(plan.rotation());
        int u=(pos.getX()-plan.origin().getX())*axis.getX()+(pos.getZ()-plan.origin().getZ())*axis.getZ();
        return pos.getY()<=(u>=7?74:shore)?Blocks.STONE.defaultBlockState():Blocks.AIR.defaultBlockState();
    }
    private static boolean solid(BlockState state,BlockPos at) {return state.isSolidRender(EmptyBlockGetter.INSTANCE,at);}
    private static boolean passable(BlockState state) {return state.isAir() || state.is(Blocks.LADDER);}

    private static void checkChoices() {
        var chosen=new HashSet<String>();
        for(var type:SixtySecondsIsland.Type.values()) if(type!=SixtySecondsIsland.Type.MEGASTRUCTURE)
            for(int radius:new int[]{40,80,130,220,390,640}) {
                var first=new HashSet<String>();
                for(int seed=0;seed<32;seed++) {
                    var island=new SixtySecondsIsland();island.seed=seed;island.radius=radius;island.type=type;
                    var choices=IslandHarbours.choices(island,0);require(!choices.isEmpty(),"no matching port "+type);
                    require(choices.equals(IslandHarbours.choices(island,0)),"unstable port selection");
                    require(choices.stream().allMatch(d->d.minRadius()<=radius),"oversized port on a small island");
                    first.add(choices.getFirst().key());chosen.add(choices.getFirst().key());
                    require(!choices.getFirst().equals(IslandHarbours.choices(island,1).getFirst()),"identical preferred ports on same island "+type);
                }
                require(first.size()>=2,"ecology has only one port appearance "+type+" / "+radius);
            }
        require(chosen.size()==16,"some port layouts are never preferred "+chosen);
    }

    private static void preview(RuinPlan plan,String filename,boolean interior) throws Exception {
        var b=plan.bounds();int w=b.x1()-b.x0()+1,h=b.z1()-b.z0()+1;
        var image=new BufferedImage(w,h,BufferedImage.TYPE_INT_RGB);int[] heights=new int[w*h];Arrays.fill(heights,-2048);
        for(int x=0;x<w;x++) for(int z=0;z<h;z++) image.setRGB(x,z,0x193d56);
        plan.blocks().forEach((p,state)->{
            if(state.isAir() || interior && p.getY()>plan.origin().getY()+1) return;
            int x=p.getX()-b.x0(),z=p.getZ()-b.z0(),i=z*w+x;
            if(p.getY()<heights[i]) return;heights[i]=p.getY();
            int rgb=state.getMapColor(EmptyBlockGetter.INSTANCE,p).col;
            if(rgb==0) rgb=0x75818b;image.setRGB(x,z,rgb);
        });
        plan.boxes().keySet().forEach(p->image.setRGB(p.getX()-b.x0(),p.getZ()-b.z0(),0xffc23a));
        ImageIO.write(image,"png",output.resolve(filename).toFile());
    }
    private static void require(boolean condition,String message) {assertions++;if(!condition) throw new AssertionError(message);}
}
