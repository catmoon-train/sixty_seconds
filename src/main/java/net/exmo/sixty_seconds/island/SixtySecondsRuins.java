package net.exmo.sixty_seconds.island;

import net.exmo.sixty_seconds.SixtySecondsBalance;
import net.exmo.sixty_seconds.island.SixtySecondsIslandGenerator.Placer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.function.IntBinaryOperator;
import java.util.List;

/**
 * 海岛废墟建筑：40 个程序化模板，每岛规划一次，由相交区块分别写入。
 * 前哨预留值班室补给，其余模板按既有密度在入口外侧放箱。
 * <p>
 * <b>生态联动分布</b>：抽取不再均匀随机——每种岛屿 {@link SixtySecondsIsland.Type} 拥有
 * 一组偏好模板（见 {@link #PREFERRED}），每次放置以 70% 概率从该生态偏好池抽取、30% 概率
 * 从全池抽取，保证风格统一又不失多样性；模板在同岛内不重复。
 * <ul>
 *   <li>0 坍塌石屋 · 1 瞭望塔 · 2 石环祭坛 · 3 沉船残骸(滩) · 4 废弃码头(滩) · 5 灯塔残基(滩)</li>
 *   <li>6 半埋神殿 · 7 破败仓库 · 8 水井营地 · 9 荒废墓地 · 10 前哨围墙 · 11 教堂残骸</li>
 *   <li>12 渔夫小屋(滩) · 13 烽火台 · 14 矿洞入口 · 15 救生艇(滩) · 16 晾晒架营地 · 17 藤蔓雕像</li>
 *   <li>18 倒塌桥梁(滩) · 19 风暴避难所 · 20 废弃温室 · 21 海盗藏宝 · 22 图腾柱 · 23 篝火圈</li>
 *   <li>24 残破风车 · 25 石拱门 · 26 兽骨堆 · 27 陷坑陷阱 · 28 沉没钟楼 · 29 海上钻井残骸(滩)</li>
 *   <li>30 绞刑架 · 31 冰晶祭坛 · 32 黑曜石熔炉 · 33 珊瑚拱(滩)</li>
 *   <li>34 晶簇尖峰 · 35 献祭祭坛 · 36 破损投石机 · 37 帆匠棚(滩) · 38 菌林</li>
 * </ul>
 */
public final class SixtySecondsRuins {

    public static final int TEMPLATE_COUNT = 40;
    /** 滩涂系模板（选点贴近岸线、要求低海拔）。 */
    private static final boolean[] SHORE = new boolean[TEMPLATE_COUNT];

    /** 每种生态类型偏好抽取的模板（联动分布）。空数组=无偏好（纯随机）。 */
    private static final java.util.Map<SixtySecondsIsland.Type, int[]> PREFERRED = new java.util.EnumMap<>(SixtySecondsIsland.Type.class);

    /**
     * 专属模板：仅在该生态类型岛上生成、且保证至少出现一次（绕过随机抽取）。
     * 这些模板对其它类型不可见，不会混入普通抽取池。
     */
    private static final java.util.Map<SixtySecondsIsland.Type, int[]> EXCLUSIVE = new java.util.EnumMap<>(SixtySecondsIsland.Type.class);

