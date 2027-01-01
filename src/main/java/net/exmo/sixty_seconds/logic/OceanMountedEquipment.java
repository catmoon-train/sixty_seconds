package net.exmo.sixty_seconds.logic;

import net.exmo.sixty_seconds.content.entity.*;
import net.minecraft.nbt.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.*;
import net.minecraft.world.phys.Vec3;

/** Small synchronized display attachments follow real mounts; they never place world blocks. */
public final class OceanMountedEquipment {
    private OceanMountedEquipment() {}
    private static ListTag floats(float... values) {
        var list=new ListTag();for(float value:values) list.add(FloatTag.valueOf(value));return list;
    }
    private static void add(ServerLevel level,Entity owner,String key,String block,float x,float y,float z,float sx,float sy,float sz) {
        String slot="60sVisual/"+key;var tag=owner.getPersistentData();
        if(tag.hasUUID(slot) || !AiWorkBudget.take(level,TickWorkBudget.Work.SUMMON)) return;
        var display=EntityType.BLOCK_DISPLAY.create(level);if(display==null) return;
        var data=new CompoundTag();var state=new CompoundTag();state.putString("Name",block);data.put("block_state",state);
        var transform=new CompoundTag();transform.put("translation",floats(-sx/2,0,-sz/2));
        transform.put("scale",floats(sx,sy,sz));transform.put("left_rotation",floats(0,0,0,1));transform.put("right_rotation",floats(0,0,0,1));
        data.put("transformation",transform);data.putFloat("view_range",.6F);data.putFloat("width",8);data.putFloat("height",8);
        data.putInt("teleport_duration",3);display.load(data);
        display.getPersistentData().putUUID("60sMountOwner",owner.getUUID());
        display.getPersistentData().putString("60sMountKey",key);
        display.getPersistentData().putFloat("60sMountX",x);display.getPersistentData().putFloat("60sMountY",y);display.getPersistentData().putFloat("60sMountZ",z);
        if(tag.hasUUID(OceanEventDirector.EVENT)) display.getPersistentData().putUUID(OceanEventDirector.EVENT,tag.getUUID(OceanEventDirector.EVENT));
        position(display,owner);
        if(level.addFreshEntity(display)) {
            tag.putUUID(slot,display.getUUID());
            if(tag.hasUUID(OceanEventDirector.EVENT)) OceanEventDirector.record(level,tag.getUUID(OceanEventDirector.EVENT)).getCompound("entities").putUUID("mount/"+display.getUUID(),display.getUUID());
        }
    }
    private static boolean active(Entity owner,String key) {
        var tag=owner.getPersistentData();
        return switch(key) {
            case "canopy" -> tag.getBoolean("60sCanopy");
            case "anchor" -> tag.contains("60sAnchorAt");
            case "ground" -> tag.getBoolean("60sGrounded");
            default -> owner instanceof SixtySecondsRvEntity rv && java.util.Arrays.stream(SixtySecondsRvPart.values()).anyMatch(p->p.id().equals(key) && rv.hasPart(p));
        };
    }
    private static void position(Entity display,Entity owner) {
        var t=display.getPersistentData();
        Vec3 offset=new Vec3(t.getFloat("60sMountX"),t.getFloat("60sMountY"),t.getFloat("60sMountZ")).yRot((float)Math.toRadians(-owner.getYRot()));
        display.setPos(owner.position().add(offset));display.setYRot(owner.getYRot());
    }
    public static void tick(ServerLevel level,Entity entity) {
        if(level.dimension()!=net.exmo.sixty_seconds.SixtySeconds.OCEAN_DIMENSION) return;
        var tag=entity.getPersistentData();
        if(tag.hasUUID("60sMountOwner")) {
            Entity owner=level.getEntity(tag.getUUID("60sMountOwner"));
            if(owner==null) {if(entity.tickCount>200) entity.discard();return;}
            String key=tag.getString("60sMountKey");
            if(!active(owner,key)) {owner.getPersistentData().remove("60sVisual/"+key);entity.discard();return;}
            position(entity,owner);return;
        }
        if(entity.tickCount%20!=0 || !(entity instanceof net.minecraft.world.entity.vehicle.Boat || entity instanceof SixtySecondsVehicleEntity)) return;
        if(tag.getBoolean("60sCanopy")) add(level,entity,"canopy","minecraft:white_wool",0,entity.getBbHeight()+1.2F,0,3,.15F,3);
        if(tag.contains("60sAnchorAt")) add(level,entity,"anchor","minecraft:chain",1.2F,-.6F,0,.35F,1.4F,.35F);
        if(tag.getBoolean("60sGrounded")) add(level,entity,"ground","minecraft:copper_block",-1.2F,.2F,0,.15F,1.5F,.15F);
        if(entity instanceof SixtySecondsRvEntity rv) {
            int i=0;
            for(var part:new SixtySecondsRvPart[]{SixtySecondsRvPart.SEALED_FILTER_CABIN,SixtySecondsRvPart.SHIELDED_CABIN,SixtySecondsRvPart.THERMAL_CABIN,SixtySecondsRvPart.INSULATED_CABIN}) {
                if(rv.hasPart(part)) add(level,entity,part.id(),new String[]{"minecraft:oxidized_copper","minecraft:iron_block","minecraft:orange_terracotta","minecraft:yellow_terracotta"}[i],-1.1F+i*.7F,rv.getBbHeight(),0,.5F,.3F,.7F);i++;
            }
        }
    }
}
