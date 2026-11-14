package sscextras.player;

import io.github.apace100.apoli.component.PowerHolderComponent;
import net.onixary.shapeShifterCurseFabric.event.SSCEvent;
import net.onixary.shapeShifterCurseFabric.player_form.utils.FormUtils;
import net.onixary.shapeShifterCurseFabric.player_form.utils.PlayerFormComponent;
import sscextras.CreatureInstinct;
import sscextras.drake.DrakeBodyPower;
import sscextras.drake.DrakeFeralization;
import sscextras.drake.DrakeSoulbinding;
import sscextras.drake.EarthenDrake;
import sscextras.guardian.GuardianBodyPower;
import sscextras.guardian.RuneboundGuardian;

/** Shared form/load boundary. SSC owns power application and emits both sides' lifecycle events. */
public final class FormLifecycle {
    private FormLifecycle() { }

    public static void register() {
        TrackedComponentSync.include(PlayerFormComponent.COMPONENT, entity -> entity instanceof net.minecraft.entity.player.PlayerEntity);
        TrackedComponentSync.include(PowerHolderComponent.KEY, entity -> entity instanceof net.minecraft.entity.player.PlayerEntity);
        TrackedComponentSync.include(sscextras.guardian.GuardianComponents.KEY, entity -> entity instanceof net.minecraft.entity.player.PlayerEntity);
        SSCEvent.FORM_CHANGE_START.register((player, oldForm, newForm) -> {
            sscextras.diet.NativeDiet.beginChange(player, oldForm, newForm);
            // SSC has already stored newForm here. Always use the event's oldForm for change detection.
            DrakeSoulbinding.formChanged(player, oldForm, newForm);
            if (!FormUtils.isFormEqual(oldForm, newForm)
                    && !(CreatureInstinct.originalBody(oldForm) && CreatureInstinct.originalBody(newForm))) {
                if (!player.getWorld().isClient && ((sscextras.InstinctTarget) PlayerFormComponent.COMPONENT.get(player)).sscExtras$getTarget() != null) {
                    CreatureInstinct.clearTarget(player);
                    PlayerFormComponent.COMPONENT.sync(player);
                }
            }
        });
        SSCEvent.FORM_CHANGE_END.register((player, oldForm, newForm) -> {
            // Same-form reloads still reinstall native powers, so repeat the idempotent physical refresh.
            if (((DrakeFeralization.State)player).sscExtras$feral()) player.calculateDimensions();
            if (player.getWorld().isClient) return;
            sscextras.diet.NativeDiet.endChange(player, oldForm, newForm);
            sscextras.diet.ConditionerItem.refreshAccess(player);
            StoneBodies.refresh(player);
            if (newForm.getFormGroup() == EarthenDrake.GROUP)
                PowerHolderComponent.getPowers(player, DrakeBodyPower.class).forEach(DrakeBodyPower::refreshSize);
            DrakeFeralization.formChanged(player);
            ((sscextras.drake.DrakeRiding.State)player).sscExtras$refreshMountStance();
            if (newForm.getFormGroup() == RuneboundGuardian.GROUP)
                PowerHolderComponent.getPowers(player, GuardianBodyPower.class).forEach(GuardianBodyPower::resize);
        });
    }
}
