package sscextras.collar;

import net.minecraft.client.item.TooltipContext;
import net.minecraft.enchantment.EnchantmentHelper;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.Hand;
import net.minecraft.util.TypedActionResult;
import net.minecraft.world.World;
import net.onixary.shapeShifterCurseFabric.util.Accessory.AccessoryUtils;
import sscextras.drake.DrakeAccessoryItem;
import sscextras.drake.DrakeEquipment;
import sscextras.guardian.GuardianEquipment;
import java.util.List;

public final class CleansingKeyItem extends Item {
    public CleansingKeyItem() { super(new Settings().maxDamage(6)); }

    @Override public TypedActionResult<ItemStack> use(World world, PlayerEntity player, Hand hand) {
        ItemStack key = player.getStackInHand(hand);
        if (!player.isAlive() || player.isSpectator()) return TypedActionResult.pass(key);
        if (world.isClient) return TypedActionResult.success(key);
        return cleanse((ServerPlayerEntity) player, key, hand) == 0
                ? TypedActionResult.pass(key) : TypedActionResult.success(key);
    }

    public static int purgeCursedEquipment(ServerPlayerEntity player) {
        return cleanse(player, null, null);
    }

    private static int cleanse(ServerPlayerEntity player, ItemStack key, Hand hand) {
        if (!player.isAlive() || player.isSpectator()) return 0;
        int removed = 0;
        for (var slot : CollarSlots.includingLegacy(player)) {
            if (release(player, key, hand, slot.io(), slot.group(), "necklace", slot.index())) removed++;
        }
        var io = DrakeEquipment.slots();
        if (io != null) for (String location : GuardianEquipment.LOCATIONS) {
            if (location.equals("necklace")) continue; // Already covered by active/legacy collar slots.
            String group = GuardianEquipment.group(location), name = GuardianEquipment.slot(location);
            var stacks = io.getEntitySlot(player, group, name);
            if (stacks != null) for (int i = 0; i < stacks.size(); i++) {
                if (stacks.get(i).isOf(GuardianEquipment.CUFFS)
                        && release(player, key, hand, io, group, name, i)) removed++;
            }
        }
        if (io != null) for (DrakeAccessoryItem item : new DrakeAccessoryItem[]{DrakeEquipment.REINS, DrakeEquipment.SADDLE}) {
            String group = AccessoryEquipment.backend() == null ? item.group : "";
            String name = AccessoryEquipment.backend() == null ? item.slot : item.curiosSlot();
            var stacks = io.getEntitySlot(player, group, name);
            if (stacks != null) for (int i = 0; i < stacks.size(); i++) {
                if (release(player, key, hand, io, group, name, i)) removed++;
            }
        }
        if (io != null) for (boolean feet : new boolean[]{false, true}) {
            String group = AccessoryEquipment.backend() == null ? feet ? "feet" : "hand" : "";
            String name = AccessoryEquipment.backend() == null ? feet ? "shoes" : "glove" : feet ? "feet" : "hands";
            var stacks = sscextras.drake.DrakeShoes.stacks(player, feet);
            for (int i = 0; i < stacks.size(); i++) if ((stacks.get(i).isOf(DrakeEquipment.SHOES) || stacks.get(i).isOf(sscextras.trainer.QuadrupedalTrainer.MOLD)))
                if (release(player, key, hand, io, group, name, i)) removed++;
        }
        if (io != null) for (var mold : sscextras.bodymorph.BodyMorphs.molds()) {
            if (!mold.usesDefaultProgression()) continue;
            for (var worn : mold.equipped(player))
                if (release(player,key,hand,io,worn.location().activeGroup(),worn.location().activeSlot(),worn.index())) removed++;
        }
        // Include third-party Binding accessories in any native slot after the existing cursed gear.
        if (io != null) {
            var slots = AccessoryEquipment.backend() == null ? io.getEntitySlots(player) : AccessoryEquipment.backend().allSlots(player);
            if (slots != null) for (var entry : slots.entrySet()) for (int i = 0; i < entry.getValue().size(); i++)
                if (release(player, key, hand, io, entry.getKey().getLeft(), entry.getKey().getRight(), i)) removed++;
        }
        for (var slot : EquipmentSlot.values()) {
            if (slot.getType() != EquipmentSlot.Type.ARMOR || !hasUse(key)) continue;
            var stack = player.getEquippedStack(slot);
            if (!EnchantmentHelper.hasBindingCurse(stack)) continue;
            var dropped = stack.copy();
            player.equipStack(slot, ItemStack.EMPTY);
            if (!player.getEquippedStack(slot).isEmpty()) continue;
            player.dropItem(dropped, false);
            spendUse(player, key, hand);
            removed++;
        }
        if (removed == 0) return 0;
        sscextras.trainer.QuadrupedalTrainer.refresh(player);
        player.addStatusEffect(new StatusEffectInstance(Collars.CURSE_CLEANSED, 600, 0, false, false, true));
        player.getInventory().markDirty();
        player.currentScreenHandler.sendContentUpdates();
        player.getWorld().playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.BLOCK_IRON_TRAPDOOR_OPEN, player.getSoundCategory(), .6f, 1.4f);
        return removed;
    }

    private static boolean release(ServerPlayerEntity player, ItemStack key, Hand hand,
            AccessoryUtils.AccessoryIO io, String group, String name, int index) {
        if (!hasUse(key)) return false;
        var stacks = io.getEntitySlot(player, group, name);
        if (stacks == null || index < 0 || index >= stacks.size()) return false;
        ItemStack stack = stacks.get(index);
        if (stack == null || !(CleansedEquipment.eligible(stack) || EnchantmentHelper.hasBindingCurse(stack))) return false;
        if (!AccessoryEquipment.clear(player, io, group, name, index, dropped -> {
            DrakeEquipment.clearSetBinding(dropped);
            if (dropped.getItem() instanceof sscextras.bodymorph.AbstractMoldItem)
                sscextras.bodymorph.AbstractMoldItem.binding(dropped, false);
            player.dropItem(dropped, false);
        })) return false;
        DrakeEquipment.refreshBinding(player);
        spendUse(player, key, hand);
        return true;
    }

    private static boolean hasUse(ItemStack key) {
        return key == null || !key.isEmpty() && key.getDamage() < key.getMaxDamage();
    }

    private static void spendUse(ServerPlayerEntity player, ItemStack key, Hand hand) {
        if (key != null) {
            key.setDamage(key.getDamage() + 1);
            if (key.getDamage() >= key.getMaxDamage()) {
                player.sendToolBreakStatus(hand);
                key.decrement(1);
            }
        }
    }

    @Override public void appendTooltip(ItemStack stack, World world, List<Text> lines, TooltipContext context) {
        lines.add(Text.translatable("tooltip.ssc-extras.cleansing_key.release").formatted(Formatting.GRAY));
        lines.add(Text.translatable("tooltip.ssc-extras.cleansing_key.cleansed").formatted(Formatting.GRAY));
        lines.add(Text.translatable("tooltip.ssc-extras.cleansing_key.smithing").formatted(Formatting.AQUA));
        lines.add(Text.translatable("tooltip.ssc-extras.cleansing_key.uses", stack.getMaxDamage() - stack.getDamage())
                .formatted(Formatting.GRAY));
    }
}
