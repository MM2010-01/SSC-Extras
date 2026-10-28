package sscextras.mixin;

import net.minecraft.client.model.*;
import net.minecraft.client.render.entity.model.EntityModels;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;

@Mixin(EntityModels.class)
public abstract class TrainerModelMixin {
    // Only the registered player layers opt in; piglins also call the vanilla builder.
    @WrapOperation(method = "getModels", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/render/entity/model/PlayerEntityModel;getTexturedModelData(Lnet/minecraft/client/model/Dilation;Z)Lnet/minecraft/client/model/ModelData;"))
    private static ModelData trainerJoints(Dilation dilation, boolean slim, Operation<ModelData> original) {
        return sscextras.client.bodymorph.BodyMorphModels.add(original.call(dilation, slim), slim);
    }
}
