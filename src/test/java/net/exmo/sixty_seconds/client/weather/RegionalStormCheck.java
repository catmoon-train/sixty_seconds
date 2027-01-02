package net.exmo.sixty_seconds.client.weather;

import net.exmo.sixty_seconds.weather.*;
import net.exmo.sixty_seconds.network.RegionalWeatherS2CPacket;
import net.minecraft.world.phys.Vec3;
import java.util.List;

/** Eye safety, shared spiral field, deterministic animation and paused client selection. */
public final class RegionalStormCheck {
    private static int assertions;
    private static void require(boolean condition,String message) {assertions++;if(!condition) throw new AssertionError(message);}
    private static RegionalWeatherRegion cyclone(int radius,int seed) {
        return new RegionalWeatherRegion(1,RegionalWeatherType.CYCLONE,300,81,-400,radius,600,4000,240,seed,0,0,1,false);
    }
    public static void main(String[] args) throws Exception {
        for(int radius:new int[]{32,64,128,192,256}) for(int seed:new int[]{0,73,65535,-478}) {
            var r=cyclone(radius,seed);
            require(r.at(r.x(),81,r.z())==0 && r.visualAt(r.x(),81,r.z())==0,"eye is not calm");
            require(r.force(r.x(),81,r.z(),true).equals(Vec3.ZERO),"eye force");
            for(int angle=0;angle<36;angle++) {
                double a=angle*Math.PI/18,x=r.x()+Math.cos(a)*radius*.28,z=r.z()+Math.sin(a)*radius*.28;
                var force=r.force(x,81,z,true);var offset=new Vec3(x-r.x(),0,z-r.z());
                require(force.horizontalDistance()>.01 && force.horizontalDistance()<=.181,"eyewall force");
                require(force.dot(offset)<0 && force.y==0,"cyclone must rotate/inflow without tornado lift");
                require(offset.x*force.z-offset.z*force.x>0,"wind rotates opposite to cloud rotation");
                require(r.at(r.x()+Math.cos(a)*(radius+1),81,r.z()+Math.sin(a)*(radius+1))==0,"outside force area");
            }
            var moved=r.predict(123);var stepped=r;for(int n=0;n<123;n++) stepped=stepped.predict(1);
            require(Math.abs(CycloneWeatherField.rotation(moved)-CycloneWeatherField.rotation(stepped))<1e-9,"animation desync");
            // The middle of every visible spiral rain curtain has stronger rain than its adjacent gap.
            for(int arm=0;arm<3;arm++) for(double t:new double[]{.35,.6,.9}) {
                double a=CycloneWeatherField.rotation(r)+CycloneWeatherField.bandAngle(t,arm);
                double d=CycloneWeatherField.bandRadius(t,radius);
                float band=r.localIntensity(r.x()+Math.cos(a)*d,r.z()+Math.sin(a)*d);
                float gap=r.localIntensity(r.x()+Math.cos(a+Math.PI/3)*d,r.z()+Math.sin(a+Math.PI/3)*d);
                require(band>gap+.15,"rendered rain band and hazard field disagree");
            }
        }
        ClientWeatherState.reset();var r=cyclone(192,73);
        RegionalWeatherClient.set(new RegionalWeatherS2CPacket("sixty_seconds:ocean",true,List.of(r)));
        for(int i=0;i<60;i++) RegionalWeatherClient.tick(r.x()+800,83,r.z(),"sixty_seconds:ocean");
        require(RegionalWeatherClient.current()==null && RegionalWeatherClient.regions().size()==1,"distant storm requires local selection");
        require(RegionalWeatherClient.regions().getFirst().age()==r.age(),"paused cyclone keeps rotating");
        require(RegionalWeatherClient.animationPartial(.75F)==0,"paused cloud interpolation");
        RegionalWeatherClient.set(new RegionalWeatherS2CPacket("sixty_seconds:ocean",false,List.of(r)));
        require(RegionalWeatherClient.animationPartial(.5F)==.5F && RegionalWeatherClient.animationPartial(Float.NaN)==0,"invalid frame interpolation");
        require(Math.abs(CycloneWeatherField.rotation(r,.5F)-CycloneWeatherField.rotation(r)-.0015)<1e-9,"clouds animate only at tick boundaries");
        RegionalWeatherClient.set(new RegionalWeatherS2CPacket("sixty_seconds:ocean",true,List.of(r)));
        for(int i=0;i<30;i++) RegionalWeatherClient.tick(r.x()+r.radius()*.28,83,r.z(),"sixty_seconds:ocean");
        require(ClientWeatherState.usingRegional(),"no local eyewall weather");
        RegionalWeatherClient.tick(r.x(),83,r.z(),"sixty_seconds:ocean");
        require(!ClientWeatherState.usingRegional() && RegionalWeatherClient.regions().size()==1,"eye must clear local weather while preserving distant cloud mesh");
        ClientWeatherState.reset();
        System.out.println("RegionalStormCheck passed: shared eye and spiral field, animation and pause; "+assertions+" assertions");
    }
}
