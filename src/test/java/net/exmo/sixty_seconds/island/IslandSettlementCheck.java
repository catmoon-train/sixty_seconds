package net.exmo.sixty_seconds.island;

import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.core.BlockPos;
import java.util.*;

/** Real coast samples, local graph degree, isolated sites and area-driven district counts. */
public final class IslandSettlementCheck {
    static void require(boolean v,String m) {if(!v) throw new AssertionError(m);}
    public static void main(String[] args) {
        SharedConstants.tryDetectVersion();Bootstrap.bootStrap();
        var world=new OceanGeneration(73,80,.02F,11);
        var wanted=EnumSet.allOf(SixtySecondsIsland.Type.class);int failures=0;
        wanted.remove(SixtySecondsIsland.Type.MEGASTRUCTURE); // Separate constructed-island regression.
        for(int rx=-24;rx<=24 && !wanted.isEmpty();rx++) for(int rz=-24;rz<=24 && !wanted.isEmpty();rz++)
            for(var island:SixtySecondsOceanWorldGen.planRegion(rx,rz,world)) if(wanted.remove(island.type)) {
                var sites=OceanRuinPlanner.sites(island,world);long ports=sites.stream().filter(IslandDistricts::harbour).count();
                System.out.println("COAST "+island.type+" radius="+island.radius+" ports="+ports+" buildings="+sites.size());
                if(ports<1 || ports>2) failures++;
                for(var port:sites.stream().filter(IslandDistricts::harbour).toList()) {
                    boolean wet=false;
                    boolean compact=Math.max(port.bounds().x1()-port.bounds().x0(),port.bounds().z1()-port.bounds().z0())<40;
                    for(int side:new int[]{-11,9}) {
                        var water=port.origin().offset(new BlockPos(compact?15:22,-1,compact?0:side).rotate(port.rotation()));
                        var col=SixtySecondsIslandGenerator.columnAt(List.of(island),water.getX(),water.getZ());
                        wet|=col==null || !col.isLand();
                    }
                    require(wet,"harbour pier does not reach water "+island.type);
                    if(port.origin().getY()>island.seaY+2) {
                        int rungs=0;
                        for(var e:port.blocks().entrySet()) if(e.getValue().is(net.minecraft.world.level.block.Blocks.LADDER)) {
                            rungs++;
                            var facing=e.getValue().getValue(net.minecraft.world.level.block.LadderBlock.FACING);
                            var support=port.blocks().get(e.getKey().relative(facing.getOpposite()));
                            require(support!=null && support.isSolidRender(null,e.getKey()),"unsupported harbour boarding ladder");
                            var front=port.blocks().get(e.getKey().relative(facing));
                            require(front==null || front.isAir(),"blocked boarding ladder");
                        }
                        require(rungs>0,"high coast has no boarding route");
                    }
                }
                if(island.isEvacuation) require(sites.stream().allMatch(p->p.boxes().isEmpty()),"evacuation loot regression");
            }
        require(wanted.isEmpty(),"missing ecology samples "+wanted);
        require(failures==0,"islands without harbours="+failures);
        var huge=new SixtySecondsIsland();huge.type=SixtySecondsIsland.Type.NUCLEAR;huge.radius=1200;
        huge.seed=117;huge.level=5;huge.size=SixtySecondsIsland.Size.LARGE;huge.seaY=80;
        huge.centerX=10000;huge.centerZ=10000;huge.dockX=11150;huge.dockZ=10000;huge.applyTerrainVersion(11);
        var districts=new ArrayList<RuinPlan>();
        IslandDistricts.populate(huge,world,(x,z)-> {
            var col=SixtySecondsIslandGenerator.columnAt(List.of(huge),x,z);
            return col!=null && col.isLand()?83:76;
        },districts);
        long majors=districts.stream().filter(p->p.template()>=61000 && p.template()<61100).count();
        long monuments=districts.stream().filter(p->p.template()>=62000 && p.template()<62100).count();
        require(majors>5 && monuments>1,"large island building/monument counts "+majors+" / "+monuments);
        require(districts.stream().map(RuinPlan::siteKey).distinct().count()==districts.size(),"repeated building identities collide");
        System.out.println("HUGE radius=1200 large="+majors+" mega="+monuments);
        // A chain of neighbours plus an isolated satellite must not collapse into a hub-and-spoke graph.
        var island=new SixtySecondsIsland();island.type=SixtySecondsIsland.Type.NUCLEAR;island.radius=900;
        island.centerX=10000;island.centerZ=10000;island.seaY=80;island.applyTerrainVersion(11);
        island.dockX=10260;island.dockZ=10000;island.dockY=84;
        var fixtures=new ArrayList<RuinPlan>();
        for(int n=0;n<6;n++) {
            var at=new BlockPos(9900+n*55,84,10000+(n%2)*15);
            fixtures.add(new RuinPlan(RuinPlan.SiteKey.land(island,400+n),400+n,n,Rotation.NONE,at,at,
                    new RuinPlan.Bounds(at.getX()-3,at.getZ()-5,at.getX()+3,at.getZ()-2),Map.of(),Map.of(),List.of()));
        }
        var lonely=new BlockPos(10500,84,10400);
        fixtures.add(new RuinPlan(RuinPlan.SiteKey.land(island,410),410,10,Rotation.NONE,lonely,lonely,
                new RuinPlan.Bounds(10497,10395,10503,10398),Map.of(),Map.of(),List.of()));
        var network=IslandRoads.build(island,fixtures);int[] degrees=new int[8];
        for(var road:network.roads()) {
            degrees[road.from()]++;degrees[road.to()]++;
            for(int n=1;n<road.points().size();n++) require(Math.abs(road.points().get(n).getY()-road.points().get(n-1).getY())<=1,"road jumps cliff");
        }
        require(!network.roads().isEmpty(),"no local connections");
        require(degrees[6]==0 && degrees[0]<=2,"isolated site or radial hub");
        require(Arrays.stream(degrees).max().orElse(0)<=3,"too many spokes");
        System.out.println("IslandSettlementCheck passed; graph="+Arrays.toString(degrees));
    }
}
