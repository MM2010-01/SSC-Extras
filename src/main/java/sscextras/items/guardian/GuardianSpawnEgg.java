package sscextras.items.guardian;

import net.minecraft.block.BlockState;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import sscextras.blocks.pedestal.GuardianOffering;
import sscextras.blocks.pedestal.GuardianPedestal;
import sscextras.entities.guardian.GuardianCores;
import sscextras.entities.guardian.GuardianShellEntity;
import sscextras.entities.guardian.RuneboundGuardian;
import sscextras.items.golem.PedestalSpawnEgg;

/** A resident and its home are placed together through the existing pedestal/resident APIs. */
public final class GuardianSpawnEgg extends PedestalSpawnEgg {
    public static final GuardianSpawnEgg GUARDIAN = new GuardianSpawnEgg(false, false);
    public static final GuardianSpawnEgg WEATHERED_GUARDIAN = new GuardianSpawnEgg(false, true);
    public static final GuardianSpawnEgg SENTRY = new GuardianSpawnEgg(true, false);
    public static final GuardianSpawnEgg WEATHERED_SENTRY = new GuardianSpawnEgg(true, true);
    public static final java.util.List<GuardianSpawnEgg> ALL = java.util.List.of(GUARDIAN, WEATHERED_GUARDIAN, SENTRY, WEATHERED_SENTRY);
    private final boolean sentry, weathered;

    private GuardianSpawnEgg(boolean sentry, boolean weathered) {
        super(GuardianCores.SHELL, weathered ? 0x64765c : 0x878994, sentry ? 0x303541 : 0x75deed,
                GuardianPedestal.BLOCK, GuardianPedestal.FOOTPRINT, "message.ssc-extras.guardian.egg_space");
        this.sentry = sentry; this.weathered = weathered;
    }
    public static void register() {
        for (var egg : ALL) {
            String name = (egg.weathered ? "weathered_" : "") + (egg.sentry ? "guardian_sentry" : "village_guardian") + "_spawn_egg";
            egg.register(RuneboundGuardian.id(name));
        }
    }
    @Override protected GuardianShellEntity spawn(ServerWorld world, BlockPos corner, BlockState state, float playerYaw) {
        if (!(world.getBlockEntity(corner) instanceof GuardianOffering offering)) return null;
        var body = offering.spawnResident(world, sentry ? 2 : 1, weathered);
        if (body != null) {
            body.setYaw(playerYaw + 180);
            body.bodyYaw = body.getYaw();
            body.setHeadYaw(body.getYaw());
        }
        return body;
    }
}
