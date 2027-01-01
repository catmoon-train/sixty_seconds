package net.exmo.sixty_seconds.entity;

import net.exmo.sixty_seconds.logic.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.*;
import net.minecraft.server.level.*;
import net.minecraft.world.*;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.vehicle.Boat;
import net.minecraft.world.level.Level;
import java.util.UUID;

/** 有明确来源和失效规则的临时场景/事件艇，不替换玩家拥有的载具。 */
public final class OceanEventVesselEntity extends Boat {
    private static final EntityDataAccessor<Integer> KIND=SynchedEntityData.defineId(OceanEventVesselEntity.class,EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> HEALTH=SynchedEntityData.defineId(OceanEventVesselEntity.class,EntityDataSerializers.INT);
    private static final EntityDataAccessor<Boolean> ACTIVE=SynchedEntityData.defineId(OceanEventVesselEntity.class,EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Integer> STEP=SynchedEntityData.defineId(OceanEventVesselEntity.class,EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> PRESSURE=SynchedEntityData.defineId(OceanEventVesselEntity.class,EntityDataSerializers.INT);
    private static final EntityDataAccessor<Float> MECHANISM=SynchedEntityData.defineId(OceanEventVesselEntity.class,EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Integer> NODE=SynchedEntityData.defineId(OceanEventVesselEntity.class,EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> SIGNAL=SynchedEntityData.defineId(OceanEventVesselEntity.class,EntityDataSerializers.INT);
    private static final EntityDataAccessor<Long> SIGNAL_CLOCK=SynchedEntityData.defineId(OceanEventVesselEntity.class,EntityDataSerializers.LONG);
    private UUID event; private int node; private double waterY;
    public OceanEventVesselEntity(EntityType<? extends Boat> type,Level level) {super(type,level);}
    @Override protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder); builder.define(KIND,0);builder.define(HEALTH,80);builder.define(ACTIVE,false);
        builder.define(STEP,0);builder.define(PRESSURE,3);builder.define(MECHANISM,0F);
        builder.define(NODE,0);builder.define(SIGNAL,-1);builder.define(SIGNAL_CLOCK,0L);
    }
    public OceanSceneKind sceneKind() {return OceanSceneKind.values()[Math.floorMod(entityData.get(KIND),OceanSceneKind.values().length)];}
    public UUID eventId() {return event;}
    public int node() {return entityData.get(NODE);}
    public void setSignal(boolean real,long clockOffset) {entityData.set(SIGNAL,real?1:0);entityData.set(SIGNAL_CLOCK,clockOffset);}
    public void setWorkLight(boolean on) {entityData.set(SIGNAL,on?2:-1);}
    public boolean signalOn() {return entityData.get(SIGNAL)==2 || entityData.get(SIGNAL)>=0 && OceanSignalPattern.flash(level().getGameTime()+entityData.get(SIGNAL_CLOCK),entityData.get(SIGNAL)==1);}
    public int engineHealth() {return entityData.get(HEALTH);}
    public boolean raider() {return entityData.get(ACTIVE);}
    public void setRaider(boolean value) {entityData.set(ACTIVE,value);}
    public int objectiveStep() {return entityData.get(STEP);}
    public int pressure() {return entityData.get(PRESSURE);}
    public float mechanismOffset() {return entityData.get(MECHANISM);}
    public void setObjectiveState(int step,int pressure,boolean stopped) {entityData.set(STEP,step);entityData.set(PRESSURE,pressure);getPersistentData().putBoolean("60sDeviceStopped",stopped);}
    public void setMechanismOffset(float offset) {entityData.set(MECHANISM,offset);}
    public void repairEngine(int amount) {entityData.set(HEALTH,Math.min(80,engineHealth()+Math.max(0,amount)));}
    public void detachTow() {getPersistentData().remove("60sTowOwner");}
    public void attachTow(Entity owner) {getPersistentData().putUUID("60sTowOwner",owner.getUUID());}
    public void moveToward(net.minecraft.world.phys.Vec3 target,double speed) {
        if(!(level() instanceof ServerLevel server)) return;
        if(getPersistentData().contains("60sAnchorAt")) return;
        var delta=target.subtract(position()).multiply(1,0,1);
        if(delta.lengthSqr()<.1) return;
        var step=delta.normalize().scale(Math.min(delta.length(),speed*20));
        var next=position().add(step);
        if(OceanEventGameplay.waterPassable(server,next,sceneKind().width) && server.noCollision(this,getBoundingBox().move(step))) {
            move(MoverType.SELF,step);setYRot((float)(Math.toDegrees(Math.atan2(step.z,step.x))-90));
        }
    }
    public net.minecraft.world.phys.Vec3 enginePosition() {
        return position().add(new net.minecraft.world.phys.Vec3(0,.975,-2.94).yRot((float)Math.toRadians(-getYRot())));
    }
    public boolean engineHit(DamageSource source) {
        Entity direct=source.getDirectEntity();
        if(direct==null) return false;
        var from=direct instanceof Player p?p.getEyePosition():direct.position().subtract(direct.getDeltaMovement());
        var to=direct instanceof Player p?from.add(p.getLookAngle().scale(6)):direct.position().add(direct.getDeltaMovement().scale(2));
        return sternHit(getBoundingBox(),enginePosition(),from,to);
    }
    public static boolean sternHit(net.minecraft.world.phys.AABB hull,net.minecraft.world.phys.Vec3 engine,net.minecraft.world.phys.Vec3 from,net.minecraft.world.phys.Vec3 to) {
        var hit=hull.inflate(.05).clip(from,to);
        return hit.isPresent() && new net.minecraft.world.phys.AABB(engine,engine).inflate(.9).contains(hit.get());
    }
    public void configure(UUID event,int node,OceanSceneKind kind,double waterY) {
        this.event=event;this.node=node;this.waterY=waterY; entityData.set(KIND,kind.ordinal());refreshDimensions();
        entityData.set(NODE,node);
        getPersistentData().putUUID(OceanEventDirector.EVENT,event);
        setNoGravity(true);
    }
    @Override public EntityDimensions getDimensions(Pose pose) {
        var kind=sceneKind();return EntityDimensions.scalable(kind.ship?Math.max(6.5F,kind.width):kind.width,kind.height);
    }
    @Override public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
        super.onSyncedDataUpdated(key);if(KIND.equals(key)) refreshDimensions();
    }
    @Override protected boolean canAddPassenger(Entity passenger) {return passenger instanceof SixtySecondsNpcEntity && getPassengers().size()<3;}
    @Override public InteractionResult interact(Player player,InteractionHand hand) {
        if(player instanceof ServerPlayer serverPlayer && hand==InteractionHand.MAIN_HAND) {
            if(!OceanWeatherProtection.install(serverPlayer,this)) OceanEventDirector.open(serverPlayer,this);
        }
        return InteractionResult.sidedSuccess(level().isClientSide());
    }
    @Override public boolean hurt(DamageSource source,float amount) {
        if(level() instanceof ServerLevel server && RoundTimeStop.paused(server)) return false;
        if(level().isClientSide() || !(source.getEntity() instanceof ServerPlayer)) return false;
        if(!raider()) return false;
        if(!engineHit(source)) {
            if(source.getEntity() instanceof ServerPlayer p) p.displayClientMessage(net.minecraft.network.chat.Component.translatable("sea.play.engine_stern"),true);
            return true;
        }
        int health=Math.max(0,engineHealth()-Math.min(20,Math.max(1,(int)amount*3)));entityData.set(HEALTH,health);
        OceanEventDirector.combatContribution((ServerLevel)level(),this,(ServerPlayer)source.getEntity());
        setHurtTime(8);
        if(health==0) {
            setRaider(false);
            var r=OceanEventDirector.record((ServerLevel)level(),event);
            if(r.getInt("type")==45 && node()==0) {
                r.putBoolean("transportStopped",true);r.putInt("waves",r.getInt("wave"));
                getPersistentData().remove("60sRetreatAt");
            } else getPersistentData().putLong("60sRetreatAt",level().getGameTime()+300);
            r.putInt("arrivals",0);
            for(var passenger:java.util.List.copyOf(getPassengers())) if(passenger instanceof SixtySecondsNpcEntity npc) {
                npc.setTarget(null);npc.setAiming(false);
                if(npc.pirateRole()==PirateRole.CAPTAIN) r.putInt("waves",r.getInt("wave"));
            }
        }
        return true;
    }
    @Override public void tick() {
        super.tick();
        if(!(level() instanceof ServerLevel level)) return;
        if(getPersistentData().hasUUID("60sTowOwner")) {
            var owner=level.getEntity(getPersistentData().getUUID("60sTowOwner"));
            if(owner==null || owner.distanceToSqr(this)>32*32) detachTow();
            else if(tickCount%20==0 && owner.distanceToSqr(this)>5*5) moveToward(owner.position(),.08);
        }
        if((tickCount+getId())%20==0 && (event==null || !OceanEventDirector.valid(level,event))) {discard();return;}
        if(getPersistentData().contains("60sRetreatAt") && level.getGameTime()>=getPersistentData().getLong("60sRetreatAt")) {
            if(node()==0 && OceanEventDirector.record(level,event).getInt("type")==45) {
                getPersistentData().remove("60sRetreatAt");
                var record=OceanEventDirector.record(level,event);
                record.putBoolean("transportStopped",true);
                record.putInt("waves",record.getInt("wave"));
                return;
            }
            for(var passenger:java.util.List.copyOf(getPassengers())) passenger.discard();discard();return;
        }
        if(!raider() || getPassengers().isEmpty() || engineHealth()<=0) {
            setDeltaMovement(net.minecraft.world.phys.Vec3.ZERO);
            if(Math.abs(getY()-waterY)>.01) setPos(getX(),waterY,getZ());
        }
    }
    @Override protected void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        if(event!=null) tag.putUUID("60sSeaEvent",event);
        tag.putInt("60sSeaNode",node);tag.putString("60sSeaScene",sceneKind().key());tag.putDouble("60sSeaY",waterY);
        tag.putBoolean("60sSeaRaider",raider());tag.putInt("60sSeaHealth",engineHealth());
        tag.putInt("60sObjectiveStep",objectiveStep());tag.putInt("60sPressure",pressure());tag.putFloat("60sMechanism",mechanismOffset());
    }
    @Override protected void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);event=tag.hasUUID("60sSeaEvent")?tag.getUUID("60sSeaEvent"):null;
        node=tag.getInt("60sSeaNode");waterY=tag.getDouble("60sSeaY");
        entityData.set(NODE,node);
        entityData.set(STEP,tag.getInt("60sObjectiveStep"));entityData.set(PRESSURE,tag.getInt("60sPressure"));entityData.set(MECHANISM,tag.getFloat("60sMechanism"));
        entityData.set(KIND,OceanSceneKind.from(tag.getString("60sSeaScene")).ordinal());
        entityData.set(HEALTH,tag.contains("60sSeaHealth")?tag.getInt("60sSeaHealth"):80);setRaider(tag.getBoolean("60sSeaRaider"));
        setNoGravity(true);refreshDimensions();
    }
}
