package sscextras.entities.guardian;

import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.server.network.ServerPlayerEntity;
import sscextras.entities.golem.AbstractGolemForm;

/** Per-body golem policy. SSC still owns the destination's real form, skin and transformation rig. */
public final class CarvedGolemForm extends AbstractGolemForm {
    public static final CarvedGolemForm INSTANCE = new CarvedGolemForm();
    private CarvedGolemForm() { super(RuneboundGuardian.id("carved_body")); }
    @Override public int golemStage() { return 3; }
    @Override public double reserveCapacity() { return 100; }
    @Override public boolean sunlightDrainsEnergy() { return false; }
    @Override public boolean onPedestal(PlayerEntity player) { return CarvedPedestals.standing(player); }
    @Override public boolean canRechargeHere(ServerPlayerEntity player) { return RuneboundGuardian.state(player).carved.charging.permits(player); }
    @Override public boolean resting(PlayerEntity player) { return onPedestal(player); }
    @Override public boolean statue(PlayerEntity player) { return RuneboundGuardian.state(player).deactivated; }
}
