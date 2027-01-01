package net.exmo.sixty_seconds.client.radar;

import java.util.*;

/** Immutable coarse buckets. Large islands occupy every intersecting cell, including negative coordinates. */
public final class RadarIndex<T> {
    public record Site<T>(T value,double x,double z,double radius) {}
    private static final int CELL=512;
    private final Map<Long,List<Site<T>>> cells=new HashMap<>();
    public RadarIndex(List<Site<T>> sites) {
        for(var s:sites) for(int x=cell(s.x-s.radius);x<=cell(s.x+s.radius);x++)
            for(int z=cell(s.z-s.radius);z<=cell(s.z+s.radius);z++) cells.computeIfAbsent(key(x,z),k->new ArrayList<>()).add(s);
    }
    public List<T> query(double x,double z,double radius,int limit) {
        Set<Site<T>> unique=new HashSet<>();
        for(int gx=cell(x-radius);gx<=cell(x+radius);gx++) for(int gz=cell(z-radius);gz<=cell(z+radius);gz++) {
            var bucket=cells.get(key(gx,gz));if(bucket==null) continue;
            for(var s:bucket) {double dx=x-s.x,dz=z-s.z,reach=radius+s.radius;if(dx*dx+dz*dz<=reach*reach) unique.add(s);}
        }
        return unique.stream().sorted(Comparator.comparingDouble(s->Math.hypot(s.x-x,s.z-z))).limit(limit).map(Site::value).toList();
    }
    private static int cell(double x) {return (int)Math.floor(x/CELL);}
    private static long key(int x,int z) {return (long)x<<32 ^ (z&0xffffffffL);}
}

