package net.exmo.sixty_seconds.island;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import java.util.*;

/** Immutable plan storage: replaying one chunk visits only that chunk's blocks. */
final class ChunkIndexedMap<V> extends AbstractMap<BlockPos,V> {
    private record Packed(long[] positions,short[] values) {}
    private final Map<Long,Packed> chunks;
    private final List<V> palette;
    private final int size;
    ChunkIndexedMap(Map<BlockPos,V> source) {
        var grouped=new HashMap<Long,Map<BlockPos,V>>();
        source.forEach((pos,value)->grouped.computeIfAbsent(ChunkPos.asLong(pos.getX()>>4,pos.getZ()>>4),
                key->new LinkedHashMap<>()).put(pos,value));
        var ids=new HashMap<V,Integer>();
        var states=new ArrayList<V>();
        var packed=new HashMap<Long,Packed>();
        grouped.forEach((key,map)-> {
            var entries=new ArrayList<>(map.entrySet());
            entries.sort(Comparator.comparingLong(e->e.getKey().asLong()));
            long[] positions=new long[entries.size()];short[] values=new short[entries.size()];
            for(int i=0;i<entries.size();i++) {
                var e=entries.get(i);positions[i]=e.getKey().asLong();
                int id=ids.computeIfAbsent(e.getValue(),state->{states.add(state);return states.size()-1;});
                if(id>65535) throw new IllegalArgumentException("Too many blueprint block states");
                values[i]=(short)id;
            }
            packed.put(key,new Packed(positions,values));
        });
        chunks=Collections.unmodifiableMap(packed);palette=List.copyOf(states);size=source.size();
    }
    Map<BlockPos,V> chunk(int x,int z) {
        var data=chunks.get(ChunkPos.asLong(x>>4,z>>4));
        if(data==null) return Map.of();
        return new AbstractMap<>() {
            @Override public V get(Object key) {
                if(!(key instanceof BlockPos p)) return null;
                int i=Arrays.binarySearch(data.positions,p.asLong());
                return i<0?null:palette.get(Short.toUnsignedInt(data.values[i]));
            }
            @Override public Set<Entry<BlockPos,V>> entrySet() {return entries(data);}
            @Override public boolean containsKey(Object key) {return get(key)!=null;}
        };
    }
    private Set<Entry<BlockPos,V>> entries(Packed data) {
        return new AbstractSet<>() {
            @Override public int size() {return data.positions.length;}
            @Override public Iterator<Entry<BlockPos,V>> iterator() {
                return new Iterator<>() {
                    int i;
                    public boolean hasNext() {return i<data.positions.length;}
                    public Entry<BlockPos,V> next() {
                        if(!hasNext()) throw new NoSuchElementException();
                        int n=i++;return new SimpleImmutableEntry<>(BlockPos.of(data.positions[n]),palette.get(Short.toUnsignedInt(data.values[n])));
                    }
                };
            }
        };
    }
    @Override public V get(Object key) {
        if(!(key instanceof BlockPos p)) return null;
        var data=chunks.get(ChunkPos.asLong(p.getX()>>4,p.getZ()>>4));
        if(data==null) return null;
        int i=Arrays.binarySearch(data.positions,p.asLong());
        return i<0?null:palette.get(Short.toUnsignedInt(data.values[i]));
    }
    @Override public boolean containsKey(Object key) {return get(key)!=null;}
    @Override public int size() {return size;}
    @Override public Set<Entry<BlockPos,V>> entrySet() {
        return new AbstractSet<>() {
            @Override public int size() {return size;}
            @Override public Iterator<Entry<BlockPos,V>> iterator() {
                return chunks.values().stream().flatMap(data->entries(data).stream()).iterator();
            }
        };
    }
}
