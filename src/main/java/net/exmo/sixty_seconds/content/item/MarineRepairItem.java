package net.exmo.sixty_seconds.content.item;

import net.minecraft.world.item.*;
import net.minecraft.network.chat.Component;
import java.util.List;

public final class MarineRepairItem extends Item {
    private final boolean hatch;
    public MarineRepairItem(boolean hatch) {super(new Item.Properties().stacksTo(16));this.hatch=hatch;}
    public boolean hatch() {return hatch;}
    @Override public void appendHoverText(ItemStack stack,TooltipContext context,List<Component> tooltip,TooltipFlag flag) {
        super.appendHoverText(stack,context,tooltip,flag);
        tooltip.add(Component.translatable(hatch?"sea.repair.hatch_tooltip":"sea.repair.hull_tooltip").withStyle(net.minecraft.ChatFormatting.AQUA));
    }
}