    static {
        SHORE[3] = SHORE[4] = SHORE[5] = true;   // 沉船、废弃码头、灯塔残基
        SHORE[12] = SHORE[15] = SHORE[18] = true; // 渔夫小屋、救生艇、断桥
        SHORE[29] = SHORE[33] = SHORE[37] = true; // 海上钻井残骸、珊瑚拱、帆匠棚

        PREFERRED.put(SixtySecondsIsland.Type.TROPICAL,
                new int[]{20, 16, 12, 3, 17, 22, 0, 7});
        PREFERRED.put(SixtySecondsIsland.Type.MARSH,
                new int[]{9, 8, 17, 16, 26, 7});
        PREFERRED.put(SixtySecondsIsland.Type.VOLCANIC,
                new int[]{32, 26, 27, 30, 19, 21, 2});
        PREFERRED.put(SixtySecondsIsland.Type.CORAL,
                new int[]{33, 12, 3, 4, 15, 5, 37});
        PREFERRED.put(SixtySecondsIsland.Type.FROST,
                new int[]{31, 1, 13, 2, 8, 25, 28});
        PREFERRED.put(SixtySecondsIsland.Type.PLATEAU,
                new int[]{25, 2, 1, 10, 11, 36});
        PREFERRED.put(SixtySecondsIsland.Type.JUNGLE,
                new int[]{17, 20, 22, 16, 14});
        PREFERRED.put(SixtySecondsIsland.Type.BARREN,
                new int[]{26, 27, 30, 2, 25, 35});
        PREFERRED.put(SixtySecondsIsland.Type.RUINS,
                new int[]{0, 7, 11, 6, 10, 28, 13});
        PREFERRED.put(SixtySecondsIsland.Type.QUARANTINE,
                new int[]{19, 30, 26, 21, 29, 32});
        PREFERRED.put(SixtySecondsIsland.Type.OIL,
                new int[]{29, 19, 21, 30, 26, 32});
        PREFERRED.put(SixtySecondsIsland.Type.MILITARY,
                new int[]{10, 19, 27, 1, 30, 36});
        PREFERRED.put(SixtySecondsIsland.Type.ABYSS,
                new int[]{27, 30, 26, 32, 21, 35});
        PREFERRED.put(SixtySecondsIsland.Type.INFERNO,
                new int[]{32, 27, 30, 26, 19, 35});
        PREFERRED.put(SixtySecondsIsland.Type.FORSAKEN,
                new int[]{30, 26, 21, 19, 29, 35});
        PREFERRED.put(SixtySecondsIsland.Type.CRYSTAL,
                new int[]{34, 2, 13, 25, 17, 31});
        PREFERRED.put(SixtySecondsIsland.Type.SWAMP,
                new int[]{9, 17, 16, 26, 38, 8});
        PREFERRED.put(SixtySecondsIsland.Type.MESA,
                new int[]{25, 2, 7, 0, 36, 13});
        PREFERRED.put(SixtySecondsIsland.Type.ASHEN,
                new int[]{26, 30, 2, 25, 27, 35});
        PREFERRED.put(SixtySecondsIsland.Type.SCULK,
                new int[]{39});
        // 幽匿神殿：仅 SCULK 岛生成、且必出现一次
        EXCLUSIVE.put(SixtySecondsIsland.Type.SCULK, new int[]{39});
        PREFERRED.put(SixtySecondsIsland.Type.SALT_DOCK, new int[]{3, 4, 7, 18, 29, 37});
        PREFERRED.put(SixtySecondsIsland.Type.RECLAIMED_FARM, new int[]{7, 8, 12, 16, 20, 24});
        PREFERRED.put(SixtySecondsIsland.Type.WIND_FARM, new int[]{1, 5, 13, 18, 24, 36});
        PREFERRED.put(SixtySecondsIsland.Type.QUARANTINE_SHIP, new int[]{3, 15, 19, 26, 30, 37});
        // 撤离岛不参与常规废墟规划。
    }

    private SixtySecondsRuins() {
    }

