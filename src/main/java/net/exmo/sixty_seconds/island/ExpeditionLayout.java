package net.exmo.sixty_seconds.island;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

import static net.minecraft.world.level.block.Blocks.*;

/** 入口在南，冷灯通向工作区，暖灯标出横向退路。水下只用水清空通道。 */
final class ExpeditionLayout {
    private final RuinPlan.Layout plan = new RuinPlan.Layout();
    private final ExpeditionTheme theme;
    private final boolean wet, alternate;
    private final int w, d, damage, room;
    private final Block voidBlock, wall, stripe;
    private final String salvage;
    private boolean extended;
    private int cabins;
    private boolean detailed;

    private ExpeditionLayout(ExpeditionTheme theme, boolean wet, long seed, boolean alternate) {
        this.theme = theme;
        this.wet = wet;
        this.alternate = alternate;
        w = wet ? theme.seaX : theme.landX;
        d = wet ? theme.seaZ : theme.landZ;
        voidBlock = wet ? WATER : AIR;
        wall = theme.shell;
        stripe = theme.stripe;
        damage = Math.floorMod(OceanGeneration.mix(seed ^ 0xDA6EL), 3);
        room = (OceanGeneration.mix(seed ^ 0x524F4F4DL) & 1) == 0 ? -1 : 1;
        salvage = (OceanGeneration.mix(seed ^ 0xB0A5L) & 1) == 0 ? "water" : "material";
    }

    static RuinPlan.Layout build(ExpeditionTheme theme, boolean wet, long seed, boolean alternate) {
        return build(theme, wet, seed, alternate, 5);
    }

    static RuinPlan.Layout build(ExpeditionTheme theme, boolean wet, long seed, boolean alternate, int version) {
        var site = new ExpeditionLayout(theme, wet, seed, alternate);
        site.extended = version >= 6;
        site.detailed = version >= 7;
        site.cabins = 1 + Math.floorMod(OceanGeneration.mix(seed ^ 0xCA81L), 3);
        site.build();
        return site.plan;
    }

    private void at(int x, int y, int z, Block b) {
        plan.set(new BlockPos(x, y, z), b.defaultBlockState());
    }

    private void fill(int x, int y, int z, int endX, int endY, int endZ, Block b) {
        for (int i = x; i <= endX; i++) for (int j = y; j <= endY; j++) for (int k = z; k <= endZ; k++) at(i, j, k, b);
    }

    private void stock(int x, int y, int z, String category, boolean locked) {
        if (!plan.stock(x, y, z, new RuinPlan.Supply(locked, false, locked, category)))
            throw new IllegalStateException("Invalid cargo slot " + theme + " " + x + "," + y + "," + z);
    }

