package net.exmo.sixty_seconds.island;

import net.exmo.sixty_seconds.SixtySeconds;
import net.exmo.sixty_seconds.bridge.GameUtils;
import net.exmo.sixty_seconds.component.SixtySecondsStatsComponent;
import net.exmo.sixty_seconds.entity.ShoreAnimal;
import net.exmo.sixty_seconds.entity.ShoreSpecies;
import net.exmo.sixty_seconds.logic.EncounterState;
import net.exmo.sixty_seconds.logic.SixtySecondsTechTree;
import net.exmo.sixty_seconds.registry.ModEntities;
import net.exmo.sixty_seconds.registry.ModItems;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.chunk.BulkSectionAccess;
import net.minecraft.world.level.levelgen.Heightmap;

import java.util.*;

/** 一岛一处潮间带。仅保存产出日，野生个体按对局和槽位重建，不持有区块。 */
public final class ShoreHabitats {
    private ShoreHabitats() {}
    private static final Map<ServerLevel, Set<UUID>> ACTIVE = new WeakHashMap<>();
    private static final int CAP = 48;

    static BlockPos trace(SixtySecondsIsland island) {
        int dx = island.centerX - island.dockX, dz = island.centerZ - island.dockZ;
        double scale = (6 + Math.floorMod(island.seed, 5)) / Math.max(1, Math.hypot(dx, dz));
        return island.dockPos().offset((int) Math.round(scale * dx), 0, (int) Math.round(scale * dz));
    }

    static void decorate(BulkSectionAccess access, SixtySecondsIsland island, int x, int z,
                         SixtySecondsIslandGenerator.TerrainColumn[] columns, BitSet reserved, int version) {
        var species = ShoreSpecies.of(island.type);
        if (species == null || island.isEvacuation) return;
        var at = trace(island);
        int u = at.getX() - x, v = at.getZ() - z;
        if (u < 0 || u >= 16 || v < 0 || v >= 16) return;
        int n = v * 16 + u;
        var column = columns[n];
        if (column == null || !column.isLand() || column.island() != island || reserved.get(n)) return;
        SixtySecondsIslandGenerator.setPrimer(access, at.getX(), column.surface(), at.getZ(), species.trace(version).defaultBlockState());
        reserved.set(n);
    }

    public static boolean eligible(ServerPlayer player) {
        return player.isAlive() && GameUtils.isPlayerAliveAndSurvival(player)
                && !SixtySecondsStatsComponent.KEY.get(player).downed && SixtySecondsTechTree.team(player) != null;
    }

    public static boolean running(ServerLevel level) {
        return SixtySeconds.isOcean(level) && EncounterState.playing(level) && EncounterState.rules(level).ocean()
                && SixtySecondsTechTree.mode(level) != SixtySecondsTechTree.Mode.PREVIEW;
    }

    static String key(SixtySecondsIsland island) {
        return "wild/" + island.centerX + "/" + island.centerZ + "/" + island.seed;
    }

    public static boolean take(CompoundTag book, String key, int day) {
        if (day <= 0 || book.getInt(key) >= day) return false;
        book.putInt(key, day);
        return true;
    }

    public static void gather(ServerPlayer player, String site, ShoreSpecies species) {
        var game = EncounterState.data(player.serverLevel());
        if (!take(game.encounters, site + "/nest", game.dayNumber)) {
            player.displayClientMessage(Component.translatable("message.sixty_seconds.nest.empty"), true);
            return;
        }
        boolean rare = Math.floorMod(OceanGeneration.mix(site.hashCode() ^ (long) game.dayNumber), 4) == 0;
        give(player, new ItemStack(species.reward(false, rare)));
        if (species.body == ShoreSpecies.Body.BIRD) give(player, new ItemStack(ModItems.NEST_DOWN.get()));
    }

    public static void give(ServerPlayer player, ItemStack stack) {
        if (!player.getInventory().add(stack)) player.drop(stack, false);
    }

    public static boolean forage(ServerPlayer player, BlockPos at) {
        var level = player.serverLevel();
        if (!running(level) || !eligible(player) || !level.hasChunkAt(at) || !player.blockPosition().closerThan(at, 7)) return false;
        var world = OceanGeneration.of(level);
        if (world.version() < 6) return false;
        for (var island : SixtySecondsOceanWorldGen.islandsForChunk(at.getX(), at.getZ(), at.getX(), at.getZ(), world)) {
            var species = ShoreSpecies.of(island.type);
            if (species == null || island.isEvacuation || !trace(island).atY(at.getY()).equals(at)
                    || !level.getBlockState(at).is(species.trace(world.version()))) continue;
            var column = SixtySecondsIslandGenerator.columnAt(List.of(island), at.getX(), at.getZ());
            if (column != null && column.surface() == at.getY()) {
                gather(player, key(island), species);
                return true;
            }
        }
        return false;
    }

