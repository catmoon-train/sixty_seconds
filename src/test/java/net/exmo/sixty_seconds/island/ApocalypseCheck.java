package net.exmo.sixty_seconds.island;

import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Rotation;
import java.util.HashSet;
import java.util.List;

/** Required structures, accessible supplies, stable old worlds and pollution depth boundaries. */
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
        var world=new OceanGeneration(73,80,1,9);
        var counts=new java.util.EnumMap<SixtySecondsIsland.Type,Integer>(SixtySecondsIsland.Type.class);
        var optional=new java.util.TreeMap<Integer,Integer>();
        int checked=0;
        for(int rx=-5;rx<=5;rx++) for(int rz=-5;rz<=5;rz++) {
            var islands=SixtySecondsOceanWorldGen.planRegion(rx,rz,world);
            for(var island:islands) {
                if(!ApocalypseSites.special(island)) {
                    var ordinary=OceanRuinPlanner.sites(island,world);
                    int limit=switch(island.size) {case SMALL -> 2;case MEDIUM -> 3;case LARGE -> 5;};
                    require(ordinary.size()<=limit,"optional compounds exceed sparse building limit");
                    for(var site:ordinary) if(site.template()>=320) {
                        require(site.template()==334 || island.level<=3,"low-star facility on high-star island");
                        optional.merge(site.template(),1,Integer::sum);
                    }
                    continue;
                }
                var sites=OceanRuinPlanner.sites(island,world);
                if(island.isEvacuation) require(sites.size()==2 && sites.stream().allMatch(p->p.boxes().isEmpty()),"mandatory safe evacuation buildings");
                if(island.type==SixtySecondsIsland.Type.NUCLEAR) require(island.level>=4 && sites.size()==5,"nuclear island");
                if(island.type==SixtySecondsIsland.Type.SUNKEN_CITY) {
                    require(island.level==5 && island.radius>=600 && sites.size()==6,"city island");
                    for(int a:new int[]{0,2,4}) for(int b:new int[]{0,2,4}) if(a!=b)
                        require(sites.get(a).origin().distSqr(sites.get(b).origin())>128*128,"city boss districts too close");
                }
                if(island.type==SixtySecondsIsland.Type.FLESH_MOUNTAIN) {
                    require(island.level==5,"flesh stars");
                    var center=SixtySecondsIslandGenerator.columnAt(List.of(island),island.centerX,island.centerZ);
                    require(center!=null && center.surface()>island.seaY+35,"flesh terrain is flat");
                }
                if(island.type==SixtySecondsIsland.Type.NUCLEAR || island.type==SixtySecondsIsland.Type.SUNKEN_CITY || island.type==SixtySecondsIsland.Type.FLESH_MOUNTAIN) {
                    var expected=island.type==SixtySecondsIsland.Type.NUCLEAR?WaterPollution.NUCLEAR_WASTEWATER:island.type==SixtySecondsIsland.Type.SUNKEN_CITY?WaterPollution.WASTEWATER:WaterPollution.BLOOD;
                    int x=island.centerX+island.radius+20;
                    require(OceanWaterQuality.sample(world,List.of(island),x,island.centerZ)==expected,"signature plume "+island.type);
                }
                for(int a=0;a<sites.size();a++) for(int b=a+1;b<sites.size();b++)
                    require(!sites.get(a).bounds().intersects(sites.get(b).bounds()),"overlapping required buildings "+island.type+" / "+island.seed+" / "+sites.get(a).template()+" / "+sites.get(b).template());
                counts.merge(island.type,1,Integer::sum); checked++;
            }
        }
        System.out.println("Generated island sample: "+counts);
        System.out.println("Optional facilities: "+optional);
        for(int template:new int[]{320,321,322,323,324,325,330,331,332,334})
            require(optional.containsKey(template),"optional facility never placed: "+template);
        for(var type:new SixtySecondsIsland.Type[]{SixtySecondsIsland.Type.NUCLEAR,SixtySecondsIsland.Type.SUNKEN_CITY,SixtySecondsIsland.Type.FLESH_MOUNTAIN})
            require(counts.containsKey(type),"unreachable new island "+type);
        for(int version=0;version<=8;version++) {
            var old=new OceanGeneration(73,80,1,version);
            for(var island:SixtySecondsOceanWorldGen.planRegion(0,0,old))
                require(island.type.ordinal()<SixtySecondsIsland.Type.NUCLEAR.ordinal(),"new type leaked into old world");
            require(OceanWaterQuality.sample(old,List.of(),500,500)==null,"old biome rewritten");
        }
        System.out.println("ApocalypseCheck passed: "+checked+" required islands, "+counts);
    }
    private static void require(boolean condition,String message) { if(!condition) throw new AssertionError(message); }
}
