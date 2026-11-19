package sscextras.client.bodymorph;

import net.minecraft.client.model.*;
import net.minecraft.client.render.entity.model.PlayerEntityModel;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.math.MathHelper;
import sscextras.entities.player.bodymorph.*;
import sscextras.client.TrainerLimbModel;

/** Pads are children of the real hands/feet, never an alternative body or pose owner. */
public final class PawPadDeformation implements BodyMorphDeformation {
    private static final String ROOT = "ssc_magic_pads";
    public static final java.util.List<String> SURFACES = java.util.List.of("palm", "toe0", "toe1", "toe2");
    /** Bake each pad around its own fixed contact point, so growth never pulls toes into a cluster. */
    public static void addSurface(ModelPartData parent, String name, int u, int v, float x, float y, float z,
                                  float width, float height, float depth) {
        parent.addChild(name, ModelPartBuilder.create().uv(u, v).cuboid(-width / 2, 0, -depth / 2, width, height, depth),
                ModelTransform.pivot(x, y, z));
    }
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
            // Keep even the mold's initial thin pad joined to, and just above, the skin.
            var pads = data.getRoot().getChild(name).addChild(ROOT, ModelPartBuilder.create(),
                    ModelTransform.pivot(x, arm ? 9.999f : 11.999f, 0));
            addSurface(pads, "palm", u + 4, v + 9, 0, 0, .775f, 2.1f, .06f, 1.85f);
            for (int toe = 0; toe < 3; toe++)
                addSurface(pads, "toe" + toe, u + 4, v + 9, -.875f + toe * .87f, 0, -1.1f, .75f, .06f, 1.1f);
        }
    }
    @Override public void apply(PlayerEntityModel<?> model, PlayerEntity player) {
        var anatomy = BodyAnatomy.resolve(player);
        var roots = new ModelPart[]{model.leftArm, model.rightArm, model.leftLeg, model.rightLeg};
        for (int i = 0; i < roots.length; i++) {
            var root = roots[i]; var view = anatomy.get(BodyParts.PADS.get(i));
            var appearance = BodyPartMaterials.appearance(player, view.definition().id());
            if (sscextras.entities.petrification.Petrification.poseLocked(player)) appearance = BodyMorphState.Appearance.NATURAL;
            if (root.hasChild(ROOT)) {
                var part = root.getChild(ROOT);
                part.visible = view.present() && !view.inherited() && view.shape().equals(PawPads.SHAPE) && !NativeBodySurfaces.ownsLimb(player,BodyParts.PAWS.get(i));
                float growth = view.growth();
                part.resetTransform(); part.xScale = part.yScale = part.zScale = 1;
                for (var name : SURFACES) {
                    var pad = part.getChild(name);
                    configureSurface(pad, 1, 1, 1, growth);
                    surface(pad, appearance, growth);
                }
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
    /** The molds' existing footprint/thickness animation, shared by every added pad surface. */
    public static void configureSurface(ModelPart pad, float width, float height, float depth, float progress) {
        float amount = MathHelper.clamp(progress, 0, 1), footprint = MathHelper.lerp(amount, .5f, 1);
        pad.xScale = width * footprint; pad.zScale = depth * footprint;
        pad.yScale = height * MathHelper.lerp(amount, .04f, 1);
    }
    /** Used before trainer ground-contact solving as well as after final poses. */
    public static void configure(ModelPart parent, float width, float depth, float progress, BodyMorphState.Appearance appearance) {
        if (!parent.hasChild("ssc_trainer_pad")) return;
        var pad = parent.getChild("ssc_trainer_pad");
        configureSurface(pad, width / parent.xScale, 1 / parent.yScale, depth / parent.zScale, progress);
        surface(pad, appearance, progress);
    }
}
