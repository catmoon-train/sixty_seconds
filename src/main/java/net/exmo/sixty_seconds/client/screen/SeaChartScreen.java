package net.exmo.sixty_seconds.client.screen;

import net.exmo.sixty_seconds.network.SixtySecondsSeaChartS2CPacket;

/** Legacy screen entry shares the same bounded radar renderer. */
public final class SeaChartScreen extends SeaChartFullScreen {
    public SeaChartScreen(SixtySecondsSeaChartS2CPacket data) {super(data);}
}

