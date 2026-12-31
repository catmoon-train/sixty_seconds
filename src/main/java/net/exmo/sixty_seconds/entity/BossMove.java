package net.exmo.sixty_seconds.entity;

/** 招式表现族与前摇。前摇不随血量缩短，给玩家保留稳定的闪避窗口。 */
public enum BossMove {
    RAVAGER_QUAKE(Kind.SLAM, 5.5F),
    RAVAGER_ROAR(Kind.ROAR, 12F),
    RAVAGER_VOLLEY(Kind.VOLLEY),
    RAVAGER_CALL(Kind.SUMMON),
    RAVAGER_CHARGE(Kind.CHARGE),
    COLOSSUS_SMASH(Kind.SLAM, 6.5F),
    COLOSSUS_BULWARK(Kind.GUARD, 4F),
    COLOSSUS_QUAKE(Kind.LINE, 16F),
    COLOSSUS_CHARGE(Kind.CHARGE),
    COLOSSUS_STUN_ROAR(Kind.ROAR, 10F),
    NECRO_DRAIN(Kind.DRAIN, 2.5F, Shape.TARGET_CIRCLE),
    NECRO_SPEAR(Kind.VOLLEY),
    NECRO_RAISE(Kind.SUMMON),
    NECRO_ROAR(Kind.ROAR, 12F),
    NECRO_LEGION(Kind.SUMMON),
    PLAGUE_BREATH(Kind.BREATH, 7F),
    PLAGUE_BOLT(Kind.VOLLEY),
    PLAGUE_ROAR(Kind.ROAR, 14F),
    PLAGUE_NOVA(Kind.NOVA),
    PLAGUE_SWARM(Kind.SUMMON),
    SPECTER_BLINK(Kind.BLINK),
    SPECTER_FLURRY(Kind.SLAM, 4F),
    SPECTER_VANISH(Kind.GUARD),
    SPECTER_MARK(Kind.MARK),
    SPECTER_ROAR(Kind.ROAR, 10F),
    INFERNO_SLAM(Kind.SLAM, 6F),
    INFERNO_CHARGE(Kind.CHARGE),
    INFERNO_METEOR(Kind.VOLLEY),
    INFERNO_ERUPT(Kind.SUMMON),
    INFERNO_ROAR(Kind.ROAR, 12F),
    FROST_LANCE(Kind.VOLLEY),
    FROST_BREATH(Kind.BREATH, 7F),
    FROST_ROAR(Kind.ROAR, 14F),
    FROST_NOVA(Kind.NOVA),
    FROST_SHARD_STORM(Kind.VOLLEY),
    SWARM_SUMMON(Kind.SUMMON),
    SWARM_ACID(Kind.VOLLEY),
    SWARM_NOVA(Kind.NOVA),
    SWARM_CRUSH(Kind.SLAM, 5.5F),
    SWARM_ROAR(Kind.ROAR, 12F),
    STORM_CHARGE(Kind.CHARGE),
    STORM_BLINK(Kind.BLINK),
    STORM_BARRAGE(Kind.VOLLEY),
    STORM_ROAR(Kind.ROAR, 12F),
    STORM_QUAKE(Kind.SLAM, 5F),
    VOID_DRAIN(Kind.DRAIN, 2.5F, Shape.TARGET_CIRCLE),
    VOID_BLINK(Kind.BLINK),
    VOID_NOVA(Kind.NOVA),
    VOID_ROAR(Kind.ROAR, 12F),
    VOID_CRUSH(Kind.SLAM, 6F),
    TITAN_WHALE_0(Kind.SLAM, 7F, Shape.CIRCLE),
    TITAN_WHALE_1(Kind.LINE, 21F, Shape.LINE),
    TITAN_WHALE_2(Kind.CHARGE, 18F, Shape.LINE),
    TITAN_EEL_0(Kind.ROAR, 14F, Shape.CIRCLE),
    TITAN_EEL_1(Kind.NOVA, 12F, Shape.CIRCLE),
    TITAN_EEL_2(Kind.CHARGE, 18F, Shape.LINE),
    TITAN_BARNACLE_0(Kind.SLAM, 6F, Shape.CIRCLE),
    TITAN_BARNACLE_1(Kind.SUMMON, 7F, Shape.CIRCLE),
    TITAN_BARNACLE_2(Kind.FIELD, 8F, Shape.TARGET_CIRCLE),
    TITAN_ANGLER_0(Kind.DRAIN, 16F, Shape.CIRCLE),
    TITAN_ANGLER_1(Kind.SLAM, 4F, Shape.CIRCLE),
    TITAN_ANGLER_2(Kind.LINE, 20F, Shape.LINE),
    TITAN_CRAB_0(Kind.SLAM, 5F, Shape.CIRCLE),
    TITAN_CRAB_1(Kind.CHARGE, 18F, Shape.LINE),
    TITAN_CRAB_2(Kind.SLAM, 8F, Shape.CIRCLE),
    TITAN_MEDUSA_0(Kind.VOLLEY, 14F, Shape.CIRCLE),
    TITAN_MEDUSA_1(Kind.ROAR, 16F, Shape.CIRCLE),
    TITAN_MEDUSA_2(Kind.ROAR, 18F, Shape.CIRCLE),
    TITAN_MAW_0(Kind.DRAIN, 4F, Shape.CIRCLE),
    TITAN_MAW_1(Kind.DRAIN, 18F, Shape.CIRCLE),
    TITAN_MAW_2(Kind.LINE, 18F, Shape.LINE),
    TITAN_CORAL_0(Kind.FIELD, 8F, Shape.TARGET_CIRCLE),
    TITAN_CORAL_1(Kind.ROAR, 18F, Shape.CIRCLE),
    TITAN_CORAL_2(Kind.NOVA, 10F, Shape.CIRCLE),
    TITAN_WRAITH_0(Kind.ROAR, 18F, Shape.CIRCLE),
    TITAN_WRAITH_1(Kind.SUMMON, 7F, Shape.CIRCLE),
    TITAN_WRAITH_2(Kind.DRAIN, 16F, Shape.CIRCLE),
    TITAN_TRIDENT_0(Kind.LINE, 18F, Shape.LINE),
    TITAN_TRIDENT_1(Kind.VOLLEY, 28F, Shape.LINE),
    TITAN_TRIDENT_2(Kind.SLAM, 10F, Shape.CIRCLE),
    SEA_ABYSS_SLAM(Kind.SLAM, 9.0F, Shape.CIRCLE),
    SEA_ABYSS_VORTEX(Kind.NOVA, 16.0F, Shape.CIRCLE),
    SEA_ABYSS_BLIND(Kind.ROAR, 12.0F, Shape.CIRCLE),
    SEA_TRENCH_COIL(Kind.SLAM, 10.0F, Shape.CIRCLE),
    SEA_TRENCH_FUME(Kind.BREATH, 10.0F, Shape.CIRCLE),
    SEA_TRENCH_ROAR(Kind.ROAR, 22.0F, Shape.CIRCLE),
    SEA_SUNKEN_SLAM(Kind.SLAM, 11.0F, Shape.CIRCLE),
    SEA_SUNKEN_BREATH(Kind.BREATH, 13.0F, Shape.CIRCLE),
    SEA_SUNKEN_ROAR(Kind.ROAR, 20.0F, Shape.CIRCLE),
    SEA_SUNKEN_PULL(Kind.DRAIN, 20.0F, Shape.CIRCLE),
    SEA_KRAKEN_TENTACLE_SMASH(Kind.SLAM, 7.0F, Shape.CIRCLE),
    SEA_KRAKEN_DRAG(Kind.DRAIN, 14.0F, Shape.CIRCLE),
    SEA_SERKER_WATER_JET(Kind.LINE),
    SEA_SERKER_TAIL_SWEEP(Kind.SLAM, 10.0F, Shape.CIRCLE),
    SEA_SERKER_VENOM_BREATH(Kind.BREATH, 11.0F, Shape.CIRCLE),
    SEA_KRAKEN_INK_CLOUD(Kind.ROAR, 8.0F, Shape.CIRCLE),
    SEA_LEVIATHAN_TAIL_SWEEP(Kind.SLAM, 10.0F, Shape.CIRCLE),
    SEA_LEVIATHAN_MAELSTROM_PULL(Kind.DRAIN, 20.0F, Shape.CIRCLE),
    SEA_LEVIATHAN_SPOUT(Kind.LINE),
    SEA_LEVIATHAN_ROAR(Kind.ROAR, 22.0F, Shape.CIRCLE),
    SEA_LEVIATHAN_SUMMON(Kind.SUMMON),
    SEA_TENTACLE_FIELD(Kind.FIELD, 3.5F),
    SEA_CONSTRICT(Kind.FIELD, 3F),
    SEA_MAELSTROM(Kind.NOVA, 30F),
    SEA_ABYSS_MAW(Kind.FIELD, 4.5F),
    SEA_TRENCH_MAW(Kind.NOVA, 28F),
    SEA_SUNKEN_MAELSTROM(Kind.NOVA, 32F),
    SEA_RETALIATE(Kind.SLAM, 6F);

