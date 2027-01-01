package net.exmo.sixty_seconds.entity;

import net.exmo.sixty_seconds.logic.EncounterState;
import net.exmo.sixty_seconds.bridge.GameUtils;
import net.exmo.sixty_seconds.SixtySecondsBalance;
import net.exmo.sixty_seconds.component.SixtySecondsStatsComponent;
import net.exmo.sixty_seconds.logic.SixtySecondsDifficulty;
import net.exmo.sixty_seconds.logic.SixtySecondsHealthSystem;
import net.exmo.sixty_seconds.registry.ModSounds;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.level.Level;

/**
 * 60s 模式自研怪物基类（替代原版僵尸夜袭者）：
 * <ul>
 *   <li><b>和平难度存活</b>：本模式全程 PEACEFUL，覆写 {@link #shouldDespawnInPeaceful()}=false
 *       即免疫 {@code Mob.checkDespawn} 的和平清除（自研实体无需 {@code SixtySecondsMobPeacefulMixin} 放行）。</li>
 *   <li><b>攻击玩家</b>：和平难度下原版怪对玩家伤害恒为 0（{@code Player.hurt} 按难度清零、
 *       ALLOW_DAMAGE 链不触发），故 {@link #doHurtTarget} 绕过原版伤害链、直接
 *       {@link SixtySecondsHealthSystem#applyInjury} 结算健康伤害（走倒地/处决路径）。</li>
 *   <li><b>变体</b>：{@link Variant} 四种基础怪（拖行者/奔跑者/重锤兽/吐酸者），一种实体类型 +
 *       SynchedEntityData 同步变体号，客户端渲染按变体换贴图（{@code SixtySecondsMonsterRenderer}）。</li>
 *   <li><b>自清理</b>：模式结束（isActive=false）自毁；非战场怪（夜袭者见
 *       {@link #setBattleMob}）身边 64 格无人持续 1 分钟自散，防游荡怪堆积。</li>
 * </ul>
 * 继承 {@link Zombie}：夜袭系统（{@code SixtySecondsDefenseSystem}）按 Zombie 类型追踪冲门/打路障，
 * 自研怪可无缝接入原有冲门/掉落/召唤哨逻辑。
 */
public class SixtySecondsMonsterEntity extends Zombie implements SixtySecondsDoorBreaker {
    /** 所有 60s 自研怪共用 tag（枪械/手雷/清场兜底按它识别；实体自身逻辑用 instanceof）。 */
    public static final String PVE_TAG = "sixty_seconds_pve_monster";

    /** 由 `60s spawn` 指令召唤的实体专用 tag：永不被任何自动清理逻辑移除（只能被打死）。 */
    public static final String ADMIN_SPAWN_TAG = "sixty_seconds_admin_spawn";

    private static final EntityDataAccessor<Integer> VARIANT =
            SynchedEntityData.defineId(SixtySecondsMonsterEntity.class, EntityDataSerializers.INT);

