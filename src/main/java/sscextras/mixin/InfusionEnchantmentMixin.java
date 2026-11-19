package sscextras.mixin;

import net.minecraft.enchantment.Enchantment;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.LivingEntity;
import net.minecraft.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;
import sscextras.items.infusion.Infusions;

@Mixin(Enchantment.class)
public abstract class InfusionEnchantmentMixin {
    @Redirect(method = "getEquipment", at = @At(value = "INVOKE", target = "Lnet/minecraft/entity/LivingEntity;getEquippedStack(Lnet/minecraft/entity/EquipmentSlot;)Lnet/minecraft/item/ItemStack;"))
    private ItemStack sscExtras$infusedEnchantments(LivingEntity entity, EquipmentSlot slot) {
        return Infusions.enchantmentEquipment(entity, slot);
    }
}