    private void build() {
        fill(-w, -1, -d, w, -1, d, wet ? DARK_PRISMARINE : STONE_BRICKS);
        // 两个入口分别通往中轴和偏西的检修道。入口外侧有补给和航线牌。
        int gate = alternate ? -9 : 0;
        fill(-w, 0, d - 5, w, 3, d - 5, wall);
        fill(gate - 2, 0, d - 5, gate + 2, 2, d - 5, voidBlock);
        fill(gate - 3, 3, d - 5, gate + 3, 3, d - 5, stripe);
        for (int x : new int[]{gate - 3, gate + 3}) at(x, 2, d - 4, SEA_LANTERN);
        fill(gate - 1, -1, d - 7, gate + 1, -1, d - 1, stripe);
        fill(gate, -1, d - 2, 0, -1, d - 2, stripe);
        // 转角入口有封顶的卸货廊，正门版采用两座独立检查亭。
        if (alternate) {
            fill(-12, 4, d - 7, 2, 4, d - 1, wall);
            fill(-12, 0, d - 7, -12, 3, d - 1, stripe);
            fill(-6, 0, d - 6, 2, 3, d - 6, wall);
            fill(-5, 2, d - 6, 1, 2, d - 6, CYAN_STAINED_GLASS);
            for (int x : new int[]{-9, -4, 0}) at(x, 4, d - 2, SEA_LANTERN);
        } else {
            for (int side : new int[]{-1, 1}) {
                int x = side * 8;
                fill(x - 2, 0, d - 4, x - 2, 3, d - 1, wall);
                fill(x + 2, 0, d - 4, x + 2, 3, d - 1, wall);
                fill(x - 2, 3, d - 4, x + 2, 3, d - 1, stripe);
                fill(x - 1, 0, d - 4, x + 1, 0, d - 4, POLISHED_ANDESITE);
            }
        }
        at(4, 0, d - 3, wall);
        plan.set(new BlockPos(4, 1, d - 3), OAK_SIGN.defaultBlockState().setValue(BlockStateProperties.WATERLOGGED, wet));
        stock(-3, 0, d - 3, "tool", false);
        // 两条设备带将通路分成主廊、维护线和备用旁路。备用入口另开横向接驳口。
        for (int x : new int[]{-6, 3}) {
            fill(x, 0, -7, x + 3, 2, 7, wall);
            fill(x, 2, -6, x + 3, 2, 6, stripe);
            int cross = alternate ? 4 : -4;
            fill(x, 0, cross - 1, x + 3, 2, cross + 1, voidBlock);
        }
        for (int z = -9; z < d - 6; z += 4) at(0, -1, z, SEA_LANTERN);
        if (wet) underwater();
        else surface();
        if (extended) {
            if (theme.land >= 56) district();
            if (wet && theme.land >= 56) seabedEquipment();
            for (int n = 0; n < cabins; n++) cabin(n);
        }
        if (detailed) ExpeditionDetails.apply(plan, theme, wet, alternate);
        // 三次灾损分别封闭东道、切断东道北口或堵住西侧捷径。中轴始终留三格。
        int side = damage == 2 ? -9 : 9;
        int breakZ = damage == 1 ? -6 : 1;
        Block debris = damage == 0 ? CRACKED_DEEPSLATE_BRICKS : damage == 1 ? OXIDIZED_COPPER : COAL_BLOCK;
        fill(side - 2, 0, breakZ, side + 2, 2, breakZ + 1, debris);
        at(side, 2, breakZ + 1, SHROOMLIGHT);
        // 向东撤退，热色灯带连续穿过舱壁。海底有直通水面的三格井口。
        fill(0, 0, -11, w, 2, -9, voidBlock);
        for (int x = 2; x <= w; x += 3) at(x, -1, -10, SHROOMLIGHT);
        if (wet) {
            shaft(9);
            if (theme == ExpeditionTheme.WIND) shaft(-9);
        }
        if (!wet && theme == ExpeditionTheme.SHELTER) bunker();
        else vault();
        stock(3, 0, 10, wet ? theme.cargo : salvage, false);
        if (wet) {
            stock(-4, 0, -9, salvage, false);
            stock(6, 0, -12, "food", false);
        }
        // 驻点靠近岔路，避免占据中轴、楼梯、井口和入口补给。
        plan.guard(-5, 10);
        plan.guard(-5, -8);
        plan.guard(2, 6);
    }

