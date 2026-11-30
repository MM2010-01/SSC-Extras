package sscextras.entities.drakes;

import net.minecraft.entity.Entity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.RaycastContext;
import sscextras.entities.player.bodymorph.MoldedDrake;
import sscextras.entities.player.bodymorph.NeckMorph;
import virtuoel.pehkui.util.ScaleUtils;

public final class DrakeView {
    private DrakeView() { }

    /** The molded neck moves the visible head. Mouse look pivots at the player's stance-adjusted eyes. */
    public static Vec3d aimOrigin(Entity entity, float tickDelta, Vec3d eyes) {
        if (entity instanceof PlayerEntity player && (NeckMorph.amount(player) > 0 || MoldedDrake.active(player)))
            return eyes;
        return atHead(entity, tickDelta, eyes);
    }

    public static Vec3d atHead(Entity entity, float tickDelta, Vec3d eyes) {
        if (!(entity instanceof PlayerEntity player) || player.isSleeping()) return eyes;
        if (sscextras.entities.golem.DrakeGolem.is(player)) {
            float body = MathHelper.lerpAngleDegrees(tickDelta, player.prevBodyYaw, player.bodyYaw);
            float head = MathHelper.lerpAngleDegrees(tickDelta, player.prevHeadYaw, player.headYaw);
            var power = sscextras.entities.golem.DrakeGolemBody.get(player);
            var point = sscextras.entities.golem.DrakeGolemRig.eyes(MathHelper.wrapDegrees(head - body), player.getPitch(tickDelta),
                    player.isInSneakingPose(), power != null && power.resting());
            double width = ScaleUtils.getModelWidthScale(player, tickDelta);
            double height = ScaleUtils.getModelHeightScale(player, tickDelta);
            double yaw = Math.toRadians(body);
            return clip(player, eyes, new Vec3d((point.x * Math.cos(yaw) + point.z * Math.sin(yaw)) * width,
                    (1.501 - point.y) * height - player.getEyeHeight(player.getPose()),
                    (point.x * Math.sin(yaw) - point.z * Math.cos(yaw)) * width));
        }
        int stage = EarthenDrake.stage(player);
        int guardian = sscextras.entities.guardian.RuneboundGuardian.stage(player);
        boolean adapted = sscextras.entities.player.PlayerStance.genericQuadruped(player)
                || guardian >= 0 && sscextras.entities.player.PlayerStance.quadrupedal(player);
        float neck = NeckMorph.amount(player);
        if (neck <= 0 && (stage < 0 && !adapted || stage >= 0 && stage < 2 && !EarthenDrake.onAllFours(player))) return eyes;
        double scale = stage == 3 ? 1.5 : 1;
        double width = ScaleUtils.getModelWidthScale(player, tickDelta) / scale;
        double height = ScaleUtils.getModelHeightScale(player, tickDelta) / scale;
        double bodyYaw = Math.toRadians(MathHelper.lerpAngleDegrees(tickDelta, player.prevBodyYaw, player.bodyYaw));
        double yaw = Math.toRadians(MathHelper.lerpAngleDegrees(tickDelta, player.prevHeadYaw, player.headYaw));
        double pitch = Math.toRadians(player.getPitch(tickDelta));
        double pivot = adapted ? guardian == 3 ? 1.043 : .375 : stage == 3 ? .68 : EarthenDrake.onAllFours(player) ? .375 : stage < 0 ? 0 : .1;
        double forward = adapted ? .18 : stage == 3 ? .206 * Math.cos(pitch) + .104 * Math.sin(pitch) : stage < 0 ? 0 : .3;
        float swim = adapted ? 0 : player.isFallFlying() ? 1 : player.getLeaningPitch(tickDelta);
        pivot += neck * MathHelper.lerp(swim, NeckMorph.forward(player), 9) / 16;
        double vertical = stage == 3 ? .104 * (Math.cos(pitch) - 1) - .206 * Math.sin(pitch) : 0;
        Vec3d offset = new Vec3d((-Math.sin(bodyYaw)*pivot-Math.sin(yaw)*forward)*width,
                vertical*height, (Math.cos(bodyYaw)*pivot+Math.cos(yaw)*forward)*width);
        return clip(player, eyes, offset);
    }

    private static Vec3d clip(PlayerEntity player, Vec3d eyes, Vec3d offset) {
        Vec3d head = eyes.add(offset);
        var hit = player.getWorld().raycast(new RaycastContext(eyes, head,
                RaycastContext.ShapeType.VISUAL, RaycastContext.FluidHandling.NONE, player));
        return hit.getType() == HitResult.Type.MISS ? head
                : eyes.add(offset.multiply(Math.max(0, eyes.distanceTo(hit.getPos())-.05) / offset.length()));
    }
}