    /**
     * 新版按规模规划聚落，旧版保留随等级抽取的顺序。
     * <p>生态联动：70% 概率从本岛 {@link SixtySecondsIsland.Type} 偏好池抽取（见 {@link #PREFERRED}），
     * 30% 概率从全池抽取以保证多样性；偏好池用尽后自动回退到全池。
     * <p>专属模板（见 {@link #EXCLUSIVE}）仅在该生态类型的岛上优先选址，
     * 不会混入其它类型的抽取池。
     */
    static List<RuinPlan> plan(SixtySecondsIsland island, OceanGeneration world, IntBinaryOperator terrain) {
        if (ApocalypseSites.special(island)) {
            var fixed=ApocalypseSites.fixed(island, terrain);
            if(world.version()>=11 && (island.isEvacuation || island.type==SixtySecondsIsland.Type.EVACUATION)) {
                var plans=new ArrayList<>(fixed);IslandDistricts.populate(island,world,terrain,plans);return List.copyOf(plans);
            }
            return !island.isEvacuation && island.type!=SixtySecondsIsland.Type.EVACUATION
                    ? populatedSettlement(island,terrain,world,new ArrayList<>(fixed)) : fixed;
        }
        if (island.isEvacuation || island.type == SixtySecondsIsland.Type.EVACUATION) return List.of();
        if (island.shaped) return settlement(island, terrain, world);
        List<RuinPlan> plans = new ArrayList<>();
        RandomSource rng = RandomSource.create(island.seed ^ 0x521A5L);
        int count = Math.min(TEMPLATE_COUNT, 2 + island.level / 2 + rng.nextInt(2));

        // 本岛可抽取的模板：全模板去掉「非本类型的专属模板」（专属模板仅对归属类型可见）。
        java.util.List<Integer> allowed = new ArrayList<>();
        java.util.Set<Integer> exclusiveOthers = new java.util.HashSet<>();
        for (var e : EXCLUSIVE.entrySet()) {
            if (e.getKey() != island.type) {
                for (int t : e.getValue()) exclusiveOthers.add(t);
            }
        }
        for (int i = 0; i < TEMPLATE_COUNT; i++) {
            if (!exclusiveOthers.contains(i)) allowed.add(i);
        }

        int[] preferred = PREFERRED.getOrDefault(island.type, new int[0]);
        boolean hasPref = preferred.length > 0;

        java.util.Set<Integer> used = new java.util.HashSet<>();
        int guard = 0;

        // 专属模板先选址，不因其他建筑占位而丢失。
        for (int t : EXCLUSIVE.getOrDefault(island.type, new int[0])) {
            if (used.add(t)) tryPlan(island, terrain, plans, t);
        }

        while (plans.size() < count && guard++ < TEMPLATE_COUNT) {
            int template;
            if (hasPref && rng.nextFloat() < 0.7F) {
                java.util.List<Integer> pool = new ArrayList<>();
                for (int t : preferred) if (!used.contains(t) && allowed.contains(t)) pool.add(t);
                if (pool.isEmpty()) {
                    template = pickUnused(rng, used, allowed);
                } else {
                    template = pool.get(rng.nextInt(pool.size()));
                }
            } else {
                template = pickUnused(rng, used, allowed);
            }
            if (template < 0) break;
            used.add(template);
            tryPlan(island, terrain, plans, template);
        }
        return List.copyOf(plans);
    }

    private static final int[] LANDMARKS = {1, 2, 3, 5, 6, 7, 10, 11, 13, 17, 19, 20, 22, 24, 25, 28, 29, 31, 32, 33, 34, 35, 38};
    private static final int[] SMALL_SITES = {8, 12, 13, 15, 16, 17, 22, 23, 25, 26, 33, 37, 38};
    private static final int[] SUPPORT = {0, 1, 4, 7, 8, 9, 12, 13, 14, 15, 16, 18, 19, 23, 26, 27, 30, 36, 37};
    private static final int[] DETOURS = {21, 14, 28, 34, 8, 17};

