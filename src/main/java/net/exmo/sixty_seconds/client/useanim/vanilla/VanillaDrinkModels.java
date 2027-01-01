package net.exmo.sixty_seconds.client.useanim.vanilla;

import com.mojang.blaze3d.vertex.PoseStack;
import net.exmo.sixty_seconds.SixtySeconds;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.block.model.ItemOverrides;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ModelEvent;
import net.neoforged.neoforge.client.model.BakedModelWrapper;
import org.jetbrains.annotations.Nullable;

import java.util.Map;

/**
 * 原版药水/蜂蜜瓶的静态立体模型装配：物品栏保留原版 2D 图标，
 * 其它显示场景（手持、掉落、展示框、头顶）切换到本模组提供的立体模型。
 */
@EventBusSubscriber(modid = SixtySeconds.MOD_ID, value = Dist.CLIENT)
public final class VanillaDrinkModels {

    private VanillaDrinkModels() {
    }

    public static ResourceLocation alternativeModelId(VanillaBottleSpec spec) {
        return ResourceLocation.fromNamespaceAndPath(SixtySeconds.MOD_ID, spec.alternativeModelPath());
    }

    @SubscribeEvent
    public static void registerAdditional(ModelEvent.RegisterAdditional event) {
        for (VanillaBottleSpec spec : VanillaBottleSpec.ALL) {
            event.register(ModelResourceLocation.standalone(alternativeModelId(spec)));
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void modifyBakingResult(ModelEvent.ModifyBakingResult event) {
        Map<ModelResourceLocation, BakedModel> models = event.getModels();
        for (VanillaBottleSpec spec : VanillaBottleSpec.ALL) {
            ModelResourceLocation inventory = ModelResourceLocation.inventory(BuiltInRegistries.ITEM.getKey(spec.item()));
            BakedModel original = models.get(inventory);
            BakedModel alternative = models.get(ModelResourceLocation.standalone(alternativeModelId(spec)));
            if (original == null || alternative == null) {
                continue;
            }
            if (spec.item() == Items.POTION) {
                models.put(inventory, new ConditionalPotionModel(original, alternative));
            } else {
                models.put(inventory, new HeldSwapModel(original, alternative));
            }
        }
    }

    /** 非 GUI 场景直接换成附加立体模型，GUI 仍走原版图标。 */
    static final class HeldSwapModel extends BakedModelWrapper<BakedModel> {
        private final BakedModel alternative;

        HeldSwapModel(BakedModel original, BakedModel alternative) {
            super(original);
            this.alternative = alternative;
        }

        @Override
        public BakedModel applyTransform(ItemDisplayContext context, PoseStack poseStack, boolean applyLeftHandTransform) {
            BakedModel chosen = context == ItemDisplayContext.GUI ? originalModel : alternative;
            return chosen.applyTransform(context, poseStack, applyLeftHandTransform);
        }
    }

    /** 药水按内容物区分：只有普通水瓶使用立体模型，其余药水保持原版模型。 */
    static final class ConditionalPotionModel extends BakedModelWrapper<BakedModel> {
        private final BakedModel original;
        private final BakedModel alternative;
        private final ItemOverrides overrides;

        ConditionalPotionModel(BakedModel original, BakedModel alternative) {
            super(original);
            this.original = original;
            this.alternative = alternative;
            this.overrides = new ItemOverrides() {
                @Override
                @Nullable
                public BakedModel resolve(BakedModel model, ItemStack stack, @Nullable ClientLevel level,
                                          @Nullable LivingEntity entity, int seed) {
                    BakedModel resolved = original.getOverrides().resolve(original, stack, level, entity, seed);
                    if (resolved == null) {
                        resolved = original;
                    }
                    if (!VanillaBottleSpec.isDisplayable(stack)) {
                        return resolved;
                    }
                    return resolved == original
                            ? new HeldSwapModel(original, alternative)
                            : new HeldSwapModel(resolved, alternative);
                }
            };
        }

        @Override
        public ItemOverrides getOverrides() {
            return overrides;
        }
    }
}
