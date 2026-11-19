package sscextras.mixin;

import sscextras.entities.player.instinct.InstinctTarget;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtList;
import net.minecraft.nbt.NbtElement;
import net.minecraft.util.Identifier;
import net.onixary.shapeShifterCurseFabric.player_form.utils.PlayerFormComponent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = PlayerFormComponent.class, remap = false)
public abstract class InstinctComponentMixin implements InstinctTarget {
    @Unique private Identifier sscExtras$target;
    @Unique private double sscExtras$blockedGain;
    @Unique private float sscExtras$attemptedRate;
    @Unique private NbtList sscExtras$legacyImmediate = new NbtList();

    @Override public float sscExtras$getAttemptedRate() { return sscExtras$attemptedRate; }
    @Override public void sscExtras$setAttemptedRate(float rate) { sscExtras$attemptedRate = rate; }
    @Override public NbtList sscExtras$takeLegacyImmediateEffects() {
        NbtList queued = sscExtras$legacyImmediate;
        sscExtras$legacyImmediate = new NbtList();
        return queued;
    }

    @Override public double sscExtras$getBlockedGain() { return sscExtras$blockedGain; }
    @Override public void sscExtras$addBlockedGain(double amount) { sscExtras$blockedGain += amount; }

    @Override
    public Identifier sscExtras$getTarget() {
        return sscExtras$target;
    }

    @Override
    public void sscExtras$setTarget(Identifier target) {
        sscExtras$target = target;
    }

    @Inject(method = "readFromNbt", at = @At("TAIL"))
    private void sscExtras$read(NbtCompound nbt, CallbackInfo ci) {
        sscExtras$attemptedRate = nbt.getFloat("ssc_extras:attempted_rate");
        sscExtras$legacyImmediate = nbt.getList("ssc_extras:legacy_immediate_effects", NbtElement.COMPOUND_TYPE).copy();
        sscExtras$blockedGain = nbt.getDouble("ssc_extras:blocked_gain");
        sscExtras$target = nbt.contains("ssc_extras:target")
                ? Identifier.tryParse(nbt.getString("ssc_extras:target")) : null;
    }

    @Inject(method = "writeToNbt", at = @At("TAIL"))
    private void sscExtras$write(NbtCompound nbt, CallbackInfo ci) {
        nbt.putDouble("ssc_extras:blocked_gain", sscExtras$blockedGain);
        nbt.putFloat("ssc_extras:attempted_rate", sscExtras$attemptedRate);
        if (!sscExtras$legacyImmediate.isEmpty()) nbt.put("ssc_extras:legacy_immediate_effects", sscExtras$legacyImmediate.copy());
        else nbt.remove("ssc_extras:legacy_immediate_effects");
        if (sscExtras$target != null) {
            nbt.putString("ssc_extras:target", sscExtras$target.toString());
        } else {
            nbt.remove("ssc_extras:target");
        }
    }

    @Inject(method = "clear", at = @At("TAIL"))
    private void sscExtras$clear(CallbackInfo ci) {
        sscExtras$blockedGain = 0;
        sscExtras$attemptedRate = 0;
        sscExtras$legacyImmediate.clear();
        sscExtras$target = null;
    }
}
