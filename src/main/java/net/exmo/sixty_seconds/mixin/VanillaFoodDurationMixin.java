package net.exmo.sixty_seconds.mixin;

import net.exmo.sixty_seconds.client.useanim.vanilla.VanillaFoodCatalog;
import net.exmo.sixty_seconds.client.useanim.vanilla.VanillaFoodSpec;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 原版食物使用时长按参考模组的动作表时长覆盖（刻 = (帧数 + 1) / 3），
 * 使第一人称进食动作与音效节奏保持一致；仅作用于已登记的原版食物清单。
 */
@Mixin(ItemStack.class)
public abstract class VanillaFoodDurationMixin {

    @Inject(method = "getUseDuration", at = @At("RETURN"), cancellable = true)
    private void sixtySeconds$overrideVanillaUseDuration(LivingEntity user, CallbackInfoReturnable<Integer> cir) {
        VanillaFoodSpec spec = VanillaFoodCatalog.find((ItemStack) (Object) this);
        if (spec != null) {
            cir.setReturnValue(spec.ticks());
        }
    }
}
