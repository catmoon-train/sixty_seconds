package net.exmo.sixty_seconds.client.weather;

import com.google.gson.*;
import io.netty.buffer.Unpooled;
import net.exmo.sixty_seconds.logic.*;
import net.exmo.sixty_seconds.network.OceanWeatherS2CPacket;
import net.exmo.sixty_seconds.registry.ModParticles;
import net.exmo.sixty_seconds.weather.*;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.RegistryFriendlyByteBuf;
import java.nio.file.*;
import java.util.*;
import javax.imageio.ImageIO;

/** 检查实际资源链、主题选择、区域边界、存活时限与同步编解码，并导出预览参数。 */
public final class OceanWeatherVisualCheck {
    private static int assertions;
    private static void require(boolean ok,String why) {assertions++;if(!ok) throw new AssertionError(why);}
    private static OceanWeatherS2CPacket packet(String key,int ticks,boolean shelter) {
        return new OceanWeatherS2CPacket(key,OceanEventWeather.theme(key).ordinal(),0,64,0,64,ticks,shelter,"sixty_seconds:ocean");
    }
    public static void main(String[] args) throws Exception {
        Path root=Path.of(".").toAbsolutePath().normalize();
        while(root!=null && !Files.isDirectory(root.resolve("src/main/resources"))) root=root.getParent();
        require(root!=null,"project root");
        var assets=root.resolve("src/main/resources/assets/sixty_seconds");
        var profiles=OceanWeatherVisuals.all();require(profiles.size()==10,"visual profile coverage");
        require(OceanEventWeather.EXCLUSIVE.equals(Set.copyOf(OceanWeatherProfiles.KEYS)),"server/client profile keys");
        require(ModParticles.OCEAN_WEATHER.keySet().equals(OceanEventWeather.EXCLUSIVE),"unregistered particle key");
        var usedTypes=new HashSet<>();var usedImages=new HashSet<Integer>();var export=new JsonArray();
        for(var p:profiles) {
            var t=p.theme();String key=p.key(),name=OceanWeatherProfiles.particle(key);
            require(OceanEventWeather.EXCLUSIVE.contains(key),"unknown visual "+key);
            require(usedTypes.add(t.particle) && t.particle==ModParticles.OCEAN_WEATHER.get(key),"reused particle "+key);
            require(t.lifeMin>=24 && t.lifeMax<=96 && t.lifeMax>=t.lifeMin,"particle life budget "+key);
            require(t.density>=1 && t.density<=24 && t.alpha>0 && t.alpha<=.8F && t.size>0 && t.size<=1,"particle density/opacity "+key);
            require(p.fogStart()>=8 && p.fogEnd()>=48 && p.fogStart()<p.fogEnd() && p.fogMix()<=.5F,"playable fog "+key);
            var description=JsonParser.parseString(Files.readString(assets.resolve("particles/"+name+".json"))).getAsJsonObject();
            var frames=description.getAsJsonArray("textures");require(frames.size()==4,"animation frames "+key);
            var hashes=new HashSet<Integer>();
            for(int frame=0;frame<4;frame++) {
                String sprite=frames.get(frame).getAsString();require(sprite.equals("sixty_seconds:"+name+"_"+frame),"sprite link "+key);
                var image=ImageIO.read(assets.resolve("textures/particle/"+name+"_"+frame+".png").toFile());
                require(image!=null && image.getWidth()==32 && image.getHeight()==32 && image.getColorModel().hasAlpha(),"RGBA sprite "+key);
                int visible=0;int[] pixels=image.getRGB(0,0,32,32,null,0,32);
                for(int pixel:pixels) if((pixel>>>24)>10) visible++;
                require(visible>8 && visible<800,"empty/opaque sprite "+key);
                require((pixels[0]>>>24)==0 && (pixels[1023]>>>24)==0,"opaque sprite corner "+key);
                hashes.add(Arrays.hashCode(pixels));
                if(frame==0) require(usedImages.add(Arrays.hashCode(pixels)),"duplicate weather artwork "+key);
            }
            require(hashes.size()>1,"static animation "+key);
            var j=new JsonObject();j.addProperty("key",key);j.addProperty("motion",p.motion().name());
            var rgb=new JsonArray();for(float c:new float[]{t.r,t.g,t.b}) rgb.add(c);j.add("color",rgb);
            var sky=new JsonArray();for(float c:new float[]{t.skyR,t.skyG,t.skyB}) sky.add(c);j.add("sky",sky);
            j.addProperty("alpha",t.alpha);j.addProperty("density",t.density);j.addProperty("fogStart",p.fogStart());j.addProperty("fogEnd",p.fogEnd());export.add(j);
            ClientWeatherState.reset();OceanWeatherClient.set(packet(key,300,false));
            for(int tick=0;tick<30;tick++) OceanWeatherClient.tick(0,65,0);
            require(ClientWeatherState.usingLocal() && WeatherThemes.current()==t,"theme dispatch "+key);
            require(OceanWeatherClient.strength()==1,"center fade "+key);
            OceanWeatherClient.tick(64,65,0);require(!ClientWeatherState.usingLocal() && WeatherThemes.current()==null,"outside region "+key);
            OceanWeatherClient.tick(0,65,0);require(WeatherThemes.current()==t,"region reentry "+key);
            ClientWeatherState.setPreview(SixtySecondsEventSystem.EventType.SMOG.ordinal());
            require(!ClientWeatherState.usingLocal() && WeatherThemes.current()==WeatherThemes.get(SixtySecondsEventSystem.EventType.SMOG),"preview priority "+key);
            ClientWeatherState.setPreview(-1);require(WeatherThemes.current()==t,"preview restore "+key);
            OceanWeatherClient.set(packet(key,300,true));OceanWeatherClient.tick(0,65,0);
            require(WeatherThemes.current()==t && OceanWeatherClient.current().sheltered(),"shelter outdoor theme "+key);
        }
        for(var type:SixtySecondsEventSystem.EventType.values()) if(type!=SixtySecondsEventSystem.EventType.AIRDROP) {
            ClientWeatherState.reset();ClientWeatherState.setEvent(type.ordinal());
            require(WeatherThemes.current()==WeatherThemes.get(type),"old weather regression "+type);
        }
        for(int x=-80;x<=80;x++) for(int y=0;y<=128;y++) {
            float s=OceanWeatherProfiles.strength(x,y,0,0,64,0,64);
            require(Float.isFinite(s) && s>=0 && s<=1,"region bounds");
            if(Math.abs(x)>=64 || Math.abs(y-64)>=48) require(s==0,"region leak");
        }
        require(OceanWeatherProfiles.strength(58,64,0,0,64,0,64)>OceanWeatherProfiles.strength(62,64,0,0,64,0,64),"edge smoothing");
        ClientWeatherState.reset();OceanWeatherClient.set(packet("salt_squall",3,false));
        for(int i=0;i<3;i++) OceanWeatherClient.tick(0,64,0);
        require(OceanWeatherClient.current()==null && !ClientWeatherState.isActive(),"expiry without heartbeat");
        OceanWeatherClient.set(packet("salt_squall",300,false));OceanWeatherClient.tick(0,64,0,"minecraft:overworld");
        require(OceanWeatherClient.current()==null,"weather leaked across dimensions");
        var original=packet("rime_sea_fog",720,true);var buf=new RegistryFriendlyByteBuf(Unpooled.buffer(),RegistryAccess.EMPTY);
        try {OceanWeatherS2CPacket.CODEC.encode(buf,original);require(original.equals(OceanWeatherS2CPacket.CODEC.decode(buf)),"weather packet roundtrip");}
        finally {buf.release();}
        ClientWeatherState.reset();
        Path output=root.resolve("build/ocean-events-check/weather-visuals.json");Files.createDirectories(output.getParent());
        Files.writeString(output,new GsonBuilder().setPrettyPrinting().create().toJson(export)+"\n");
        System.out.println("PASS: 10 independent weather themes, 40 actual RGBA frames, old weather dispatch, preview priority, area/altitude/fade/expiry, packet roundtrip; "+assertions+" assertions. Export: "+output);
    }
}
