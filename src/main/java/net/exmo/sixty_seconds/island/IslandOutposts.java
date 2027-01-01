package net.exmo.sixty_seconds.island;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Block;
import static net.minecraft.world.level.block.Blocks.*;

/** Small, independently seeded salvage sites. No Lost Cities templates or generation hooks. */
final class IslandOutposts {
    private IslandOutposts() {}
    static RuinPlan.Layout layout(int variant,long seed,int stars) {
        if(variant>=32) return cache(variant,stars);
        var p=new RuinPlan.Layout();
        Block stone=stars>=4?POLISHED_BLACKSTONE_BRICKS:MOSSY_STONE_BRICKS;
        int form=Math.floorMod(variant,6);
        // Keep the centre and both north/south approaches walkable.
        for(int x=-5;x<=5;x++) for(int z=-6;z<=6;z++) {
            if(form==0 && x*x+z*z>40 || form==1 && x>1 && z<0) continue;
            at(p,x,-1,z,stone);
        }
        if(form==0) {
            // Horseshoe lookout: a curved broken parapet and three freestanding piers.
            for(int x=-5;x<=5;x++) for(int z=-5;z<=4;z++)
                if(x*x+z*z>=20 && x*x+z*z<=28 && Math.abs(x)>1)
                    for(int y=0;y<1+Math.floorMod(x+z,3);y++) at(p,x,y,z,stone);
        } else if(form==1) {
            // L-shaped workshop, with open walls and an offset roof.
            fill(p,-5,0,-6,-5,3,3,stone);fill(p,-5,0,-6,0,2,-6,stone);
            fill(p,-5,4,-6,-2,4,0,WEATHERED_COPPER);
            at(p,-3,0,-3,SMITHING_TABLE);at(p,-2,0,-3,BLAST_FURNACE);
        } else if(form==2) {
            // Gantry with exposed machinery, an overhead pipe and open loading lanes.
            for(int x:new int[]{-4,4}) fill(p,x,0,-3,x,5,-3,POLISHED_BASALT);
            fill(p,-4,5,-3,4,5,-3,OXIDIZED_COPPER);at(p,0,4,-3,CHAIN);
            fill(p,2,0,-4,3,1,-2,POLISHED_ANDESITE);
        } else if(form==3) {
            // Camp with two torn lean-tos.
            for(int side:new int[]{-1,1}) {
                fill(p,side*4,0,-4,side*4,2,2,STRIPPED_SPRUCE_LOG);
                fill(p,Math.min(side*4,side*2),3,-4,Math.max(side*4,side*2),3,0,BROWN_TERRACOTTA);
                at(p,side*3,0,-3,GRAY_WOOL);
            }
        } else if(form==4) {
            // Split storage yard with stacks, work surface and a broken fence.
            for(int z:new int[]{-5,-2,1}) {at(p,-4,0,z,HAY_BLOCK);at(p,-4,1,z,SPRUCE_TRAPDOOR);}
            fill(p,4,0,-5,4,1,1,IRON_BARS);at(p,3,0,-4,CRAFTING_TABLE);
        } else {
            // Ruined shrine with an arch and a side salvage cache.
            for(int x:new int[]{-3,3}) fill(p,x,0,-4,x,3,-4,CHISELED_STONE_BRICKS);
            fill(p,-3,4,-4,3,4,-4,STONE_BRICK_SLAB);at(p,0,0,-5,CRYING_OBSIDIAN);
        }
        at(p,0,2,-5,SOUL_LANTERN);
        String[] categories={"food","water","material","tool","medicine","weapon"};
        int count=stars>=4?4:2;
        for(int n=0;n<count;n++) {
            int x=n%2==0?-3:3,z=n<2?4:1;
            at(p,x,-1,z,stone);at(p,x,0,z,AIR);at(p,x,1,z,AIR);
            at(p,x-Integer.signum(x),0,z,AIR);at(p,x-Integer.signum(x),1,z,AIR);
            boolean advanced=stars>=4 && n>=2;
            if(!p.stock(x,0,z,new RuinPlan.Supply(advanced,false,advanced && n==3,
                    categories[Math.floorMod(variant+n,categories.length)])))
                throw new IllegalStateException("Invalid island salvage slot");
        }
        return p;
    }
    /** Compact finds fit narrow ridges and beaches that cannot accommodate an entire building. */
    private static RuinPlan.Layout cache(int variant,int stars) {
        var p=new RuinPlan.Layout();
        fill(p,-2,-1,-1,2,-1,1,COBBLESTONE);
        int count=stars>=4?4:2;
        String[] categories={"material","food","water","tool","medicine","weapon"};
        for(int n=0;n<count;n++) {
            int x=n%2==0?-2:2,z=n<2?1:-1;
            if(!p.stock(x,0,z,new RuinPlan.Supply(stars>=4 && n>=2,false,false,
                    categories[Math.floorMod(variant+n,6)]))) throw new IllegalStateException("Invalid compact cache");
        }
        at(p,0,0,-1,variant%2==0?COBBLESTONE_WALL:OAK_FENCE);
        at(p,0,1,-1,variant%2==0?SOUL_LANTERN:LANTERN);
        return p;
    }
    private static void at(RuinPlan.Layout p,int x,int y,int z,Block b) {p.set(new BlockPos(x,y,z),b.defaultBlockState());}
    private static void fill(RuinPlan.Layout p,int x0,int y0,int z0,int x1,int y1,int z1,Block b) {
        for(int x=x0;x<=x1;x++) for(int y=y0;y<=y1;y++) for(int z=z0;z<=z1;z++) at(p,x,y,z,b);
    }
}
