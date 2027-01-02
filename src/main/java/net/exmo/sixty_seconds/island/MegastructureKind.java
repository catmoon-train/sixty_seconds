package net.exmo.sixty_seconds.island;

import net.minecraft.network.chat.Component;
import java.util.Locale;

/** Stable order: the saved island seed selects one of these original architectural designs. */
public enum MegastructureKind {
    TIDAL_MARKET(3, 3, "潮汐百舸商埠", "Hundred Sails Market"),
    CONTAINER_HARBOR(3, 4, "铁箱蜂巢港", "Container Hive Harbor"),
    DESALINATION(3, 3, "白浪淡水工场", "Whitewater Desalination Works"),
    KELP_FARM(3, 2, "青潮海上农庄", "Greentide Ocean Farm"),
    OCEAN_HOSPITAL(3, 4, "白鹭海上医院", "Egret Ocean Hospital"),
    RESCUE_HUB(3, 3, "曙光救援枢纽", "Dawn Rescue Hub"),
    FISHERY(3, 2, "鲸歌远洋渔城", "Whalesong Fishing City"),
    WEATHER_ARRAY(3, 4, "逐风气象阵列", "Windchaser Weather Array"),
    REPAIR_DOCK(3, 3, "锈锚修船坞群", "Rustanchor Repair Docks"),
    FLOATING_ARCHIVE(3, 5, "漂流万卷书库", "Drifting Grand Archive"),
    OIL_REFINERY(4, 5, "赤铜海上炼化城", "Copper Offshore Refinery"),
    WIND_BASTION(4, 4, "风帆能源堡", "Windsail Energy Bastion"),
    THERMAL_POWER(4, 5, "沸海热能中枢", "Boiling Sea Thermal Hub"),
    SHIPYARD(4, 4, "双龙门造船城", "Twin Gantry Shipyard"),
    MARINE_UNIVERSITY(4, 5, "远蓝海洋学城", "Farblue Marine University"),
    AQUARIUM(4, -5, "琉璃环海洋馆", "Glassring Oceanarium"),
    SEED_ARK(4, 3, "常青种源方舟", "Evergreen Seed Ark"),
    PRISON(4, 5, "黑礁海上监狱", "Blackreef Ocean Prison"),
    RADAR_CITADEL(4, 6, "千眼雷达要塞", "Thousand Eyes Radar Citadel"),
    DATA_VAULT(4, 4, "静默海数据堡", "Silent Sea Data Vault"),
    FUSION_CROWN(5, 5, "日冕聚能巨环", "Corona Fusion Crown"),
    MISSILE_ATOLL(5, 5, "长夜海防矩阵", "Longnight Defense Matrix"),
    ABYSS_LAB(5, -12, "深蓝禁区实验城", "Deepblue Exclusion Laboratory"),
    SUNKEN_EXCHANGE(5, -10, "沉金海上交易所", "Sunken Gold Exchange"),
    DROWNED_CATHEDRAL(5, -8, "溺星大圣堂", "Drowned Star Cathedral"),
    LEVIATHAN_DOCK(5, 4, "利维坦巨舰船坞", "Leviathan Capital Dock"),
    ORBITAL_ELEVATOR(5, 5, "天索海基发射港", "Skyhook Ocean Launchport"),
    FLOODED_PALACE(5, -10, "镜海沉没王庭", "Mirror Sea Sunken Court"),
    QUARANTINE_ARCOLOGY(5, 6, "零号隔离蜂城", "Quarantine Arcology Zero"),
    TIDAL_ENGINE(5, 3, "沧海潮汐引擎", "Ocean Tidal Engine");

    private static final int TEMPLATE_BASE = 20_000;
    private static final MegastructureKind[] CATALOGUE = values();
    public final int stars, deckOffset;
    public final String chinese, english;
    MegastructureKind(int stars, int deckOffset, String chinese, String english) {
        this.stars=stars; this.deckOffset=deckOffset; this.chinese=chinese; this.english=english;
    }
    public String key() { return name().toLowerCase(Locale.ROOT); }
    public int template() { return TEMPLATE_BASE + ordinal(); }
    public static MegastructureKind fromTemplate(int template) {
        int index=template-TEMPLATE_BASE;
        return index>=0 && index<CATALOGUE.length ? CATALOGUE[index] : null;
    }
    public Component displayName() { return Component.translatable("megastructure.sixty_seconds."+key()); }
}
