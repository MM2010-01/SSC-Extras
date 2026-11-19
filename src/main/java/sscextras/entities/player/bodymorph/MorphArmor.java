package sscextras.entities.player.bodymorph;

import net.minecraft.entity.EquipmentSlot;
import net.minecraft.item.ItemStack;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;
import sscextras.entities.player.MentalRequirements;

/** Shared return path for armor that no longer fits the player's active anatomy. */
public final class MorphArmor {
    private MorphArmor() { }

    /** A null reason means the feature allows this slot. Native Morphscale armor always fits. */
    public static boolean rejects(ItemStack stack, String reason) {
        return reason != null && !stack.isEmpty() && !MentalRequirements.morphscaleArmor(stack);
    }

    /** Existing server refreshes call this after resolving their own anatomy/slot policy. */
    public static void returnRejected(ServerPlayerEntity player, EquipmentSlot slot, String reason) {
        if (!player.isAlive() || player.isSpectator()) return;
        var stack = player.getEquippedStack(slot);
        if (!rejects(stack, reason)) return;
        player.equipStack(slot, ItemStack.EMPTY);
        player.getInventory().offerOrDrop(stack);
        player.currentScreenHandler.sendContentUpdates();
        player.sendMessage(Text.translatable(reason), false);
    }
}