    /** 第一处为地标，大岛末尾另设可放弃的支线。只在通过地形校验后占用名额。 */
    private static List<RuinPlan> settlement(SixtySecondsIsland island, IntBinaryOperator terrain, OceanGeneration world) {
        List<RuinPlan> plans = new ArrayList<>();
        IslandDistricts.reserveMega(island,world,terrain,plans);
        IslandDistricts.reserveHarbours(island,world,terrain,plans);
        RandomSource layout = RandomSource.create(OceanGeneration.mix(island.seed ^ 0x521A5L));
        if (world.version() >= 9) {
            int siteLimit=switch(island.size) {case SMALL -> 2;case MEDIUM -> 3;case LARGE -> 5;};
            int base = ApocalypseSites.optional(island);
            if (base >= 0) {
                tryPlan(island, terrain, plans, base, false, false, false, world.version());
                if (!plans.isEmpty()) tryPlan(island, terrain, plans, base + 1, false, false, false, world.version());
            }
            if (plans.size()<siteLimit && island.level <= 3 && Math.floorMod(OceanGeneration.mix(island.seed ^ 0x4C49474854L), 100) < 8)
                tryPlan(island, terrain, plans, ApocalypseSites.LIGHTHOUSE + Math.floorMod(island.seed, 3), false, false, false, world.version());
            if (plans.size()<siteLimit && island.type == SixtySecondsIsland.Type.FROST)
                tryPlan(island, terrain, plans, ApocalypseSites.FROST_STATION, false, false, false, world.version());
        }
        // 大型建筑占主位，3×3 的幽匿祭坛仍有独立小结构位。旧版保留原先的选址顺序。
        if (world.version() >= 3 && (world.largeSite(island) || world.version()>=10 && island.level>=4) && plans.stream().allMatch(IslandDistricts::harbour)) {
            var theme = ExpeditionTheme.land(island, world);
            int template = theme == null ? CoastalSites.POST : theme.land;
            tryPlan(island, terrain, plans, template, false, true, theme != null && ExpeditionTheme.alternate(island, world), world.version());
            // 同一中签名额在陡坡上退回占地较小的哨站，绝不补抽或削平整岛。
            if (world.version() >= 6 && theme != null && plans.stream().allMatch(IslandDistricts::harbour))
                tryPlan(island, terrain, plans, CoastalSites.POST, false, true, false, world.version());
        }
        for (int t : EXCLUSIVE.getOrDefault(island.type, new int[0])) {
            if (world.version() >= 8) tryPlan(island, terrain, plans, t, false, false, false, world.version());
            else tryPlan(island, terrain, plans, t);
        }
        if (world.version() >= 8) {
            plans.sort(java.util.Comparator.comparing(IslandDistricts::harbour));
            return sparseSettlement(island, terrain, world, plans);
        }
        boolean small = island.size == SixtySecondsIsland.Size.SMALL;
        boolean large = island.size == SixtySecondsIsland.Size.LARGE;
        if (small && plans.isEmpty() && layout.nextInt(4) == 0) return List.of();
        // 低星岛用求救烽火、渔商晾晒架、搁浅船三种线索串起附近附属点。
        int theme = island.level <= 2 ? layout.nextInt(3) : -1;
        int count = small ? 1 : large ? 3 + layout.nextInt(3) : 2 + layout.nextInt(2);
        if (world.landmarks() && plans.isEmpty() && !small && CoastalSites.defenseIsland(island)) {
            if (world.version() == 2 && world.largeSite(island)) tryPlan(island, terrain, plans, CoastalSites.POST);
            if (plans.isEmpty()) tryPlan(island, terrain, plans, 7);
            if (!plans.isEmpty()) tryPlan(island, terrain, plans, 4);
        }
        if (world.version() >= 6 && island.type != null && plans.size() < count && (island.seed & 3) != 0)
            tryPlan(island, terrain, plans, 100 + island.type.ordinal());
        for (int slot = plans.size(); slot < count + (large ? 1 : 0); slot++) {
            boolean detour = slot == count;
            int[] pool = small ? SMALL_SITES : detour ? DETOURS : slot == 0 ? LANDMARKS : SUPPORT;
            List<Integer> choices = new ArrayList<>();
            for (int t : pool) if (plans.stream().noneMatch(p -> p.template() == t)) choices.add(t);
            int[] preferred = PREFERRED.getOrDefault(island.type, new int[0]);
            RandomSource rng = RandomSource.create(OceanGeneration.mix(island.seed ^ 0xA401L ^ slot));
            int clue = switch (theme) {
                case 0 -> slot == 0 ? 13 : 15;
                case 1 -> slot == 0 && !small ? 7 : 16;
                case 2 -> slot == 0 && !small ? 3 : 12;
                default -> -1;
            };
            while (!choices.isEmpty()) {
                List<Integer> local = new ArrayList<>();
                for (int t : preferred) if (choices.contains(t)) local.add(t);
                List<Integer> options = !local.isEmpty() && rng.nextFloat() < 0.7F ? local : choices;
                int template = slot <= 1 && choices.contains(clue) && rng.nextBoolean()
                        ? clue : options.get(rng.nextInt(options.size()));
                choices.remove(Integer.valueOf(template));
                int before = plans.size();
                tryPlan(island, terrain, plans, template, detour, false, false, world.version());
                if (plans.size() > before) break;
            }
        }
        return List.copyOf(plans);
    }

    /** A small island gets two small sites, a medium three, a large five, including any major landmark. */
    private static List<RuinPlan> sparseSettlement(SixtySecondsIsland island, IntBinaryOperator terrain,
                                                   OceanGeneration world, List<RuinPlan> plans) {
        return populatedSettlement(island,terrain,world,plans);
    }

    /** Area-based districts and scattered salvage share the ordinary placement and access validation. */
    private static List<RuinPlan> populatedSettlement(SixtySecondsIsland island,IntBinaryOperator terrain,
                                                      OceanGeneration world,List<RuinPlan> plans) {
        IslandDistricts.populate(island,world,terrain,plans);
        int target=Math.max(5,(int)(Math.PI*island.radius*island.radius/16000)+island.level*2);
        if(island.type!=null && !ApocalypseSites.special(island))
            tryPlan(island,terrain,plans,100+island.type.ordinal(),false,false,false,world.version());
        int[] preferred=PREFERRED.getOrDefault(island.type,SMALL_SITES);
        for(int t:preferred) {
            if(plans.size()>=target/2) break;
            if(t==39 || plans.stream().anyMatch(p->p.template()==t)) continue;
            tryPlan(island,terrain,plans,t,false,false,false,world.version());
        }
        for(int n=0;n<Math.max(48,target*3) && plans.size()<target;n++)
            tryPlan(island,terrain,plans,400+n,false,false,false,world.version());
        return List.copyOf(plans);
    }