    /** 变体：生命 / 移速 / 对玩家健康伤害 / 对门（路障）每秒伤害 / 贴图名。新值只能追加在末尾（id 网络同步）。 */
    public enum Variant {
        /** 拖行者：基础近战怪，中速中血。 */
        SHAMBLER(0, 24.0, 0.21, 16, 2, "sixty_seconds_shambler"),
        /** 奔跑者：速度快、血薄、伤害低，负责施压。 */
        RUNNER(1, 14.0, 0.30, 10, 1, "sixty_seconds_runner"),
        /** 重锤兽：慢速高血高伤，破门主力。 */
        BRUTE(2, 60.0, 0.18, 30, 5, "sixty_seconds_brute"),
        /** 吐酸者：中距吐酸（酸液投射物，命中扣健康+污染），近战弱。 */
        SPITTER(3, 18.0, 0.22, 8, 1, "sixty_seconds_spitter"),
        // ── 扩充批次（勿插队/重排）────────────────────────────────────
        /** 潜袭者：极快、血薄，远离目标时隐身潜行、贴近才现形（见 {@link #tickStalker}）。 */
        STALKER(4, 16.0, 0.34, 14, 2, "sixty_seconds_stalker"),
        /** 嚎叫者：定期嚎叫，给周围怪加速光环（见 {@link #tickHowler}），本体近战弱。 */
        HOWLER(5, 28.0, 0.22, 8, 2, "sixty_seconds_howler"),
        /** 爆裂怪：慢速，死亡时自爆造成范围健康伤害+击飞（见 {@link #explodeOnDeath}）。 */
        BLOATER(6, 30.0, 0.16, 6, 3, "sixty_seconds_bloater"),
        /** 装甲重锤：极高血、单次受击封顶（枪械也无法一枪即死），破门最强。 */
        JUGGERNAUT(7, 120.0, 0.15, 34, 9, "sixty_seconds_juggernaut"),
        // ── 第二批扩充（10 种常规小怪，勿插队/重排）────────────────────
        /** 余烬爬行者：快、血薄，远程吐焰（复用吐酸行为）。 */
        CINDERLING(8, 16.0, 0.26, 12, 2, "sixty_seconds_cinderling"),
        /** 寒霜爬行者：中速，远程吐霜（复用吐酸行为）。 */
        FROSTLING(9, 20.0, 0.24, 10, 2, "sixty_seconds_frostling"),
        /** 枯壳重锤：慢速高血，破门好手。 */
        HUSKBRUTE(10, 75.0, 0.16, 28, 6, "sixty_seconds_huskbrute"),
        /** 掠影：极快、血薄，潜行贴近（复用潜袭行为）。 */
        RAVENOR(11, 22.0, 0.32, 14, 2, "sixty_seconds_ravenor"),
        /** 哀嚎者：定期嚎叫加速光环（复用嚎叫行为），本体近战弱。 */
        WAILER(12, 34.0, 0.21, 9, 3, "sixty_seconds_wailer"),
        /** 爆碎者：慢速，近战爆发型，血薄伤害中。 */
        BURSTER(13, 26.0, 0.17, 6, 3, "sixty_seconds_burster"),
        /** 嗜血猎犬：快速近战 Bruiser，破门中坚。 */
        GOREHOUND(14, 40.0, 0.28, 18, 4, "sixty_seconds_gorehound"),
        /** 暗默：极快、血薄，潜行突袭（复用潜袭行为）。 */
        SHADOWMUTE(15, 18.0, 0.30, 12, 2, "sixty_seconds_shadowmute"),
        /** 白骨领主：极高血、破门最强，移速极慢。 */
        BONELORD(16, 90.0, 0.14, 26, 8, "sixty_seconds_bonelord"),
        /** 棘行体：中速高伤，均衡型。 */
        SPINEWALKER(17, 36.0, 0.20, 16, 4, "sixty_seconds_spinewalker");

        public final int id;
        public final double health;
        public final double speed;
        /** 近战命中玩家扣的健康值。 */
        public final int injury;
        /** 对家门/路障每秒伤害（夜袭时由 DefenseSystem 结算）。 */
        public final int doorDps;
        public final String textureName;

        Variant(int id, double health, double speed, int injury, int doorDps, String textureName) {
            this.id = id;
            this.health = health;
            this.speed = speed;
            this.injury = injury;
            this.doorDps = doorDps;
            this.textureName = textureName;
        }

        public static Variant byId(int id) {
            for (Variant variant : values()) {
                if (variant.id == id) {
                    return variant;
                }
            }
            return SHAMBLER;
        }

        public String nameKey() {
            return "entity.sixty_seconds." + textureName;
        }
    }

    /** 战场怪（夜袭者/召唤哨）：无人也不自散（战场区块常加载、离线也冲门）。 */
    private boolean battleMob = false;
    /** 身边无人累计 tick（非战场怪 1 分钟自散）。 */
    private int lonelyTicks = 0;
    /** 吐酸冷却（吐酸者变体）。 */
    private int spitCooldown = 0;

    public SixtySecondsMonsterEntity(EntityType<? extends Zombie> entityType, Level level) {
        super(entityType, level);
    }

