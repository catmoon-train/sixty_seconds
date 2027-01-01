package net.exmo.sixty_seconds.logic;

import net.exmo.sixty_seconds.bridge.fabric.ServerPlayNetworking;
import net.exmo.sixty_seconds.network.RoundTimeStopS2CPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import java.util.*;

/** Freezes world clocks and round scheduling, while server/player/entity ticks remain available. */
public final class RoundTimeStop {
    private static final Set<MinecraftServer> PAUSED=Collections.newSetFromMap(new WeakHashMap<>());
    private RoundTimeStop() {}
    public static boolean paused(MinecraftServer server) {return PAUSED.contains(server);}
    public static boolean paused(ServerLevel level) {return paused(level.getServer());}
    public static void set(MinecraftServer server,boolean paused) {
        if(paused==paused(server)) return;
        if(paused) PAUSED.add(server);else PAUSED.remove(server);
        net.exmo.sixty_seconds.weather.RegionalWeatherVehicleMotion.clear();
        for(var level:server.getAllLevels()) {
            RegionalWeatherMechanics.clear(level);
            RegionalWeatherDirector.sync(level,true);
        }
        for(var player:server.getPlayerList().getPlayers()) sync(player);
    }
    public static void sync(ServerPlayer p) {
        var l=p.serverLevel();
        ServerPlayNetworking.send(p,new RoundTimeStopS2CPacket(paused(l),l.dimension().location().toString(),l.getGameTime(),l.getDayTime()));
    }
    public static void forget(MinecraftServer server) {PAUSED.remove(server);}
}
