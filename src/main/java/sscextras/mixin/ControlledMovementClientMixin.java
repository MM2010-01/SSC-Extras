package sscextras.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.mojang.authlib.GameProfile;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import sscextras.client.ControlledMovement;

@Mixin(ClientPlayerEntity.class)
public abstract class ControlledMovementClientMixin extends AbstractClientPlayerEntity implements ControlledMovement.State {
    @Unique private boolean sscExtras$controlTarget, sscExtras$controlFreeLook;

    protected ControlledMovementClientMixin(ClientWorld world, GameProfile profile) { super(world, profile); }

    public void sscExtras$controlTarget(double x, double y, double z, float yaw, float pitch, boolean onGround, boolean freeLook) {
        if (!isAlive() || hasVehicle() || isLogicalSideForUpdatingMovement()) return;
        freeLook &= !sscextras.entities.player.PlayerControl.independentLook(this);
        sscExtras$controlTarget = true;
        sscExtras$controlFreeLook = freeLook;
        setVelocity(Vec3d.ZERO);
        setOnGround(onGround);
        if (freeLook) { yaw = getYaw(); pitch = getPitch(); }
        // Never interpolate across a discontinuity or a long gap in updates.
        if (squaredDistanceTo(x, y, z) > 64) {
            refreshPositionAndAngles(x, y, z, yaw, pitch);
            bodyTrackingIncrements = 0;
        } else updateTrackedPositionAndAngles(x, y, z, yaw, pitch, 2, true);
    }

    public void sscExtras$clearControlTarget() {
        if (!sscExtras$controlTarget) return;
        sscExtras$controlTarget = sscExtras$controlFreeLook = false;
        bodyTrackingIncrements = 0;
    }

    @Inject(method = "tickMovement", at = @At("HEAD"))
    private void sscExtras$controlledInterpolation(CallbackInfo ci) {
        if (!sscExtras$controlTarget) return;
        if (!isAlive() || hasVehicle()) { sscExtras$clearControlTarget(); return; }
        if (isLogicalSideForUpdatingMovement()) {
            // Complete the last target before returning native input ownership.
            if (bodyTrackingIncrements > 0) {
                setPosition(serverX, serverY, serverZ);
                if (!sscExtras$controlFreeLook) { setYaw((float)serverYaw); setPitch((float)serverPitch); }
            }
            sscExtras$clearControlTarget();
        } else if (sscExtras$controlFreeLook) {
            // Mouse look stays immediate, including between two position snapshots.
            serverYaw = getYaw(); serverPitch = getPitch();
        }
    }

    @ModifyReturnValue(method = "getYaw(F)F", at = @At("RETURN"))
    private float sscExtras$smoothControlledYaw(float original, float delta) {
        return sscExtras$controlTarget && !sscExtras$controlFreeLook && !isLogicalSideForUpdatingMovement()
                ? MathHelper.lerpAngleDegrees(delta, prevYaw, getYaw()) : original;
    }

    @ModifyReturnValue(method = "getPitch(F)F", at = @At("RETURN"))
    private float sscExtras$smoothControlledPitch(float original, float delta) {
        return sscExtras$controlTarget && !sscExtras$controlFreeLook && !isLogicalSideForUpdatingMovement()
                ? MathHelper.lerp(delta, prevPitch, getPitch()) : original;
    }
}