    private void surface() {
        // 三格宽的两端楼梯连接抬高的旁路，从西侧设备上方通过。
        for (int x = -10; x <= -8; x++) for (int i = 0; i < 4; i++) {
            plan.step(new BlockPos(x, i, 10 - i), Direction.NORTH);
            plan.step(new BlockPos(x, i, -9 + i), Direction.SOUTH);
        }
        fill(-10, 3, -5, -8, 3, 6, theme == ExpeditionTheme.SHELTER ? GRAY_WOOL : theme.land >= 56 ? wall : stripe);
        for (int z : new int[]{-5, 6}) for (int x : new int[]{-11, -7}) {
            fill(x, 0, z, x, 3, z, POLISHED_DEEPSLATE);
            at(x, 4, z, SHROOMLIGHT);
        }
        switch (theme) {
            case DOCK -> {
                // 龙门吊与搁在船台上的半剖船壳。
                for (int x : new int[]{-14, 14}) fill(x, 0, 11, x, 14, 12, wall);
                fill(-16, 14, 11, 16, 15, 12, stripe);
                fill(5, 6, 11, 5, 13, 11, CHAIN);
                fill(4, 5, 10, 6, 5, 12, IRON_BLOCK);
                hull(-15, 0, 9, false);
                fill(-17, 3, -2, -10, 3, 2, OXIDIZED_COPPER);
                fill(-17, 4, -2, -17, 5, 2, POLISHED_DEEPSLATE);
                fill(12, -1, -7, 14, -1, 7, ORANGE_TERRACOTTA);
            }
            case FARM -> {
                for (int x : new int[]{-15, 15}) silo(x, 2, 12);
                fill(-15, 8, 1, 15, 8, 3, SPRUCE_PLANKS);
                for (int z = -5; z <= 6; z += 3) fill(-10, 3, z, -8, 3, z, HAY_BLOCK);
                trough(8, 10, WATER);
                fill(13, 6, 1, 13, 9, 1, WHITE_WOOL);
                fill(11, 8, 1, 12, 9, 1, RED_WOOL);
            }
            case WIND -> {
                for (int x : new int[]{-15, 15}) {
                    fill(x, 0, 4, x, 17, 4, WHITE_CONCRETE);
                    at(x, 17, 3, stripe);
                    for (int i = 1; i <= 7; i++) {
                        at(x, 17 + i, 3, WHITE_CONCRETE);
                        at(x - i / 2, 17 - i, 3, WHITE_CONCRETE);
                        if (i < 5) at(x + i, 17 - i / 2, 3, WHITE_CONCRETE);
                    }
                }
                fill(-10, 3, -5, -8, 3, 6, WHITE_CONCRETE);
                for (int z = -5; z <= 7; z += 3) fill(4, 3, z, 5, 5, z, LIGHTNING_ROD);
            }
            case SHIP -> {
                for (int x : new int[]{-w + 2, w - 2}) fill(x, 0, -d + 3, x, 4, d - 6, RED_TERRACOTTA);
                clinic(14, 2);
                fill(-16, 0, -6, -14, 1, 5, CYAN_TERRACOTTA);
                for (int z = -6; z <= 5; z += 3) fill(-16, 2, z, -14, 2, z, BROWN_CONCRETE);
                fill(-5, 5, 13, 5, 5, 18, wall);
                for (int x : new int[]{-5, 5}) fill(x, 0, 14, x, 4, 14, wall);
            }
            case FOUNDRY -> {
                for (int z : new int[]{-4, 9}) {
                    silo(16, z, 14);
                    fill(15, 14, z - 1, 17, 14, z + 1, MAGMA_BLOCK);
                }
                trough(8, 10, WATER);
                for (int z : new int[]{-6, 5}) fill(-18, 9, z, 16, 9, z, stripe);
                fill(-18, 0, -6, -18, 8, -6, wall);
                fill(-18, 0, 5, -18, 8, 5, wall);
            }
            case FROST -> {
                clinic(14, 0);
                for (int z = -7; z <= 8; z += 5) {
                    fill(-17, 0, z, -13, 3, z + 3, PACKED_ICE);
                    fill(-17, 2, z, -13, 2, z, stripe);
                }
                fill(8, -1, -7, 10, -1, 7, BLUE_ICE);
                fill(11, 0, -7, 11, 0, 6, WAXED_COPPER_BLOCK);
            }
            case SHELTER -> {
                for (int x : new int[]{-16, 16}) {
                    fill(x, 0, 0, x, 14, 0, POLISHED_BASALT);
                    fill(x - 3, 12, 0, x + 3, 12, 0, stripe);
                    at(x, 15, 0, SHROOMLIGHT);
                }
                fill(-1, -1, -8, 1, -1, 8, GRAY_WOOL);
                fill(8, -1, -8, 10, -1, 8, IRON_BLOCK);
            }
        }
    }

