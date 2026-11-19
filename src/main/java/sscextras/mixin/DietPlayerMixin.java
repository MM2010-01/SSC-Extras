package sscextras.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.world.World;
import org.spongepowered.asm.mixin.Mixin;
import sscextras.entities.player.diet.*;

@Mixin(PlayerEntity.class)
public abstract class DietPlayerMixin {
    @WrapMethod(method = "eatFood")
    private ItemStack sscExtras$dietMeal(World world, ItemStack stack, Operation<ItemStack> original) {
        var player = (PlayerEntity)(Object)this;
        if (!DietConditioning.allow(player, stack)) return stack;
        try (var meal = new DietMeal(player, stack)) {
            var result = original.call(world, stack);
            meal.complete();
            return result;
        }
    }
}
