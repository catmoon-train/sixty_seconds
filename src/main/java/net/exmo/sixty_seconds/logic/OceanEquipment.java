package net.exmo.sixty_seconds.logic;

import net.exmo.sixty_seconds.registry.ModItems;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;

/** One capability definition for pollution, weather and diving; incomplete suits never grant sealing. */
public final class OceanEquipment {
    private OceanEquipment() {}
    public static boolean hybrid(LivingEntity p) {
        if(p.level().dimension()!=net.exmo.sixty_seconds.SixtySeconds.OCEAN_DIMENSION) return false;
        return p.getItemBySlot(EquipmentSlot.HEAD).getItem() instanceof net.exmo.sixty_seconds.content.item.DivingHazmatArmorItem
                && p.getItemBySlot(EquipmentSlot.CHEST).getItem() instanceof net.exmo.sixty_seconds.content.item.DivingHazmatArmorItem
                && p.getItemBySlot(EquipmentSlot.LEGS).getItem() instanceof net.exmo.sixty_seconds.content.item.DivingHazmatArmorItem
                && p.getItemBySlot(EquipmentSlot.FEET).getItem() instanceof net.exmo.sixty_seconds.content.item.DivingHazmatArmorItem;
    }
    public static boolean diving(LivingEntity p) {
        return hybrid(p) || p.getItemBySlot(EquipmentSlot.HEAD).is(ModItems.SIXTY_SECONDS_DIVING_HELMET)
                && p.getItemBySlot(EquipmentSlot.CHEST).is(ModItems.SIXTY_SECONDS_DIVING_CHESTPLATE)
                && p.getItemBySlot(EquipmentSlot.LEGS).is(ModItems.SIXTY_SECONDS_DIVING_LEGGINGS)
                && p.getItemBySlot(EquipmentSlot.FEET).is(ModItems.SIXTY_SECONDS_DIVING_BOOTS);
    }
    public static boolean hazmat(LivingEntity p) {return p.getItemBySlot(EquipmentSlot.CHEST).is(ModItems.SIXTY_SECONDS_HAZMAT_SUIT) || hybrid(p);}
}
