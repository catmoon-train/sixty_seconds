package net.exmo.sixty_seconds.logic;

import net.exmo.sixty_seconds.SixtySeconds;
import net.exmo.sixty_seconds.SixtySecondsMod;
import net.exmo.sixty_seconds.SixtySecondsPhase;
import net.exmo.sixty_seconds.component.SixtySecondsStatsComponent;
import net.exmo.sixty_seconds.state.SixtySecondsState;
import net.minecraft.server.level.*;
import net.minecraft.core.BlockPos;

/** Authoritative participant boundary, including portal, respawn, login and command teleports. */
public final class OceanRoundContext {
    private OceanRoundContext() {}
    public static ServerLevel lockedRound(ServerPlayer player) {
        var ocean=player.server.getLevel(SixtySeconds.OCEAN_DIMENSION);
        if(ocean==null || !SixtySecondsMod.RUNNING || !SixtySecondsMod.isActive(ocean)) return null;
        var data=SixtySecondsState.get(ocean);
        if(data.phase!=SixtySecondsPhase.PREPARATION && data.phase!=SixtySecondsPhase.DAY) return null;
        return data.teams.values().stream().anyMatch(t->t.members.contains(player.getUUID()))?ocean:null;
    }
    public static boolean blocksExit(ServerPlayer p,net.minecraft.resources.ResourceKey<net.minecraft.world.level.Level> target) {
        return lockedRound(p)!=null && !target.equals(SixtySeconds.OCEAN_DIMENSION);
    }
    public static void enforce(ServerPlayer p) {
        var ocean=lockedRound(p);if(ocean==null) return;
        var data=SixtySecondsState.get(ocean);var tag=p.getPersistentData();
        if(p.serverLevel()==ocean) {
            if(p.isAlive() && p.getY()>ocean.getMinBuildHeight() && ocean.getWorldBorder().isWithinBounds(p.blockPosition())) {
                tag.putUUID("60sOceanReturnRound",data.encounters.getUUID(EncounterState.ROUND));
                tag.putLong("60sOceanReturnPos",p.blockPosition().asLong());
            }
            return;
        }
        var team=data.teams.values().stream().filter(t->t.members.contains(p.getUUID())).findFirst().orElse(null);
        BlockPos at=team!=null && team.shelterSpawn!=null?team.shelterSpawn:ocean.getSharedSpawnPos();
        if(tag.hasUUID("60sOceanReturnRound") && tag.getUUID("60sOceanReturnRound").equals(data.encounters.getUUID(EncounterState.ROUND)))
            at=BlockPos.of(tag.getLong("60sOceanReturnPos"));
        p.removeVehicle();
        net.exmo.sixty_seconds.island.SixtySecondsIslands.clearTravel(p);
        p.teleportTo(ocean,at.getX()+.5,at.getY(),at.getZ()+.5,p.getYRot(),p.getXRot());
        p.displayClientMessage(net.minecraft.network.chat.Component.translatable("sea.round.dimension_locked"),true);
    }
}
