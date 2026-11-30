package sscextras.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.llamalad7.mixinextras.sugar.Share;
import com.llamalad7.mixinextras.sugar.ref.LocalBooleanRef;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.Identifier;
import net.minecraft.world.World;
import net.onixary.shapeShifterCurseFabric.data.StaticParams;
import net.onixary.shapeShifterCurseFabric.player_form.RegPlayerForms;
import net.onixary.shapeShifterCurseFabric.player_form.utils.FormUtils;
import net.onixary.shapeShifterCurseFabric.player_form.utils.InstinctUtils;
import net.onixary.shapeShifterCurseFabric.player_form.utils.PlayerFormComponent;
import net.onixary.shapeShifterCurseFabric.player_form.utils.TransformManager;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import sscextras.entities.player.instinct.CreatureInstinct;
import sscextras.entities.player.instinct.InstinctTarget;
import sscextras.entities.player.instinct.MoonlightInstinct;
import sscextras.items.collar.Collars;
import sscextras.items.cuffs.MetalCuffs;
import sscextras.entities.drakes.DrakeInstinct;
import sscextras.entities.guardian.RuneboundGuardian;
import sscextras.entities.player.SscTransforms;
import java.util.HashMap;

/** Keep SSC's expiry, per-player locks, threshold, and synchronization loop authoritative. */
@Mixin(value = InstinctUtils.class, remap = false)
public abstract class InstinctTickerMixin {
    @Inject(method = "clearInstinct", at = @At("HEAD"))
    private static void sscExtras$clearTarget(PlayerEntity player, CallbackInfo ci) {
        CreatureInstinct.clearTarget(player);
        ((InstinctTarget) PlayerFormComponent.COMPONENT.get(player)).sscExtras$takeLegacyImmediateEffects();
    }

    @Inject(method = "getBaseInstinctRate", at = @At("RETURN"), cancellable = true)
    private static void sscExtras$baseRate(PlayerEntity player, CallbackInfoReturnable<Float> cir) {
        float base = CreatureInstinct.originalBody(FormUtils.getPlayerForm(player)) ? 0
                : CreatureInstinct.permanentTarget(player) != null
                ? StaticParams.INSTINCT_INCREASE_RATE / CreatureInstinct.PERMANENT_INSTINCT_COST : cir.getReturnValue();
        cir.setReturnValue(Collars.gain(player, base) / CreatureInstinct.progressionCostMultiplier(player));
    }

    @WrapOperation(method = "serverTick", at = @At(value = "INVOKE", target =
            "Lnet/onixary/shapeShifterCurseFabric/player_form/utils/InstinctUtils;getBaseInstinctRate"))
    private static float sscExtras$drainLegacyQueue(PlayerEntity player, Operation<Float> original) {
        var queued = ((InstinctTarget) PlayerFormComponent.COMPONENT.get(player)).sscExtras$takeLegacyImmediateEffects();
        for (int i = 0; i < queued.size(); i++) {
            var effect = queued.getCompound(i);
            InstinctUtils.addInstinctEffect(player, new Identifier("ssc-extras", "legacy_immediate_" + i),
                    effect.getFloat("value"), 1, true);
        }
        return original.call(player);
    }

    @Redirect(method = {"serverTick", "addInstinctEffect"},
            at = @At(value = "INVOKE", target = "Lnet/onixary/shapeShifterCurseFabric/cursed_moon/CursedMoon;isInCursedMoon"))
    private static boolean sscExtras$allowMoonInstinct(World world) {
        return false;
    }

    @WrapOperation(method = "serverTick", at = @At(value = "INVOKE", target =
            "Lnet/onixary/shapeShifterCurseFabric/player_form/utils/InstinctUtils;calcRate(Ljava/util/HashMap;Z)F"))
    private static float sscExtras$scaleEffects(HashMap<Identifier, InstinctUtils.InstinctEffect> effects,
            boolean checkExist, Operation<Float> original, @Local ServerPlayerEntity player) {
        float rate = original.call(effects, checkExist); // Native owns expiry and removal.
        if (effects.isEmpty()) return rate;
        float multiplier = Collars.gain(player, 1);
        if (multiplier != 1) {
            float positive = 0;
            for (var effect : effects.values()) positive += Math.max(0, effect.getValue(false));
            rate += positive * (multiplier - 1);
        }
        return rate / CreatureInstinct.costMultiplier(player);
    }

