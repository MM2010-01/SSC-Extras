package sscextras.mixin;

import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;
import net.minecraft.world.World;
import net.onixary.shapeShifterCurseFabric.cursed_moon.CursedMoon;
import net.onixary.shapeShifterCurseFabric.player_form.utils.PlayerFormComponent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import sscextras.events.drakes.DrakeSoulbinding;
import sscextras.entities.guardian.RuneboundGuardian;
import sscextras.entities.player.Announce;
import sscextras.entities.player.SscTransforms;
import sscextras.entities.player.bodymorph.MoldedDrake;
import sscextras.items.guardian.GuardianEquipment;

@Mixin(value = CursedMoon.class, remap = false)
public abstract class DrakeSoulboundMoonMixin {
    // Native moon events are post-action notifications and cannot veto the transformation.
    @Inject(method = "applyStartCursedMoonEffect", at = @At("HEAD"), cancellable = true)
    private static void sscExtras$onMoonrise(World world, PlayerEntity player, CallbackInfo ci) {
        if (!(player instanceof ServerPlayerEntity) || PlayerFormComponent.COMPONENT.get(player).isCursedMoonApplied) return;
        if (DrakeSoulbinding.bound(player) || MoldedDrake.complete(player)) {
            ci.cancel();
        } else if (GuardianEquipment.protectsFromCursedMoon(player)) {
            var state = RuneboundGuardian.state(player);
            long night = Math.floorDiv(world.getTimeOfDay(), 24000L);
            if (state.lastNullifiedMoon != night) {
                state.lastNullifiedMoon = night;
                Announce.formChangeIgnoreInt(player, Text.translatable("message.ssc-extras.guardian.cursed_moon_nullified"));
            }
            ci.cancel();
        }
    }

    @Inject(method = "applyEndCursedMoonEffect", at = @At("HEAD"), cancellable = true)
    private static void sscExtras$onMoonset(World world, PlayerEntity player, CallbackInfo ci) {
        if (!(player instanceof ServerPlayerEntity)) return;
        RuneboundGuardian.state(player).lastNullifiedMoon = Long.MIN_VALUE;
        var component = PlayerFormComponent.COMPONENT.get(player);
        if (!component.isCursedMoonApplied) return;
        if (DrakeSoulbinding.bound(player) || MoldedDrake.complete(player)) {
            ci.cancel();
        } else if (GuardianEquipment.protectsFromCursedMoon(player)) {
            // The set may have been fitted after SSC applied this night's influence.
            SscTransforms.clearMoonInfluence(component);
            component.sync();
            ci.cancel();
        }
    }
}
