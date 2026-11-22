package sscextras.mixin;

import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.renderer.GeoArmorRenderer;
import net.minecraft.entity.player.PlayerEntity;
import net.onixary.shapeShifterCurseFabric.items.armors.MorphScaleArmor;
import net.onixary.shapeShifterCurseFabric.items.armors.NetheriteMorphScaleArmor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import sscextras.entities.drakes.EarthenDrake;

@Mixin(value = GeoArmorRenderer.class, remap = false)
public abstract class DrakeMorphscaleArmorMixin {
    @Inject(method = "applyBaseTransformations", at = @At("TAIL"))
    private void sscExtras$fitDrakeArmor(net.minecraft.client.render.entity.model.BipedEntityModel<?> model,
            CallbackInfo ci) {
        var bones = (GeoArmorRenderer<?>)(Object)this;
        if (!(bones.getCurrentStack().getItem() instanceof MorphScaleArmor
                || bones.getCurrentStack().getItem() instanceof NetheriteMorphScaleArmor)) return;
        // GeckoLib copies native position and rotation but not ModelPart scale.
        // Reset every ornament for this wearer before the anatomical adapters run.
        scale(bones.getHeadBone(), model.head.xScale, model.head.yScale, model.head.zScale);
        scale(bones.getBodyBone(), model.body.xScale, model.body.yScale, model.body.zScale);
        scale(bones.getLeftArmBone(), model.leftArm.xScale, model.leftArm.yScale, model.leftArm.zScale);
        scale(bones.getRightArmBone(), model.rightArm.xScale, model.rightArm.yScale, model.rightArm.zScale);
        scale(bones.getLeftLegBone(), model.leftLeg.xScale, model.leftLeg.yScale, model.leftLeg.zScale);
        scale(bones.getRightLegBone(), model.rightLeg.xScale, model.rightLeg.yScale, model.rightLeg.zScale);
        scale(bones.getLeftBootBone(), model.leftLeg.xScale, model.leftLeg.yScale, model.leftLeg.zScale);
        scale(bones.getRightBootBone(), model.rightLeg.xScale, model.rightLeg.yScale, model.rightLeg.zScale);
        if (bones.getCurrentEntity() instanceof net.minecraft.client.network.AbstractClientPlayerEntity player
                && net.minecraft.client.MinecraftClient.getInstance().getEntityRenderDispatcher().getRenderer(player)
                    instanceof net.minecraft.client.render.entity.PlayerEntityRenderer renderer
                && renderer.getModel() instanceof sscextras.client.KoboldPlayerModel kobold) {
            sscextras.client.KoboldArmorFit.fit(kobold,bones,bones.getCurrentSlot());
            return;
        }
        if (model instanceof sscextras.client.DrakeGolemPlayerModel golem) {
            sscextras.client.DrakeGolemArmorFit.fit(golem, bones, bones.getCurrentSlot());
            return;
        }
        if (bones.getCurrentEntity() instanceof net.minecraft.client.network.AbstractClientPlayerEntity golemPlayer
                && net.minecraft.client.MinecraftClient.getInstance().getEntityRenderDispatcher().getRenderer(golemPlayer)
                        instanceof net.minecraft.client.render.entity.PlayerEntityRenderer golemRenderer
                && golemRenderer.getModel() instanceof sscextras.client.DrakeGolemPlayerModel golem) {
            sscextras.client.DrakeGolemArmorFit.fit(golem, bones, bones.getCurrentSlot());
            return;
        }
        if (bones.getCurrentEntity() instanceof net.minecraft.client.network.AbstractClientPlayerEntity guardianPlayer
                && net.minecraft.client.MinecraftClient.getInstance().getEntityRenderDispatcher().getRenderer(guardianPlayer)
                        instanceof net.minecraft.client.render.entity.PlayerEntityRenderer renderer
                && renderer.getModel() instanceof sscextras.client.GuardianPlayerModel guardian) {
            sscextras.client.GuardianArmorFit.fit(guardian, bones, bones.getCurrentSlot());
            sscextras.client.TrainerArmorFit.fit(guardianPlayer, guardian, bones, bones.getCurrentSlot());
            return;
        }
        if (bones.getCurrentEntity() instanceof net.minecraft.client.network.AbstractClientPlayerEntity wearer
                && net.minecraft.client.MinecraftClient.getInstance().getEntityRenderDispatcher().getRenderer(wearer)
                        instanceof net.minecraft.client.render.entity.PlayerEntityRenderer wearerRenderer)
            sscextras.client.TrainerArmorFit.fit(wearer, wearerRenderer.getModel(), bones, bones.getCurrentSlot());
        if (!(bones.getCurrentEntity() instanceof PlayerEntity player) || EarthenDrake.stage(player) != 3) return;
        switch (bones.getCurrentSlot()) {
            case HEAD -> scale(bones.getHeadBone(), .64f, .38f, .68f);
            case CHEST -> {
                scale(bones.getLeftArmBone(), 1, .85f, 1);
                scale(bones.getRightArmBone(), 1, .85f, 1);
            }
            case LEGS -> {
                scale(bones.getLeftLegBone(), .78f, .65f, .9f);
                scale(bones.getRightLegBone(), .78f, .65f, .9f);
            }
            case FEET -> {
                scale(bones.getLeftBootBone(), .78f, .65f, .9f);
                scale(bones.getRightBootBone(), .78f, .65f, .9f);
            }
            default -> { }
        }
    }

    private static void scale(GeoBone bone, float x, float y, float z) {
        if (bone == null) return;
        bone.setScaleX(x); bone.setScaleY(y); bone.setScaleZ(z);
    }
}
