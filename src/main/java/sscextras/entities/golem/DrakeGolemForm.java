package sscextras.entities.golem;

import net.onixary.shapeShifterCurseFabric.player_form.*;
import sscextras.entities.player.StoneGolemForm;
import sscextras.blocks.pedestal.DrakePedestal;

public final class DrakeGolemForm extends StoneGolemForm {
    public DrakeGolemForm() {
        super(DrakeGolem.id("drake_golem_3"));
        sscextras.entities.player.SscForms.configureStage(this, 3);
        bodyType(PlayerFormBodyType.FERAL);
        appendFlag(net.onixary.shapeShifterCurseFabric.player_form.utils.FormUtils.CatalystImmune);
    }
    @Override public int golemStage() { return 3; }
    @Override public double reserveCapacity() { return DrakeGolemBody.ENERGY_CAPACITY; }
    @Override public boolean sunlightDrainsEnergy() { return false; }
    @Override public boolean onPedestal(net.minecraft.entity.player.PlayerEntity player) { return DrakePedestal.standing(player); }
    @Override public boolean canRechargeHere(net.minecraft.server.network.ServerPlayerEntity player) {
        if (!player.isOnGround()) return false;
        var corner = DrakePedestal.beneath(player);
        var body = DrakeGolemBody.get(player);
        return corner != null && body != null && body.charging.allow(player, corner);
    }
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
        var state = sscextras.entities.guardian.RuneboundGuardian.state(player); state.frozenYaw = yaw; state.sync();
    }
}
