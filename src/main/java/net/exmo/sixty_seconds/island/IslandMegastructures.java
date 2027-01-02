package net.exmo.sixty_seconds.island;

import com.google.common.cache.Cache;
import com.google.common.cache.CacheBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import java.util.*;

import static net.minecraft.world.level.block.Blocks.*;

/** Constructed islands: shared exact footprints, thin caissons, original districts and chunk-local replay.
 * No Lost Cities template, block palette or external resource is loaded or copied.
 */
public final class IslandMegastructures {
    private IslandMegastructures() {}
    private static final MegastructureKind[] KINDS=MegastructureKind.values();
    private record Key(long seed,int x,int z,int seaY,int version) {}
    private static final Cache<Key,RuinPlan> PLANS=CacheBuilder.newBuilder().maximumWeight(4_000_000)
            .weigher((Key k,RuinPlan p)->Math.max(1,p.blocks().size())).build();
    record Rect(int x0,int z0,int x1,int z1) {
        boolean has(double x,double z) {return x>=x0 && x<x1+1 && z>=z0 && z<z1+1;}
    }
    record Design(List<Rect> decks,int north,int radius) {
        boolean has(double x,double z) {
            if(x>=-5 && x<6 && z>=north-28 && z<north+19) return true;
            for(var r:decks) if(r.has(x,z)) return true;
            return false;
        }
    }
    private static final Map<MegastructureKind,Design> DESIGNS=new EnumMap<>(MegastructureKind.class);
    private static final Map<MegastructureKind,Design> LEGACY_DESIGNS=new EnumMap<>(MegastructureKind.class);
    static { for(var kind:KINDS) {DESIGNS.put(kind,design(kind,13));LEGACY_DESIGNS.put(kind,design(kind,12));} }

    public static boolean is(SixtySecondsIsland i) {return i.type==SixtySecondsIsland.Type.MEGASTRUCTURE;}
    public static MegastructureKind kind(SixtySecondsIsland i) {
        return KINDS[Math.floorMod(OceanGeneration.mix(i.seed^0x4D45474154595045L),KINDS.length)];
    }
    static Design design(SixtySecondsIsland i) {return (i.terrainVersion>=13?DESIGNS:LEGACY_DESIGNS).get(kind(i));}
    static void configure(SixtySecondsIsland i) {
        configure(i,SixtySecondsOceanWorldGen.CURRENT_VERSION);
    }
    static void configure(SixtySecondsIsland i,int version) {
        i.applyTerrainVersion(version);
        i.type=SixtySecondsIsland.Type.MEGASTRUCTURE; i.level=kind(i).stars;
        i.size=SixtySecondsIsland.Size.LARGE; i.radius=design(i).radius;
        i.hardcore=false; i.bossVariant=null;
    }
    static Rotation rotation(SixtySecondsIsland i) {return Rotation.values()[(int)(i.seed>>>61)&3];}
    static BlockPos world(SixtySecondsIsland i,int x,int y,int z) {
        return new BlockPos(x,y,z).rotate(rotation(i)).offset(i.centerX,i.seaY,i.centerZ);
    }
    private static double localX(SixtySecondsIsland i,double dx,double dz) {
        return switch(rotation(i)) {case NONE->dx;case CLOCKWISE_90->dz;case CLOCKWISE_180->-dx;case COUNTERCLOCKWISE_90->-dz;};
    }
    private static double localZ(SixtySecondsIsland i,double dx,double dz) {
        return switch(rotation(i)) {case NONE->dz;case CLOCKWISE_90->-dx;case CLOCKWISE_180->-dz;case COUNTERCLOCKWISE_90->dx;};
    }
    public static boolean footprint(SixtySecondsIsland i,double x,double z) {
        // Sample block centers, including rotated negative coordinates, with identical half-open edges.
        double dx=Math.floor(x)-i.centerX, dz=Math.floor(z)-i.centerZ;
        return design(i).has(localX(i,dx,dz),localZ(i,dx,dz));
    }
    private static int height(SixtySecondsIsland i,int x,int z) {
        var d=design(i);int base=kind(i).deckOffset;
        if(Math.abs(x)<=5 && z<d.north+18) {
            // Surface arrival pier descends one block per two horizontal blocks to flooded decks.
            return base<0 ? Math.max(base,3-Math.max(0,z-(d.north-18))/2) : base;
        }
        return base;
    }
    static int surface(SixtySecondsIsland i,int x,int z) {
        int lx=(int)localX(i,x-i.centerX,z-i.centerZ),lz=(int)localZ(i,x-i.centerX,z-i.centerZ);
        return i.seaY+height(i,lx,lz);
    }
    static void dock(SixtySecondsIsland i) {
        int arrival=kind(i).deckOffset<0?3:kind(i).deckOffset;
        var p=world(i,0,arrival+1,design(i).north-24);
        i.dockX=p.getX();i.dockY=p.getY();i.dockZ=p.getZ();
    }
    static boolean contains(SixtySecondsIsland i,BlockPos p) {
        return p.getY()>=i.seaY+Math.min(-4,kind(i).deckOffset-3) && p.getY()<=i.seaY+72
                && footprint(i,p.getX(),p.getZ());
    }
    static int lootTarget(SixtySecondsIsland i) {return 2*IslandSupplies.baseline(i.level,i.radius)+24;}
    static RuinPlan plan(SixtySecondsIsland i) {
        return PLANS.asMap().computeIfAbsent(new Key(i.seed,i.centerX,i.centerZ,i.seaY,i.terrainVersion),k->new Builder(i).build());
    }
    static void clearCache() {PLANS.invalidateAll();}

