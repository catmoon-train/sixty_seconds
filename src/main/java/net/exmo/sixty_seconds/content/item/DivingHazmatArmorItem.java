package net.exmo.sixty_seconds.content.item;

import net.minecraft.world.item.*;
import net.minecraft.world.entity.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.network.chat.Component;
import java.util.List;

/** Steel-equivalent armor with its own worn textures; capabilities require the complete sealed suit. */
public final class DivingHazmatArmorItem extends ArmorItem {
    public DivingHazmatArmorItem(ArmorItem.Type type) {super(ArmorMaterials.IRON,type,new Item.Properties().stacksTo(1));}
    @Override public ResourceLocation getArmorTexture(ItemStack stack,Entity entity,EquipmentSlot slot,ArmorMaterial.Layer layer,boolean inner) {
        return ResourceLocation.fromNamespaceAndPath("sixty_seconds","textures/models/armor/diving_hazmat_layer_"+(inner?2:1)+".png");
    }
    @Override public void appendHoverText(ItemStack stack,TooltipContext context,List<Component> tooltip,TooltipFlag flag) {
        super.appendHoverText(stack,context,tooltip,flag);
        tooltip.add(Component.translatable("item.sixty_seconds.diving_hazmat.desc").withStyle(net.minecraft.ChatFormatting.AQUA));
    }
}
