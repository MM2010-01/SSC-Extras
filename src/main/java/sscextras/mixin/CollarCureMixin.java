package sscextras.mixin;

import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.onixary.shapeShifterCurseFabric.ShapeShifterCurseFabric;
import net.onixary.shapeShifterCurseFabric.player_form.RegPlayerForms;
import net.onixary.shapeShifterCurseFabric.player_form.ITransformReason;
import net.onixary.shapeShifterCurseFabric.player_form.utils.FormUtils;
import net.onixary.shapeShifterCurseFabric.player_form.utils.PlayerFormComponent;
import net.onixary.shapeShifterCurseFabric.player_form.utils.TransformRelatedItems;
import net.onixary.shapeShifterCurseFabric.player_form.utils.TransformManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import sscextras.entities.player.instinct.CreatureInstinct;
import sscextras.config.SscExtrasGameRules;
import sscextras.entities.player.SscForms;
import sscextras.entities.player.SscTransforms;

@Mixin(value = TransformRelatedItems.class, remap = false)
public abstract class CollarCureMixin {
    @Inject(method = "OnUseCreativeCure", at = @At("HEAD"))
    private static void sscExtras$clearMoldedDrakeBody(PlayerEntity player, ItemStack stack, CallbackInfo ci) {
        sscextras.items.potions.SizePotion.reset(player);
        if (player instanceof ServerPlayerEntity wearer && sscextras.entities.player.bodymorph.MoldedDrake.active(player)) {
            sscextras.items.trainer.QuadrupedalTrainer.cure(wearer);
            sscextras.entities.player.bodymorph.BodyMorphs.cure(wearer);
        }
    }

    @Inject(method = "OnUseCureFinal", at = @At("HEAD"), cancellable = true)
    private static void sscExtras$revertPermanentForm(PlayerEntity player, ItemStack stack, CallbackInfo ci) {
        sscextras.items.potions.SizePotion.reset(player);
        if (player instanceof ServerPlayerEntity wearer && !sscextras.entities.player.bodymorph.MoldedDrake.complete(player)) {
            sscextras.items.trainer.QuadrupedalTrainer.cure(wearer);
            sscextras.entities.player.bodymorph.BodyMorphs.cure(wearer);
        }
        if (!(player instanceof ServerPlayerEntity serverPlayer)
                || !player.getWorld().getGameRules().getBoolean(SscExtrasGameRules.UNLOCKED_PERMANENT_FORM_REVERSION)) return;
        var form = FormUtils.getPlayerForm(player);
        if (!FormUtils.FinalForm.hasFlag(form) || SscForms.stage(form) != 3
                || !SscForms.hasStage(form.getFormGroup(), 2) || SscTransforms.transforming(player)) return;
        // Native history selects the player's preceding branch before the group's weighted fallback.
        var previous = form.getDefaultPrevForm(player, ITransformReason.ItemReasonBuilder.apply(stack));
        if (SscForms.stage(previous) != 2 || previous.getFormGroup() != form.getFormGroup()
                || !FormUtils.isFormCanUse(player, previous)) return;
        player.sendMessage(Text.translatable("info.shape-shifter-curse.max_form_used_cure_final").formatted(Formatting.GRAY));
        ShapeShifterCurseFabric.ON_TRANSFORM_BY_CURE_FINAL.trigger(serverPlayer);
        ShapeShifterCurseFabric.ON_TRANSFORM_BY_CURE.trigger(serverPlayer);
        var component = PlayerFormComponent.COMPONENT.get(player);
        component.lastTransformByCure = true;
        component.sync();
        TransformManager.startTransform(player, previous, null);
        ci.cancel();
    }

    @Inject(method = "OnUseCure", at = @At("HEAD"), cancellable = true)
    private static void sscExtras$calmInstinct(PlayerEntity player, ItemStack stack, CallbackInfo ci) {
        sscextras.items.potions.SizePotion.reset(player);
        if (!(player instanceof ServerPlayerEntity)) return;
        var form = FormUtils.getPlayerForm(player);
        if (CreatureInstinct.originalBody(form) || CreatureInstinct.permanentTarget(player) != null) {
            var instinct = PlayerFormComponent.COMPONENT.get(player);
            instinct.instinctValue = Math.max(0, instinct.instinctValue - 25);
            PlayerFormComponent.COMPONENT.sync(player);
            player.sendMessage(Text.translatable("info.ssc-extras.inhibitor_calmed_instinct").formatted(Formatting.GRAY));
            ci.cancel();
        }
    }
}
