package sscextras.client;

import com.google.gson.JsonObject;
import software.bernie.geckolib.cache.object.GeoBone;
import net.minecraft.client.model.ModelPart;
import net.minecraft.client.render.entity.PlayerEntityRenderer;
import net.minecraft.client.render.entity.model.PlayerEntityModel;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.onixary.shapeShifterCurseFabric.render.form_render.DefaultModelAnimationSystem;
import net.onixary.shapeShifterCurseFabric.render.form_render.FormModel;
import net.onixary.shapeShifterCurseFabric.render.form_render.FormRenderer;
import org.joml.Vector3f;
import sscextras.entities.drakes.EarthenDrake;

public final class EarthenDrakeAnimation extends DefaultModelAnimationSystem {
    private int stage;

    @Override public void loadConfig(JsonObject config) {
        super.loadConfig(config);
        stage = config == null ? 0 : config.get("stage").getAsInt();
    }

    @Override public void processAnimation(FormRenderer formRenderer, FormModel model, PlayerEntityRenderer renderer,
            PlayerEntity player, float limbAngle, float limbDistance, float tickDelta, float age, float headYaw, float headPitch) {
        super.processAnimation(formRenderer, model, renderer, player, limbAngle, limbDistance, tickDelta, age, headYaw, headPitch);
        if (sscextras.events.drakes.DrakeSoulbinding.shoeing(player)) {
            // Clear the full articulated pose, including shin/paw offsets from locomotion.
            for (var bone : model.getAnimationProcessor().getRegisteredBones()) {
                bone.setPosX(0); bone.setPosY(0); bone.setPosZ(0);
                bone.setRotX(0); bone.setRotY(0); bone.setRotZ(0);
                bone.setScaleX(1); bone.setScaleY(1); bone.setScaleZ(1);
            }
            if (stage < 3) {
                var body = renderer.getModel();
                copyShoeingPose(model.getCachedGeoBone("bipedLeftArm"), body.leftArm);
                copyShoeingPose(model.getCachedGeoBone("bipedRightArm"), body.rightArm);
                copyShoeingPose(model.getCachedGeoBone("bipedLeftLeg"), body.leftLeg);
                copyShoeingPose(model.getCachedGeoBone("bipedRightLeg"), body.rightLeg);
                var tail = model.getCachedGeoBone("tail_0");
                if (tail != null) tail.setRotX(-MathHelper.HALF_PI);
            } else {
                for (String name : new String[]{"bipedLeftArm", "bipedLeftLeg"}) model.getCachedGeoBone(name).setRotZ(-.28f);
                for (String name : new String[]{"bipedRightArm", "bipedRightLeg"}) model.getCachedGeoBone(name).setRotZ(.28f);
            }
            int paw = sscextras.events.drakes.DrakeSoulbinding.shoeingPaw(player);
            if (stage == 3 && paw >= 0) {
                String limb = "biped" + (paw % 2 == 0 ? "Left" : "Right") + (paw < 2 ? "Arm" : "Leg");
                var bone = model.getCachedGeoBone(limb);
                bone.setRotZ(paw % 2 == 0 ? -.08f : .08f);
            }
            return;
        }
        boolean struggling = sscextras.events.drakes.DrakeSoulbinding.restrained(player);
        float phase = age * .075f;
        float effort = struggling ? Math.max(0, MathHelper.sin(phase)) : 0;
        effort *= effort;
        float pull = struggling ? MathHelper.sin(phase * 2) * effort : 0;
        if (struggling) {
            rotate(model.getCachedGeoBone("bipedHead"), .045f * effort, .10f * pull);
            rotate(model.getCachedGeoBone("bipedLeftArm"), .035f * effort + .025f * pull, 0);
            rotate(model.getCachedGeoBone("bipedRightArm"), .035f * effort - .025f * pull, 0);
        }
        boolean earlyQuadruped = stage < 2 && EarthenDrake.onAllFours(player);
        if (stage == 2) {
            var body = model.getCachedGeoBone("bipedBody");
            anchorHip(model.getCachedGeoBone("bipedLeftLeg"), body);
            anchorHip(model.getCachedGeoBone("bipedRightLeg"), body);
        }
        for (int i = 0; i < 5; i++) {
            var tail = model.getCachedGeoBone("tail_" + i);
            if (tail == null) continue;
            // Authored rearward: translate SSC's downward-tail sway onto the yaw axis.
            tail.setRotY(tail.getRotZ() + (sscextras.events.drakes.DrakeAttention.beingPetted(player)
                    ? sscextras.events.drakes.DrakeAttention.wag(age, i) : 0)
                    + (struggling ? .02f * effort * MathHelper.sin(phase - i * .45f) : 0));
            tail.setRotZ(0);
            if (i == 0 && (stage == 2 || earlyQuadruped)) {
                var body = model.getCachedGeoBone("bipedBody");
                if (body != null) {
                    tail.setPosZ((body.getPivotZ() - tail.getPivotZ()) * MathHelper.sin(body.getRotX()));
                    // Cancel the torso tilt before applying sway, so yaw stays sideways.
                    FormTailPhysics.counterTilt(tail, body);
                }
            }
        }
        var jaw = model.getCachedGeoBone("jaw");
        if (jaw != null) {
            float opening = player.isUsingItem() && player.getActiveItem().isFood()
                    ? .10f + Math.abs(MathHelper.sin(age * 1.4f)) * .12f : .015f + .02f * effort;
            jaw.setRotX(opening);
        }
    }

