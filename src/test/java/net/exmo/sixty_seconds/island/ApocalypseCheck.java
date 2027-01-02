package net.exmo.sixty_seconds.island;

import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Rotation;
import java.util.HashSet;
import java.util.List;

/** Required structures, accessible supplies, current terrain and pollution depth boundaries. */
public final class ApocalypseCheck {
    public static void main(String[] args) {
        SharedConstants.tryDetectVersion();Bootstrap.bootStrap();
        require(WaterPollution.values().length==30,"pollution catalogue");
        var colors=new HashSet<Integer>();
        for(var type:WaterPollution.values()) {
            require(colors.add(type.color),"indistinguishable pollution color");
            require(type.depth>0 && type.depth<=30,"depth limit");
            for(int sea:new int[]{63,64,79,80,81,112}) for(int q=-10;q<40;q++)
                if(OceanWaterQuality.containsY(type,sea,q)) require(q*4>=sea-type.depth+1 && q*4<=sea,"deep pollution leak");
        }
        int[] templates={300,301,302,303,304,310,311,312,313,314,315,319,320,321,322,323,324,325,330,331,332,333,334};
        for(int template:templates) for(long seed:new long[]{1,73,2027}) {
            var layout=ApocalypseSites.layout(template,seed);
            require(layout.inaccessibleSupplies().isEmpty(),"unreachable stock "+template+": "+layout.inaccessibleSupplies());
            var island=new SixtySecondsIsland();island.seed=seed;
            var plan=layout.fit(RuinPlan.SiteKey.land(island,template),template,seed,Rotation.NONE,1000,1000,(x,z)->90,80);
            require(plan!=null,"unreachable structure or supply: "+template+" / "+seed);
            if(template==333 || template>=330 && template<=332) require(plan.boxes().isEmpty(),"evacuation/lighthouse loot");
            if(template==300) require(plan.boxes().size()>=12 && plan.bounds().x1()-plan.bounds().x0()>100,"nuclear scale and reward");
            System.out.println("template="+template+" blocks="+plan.blocks().size()+" accessible supplies="+plan.boxes().size());
        }
        var world=new OceanGeneration(73,80,.02f,SixtySecondsOceanWorldGen.CURRENT_VERSION);
        var wanted=java.util.EnumSet.of(SixtySecondsIsland.Type.NUCLEAR,SixtySecondsIsland.Type.SUNKEN_CITY,SixtySecondsIsland.Type.FLESH_MOUNTAIN,SixtySecondsIsland.Type.EVACUATION);
        for(int rx=-10;rx<=10 && !wanted.isEmpty();rx++) for(int rz=-10;rz<=10 && !wanted.isEmpty();rz++)
            for(var island:SixtySecondsOceanWorldGen.planRegion(rx,rz,world)) if(wanted.remove(island.type)) {
                var sites=OceanRuinPlanner.sites(island,world);
                if(island.isEvacuation) {
                    var core=sites.stream().filter(p->!IslandDistricts.harbour(p)).toList();
                    require(core.size()==2 && core.stream().anyMatch(p->p.template()==ApocalypseSites.EVACUATION)
                            && core.stream().anyMatch(p->p.template()>=330 && p.template()<=332),"mandatory evacuation facilities");
                    long ports=sites.stream().filter(IslandDistricts::harbour).count();
                    require(ports>=1 && ports<=2 && sites.stream().allMatch(p->p.boxes().isEmpty()),"evacuation harbour or loot");
                    require(IslandSupplies.sites(island,world).isEmpty(),"evacuation loot");
                }
                if(island.type==SixtySecondsIsland.Type.NUCLEAR) {
                    require(island.level>=4,"nuclear danger");
                    for(int t=300;t<=304;t++) {int expected=t;require(sites.stream().anyMatch(p->p.template()==expected),"required nuclear annex");}
                }
                if(island.type==SixtySecondsIsland.Type.SUNKEN_CITY) {
                    require(island.level==5 && island.radius>=600,"city scale");
                    for(int t=310;t<=315;t++) {int expected=t;require(sites.stream().anyMatch(p->p.template()==expected),"required city district");}
                    for(int a:new int[]{310,312,314}) for(int b:new int[]{310,312,314}) if(a!=b) {
                        var first=sites.stream().filter(p->p.template()==a).findFirst().orElseThrow();
                        var second=sites.stream().filter(p->p.template()==b).findFirst().orElseThrow();
                        require(first.origin().distSqr(second.origin())>128*128,"city boss districts too close");
                    }
                }
                if(island.type==SixtySecondsIsland.Type.FLESH_MOUNTAIN) {
                    var center=SixtySecondsIslandGenerator.columnAt(List.of(island),island.centerX,island.centerZ);
                    require(island.level==5 && center!=null && center.surface()>island.seaY+35,"flesh mountain relief");
                }
                if(!island.isEvacuation) {
                    var expected=island.type==SixtySecondsIsland.Type.NUCLEAR?WaterPollution.NUCLEAR_WASTEWATER:island.type==SixtySecondsIsland.Type.SUNKEN_CITY?WaterPollution.WASTEWATER:WaterPollution.BLOOD;
                    require(OceanWaterQuality.sample(world,List.of(island),island.centerX+island.radius+20,island.centerZ)==expected,"signature plume");
                }
                for(int a=0;a<sites.size();a++) for(int b=a+1;b<sites.size();b++)
                    require(!sites.get(a).bounds().intersects(sites.get(b).bounds()),"overlapping required facilities");
                System.out.println("Required island="+island.type+", structures="+sites.size());
            }
        require(wanted.isEmpty(),"missing required islands "+wanted);
        System.out.println("ApocalypseCheck passed: current facilities, high-risk rewards, boss spacing and pollution depth");
    }
    private static void require(boolean condition,String message) { if(!condition) throw new AssertionError(message); }
}
