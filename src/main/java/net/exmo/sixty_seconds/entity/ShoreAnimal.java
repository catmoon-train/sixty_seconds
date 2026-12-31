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
            ShoreHabitats.gather(player, site, species());
            return InteractionResult.SUCCESS;
        }
        if (!trained || !(held.is(ModItems.SIXTY_SECONDS_SIMPLE_BAIT) || held.is(ModItems.SIXTY_SECONDS_FRAGRANT_BAIT)
                || held.is(ModItems.SIXTY_SECONDS_REFINED_BAIT))) return InteractionResult.PASS;
        var captive = new ShoreAnimal(net.exmo.sixty_seconds.registry.ModEntities.SHORE_ANIMAL.get(), level);
        captive.entityData.set(SPECIES, species().ordinal());
        captive.owner = player.getUUID();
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
        if (species().flying() || species().body == Body.RAY) target = goal;
        else getNavigation().moveTo(goal.x, goal.y, goal.z, speed);
    }

    @Override public void tick() {
        super.tick();
        if (!(level() instanceof ServerLevel level) || !isAlive() || (!wild() && owner == null)) return;
        var animal = species();
        if (animal.body == Body.CLAM) setDeltaMovement(Vec3.ZERO);
        if (target != null) {
            Vec3 delta = target.subtract(position());
            if (delta.lengthSqr() < 1 || !level.hasChunkAt(BlockPos.containing(target))) target = null;
            else {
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
                    && keeper.distanceToSqr(this) > 9 && !animal.aquatic()) route(keeper.position(), 1.05);
            return;
        }
        Player near = level.getNearestPlayer(this, 56);
        if (near == null) { getNavigation().stop(); target = null; return; }
        boolean sensitive = animal == ShoreSpecies.ECHO_MOTH || animal == ShoreSpecies.BLIND_RAY;
        boolean alarm = near.distanceToSqr(this) < (sensitive ? 16 : 25 + Math.floorMod(site.hashCode(), 24))
                && !near.isShiftKeyDown() && (!sensitive || near.isSprinting() || near.walkDist != near.walkDistO);
        if (animal == ShoreSpecies.CRYSTAL_BAT || animal == ShoreSpecies.MUD_MUSSEL) alarm |= level.getMaxLocalRawBrightness(blockPosition()) > 10;
        if (animal.body == Body.LIZARD && isOnFire()) alarm = true;
        State next = !home.closerThan(blockPosition(), 13) ? State.HOME
                : alarm ? state() == State.ALERT || state() == State.FLEE ? State.FLEE : State.ALERT
                : !home.closerThan(blockPosition(), 6) ? State.HOME : State.FORAGE;
        entityData.set(STATE, next.ordinal());
        if (next == State.ALERT && animal.body == Body.DOG) playSound(SoundEvents.WOLF_GROWL, .8f, 1);
        if (near instanceof ServerPlayer p && near.distanceToSqr(this) < 16 && tickCount % 100 < interval)
            p.displayClientMessage(Component.translatable("message.sixty_seconds.nest.hint"), true);
        if (animal.body == Body.CLAM) return;
        double angle = (tickCount + getId()) * .05;
        var nest = Vec3.atBottomCenterOf(home);
        Vec3 goal = switch (next) {
            case FORAGE -> nest.add(3 * Math.sin(angle), animal.flying() ? 1 : 0, 3 * Math.cos(angle));
            case ALERT -> position();
            case FLEE -> position().add(position().subtract(near.position()).multiply(1,0,1).normalize().scale(6));
            case HOME -> nest;
        };
        if (animal.flying() && alarm) goal = nest.add(6 * Math.sin(angle), 4, 6 * Math.cos(angle));
        if (animal.body == Body.RAY && !level.getFluidState(BlockPos.containing(goal)).is(net.minecraft.tags.FluidTags.WATER)) goal = nest;
        if (next == State.ALERT) getNavigation().stop();
        else route(goal, next == State.FLEE ? 1.3 : .85);
    }
}