    // 支舱不增加箱位，侧门接入外圈。三处占地分别在入口两翼和目标房西侧。
    // 地貌专属机械和事故痕迹。贯通东侧上浮井的通道最后回切。
    private void seabedEquipment() {
        int side = alternate ? 1 : -1;
        switch (theme) {
            case NURSERY -> { // 藻粮收割轨
                for (int x : new int[]{-10,10}) for (int z = -7; z <= 7; z++) {
                    at(x,-1,z,WAXED_CUT_COPPER);
                    if (z % 2 == 0) fill(x,3,z,x,4,z,DRIED_KELP_BLOCK);
                }
            }
            case FILTER -> { // 幽匿监听阵列
                fill(-1,-1,-8,1,-1,8,GRAY_WOOL);
                for (int z = -6; z <= 6; z += 3) {
                    fill(3,3,z,6,3,z,SCULK);
                    at(side * 4,4,z,SCULK_CATALYST);
                }
            }
            case WARD -> { // 管虫观测环
                for (int x = -10; x <= 10; x++) for (int z = -8; z <= 8; z++) {
                    int r = x*x+z*z;
                    if (r >= 46 && r <= 65 && z * side < 7) at(x,6,z,CYAN_STAINED_GLASS);
                }
            }
            case TANK, DESAL -> {
                for (int x : new int[]{-8,8}) for (int z = -6; z <= 6; z += 3)
                    fill(x,3,z,x,4,z,theme == ExpeditionTheme.TANK ? WET_SPONGE : DEAD_BUBBLE_CORAL_BLOCK);
            }
            case MONITOR -> {
                for (int h = 0; h < 10; h++) {
                    at(side*8,h,-4,PRISMARINE_BRICKS);
                    at(side*8+1,h,-4,h % 3 == 0 ? SEA_LANTERN : DARK_PRISMARINE);
                }
                fill(-7,7,-4,7,7,-4,LIGHT_BLUE_STAINED_GLASS);
            }
            case FREIGHT -> { // 轮斗与断臂
                for (int n = 0; n < 20; n++) {
                    double a = n * Math.PI / 10;
                    at(side*8,6+(int)Math.round(4*Math.sin(a)),(int)Math.round(4*Math.cos(a)),n%3 == 0 ? stripe : wall);
                }
                fill(-9,10,0,9,10,0,OXIDIZED_COPPER);
            }
            case DRILL -> { // 潜艇维修坞
                hull(0,6,11,true);
                fill(side*12,0,-5,side*12,3,-1,WATER);
            }
            case RADIO -> {
                for (int x = -12; x <= 12; x++) {
                    at(x,6,x/3,STRIPPED_SPRUCE_LOG);
                    if (x % 4 == 0) at(x,7,x/3,MOSS_BLOCK);
                }
            }
            case GEOTHERMAL, REFINERY, SLUICE -> {
                for (int z = -8; z <= 8; z++) for (int x : new int[]{-9,9}) {
                    at(x,4,z,theme == ExpeditionTheme.SLUICE ? MUD_BRICKS : WEATHERED_COPPER);
                    if (z % 3 == 0) at(x,3,z,side*x > 0 ? SHROOMLIGHT : POLISHED_BASALT);
                }
            }
            case FIRE -> {
                for (int x : new int[]{-10,10}) for (int z : new int[]{-5,5})
                    fill(x,0,z,x,10,z,DEEPSLATE_BRICKS);
                fill(-10,10,-5,10,10,5,DEEPSLATE_TILES);
                fill(side*6-2,3,-3,side*6+2,10,3,WATER);
            }
            case MINE, RADAR -> {
                for (int n = 0; n < 8; n++) {
                    fill(side*(3+n),5+n,-2,side*(3+n),6+n,1,wall);
                    at(side*(3+n),6+n,1,stripe);
                }
            }
            default -> { } // 穹顶和旧车站沿用主体几何
        }
    }

    private void cabin(int index) {
        int x = index == 1 ? 10 : -10, z = index == 2 ? -d + 5 : d - 9;
        fill(x - 2, 0, z - 2, x + 2, 3, z + 2, wall);
        fill(x - 1, 0, z - 1, x + 1, 2, z + 1, voidBlock);
        fill(x - 1, 0, z - 2, x + 1, 2, z + 2, voidBlock);
        fill(x - 2, 2, z, x + 2, 2, z, CYAN_STAINED_GLASS);
        fill(x - 1, 0, z, x + 1, 2, z, voidBlock);
        at(x, 3, z, SEA_LANTERN);
        at(x - 1, 0, z, stripe);
    }