    @ModifyVariable(method = "serverTick", at = @At(value = "FIELD", opcode = Opcodes.GETSTATIC, ordinal = 1, target =
            "Lnet/onixary/shapeShifterCurseFabric/player_form/utils/InstinctUtils;playerInstinctRate:Ljava/util/HashMap;"), ordinal = 1)
    private static float sscExtras$acceptedRate(float rate, @Local ServerPlayerEntity player,
            @Share("sscExtras$rateChanged") LocalBooleanRef changed) {
        var component = PlayerFormComponent.COMPONENT.get(player);
        if (!InstinctUtils.playerInstinctLock.getOrDefault(player.getUuid(), false) && !SscTransforms.transforming(player)) {
            rate += Collars.instinctRate(player)
                    + (sscextras.items.guardian.GuardianEquipment.instinctRate(player)
                    + RuneboundGuardian.curseInstinctRate(player)
                    + DrakeInstinct.stallGain(player, MoonlightInstinct.rate(player))
                    + sscextras.events.drakes.DrakeSoulbinding.instinctRate(player)) / CreatureInstinct.progressionCostMultiplier(player);
            if (component.instinctValue + rate < StaticParams.INSTINCT_MAX)
                rate += CreatureInstinct.cooldownRate(player, component);
        } else rate = 0;
        var state = (InstinctTarget) component;
        changed.set(state.sscExtras$getAttemptedRate() != rate);
        state.sscExtras$setAttemptedRate(rate);
        // Publish the accepted delta, so native client extrapolation also respects cuffs and caps.
        float next = CreatureInstinct.applyGain(player, component.instinctValue, rate);
        return next == component.instinctValue + rate ? rate : next - component.instinctValue;
    }

    @Inject(method = "serverTick", at = @At(value = "INVOKE", target =
            "Lnet/onixary/shapeShifterCurseFabric/player_form/utils/InstinctUtils;checkThreshold"))
    private static void sscExtras$syncAttemptedRate(MinecraftServer server, CallbackInfo ci,
            @Local ServerPlayerEntity player, @Local(ordinal = 0) float previousRate,
            @Share("sscExtras$rateChanged") LocalBooleanRef changed) {
        var component = PlayerFormComponent.COMPONENT.get(player);
        if (changed.get() && previousRate == component.instinctRate) component.sync();
    }

    @Redirect(method = "addInstinctEffect",
            at = @At(value = "FIELD", opcode = Opcodes.PUTFIELD, ordinal = 0, target =
                    "Lnet/onixary/shapeShifterCurseFabric/player_form/utils/PlayerFormComponent;instinctValue:F"))
    private static void sscExtras$acceptedImmediateGain(PlayerFormComponent component, float nextValue,
            PlayerEntity player, InstinctUtils.InstinctEffect effect, boolean immediate) {
        if (SscTransforms.transforming(player)) return;
        float gain = nextValue - component.instinctValue;
        component.instinctValue = CreatureInstinct.applyGain(player, component.instinctValue,
                Collars.gain(player, gain) / CreatureInstinct.costMultiplier(player));
    }

    @Inject(method = "checkThreshold", at = @At("HEAD"), cancellable = true)
    private static void sscExtras$threshold(ServerPlayerEntity player, float instinctValue, CallbackInfo ci) {
        if (sscextras.entities.player.bodymorph.MoldedDrake.complete(player)
                || (FormUtils.LockInstinct.hasFlag(FormUtils.getPlayerForm(player)) && CreatureInstinct.permanentTarget(player) == null)
                || sscextras.entities.guardian.RuneboundGuardian.stage(player) >= 2
                || InstinctUtils.playerInstinctLock.getOrDefault(player.getUuid(), false)
                || SscTransforms.transforming(player)
                || instinctValue >= StaticParams.INSTINCT_MAX && MetalCuffs.isSuppressing(player)) {
            ci.cancel();
            return;
        }
        var target = CreatureInstinct.permanentTarget(player);
        if (target != null) {
            if (instinctValue >= StaticParams.INSTINCT_MAX)
                target = sscextras.entities.player.SscForms.atStage(FormUtils.getPlayerForm(player).getFormGroup(), 3, player);
            if (instinctValue >= StaticParams.INSTINCT_MAX && player.isAlive()
                    && (!player.isCreative() || Collars.strength(player) > 0) && !player.isSpectator()
                    && target != null && TransformManager.startTransform(player, target, null)) {
                InstinctUtils.clearInstinct(player);
            }
            ci.cancel();
        }
    }
}
