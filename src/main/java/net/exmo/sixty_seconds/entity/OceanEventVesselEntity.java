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
    private UUID event; private int node; private double waterY;
    public OceanEventVesselEntity(EntityType<? extends Boat> type,Level level) {super(type,level);}
    @Override protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder); builder.define(KIND,0);builder.define(HEALTH,80);builder.define(ACTIVE,false);
    }
    public OceanSceneKind sceneKind() {return OceanSceneKind.values()[Math.floorMod(entityData.get(KIND),OceanSceneKind.values().length)];}
    public UUID eventId() {return event;}
    public int node() {return node;}
    public int engineHealth() {return entityData.get(HEALTH);}
    public boolean raider() {return entityData.get(ACTIVE);}
    public void setRaider(boolean value) {entityData.set(ACTIVE,value);}
    public void configure(UUID event,int node,OceanSceneKind kind,double waterY) {
        this.event=event;this.node=node;this.waterY=waterY; entityData.set(KIND,kind.ordinal());refreshDimensions();
        setNoGravity(true);
    }
    @Override public EntityDimensions getDimensions(Pose pose) {
        var kind=sceneKind();return EntityDimensions.scalable(kind.width,kind.height);
    }
    @Override public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
        super.onSyncedDataUpdated(key);if(KIND.equals(key)) refreshDimensions();
    }
    @Override protected boolean canAddPassenger(Entity passenger) {return raider() && passenger instanceof SixtySecondsNpcEntity && getPassengers().size()<3;}
    @Override public InteractionResult interact(Player player,InteractionHand hand) {
        if(player instanceof ServerPlayer serverPlayer && hand==InteractionHand.MAIN_HAND) OceanEventDirector.open(serverPlayer,this);
        return InteractionResult.sidedSuccess(level().isClientSide());
    }
    @Override public boolean hurt(DamageSource source,float amount) {
        if(level().isClientSide() || !(source.getEntity() instanceof ServerPlayer)) return false;
        if(!raider()) return false;
        int health=Math.max(0,engineHealth()-Math.min(20,Math.max(1,(int)amount*3)));entityData.set(HEALTH,health);
        setHurtTime(8);
        if(health==0) {
            setRaider(false);getPersistentData().putLong("60sRetreatAt",level().getGameTime()+300);
            var r=OceanEventDirector.record((ServerLevel)level(),event);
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
        if((tickCount+getId())%20==0 && (event==null || !OceanEventDirector.valid(level,event))) {discard();return;}
        if(getPersistentData().contains("60sRetreatAt") && level.getGameTime()>=getPersistentData().getLong("60sRetreatAt")) {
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
    }
    @Override protected void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);event=tag.hasUUID("60sSeaEvent")?tag.getUUID("60sSeaEvent"):null;
        node=tag.getInt("60sSeaNode");waterY=tag.getDouble("60sSeaY");
        entityData.set(KIND,OceanSceneKind.from(tag.getString("60sSeaScene")).ordinal());
        entityData.set(HEALTH,tag.contains("60sSeaHealth")?tag.getInt("60sSeaHealth"):80);setRaider(tag.getBoolean("60sSeaRaider"));
        setNoGravity(true);refreshDimensions();
    }
}
