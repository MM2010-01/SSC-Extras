package sscextras.items.collar;

import net.minecraft.enchantment.Enchantment;
import net.minecraft.enchantment.EnchantmentHelper;
import net.minecraft.enchantment.EnchantmentTarget;
import net.minecraft.enchantment.Enchantments;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.item.ItemStack;
import net.minecraft.item.EnchantedBookItem;
import net.minecraft.item.Items;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.util.Identifier;
import sscextras.items.morph.AbstractMoldItem;
import sscextras.items.drakes.DrakeEquipment;
import sscextras.items.guardian.GuardianEquipment;

/** Stack-owned cleansing for inherently cursed equipment. */
public final class CleansedEquipment {
    public static final Enchantment CLEANSED = new Enchantment(Enchantment.Rarity.VERY_RARE,
            EnchantmentTarget.WEARABLE, EquipmentSlot.values()) {
        @Override public boolean isTreasure() { return true; }
        @Override public boolean isAvailableForRandomSelection() { return false; }
        @Override public boolean isAvailableForEnchantedBookOffer() { return false; }
        @Override public boolean isAcceptableItem(ItemStack stack) { return eligible(stack); }
        @Override protected boolean canAccept(Enchantment other) {
            return other != Enchantments.BINDING_CURSE && super.canAccept(other);
        }
    };

    private CleansedEquipment() { }

    public static boolean eligible(ItemStack stack) {
        return !stack.isEmpty() && (stack.isOf(Collars.CURSED) || stack.isOf(Collars.TAMING)
                || stack.getItem() instanceof AbstractMoldItem || stack.getItem() instanceof sscextras.items.goggles.HypnoGoggles
                || DrakeEquipment.isReins(stack)
                || stack.isOf(DrakeEquipment.SADDLE) || stack.isOf(DrakeEquipment.SHOES)
                || stack.isOf(GuardianEquipment.COLLAR) || stack.isOf(GuardianEquipment.CUFFS));
    }

    public static boolean isCleansed(ItemStack stack) {
        return !stack.isEmpty() && EnchantmentHelper.getLevel(CLEANSED, stack) > 0;
    }

    /** Mutates only cleansing and Binding; all other item data/enchantments are retained. */
    public static void cleanse(ItemStack stack) {
        if (!eligible(stack)) return;
        if (!isCleansed(stack)) stack.addEnchantment(CLEANSED, 1);
        binding(stack, false);
    }

    /** Shared inherent Binding refresh; cleansing always wins over a request to bind. */
    public static void binding(ItemStack stack, boolean bound) {
        if (stack.isEmpty()) return;
        bound &= !isCleansed(stack);
        if (bound) {
            if (!EnchantmentHelper.hasBindingCurse(stack)) stack.addEnchantment(Enchantments.BINDING_CURSE, 1);
        } else {
            removeBinding(stack.getEnchantments());
            if (stack.getEnchantments().isEmpty()) stack.removeSubNbt(ItemStack.ENCHANTMENTS_KEY);
            if (stack.isOf(Items.ENCHANTED_BOOK)) removeBinding(EnchantedBookItem.getEnchantmentNbt(stack));
        }
    }

    /** Includes a book's stored enchantment for smithing; worn-item checks use vanilla Binding. */
    public static boolean hasBinding(ItemStack stack) {
        return EnchantmentHelper.hasBindingCurse(stack)
                || EnchantmentHelper.get(stack).getOrDefault(Enchantments.BINDING_CURSE, 0) > 0;
    }

    private static void removeBinding(net.minecraft.nbt.NbtList enchantments) {
        var id = Registries.ENCHANTMENT.getId(Enchantments.BINDING_CURSE);
        for (int i = enchantments.size() - 1; i >= 0; i--)
            if (id.equals(EnchantmentHelper.getIdFromNbt(enchantments.getCompound(i)))) enchantments.remove(i);
    }

    public static void register() {
        Registry.register(Registries.ENCHANTMENT, new Identifier("ssc-extras", "cleansed"), CLEANSED);
        Registry.register(Registries.RECIPE_SERIALIZER, new Identifier("ssc-extras", "equipment_cleansing"),
                EquipmentCleansingRecipe.SERIALIZER);
    }
}
