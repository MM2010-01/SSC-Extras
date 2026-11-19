package sscextras.entities.guardian;

import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.server.network.ServerPlayerEntity;
import sscextras.entities.player.StoneGolemForm;
import sscextras.blocks.pedestal.GuardianPedestal;

/** Guardian adapter for the common golem statue contract, without another state owner. */
public final class GuardianForm extends StoneGolemForm {
    private final int stage;
    public GuardianForm(int stage) {
        super(RuneboundGuardian.id("runebound_guardian_" + stage), stage == 3, GuardianBodyPower.armor(stage), stage >= 2);
        this.stage = stage;
        sscextras.entities.player.SscForms.configureStage(this, stage);
    }
    @Override public int golemStage() { return stage; }
    @Override public double reserveCapacity() { return stage == 3 ? 200 : stage == 2 ? 100 : 0; }
    @Override public boolean onPedestal(PlayerEntity player) { return GuardianPedestal.standing(player); }
    @Override public boolean resting(PlayerEntity player) { return GuardianSleep.statue(player) || RuneboundGuardian.state(player).deactivated; }
    @Override public boolean canPowerOn(PlayerEntity player) { return !RuneboundGuardian.state(player).statueMode; }
    @Override public boolean statue(PlayerEntity player) {
        var state = RuneboundGuardian.state(player);
        return stage == 3 && state.deactivated && !state.detached && state.ritualTicks == 0;
    }
    @Override public boolean supportsStatueControl() { return stage == 3; }
    @Override public boolean toggleStatue(ServerPlayerEntity player) { return RuneboundGuardian.state(player).toggleStatueMode(); }
    @Override public void turnStatue(PlayerEntity player, float yaw) {
        var state = RuneboundGuardian.state(player); state.frozenYaw = yaw; state.sync();
    }
}
