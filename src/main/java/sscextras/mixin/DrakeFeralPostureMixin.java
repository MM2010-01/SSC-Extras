package sscextras.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.minecraft.entity.EntityDimensions;
import net.minecraft.entity.EntityPose;
import net.minecraft.entity.player.PlayerEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import sscextras.events.drakes.DrakeFeralization;

@Mixin(PlayerEntity.class)
public abstract class DrakeFeralPostureMixin {
    @ModifyReturnValue(method = "getDimensions", at = @At("RETURN"))
    private EntityDimensions sscExtras$quadrupedSize(EntityDimensions dimensions, EntityPose pose) {
        var player = (PlayerEntity)(Object)this;
        var carved = sscextras.entities.guardian.CarvedBody.of(player);
        if (carved != null && carved.appearance.contains("Species"))
            return EntityDimensions.fixed(carved.appearance.getFloat("Width"), carved.appearance.getFloat("Height"));
        var base = (pose == EntityPose.STANDING || pose == EntityPose.CROUCHING)
                && DrakeFeralization.forcedQuadruped((PlayerEntity)(Object)this)
                ? dimensions.scaled(1, pose == EntityPose.STANDING ? 1.25f / 1.8f : 1.25f / 1.5f) : dimensions;
        float lift = sscextras.entities.player.bodymorph.NeckMorph.eyeLift(player, pose);
        return lift > 0 ? EntityDimensions.changing(base.width, base.height + lift) : base;
    }

    @ModifyReturnValue(method = "getActiveEyeHeight", at = @At("RETURN"))
    private float sscExtras$quadrupedEyes(float height, EntityPose pose, EntityDimensions dimensions) {
        var player = (PlayerEntity)(Object)this;
        var carved = sscextras.entities.guardian.CarvedBody.of(player);
        if (carved != null && carved.appearance.contains("Species")) return carved.appearance.getFloat("Eye");
        float base = (pose == EntityPose.STANDING || pose == EntityPose.CROUCHING)
                && DrakeFeralization.forcedQuadruped(player) ? height * .62f : height;
        return base + sscextras.entities.player.bodymorph.NeckMorph.eyeLift(player, pose);
    }
}