    private static Design design(MegastructureKind kind,int version) {
        // Distinct massing and open-water cuts: wharves, courtyards, twin hulls, rings and radial arms.
        int[][] rs=MegastructureBlueprints.load(kind,version).decks().toArray(int[][]::new);
        var decks=new ArrayList<Rect>();int north=0,south=0,radius=0;
        for(var r:rs) {decks.add(new Rect(r[0],r[1],r[2],r[3]));north=Math.min(north,r[1]);south=Math.max(south,r[3]);}
        // Bridges are authored in each masterplan, so dock fingers and water courts retain their own shape.
        if(version<13) {
            decks.add(new Rect(-7,north,7,south));decks.add(new Rect(rs[0][0],-7,Math.max(0,Arrays.stream(rs).mapToInt(r->r[2]).max().orElse(0)),7));
            for(var r:rs) {int x=(r[0]+r[2])/2,z=(r[1]+r[3])/2;
                decks.add(new Rect(Math.min(0,x)-3,z-3,Math.max(0,x)+3,z+3));
                decks.add(new Rect(x-3,Math.min(0,z)-3,x+3,Math.max(0,z)+3));}
        }
        for(var r:decks) for(int x:new int[]{r.x0,r.x1}) for(int z:new int[]{r.z0,r.z1}) radius=Math.max(radius,(int)Math.ceil(Math.hypot(x,z)));
        radius=Math.max(radius,Math.abs(north-28))+3;
        return new Design(List.copyOf(decks),north,radius);
    }

