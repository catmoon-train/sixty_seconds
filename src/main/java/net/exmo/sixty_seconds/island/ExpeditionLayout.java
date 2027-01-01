package net.exmo.sixty_seconds.island;

/** Independent functional complexes and their smaller ruined satellites. */
final class ExpeditionLayout {
    private ExpeditionLayout() {}
    static RuinPlan.Layout build(ExpeditionTheme theme,boolean wet,long seed,boolean alternate) {
        return IslandBlueprints.load("expedition/"+theme.key,wet);
    }
    static RuinPlan.Layout build(ExpeditionTheme theme,boolean wet,long seed,boolean alternate,int version) {
        return build(theme,wet,seed,alternate);
    }
    static RuinPlan.Layout remnant(ExpeditionTheme theme,long seed,boolean wet) {
        return IslandBlueprints.load("remnant/"+theme.key,wet);
    }
}
