package net.exmo.sixty_seconds.entity;

import net.exmo.sixty_seconds.logic.EncounterState;
import net.exmo.sixty_seconds.SixtySecondsBalance;
import net.exmo.sixty_seconds.component.SixtySecondsStatsComponent;
import net.exmo.sixty_seconds.logic.SixtySecondsDifficulty;
import net.exmo.sixty_seconds.logic.SixtySecondsHealthSystem;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.BossEvent;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.exmo.sixty_seconds.SixtySeconds;

/**
 * 海洋巨兽：克拉肯/海蛇/利维坦——带 Boss 血条的深海霸主。
 *
 * <h3>变体一览</h3>
 * <table>
 *   <tr><th>变体</th><th>半径</th><th>生命</th><th>伤害</th><th>技能组</th></tr>
 *   <tr><td>KRAKEN 克拉肯</td><td>~10格</td><td>600</td><td>35</td><td>触手扫击、墨云、漩涡拖拽</td></tr>
 *   <tr><td>SERPENT 海蛇</td><td>~15格</td><td>1200</td><td>50</td><td>水炮远程、毒息、尾部击飞</td></tr>
 *   <tr><td>LEVIATHAN 利维坦</td><td>~20格</td><td>2500</td><td>70</td><td>水流爆破、咆哮、召唤鱼群、终焉漩涡</td></tr>
 * </table>
 */
public class OceanSeaMonsterEntity extends OceanCreatureEntity implements BossActor {

    public enum Variant {
        /** 克拉肯：触手扫击 + 墨云致盲 + 漩涡拖拽 */
        KRAKEN(0, 600.0, 0.16, 35, 10.0F, "ocean_kraken"),
        /** 海蛇：远程水炮 + 毒息 + 尾部击飞 */
        SERPENT(1, 1200.0, 0.14, 50, 15.0F, "ocean_serpent"),
        /** 利维坦：全技能 + 咆哮 + 召唤鱼群 + 终焉漩涡 */
        LEVIATHAN(2, 2500.0, 0.12, 70, 20.0F, "ocean_leviathan"),
        /** 深渊克拉肯（海底 Boss）：复用克拉肯技能组，生命更高、伤害更高（沉在海底深渊） */
        ABYSS_KRAKEN(3, 900.0, 0.16, 45, 11.0F, "ocean_abyss_kraken"),
        /** 海沟巨蛇（海底 Boss）：复用海蛇技能组 */
        TRENCH_SERPENT(4, 1600.0, 0.14, 60, 16.0F, "ocean_trench_serpent"),
        /** 沉没利维坦（海底 Boss）：复用利维坦技能组，沉船深渊的终极霸主 */
        SUNKEN_LEVIATHAN(5, 3000.0, 0.12, 85, 21.0F, "ocean_sunken_leviathan");

        public final int id;
        public final double health;
        public final double speed;
        public final int injury;
        public final float scale;
        public final String textureName;

        Variant(int id, double health, double speed, int injury, float scale, String textureName) {
            this.id = id;
            this.health = health;
            this.speed = speed;
            this.injury = injury;
            this.scale = scale;
            this.textureName = textureName;
        }

        public static Variant byId(int id) {
            for (Variant v : values()) if (v.id == id) return v;
            return KRAKEN;
        }

        public String nameKey() {
            return "entity.sixty_seconds." + textureName;
        }
    }

    private static final BossCombat.Sync CAST = BossCombat.Sync.create(OceanSeaMonsterEntity.class);
    private final BossCombat combat = new BossCombat(this, CAST);
    @Override public BossCombat bossCombat() { return combat; }
    @Override public boolean blocksMovement() { return channel != 0 || combat.busy(); }

    private final ServerBossEvent bossEvent = new ServerBossEvent(
            Component.translatable("entity.sixty_seconds.ocean_sea_monster"),
            BossEvent.BossBarColor.PURPLE, BossEvent.BossBarOverlay.NOTCHED_20);

    // 技能冷却
    private long nextSlamTick = 0;      // 触手扫/尾部击
    private long nextInkTick = 0;       // 墨云/毒息
    private long nextPullTick = 0;      // 漩涡拖拽
    private long nextBoltTick = 0;      // 水炮/远程
    private long nextSummonTick = 0;    // 召唤鱼群（利维坦）
    private long nextRoarTick = 0;      // 咆哮（利维坦）

    // ── 压迫力：狂暴相位 + 深海压迫光环 + 预警式终极技 ──────────────────────────
    /** 血量 ≤ 此比例进入<b>狂暴</b>：冷却缩短、伤害/移速提升、Boss 血条转红。 */
    private static final float ENRAGE_HP_FRAC = 0.40F;
    /** 狂暴时技能冷却倍率 / 伤害倍率 / 移速倍率。 */
    private static final double ENRAGE_CD_MULT = 0.6;
    private static final double ENRAGE_INJURY_MULT = 1.25;
    private static final double ENRAGE_SPEED_MULT = 1.4;
    /** 深海压迫光环半径（按变体）：靠近即受压，不必被锁定。 */
    private static final double AURA_R_KRAKEN = 18.0;
    private static final double AURA_R_SERPENT = 24.0;
    private static final double AURA_R_LEVIATHAN = 32.0;
    private static final int AURA_INTERVAL = 40; // 每 2 秒一次压迫脉冲

    /** 已进入狂暴。 */
    private boolean enraged = false;
    /** 深海压迫光环下次脉冲时间。 */
    private long nextAuraTick = 0;
    /** 终极技共享冷却。 */
    private long nextUltTick = 0;
    /** 提示节流：动作栏压迫提示下次可发时间。 */
    private long nextAuraMsgTick = 0;

    /** 当前引导中的终极技：0=无 1=触手林（克拉肯）2=缠绕绞杀（海蛇）3=终焉漩涡（利维坦）。 */
    private int channel = 0;
    /** 引导结束时间。 */
    private long channelEndTick = 0;
    private long channelStartTick = 0;
    /** 触手林：开场捕获的各玩家落点标记（引导期冒泡预警，结束齐爆）。 */
    private final java.util.List<Vec3> fieldMarks = new java.util.ArrayList<>();
    /** 缠绕绞杀：被缠住的目标。 */
    private java.util.UUID constrictTarget = null;
    /** 缠绕绞杀：已缠绕的秒数（伤害逐秒递增）。 */
    private int constrictSeconds = 0;
    /** 狂暴反击：上次反击时间（防连触）。 */
    private long nextRetaliateTick = 0;
    /** 刷出时所处的游戏日；用于「存活超过上限天数后自动潜回深海」。-1 表示尚未初始化（首个服务端 tick 用当前日数填充）。 */
    private int spawnDay = -1;

    // Boss 等级（与 SixtySecondsBossEntity 一致）
    private static final net.minecraft.network.syncher.EntityDataAccessor<Integer> BOSS_LEVEL =
            net.minecraft.network.syncher.SynchedEntityData.defineId(OceanSeaMonsterEntity.class,
                    net.minecraft.network.syncher.EntityDataSerializers.INT);

    @Override
    protected void defineSynchedData(net.minecraft.network.syncher.SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(BOSS_LEVEL, 1);
        CAST.define(builder);
    }

    public int bossLevel() { return this.entityData.get(BOSS_LEVEL); }
    public void setBossLevel(int lvl) {
        this.entityData.set(BOSS_LEVEL, net.minecraft.util.Mth.clamp(lvl, 1,
                net.exmo.sixty_seconds.SixtySecondsBalance.BOSS_MAX_LEVEL));
    }

    public OceanSeaMonsterEntity(EntityType<? extends OceanCreatureEntity> entityType, Level level) {
        super(entityType, level);
        this.xpReward = 0;
    }

    public void applyVariant(Variant variant) {
        applyVariant(variant, 1);
    }

    public void applyVariant(Variant variant, int level) {
        setBossLevel(level);
        double hp = variant.health + net.exmo.sixty_seconds.SixtySecondsBalance.BOSS_HEALTH_PER_LEVEL * (bossLevel() - 1);
        applyVariant(variant.id, hp, variant.speed, variant.scale, variant.nameKey());
        setPersistenceRequired(); // 海洋 Boss 永不失活，由寿命机制统一回收
        // Boss血条名称（含等级）
        Component name = Component.translatable(variant.nameKey())
                .append(Component.literal(" Lv." + bossLevel()))
                .withStyle(ChatFormatting.DARK_PURPLE);
        setCustomName(name);
        setCustomNameVisible(false);
        bossEvent.setName(name);
        bossEvent.setColor(variant == Variant.LEVIATHAN ? BossEvent.BossBarColor.RED : BossEvent.BossBarColor.PURPLE);
    }

    public Variant getVariant() {
        return Variant.byId(getVariantId());
    }

    /** 客户端局部粒子：仅在渲染该实体的客户端生成（无网络开销），数量受控以保性能。 */
    private void clientParticle(ParticleOptions pt, double x, double y, double z, int n) {
        BossCombat.particles(this, pt, x, y, z, n);
    }

    public ResourceLocation textureLocation() {
        return SixtySeconds.id("textures/entity/" + getVariant().textureName + ".png");
    }