    // 两翼功能区按原用途建造。设备检修口与倒塌方向独立，中央通道和暖灯出口留空。
    private void district() {
        int sign = alternate ? 1 : -1;
        int h = wet ? 9 : 14;
        for (int s : new int[]{1, -1}) {
            int x = s * (w - 4);
            switch (theme) {
                case HOTEL -> {
                    if (wet) {
                        for (int y = 0; y <= 8; y++) {
                            int r = (int) Math.sqrt(81 - y * y);
                            for (int dx = -r; dx <= r; dx++) {
                                int dz = (int) Math.sqrt(r * r - dx * dx);
                                for (int z : new int[]{dz, -dz}) if (y > 2 && (dx * sign < 2 || y < 6))
                                    at(s * 8 + dx, y, z, LIGHT_BLUE_STAINED_GLASS);
                            }
                        }
                    } else {
                        for (int y = 0; y <= 12; y += 4) {
                            fill(x - 3, y + 3, -7, x + 3, y + 3, 7, wall);
                            for (int z = -7; z <= 7; z += 4) fill(x - 3, y, z, x + 3, y + 2, z, stripe);
                            fill(x - 1, y, -7, x + 1, y + 2, 7, voidBlock);
                        }
                        fill(x - 3, 3, -1, x + 3, 3, 1, AIR);
                        fill(x - 2, -1, -4, x + 2, -1, 4, WATER);
                        fill(x - 2, -2, -4, x + 2, -2, 4, wall);
                    }
                }
                case SLUICE, DESAL, TANK, FILTER -> {
                    if (theme == ExpeditionTheme.TANK) silo(x, 1, h);
                    else {
                        trough(x - 2, x + 2, wet || theme != ExpeditionTheme.FILTER ? WATER : MUD);
                        for (int z = -7; z <= 7; z += 3) {
                            fill(x - 3, 0, z, x - 3, 5, z, wall);
                            fill(x + 3, 0, z, x + 3, 5, z, wall);
                            fill(x - 3, 5, z, x + 3, 5, z, stripe);
                        }
                        if (theme == ExpeditionTheme.DESAL) fill(x - 3, 3, -7, x + 3, 4, 7, WHITE_STAINED_GLASS);
                        if (theme == ExpeditionTheme.FILTER) fill(x - 1, -1, -7, x + 1, -1, 7, stripe);
                    }
                    fill(x - 2, 0, sign * s * 5, x + 2, 2, sign * s * 5, stripe);
                }
                case RADAR, RADIO, MONITOR -> {
                    int top = s == sign ? h : 5;
                    fill(x, 0, 0, x, top, 0, wall);
                    for (int k = -3; k <= 3; k++) {
                        at(x + k, top - 1 + k * k / 4, 0, stripe);
                        at(x, top - 1 + k * k / 4, k, stripe);
                    }
                    at(x, top + 1, 0, SEA_LANTERN);
                    if (s == sign) fill(-Math.abs(x), top - 3, 0, Math.abs(x), top - 3, 0, wall);
                    if (theme == ExpeditionTheme.RADIO) for (int z : new int[]{-5,5})
                        fill(x - 3, 4, z, x + 3, 4, z, SPRUCE_PLANKS);
                }
                case WARD, NURSERY -> {
                    if (theme == ExpeditionTheme.WARD && !wet) clinic(x, 0);
                    else for (int z = -7; z <= 7; z += 2) {
                        fill(x - 3, 0, z, x + 3, 0, z, wet ? PRISMARINE_BRICKS : MOSS_BLOCK);
                        fill(x - 3, 1, z, x + 3, 1, z, stripe);
                        fill(x - 3, 5, z, x + 3, 5, z + 1, GLASS);
                        fill(x - 1, 0, z, x + 1, 2, z, voidBlock);
                    }
                    fill(x - 3, 0, s * sign * 3, x + 3, 2, s * sign * 3, voidBlock);
                }
                case TRANSIT, FREIGHT -> {
                    int y = sign == s ? 0 : 4;
                    fill(x - 2, y, -7, x + 2, y + 3, 7, wall);
                    fill(x - 2, y + 2, -6, x + 2, y + 2, 6, stripe);
                    fill(x - 1, y, -7, x + 1, y + 2, 7, voidBlock);
                    fill(x - 2, y, -2, x + 2, y + 2, 0, voidBlock);
                    for (int dx : new int[]{-2, 2}) fill(x + dx, -1, -8, x + dx, y - 1, 8, POLISHED_ANDESITE);
                }
                case REFINERY, GEOTHERMAL, FIRE -> {
                    silo(x, -3, s == sign ? h : 6);
                    fill(x - 1, 0, 6, x + 1, 7, 7, wall);
                    fill(x - 1, 7, -3, x + 1, 7, 6, stripe);
                    if (theme == ExpeditionTheme.GEOTHERMAL) fill(x - 1, 8, 6, x + 1, 8, 7, MAGMA_BLOCK);
                    if (theme == ExpeditionTheme.FIRE) fill(x - 2, 1, 6, x + 2, 2, 7, voidBlock);
                }
                case MINE, DRILL -> {
                    for (int z : new int[]{-5, 5}) for (int dx : new int[]{-3, 3})
                        fill(x + dx, 0, z, x + dx, h, z, wall);
                    fill(x - 3, h, -5, x + 3, h, 5, stripe);
                    for (int k = 0; k <= 3; k++) fill(x-k, 2+k*2, -k, x+k, 3+k*2, k, wall);
                    fill(x, 0, 0, x, h, 0, stripe);
                    if (s == sign) fill(x - 3, 0, -6, x + 3, 2, -5, wall);
                }
                default -> throw new IllegalStateException(theme.name());
            }
        }
        if (wet) {
            fill(-1, 0, -12, 1, 2, d - 7, WATER);
            fill(-12, 0, sign * 4, 12, 2, sign * 4, WATER);
        }
    }

