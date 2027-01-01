package net.exmo.sixty_seconds.client.useanim.vanilla;

/**
 * 原版食物/饮品的第一人称使用动画规格，数据提取自参考实现的动作表与原版物品清单。
 * 每个物品对应：总动画时长、各口时间点、模型尺寸、体素模型（若存在）与音效编号。
 */
public record VanillaFoodSpec(
        int index,
        String itemId,
        int group,
        int frames,
        int ticks,
        double seconds,
        double[] bites,
        int maxBites,
        double width,
        double height,
        double depth,
        int[] colors,
        String action,
        String model,
        String sound
) {

    public VanillaFoodSpec {
        bites = bites == null ? new double[0] : bites.clone();
        colors = colors == null ? new int[0] : colors.clone();
    }

    public int averageColor() {
        return colors.length > 0 ? colors[0] : 0x8A6F4D;
    }
}
