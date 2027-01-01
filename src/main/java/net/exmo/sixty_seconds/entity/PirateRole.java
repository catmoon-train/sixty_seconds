package net.exmo.sixty_seconds.entity;

/** 兵种以稳定字符串保存，不改变原有 NPC 变体编号。 */
public enum PirateRole {
    SCAVENGER(1,0,0,8), HELMSMAN(1,0,0,6), BOARDER(4,0,0,13), SPEARMAN(4,0,0,12),
    CROSSBOWMAN(4,28,70,9), GUNSLINGER(5,24,45,9), SHOTGUNNER(8,14,85,12),
    RIFLEMAN(8,38,90,12), GRENADIER(10,20,130,10), CAPTAIN(8,26,65,11);
    public final int minDay,range,cooldown,injury;
    PirateRole(int day,int range,int cooldown,int injury) {
        this.minDay=day; this.range=range; this.cooldown=cooldown; this.injury=injury;
    }
    public boolean ranged() { return range>0; }
    public String key() { return name().toLowerCase(java.util.Locale.ROOT); }
    public static PirateRole byId(int id) { return id>=0 && id<values().length?values()[id]:SCAVENGER; }
    public static PirateRole byKey(String key) {
        for(var role:values()) if(role.key().equals(key)) return role;
        return SCAVENGER;
    }
    public static PirateRole choose(int day,int wave,int index,net.minecraft.util.RandomSource random) {
        if(index==0) return HELMSMAN;
        var pool=java.util.Arrays.stream(values()).filter(r->r.minDay<=day && r!=HELMSMAN
                && (r!=CAPTAIN || wave>0)).toList();
        return pool.get(random.nextInt(pool.size()));
    }
}
