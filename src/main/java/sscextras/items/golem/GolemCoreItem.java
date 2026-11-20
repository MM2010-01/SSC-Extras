package sscextras.items.golem;

import net.minecraft.client.item.TooltipContext;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.text.Text;
import net.minecraft.world.World;
import net.onixary.shapeShifterCurseFabric.items.accessory.AccessoryItem;
import sscextras.items.collar.CollarSlots;
import java.util.List;
import sscextras.entities.guardian.GuardianCombat;
import sscextras.entities.guardian.GuardianCores;
import sscextras.entities.guardian.RuneboundGuardian;

public final class GolemCoreItem extends AccessoryItem {
    public GolemCoreItem() { super(new Settings().maxCount(1)); }
    @Override public boolean canEquip(ItemStack stack, LivingEntity entity, SlotData slot) {
        var id = GuardianCores.id(stack);
        return entity instanceof PlayerEntity player && id != null && CollarSlots.isActive(slot)
                && (slot.slot().getPath().equals("core") || slot.slot().getPath().equals("chest/core"))
                && (id.equals(RuneboundGuardian.state(player).loadingCoreId)
                    || sscextras.entities.golem.AbstractGolemForm.hasCore(player) && !GuardianCombat.locked(player)
                        && (player.getWorld().isClient || GuardianCores.valid(player.getServer(), stack)));
    }
    @Override public boolean canUnequip(ItemStack stack, LivingEntity entity, SlotData slot) { return true; }
    public static boolean abandoned(ItemStack stack) { return stack.hasNbt() && stack.getNbt().getBoolean("Abandoned"); }
    @Override public Text getName(ItemStack stack) {
        if (abandoned(stack)) return Text.translatable("item.ssc-extras.abandoned_golem_core");
        return stack.hasNbt() && stack.getNbt().contains("GuardianName")
                ? Text.translatable("item.ssc-extras.named_golem_core", stack.getNbt().getString("GuardianName")) : super.getName(stack);
    }
    @Override public void appendTooltip(ItemStack stack, World world, List<Text> lines, TooltipContext context) {
        lines.add(Text.translatable(abandoned(stack)
                ? "tooltip.ssc-extras.abandoned_golem_core" : "tooltip.ssc-extras.golem_core"));
    }
    @Override public boolean hasGlint(ItemStack stack) { return GuardianCores.id(stack) != null && !abandoned(stack); }
}