    public static void tick(ServerLevel level) {
        if (level.getGameTime() % 40 != 0) return;
        var active = ACTIVE.computeIfAbsent(level, ignored -> new HashSet<>());
        boolean enabled = running(level);
        active.removeIf(uuid -> {
            if (!(level.getEntity(uuid) instanceof ShoreAnimal animal) || !animal.wild()) return true;
            if (enabled && animal.current(level) && level.players().stream().anyMatch(p -> !p.isSpectator() && animal.distanceToSqr(p) < 80 * 80)) return false;
            animal.getNavigation().stop();
            animal.discard();
            return true;
        });
        if (!enabled || active.size() >= CAP) return;
        var world = OceanGeneration.of(level);
        if (world.version() < 5) return;
        Set<String> seen = new HashSet<>();
        var game = EncounterState.data(level);
        for (var player : level.players()) {
            if (!eligible(player)) continue;
            int x = player.getBlockX(), z = player.getBlockZ();
            for (var island : SixtySecondsOceanWorldGen.islandsForChunk(x - 54, z - 54, x + 54, z + 54, world)) {
                var species = ShoreSpecies.of(island.type);
                if (species == null || island.isEvacuation || !player.blockPosition().closerThan(island.dockPos(), 54)) continue;
                String site = key(island);
                if (!seen.add(site) || !level.hasChunkAt(island.dockPos())) continue;
                int size = 1 + Math.floorMod(OceanGeneration.mix(island.seed ^ 0x57494CL), 3);
                for (int slot = 0; slot < size && active.size() < CAP; slot++) {
                    String k = site + "/" + slot;
                    if (game.encounters.getInt(k) >= game.dayNumber) continue;
                    var round = game.encounters.getUUID(EncounterState.ROUND);
                    var id = new UUID(round.getMostSignificantBits() ^ island.seed,
                            round.getLeastSignificantBits() ^ island.dockPos().asLong() ^ slot);
                    if (level.getEntity(id) != null) continue;
                    var animal = ModEntities.SHORE_ANIMAL.get().create(level);
                    if (animal == null) continue;
                    animal.setUUID(id);
                    if (!locate(level, animal, island, species, slot)) continue;
                    animal.bind(level, species, site, slot);
                    if (level.addFreshEntity(animal)) active.add(id);
                }
            }
        }
    }

    private static boolean locate(ServerLevel level, ShoreAnimal mob, SixtySecondsIsland island, ShoreSpecies species, int slot) {
        var center = trace(island);
        for (int n = 0; n < 18; n++) {
            double angle = (slot * 13 + n + (island.seed & 31)) * 2.399963;
            double radius = species.aquatic() ? 10 + n : 2 + n % 7;
            int x = center.getX() + (int) Math.round(radius * Math.cos(angle));
            int z = center.getZ() + (int) Math.round(radius * Math.sin(angle));
            if (!level.hasChunk(x >> 4, z >> 4)) continue;
            var pos = new BlockPos(x, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z), z);
            if (species.aquatic()) {
                pos = pos.atY(island.seaY - 1);
                if (!level.getFluidState(pos).is(FluidTags.WATER)) continue;
                if (species.body == ShoreSpecies.Body.CLAM) {
                    for (int j = 0; j < 5 && level.getFluidState(pos.below()).is(FluidTags.WATER); j++) pos = pos.below();
                    if (!level.getBlockState(pos.below()).isSolidRender(level, pos.below())) continue;
                }
            } else {
                if (!SixtySecondsIslands.belongsTo(level, island, pos) || Math.abs(pos.getY() - island.dockY) > 6
                        || !level.getBlockState(pos.below()).isSolidRender(level, pos.below())
                        || !level.getFluidState(pos).isEmpty() || !level.getFluidState(pos.below()).isEmpty()) continue;
            }
            mob.moveTo(x + .5, pos.getY(), z + .5, 0, 0);
            if (level.noCollision(mob) && level.isUnobstructed(mob) && level.getNearestPlayer(mob, 1.5) == null) return true;
        }
        return false;
    }
}
