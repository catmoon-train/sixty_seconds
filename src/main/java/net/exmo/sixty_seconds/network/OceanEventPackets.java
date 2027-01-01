package net.exmo.sixty_seconds.network;

import net.exmo.sixty_seconds.SixtySeconds;
import net.exmo.sixty_seconds.bridge.fabric.ServerPlayNetworking;
import net.exmo.sixty_seconds.logic.OceanEventDirector;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** 客户端只发送动作和选择值，步骤、物资、答案与奖励全部由服务端重验。 */
public final class OceanEventPackets {
    private OceanEventPackets() {}
    public record Open(int entity,int event,int step,String objective,Component detail,int operation,int completed,int total,
                       int progress,int wave,int waves,boolean claimed,boolean shelter) implements CustomPacketPayload {
        public static final Type<Open> TYPE=new Type<>(SixtySeconds.id("sea_event_open"));
        public static final StreamCodec<RegistryFriendlyByteBuf,Open> CODEC=StreamCodec.ofMember(
            (p,b)->{b.writeInt(p.entity);b.writeVarInt(p.event);b.writeVarInt(p.step);b.writeUtf(p.objective,256);ComponentSerialization.STREAM_CODEC.encode(b,p.detail);
                b.writeVarInt(p.operation);b.writeVarInt(p.completed);b.writeVarInt(p.total);b.writeVarInt(p.progress);
                b.writeVarInt(p.wave);b.writeVarInt(p.waves);b.writeBoolean(p.claimed);b.writeBoolean(p.shelter);},
            b->new Open(b.readInt(),b.readVarInt(),b.readVarInt(),b.readUtf(256),ComponentSerialization.STREAM_CODEC.decode(b),b.readVarInt(),b.readVarInt(),
                b.readVarInt(),b.readVarInt(),b.readVarInt(),b.readVarInt(),b.readBoolean(),b.readBoolean()));
        public Type<? extends CustomPacketPayload> type() {return TYPE;}
    }
    public record Action(int entity,int action,int choice) implements CustomPacketPayload {
        public static final Type<Action> TYPE=new Type<>(SixtySeconds.id("sea_event_action"));
        public static final StreamCodec<RegistryFriendlyByteBuf,Action> CODEC=StreamCodec.ofMember(
                (p,b)->{b.writeInt(p.entity);b.writeVarInt(p.action);b.writeVarInt(p.choice);},
                b->new Action(b.readInt(),b.readVarInt(),b.readVarInt()));
        public Type<? extends CustomPacketPayload> type() {return TYPE;}
        public static void handle(Action p,ServerPlayNetworking.Context c) {OceanEventDirector.action(c.player(),p.entity,p.action,p.choice);}
    }
}
