package sscextras.entities.golem;

import net.minecraft.util.math.MathHelper;
import org.joml.Matrix3f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** Authored neck/head articulation shared by the visible rig and the camera/interaction origin. */
public final class DrakeGolemRig {
    // Rest-mesh landmarks in blocks. Positive Y points down, negative Z points forward.
    private static final float NECK_Y = .265f, NECK_Z = -.45f;
    private static final float HEAD_Y = -.035f, HEAD_Z = -.87f;
    public static final float EYE_Y = -.17f, EYE_Z = -1.02f;
    public static final float MOUTH_Y = .08f, MOUTH_Z = -1.48f;

    private DrakeGolemRig() { }
    public record Look(Vector3f neck, Vector3f head, Quaternionf aim) { }

    public static Look look(float yaw, float pitch, boolean crouch, boolean resting) {
        float y = MathHelper.clamp(MathHelper.wrapDegrees(yaw), -85, 85) * MathHelper.RADIANS_PER_DEGREE;
        float p = MathHelper.clamp(pitch, -90, 90) * MathHelper.RADIANS_PER_DEGREE;
        // Turn at the shoulder as well as the skull; the short neck previously
        // stayed almost straight while the head reached its restrictive limits.
        var neck = new Vector3f(resting ? .10f : p * .50f + (crouch ? -.07f : 0), resting ? 0 : y * .65f, 0);
        var aim = new Quaternionf().rotationYXZ(resting ? 0 : y, resting ? 0 : p, 0);
        var head = new Matrix3f().rotation(new Quaternionf().rotationZYX(neck.z, neck.y, neck.x).invert().mul(aim))
                .getEulerAnglesZYX(new Vector3f());
        return new Look(neck, head, aim);
    }

    /** Mesh-space eye midpoint: neck (0,.265,-.45), head (0,-.035,-.87), eyes (0,-.17,-1.02). */
    public static Vector3f eyes(float yaw, float pitch, boolean crouch, boolean resting) {
        var look = look(yaw, pitch, crouch, resting);
        var neck = look.neck();
        return new Vector3f(0, HEAD_Y - NECK_Y, HEAD_Z - NECK_Z).rotate(new Quaternionf().rotationZYX(neck.z, neck.y, neck.x))
                .add(0, NECK_Y + (resting ? .25f : crouch ? .125f : 0), NECK_Z)
                .add(new Vector3f(0, EYE_Y - HEAD_Y, EYE_Z - HEAD_Z).rotate(look.aim()));
    }
}
