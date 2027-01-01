package net.exmo.sixty_seconds.island;

import java.util.ArrayList;
import java.util.List;
import java.util.function.IntBinaryOperator;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.exmo.sixty_seconds.registry.ModBlocks;

/** v9 occupied outposts, abandoned megastructures and safe evacuation facilities. */
final class ApocalypseSites {
    static final int NUCLEAR=300, COOLING=301, LAB=302, WASTE=303, SUBSTATION=304;
    static final int CITY=310, FLESH=319, SURVIVOR=320, SURVIVOR_SMALL=321, MILITARY=322, MILITARY_SMALL=323,
            BREACHED=324, BREACHED_SMALL=325, LIGHTHOUSE=330, EVACUATION=333, FROST_STATION=334;
    private ApocalypseSites(long seed) {}
    static boolean special(SixtySecondsIsland island) {
        return island.isEvacuation || island.type==SixtySecondsIsland.Type.EVACUATION || island.type==SixtySecondsIsland.Type.NUCLEAR
                || island.type==SixtySecondsIsland.Type.SUNKEN_CITY || island.type==SixtySecondsIsland.Type.FLESH_MOUNTAIN;
    }
    static boolean friendly(int template) { return template==SURVIVOR || template==SURVIVOR_SMALL || template==MILITARY || template==MILITARY_SMALL; }
    static boolean military(int template) { return template==MILITARY || template==MILITARY_SMALL; }
    static boolean breached(int template) { return template==BREACHED || template==BREACHED_SMALL; }
    static boolean safe(int template) { return friendly(template) || template>=LIGHTHOUSE && template<=FROST_STATION; }
    static boolean major(int template) { return template==NUCLEAR || template>=CITY && template<CITY+6 || template==FLESH; }

    static List<RuinPlan> fixed(SixtySecondsIsland island,IntBinaryOperator terrain) {
        var plans=new ArrayList<RuinPlan>();
        if(island.isEvacuation || island.type==SixtySecondsIsland.Type.EVACUATION) {
            add(plans,island,terrain,EVACUATION,0,0);
            add(plans,island,terrain,LIGHTHOUSE+Math.floorMod(island.seed,3),38,-24);
        } else if(island.type==SixtySecondsIsland.Type.NUCLEAR) {
            add(plans,island,terrain,NUCLEAR,0,0);
            add(plans,island,terrain,COOLING,-86,-30);
            add(plans,island,terrain,LAB,84,-36);
            add(plans,island,terrain,WASTE,85,40);
            add(plans,island,terrain,SUBSTATION,-84,42);
        } else if(island.type==SixtySecondsIsland.Type.SUNKEN_CITY) {
            // Separate occupied districts so their boss patrols respect the 96-block threat radius.
            int[][] offsets={{0,0},{-145,-110},{145,-110},{-145,110},{145,110},{0,-190}};
            for(int n=0;n<offsets.length;n++) add(plans,island,terrain,CITY+n,offsets[n][0],offsets[n][1]);
        } else if(island.type==SixtySecondsIsland.Type.FLESH_MOUNTAIN) {
            // The mountain itself is terrain, with a small walkable ossuary on a naturally level shoulder.
            RuinPlan plan=search(island,terrain,FLESH,0,0,7,List.of());
            if(plan!=null) plans.add(plan);
        }
        return List.copyOf(plans);
    }
    private static void add(List<RuinPlan> plans,SixtySecondsIsland island,IntBinaryOperator terrain,int template,int dx,int dz) {
        var plan=search(island,terrain,template,dx,dz,3,plans);
        if(plan==null) throw new IllegalStateException("Required island structure cannot fit: "+template+" / "+island.seed);
        plans.add(plan);
    }
    private static RuinPlan search(SixtySecondsIsland island,IntBinaryOperator terrain,int template,int dx,int dz,int relief,List<RuinPlan> occupied) {
        var layout=layout(template,island.seed^template);
        // First use the reserved centre. Remaining attempts avoid an exceptional dock overlap or shoreline cut.
        for(int n=0;n<32;n++) {
            double a=n*Math.PI/4; int r=n==0?0:12+(n/8)*12;
            int x=island.centerX+dx+(int)(Math.cos(a)*r),z=island.centerZ+dz+(int)(Math.sin(a)*r);
            var bounds=layout.bounds(x,z,Rotation.NONE);
            if(bounds.intersects(island.dockX-12,island.dockZ-12,island.dockX+12,island.dockZ+12)) continue;
            if(occupied.stream().anyMatch(plan -> plan.bounds().intersects(bounds.x0()-3,bounds.z0()-3,bounds.x1()+3,bounds.z1()+3))) continue;
            var plan=layout.fit(RuinPlan.SiteKey.land(island,template),template,island.seed^template,Rotation.NONE,x,z,terrain,island.seaY,relief);
            if(plan!=null) return plan;
        }
        return null;
    }
    /** A single sparse compound roll; its matching small structure is planned separately nearby. */
    static int optional(SixtySecondsIsland island) {
        if(island.level>3 || island.type==SixtySecondsIsland.Type.SCULK || island.radius<95) return -1;
        int roll=Math.floorMod(OceanGeneration.mix(island.seed^0x42415345L),100);
        return roll<5?SURVIVOR:roll<9?MILITARY:roll<12?BREACHED:-1;
    }
    static RuinPlan.Layout layout(int template,long seed) {
        return IslandBlueprints.template("apocalypse",template,false);
    }
}
