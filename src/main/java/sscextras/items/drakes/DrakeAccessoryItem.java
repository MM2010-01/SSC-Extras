package sscextras.items.drakes;

import sscextras.items.collar.AccessoryEquipment;
import net.minecraft.client.item.TooltipContext;
import net.minecraft.enchantment.EnchantmentHelper;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.world.World;
import net.onixary.shapeShifterCurseFabric.items.accessory.AccessoryItem;
import sscextras.items.collar.CollarSlots;
import sscextras.items.collar.Collars;
import sscextras.items.collar.CleansedEquipment;
import java.util.List;
import sscextras.entities.drakes.DrakeMounts;
import sscextras.entities.drakes.DrakeRiding;
import sscextras.entities.drakes.EarthenDrake;
import sscextras.entities.player.bodymorph.MoldedDrake;

public class DrakeAccessoryItem extends AccessoryItem {
    public final String group, slot, description;
    public final boolean permanentOnly;

    public DrakeAccessoryItem(String group, String slot, String description, boolean permanentOnly, boolean fireproof) {
        this(group, slot, description, permanentOnly,
                fireproof ? new Settings().maxCount(1).fireproof() : new Settings().maxCount(1));
    }

    protected DrakeAccessoryItem(String group, String slot, String description, boolean permanentOnly, Settings settings) {
        super(settings);
        this.group = group;
        this.slot = slot;
        this.description = description;
        this.permanentOnly = permanentOnly;
    }

    public String activeGroup() { return AccessoryEquipment.backend() == null ? group : ""; }
    public String activeSlot() { return AccessoryEquipment.backend() == null ? slot : curiosSlot(); }

    public String curiosSlot() {
        return switch (slot) {
            case "face" -> sscextras.items.collar.AccessoryEquipment.usesAccessories() ? "face" : "head";
            case "cape" -> "body";
            case "glove" -> "hands";
            case "shoes" -> "feet";
            default -> slot;
        };
    }

    boolean fitsForm(PlayerEntity player) {
        return !permanentOnly || EarthenDrake.traitStage(player) == 3 || MoldedDrake.complete(player);
    }

    @Override public boolean canEquip(ItemStack stack, LivingEntity entity, SlotData data) {
        return entity instanceof PlayerEntity player && CollarSlots.isActive(data)
                && (data.slot().getPath().equals(sscextras.items.collar.AccessoryEquipment.isFlatSlot(data) ? curiosSlot() : group + "/" + slot)
                    || this == DrakeEquipment.CLAW_TIPS && data.slot().getPath().equals(
                            sscextras.items.collar.AccessoryEquipment.isFlatSlot(data) ? "feet" : "feet/shoes"))
                && (!stack.isOf(Items.SADDLE) || DrakeMounts.drake(player) || DrakeRiding.quadruped(player))
                && fitsForm(player);
    }

    @Override public boolean canUnequip(ItemStack stack, LivingEntity entity, SlotData data) {
        return entity instanceof PlayerEntity player && player.isCreative() || !EnchantmentHelper.hasBindingCurse(stack);
    }

    @Override public void onEquip(ItemStack stack, LivingEntity entity, SlotData data) {
        accessoryTick(stack, entity, data);
    }

    @Override public void onUnequip(ItemStack stack, LivingEntity entity, SlotData data) {
        if (!entity.getWorld().isClient && !permanentOnly && entity instanceof PlayerEntity player) {
            DrakeEquipment.clearSetBinding(stack);
            DrakeEquipment.clearSetBinding(DrakeEquipment.equipped(player, DrakeEquipment.REINS));
            DrakeEquipment.clearSetBinding(DrakeEquipment.equipped(player, DrakeEquipment.SADDLE));
        }
    }

    @Override public void inventoryTick(ItemStack stack, World world, Entity entity, int slot, boolean selected) {
        if (!world.isClient && !permanentOnly && entity instanceof PlayerEntity player
                && slot >= 0 && slot < player.getInventory().size() && player.getInventory().getStack(slot) == stack)
            DrakeEquipment.clearSetBinding(stack);
    }

    @Override public void accessoryTick(ItemStack stack, LivingEntity entity, SlotData data) {
        if (!entity.getWorld().isClient && entity instanceof PlayerEntity player && CollarSlots.isActive(data)) {
            DrakeEquipment.tickEquipped(player, stack);
        }
    }

    @Override public void appendTooltip(ItemStack stack, World world, List<Text> tooltip, TooltipContext context) {
        tooltip.add(Text.translatable("tooltip.ssc-extras." + description).formatted(Formatting.GRAY));
        if (this == DrakeEquipment.RIDERS_CHEST)
            tooltip.add(Text.translatable("tooltip.ssc-extras.riders_chest.controls").formatted(Formatting.GRAY));
        if (CleansedEquipment.isCleansed(stack))
            tooltip.add(Text.translatable("tooltip.ssc-extras.cleansed").formatted(Formatting.AQUA));
        if (this == DrakeEquipment.CLAW_TIPS)
            tooltip.add(Text.translatable("tooltip.ssc-extras.netherite_claw_tips_feet").formatted(Formatting.GRAY));
        if (this == DrakeEquipment.BLINDING_REIN) tooltip.add(Text.translatable(BlindingRein.closed(stack)
                ? "tooltip.ssc-extras.blinkers_closed" : "tooltip.ssc-extras.blinkers_open").formatted(Formatting.DARK_PURPLE));
        if (!permanentOnly) tooltip.add(Text.translatable("tooltip.ssc-extras.collar.gain",
                Collars.CURSED.strength(), Collars.CURSED.strength() * 2).formatted(Formatting.GRAY));
        if (permanentOnly) tooltip.add(Text.translatable("tooltip.ssc-extras.drake_permanent").formatted(Formatting.DARK_PURPLE));
        else {
            tooltip.add(Text.translatable("tooltip.ssc-extras.drake_mount_set").formatted(Formatting.GOLD));
            tooltip.add(Text.translatable(CleansedEquipment.isCleansed(stack)
                    ? "tooltip.ssc-extras.drake_mount_set_bonus_cleansed" : "tooltip.ssc-extras.drake_mount_set_bonus")
                    .formatted(Formatting.DARK_PURPLE));
            if (this == DrakeEquipment.SADDLE)
                tooltip.add(Text.translatable("tooltip.ssc-extras.drake_pillager_rider").formatted(Formatting.GRAY));
        }
    }

    @Override public int getEnchantability() { return this == DrakeEquipment.CLAW_TIPS ? 15 : 0; }
    @Override public boolean isEnchantable(ItemStack stack) { return this == DrakeEquipment.CLAW_TIPS; }
}