    static RuinPlan.Layout remnant(ExpeditionTheme theme, long seed, boolean wet) {
        var r = new ExpeditionLayout(theme, wet, seed, (seed & 1) != 0);
        r.fill(-4, -1, -3, 4, -1, 3, theme.shell);
        int side = r.alternate ? -3 : 3;
        switch (theme) {
            case DOCK, TRANSIT, FREIGHT, SHIP, FROST -> {
                for (int x : new int[]{-3,3}) r.fill(x,0,-2,x,1,2,theme.stripe);
                r.fill(-3,0,-2,3,1,-2,theme.shell);
                r.fill(side,2,-2,side,4,-2,theme.shell);
            }
            case NURSERY, DESAL, FILTER, FARM, WARD -> {
                for (int z : new int[]{-2,1}) r.fill(-3,0,z,-1,1,z,theme.stripe);
                r.fill(-3,2,-2,-3,2,1,theme.shell);
                r.fill(3,0,-2,3,3,-2,theme.shell);
            }
            case MONITOR, RADAR, RADIO, WIND, SLUICE, SHELTER -> {
                r.fill(side,0,0,side,6,0,theme.shell);
                r.fill(-3,5,0,3,5,0,theme.stripe);
                r.at(side,7,0,SEA_LANTERN);
            }
            case TANK, REFINERY, GEOTHERMAL, FIRE, FOUNDRY, DRILL -> {
                r.fill(-3,0,-2,3,2,-1,theme.shell);
                r.fill(side,0,-1,side,3,1,theme.stripe);
                r.fill(-1,0,-2,1,1,-1,r.voidBlock);
            }
            default -> {
                for (int x : new int[]{-3,3}) r.fill(x,0,-2,x,3,2,theme.shell);
                r.fill(-3,3,-2,3,3,1,theme.stripe);
                r.fill(side,2,0,side,3,2,r.voidBlock);
            }
        }
        r.stock(-2,0,2,theme.cargo,false);
        return r.plan;
    }

