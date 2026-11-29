package sscextras.entities.player;

import io.github.apace100.apoli.component.PowerHolderComponent;
import net.onixary.shapeShifterCurseFabric.event.SSCEvent;
import net.onixary.shapeShifterCurseFabric.player_form.utils.FormUtils;
import net.onixary.shapeShifterCurseFabric.player_form.utils.PlayerFormComponent;
import sscextras.entities.player.instinct.CreatureInstinct;
import sscextras.entities.drakes.DrakeBodyPower;
import sscextras.events.drakes.DrakeFeralization;
import sscextras.events.drakes.DrakeSoulbinding;
import sscextras.entities.drakes.EarthenDrake;
import sscextras.entities.guardian.GuardianBodyPower;
import sscextras.entities.guardian.RuneboundGuardian;

/** Shared form/load boundary. SSC owns power application and emits both sides' lifecycle events. */
public final class FormLifecycle {
    private FormLifecycle() { }

    public static void register() {
        TrackedComponentSync.include(PlayerFormComponent.COMPONENT, entity -> entity instanceof net.minecraft.entity.player.PlayerEntity);
        TrackedComponentSync.include(PowerHolderComponent.KEY, entity -> entity instanceof net.minecraft.entity.player.PlayerEntity);
        TrackedComponentSync.include(sscextras.entities.guardian.GuardianComponents.KEY, entity -> entity instanceof net.minecraft.entity.player.PlayerEntity);
        SSCEvent.FORM_CHANGE_START.register((player, oldForm, newForm) -> {
            sscextras.entities.player.diet.NativeDiet.beginChange(player, oldForm, newForm);
            if (!FormUtils.isFormEqual(oldForm, newForm)
                    && (oldForm == null || oldForm.getFormGroup() == null || oldForm.getFormGroup() != newForm.getFormGroup()))
                sscextras.items.potions.SizePotion.reset(player);
            // SSC has already stored newForm here. Always use the event's oldForm for change detection.
            DrakeSoulbinding.formChanged(player, oldForm, newForm);
            if (!FormUtils.isFormEqual(oldForm, newForm)
                    && !(CreatureInstinct.originalBody(oldForm) && CreatureInstinct.originalBody(newForm))) {
                if (!player.getWorld().isClient && ((sscextras.entities.player.instinct.InstinctTarget) PlayerFormComponent.COMPONENT.get(player)).sscExtras$getTarget() != null) {
                    CreatureInstinct.clearTarget(player);
                    PlayerFormComponent.COMPONENT.sync(player);
                }
            }
        });
        SSCEvent.FORM_CHANGE_END.register((player, oldForm, newForm) -> {
            // Same-form reloads still reinstall native powers, so repeat the idempotent physical refresh.
            if (((DrakeFeralization.State)player).sscExtras$feral()) player.calculateDimensions();
            if (player.getWorld().isClient) return;
            if ((oldForm == RuneboundGuardian.FORMS[2] || oldForm == RuneboundGuardian.FORMS[3])
                    != (newForm == RuneboundGuardian.FORMS[2] || newForm == RuneboundGuardian.FORMS[3]))
                ((net.minecraft.server.world.ServerWorld)player.getWorld()).updateSleepingPlayers();
            sscextras.entities.player.diet.NativeDiet.endChange(player, oldForm, newForm);
            sscextras.items.diet.ConditionerItem.refreshAccess(player);
            StoneBodies.refresh(player);
            if (newForm.getFormGroup() == EarthenDrake.GROUP)
                PowerHolderComponent.getPowers(player, DrakeBodyPower.class).forEach(DrakeBodyPower::refreshSize);
            DrakeFeralization.formChanged(player);
            ((sscextras.entities.drakes.DrakeRiding.State)player).sscExtras$refreshMountStance();
            if (newForm.getFormGroup() == RuneboundGuardian.GROUP)
                PowerHolderComponent.getPowers(player, GuardianBodyPower.class).forEach(GuardianBodyPower::resize);
        });
    }
}
