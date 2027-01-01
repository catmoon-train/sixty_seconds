package net.exmo.sixty_seconds.client;

import net.exmo.sixty_seconds.client.screen.SeaChartFullScreen;
import net.exmo.sixty_seconds.network.SixtySecondsSeaChartPositionsS2CPacket;
import net.exmo.sixty_seconds.network.SixtySecondsSeaChartS2CPacket;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

/**
 * 客户端海图数据持有器：缓存服务端最近一次下发的 {@link SixtySecondsSeaChartS2CPacket}，
 * 供 {@code SeaChartScreen} 渲染；{@code openScreen} 包直接弹出海图。
 * 打开入口：聊天栏点击（/60s island map）或客户端命令 /60s_client screen sea_chart。
 */
public final class SixtySecondsClientSeaChart {

    private static SixtySecondsSeaChartS2CPacket data;
    /** Last completed scan: all dynamic contacts remain fixed until the next sweep finishes. */
    private static SixtySecondsSeaChartPositionsS2CPacket positions;
    private static SixtySecondsSeaChartPositionsS2CPacket.Contact self;

    private SixtySecondsClientSeaChart() {
    }

    /** 网络接收（主线程）。 */
    public static void accept(SixtySecondsSeaChartS2CPacket packet) {
        if(data!=null && !data.dimension().equals(packet.dimension())) {clearPositions();SeaChartFullScreen.cachedArrivalPos=null;}
        data = packet;
        if(Minecraft.getInstance().screen instanceof SeaChartFullScreen radar) {radar.refresh(packet);return;}
        if (packet.openScreen()) {
            open();
        }
    }

    /** Main-thread snapshot acceptance; discard packets from a closed screen or old dimension. */
    public static void acceptPositions(SixtySecondsSeaChartPositionsS2CPacket packet) {
        var mc=Minecraft.getInstance();
        if(mc.screen instanceof SeaChartFullScreen && mc.level!=null && packet.dimension().equals(mc.level.dimension().location().toString())) {
            positions=packet;
            self=packet.contacts().stream().filter(c->c.kind()==SixtySecondsSeaChartPositionsS2CPacket.Kind.PLAYER && c.relation()==SixtySecondsSeaChartPositionsS2CPacket.Relation.SELF).findFirst().orElse(null);
        }
    }

    public static void clearPositions() {positions=null;self=null;}
    public static SixtySecondsSeaChartPositionsS2CPacket.Contact self() {return self;}

    public static SixtySecondsSeaChartS2CPacket data() {
        return data;
    }

    public static SixtySecondsSeaChartPositionsS2CPacket positions() {
        return positions;
    }

    /** 打开海图界面；无数据/未开启时给聊天提示。 */
    public static void open() {
        Minecraft minecraft = Minecraft.getInstance();
        if(minecraft.player!=null && net.exmo.sixty_seconds.content.item.SeaChartItem.radarCoolingDown(minecraft.player)) return;
        if (data == null || !data.enabled() || data.islands().isEmpty() || minecraft.level==null
                || !minecraft.level.dimension().location().toString().equals(data.dimension())) {
            if (minecraft.player != null) {
                minecraft.player.displayClientMessage(Component.translatable(
                        "message.sixty_seconds.sixty_seconds.island.chart_no_data")
                        .withStyle(ChatFormatting.GRAY), true);
            }
            return;
        }
        minecraft.setScreen(new SeaChartFullScreen(data));
    }

    public static void reset() {
        data = null;
        clearPositions();
    }
}
