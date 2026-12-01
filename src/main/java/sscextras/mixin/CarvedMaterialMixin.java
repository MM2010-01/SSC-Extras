package sscextras.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.minecraft.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import sscextras.client.CarvedRendering;
import sscextras.entities.petrification.Petrification;

@Mixin(Petrification.class)
public abstract class CarvedMaterialMixin {
    @ModifyReturnValue(method="replaceTexture",at=@At("RETURN"),remap=false)
    private static boolean carvedStone(boolean original,LivingEntity entity) { return original || CarvedRendering.stone(entity); }
}