    public enum Kind {
        SLAM(28, 18, 7), ROAR(32, 16, 14), CHARGE(30, 22, 20),
        VOLLEY(24, 16, 28), SUMMON(40, 24, 7), GUARD(24, 18, 5),
        BREATH(32, 20, 12), BLINK(32, 24, 3), DRAIN(28, 20, 10),
        NOVA(48, 28, 16), MARK(40, 24, 3), LINE(32, 20, 20), FIELD(40, 24, 8);
        public final int windup, recovery;
        public final float radius;
        Kind(int windup, int recovery, float radius) {
            this.windup = windup;
            this.recovery = recovery;
            this.radius = radius;
        }
    }
    public enum Shape { CIRCLE, LINE, CONE, TARGET_CIRCLE }
    public final Kind kind;
    public final float radius;
    public final Shape shape;
    BossMove(Kind kind) { this(kind, kind.radius); }
    BossMove(Kind kind, float radius) { this(kind, radius, switch (kind) {
        case LINE, VOLLEY, CHARGE -> Shape.LINE;
        case BREATH -> Shape.CONE;
        case BLINK, MARK, FIELD -> Shape.TARGET_CIRCLE;
        default -> Shape.CIRCLE;
    }); }
    BossMove(Kind kind, float radius, Shape shape) { this.kind = kind; this.radius = radius; this.shape = shape; }
    public float halfWidth() { return this == COLOSSUS_QUAKE ? 2F : kind == Kind.CHARGE ? 3F : 1.8F; }
    private static final BossMove[] ALL = values();
    public static BossMove fromId(int signedId) {
        int id = Math.abs(signedId) - 1;
        return id >= 0 && id < ALL.length ? ALL[id] : null;
    }
}
