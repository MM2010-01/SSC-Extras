package sscextras.mixin;

import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.ingame.InventoryScreen;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.onixary.shapeShifterCurseFabric.util.FormTextureUtils;
import org.joml.Quaternionf;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import sscextras.entities.kobold.KoboldMorph;

@Mixin(InventoryScreen.class)
public abstract class KoboldInventoryPreviewMixin {
    @Inject(method="drawEntity(Lnet/minecraft/client/gui/DrawContext;IIILorg/joml/Quaternionf;Lorg/joml/Quaternionf;Lnet/minecraft/entity/LivingEntity;)V",
            at=@At(value="INVOKE",target="Lnet/minecraft/client/util/math/MatrixStack;multiply(Lorg/joml/Quaternionf;)V",shift=At.Shift.AFTER))
    private static void originalBuild(DrawContext context, int x, int y, int size, Quaternionf rotation,
                                      Quaternionf camera, LivingEntity entity, CallbackInfo ci) {
        if (!(entity instanceof PlayerEntity player) || !KoboldMorph.original(FormTextureUtils.getPlayerForm_Render(player))) return;
        int build = KoboldMorph.build(player);
        if (build == KoboldMorph.MAX / 2) return;
        // Pehkui temporarily normalizes the entity's scales inside the inventory preview.
        float width = KoboldMorph.widthFactor(build);
        context.getMatrices().scale(width, KoboldMorph.heightFactor(build), width);
    }
}
