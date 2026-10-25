package sscextras.client.bodymorph;

import net.minecraft.client.model.*;
import net.minecraft.client.render.entity.model.PlayerEntityModel;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.math.MathHelper;
import sscextras.bodymorph.*;
import sscextras.client.TrainerLimbModel;

/** Pads are children of the real hands/feet, never an alternative body or pose owner. */
public final class PawPadDeformation implements BodyMorphDeformation {
    private static final String ROOT = "ssc_magic_pads";
    /** Existing trainer geometry, retained verbatim on its actual paw and toe joints. */
    public static void addTrained(ModelPartData parent,int u,int v,boolean toe) {
        parent.addChild("ssc_trainer_pad",ModelPartBuilder.create().uv(u+4,v+9)
                .cuboid(toe?-.42f:-1.25f,0,toe?-.7f:-1.35f,toe?.84f:2.5f,toe?.16f:.18f,toe?1.4f:2.5f),
                ModelTransform.pivot(0,toe?1.7f:1.8f,toe?-1.5f:0));
    }
    @Override public void add(ModelData data, boolean slim) {
        for (int i = 0; i < 4; i++) {
            boolean arm = i < 2, left = i % 2 == 0;
            String name = (left ? "left" : "right") + (arm ? "_arm" : "_leg");
            int u = arm ? left ? 32 : 40 : left ? 16 : 0, v = left ? 48 : 16;
            float x = arm ? (left ? 1 : -1) * (slim ? .5f : 1) : 0;
            var builder = ModelPartBuilder.create().uv(u + 4, v + 9);
            if (arm) {
                // Vanilla arms run from -2 to 10 in their local frame; legs run 0 to 12.
                builder.cuboid(-1.05f, 6.9f, -2.06f, 2.1f, 1.7f, .09f);
                for (int toe = 0; toe < 3; toe++) builder.cuboid(-1.25f + toe * .87f, 8.8f, -2.06f, .75f, .8f, .09f);
            } else {
                builder.cuboid(-1.05f, 11.98f, -.15f, 2.1f, .06f, 1.85f);
                for (int toe = 0; toe < 3; toe++) builder.cuboid(-1.25f + toe * .87f, 11.98f, -1.65f, .75f, .06f, 1.1f);
            }
            data.getRoot().getChild(name).addChild(ROOT, builder, ModelTransform.pivot(x, 0, 0));
        }
    }
    @Override public void apply(PlayerEntityModel<?> model, PlayerEntity player) {
        var anatomy = BodyAnatomy.resolve(player);
        var roots = new ModelPart[]{model.leftArm, model.rightArm, model.leftLeg, model.rightLeg};
        for (int i = 0; i < roots.length; i++) {
            var root = roots[i]; var view = anatomy.get(BodyParts.PADS.get(i));
            var appearance = BodyPartMaterials.appearance(player, view.definition().id());
            if (sscextras.petrification.Petrification.poseLocked(player)) appearance = BodyMorphState.Appearance.NATURAL;
            if (root.hasChild(ROOT)) {
                var part = root.getChild(ROOT);
                part.visible = view.present() && !view.inherited() && view.shape().equals(PawPads.SHAPE) && !NativeBodySurfaces.ownsLimb(player,BodyParts.PAWS.get(i));
                float growth = view.growth();
                // Grow about the palm/sole, retaining its contact plane and limb transform.
                part.xScale = part.zScale = MathHelper.lerp(growth, .15f, 1);
                part.yScale = i < 2 ? MathHelper.lerp(growth, .15f, 1) : 1;
                part.pivotX = part.getDefaultTransform().pivotX;
                part.pivotY = i < 2 ? 8.2f * (1 - part.yScale) : 0;
                part.pivotZ = i < 2 ? -2.03f * (1 - part.zScale) : 0;
                surface(part, appearance, growth);
            }
            if (root.hasChild("ssc_trainer_paw")) {
                var paw = TrainerLimbModel.joint(root, "paw");
                configure(paw, 1.1f, 1.15f, view.growth(), appearance);
                for (int toe = 0; toe < 3; toe++) configure(TrainerLimbModel.joint(root, "toe" + toe), 1, 1, view.growth(), appearance);
            }
        }
    }
    private static void surface(ModelPart pad, BodyMorphState.Appearance appearance, float progress) {
        var surface = (BodyMorphModels.Surface)(Object)pad;
        surface.sscExtras$appearance(appearance); surface.sscExtras$padTint(tint(progress));
    }
    public static float tint(float progress) { return MathHelper.lerp(MathHelper.clamp(progress, 0, 1), .98f, .72f); }
    /** Used before trainer ground-contact solving as well as after final poses. */
    public static void configure(ModelPart parent, float width, float depth, float progress, BodyMorphState.Appearance appearance) {
        if (!parent.hasChild("ssc_trainer_pad")) return;
        var pad = parent.getChild("ssc_trainer_pad"); float footprint = MathHelper.lerp(MathHelper.clamp(progress, 0, 1), .5f, 1);
        pad.xScale = width * footprint / parent.xScale; pad.zScale = depth * footprint / parent.zScale;
        pad.yScale = MathHelper.lerp(MathHelper.clamp(progress, 0, 1), .04f, 1) / parent.yScale;
        surface(pad, appearance, progress);
    }
}
