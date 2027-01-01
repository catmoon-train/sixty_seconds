package net.exmo.sixty_seconds.mixin;

import net.exmo.sixty_seconds.client.useanim.vanilla.VanillaBottleSpec;
import net.exmo.sixty_seconds.client.useanim.vanilla.VanillaFoodCatalog;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.UseAnim;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 原版药水/蜂蜜瓶与食物已由本模组的原版物品动画接管并播放动作表配套音效，
 * 这里屏蔽本地玩家使用期间的原版重复声音；服务端与其他玩家不受影响。
 */
@Mixin(LivingEntity.class)
public abstract class VanillaDrinkSoundMixin {

    @Inject(method = "triggerItemUseEffects", at = @At("HEAD"), cancellable = true)
    private void sixtySeconds$muteVanillaDrinkSound(ItemStack stack, int amount, CallbackInfo ci) {
        if (!((Object) this instanceof LocalPlayer)) {
            return;
        }
        if (VanillaFoodCatalog.find(stack) != null) {
            ci.cancel();
            return;
        }
        if (stack.getUseAnimation() == UseAnim.DRINK && VanillaBottleSpec.find(stack) != null) {
            ci.cancel();
        }
    }
}
