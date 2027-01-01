package net.exmo.sixty_seconds.island;

import net.minecraft.world.level.ChunkPos;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.*;

/** Bounded legacy-index reconstruction from immutable generation metadata; never accesses a world/chunk. */
final class OceanSiteSurveyor {
    private static ThreadPoolExecutor executor;
    private OceanSiteSurveyor() {}
    static synchronized boolean submit(OceanGeneration world,long chunk,OceanSiteKnowledge knowledge,Runnable complete) {
        if(executor==null || executor.isShutdown()) executor=new ThreadPoolExecutor(1,1,0,TimeUnit.SECONDS,
                new ArrayBlockingQueue<>(32),r->{var t=new Thread(r,"60s-ocean-site-index");t.setDaemon(true);return t;});
        try {
            executor.execute(()->{
                try {knowledge.recordChunk(chunk,survey(world,chunk));}
                catch(RuntimeException error) {net.exmo.sixty_seconds.SixtySeconds.LOGGER.warn("[60s] Ocean site index survey failed for {}",chunk,error);}
                finally {complete.run();}
            });
            return true;
        } catch(RejectedExecutionException full) {return false;}
    }
    static List<OceanSiteKnowledge.Site> survey(OceanGeneration world,long chunk) {
        int x=ChunkPos.getX(chunk)*16,z=ChunkPos.getZ(chunk)*16;
        var islands=SixtySecondsOceanWorldGen.islandsForChunk(x,z,x+15,z+15,world);
        var result=new ArrayList<OceanSiteKnowledge.Site>();
        for(var plan:OceanRuinPlanner.seabed(x,z,world)) result.add(OceanSiteKnowledge.describe(plan,world));
        for(var plan:OceanRuinPlanner.land(x,z,islands,world)) result.add(OceanSiteKnowledge.describe(plan,world));
        return List.copyOf(result);
    }
    static synchronized void close() {if(executor!=null) {executor.shutdownNow();executor=null;}}
}
