package sscextras.client;

import net.minecraft.entity.player.PlayerEntity;
import net.onixary.shapeShifterCurseFabric.render.form_render.DefaultModelAnimationSystem;
import sscextras.mixin.FormTailDataAccessor;
import sscextras.mixin.FormTailStateAccessor;
import software.bernie.geckolib.cache.object.GeoBone;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** SSC's existing drag simulation for body rigs that do not use its GeoBone renderer. */
public final class FormTailPhysics {
    public record Drag(float horizontal, float vertical) {
        public static final Drag NONE = new Drag(0, 0);
    }
    private static final DefaultModelAnimationSystem ANIMATION = new DefaultModelAnimationSystem();

    private FormTailPhysics() { }

    /** Keep an attached tail's native sway axes level while its parent torso tilts. */
    public static void counterTilt(GeoBone tail, GeoBone body) {
        if (tail == null || body == null) return;
        var rotation = counterTiltRotation(body.getRotX(),tail.getRotX(),tail.getRotY(),tail.getRotZ());
        tail.setRotX(rotation.x); tail.setRotY(rotation.y); tail.setRotZ(rotation.z);
    }

    /** Native body-child rigs use the same composition to keep turning drag sideways. */
    public static void counterTilt(net.minecraft.client.model.ModelPart tail, float parentPitch) {
        var rotation=counterTiltRotation(parentPitch,tail.pitch,tail.yaw,tail.roll);
        tail.setAngles(rotation.x,rotation.y,rotation.z);
    }
    private static Vector3f counterTiltRotation(float parentPitch,float pitch,float yaw,float roll) {
        return new Quaternionf().rotationX(-parentPitch).rotateZ(roll).rotateY(yaw).rotateX(pitch)
                .getEulerAnglesZYX(new Vector3f());
    }

    /** Aim an authored humanoid tail rearward without detaching it from its hip. */
    public static float quadrupedRestPitch(GeoBone root, GeoBone tip) {
        // Native tails differ: some hang down, others already curl backward.
        // Their saved chain, rather than a fixed quarter-turn, defines the axis.
        float down = root.getPivotY() - tip.getPivotY();
        float back = root.getPivotZ() - tip.getPivotZ();
        return down * down + back * back < .0001f ? (float)Math.PI / 2
                : (float)Math.atan2(down, back);
    }

    public static void quadrupedSway(GeoBone tail, float parentPitch, float restOffset) {
        var rotation = new Quaternionf().rotationX(-parentPitch).rotateY(tail.getRotY())
                .rotateX(parentPitch + restOffset + tail.getRotX()).getEulerAnglesZYX(new Vector3f());
        tail.setRotX(rotation.x);tail.setRotY(rotation.y);tail.setRotZ(rotation.z);
    }

    public static Drag sample(PlayerEntity player, float tickDelta) {
        // SSC 1.10 owns both the cached drag and its per-render integration.
        // These two native hooks only consume the player and tick delta.
        ANIMATION.beforeRender(null, null, null, player, null, null, 0, 0, 0, tickDelta, 0, 0, 0);
        var state = (FormTailDataAccessor) FormTailStateAccessor.sscExtras$tails().get(player);
        var drag = new Drag(state.sscExtras$horizontalDrag(), state.sscExtras$verticalDrag());
        ANIMATION.finishRender(null, null, null, player, null, null, 0, 0, 0, tickDelta, 0, 0, 0);
        return drag;
    }

    public static void reset(PlayerEntity player) { FormTailStateAccessor.sscExtras$tails().setDirtyA(player); }
    public static void clear() { FormTailStateAccessor.sscExtras$tails().clear(); }
}
