package sscextras.guardian;

import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.server.network.ServerPlayerEntity;
import sscextras.player.StoneGolemForm;

/** Guardian adapter for the common golem statue contract, without another state owner. */
public final class GuardianForm extends StoneGolemForm {
    private final int stage;
    public GuardianForm(int stage) {
        super(RuneboundGuardian.id("runebound_guardian_" + stage), stage == 3, GuardianBodyPower.armor(stage), stage >= 2);
        this.stage = stage;
        sscextras.player.SscForms.configureStage(this, stage);
    }
    @Override public boolean statue(PlayerEntity player) {
        var state = RuneboundGuardian.state(player);
        return stage == 3 && state.deactivated && !state.detached && state.ritualTicks == 0;
    }
    @Override public boolean supportsStatueControl() { return stage == 3; }
    @Override public boolean toggleStatue(ServerPlayerEntity player) { return RuneboundGuardian.state(player).toggleStatueMode(); }
    @Override public void turnStatue(PlayerEntity player, float yaw) {
        var state = RuneboundGuardian.state(player); state.frozenYaw = yaw; state.sync();
    }
    @Override public double energyCapacity(PlayerEntity player) { return stage >= 2 ? RuneboundGuardian.state(player).capacity() : 0; }
    @Override public double energy(PlayerEntity player) { return stage >= 2 ? RuneboundGuardian.state(player).energy : 0; }
    @Override public boolean chargeEnergy(ServerPlayerEntity player, double amount) {
        var state = RuneboundGuardian.state(player);
        if (stage < 2 || state.detached || !Double.isFinite(amount) || amount <= 0) return false;
        double before = state.energy;
        state.charge(amount);
        if (state.energy == before) return false;
        state.sync(); return true;
    }
}
