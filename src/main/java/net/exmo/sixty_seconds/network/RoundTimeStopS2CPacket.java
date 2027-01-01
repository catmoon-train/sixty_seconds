package net.exmo.sixty_seconds.network;

import net.exmo.sixty_seconds.SixtySeconds;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** Includes clocks so the HUD stops at the same tick as the server. */
public record RoundTimeStopS2CPacket(boolean paused,String dimension,long gameTime,long dayTime) implements CustomPacketPayload {
    public static final Type<RoundTimeStopS2CPacket> TYPE=new Type<>(SixtySeconds.id("round_time_stop"));
    public static final StreamCodec<RegistryFriendlyByteBuf,RoundTimeStopS2CPacket> CODEC=StreamCodec.ofMember((p,b)->{
        b.writeBoolean(p.paused);b.writeUtf(p.dimension,256);b.writeLong(p.gameTime);b.writeLong(p.dayTime);
    },b->new RoundTimeStopS2CPacket(b.readBoolean(),b.readUtf(256),b.readLong(),b.readLong()));
    public Type<? extends CustomPacketPayload> type() {return TYPE;}
}
