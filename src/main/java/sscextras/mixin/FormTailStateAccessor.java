package sscextras.mixin;

import java.util.UUID;
import net.minecraft.entity.player.PlayerEntity;
import net.onixary.shapeShifterCurseFabric.render.form_render.DefaultModelAnimationSystem;
import net.onixary.shapeShifterCurseFabric.util.util.ICachedDataMap;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(value = DefaultModelAnimationSystem.class, remap = false)
public interface FormTailStateAccessor {
    @Accessor("tailDataMap")
    static ICachedDataMap<UUID, PlayerEntity, ?> sscExtras$tails() { throw new AssertionError(); }
}
