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
    /** 最近一次的庇护所/队友点位（开着海图时服务端每秒推一份；关屏后停更）。 */
    private static SixtySecondsSeaChartPositionsS2CPacket positions;

    private SixtySecondsClientSeaChart() {
    }

    /** 网络接收（主线程）。 */
    public static void accept(SixtySecondsSeaChartS2CPacket packet) {
        if(data!=null && !data.dimension().equals(packet.dimension())) {positions=null;SeaChartFullScreen.cachedArrivalPos=null;}
        data = packet;
        if(Minecraft.getInstance().screen instanceof SeaChartFullScreen radar) {radar.refresh(packet);return;}
        if (packet.openScreen()) {
            open();
        }
    }

    /** 网络接收（主线程）：庇护所 + 队友点位。 */
    public static void acceptPositions(SixtySecondsSeaChartPositionsS2CPacket packet) {
        positions = packet;
    }

    public static SixtySecondsSeaChartS2CPacket data() {
        return data;
    }

    public static SixtySecondsSeaChartPositionsS2CPacket positions() {
        return positions;
    }

    /** 打开海图界面；无数据/未开启时给聊天提示。 */
    public static void open() {
        Minecraft minecraft = Minecraft.getInstance();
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
        positions = null;
    }
}
