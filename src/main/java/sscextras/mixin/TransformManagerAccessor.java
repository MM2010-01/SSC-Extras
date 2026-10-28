package sscextras.mixin;

import net.minecraft.entity.player.PlayerEntity;
import net.onixary.shapeShifterCurseFabric.player_form.utils.TransformManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** SSC exposes its transition data type, but not the per-player lookup/cancellation entry point. */
@Mixin(value = TransformManager.class, remap = false)
public interface TransformManagerAccessor {
    @Invoker("getPlayerData")
    static TransformManager.PlayerTransformData sscExtras$getPlayerData(PlayerEntity player) {
        throw new AssertionError("Mixin invoker was not applied");
    }
}