    @Override
    protected void registerGoals() {
        super.registerGoals();
        goalSelector.removeAllGoals(goal -> goal instanceof net.minecraft.world.entity.ai.goal.MeleeAttackGoal);
        goalSelector.addGoal(2, new BoundedMeleeGoal(this));
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(VARIANT, Variant.SHAMBLER.id);
    }

    /** 生成后按变体装配属性（生命/移速）与名字；{@code healthMult} 供区域等级/强度档缩放。 */
    public void applyVariant(Variant variant, double healthMult, double speedMult) {
        this.entityData.set(VARIANT, variant.id);
        addTag(PVE_TAG);
        double health = variant.health * healthMult;
        var maxHealth = getAttribute(Attributes.MAX_HEALTH);
        if (maxHealth != null) {
            maxHealth.setBaseValue(health);
        }
        var moveSpeed = getAttribute(Attributes.MOVEMENT_SPEED);
        if (moveSpeed != null) {
            moveSpeed.setBaseValue(variant.speed * speedMult);
        }
        setHealth((float) health);
        setCustomName(net.minecraft.network.chat.Component.translatable(variant.nameKey()));
        setCustomNameVisible(false); // 小怪不显示实体名称牌
        setPersistenceRequired();
        // 难度：变体装配会重设 base 属性，故以新 base 为基准重新施加难度缩放
        SixtySecondsDifficulty.reapply(this);
    }

    public Variant getVariant() {
        return Variant.byId(this.entityData.get(VARIANT));
    }

    /** 小怪（mob 系列）一律不显示实体悬浮名称牌。 */
    @Override
    public boolean shouldShowName() {
        return false;
    }

    public void setBattleMob(boolean battleMob) {
        this.battleMob = battleMob;
    }

    /** 客户端渲染取贴图（按变体）。 */
    public ResourceLocation textureLocation() {
        return ResourceLocation.fromNamespaceAndPath("sixty_seconds",
                "textures/entity/" + getVariant().textureName + ".png");
    }

    // ── 音效：每个变体使用各自独立的音效，不再统一用僵尸音 ──
    @Override
    public SoundEvent getAmbientSound() {
        return ModSounds.ambientOf(getVariant().name().toLowerCase());
    }

    @Override
    public SoundEvent getHurtSound(DamageSource source) {
        return ModSounds.hurtOf(getVariant().name().toLowerCase());
    }

    @Override
    public SoundEvent getDeathSound() {
        return ModSounds.deathOf(getVariant().name().toLowerCase());
    }

    // ── 和平难度 / 持久化：本模式全程 PEACEFUL，自研怪不被清、不换水生形态、不晒伤 ────
    @Override
    public boolean shouldDespawnInPeaceful() {
        return false;
    }

    @Override
    public boolean removeWhenFarAway(double distanceToClosestPlayer) {
        return false;
    }

    @Override
    public boolean requiresCustomPersistence() {
        return true;
    }

    @Override
    protected boolean isSunSensitive() {
        return false;
    }

    @Override
    protected boolean convertsInWater() {
        return false;
    }

    /** 近战命中：绕过原版伤害链（和平难度清零），直接按变体伤害结算健康值。 */
    @Override
    public boolean doHurtTarget(Entity target) {
        if (target.level() != level()) return false;
        if (level() instanceof ServerLevel serverLevel && EncounterState.active(serverLevel)
                && target instanceof ServerPlayer player) {
            if (!isValidPrey(player)) {
                setTarget(null);
                return false;
            }
            // 受击无敌帧：绕过了 super.doHurtTarget → target.hurt()，需手动设置，
            // 否则玩家没有原版 10 tick 的无敌保护，会被无间隔连击秒杀。
            swing(net.minecraft.world.InteractionHand.MAIN_HAND, true);
            player.invulnerableTime = 10;
            playSound(ModSounds.ambientOf(getVariant().name().toLowerCase()), 0.4F, 1.0F);
            SixtySecondsHealthSystem.applyInjury(player, null,
                    SixtySecondsDifficulty.scaleInjury(this, meleeInjury()));
            return true;
        }
        return super.doHurtTarget(target);
    }

