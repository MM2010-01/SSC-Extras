package sscextras.mixin;

import com.llamalad7.mixinextras.injector.WrapWithCondition;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.world.World;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import sscextras.entities.player.*;

@Mixin(ItemStack.class)
public abstract class MentalItemTickMixin {
    @WrapWithCondition(method = "inventoryTick", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/item/Item;inventoryTick(Lnet/minecraft/item/ItemStack;Lnet/minecraft/world/World;Lnet/minecraft/entity/Entity;IZ)V"))
    private boolean sscExtras$activeEquipmentInt(Item item, ItemStack stack, World world, Entity entity, int slot, boolean selected) {
        if (!(entity instanceof PlayerEntity player) || PlayerMind.permits(player, IntLevel.REGULAR)) return true;
        boolean active = selected;
        if (!active) {
            for (var equipment : EquipmentSlot.values()) {
                if (player.getEquippedStack(equipment) == stack) {
                    active = true;
                    break;
                }
            }
        }
        return !active || PlayerMind.check(player, MentalContext.item(MentalContext.Action.USE, stack)).allowed();
    }
}