    // 海洋 Boss 永不失活：远离玩家也不消失，改由寿命机制（OCEAN_BOSS_MAX_LIFETIME_DAYS）统一回收。
    @Override
    public boolean requiresCustomPersistence() {
        return true;
    }

    @Override
    public boolean removeWhenFarAway(double distance) {
        return false;
    }

    // ── Boss 血条 ─────────────────────────────────────────────────
    @Override
    public void startSeenByPlayer(ServerPlayer player) {
        super.startSeenByPlayer(player);
        bossEvent.addPlayer(player);
    }

    @Override
    public void stopSeenByPlayer(ServerPlayer player) {
        super.stopSeenByPlayer(player);
        bossEvent.removePlayer(player);
    }

    /** 本次技能应扣的健康值（狂暴时 ×{@link #ENRAGE_INJURY_MULT}，再叠加难度加成）。 */
    private int injuryNow(int base) {
        int value = enraged ? (int) Math.round(base * ENRAGE_INJURY_MULT) : base;
        return SixtySecondsDifficulty.scaleInjury(this, value);
    }

    /** 冷却按狂暴缩短。 */
    private long cd(long baseTicks) {
        return enraged ? (long) (baseTicks * ENRAGE_CD_MULT) : baseTicks;
    }

    private int seafloorGoneTicks = 0;

    private double auraRadius() {
        return switch (getVariant()) {
            case KRAKEN -> AURA_R_KRAKEN;
            case SERPENT -> AURA_R_SERPENT;
            case LEVIATHAN -> AURA_R_LEVIATHAN;
            case ABYSS_KRAKEN -> 9.0;
            case TRENCH_SERPENT -> 10.0;
            case SUNKEN_LEVIATHAN -> 12.0;
        };
    }

    /** 顶级 Boss（更高受伤封顶）：利维坦 + 沉没利维坦。 */
    private boolean isTopBoss() {
        Variant v = getVariant();
        return v == Variant.LEVIATHAN || v == Variant.SUNKEN_LEVIATHAN;
    }

    /** 海底 Boss（仅玩家贴近海底时保留，远离即消失）。 */
    public boolean isSeafloorBoss() {
        Variant v = getVariant();
        return v == Variant.ABYSS_KRAKEN || v == Variant.TRENCH_SERPENT || v == Variant.SUNKEN_LEVIATHAN;
    }

    private boolean anyPlayerNearSeafloor(ServerLevel level) {
        for (var player : level.players()) {
            if (distanceToSqr(player) <= 96 * 96 && isValidOceanPrey(player) && player.isInWater()
                    && net.exmo.sixty_seconds.logic.OceanCreatureSpawner.isNearSeafloor(level, player.blockPosition())) return true;
        }
        return false;
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        // 海怪受伤封顶保护
        float capped = Math.min(amount, isTopBoss() ? 120.0F : 80.0F);
        boolean result = super.hurt(source, capped);
        // 狂暴反击：受到重击（≥封顶一半）时立刻爆发一圈击退（防连触，2s 一次）
        if (result && enraged && capped >= (isTopBoss() ? 60.0F : 40.0F)
                && level() instanceof ServerLevel sl && sl.getGameTime() >= nextRetaliateTick) {
            nextRetaliateTick = sl.getGameTime() + 40;
            enrageRetaliate(sl);
        }
        return result;
    }

    /** 狂暴反击：小范围击退 + 扎刺伤害，惩罚贴脸输出。 */
    private void enrageRetaliate(ServerLevel sl) {
        if (combat.prepare(BossMove.SEA_RETALIATE, getTarget(), () -> enrageRetaliate(sl))) return;
        playSound(SoundEvents.ELDER_GUARDIAN_CURSE, 0.8F, 1.2F);
        double r = 6.0;
        clientParticle(ParticleTypes.BUBBLE_COLUMN_UP, getX(), getY() + 1.0, getZ(), 5);
        for (ServerPlayer player : sl.players()) {
            if (!isValidOceanPrey(player) || distanceToSqr(player) > r * r) continue;
            SixtySecondsHealthSystem.applyInjury(player, null, injuryNow(getVariant().injury / 2));
            Vec3 away = player.position().subtract(position()).normalize();
            player.setDeltaMovement(away.x * 1.0, 0.6, away.z * 1.0);
            player.hurtMarked = true;
        }
    }

    @Override
    public boolean doHurtTarget(Entity target) {
        if (channel != 0 || combat.busy()) return false;
        if (!(level() instanceof ServerLevel) || !(target instanceof ServerPlayer player)
                || player.level() != level() || !isValidOceanPrey(player)) {
            setTarget(null);
            return false;
        }
        player.invulnerableTime = 10;
        playSound(SoundEvents.ELDER_GUARDIAN_HURT, 0.5F, 0.7F);
        SixtySecondsHealthSystem.applyInjury(player, null, injuryNow(getVariant().injury));
        // 海怪攻击附加污染
        SixtySecondsStatsComponent stats = SixtySecondsStatsComponent.KEY.get(player);
        stats.pollution = Math.min(100, stats.pollution + scalePollution(5));
        stats.sync();
        return true;
    }

    /** 本实体造成的污染增量（叠加难度加成）。 */
    private int scalePollution(int amount) {
        return SixtySecondsDifficulty.scalePollutionGain(level(), amount);
    }

    @Override
    public void tick() {
        super.tick();
        if (level().isClientSide()) { combat.tick(); return; }
        if (!(level() instanceof ServerLevel serverLevel) || isRemoved()) return;

        if ((tickCount + getId()) % 20 == 0 && !getTags().contains(SixtySecondsMonsterEntity.ADMIN_SPAWN_TAG)) {
            int today = EncounterState.data(serverLevel).dayNumber;
            if (spawnDay < 0) spawnDay = today;
            if (channel == 0 && (!hasNearbyPrey(serverLevel, 128)
                    || today - spawnDay >= SixtySecondsBalance.OCEAN_BOSS_MAX_LIFETIME_DAYS && !isEngagedByPlayer(serverLevel))) {
                retreatToDeep(serverLevel);
                return;
            }
            if (isSeafloorBoss()) {
                seafloorGoneTicks = anyPlayerNearSeafloor(serverLevel) ? 0 : seafloorGoneTicks + 20;
                if (seafloorGoneTicks >= 600) { retreatToDeep(serverLevel); return; }
            }
        }

        if ((tickCount + getId()) % 5 == 0) bossEvent.setProgress(getHealth() / getMaxHealth());

        long now = serverLevel.getGameTime();

        // ① 狂暴相位（每 tick 便宜地判一次）：血量首次跌破阈值即转狂暴
        if (!enraged && getHealth() <= getMaxHealth() * ENRAGE_HP_FRAC) {
            enterEnrage(serverLevel, now);
        }

        // ② 引导中的终极技独占：期间不放其它技能，持续演出，到点结算
        if (channel != 0) {
            tickChannel(serverLevel, now);
            return;
        }

        if (combat.tick()) return;
        // ③ 深海压迫光环（被动，与是否锁定无关）：靠近就受压
        if (now >= nextAuraTick) {
            nextAuraTick = now + AURA_INTERVAL;
            tickOppressionAura(serverLevel, now);
        }

        LivingEntity target = getTarget();
        if (target == null || (tickCount + getId()) % 5 != 0 || !canAttack(target) || !getSensing().hasLineOfSight(target)) return;

        double distSqr = distanceToSqr(target);

        // ④ 终极技优先（共享长冷却；狂暴时更快回转、命中更痛）
        if (now >= nextUltTick && tryStartUltimate(serverLevel, target, now, distSqr)) {
            return;
        }

        switch (getVariant()) {
            case KRAKEN -> tickKraken(serverLevel, target, now, distSqr);
            case SERPENT -> tickSerpent(serverLevel, target, now, distSqr);
            case LEVIATHAN -> tickLeviathan(serverLevel, target, now, distSqr);
            case ABYSS_KRAKEN -> tickAbyssKraken(serverLevel, target, now, distSqr);
            case TRENCH_SERPENT -> tickTrenchSerpent(serverLevel, target, now, distSqr);
            case SUNKEN_LEVIATHAN -> tickSunkenLeviathan(serverLevel, target, now, distSqr);
        }
    }

    // ═══════════ 狂暴相位 ═══════════

