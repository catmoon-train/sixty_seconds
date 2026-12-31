package net.exmo.sixty_seconds.entity;

import net.exmo.sixty_seconds.island.ShoreHabitats;
import net.exmo.sixty_seconds.logic.EncounterState;
import net.exmo.sixty_seconds.logic.SixtySecondsTechTree;
import net.exmo.sixty_seconds.registry.ModItems;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import java.util.UUID;

import static net.exmo.sixty_seconds.entity.ShoreSpecies.Body;

/** 野生个体不随区块写盘。领养时换成独立实体，释放地点 UUID，主人归属随 NBT 保存。 */
public final class ShoreAnimal extends PathfinderMob {
    public enum State { FORAGE, ALERT, FLEE, HOME }
    private static final EntityDataAccessor<Integer> SPECIES = SynchedEntityData.defineId(ShoreAnimal.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> STATE = SynchedEntityData.defineId(ShoreAnimal.class, EntityDataSerializers.INT);
    private String site;
    private int slot;
    private UUID owner;
    private BlockPos home;
    private Vec3 target;
    private Vec3 pathGoal;
    private long nextPathAt, nextAlarmAt;

    public ShoreAnimal(EntityType<? extends ShoreAnimal> type, Level level) {
        super(type, level);
        setPersistenceRequired();
        xpReward = 0;
    }

    @Override protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(SPECIES, 0);
        builder.define(STATE, 0);
    }

    public ShoreSpecies species() { return ShoreSpecies.byId(entityData.get(SPECIES)); }
    public State state() { return State.values()[entityData.get(STATE)]; }
    public boolean wild() { return site != null && owner == null; }
    private String key() { return site + "/" + slot; }
    @Override public boolean shouldBeSaved() { return !wild() && super.shouldBeSaved(); }
    @Override protected int decreaseAirSupply(int air) {
        return species().aquatic() || species().body == Body.SEAL ? getMaxAirSupply() : super.decreaseAirSupply(air);
    }
    @Override public boolean isPushable() { return species().body != Body.CLAM && super.isPushable(); }
    @Override protected Component getTypeName() { return Component.translatable("entity.sixty_seconds.shore." + species().key); }

    public void bind(ServerLevel level, ShoreSpecies species, String site, int slot) {
        entityData.set(SPECIES, species.ordinal());
        home = blockPosition();
        setNoGravity(species.flying() || species.body == Body.RAY);
        this.site = site;
        this.slot = slot;
        EncounterState.mark(level, this);
    }

    public boolean current(ServerLevel level) {
        var game = EncounterState.data(level);
        return wild() && EncounterState.current(this, game.encounters)
                && getPersistentData().getInt(EncounterState.DAY) == game.dayNumber
                && game.encounters.getInt(key()) < game.dayNumber;
    }