    private static void tryPlan(SixtySecondsIsland island, IntBinaryOperator terrain,
                                List<RuinPlan> plans, int template) {
        tryPlan(island, terrain, plans, template, false);
    }

    private static void tryPlan(SixtySecondsIsland island, IntBinaryOperator terrain,
                                List<RuinPlan> plans, int template, boolean detour) {
        tryPlan(island, terrain, plans, template, detour, false, false, 0);
    }

    private static void tryPlan(SixtySecondsIsland island, IntBinaryOperator terrain,
                                List<RuinPlan> plans, int template, boolean detour, boolean fortified, boolean alternate, int version) {
        long seed = island.seed ^ (0x9E3779B97F4A7C15L * (template + 1));
        RandomSource rng = RandomSource.create(seed);
        Rotation initial = Rotation.getRandom(island.shaped ? RandomSource.create(OceanGeneration.mix(seed ^ 0xD1AEL)) : rng);
        var site = RuinPlan.SiteKey.land(island, template);
        var theme = ExpeditionTheme.template(template);
        RuinPlan.Layout layout = theme == null ? layout(template, seed, island.level, island.shaped && (plans.isEmpty() || detour), version)
                : ExpeditionLayout.build(theme, false, seed, alternate, version);
        boolean shore = template < SHORE.length && SHORE[template];
        // 幽匿神殿额外尝试低坡外圈，不为保底穿过邻岛或撤离点。
        int attempts = fortified ? 224 : template == 39 || version>=10 ? 128 : 64;
        for (int attempt = 0; attempt < attempts; attempt++) {
            double angle = rng.nextDouble() * Math.PI * 2;
            double dist = island.radius * (shore || attempt >= 64 ? 0.55 + rng.nextDouble() * 0.4 : 0.1 + rng.nextDouble() * 0.7);
            int x = island.centerX + (int) Math.round(Math.cos(angle) * dist);
            int z = island.centerZ + (int) Math.round(Math.sin(angle) * dist);
            if (version<10 && island.shaped && !plans.isEmpty() && attempt < 48) {
                // 优先围绕主点布置，支线目标稍远。失败再到全岛换点，保留原地形门槛。
                BlockPos hub = plans.getFirst().origin();
                double distance = version >= 8 ? Math.min(island.radius * .8, 34 + rng.nextDouble() * 74)
                        : (detour ? 56 : 18) + rng.nextDouble() * (detour ? 44 : 32);
                x = hub.getX() + (int) Math.round(Math.cos(angle) * distance);
                z = hub.getZ() + (int) Math.round(Math.sin(angle) * distance);
            }
            int y = terrain.applyAsInt(x, z);
            if (y < island.seaY || (shore && y > island.seaY + 3)) continue;
            Rotation rotation = template == CoastalSites.POST ? outward(island.dockX - x, island.dockZ - z).getRotated(Rotation.COUNTERCLOCKWISE_90)
                    : hasPier(template) ? outward(x - island.centerX, z - island.centerZ) : initial;
            if (theme != null) {
                if (version >= 8 && crowded(layout.bounds(x, z, initial), plans, 10)) continue;
                // 陡坡上先试同一地点的四向入口。出口与主路都落地才接受，不放宽高差。
                for (int turn = 0; turn < 4; turn++) {
                    Rotation facing = Rotation.values()[(initial.ordinal() + turn) % 4];
                    var approach = new BlockPos(0, 0, theme.landZ + 1).rotate(facing);
                    var escape = new BlockPos(theme.landX + 2, 0, -10).rotate(facing);
                    int doorY = terrain.applyAsInt(x + approach.getX(), z + approach.getZ());
                    int exitY = terrain.applyAsInt(x + escape.getX(), z + escape.getZ());
                    if (doorY < island.seaY || exitY < island.seaY || Math.abs(doorY - exitY) > 1
                            || Math.abs(y - doorY) > 5 || layout.bounds(x, z, facing).intersects(
                            island.dockX - 12, island.dockZ - 12, island.dockX + 12, island.dockZ + 12)
                            || version >= 8 && crowded(layout.bounds(x, z, facing), plans, 10)) continue;
                    var plan = layout.fit(site, template, seed, facing, x, z, terrain, island.seaY, attempt < 12 ? 3 : 8);
                    if (plan != null) {
                        plans.add(plan);
                        return;
                    }
                }
                continue;
            }
            if (fortified && attempt >= 32) rotation = Rotation.values()[attempt % 4];
            RuinPlan.Bounds bounds = layout.bounds(x, z, rotation);
            if (bounds.intersects(island.dockX - 12, island.dockZ - 12, island.dockX + 12, island.dockZ + 12)
                    || crowded(bounds, plans, version >= 8 ? 10 : 0)) continue;
            // 新版哨站可用有限的挡土基座适应斜坡，先找平地，再尝试缓坡。
            if (fortified) {
                var exit = new BlockPos(14, 0, -9).rotate(rotation);
                var entry = new BlockPos(0, 0, layout.front() + 1).rotate(rotation);
                int entryHeight = terrain.applyAsInt(x + entry.getX(), z + entry.getZ());
                int exitHeight = terrain.applyAsInt(x + exit.getX(), z + exit.getZ());
                if (entryHeight < island.seaY || exitHeight < island.seaY || Math.abs(exitHeight - entryHeight) > 1) continue;
            }
            RuinPlan plan = layout.fit(site, template, seed, rotation, x, z, terrain, island.seaY,
                    fortified && attempt >= 12 ? 8 : version>=10 && template>=400 ? 5 : 3);
            if (plan != null) {
                plans.add(plan);
                return;
            }
        }
    }

