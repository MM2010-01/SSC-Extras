package sscextras.mixin;

import net.minecraft.client.render.entity.PlayerEntityRenderer;
import net.minecraft.entity.player.PlayerEntity;
import net.onixary.shapeShifterCurseFabric.render.form_render.*;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import sscextras.client.EarthenDrakeAnimation;
import sscextras.client.FormTailPhysics;
import sscextras.entities.player.PlayerStance;

/** Native humanoid tails follow the pelvis onto all fours, including their full geometry. */
@Mixin(value = DefaultModelAnimationSystem.class, remap = false)
public abstract class StanceTailPoseMixin {
    @org.spongepowered.asm.mixin.Unique
    private final java.util.Map<software.bernie.geckolib.cache.object.GeoBone, org.joml.Vector3f> sscExtras$tailRotations = new java.util.IdentityHashMap<>();
    @Inject(method = "processAnimation", at = @At("TAIL"))
    private void levelTail(FormRenderer formRenderer, FormModel model, PlayerEntityRenderer renderer,
            PlayerEntity player, float limbAngle, float limbDistance, float delta, float age,
            float yaw, float pitch, CallbackInfo ci) {
        var animation = (DefaultModelAnimationSystem)(Object)this;
        if (animation instanceof EarthenDrakeAnimation || !PlayerStance.genericQuadruped(player)
                || animation.tailChain == null || !animation.tailChain.canApply(player)) return;
        var body = model.getCachedGeoBone(animation.RM_BodyGeoBoneID);
        if (body == null) return;
        for (var chain : animation.tailChain.chain) {
            if (chain.size() < 2) continue;
            var root = model.getCachedGeoBone(chain.get(0));
            var tip = model.getCachedGeoBone(chain.get(chain.size() - 1));
            if (root == null || tip == null) continue;
            float amount = net.minecraft.util.math.MathHelper.clamp(body.getRotX() / net.minecraft.util.math.MathHelper.HALF_PI, 0, 1);
            float offset = (FormTailPhysics.quadrupedRestPitch(root, tip) - net.minecraft.util.math.MathHelper.HALF_PI) * amount;
            for (var name : chain) {
                var tail = model.getCachedGeoBone(name);
                if (tail == null) continue;
                sscExtras$tailRotations.put(tail, new org.joml.Vector3f(tail.getRotX(), tail.getRotY(), tail.getRotZ()));
                FormTailPhysics.quadrupedSway(tail, body.getRotX() + (tail == root ? 0 : offset), tail == root ? offset : 0);
            }
        }
    }

    @Inject(method = "afterRender", at = @At("TAIL"))
    private void restoreNativeAxes(FormRenderer formRenderer, FormModel model, PlayerEntityRenderer renderer,
            PlayerEntity player, net.minecraft.client.util.math.MatrixStack matrices,
            net.minecraft.client.render.VertexConsumerProvider buffers, int light,
            float limbAngle, float limbDistance, float delta, float age,
            float yaw, float pitch, CallbackInfo ci) {
        sscExtras$tailRotations.forEach((tail, rotation) -> {
            tail.setRotX(rotation.x);tail.setRotY(rotation.y);tail.setRotZ(rotation.z);
        });
        sscExtras$tailRotations.clear();
    }
}
