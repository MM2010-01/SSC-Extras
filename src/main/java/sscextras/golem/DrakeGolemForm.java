package sscextras.golem;

import net.onixary.shapeShifterCurseFabric.player_form.*;
import sscextras.player.StoneGolemForm;

public final class DrakeGolemForm extends StoneGolemForm {
    public DrakeGolemForm() {
        super(DrakeGolem.id("drake_golem_3"));
        sscextras.player.SscForms.configureStage(this, 3);
        bodyType(PlayerFormBodyType.FERAL);
        appendFlag(net.onixary.shapeShifterCurseFabric.player_form.utils.FormUtils.CatalystImmune);
    }
    @Override public int golemStage() { return 3; }
    @Override public double reserveCapacity() { return DrakeGolemBody.ENERGY_CAPACITY; }
    @Override public boolean sunlightDrainsEnergy() { return false; }
    @Override public boolean onPedestal(net.minecraft.entity.player.PlayerEntity player) { return DrakePedestal.standing(player); }
    @Override public boolean canPowerOn(net.minecraft.entity.player.PlayerEntity player) {
        var body = DrakeGolemBody.get(player); return body != null && body.canPowerOn();
    }
    @Override public boolean statue(net.minecraft.entity.player.PlayerEntity player) {
        var body = DrakeGolemBody.get(player); return body != null && body.statue();
    }
    @Override public boolean supportsStatueControl() { return true; }
    @Override public boolean toggleStatue(net.minecraft.server.network.ServerPlayerEntity player) {
        var body = DrakeGolemBody.get(player); return body != null && body.toggleStatue();
    }
    @Override public void turnStatue(net.minecraft.entity.player.PlayerEntity player, float yaw) {
        var state = sscextras.guardian.RuneboundGuardian.state(player); state.frozenYaw = yaw; state.sync();
    }
}
