package net.exmo.sixty_seconds.entity;

/** 具有前摇和恢复阶段的 Boss，由共用控制器协调移动、攻击和表现。 */
public interface BossActor {
    BossCombat bossCombat();
    default boolean blocksMovement() { return bossCombat().busy(); }
}