    public static void poseShoeingBody(PlayerEntityModel<?> model, PlayerEntity player) {
        if (!sscextras.events.drakes.DrakeSoulbinding.shoeing(player)) return;
        int paw = sscextras.events.drakes.DrakeSoulbinding.shoeingPaw(player);
        if (EarthenDrake.stage(player) == 3) {
            posePermanentRestBody(model);
            model.leftArm.roll = paw == 0 ? .08f : .28f;
            model.rightArm.roll = paw == 1 ? -.08f : -.28f;
            model.leftLeg.roll = paw == 2 ? .08f : .28f;
            model.rightLeg.roll = paw == 3 ? -.08f : -.28f;
            model.leftSleeve.copyTransform(model.leftArm); model.rightSleeve.copyTransform(model.rightArm);
            model.leftPants.copyTransform(model.leftLeg); model.rightPants.copyTransform(model.rightLeg);
            return;
        }
        model.head.setPivot(0, 0, 0); model.body.setPivot(0, 0, 0);
        model.leftArm.setPivot(5, 2, 0); model.rightArm.setPivot(-5, 2, 0);
        model.leftLeg.setPivot(1.9f, 12, 0); model.rightLeg.setPivot(-1.9f, 12, 0);
        model.head.pitch = model.head.yaw = model.head.roll = 0;
        model.body.pitch = model.body.yaw = model.body.roll = 0;
        model.leftArm.pitch = -1.35f - (paw == 0 ? .18f : 0);
        model.rightArm.pitch = -1.35f - (paw == 1 ? .18f : 0);
        model.leftArm.yaw = .15f; model.rightArm.yaw = -.15f;
        model.leftArm.roll = model.rightArm.roll = 0;
        model.leftLeg.pitch = -.3f - (paw == 2 ? .55f : 0);
        model.rightLeg.pitch = -.3f - (paw == 3 ? .55f : 0);
        model.leftLeg.yaw = .12f; model.rightLeg.yaw = -.12f;
        model.leftLeg.roll = model.rightLeg.roll = 0;
        model.leftSleeve.copyTransform(model.leftArm); model.rightSleeve.copyTransform(model.rightArm);
        model.leftPants.copyTransform(model.leftLeg); model.rightPants.copyTransform(model.rightLeg);
        model.hat.copyTransform(model.head); model.jacket.copyTransform(model.body);
    }

    // Ritual preview actors have no ticking animation controller. Give them the
    // same rest skeleton used by the permanent form's native animation tracks.
    public static void posePermanentRestBody(PlayerEntityModel<?> model) {
        model.head.setPivot(0, 10.56f, -7.253333f);
        model.body.setPivot(0, 15.893333f, -6.4f);
        model.leftArm.setPivot(3.413333f, 14.442667f, -3.413333f);
        model.rightArm.setPivot(-3.413333f, 14.442667f, -3.413333f);
        model.leftLeg.setPivot(3.157333f, 15.893333f, 5.12f);
        model.rightLeg.setPivot(-3.157333f, 15.893333f, 5.12f);
        for (var part : new ModelPart[]{model.head, model.body, model.leftArm, model.rightArm, model.leftLeg, model.rightLeg})
            part.pitch = part.yaw = part.roll = 0;
        model.body.pitch = MathHelper.HALF_PI;
        model.leftSleeve.copyTransform(model.leftArm); model.rightSleeve.copyTransform(model.rightArm);
        model.leftPants.copyTransform(model.leftLeg); model.rightPants.copyTransform(model.rightLeg);
        model.hat.copyTransform(model.head); model.jacket.copyTransform(model.body);
    }

