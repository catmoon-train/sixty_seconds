package net.exmo.sixty_seconds.island;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.exmo.sixty_seconds.SixtySeconds;
import net.exmo.sixty_seconds.bridge.fabric.CommandRegistrationCallback;
import net.exmo.sixty_seconds.bridge.fabric.ServerTickEvents;
import net.minecraft.commands.*;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.*;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.material.Fluids;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.BooleanSupplier;

/** Bounded metadata search. Workers never access a level; only TP requests one destination chunk. */
public final class OceanStructureCommand {
    private OceanStructureCommand() {}
    private static final Map<String,String> TEMPLATE_KEYS=templateKeys();
    private static Map<String,String> templateKeys() {
        var keys=new HashMap<String,String>();
        OceanBlueprintResources.object("island_blueprints/template_keys.json").entrySet().forEach(e->keys.put(e.getKey(),e.getValue().getAsString()));
        return Map.copyOf(keys);
    }
    enum Category {
        island("普通岛屿"), megaisland("岛屿型巨构"), mega("岛上 mega 建筑"),
        large("大型建筑群"), harbour("港口"), ruin("遗迹、营地与前哨"), seabed("海底建筑");
        final String label;Category(String label) {this.label=label;}
    }
    record Target(String id,BlockPos at,boolean wet) {}
    record Result(Target target,int regions,int plans,int cells,boolean limited) {}
    record Query(OceanGeneration world,BlockPos from,Category category,String id,int radius) {}
    private static final int MAX_JOBS=4,MAX_PLANS=12,MAX_REGIONS=81,MAX_CELLS=768;
    private static final long SEARCH_NANOS=15_000_000_000L;
    private static final Map<UUID,Job> JOBS=new HashMap<>();
    private static final Map<UUID,Long> COOLDOWN=new HashMap<>();
    private static ThreadPoolExecutor executor;
    private static final TicketType<Integer> TICKET=TicketType.create("60s_structure_tp",Integer::compareTo,600);
    private static final class Job {
        final MinecraftServer server;final UUID player;final int entityId;final BlockPos start;final boolean teleport;
        final long expires=System.nanoTime()+45_000_000_000L;
        volatile boolean cancelled;Future<?> work;volatile Result result;volatile Throwable error;volatile boolean done;
        CompletableFuture<ChunkResult<ChunkAccess>> chunk;ChunkPos ticket;Target target;
        Job(ServerPlayer p,boolean teleport) {server=p.server;player=p.getUUID();entityId=p.getId();start=p.blockPosition();this.teleport=teleport;}
    }
    public static void register() {
        CommandRegistrationCallback.EVENT.register((dispatcher,registries,environment)-> {
            var root=Commands.literal("structure").requires(s->s.hasPermission(2));
            root.executes(c->{say(c.getSource(),"/60s structure list <分类> | find/tp <分类> [类型ID|any] [半径256..32768] | cancel");return 1;});
            root.then(Commands.literal("cancel").executes(c->{var p=c.getSource().getPlayerOrException();cancel(p.getUUID());say(c.getSource(),"结构查找与待执行的传送已取消。");return 1;}));
            var list=Commands.literal("list").executes(c->{for(var category:Category.values())say(c.getSource(),category.name()+"："+category.label);return 1;});
            for(var category:Category.values()) {
                list.then(Commands.literal(category.name()).executes(c->list(c.getSource(),category,1))
                        .then(Commands.argument("page",IntegerArgumentType.integer(1)).executes(c->list(c.getSource(),category,IntegerArgumentType.getInteger(c,"page")))));
            }
            root.then(list);
            for(boolean tp:new boolean[]{false,true}) {
                var action=Commands.literal(tp?"tp":"find");
                for(var category:Category.values()) action.then(Commands.literal(category.name())
                    .executes(c->start(c.getSource(),category,"any",8192,tp))
                    .then(Commands.argument("id",net.minecraft.commands.arguments.ResourceLocationArgument.id())
                        .suggests((c,b)->SharedSuggestionProvider.suggest(ids(category),b))
                        .executes(c->start(c.getSource(),category,net.minecraft.commands.arguments.ResourceLocationArgument.getId(c,"id").getPath(),8192,tp))
                        .then(Commands.argument("radius",IntegerArgumentType.integer(256,32768))
                            .executes(c->start(c.getSource(),category,net.minecraft.commands.arguments.ResourceLocationArgument.getId(c,"id").getPath(),IntegerArgumentType.getInteger(c,"radius"),tp)))));
                root.then(action);
            }
            dispatcher.register(Commands.literal("60s").then(root));
        });
        ServerTickEvents.END_SERVER_TICK.register(OceanStructureCommand::tick);
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(OceanStructureCommand::stop);
    }
    private static void stop(net.neoforged.neoforge.event.server.ServerStoppingEvent event) {
        for(var job:List.copyOf(JOBS.values())) if(job.server==event.getServer())cancel(job.player);
        COOLDOWN.clear();if(executor!=null){executor.shutdownNow();executor=null;}
    }
    static Category category(int template,boolean seabed) {
        if(seabed)return Category.seabed;
        if(MegastructureKind.fromTemplate(template)!=null)return Category.megaisland;
        var d=IslandDistricts.definition(template);
        if(d!=null)return d.kind().startsWith("mega")?Category.mega:d.kind().equals("large")?Category.large:Category.harbour;
        return Category.ruin;
    }
    static String id(int template) {
        var kind=MegastructureKind.fromTemplate(template);if(kind!=null)return kind.key();
        var d=IslandDistricts.definition(template);if(d!=null)return d.key();
        if(template>=0 && template<40)return TEMPLATE_KEYS.getOrDefault("ruin/"+template,Integer.toString(template));
        if(template>=100 && template<100+SixtySecondsIsland.Type.values().length)return "small/"+SixtySecondsIsland.Type.values()[template-100].name().toLowerCase(Locale.ROOT);
        if(template>=140 && template<140+OceanSeabedTerrain.Type.values().length)return "seabed/"+OceanSeabedTerrain.Type.values()[template-140].name().toLowerCase(Locale.ROOT);
        if(template>=200 && template<=202 || template>=220 && template<=222)return TEMPLATE_KEYS.get("common/"+(template%20));
        if(template>=300 && template<400)return TEMPLATE_KEYS.getOrDefault("apocalypse/"+template,Integer.toString(template));
        if(template>=400 && template<10_000)return TEMPLATE_KEYS.get("outpost/"+((template-400)%48));
        var theme=ExpeditionTheme.template(template);if(theme!=null)return "expedition/"+theme.key;
        if(template==CoastalSites.POST)return "coastal/post";
        if(template==CoastalSites.STATION)return "coastal/station";
        return Integer.toString(template);
    }
    static List<String> ids(Category category) {
        var ids=new TreeSet<String>();ids.add("any");
        if(category==Category.island)for(var type:SixtySecondsIsland.Type.values()) {if(type!=SixtySecondsIsland.Type.MEGASTRUCTURE)ids.add(type.name().toLowerCase(Locale.ROOT));}
        else if(category==Category.megaisland)for(var kind:MegastructureKind.values())ids.add(kind.key());
        else if(category==Category.mega || category==Category.large || category==Category.harbour) {
            for(var d:IslandDistricts.definitions())if(category(d.template(),false)==category)ids.add(d.key());
        }
        else {
            if(category==Category.ruin) {
                for(int template=0;template<40;template++)ids.add(id(template));
                for(int template=100;template<100+SixtySecondsIsland.Type.values().length-1;template++)ids.add(id(template));
                for(int template=200;template<=202;template++)ids.add(id(template));
                for(int template=400;template<448;template++)ids.add(id(template));
                for(String key:TEMPLATE_KEYS.keySet())if(key.startsWith("apocalypse/"))ids.add(TEMPLATE_KEYS.get(key));
                ids.add("coastal/post");
            } else {
                for(int template=0;template<=22;template++)ids.add(id(template));
                for(int template=140;template<140+OceanSeabedTerrain.Type.values().length;template++)ids.add(id(template));
                for(int template=220;template<=222;template++)ids.add(id(template));
                ids.add("coastal/station");
            }
            for(var theme:ExpeditionTheme.values())ids.add("expedition/"+theme.key);
            if(category==Category.seabed)for(var d:IslandDistricts.definitions())if(d.kind().equals("large"))ids.add(d.key());
        }
        return List.copyOf(ids);
    }
    private static int list(CommandSourceStack source,Category category,int page) {
        var entries=ids(category);int pages=(entries.size()+11)/12;
        if(page>pages){source.sendFailure(Component.literal("页码超出范围，最多 "+pages+" 页。"));return 0;}
        say(source,category.label+"（"+page+"/"+pages+"）："+String.join(", ",entries.subList((page-1)*12,Math.min(page*12,entries.size()))));
        return 1;
    }
    private static int start(CommandSourceStack source,Category category,String id,int radius,boolean tp) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        var player=source.getPlayerOrException();
        if(!SixtySeconds.isOcean(player.serverLevel())) {source.sendFailure(Component.literal("请先进入当前存档的海洋维度，再查找结构。"));return 0;}
        if(!ids(category).contains(id)) {source.sendFailure(Component.literal("未知类型，请使用 /60s structure list "+category.name()+" 查看。"));return 0;}
        long now=System.nanoTime();
        if(JOBS.containsKey(player.getUUID())) {source.sendFailure(Component.literal("已有查找或传送任务，使用 /60s structure cancel 取消。"));return 0;}
        if(JOBS.size()>=MAX_JOBS || now<COOLDOWN.getOrDefault(player.getUUID(),0L)) {source.sendFailure(Component.literal("查找繁忙，请稍后重试。"));return 0;}
        var world=OceanGeneration.of(player.serverLevel());
        var query=new Query(world,player.blockPosition(),category,id,radius);var job=new Job(player,tp);
        // Capture only immutable point metadata; no chunk coverage set or world object goes to the worker.
        var known=SixtySecondsIslands.get(player.serverLevel()).siteKnowledge.nearby(query.from(),radius,4096);
        if(executor==null || executor.isShutdown())executor=new ThreadPoolExecutor(1,1,0,TimeUnit.SECONDS,new ArrayBlockingQueue<>(MAX_JOBS),r->{var t=new Thread(r,"60s-structure-find");t.setDaemon(true);t.setPriority(Thread.MIN_PRIORITY);return t;});
        JOBS.put(job.player,job);COOLDOWN.put(job.player,now+3_000_000_000L);
        try {job.work=executor.submit(()-> {try {job.result=search(query,known,()->job.cancelled);}catch(RuntimeException error){job.error=error;}finally{job.done=true;}});}
        catch(RejectedExecutionException full) {JOBS.remove(job.player);source.sendFailure(Component.literal("查找队列已满。"));return 0;}
        say(source,"正在后台查找"+category.label+"（"+radius+" 格），不加载沿途区块。");return 1;
    }
    static Result search(Query q,List<OceanSiteKnowledge.Site> known,BooleanSupplier cancelled) {
        long deadline=System.nanoTime()+SEARCH_NANOS;Target best=null;int regions=0,plans=0,cells=0;boolean limited=false;
        for(var site:known)if(category(site.template(),site.seabed())==q.category && matches(q,id(site.template())))best=closer(q,best,new Target(id(site.template()),site.position(),site.seabed()));
        if(q.category==Category.seabed) {
            int cx=Math.floorDiv(q.from.getX(),OceanSeabedRuins.SPACING),cz=Math.floorDiv(q.from.getZ(),OceanSeabedRuins.SPACING);
            int rings=Math.min(14,1+q.radius/OceanSeabedRuins.SPACING);
            outer:for(int r=0;r<=rings;r++)for(int x=-r;x<=r;x++)for(int z=-r;z<=r;z++) {
                if(Math.max(Math.abs(x),Math.abs(z))!=r)continue;
                if(cancelled.getAsBoolean() || Thread.currentThread().isInterrupted() || System.nanoTime()>deadline || cells>=MAX_CELLS){limited=true;break outer;}
                cells++;var plan=OceanRuinPlanner.candidate(cx+x,cz+z,q.world);
                if(plan!=null && matches(q,id(plan.template())) && OceanRuinPlanner.wins(cx+x,cz+z,plan.bounds(),q.world))best=closer(q,best,new Target(id(plan.template()),plan.entrance(),true));
            }
            limited=true;
        } else {
            int size=SixtySecondsOceanWorldGen.REGION_BLOCKS;int cx=Math.floorDiv(q.from.getX(),size),cz=Math.floorDiv(q.from.getZ(),size);
            var tiles=new ArrayList<int[]>();int reach=Math.min(8,2+q.radius/size);
            for(int x=cx-reach;x<=cx+reach;x++)for(int z=cz-reach;z<=cz+reach;z++)tiles.add(new int[]{x,z});
            tiles.sort(Comparator.comparingDouble(a->Math.hypot((a[0]+.5)*size-q.from.getX(),(a[1]+.5)*size-q.from.getZ())));
            outer:for(var tile:tiles) {
                if(cancelled.getAsBoolean() || Thread.currentThread().isInterrupted() || System.nanoTime()>deadline || regions>=MAX_REGIONS){limited=true;break;}
                regions++;var islands=new ArrayList<>(SixtySecondsOceanWorldGen.planRegion(tile[0],tile[1],q.world));
                islands.sort(Comparator.comparingDouble(i->i.distSqr(q.from.getX(),q.from.getZ())));
                for(var island:islands) {
                    if(island.distSqr(q.from.getX(),q.from.getZ())>Math.pow(q.radius+island.radius,2))continue;
                    if(q.category==Category.island || q.category==Category.megaisland) {
                        boolean mega=IslandMegastructures.is(island);if(mega!=(q.category==Category.megaisland))continue;
                        String id=mega?IslandMegastructures.kind(island).key():island.type==null?"tropical":island.type.name().toLowerCase(Locale.ROOT);
                        if(matches(q,id))best=closer(q,best,new Target(id,island.dockPos(),false));
                    } else if(!IslandMegastructures.is(island) && !island.isEvacuation) {
                        if(cancelled.getAsBoolean() || System.nanoTime()>deadline || plans>=MAX_PLANS){limited=true;break outer;}
                        if(q.category==Category.mega && island.radius<(q.world.version()>=13?280:440))continue;
                        if(!q.id.equals("any") && (q.category==Category.mega || q.category==Category.large || q.category==Category.harbour)
                                && IslandDistricts.definitions().stream().noneMatch(d->d.key().equals(q.id) && d.types().contains(island.type)))continue;
                        plans++;for(var plan:OceanRuinPlanner.sites(island,q.world))if(category(plan.template(),false)==q.category && matches(q,id(plan.template())))best=closer(q,best,new Target(id(plan.template()),plan.entrance(),false));
                    }
                }
            }
        }
        return new Result(best,regions,plans,cells,limited);
    }
    private static boolean matches(Query q,String id) {return q.id.equals("any") || q.id.equals(id);}
    private static long distance(BlockPos a,BlockPos b) {long x=(long)a.getX()-b.getX(),z=(long)a.getZ()-b.getZ();return x*x+z*z;}
    private static Target closer(Query q,Target best,Target target) {
        long d=distance(q.from,target.at);if(d>(long)q.radius*q.radius || Math.abs((long)target.at.getX())>29_999_000 || Math.abs((long)target.at.getZ())>29_999_000)return best;
        return best==null || d<distance(q.from,best.at) || d==distance(q.from,best.at) && target.at.asLong()<best.at.asLong()?target:best;
    }
    private static void tick(MinecraftServer server) {
        long now=System.nanoTime();COOLDOWN.entrySet().removeIf(e->e.getValue()<now && !JOBS.containsKey(e.getKey()));
        for(var job:List.copyOf(JOBS.values())) {
            if(job.server!=server)continue;var player=server.getPlayerList().getPlayer(job.player);
            if(player==null || !SixtySeconds.isOcean(player.serverLevel()) || !player.isAlive() || player.blockPosition().distSqr(job.start)>64*64 || now>job.expires) {
                if(player!=null)player.sendSystemMessage(Component.literal("结构任务已取消（超时、移动过远或状态改变）。"));cancel(job.player);continue;
            }
            if(!job.done)continue;
            if(job.error!=null) {SixtySeconds.LOGGER.warn("[60s] Structure search failed",job.error);player.sendSystemMessage(Component.literal("结构查找失败，详细原因已写入日志。"));cancel(job.player);continue;}
            if(job.chunk==null) {
                var result=job.result;job.target=result.target;
                if(job.target==null) {player.sendSystemMessage(Component.literal("本次有界搜索未找到匹配结构；可更换位置或类型后重试。区域="+result.regions+"，岛屿规划="+result.plans+"，海底候选="+result.cells));cancel(job.player);continue;}
                var at=job.target.at;
                player.sendSystemMessage(Component.literal("找到 "+job.target.id+"："+at.getX()+" "+at.getY()+" "+at.getZ()+"（当前海洋；搜索范围内的候选，不保证全局最近）。"));
                if(!job.teleport){cancel(job.player);continue;}
                var level=player.serverLevel();
                if(!level.getWorldBorder().isWithinBounds(at)){player.sendSystemMessage(Component.literal("目标在世界边界外。"));cancel(job.player);continue;}
                job.ticket=new ChunkPos(at);level.getChunkSource().addRegionTicket(TICKET,job.ticket,0,player.getId());
                try {job.chunk=level.getChunkSource().getChunkFuture(job.ticket.x,job.ticket.z,ChunkStatus.FULL,true);}
                catch(RuntimeException error){player.sendSystemMessage(Component.literal("目标区块无法加载，传送已取消。"));cancel(job.player);}
                continue;
            }
            if(!job.chunk.isDone())continue;
            try {
                var loaded=job.chunk.getNow(null);
                var chunk=loaded==null?null:loaded.orElse(null);
                var at=chunk==null?null:safe(chunk,job.target.at,job.target.wet);
                if(at==null)player.sendSystemMessage(Component.literal("目标区块未成功加载或入口没有安全落点，传送已取消。"));
                else {player.teleportTo(player.serverLevel(),at.getX()+.5,at.getY(),at.getZ()+.5,player.getYRot(),player.getXRot());player.sendSystemMessage(Component.literal("已传送至 "+job.target.id+(job.target.wet?"（水下入口）":"")));}
            }catch(RuntimeException error){SixtySeconds.LOGGER.warn("[60s] Structure destination failed",error);player.sendSystemMessage(Component.literal("目标区块加载失败，传送已取消。"));}
            finally {cancel(job.player);}
        }
    }
    static BlockPos safe(ChunkAccess chunk,BlockPos entrance,boolean wet) {
        for(int r=0;r<=4;r++)for(int dy=0;dy<=8;dy++)for(int x=-r;x<=r;x++)for(int z=-r;z<=r;z++) {
            if(Math.max(Math.abs(x),Math.abs(z))!=r)continue;var p=entrance.offset(x,dy,z);
            if(!chunk.getPos().equals(new ChunkPos(p)) || chunk.isOutsideBuildHeight(p) || chunk.isOutsideBuildHeight(p.above()))continue;
            var feet=chunk.getBlockState(p);var head=chunk.getBlockState(p.above());var floor=chunk.getBlockState(p.below());
            boolean space=(feet.isAir() || feet.is(net.minecraft.world.level.block.Blocks.WATER)) && (head.isAir() || head.is(net.minecraft.world.level.block.Blocks.WATER));
            boolean water=feet.getFluidState().is(Fluids.WATER) && head.getFluidState().is(Fluids.WATER);
            if(space && (wet && water || feet.getFluidState().isEmpty() && head.getFluidState().isEmpty() && floor.getFluidState().isEmpty()
                    && floor.isFaceSturdy(chunk,p.below(),net.minecraft.core.Direction.UP)) && !floor.is(net.minecraft.world.level.block.Blocks.MAGMA_BLOCK))return p;
        }
        return null;
    }
    private static void cancel(UUID player) {
        var job=JOBS.remove(player);if(job==null)return;job.cancelled=true;if(job.work!=null)job.work.cancel(true);
        if(executor!=null)executor.purge();
        if(job.ticket!=null) {var level=job.server.getLevel(SixtySeconds.OCEAN_DIMENSION);
            if(level!=null)level.getChunkSource().removeRegionTicket(TICKET,job.ticket,0,job.entityId);}
    }
    private static void say(CommandSourceStack source,String message) {source.sendSuccess(()->Component.literal(message),false);}
}