    /** 本次近战命中扣的健康值（Boss 覆写为按等级缩放）。 */
    protected int meleeInjury() {
        return getVariant().injury;
    }

    /** 对家门/路障每秒伤害（夜袭时由 DefenseSystem 按 {@link SixtySecondsDoorBreaker} 取值）。 */
    @Override
    public int doorDps() {
        return getVariant().doorDps;
    }

    /**
     * 装甲重锤：单次受击封顶（枪械 1000「即死」对它只按封顶生效，需连打几发）；
     * 其余变体照常（普通怪一枪即死）。Boss 另有自己的 hurt 封顶覆写。
     */
    @Override
    public boolean hurt(net.minecraft.world.damagesource.DamageSource source, float amount) {
        if (getVariant() == Variant.JUGGERNAUT) {
            return super.hurt(source, Math.min(amount, JUGGERNAUT_MAX_SINGLE_HIT));
        }
        return super.hurt(source, amount);
    }

    /** 装甲重锤单次受击封顶（约需 3~4 发枪打死满血 120）。 */
    private static final float JUGGERNAUT_MAX_SINGLE_HIT = 35.0F;
    /** 爆裂怪自爆参数。 */
    private static final double BLOATER_RADIUS = 4.0;
    private static final int BLOATER_INJURY = 22;
    /** 嚎叫者光环刷新间隔与半径。 */
    private static final int HOWLER_AURA_INTERVAL = 40;
    private static final double HOWLER_AURA_RADIUS = 12.0;

    /**
     * 拦截 AI 寻敌：旁观/创造/倒地/变怪玩家不作为可攻击目标，
     * 从根上防止 AI 目标选择时选中旁观者（仅靠 tick 清目标会导致选中→清空→再选中的抖动）。
     */
    @Override
    public boolean canAttack(LivingEntity target) {
        if (target.level() != level()) return false;
        if (target instanceof ServerPlayer player && !isValidPrey(player)) {
            return false;
        }
        return EncounterState.inPatrol(this, target.blockPosition()) && super.canAttack(target);
    }

    @Override
    public void tick() {
        super.tick();
        if (!(level() instanceof ServerLevel serverLevel)) {
            return;
        }
        // 模式已结束：全部自毁（免游戏外残留；reset 的按 tag 清扫是二重兜底）
        boolean pulse = (tickCount + getId()) % 20 == 0;
        if(pulse && !net.exmo.sixty_seconds.logic.OceanEventDirector.managedAlive(serverLevel,this)) {discard();return;}
        if (pulse && getPersistentData().contains("60sMinionExpires")) {
            long expires = getPersistentData().getLong("60sMinionExpires");
            if (serverLevel.getGameTime() >= expires || getPersistentData().hasUUID("60sSummoner")
                    && !(serverLevel.getEntity(getPersistentData().getUUID("60sSummoner")) instanceof SixtySecondsBossEntity)) {
                discard();
                return;
            }
        }
        if ((pulse || tickCount == 1) && !getTags().contains(ADMIN_SPAWN_TAG) && EncounterState.expiredLand(serverLevel, this)) {
            discard();
            return;
        }
        if ((pulse || tickCount == 1) && EncounterState.patrol(this, false) && !getPersistentData().contains("sixty_seconds_decoy_target")) {
            acquirePlayerTarget(serverLevel);
        }
        // 诱饵弹吸引：标记未到期时持续导航到爆点并抑制重新锁定玩家
        if (getPersistentData().contains("sixty_seconds_decoy_target")) {
            int[] t = getPersistentData().getIntArray("sixty_seconds_decoy_target");
            if (t.length >= 4 && serverLevel.getGameTime() <= t[3]) {
                setTarget(null);
                setLastHurtByMob(null);
                if ((tickCount + getId()) % 10 == 0 && getNavigation().isDone()) {
                    net.exmo.sixty_seconds.logic.AiWorkBudget.navigate(serverLevel, this,
                            new net.minecraft.world.phys.Vec3(t[0] + .5, t[1], t[2] + .5), 1.25);
                }
            } else {
                getPersistentData().remove("sixty_seconds_decoy_target");
            }
        }
        // 目标有效性：倒地者（怪打不动）/变怪玩家/创造/旁观 不作为追击目标
        if (getTarget() instanceof ServerPlayer targetPlayer && !isValidPrey(targetPlayer)) {
            setTarget(null);
        }
        if (spitCooldown > 0) {
            spitCooldown--;
        }
        switch (getVariant()) {
            case SPITTER, CINDERLING, FROSTLING -> tickSpit(serverLevel);
            case STALKER, RAVENOR, SHADOWMUTE -> tickStalker(serverLevel);
            case HOWLER, WAILER -> tickHowler(serverLevel);
            case BLOATER -> {
            }
            default -> {
            }
        }
        // 非战场怪：身边 64 格无人累计 1 分钟自散（防探索区游荡怪越攒越多；管理员召唤实体豁免）
        if (!battleMob && !this.getTags().contains(ADMIN_SPAWN_TAG) && pulse) {
            lonelyTicks = !(getTarget() instanceof ServerPlayer) && EncounterState.nearest(this, 64) == null ? lonelyTicks + 20 : 0;
            if (lonelyTicks >= SixtySecondsBalance.PVE_LONELY_DESPAWN_TICKS) {
                discard();
            }
        }
    }

