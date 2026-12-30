package net.exmo.sixty_seconds.logic;

import net.exmo.sixty_seconds.SixtySecondsDayCycle;
import net.exmo.sixty_seconds.SixtySeconds;
import net.exmo.sixty_seconds.SixtySecondsMod;
import net.exmo.sixty_seconds.SixtySecondsPhase;
import net.exmo.sixty_seconds.config.SixtySecondsConfigStore;
import net.exmo.sixty_seconds.entity.SixtySecondsMonsterEntity;
import net.exmo.sixty_seconds.state.SixtySecondsState;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;

/** 复用主对局快照，远征维度只读主局时钟。键含实际维度，卸载区块不会释放名额。 */
public final class EncounterState {
    public static final String ROUND = "60sRound", SLOT = "60sEncounter", DAY = "60sSpawnDay";
    private static final Map<ServerLevel, Rules> SETTINGS = new WeakHashMap<>();
    public record Rules(long tick, boolean pve, boolean ocean, int days, net.exmo.sixty_seconds.config.SixtySecondsConfig config) {}

    private EncounterState() {}

    public static void invalidate(ServerLevel level) { SETTINGS.remove(level); }

    public static Rules rules(ServerLevel level) {
        var source = source(level);
        long now = source.getGameTime();
        Rules rules = SETTINGS.get(source);
        if (rules == null || now < rules.tick || now - rules.tick >= 100) {
            var config = SixtySecondsConfigStore.current(source).orElse(null);
            rules = new Rules(now, config == null || config.pveEnabled, config != null && config.oceanCreaturesEnabled,
                    config == null ? 7 : config.totalDays, config);
            SETTINGS.put(source, rules);
        }
        return rules;
    }

    public static ServerLevel source(ServerLevel level) {
        if (level.dimension() == SixtySeconds.OCEAN_DIMENSION && !SixtySecondsMod.isActive(level)
                && SixtySecondsMod.isActive(level.getServer().overworld())) return level.getServer().overworld();
        return level;
    }

    public static SixtySecondsState.Data data(ServerLevel level) { return SixtySecondsState.get(source(level)); }

    public static boolean active(ServerLevel level) {
        return SixtySecondsMod.RUNNING && SixtySecondsMod.isActive(source(level));
    }

    public static boolean playing(ServerLevel level) {
        var game = data(level);
        return active(level) && game.phase == SixtySecondsPhase.DAY && game.dayNumber > 0;
    }

    public static CompoundTag book(ServerLevel level) { return data(level).encounters; }

    public static void mark(ServerLevel level, Entity mob) {
        mob.getPersistentData().putUUID(ROUND, book(level).getUUID(ROUND));
        mob.getPersistentData().putInt(DAY, data(level).dayNumber);
    }

    public static void own(ServerLevel level, Entity mob, String slot) {
        mark(level, mob);
        mob.getPersistentData().putString(SLOT, slot);
        book(level).putUUID(slot, mob.getUUID());
    }

    public static boolean expiredLand(ServerLevel level, Entity mob) {
        var game = data(level);
        var tag = mob.getPersistentData();
        if (!active(level) || !current(mob, game.encounters)) return true;
        if (mob.getTags().contains(SixtySecondsDefenseSystem.ASSAULT_TAG)) {
            return !mob.getTags().contains(SixtySecondsDefenseSystem.ASSAULT_MANUAL_TAG)
                    && (!SixtySecondsDayCycle.isNight(game, level.getGameTime()) || tag.getInt(DAY) != game.dayNumber);
        }
        if (!rules(level).pve()) return true;
        if (tag.hasUUID("60sSummoner")) {
            var owner = level.getEntity(tag.getUUID("60sSummoner"));
            if (owner == null || !owner.isAlive()) return true;
        }
        if (mob instanceof net.exmo.sixty_seconds.entity.SixtySecondsBossEntity boss) {
            if (net.exmo.sixty_seconds.island.IslandEncounters.retired(level, boss)) return true;
            String region = SixtySecondsAreaBossSystem.regionKeyOf(boss);
            if (region != null && region.startsWith("island_")) return true;
            return tag.getString(SLOT).startsWith("night/") && game.dayNumber - tag.getInt(DAY) >= 2;
        }
        return false;
    }

    public static boolean current(Entity mob, CompoundTag book) {
        return current(mob.getPersistentData(), mob.getUUID(), book);
    }

    static boolean current(CompoundTag tag, UUID id, CompoundTag book) {
        if (tag.hasUUID(ROUND) && !tag.getUUID(ROUND).equals(book.getUUID(ROUND))) return false;
        String slot = tag.getString(SLOT);
        return slot.isEmpty() || (book.hasUUID(slot) && id.equals(book.getUUID(slot)));
    }

    public static CompoundTag fresh() {
        CompoundTag tag = new CompoundTag();
        tag.putUUID(ROUND, UUID.randomUUID());
        return tag;
    }

    /** 跳过无效近邻，避免旁观者或倒地者遮掉可攻击目标。 */
    public static ServerPlayer nearest(Entity mob, double radius) {
        double best = radius * radius;
        ServerPlayer target = null;
        if (mob.level() instanceof ServerLevel level) for (ServerPlayer p : level.players()) {
            double distance = mob.distanceToSqr(p);
            if (distance < best && SixtySecondsMonsterEntity.isValidPrey(p)) {
                best = distance;
                target = p;
            }
        }
        return target;
    }
}
