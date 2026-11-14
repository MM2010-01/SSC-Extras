package sscextras.drake;

import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;

interface FeralBrain extends sscextras.player.PlayerBrain {
    @Override default boolean freeLook() { return true; }
    @Override default boolean independentLook() { return true; }
}
