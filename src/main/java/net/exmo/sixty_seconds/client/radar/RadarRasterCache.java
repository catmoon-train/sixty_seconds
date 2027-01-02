package net.exmo.sixty_seconds.client.radar;

import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicLong;
import net.exmo.sixty_seconds.island.SixtySecondsIsland;
import net.exmo.sixty_seconds.island.SixtySecondsIslandGenerator;
import net.exmo.sixty_seconds.network.SixtySecondsSeaChartS2CPacket;

/** One bounded CPU worker; no GL, world access, blocking joins or synchronous fallback. */
public final class RadarRasterCache implements AutoCloseable {
    public static final int RESOLUTION=128,MAX_CACHED=48,MAX_QUEUED=8;
    public record Key(SixtySecondsSeaChartS2CPacket.Entry island,int version,int seaY) {
        public Key {
            Objects.requireNonNull(island);
            if(version<0 || version>net.exmo.sixty_seconds.island.SixtySecondsOceanWorldGen.CURRENT_VERSION) throw new IllegalArgumentException("Terrain version");
        }
    }
    private final ThreadPoolExecutor executor=new ThreadPoolExecutor(1,1,0,TimeUnit.SECONDS,
            new ArrayBlockingQueue<>(MAX_QUEUED),r->{var t=new Thread(r,"60s-radar-raster");t.setDaemon(true);t.setPriority(Thread.MIN_PRIORITY);return t;},new ThreadPoolExecutor.AbortPolicy());
    private final LinkedHashMap<Key,Future<int[]>> jobs=new LinkedHashMap<>(64,.75f,true);
    private boolean closed;
    public final AtomicLong samples=new AtomicLong();
    public int[] request(Key key) {
        if(closed) return null;
        Future<int[]> job=jobs.get(key);
        if(job==null) {
            if(executor.getQueue().remainingCapacity()==0) return null;
            try {job=executor.submit(()->raster(key,samples));jobs.put(key,job);}
            catch(RejectedExecutionException full) {return null;}
            while(jobs.size()>MAX_CACHED) {var it=jobs.entrySet().iterator();it.next().getValue().cancel(true);it.remove();executor.purge();}
        }
        if(job.isCancelled()) {jobs.remove(key);return null;}
        if(!job.isDone()) return null;
        try {return job.get();} catch(InterruptedException e) {Thread.currentThread().interrupt();return null;}
        catch(ExecutionException e) {jobs.remove(key);return null;}
    }
    public int pending() {return executor.getQueue().size()+executor.getActiveCount();}
    public int cached() {return jobs.size();}
    public static SixtySecondsIsland metadata(Key key) {
        var e=key.island();var i=new SixtySecondsIsland();
        i.id=e.id();i.level=e.level();i.seed=e.seed();i.type=e.type();i.shaped=key.version()>0;
        i.setClientTerrainVersion(key.version());i.centerX=e.centerX();i.centerZ=e.centerZ();
        i.radius=e.radius();i.seaY=key.seaY();i.evacNameIndex=e.evacNameIndex();
        i.namePrefix=e.namePrefix();i.nameSuffix=e.nameSuffix();i.isEvacuation=e.evacuation();return i;
    }
    public static int[] raster(Key key,AtomicLong counter) {
        var island=metadata(key);var e=key.island();int extent=SixtySecondsIslandGenerator.terrainRadius(island);
        int[] pixels=new int[RESOLUTION*RESOLUTION];double cell=2.0*extent/RESOLUTION;
        for(int y=0;y<RESOLUTION;y++) {
            if(Thread.currentThread().isInterrupted()) throw new CancellationException();
            double wz=e.centerZ()-extent+(y+.5)*cell;
            for(int x=0;x<RESOLUTION;x++) {
                float land=SixtySecondsIslandGenerator.landValue(island,e.centerX()-extent+(x+.5)*cell,wz);
                if(land<=SixtySecondsIslandGenerator.LAND_THRESHOLD) continue;
                int color=!e.unlocked()?0xff1d3835:e.evacuation()?0xffc5c578:e.hardcore()?0xffbc6552:
                        net.exmo.sixty_seconds.island.IslandMegastructures.is(island)?0xff7cb9c2:
                        land<SixtySecondsIslandGenerator.LAND_THRESHOLD+.08f?0xff82baa1:land>.58f?0xff326b56:0xff4d9471;
                pixels[y*RESOLUTION+x]=argbToAbgr(color);
            }
        }
        counter.addAndGet(pixels.length);return pixels;
    }
    public static int argbToAbgr(int color) {return color&0xff00ff00 | (color>>>16&255) | (color&255)<<16;}
    @Override public void close() {closed=true;for(var job:jobs.values()) job.cancel(true);jobs.clear();executor.shutdownNow();}
}