    /** Fallback target acquisition for the custom PVE mobs and their bosses.
     * Some of them inherit Zombie goals, while others replace the goal set;
     * keeping this server-side path makes both variants reliably hostile. */
    private void acquirePlayerTarget(ServerLevel level) {
        LivingEntity current = getTarget();
        if (current instanceof ServerPlayer player
                && player.isAlive()
                && isValidPrey(player)
                && distanceToSqr(player) <= 64.0 * 64.0) {
            return;
        }
        if (current != null && !(current instanceof ServerPlayer) && current.isAlive()) return;
        var nearest = EncounterState.nearest(this, 40, true);
        if (nearest != null) setTarget(nearest);
        else if (current != null) setTarget(null);
    }

    @Override public void remove(RemovalReason reason) {
        if(level() instanceof ServerLevel l && (reason==RemovalReason.KILLED || reason==RemovalReason.DISCARDED))
            net.exmo.sixty_seconds.logic.OceanEventDirector.removed(l,this);
        super.remove(reason);
    }
    /** 吐酸者：目标在 4~14 格且可视时朝其吐酸（抛物线投射物，命中扣健康+污染）。 */
    private void tickSpit(ServerLevel serverLevel) {
        LivingEntity target = getTarget();
        if (target == null || spitCooldown > 0 || (tickCount + getId()) % 5 != 0) {
            return;
        }
        double distSqr = distanceToSqr(target);
        if (distSqr < 4 * 4 || distSqr > 14 * 14 || !hasLineOfSight(target)) {
            return;
        }
        spitCooldown = SixtySecondsBalance.PVE_SPIT_COOLDOWN_TICKS;
        getLookControl().setLookAt(target, 30.0F, 30.0F);
        SixtySecondsAcidSpitEntity spit = new SixtySecondsAcidSpitEntity(serverLevel, this);
        double dx = target.getX() - getX();
        double dy = target.getY(0.4) - spit.getY();
        double dz = target.getZ() - getZ();
        double horizontal = Math.sqrt(dx * dx + dz * dz);
        spit.shoot(dx, dy + horizontal * 0.12, dz, 1.1F, 4.0F);
        playSound(SoundEvents.LLAMA_SPIT, 1.0F, 0.7F);
        serverLevel.addFreshEntity(spit);
    }

