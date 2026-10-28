package sscextras.mixin;

import net.minecraft.entity.player.PlayerEntity;
import net.onixary.shapeShifterCurseFabric.form_giving_custom_entity.bat.TransformativeBatEntity;
import net.onixary.shapeShifterCurseFabric.status_effects.BaseTransformativeStatusEffect;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** The bat's legacy attack result already applies exactly one gain through TransformativeMobMixin. */
@Mixin(TransformativeBatEntity.class)
public abstract class TransformativeBatMixin {
    @Redirect(method = "tick", at = @At(value = "INVOKE", target =
            "Lnet/onixary/shapeShifterCurseFabric/form_giving_custom_entity/ITMob;applyStatusByChance", remap = false))
    private void sscExtras$avoidDuplicateContact(float chance, PlayerEntity player, BaseTransformativeStatusEffect effect) { }
}
