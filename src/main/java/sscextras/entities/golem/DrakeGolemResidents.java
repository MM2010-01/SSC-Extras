package sscextras.entities.golem;

import net.minecraft.entity.mob.MobEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import sscextras.blocks.pedestal.DrakePedestal;
import sscextras.entities.guardian.GuardianCores;
import sscextras.entities.guardian.GuardianShellEntity;
import sscextras.events.drakes.DrakeOutpostOwnership;
import sscextras.structures.farm.DrakeFarms;
import sscextras.structures.farm.FarmStalls;

/** The two existing farm bodies share a pedestal. Only a commissioned worker needs a labor account. */
public final class DrakeGolemResidents {
    private DrakeGolemResidents() {}

    public static MobEntity spawn(ServerWorld world, BlockPos corner, boolean coreless, boolean weathered) {
        var state = world.getBlockState(corner);
        if (!state.isOf(DrakePedestal.BLOCK) || !DrakePedestal.intact(world, corner)) return null;
        var bay = FarmStalls.bayAt(world, corner);
        if (!FarmStalls.clearForBody(world, corner, bay, null)) return null;
        if (coreless) {
            var shell = GuardianCores.SHELL.create(world);
            if (shell == null) return null;
            shell.prepareDrakeModel(corner, state, weathered);
            return world.spawnEntity(shell) ? shell : null;
        }
        var worker = DrakeFarms.WORKER.create(world);
        if (worker == null) return null;
        worker.weathered(weathered);
        worker.setFarm(bay == null ? null : bay.farm(), corner, state);
        if (!world.spawnEntity(worker)) return null;
        if (bay != null) FarmStalls.claimWorker(worker, bay);
        return worker;
    }

    /** Fit a real worker AI into unowned stock. Player souls use the existing vessel possession path. */
    public static boolean installWorkerCore(GuardianShellEntity shell, ItemStack offered) {
        if (!(shell.getWorld() instanceof ServerWorld world) || !FarmStalls.emptyModel(shell) || shell.formerOwner != null
                || !shell.canFitWorkerCore(offered)
                || DrakeOutpostOwnership.get(world.getServer()).assignments().owner(shell.getUuid()) != null) return false;
        var corner = DrakePedestal.beneath(shell);
        var bay = corner == null ? null : FarmStalls.bayAt(world, corner);
        if (corner != null && !FarmStalls.clearForBody(world, corner, bay, shell)) return false;
        var worker = new DrakeWorkerEntity(DrakeFarms.WORKER, world, false);
        if (corner != null) worker.setFarm(bay == null ? null : bay.farm(), corner, world.getBlockState(corner));
        worker.copyPositionAndRotation(shell);
        worker.bodyYaw = worker.prevBodyYaw = shell.bodyYaw;
        worker.headYaw = worker.prevHeadYaw = shell.headYaw;
        worker.weathered(shell.weathered());
        worker.eyeless(shell.drakeEyeless());
        worker.restoreEnergy(shell.energy());
        worker.setHealth(worker.getMaxHealth() * shell.getHealth() / shell.getMaxHealth());
        if (!world.spawnEntity(worker)) return false;
        if (!worker.insertCore(offered)) {
            worker.discard();
            return false;
        }
        shell.discard();
        if (bay != null) FarmStalls.claimWorker(worker, bay);
        return true;
    }
}
