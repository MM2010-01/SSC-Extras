package sscextras.events.drakes;

import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;

interface FeralBrain extends sscextras.entities.player.PlayerBrain {
    @Override default boolean freeLook() { return true; }
    @Override default boolean independentLook() { return true; }
}
