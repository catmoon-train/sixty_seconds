package net.exmo.sixty_seconds.client.weather;

import net.exmo.sixty_seconds.weather.*;
import com.google.gson.JsonParser;
import javax.imageio.ImageIO;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

/** Volume bounds, warning fade, distance budgets and atlas slice continuity. */
public final class RegionalCloudCheck {
    private static int assertions;
    private static void require(boolean value,String message) {assertions++;if(!value) throw new AssertionError(message);}
    public static void main(String[] args) throws Exception {
        var shapes=new java.util.HashSet<Integer>();
        for(var type:RegionalWeatherType.values()) for(int radius:new int[]{32,64,128,256}) {
            var region=new RegionalWeatherRegion(1,type,120,81,-300,radius,400,4000,type.warning,73,.08F,.02F,1,false);
            var profile=RegionalVolumeProfile.of(region);
            shapes.add(profile.shape());
            require(profile.equals(RegionalVolumeProfile.of(region.predict(20))),"movement changes volume bounds");
            require(profile.radius()>=radius && profile.radius()<=radius+4,"exaggerated weather bounds");
            require(profile.bottom()==0 && profile.top()<=132 && profile.top()>0,"invalid volume altitude");
            if(type==RegionalWeatherType.SEA_FOG) require(profile.top()<=22,"sea fog detached from sea");
            if(type==RegionalWeatherType.GEOTHERMAL_STEAM) require(profile.top()<=52 && profile.shape()==5,"steam detached from source");
            if(type==RegionalWeatherType.REEF_BREAKERS) require(profile.shape()==10 && profile.top()<=16,"reef spray lost safe ring");
            if(type==RegionalWeatherType.CYCLONE) require(profile.shape()==1,"cyclone confused with funnel");
            if(type==RegionalWeatherType.WATERSPOUT) require(profile.shape()==2,"missing condensation funnel");
            require(RegionalVolumeProfile.appearance(region.visibility(false,true))==0,"suppressed volume");
        }
        require(shapes.size()==RegionalWeatherType.values().length,"regional types still share generic volume shapes");
        for(int q=0;q<=3;q++) {
            require(RegionalVolumeProfile.steps(q)>=28 && RegionalVolumeProfile.steps(q)<=80,"unbounded ray steps");
            require(RegionalVolumeProfile.quality(q,-200)==q,"storm interior loses detail");
            require(RegionalVolumeProfile.quality(q,300)<=1 && RegionalVolumeProfile.quality(q,600)==0,"missing distant LOD");
            require(RegionalVolumeProfile.downsample(q)>=2,"full resolution ray march");
        }
        var warning=new RegionalWeatherRegion(1,RegionalWeatherType.RAINSTORM,0,81,0,64,60,4000,200,0,0,0,1,false);
        require(warning.strength()==0 && RegionalVolumeProfile.appearance(warning)>0,"warning clouds invisible");
        String base="/assets/sixty_seconds/";
        try(var stream=RegionalCloudCheck.class.getResourceAsStream(base+"textures/environment/regional_volume_noise.png")) {
            require(stream!=null,"missing noise atlas");var texture=ImageIO.read(stream);
            require(texture.getWidth()==272 && texture.getHeight()==136,"noise atlas dimensions");
            for(int z=0;z<32;z++) for(int n=0;n<32;n++) {
                int x=(z%8)*34,y=(z/8)*34;
                require(texture.getRGB(x,y+n+1)==texture.getRGB(x+32,y+n+1),"x wrap gutter");
                require(texture.getRGB(x+33,y+n+1)==texture.getRGB(x+1,y+n+1),"x opposite gutter");
                require(texture.getRGB(x+n+1,y)==texture.getRGB(x+n+1,y+32),"y wrap gutter");
                require(texture.getRGB(x+n+1,y+33)==texture.getRGB(x+n+1,y+1),"y opposite gutter");
            }
        }
        for(String shader:new String[]{"regional_volume","regional_volume_composite"}) {
            try(var stream=RegionalCloudCheck.class.getResourceAsStream(base+"shaders/core/"+shader+".json")) {
                require(stream!=null,"missing core shader");
                var json=JsonParser.parseReader(new InputStreamReader(stream,StandardCharsets.UTF_8)).getAsJsonObject();
                require(json.getAsJsonArray("attributes").get(0).getAsString().equals("Position"),"wrong vertex format");
                for(var uniform:json.getAsJsonArray("uniforms")) {var u=uniform.getAsJsonObject();
                    require(u.getAsJsonArray("values").size()==u.get("count").getAsInt(),"invalid uniform defaults");}
            }
        }
        System.out.println("RegionalCloudCheck passed: 15 volume profiles, LOD, shader descriptors, periodic noise; "+assertions+" assertions");
    }
}
