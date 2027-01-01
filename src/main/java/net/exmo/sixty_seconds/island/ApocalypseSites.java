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
    private final RuinPlan.Layout p=new RuinPlan.Layout();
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
        var layout=layout(template,island.seed^template,island.terrainVersion>=10);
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
        return layout(template,seed,false);
    }
    static RuinPlan.Layout layout(int template,long seed,boolean furnished) {
        var b=new ApocalypseSites(seed);
        if(template==NUCLEAR) b.nuclear();
        else if(template>=COOLING && template<=SUBSTATION) b.nuclearAnnex(template);
        else if(template>=CITY && template<CITY+6) b.city(template-CITY);
        else if(template==FLESH) b.flesh();
        else if(template>=SURVIVOR && template<=BREACHED_SMALL) b.base(template);
        else if(template>=LIGHTHOUSE && template<LIGHTHOUSE+3) b.lighthouse(template-LIGHTHOUSE);
        else if(template==EVACUATION) b.evacuation();
        else if(template==FROST_STATION) b.frostStation();
        else throw new IllegalArgumentException("Unknown apocalypse template "+template);
        if(furnished && (template==NUCLEAR || template>=CITY && template<CITY+6)) b.furnish(template);
        return b.p;
    }
    private void furnish(int template) {
        if(template==NUCLEAR) {
            for(int floor=0;floor<3;floor++) for(int cx:new int[]{-28,22}) {
                int y=floor*5;
                // Service racks, cable trenches and grated partitions leave the reactor aisles clear.
                for(int z:new int[]{-33,-27}) {
                    fill(cx-13,y,z,cx-9,y+1,z,Blocks.WEATHERED_COPPER);
                    fill(cx+9,y,z,cx+13,y+1,z,Blocks.POLISHED_ANDESITE);
                    at(cx+11,y+2,z,Blocks.REDSTONE_LAMP);
                }
                stock(cx-12,y,-3,"material",true);stock(cx+10,y,-3,"tool",floor>0);
            }
            for(int floor=0;floor<4;floor++) {
                int y=floor*5;
                fill(12,y,24,18,y,24,Blocks.SMOOTH_STONE_SLAB);
                for(int x:new int[]{13,17}) {at(x,y+1,24,panel());at(x,y,26,Blocks.SPRUCE_STAIRS);}
                stock(30,y,32,"medicine",floor>0);stock(18,y,36,"food",false);
            }
        } else {
            int style=template-CITY;int floors=switch(style) {case 0,5->5;case 1,4->4;case 2->6;default->3;};
            for(int floor=0;floor<floors;floor++) {
                int y=floor*5;
                // Four furnished bays around a wide cross corridor, each with its own doorway.
                for(int side:new int[]{-1,1}) for(int z:new int[]{-12,8}) {
                    int x=side*11;
                    fill(x-5,y,z-5,x+5,y+2,z-5,Blocks.LIGHT_GRAY_CONCRETE);
                    fill(x-1,y,z-5,x+1,y+1,z-5,Blocks.AIR);
                    Block use=switch(style) {case 1->Blocks.WHITE_WOOL;case 2->Blocks.BROWN_WOOL;case 4->Blocks.BOOKSHELF;case 5->Blocks.CAULDRON;default->Blocks.CRAFTING_TABLE;};
                    fill(x-3,y,z-2,x-1,y,z+1,use);
                    at(x+3,y,z,style==1?Blocks.BREWING_STAND:style==2?Blocks.FURNACE:Blocks.SMITHING_TABLE);
                    at(x,y+3,z,Blocks.SEA_LANTERN);
                    stock(x+3,y,z+3,style==1?"medicine":style==2?"food":style==3?"weapon":"material",floor>0);
                }
            }
            // Roof machinery and a stepped silhouette break up the flat rectangular shell.
            int top=floors*5;
            fill(-14,top,-13,-8,top+2,-7,Blocks.WEATHERED_COPPER);
            fill(7,top,5,15,top+1,11,Blocks.POLISHED_ANDESITE);
            fill(-18,top,-19,-18,top+6,-19,Blocks.IRON_BARS);
            if(style==1) {
                // Low emergency wing turns the hospital into a connected, asymmetric compound.
                fill(-28,0,-9,-28,3,9,Blocks.WHITE_CONCRETE);
                fill(-28,0,-9,-21,3,-9,Blocks.WHITE_CONCRETE);
                fill(-28,0,9,-21,3,9,Blocks.WHITE_CONCRETE);
                fill(-28,4,-9,-21,4,9,Blocks.WEATHERED_COPPER);
                fill(-28,0,-1,-28,2,1,Blocks.AIR);fill(-21,0,-1,-21,2,1,Blocks.AIR);
                fill(-26,0,-6,-24,0,-4,Blocks.WHITE_WOOL);at(-24,3,5,Blocks.SEA_LANTERN);
            } else if(style==4) {
                // A multi-floor mall atrium keeps perimeter shops and galleries connected.
                for(int f=1;f<=floors;f++) fill(-4,f*5-1,-6,4,f*5-1,6,Blocks.AIR);
                fill(-4,top+1,-6,4,top+1,6,Blocks.LIGHT_BLUE_STAINED_GLASS);
                for(int f=1;f<floors;f++) for(int x:new int[]{-5,5}) fill(x,f*5,-6,x,f*5,6,Blocks.IRON_BARS);
            } else if(style==0) {
                fill(-18,top,-15,-9,top+4,-6,Blocks.STONE_BRICKS);
                fill(-17,top+1,-16,-10,top+3,-16,Blocks.GRAY_STAINED_GLASS);
            }
        }
    }
    private void at(int x,int y,int z,Block block) { p.set(new BlockPos(x,y,z),block.defaultBlockState()); }
    private void fill(int x0,int y0,int z0,int x1,int y1,int z1,Block block) {
        for(int x=x0;x<=x1;x++) for(int z=z0;z<=z1;z++) for(int y=y0;y<=y1;y++) at(x,y,z,block);
    }
    private void floor(int rx,int rz,Block material) { fill(-rx,-1,-rz,rx,-1,rz,material); }
    private void stock(int x,int y,int z,String category,boolean advanced) {
        // Stock has a solid shelf and an unobstructed inward-facing aisle. fit also verifies actual reachability.
        fill(x,y,z,x,y+1,z,Blocks.AIR);
        fill(x-Integer.signum(x),y,z,x-Integer.signum(x),y+1,z,Blocks.AIR);
        at(x,y-1,z,Blocks.POLISHED_ANDESITE);
        if(!p.stock(x,y,z,new RuinPlan.Supply(advanced,false,advanced,category)))
            throw new IllegalStateException("Unusable stock slot "+x+","+y+","+z);
    }
    private static Block casing() { return ModBlocks.REACTOR_CASING.isBound()?ModBlocks.REACTOR_CASING.get():Blocks.IRON_BLOCK; }
    private static Block panel() { return ModBlocks.REACTOR_CONTROL_PANEL.isBound()?ModBlocks.REACTOR_CONTROL_PANEL.get():Blocks.SMITHING_TABLE; }
    private static Block barrel() { return ModBlocks.NUCLEAR_WASTE_BARREL.isBound()?ModBlocks.NUCLEAR_WASTE_BARREL.get():Blocks.YELLOW_CONCRETE; }
    private void room(int cx,int cz,int rx,int rz,int floors,Block wall,Block stripe,boolean damage) {
        int height=floors*5-1;
        // Reserved terrain contains no plants here. Retain walls and floors, not vast air volumes.
        for(int y=-1;y<=height;y++) {
            if(y==-1 || (y+1)%5==0 || y==height) fill(cx-rx,y,cz-rz,cx+rx,y,cz+rz,y==height?stripe:Blocks.SMOOTH_STONE);
            else {
                fill(cx-rx,y,cz-rz,cx+rx,y,cz-rz,wall); fill(cx-rx,y,cz+rz,cx+rx,y,cz+rz,wall);
                fill(cx-rx,y,cz-rz,cx-rx,y,cz+rz,wall); fill(cx+rx,y,cz-rz,cx+rx,y,cz+rz,wall);
                if(y%5==1 || y%5==2) {
                    for(int x=cx-rx+2;x<cx+rx-1;x+=4) { at(x,y,cz-rz,Blocks.GRAY_STAINED_GLASS);at(x,y,cz+rz,Blocks.GRAY_STAINED_GLASS); }
                }
            }
        }
        // Two ground-level exits and a continuous exterior stair with landings for every floor.
        fill(cx-1,0,cz-rz,cx+1,2,cz-rz,Blocks.AIR);
        fill(cx-1,0,cz+rz,cx+1,2,cz+rz,Blocks.AIR);
        for(int f=0;f<floors;f++) {
            int y=f*5;
            for(int n=0;n<5;n++) {
                int z=cz+rz-2-f*6-n;
                for(int x=cx+rx+1;x<=cx+rx+2;x++) {
                    fill(x,y+n,z,x,y+n+4,z,Blocks.AIR);
                    p.step(new BlockPos(x,y+n,z),Direction.NORTH);
                }
            }
            int z=cz+rz-7-f*6;
            fill(cx+rx,y+5,z,cx+rx+2,y+7,z,Blocks.AIR);
            fill(cx+rx-2,y+4,z,cx+rx+2,y+4,z,Blocks.SMOOTH_STONE);
            at(cx-rx+2,y+3,cz-rz+2,Blocks.SEA_LANTERN);
            // Recognisable interior use: bunks, work benches and equipment, never blocking the middle aisle.
            for(int x=cx-rx+2;x<=cx+rx-4;x+=5) {
                at(x,y,cz-rz+2,Blocks.CRAFTING_TABLE); at(x,y,cz+rz-2,Blocks.GRAY_WOOL);
            }
        }
        if(damage) {
            fill(cx-rx,0,cz-2,cx-rx+1,3,cz+1,Blocks.AIR);
            fill(cx-rx+1,0,cz+3,cx-rx+3,0,cz+4,Blocks.COBBLESTONE);
            fill(cx-3,height,cz-rz+1,cx+2,height,cz-rz+3,Blocks.AIR);
            at(cx+rx-2,1,cz-rz+1,Blocks.COBWEB);
        }
    }
    private void nuclear() {
        floor(59,48,Blocks.CRACKED_STONE_BRICKS);
        // Two reactor halls, turbine hall, a three-storey control wing and linked service corridors.
        room(-28,-19,18,19,3,casing(),Blocks.WEATHERED_COPPER,true);
        room(22,-19,18,19,3,casing(),Blocks.WEATHERED_COPPER,true);
        room(-28,27,18,13,2,Blocks.GRAY_CONCRETE,Blocks.BLACK_CONCRETE,true);
        room(24,27,17,13,4,Blocks.LIGHT_GRAY_CONCRETE,Blocks.RED_TERRACOTTA,true);
        fill(-9,-1,-41,3,-1,41,Blocks.POLISHED_ANDESITE);
        fill(-49,-1,4,48,-1,11,Blocks.POLISHED_ANDESITE);
        for(int x:new int[]{-28,22}) {
            fill(x-4,0,-23,x+4,7,-15,casing());
            fill(x-2,1,-21,x+2,5,-17,Blocks.LIME_STAINED_GLASS);
            at(x,6,-19,Blocks.SEA_LANTERN);
            // A pair of side aisles passes each sealed reactor vessel.
            fill(x-15,0,-19,x-7,0,-19,panel());
            fill(x-15,1,-19,x-7,2,-19,Blocks.AIR);
        }
        for(int x=-40;x<=-16;x+=8) {
            fill(x,0,24,x+3,2,31,Blocks.POLISHED_BASALT);
            fill(x+1,3,25,x+2,3,30,Blocks.LIGHTNING_ROD);
        }
        for(int y:new int[]{0,5,10,15}) for(int x=14;x<=31;x+=4) at(x,y,19,panel());
        for(int z=-44;z<=44;z+=8) { at(-54,0,z,Blocks.YELLOW_CONCRETE);at(54,0,z,Blocks.BLACK_CONCRETE); }
        for(int n=0;n<4;n++) {
            if(n<3) stock(-41,n*5,-6,"weapon",true);
            stock(35,n*5,37,"medicine",true);
            if(n<3) stock(35,n*5,-6,"material",true);
            if(n<2) stock(-41,n*5,35,"tool",true);
        }
        for(int z:new int[]{-32,1,23,43}) { p.guard(-6,z);p.guard(48,z); }
        for(int x:new int[]{-59,59}) {
            fill(x,0,-48,x,2,48,Blocks.IRON_BARS);
            fill(x,0,14,x,2,18,Blocks.AIR);
        }
    }
    private void nuclearAnnex(int template) {
        floor(18,17,Blocks.CRACKED_STONE_BRICKS);
        if(template==COOLING) {
            for(int cx:new int[]{-9,9}) for(int y=0;y<25;y++) {
                double radius=6.5-Math.sin(y/24.0*Math.PI)*2.5;
                for(int x=cx-7;x<=cx+7;x++) for(int z=-7;z<=7;z++) {
                    double d=Math.hypot(x-cx,z);
                    if(d>=radius-1 && d<=radius && !(y<3 && Math.abs(x-cx)<2)) at(x,y,z,casing());
                }
            }
            fill(-17,0,12,16,0,12,Blocks.WEATHERED_COPPER);
            stock(-14,0,15,"tool",true);
        } else {
            room(0,0,12,11,2,template==LAB?Blocks.WHITE_CONCRETE:Blocks.GRAY_CONCRETE,Blocks.WEATHERED_COPPER,true);
            if(template==WASTE) {
                for(int x:new int[]{-8,-5,5,8}) for(int z:new int[]{-6,-2,3}) at(x,0,z,barrel());
            } else if(template==LAB) {
                for(int z=-7;z<7;z+=4) {at(-8,0,z,Blocks.BREWING_STAND);at(8,0,z,panel());}
            } else for(int x:new int[]{-7,7}) {fill(x,0,-7,x,4,6,casing());at(x,5,0,Blocks.LIGHTNING_ROD);}
            stock(-9,0,7,"material",true); stock(9,5,7,"medicine",true);
        }
        p.guard(0,14); p.guard(15,0);
    }
    private void city(int style) {
        floor(30,31,Blocks.CRACKED_STONE_BRICKS);
        Block wall=switch(style) {case 0->Blocks.STONE_BRICKS;case 1->Blocks.WHITE_CONCRETE;case 2->Blocks.BRICKS;case 3->Blocks.GRAY_CONCRETE;case 4->Blocks.LIGHT_GRAY_CONCRETE;default->Blocks.CYAN_TERRACOTTA;};
        int floors=switch(style) {case 0->5;case 1->4;case 2->6;case 3->3;case 4->4;default->5;};
        room(0,0,21,23,floors,wall,Blocks.OXIDIZED_COPPER,true);
        // City hall colonnade, hospital cross, apartments/balconies, tram depot, mall and waterworks.
        if(style==0) {
            for(int x=-18;x<=18;x+=6) fill(x,0,26,x,7,26,Blocks.QUARTZ_PILLAR);
            fill(-22,8,25,22,8,27,Blocks.QUARTZ_SLAB);
        } else if(style==1) {
            fill(-1,21,24,1,27,24,Blocks.RED_CONCRETE);fill(-4,23,24,4,25,24,Blocks.RED_CONCRETE);
            for(int y=0;y<20;y+=5) for(int z=-16;z<=16;z+=8) {at(-15,y,z,Blocks.WHITE_WOOL);at(15,y,z,Blocks.WHITE_WOOL);}
        } else if(style==2) {
            for(int y=4;y<30;y+=5) {fill(-21,y,24,21,y,26,Blocks.STONE_BRICK_SLAB);fill(-21,y+1,26,21,y+1,26,Blocks.IRON_BARS);fill(-1,y+1,23,1,y+3,23,Blocks.AIR);}
        } else if(style==3) {
            for(int x:new int[]{-9,9}) for(int z=-18;z<=18;z++) at(x,0,z,Blocks.RAIL);
            fill(-14,0,24,14,7,24,Blocks.AIR);
            fill(-4,0,-3,4,3,6,Blocks.WEATHERED_COPPER);
        } else if(style==4) {
            for(int y=0;y<20;y+=5) for(int x:new int[]{-13,13}) {fill(x,y,-14,x,y+2,-10,Blocks.BOOKSHELF);fill(x,y,9,x,y+1,15,Blocks.ORANGE_TERRACOTTA);}
            fill(-14,21,-16,14,21,16,Blocks.GRAY_STAINED_GLASS);
        } else {
            for(int x:new int[]{-12,12}) {fill(x-3,0,-9,x+3,3,-3,Blocks.WEATHERED_COPPER);fill(x-2,4,-8,x+2,4,-4,Blocks.WATER);}
            fill(-20,0,27,20,1,27,Blocks.WEATHERED_COPPER);
        }
        // Cracked streets, working warning lamps, gutters and a redundant side entrance.
        for(int z=-29;z<=29;z+=7) {at(-27,0,z,Blocks.SEA_LANTERN);at(27,-1,z,Blocks.YELLOW_CONCRETE);}
        for(int y=0;y<floors*5;y+=5) {
            stock(-17,y,18,style==1?"medicine":style==3?"weapon":"material",true);
            stock(17,y,-18,style==4?"food":"tool",true);
        }
        p.guard(0,27);p.guard(-26,0);p.guard(26,-20);p.guard(0,-27);
    }
    private void base(int template) {
        boolean small=(template&1)==1, army=template>=MILITARY, broken=breached(template);
        int rx=small?10:24,rz=small?11:25;
        floor(rx,rz,army?Blocks.CRACKED_STONE_BRICKS:Blocks.COARSE_DIRT);
        for(int x:new int[]{-rx,rx}) fill(x,0,-rz,x,2,rz,army?Blocks.IRON_BARS:Blocks.SPRUCE_FENCE);
        fill(-rx,0,-rz,rx,2,-rz,army?Blocks.GRAY_CONCRETE:Blocks.SPRUCE_PLANKS);
        if(small) {
            room(0,-2,6,6,1,army?Blocks.GRAY_CONCRETE:Blocks.SPRUCE_PLANKS,Blocks.BROWN_TERRACOTTA,broken);
            at(-8,0,6,army?Blocks.SMITHING_TABLE:Blocks.COMPOSTER);
            fill(5,0,7,8,0,8,Blocks.HAY_BLOCK);
        } else {
            room(-11,-8,8,11,2,army?Blocks.GRAY_CONCRETE:Blocks.SPRUCE_PLANKS,Blocks.BROWN_TERRACOTTA,broken);
            room(12,-9,7,10,1,army?Blocks.GRAY_CONCRETE:Blocks.BRICKS,Blocks.WEATHERED_COPPER,broken);
            fill(-20,4,8,-5,4,19,army?Blocks.GREEN_TERRACOTTA:Blocks.YELLOW_WOOL);
            for(int x:new int[]{-20,-5}) for(int z:new int[]{8,19}) fill(x,0,z,x,3,z,Blocks.SPRUCE_FENCE);
            for(int x=-17;x<=-8;x+=3) at(x,0,10,army?Blocks.SMITHING_TABLE:Blocks.CRAFTING_TABLE);
            fill(8,0,10,16,0,17,Blocks.DIRT);
            for(int z=10;z<=17;z+=3) fill(8,1,z,16,1,z,army?Blocks.GREEN_WOOL:Blocks.MOSS_CARPET);
            // Water cistern, beds, radio mast and scrap-reinforced gate define the compound.
            fill(19,0,6,22,3,10,Blocks.WEATHERED_COPPER);
            fill(12,0,21,12,13,21,Blocks.IRON_BARS); at(12,14,21,Blocks.REDSTONE_BLOCK);
            stock(-17,0,0,"food",false);stock(17,0,-2,army?"weapon":"water",army);
        }
        fill(-2,0,-rz,2,2,-rz,Blocks.AIR);
        if(broken) {
            fill(-rx,0,2,-rx+2,3,7,Blocks.AIR);fill(-rx+1,0,8,-rx+4,1,10,Blocks.COBBLESTONE);
            fill(3,0,rz-4,6,0,rz-2,Blocks.BLACKSTONE);at(4,1,rz-3,Blocks.COBWEB);
            fill(-3,-1,rz-8,1,-1,rz-6,Blocks.RED_NETHER_BRICKS);
        }
        p.guard(-3,rz-5);p.guard(3,rz-5);
    }
    private void lighthouse(int style) {
        int height=style==0?20:style==1?25:30,rx=style==2?5:4;
        floor(rx+3,rx+3,Blocks.CRACKED_STONE_BRICKS);
        // A continuous staircase winds around the outside; every level has a solid walkable landing.
        for(int y=0;y<=height;y++) {
            Block material=y%7<2?Blocks.RED_TERRACOTTA:style==1?Blocks.STONE_BRICKS:Blocks.WHITE_CONCRETE;
            for(int x=-rx;x<=rx;x++) for(int z=-rx;z<=rx;z++) if(Math.abs(x)==rx || Math.abs(z)==rx) at(x,y,z,material);
            if(y%5==4) fill(-rx,y,-rx,rx,y,rx,Blocks.SMOOTH_STONE);
        }
        fill(-1,0,rx,1,2,rx,Blocks.AIR);
        // Interior switchback stairs fit inside the tower and use five-block flights.
        for(int f=0;f*5<height;f++) {
            int y=f*5; boolean north=(f&1)==0;
            for(int n=0;n<5;n++) for(int x=-1;x<=1;x++) {
                int z=north?2-n:-2+n;fill(x,y+n,z,x,y+n+3,z,Blocks.AIR);
                p.step(new BlockPos(x,y+n,z),north?Direction.NORTH:Direction.SOUTH);
            }
            int z=north?-3:3;fill(-2,y+4,z,2,y+4,z,Blocks.SMOOTH_STONE);
        }
        fill(-rx-1,height+1,-rx-1,rx+1,height+1,rx+1,Blocks.SMOOTH_STONE);
        fill(-rx,height+2,-rx,rx,height+5,rx,Blocks.GLASS);
        fill(-rx+1,height+2,-rx+1,rx-1,height+4,rx-1,Blocks.AIR);
        fill(-2,height+2,-2,2,height+4,2,style==2?Blocks.SHROOMLIGHT:Blocks.SEA_LANTERN);
        fill(-rx-1,height+6,-rx-1,rx+1,height+6,rx+1,Blocks.WEATHERED_COPPER);
        // External daylight is functional even when the ruined lamp room is sealed.
    }
    private void evacuation() {
        floor(25,23,Blocks.STONE_BRICKS);
        room(-11,-4,9,13,2,Blocks.WHITE_CONCRETE,Blocks.GREEN_TERRACOTTA,false);
        room(12,-7,7,10,1,Blocks.GRAY_CONCRETE,Blocks.GREEN_TERRACOTTA,false);
        for(int x:new int[]{-25,25}) fill(x,0,-23,x,3,23,Blocks.IRON_BARS);
        fill(-25,0,-23,25,3,-23,Blocks.STONE_BRICKS);
        fill(-3,0,-23,3,3,-23,Blocks.AIR);
        fill(-4,-1,9,4,-1,22,Blocks.YELLOW_CONCRETE);
        for(int z=10;z<=22;z+=4) {at(-6,0,z,Blocks.SEA_LANTERN);at(6,0,z,Blocks.SEA_LANTERN);}
        for(int x=-18;x<=-5;x+=4) {at(x,0,5,Blocks.WHITE_WOOL);at(x,5,5,Blocks.WHITE_WOOL);}
        at(12,0,-12,Blocks.CARTOGRAPHY_TABLE);at(15,0,-12,Blocks.LECTERN);
        fill(12,0,15,12,16,15,Blocks.IRON_BARS);at(12,17,15,Blocks.SEA_LANTERN);
        // Deliberately no stock(), containers, encounter points or hostile actors.
    }
    private void frostStation() {
        floor(12,11,Blocks.PACKED_ICE);
        room(0,0,8,7,2,Blocks.SPRUCE_PLANKS,Blocks.WHITE_CONCRETE,true);
        fill(-10,0,8,-10,12,8,Blocks.IRON_BARS);at(-10,13,8,Blocks.SEA_LANTERN);
        at(5,0,-3,Blocks.SMOKER);stock(-5,0,4,"food",false);stock(5,5,4,"tool",false);
    }
    private void flesh() {
        floor(9,11,Blocks.RED_NETHER_BRICKS);
        for(int x:new int[]{-7,7}) for(int z=-8;z<=8;z+=4) {
            fill(x,0,z,x,5,z,Blocks.BONE_BLOCK);
            fill(Math.min(x,0),6,z,Math.max(x,0),6,z,Blocks.BONE_BLOCK);
        }
        fill(-3,0,-8,3,2,-5,Blocks.NETHER_WART_BLOCK);at(0,3,-6,Blocks.SHROOMLIGHT);
        stock(-5,0,4,"weapon",true);stock(5,0,4,"medicine",true);
        p.guard(-3,6);p.guard(3,-2);
    }
}
