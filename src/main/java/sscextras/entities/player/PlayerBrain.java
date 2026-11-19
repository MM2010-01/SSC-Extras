package sscextras.entities.player;

import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;

public interface PlayerBrain {
    World world();
    void think();
    Vec3d movement();
    void stop();
    default boolean freeLook() { return false; }
    /** Free camera look while this brain owns the body's facing. Requires freeLook(). */
    default boolean independentLook() { return false; }
    /** Evaluated after the native form change; ordinary controllers retain their existing release policy. */
    default boolean retainOnFormChange() { return false; }
}
