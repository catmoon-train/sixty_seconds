package net.exmo.sixty_seconds.client.radar;

import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicLong;
import net.exmo.sixty_seconds.island.*;
import net.exmo.sixty_seconds.network.*;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.RegistryFriendlyByteBuf;
import io.netty.buffer.Unpooled;

/** Coordinate invariants, brute-force spatial oracle, bounded workers and wire-format rejection. */
public final class RadarCheck {
    private static int assertions;
    private static void require(boolean v,String why) {assertions++;if(!v) throw new AssertionError(why);}
    private static void close(double a,double b,String why) {require(Math.abs(a-b)<1e-7,why);}
    private static void rejects(Runnable action,String why) {
        try {action.run();} catch(IllegalArgumentException expected) {assertions++;return;}
        throw new AssertionError(why);
    }
    private static SixtySecondsSeaChartS2CPacket.Entry entry(int id,SixtySecondsIsland.Type type) {
        return new SixtySecondsSeaChartS2CPacket.Entry(id,5,2,1,-200,300,320,8411L+id,true,false,type.ordinal(),false,false,4);
    }
    public static void main(String[] args) throws Exception {
        net.minecraft.SharedConstants.tryDetectVersion();net.minecraft.server.Bootstrap.bootStrap();
        var rng=new Random(8411);var view=new RadarView();
        for(int n=0;n<10000;n++) {
            view.x=rng.nextDouble()*100000-50000;view.z=rng.nextDouble()*100000-50000;view.range=32+rng.nextDouble()*8000;
            double x=rng.nextDouble()*300,y=rng.nextDouble()*300,wx=view.worldX(x,150,140),wz=view.worldZ(y,150,140);
            close(view.screenX(wx,150,140),x,"X round trip");close(view.screenZ(wz,150,140),y,"Z round trip");
            view.zoom(rng.nextDouble()*24-12,x,y,150,150,140,8192);
            close(view.worldX(x,150,140),wx,"zoom moved cursor longitude");close(view.worldZ(y,150,140),wz,"zoom moved cursor latitude");
            require(view.range>=32 && view.range<=8192,"zoom escaped limits");
        }
        close(RadarView.bearing(0,-1),0,"north");close(RadarView.bearing(1,0),90,"east");
        close(RadarView.bearing(0,1),180,"south");close(RadarView.bearing(-1,0),270,"west");
        require(RadarView.inside(1,0,0,0,1) && !RadarView.inside(1,1,0,0,1),"circular picking");
        close(RadarView.sweep(0),RadarView.sweep(6),"sweep period");
        for(double a=-6;a<=6;a+=.1) {double v=RadarView.echo(a,1);require(v>=.28 && v<=1,"echo brightness");}
        var sites=new ArrayList<RadarIndex.Site<Integer>>();
        for(int n=0;n<512;n++) sites.add(new RadarIndex.Site<>(n,rng.nextDouble()*12000-6000,rng.nextDouble()*12000-6000,rng.nextDouble()*1100));
        var index=new RadarIndex<>(sites);
        for(int n=0;n<300;n++) {
            double x=rng.nextDouble()*14000-7000,z=rng.nextDouble()*14000-7000,r=32+rng.nextDouble()*8192;
            var expected=sites.stream().filter(s->Math.hypot(s.x()-x,s.z()-z)<=r+s.radius())
                    .sorted(Comparator.comparingDouble(s->Math.hypot(s.x()-x,s.z()-z))).limit(128).map(RadarIndex.Site::value).toList();
            require(index.query(x,z,r,128).equals(expected),"spatial index disagrees with full scan");
        }
        var edge=new RadarIndex<>(List.of(new RadarIndex.Site<>(1,-513,-513,900)));
        require(edge.query(300,-513,1,128).equals(List.of(1)),"large negative-coordinate island dropped");
        var entries=new ArrayList<SixtySecondsSeaChartS2CPacket.Entry>();entries.add(entry(-99997,SixtySecondsIsland.Type.NUCLEAR));
        var packet=new SixtySecondsSeaChartS2CPacket(true,true,false,80,3600,entries,true,9,"sixty_seconds:ocean");
        entries.clear();require(packet.islands().size()==1,"packet retained mutable island list");
        var buf=new RegistryFriendlyByteBuf(Unpooled.buffer(),RegistryAccess.EMPTY);
        try {SixtySecondsSeaChartS2CPacket.CODEC.encode(buf,packet);require(packet.equals(SixtySecondsSeaChartS2CPacket.CODEC.decode(buf)),"radar packet round trip");}
        finally {buf.release();}
        var dispatcher=new com.mojang.brigadier.CommandDispatcher<net.minecraft.commands.CommandSourceStack>();
        net.exmo.sixty_seconds.command.SixtySecondsStartCommand.register();
        for(var callback:net.exmo.sixty_seconds.bridge.fabric.CommandRegistrationCallback.EVENT.invokers())
            callback.register(dispatcher,null,net.minecraft.commands.Commands.CommandSelection.DEDICATED);
        var islands=dispatcher.getRoot().getChild("60s").getChild("island");
        for(String action:List.of("sail","unlock")) {
            var id=(com.mojang.brigadier.tree.ArgumentCommandNode<?,?>)islands.getChild(action).getChild("id");
            require(id.getType().parse(new com.mojang.brigadier.StringReader("-99997")).equals(-99997),"negative island id rejected by "+action);
        }
        var bad=new RegistryFriendlyByteBuf(Unpooled.buffer(),RegistryAccess.EMPTY);
        try {
            bad.writeBoolean(true);bad.writeBoolean(true);bad.writeBoolean(true);bad.writeVarInt(80);bad.writeVarInt(3600);bad.writeVarInt(513);
            rejects(()->SixtySecondsSeaChartS2CPacket.CODEC.decode(bad),"oversized packet accepted");
        } finally {bad.release();}
        rejects(()->new SixtySecondsSeaChartS2CPacket(true,true,true,80,3600,List.of(),true,SixtySecondsOceanWorldGen.CURRENT_VERSION+1,"sixty_seconds:ocean"),"future terrain accepted");
        rejects(()->new SixtySecondsSeaChartS2CPacket.Entry(1,5,0,0,0,0,Integer.MAX_VALUE,0,true,false,0,false,false),"unbounded island accepted");
        var contacts=new ArrayList<SixtySecondsSeaChartPositionsS2CPacket.Contact>();
        for(var kind:SixtySecondsSeaChartPositionsS2CPacket.Kind.values()) for(var relation:SixtySecondsSeaChartPositionsS2CPacket.Relation.values())
            contacts.add(new SixtySecondsSeaChartPositionsS2CPacket.Contact(kind,-123,52,-90,relation));
        var positions=new SixtySecondsSeaChartPositionsS2CPacket("sixty_seconds:ocean",true,20,-20,contacts);contacts.clear();
        require(positions.contacts().size()==12,"mutable contact packet");
        buf=new RegistryFriendlyByteBuf(Unpooled.buffer(),RegistryAccess.EMPTY);
        try {SixtySecondsSeaChartPositionsS2CPacket.CODEC.encode(buf,positions);require(positions.equals(SixtySecondsSeaChartPositionsS2CPacket.CODEC.decode(buf)),"position round trip");}
        finally {buf.release();}
        var scan=new RadarScan(500);
        require(scan.completed(500) && !scan.completed(500) && !scan.completed(6_000_000_499L),"immediate opening scan must run once");
        require(scan.completed(6_000_000_500L) && !scan.completed(6_000_000_501L),"scan repeats during same turn");
        require(scan.completed(90_000_000_500L) && !scan.completed(90_000_000_500L),"stalled GUI catch-up burst");
        var self=SixtySecondsSeaChartPositionsS2CPacket.Relation.SELF;var ally=SixtySecondsSeaChartPositionsS2CPacket.Relation.TEAM;
        var other=SixtySecondsSeaChartPositionsS2CPacket.Relation.OTHER;
        require(SixtySecondsSeaChartPositionsS2CPacket.relation(true,-1,-1)==self,"self without team");
        require(SixtySecondsSeaChartPositionsS2CPacket.relation(false,3,3)==ally,"teammate relation");
        require(SixtySecondsSeaChartPositionsS2CPacket.relation(false,3,4)==other && SixtySecondsSeaChartPositionsS2CPacket.relation(false,-1,-1)==other,"rival or unassigned relation");
        for(var c:positions.contacts()) {
            require(c.yaw()==270,"negative yaw normalization");
            int expected=c.kind()==SixtySecondsSeaChartPositionsS2CPacket.Kind.BOSS || c.kind()==SixtySecondsSeaChartPositionsS2CPacket.Kind.EVENT?0xffff5252:
                c.relation()==self?0xffffffff:c.relation()==ally?0xff65ed86:0xffffdc62;
            require(c.color()==expected,"contact colors");
        }
        rejects(()->new SixtySecondsSeaChartPositionsS2CPacket("sixty_seconds:ocean",false,0,0,Collections.nCopies(129,positions.contacts().getFirst())),"oversized contacts accepted");
        rejects(()->new SixtySecondsSeaChartPositionsS2CPacket.Contact(SixtySecondsSeaChartPositionsS2CPacket.Kind.PLAYER,0,0,Float.NaN,self),"nonfinite yaw accepted");
        var contactBad=new RegistryFriendlyByteBuf(Unpooled.buffer(),RegistryAccess.EMPTY);
        try {contactBad.writeUtf("sixty_seconds:ocean");contactBad.writeBoolean(false);contactBad.writeVarInt(0);contactBad.writeVarInt(0);contactBad.writeVarInt(129);
            rejects(()->SixtySecondsSeaChartPositionsS2CPacket.CODEC.decode(contactBad),"oversized wire contacts accepted");}
        finally {contactBad.release();}
        var weather=new OceanWeatherS2CPacket("echo_rain",1,4,80,5,96,800,false,"sixty_seconds:ocean",76543,2);
        buf=new RegistryFriendlyByteBuf(Unpooled.buffer(),RegistryAccess.EMPTY);
        try {OceanWeatherS2CPacket.CODEC.encode(buf,weather);require(weather.equals(OceanWeatherS2CPacket.CODEC.decode(buf)),"signal clock round trip");}
        finally {buf.release();}
        for(var type:List.of(SixtySecondsIsland.Type.NUCLEAR,SixtySecondsIsland.Type.SUNKEN_CITY,SixtySecondsIsland.Type.FLESH_MOUNTAIN,SixtySecondsIsland.Type.EVACUATION)) {
            var key=new RadarRasterCache.Key(entry(3,type),9,80);var metadata=RadarRasterCache.metadata(key);
            require(metadata.evacNameIndex==4,"evacuation island name lost");
            var server=new SixtySecondsIsland();server.centerX=metadata.centerX;server.centerZ=metadata.centerZ;server.radius=metadata.radius;server.seed=metadata.seed;server.type=type;server.setClientTerrainVersion(9);
            var counter=new AtomicLong();int[] pixels=RadarRasterCache.raster(key,counter);int extent=SixtySecondsIslandGenerator.terrainRadius(server),land=0;
            for(int y=0;y<128;y++) for(int x=0;x<128;x++) {
                double wx=server.centerX-extent+(x+.5)*extent/64,wz=server.centerZ-extent+(y+.5)*extent/64;
                boolean expected=SixtySecondsIslandGenerator.landValue(server,wx,wz)>SixtySecondsIslandGenerator.LAND_THRESHOLD;
                require((pixels[y*128+x]!=0)==expected,"v9 coastline differs from server");if(expected) land++;
            }
            require(land>500 && counter.get()==16384,"empty raster or sample count");
        }
        require(RadarRasterCache.argbToAbgr(0xff123456)==0xff563412,"NativeImage red/blue conversion");
        Thread.currentThread().interrupt();
        try {RadarRasterCache.raster(new RadarRasterCache.Key(entry(1,SixtySecondsIsland.Type.NUCLEAR),9,80),new AtomicLong());throw new AssertionError("cancelled raster continued");}
        catch(CancellationException expected) {assertions++;} finally {Thread.interrupted();}
        var worker=new RadarRasterCache();
        for(int n=0;n<150;n++) worker.request(new RadarRasterCache.Key(entry(n,SixtySecondsIsland.Type.TROPICAL),9,80));
        require(worker.pending()<=RadarRasterCache.MAX_QUEUED+1 && worker.cached()<=48,"unbounded raster work");
        worker.close();require(worker.cached()==0 && worker.request(new RadarRasterCache.Key(entry(1,SixtySecondsIsland.Type.TROPICAL),9,80))==null,"closed worker accepted work");
        System.out.println("PASS: "+assertions+" radar assertions; coordinate, spatial, v9 raster, cancellation and protocol checks.");
    }
}
