package sscextras.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.entity.player.PlayerEntity;
import net.onixary.shapeShifterCurseFabric.cursed_moon.CursedMoon;
import net.onixary.shapeShifterCurseFabric.player_form.utils.FormUtils;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import sscextras.events.drakes.DrakeSoulbinding;
import sscextras.items.guardian.GuardianEquipment;

@Mixin(value = CursedMoon.class, remap = false)
public abstract class PermanentFormSleepMixin {
    @WrapOperation(method = "serverTick",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/entity/player/PlayerEntity;wakeUp()V", remap = true),
            require = 1, allow = 1)
    private static void sscExtras$allowPermanentSleep(PlayerEntity player, Operation<Void> original) {
        if (!FormUtils.FinalForm.hasFlag(FormUtils.getPlayerForm(player)) && !DrakeSoulbinding.bound(player)
                && sscextras.entities.guardian.RuneboundGuardian.stage(player) < 1
                && !GuardianEquipment.protectsFromCursedMoon(player)
                && !sscextras.entities.player.bodymorph.MoldedDrake.complete(player)) original.call(player);
    }
}
