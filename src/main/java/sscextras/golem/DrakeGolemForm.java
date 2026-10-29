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
    @Override public boolean statue(net.minecraft.entity.player.PlayerEntity player) {
        var body = DrakeGolemBody.get(player); return body != null && body.statue();
    }
    @Override public boolean supportsStatueControl() { return true; }
    @Override public boolean toggleStatue(net.minecraft.server.network.ServerPlayerEntity player) {
        var body = DrakeGolemBody.get(player); return body != null && body.toggleStatue();
    }
    @Override public double energyCapacity(net.minecraft.entity.player.PlayerEntity player) {
        return DrakeGolemBody.get(player) == null ? 0 : DrakeGolemBody.ENERGY_CAPACITY;
    }
    @Override public double energy(net.minecraft.entity.player.PlayerEntity player) {
        var body = DrakeGolemBody.get(player); return body == null ? 0 : body.energy();
    }
    @Override public boolean chargeEnergy(net.minecraft.server.network.ServerPlayerEntity player, double amount) {
        var body = DrakeGolemBody.get(player); return body != null && body.charge(amount);
    }
}
