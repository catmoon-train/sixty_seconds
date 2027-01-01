package net.exmo.sixty_seconds.logic;

import io.netty.buffer.Unpooled;
import java.util.*;
import net.exmo.sixty_seconds.content.entity.SixtySecondsRvEntity;
import net.exmo.sixty_seconds.network.RegionalWeatherPushS2CPacket;
import net.exmo.sixty_seconds.weather.RegionalWeatherVehicleMotion;
import net.minecraft.core.RegistryAccess;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.world.phys.Vec3;

/** Real job state transitions, saved refunds/contributions, wind projection and packet round trips. */
public final class OceanCooperativeCheck {
    private static int assertions;
    private static final UUID SESSION=UUID.randomUUID(),A=UUID.randomUUID(),B=UUID.randomUUID(),C=UUID.randomUUID(),SCENE=UUID.randomUUID();
    private static void require(boolean value,String why) {assertions++;if(!value) throw new AssertionError(why);}
    private static CompoundTag event(int type) {
        var r=new CompoundTag();r.putInt("type",type);r.putInt("step",1);r.putInt("contributionVersion",1);
        var teams=new CompoundTag();teams.putBoolean("t1",true);teams.putBoolean("t2",true);r.put("teams",teams);
        OceanCooperativeWork.initialize(r);return r;
    }
    private static boolean start(CompoundTag r,OceanCooperativeWork.Task t,UUID worker,String team,long now) {
        var step=OceanEventDefinition.get(r.getInt("type")).steps().get(t.step());
        return OceanCooperativeWork.reserve(r,t,worker,SCENE,team,step.item(),step.count(),now,SESSION);
    }
    private static int finish(CompoundTag r,OceanCooperativeWork.Task t,long now) {
        for(int ticks=20;ticks<=OceanCooperativeWork.duration(r,t);ticks+=20) {
            boolean ready=OceanCooperativeWork.advance(r,t,now+ticks,SESSION);
            require(ready==(ticks==OceanCooperativeWork.duration(r,t)),"job duration changed");
        }
        require(OceanCooperativeWork.complete(r,t),"finished job did not complete");return OceanCooperativeWork.duration(r,t);
    }
    public static void main(String[] args) {
        net.minecraft.SharedConstants.tryDetectVersion();net.minecraft.server.Bootstrap.bootStrap();
        for(int type:new int[]{2,4,95,97}) {
            var solo=event(type);int elapsed=0;
            for(var t:OceanCooperativeWork.tasks(solo)) {
                require(start(solo,t,A,"t1",elapsed),"solo task inaccessible");
                elapsed+=finish(solo,t,elapsed);
            }
            require(OceanCooperativeWork.ready(solo) && OceanCooperativeWork.commit(solo),"solo cannot finish whole encounter");
            require(!OceanCooperativeWork.commit(solo),"group committed twice");
            require(solo.getInt("step")==((type==2 || type==4)?3:2),"wrong next stage");
            require(OceanEventDirector.reserveTeamClaim(solo,"t1"),"solo team lost normal reward");
            require(!OceanEventDirector.reserveTeamClaim(solo.copy(),"t1"),"reward replayed after save");

            var parallel=event(type);var tasks=OceanCooperativeWork.tasks(parallel);var workers=List.of(A,B,C);int longest=0;
            for(int i=0;i<tasks.size();i++) {
                require(start(parallel,tasks.get(i),workers.get(i),"t1",0),"independent station blocked");
                longest=Math.max(longest,OceanCooperativeWork.duration(parallel,tasks.get(i)));
            }
            require(OceanCooperativeWork.working(parallel),"work not tracked");
            for(int tick=20;tick<=longest;tick+=20) for(var t:tasks)
                if(OceanCooperativeWork.advance(parallel,t,tick,SESSION)) OceanCooperativeWork.complete(parallel,t);
            require(longest<elapsed && OceanCooperativeWork.ready(parallel),"parallel work gives no time benefit");
            require(parallel.getCompound("contributions").getInt("t1")==tasks.size(),"parallel reward scaled with workers");
            require(solo.getCompound("contributions").getInt("t1")==parallel.getCompound("contributions").getInt("t1"),"solo contribution disadvantage");
            require(OceanCooperativeWork.commit(parallel),"parallel group failed");
        }
        var r=event(4);var tasks=OceanCooperativeWork.tasks(r);var brace=tasks.get(0);var recovery=tasks.get(1);
        require(start(r,brace,A,"t1",0),"first reservation");
        require(!start(r,brace,B,"t2",0) && !start(r,recovery,A,"t1",0),"occupied station or one player held two jobs");
        require(start(r,recovery,B,"t2",0),"second independent worker rejected");
        finish(r,recovery,0);r=r.copy();
        require(!OceanCooperativeWork.ready(r) && !OceanCooperativeWork.complete(r,recovery),"recovery alone completed group or replayed");
        require(!OceanCooperativeWork.takeEffect(r,recovery),"basket was lifted before crane stabilization");
        var refunds=new CompoundTag();OceanCooperativeWork.cancelAll(refunds,r,"t1");
        require(refunds.getCompound(A.toString()).getInt("sixty_seconds:sixty_seconds_scrap")==1,"cancel did not refund repair material");
        OceanCooperativeWork.cancelAll(refunds,r,null);
        require(refunds.getCompound(A.toString()).getInt("sixty_seconds:sixty_seconds_scrap")==1,"refund duplicated after repeated cancellation");
        require(OceanCooperativeWork.job(r,recovery).getBoolean("done"),"cancel erased teammate's completed work");
        require(start(r,brace,C,"t1",200),"replacement worker cannot continue");finish(r,brace,200);
        require(OceanCooperativeWork.takeEffect(r,brace) && OceanCooperativeWork.takeEffect(r,recovery),"repair-before-recovery effects not released");
        require(!OceanCooperativeWork.takeEffect(r.copy(),brace) && !OceanCooperativeWork.takeEffect(r.copy(),recovery),"effects replayed after save");
        require(OceanCooperativeWork.commit(r),"reversed completion order cannot finish");
        require(OceanEventDirector.reserveTeamClaim(r,"t1") && OceanEventDirector.reserveTeamClaim(r,"t2"),"contributing teams lost shares");
        require(!OceanEventDirector.reserveTeamClaim(r,"t2"),"second team duplicated share");

        var interrupted=event(4);require(start(interrupted,brace,A,"t1",0),"restart setup");
        require(!OceanCooperativeWork.advance(interrupted,brace,20,SESSION),"early completion");
        interrupted=interrupted.copy();
        require(!OceanCooperativeWork.advance(interrupted,brace,50000,SESSION)
                && OceanCooperativeWork.job(interrupted,brace).getInt("workTicks")==20,"unobserved time counted as work");
        require(!OceanCooperativeWork.advance(interrupted,brace,50020,UUID.randomUUID()),"restart resumed unattended job");
        var savedRefunds=new CompoundTag();OceanCooperativeWork.cancelAll(savedRefunds,interrupted,null);
        interrupted=interrupted.copy();savedRefunds=savedRefunds.copy();OceanCooperativeWork.cancelAll(savedRefunds,interrupted,null);
        require(savedRefunds.getCompound(A.toString()).getInt("sixty_seconds:sixty_seconds_scrap")==1,"restart cancellation lost or duplicated cost");
        require(start(interrupted,brace,A,"t1",50020),"cannot restart interrupted task");
        require(OceanCooperativeWork.job(interrupted,brace).getInt("workTicks")==0,"interrupted progress leaked into new job");
        var legacy=event(2);legacy.remove("cooperativeVersion");require(!OceanCooperativeWork.active(legacy),"old live event was migrated");
        require(!OceanCooperativeWork.active(event(3)),"unselected encounter changed");
        var missing=event(2);missing.putInt("sceneCursor",3);var dive=OceanCooperativeWork.tasks(missing).get(1);
        require(OceanCooperativeWork.missingStation(missing,dive),"failed underwater station not reported");
        var entities=new CompoundTag();entities.putUUID("scene2/"+SCENE,SCENE);missing.put("entities",entities);
        require(!OceanCooperativeWork.missingStation(missing,dive),"unloaded known station confused with failed construction");

        var random=new Random(7721);
        for(int n=0;n<20000;n++) {
            double angle=random.nextDouble()*Math.PI*2;var wind=new Vec3(Math.cos(angle),0,Math.sin(angle));
            var side=new Vec3(-wind.z,0,wind.x);var force=wind.scale(.01+random.nextDouble()*.19);
            var input=new Vec3(random.nextDouble()*8-4,random.nextDouble()*2-1,random.nextDouble()*8-4);
            var output=RegionalWeatherVehicleMotion.combine(input,force,wind,true);
            require(output.dot(wind)>=force.dot(wind)-1e-10,"empty boat overcame opposing force");
            require(Math.abs(output.dot(side)-input.dot(side))<1e-10 && output.y==input.y,"lateral steering or vertical movement lost");
            require(RegionalWeatherVehicleMotion.combine(input,force,wind,false).equals(input.add(force)),"powered or ordinary vehicle changed");
            require(RegionalWeatherVehicleMotion.combine(input,Vec3.ZERO,Vec3.ZERO,true).equals(input),"expired wind still blocked rowing");
        }
        for(float upgrade:new float[]{1,1.08F,1.08F*1.05F*1.06F}) for(float throttle:new float[]{-1,-.4F,.4F,1}) {
            float powered=upgrade*throttle*SixtySecondsRvEntity.emergencySpeedMultiplier(true,true,1);
            float empty=upgrade*throttle*SixtySecondsRvEntity.emergencySpeedMultiplier(true,true,0);
            require(empty==powered*.5F,"empty boat is not half speed with upgrades or reverse");
        }
        require(SixtySecondsRvEntity.emergencySpeedMultiplier(false,true,0)==1 && SixtySecondsRvEntity.emergencySpeedMultiplier(true,false,0)==1,"land vehicle speed changed");
        for(boolean wind:new boolean[]{false,true}) for(int ticks:new int[]{1,12,22,40}) {
            var packet=new RegionalWeatherPushS2CPacket(7,.12F,0,-.03F,0,.8F,32767,wind,ticks);
            var buf=new RegistryFriendlyByteBuf(Unpooled.buffer(),RegistryAccess.EMPTY);
            try {RegionalWeatherPushS2CPacket.CODEC.encode(buf,packet);require(packet.equals(RegionalWeatherPushS2CPacket.CODEC.decode(buf)),"wind lease wire roundtrip");}
            finally {buf.release();}
        }
        boolean rejected=false;try {new RegionalWeatherPushS2CPacket(7,0,0,0,0,1,32767,true,41);}catch(IllegalArgumentException expected) {rejected=true;}
        require(rejected,"unbounded force lifetime accepted");
        System.out.println("OceanCooperativeCheck: "+assertions+" assertions passed");
    }
}