    /**
     * 潜袭者：目标较远（>10 格）或无目标时给自己套隐身（潜行逼近），贴近（≤6 格）立即现形。
     * 隐身用短时效果每 tick 续期，一旦贴近就清掉，让玩家近身才发现。
     */
    private void tickStalker(ServerLevel serverLevel) {
        if (tickCount % 10 != 0) {
            return;
        }
        LivingEntity target = getTarget();
        double distSqr = target == null ? Double.MAX_VALUE : distanceToSqr(target);
        if (distSqr > 6 * 6) {
            addEffect(new MobEffectInstance(net.minecraft.world.effect.MobEffects.INVISIBILITY, 20, 0,
                    false, false, false));
        } else {
            removeEffect(net.minecraft.world.effect.MobEffects.INVISIBILITY);
            if (tickCount % 20 == 0) {
                serverLevel.sendParticles(net.minecraft.core.particles.ParticleTypes.SMOKE,
                        getX(), getY() + 1.0, getZ(), 3, 0.2, 0.4, 0.2, 0.01);
            }
        }
    }

    /** 嚎叫者：定期给光环内的其它 60s 怪加速（不叠自己），并播嚎叫特效。 */
    private void tickHowler(ServerLevel serverLevel) {
        if (tickCount % HOWLER_AURA_INTERVAL != 0) {
            return;
        }
        boolean buffed = false;
        for (SixtySecondsMonsterEntity other : serverLevel.getEntitiesOfClass(SixtySecondsMonsterEntity.class,
                getBoundingBox().inflate(HOWLER_AURA_RADIUS))) {
            if (other == this || !other.isAlive()) {
                continue;
            }
            other.addEffect(new MobEffectInstance(net.minecraft.world.effect.MobEffects.MOVEMENT_SPEED,
                    HOWLER_AURA_INTERVAL + 20, 0, false, false, false));
            buffed = true;
        }
        if (buffed) {
            playSound(ModSounds.ambientOf(getVariant().name().toLowerCase()), 1.2F, 0.6F);
            serverLevel.sendParticles(net.minecraft.core.particles.ParticleTypes.ANGRY_VILLAGER,
                    getX(), getEyeY(), getZ(), 6, 0.6, 0.4, 0.6, 0.02);
        }
    }

    /** 爆裂怪死亡自爆：范围内活着的猎物扣健康 + 击飞（不伤怪，避免连锁引爆混乱）。 */
    private void explodeOnDeath(ServerLevel serverLevel) {
        serverLevel.sendParticles(net.minecraft.core.particles.ParticleTypes.EXPLOSION,
                getX(), getY() + 0.5, getZ(), 8, 1.2, 0.4, 1.2, 0);
        playSound(SoundEvents.GENERIC_EXPLODE.value(), 1.2F, 0.9F);
        for (ServerPlayer player : serverLevel.players()) {
            if (!isValidPrey(player) || distanceToSqr(player) > BLOATER_RADIUS * BLOATER_RADIUS) {
                continue;
            }
            SixtySecondsHealthSystem.applyInjury(player, null,
                    SixtySecondsDifficulty.scaleInjury(this, BLOATER_INJURY));
            net.minecraft.world.phys.Vec3 away = player.position().subtract(position()).normalize();
            player.setDeltaMovement(away.x * 0.8, 0.5, away.z * 0.8);
            player.hurtMarked = true;
        }
    }

    @Override
    public void die(net.minecraft.world.damagesource.DamageSource cause) {
        if (getVariant() == Variant.BLOATER && level() instanceof ServerLevel serverLevel
                && EncounterState.active(serverLevel)) {
            explodeOnDeath(serverLevel);
        }
        super.die(cause);
    }

    /** 可被追击/伤害的玩家：存活生存、未倒地、未变怪。 */
    public static boolean isValidPrey(ServerPlayer player) {
        if (!player.isAlive() || player.isRemoved() || !GameUtils.isPlayerAliveAndSurvival(player)) {
            return false;
        }
        SixtySecondsStatsComponent stats = SixtySecondsStatsComponent.KEY.get(player);
        return !stats.downed && !stats.monster;
    }

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putInt("SreVariant", this.entityData.get(VARIANT));
        tag.putBoolean("SreBattleMob", battleMob);
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        this.entityData.set(VARIANT, tag.getInt("SreVariant"));
        battleMob = tag.getBoolean("SreBattleMob");
    }
}