    private static boolean hasPier(int template) {
        return template == 4 || template == 18 || template == 29;
    }

    private static boolean crowded(RuinPlan.Bounds bounds, List<RuinPlan> plans, int gap) {
        return plans.stream().anyMatch(p -> p.bounds().intersects(bounds.x0() - gap, bounds.z0() - gap,
                bounds.x1() + gap, bounds.z1() + gap));
    }

    private static Rotation outward(int dx, int dz) {
        if (Math.abs(dx) >= Math.abs(dz)) return dx >= 0 ? Rotation.NONE : Rotation.CLOCKWISE_180;
        return dz >= 0 ? Rotation.CLOCKWISE_90 : Rotation.COUNTERCLOCKWISE_90;
    }

    static RuinPlan.Layout layout(int template, long seed, int level) {
        return layout(template, seed, level, false, 0);
    }

    static RuinPlan.Layout layout(int template, long seed, int level, boolean objective, int version) {
        if(template>=0 && template<40) return IslandBlueprints.template("ruin",template,false);
        if(template==CoastalSites.POST) return IslandBlueprints.load("coastal/post",false);
        if(template>=100 && template<100+SixtySecondsIsland.Type.values().length)
            return IslandBlueprints.load("small/"+SixtySecondsIsland.Type.values()[template-100].name().toLowerCase(java.util.Locale.ROOT),false);
        if(template>=200 && template<=202) return IslandBlueprints.template("common",template-200,false);
        if(template>=400 && template<10_000) return IslandOutposts.layout(template-400,seed,level);
        if(template>=300) return ApocalypseSites.layout(template,seed);
        throw new IllegalArgumentException("Unknown island structure "+template);
    }

    /** 从 allowed 模板池随机取一个尚未使用的模板；用尽返回 -1。 */
    private static int pickUnused(RandomSource rng, java.util.Set<Integer> used, java.util.List<Integer> allowed) {
        if (allowed.isEmpty()) return -1;
        int remaining = 0;
        for (int t : allowed) if (!used.contains(t)) remaining++;
        if (remaining == 0) return -1;
        // Keep the existing random sequence for ordinary generation, with a finite fallback.
        for (int attempt = 0; attempt < allowed.size() * 4; attempt++) {
            int t = allowed.get(rng.nextInt(allowed.size()));
            if (!used.contains(t)) return t;
        }
        int chosen = rng.nextInt(remaining);
        for (int t : allowed) if (!used.contains(t) && chosen-- == 0) return t;
        return -1;
    }

    /** 建指定编号的模板（origin = 地表空气格）。 */
}