    public static void poseSoulBody(PlayerEntityModel<?> model, PlayerEntity player, float limbAngle, float limbDistance,
            float age, float yaw, float pitch) {
        int stage = EarthenDrake.stage(player);
        if ((!sscextras.events.drakes.DrakeFeralization.forcedQuadruped(player)
                && (stage < 0 || stage >= 2 || !EarthenDrake.onAllFours(player)))
                || sscextras.events.drakes.DrakeSoulbinding.shoeing(player) || player.isSleeping()) return;
        if (sscextras.entities.player.PlayerStance.genericQuadruped(player)
                && player instanceof dev.kosmx.playerAnim.impl.IAnimatedPlayer animated
                && animated.playerAnimator_getAnimation().isActive()) {
            // Vanilla tilts the head down during swimming even when SSC owns
            // the torso. The renderer now supplies swim aim to the whole rig.
            float swim = player.getLeaningPitch(MathHelper.clamp(age - player.age, 0, 1));
            if (swim > 0) {
                model.head.pitch = pitch * MathHelper.RADIANS_PER_DEGREE * (1 - swim);
                model.hat.copyTransform(model.head);
            }
            // Keep SSC's strides and state blending, but attach the actual hips
            // to the animated pelvis. Native jump/fall clips translate them
            // independently of the torso, leaving a gap when the back tilts.
            for (var leg : new ModelPart[]{model.leftLeg,model.rightLeg}) {
                var hip=TrainerLimbModel.localPoint(model.body,leg==model.leftLeg?2:-2,11,0);
                leg.setPivot(hip.x,hip.y,hip.z);
            }
            model.leftPants.copyTransform(model.leftLeg); model.rightPants.copyTransform(model.rightLeg);
            return;
        }
        poseAllFours(model, limbAngle, limbDistance, age, yaw, pitch);
    }

    public static void poseAllFours(PlayerEntityModel<?> model, float limbAngle, float limbDistance, float age, float yaw, float pitch) {
        float swing = MathHelper.cos(limbAngle * .6662f) * Math.min(.6f, limbDistance) * .75f;
        model.body.setPivot(0, 11, -6);
        model.body.pitch = MathHelper.HALF_PI; model.body.yaw = model.body.roll = 0;
        model.head.setPivot(0, 11, -6);
        model.head.pitch = MathHelper.clamp(pitch, -35, 35) * MathHelper.RADIANS_PER_DEGREE;
        model.head.yaw = MathHelper.clamp(yaw, -50, 50) * MathHelper.RADIANS_PER_DEGREE; model.head.roll = 0;
        model.leftArm.setPivot(5, 11, -4); model.rightArm.setPivot(-5, 11, -4);
        model.leftLeg.setPivot(1.9f, 11, 6); model.rightLeg.setPivot(-1.9f, 11, 6);
        model.leftArm.pitch = swing; model.rightArm.pitch = -swing;
        model.leftLeg.pitch = -swing; model.rightLeg.pitch = swing;
        for (var limb : new ModelPart[]{model.leftArm, model.rightArm, model.leftLeg, model.rightLeg}) limb.yaw = limb.roll = 0;
        model.leftSleeve.copyTransform(model.leftArm); model.rightSleeve.copyTransform(model.rightArm);
        model.leftPants.copyTransform(model.leftLeg); model.rightPants.copyTransform(model.rightLeg);
        model.hat.copyTransform(model.head); model.jacket.copyTransform(model.body);
    }

    private static void copyShoeingPose(GeoBone bone, ModelPart limb) {
        if (bone == null) return;
        bone.setRotX(limb.pitch); bone.setRotY(-limb.yaw); bone.setRotZ(-limb.roll);
    }

    private static void rotate(GeoBone bone, float pitch, float yaw) {
        if (bone == null) return;
        bone.setRotX(bone.getRotX() + pitch);
        bone.setRotY(bone.getRotY() + yaw);
    }

    private static void anchorHip(GeoBone leg, GeoBone body) {
        if (leg == null || body == null) return;
        // Follow the animated pelvis, retaining SSC's native leg swing and state blending.
        float x = leg.getPivotX() - body.getPivotX();
        float y = leg.getPivotY() - body.getPivotY();
        float z = leg.getPivotZ() - body.getPivotZ();
        var hip = new Vector3f(x, y, z - 1).rotateX(body.getRotX()).rotateY(body.getRotY()).rotateZ(body.getRotZ());
        leg.setPosX(body.getPosX() + hip.x - x);
        leg.setPosY(body.getPosY() + hip.y - y);
        leg.setPosZ(body.getPosZ() + hip.z - z);
    }

    @Override public GeoBone processAnimationFirstPerson(GeoBone bone, FormRenderer formRenderer, FormModel model,
            PlayerEntityRenderer renderer, PlayerEntity player, ModelPart arm, ModelPart sleeve) {
        bone = super.processAnimationFirstPerson(bone, formRenderer, model, renderer, player, arm, sleeve);
        if (stage == 3 && bone != null) {
            boolean right = arm == renderer.getModel().rightArm;
            model.translatePositionForBone(right ? rightArmGeoBoneID : leftArmGeoBoneID,
                    new Vec3d(right ? -1.586667 : 1.586667, 12.442667, -3.413333));
            for (String part : new String[]{right ? "@left@_forearm" : "left_forearm",
                    right ? "@left@_front_paw" : "left_front_paw"}) {
                model.setPositionForBone(part, Vec3d.ZERO);
                model.setRotationForBone(part, Vec3d.ZERO);
            }
        }
        return bone;
    }
}
