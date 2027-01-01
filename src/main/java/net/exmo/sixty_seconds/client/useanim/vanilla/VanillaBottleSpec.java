package net.exmo.sixty_seconds.client.useanim.vanilla;

import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;

import java.util.List;

/**
 * 原版饮品瓶建模/动画规格。当前只包含原版有专用立体外观的物品：
 * {@code minecraft:potion}（仅普通水瓶）与 {@code minecraft:honey_bottle}。
 * <p>液体色、标签色、纹样和器形分段来自原版外观；后续本模组瓶子可在此登记同类规格复用整套渲染。</p>
 */
public record VanillaBottleSpec(
        Item item,
        String modelName,
        Finish finish,
        boolean stoppered,
        int liquidColor,
        int labelColor,
        int inkColor,
        int motif,
        Vessel vessel,
        String loopSound,
        int animationFrames
) {


    /** 原版蜂蜜瓶：宽口圆瓶、软木塞。 */
    public static final VanillaBottleSpec HONEY_BOTTLE = new VanillaBottleSpec(
            Items.HONEY_BOTTLE,
            "honey_bottle",
            Finish.WIDE_MOUTH,
            true,
            15636512,
            16773818,
            10307353,
            8,
            new Vessel(Finish.WIDE_MOUTH, 13, 8, 1, new int[]{12, 1, -15, 9, 12, 1}),
            "itemanim.bottle_honey",
            120
    );

    /** 原版药水瓶（只有水瓶走自定义外观，其它药水保留原版模型与动画）。 */
    public static final VanillaBottleSpec WATER_POTION = new VanillaBottleSpec(
            Items.POTION,
            "potion",
            Finish.MEDICINE_BOTTLE,
            true,
            4552406,
            11725562,
            3038642,
            0,
            new Vessel(Finish.MEDICINE_BOTTLE, 10, 5, 3, new int[]{9, 2, -13, 8, 9, 2}),
            "itemanim.bottle_potion",
            96
    );

    public static final List<VanillaBottleSpec> ALL = List.of(HONEY_BOTTLE, WATER_POTION);

    public VanillaBottleSpec {
        segmentsCheck(vessel);
    }

    private static void segmentsCheck(Vessel vessel) {
        int[] segments = vessel.segments();
        if (segments.length % 2 != 0) {
            throw new IllegalArgumentException("vessel segments must be pairs");
        }
        int negative = 0;
        for (int i = 0; i < segments.length; i += 2) {
            if (segments[i] < 0) {
                negative++;
            }
        }
        if (negative != 1) {
            throw new IllegalArgumentException("vessel must contain exactly one negative width segment");
        }
    }

    /** 返回该物品堆对应的原版瓶规格；空堆、非目标物品或带效果的药水返回 null。 */
    public static VanillaBottleSpec find(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return null;
        }
        if (stack.is(Items.HONEY_BOTTLE)) {
            return HONEY_BOTTLE;
        }
        if (stack.is(Items.POTION) && isPlainWaterPotion(stack)) {
            return WATER_POTION;
        }
        return null;
    }

    /** 静态立体模型是否应替换该物品堆的手持/掉落外观。 */
    public static boolean isDisplayable(ItemStack stack) {
        return find(stack) != null;
    }

    public static boolean isPlainWaterPotion(ItemStack stack) {
        PotionContents contents = stack.get(DataComponents.POTION_CONTENTS);
        return contents != null
                && contents.is(Potions.WATER)
                && contents.customEffects().isEmpty()
                && contents.customColor().isEmpty();
    }

    /** 覆盖原版模型时使用的附加模型路径（assets/sixty_seconds/models/item/vanilla_drink/…）。 */
    public String alternativeModelPath() {
        return "item/vanilla_drink/" + modelName;
    }

    public enum Finish {
        WIDE_MOUTH,
        MEDICINE_BOTTLE
    }

    /**
     * 器形分段：[宽度段, 高度段] 成对；宽度为负数的那一段代表瓶身最宽处所在段。
     */
    public record Vessel(Finish finish, int thickness, int mouthWidth, int neckHeight, int[] segments) {
        public Vessel {
            segments = segments.clone();
        }
    }
}
