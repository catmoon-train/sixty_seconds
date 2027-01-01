package net.exmo.sixty_seconds.content.entity;

import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/** 海洋模式的队伍基地，继承房车完整的燃油、座位、维修、升级及控制台功能。 */
public final class SixtySecondsRescueBoatEntity extends SixtySecondsRvEntity {
    public static final float BEACH_SPEED_MULTIPLIER = 0.04F;

    public SixtySecondsRescueBoatEntity(EntityType<? extends Mob> type, Level level) {
        super(type, level);
    }

    @Override
    public boolean isRescueBoat() {
        return true;
    }

    @Override
    public boolean canFloatOnWater() {
        return true;
    }

    @Override
    protected int decreaseAirSupply(int air) {
        return getMaxAirSupply();
    }

    @Override
    public boolean isPushedByFluid() {
        return false;
    }

    @Override
    public boolean supportsPart(SixtySecondsRvPart part) {
        return part != SixtySecondsRvPart.MARINE_MOD;
    }

    @Override
    protected float terrainSpeedMultiplier() {
        return movementMultiplier(isOnWaterSurface(), hasPart(SixtySecondsRvPart.LAND_DRIVE));
    }

    public static float movementMultiplier(boolean onWater, boolean landDrive) {
        return onWater || landDrive ? 1.0F : BEACH_SPEED_MULTIPLIER;
    }

    @Override
    protected Vec3 seatOffset(int seat) {
        return new Vec3(seat % 2 == 0 ? 0.7 : -0.7, seat < 2 ? 0.85 : 3.1,
                seat < 2 ? 0.9 : -0.5);
    }
}
