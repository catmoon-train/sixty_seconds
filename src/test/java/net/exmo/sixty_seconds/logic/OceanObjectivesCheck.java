package net.exmo.sixty_seconds.logic;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.phys.Vec3;

/** Persistent reward/contribution state and physical route/signal invariants. */
public final class OceanObjectivesCheck {
    private static int assertions;
    private static void require(boolean v,String why) {assertions++;if(!v) throw new AssertionError(why);}
    private static CompoundTag record(int type) {
        var r=new CompoundTag();r.putInt("type",type);r.putInt("contributionVersion",1);r.putLong("center",BlockPos.ZERO.asLong());
        var teams=new CompoundTag();teams.putBoolean("t1",true);teams.putBoolean("t2",true);teams.putBoolean("t3",true);r.put("teams",teams);return r;
    }
    public static void main(String[] args) {
        var r=record(27);
        require(!OceanEventDirector.reserveTeamClaim(r,"t1"),"unearned reward");
        require(!OceanEventDirector.contribute(r,"outsider","task",4),"nonparticipant contribution");
        require(OceanEventDirector.contribute(r,"t1","dive",4),"first contribution");r=r.copy();
        require(!OceanEventDirector.contribute(r,"t1","dive",4) && r.getCompound("contributions").getInt("t1")==4,"contribution doubled after save");
        require(OceanEventDirector.contribute(r,"t2","dive",6),"other team contribution blocked");
        var pending=new CompoundTag();
        require(OceanEventDirector.queueShare(pending,r,"event-one","t1"),"earned offline reward not queued");
        var saved=pending.copy();r=r.copy();
        require(!OceanEventDirector.queueShare(saved,r,"event-one","t1"),"offline reward queued twice");
        require(!OceanEventDirector.reserveTeamClaim(r,"t1"),"queued reward also claimed live");
        require(OceanEventDirector.queueShare(saved,r,"event-one","t2"),"one queue blocked other team");
        require(!OceanEventDirector.queueShare(saved,r,"event-one","t3"),"unearned offline share");
        require(saved.getCompound("t1").getAllKeys().size()==1 && saved.getCompound("t2").getAllKeys().size()==1,"team/event queue isolation");
        r.getCompound("contributions").putInt("t1",99);
        require(saved.getCompound("t1").getCompound("event-one").getCompound("contributions").getInt("t1")==4,"reward snapshot aliases active state");
        var contract=record(60);OceanEventDirector.contribute(contract,"t1","inspect",1);
        require(!OceanEventDirector.queueShare(new CompoundTag(),contract,"contract","t1"),"contract rewarded without delivered proof");
        contract.putBoolean("contractDelivered",true);require(OceanEventDirector.queueShare(new CompoundTag(),contract,"contract","t1"),"delivered contract not queued");
        var legacy=record(13);legacy.remove("contributionVersion");
        require(OceanEventDirector.reserveTeamClaim(legacy,"t1"),"legacy reward compatibility");
        legacy.putBoolean("claimed",true);require(!OceanEventDirector.reserveTeamClaim(legacy,"t2"),"legacy global claim duplicated");
        var course=record(80);OceanEventObjectives.course(course,List.of(new BlockPos(0,0,-18),new BlockPos(8,0,-34),new BlockPos(-8,0,-49),new BlockPos(0,0,-64)),true);
        require(!OceanEventObjectives.courseProgress(course,new Vec3(0,0,0),new Vec3(0,0,-18),false,.01,0),"unmounted gate");
        require(!OceanEventObjectives.courseProgress(course,new Vec3(0,0,0),new Vec3(0,0,-64),true,.01,0),"teleport advanced course");
        require(!OceanEventObjectives.courseProgress(course,new Vec3(0,0,-17),new Vec3(0,0,-19),true,.13,0),"excess speed accepted");
        course.putBoolean("courseClean",true);
        require(!OceanEventObjectives.courseProgress(course,new Vec3(7,0,-17),new Vec3(7,0,-19),true,.01,0),"outside narrow corridor");
        course.putBoolean("courseClean",true);
        Vec3 previous=Vec3.atCenterOf(BlockPos.ZERO);
        for(int n=0;n<4;n++) {
            Vec3 target=Vec3.atCenterOf(OceanEventObjectives.point(course,n));
            require(OceanEventObjectives.courseProgress(course,previous,target,true,.01,100+n),"ordered gate failed");
            course=course.copy();require(course.getInt("courseIndex")==n+1,"gate persistence");previous=target;
        }
        require(course.getBoolean("courseDone") && OceanEventObjectives.extraReward(course,"t1")==3,"clean narrow reward missing");
        require(!OceanEventObjectives.courseProgress(course,previous,previous,true,.01,1000),"completed course advanced again");
        var skipped=record(71);OceanEventObjectives.course(skipped,List.of(new BlockPos(0,0,-18),new BlockPos(0,0,-34)),false);
        require(!OceanEventObjectives.courseProgress(skipped,new Vec3(0,0,-33),new Vec3(0,0,-35),true,.01,0),"out-of-order gate advanced");
        for(long t=-800;t<1600;t++) {
            require(OceanEventObjectives.recoveryWindow(t)==(Math.floorMod(t,400)>=240),"recovery window drift");
            require(OceanSignalPattern.flash(t,true)==OceanSignalPattern.flash(t+320,true),"SOS period drift");
            require(OceanSignalPattern.starts(t,true)==(OceanSignalPattern.flash(t,true)&&!OceanSignalPattern.flash(t-1,true)),"sound/flash mismatch");
        }
        int[] lengths=new int[9];int cursor=-1;
        for(int t=0;t<320;t++) {if(OceanSignalPattern.starts(t,true)) cursor++;if(OceanSignalPattern.flash(t,true)) lengths[cursor]++;}
        require(Arrays.equals(lengths,new int[]{8,8,8,26,26,26,8,8,8}),"SOS is not three short/three long/three short");
        require(!OceanSignalPattern.flash(250,true) && OceanSignalPattern.flash(0,false),"distress gap or false rhythm");
        require(OceanEventObjectives.aligned(180,BlockPos.ZERO,new BlockPos(0,0,-10)),"north facing");
        require(OceanEventObjectives.aligned(-90,BlockPos.ZERO,new BlockPos(10,0,0)),"east facing");
        require(!OceanEventObjectives.aligned(90,BlockPos.ZERO,new BlockPos(10,0,0)),"opposite arrow accepted");
        require(OceanEventObjectives.station(record(48),OceanEventDefinition.Operation.NAVIGATE,1)==4,"gap has no interaction station");
        require(OceanEventObjectives.crossesGap(new Vec3(0,0,24),new Vec3(0,0,20),new Vec3(0,0,28)),"physical gap crossing missed");
        require(!OceanEventObjectives.crossesGap(new Vec3(0,0,24),new Vec3(8,0,20),new Vec3(8,0,28)),"mine line counted as passage");
        require(!OceanEventObjectives.crossesGap(new Vec3(0,0,24),new Vec3(0,0,-20),new Vec3(0,0,30)),"teleport counted as passage");
        require(OceanEventObjectives.station(record(50),OceanEventDefinition.Operation.TRACE,1)==4,"stash outside interaction range");
        require(OceanEventObjectives.station(record(53),OceanEventDefinition.Operation.SALVAGE,0)==4,"ambush cargo uses main vessel");
        require(OceanEventGameplay.actorKind(68,0).equals("predator") && OceanEventGameplay.actorKind(68,1).equals("predator"),"second predator missing");
        System.out.println("PASS: "+assertions+" objective assertions; shares, offline snapshots, routes, SOS and physical stations.");
    }
}
