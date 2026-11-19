package sscextras.items.drakes;

import net.minecraft.client.item.TooltipContext;
import sscextras.items.collar.CleansedEquipment;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.world.World;
import sscextras.items.collar.Collars;
import sscextras.items.collar.CollarSlots;
import java.util.List;

public final class DrakeShoesItem extends DrakeAccessoryItem {
    public DrakeShoesItem() {
        super("hand", "glove", "cursed_iron_drake_shoes", false, new Settings().maxDamage(Items.IRON_BOOTS.getMaxDamage()));
    }

    @Override public boolean canEquip(ItemStack stack, LivingEntity entity, SlotData data) {
        String slot = data.slot().getPath();
        return entity instanceof PlayerEntity && CollarSlots.isActive(data)
                && (sscextras.items.collar.AccessoryEquipment.isFlatSlot(data) ? slot.equals("hands") || slot.equals("feet")
                    : slot.equals("hand/glove") || slot.equals("feet/shoes"));
    }

    public static void bind(ItemStack stack) {
        CleansedEquipment.binding(stack, true);
    }

    @Override public ItemStack getDefaultStack() {
        var stack = super.getDefaultStack();
        bind(stack);
        return stack;
    }

    @Override public void onUnequip(ItemStack stack, LivingEntity entity, SlotData data) {
        if (!entity.getWorld().isClient && entity instanceof PlayerEntity player) DrakeEquipment.refreshBinding(player);
    }

    @Override public void appendTooltip(ItemStack stack, World world, List<Text> tooltip, TooltipContext context) {
        tooltip.add(Text.translatable("tooltip.ssc-extras.iron_drake_shoes_durability").formatted(Formatting.GRAY));
        tooltip.add(Text.translatable("tooltip.ssc-extras.iron_drake_shoes_hands").formatted(Formatting.GRAY));
        tooltip.add(Text.translatable("tooltip.ssc-extras.iron_drake_shoes_feet").formatted(Formatting.GRAY));
        tooltip.add(Text.translatable(CleansedEquipment.isCleansed(stack)
                ? "tooltip.ssc-extras.iron_drake_shoes_curse_cleansed" : "tooltip.ssc-extras.iron_drake_shoes_curse")
                .formatted(Formatting.DARK_PURPLE));
        if (CleansedEquipment.isCleansed(stack))
            tooltip.add(Text.translatable("tooltip.ssc-extras.cleansed").formatted(Formatting.AQUA));
        tooltip.add(Text.translatable("tooltip.ssc-extras.collar.gain", Collars.CURSED.strength(), Collars.CURSED.strength() * 2)
                .formatted(Formatting.GRAY));
    }
}
