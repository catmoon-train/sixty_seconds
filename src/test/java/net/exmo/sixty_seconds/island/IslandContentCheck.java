package net.exmo.sixty_seconds.island;

import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.block.Rotation;
import java.util.*;

/** Reward density, all rotated salvage sites and furnished high-risk districts. */
public final class IslandContentCheck {
    public static void main(String[] args) {
        SharedConstants.tryDetectVersion();Bootstrap.bootStrap();
        for(int stars:new int[]{1,4,5}) for(int variant=0;variant<48;variant++) for(var rotation:Rotation.values()) {
            var p=IslandOutposts.layout(variant,73,stars);
            require(p.inaccessibleSupplies().isEmpty(),"unreachable salvage "+variant);
            var plan=p.fit(new RuinPlan.SiteKey(false,0,0,73,400+variant),400+variant,73,rotation,1000,1000,(x,z)->86,80);
            require(plan!=null && plan.boxes().size()>=2,"rotated salvage "+variant+" / "+rotation);
        }
        for(int t:new int[]{300,310,311,312,313,314,315}) {
            var key=new RuinPlan.SiteKey(false,0,0,73,t);
            var updated=ApocalypseSites.layout(t,73);
            require(updated.inaccessibleSupplies().isEmpty(),"furnished building stock "+t+": "+updated.inaccessibleSupplies());
            var plan=updated.fit(key,t,73,Rotation.NONE,1000,1000,(x,z)->86,80);
            require(plan!=null,"furnished building cannot fit "+t);
            require(plan.boxes().size()>=16,"high risk reward "+t);
            require(plan.boxes().values().stream().anyMatch(s->!s.locked()),"all supplies locked "+t);
            System.out.println("building="+t+" supplies="+plan.boxes().size());
        }
        var world=new OceanGeneration(73,80,.02F,10);
        var wanted=EnumSet.of(SixtySecondsIsland.Type.INFERNO,SixtySecondsIsland.Type.NUCLEAR,SixtySecondsIsland.Type.SUNKEN_CITY,
                SixtySecondsIsland.Type.TROPICAL,SixtySecondsIsland.Type.FROST);
        for(int rx=-10;rx<=10 && !wanted.isEmpty();rx++) for(int rz=-10;rz<=10 && !wanted.isEmpty();rz++)
            for(var island:SixtySecondsOceanWorldGen.planRegion(rx,rz,world)) if(wanted.remove(island.type)) {
                var plans=OceanRuinPlanner.sites(island,world);
                var outdoor=IslandSupplies.sites(island,world);
                int boxes=plans.stream().mapToInt(p->p.boxes().size()).sum()+outdoor.size();
                require(plans.size()>=4 && boxes>=8,"empty island "+island.type+" plans="+plans.size()+" supplies="+boxes);
                require(boxes>=IslandSupplies.baseline(island.level,island.radius),"supply baseline "+island.type);
                if(island.type==SixtySecondsIsland.Type.NUCLEAR)
                    for(int template=300;template<=304;template++) {
                        int expected=template;require(plans.stream().anyMatch(p->p.template()==expected),"missing nuclear facility "+expected);
                    }
                if(island.type==SixtySecondsIsland.Type.SUNKEN_CITY)
                    for(int template=310;template<=315;template++) {
                        int expected=template;require(plans.stream().anyMatch(p->p.template()==expected),"missing city district "+expected);
                    }
                for(int a=0;a<plans.size();a++) for(int b=a+1;b<plans.size();b++)
                    require(!plans.get(a).bounds().intersects(plans.get(b).bounds()),"overlapping sites");
                System.out.println("island="+island.type+" radius="+island.radius+" sites="+plans.size()+" supplies="+boxes+" outdoor="+outdoor.size()+
                        " landscape groups="+OceanLandscapes.land(island,world).size());
            }
        require(wanted.isEmpty(),"missing sampled islands "+wanted);
        System.out.println("IslandContentCheck passed");
    }
    private static void require(boolean value,String message) {if(!value) throw new AssertionError(message);}
}
