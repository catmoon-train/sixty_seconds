package net.exmo.sixty_seconds.client.weather;

import com.google.gson.JsonParser;
import io.netty.buffer.Unpooled;
import net.exmo.sixty_seconds.network.RegionalWeatherS2CPacket;
import net.exmo.sixty_seconds.weather.*;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;
import javax.imageio.ImageIO;
import java.util.List;

/** Exercises the real packet, client selection, visual profile, spawn sampler and visible sprite pixels. */
public final class RegionalWeatherRenderCheck {
    public static void main(String[] args) throws Exception {
        int samples=0;
        for(var type:RegionalWeatherType.values()) {
            float radius=type.anchored()?64:Math.min(64,type.maxRadius);
            double cx=type==RegionalWeatherType.CYCLONE?-radius*.28:type.anchored()?-(radius-12):0;
            // The command preview starts mature, with the operator inside anchored weather bands.
            var region=new RegionalWeatherRegion(1,type,cx,81,0,radius,80,3680,0,
                    type==RegionalWeatherType.REEF_BREAKERS?0x8000:0,0,0,1,false);
            var packet=new RegionalWeatherS2CPacket("sixty_seconds:ocean",false,List.of(region));
            var wire=new RegistryFriendlyByteBuf(Unpooled.buffer(),RegistryAccess.EMPTY);
            try {
                RegionalWeatherS2CPacket.CODEC.encode(wire,packet);
                packet=RegionalWeatherS2CPacket.CODEC.decode(wire);
            } finally {wire.release();}
            for(int cameraY:new int[]{83,112,145}) {
                ClientWeatherState.reset();RegionalWeatherClient.set(packet);
                for(int tick=0;tick<30;tick++) RegionalWeatherClient.tick(0,cameraY,0,packet.dimension());
                require(ClientWeatherState.usingRegional(),"no rendered source "+type+" at "+cameraY);
                var profile=RegionalWeatherVisuals.current();
                require(profile!=null && profile.theme().density>0 && profile.theme().alpha>0,"invisible profile "+type);
                var random=RandomSource.create(73);int accepted=0,aboveGround=0;
                for(int attempt=0;attempt<512;attempt++) {
                    var sample=RegionalWeatherSpawnSampler.sample(RegionalWeatherClient.current(),new Vec3(0,cameraY,0),random,false);
                    require(Double.isFinite(sample.x()+sample.y()+sample.z()+sample.vx()+sample.vy()+sample.vz()),"invalid spawn");
                    if(region.visualAt(sample.x(),sample.y(),sample.z())>0) {
                        accepted++;if(sample.y()>cameraY-2) aboveGround++;
                    }
                    samples++;
                }
                require(accepted>=128,"weather rejected its own particles "+type+" at "+cameraY);
                if(switch(type) {case SEA_FOG,DEAD_CALM,GEOTHERMAL_STEAM,RAINSTORM,THUNDERZONE,HAIL,GALE,SQUALL_LINE,ASHFALL,DRIFT_ICE,CYCLONE->true;default->false;})
                    require(aboveGround>=128,"particles buried below island terrain "+type+" at "+cameraY);
            }
            String base="/assets/sixty_seconds/";
            try(var stream=RegionalWeatherRenderCheck.class.getResourceAsStream(base+"particles/"+type.key+".json")) {
                require(stream!=null,"missing particle description");
                var textures=JsonParser.parseReader(new java.io.InputStreamReader(stream,java.nio.charset.StandardCharsets.UTF_8))
                        .getAsJsonObject().getAsJsonArray("textures");
                for(var texture:textures) {
                    String path=texture.getAsString().split(":",2)[1];
                    try(var sprite=RegionalWeatherRenderCheck.class.getResourceAsStream(base+"textures/particle/"+path+".png")) {
                        require(sprite!=null,"unresolved sprite "+path);var image=ImageIO.read(sprite);int opaque=0;
                        for(int x=0;x<image.getWidth();x++) for(int y=0;y<image.getHeight();y++)
                            if((image.getRGB(x,y)>>>24)>=64) opaque++;
                        require(opaque>=16,"transparent sprite "+path);
                    }
                }
            }
        }
        ClientWeatherState.reset();
        System.out.println("RegionalWeatherRenderCheck passed: 15 types, 3 camera heights, "+samples+" spawn samples and every sprite frame");
    }
    private static void require(boolean value,String message) {if(!value) throw new AssertionError(message);}
}
