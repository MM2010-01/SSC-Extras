package sscextras.mixin;

import net.minecraft.client.model.ModelPart;
import net.minecraft.client.util.math.MatrixStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.*;
import sscextras.client.TrainerLimbModel;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;

/** Oculus 1.8 / Embeddium 0.3 cached traversal bypasses ModelPart.renderCuboids. */
@Pseudo
@Mixin(targets="me.jellysquid.mods.sodium.client.render.immediate.model.EntityRenderer", remap=false)
public abstract class TrainerOptimizedPartMixin {
    @Inject(method="render",at=@At("HEAD"),cancellable=true,require=0)
    private static void trainerArmorSurface(MatrixStack matrices,@Coerce Object writer,ModelPart part,
            int light,int overlay,int color,org.spongepowered.asm.mixin.injection.callback.CallbackInfo ci) {
        if(((sscextras.client.bodymorph.BodyMorphModels.Surface)(Object)part).sscExtras$renderMaterial(matrices,light,overlay,
                (color&255)/255f,((color>>>8)&255)/255f,((color>>>16)&255)/255f,((color>>>24)&255)/255f)){ci.cancel();return;}
        // VertexBufferWriter.of/tryOf retain the original VertexConsumer object.
        if(writer instanceof net.minecraft.client.render.VertexConsumer vertices
                &&((sscextras.client.TrainerArmorFit.Part)(Object)part).sscExtras$renderArmor(matrices,vertices,light,overlay,
                    (color&255)/255f,((color>>>8)&255)/255f,((color>>>16)&255)/255f,((color>>>24)&255)/255f))ci.cancel();
    }
    @ModifyExpressionValue(method="render", at=@At(value="INVOKE",
            target="Lme/jellysquid/mods/sodium/client/render/immediate/model/ModelPartData;isHidden()Z"), require=0)
    private static boolean trainerOriginalCuboids(boolean hidden, MatrixStack matrices, @Coerce Object writer,
            ModelPart part, int light, int overlay, int color) {
        // SSC resets skip-draw between its skin passes; FirstPerson also owns an
        // isHidden implementation. Anatomical ownership survives both boundaries.
        return hidden || ((sscextras.client.bodymorph.BodyMorphModels.Surface)(Object)part).sscExtras$reshaped();
    }
    @ModifyVariable(method="render", at=@At("HEAD"), argsOnly=true, ordinal=2, require=0)
    private static int trainerPadColor(int color, MatrixStack matrices, @Coerce Object writer,
            ModelPart part, int light, int overlay, int originalColor) {
        float tint=((sscextras.client.bodymorph.BodyMorphModels.Surface)(Object)part).sscExtras$padTint();
        if (tint==1) return color;
        return color & 0xff000000 | (int)((color & 255)*tint)
                | (int)(((color >>> 8)&255)*tint)<<8 | (int)(((color >>> 16)&255)*tint)<<16;
    }
}