    private void trough(int left, int right, Block liquid) {
        fill(left, -2, -7, right, -2, 7, wall);
        fill(left, -1, -7, right, -1, 7, liquid);
    }

    private void silo(int x, int z, int height) {
        for (int i = -3; i <= 3; i++) for (int k = -3; k <= 3; k++) {
            int r = i * i + k * k;
            if (r > 10) continue;
            if (r >= 5) fill(x + i, 0, z + k, x + i, height - 1, z + k, wall);
            at(x + i, height, z + k, stripe);
        }
        fill(x - 1, 0, z + 2, x + 1, 2, z + 3, voidBlock);
    }

    private void clinic(int x, int z) {
        for (int dx : new int[]{-3, 3}) fill(x + dx, 0, z - 5, x + dx, 4, z + 5, wall);
        fill(x - 3, 4, z - 5, x + 3, 4, z + 5, wall);
        fill(x - 2, 0, z, x + 2, 0, z, WHITE_WOOL);
        fill(x - 1, 5, z - 2, x + 1, 5, z + 2, RED_CONCRETE);
        fill(x - 2, 5, z - 1, x + 2, 5, z + 1, RED_CONCRETE);
        fill(x - 3, 1, z + 1, x - 3, 3, z + 3, voidBlock);
    }

    private void underwater() {
        // 大厅两侧各一条独立通水舱道，设备与破损只占局部列。
        for (int x : new int[]{-12, 12}) fill(x, 0, -12, x, 5, 9, wall);
        for (int z = -12; z <= 9; z += 5) fill(-12, 5, z, 12, 5, z, wall);
        fill(-11, 4, -8, -7, 4, 8, CYAN_STAINED_GLASS);
        fill(7, 4, -8, 11, 4, 8, stripe);
        switch (theme) {
            case DOCK -> {
                hull(0, 6, 14, true);
                fill(-12, 0, 2, -12, 3, 6, WATER);
                fill(7, 0, 8, 8, 2, 8, OXIDIZED_COPPER);
            }
            case FARM -> {
                for (int x : new int[]{-5, 5}) {
                    silo(x, 0, 8);
                    for (int z = 0; z < 6; z += 2) fill(x, 0, 8 + z, x, 3, 8 + z, PRISMARINE_BRICKS);
                }
                fill(-12, 0, -7, -12, 2, -4, WATER);
            }
            case WIND -> {
                for (int z = -8; z <= 8; z += 4) fill(-6, 3, z, 6, 3, z, WAXED_COPPER_BLOCK);
                fill(-9, 0, -11, 0, 2, -9, WATER);
                for (int z = -9; z <= 9; z += 3) at(-9, -1, z, SHROOMLIGHT);
            }
            case SHIP -> {
                clinic(-8, 0);
                fill(12, 0, -4, 12, 3, 0, WATER);
                fill(-10, 0, -2, -8, 2, 2, WATER);
            }
            case FOUNDRY -> {
                for (int x : new int[]{-14, 14}) {
                    fill(x - 1, 0, -5, x + 1, 8, 5, POLISHED_BASALT);
                    fill(x, 0, -6, x, 4, 6, WATER);
                    fill(x - 1, 8, -3, x + 1, 8, 3, MAGMA_BLOCK);
                }
                fill(-15, 0, 3, -11, 3, 5, WATER);
            }
            case FROST -> {
                hull(0, 6, 13, true);
                for (int z = -6; z <= 6; z += 4) fill(-11, 3, z, -7, 6, z + 1, PACKED_ICE);
                fill(-12, 0, 4, -12, 2, 7, WATER);
                fill(-5, 0, 13, -3, 3, 13, BLUE_STAINED_GLASS);
            }
            case SHELTER -> {
                for (int x : new int[]{-9, 9}) {
                    for (int dx : new int[]{-3, 3}) fill(x + dx, 0, -13, x + dx, 14, -7, wall);
                    fill(x - 3, 14, -13, x + 3, 14, -7, stripe);
                    fill(x - 2, 0, -13, x + 2, 4, -7, WATER);
                }
                fill(-12, 6, -8, 12, 6, 1, STONE_BRICKS);
                fill(-12, 4, 5, 12, 4, 9, CRACKED_STONE_BRICKS);
                fill(-1, 0, 2, 1, 10, 4, WATER);
            }
        }
        // 设备不得压进潜水主廊或覆盖补给交互面。
        fill(-1, 0, -12, 1, 2, d - 7, WATER);
        fill(-6, 0, 9, 5, 2, 11, WATER);
        fill(-5, 0, -10, 0, 2, -8, WATER);
        fill(0, 0, -12, 6, 2, -12, WATER);
    }