    @Override public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putString("ShoreSpecies", species().name());
        if (owner != null) tag.putUUID("ShoreOwner", owner);
        if (home != null) tag.putLong("ShoreHome", home.asLong());
    }

    @Override public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        for (var s : ShoreSpecies.values()) if (s.name().equals(tag.getString("ShoreSpecies"))) entityData.set(SPECIES, s.ordinal());
        owner = tag.hasUUID("ShoreOwner") ? tag.getUUID("ShoreOwner") : null;
        home = tag.contains("ShoreHome") ? BlockPos.of(tag.getLong("ShoreHome")) : blockPosition();
        setNoGravity(species().flying() || species().body == Body.RAY);
    }

    private boolean claim(ServerLevel level) {
        var game = EncounterState.data(level);
        return current(level) && ShoreHabitats.take(game.encounters, key(), game.dayNumber);
    }

    @Override public void die(DamageSource cause) {
        if (dead) return;
        if (level() instanceof ServerLevel level && wild() && ShoreHabitats.running(level) && claim(level)
                && cause.getEntity() instanceof ServerPlayer player && ShoreHabitats.eligible(player)) {
            boolean crab = species() == ShoreSpecies.RIVET_CRAB || species() == ShoreSpecies.COCONUT_CRAB;
            spawnAtLocation(new ItemStack(species().reward(true, random.nextInt(4) == 0), crab ? 1 + random.nextInt(2) : 1));
            if (crab) spawnAtLocation(ModItems.SHELL_FLAKE.get());
        }
        super.die(cause);
    }

    @Override public boolean hurt(DamageSource source, float damage) {
        if (owner != null && source.getEntity() instanceof Player p && !p.getUUID().equals(owner)) return false;
        return super.hurt(source, damage);
    }

    @Override protected InteractionResult mobInteract(Player user, InteractionHand hand) {
        if (level().isClientSide) return InteractionResult.SUCCESS;
        if (!(user instanceof ServerPlayer player) || !isAlive() || !ShoreHabitats.eligible(player)) return InteractionResult.PASS;
        var level = player.serverLevel();
        var team = SixtySecondsTechTree.team(player);
        var held = player.getItemInHand(hand);
        if (team == null || !ShoreHabitats.running(level)) return InteractionResult.PASS;
        boolean trained = team.unlockedTech.contains("capture_animal_1");
        if (owner != null) {
            if (!owner.equals(player.getUUID()) || !trained) return InteractionResult.FAIL;
            if (held.is(Items.WHEAT_SEEDS) && species().body == Body.BIRD) {
                var game = EncounterState.data(level);
                if (ShoreHabitats.take(game.encounters, "wild/egg/" + getUUID(), game.dayNumber)) {
                    held.shrink(1);
                    ShoreHabitats.give(player, new ItemStack(ModItems.MARSH_EGG.get()));
                } else player.displayClientMessage(Component.translatable("message.sixty_seconds.nest.empty"), true);
            }
            return InteractionResult.SUCCESS;
        }
        if (!current(level)) return InteractionResult.PASS;
        if (held.isEmpty()) {
            if (species().body == Body.CLAM && state() != State.FORAGE) {
                player.displayClientMessage(Component.translatable("message.sixty_seconds.nest.closed"), true);
                return InteractionResult.FAIL;
            }
            ShoreHabitats.gather(player, site, species());
            return InteractionResult.SUCCESS;
        }
        if (!trained || !(held.is(ModItems.SIXTY_SECONDS_SIMPLE_BAIT) || held.is(ModItems.SIXTY_SECONDS_FRAGRANT_BAIT)
                || held.is(ModItems.SIXTY_SECONDS_REFINED_BAIT))) return InteractionResult.PASS;
        var captive = new ShoreAnimal(net.exmo.sixty_seconds.registry.ModEntities.SHORE_ANIMAL.get(), level);
        captive.entityData.set(SPECIES, species().ordinal());
        captive.owner = player.getUUID();
        captive.setNoGravity(species().flying() || species().body == Body.RAY);
        captive.home = blockPosition();
        captive.moveTo(getX(), getY(), getZ(), getYRot(), 0);
        if (!claim(level)) return InteractionResult.FAIL;
        if (!level.addFreshEntity(captive)) {
            EncounterState.book(level).remove(key());
            return InteractionResult.FAIL;
        }
        held.shrink(1);
        discard();
        player.displayClientMessage(Component.translatable("message.sixty_seconds.nest.capture"), true);
        return InteractionResult.SUCCESS;
    }

    private void route(Vec3 goal, double speed) {
        if (!level().hasChunkAt(BlockPos.containing(goal))) return;
        if (species().flying() || species().body == Body.RAY || species().body == Body.SEAL
                && level().getFluidState(BlockPos.containing(goal)).is(net.minecraft.tags.FluidTags.WATER)) {
            getNavigation().stop(); target = goal; return;
        }
        long now = level().getGameTime();
        if (now < nextPathAt || pathGoal != null && pathGoal.distanceToSqr(goal) < 9 && !getNavigation().isDone()) return;
        if (!(level() instanceof ServerLevel level) || !net.exmo.sixty_seconds.logic.AiWorkBudget.take(
                level, net.exmo.sixty_seconds.logic.TickWorkBudget.Work.PATH)) return;
        boolean moved = getNavigation().moveTo(goal.x, goal.y, goal.z, speed);
        nextPathAt = now + (moved ? 40 : 100);
        pathGoal = moved ? goal : null;
    }

    private Vec3 forageGoal(ServerLevel level, ShoreEcology.Profile profile, Player near, boolean fleeing) {
        Vec3 nest = Vec3.atBottomCenterOf(home);
        Vec3 away = position().subtract(near.position()).multiply(1, 0, 1).normalize();
        Vec3 best = nest;
        double bestScore = -Double.MAX_VALUE;
        for (int n = 0; n < 6; n++) {
            double angle = (tickCount / 20 + getUUID().hashCode() % 97 + n) * 2.399963;
            Vec3 offset = fleeing ? away.scale(5).add(Math.sin(angle) * 2, 0, Math.cos(angle) * 2)
                    : new Vec3(Math.sin(angle), 0, Math.cos(angle)).scale(2 + profile.wanderRange() * (n + 1) / 6.0);
            Vec3 center = fleeing ? position() : nest;
            BlockPos column = BlockPos.containing(center.add(offset));
            if (!home.closerThan(column.atY(home.getY()), 14) || !level.hasChunkAt(column)) continue;
            int y = species().aquatic() ? home.getY() : level.getHeight(
                    profile.habitat() == ShoreEcology.Habitat.CANOPY
                            ? net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING
                            : net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column.getX(), column.getZ());
            if (Math.abs(y - home.getY()) > (species().flying() ? 14 : 5)) continue;
            BlockPos pos = new BlockPos(column.getX(), y, column.getZ());
            if (species().flying()) pos = pos.above(profile.height());
            if (species().body == Body.SEAL && fleeing
                    && level.getFluidState(pos.below()).is(net.minecraft.tags.FluidTags.WATER)) pos = pos.below();
            boolean swimming = species().aquatic() || species().body == Body.SEAL
                    && level.getFluidState(pos).is(net.minecraft.tags.FluidTags.WATER);
            if (swimming) {
                if (!level.getFluidState(pos).is(net.minecraft.tags.FluidTags.WATER)) continue;
            } else if (!level.getFluidState(pos).isEmpty() || !level.getBlockState(pos).getCollisionShape(level, pos).isEmpty()
                    || !level.getBlockState(pos.above()).getCollisionShape(level, pos.above()).isEmpty()) continue;
            var floor = level.getBlockState(pos.below(species().flying() ? profile.height() + 1 : 1));
            if (floor.is(net.minecraft.world.level.block.Blocks.MAGMA_BLOCK) || floor.is(net.minecraft.world.level.block.Blocks.LAVA)) continue;
            if (!species().flying() && !swimming && !floor.isSolidRender(level, pos.below())) continue;
            int light = level.getMaxLocalRawBrightness(pos);
            double score = -n * .01 + (fleeing ? pos.distToCenterSqr(near.position()) * .1 : 0);
            if (species().body == Body.SEAL && swimming && fleeing) score += 20;
            switch (profile.habitat()) {
                case SHADE, QUIET -> score += 15 - light;
                case CANOPY -> score += floor.is(net.minecraft.tags.BlockTags.LEAVES) ? 12 : 0;
                case ROCK -> score += floor.is(net.minecraft.tags.BlockTags.BASE_STONE_OVERWORLD) ? 8 : 0;
                case SOIL -> score += floor.is(net.minecraft.tags.BlockTags.DIRT) ? 8 : 0;
                case STRUCTURE -> score += floor.is(net.minecraft.tags.BlockTags.PLANKS)
                        || floor.is(net.minecraft.world.level.block.Blocks.IRON_BLOCK)
                        || floor.is(net.minecraft.world.level.block.Blocks.HAY_BLOCK) ? 8 : 0;
                case OPEN_WATER -> score += level.getFluidState(pos.above()).is(net.minecraft.tags.FluidTags.WATER) ? 8 : 0;
                case SHORE -> {
                    for (var direction : net.minecraft.core.Direction.Plane.HORIZONTAL) {
                        BlockPos edge = pos.relative(direction).atY(home.getY());
                        if (level.hasChunkAt(edge) && level.getFluidState(edge).is(net.minecraft.tags.FluidTags.WATER)) score += 3;
                    }
                }
            }
            if (species() == ShoreSpecies.OIL_BIRD && (floor.is(net.minecraft.world.level.block.Blocks.COAL_BLOCK)
                    || floor.is(net.minecraft.world.level.block.Blocks.BLACK_CONCRETE))) score -= 30;
            if (score > bestScore) { bestScore = score; best = Vec3.atBottomCenterOf(pos); }
        }
        return best;
    }

    @Override public void tick() {
        super.tick();
        if (!(level() instanceof ServerLevel level) || !isAlive() || (!wild() && owner == null)) return;
        var animal = species();
        if (animal.body == Body.CLAM) setDeltaMovement(Vec3.ZERO);
        if (target != null) {
            Vec3 delta = target.subtract(position());
            if (delta.lengthSqr() < 1 || horizontalCollision || !level.hasChunkAt(BlockPos.containing(target))) {
                target = null;
                if (animal.flying() || animal.body == Body.RAY) setDeltaMovement(Vec3.ZERO);
            } else {
                setDeltaMovement(delta.normalize().scale(state() == State.FLEE ? .24 : .13));
                setYRot((float) Math.toDegrees(Math.atan2(-delta.x, delta.z)));
            }
        }
        int interval = 20 + Math.floorMod(getUUID().hashCode(), 21);
        if (Math.floorMod(level.getGameTime() + getId(), interval) != 0) return;
        if (wild() && (!ShoreHabitats.running(level) || !current(level))) { discard(); return; }
        if (owner != null) {
            var keeper = level.getPlayerByUUID(owner);
            if (keeper != null && !keeper.isSpectator() && keeper.distanceToSqr(this) < 32 * 32
                    && keeper.distanceToSqr(this) > 9 && !animal.aquatic()) route(keeper.position().add(0, animal.flying() ? 2 : 0, 0), 1.05);
            return;
        }
        Player near = level.getNearestPlayer(this, 56);
        if (near == null) { getNavigation().stop(); target = null; return; }
        var profile = ShoreEcology.profile(animal);
        boolean alarm = profile.alarm(near.distanceToSqr(this), near.isShiftKeyDown(),
                near.walkDist != near.walkDistO, near.isSprinting(), level.getMaxLocalRawBrightness(blockPosition()));
        if (animal.body == Body.LIZARD && isOnFire()) alarm = true;
        State next = !home.closerThan(blockPosition(), 16) ? State.HOME
                : alarm ? profile.guardsNest() || state() == State.FORAGE ? State.ALERT : State.FLEE
                : !home.closerThan(blockPosition(), 11) ? State.HOME : State.FORAGE;
        entityData.set(STATE, next.ordinal());
        if (next == State.ALERT && animal.body == Body.DOG && level.getGameTime() >= nextAlarmAt) {
            playSound(SoundEvents.WOLF_GROWL, .8f, 1);
            nextAlarmAt = level.getGameTime() + 200;
        }
        if (near instanceof ServerPlayer p && near.distanceToSqr(this) < 16 && tickCount % 100 < interval)
            p.displayClientMessage(Component.translatable("message.sixty_seconds.nest.hint." + animal.key), true);
        if (animal.body == Body.CLAM) return;
        if (next == State.ALERT) { target = null; getNavigation().stop(); return; }
        Vec3 goal = next == State.HOME ? Vec3.atBottomCenterOf(home).add(0, animal.flying() ? profile.height() : 0, 0)
                : forageGoal(level, profile, near, next == State.FLEE);
        route(goal, next == State.FLEE ? 1.3 : .85);
    }
}
