package net.exmo.sixty_seconds.content.item;

import net.exmo.sixty_seconds.component.SixtySecondsStatsComponent;
import net.exmo.sixty_seconds.island.SixtySecondsIslands;
import net.exmo.sixty_seconds.logic.SixtySecondsTechTree;
import net.exmo.sixty_seconds.registry.ModItems;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

import java.util.List;

public final class ShoreItem extends Item {
    public ShoreItem(int nutrition) {
        super(nutrition == 0 ? new Properties().stacksTo(32) : new Properties().stacksTo(16)
                .food(new FoodProperties.Builder().nutrition(nutrition).saturationModifier(0.55F).build()));
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
        lines.add(Component.translatable(getDescriptionId() + ".desc").withStyle(ChatFormatting.GRAY));
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player user, InteractionHand hand) {
        if (this != ModItems.WRECK_LOCATOR.get()) return super.use(level, user, hand);
        ItemStack stack = user.getItemInHand(hand);
        if (!(user instanceof ServerPlayer player)) return InteractionResultHolder.success(stack);
        var team = SixtySecondsTechTree.team(player);
        if (SixtySecondsTechTree.mode(player.serverLevel()) != SixtySecondsTechTree.Mode.OCEAN
                || team == null || !team.unlockedTech.contains("wreck_survey") || player.isSpectator()
                || SixtySecondsStatsComponent.KEY.get(player).downed || player.getCooldowns().isOnCooldown(this))
            return InteractionResultHolder.fail(stack);
        String key = "message.sixty_seconds.locator.";
        if(player.getPersistentData().getLong("60sScannerNoise")>level.getGameTime()) {
            player.displayClientMessage(Component.translatable("sea.play.scanner_noise"),true);
            return InteractionResultHolder.fail(stack);
        }
        if(SixtySecondsIslands.siteSurveyPending(player.serverLevel(),player.blockPosition())) {
            player.displayClientMessage(Component.translatable("message.sixty_seconds.locator.indexing"),true);
            return InteractionResultHolder.fail(stack);
        }
        if (!SixtySecondsTechTree.consume(player, ModItems.SIXTY_SECONDS_BATTERY, 1)) {
            player.displayClientMessage(Component.translatable(key + "power"), true);
            return InteractionResultHolder.fail(stack);
        }
        player.getCooldowns().addCooldown(this, 200);
        var pos = SixtySecondsIslands.nearestRuin(player.serverLevel(), player.blockPosition());
        if (pos == null) player.displayClientMessage(Component.translatable(key + "empty"), true);
        else {
            double dx = pos.getX() - player.getX(), dz = pos.getZ() - player.getZ();
            int octant = Math.floorMod((int) Math.round(Math.atan2(dx, -dz) * 4 / Math.PI), 8);
            long distance = Math.round(Math.hypot(dx, dz) / 32) * 32;
            player.displayClientMessage(Component.translatable(key + "hit", Component.translatable(key + octant), distance), true);
        }
        return InteractionResultHolder.consume(stack);
    }
}
