package net.exmo.sixty_seconds.logic;

import com.google.gson.JsonParser;
import com.mojang.brigadier.CommandDispatcher;
import io.netty.buffer.Unpooled;
import net.exmo.sixty_seconds.SixtySecondsDayCycle;
import net.exmo.sixty_seconds.bridge.fabric.CommandRegistrationCallback;
import net.exmo.sixty_seconds.client.weather.*;
import net.exmo.sixty_seconds.command.RegionalWeatherCommand;
import net.exmo.sixty_seconds.network.*;
import net.exmo.sixty_seconds.registry.ModParticles;
import net.exmo.sixty_seconds.weather.*;
import net.minecraft.commands.*;
import net.minecraft.core.RegistryAccess;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.world.phys.Vec3;
import javax.imageio.ImageIO;
import java.nio.file.*;
import java.util.*;

/** Functional checks of the shared simulation, wire validation, protection and actual resource chain. */
public final class RegionalWeatherCheck {
    private static int assertions;
    private static void require(boolean ok,String why) {assertions++;if(!ok) throw new AssertionError(why);}
    private static void rejects(Runnable action,String why) {boolean rejected=false;try {action.run();}catch(IllegalArgumentException expected) {rejected=true;}require(rejected,why);}
    private static RegionalWeatherRegion region(RegionalWeatherType t,int age) {return new RegionalWeatherRegion(t.ordinal()+1,t,0,81,0,64,age,4000,t.warning,0,.08F,.02F,1,false);}
    public static void main(String[] args) throws Exception {
        Path root=Path.of(".").toAbsolutePath().normalize();while(root!=null && !Files.isDirectory(root.resolve("src/main/resources"))) root=root.getParent();
        require(root!=null,"project root");Path assets=root.resolve("src/main/resources/assets/sixty_seconds");
        require(RegionalWeatherType.values().length==15,"regional catalogue includes a distinct cyclone");
        require(OceanEventWeather.EXCLUSIVE.size()==10 && ModParticles.OCEAN_WEATHER.size()==10,"exclusive profiles preserved");
        for(int difficulty=0;difficulty<=10;difficulty++) for(int day=1;day<=100;day++) {
            double p=RegionalWeatherType.dailyChance(day,difficulty,.30);
            require(p>=0 && p<=.30,"probability cap");require(p<=RegionalWeatherType.dailyChance(day+1,difficulty,.30),"probability monotonic by day");
            if(difficulty<10) require(p<=RegionalWeatherType.dailyChance(day,difficulty+1,.30),"difficulty monotonic");
        }
        require(RegionalWeatherType.dailyChance(1,0,.30)==.025,"early days half probability");
        require(RegionalWeatherType.dailyChance(999,10,0)==0,"disabled daily cap");
        for(double days:new double[]{.1,.25,.5,.75,1,2,3,100}) require(RegionalWeatherType.lifeTicks(days,2)<=2*SixtySecondsDayCycle.DAY_TOTAL_TICKS,"two fixed-length days");
        var names=new HashSet<String>();
        for(var t:RegionalWeatherType.values()) {
            require(names.add(t.key) && RegionalWeatherType.find(t.key)==t && RegionalWeatherType.find(t.name())==t,"type resolution");
            require(!OceanEventWeather.EXCLUSIVE.contains(t.key),"exclusive event isolation");
            var r=region(t,400);require(RegionalWeatherRegion.load(r.save()).equals(r),"persisted region roundtrip");
            require(region(t,0).strength()==0 && region(t,t.warning).strength()==0,"warning has no hazard");
            require(region(t,3999).strength()<.001,"dissipating fade");
            require(r.predict(9000).remaining()==0,"prediction stops at expiry");
            var origin=region(t,0);require(origin.predict(t.warning).x()==0,"no pre-warning drift");
            var predicted=origin.predict(800);var stepped=origin;for(int i=0;i<40;i++) stepped=stepped.predict(20);
            require(Math.abs(predicted.x()-stepped.x())<1e-7 && Math.abs(predicted.z()-stepped.z())<1e-7,"server/client drift agreement");
            for(int x=-80;x<=80;x+=2) for(int z=-80;z<=80;z+=2) {
                float s=r.at(x,81,z);require(s>=0 && s<=1 && Float.isFinite(s),"finite bounded intensity");
                for(boolean boat:new boolean[]{false,true}) {var force=r.force(x,81,z,boat);
                    require(Double.isFinite(force.lengthSqr()) && force.horizontalDistance()<=.201 && Math.abs(force.y)<=.120001,"impulse bounds");
                    if(s==0) require(force.lengthSqr()==0,"no force outside shape");}
            }
            require(r.at(0,200,0)==0 && r.at(Double.NaN,81,0)==0,"altitude and nonfinite isolation");
            double visualX=t==RegionalWeatherType.CYCLONE?20:t.anchored()?-52:0;
            require(r.visualAt(visualX,145,0)>0 && r.at(visualX,145,0)==0,"hilltop visuals must not widen the hazard band");
            for(int n=1;n<48;n++) {var edge=r.boundary(n/48.0,false);require(Math.abs(r.insideDistance(edge.x,edge.z))<1e-5,"radar outline matches mechanics");}
            if(t.hollow()) {var edge=r.boundary(.5,true);require(Math.abs(r.insideDistance(edge.x,edge.z))<1e-5,"inner calm boundary");}
            var visual=RegionalWeatherVisuals.get(t);require(visual!=null && visual.theme().particle==ModParticles.REGIONAL_WEATHER.get(t.key),"complete visual provider chain");
            var description=JsonParser.parseString(Files.readString(assets.resolve("particles/"+t.key+".json"))).getAsJsonObject();
            require(description.getAsJsonArray("textures").size()==4,"four sprite frames");
            for(int frame=0;frame<4;frame++) {var im=ImageIO.read(assets.resolve("textures/particle/"+t.key+"_"+frame+".png").toFile());
                require(im.getWidth()==32 && im.getHeight()==32 && im.getColorModel().hasAlpha(),"RGBA art dimensions");}
            for(String lang:List.of("en_us","zh_cn","zh_tw")) {
                var text=JsonParser.parseString(Files.readString(assets.resolve("lang/"+lang+".json"))).getAsJsonObject();
                require(text.has("sea.weather."+t.key) && text.has("sea.weather."+t.key+".advice"),"translated weather and counterplay");
            }
            var packet=new RegionalWeatherS2CPacket("sixty_seconds:ocean",false,List.of(r));
            var buf=new RegistryFriendlyByteBuf(Unpooled.buffer(),RegistryAccess.EMPTY);
            try {RegionalWeatherS2CPacket.CODEC.encode(buf,packet);require(buf.readableBytes()<128,"bounded wire payload");require(packet.equals(RegionalWeatherS2CPacket.CODEC.decode(buf)),"snapshot roundtrip");}finally {buf.release();}
        }
        var funnel=region(RegionalWeatherType.WATERSPOUT,400);require(funnel.force(4,85,0,true).y==0,"boat lift ceiling");
        require(funnel.force(4,105,0,false).y==0,"player lift ceiling");
        var reef=region(RegionalWeatherType.REEF_BREAKERS,400);require(reef.at(55,81,0)==0 && reef.at(-55,81,0)>0 && reef.at(0,81,0)==0,"navigable gap and safe island interior");
        var squall=region(RegionalWeatherType.SQUALL_LINE,400);require(squall.at(0,81,9)==0 && squall.at(20,81,0)>0,"narrow wind wall");
        require(RegionalWeatherRegion.accelerate(new Vec3(3,0,0),new Vec3(.2,0,0)).x==3,"weather never accelerates an already fast ship further");
        var outside=new OceanWeatherProtection.Exposure(false,false,false,false,false,false,false,false,false,false);
        var roof=new OceanWeatherProtection.Exposure(true,true,true,false,false,false,false,false,false,false);
        var canopy=new OceanWeatherProtection.Exposure(true,false,true,false,false,false,false,false,false,false);
        require(!OceanWeatherProtection.protects("regional_hail",outside) && OceanWeatherProtection.protects("regional_hail",roof),"solid roof protects from hail");
        require(!OceanWeatherProtection.protects("regional_hail",canopy) && OceanWeatherProtection.protects("regional_rainstorm",canopy),"rain cover not impact protection");
        for(int danger=0;danger<=2;danger++) for(String stat:List.of("health","pollution","hunger","thirst","sanity")) {
            var event=new CompoundTag();var regional=new CompoundTag();var shared=new CompoundTag();int cap=OceanWeatherMechanics.cap(danger,stat),total=0;
            for(int i=0;i<200;i++) total+=OceanWeatherMechanics.reserve(i%2==0?event:regional,shared,stat,2,cap);
            require(total==cap && event.getInt(stat)+regional.getInt(stat)==cap,"overlap has one loss allowance");
            var followingDay=new CompoundTag();for(int i=0;i<100;i++) OceanWeatherMechanics.reserve(regional,followingDay,stat,2,cap);
            require(regional.getInt(stat)==cap,"cross-day regional lifetime cap");
        }
        var r=region(RegionalWeatherType.THUNDERZONE,400);var p=new RegionalWeatherS2CPacket("sixty_seconds:ocean",false,List.of(r));
        ClientWeatherState.reset();RegionalWeatherClient.set(p);for(int i=0;i<30;i++) RegionalWeatherClient.tick(0,81,0,p.dimension());
        require(ClientWeatherState.usingRegional() && RegionalWeatherClient.jammed(),"local thunder and radar jam");
        RegionalWeatherClient.tick(0,145,0,p.dimension());
        require(ClientWeatherState.usingRegional() && RegionalWeatherClient.strength()>0,"weather disappeared on a hill");
        RegionalWeatherClient.tick(0,81,0,p.dimension());
        ClientWeatherState.setPreview(SixtySecondsEventSystem.EventType.SMOG.ordinal());require(!ClientWeatherState.usingRegional() && !RegionalWeatherClient.jammed(),"preview priority");
        ClientWeatherState.setPreview(-1);require(RegionalWeatherClient.jammed(),"regional source survives preview");
        RegionalWeatherClient.set(new RegionalWeatherS2CPacket(p.dimension(),false,List.of(r.visibility(true,false))));RegionalWeatherClient.tick(0,81,0,p.dimension());
        require(RegionalWeatherClient.jammed(),"roof protects lightning damage without restoring radar");
        RegionalWeatherClient.set(new RegionalWeatherS2CPacket(p.dimension(),false,List.of(r.visibility(false,true))));RegionalWeatherClient.tick(0,81,0,p.dimension());
        require(!ClientWeatherState.usingRegional() && !RegionalWeatherClient.jammed(),"existing event area mutes regional effects without removing its radar record");
        RegionalWeatherClient.set(p);RegionalWeatherClient.tick(0,81,0,p.dimension());
        ClientWeatherState.setEvent(SixtySecondsEventSystem.EventType.SMOG.ordinal());require(!ClientWeatherState.usingRegional(),"global event priority");ClientWeatherState.setEvent(-1);
        OceanWeatherClient.set(new OceanWeatherS2CPacket("salt_squall",SixtySecondsEventSystem.EventType.SANDSTORM.ordinal(),0,81,0,64,300,false,p.dimension()));
        OceanWeatherClient.tick(0,81,0,p.dimension());require(ClientWeatherState.usingLocal() && !ClientWeatherState.usingRegional(),"exclusive event priority");OceanWeatherClient.reset();
        RegionalWeatherClient.tick(200,81,0,p.dimension());require(!RegionalWeatherClient.jammed() && !ClientWeatherState.isActive(),"outside restores original weather and radar");
        require(RegionalWeatherClient.regions().size()==1,"remote weather remains available on radar");
        RegionalWeatherClient.tick(0,81,0,"minecraft:overworld");require(RegionalWeatherClient.regions().isEmpty(),"dimension cleanup");
        RegionalWeatherClient.set(new RegionalWeatherS2CPacket(p.dimension(),true,List.of(r)));for(int i=0;i<60;i++) RegionalWeatherClient.tick(0,81,0,p.dimension());
        require(RegionalWeatherClient.current().age()==400,"sleep freezes simulation age");
        for(int i=0;i<400;i++) RegionalWeatherClient.tick(0,81,0,p.dimension());require(RegionalWeatherClient.regions().isEmpty(),"lost connection expires paused weather");
        RegionalWeatherClient.set(new RegionalWeatherS2CPacket(p.dimension(),false,List.of(region(RegionalWeatherType.SEA_FOG,400))));RegionalWeatherClient.tick(0,81,0,p.dimension());
        require(RegionalWeatherClient.radarRange(2048)==512,"fog radar distance limit");
        rejects(()->new RegionalWeatherS2CPacket("a",false,List.of(r,r)),"reject duplicate regions");
        rejects(()->new RegionalWeatherRegion(1,r.type(),Double.NaN,81,0,64,0,4000,200,0,0,0,1,false),"reject invalid coordinates");
        var malformed=new RegistryFriendlyByteBuf(Unpooled.buffer(),RegistryAccess.EMPTY);
        try {malformed.writeUtf("a",256);malformed.writeBoolean(false);malformed.writeVarInt(5);rejects(()->RegionalWeatherS2CPacket.CODEC.decode(malformed),"reject oversized wire list");}finally {malformed.release();}
        var impulse=new RegionalWeatherPushS2CPacket(5,.1F,.12F,-.1F,5,.75F);var wire=new RegistryFriendlyByteBuf(Unpooled.buffer(),RegistryAccess.EMPTY);
        try {RegionalWeatherPushS2CPacket.CODEC.encode(wire,impulse);require(impulse.equals(RegionalWeatherPushS2CPacket.CODEC.decode(wire)),"vehicle impulse roundtrip");}finally {wire.release();}
        var impact=new RegionalWeatherImpactS2CPacket(p.dimension(),5,RegionalWeatherType.THUNDERZONE,12,81,-32,60);
        var impactWire=new RegistryFriendlyByteBuf(Unpooled.buffer(),RegistryAccess.EMPTY);
        try {RegionalWeatherImpactS2CPacket.CODEC.encode(impactWire,impact);require(impact.equals(RegionalWeatherImpactS2CPacket.CODEC.decode(impactWire)),"warning/impact roundtrip");}finally {impactWire.release();}
        rejects(()->new RegionalWeatherImpactS2CPacket(p.dimension(),1,RegionalWeatherType.GALE,0,81,0,0),"reject non-impact type");
        var dispatcher=new CommandDispatcher<CommandSourceStack>();RegionalWeatherCommand.register();
        for(var callback:CommandRegistrationCallback.EVENT.invokers()) callback.register(dispatcher,null,Commands.CommandSelection.DEDICATED);
        var command=dispatcher.getRoot().getChild("60s").getChild("regionalweather");
        require(command.getChild("summon").getChild("type").getCommand()!=null,"summon command has default duration");
        require(command.getChild("summon").getChild("type").getChild("seconds").getChild("radius").getCommand()!=null,"summon duration and radius arguments");
        require(command.getChild("clear")!=null && command.getChild("status")!=null && command.getChild("list")!=null,"test command administration");
        ClientWeatherState.reset();System.out.println("PASS regional weather: 15 types, shared force/shape/prediction, wire validation, loss ceilings, original assets, radar/priority/cleanup and test command; "+assertions+" assertions.");
    }
}
