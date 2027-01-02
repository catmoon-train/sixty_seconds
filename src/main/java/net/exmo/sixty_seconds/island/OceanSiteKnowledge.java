package net.exmo.sixty_seconds.island;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import java.util.*;

/** Per-dimension, persistent point metadata. No world, chunk, entity or block layouts are retained. */
final class OceanSiteKnowledge {
    record Site(String key,int x,int y,int z,int template,boolean seabed,boolean locator) {
        boolean valid() {
            return key!=null && !key.isEmpty() && key.length()<=256 && Math.abs((long)x)<=30_000_000
                    && Math.abs((long)z)<=30_000_000 && y>=-2048 && y<=2048 && template>=0
                    && (template<10_001 || MegastructureKind.fromTemplate(template)!=null || IslandDistricts.definition(template)!=null);
        }
        BlockPos position() {return new BlockPos(x,y,z);}
    }
    record Snapshot(List<Site> sites,Set<Long> chunks,long revision) {}
    private final Map<String,Site> sites=new HashMap<>();
    private final Map<Long,Map<String,Site>> buckets=new HashMap<>();
    private final Set<Long> chunks=new HashSet<>();
    private long revision;

    private static long bucket(int x,int z) {return ChunkPos.asLong(Math.floorDiv(x,256),Math.floorDiv(z,256));}
    static Site describe(RuinPlan plan,OceanGeneration world) {
        var at=plan.entrance();boolean seabed=plan.siteKey().seabed();
        boolean core=seabed && (plan.template()==CoastalSites.STATION || ExpeditionTheme.template(plan.template())!=null
                || world.modern() && plan.template()==20 || plan.template()>=61000 && plan.template()<61100);
        return new Site(plan.siteKey().storageKey()+"/"+plan.template()+"/"+at.asLong(),at.getX(),at.getY(),at.getZ(),plan.template(),seabed,core);
    }
    synchronized void load(List<Site> saved,Set<Long> surveyed) {
        sites.clear();buckets.clear();chunks.clear();
        for(var site:saved) put(site);
        chunks.addAll(surveyed);revision=0;
    }
    private void put(Site site) {
        if(!site.valid()) throw new IllegalArgumentException("Invalid ocean site metadata: template="+site.template()
                +", position="+site.position()+", key="+site.key());
        var old=sites.put(site.key(),site);
        if(site.equals(old)) return;
        if(old!=null) {var previous=buckets.get(bucket(old.x(),old.z()));if(previous!=null) previous.remove(old.key());}
        buckets.computeIfAbsent(bucket(site.x(),site.z()),ignored->new HashMap<>()).put(site.key(),site);revision++;
    }
    synchronized void recordChunk(long chunk,List<Site> discovered) {
        for(var site:discovered) put(site);
        if(chunks.add(chunk)) revision++;
    }
    synchronized boolean surveyed(long chunk) {return chunks.contains(chunk);}
    synchronized long revision() {return revision;}
    synchronized Snapshot snapshot() {return new Snapshot(List.copyOf(sites.values()),Set.copyOf(chunks),revision);}
    synchronized List<Site> nearby(BlockPos from,int radius,int limit) {
        var result=new ArrayList<Site>();long range=(long)radius*radius;
        for(int x=Math.floorDiv(from.getX()-radius,256);x<=Math.floorDiv(from.getX()+radius,256);x++)
            for(int z=Math.floorDiv(from.getZ()-radius,256);z<=Math.floorDiv(from.getZ()+radius,256);z++) {
                var entries=buckets.get(ChunkPos.asLong(x,z));if(entries==null)continue;
                for(var site:entries.values()) {long dx=(long)site.x()-from.getX(),dz=(long)site.z()-from.getZ();
                    if(dx*dx+dz*dz<=range)result.add(site);if(result.size()>=limit)return List.copyOf(result);}
            }
        return List.copyOf(result);
    }
    synchronized Site entrance(BlockPos from) {
        Site result=null;double best=144;
        for(int bx=Math.floorDiv(from.getX()-12,256);bx<=Math.floorDiv(from.getX()+12,256);bx++)
            for(int bz=Math.floorDiv(from.getZ()-12,256);bz<=Math.floorDiv(from.getZ()+12,256);bz++) {
                var entries=buckets.get(ChunkPos.asLong(bx,bz));if(entries==null) continue;
                for(var site:entries.values()) {double distance=site.position().distSqr(from);if(distance<best) {best=distance;result=site;}}
            }
        return result;
    }
    synchronized BlockPos nearest(BlockPos from) {return query(from,768,true,-1);}
    synchronized BlockPos information(BlockPos from,int event) {return query(from,2048,false,event);}
    private BlockPos query(BlockPos from,int radius,boolean locator,int event) {
        long best=(long)radius*radius;BlockPos target=null;
        for(int bx=Math.floorDiv(from.getX()-radius,256);bx<=Math.floorDiv(from.getX()+radius,256);bx++)
            for(int bz=Math.floorDiv(from.getZ()-radius,256);bz<=Math.floorDiv(from.getZ()+radius,256);bz++) {
                var entries=buckets.get(ChunkPos.asLong(bx,bz));if(entries==null) continue;
                for(var site:entries.values()) {
                    if(locator?!site.locator():!OceanRuinPlanner.informationTemplate(event,site.template(),site.seabed())) continue;
                    long dx=(long)site.x()-from.getX(),dz=(long)site.z()-from.getZ();
                    long dy=locator?0:(long)site.y()-from.getY();long distance=dx*dx+dy*dy+dz*dz;
                    var at=site.position();
                    if(distance<best || distance==best && (target==null || at.asLong()<target.asLong())) {best=distance;target=at;}
                }
            }
        return target;
    }
}
