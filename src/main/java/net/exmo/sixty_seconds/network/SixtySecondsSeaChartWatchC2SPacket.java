package net.exmo.sixty_seconds.network;

import net.exmo.sixty_seconds.island.SixtySecondsIslands;
import net.exmo.sixty_seconds.bridge.fabric.ServerPlayNetworking;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.exmo.sixty_seconds.SixtySeconds;

/** Completed six-second sweep requests one position snapshot; false closes the lease. */
public record SixtySecondsSeaChartWatchC2SPacket(boolean watching) implements CustomPacketPayload {

    public static final Type<SixtySecondsSeaChartWatchC2SPacket> ID =
            new Type<>(SixtySeconds.id("sixty_seconds_sea_chart_watch"));

    public static final StreamCodec<RegistryFriendlyByteBuf, SixtySecondsSeaChartWatchC2SPacket> CODEC =
            StreamCodec.ofMember(
                    (packet, buf) -> buf.writeBoolean(packet.watching()),
                    buf -> new SixtySecondsSeaChartWatchC2SPacket(buf.readBoolean()));

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return ID;
    }

    /** Server rate limiting uses server ticks, independent of the paused world clock. */
    public static void handle(SixtySecondsSeaChartWatchC2SPacket packet, ServerPlayNetworking.Context context) {
        ServerPlayer player = context.player();
        player.server.execute(() -> SixtySecondsIslands.setChartWatching(player, packet.watching()));
    }
}