    private static final class Builder {
        final SixtySecondsIsland island;final MegastructureKind kind;final Design design;final int floor;
        final MegastructureBlueprints.Blueprint blueprint;
        String currentRoom;
        final Map<BlockPos,BlockState> blocks=new HashMap<>();
        final Map<BlockPos,RuinPlan.Supply> boxes=new LinkedHashMap<>();
        final List<BlockPos> slots=new ArrayList<>(),guards=new ArrayList<>();
        final Block wall,accent,glass,pavement;
        Builder(SixtySecondsIsland i) {
            island=i;kind=kind(i);design=design(i);floor=kind.deckOffset;
            blueprint=MegastructureBlueprints.load(kind,i.terrainVersion);currentRoom=blueprint.room();
            wall=MegastructureBlueprints.state(blueprint.wall()).getBlock();
            accent=MegastructureBlueprints.state(blueprint.accent()).getBlock();
            glass=MegastructureBlueprints.state(blueprint.glass()).getBlock();
            pavement=MegastructureBlueprints.state(blueprint.pavement()).getBlock();
        }
        void put(int x,int y,int z,Block block) {put(x,y,z,block.defaultBlockState());}
        void put(int x,int y,int z,BlockState state) {blocks.put(new BlockPos(x,y,z),state);}
        void fill(int x0,int y0,int z0,int x1,int y1,int z1,Block block) {
            for(int x=x0;x<=x1;x++) for(int z=z0;z<=z1;z++) for(int y=y0;y<=y1;y++) put(x,y,z,block);
        }
        Block fluid(int y) {return y<=0?WATER:AIR;}
        RuinPlan build() {
            deck();landmarks();districts();weathering();boarding();furnishSupplies();
            // The dry arrival platform is always clear, even on flooded complexes.
            for(int x=-3;x<=3;x++) for(int z=design.north-26;z<=design.north-21;z++)
                for(int y=(floor<0?3:floor)+1;y<=(floor<0?3:floor)+4;y++) put(x,y,z,AIR);
            Map<BlockPos,BlockState> output=new HashMap<>(blocks.size());
            blocks.forEach((p,s)->output.put(world(island,p.getX(),p.getY(),p.getZ()),s.rotate(rotation(island))));
            Map<BlockPos,RuinPlan.Supply> supplies=new LinkedHashMap<>();
            boxes.forEach((p,s)->supplies.put(world(island,p.getX(),p.getY(),p.getZ()),s));
            var posts=guards.stream().map(p->world(island,p.getX(),p.getY(),p.getZ())).toList();
            int radius=design.radius;
            return new RuinPlan(RuinPlan.SiteKey.land(island,kind.template()),kind.template(),island.seed,
                    rotation(island),new BlockPos(island.centerX,island.seaY,island.centerZ),island.dockPos(),
                    new RuinPlan.Bounds(island.centerX-radius,island.centerZ-radius,island.centerX+radius,island.centerZ+radius),
                    new ChunkIndexedMap<>(output),Collections.unmodifiableMap(supplies),posts);
        }
        void deck() {
            int r=design.radius;
            for(int x=-r;x<=r;x++) for(int z=-r;z<=r;z++) if(design.has(x,z)) {
                int y=height(island,x,z);
                put(x,y-2,z,POLISHED_DEEPSLATE);put(x,y-1,z,GRAY_CONCRETE);
                boolean edge=!design.has(x-1,z)||!design.has(x+1,z)||!design.has(x,z-1)||!design.has(x,z+1);
                put(x,y,z,edge?accent:(Math.abs(x)<=2 || Math.abs(z)<=2)?SMOOTH_STONE:pavement);
                put(x,y+1,z,fluid(y+1));put(x,y+2,z,fluid(y+2));
                if(edge && !(Math.abs(x)<=5 && z<design.north+20)) put(x,y+1,z,IRON_BARS);
                if(x%24==0 && z%24==0) {
                    fill(x,y-8,z,x,y-3,z,POLISHED_DEEPSLATE);
                    put(x,y+1,z,SEA_LANTERN);
                }
                if(Math.abs(x)==6 && z%18==0) {
                    fill(x,y+1,z,x,y+3,z,wall);put(x,y+4,z,SEA_LANTERN);
                }
            }
        }
        void weathering() {
            for(var change:blueprint.wear()) {
                var state=MegastructureBlueprints.state(change.block());
                int y=floor+change.y();
                if(state.isAir() && y<=0) state=WATER.defaultBlockState();
                put(change.x(),y,change.z(),state);
            }
        }
        void boarding() {
            // Reapply the reserved arrival corridor after the skyline, including its descent into wet halls.
            for(int x=-5;x<=5;x++) for(int z=design.north-28;z<design.north+18;z++) {
                int y=height(island,x,z);
                put(x,y-2,z,POLISHED_DEEPSLATE);put(x,y-1,z,GRAY_CONCRETE);put(x,y,z,SMOOTH_STONE);
                for(int dy=1;dy<=3;dy++) put(x,y+dy,z,fluid(y+dy));
            }
        }
        void districts() {
            for(var building:blueprint.buildings()) {
                currentRoom=building.room();
                building(building.form(),building.x(),building.z(),building.rx(),building.rz(),building.floors());
            }
            currentRoom=blueprint.room();
            for(var detail:blueprint.details()) detail(detail.module(),detail.x(),floor,detail.z(),true);
        }
        void building(String form,int cx,int cz,int rx,int rz,int floors) {
            if(form.equals("rotunda") || form.equals("observation")) {rotunda(cx,cz,rx,rz,floors);return;}
            if(form.equals("terraced") && rx>=18) {
                int core=Math.max(8,rx/3),wing=(rx-core)/2;
                hall(cx,cz,core,rz,floors);
                for(int side:new int[]{-1,1})hall(cx+side*(core+wing),cz,wing,Math.max(8,rz-3),Math.max(1,floors-2));
                return;
            }
            hall(cx,cz,rx,rz,floors);int top=floor+floors*6;
            switch(form) {
                case "hall" -> {}
                case "frame" -> {
                    for(int y=floor+1;y<top;y++)if((y-floor)%6!=0) {
                        for(int x=cx-rx+2;x<cx+rx-1;x++)if(Math.floorMod(x-cx,6)!=0)for(int side:new int[]{-1,1})put(x,y,cz+side*rz,fluid(y));
                        for(int z=cz-rz+2;z<cz+rz-1;z++)if(Math.floorMod(z-cz,6)!=0)for(int side:new int[]{-1,1})put(cx+side*rx,y,z,fluid(y));
                    }
                    for(int x=cx-rx+2;x<cx+rx-1;x++)for(int z=cz-rz+2;z<cz+rz-1;z++)
                        put(x,top,z,Math.floorMod(x-cx,6)==0 || Math.floorMod(z-cz,9)==0?accent:glass);
                }
                case "vault","hangar","basilica","gable","terraced" -> {
                    boolean arch=form.equals("vault") || form.equals("hangar");
                    int rise=form.equals("basilica")?12:form.equals("gable")?6:9;
                    for(int dx=-rx;dx<=rx;dx++) {
                        double q=Math.abs(dx)/(double)Math.max(1,rx);int h=(int)Math.round(rise*(arch?Math.sqrt(Math.max(0,1-q*q)):1-q));
                        for(int z=cz-rz;z<=cz+rz;z++) {
                            put(cx+dx,top+1+h,z,arch && Math.floorMod(z-cz,9)>1?glass:accent);
                            if(z==cz-rz || z==cz+rz)for(int y=top+1;y<top+1+h;y++)put(cx+dx,y,z,dx%5==0?wall:glass);
                        }
                    }
                    if(form.equals("basilica"))for(int side:new int[]{-1,1})for(int z=cz-rz+6;z<cz+rz;z+=10) {
                        fill(cx+side*rx,floor+1,z,cx+side*rx,top+4,z,CHISELED_STONE_BRICKS);
                        spire(cx+side*(rx-2),z,floors*6+3);
                    }
                }
                case "arcade" -> {
                    for(int x=cx-rx+3;x<cx+rx-2;x++)if(Math.floorMod(x-cx,7)>1)for(int y=floor+1;y<=floor+4;y++)
                        for(int side:new int[]{-1,1})put(x,y,cz+side*rz,fluid(y));
                    for(int z=cz-rz+3;z<cz+rz-2;z++)if(Math.floorMod(z-cz,7)>1)for(int y=floor+1;y<=floor+4;y++)
                        for(int side:new int[]{-1,1})put(cx+side*rx,y,z,fluid(y));
                    for(int x=cx-rx+2;x<cx+rx-1;x+=5)for(int side:new int[]{-1,1}) {
                        fill(x,top+1,cz+side*(rz-2),x,top+3,cz+side*(rz-2),accent);
                        put(x,top+4,cz+side*(rz-2),STONE_BRICK_SLAB);
                    }
                }
                default -> throw new IllegalArgumentException("Unknown building form "+form);
            }
        }
        void rotunda(int cx,int cz,int rx,int rz,int floors) {
            int top=floor+floors*6;
            for(int x=-rx;x<=rx;x++)for(int z=-rz;z<=rz;z++) {
                double q=x*x/(double)(rx*rx)+z*z/(double)(rz*rz);if(q>1)continue;
                boolean edge=(x*x/(double)((rx-1)*(rx-1))+z*z/(double)((rz-1)*(rz-1)))>=1;
                for(int y=floor+1;y<=top;y++) {int dy=y-floor;
                    put(cx+x,y,cz+z,dy%6==0?wall:edge?(dy%6==3||dy%6==4?glass:dy%6==1?accent:wall):fluid(y));
                }
                if(edge)put(cx+x,top+1,cz+z,accent);
            }
            for(int d=-2;d<=2;d++)for(int depth=0;depth<=2;depth++)for(int y=floor+1;y<=floor+3;y++) {
                put(cx+d,y,cz-rz+depth,fluid(y));put(cx+d,y,cz+rz-depth,fluid(y));
                put(cx-rx+depth,y,cz+d,fluid(y));put(cx+rx-depth,y,cz+d,fluid(y));
            }
            for(int f=0;f<floors;f++) {int y=floor+f*6;
                for(int x=-rx+8;x<=rx-8;x+=12)for(int z=-rz+8;z<=rz-8;z+=12)
                    if(Math.abs(x)>3 && Math.abs(z)>3 && (Math.pow(Math.abs(x)+4,2)/(rx*(double)rx)+Math.pow(Math.abs(z)+4,2)/(rz*(double)rz))<.88)detail(currentRoom,cx+x,y,cz+z,false);
                for(int x:new int[]{-4,4}){slots.add(new BlockPos(cx+x,y+1,cz));put(cx+x,y+5,cz,SEA_LANTERN);}
            }
            // Fixed radial ladder cuts every intermediate floor, with open landings on its inward side.
            int lx=cx-rx+3,lz=cz+3;
            for(int y=floor+1;y<=top;y++) {put(lx-1,y,lz,wall);put(lx,y,lz,LADDER.defaultBlockState().setValue(LadderBlock.FACING,Direction.EAST).setValue(BlockStateProperties.WATERLOGGED,y<=0));put(lx+1,y,lz,fluid(y));}
            for(int x=-rx;x<=rx;x++)for(int z=-rz;z<=rz;z++) {double q=x*x/(double)(rx*rx)+z*z/(double)(rz*rz);
                if(q<=1)put(cx+x,top+2+(int)(6*Math.sqrt(1-q)),cz+z,Math.floorMod(x,7)==0?accent:glass);}
            guards.add(new BlockPos(cx,floor+1,cz));
        }
        void hall(int cx,int cz,int rx,int rz,int storeys) {
            int top=floor+storeys*6;
            for(int x=cx-rx;x<=cx+rx;x++) for(int z=cz-rz;z<=cz+rz;z++) for(int y=floor+1;y<=top;y++) {
                int dy=y-floor;boolean edge=x==cx-rx||x==cx+rx||z==cz-rz||z==cz+rz;
                Block b=dy%6==0?wall:edge?(dy%6==3||dy%6==4?glass:wall):fluid(y);
                if(edge && dy%6==1) b=accent;
                put(x,y,z,b);
            }
            // Four wide portals feed open interior aisles. No sealed loot rooms.
            for(int d=-1;d<=1;d++) for(int y=floor+1;y<=floor+3;y++) {
                put(cx+d,y,cz-rz,fluid(y));put(cx+d,y,cz+rz,fluid(y));
                put(cx-rx,y,cz+d,fluid(y));put(cx+rx,y,cz+d,fluid(y));
            }
            for(int f=0;f<storeys;f++) {
                int y=floor+f*6;
                for(int dx=6;dx<=rx-4;dx+=12) for(int dz=6;dz<=rz-4;dz+=12)
                    for(int sx:new int[]{-1,1}) for(int sz:new int[]{-1,1}) detail(currentRoom,cx+sx*dx,y,cz+sz*dz,false);
                for(int side:new int[]{-1,1}) put(cx+side*4,y+5,cz,SEA_LANTERN);
                if(y>=0) guards.add(new BlockPos(cx,y+1,cz));
                // Continuous ladder shaft, solid backing and open landings on every floor.
                for(int ly=y+1;ly<=y+6;ly++) {
                    put(cx-rx+1,ly,cz-rz+2,wall);
                    put(cx-rx+2,ly,cz-rz+2,LADDER.defaultBlockState().setValue(LadderBlock.FACING,Direction.EAST)
                            .setValue(BlockStateProperties.WATERLOGGED,ly<=0));
                    put(cx-rx+3,ly,cz-rz+2,fluid(ly));
                }
            }
            fill(cx-rx,top+1,cz-rz,cx+rx,top+1,cz-rz,accent);
            fill(cx-rx,top+1,cz+rz,cx+rx,top+1,cz+rz,accent);
            put(cx,top+1,cz,SEA_LANTERN);
            guards.add(new BlockPos(cx,floor+1,cz));
            facade(cx,cz,rx,rz,top);
        }
        void detail(String module,int x,int y,int z,boolean exterior) {
            for(var voxel:MegastructureBlueprints.room(module)) {
                int px=x+voxel.x(),py=y+voxel.y(),pz=z+voxel.z();
                var at=new BlockPos(px,py,pz);
                if(exterior && (!design.has(px,pz) || height(island,px,pz)!=y)) continue;
                if(voxel.stock()) {slots.add(at);continue;}
                if(exterior && !clear(at)) continue;
                var state=voxel.state();
                if(state.hasProperty(BlockStateProperties.WATERLOGGED)) state=state.setValue(BlockStateProperties.WATERLOGGED,py<=0);
                put(px,py,pz,state);
            }
        }
        void facade(int cx,int cz,int rx,int rz,int top) {
            // Sills, buttresses, drainpipes, roof plants/vents and entrance signs belong to the authored facade family.
            boolean gothic=blueprint.facade().equals("gothic"),sealed=blueprint.facade().equals("sealed");
            for(int x=-rx+4;x<rx-2;x+=6) for(int side:new int[]{-1,1}) {
                for(int y=floor+1;y<top;y++) if(gothic || y%6==0) put(cx+x,y,cz+side*rz,gothic?CHISELED_STONE_BRICKS:accent);
                put(cx+x,top+1,cz+side*(rz-2),sealed?IRON_BARS:STONE_BRICK_SLAB);
            }
            for(int z=-rz+4;z<rz-2;z+=6) for(int side:new int[]{-1,1})
                for(int y=floor+1;y<top;y++) if(y%6==0) put(cx+side*rx,y,cz+z,accent);
            for(int side:new int[]{-1,1}) {
                fill(cx+side*(rx-1),top+1,cz-2,cx+side*(rx-1),top+2,cz+2,SMOOTH_STONE_SLAB);
                put(cx+side*(rx-1),top+3,cz,IRON_TRAPDOOR);
                put(cx+side*3,floor+3,cz-rz-1,OAK_WALL_SIGN.defaultBlockState().setValue(WallSignBlock.FACING,Direction.NORTH)
                        .setValue(BlockStateProperties.WATERLOGGED,floor+3<=0));
            }
            // Colored canopy emphasizes the open main doorway without obstructing its three-block clearance.
            fill(cx-3,floor+4,cz-rz-2,cx+3,floor+4,cz-rz-1,accent);
            for(int side:new int[]{-1,1}) put(cx+side*4,floor+3,cz-rz-1,SEA_LANTERN);
        }
        void landmarks() {
            currentRoom=blueprint.room();
            for(var feature:blueprint.features()) {
                int[] a=feature.args();
                switch(feature.form()) {
                    case "hall" -> hall(a[0],a[1],a[2],a[3],a[4]);
                    case "rotunda","observation","terraced","frame","vault","hangar","basilica","gable","arcade" -> building(feature.form(),a[0],a[1],a[2],a[3],a[4]);
                    case "canopy" -> canopy(a[0],a[1],a[2]);
                    case "mast" -> mast(a[0],a[1],a[2]);
                    case "containers" -> containers(a[0],a[1],a[2]);
                    case "crane" -> crane(a[0],a[1],a[2],a[3]!=0);
                    case "tank" -> tank(a[0],a[1],a[2],a[3]);
                    case "pipe" -> pipe(a[0],a[1],a[2],a[3]);
                    case "greenhouse" -> greenhouse(a[0],a[1],a[2],a[3]);
                    case "cross" -> cross(a[0],a[1],a[2]);
                    case "helipad" -> helipad(a[0],a[1],a[2]);
                    case "dome" -> dome(a[0],a[1],a[2],a[3]);
                    case "turbine" -> turbine(a[0],a[1],a[2]);
                    case "hull" -> hull(a[0],a[1],a[2],a[3]);
                    case "spire" -> spire(a[0],a[1],a[2]);
                    default -> throw new IllegalArgumentException("Unknown authored feature "+feature.form());
                }
            }
        }
        void canopy(int x,int z,int r) {
            for(int dx=-r;dx<=r;dx++) for(int dz=-r;dz<=r;dz++) if(design.has(x+dx,z+dz)) {
                put(x+dx,floor+6,z+dz,((dx+dz)/4&1)==0?accent:WHITE_WOOL);
                if(Math.abs(dx)==r && Math.abs(dz)==r) fill(x+dx,floor+1,z+dz,x+dx,floor+5,z+dz,wall);
            }
        }
        void tank(int cx,int cz,int radius,int h) {
            for(int dx=-radius;dx<=radius;dx++) for(int dz=-radius;dz<=radius;dz++) {
                double d=Math.hypot(dx,dz);if(d>radius) continue;
                for(int y=1;y<=h;y++) put(cx+dx,floor+y,cz+dz,d>=radius-1.5 || y==h ? (y%7==0?accent:wall):fluid(floor+y));
            }
            // Opposed maintenance portals and a lit, loot-bearing equipment floor.
            for(int d=-1;d<=1;d++) for(int depth=0;depth<=2;depth++) for(int y=1;y<=3;y++) {
                put(cx+d,floor+y,cz-radius+depth,fluid(floor+y));put(cx+d,floor+y,cz+radius-depth,fluid(floor+y));}
            for(int dx:new int[]{-4,4}) {slots.add(new BlockPos(cx+dx,floor+1,cz));put(cx+dx,floor+5,cz,SEA_LANTERN);}
            guards.add(new BlockPos(cx,floor+1,cz));
        }
        void pipe(int x0,int x1,int z,int h) {
            for(int x=x0;x<=x1;x++) {put(x,floor+h,z,accent);put(x,floor+h+1,z,accent);
                if((x-x0)%24==0) fill(x,floor+1,z-1,x,floor+h-1,z-1,wall);}
        }
        void mast(int x,int z,int h) {
            fill(x-1,floor+1,z-1,x+1,floor+h,z+1,wall);
            for(int y=8;y<h;y+=9) {fill(x-7,floor+y,z,x+7,floor+y,z,accent);put(x,floor+y,z+2,SEA_LANTERN);}
            put(x,floor+h+1,z,SEA_LANTERN);
        }
        void crane(int x,int z,int h,boolean large) {
            int reach=large?28:10;
            fill(x,floor+1,z,x+2,floor+h,z+2,YELLOW_CONCRETE);
            fill(x-reach/2,floor+h,z,x+reach,floor+h+1,z+2,YELLOW_CONCRETE);
            fill(x+reach,floor+5,z+1,x+reach,floor+h-1,z+1,CHAIN);
            put(x+reach,floor+4,z+1,IRON_BLOCK);
        }
        void containers(int cx,int cz,int count) {
            for(int n=0;n<count;n++) for(int side:new int[]{-1,1}) {
                int z=cz+n*12-12,x=cx+side*8;
                fill(x-3,floor+1,z-4,x+3,floor+4,z+4,accent);
                fill(x-2,floor+1,z-3,x+2,floor+3,z+4,fluid(floor+1));
                slots.add(new BlockPos(x,floor+1,z));
            }
        }
        void greenhouse(int cx,int cz,int rx,int rz) {
            hall(cx,cz,rx,rz,2);
            for(int x=cx-rx+4;x<=cx+rx-4;x+=5) for(int z=cz-rz+4;z<=cz+rz-4;z++) {
                if(Math.abs(z-cz)<=2) continue;
                put(x,floor,z,DIRT);put(x,floor+1,z,OAK_LEAVES.defaultBlockState().setValue(LeavesBlock.PERSISTENT,true));
            }
            for(int x=cx-rx+1;x<cx+rx;x++) for(int z=cz-rz+1;z<cz+rz;z++) put(x,floor+12,z,glass);
        }
        void dome(int cx,int cz,int r,int h) {
            int base=kind==MegastructureKind.RADAR_CITADEL && cx==0 && cz==0 ? floor+37 : floor+1;
            for(int x=-r;x<=r;x++) for(int z=-r;z<=r;z++) {
                double q=(x*x+z*z)/(double)(r*r);if(q>1) continue;
                int y=base+3+(int)(h*Math.sqrt(1-q)*.65);
                put(cx+x,y,cz+z,glass);
                if(Math.hypot(x,z)>r-1.5) for(int a=base;a<y;a++) put(cx+x,a,cz+z,accent);
            }
            for(int d=-2;d<=2;d++) for(int depth=0;depth<=2;depth++) for(int y=base;y<=base+2;y++) {
                put(cx+d,y,cz-r+depth,fluid(y));put(cx+d,y,cz+r-depth,fluid(y));}
            if(base==floor+1) {
                for(int dx:new int[]{-6,6}) slots.add(new BlockPos(cx+dx,floor+1,cz));
                guards.add(new BlockPos(cx,floor+1,cz));
            }
        }
        void turbine(int x,int z,int h) {
            mast(x,z,h);for(int d=-18;d<=18;d++) {
                put(x+d,floor+h,z,WHITE_CONCRETE);put(x,floor+h+d,z,WHITE_CONCRETE);
            }
        }
        void helipad(int cx,int cz,int r) {
            for(int x=-r;x<=r;x++) for(int z=-r;z<=r;z++) if(x*x+z*z<=r*r && design.has(cx+x,cz+z))
                put(cx+x,floor,cz+z,(Math.abs(x)==6 && Math.abs(z)<10 || z==0 && Math.abs(x)<6)?WHITE_CONCRETE:GREEN_CONCRETE);
            for(int x:new int[]{-r,r}) put(cx+x,floor+1,cz,SEA_LANTERN);
        }
        void hull(int cx,int cz,int rx,int rz) {
            for(int z=-rz;z<=rz;z++) {
                int width=Math.max(3,(int)(rx*Math.min(1,(rz-Math.abs(z)+6)/24.0)));
                for(int x=-width;x<=width;x++) {
                    put(cx+x,floor+3,cz+z,accent);
                    if(Math.abs(x)==width) fill(cx+x,floor+1,cz+z,cx+x,floor+5,cz+z,wall);
                }
            }
            hall(cx,cz-rz/3,rx-4,19,4);
            // Boarding ramps reach the raised hull deck from the island promenade.
            for(int y=0;y<=3;y++) for(int x=-2;x<=2;x++) put(cx+x,floor+y,cz+rz+3-y,SMOOTH_STONE);
        }
        void cross(int x,int y,int z) {fill(x-2,y,z-9,x+2,y,z+9,RED_CONCRETE);fill(x-9,y,z-2,x+9,y,z+2,RED_CONCRETE);}
        void spire(int x,int z,int h) {
            for(int y=0;y<15;y++) {int r=Math.max(0,7-y/2);fill(x-r,floor+h+y,z-r,x+r,floor+h+y,z+r,DEEPSLATE_TILES);}
        }
        boolean clear(BlockPos p) {
            var s=blocks.get(p);return s==null||s.isAir()||s.is(WATER);
        }
        boolean accessible(BlockPos p) {
            var below=blocks.get(p.below());if(below==null || !below.isSolidRender(null,p.below()) || !clear(p)||!clear(p.above())) return false;
            for(var d:Direction.Plane.HORIZONTAL) {var a=p.relative(d);if(clear(a)&&clear(a.above())&&!boxes.containsKey(a)) return true;}
            return false;
        }
        void furnishSupplies() {
            // Furnish after all massing, so a landmark can never bury or overwrite a supply box.
            var candidates=new LinkedHashSet<BlockPos>();
            int r=design.radius;
            for(int x=-r;x<=r;x+=8) for(int z=-r;z<=r;z+=8) if(design.has(x,z)
                    && Math.abs(x)>10 && Math.abs(z)>10 && z>design.north+8) candidates.add(new BlockPos(x,height(island,x,z)+1,z));
            var ordered=new ArrayList<>(new LinkedHashSet<>(slots));
            var random=new Random(island.seed^0x535550504C59L);Collections.shuffle(ordered,random);
            var outside=new ArrayList<>(candidates);Collections.shuffle(outside,random);ordered.addAll(outside);
            int target=lootTarget(island);
            for(var at:ordered) {
                if(boxes.size()>=target) break;
                if(!accessible(at)) continue;
                boolean crowded=false;for(var d:Direction.Plane.HORIZONTAL) if(boxes.containsKey(at.relative(d)) || boxes.containsKey(at.relative(d,2))) crowded=true;
                if(crowded) continue;
                int n=boxes.size();boolean advanced=n%10<kind.stars+1;
                String[] categories=categories();String category=categories[n%categories.length];
                boxes.put(at,new RuinPlan.Supply(advanced,false,n%9==0,category));
            }
            if(boxes.size()<target) throw new IllegalStateException("Insufficient accessible supply slots for "+kind+": "+boxes.size()+"/"+target);
            guards.removeIf(p->!clear(p)||!clear(p.above())||boxes.containsKey(p));
        }
        String[] categories() {
            return switch(kind) {
                case OCEAN_HOSPITAL,RESCUE_HUB,QUARANTINE_ARCOLOGY->new String[]{"medicine","medicine","water","food","tool","material"};
                case KELP_FARM,SEED_ARK,FISHERY,TIDAL_MARKET->new String[]{"food","food","water","medicine","tool","material"};
                case PRISON,MISSILE_ATOLL,RADAR_CITADEL->new String[]{"weapon","weapon","medicine","tool","material","food","water"};
                default->new String[]{"tool","material","material","weapon","medicine","food","water"};
            };
        }
    }
}
