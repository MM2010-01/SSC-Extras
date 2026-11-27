package sscextras.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.block.BlockState;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.HungerManager;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import sscextras.entities.guardian.*;

@Mixin(PlayerEntity.class)
public abstract class GuardianPlayerMixin implements sscextras.events.guardian.GuardianCaptureEvent.Passenger {
    @org.spongepowered.asm.mixin.Unique
    private static final net.minecraft.entity.data.TrackedData<Boolean> SSC_EXTRAS_CARRIED =
            net.minecraft.entity.data.DataTracker.registerData(PlayerEntity.class, net.minecraft.entity.data.TrackedDataHandlerRegistry.BOOLEAN);

    @Inject(method = "initDataTracker", at = @At("TAIL"))
    private void sscExtras$initCarry(CallbackInfo ci) {
        ((PlayerEntity)(Object)this).getDataTracker().startTracking(SSC_EXTRAS_CARRIED, false);
    }
    public void sscExtras$guardianCarried(boolean carried) {
        var player = (PlayerEntity)(Object)this;
        player.getDataTracker().set(SSC_EXTRAS_CARRIED, carried);
        player.noClip = carried || player.isSpectator();
    }
    // Vanilla assigns noClip from the first spectator check each tick on both sides.
    @com.llamalad7.mixinextras.injector.ModifyExpressionValue(method = "tick", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/entity/player/PlayerEntity;isSpectator()Z", ordinal = 0))
    private boolean sscExtras$carryCollision(boolean spectator) {
        return spectator || ((PlayerEntity)(Object)this).getDataTracker().get(SSC_EXTRAS_CARRIED);
    }
    @Inject(method = "addExhaustion", at = @At("HEAD"), cancellable = true)
    private void sscExtras$noFoodExhaustion(float amount, CallbackInfo ci) {
        if (sscextras.entities.golem.AbstractGolemForm.usesEnergy((PlayerEntity)(Object)this)) ci.cancel();
    }
    @WrapOperation(method = "attack", at = @At(value = "INVOKE", target = "Lnet/minecraft/entity/Entity;damage(Lnet/minecraft/entity/damage/DamageSource;F)Z"))
    private boolean sscExtras$clawArea(Entity target, net.minecraft.entity.damage.DamageSource source, float amount, Operation<Boolean> original) {
        boolean hit = original.call(target, source, amount);
        if (hit) GuardianCombat.clawSweep((PlayerEntity)(Object)this, target, amount);
        return hit;
    }
    @org.spongepowered.asm.mixin.injection.Redirect(method = "handleFallDamage", at = @At(value = "FIELD", target = "Lnet/minecraft/entity/player/PlayerAbilities;allowFlying:Z"))
    private boolean sscExtras$heavyLanding(net.minecraft.entity.player.PlayerAbilities abilities) {
        var player = (PlayerEntity)(Object)this;
        return RuneboundGuardian.stage(player) >= 2 && !player.isCreative() && !player.isSpectator()
                ? abilities.flying : abilities.allowFlying;
    }
    @Inject(method = "attack", at = @At("HEAD"), cancellable = true)
    private void sscExtras$guardianAttack(Entity target, CallbackInfo ci) {
        PlayerEntity player = (PlayerEntity)(Object)this;
        if (!GuardianCombat.canAttack(player, target)) {
            sscextras.events.farm.FarmDiscipline.protectedAttack(player, target);
            ci.cancel(); return;
        }
        if (GuardianCombat.overdriveClaws(player)) {
            if (player instanceof net.minecraft.server.network.ServerPlayerEntity server) GuardianCombat.clawSwipe(server);
            ci.cancel(); return;
        }
        if (!player.getWorld().isClient && sscextras.entities.golem.AbstractGolemForm.usesEnergy(player)) RuneboundGuardian.state(player).spend(.05);
    }
    @Inject(method = "getBlockBreakingSpeed", at = @At("RETURN"), cancellable = true)
    private void sscExtras$guardianTools(BlockState block, CallbackInfoReturnable<Float> cir) {
        PlayerEntity player = (PlayerEntity)(Object)this;
        ItemStack stack = player.getInventory().main.get(player.getInventory().selectedSlot);
        cir.setReturnValue(GuardianCombat.blockedTool(player, stack) ? 0
                : (float)(cir.getReturnValue() * GuardianCombat.toolEfficiency(player, stack)));
    }
    @Inject(method = "canHarvest", at = @At("HEAD"), cancellable = true)
    private void sscExtras$guardianHarvest(BlockState block, CallbackInfoReturnable<Boolean> cir) {
        PlayerEntity player = (PlayerEntity)(Object)this;
        if (GuardianCombat.blockedTool(player, player.getInventory().main.get(player.getInventory().selectedSlot))) cir.setReturnValue(false);
    }
    @Inject(method = "jump", at = @At("TAIL"))
    private void sscExtras$guardianJump(CallbackInfo ci) {
        PlayerEntity player = (PlayerEntity)(Object)this;
        if (!player.getWorld().isClient && sscextras.entities.golem.AbstractGolemForm.usesEnergy(player)) RuneboundGuardian.state(player).spend(.025);
    }
    @WrapOperation(method = "eatFood", at = @At(value = "INVOKE", target = "Lnet/minecraft/entity/player/HungerManager;eat(Lnet/minecraft/item/Item;Lnet/minecraft/item/ItemStack;)V"))
    private void sscExtras$guardianFood(HungerManager hunger, Item item, ItemStack stack, Operation<Void> original) {
        PlayerEntity player = (PlayerEntity)(Object)this;
        if (sscextras.entities.golem.AbstractGolemForm.usesEnergy(player)) return;
        int stage = RuneboundGuardian.stage(player);
        if (stage < 1) { original.call(hunger, item, stack); return; }
        if (stage >= 2 || item.getFoodComponent() == null) return;
        var state = RuneboundGuardian.state(player);
        var food = item.getFoodComponent();
        state.foodRemainder += food.getHunger() * .5;
        int amount = (int)state.foodRemainder; state.foodRemainder -= amount;
        // Preserve the Guardian's own half-food carry, including saturation on a zero-hunger bite.
        float gain = food.getHunger() * food.getSaturationModifier();
        float saturation = hunger.getSaturationLevel();
        var meal = sscextras.entities.player.diet.DietMeal.current(hunger);
        if (meal != null) {
            var values = meal.adjustValues(amount, gain);
            amount = meal.nutrition(values.hunger()); gain = (float)values.saturation();
        }
        hunger.add(amount, 0);
        hunger.setSaturationLevel(Math.min(hunger.getFoodLevel(), saturation + gain));
    }
}
