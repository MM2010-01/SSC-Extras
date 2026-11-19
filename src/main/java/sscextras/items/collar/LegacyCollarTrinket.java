package sscextras.items.collar;

import dev.emi.trinkets.api.SlotReference;
import dev.emi.trinkets.api.Trinket;
import dev.emi.trinkets.api.TrinketsApi;
import net.minecraft.entity.LivingEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.server.network.ServerPlayerEntity;

/** Inactive Trinkets slots only trigger recovery; the selected backend owns effects. */
final class LegacyCollarTrinket implements Trinket {
    static void register(CollarItem... collars) {
        var recovery = new LegacyCollarTrinket();
        for (var collar : collars) TrinketsApi.registerTrinket(collar, recovery);
    }

    @Override public void onEquip(ItemStack stack, SlotReference slot, LivingEntity entity) {
        tick(stack, slot, entity);
    }

    @Override public void tick(ItemStack stack, SlotReference slot, LivingEntity entity) {
        if (entity instanceof ServerPlayerEntity player) CollarSlots.recoverLegacy(player);
    }
}