    /** 进入狂暴：血条转红改名、提速、全屏警告冲击波 + 恐惧减益。 */
    private void enterEnrage(ServerLevel sl, long now) {
        enraged = true;
        var speed = getAttribute(Attributes.MOVEMENT_SPEED);
        if (speed != null) {
            speed.setBaseValue(speed.getBaseValue() * ENRAGE_SPEED_MULT);
            this.swimSpeed = speed.getBaseValue(); // 让基类的回水还原用狂暴后的游速
        }
        Component name = Component.translatable(getVariant().nameKey())
                .append(Component.translatable("entity.sixty_seconds.ocean.enrage_suffix"))
                .withStyle(ChatFormatting.DARK_RED);
        setCustomName(name);
        bossEvent.setName(name);
        bossEvent.setColor(BossEvent.BossBarColor.RED);
        bossEvent.setOverlay(BossEvent.BossBarOverlay.NOTCHED_6);

        playSound(SoundEvents.ELDER_GUARDIAN_CURSE, 1.2F, 0.5F);
        clientParticle(ParticleTypes.SONIC_BOOM, getX(), getEyeY(), getZ(), 3);
        double r = auraRadius();
        for (ServerPlayer player : sl.players()) {
            if (!isValidOceanPrey(player) || distanceToSqr(player) > r * r) continue;
            player.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 20 * 4, 1));
            player.addEffect(new MobEffectInstance(MobEffects.DARKNESS, 20 * 5, 0));
            player.displayClientMessage(Component.translatable("message.sixty_seconds.ocean.enrage")
                    .withStyle(ChatFormatting.DARK_RED), true);
        }
    }

    // ═══════════ 深海压迫光环 ═══════════

    /**
     * 被动压迫：光环内的水中玩家周期性承受「深海重压」——减速 + 挖掘疲劳（下潜/挣扎更难），
     * 掉一点理智，周身涌暗流粒子；靠近本身就是煎熬，不必被锁定为目标。
     */
    private void tickOppressionAura(ServerLevel sl, long now) {
        double r = auraRadius();
        int sanLoss = switch (getVariant()) {
            case KRAKEN -> 1;
            case SERPENT -> 1;
            case LEVIATHAN -> 2;
            case ABYSS_KRAKEN -> 2;
            case TRENCH_SERPENT -> 1;
            case SUNKEN_LEVIATHAN -> 3;
        };
        boolean anyHit = false;
        for (ServerPlayer player : sl.players()) {
            if (!isValidOceanPrey(player) || !player.isInWater()
                    || distanceToSqr(player) > r * r) {
                continue;
            }
            anyHit = true;
            player.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN,
                    AURA_INTERVAL + 20, enraged ? 1 : 0, false, false, true));
            player.addEffect(new MobEffectInstance(MobEffects.DIG_SLOWDOWN,
                    AURA_INTERVAL + 20, 1, false, false, true));
            SixtySecondsStatsComponent stats = SixtySecondsStatsComponent.KEY.get(player);
            stats.sanity = Math.max(0, stats.sanity - sanLoss);
            stats.sync();
            // 客户端局部粒子：节流至每 8 tick 在玩家处极少量生成，避免每帧广播降帧
            if (now % 8 == 0) {
                clientParticle(ParticleTypes.CURRENT_DOWN, player.getX(), player.getY() + 0.5,
                        player.getZ(), 1);
            }
            if (now >= nextAuraMsgTick) {
                player.displayClientMessage(Component.translatable("message.sixty_seconds.ocean.aura")
                        .withStyle(ChatFormatting.DARK_AQUA), true);
            }
        }
        if (anyHit && now >= nextAuraMsgTick) {
            nextAuraMsgTick = now + 20 * 6; // 提示 6 秒一次，不刷屏
            playSound(SoundEvents.BUBBLE_COLUMN_WHIRLPOOL_AMBIENT, 0.4F, 0.5F);
        }
    }

    // ═══════════ 克拉肯 ═══════════
    private void tickKraken(ServerLevel sl, LivingEntity target, long now, double distSqr) {
        if (now >= nextSlamTick && distSqr <= 8 * 8) {
            krakenTentacleSmash(sl, now);
        } else if (now >= nextPullTick && distSqr > 4 * 4 && distSqr <= 18 * 18) {
            krakenDrag(sl, now, target);
        } else if (now >= nextInkTick && distSqr <= 14 * 14) {
            krakenInkCloud(sl, now);
        }
    }

    // ═══════════ 海蛇 ═══════════
    private void tickSerpent(ServerLevel sl, LivingEntity target, long now, double distSqr) {
        if (now >= nextBoltTick && distSqr > 6 * 6 && distSqr <= 26 * 26 && hasLineOfSight(target)) {
            serkerWaterJet(sl, now, target);
        } else if (now >= nextInkTick && distSqr <= 10 * 10) {
            serkerVenomBreath(sl, now);
        } else if (now >= nextSlamTick && distSqr <= 10 * 10) {
            serkerTailSweep(sl, now);
        }
    }

    // ═══════════ 利维坦 ═══════════
    private void tickLeviathan(ServerLevel sl, LivingEntity target, long now, double distSqr) {
        if (now >= nextSlamTick && distSqr <= 10 * 10) {
            leviathanTailSweep(sl, now);
        } else if (now >= nextBoltTick && distSqr > 8 * 8 && distSqr <= 30 * 30 && hasLineOfSight(target)) {
            leviathanSpout(sl, now, target);
        } else if (now >= nextRoarTick && distSqr <= 20 * 20) {
            leviathanRoar(sl, now);
        } else if (now >= nextSummonTick) {
            leviathanSummon(sl, now);
        } else if (now >= nextPullTick && distSqr > 4 * 4 && distSqr <= 22 * 22) {
            leviathanMaelstromPull(sl, now, target);
        }
    }

    // ═══════════ 终极技（预警式，引导独占）═══════════

    /**
     * 尝试开一个终极技（每变体一个招牌）：起手即进入引导（{@link #channel}），
     * 引导期演出预警、到点在 {@link #tickChannel} 结算。返回是否开启。
     */
    private boolean tryStartUltimate(ServerLevel sl, LivingEntity target, long now, double distSqr) {
        if (!net.exmo.sixty_seconds.logic.AiWorkBudget.take(sl, net.exmo.sixty_seconds.logic.TickWorkBudget.Work.CAST_START)) return true;
        switch (getVariant()) {
            case KRAKEN -> {
                if (distSqr <= 22 * 22) {
                    startTentacleField(sl, now);
                    return true;
                }
            }
            case SERPENT -> {
                if (distSqr <= 28 * 28 && target instanceof ServerPlayer p && isValidOceanPrey(p)) {
                    startConstrict(sl, now, p);
                    return true;
                }
            }
            case LEVIATHAN -> {
                startMaelstrom(sl, now);
                return true;
            }
            case ABYSS_KRAKEN -> {
                if (distSqr <= 24 * 24) {
                    startAbyssMaw(sl, now);
                    return true;
                }
            }
            case TRENCH_SERPENT -> {
                if (distSqr <= 30 * 30) {
                    startTrenchMaw(sl, now);
                    return true;
                }
            }
            case SUNKEN_LEVIATHAN -> {
                startSunkenMaelstrom(sl, now);
                return true;
            }
        }
        return false;
    }

    /** 引导期每 tick 推进：演出预警 / 持续作用；到点结算收尾。 */
    private void tickChannel(ServerLevel sl, long now) {
        if (!isAlive() || !hasNearbyPrey(sl, 96)) { clearChannel(); combat.cancel(); return; }
        getNavigation().stop();
        getMoveControl().setWantedPosition(getX(), getY(), getZ(), 0);
        setDeltaMovement(getDeltaMovement().scale(.25));

        if (now >= channelEndTick) {
            if (now > channelEndTick + 20) { clearChannel(); combat.cancel(); return; }
            if (!net.exmo.sixty_seconds.logic.AiWorkBudget.take(sl, net.exmo.sixty_seconds.logic.TickWorkBudget.Work.CAST_RELEASE)) return;
            finishChannel(sl);
            return;
        }
        switch (channel) {
            case 1 -> tentacleFieldTelegraph(sl);
            case 2 -> constrictTick(sl, now);
            case 3 -> maelstromTick(sl, now);
            case 4 -> abyssMawTelegraph(sl);
            case 5 -> trenchMawTick(sl, now);
            case 6 -> sunkenMaelstromTick(sl, now);
            default -> { }
        }
    }

    private void finishChannel(ServerLevel sl) {
        switch (channel) {
            case 1 -> tentacleFieldErupt(sl);
            case 2 -> { /* 缠绕自然松开，无额外收尾 */ }
            case 3 -> maelstromDetonate(sl);
            case 4 -> abyssMawErupt(sl);
            case 5 -> { /* 绞杀漩涡自然收尾 */ }
            case 6 -> sunkenMaelstromDetonate(sl);
            default -> { }
        }
        combat.endChannel();
        clearChannel();
    }

    private void clearChannel() {
        channel = 0;
        fieldMarks.clear();
        constrictTarget = null;
        constrictSeconds = 0;
    }

    // ── 克拉肯招牌：触手林（各玩家脚下预警 1.5s 后齐爆）──────────────────
    private void startTentacleField(ServerLevel sl, long now) {
        channel = 1;
        channelStartTick = now;
        channelEndTick = now + 30; // 1.5s 预警
        nextUltTick = now + cd(20 * 24);
        fieldMarks.clear();
        for (ServerPlayer player : sl.players()) {
            if (isValidOceanPrey(player) && distanceToSqr(player) <= 24 * 24) {
                if (fieldMarks.size() < 16) fieldMarks.add(player.position());
                player.displayClientMessage(Component.translatable(
                        "message.sixty_seconds.ocean.tentacle_field").withStyle(ChatFormatting.DARK_PURPLE), true);
            }
        }
        playSound(SoundEvents.ELDER_GUARDIAN_AMBIENT_LAND, 1.0F, 0.6F);
        combat.showChannel(BossMove.SEA_TENTACLE_FIELD, 30, fieldMarks);
    }

    private void tentacleFieldTelegraph(ServerLevel sl) {
        // 每个标记处冒起水柱预警——脚下起水柱就是「快躲开」的信号
        // 预警期周期性低鸣，强化「危险将至」的听觉提示
        if (sl.getGameTime() % 10 == 0) {
            playSound(SoundEvents.ELDER_GUARDIAN_AMBIENT, 0.4F, 1.4F);
        }
    }

    private void tentacleFieldErupt(ServerLevel sl) {
        playSound(SoundEvents.ELDER_GUARDIAN_HURT, 1.2F, 0.4F);
        double hitR = 3.5;
        java.util.Set<java.util.UUID> hit = new java.util.HashSet<>();
        for (Vec3 mark : fieldMarks) {
            clientParticle(ParticleTypes.EXPLOSION, mark.x, mark.y + 0.5, mark.z, 2);
            clientParticle(ParticleTypes.BUBBLE_COLUMN_UP, mark.x, mark.y, mark.z, 6);
            for (ServerPlayer player : sl.players()) {
                if (!isValidOceanPrey(player)) continue;
                if (player.position().distanceToSqr(mark) <= hitR * hitR && hit.add(player.getUUID())) {
                    SixtySecondsHealthSystem.applyInjury(player, null, injuryNow(getVariant().injury + 10));
                    player.setDeltaMovement(player.getDeltaMovement().x, 1.1, player.getDeltaMovement().z);
                    player.hurtMarked = true;
                }
            }
        }
    }

    // ── 海蛇招牌：缠绕绞杀（锁定一人，3s 反复拖拽 + 逐秒加伤）───────────────
    private void startConstrict(ServerLevel sl, long now, ServerPlayer p) {
        channel = 2;
        channelStartTick = now;
        channelEndTick = now + 80; // 3s
        nextUltTick = now + cd(20 * 20);
        constrictTarget = p.getUUID();
        constrictSeconds = 0;
        playSound(SoundEvents.PHANTOM_BITE, 0.9F, 0.6F);
        p.displayClientMessage(Component.translatable("message.sixty_seconds.ocean.constrict")
                .withStyle(ChatFormatting.DARK_GREEN), true);
        combat.showChannel(BossMove.SEA_CONSTRICT, 80, java.util.List.of(p.position()));
    }

    private void constrictTick(ServerLevel sl, long now) {
        ServerPlayer p = constrictTarget == null ? null
                : sl.getServer().getPlayerList().getPlayer(constrictTarget);
        if (p == null || p.serverLevel() != sl || !isValidOceanPrey(p) || distanceToSqr(p) > 28 * 28 || !hasLineOfSight(p)) {
            channelEndTick = now; // 目标没了：立即松开
            return;
        }
        if (now - channelStartTick < 20) return;
        if (now - channelStartTick == 20 && !combat.atLockedAim(p, 3)) { channelEndTick = now; return; }
        if ((now - channelStartTick) % 4 != 0) return;
        // 持续把目标拖向自身（挣不脱），每秒结算一次递增伤害 + 缠绕粒子
        Vec3 toward = position().subtract(p.position()).normalize();
        p.setDeltaMovement(toward.x * 0.35, toward.y * 0.2 + 0.02, toward.z * 0.35);
        p.hurtMarked = true;
        clientParticle(ParticleTypes.ITEM_SLIME, p.getX(), p.getY() + 1.0, p.getZ(), 2);
        if ((now - channelStartTick) % 20 == 0) {
            constrictSeconds++;
            // 逐秒加伤：第 1/2/3 秒 = 基础 ×0.6 / ×0.9 / ×1.3，绞得越久越痛
            double ramp = 0.3 + 0.3 * constrictSeconds;
            SixtySecondsHealthSystem.applyInjury(p, null, injuryNow((int) (getVariant().injury * ramp)));
            SixtySecondsStatsComponent stats = SixtySecondsStatsComponent.KEY.get(p);
            stats.pollution = Math.min(100, stats.pollution + scalePollution(4));
            stats.sync();
            playSound(SoundEvents.PHANTOM_BITE, 0.6F, 0.5F);
        }
    }

    // ── 利维坦招牌：终焉漩涡（4s 引导，卷入全域玩家、逐秒加伤，结束引爆）──────
    private void startMaelstrom(ServerLevel sl, long now) {
        channel = 3;
        channelStartTick = now;
        channelEndTick = now + 80; // 4s
        nextUltTick = now + cd(20 * 30);
        playSound(SoundEvents.ELDER_GUARDIAN_CURSE, 1.4F, 0.4F);
        double r = 30.0;
        for (ServerPlayer player : sl.players()) {
            if (!isValidOceanPrey(player) || distanceToSqr(player) > r * r) continue;
            player.addEffect(new MobEffectInstance(MobEffects.DARKNESS, 20 * 6, 0));
            player.displayClientMessage(Component.translatable("message.sixty_seconds.ocean.maelstrom")
                    .withStyle(ChatFormatting.DARK_RED), true);
        }
        combat.showChannel(BossMove.SEA_MAELSTROM, 80, java.util.List.of());
    }

    private void maelstromTick(ServerLevel sl, long now) {
        long elapsed = now - channelStartTick;
        if (elapsed < 20 || elapsed % 4 != 0) return;

        double r = 30.0;
        if ((now - channelStartTick) % 8 == 0) {
            clientParticle(ParticleTypes.BUBBLE_COLUMN_UP, getX(), getY(), getZ(), 4);
        }
        // 漩涡卷入期周期性轰鸣，配合视觉强化压迫感
        if ((now - channelStartTick) % 16 == 0) {
            playSound(SoundEvents.BUBBLE_COLUMN_WHIRLPOOL_AMBIENT, 0.7F, 0.4F);
        }
        for (ServerPlayer player : sl.players()) {
            if (!isValidOceanPrey(player) || distanceToSqr(player) > r * r) continue;
            // 强力卷向中心（比普通漩涡更凶，几乎挣不脱）
            Vec3 toward = position().subtract(player.position()).normalize();
            player.setDeltaMovement(player.getDeltaMovement().scale(0.6).add(
                    toward.x * 0.35, toward.y * 0.12, toward.z * 0.35));
            player.hurtMarked = true;
            if (elapsed % 20 == 0) {
                SixtySecondsHealthSystem.applyInjury(player, null, injuryNow(getVariant().injury / 2));
            }
        }
    }

    private void maelstromDetonate(ServerLevel sl) {
        playSound(SoundEvents.WARDEN_SONIC_BOOM, 1.4F, 0.7F);
        clientParticle(ParticleTypes.EXPLOSION_EMITTER, getX(), getY() + 1.0, getZ(), 2);
        double r = 14.0;
        for (ServerPlayer player : sl.players()) {
            if (!isValidOceanPrey(player) || distanceToSqr(player) > r * r) continue;
            SixtySecondsHealthSystem.applyInjury(player, null, injuryNow(getVariant().injury + 20));
            Vec3 away = player.position().subtract(position()).normalize();
            player.setDeltaMovement(away.x * 1.6, 1.0, away.z * 1.6);
            player.hurtMarked = true;
            SixtySecondsStatsComponent stats = SixtySecondsStatsComponent.KEY.get(player);
            stats.sanity = Math.max(0, stats.sanity - 8);
            stats.sync();
        }
    }

    // ═══════════ 海底专属 Boss 独立技能组（不复用克拉肯/海蛇/利维坦）═══════════
    private void oceanWarn(ServerLevel sl, double r, String key, ChatFormatting style) {
        for (ServerPlayer player : sl.players()) {
            if (isValidOceanPrey(player) && distanceToSqr(player) <= r * r) {
                player.displayClientMessage(Component.translatable("message.sixty_seconds.ocean." + key).withStyle(style), true);
            }
        }
    }

    // ── 深渊巨怪 ABYSS_KRAKEN ──
    private void tickAbyssKraken(ServerLevel sl, LivingEntity target, long now, double distSqr) {
        if (now >= nextSlamTick && distSqr <= 9 * 9) abyssSlam(sl, now);
        else if (now >= nextPullTick && distSqr > 4 * 4 && distSqr <= 18 * 18) abyssVortex(sl, now);
        else if (now >= nextInkTick && distSqr <= 13 * 13) abyssBlind(sl, now);
    }
    private void abyssSlam(ServerLevel sl, long now) {
        if (combat.prepare(BossMove.SEA_ABYSS_SLAM, getTarget(), () -> abyssSlam(sl, sl.getGameTime()))) return;
        nextSlamTick = now + cd(20 * 9);
        swing(net.minecraft.world.InteractionHand.MAIN_HAND, true);
        double r = 9.0;
        clientParticle(ParticleTypes.BUBBLE_COLUMN_UP, getX(), getY() + 1.0, getZ(), 4);
        playSound(SoundEvents.ELDER_GUARDIAN_HURT, 0.9F, 0.5F);
        for (ServerPlayer player : sl.players()) {
            if (!isValidOceanPrey(player) || player.position().distanceToSqr(combat.origin()) > r * r) continue;
            SixtySecondsHealthSystem.applyInjury(player, null, injuryNow(getVariant().injury));
            Vec3 away = player.position().subtract(position()).normalize();
            player.setDeltaMovement(away.x * 0.7, 0.4, away.z * 0.7);
            player.hurtMarked = true;
            player.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 20 * 3, 2));
            player.addEffect(new MobEffectInstance(MobEffects.DIG_SLOWDOWN, 20 * 3, 1));
        }
        oceanWarn(sl, r, "abyss_slam", ChatFormatting.DARK_PURPLE);
    }
    private void abyssVortex(ServerLevel sl, long now) {
        if (combat.prepare(BossMove.SEA_ABYSS_VORTEX, getTarget(), () -> abyssVortex(sl, sl.getGameTime()))) return;
        nextPullTick = now + cd(20 * 14);
        playSound(SoundEvents.BUBBLE_COLUMN_WHIRLPOOL_INSIDE, 0.6F, 0.8F);
        double r = 16.0;
        clientParticle(ParticleTypes.BUBBLE_COLUMN_UP, getX(), getY(), getZ(), 3);
        for (ServerPlayer player : sl.players()) {
            if (!isValidOceanPrey(player) || player.position().distanceToSqr(combat.origin()) > r * r) continue;
            Vec3 toward = position().subtract(player.position()).normalize();
            player.setDeltaMovement(player.getDeltaMovement().add(toward.x * 0.18, toward.y * 0.1, toward.z * 0.18));
            player.hurtMarked = true;
        }
        oceanWarn(sl, r, "abyss_vortex", ChatFormatting.DARK_PURPLE);
    }
    private void abyssBlind(ServerLevel sl, long now) {
        if (combat.prepare(BossMove.SEA_ABYSS_BLIND, getTarget(), () -> abyssBlind(sl, sl.getGameTime()))) return;
        nextInkTick = now + cd(20 * 18);
        playSound(SoundEvents.SQUID_SQUIRT, 0.7F, 0.6F);
        double r = 12.0;
        clientParticle(ParticleTypes.SMOKE, getX(), getY(), getZ(), 8);
        for (ServerPlayer player : sl.players()) {
            if (!isValidOceanPrey(player) || player.position().distanceToSqr(combat.origin()) > r * r) continue;
            player.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, 20 * 4, 0));
            player.addEffect(new MobEffectInstance(MobEffects.DARKNESS, 20 * 4, 0));
        }
        oceanWarn(sl, r, "abyss_blind", ChatFormatting.DARK_PURPLE);
    }
    private void startAbyssMaw(ServerLevel sl, long now) {
        channel = 4;
        channelStartTick = now;
        channelEndTick = now + 40;
        nextUltTick = now + cd(20 * 26);
        fieldMarks.clear();
        for (ServerPlayer player : sl.players()) {
            if (isValidOceanPrey(player) && distanceToSqr(player) <= 26 * 26) {
                if (fieldMarks.size() < 16) fieldMarks.add(player.position());
                player.displayClientMessage(Component.translatable("message.sixty_seconds.ocean.abyss_maw").withStyle(ChatFormatting.DARK_PURPLE), true);
            }
        }
        playSound(SoundEvents.WARDEN_SONIC_BOOM, 1.0F, 0.7F);
        combat.showChannel(BossMove.SEA_ABYSS_MAW, 40, fieldMarks);
    }
    private void abyssMawTelegraph(ServerLevel sl) {
        if (sl.getGameTime() % 10 == 0) playSound(SoundEvents.ELDER_GUARDIAN_AMBIENT, 0.5F, 1.2F);
    }
    private void abyssMawErupt(ServerLevel sl) {
        playSound(SoundEvents.WARDEN_SONIC_BOOM, 1.6F, 0.6F);
        double hitR = 4.5;
        java.util.Set<java.util.UUID> hit = new java.util.HashSet<>();
        for (Vec3 mark : fieldMarks) {
            clientParticle(ParticleTypes.EXPLOSION, mark.x, mark.y + 0.5, mark.z, 2);
            clientParticle(ParticleTypes.SMOKE, mark.x, mark.y, mark.z, 5);
            for (ServerPlayer player : sl.players()) {
                if (!isValidOceanPrey(player)) continue;
                if (player.position().distanceToSqr(mark) <= hitR * hitR && hit.add(player.getUUID())) {
                    SixtySecondsHealthSystem.applyInjury(player, null, injuryNow(getVariant().injury + 16));
                    Vec3 toward = position().subtract(player.position()).normalize();
                    player.setDeltaMovement(toward.x * 1.0, 0.6, toward.z * 1.0);
                    player.hurtMarked = true;
                    player.addEffect(new MobEffectInstance(MobEffects.DARKNESS, 20 * 5, 0));
                }
            }
        }
    }

    // ── 海沟巨蟒 TRENCH_SERPENT ──
    private void tickTrenchSerpent(ServerLevel sl, LivingEntity target, long now, double distSqr) {
        if (now >= nextSlamTick && distSqr <= 10 * 10) trenchCoil(sl, now);
        else if (now >= nextInkTick && distSqr <= 10 * 10) trenchFume(sl, now);
        else if (now >= nextRoarTick && distSqr <= 22 * 22) trenchRoar(sl, now);
    }
    private void trenchCoil(ServerLevel sl, long now) {
        if (combat.prepare(BossMove.SEA_TRENCH_COIL, getTarget(), () -> trenchCoil(sl, sl.getGameTime()))) return;
        nextSlamTick = now + cd(20 * 10);
        playSound(SoundEvents.PHANTOM_SWOOP, 0.8F, 1.4F);
        double r = 10.0;
        clientParticle(ParticleTypes.ITEM_SLIME, getX(), getY() + 0.5, getZ(), 3);
        for (ServerPlayer player : sl.players()) {
            if (!isValidOceanPrey(player) || player.position().distanceToSqr(combat.origin()) > r * r) continue;
            SixtySecondsHealthSystem.applyInjury(player, null, injuryNow(getVariant().injury - 6));
            Vec3 away = player.position().subtract(position()).normalize();
            player.setDeltaMovement(away.x * 1.0, 0.8, away.z * 1.0);
            player.hurtMarked = true;
            player.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 20 * 3, 1));
        }
        oceanWarn(sl, r, "trench_coil", ChatFormatting.DARK_GREEN);
    }
    private void trenchFume(ServerLevel sl, long now) {
        if (combat.prepare(BossMove.SEA_TRENCH_FUME, getTarget(), () -> trenchFume(sl, sl.getGameTime()))) return;
        nextInkTick = now + cd(20 * 16);
        playSound(SoundEvents.SQUID_SQUIRT, 0.5F, 0.8F);
        double r = 10.0;
        clientParticle(ParticleTypes.SNEEZE, getX(), getY(), getZ(), 6);
        for (ServerPlayer player : sl.players()) {
            if (!isValidOceanPrey(player) || player.position().distanceToSqr(combat.origin()) > r * r) continue;
            player.addEffect(new MobEffectInstance(MobEffects.POISON, 20 * 5, 1));
        }
        oceanWarn(sl, r, "trench_fume", ChatFormatting.DARK_GREEN);
    }
    private void trenchRoar(ServerLevel sl, long now) {
        if (combat.prepare(BossMove.SEA_TRENCH_ROAR, getTarget(), () -> trenchRoar(sl, sl.getGameTime()))) return;
        nextRoarTick = now + cd(20 * 14);
        playSound(SoundEvents.WARDEN_SONIC_BOOM, 1.0F, 0.6F);
        clientParticle(ParticleTypes.SMOKE, getX(), getEyeY(), getZ(), 4);
        double r = 22.0;
        for (ServerPlayer player : sl.players()) {
            if (!isValidOceanPrey(player) || player.position().distanceToSqr(combat.origin()) > r * r) continue;
            player.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 20 * 5, 1));
            player.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 20 * 3, 0));
            clientParticle(ParticleTypes.SMOKE, player.getX(), player.getY() + 1.0, player.getZ(), 2);
            SixtySecondsStatsComponent stats = SixtySecondsStatsComponent.KEY.get(player);
            stats.sanity = Math.max(0, stats.sanity - 6);
            stats.sync();
        }
        oceanWarn(sl, r, "trench_roar", ChatFormatting.DARK_GREEN);
    }
    private void startTrenchMaw(ServerLevel sl, long now) {
        channel = 5;
        channelStartTick = now;
        channelEndTick = now + 70;
        nextUltTick = now + cd(20 * 24);
        double r = 28.0;
        for (ServerPlayer player : sl.players()) {
            if (!isValidOceanPrey(player) || distanceToSqr(player) > r * r) continue;
            player.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 20 * 5, 1));
            player.displayClientMessage(Component.translatable("message.sixty_seconds.ocean.trench_constrict").withStyle(ChatFormatting.DARK_GREEN), true);
        }
        playSound(SoundEvents.PHANTOM_BITE, 1.2F, 0.6F);
        combat.showChannel(BossMove.SEA_TRENCH_MAW, 70, java.util.List.of());
    }
    private void trenchMawTick(ServerLevel sl, long now) {
        long elapsed = now - channelStartTick;
        if (elapsed < 20 || elapsed % 4 != 0) return;

        double r = 28.0;
        if ((now - channelStartTick) % 8 == 0) {
            clientParticle(ParticleTypes.ITEM_SLIME, getX(), getY(), getZ(), 4);
        }
        if ((now - channelStartTick) % 16 == 0) playSound(SoundEvents.BUBBLE_COLUMN_WHIRLPOOL_AMBIENT, 0.7F, 0.4F);
        for (ServerPlayer player : sl.players()) {
            if (!isValidOceanPrey(player) || distanceToSqr(player) > r * r) continue;
            Vec3 toward = position().subtract(player.position()).normalize();
            player.setDeltaMovement(player.getDeltaMovement().scale(0.6).add(toward.x * 0.3, toward.y * 0.1, toward.z * 0.3));
            player.hurtMarked = true;
            if (elapsed % 20 == 0) {
                SixtySecondsHealthSystem.applyInjury(player, null, injuryNow((int) (getVariant().injury * 0.7)));
                SixtySecondsStatsComponent stats = SixtySecondsStatsComponent.KEY.get(player);
                stats.pollution = Math.min(100, stats.pollution + scalePollution(5));
                stats.sync();
            }
        }
    }

    // ── 沉没利维坦 SUNKEN_LEVIATHAN ──
    private void tickSunkenLeviathan(ServerLevel sl, LivingEntity target, long now, double distSqr) {
        if (now >= nextSlamTick && distSqr <= 11 * 11) sunkenSlam(sl, now);
        else if (now >= nextBoltTick && distSqr <= 13 * 13) sunkenBreath(sl, now);
        else if (now >= nextRoarTick && distSqr <= 20 * 20) sunkenRoar(sl, now);
        else if (now >= nextPullTick && distSqr > 4 * 4 && distSqr <= 22 * 22) sunkenPull(sl, now);
    }
    private void sunkenSlam(ServerLevel sl, long now) {
        if (combat.prepare(BossMove.SEA_SUNKEN_SLAM, getTarget(), () -> sunkenSlam(sl, sl.getGameTime()))) return;
        nextSlamTick = now + cd(20 * 9);
        swing(net.minecraft.world.InteractionHand.MAIN_HAND, true);
        double r = 11.0;
        clientParticle(ParticleTypes.BUBBLE_COLUMN_UP, getX(), getY() + 1.0, getZ(), 4);
        playSound(SoundEvents.ELDER_GUARDIAN_HURT, 0.9F, 0.5F);
        for (ServerPlayer player : sl.players()) {
            if (!isValidOceanPrey(player) || player.position().distanceToSqr(combat.origin()) > r * r) continue;
            SixtySecondsHealthSystem.applyInjury(player, null, injuryNow(getVariant().injury));
            Vec3 away = player.position().subtract(position()).normalize();
            player.setDeltaMovement(away.x * 0.8, 0.5, away.z * 0.8);
            player.hurtMarked = true;
            player.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 20 * 3, 2));
        }
        oceanWarn(sl, r, "sunken_slam", ChatFormatting.DARK_RED);
    }
    private void sunkenBreath(ServerLevel sl, long now) {
        if (combat.prepare(BossMove.SEA_SUNKEN_BREATH, getTarget(), () -> sunkenBreath(sl, sl.getGameTime()))) return;
        nextBoltTick = now + cd(20 * 12);
        playSound(SoundEvents.ELDER_GUARDIAN_CURSE, 1.0F, 0.5F);
        double r = 13.0;
        clientParticle(ParticleTypes.REVERSE_PORTAL, getX(), getY(), getZ(), 6);
        for (ServerPlayer player : sl.players()) {
            if (!isValidOceanPrey(player) || player.position().distanceToSqr(combat.origin()) > r * r) continue;
            player.addEffect(new MobEffectInstance(MobEffects.WITHER, 20 * 4, 1));
        }
        oceanWarn(sl, r, "sunken_breath", ChatFormatting.DARK_RED);
    }
    private void sunkenRoar(ServerLevel sl, long now) {
        if (combat.prepare(BossMove.SEA_SUNKEN_ROAR, getTarget(), () -> sunkenRoar(sl, sl.getGameTime()))) return;
        nextRoarTick = now + cd(20 * 13);
        playSound(SoundEvents.ELDER_GUARDIAN_CURSE, 1.4F, 0.4F);
        clientParticle(ParticleTypes.REVERSE_PORTAL, getX(), getEyeY(), getZ(), 4);
        double r = 20.0;
        for (ServerPlayer player : sl.players()) {
            if (!isValidOceanPrey(player) || player.position().distanceToSqr(combat.origin()) > r * r) continue;
            player.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 20 * 5, 1));
            player.addEffect(new MobEffectInstance(MobEffects.DARKNESS, 20 * 4, 0));
            clientParticle(ParticleTypes.REVERSE_PORTAL, player.getX(), player.getY() + 1.0, player.getZ(), 2);
            SixtySecondsStatsComponent stats = SixtySecondsStatsComponent.KEY.get(player);
            stats.sanity = Math.max(0, stats.sanity - 8);
            stats.sync();
        }
        oceanWarn(sl, r, "sunken_roar", ChatFormatting.DARK_RED);
    }
    private void sunkenPull(ServerLevel sl, long now) {
        if (combat.prepare(BossMove.SEA_SUNKEN_PULL, getTarget(), () -> sunkenPull(sl, sl.getGameTime()))) return;
        nextPullTick = now + cd(20 * 14);
        playSound(SoundEvents.BUBBLE_COLUMN_WHIRLPOOL_INSIDE, 0.6F, 0.8F);
        double r = 20.0;
        clientParticle(ParticleTypes.BUBBLE_COLUMN_UP, getX(), getY(), getZ(), 3);
        for (ServerPlayer player : sl.players()) {
            if (!isValidOceanPrey(player) || player.position().distanceToSqr(combat.origin()) > r * r) continue;
            Vec3 toward = position().subtract(player.position()).normalize();
            player.setDeltaMovement(player.getDeltaMovement().add(toward.x * 0.2, toward.y * 0.12, toward.z * 0.2));
            player.hurtMarked = true;
        }
        oceanWarn(sl, r, "sunken_pull", ChatFormatting.DARK_RED);
    }
    private void startSunkenMaelstrom(ServerLevel sl, long now) {
        channel = 6;
        channelStartTick = now;
        channelEndTick = now + 90;
        nextUltTick = now + cd(20 * 32);
        double r = 32.0;
        for (ServerPlayer player : sl.players()) {
            if (!isValidOceanPrey(player) || distanceToSqr(player) > r * r) continue;
            player.addEffect(new MobEffectInstance(MobEffects.DARKNESS, 20 * 6, 0));
            player.displayClientMessage(Component.translatable("message.sixty_seconds.ocean.sunken_maelstrom").withStyle(ChatFormatting.DARK_RED), true);
        }
        playSound(SoundEvents.ELDER_GUARDIAN_CURSE, 1.6F, 0.4F);
        combat.showChannel(BossMove.SEA_SUNKEN_MAELSTROM, 90, java.util.List.of());
    }
    private void sunkenMaelstromTick(ServerLevel sl, long now) {
        long elapsed = now - channelStartTick;
        if (elapsed < 20 || elapsed % 4 != 0) return;

        double r = 32.0;
        if ((now - channelStartTick) % 8 == 0) {
            clientParticle(ParticleTypes.BUBBLE_COLUMN_UP, getX(), getY(), getZ(), 4);
        }
        if ((now - channelStartTick) % 16 == 0) playSound(SoundEvents.BUBBLE_COLUMN_WHIRLPOOL_AMBIENT, 0.8F, 0.4F);
        for (ServerPlayer player : sl.players()) {
            if (!isValidOceanPrey(player) || distanceToSqr(player) > r * r) continue;
            Vec3 toward = position().subtract(player.position()).normalize();
            player.setDeltaMovement(player.getDeltaMovement().scale(0.6).add(toward.x * 0.4, toward.y * 0.14, toward.z * 0.4));
            player.hurtMarked = true;
            if (elapsed % 20 == 0) SixtySecondsHealthSystem.applyInjury(player, null, injuryNow(getVariant().injury / 2));
        }
    }
    private void sunkenMaelstromDetonate(ServerLevel sl) {
        playSound(SoundEvents.WARDEN_SONIC_BOOM, 1.6F, 0.7F);
        clientParticle(ParticleTypes.EXPLOSION_EMITTER, getX(), getY() + 1.0, getZ(), 2);
        double r = 16.0;
        for (ServerPlayer player : sl.players()) {
            if (!isValidOceanPrey(player) || distanceToSqr(player) > r * r) continue;
            SixtySecondsHealthSystem.applyInjury(player, null, injuryNow(getVariant().injury + 24));
            Vec3 away = player.position().subtract(position()).normalize();
            player.setDeltaMovement(away.x * 1.7, 1.1, away.z * 1.7);
            player.hurtMarked = true;
            SixtySecondsStatsComponent stats = SixtySecondsStatsComponent.KEY.get(player);
            stats.sanity = Math.max(0, stats.sanity - 10);
            stats.sync();
        }
    }

    // ── 克拉肯：触手拍击（仅克拉肯）──────────────────────────────
    private void krakenTentacleSmash(ServerLevel sl, long now) {
        if (combat.prepare(BossMove.SEA_KRAKEN_TENTACLE_SMASH, getTarget(), () -> krakenTentacleSmash(sl, sl.getGameTime()))) return;
        nextSlamTick = now + cd(20 * 9);
        swing(net.minecraft.world.InteractionHand.MAIN_HAND, true);
        double r = 7.0;
        clientParticle(ParticleTypes.BUBBLE_COLUMN_UP, getX(), getY() + 1.0, getZ(), 4);
        playSound(SoundEvents.ELDER_GUARDIAN_HURT, 0.7F, 0.5F);
        for (ServerPlayer player : sl.players()) {
            if (!isValidOceanPrey(player) || player.position().distanceToSqr(combat.origin()) > r * r) continue;
            SixtySecondsHealthSystem.applyInjury(player, null, injuryNow(getVariant().injury));
            Vec3 away = player.position().subtract(position()).normalize();
            player.setDeltaMovement(away.x * 0.7, 0.4, away.z * 0.7);
            player.hurtMarked = true;
        }
    }

    // ── 克拉肯：触手拽拉（仅克拉肯）──────────────────────────────
    private void krakenDrag(ServerLevel sl, long now, LivingEntity target) {
        if (combat.prepare(BossMove.SEA_KRAKEN_DRAG, target, () -> krakenDrag(sl, sl.getGameTime(), target))) return;
        nextPullTick = now + cd(20 * 14);
        playSound(SoundEvents.BUBBLE_COLUMN_WHIRLPOOL_INSIDE, 0.5F, 0.8F);
        double r = 14.0;
        for (ServerPlayer player : sl.players()) {
            if (!isValidOceanPrey(player) || player.position().distanceToSqr(combat.origin()) > r * r) continue;
            Vec3 toward = position().subtract(player.position()).normalize();
            player.setDeltaMovement(player.getDeltaMovement().add(
                    toward.x * 0.15, toward.y * 0.08, toward.z * 0.15));
            player.hurtMarked = true;
        }
        clientParticle(ParticleTypes.BUBBLE_COLUMN_UP, getX(), getY(), getZ(), 2);
    }

    // ── 海蛇：水炮（仅海蛇）──────────────────────────────────────
    private void serkerWaterJet(ServerLevel sl, long now, LivingEntity target) {
        if (combat.prepare(BossMove.SEA_SERKER_WATER_JET, target, () -> serkerWaterJet(sl, sl.getGameTime(), target))) return;
        nextBoltTick = now + cd(20 * 7);
        playSound(SoundEvents.DOLPHIN_SPLASH, 0.5F, 1.6F);
        getLookControl().setLookAt(target, 30.0F, 30.0F);
        SixtySecondsAcidSpitEntity bolt = new SixtySecondsAcidSpitEntity(sl, this);
        double dx = combat.aim().x - getX();
        double dy = combat.aim().y + target.getBbHeight() * .4 - bolt.getY();
        double dz = combat.aim().z - getZ();
        double horizontal = Math.sqrt(dx * dx + dz * dz);
        bolt.shoot(dx, dy + horizontal * 0.1, dz, 2.0F, 3.0F);
        bolt.setNoGravity(false);
        combat.launch(bolt);
        clientParticle(ParticleTypes.BUBBLE, getX(), getEyeY(), getZ(), 2);
    }

    // ── 海蛇：尾部横扫（仅海蛇）──────────────────────────────────
    private void serkerTailSweep(ServerLevel sl, long now) {
        if (combat.prepare(BossMove.SEA_SERKER_TAIL_SWEEP, getTarget(), () -> serkerTailSweep(sl, sl.getGameTime()))) return;
        nextSlamTick = now + cd(20 * 11);
        playSound(SoundEvents.PHANTOM_SWOOP, 0.6F, 1.4F);
        double r = 10.0;
        clientParticle(ParticleTypes.SPLASH, getX(), getY() + 0.5, getZ(), 3);
        for (ServerPlayer player : sl.players()) {
            if (!isValidOceanPrey(player) || player.position().distanceToSqr(combat.origin()) > r * r) continue;
            SixtySecondsHealthSystem.applyInjury(player, null, injuryNow(getVariant().injury - 10));
            Vec3 away = player.position().subtract(position()).normalize();
            player.setDeltaMovement(away.x * 1.2, 0.9, away.z * 1.2);
            player.hurtMarked = true;
        }
    }

    // ── 海蛇：毒息（仅海蛇）──────────────────────────────────────
    private void serkerVenomBreath(ServerLevel sl, long now) {
        if (combat.prepare(BossMove.SEA_SERKER_VENOM_BREATH, getTarget(), () -> serkerVenomBreath(sl, sl.getGameTime()))) return;
        nextInkTick = now + cd(20 * 16);
        playSound(SoundEvents.BUBBLE_COLUMN_UPWARDS_AMBIENT, 0.3F, 0.5F);
        double r = 11.0;
        clientParticle(ParticleTypes.ITEM_SLIME, getX(), getY() + 1.0, getZ(), 8);
        for (ServerPlayer player : sl.players()) {
            if (!isValidOceanPrey(player) || player.position().distanceToSqr(combat.origin()) > r * r) continue;
            int injury = injuryNow(getVariant().injury - 15);
            SixtySecondsHealthSystem.applyInjury(player, null, Math.max(10, injury));
            SixtySecondsStatsComponent stats = SixtySecondsStatsComponent.KEY.get(player);
            stats.pollution = Math.min(100, stats.pollution + scalePollution(8));
            stats.sync();
            player.addEffect(new MobEffectInstance(MobEffects.POISON, 20 * 5, 1));
        }
    }

    // ── 克拉肯：墨云（仅克拉肯）──────────────────────────────────
    private void krakenInkCloud(ServerLevel sl, long now) {
        if (combat.prepare(BossMove.SEA_KRAKEN_INK_CLOUD, getTarget(), () -> krakenInkCloud(sl, sl.getGameTime()))) return;
        nextInkTick = now + cd(20 * 20);
        playSound(SoundEvents.SQUID_SQUIRT, 0.6F, 0.6F);
        double r = 8.0;
        clientParticle(ParticleTypes.SQUID_INK, getX(), getY() + 1.5, getZ(), 10);
        for (ServerPlayer player : sl.players()) {
            if (!isValidOceanPrey(player) || player.position().distanceToSqr(combat.origin()) > r * r) continue;
            player.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, 20 * 4, 0));
            player.addEffect(new MobEffectInstance(MobEffects.DARKNESS, 20 * 3, 0));
        }
    }

    // ── 利维坦：巨尾横扫（仅利维坦）──────────────────────────────
    private void leviathanTailSweep(ServerLevel sl, long now) {
        if (combat.prepare(BossMove.SEA_LEVIATHAN_TAIL_SWEEP, getTarget(), () -> leviathanTailSweep(sl, sl.getGameTime()))) return;
        nextSlamTick = now + cd(20 * 9);
        swing(net.minecraft.world.InteractionHand.MAIN_HAND, true);
        double r = 10.0;
        clientParticle(ParticleTypes.BUBBLE_COLUMN_UP, getX(), getY() + 1.0, getZ(), 5);
        playSound(SoundEvents.ELDER_GUARDIAN_HURT, 0.9F, 0.4F);
        for (ServerPlayer player : sl.players()) {
            if (!isValidOceanPrey(player) || player.position().distanceToSqr(combat.origin()) > r * r) continue;
            SixtySecondsHealthSystem.applyInjury(player, null, injuryNow(getVariant().injury));
            Vec3 away = player.position().subtract(position()).normalize();
            player.setDeltaMovement(away.x * 0.9, 0.7, away.z * 0.9);
            player.hurtMarked = true;
        }
    }

    // ── 利维坦：深渊漩涡牵引（仅利维坦）──────────────────────────
    private void leviathanMaelstromPull(ServerLevel sl, long now, LivingEntity target) {
        if (combat.prepare(BossMove.SEA_LEVIATHAN_MAELSTROM_PULL, target, () -> leviathanMaelstromPull(sl, sl.getGameTime(), target))) return;
        nextPullTick = now + cd(20 * 14);
        playSound(SoundEvents.BUBBLE_COLUMN_WHIRLPOOL_INSIDE, 0.5F, 0.8F);
        double r = 20.0;
        for (ServerPlayer player : sl.players()) {
            if (!isValidOceanPrey(player) || player.position().distanceToSqr(combat.origin()) > r * r) continue;
            Vec3 toward = position().subtract(player.position()).normalize();
            player.setDeltaMovement(player.getDeltaMovement().add(
                    toward.x * 0.18, toward.y * 0.1, toward.z * 0.18));
            player.hurtMarked = true;
        }
        clientParticle(ParticleTypes.BUBBLE_COLUMN_UP, getX(), getY(), getZ(), 3);
    }

    // ── 利维坦：喉部水炮（仅利维坦远程）──────────────────────────
    private void leviathanSpout(ServerLevel sl, long now, LivingEntity target) {
        if (combat.prepare(BossMove.SEA_LEVIATHAN_SPOUT, target, () -> leviathanSpout(sl, sl.getGameTime(), target))) return;
        nextBoltTick = now + cd(20 * 4);
        playSound(SoundEvents.DOLPHIN_SPLASH, 0.6F, 1.4F);
        getLookControl().setLookAt(target, 30.0F, 30.0F);
        SixtySecondsAcidSpitEntity bolt = new SixtySecondsAcidSpitEntity(sl, this);
        double dx = combat.aim().x - getX();
        double dy = combat.aim().y + target.getBbHeight() * .4 - bolt.getY();
        double dz = combat.aim().z - getZ();
        double horizontal = Math.sqrt(dx * dx + dz * dz);
        bolt.shoot(dx, dy + horizontal * 0.1, dz, 2.2F, 2.0F);
        bolt.setNoGravity(false);
        combat.launch(bolt);
        clientParticle(ParticleTypes.BUBBLE, getX(), getEyeY(), getZ(), 2);
    }

    // ── 利维坦咆哮 ────────────────────────────────────────────────
    private void leviathanRoar(ServerLevel sl, long now) {
        if (combat.prepare(BossMove.SEA_LEVIATHAN_ROAR, getTarget(), () -> leviathanRoar(sl, sl.getGameTime()))) return;
        nextRoarTick = now + cd(20 * 22);
        playSound(SoundEvents.ELDER_GUARDIAN_AMBIENT, 1.0F, 0.6F);
        double r = 22.0;
        clientParticle(ParticleTypes.SONIC_BOOM, getX(), getEyeY(), getZ(), 2);
        for (ServerPlayer player : sl.players()) {
            if (!isValidOceanPrey(player) || player.position().distanceToSqr(combat.origin()) > r * r) continue;
            player.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 20 * 6, 2));
            player.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 20 * 5, 1));
            player.addEffect(new MobEffectInstance(MobEffects.DARKNESS, 20 * 6, 0));
            SixtySecondsStatsComponent stats = SixtySecondsStatsComponent.KEY.get(player);
            stats.sanity = Math.max(0, stats.sanity - 10);
            stats.sync();
            player.displayClientMessage(Component
                    .translatable("message.sixty_seconds.ocean.leviathan_roar")
                    .withStyle(ChatFormatting.DARK_RED), true);
        }
    }

    // ── 召唤小弟（利维坦）─────────────────────────────────────────
    private void leviathanSummon(ServerLevel sl, long now) {
        if (combat.prepare(BossMove.SEA_LEVIATHAN_SUMMON, getTarget(), () -> leviathanSummon(sl, sl.getGameTime()))) return;
        nextSummonTick = now + cd(20 * 30);
        playSound(SoundEvents.PUFFER_FISH_BLOW_OUT, 0.5F, 0.4F);
        net.exmo.sixty_seconds.logic.OceanPopulation.summon(sl, this, true);
    }

    // ── 死亡 ────────────────────────────────────────────────────
    @Override
    public void die(DamageSource cause) {
        super.die(cause);
        if (level() instanceof ServerLevel sl) {
            // 全服播报
            Component msg = Component.translatable("message.sixty_seconds.ocean.monster_killed",
                            getCustomName() != null ? getCustomName() : Component.literal("???"))
                    .withStyle(ChatFormatting.GOLD);
            sl.getServer().getPlayerList().broadcastSystemMessage(msg, false);
            // 粒子爆发
            clientParticle(ParticleTypes.EXPLOSION, getX(), getY() + 2, getZ(), 3);
            // 死亡轰鸣
            playSound(SoundEvents.WARDEN_SONIC_BOOM, 1.4F, 0.6F);
            // 掉落战利品
            dropLoot(sl);
        }
        bossEvent.removeAllPlayers();
    }

    /** 海怪死亡掉落丰富战利品（按变体递增）。 */
    private void dropLoot(ServerLevel sl) {
        Variant v = getVariant();
        int scrapBase = switch (v) {
            case KRAKEN -> 15;
            case SERPENT -> 25;
            case LEVIATHAN -> 40;
            case ABYSS_KRAKEN -> 22;
            case TRENCH_SERPENT -> 32;
            case SUNKEN_LEVIATHAN -> 50;
        };
        int extraRolls = switch (v) {
            case KRAKEN -> 10;
            case SERPENT -> 18;
            case LEVIATHAN -> 28;
            case ABYSS_KRAKEN -> 14;
            case TRENCH_SERPENT -> 22;
            case SUNKEN_LEVIATHAN -> 36;
        };
        // 废料
        spawnAtLocation(new net.minecraft.world.item.ItemStack(
                net.exmo.sixty_seconds.registry.ModItems.SIXTY_SECONDS_SCRAP,
                scrapBase + sl.random.nextInt(scrapBase / 2)));
        // 硬币
        spawnAtLocation(new net.minecraft.world.item.ItemStack(
                net.exmo.sixty_seconds.registry.ModItems.SIXTY_SECONDS_COIN,
                5 + sl.random.nextInt(11)));
        // 随机稀有物资（按 rolls 掷骰）
        for (int i = 0; i < extraRolls; i++) {
            float r = sl.random.nextFloat();
            if (r < 0.15F) {
                spawnAtLocation(new net.minecraft.world.item.ItemStack(
                        net.exmo.sixty_seconds.registry.ModItems.SIXTY_SECONDS_WATER_SMALL, 1));
            } else if (r < 0.30F) {
                spawnAtLocation(new net.minecraft.world.item.ItemStack(
                        net.exmo.sixty_seconds.registry.ModItems.SIXTY_SECONDS_CANNED_FOOD, 1));
            } else if (r < 0.45F) {
                spawnAtLocation(new net.minecraft.world.item.ItemStack(
                        net.exmo.sixty_seconds.registry.ModItems.SIXTY_SECONDS_BANDAGE, 1));
            } else {
                spawnAtLocation(new net.minecraft.world.item.ItemStack(
                        net.exmo.sixty_seconds.registry.ModItems.SIXTY_SECONDS_SCRAP,
                        1 + sl.random.nextInt(3)));
            }
        }
        // 生触手肉：击杀海洋 Boss 固定掉落 4 个
        spawnAtLocation(new net.minecraft.world.item.ItemStack(
                net.exmo.sixty_seconds.registry.ModItems.SIXTY_SECONDS_RAW_TENTACLE_MEAT, 4));
    }

    /** 是否有可被捕食的玩家在交战半径内（激战中则暂缓退场，避免把正在打的 Boss 抽走）。 */
    private boolean isEngagedByPlayer(ServerLevel sl) {
        double r2 = SixtySecondsBalance.OCEAN_BOSS_ENGAGE_RADIUS * SixtySecondsBalance.OCEAN_BOSS_ENGAGE_RADIUS;
        for (ServerPlayer p : sl.players()) {
            if (isValidOceanPrey(p) && distanceToSqr(p) <= r2) return true;
        }
        return false;
    }

    private boolean hasNearbyPrey(ServerLevel sl, double radius) {
        double radiusSqr = radius * radius;
        for (ServerPlayer player : sl.players()) {
            if (isValidOceanPrey(player) && distanceToSqr(player) <= radiusSqr) {
                return true;
            }
        }
        return false;
    }

    /** 寿命到期且无人在交战：潜回深海，全服播报并清理 Boss 血条与鲨鱼群。 */
    private void retreatToDeep(ServerLevel sl) {
        Component msg = Component.translatable("message.sixty_seconds.ocean.monster_retreat",
                        getCustomName() != null ? getCustomName() : Component.literal("???"))
                .withStyle(ChatFormatting.AQUA);
        sl.getServer().getPlayerList().broadcastSystemMessage(msg, false);
        clientParticle(ParticleTypes.BUBBLE_COLUMN_UP, getX(), getY(), getZ(), 10);
        playSound(SoundEvents.BUBBLE_COLUMN_WHIRLPOOL_AMBIENT, 1.0F, 0.5F);
        bossEvent.removeAllPlayers();
        discard();
    }

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putInt("OceanBossLevel", bossLevel());
        tag.putBoolean("OceanEnraged", enraged);
        if (spawnDay >= 0) tag.putInt("OceanSpawnDay", spawnDay);
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        setBossLevel(tag.contains("OceanBossLevel") ? tag.getInt("OceanBossLevel") : 1);
        bossEvent.setName(getCustomName() != null ? getCustomName()
                : Component.translatable(getVariant().nameKey()).append(Component.literal(" Lv." + bossLevel())));
        if (tag.contains("OceanSpawnDay")) spawnDay = tag.getInt("OceanSpawnDay");
        // 重载后若还在狂暴血线以内，恢复狂暴血条外观（属性倍率已随存档的 base 值走，不重复叠加）
        if (tag.getBoolean("OceanEnraged")) {
            enraged = true;
            Component name = Component.translatable(getVariant().nameKey())
                    .append(Component.translatable("entity.sixty_seconds.ocean.enrage_suffix"))
                    .withStyle(ChatFormatting.DARK_RED);
            setCustomName(name);
            bossEvent.setName(name);
            bossEvent.setColor(BossEvent.BossBarColor.RED);
            bossEvent.setOverlay(BossEvent.BossBarOverlay.NOTCHED_6);
        }
    }
}
