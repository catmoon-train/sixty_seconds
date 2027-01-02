package net.exmo.sixty_seconds.island;

import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Rotation;
import java.util.*;

/** Expansion geometry, usable floors, placement budgets, harbours and non-radial roads. */
public final class IslandExpansionCheck {
    private static void require(boolean v,String message) {if(!v) throw new AssertionError(message);}
    public static void main(String[] args) {
        SharedConstants.tryDetectVersion();Bootstrap.bootStrap();
        int mega=0,large=0,ports=0,fallback=0,failures=0;
        for(var d:IslandDistricts.definitions()) {
            if(d.kind().equals("mega")) {mega++;require(d.width()>=200 && d.depth()>=200 && d.height()>=50,"monument scale "+d.key());}
            else if(d.kind().equals("large")) {large++;require(d.width()>=80 && d.depth()>=80,"major scale "+d.key());}
            else if(d.kind().equals("mega_fallback"))fallback++;
            else ports++;
            try {
                var layout=IslandBlueprints.load(d.key(),false);
                if(d.kind().equals("harbour")) require(IslandBlueprints.load(d.key()+"#compact",false).inaccessibleSupplies().isEmpty(),"compact harbour supplies");
                var inaccessible=layout.inaccessibleSupplies();
                require(inaccessible.isEmpty(),"inaccessible "+inaccessible.size()+" / "+inaccessible.stream().limit(5).toList());
                var p=layout.fit(new RuinPlan.SiteKey(false,0,0,73,d.template()),d.template(),73,Rotation.NONE,1000,1000,(x,z)->83,80);
                require(p!=null,"cannot fit on level terrain");
                if(d.kind().equals("mega")) {
                    var raised=new HashSet<Long>();
                    for(var entry:p.blocks().entrySet()) if(entry.getKey().getY()>=p.origin().getY()+24 && !entry.getValue().isAir()) {
                        long column=((long)entry.getKey().getX()<<32)^(entry.getKey().getZ()&0xffffffffL);raised.add(column);
                    }
                    require(raised.size()>=d.width()*d.depth()*.90,"mega main-building coverage below 90% "+d.key()+" raised columns="+raised.size());
                }
                require(OceanSiteKnowledge.describe(p,new OceanGeneration(73,80,.02F,11)).valid(),"persistent metadata rejects new template");
                // Whole maps must survive packed storage and chunk replay without missing or extra blocks.
                int count=0;
                var b=p.bounds();
                for(int x=b.x0()&~15;x<=b.x1();x+=16) for(int z=b.z0()&~15;z<=b.z1();z+=16) {
                    var found=new HashMap<BlockPos,net.minecraft.world.level.block.state.BlockState>();
                    p.writeChunk(x,z,found::put,(pos,supply)->{});count+=found.size();
                    for(var e:found.entrySet()) require(e.getValue().equals(p.blocks().get(e.getKey())),"packed replay mismatch");
                }
                require(count==p.blocks().size(),"chunk replay lost blocks");
                if(d.kind().equals("large")) {
                    var wet=IslandBlueprints.load(d.key(),true).fit(new RuinPlan.SiteKey(true,0,0,0,0),d.template(),73,
                            Rotation.values()[d.template()%4],1000,1000,(x,z)->20,80);
                    require(wet!=null,"flooded building has no swimming access");
                    require(wet.blocks().values().stream().noneMatch(net.minecraft.world.level.block.state.BlockState::isAir),"dry pocket in flooded building");
                }
                System.out.println("OK "+d.key()+" blocks="+count+" supplies="+p.boxes().size());
            } catch(Throwable e) {failures++;System.out.println("FAIL "+d.key()+": "+e);}
            System.gc();
        }
        require(mega==30 && large==50 && ports==29 && fallback==28,"catalogue counts");
        require(failures==0,"blueprint failures="+failures);
        require(IslandDistricts.target(1600,false)>IslandDistricts.target(800,false),"large buildings do not scale");
        require(IslandDistricts.target(3200,true)>IslandDistricts.target(1600,true),"monuments do not scale");
        require(IslandDistricts.cityTarget(600)>IslandDistricts.target(600,false),"sunken city lacks a denser building target");
        System.out.println("IslandExpansionCheck passed: 30 mega, 50 major, 29 harbours");
    }
}
