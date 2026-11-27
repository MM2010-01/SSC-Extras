package sscextras.entities.golem;

import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.Identifier;
import net.onixary.shapeShifterCurseFabric.player_form.NormalForm;
import net.onixary.shapeShifterCurseFabric.player_form.utils.FormUtils;

/** Shared golem lifecycle policy. The existing Guardian component owns energy and core identity. */
public abstract class AbstractGolemForm extends NormalForm {
    protected AbstractGolemForm(Identifier id) { super(id); }
    /** -1 opts out; stages 2/3 replace hunger, and stage 3 carries a physical soul core. */
    public int golemStage() { return -1; }
    public double reserveCapacity() { return 0; }
    public boolean onPedestal(PlayerEntity player) { return false; }
    /** Validate this form's charging surface and any access rules before drawing power. */
    public boolean canRechargeHere(ServerPlayerEntity player) { return onPedestal(player); }
    public boolean resting(PlayerEntity player) { return statue(player); }
    public boolean sunlightDrainsEnergy() { return true; }
    public boolean canPowerOn(PlayerEntity player) { return true; }
    public boolean supportsStatueControl() { return false; }
    public boolean statue(PlayerEntity player) { return false; }
    public boolean toggleStatue(ServerPlayerEntity player) { return false; }
    /** Update any form-owned absolute facing after the common saved pose is turned. */
    public void turnStatue(PlayerEntity player, float yaw) { }
    /** Zero capacity means this form/stage has no rechargeable rune reserve. */
    public double energyCapacity(PlayerEntity player) { return reserveCapacity(); }
    public double energy(PlayerEntity player) { return usesEnergy(player) ? sscextras.entities.guardian.RuneboundGuardian.state(player).energy : 0; }
    /** Add a fixed amount through the form's existing state owner; sync only a changed reserve. */
    public boolean chargeEnergy(ServerPlayerEntity player, double amount) {
        var state = sscextras.entities.guardian.RuneboundGuardian.state(player);
        if (reserveCapacity() <= 0 || state.detached || !Double.isFinite(amount) || amount <= 0) return false;
        double before = state.energy;
        state.charge(amount);
        if (state.energy == before) return false;
        state.sync(); return true;
    }
    public static AbstractGolemForm get(PlayerEntity player) {
        return sscextras.entities.player.SscForms.master(FormUtils.getPlayerForm(player)) instanceof AbstractGolemForm form ? form : null;
    }
    public static int stage(PlayerEntity player) { var form = get(player); return form == null ? -1 : form.golemStage(); }
    public static boolean usesEnergy(PlayerEntity player) { return stage(player) >= 2; }
    public static boolean hasCore(PlayerEntity player) { return stage(player) == 3; }
}
