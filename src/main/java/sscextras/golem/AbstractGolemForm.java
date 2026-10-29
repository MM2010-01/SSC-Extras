package sscextras.golem;

import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.Identifier;
import net.onixary.shapeShifterCurseFabric.player_form.NormalForm;
import net.onixary.shapeShifterCurseFabric.player_form.utils.FormUtils;

/** Shared golem capabilities; each form retains ownership of its reserve, power and soul lifecycle. */
public abstract class AbstractGolemForm extends NormalForm {
    protected AbstractGolemForm(Identifier id) { super(id); }
    public boolean supportsStatueControl() { return false; }
    public boolean statue(PlayerEntity player) { return false; }
    public boolean toggleStatue(ServerPlayerEntity player) { return false; }
    /** Update any form-owned absolute facing after the common saved pose is turned. */
    public void turnStatue(PlayerEntity player, float yaw) { }
    /** Zero capacity means this form/stage has no rechargeable rune reserve. */
    public double energyCapacity(PlayerEntity player) { return 0; }
    public double energy(PlayerEntity player) { return 0; }
    /** Add a fixed amount through the form's existing state owner; sync only a changed reserve. */
    public boolean chargeEnergy(ServerPlayerEntity player, double amount) { return false; }
    public static AbstractGolemForm get(PlayerEntity player) {
        return sscextras.player.SscForms.master(FormUtils.getPlayerForm(player)) instanceof AbstractGolemForm form ? form : null;
    }
}