    private void hull(int center, int y, int length, boolean inverted) {
        int width = inverted ? 12 : 4;
        for (int z = -length; z <= length; z++) {
            int r = width - Math.max(0, Math.abs(z) - length + 4) / 2;
            for (int i = 0; i <= 3; i++) {
                int dx = r - i;
                int h = y + (inverted ? i : 3 - i);
                at(center - dx, h, z, wall);
                at(center + dx, h, z, wall);
                if (i == 3) fill(center - dx, h, z, center + dx, h, z, stripe);
            }
        }
    }

    private void shaft(int x) {
        fill(x - 1, 0, -11, x + 1, 15, -9, WATER);
        for (int y = 0; y < 12; y += 3) {
            at(x + 2, y, -12, SHROOMLIGHT);
            at(x - 2, y, -8, SHROOMLIGHT);
        }
    }

    private void vault() {
        // 同一地标可接左舷仓或右侧机房，两种目标房分别从正面和侧面进入。
        int back = -d + 2;
        fill(-7, 0, back, 7, 4, back, wall);
        fill(-7, 0, back + 6, 7, 4, back + 6, wall);
        for (int x : new int[]{-7, 7}) fill(x, 0, back, x, 4, back + 6, wall);
        fill(-7, 4, back, 7, 4, back + 6, wall);
        if (room < 0) {
            fill(-3, 0, back + 6, -1, 2, back + 6, voidBlock);
            fill(2, 0, back + 2, 5, 2, back + 3, stripe);
        } else {
            fill(7, 0, back + 2, 7, 2, back + 4, voidBlock);
            fill(-5, 0, back + 2, -3, 2, back + 4, POLISHED_ANDESITE);
        }
        Block equipment = switch (theme) {
            case DOCK -> WAXED_COPPER_BLOCK;
            case FARM -> wet ? PRISMARINE_BRICKS : HAY_BLOCK;
            case WIND -> OXIDIZED_CUT_COPPER;
            case SHIP, FROST -> WHITE_WOOL;
            case FOUNDRY -> POLISHED_BASALT;
            case SHELTER -> DEEPSLATE_BRICKS;
            default -> stripe;
        };
        fill(-5, 0, back + 1, 5, 1, back + 1, equipment);
        for (int x : new int[]{-5, 0, 5}) at(x, 2, back + 1, stripe);
        at(room * 4, 3, back + 2, SEA_LANTERN);
        stock(room * 4, 0, back + 2, theme.cargo, true);
    }

    private void bunker() {
        // 冒险模式下从地表经双梯通行。完整铺砌侧壁和底板，再挖净空，避免地下进水。
        fill(-8, -6, -26, 8, -1, -12, wall);
        fill(-7, -5, -25, 7, -2, -17, AIR);
        for (int center : new int[]{-4, 4}) {
            for (int i = 0; i < 5; i++) {
                int z = -12 - i;
                fill(center - 1, -i, z, center + 1, 2, z, AIR);
                for (int x = center - 1; x <= center + 1; x++) plan.step(new BlockPos(x, -1 - i, z), Direction.SOUTH);
                at(center - 2, -1 - i, z, SHROOMLIGHT);
            }
            fill(center - 1, -5, -18, center + 1, -2, -17, AIR);
        }
        fill(-2, -5, -23, 2, -2, -20, stripe);
        fill(0, -5, -23, 0, -3, -20, AIR);
        at(room * 5, -2, -23, SEA_LANTERN);
        stock(room * 5, -5, -23, theme.cargo, true);
    }
}
