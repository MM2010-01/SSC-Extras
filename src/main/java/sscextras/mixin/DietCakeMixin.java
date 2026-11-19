package sscextras.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.block.*;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.ActionResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.WorldAccess;
import org.spongepowered.asm.mixin.Mixin;
import sscextras.entities.player.diet.*;

/** Cake feeds through a block interaction, so it needs the same scope at its native bite boundary. */
@Mixin(CakeBlock.class)
public abstract class DietCakeMixin {
    @WrapMethod(method = "tryEat")
    private static ActionResult sscExtras$dietCake(WorldAccess world, BlockPos pos, BlockState state, PlayerEntity player,
                                                  Operation<ActionResult> original) {
        if (!DietConditioning.allowCake(player)) return ActionResult.FAIL;
        try (var meal = new DietMeal(player, DietConditioning.Food.PLANT)) {
            var result = original.call(world, pos, state, player);
            meal.complete();
            return result;
        }
    }
}
