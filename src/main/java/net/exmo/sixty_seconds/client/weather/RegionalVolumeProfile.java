package net.exmo.sixty_seconds.client.weather;

import net.exmo.sixty_seconds.weather.*;

/** CPU-side bounds and budgets for the matching regional_volume fragment shader. */
public record RegionalVolumeProfile(int shape, float bottom, float top, float radius) {
    public static RegionalVolumeProfile of(RegionalWeatherRegion region) {
        int shape=switch(region.type()) {
            case CYCLONE->1; case WATERSPOUT->2; case SQUALL_LINE->3;
            case SEA_FOG->4; case GEOTHERMAL_STEAM->5; case DEAD_CALM,BIOLUMINESCENCE->6;
            case ASHFALL->7; case GALE->8; case WHIRLPOOL,DRIFT_ICE->9; case REEF_BREAKERS->10;
            default->0;
        };
        float top=switch(shape) {case 4->19;case 5->46;case 6->8;case 7->112;case 9,10->10;default->132;};
        return new RegionalVolumeProfile(shape,0,top,region.radius()+4);
    }
    public static int steps(int quality) {return switch(Math.clamp(quality,0,3)) {case 0->28;case 1->40;case 2->56;default->80;};}
    public static int downsample(int quality) {return quality<=0?3:2;}
    public static int quality(int maximum,double edgeDistance) {
        int q=Math.clamp(maximum,0,3);return edgeDistance>384?0:edgeDistance>192?Math.min(1,q):q;
    }
    public static float appearance(RegionalWeatherRegion region) {
        if(region.suppressed()) return 0;
        return Math.max(region.strength(),.18F*RegionalWeatherRegion.smooth(region.age()/40.0)
                *RegionalWeatherRegion.smooth(region.remaining()/120.0));
    }
}
