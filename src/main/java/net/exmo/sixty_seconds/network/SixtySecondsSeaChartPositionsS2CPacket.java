package net.exmo.sixty_seconds.network;

import net.exmo.sixty_seconds.SixtySeconds;
import net.exmo.sixty_seconds.bridge.fabric.ServerPlayNetworking;
import net.exmo.sixty_seconds.component.SixtySecondsStatsComponent;
import net.exmo.sixty_seconds.content.entity.SixtySecondsRescueBoatEntity;
import net.exmo.sixty_seconds.logic.*;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.*;
import net.minecraft.world.entity.Entity;
import java.util.*;

/** One bounded, dimension-scoped scan. No interpolation, chunk tickets or all-entity queries. */
public record SixtySecondsSeaChartPositionsS2CPacket(String dimension, boolean hasShelter, int shelterX, int shelterZ,
        List<Contact> contacts) implements CustomPacketPayload {
    public static final int MAX_CONTACTS=128;
    public enum Kind { PLAYER, BOAT, EVENT, BOSS }
    public enum Relation { SELF, TEAM, OTHER }
    public record Contact(Kind kind,int x,int z,float yaw,Relation relation) {
        public Contact {
            Objects.requireNonNull(kind);Objects.requireNonNull(relation);
            if(!Float.isFinite(yaw)) throw new IllegalArgumentException("Radar yaw");
            yaw=(yaw%360+360)%360;
        }
        public int color() {
            return kind==Kind.EVENT || kind==Kind.BOSS?0xffff5252:switch(relation) {
                case SELF->0xffffffff;case TEAM->0xff65ed86;case OTHER->0xffffdc62;
            };
        }
    }
    public SixtySecondsSeaChartPositionsS2CPacket {
        if(dimension==null || dimension.length()>256 || contacts.size()>MAX_CONTACTS) throw new IllegalArgumentException("Radar contacts");
        contacts=List.copyOf(contacts);
    }
    public static Relation relation(boolean self,int viewerTeam,int targetTeam) {
        return self?Relation.SELF:viewerTeam>=0 && viewerTeam==targetTeam?Relation.TEAM:Relation.OTHER;
    }
    private record Last(long tick,String dimension) {}
    private static final Map<ServerPlayer,Last> LAST=new WeakHashMap<>();
    private static final Map<ServerLevel,Set<UUID>> BOATS=new WeakHashMap<>();
    public static void joined(ServerLevel level,Entity entity) {
        if(entity instanceof SixtySecondsRescueBoatEntity) BOATS.computeIfAbsent(level,k->new LinkedHashSet<>()).add(entity.getUUID());
    }
    public static void left(ServerLevel level,Entity entity) {
        var boats=BOATS.get(level);if(boats!=null) boats.remove(entity.getUUID());
    }
    public static final Type<SixtySecondsSeaChartPositionsS2CPacket> ID=new Type<>(SixtySeconds.id("sixty_seconds_sea_chart_positions"));
    public static final StreamCodec<RegistryFriendlyByteBuf,SixtySecondsSeaChartPositionsS2CPacket> CODEC=StreamCodec.ofMember((p,b)->{
        b.writeUtf(p.dimension,256);b.writeBoolean(p.hasShelter);b.writeVarInt(p.shelterX);b.writeVarInt(p.shelterZ);
        b.writeVarInt(p.contacts.size());
        for(var c:p.contacts) {b.writeByte(c.kind.ordinal());b.writeVarInt(c.x);b.writeVarInt(c.z);b.writeFloat(c.yaw);b.writeByte(c.relation.ordinal());}
    },b->{
        String dimension=b.readUtf(256);boolean shelter=b.readBoolean();int x=b.readVarInt(),z=b.readVarInt(),count=b.readVarInt();
        if(count<0 || count>MAX_CONTACTS) throw new IllegalArgumentException("Radar contact count");
        var contacts=new ArrayList<Contact>(count);
        for(int i=0;i<count;i++) {
            int kind=b.readUnsignedByte(),cx=b.readVarInt(),cz=b.readVarInt();float yaw=b.readFloat();int relation=b.readUnsignedByte();
            if(kind>=Kind.values().length || relation>=Relation.values().length) throw new IllegalArgumentException("Radar contact type");
            contacts.add(new Contact(Kind.values()[kind],cx,cz,yaw,Relation.values()[relation]));
        }
        return new SixtySecondsSeaChartPositionsS2CPacket(dimension,shelter,x,z,contacts);
    });
    public Type<? extends CustomPacketPayload> type() {return ID;}
    private static Contact contact(Entity e,Kind kind,Relation relation) {
        return new Contact(kind,net.minecraft.util.Mth.floor(e.getX()),net.minecraft.util.Mth.floor(e.getZ()),e.getYRot(),relation);
    }
    public static void send(ServerPlayer player) {
        var level=player.serverLevel();long now=level.getServer().getTickCount();String dimension=level.dimension().location().toString();
        var previous=LAST.get(player);
        // Real server ticks keep radar usable during timestop and bound repeated/reopened requests.
        if(previous!=null && previous.dimension.equals(dimension) && now>=previous.tick && now-previous.tick<100) return;
        LAST.put(player,new Last(now,dimension));
        int teamId=SixtySecondsStatsComponent.KEY.get(player).teamId;
        var game=EncounterState.data(level);var team=game.teams.get(teamId);BlockPos shelter=null;
        if(team!=null) {
            Entity rv=team.rvEntityUuid==null?null:level.getEntity(team.rvEntityUuid);
            shelter=rv!=null && !rv.isRemoved()?rv.blockPosition():team.rvLastSafePos!=null?team.rvLastSafePos:team.shelterSpawn;
        }
        var config=EncounterState.rules(level).config();
        int range=Math.clamp(config==null?3600:config.seaChartRadius,256,8192);
        double distance=(double)range*range;var contacts=new ArrayList<Contact>(MAX_CONTACTS);
        contacts.add(contact(player,Kind.PLAYER,Relation.SELF));
        // Per-category reservations prevent crowded servers from hiding hazards or boats.
        level.players().stream().filter(p->p!=player && !p.isSpectator() && horizontal(p,player)<=distance)
                .sorted(Comparator.comparingDouble(p->horizontal(p,player))).limit(63)
                .forEach(p->contacts.add(contact(p,Kind.PLAYER,relation(false,teamId,SixtySecondsStatsComponent.KEY.get(p).teamId))));
        int count=0;
        for(var id:BOATS.getOrDefault(level,Set.of())) {
            if(level.getEntity(id) instanceof SixtySecondsRescueBoatEntity boat && boat.isAlive() && horizontal(boat,player)<=distance) {
                contacts.add(contact(boat,Kind.BOAT,relation(false,teamId,boat.teamId())));if(++count>=32) break;
            }
        }
        count=0;
        for(var r:OceanEventDirector.active(level)) {
            var at=BlockPos.of(r.getLong("center"));double dx=at.getX()-player.getX(),dz=at.getZ()-player.getZ();
            if(dx*dx+dz*dz>distance) continue;
            contacts.add(new Contact(Kind.EVENT,at.getX(),at.getZ(),0,Relation.OTHER));if(++count>=16) break;
        }
        count=0;
        for(var boss:OceanPopulation.loadedBosses(level)) if(horizontal(boss,player)<=distance) {
            contacts.add(contact(boss,Kind.BOSS,Relation.OTHER));if(++count>=16) break;
        }
        ServerPlayNetworking.send(player,new SixtySecondsSeaChartPositionsS2CPacket(dimension,shelter!=null,
                shelter==null?0:shelter.getX(),shelter==null?0:shelter.getZ(),contacts));
    }
    private static double horizontal(Entity a,Entity b) {double x=a.getX()-b.getX(),z=a.getZ()-b.getZ();return x*x+z*z;}
}
